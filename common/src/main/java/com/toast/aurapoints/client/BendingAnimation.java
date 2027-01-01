package com.toast.aurapoints.client;

import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.ClientAuraState;
import dev.kosmx.playerAnim.api.TransformType;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonConfiguration;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode;
import dev.kosmx.playerAnim.api.layered.IAnimation;
import dev.kosmx.playerAnim.core.util.Vec3f;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;

/**
 * CLIENT ONLY. The Fire Bending pose, one instance per player (Player Animator layer).
 * Procedural instead of keyframes, so the arms can follow the flame wherever the player looks:
 *  - charging: both arms reach for the flame in front of the eyes, trembling a little;
 *  - fully charged (side mode): the right arm holds the flame by the torso - angled forward,
 *    a bit higher than resting - and the left arm relaxes;
 *  - Air Bending fully charged (AIR_RAISED): the right arm held up at shoulder height, in front and
 *    a little out to the side, the wind charge above the hand; the left arm hangs relaxed, a bit out;
 *  - throw: a quick thrust from there to where the player aims, then it eases back to normal.
 * The pose comes from {@link ClientAuraState#bendState}, fed by BendingAnimPacket.
 */
public class BendingAnimation implements IAnimation, Cloneable {

	private static final float HALF_PI = (float) (Math.PI / 2);
	/** The right arm holding the burning hand out at the side: angled outward, a little forward and away from the body. */
	static final float HOLD_X = -0.35f, HOLD_Y = 0.25f, HOLD_Z = 0.55f;
	/** Both arms reaching for a flame in front: each turns in a little so they meet at it. */
	private static final float REACH_IN = 0.12f;
	/**
	 * AIR_RAISED: the right arm out to the side at the angles the server sent (AIR_BENDING_RAISED_*_DEGREES,
	 * the same ones it places the wind charge on the hand with); these are the defaults until one arrives.
	 * Left arm relaxed, slightly out.
	 */
	private float raiseX = BendingAnimPacket.airArmX(50), raiseY = 0f, raiseZ = (float) Math.toRadians(135), raiseDrop = 5f;
	/** shoulder pivot shift (pixels) that keeps the twisted arm turning about its own middle */
	private float raiseShiftX = 0f, raiseShiftY = 0f, raiseShiftZ = 0f;
	/** the whole arm moved to the front (pixels; the model faces -z) */
	private float raiseForward = 0f;
	/** ... and to the right (pixels; the right arm's outward side is -x) */
	private float raiseRight = 0f;
	private static final float RAISE_LEFT_X = -0.15f, RAISE_LEFT_Z = -0.22f;
	private static final int THROW_TICKS = 7;
	/**
	 * Inferno Slam timing in ticks, from the server's windup and stun: arms up until 2 ticks before the
	 * impact, slammed down in the last 2, held down through the stun, then back to rest over SLAM_RETURN.
	 */
	private int slamUpEnd = 5, slamDownEnd = 7, slamHoldEnd = 14;
	private static final int SLAM_RETURN = 4;

	private final AbstractClientPlayer player;

	/** blend toward the pose (0 = vanilla, 1 = full pose), this tick and last tick */
	private float weight, weightO;
	/** how far the arm is drawn to the side */
	private float side, sideO;
	/** how far the arm is raised into the Air Bending pose, and how far it was when the throw began */
	private float raise, raiseO, fromRaise;
	/** Mjölnir flight: how far the body banks into a turn, this tick and last tick (follows the turning rate). */
	private float bank, bankO;
	/** ticks since the throw started (-1 = no throw) */
	private int throwTick = -1;
	/** ticks since the Inferno Slam started (-1 = none) */
	private int slamTick = -1;
	/**
	 * The one-shot move (SLAM or THROW) that just finished, while the pose fades out: the fade
	 * keeps that move's last frame instead of falling back to the charging pose. NONE = no fade.
	 */
	private byte fading = BendingAnimPacket.NONE;
	/** The last held pose (BUBBLE_HOLD, GLIDE, DIVE) shown, so it fades out as itself; NONE after an orb pose. */
	private byte lastHeld = BendingAnimPacket.NONE;
	/** when the current held pose began (millis), for the bubble's growing tremble */
	private long heldSince;
	/** Mjölnir's arm angle at the last frame it was really spinning: once the key is let go it stops there. */
	private float spinStopX = Float.NaN;
	/** the gesture playing: ticks since it started (-1 = none), which one, and the packet time it came with */
	private int gestureTick = -1, gestureKind, gestureVariant;
	private long gestureSince;
	private float fromSide;
	/** Where a gesture fading out stays: its end (1000 = done), or the tick an idle was cut short at. */
	private float gestureFadeT = 1000f;
	/**
	 * The state the last tick worked out, which is what gets drawn: a packet that arrives between two ticks must not show
	 * a mix of the new state and the old move's clocks for a frame.
	 */
	private byte drawn = BendingAnimPacket.NONE;
	/** A released hold stops easing in where it was. */
	private long heldUntil = Long.MAX_VALUE;
	/** What the arms are doing (see source()): a change of it starts a blend. */
	private long source;
	/**
	 * The move that was cut off, as it stood at the end of its last tick (a copy, with the blend it was itself in, if any), until the
	 * new one has taken over: see {@link PoseBlend}. Null = no blend.
	 */
	private BendingAnimation from;
	private int blendTick;
	private float blendLength;
	/** whole turns between the old arm angles and the new ones, {right, left} */
	private float[][] blendTurns;
	/** A cut-off copy's clocks stand still (else 0). */
	private long stillMillis, stillTicks;
	/** Where the player stood when the idle playing now began: moving away from there ends it. */
	private double idleX, idleY, idleZ;

	public BendingAnimation(AbstractClientPlayer player) {
		this.player = player;
	}

	private byte state() {
		long[] s = ClientAuraState.bendState(player.getId());
		return s == null ? BendingAnimPacket.NONE : (byte) s[0];
	}

