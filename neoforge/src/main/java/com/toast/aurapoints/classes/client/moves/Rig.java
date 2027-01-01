package com.toast.aurapoints.classes.client.moves;

import com.toast.aurapoints.classes.client.moves.ClientMoves.Body;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import static com.toast.aurapoints.classes.client.moves.Poses.*;

/**
 * CLIENT ONLY. One player's body at one moment: all that goes on with them (carrying, guarding, a punch ...) laid over each
 * other, bent by how they really move, and turned into what the player model wants.
 */
final class Rig {
	final Vector3f bodyRot = new Vector3f(), bodyPos = new Vector3f(), torsoRot = new Vector3f(), torsoPos = new Vector3f(), armR = new Vector3f(), armRPos = new Vector3f(),
			armL = new Vector3f(), armLPos = new Vector3f(), legR = new Vector3f(), legL = new Vector3f(), headRot = new Vector3f();
	/** How much of the upper body, the legs and the head's own direction is ours. */
	float weight, legs, headOwn;
	private final float[] pose = new float[N], other = new float[N];
	/** The move's pose and, last, how much of it there is: so the next move takes over both. */
	private final float[] whole = new float[N + 1];
	private final MotionBlend blend = new MotionBlend();

	private void over(float[] top, float w, float legShare) {
		if (w <= 0) return;
		float all = 1 - (1 - weight) * (1 - w), k = all <= 0 ? 0 : w / all;
		for (int i = 0; i < N; i++) pose[i] = Mth.lerp(weight <= 0 ? 1 : k, pose[i], top[i]);
		weight = all;
		legs = legs * (1 - w) + w * legShare;
	}

