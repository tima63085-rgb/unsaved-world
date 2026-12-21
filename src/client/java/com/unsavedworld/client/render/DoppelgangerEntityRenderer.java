package com.unsavedworld.client.render;

import com.unsavedworld.entity.DoppelgangerEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.model.ArmorEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.util.Identifier;

import java.util.Optional;
import java.util.UUID;

public class DoppelgangerEntityRenderer extends BipedEntityRenderer<DoppelgangerEntity, PlayerEntityModel<DoppelgangerEntity>> {
	private static final Identifier FALLBACK_TEXTURE = DefaultSkinHelper.getTexture();

	public DoppelgangerEntityRenderer(EntityRendererFactory.Context ctx) {
		super(ctx, new PlayerEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER), false), 0.5f);
		this.addFeature(new ArmorFeatureRenderer<>(
				this,
				new ArmorEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER_INNER_ARMOR)),
				new ArmorEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER_OUTER_ARMOR)),
				ctx.getModelManager()
		));
	}

	@Override
	public Identifier getTexture(DoppelgangerEntity entity) {
		MinecraftClient client = MinecraftClient.getInstance();
		Optional<UUID> ownerOpt = entity.getOwnerUuid();
		if (client.world != null && ownerOpt.isPresent()) {
			UUID ownerId = ownerOpt.get();
			if (client.player != null && client.player.getUuid().equals(ownerId)) {
				return client.player.getSkinTextures().texture();
			}
			for (AbstractClientPlayerEntity p : client.world.getPlayers()) {
				if (p.getUuid().equals(ownerId)) {
					return p.getSkinTextures().texture();
				}
			}
		}
		if (client.player != null) {
			return client.player.getSkinTextures().texture();
		}
		return FALLBACK_TEXTURE;
	}
}
