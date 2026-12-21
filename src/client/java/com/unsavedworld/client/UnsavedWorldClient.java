package com.unsavedworld.client;

import com.unsavedworld.client.render.DoppelgangerEntityRenderer;
import com.unsavedworld.client.sound.AnomalySoundInstance;
import com.unsavedworld.entity.ModEntities;
import com.unsavedworld.network.HorrorEffectPayload;
import com.unsavedworld.network.HorrorStatePayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

public class UnsavedWorldClient implements ClientModInitializer {

	@Override
	public void onInitializeClient() {
		EntityRendererRegistry.register(ModEntities.DOPPELGANGER, DoppelgangerEntityRenderer::new);

		ClientPlayNetworking.registerGlobalReceiver(HorrorStatePayload.ID, (payload, context) -> context.client().execute(() -> {
			ClientHorrorState.dread = payload.dread();
			ClientHorrorState.stage = payload.stage();
			ClientHorrorState.fogFactor = payload.fogFactor();
			ClientHorrorState.crimsonSky = payload.crimsonSky();
			ClientHorrorState.heartbeatAngle = payload.heartbeatAngle();
			ClientHorrorState.heartbeatActive = payload.heartbeatActive();
			if (payload.audioVacuumTicks() > 0 && ClientHorrorState.audioVacuumTicks == 0) {
				ClientHorrorState.audioVacuumTicks = payload.audioVacuumTicks();
			}
		}));

		ClientPlayNetworking.registerGlobalReceiver(HorrorEffectPayload.ID, (payload, context) ->
				context.client().execute(() -> handleEffect(context.client(), payload))
		);

		ClientTickEvents.END_CLIENT_TICK.register(this::tickClient);
		HudRenderCallback.EVENT.register(this::renderHudOverlay);
	}

	private void handleEffect(MinecraftClient client, HorrorEffectPayload payload) {
		if (client.player == null || client.world == null) return;
		switch (payload.type()) {
			case FAKE_CREEPER -> {
				playBehind(client, SoundEvents.ENTITY_CREEPER_PRIMED, 1.0f, 0.92f, 2.0);
				ClientHorrorState.fakeDamagePulseTicks = Math.max(18, payload.durationTicks());
				ClientHorrorState.mirrorSnapTicks = 12;
				ClientHorrorState.mirrorSnapMaxTicks = 12;
			}
			case AUDIO_VACUUM -> {
				ClientHorrorState.audioVacuumTicks = payload.durationTicks();
				client.getSoundManager().stopAll();
			}
			case BEHIND_FOOTSTEP -> {
				SoundEvent sound = payload.intensity() == 1
						? SoundEvents.BLOCK_WOODEN_DOOR_OPEN
						: SoundEvents.BLOCK_STONE_STEP;
				float pitch = payload.intensity() == 1 ? 0.58f : 0.72f;
				playBehind(client, sound, 0.95f, pitch, 1.8);
			}
			case CURSOR_JERK -> {
				ClientHorrorState.pendingCursorJerk = true;
				ClientHorrorState.cursorJerkTimer = 200;
			}
			case HOTBAR_FLICKER -> {
				ClientHorrorState.hotbarFlickerTicks = Math.max(18, payload.durationTicks());
				ClientHorrorState.hotbarFlickerSlot = client.world.random.nextInt(9);
			}
			case DOLL_GLITCH -> ClientHorrorState.dollGlitchTicks = Math.max(30, payload.durationTicks());
			case MIRROR_SNAP -> {
				ClientHorrorState.mirrorSnapTicks = Math.max(16, payload.durationTicks());
				ClientHorrorState.mirrorSnapMaxTicks = ClientHorrorState.mirrorSnapTicks;
			}
			case FAKE_DISCONNECT_FLASH -> ClientHorrorState.fakeDisconnectTicks = Math.max(10, payload.durationTicks());
			case PHANTOM_LAVA_FLASH -> {
				ClientHorrorState.fakeDamagePulseTicks = 14;
				playBehind(client, SoundEvents.BLOCK_LAVA_AMBIENT, 0.9f, 0.65f, 1.0);
			}
			case DREAD_WHISPER -> {
				ClientHorrorState.whisperTicks = Math.max(60, payload.durationTicks());
				ClientHorrorState.whisperText = Text.translatable(payload.text());
			}
			case SCREEN_BLINK -> {
				ClientHorrorState.blinkTicks = Math.max(8, payload.durationTicks());
				ClientHorrorState.blinkMaxTicks = ClientHorrorState.blinkTicks;
			}
			case HALLUCINATION_SHADOW -> spawnShadowHallucination(client);
			case HEARTBEAT_BURST -> {
				ClientHorrorState.heartbeatActive = true;
				ClientHorrorState.heartbeatBeatCooldown = 1;
			}
			case RESET_EFFECTS -> ClientHorrorState.reset();
		}
	}

