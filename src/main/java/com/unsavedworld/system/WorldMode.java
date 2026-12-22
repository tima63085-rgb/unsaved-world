package com.unsavedworld.system;

import net.minecraft.server.MinecraftServer;

/**
 * Detects whether the mod is running in true single-player, Open-to-LAN,
 * or on a dedicated/hosted multiplayer server so features adapt automatically.
 */
public enum WorldMode {
	SINGLEPLAYER,
	LAN,
	DEDICATED;

	public static WorldMode detect(MinecraftServer server) {
		if (server == null) return SINGLEPLAYER;
		if (!server.isDedicated()) {
			return server.isRemote() ? LAN : SINGLEPLAYER;
		}
		return DEDICATED;
	}

	public boolean isMultiplayer() {
		return this == LAN || this == DEDICATED;
	}

	public boolean canModifyServerWorldFolder() {
		// Only true single-player worlds may be quarantined/removed on the 0% finale.
		return this == SINGLEPLAYER;
	}
}
