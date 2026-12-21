package com.unsavedworld.client.mixin;

import com.unsavedworld.client.ClientHorrorState;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InventoryScreen.class)
public class InventoryScreenMixin {
	@Inject(
			method = "drawEntity(Lnet/minecraft/client/gui/DrawContext;IIIIIFFFLnet/minecraft/entity/LivingEntity;)V",
			at = @At("TAIL")
	)
	private static void unsaved$glitchPaperDoll(DrawContext context, int x1, int y1, int x2, int y2, int size, float f, float mouseX, float mouseY, LivingEntity entity, CallbackInfo ci) {
		if (ClientHorrorState.dollGlitchTicks <= 0) return;
		// Flash a dark hollow void directly over the paper doll's head region
		int centerX = (x1 + x2) / 2;
		int headTop = y1 + (y2 - y1) / 6;
		int alpha = (ClientHorrorState.dollGlitchTicks % 10 < 5) ? 235 : 80;
		context.fill(centerX - 11, headTop, centerX + 11, headTop + 20, (alpha << 24) | 0x040305);
		if (ClientHorrorState.dollGlitchTicks % 10 < 5) {
			// Two faint pale staring dots
			context.fill(centerX - 5, headTop + 9, centerX - 3, headTop + 11, 0xFFE6DCDC);
			context.fill(centerX + 3, headTop + 9, centerX + 5, headTop + 11, 0xFFE6DCDC);
		}
	}
}
