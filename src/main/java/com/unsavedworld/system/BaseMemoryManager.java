package com.unsavedworld.system;

import com.unsavedworld.config.UnsavedConfig;
import com.unsavedworld.state.UnsavedWorldState;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.SignBlock;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.block.entity.SignText;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.RotationPropertyHelper;
import net.minecraft.util.math.random.Random;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class BaseMemoryManager {
	private static final Set<Item> SUBTLE_TAKE_ITEMS = Set.of(
			Items.COAL, Items.CHARCOAL, Items.TORCH, Items.IRON_NUGGET,
			Items.STICK, Items.COBBLESTONE, Items.OAK_PLANKS, Items.WHEAT_SEEDS
	);

	public static boolean triggerBaseMutation(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state, int stage) {
		if (!UnsavedConfig.INSTANCE.baseMemory) return false;
		BlockPos origin = state.basePos != null ? state.basePos : player.getBlockPos();
		Random rng = world.getRandom();
		int radius = 12;

		List<Runnable> actions = new ArrayList<>();
		List<BlockPos> doors = new ArrayList<>();
		List<BlockPos> torches = new ArrayList<>();
		List<BlockPos> chests = new ArrayList<>();

		for (BlockPos pos : BlockPos.iterate(origin.add(-radius, -2, -radius), origin.add(radius, 4, radius))) {
			BlockState bs = world.getBlockState(pos);
			Block block = bs.getBlock();
			if (doors.size() < 12 && (block instanceof DoorBlock || block instanceof TrapdoorBlock)) {
				doors.add(pos.toImmutable());
			} else if (torches.size() < 12 && block == Blocks.TORCH) {
				torches.add(pos.toImmutable());
			} else if (chests.size() < 12 && block instanceof ChestBlock) {
				chests.add(pos.toImmutable());
			}
			if (doors.size() >= 12 && torches.size() >= 12 && chests.size() >= 12) {
				break;
			}
		}

		if (!doors.isEmpty()) {
			actions.add(() -> {
				BlockPos p = doors.get(rng.nextInt(doors.size()));
				BlockState bs = world.getBlockState(p);
				if (bs.contains(Properties.OPEN)) {
					world.setBlockState(p, bs.cycle(Properties.OPEN), Block.NOTIFY_ALL);
					world.playSound(null, p, SoundEvents.BLOCK_WOODEN_DOOR_OPEN, SoundCategory.BLOCKS, 0.3f, 0.65f);
				}
			});
		}

		if (!torches.isEmpty()) {
			actions.add(() -> {
				BlockPos p = torches.get(rng.nextInt(torches.size()));
				if (stage >= 3 && rng.nextBoolean()) {
					// Extinguish torch silently
					world.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
					world.playSound(null, p, SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, 0.25f, 0.7f);
				} else {
					// Move torch 1 block sideways if air + solid support beneath
					Direction[] dirs = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
					for (Direction d : dirs) {
						BlockPos target = p.offset(d);
						if (world.getBlockState(target).isAir() && world.getBlockState(target.down()).isSolidBlock(world, target.down())) {
							world.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
							world.setBlockState(target, Blocks.TORCH.getDefaultState(), Block.NOTIFY_ALL);
							break;
						}
					}
				}
			});
		}

		if (!chests.isEmpty()) {
			actions.add(() -> {
				BlockPos p = chests.get(rng.nextInt(chests.size()));
				BlockEntity be = world.getBlockEntity(p);
				if (be instanceof ChestBlockEntity chest) {
					for (int i = 0; i < chest.size(); i++) {
						ItemStack stack = chest.getStack(i);
						if (!stack.isEmpty() && SUBTLE_TAKE_ITEMS.contains(stack.getItem())) {
							stack.decrement(1);
							chest.markDirty();
							state.addMemory("OPENED_CHEST", p, world.getTime());
							return;
						}
					}
					// If no mundane item found, leave 1 dirt in an empty slot
					for (int i = 0; i < chest.size(); i++) {
						if (chest.getStack(i).isEmpty()) {
							chest.setStack(i, new ItemStack(Items.DIRT, 1));
							chest.markDirty();
							return;
						}
					}
				}
			});
		}

		if (UnsavedConfig.INSTANCE.contextSigns) {
			actions.add(() -> placeContextSignNear(world, origin, player, state, rng));
		}

		if (actions.isEmpty()) return false;
		actions.get(rng.nextInt(actions.size())).run();
		return true;
	}

	public static boolean placeContextSignNear(ServerWorld world, BlockPos origin, ServerPlayerEntity player, UnsavedWorldState state, Random rng) {
		BlockPos spot = findSignSpot(world, origin, rng);
		if (spot == null) return false;

		int rotation = RotationPropertyHelper.fromYaw(player.getYaw() + 180.0f);
		BlockState signState = Blocks.OAK_SIGN.getDefaultState().with(SignBlock.ROTATION, rotation);
		world.setBlockState(spot, signState, Block.NOTIFY_ALL);

		BlockEntity be = world.getBlockEntity(spot);
		if (be instanceof SignBlockEntity sign) {
			Text[] lines = pickLinesForMemory(state.latestMemory(), rng);
			SignText text = new SignText()
					.withMessage(0, lines[0])
					.withMessage(1, lines[1])
					.withMessage(2, lines[2])
					.withMessage(3, lines[3]);
			sign.setText(text, true);
			sign.setText(text, false);
			sign.markDirty();
			world.updateListeners(spot, signState, signState, Block.NOTIFY_ALL);
			return true;
		}
		return false;
	}

	public static void placeSignAt(ServerWorld world, BlockPos pos, float yaw, String key1, String key2) {
		if (!world.getBlockState(pos).isAir()) return;
		if (!world.getBlockState(pos.down()).isSolidBlock(world, pos.down())) return;
		int rotation = RotationPropertyHelper.fromYaw(yaw);
		BlockState signState = Blocks.OAK_SIGN.getDefaultState().with(SignBlock.ROTATION, rotation);
		world.setBlockState(pos, signState, Block.NOTIFY_ALL);
		if (world.getBlockEntity(pos) instanceof SignBlockEntity sign) {
			SignText text = new SignText()
					.withMessage(0, Text.empty())
					.withMessage(1, Text.translatable(key1))
					.withMessage(2, Text.translatable(key2))
					.withMessage(3, Text.empty());
			sign.setText(text, true);
			sign.setText(text, false);
			sign.markDirty();
			world.updateListeners(pos, signState, signState, Block.NOTIFY_ALL);
		}
	}

	private static BlockPos findSignSpot(ServerWorld world, BlockPos origin, Random rng) {
		for (int attempt = 0; attempt < 24; attempt++) {
			int dx = rng.nextBetween(-7, 7);
			int dz = rng.nextBetween(-7, 7);
			if (Math.abs(dx) < 2 && Math.abs(dz) < 2) continue;
			for (int dy = -2; dy <= 3; dy++) {
				BlockPos p = origin.add(dx, dy, dz);
				if (world.getBlockState(p).isAir() && world.getBlockState(p.down()).isSolidBlock(world, p.down())) {
					return p;
				}
			}
		}
		return null;
	}

	private static Text[] pickLinesForMemory(UnsavedWorldState.MemoryEvent mem, Random rng) {
		if (rng.nextFloat() < 0.2f) {
			return new Text[]{Text.empty(), Text.translatable("unsaved_world.sign.dot"), Text.empty(), Text.empty()};
		}
		if (mem == null) {
			return new Text[]{
					Text.empty(),
					Text.translatable("unsaved_world.sign.exit_1"),
					Text.translatable("unsaved_world.sign.exit_2"),
					Text.empty()
			};
		}
		return switch (mem.kind()) {
			case "LEFT_TORCH" -> pair("unsaved_world.sign.left_torch_1", "unsaved_world.sign.left_torch_2");
			case "NEAR_LAVA" -> pair("unsaved_world.sign.near_lava_1", "unsaved_world.sign.near_lava_2");
			case "OPENED_CHEST" -> pair("unsaved_world.sign.chest_1", "unsaved_world.sign.chest_2");
			case "MINED_DEEP" -> pair("unsaved_world.sign.dug_1", "unsaved_world.sign.dug_2");
			case "TOOK_DAMAGE" -> pair("unsaved_world.sign.hurt_1", "unsaved_world.sign.hurt_2");
			case "SLEPT" -> pair("unsaved_world.sign.slept_1", "unsaved_world.sign.slept_2");
			case "SAW_DOUBLE" -> pair("unsaved_world.sign.seen_1", "unsaved_world.sign.seen_2");
			default -> pair("unsaved_world.sign.door_1", "unsaved_world.sign.door_2");
		};
	}

	private static Text[] pair(String k1, String k2) {
		return new Text[]{Text.empty(), Text.translatable(k1), Text.translatable(k2), Text.empty()};
	}
}
