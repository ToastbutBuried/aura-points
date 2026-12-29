package com.toast.aurapoints.ability;

import com.mojang.math.Transformation;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.mixin.DisplayAccessor;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Mage's Healer branch (5.72.0): a green-gold support kit, every spell paid in mana like the rest of the Mage
 * ({@link Mage} holds the pool, the staff and the shared bolt/orb machinery; this class holds what is the Healer's own).
 * <ul>
 * <li>Mending Bolt (staff right-click, Mage's Bolt hold): heals a friend or stings an enemy; charged = one big heal that splashes.</li>
 * <li>Purify (key 1): a pulse that cleanses friends; held = wider + Resistance. Lockdowns are freed with a short penalty,
 * roots only get help ({@link Entanglement#purify}).</li>
 * <li>Spirit Tether (key 2): links friends; damage shared, heals mirrored, mana from their hits, a rescue pull (one link only).</li>
 * <li>Bloom Orb (key 3, Mage's Orb growth/flight): a heal burst, seeds of life when fully grown.</li>
 * <li>Sanctum (Ultimate): a dome that heals, shields, stops projectiles from outside and burns undead.</li>
 * <li>Overflow (passive): healing past full health becomes absorption that fades.</li>
 * </ul>
 * Rules for the whole kit: heals on yourself count MAGE_HEALER_SELF_HEAL_FACTOR, undead take MAGE_HEALER_UNDEAD_FACTOR, friends
 * follow {@link Allies#friendly} (arena PvP ignores parties, Wave Survival is all friends), looking at your feet self-casts.
 */
public final class Healer {

	private Healer() {
	}

	public static final int GREEN = 0x58C850, GOLD = 0xF0C846, LEAF = 0x2E8B3A, WARM = 0xFFF6D8;

	/** Dev test: fake players aren't in the player list or the level, so lookups check here first (HealerDevTest). */
	public static final Map<UUID, ServerPlayer> TEST_PLAYERS = new HashMap<>();

	private static ServerPlayer online(MinecraftServer server, UUID id) {
		ServerPlayer t = TEST_PLAYERS.isEmpty() ? null : TEST_PLAYERS.get(id);
		return t != null ? t : server.getPlayerList().getPlayer(id);
	}

	private static Entity find(ServerLevel level, UUID id) {
		ServerPlayer t = TEST_PLAYERS.isEmpty() ? null : TEST_PLAYERS.get(id);
		return t != null ? t : level.getEntity(id);
	}

	// ---------------------------------------------------------------
	// Shared rules: who is a friend, heals, hurts
	// ---------------------------------------------------------------

	static boolean lookingDown(ServerPlayer p) {
		return p.getXRot() >= AuraConfig.MAGE_HEALER_SELF_PITCH;
	}

	/** Someone else the Healer may heal or link. */
	static boolean friend(ServerPlayer p, Entity e) {
		return e != p && e instanceof LivingEntity l && l.isAlive() && !e.isSpectator() && Allies.friendly(p, l);
	}

	/** Players in a fight with another player lately (any hit either way): Healer heals on them count MAGE_HEALER_PVP_HEAL_FACTOR. */
	private static final Map<UUID, Long> PVP = new HashMap<>();

	/** From CombatTag.onHit: a player hit a player. */
	static void onPlayerHit(ServerPlayer victim, ServerPlayer attacker) {
		if (victim.getServer() == null) return;
		long now = victim.getServer().getTickCount();
		PVP.put(victim.getUUID(), now);
		PVP.put(attacker.getUUID(), now);
	}

	private static boolean inPvp(LivingEntity e) {
		Long last = e instanceof ServerPlayer p ? PVP.get(p.getUUID()) : null;
		return last != null && e.getServer() != null && e.getServer().getTickCount() - last < 200;
	}

	/** True while Healer heals are running (mirror heals don't mirror again, Overflow sees only ours). */
	private static boolean healing;

	/**
	 * A Healer heal: half on yourself, the PvP factor in a player fight, the rest past full health becomes Overflow
	 * absorption (if the caster has the passive), mana XP for healing others. Returns the health put back.
	 */
	public static float heal(ServerPlayer caster, LivingEntity target, float amount) {
		if (amount <= 0 || !target.isAlive()) return 0;
		if (target == caster) amount *= (float) AuraConfig.MAGE_HEALER_SELF_HEAL_FACTOR;
		if (inPvp(target)) amount *= (float) Math.max(0, AuraConfig.MAGE_HEALER_PVP_HEAL_FACTOR);
		float missing = Math.max(0, target.getMaxHealth() - target.getHealth());
		float healed = Math.min(amount, missing);
		boolean was = healing;
		healing = true;
		try {
			if (healed > 0) target.heal(healed);
		} finally {
			healing = was;
		}
		float over = amount - healed;
		if (over > 0.01f && AuraAbilities.hasAbility(Mage.data(caster), Ability.OVERFLOW)) overflow(target, over);
		if (target != caster && healed > 0) Mage.addXp(caster, Mage.data(caster), healed * AuraConfig.MAGE_HEALER_XP_PER_HEAL);
		if (healed > 0 || over > 0) {
			// low round the feet: at the chest they fill the healed player's own first-person view (playtest 5.72.0)
			AuraFx.particles((ServerLevel) target.level(), ParticleTypes.HEART, target.getX(), target.getY() + 0.3, target.getZ(), Math.max(1, Math.min(4, Math.round(amount / 3))), 0.45, 0.1, 0.45, 0);
		}
		return healed;
	}

	/** Spell damage from a Healer: undead take MAGE_HEALER_UNDEAD_FACTOR. */
	static void hurt(ServerPlayer p, LivingEntity e, float damage) {
		if (Light.undead(e)) damage *= (float) AuraConfig.MAGE_HEALER_UNDEAD_FACTOR;
		Mage.hit(p, e, damage);
	}

	/** What a Mending Bolt locks onto: friend or enemy under the crosshair, else the one nearest it within MAGE_BOLT_LOCK_DEGREES, in sight. */
	private static LivingEntity lockAny(ServerPlayer p, double range) {
		ServerLevel level = p.serverLevel();
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
		HitResult wall = level.clip(new ClipContext(eye, eye.add(look.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		var direct = ProjectileUtil.getEntityHitResult(level, p, eye, wall.getLocation(), new AABB(eye, wall.getLocation()).inflate(1.0),
				e -> Handhelds.enemy(p, e) || friend(p, e), 0.3f);
		if (direct != null && direct.getEntity() instanceof LivingEntity l) return l;
		double bestDot = Math.cos(Math.toRadians(Math.max(0.5, AuraConfig.MAGE_BOLT_LOCK_DEGREES)));
		LivingEntity best = null;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, eye).inflate(range),
				e -> Handhelds.enemy(p, e) || friend(p, e))) {
			Vec3 to = AuraFx.chest(e).subtract(eye);
			double len = to.length();
			if (len < 1.0e-3 || len > range) continue;
			double dot = to.scale(1 / len).dot(look);
			if (dot <= bestDot) continue;
			if (level.clip(new ClipContext(eye, AuraFx.chest(e), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) continue;
			best = e;
			bestDot = dot;
		}
		return best;
	}

	/** The friend the Healer looks at (Spirit Tether): like lockAny, friends only. */
	private static LivingEntity lockFriend(ServerPlayer p, double range, Set<UUID> skip) {
		ServerLevel level = p.serverLevel();
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
		double bestDot = Math.cos(Math.toRadians(Math.max(0.5, AuraConfig.MAGE_BOLT_LOCK_DEGREES + 4)));
		LivingEntity best = null;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, eye).inflate(range),
				e -> friend(p, e) && !skip.contains(e.getUUID()))) {
			Vec3 to = AuraFx.chest(e).subtract(eye);
			double len = to.length();
			if (len < 1.0e-3 || len > range) continue;
			double dot = to.scale(1 / len).dot(look);
			if (dot <= bestDot) continue;
			if (level.clip(new ClipContext(eye, AuraFx.chest(e), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) continue;
			best = e;
			bestDot = dot;
		}
		return best;
	}

	private static void sound(ServerLevel level, Vec3 at, Holder<net.minecraft.sounds.SoundEvent> sound, float volume, float pitch) {
		Mage.sound(level, at, sound.value(), volume, pitch);
	}

	// ---------------------------------------------------------------
	// Mending Bolt (fired from Mage.fireBolt for a Healer's bolt)
	// ---------------------------------------------------------------

	/** The charging staff: leaves of light gathering and a slow green-gold swirl. */
	static void chargeFx(ServerLevel level, Vec3 tip, int t) {
		double a = t * 0.5;
		AuraFx.particles(level, AuraFx.dust(t % 2 == 0 ? GREEN : GOLD, 0.6f), tip.x + Math.cos(a) * 0.25, tip.y + 0.05 * Math.sin(a * 2), tip.z + Math.sin(a) * 0.25, 1, 0, 0, 0, 0);
		if (t % 3 == 0) AuraFx.particles(level, ParticleTypes.HAPPY_VILLAGER, tip.x, tip.y, tip.z, 1, 0.12, 0.12, 0.12, 0);
		if (t % 10 == 0) sound(level, tip, AuraSounds.AMETHYST_BLOCK_CHIME, 0.6f, 1.4f + t * 0.01f);
	}

	/** A green-gold wisp from the staff to {@code to}: dust swirling along a gentle arc, leaves trailing. */
	private static void wisp(ServerLevel level, Vec3 from, Vec3 to, float size) {
		Vec3 d = to.subtract(from);
		double len = d.length();
		if (len < 1.0e-3) return;
		int n = Math.max(4, (int) (len * 2.5));
		Vec3 side = d.cross(new Vec3(0, 1, 0));
		side = side.lengthSqr() < 1.0e-6 ? new Vec3(1, 0, 0) : side.normalize();
		for (int i = 0; i <= n; i++) {
			double t = i / (double) n;
			Vec3 at = from.add(d.scale(t)).add(side.scale(Math.sin(t * Math.PI) * 0.35 * Math.sin(t * 9)));
			AuraFx.particles(level, AuraFx.dust(i % 3 == 0 ? GOLD : GREEN, size), at.x, at.y, at.z, 1, 0, 0, 0, 0);
			if (i % 4 == 0) AuraFx.particles(level, ParticleTypes.HAPPY_VILLAGER, at.x, at.y, at.z, 1, 0.05, 0.05, 0.05, 0);
		}
	}

	/** On a friend: a ring of hearts blooms; on an enemy: gold sparks crack. */
	private static void bloomOn(ServerLevel level, LivingEntity e, boolean friendly, boolean big) {
		Vec3 c = AuraFx.chest(e);
		if (friendly) {
			// round the feet, not the chest: a healed player must still see (playtest 5.72.0)
			double y = e.getY() + 0.2;
			AuraFx.ring(level, c.x, y, c.z, big ? 1.0 : 0.6, AuraFx.dust(GOLD, big ? 1.2f : 0.9f), big ? 18 : 10);
			AuraFx.particles(level, ParticleTypes.HEART, c.x, y + 0.2, c.z, big ? 5 : 2, 0.5, 0.1, 0.5, 0);
			AuraFx.particles(level, ParticleTypes.HAPPY_VILLAGER, c.x, y + 0.3, c.z, big ? 12 : 5, 0.5, 0.2, 0.5, 0);
		} else {
			AuraFx.particles(level, ParticleTypes.WAX_ON, c.x, c.y, c.z, big ? 14 : 7, 0.25, 0.3, 0.25, 0.6);
			AuraFx.particles(level, AuraFx.dust(GOLD, 1.0f), c.x, c.y, c.z, big ? 10 : 5, 0.2, 0.2, 0.2, 0);
		}
	}

	static void fireBolt(ServerPlayer p, boolean charged, Vec3 tip, long now) {
		ServerLevel level = p.serverLevel();
		double range = Math.max(4, AuraConfig.MAGE_BOLT_RANGE);
		LivingEntity target = lookingDown(p) ? p : lockAny(p, range);
		float boost = AuraFx.boost;
		AuraFx.boost = Mastery.particleBoost(p);
		try {
			if (target == null) {
				// nothing to lock onto: the wisp drifts where you point and scatters into leaves
				Vec3 eye = p.getEyePosition();
				Vec3 to = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
				wisp(level, tip, to, 0.7f);
				AuraFx.particles(level, ParticleTypes.HAPPY_VILLAGER, to.x, to.y, to.z, 6, 0.3, 0.3, 0.3, 0);
			} else {
				boolean friendly = target == p || friend(p, target);
				if (target != p) wisp(level, tip, AuraFx.chest(target), charged ? 1.0f : 0.7f);
				if (friendly) {
					heal(p, target, charged ? AuraConfig.MAGE_HEALER_BOLT_CHARGED_HEAL : AuraConfig.MAGE_HEALER_BOLT_HEAL);
				} else {
					hurt(p, target, charged ? AuraConfig.MAGE_HEALER_BOLT_DAMAGE * 2 : AuraConfig.MAGE_HEALER_BOLT_DAMAGE);
				}
				bloomOn(level, target, friendly, charged);
				if (charged) {
					// the big heal splashes onto friends around the target (you too, at half)
					double r = Math.max(0.5, AuraConfig.MAGE_HEALER_BOLT_SPLASH_RADIUS);
					Vec3 c = AuraFx.chest(target);
					AuraFx.ring(level, c.x, target.getY() + 0.1, c.z, r, AuraFx.dust(GREEN, 1.0f), (int) (r * 12) + 8);
					for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r),
							e -> e != target && (e == p || friend(p, e)) && e.distanceToSqr(c) <= r * r)) {
						heal(p, e, AuraConfig.MAGE_HEALER_BOLT_SPLASH_HEAL);
						bloomOn(level, e, true, false);
					}
				}
			}
		} finally {
			AuraFx.boost = boost;
		}
		sound(level, tip, AuraSounds.AMETHYST_BLOCK_CHIME, 1.0f, charged ? 1.1f : 1.6f);
		sound(level, tip, AuraSounds.CHERRY_LEAVES_BREAK, 0.9f, charged ? 0.9f : 1.3f);
		if (charged) sound(level, tip, AuraSounds.BEACON_POWER_SELECT, 0.5f, 1.8f);
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, charged ? 1 : 0);
		AuraAbilities.markUsed(p, Ability.MENDING_BOLT, now);
	}

	// ---------------------------------------------------------------
	// Purify (key 1): tap = a cleansing pulse around you, held = wider + Resistance
	// ---------------------------------------------------------------

	private static final class Pulse {
		int t;
	}

	private static final Map<UUID, Pulse> PURIFIES = new HashMap<>();

	/** The bad effects Purify takes off (vanilla ones; boss and rift marks are their own things and stay). */
	private static final List<Holder<MobEffect>> BAD = List.of(MobEffects.POISON, MobEffects.WITHER, MobEffects.MOVEMENT_SLOWDOWN,
			MobEffects.WEAKNESS, MobEffects.BLINDNESS, MobEffects.DARKNESS, MobEffects.DIG_SLOWDOWN, MobEffects.HUNGER, MobEffects.CONFUSION);

	static boolean purifyPress(ServerPlayer p, long now) {
		if (PURIFIES.containsKey(p.getUUID()) || Mage.busy(p)) return false;
		if (!Mage.castReady(p, now) || !Mage.wandReady(p) || !Mage.spend(p, Mage.price(p, Ability.PURIFY, AuraConfig.MAGE_HEALER_PURIFY_COST))) return false;
		Mage.casted(p, now);
		PURIFIES.put(p.getUUID(), new Pulse());
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.WAND_RAISE);
		sound(p.serverLevel(), p.position(), AuraSounds.BREEZE_INHALE, 0.6f, 1.5f);
		return true;
	}

	public static void purifyRelease(ServerPlayer p, long now) {
		Pulse pu = PURIFIES.remove(p.getUUID());
		if (pu != null) firePurify(p, pu, now);
	}

	private static double purifyRadius(Pulse pu) {
		int hold = Math.max(1, AuraConfig.MAGE_HEALER_PURIFY_HOLD_TICKS), max = Math.max(hold + 1, AuraConfig.MAGE_HEALER_PURIFY_MAX_HOLD_TICKS);
		if (pu.t < hold) return AuraConfig.MAGE_HEALER_PURIFY_RADIUS;
		double c = Mth.clamp((pu.t - hold) / (double) (max - hold), 0, 1);
		return Mth.lerp(c, AuraConfig.MAGE_HEALER_PURIFY_RADIUS, Math.max(AuraConfig.MAGE_HEALER_PURIFY_RADIUS, AuraConfig.MAGE_HEALER_PURIFY_RADIUS_MAX));
	}

	private static boolean tickPurify(ServerPlayer p, Pulse pu, long now) {
		if (!p.isAlive() || !Mage.holdsStaff(p) || !AuraAbilities.hasAbility(Mage.data(p), Ability.PURIFY)) {
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
			return false;
		}
		pu.t++;
		int hold = Math.max(1, AuraConfig.MAGE_HEALER_PURIFY_HOLD_TICKS);
		if (pu.t >= hold) {
			if (!Mage.drain(p, Mage.price(p, Ability.PURIFY, AuraConfig.MAGE_HEALER_PURIFY_DRAIN)) || pu.t >= Math.max(hold + 1, AuraConfig.MAGE_HEALER_PURIFY_MAX_HOLD_TICKS)) {
				firePurify(p, pu, now);
				return false;
			}
			// held: a green-gold ritual circle round your feet (like the Arcane Ray's), growing with the charge
			ServerLevel level = p.serverLevel();
			double r = purifyRadius(pu);
			if (pu.t == hold) sound(level, p.position(), AuraSounds.EVOKER_PREPARE_ATTACK, 0.7f, 1.6f);
			if (pu.t % 2 == 0) purifyCircle(level, p.position(), r, pu.t);
			if (pu.t % 8 == 0) sound(level, p.position(), AuraSounds.AZALEA_LEAVES_STEP, 0.6f, 1.2f + pu.t * 0.01f);
			if (pu.t % 12 == 0) sound(level, p.position(), AuraSounds.AMETHYST_BLOCK_RESONATE, 1.0f, 1.2f + (float) (r / 10));
		}
		return true;
	}

	/** Purify's circle on the ground: two rings, turning spokes, leaves drifting up off it (the Arcane Ray's ritual circle in green-gold). */
	private static void purifyCircle(ServerLevel level, Vec3 c, double r, int t) {
		double y = c.y + 0.06;
		AuraFx.ring(level, c.x, y, c.z, r, AuraFx.dust(GOLD, 0.9f), (int) (r * 14) + 8);
		AuraFx.ring(level, c.x, y, c.z, r * 0.62, AuraFx.dust(GREEN, 0.7f), (int) (r * 9) + 6);
		double turn = t * 0.09;
		for (int k = 0; k < 6; k++) {
			double a = turn + k * Math.PI / 3;
			for (int i = 0; i <= 3; i++) {
				double d = r * (0.62 + 0.38 * i / 3.0);
				AuraFx.particles(level, AuraFx.dust(WARM, 0.5f), c.x + Math.cos(a) * d, y, c.z + Math.sin(a) * d, 1, 0, 0, 0, 0);
			}
			double b = -turn * 1.5 + k * Math.PI / 3 + Math.PI / 6;
			AuraFx.particles(level, AuraFx.dust(GREEN, 0.6f), c.x + Math.cos(b) * r * 0.31, y, c.z + Math.sin(b) * r * 0.31, 1, 0, 0, 0, 0);
		}
		if (t % 4 == 0) AuraFx.particles(level, ParticleTypes.HAPPY_VILLAGER, c.x, y + 0.3, c.z, (int) (r * 2), r * 0.5, 0.05, r * 0.5, 0);
	}

	private static void firePurify(ServerPlayer p, Pulse pu, long now) {
		ServerLevel level = p.serverLevel();
		boolean charged = pu.t >= Math.max(1, AuraConfig.MAGE_HEALER_PURIFY_HOLD_TICKS);
		double r = purifyRadius(pu);
		Vec3 at = p.position();
		float boost = AuraFx.boost;
		AuraFx.boost = Mastery.particleBoost(p);
		int cleansed = 0;
		try {
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r, 3, r),
					e -> (e == p || friend(p, e)) && Mage.horizontal(e.position(), at) <= r + e.getBbWidth() / 2)) {
				if (cleanse(e)) cleansed++;
				if (AuraConfig.MAGE_HEALER_PURIFY_REGEN_TICKS > 0) {
					// no effect swirls (they cover the screen in first person); the icon still shows
					e.addEffect(new MobEffectInstance(MobEffects.REGENERATION, AuraConfig.MAGE_HEALER_PURIFY_REGEN_TICKS,
							Math.max(0, AuraConfig.MAGE_HEALER_PURIFY_REGEN_AMPLIFIER), true, false, true), p);
				}
				if (charged && AuraConfig.MAGE_HEALER_PURIFY_RESIST_TICKS > 0) {
					e.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, AuraConfig.MAGE_HEALER_PURIFY_RESIST_TICKS, 0, true, false, true), p);
				}
				if (e != p) Mage.addXp(p, Mage.data(p), AuraConfig.MAGE_XP_PER_HIT);
			}
			// the green-gold wind: rings rushing out and leaves blown with it
			for (int k = 1; k <= 3; k++) {
				double rr = r * k / 3.0;
				AuraFx.ring(level, at.x, at.y + 0.2 + k * 0.15, at.z, rr, AuraFx.dust(k == 2 ? GOLD : GREEN, 1.1f), (int) (rr * 9) + 8);
			}
			for (int i = 0; i < 24 + r * 3; i++) {
				double a = level.getRandom().nextDouble() * Math.PI * 2;
				AuraFx.particles(level, ParticleTypes.HAPPY_VILLAGER, at.x + Math.cos(a) * 1.2, at.y + 0.2, at.z + Math.sin(a) * 1.2, 0,
						Math.cos(a), 0.15, Math.sin(a), r * 0.12);
			}
		} finally {
			AuraFx.boost = boost;
		}
		sound(level, at, AuraSounds.BREEZE_WIND_CHARGE_BURST, 0.7f, 1.5f);
		sound(level, at, AuraSounds.AMETHYST_BLOCK_RESONATE, 1.0f, 1.5f);
		if (cleansed > 0) sound(level, at, AuraSounds.FIRE_EXTINGUISH, 0.6f, 1.6f);
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 3);
		AuraAbilities.markUsed(p, Ability.PURIFY, now);
	}

	/** Takes the bad off one friend; the dark peels off them as smoke. True if anything was taken. */
	public static boolean cleanse(LivingEntity e) {
		boolean any = false, slow = false, weak = false;
		if (IceSpike.purify(e)) any = slow = true;
		if (e instanceof ServerPlayer sp) {
			if (Stun.purify(sp)) any = slow = true;
			if (VoidAura.purify(sp)) any = weak = true;
		}
		if (Entanglement.purify(e)) any = true;
		if (Warden.purify(e)) any = true;
		if (BloodMage.purify(e)) any = true;
		if (Spore.purify(e)) any = true;
		for (Holder<MobEffect> bad : BAD) if (e.removeEffect(bad)) any = true;
		if (e.isOnFire()) {
			e.clearFire();
			any = true;
		}
		int pen = Math.max(0, AuraConfig.MAGE_HEALER_PURIFY_PENALTY_TICKS);
		if (pen > 0 && slow) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, pen, 0, false, true, true));
		if (pen > 0 && weak) e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, pen, 0, false, true, true));
		if (any) {
			Vec3 c = AuraFx.chest(e);
			ServerLevel level = (ServerLevel) e.level();
			AuraFx.particles(level, ParticleTypes.SQUID_INK, c.x, c.y, c.z, 6, 0.25, 0.4, 0.25, 0.08);
			AuraFx.particles(level, ParticleTypes.LARGE_SMOKE, c.x, c.y, c.z, 4, 0.2, 0.3, 0.2, 0.05);
		}
		return any;
	}

	// ---------------------------------------------------------------
	// Spirit Tether (key 2)
	// ---------------------------------------------------------------

	private static final int LINK_RUNES = 9;

	private static final class Link {
		final UUID mate;
		/** Dev only (/auradev healershow): any living thing, not just a friend. */
		boolean dev;
		final List<Display.ItemDisplay> runes = new ArrayList<>();
		boolean saved;
		long lastPulse;
		int flash;

		Link(UUID mate) {
			this.mate = mate;
		}
	}

	private static final class Tether {
		final UUID healer;
		final ServerLevel level;
		final List<Link> links = new ArrayList<>();
		long until;
		boolean holding;
		int holdT;

		Tether(UUID healer, ServerLevel level) {
			this.healer = healer;
			this.level = level;
		}

		Link link(UUID mate) {
			for (Link l : links) if (l.mate.equals(mate)) return l;
			return null;
		}

		/** SHARE and MIRROR, weaker with every link past the first. */
		double weaken() {
			return Math.max(0, 1 - Math.max(0, links.size() - 1) * AuraConfig.MAGE_HEALER_TETHER_MULTI_WEAKEN);
		}
	}

	private static final Map<UUID, Tether> TETHERS = new HashMap<>();

	static boolean tetherPress(ServerPlayer p, long now) {
		Tether old = TETHERS.get(p.getUUID());
		if (old != null && !old.holding) {
			// press again: cut it
			endTether(old, true);
			TETHERS.remove(p.getUUID());
			return true;
		}
		if (old != null || Mage.busy(p)) return false;
		if (!Mage.castReady(p, now) || !Mage.wandReady(p)) return false;
		LivingEntity mate = lockFriend(p, Math.max(2, AuraConfig.MAGE_HEALER_TETHER_RANGE), Set.of());
		if (mate == null) {
			p.displayClientMessage(Component.literal("Look at a friend to link them.").withStyle(ChatFormatting.GREEN), true);
			return false;
		}
		if (!Mage.spend(p, Mage.price(p, Ability.SPIRIT_TETHER, AuraConfig.MAGE_HEALER_TETHER_COST))) return false;
		Mage.casted(p, now);
		Tether t = new Tether(p.getUUID(), p.serverLevel());
		t.until = now + Math.max(20, AuraConfig.MAGE_HEALER_TETHER_TICKS);
		t.holding = true;
		TETHERS.put(p.getUUID(), t);
		addLink(p, t, mate);
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.WAND_POINT);
		AuraAbilities.markUsed(p, Ability.SPIRIT_TETHER, now);
		return true;
	}

	public static void tetherRelease(ServerPlayer p, long now) {
		Tether t = TETHERS.get(p.getUUID());
		if (t != null && t.holding) {
			t.holding = false;
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		}
	}

	private static void addLink(ServerPlayer p, Tether t, LivingEntity mate) {
		Link l = new Link(mate.getUUID());
		for (int i = 0; i < LINK_RUNES; i++) {
			Display.ItemDisplay d = Mage.fx(t.level, AuraFx.chest(mate), Mage.FX_SANCTUM_DISC, 0.28f);
			((DisplayAccessor) d).aurapoints$setBillboardConstraints(Display.BillboardConstraints.CENTER);
			l.runes.add(d);
		}
		t.links.add(l);
		Vec3 c = AuraFx.chest(mate);
		sound(t.level, c, AuraSounds.CHAIN_PLACE, 1.0f, 1.4f);
		sound(t.level, c, AuraSounds.AMETHYST_BLOCK_CHIME, 1.0f, 1.2f);
		AuraFx.particles(t.level, AuraFx.dust(GOLD, 1.0f), c.x, c.y, c.z, 12, 0.3, 0.4, 0.3, 0);
		if (mate instanceof ServerPlayer mp) {
			mp.displayClientMessage(Component.literal("Spirit Tether: linked to " + p.getGameProfile().getName()).withStyle(ChatFormatting.GREEN), true);
		}
	}

	private static void removeLink(Tether t, Link l, boolean shatter) {
		Vec3 mid = null;
		for (Display.ItemDisplay d : l.runes) {
			if (shatter && !d.isRemoved()) {
				Vec3 at = d.position();
				if (mid == null) mid = at;
				AuraFx.particles(t.level, AuraFx.dust(GOLD, 0.8f), at.x, at.y, at.z, 3, 0.1, 0.1, 0.1, 0);
			}
			Mage.removeFx(d);
		}
		l.runes.clear();
		if (mid != null) sound(t.level, mid, AuraSounds.CHAIN_BREAK, 0.9f, 1.3f);
	}

	private static void endTether(Tether t, boolean shatter) {
		for (Link l : t.links) removeLink(t, l, shatter);
		t.links.clear();
	}

	private static boolean tickTether(MinecraftServer server, Tether t, long now) {
		ServerPlayer p = online(server, t.healer);
		if (p == null || !p.isAlive() || p.level() != t.level || now >= t.until || !AuraAbilities.hasAbility(Mage.data(p), Ability.SPIRIT_TETHER)) {
			endTether(t, p != null);
			return false;
		}
		// held: sweep over more friends to link them
		if (t.holding) {
			t.holdT++;
			if (!Mage.drain(p, Mage.price(p, Ability.SPIRIT_TETHER, AuraConfig.MAGE_HEALER_TETHER_DRAIN)) || t.holdT >= AuraAbilities.holdLimit(p, Math.max(1, AuraConfig.MAGE_HEALER_TETHER_MAX_HOLD_TICKS))) {
				t.holding = false;
				NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
			} else if (t.links.size() < Math.max(1, AuraConfig.MAGE_HEALER_TETHER_MAX_LINKS)) {
				Set<UUID> have = new HashSet<>();
				for (Link l : t.links) have.add(l.mate);
				LivingEntity more = lockFriend(p, Math.max(2, AuraConfig.MAGE_HEALER_TETHER_RANGE), have);
				if (more != null && Mage.spend(p, Mage.price(p, Ability.SPIRIT_TETHER, AuraConfig.MAGE_HEALER_TETHER_EXTRA_COST))) addLink(p, t, more);
			}
		}
		double breakR = Math.max(2, AuraConfig.MAGE_HEALER_TETHER_BREAK_RANGE);
		for (Iterator<Link> it = t.links.iterator(); it.hasNext(); ) {
			Link l = it.next();
			Entity e = find(t.level, l.mate);
			if (!(e instanceof LivingEntity mate) || !mate.isAlive() || mate.isSpectator() || mate.distanceToSqr(p) > breakR * breakR || !l.dev && !friend(p, mate)) {
				removeLink(t, l, true);
				it.remove();
				continue;
			}
			// the rescue pull: once, one link only, when the friend drops low
			if (!l.saved && t.links.size() == 1 && mate.getHealth() <= AuraConfig.MAGE_HEALER_TETHER_SAVE_HEALTH) {
				l.saved = true;
				Vec3 to = p.position().subtract(mate.position());
				if (to.lengthSqr() > 1.0e-3) {
					to = to.normalize().scale(Math.max(0, AuraConfig.MAGE_HEALER_TETHER_PULL));
					mate.setDeltaMovement(to.x, Math.max(0.35, to.y + 0.35), to.z);
					mate.hurtMarked = true;
				}
				Vec3 c = AuraFx.chest(mate);
				AuraFx.particles(t.level, AuraFx.dust(GOLD, 1.3f), c.x, c.y, c.z, 16, 0.3, 0.4, 0.3, 0);
				sound(t.level, c, AuraSounds.CHAIN_HIT, 1.0f, 0.8f);
				l.flash = 8;
			}
			drawChain(t, l, p, mate);
		}
		if (t.links.isEmpty() && !t.holding) return false;
		return true;
	}

	/** The rune links hang between you in a soft sag and bob a little; a share or a pull makes them flare. */
	private static void drawChain(Tether t, Link l, ServerPlayer p, LivingEntity mate) {
		Vec3 a = AuraFx.chest(p), b = AuraFx.chest(mate);
		double len = a.distanceTo(b);
		int age = p.tickCount;
		float size = l.flash > 0 ? 0.4f : 0.28f;
		for (int i = 0; i < l.runes.size(); i++) {
			double f = (i + 1) / (double) (l.runes.size() + 1);
			double sag = Math.sin(f * Math.PI) * Math.min(1.2, len * 0.08);
			Vec3 at = a.lerp(b, f).add(0, -sag + 0.06 * Math.sin(age * 0.2 + i), 0);
			Display.ItemDisplay d = l.runes.get(i);
			d.setPos(at.x, at.y, at.z);
			if (l.flash > 0 || age % 10 == 0) Mage.scale(d, size + (i % 2 == 0 ? 0.02f : 0f), 3, new Quaternionf().rotateZ((float) (age * 0.1 + i)));
		}
		if (l.flash > 0) l.flash--;
		if (age % 6 == 0) {
			Vec3 m = a.lerp(b, 0.5);
			AuraFx.particles(t.level, AuraFx.dust(GREEN, 0.5f), m.x, m.y, m.z, 1, len * 0.15, 0.1, len * 0.15, 0);
		}
	}

	/** The tether each player is in, as the healer or a linked friend: [tether, link or null for the healer]. */
	private static Object[] tetherOf(ServerPlayer e) {
		if (TETHERS.isEmpty()) return null;
		Tether own = TETHERS.get(e.getUUID());
		if (own != null && !own.links.isEmpty()) return new Object[]{own, null};
		for (Tether t : TETHERS.values()) {
			Link l = t.link(e.getUUID());
			if (l != null) return new Object[]{t, l};
		}
		return null;
	}

	/** True while a share hurts the partner (that hit isn't shared again). */
	private static boolean sharing;

	/**
	 * Damage on a player (after armor, from AuraPoints.onDamagePre): a friendly Sanctum takes its share off first, then a
	 * Spirit Tether moves SHARE of it to the other side (a healer's own hits spread over all their links).
	 */
	public static float onDamage(ServerPlayer victim, float damage, net.minecraft.world.damagesource.DamageSource source) {
		if (damage <= 0 || sharing) return damage;
		damage *= (float) (1 - sanctumReduction(victim));
		// /kill and the void go through everything: never passed on to a linked friend
		if (source != null && source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return damage;
		Object[] tl = tetherOf(victim);
		if (tl == null) return damage;
		Tether t = (Tether) tl[0];
		Link l = (Link) tl[1];
		MinecraftServer server = victim.getServer();
		if (server == null) return damage;
		boolean byPlayer = source != null && source.getEntity() instanceof net.minecraft.world.entity.player.Player;
		double share = Mth.clamp((byPlayer ? AuraConfig.MAGE_HEALER_TETHER_PVP_SHARE : AuraConfig.MAGE_HEALER_TETHER_SHARE) * t.weaken(), 0, 1);
		float moved = (float) (damage * share);
		if (moved <= 0.01f) return damage;
		List<LivingEntity> others = new ArrayList<>();
		if (l != null) {
			ServerPlayer healer = online(server, t.healer);
			if (healer != null) others.add(healer);
			l.flash = 6;
		} else {
			for (Link x : t.links) {
				if (find(t.level, x.mate) instanceof LivingEntity m) others.add(m);
				x.flash = 6;
			}
		}
		others.removeIf(o -> !o.isAlive() || o == victim);
		if (others.isEmpty()) return damage;
		float each = moved / others.size();
		sharing = true;
		try {
			for (LivingEntity o : others) {
				int inv = o.invulnerableTime;
				o.invulnerableTime = 0;
				o.hurt(o.damageSources().magic(), each);
				o.invulnerableTime = inv;
			}
		} finally {
			sharing = false;
		}
		return damage - moved;
	}

	/** Any heal on a linked player (from AuraPoints.onHeal): MIRROR of it heals the other side too. */
	public static void onHeal(LivingEntity e, float amount) {
		if (amount <= 0 || mirroring || !(e instanceof ServerPlayer sp)) return;
		Object[] tl = tetherOf(sp);
		if (tl == null || sp.getServer() == null) return;
		Tether t = (Tether) tl[0];
		Link l = (Link) tl[1];
		float back = (float) (amount * Mth.clamp(AuraConfig.MAGE_HEALER_TETHER_MIRROR * t.weaken(), 0, 1));
		if (back <= 0.01f) return;
		List<LivingEntity> others = new ArrayList<>();
		if (l != null) {
			ServerPlayer healer = online(sp.getServer(), t.healer);
			if (healer != null) others.add(healer);
		} else {
			for (Link x : t.links) if (find(t.level, x.mate) instanceof LivingEntity m) others.add(m);
		}
		mirroring = true;
		try {
			for (LivingEntity o : others) if (o.isAlive() && o != e) o.heal(back / others.size());
		} finally {
			mirroring = false;
		}
	}

	private static boolean mirroring;

	/** A player hit something (from AuraPoints.applyAttackerBonuses): a linked friend's hit gives their healer mana. */
	public static void onHitBy(ServerPlayer attacker) {
		if (TETHERS.isEmpty() || attacker.getServer() == null) return;
		for (Tether t : TETHERS.values()) {
			Link l = t.link(attacker.getUUID());
			if (l == null) continue;
			long now = attacker.getServer().getTickCount();
			if (now - l.lastPulse < 10) return;
			l.lastPulse = now;
			ServerPlayer healer = online(attacker.getServer(), t.healer);
			if (healer != null) Mage.addMana(healer, AuraConfig.MAGE_HEALER_TETHER_MANA_PER_HIT);
			l.flash = Math.max(l.flash, 3);
			return;
		}
	}

	// ---------------------------------------------------------------
	// Bloom Orb (Mage's orb growth and flight; the burst is ours)
	// ---------------------------------------------------------------

	private static final class Seed {
		final UUID owner;
		final ServerLevel level;
		final Display.ItemDisplay d;
		final Vec3 from;
		final Vec3 rise;
		int t;

		Seed(UUID owner, ServerLevel level, Display.ItemDisplay d, Vec3 from, Vec3 rise) {
			this.owner = owner;
			this.level = level;
			this.d = d;
			this.from = from;
			this.rise = rise;
		}
	}

	private static final List<Seed> SEEDS = new ArrayList<>();

	/** The Bloom Orb bursts: heals friends (you at half), stings enemies; fully grown it leaves seeds of life. */
	static void bloomBurst(ServerPlayer p, ServerLevel level, Vec3 at, double g, boolean atFeet) {
		double r = Mth.lerp(g, AuraConfig.MAGE_HEALER_BLOOM_MIN_RADIUS, AuraConfig.MAGE_HEALER_BLOOM_MAX_RADIUS);
		float heal = (float) Mth.lerp(g, AuraConfig.MAGE_HEALER_BLOOM_MIN_HEAL, AuraConfig.MAGE_HEALER_BLOOM_MAX_HEAL);
		float damage = (float) Mth.lerp(g, AuraConfig.MAGE_HEALER_BLOOM_MIN_DAMAGE, AuraConfig.MAGE_HEALER_BLOOM_MAX_DAMAGE);
		float boost = AuraFx.boost;
		AuraFx.boost = p == null ? boost : Mastery.particleBoost(p);
		try {
			if (p != null) {
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(Math.max(0.5, r) + 0.5),
						e -> e.isAlive() && AuraFx.chest(e).distanceToSqr(at) <= (r + 0.5) * (r + 0.5))) {
					if (e == p || friend(p, e)) {
						heal(p, e, heal);
						bloomOn(level, e, true, g > 0.6);
					} else if (Handhelds.enemy(p, e)) {
						HitOrigin.mark(e, at);
						hurt(p, e, damage);
						bloomOn(level, e, false, false);
					}
				}
				if (g >= 0.999 && AuraConfig.MAGE_HEALER_BLOOM_SEEDS > 0) {
					var rnd = level.getRandom();
					for (int i = 0; i < AuraConfig.MAGE_HEALER_BLOOM_SEEDS; i++) {
						double a = i * Math.PI * 2 / AuraConfig.MAGE_HEALER_BLOOM_SEEDS + rnd.nextDouble() * 0.5;
						Vec3 rise = at.add(Math.cos(a) * 1.2, 1.4 + rnd.nextDouble() * 0.5, Math.sin(a) * 1.2);
						SEEDS.add(new Seed(p.getUUID(), level, Mage.fx(level, at, Mage.FX_BLOOM, 0.12f), at, rise));
					}
				}
			}
			// the look: a flash of light, a ring along the ground, golden motes and green sparkles
			AuraFx.particles(level, ParticleTypes.FLASH, at.x, at.y, at.z, 1, 0, 0, 0, 0);
			AuraFx.ring(level, at.x, at.y + (atFeet ? -0.2 : 0), at.z, r, AuraFx.dust(GOLD, 1.2f), (int) (r * 12) + 10);
			AuraFx.ring(level, at.x, at.y + 0.3, at.z, r * 0.6, AuraFx.dust(WARM, 1.0f), (int) (r * 8) + 8);
			AuraFx.burst(level, at.x, at.y, at.z, AuraFx.dust(GREEN, 1.0f), (int) (12 + g * 24), r * 0.5, 0);
			AuraFx.particles(level, ParticleTypes.END_ROD, at.x, at.y, at.z, (int) (6 + g * 14), 0.1, 0.1, 0.1, 0.08 + g * 0.1);
			AuraFx.particles(level, ParticleTypes.HAPPY_VILLAGER, at.x, at.y, at.z, (int) (6 + g * 12), r * 0.4, 0.4, r * 0.4, 0);
		} finally {
			AuraFx.boost = boost;
		}
		sound(level, at, AuraSounds.AMETHYST_CLUSTER_BREAK, 1.2f, 1.3f);
		sound(level, at, AuraSounds.FLOWERING_AZALEA_PLACE, 1.2f, 1.0f);
		sound(level, at, AuraSounds.BEACON_POWER_SELECT, 0.5f + (float) g * 0.4f, 1.6f);
	}

	private static boolean tickSeed(MinecraftServer server, Seed s) {
		s.t++;
		int delay = Math.max(1, AuraConfig.MAGE_HEALER_BLOOM_SEED_DELAY_TICKS);
		ServerPlayer p = server.getPlayerList().getPlayer(s.owner);
		if (p == null || s.d.isRemoved()) {
			Mage.removeFx(s.d);
			return false;
		}
		if (s.t < delay) {
			double f = s.t / (double) delay;
			Vec3 at = s.from.lerp(s.rise, Math.sin(f * Math.PI / 2));
			s.d.setPos(at.x, at.y, at.z);
			if (s.t % 2 == 0) AuraFx.particles(s.level, AuraFx.dust(GREEN, 0.5f), at.x, at.y, at.z, 1, 0.03, 0.03, 0.03, 0);
			return true;
		}
		// it pops on the most hurt friend around (you count, at half), with a thread of light to them
		Vec3 at = s.d.position();
		double r = Math.max(1, AuraConfig.MAGE_HEALER_BLOOM_SEED_RADIUS);
		LivingEntity best = null;
		double missing = 0.01;
		for (LivingEntity e : s.level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r), e -> e == p || friend(p, e))) {
			double m = e.getMaxHealth() - e.getHealth();
			if (m > missing) {
				missing = m;
				best = e;
			}
		}
		Mage.removeFx(s.d);
		if (best != null) {
			wisp(s.level, at, AuraFx.chest(best), 0.6f);
			heal(p, best, AuraConfig.MAGE_HEALER_BLOOM_SEED_HEAL);
			bloomOn(s.level, best, true, false);
		}
		AuraFx.particles(s.level, ParticleTypes.END_ROD, at.x, at.y, at.z, 4, 0.05, 0.05, 0.05, 0.05);
		sound(s.level, at, AuraSounds.AMETHYST_BLOCK_CHIME, 0.8f, 1.8f);
		return false;
	}

	// ---------------------------------------------------------------
	// Sanctum (Ultimate): a dome where you stand
	// ---------------------------------------------------------------

	private static final int PILLARS = 8;

	private static final class Dome {
		final UUID owner;
		final ServerLevel level;
		final Vec3 c;
		final double r;
		final Display.ItemDisplay disc;
		final List<Display.ItemDisplay> pillars = new ArrayList<>();
		int t;

		Dome(UUID owner, ServerLevel level, Vec3 c, double r, Display.ItemDisplay disc) {
			this.owner = owner;
			this.level = level;
			this.c = c;
			this.r = r;
			this.disc = disc;
		}

		boolean inside(Vec3 at) {
			double dx = at.x - c.x, dy = at.y - c.y, dz = at.z - c.z;
			return dy > -1.5 && dx * dx + dy * dy + dz * dz <= r * r;
		}
	}

	private static final Map<UUID, Dome> DOMES = new HashMap<>();

	static boolean sanctum(ServerPlayer p, long now) {
		if (DOMES.containsKey(p.getUUID())) {
			p.displayClientMessage(Component.literal("Your Sanctum still stands.").withStyle(ChatFormatting.GREEN), true);
			return false;
		}
		if (Mage.busy(p) || !Mage.spend(p, Mage.price(p, Ability.SANCTUM, AuraConfig.MAGE_HEALER_SANCTUM_COST))) return false;
		ServerLevel level = p.serverLevel();
		// on the ground under you (up to 6 blocks down), else where you are
		Vec3 feet = p.position();
		HitResult ground = level.clip(new ClipContext(feet.add(0, 0.2, 0), feet.subtract(0, 6, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		Vec3 c = ground.getType() == HitResult.Type.MISS ? feet : ground.getLocation();
		double r = Math.max(2, AuraConfig.MAGE_HEALER_SANCTUM_RADIUS);
		Display.ItemDisplay disc = Mage.fx(level, c.add(0, 0.04, 0), Mage.FX_SANCTUM_DISC, 0.2f);
		Mage.scale(disc, (float) (r * 2), 10);
		Dome d = new Dome(p.getUUID(), level, c, r, disc);
		for (int i = 0; i < PILLARS; i++) {
			double a = i * Math.PI * 2 / PILLARS;
			Display.ItemDisplay col = Mage.fx(level, c.add(Math.cos(a) * r, 0, Math.sin(a) * r), Mage.FX_SANCTUM_COLUMN, 0.01f);
			DisplayAccessor acc = (DisplayAccessor) col;
			acc.aurapoints$setWidth(2f);
			acc.aurapoints$setHeight(8f);
			Mage.column(col, 0.05f, 0.2f, 0);
			Mage.column(col, 0.3f, (float) (r * 0.75), 12 + i * 2);
			d.pillars.add(col);
		}
		DOMES.put(p.getUUID(), d);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ULTIMATE, Ultimates.variant(Ability.SANCTUM));
		NetworkHandler.sendTitle(p, Component.empty(), Component.literal("✦ Sanctum ✦").withStyle(s -> s.withColor(GOLD).withBold(true)), 3, 26, 8);
		AuraFx.ring(level, c.x, c.y + 0.1, c.z, r, AuraFx.dust(GOLD, 1.5f), (int) (r * 16));
		AuraFx.particles(level, ParticleTypes.FLASH, c.x, c.y + 0.5, c.z, 1, 0, 0, 0, 0);
		sound(level, c, AuraSounds.BEACON_ACTIVATE, 1.5f, 1.2f);
		sound(level, c, AuraSounds.BELL_RESONATE, 1.0f, 1.4f);
		sound(level, c, AuraSounds.AMETHYST_BLOCK_RESONATE, 1.2f, 1.0f);
		ImpactFeel.frame(p, c.add(0, 2, 0), r, GOLD, 60);
		com.toast.aurapoints.AuraPoints.LOGGER.info("[ultimate] {} used Sanctum", p.getGameProfile().getName());
		AuraAbilities.markUsed(p, Ability.SANCTUM, now);
		return true;
	}

	/** Returns false once the dome is gone. */
	private static boolean tickDome(MinecraftServer server, Dome d) {
		d.t++;
		int ticks = Math.max(20, AuraConfig.MAGE_HEALER_SANCTUM_TICKS);
		ServerPlayer p = server.getPlayerList().getPlayer(d.owner);
		if (p == null || d.t > ticks + 10) {
			endDome(d);
			return false;
		}
		if (d.t == ticks) {
			// it fades: the disc shrinks, the pillars thin out
			Mage.scale(d.disc, 0.1f, 10);
			for (Display.ItemDisplay col : d.pillars) Mage.column(col, 0.02f, (float) (d.r * 0.75), 10);
			sound(d.level, d.c, AuraSounds.BEACON_DEACTIVATE, 1.2f, 1.3f);
		}
		if (d.t >= ticks) return true;
		ServerLevel level = d.level;
		var rnd = level.getRandom();
		// motes drifting along the dome's edge, the rune ring turning on the ground
		for (int i = 0; i < 6; i++) {
			double a = rnd.nextDouble() * Math.PI * 2, up = rnd.nextDouble() * Math.PI / 2;
			double x = d.c.x + Math.cos(a) * Math.cos(up) * d.r, y = d.c.y + Math.sin(up) * d.r, z = d.c.z + Math.sin(a) * Math.cos(up) * d.r;
			AuraFx.particles(level, i % 3 == 0 ? ParticleTypes.END_ROD : AuraFx.dust(i % 2 == 0 ? GOLD : GREEN, 0.9f), x, y, z, 1, 0, 0, 0, 0);
		}
		if (d.t % 4 == 0) {
			for (int k = 0; k < 12; k++) {
				double a = d.t * 0.04 + k * Math.PI / 6;
				AuraFx.particles(level, AuraFx.dust(k % 2 == 0 ? GOLD : WARM, 1.0f), d.c.x + Math.cos(a) * d.r, d.c.y + 0.15, d.c.z + Math.sin(a) * d.r, 1, 0, 0, 0, 0);
			}
		}
		if (d.t % 40 == 0) sound(level, d.c, AuraSounds.BEACON_AMBIENT, 0.9f, 1.5f);
		// projectiles coming in from outside fizzle on it
		for (Projectile pr : level.getEntitiesOfClass(Projectile.class, new AABB(d.c, d.c).inflate(d.r + 4))) {
			if (pr.isRemoved() || !d.inside(pr.position()) || d.inside(new Vec3(pr.xo, pr.yo, pr.zo))) continue;
			Entity owner = pr.getOwner();
			if (owner == p || owner != null && friend(p, owner)) continue;
			Vec3 at = pr.position();
			AuraFx.particles(level, AuraFx.dust(GOLD, 1.2f), at.x, at.y, at.z, 10, 0.15, 0.15, 0.15, 0);
			AuraFx.particles(level, ParticleTypes.END_ROD, at.x, at.y, at.z, 4, 0.05, 0.05, 0.05, 0.05);
			sound(level, at, AuraSounds.AMETHYST_BLOCK_HIT, 1.0f, 1.6f);
			pr.discard();
		}
		// once a second: friends heal, undead burn
		if (d.t % 20 == 0) {
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(d.c, d.c).inflate(d.r), e -> e.isAlive() && d.inside(e.position()))) {
				if (e == p || friend(p, e)) {
					heal(p, e, AuraConfig.MAGE_HEALER_SANCTUM_HEAL_PER_SECOND);
				} else if (Light.undead(e) && Handhelds.enemy(p, e)) {
					Mage.hit(p, e, AuraConfig.MAGE_HEALER_SANCTUM_UNDEAD_DAMAGE_PER_SECOND);
					Vec3 c = AuraFx.chest(e);
					AuraFx.particles(level, ParticleTypes.SOUL_FIRE_FLAME, c.x, c.y, c.z, 6, 0.2, 0.4, 0.2, 0.02);
				}
			}
		}
		return true;
	}

	private static void endDome(Dome d) {
		Mage.removeFx(d.disc);
		for (Display.ItemDisplay col : d.pillars) Mage.removeFx(col);
		d.pillars.clear();
	}

	/** The share a friendly Sanctum takes off a player's damage (0 outside one). */
	private static double sanctumReduction(ServerPlayer victim) {
		if (DOMES.isEmpty() || victim.getServer() == null) return 0;
		int ticks = Math.max(20, AuraConfig.MAGE_HEALER_SANCTUM_TICKS);
		for (Dome d : DOMES.values()) {
			if (d.t >= ticks || victim.level() != d.level || !d.inside(victim.position())) continue;
			ServerPlayer owner = online(victim.getServer(), d.owner);
			if (owner != null && (owner == victim || friend(owner, victim))) return Mth.clamp(AuraConfig.MAGE_HEALER_SANCTUM_DAMAGE_REDUCTION, 0, 0.95);
		}
		return 0;
	}

	// ---------------------------------------------------------------
	// Overflow (passive): extra healing becomes absorption that fades
	// ---------------------------------------------------------------

	private static final class Over {
		float granted;
		long until;
	}

	private static final Map<LivingEntity, Over> OVERFLOW = new HashMap<>();

	private static void overflow(LivingEntity target, float extra) {
		if (target.getServer() == null) return;
		Over o = OVERFLOW.computeIfAbsent(target, k -> new Over());
		float cap = Math.max(0, AuraConfig.MAGE_HEALER_OVERFLOW_MAX_ABSORB);
		float add = Math.min(extra, cap - o.granted);
		if (add <= 0.01f) {
			o.until = target.getServer().getTickCount() + Math.max(20, AuraConfig.MAGE_HEALER_OVERFLOW_FADE_TICKS);
			return;
		}
		o.granted += add;
		int fade = Math.max(20, AuraConfig.MAGE_HEALER_OVERFLOW_FADE_TICKS);
		o.until = target.getServer().getTickCount() + fade;
		// 1.21: absorption is capped by the max-absorption attribute, which only the Absorption effect raises (4 per level);
		// when the effect runs out the extra goes with it (that is the fade)
		float want = target.getAbsorptionAmount() + add;
		int amp = Math.max(0, (int) Math.ceil(want / 4f) - 1);
		MobEffectInstance had = target.getEffect(MobEffects.ABSORPTION);
		if (had == null || had.getAmplifier() < amp || had.getDuration() < fade) {
			target.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, fade, Math.max(amp, had == null ? 0 : had.getAmplifier()), false, false, true));
		}
		target.setAbsorptionAmount(want);
		Vec3 c = AuraFx.chest(target);
		AuraFx.particles((ServerLevel) target.level(), AuraFx.dust(GOLD, 0.9f), c.x, c.y + 0.3, c.z, 6, 0.3, 0.3, 0.3, 0);
	}

	private static void tickOverflow(long now) {
		if (OVERFLOW.isEmpty()) return;
		for (Iterator<Map.Entry<LivingEntity, Over>> it = OVERFLOW.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			LivingEntity le = e.getKey();
			Over o = e.getValue();
			if (le.isRemoved() || !le.isAlive()) {
				it.remove();
				continue;
			}
			// the Absorption effect does the fading; this only forgets the cap's count
			if (now >= o.until) it.remove();
		}
	}

	// ---------------------------------------------------------------
	// Holds and lifecycle (called from Mage)
	// ---------------------------------------------------------------

	/** A Healer hold running (Purify charging, a Tether being swept). */
	static boolean busy(ServerPlayer p) {
		UUID id = p.getUUID();
		Tether t = TETHERS.get(id);
		return PURIFIES.containsKey(id) || t != null && t.holding;
	}

	static byte heldPose(ServerPlayer p) {
		UUID id = p.getUUID();
		Pulse pu = PURIFIES.get(id);
		if (pu != null && pu.t >= Math.max(1, AuraConfig.MAGE_HEALER_PURIFY_HOLD_TICKS)) return BendingAnimPacket.WAND_RAISE;
		Tether t = TETHERS.get(id);
		if (t != null && t.holding) return BendingAnimPacket.WAND_POINT;
		return BendingAnimPacket.NONE;
	}

	/** Frozen, stunned, dead: the Purify charge fizzles, a sweep stops (the links stay). */
	static void dropHeld(ServerPlayer p) {
		if (PURIFIES.remove(p.getUUID()) != null) NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		Tether t = TETHERS.get(p.getUUID());
		if (t != null && t.holding) {
			t.holding = false;
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		}
	}

	static void tickAll(MinecraftServer server) {
		long now = server.getTickCount();
		if (!PURIFIES.isEmpty()) {
			for (var e : new ArrayList<>(PURIFIES.entrySet())) {
				ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
				if (p == null || !tickPurify(p, e.getValue(), now)) PURIFIES.remove(e.getKey());
			}
		}
		if (!TETHERS.isEmpty()) {
			for (Tether t : new ArrayList<>(TETHERS.values())) {
				boolean alive;
				try {
					alive = tickTether(server, t, now);
				} catch (Exception ex) {
					com.toast.aurapoints.AuraPoints.LOGGER.error("Spirit Tether failed", ex);
					endTether(t, false);
					alive = false;
				}
				if (!alive) {
					endTether(t, false);
					TETHERS.remove(t.healer);
				}
			}
		}
		if (!SEEDS.isEmpty()) SEEDS.removeIf(s -> !tickSeed(server, s));
		if (!DOMES.isEmpty()) {
			for (Dome d : new ArrayList<>(DOMES.values())) {
				boolean alive;
				try {
					alive = tickDome(server, d);
				} catch (Exception ex) {
					com.toast.aurapoints.AuraPoints.LOGGER.error("Sanctum failed", ex);
					endDome(d);
					alive = false;
				}
				if (!alive) DOMES.remove(d.owner);
			}
		}
		tickOverflow(now);
		if (now % 200 == 0 && !PVP.isEmpty()) PVP.values().removeIf(t -> now - t > 400);
	}

	/** Logged out or respawned: their holds and tethers end, links to them break, their dome stays until it runs out. */
	static void onLogout(ServerPlayer p) {
		PURIFIES.remove(p.getUUID());
		Tether t = TETHERS.remove(p.getUUID());
		if (t != null) endTether(t, true);
		for (Tether other : TETHERS.values()) {
			Link l = other.link(p.getUUID());
			if (l != null) {
				removeLink(other, l, true);
				other.links.remove(l);
			}
		}
		PVP.remove(p.getUUID());
	}

	/** The Healer branch was left (/aura branch default, or another branch): its holds, tethers, seeds and Sanctum end now. */
	static void endBranch(ServerPlayer p) {
		onLogout(p);
		Dome d = DOMES.remove(p.getUUID());
		if (d != null) endDome(d);
		SEEDS.removeIf(s -> {
			if (!s.owner.equals(p.getUUID())) return false;
			Mage.removeFx(s.d);
			return true;
		});
	}

	static void clearAll() {
		PURIFIES.clear();
		for (Tether t : TETHERS.values()) endTether(t, false);
		TETHERS.clear();
		for (Seed s : SEEDS) Mage.removeFx(s.d);
		SEEDS.clear();
		for (Dome d : DOMES.values()) endDome(d);
		DOMES.clear();
		OVERFLOW.clear();
		PVP.clear();
	}

	// ---------------------------------------------------------------
	// Dev test hooks (HealerDevTest)
	// ---------------------------------------------------------------

	public static int devLinks(ServerPlayer healer) {
		Tether t = TETHERS.get(healer.getUUID());
		return t == null ? 0 : t.links.size();
	}

	public static boolean devInDome(ServerPlayer p) {
		return sanctumReduction(p) > 0;
	}

	/** Links {@code mate} to {@code healer} directly (fake players can't aim). */
	public static void devLink(ServerPlayer healer, LivingEntity mate, long now) {
		Tether t = TETHERS.computeIfAbsent(healer.getUUID(), k -> new Tether(healer.getUUID(), healer.serverLevel()));
		t.until = now + Math.max(20, AuraConfig.MAGE_HEALER_TETHER_TICKS);
		addLink(healer, t, mate);
	}

	/** Dev (healershow): links any living thing, so a client can see the chain without a second player. */
	public static void devLinkAny(ServerPlayer healer, LivingEntity mate, long now) {
		devLink(healer, mate, now);
		Tether t = TETHERS.get(healer.getUUID());
		t.links.get(t.links.size() - 1).dev = true;
	}

	/** Dev (healershow): the Sanctum without the awakening and cooldown checks. */
	public static boolean devSanctum(ServerPlayer p, long now) {
		return sanctum(p, now);
	}

	public static void devCut(ServerPlayer healer) {
		Tether t = TETHERS.remove(healer.getUUID());
		if (t != null) endTether(t, false);
	}

	/** A Bloom burst of growth {@code g} at {@code at}, as if the orb landed there. */
	public static void devBloom(ServerPlayer p, Vec3 at, double g) {
		bloomBurst(p, p.serverLevel(), at, g, false);
	}

	/** Dev: Purify's key press (starts the charge), and whether a charge is held. */
	public static boolean devPurifyPress(ServerPlayer p, long now) {
		return purifyPress(p, now);
	}

	public static boolean devPurifyHeld(ServerPlayer p) {
		return PURIFIES.containsKey(p.getUUID());
	}

	public static void devPurify(ServerPlayer p, int heldTicks, long now) {
		Pulse pu = new Pulse();
		pu.t = heldTicks;
		firePurify(p, pu, now);
	}
}
