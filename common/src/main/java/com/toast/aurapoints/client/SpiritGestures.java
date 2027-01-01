package com.toast.aurapoints.client;

import com.toast.aurapoints.client.Gestures.B;
import com.toast.aurapoints.client.Gestures.Key;
import com.toast.aurapoints.network.BendingAnimPacket;

import static com.toast.aurapoints.client.Gestures.aim;
import static com.toast.aurapoints.client.Gestures.b;
import static com.toast.aurapoints.client.Gestures.both;
import static com.toast.aurapoints.client.Gestures.brest;
import static com.toast.aurapoints.client.Gestures.k;
import static com.toast.aurapoints.client.Gestures.rest;

/** CLIENT ONLY. The moves of the Spirit aura (BendingAnimPacket.GESTURE_SPIRIT): slow in, then something is pulled or let go. {right arm, left arm}. */
final class SpiritGestures {

	private SpiritGestures() {
	}

	private static final Key[] STILL = {rest(0), rest(12)};

	static Key[][] arms(int variant) {
		return switch (variant) {
			// out of the chest: the arms stay behind and are drawn after you
			case BendingAnimPacket.SPIRIT_LEAVE -> both(rest(0), k(2, 0.75f, 0, 0.35f), k(5, 0.6f, 0, 0.5f), k(8, -0.35f, 0.1f, 0.45f), rest(14));
			// torn back by the thread: the hands are the last to follow
			case BendingAnimPacket.SPIRIT_BACK -> both(rest(0), k(1.5f, -1.75f, -0.1f, 0.15f), k(4, -1.5f, 0.1f, 0.25f), k(6, 0.25f, 0, 0.3f), rest(12));
			// hand over hand on the thread
			case BendingAnimPacket.SPIRIT_COME -> new Key[][]{{rest(0), aim(2, 0, -0.1f, 0), k(4.5f, -0.75f, -0.35f, 0.2f), k(7, -0.6f, -0.2f, 0.25f), rest(13)},
					{rest(0), k(2, -0.7f, -0.3f, 0.2f), aim(4.5f, 0.05f, -0.1f, 0), k(7, -0.7f, -0.35f, 0.2f), rest(13)}};
			// gathered at the chest, let go with both hands
			case BendingAnimPacket.SPIRIT_CAST -> both(rest(0), k(2, -0.95f, -0.65f, 0.05f), aim(4, 0, -0.12f, 0).asHit(), aim(8, 0.05f, 0.1f, 0.1f), rest(15));
			// an open palm, straight through
			case BendingAnimPacket.SPIRIT_PUNCH -> new Key[][]{{rest(0), k(1.5f, -0.85f, 0.45f, 0.35f), aim(3, -0.03f, -0.05f, 0).asHit(), aim(6, 0, -0.05f, 0), k(9, -1.0f, 0.1f, 0.15f), rest(14)},
					{rest(0), k(1.5f, -0.9f, -0.3f, 0.1f), k(3, 0.5f, 0, 0.3f), k(7, 0.4f, 0, 0.3f), rest(14)}};
			// the hand reaches in; then the arms fall
			case BendingAnimPacket.SPIRIT_POSSESS -> new Key[][]{{rest(0), aim(3, 0, 0, 0), aim(5, 0.05f, 0, 0), k(9, 0.1f, 0, 0.05f), rest(12)}, {rest(0), k(3, -0.3f, 0, 0.25f), rest(11)}};
			// a finger to the lips, then it points
			case BendingAnimPacket.SPIRIT_HAUNT -> new Key[][]{{rest(0), k(3, -2.05f, -0.62f, 0), k(7, -2.05f, -0.62f, 0), aim(10, 0, 0, 0), aim(13, 0.05f, 0, 0), rest(19)}, STILL};
			// called up out of the ground
			case BendingAnimPacket.SPIRIT_RAISE -> new Key[][]{{rest(0), k(3, -0.45f, 0.1f, 0.25f), k(5, -0.5f, 0.1f, 0.25f), k(11, -2.25f, 0.2f, 0.25f), k(14, -2.2f, 0.2f, 0.25f), rest(20)},
					{rest(0), k(4, 0.15f, 0, 0.35f), k(14, 0.1f, 0, 0.35f), rest(20)}};
			// both palms over the ground, held, then opened
			case BendingAnimPacket.SPIRIT_SEANCE -> both(rest(0), k(5, -0.85f, -0.1f, 0.25f), k(14, -0.9f, -0.1f, 0.25f), k(19, -0.8f, 0.55f, 0.5f), rest(27));
			// held up to look at the light, then set down hard
			case BendingAnimPacket.SPIRIT_LANTERN -> new Key[][]{{rest(0), k(2.5f, -2.1f, -0.1f, 0.1f), k(4, -2.05f, -0.1f, 0.1f), k(6, -0.65f, -0.1f, 0.05f).asHit(), k(9, -0.6f, -0.05f, 0.05f), rest(16)}, {rest(0), k(4, -0.2f, 0, 0.3f), rest(14)}};
			default -> null;
		};
	}

