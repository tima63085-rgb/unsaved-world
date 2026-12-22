package com.unsavedworld.client;

import net.minecraft.text.Text;

public class ClientHorrorState {
	public static float dread = 0f;
	public static float sanity = 100f;
	public static float displaySanity = 100f;
	public static float sanityDelta = 0f;
	public static boolean showSanityBar = true;
	public static int stage = 0;
	public static float fogFactor = 0f;
	public static float crimsonSky = 0f;

	public static float heartbeatAngle = 0f;
	public static boolean heartbeatActive = false;
	public static int heartbeatBeatCooldown = 0;

	public static int audioVacuumTicks = 0;
	public static int blinkTicks = 0;
	public static int blinkMaxTicks = 1;
	public static int fakeDamagePulseTicks = 0;
	public static int mirrorSnapTicks = 0;
	public static int mirrorSnapMaxTicks = 1;
	public static int dollGlitchTicks = 0;
	public static int hotbarFlickerTicks = 0;
	public static int hotbarFlickerSlot = -1;
	public static int fakeDisconnectTicks = 0;
	public static int whisperTicks = 0;
	public static Text whisperText = Text.empty();
	public static boolean pendingCursorJerk = false;
	public static int cursorJerkTimer = 0;

	// Drifting F3 coordinate gaslighting offsets
	public static double f3OffsetX = 0;
	public static double f3OffsetY = 0;
	public static double f3OffsetZ = 0;

	// Compass gaslighting jitter
	public static float compassDrift = 0f;

	// Camera lock for Former Owner & Distorted Miner encounters
	public static int cameraLockTicks = 0;
	public static float lockYaw = 0f;
	public static float lockPitch = 0f;

	// Finale fake "Saving world... 99%" screen
	public static int finaleSavingTicks = 0;
	public static String finaleSavingText = "";

	// v1.1.0 new visual effects
	public static int ghostItemTicks = 0;
	public static int blackSunTicks = 0;

	public static void reset() {
		dread = 0f;
		sanity = 100f;
		displaySanity = 100f;
		sanityDelta = 0f;
		stage = 0;
		cameraLockTicks = 0;
		finaleSavingTicks = 0;
		finaleSavingText = "";
		ghostItemTicks = 0;
		blackSunTicks = 0;
		fogFactor = 0f;
		crimsonSky = 0f;
		heartbeatActive = false;
		audioVacuumTicks = 0;
		blinkTicks = 0;
		fakeDamagePulseTicks = 0;
		mirrorSnapTicks = 0;
		dollGlitchTicks = 0;
		hotbarFlickerTicks = 0;
		hotbarFlickerSlot = -1;
		fakeDisconnectTicks = 0;
		whisperTicks = 0;
		whisperText = Text.empty();
		pendingCursorJerk = false;
		cursorJerkTimer = 0;
		f3OffsetX = f3OffsetY = f3OffsetZ = 0;
		compassDrift = 0f;
	}

	public static boolean isVacuumActive() {
		return audioVacuumTicks > 0;
	}

	public static float getBlinkAlpha() {
		if (blinkTicks <= 0 || blinkMaxTicks <= 0) return 0f;
		float progress = 1.0f - (float) blinkTicks / blinkMaxTicks;
		// Smooth eyelid close-and-open curve
		return (float) Math.sin(progress * Math.PI);
	}

	public static float getMirrorRollDegrees() {
		if (mirrorSnapTicks <= 0 || mirrorSnapMaxTicks <= 0) return 0f;
		float progress = 1.0f - (float) mirrorSnapTicks / mirrorSnapMaxTicks;
		return (float) (Math.sin(progress * Math.PI) * 14.0f * (mirrorSnapTicks % 4 < 2 ? 1f : -1f));
	}
}
