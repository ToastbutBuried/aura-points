package com.toast.aurapoints.ability;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.BendingAnimPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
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

/** Gravity's key 3: Moon, Flyby (a swing round it) and Rolling Moon. One moon or rolling moon per player; the key's cooldown starts when it is gone. */
final class GravityMoon {

	private GravityMoon() {
	}

	/** At most this many shots and mobs go round one moon at a time. */
	private static final int MOST = 24;

	/** A shot on its way round: it doesn't tick, we move it. */
	private static final class Bent {
		Projectile s;
		Vec3 axis, arm;
		double turned, speed;
	}

	/** A mob on its way round. */
	private static final class Orbit {
		LivingEntity e;
		double angle;
		int t, way;
	}

	static final class Moon {
		Vec3 at;
		int left, total, uses;
		long swung = -1000;
		private final List<Bent> shots = new ArrayList<>();
		private final List<Orbit> mobs = new ArrayList<>();
		/** Mobs that had their turn, and players with the ticks they were pulled. */
		private final Set<UUID> done = new HashSet<>();
		private final Map<UUID, Integer> pulled = new HashMap<>();
	}

	static final class Roll {
		int id, t;
		Vec3 at, dir;
		double went, range, size;
		private final Set<UUID> hit = new HashSet<>();
	}

	static final class Swing {
		GravitySwing way;
		int left, total;
	}

	private static int ids;

	static void tick(ServerPlayer p, Gravity.State s, long now) {
		if (s.swing != null) tickSwing(p, s);
		if (s.moon != null) tickMoon(p, s, now);
		if (s.roll != null && tickRoll(p, s)) {
			s.roll = null;
			Casts.used(p, Ability.MOON, now, AuraConfig.GRAVITY_ROLL_COOLDOWN_FACTOR);
		}
	}

	/** Everything of it ends at once. {@code p} may be null. */
	static void drop(ServerPlayer p, Gravity.State s, boolean cool) {
		boolean up = s.moon != null || s.roll != null;
		if (s.moon != null) {
			for (Bent b : s.moon.shots) GravityShots.fall(b.s, Vec3.ZERO);
			if (p != null) Gravity.tell(p, s.level, s.moon.at, "moonend," + Gravity.xyz(s.moon.at));
		}
		if (s.roll != null && p != null) Gravity.tell(p, s.level, s.roll.at, "rollend," + s.roll.id + "," + Gravity.xyz(s.roll.at) + "," + Spirit.num(s.roll.size));
		if (up && cool && p != null && p.getServer() != null) Casts.used(p, Ability.MOON, Spirit.now(p), s.roll != null ? AuraConfig.GRAVITY_ROLL_COOLDOWN_FACTOR : 1.0);
		s.moon = null;
		s.roll = null;
	}

	// ---------------------------------------------------------------
	// Moon
	// ---------------------------------------------------------------

