package com.toast.aurapoints.ability;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.arena.Duel;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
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
import java.util.function.Predicate;

/**
 * The Redstone aura: you wear the machine. Boots (key 1): Kick-Off, Stilts, Bulldoze. Fist (key 2): Piston Fist, Sticky Fist, Jackhammer.
 * Pack (key 3): Volley, Blow Off Steam, Watch My Back. Passives Spare Parts and Shock Absorbers. Ultimate Last Stop: you throw the rails, they
 * lay themselves piece by piece on their way to the enemy, and a cart full of TNT goes down them.
 * Nothing here places or breaks a block; the parts, the track and the cart exist only as pictures (FxPacket.REDSTONE, client/RedstoneFx).
 * What hurts spares the party ({@link Spirit#mayHurt}); steam and the Sticky Fist's pull reach them without damage.
 * Everything ends on death, logout, another dimension or aura, a duel or match beginning or ending, and server stop.
 */
public final class Redstone {

	private Redstone() {
	}

	private static final int SEEN = 160;
	public static final int RED = 0xFF3A22;
	/** The parts, in key order. */
	private static final int BOOTS = 0, FIST = 1, PACK = 2;
	private static final String[] PART = {"boots", "fist", "pack"};
	private static final Ability[] KEY = {Ability.KICK_OFF, Ability.PISTON_FIST, Ability.VOLLEY};
	private static final ResourceLocation DOZE = Spirit.id("redstone_bulldoze");

	/** Bulldoze on its way. */
	private static final class Dozer {
		Vec3 way, last;
		int left, stuck;
		double speed;
		final Map<UUID, LivingEntity> pushed = new HashMap<>();
		final Set<UUID> done = new HashSet<>();
	}

	private static final class Hammer {
		int hits;
		long next;
	}

	private static final class Bolt {
		Vec3 at, way;
		double left;
	}

	/** A part that was torn off: where it lies, and what its key's cooldown was. */
	private static final class Lost {
		Vec3 at;
		long since, until;
		int before;
	}

	/** Somebody sent flying by the Piston Fist: a wall in their way hurts. */
	private static final class Flung {
		LivingEntity e;
		long until;
	}

	/** Last Stop: the points of the track so far, then the cart. */
	private static final class Track {
		final int id;
		final List<Vec3> points = new ArrayList<>();
		LivingEntity target;
		Vec3 aim;
		float yaw;
		double owed;
		int length, cart = -1, ticks;
		double total;
		final Set<UUID> hit = new HashSet<>();

		Track(int id) {
			this.id = id;
		}
	}

	private static final class Rig {
		final ServerLevel level;
		final boolean duel;
		/** The aura they had when it began (a Black Mage can borrow a move). */
		final AuraType aura;
		long stilts, watch, nextShot, spring;
		int stiltsTotal;
		boolean hadMayfly;
		Dozer dozer;
		Hammer hammer;
		Track track;
		final Lost[] lost = new Lost[3];
		final List<Bolt> bolts = new ArrayList<>();
		final List<Flung> flung = new ArrayList<>();

		Rig(ServerPlayer p) {
			level = p.serverLevel();
			duel = Duel.isIn(p);
			aura = AuraState.get(p.getServer()).getOrCreate(p.getUUID()).aura;
		}

		boolean empty() {
			return stilts == 0 && watch == 0 && spring == 0 && dozer == null && hammer == null && track == null && bolts.isEmpty() && flung.isEmpty()
					&& lost[0] == null && lost[1] == null && lost[2] == null;
		}
	}

	private static final Map<UUID, Rig> RIGS = new HashMap<>();
	/** How far they had fallen a tick ago (Shock Absorbers). */
	private static final Map<UUID, Float> FALLEN = new HashMap<>();
	private static int trackIds = 0;

	// ---------------------------------------------------------------
	// Helpers
	// ---------------------------------------------------------------

	private static Rig rig(ServerPlayer p) {
		return RIGS.computeIfAbsent(p.getUUID(), k -> new Rig(p));
	}

	private static void tell(ServerPlayer p, ServerLevel level, Vec3 at, String text) {
		boolean self = false;
		for (ServerPlayer o : level.players()) {
			if (o != p && o.distanceToSqr(at) > SEEN * SEEN) continue;
			NetworkHandler.sendFx(o, FxPacket.REDSTONE, p.getId(), text);
			self |= o == p;
		}
		if (!self) NetworkHandler.sendFx(p, FxPacket.REDSTONE, p.getId(), text);
	}

	private static void tell(ServerPlayer p, String text) {
		tell(p, p.serverLevel(), p.position(), text);
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		Spirit.sound(level, null, at, sound, volume, pitch);
	}

	private static Vec3 flat(Vec3 v) {
		Vec3 f = new Vec3(v.x, 0, v.z);
		return f.lengthSqr() < 1.0e-6 ? new Vec3(0, 0, 1) : f.normalize();
	}

