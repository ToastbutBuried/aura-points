package com.toast.aurapoints.ability;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Fireball;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Incandescent, Light's third branch: a white flame that makes you stronger the hotter you run and hurts you when you run too
 * hot. No healing anywhere in it. White Heat is the bar (0..1): every cast fills it, it cools when you stop; full, a cast costs
 * health. Fire is only borrowed: no block is ever lit, put out or placed, and no weapon is changed. The pictures (the burning
 * blade, the long blade, comet, star, the body of light) are the clients' (client/WhiteFire, FxPacket.WHITE).
 */
public final class Incandescent {

	private Incandescent() {
	}

	static final int WHITE = 0xFFFDF0, GOLD = 0xFFE9A8;
	private static final ResourceLocation SEAR = ResourceLocation.fromNamespaceAndPath("aurapoints", "light_incandescent_sear");

	/** What one Incandescent carries around. */
	private static final class State {
		double heat;
		long lastCast = Long.MIN_VALUE / 2;
		int sentHeat = -1;
		/** Fire caught by Call Fire, and until when. */
		int fire;
		long fireUntil;
		Star star;
		Dash dash;
		Sweep sweep;
		/** No abilities until then (after the Ultimate). */
		long burntUntil;
		/** Unbowed: what was left of each effect a tick ago. */
		final Map<Holder<MobEffect>, Integer> seen = new HashMap<>();
	}

	/** White fire on somebody's weapon (your own, or a friend's by Hand Over). */
	private static final class Blade {
		int hits;
		long until;
		float damage;
		UUID from;
	}

	private record Star(ServerLevel level, Vec3 at, long until) {
	}

	private static final class Dash {
		Vec3 dir, last, to;
		double speed;
		int left;
		final Set<Integer> hit = new HashSet<>();
	}

	private static final class Sweep {
		int age;
		final Set<Integer> hit = new HashSet<>();
	}

	private static final class Comet {
		ServerPlayer owner;
		ServerLevel level;
		Vec3 at, dir;
		double flown;
		int fire, id;
	}

	/** Nothing But Light. */
	private static final class Form {
		int age;
		boolean mayfly, flying;
		float speed;
		ServerLevel level;
	}

	private static final Map<UUID, State> STATES = new HashMap<>();
	private static final Map<UUID, Blade> BLADES = new HashMap<>();
	private static final Map<UUID, Form> FORMS = new HashMap<>();
	private static final List<Comet> COMETS = new ArrayList<>();
	private static final Map<LivingEntity, Long> SEARED = new WeakHashMap<>();
	/** Whose white fire burns on an enemy, until when: a second Incandescent's Kindle adds nothing on the same one. */
	private static final Map<LivingEntity, Mark> MARKS = new WeakHashMap<>();
	private static int cometId;

	private record Mark(UUID by, long until) {
	}

	private static final List<Holder<MobEffect>> SHORTENED = List.of(MobEffects.BLINDNESS, MobEffects.DARKNESS, MobEffects.WITHER);

	private static State state(ServerPlayer p) {
		return STATES.computeIfAbsent(p.getUUID(), k -> new State());
	}

	private static long now(ServerPlayer p) {
		return p.getServer() == null ? 0 : p.getServer().getTickCount();
	}

	private static void tell(ServerPlayer p, String text) {
		NetworkHandler.sendFxTracking(p, FxPacket.WHITE, p.getId(), text);
	}