	static B[] body(int variant) {
		return switch (variant) {
			case BendingAnimPacket.SPIRIT_LEAVE -> new B[]{brest(0), b(2, -0.22f, 0, 0, 0.1f, 0.03f), b(5, 0.2f, 0, 0.02f, 0.3f, 0.03f), brest(14)};
			case BendingAnimPacket.SPIRIT_BACK -> new B[]{brest(0), b(1.5f, 0.4f, 0, 0.06f, 0.2f, 0.05f), b(5, -0.2f, 0, 0.03f, 0, 0.08f), brest(12)};
			case BendingAnimPacket.SPIRIT_COME -> new B[]{brest(0), b(2, 0.12f, 0.2f, 0.03f, 0.25f, 0.05f), b(4.5f, -0.12f, -0.2f, 0.04f, 0.3f, 0.06f), b(7, -0.16f, 0, 0.04f, 0.3f, 0.06f), brest(13)};
			case BendingAnimPacket.SPIRIT_CAST -> new B[]{brest(0), b(2, -0.12f, 0, 0.03f, 0, 0.05f), b(4, 0.2f, 0, 0.04f, 0.32f, 0.04f).asHit(), b(8, 0.12f, 0, 0.02f, 0.28f, 0.04f), brest(15)};
			case BendingAnimPacket.SPIRIT_PUNCH -> new B[]{brest(0), b(1.5f, -0.05f, -0.4f, 0.02f, -0.15f, 0.04f), b(3, 0.2f, 0.45f, 0.06f, 0.4f, 0.04f).asHit(), b(7, 0.16f, 0.35f, 0.05f, 0.38f, 0.04f), brest(14)};
			case BendingAnimPacket.SPIRIT_POSSESS -> new B[]{brest(0), b(3, 0.15f, 0.2f, 0.02f, 0.25f, 0), brest(11)};
			case BendingAnimPacket.SPIRIT_HAUNT -> new B[]{brest(0), b(4, 0.12f, 0.12f, 0.02f, 0, 0.03f), b(10, 0.08f, 0.2f, 0, 0.15f, 0.03f), brest(19)};
			case BendingAnimPacket.SPIRIT_RAISE -> new B[]{brest(0), b(4, 0.4f, 0, 0.12f, 0.35f, 0.06f), b(11, -0.15f, 0, 0, 0.1f, 0.05f), b(14, -0.14f, 0, 0, 0.1f, 0.05f), brest(20)};
			case BendingAnimPacket.SPIRIT_SEANCE -> new B[]{brest(0), b(5, 0.22f, 0, 0.04f, 0, 0.1f), b(14, 0.24f, 0, 0.04f, 0, 0.1f), b(19, -0.08f, 0, 0, 0, 0.1f), brest(27)};
			case BendingAnimPacket.SPIRIT_LANTERN -> new B[]{brest(0), b(3, -0.12f, 0, 0, 0, 0.04f), b(6, 0.5f, 0.1f, 0.2f, 0.42f, 0.06f).asHit(), b(9, 0.45f, 0.1f, 0.18f, 0.42f, 0.06f), brest(16)};
			default -> null;
		};
	}
}