	void solve(AbstractClientPlayer p, Body b, float partial) {
		System.arraycopy(REST, 0, pose, 0, N);
		weight = legs = headOwn = 0;
		float time = p.tickCount + partial;
		float walk = Mth.clamp(p.walkAnimation.speed(partial) * 2.2f, 0, 1), still = 1 - walk;
		float fwd = b.fwd.at(partial), side = b.side.at(partial), turn = b.turn.at(partial), rise = b.rise.at(partial);
		float step = Mth.sin(p.walkAnimation.position(partial) * 0.6662f) * walk;

		// ---- what they do all the time
		float guard = ease(Mth.lerp(partial, b.guardO, b.guardW));
		over(GUARD, guard, still);

		float carry = ease(Mth.lerp(partial, b.carryO, b.carryW));
		if (carry > 0) {
			float low = ease(Mth.lerp(partial, b.lowO, b.lowW)), heavy = Mth.clamp(b.weight, 0, 1.6f);
			for (int i = 0; i < N; i++) other[i] = Mth.lerp(low, CARRY[i], CRADLE[i]);
			// the weight: leaning against it, rocking over every step, late in every turn
			other[UPPER] += 4 * heavy - 26 * fwd * (0.5f + heavy) * 0.6f;
			other[UPPER + 2] += (2.2f + 4 * heavy) * step - 9 * turn * (0.4f + heavy) - 14 * side;
			other[UPPER + 1] += 5 * step * (0.4f + 0.6f * heavy);
			other[POS + 1] += -0.8f * heavy - 0.5f * heavy * Math.abs(step) + 2.5f * Math.min(0, rise);
			float strain = (0.4f + 1.1f * heavy) * Mth.sin(time * 1.9f), shaken = Mth.lerp(partial, b.shakeO, b.shake);
			other[ARM_R + 2] += 9 * shaken * Mth.sin(time * 2.4f);
			other[ARM_L + 2] += 9 * shaken * Mth.sin(time * 2.4f);
			other[UPPER + 2] += 4 * shaken * Mth.sin(time * 2.4f);
			other[ARM_R] += strain + 14 * rise;
			other[ARM_L] += -strain * 0.8f + 14 * rise;
			other[ARM_R + 2] += 3 * step;
			other[ARM_L + 2] += 3 * step;
			over(other, carry, still * 0.9f);
			float charge = ease(Mth.lerp(partial, b.chargeO, b.chargeW));
			if (charge > 0) {
				System.arraycopy(CHARGE, 0, other, 0, N);
				float shake = charge * charge * 1.6f * Mth.sin(time * 3.1f);
				other[ARM_R] += shake;
				other[ARM_L] += shake;
				if (low > 0) {
					other[ARM_R] = Mth.lerp(low, other[ARM_R], 48);
					other[ARM_L] = Mth.lerp(low, other[ARM_L], 48);
				}
				over(other, charge, still);
			}
		}

		float stun = ease(Mth.lerp(partial, b.stunO, b.stunW));
		if (stun > 0) {
			System.arraycopy(STUN, 0, other, 0, N);
			float a = time * 0.32f;
			other[UPPER] += 7 * Mth.sin(a);
			other[UPPER + 1] += 12 * Mth.sin(a * 0.63f);
			other[UPPER + 2] += 11 * Mth.cos(a);
			other[BODY + 2] += 5 * Mth.cos(a);
			other[HEAD + 2] += 16 * Mth.cos(a + 0.7f);
			other[ARM_R] += 14 * Mth.sin(a + 0.9f);
			other[ARM_L] += 14 * Mth.sin(a + 2.1f);
			other[ARM_R + 2] += 8 * Mth.cos(a);
			other[ARM_L + 2] += 8 * Mth.cos(a);
			over(other, stun, 0.8f * still);
			headOwn = Math.max(headOwn, stun * 0.8f);
		}

		// ---- the move
		if (Poses.of(b.move) != null) {
			Clip c = Poses.of(b.move);
			float t = Mth.lerp(partial, b.atO, b.at);
			if (b.move == Move.FLYING && t < 14 && !p.onGround()) t = Math.min(t, 9);
			Poses.at(c, t, other);
			RunnerBody.bend(this, p, b, other, partial);
			if (Poses.shield(b.move) && com.toast.aurapoints.classes.client.kits.BulwarkShield.onRight(p)) Poses.mirror(other);
			if (Poses.sword(b.move) && p.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT) Poses.mirror(other);
			float in = ease(t / 0.8f + 0.25f), out = 1 - ease((t - b.move.length * 0.72f) / (b.move.length * 0.28f));
			if (b.move == Move.AXE) out = 1;
			boolean own = Poses.legs(b.move);
			System.arraycopy(other, 0, whole, 0, N);
			whole[N] = in * out;
			blend.apply(b.move, t, Poses.contact(b.move), partial, whole);
			System.arraycopy(whole, 0, other, 0, N);
			over(other, Mth.clamp(whole[N], 0, 1), own ? 1 : still);
		} else if (weight > 0 && b.at == 0 && guard <= 0 && carry <= 0) {
			legs *= still;
		}

		// ---- carried, thrown, lying
		float held = ease(Mth.lerp(partial, b.heldO, b.heldW));
		if (held > 0) {
			System.arraycopy(HELD, 0, other, 0, N);
			float kick = Mth.lerp(partial, b.wriggleO, b.wriggle), k = time * 1.5f, sway = Mth.sin(time * 0.13f + b.id);
			// loose limbs run after every step of the one below
			float drag = 60 * b.arms.at(partial);
			other[ARM_R] += 5 * sway - drag;
			other[ARM_L] -= 5 * sway + drag;
			other[ARM_R + 2] += 26 * turn;
			other[ARM_L + 2] += 26 * turn;
			other[LEG_R] += 4 * sway - drag * 0.6f;
			other[LEG_L] -= 4 * sway + drag * 0.6f;
			other[LEG_R] += kick * (34 + 52 * Mth.sin(k));
			other[LEG_L] += kick * (34 - 52 * Mth.sin(k));
			other[ARM_R] += kick * (60 + 60 * Mth.cos(k * 1.2f));
			other[ARM_L] += kick * (60 - 60 * Mth.cos(k * 1.2f));
			other[UPPER + 1] += kick * 18 * Mth.sin(k * 0.8f);
			other[HEAD] += kick * 20;
			over(other, held, 1);
			headOwn = Math.max(headOwn, held * 0.75f);
		}
		float fly = ease(Mth.lerp(partial, b.flyO, b.flyW));
		if (fly > 0) {
			System.arraycopy(FLY, 0, other, 0, N);
			float a = time * 0.9f;
			other[ARM_R] += 22 * Mth.sin(a);
			other[ARM_R + 2] += 20 * Mth.cos(a);
			other[ARM_L] += 22 * Mth.sin(a + 2);
			other[ARM_L + 2] -= 20 * Mth.cos(a + 2);
			other[LEG_R] += 20 * Mth.sin(a * 1.2f);
			other[LEG_L] -= 20 * Mth.sin(a * 1.2f);
			over(other, fly, 1);
			headOwn = Math.max(headOwn, fly * 0.6f);
		}
		float prone = ease(Mth.lerp(partial, b.proneO, b.proneW));
		if (prone > 0) {
			over(PRONE, prone, 1);
			headOwn = Math.max(headOwn, prone * 0.7f);
		}
		float down = ease(Mth.lerp(partial, b.downO, b.downW)) * (1 - held) * (1 - fly);
		if (down > 0) {
			System.arraycopy(DOWN, 0, other, 0, N);
			float crawl = p.walkAnimation.position(partial) * 0.9f, breath = Mth.sin(time * 0.11f);
			other[ARM_R] += walk * 46 * Mth.sin(crawl) + 3 * breath * still;
			other[ARM_L] += walk * (90 - 46 * Mth.sin(crawl));
			other[ARM_L + 2] += walk * 14;
			other[LEG_R] += walk * 22 * Mth.sin(crawl);
			other[LEG_L] -= walk * 22 * Mth.sin(crawl);
			other[HEAD] += -14 * still + 5 * breath;
			over(other, down, 1);
			headOwn = Math.max(headOwn, down * 0.6f * still);
		}
		float aim = b.move == Move.NONE ? guard * 0.5f : Poses.aims(b.move);
		convert(-p.getViewXRot(partial) * aim * (1 - held) * (1 - fly) * (1 - down));
	}

