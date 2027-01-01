package com.toast.aurapoints.client;

import com.toast.aurapoints.client.Gestures.B;
import com.toast.aurapoints.client.Gestures.Key;
import com.toast.aurapoints.network.BendingAnimPacket;

import static com.toast.aurapoints.client.Gestures.aim;
import static com.toast.aurapoints.client.Gestures.b;
import static com.toast.aurapoints.client.Gestures.brest;
import static com.toast.aurapoints.client.Gestures.k;
import static com.toast.aurapoints.client.Gestures.rest;

/** CLIENT ONLY. The moves of the Trigger branch (BendingAnimPacket.GESTURE_TRIGGER): small, exact, no more than the job needs. {right arm, left arm}. */
final class TriggerGestures {

	private TriggerGestures() {
	}

	/** The tick of a Click at which the thumb is down (client/TriggerThumb). */
	static final float PRESS = 2;
	/** The open hands are held until the server ends them with the next pose. */
	private static final int HELD = 400;

	private static final Key[] STILL = {rest(0), rest(12)};

	static Key[][] arms(int variant) {
		return switch (variant) {
			// one finger out, a touch, and back
			case BendingAnimPacket.TRIGGER_PRIME -> new Key[][]{{rest(0), k(1.5f, -1.0f, -0.25f, 0.05f), aim(3, 0, -0.05f, 0), aim(5.5f, 0.02f, -0.05f, 0), k(7.5f, -0.9f, -0.1f, 0.1f), rest(12)}, STILL};
			// the coin on the thumb, then a flick from the wrist
			case BendingAnimPacket.TRIGGER_COIN -> new Key[][]{{rest(0), k(2, -1.05f, -0.4f, 0.05f), aim(3.2f, -0.35f, -0.1f, 0), aim(5, -0.5f, -0.05f, 0), rest(12)}, STILL};
			// set down with care: in slowly, held, then away from it without a shake
			case BendingAnimPacket.TRIGGER_ARM -> new Key[][]{{rest(0), aim(3, 0.1f, -0.1f, 0), aim(8, 0, -0.05f, 0), k(12, -0.85f, 0.25f, 0.3f), rest(17)},
					{rest(0), k(3, -0.9f, -0.5f, 0.1f), k(8, -0.95f, -0.5f, 0.1f), k(12, -0.6f, 0.1f, 0.3f), rest(17)}};
			// the fist up before the chest, the thumb goes down (TriggerThumb), and it stays there while it goes off
			case BendingAnimPacket.TRIGGER_CLICK -> new Key[][]{{rest(0), k(1, -1.74f, -0.36f, 0.02f), k(PRESS + 0.6f, -1.6f, -0.36f, 0.02f).asHit(), k(5, -1.6f, -0.36f, 0.02f), k(6.5f, -1.7f, -0.36f, 0.02f), k(9, -1.66f, -0.36f, 0.02f), rest(14)}, STILL};
			// the hand passes over the face
			case BendingAnimPacket.TRIGGER_FACE -> new Key[][]{{rest(0), k(2, -2.15f, -0.95f, 0), k(4, -2.25f, -0.7f, 0), k(6, -2.2f, -0.15f, 0.1f), k(8, -1.7f, 0.35f, 0.25f), rest(14)}, STILL};
			// an open hand that leads the bubble
			case BendingAnimPacket.TRIGGER_AIR -> new Key[][]{{rest(0), k(2, -1.1f, -0.5f, 0.05f), aim(5, 0, 0, 0), aim(HELD, 0, 0, 0)}, {rest(0), k(4, -0.4f, 0, 0.3f), k(HELD, -0.4f, 0, 0.3f)}};
			// and shuts
			case BendingAnimPacket.TRIGGER_AIR_END -> new Key[][]{{aim(0, 0, 0, 0), aim(1.5f, 0.2f, -0.2f, 0), k(4, -1.2f, -0.35f, 0.05f), rest(10)}, {k(0, -0.4f, 0, 0.3f), rest(8)}};
			// down on one knee, set on the ground with both hands, given a push
			case BendingAnimPacket.TRIGGER_SEEKER -> new Key[][]{{rest(0), k(4, -0.75f, -0.25f, 0.05f), k(6, -0.8f, -0.25f, 0.05f), k(8, -1.25f, -0.1f, 0.05f), rest(15)},
					{rest(0), k(4, -0.75f, -0.25f, 0.05f), k(6.5f, -0.75f, -0.25f, 0.05f), rest(13)}};
			// a flat palm, pressed and held a moment
			case BendingAnimPacket.TRIGGER_WARM -> new Key[][]{STILL, {rest(0), k(1.5f, -0.8f, -0.3f, 0.1f), aim(3, 0, 0, 0), aim(7, 0, 0, 0), k(9, -1.0f, 0.1f, 0.15f), rest(14)}};
			// the left hand open out front
			case BendingAnimPacket.TRIGGER_CATCH -> new Key[][]{{rest(0), k(3, 0.2f, 0, 0.2f), k(HELD, 0.2f, 0, 0.2f)}, {rest(0), k(1.5f, -1.2f, 0.4f, 0.2f), aim(3, 0, 0, 0), aim(HELD, 0, 0, 0)}};
			// shut round it, drawn back, sent home
			case BendingAnimPacket.TRIGGER_THROW -> new Key[][]{{k(0, 0.2f, 0, 0.2f), rest(8)},
					{aim(0, 0, 0, 0), k(2, -1.35f, 0.5f, 0.2f), k(3.6f, -1.45f, 0.75f, 0.3f), aim(5.2f, -0.1f, -0.15f, 0), aim(7.5f, 0.15f, -0.4f, 0), rest(14)}};
			// nothing came: the hand sinks
			case BendingAnimPacket.TRIGGER_CATCH_END -> new Key[][]{{k(0, 0.2f, 0, 0.2f), rest(8)}, {aim(0, 0, 0, 0), rest(8)}};
			default -> null;
		};
	}

