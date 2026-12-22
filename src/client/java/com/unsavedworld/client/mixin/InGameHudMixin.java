package com.unsavedworld.client.mixin;

import com.unsavedworld.client.ClientHorrorState;
import net.minecraft.client.gui.hud.InGameHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(InGameHud.class)
public class InGameHudMixin {
	@ModifyVariable(method = "renderHealthBar", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private boolean unsaved$flashHeartsOnFakeCreeper(boolean blinking) {
		if (ClientHorrorState.fakeDamagePulseTicks > 0) {
			return (ClientHorrorState.fakeDamagePulseTicks % 4) < 2;
		}
		return blinking;
	}
}
