package com.toast.aurapoints.client;

import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.ClientAuraState;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.ViewportEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * CLIENT ONLY. Camera feel for your own big moves: a shake that rattles out (trauma squared, so small
 * hits stay subtle) and a quick zoom punch. Started by your own ability gestures (the pose packets the
 * server already sends), timed to where each move lands. Strength and on/off in the client config;
 * reduced motion turns both off. The Abyssal Bubble's own shake lives in BubbleShake and stays.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class CameraFx {

	private CameraFx() {
	}

	/** Shake in the making (0..1.5) and the zoom punch (fraction of the FOV), easing back to 0. */
	private static float trauma = 0, kick = 0;
	private static long lastFrame = 0;
	/** The pose packet time of the last own move seen, so each starts its effect once. */
	private static long lastSince = -1;
	private static int tick = 0;

	/** {@code cast}: one of your own moves landing, which also makes the hand recoil (ImpactFx). */
	private record Pending(int due, float trauma, float kick, boolean cast) {
	}

	private static final List<Pending> PENDING = new ArrayList<>();

	/** A shake of {@code amount} (0.3 light, 1 heavy) and a zoom punch of {@code kick} (0.05 = 5% wider), {@code delay} ticks from now. */
	public static void add(int delay, float amount, float kick) {
		PENDING.add(new Pending(tick + Math.max(0, delay), amount, kick, false));
	}

	/** Your own move landing {@code delay} ticks from now: the shake and punch, and the hand recoils with it. */
	private static void cast(int delay, float amount, float kick) {
		PENDING.add(new Pending(tick + Math.max(0, delay), amount, kick, true));
	}

	/** The kill flourish's narrowing: how much (0.08 = 8% narrower) and until when. */
	private static float squeeze = 0;
	private static long squeezeAt = 0, squeezeMillis = 1;

	/** Kill flourish (ScreenFx): the view narrows by {@code amount} and opens again over {@code millis}. */
	static void squeeze(float amount, long millis) {
		squeeze = amount;
		squeezeAt = System.currentTimeMillis();
		squeezeMillis = Math.max(1, millis);
	}

	/** Right now, not on the next tick: a hit of yours landing (ImpactFx). */
	static void punch(float amount, float kick) {
		trauma = Math.min(1.5f, trauma + amount);
		CameraFx.kick = Math.max(CameraFx.kick, kick);
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		tick++;
		if (mc.player == null) {
			PENDING.clear();
			trauma = kick = 0;
			lastSince = -1;
			return;
		}
		long[] s = ClientAuraState.bendState(mc.player.getId());
		if (s != null && s[1] != lastSince) {
			lastSince = s[1];
			if (s[0] == BendingAnimPacket.GESTURE) onGesture((int) s[2], (int) s[3]);
			// Inferno Slam: the impact comes at the end of the windup
			else if (s[0] == BendingAnimPacket.SLAM) cast((int) Math.max(2, s[2]), 1.3f, 0.06f);
		}
		for (Iterator<Pending> it = PENDING.iterator(); it.hasNext(); ) {
			Pending p = it.next();
			if (tick < p.due) continue;
			it.remove();
			trauma = Math.min(1.5f, trauma + p.trauma);
			kick = Math.max(kick, p.kick);
			if (p.cast) ImpactFx.recoil(Math.max(p.trauma, p.kick * 8f));
		}
	}

	/** Where each move's weight lands (ticks into the gesture) and how hard. */
	private static void onGesture(int kind, int variant) {
		switch (kind) {
			case BendingAnimPacket.GESTURE_SHOCKWAVE -> cast(2, 0.75f, 0.04f);
			case BendingAnimPacket.GESTURE_MAELSTROM -> cast(4, 1.0f, 0.05f);
			case BendingAnimPacket.GESTURE_DIVE_LAND -> cast(0, 1.0f, 0.05f);
			case BendingAnimPacket.GESTURE_HEAT_WAVE -> cast(2, 0.5f, 0.04f);
			case BendingAnimPacket.GESTURE_THUNDERBOLT -> {
				if (variant == 2) cast(13, 1.2f, 0.06f);
				else cast(variant == 0 ? 6 : 2, 0.3f, 0.02f);
			}
			case BendingAnimPacket.GESTURE_WINTERS_GATE -> cast(5, 0.45f, 0f);
			case BendingAnimPacket.GESTURE_ENTANGLE -> cast(3, 0.25f, 0f);
			case BendingAnimPacket.GESTURE_PLANT -> cast(4, 0.2f, 0f);
			case BendingAnimPacket.GESTURE_DASH -> cast(0, 0.12f, 0.07f);
			case BendingAnimPacket.GESTURE_PHANTOM_STEP -> cast(1, 0.3f, 0.03f);
			case BendingAnimPacket.GESTURE_DOUBLE_JUMP -> cast(0, 0f, 0.035f);
			case BendingAnimPacket.GESTURE_WIND_CHARGE -> cast(variant == 2 ? 2 : 1, variant == 2 ? 0.4f : 0.15f, 0.025f);
			case BendingAnimPacket.GESTURE_FIREBALL -> cast(3, 0.15f, 0.015f);
			case BendingAnimPacket.GESTURE_CHIDORI -> cast(1, 0.35f, 0.09f);
			case BendingAnimPacket.GESTURE_STORM_EYE -> cast(4, 0.25f, 0.02f);
			case BendingAnimPacket.GESTURE_ICE_SPIKE -> cast(2, 0.2f, 0.02f);
			case BendingAnimPacket.GESTURE_GRAVITY -> {
				if (variant == BendingAnimPacket.GRAVITY_SHIFT) cast(1, 0.15f, 0.04f);
				else if (variant == BendingAnimPacket.GRAVITY_ANCHOR) cast(4, 0.2f, 0);
				else if (variant == BendingAnimPacket.GRAVITY_ROLL) cast(9, 0.25f, 0.02f);
			}
			case BendingAnimPacket.GESTURE_REDSTONE -> {
				if (variant == BendingAnimPacket.REDSTONE_FIST) cast(1, 0.35f, 0.04f);
				else if (variant == BendingAnimPacket.REDSTONE_KICK) cast(0, 0.3f, 0.05f);
				else if (variant == BendingAnimPacket.REDSTONE_HAMMER) cast(2, 0.4f, 0.02f);
				else if (variant == BendingAnimPacket.REDSTONE_STEAM) cast(1, 0.3f, 0.03f);
			}
			case BendingAnimPacket.GESTURE_SPIRIT -> {
				if (variant == BendingAnimPacket.SPIRIT_PUNCH) cast(3, 0.3f, 0.03f);
				else if (variant == BendingAnimPacket.SPIRIT_CAST) cast(4, 0.12f, 0.02f);
				else if (variant == BendingAnimPacket.SPIRIT_LANTERN) cast(6, 0.2f, 0);
			}
			case BendingAnimPacket.GESTURE_LIGHT -> cast(variant == 0 ? 6 : 4, 0.15f, 0.02f);
			case BendingAnimPacket.GESTURE_BLOOD -> cast(variant == 0 ? 4 : 3, variant == 0 ? 0.25f : 0.12f, variant == 0 ? 0.04f : 0.01f);
			case BendingAnimPacket.GESTURE_VOID -> cast(variant == 1 ? 2 : 6, 0.2f, 0.02f);
			case BendingAnimPacket.GESTURE_EARTH -> {
				if (variant == 2) cast(7, 0.65f, 0.03f);
				else if (variant == 6) cast(2, 0.06f, 0.005f);
				else if (variant == 7) cast(3, 0.35f, 0.03f);
				else cast(variant == 0 ? 5 : 4, variant == 0 ? 0.35f : 0.2f, 0.02f);
			}
			// the Ultimates: a punch as each goes off, and the big moment
			case BendingAnimPacket.GESTURE_ULTIMATE -> {
				// variant -1 = a windup cut short (Chronomancer.fizzleClock): no punch
				if (variant >= 0) cast(0, 0.4f, 0.06f);
				switch (variant) {
					case 1 -> cast(22, 1.3f, 0.08f);
					case 2 -> cast(6, 0.5f, 0.08f);
					case 4 -> {
						cast(8, 0.9f, 0.04f);
						cast(70, 1.2f, 0.05f);
					}
					case 6 -> cast(46, 1.5f, 0.08f);
					// Stopped Clock: the punch lands when time stops, after the windup
					case 13 -> cast(24, 1.3f, 0.06f);
					case 7 -> {
						cast(8, 1.0f, 0.06f);
						cast(20, 1.4f, 0.05f);
					}
					case 8 -> cast(140, 1.1f, 0.07f);
					case 9 -> cast(4, 0.6f, 0.03f);
					case 10 -> {
						cast(2, 0.5f, 0.03f);
						cast(92, 1.6f, 0.08f);
					}
					default -> {
					}
				}
			}
			default -> {
			}
		}
	}

	private static boolean off() {
		return AuraClientConfig.calm();
	}

	@SubscribeEvent
	public static void onAngles(ViewportEvent.ComputeCameraAngles event) {
		long now = System.currentTimeMillis();
		float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1000f);
		lastFrame = now;
		trauma = Math.max(0f, trauma - dt * 1.7f);
		kick = Math.max(0f, kick - dt * 0.35f);
		float strength = (float) (double) AuraClientConfig.CAMERA_SHAKE.get();
		if (trauma <= 0 || strength <= 0 || off()) return;
		float shake = trauma * trauma * strength;
		float t = now / 1000f;
		// three out-of-step wobbles, so it never looks like a pattern
		event.setYaw(event.getYaw() + shake * 2.2f * (Mth.sin(t * 37f) * 0.6f + Mth.sin(t * 61f) * 0.4f));
		event.setPitch(event.getPitch() + shake * 1.8f * (Mth.sin(t * 43f + 1.3f) * 0.6f + Mth.sin(t * 71f) * 0.4f));
		event.setRoll(event.getRoll() + shake * 1.4f * Mth.sin(t * 29f + 2.1f));
	}

	@SubscribeEvent
	public static void onFov(ViewportEvent.ComputeFov event) {
		if (!event.usedConfiguredFov() || !AuraClientConfig.FOV_KICK.get() || off()) return;
		long age = System.currentTimeMillis() - squeezeAt;
		boolean squeezing = squeeze > 0 && age < squeezeMillis;
		if (kick <= 0 && !squeezing) return;
		double fov = event.getFOV();
		// out fast, back slowly: the punch is the sharp start of the kick
		if (kick > 0) fov *= 1.0 + Math.min(0.12f, kick);
		if (squeezing) {
			float t = age / (float) squeezeMillis;
			// in at once, back out smoothly
			fov *= 1.0 - squeeze * (t < 0.2f ? t / 0.2f : (1 - t) / 0.8f);
		}
		event.setFOV(fov);
	}
}