	static B[] body(int variant) {
		return switch (variant) {
			case BendingAnimPacket.TRIGGER_PRIME -> new B[]{brest(0), b(3, 0.12f, 0.28f, 0, 0.2f, 0.03f), b(5.5f, 0.1f, 0.24f, 0, 0.2f, 0.03f), brest(12)};
			case BendingAnimPacket.TRIGGER_COIN -> new B[]{brest(0), b(2, 0, -0.1f, 0, 0.1f, 0.04f), b(3.2f, 0.02f, 0.16f, 0, 0.1f, 0.04f), brest(12)};
			case BendingAnimPacket.TRIGGER_ARM -> new B[]{brest(0), b(3, 0.2f, 0.15f, 0.05f, 0.2f, 0.08f), b(8, 0.22f, 0.15f, 0.06f, 0.2f, 0.08f), b(12, -0.08f, -0.05f, 0, 0.1f, 0.05f), brest(17)};
			case BendingAnimPacket.TRIGGER_CLICK -> new B[]{brest(0), b(1, -0.03f, 0.18f, 0, 0, 0.06f), b(9, -0.03f, 0.18f, 0, 0, 0.06f), brest(14)};
			case BendingAnimPacket.TRIGGER_FACE -> new B[]{brest(0), b(3, 0.18f, 0.1f, 0.03f, 0, 0.05f), b(7, -0.05f, -0.12f, 0, 0, 0.05f), brest(14)};
			case BendingAnimPacket.TRIGGER_AIR -> new B[]{brest(0), b(5, 0.05f, 0.22f, 0, 0.18f, 0.05f), b(HELD, 0.05f, 0.22f, 0, 0.18f, 0.05f)};
			case BendingAnimPacket.TRIGGER_AIR_END -> new B[]{b(0, 0.05f, 0.22f, 0, 0.18f, 0.05f), b(1.5f, -0.05f, 0.1f, 0, 0.18f, 0.05f), brest(10)};
			case BendingAnimPacket.TRIGGER_SEEKER -> new B[]{brest(0), b(4, 0.65f, 0, 0.3f, 0.45f, 0.08f), b(6.5f, 0.65f, 0, 0.3f, 0.45f, 0.08f), brest(15)};
			case BendingAnimPacket.TRIGGER_WARM -> new B[]{brest(0), b(3, 0.15f, -0.25f, 0.03f, -0.2f, 0.05f), b(7, 0.15f, -0.25f, 0.03f, -0.2f, 0.05f), brest(14)};
			case BendingAnimPacket.TRIGGER_CATCH -> new B[]{brest(0), b(3, -0.04f, -0.35f, 0.03f, -0.28f, 0.08f), b(HELD, -0.04f, -0.35f, 0.03f, -0.28f, 0.08f)};
			case BendingAnimPacket.TRIGGER_THROW -> new B[]{b(0, -0.04f, -0.35f, 0.03f, -0.28f, 0.08f), b(3.6f, -0.14f, 0.35f, 0.02f, -0.15f, 0.08f), b(5.2f, 0.2f, -0.35f, 0.03f, -0.28f, 0.08f),
					b(8, 0.12f, -0.25f, 0.02f, -0.2f, 0.08f), brest(14)};
			case BendingAnimPacket.TRIGGER_CATCH_END -> new B[]{b(0, -0.04f, -0.35f, 0.03f, -0.28f, 0.08f), brest(8)};
			default -> null;
		};
	}
}
