package com.unsavedworld.entity;

import com.unsavedworld.UnsavedWorldMod;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;

public class ModEntities {
	public static final EntityType<DoppelgangerEntity> DOPPELGANGER = Registry.register(
			Registries.ENTITY_TYPE,
			UnsavedWorldMod.id("doppelganger"),
			EntityType.Builder.create(DoppelgangerEntity::new, SpawnGroup.MISC)
					.dimensions(0.6f, 1.8f)
					.maxTrackingRange(96)
					.trackingTickInterval(1)
					.build()
	);

	public static final EntityType<FormerOwnerEntity> FORMER_OWNER = Registry.register(
			Registries.ENTITY_TYPE,
			UnsavedWorldMod.id("former_owner"),
			EntityType.Builder.create(FormerOwnerEntity::new, SpawnGroup.MISC)
					.dimensions(0.6f, 1.8f)
					.maxTrackingRange(64)
					.trackingTickInterval(1)
					.build()
	);

	public static final EntityType<DistortedMinerEntity> DISTORTED_MINER = Registry.register(
			Registries.ENTITY_TYPE,
			UnsavedWorldMod.id("distorted_miner"),
			EntityType.Builder.create(DistortedMinerEntity::new, SpawnGroup.MISC)
					.dimensions(0.6f, 1.8f)
					.maxTrackingRange(64)
					.trackingTickInterval(1)
					.build()
	);

	public static void register() {
		FabricDefaultAttributeRegistry.register(DOPPELGANGER, DoppelgangerEntity.createDoppelgangerAttributes());
		FabricDefaultAttributeRegistry.register(FORMER_OWNER, FormerOwnerEntity.createOwnerAttributes());
		FabricDefaultAttributeRegistry.register(DISTORTED_MINER, DistortedMinerEntity.createMinerAttributes());
	}
}
