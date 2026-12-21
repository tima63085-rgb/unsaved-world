package com.unsavedworld.client.mixin;

import com.unsavedworld.client.ClientHorrorState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.DebugHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Locale;

@Mixin(DebugHud.class)
public class DebugHudMixin {
	@Inject(method = "getLeftText", at = @At("RETURN"))
	private void unsaved$gaslightF3Coords(CallbackInfoReturnable<List<String>> cir) {
		if (ClientHorrorState.stage < 2) return;
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null) return;

		List<String> lines = cir.getReturnValue();
		double fx = client.player.getX() + ClientHorrorState.f3OffsetX;
		double fy = client.player.getY() + ClientHorrorState.f3OffsetY;
		double fz = client.player.getZ() + ClientHorrorState.f3OffsetZ;

		for (int i = 0; i < lines.size(); i++) {
			String line = lines.get(i);
			if (line.startsWith("XYZ: ")) {
				lines.set(i, String.format(Locale.ROOT, "XYZ: %.3f / %.5f / %.3f", fx, fy, fz));
			} else if (line.startsWith("Block: ")) {
				lines.set(i, String.format(Locale.ROOT, "Block: %d %d %d", (int) Math.floor(fx), (int) Math.floor(fy), (int) Math.floor(fz)));
			}
		}

		if (ClientHorrorState.stage >= 3) {
			lines.add("Memory: unsaved");
		}
		if (ClientHorrorState.stage >= 4) {
			lines.add("Observer: nearby");
		}
	}
}
