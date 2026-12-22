package com.unsavedworld.system;

import com.unsavedworld.entity.DoppelgangerEntity;
import com.unsavedworld.entity.ModEntities;
import com.unsavedworld.network.HorrorEffectPayload;
import com.unsavedworld.network.HorrorEffectType;
import com.unsavedworld.state.UnsavedWorldState;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Multiplayer-only psychological horror events using real online friends
 * (only activates in LAN or DEDICATED mode when another player is online).
 */
public class FakeFriendManager {
	private static final String[] RU_LINES = {
			"стой, я снизу", "слышишь?", "не копай туда", "я рядом", "ты где?", "обернись"
	};
	private static final String[] EN_LINES = {
			"wait im below", "hear that?", "dont dig there", "im right here", "where are you?", "turn around"
	};

	public static ServerPlayerEntity pickOtherPlayer(MinecraftServer server, ServerPlayerEntity victim) {
		List<ServerPlayerEntity> others = new ArrayList<>();
		for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
			if (!p.getUuid().equals(victim.getUuid())) {
				others.add(p);
			}
		}
		if (others.isEmpty()) return null;
		return others.get(victim.getRandom().nextInt(others.size()));
	}

	public static boolean triggerFakeFriendChat(ServerWorld world, ServerPlayerEntity victim) {
		if (!WorldMode.detect(world.getServer()).isMultiplayer()) return false;
		ServerPlayerEntity friend = pickOtherPlayer(world.getServer(), victim);
		if (friend == null) return false;

		boolean ru = HouseStructureManager.getPlayerLocale(victim).startsWith("ru");
		String msg;
		if (world.getRandom().nextFloat() < 0.35f) {
			int x = victim.getBlockX() + world.getRandom().nextBetween(-12, 12);
			int y = Math.max(-50, victim.getBlockY() - 9);
			int z = victim.getBlockZ() + world.getRandom().nextBetween(-12, 12);
			msg = x + " " + y + " " + z;
		} else {
			String[] pool = ru ? RU_LINES : EN_LINES;
			msg = pool[world.getRandom().nextInt(pool.length)];
		}

		// Sent ONLY to victim — real friend never wrote it
		victim.sendMessage(Text.literal("<" + friend.getGameProfile().getName() + "> " + msg), false);
		UnsavedWorldState.get(world).addSanity(-2.5f);
		return true;
	}

	public static boolean triggerFakeFriendLeave(ServerWorld world, ServerPlayerEntity victim) {
		if (!WorldMode.detect(world.getServer()).isMultiplayer()) return false;
		ServerPlayerEntity friend = pickOtherPlayer(world.getServer(), victim);
		if (friend == null) return false;

		victim.sendMessage(Text.translatable("unsaved_world.fake.left", friend.getGameProfile().getName()).formatted(Formatting.YELLOW), false);
		UnsavedWorldState.get(world).addSanity(-2.0f);
		return true;
	}

	/**
	 * Plays muffled stone-breaking and footsteps directly underneath the player
	 * as if a friend is secretly digging beneath their base/tunnel.
	 */
	public static boolean triggerDiggingBelow(ServerWorld world, ServerPlayerEntity victim) {
		BlockPos below = victim.getBlockPos().down(4 + world.getRandom().nextInt(4));
		world.playSound(null, below, SoundEvents.BLOCK_STONE_BREAK, SoundCategory.BLOCKS, 0.85f, 0.62f);
		world.playSound(null, below, SoundEvents.BLOCK_STONE_STEP, SoundCategory.PLAYERS, 0.7f, 0.68f);
		ServerPlayNetworking.send(victim, HorrorEffectPayload.of(HorrorEffectType.BLOCK_ECHO, 12, 0, ""));
		UnsavedWorldState.get(world).addSanity(-1.5f);
		return true;
	}

	/**
	 * Spawns a doppelganger wearing an online friend's real skin instead of the victim's.
	 */
	public static boolean spawnFakeFriendClone(ServerWorld world, ServerPlayerEntity victim, int mode) {
		if (!WorldMode.detect(world.getServer()).isMultiplayer()) return false;
		ServerPlayerEntity friend = pickOtherPlayer(world.getServer(), victim);
		if (friend == null) return false;

		Box search = victim.getBoundingBox().expand(80.0);
		if (!world.getEntitiesByClass(DoppelgangerEntity.class, search, e -> true).isEmpty()) {
			return false;
		}
		DoppelgangerEntity dop = ModEntities.DOPPELGANGER.create(world);
		if (dop == null) return false;

		double dist = mode == DoppelgangerEntity.MODE_STALKER_FOG ? 16.0 : 9.0;
		float rad = (victim.getYaw() + (world.getRandom().nextBoolean() ? 180f : 0f)) * ((float) Math.PI / 180f);
		double sx = victim.getX() - MathHelper.sin(rad) * dist;
		double sz = victim.getZ() + MathHelper.cos(rad) * dist;
		int sy = findSafeY(world, MathHelper.floor(sx), MathHelper.floor(sz), victim.getBlockY());

		dop.refreshPositionAndAngles(sx, sy, sz, victim.getYaw() + 180f, 0f);
		dop.configure(friend, mode, 20 * 24);
		dop.setCustomName(Text.literal(friend.getGameProfile().getName()));
		dop.setCustomNameVisible(true);
		world.spawnEntity(dop);
		return true;
	}

	private static int findSafeY(ServerWorld world, int x, int z, int refY) {
		for (int dy = 4; dy >= -6; dy--) {
			BlockPos p = new BlockPos(x, refY + dy, z);
			if (world.getBlockState(p).isAir() && world.getBlockState(p.up()).isAir()
					&& world.getBlockState(p.down()).isSolidBlock(world, p.down())) {
				return p.getY();
			}
		}
		return refY;
	}
}
