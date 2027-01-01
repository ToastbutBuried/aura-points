package com.toast.aurapoints.client;

import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.network.ClientAuraState;
import com.toast.aurapoints.client.anim.TransformType;
import com.toast.aurapoints.client.anim.IAnimation;
import com.toast.aurapoints.client.anim.Vec3f;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;

/**
 * CLIENT ONLY. Idle aura breathing (5.75, Z6): a player who has stood still for a few seconds breathes with their aura.
 * The shimmer around them swells and fades on a slow breath ({@link #breath}, AuraShimmer), and from Mastery III a
 * very small chest rise and shoulder lift follows the same breath (this layer). It sits under BendingAnimation, so
 * every cast, gesture and idle animation simply takes over. Option {@code effects.idleBreathing} (OFF / PARTICLES / FULL);
 * reduced motion and animations OFF keep only the particles.
 */
public class BreathingAnimation implements IAnimation {

	/** One breath, in ticks. */
	public static final float PERIOD = 80f;
	/** Ticks standing still before the breathing starts. */
	private static final int STILL_TICKS = 60;

	private final AbstractClientPlayer player;
	private float weight, weightO;
	private int still;
	private double lastX, lastY, lastZ;

	public BreathingAnimation(AbstractClientPlayer player) {
		this.player = player;
	}

	/** 0..1, the breath of this player at this time: in through the first half, out through the second; each player on their own phase. */
	public static float breath(int entityId, float time) {
		float phase = time / PERIOD + (entityId * 0.618034f);
		return 0.5f - 0.5f * Mth.cos(phase * Mth.TWO_PI);
	}

	/** How much the breathing shows at a Mastery level: none below III for the body, 1 at III, 1.6 at V. */
	static float masteryStrength(int mastery) {
		return mastery < 3 ? 0f : 1f + 0.3f * (Math.min(5, mastery) - 3);
	}

	/** The particles swell with the breath (and the setting allows them). */
	public static boolean particlesOn() {
		return AuraClientConfig.IDLE_BREATHING.get() != AuraClientConfig.IdleBreathing.OFF;
	}

	private static boolean swayOn() {
		return AuraClientConfig.IDLE_BREATHING.get() == AuraClientConfig.IdleBreathing.FULL && !AuraClientConfig.REDUCED_MOTION.get()
				&& AuraClientConfig.ANIMATIONS.get() != AuraClientConfig.AnimationMode.OFF;
	}

	/** Standing still long enough to breathe: no moving, swinging, using, sneaking, swimming or riding, nothing else animating. */
	private boolean idle() {
		double dx = player.getX() - lastX, dy = player.getY() - lastY, dz = player.getZ() - lastZ;
		lastX = player.getX();
		lastY = player.getY();
		lastZ = player.getZ();
		boolean moved = dx * dx + dz * dz > 1.0e-4 || Math.abs(dy) > 0.01;
		if (moved || !player.onGround() || player.swinging || player.isUsingItem() || player.isCrouching() || player.isSwimming()
				|| player.isPassenger() || player.isSleeping() || player.hurtTime > 0 || player.isSpectator() || player.isInvisible()) {
			still = 0;
			return false;
		}
		BendingAnimation bending = BendingAnimation.of(player);
		if (bending != null && bending.isActive()) {
			still = 0;
			return false;
		}
		return ++still >= STILL_TICKS;
	}

	/** This player can breathe at all (setting, Mastery III+, an aura). */
	private boolean on() {
		return swayOn() && masteryStrength(ClientAuraState.playerMastery(player.getId())) > 0 && ClientAuraState.playerAura(player.getId()) != null;
	}

	@Override
	public void tick() {
		weightO = weight;
		boolean breathe = idle() && on();
		// fades in over 2 s, out over half a second (anything the player does stops it at once, nearly)
		weight = breathe ? Math.min(1f, weight + 0.025f) : Math.max(0f, weight - 0.1f);
		// dev check (-Paurapoints.breathlog=true): a line each time a player's breath has fully faded in
		if (weight >= 1f && weightO < 1f && Boolean.getBoolean("aurapoints.breathlog")) {
			com.toast.aurapoints.AuraPoints.LOGGER.info("[breathlog] {} breathing", player.getName().getString());
		}
	}

	@Override
	public boolean isActive() {
		// Player Animator ticks only active layers: active whenever breathing is possible, so the stand-still count
		// runs and the breath can start (5.82.0; before, it was only active once already breathing, so never)
		return weight > 0 || weightO > 0 || on();
	}

	@Override
	public void setupAnim(float tickDelta) {
	}

	@Override
	public Vec3f get3DTransform(String part, TransformType type, float tickDelta, Vec3f value0) {
		if (type != TransformType.ROTATION) return value0;
		float w = Mth.lerp(tickDelta, weightO, weight);
		if (w <= 0) return value0;
		float k = w * masteryStrength(ClientAuraState.playerMastery(player.getId()));
		float b = breath(player.getId(), player.tickCount + tickDelta);
		// the chest rises: a hair of lean back on the in-breath, the head kept level; the shoulders lift a little
		float lean = -0.02f * k * b, lift = 0.035f * k * b;
		return switch (part) {
			case "body" -> new Vec3f(value0.getX() + lean, value0.getY(), value0.getZ());
			case "head" -> new Vec3f(value0.getX() - lean, value0.getY(), value0.getZ());
			case "rightArm" -> new Vec3f(value0.getX(), value0.getY(), value0.getZ() + lift);
			case "leftArm" -> new Vec3f(value0.getX(), value0.getY(), value0.getZ() - lift);
			default -> value0;
		};
	}
}
