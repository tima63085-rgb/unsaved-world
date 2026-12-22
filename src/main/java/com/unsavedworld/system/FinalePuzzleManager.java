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
import java.util.List;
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

		// Build 3-word answer encoded across 3 files whose names hide order + cipher key!
		String[] words = ru
				? new String[]{"мир", "не", "сохранён"}
				: new String[]{"save", "failed", "now"};
		state.finaleAnswer = String.join(" ", words);

		generateCipherFiles(words, ru);
		state.finaleFilesCount = 3;
		state.markDirty();

		// Force silence and lock atmosphere
		HorrorDirector.startAudioVacuum(player, 20 * 10);

		String hint = ru
				? "проверь папку .minecraft/unsaved_world (у тебя 3 дня). ответ пиши сюда в чат."
				: "check folder .minecraft/unsaved_world (you have 3 days). type the answer in chat.";
		player.sendMessage(Text.literal(hint).formatted(Formatting.DARK_RED), false);

		// Optional IP scare (read locally or masked with safeIp, never sent anywhere externally)
		if (UnsavedConfig.INSTANCE.showIpInFinale) {
			String shownIp = resolveDisplayedIp();
			player.sendMessage(Text.literal("[err] " + shownIp).formatted(Formatting.GRAY), false);
		}

		// Save world immediately under real name so timer persists across quits
		world.getServer().saveAll(false, true, true);
	}

	public static void tickFinale(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state) {
		if (!state.finaleActive) return;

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

		// Subtle periodic reminder every ~10 minutes (12000 ticks)
		if (world.getTime() - state.lastHintTick >= 12000) {
			state.lastHintTick = world.getTime();
			state.markDirty();
			long hoursLeft = Math.max(1, (remaining / 1000L));
			boolean ru = state.finaleLang.startsWith("ru");
			String msg = ru
					? "папка unsaved_world. осталось ~" + hoursLeft + " ч. игровых."
					: "folder unsaved_world. ~" + hoursLeft + " in-game hours left.";
			player.sendMessage(Text.literal(msg).formatted(Formatting.DARK_GRAY), false);
		}
	}

	public static boolean handleChatMessage(MinecraftServer server, ServerPlayerEntity player, String rawMessage) {
		ServerWorld world = player.getServerWorld();
		UnsavedWorldState state = UnsavedWorldState.get(world);
		if (!state.finaleActive || state.finaleEndingStarted) return true; // allow normal chat

		String normalized = normalize(rawMessage);
		String expected = normalize(state.finaleAnswer);

		if (normalized.equals(expected) || normalized.equals(expected.replace("ё", "е"))) {
			boolean ru = state.finaleLang.startsWith("ru");
			beginEndingSequence(server, player, state, ru ? "на что ты надеялся?" : "what did you expect?");
			return false; // suppress chat echo
		}
		return true;
	}

	private static void beginEndingSequence(MinecraftServer server, ServerPlayerEntity player, UnsavedWorldState state, String finalLine) {
		state.finaleEndingStarted = true;
		state.markDirty();
		endingMessage = finalLine;

		player.sendMessage(Text.literal(endingMessage).formatted(Formatting.RED), false);
		server.saveAll(false, true, true);

		// Show fake "Saving world... 99%" screen for ~2.5s before exit/quarantine
		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.FINALE_SAVING_99, 60, 1, endingMessage));
		pendingEndExecution = true;
		endingTriggerTick = server.getTicks() + 50;
	}

	private static void executeWorldRemovalAndExit(MinecraftServer server, ServerPlayerEntity player) {
		Path saveRoot = server.getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize();
		String worldFolderName = saveRoot.getFileName().toString();

		// Write optional fake crash report file so it feels like a real 99% save crash
		if (UnsavedConfig.INSTANCE.fakeCrashOnFinale) {
			writeFakeCrashReport(worldFolderName);
		}

		// Tell client to close cleanly right after world save completes
		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.FINALE_KILL_CLIENT, 20, 1, worldFolderName));

		// Move world folder into quarantine backup (or delete if user explicitly enabled allowWorldDeletion)
		Path gameDir = FabricLoader.getInstance().getGameDir();
		Path backupDir = gameDir.resolve("unsaved_backup").resolve(worldFolderName + "_" + System.currentTimeMillis());

		new Thread(() -> {
			try {
				Thread.sleep(900);
				if (Files.exists(saveRoot)) {
					if (UnsavedConfig.INSTANCE.allowWorldDeletion) {
						deleteRecursively(saveRoot);
					} else {
						Files.createDirectories(backupDir.getParent());
						Files.move(saveRoot, backupDir, StandardCopyOption.REPLACE_EXISTING);
					}
				}
			} catch (Exception e) {
				UnsavedWorldMod.LOGGER.warn("Finale save handling failed", e);
			}
		}, "unsaved-world-finale").start();
	}

	private static void generateCipherFiles(String[] words, boolean ru) {
		Path dir = FabricLoader.getInstance().getGameDir().resolve("unsaved_world");
		try {
			Files.createDirectories(dir);
			Random rng = new Random();
			int shift = 5 + rng.nextInt(9); // 05..13

			// File 1: a32XXXX.txt -> Base32 (UTF-8)
			String f1Name = String.format("a32%s.txt", randomToken(rng, 4));
			String f1Body = encodeBase32(words[0].getBytes(StandardCharsets.UTF_8));
			Files.writeString(dir.resolve(f1Name), f1Body + "\n", StandardCharsets.UTF_8);

			// File 2: b64XXXX.txt -> Base64 (UTF-8)
			String f2Name = String.format("b64%s.txt", randomToken(rng, 4));
			String f2Body = Base64.getEncoder().encodeToString(words[1].getBytes(StandardCharsets.UTF_8));
			Files.writeString(dir.resolve(f2Name), f2Body + "\n", StandardCharsets.UTF_8);

			// File 3: cXXYYYY.txt -> Caesar shift = XX
			String f3Name = String.format("c%02d%s.txt", shift, randomToken(rng, 4));
			String f3Body = encodeCaesar(words[2], shift, ru);
			Files.writeString(dir.resolve(f3Name), f3Body + "\n", StandardCharsets.UTF_8);

			// Tiny decoy readme
			String note = ru
					? "порядок = первая буква. ключ = цифры.\n"
					: "order = first letter. key = digits.\n";
			Files.writeString(dir.resolve("_0.txt"), note, StandardCharsets.UTF_8);
		} catch (IOException e) {
			UnsavedWorldMod.LOGGER.warn("Failed to create cipher files", e);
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
