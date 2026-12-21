package com.unsavedworld.system;

import com.unsavedworld.config.UnsavedConfig;
import net.minecraft.block.BlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

public class PhantomBodyManager {

	public static void triggerAfkCreep(ServerWorld world, ServerPlayerEntity player) {
		if (!UnsavedConfig.INSTANCE.afkPhantom) return;

		// Turn head slightly toward nearest dark block or directly behind
		BlockPos darkPos = findNearestDarkSpot(world, player.getBlockPos());
		float targetYaw;
		float targetPitch;
		if (darkPos != null) {
			double dx = darkPos.getX() + 0.5 - player.getX();
			double dy = darkPos.getY() + 0.5 - player.getEyeY();
			double dz = darkPos.getZ() + 0.5 - player.getZ();
			double h = Math.sqrt(dx * dx + dz * dz);
			targetYaw = (float) (MathHelper.atan2(dz, dx) * 180.0 / Math.PI) - 90.0f;
			targetPitch = (float) (-(MathHelper.atan2(dy, h) * 180.0 / Math.PI));
		} else {
			targetYaw = player.getYaw() + (world.getRandom().nextBoolean() ? 165.0f : -165.0f);
			targetPitch = 10.0f;
		}

		// Optionally creep 1 short safe step forward
		Vec3d next = player.getPos();
		float rad = targetYaw * ((float) Math.PI / 180.0f);
		double sx = -MathHelper.sin(rad) * 0.65;
		double sz = MathHelper.cos(rad) * 0.65;
		BlockPos checkPos = BlockPos.ofFloored(next.x + sx, next.y, next.z + sz);

		if (isSafeStep(world, checkPos)) {
			player.teleport(world, next.x + sx, next.y, next.z + sz, targetYaw, MathHelper.clamp(targetPitch, -40f, 40f));
		} else {
			player.teleport(world, next.x, next.y, next.z, targetYaw, MathHelper.clamp(targetPitch, -40f, 40f));
		}
		world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_GRAVEL_STEP, SoundCategory.PLAYERS, 0.35f, 0.55f);
	}

	public static boolean slipDirtIntoEmptyHotbar(ServerPlayerEntity player) {
		if (!UnsavedConfig.INSTANCE.uiGaslighting) return false;
		for (int slot = 0; slot < 9; slot++) {
			if (player.getInventory().getStack(slot).isEmpty()) {
				player.getInventory().setStack(slot, new ItemStack(Items.DIRT, 1));
				return true;
			}
		}
		return false;
	}

	private static boolean isSafeStep(ServerWorld world, BlockPos feetPos) {
		if (!world.getBlockState(feetPos).isAir() || !world.getBlockState(feetPos.up()).isAir()) {
			return false;
		}
		if (!UnsavedConfig.INSTANCE.safeAfkMovement) {
			return true;
		}
		BlockState below = world.getBlockState(feetPos.down());
		if (!below.isSolidBlock(world, feetPos.down())) {
			// Allow small drop of 1 block only
			BlockState below2 = world.getBlockState(feetPos.down(2));
			if (!below2.isSolidBlock(world, feetPos.down(2))) {
				return false;
			}
		}
		return below.getFluidState().isEmpty();
	}

	private static BlockPos findNearestDarkSpot(ServerWorld world, BlockPos origin) {
		BlockPos best = null;
		int bestLight = 8;
		for (int dx = -6; dx <= 6; dx += 2) {
			for (int dz = -6; dz <= 6; dz += 2) {
				if (Math.abs(dx) < 2 && Math.abs(dz) < 2) continue;
				BlockPos p = origin.add(dx, 0, dz);
				int light = world.getLightLevel(p);
				if (light < bestLight && world.getBlockState(p).isAir()) {
					bestLight = light;
					best = p;
				}
			}
		}
		return best;
	}
}