	private void tickClient(MinecraftClient client) {
		if (client.player == null || client.world == null || client.isPaused()) return;

		if (ClientHorrorState.audioVacuumTicks > 0) ClientHorrorState.audioVacuumTicks--;
		if (ClientHorrorState.blinkTicks > 0) ClientHorrorState.blinkTicks--;
		if (ClientHorrorState.fakeDamagePulseTicks > 0) ClientHorrorState.fakeDamagePulseTicks--;
		if (ClientHorrorState.mirrorSnapTicks > 0) ClientHorrorState.mirrorSnapTicks--;
		if (ClientHorrorState.dollGlitchTicks > 0) ClientHorrorState.dollGlitchTicks--;
		if (ClientHorrorState.hotbarFlickerTicks > 0) ClientHorrorState.hotbarFlickerTicks--;
		if (ClientHorrorState.fakeDisconnectTicks > 0) ClientHorrorState.fakeDisconnectTicks--;
		if (ClientHorrorState.whisperTicks > 0) ClientHorrorState.whisperTicks--;
		if (ClientHorrorState.cursorJerkTimer > 0) {
			ClientHorrorState.cursorJerkTimer--;
			if (ClientHorrorState.cursorJerkTimer == 0) {
				ClientHorrorState.pendingCursorJerk = false;
			}
		}

		// Drifting F3 coordinate offset when dread is high (Stage 2+)
		if (ClientHorrorState.stage >= 2 && ClientHorrorState.dread >= 35f) {
			double t = client.world.getTime() * 0.02;
			double amp = (ClientHorrorState.dread - 30f) * 0.18;
			ClientHorrorState.f3OffsetX = Math.sin(t) * amp;
			ClientHorrorState.f3OffsetY = Math.cos(t * 0.7) * (amp * 0.25);
			ClientHorrorState.f3OffsetZ = Math.cos(t * 0.9) * amp;
			ClientHorrorState.compassDrift = (float) (Math.sin(t * 2.5) * (amp * 0.03));
		} else {
			ClientHorrorState.f3OffsetX = 0;
			ClientHorrorState.f3OffsetY = 0;
			ClientHorrorState.f3OffsetZ = 0;
			ClientHorrorState.compassDrift = 0f;
		}

		// Gaze-linked heartbeat: louder and faster the further you look away from the "watched angle"
		if (ClientHorrorState.heartbeatActive) {
			float diff = Math.abs(MathHelper.wrapDegrees(client.player.getYaw() - ClientHorrorState.heartbeatAngle));
			if (diff < 35f) {
				ClientHorrorState.heartbeatActive = false;
			} else {
				ClientHorrorState.heartbeatBeatCooldown--;
				if (ClientHorrorState.heartbeatBeatCooldown <= 0) {
					float intensity = MathHelper.clamp((diff - 35f) / 145f, 0.2f, 1.0f);
					client.getSoundManager().play(new AnomalySoundInstance(
							SoundEvents.ENTITY_WARDEN_HEARTBEAT,
							SoundCategory.AMBIENT,
							0.35f + intensity * 0.65f,
							0.7f + intensity * 0.3f,
							client.player.getX(),
							client.player.getEyeY(),
							client.player.getZ()
					));
					ClientHorrorState.heartbeatBeatCooldown = Math.max(8, (int) (26 - intensity * 16));
				}
			}
		}
	}

