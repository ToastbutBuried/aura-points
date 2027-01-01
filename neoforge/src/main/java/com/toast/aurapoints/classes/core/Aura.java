package com.toast.aurapoints.classes.core;

import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraLabel;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Allies;
import com.toast.aurapoints.arena.Arena;
import com.toast.aurapoints.arena.Duel;
import com.toast.aurapoints.data.AuraState;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Method;

/**
 * The ONLY file that touches Aura Points' own classes on the server (the client twin is client/AuraClient). A newer Aura
 * Points that moved something breaks this file and nothing else, and every call falls back instead of crashing the server.
 */
public final class Aura {
	private Aura() {
	}

	private static Method enemy;
	private static boolean looked;

	/** May {@code p} hurt {@code e}? Aura Points' own rule (party, arena teams, minions, crystal ...), or a plain one without it. */
	public static boolean enemy(ServerPlayer p, Entity e) {
		if (!(e instanceof LivingEntity) || e == p || !e.isAlive() || e.isSpectator()) return false;
		// the own party is left alone outside duels and matches (those have their own sides), whatever auras may do to it
		if (!AuraConfig.CLASSES_HIT_PARTY && e instanceof ServerPlayer o && !inDuel(p) && !inArena(p) && Allies.allied(p, o)) return false;
		try {
			if (!looked) {
				looked = true;
				enemy = Class.forName("com.toast.aurapoints.ability.Handhelds").getDeclaredMethod("enemy", ServerPlayer.class, Entity.class);
				enemy.setAccessible(true);
			}
			if (enemy != null) return (boolean) enemy.invoke(null, p, e);
		} catch (Throwable t) {
			enemy = null;
			ClassesAddon.LOG.warn("[classes] Aura Points' enemy check is not reachable, using a plain one", t);
		}
		return !(e instanceof Player o && o.getAbilities().invulnerable);
	}

	public static boolean friendly(ServerPlayer p, LivingEntity e) {
		try {
			return Allies.friendly(p, e);
		} catch (Throwable t) {
			return e == p;
		}
	}

	/** A boss: NeoForge's tag, Aura Points' own lists and the bosses of its waves and rifts. */
	public static boolean boss(Entity e) {
		if (e.getType().is(net.neoforged.neoforge.common.Tags.EntityTypes.BOSSES)) return true;
		try {
			return com.toast.aurapoints.ability.TimeScale.isBoss(e);
		} catch (Throwable t) {
			return false;
		}
	}

	/** Standing somewhere in the Aura Arena dimension. */
	public static boolean inArena(Entity e) {
		return Arena.in(e);
	}

	/** In a duel or match (waiting or fighting). */
	public static boolean inDuel(ServerPlayer p) {
		return Duel.isIn(p);
	}

	/** The colour of a player's aura, white without one. */
	public static int color(ServerPlayer p) {
		try {
			AuraType a = AuraState.get(p.server).getOrCreate(p.getUUID()).aura;
			return a == null ? 0xFFFFFF : AuraLabel.accent(a);
		} catch (Throwable t) {
			return 0xFFFFFF;
		}
	}

	/** Particles through Aura Points' own sender (batched, follows each player's effect setting). */
	public static void particles(ServerLevel level, ParticleOptions what, double x, double y, double z, int count, double dx, double dy, double dz, double speed) {
		AuraFx.particles(level, what, x, y, z, count, dx, dy, dz, speed);
	}

	/** One of Aura Points' impact frames (6.2) for {@code p} and whoever stands around {@code at}. false = this version has none. */
	public static boolean frame(ServerPlayer p, net.minecraft.world.phys.Vec3 at, int delay) {
		try {
			com.toast.aurapoints.ability.ImpactFeel.frame(p, at, 12, color(p), delay);
			return true;
		} catch (Throwable t) {
			return false;
		}
	}

	public static void later(net.minecraft.server.MinecraftServer server, int ticks, Runnable run) {
		AuraFx.later(server, ticks, run);
	}

	// ---------------------------------------------------------------
	// Casts (the heist: every aura cast is loud)
	// ---------------------------------------------------------------

	/** Called with the player and the ability's name for every cast. */
	public static final java.util.List<java.util.function.BiConsumer<ServerPlayer, String>> ON_CAST = new java.util.ArrayList<>();
	/** Last cast heard from the mixins, and what {@link #tickCasts} saw last: casts counted, mana. */
	private static final java.util.Map<java.util.UUID, Integer> HEARD = new java.util.HashMap<>(), CASTS = new java.util.HashMap<>();
	private static final java.util.Map<java.util.UUID, Double> MANA = new java.util.HashMap<>();
	private static boolean pollBroken;

	/** From the optional mixins (mixin/aura). */
	public static void cast(ServerPlayer p, String name) {
		if (p.server == null) return;
		HEARD.put(p.getUUID(), p.server.getTickCount());
		for (var l : ON_CAST) l.accept(p, name);
	}

	/**
	 * The fallback, once a tick for each player who matters: Aura Points counts everyone's casts (weekly recap) and keeps
	 * the Mage's mana, both public. A cast the mixins did not report shows up here.
	 */
	public static void tickCasts(ServerPlayer p) {
		if (pollBroken) return;
		try {
			var data = AuraState.get(p.server).getOrCreate(p.getUUID());
			int casts = data.recap[com.toast.aurapoints.cosmetic.WeeklyRecap.CASTS];
			double mana = data.mageMana;
			Integer was = CASTS.put(p.getUUID(), casts);
			Double hadMana = MANA.put(p.getUUID(), mana);
			boolean cast = was != null && casts > was || hadMana != null && mana >= 0 && hadMana - mana >= 2;
			if (cast && p.server.getTickCount() - HEARD.getOrDefault(p.getUUID(), -100) > 2) cast(p, "Aura");
		} catch (Throwable t) {
			pollBroken = true;
			ClassesAddon.LOG.warn("[classes] cannot count Aura Points casts any more", t);
		}
	}

	public static void forgetCasts(java.util.UUID id) {
		HEARD.remove(id);
		CASTS.remove(id);
		MANA.remove(id);
	}

	/** Was the hit that is landing on {@code victim} right now an ability's? (Takes the mark away.) */
	public static boolean abilityHit(Entity victim) {
		try {
			return com.toast.aurapoints.ability.AuraAbilities.takeAbilityHit(victim);
		} catch (Throwable t) {
			return false;
		}
	}

	/** The same question without taking the mark away; Aura Points' own listener has to have run (it comes first). */
	public static boolean isAbilityHit(Entity victim) {
		try {
			return com.toast.aurapoints.ScreenFxHooks.isAbilityHit(victim);
		} catch (Throwable t) {
			return false;
		}
	}

	/** Not free to be sent somewhere: arena, duel, or an Aura Rift. */
	public static boolean busy(ServerPlayer p) {
		if (inArena(p) || inDuel(p)) return true;
		return p.level().dimension().location().toString().equals("aurapoints:rift");
	}
}