	/** What the crosshair is on, no wall in between. */
	private static LivingEntity look(ServerPlayer p, double range, float wide, Predicate<Entity> who) {
		Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(range));
		Vec3 wall = p.serverLevel().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
		var hit = ProjectileUtil.getEntityHitResult(p.serverLevel(), p, eye, wall, new AABB(eye, wall).inflate(1.5), e -> e != p && who.test(e), wide);
		return hit != null && hit.getEntity() instanceof LivingEntity e ? e : null;
	}

	private static void push(LivingEntity e, Vec3 by) {
		double kept = Math.max(0, 1 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)) * (TimeScale.isBoss(e) ? 0.25 : 1);
		if (kept <= 0) return;
		e.setDeltaMovement(by.scale(kept));
		e.hurtMarked = true;
	}

	/** Damage in quick bursts: the hits of one volley must not swallow each other. */
	private static void burst(ServerPlayer p, LivingEntity e, float damage) {
		e.invulnerableTime = 0;
		// a hit's own knockback would carry them out of reach of the next one
		Vec3 going = e.getDeltaMovement();
		if (Handhelds.hurt(p, e, damage) && e.isAlive()) e.setDeltaMovement(going);
	}

	/** The speed that carries somebody this far (measured with 0.4 up): the ground brakes the first step, so who is in the air already needs less. */
	private static double flies(LivingEntity e, double blocks) {
		return Math.max(0, blocks) / (e.onGround() ? 5.2 : 8);
	}

	private static String num(double d) {
		return Spirit.num(d);
	}

	private static String xyz(Vec3 v) {
		return Spirit.xyz(v);
	}

	// ---------------------------------------------------------------
	// Key 1: the boots
	// ---------------------------------------------------------------

	static boolean boots(ServerPlayer p, long now, CastMode mode) {
		if (!AuraAbilities.checkCooldown(p, Ability.KICK_OFF, Ability.KICK_OFF.cooldownTicks(), now)) return false;
		if (p.isPassenger()) return Spirit.no(p, "Get off first.");
		return switch (mode) {
			case SNEAK -> stilts(p, now);
			case CHARGED -> bulldoze(p, now);
			default -> kickOff(p, now);
		};
	}

	private static boolean kickOff(ServerPlayer p, long now) {
		Rig r = rig(p);
		if (r.stilts > 0) endStilts(p, r);
		// (measured looking straight ahead)
		double speed = Math.max(0, AuraConfig.REDSTONE_KICK_RANGE) * (p.onGround() ? 0.2 : 0.14);
		Vec3 way = p.getLookAngle().scale(speed);
		p.stopFallFlying();
		Ultimates.move(p, way.add(0, 0.28 + (p.onGround() ? 0.08 : 0), 0));
		Earth.safeFall(p);
		tell(p, "kick," + xyz(p.position()));
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_REDSTONE, BendingAnimPacket.REDSTONE_KICK);
		sound(p.serverLevel(), p.position(), AuraSounds.REDSTONE_KICK.value(), 1f, 1f);
		Casts.used(p, Ability.KICK_OFF, now, 1.0);
		return true;
	}

	private static boolean stilts(ServerPlayer p, long now) {
		Rig r = rig(p);
		if (r.stilts > 0) return Spirit.no(p, "You already stand on them.");
		int ticks = Math.max(20, AuraConfig.REDSTONE_STILTS_TICKS);
		r.stilts = now + ticks;
		r.stiltsTotal = ticks;
		// standing on nothing: a server that forbids flying must not throw them out for it
		r.hadMayfly = p.getAbilities().mayfly;
		p.getAbilities().mayfly = true;
		tellStilts(p, r, now);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_REDSTONE, BendingAnimPacket.REDSTONE_STILTS);
		sound(p.serverLevel(), p.position(), AuraSounds.REDSTONE_STILTS.value(), 1f, 1f);
		Casts.used(p, Ability.KICK_OFF, now, AuraConfig.REDSTONE_STILTS_COOLDOWN_FACTOR);
		return true;
	}

	private static void tellStilts(ServerPlayer p, Rig r, long now) {
		tell(p, "stilts," + Math.max(0, r.stilts - now) + "," + r.stiltsTotal + "," + num(Mth.clamp(AuraConfig.REDSTONE_STILTS_HEIGHT, 1, 6)));
	}

	private static void endStilts(ServerPlayer p, Rig r) {
		r.stilts = 0;
		if (!r.hadMayfly && !p.isCreative() && !p.isSpectator()) p.getAbilities().mayfly = false;
		tell(p, r.level, p.position(), "stilts,0,1,3");
		sound(r.level, p.position(), AuraSounds.REDSTONE_FOLD.value(), 0.8f, 0.9f);
		if (p.isAlive()) Earth.safeFall(p);
	}

	private static boolean bulldoze(ServerPlayer p, long now) {
		Rig r = rig(p);
		if (r.dozer != null) return false;
		if (r.stilts > 0) endStilts(p, r);
		Dozer d = r.dozer = new Dozer();
		d.way = flat(p.getLookAngle());
		d.left = 16;
		d.speed = Math.max(1, AuraConfig.REDSTONE_DOZER_RANGE) / d.left;
		d.last = p.position();
		var step = p.getAttribute(Attributes.STEP_HEIGHT);
		if (step != null) step.addOrUpdateTransientModifier(new AttributeModifier(DOZE, 0.6, AttributeModifier.Operation.ADD_VALUE));
		tell(p, "dozer," + d.left + "," + num(Math.toDegrees(Math.atan2(-d.way.x, d.way.z))));
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_REDSTONE, BendingAnimPacket.REDSTONE_DOZER);
		sound(p.serverLevel(), p.position(), AuraSounds.REDSTONE_DOZER.value(), 1f, 1f);
		Casts.used(p, Ability.KICK_OFF, now, AuraConfig.REDSTONE_DOZER_COOLDOWN_FACTOR);
		return true;
	}

	private static void tickDozer(ServerPlayer p, Rig r) {
		Dozer d = r.dozer;
		Vec3 at = p.position();
		if (d.left < 15 && at.subtract(d.last).multiply(1, 0, 1).lengthSqr() < 0.01) d.stuck++;
		d.last = at;
		if (--d.left < 0 || d.stuck > 2 || Stun.isBusy(p)) {
			endDozer(p, r);
			return;
		}
		p.setDeltaMovement(d.way.x * d.speed, p.onGround() ? 0 : Math.max(-0.6, p.getDeltaMovement().y), d.way.z * d.speed);
		p.hurtMarked = true;
		double wide = Math.max(1, AuraConfig.REDSTONE_DOZER_WIDTH) / 2;
		Vec3 blade = at.add(d.way.scale(1.5));
		for (LivingEntity e : r.level.getEntitiesOfClass(LivingEntity.class, new AABB(blade, blade).inflate(wide + 1.5, 2, wide + 1.5), e -> Spirit.mayHurt(p, e))) {
			Vec3 to = e.position().subtract(at).multiply(1, 0, 1);
			double along = to.dot(d.way), off = Math.abs(to.x * -d.way.z + to.z * d.way.x);
			if (along > -0.2 && along < 2.3 + e.getBbWidth() / 2 && off < wide + e.getBbWidth() / 2 && !d.done.contains(e.getUUID()) && d.pushed.putIfAbsent(e.getUUID(), e) == null)
				sound(r.level, e.position(), AuraSounds.REDSTONE_FIST.value(), 0.7f, 0.8f);
		}
		for (LivingEntity e : new ArrayList<>(d.pushed.values())) {
			if (!e.isAlive() || e.level() != r.level) {
				d.pushed.remove(e.getUUID());
				continue;
			}
			// a wall behind them, at the feet and at the chest
			Vec3 mid = AuraFx.chest(e);
			boolean wall = r.level.clip(new ClipContext(mid, mid.add(d.way.scale(e.getBbWidth() / 2 + d.speed + 0.25)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e)).getType() != HitResult.Type.MISS;
			if (wall) {
				d.pushed.remove(e.getUUID());
				d.done.add(e.getUUID());
				HitOrigin.mark(e, at);
				Handhelds.hurt(p, e, AuraConfig.REDSTONE_DOZER_DAMAGE);
				int stun = Math.max(0, AuraConfig.REDSTONE_DOZER_STUN_TICKS);
				if (e instanceof ServerPlayer hit) Stun.stun(hit, stun);
				else if (stun > 0 && e.isAlive() && !TimeScale.isBoss(e)) TimeScale.slow(e, "bulldozed", 0, stun, p, false);
				tell(p, r.level, mid, "crush," + xyz(mid.add(d.way.scale(e.getBbWidth() / 2))));
				sound(r.level, mid, AuraSounds.REDSTONE_WALL.value(), 1f, 1f);
				continue;
			}
			double ahead = e.position().subtract(at).multiply(1, 0, 1).dot(d.way);
			push(e, d.way.scale(d.speed * (ahead < 1.9 ? 1.35 : 0.95)).add(0, e.onGround() ? 0.06 : Math.max(-0.4, e.getDeltaMovement().y), 0));
		}
	}

	private static void endDozer(ServerPlayer p, Rig r) {
		r.dozer = null;
		var step = p.getAttribute(Attributes.STEP_HEIGHT);
		if (step != null) step.removeModifier(DOZE);
		tell(p, r.level, p.position(), "dozer,0,0");
		sound(r.level, p.position(), AuraSounds.REDSTONE_FOLD.value(), 0.8f, 0.8f);
	}

	// ---------------------------------------------------------------
	// Key 2: the fist
	// ---------------------------------------------------------------

	static boolean fist(ServerPlayer p, long now, CastMode mode) {
		if (!AuraAbilities.checkCooldown(p, Ability.PISTON_FIST, Ability.PISTON_FIST.cooldownTicks(), now)) return false;
		return switch (mode) {
			case SNEAK -> sticky(p, now);
			case CHARGED -> jackhammer(p, now);
			default -> pistonFist(p, now);
		};
	}

	private static void shoot(ServerPlayer p, int kind, double far) {
		tell(p, "fist," + kind + "," + num(far) + "," + xyz(p.getLookAngle().scale(100)));
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_REDSTONE, kind == 1 ? BendingAnimPacket.REDSTONE_STICKY : BendingAnimPacket.REDSTONE_FIST);
	}

	private static boolean pistonFist(ServerPlayer p, long now) {
		double range = Math.max(1, AuraConfig.REDSTONE_FIST_RANGE);
		LivingEntity e = look(p, range, 0.45f, x -> Spirit.mayHurt(p, x));
		shoot(p, 0, e == null ? range : Math.min(range, AuraFx.chest(e).distanceTo(p.getEyePosition())));
		sound(p.serverLevel(), p.getEyePosition(), AuraSounds.REDSTONE_FIST.value(), 1f, 1f);
		if (e != null) {
			Rig r = rig(p);
			float damage = AuraConfig.REDSTONE_FIST_DAMAGE;
			if (r.spring > now) {
				damage += AuraConfig.REDSTONE_SHOCK_BONUS;
				r.spring = 0;
				tell(p, "spring,0");
			}
			HitOrigin.mark(e, p.getEyePosition());
			if (Handhelds.hurt(p, e, damage) && e.isAlive()) {
				push(e, flat(p.getLookAngle()).scale(flies(e, AuraConfig.REDSTONE_FIST_PUSH)).add(0, 0.38, 0));
				Flung f = new Flung();
				f.e = e;
				f.until = now + 16;
				r.flung.add(f);
			}
			Vec3 c = AuraFx.chest(e);
			AuraFx.particles(p.serverLevel(), ParticleTypes.CRIT, c.x, c.y, c.z, 10, 0.3, 0.3, 0.3, 0.25);
		}
		Casts.used(p, Ability.PISTON_FIST, now, 1.0);
		return true;
	}

	/** True = this one is done with. */
	private static boolean tickFlung(ServerPlayer p, Rig r, Flung f, long now) {
		if (now >= f.until || !f.e.isAlive() || f.e.level() != r.level) return true;
		// the first two ticks they may still stand against what is beside them
		if (f.until - now > 14 || !f.e.horizontalCollision && !walled(f.e)) return false;
		burst(p, f.e, AuraConfig.REDSTONE_FIST_WALL_DAMAGE);
		Vec3 c = AuraFx.chest(f.e);
		tell(p, r.level, c, "crush," + xyz(c));
		sound(r.level, c, AuraSounds.REDSTONE_WALL.value(), 1f, 1.1f);
		return true;
	}

	/** A player's client moves them, the server never sees them bump: look for the wall right where they are going. */
	private static boolean walled(LivingEntity e) {
		if (!(e instanceof ServerPlayer)) return false;
		Vec3 mid = AuraFx.chest(e), way = flat(e.getKnownMovement());
		return e.getKnownMovement().multiply(1, 0, 1).lengthSqr() > 0.02
				&& e.level().clip(new ClipContext(mid, mid.add(way.scale(e.getBbWidth() / 2 + 0.3)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e)).getType() != HitResult.Type.MISS;
	}

	private static boolean sticky(ServerPlayer p, long now) {
		double range = Math.max(2, AuraConfig.REDSTONE_STICKY_RANGE);
		ServerLevel level = p.serverLevel();
		// friends too: them it only pulls
		LivingEntity e = look(p, range, 0.4f, x -> Handhelds.enemy(p, x) || Spirit.friends(p, x));
		Vec3 eye = p.getEyePosition();
		HitResult block = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		if (e == null && block.getType() == HitResult.Type.MISS) {
			shoot(p, 1, range);
			sound(level, eye, AuraSounds.REDSTONE_STICKY.value(), 0.7f, 1.2f);
			// it came back empty: half the wait
			Casts.used(p, Ability.PISTON_FIST, now, 0.5);
			return true;
		}
		Vec3 to = e != null ? AuraFx.chest(e) : block.getLocation();
		shoot(p, 1, to.distanceTo(eye));
		sound(level, eye, AuraSounds.REDSTONE_STICKY.value(), 1f, 1f);
		if (e != null) {
			if (Spirit.mayHurt(p, e)) {
				HitOrigin.mark(e, eye);
				Handhelds.hurt(p, e, AuraConfig.REDSTONE_STICKY_DAMAGE);
			}
			// to a step in front of you
			Vec3 way = p.position().add(flat(p.getLookAngle()).scale(1.6)).subtract(e.position());
			double pull = e.onGround() ? 0.22 : 0.148;
			if (e.isAlive()) push(e, new Vec3(way.x * pull, Mth.clamp(way.y * 0.12 + 0.28, -0.4, 0.9), way.z * pull));
		} else {
			Vec3 way = to.subtract(p.position().add(0, 0.9, 0));
			p.stopFallFlying();
			Ultimates.move(p, new Vec3(way.x * 0.19, Mth.clamp(way.y * 0.17 + 0.24, -0.8, 1.5), way.z * 0.19));
			Earth.safeFall(p);
		}
		Casts.used(p, Ability.PISTON_FIST, now, AuraConfig.REDSTONE_STICKY_COOLDOWN_FACTOR);
		return true;
	}

	private static boolean jackhammer(ServerPlayer p, long now) {
		Rig r = rig(p);
		if (r.hammer != null) return false;
		r.hammer = new Hammer();
		r.hammer.next = now + 4;
		int hits = Math.max(1, AuraConfig.REDSTONE_HAMMER_HITS);
		tell(p, "hammer," + hits + "," + Math.max(10, AuraConfig.REDSTONE_HAMMER_EVERY_TICKS));
		Casts.used(p, Ability.PISTON_FIST, now, AuraConfig.REDSTONE_HAMMER_COOLDOWN_FACTOR);
		return true;
	}

	private static void tickHammer(ServerPlayer p, Rig r, long now) {
		if (Stun.isBusy(p)) {
			r.hammer = null;
			tell(p, "hammer,0,10");
			return;
		}
		if (now < r.hammer.next) return;
		r.hammer.next = now + Math.max(10, AuraConfig.REDSTONE_HAMMER_EVERY_TICKS);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_REDSTONE, BendingAnimPacket.REDSTONE_HAMMER);
		double range = Math.max(1, AuraConfig.REDSTONE_HAMMER_RANGE);
		Vec3 way = flat(p.getLookAngle()), mid = p.position().add(way.scale(range * 0.55)).add(0, 0.9, 0);
		for (LivingEntity e : Handhelds.enemies(p, r.level, mid, range * 0.65 + 0.6)) {
			if (!Spirit.mayHurt(p, e)) continue;
			burst(p, e, AuraConfig.REDSTONE_HAMMER_DAMAGE);
			if (e.isAlive()) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, Math.max(1, AuraConfig.REDSTONE_HAMMER_SLOW_TICKS), 1), p);
		}
		Vec3 at = p.position().add(way.scale(1.7));
		tell(p, "thump," + xyz(at));
		sound(r.level, at, AuraSounds.REDSTONE_HAMMER.value(), 1f, 0.95f + r.hammer.hits * 0.04f);
		if (++r.hammer.hits >= Math.max(1, AuraConfig.REDSTONE_HAMMER_HITS)) r.hammer = null;
	}

	// ---------------------------------------------------------------
	// Key 3: the pack
	// ---------------------------------------------------------------

	static boolean pack(ServerPlayer p, long now, CastMode mode) {
		if (!AuraAbilities.checkCooldown(p, Ability.VOLLEY, Ability.VOLLEY.cooldownTicks(), now)) return false;
		return switch (mode) {
			case SNEAK -> steam(p, now);
			case CHARGED -> watchMyBack(p, now);
			default -> volley(p, now);
		};
	}

	private static boolean volley(ServerPlayer p, long now) {
		int n = Mth.clamp(AuraConfig.REDSTONE_VOLLEY_BOLTS, 1, 12);
		tell(p, "volley," + n);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_REDSTONE, BendingAnimPacket.REDSTONE_VOLLEY);
		Rig start = rig(p);
		for (int i = 0; i < n; i++) {
			int nth = i;
			AuraFx.later(p.getServer(), 3 + i * 3, () -> {
				// torn off, dead or gone since then: the rest stays in the pack
				Rig r = RIGS.get(p.getUUID());
				if (!AuraFx.alive(p) || p.serverLevel() != start.level || r != null && r.lost[PACK] != null) return;
				fire(p, nth);
			});
		}
		Casts.used(p, Ability.VOLLEY, now, 1.0);
		return true;
	}

	private static void fire(ServerPlayer p, int nth) {
		Vec3 look = p.getLookAngle(), side = flat(look).cross(new Vec3(0, 1, 0));
		Vec3 from = p.getEyePosition().add(side.scale(0.38)).add(0, 0.18, 0);
		double range = Math.max(4, AuraConfig.REDSTONE_VOLLEY_RANGE);
		LivingEntity aimed = look(p, range, 0.3f, e -> Spirit.mayHurt(p, e));
		Vec3 eye = p.getEyePosition();
		Vec3 to = aimed != null ? AuraFx.chest(aimed) : p.serverLevel().clip(new ClipContext(eye, eye.add(look.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
		var random = p.getRandom();
		double off = nth == 0 ? 0 : 0.012;
		Vec3 way = to.subtract(from).normalize().add((random.nextDouble() - 0.5) * 2 * off, (random.nextDouble() - 0.5) * 2 * off, (random.nextDouble() - 0.5) * 2 * off).normalize();
		Bolt b = new Bolt();
		b.at = from;
		b.way = way;
		b.left = range;
		rig(p).bolts.add(b);
		double wall = p.serverLevel().clip(new ClipContext(from, from.add(way.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation().distanceTo(from);
		tell(p, "bolt," + xyz(from) + "," + xyz(way.scale(100)) + "," + num(wall));
		sound(p.serverLevel(), from, AuraSounds.REDSTONE_BOLT.value(), 0.8f, 0.95f + nth * 0.04f);
	}

	private static final double BOLT_SPEED = 2.2;

	/** True = it has hit something. */
	private static boolean fly(ServerPlayer p, Rig r, Bolt b) {
		double step = Math.min(BOLT_SPEED, b.left);
		Vec3 to = b.at.add(b.way.scale(step));
		HitResult wall = r.level.clip(new ClipContext(b.at, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		Vec3 end = wall.getLocation();
		var hit = ProjectileUtil.getEntityHitResult(r.level, p, b.at, end, new AABB(b.at, end).inflate(1), e -> Spirit.mayHurt(p, e), 0.3f);
		if (hit != null && hit.getEntity() instanceof LivingEntity e) {
			HitOrigin.mark(e, b.at);
			burst(p, e, AuraConfig.REDSTONE_VOLLEY_DAMAGE);
			Vec3 where = e.getBoundingBox().inflate(0.1).clip(b.at, end).orElse(AuraFx.chest(e));
			tell(p, r.level, where, "ping," + xyz(where));
			return true;
		}
		b.at = to;
		b.left -= step;
		if (wall.getType() != HitResult.Type.MISS) tell(p, r.level, end, "ping," + xyz(end));
		return b.left <= 0.01 || wall.getType() != HitResult.Type.MISS;
	}

	private static boolean steam(ServerPlayer p, long now) {
		ServerLevel level = p.serverLevel();
		double r = Math.max(1, AuraConfig.REDSTONE_STEAM_RADIUS);
		Vec3 mid = p.position().add(0, 0.9, 0);
		p.clearFire();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(mid, mid).inflate(r), e -> e != p && e.isAlive() && AuraFx.chest(e).distanceToSqr(mid) <= r * r)) {
			if (Spirit.friends(p, e)) e.clearFire();
			else if (Handhelds.enemy(p, e)) push(e, flat(e.position().subtract(p.position())).scale(flies(e, AuraConfig.REDSTONE_STEAM_PUSH)).add(0, 0.42, 0));
		}
		tell(p, "steam," + num(r));
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_REDSTONE, BendingAnimPacket.REDSTONE_STEAM);
		sound(level, mid, AuraSounds.REDSTONE_STEAM.value(), 1f, 1f);
		Casts.used(p, Ability.VOLLEY, now, AuraConfig.REDSTONE_STEAM_COOLDOWN_FACTOR);
		return true;
	}

	private static boolean watchMyBack(ServerPlayer p, long now) {
		Rig r = rig(p);
		r.watch = now + Math.max(20, AuraConfig.REDSTONE_WATCH_TICKS);
		r.nextShot = now + 10;
		tell(p, "watch," + (r.watch - now));
		sound(p.serverLevel(), p.position(), AuraSounds.REDSTONE_UNFOLD.value(), 1f, 1f);
		Casts.used(p, Ability.VOLLEY, now, AuraConfig.REDSTONE_WATCH_COOLDOWN_FACTOR);
		return true;
	}

	private static void tickWatch(ServerPlayer p, Rig r, long now) {
		if (now >= r.watch) {
			r.watch = 0;
			tell(p, "watch,0");
			sound(r.level, p.position(), AuraSounds.REDSTONE_FOLD.value(), 0.7f, 1.1f);
			return;
		}
		if ((r.watch - now) % 20 == 0) tell(p, "watch," + (r.watch - now));
		if (now < r.nextShot) return;
		double range = Math.max(1, AuraConfig.REDSTONE_WATCH_RANGE);
		Vec3 back = flat(Vec3.directionFromRotation(0, p.getYRot())).scale(-1), from = p.position().add(back.scale(0.4)).add(0, 1.75, 0);
		LivingEntity best = null;
		double near = range * range;
		for (LivingEntity e : r.level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(range), e -> Spirit.mayHurt(p, e))) {
			Vec3 to = AuraFx.chest(e).subtract(from);
			if (to.lengthSqr() > near || flat(to).dot(back) < 0.15 || !p.hasLineOfSight(e)) continue;
			near = to.lengthSqr();
			best = e;
		}
		if (best == null) return;
		r.nextShot = now + Math.max(5, AuraConfig.REDSTONE_WATCH_EVERY_TICKS);
		HitOrigin.mark(best, from);
		burst(p, best, AuraConfig.REDSTONE_WATCH_DAMAGE);
		tell(p, "shot," + xyz(AuraFx.chest(best)));
		sound(r.level, from, AuraSounds.REDSTONE_BOLT.value(), 0.6f, 1.25f);
	}

	// ---------------------------------------------------------------
	// Passives: Spare Parts, Shock Absorbers
	// ---------------------------------------------------------------

	/** Which abilities don't work right now: the part they come from is off. */
	static boolean refuses(ServerPlayer p, Ability a) {
		if (RIGS.isEmpty()) return false;
		Rig r = RIGS.get(p.getUUID());
		if (r == null) return false;
		for (int i = 0; i < 3; i++) {
			if (KEY[i] != a || r.lost[i] == null) continue;
			Spirit.no(p, "Your " + PART[i] + (i == BOOTS ? " are" : " is") + " off. Pick " + (i == BOOTS ? "them" : "it") + " up or wait "
					+ Math.max(1, (r.lost[i].until - Spirit.now(p) + 19) / 20) + "s.");
			return true;
		}
		return false;
	}

	/** AuraPoints.onIncomingDamage: what is left of the hit. */
	public static float onIncoming(LivingEntity victim, DamageSource source, float amount) {
		if (!(victim instanceof ServerPlayer p) || amount <= 0 || p.getServer() == null || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return amount;
		AuraPlayerData data = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		if (data.aura != AuraType.REDSTONE) return amount;
		if (source.is(DamageTypeTags.IS_FALL))
			return AuraAbilities.hasAbility(data, Ability.SHOCK_ABSORBERS) ? amount * (float) Mth.clamp(1 - AuraConfig.REDSTONE_SHOCK_FALL_REDUCTION, 0, 1) : amount;
		if (source.getEntity() == null || source.getEntity() == p || amount < AuraConfig.REDSTONE_SPARE_HIT || p.isInvulnerable() || p.isCreative() || p.invulnerableTime > 10
				|| !AuraAbilities.hasAbility(data, Ability.SPARE_PARTS)) return amount;
		Rig r = rig(p);
		List<Integer> on = new ArrayList<>();
		for (int i = 0; i < 3; i++) if (r.lost[i] == null) on.add(i);
		if (on.isEmpty()) return amount;
		tearOff(p, r, on.get(p.getRandom().nextInt(on.size())), source.getEntity());
		return amount * (float) Mth.clamp(AuraConfig.REDSTONE_SPARE_DAMAGE_TAKEN, 0, 1);
	}

	private static void tearOff(ServerPlayer p, Rig r, int part, Entity by) {
		long now = Spirit.now(p);
		Lost l = new Lost();
		l.since = now;
		l.until = now + Math.max(20, AuraConfig.REDSTONE_SPARE_TICKS);
		l.before = AuraAbilities.cooldownTicksLeft(p, KEY[part], now);
		// away from whoever hit you, a few steps to the side: getting it back costs a little courage
		Vec3 away = flat(p.position().subtract(by.position())).yRot((p.getRandom().nextFloat() - 0.5f) * 2.6f);
		Vec3 from = p.position().add(0, 0.6, 0);
		Vec3 end = r.level.clip(new ClipContext(from, from.add(away.scale(2.6)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation().subtract(away.scale(0.3));
		HitResult ground = r.level.clip(new ClipContext(end, end.add(0, -6, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
		l.at = ground.getLocation();
		r.lost[part] = l;
		if (part == BOOTS) {
			if (r.stilts > 0) endStilts(p, r);
			if (r.dozer != null) endDozer(p, r);
		} else if (part == FIST && r.hammer != null) {
			r.hammer = null;
			tell(p, "hammer,0,10");
		} else if (part == PACK && r.watch > 0) {
			r.watch = 0;
			tell(p, "watch,0");
		}
		AuraAbilities.atLeastCooldown(p, KEY[part], (int) (l.until - now), now);
		tell(p, "lost," + part + "," + xyz(l.at) + "," + (l.until - now));
		Spirit.say(p, "Your " + PART[part] + (part == BOOTS ? " are" : " is") + " knocked off. Pick " + (part == BOOTS ? "them" : "it") + " up!", ChatFormatting.RED);
		sound(r.level, p.position(), AuraSounds.REDSTONE_PART_OFF.value(), 1f, 1f);
	}

	private static void tickLost(ServerPlayer p, Rig r, long now) {
		for (int i = 0; i < 3; i++) {
			Lost l = r.lost[i];
			if (l == null) continue;
			double reach = Math.max(0.5, AuraConfig.REDSTONE_SPARE_PICKUP);
			// not in the moment it flies off
			boolean got = now - l.since > 12 && p.position().distanceToSqr(l.at) <= reach * reach;
			if (!got && now < l.until) continue;
			r.lost[i] = null;
			// what the key was still cooling down from before goes on as if nothing had happened
			if (got) AuraAbilities.setCooldown(p, KEY[i], (int) Math.max(0, l.before - (now - l.since)), now);
			tell(p, "found," + i + "," + (got ? 1 : 0));
			sound(r.level, p.position(), AuraSounds.REDSTONE_PART_ON.value(), got ? 1f : 0.6f, 1f);
		}
	}

	public static void tickPassives(ServerPlayer p, AuraPlayerData data, long now) {
		if (data.aura != AuraType.REDSTONE) {
			if (!FALLEN.isEmpty()) FALLEN.remove(p.getUUID());
			return;
		}
		float fell = p.fallDistance;
		Float before = FALLEN.put(p.getUUID(), fell);
		if (before == null || before < AuraConfig.REDSTONE_SHOCK_BLOCKS || fell >= before || !p.onGround() || !AuraAbilities.hasAbility(data, Ability.SHOCK_ABSORBERS)) return;
		int ticks = Math.max(20, AuraConfig.REDSTONE_SHOCK_BONUS_TICKS);
		rig(p).spring = now + ticks;
		tell(p, "spring," + ticks);
		Spirit.say(p, "Your next Piston Fist hits harder.", ChatFormatting.RED);
		sound(p.serverLevel(), p.position(), AuraSounds.REDSTONE_FOLD.value(), 0.8f, 0.7f);
	}

	// ---------------------------------------------------------------
	// Last Stop
	// ---------------------------------------------------------------

	static boolean lastStop(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.LAST_STOP, Ability.LAST_STOP.cooldownTicks(), now)) return false;
		Rig r = rig(p);
		if (r.track != null) return false;
		double range = Math.max(8, AuraConfig.REDSTONE_LAST_RANGE);
		Track t = new Track(++trackIds);
		// the one under the crosshair, even past somebody who stands beside the line
		t.target = look(p, range, 0.25f, x -> Spirit.mayHurt(p, x));
		if (t.target == null) t.target = look(p, range, 1.2f, x -> Spirit.mayHurt(p, x));
		if (t.target == null) {
			Vec3 eye = p.getEyePosition();
			HitResult hit = r.level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
			t.aim = hit.getType() != HitResult.Type.MISS ? hit.getLocation() : p.position().add(flat(p.getLookAngle()).scale(range * 0.6));
		} else t.aim = t.target.position();
		if (t.aim.subtract(p.position()).multiply(1, 0, 1).lengthSqr() < 9) return Spirit.no(p, "Too close: the track needs a few blocks.");
		t.yaw = (float) Math.toDegrees(Math.atan2(-(t.aim.x - p.getX()), t.aim.z - p.getZ()));
		Vec3 first = p.position().add(flat(t.aim.subtract(p.position())).scale(1.3));
		Double y = floor(r.level, p, first, p.getY(), t.aim.y);
		if (y == null) return Spirit.no(p, "No room for the track here.");
		t.points.add(new Vec3(first.x, y, first.z));
		r.track = t;
		tell(p, "throw," + t.id + "," + xyz(t.points.get(0)));
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ULTIMATE, Ultimates.variant(Ability.LAST_STOP));
		NetworkHandler.sendTitle(p, Component.empty(), Component.literal("⚙ " + Ability.LAST_STOP.displayName + " ⚙").withStyle(x -> x.withColor(RED).withBold(true)), 3, 26, 8);
		sound(r.level, p.position(), AuraSounds.REDSTONE_THROW.value(), 1.5f, 1f);
		AuraAbilities.markUsed(p, Ability.LAST_STOP, now);
		return true;
	}

	/** Where the track can lie at this spot, coming from height {@code from}: the ground, up walls of up to 8 blocks. Over a gap it goes straight on,
	 *  or a block down a piece if it has to get lower ({@code goal}). Null = no way on. */
	private static Double floor(ServerLevel level, Entity self, Vec3 at, double from, double goal) {
		Vec3 top = new Vec3(at.x, from + 1.3, at.z);
		for (int up = 0; up <= 8; up++) {
			Vec3 start = top.add(0, up, 0);
			var here = level.getBlockState(BlockPos.containing(start));
			if (!here.getCollisionShape(level, BlockPos.containing(start)).isEmpty()) continue;
			HitResult hit = level.clip(new ClipContext(start, start.add(0, -up - 2.4, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, self));
			return hit.getType() == HitResult.Type.MISS ? (goal < from - 0.5 ? from - 1 : from) : hit.getLocation().y;
		}
		return null;
	}

	/** The thrown rails fly on and lie down behind themselves, one block after the other. */
	private static void lay(ServerPlayer p, Rig r, Track t) {
		t.ticks++;
		// out of the hand first
		if (t.ticks < 5) return;
		t.owed += Math.max(0.4, AuraConfig.REDSTONE_LAST_LAY_SPEED);
		if (t.target != null && t.target.isAlive() && t.target.level() == r.level) t.aim = t.target.position();
		while (t.owed >= 1) {
			t.owed--;
			Vec3 last = t.points.get(t.points.size() - 1), to = t.aim.subtract(last).multiply(1, 0, 1);
			double left = to.length();
			if (left < 0.6 || t.points.size() > Math.max(8, AuraConfig.REDSTONE_LAST_LENGTH)) {
				laid(p, r, t);
				return;
			}
			float want = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
			// it bends after them, it does not turn on the spot; close to the end it may
			float turn = left < 3 ? 70 : 24;
			t.yaw += Mth.clamp(Mth.wrapDegrees(want - t.yaw), -turn, turn);
			Vec3 way = Vec3.directionFromRotation(0, t.yaw), next = last.add(way.scale(Math.min(1, left)));
			Double y = floor(r.level, p, next, last.y, t.aim.y);
			if (y == null) {
				laid(p, r, t);
				return;
			}
			next = new Vec3(next.x, y, next.z);
			t.points.add(next);
			tell(p, r.level, next, "rail," + t.id + "," + (t.points.size() - 1) + "," + xyz(next));
			if (t.points.size() % 2 == 0) sound(r.level, next, AuraSounds.REDSTONE_RAIL.value(), 1.2f, 0.9f + r.level.random.nextFloat() * 0.2f);
		}
	}

	private static void laid(ServerPlayer p, Rig r, Track t) {
		for (int i = 1; i < t.points.size(); i++) t.total += t.points.get(i).distanceTo(t.points.get(i - 1));
		t.length = Mth.clamp((int) Math.round(t.total * 1.1), 16, Math.max(16, AuraConfig.REDSTONE_LAST_CART_TICKS));
		t.cart = 0;
		Vec3 end = t.points.get(t.points.size() - 1);
		tell(p, r.level, end, "cart," + t.id + "," + CART_WAITS + "," + t.length);
		sound(r.level, t.points.get(0), AuraSounds.REDSTONE_CART.value(), 2f, 1f);
		// whoever stands at the end hears it coming
		sound(r.level, end, AuraSounds.REDSTONE_FUSE.value(), 1.5f, 1f);
	}

	/** Ticks the cart takes to fold out and be stamped off. */
	private static final int CART_WAITS = 8;

	/** How far along the track the cart is after a share 0..1 of its time (client/RedstoneFx uses the same). */
	public static double along(double share) {
		return Math.pow(Mth.clamp(share, 0, 1), 1.55);
	}

	/** The point {@code far} blocks along the track. */
	public static Vec3 on(List<Vec3> points, double far) {
		for (int i = 1; i < points.size(); i++) {
			Vec3 a = points.get(i - 1), b = points.get(i);
			double d = a.distanceTo(b);
			if (far <= d || i == points.size() - 1) return a.lerp(b, d < 1.0e-6 ? 1 : Mth.clamp(far / d, 0, 1));
			far -= d;
		}
		return points.get(0);
	}

	private static void ride(ServerPlayer p, Rig r, Track t) {
		int go = t.cart++ - CART_WAITS;
		if (go < 0) return;
		Vec3 end = t.points.get(t.points.size() - 1);
		if (go >= t.length) {
			blow(p, r, t, end);
			return;
		}
		Vec3 a = on(t.points, t.total * along(go / (double) t.length)), b = on(t.points, t.total * along((go + 1) / (double) t.length));
		for (LivingEntity e : r.level.getEntitiesOfClass(LivingEntity.class, new AABB(a, b).inflate(1.6), e -> Spirit.mayHurt(p, e) && !t.hit.contains(e.getUUID()))) {
			// the ones at the end get the TNT
			if (e.position().distanceToSqr(end) < 2.5 * 2.5) continue;
			Vec3 way = flat(b.subtract(a)), to = e.position().subtract(a).multiply(1, 0, 1);
			double off = to.x * -way.z + to.z * way.x;
			if (Math.abs(off) > 1 + e.getBbWidth() / 2) continue;
			t.hit.add(e.getUUID());
			HitOrigin.mark(e, a);
			Handhelds.hurt(p, e, AuraConfig.REDSTONE_LAST_TRACK_DAMAGE);
			if (e.isAlive()) push(e, new Vec3(-way.z, 0, way.x).scale(off < 0 ? -0.9 : 0.9).add(way.scale(0.4)).add(0, 0.5, 0));
			sound(r.level, AuraFx.chest(e), AuraSounds.REDSTONE_WALL.value(), 1f, 0.9f);
		}
	}

	private static void blow(ServerPlayer p, Rig r, Track t, Vec3 end) {
		r.track = null;
		Vec3 mid = end.add(0, 0.8, 0);
		double radius = Math.max(1, AuraConfig.REDSTONE_LAST_RADIUS);
		AuraFx.particles(r.level, ParticleTypes.EXPLOSION_EMITTER, mid.x, mid.y, mid.z, 1, 0, 0, 0, 0);
		AuraFx.burst(r.level, mid.x, mid.y, mid.z, ParticleTypes.LAVA, 14, 1.0, 0);
		AuraFx.burst(r.level, mid.x, mid.y, mid.z, AuraFx.dust(RED, 2.0f), 40, radius * 0.4, 0);
		for (LivingEntity e : Handhelds.enemies(p, r.level, mid, radius + 0.5)) {
			if (!Spirit.mayHurt(p, e)) continue;
			double share = Mth.clamp((AuraFx.chest(e).distanceTo(mid) - 1) / Math.max(0.1, radius - 1), 0, 1);
			burst(p, e, (float) Mth.lerp(share, AuraConfig.REDSTONE_LAST_DAMAGE, AuraConfig.REDSTONE_LAST_EDGE_DAMAGE));
			if (e.isAlive()) push(e, flat(e.position().subtract(end)).scale(1.0 - 0.4 * share).add(0, 0.6, 0));
		}
		tell(p, r.level, end, "boom," + t.id);
		sound(r.level, mid, AuraSounds.REDSTONE_BOOM.value(), 3f, 1f);
		ImpactFeel.frame(p, mid, radius, RED, 170);
	}

	// ---------------------------------------------------------------
	// Every tick, and the end
	// ---------------------------------------------------------------

	public static void tickAll(MinecraftServer server) {
		if (RIGS.isEmpty()) return;
		long now = server.getTickCount();
		for (UUID id : new ArrayList<>(RIGS.keySet())) {
			Rig r = RIGS.get(id);
			if (r == null) continue;
			ServerPlayer p = Handhelds.player(server, id);
			try {
				AuraPlayerData data = AuraState.get(server).getOrCreate(id);
				if (p == null || p.isRemoved() || !p.isAlive() || p.serverLevel() != r.level || Duel.isIn(p) != r.duel || data.aura != r.aura || data.locked
						|| AuraAbilities.allLocked || p.isSpectator()) drop(p, id, r);
				else tick(p, r, now);
			} catch (Exception e) {
				AuraPoints.LOGGER.error("Redstone failed", e);
				drop(p, id, r);
			}
		}
	}

	private static void tick(ServerPlayer p, Rig r, long now) {
		if (r.stilts > 0) {
			p.fallDistance = 0;
			if (now >= r.stilts || p.isPassenger() || p.isFallFlying() || p.isInWater()) endStilts(p, r);
			else if ((r.stilts - now) % 20 == 0) tellStilts(p, r, now);
		}
		if (r.dozer != null) tickDozer(p, r);
		if (r.hammer != null) tickHammer(p, r, now);
		if (r.watch > 0) tickWatch(p, r, now);
		r.bolts.removeIf(b -> fly(p, r, b));
		r.flung.removeIf(f -> tickFlung(p, r, f, now));
		tickLost(p, r, now);
		if (r.spring > 0 && now >= r.spring) {
			r.spring = 0;
			tell(p, "spring,0");
		}
		if (r.track != null) {
			if (r.track.cart < 0) lay(p, r, r.track);
			else ride(p, r, r.track);
		}
		if (r.empty()) RIGS.remove(p.getUUID(), r);
	}

	/** Whatever they have running ends. {@code p} may be null. */
	private static void drop(ServerPlayer p, UUID id, Rig r) {
		RIGS.remove(id, r);
		FALLEN.remove(id);
		if (p == null) return;
		if (r.stilts > 0) endStilts(p, r);
		if (r.dozer != null) endDozer(p, r);
		for (int i = 0; i < 3; i++) if (r.lost[i] != null) AuraAbilities.setCooldown(p, KEY[i], (int) Math.max(0, r.lost[i].before - (Spirit.now(p) - r.lost[i].since)), Spirit.now(p));
		tell(p, r.level, p.position(), "over");
		if (p.serverLevel() != r.level) tell(p, "over");
	}

	/** Logout, an arena or duel beginning, another aura: gone at once. */
	public static void forget(ServerPlayer p) {
		FALLEN.remove(p.getUUID());
		Rig r = RIGS.get(p.getUUID());
		if (r != null) drop(p, p.getUUID(), r);
	}

	/** Stun, freeze, a root (Stun.breakHolds): the moves that go on by themselves stop. */
	static void breakHolds(ServerPlayer p) {
		Rig r = RIGS.get(p.getUUID());
		if (r == null) return;
		if (r.dozer != null) endDozer(p, r);
		if (r.hammer != null) {
			r.hammer = null;
			tell(p, "hammer,0,10");
		}
	}

	public static void clearAll(MinecraftServer server) {
		for (UUID id : new ArrayList<>(RIGS.keySet())) drop(server == null ? null : Handhelds.player(server, id), id, RIGS.get(id));
		RIGS.clear();
		FALLEN.clear();
	}

	// ---------------------------------------------------------------
	// For the dev test
	// ---------------------------------------------------------------

	/** "stilts dozer hammer watch bolts lost track" of a player, 0 or 1 or how many. */
	public static String devState(ServerPlayer p) {
		Rig r = RIGS.get(p.getUUID());
		if (r == null) return "0 0 0 0 0 0 0";
		int lost = 0;
		for (Lost l : r.lost) if (l != null) lost++;
		return (r.stilts > 0 ? 1 : 0) + " " + (r.dozer != null ? 1 : 0) + " " + (r.hammer != null ? 1 : 0) + " " + (r.watch > 0 ? 1 : 0) + " " + r.bolts.size() + " " + lost + " " + (r.track != null ? 1 : 0);
	}

	public static List<Vec3> devTrack(ServerPlayer p) {
		Rig r = RIGS.get(p.getUUID());
		return r == null || r.track == null ? List.of() : List.copyOf(r.track.points);
	}

	public static Vec3 devLost(ServerPlayer p) {
		Rig r = RIGS.get(p.getUUID());
		if (r != null) for (Lost l : r.lost) if (l != null) return l.at;
		return null;
	}
}
