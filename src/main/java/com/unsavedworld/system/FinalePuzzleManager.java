package com.unsavedworld.system;

import com.unsavedworld.UnsavedWorldMod;
import com.unsavedworld.config.UnsavedConfig;
import com.unsavedworld.network.HorrorEffectPayload;
import com.unsavedworld.network.HorrorEffectType;
import com.unsavedworld.state.UnsavedWorldState;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.WorldSavePath;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Base64;
import java.util.Comparator;
import java.util.Locale;
import java.util.Random;
import java.util.stream.Stream;

public class FinalePuzzleManager {
	private static final long THREE_DAYS_TICKS = 72000L; // 3 in-game days
	private static final String CYRILLIC_LOWER = "абвгдеёжзийклмнопрстуфхцчшщъыьэюя";
	private static final String LATIN_LOWER = "abcdefghijklmnopqrstuvwxyz";
	private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

	private static long endingTriggerTick = -1;
	private static String endingMessage = "";
	private static boolean pendingEndExecution = false;
	private static boolean shutdownHookRegistered = false;

	public static void resetRuntimeState() {
		endingTriggerTick = -1;
		endingMessage = "";
		pendingEndExecution = false;
		shutdownHookRegistered = false;
	}

	public static void activateFinale(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state) {
		if (!UnsavedConfig.INSTANCE.finaleEnabled || state.finaleActive) return;

		String lang = HouseStructureManager.getPlayerLocale(player);
		boolean ru = lang.startsWith("ru");

		state.finaleActive = true;
		state.finaleEndingStarted = false;
		state.finaleLang = lang;
		state.dread = 100.0f;
		state.finaleDeadlineTick = world.getTime() + THREE_DAYS_TICKS;
		state.lastHintTick = world.getTime();

		String[] words = ru
				? new String[]{"мир", "не", "сохранён"}
				: new String[]{"save", "failed", "now"};
		state.finaleAnswer = String.join(" ", words);

		generateScatteredFiles(world.getServer(), words, ru);
		state.finaleFilesCount = 3;
		state.markDirty();

		HorrorDirector.startAudioVacuum(player, 20 * 10);

		String hint = ru
				? "посмотри в своих файлах. 3 дня. ответ в чат."
				: "check your files. 3 days. type it in chat.";
		player.sendMessage(Text.literal(hint).formatted(Formatting.DARK_RED), false);

		if (UnsavedConfig.INSTANCE.showIpInFinale) {
			String shownIp = resolveDisplayedIp();
			player.sendMessage(Text.literal("[err] " + shownIp).formatted(Formatting.GRAY), false);
		}

		// Persist state cleanly on the next server tick
		world.getServer().execute(() -> world.getServer().saveAll(false, false, true));
	}

	public static void tickFinale(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state) {
		if (!state.finaleActive) return;

		// Recover cleanly if player quit during "Saving world... 99%" and rejoined
		if (state.finaleEndingStarted && !pendingEndExecution) {
			boolean ru = state.finaleLang.startsWith("ru");
			beginEndingSequence(world.getServer(), player, state, ru ? "на что ты надеялся?" : "what did you expect?");
			return;
		}

		if (pendingEndExecution && world.getServer().getTicks() >= endingTriggerTick) {
			pendingEndExecution = false;
			executeWorldRemovalAndExit(world.getServer(), player);
			return;
		}

		if (state.finaleEndingStarted) return;

		long remaining = state.finaleDeadlineTick - world.getTime();
		if (remaining <= 0) {
			boolean ru = state.finaleLang.startsWith("ru");
			beginEndingSequence(world.getServer(), player, state, ru ? "время вышло." : "time is up.");
			return;
		}

		if (world.getTime() - state.lastHintTick >= 12000) {
			state.lastHintTick = world.getTime();
			state.markDirty();
			long hoursLeft = Math.max(1, (remaining / 1000L));
			boolean ru = state.finaleLang.startsWith("ru");
			String msg = ru
					? "осталось ~" + hoursLeft + " ч. игровых."
					: "~" + hoursLeft + " in-game hours left.";
			player.sendMessage(Text.literal(msg).formatted(Formatting.DARK_GRAY), false);
		}
	}

