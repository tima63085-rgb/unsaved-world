package com.unsavedworld.client.sound;

import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.math.random.Random;

/**
 * Sound instance that intentionally pierces through the Audio Vacuum silence.
 */
public class AnomalySoundInstance extends PositionedSoundInstance {
	public AnomalySoundInstance(SoundEvent sound, SoundCategory category, float volume, float pitch, double x, double y, double z) {
		super(sound, category, volume, pitch, Random.create(), x, y, z);
	}
}
