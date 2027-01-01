package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedBowAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Zoglin;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * The glint just before a hit, for one Duelist. Vanilla mobs do not wind up, but their next hit can be worked out: they may hit
 * again when their attack timer is over, and they do it in the first tick in which their reach touches you. So: the later of
 * both, from the timer and from how the two of them move. Skeletons draw for 20 ticks; an arrow in the air is flown ahead.
 * Whatever cannot be parried (creepers, magic, fireballs) gets no glint, and what cannot be known (slimes, players) neither.
 */
final class DuelistTell {
	/** Later than this nobody can answer it any more (a quarter second). */
	private static final int LATE = 5;
	private static final double ARROW_SPEED = 1.6;

	private static final class Watch {
		Vec3 last;
		/** How they move against each other, smoothed. */
		Vec3 closing = Vec3.ZERO;
		int seen, eta = -1, timer;
		long tick, shownAt = -1000;
		boolean shown;
	}

	private final Map<Integer, Watch> mobs = new HashMap<>();
	/** Where they were a tick ago, and whether they still are. */
	@Nullable
	private Vec3 stood;
	private boolean still;
	private final Map<Integer, Long> arrows = new HashMap<>();
	/** For the test: called with every glint. */
	@Nullable
	static java.util.function.BiConsumer<Entity, Integer> spy;

	void clear() {
		mobs.clear();
		arrows.clear();
	}

