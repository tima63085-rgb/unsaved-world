package com.unsavedworld.sound;

import com.unsavedworld.UnsavedWorldMod;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

public class ModSounds {
	public static final SoundEvent LOW_SANITY_DRONE = register("low_sanity_drone");
	public static final SoundEvent STATIC_GLITCH = register("static_glitch");
	public static final SoundEvent TAPE_CUT = register("tape_cut");
	public static final SoundEvent DISTANT_THUMP = register("distant_thump");
	public static final SoundEvent HEART_THUD = register("heart_thud");

	private static SoundEvent register(String name) {
		Identifier id = UnsavedWorldMod.id(name);
		return Registry.register(Registries.SOUND_EVENT, id, SoundEvent.of(id));
	}

	public static void register() {
		// Static fields trigger registration
	}
}
