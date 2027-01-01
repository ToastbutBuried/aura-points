package com.toast.aurapoints.client;

import com.toast.aurapoints.client.Gestures.B;
import com.toast.aurapoints.client.Gestures.Key;
import com.toast.aurapoints.network.BendingAnimPacket;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode;

import static com.toast.aurapoints.client.Gestures.aim;
import static com.toast.aurapoints.client.Gestures.b;
import static com.toast.aurapoints.client.Gestures.both;
import static com.toast.aurapoints.client.Gestures.brest;
import static com.toast.aurapoints.client.Gestures.k;
import static com.toast.aurapoints.client.Gestures.rest;

/** CLIENT ONLY. The moves of the Gravity aura (BendingAnimPacket.GESTURE_GRAVITY): one calm hand says where down is, the weight does the rest. {right arm, left arm}. */
final class GravityGestures {

	private GravityGestures() {
	}

	static Key[][] arms(int variant) {
		return switch (variant) {
			// the hand points, then the fall takes both arms
			case BendingAnimPacket.GRAVITY_SHIFT -> new Key[][]{{rest(0), aim(1.5f, 0, 0, 0), aim(3, 0.05f, 0, 0), rest(8)}, {rest(0), k(3, 0.5f, 0, 0.5f), rest(8)}};
			// both fists pulled down, and there they stay
			case BendingAnimPacket.GRAVITY_ANCHOR -> both(rest(0), k(2, -1.5f, -0.2f, 0.25f), k(4, -0.15f, 0, 0.28f).asHit(), k(12, -0.15f, 0, 0.28f), rest(18));
			// arms float up at the sides
			case BendingAnimPacket.GRAVITY_WALK -> both(rest(0), k(3, 0.25f, 0, 0.35f), k(8, -0.35f, 0, 1.35f), k(14, -0.25f, 0, 1.15f), rest(22));
			// takes hold, waits for the flick, tears it away
			case BendingAnimPacket.GRAVITY_WRONG -> new Key[][]{{rest(0), aim(2, 0, 0, 0), aim(6, 0.06f, 0.05f, 0), aim(9, -0.35f, -0.55f, 0), rest(16)}, {rest(0), k(3, 0.3f, 0, 0.3f), k(9, 0.35f, 0, 0.35f), rest(16)}};
			// both palms against what comes
			case BendingAnimPacket.GRAVITY_CATCH -> new Key[][]{{rest(0), aim(3, 0.02f, -0.22f, 0).asHit(), aim(26, 0.02f, -0.22f, 0), rest(33)}, {rest(0), aim(3, 0.02f, 0.22f, 0).asHit(), aim(26, 0.02f, 0.22f, 0), rest(33)}};
			// up, over them, and down
			case BendingAnimPacket.GRAVITY_RETURN -> new Key[][]{{rest(0), k(4, -2.85f, 0.1f, 0.1f), k(7, -2.9f, 0.1f, 0.1f), k(10, -0.95f, -0.1f, 0.05f).asHit(), k(13, -0.9f, -0.1f, 0.05f), rest(19)}, {rest(0), k(4, 0.3f, 0, 0.3f), k(10, 0.45f, 0, 0.3f), rest(19)}};
			// pressed together out of dust, then set up there
			case BendingAnimPacket.GRAVITY_MOON -> both(rest(0), k(3, -1.2f, 0.35f, 0.3f), k(7, -1.3f, -0.55f, 0.05f), k(10, -2.1f, -0.2f, 0.1f), k(15, -2.0f, -0.15f, 0.15f), rest(22));
			// one arm to the moon, as on a rope
			case BendingAnimPacket.GRAVITY_FLYBY -> new Key[][]{{rest(0), k(2, -2.4f, 0, -0.3f), k(12, -2.4f, 0, -0.3f), k(15, 0.5f, 0, 0.4f), rest(21)}, {rest(0), k(3, 0.4f, 0, 0.8f), k(12, 0.4f, 0, 0.8f), rest(21)}};
			// lifted over the head, bowled
			case BendingAnimPacket.GRAVITY_ROLL -> FirstPersonMode.isFirstPersonPass()
					// through your own eyes the raised arms would be all you see: the hands push it off from below
					? both(rest(0), k(4, 0.25f, 0, 0.15f), k(8, -1.08f, 0.05f, 0.12f), k(13, -0.98f, 0.05f, 0.12f), rest(20))
					: both(rest(0), k(4, -2.7f, -0.1f, 0.2f), k(7, -2.6f, -0.1f, 0.2f), k(10, -0.8f, -0.1f, 0.1f), k(13, -0.7f, -0.1f, 0.1f), rest(20));
			default -> null;
		};
	}

	static B[] body(int variant) {
		return switch (variant) {
			case BendingAnimPacket.GRAVITY_SHIFT -> new B[]{brest(0), b(2, 0.1f, 0.15f, 0.04f, 0.1f, 0.03f), brest(8)};
			case BendingAnimPacket.GRAVITY_ANCHOR -> new B[]{brest(0), b(2, -0.08f, 0, 0, 0, 0.05f), b(4, 0.12f, 0, 0.08f, 0, 0.16f).asHit(), b(12, 0.08f, 0, 0.05f, 0, 0.16f), brest(18)};
			case BendingAnimPacket.GRAVITY_WALK -> new B[]{brest(0), b(3, 0.12f, 0, 0.07f, 0, 0.04f), b(8, -0.12f, 0, 0, 0, 0.06f), b(14, -0.08f, 0, 0, 0, 0.06f), brest(22)};
			case BendingAnimPacket.GRAVITY_WRONG -> new B[]{brest(0), b(2, 0.06f, 0.2f, 0.02f, 0.2f, 0.03f), b(6, 0.05f, 0.25f, 0.02f, 0.2f, 0.03f), b(9, 0.05f, -0.35f, 0.02f, 0.25f, 0.05f), brest(16)};
			case BendingAnimPacket.GRAVITY_CATCH -> new B[]{brest(0), b(3, 0.08f, 0, 0.03f, 0.25f, 0.05f), b(26, 0.08f, 0, 0.03f, 0.25f, 0.05f), brest(33)};
			case BendingAnimPacket.GRAVITY_RETURN -> new B[]{brest(0), b(5, -0.15f, 0.15f, 0, 0.1f, 0.04f), b(10, 0.3f, -0.1f, 0.05f, 0.25f, 0.05f).asHit(), brest(19)};
			case BendingAnimPacket.GRAVITY_MOON -> new B[]{brest(0), b(5, 0.14f, 0, 0.05f, 0.05f, 0.05f), b(10, -0.12f, 0, 0, 0.05f, 0.05f), b(15, -0.1f, 0, 0, 0.05f, 0.05f), brest(22)};
			case BendingAnimPacket.GRAVITY_FLYBY -> new B[]{brest(0), b(3, -0.1f, 0, 0, 0.1f, 0.03f), b(12, -0.1f, 0, 0, 0.1f, 0.03f), brest(21)};
			case BendingAnimPacket.GRAVITY_ROLL -> new B[]{brest(0), b(5, -0.2f, 0, 0, 0.1f, 0.05f), b(10, 0.4f, 0, 0.08f, 0.35f, 0.05f), brest(20)};
			default -> null;
		};
	}
}
