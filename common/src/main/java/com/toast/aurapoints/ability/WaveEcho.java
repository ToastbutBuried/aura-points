package com.toast.aurapoints.ability;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.arena.WaveBlessings;
import com.toast.aurapoints.data.AuraState;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * The Echo blessing's second cast (Wave Survival, 5.88.0; arena/WaveBlessings counts the casts and says when). While an
 * echo runs, {@link #on} is true: no cooldown, mana, stats or datapack hook, and what it hits takes only
 * {@link #share} of the damage. A cast that lands later (a projectile, a ripple) keeps the share it was made with, and
 * {@link AuraFx#later} carries it along.
 *
 * Only casts in {@link #PRESSED} and the bolts and the ray that call {@link #cast} themselves can echo. Left out because
 * a second one makes no sense: movement (Dash, Vanish, Rift Step, Pillar Lift, Hemorrhage, No-clip), what is on or off or
 * held (Bubble, Fire Bending, Chidori, Prism Beam, Tether, Time Skip, Barrier), one-at-a-time things (Entanglement, Boulder
 * Toss, Delay), summons and plants, heals without damage (Healing Tide) and paying with health (Crimson Sacrifice).
 */
public final class WaveEcho {

	private WaveEcho() {
	}

	/** Echoed by simply casting them again; {@link AuraAbilities#tryActivate} reports them. */
	private static final Set<Ability> PRESSED = Collections.unmodifiableSet(EnumSet.of(Ability.SHOCKWAVE, Ability.FIREBALL, Ability.HEAT_WAVE,
			Ability.SUPER_WIND_CHARGE, Ability.VINE_HOOK, Ability.QUAKE, Ability.RADIANT_PULSE, Ability.SOLAR_FLASH, Ability.VOID_PULL, Ability.NULL_ORB));
	/** Echoed from their own class (a tap is only known on release, or it is the staff's bolt). */
	private static final Set<Ability> OWN = Collections.unmodifiableSet(EnumSet.of(Ability.THUNDERBOLT, Ability.ICE_SPIKE, Ability.ARCANE_BOLT, Ability.ARCANE_RAY,
			Ability.MENDING_BOLT, Ability.CHRONO_BOLT, Ability.RUNE_WHIP, Ability.HEX_BOLT, Ability.SOUL_BOLT, Ability.BLOOD_LANCE, Ability.CONJURE));
	/** A spike let go before this much of its charge is a tap. */
	static final double TAP_CHARGE = 0.3;

	private static boolean on;
	private static float share = 1f;

	/** True while an echo is being cast (or one of its later effects runs). */
	public static boolean on() {
		return on;
	}

	/** Damage share for what is being made right now: 1, or an echo's. */
	public static float share() {
		return share;
	}

	/** Does this player's kit have anything that can echo? */
	public static boolean hasAny(ServerPlayer p) {
		var data = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		for (Ability a : PRESSED) if (AuraAbilities.hasAbility(data, a)) return true;
		for (Ability a : OWN) if (AuraAbilities.hasAbility(data, a)) return true;
		return false;
	}

	/** A normal cast went off (tryActivate). */
	static void pressed(ServerPlayer p, Ability a) {
		if (!on && PRESSED.contains(a)) cast(p, a, () -> AuraAbilities.echo(p, a));
	}

	/** A tap cast of {@code a} went off; {@code again} casts it once more. */
	static void cast(ServerPlayer p, Ability a, Runnable again) {
		if (!on) WaveBlessings.tapCast(p, a, again);
	}

	/** Runs {@code r} as part of an echo with this damage share (1 = as a normal cast). */
	public static void as(float damage, Runnable r) {
		if (damage == 1f) {
			r.run();
			return;
		}
		boolean was = on;
		float had = share;
		on = true;
		share = damage;
		try {
			r.run();
		} finally {
			on = was;
			share = had;
		}
	}

	/** {@link AuraFx#later}: what an echo puts off is still the echo's. */
	static Runnable carry(Runnable r) {
		if (!on) return r;
		float s = share;
		return () -> as(s, r);
	}
}