	private static void say(ServerPlayer p, String text, ChatFormatting color) {
		p.displayClientMessage(Component.literal(text).withStyle(color), true);
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	private static void sparks(ServerLevel level, Vec3 at, int n, double spread, double speed) {
		AuraFx.particles(level, ParticleTypes.END_ROD, at.x, at.y, at.z, n, spread, spread, spread, speed);
		AuraFx.particles(level, AuraFx.dust(GOLD, 1.1f), at.x, at.y, at.z, n, spread, spread, spread, 0);
	}

	private static boolean own(Ability a) {
		return a == Ability.KINDLE || a == Ability.CALL_FIRE || a == Ability.STREAK;
	}

	// ---------------------------------------------------------------
	// White Heat
	// ---------------------------------------------------------------

	/** 0 (cold) .. 1 (every further cast burns you). */
	public static double heat(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		return s == null ? 0 : s.heat;
	}

	private static boolean canPay(ServerPlayer p, float cost) {
		return p.getAbilities().invulnerable || p.getHealth() > cost + 1;
	}

	/** Health for heat: it never takes the last bit, whoever can't pay is refused before the cast. */
	private static void pay(ServerPlayer p, float cost) {
		if (cost <= 0 || p.getAbilities().invulnerable) return;
		p.setHealth(Math.max(1, p.getHealth() - cost));
		Vec3 c = AuraFx.chest(p);
		AuraFx.particles(p.serverLevel(), ParticleTypes.FLAME, c.x, c.y, c.z, 12, 0.3, 0.5, 0.3, 0.02);
		sound(p.serverLevel(), c, AuraSounds.FIRE_EXTINGUISH.value(), 0.6f, 1.5f);
	}

	/** Before a cast (AuraAbilities.tryActivate): burnt out, made of light, or too hot with too little health left. */
	static boolean refuses(ServerPlayer p, Ability a) {
		if (!own(a)) return false;
		if (FORMS.containsKey(p.getUUID())) {
			say(p, "You are nothing but light: fists only.", ChatFormatting.GRAY);
			return true;
		}
		State s = STATES.get(p.getUUID());
		if (s == null) return false;
		long left = s.burntUntil - now(p);
		if (left > 0) {
			say(p, String.format(Locale.ROOT, "Burnt out: %.1fs", left / 20.0), ChatFormatting.GRAY);
			return true;
		}
		if (s.heat >= 1 && !canPay(p, AuraConfig.LIGHT_INCANDESCENT_HEAT_COST)) {
			say(p, "Too hot, and no health left to burn. Cool down.", ChatFormatting.RED);
			return true;
		}
		return false;
	}

	/** A cast went off: it heats you up, and at full heat it burns. */
	static void casted(ServerPlayer p, Ability a) {
		if (!own(a) || p.getServer() == null || !AuraAbilities.hasAbility(AuraState.get(p.getServer()).getOrCreate(p.getUUID()), Ability.WHITE_HEAT)) return;
		State s = state(p);
		if (s.heat >= 1) pay(p, AuraConfig.LIGHT_INCANDESCENT_HEAT_COST);
		boolean was = s.heat >= 1;
		s.heat = Math.min(1, s.heat + Math.max(0, AuraConfig.LIGHT_INCANDESCENT_HEAT_CAST));
		if (s.heat > 0.9999) s.heat = 1;
		s.lastCast = now(p);
		if (!was && s.heat >= 1) {
			sound(p.serverLevel(), p.position(), AuraSounds.BLAZE_SHOOT.value(), 0.5f, 1.7f);
			say(p, "White hot: every cast burns you now.", ChatFormatting.GOLD);
		}
		sendHeat(p, s);
	}

	private static void sendHeat(ServerPlayer p, State s) {
		int permille = (int) Math.round(s.heat * 1000);
		if (permille == s.sentHeat) return;
		s.sentHeat = permille;
		NetworkHandler.sendFx(p, FxPacket.WHITE, p.getId(), "heat," + permille);
	}

	/** What a hit does (AuraPoints.applyAttackerBonuses): bare hands of light, white fire on the weapon, White Heat. */
	public static float onHit(ServerPlayer p, AuraPlayerData data, LivingEntity victim, float amount, boolean melee, boolean abilityHit) {
		if (amount <= 0 || victim == p) return amount;
		boolean swing = melee && !abilityHit;
		if (FORMS.containsKey(p.getUUID())) {
			if (!swing) return amount;
			// whatever is in the hand does not count, only how far the swing was wound up
			double full = Math.max(0.5, p.getAttributeValue(Attributes.ATTACK_DAMAGE));
			burn(p, victim, AuraConfig.LIGHT_INCANDESCENT_KINDLE_BURN_TICKS);
			sparks((ServerLevel) victim.level(), AuraFx.chest(victim), 8, 0.25, 0.12);
			return (float) (AuraConfig.LIGHT_INCANDESCENT_ULT_FIST_DAMAGE * Mth.clamp(amount / full, 0.1, 1.5));
		}
		Blade b = BLADES.get(p.getUUID());
		if (b != null && swing && b.hits > 0) {
			Mark m = MARKS.get(victim);
			// a second Incandescent's fire on the same enemy adds nothing
			if (m == null || m.by.equals(b.from) || m.until < now(p)) {
				amount += b.damage;
				MARKS.put(victim, new Mark(b.from, now(p) + AuraConfig.LIGHT_INCANDESCENT_KINDLE_BURN_TICKS));
			}
			burn(p, victim, AuraConfig.LIGHT_INCANDESCENT_KINDLE_BURN_TICKS);
			Vec3 c = AuraFx.chest(victim);
			sparks((ServerLevel) victim.level(), c, 6, 0.25, 0.1);
			sound(p.serverLevel(), c, AuraSounds.FIRECHARGE_USE.value(), 0.5f, 1.6f);
			if (--b.hits <= 0) douse(p);
		}
		if (AuraAbilities.hasAbility(data, Ability.WHITE_HEAT)) amount *= (float) (1 + Math.max(0, AuraConfig.LIGHT_INCANDESCENT_HEAT_DAMAGE) * heat(p));
		return amount;
	}

	private static void burn(ServerPlayer p, LivingEntity e, int ticks) {
		e.igniteForTicks(Math.max(e.getRemainingFireTicks(), Math.max(1, ticks)));
	}

	// ---------------------------------------------------------------
	// Key 1: Kindle, Sear, Long Blade
	// ---------------------------------------------------------------

	private static void light(ServerPlayer holder, UUID from, float damage, int hits) {
		Blade b = new Blade();
		b.hits = Math.max(1, hits);
		b.damage = Math.max(0, damage);
		b.from = from;
		b.until = now(holder) + Math.max(20, AuraConfig.LIGHT_INCANDESCENT_KINDLE_TICKS);
		BLADES.put(holder.getUUID(), b);
		tell(holder, "blade," + AuraConfig.LIGHT_INCANDESCENT_KINDLE_TICKS);
	}

	private static void douse(ServerPlayer p) {
		if (BLADES.remove(p.getUUID()) != null) tell(p, "blade,0");
	}

	static boolean kindle(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.KINDLE, Ability.KINDLE.cooldownTicks(), now)) return false;
		light(p, p.getUUID(), AuraConfig.LIGHT_INCANDESCENT_KINDLE_DAMAGE, AuraConfig.LIGHT_INCANDESCENT_KINDLE_HITS);
		ServerLevel level = p.serverLevel();
		Vec3 hand = Light.pointingHand(p);
		sparks(level, hand, 12, 0.15, 0.05);
		sound(level, hand, AuraSounds.FIRECHARGE_USE.value(), 0.9f, 1.4f);
		sound(level, hand, AuraSounds.AMETHYST_BLOCK_RESONATE.value(), 1.0f, 1.5f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_BLOOD, 2);
		Casts.used(p, Ability.KINDLE, now, CastMode.TAP);
		return true;
	}

	/** The chain Forged: the fire you caught goes into the blade you just lit. */
	static void forge(ServerPlayer p, double perFire) {
		Blade b = BLADES.get(p.getUUID());
		State s = state(p);
		if (b == null || s.fire <= 0) return;
		int fire = s.fire;
		b.damage += (float) (Math.max(0, perFire) * fire);
		b.hits += fire / 2;
		spend(p, s);
		sparks(p.serverLevel(), AuraFx.chest(p), 6 * fire, 0.4, 0.08);
		sound(p.serverLevel(), p.position(), AuraSounds.BLAZE_SHOOT.value(), 0.8f, 1.3f);
	}

	static boolean sear(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.KINDLE, Ability.KINDLE.cooldownTicks(), now)) return false;
		ServerLevel level = p.serverLevel();
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
		double range = Math.max(1, AuraConfig.LIGHT_INCANDESCENT_SEAR_RANGE);
		LivingEntity best = null;
		double near = Double.MAX_VALUE;
		for (LivingEntity e : Handhelds.enemies(p, level, eye, range + 1)) {
			Vec3 to = AuraFx.chest(e).subtract(eye);
			double d = to.length();
			if (d - e.getBbWidth() / 2 > range || d > 1.2 && to.normalize().dot(look) < 0.85 || d >= near || !sees(level, p, eye, AuraFx.chest(e))) continue;
			near = d;
			best = e;
		}
		Vec3 tip = best != null ? AuraFx.chest(best) : eye.add(look.scale(range));
		AuraFx.line(level, Light.pointingHand(p), tip, ParticleTypes.END_ROD, 10);
		if (best != null) {
			Handhelds.hurt(p, best, AuraConfig.LIGHT_INCANDESCENT_SEAR_DAMAGE);
			var armor = best.getAttribute(Attributes.ARMOR);
			if (armor != null) {
				// one modifier for everybody's Sear: a second one only makes it last
				armor.addOrUpdateTransientModifier(new AttributeModifier(SEAR, -Mth.clamp(AuraConfig.LIGHT_INCANDESCENT_SEAR_ARMOR, 0, 1), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
				SEARED.put(best, now + Math.max(1, AuraConfig.LIGHT_INCANDESCENT_SEAR_TICKS));
			}
			sparks(level, tip, 14, 0.2, 0.15);
			AuraFx.particles(level, ParticleTypes.LAVA, tip.x, tip.y, tip.z, 4, 0.1, 0.1, 0.1, 0);
			sound(level, tip, AuraSounds.FIRE_EXTINGUISH.value(), 0.7f, 1.7f);
		}
		sound(level, eye, AuraSounds.TRIDENT_THROW.value(), 0.9f, 1.5f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_CHIDORI, 0);
		Casts.used(p, Ability.KINDLE, now, CastMode.SNEAK);
		return true;
	}

	/** The sweep takes this many ticks (client/WhiteFire turns the blade the same way), and starts after WIND_UP. */
	public static final int WIND_UP = 3, SWEEP = 6;

	static boolean longBlade(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.KINDLE, Ability.KINDLE.cooldownTicks(), now)) return false;
		Sweep s = new Sweep();
		state(p).sweep = s;
		tell(p, String.format(Locale.ROOT, "sweep,%.2f,%.1f", AuraConfig.LIGHT_INCANDESCENT_BLADE_RANGE, AuraConfig.LIGHT_INCANDESCENT_BLADE_ANGLE));
		sound(p.serverLevel(), p.position(), AuraSounds.BEACON_ACTIVATE.value(), 0.9f, 1.9f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_BLOOD, 0);
		Casts.used(p, Ability.KINDLE, now, CastMode.CHARGED);
		return true;
	}

	/** From the right to the left; everyone it passes is hit once. False when it is through. */
	private static boolean tickSweep(ServerPlayer p, Sweep s) {
		int t = ++s.age - WIND_UP;
		if (t <= 0) return true;
		if (t > SWEEP) return false;
		ServerLevel level = p.serverLevel();
		if (t == 1) {
			sound(level, p.position(), AuraSounds.PLAYER_ATTACK_SWEEP.value(), 1.3f, 0.6f);
			sound(level, p.position(), AuraSounds.BLAZE_SHOOT.value(), 0.8f, 1.5f);
		}
		double wide = Mth.clamp(AuraConfig.LIGHT_INCANDESCENT_BLADE_ANGLE, 10, 360), range = Math.max(2, AuraConfig.LIGHT_INCANDESCENT_BLADE_RANGE);
		// how far round the blade is, in degrees right of the look: starts at +wide/2
		double tip = wide / 2 - wide * t / SWEEP, was = wide / 2 - wide * (t - 1) / SWEEP;
		Vec3 eye = p.getEyePosition(), chest = AuraFx.chest(p);
		for (LivingEntity e : Handhelds.enemies(p, level, chest, range + 1)) {
			if (s.hit.contains(e.getId())) continue;
			double dx = e.getX() - p.getX(), dz = e.getZ() - p.getZ(), d = Math.sqrt(dx * dx + dz * dz);
			if (d - e.getBbWidth() / 2 > range || e.getY() > p.getY() + 3 || e.getY() + e.getBbHeight() < p.getY() - 1.5) continue;
			double at = Mth.wrapDegrees(Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG - p.getYRot()), slack = Math.toDegrees(Math.atan2(e.getBbWidth() / 2 + 0.3, Math.max(0.5, d)));
			if (at > was + slack || at < tip - slack || !sees(level, p, eye, AuraFx.chest(e))) continue;
			s.hit.add(e.getId());
			if (Handhelds.hurt(p, e, AuraConfig.LIGHT_INCANDESCENT_BLADE_DAMAGE)) burn(p, e, AuraConfig.LIGHT_INCANDESCENT_KINDLE_BURN_TICKS);
			sparks(level, AuraFx.chest(e), 8, 0.25, 0.12);
		}
		double a = (p.getYRot() + tip) * Mth.DEG_TO_RAD;
		Vec3 end = chest.add(-Math.sin(a) * range, 0, Math.cos(a) * range);
		sparks(level, chest.lerp(end, 0.9), 3, 0.3, 0.02);
		return true;
	}

	private static boolean sees(ServerLevel level, ServerPlayer p, Vec3 from, Vec3 to) {
		return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS;
	}

	// ---------------------------------------------------------------
	// Key 2: Call Fire, Hand Over, Comet
	// ---------------------------------------------------------------

	private static boolean carries(ServerPlayer p, long now) {
		State s = STATES.get(p.getUUID());
		return s != null && s.fire > 0 && now < s.fireUntil;
	}

	/** The caught fire is used up (or went out): Call Fire's cooldown runs from here. */
	private static void spend(ServerPlayer p, State s) {
		if (s.fire <= 0) return;
		s.fire = 0;
		tell(p, "fire,0");
		Casts.used(p, Ability.CALL_FIRE, now(p), CastMode.TAP);
	}

	/** Pulls in the fire around: how much it caught. */
	private static int gather(ServerPlayer p) {
		ServerLevel level = p.serverLevel();
		Vec3 c = AuraFx.chest(p);
		double r = Math.max(1, AuraConfig.LIGHT_INCANDESCENT_CALL_RADIUS);
		int caught = 0;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r), e -> e.isAlive() && e.isOnFire() && AuraFx.chest(e).distanceToSqr(c) <= r * r)) {
			boolean enemy = Handhelds.enemy(p, e);
			if (!enemy && e != p && !(e instanceof ServerPlayer && Light.friend(p, e))) continue;
			e.clearFire();
			if (enemy) {
				Handhelds.hurt(p, e, AuraConfig.LIGHT_INCANDESCENT_CALL_DAMAGE);
				// the hit itself must not set it alight again
				e.clearFire();
			}
			stream(level, AuraFx.chest(e), c);
			caught++;
		}
		for (Projectile shot : level.getEntitiesOfClass(Projectile.class, new AABB(c, c).inflate(r), e -> e instanceof Fireball || e instanceof AbstractArrow && e.isOnFire())) {
			if (shot.getOwner() instanceof ServerPlayer o && o != p && !Handhelds.enemy(p, o)) continue;
			stream(level, shot.position(), c);
			if (shot instanceof Fireball) {
				shot.discard();
				caught += 2;
			} else {
				shot.clearFire();
				caught++;
			}
		}
		// fires and campfires lend theirs: they burn on
		int lent = 0, box = (int) Math.min(8, Math.ceil(r));
		for (BlockPos at : BlockPos.betweenClosed(p.blockPosition().offset(-box, -3, -box), p.blockPosition().offset(box, 3, box))) {
			BlockState b = level.getBlockState(at);
			if (!(b.getBlock() instanceof BaseFireBlock) && !(b.getBlock() instanceof CampfireBlock && b.getValue(CampfireBlock.LIT))) continue;
			stream(level, Vec3.atCenterOf(at), c);
			if (++lent >= 3) break;
		}
		return Math.min(Math.max(1, AuraConfig.LIGHT_INCANDESCENT_CALL_MAX), caught + lent);
	}

	private static void stream(ServerLevel level, Vec3 from, Vec3 to) {
		int n = (int) Math.ceil(from.distanceTo(to) * 1.4);
		for (int k = 0; k < 3; k++) {
			int part = k;
			AuraFx.later(level.getServer(), k * 2, () -> {
				for (int i = 0; i < n; i++) {
					double t = (i / (double) n + part) / 3;
					Vec3 at = from.lerp(to, t).add(0, Math.sin(t * Math.PI) * 0.8, 0);
					AuraFx.particles(level, i % 3 != 0 ? ParticleTypes.FLAME : ParticleTypes.END_ROD, at.x, at.y, at.z, 1, 0.04, 0.04, 0.04, 0.005);
				}
			});
		}
	}

	static boolean callFire(ServerPlayer p, long now) {
		if (carries(p, now)) {
			say(p, "You already hold fire: hold the key to throw it.", ChatFormatting.GRAY);
			return false;
		}
		if (!AuraAbilities.checkCooldown(p, Ability.CALL_FIRE, Ability.CALL_FIRE.cooldownTicks(), now)) return false;
		return take(p, now);
	}

	/** Catches fire, or lights your own for a bit of health; false if there is neither. */
	private static boolean take(ServerPlayer p, long now) {
		ServerLevel level = p.serverLevel();
		State s = state(p);
		int caught = gather(p);
		if (caught == 0) {
			float cost = AuraConfig.LIGHT_INCANDESCENT_CALL_OWN_COST;
			// the heat's price comes on top when the bar is full
			if (!canPay(p, cost + (s.heat >= 1 ? AuraConfig.LIGHT_INCANDESCENT_HEAT_COST : 0))) {
				say(p, "No fire near, and no health left to light your own.", ChatFormatting.RED);
				return false;
			}
			pay(p, cost);
			caught = 1;
		}
		s.fire = caught;
		s.fireUntil = now + Math.max(20, AuraConfig.LIGHT_INCANDESCENT_CALL_KEEP_TICKS);
		tell(p, "fire," + caught);
		Vec3 c = AuraFx.chest(p);
		sound(level, c, AuraSounds.FIRECHARGE_USE.value(), 1.0f, 0.8f);
		sound(level, c, AuraSounds.TRIDENT_RETURN.value(), 1.0f, 0.7f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_VOID, 0);
		return true;
	}

	static boolean handOver(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.CALL_FIRE, Ability.CALL_FIRE.cooldownTicks(), now)) return false;
		double range = Math.max(2, AuraConfig.LIGHT_INCANDESCENT_HAND_RANGE);
		Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(range));
		var hit = ProjectileUtil.getEntityHitResult(p.level(), p, eye, end, new AABB(eye, end).inflate(1.5),
				e -> e instanceof ServerPlayer o && o != p && o.isAlive() && !o.isSpectator() && Light.friend(p, o), 0.6f);
		LivingEntity friendly = hit != null ? (LivingEntity) hit.getEntity() : Casts.trialStandIn(p, range);
		if (friendly == null || !sees(p.serverLevel(), p, eye, AuraFx.chest(friendly))) {
			say(p, "Look at a friend to hand the fire over.", ChatFormatting.GRAY);
			return false;
		}
		ServerLevel level = p.serverLevel();
		Vec3 to = AuraFx.chest(friendly);
		AuraFx.line(level, Light.pointingHand(p), to, ParticleTypes.END_ROD, 16);
		sparks(level, to, 14, 0.3, 0.05);
		if (friendly instanceof ServerPlayer friend) {
			light(friend, p.getUUID(), AuraConfig.LIGHT_INCANDESCENT_KINDLE_DAMAGE, AuraConfig.LIGHT_INCANDESCENT_KINDLE_HITS);
			say(friend, p.getGameProfile().getName() + " set your weapon alight.", ChatFormatting.GOLD);
		}
		sound(level, to, AuraSounds.FIRECHARGE_USE.value(), 0.9f, 1.4f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_LIGHT, 1);
		State s = state(p);
		// fire you were carrying goes with it
		if (s.fire > 0) tell(p, "fire,0");
		s.fire = 0;
		Casts.used(p, Ability.CALL_FIRE, now, CastMode.SNEAK);
		return true;
	}

	static boolean comet(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.CALL_FIRE, Ability.CALL_FIRE.cooldownTicks(), now)) return false;
		if (!carries(p, now) && !take(p, now)) return false;
		State s = state(p);
		Comet c = new Comet();
		c.owner = p;
		c.level = p.serverLevel();
		c.dir = p.getLookAngle();
		c.at = p.getEyePosition().add(c.dir.scale(0.6)).add(0, -0.25, 0);
		c.fire = s.fire;
		c.id = ++cometId;
		COMETS.add(c);
		s.fire = 0;
		tell(p, "fire,0");
		tell(p, String.format(Locale.ROOT, "comet,%d,%.3f,%.3f,%.3f,%.4f,%.4f,%.4f,%.3f,%.2f", c.id, c.at.x, c.at.y, c.at.z, c.dir.x, c.dir.y, c.dir.z,
				AuraConfig.LIGHT_INCANDESCENT_COMET_SPEED, 0.6 + 0.14 * c.fire));
		sound(c.level, c.at, AuraSounds.BLAZE_SHOOT.value(), 1.1f, 0.7f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_FIREBALL, 0);
		Casts.used(p, Ability.CALL_FIRE, now, CastMode.CHARGED);
		return true;
	}

	/** False when it hit something or flew far enough. */
	private static boolean tickComet(Comet c) {
		ServerPlayer p = c.owner;
		if (p.isRemoved() || p.serverLevel() != c.level) {
			tell(p, "boom," + c.id + ",0,0,0,0");
			return false;
		}
		double step = Math.max(0.1, AuraConfig.LIGHT_INCANDESCENT_COMET_SPEED);
		Vec3 to = c.at.add(c.dir.scale(step));
		HitResult wall = c.level.clip(new ClipContext(c.at, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		boolean stop = wall.getType() != HitResult.Type.MISS;
		if (stop) to = wall.getLocation();
		var hit = ProjectileUtil.getEntityHitResult(c.level, p, c.at, to, new AABB(c.at, to).inflate(1.2), e -> Handhelds.enemy(p, e), 0.35f);
		if (hit != null) {
			// where it met them, not their feet
			double d = Math.min(c.at.distanceTo(to), AuraFx.chest(hit.getEntity()).distanceTo(c.at));
			to = c.at.add(c.dir.scale(d));
			stop = true;
		}
		c.flown += step;
		c.at = to;
		if (!stop && c.flown < AuraConfig.LIGHT_INCANDESCENT_COMET_RANGE) return true;
		double r = AuraConfig.LIGHT_INCANDESCENT_COMET_RADIUS + AuraConfig.LIGHT_INCANDESCENT_COMET_RADIUS_PER_FIRE * c.fire;
		float damage = AuraConfig.LIGHT_INCANDESCENT_COMET_DAMAGE + AuraConfig.LIGHT_INCANDESCENT_COMET_DAMAGE_PER_FIRE * c.fire;
		Vec3 from = c.at.subtract(c.dir.scale(0.3));
		for (LivingEntity e : Handhelds.enemies(p, c.level, c.at, r + 0.5)) {
			if (!sees(c.level, p, from, AuraFx.chest(e))) continue;
			if (Handhelds.hurt(p, e, damage)) burn(p, e, AuraConfig.LIGHT_INCANDESCENT_KINDLE_BURN_TICKS);
		}
		tell(p, String.format(Locale.ROOT, "boom,%d,%.3f,%.3f,%.3f,%.2f", c.id, c.at.x, c.at.y, c.at.z, r));
		sparks(c.level, from, 12 + 5 * c.fire, r * 0.3, 0.16);
		AuraFx.particles(c.level, ParticleTypes.FLASH, from.x, from.y, from.z, 1, 0, 0, 0, 0);
		sound(c.level, c.at, AuraSounds.GENERIC_EXPLODE.value(), 0.7f + 0.08f * c.fire, 1.5f);
		return false;
	}

	// ---------------------------------------------------------------
	// Key 3: Streak, Glare, Lodestar
	// ---------------------------------------------------------------

	static boolean streak(ServerPlayer p, long now) {
		State s = state(p);
		if (s.star == null && !AuraAbilities.checkCooldown(p, Ability.STREAK, Ability.STREAK.cooldownTicks(), now)) return false;
		if (p.isPassenger()) return false;
		Dash d = new Dash();
		d.last = p.position();
		if (s.star != null) {
			d.to = s.star.at.add(0, -0.9, 0);
			Vec3 way = d.to.subtract(p.position());
			d.speed = 1.6;
			d.left = Mth.clamp((int) Math.ceil(way.length() / d.speed) + 3, 3, 30);
			d.dir = way.lengthSqr() < 0.01 ? p.getLookAngle() : way.normalize();
			dropStar(p, s, false);
		} else {
			d.dir = p.getLookAngle();
			// along the ground you don't dive into it
			if (p.onGround() && d.dir.y < 0) d.dir = new Vec3(d.dir.x, 0, d.dir.z);
			d.dir = d.dir.lengthSqr() < 1.0e-4 ? Vec3.directionFromRotation(0, p.getYRot()) : d.dir.normalize();
			d.left = 4;
			d.speed = Math.max(0.5, AuraConfig.LIGHT_INCANDESCENT_STREAK_DISTANCE) / d.left;
		}
		s.dash = d;
		Ultimates.move(p, d.dir.scale(d.speed));
		tell(p, "streak," + d.left);
		sound(p.serverLevel(), p.position(), AuraSounds.TRIDENT_RIPTIDE_3.value(), 0.7f, 1.8f);
		sound(p.serverLevel(), p.position(), AuraSounds.AMETHYST_BLOCK_CHIME.value(), 1.2f, 1.4f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_DASH, p.onGround() ? 0 : 1);
		Casts.used(p, Ability.STREAK, now, CastMode.TAP);
		return true;
	}

	private static boolean tickDash(ServerPlayer p, Dash d) {
		ServerLevel level = p.serverLevel();
		Vec3 at = p.position(), from = d.last.add(0, 1, 0), mid = at.add(0, 1, 0);
		d.last = at;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, mid).inflate(1.2), e -> Handhelds.enemy(p, e) && !d.hit.contains(e.getId()))) {
			if (e.getBoundingBox().inflate(0.8).clip(from, mid).isEmpty() && !e.getBoundingBox().inflate(0.8).contains(mid)) continue;
			d.hit.add(e.getId());
			HitOrigin.mark(e, from);
			if (Handhelds.hurt(p, e, AuraConfig.LIGHT_INCANDESCENT_STREAK_DAMAGE)) burn(p, e, AuraConfig.LIGHT_INCANDESCENT_STREAK_BURN_TICKS);
			sparks(level, AuraFx.chest(e), 6, 0.25, 0.1);
		}
		AuraFx.line(level, from, mid, ParticleTypes.END_ROD, 6);
		p.fallDistance = 0;
		if (d.to != null) {
			Vec3 way = d.to.subtract(at);
			if (way.length() < 1.2) d.left = 1;
			else d.dir = way.normalize();
		}
		if (--d.left <= 0) {
			Ultimates.move(p, d.dir.scale(0.25));
			return false;
		}
		Ultimates.move(p, d.dir.scale(d.speed));
		return true;
	}

	static boolean glare(ServerPlayer p, long now) {
		if (state(p).star != null) return streak(p, now);
		if (!AuraAbilities.checkCooldown(p, Ability.STREAK, Ability.STREAK.cooldownTicks(), now)) return false;
		ServerLevel level = p.serverLevel();
		Vec3 eye = p.getEyePosition();
		double cos = Math.cos(Math.toRadians(Mth.clamp(AuraConfig.LIGHT_INCANDESCENT_GLARE_ANGLE, 5, 180)));
		int ticks = Math.max(10, AuraConfig.LIGHT_INCANDESCENT_GLARE_TICKS);
		for (LivingEntity e : Handhelds.enemies(p, level, eye, Math.max(2, AuraConfig.LIGHT_INCANDESCENT_GLARE_RANGE))) {
			Vec3 to = eye.subtract(e.getEyePosition());
			if (to.lengthSqr() > 0.01 && to.normalize().dot(e.getViewVector(1)) < cos || !sees(level, p, eye, e.getEyePosition())) continue;
			e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, ticks, 0), p);
			if (e instanceof Mob mob && mob.getTarget() == p) {
				mob.setTarget(null);
				mob.setLastHurtByMob(null);
			}
			sparks(level, e.getEyePosition(), 6, 0.2, 0.04);
		}
		AuraFx.particles(level, ParticleTypes.FLASH, eye.x, eye.y, eye.z, 1, 0, 0, 0, 0);
		sparks(level, eye, 24, 0.3, 0.2);
		sound(level, eye, AuraSounds.FIREWORK_ROCKET_BLAST.value(), 1.0f, 1.7f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_LIGHT, 0);
		Casts.used(p, Ability.STREAK, now, CastMode.SNEAK);
		return true;
	}

	static boolean lodestar(ServerPlayer p, long now) {
		State s = state(p);
		// it hangs already: any press shoots you to it
		if (s.star != null) return streak(p, now);
		if (!AuraAbilities.checkCooldown(p, Ability.STREAK, Ability.STREAK.cooldownTicks(), now)) return false;
		ServerLevel level = p.serverLevel();
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle(), end = eye.add(look.scale(Math.max(3, AuraConfig.LIGHT_INCANDESCENT_STAR_RANGE)));
		HitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		// off the wall and off the floor, so that there is room for you
		Vec3 at = wall.getType() == HitResult.Type.MISS ? end : wall.getLocation().subtract(look.scale(0.8));
		HitResult floor = level.clip(new ClipContext(at, at.add(0, -1.4, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		if (floor.getType() != HitResult.Type.MISS) at = new Vec3(at.x, floor.getLocation().y + 1.4, at.z);
		int ticks = Math.max(20, AuraConfig.LIGHT_INCANDESCENT_STAR_TICKS);
		s.star = new Star(level, at, now + ticks);
		tell(p, String.format(Locale.ROOT, "star,%.3f,%.3f,%.3f,%d", at.x, at.y, at.z, ticks));
		AuraFx.line(level, Light.pointingHand(p), at, ParticleTypes.END_ROD, 14);
		sound(level, at, AuraSounds.BEACON_POWER_SELECT.value(), 1.0f, 1.8f);
		sound(level, at, AuraSounds.AMETHYST_BLOCK_RESONATE.value(), 1.5f, 1.2f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_LIGHT, 1);
		return true;
	}

	private static void dropStar(ServerPlayer p, State s, boolean cooldown) {
		if (s.star == null) return;
		s.star = null;
		tell(p, "star,0,0,0,0");
		if (cooldown) Casts.used(p, Ability.STREAK, now(p), CastMode.CHARGED);
	}

	/** Mobs that hunt you go for the star instead. */
	private static void lure(ServerPlayer p, Star star) {
		double r = Math.max(1, AuraConfig.LIGHT_INCANDESCENT_STAR_RADIUS);
		for (Mob mob : star.level.getEntitiesOfClass(Mob.class, new AABB(star.at, star.at).inflate(r))) {
			if (TimeScale.isBoss(mob) || !(mob instanceof Enemy) && mob.getTarget() != p) continue;
			if (mob.getTarget() != null && mob.getTarget() != p) continue;
			mob.setTarget(null);
			mob.setLastHurtByMob(null);
			mob.getLookControl().setLookAt(star.at.x, star.at.y, star.at.z);
			mob.getNavigation().moveTo(star.at.x, star.at.y - 1, star.at.z, 1.1);
		}
	}

	// ---------------------------------------------------------------
	// The Ultimate: Nothing But Light
	// ---------------------------------------------------------------

	public static boolean isLight(ServerPlayer p) {
		return FORMS.containsKey(p.getUUID());
	}

	static boolean nothingButLight(ServerPlayer p, long now) {
		State s = state(p);
		// a second cast in the light would remember the flight as their own and leave it to them (ticket 36)
		if (now < s.burntUntil || p.isPassenger() || isLight(p)) return false;
		Form f = new Form();
		f.level = p.serverLevel();
		var ab = p.getAbilities();
		f.mayfly = ab.mayfly;
		f.flying = ab.flying;
		f.speed = ab.getFlyingSpeed();
		if (!p.isCreative()) {
			ab.mayfly = true;
			ab.flying = true;
			ab.setFlyingSpeed(Mth.clamp(AuraConfig.LIGHT_INCANDESCENT_ULT_FLY_SPEED, 0.005f, 0.2f));
			p.onUpdateAbilities();
		}
		FORMS.put(p.getUUID(), f);
		s.dash = null;
		s.sweep = null;
		douse(p);
		Ultimates.move(p, new Vec3(p.getDeltaMovement().x, 0.35, p.getDeltaMovement().z));
		tell(p, "light," + AuraConfig.LIGHT_INCANDESCENT_ULT_TICKS);
		AuraFx.telegraph(p, GOLD, 3.5);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ULTIMATE, Ultimates.variant(Ability.NOTHING_BUT_LIGHT));
		NetworkHandler.sendTitle(p, Component.empty(), Component.literal("✦ " + Ability.NOTHING_BUT_LIGHT.displayName + " ✦").withStyle(t -> t.withColor(GOLD).withBold(true)), 3, 26, 8);
		Vec3 c = AuraFx.chest(p);
		AuraFx.particles(f.level, ParticleTypes.FLASH, c.x, c.y, c.z, 1, 0, 0, 0, 0);
		sparks(f.level, c, 50, 0.4, 0.25);
		sound(f.level, c, AuraSounds.BEACON_POWER_SELECT.value(), 1.4f, 1.2f);
		sound(f.level, c, AuraSounds.FIREWORK_ROCKET_BLAST.value(), 1.2f, 0.7f);
		ImpactFeel.frame(p, c, 6, GOLD, 60);
		AuraAbilities.markUsed(p, Ability.NOTHING_BUT_LIGHT, now);
		return true;
	}

	/** False when it is over. Sneak ends it early (not in the first half second: you may still hold the key from before). */
	private static boolean tickForm(ServerPlayer p, Form f) {
		if (++f.age > AuraConfig.LIGHT_INCANDESCENT_ULT_TICKS || p.serverLevel() != f.level || !p.isAlive() || p.isSpectator() || f.age > 10 && p.isShiftKeyDown()) return false;
		if (!p.isCreative() && !p.getAbilities().flying) {
			p.getAbilities().flying = true;
			p.onUpdateAbilities();
		}
		p.fallDistance = 0;
		if (f.age % 10 == 0 && !p.getAbilities().invulnerable) {
			float floor = Math.max(1, AuraConfig.LIGHT_INCANDESCENT_ULT_FLOOR), h = p.getHealth();
			if (h > floor) p.setHealth(Math.max(floor, h - AuraConfig.LIGHT_INCANDESCENT_ULT_DRAIN / 2));
		}
		double r = Math.max(0, AuraConfig.LIGHT_INCANDESCENT_ULT_SHOT_RADIUS);
		Vec3 c = AuraFx.chest(p);
		for (Projectile shot : f.level.getEntitiesOfClass(Projectile.class, new AABB(c, c).inflate(r + 3), e -> !e.isRemoved())) {
			if (shot.getOwner() == p || shot.getOwner() instanceof ServerPlayer o && !Handhelds.enemy(p, o)) continue;
			// where it will be a tick from now: an arrow flies three blocks a tick
			Vec3 at = shot.position(), next = at.add(shot.getDeltaMovement());
			AABB near = new AABB(c, c).inflate(r);
			if (!near.contains(at) && near.clip(at, next).isEmpty() || shot instanceof AbstractArrow && shot.getDeltaMovement().lengthSqr() < 0.01) continue;
			AuraFx.particles(f.level, ParticleTypes.WHITE_ASH, at.x, at.y, at.z, 10, 0.1, 0.1, 0.1, 0);
			AuraFx.particles(f.level, ParticleTypes.SMALL_FLAME, at.x, at.y, at.z, 4, 0.05, 0.05, 0.05, 0.02);
			if (AuraFx.ready(p, "white_ash", 3)) sound(f.level, at, AuraSounds.FIRE_EXTINGUISH.value(), 0.5f, 1.8f);
			// a trident is somebody's weapon: it only falls down
			if (shot instanceof ThrownTrident) shot.setDeltaMovement(0, -0.2, 0);
			else shot.discard();
		}
		if (f.age % 3 == 0) AuraFx.particles(f.level, ParticleTypes.END_ROD, c.x, c.y - 0.3, c.z, 2, 0.25, 0.5, 0.25, 0.01);
		if (f.age % 40 == 1) sound(f.level, c, AuraSounds.BEACON_AMBIENT.value(), 1.2f, 1.6f);
		return true;
	}

	private static void endForm(ServerPlayer p, boolean burnt) {
		Form f = FORMS.remove(p.getUUID());
		if (f == null) return;
		if (!p.isCreative() && !p.isSpectator()) {
			var ab = p.getAbilities();
			ab.mayfly = f.mayfly;
			ab.flying = f.flying && f.mayfly;
			ab.setFlyingSpeed(f.speed);
			p.onUpdateAbilities();
			// down softly, however high they are
			Ultimates.release(p);
		}
		tell(p, "light,0");
		if (!burnt) return;
		State s = state(p);
		s.burntUntil = now(p) + Math.max(0, AuraConfig.LIGHT_INCANDESCENT_ULT_BURNT_TICKS);
		s.heat = 0;
		sendHeat(p, s);
		NetworkHandler.sendFx(p, FxPacket.WHITE, p.getId(), "burnt," + AuraConfig.LIGHT_INCANDESCENT_ULT_BURNT_TICKS);
		Vec3 c = AuraFx.chest(p);
		AuraFx.particles(p.serverLevel(), ParticleTypes.LARGE_SMOKE, c.x, c.y, c.z, 16, 0.3, 0.6, 0.3, 0.02);
		AuraFx.particles(p.serverLevel(), ParticleTypes.WHITE_ASH, c.x, c.y, c.z, 30, 0.4, 0.7, 0.4, 0);
		sound(p.serverLevel(), c, AuraSounds.BEACON_DEACTIVATE.value(), 1.2f, 1.2f);
		sound(p.serverLevel(), c, AuraSounds.FIRE_EXTINGUISH.value(), 0.8f, 0.8f);
		say(p, "Burnt out.", ChatFormatting.GRAY);
	}

	/** A shot that got through the heat anyway does nothing (AuraPoints.onIncomingDamage). */
	public static boolean burnsShot(LivingEntity victim, DamageSource source) {
		return victim instanceof ServerPlayer p && FORMS.containsKey(p.getUUID()) && source.is(DamageTypeTags.IS_PROJECTILE);
	}

	// ---------------------------------------------------------------
	// Unbowed
	// ---------------------------------------------------------------

	/** Something from outside that lasts: shorter for the Unbowed (a Black Mage's hex). */
	static int unbowed(LivingEntity e, int ticks) {
		if (!(e instanceof ServerPlayer p) || p.getServer() == null || !AuraAbilities.hasAbility(AuraState.get(p.getServer()).getOrCreate(p.getUUID()), Ability.UNBOWED)) return ticks;
		return Math.max(1, (int) Math.round(ticks * Mth.clamp(AuraConfig.LIGHT_INCANDESCENT_UNBOWED_FACTOR, 0, 1)));
	}

	/** An effect with more left than a tick ago is a new one: it is cut once. */
	private static void shorten(ServerPlayer p, State s) {
		for (Holder<MobEffect> effect : SHORTENED) {
			MobEffectInstance e = p.getEffect(effect);
			if (e == null || e.isInfiniteDuration()) {
				s.seen.remove(effect);
				continue;
			}
			int left = e.getDuration();
			if (left > s.seen.getOrDefault(effect, 0) + 1) {
				left = unbowed(p, left);
				p.removeEffect(effect);
				p.addEffect(new MobEffectInstance(effect, left, e.getAmplifier(), e.isAmbient(), e.isVisible(), e.showIcon()));
			}
			s.seen.put(effect, left);
		}
	}

	// ---------------------------------------------------------------
	// Lifecycle
	// ---------------------------------------------------------------

	/** Every server tick for every player. */
	public static void tickPassives(ServerPlayer p, AuraPlayerData data, long now) {
		Blade b = BLADES.get(p.getUUID());
		if (b != null && (now >= b.until || !p.isAlive())) douse(p);
		else if (b != null && now % 20 == 0) tell(p, "blade," + (b.until - now));
		boolean mine = Branch.current(data) == Branch.INCANDESCENT;
		State s = STATES.get(p.getUUID());
		if (!mine) {
			if (s == null) return;
			// a Black Mage's stolen cast runs to its end here; whoever left the branch keeps nothing
			if (s.dash == null && s.sweep == null && s.star == null) {
				drop(p);
				return;
			}
			s.heat = 0;
			endForm(p, false);
		}
		if (s == null) s = state(p);
		if (AuraAbilities.hasAbility(data, Ability.UNBOWED)) shorten(p, s);
		if (!p.isAlive()) {
			s.heat = 0;
			dropStar(p, s, false);
			if (s.fire > 0) spend(p, s);
			s.dash = null;
			s.sweep = null;
			endForm(p, false);
			return;
		}
		Form f = FORMS.get(p.getUUID());
		if (f != null) {
			if (!tickForm(p, f)) endForm(p, true);
			else if (now % 20 == 0) tell(p, "light," + (AuraConfig.LIGHT_INCANDESCENT_ULT_TICKS - f.age));
		} else if (s.heat > 0 && now - s.lastCast > AuraConfig.LIGHT_INCANDESCENT_HEAT_HOLD_TICKS) {
			s.heat = Math.max(0, s.heat - 1.0 / Math.max(1, AuraConfig.LIGHT_INCANDESCENT_HEAT_COOL_TICKS));
		}
		if (now % 4 == 0) sendHeat(p, s);
		if (s.fire > 0) {
			if (now >= s.fireUntil) {
				say(p, "The fire goes out.", ChatFormatting.GRAY);
				spend(p, s);
			} else if (now % 20 == 0) tell(p, "fire," + s.fire);
		}
		if (s.star != null) {
			if (now >= s.star.until || p.serverLevel() != s.star.level) dropStar(p, s, true);
			else {
				if (now % 5 == 0) lure(p, s.star);
				if (now % 20 == 0) tell(p, String.format(Locale.ROOT, "star,%.3f,%.3f,%.3f,%d", s.star.at.x, s.star.at.y, s.star.at.z, s.star.until - now));
			}
		}
		if (s.dash != null && !tickDash(p, s.dash)) s.dash = null;
		if (s.sweep != null && !tickSweep(p, s.sweep)) s.sweep = null;
	}

	/** Comets and Sears. */
	public static void tickAll(MinecraftServer server) {
		if (!COMETS.isEmpty()) {
			for (Comet c : new ArrayList<>(COMETS)) {
				boolean on;
				try {
					on = tickComet(c);
				} catch (Exception ex) {
					AuraPoints.LOGGER.error("Comet failed", ex);
					on = false;
				}
				if (!on) COMETS.remove(c);
			}
		}
		if (!SEARED.isEmpty()) {
			long now = server.getTickCount();
			for (Iterator<Map.Entry<LivingEntity, Long>> it = SEARED.entrySet().iterator(); it.hasNext(); ) {
				var e = it.next();
				if (e.getKey().isAlive() && now < e.getValue()) continue;
				cool(e.getKey());
				it.remove();
			}
		}
	}

	private static void cool(LivingEntity e) {
		var armor = e.getAttribute(Attributes.ARMOR);
		if (armor != null) armor.removeModifier(SEAR);
	}

	/** Another branch or aura now: everything of this one goes. */
	private static void drop(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s != null) {
			dropStar(p, s, false);
			if (s.fire > 0) tell(p, "fire,0");
			s.heat = 0;
			sendHeat(p, s);
		}
		endForm(p, false);
		douse(p);
		if (s != null && s.burntUntil <= now(p)) STATES.remove(p.getUUID());
	}

	/** Stunned or frozen: the dash and the sweep stop, the light goes out. */
	static void breakHolds(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s != null) {
			s.dash = null;
			s.sweep = null;
		}
		if (FORMS.containsKey(p.getUUID())) endForm(p, true);
	}

	public static void forget(ServerPlayer p) {
		endForm(p, false);
		STATES.remove(p.getUUID());
		BLADES.remove(p.getUUID());
		COMETS.removeIf(c -> c.owner == p);
		if (SEARED.remove(p) != null) cool(p);
	}

	public static void clearAll() {
		STATES.clear();
		BLADES.clear();
		FORMS.clear();
		COMETS.clear();
		SEARED.clear();
		MARKS.clear();
	}

	/** For the dev test: "heat .., fire .., blade HITSxDAMAGE, star, light, comets". */
	public static String devState(ServerPlayer p) {
		State s = state(p);
		Blade b = BLADES.get(p.getUUID());
		return String.format(Locale.ROOT, "heat %.2f, fire %d, blade %s, star %s, light %s, comets %d", s.heat, s.fire,
				b == null ? "none" : b.hits + "x" + b.damage, s.star != null, isLight(p), COMETS.size());
	}

	/** Dev test only. */
	public static void devHeat(ServerPlayer p, double heat) {
		State s = state(p);
		s.heat = heat;
		s.lastCast = now(p);
	}
}
