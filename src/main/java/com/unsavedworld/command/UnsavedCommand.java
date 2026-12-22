package com.unsavedworld.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.unsavedworld.config.UnsavedConfig;
import com.unsavedworld.entity.DistortedMinerEntity;
import com.unsavedworld.entity.DoppelgangerEntity;
import com.unsavedworld.entity.FormerOwnerEntity;
import com.unsavedworld.network.HorrorEffectPayload;
import com.unsavedworld.network.HorrorEffectType;
import com.unsavedworld.state.UnsavedWorldState;
import com.unsavedworld.system.BaseMemoryManager;
import com.unsavedworld.system.FakeMessageManager;
import com.unsavedworld.system.FinalePuzzleManager;
import com.unsavedworld.system.HorrorDirector;
import com.unsavedworld.system.HouseStructureManager;
import com.unsavedworld.system.ImpostorMobManager;
import com.unsavedworld.system.LiminalStructureManager;
import com.unsavedworld.system.PhantomBodyManager;
import com.unsavedworld.system.SleepNightmareManager;
import com.unsavedworld.system.WorldDecayManager;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.Box;

import java.util.List;

public class UnsavedCommand {
	private static final List<String> EVENTS = List.of(
			"doppelganger_fog", "doppelganger_replay", "doppelganger_stare", "doppelganger_intrude",
			"base_memory", "sign", "impostor", "nightmare", "liminal", "mineshaft",
			"creeper", "vacuum", "heartbeat", "footstep", "mirror", "cursor",
			"hotbar", "doll", "lava_flash", "fake_join", "afk", "shadow",
			"blink", "disconnect_flash", "whisper",
			"decay", "sinkhole", "fire", "explosion", "fissure", "blight", "collapse",
			"house_intact", "house_burning", "house_cutoff", "house_mimic",
			"owner", "miner", "finale",
			"doppelganger_lunge", "doppelganger_runby", "doppelganger_bed",
			"floor_drop", "torch_wave", "fake_coords", "block_echo", "double_step",
			"ghost_item", "black_sun",
			"fake_friend_chat", "fake_friend_leave", "dig_below", "fake_friend_clone", "voice_echo"
	);

	private static final SuggestionProvider<ServerCommandSource> EVENT_SUGGESTIONS =
			(ctx, builder) -> CommandSource.suggestMatching(EVENTS, builder);

