package com.unsavedworld.network;

import com.unsavedworld.UnsavedWorldMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

public record DialogueOpenPayload(
		int entityId,
		String speakerName,
		String promptText,
		String option1,
		String option2,
		String option3,
		boolean lockCamera
) implements CustomPayload {
	public static final Id<DialogueOpenPayload> ID = new Id<>(UnsavedWorldMod.id("dialogue_open"));

	public static final PacketCodec<RegistryByteBuf, DialogueOpenPayload> CODEC = PacketCodec.of(
			DialogueOpenPayload::write,
			DialogueOpenPayload::read
	);

	private void write(RegistryByteBuf buf) {
		buf.writeVarInt(entityId);
		buf.writeString(speakerName);
		buf.writeString(promptText);
		buf.writeString(option1);
		buf.writeString(option2);
		buf.writeString(option3);
		buf.writeBoolean(lockCamera);
	}

	private static DialogueOpenPayload read(RegistryByteBuf buf) {
		return new DialogueOpenPayload(
				buf.readVarInt(),
				buf.readString(),
				buf.readString(),
				buf.readString(),
				buf.readString(),
				buf.readString(),
				buf.readBoolean()
		);
	}

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
