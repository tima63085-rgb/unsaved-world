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
import net.minecraft.block.enums.BedPart;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public class SleepNightmareManager {
	// 02:00 AM in Minecraft day cycle (midnight is 18000)
	private static final long NIGHTMARE_TIME = 18000L;

	public static void triggerNightmare(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state) {
		if (!UnsavedConfig.INSTANCE.sleepNightmare) return;
		if (player.isSleeping()) {
			player.wakeUp(false, true);
		}

		// Force world clock to 02:00 AM
		long currentDay = world.getTimeOfDay() / 24000L;
		world.setTimeOfDay(currentDay * 24000L + NIGHTMARE_TIME);

		state.nightmareCount++;
		state.addDread(8.0f);
		state.addMemory("SLEPT", player.getBlockPos(), world.getTime());

		// Build a safe cobblestone mimic room slightly displaced from the player
		int offsetX = (world.getRandom().nextBoolean() ? 1 : -1) * world.getRandom().nextBetween(48, 84);
		int offsetZ = (world.getRandom().nextBoolean() ? 1 : -1) * world.getRandom().nextBetween(48, 84);
		BlockPos base = player.getBlockPos().add(offsetX, 0, offsetZ);
		int targetY = Math.max(world.getBottomY() + 14, Math.min(player.getBlockY() - 6, 62));
		BlockPos roomCenter = new BlockPos(base.getX(), targetY, base.getZ());

		buildMimicRoom(world, roomCenter, player.getYaw());

		player.teleport(world, roomCenter.getX() + 0.5, roomCenter.getY() + 1.0, roomCenter.getZ() + 0.5, player.getYaw(), 0.0f);
		world.playSound(null, roomCenter, SoundEvents.AMBIENT_CAVE.value(), SoundCategory.AMBIENT, 1.0f, 0.5f);
		world.playSound(null, roomCenter, SoundEvents.BLOCK_WOODEN_DOOR_CLOSE, SoundCategory.BLOCKS, 0.7f, 0.55f);

		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.SCREEN_BLINK, 30, 3, ""));
		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.MIRROR_SNAP, 34, 2, ""));
		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.DREAD_WHISPER, 100, 1, "unsaved_world.whisper.8"));
	}

	private static void buildMimicRoom(ServerWorld world, BlockPos center, float yaw) {
		BlockState wall = Blocks.COBBLESTONE.getDefaultState();
		BlockState floor = Blocks.DEEPSLATE_BRICKS.getDefaultState();
		BlockState air = Blocks.AIR.getDefaultState();

		// 7x5x7 hollow cobble shell
		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				for (int dy = 0; dy <= 4; dy++) {
					BlockPos p = center.add(dx, dy, dz);
					boolean isEdge = Math.abs(dx) == 3 || Math.abs(dz) == 3 || dy == 0 || dy == 4;
					if (dy == 0) {
						world.setBlockState(p, floor, Block.NOTIFY_ALL);
					} else if (isEdge) {
						world.setBlockState(p, wall, Block.NOTIFY_ALL);
					} else {
						world.setBlockState(p, air, Block.NOTIFY_ALL);
					}
				}
			}
		}

		// Red bed in the corner
		BlockPos foot = center.add(-1, 1, 1);
		BlockPos head = foot.offset(Direction.NORTH);
		world.setBlockState(foot, Blocks.RED_BED.getDefaultState().with(BedBlock.FACING, Direction.NORTH).with(BedBlock.PART, BedPart.FOOT), Block.NOTIFY_ALL);
		world.setBlockState(head, Blocks.RED_BED.getDefaultState().with(BedBlock.FACING, Direction.NORTH).with(BedBlock.PART, BedPart.HEAD), Block.NOTIFY_ALL);

		// Dim redstone torch so player can barely see
		world.setBlockState(center.add(2, 2, -2), Blocks.REDSTONE_TORCH.getDefaultState(), Block.NOTIFY_ALL);
		world.setBlockState(center.add(2, 1, -2), Blocks.CRAFTING_TABLE.getDefaultState(), Block.NOTIFY_ALL);

		// Sign telling them they never woke up
		BaseMemoryManager.placeSignAt(world, center.add(0, 1, -2), yaw + 180.0f, "unsaved_world.sign.slept_1", "unsaved_world.sign.slept_2");
		// Sealed iron door frame pointing nowhere (both halves)
		BlockPos ironDoorPos = center.add(-3, 1, 0);
		world.setBlockState(ironDoorPos, Blocks.IRON_DOOR.getDefaultState().with(net.minecraft.block.DoorBlock.HALF, net.minecraft.block.enums.DoubleBlockHalf.LOWER), Block.NOTIFY_ALL);
		world.setBlockState(ironDoorPos.up(), Blocks.IRON_DOOR.getDefaultState().with(net.minecraft.block.DoorBlock.HALF, net.minecraft.block.enums.DoubleBlockHalf.UPPER), Block.NOTIFY_ALL);
	}
}
