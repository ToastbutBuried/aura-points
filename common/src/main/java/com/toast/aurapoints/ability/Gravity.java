package com.toast.aurapoints.ability;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.arena.Duel;
import com.toast.aurapoints.arena.TrainingDummy;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.entity.SpiritBody;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Gravity aura: you decide where down is. Key 1: Shift (fall where you look), Anchor, Moonwalk. Key 2: Wrong Way (somebody else falls), Catch and Return
 * ({@link GravityShots}). Key 3: Moon, Flyby, Rolling Moon ({@link GravityMoon}). Passives Soft Landing and Inertia. Ultimate Re-entry ({@link GravityFlight}).
 * Players move on their own client: it falls, hangs and swings by the packets (FxPacket.GRAVITY, client/GravityFx) as fast as {@link #shiftSpeed} says; the server
 * only watches where they are and says when it is over. Whoever is thrown by it (Wrong Way, the moon) gets their velocity from here.
 * Nothing of it hits, moves or catches the shots of somebody of the own party ({@link Spirit#mayHurt}).
 * No block is placed or broken, no arrow or trident is lost, a boss is never moved. Everything ends on death, logout, another dimension or aura, a duel or
 * match beginning or ending, and server stop.
 */
public final class Gravity {

	private Gravity() {
	}

	static final int SEEN = 160;

	/** Blocks a tick at tick {@code age} of a Shift. The client moves its player by the same numbers. */
	public static double shiftSpeed(int age) {
		return Math.min(1.4, 0.35 + Math.max(0, age) * 0.07);
	}

	private static final class Shift {
		Vec3 dir, start, last;
		int t, total, slow;
	}

	private static final class Anchor {
		Vec3 at;
		int left, total;
	}

	private static final class Walk {
		int jumps, left, total, airTicks;
		boolean air, ground;
		double y;
	}

	/** Wrong Way before the flick: who, and where the caster looked. */
	private static final class Grab {
		LivingEntity e;
		Vec3 look;
		int left;
	}

	/** Somebody on their way: pushed every tick (Wrong Way) or thrown once (the moon). A block in the way hurts. */
	private static final class Fall {
		LivingEntity e;
		Vec3 dir, last;
		int t, ticks, slow;
		double factor, blocks;
		boolean thrown;
	}

	static final class State {
		/** Dead and back within one tick is another player object: nothing of it goes on for that one. */
		final ServerPlayer who;
		final ServerLevel level;
		final boolean duel;
		/** The aura they had when it began (a Black Mage can borrow a move). */
		final AuraType aura;
		Vec3 at;
		private Shift shift;
		private Anchor anchor;
		private Walk walk;
		private Grab grab;
		private int hang;
		private boolean floats, hadMayfly;
		private final List<Fall> falls = new ArrayList<>();
		GravityShots.Ring ring;
		final List<GravityShots.Shot> caught = new ArrayList<>();
		long keepUntil;
		int lastCatchSound;
		final List<GravityShots.Rain> rains = new ArrayList<>();
		GravityMoon.Moon moon;
		GravityMoon.Roll roll;
		GravityMoon.Swing swing;
		GravityFlight.Flight flight;

		State(ServerPlayer p) {
			who = p;
			level = p.serverLevel();
			duel = Duel.isIn(p);
			aura = AuraState.get(p.getServer()).getOrCreate(p.getUUID()).aura;
			at = p.position();
		}

		boolean empty() {
			return shift == null && anchor == null && walk == null && grab == null && hang <= 0 && falls.isEmpty() && ring == null && caught.isEmpty() && rains.isEmpty()
					&& moon == null && roll == null && swing == null && flight == null;
		}
	}

	/** The blocks flown in each of the last ticks (Inertia). */
	private static final class Motion {
		final float[] ring;
		int i, sent;
		double sum;
		Vec3 last;
		ServerLevel level;

		Motion(int ticks) {
			ring = new float[ticks];
		}
	}

	private static final Map<UUID, State> STATES = new HashMap<>();
	private static final Map<UUID, Motion> MOTION = new HashMap<>();
	/** DEV ONLY: players without a client of their own; the server moves them as the client would. */
	private static final Set<UUID> DRIVEN = new HashSet<>();

	// ---------------------------------------------------------------
	// Helpers
	// ---------------------------------------------------------------

	static State state(ServerPlayer p) {
		return STATES.computeIfAbsent(p.getUUID(), k -> new State(p));
	}

	static State has(Entity e) {
		return STATES.isEmpty() || !(e instanceof ServerPlayer) ? null : STATES.get(e.getUUID());
	}

	static boolean driven(ServerPlayer p) {
		return !DRIVEN.isEmpty() && DRIVEN.contains(p.getUUID());
	}

	static void tell(ServerPlayer p, ServerLevel level, Vec3 at, String text) {
		boolean self = false;
		for (ServerPlayer o : level.players()) {
			if (o != p && o.distanceToSqr(at) > SEEN * SEEN) continue;
			NetworkHandler.sendFx(o, FxPacket.GRAVITY, p.getId(), text);
			self |= o == p;
		}
		if (!self) own(p, text);
	}

	static void tell(ServerPlayer p, String text) {
		tell(p, p.serverLevel(), p.position(), text);
	}

	static void own(ServerPlayer p, String text) {
		NetworkHandler.sendFx(p, FxPacket.GRAVITY, p.getId(), text);
	}

	static void gesture(ServerPlayer p, int variant) {
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_GRAVITY, variant);
	}

	static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		Spirit.sound(level, null, at, sound, volume, pitch);
	}

	static Vec3 flat(Vec3 v) {
		Vec3 f = new Vec3(v.x, 0, v.z);
		return f.lengthSqr() < 1.0e-6 ? new Vec3(0, 0, 1) : f.normalize();
	}

	static String xyz(Vec3 v) {
		return Spirit.xyz(v);
	}

	/** Who the crosshair is on, no wall in between. */
	static LivingEntity look(ServerPlayer p, double range, float wide) {
		Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(range));
		Vec3 wall = clip(p, eye, end).getLocation();
		var hit = ProjectileUtil.getEntityHitResult(p.serverLevel(), p, eye, wall, new AABB(eye, wall).inflate(1.5), e -> e != p && Spirit.mayHurt(p, e), wide);
		return hit != null && hit.getEntity() instanceof LivingEntity e ? e : null;
	}

	/** Handhelds.enemies without the own party. */
	static List<LivingEntity> enemies(ServerPlayer p, ServerLevel level, Vec3 c, double r) {
		List<LivingEntity> found = Handhelds.enemies(p, level, c, r);
		found.removeIf(e -> !Spirit.mayHurt(p, e));
		return found;
	}

	static HitResult clip(Entity who, Vec3 from, Vec3 to) {
		return who.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, who));
	}

	/** Nothing of this aura moves them: bosses, the dummies, an empty body, somebody at anchor. */
	static boolean fixed(LivingEntity e) {
		return TimeScale.isBoss(e) || e instanceof TrainingDummy || e instanceof SpiritBody || anchored(e);
	}

	/** Hits in quick succession must not swallow each other, and their own knockback must not carry anybody off. */
	static boolean burst(ServerPlayer p, LivingEntity e, float damage, Vec3 from) {
		e.invulnerableTime = 0;
		HitOrigin.mark(e, from);
		Vec3 going = e.getDeltaMovement();
		boolean hit = Handhelds.hurt(p, e, damage);
		if (hit && e.isAlive()) e.setDeltaMovement(going);
		return hit;
	}

	static void push(LivingEntity e, Vec3 by) {
		if (fixed(e)) return;
		e.setDeltaMovement(by);
		e.hurtMarked = true;
	}

	/** Blocks right in front of them that way; a step they can take is none. */
	private static boolean blocked(LivingEntity e, Vec3 dir) {
		double x = Math.abs(dir.x) < 0.2 ? 0 : dir.x, y = Math.abs(dir.y) < 0.2 ? 0 : dir.y, z = Math.abs(dir.z) < 0.2 ? 0 : dir.z;
		AABB to = e.getBoundingBox().deflate(1.0e-3).move(x * 0.35, y * 0.35, z * 0.35);
		if (!solid(e, to)) return false;
		return y != 0 || !e.onGround() || solid(e, to.move(0, Math.max(0.1, e.maxUpStep()) + 0.01, 0));
	}

	private static boolean solid(Entity e, AABB box) {
		return e.level().getBlockCollisions(e, box).iterator().hasNext();
	}

	/** Held by something else: whatever carries them stops. */
	private static boolean held(ServerPlayer p) {
		return Stun.isBusy(p) || IceSpike.isFrozen(p) || Entanglement.isEntangled(p) || Rooted.isRooted(p) || Duel.holdsStill(p);
	}

	/** Standing on nothing: a server that forbids flying must not throw them out for it (their client is not told). */
	static void floats(ServerPlayer p, State s) {
		boolean on = s.shift != null || s.anchor != null || s.hang > 0 || s.swing != null || s.flight != null;
		if (on == s.floats) {
			if (on && !p.getAbilities().mayfly) p.getAbilities().mayfly = true;
			return;
		}
		s.floats = on;
		if (on) {
			s.hadMayfly = p.getAbilities().mayfly;
			p.getAbilities().mayfly = true;
		} else if (!s.hadMayfly && !p.isCreative() && !p.isSpectator()) p.getAbilities().mayfly = false;
	}

	// ---------------------------------------------------------------
	// Key 1: Shift, Anchor, Moonwalk
	// ---------------------------------------------------------------

	static boolean shift(ServerPlayer p, long now, CastMode mode) {
		State had = has(p);
		// (the stop is the press itself: pressed)
		if (had != null && had.anchor != null) return false;
		if (had != null && had.shift != null && mode != CastMode.SNEAK) return false;
		boolean stopped = had != null && had.shift != null;
		if (!stopped && !AuraAbilities.checkCooldown(p, Ability.SHIFT, Ability.SHIFT.cooldownTicks(), now)) return false;
		if (p.isPassenger()) return Spirit.no(p, "Get off first.");
		return switch (mode) {
			case SNEAK -> anchor(p, now);
			case CHARGED -> walk(p, now);
			default -> fall(p, now);
		};
	}

	private static boolean fall(ServerPlayer p, long now) {
		Vec3 dir = p.getLookAngle();
		if (p.onGround() && dir.y < 0) {
			if (dir.y < -0.6) return Spirit.no(p, "The ground is in the way.");
			dir = flat(dir);
		}
		if (blocked(p, dir)) return Spirit.no(p, "Something is in the way.");
		State s = state(p);
		s.hang = 0;
		endSwing(p, s);
		Shift f = s.shift = new Shift();
		f.dir = dir;
		f.start = f.last = p.position();
		f.total = Math.max(5, AuraConfig.GRAVITY_SHIFT_TICKS);
		p.stopFallFlying();
		floats(p, s);
		tellShift(p, s, f.total);
		gesture(p, BendingAnimPacket.GRAVITY_SHIFT);
		sound(s.level, p.position(), AuraSounds.GRAVITY_SHIFT.value(), 1f, 1f);
		Casts.used(p, Ability.SHIFT, now, 1.0);
		return true;
	}

	private static void tellShift(ServerPlayer p, State s, int left) {
		tell(p, s.level, p.position(), "shift," + left + "," + s.shift.total + "," + xyz(s.shift.dir));
	}

	private static void endShift(ServerPlayer p, State s) {
		if (s.shift == null) return;
		tellShift(p, s, 0);
		s.shift = null;
		// (as their client does: half the speed is left)
		if (driven(p)) p.setDeltaMovement(p.getDeltaMovement().scale(0.5));
		floats(p, s);
		if (p.isAlive()) Earth.safeFall(p);
	}

	private static void stop(ServerPlayer p, State s) {
		endShift(p, s);
		s.hang = Math.max(1, AuraConfig.GRAVITY_SHIFT_HANG_TICKS);
		if (driven(p)) p.setDeltaMovement(Vec3.ZERO);
		floats(p, s);
		tell(p, "stop," + s.hang);
		sound(s.level, p.position(), AuraSounds.GRAVITY_STOP.value(), 1f, 1f);
	}

	private static void tickShift(ServerPlayer p, State s) {
		Shift f = s.shift;
		Vec3 at = p.position();
		double went = at.subtract(f.last).dot(f.dir), wanted = f.t == 0 ? 0 : shiftSpeed(f.t - 1);
		f.last = at;
		p.fallDistance = 0;
		// in front of a block, or nothing for a while (their client stopped, or its packets are late)
		f.slow = went < 0.35 * wanted ? f.slow + 1 : 0;
		if (f.t >= f.total || at.subtract(f.start).dot(f.dir) >= Math.max(1, AuraConfig.GRAVITY_SHIFT_RANGE) || p.isPassenger() || p.isFallFlying() || held(p)
				|| f.slow >= 3 && blocked(p, f.dir) || f.slow >= 10) {
			endShift(p, s);
			return;
		}
		double speed = shiftSpeed(f.t);
		AABB way = p.getBoundingBox().expandTowards(f.dir.scale(speed * 0.6)).inflate(0.15);
		for (LivingEntity e : s.level.getEntitiesOfClass(LivingEntity.class, way, e -> Spirit.mayHurt(p, e))) {
			float bonus = takeInertia(p);
			burst(p, e, AuraConfig.GRAVITY_SHIFT_SLAM_DAMAGE + bonus, at.add(0, 0.9, 0));
			push(e, f.dir.scale(Math.max(0, AuraConfig.GRAVITY_SHIFT_SLAM_PUSH)).add(0, 0.25, 0));
			tell(p, "slam," + e.getId() + "," + xyz(AuraFx.chest(e)));
			sound(s.level, e.position(), AuraSounds.GRAVITY_SLAM.value(), 1f, 1f);
			endShift(p, s);
			return;
		}
		if (driven(p)) p.setDeltaMovement(f.dir.scale(speed));
		f.t++;
		if (f.t % 20 == 0 && f.t < f.total) tellShift(p, s, f.total - f.t);
	}

	private static boolean anchor(ServerPlayer p, long now) {
		State s = state(p);
		endShift(p, s);
		endSwing(p, s);
		s.hang = 0;
		Anchor a = s.anchor = new Anchor();
		a.at = p.position();
		a.left = a.total = Math.max(10, AuraConfig.GRAVITY_ANCHOR_TICKS);
		p.stopFallFlying();
		p.setDeltaMovement(Vec3.ZERO);
		p.hurtMarked = true;
		floats(p, s);
		tellAnchor(p, s);
		gesture(p, BendingAnimPacket.GRAVITY_ANCHOR);
		sound(s.level, a.at, AuraSounds.GRAVITY_ANCHOR.value(), 1f, 1f);
		Casts.used(p, Ability.SHIFT, now, AuraConfig.GRAVITY_ANCHOR_COOLDOWN_FACTOR);
		return true;
	}

	private static void tellAnchor(ServerPlayer p, State s) {
		tell(p, s.level, s.anchor.at, "anchor," + Math.max(0, s.anchor.left) + "," + s.anchor.total + "," + xyz(s.anchor.at));
	}

	private static void endAnchor(ServerPlayer p, State s) {
		if (s.anchor == null) return;
		s.anchor.left = 0;
		tellAnchor(p, s);
		sound(s.level, s.anchor.at, AuraSounds.GRAVITY_ANCHOR_OFF.value(), 0.8f, 1f);
		s.anchor = null;
		floats(p, s);
		if (p.isAlive()) Earth.safeFall(p);
	}

	private static void tickAnchor(ServerPlayer p, State s) {
		Anchor a = s.anchor;
		p.fallDistance = 0;
		double off = p.position().distanceTo(a.at);
		// (further than any push: they were teleported)
		if (--a.left <= 0 || p.isPassenger() || off > 10) {
			endAnchor(p, s);
			return;
		}
		hold(p, a.at, a.left);
		if (a.left % 20 == 0) tellAnchor(p, s);
	}

	/** Where they are is where they stay; their own client holds still, this is for what the server did to them. */
	static void hold(ServerPlayer p, Vec3 at, int t) {
		p.setDeltaMovement(Vec3.ZERO);
		double off = p.position().distanceTo(at);
		if (off > (driven(p) ? 0.01 : 0.6) && (driven(p) || t % 4 == 0)) place(p, at);
	}

	/** Somewhere else in the same world, their view untouched. */
	static void place(ServerPlayer p, Vec3 at) {
		if (driven(p)) {
			Spirit.move(p, at);
			return;
		}
		p.stopRiding();
		p.connection.teleport(at.x, at.y, at.z, p.getYRot(), p.getXRot(), java.util.EnumSet.of(RelativeMovement.X_ROT, RelativeMovement.Y_ROT));
		p.setDeltaMovement(Vec3.ZERO);
	}

	private static boolean walk(ServerPlayer p, long now) {
		State s = state(p);
		Walk w = s.walk = new Walk();
		w.jumps = Math.max(1, AuraConfig.GRAVITY_WALK_JUMPS);
		w.left = w.total = Math.max(20, AuraConfig.GRAVITY_WALK_TICKS);
		w.y = p.getY();
		w.ground = p.onGround();
		tellWalk(p, s);
		gesture(p, BendingAnimPacket.GRAVITY_WALK);
		Casts.used(p, Ability.SHIFT, now, AuraConfig.GRAVITY_WALK_COOLDOWN_FACTOR);
		return true;
	}

	private static void tellWalk(ServerPlayer p, State s) {
		tell(p, s.level, p.position(), "walk," + s.walk.jumps + "," + Math.max(0, s.walk.left));
	}

	private static void endWalk(ServerPlayer p, State s) {
		if (s.walk == null) return;
		s.walk = null;
		tell(p, s.level, p.position(), "walk,0,0");
		if (p.isAlive()) Earth.safeFall(p);
	}

	private static void tickWalk(ServerPlayer p, State s) {
		Walk w = s.walk;
		w.left--;
		double up = p.getY() - w.y;
		w.y = p.getY();
		boolean busy = s.shift != null || s.anchor != null || s.swing != null || p.isPassenger() || p.isFallFlying();
		if (w.air) {
			w.airTicks++;
			p.fallDistance = 0;
			if (busy || p.isInWater()) w.air = false;
			else if (w.airTicks > 2 && p.onGround()) {
				w.air = false;
				land(p, s);
			} else if (w.airTicks > 160) w.air = false;
		} else if (!busy && w.jumps > 0 && w.ground && !p.onGround() && up > 0.1) {
			w.air = true;
			w.airTicks = 0;
			w.jumps--;
			tellWalk(p, s);
			sound(s.level, p.position(), AuraSounds.GRAVITY_WALK_JUMP.value(), 1f, 1f);
		}
		w.ground = p.onGround();
		if (!w.air && (w.jumps <= 0 || w.left <= 0)) endWalk(p, s);
		else if (w.left > 0 && w.left % 20 == 0) tellWalk(p, s);
	}

	private static void land(ServerPlayer p, State s) {
		double r = Math.max(0.5, AuraConfig.GRAVITY_WALK_RADIUS);
		Vec3 at = p.position();
		for (LivingEntity e : enemies(p, s.level, at.add(0, 0.9, 0), r)) {
			burst(p, e, AuraConfig.GRAVITY_WALK_DAMAGE, at);
			Vec3 v = e.getDeltaMovement();
			push(e, new Vec3(v.x, Math.max(0, AuraConfig.GRAVITY_WALK_POP), v.z));
		}
		tell(p, "land," + xyz(at) + "," + Spirit.num(r));
		sound(s.level, at, AuraSounds.GRAVITY_WALK_LAND.value(), 1f, 1f);
	}

	/** The moon takes over: no Shift, no Anchor any more. */
	static void endForSwing(ServerPlayer p, State s) {
		endShift(p, s);
		endAnchor(p, s);
		s.hang = 0;
	}

	static void endSwing(ServerPlayer p, State s) {
		if (s.swing == null) return;
		s.swing = null;
		floats(p, s);
		if (p.isAlive()) Earth.safeFall(p);
	}

	// ---------------------------------------------------------------
	// Key 2: Wrong Way (Catch and Return: GravityShots)
	// ---------------------------------------------------------------

	static boolean wrongWay(ServerPlayer p, long now, CastMode mode) {
		if (mode == CastMode.SNEAK) return GravityShots.giveBack(p);
		if (!AuraAbilities.checkCooldown(p, Ability.WRONG_WAY, Ability.WRONG_WAY.cooldownTicks(), now)) return false;
		if (mode == CastMode.CHARGED) return GravityShots.open(p, now);
		State had = has(p);
		if (had != null && had.grab != null) return false;
		LivingEntity e = look(p, Math.max(2, AuraConfig.GRAVITY_WRONG_RANGE), 0.4f);
		if (e == null) return Spirit.no(p, "Nobody there.");
		State s = state(p);
		tell(p, "grab," + e.getId());
		gesture(p, BendingAnimPacket.GRAVITY_WRONG);
		sound(s.level, e.position(), AuraSounds.GRAVITY_GRAB.value(), 1f, 1f);
		if (fixed(e)) crash(p, s, e, 0, AuraConfig.GRAVITY_WRONG_BOSS_DAMAGE);
		else {
			Grab g = s.grab = new Grab();
			g.e = e;
			g.look = p.getLookAngle();
			g.left = Math.max(1, AuraConfig.GRAVITY_WRONG_FLICK_TICKS);
		}
		Casts.used(p, Ability.WRONG_WAY, now, 1.0);
		return true;
	}

	private static void tickGrab(ServerPlayer p, State s) {
		Grab g = s.grab;
		if (!g.e.isAlive() || g.e.level() != s.level || !Spirit.mayHurt(p, g.e)) {
			tell(p, "wrong," + g.e.getId() + ",0,0,0,0");
			s.grab = null;
			return;
		}
		Vec3 look = p.getLookAngle();
		double degrees = Math.toDegrees(Math.acos(Mth.clamp(look.dot(g.look), -1, 1)));
		if (!(g.e instanceof ServerPlayer)) g.e.setDeltaMovement(Vec3.ZERO);
		if (--g.left > 0 && degrees < 25) return;
		s.grab = null;
		Vec3 dir;
		if (degrees >= Math.max(0.5, AuraConfig.GRAVITY_WRONG_FLICK_DEGREES)) {
			// the way the view went, as it looks on their screen
			Vec3 way = look.subtract(g.look.scale(look.dot(g.look)));
			dir = way.lengthSqr() < 1.0e-8 ? g.look : way.normalize();
		} else dir = AuraFx.chest(g.e).subtract(p.getEyePosition()).normalize();
		// away from you or aside is along the ground, not into it
		if (g.e.onGround() && dir.y < 0 && dir.y > -0.6) dir = flat(dir);
		wrong(p, s, g.e, dir);
	}

	private static void wrong(ServerPlayer p, State s, LivingEntity e, Vec3 dir) {
		if (fixed(e)) return;
		s.falls.removeIf(f -> f.e == e);
		if (e.isPassenger()) e.stopRiding();
		Fall f = new Fall();
		f.e = e;
		f.dir = dir;
		f.last = e.position();
		boolean player = e instanceof ServerPlayer;
		f.ticks = Math.max(1, player ? AuraConfig.GRAVITY_WRONG_PLAYER_TICKS : AuraConfig.GRAVITY_WRONG_TICKS);
		f.factor = player ? Mth.clamp(AuraConfig.GRAVITY_WRONG_PLAYER_SPEED, 0, 1) : 1;
		s.falls.add(f);
		tellFall(p, s, f);
		sound(s.level, e.position(), AuraSounds.GRAVITY_WRONG.value(), 1f, 1f);
	}

	private static void tellFall(ServerPlayer p, State s, Fall f) {
		tell(p, s.level, f.e.position(), "wrong," + f.e.getId() + "," + Math.max(0, f.ticks - f.t) + "," + xyz(f.dir));
	}

	/** Thrown (the moon lets go of them): a block in their way hurts as with Wrong Way. */
	static void thrown(State s, LivingEntity e, Vec3 by) {
		if (fixed(e) || by.lengthSqr() < 1.0e-6) return;
		push(e, by);
		s.falls.removeIf(f -> f.e == e);
		Fall f = new Fall();
		f.e = e;
		f.dir = by.normalize();
		f.last = e.position();
		f.ticks = 20;
		f.thrown = true;
		s.falls.add(f);
	}

	/** True: it is over. */
	private static boolean tickFall(ServerPlayer p, State s, Fall f) {
		LivingEntity e = f.e;
		if (!e.isAlive() || e.level() != s.level || !Spirit.mayHurt(p, e)) {
			if (!f.thrown) tell(p, s.level, f.last, "wrong," + e.getId() + ",0," + xyz(f.dir));
			return true;
		}
		double went = e.position().subtract(f.last).dot(f.dir);
		f.last = e.position();
		if (went > 0 && went < 4) f.blocks += went;
		f.slow = went < 0.05 ? f.slow + 1 : 0;
		e.fallDistance = 0;
		if (blocked(e, f.dir)) {
			crash(p, s, e, f.blocks, damage(f.blocks));
			return over(p, s, f);
		}
		if (!f.thrown && f.t > 0) {
			AABB box = e.getBoundingBox().inflate(0.25);
			for (LivingEntity o : s.level.getEntitiesOfClass(LivingEntity.class, box, o -> o != e && Spirit.mayHurt(p, o))) {
				crash(p, s, e, f.blocks, damage(f.blocks));
				crash(p, s, o, f.blocks, damage(f.blocks));
				return over(p, s, f);
			}
		}
		if (f.t >= f.ticks || f.slow > 8 || fixed(e)) {
			f.t = f.ticks;
			if (!f.thrown) {
				if (!(e instanceof ServerPlayer)) e.setDeltaMovement(e.getDeltaMovement().scale(0.6));
				tellFall(p, s, f);
			}
			return true;
		}
		if (!f.thrown) push(e, f.dir.scale(shiftSpeed(f.t) * f.factor));
		f.t++;
		if (!f.thrown && f.t % 20 == 0 && f.t < f.ticks) tellFall(p, s, f);
		return false;
	}

	private static boolean over(ServerPlayer p, State s, Fall f) {
		f.t = f.ticks;
		if (!f.thrown) tellFall(p, s, f);
		push(f.e, Vec3.ZERO);
		return true;
	}

	private static float damage(double blocks) {
		return (float) Math.min(AuraConfig.GRAVITY_WRONG_MAX_DAMAGE, AuraConfig.GRAVITY_WRONG_DAMAGE + blocks * AuraConfig.GRAVITY_WRONG_BLOCK_DAMAGE);
	}

	private static void crash(ServerPlayer p, State s, LivingEntity e, double blocks, float damage) {
		Vec3 at = AuraFx.chest(e);
		burst(p, e, damage, p.position());
		tell(p, s.level, at, "crash," + e.getId() + "," + xyz(at) + "," + Spirit.num(blocks));
		sound(s.level, at, AuraSounds.GRAVITY_CRASH.value(), 1f, 1f);
	}

	// ---------------------------------------------------------------
	// Key 3 (GravityMoon) and the Ultimate (GravityFlight)
	// ---------------------------------------------------------------

	static boolean moon(ServerPlayer p, long now, CastMode mode) {
		return switch (mode) {
			case SNEAK -> GravityMoon.flyby(p, now);
			case CHARGED -> GravityMoon.roll(p, now);
			default -> GravityMoon.rise(p, now);
		};
	}

	static boolean reEntry(ServerPlayer p, long now) {
		return GravityFlight.start(p, now);
	}

	/** They are about to leave the ground for good: nothing else carries on with their body. */
	static void endMoves(ServerPlayer p, State s) {
		endShift(p, s);
		endAnchor(p, s);
		endWalk(p, s);
		endSwing(p, s);
		s.hang = 0;
		if (s.grab != null) tell(p, "wrong," + s.grab.e.getId() + ",0,0,0,0");
		s.grab = null;
		GravityShots.close(p, s);
	}

	// ---------------------------------------------------------------
	// What the rest of the mod asks
	// ---------------------------------------------------------------

	/** An Ability key goes down: while they fall or hang at anchor key 1 ends that at once, on the press. True = the press is used up. */
	public static boolean pressed(ServerPlayer p, Ability a, boolean sneak) {
		State s = has(p);
		if (s == null) return false;
		if (s.flight != null) return true;
		if (a != Ability.SHIFT) return false;
		if (s.shift != null) {
			// (a sneak press is the Anchor, which stops them itself)
			if (sneak) return false;
			stop(p, s);
			return true;
		}
		if (s.anchor != null) {
			endAnchor(p, s);
			return true;
		}
		return false;
	}

	static boolean refuses(ServerPlayer p) {
		return gone(p);
	}

	/** Up in the sky (Re-entry): not there for anybody, and no hands. */
	public static boolean gone(Entity e) {
		State s = has(e);
		return s != null && s.flight != null;
	}

	/** Nailed in place: no knockback either. */
	public static boolean anchored(Entity e) {
		State s = has(e);
		return s != null && s.anchor != null;
	}

	public static void aim(ServerPlayer p, double dx, double dz) {
		State s = has(p);
		if (s != null && s.flight != null) GravityFlight.aim(s.flight, dx, dz);
	}

	/** Attack or the Ultimate key: down now. False = they are not up there. */
	public static boolean drop(ServerPlayer p) {
		State s = has(p);
		if (s == null || s.flight == null) return false;
		s.flight.drop = true;
		return true;
	}

	/** What is left of a hit: 0 = nothing. */
	public static float onIncoming(LivingEntity victim, DamageSource source, float amount) {
		if (!(victim instanceof ServerPlayer p) || p.getServer() == null) return amount;
		if (gone(p)) return source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) ? amount : 0;
		boolean fall = source.is(DamageTypeTags.IS_FALL), wall = source.is(DamageTypes.FLY_INTO_WALL);
		if (!fall && !wall || !AuraAbilities.hasAbility(AuraState.get(p.getServer()).getOrCreate(p.getUUID()), Ability.SOFT_LANDING)) return amount;
		if (wall) {
			State s = has(p);
			return s != null && s.floats ? 0 : amount;
		}
		return (float) (amount * (1 - Mth.clamp(AuraConfig.GRAVITY_SOFT_FALL_REDUCTION, 0, 1)));
	}

	/** Inertia: what a melee hit gets on top. */
	public static float onHit(ServerPlayer attacker, float amount, boolean melee) {
		return melee && amount > 0 ? amount + takeInertia(attacker) : amount;
	}

	private static float inertia(Motion m) {
		return (float) Mth.clamp(m.sum * AuraConfig.GRAVITY_INERTIA_DAMAGE, 0, Math.max(0, AuraConfig.GRAVITY_INERTIA_MAX));
	}

	/** What they have saved up, used up by this. */
	private static float takeInertia(ServerPlayer p) {
		Motion m = MOTION.isEmpty() ? null : MOTION.get(p.getUUID());
		if (m == null) return 0;
		float bonus = inertia(m);
		java.util.Arrays.fill(m.ring, 0);
		m.sum = 0;
		tellInertia(p, m, 0);
		return bonus;
	}

	private static void tellInertia(ServerPlayer p, Motion m, float bonus) {
		int tenths = bonus < 1 ? 0 : Math.round(bonus * 10);
		if (tenths == m.sent) return;
		m.sent = tenths;
		own(p, "inertia," + tenths);
	}

	public static void tickPassives(ServerPlayer p, AuraPlayerData data, long now) {
		if (!AuraAbilities.hasAbility(data, Ability.INERTIA)) {
			if (!MOTION.isEmpty()) {
				Motion had = MOTION.remove(p.getUUID());
				if (had != null) tellInertia(p, had, 0);
			}
			return;
		}
		int ticks = Mth.clamp(AuraConfig.GRAVITY_INERTIA_TICKS, 1, 400);
		Motion m = MOTION.get(p.getUUID());
		if (m == null || m.ring.length != ticks) MOTION.put(p.getUUID(), m = new Motion(ticks));
		Vec3 at = p.position();
		double far = m.last == null || m.level != p.serverLevel() ? 0 : at.distanceTo(m.last);
		m.last = at;
		m.level = p.serverLevel();
		// falling or flung: not on foot, not on wings, not carried; a jump of the position is a teleport
		State s = has(p);
		boolean flying = s != null && (s.shift != null || s.swing != null) || !p.onGround() && !p.isFallFlying() && !p.getAbilities().flying && !p.isInWater() && !p.onClimbable();
		if (!flying || p.isPassenger() || far > 4.5 || s != null && (s.flight != null || s.anchor != null)) far = 0;
		m.i = (m.i + 1) % ticks;
		m.sum = Math.max(0, m.sum - m.ring[m.i]) + far;
		m.ring[m.i] = (float) far;
		if (now % 2 == 0) tellInertia(p, m, inertia(m));
	}

	// ---------------------------------------------------------------
	// Lifecycle
	// ---------------------------------------------------------------

	public static void tickAll(MinecraftServer server) {
		GravityShots.prune();
		if (STATES.isEmpty()) return;
		long now = server.getTickCount();
		for (UUID id : new ArrayList<>(STATES.keySet())) {
			State s = STATES.get(id);
			if (s == null) continue;
			ServerPlayer p = Handhelds.player(server, id);
			try {
				AuraPlayerData data = AuraState.get(server).getOrCreate(id);
				if (p == null || p != s.who || p.isRemoved() || !p.isAlive() || p.serverLevel() != s.level || Duel.isIn(p) != s.duel || data.aura != s.aura || data.locked
						|| AuraAbilities.allLocked || p.isSpectator()) drop(p, id, s, true);
				else tick(p, s, now);
			} catch (Exception e) {
				AuraPoints.LOGGER.error("Gravity failed", e);
				drop(p, id, s, true);
			}
		}
	}

	private static void tick(ServerPlayer p, State s, long now) {
		s.at = p.position();
		if (s.flight != null) GravityFlight.tick(p, s, now);
		if (s.shift != null) tickShift(p, s);
		if (s.anchor != null) tickAnchor(p, s);
		if (s.hang > 0) {
			p.fallDistance = 0;
			if (driven(p)) p.setDeltaMovement(Vec3.ZERO);
			if (--s.hang <= 0) {
				floats(p, s);
				Earth.safeFall(p);
			}
		}
		if (s.walk != null) tickWalk(p, s);
		if (s.grab != null) tickGrab(p, s);
		if (!s.falls.isEmpty()) for (Fall f : new ArrayList<>(s.falls)) if (tickFall(p, s, f)) s.falls.remove(f);
		GravityShots.tick(p, s, now);
		GravityMoon.tick(p, s, now);
		if (s.empty()) {
			floats(p, s);
			STATES.remove(p.getUUID(), s);
		}
	}

	/** Whatever they have running ends. {@code p} may be null. {@code cool}: a moon that was up starts its cooldown. */
	private static void drop(ServerPlayer p, UUID id, State s, boolean cool) {
		STATES.remove(id, s);
		GravityShots.letGo(p, s);
		GravityMoon.drop(p, s, cool);
		if (p == null) return;
		if (s.flight != null) GravityFlight.end(p, s);
		endMoves(p, s);
		floats(p, s);
		tell(p, s.level, s.at, "over");
		if (p.serverLevel() != s.level) tell(p, "over");
	}

	/** An arena or duel beginning, another dimension: gone at once. */
	public static void forget(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s != null) drop(p, p.getUUID(), s, false);
		Motion m = MOTION.remove(p.getUUID());
		if (m != null) tellInertia(p, m, 0);
	}

	/** Logging out is no way round the moon's cooldown. */
	public static void logout(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s != null) drop(p, p.getUUID(), s, true);
		MOTION.remove(p.getUUID());
		DRIVEN.remove(p.getUUID());
	}

	/** Stun, freeze, a root (Stun.breakHolds): what they hold with their own strength stops. */
	static void breakHolds(ServerPlayer p) {
		State s = has(p);
		if (s == null || s.flight != null) return;
		endShift(p, s);
		endAnchor(p, s);
		if (s.grab != null) {
			tell(p, "wrong," + s.grab.e.getId() + ",0,0,0,0");
			s.grab = null;
		}
		GravityShots.close(p, s);
	}

	public static void clearAll(MinecraftServer server) {
		for (UUID id : new ArrayList<>(STATES.keySet())) drop(server == null ? null : Handhelds.player(server, id), id, STATES.get(id), false);
		STATES.clear();
		MOTION.clear();
		DRIVEN.clear();
		GravityShots.clear();
	}

	// ---------------------------------------------------------------
	// For the dev test
	// ---------------------------------------------------------------

	/** The server moves this player as their client would. */
	public static void devDrive(ServerPlayer p, boolean on) {
		if (on) DRIVEN.add(p.getUUID());
		else DRIVEN.remove(p.getUUID());
	}

	/** What a player has running, "" = nothing: "shift anchor hang walk grab falls=1 ring caught=2 rain moon roll swing flight". */
	public static String devState(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s == null) return "";
		List<String> on = new ArrayList<>();
		if (s.shift != null) on.add("shift");
		if (s.anchor != null) on.add("anchor");
		if (s.hang > 0) on.add("hang");
		if (s.walk != null) on.add("walk" + s.walk.jumps);
		if (s.grab != null) on.add("grab");
		if (!s.falls.isEmpty()) on.add("falls=" + s.falls.size());
		if (s.ring != null) on.add("ring");
		if (!s.caught.isEmpty()) on.add("caught=" + s.caught.size());
		if (!s.rains.isEmpty()) on.add("rain");
		if (s.moon != null) on.add("moon");
		if (s.roll != null) on.add("roll");
		if (s.swing != null) on.add("swing");
		if (s.flight != null) on.add("flight");
		return String.join(" ", on);
	}

	public static float devInertia(ServerPlayer p) {
		Motion m = MOTION.get(p.getUUID());
		return m == null ? 0 : inertia(m);
	}

	/** Players and entities still remembered: states, inertia, held and harmless shots. */
	public static String devSizes() {
		return STATES.size() + " " + MOTION.size() + " " + GravityShots.devSizes();
	}

	public static Vec3 devMoon(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		return s == null || s.moon == null ? null : s.moon.at;
	}
}
