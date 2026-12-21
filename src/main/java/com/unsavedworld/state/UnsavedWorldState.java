package com.unsavedworld.state;

import net.minecraft.datafixer.DataFixTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class UnsavedWorldState extends PersistentState {
	public static final String STATE_KEY = "unsaved_world_state";
	private static final int MAX_TRAIL = 240;
	private static final int MAX_MEMORIES = 24;

	public float dread = 0.0f;
	public BlockPos basePos = null;
	public boolean wasFarFromBase = false;
	public int nightmareCount = 0;
	public int liminalStructuresSpawned = 0;
	public int fakeJoinStage = 0;
	public String activeFakeName = "";
	public long fakeLeaveTick = -1;

	public final Deque<TrailSample> trail = new ArrayDeque<>();
	public final Deque<MemoryEvent> memories = new ArrayDeque<>();
	public final Set<UUID> impostorMobs = new HashSet<>();

	public record TrailSample(double x, double y, double z, float yaw, float pitch, boolean sneaking, boolean swinging, long time) {
		public NbtCompound toNbt() {
			NbtCompound tag = new NbtCompound();
			tag.putDouble("x", x);
			tag.putDouble("y", y);
			tag.putDouble("z", z);
			tag.putFloat("yaw", yaw);
			tag.putFloat("pitch", pitch);
			tag.putBoolean("sneak", sneaking);
			tag.putBoolean("swing", swinging);
			tag.putLong("t", time);
			return tag;
		}

		public static TrailSample fromNbt(NbtCompound tag) {
			return new TrailSample(
					tag.getDouble("x"),
					tag.getDouble("y"),
					tag.getDouble("z"),
					tag.getFloat("yaw"),
					tag.getFloat("pitch"),
					tag.getBoolean("sneak"),
					tag.getBoolean("swing"),
					tag.getLong("t")
			);
		}
	}

	public record MemoryEvent(String kind, BlockPos pos, long time) {
		public NbtCompound toNbt() {
			NbtCompound tag = new NbtCompound();
			tag.putString("k", kind);
			tag.putLong("p", pos.asLong());
			tag.putLong("t", time);
			return tag;
		}

		public static MemoryEvent fromNbt(NbtCompound tag) {
			return new MemoryEvent(
					tag.getString("k"),
					BlockPos.fromLong(tag.getLong("p")),
					tag.getLong("t")
			);
		}
	}

	public static final Type<UnsavedWorldState> TYPE = new Type<>(
			UnsavedWorldState::new,
			UnsavedWorldState::fromNbt,
			DataFixTypes.LEVEL
	);

	public static UnsavedWorldState get(ServerWorld world) {
		return world.getServer().getOverworld().getPersistentStateManager().getOrCreate(TYPE, STATE_KEY);
	}

	public void addTrailSample(TrailSample sample) {
		if (!trail.isEmpty()) {
			TrailSample last = trail.peekLast();
			double dx = sample.x() - last.x();
			double dy = sample.y() - last.y();
			double dz = sample.z() - last.z();
			if (dx * dx + dy * dy + dz * dz < 0.04 && !sample.swinging()) {
				return;
			}
		}
		trail.addLast(sample);
		while (trail.size() > MAX_TRAIL) {
			trail.removeFirst();
		}
		markDirty();
	}

	public List<TrailSample> snapshotTrail() {
		return new ArrayList<>(trail);
	}

	public void addMemory(String kind, BlockPos pos, long worldTime) {
		if (!memories.isEmpty()) {
			MemoryEvent last = memories.peekLast();
			if (last.kind().equals(kind) && Math.abs(worldTime - last.time()) < 200) {
				return;
			}
		}
		memories.addLast(new MemoryEvent(kind, pos.toImmutable(), worldTime));
		while (memories.size() > MAX_MEMORIES) {
			memories.removeFirst();
		}
		markDirty();
	}

	public MemoryEvent latestMemory() {
		return memories.peekLast();
	}

	public void setBasePos(BlockPos pos) {
		this.basePos = pos.toImmutable();
		markDirty();
	}

	public float getSanity() {
		return Math.max(0.0f, Math.min(100.0f, 100.0f - this.dread));
	}

	public void setSanity(float value) {
		float clamped = Math.max(0.0f, Math.min(100.0f, value));
		this.dread = 100.0f - clamped;
		markDirty();
	}

	public void addSanity(float delta) {
		setSanity(getSanity() + delta);
	}

	public void addDread(float delta) {
		this.dread = Math.max(0.0f, Math.min(100.0f, this.dread + delta));
		markDirty();
	}

	public void setDread(float value) {
		this.dread = Math.max(0.0f, Math.min(100.0f, value));
		markDirty();
	}

	public void reset() {
		this.dread = 0.0f;
		this.wasFarFromBase = false;
		this.impostorMobs.clear();
		this.memories.clear();
		this.fakeLeaveTick = -1;
		this.activeFakeName = "";
		markDirty();
	}

	public int computeStage(long worldDay, int calmDays, boolean calmOverride) {
		if (calmOverride) return 0;
		float sanity = getSanity();
		if (sanity < 20f) return 4;
		if (sanity < 40f) return 3;
		if (sanity < 65f) return 2;
		if (sanity < 85f) return 1;
		// Even after calmDays, keeping sanity high calms the world down!
		if (worldDay >= calmDays + 6 && sanity < 92f) return 1;
		return 0;
	}

	@Override
	public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
		nbt.putFloat("dread", dread);
		if (basePos != null) {
			nbt.putLong("basePos", basePos.asLong());
		}
		nbt.putBoolean("wasFarFromBase", wasFarFromBase);
		nbt.putInt("nightmareCount", nightmareCount);
		nbt.putInt("liminalCount", liminalStructuresSpawned);
		nbt.putString("activeFakeName", activeFakeName);
		nbt.putLong("fakeLeaveTick", fakeLeaveTick);

		NbtList trailList = new NbtList();
		for (TrailSample sample : trail) {
			trailList.add(sample.toNbt());
		}
		nbt.put("trail", trailList);

		NbtList memoryList = new NbtList();
		for (MemoryEvent event : memories) {
			memoryList.add(event.toNbt());
		}
		nbt.put("memories", memoryList);

		NbtList impList = new NbtList();
		for (UUID uuid : impostorMobs) {
			impList.add(NbtString.of(uuid.toString()));
		}
		nbt.put("impostors", impList);

		return nbt;
	}

	public static UnsavedWorldState fromNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registryLookup) {
		UnsavedWorldState state = new UnsavedWorldState();
		state.dread = nbt.getFloat("dread");
		if (nbt.contains("basePos")) {
			state.basePos = BlockPos.fromLong(nbt.getLong("basePos"));
		}
		state.wasFarFromBase = nbt.getBoolean("wasFarFromBase");
		state.nightmareCount = nbt.getInt("nightmareCount");
		state.liminalStructuresSpawned = nbt.getInt("liminalCount");
		state.activeFakeName = nbt.getString("activeFakeName");
		state.fakeLeaveTick = nbt.contains("fakeLeaveTick") ? nbt.getLong("fakeLeaveTick") : -1;

		NbtList trailList = nbt.getList("trail", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < trailList.size(); i++) {
			state.trail.addLast(TrailSample.fromNbt(trailList.getCompound(i)));
		}

		NbtList memoryList = nbt.getList("memories", NbtElement.COMPOUND_TYPE);
		for (int i = 0; i < memoryList.size(); i++) {
			state.memories.addLast(MemoryEvent.fromNbt(memoryList.getCompound(i)));
		}

		NbtList impList = nbt.getList("impostors", NbtElement.STRING_TYPE);
		for (int i = 0; i < impList.size(); i++) {
			try {
				state.impostorMobs.add(UUID.fromString(impList.getString(i)));
			} catch (IllegalArgumentException ignored) {
			}
		}

		return state;
	}
}
