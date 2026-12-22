package com.unsavedworld.compat;

import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.packets.LocationalSoundPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Optional Simple Voice Chat integration.
 * Buffers short Opus voice snippets in memory and can replay a mimic echo
 * from behind a player or beneath the floor. Safe if SVC is not installed.
 */
public class UnsavedVoiceChatPlugin implements VoicechatPlugin {
	private static final int MAX_PACKETS = 60; // ~1.2s of voice frames per player
	private static volatile VoicechatServerApi serverApi;
	private static final Map<UUID, Deque<byte[]>> VOICE_BUFFERS = new ConcurrentHashMap<>();

	@Override
	public String getPluginId() {
		return "unsaved_world";
	}

	@Override
	public void initialize(VoicechatApi api) {
	}

	@Override
	public void registerEvents(EventRegistration registration) {
		registration.registerEvent(VoicechatServerStartedEvent.class, e -> serverApi = e.getVoicechat());
		registration.registerEvent(MicrophonePacketEvent.class, this::onMicPacket);
	}

	private void onMicPacket(MicrophonePacketEvent event) {
		VoicechatConnection sender = event.getSenderConnection();
		if (sender == null || sender.getPlayer() == null) return;
		byte[] encoded = event.getPacket().getOpusEncodedData();
		if (encoded == null || encoded.length == 0) return;

		UUID uuid = sender.getPlayer().getUuid();
		Deque<byte[]> buf = VOICE_BUFFERS.computeIfAbsent(uuid, k -> new ArrayDeque<>());
		synchronized (buf) {
			buf.addLast(encoded.clone());
			while (buf.size() > MAX_PACKETS) {
				buf.removeFirst();
			}
		}
	}

	public static boolean isAvailable() {
		return serverApi != null;
	}

	/**
	 * Replays the last buffered voice snippet of speakerId to victim at targetPos
	 * using Simple Voice Chat's locational audio. Returns false if unavailable.
	 */
	public static boolean replayVoiceEcho(UUID speakerId, ServerPlayerEntity victim, Vec3d targetPos) {
		VoicechatServerApi api = serverApi;
		if (api == null) return false;
		Deque<byte[]> buf = VOICE_BUFFERS.get(speakerId);
		if (buf == null) return false;

		List<byte[]> frames;
		synchronized (buf) {
			if (buf.size() < 10) return false;
			frames = new ArrayList<>(buf);
		}

		VoicechatConnection conn = api.getConnectionOf(victim.getUuid());
		if (conn == null) return false;

		UUID echoId = UUID.randomUUID();
		de.maxhenkel.voicechat.api.audiochannel.LocationalAudioChannel channel = api.createLocationalAudioChannel(
				echoId,
				api.fromServerLevel(victim.getServerWorld()),
				api.createPosition(targetPos.x, targetPos.y, targetPos.z)
		);
		if (channel == null) return false;
		channel.setDistance(24f);
		channel.setFilter(p -> p.getUuid().equals(victim.getUuid()));

		new Thread(() -> {
			for (byte[] frame : frames) {
				try {
					channel.send(frame);
					Thread.sleep(20);
				} catch (Exception ignored) {
					return;
				}
			}
		}, "unsaved-world-voice-echo").start();
		return true;
	}
}
