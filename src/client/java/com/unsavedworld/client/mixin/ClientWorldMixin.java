package com.unsavedworld.client.mixin;

import com.unsavedworld.client.ClientHorrorState;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientWorld.class)
public class ClientWorldMixin {
	@Inject(method = "getSkyColor", at = @At("RETURN"), cancellable = true)
	private void unsaved$crimsonSky(Vec3d cameraPos, float tickDelta, CallbackInfoReturnable<Vec3d> cir) {
		float c = ClientHorrorState.crimsonSky;
		if (c <= 0.01f) return;
		Vec3d base = cir.getReturnValue();
		double r = MathHelper.lerp(c * 0.72, base.x, 0.38);
		double g = MathHelper.lerp(c * 0.72, base.y, 0.06);
		double b = MathHelper.lerp(c * 0.72, base.z, 0.08);
		cir.setReturnValue(new Vec3d(r, g, b));
	}

	@Inject(method = "getCloudsColor", at = @At("RETURN"), cancellable = true)
	private void unsaved$darkenClouds(float tickDelta, CallbackInfoReturnable<Vec3d> cir) {
		float c = ClientHorrorState.crimsonSky;
		if (c <= 0.01f) return;
		Vec3d base = cir.getReturnValue();
		double r = MathHelper.lerp(c * 0.65, base.x, 0.24);
		double g = MathHelper.lerp(c * 0.65, base.y, 0.09);
		double b = MathHelper.lerp(c * 0.65, base.z, 0.11);
		cir.setReturnValue(new Vec3d(r, g, b));
	}
}
