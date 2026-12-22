package com.unsavedworld.client.render;

import com.unsavedworld.entity.FormerOwnerEntity;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.util.Identifier;

public class FormerOwnerRenderer extends BipedEntityRenderer<FormerOwnerEntity, PlayerEntityModel<FormerOwnerEntity>> {
	private static final Identifier STEVE_TEXTURE = DefaultSkinHelper.getTexture();

	public FormerOwnerRenderer(EntityRendererFactory.Context ctx) {
		super(ctx, new PlayerEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER), false), 0.5f);
	}

	@Override
	public Identifier getTexture(FormerOwnerEntity entity) {
		return STEVE_TEXTURE;
	}
}