	@Override
	public void tick() {
		BendingAnimation before = weight > 0 || from != null ? cutOff() : null;
		byte state = state();
		weightO = weight;
		sideO = side;
		raiseO = raise;
		bankO = bank;
		float bankTarget = state == BendingAnimPacket.MJOLNIR_FLY
				? Mth.clamp(Mth.wrapDegrees(player.yHeadRot - player.yHeadRotO) * Mth.DEG_TO_RAD * 2.5f, -0.5f, 0.5f) : 0f;
		bank += (bankTarget - bank) * 0.25f;

		if (state == BendingAnimPacket.SLAM) {
			if (slamTick < 0) {
				long[] s = ClientAuraState.bendState(player.getId());
				int windup = s != null && s.length > 2 ? (int) s[2] : 7, hold = s != null && s.length > 3 ? (int) s[3] : 7;
				slamDownEnd = Math.max(2, windup);
				slamUpEnd = Math.max(1, slamDownEnd - 2);
				slamHoldEnd = slamDownEnd + Math.max(3, hold);
			}
			slamTick = slamTick < 0 ? 0 : slamTick + 1;
			if (slamTick >= slamHoldEnd + SLAM_RETURN) {
				ClientAuraState.setBendState(player.getId(), BendingAnimPacket.NONE);
				slamTick = -1;
				state = BendingAnimPacket.NONE;
				fading = BendingAnimPacket.SLAM;
			}
		} else {
			slamTick = -1;
		}

		if (state == BendingAnimPacket.GESTURE) {
			long[] s = ClientAuraState.bendState(player.getId());
			if (s != null && (gestureTick < 0 || s[1] != gestureSince)) {
				// a new gesture (also one that replaces a gesture still playing)
				gestureTick = 0;
				gestureSince = s[1];
				gestureKind = (int) s[2];
				gestureVariant = (int) s[3];
				gestureFadeT = 1000f;
				idleX = player.getX();
				idleY = player.getY();
				idleZ = player.getZ();
				// idles switched off on this client: never shown (cut at their first frame, which is the rest pose)
				// ... and none while reading the Elementalist's tome (held style, 5.82.0): the hand keeps the book in front of the eyes
				if (gestureKind == BendingAnimPacket.GESTURE_IDLE && (!com.toast.aurapoints.config.AuraClientConfig.SHOW_IDLE_ANIMATIONS.get()
						|| ElementTome.heldStyle() && (ElementTome.inArm(player, true) || ElementTome.inArm(player, false)))) {
					gestureFadeT = 0f;
					gestureTick = Integer.MAX_VALUE / 2;
				}
			} else {
				gestureTick++;
			}
			BendingAnimPacket.Idle now = gestureKind == BendingAnimPacket.GESTURE_IDLE ? BendingAnimPacket.Idle.byId(gestureVariant) : null;
			// a pair faces each other with the whole body, not only the head
			if (now != null && now.hold == BendingAnimPacket.Hold.PAIR && gestureTick < now.length) {
				player.yBodyRot += Mth.wrapDegrees(player.yHeadRot - player.yBodyRot) * 0.35f;
			}
			// an idle stops the moment its player does anything, fading out from wherever it was
			if (gestureKind == BendingAnimPacket.GESTURE_IDLE && gestureTick > 0 && gestureTick < Integer.MAX_VALUE / 2 && idleInterrupted()) {
				gestureFadeT = gestureTick;
				gestureTick = Integer.MAX_VALUE / 2;
			}
			if (gestureTick >= Gestures.length(gestureKind, gestureVariant)) {
				gestureTick = -1;
				ClientAuraState.endGesture(player.getId());
				state = state();
				if (state == BendingAnimPacket.NONE) fading = BendingAnimPacket.GESTURE;
			}
		} else {
			gestureTick = -1;
		}

		if (state == BendingAnimPacket.THROW) {
			if (throwTick < 0) {
				throwTick = 0;
				fromSide = side;
				fromRaise = raise;
			} else {
				throwTick++;
			}
			if (throwTick >= THROW_TICKS) {
				// thrown: done with this pose until the next orb
				ClientAuraState.setBendState(player.getId(), BendingAnimPacket.NONE);
				throwTick = -1;
				state = BendingAnimPacket.NONE;
				fading = BendingAnimPacket.THROW;
			}
		} else {
			throwTick = -1;
		}

		heldUntil = state != BendingAnimPacket.NONE ? Long.MAX_VALUE : Math.min(heldUntil, System.currentTimeMillis());
		if (isHeldPose(state)) {
			long[] s = ClientAuraState.bendState(player.getId());
			if (state != lastHeld && s != null) heldSince = s[1];
			if (state == BendingAnimPacket.MJOLNIR_SPIN && lastHeld != BendingAnimPacket.MJOLNIR_SPIN) spinStopX = Float.NaN;
			lastHeld = state;
		} else if (state != BendingAnimPacket.NONE && state != BendingAnimPacket.GESTURE) {
			lastHeld = BendingAnimPacket.NONE; // orb poses, throw, slam
		}

		float targetWeight = state == BendingAnimPacket.NONE ? 0f : 1f;
		weight = approach(weight, targetWeight, state == BendingAnimPacket.NONE ? 0.2f
				: state == BendingAnimPacket.GESTURE ? 1f : 0.35f); // gestures start at once (their keys begin at rest)
		if (state != BendingAnimPacket.NONE || (weight <= 0 && weightO <= 0)) fading = BendingAnimPacket.NONE;
		if (state == BendingAnimPacket.NONE && weight <= 0 && weightO <= 0) lastHeld = BendingAnimPacket.NONE;
		float targetSide = state == BendingAnimPacket.READY_SIDE ? 1f : 0f;
		if (throwTick < 0) side = approach(side, targetSide, 0.2f);
		if (throwTick < 0) raise = approach(raise, state == BendingAnimPacket.AIR_RAISED ? 1f : 0f, 0.2f);
		if (state == BendingAnimPacket.AIR_RAISED) aimArmAt(ClientAuraState.bendState(player.getId()));
		drawn = state;
		blendFrom(before);
	}

	private static final long ORB = 1, THROWN = 2, SLAMMED = 3, HELD = 16, GESTURED = 256;

	/** What the arms are doing now, one number each; 0 = nothing (a pose fading out keeps the number it had). */
	private long source() {
		if (gestureTick >= 0) return GESTURED + gestureSince;
		if (slamTick >= 0) return SLAMMED;
		if (throwTick >= 0) return THROWN;
		return drawn == BendingAnimPacket.NONE ? 0 : isHeldPose(drawn) ? HELD + drawn : ORB;
	}

	/** End of a tick: does what is shown now carry on from the last tick ({@code before}), or must it be blended in? */
	private void blendFrom(BendingAnimation before) {
		if (from != null && ++blendTick >= blendLength) from = null;
		long was = source, now = source();
		if (now == 0) {
			if (was == ORB || was >= HELD && was < GESTURED) return; // it fades out as itself, and may come back as itself
			source = 0;
			if (was == 0 || fading != BendingAnimPacket.NONE || before == null) return; // played to its end
			weight = weightO = 0; // told to stop halfway
		} else {
			source = now;
			if (now == was || before == null || was == ORB && now == THROWN) return; // (a throw takes the orb from where it is)
		}
		float[][] last = before.neutral(1f), next = neutral(0f);
		blendTurns = new float[][]{PoseBlend.turns(last[0], next[0]), PoseBlend.turns(last[1], next[1])};
		boolean near = PoseBlend.near(last[0], next[0]) && PoseBlend.near(last[1], next[1]) && PoseBlend.near(last[2], next[2]);
		float strike = gestureTick >= 0 ? Gestures.firstStrike(gestureKind, gestureVariant) : slamTick >= 0 ? slamDownEnd : Float.POSITIVE_INFINITY;
		blendLength = PoseBlend.length(near, strike);
		blendTick = 0;
		from = before;
	}

	/** {right arm, left arm, body} of a player who looks straight ahead and stands still. */
	private float[][] neutral(float tickDelta) {
		return new float[][]{blended(tickDelta, 3, 0, a -> d -> a.arm(true, d, -HALF_PI, 0, Vec3f.ZERO)), blended(tickDelta, 3, 1, a -> d -> a.arm(false, d, -HALF_PI, 0, Vec3f.ZERO)),
				blended(tickDelta, 6, a -> d -> a.ownBody(d, 1f))};
	}

