package com.unsavedworld.system;

import com.unsavedworld.config.UnsavedConfig;
import com.unsavedworld.entity.DistortedMinerEntity;
import com.unsavedworld.entity.DoppelgangerEntity;
import com.unsavedworld.entity.ModEntities;
import com.unsavedworld.network.HorrorEffectPayload;
import com.unsavedworld.network.HorrorEffectType;
import com.unsavedworld.network.HorrorStatePayload;
import com.unsavedworld.state.UnsavedWorldState;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class HorrorDirector {
	private static final Map<UUID, PlayerSession> SESSIONS = new HashMap<>();
	private static final List<PendingBlockRestore> PENDING_RESTORES = new ArrayList<>();

	private record PendingBlockRestore(ServerWorld world, UUID playerId, BlockPos pos, long restoreTick) {}

	private static class PlayerSession {
		Vec3d lastPos = Vec3d.ZERO;
		float lastYaw = 0f;
		float lastPitch = 0f;
		int lastFoodLevel = 20;
		float lastHealth = 20f;
		int afkSeconds = 0;
		int audioVacuumTicks = 0;
		int vacuumEndSoundType = 0;
		int cooldownMajor = 45;
		int cooldownMinor = 18;
		int cooldownDecay = 35;
		int cooldownHouse = 90;
		boolean heartbeatActive = false;
		float heartbeatAngle = 0f;
		int heartbeatTimer = 0;
		long lastTickHandled = -1;

		// Cached environment scan (updated every 4 seconds instead of every second!)
		int scanTimer = 0;
		int cachedHazards = 0;
		boolean cachedCampfire = false;
		boolean cachedJukebox = false;
		boolean cachedPetNearby = false;
	}

	public static void tickServer(MinecraftServer server) {
		long tick = server.getTicks();

		Iterator<PendingBlockRestore> it = PENDING_RESTORES.iterator();
		while (it.hasNext()) {
			PendingBlockRestore r = it.next();
			if (tick >= r.restoreTick) {
				ServerPlayerEntity p = server.getPlayerManager().getPlayer(r.playerId);
				if (p != null) {
					p.networkHandler.sendPacket(new BlockUpdateS2CPacket(r.world, r.pos));
				}
				it.remove();
			}
		}

		for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
			ServerWorld world = player.getServerWorld();
			UnsavedWorldState state = UnsavedWorldState.get(world);
			PlayerSession session = SESSIONS.computeIfAbsent(player.getUuid(), k -> new PlayerSession());

			if (tick % 10 == 0 && !player.isSpectator() && !state.finaleActive) {
				state.addTrailSample(new UnsavedWorldState.TrailSample(
						player.getX(), player.getY(), player.getZ(),
						player.getYaw(), player.getPitch(),
						player.isSneaking(), player.handSwinging, world.getTime()
				));
			}

			if (session.audioVacuumTicks > 0) {
				session.audioVacuumTicks--;
				if (session.audioVacuumTicks == 0) {
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.BEHIND_FOOTSTEP, 10, session.vacuumEndSoundType, ""));
					if (!state.finaleActive) {
						state.addSanity(-3.0f);
					}
				}
			}

			// Always tick active finale countdown quickly
			if (state.finaleActive) {
				FinalePuzzleManager.tickFinale(world, player, state);
			}

			if (tick % 20 == 0 && session.lastTickHandled != tick) {
				session.lastTickHandled = tick;
				tickPlayerSecond(world, player, state, session);
			}
		}
	}

	private static void tickPlayerSecond(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state, PlayerSession session) {
		long worldDay = world.getTimeOfDay() / 24000L;
		UnsavedConfig cfg = UnsavedConfig.INSTANCE;

		if (state.basePos == null) {
			state.setBasePos(player.getBlockPos());
		}

		// During 0% sanity finale, ALL normal events stop completely
		if (state.finaleActive) {
			ServerPlayNetworking.send(player, new HorrorStatePayload(
					100f, 0f, 0f, 4, 0.72f, 0.5f, 0f, false, session.audioVacuumTicks, cfg.showSanityBar
			));
			return;
		}

		// Check if player walked into an unencountered intact found house
		HouseStructureManager.tickHouseEncounters(world, player, state);

		ImpostorMobManager.tickImpostors(world, player, state);
		FakeMessageManager.tickFakeLeave(world, player, state);

		// Instant sanity bonuses/penalties from food & damage
		int currentFood = player.getHungerManager().getFoodLevel();
		if (currentFood > session.lastFoodLevel && !player.isCreative()) {
			state.addSanity(Math.min(5.0f, (currentFood - session.lastFoodLevel) * 0.8f));
		}
		session.lastFoodLevel = currentFood;

		float currentHealth = player.getHealth();
		if (currentHealth < session.lastHealth - 0.5f && !player.isCreative()) {
			state.addSanity(-Math.min(8.0f, (session.lastHealth - currentHealth) * 1.1f));
		}
		session.lastHealth = currentHealth;

		// Track AFK
		Vec3d pos = player.getPos();
		boolean moved = pos.squaredDistanceTo(session.lastPos) > 0.01
				|| Math.abs(player.getYaw() - session.lastYaw) > 1.0f
				|| Math.abs(player.getPitch() - session.lastPitch) > 1.0f;
		if (moved) {
			session.afkSeconds = 0;
			session.lastPos = pos;
			session.lastYaw = player.getYaw();
			session.lastPitch = player.getPitch();
		} else if (!player.isCreative() && !player.isSpectator() && !player.isSleeping()) {
			session.afkSeconds++;
		}

		// Refresh combined environment scan once every 4 seconds (saves ~80% block checks)
		session.scanTimer--;
		if (session.scanTimer <= 0) {
			session.scanTimer = 4;
			refreshEnvironmentCache(world, player, state, session);
		}

		float sanityDelta = 0.0f;
		if (!cfg.calmOverride && !player.isSpectator()) {
			sanityDelta = computeSanityDeltaPerSecond(world, player, state, session, worldDay, cfg);
			state.addSanity(sanityDelta);
		}

		// Trigger Point of No Return finale when sanity hits 0%!
		if (cfg.finaleEnabled && !cfg.calmOverride && !player.isSpectator() && state.getSanity() <= 0.0f) {
			FinalePuzzleManager.activateFinale(world, player, state);
			return;
		}

		int stage = state.computeStage(worldDay, cfg.calmDays, cfg.calmOverride);

		if (state.basePos != null) {
			double dist = Math.sqrt(player.getBlockPos().getSquaredDistance(state.basePos));
			if (dist > 38.0) {
				state.wasFarFromBase = true;
			} else if (state.wasFarFromBase && dist < 18.0 && stage >= 1) {
				state.wasFarFromBase = false;
				BaseMemoryManager.triggerBaseMutation(world, player, state, stage);
			}
		}

		if (session.heartbeatActive) {
			session.heartbeatTimer--;
			float yawDiff = Math.abs(MathHelper.wrapDegrees(player.getYaw() - session.heartbeatAngle));
			if (yawDiff < 35.0f || session.heartbeatTimer <= 0) {
				session.heartbeatActive = false;
			}
		}

		float sanity = state.getSanity();
		float fogFactor = stage == 0 ? 0f : MathHelper.clamp((state.dread / 100f) * 0.72f + stage * 0.09f, 0f, 1f);
		float crimsonSky = (stage >= 3 && cfg.liminalDecay) ? MathHelper.clamp((45f - sanity) / 45f, 0f, 1f) : 0f;
		ServerPlayNetworking.send(player, new HorrorStatePayload(
				state.dread, sanity, sanityDelta, stage, fogFactor, crimsonSky,
				session.heartbeatAngle, session.heartbeatActive, session.audioVacuumTicks, cfg.showSanityBar
		));

		if (stage == 0 || player.isSpectator()) return;

		if (session.afkSeconds == 12 && stage >= 2 && cfg.afkPhantom) {
			PhantomBodyManager.triggerAfkCreep(world, player);
			session.afkSeconds = 0;
		}

		session.cooldownMinor--;
		session.cooldownMajor--;
		session.cooldownDecay--;
		session.cooldownHouse--;

		if (session.cooldownMinor <= 0) {
			triggerMinorAnomaly(world, player, state, session, stage);
			int baseCd = Math.max(14, (int) ((58 - stage * 10) / Math.max(0.3, cfg.intensity)));
			session.cooldownMinor = world.getRandom().nextBetween(baseCd, baseCd + 28);
		}

		if (session.cooldownMajor <= 0 && stage >= 1) {
			triggerMajorAnomaly(world, player, state, session, stage);
			int baseCd = Math.max(38, (int) ((150 - stage * 24) / Math.max(0.3, cfg.intensity)));
			session.cooldownMajor = world.getRandom().nextBetween(baseCd, baseCd + 65);
		}

		if (session.cooldownDecay <= 0 && cfg.worldDecay && world.getTime() > state.decayPausedUntilTick) {
			WorldDecayManager.triggerRandomDecay(world, player, state, stage);
			int baseDecay = switch (stage) {
				case 1 -> 130;
				case 2 -> 75;
				case 3 -> 42;
				default -> 24;
			};
			int scaled = Math.max(14, (int) (baseDecay / Math.max(0.3, cfg.intensity)));
			session.cooldownDecay = world.getRandom().nextBetween(scaled, scaled + (stage >= 3 ? 18 : 40));
		}

		// Periodically place a found house out in the world as player explores
		if (session.cooldownHouse <= 0 && cfg.foundHouses && state.houses.size() < 8 && player.getBlockY() >= 58) {
			int type = world.getRandom().nextInt(stage >= 3 ? 4 : 3);
			HouseStructureManager.spawnHouseNear(world, player, state, type);
			session.cooldownHouse = world.getRandom().nextBetween(220, 360);
		}
	}

	private static void refreshEnvironmentCache(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state, PlayerSession session) {
		BlockPos bp = player.getBlockPos();
		int hazards = 0;
		boolean campfire = false;
		boolean jukebox = false;
		BlockPos lavaMemory = null;

		for (BlockPos check : BlockPos.iterate(bp.add(-6, -2, -6), bp.add(6, 2, 6))) {
			Block b = world.getBlockState(check).getBlock();
			if (b == Blocks.CAMPFIRE || b == Blocks.SOUL_CAMPFIRE) {
				campfire = true;
			} else if (b == Blocks.JUKEBOX) {
				jukebox = true;
			} else if (b == Blocks.LAVA || b == Blocks.FIRE || b == Blocks.SOUL_FIRE || b == Blocks.MAGMA_BLOCK) {
				hazards++;
				if (b == Blocks.LAVA && lavaMemory == null) {
					lavaMemory = check.toImmutable();
				}
			}
		}

		session.cachedHazards = Math.min(3, hazards);
		session.cachedCampfire = campfire;
		session.cachedJukebox = jukebox;

		if (player.getBlockY() < 16) {
			state.addMemory("MINED_DEEP", bp, world.getTime());
		} else if (lavaMemory != null) {
			state.addMemory("NEAR_LAVA", lavaMemory, world.getTime());
		}

		Box petBox = player.getBoundingBox().expand(8.0);
		List<TameableEntity> pets = world.getEntitiesByClass(
				TameableEntity.class, petBox,
				p -> p.isTamed() && player.getUuid().equals(p.getOwnerUuid())
		);
		session.cachedPetNearby = !pets.isEmpty();
	}

	private static float computeSanityDeltaPerSecond(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state,
	                                                 PlayerSession session, long worldDay, UnsavedConfig cfg) {
		float delta = 0.0f;
		BlockPos bp = player.getBlockPos();
		int light = world.getLightLevel(bp);
		boolean isNight = world.isNight();
		boolean inGrace = worldDay < cfg.calmDays;

		if (light <= 4) delta -= 0.14f;
		else if (light <= 7) delta -= 0.05f;
		if (player.getBlockY() < 20) delta -= 0.10f;
		else if (player.getBlockY() < 0) delta -= 0.08f;
		if (isNight && world.isSkyVisible(bp)) delta -= 0.09f;
		if (world.isRaining() && world.isSkyVisible(bp)) delta -= 0.05f;
		if (player.getHealth() <= 8.0f && !player.isCreative()) delta -= 0.12f;
		if (player.getHungerManager().getFoodLevel() <= 6 && !player.isCreative()) delta -= 0.10f;
		if (session.afkSeconds >= 8 && light <= 7) delta -= 0.08f;
		if (!inGrace) delta -= Math.min(0.12f, (worldDay - cfg.calmDays) * 0.015f);
		if (session.cachedHazards > 0) delta -= session.cachedHazards * 0.04f;

		if (light >= 12 && !isNight && bp.getY() >= 58) delta += 0.10f;
		if (player.getHungerManager().getFoodLevel() >= 18 && player.getHealth() >= 18.0f) delta += 0.04f;
		if (state.basePos != null && bp.getSquaredDistance(state.basePos) < 16 * 16 && light >= 10) delta += 0.10f;
		if (session.cachedCampfire) delta += 0.42f;
		if (session.cachedJukebox) delta += 0.35f;
		if (session.cachedPetNearby) delta += 0.25f;

		if (inGrace && delta < 0f) delta *= 0.25f;
		return delta < 0f ? delta * (float) cfg.intensity : delta;
	}

	private static void triggerMinorAnomaly(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state, PlayerSession session, int stage) {
		int roll = world.getRandom().nextInt(10);
		switch (roll) {
			case 0 -> ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.BEHIND_FOOTSTEP, 15, 0, ""));
			case 1 -> {
				if (UnsavedConfig.INSTANCE.uiGaslighting)
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.HOTBAR_FLICKER, 20, 1, ""));
			}
			case 2 -> {
				if (UnsavedConfig.INSTANCE.uiGaslighting)
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.DOLL_GLITCH, 45, 1, ""));
			}
			case 3 -> ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.HALLUCINATION_SHADOW, 40, stage, ""));
			case 4 -> startHeartbeatBehind(player, session);
			case 5 -> {
				if (stage >= 2 && UnsavedConfig.INSTANCE.uiGaslighting)
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.CURSOR_JERK, 10, 1, ""));
			}
			case 6 -> {
				if (stage >= 2 && UnsavedConfig.INSTANCE.liminalDecay)
					triggerPhantomLavaFlash(world, player);
			}
			case 7 -> {
				if (stage >= 2) {
					String key = "unsaved_world.whisper." + (1 + world.getRandom().nextInt(8));
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.DREAD_WHISPER, 90, 1, key));
				}
			}
			case 8 -> {
				if (UnsavedConfig.INSTANCE.uiGaslighting && world.getRandom().nextFloat() < 0.45f)
					PhantomBodyManager.slipDirtIntoEmptyHotbar(player);
			}
			default -> {
				if (stage >= 2 && UnsavedConfig.INSTANCE.fakeMessages)
					FakeMessageManager.sendFakeSaveNotice(player);
			}
		}
	}

	private static void triggerMajorAnomaly(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state, PlayerSession session, int stage) {
		// Underground chance for Distorted Miner!
		if (player.getBlockY() < 52 && UnsavedConfig.INSTANCE.distortedMiner && world.getRandom().nextFloat() < 0.32f) {
			if (spawnDistortedMiner(world, player)) return;
		}

		int roll = world.getRandom().nextInt(8);
		switch (roll) {
			case 0 -> {
				if (UnsavedConfig.INSTANCE.audioVacuum)
					startAudioVacuum(player, session, 20 * world.getRandom().nextBetween(12, 18));
			}
			case 1 -> {
				if (UnsavedConfig.INSTANCE.doppelganger) {
					int mode = stage == 1 ? DoppelgangerEntity.MODE_STALKER_FOG
							: (stage == 2 ? (world.getRandom().nextBoolean() ? DoppelgangerEntity.MODE_STALKER_FOG : DoppelgangerEntity.MODE_REPLAY)
							: (stage == 3 ? DoppelgangerEntity.MODE_STARER : DoppelgangerEntity.MODE_INTRUDER));
					spawnDoppelganger(world, player, mode);
				}
			}
			case 2 -> {
				if (UnsavedConfig.INSTANCE.uiGaslighting) {
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.FAKE_CREEPER, 25, stage, ""));
					state.addSanity(-3.0f);
				}
			}
			case 3 -> {
				if (UnsavedConfig.INSTANCE.impostorMobs)
					ImpostorMobManager.markNearbyMob(world, player, state);
			}
			case 4 -> {
				if (UnsavedConfig.INSTANCE.fakeMessages && stage >= 2)
					FakeMessageManager.sendFakeJoin(world, player, state);
			}
			case 5 -> {
				if (stage >= 2 && UnsavedConfig.INSTANCE.uiGaslighting)
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.MIRROR_SNAP, 28, 1, ""));
			}
			case 6 -> {
				if (stage >= 3 && UnsavedConfig.INSTANCE.uiGaslighting)
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.FAKE_DISCONNECT_FLASH, 16, 1, ""));
			}
			default -> {
				if (player.getBlockY() < 32 && stage >= 2 && state.liminalStructuresSpawned < 5) {
					if (stage >= 3 && world.getRandom().nextBoolean()) {
						LiminalStructureManager.spawnLiminalCorridor(world, player, state);
					} else {
						LiminalStructureManager.spawnOldMineshaft(world, player, state);
					}
				} else {
					BaseMemoryManager.triggerBaseMutation(world, player, state, stage);
				}
			}
		}
	}

	public static boolean spawnDistortedMiner(ServerWorld world, ServerPlayerEntity player) {
		Box search = player.getBoundingBox().expand(64.0);
		if (!world.getEntitiesByClass(DistortedMinerEntity.class, search, e -> true).isEmpty()) {
			return false;
		}
		DistortedMinerEntity miner = ModEntities.DISTORTED_MINER.create(world);
		if (miner == null) return false;

		Direction facing = player.getHorizontalFacing();
		Direction mineDir = world.getRandom().nextBoolean() ? facing.rotateYClockwise() : facing.rotateYCounterclockwise();
		BlockPos start = player.getBlockPos().offset(facing, 9).offset(mineDir, 2);
		int sy = findSafeY(world, start.getX(), start.getZ(), player.getBlockY());

		// Carve tiny 2-block pocket so miner sits naturally in cave view
		BlockPos base = new BlockPos(start.getX(), sy, start.getZ());
		world.setBlockState(base, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
		world.setBlockState(base.up(), Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);

		miner.refreshPositionAndAngles(base.getX() + 0.5, sy, base.getZ() + 0.5, mineDir.asRotation(), 0f);
		miner.configure(player, mineDir);
		world.spawnEntity(miner);
		return true;
	}

	public static void startAudioVacuum(ServerPlayerEntity player, int durationTicks) {
		PlayerSession session = SESSIONS.computeIfAbsent(player.getUuid(), k -> new PlayerSession());
		startAudioVacuum(player, session, durationTicks);
	}

	private static void startAudioVacuum(ServerPlayerEntity player, PlayerSession session, int durationTicks) {
		session.audioVacuumTicks = durationTicks;
		session.vacuumEndSoundType = 1;
		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.AUDIO_VACUUM, durationTicks, 1, ""));
	}

	public static void startHeartbeatBehind(ServerPlayerEntity player) {
		PlayerSession session = SESSIONS.computeIfAbsent(player.getUuid(), k -> new PlayerSession());
		startHeartbeatBehind(player, session);
	}

	private static void startHeartbeatBehind(ServerPlayerEntity player, PlayerSession session) {
		session.heartbeatActive = true;
		session.heartbeatAngle = MathHelper.wrapDegrees(player.getYaw() + 165.0f + (player.getRandom().nextFloat() - 0.5f) * 30.0f);
		session.heartbeatTimer = 18;
		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.HEARTBEAT_BURST, 240, 1, ""));
	}

	public static void triggerPhantomLavaFlash(ServerWorld world, ServerPlayerEntity player) {
		BlockPos feet = player.getBlockPos().down();
		List<BlockPos> targets = new ArrayList<>();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				BlockPos p = feet.add(dx, 0, dz);
				if (world.getBlockState(p).isSolidBlock(world, p)) {
					targets.add(p);
				}
			}
		}
		if (targets.isEmpty()) return;
		long restoreAt = world.getServer().getTicks() + 14;
		for (BlockPos p : targets) {
			player.networkHandler.sendPacket(new BlockUpdateS2CPacket(p, Blocks.LAVA.getDefaultState()));
			PENDING_RESTORES.add(new PendingBlockRestore(world, player.getUuid(), p, restoreAt));
		}
		world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_LAVA_POP, SoundCategory.BLOCKS, 0.5f, 0.65f);
		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.PHANTOM_LAVA_FLASH, 14, 1, ""));
	}

	public static boolean spawnDoppelganger(ServerWorld world, ServerPlayerEntity player, int mode) {
		Box search = player.getBoundingBox().expand(80.0);
		if (!world.getEntitiesByClass(DoppelgangerEntity.class, search, e -> true).isEmpty()) {
			return false;
		}
		DoppelgangerEntity dop = ModEntities.DOPPELGANGER.create(world);
		if (dop == null) return false;

		double dist = switch (mode) {
			case DoppelgangerEntity.MODE_STALKER_FOG -> 18.0 + world.getRandom().nextDouble() * 10.0;
			case DoppelgangerEntity.MODE_STARER -> 10.0 + world.getRandom().nextDouble() * 6.0;
			case DoppelgangerEntity.MODE_INTRUDER -> 14.0 + world.getRandom().nextDouble() * 6.0;
			default -> 8.0;
		};

		float angleRad = (player.getYaw() + (mode == DoppelgangerEntity.MODE_STALKER_FOG ? 0f : 180f)
				+ (world.getRandom().nextFloat() - 0.5f) * 60f) * ((float) Math.PI / 180f);
		double sx = player.getX() - MathHelper.sin(angleRad) * dist;
		double sz = player.getZ() + MathHelper.cos(angleRad) * dist;
		int sy = findSafeY(world, MathHelper.floor(sx), MathHelper.floor(sz), player.getBlockY());

		dop.refreshPositionAndAngles(sx, sy, sz, player.getYaw() + 180f, 0f);
		dop.configure(player, mode, 20 * (mode == DoppelgangerEntity.MODE_INTRUDER ? 45 : 32));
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

	public static void clearEffectsFor(ServerPlayerEntity player) {
		PlayerSession session = SESSIONS.get(player.getUuid());
		if (session != null) {
			session.audioVacuumTicks = 0;
			session.heartbeatActive = false;
			session.afkSeconds = 0;
		}
		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.RESET_EFFECTS, 0, 0, ""));
	}
}
