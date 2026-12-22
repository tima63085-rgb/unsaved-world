package com.unsavedworld.client.render;

import com.unsavedworld.UnsavedWorldMod;
import com.unsavedworld.entity.DistortedMinerEntity;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.util.Identifier;

public class DistortedMinerRenderer extends BipedEntityRenderer<DistortedMinerEntity, PlayerEntityModel<DistortedMinerEntity>> {
	private static final Identifier MINER_TEXTURE = UnsavedWorldMod.id("textures/entity/distorted_miner.png");

	public DistortedMinerRenderer(EntityRendererFactory.Context ctx) {
		super(ctx, new PlayerEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER), false), 0.5f);
	}

	@Override
	public Identifier getTexture(DistortedMinerEntity entity) {
		return MINER_TEXTURE;
	}
}
