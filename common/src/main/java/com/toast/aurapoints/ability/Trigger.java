package com.toast.aurapoints.ability;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.arena.Arena;
import com.toast.aurapoints.arena.Duel;
import com.toast.aurapoints.arena.Match;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.geo.SeekerTank;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Trigger, Fire's third branch: touch something and it is a bomb, one at a time, and only you know which. No block ever breaks and nothing primed is
 * destroyed; the blasts are drawn and do damage, to enemies only. Records here, drawn by client/TriggerFx (FxPacket.TRIGGER); the Seeker is an
 * entity (geo/SeekerTank). A blast lands in the next {@link #tickAll}: only then does the chain made by the same press count.
 */
public final class Trigger {

	private Trigger() {
	}

	static final int EMBER = 0xFF6A2B;
	/** A flicked coin falls by this, a tick (client/TriggerFx flies it the same way). */
	public static final double GRAVITY = 0.05;
	/** From the press (or the killing blow) until you stand where you were; the sound lands with it. */
	public static final int REWIND_TICKS = 22;
	/** A caught hit is held this long before it flies back. */
	private static final int HELD_TICKS = 5;
	private static final double SHOT_SPEED = 1.1;
	/** The Seeker's jaws shut this long before it goes off. */
	private static final int BITE_TICKS = 6;
	private static final double SEEN = 128;

	/** How a blast looks (client/TriggerFx). */
	public static final int PLAIN = 0, WIDE = 1, AIR = 2, SMALL = 3, SOFT = 4;

	private enum Kind {
		BODY, BLOCK, ITEM, COIN
	}

	private static final class Bomb {
		final Kind kind;
		LivingEntity on;
		ItemEntity item;
		BlockPos pos;
		BlockState block;
		/** The middle of the touched side, or the coin. */
		Vec3 at = Vec3.ZERO, v = Vec3.ZERO;
		Direction side = Direction.UP;
		boolean flying;
		long until, armedFrom;
		/** Shown before (the mark clicks into place only once). */
		int id;

		Bomb(Kind kind) {
			this.kind = kind;
		}

		Vec3 where() {
			return switch (kind) {
				case BODY -> AuraFx.chest(on);
				case ITEM -> item.position().add(0, 0.25, 0);
				default -> at;
			};
		}
	}

	private static final class Blast {
		final Vec3 at;
		double radius;
		float damage;
		/** Takes all of it, however wide they are. */
		final LivingEntity on;
		/** Nobody but {@link #on}. */
		boolean only;
		/** A coin that was in the air. */
		boolean midair;
		long due;

		Blast(Vec3 at, double radius, float damage, LivingEntity on) {
			this.at = at;
			this.radius = radius;
			this.damage = damage;
			this.on = on;
		}
	}

	/** A caught hit, on its way back. */
	private static final class Shot {
		final int id;
		final LivingEntity to;
		final float damage;
		Vec3 at;
		int age;

		Shot(int id, LivingEntity to, float damage, Vec3 at) {
			this.id = id;
			this.to = to;
			this.damage = damage;
			this.at = at;
		}
	}

	/** Who they look like: the packet's text after the time. */
	private record Face(String look, boolean mob, String name, long since, long until) {
	}

	private record Snap(Vec3 at, float yaw, float pitch, float health) {
	}

	private static final class Moment {
		Snap you;
		final Map<LivingEntity, Snap> others = new LinkedHashMap<>();
		final Set<LivingEntity> hitters = new LinkedHashSet<>();
		long until, back;
	}

	private static final class Tank {
		SeekerTank body;
		Vec3 at;
		float yaw;
		int left;
		double speed;
		float damage;
		long until, rest, bite, bitten, spots;
		/** Look Over Here: it knows where to go and does not stop to look. */
		boolean called;
		LivingEntity target;
	}

	private static final class State {
		String place;
		Bomb bomb;
		final List<Blast> due = new ArrayList<>();
		/** The open hand of a Catch is still out: no other move took its place. */
		boolean handOut;
		/** The one of this press, for the chain. */
		Blast last;
		Vec3 bubble;
		int bubbleAge;
		Tank seeker;
		/** The hot ground, and the print of the hand: on which side of a block, turned the way they looked. */
		Vec3 warm, print;
		Direction printSide;
		float printYaw;
		long warmUntil, warmFrom, catchUntil, hitUntil;
		final List<Shot> shots = new ArrayList<>();
		Face face;
		Moment moment;
		boolean quiet;
	}

	private static final Map<UUID, State> STATES = new HashMap<>();
	private static int nextId;

	private static State state(ServerPlayer p) {
		State s = STATES.computeIfAbsent(p.getUUID(), k -> new State());
		if (s.place == null) s.place = place(p);
		return s;
	}

	/** Whoever a bomb may hurt, whoever sets one off. Party members and their pets never, whatever COMBO_PARTY_PROTECTION says: nobody but the owner sees where it is. */
	private static boolean foe(ServerPlayer p, Entity e) {
		if (!Handhelds.enemy(p, e) || e instanceof ServerPlayer mate && Allies.party(p, mate)) return false;
		return !(e instanceof OwnableEntity pet && pet.getOwner() instanceof ServerPlayer owner && Allies.party(p, owner));
	}

	private static long now(ServerPlayer p) {
		return p.getServer() == null ? 0 : p.getServer().getTickCount();
	}

	private static void say(ServerPlayer p, String text, ChatFormatting color) {
		p.displayClientMessage(Component.literal(text).withStyle(color), true);
	}

	private static boolean no(ServerPlayer p, String why) {
		say(p, why, ChatFormatting.GRAY);
		return false;
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	private static float vary(ServerPlayer p, float from, float to) {
		return from + p.getRandom().nextFloat() * (to - from);
	}

	private static void gesture(ServerPlayer p, int variant) {
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_TRIGGER, variant);
	}

	// ---------------------------------------------------------------
	// Telling the clients
	// ---------------------------------------------------------------

	private static void tell(ServerPlayer p, Vec3 at, String text) {
		boolean self = false;
		for (ServerPlayer o : p.serverLevel().players()) {
			if (o != p && o.distanceToSqr(at) > SEEN * SEEN && o.distanceToSqr(p) > SEEN * SEEN) continue;
			NetworkHandler.sendFx(o, FxPacket.TRIGGER, p.getId(), text);
			self |= o == p;
		}
		if (!self) own(p, text);
	}

	private static void own(ServerPlayer p, String text) {
		NetworkHandler.sendFx(p, FxPacket.TRIGGER, p.getId(), text);
	}

	private static String xyz(Vec3 v) {
		return String.format(Locale.ROOT, "%.3f,%.3f,%.3f", v.x, v.y, v.z);
	}

	private static String num(double d) {
		return String.format(Locale.ROOT, "%.2f", d);
	}

	/** Only the owner ever hears of the mark. */
	private static void mark(ServerPlayer p, Bomb b) {
		int on = switch (b.kind) {
			case BODY -> b.on.getId();
			case ITEM -> b.item.getId();
			default -> -1;
		};
		Vec3 n = Vec3.atLowerCornerOf(b.side.getNormal());
		own(p, "mark," + b.id + "," + b.kind.ordinal() + "," + on + "," + xyz(b.where()) + "," + xyz(n) + "," + Math.max(1, b.until - now(p)) + "," + (b.armedFrom == 0 ? 0 : 1));
	}

	private static void coin(ServerPlayer p, Bomb b) {
		tell(p, b.at, "coin," + b.id + "," + xyz(b.at) + "," + xyz(b.v) + "," + (b.flying ? 1 : 0) + "," + Math.max(1, b.until - now(p)));
	}

	private static void clear(ServerPlayer p, State s) {
		if (s.bomb == null) return;
		if (s.bomb.kind == Kind.COIN) tell(p, s.bomb.at, "coin,-1");
		s.bomb = null;
		own(p, "mark,-1");
	}

	/** Seen and heard at once; the damage comes with {@link #land}. */
	private static void boom(ServerPlayer p, Vec3 at, double radius, int look, float volume, float pitch) {
		tell(p, at, "blast," + xyz(at) + "," + num(radius) + "," + look);
		sound(p.serverLevel(), at, look == AIR ? AuraSounds.TRIGGER_BUBBLE_BURST.value() : look == SMALL ? AuraSounds.TRIGGER_SEEKER_BLAST.value() : AuraSounds.TRIGGER_BLAST.value(), volume, pitch);
	}

	// ---------------------------------------------------------------
	// Blasts
	// ---------------------------------------------------------------

	private static Blast blast(State s, Vec3 at, double radius, float damage, LivingEntity on, long due) {
		Blast b = new Blast(at, Math.max(0.5, radius), damage, on);
		b.due = due;
		s.due.add(b);
		return b;
	}

	private static void land(ServerPlayer p, Blast b) {
		ServerLevel level = p.serverLevel();
		if (b.only) {
			if (b.on.level() == level && foe(p, b.on)) strike(p, b.on, b.at, b.damage);
			return;
		}
		double edge = Mth.clamp(AuraConfig.FIRE_TRIGGER_EDGE, 0, 1);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(b.at, b.at).inflate(b.radius), e -> foe(p, e))) {
			double far = Math.sqrt(e.getBoundingBox().distanceToSqr(b.at));
			if (e != b.on && (far > b.radius || !Flash.sees(level, p, b.at, AuraFx.chest(e)) && !Flash.sees(level, p, b.at, e.getEyePosition()))) continue;
			strike(p, e, b.at, e == b.on ? b.damage : (float) (b.damage * Mth.lerp(far / b.radius, 1, edge)));
		}
		double far = Math.sqrt(p.getBoundingBox().distanceToSqr(b.at));
		float self = (float) (b.damage * Math.max(0, AuraConfig.FIRE_TRIGGER_SELF) * Mth.lerp(Math.min(1, far / b.radius), 1, edge));
		if (self > 0 && far <= b.radius && !owns(p, Ability.STEADY_HANDS) && Flash.sees(level, p, b.at, AuraFx.chest(p))) p.hurt(level.damageSources().explosion(null, p), self);
	}

	private static void strike(ServerPlayer p, LivingEntity e, Vec3 from, float damage) {
		e.invulnerableTime = 0;
		HitOrigin.mark(e, from);
		if (!Handhelds.hurt(p, e, damage) || TimeScale.isBoss(e)) return;
		Vec3 away = AuraFx.chest(e).subtract(from);
		away = away.horizontalDistanceSqr() < 0.01 ? Vec3.ZERO : new Vec3(away.x, 0, away.z).normalize().scale(0.25);
		e.push(away.x, 0.18, away.z);
		e.hurtMarked = true;
	}

	private static boolean owns(ServerPlayer p, Ability a) {
		return p.getServer() != null && AuraAbilities.hasAbility(AuraState.get(p.getServer()).getOrCreate(p.getUUID()), a);
	}

	// ---------------------------------------------------------------
	// Key 1: Prime, Loose Change, Don't Touch, Air Bomb
	// ---------------------------------------------------------------

	/** What a hand could reach where they look: an enemy, a dropped item, their own coin or a block. Null = thin air; a friend in the way counts as that too. */
	private static Bomb touch(ServerPlayer p) {
		ServerLevel level = p.serverLevel();
		Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(Math.max(1, AuraConfig.FIRE_TRIGGER_PRIME_REACH)));
		BlockHitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
		Vec3 to = wall.getType() == HitResult.Type.MISS ? end : wall.getLocation();
		State s = STATES.get(p.getUUID());
		if (s != null && s.bomb != null && s.bomb.kind == Kind.COIN && !s.bomb.flying) {
			var hit = new AABB(s.bomb.at, s.bomb.at).inflate(0.35).clip(eye, end);
			if (hit.isPresent()) {
				Bomb b = new Bomb(Kind.COIN);
				b.at = s.bomb.at;
				return b;
			}
		}
		var hit = ProjectileUtil.getEntityHitResult(level, p, eye, to, new AABB(eye, to).inflate(1),
				e -> e != p && (e instanceof ItemEntity || e instanceof LivingEntity && !e.isSpectator() && e.isAlive()), 0.25f);
		if (hit != null) {
			if (hit.getEntity() instanceof ItemEntity item) {
				Bomb b = new Bomb(Kind.ITEM);
				b.item = item;
				return b;
			}
			if (!foe(p, hit.getEntity())) return null;
			Bomb b = new Bomb(Kind.BODY);
			b.on = (LivingEntity) hit.getEntity();
			return b;
		}
		if (wall.getType() == HitResult.Type.MISS) return null;
		Bomb b = new Bomb(Kind.BLOCK);
		b.pos = wall.getBlockPos().immutable();
		b.block = level.getBlockState(b.pos);
		b.side = wall.getDirection();
		b.at = wall.getLocation().add(Vec3.atLowerCornerOf(b.side.getNormal()).scale(0.05));
		return b;
	}

	private static void set(ServerPlayer p, State s, Bomb b, long now) {
		if (s.bomb != null && s.bomb.kind == Kind.COIN && b.kind != Kind.COIN) tell(p, s.bomb.at, "coin,-1");
		b.id = ++nextId;
		b.until = now + Math.max(20, AuraConfig.FIRE_TRIGGER_BOMB_TICKS);
		s.bomb = b;
		if (b.kind == Kind.COIN) coin(p, b);
		mark(p, b);
	}

	static boolean prime(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.PRIME, Ability.PRIME.cooldownTicks(), now)) return false;
		Bomb b = touch(p);
		if (b == null) return no(p, "Touch an enemy, a block or a dropped item.");
		set(p, state(p), b, now);
		p.playNotifySound(AuraSounds.TRIGGER_PRIME.value(), SoundSource.PLAYERS, 0.6f, vary(p, 0.95f, 1.05f));
		gesture(p, BendingAnimPacket.TRIGGER_PRIME);
		AuraAbilities.startCooldown(p, Ability.PRIME, AuraConfig.FIRE_TRIGGER_PRIME_COOLDOWN_TICKS, now);
		return true;
	}

	/** Loose Change: a coin that is a bomb already. */
	static boolean looseChange(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.PRIME, Ability.PRIME.cooldownTicks(), now)) return false;
		State s = state(p);
		ServerLevel level = p.serverLevel();
		Vec3 eye = p.getEyePosition(), hand = Light.pointingHand(p);
		if (!Flash.sees(level, p, eye, hand)) hand = eye;
		Bomb b = new Bomb(Kind.COIN);
		b.at = hand;
		// a flick goes up a little first
		b.v = p.getLookAngle().scale(Math.max(0.1, AuraConfig.FIRE_TRIGGER_COIN_SPEED)).add(0, 0.18, 0);
		b.flying = true;
		set(p, s, b, now);
		sound(level, hand, AuraSounds.TRIGGER_COIN.value(), 0.7f, vary(p, 0.95f, 1.05f));
		gesture(p, BendingAnimPacket.TRIGGER_COIN);
		AuraAbilities.startCooldown(p, Ability.PRIME, AuraConfig.FIRE_TRIGGER_COIN_COOLDOWN_TICKS, now);
		return true;
	}

	/** One tick of a coin in the air: {where, speed after}; a speed of zero = it lies there. The clients fly it with this too. */
	public static Vec3[] flick(Level level, Entity any, Vec3 at, Vec3 v) {
		v = v.add(0, -GRAVITY, 0).scale(0.99);
		BlockHitResult hit = level.clip(new ClipContext(at, at.add(v), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, any));
		if (hit.getType() == HitResult.Type.MISS) return new Vec3[]{at.add(v), v};
		Vec3 n = Vec3.atLowerCornerOf(hit.getDirection().getNormal()), on = hit.getLocation().add(n.scale(0.03));
		if (hit.getDirection() == Direction.UP) return new Vec3[]{on, Vec3.ZERO};
		// off a wall it drops
		return new Vec3[]{on, v.subtract(n.scale(1.4 * v.dot(n))).scale(0.35)};
	}

	/** The key was held long enough: something in reach gets Don't Touch, thin air an Air Bomb. */
	static boolean hold(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.PRIME, Ability.PRIME.cooldownTicks(), now)) return false;
		Bomb b = touch(p);
		return b == null ? airBomb(p, now) : dontTouch(p, b, now);
	}

	private static boolean dontTouch(ServerPlayer p, Bomb b, long now) {
		b.armedFrom = now + Math.max(1, AuraConfig.FIRE_TRIGGER_TOUCH_ARM_TICKS);
		set(p, state(p), b, now);
		p.playNotifySound(AuraSounds.TRIGGER_ARM.value(), SoundSource.PLAYERS, 0.6f, vary(p, 0.97f, 1.03f));
		gesture(p, BendingAnimPacket.TRIGGER_ARM);
		AuraAbilities.startCooldown(p, Ability.PRIME, AuraConfig.FIRE_TRIGGER_TOUCH_COOLDOWN_TICKS, now);
		return true;
	}

	/** Somebody touched it (or it is time): the armed bomb goes off by itself. */
	private static void sprung(ServerPlayer p, State s, long now) {
		Bomb b = s.bomb;
		Vec3 at = b.where();
		blast(s, at, AuraConfig.FIRE_TRIGGER_TOUCH_RADIUS, AuraConfig.FIRE_TRIGGER_TOUCH_DAMAGE, b.on, now);
		boom(p, at, AuraConfig.FIRE_TRIGGER_TOUCH_RADIUS, PLAIN, 1.5f, vary(p, 0.88f, 0.95f));
		clear(p, s);
	}

	/** Is an enemy touching it right now? */
	private static boolean touched(ServerPlayer p, Bomb b) {
		AABB box = switch (b.kind) {
			case BODY -> b.on.getBoundingBox().inflate(0.3);
			case BLOCK -> {
				var shape = b.block.getCollisionShape(p.serverLevel(), b.pos);
				yield (shape.isEmpty() ? new AABB(b.pos) : shape.bounds().move(b.pos)).inflate(0.12);
			}
			case ITEM -> b.item.getBoundingBox().inflate(0.4);
			case COIN -> new AABB(b.at, b.at).inflate(0.4);
		};
		return !p.serverLevel().getEntitiesOfClass(LivingEntity.class, box, e -> e != b.on && foe(p, e)).isEmpty();
	}

	/** A block was hit or used (AuraPoints): is it armed for this one? */
	public static void onBlockTouched(ServerPlayer who, BlockPos pos) {
		if (STATES.isEmpty() || who.getServer() == null) return;
		for (UUID id : new ArrayList<>(STATES.keySet())) {
			State s = STATES.get(id);
			if (s == null || s.bomb == null || s.bomb.kind != Kind.BLOCK || s.bomb.armedFrom == 0 || !s.bomb.pos.equals(pos)) continue;
			ServerPlayer p = Handhelds.player(who.getServer(), id);
			if (p != null && p.level() == who.level() && now(p) >= s.bomb.armedFrom && foe(p, who)) sprung(p, s, now(p));
		}
	}

	private static boolean airBomb(ServerPlayer p, long now) {
		State s = state(p);
		Vec3 eye = p.getEyePosition(), to = eye.add(p.getLookAngle().scale(1.4));
		BlockHitResult wall = p.serverLevel().clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		s.bubble = wall.getType() == HitResult.Type.MISS ? to : eye;
		s.bubbleAge = 0;
		showBubble(p, s);
		gesture(p, BendingAnimPacket.TRIGGER_AIR);
		AuraAbilities.startCooldown(p, Ability.PRIME, AuraConfig.FIRE_TRIGGER_AIR_COOLDOWN_TICKS, now);
		return true;
	}

	private static void showBubble(ServerPlayer p, State s) {
		tell(p, s.bubble, "bubble," + xyz(s.bubble) + "," + s.bubbleAge + "," + Math.max(10, AuraConfig.FIRE_TRIGGER_AIR_TICKS));
	}

	private static void tickBubble(ServerPlayer p, State s, long now) {
		if (++s.bubbleAge >= Math.max(10, AuraConfig.FIRE_TRIGGER_AIR_TICKS) || s.bubble.distanceTo(p.getEyePosition()) > Math.max(4, AuraConfig.FIRE_TRIGGER_AIR_RANGE)) {
			burst(p, s, now);
			return;
		}
		Vec3 to = s.bubble.add(p.getLookAngle().scale(Math.max(0.05, AuraConfig.FIRE_TRIGGER_AIR_SPEED)));
		BlockHitResult wall = p.serverLevel().clip(new ClipContext(s.bubble, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		// along a wall, not into it
		if (wall.getType() != HitResult.Type.MISS) {
			Vec3 n = Vec3.atLowerCornerOf(wall.getDirection().getNormal()), step = to.subtract(s.bubble);
			to = s.bubble.add(step.subtract(n.scale(step.dot(n))));
			if (p.serverLevel().clip(new ClipContext(s.bubble, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) to = s.bubble;
		}
		s.bubble = to;
		showBubble(p, s);
	}

	/** Let go (or too long, too far, stunned): it bursts where it is. */
	private static void burst(ServerPlayer p, State s, long now) {
		Vec3 at = s.bubble;
		s.bubble = null;
		tell(p, at, "bubble,off");
		blast(s, at, AuraConfig.FIRE_TRIGGER_AIR_RADIUS, AuraConfig.FIRE_TRIGGER_AIR_DAMAGE, null, now);
		boom(p, at, AuraConfig.FIRE_TRIGGER_AIR_RADIUS, AIR, 1.3f, vary(p, 0.95f, 1.05f));
		gesture(p, BendingAnimPacket.TRIGGER_AIR_END);
	}

	/** The key came up. */
	static void release(ServerPlayer p, long now) {
		State s = STATES.get(p.getUUID());
		if (s != null && s.bubble != null) burst(p, s, now);
	}

	// ---------------------------------------------------------------
	// Key 2: Click, New Face
	// ---------------------------------------------------------------

	/** Quiet Life: no fight for a while. */
	static boolean quiet(ServerPlayer p) {
		return owns(p, Ability.QUIET_LIFE) && CombatTag.ticksSince(p) >= Math.max(0, AuraConfig.FIRE_TRIGGER_QUIET_AFTER_TICKS);
	}

	/** On the press itself: nothing may stand between the thumb and the blast. */
	static boolean click(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.CLICK, Ability.CLICK.cooldownTicks(), now)) return false;
		State s = state(p);
		Bomb b = s.bomb;
		// your own client has shown and played it on the press already (client/TriggerFx.onKey)
		NetworkHandler.sendGestureToOthers(p, BendingAnimPacket.GESTURE_TRIGGER, BendingAnimPacket.TRIGGER_CLICK);
		if (b == null) return no(p, "Nothing is primed.");
		boolean coin = b.kind == Kind.COIN, quiet = quiet(p);
		float damage = coin ? AuraConfig.FIRE_TRIGGER_COIN_DAMAGE : AuraConfig.FIRE_TRIGGER_CLICK_DAMAGE;
		if (quiet) damage *= (float) (1 + Math.max(0, AuraConfig.FIRE_TRIGGER_QUIET_BONUS));
		double radius = coin ? AuraConfig.FIRE_TRIGGER_COIN_RADIUS : AuraConfig.FIRE_TRIGGER_CLICK_RADIUS;
		Vec3 at = b.where();
		s.last = blast(s, at, radius, damage, b.on, now);
		s.last.midair = coin && b.flying;
		boom(p, at, radius, PLAIN, 1.5f, quiet ? 0.9f : vary(p, 0.95f, 1.05f));
		for (ServerPlayer o : p.serverLevel().players()) if (o != p && o.distanceToSqr(p) < 16 * 16) o.playNotifySound(AuraSounds.TRIGGER_CLICK.value(), SoundSource.PLAYERS, 0.35f, 1f);
		clear(p, s);
		AuraAbilities.startCooldown(p, Ability.CLICK, AuraConfig.FIRE_TRIGGER_CLICK_COOLDOWN_TICKS, now);
		return true;
	}

	/** Exact Change (Chains.Effect.COIN): the coin of this very press, if it was still in the air. */
	static void exactChange(ServerPlayer p, double power) {
		State s = STATES.get(p.getUUID());
		if (s == null || s.last == null || !s.last.midair || !s.due.contains(s.last)) return;
		Blast b = s.last;
		b.midair = false;
		b.damage *= (float) (1 + Mth.clamp(power, 0, Math.max(0, AuraConfig.CHAINS_MAX_BONUS)));
		b.radius *= Math.max(1, AuraConfig.FIRE_TRIGGER_COIN_AIR_RADIUS_FACTOR);
		tell(p, b.at, "blast," + xyz(b.at) + "," + num(b.radius) + "," + WIDE);
	}

	/** New Face: a smaller blast, and you look like whoever it was on. */
	static boolean newFace(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.CLICK, Ability.CLICK.cooldownTicks(), now)) return false;
		State s = state(p);
		Bomb b = s.bomb;
		if (b == null) return no(p, "Nothing is primed.");
		LivingEntity on = b.on;
		boolean boss = on != null && TimeScale.isBoss(on);
		Face face = on == null || boss ? null : lookOf(on, now);
		Vec3 at = b.where();
		blast(s, at, AuraConfig.FIRE_TRIGGER_FACE_RADIUS, AuraConfig.FIRE_TRIGGER_FACE_DAMAGE, on, now);
		boom(p, at, AuraConfig.FIRE_TRIGGER_FACE_RADIUS, SOFT, 0.8f, 1.1f);
		clear(p, s);
		gesture(p, face == null ? BendingAnimPacket.TRIGGER_CLICK : BendingAnimPacket.TRIGGER_FACE);
		if (face != null) {
			s.face = face;
			s.hitUntil = 0;
			showFace(p, s, now);
			loseHunters(p);
			p.playNotifySound(AuraSounds.TRIGGER_FACE_ON.value(), SoundSource.PLAYERS, 0.6f, vary(p, 0.97f, 1.03f));
		} else if (boss) say(p, "There is no face to take.", ChatFormatting.GRAY);
		AuraAbilities.startCooldown(p, Ability.CLICK, AuraConfig.FIRE_TRIGGER_FACE_COOLDOWN_TICKS, now);
		return true;
	}

	/** What of a mob can be seen: its kind, colour, size and age, and what it wears. Nothing else of it goes out. */
	private static final Set<String> SEEN_TAGS = Set.of("Variant", "variant", "Color", "Size", "IsBaby", "Age", "VillagerData", "Type", "MoreGenes", "CollarColor", "Sheared", "Saddle", "SaddleItem",
			"HandItems", "ArmorItems", "body_armor_item", "MainGene", "HiddenGene", "RabbitType", "Pumpkin", "Tame", "BatFlags", "stripped", "ShowArms", "Crackiness", "IsScreamingGoat", "HasLeftHorn",
			"HasRightHorn", "CustomName", "CustomNameVisible", "DecorItem", "ChestedHorse", "Sitting", "powered", "carriedBlockState", "Color1", "PuffState");

	private static Face lookOf(LivingEntity on, long now) {
		long until = now + Math.max(20, AuraConfig.FIRE_TRIGGER_FACE_TICKS);
		if (on instanceof ServerPlayer who) {
			// somebody who wears a face themselves passes that one on
			State theirs = STATES.get(who.getUUID());
			if (theirs != null && theirs.face != null) return new Face(theirs.face.look, theirs.face.mob, theirs.face.name, now, until);
			String name = who.getGameProfile().getName();
			return new Face("P," + who.getUUID() + "," + name + "," + NetworkHandler.labelOf(AuraState.get(who.getServer()).getOrCreate(who.getUUID())), false, name, now, until);
		}
		if (!(on instanceof Mob)) return null;
		CompoundTag all = on.saveWithoutId(new CompoundTag()), seen = new CompoundTag();
		for (String key : all.getAllKeys()) if (SEEN_TAGS.contains(key)) seen.put(key, all.get(key).copy());
		String nbt = seen.toString();
		// a whole library in its hands: then without its things
		if (nbt.length() > 6000) {
			for (String key : List.of("HandItems", "ArmorItems", "body_armor_item", "SaddleItem", "DecorItem")) seen.remove(key);
			nbt = seen.toString();
			if (nbt.length() > 6000) nbt = "{}";
		}
		return new Face("M," + BuiltInRegistries.ENTITY_TYPE.getKey(on.getType()) + "," + nbt, true, on.getType().getDescription().getString(), now, until);
	}

	/** "face,TICKS,AGE,P,UUID,NAME,AURA" or "face,TICKS,AGE,M,TYPE,NBT" (the NBT may have commas: it is the rest of the text). */
	private static String faceText(State s, long now) {
		return "face," + Math.max(1, s.face.until - now) + "," + (now - s.face.since) + "," + s.face.look;
	}

	private static void showFace(ServerPlayer p, State s, long now) {
		tell(p, p.position(), faceText(s, now));
	}

	/** {@code struck}: dropped by an attack or a cast of their own, the first hit out of it is harder. */
	private static void endFace(ServerPlayer p, State s, boolean struck) {
		if (s.face == null) return;
		s.face = null;
		tell(p, p.position(), "face,0");
		say(p, "You look like yourself again", ChatFormatting.GOLD);
		sound(p.serverLevel(), p.position(), AuraSounds.TRIGGER_FACE_OFF.value(), 0.8f, vary(p, 0.95f, 1.05f));
		if (struck) s.hitUntil = now(p) + Math.max(1, AuraConfig.FIRE_TRIGGER_FACE_HIT_TICKS);
	}

	/** They look like somebody else: nothing may show whose aura it is (AuraHalo). */
	static boolean masked(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		return s != null && s.face != null;
	}

	/** This mob takes them for one of its own (MobMixin). */
	public static boolean fools(Mob mob, ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		return s != null && s.face != null && s.face.mob && !TimeScale.isBoss(mob);
	}

	private static void loseHunters(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s != null && s.face != null && s.face.mob) ShadowCloak.blindMobs(p, m -> !TimeScale.isBoss(m));
	}

	/** How far off mobs notice them (AuraPoints.onVisibility). */
	public static double visibility(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		return s != null && s.quiet ? Mth.clamp(AuraConfig.FIRE_TRIGGER_QUIET_VISIBILITY, 0, 1) : 1;
	}

	/** AttackEntityEvent. */
	public static void onAttack(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s != null) endFace(p, s, true);
	}

	/** They shot or threw something. */
	public static void onShoots(Entity owner) {
		if (owner instanceof ServerPlayer p) onAttack(p);
	}

	/** Any ability went off (AuraAbilities.tryActivate, Ultimates): it gives them away, but for the New Face itself. */
	static void casted(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s == null) return;
		if (s.face != null && s.face.since != now(p)) endFace(p, s, true);
		if (s.catchUntil != now(p) + Math.max(1, AuraConfig.FIRE_TRIGGER_CATCH_TICKS)) s.handOut = false;
	}

	/** A hit of theirs (AuraPoints.applyAttackerBonuses). */
	public static float onHit(ServerPlayer p, LivingEntity victim, float amount) {
		State s = STATES.get(p.getUUID());
		if (s == null || s.hitUntil == 0 || amount <= 0 || victim == p) return amount;
		boolean on = now(p) < s.hitUntil;
		s.hitUntil = 0;
		if (!on) return amount;
		Vec3 c = AuraFx.chest(victim);
		AuraFx.particles((ServerLevel) victim.level(), ParticleTypes.CRIT, c.x, c.y, c.z, 12, 0.3, 0.3, 0.3, 0.3);
		return amount * (float) (1 + Math.max(0, AuraConfig.FIRE_TRIGGER_FACE_HIT_BONUS));
	}

	// ---------------------------------------------------------------
	// Key 3: Seeker, Warm Spot, Catch
	// ---------------------------------------------------------------

	static boolean seeker(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.SEEKER, Ability.SEEKER.cooldownTicks(), now)) return false;
		State s = state(p);
		ServerLevel level = p.serverLevel();
		park(s, false);
		Vec3 at = p.position().add(Vec3.directionFromRotation(0, p.getYRot()).scale(0.9)).add(0, 0.3, 0);
		if (!free(level, at) || !Flash.sees(level, p, p.getEyePosition(), at.add(0, 0.3, 0))) at = p.position().add(0, 0.05, 0);
		Tank t = new Tank();
		t.at = at;
		t.yaw = p.getYRot();
		t.left = Math.max(1, AuraConfig.FIRE_TRIGGER_SEEKER_BLASTS);
		t.speed = Math.max(0.02, AuraConfig.FIRE_TRIGGER_SEEKER_SPEED);
		t.damage = AuraConfig.FIRE_TRIGGER_SEEKER_DAMAGE;
		t.until = now + Math.max(20, AuraConfig.FIRE_TRIGGER_SEEKER_TICKS);
		t.rest = now + 8;
		t.body = AuraPoints.SEEKER_TANK.get().create(level);
		if (t.body != null) {
			t.body.setState(SeekerTank.IDLE);
			t.body.setScale(0.15f);
			t.body.moveTo(at.x, at.y, at.z, t.yaw, 0);
			level.addFreshEntity(t.body);
		}
		s.seeker = t;
		p.playNotifySound(AuraSounds.TRIGGER_ARM.value(), SoundSource.PLAYERS, 0.7f, 0.8f);
		gesture(p, BendingAnimPacket.TRIGGER_SEEKER);
		AuraAbilities.startCooldown(p, Ability.SEEKER, AuraConfig.FIRE_TRIGGER_SEEKER_COOLDOWN_TICKS, now);
		return true;
	}

	/** Look Over Here (Chains.Effect.LURE): the Seeker that just left. */
	static void lookOverHere(ServerPlayer p, double power) {
		State s = STATES.get(p.getUUID());
		if (s == null || s.seeker == null) return;
		s.seeker.called = true;
		s.seeker.speed *= Math.max(1, AuraConfig.FIRE_TRIGGER_SEEKER_CHAIN_SPEED_FACTOR);
		s.seeker.damage *= (float) (1 + Mth.clamp(power, 0, Math.max(0, AuraConfig.CHAINS_MAX_BONUS)));
	}

	private static boolean free(ServerLevel level, Vec3 at) {
		return level.noCollision(new AABB(at.x - 0.3, at.y + 0.01, at.z - 0.3, at.x + 0.3, at.y + 0.6, at.z + 0.3));
	}

	/** The hottest one in reach, the nearest of those: in the Warm Spot, then whoever burns, then anybody. */
	private static LivingEntity hottest(ServerPlayer p, State s, Tank t) {
		LivingEntity best = null;
		int heat = 0;
		double near = Double.MAX_VALUE, range = Math.max(2, AuraConfig.FIRE_TRIGGER_SEEKER_RANGE), spot = AuraConfig.FIRE_TRIGGER_WARM_RADIUS * AuraConfig.FIRE_TRIGGER_WARM_RADIUS;
		for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(t.at, t.at).inflate(range), e -> foe(p, e))) {
			if (e instanceof ServerPlayer o && ShadowCloak.isCloaked(o)) continue;
			double d = e.position().distanceToSqr(t.at);
			if (d > range * range) continue;
			int h = s.warm != null && e.position().distanceToSqr(s.warm) <= spot ? 3 : e.isOnFire() || e.isInLava() ? 2 : 1;
			// a spot is hotter than anybody outside it
			if (s.warm != null && h < 3 || h < heat || h == heat && d >= near) continue;
			best = e;
			heat = h;
			near = d;
		}
		return best;
	}

	private static void drive(ServerPlayer p, State s, long now) {
		Tank t = s.seeker;
		ServerLevel level = p.serverLevel();
		if (now >= t.until || t.left <= 0 || t.body == null || t.body.isRemoved() || t.at.distanceToSqr(p.position()) > 64 * 64 || !level.isLoaded(BlockPos.containing(t.at))) {
			park(s, true);
			return;
		}
		t.body.keepAlive();
		if (t.body.scale() < SeekerTank.SIZE) t.body.setScale(Math.min(SeekerTank.SIZE, t.body.scale() + 0.12f));
		if (t.bite != 0) {
			if (now < t.bite) return;
			t.bite = 0;
			Vec3 at = t.at.add(0, 0.35, 0);
			blast(s, at, AuraConfig.FIRE_TRIGGER_SEEKER_RADIUS, t.damage, null, now);
			boom(p, at, AuraConfig.FIRE_TRIGGER_SEEKER_RADIUS, SMALL, 1.2f, vary(p, 0.93f, 1.07f));
			t.rest = now + Math.max(1, AuraConfig.FIRE_TRIGGER_SEEKER_REST_TICKS);
			t.left--;
			t.bitten = now + SeekerTank.BITE_TICKS - BITE_TICKS;
			return;
		}
		LivingEntity was = t.target;
		if (t.target == null || now % 5 == 0 || !t.target.isAlive()) t.target = hottest(p, s, t);
		if (t.target != null && t.target != was) {
			sound(level, t.at, AuraSounds.TRIGGER_SEEKER_SPOT.value(), 1f, vary(p, 0.97f, 1.03f));
			if (!t.called && now > t.spots + 40) {
				t.spots = now + SeekerTank.SPOT_TICKS;
				t.body.setState(SeekerTank.SPOT);
			}
		}
		Vec3 to = t.target != null ? t.target.position() : s.warm;
		boolean rests = now < t.rest || now < t.spots;
		if (t.target != null && !rests && t.target.getBoundingBox().distanceToSqr(t.at.add(0, 0.3, 0)) < 0.7 * 0.7) {
			t.bite = now + BITE_TICKS;
			t.body.setState(SeekerTank.BITE);
			return;
		}
		Vec3 way = to == null || rests ? Vec3.ZERO : new Vec3(to.x - t.at.x, 0, to.z - t.at.z);
		boolean drives = way.lengthSqr() > (t.target == null ? 0.25 : 0.01), climbs = false;
		if (drives) {
			t.yaw = Mth.approachDegrees(t.yaw, (float) (Mth.atan2(-way.x, way.z) * Mth.RAD_TO_DEG), 24);
			Vec3 next = t.at.add(way.normalize().scale(Math.min(t.speed, way.length())));
			if (free(level, next)) t.at = next;
			else {
				climbs = true;
				// up a step, or slowly up the wall
				for (double h : new double[]{0.25, 0.51, 1.01}) {
					if (!free(level, next.add(0, h, 0)) || !free(level, t.at.add(0, h, 0))) continue;
					t.at = next.add(0, h, 0);
					climbs = false;
					break;
				}
				if (climbs && free(level, t.at.add(0, 0.2, 0))) t.at = t.at.add(0, 0.2, 0);
			}
		}
		// it falls, up to half a block a tick
		if (!climbs) for (int i = 0; i < 8 && free(level, t.at.add(0, -0.06, 0)); i++) t.at = t.at.add(0, -0.06, 0);
		if (t.at.y < level.getMinBuildHeight() - 8) t.left = 0;
		// eyes wide, turned to whoever it saw
		if (now < t.spots && to != null) t.yaw = Mth.approachDegrees(t.yaw, (float) (Mth.atan2(t.at.x - to.x, to.z - t.at.z) * Mth.RAD_TO_DEG), 24);
		if (now >= t.spots && now >= t.bitten) t.body.setState(drives ? SeekerTank.DRIVE : SeekerTank.IDLE);
		t.body.moveTo(t.at.x, t.at.y, t.at.z, t.yaw, 0);
	}

	private static void park(State s, boolean smoke) {
		Tank t = s.seeker;
		s.seeker = null;
		if (t == null || t.body == null) return;
		if (smoke && t.body.level() instanceof ServerLevel level) {
			AuraFx.particles(level, ParticleTypes.SMOKE, t.at.x, t.at.y + 0.3, t.at.z, 12, 0.2, 0.2, 0.2, 0.02);
			sound(level, t.at, AuraSounds.FIRE_EXTINGUISH.value(), 0.4f, 1.6f);
			t.body.leave();
			return;
		}
		t.body.discard();
	}

	/** Warm Spot, on the floor or a wall. With a Seeker out it answers to its own cooldown only, or it could never be called over. */
	static boolean warmSpot(ServerPlayer p, long now) {
		State s = state(p);
		boolean out = s.seeker != null;
		if (!out && !AuraAbilities.checkCooldown(p, Ability.SEEKER, Ability.SEEKER.cooldownTicks(), now)) return false;
		if (out && now < s.warmFrom && !AuraAbilities.cooldownsDisabled(p)) return no(p, "Warm Spot on cooldown: " + AuraAbilities.fmt((s.warmFrom - now) / 20f) + "s left");
		ServerLevel level = p.serverLevel();
		Vec3 eye = p.getEyePosition();
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(Math.max(2, AuraConfig.FIRE_TRIGGER_WARM_RANGE))), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		if (hit.getType() == HitResult.Type.MISS) return no(p, "Look at a floor or a wall.");
		s.print = hit.getLocation();
		s.printSide = hit.getDirection();
		s.printYaw = p.getYRot();
		s.warm = s.print;
		// on a wall or a ceiling the heat is at the ground below, where they walk
		if (s.printSide != Direction.UP) {
			Vec3 off = s.print.add(Vec3.atLowerCornerOf(s.printSide.getNormal()).scale(0.4));
			var ground = level.clip(new ClipContext(off, off.add(0, -6, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
			s.warm = ground.getType() == HitResult.Type.MISS ? off : ground.getLocation();
		}
		s.warmUntil = now + Math.max(20, AuraConfig.FIRE_TRIGGER_WARM_TICKS);
		s.warmFrom = now + Math.max(1, AuraConfig.FIRE_TRIGGER_WARM_COOLDOWN_TICKS);
		showWarm(p, s, now);
		sound(level, s.print, AuraSounds.TRIGGER_WARM.value(), 0.8f, vary(p, 0.97f, 1.03f));
		gesture(p, BendingAnimPacket.TRIGGER_WARM);
		if (!out) AuraAbilities.startCooldown(p, Ability.SEEKER, AuraConfig.FIRE_TRIGGER_WARM_COOLDOWN_TICKS, now);
		return true;
	}

	private static void showWarm(ServerPlayer p, State s, long now) {
		tell(p, s.print, "warm," + xyz(s.print) + "," + s.printSide.get3DDataValue() + "," + num(s.printYaw) + "," + Math.max(0, s.warmUntil - now) + "," + Math.max(20, AuraConfig.FIRE_TRIGGER_WARM_TICKS)
				+ "," + num(AuraConfig.FIRE_TRIGGER_WARM_RADIUS));
	}

	static boolean catchIt(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.SEEKER, Ability.SEEKER.cooldownTicks(), now)) return false;
		int ticks = Math.max(1, AuraConfig.FIRE_TRIGGER_CATCH_TICKS);
		State s = state(p);
		s.catchUntil = now + ticks;
		s.handOut = true;
		tell(p, p.position(), "catch," + ticks);
		p.playNotifySound(AuraSounds.TRIGGER_ARM.value(), SoundSource.PLAYERS, 0.6f, 1.2f);
		gesture(p, BendingAnimPacket.TRIGGER_CATCH);
		AuraAbilities.startCooldown(p, Ability.SEEKER, AuraConfig.FIRE_TRIGGER_CATCH_COOLDOWN_TICKS, now);
		return true;
	}

	/** A hit on somebody (AuraPoints): true = it is in their hand now. The same hits as Flash's Divert cannot be caught, nor one from a friend. */
	public static boolean catches(LivingEntity victim, DamageSource source, float amount) {
		if (!(victim instanceof ServerPlayer p) || amount <= 0) return false;
		State s = STATES.get(p.getUUID());
		if (s == null || s.catchUntil == 0 || now(p) >= s.catchUntil) return false;
		if (source.getEntity() == null && source.getDirectEntity() == null || source.getEntity() == p || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
		Entity from = source.getEntity() != null ? source.getEntity() : source.getDirectEntity();
		LivingEntity to = from instanceof LivingEntity l ? l : null;
		// also when they are gone by now
		if (to instanceof ServerPlayer mate && Allies.allied(p, mate) || to != null && to.isAlive() && !foe(p, to)) return false;
		s.catchUntil = 0;
		s.handOut = false;
		Vec3 hand = Light.pointingHand(p);
		// the arrow is in the hand; a trident goes home to whoever threw it
		if (source.getDirectEntity() instanceof AbstractArrow arrow && !(arrow instanceof ThrownTrident)) arrow.discard();
		tell(p, hand, "caught," + xyz(hand));
		sound(p.serverLevel(), hand, AuraSounds.TRIGGER_CATCH.value(), 1f, vary(p, 0.97f, 1.03f));
		gesture(p, BendingAnimPacket.TRIGGER_THROW);
		float max = Math.max(0, AuraConfig.FIRE_TRIGGER_CATCH_MAX);
		s.shots.add(new Shot(++nextId, to, Mth.clamp(amount, Math.min(max, Math.max(0, AuraConfig.FIRE_TRIGGER_CATCH_MIN)), max), hand));
		return true;
	}

	/** False = it went off. */
	private static boolean fly(ServerPlayer p, State s, Shot shot, long now) {
		if (++shot.age < HELD_TICKS) return true;
		ServerLevel level = p.serverLevel();
		if (shot.age == HELD_TICKS) sound(level, shot.at, AuraSounds.TRIGGER_COIN.value(), 0.8f, 0.8f);
		boolean there = shot.to != null && shot.to.isAlive() && shot.to.level() == level;
		Vec3 at = shot.at, to = there ? AuraFx.chest(shot.to) : at;
		double left = to.distanceTo(at);
		boolean hits = there && left <= SHOT_SPEED, ends = !there || hits || shot.age > 100;
		Vec3 next = left <= SHOT_SPEED ? to : at.add(to.subtract(at).scale(SHOT_SPEED / left));
		if (!ends) {
			var wall = level.clip(new ClipContext(at, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
			if (wall.getType() != HitResult.Type.MISS) {
				next = wall.getLocation().subtract(next.subtract(at).normalize().scale(0.1));
				ends = true;
			}
		}
		shot.at = next;
		tell(p, next, "shot," + shot.id + "," + xyz(next) + "," + (ends ? 1 : 0));
		if (!ends) return true;
		blast(s, next, AuraConfig.FIRE_TRIGGER_CATCH_RADIUS, shot.damage, hits ? shot.to : null, now);
		boom(p, next, AuraConfig.FIRE_TRIGGER_CATCH_RADIUS, PLAIN, 1.3f, 1.05f);
		return false;
	}

	// ---------------------------------------------------------------
	// One More Time
	// ---------------------------------------------------------------

	/** A moment is kept: the next press of the key goes back to it (Ultimates.press). */
	static boolean planted(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		return s != null && s.moment != null;
	}

	/** The second press. */
	static void goBackNow(ServerPlayer p, long now) {
		State s = STATES.get(p.getUUID());
		if (s != null && s.moment != null && s.moment.back == 0) rewind(p, s, now);
	}

	static boolean oneMoreTime(ServerPlayer p, long now) {
		if (planted(p) || !AuraAbilities.checkCooldown(p, Ability.ONE_MORE_TIME, Ability.ONE_MORE_TIME.cooldownTicks(), now)) return false;
		casted(p);
		State s = state(p);
		Moment m = new Moment();
		m.you = snap(p);
		m.until = now + ultTicks();
		for (LivingEntity e : Handhelds.enemies(p, p.serverLevel(), p.position(), Math.max(0, AuraConfig.FIRE_TRIGGER_ULT_RADIUS))) if (foe(p, e) && Flash.canMove(e)) m.others.put(e, snap(e));
		s.moment = m;
		showMoment(p, s, now);
		sound(p.serverLevel(), p.position(), AuraSounds.TRIGGER_TIME_PLANT.value(), 0.9f, 1f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ULTIMATE, Ultimates.variant(Ability.ONE_MORE_TIME));
		NetworkHandler.sendTitle(p, Component.empty(), Component.literal("◆ " + Ability.ONE_MORE_TIME.displayName + " ◆").withStyle(t -> t.withColor(EMBER).withBold(true)), 3, 26, 8);
		AuraAbilities.markUsed(p, Ability.ONE_MORE_TIME, now);
		return true;
	}

	private static int ultTicks() {
		return Math.max(20, AuraConfig.FIRE_TRIGGER_ULT_TICKS);
	}

	private static Snap snap(LivingEntity e) {
		return new Snap(e.position(), e.getYRot(), e.getXRot(), e.getHealth());
	}

	private static void showMoment(ServerPlayer p, State s, long now) {
		Moment m = s.moment;
		tell(p, m.you.at, "time," + xyz(m.you.at) + "," + Math.max(0, m.until - now) + "," + ultTicks() + "," + num(m.you.yaw));
	}

	/** The killing blow (AuraPoints.onDamagePre): how much of it is left. /kill and the void always kill. */
	public static float spared(LivingEntity victim, float amount, DamageSource source) {
		if (!(victim instanceof ServerPlayer p) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return amount;
		State s = STATES.get(p.getUUID());
		if (s == null || s.moment == null) return amount;
		if (s.moment.back != 0) return 0;
		if (now(p) >= s.moment.until || amount < p.getHealth() + p.getAbsorptionAmount()) return amount;
		if (source.getEntity() instanceof LivingEntity e && e != p) s.moment.hitters.add(e);
		rewind(p, s, now(p));
		return 0;
	}

	private static void rewind(ServerPlayer p, State s, long now) {
		Moment m = s.moment;
		m.back = now + REWIND_TICKS;
		endFace(p, s, false);
		tell(p, m.you.at, "rewind," + xyz(m.you.at) + "," + REWIND_TICKS);
		sound(p.serverLevel(), p.position(), AuraSounds.TRIGGER_REWIND.value(), 1.5f, 1f);
		gesture(p, BendingAnimPacket.TRIGGER_CLICK);
	}

	/** Everybody where they were, with what health they had; then the ones who hit you go off. Nothing else is undone. */
	private static void goBack(ServerPlayer p, State s, long now) {
		Moment m = s.moment;
		s.moment = null;
		tell(p, m.you.at, "time,off");
		say(p, "One more time", ChatFormatting.GOLD);
		ServerLevel level = p.serverLevel();
		putBack(p, m.you);
		p.clearFire();
		p.invulnerableTime = 20;
		for (var en : m.others.entrySet()) {
			LivingEntity e = en.getKey();
			// the dead stay dead; who left stays away; who became a friend is left alone
			if (e.isAlive() && !e.isRemoved() && e.level() == level && Flash.canMove(e) && foe(p, e)) putBack(e, en.getValue());
		}
		int wait = 4;
		for (LivingEntity e : m.hitters) {
			if (!e.isAlive() || e.isRemoved() || e.level() != level || !foe(p, e)) continue;
			blast(s, AuraFx.chest(e), 1, AuraConfig.FIRE_TRIGGER_ULT_DAMAGE, e, now + wait).only = true;
			wait += 2;
		}
		ImpactFeel.frame(p, AuraFx.chest(p), 6, EMBER, 60);
	}

	private static void putBack(LivingEntity e, Snap was) {
		Vec3 to = safe(e, was.at);
		if (to != null) {
			Vec3 from = AuraFx.chest(e);
			AuraFx.particles((ServerLevel) e.level(), AuraFx.dust(EMBER, 1.0f), from.x, from.y, from.z, 12, 0.3, 0.5, 0.3, 0);
			Flash.move(e, to, was.yaw, was.pitch);
		}
		e.setHealth(Mth.clamp(was.health, 1, e.getMaxHealth()));
	}

	/** Where they can stand: that very spot, else close by, never in fire or lava and never into or out of an arena ring. Null = they stay. */
	private static Vec3 safe(LivingEntity e, Vec3 at) {
		if (stands(e, at)) return at;
		for (double r : new double[]{0.6, 1.2, 2}) for (int i = 0; i < 8; i++) for (double up : new double[]{0, 0.5, 1, 2, -1}) {
			Vec3 to = at.add(new Vec3(r, up, 0).yRot(i * Mth.PI / 4));
			if (stands(e, to)) return to;
		}
		return null;
	}

	private static boolean stands(LivingEntity e, Vec3 at) {
		if (!Flash.fits(e, at) || !Flash.sameGround(e, at)) return false;
		BlockPos pos = BlockPos.containing(at);
		return !e.level().getFluidState(pos).is(FluidTags.LAVA) && !e.level().getBlockState(pos).is(BlockTags.FIRE);
	}

	/** Damage was done (LivingDamageEvent.Post). */
	public static void onDamaged(LivingEntity victim, DamageSource source, float amount) {
		if (STATES.isEmpty() || !(victim instanceof ServerPlayer p) || source.getEntity() == null || source.getEntity() == p) return;
		State s = STATES.get(p.getUUID());
		if (s == null) return;
		endFace(p, s, false);
		if (s.moment != null && amount > 0 && source.getEntity() instanceof LivingEntity e) s.moment.hitters.add(e);
	}

	// ---------------------------------------------------------------
	// Ticks, leaving
	// ---------------------------------------------------------------

	/** Where they are: another world, the arena, a duel or a match. Whatever began before does not go along. */
	private static String place(ServerPlayer p) {
		return p.level().dimension().location() + "|" + Arena.in(p) + "|" + Duel.isIn(p) + "|" + (Match.isIn(p) && Match.running());
	}

	/** Every tick, for whoever has the passive (AuraPoints). */
	public static void tickPassives(ServerPlayer p, AuraPlayerData data) {
		if (!AuraAbilities.hasAbility(data, Ability.QUIET_LIFE)) return;
		boolean quiet = quiet(p);
		State s = quiet ? state(p) : STATES.get(p.getUUID());
		if (s == null || s.quiet == quiet) return;
		s.quiet = quiet;
		own(p, "quiet," + (quiet ? 1 : 0));
	}

	public static void tickAll(MinecraftServer server) {
		if (STATES.isEmpty()) return;
		long now = server.getTickCount();
		for (UUID id : new ArrayList<>(STATES.keySet())) {
			State s = STATES.get(id);
			ServerPlayer p = Handhelds.player(server, id);
			if (s == null) continue;
			if (p == null || p.isRemoved()) {
				park(s, false);
				STATES.remove(id);
				continue;
			}
			try {
				AuraPlayerData data = AuraState.get(server).getOrCreate(id);
				if (!p.isAlive() || data.aura != AuraType.FIRE || Branch.current(data) != Branch.TRIGGER || data.locked || AuraAbilities.allLocked || !s.place.equals(place(p))) drop(p, s);
				else tick(p, s, now);
			} catch (Exception e) {
				AuraPoints.LOGGER.error("Trigger failed", e);
				park(s, false);
				STATES.remove(id);
			}
		}
	}

	private static void tick(ServerPlayer p, State s, long now) {
		if (s.moment != null) tickMoment(p, s, now);
		if (s.bubble != null) tickBubble(p, s, now);
		if (s.bomb != null) tickBomb(p, s, now);
		s.shots.removeIf(shot -> !fly(p, s, shot, now));
		if (s.seeker != null) drive(p, s, now);
		if (s.warm != null && now >= s.warmUntil) s.warm = null;
		if (s.catchUntil != 0 && now >= s.catchUntil) lowerHand(p, s);
		if (s.face != null) {
			long left = s.face.until - now;
			if (left <= 0) endFace(p, s, false);
			else {
				if (now % 5 == 0) loseHunters(p);
				if (left % 20 == 0 && s.moment == null) say(p, "You look like " + s.face.name + " (" + left / 20 + "s)", ChatFormatting.GOLD);
			}
		}
		// last: what went off in this tick lands in it as well
		for (Blast b : new ArrayList<>(s.due)) {
			if (now < b.due) continue;
			s.due.remove(b);
			if (b.only && b.on.isAlive()) boom(p, AuraFx.chest(b.on), 1.6, PLAIN, 1.2f, vary(p, 0.93f, 1.05f));
			land(p, b);
		}
		s.last = null;
		// what lasts is repeated for whoever comes near later
		if (now % 20 == 0) {
			if (s.bomb != null) {
				if (s.bomb.kind == Kind.COIN) coin(p, s.bomb);
				mark(p, s.bomb);
			}
			if (s.warm != null) showWarm(p, s, now);
			if (s.face != null) showFace(p, s, now);
			if (s.moment != null && s.moment.back == 0) showMoment(p, s, now);
			if (s.quiet) own(p, "quiet,1");
		}
		if (idle(s, now)) STATES.remove(p.getUUID());
	}

	private static boolean idle(State s, long now) {
		return s.bomb == null && s.due.isEmpty() && s.bubble == null && s.seeker == null && s.warm == null && s.warmFrom <= now && s.catchUntil <= now && s.hitUntil <= now && s.shots.isEmpty()
				&& s.face == null && s.moment == null && !s.quiet;
	}

	private static void tickMoment(ServerPlayer p, State s, long now) {
		Moment m = s.moment;
		if (m.back != 0) {
			if (now >= m.back) goBack(p, s, now);
			return;
		}
		long left = m.until - now;
		if (left <= 0) {
			s.moment = null;
			tell(p, m.you.at, "time,off");
			say(p, "The moment is gone.", ChatFormatting.GRAY);
			return;
		}
		if (left % (left <= 60 ? 10 : 20) != 0) return;
		p.playNotifySound(AuraSounds.TRIGGER_TIME_TICK.value(), SoundSource.PLAYERS, 0.6f, 1f);
		for (LivingEntity e : m.hitters) if (e instanceof ServerPlayer o && o.level() == p.level()) o.playNotifySound(AuraSounds.TRIGGER_TIME_TICK.value(), SoundSource.PLAYERS, 0.4f, 1f);
		if (left % 20 == 0) say(p, "One More Time: " + left / 20 + "s - press again to go back", ChatFormatting.GOLD);
	}

	private static void tickBomb(ServerPlayer p, State s, long now) {
		Bomb b = s.bomb;
		ServerLevel level = p.serverLevel();
		boolean gone = now >= b.until || switch (b.kind) {
			case BODY -> !b.on.isAlive() || b.on.isRemoved() || b.on.level() != level;
			case BLOCK -> level.isLoaded(b.pos) && !level.getBlockState(b.pos).is(b.block.getBlock());
			case ITEM -> false;
			case COIN -> b.at.y < level.getMinBuildHeight() - 16;
		};
		if (gone) {
			clear(p, s);
			return;
		}
		if (b.kind == Kind.ITEM && !b.item.isAlive() && !passedOn(p, s, b)) return;
		if (b.kind == Kind.COIN) {
			if (b.flying) {
				Vec3[] next = flick(level, p, b.at, b.v);
				b.at = next[0];
				b.v = next[1];
				if (b.v == Vec3.ZERO) {
					b.flying = false;
					coin(p, b);
				}
			} else if (now % 10 == 0 && flick(level, p, b.at.add(0, 0.05, 0), new Vec3(0, -0.05, 0))[1] != Vec3.ZERO) {
				// the ground under it is gone
				b.v = new Vec3(0, -0.05, 0);
				b.flying = true;
				coin(p, b);
			}
		}
		if (s.bomb.armedFrom != 0 && now >= s.bomb.armedFrom && touched(p, s.bomb)) sprung(p, s, now);
	}

	/** The primed item is gone from the ground: on into the heap it joined, or onto the enemy who picked it up. A friend's pocket ends it. False = no bomb left. */
	private static boolean passedOn(ServerPlayer p, State s, Bomb b) {
		ServerLevel level = p.serverLevel();
		Vec3 at = b.item.position();
		for (ItemEntity heap : level.getEntitiesOfClass(ItemEntity.class, new AABB(at, at).inflate(1.5), i -> i.isAlive() && ItemEntity.areMergable(i.getItem(), b.item.getItem()))) {
			b.item = heap;
			mark(p, b);
			return true;
		}
		LivingEntity taker = null;
		double near = 3 * 3;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(3), e -> e.isAlive() && !e.isSpectator() && (e instanceof ServerPlayer || e instanceof Mob m && m.canPickUpLoot()))) {
			double d = e.position().distanceToSqr(at);
			if (d >= near) continue;
			near = d;
			taker = e;
		}
		if (taker == null || !foe(p, taker)) {
			clear(p, s);
			return false;
		}
		Bomb on = new Bomb(Kind.BODY);
		on.on = taker;
		on.armedFrom = b.armedFrom;
		set(p, s, on, now(p));
		on.until = b.until;
		// they touched it, all right
		if (on.armedFrom == 0 || now(p) < on.armedFrom) return true;
		sprung(p, s, now(p));
		return false;
	}

	/** Nothing came: the open hand sinks. */
	private static void lowerHand(ServerPlayer p, State s) {
		s.catchUntil = 0;
		if (s.handOut) gesture(p, BendingAnimPacket.TRIGGER_CATCH_END);
		s.handOut = false;
	}

	/** Another branch, another place, dead or gone: everything of this one goes. */
	private static void drop(ServerPlayer p, State s) {
		lowerHand(p, s);
		if (s.bubble != null) gesture(p, BendingAnimPacket.TRIGGER_AIR_END);
		park(s, false);
		endFace(p, s, false);
		tell(p, p.position(), "over");
		STATES.remove(p.getUUID());
	}

	/** Stunned or frozen: the bubble bursts, the open hand closes. */
	static void breakHolds(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s == null) return;
		if (s.bubble != null) burst(p, s, now(p));
		if (s.catchUntil > now(p)) {
			lowerHand(p, s);
			tell(p, p.position(), "catch,0");
		}
	}

	/** Somebody comes near: never a moment of the true face. */
	public static void onStartTracking(ServerPlayer watcher, ServerPlayer who) {
		State s = STATES.get(who.getUUID());
		if (s != null && s.face != null) NetworkHandler.sendFx(watcher, FxPacket.TRIGGER, who.getId(), faceText(s, now(who)));
	}

	public static void forget(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s != null) drop(p, s);
	}

	public static void clearAll() {
		for (State s : STATES.values()) park(s, false);
		STATES.clear();
	}

	// ---------------------------------------------------------------
	// Dev test
	// ---------------------------------------------------------------

	public static String devState(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s == null) return "nothing";
		long now = now(p);
		Bomb b = s.bomb;
		return String.format(Locale.ROOT, "bomb %s%s%s, bubble %s, seeker %s, warm %s, catch %s, shots %d, face %s, moment %s", b == null ? "none" : b.kind, b != null && b.flying ? " flying" : "",
				b != null && b.armedFrom != 0 ? " armed" : "", s.bubble != null, s.seeker == null ? "none" : s.seeker.left + " left", s.warm != null, s.catchUntil > now, s.shots.size(),
				s.face == null ? "none" : (s.face.mob ? "mob " : "player ") + s.face.name, s.moment == null ? "none" : s.moment.back != 0 ? "rewinding" : "planted");
	}

	/** Dev test only: this fake player's things tick as well. */
	public static void devPlayer(ServerPlayer p) {
		Handhelds.devPlayer = p;
	}

	/** Dev test only: the bubble, else the Seeker, else the bomb. */
	public static Vec3 devWhere(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		return s == null ? null : s.bubble != null ? s.bubble : s.seeker != null ? s.seeker.at : s.bomb != null ? s.bomb.where() : null;
	}

	/** Dev test only: the held key comes up. */
	public static void devRelease(ServerPlayer p) {
		release(p, now(p));
	}
}
