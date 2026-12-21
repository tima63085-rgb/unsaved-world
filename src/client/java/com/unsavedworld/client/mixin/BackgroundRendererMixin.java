package com.unsavedworld.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.unsavedworld.client.ClientHorrorState;
import net.minecraft.client.render.BackgroundRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BackgroundRenderer.class)
public class BackgroundRendererMixin {
	@Shadow private static float red;
	@Shadow private static float green;
	@Shadow private static float blue;

	@Inject(method = "applyFog", at = @At("TAIL"))
	private static void unsaved$thickenFog(Camera camera, BackgroundRenderer.FogType fogType, float viewDistance, boolean thickFog, float tickDelta, CallbackInfo ci) {
		float f = ClientHorrorState.fogFactor;
		if (f <= 0.01f) return;
		float start = RenderSystem.getShaderFogStart();
		float end = RenderSystem.getShaderFogEnd();
		float targetEnd = MathHelper.lerp(f, end, Math.min(end, 18.0f + (1.0f - f) * 26.0f));
		float targetStart = MathHelper.lerp(f, start, Math.min(start, 2.0f));
		RenderSystem.setShaderFogStart(Math.min(start, targetStart));
		RenderSystem.setShaderFogEnd(Math.min(end, targetEnd));
	}

	@Inject(method = "render", at = @At("TAIL"))
	private static void unsaved$tintFog(Camera camera, float tickDelta, ClientWorld world, int viewDistance, float skyDarkness, CallbackInfo ci) {
		float crimson = ClientHorrorState.crimsonSky;
		float fog = ClientHorrorState.fogFactor;
		if (crimson > 0.01f) {
			red = MathHelper.lerp(crimson * 0.6f, red, 0.32f);
			green = MathHelper.lerp(crimson * 0.6f, green, 0.08f);
			blue = MathHelper.lerp(crimson * 0.6f, blue, 0.10f);
		} else if (fog > 0.1f) {
			float darken = fog * 0.35f;
			red = MathHelper.lerp(darken, red, 0.08f);
			green = MathHelper.lerp(darken, green, 0.08f);
			blue = MathHelper.lerp(darken, blue, 0.10f);
		}
	}
}