	/** This animation as it stands, for the move after it to blend from. */
	private BendingAnimation cutOff() {
		try {
			BendingAnimation a = (BendingAnimation) clone();
			a.stillMillis = System.currentTimeMillis();
			a.stillTicks = player.tickCount;
			if (a.blendTick + 1 >= a.blendLength) a.from = null;
			return a;
		} catch (CloneNotSupportedException e) {
			throw new AssertionError(e);
		}
	}

	private long millis() {
		return stillMillis != 0 ? stillMillis : System.currentTimeMillis();
	}

	private float ticks(float tickDelta) {
		return (stillMillis != 0 ? stillTicks : player.tickCount) + tickDelta;
	}

	/** One part of the pose: first of which animation (this one, or the one it blends from), then at which tick delta. */
	private interface Part {
		Channels of(BendingAnimation a);
	}

	private interface Channels {
		float[] at(float tickDelta);
	}

	private float[] blended(float tickDelta, int coasting, Part part) {
		return blended(tickDelta, coasting, -1, part);
	}

	/** {@code part} of this animation, with the move it cut off still in it. {@code arm} = 0 right, 1 left, -1 another part. */
	private float[] blended(float tickDelta, int coasting, int arm, Part part) {
		float[] to = part.of(this).at(tickDelta);
		float t = blendTick + tickDelta;
		if (from == null || t >= blendLength) return to;
		float[] last = from.blended(1f, coasting, arm, part);
		float[] ahead = coasting == 0 ? last : from.blended(1f + PoseBlend.AHEAD, coasting, arm, part);
		return PoseBlend.mix(last, ahead, to, t, blendLength, coasting, arm < 0 ? null : blendTurns[arm]);
	}

	private static float[] floats(Vec3f v) {
		return new float[]{v.getX(), v.getY(), v.getZ()};
	}

	private static Vec3f vec(float[] v) {
		return new Vec3f(v[0], v[1], v[2]);
	}

	/**
	 * Air Bending at full charge: the whole right arm moved down the side (pixels), blended like the pose -
	 * and while throwing from there, back up as the arm swings to the aim.
	 */
	private Vec3f armDrop(float tickDelta, Vec3f value0) {
		float w = Mth.lerp(tickDelta, weightO, weight);
		if (w <= 0) return value0;
		w = w * w * (3 - 2 * w);
		float r;
		if (throwTick >= 0 || fading == BendingAnimPacket.THROW) {
			float p = fading == BendingAnimPacket.THROW ? 1f : Math.min(1f, (throwTick + tickDelta) / THROW_TICKS);
			float out = 1 - (1 - p) * (1 - p) * (1 - p);
			r = fromRaise * (1 - out);
		} else {
			r = Mth.lerp(tickDelta, raiseO, raise);
			r = r * r * (3 - 2 * r);
		}
		if (r <= 0) return value0;
		float k = r * w;
		return new Vec3f(value0.getX() + (raiseShiftX - raiseRight) * k, value0.getY() + (raiseDrop + raiseShiftY) * k,
				value0.getZ() + (raiseShiftZ - raiseForward) * k);
	}

	/** Takes the arm angles and drop sent with AIR_RAISED (out to the side, forward, moved down). */
	private void aimArmAt(long[] s) {
		if (s == null || s.length < 4) return;
		float out = BendingAnimPacket.armAngleRad(s[2]);
		if (Float.isNaN(out)) return;
		float[] arm = BendingAnimPacket.twistedArm(-BendingAnimPacket.armHoldForwardRad(s[3]), out, BendingAnimPacket.armHoldTwistRad(s[3]));
		raiseX = arm[0];
		raiseY = arm[1];
		raiseZ = arm[2];
		raiseShiftX = arm[3];
		raiseShiftY = arm[4];
		raiseShiftZ = arm[5];
		raiseDrop = BendingAnimPacket.armHoldDrop(s[3]);
		raiseForward = BendingAnimPacket.armAngleForward(s[2]);
		raiseRight = BendingAnimPacket.armAngleRight(s[2]);
	}

	private static float approach(float value, float target, float step) {
		return value < target ? Math.min(target, value + step) : Math.max(target, value - step);
	}

	@Override
	public boolean isActive() {
		return weight > 0 || weightO > 0 || from != null || state() != BendingAnimPacket.NONE;
	}

	@Override
	public void setupAnim(float tickDelta) {
	}

	/** Animations switched off in the client config: the pose keeps being tracked, just never shown. */
	private static boolean shown() {
		return com.toast.aurapoints.config.AuraClientConfig.ANIMATIONS.get() != com.toast.aurapoints.config.AuraClientConfig.AnimationMode.OFF;
	}

	@Override
	public Vec3f get3DTransform(String part, TransformType type, float tickDelta, Vec3f value0) {
		if (!shown()) return value0;
		float[] body = bodyOn() ? bodyPose(tickDelta) : null;
		switch (part) {
			// the whole body leans, turns and sinks about the hips (the renderer's "body" transform)
			case "body" -> {
				if (body == null) return value0;
				if (type == TransformType.ROTATION) return new Vec3f(value0.getX() - body[0], value0.getY() + body[1], value0.getZ() + body[2]);
				// legs swung out of plumb reach less far down: sink by exactly that, so the feet stay on the ground
				// (a quarter of the authored crouch on top - stiff block legs can't bend at the knee)
				if (type == TransformType.POSITION) return new Vec3f(value0.getX(), value0.getY() - blended(tickDelta, 0, a -> d -> new float[]{a.sink(body, d)})[0], value0.getZ());
				return value0;
			}
			// the head turns back against it, so it keeps looking where the player looks (or where an idle has it look)
			case "head" -> {
				if (type != TransformType.ROTATION) return value0;
				Vec3f look = vec(blended(tickDelta, 3, a -> d -> floats(a.gestureHead(d, value0))));
				if (body == null) return look;
				return new Vec3f(look.getX() - body[0], look.getY() + body[1], look.getZ() - body[2]);
			}
			case "rightLeg", "leftLeg" -> {
				if (body == null || type != TransformType.ROTATION) return value0;
				return vec(blended(tickDelta, 0, a -> d -> a.leg(part.equals("rightLeg"), d, body, value0)));
			}
			case "rightItem", "leftItem" -> {
				boolean rightItem = part.equals("rightItem");
				return vec(blended(tickDelta, 0, a -> d -> {
					Vec3f v = a.gestureItem(rightItem, type, d, value0);
					// (an item that was spinning comes back the short way)
					return a == this || type != TransformType.ROTATION ? floats(v) : new float[]{value0.getX() + PoseBlend.wrap(v.getX() - value0.getX()),
							value0.getY() + PoseBlend.wrap(v.getY() - value0.getY()), value0.getZ() + PoseBlend.wrap(v.getZ() - value0.getZ())};
				}));
			}
			default -> {
			}
		}
		if (type == TransformType.POSITION && part.equals("rightArm")) return vec(blended(tickDelta, 0, a -> d -> floats(a.armDrop(d, value0))));
		if (type != TransformType.ROTATION) return value0;
		boolean right = part.equals("rightArm");
		if (!right && !part.equals("leftArm")) return value0;
		if (weight <= 0 && weightO <= 0 && from == null) return value0;

		// a leaning or turned body takes the arms with it: aim against it, so throws still go at the crosshair
		float aimX = -HALF_PI + player.getViewXRot(tickDelta) * Mth.DEG_TO_RAD - (body == null ? 0 : body[0]);
		float headYaw = Mth.wrapDegrees(Mth.rotLerp(tickDelta, player.yHeadRotO, player.yHeadRot)
				- Mth.rotLerp(tickDelta, player.yBodyRotO, player.yBodyRot)) * Mth.DEG_TO_RAD + (body == null ? 0 : body[1]);
		return vec(blended(tickDelta, 3, right ? 0 : 1, a -> d -> a.arm(right, d, aimX, headYaw, value0)));
	}

