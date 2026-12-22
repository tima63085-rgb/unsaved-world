package com.unsavedworld.client;

import com.unsavedworld.client.gui.DialogueScreen;
import com.unsavedworld.client.render.DistortedMinerRenderer;
import com.unsavedworld.client.render.DoppelgangerEntityRenderer;
import com.unsavedworld.client.render.FormerOwnerRenderer;
import com.unsavedworld.client.sound.AnomalySoundInstance;
import com.unsavedworld.entity.ModEntities;
import com.unsavedworld.network.ClientLocalePayload;
import com.unsavedworld.network.DialogueOpenPayload;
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
	private String lastSentLocale = "";
	private int droneCooldown = 0;

	@Override
	public void onInitializeClient() {
		EntityRendererRegistry.register(ModEntities.DOPPELGANGER, DoppelgangerEntityRenderer::new);
		EntityRendererRegistry.register(ModEntities.FORMER_OWNER, FormerOwnerRenderer::new);
		EntityRendererRegistry.register(ModEntities.DISTORTED_MINER, DistortedMinerRenderer::new);

		ClientPlayNetworking.registerGlobalReceiver(HorrorStatePayload.ID, (payload, context) -> context.client().execute(() -> {
			ClientHorrorState.dread = payload.dread();
			ClientHorrorState.sanity = payload.sanity();
			ClientHorrorState.sanityDelta = payload.sanityDelta();
			ClientHorrorState.showSanityBar = payload.showSanityBar();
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

		ClientPlayNetworking.registerGlobalReceiver(DialogueOpenPayload.ID, (payload, context) ->
				context.client().execute(() -> context.client().setScreen(new DialogueScreen(payload)))
		);

		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			lastSentLocale = "";
			ClientHorrorState.reset();
			String lang = client.getLanguageManager().getLanguage();
			if (lang != null) {
				lastSentLocale = lang;
				ClientPlayNetworking.send(new ClientLocalePayload(lang));
			}
		});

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
				playSelf(client, com.unsavedworld.sound.ModSounds.TAPE_CUT, 0.85f, 0.95f);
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
				playSelf(client, com.unsavedworld.sound.ModSounds.STATIC_GLITCH, 0.35f, 0.9f);
			}
			case FAKE_DISCONNECT_FLASH -> {
				ClientHorrorState.fakeDisconnectTicks = Math.max(10, payload.durationTicks());
				playSelf(client, com.unsavedworld.sound.ModSounds.STATIC_GLITCH, 0.7f, 0.75f);
			}
			case PHANTOM_LAVA_FLASH -> {
				ClientHorrorState.fakeDamagePulseTicks = 14;
				playBehind(client, SoundEvents.BLOCK_LAVA_AMBIENT, 0.9f, 0.65f, 1.0);
			}
			case DREAD_WHISPER -> {
				ClientHorrorState.whisperTicks = Math.max(60, payload.durationTicks());
				ClientHorrorState.whisperText = payload.text().startsWith("unsaved_world.")
						? Text.translatable(payload.text())
						: Text.literal(payload.text());
			}
			case BLOCK_ECHO -> playBehind(client, SoundEvents.BLOCK_STONE_BREAK, 0.75f, 0.7f, 2.2);
			case DOUBLE_STEP -> playBehind(client, SoundEvents.BLOCK_STONE_STEP, 0.85f, 0.65f, 1.5);
			case GHOST_HELD_ITEM -> ClientHorrorState.ghostItemTicks = Math.max(8, payload.durationTicks());
			case BLACK_SUN_FREEZE -> {
				ClientHorrorState.blackSunTicks = Math.max(40, payload.durationTicks());
				playSelf(client, com.unsavedworld.sound.ModSounds.DISTANT_THUMP, 0.85f, 0.65f);
			}
			case SCREEN_BLINK -> {
				ClientHorrorState.blinkTicks = Math.max(8, payload.durationTicks());
				ClientHorrorState.blinkMaxTicks = ClientHorrorState.blinkTicks;
			}
			case HALLUCINATION_SHADOW -> {
				spawnShadowHallucination(client);
				playBehind(client, com.unsavedworld.sound.ModSounds.DISTANT_THUMP, 0.55f, 0.75f, 5.0);
			}
			case HEARTBEAT_BURST -> {
				ClientHorrorState.heartbeatActive = true;
				ClientHorrorState.heartbeatBeatCooldown = 1;
			}
			case CAMERA_LOCK_LOOK -> {
				ClientHorrorState.cameraLockTicks = Math.max(10, payload.durationTicks());
				ClientHorrorState.lockYaw = payload.intensity() / 100.0f;
				try {
					ClientHorrorState.lockPitch = Float.parseFloat(payload.text());
				} catch (NumberFormatException ignored) {
					ClientHorrorState.lockPitch = 0f;
				}
			}
			case CAMERA_UNLOCK -> ClientHorrorState.cameraLockTicks = 0;
			case FINALE_SAVING_99 -> {
				ClientHorrorState.finaleSavingTicks = Math.max(40, payload.durationTicks());
				ClientHorrorState.finaleSavingText = payload.text();
			}
			case FINALE_KILL_CLIENT -> System.exit(1);
			case RESET_EFFECTS -> ClientHorrorState.reset();
		}
	}

	private void tickClient(MinecraftClient client) {
		if (client.player == null || client.world == null || client.isPaused()) return;

		String currentLang = client.getLanguageManager().getLanguage();
		if (currentLang != null && !currentLang.equals(lastSentLocale) && client.getNetworkHandler() != null) {
			lastSentLocale = currentLang;
			ClientPlayNetworking.send(new ClientLocalePayload(currentLang));
		}

		if (ClientHorrorState.audioVacuumTicks > 0) ClientHorrorState.audioVacuumTicks--;
		if (ClientHorrorState.blinkTicks > 0) ClientHorrorState.blinkTicks--;
		if (ClientHorrorState.fakeDamagePulseTicks > 0) ClientHorrorState.fakeDamagePulseTicks--;
		if (ClientHorrorState.mirrorSnapTicks > 0) ClientHorrorState.mirrorSnapTicks--;
		if (ClientHorrorState.dollGlitchTicks > 0) ClientHorrorState.dollGlitchTicks--;
		if (ClientHorrorState.hotbarFlickerTicks > 0) ClientHorrorState.hotbarFlickerTicks--;
		if (ClientHorrorState.fakeDisconnectTicks > 0) ClientHorrorState.fakeDisconnectTicks--;
		if (ClientHorrorState.whisperTicks > 0) ClientHorrorState.whisperTicks--;
		if (ClientHorrorState.finaleSavingTicks > 0) ClientHorrorState.finaleSavingTicks--;
		if (ClientHorrorState.ghostItemTicks > 0) ClientHorrorState.ghostItemTicks--;
		if (ClientHorrorState.blackSunTicks > 0) ClientHorrorState.blackSunTicks--;
		if (ClientHorrorState.cursorJerkTimer > 0) {
			ClientHorrorState.cursorJerkTimer--;
			if (ClientHorrorState.cursorJerkTimer == 0) {
				ClientHorrorState.pendingCursorJerk = false;
			}
		}

		// Camera & movement lock during Former Owner / Distorted Miner encounters
		if (ClientHorrorState.cameraLockTicks > 0) {
			ClientHorrorState.cameraLockTicks--;
			client.player.setYaw(ClientHorrorState.lockYaw);
			client.player.setPitch(ClientHorrorState.lockPitch);
			client.player.setVelocity(0, Math.min(0, client.player.getVelocity().y), 0);
			client.options.forwardKey.setPressed(false);
			client.options.backKey.setPressed(false);
			client.options.leftKey.setPressed(false);
			client.options.rightKey.setPressed(false);
			client.options.jumpKey.setPressed(false);
		}

		// Smoothly interpolate displayed sanity bar value
		ClientHorrorState.displaySanity += (ClientHorrorState.sanity - ClientHorrorState.displaySanity) * 0.14f;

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

		// Low-sanity ambient drone (loops softly below 40% sanity when not in audio vacuum)
		if (droneCooldown > 0) droneCooldown--;
		if (ClientHorrorState.sanity < 40f && ClientHorrorState.audioVacuumTicks == 0 && droneCooldown <= 0) {
			float vol = MathHelper.clamp((40f - ClientHorrorState.sanity) / 40f, 0.12f, 0.48f);
			playSelf(client, com.unsavedworld.sound.ModSounds.LOW_SANITY_DRONE, vol, 1.0f);
			droneCooldown = 152; // ~7.6s overlap with 8.0s loopable file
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
							com.unsavedworld.sound.ModSounds.HEART_THUD,
							SoundCategory.AMBIENT,
							0.35f + intensity * 0.65f,
							0.85f + intensity * 0.25f,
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

		// Ghost held item flicker (briefly flashes compass / sign / flint in selected slot)
		if (ClientHorrorState.ghostItemTicks > 0 && client.player != null) {
			int sel = client.player.getInventory().selectedSlot;
			int slotX = w / 2 - 90 + sel * 20 + 3;
			int slotY = h - 19;
			context.fill(slotX, slotY, slotX + 16, slotY + 16, 0xCC0A080C);
			net.minecraft.item.Item fakeItem = switch ((ClientHorrorState.ghostItemTicks / 4) % 3) {
				case 0 -> net.minecraft.item.Items.COMPASS;
				case 1 -> net.minecraft.item.Items.OAK_SIGN;
				default -> net.minecraft.item.Items.FLINT;
			};
			context.drawItem(new net.minecraft.item.ItemStack(fakeItem), slotX, slotY);
		}

		// Black sun / time freeze darkening pulse at Stage 4
		if (ClientHorrorState.blackSunTicks > 0) {
			float f = Math.min(1f, ClientHorrorState.blackSunTicks / 30f);
			int a = (int) (f * 95);
			context.fill(0, 0, w, h, (a << 24) | 0x050308);
		}

		// Sanity bar cleanly positioned above hotbar / survival bars
		if (ClientHorrorState.showSanityBar && !client.player.isSpectator()) {
			renderSanityBar(context, client, w, h);
		}

		// Subtle whisper text above sanity bar
		if (ClientHorrorState.whisperTicks > 0 && ClientHorrorState.whisperText != null) {
			float fade = Math.min(1f, ClientHorrorState.whisperTicks / 25f);
			int alpha = (int) (fade * 220);
			int color = (alpha << 24) | 0xD8D0D0;
			int textW = client.textRenderer.getWidth(ClientHorrorState.whisperText);
			context.drawTextWithShadow(client.textRenderer, ClientHorrorState.whisperText, (w - textW) / 2, h - 78, color);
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

		// Finale fake "Saving world... 99%" screen
		if (ClientHorrorState.finaleSavingTicks > 0) {
			context.fill(0, 0, w, h, 0xFF0E0B0D);
			String saving = "Saving world... 99%";
			int sw = client.textRenderer.getWidth(saving);
			context.drawTextWithShadow(client.textRenderer, saving, (w - sw) / 2, h / 2 - 12, 0xFFFFFFFF);
			if (!ClientHorrorState.finaleSavingText.isEmpty()) {
				int mw = client.textRenderer.getWidth(ClientHorrorState.finaleSavingText);
				context.drawTextWithShadow(client.textRenderer, ClientHorrorState.finaleSavingText, (w - mw) / 2, h / 2 + 8, 0xFFCC5555);
			}
		}
	}

	private void renderSanityBar(DrawContext context, MinecraftClient client, int w, int h) {
		float sanity = MathHelper.clamp(ClientHorrorState.displaySanity, 0f, 100f);
		boolean survival = client.interactionManager != null && client.interactionManager.hasStatusBars();
		boolean hasTopRow = survival && (client.player.getArmor() > 0 || client.player.getAir() < client.player.getMaxAir());

		int barWidth = 92;
		int barHeight = 5;
		int baseY = survival ? (hasTopRow ? h - 58 : h - 49) : h - 33;
		int baseX = w / 2 - barWidth / 2;

		// Low-sanity shake & glitch jitter
		int shakeX = 0;
		int shakeY = 0;
		long time = client.world != null ? client.world.getTime() : 0L;
		if (sanity < 20f) {
			shakeX = (int) Math.round(Math.sin(time * 2.1) * 2.0);
			shakeY = (time % 5 == 0) ? (time % 2 == 0 ? 1 : -1) : 0;
		} else if (sanity < 38f && time % 3 == 0) {
			shakeX = (time % 6 == 0) ? 1 : -1;
		}
		int x = baseX + shakeX;
		int y = baseY + shakeY;

		// Color shifts cleanly from calm teal -> amber -> orange -> crimson
		int fillColor;
		int fillColorDark;
		int eyeAccent;
		if (sanity >= 65f) {
			fillColor = 0xFF4FD1C5;
			fillColorDark = 0xFF2B8A82;
			eyeAccent = 0xFF81E6D9;
		} else if (sanity >= 40f) {
			fillColor = 0xFFE6B84D;
			fillColorDark = 0xFF9E7420;
			eyeAccent = 0xFFFBD38D;
		} else if (sanity >= 20f) {
			fillColor = 0xFFDD6B20;
			fillColorDark = 0xFF8C3B0C;
			eyeAccent = 0xFFF6AD55;
		} else {
			boolean pulse = (time / 4) % 2 == 0;
			fillColor = pulse ? 0xFFC52222 : 0xFF8B1414;
			fillColorDark = 0xFF4A0A0A;
			eyeAccent = pulse ? 0xFFFF7A7A : 0xFFDD4444;
		}

		// Pixel eye icon to the left of the bar (9x7)
		int ex = x - 13;
		int ey = y - 1;
		context.fill(ex + 1, ey, ex + 8, ey + 7, 0xCC0D0B0E);
		context.fill(ex, ey + 1, ex + 9, ey + 6, 0xCC0D0B0E);
		if (sanity >= 65f) {
			// Calm open eye
			context.fill(ex + 1, ey + 2, ex + 8, ey + 5, 0xFF1F2428);
			context.fill(ex + 2, ey + 2, ex + 7, ey + 5, eyeAccent);
			context.fill(ex + 4, ey + 3, ex + 5, ey + 4, 0xFF0A0D10);
		} else if (sanity >= 40f) {
			// Narrowed anxious eye
			context.fill(ex + 1, ey + 3, ex + 8, ey + 4, eyeAccent);
			context.fill(ex + 4, ey + 3, ex + 5, ey + 4, 0xFF0A0D10);
		} else {
			// Wide bloodshot / glitched eye
			context.fill(ex + 1, ey + 1, ex + 8, ey + 6, 0xFF190709);
			int pupilShift = sanity < 20f ? ((time % 7 == 0) ? 1 : (time % 11 == 0 ? -1 : 0)) : 0;
			context.fill(ex + 2, ey + 2, ex + 7, ey + 5, eyeAccent);
			context.fill(ex + 4 + pupilShift, ey + 3, ex + 5 + pupilShift, ey + 4, 0xFF050203);
		}

		// Bar frame & translucent background
		context.fill(x - 1, y - 1, x + barWidth + 1, y + barHeight + 1, 0xCC0A080C);
		context.fill(x, y, x + barWidth, y + barHeight, 0xB319151C);

		// Segmented fill (classic crisp Minecraft bar look)
		int fillW = Math.round((sanity / 100f) * barWidth);
		if (fillW > 0) {
			context.fill(x, y, x + fillW, y + 3, fillColor);
			context.fill(x, y + 3, x + fillW, y + barHeight, fillColorDark);
		}
		for (int sx = 10; sx < barWidth; sx += 10) {
			context.fill(x + sx, y, x + sx + 1, y + barHeight, 0x55000000);
		}

		// Occasional blackout glitch slice at critical sanity
		if (sanity < 20f && (time % 9 == 0)) {
			int gx = x + (int) ((time * 13) % Math.max(1, barWidth - 14));
			context.fill(gx, y, gx + 12, y + barHeight, 0xE6050304);
		}

		// Compact percentage + trend arrow to the right of the bar
		String pct;
		if (sanity < 12f && time % 12 < 3) {
			pct = "??%";
		} else {
			pct = Math.round(sanity) + "%";
		}
		String trend = "";
		int trendColor = 0xFFFFFFFF;
		if (ClientHorrorState.sanityDelta > 0.08f) {
			trend = " ▲";
			trendColor = 0xFF68D391;
		} else if (ClientHorrorState.sanityDelta < -0.10f) {
			trend = " ▼";
			trendColor = 0xFFFC8181;
		}

		int tx = x + barWidth + 4;
		int ty = y - 1;
		context.drawTextWithShadow(client.textRenderer, pct, tx, ty, sanity < 20f ? 0xFFFF8888 : 0xFFE2E8F0);
		if (!trend.isEmpty()) {
			context.drawTextWithShadow(client.textRenderer, trend, tx + client.textRenderer.getWidth(pct), ty, trendColor);
		}
	}

	private void playSelf(MinecraftClient client, SoundEvent sound, float volume, float pitch) {
		if (client.player == null) return;
		client.getSoundManager().play(new AnomalySoundInstance(
				sound, SoundCategory.AMBIENT, volume, pitch,
				client.player.getX(), client.player.getEyeY(), client.player.getZ()
		));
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
