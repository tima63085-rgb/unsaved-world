package com.unsavedworld.entity;

import com.unsavedworld.config.UnsavedConfig;
import com.unsavedworld.network.HorrorEffectPayload;
import com.unsavedworld.network.HorrorEffectType;
import com.unsavedworld.state.UnsavedWorldState;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.block.DoorBlock;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class DoppelgangerEntity extends PathAwareEntity {
	public static final int MODE_STALKER_FOG = 0;
	public static final int MODE_REPLAY = 1;
	public static final int MODE_STARER = 2;
	public static final int MODE_INTRUDER = 3;
	public static final int MODE_LUNGE = 4;      // Stage 1: snaps camera, rushes in, 1-2 dmg + 5-7s Blindness
	public static final int MODE_RUNBY = 5;      // Stage 4: sprints past player without hitting and vanishes
	public static final int MODE_BED_GHOST = 6;  // Stage 2: lingers by player's bed, vanishes when approached

	private static final TrackedData<Integer> MODE = DataTracker.registerData(DoppelgangerEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Optional<UUID>> OWNER_UUID = DataTracker.registerData(DoppelgangerEntity.class, TrackedDataHandlerRegistry.OPTIONAL_UUID);
	private static final TrackedData<Boolean> HOLLOW_EYES = DataTracker.registerData(DoppelgangerEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

	private int lifeTicks = 0;
	private int maxLifeTicks = 20 * 35;
	private int replayIndex = 0;
	private int stareTicks = 0;
	private int doorBreakCooldown = 0;
	private boolean lungeTurnSent = false;
	private double runbyTargetX = 0;
	private double runbyTargetZ = 0;

	public DoppelgangerEntity(EntityType<? extends PathAwareEntity> entityType, World world) {
		super(entityType, world);
		this.setPersistent();
		this.setSilent(true);
	}

	public static DefaultAttributeContainer.Builder createDoppelgangerAttributes() {
		return createMobAttributes()
				.add(EntityAttributes.GENERIC_MAX_HEALTH, 40.0)
				.add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.30)
				.add(EntityAttributes.GENERIC_FOLLOW_RANGE, 64.0)
				.add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 3.0);
	}

	@Override
	protected void initDataTracker(DataTracker.Builder builder) {
		super.initDataTracker(builder);
		builder.add(MODE, MODE_STALKER_FOG);
		builder.add(OWNER_UUID, Optional.empty());
		builder.add(HOLLOW_EYES, false);
	}

	public int getMode() {
		return this.dataTracker.get(MODE);
	}

	public void setMode(int mode) {
		this.dataTracker.set(MODE, mode);
		this.dataTracker.set(HOLLOW_EYES, mode == MODE_STARER || mode == MODE_INTRUDER || mode == MODE_LUNGE);
	}

	public Optional<UUID> getOwnerUuid() {
		return this.dataTracker.get(OWNER_UUID);
	}

	public void setOwnerUuid(UUID uuid) {
		this.dataTracker.set(OWNER_UUID, Optional.ofNullable(uuid));
	}

	public boolean hasHollowEyes() {
		return this.dataTracker.get(HOLLOW_EYES);
	}

	public void configure(ServerPlayerEntity owner, int mode, int durationTicks) {
		setOwnerUuid(owner.getUuid());
		setMode(mode);
		this.maxLifeTicks = durationTicks;
		this.setCustomNameVisible(false);
		this.setSneaking(mode == MODE_BED_GHOST);

		if (mode == MODE_INTRUDER || mode == MODE_REPLAY || mode == MODE_LUNGE || mode == MODE_RUNBY) {
			copyEquipmentFrom(owner);
		} else {
			this.equipStack(EquipmentSlot.MAINHAND, owner.getMainHandStack().copy());
		}

		if (mode == MODE_REPLAY && owner.getWorld() instanceof ServerWorld sw) {
			List<UnsavedWorldState.TrailSample> trail = UnsavedWorldState.get(sw).snapshotTrail();
			if (!trail.isEmpty()) {
				this.replayIndex = Math.max(0, trail.size() - 80);
				UnsavedWorldState.TrailSample start = trail.get(replayIndex);
				this.refreshPositionAndAngles(start.x(), start.y(), start.z(), start.yaw(), start.pitch());
			}
		}

		if (mode == MODE_RUNBY) {
			// Aim across the player's path so it sprints past without hitting
			float perpRad = (owner.getYaw() + 90f) * ((float) Math.PI / 180f);
			double sign = this.random.nextBoolean() ? 1.0 : -1.0;
			this.runbyTargetX = owner.getX() - MathHelper.sin(perpRad) * 14.0 * sign;
			this.runbyTargetZ = owner.getZ() + MathHelper.cos(perpRad) * 14.0 * sign;
		}
	}

	private void copyEquipmentFrom(ServerPlayerEntity owner) {
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			if (slot == EquipmentSlot.OFFHAND) continue;
			this.equipStack(slot, owner.getEquippedStack(slot).copy());
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (this.getWorld().isClient) {
			if (this.hasHollowEyes() && this.random.nextInt(4) == 0) {
				this.getWorld().addParticle(
						ParticleTypes.SMOKE,
						this.getX() + (this.random.nextDouble() - 0.5) * 0.5,
						this.getY() + this.random.nextDouble() * 1.7,
						this.getZ() + (this.random.nextDouble() - 0.5) * 0.5,
						0.0, 0.01, 0.0
				);
			}
			return;
		}

		lifeTicks++;
		if (lifeTicks > maxLifeTicks) {
			vanishSilently();
			return;
		}

		ServerWorld sw = (ServerWorld) this.getWorld();
		ServerPlayerEntity target = resolveOwner(sw);
		if (target == null) {
			vanishSilently();
			return;
		}

		switch (getMode()) {
			case MODE_STALKER_FOG -> tickStalker(sw, target);
			case MODE_REPLAY -> tickReplay(sw, target);
			case MODE_STARER -> tickStarer(sw, target);
			case MODE_INTRUDER -> tickIntruder(sw, target);
			case MODE_LUNGE -> tickLunge(sw, target);
			case MODE_RUNBY -> tickRunby(sw, target);
			case MODE_BED_GHOST -> tickBedGhost(sw, target);
			default -> tickStalker(sw, target);
		}
	}

	private void tickLunge(ServerWorld sw, ServerPlayerEntity player) {
		lookDirectlyAt(player);
		if (!lungeTurnSent) {
			lungeTurnSent = true;
			double dx = this.getX() - player.getX();
			double dy = this.getEyeY() - player.getEyeY();
			double dz = this.getZ() - player.getZ();
			double h = Math.sqrt(dx * dx + dz * dz);
			float yaw = (float) (MathHelper.atan2(dz, dx) * 180.0 / Math.PI) - 90.0f;
			float pitch = (float) (-(MathHelper.atan2(dy, h) * 180.0 / Math.PI));
			ServerPlayNetworking.send(player, HorrorEffectPayload.of(
					HorrorEffectType.CAMERA_LOCK_LOOK,
					18,
					Math.round(yaw * 100f),
					String.valueOf(pitch)
			));
			sw.playSound(null, player.getBlockPos(), SoundEvents.ENTITY_ENDERMAN_STARE, SoundCategory.HOSTILE, 0.7f, 0.55f);
		}

		// Dash straight toward player
		Vec3d toPlayer = player.getPos().subtract(this.getPos());
		double dist = toPlayer.length();
		if (dist > 0.1) {
			Vec3d step = toPlayer.normalize().multiply(0.55);
			this.setVelocity(step.x, this.getVelocity().y, step.z);
			this.velocityModified = true;
		}

		if (dist <= 1.75 && player.canSee(this)) {
			float dmg = 1.0f + this.random.nextInt(2); // 1-2 damage (0.5 - 1 heart)
			int blindTicks = 100 + this.random.nextInt(41); // 5-7 seconds
			player.damage(sw.getDamageSources().magic(), dmg);
			player.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, blindTicks, 0, false, false, true));
			sw.playSound(null, player.getBlockPos(), SoundEvents.ENTITY_PLAYER_HURT, SoundCategory.PLAYERS, 0.9f, 0.6f);
			ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.CAMERA_UNLOCK, 0, 0, ""));
			ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.MIRROR_SNAP, 16, 2, ""));
			UnsavedWorldState.get(sw).addSanity(-3.0f);
			vanishSilently();
		} else if (lifeTicks >= 26) {
			ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.CAMERA_UNLOCK, 0, 0, ""));
			vanishSilently();
		}
	}

	private void tickRunby(ServerWorld sw, ServerPlayerEntity player) {
		this.getNavigation().startMovingTo(runbyTargetX, this.getY(), runbyTargetZ, 1.55);
		if (lifeTicks % 6 == 0) {
			sw.playSound(null, this.getBlockPos(), SoundEvents.BLOCK_STONE_STEP, SoundCategory.PLAYERS, 0.7f, 0.8f);
		}
		if (this.squaredDistanceTo(runbyTargetX, this.getY(), runbyTargetZ) < 3.0 || lifeTicks >= 70) {
			vanishSilently();
		}
	}

	private void tickBedGhost(ServerWorld sw, ServerPlayerEntity player) {
		lookDirectlyAt(player);
		if (this.squaredDistanceTo(player) < 16.0 || (isPlayerLookingAtMe(player, 0.92) && lifeTicks > 30)) {
			sw.playSound(null, this.getBlockPos(), SoundEvents.BLOCK_WOOL_STEP, SoundCategory.BLOCKS, 0.6f, 0.6f);
			vanishSilently();
		}
	}

	private void tickStalker(ServerWorld sw, ServerPlayerEntity player) {
		lookDirectlyAt(player);
		if (isPlayerLookingAtMe(player, 0.94)) {
			stareTicks++;
			if (stareTicks >= 6) {
				UnsavedWorldState.get(sw).addSanity(-2.5f);
				UnsavedWorldState.get(sw).addMemory("SAW_DOUBLE", this.getBlockPos(), sw.getTime());
				ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.BEHIND_FOOTSTEP, 10, 1, ""));
				vanishSilently();
			}
		} else {
			stareTicks = Math.max(0, stareTicks - 1);
		}
	}

	private void tickReplay(ServerWorld sw, ServerPlayerEntity player) {
		if (lifeTicks % 8 == 0) {
			List<UnsavedWorldState.TrailSample> trail = UnsavedWorldState.get(sw).snapshotTrail();
			if (replayIndex < trail.size()) {
				UnsavedWorldState.TrailSample sample = trail.get(replayIndex++);
				this.setPosition(sample.x(), sample.y(), sample.z());
				this.setYaw(sample.yaw());
				this.setHeadYaw(sample.yaw());
				this.setBodyYaw(sample.yaw());
				this.setPitch(sample.pitch());
				this.setSneaking(sample.sneaking());
				if (sample.swinging()) {
					this.swingHand(Hand.MAIN_HAND);
				}
			} else {
				setMode(MODE_STARER);
				this.maxLifeTicks = lifeTicks + 20 * 14;
				ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.SCREEN_BLINK, 8, 1, ""));
			}
		}
		if (this.squaredDistanceTo(player) < 9.0 && isPlayerLookingAtMe(player, 0.85)) {
			setMode(MODE_STARER);
			UnsavedWorldState.get(sw).addSanity(-3.5f);
		}
	}

	private void tickStarer(ServerWorld sw, ServerPlayerEntity player) {
		lookDirectlyAt(player);
		this.setSneaking(false);
		if (this.squaredDistanceTo(player) < 6.25 && lifeTicks > 40) {
			ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.MIRROR_SNAP, 26, 2, ""));
			UnsavedWorldState.get(sw).addSanity(-4.0f);
			vanishSilently();
		}
		if (isPlayerLookingAtMe(player, 0.96)) {
			stareTicks++;
			if (stareTicks > 25) {
				ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.SCREEN_BLINK, 10, 2, ""));
				sw.playSound(null, player.getBlockPos(), SoundEvents.ENTITY_ENDERMAN_STARE, SoundCategory.AMBIENT, 0.35f, 0.45f);
				vanishSilently();
			}
		}
	}

	private void tickIntruder(ServerWorld sw, ServerPlayerEntity player) {
		lookDirectlyAt(player);
		double distSq = this.squaredDistanceTo(player);
		if (distSq > 4.0) {
			this.getNavigation().startMovingTo(player, 0.92);
		}

		if (doorBreakCooldown > 0) doorBreakCooldown--;

		if (UnsavedConfig.INSTANCE.allowDoorBreaking && doorBreakCooldown == 0 && lifeTicks % 20 == 0) {
			BlockPos center = this.getBlockPos();
			for (BlockPos pos : BlockPos.iterate(center.add(-1, 0, -1), center.add(1, 1, 1))) {
				BlockState state = sw.getBlockState(pos);
				if (state.getBlock() instanceof DoorBlock) {
					this.swingHand(Hand.MAIN_HAND);
					sw.playSound(null, pos, SoundEvents.ENTITY_ZOMBIE_BREAK_WOODEN_DOOR, SoundCategory.HOSTILE, 0.9f, 0.7f);
					if (this.random.nextFloat() < 0.35f) {
						sw.breakBlock(pos, true);
					}
					doorBreakCooldown = 60;
					break;
				}
			}
		}

		if (distSq < 4.5 && lifeTicks % 40 == 0) {
			ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.FAKE_CREEPER, 20, 2, ""));
			if (UnsavedConfig.INSTANCE.dreadDamage) {
				player.damage(sw.getDamageSources().magic(), 2.0f);
			}
			UnsavedWorldState.get(sw).addSanity(-4.5f);
			vanishSilently();
		}
	}

	@Override
	public boolean damage(DamageSource source, float amount) {
		if (!this.getWorld().isClient && this.getWorld() instanceof ServerWorld sw) {
			if (source.getAttacker() instanceof ServerPlayerEntity player) {
				float reflected = Math.max(2.0f, Math.min(8.0f, amount * 0.75f));
				player.damage(sw.getDamageSources().magic(), reflected);
				sw.playSound(null, player.getBlockPos(), SoundEvents.ENTITY_PLAYER_HURT, SoundCategory.PLAYERS, 0.9f, 0.65f);
				sw.playSound(null, this.getBlockPos(), SoundEvents.AMBIENT_CAVE.value(), SoundCategory.AMBIENT, 1.0f, 0.5f);
				ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.SCREEN_BLINK, 12, 3, ""));
				ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.MIRROR_SNAP, 22, 2, ""));
				UnsavedWorldState.get(sw).addSanity(-6.0f);
				UnsavedWorldState.get(sw).addMemory("TOOK_DAMAGE", player.getBlockPos(), sw.getTime());
				vanishSilently();
				return false;
			}
		}
		return super.damage(source, amount);
	}

	private void lookDirectlyAt(ServerPlayerEntity player) {
		double dx = player.getX() - this.getX();
		double dy = player.getEyeY() - this.getEyeY();
		double dz = player.getZ() - this.getZ();
		double horiz = Math.sqrt(dx * dx + dz * dz);
		float yaw = (float) (MathHelper.atan2(dz, dx) * 180.0 / Math.PI) - 90.0f;
		float pitch = (float) (-(MathHelper.atan2(dy, horiz) * 180.0 / Math.PI));
		this.setYaw(yaw);
		this.setHeadYaw(yaw);
		this.setBodyYaw(yaw);
		this.setPitch(pitch);
	}

	private boolean isPlayerLookingAtMe(ServerPlayerEntity player, double threshold) {
		Vec3d look = player.getRotationVec(1.0f).normalize();
		Vec3d toMe = this.getEyePos().subtract(player.getEyePos()).normalize();
		return look.dotProduct(toMe) >= threshold && player.canSee(this);
	}

	private ServerPlayerEntity resolveOwner(ServerWorld sw) {
		Optional<UUID> owner = getOwnerUuid();
		if (owner.isPresent()) {
			ServerPlayerEntity player = sw.getServer().getPlayerManager().getPlayer(owner.get());
			if (player != null) return player;
		}
		return sw.getPlayers().isEmpty() ? null : sw.getPlayers().get(0);
	}

	public void vanishSilently() {
		if (this.getWorld() instanceof ServerWorld sw) {
			sw.spawnParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 1.0, this.getZ(), 10, 0.25, 0.6, 0.25, 0.02);
		}
		this.discard();
	}

	@Override
	public boolean canBeLeashed() {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean cannotDespawn() {
		return true;
	}

	@Override
	public void writeCustomDataToNbt(NbtCompound nbt) {
		super.writeCustomDataToNbt(nbt);
		nbt.putInt("Mode", getMode());
		nbt.putInt("Life", lifeTicks);
		nbt.putInt("MaxLife", maxLifeTicks);
		nbt.putBoolean("LungeTurnSent", lungeTurnSent);
		nbt.putDouble("RunbyX", runbyTargetX);
		nbt.putDouble("RunbyZ", runbyTargetZ);
		getOwnerUuid().ifPresent(uuid -> nbt.putUuid("Owner", uuid));
	}

	@Override
	public void readCustomDataFromNbt(NbtCompound nbt) {
		super.readCustomDataFromNbt(nbt);
		setMode(nbt.getInt("Mode"));
		lifeTicks = nbt.getInt("Life");
		maxLifeTicks = nbt.contains("MaxLife") ? nbt.getInt("MaxLife") : 20 * 35;
		lungeTurnSent = nbt.getBoolean("LungeTurnSent");
		runbyTargetX = nbt.getDouble("RunbyX");
		runbyTargetZ = nbt.getDouble("RunbyZ");
		if (nbt.containsUuid("Owner")) {
			setOwnerUuid(nbt.getUuid("Owner"));
		}
	}
}
