package com.unsavedworld.client.mixin;

import com.unsavedworld.client.ClientHorrorState;
import net.minecraft.client.render.Camera;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public class CameraMixin {
	@Shadow @Final private Quaternionf rotation;

	@Inject(method = "setRotation", at = @At("TAIL"))
	private void unsaved$applyMirrorRoll(float yaw, float pitch, CallbackInfo ci) {
		float roll = ClientHorrorState.getMirrorRollDegrees();
		if (Math.abs(roll) > 0.01f) {
			this.rotation.rotateZ((float) Math.toRadians(roll));
		}
	}
}
