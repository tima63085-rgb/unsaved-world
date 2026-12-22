package com.unsavedworld.system;

import com.unsavedworld.config.UnsavedConfig;
import com.unsavedworld.entity.FormerOwnerEntity;
import com.unsavedworld.entity.ModEntities;
import com.unsavedworld.state.UnsavedWorldState;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.enums.BedPart;
import net.minecraft.block.enums.DoubleBlockHalf;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.WrittenBookContentComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.RawFilteredPair;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class HouseStructureManager {
	public static final int TYPE_INTACT = 0;
	public static final int TYPE_BURNING = 1;
	public static final int TYPE_CUTOFF = 2;
	public static final int TYPE_MIMIC = 3;

	public static final Map<UUID, String> PLAYER_LOCALES = new ConcurrentHashMap<>();

	public static void setPlayerLocale(UUID playerId, String lang) {
		PLAYER_LOCALES.put(playerId, (lang != null && lang.startsWith("ru")) ? "ru_ru" : "en_us");
	}

	public static String getPlayerLocale(ServerPlayerEntity player) {
		return PLAYER_LOCALES.getOrDefault(player.getUuid(), "ru_ru");
	}

	public static boolean spawnHouseNear(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state, int type) {
		if (!UnsavedConfig.INSTANCE.foundHouses) return false;
		Random rng = world.getRandom();
		BlockPos spot = pickFlatSpot(world, player, state.basePos, rng, 18, 34);
		if (spot == null) return false;

		Direction doorFacing = Direction.Type.HORIZONTAL.random(rng);
		buildHouse(world, spot, doorFacing, type, rng, getPlayerLocale(player));
		state.houses.add(new UnsavedWorldState.HouseRecord(spot, type, (int) doorFacing.asRotation(), false));
		state.markDirty();
		return true;
	}

	public static void tickHouseEncounters(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state) {
		if (state.houses.isEmpty() || state.finaleActive) return;
		for (UnsavedWorldState.HouseRecord house : state.houses) {
			if (house.type != TYPE_INTACT || house.encountered) continue;
			BlockPos p = player.getBlockPos();
			int dx = Math.abs(p.getX() - house.center.getX());
			int dz = Math.abs(p.getZ() - house.center.getZ());
			int dy = Math.abs(p.getY() - (house.center.getY() + 1));
			if (dx <= 2 && dz <= 2 && dy <= 2) {
				house.encountered = true;
				state.markDirty();
				spawnFormerOwnerBehind(world, player, house);
				break;
			}
		}
	}

	public static void spawnFormerOwnerBehind(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState.HouseRecord house) {
		FormerOwnerEntity owner = ModEntities.FORMER_OWNER.create(world);
		if (owner == null) return;

		Direction backDir = player.getHorizontalFacing().getOpposite();
		BlockPos spawnPos = player.getBlockPos().offset(backDir, 2);
		if (!world.getBlockState(spawnPos).isAir()) {
			spawnPos = house.center.up(1);
		}
		owner.refreshPositionAndAngles(spawnPos.getX() + 0.5, spawnPos.getY(), spawnPos.getZ() + 0.5, player.getYaw() + 180f, 0f);
		world.spawnEntity(owner);
		owner.startEncounter(player, world.getRandom().nextInt(4), getPlayerLocale(player));
	}

	private static void buildHouse(ServerWorld world, BlockPos center, Direction doorDir, int type, Random rng, String lang) {
		boolean ru = lang.startsWith("ru");
		BlockState floor = (type == TYPE_MIMIC) ? Blocks.COBBLESTONE.getDefaultState() : Blocks.OAK_PLANKS.getDefaultState();
		BlockState wall = (type == TYPE_MIMIC) ? Blocks.COBBLED_DEEPSLATE.getDefaultState()
				: (type == TYPE_BURNING ? Blocks.SPRUCE_PLANKS.getDefaultState() : Blocks.OAK_PLANKS.getDefaultState());
		BlockState corner = (type == TYPE_MIMIC) ? Blocks.DEEPSLATE_BRICKS.getDefaultState() : Blocks.OAK_LOG.getDefaultState();
		BlockState roof = (type == TYPE_MIMIC) ? Blocks.COBBLESTONE.getDefaultState() : Blocks.DARK_OAK_PLANKS.getDefaultState();
		BlockState air = Blocks.AIR.getDefaultState();

		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				// Cutoff house abruptly stops mid-room like an interrupted save
				if (type == TYPE_CUTOFF && dx > 0) continue;

				// Clear space & place floor + solid foundation beneath
				BlockPos f = center.add(dx, 0, dz);
				world.setBlockState(f.down(), Blocks.COBBLESTONE.getDefaultState(), Block.NOTIFY_ALL);
				world.setBlockState(f, (type == TYPE_BURNING && rng.nextFloat() < 0.3f) ? Blocks.GRAVEL.getDefaultState() : floor, Block.NOTIFY_ALL);

				boolean isCorner = Math.abs(dx) == 3 && Math.abs(dz) == 3;
				boolean isEdge = Math.abs(dx) == 3 || Math.abs(dz) == 3;

				for (int dy = 1; dy <= 3; dy++) {
					BlockPos p = center.add(dx, dy, dz);
					if (isCorner) {
						world.setBlockState(p, (type == TYPE_BURNING && dy == 3 && rng.nextFloat() < 0.5f) ? air : corner, Block.NOTIFY_ALL);
					} else if (isEdge) {
						boolean window = dy == 2 && (Math.abs(dx) == 1 || Math.abs(dz) == 1) && !(dx == doorDir.getOffsetX() * 3 && dz == doorDir.getOffsetZ() * 3);
						if (type == TYPE_BURNING && dy >= 2 && rng.nextFloat() < 0.45f) {
							world.setBlockState(p, air, Block.NOTIFY_ALL);
						} else if (window) {
							world.setBlockState(p, type == TYPE_MIMIC ? Blocks.IRON_BARS.getDefaultState() : Blocks.GLASS_PANE.getDefaultState(), Block.NOTIFY_ALL);
						} else {
							world.setBlockState(p, wall, Block.NOTIFY_ALL);
						}
					} else {
						world.setBlockState(p, air, Block.NOTIFY_ALL);
					}
				}

				// Roof
				BlockPos rPos = center.add(dx, 4, dz);
				if (type == TYPE_BURNING && rng.nextFloat() < 0.55f) {
					world.setBlockState(rPos, air, Block.NOTIFY_ALL);
					if (rng.nextFloat() < 0.25f) {
						world.setBlockState(rPos, Blocks.FIRE.getDefaultState(), Block.NOTIFY_ALL);
					}
				} else {
					world.setBlockState(rPos, roof, Block.NOTIFY_ALL);
				}
			}
		}

		// Doorway
		BlockPos doorPos = center.offset(doorDir, 3).up(1);
		BlockState lowerDoor = Blocks.OAK_DOOR.getDefaultState()
				.with(DoorBlock.FACING, doorDir.getOpposite())
				.with(DoorBlock.HALF, DoubleBlockHalf.LOWER);
		BlockState upperDoor = lowerDoor.with(DoorBlock.HALF, DoubleBlockHalf.UPPER);
		if (type != TYPE_CUTOFF || doorDir != Direction.EAST) {
			world.setBlockState(doorPos, lowerDoor, Block.NOTIFY_ALL);
			world.setBlockState(doorPos.up(), upperDoor, Block.NOTIFY_ALL);
		}

		// Interior furniture
		BlockPos bedFoot = center.add(-2, 1, 1);
		BlockPos bedHead = bedFoot.offset(Direction.NORTH);
		if (type == TYPE_INTACT || type == TYPE_MIMIC) {
			world.setBlockState(bedFoot, Blocks.RED_BED.getDefaultState().with(BedBlock.FACING, Direction.NORTH).with(BedBlock.PART, BedPart.FOOT), Block.NOTIFY_ALL);
			world.setBlockState(bedHead, Blocks.RED_BED.getDefaultState().with(BedBlock.FACING, Direction.NORTH).with(BedBlock.PART, BedPart.HEAD), Block.NOTIFY_ALL);
		}

		world.setBlockState(center.add(-2, 1, -2), Blocks.CRAFTING_TABLE.getDefaultState(), Block.NOTIFY_ALL);
		world.setBlockState(center.add(-1, 1, -2), Blocks.FURNACE.getDefaultState(), Block.NOTIFY_ALL);

		// Chest with small supplies + occasional lore note book
		BlockPos chestPos = center.add(0, 1, -2);
		world.setBlockState(chestPos, Blocks.CHEST.getDefaultState(), Block.NOTIFY_ALL);
		if (world.getBlockEntity(chestPos) instanceof ChestBlockEntity chest) {
			chest.setStack(0, new ItemStack(Items.BREAD, 2 + rng.nextInt(3)));
			chest.setStack(1, new ItemStack(type == TYPE_MIMIC ? Items.REDSTONE_TORCH : Items.TORCH, 4));
			if (rng.nextFloat() < 0.7f) {
				chest.setStack(2, new ItemStack(Items.COAL, 3 + rng.nextInt(4)));
			}
			chest.setStack(4, createLoreBook(rng.nextInt(4), ru));
			chest.markDirty();
		}

		// Light source
		BlockState torch = (type == TYPE_MIMIC) ? Blocks.REDSTONE_TORCH.getDefaultState() : Blocks.TORCH.getDefaultState();
		if (type != TYPE_BURNING) {
			world.setBlockState(center.add(-2, 2, -1), torch, Block.NOTIFY_ALL);
		}

		// Burning house sign warning
		if (type == TYPE_BURNING) {
			BaseMemoryManager.placeSignAt(world, center.offset(doorDir, 4).up(1), doorDir.asRotation(), "unsaved_world.sign.left_torch_1", "unsaved_world.sign.left_torch_2");
		}
	}

	private static ItemStack createLoreBook(int index, boolean ru) {
		String title;
		String body;
		if (ru) {
			title = "запись #" + (index + 1);
			body = switch (index) {
				case 0 -> "построил дом. утром дверь была открыта, хотя я закрывал.\n\nможет забыл.";
				case 1 -> "факел у входа сдвинулся на блок.\nиз сундука пропал один уголь.";
				case 2 -> "внизу в шахте кто-то копал булыжник и ставил красные факелы.\nкогда я посмотрел на него — он пропал.";
				default -> "нажал сохранить и выйти в 02:00.\nполоса встала на 99%.\nя закрыл окно, а мир остался.";
			};
		} else {
			title = "note #" + (index + 1);
			body = switch (index) {
				case 0 -> "built a house. door was open in the morning.\n\nmaybe i forgot.";
				case 1 -> "torch by the door moved one block.\none coal missing from the chest.";
				case 2 -> "down in the mine someone kept digging cobble and placing red torches.\nlooked at him and he vanished.";
				default -> "hit save and quit at 02:00.\nstuck at 99%.\nclosed the window. world stayed.";
			};
		}

		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		WrittenBookContentComponent content = new WrittenBookContentComponent(
				RawFilteredPair.of(title),
				"???",
				0,
				List.of(RawFilteredPair.of(Text.literal(body))),
				true
		);
		book.set(DataComponentTypes.WRITTEN_BOOK_CONTENT, content);
		return book;
	}

	private static BlockPos pickFlatSpot(ServerWorld world, ServerPlayerEntity player, BlockPos basePos, Random rng, int minDist, int maxDist) {
		BlockPos origin = player.getBlockPos();
		for (int attempt = 0; attempt < 28; attempt++) {
			double angle = rng.nextDouble() * Math.PI * 2.0;
			double dist = minDist + rng.nextDouble() * (maxDist - minDist);
			int x = origin.getX() + (int) Math.round(Math.cos(angle) * dist);
			int z = origin.getZ() + (int) Math.round(Math.sin(angle) * dist);
			if (basePos != null) {
				double bdx = x - basePos.getX();
				double bdz = z - basePos.getZ();
				if (bdx * bdx + bdz * bdz < 18 * 18) continue;
			}
			for (int dy = 6; dy >= -6; dy--) {
				BlockPos p = new BlockPos(x, origin.getY() + dy, z);
				if (world.getBlockState(p).isSolidBlock(world, p) && world.getBlockState(p.up()).isAir() && world.getBlockState(p.up(2)).isAir()) {
					return p;
				}
			}
		}
		return null;
	}
}