	void tick(ServerPlayer p, boolean sees, boolean arrowsToo) {
		long now = p.server.getTickCount();
		int lead = AuraConfig.DUELIST_TELL_TICKS;
		still = stood != null && stood.distanceToSqr(p.position()) < 0.03 * 0.03;
		stood = p.position();
		if (!sees || lead <= 0) {
			if (!mobs.isEmpty()) clear();
			return;
		}
		for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(10, 4, 10), m -> m.isAlive() && m.getTarget() == p && !m.isNoAi())) mob(p, m, now, lead, arrowsToo);
		for (Iterator<Watch> it = mobs.values().iterator(); it.hasNext(); ) if (it.next().tick < now) it.remove();
		if (!arrowsToo) return;
		for (AbstractArrow a : p.level().getEntitiesOfClass(AbstractArrow.class, p.getBoundingBox().inflate(lead * 3.2 + 2))) arrow(p, a, now, lead);
		arrows.values().removeIf(t -> t < now);
	}

	private void show(ServerPlayer p, Entity e, int in) {
		CompoundTag t = new CompoundTag();
		t.putInt("id", e.getId());
		t.putInt("n", in);
		Net.send(p, "dueltell", t);
		if (spy != null) spy.accept(e, in);
	}

	// ---- hands, claws, swords

	private void mob(ServerPlayer p, Mob m, long now, int lead, boolean arrowsToo) {
		Watch w = mobs.computeIfAbsent(m.getId(), k -> new Watch());
		Vec3 at = m.position().subtract(p.position());
		if (w.last != null && now - w.tick <= 1) {
			Vec3 step = at.subtract(w.last);
			w.closing = w.seen == 0 ? step : w.closing.lerp(step, 0.5);
			w.seen++;
		} else w.seen = 0;
		w.last = at;
		w.tick = now;
		if (MovesApi.impl.staggered(m) || !Aura.enemy(p, m) || !m.getSensing().hasLineOfSight(p)) {
			w.eta = -1;
			w.shown = false;
			return;
		}
		int bow = arrowsToo ? bow(p, m) : -1;
		int timer = bow >= 0 ? bow : timer(m, still);
		// it has hit (or tried to): the next one is a new one
		if (timer > w.timer + 2) w.shown = false;
		w.timer = timer;
		// spiders jump and shove each other about: only what is really close
		if (m instanceof Spider) lead = Math.min(lead, 6);
		int eta = bow >= 0 ? bow : timer < 0 ? -1 : arrives(p, m, w, timer, lead + 1);
		int was = w.eta;
		w.eta = eta;
		if (eta < 0) {
			if (now - w.shownAt > lead + 8) w.shown = false;
			return;
		}
		// two looks that agree, or it is only a twitch
		if (w.shown || eta > lead || eta < LATE || was < 0 || Math.abs(was - 1 - eta) > 1) return;
		w.shown = true;
		w.shownAt = now;
		show(p, m, eta);
		if (bow >= 0) arrows.put(-m.getId(), now + 30);
	}

	/** Ticks until its reach touches them with the timer over, if both go on as now; -1 = not that soon. */
	private static int arrives(ServerPlayer p, Mob m, Watch w, int timer, int most) {
		AABB reach = reach(m), body = p.getBoundingBox();
		Vec3 go = w.seen < 2 ? Vec3.ZERO : w.closing.multiply(1, 0, 1);
		for (int k = Math.max(1, timer); k <= most; k++) if (reach.move(go.scale(k)).intersects(body)) return k;
		return -1;
	}

	private static Field untilNext, lastCheck, follows;
	private static Method attackBox;
	private static boolean broken;

	/** Ticks until this mob may hit again, -1 = it does not fight with its hands (now). */
	private static int timer(Mob m, boolean still) {
		if (m instanceof Hoglin || m instanceof Zoglin || m instanceof AbstractPiglin || m instanceof Warden) {
			if (m.isBaby() || m.isHolding(s -> s.getItem() instanceof ProjectileWeaponItem) || !m.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) return -1;
			return (int) Math.min(100, m.getBrain().getTimeUntilExpiry(MemoryModuleType.ATTACK_COOLING_DOWN));
		}
		if (broken) return -1;
		try {
			if (untilNext == null) {
				lastCheck = field("lastCanUseCheck");
				follows = field("followingTargetEvenIfNotSeen");
				untilNext = field("ticksUntilNextAttack");
			}
			int best = -1;
			for (WrappedGoal g : m.goalSelector.getAvailableGoals()) {
				if (!(g.getGoal() instanceof MeleeAttackGoal melee)) continue;
				int t;
				// having arrived the goal lets go and starts over, at once ready to hit: once a second it may
				int fresh = (int) Math.max(1, lastCheck.getLong(melee) + 20 - m.level().getGameTime());
				if (g.isRunning() && (follows.getBoolean(melee) || !m.getNavigation().isDone())) {
					t = untilNext.getInt(melee);
					// just arrived at somebody who stands: it lets go any moment now, nobody knows which. No glint rather than a wrong one
					if (still && !follows.getBoolean(melee) && fresh < t - 2) return -1;
				} else if (blocked(m, g)) continue;
				else t = fresh;
				best = best < 0 ? t : Math.min(best, t);
			}
			return best;
		} catch (ReflectiveOperationException | RuntimeException e) {
			broken = true;
			ClassesAddon.LOG.warn("[classes] the attack timer of mobs is not readable, no glints", e);
			return -1;
		}
	}

	private static Field field(String name) throws ReflectiveOperationException {
		Field f = MeleeAttackGoal.class.getDeclaredField(name);
		f.setAccessible(true);
		return f;
	}

	/** Something more important keeps this mob busy. */
	private static boolean blocked(Mob m, WrappedGoal g) {
		for (WrappedGoal o : m.goalSelector.getAvailableGoals()) {
			if (o != g && o.isRunning() && o.getPriority() < g.getPriority() && !java.util.Collections.disjoint(o.getFlags(), g.getFlags())) return true;
		}
		return false;
	}

	private static AABB reach(Mob m) {
		try {
			if (attackBox == null) {
				attackBox = Mob.class.getDeclaredMethod("getAttackBoundingBox");
				attackBox.setAccessible(true);
			}
			return (AABB) attackBox.invoke(m);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return m.getBoundingBox().inflate(0.83, 0, 0.83);
		}
	}

	// ---- arrows

	/** A drawn bow so near that the arrow is there almost at once: ticks until it arrives, -1 = no. Further away the arrow itself tells. */
	private static int bow(ServerPlayer p, Mob m) {
		if (!(m instanceof AbstractSkeleton) || !m.isUsingItem() || !(m.getUseItem().getItem() instanceof BowItem)) return -1;
		double far = m.position().distanceTo(p.position());
		if (far > 8) return -1;
		for (WrappedGoal g : m.goalSelector.getAvailableGoals()) {
			if (g.isRunning() && g.getGoal() instanceof RangedBowAttackGoal<?>) return Math.max(1, 20 - m.getTicksUsingItem()) + Mth.ceil(Math.max(0, far - 0.8) / ARROW_SPEED);
		}
		return -1;
	}

	private void arrow(ServerPlayer p, AbstractArrow a, long now, int lead) {
		Vec3 v = a.getDeltaMovement();
		if (v.lengthSqr() < 0.2 || a.getOwner() == p || a.isNoPhysics() || arrows.containsKey(a.getId()) || DuelistArrows.stopped(a)) return;
		if (a.getOwner() instanceof LivingEntity by && a.tickCount < 12 && arrows.containsKey(-by.getId())) {
			// its bow has glinted already
			arrows.put(a.getId(), now + 60);
			return;
		}
		AABB body = p.getBoundingBox().inflate(0.3);
		Vec3 at = a.position();
		double g = a.isNoGravity() ? 0 : 0.05;
		for (int k = 1; k <= lead; k++) {
			Vec3 to = at.add(v);
			var hit = body.clip(at, to);
			if (hit.isPresent() || body.contains(at)) {
				if (k < LATE || p.level().clip(new ClipContext(a.position(), hit.orElse(at), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, a)).getType() != HitResult.Type.MISS) return;
				arrows.put(a.getId(), now + 60);
				show(p, a, k);
				return;
			}
			at = to;
			v = v.scale(0.99).add(0, -g, 0);
		}
	}
}