	/** How far (blocks) this body's stance lowers the player. */
	private float sink(float[] body, float tickDelta) {
		return player.onGround() && heldShown() != BendingAnimPacket.MJOLNIR_FLY ? feetDrop(body, gestureLegs(tickDelta)) + 0.25f * body[3] : 0f;
	}

	/** The legs turn back against the lean, so it bends at the hips instead of tipping the whole player over. */
	private float[] leg(boolean rightLeg, float tickDelta, float[] body, Vec3f value0) {
		float tx = rightLeg ? -body[4] * 0.8f : body[4] * 0.6f;
		float tz = rightLeg ? body[5] : -body[5];
		// in the air (gliding, diving, flying with Mjölnir) the legs stay in line with the body
		// (Mjölnir flight too, touching the ground or not: the legs must not snap at take-off and landing)
		float hip = player.onGround() && heldShown() != BendingAnimPacket.MJOLNIR_FLY ? body[0] : 0f;
		float ly = Mth.lerp(body[6], value0.getY(), 0f), lz = Mth.lerp(body[6], value0.getZ(), tz);
		if (idling()) {
			// an idle turns and tips the hips over feet that stay put, and may lift a knee or cross the right leg
			ly += body[1];
			lz -= body[2];
			Vec3f lift = gestureLegs(tickDelta);
			if (lift != null) {
				tx -= rightLeg ? lift.getX() : lift.getY();
				if (rightLeg) lz -= lift.getZ();
			}
		}
		return new float[]{Mth.lerp(body[6], value0.getX(), tx) - hip, ly, lz};
	}

	/** One arm of this animation alone, without the blend from the one before. */
	private float[] arm(boolean right, float tickDelta, float aimX, float headYaw, Vec3f value0) {
		return floats(armPose(right, tickDelta, aimX, headYaw, value0));
	}

