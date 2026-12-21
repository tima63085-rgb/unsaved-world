package com.unsavedworld.system;

import com.unsavedworld.config.UnsavedConfig;
import com.unsavedworld.network.HorrorEffectPayload;
import com.unsavedworld.network.HorrorEffectType;
import com.unsavedworld.state.UnsavedWorldState;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.EnderChestBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;

public class WorldDecayManager {

	public static boolean triggerRandomDecay(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state, int stage) {
		if (!UnsavedConfig.INSTANCE.worldDecay || stage <= 0) return false;
		Random rng = world.getRandom();
		int roll = rng.nextInt(100);

		boolean result;
		if (stage == 1) {
			// Early madness: subtle surface blight or small fire far off
			result = roll < 75 ? triggerSurfaceBlight(world, player, stage) : triggerFire(world, player, stage);
		} else if (stage == 2) {
			if (roll < 35) result = triggerSurfaceBlight(world, player, stage);
			else if (roll < 62) result = triggerSinkhole(world, player, stage);
			else if (roll < 85) result = triggerFire(world, player, stage);
			else result = triggerCaveCollapse(world, player, stage);
		} else if (stage == 3) {
			if (roll < 24) result = triggerSinkhole(world, player, stage);
			else if (roll < 46) result = triggerFire(world, player, stage);
			else if (roll < 68) result = triggerExplosion(world, player, stage);
			else if (roll < 86) result = triggerFissure(world, player, stage);
			else result = triggerCaveCollapse(world, player, stage);
		} else {
			// Stage 4 (sanity < 20): full breakdown
			if (roll < 22) result = triggerExplosion(world, player, stage);
			else if (roll < 44) result = triggerSinkhole(world, player, stage);
			else if (roll < 64) result = triggerFissure(world, player, stage);
			else if (roll < 82) result = triggerFire(world, player, stage);
			else if (roll < 92) result = triggerCaveCollapse(world, player, stage);
			else result = triggerSurfaceBlight(world, player, stage);
		}

		if (result) {
			state.addSanity(-1.2f);
		}
		return result;
	}

