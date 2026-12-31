package com.toast.aurapoints.classes.moves;

import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Fists and feet: which move a click is, when it lands and what it does. */
final class Strikes {
	private Strikes() {
	}

	/** Somebody was kicked or knocked away: a wall in the next moment hurts. */
	private static final class Knocked {
		final LivingEntity e;
		final ServerPlayer by;
		int left = 14;
		Vec3 last;

		Knocked(LivingEntity e, ServerPlayer by) {
			this.e = e;
			this.by = by;
			this.last = e.position();
		}
	}

	private static final List<Knocked> KNOCKED = new ArrayList<>();

	// ---- which move

	/** A left click. {@code wish} is what the client already shows; it only counts if it is possible. */
	static void click(ServerPlayer p, Move wish, int target) {
		Fighter f = Fighter.of(p);
		long now = p.server.getTickCount();
		if (!Moves.can(p) || Carry.holdOf(p) != null || !Moves.emptyHand(p)) return;
		// two ticks of mercy: the client counts its own ticks
		if (now < f.ready - 2) return;
		if (f.caughtArrows > 0) {
			throwArrow(p, f);
			return;
		}
		LivingEntity aimed = p.level().getEntity(target) instanceof LivingEntity l && l.isAlive() && near(p, l, 1.5) ? l : null;
		Move move;
		if (wish == Move.FLYING && now >= f.flyingReady - 2 && now - f.sprinted < 12) move = Move.FLYING;
		else if (wish == Move.AXE && now >= f.axeReady - 2 && !p.onGround() && !p.isInWater() && !p.onClimbable()) move = Move.AXE;
		else {
			LivingEntity e = aimed != null ? aimed : find(p);
			if (e != null && Balance.staggered(e) && Aura.enemy(p, e)) {
				for (var h : MovesApi.HOOKS) if (h.finisher(p, e)) return;
				f.finisherFlip = !f.finisherFlip;
				move = wish == Move.UPPERCUT || wish == Move.SPIN_KICK ? wish : f.finisherFlip ? Move.UPPERCUT : Move.SPIN_KICK;
				aimed = e;
			} else if (e != null && p.isShiftKeyDown() && takedownable(p, e)) {
				move = Move.TAKEDOWN;
				aimed = e;
			} else {
				move = Move.next(f.last, now - f.lastAt);
			}
		}
		start(p, f, move, aimed);
	}

	static void start(ServerPlayer p, Fighter f, Move move, @Nullable LivingEntity aimed) {
		long now = p.server.getTickCount();
		f.guard = false;
		f.last = move;
		f.lastAt = now;
		f.ready = now + move.cooldown;
		f.pending = move;
		f.pendingTarget = aimed == null ? -1 : aimed.getId();
		f.pendingAt = now + move.contact;
		if (move == Move.FLYING) {
			f.flyingUntil = now + 14;
			f.flyingReady = now + AuraConfig.MOVES_FLYING_COOLDOWN;
			f.flyingHit.clear();
			f.flyingDir = Vec3.directionFromRotation(0, p.getYRot());
			f.pending = Move.NONE;
		} else if (move == Move.AXE) {
			f.axe = true;
			f.axeFall = p.fallDistance;
			f.axeReady = now + AuraConfig.MOVES_AXE_COOLDOWN;
			f.pending = Move.NONE;
		}
		p.resetAttackStrengthTicker();
		// everybody without the classes sees the vanilla swing
		p.swing(InteractionHand.MAIN_HAND, false);
		Moves.show(p, move, aimed);
		if (move != Move.TAKEDOWN) Sounds.whoosh(p.serverLevel(), p.position().add(0, 1, 0), move);
	}

