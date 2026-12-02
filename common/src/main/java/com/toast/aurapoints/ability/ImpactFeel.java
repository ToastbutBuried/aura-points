package com.toast.aurapoints.ability;

/**
 * How heavy a hit feels (5.73). One formula for both sides: the client's impact feel (client/ImpactFx, DamageNumbers)
 * and the Training Hall readout (arena/ComboTrainer), so what the hologram says is what the screen did.
 * No client classes here: the server loads it too.
 */
public final class ImpactFeel {

	private ImpactFeel() {
	}

	/** DamageNumbers flags in FxPacket.DAMAGE: 1 player, 2 kill, 4 ability; 8 and 16 are planned for 5.74 (chain kill, last wave mob). */
	public static final int FLAG_CRIT = 32;

	/** 0..1: tiny pokes stay near 0, a full sword swing is about 0.3, 30+ damage is 1. */
	public static float size(float damage) {
		float x = Math.max(0f, Math.min(1f, (damage - 2f) / 30f));
		return (float) Math.pow(x, 0.7);
	}

	/** The hit-stop in milliseconds: none for small hits, up to 100 ms for the big ones and kills. */
	public static int holdMillis(float damage, boolean kill) {
		float s = size(damage);
		if (s < 0.25f && !kill) return 0;
		return Math.min(100, Math.round(25 + 55 * s) + (kill ? 20 : 0));
	}

	/** S / M / L / XL, for the readout. */
	public static String sizeName(float damage) {
		float s = size(damage);
		return s < 0.25f ? "S" : s < 0.5f ? "M" : s < 0.8f ? "L" : "XL";
	}
}
