package com.unsavedworld.entity;

import com.unsavedworld.network.HorrorEffectPayload;
import com.unsavedworld.network.HorrorEffectType;
import com.unsavedworld.state.UnsavedWorldState;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.UUID;

public class DistortedMinerEntity extends PathAwareEntity {
	private static final int MAX_MINE_TICKS = 300; // 15 seconds exact

	private UUID targetPlayerId;
	private Direction mineDir = Direction.NORTH;
	private int ticksAlive = 0;
	private int blocksMined = 0;
	private boolean caught = false;
	private int caughtFreezeTicks = 0;

	public DistortedMinerEntity(EntityType<? extends PathAwareEntity> entityType, World world) {
		super(entityType, world);
		this.setPersistent();
		this.setSilent(true);
		this.equipStack(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
	}

	public static DefaultAttributeContainer.Builder createMinerAttributes() {
		return createMobAttributes()
				.add(EntityAttributes.GENERIC_MAX_HEALTH, 40.0)
				.add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.22)
				.add(EntityAttributes.GENERIC_FOLLOW_RANGE, 48.0);
	}

	public void configure(ServerPlayerEntity player, Direction direction) {
		this.targetPlayerId = player.getUuid();
		this.mineDir = direction.getAxis().isHorizontal() ? direction : Direction.NORTH;
		this.setYaw(this.mineDir.asRotation());
		this.setHeadYaw(this.mineDir.asRotation());
		this.setBodyYaw(this.mineDir.asRotation());
		this.setCustomNameVisible(false);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.getWorld().isClient) return;
		ServerWorld sw = (ServerWorld) this.getWorld();
		ServerPlayerEntity player = resolvePlayer(sw);
		if (player == null || !player.isAlive()) {
			this.discard();
			return;
		}

