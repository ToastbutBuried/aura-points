package com.toast.aurapoints.classes.core;

import com.toast.aurapoints.classes.ClassesAddon;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * One packet each way: a kind (string) and an NBT tag. Everything registers its own kinds with {@link #onServer} and
 * {@link #onClient}; handlers run on the main thread. Both payloads are OPTIONAL: a player without the classes can join,
 * and {@link #send} quietly skips them ({@link #has}).
 */
public final class Net {
	private Net() {
	}

	public record ToServer(String kind, CompoundTag data) implements CustomPacketPayload {
		public static final Type<ToServer> TYPE = new Type<>(ClassesAddon.id("to_server"));
		public static final StreamCodec<RegistryFriendlyByteBuf, ToServer> CODEC = StreamCodec.composite(
				ByteBufCodecs.stringUtf8(32), ToServer::kind, ByteBufCodecs.COMPOUND_TAG, ToServer::data, ToServer::new);

		@Override
		public Type<ToServer> type() {
			return TYPE;
		}
	}

	public record ToClient(String kind, CompoundTag data) implements CustomPacketPayload {
		public static final Type<ToClient> TYPE = new Type<>(ClassesAddon.id("to_client"));
		public static final StreamCodec<RegistryFriendlyByteBuf, ToClient> CODEC = StreamCodec.composite(
				ByteBufCodecs.stringUtf8(32), ToClient::kind, ByteBufCodecs.COMPOUND_TAG, ToClient::data, ToClient::new);

		@Override
		public Type<ToClient> type() {
			return TYPE;
		}
	}

	private static final Map<String, BiConsumer<ServerPlayer, CompoundTag>> SERVER = new HashMap<>();
	private static final Map<String, Consumer<CompoundTag>> CLIENT = new HashMap<>();

	public static void register(RegisterPayloadHandlersEvent event) {
		var reg = event.registrar("1").optional();
		reg.playToServer(ToServer.TYPE, ToServer.CODEC, (p, ctx) -> {
			var h = SERVER.get(p.kind());
			if (h != null && ctx.player() instanceof ServerPlayer sp && !sp.hasDisconnected()) h.accept(sp, p.data());
		});
		reg.playToClient(ToClient.TYPE, ToClient.CODEC, (p, ctx) -> {
			var h = CLIENT.get(p.kind());
			if (h != null) h.accept(p.data());
		});
	}

	/** Dev tests: as if this player's client had sent it. */
	public static void asIf(ServerPlayer p, String kind, CompoundTag t) {
		SERVER.get(kind).accept(p, t);
	}

	/** Server handler for a kind the client sends. Never trust the data: check range, cooldown and state on the server. */
	public static void onServer(String kind, BiConsumer<ServerPlayer, CompoundTag> handler) {
		if (SERVER.put(kind, handler) != null) throw new IllegalStateException("[classes] two server handlers for " + kind);
	}

	/** Client handler for a kind the server sends (register it from client-only code). */
	public static void onClient(String kind, Consumer<CompoundTag> handler) {
		if (CLIENT.put(kind, handler) != null) throw new IllegalStateException("[classes] two client handlers for " + kind);
	}

	/** Does this player have an Aura Points with the classes (6.5.0 or newer)? */
	public static boolean has(ServerPlayer p) {
		return p.connection != null && p.connection.hasChannel(ToClient.TYPE);
	}

	public static void send(ServerPlayer p, String kind, CompoundTag data) {
		if (has(p)) PacketDistributor.sendToPlayer(p, new ToClient(kind, data));
	}

	/** To everyone who can see {@code e}, and to {@code e} itself if it is a player. */
	public static void sendTracking(Entity e, String kind, CompoundTag data) {
		if (!(e.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
		for (ServerPlayer p : level.players()) {
			if (p == e || p.distanceToSqr(e) < 96 * 96) send(p, kind, data);
		}
	}
}
