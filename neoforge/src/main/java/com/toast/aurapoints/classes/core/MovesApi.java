package com.toast.aurapoints.classes.core;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The seam between the bare-hand moves (moves/) and the heist (heist/). The moves set {@link #impl}; the heist adds
 * {@link Hooks}. Neither package imports the other.
 */
public final class MovesApi {
	private MovesApi() {
	}

	/** Entity tags the moves respect. */
	public static final String TAG_NO_GRAB = "aurapoints.hands.nograb", TAG_NO_TAKEDOWN = "aurapoints.hands.notakedown";
	/** Cannot be brought down: hits only fill Balance, no damage from anything we do. */
	public static final String TAG_UNBEATABLE = "aurapoints.hands.unbeatable";

	public enum Kind { JAB, CROSS, HEAVY, FLYING_KICK, AXE_KICK, FINISHER, TAKEDOWN, SLAM, THROWN_BODY, WALL, ARROW,
		/** A hit of a class (classes/): shield, axe, slide, pan ... */
		CLASS }

	/** Techniques bought with heist cash. */
	public enum Technique { WALL_KICK, CATCH_ARROWS, RICOCHET }

	public interface Impl {
		/** 0..1, how close to staggered. */
		float balance(LivingEntity e);

		void addBalance(LivingEntity e, @Nullable ServerPlayer by, float amount);

		void stagger(LivingEntity e, int ticks);

		boolean staggered(LivingEntity e);

		/** What this player carries: a mob, a player or a Load's body; null = empty arms. */
		@Nullable
		Entity carried(ServerPlayer p);

		@Nullable
		Load load(ServerPlayer p);

		/** Is this entity being carried or flying from a throw? */
		boolean held(Entity e);

		/** Lets go of whatever they carry (dropped, not thrown) and gets them out of anyone's arms. */
		void release(ServerPlayer p);

		/** Forgets every move state of this player: string, guard, carry, stagger. For a run's start and end, a teleport ... */
		void reset(ServerPlayer p);

		/** Down on the ground: no moves, no jumping, crawling pose; others can grab them whatever their setting says. */
		void setDowned(ServerPlayer p, boolean down);

		boolean downed(ServerPlayer p);

		/** One hit by our own rules: enemy check, strength, no half second of being unhurtable, Balance, hooks. False = nothing happened. */
		default boolean hit(ServerPlayer p, LivingEntity e, Kind kind, float damage, float balance) {
			return false;
		}

		/** Sets somebody's speed as a push (knockback resistance counts, a player's own client is told). */
		default void shove(LivingEntity e, Vec3 velocity) {
		}

		/** They were just knocked away by {@code by}: a wall in the next moment hurts. */
		default void watch(LivingEntity e, ServerPlayer by) {
		}

		/** Knocked off their feet: on the ground for so long (bosses and unbeatable ones stay up). */
		default void trip(LivingEntity e, @Nullable ServerPlayer by, int ticks) {
		}

		/** Their stagger is over (a finisher used it up). */
		default void endStagger(LivingEntity e) {
		}

		/** The enemy or friend in front of this player, within arm's reach and a bit; null = nobody. */
		@Nullable
		default LivingEntity aimed(ServerPlayer p) {
			return null;
		}

		/** Shows a move on this player's body, for everybody around. */
		default void showMove(ServerPlayer p, com.toast.aurapoints.classes.moves.Move move, @Nullable Entity target) {
		}

		/** Able to do anything: alive, not staggered, not carried, not down, not riding. */
		default boolean able(ServerPlayer p) {
			return p.isAlive();
		}

		/** For tests and the dev command: does a move as if the key was pressed. */
		void perform(ServerPlayer p, String input);
	}

	public interface Hooks {
		/** May this mob be taken down from behind right now? null = no opinion (default rule: it has no target and faces away). */
		@Nullable
		default Boolean unaware(ServerPlayer p, LivingEntity e) {
			return null;
		}

		/** True = both hands count as empty, whatever this player holds (nothing in the pockets matters in there). */
		default boolean emptyHands(ServerPlayer p) {
			return false;
		}

		/** Return false to forbid {@code p} to grab {@code e} (any entity). */
		default boolean mayGrab(ServerPlayer p, Entity e) {
			return true;
		}

		/** Loads near this ray; the moves pick the best one. */
		default List<Load> loads(ServerPlayer p) {
			return List.of();
		}

		/** Just before a hit's damage; return the damage to deal (0 = Balance only). */
		default float damage(ServerPlayer p, LivingEntity e, Kind kind, float damage) {
			return damage;
		}

		/** A click on a staggered enemy, before the bare hands do their own finisher. True = dealt with. */
		default boolean finisher(ServerPlayer p, LivingEntity e) {
			return false;
		}

		/** After a hit landed. */
		default void onHit(ServerPlayer p, LivingEntity e, Kind kind) {
		}

		default void onParry(ServerPlayer p, @Nullable Entity attacker) {
		}

		default void onStagger(LivingEntity e, @Nullable ServerPlayer by) {
		}

		/** True = the hook dealt with it (the heist puts a guard to sleep); false = the moves deal their own damage. */
		default boolean onTakedown(ServerPlayer p, LivingEntity e) {
			return false;
		}

		default void onGrab(ServerPlayer p, Entity e) {
		}

		default void onThrow(ServerPlayer p, Entity e, Vec3 velocity) {
		}

		/** Something loud happened at {@code at} (0..1): a slam, a body into a wall. */
		default void onNoise(@Nullable ServerPlayer p, Vec3 at, float loud) {
		}
	}

	public static Impl impl;
	public static final List<Hooks> HOOKS = new ArrayList<>();

	/** Techniques a player owns: written by the heist's shop, read by the moves. */
	public static boolean has(ServerPlayer p, Technique t) {
		return Store.of(p).getCompound("techniques").getBoolean(t.name());
	}

	public static void give(ServerPlayer p, Technique t, boolean owned) {
		var tag = Store.of(p);
		var all = tag.getCompound("techniques");
		all.putBoolean(t.name(), owned);
		tag.put("techniques", all);
	}
}
