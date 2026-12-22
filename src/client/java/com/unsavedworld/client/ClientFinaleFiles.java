package com.unsavedworld.client;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Locale;
import java.util.Random;

/**
 * Client-side handler for finale puzzle files, local IP display, and fake crash report.
 * Running this on the client allows it to work identically in Singleplayer, LAN, and hosted servers.
 */
public class ClientFinaleFiles {
	private static final String CYRILLIC_LOWER = "абвгдеёжзийклмнопрстуфхцчшщъыьэюя";
	private static final String LATIN_LOWER = "abcdefghijklmnopqrstuvwxyz";
	private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

	public static void handleCreateFiles(MinecraftClient client, String payloadData) {
		String[] parts = payloadData.split("\\|");
		if (parts.length < 4) return;
		String[] words = new String[]{parts[0], parts[1], parts[2]};
		boolean ru = parts[3].startsWith("ru");

		Path gameDir = FabricLoader.getInstance().getGameDir();
		Path userHome = Path.of(System.getProperty("user.home", gameDir.toString()));

		Path desktopDir = resolveWritableDir(userHome.resolve("Desktop"), gameDir.resolve("unsaved_world"));
		Path docsDir = resolveWritableDir(userHome.resolve("Documents"), gameDir.resolve("logs"));
		Path extraDir = resolveWritableDir(gameDir.resolve("config"), gameDir.resolve("unsaved_world"));

		Random rng = new Random();
		int shift = 5 + rng.nextInt(9);

		writeSafe(desktopDir.resolve(String.format("a32%s.txt", randomToken(rng, 4))),
				encodeBase32(words[0].getBytes(StandardCharsets.UTF_8)) + "\n");

		writeSafe(docsDir.resolve(String.format("b64%s.txt", randomToken(rng, 4))),
				Base64.getEncoder().encodeToString(words[1].getBytes(StandardCharsets.UTF_8)) + "\n");

		writeSafe(extraDir.resolve(String.format("c%02d%s.txt", shift, randomToken(rng, 4))),
				encodeCaesar(words[2], shift, ru) + "\n");

		if (client.player != null) {
			String hint = ru
					? "посмотри в своих файлах. 3 дня. ответ в чат."
					: "check your files. 3 days. type it in chat.";
			client.player.sendMessage(Text.literal(hint).formatted(Formatting.DARK_RED), false);
		}
	}

	public static void handleShowIp(MinecraftClient client, boolean safeIp) {
		if (client.player == null) return;
		String shownIp = "127.0.0.1";
		if (!safeIp) {
			try {
				shownIp = InetAddress.getLocalHost().getHostAddress();
			} catch (Exception ignored) {
			}
		}
		client.player.sendMessage(Text.literal("[err] " + shownIp).formatted(Formatting.GRAY), false);
	}

	public static void handleCrashReport(String worldName) {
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
		} catch (IOException ignored) {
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
}
