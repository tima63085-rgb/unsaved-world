package com.unsavedworld.system;

import com.unsavedworld.config.UnsavedConfig;
import com.unsavedworld.state.UnsavedWorldState;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public class LiminalStructureManager {

	public static boolean spawnOldMineshaft(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state) {
		if (!UnsavedConfig.INSTANCE.allowLiminalStructures) return false;
		Direction dir = player.getHorizontalFacing().getOpposite();
		BlockPos start = player.getBlockPos().offset(dir, 5).down(0);
		if (start.getY() > 56) {
			start = new BlockPos(start.getX(), Math.max(world.getBottomY() + 18, 28), start.getZ());
		}

		Direction right = dir.rotateYClockwise();
		BlockState planks = Blocks.OAK_PLANKS.getDefaultState();
		BlockState cobble = Blocks.COBBLESTONE.getDefaultState();
		BlockState fence = Blocks.OAK_FENCE.getDefaultState();
		BlockState air = Blocks.AIR.getDefaultState();

		for (int i = 0; i < 12; i++) {
			BlockPos c = start.offset(dir, i);
			for (int w = -1; w <= 1; w++) {
				for (int h = 0; h <= 3; h++) {
					BlockPos p = c.offset(right, w).up(h);
					if (h == 0) {
						world.setBlockState(p, (i + w) % 2 == 0 ? cobble : planks, Block.NOTIFY_ALL);
					} else if (h == 3 || Math.abs(w) == 2) {
						world.setBlockState(p, cobble, Block.NOTIFY_ALL);
					} else {
						world.setBlockState(p, air, Block.NOTIFY_ALL);
					}
				}
			}
			// Outer side walls
			for (int h = 1; h <= 2; h++) {
				world.setBlockState(c.offset(right, -2).up(h), cobble, Block.NOTIFY_ALL);
				world.setBlockState(c.offset(right, 2).up(h), cobble, Block.NOTIFY_ALL);
			}
			// Support frames every 4 blocks
			if (i % 4 == 1) {
				world.setBlockState(c.offset(right, -1).up(1), fence, Block.NOTIFY_ALL);
				world.setBlockState(c.offset(right, -1).up(2), fence, Block.NOTIFY_ALL);
				world.setBlockState(c.offset(right, 1).up(1), fence, Block.NOTIFY_ALL);
				world.setBlockState(c.offset(right, 1).up(2), fence, Block.NOTIFY_ALL);
				for (int w = -1; w <= 1; w++) {
					world.setBlockState(c.offset(right, w).up(2).up(1), planks, Block.NOTIFY_ALL);
				}
			}
			if (i == 3 || i == 9) {
				world.setBlockState(c.offset(right, 1).up(1), Blocks.TORCH.getDefaultState(), Block.NOTIFY_ALL);
			}
		}

		BaseMemoryManager.placeSignAt(world, start.offset(dir, 2).up(1), dir.asRotation(), "unsaved_world.sign.dug_1", "unsaved_world.sign.dug_2");
		state.liminalStructuresSpawned++;
		state.addMemory("MINED_DEEP", start, world.getTime());
		world.playSound(null, player.getBlockPos(), SoundEvents.AMBIENT_CAVE.value(), SoundCategory.AMBIENT, 0.7f, 0.5f);
		return true;
	}

	public static boolean spawnLiminalCorridor(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state) {
		if (!UnsavedConfig.INSTANCE.allowLiminalStructures || !UnsavedConfig.INSTANCE.liminalDecay) return false;
		Direction dir = player.getHorizontalFacing();
		Direction right = dir.rotateYClockwise();
		BlockPos start = player.getBlockPos().offset(dir, 4);
		if (start.getY() > 40) {
			start = new BlockPos(start.getX(), Math.max(world.getBottomY() + 14, 12), start.getZ());
		}

		BlockState wall = Blocks.LIGHT_GRAY_CONCRETE.getDefaultState();
		BlockState floor = Blocks.SMOOTH_STONE.getDefaultState();
		BlockState ceiling = Blocks.POLISHED_DIORITE.getDefaultState();
		BlockState light = Blocks.SEA_LANTERN.getDefaultState();
		BlockState air = Blocks.AIR.getDefaultState();

		for (int i = 0; i < 18; i++) {
			BlockPos c = start.offset(dir, i);
			// Room widens at end into eerie empty chamber
			int halfWidth = (i >= 11) ? 4 : 2;
			for (int w = -halfWidth - 1; w <= halfWidth + 1; w++) {
				for (int h = -1; h <= 4; h++) {
					BlockPos p = c.offset(right, w).up(h);
					boolean isSide = Math.abs(w) == halfWidth + 1;
					if (h == -1) {
						world.setBlockState(p, floor, Block.NOTIFY_ALL);
					} else if (h == 4) {
						boolean lamp = (w == 0 && i % 5 == 2);
						world.setBlockState(p, lamp ? light : ceiling, Block.NOTIFY_ALL);
					} else if (isSide || i == 17) {
						world.setBlockState(p, wall, Block.NOTIFY_ALL);
					} else {
						world.setBlockState(p, air, Block.NOTIFY_ALL);
					}
				}
			}
			// Occasional pillar inside chamber
			if (i == 13 || i == 15) {
				for (int h = 0; h <= 3; h++) {
					world.setBlockState(c.offset(right, -2).up(h), wall, Block.NOTIFY_ALL);
					world.setBlockState(c.offset(right, 2).up(h), wall, Block.NOTIFY_ALL);
				}
			}
		}

		// Sign at entrance
		BaseMemoryManager.placeSignAt(world, start.offset(dir, 1), dir.getOpposite().asRotation(), "unsaved_world.sign.liminal_1", "unsaved_world.sign.liminal_2");
		state.liminalStructuresSpawned++;
		state.addDread(4.0f);
		state.markDirty();
		world.playSound(null, start, SoundEvents.BLOCK_BEACON_AMBIENT, SoundCategory.AMBIENT, 0.8f, 0.45f);
		return true;
	}
}