	private static boolean ready(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.MOON, Ability.MOON.cooldownTicks(), now)) return false;
		Gravity.State s = Gravity.has(p);
		return s == null || s.moon == null && s.roll == null || Spirit.no(p, "Your moon is still up.");
	}

	static boolean rise(ServerPlayer p, long now) {
		if (!ready(p, now)) return false;
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
		HitResult hit = Gravity.clip(p, eye, eye.add(look.scale(Math.max(2, AuraConfig.GRAVITY_MOON_RANGE))));
		double far = hit.getLocation().distanceTo(eye);
		Gravity.State s = Gravity.state(p);
		Moon m = s.moon = new Moon();
		// (in front of the wall, not in it)
		m.at = eye.add(look.scale(hit.getType() == HitResult.Type.MISS ? far : Math.max(0.5, far - 1.5)));
		if (hit instanceof net.minecraft.world.phys.BlockHitResult b && hit.getType() != HitResult.Type.MISS && b.getDirection() == net.minecraft.core.Direction.UP) m.at = m.at.add(0, 0.8, 0);
		m.left = m.total = Math.max(20, AuraConfig.GRAVITY_MOON_TICKS);
		tellMoon(p, s);
		Gravity.gesture(p, BendingAnimPacket.GRAVITY_MOON);
		Gravity.sound(s.level, m.at, AuraSounds.GRAVITY_MOON.value(), 1.2f, 1f);
		return true;
	}

	private static void tellMoon(ServerPlayer p, Gravity.State s) {
		Moon m = s.moon;
		Gravity.tell(p, s.level, m.at, "moon," + Gravity.xyz(m.at) + "," + Spirit.num(AuraConfig.GRAVITY_MOON_RADIUS) + "," + m.left + "," + m.total);
	}

	private static void tickMoon(ServerPlayer p, Gravity.State s, long now) {
		Moon m = s.moon;
		if (--m.left <= 0) {
			for (Bent b : m.shots) GravityShots.fall(b.s, Vec3.ZERO);
			for (Orbit o : m.mobs) fling(s, m, o);
			Gravity.tell(p, s.level, m.at, "moonend," + Gravity.xyz(m.at));
			Gravity.sound(s.level, m.at, AuraSounds.GRAVITY_MOON_END.value(), 1.2f, 1f);
			s.moon = null;
			Casts.used(p, Ability.MOON, now, 1.0);
			return;
		}
		if (m.left % 20 == 0) tellMoon(p, s);
		double r = Math.max(1, AuraConfig.GRAVITY_MOON_RADIUS);
		if (m.shots.size() < MOST) {
			// (a fast one would be past it by the next tick)
			for (Projectile shot : s.level.getEntitiesOfClass(Projectile.class, new AABB(m.at, m.at).inflate(r + 3), x -> GravityShots.enemyShot(p, x))) {
				if (m.shots.size() >= MOST) break;
				Vec3 v = shot.getDeltaMovement();
				double along = Mth.clamp(m.at.subtract(shot.position()).dot(v) / v.lengthSqr(), 0, 1);
				if (shot.position().add(v.scale(along)).distanceToSqr(m.at) <= r * r) bend(m, shot, shot.position().add(v.scale(along)));
			}
		}
		m.shots.removeIf(b -> round(m, b));
		boolean pulled = false;
		for (LivingEntity e : s.level.getEntitiesOfClass(LivingEntity.class, new AABB(m.at, m.at).inflate(r), e -> Handhelds.enemy(p, e) && AuraFx.chest(e).distanceToSqr(m.at) <= r * r)) {
			if (Gravity.fixed(e)) continue;
			if (e instanceof ServerPlayer v) {
				drag(m, v);
				continue;
			}
			if (m.mobs.size() >= MOST || !m.done.add(e.getUUID())) continue;
			Orbit o = new Orbit();
			o.e = e;
			Vec3 arm = e.position().subtract(m.at);
			o.angle = Math.atan2(arm.z, arm.x);
			// the way they were going already
			o.way = arm.x * e.getDeltaMovement().z - arm.z * e.getDeltaMovement().x < 0 ? -1 : 1;
			if (e.isPassenger()) e.stopRiding();
			m.mobs.add(o);
			Gravity.tell(p, s.level, m.at, "pull," + e.getId());
			pulled = true;
		}
		if (pulled && m.left % 2 == 0) Gravity.sound(s.level, m.at, AuraSounds.GRAVITY_PULL.value(), 1f, 1f);
		if (!m.mobs.isEmpty()) for (Orbit o : new ArrayList<>(m.mobs)) if (circle(p, s, m, o)) m.mobs.remove(o);
	}

	private static void bend(Moon m, Projectile shot, Vec3 at) {
		Vec3 v = shot.getDeltaMovement(), arm = at.subtract(m.at);
		Bent b = new Bent();
		b.s = shot;
		b.speed = Mth.clamp(v.length(), 0.4, 1.0);
		if (arm.lengthSqr() < 1.0e-3) arm = new Vec3(-v.z, 0, v.x);
		if (arm.lengthSqr() < 1.0e-3) arm = new Vec3(1, 0, 0);
		b.axis = arm.cross(v);
		if (b.axis.lengthSqr() < 1.0e-4) b.axis = arm.cross(new Vec3(0, 1, 0));
		b.axis = (b.axis.lengthSqr() < 1.0e-4 ? new Vec3(1, 0, 0) : b.axis).normalize();
		// straight at the middle: no closer than this
		b.arm = arm.normalize().scale(Mth.clamp(arm.length(), 1.5, Math.max(1.5, AuraConfig.GRAVITY_MOON_RADIUS)));
		GravityShots.hold(shot);
		m.shots.add(b);
	}

	/** One tick of its lap; true: it is through (or a block is in the way), and falls. */
	private static boolean round(Moon m, Bent b) {
		if (b.s.isRemoved()) return true;
		double step = b.speed / b.arm.length();
		b.turned += step;
		// about the axis, both at right angles
		Vec3 side = b.axis.cross(b.arm), arm = b.arm.scale(Math.cos(step)).add(side.scale(Math.sin(step))), to = m.at.add(arm);
		Vec3 going = b.axis.cross(arm).normalize().scale(b.speed);
		if (b.turned >= Math.PI * 2 || Gravity.clip(b.s, b.s.position(), to).getType() != HitResult.Type.MISS) {
			GravityShots.fall(b.s, going.scale(0.15));
			return true;
		}
		b.arm = arm;
		b.s.setPos(to.x, to.y, to.z);
		b.s.setDeltaMovement(going);
		b.s.setYRot((float) Math.toDegrees(Math.atan2(going.x, going.z)));
		b.s.setXRot((float) Math.toDegrees(Math.atan2(going.y, going.horizontalDistance())));
		b.s.hasImpulse = true;
		return false;
	}

	/** A player feels it sideways, and can walk against it. */
	private static void drag(Moon m, ServerPlayer v) {
		int had = m.pulled.merge(v.getUUID(), 1, Integer::sum);
		if (had > Math.max(0, AuraConfig.GRAVITY_MOON_PLAYER_TICKS) || had % 2 != 0) return;
		Vec3 arm = v.position().subtract(m.at).multiply(1, 0, 1);
		Vec3 along = arm.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : new Vec3(-arm.z, 0, arm.x).normalize();
		Vec3 going = Gravity.driven(v) ? v.getDeltaMovement() : v.getKnownMovement();
		Gravity.push(v, going.add(along.scale(2 * Math.max(0, AuraConfig.GRAVITY_MOON_PLAYER_PULL))));
	}

	/** One tick round the moon; true: they are let go. */
	private static boolean circle(ServerPlayer p, Gravity.State s, Moon m, Orbit o) {
		LivingEntity e = o.e;
		if (!e.isAlive() || e.level() != s.level || !Handhelds.enemy(p, e) || e.position().distanceToSqr(m.at) > 400) return true;
		if (++o.t > Math.max(1, AuraConfig.GRAVITY_MOON_HOLD_TICKS)) {
			fling(s, m, o);
			return true;
		}
		double r = Math.max(1, AuraConfig.GRAVITY_MOON_ORBIT);
		o.angle += o.way * 0.7 / r;
		Vec3 to = m.at.add(Math.cos(o.angle) * r, -e.getBbHeight() / 2, Math.sin(o.angle) * r);
		Vec3 by = to.subtract(e.position());
		e.fallDistance = 0;
		Gravity.push(e, by.lengthSqr() > 0.81 ? by.normalize().scale(0.9) : by);
		if (o.t % Math.max(1, AuraConfig.GRAVITY_MOON_EVERY_TICKS) == 0) Gravity.burst(p, e, AuraConfig.GRAVITY_MOON_DAMAGE, m.at);
		return false;
	}

	private static void fling(Gravity.State s, Moon m, Orbit o) {
		if (!o.e.isAlive() || o.e.level() != s.level) return;
		Vec3 along = new Vec3(-Math.sin(o.angle), 0, Math.cos(o.angle)).scale(o.way);
		Gravity.thrown(s, o.e, along.scale(Math.max(0, AuraConfig.GRAVITY_MOON_FLING)).add(0, 0.15, 0));
	}

	// ---------------------------------------------------------------
	// Flyby
	// ---------------------------------------------------------------

	/** The arm goes to the moon for this long: from further away only once they are there. */
	private static final int REACH = 12;

	static boolean flyby(ServerPlayer p, long now) {
		Gravity.State s = Gravity.has(p);
		if (s == null || s.moon == null) return Spirit.no(p, "No moon up.");
		Moon m = s.moon;
		if (s.swing != null) return false;
		if (m.uses >= Math.max(1, AuraConfig.GRAVITY_FLYBY_USES)) return Spirit.no(p, "This moon has no swing left.");
		if (now - m.swung < Math.max(0, AuraConfig.GRAVITY_FLYBY_EVERY_TICKS)) return Spirit.no(p, "Not yet.");
		if (p.position().distanceTo(m.at) > Math.max(1, AuraConfig.GRAVITY_FLYBY_RANGE)) return Spirit.no(p, "Your moon is too far away.");
		if (p.isPassenger()) return Spirit.no(p, "Get off first.");
		Gravity.endForSwing(p, s);
		m.uses++;
		m.swung = now;
		Swing w = s.swing = new Swing();
		w.way = new GravitySwing(m.at, p.position().add(0, p.getBbHeight() * 0.5, 0), p.getLookAngle());
		w.left = w.total = w.way.ticks();
		p.stopFallFlying();
		Gravity.floats(p, s);
		Gravity.tell(p, "flyby," + Gravity.xyz(m.at) + "," + w.total);
		if (w.total <= REACH + 2) Gravity.gesture(p, BendingAnimPacket.GRAVITY_FLYBY);
		Gravity.sound(s.level, p.position(), AuraSounds.GRAVITY_FLYBY.value(), 1.2f, 1f);
		return true;
	}

	/** Their own client swings them; here only until it must be over. */
	private static void tickSwing(ServerPlayer p, Gravity.State s) {
		Swing w = s.swing;
		p.fallDistance = 0;
		if (--w.left <= 0) {
			if (Gravity.driven(p)) p.setDeltaMovement(p.getLookAngle().scale(AuraConfig.GRAVITY_FLYBY_SPEED));
			Gravity.endSwing(p, s);
			return;
		}
		if (w.left == REACH && w.total > REACH + 2) Gravity.gesture(p, BendingAnimPacket.GRAVITY_FLYBY);
		if (Gravity.driven(p)) p.setDeltaMovement(w.way.step(p.position().add(0, p.getBbHeight() * 0.5, 0), w.total - w.left, w.total));
	}

	// ---------------------------------------------------------------
	// Rolling Moon
	// ---------------------------------------------------------------

	static boolean roll(ServerPlayer p, long now) {
		if (!ready(p, now)) return false;
		Vec3 dir = Gravity.flat(p.getLookAngle()), at = p.position();
		Vec3 first = at.add(dir.scale(1.2));
		// not through the wall you stand in front of
		if (Gravity.clip(p, at.add(0, 1.2, 0), first.add(0, 1.2, 0)).getType() != HitResult.Type.MISS) return Spirit.no(p, "No room for a moon here.");
		HitResult ground = Gravity.clip(p, first.add(0, 1.2, 0), first.add(0, -8, 0));
		if (ground.getType() == HitResult.Type.MISS) return Spirit.no(p, "No ground to roll on.");
		Gravity.State s = Gravity.state(p);
		Roll r = s.roll = new Roll();
		r.id = ++ids;
		r.at = ground.getLocation();
		r.dir = dir;
		r.range = Math.max(1, AuraConfig.GRAVITY_ROLL_RANGE);
		r.size = AuraConfig.GRAVITY_ROLL_SIZE;
		tellRoll(p, s);
		Gravity.gesture(p, BendingAnimPacket.GRAVITY_ROLL);
		return true;
	}

	private static double speed() {
		return Mth.clamp(AuraConfig.GRAVITY_ROLL_SPEED, 0.05, 1);
	}

	private static void tellRoll(ServerPlayer p, Gravity.State s) {
		Roll r = s.roll;
		Gravity.tell(p, s.level, r.at, "roll," + r.id + "," + Gravity.xyz(r.at) + "," + Spirit.num(r.dir.x) + "," + Spirit.num(r.dir.z) + "," + Spirit.num(r.size) + ","
				+ (int) Math.ceil((r.range - r.went) / speed()));
	}

	/** True: broken. */
	private static boolean tickRoll(ServerPlayer p, Gravity.State s) {
		Roll r = s.roll;
		r.t++;
		Vec3 next = r.at.add(r.dir.scale(speed()));
		// up single blocks: a wall is what is still there above that
		boolean wall = Gravity.clip(p, r.at.add(0, 1.2, 0), next.add(r.dir.scale(0.4)).add(0, 1.2, 0)).getType() != HitResult.Type.MISS;
		if (!s.level.isLoaded(net.minecraft.core.BlockPos.containing(next))) wall = true;
		if (!wall) {
			// down edges, not faster than something heavy falls
			HitResult ground = Gravity.clip(p, next.add(0, 1.2, 0), next.add(0, -0.9, 0));
			double y = ground.getType() == HitResult.Type.MISS ? next.y - 0.9 : ground.getLocation().y;
			r.at = new Vec3(next.x, y, next.z);
			r.went += speed();
			double grown = Mth.clamp(r.went / r.range, 0, 1);
			r.size = Mth.lerp(grown, AuraConfig.GRAVITY_ROLL_SIZE, AuraConfig.GRAVITY_ROLL_MAX_SIZE);
			Vec3 mid = r.at.add(0, r.size, 0);
			for (LivingEntity e : s.level.getEntitiesOfClass(LivingEntity.class, new AABB(mid, mid).inflate(r.size), e -> Handhelds.enemy(p, e) && !r.hit.contains(e.getUUID()))) {
				if (e.getBoundingBox().distanceToSqr(mid) > r.size * r.size) continue;
				r.hit.add(e.getUUID());
				Gravity.burst(p, e, (float) Mth.lerp(grown, AuraConfig.GRAVITY_ROLL_DAMAGE, AuraConfig.GRAVITY_ROLL_MAX_DAMAGE), mid);
				Vec3 off = e.position().subtract(r.at).multiply(1, 0, 1), side = new Vec3(-r.dir.z, 0, r.dir.x);
				Gravity.push(e, side.scale(off.dot(side) < 0 ? -0.75 : 0.75).add(r.dir.scale(0.25)).add(0, 0.35, 0));
				Gravity.sound(s.level, e.position(), AuraSounds.GRAVITY_ROLL_HIT.value(), 1.2f, 1f);
			}
		}
		if (!wall && r.went < r.range && r.at.y > s.level.getMinBuildHeight() - 8) {
			if (r.t % 2 == 0) tellRoll(p, s);
			return false;
		}
		Vec3 mid = r.at.add(0, r.size, 0);
		for (LivingEntity e : Handhelds.enemies(p, s.level, mid, Math.max(0.5, AuraConfig.GRAVITY_ROLL_BURST_RADIUS))) {
			Gravity.burst(p, e, AuraConfig.GRAVITY_ROLL_BURST_DAMAGE, mid);
			Gravity.push(e, Gravity.flat(e.position().subtract(r.at)).scale(0.6).add(0, 0.3, 0));
		}
		Gravity.tell(p, s.level, r.at, "rollend," + r.id + "," + Gravity.xyz(r.at) + "," + Spirit.num(r.size));
		Gravity.sound(s.level, mid, AuraSounds.GRAVITY_ROLL_END.value(), 1.5f, 1f);
		return true;
	}
}