	public static boolean triggerSinkhole(ServerWorld world, ServerPlayerEntity player, int stage) {
		if (!UnsavedConfig.INSTANCE.worldDecay) return false;
		Random rng = world.getRandom();
		BlockPos center = pickSurfaceSpot(world, player, rng, stage >= 4 ? 4 : 6, Math.max(8, UnsavedConfig.INSTANCE.decayRadius));
		if (center == null) return false;

		int radius = stage >= 4 ? rng.nextBetween(2, 4) : rng.nextBetween(2, 3);
		int depth = stage >= 4 ? rng.nextBetween(5, 9) : rng.nextBetween(3, 6);
		boolean destructive = UnsavedConfig.INSTANCE.allowDestructiveDecay;

		if (!destructive) {
			world.playSound(null, center, SoundEvents.BLOCK_GRAVEL_BREAK, SoundCategory.BLOCKS, 1.0f, 0.55f);
			world.spawnParticles(ParticleTypes.LARGE_SMOKE, center.getX() + 0.5, center.getY() + 0.8, center.getZ() + 0.5, 24, radius * 0.5, 0.6, radius * 0.5, 0.03);
			return true;
		}

		int removed = 0;
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				double dist = Math.sqrt(dx * dx + dz * dz);
				if (dist > radius + (rng.nextDouble() - 0.5) * 0.9) continue;

				int colDepth = Math.max(2, (int) Math.round(depth * (1.0 - dist / (radius + 1.2))));
				for (int dy = 0; dy < colDepth; dy++) {
					BlockPos p = center.add(dx, -dy, dz);
					BlockState bs = world.getBlockState(p);
					if (bs.isAir() || !canDecayBreak(world, p, bs)) continue;
					world.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
					removed++;
				}

				// Corrupt rim edges for ragged collapsed look
				BlockPos rim = center.add(dx, -colDepth, dz);
				BlockState rimState = world.getBlockState(rim);
				if (canDecayBreak(world, rim, rimState) && !rimState.isAir()) {
					BlockState cracked = (stage >= 4 && rng.nextFloat() < 0.25f)
							? Blocks.MAGMA_BLOCK.getDefaultState()
							: (rng.nextBoolean() ? Blocks.GRAVEL.getDefaultState() : Blocks.COARSE_DIRT.getDefaultState());
					world.setBlockState(rim, cracked, Block.NOTIFY_ALL);
				}
			}
		}

		if (removed == 0) return false;
		world.playSound(null, center, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.BLOCKS, 0.7f, 0.45f);
		world.playSound(null, center, SoundEvents.BLOCK_GRAVEL_BREAK, SoundCategory.BLOCKS, 1.0f, 0.55f);
		world.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5, 28, radius * 0.55, 0.8, radius * 0.55, 0.04);
		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.MIRROR_SNAP, 16, 1, ""));
		return true;
	}

	public static boolean triggerFire(ServerWorld world, ServerPlayerEntity player, int stage) {
		if (!UnsavedConfig.INSTANCE.worldDecay) return false;
		Random rng = world.getRandom();
		BlockPos origin = pickSurfaceSpot(world, player, rng, 6, Math.max(10, UnsavedConfig.INSTANCE.decayRadius));
		if (origin == null) return false;

		int fires = Math.min(8, 2 + stage);
		int placed = 0;
		for (int i = 0; i < fires * 4 && placed < fires; i++) {
			BlockPos p = origin.add(rng.nextBetween(-4, 4), rng.nextBetween(-2, 3), rng.nextBetween(-4, 4));
			BlockState below = world.getBlockState(p.down());
			if (world.getBlockState(p).isAir() && below.isSolidBlock(world, p.down()) && canDecayBreak(world, p.down(), below)) {
				if (UnsavedConfig.INSTANCE.allowDestructiveDecay) {
					world.setBlockState(p, Blocks.FIRE.getDefaultState(), Block.NOTIFY_ALL);
					if (stage >= 3 && rng.nextFloat() < 0.35f) {
						world.setBlockState(p.down(), Blocks.NETHERRACK.getDefaultState(), Block.NOTIFY_ALL);
					}
				} else {
					world.spawnParticles(ParticleTypes.FLAME, p.getX() + 0.5, p.getY() + 0.3, p.getZ() + 0.5, 12, 0.3, 0.4, 0.3, 0.02);
				}
				placed++;
			}
		}

		if (placed == 0) return false;
		world.playSound(null, origin, SoundEvents.ITEM_FIRECHARGE_USE, SoundCategory.BLOCKS, 0.9f, 0.65f);
		world.spawnParticles(ParticleTypes.LARGE_SMOKE, origin.getX() + 0.5, origin.getY() + 1.0, origin.getZ() + 0.5, 22, 1.5, 0.8, 1.5, 0.03);
		return true;
	}

	public static boolean triggerExplosion(ServerWorld world, ServerPlayerEntity player, int stage) {
		if (!UnsavedConfig.INSTANCE.worldDecay) return false;
		Random rng = world.getRandom();
		BlockPos spot = pickSurfaceSpot(world, player, rng, stage >= 4 ? 7 : 10, Math.max(12, UnsavedConfig.INSTANCE.decayRadius + 4));
		if (spot == null) return false;

		if (UnsavedConfig.INSTANCE.allowDestructiveDecay) {
			float power = Math.min(3.5f, 1.7f + stage * 0.45f);
			boolean createFire = stage >= 3 && rng.nextFloat() < 0.5f;
			World.ExplosionSourceType type = UnsavedConfig.INSTANCE.dreadDamage
					? World.ExplosionSourceType.TNT
					: World.ExplosionSourceType.NONE;
			world.createExplosion(null, spot.getX() + 0.5, spot.getY() + 0.5, spot.getZ() + 0.5, power, createFire, type);
		} else {
			world.playSound(null, spot, SoundEvents.ENTITY_GENERIC_EXPLODE.value(), SoundCategory.BLOCKS, 1.0f, 0.6f);
			world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, spot.getX() + 0.5, spot.getY() + 0.5, spot.getZ() + 0.5, 1, 0, 0, 0, 0);
		}

		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.MIRROR_SNAP, 20, 2, ""));
		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.SCREEN_BLINK, 8, 1, ""));
		return true;
	}

	public static boolean triggerFissure(ServerWorld world, ServerPlayerEntity player, int stage) {
		if (!UnsavedConfig.INSTANCE.worldDecay) return false;
		Random rng = world.getRandom();
		BlockPos start = pickSurfaceSpot(world, player, rng, 5, Math.max(10, UnsavedConfig.INSTANCE.decayRadius));
		if (start == null) return false;

		Direction dir = Direction.Type.HORIZONTAL.random(rng);
		Direction side = dir.rotateYClockwise();
		int length = stage >= 4 ? rng.nextBetween(10, 15) : rng.nextBetween(7, 11);
		int baseDepth = stage >= 4 ? rng.nextBetween(6, 9) : rng.nextBetween(4, 6);

		if (!UnsavedConfig.INSTANCE.allowDestructiveDecay) {
			world.playSound(null, start, SoundEvents.ENTITY_WARDEN_DIG, SoundCategory.BLOCKS, 0.9f, 0.55f);
			world.spawnParticles(ParticleTypes.LARGE_SMOKE, start.getX() + 0.5, start.getY() + 0.6, start.getZ() + 0.5, 25, 2.0, 0.4, 2.0, 0.02);
			return true;
		}

		int lateral = 0;
		int carved = 0;
		for (int i = 0; i < length; i++) {
			if (rng.nextFloat() < 0.35f) {
				lateral += rng.nextBoolean() ? 1 : -1;
				lateral = Math.max(-2, Math.min(2, lateral));
			}
			BlockPos slice = start.offset(dir, i).offset(side, lateral);
			int width = (i > 1 && i < length - 2 && rng.nextFloat() < 0.45f) ? 1 : 0;
			int sliceDepth = Math.max(3, baseDepth + rng.nextBetween(-1, 2));

			for (int w = 0; w <= width; w++) {
				for (int dy = 1; dy >= -sliceDepth; dy--) {
					BlockPos p = slice.offset(side, w).up(dy);
					BlockState bs = world.getBlockState(p);
					if (bs.isAir() || !canDecayBreak(world, p, bs)) continue;
					world.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
					carved++;
				}
				BlockPos floor = slice.offset(side, w).down(sliceDepth + 1);
				BlockState floorState = world.getBlockState(floor);
				if (canDecayBreak(world, floor, floorState) && !floorState.isAir()) {
					if (stage >= 4 && rng.nextFloat() < 0.25f) {
						world.setBlockState(floor, Blocks.LAVA.getDefaultState(), Block.NOTIFY_ALL);
					} else if (stage >= 3 && rng.nextFloat() < 0.45f) {
						world.setBlockState(floor, Blocks.MAGMA_BLOCK.getDefaultState(), Block.NOTIFY_ALL);
					} else {
						world.setBlockState(floor, Blocks.COBBLED_DEEPSLATE.getDefaultState(), Block.NOTIFY_ALL);
					}
				}
			}
		}

		if (carved == 0) return false;
		world.playSound(null, start, SoundEvents.ENTITY_WARDEN_DIG, SoundCategory.BLOCKS, 1.0f, 0.45f);
		world.playSound(null, start, SoundEvents.BLOCK_DEEPSLATE_BREAK, SoundCategory.BLOCKS, 1.0f, 0.5f);
		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.MIRROR_SNAP, 22, 2, ""));
		return true;
	}

	public static boolean triggerSurfaceBlight(ServerWorld world, ServerPlayerEntity player, int stage) {
		if (!UnsavedConfig.INSTANCE.worldDecay) return false;
		Random rng = world.getRandom();
		BlockPos center = pickSurfaceSpot(world, player, rng, 3, Math.max(8, UnsavedConfig.INSTANCE.decayRadius));
		if (center == null) return false;

		int radius = 2 + Math.min(4, stage);
		int changed = 0;
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				if (dx * dx + dz * dz > radius * radius + rng.nextInt(3)) continue;
				for (int dy = -2; dy <= 2; dy++) {
					BlockPos p = center.add(dx, dy, dz);
					BlockState bs = world.getBlockState(p);
					if (bs.isAir() || !canDecayBreak(world, p, bs)) continue;
					if (!world.getBlockState(p.up()).isAir()) continue;
					BlockState replacement = pickBlightReplacement(bs, stage, rng);
					if (replacement != null && !replacement.equals(bs)) {
						if (UnsavedConfig.INSTANCE.allowDestructiveDecay) {
							world.setBlockState(p, replacement, Block.NOTIFY_ALL);
						}
						changed++;
					}
					break;
				}
			}
		}

		if (changed == 0) return false;
		world.playSound(null, center, SoundEvents.BLOCK_SOUL_SOIL_BREAK, SoundCategory.BLOCKS, 0.85f, 0.5f);
		world.spawnParticles(ParticleTypes.ASH, center.getX() + 0.5, center.getY() + 1.0, center.getZ() + 0.5, 30, radius * 0.6, 0.6, radius * 0.6, 0.02);
		return true;
	}

	public static boolean triggerCaveCollapse(ServerWorld world, ServerPlayerEntity player, int stage) {
		if (!UnsavedConfig.INSTANCE.worldDecay) return false;
		Random rng = world.getRandom();
		BlockPos base = player.getBlockPos();
		int spawned = 0;

		for (int i = 0; i < 4 + stage; i++) {
			int dx = rng.nextBetween(-5, 5);
			int dz = rng.nextBetween(-5, 5);
			if (Math.abs(dx) < 2 && Math.abs(dz) < 2) continue;
			for (int dy = 3; dy <= 9; dy++) {
				BlockPos p = base.add(dx, dy, dz);
				BlockState bs = world.getBlockState(p);
				if (!bs.isAir() && canDecayBreak(world, p, bs) && world.getBlockState(p.down()).isAir()) {
					if (UnsavedConfig.INSTANCE.allowDestructiveDecay) {
						BlockState falling = rng.nextBoolean() ? Blocks.GRAVEL.getDefaultState() : Blocks.COBBLESTONE.getDefaultState();
						world.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
						FallingBlockEntity.spawnFromBlock(world, p, falling);
					} else {
						world.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0.02);
					}
					spawned++;
					break;
				}
			}
		}

		if (spawned == 0) {
			// Fallback to sinkhole on open surface
			return triggerSinkhole(world, player, stage);
		}
		world.playSound(null, base, SoundEvents.BLOCK_GRAVEL_FALL, SoundCategory.BLOCKS, 1.0f, 0.55f);
		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.MIRROR_SNAP, 14, 1, ""));
		return true;
	}

	private static BlockState pickBlightReplacement(BlockState original, int stage, Random rng) {
		Block b = original.getBlock();
		if (b == Blocks.GRASS_BLOCK || b == Blocks.DIRT) {
			if (stage >= 4 && rng.nextFloat() < 0.16f) return Blocks.MAGMA_BLOCK.getDefaultState();
			if (stage >= 3 && rng.nextFloat() < 0.3f) return Blocks.BLACKSTONE.getDefaultState();
			if (rng.nextFloat() < 0.45f) return Blocks.COARSE_DIRT.getDefaultState();
			return rng.nextBoolean() ? Blocks.PODZOL.getDefaultState() : Blocks.GRAVEL.getDefaultState();
		}
		if (b == Blocks.STONE || b == Blocks.DEEPSLATE || b == Blocks.ANDESITE || b == Blocks.DIORITE || b == Blocks.GRANITE) {
			if (stage >= 4 && rng.nextFloat() < 0.2f) return Blocks.MAGMA_BLOCK.getDefaultState();
			return rng.nextBoolean() ? Blocks.COBBLED_DEEPSLATE.getDefaultState() : Blocks.GRAVEL.getDefaultState();
		}
		if (b == Blocks.SAND) {
			return Blocks.GRAVEL.getDefaultState();
		}
		if (stage >= 3 && (b == Blocks.OAK_LEAVES || b == Blocks.BIRCH_LEAVES || b == Blocks.SPRUCE_LEAVES)) {
			return Blocks.AIR.getDefaultState();
		}
		return null;
	}

	private static BlockPos pickSurfaceSpot(ServerWorld world, ServerPlayerEntity player, Random rng, int minDist, int maxDist) {
		BlockPos origin = player.getBlockPos();
		for (int attempt = 0; attempt < 28; attempt++) {
			double angle = rng.nextDouble() * Math.PI * 2.0;
			double dist = minDist + rng.nextDouble() * Math.max(1, maxDist - minDist);
			int x = origin.getX() + (int) Math.round(Math.cos(angle) * dist);
			int z = origin.getZ() + (int) Math.round(Math.sin(angle) * dist);
			for (int dy = 5; dy >= -6; dy--) {
				BlockPos p = new BlockPos(x, origin.getY() + dy, z);
				BlockState bs = world.getBlockState(p);
				if (!bs.isAir() && bs.isSolidBlock(world, p) && world.getBlockState(p.up()).isAir() && canDecayBreak(world, p, bs)) {
					return p;
				}
			}
		}
		return null;
	}

	private static boolean canDecayBreak(ServerWorld world, BlockPos pos, BlockState state) {
		Block b = state.getBlock();
		if (state.getHardness(world, pos) < 0) return false;
		if (b == Blocks.BEDROCK || b == Blocks.OBSIDIAN || b == Blocks.CRYING_OBSIDIAN
				|| b == Blocks.END_PORTAL_FRAME || b == Blocks.NETHER_PORTAL
				|| b == Blocks.REINFORCED_DEEPSLATE || b == Blocks.SPAWNER) {
			return false;
		}
		// Never silently delete player storage or beds
		return !(b instanceof ChestBlock
				|| b instanceof EnderChestBlock
				|| b instanceof ShulkerBoxBlock
				|| b instanceof BedBlock
				|| b == Blocks.BARREL
				|| b == Blocks.CRAFTING_TABLE
				|| b == Blocks.FURNACE
				|| b == Blocks.BLAST_FURNACE
				|| b == Blocks.SMOKER
				|| b == Blocks.ENCHANTING_TABLE
				|| b == Blocks.ANVIL
				|| b == Blocks.CHIPPED_ANVIL
				|| b == Blocks.DAMAGED_ANVIL
				|| b == Blocks.JUKEBOX);
	}
}
