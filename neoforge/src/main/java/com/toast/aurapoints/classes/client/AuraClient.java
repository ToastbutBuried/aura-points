package com.toast.aurapoints.classes.client;

import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.ClientAuraState;

/** CLIENT ONLY. The only file that touches Aura Points' own classes on the client (the server's twin is core/Aura). */
public final class AuraClient {
	private AuraClient() {
	}

	/** Aura Points' animation setting: false = the player wants no animations at all. */
	public static boolean animations() {
		try {
			return AuraClientConfig.ANIMATIONS.get() != AuraClientConfig.AnimationMode.OFF;
		} catch (Throwable t) {
			return true;
		}
	}

	/** Own arms in first person, too. */
	public static boolean firstPerson() {
		try {
			return AuraClientConfig.ANIMATIONS.get() == AuraClientConfig.AnimationMode.ALL;
		} catch (Throwable t) {
			return true;
		}
	}

	/** How much of a flash the player wants, 0..1: Aura Points' flash intensity, nothing with reduced motion. */
	public static float flash() {
		try {
			return AuraClientConfig.calm() ? 0 : (float) (double) AuraClientConfig.FLASH_INTENSITY.get();
		} catch (Throwable t) {
			return 1;
		}
	}

	/** How heavy hits may feel, 0 = not at all: Aura Points' impact feel, nothing with reduced motion. */
	public static float feel() {
		try {
			return AuraClientConfig.calm() ? 0 : (float) (double) AuraClientConfig.IMPACT_FEEL.get();
		} catch (Throwable t) {
			return 1;
		}
	}

	/** Does this player see impact frames at all? */
	public static boolean frames() {
		try {
			return AuraClientConfig.IMPACT_FRAMES.get() != AuraClientConfig.ImpactFrames.OFF && !AuraClientConfig.calm() && AuraClientConfig.FLASH_INTENSITY.get() > 0;
		} catch (Throwable t) {
			return false;
		}
	}

	/** An aura holds the own player right now (frozen, rooted, carried): nothing of ours moves them. */
	public static boolean held() {
		try {
			return ClientAuraState.isFrozen() || ClientAuraState.rooted || ClientAuraState.isCarried();
		} catch (Throwable t) {
			return false;
		}
	}

	/** One of Aura Points' little idle moves is playing (they hide what is held): over, something happens. Casts go on. */
	public static void endIdle(int id) {
		try {
			long[] s = ClientAuraState.bendState(id);
			if (s != null && s.length > 2 && s[0] == BendingAnimPacket.GESTURE && s[2] == BendingAnimPacket.GESTURE_IDLE) ClientAuraState.endGesture(id);
		} catch (Throwable t) {
			// it ends by itself
		}
	}

	/** Is this player casting (a gesture or a held cast pose)? Aura Points' little idle moves don't count. */
	public static boolean casting(int id) {
		try {
			long[] s = ClientAuraState.bendState(id);
			if (s == null || s[0] == BendingAnimPacket.NONE) return false;
			return s[0] != BendingAnimPacket.GESTURE || s.length < 3 || s[2] != BendingAnimPacket.GESTURE_IDLE;
		} catch (Throwable t) {
			return false;
		}
	}
}
