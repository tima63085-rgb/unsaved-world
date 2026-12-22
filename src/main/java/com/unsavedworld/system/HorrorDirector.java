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
import net.minecraft.text.Text;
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
	private static final List<PendingTorchExtinguish> PENDING_TORCHES = new ArrayList<>();
	private static final List<PendingDelayedEffect> PENDING_EFFECTS = new ArrayList<>();

	private record PendingBlockRestore(ServerWorld world, UUID playerId, BlockPos pos, long restoreTick) {}
	private record PendingTorchExtinguish(ServerWorld world, BlockPos pos, long triggerTick) {}
	private record PendingDelayedEffect(UUID playerId, HorrorEffectType type, int ticks, int intensity, String text, long triggerTick) {}

	private static class PlayerSession {
		Vec3d lastPos = Vec3d.ZERO;
		float lastYaw = 0f;
		float lastPitch = 0f;
		int lastFoodLevel = 20;
		float lastHealth = 20f;
		int afkSeconds = 0;
		int audioVacuumTicks = 0;
		int vacuumEndSoundType = 0;
		int cooldownMajor = 40;
		int cooldownMinor = 16;
		int cooldownDecay = 35;
		int cooldownHouse = 90;
		int jamRemaining = 0;
		BlockPos jammedDoorPos = null;
		boolean heartbeatActive = false;
		float heartbeatAngle = 0f;
		int heartbeatTimer = 0;
		long lastTickHandled = -1;

		int scanTimer = 0;
		int cachedHazards = 0;
		boolean cachedCampfire = false;
		boolean cachedJukebox = false;
		boolean cachedPetNearby = false;
	}

	public static void resetAllSessions() {
		SESSIONS.clear();
		PENDING_RESTORES.clear();
		PENDING_TORCHES.clear();
		PENDING_EFFECTS.clear();
		FinalePuzzleManager.resetRuntimeState();
	}

	public static void tickServer(MinecraftServer server) {
		long tick = server.getTicks();

		// Process scheduled ghost-block restores (phantom lava & fake floor drop)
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

		// Process staggered torch wave extinguishing
		Iterator<PendingTorchExtinguish> tit = PENDING_TORCHES.iterator();
		while (tit.hasNext()) {
			PendingTorchExtinguish t = tit.next();
			if (tick >= t.triggerTick) {
				if (t.world.getBlockState(t.pos).isOf(Blocks.TORCH) || t.world.getBlockState(t.pos).isOf(Blocks.WALL_TORCH)) {
					t.world.setBlockState(t.pos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
					t.world.playSound(null, t.pos, SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, 0.35f, 0.7f);
				}
				tit.remove();
			}
		}

		// Process delayed echo / double-step sounds
		Iterator<PendingDelayedEffect> eit = PENDING_EFFECTS.iterator();
		while (eit.hasNext()) {
			PendingDelayedEffect e = eit.next();
			if (tick >= e.triggerTick) {
				ServerPlayerEntity p = server.getPlayerManager().getPlayer(e.playerId);
				if (p != null) {
					ServerPlayNetworking.send(p, HorrorEffectPayload.of(e.type, e.ticks, e.intensity, e.text));
				}
				eit.remove();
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
						state.addSanity(-2.5f);
					}
				}
			}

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

		if (state.finaleActive) {
			ServerPlayNetworking.send(player, new HorrorStatePayload(
					100f, 0f, 0f, 4, 0.72f, 0.5f, 0f, false, session.audioVacuumTicks, cfg.showSanityBar
			));
			return;
		}

		HouseStructureManager.tickHouseEncounters(world, player, state);
		ImpostorMobManager.tickImpostors(world, player, state);
		FakeMessageManager.tickFakeLeave(world, player, state);

		int currentFood = player.getHungerManager().getFoodLevel();
		if (currentFood > session.lastFoodLevel && !player.isCreative()) {
			state.addSanity(Math.min(5.0f, (currentFood - session.lastFoodLevel) * 0.8f));
		}
		session.lastFoodLevel = currentFood;

		float currentHealth = player.getHealth();
		if (currentHealth < session.lastHealth - 0.5f && !player.isCreative()) {
			state.addSanity(-Math.min(5.0f, (session.lastHealth - currentHealth) * 0.7f));
		}
		session.lastHealth = currentHealth;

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
			int baseCd = Math.max(14, (int) ((44 - stage * 7) / Math.max(0.3, cfg.intensity)));
			session.cooldownMinor = world.getRandom().nextBetween(baseCd, baseCd + 22);
		}

		if (session.cooldownMajor <= 0 && stage >= 1) {
			triggerMajorAnomaly(world, player, state, session, stage);
			int baseCd = Math.max(38, (int) ((120 - stage * 18) / Math.max(0.3, cfg.intensity)));
			session.cooldownMajor = world.getRandom().nextBetween(baseCd, baseCd + 50);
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
				// Only count natural/underground hazards so players can't speedrun 0% by placing surface lava
				if (bp.getY() < 40) {
					hazards++;
				}
				if (b == Blocks.LAVA && lavaMemory == null) {
					lavaMemory = check.toImmutable();
				}
			}
		}

		session.cachedHazards = Math.min(2, hazards);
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

		// Balanced drain factors (hard-capped so players can't abuse lava or AFK to skip the whole mod)
		if (light <= 4) delta -= 0.07f;
		else if (light <= 7) delta -= 0.03f;
		if (player.getBlockY() < 20) delta -= 0.05f;
		else if (player.getBlockY() < 0) delta -= 0.04f;
		if (isNight && world.isSkyVisible(bp)) delta -= 0.04f;
		if (world.isRaining() && world.isSkyVisible(bp)) delta -= 0.02f;
		if (player.getHealth() <= 8.0f && !player.isCreative()) delta -= 0.05f;
		if (player.getHungerManager().getFoodLevel() <= 6 && !player.isCreative()) delta -= 0.04f;
		if (session.afkSeconds >= 10 && light <= 7) delta -= 0.04f;
		if (!inGrace) delta -= Math.min(0.06f, (worldDay - cfg.calmDays) * 0.01f);
		if (session.cachedHazards > 0) delta -= 0.02f; // tiny natural underground hazard drain

		// Restore factors
		if (light >= 12 && !isNight && bp.getY() >= 58) delta += 0.12f;
		if (player.getHungerManager().getFoodLevel() >= 18 && player.getHealth() >= 18.0f) delta += 0.05f;
		if (state.basePos != null && bp.getSquaredDistance(state.basePos) < 16 * 16 && light >= 10) delta += 0.10f;
		if (session.cachedCampfire) delta += 0.45f;
		if (session.cachedJukebox) delta += 0.35f;
		if (session.cachedPetNearby) delta += 0.25f;

		if (inGrace && delta < 0f) delta *= 0.25f;

		// Slow final stretch (1–20% sanity) by half so the climax lasts
		if (delta < 0f && state.getSanity() <= 20f) {
			delta *= 0.5f;
		}

		// Hard per-second drain cap
		if (delta < 0f) {
			delta = Math.max(-0.10f, delta * (float) cfg.intensity);
		}
		return delta;
	}

	public static void scheduleBlockBreakEcho(ServerWorld world, ServerPlayerEntity player) {
		if (UnsavedWorldState.get(world).finaleActive) return;
		if (world.getRandom().nextFloat() < 0.08f) {
			long triggerAt = world.getServer().getTicks() + 30; // 1.5s delay
			PENDING_EFFECTS.add(new PendingDelayedEffect(player.getUuid(), HorrorEffectType.BLOCK_ECHO, 10, 0, "", triggerAt));
		}
	}

	public static boolean shouldJamDoor(ServerWorld world, ServerPlayerEntity player, BlockPos pos) {
		UnsavedWorldState state = UnsavedWorldState.get(world);
		if (state.finaleActive) return false;
		long day = world.getTimeOfDay() / 24000L;
		int stage = state.computeStage(day, UnsavedConfig.INSTANCE.calmDays, UnsavedConfig.INSTANCE.calmOverride);
		if (stage < 2) return false;

		PlayerSession session = SESSIONS.computeIfAbsent(player.getUuid(), k -> new PlayerSession());
		if (session.jamRemaining > 0 && pos.equals(session.jammedDoorPos)) {
			session.jamRemaining--;
			world.playSound(null, pos, SoundEvents.BLOCK_IRON_DOOR_CLOSE, SoundCategory.BLOCKS, 0.7f, 0.55f);
			return true;
		}
		if (world.getRandom().nextFloat() < 0.06f) {
			session.jammedDoorPos = pos.toImmutable();
			session.jamRemaining = 1 + world.getRandom().nextInt(2); // jams 1-2 times then opens
			world.playSound(null, pos, SoundEvents.BLOCK_IRON_DOOR_CLOSE, SoundCategory.BLOCKS, 0.7f, 0.55f);
			return true;
		}
		return false;
	}

	private static void triggerMinorAnomaly(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state, PlayerSession session, int stage) {
		// Guaranteed non-empty events on EVERY stage (no wasted Stage 1 rolls!)
		if (stage == 1) {
			int roll = world.getRandom().nextInt(6);
			switch (roll) {
				case 0 -> ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.BEHIND_FOOTSTEP, 15, 0, ""));
				case 1 -> ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.BLOCK_ECHO, 15, 0, ""));
				case 2 -> ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.GHOST_HELD_ITEM, 12, 1, ""));
				case 3 -> ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.HOTBAR_FLICKER, 20, 1, ""));
				case 4 -> ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.HALLUCINATION_SHADOW, 40, stage, ""));
				default -> startHeartbeatBehind(player, session);
			}
			return;
		}

		int roll = world.getRandom().nextInt(12);
		switch (roll) {
			case 0 -> ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.BEHIND_FOOTSTEP, 15, 0, ""));
			case 1 -> {
				ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.BEHIND_FOOTSTEP, 10, 0, ""));
				PENDING_EFFECTS.add(new PendingDelayedEffect(player.getUuid(), HorrorEffectType.DOUBLE_STEP, 10, 0, "", world.getServer().getTicks() + 14));
			}
			case 2 -> ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.GHOST_HELD_ITEM, 14, 1, ""));
			case 3 -> ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.HOTBAR_FLICKER, 20, 1, ""));
			case 4 -> ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.DOLL_GLITCH, 45, 1, ""));
			case 5 -> ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.HALLUCINATION_SHADOW, 40, stage, ""));
			case 6 -> startHeartbeatBehind(player, session);
			case 7 -> ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.CURSOR_JERK, 10, 1, ""));
			case 8 -> triggerFakeFloorDrop(world, player);
			case 9 -> {
				if (stage >= 4) {
					// Silent countdown whisper ("98%", "99%"...)
					String pct = (97 + world.getRandom().nextInt(3)) + "%";
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.DREAD_WHISPER, 80, 1, pct));
				} else {
					String key = "unsaved_world.whisper." + (1 + world.getRandom().nextInt(8));
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.DREAD_WHISPER, 90, 1, key));
				}
			}
			case 10 -> {
				if (stage >= 3) triggerTorchWave(world, player);
				else PhantomBodyManager.slipDirtIntoEmptyHotbar(player);
			}
			default -> {
				if (stage >= 4) {
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.BLACK_SUN_FREEZE, 80, 1, ""));
				} else {
					FakeMessageManager.sendFakeSaveNotice(player);
				}
			}
		}
	}

	private static void triggerMajorAnomaly(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state, PlayerSession session, int stage) {
		if (WorldMode.detect(world.getServer()).isMultiplayer() && world.getRandom().nextFloat() < 0.35f) {
			int mpRoll = world.getRandom().nextInt(5);
			boolean triggered = switch (mpRoll) {
				case 0 -> FakeFriendManager.triggerFakeFriendChat(world, player);
				case 1 -> FakeFriendManager.triggerFakeFriendLeave(world, player);
				case 2 -> FakeFriendManager.triggerDiggingBelow(world, player);
				case 3 -> FakeFriendManager.spawnFakeFriendClone(world, player, DoppelgangerEntity.MODE_STALKER_FOG);
				default -> {
					ServerPlayerEntity other = FakeFriendManager.pickOtherPlayer(world.getServer(), player);
					if (other != null) {
						yield com.unsavedworld.compat.UnsavedVoiceChatPlugin.replayVoiceEcho(
								other.getUuid(), player, player.getPos().add(0, -3, 0));
					}
					yield false;
				}
			};
			if (triggered) return;
		}

		if (player.getBlockY() < 52 && UnsavedConfig.INSTANCE.distortedMiner && world.getRandom().nextFloat() < 0.30f) {
			if (spawnDistortedMiner(world, player)) return;
		}

		// Stage 1 (65-84%): dedicated chance for the close-up clone lunge!
		float sanity = state.getSanity();
		if (sanity >= 60f && sanity <= 84f && UnsavedConfig.INSTANCE.doppelganger && world.getRandom().nextFloat() < 0.40f) {
			if (spawnDoppelganger(world, player, DoppelgangerEntity.MODE_LUNGE)) return;
		}

		int roll = world.getRandom().nextInt(9);
		switch (roll) {
			case 0 -> {
				if (UnsavedConfig.INSTANCE.audioVacuum)
					startAudioVacuum(player, session, 20 * world.getRandom().nextBetween(12, 18));
			}
			case 1 -> {
				if (UnsavedConfig.INSTANCE.doppelganger) {
					int mode = switch (stage) {
						case 1 -> world.getRandom().nextBoolean() ? DoppelgangerEntity.MODE_STALKER_FOG : DoppelgangerEntity.MODE_LUNGE;
						case 2 -> world.getRandom().nextBoolean() ? DoppelgangerEntity.MODE_REPLAY : DoppelgangerEntity.MODE_BED_GHOST;
						case 3 -> DoppelgangerEntity.MODE_STARER;
						default -> world.getRandom().nextBoolean() ? DoppelgangerEntity.MODE_INTRUDER : DoppelgangerEntity.MODE_RUNBY;
					};
					spawnDoppelganger(world, player, mode);
				}
			}
			case 2 -> {
				if (UnsavedConfig.INSTANCE.uiGaslighting) {
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.FAKE_CREEPER, 25, stage, ""));
					state.addSanity(-2.5f);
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
				if (stage >= 3 && UnsavedConfig.INSTANCE.fakeMessages) {
					sendFakeCoordChat(player, world);
				} else if (stage >= 3) {
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.FAKE_DISCONNECT_FLASH, 16, 1, ""));
				}
			}
			case 7 -> {
				if (stage >= 2 && UnsavedConfig.INSTANCE.liminalDecay) {
					triggerPhantomLavaFlash(world, player);
				} else {
					BaseMemoryManager.triggerBaseMutation(world, player, state, stage);
				}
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

	public static void sendFakeCoordChat(ServerPlayerEntity player, ServerWorld world) {
		int ox = world.getRandom().nextBetween(-18, 18);
		int oz = world.getRandom().nextBetween(-18, 18);
		int x = player.getBlockX() + ox;
		int y = Math.max(-48, player.getBlockY() - 8);
		int z = player.getBlockZ() + oz;
		String line = "<" + player.getGameProfile().getName() + "> " + x + " " + y + " " + z;
		player.sendMessage(Text.literal(line), false);
	}

	public static int triggerTorchWave(ServerWorld world, ServerPlayerEntity player) {
		BlockPos origin = player.getBlockPos();
		List<BlockPos> found = new ArrayList<>();
		for (BlockPos p : BlockPos.iterate(origin.add(-10, -3, -10), origin.add(10, 4, 10))) {
			Block b = world.getBlockState(p).getBlock();
			if (b == Blocks.TORCH || b == Blocks.WALL_TORCH) {
				found.add(p.toImmutable());
				if (found.size() >= 5) break;
			}
		}
		long baseTick = world.getServer().getTicks();
		for (int i = 0; i < found.size(); i++) {
			PENDING_TORCHES.add(new PendingTorchExtinguish(world, found.get(i), baseTick + 8L * (i + 1)));
		}
		return found.size();
	}

	public static void triggerFakeFloorDrop(ServerWorld world, ServerPlayerEntity player) {
		BlockPos feet = player.getBlockPos().down();
		long restoreAt = world.getServer().getTicks() + 12;
		for (int dx = 0; dx <= 1; dx++) {
			for (int dz = 0; dz <= 1; dz++) {
				BlockPos p = feet.add(dx, 0, dz);
				if (world.getBlockState(p).isSolidBlock(world, p)) {
					player.networkHandler.sendPacket(new BlockUpdateS2CPacket(p, Blocks.AIR.getDefaultState()));
					PENDING_RESTORES.add(new PendingBlockRestore(world, player.getUuid(), p, restoreAt));
				}
			}
		}
		world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_STONE_BREAK, SoundCategory.BLOCKS, 0.5f, 0.55f);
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
			case DoppelgangerEntity.MODE_LUNGE -> 5.5 + world.getRandom().nextDouble() * 2.0;
			case DoppelgangerEntity.MODE_RUNBY -> 7.0 + world.getRandom().nextDouble() * 3.0;
			case DoppelgangerEntity.MODE_BED_GHOST -> 6.0;
			case DoppelgangerEntity.MODE_STARER -> 10.0 + world.getRandom().nextDouble() * 6.0;
			case DoppelgangerEntity.MODE_INTRUDER -> 14.0 + world.getRandom().nextDouble() * 6.0;
			default -> 8.0;
		};

		double sx;
		double sz;
		int sy;
		UnsavedWorldState state = UnsavedWorldState.get(world);
		if (mode == DoppelgangerEntity.MODE_BED_GHOST && state.basePos != null
				&& state.basePos.getSquaredDistance(player.getBlockPos()) < 48 * 48) {
			sx = state.basePos.getX() + 0.5 + (world.getRandom().nextBoolean() ? 1.5 : -1.5);
			sz = state.basePos.getZ() + 0.5 + (world.getRandom().nextBoolean() ? 1.5 : -1.5);
			sy = findSafeY(world, MathHelper.floor(sx), MathHelper.floor(sz), state.basePos.getY());
		} else {
			float angleBase = (mode == DoppelgangerEntity.MODE_STALKER_FOG) ? 0f : 180f;
			float angleRad = (player.getYaw() + angleBase + (world.getRandom().nextFloat() - 0.5f) * 40f) * ((float) Math.PI / 180f);
			sx = player.getX() - MathHelper.sin(angleRad) * dist;
			sz = player.getZ() + MathHelper.cos(angleRad) * dist;
			sy = findSafeY(world, MathHelper.floor(sx), MathHelper.floor(sz), player.getBlockY());
		}

		dop.refreshPositionAndAngles(sx, sy, sz, player.getYaw() + 180f, 0f);
		int duration = switch (mode) {
			case DoppelgangerEntity.MODE_LUNGE -> 40;
			case DoppelgangerEntity.MODE_RUNBY -> 80;
			case DoppelgangerEntity.MODE_INTRUDER -> 20 * 45;
			default -> 20 * 32;
		};
		dop.configure(player, mode, duration);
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
			session.jamRemaining = 0;
		}
		ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.RESET_EFFECTS, 0, 0, ""));
	}
}
