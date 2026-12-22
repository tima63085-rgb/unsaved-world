package com.unsavedworld.network;

import com.unsavedworld.UnsavedWorldMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

public record DialogueChoicePayload(
		int entityId,
		int choiceIndex
) implements CustomPayload {
	public static final Id<DialogueChoicePayload> ID = new Id<>(UnsavedWorldMod.id("dialogue_choice"));

	public static final PacketCodec<RegistryByteBuf, DialogueChoicePayload> CODEC = PacketCodec.of(
			DialogueChoicePayload::write,
			DialogueChoicePayload::read
	);

	private void write(RegistryByteBuf buf) {
		buf.writeVarInt(entityId);
		buf.writeVarInt(choiceIndex);
	}

	private static DialogueChoicePayload read(RegistryByteBuf buf) {
		return new DialogueChoicePayload(buf.readVarInt(), buf.readVarInt());
	}

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
