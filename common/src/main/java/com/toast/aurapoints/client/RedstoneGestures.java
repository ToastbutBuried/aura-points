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

/** CLIENT ONLY. The moves of the Redstone aura (BendingAnimPacket.GESTURE_REDSTONE): the machine does the work, the body takes the kick. {right arm, left arm}. */
final class RedstoneGestures {

	private RedstoneGestures() {
	}

	static Key[][] arms(int variant) {
		return switch (variant) {
			// thrown off the ground: the arms are left behind
			case BendingAnimPacket.REDSTONE_KICK -> both(rest(0), k(1.5f, -0.7f, 0, 0.3f), k(4, 0.9f, 0, 0.55f), k(9, 0.7f, 0, 0.6f), rest(15));
			// up she goes: out for balance
			case BendingAnimPacket.REDSTONE_STILTS -> both(rest(0), k(3, -0.2f, 0, 1.3f), k(6, -0.1f, 0, 1.0f), k(9, -0.2f, 0, 1.25f), rest(16));
			// both hands on the plate
			case BendingAnimPacket.REDSTONE_DOZER -> both(rest(0), k(2, -1.1f, -0.3f, 0.2f), k(4, -1.45f, -0.1f, 0.15f), k(17, -1.45f, -0.1f, 0.15f), rest(23));
			// the arm only aims; the fist flies, and the shoulder is knocked back
			case BendingAnimPacket.REDSTONE_FIST -> new Key[][]{{rest(0), aim(1, 0, 0, 0).asHit(), aim(3, -0.14f, 0.06f, 0), aim(6, 0, 0, 0), rest(13)}, {rest(0), k(2, 0.4f, 0, 0.35f), k(6, 0.3f, 0, 0.3f), rest(13)}};
			// shot out, then hauled in
			case BendingAnimPacket.REDSTONE_STICKY -> new Key[][]{{rest(0), aim(1, 0, 0, 0).asHit(), aim(4, 0, 0, 0), k(8, -0.75f, 0.4f, 0.2f), rest(15)}, {rest(0), aim(4, 0.1f, 0.1f, 0), k(8, -0.7f, -0.3f, 0.2f), rest(15)}};
			// up and into the ground
			case BendingAnimPacket.REDSTONE_HAMMER -> both(rest(0), k(1, -0.55f, -0.3f, 0.1f).asHit(), k(4, -0.6f, -0.3f, 0.1f), k(9, -1.35f, -0.3f, 0.1f), rest(16));
			// a knee's bend and a hand that points
			case BendingAnimPacket.REDSTONE_VOLLEY -> new Key[][]{{rest(0), k(2, -0.35f, 0.1f, 0.4f), k(14, -0.35f, 0.1f, 0.4f), rest(20)}, {rest(0), aim(3, 0, 0, 0), aim(14, 0.03f, 0, 0), rest(20)}};
			// everything out at once
			case BendingAnimPacket.REDSTONE_STEAM -> both(rest(0), k(2, -0.6f, -0.8f, 0.1f), k(4, -0.2f, 0.2f, 1.5f).asHit(), k(9, -0.15f, 0.2f, 1.35f), rest(16));
			default -> null;
		};
	}

	static B[] body(int variant) {
		return switch (variant) {
			case BendingAnimPacket.REDSTONE_KICK -> new B[]{brest(0), b(1.5f, 0.15f, 0, 0.14f, 0, 0.05f), b(4, 0.3f, 0, 0, 0.45f, 0), b(9, 0.2f, 0, 0, 0.35f, 0), brest(15)};
			case BendingAnimPacket.REDSTONE_STILTS -> new B[]{brest(0), b(2, 0.2f, 0, 0.1f, 0, 0.05f), b(5, -0.08f, 0.1f, 0, 0, 0.04f), b(9, 0.06f, -0.08f, 0, 0, 0.04f), brest(16)};
			case BendingAnimPacket.REDSTONE_DOZER -> new B[]{brest(0), b(3, 0.38f, 0, 0.08f, 0.3f, 0.04f), b(17, 0.42f, 0, 0.08f, 0.3f, 0.04f), brest(23)};
			case BendingAnimPacket.REDSTONE_FIST -> new B[]{brest(0), b(1, 0.12f, 0.35f, 0.03f, 0.3f, 0.04f).asHit(), b(3, -0.1f, -0.3f, 0.03f, 0.3f, 0.05f), b(6, 0.05f, 0.1f, 0.02f, 0.25f, 0.04f), brest(13)};
			case BendingAnimPacket.REDSTONE_STICKY -> new B[]{brest(0), b(1, 0.12f, 0.3f, 0.02f, 0.25f, 0.04f), b(4, 0.1f, 0.25f, 0.03f, 0.3f, 0.05f), b(8, -0.2f, -0.2f, 0.08f, 0.35f, 0.07f), brest(15)};
			case BendingAnimPacket.REDSTONE_HAMMER -> new B[]{brest(0), b(1, 0.4f, 0, 0.12f, 0.1f, 0.07f).asHit(), b(5, 0.32f, 0, 0.08f, 0.1f, 0.07f), b(9, 0.12f, 0, 0.02f, 0.1f, 0.06f), brest(16)};
			case BendingAnimPacket.REDSTONE_VOLLEY -> new B[]{brest(0), b(3, 0.2f, 0.15f, 0.08f, 0.2f, 0.06f), b(14, 0.16f, 0.12f, 0.08f, 0.2f, 0.06f), brest(20)};
			case BendingAnimPacket.REDSTONE_STEAM -> new B[]{brest(0), b(2, 0.35f, 0, 0.12f, 0, 0.05f), b(4, -0.18f, 0, 0, 0, 0.08f).asHit(), b(9, -0.1f, 0, 0, 0, 0.07f), brest(16)};
			default -> null;
		};
	}
}
