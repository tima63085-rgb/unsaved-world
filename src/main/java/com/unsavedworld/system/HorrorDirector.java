package com.unsavedworld.system;

import com.unsavedworld.config.UnsavedConfig;
import com.unsavedworld.entity.DoppelgangerEntity;
import com.unsavedworld.entity.ModEntities;
import com.unsavedworld.network.HorrorEffectPayload;
import com.unsavedworld.network.HorrorEffectType;
import com.unsavedworld.network.HorrorStatePayload;
import com.unsavedworld.state.UnsavedWorldState;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Blocks;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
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
		int afkSeconds = 0;
		int audioVacuumTicks = 0;
		int vacuumEndSoundType = 0;
		int cooldownMajor = 45;
		int cooldownMinor = 18;
		boolean heartbeatActive = false;
		float heartbeatAngle = 0f;
		int heartbeatTimer = 0;
		long lastTickHandled = -1;
	}

	public static void tickServer(MinecraftServer server) {
		long tick = server.getTicks();

		// Process scheduled ghost-block restores (phantom lava flash)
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

			// Record player movement trail every 10 ticks for Doppelgänger replay
			if (tick % 10 == 0 && !player.isSpectator()) {
				state.addTrailSample(new UnsavedWorldState.TrailSample(
						player.getX(), player.getY(), player.getZ(),
						player.getYaw(), player.getPitch(),
						player.isSneaking(), player.handSwinging, world.getTime()
				));
			}

			// Handle active audio vacuum countdown
			if (session.audioVacuumTicks > 0) {
				session.audioVacuumTicks--;
				if (session.audioVacuumTicks == 0) {
					// Silence breaks with one sharp sound right behind player
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.BEHIND_FOOTSTEP, 10, session.vacuumEndSoundType, ""));
					state.addDread(3.0f);
				}
			}

			// Every second (20 ticks) do dread, state sync, and pacing
			if (tick % 20 == 0 && session.lastTickHandled != tick) {
				session.lastTickHandled = tick;
				tickPlayerSecond(world, player, state, session);
			}
		}
	}

	private static void tickPlayerSecond(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state, PlayerSession session) {
		long worldDay = world.getTimeOfDay() / 24000L;
		UnsavedConfig cfg = UnsavedConfig.INSTANCE;
		int stage = state.computeStage(worldDay, cfg.calmDays, cfg.calmOverride);

		if (state.basePos == null) {
			state.setBasePos(player.getBlockPos());
		}

		// Update impostor mob stares and fake leave timers
		ImpostorMobManager.tickImpostors(world, player, state);
		FakeMessageManager.tickFakeLeave(world, player, state);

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

		// Subtle base return detection ("False world memory")
		if (state.basePos != null) {
			double dist = Math.sqrt(player.getBlockPos().getSquaredDistance(state.basePos));
			if (dist > 38.0) {
				state.wasFarFromBase = true;
			} else if (state.wasFarFromBase && dist < 18.0 && stage >= 1) {
				state.wasFarFromBase = false;
				BaseMemoryManager.triggerBaseMutation(world, player, state, stage);
			}
		}

		// Track memory: lava nearby or deep underground
		if (world.getTime() % 100 == 0) {
			if (player.getBlockY() < 16) {
				state.addMemory("MINED_DEEP", player.getBlockPos(), world.getTime());
			}
			BlockPos bp = player.getBlockPos();
			for (BlockPos check : BlockPos.iterate(bp.add(-4, -2, -4), bp.add(4, 2, 4))) {
				if (world.getBlockState(check).isOf(Blocks.LAVA)) {
					state.addMemory("NEAR_LAVA", check.toImmutable(), world.getTime());
					break;
				}
			}
		}

		// Passive dread buildup (calm during grace period unless raised manually)
		if (worldDay >= cfg.calmDays && !cfg.calmOverride) {
			float delta = 0.02f;
			int light = world.getLightLevel(player.getBlockPos());
			if (light <= 4) delta += 0.08f;
			if (player.getBlockY() < 20) delta += 0.06f;
			if (world.isNight()) delta += 0.05f;
			if (session.afkSeconds >= 10) delta += 0.05f;
			if (light >= 12 && !world.isNight() && player.getBlockY() >= 60 && stage <= 1) {
				delta -= 0.03f;
			}
			state.addDread(delta * (float) cfg.intensity);
		}

		// Gaze-linked heartbeat timeout
		if (session.heartbeatActive) {
			session.heartbeatTimer--;
			float yawDiff = Math.abs(MathHelper.wrapDegrees(player.getYaw() - session.heartbeatAngle));
			if (yawDiff < 35.0f || session.heartbeatTimer <= 0) {
				session.heartbeatActive = false;
			}
		}

		// Sync atmospheric state to client
		float fogFactor = stage == 0 ? 0f : MathHelper.clamp((state.dread / 100f) * 0.7f + stage * 0.1f, 0f, 1f);
		float crimsonSky = (stage >= 3 && cfg.liminalDecay) ? MathHelper.clamp((state.dread - 45f) / 55f, 0f, 1f) : 0f;
		ServerPlayNetworking.send(player, new HorrorStatePayload(
				state.dread,
				stage,
				fogFactor,
				crimsonSky,
				session.heartbeatAngle,
				session.heartbeatActive,
				session.audioVacuumTicks
		));

		if (stage == 0 || player.isSpectator()) return;

		// AFK phantom body trigger
		if (session.afkSeconds == 12 && stage >= 2 && cfg.afkPhantom) {
			PhantomBodyManager.triggerAfkCreep(world, player);
			session.afkSeconds = 0;
		}

		// Cooldown-paced anomalies
		session.cooldownMinor--;
		session.cooldownMajor--;

		if (session.cooldownMinor <= 0) {
			triggerMinorAnomaly(world, player, state, session, stage);
			int baseCd = Math.max(16, (int) ((58 - stage * 10) / Math.max(0.3, cfg.intensity)));
			session.cooldownMinor = world.getRandom().nextBetween(baseCd, baseCd + 28);
		}

		if (session.cooldownMajor <= 0 && stage >= 1) {
			triggerMajorAnomaly(world, player, state, session, stage);
			int baseCd = Math.max(45, (int) ((150 - stage * 24) / Math.max(0.3, cfg.intensity)));
			session.cooldownMajor = world.getRandom().nextBetween(baseCd, baseCd + 65);
		}
	}

	private static void triggerMinorAnomaly(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state, PlayerSession session, int stage) {
		int roll = world.getRandom().nextInt(10);
		switch (roll) {
			case 0 -> ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.BEHIND_FOOTSTEP, 15, 0, ""));
			case 1 -> {
				if (UnsavedConfig.INSTANCE.uiGaslighting) {
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.HOTBAR_FLICKER, 20, 1, ""));
				}
			}
			case 2 -> {
				if (UnsavedConfig.INSTANCE.uiGaslighting) {
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.DOLL_GLITCH, 45, 1, ""));
				}
			}
			case 3 -> ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.HALLUCINATION_SHADOW, 40, stage, ""));
			case 4 -> startHeartbeatBehind(player, session);
			case 5 -> {
				if (stage >= 2 && UnsavedConfig.INSTANCE.uiGaslighting) {
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.CURSOR_JERK, 10, 1, ""));
				}
			}
			case 6 -> {
				if (stage >= 2 && UnsavedConfig.INSTANCE.liminalDecay) {
					triggerPhantomLavaFlash(world, player);
				}
			}
			case 7 -> {
				if (stage >= 2) {
					String key = "unsaved_world.whisper." + (1 + world.getRandom().nextInt(8));
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.DREAD_WHISPER, 90, 1, key));
				}
			}
			case 8 -> {
				if (UnsavedConfig.INSTANCE.uiGaslighting && world.getRandom().nextFloat() < 0.45f) {
					PhantomBodyManager.slipDirtIntoEmptyHotbar(player);
				}
			}
			default -> {
				if (stage >= 2 && UnsavedConfig.INSTANCE.fakeMessages) {
					FakeMessageManager.sendFakeSaveNotice(player);
				}
			}
		}
	}

	private static void triggerMajorAnomaly(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state, PlayerSession session, int stage) {
		int roll = world.getRandom().nextInt(8);
		switch (roll) {
			case 0 -> {
				if (UnsavedConfig.INSTANCE.audioVacuum) {
					startAudioVacuum(player, session, 20 * world.getRandom().nextBetween(12, 18));
				}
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
					state.addDread(3.0f);
				}
			}
			case 3 -> {
				if (UnsavedConfig.INSTANCE.impostorMobs) {
					ImpostorMobManager.markNearbyMob(world, player, state);
				}
			}
			case 4 -> {
				if (UnsavedConfig.INSTANCE.fakeMessages && stage >= 2) {
					FakeMessageManager.sendFakeJoin(world, player, state);
				}
			}
			case 5 -> {
				if (stage >= 2 && UnsavedConfig.INSTANCE.uiGaslighting) {
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.MIRROR_SNAP, 28, 1, ""));
				}
			}
			case 6 -> {
				if (stage >= 3 && UnsavedConfig.INSTANCE.uiGaslighting) {
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.FAKE_DISCONNECT_FLASH, 16, 1, ""));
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

	public static void startAudioVacuum(ServerPlayerEntity player, int durationTicks) {
		PlayerSession session = SESSIONS.computeIfAbsent(player.getUuid(), k -> new PlayerSession());
		startAudioVacuum(player, session, durationTicks);
	}

	private static void startAudioVacuum(ServerPlayerEntity player, PlayerSession session, int durationTicks) {
		session.audioVacuumTicks = durationTicks;
		session.vacuumEndSoundType = 1; // door creak behind player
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
		// Prevent flooding multiple doppelgängers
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
