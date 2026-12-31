package com.toast.aurapoints.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client -> server small inputs. From inside a rift (5.52): {@link #CAM_CLOSED} a camera shot ended or was skipped,
 * {@link #SKILL} a skill check's answer ({@code id} = the check, {@code value} = rift/SkillChecks result). Anywhere
 * (5.74.1, ticket #21): {@link #HAND_LIGHT} {@code value} 1 = this client's shaders light the held staff themselves, 0 =
 * they don't; {@code id} (5.74.9) = the holder's own light block level, -1 = the server's setting.  {@link #SKATE_SPIN} (5.97.0): the Skater's jump now is the spin jump; {@code value} 2 = they jump off their avalanche. {@link #KEYS} (ticket #24) {@code value} = the held movement keys as a bit mask (ability/MoveKeys). {@link #OPTS} (5.79.4) {@code value} = this client's Aura Book options, a bit per config/BookClientOpt. {@link #GRAVITY_AIM} Re-entry: where the shadow should be, {@code id} = x and {@code value} = z from where they left, in 1/16 blocks; {@link #GRAVITY_DROP} come down now. A new kind keeps the wire format, so no network version bump: old servers ignore it.
 */
public record RiftInputPacket(byte kind, int id, int value) implements CustomPacketPayload {

	public static final byte CAM_CLOSED = 0, SKILL = 1, HAND_LIGHT = 2, KEYS = 3, OPTS = 4, SKATE_SPIN = 5, GRAVITY_AIM = 6, GRAVITY_DROP = 7;

	public static final Type<RiftInputPacket> TYPE =
			new Type<>(ResourceLocation.fromNamespaceAndPath("aurapoints", "rift_input"));

	public static final StreamCodec<ByteBuf, RiftInputPacket> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.BYTE, RiftInputPacket::kind,
			ByteBufCodecs.VAR_INT, RiftInputPacket::id,
			ByteBufCodecs.VAR_INT, RiftInputPacket::value,
			RiftInputPacket::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
