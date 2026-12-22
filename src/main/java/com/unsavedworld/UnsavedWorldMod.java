package com.unsavedworld;

import com.unsavedworld.command.UnsavedCommand;
import com.unsavedworld.config.UnsavedConfig;
import com.unsavedworld.entity.FormerOwnerEntity;
import com.unsavedworld.entity.ModEntities;
import com.unsavedworld.network.ClientLocalePayload;
import com.unsavedworld.network.DialogueChoicePayload;
import com.unsavedworld.network.DialogueOpenPayload;
import com.unsavedworld.network.HorrorEffectPayload;
import com.unsavedworld.network.HorrorStatePayload;
import com.unsavedworld.state.UnsavedWorldState;
import com.unsavedworld.system.FinalePuzzleManager;
import com.unsavedworld.system.HorrorDirector;
import com.unsavedworld.system.HouseStructureManager;
import com.unsavedworld.system.ImpostorMobManager;
import com.unsavedworld.system.SleepNightmareManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.CraftingTableBlock;
import net.minecraft.block.FurnaceBlock;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class UnsavedWorldMod implements ModInitializer {
	public static final String MOD_ID = "unsaved_world";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static Identifier id(String path) {
		return Identifier.of(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		UnsavedConfig.load();
		ModEntities.register();
		com.unsavedworld.sound.ModSounds.register();

		// S2C payloads
		PayloadTypeRegistry.playS2C().register(HorrorStatePayload.ID, HorrorStatePayload.CODEC);
		PayloadTypeRegistry.playS2C().register(HorrorEffectPayload.ID, HorrorEffectPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(DialogueOpenPayload.ID, DialogueOpenPayload.CODEC);

		// C2S payloads
		PayloadTypeRegistry.playC2S().register(DialogueChoicePayload.ID, DialogueChoicePayload.CODEC);
		PayloadTypeRegistry.playC2S().register(ClientLocalePayload.ID, ClientLocalePayload.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(DialogueChoicePayload.ID, (payload, context) ->
				context.server().execute(() -> {
					ServerPlayerEntity player = context.player();
					Entity entity = player.getServerWorld().getEntityById(payload.entityId());
					if (entity instanceof FormerOwnerEntity owner) {
						owner.handlePlayerChoice(player, payload.choiceIndex());
					}
				})
		);

		ServerPlayNetworking.registerGlobalReceiver(ClientLocalePayload.ID, (payload, context) ->
				context.server().execute(() ->
						HouseStructureManager.setPlayerLocale(context.player().getUuid(), payload.languageCode())
				)
		);

		// Intercept chat for 0% sanity ARG puzzle answer
		ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, params) ->
				FinalePuzzleManager.handleChatMessage(sender.getServer(), sender, message.getContent().getString())
		);

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
				UnsavedCommand.register(dispatcher)
		);

		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(server ->
				HorrorDirector.resetAllSessions()
		);

		ServerTickEvents.END_SERVER_TICK.register(HorrorDirector::tickServer);

		UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
			if (!world.isClient && player instanceof ServerPlayerEntity sp && world instanceof ServerWorld sw) {
				var block = sw.getBlockState(hitResult.getBlockPos()).getBlock();
				UnsavedWorldState state = UnsavedWorldState.get(sw);
				if (block instanceof net.minecraft.block.DoorBlock && HorrorDirector.shouldJamDoor(sw, sp, hitResult.getBlockPos())) {
					return ActionResult.FAIL;
				}
				if (block instanceof CraftingTableBlock || block instanceof FurnaceBlock) {
					state.setBasePos(hitResult.getBlockPos());
				} else if (block instanceof ChestBlock) {
					state.setBasePos(hitResult.getBlockPos());
					state.addMemory("OPENED_CHEST", hitResult.getBlockPos(), sw.getTime());
				} else if (player.getStackInHand(hand).isOf(Blocks.TORCH.asItem())) {
					state.addMemory("LEFT_TORCH", hitResult.getBlockPos(), sw.getTime());
				}
			}
			return ActionResult.PASS;
		});

		PlayerBlockBreakEvents.AFTER.register((world, player, pos, stateBlock, blockEntity) -> {
			if (!world.isClient && world instanceof ServerWorld sw && player instanceof ServerPlayerEntity sp) {
				UnsavedWorldState state = UnsavedWorldState.get(sw);
				if (pos.getY() < 20) {
					state.addMemory("MINED_DEEP", pos, sw.getTime());
				} else if (stateBlock.isOf(Blocks.TORCH)) {
					state.addMemory("LEFT_TORCH", pos, sw.getTime());
				}
				HorrorDirector.scheduleBlockBreakEcho(sw, sp);
			}
		});

		AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
			if (!world.isClient && player instanceof ServerPlayerEntity sp && world instanceof ServerWorld sw
					&& entity instanceof PassiveEntity passive) {
				if (ImpostorMobManager.handleImpostorHitOrKill(sw, passive, sp, false)) {
					return ActionResult.SUCCESS;
				}
			}
			return ActionResult.PASS;
		});

		ServerLivingEntityEvents.AFTER_DEATH.register((LivingEntity entity, net.minecraft.entity.damage.DamageSource damageSource) -> {
			if (entity.getWorld() instanceof ServerWorld sw && damageSource.getAttacker() instanceof ServerPlayerEntity sp) {
				ImpostorMobManager.handleImpostorHitOrKill(sw, entity, sp, true);
			}
			if (entity instanceof ServerPlayerEntity sp && sp.getWorld() instanceof ServerWorld sw) {
				UnsavedWorldState state = UnsavedWorldState.get(sw);
				state.addMemory("TOOK_DAMAGE", sp.getBlockPos(), sw.getTime());
				state.addDread(4.0f);
			}
		});

		EntitySleepEvents.START_SLEEPING.register((entity, sleepingPos) -> {
			if (entity instanceof ServerPlayerEntity sp && sp.getWorld() instanceof ServerWorld sw) {
				UnsavedWorldState state = UnsavedWorldState.get(sw);
				state.setBasePos(sleepingPos);
				long day = sw.getTimeOfDay() / 24000L;
				int stage = state.computeStage(day, UnsavedConfig.INSTANCE.calmDays, UnsavedConfig.INSTANCE.calmOverride);
				if (UnsavedConfig.INSTANCE.sleepNightmare && !state.finaleActive && stage >= 2 && sw.getRandom().nextFloat() < (0.28f + stage * 0.1f)) {
					sw.getServer().execute(() -> SleepNightmareManager.triggerNightmare(sw, sp, state));
				}
			}
		});

		EntitySleepEvents.STOP_SLEEPING.register((entity, sleepingPos) -> {
			if (entity instanceof ServerPlayerEntity sp && sp.getWorld() instanceof ServerWorld sw) {
				long timeOfDay = sw.getTimeOfDay() % 24000L;
				if (timeOfDay < 3000L && sw.getLightLevel(sp.getBlockPos()) >= 8) {
					UnsavedWorldState.get(sw).addSanity(22.0f);
				}
			}
		});

		LOGGER.info("The Unsaved World initialized (solo psychological horror).");
	}
}
