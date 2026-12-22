package com.unsavedworld.entity;

import com.unsavedworld.network.DialogueOpenPayload;
import com.unsavedworld.network.HorrorEffectPayload;
import com.unsavedworld.network.HorrorEffectType;
import com.unsavedworld.state.UnsavedWorldState;
import com.unsavedworld.system.BaseMemoryManager;
import com.unsavedworld.system.HorrorDirector;
import com.unsavedworld.system.WorldDecayManager;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;

import java.util.UUID;

public class FormerOwnerEntity extends PathAwareEntity {
	private static final String[] WEIRD_NAMES = {
			"save_err_02", "last_player", "unwritten", "prev_owner", "corrupted_0", "dont_save"
	};

	private UUID targetPlayerId;
	private int scenarioId = 0;
	private int dialogueStep = 0; // 0=intro waiting 2.5s, 1=menu open, 2=outro waiting 2.5s, 3=vanish
	private int stepTicks = 0;
	private String ownerName = "save_err_02";
	private String langCode = "ru_ru";

	public FormerOwnerEntity(EntityType<? extends PathAwareEntity> entityType, World world) {
		super(entityType, world);
		this.setPersistent();
		this.setSilent(true);
		this.setCustomNameVisible(true);
	}

	public static DefaultAttributeContainer.Builder createOwnerAttributes() {
		return createMobAttributes()
				.add(EntityAttributes.GENERIC_MAX_HEALTH, 40.0)
				.add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.2)
				.add(EntityAttributes.GENERIC_FOLLOW_RANGE, 48.0);
	}

	public void startEncounter(ServerPlayerEntity player, int scenario, String playerLang) {
		this.targetPlayerId = player.getUuid();
		this.scenarioId = Math.abs(scenario) % 4;
		this.langCode = (playerLang != null && playerLang.startsWith("ru")) ? "ru_ru" : "en_us";
		this.ownerName = WEIRD_NAMES[this.random.nextInt(WEIRD_NAMES.length)];
		this.setCustomName(Text.literal(this.ownerName));
		this.dialogueStep = 0;
		this.stepTicks = 0;

		lookAtPlayer(player);
		// Lock player camera onto owner immediately
		sendCameraLock(player);

		// Send opening line in chat right away
		String intro = getIntroLine();
		player.sendMessage(Text.literal("<" + ownerName + "> " + intro), false);
		player.getServerWorld().playSound(null, this.getBlockPos(), SoundEvents.BLOCK_WOODEN_DOOR_CLOSE, SoundCategory.BLOCKS, 0.65f, 0.6f);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.getWorld().isClient) return;

		ServerWorld sw = (ServerWorld) this.getWorld();
		ServerPlayerEntity player = resolveTarget(sw);
		if (player == null || !player.isAlive() || this.squaredDistanceTo(player) > 36.0 * 36.0) {
			if (player != null) {
				ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.CAMERA_UNLOCK, 0, 0, ""));
			}
			this.discard();
			return;
		}

		lookAtPlayer(player);
		stepTicks++;

		if (dialogueStep == 0) {
			// Hold lock and keep player facing owner for 2.5 seconds (50 ticks) before opening menu
			if (stepTicks % 10 == 0) {
				sendCameraLock(player);
			}
			if (stepTicks >= 50) {
				dialogueStep = 1;
				stepTicks = 0;
				sendChoiceMenu(player);
			}
		} else if (dialogueStep == 1) {
			// Waiting for player response (safety timeout 90 seconds)
			if (stepTicks >= 1800) {
				finishDialogue(sw, player, 2);
			}
		} else if (dialogueStep == 2) {
			// Wait 2.5s after final reply before unlocking & vanishing
			if (stepTicks >= 50) {
				ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.CAMERA_UNLOCK, 0, 0, ""));
				vanish(sw);
			}
		}
	}

	public void handlePlayerChoice(ServerPlayerEntity player, int choiceIndex) {
		if (this.getWorld().isClient || dialogueStep != 1) return;
		if (targetPlayerId != null && !targetPlayerId.equals(player.getUuid())) return;
		finishDialogue((ServerWorld) this.getWorld(), player, MathHelper.clamp(choiceIndex, 0, 2));
	}

	private void finishDialogue(ServerWorld sw, ServerPlayerEntity player, int choice) {
		dialogueStep = 2;
		stepTicks = 0;
		UnsavedWorldState state = UnsavedWorldState.get(sw);
		boolean ru = langCode.startsWith("ru");

		String reply;
		switch (scenarioId) {
			case 0 -> { // Annoyed owner
				if (choice == 0) {
					reply = ru ? "ладно. забери еду и выйди" : "fine. take some food and go";
					state.adjustTrust(2);
					state.addSanity(10.0f);
					player.giveItemStack(new ItemStack(Items.BREAD, 4));
					player.giveItemStack(new ItemStack(Items.TORCH, 8));
				} else if (choice == 1) {
					reply = ru ? "прошлый тоже так сказал" : "last one said that too";
					state.adjustTrust(-2);
					state.addSanity(-12.0f);
					BaseMemoryManager.triggerBaseMutation(sw, player, state, 3);
				} else {
					reply = ru ? "выходил на 99%. не вышло" : "hit save at 99%. didnt finish";
					state.adjustTrust(1);
					state.addSanity(-4.0f);
				}
			}
			case 1 -> { // Confused owner
				if (choice == 0) {
					reply = ru ? "тогда не оборачивайся" : "then dont look back";
					state.adjustTrust(-1);
					state.addSanity(-10.0f);
					HorrorDirector.spawnDoppelganger(sw, player, DoppelgangerEntity.MODE_STALKER_FOG);
				} else if (choice == 1) {
					reply = ru ? "держись у света. костёр помогает" : "stay by light. campfires help";
					state.adjustTrust(3);
					state.addSanity(14.0f);
					state.decayPausedUntilTick = sw.getTime() + 20L * 180L;
					state.markDirty();
				} else {
					reply = ru ? "..." : "...";
					this.setCustomName(Text.literal(player.getGameProfile().getName()));
					state.addSanity(-14.0f);
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.SCREEN_BLINK, 14, 3, ""));
				}
			}
			case 2 -> { // Paranoid owner
				if (choice == 0) {
					reply = ru ? "оно путает сохранения" : "it mixes up the saves";
					state.adjustTrust(1);
					state.addSanity(-3.0f);
				} else if (choice == 1) {
					reply = ru ? "врёшь. слышишь дверь?" : "lying. hear the door?";
					state.adjustTrust(-2);
					state.addSanity(-9.0f);
					HorrorDirector.startAudioVacuum(player, 20 * 10);
				} else {
					reply = ru ? "уже горит" : "already burning";
					state.addSanity(-11.0f);
					WorldDecayManager.triggerFire(sw, player, 2);
				}
			}
			default -> { // Glitched echo
				if (choice == 0) {
					reply = ru ? "я тоже так думал" : "thought so too";
					state.addSanity(-5.0f);
					BaseMemoryManager.placeContextSignNear(sw, this.getBlockPos(), player, state, sw.getRandom());
				} else if (choice == 1) {
					reply = ru ? "save_write_failed" : "save_write_failed";
					state.addSanity(-12.0f);
					ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.FAKE_DISCONNECT_FLASH, 18, 2, ""));
				} else {
					reply = ru ? "закроешь игру — хуже будет" : "closing it makes it worse";
					state.adjustTrust(-1);
					state.addSanity(-8.0f);
				}
			}
		}

		player.sendMessage(Text.literal("<" + ownerName + "> " + reply), false);
	}

	private void sendChoiceMenu(ServerPlayerEntity player) {
		boolean ru = langCode.startsWith("ru");
		String prompt;
		String o1, o2, o3;
		switch (scenarioId) {
			case 0 -> {
				prompt = ru ? "ты что тут делаешь?" : "what are you doing here?";
				o1 = ru ? "извини, просто зашёл" : "sorry, just looked inside";
				o2 = ru ? "это мой мир" : "this is my world now";
				o3 = ru ? "что тут случилось?" : "what happened here?";
			}
			case 1 -> {
				prompt = ru ? "я же удалил этот мир" : "i deleted this world";
				o1 = ru ? "я не ты" : "im not you";
				o2 = ru ? "как отсюда выйти?" : "how do you get out?";
				o3 = ru ? "[молчать]" : "[say nothing]";
			}
			case 2 -> {
				prompt = ru ? "ты привёл это сюда?" : "did you bring it in?";
				o1 = ru ? "кого?" : "bring what?";
				o2 = ru ? "никого нет" : "nothing is there";
				o3 = ru ? "надо уходить" : "we should leave";
			}
			default -> {
				prompt = ru ? "зачем вернулся?" : "why did you come back?";
				o1 = ru ? "я только начал" : "i just started";
				o2 = ru ? "кто ты?" : "who are you?";
				o3 = ru ? "выйду сейчас" : "ill just quit";
			}
		}
		ServerPlayNetworking.send(player, new DialogueOpenPayload(
				this.getId(), ownerName, prompt, o1, o2, o3, true
		));
	}

	private String getIntroLine() {
		boolean ru = langCode.startsWith("ru");
		return switch (scenarioId) {
			case 0 -> ru ? "стой. ты что у меня дома делаешь?" : "hey. what are you doing in my house?";
			case 1 -> ru ? "подожди... я же только что удалил этот мир." : "wait... i just deleted this world.";
			case 2 -> ru ? "тихо. дверь закрой." : "quiet. shut the door.";
			default -> ru ? "error: owner already inside. зачем вернулся?" : "error: owner already inside. why come back?";
		};
	}

	private void sendCameraLock(ServerPlayerEntity player) {
		double dx = this.getX() - player.getX();
		double dy = this.getEyeY() - player.getEyeY();
		double dz = this.getZ() - player.getZ();
		double h = Math.sqrt(dx * dx + dz * dz);
		float yaw = (float) (MathHelper.atan2(dz, dx) * 180.0 / Math.PI) - 90.0f;
		float pitch = (float) (-(MathHelper.atan2(dy, h) * 180.0 / Math.PI));
		ServerPlayNetworking.send(player, HorrorEffectPayload.of(
				HorrorEffectType.CAMERA_LOCK_LOOK,
				200,
				Math.round(yaw * 100f),
				String.valueOf(pitch)
		));
	}

	private void lookAtPlayer(ServerPlayerEntity player) {
		double dx = player.getX() - this.getX();
		double dy = player.getEyeY() - this.getEyeY();
		double dz = player.getZ() - this.getZ();
		double h = Math.sqrt(dx * dx + dz * dz);
		float yaw = (float) (MathHelper.atan2(dz, dx) * 180.0 / Math.PI) - 90.0f;
		float pitch = (float) (-(MathHelper.atan2(dy, h) * 180.0 / Math.PI));
		this.setYaw(yaw);
		this.setHeadYaw(yaw);
		this.setBodyYaw(yaw);
		this.setPitch(pitch);
	}

	private void vanish(ServerWorld sw) {
		sw.spawnParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 1.0, this.getZ(), 12, 0.25, 0.5, 0.25, 0.02);
		sw.playSound(null, this.getBlockPos(), SoundEvents.AMBIENT_CAVE.value(), SoundCategory.AMBIENT, 0.65f, 0.55f);
		this.discard();
	}

	private ServerPlayerEntity resolveTarget(ServerWorld sw) {
		if (targetPlayerId == null) return null;
		return sw.getServer().getPlayerManager().getPlayer(targetPlayerId);
	}

	@Override
	public boolean damage(DamageSource source, float amount) {
		if (!this.getWorld().isClient && this.getWorld() instanceof ServerWorld sw && source.getAttacker() instanceof ServerPlayerEntity player) {
			UnsavedWorldState state = UnsavedWorldState.get(sw);
			state.adjustTrust(-3);
			state.addSanity(-14.0f);
			ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.CAMERA_UNLOCK, 0, 0, ""));
			ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.SCREEN_BLINK, 12, 3, ""));
			player.damage(sw.getDamageSources().magic(), 3.0f);
			player.sendMessage(Text.literal("<" + ownerName + "> " + (langCode.startsWith("ru") ? "зря" : "bad idea")), false);
			vanish(sw);
			return false;
		}
		return super.damage(source, amount);
	}

	@Override
	public boolean cannotDespawn() {
		return true;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public void writeCustomDataToNbt(NbtCompound nbt) {
		super.writeCustomDataToNbt(nbt);
		nbt.putInt("Scenario", scenarioId);
		nbt.putInt("Step", dialogueStep);
		nbt.putInt("StepTicks", stepTicks);
		nbt.putString("OwnerName", ownerName);
		nbt.putString("Lang", langCode);
		if (targetPlayerId != null) {
			nbt.putUuid("Target", targetPlayerId);
		}
	}

	@Override
	public void readCustomDataFromNbt(NbtCompound nbt) {
		super.readCustomDataFromNbt(nbt);
		scenarioId = nbt.getInt("Scenario");
		dialogueStep = nbt.getInt("Step");
		stepTicks = nbt.getInt("StepTicks");
		ownerName = nbt.contains("OwnerName") ? nbt.getString("OwnerName") : "save_err_02";
		langCode = nbt.contains("Lang") ? nbt.getString("Lang") : "ru_ru";
		if (nbt.containsUuid("Target")) {
			targetPlayerId = nbt.getUuid("Target");
		}
	}
}
