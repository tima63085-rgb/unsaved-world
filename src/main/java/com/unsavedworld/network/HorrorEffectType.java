package com.unsavedworld.network;

public enum HorrorEffectType {
	FAKE_CREEPER,
	AUDIO_VACUUM,
	BEHIND_FOOTSTEP,
	CURSOR_JERK,
	HOTBAR_FLICKER,
	DOLL_GLITCH,
	MIRROR_SNAP,
	FAKE_DISCONNECT_FLASH,
	PHANTOM_LAVA_FLASH,
	DREAD_WHISPER,
	SCREEN_BLINK,
	HALLUCINATION_SHADOW,
	HEARTBEAT_BURST,
	RESET_EFFECTS,
	CAMERA_LOCK_LOOK,
	CAMERA_UNLOCK,
	FINALE_SAVING_99,
	FINALE_KILL_CLIENT,
	BLOCK_ECHO,
	DOUBLE_STEP,
	GHOST_HELD_ITEM,
	BLACK_SUN_FREEZE,
	FINALE_CREATE_FILES,
	FINALE_SHOW_IP,
	FINALE_CRASH_REPORT;

	public static HorrorEffectType byOrdinal(int ordinal) {
		HorrorEffectType[] values = values();
		if (ordinal < 0 || ordinal >= values.length) {
			return SCREEN_BLINK;
		}
		return values[ordinal];
	}
}
