package com.toast.aurapoints.client;

import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * CLIENT ONLY. The skating body, worked out from a {@link Skating.Rider}. The numbers are the ones drawn and approved in
 * Blockbench (~/blockbench-models/aurapoints/next_auras/player_scene.py), in that scene's terms: degrees, the player faces -z,
 * their right side is +x, y is up, a rotation is Rz * Ry * Rx. {@link #solve} turns them into what the player model wants.
 */
final class SkatingPose {

	/** How far the blade lifts the sole off the ground, in model pixels. */
	static final float BLADE = 2.85f;
	/** Seconds of the spin jump: off the ground, arms open again, blade back on the ice, over. */
	static final float TAKE_OFF = 0.42f, OPEN_UP = 1.15f, TOUCH_DOWN = 1.3f, OVER = 2.2f;

	/** Channels, three numbers each: whole body, its shift in pixels, upper body, legs, skates, arms (R = right). */
	private static final int BODY = 0, POS = 3, UPPER = 6, LEG_R = 9, LEG_L = 12, SKATE_R = 15, SKATE_L = 18, ARM_R = 21, ARM_L = 24, N = 27;

	private static float[] p(float bx, float by, float bz, float py, float ux, float uy, float lrx, float lrz, float llx, float llz, float srx, float slx,
							 float arx, float ary, float arz, float alx, float aly, float alz) {
		return new float[]{bx, by, bz, 0, py, 0, ux, uy, 0, lrx, 0, lrz, llx, 0, llz, srx, 0, 0, slx, 0, 0, arx, ary, arz, alx, aly, alz};
	}

	private static final float[] TIMES = {0, 0.3f, 0.46f, 0.62f, OPEN_UP, 1.28f, 1.46f, 1.86f, OVER};
	private static final float[] TUCK = p(0, 0, 5, 0, 2, 0, 15, -8, -11, 5, -22, -26, 76, 52, 0, 58, -52, 0);
	private static final float[] REST = p(0, 0, 0, 0, -20, 0, 4, 2, -4, -2, 0, 0, 24, 0, 16, 24, 0, -16);
	private static final float[][] SPIN = {REST,
			p(0, 0, 0, -1.2f, -34, 16, 30, 2, -30, -4, -14, 14, -45, 0, 32, -30, 0, -50),
			p(0, 0, 0, 0, -8, 0, 32, 2, -12, -2, -10, -24, 110, 0, 30, 110, 0, -30),
			TUCK, TUCK,
			p(0, 0, 0, 0, -12, 0, 6, 0, -20, -8, -6, -20, 42, 10, 38, 35, -10, -38),
			p(0, 0, 0, -0.6f, -36, 0, 9, 0, -52, -10, -9, -24, 4, 0, 86, 4, 0, -86),
			p(0, 0, 0, 0, -32, 0, 6, 0, -46, -9, -6, -22, 8, 0, 74, 8, 0, -74), REST};

	/** What the model needs: rotations in radians, model space for the parts; the whole body in the renderer's own space. */
	final Vector3f bodyRot = new Vector3f(), bodyPos = new Vector3f(), torsoRot = new Vector3f(), torsoPos = new Vector3f(), armR = new Vector3f(), armRPos = new Vector3f(),
			armL = new Vector3f(), armLPos = new Vector3f(), legR = new Vector3f(), legL = new Vector3f();
	/** The skates' tilt against the leg, degrees in the scene's terms. */
	float skateR, skateL;
	/** The pose's share (0..1), how far the head turns back against the body, and how much the head follows the spin instead of the look. */
	float weight, headYaw, headRoll, dizzy;
	/** The sideways lean alone, radians: bodyRot has the spin in it, and past half a turn its angles flip over. */
	float lean;

	private static float ease(float t) {
		t = Mth.clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}

	private static void mix(float[] a, float[] b, float t) {
		if (t <= 0) return;
		for (int i = 0; i < N; i++) a[i] = Mth.lerp(t, a[i], b[i]);
	}

	private static float[] spinAt(float t) {
		int i = 0;
		while (i < TIMES.length - 2 && TIMES[i + 1] <= t) i++;
		float[] out = SPIN[i].clone();
		mix(out, SPIN[i + 1], ease((t - TIMES[i]) / (TIMES[i + 1] - TIMES[i])));
		return out;
	}

	/** Each move: {when it is reached, 0..1; the pose}. */
	private static final Object[][] MOVES = {{},
			// Skate Slash: coiled, then the right leg cuts across in front, the arms fly the other way
			{0.24f, p(0, 34, -6, -1.4f, -26, -34, -44, 30, 12, -6, -10, 0, 40, 0, 70, -30, 0, -40), 0.55f, p(0, -46, 10, -0.6f, 10, 40, 62, 46, -14, -8, 18, 0, -34, 0, 62, 66, 0, -52),
					0.8f, p(0, -58, 6, -0.6f, 2, 30, 40, 24, -16, -8, 8, 0, -26, 0, 52, 52, 0, -58)},
			// Hard Stop: both blades across, leaning far back against them
			{0.2f, p(0, 74, -8, -2.4f, -20, -34, 34, 20, -28, -20, 0, 0, 52, 0, 66, 18, 0, -84), 0.75f, p(0, 70, -5, -1.8f, -14, -28, 28, 18, -22, -18, 0, 0, 44, 0, 60, 16, 0, -76)},
			// Spin: on the left blade, the right leg stretched out into everyone's way
			{0.16f, p(0, 0, 0, -1.2f, -30, 16, -10, 34, -12, -4, 0, 0, 30, 0, 70, 30, 0, -70), 0.4f, p(0, 0, -14, 0, -18, 0, 30, 76, 0, -4, 0, 0, 14, 0, 92, 14, 0, -92),
					0.72f, p(0, 0, -12, 0, -16, 0, 26, 70, 0, -4, 0, 0, 14, 0, 88, 14, 0, -88)},
			// Ice Lance: drawn back, then the long lunge behind its tip
			{0.18f, p(0, 0, 0, -1.6f, -12, -40, 20, 6, -36, -6, 0, -14, 20, 0, 26, 60, 0, -20), 0.36f, p(0, 0, 0, -2.6f, -34, 30, -46, 5, 52, -5, -20, 6, 122, -14, 4, -34, 0, -38),
					0.76f, p(0, 0, 0, -2.6f, -36, 32, -48, 5, 54, -5, -20, 6, 126, -14, 4, -38, 0, -42)},
			// Ramp: down into the knees, then up with both arms
			{0.22f, p(0, 0, 0, -3, -52, 0, 40, 6, 30, -6, 0, 0, -40, 0, 14, -40, 0, -14), 0.5f, p(0, 0, 0, 0, 6, 0, -16, 5, 26, -5, -14, 0, 150, 0, 26, 150, 0, -26),
					0.8f, p(0, 0, 0, 0, -8, 0, 10, 5, -14, -5, -8, -14, 80, 0, 56, 80, 0, -56)},
			// Slick: low, the left hand wipes over the ground
			{0.28f, p(0, 0, 8, -2.4f, -46, -34, 34, 8, -20, -12, 0, 0, -24, 0, 50, 62, 0, -76), 0.62f, p(0, 0, -6, -2.6f, -54, 34, 36, 8, -16, -12, 0, 0, -36, 0, 46, 74, 0, 28)},
			// Trail Burst: the fist up, then down on the ice
			{0.3f, p(0, 0, 0, 0.4f, 12, -20, 8, 4, -14, -4, 0, 0, 172, 0, 14, 30, 0, -50), 0.5f, p(0, 0, 0, -3, -56, 22, 44, 10, -34, -10, 0, 0, 66, 0, -6, -34, 0, -48),
					0.8f, p(0, 0, 0, -2.6f, -48, 18, 38, 10, -30, -10, 0, 0, 58, 0, 0, -28, 0, -46)},
			// Ice Wall: both hands low, heaved up in front
			{0.26f, p(0, 0, 0, -3, -56, 0, 40, 10, -26, -10, 0, 0, 56, 0, 14, 56, 0, -14), 0.58f, p(0, 0, 0, 0, 8, 0, 14, 8, -20, -8, 0, 0, 142, 0, 24, 142, 0, -24),
					0.8f, p(0, 0, 0, 0, 5, 0, 12, 8, -18, -8, 0, 0, 128, 0, 30, 128, 0, -30)},
			// Drop In: knees up and arms high for the fall, then deep over the front blade, one hand to the ice
			{0.25f, p(0, 24, 0, 0.6f, -20, -10, 66, 8, 30, -8, -24, 8, 150, 0, 38, 138, 0, -52), 0.42f, p(0, 24, 0, -3.4f, -58, 14, 58, 14, -40, -12, 0, -14, 38, 0, 6, -40, 0, -70),
					0.72f, p(0, 24, 0, -3, -50, 12, 52, 14, -36, -12, 0, -14, 34, 0, 10, -34, 0, -66)}};

	private static float[] moveAt(int move, float t) {
		Object[] keys = MOVES[move];
		int last = keys.length - 2, i = 0;
		while (i < last && (float) keys[i + 2] <= t) i += 2;
		float[] out = ((float[]) keys[i + 1]).clone();
		if (i < last && t > (float) keys[i]) mix(out, (float[]) keys[i + 3], ease((t - (float) keys[i]) / ((float) keys[i + 2] - (float) keys[i])));
		return out;
	}

	private static Matrix3f turn(float x, float y, float z) {
		return new Matrix3f().rotationZYX(z * Mth.DEG_TO_RAD, y * Mth.DEG_TO_RAD, x * Mth.DEG_TO_RAD);
	}

	/** The same rotation seen from model space, which is upside down and mirrored (scale -1, -1, 1). */
	private static Matrix3f model(float x, float y, float z) {
		return turn(-x, -y, z);
	}

	void solve(Skating.Rider r, float partial, float bodyYaw, float time) {
		weight = ease(Mth.lerp(partial, r.weightO, r.weight));
		float bar = Mth.lerp(partial, r.barO, r.bar), push = Mth.lerp(partial, r.pushO, r.push), down = Mth.lerp(partial, r.downO, r.down),
				up = Mth.lerp(partial, r.upO, r.up), turn = Mth.lerp(partial, r.turnO, r.turn), brake = ease(Mth.lerp(partial, r.brakeO, r.brake)),
				air = Mth.lerp(partial, r.airO, r.air), wobble = Mth.lerp(partial, r.wobbleO, r.wobble), phase = Mth.lerp(partial, r.phaseO, r.phase);
		float moving = (float) Mth.clamp(Mth.lerp(partial, r.speedO, r.speed) / (r.params.start() * 0.8), 0, 1);
		push *= moving;
		float k = Mth.sin(Mth.TWO_PI * phase), right = Math.max(0, k), left = Math.max(0, -k), curve = Math.abs(turn);

		// both feet down, gliding along, arms a little out, swaying slowly; standing still = upright on the blades
		float sway = Mth.sin(time * 0.07f + r.id) * 2.5f;
		float[] pose = p(0, 0, sway * 0.4f, 0, -5 * moving - 12 * bar * moving, sway, 5 + 4 * moving, 3, -5 - 4 * moving, -3, 0, 0, 10 + 8 * moving + sway, 0, 15 + 12 * moving, 10 + 8 * moving - sway, 0, -15 - 12 * moving);

		// the stride: longer legs and a deeper lean with speed; downhill small steps, low body and quick wide arms; uphill it leans into the hill
		float legs = (0.62f + 0.38f * bar) * (1 - 0.55f * down) * (1 - 0.2f * up), arms = (0.72f + 0.28f * bar) * (1 + 0.3f * down + 0.2f * up);
		float lean = -(16 + 8 * bar + 20 * down + 9 * up);
		float[] stride = p(0, 0, 4 * k, 0, lean, 7 * k * arms, (-40 * right + 9 * left) * legs + 20 * down, 17 * right * legs + 2 + 5 * down,
				(-40 * left + 9 * right) * legs - 20 * down, -17 * left * legs - 2 - 5 * down, (-14 * right - 3 * left) * legs, (-14 * left - 3 * right) * legs,
				24 + 38 * k * arms + 8 * down, 0, 16 + 8 * down, 24 - 38 * k * arms + 8 * down, 0, -16 - 8 * down);
		stride[POS] = -1.6f * k * legs;
		mix(pose, stride, push);

		// a turn: the whole body leans in and looks into it, the inside hand near the ice, the outside arm out; a tight one crosses the legs over
		float s = Math.signum(turn), cross = ease((curve - 0.4f) / 0.5f), over = cross * (0.55f + 0.45f * Mth.sin(Mth.TWO_PI * phase * 1.5f));
		int out = turn > 0 ? LEG_L : LEG_R, in = turn > 0 ? LEG_R : LEG_L, armIn = turn > 0 ? ARM_R : ARM_L, armOut = turn > 0 ? ARM_L : ARM_R;
		pose[BODY + 2] = pose[BODY + 2] * (1 - curve) - 30 * turn;
		pose[UPPER + 1] = pose[UPPER + 1] * (1 - 0.6f * curve) - 24 * turn;
		pose[UPPER] -= 8 * curve;
		pose[out] = Mth.lerp(cross, pose[out], 16 * over);
		pose[out + 2] = Mth.lerp(cross, pose[out + 2], s * 24 * over);
		pose[in] = Mth.lerp(cross, pose[in], -14 * over);
		pose[in + 2] = Mth.lerp(cross, pose[in + 2], -s * 12 * over);
		pose[armIn] = Mth.lerp(curve, pose[armIn], 14);
		pose[armIn + 2] = Mth.lerp(curve, pose[armIn + 2], s * 26);
		pose[armOut] = Mth.lerp(curve, pose[armOut], 18);
		pose[armOut + 2] = Mth.lerp(curve, pose[armOut + 2], -s * 68);

		// the tuck: folded low over the knees, feet one behind the other, both fists out in front of the chin
		float tuck = ease(Mth.lerp(partial, r.tuckO, r.tuck));
		if (tuck > 0) mix(pose, p(0, 0, pose[BODY + 2] * 0.8f, 0, -62, pose[UPPER + 1] * 0.4f, 34, 5, -30, -5, -34, 30, 128 + sway, 20, 0, 122 - sway, -20, 0), tuck);

		// in the air without a spin: knees a little up, arms out
		if (air > 0) mix(pose, p(0, 0, pose[BODY + 2] * 0.6f, 0, -14, 0, 20, 4, -24, -4, -8, -18, 30, 0, 48, 30, 0, -48), air);
		// a bad landing: the arms windmill until the balance is back
		if (wobble > 0) {
			float w = wobble * wobble, a = time * 0.95f;
			pose[BODY + 2] += 11 * w * Mth.sin(a);
			pose[UPPER] += 9 * w * Mth.cos(a * 0.8f);
			pose[ARM_R] += 60 * w * Mth.sin(a * 1.3f);
			pose[ARM_L] -= 60 * w * Mth.sin(a * 1.3f);
			pose[ARM_R + 2] += 50 * w;
			pose[ARM_L + 2] -= 50 * w;
		}
		// brakes: feet turned across, leaning back against it
		mix(pose, p(0, 62, 0, 0, -8, -16, 15, 9, -13, -11, 0, 0, 34, 0, 52, 26, 0, -58), brake * (1 - air));

		// on the avalanche: sideways and low like on a board, arms out for balance, giving with every lump
		float wave = ease(Mth.lerp(partial, r.waveO, r.wave)) * (1 - air);
		if (wave > 0) {
			float a = 5 * Mth.sin(time * 0.31f + r.id), b = 4 * Mth.sin(time * 0.47f);
			mix(pose, p(b * 0.5f, 58, pose[BODY + 2] * 0.7f + a * 0.4f, -1.6f + 0.2f * b, -24 + b, -34 - 10 * turn, 14, 24 + 0.3f * a, -12, -24 + 0.3f * a, 0, 0, 34 + a, 0, 84 + b, 22 - a, 0, -82 + b), wave);
		}

		// a move (ability/SkateMoves) takes the whole body for a moment
		float move = r.moving(partial), whirl = 0;
		if (move >= 0) {
			mix(pose, moveAt(r.move, move), ease(move / 0.14f) * (1 - ease((move - 0.74f) / 0.26f)));
			if (r.move == Skating.WHIRL) whirl = 720 * (1 - (1 - Math.min(1, move / 0.9f)) * (1 - Math.min(1, move / 0.9f)));
		}

		// the spin jump over all of it, handing back to the skating at its end
		float jump = r.jumpO < 0 || r.jump < 0 ? r.jump : Mth.lerp(partial, r.jumpO, r.jump), spin = 0;
		dizzy = whirl > 0 ? ease(move / 0.15f) * (1 - ease((move - 0.75f) / 0.2f)) : 0;
		spin = whirl;
		if (jump >= 0) {
			float share = ease((jump - TAKE_OFF + 0.04f) / 0.08f) * (1 - ease((jump - 1.86f) / (OVER - 1.86f)));
			mix(pose, spinAt(jump), share);
			spin = whirl + Mth.lerp(partial, r.spinO, r.spin);
			dizzy = ease((jump - 0.46f) / 0.16f) * (1 - ease((jump - OPEN_UP) / 0.2f));
		}

		// the feet follow where they go, not where the model's hips point
		float aside = moving < 0.3f || !r.headed ? 0 : Mth.clamp(Mth.wrapDegrees(r.heading - bodyYaw), -70, 70) * Mth.clamp((moving - 0.3f) / 0.5f, 0, 1) * (1 - dizzy);
		float yaw = pose[BODY + 1] - aside;

		Matrix3f body = new Matrix3f().rotationZ(pose[BODY + 2] * Mth.DEG_TO_RAD).rotateX(17 * brake * (1 - air) * Mth.DEG_TO_RAD)
				.rotateY((yaw + spin) * Mth.DEG_TO_RAD).rotateX(pose[BODY] * Mth.DEG_TO_RAD);
		body.getEulerAnglesZYX(bodyRot).mul(weight);
		// the spin itself isn't blended: half a pose must not mean half a turn
		if (jump >= 0 || whirl > 0) body.getEulerAnglesZYX(bodyRot);
		// tilted about the blades, not about the hips; and never through the ice: stiff legs swung out reach less far down
		float reach = 12 * Math.max(Mth.cos(pose[LEG_R] * Mth.DEG_TO_RAD) * Mth.cos(pose[LEG_R + 2] * Mth.DEG_TO_RAD),
				Mth.cos(pose[LEG_L] * Mth.DEG_TO_RAD) * Mth.cos(pose[LEG_L + 2] * Mth.DEG_TO_RAD));
		float hip = 0.7f + BLADE / 16f;
		Vector3f foot = body.transform(new Vector3f(0, -hip, 0));
		float planted = 1 - 0.7f * air;
		bodyPos.set(pose[POS] / 16f - foot.x * planted, BLADE / 16f + (reach - 12 + pose[POS + 1]) / 16f * planted + (-hip - foot.y) * planted, -foot.z * planted).mul(weight);
		// on the ramp of ice that lies over the steps
		bodyPos.y += Mth.lerp(partial, r.rampO, r.ramp) + Mth.lerp(partial, r.raiseO, r.raise);

		// the upper body bends at the hips; shoulders and neck go along
		Matrix3f upper = model(pose[UPPER], pose[UPPER + 1], pose[UPPER + 2]);
		upper.getEulerAnglesZYX(torsoRot);
		upper.transform(torsoPos.set(0, -12, 0)).add(0, 12, 0);
		upper.transform(armRPos.set(-5, -10, 0)).add(0, 12, 0);
		upper.transform(armLPos.set(5, -10, 0)).add(0, 12, 0);
		new Matrix3f(upper).mul(model(pose[ARM_R], pose[ARM_R + 1], pose[ARM_R + 2])).getEulerAnglesZYX(armR);
		new Matrix3f(upper).mul(model(pose[ARM_L], pose[ARM_L + 1], pose[ARM_L + 2])).getEulerAnglesZYX(armL);
		legR.set(-pose[LEG_R], -pose[LEG_R + 1], pose[LEG_R + 2]).mul(Mth.DEG_TO_RAD);
		legL.set(-pose[LEG_L], -pose[LEG_L + 1], pose[LEG_L + 2]).mul(Mth.DEG_TO_RAD);
		skateR = pose[SKATE_R] * weight;
		skateL = pose[SKATE_L] * weight;
		headYaw = yaw * Mth.DEG_TO_RAD;
		lean = pose[BODY + 2] * Mth.DEG_TO_RAD;
		headRoll = -0.6f * pose[BODY + 2] * Mth.DEG_TO_RAD;
	}
}