	private Vec3f armPose(boolean right, float tickDelta, float aimX, float headYaw, Vec3f value0) {
		float w = Mth.lerp(tickDelta, weightO, weight);
		if (w <= 0) return value0;
		w = w * w * (3 - 2 * w); // smoothstep

		float time = ticks(tickDelta);

		float x, y, z;
		// the Mage's staff in the other arm (off-hand, or a left-handed main hand): its moves mirrored onto that arm
		boolean mirror = mageMirrored();
		if (mirror) {
			right = !right;
			headYaw = -headYaw;
		}
		if (gestureTick >= 0 || fading == BendingAnimPacket.GESTURE) {
			float t = fading == BendingAnimPacket.GESTURE ? gestureFadeT : gestureTick + tickDelta;
			Vec3f g = Gestures.pose(gestureKind, gestureVariant, right, t, aimX, headYaw, value0);
			if (mirror) g = new Vec3f(g.getX(), -g.getY(), -g.getZ());
			return new Vec3f(Mth.lerp(w, value0.getX(), g.getX()), Mth.lerp(w, value0.getY(), g.getY()), Mth.lerp(w, value0.getZ(), g.getZ()));
		}
		if (slamTick >= 0 || fading == BendingAnimPacket.SLAM) {
			// Inferno Slam: both arms swing up over the head, then crash down in front of the body
			float t = fading == BendingAnimPacket.SLAM ? slamHoldEnd + SLAM_RETURN : slamTick + tickDelta;
			float side = right ? 1f : -1f;
			float up = -2.9f, down = -0.45f;
			if (t < slamUpEnd) {
				float e = t / slamUpEnd;
				e = 1 - (1 - e) * (1 - e); // ease out: quick lift, slowing at the top
				x = Mth.lerp(e, value0.getX(), up);
				z = side * 0.3f * e;
			} else if (t < slamDownEnd) {
				float e = (t - slamUpEnd) / (slamDownEnd - slamUpEnd);
				e = e * e; // ease in: gathers speed into the ground
				x = Mth.lerp(e, up, down);
				z = side * Mth.lerp(e, 0.3f, 0.12f);
			} else {
				// the impact: a small recoil, down on the ground through the stun, then back to rest
				float after = t - slamDownEnd;
				float back = Math.max(0f, Math.min(1f, (t - slamHoldEnd) / SLAM_RETURN));
				back = back * back * (3 - 2 * back);
				x = Mth.lerp(back, down - 0.15f * Mth.sin(Math.min(1f, after / 3f) * (float) Math.PI), value0.getX());
				z = Mth.lerp(back, side * 0.12f, value0.getZ());
			}
			y = 0;
			return new Vec3f(Mth.lerp(w, value0.getX(), x), Mth.lerp(w, value0.getY(), y), Mth.lerp(w, value0.getZ(), z));
		}
		byte now = drawn;
		byte held = heldShown();
		if (held != BendingAnimPacket.NONE && throwTick < 0) {
			float side = right ? 1f : -1f;
			if (held == BendingAnimPacket.VIPER_STEER) {
				// Verdant Viper: the right hand stretched out a little below the aim, guiding the snake with small
				// weaving motions; the left hangs out a little for balance
				if (right) {
					x = aimX + 0.25f + 0.04f * Mth.sin(time * 0.21f);
					y = headYaw + 0.06f * Mth.sin(time * 0.13f);
					z = 0.05f;
				} else {
					x = 0.1f;
					y = 0;
					z = -0.2f;
				}
			} else if (held == BendingAnimPacket.WAND_POINT) {
				// Mage (5.72.5): the STAFF aimed at the target, crystal leading (an arm at angle a holds the staff at a + 90
				// degrees), crackling a little; the other hand reaches across and grips the shaft further up. Mage.aimedTip is the
				// same geometry on the server, so the bolt leaves the drawn crystal.
				float staffAim = HALF_PI - com.toast.aurapoints.ability.Mage.STAFF_AIM_TILT;
				float quiver = 0.008f * Mth.sin(time * 3.3f);
				if (right) {
					x = aimX + staffAim + quiver;
					y = headYaw;
					z = 0.05f;
				} else {
					// lower than the staff arm: a straight arm can't reach a staff held at the hip, so the hand rests on the shaft just
					// ahead of the grip (higher up the shaft the more the staff tips up)
					x = aimX + staffAim - 0.35f - 0.3f * com.toast.aurapoints.ability.Mage.STAFF_AIM_TILT;
					y = headYaw + 0.45f;
					z = 0;
				}
			} else if (held == BendingAnimPacket.WAND_RAISE) {
				// Mage's Arcane Orb: the wand raised a little above the aim, crystal up, the orb forming over it; the left
				// palm open beneath, feeding it, both trembling more as it grows
				float secs = (millis() - heldSince) / 1000f;
				float tremble = heldShake() * Math.min(0.04f, 0.01f + 0.01f * secs) * Mth.sin(time * 2.4f + side);
				if (right) {
					x = aimX - 0.7f + tremble;
					y = headYaw - 0.05f;
					z = 0.04f;
				} else {
					x = aimX + 0.35f - tremble;
					y = headYaw + 0.55f;
					z = 0;
				}
			} else if (held == BendingAnimPacket.PRISM_AIM) {
				// Prism Beam: the right arm stretched out at the aim, quivering with the beam; the left hand grips its forearm
				float quiver = 0.012f * Mth.sin(time * 4.1f);
				if (right) {
					x = aimX + quiver;
					y = headYaw;
					z = 0.02f;
				} else {
					x = aimX + 0.3f;
					y = headYaw + 0.6f;
					z = 0;
				}
			} else if (held == BendingAnimPacket.BOULDER_HOLD) {
				// Boulder Toss: both arms straight up under the rock, straining a little with its weight
				float secs = (millis() - heldSince) / 1000f;
				float strain = heldShake() * Math.min(0.05f, 0.015f + 0.012f * secs) * Mth.sin(time * 1.7f + side);
				x = -2.95f + strain;
				y = 0;
				z = side * 0.32f;
			} else if (held == BendingAnimPacket.BUBBLE_HOLD) {
				// arms stretched out holding the bubble, trembling harder the longer it is held
				float secs = (millis() - heldSince) / 1000f;
				float amp = Math.min(0.25f, 0.03f + 0.02f * secs);
				x = -1.4f + amp * Mth.sin(time * 2.3f + side);
				y = side * 0.4f;
				z = side * (1.1f + amp * 0.6f * Mth.sin(time * 1.9f));
			} else if (held == BendingAnimPacket.ICE_AIM) {
				// Ice Spike: the right hand drawn back over the shoulder like a javelin, the left pointing at the aim
				float secs = (millis() - heldSince) / 1000f;
				float tremble = heldShake() * Math.min(0.05f, 0.02f * secs) * Mth.sin(time * 2.1f);
				if (right) {
					x = -2.75f + tremble;
					y = 0.25f;
					z = 0.3f;
				} else {
					x = aimX + 0.1f;
					y = headYaw + 0.15f;
					z = 0.05f;
				}
			} else if (held == BendingAnimPacket.MJOLNIR_FLY) {
				// Mjölnir flight: hammer arm straight at the aim, the other swept back along the body
				if (right) {
					x = aimX;
					y = headYaw;
					z = 0;
				} else {
					x = 0.45f;
					y = 0;
					z = -0.2f;
				}
			} else if (held == BendingAnimPacket.MJOLNIR_SPIN) {
				// Mjölnir: the right arm swung round and round at the side (same angle as the server's sparks), the left out for balance
				float secs = (millis() - heldSince) / 1000f;
				if (right) {
					if (now == BendingAnimPacket.MJOLNIR_SPIN || Float.isNaN(spinStopX)) {
						double a = com.toast.aurapoints.ability.Mjolnir.spinAngle(secs + tickDelta / 20.0);
						spinStopX = (float) Mth.wrapDegrees(Math.toDegrees(-(Math.PI / 2) - a)) * Mth.DEG_TO_RAD;
					}
					// let go: no more turning - the arm just lowers from where the hammer stopped
					x = spinStopX;
					y = 0;
					z = 0.3f;
				} else {
					x = -0.35f;
					y = 0;
					z = -0.35f;
				}
			} else if (held == BendingAnimPacket.CHIDORI_HOLD) {
				// Chidori: the right hand held low and out at the side, buzzing; the left reaches across to grip its wrist
				float secs = (millis() - heldSince) / 1000f;
				float buzz = Math.min(0.06f, 0.03f + 0.02f * secs) * Mth.sin(time * 3.7f);
				if (right) {
					x = -0.45f + buzz;
					y = 0.1f;
					z = 0.35f + buzz * 0.5f;
				} else {
					x = -0.95f;
					y = 0.7f;
					z = 0.05f;
				}
			} else if (held == BendingAnimPacket.GLIDE) {
				// Featherfall: arms spread like wings, swaying gently
				x = -0.25f + 0.06f * Mth.sin(time * 0.15f);
				y = 0;
				z = side * (1.35f + 0.08f * Mth.sin(time * 0.15f + side));
			} else {
				// Dash Dive: arms straight up while plunging
				x = -3.0f;
				y = 0;
				z = side * 0.15f;
			}
			float hw = w * heldBlend();
			if (mirror) {
				y = -y;
				z = -z;
			}
			return new Vec3f(Mth.lerp(hw, value0.getX(), x), Mth.lerp(hw, value0.getY(), y), Mth.lerp(hw, value0.getZ(), z));
		}
		if (throwTick >= 0 || fading == BendingAnimPacket.THROW) {
			// thrust: from where the flame was to straight at the aim, reaching a bit past it, then settling
			float p = fading == BendingAnimPacket.THROW ? 1f : Math.min(1f, (throwTick + tickDelta) / THROW_TICKS);
			float out = 1 - (1 - p) * (1 - p) * (1 - p); // ease out
			float punch = Mth.sin(p * (float) Math.PI);
			if (right) {
				// from the side hold, the raised Air Bending hold (an overhead hurl), or the front
				float startX = Mth.lerp(fromRaise, Mth.lerp(fromSide, aimX, HOLD_X), raiseX);
				float startY = Mth.lerp(fromRaise, Mth.lerp(fromSide, headYaw - REACH_IN, HOLD_Y), raiseY);
				float startZ = Mth.lerp(fromRaise, HOLD_Z * fromSide, raiseZ);
				x = Mth.lerp(out, startX, aimX) - 0.25f * punch;
				y = Mth.lerp(out, startY, headYaw) - 0.15f * punch;
				z = Mth.lerp(out, startZ, 0);
			} else {
				// the left arm swings back for balance
				x = -0.3f + 0.5f * punch;
				y = 0.3f;
				z = -0.15f;
			}
		} else {
			float s = Mth.lerp(tickDelta, sideO, side);
			// both arms reach for the flame in front, with a faint tremble while it charges
			float tremble = heldShake() * 0.035f * Mth.sin(time * 1.7f);
			if (right) {
				x = Mth.lerp(s, aimX + tremble, HOLD_X);
				y = Mth.lerp(s, headYaw - REACH_IN, HOLD_Y);
				z = Mth.lerp(s, 0, HOLD_Z);
			} else {
				// once the flame is at the side, the left arm goes back to its normal swing
				float reachX = aimX - tremble, reachY = headYaw + REACH_IN;
				x = Mth.lerp(s, reachX, value0.getX());
				y = Mth.lerp(s, reachY, value0.getY());
				z = Mth.lerp(s, 0, value0.getZ());
			}
			float r = Mth.lerp(tickDelta, raiseO, raise);
			if (r > 0) {
				// Air Bending at full charge: the right arm out to the side with the wind charge on the hand
				// (held still, so it stays where the server places the charge); the left arm sways a little
				r = r * r * (3 - 2 * r);
				float sway = 0.03f * Mth.sin(time * 0.12f);
				float rx = right ? raiseX : RAISE_LEFT_X + sway;
				float ry = right ? raiseY : 0f;
				float rz = right ? raiseZ : RAISE_LEFT_Z;
				x = Mth.lerp(r, x, rx);
				y = Mth.lerp(r, y, ry);
				z = Mth.lerp(r, z, rz);
			}
		}
		return new Vec3f(
				Mth.lerp(w, value0.getX(), x),
				Mth.lerp(w, value0.getY(), y),
				Mth.lerp(w, value0.getZ(), z));
	}

