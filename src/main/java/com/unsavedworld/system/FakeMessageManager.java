package com.unsavedworld.system;

import com.unsavedworld.config.UnsavedConfig;
import com.unsavedworld.state.UnsavedWorldState;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

public class FakeMessageManager {
	private static final String[] EERIE_NAMES = {
			"Null", "player_0", "Copy", "observer", "unnamed", "Herobrine", "backup_save"
	};

	public static void sendFakeJoin(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state) {
		if (!UnsavedConfig.INSTANCE.fakeMessages) return;
		String name;
		if (world.getRandom().nextFloat() < 0.35f) {
			name = player.getGameProfile().getName() + "_";
		} else {
			name = EERIE_NAMES[world.getRandom().nextInt(EERIE_NAMES.length)];
		}
		player.sendMessage(Text.translatable("unsaved_world.fake.joined", name).formatted(Formatting.YELLOW), false);
		state.activeFakeName = name;
		state.fakeLeaveTick = world.getTime() + 20L * world.getRandom().nextBetween(25, 90);
		state.addDread(3.5f);
		state.markDirty();
	}

	public static void tickFakeLeave(ServerWorld world, ServerPlayerEntity player, UnsavedWorldState state) {
		if (state.fakeLeaveTick > 0 && world.getTime() >= state.fakeLeaveTick) {
			if (!state.activeFakeName.isEmpty()) {
				player.sendMessage(Text.translatable("unsaved_world.fake.left", state.activeFakeName).formatted(Formatting.YELLOW), false);
			}
			state.activeFakeName = "";
			state.fakeLeaveTick = -1;
			state.markDirty();
		}
	}

	public static void sendFakeSaveNotice(ServerPlayerEntity player) {
		player.sendMessage(Text.translatable("unsaved_world.fake.saved").formatted(Formatting.GRAY, Formatting.ITALIC), false);
	}
}
