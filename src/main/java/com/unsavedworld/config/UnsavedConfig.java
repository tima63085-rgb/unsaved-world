package com.unsavedworld.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.unsavedworld.UnsavedWorldMod;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

public class UnsavedConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("unsaved_world.json");

	public static UnsavedConfig INSTANCE = new UnsavedConfig();

	public int calmDays = 2;
	public boolean calmOverride = false;
	public double intensity = 1.0;

	public boolean baseMemory = true;
	public boolean contextSigns = true;
	public boolean doppelganger = true;
	public boolean impostorMobs = true;
	public boolean uiGaslighting = true;
	public boolean afkPhantom = true;
	public boolean sleepNightmare = true;
	public boolean liminalDecay = true;
	public boolean audioVacuum = true;
	public boolean fakeMessages = true;
	public boolean dreadDamage = true;
	public boolean worldDecay = true;
	public boolean showSanityBar = true;
	public boolean foundHouses = true;
	public boolean distortedMiner = true;
	public boolean finaleEnabled = true;

	public boolean safeAfkMovement = true;
	public boolean allowDoorBreaking = true;
	public boolean allowLiminalStructures = true;
	public boolean allowDestructiveDecay = true;
	public int decayRadius = 18;

	// Finale / ARG meta-horror options
	public boolean showIpInFinale = true;
	public boolean safeIp = false;
	// If false, world is moved to .minecraft/unsaved_backup/ instead of permanently deleted
	public boolean allowWorldDeletion = false;
	public boolean fakeCrashOnFinale = true;

	public static void load() {
		if (Files.exists(PATH)) {
			try (Reader reader = Files.newBufferedReader(PATH)) {
				UnsavedConfig loaded = GSON.fromJson(reader, UnsavedConfig.class);
				if (loaded != null) {
					INSTANCE = loaded;
				}
			} catch (IOException e) {
				UnsavedWorldMod.LOGGER.warn("Failed to read config, using defaults", e);
			}
		} else {
			save();
		}
	}

	public static void save() {
		try {
			Files.createDirectories(PATH.getParent());
			try (Writer writer = Files.newBufferedWriter(PATH)) {
				GSON.toJson(INSTANCE, writer);
			}
		} catch (IOException e) {
			UnsavedWorldMod.LOGGER.warn("Failed to save config", e);
		}
	}
}