	/**
	 * Did this player do anything that ends an idle: move off the spot it began on, swing, get hurt, use an
	 * item, crouch, leave the ground? (Measured from the start spot - this runs before the tick's movement.)
	 */
	private boolean idleInterrupted() {
		double dx = player.getX() - idleX, dz = player.getZ() - idleZ;
		return dx * dx + dz * dz > 0.01 || Math.abs(player.getY() - idleY) > 0.2 || player.swinging || player.hurtTime > 0
				|| player.isUsingItem() || player.isCrouching() || !player.onGround();
	}

	/** The head during a gesture that has head keys (idles), blended in like the arms; {@code look} otherwise. */
	private Vec3f gestureHead(float tickDelta, Vec3f look) {
		if (gestureTick < 0 && fading != BendingAnimPacket.GESTURE) return look;
		float w = Mth.lerp(tickDelta, weightO, weight);
		if (w <= 0) return look;
		w = w * w * (3 - 2 * w);
		float t = fading == BendingAnimPacket.GESTURE ? gestureFadeT : gestureTick + tickDelta;
		boolean mirror = gestureKind == BendingAnimPacket.GESTURE_IDLE && mageMirrored();
		Vec3f h = Gestures.head(gestureKind, gestureVariant, t, mirror ? new Vec3f(look.getX(), -look.getY(), -look.getZ()) : look);
		if (h == null) return look;
		if (mirror) h = new Vec3f(h.getX(), -h.getY(), -h.getZ());
		return new Vec3f(Mth.lerp(w, look.getX(), Mth.clamp(h.getX(), -1.4f, 1.4f)), Mth.lerp(w, look.getY(), h.getY()), Mth.lerp(w, look.getZ(), h.getZ()));
	}

	/** An idle is playing or fading out. */
	private boolean idling() {
		return gestureKind == BendingAnimPacket.GESTURE_IDLE && (gestureTick >= 0 || fading == BendingAnimPacket.GESTURE);
	}

	private float gestureTime(float tickDelta) {
		return fading == BendingAnimPacket.GESTURE ? gestureFadeT : gestureTick + tickDelta;
	}

	private float blend(float tickDelta) {
		float w = Mth.lerp(tickDelta, weightO, weight);
		return w * w * (3 - 2 * w);
	}

	/** The legs of an idle that lifts them: {right knee up, left knee up, right leg inward}, or null. */
	private Vec3f gestureLegs(float tickDelta) {
		if (!idling()) return null;
		IdleGestures.Clip clip = IdleGestures.clip(gestureVariant);
		if (clip == null || clip.legs() == null) return null;
		Vec3f v = Gestures.track(clip.legs(), gestureTime(tickDelta));
		float w = blend(tickDelta);
		return new Vec3f(v.getX() * w, v.getY() * w, v.getZ() * w);
	}

	/**
	 * The held items during an idle: one that needs empty hands puts them away (they shrink into the hand and come back at
	 * its end), one that plays with the staff or the weapon turns and throws the one in the main hand.
	 */
	private Vec3f gestureItem(boolean rightItem, TransformType type, float tickDelta, Vec3f value0) {
		if (!idling()) return value0;
		BendingAnimPacket.Idle idle = BendingAnimPacket.Idle.byId(gestureVariant);
		IdleGestures.Clip clip = IdleGestures.clip(gestureVariant);
		if (clip == null) return value0;
		float t = gestureTime(tickDelta), w = blend(tickDelta);
		if (idle.hold == BendingAnimPacket.Hold.HANDS || idle.hold == BendingAnimPacket.Hold.PAIR) {
			if (type != TransformType.SCALE) return value0;
			float out = Mth.clamp(Math.min(t / 5f, (idle.length - t) / 5f), 0f, 1f) * w;
			float k = Math.max(0.001f, 1f - out * out * (3 - 2 * out));
			return new Vec3f(value0.getX() * k, value0.getY() * k, value0.getZ() * k);
		}
		boolean mainRight = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
		if (rightItem != mainRight) return value0;
		Gestures.Key[] keys = type == TransformType.POSITION ? clip.itemPos() : type == TransformType.ROTATION ? clip.itemRot() : null;
		if (keys == null) return value0;
		Vec3f v = Gestures.track(keys, t);
		// whole turns don't count while fading out of it, so a cut-short twirl doesn't spin back
		float x = v.getX(), y = v.getY(), z = v.getZ(), side = rightItem ? 1f : -1f;
		if (type == TransformType.ROTATION && w < 1) {
			x = wrap(x);
			y = wrap(y);
			z = wrap(z);
		}
		return type == TransformType.POSITION ? new Vec3f(value0.getX() + side * x * w, value0.getY() + y * w, value0.getZ() + z * w)
				: new Vec3f(value0.getX() + x * w, value0.getY() + side * y * w, value0.getZ() + side * z * w);
	}

