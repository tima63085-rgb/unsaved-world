package com.unsavedworld.client.mixin;

import com.unsavedworld.client.ClientHorrorState;
import net.minecraft.client.item.CompassAnglePredicateProvider;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(CompassAnglePredicateProvider.class)
public class CompassAnglePredicateMixin {
	@Inject(method = "unclampedCall", at = @At("RETURN"), cancellable = true)
	private void unsaved$driftCompass(ItemStack stack, ClientWorld world, LivingEntity entity, int seed, CallbackInfoReturnable<Float> cir) {
		if (ClientHorrorState.stage < 2 || Math.abs(ClientHorrorState.compassDrift) < 0.001f) return;
		float val = cir.getReturnValue() + ClientHorrorState.compassDrift;
		cir.setReturnValue(((val % 1.0f) + 1.0f) % 1.0f);
	}
}
