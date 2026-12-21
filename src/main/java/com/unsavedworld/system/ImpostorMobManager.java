package com.unsavedworld.system;

import com.unsavedworld.config.UnsavedConfig;
import com.unsavedworld.network.HorrorEffectPayload;
import com.unsavedworld.network.HorrorEffectType;
import com.unsavedworld.state.UnsavedWorldState;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;

import java.util.Iterator;
import java.util.List;
import java.util.UUID;

public class ImpostorMobManager {

	public static boolean markNearbyMob(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state) {
		if (!UnsavedConfig.INSTANCE.impostorMobs) return false;
		Box box = player.getBoundingBox().expand(28.0);
		List<AnimalEntity> candidates = world.getEntitiesByClass(
				AnimalEntity.class,
				box,
				e -> e.isAlive() && !state.impostorMobs.contains(e.getUuid())
		);
		if (candidates.isEmpty()) return false;
		AnimalEntity chosen = candidates.get(world.getRandom().nextInt(candidates.size()));
		state.impostorMobs.add(chosen.getUuid());
		state.markDirty();
		return true;
	}

	public static void tickImpostors(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state) {
		if (state.impostorMobs.isEmpty()) return;
		Iterator<UUID> it = state.impostorMobs.iterator();
		while (it.hasNext()) {
			UUID id = it.next();
			Entity entity = world.getEntity(id);
			if (!(entity instanceof PassiveEntity mob) || !mob.isAlive()) {
				it.remove();
				state.markDirty();
				continue;
			}
			if (mob.squaredDistanceTo(player) > 64 * 64) {
				continue;
			}
			// Always lock gaze straight onto the player's eyes
			mob.getNavigation().stop();
			double dx = player.getX() - mob.getX();
			double dy = player.getEyeY() - mob.getEyeY();
			double dz = player.getZ() - mob.getZ();
			double horiz = Math.sqrt(dx * dx + dz * dz);
			float yaw = (float) (MathHelper.atan2(dz, dx) * 180.0 / Math.PI) - 90.0f;
			float pitch = (float) (-(MathHelper.atan2(dy, horiz) * 180.0 / Math.PI));
			mob.setHeadYaw(yaw);
			mob.setBodyYaw(yaw);
			mob.setYaw(yaw);
			mob.setPitch(pitch);
		}
	}

	public static boolean handleImpostorHitOrKill(ServerWorld world, LivingEntity target, ServerPlayerEntity player, boolean isDeath) {
		UnsavedWorldState state = UnsavedWorldState.get(world);
		if (!state.impostorMobs.contains(target.getUuid())) return false;

		world.playSound(null, target.getBlockPos(), SoundEvents.ENTITY_VILLAGER_HURT, SoundCategory.HOSTILE, 0.85f, 0.35f);
		world.playSound(null, target.getBlockPos(), SoundEvents.AMBIENT_CAVE.value(), SoundCategory.AMBIENT, 0.7f, 0.45f);
		world.spawnParticles(ParticleTypes.SMOKE, target.getX(), target.getY() + 0.6, target.getZ(), 16, 0.3, 0.4, 0.3, 0.02);

		target.dropStack(new ItemStack(Items.BONE, 2 + world.getRandom().nextInt(2)));
		target.dropStack(new ItemStack(Items.ROTTEN_FLESH, 1 + world.getRandom().nextInt(2)));
		state.impostorMobs.remove(target.getUuid());
		state.addDread(6.0f);
		state.addMemory("TOOK_DAMAGE", target.getBlockPos(), world.getTime());
		state.markDirty();

		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.SCREEN_BLINK, 10, 2, ""));
		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.MIRROR_SNAP, 20, 1, ""));

		if (!isDeath) {
			target.discard();
		}
		return true;
	}
}