	private static float wrap(float a) {
		return Mth.wrapDegrees(a * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
	}

	/** This player's animation layer (null before Player Animator has made it). */
	public static BendingAnimation of(AbstractClientPlayer player) {
		var anim = dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess.getPlayerAssociatedData(player).get(ClientAnimations.BENDING);
		return anim instanceof BendingAnimation b ? b : null;
	}

	/** The gesture playing now: {kind, variant, tick}, or null. */
	public int[] gesture() {
		return gestureTick < 0 || gestureTick >= Integer.MAX_VALUE / 2 ? null : new int[]{gestureKind, gestureVariant, gestureTick};
	}

	/** The idle playing now (an Idle ordinal), or -1. */
	public int idleVariant() {
		return gestureKind == BendingAnimPacket.GESTURE_IDLE && gestureTick >= 0 && gestureTick < Integer.MAX_VALUE / 2 ? gestureVariant & 0xFF : -1;
	}

	/** What the idle playing now was sent with (Idle.with): the signs of a rock-paper-scissors, the distance of a fist bump. */
	public int idleExtra() {
		return gestureVariant >> 8;
	}

	/** Ticks into the idle playing now, or -1. */
	public int idleTick() {
		return idleVariant() < 0 ? -1 : gestureTick;
	}

	/** How much higher the feet sit with the legs in this stance (blocks; a leg is 0.75 long), the further leg counting; {@code lift} = gestureLegs. */
	private static float feetDrop(float[] body, Vec3f lift) {
		float right = (float) Math.hypot(body[4] * 0.8f, body[5]), left = (float) Math.hypot(body[4] * 0.6f, body[5]);
		if (lift != null) {
			// a lifted leg stands on nothing: only the other one counts
			right *= 1 - Math.min(1f, Math.abs(lift.getX()) / 0.3f);
			left *= 1 - Math.min(1f, Math.abs(lift.getY()) / 0.3f);
		}
		return 0.75f * (1f - Mth.cos(Math.max(right, left))) * body[6];
	}

	private static boolean isHeldPose(byte state) {
		return state == BendingAnimPacket.BUBBLE_HOLD || state == BendingAnimPacket.GLIDE || state == BendingAnimPacket.DIVE
				|| state == BendingAnimPacket.ICE_AIM || state == BendingAnimPacket.CHIDORI_HOLD || state == BendingAnimPacket.MJOLNIR_SPIN
				|| state == BendingAnimPacket.MJOLNIR_FLY || state == BendingAnimPacket.VIPER_STEER || state == BendingAnimPacket.BOULDER_HOLD
				|| state == BendingAnimPacket.PRISM_AIM || state == BendingAnimPacket.WAND_POINT || state == BendingAnimPacket.WAND_RAISE;
	}

	/** The held pose drawn now: the current one, or the one fading out (NONE if an orb pose or nothing). */
	private byte heldShown() {
		byte now = drawn;
		return isHeldPose(now) ? now : now == BendingAnimPacket.NONE ? lastHeld : BendingAnimPacket.NONE;
	}

	/** A held pose eases in over its first moments (after a gesture it would otherwise snap into place). */
	private float heldBlend() {
		float t = Mth.clamp((Math.min(millis(), heldUntil) - heldSince) / 180f, 0f, 1f);
		return t * t * (3 - 2 * t);
	}

	/**
	 * Whether the rest of the body moves too: the client setting, and never in first person (the camera
	 * would swing with it) or in poses the game already turns the body for (elytra, swimming, sleeping, riding).
	 */
	private boolean bodyOn() {
		return com.toast.aurapoints.config.AuraClientConfig.FULL_BODY.get() && !FirstPersonMode.isFirstPersonPass()
				&& !player.isFallFlying() && !player.isVisuallySwimming() && !player.isSleeping() && !player.isPassenger()
				&& !player.isAutoSpinAttack();
	}

	/**
	 * Mjölnir spin: a near-together stance while standing, handed back to the vanilla leg swing as soon as the
	 * player walks (a constant full plant froze the legs apart, so they slid along splayed sideways).
	 */
	private float[] spinBody(float tickDelta) {
		float walk = Mth.clamp(player.walkAnimation.speed(tickDelta) / 0.4f, 0f, 1f);
		float moving = walk * walk * (3 - 2 * walk);
		return new float[]{-0.05f, 0, 0, 0, 0, 0.05f, 1f - moving};
	}

	/**
	 * Mjölnir flight: the body lies along the aim like Superman - level aim = horizontal, aiming down tips it head
	 * first, aiming up brings it upright - banking a little into turns. The legs trail in line with it.
	 */
	private float[] flyBody(float tickDelta, float view) {
		float pitch = player.getViewXRot(view) * Mth.DEG_TO_RAD;
		float lean = Mth.clamp(HALF_PI + pitch, 0.25f, 2.9f);
		float tilt = Mth.lerp(tickDelta, bankO, bank);
		return new float[]{lean, 0, tilt, 0, 0, 0.05f, 1};
	}

	/**
	 * True while a Mage move (wand poses, GESTURE_MAGE) plays and the staff is in the LEFT arm: the off-hand of a right-handed
	 * player, or the main hand of a left-handed one. Those moves are keyed for the right arm, so they get mirrored.
	 */
	private boolean mageMirrored() {
		if (idling()) {
			BendingAnimPacket.Idle idle = BendingAnimPacket.Idle.byId(gestureVariant);
			return idle != null && (idle.hold == BendingAnimPacket.Hold.WEAPON || idle.hold == BendingAnimPacket.Hold.STAFF)
					&& player.getMainArm() != net.minecraft.world.entity.HumanoidArm.RIGHT;
		}
		boolean mageMove = (gestureTick >= 0 || fading == BendingAnimPacket.GESTURE) ? gestureKind == BendingAnimPacket.GESTURE_MAGE
				: heldShown() == BendingAnimPacket.WAND_POINT || heldShown() == BendingAnimPacket.WAND_RAISE;
		if (!mageMove) return false;
		boolean inMain = player.getMainHandItem().getItem() instanceof com.toast.aurapoints.item.ApprenticeStaffItem;
		boolean inOff = player.getOffhandItem().getItem() instanceof com.toast.aurapoints.item.ApprenticeStaffItem;
		if (!inMain && !inOff) return false;
		boolean rightHanded = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
		// the arm that holds it: main hand = the main arm, else the other one
		boolean staffRight = inMain ? rightHanded : !rightHanded;
		return !staffRight;
	}

	/** The body for this frame, or null when it stays as it is. */
	private float[] bodyPose(float tickDelta) {
		if (weight <= 0 && weightO <= 0 && from == null) return null;
		return blended(tickDelta, 6, a -> d -> a.ownBody(d, tickDelta));
	}

	/** The body of this animation alone; {@code view} = the tick delta of the frame, for what follows the player's look and walk. */
	private float[] ownBody(float tickDelta, float view) {
		float[] b = bodyPoseRaw(tickDelta, view);
		// mirrored Mage moves turn and tilt the other way
		if (b != null && mageMirrored()) {
			b = b.clone();
			b[1] = -b[1];
			b[2] = -b[2];
		}
		return b == null ? new float[7] : b;
	}

	/** {lean, twist, tilt, drop, stride, spread, plant} (see Gestures.body), already weighted like the arms; null = as it is. */
	private float[] bodyPoseRaw(float tickDelta, float view) {
		float w = Mth.lerp(tickDelta, weightO, weight);
		if (w <= 0) return null;
		w = w * w * (3 - 2 * w);
		float[] b = null;
		if (gestureTick >= 0 || fading == BendingAnimPacket.GESTURE) {
			float t = fading == BendingAnimPacket.GESTURE ? gestureFadeT : gestureTick + tickDelta;
			b = Gestures.body(gestureKind, gestureVariant, t);
		} else if (slamTick >= 0 || fading == BendingAnimPacket.SLAM) {
			// Inferno Slam: rearing back as the arms go up, then bent over the impact, feet wide
			float t = fading == BendingAnimPacket.SLAM ? slamHoldEnd + SLAM_RETURN : slamTick + tickDelta;
			float lean, drop, spread;
			if (t < slamUpEnd) {
				float e = t / slamUpEnd;
				lean = -0.2f * e;
				drop = 0;
				spread = 0.2f * e;
			} else if (t < slamDownEnd) {
				float e = (t - slamUpEnd) / (slamDownEnd - slamUpEnd);
				e = e * e;
				lean = Mth.lerp(e, -0.2f, 0.45f);
				drop = 0.15f * e;
				spread = Mth.lerp(e, 0.2f, 0.38f);
			} else {
				float back = Math.max(0f, Math.min(1f, (t - slamHoldEnd) / SLAM_RETURN));
				back = back * back * (3 - 2 * back);
				lean = 0.45f * (1 - back);
				drop = 0.15f * (1 - back);
				spread = 0.38f * (1 - back);
			}
			b = new float[]{lean, 0, 0, drop, 0, spread, spread > 0.01f ? 1 : 0};
		} else {
			byte held = heldShown();
			if (held != BendingAnimPacket.NONE && throwTick < 0) {
				b = switch (held) {
					case BendingAnimPacket.BUBBLE_HOLD -> new float[]{-0.06f, 0, 0, 0.03f, 0, 0.28f, 1};
					case BendingAnimPacket.GLIDE -> new float[]{0.3f, 0, 0, 0, 0, 0.12f, 1};
					case BendingAnimPacket.DIVE -> new float[]{0.6f, 0, 0, 0, 0, 0.05f, 1};
					case BendingAnimPacket.ICE_AIM -> new float[]{-0.05f, -0.35f, 0, 0, -0.3f, 0, 1};
					case BendingAnimPacket.CHIDORI_HOLD -> new float[]{0.25f, 0, 0, 0.08f, 0.35f, 0, 1};
					case BendingAnimPacket.MJOLNIR_SPIN -> spinBody(view);
					case BendingAnimPacket.MJOLNIR_FLY -> flyBody(tickDelta, view);
					case BendingAnimPacket.VIPER_STEER -> new float[]{0.12f, 0.1f, 0, 0, 0.25f, 0, 1};
					case BendingAnimPacket.BOULDER_HOLD -> new float[]{-0.08f, 0, 0, 0.05f, 0, 0.32f, 1};
					case BendingAnimPacket.PRISM_AIM -> new float[]{0.08f, 0.15f, 0, 0.03f, 0.3f, 0, 1};
					case BendingAnimPacket.WAND_POINT -> new float[]{0.05f, 0.12f, 0, 0, 0.25f, 0, 1};
					case BendingAnimPacket.WAND_RAISE -> new float[]{-0.06f, 0.1f, 0, 0.02f, 0.2f, 0.05f, 1};
					default -> null;
				};
				if (b != null) {
					float hb = heldBlend();
					for (int i = 0; i < b.length; i++) b[i] *= hb;
				}
			} else if (throwTick >= 0 || fading == BendingAnimPacket.THROW) {
				// the orb is thrown from the hips: turned back, then through
				float p = fading == BendingAnimPacket.THROW ? 1f : Math.min(1f, (throwTick + tickDelta) / THROW_TICKS);
				float out = 1 - (1 - p) * (1 - p) * (1 - p);
				float punch = Mth.sin(p * (float) Math.PI);
				b = new float[]{0.12f * punch, Mth.lerp(out, -0.2f, 0.3f), 0, 0.02f * punch, 0.3f * out, 0, out};
			} else {
				byte now = drawn;
				if (now == BendingAnimPacket.CHARGING || now == BendingAnimPacket.READY || now == BendingAnimPacket.READY_SIDE
						|| now == BendingAnimPacket.AIR_RAISED) {
					// holding an orb: feet nearly together, turned toward the flame at the side, slowly shifting weight
					// from foot to foot; only half planted, so the legs still swing when walking
					float sd = Mth.lerp(tickDelta, sideO, side);
					float shift = 0.08f * Mth.sin(ticks(tickDelta) * 0.12f);
					b = new float[]{0.05f, -0.15f * sd, 0, 0, shift, now == BendingAnimPacket.AIR_RAISED ? 0.05f : 0.04f, 0.5f};
				}
			}
		}
		if (b == null) return null;
		float[] out = b.clone();
		for (int i = 0; i < out.length; i++) out[i] *= w;
		return out;
	}

	/**
	 * First person: show the animated arms themselves (the held items step aside meanwhile) - except
	 * while gliding or diving, which last long and whose arms would be out of view anyway.
	 */
	@Override
	public FirstPersonMode getFirstPersonMode(float tickDelta) {
		// the client config can keep your own first-person hand normal (or switch everything off)
		if (com.toast.aurapoints.config.AuraClientConfig.ANIMATIONS.get() != com.toast.aurapoints.config.AuraClientConfig.AnimationMode.ALL) {
			return FirstPersonMode.NONE;
		}
		// your own idles in first person: a client setting
		if (gestureKind == BendingAnimPacket.GESTURE_IDLE && (gestureTick >= 0 || fading == BendingAnimPacket.GESTURE)
				&& !com.toast.aurapoints.config.AuraClientConfig.IDLE_FIRST_PERSON.get()) {
			return FirstPersonMode.NONE;
		}
		// a gesture played to its end is at rest: nothing left to show but the walking swing, and at speed (flung by Gravity) that throws the arms into the view
		if (fading == BendingAnimPacket.GESTURE && gestureFadeT >= 1000f && from == null) return FirstPersonMode.NONE;
		byte now = drawn;
		boolean longPose = now == BendingAnimPacket.GLIDE || now == BendingAnimPacket.DIVE
				|| (now == BendingAnimPacket.NONE && (lastHeld == BendingAnimPacket.GLIDE || lastHeld == BendingAnimPacket.DIVE));
		return (weight > 0.05f || from != null) && !longPose ? FirstPersonMode.THIRD_PERSON_MODEL : FirstPersonMode.NONE;
	}

	@Override
	public FirstPersonConfiguration getFirstPersonConfiguration(float tickDelta) {
		// the Elementalist's tome stays in its hand (5.82.0): its pages keep flapping through the roll and the casts
		// Redstone's fist, Gravity's pointing hand: only the arm that does it, the other one would hang in the picture
		boolean oneArm = gestureTick >= 0 && gestureKind == BendingAnimPacket.GESTURE_REDSTONE
				&& (gestureVariant == BendingAnimPacket.REDSTONE_FIST || gestureVariant == BendingAnimPacket.REDSTONE_STICKY)
				|| gestureTick >= 0 && gestureKind == BendingAnimPacket.GESTURE_GRAVITY && (gestureVariant == BendingAnimPacket.GRAVITY_SHIFT || gestureVariant == BendingAnimPacket.GRAVITY_WRONG
				|| gestureVariant == BendingAnimPacket.GRAVITY_RETURN || gestureVariant == BendingAnimPacket.GRAVITY_FLYBY);
		return new FirstPersonConfiguration(true, !oneArm, ElementTome.inArm(player, true), ElementTome.inArm(player, false));
	}

	/** 1 = arms tremble while holding a charge, 0 = they hold still (client option heldShake). */
	private static float heldShake() {
		return com.toast.aurapoints.config.AuraClientConfig.HELD_SHAKE.get() ? 1f : 0f;
	}
}