	private void renderHudOverlay(DrawContext context, RenderTickCounter tickCounter) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.options.hudHidden) return;
		int w = context.getScaledWindowWidth();
		int h = context.getScaledWindowHeight();

		// Subtle peripheral dread vignette
		if (ClientHorrorState.stage >= 1 && ClientHorrorState.dread > 15f) {
			float vig = MathHelper.clamp((ClientHorrorState.dread - 15f) / 140f, 0f, 0.45f);
			int alpha = (int) (vig * 255);
			int edge = (alpha << 24);
			context.fillGradient(0, 0, w, h / 5, edge, 0x00000000);
			context.fillGradient(0, h - h / 5, w, h, 0x00000000, edge);
		}

		// Fake damage / creeper pulse flash
		if (ClientHorrorState.fakeDamagePulseTicks > 0) {
			float p = Math.min(1f, ClientHorrorState.fakeDamagePulseTicks / 18f);
			int alpha = (int) (p * 110);
			context.fill(0, 0, w, h, (alpha << 24) | 0x8A0A0A);
		}

		// Hotbar slot flicker: briefly masks a single slot with black glitch bar
		if (ClientHorrorState.hotbarFlickerTicks > 0 && ClientHorrorState.hotbarFlickerSlot >= 0) {
			int slotX = w / 2 - 91 + ClientHorrorState.hotbarFlickerSlot * 20 + 2;
			int slotY = h - 20;
			int alpha = (ClientHorrorState.hotbarFlickerTicks % 4 < 2) ? 235 : 130;
			context.fill(slotX, slotY, slotX + 18, slotY + 18, (alpha << 24) | 0x050505);
		}

		// Subtle whisper text above hotbar
		if (ClientHorrorState.whisperTicks > 0 && ClientHorrorState.whisperText != null) {
			float fade = Math.min(1f, ClientHorrorState.whisperTicks / 25f);
			int alpha = (int) (fade * 220);
			int color = (alpha << 24) | 0xD8D0D0;
			int textW = client.textRenderer.getWidth(ClientHorrorState.whisperText);
			context.drawTextWithShadow(client.textRenderer, ClientHorrorState.whisperText, (w - textW) / 2, h - 62, color);
		}

		// Eyelid screen blink fade
		float blink = ClientHorrorState.getBlinkAlpha();
		if (blink > 0.01f) {
			int alpha = MathHelper.clamp((int) (blink * 255), 0, 255);
			context.fill(0, 0, w, h, alpha << 24);
		}

		// Split-second fake disconnect screen flicker
		if (ClientHorrorState.fakeDisconnectTicks > 0) {
			context.fill(0, 0, w, h, 0xD8120B0D);
			Text title = Text.translatable("unsaved_world.fake.disconnect_title");
			Text sub = Text.translatable("unsaved_world.fake.disconnect_sub");
			int tw = client.textRenderer.getWidth(title);
			int sw = client.textRenderer.getWidth(sub);
			context.drawTextWithShadow(client.textRenderer, title, (w - tw) / 2, h / 2 - 14, 0xFFE5E5E5);
			context.drawTextWithShadow(client.textRenderer, sub, (w - sw) / 2, h / 2 + 2, 0xFFB06060);
		}
	}

	private void playBehind(MinecraftClient client, SoundEvent sound, float volume, float pitch, double distance) {
		if (client.player == null) return;
		Vec3d look = client.player.getRotationVec(1.0f).multiply(-distance);
		double x = client.player.getX() + look.x;
		double y = client.player.getEyeY() + look.y * 0.2;
		double z = client.player.getZ() + look.z;
		client.getSoundManager().play(new AnomalySoundInstance(sound, SoundCategory.AMBIENT, volume, pitch, x, y, z));
	}

	private void spawnShadowHallucination(MinecraftClient client) {
		if (client.player == null || client.world == null) return;
		Vec3d look = client.player.getRotationVec(1.0f);
		double angle = (client.world.random.nextBoolean() ? 1.0 : -1.0) * (0.9 + client.world.random.nextDouble() * 0.6);
		double cos = Math.cos(angle);
		double sin = Math.sin(angle);
		double dx = (look.x * cos - look.z * sin) * 6.0;
		double dz = (look.x * sin + look.z * cos) * 6.0;
		double baseX = client.player.getX() + dx;
		double baseY = client.player.getY();
		double baseZ = client.player.getZ() + dz;
		for (int i = 0; i < 18; i++) {
			client.world.addParticle(
					ParticleTypes.LARGE_SMOKE,
					baseX + (client.world.random.nextDouble() - 0.5) * 0.6,
					baseY + client.world.random.nextDouble() * 2.0,
					baseZ + (client.world.random.nextDouble() - 0.5) * 0.6,
					0.0, 0.02, 0.0
			);
		}
	}
}
