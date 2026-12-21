package com.unsavedworld.network;

import com.unsavedworld.UnsavedWorldMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;

public record HorrorEffectPayload(
		int effectOrdinal,
		int durationTicks,
		int intensity,
		String text
) implements CustomPayload {
	public static final Id<HorrorEffectPayload> ID = new Id<>(UnsavedWorldMod.id("horror_effect"));

	public static final PacketCodec<RegistryByteBuf, HorrorEffectPayload> CODEC = PacketCodec.tuple(
			PacketCodecs.VAR_INT, HorrorEffectPayload::effectOrdinal,
			PacketCodecs.VAR_INT, HorrorEffectPayload::durationTicks,
			PacketCodecs.VAR_INT, HorrorEffectPayload::intensity,
			PacketCodecs.STRING, HorrorEffectPayload::text,
			HorrorEffectPayload::new
	);

	public static HorrorEffectPayload of(HorrorEffectType type, int durationTicks, int intensity, String text) {
		return new HorrorEffectPayload(type.ordinal(), durationTicks, intensity, text == null ? "" : text);
	}

	public HorrorEffectType type() {
		return HorrorEffectType.byOrdinal(effectOrdinal);
	}

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
