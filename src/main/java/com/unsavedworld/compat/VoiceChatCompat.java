package com.unsavedworld.compat;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.UUID;

/**
 * Safe indirection wrapper so the JVM never loads UnsavedVoiceChatPlugin
 * (or de.maxhenkel.voicechat.* classes) when Simple Voice Chat is not installed.
 */
public final class VoiceChatCompat {
	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("voicechat");

	private VoiceChatCompat() {
	}

	public static boolean isAvailable() {
		return LOADED && UnsavedVoiceChatPlugin.isAvailable();
	}

	public static boolean replayVoiceEcho(UUID speakerId, ServerPlayerEntity victim, Vec3d targetPos) {
		if (!LOADED) return false;
		return UnsavedVoiceChatPlugin.replayVoiceEcho(speakerId, victim, targetPos);
	}
}