	public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
		dispatcher.register(CommandManager.literal("unsaved")
				.then(CommandManager.literal("status").executes(ctx -> {
					ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
					ServerWorld world = player.getServerWorld();
					UnsavedWorldState state = UnsavedWorldState.get(world);
					long day = world.getTimeOfDay() / 24000L;
					int stage = state.computeStage(day, UnsavedConfig.INSTANCE.calmDays, UnsavedConfig.INSTANCE.calmOverride);
					String mode = com.unsavedworld.system.WorldMode.detect(world.getServer()).name();
					boolean svc = com.unsavedworld.compat.UnsavedVoiceChatPlugin.isAvailable();
					ctx.getSource().sendFeedback(() -> Text.literal(String.format(
							"[UnsavedWorld] Mode: %s | SVC: %s | Day: %d | Sanity: %.1f/100 | Stage: %d | Trust: %d | Houses: %d | Finale: %s | SafeIP: %s",
							mode, svc ? "ON" : "OFF", day, state.getSanity(), stage, state.ownerTrust,
							state.houses.size(), state.finaleActive, UnsavedConfig.INSTANCE.safeIp
					)), false);
					return 1;
				}))
				.then(CommandManager.literal("sanity")
						.then(CommandManager.argument("value", FloatArgumentType.floatArg(0f, 100f))
								.executes(ctx -> {
									float val = FloatArgumentType.getFloat(ctx, "value");
									UnsavedWorldState state = UnsavedWorldState.get(ctx.getSource().getWorld());
									state.setSanity(val);
									ctx.getSource().sendFeedback(() -> Text.literal("[UnsavedWorld] Sanity set to " + state.getSanity()), false);
									return 1;
								})))
				.then(CommandManager.literal("dread")
						.then(CommandManager.argument("value", FloatArgumentType.floatArg(0f, 100f))
								.executes(ctx -> {
									float val = FloatArgumentType.getFloat(ctx, "value");
									UnsavedWorldState state = UnsavedWorldState.get(ctx.getSource().getWorld());
									state.setDread(val);
									ctx.getSource().sendFeedback(() -> Text.literal("[UnsavedWorld] Dread set to " + state.dread), false);
									return 1;
								})))
				.then(CommandManager.literal("day")
						.then(CommandManager.argument("day", IntegerArgumentType.integer(0, 1000))
								.executes(ctx -> {
									int day = IntegerArgumentType.getInteger(ctx, "day");
									ServerWorld world = ctx.getSource().getWorld();
									long timeOfDay = world.getTimeOfDay() % 24000L;
									world.setTimeOfDay(day * 24000L + timeOfDay);
									ctx.getSource().sendFeedback(() -> Text.literal("[UnsavedWorld] World day set to " + day), false);
									return 1;
								})))
				.then(CommandManager.literal("calm")
						.then(CommandManager.literal("on").executes(ctx -> {
							UnsavedConfig.INSTANCE.calmOverride = true;
							UnsavedConfig.save();
							ctx.getSource().sendFeedback(() -> Text.literal("[UnsavedWorld] Calm mode ON"), false);
							return 1;
						}))
						.then(CommandManager.literal("off").executes(ctx -> {
							UnsavedConfig.INSTANCE.calmOverride = false;
							UnsavedConfig.save();
							ctx.getSource().sendFeedback(() -> Text.literal("[UnsavedWorld] Calm mode OFF"), false);
							return 1;
						})))
				.then(CommandManager.literal("safeip")
						.then(CommandManager.literal("on").executes(ctx -> {
							UnsavedConfig.INSTANCE.safeIp = true;
							UnsavedConfig.save();
							ctx.getSource().sendFeedback(() -> Text.literal("[UnsavedWorld] safeIp ON (127.0.0.1)"), false);
							return 1;
						}))
						.then(CommandManager.literal("off").executes(ctx -> {
							UnsavedConfig.INSTANCE.safeIp = false;
							UnsavedConfig.save();
							ctx.getSource().sendFeedback(() -> Text.literal("[UnsavedWorld] safeIp OFF"), false);
							return 1;
						})))
				.then(CommandManager.literal("reset").executes(ctx -> {
					ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
					ServerWorld world = player.getServerWorld();
					UnsavedWorldState.get(world).reset();
					Box box = player.getBoundingBox().expand(128);
					for (DoppelgangerEntity d : world.getEntitiesByClass(DoppelgangerEntity.class, box, e -> true)) d.discard();
					for (FormerOwnerEntity o : world.getEntitiesByClass(FormerOwnerEntity.class, box, e -> true)) o.discard();
					for (DistortedMinerEntity m : world.getEntitiesByClass(DistortedMinerEntity.class, box, e -> true)) m.discard();
					HorrorDirector.clearEffectsFor(player);
					ctx.getSource().sendFeedback(() -> Text.literal("[UnsavedWorld] Reset complete."), false);
					return 1;
				}))
				.then(CommandManager.literal("trigger")
						.then(CommandManager.argument("event", StringArgumentType.word())
								.suggests(EVENT_SUGGESTIONS)
								.executes(ctx -> trigger(ctx.getSource(), StringArgumentType.getString(ctx, "event")))))
		);
	}

	private static int trigger(ServerCommandSource source, String event) {
		ServerPlayerEntity player = source.getPlayer();
		if (player == null) return 0;
		ServerWorld world = player.getServerWorld();
		UnsavedWorldState state = UnsavedWorldState.get(world);
		long day = world.getTimeOfDay() / 24000L;
		int stage = Math.max(2, state.computeStage(day, UnsavedConfig.INSTANCE.calmDays, UnsavedConfig.INSTANCE.calmOverride));

		boolean ok = switch (event) {
			case "doppelganger_fog" -> HorrorDirector.spawnDoppelganger(world, player, DoppelgangerEntity.MODE_STALKER_FOG);
			case "doppelganger_replay" -> HorrorDirector.spawnDoppelganger(world, player, DoppelgangerEntity.MODE_REPLAY);
			case "doppelganger_stare" -> HorrorDirector.spawnDoppelganger(world, player, DoppelgangerEntity.MODE_STARER);
			case "doppelganger_intrude" -> HorrorDirector.spawnDoppelganger(world, player, DoppelgangerEntity.MODE_INTRUDER);
			case "base_memory" -> BaseMemoryManager.triggerBaseMutation(world, player, state, 3);
			case "sign" -> BaseMemoryManager.placeContextSignNear(world, player.getBlockPos(), player, state, world.getRandom());
			case "impostor" -> ImpostorMobManager.markNearbyMob(world, player, state);
			case "nightmare" -> { SleepNightmareManager.triggerNightmare(world, player, state); yield true; }
			case "liminal" -> LiminalStructureManager.spawnLiminalCorridor(world, player, state);
			case "mineshaft" -> LiminalStructureManager.spawnOldMineshaft(world, player, state);
			case "creeper" -> send(player, HorrorEffectType.FAKE_CREEPER, 28, 2, "");
			case "vacuum" -> { HorrorDirector.startAudioVacuum(player, 20 * 12); yield true; }
			case "heartbeat" -> { HorrorDirector.startHeartbeatBehind(player); yield true; }
			case "footstep" -> send(player, HorrorEffectType.BEHIND_FOOTSTEP, 15, 1, "");
			case "mirror" -> send(player, HorrorEffectType.MIRROR_SNAP, 34, 2, "");
			case "cursor" -> send(player, HorrorEffectType.CURSOR_JERK, 15, 2, "");
			case "hotbar" -> send(player, HorrorEffectType.HOTBAR_FLICKER, 35, 2, "");
			case "doll" -> send(player, HorrorEffectType.DOLL_GLITCH, 90, 2, "");
			case "lava_flash" -> { HorrorDirector.triggerPhantomLavaFlash(world, player); yield true; }
			case "fake_join" -> { FakeMessageManager.sendFakeJoin(world, player, state); yield true; }
			case "afk" -> { PhantomBodyManager.triggerAfkCreep(world, player); yield true; }
			case "shadow" -> send(player, HorrorEffectType.HALLUCINATION_SHADOW, 50, 3, "");
			case "blink" -> send(player, HorrorEffectType.SCREEN_BLINK, 20, 3, "");
			case "disconnect_flash" -> send(player, HorrorEffectType.FAKE_DISCONNECT_FLASH, 28, 2, "");
			case "whisper" -> send(player, HorrorEffectType.DREAD_WHISPER, 100, 1, "unsaved_world.whisper." + (1 + world.getRandom().nextInt(8)));
			case "decay" -> WorldDecayManager.triggerRandomDecay(world, player, state, stage);
			case "sinkhole" -> WorldDecayManager.triggerSinkhole(world, player, stage);
			case "fire" -> WorldDecayManager.triggerFire(world, player, stage);
			case "explosion" -> WorldDecayManager.triggerExplosion(world, player, stage);
			case "fissure" -> WorldDecayManager.triggerFissure(world, player, stage);
			case "blight" -> WorldDecayManager.triggerSurfaceBlight(world, player, stage);
			case "collapse" -> WorldDecayManager.triggerCaveCollapse(world, player, stage);
			case "house_intact" -> HouseStructureManager.spawnHouseNear(world, player, state, HouseStructureManager.TYPE_INTACT);
			case "house_burning" -> HouseStructureManager.spawnHouseNear(world, player, state, HouseStructureManager.TYPE_BURNING);
			case "house_cutoff" -> HouseStructureManager.spawnHouseNear(world, player, state, HouseStructureManager.TYPE_CUTOFF);
			case "house_mimic" -> HouseStructureManager.spawnHouseNear(world, player, state, HouseStructureManager.TYPE_MIMIC);
			case "owner" -> {
				UnsavedWorldState.HouseRecord dummy = new UnsavedWorldState.HouseRecord(player.getBlockPos(), 0, 0, true);
				HouseStructureManager.spawnFormerOwnerBehind(world, player, dummy);
				yield true;
			}
			case "miner" -> HorrorDirector.spawnDistortedMiner(world, player);
			case "finale" -> { FinalePuzzleManager.activateFinale(world, player, state); yield true; }
			case "doppelganger_lunge" -> HorrorDirector.spawnDoppelganger(world, player, DoppelgangerEntity.MODE_LUNGE);
			case "doppelganger_runby" -> HorrorDirector.spawnDoppelganger(world, player, DoppelgangerEntity.MODE_RUNBY);
			case "doppelganger_bed" -> HorrorDirector.spawnDoppelganger(world, player, DoppelgangerEntity.MODE_BED_GHOST);
			case "floor_drop" -> { HorrorDirector.triggerFakeFloorDrop(world, player); yield true; }
			case "torch_wave" -> HorrorDirector.triggerTorchWave(world, player) > 0;
			case "fake_coords" -> { HorrorDirector.sendFakeCoordChat(player, world); yield true; }
			case "block_echo" -> send(player, HorrorEffectType.BLOCK_ECHO, 15, 0, "");
			case "double_step" -> send(player, HorrorEffectType.DOUBLE_STEP, 15, 0, "");
			case "ghost_item" -> send(player, HorrorEffectType.GHOST_HELD_ITEM, 16, 1, "");
			case "black_sun" -> send(player, HorrorEffectType.BLACK_SUN_FREEZE, 80, 1, "");
			case "fake_friend_chat" -> com.unsavedworld.system.FakeFriendManager.triggerFakeFriendChat(world, player);
			case "fake_friend_leave" -> com.unsavedworld.system.FakeFriendManager.triggerFakeFriendLeave(world, player);
			case "dig_below" -> com.unsavedworld.system.FakeFriendManager.triggerDiggingBelow(world, player);
			case "fake_friend_clone" -> com.unsavedworld.system.FakeFriendManager.spawnFakeFriendClone(world, player, DoppelgangerEntity.MODE_STALKER_FOG);
			case "voice_echo" -> {
				ServerPlayerEntity other = com.unsavedworld.system.FakeFriendManager.pickOtherPlayer(world.getServer(), player);
				java.util.UUID speaker = other != null ? other.getUuid() : player.getUuid();
				yield com.unsavedworld.compat.UnsavedVoiceChatPlugin.replayVoiceEcho(speaker, player, player.getPos().add(0, -3, 0));
			}
			default -> {
				source.sendError(Text.literal("Unknown event: " + event));
				yield false;
			}
		};

		source.sendFeedback(() -> Text.literal("[UnsavedWorld] Trigger '" + event + "': " + (ok ? "OK" : "skipped")), false);
		return ok ? 1 : 0;
	}

	private static boolean send(ServerPlayerEntity player, HorrorEffectType type, int ticks, int intensity, String text) {
		ServerPlayNetworking.send(player, HorrorEffectPayload.of(type, ticks, intensity, text));
		return true;
	}
}
