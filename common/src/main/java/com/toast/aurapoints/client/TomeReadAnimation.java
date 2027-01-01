package com.toast.aurapoints.client;

import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.client.anim.TransformType;
import com.toast.aurapoints.client.anim.IAnimation;
import com.toast.aurapoints.client.anim.Vec3f;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;

/**
 * CLIENT ONLY. Reading the Elementalist's tome (5.82.0, held style, option effects.elementTomeHeld): the arm holding it
 * is raised forward and a little out, palm up (after the Air Bending full-charge arm), and the book floats open over the
 * palm with its pages turned to the face, like reading it. The arm follows the look up and down a little so the book
 * stays in front of the eyes. Under BendingAnimation, so every cast, roll gesture and idle simply takes over and the
 * book goes along with the hand. The book's angle in the hand is staff_elem_geo.json's display (tome_geo.py).
 */
public class TomeReadAnimation implements IAnimation {

	/** The arm: raised forward (rad, negative = up), out to the side, and how much of the look pitch it follows. */
	private static final float RAISE = -1.2f, OUT = 0.45f, FOLLOW = 0.3f;

	private final AbstractClientPlayer player;
	private float weight, weightO;
	/** which arm holds it (true = right), kept while fading out */
	private boolean right = true;

	public TomeReadAnimation(AbstractClientPlayer player) {
		this.player = player;
	}

	private static boolean shown() {
		return AuraClientConfig.ANIMATIONS.get() != AuraClientConfig.AnimationMode.OFF;
	}

	/** Holding a tome in held style now (and which arm holds it). */
	private boolean reading() {
		if (!shown() || !ElementTome.heldStyle() || player.isSleeping() || player.isSwimming() || player.isSpectator()
				|| player.isFallFlying() || player.isPassenger()) return false;
		boolean inMain = ElementTome.isTome(player.getMainHandItem());
		if (!inMain && !ElementTome.isTome(player.getOffhandItem())) return false;
		HumanoidArm arm = inMain ? player.getMainArm() : player.getMainArm().getOpposite();
		right = arm == HumanoidArm.RIGHT;
		return true;
	}

	@Override
	public void tick() {
		weightO = weight;
		weight = reading() ? Math.min(1f, weight + 0.2f) : Math.max(0f, weight - 0.2f);
	}

	/** Player Animator only ticks active layers: active as soon as a tome is held, so the pose can start. */
	@Override
	public boolean isActive() {
		return weight > 0 || weightO > 0 || reading();
	}

	@Override
	public void setupAnim(float tickDelta) {
	}

	@Override
	public Vec3f get3DTransform(String part, TransformType type, float tickDelta, Vec3f value0) {
		if (type != TransformType.ROTATION || !part.equals(right ? "rightArm" : "leftArm")) return value0;
		float w = Mth.lerp(tickDelta, weightO, weight);
		if (w <= 0) return value0;
		w = w * w * (3 - 2 * w);
		float pitch = Mth.clamp(player.getViewXRot(tickDelta), -60f, 60f) * Mth.DEG_TO_RAD;
		float time = player.tickCount + tickDelta;
		float x = RAISE + FOLLOW * pitch + 0.02f * Mth.sin(time * 0.09f);
		float z = (right ? OUT : -OUT) + 0.015f * Mth.sin(time * 0.07f + 1f);
		return new Vec3f(Mth.lerp(w, value0.getX(), x), Mth.lerp(w, value0.getY(), 0f), Mth.lerp(w, value0.getZ(), z));
	}
}
