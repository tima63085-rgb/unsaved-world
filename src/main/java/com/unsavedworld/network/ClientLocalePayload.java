package com.unsavedworld.network;

import com.unsavedworld.UnsavedWorldMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

public record ClientLocalePayload(String languageCode) implements CustomPayload {
	public static final Id<ClientLocalePayload> ID = new Id<>(UnsavedWorldMod.id("client_locale"));

	public static final PacketCodec<RegistryByteBuf, ClientLocalePayload> CODEC = PacketCodec.of(
			ClientLocalePayload::write,
			ClientLocalePayload::read
	);

	private void write(RegistryByteBuf buf) {
		buf.writeString(languageCode == null ? "en_us" : languageCode);
	}

	private static ClientLocalePayload read(RegistryByteBuf buf) {
		return new ClientLocalePayload(buf.readString());
	}

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
