package com.unsavedworld.network;

import com.unsavedworld.UnsavedWorldMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

public record HorrorStatePayload(
		float dread,
		int stage,
		float fogFactor,
		float crimsonSky,
		float heartbeatAngle,
		boolean heartbeatActive,
		int audioVacuumTicks
) implements CustomPayload {
	public static final Id<HorrorStatePayload> ID = new Id<>(UnsavedWorldMod.id("horror_state"));

	public static final PacketCodec<RegistryByteBuf, HorrorStatePayload> CODEC = PacketCodec.of(
			HorrorStatePayload::write,
			HorrorStatePayload::read
	);

	private void write(RegistryByteBuf buf) {
		buf.writeFloat(dread);
		buf.writeVarInt(stage);
		buf.writeFloat(fogFactor);
		buf.writeFloat(crimsonSky);
		buf.writeFloat(heartbeatAngle);
		buf.writeBoolean(heartbeatActive);
		buf.writeVarInt(audioVacuumTicks);
	}

	private static HorrorStatePayload read(RegistryByteBuf buf) {
		return new HorrorStatePayload(
				buf.readFloat(),
				buf.readVarInt(),
				buf.readFloat(),
				buf.readFloat(),
				buf.readFloat(),
				buf.readBoolean(),
				buf.readVarInt()
		);
	}

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