	private static double reach(ServerPlayer p) {
		return p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) + AuraConfig.MOVES_EXTRA_REACH;
	}

	private static boolean near(ServerPlayer p, LivingEntity e, double more) {
		return e != p && e.getBoundingBox().distanceToSqr(p.getEyePosition()) < Mth.square(reach(p) + more);
	}

	/** Whoever is in front of the fist. */
	@Nullable
	static LivingEntity find(ServerPlayer p) {
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
		double reach = reach(p), best = Double.MAX_VALUE, cos = Math.cos(Math.toRadians(AuraConfig.MOVES_AIM_DEGREES));
		LivingEntity found = null;
		for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(reach + 1))) {
			if (e == p || !e.isAlive() || e.isSpectator() || e instanceof ArmorStand || Carry.held(e) || e.getRootVehicle() == p.getRootVehicle()) continue;
			double s = Carry.score(eye, look, e.getBoundingBox(), reach, cos);
			if (s < best && p.hasLineOfSight(e)) {
				best = s;
				found = e;
			}
		}
		return found;
	}

	/** Does it not know that {@code p} is there? The heist's guards have their own opinion. */
	static boolean unaware(ServerPlayer p, LivingEntity e) {
		for (var h : MovesApi.HOOKS) {
			Boolean b = h.unaware(p, e);
			if (b != null) return b;
		}
		if (!(e instanceof Mob m) || m.getTarget() != null || e.getLastHurtByMob() == p && e.tickCount - e.getLastHurtByMobTimestamp() < 100) return false;
		return behind(p, e);
	}

	private static boolean behind(ServerPlayer p, LivingEntity e) {
		Vec3 to = p.position().subtract(e.position()).multiply(1, 0, 1).normalize();
		return Vec3.directionFromRotation(0, e.getYHeadRot()).dot(to) < -0.1;
	}

	static boolean takedownable(ServerPlayer p, LivingEntity e) {
		if (!(e instanceof Mob) || e.getTags().contains(MovesApi.TAG_NO_TAKEDOWN) || e.getTags().contains(MovesApi.TAG_UNBEATABLE)) return false;
		if (e.getBbWidth() > 1.4f || e.getBbHeight() > 2.6f) return false;
		boolean asked = false;
		for (var h : MovesApi.HOOKS) asked |= h.unaware(p, e) != null;
		return (asked || e instanceof Enemy) && unaware(p, e) && Aura.enemy(p, e);
	}

	// ---- it lands

	static void tick(MinecraftServer server) {
		long now = server.getTickCount();
		for (ServerPlayer p : new ArrayList<>(server.getPlayerList().getPlayers())) {
			Fighter f = Fighter.of(p);
			if (p.isSprinting()) f.sprinted = now;
			if (f.pending != Move.NONE && now >= f.pendingAt) {
				Move m = f.pending;
				f.pending = Move.NONE;
				if (Moves.can(p)) land(p, m, f.pendingTarget);
			}
			if (f.flyingUntil >= now) flying(p, f, now);
			if (f.axe) axe(p, f);
			if (f.caughtArrows > 0 && now - f.caughtAt > 80) f.caughtArrows = 0;
		}
		for (Knocked k : new ArrayList<>(KNOCKED)) {
			if (--k.left <= 0 || !k.e.isAlive() || k.by.isRemoved() || k.e.level() != k.by.level() || Carry.held(k.e)) {
				KNOCKED.remove(k);
				continue;
			}
			Vec3 moved = k.e.position().subtract(k.last);
			k.last = k.e.position();
			Vec3 flat = moved.multiply(1, 0, 1);
			if (k.left > 12 || flat.lengthSqr() < 0.02) continue;
			AABB b = k.e.getBoundingBox();
			Vec3 step = Entity.collideBoundingBox(k.e, flat.normalize().scale(0.35), b.move(0, 0.05, 0), k.e.level(), List.of());
			if (step.horizontalDistance() > 0.2) continue;
			KNOCKED.remove(k);
			hit(k.by, k.e, MovesApi.Kind.WALL, AuraConfig.MOVES_WALL_DAMAGE, 0.4f);
			ServerLevel l = (ServerLevel) k.e.level();
			Sounds.wall(l, b.getCenter());
			Carry.dust(l, k.e.position(), 10);
			Aura.particles(l, ParticleTypes.POOF, b.getCenter().x, b.getCenter().y, b.getCenter().z, 6, 0.2, 0.3, 0.2, 0.03);
			Moves.noise(k.by, b.getCenter(), 0.55f);
		}
	}

	private static void land(ServerPlayer p, Move m, int target) {
		LivingEntity e = p.level().getEntity(target) instanceof LivingEntity l && l.isAlive() && near(p, l, 1.2) && !Carry.held(l) ? l : find(p);
		if (e == null) return;
		if (!Aura.enemy(p, e)) {
			// a friend, a shopkeeper, an arena NPC: exactly what vanilla does with a click
			if (m != Move.TAKEDOWN) p.attack(e);
			return;
		}
		Vec3 dir = e.position().subtract(p.position()).multiply(1, 0, 1);
		dir = dir.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0, p.getYRot()) : dir.normalize();
		switch (m) {
			case JAB -> {
				if (hit(p, e, MovesApi.Kind.JAB, AuraConfig.MOVES_JAB_DAMAGE, AuraConfig.MOVES_BALANCE_JAB)) shove(e, dir.scale(0.1).add(0, 0.02, 0));
			}
			case CROSS -> {
				if (hit(p, e, MovesApi.Kind.CROSS, AuraConfig.MOVES_CROSS_DAMAGE, AuraConfig.MOVES_BALANCE_CROSS)) shove(e, dir.scale(0.16).add(0, 0.04, 0));
			}
			case HEAVY -> {
				if (hit(p, e, MovesApi.Kind.HEAVY, AuraConfig.MOVES_HEAVY_DAMAGE, AuraConfig.MOVES_BALANCE_HEAVY)) {
					shove(e, dir.scale(0.62).add(0, 0.3, 0));
					watch(e, p);
				}
			}
			case UPPERCUT, SPIN_KICK -> {
				Balance.end(e);
				if (hit(p, e, MovesApi.Kind.FINISHER, AuraConfig.MOVES_FINISHER_DAMAGE, 0)) {
					shove(e, m == Move.UPPERCUT ? dir.scale(0.35).add(0, 0.62, 0) : dir.scale(1.15).add(0, 0.34, 0));
					if (e.isAlive() && !e.getTags().contains(MovesApi.TAG_UNBEATABLE)) Balance.stagger(e, p, AuraConfig.MOVES_TRIP_TICKS, true);
					watch(e, p);
					Vec3 c = e.getBoundingBox().getCenter();
					Aura.particles(p.serverLevel(), ParticleTypes.CRIT, c.x, c.y, c.z, 18, 0.15, 0.2, 0.15, 0.7);
					Aura.particles(p.serverLevel(), ParticleTypes.POOF, c.x, c.y, c.z, 6, 0.15, 0.2, 0.15, 0.08);
				}
			}
			case TAKEDOWN -> {
				if (!takedownable(p, e)) return;
				Sounds.takedown(p.serverLevel(), e.position());
				for (var h : MovesApi.HOOKS) {
					if (h.onTakedown(p, e)) return;
				}
				hit(p, e, MovesApi.Kind.TAKEDOWN, AuraConfig.MOVES_TAKEDOWN_DAMAGE, 0);
				if (e.isAlive()) Balance.stagger(e, p, AuraConfig.MOVES_STAGGER_TICKS, true);
			}
			default -> {
			}
		}
	}

	private static void flying(ServerPlayer p, Fighter f, long now) {
		if (!Moves.can(p) || p.isInWater()) {
			f.flyingUntil = -1;
			return;
		}
		if (p.onGround() && now > f.lastAt + 4) {
			f.flyingUntil = -1;
			return;
		}
		AABB box = p.getBoundingBox().expandTowards(f.flyingDir.scale(1.1)).inflate(0.25, 0.1, 0.25);
		boolean any = false;
		for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, box, e -> e != p && e.isAlive() && !(e instanceof ArmorStand))) {
			if (Carry.held(e) || !Aura.enemy(p, e) || !p.hasLineOfSight(e) || !f.flyingHit.add(e.getId())) continue;
			if (!hit(p, e, MovesApi.Kind.FLYING_KICK, AuraConfig.MOVES_FLYING_DAMAGE, AuraConfig.MOVES_BALANCE_KICK)) continue;
			any = true;
			shove(e, f.flyingDir.scale(1.05).add(0, 0.36, 0));
			if (e.isAlive() && !e.getTags().contains(MovesApi.TAG_UNBEATABLE)) Balance.stagger(e, p, AuraConfig.MOVES_TRIP_TICKS, true);
			watch(e, p);
		}
		if (any) {
			f.flyingUntil = Math.min(f.flyingUntil, now + 1);
			f.softFallUntil = now + 20;
			CompoundTag t = new CompoundTag();
			t.putInt("id", p.getId());
			Net.send(p, "bounce", t);
		}
	}

	private static void axe(ServerPlayer p, Fighter f) {
		f.axeFall = Math.max(f.axeFall, p.fallDistance);
		if (!Moves.can(p) || p.isInWater() || p.getAbilities().flying || p.onClimbable()) {
			f.axe = false;
			return;
		}
		LivingEntity under = null;
		if (!p.onGround()) {
			// somebody under the heel already?
			AABB heel = p.getBoundingBox().move(Vec3.directionFromRotation(0, p.getYRot()).scale(0.6)).inflate(0.15, 0, 0.15);
			for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, heel, e -> e != p && e.isAlive() && !(e instanceof ArmorStand))) {
				// not at the first hair: the heel comes down on the shoulder
				if (!Carry.held(e) && Aura.enemy(p, e) && p.getY() < e.getY() + e.getBbHeight() * 0.75) under = e;
			}
			if (under == null) return;
		}
		f.axe = false;
		f.softFallUntil = p.server.getTickCount() + 5;
		float fall = f.axeFall, dmg = Math.min(AuraConfig.MOVES_AXE_MAX, AuraConfig.MOVES_AXE_DAMAGE + fall * AuraConfig.MOVES_AXE_PER_BLOCK);
		float power = Mth.clamp(fall / 8f, 0, 1);
		Vec3 at = p.position().add(Vec3.directionFromRotation(0, p.getYRot()).scale(0.9));
		Moves.show(p, Move.AXE_LAND, under);
		Sounds.ground(p.serverLevel(), at, power);
		Carry.dust(p.serverLevel(), at, 8 + (int) (14 * power));
		Moves.noise(p, at, 0.3f + 0.5f * power);
		double r = 1.5 + power;
		for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r, 1.6, r), e -> e != p && e.isAlive() && !(e instanceof ArmorStand))) {
			if (Carry.held(e) || !Aura.enemy(p, e) || !p.hasLineOfSight(e)) continue;
			boolean direct = e == under || e.position().distanceTo(at) < 1.2 + e.getBbWidth() / 2;
			if (!hit(p, e, MovesApi.Kind.AXE_KICK, direct ? dmg : dmg * 0.5f, AuraConfig.MOVES_BALANCE_KICK * (0.6f + power))) continue;
			shove(e, e.position().subtract(p.position()).multiply(1, 0, 1).normalize().scale(0.25 + 0.3 * power).add(0, 0.12 + 0.2 * power, 0));
		}
	}

	// ---- damage

	/** One of our hits. Our own clock keeps them apart, so vanilla's half second of being unhurtable is lifted for it. False = nothing happened. */
	static boolean hit(ServerPlayer p, LivingEntity e, MovesApi.Kind kind, float damage, float balance) {
		if (!e.isAlive() || !Aura.enemy(p, e)) return false;
		// something in the hand that counts as nothing: it must not act on its own, nor make the fist harder
		boolean bare = p.getMainHandItem().isEmpty();
		if (bare && !CommonHooks.onPlayerAttackTarget(p, e) || e.skipAttackInteraction(p)) return false;
		// strength and the like count, whatever a bare hand would do on its own is ours
		float dmg = damage + (bare ? (float) Math.max(0, p.getAttributeValue(Attributes.ATTACK_DAMAGE) - 1) * 0.5f : 0);
		if (e instanceof ServerPlayer) dmg *= AuraConfig.MOVES_PVP_DAMAGE;
		for (var h : MovesApi.HOOKS) dmg = h.damage(p, e, kind, dmg);
		if (e.getTags().contains(MovesApi.TAG_UNBEATABLE)) dmg = 0;
		if (dmg > 0) {
			Vec3 was = e.getDeltaMovement();
			e.invulnerableTime = 0;
			if (!e.hurt(p.damageSources().playerAttack(p), dmg)) return false;
			// vanilla's own push would knock them out of the string: ours comes after it
			e.setDeltaMovement(was);
			p.setLastHurtMob(e);
			p.causeFoodExhaustion(0.1f);
		}
		if (e.isAlive()) Balance.add(e, p, balance);
		Vec3 at = e.position().add(0, e.getBbHeight() * 0.6, 0).lerp(p.getEyePosition(), 0.2);
		Move shown = Fighter.of(p).last;
		switch (kind) {
			case JAB, CROSS, HEAVY, FLYING_KICK, FINISHER -> {
				Sounds.hit(p.serverLevel(), at, shown);
				Aura.particles(p.serverLevel(), ParticleTypes.CRIT, at.x, at.y, at.z, kind == MovesApi.Kind.JAB ? 3 : 8, 0.1, 0.1, 0.1, 0.25);
				CompoundTag t = new CompoundTag();
				t.putInt("id", e.getId());
				t.putInt("by", p.getId());
				t.putInt("m", shown.ordinal());
				Net.sendTracking(e, "hit", t);
			}
			case AXE_KICK -> Sounds.hit(p.serverLevel(), at, Move.AXE);
			default -> {
			}
		}
		for (var h : MovesApi.HOOKS) h.onHit(p, e, kind);
		return true;
	}

	static void watch(LivingEntity e, ServerPlayer by) {
		if (!e.isAlive()) return;
		KNOCKED.removeIf(k -> k.e == e);
		KNOCKED.add(new Knocked(e, by));
	}

	static void shove(LivingEntity e, Vec3 v) {
		if (e.getTags().contains(MovesApi.TAG_UNBEATABLE)) v = v.scale(0.35);
		double keep = 1 - Mth.clamp(e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0, 1);
		if (keep <= 0) return;
		e.setDeltaMovement(new Vec3(v.x * keep, v.y * keep, v.z * keep));
		e.hasImpulse = true;
		if (e instanceof ServerPlayer o) {
			o.connection.send(new ClientboundSetEntityMotionPacket(o.getId(), o.getDeltaMovement()));
			// sent (vanilla does the same): or it goes out once more next tick, by then with the "jump" the server saw in it
			o.hurtMarked = false;
		}
	}

	static void forget(ServerPlayer p) {
		KNOCKED.removeIf(k -> k.by == p || k.e == p);
	}

	static void clear() {
		KNOCKED.clear();
	}

	private static void throwArrow(ServerPlayer p, Fighter f) {
		f.caughtArrows--;
		f.caughtAt = p.server.getTickCount();
		f.last = Move.THROW_ARROW;
		f.lastAt = p.server.getTickCount();
		f.ready = f.lastAt + Move.THROW_ARROW.cooldown;
		f.guard = false;
		var arrow = new net.minecraft.world.entity.projectile.Arrow(p.level(), p, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), null);
		arrow.pickup = net.minecraft.world.entity.projectile.AbstractArrow.Pickup.DISALLOWED;
		arrow.shootFromRotation(p, p.getXRot(), p.getYRot(), 0, 2.2f, 0.5f);
		arrow.setBaseDamage(AuraConfig.MOVES_CATCH_ARROW_DAMAGE / 2.2);
		p.level().addFreshEntity(arrow);
		Moves.show(p, Move.THROW_ARROW, null);
		Sounds.whoosh(p.serverLevel(), p.position().add(0, 1, 0), Move.THROW_ARROW);
	}
}