	private static Matrix3f turn(float x, float y, float z) {
		return new Matrix3f().rotationZYX(z * Mth.DEG_TO_RAD, y * Mth.DEG_TO_RAD, x * Mth.DEG_TO_RAD);
	}

	/** The same rotation seen from model space, which is upside down and mirrored. */
	private static Matrix3f model(float x, float y, float z) {
		return turn(-x, -y, z);
	}

	private void convert(float aim) {
		float w = weight;
		Matrix3f body = turn(pose[BODY], pose[BODY + 1], pose[BODY + 2]);
		body.getEulerAnglesZYX(bodyRot);
		// half a pose must not mean half a turn: only the tilt fades, a spin is a spin
		if (Math.abs(pose[BODY + 1]) < 100) bodyRot.mul(w);
		// turned about the hips by the renderer: keep the standing foot where it is
		float reach = 12 * Math.max(Mth.cos(pose[LEG_R] * Mth.DEG_TO_RAD) * Mth.cos(pose[LEG_R + 2] * Mth.DEG_TO_RAD), Mth.cos(pose[LEG_L] * Mth.DEG_TO_RAD) * Mth.cos(pose[LEG_L + 2] * Mth.DEG_TO_RAD));
		Vector3f foot = body.transform(new Vector3f(0, -0.7f, 0));
		bodyPos.set(pose[POS] / 16f - foot.x, Math.max(-12, Math.max(reach - 12, -5) * legs + pose[POS + 1]) / 16f + (-0.7f - foot.y), pose[POS + 2] / 16f - foot.z).mul(w);

		Matrix3f upper = model(pose[UPPER], pose[UPPER + 1], pose[UPPER + 2]);
		upper.getEulerAnglesZYX(torsoRot);
		upper.transform(torsoPos.set(0, -12, 0)).add(0, 12, 0);
		upper.transform(armRPos.set(-5, -10, 0)).add(0, 12, 0);
		upper.transform(armLPos.set(5, -10, 0)).add(0, 12, 0);
		Matrix3f look = model(aim, 0, 0);
		new Matrix3f(look).mul(upper).mul(model(pose[ARM_R], pose[ARM_R + 1], pose[ARM_R + 2])).getEulerAnglesZYX(armR);
		new Matrix3f(look).mul(upper).mul(model(pose[ARM_L], pose[ARM_L + 1], pose[ARM_L + 2])).getEulerAnglesZYX(armL);
		legR.set(-pose[LEG_R], -pose[LEG_R + 1], pose[LEG_R + 2]).mul(Mth.DEG_TO_RAD);
		legL.set(-pose[LEG_L], -pose[LEG_L + 1], pose[LEG_L + 2]).mul(Mth.DEG_TO_RAD);
		headRot.set(-pose[HEAD], -pose[HEAD + 1], pose[HEAD + 2]).mul(Mth.DEG_TO_RAD);
	}

	/** How far the whole body is turned: the head turns back by it, it keeps looking where the player looks. */
	float bodyYaw() {
		return Mth.wrapDegrees(pose[BODY + 1]) * Mth.DEG_TO_RAD * weight;
	}

	float bodyTilt() {
		return pose[BODY] * Mth.DEG_TO_RAD * weight;
	}
}