		// Caught freeze beat before vanishing with sharp sound
		if (caught) {
			lookAtPlayer(player);
			caughtFreezeTicks++;
			if (caughtFreezeTicks >= 10) {
				sw.spawnParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 1.0, this.getZ(), 18, 0.3, 0.6, 0.3, 0.03);
				sw.playSound(null, this.getBlockPos(), SoundEvents.AMBIENT_CAVE.value(), SoundCategory.AMBIENT, 1.0f, 0.42f);
				sw.playSound(null, this.getBlockPos(), SoundEvents.ENTITY_ENDERMAN_STARE, SoundCategory.HOSTILE, 0.55f, 0.45f);
				ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.CAMERA_UNLOCK, 0, 0, ""));
				ServerPlayNetworking.send(player, HorrorEffectPayload.of(HorrorEffectType.SCREEN_BLINK, 8, 2, ""));
				UnsavedWorldState.get(sw).addSanity(-6.0f);
				this.discard();
			}
			return;
		}

		ticksAlive++;

		// If player looks straight at the miner while visible -> instant snap & vanish
		if (ticksAlive > 10 && playerHasLineOfSight(player) && isPlayerLookingAtMe(player, 0.91)) {
			triggerCaught(player);
			return;
		}

		// Mining behavior every ~22 ticks: break stone/cobble ahead & step forward, place redstone torch
		if (ticksAlive % 22 == 0) {
			mineForwardAndPlaceTorch(sw);
		} else if (ticksAlive % 11 == 0) {
			this.swingHand(Hand.MAIN_HAND);
			sw.playSound(null, this.getBlockPos(), SoundEvents.BLOCK_STONE_HIT, SoundCategory.BLOCKS, 0.85f, 0.7f);
		}

		// After 15 seconds: if NOT hidden behind blocks, force player to turn to him and vanish with sound
		if (ticksAlive >= MAX_MINE_TICKS) {
			if (playerHasLineOfSight(player)) {
				triggerCaught(player);
			} else {
				// Quiet vanish behind wall with distant pickaxe hit
				sw.playSound(null, this.getBlockPos(), SoundEvents.BLOCK_STONE_BREAK, SoundCategory.BLOCKS, 0.65f, 0.55f);
				this.discard();
			}
		}
	}

	private void triggerCaught(ServerPlayerEntity player) {
		this.caught = true;
		this.caughtFreezeTicks = 0;
		lookAtPlayer(player);

		double dx = this.getX() - player.getX();
		double dy = this.getEyeY() - player.getEyeY();
		double dz = this.getZ() - player.getZ();
		double h = Math.sqrt(dx * dx + dz * dz);
		float yaw = (float) (MathHelper.atan2(dz, dx) * 180.0 / Math.PI) - 90.0f;
		float pitch = (float) (-(MathHelper.atan2(dy, h) * 180.0 / Math.PI));

		ServerPlayNetworking.send(player, HorrorEffectPayload.of(
				HorrorEffectType.CAMERA_LOCK_LOOK,
				12,
				Math.round(yaw * 100f),
				String.valueOf(pitch)
		));
	}

	private void mineForwardAndPlaceTorch(ServerWorld sw) {
		this.swingHand(Hand.MAIN_HAND);
		BlockPos ahead = this.getBlockPos().offset(mineDir);
		BlockPos aheadUp = ahead.up();

		for (BlockPos target : new BlockPos[]{aheadUp, ahead}) {
			BlockState bs = sw.getBlockState(target);
			if (!bs.isAir() && bs.getHardness(sw, target) >= 0) {
				sw.breakBlock(target, false);
			}
		}
		sw.playSound(null, ahead, SoundEvents.BLOCK_STONE_BREAK, SoundCategory.BLOCKS, 0.9f, 0.75f);

		// Place redstone torch behind every 3 steps
		if (blocksMined % 3 == 0) {
			BlockPos torchPos = this.getBlockPos();
			if (sw.getBlockState(torchPos).isAir() && sw.getBlockState(torchPos.down()).isSolidBlock(sw, torchPos.down())) {
				sw.setBlockState(torchPos, Blocks.REDSTONE_TORCH.getDefaultState(), Block.NOTIFY_ALL);
			}
		}

		// Step forward along the tunnel if floor is solid
		if (sw.getBlockState(ahead.down()).isAir()) {
			sw.setBlockState(ahead.down(), Blocks.COBBLESTONE.getDefaultState(), Block.NOTIFY_ALL);
		}
		this.setPosition(ahead.getX() + 0.5, ahead.getY(), ahead.getZ() + 0.5);
		this.setYaw(mineDir.asRotation());
		this.setHeadYaw(mineDir.asRotation());
		this.setBodyYaw(mineDir.asRotation());
		blocksMined++;
	}

	private boolean playerHasLineOfSight(ServerPlayerEntity player) {
		return player.canSee(this);
	}

	private boolean isPlayerLookingAtMe(ServerPlayerEntity player, double threshold) {
		Vec3d look = player.getRotationVec(1.0f).normalize();
		Vec3d toMe = this.getEyePos().subtract(player.getEyePos()).normalize();
		return look.dotProduct(toMe) >= threshold;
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

	private ServerPlayerEntity resolvePlayer(ServerWorld sw) {
		if (targetPlayerId == null) return null;
		return sw.getServer().getPlayerManager().getPlayer(targetPlayerId);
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
		nbt.putInt("Alive", ticksAlive);
		nbt.putInt("Dir", mineDir.getHorizontal());
		nbt.putInt("Mined", blocksMined);
		nbt.putBoolean("Caught", caught);
		nbt.putInt("FreezeTicks", caughtFreezeTicks);
		if (targetPlayerId != null) {
			nbt.putUuid("Target", targetPlayerId);
		}
	}

	@Override
	public void readCustomDataFromNbt(NbtCompound nbt) {
		super.readCustomDataFromNbt(nbt);
		ticksAlive = nbt.getInt("Alive");
		mineDir = Direction.fromHorizontal(nbt.getInt("Dir"));
		blocksMined = nbt.getInt("Mined");
		caught = nbt.getBoolean("Caught");
		caughtFreezeTicks = nbt.getInt("FreezeTicks");
		if (nbt.containsUuid("Target")) {
			targetPlayerId = nbt.getUuid("Target");
		}
	}
}