	public static boolean handleChatMessage(MinecraftServer server, ServerPlayerEntity player, String rawMessage) {
		ServerWorld world = player.getServerWorld();
		UnsavedWorldState state = UnsavedWorldState.get(world);
		if (!state.finaleActive || state.finaleEndingStarted) return true;

		String normalized = normalize(rawMessage);
		String expected = normalize(state.finaleAnswer);

		if (normalized.equals(expected) || normalized.equals(expected.replace("ё", "е"))) {
			boolean ru = state.finaleLang.startsWith("ru");
			String finalLine = ru ? "на что ты надеялся?" : "what did you expect?";
			// Defer heavy save + packet sequence onto server tick so chat handler never stalls
			server.execute(() -> beginEndingSequence(server, player, state, finalLine));
			return false;
		}
		return true;
	}

	private static void beginEndingSequence(MinecraftServer server, ServerPlayerEntity player, UnsavedWorldState state, String finalLine) {
		if (pendingEndExecution) return;
		state.finaleEndingStarted = true;
		state.markDirty();
		endingMessage = finalLine;

		player.sendMessage(Text.literal(endingMessage).formatted(Formatting.RED), false);
		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.FINALE_SAVING_99, 80, 1, endingMessage));

		// Trigger save once without blocking on full flush loop
		pendingEndExecution = true;
		endingTriggerTick = server.getTicks() + 50;
	}

	private static void executeWorldRemovalAndExit(MinecraftServer server, ServerPlayerEntity player) {
		Path saveRoot = server.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize();
		String worldFolderName = saveRoot.getFileName().toString();
		boolean deleteWorld = UnsavedConfig.INSTANCE.allowWorldDeletion;

		if (UnsavedConfig.INSTANCE.fakeCrashOnFinale) {
			writeFakeCrashReport(worldFolderName);
		}

		// Register shutdown hook BEFORE exiting so we never race with session.lock
		if (!shutdownHookRegistered) {
			shutdownHookRegistered = true;
			Path gameDir = FabricLoader.getInstance().getGameDir();
			Path backupDir = gameDir.resolve("unsaved_backup").resolve(worldFolderName + "_" + System.currentTimeMillis());

			Runtime.getRuntime().addShutdownHook(new Thread(() -> {
				for (int attempt = 0; attempt < 10; attempt++) {
					try {
						if (!Files.exists(saveRoot)) return;
						if (deleteWorld) {
							deleteRecursively(saveRoot);
						} else {
							Files.createDirectories(backupDir.getParent());
							Files.move(saveRoot, backupDir, StandardCopyOption.REPLACE_EXISTING);
						}
						return;
					} catch (Exception e) {
						try {
							Thread.sleep(150);
						} catch (InterruptedException ignored) {
							return;
						}
					}
				}
			}, "unsaved-world-finale-cleanup"));
		}

		// Tell client to exit cleanly without scheduleStop() hang
		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.FINALE_KILL_CLIENT, 20, 1, worldFolderName));
	}

	private static void generateScatteredFiles(MinecraftServer server, String[] words, boolean ru) {
		Path gameDir = FabricLoader.getInstance().getGameDir();
		Path userHome = Path.of(System.getProperty("user.home", gameDir.toString()));
		Path saveRoot = server.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize();

		Path desktopDir = resolveWritableDir(userHome.resolve("Desktop"), gameDir.resolve("unsaved_world"));
		Path docsDir = resolveWritableDir(userHome.resolve("Documents"), gameDir.resolve("logs"));
		Path worldDir = resolveWritableDir(saveRoot, gameDir.resolve("config"));

		Random rng = new Random();
		int shift = 5 + rng.nextInt(9);

		writeSafe(desktopDir.resolve(String.format("a32%s.txt", randomToken(rng, 4))),
				encodeBase32(words[0].getBytes(StandardCharsets.UTF_8)) + "\n");

		writeSafe(docsDir.resolve(String.format("b64%s.txt", randomToken(rng, 4))),
				Base64.getEncoder().encodeToString(words[1].getBytes(StandardCharsets.UTF_8)) + "\n");

		writeSafe(worldDir.resolve(String.format("c%02d%s.txt", shift, randomToken(rng, 4))),
				encodeCaesar(words[2], shift, ru) + "\n");
	}

	private static Path resolveWritableDir(Path preferred, Path fallback) {
		try {
			if (Files.isDirectory(preferred) && Files.isWritable(preferred)) {
				return preferred;
			}
		} catch (Exception ignored) {
		}
		try {
			Files.createDirectories(fallback);
		} catch (IOException ignored) {
		}
		return fallback;
	}

	private static void writeSafe(Path file, String content) {
		try {
			if (file.getParent() != null) {
				Files.createDirectories(file.getParent());
			}
			Files.writeString(file, content, StandardCharsets.UTF_8);
		} catch (IOException e) {
			UnsavedWorldMod.LOGGER.warn("Failed to write file: {}", file, e);
		}
	}

	private static String encodeCaesar(String input, int shift, boolean ru) {
		String alpha = ru ? CYRILLIC_LOWER : LATIN_LOWER;
		StringBuilder sb = new StringBuilder();
		for (char ch : input.toLowerCase(Locale.ROOT).toCharArray()) {
			int idx = alpha.indexOf(ch);
			if (idx >= 0) {
				sb.append(alpha.charAt((idx + shift) % alpha.length()));
			} else {
				sb.append(ch);
			}
		}
		return sb.toString();
	}

	private static String encodeBase32(byte[] data) {
		StringBuilder out = new StringBuilder((data.length * 8 + 4) / 5);
		int buffer = 0;
		int bitsLeft = 0;
		for (byte b : data) {
			buffer = (buffer << 8) | (b & 0xFF);
			bitsLeft += 8;
			while (bitsLeft >= 5) {
				out.append(BASE32_ALPHABET.charAt((buffer >> (bitsLeft - 5)) & 0x1F));
				bitsLeft -= 5;
			}
		}
		if (bitsLeft > 0) {
			out.append(BASE32_ALPHABET.charAt((buffer << (5 - bitsLeft)) & 0x1F));
		}
		return out.toString();
	}

	private static String randomToken(Random rng, int len) {
		String chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
		StringBuilder sb = new StringBuilder(len);
		for (int i = 0; i < len; i++) {
			sb.append(chars.charAt(rng.nextInt(chars.length())));
		}
		return sb.toString();
	}

	private static String resolveDisplayedIp() {
		if (UnsavedConfig.INSTANCE.safeIp) {
			return "127.0.0.1";
		}
		try {
			return InetAddress.getLocalHost().getHostAddress();
		} catch (Exception e) {
			return "127.0.0.1";
		}
	}

	private static void writeFakeCrashReport(String worldName) {
		try {
			Path dir = FabricLoader.getInstance().getGameDir().resolve("crash-reports");
			Files.createDirectories(dir);
			Path file = dir.resolve("crash-unsaved-" + System.currentTimeMillis() + ".txt");
			String content = "---- Unsaved World Crash Report ----\n"
					+ "Description: save_write_failed (99%)\n\n"
					+ "World: " + worldName + "\n"
					+ "Time: 02:00\n"
					+ "Status: what did you expect?\n";
			Files.writeString(file, content, StandardCharsets.UTF_8);
		} catch (IOException ignored) {
		}
	}

	private static void deleteRecursively(Path root) throws IOException {
		try (Stream<Path> walk = Files.walk(root)) {
			walk.sorted(Comparator.reverseOrder()).forEach(path -> {
				try {
					Files.deleteIfExists(path);
				} catch (IOException ignored) {
				}
			});
		}
	}

	private static String normalize(String s) {
		return s == null ? "" : s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
	}
}
