package com.unsavedworld.client.mixin;

import com.unsavedworld.client.ClientHorrorState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HandledScreen.class)
public class HandledScreenMixin {
	@Inject(method = "init", at = @At("TAIL"))
	private void unsaved$microJerkCursor(CallbackInfo ci) {
		if (!ClientHorrorState.pendingCursorJerk) return;
		ClientHorrorState.pendingCursorJerk = false;
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.getWindow() == null) return;
		long handle = client.getWindow().getHandle();
		double[] x = new double[1];
		double[] y = new double[1];
		GLFW.glfwGetCursorPos(handle, x, y);
		double dx = (Math.random() < 0.5 ? -1 : 1) * (24 + Math.random() * 28);
		double dy = (Math.random() < 0.5 ? -1 : 1) * (16 + Math.random() * 22);
		double nx = Math.max(8, Math.min(client.getWindow().getWidth() - 8, x[0] + dx));
		double ny = Math.max(8, Math.min(client.getWindow().getHeight() - 8, y[0] + dy));
		GLFW.glfwSetCursorPos(handle, nx, ny);
	}
}
