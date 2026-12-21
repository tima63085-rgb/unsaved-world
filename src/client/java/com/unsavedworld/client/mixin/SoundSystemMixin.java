package com.unsavedworld.client.mixin;

import com.unsavedworld.client.ClientHorrorState;
import com.unsavedworld.client.sound.AnomalySoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.SoundSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundSystem.class)
public class SoundSystemMixin {
	@Inject(method = "play(Lnet/minecraft/client/sound/SoundInstance;)V", at = @At("HEAD"), cancellable = true)
	private void unsaved$muteDuringVacuum(SoundInstance sound, CallbackInfo ci) {
		if (ClientHorrorState.isVacuumActive() && !(sound instanceof AnomalySoundInstance)) {
			ci.cancel();
		}
	}

	@Inject(method = "play(Lnet/minecraft/client/sound/SoundInstance;I)V", at = @At("HEAD"), cancellable = true)
	private void unsaved$muteDelayedDuringVacuum(SoundInstance sound, int delay, CallbackInfo ci) {
		if (ClientHorrorState.isVacuumActive() && !(sound instanceof AnomalySoundInstance)) {
			ci.cancel();
		}
	}
}
