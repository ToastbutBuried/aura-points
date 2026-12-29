package com.toast.aurapoints.ability;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.SpiritState.What;
import com.toast.aurapoints.arena.ArenaNpc;
import com.toast.aurapoints.arena.Duel;
import com.toast.aurapoints.arena.TrainingDummy;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.entity.SpiritBody;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Spirit: souls out of bodies. Leave Body (Come Here, Soul Cast), Soul Punch (Possess, Haunt) and Last Kill (Seance and Soul Lantern are in
 * {@link SpiritDeaths}, the ghost it raises in {@link SpiritKill}) on the Ability keys, Second Sight and Unfinished Business always on, the Wild Hunt as its
 * Ultimate.
 * <p>Out of the body the server's player IS the soul: it walks about, nothing hits it and it touches nothing. What stays behind is an
 * {@link SpiritBody}, and every hit on it is handed on to the player with its real source ({@link #bodyHurt}), so armour, immunity, party rules and
 * the arena work as always. While a mob is steered the player stands still where they are (Rooted, as for the Verdant Viper): their view and their movement
 * keys lead the mob. No block is ever broken. Clients: FxPacket.SPIRIT.
 */
public final class Spirit {

	private Spirit() {
	}

	private static final int SEEN = 160, PALE = 0x8FE3CF;
	private static final ResourceLocation SOUL = id("spirit_soul"), HUNT = id("spirit_hunt");
	/** Bits of the movement keys (MoveKeys). */
	private static final int W = 1, S = 2, A = 4, D = 8, JUMP = 16, SNEAK = 32;

	// ---------------------------------------------------------------
	// Shared
	// ---------------------------------------------------------------

	/** Out of the body. */
	private static final class Out {
		final SpiritBody body;
		final long since;
		long until;
		int total;
		/** Where the body is, where the soul was last allowed to be, and where the clients think the body is. */
		Vec3 at, soul, told;
		/** Possess took them out, not Leave Body. */
		boolean forMob;

		Out(SpiritBody body, Vec3 at, long since, int total) {
			this.body = body;
			this.at = this.soul = this.told = at;
			this.since = since;
			this.total = total;
			this.until = since + total;
		}
	}

	private static final class Steer {
		final Mob mob;
		final long since, until;
		long nextHit;

		Steer(Mob mob, long since, long until) {
			this.mob = mob;
			this.since = since;
			this.until = until;
		}
	}

	private static final class Haunt {
		final LivingEntity e;
		final long until;
		/** The false caster a mob goes for (null for a player: their own client makes one up). */
		SpiritBody bait;
		long nextThrow, nextStep;

		Haunt(LivingEntity e, long until) {
			this.e = e;
			this.until = until;
		}
	}

	private static final class Flight {
		final Vec3 from, way;
		final long born;
		final Set<UUID> seen = new HashSet<>();

		Flight(Vec3 from, Vec3 way, long born) {
			this.from = from;
			this.way = way;
			this.born = born;
		}
	}

	private static final class Hunt {
		final long since, until;
		final Map<UUID, Long> hit = new HashMap<>();
		Vec3 last;

		Hunt(long since, long until, Vec3 last) {
			this.since = since;
			this.until = until;
			this.last = last;
		}
	}

	private static final class State {
		final ServerLevel level;
		final boolean duel;
		Out out;
		Steer steer;
		Hunt hunt;
		SpiritKill kill;
		final List<Haunt> haunts = new ArrayList<>();
		final List<Flight> flights = new ArrayList<>();

		State(ServerPlayer p) {
			level = p.serverLevel();
			duel = Duel.isIn(p);
		}

		boolean empty() {
			return out == null && steer == null && hunt == null && kill == null && haunts.isEmpty() && flights.isEmpty();
		}
	}

	private static final Map<UUID, State> STATES = new HashMap<>();
	/** Mobs without a mind of their own right now: steered (mob -> caster), or their soul is knocked out (mob -> until). */
	private static final Map<UUID, UUID> STEERED = new HashMap<>();
	private static final Map<UUID, Knocked> KNOCKED = new HashMap<>();
	private static final Map<UUID, Haunt> HAUNTED = new HashMap<>();
	/** Players whose soul was knocked out lately: not again before this tick. */
	private static final Map<UUID, Long> STEADY = new HashMap<>();
	/** The movement keys every player holds. */
	private static final Map<UUID, Integer> KEYS = new HashMap<>();
	/** Whose body is being hit right now: the one hit that reaches a soul. */
	private static UUID forwarding;

	private record Knocked(LivingEntity e, long until) {
	}

	private static State state(ServerPlayer p) {
		return STATES.computeIfAbsent(p.getUUID(), k -> new State(p));
	}

	static ResourceLocation id(String name) {
		return ResourceLocation.fromNamespaceAndPath("aurapoints", name);
	}

	static long now(ServerPlayer p) {
		return p.getServer() == null ? 0 : p.getServer().getTickCount();
	}

	static void say(ServerPlayer p, String text, ChatFormatting color) {
		p.displayClientMessage(Component.literal(text).withStyle(color), true);
	}

	static boolean no(ServerPlayer p, String why) {
		say(p, why, ChatFormatting.GRAY);
		return false;
	}

	/** {@code but}: hears it from their own client already. */
	static void sound(ServerLevel level, ServerPlayer but, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(but, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch * (0.97f + level.random.nextFloat() * 0.06f));
	}

	static String xyz(Vec3 v) {
		return String.format(Locale.ROOT, "%.2f,%.2f,%.2f", v.x, v.y, v.z);
	}

	static String num(double d) {
		return String.format(Locale.ROOT, "%.2f", d);
	}

	/** To everybody near {@code at}, and always to {@code p}. */
	static void tell(ServerPlayer p, ServerLevel level, Vec3 at, String text) {
		boolean self = false;
		for (ServerPlayer o : level.players()) {
			if (o != p && o.distanceToSqr(at) > SEEN * SEEN) continue;
			NetworkHandler.sendFx(o, FxPacket.SPIRIT, p.getId(), text);
			self |= o == p;
		}
		if (!self) NetworkHandler.sendFx(p, FxPacket.SPIRIT, p.getId(), text);
	}

	private static void tell(ServerPlayer p, Vec3 at, String text) {
		tell(p, p.serverLevel(), at, text);
	}

	static boolean has(ServerPlayer p, Ability a) {
		return p.getServer() != null && AuraAbilities.hasAbility(AuraState.get(p.getServer()).getOrCreate(p.getUUID()), a);
	}

	private static void modifier(LivingEntity e, Holder<Attribute> kind, ResourceLocation id, double amount, AttributeModifier.Operation how) {
		var a = e.getAttribute(kind);
		if (a == null) return;
		var had = a.getModifier(id);
		if (amount == 0) {
			if (had != null) a.removeModifier(id);
		} else if (had == null || Math.abs(had.amount() - amount) > 0.01) {
			a.addOrUpdateTransientModifier(new AttributeModifier(id, amount, how));
		}
	}

	/** What the crosshair is on, no wall in between. */
	private static LivingEntity look(ServerPlayer p, double range, Predicate<Entity> who) {
		ServerLevel level = p.serverLevel();
		Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(range));
		Vec3 wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
		var hit = ProjectileUtil.getEntityHitResult(level, p, eye, wall, new AABB(eye, wall).inflate(1.0), e -> e != p && who.test(e), 0.35f);
		return hit != null && hit.getEntity() instanceof LivingEntity e ? e : null;
	}

	static void move(ServerPlayer p, Vec3 to) {
		p.stopRiding();
		p.teleportTo(p.serverLevel(), to.x, to.y, to.z, p.getYRot(), p.getXRot());
		// (a fake player's connection moves nobody)
		if (p.position().distanceToSqr(to) > 0.01) p.moveTo(to.x, to.y, to.z, p.getYRot(), p.getXRot());
		p.setDeltaMovement(Vec3.ZERO);
	}

	// ---------------------------------------------------------------
	// What the rest of the mod asks
	// ---------------------------------------------------------------

	/** Nothing in their hands does anything: a soul, or a dead friend on the way to a lantern. */
	public static boolean noHands(Entity e) {
		return SpiritState.isSoul(e) || SpiritState.isGhost(e) && SpiritDeaths.waiting(e);
	}

	/** They go through things: no blocks, no containers, nothing picked up. */
	public static boolean hollow(Entity e) {
		return SpiritState.isSoul(e) || SpiritState.isGhost(e);
	}

	/** Which abilities don't work right now (AuraAbilities.tryActivate, Ultimates, Handhelds). */
	static boolean refuses(ServerPlayer p, Ability a) {
		if (SpiritState.isPossessing(p)) return true;
		if (SpiritState.isSoul(p)) return a != Ability.LEAVE_BODY && a != Ability.SOUL_PUNCH && a != Ability.LAST_KILL;
		if (SpiritState.isGhost(p)) return SpiritDeaths.waiting(p) || a == Ability.LEAVE_BODY || a == Ability.WILD_HUNT;
		return a == Ability.LEAVE_BODY && SpiritState.isHunting(p);
	}

	/**
	 * A key went down (NetworkHandler, before anything can wait for its release): back into the body, or out of the mob. True = that was all it meant.
	 * {@code sneak}: it is the sneak cast, so Come Here gets it.
	 */
	public static boolean pressed(ServerPlayer p, Ability a, boolean sneak) {
		State s = STATES.get(p.getUUID());
		if (s == null) return false;
		long now = now(p);
		if (s.steer != null) {
			if (now - s.steer.since > 5) end(p, s, How.HOME);
			return true;
		}
		if (s.out == null || a != Ability.LEAVE_BODY || sneak) return false;
		if (now - s.out.since > 5) end(p, s, How.HOME);
		return true;
	}

	public static void keys(ServerPlayer p, int mask) {
		if (mask == 0) KEYS.remove(p.getUUID());
		else KEYS.put(p.getUUID(), mask);
	}

	/** The left mouse button, whatever it hit: the steered mob strikes. */
	public static boolean strike(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s == null || s.steer == null) return false;
		attack(p, s.steer, now(p));
		return true;
	}

	/** MobMixin: it thinks nothing by itself this tick. */
	public static boolean mindless(Mob m) {
		if (!STEERED.isEmpty() && STEERED.containsKey(m.getUUID())) return true;
		if (KNOCKED.isEmpty() || !KNOCKED.containsKey(m.getUUID())) return false;
		m.setXxa(0);
		m.setYya(0);
		m.setZza(0);
		m.setJumping(false);
		if (m instanceof Creeper c) c.setSwellDir(-1);
		return true;
	}

	/** MobMixin: whom it really goes for. A soul is not there, its body is; a ghost is nobody; the haunted go for the false one. */
	public static LivingEntity target(Mob m, LivingEntity to) {
		if (!(to instanceof ServerPlayer p) || STATES.isEmpty() && !SpiritState.isGhost(p)) return to;
		if (SpiritState.isGhost(p)) return null;
		State s = STATES.get(p.getUUID());
		if (s == null) return to;
		Haunt h = HAUNTED.isEmpty() ? null : HAUNTED.get(m.getUUID());
		if (h != null && h.bait != null && s.haunts.contains(h)) return h.bait;
		return s.out != null ? s.out.body : to;
	}

	/** MobMixin: a raised ghost goes for nobody else than whom it was shown. */
	public static boolean refusesTarget(Mob m, LivingEntity to) {
		SpiritKill k = SpiritKill.of(m);
		return k != null && k.prey != to;
	}

	/** Nothing it does may change a block (mob griefing). */
	public static boolean tame(Entity e) {
		return e != null && (STEERED.containsKey(e.getUUID()) || SpiritKill.is(e));
	}

	/** Handhelds.enemy: the player whose body this is (null: none). */
	static ServerPlayer ownerOf(SpiritBody b) {
		return b.getServer() == null || b.owner() == null ? null : Handhelds.player(b.getServer(), b.owner());
	}

	/** The arena takes everybody: a ghost called to its match lives again (true: they may go), any other way out of the world waits. */
	public static boolean mayTravel(ServerPlayer p, boolean arena) {
		if (SpiritState.isGhost(p)) {
			if (!arena) return false;
			SpiritDeaths.spare(p);
		}
		forget(p);
		return true;
	}

	/** AuraPoints: the deaths and what is left of them (SpiritDeaths, SpiritKill). */
	public static boolean holdsBack(LivingEntity dead, DamageSource source) {
		return SpiritDeaths.holdsBack(dead, source);
	}

	public static void fought(LivingEntity victim, Entity by) {
		SpiritDeaths.fought(victim, by);
	}

	public static void login(ServerPlayer p) {
		SpiritDeaths.login(p);
	}

	/** A ghost of Last Kill: no drops, no xp. */
	public static boolean isRaised(Entity e) {
		return SpiritKill.is(e);
	}

	public static boolean isLeftover(Entity e) {
		return SpiritKill.isLeftover(e);
	}

	/** After everything that changes the damage: true = this blow does nothing any more. */
	public static boolean lethal(LivingEntity e, float damage) {
		if (damage < e.getHealth() + e.getAbsorptionAmount()) return false;
		SpiritKill k = SpiritKill.of(e);
		if (k != null) {
			k.fade();
			return true;
		}
		beforeDeath(e);
		return false;
	}

	// ---------------------------------------------------------------
	// Damage
	// ---------------------------------------------------------------

	/** AuraPoints.onIncomingDamage, first of all: what is left of the hit, below 0 = nothing happens. */
	public static float onIncoming(LivingEntity victim, DamageSource source, float amount) {
		boolean always = source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
		if (victim instanceof ServerPlayer p) {
			if (SpiritState.isGhost(p)) {
				// the void and /kill: no more waiting
				if (always) SpiritDeaths.finish(p);
				return -1;
			}
			if (SpiritState.isSoul(p) && !p.getUUID().equals(forwarding)) {
				if (always) {
					State s = STATES.get(p.getUUID());
					if (s != null) end(p, s, How.HOME);
					// out of the world: they are back with their body now
					return source.is(DamageTypes.FELL_OUT_OF_WORLD) ? -1 : amount;
				}
				// what was in their blood already stays with them
				if (source.getEntity() != null || !(source.is(DamageTypes.MAGIC) || source.is(DamageTypes.WITHER) || source.is(DamageTypes.STARVE))) return -1;
			}
		}
		Entity by = source.getEntity();
		if (by == null || always) return amount;
		if (by instanceof ServerPlayer ghost && SpiritState.isGhost(ghost)) return SpiritDeaths.ghostHit(ghost, victim, amount);
		SpiritKill hit = SpiritKill.of(victim);
		if (hit != null && by instanceof ServerPlayer o && !Handhelds.enemy(o, victim)) return -1;
		if (!KNOCKED.isEmpty() && source.getDirectEntity() == by && KNOCKED.containsKey(by.getUUID())) return -1;
		if (!STEERED.isEmpty() && STEERED.containsKey(by.getUUID()) && by.getServer() != null) {
			ServerPlayer o = Handhelds.player(by.getServer(), STEERED.get(by.getUUID()));
			if (o == null || victim == o || !Summoner.mayHarm(o, victim) || friends(o, victim)) return -1;
		}
		SpiritKill k = SpiritKill.of(by);
		if (k != null) return k.mayHarm(victim) ? amount * k.power : -1;
		return amount;
	}

	/** SpiritBody.hurt: the hit goes on to the player, once, as it is. Armour and all the rest are theirs. */
	public static boolean bodyHurt(SpiritBody body, DamageSource source, float amount) {
		ServerPlayer p = ownerOf(body);
		State s = p == null ? null : STATES.get(p.getUUID());
		if (s == null || s.out == null || s.out.body != body) {
			body.discard();
			return false;
		}
		if (source.getEntity() == p) return false;
		Out o = s.out;
		AuraAbilities.passAbilityHit(body, p);
		float had = p.getHealth() + p.getAbsorptionAmount();
		boolean landed = forward(p, () -> p.hurt(source, amount));
		// killed or knocked out: they are back in it already
		if (s.out != o) return landed;
		if (landed) {
			tell(p, o.at, "bodyhit," + xyz(o.at));
			if (had - p.getHealth() - p.getAbsorptionAmount() >= AuraConfig.SPIRIT_BODY_SNAP_DAMAGE) {
				end(p, s, How.HOME);
				say(p, "That tore you back into your body!", ChatFormatting.RED);
			}
		}
		return landed;
	}

	public static boolean bodyFell(SpiritBody body, float distance, float multiplier, DamageSource source) {
		ServerPlayer p = ownerOf(body);
		State s = p == null ? null : STATES.get(p.getUUID());
		return s != null && s.out != null && s.out.body == body && forward(p, () -> p.causeFallDamage(distance, multiplier, source));
	}

	/** Poison and the like: the body has it, so they have it. */
	public static boolean bodyAffected(SpiritBody body, MobEffectInstance effect, Entity from) {
		ServerPlayer p = ownerOf(body);
		State s = p == null ? null : STATES.get(p.getUUID());
		return s != null && s.out != null && s.out.body == body && from != p && p.addEffect(new MobEffectInstance(effect), from);
	}

	/** /kill on the body itself. */
	public static void bodyGone(SpiritBody body) {
		ServerPlayer p = ownerOf(body);
		State s = p == null ? null : STATES.get(p.getUUID());
		if (s != null && s.out != null && s.out.body == body) end(p, s, How.HOME);
	}

	private static boolean forward(ServerPlayer p, java.util.function.BooleanSupplier hit) {
		UUID before = forwarding;
		forwarding = p.getUUID();
		try {
			return hit.getAsBoolean();
		} finally {
			forwarding = before;
		}
	}

	/** About to die or to be knocked out: it happens to the body, so that is where they are. */
	public static void beforeDeath(LivingEntity e) {
		State s = e instanceof ServerPlayer ? STATES.get(e.getUUID()) : null;
		if (s != null && s.out != null) end((ServerPlayer) e, s, How.HOME);
	}

	// ---------------------------------------------------------------
	// Key 1: Leave Body, Come Here, Soul Cast
	// ---------------------------------------------------------------

	private enum How {
		/** the soul goes back to the body */
		HOME,
		/** the body comes to the soul */
		CAME,
		/** they were taken somewhere else (an arena, a teleport): there they stay */
		STAY
	}

	static boolean leaveBody(ServerPlayer p, long now, CastMode mode) {
		State had = STATES.get(p.getUUID());
		boolean out = had != null && had.out != null;
		if (mode == CastMode.SNEAK) return out ? comeHere(p, had) : no(p, "Leave your body first.");
		if (out) {
			end(p, had, How.HOME);
			AuraAbilities.markOnly = true;
			return true;
		}
		if (!AuraAbilities.checkCooldown(p, Ability.LEAVE_BODY, Ability.LEAVE_BODY.cooldownTicks(), now)) return false;
		if (mode == CastMode.CHARGED) return soulCast(p, now);
		State s = state(p);
		int ticks = Branch.is(p, Branch.POLTERGEIST) ? AuraConfig.SPIRIT_BRANCH_POLTERGEIST_BODY_TICKS : AuraConfig.SPIRIT_BODY_TICKS;
		if (!leave(p, s, now, Math.max(10, ticks))) return false;
		// the cooldown starts when they are back
		sound(s.level, p, p.position(), AuraSounds.SPIRIT_LEAVE.value(), 0.8f, 1f);
		say(p, "Press again to go back.", ChatFormatting.GRAY);
		return true;
	}

	private static boolean leave(ServerPlayer p, State s, long now, int ticks) {
		if (p.isPassenger()) return no(p, "Get off first.");
		if (p.isSpectator() || p.isSleeping() || Entanglement.isEntangled(p)) return false;
		SpiritBody body = AuraPoints.SPIRIT_BODY.get().create(s.level);
		if (body == null) return false;
		p.stopUsingItem();
		p.stopFallFlying();
		if (p.containerMenu != p.inventoryMenu) p.closeContainer();
		body.of(p.getUUID(), false);
		body.moveTo(p.getX(), p.getY(), p.getZ(), p.getYRot(), 0);
		body.setYBodyRot(p.getYRot());
		body.setYHeadRot(p.getYRot());
		body.setOnGround(p.onGround());
		body.fallDistance = p.fallDistance;
		body.setAirSupply(p.getAirSupply());
		// fire burns the body, not the soul
		body.setRemainingFireTicks(p.getRemainingFireTicks());
		p.clearFire();
		s.level.addFreshEntity(body);
		s.out = new Out(body, body.position(), now, ticks);
		SpiritState.set(p, What.SOUL, true);
		modifier(p, Attributes.MOVEMENT_SPEED, SOUL, AuraConfig.SPIRIT_BODY_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		hunters(s.level, p, p.position(), body);
		if (s.steer == null) show(p, s, now);
		return true;
	}

	/** Every mob near that is after {@code from} goes for {@code to} instead (null: loses them). */
	static void hunters(ServerLevel level, LivingEntity from, Vec3 at, LivingEntity to) {
		for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(at, at).inflate(40))) {
			var brain = m.getBrain();
			boolean memory = brain.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.VALUE_PRESENT) && brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == from;
			if (memory) {
				if (to == null) brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
				else brain.setMemory(MemoryModuleType.ATTACK_TARGET, to);
			}
			if (m.getTarget() != from && !memory) continue;
			m.setTarget(to);
			if (to == null) m.setLastHurtByMob(null);
		}
	}

	private static void show(ServerPlayer p, State s, long now) {
		Out o = s.out;
		if (s.steer != null) tell(p, o.at, "possess," + s.steer.mob.getId() + "," + Math.max(1, s.steer.until - now));
		tell(p, o.at, "out," + xyz(o.at) + "," + num(o.body.getYRot()) + ",0.00," + Math.max(1, o.until - now) + "," + o.total);
		NetworkHandler.sendFx(p, FxPacket.SPIRIT, p.getId(), "range," + num(Math.max(2, AuraConfig.SPIRIT_BODY_RANGE)));
		o.told = o.at;
	}

	private static boolean comeHere(ServerPlayer p, State s) {
		Vec3 to = p.position();
		if (!s.level.noCollision(p, p.getBoundingBox().deflate(1.0e-4)) || BlackMage.sealed(s.level, p.getBoundingBox())) return no(p, "No room for a body here.");
		if (p.isInLava() || Double.isNaN(RootCanvas.surfaceY(s.level, to, 0, 6)) && !p.isInWater()) return no(p, "Not a safe place for a body.");
		if (!Flash.sameGround(s.out.body, to)) return no(p, "Your body can't get there.");
		end(p, s, How.CAME);
		return true;
	}

	/** Back together. Also the end of steering a mob. */
	private static void end(ServerPlayer p, State s, How how) {
		Out o = s.out;
		if (s.steer != null) letGo(p, s);
		if (o == null) return;
		s.out = null;
		SpiritState.set(p, What.SOUL, false);
		modifier(p, Attributes.MOVEMENT_SPEED, SOUL, 0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		SpiritBody b = o.body;
		boolean there = p.serverLevel() == s.level;
		if (!b.isRemoved()) o.at = b.position();
		if (how == How.HOME && there) {
			Vec3 to = o.at;
			// somebody has built on that spot: as near as there is room
			if (!s.level.noCollision(p, p.getDimensions(p.getPose()).makeBoundingBox(to).deflate(1.0e-3))) to = free(p, s.level, to);
			move(p, to);
			p.fallDistance = b.fallDistance;
			p.setOnGround(b.onGround());
		} else {
			p.fallDistance = 0;
		}
		if (how != How.STAY) {
			p.setRemainingFireTicks(Math.max(0, b.getRemainingFireTicks()));
			p.setAirSupply(b.getAirSupply());
		}
		if (there && p.isAlive()) hunters(s.level, b, o.at, p);
		b.discard();
		tell(p, s.level, o.at, "in," + xyz(how == How.CAME ? p.position() : o.at) + "," + (how == How.CAME ? 1 : 0));
		if (how == How.CAME) sound(s.level, null, p.position(), AuraSounds.SPIRIT_COME_HERE.value(), 1f, 1f);
		else sound(s.level, p, o.at, AuraSounds.SPIRIT_SNAP_BACK.value(), 0.9f, 1f);
		if (!o.forMob) Casts.used(p, Ability.LEAVE_BODY, now(p), how == How.CAME ? AuraConfig.SPIRIT_COME_COOLDOWN_FACTOR : 1.0);
	}

	private static Vec3 free(ServerPlayer p, ServerLevel level, Vec3 at) {
		var dims = p.getDimensions(p.getPose());
		Vec3 centre = at.add(0, dims.height() / 2.0, 0);
		return level.findFreePosition(p, net.minecraft.world.phys.shapes.Shapes.create(AABB.ofSize(centre, 6, 6, 6)), centre, dims.width(), dims.height(), dims.width())
				.map(v -> v.add(0, -dims.height() / 2.0, 0)).orElse(p.position());
	}

	private static void tickOut(ServerPlayer p, State s, long now) {
		Out o = s.out;
		if (o.body.isRemoved() || now >= o.until) {
			end(p, s, How.HOME);
			return;
		}
		o.body.keepAlive();
		o.at = o.body.position();
		if (p.isPassenger()) p.stopRiding();
		p.setAirSupply(p.getMaxAirSupply());
		if (p.getRemainingFireTicks() > 0) p.clearFire();
		double range = Math.max(2, AuraConfig.SPIRIT_BODY_RANGE), far = p.position().distanceTo(o.at);
		if (far > range + 12) {
			// nobody walks that far in a tick: they were taken somewhere
			end(p, s, How.STAY);
			return;
		}
		if (far > range + 0.75) move(p, o.soul);
		else o.soul = p.position();
		if (now % 10 == 0) hunters(s.level, p, p.position(), o.body);
		if (now > o.since && (now - o.since) % 20 == 0 || o.told.distanceToSqr(o.at) > 0.04) show(p, s, now);
	}

	private static boolean soulCast(ServerPlayer p, long now) {
		State s = state(p);
		Vec3 from = p.getEyePosition(), way = p.getLookAngle();
		int ticks = Math.max(1, AuraConfig.SPIRIT_CAST_TICKS);
		s.flights.add(new Flight(from, way, now));
		tell(p, from, "cast," + xyz(from) + "," + xyz(way) + "," + num(AuraConfig.SPIRIT_CAST_RANGE) + "," + ticks);
		sound(s.level, null, from, AuraSounds.SPIRIT_CAST.value(), 1f, 1f);
		Casts.used(p, Ability.LEAVE_BODY, now, AuraConfig.SPIRIT_CAST_COOLDOWN_FACTOR);
		return true;
	}

	/** Whoever the soul has come past by now lights up, for the caster alone. True = it has arrived. */
	private static boolean fly(ServerPlayer p, State s, Flight f, long now) {
		int ticks = Math.max(1, AuraConfig.SPIRIT_CAST_TICKS);
		double share = Math.min(1, (now - f.born) / (double) ticks), r = Math.max(0.5, AuraConfig.SPIRIT_CAST_RADIUS);
		Vec3 path = f.way.scale(Math.max(1, AuraConfig.SPIRIT_CAST_RANGE) * share);
		StringBuilder ids = new StringBuilder();
		for (LivingEntity e : s.level.getEntitiesOfClass(LivingEntity.class, new AABB(f.from, f.from.add(path)).inflate(r + 1), e -> !f.seen.contains(e.getUUID()) && Handhelds.enemy(p, e))) {
			Vec3 to = AuraFx.chest(e).subtract(f.from);
			double t = Mth.clamp(to.dot(path) / Math.max(1.0e-6, path.lengthSqr()), 0, 1);
			if (to.distanceToSqr(path.scale(t)) > r * r) continue;
			f.seen.add(e.getUUID());
			ids.append(',').append(e.getId());
		}
		if (!ids.isEmpty()) NetworkHandler.sendFx(p, FxPacket.SPIRIT, p.getId(), "reveal," + Math.max(1, AuraConfig.SPIRIT_CAST_GLOW_TICKS) + ids);
		return share >= 1;
	}

	// ---------------------------------------------------------------
	// Key 2: Soul Punch, Possess, Haunt
	// ---------------------------------------------------------------

	static boolean soulPunch(ServerPlayer p, long now, CastMode mode) {
		if (!AuraAbilities.checkCooldown(p, Ability.SOUL_PUNCH, Ability.SOUL_PUNCH.cooldownTicks(), now)) return false;
		if (mode == CastMode.SNEAK) return possess(p, now);
		if (mode == CastMode.CHARGED) return haunt(p, now);
		LivingEntity e = look(p, Math.max(1, AuraConfig.SPIRIT_PUNCH_RANGE), x -> mayHurt(p, x));
		if (e == null) {
			if (AuraFx.ready(p, "spirit_miss", 8)) sound(p.serverLevel(), null, p.position(), AuraSounds.SPIRIT_LEAVE.value(), 0.4f, 1.3f);
			return no(p, "Nobody in reach.");
		}
		// a body somebody has left has no soul in it to knock out
		boolean empty = e instanceof SpiritBody;
		HitOrigin.mark(e, p.getEyePosition());
		Handhelds.hurt(p, e, (float) (AuraConfig.SPIRIT_PUNCH_DAMAGE * (Branch.is(p, Branch.SHEPHERD) ? Math.max(0, AuraConfig.SPIRIT_BRANCH_SHEPHERD_PUNCH) : 1)));
		int ticks = !e.isAlive() || empty || TimeScale.isBoss(e) ? 0 : knockOut(e, now);
		tell(p, e.position(), "punch," + e.getId() + "," + xyz(p.getLookAngle()) + "," + ticks);
		sound(p.serverLevel(), null, AuraFx.chest(e), AuraSounds.SPIRIT_PUNCH.value(), 1f, 1f);
		Casts.used(p, Ability.SOUL_PUNCH, now, 1.0);
		return true;
	}

	/** Limp until the soul is back; the ticks it takes, 0 = it holds on to its body. */
	private static int knockOut(LivingEntity e, long now) {
		if (e instanceof ServerPlayer v) {
			int ticks = Math.max(0, AuraConfig.SPIRIT_PUNCH_PLAYER_TICKS);
			if (ticks == 0 || now < STEADY.getOrDefault(v.getUUID(), 0L)) return 0;
			STEADY.put(v.getUUID(), now + ticks + 60);
			Stun.stun(v, ticks);
			AuraFx.later(v.getServer(), Math.max(1, ticks - 4), () -> {
				if (v.isAlive() && !v.isRemoved()) sound(v.serverLevel(), null, v.position(), AuraSounds.SPIRIT_SOUL_RETURN.value(), 0.8f, 1f);
			});
			return ticks;
		}
		int ticks = Math.max(0, AuraConfig.SPIRIT_PUNCH_MOB_TICKS);
		if (!(e instanceof Mob m) || ticks == 0 || STEERED.containsKey(e.getUUID())) return 0;
		KNOCKED.put(e.getUUID(), new Knocked(e, now + ticks));
		m.getNavigation().stop();
		m.stopUsingItem();
		return ticks;
	}

	/**
	 * Whom the moves that hurt may hit: an enemy, but never somebody of the own party, the body their soul has left, or what fights for them,
	 * whatever COMBO_PARTY_PROTECTION says. The harmless ones (Possess at a player, Haunt, Soul Cast) go by Handhelds.enemy and reach friends too.
	 */
	static boolean mayHurt(ServerPlayer p, Entity e) {
		return Handhelds.enemy(p, e) && !friends(p, e);
	}

	/** Somebody of the own party, or something of theirs. */
	static boolean friends(ServerPlayer p, Entity e) {
		SpiritKill raised = SpiritKill.of(e);
		ServerPlayer who = e instanceof ServerPlayer v ? v : e instanceof SpiritBody b ? (b.bait() ? null : ownerOf(b)) : raised != null ? raised.owner : Summoner.ownerOf(e);
		return Allies.party(p, who);
	}

	private static boolean mayPossess(ServerPlayer p, Entity e) {
		if (e instanceof ServerPlayer) return Handhelds.enemy(p, e);
		if (!(e instanceof Mob m) || !m.isAlive() || m instanceof ArenaNpc || m instanceof TrainingDummy || m.isNoAi() || m.isInvulnerable() || SpiritKill.is(m)) return false;
		if (STEERED.containsKey(m.getUUID())) return false;
		ServerPlayer lord = Summoner.ownerOf(m) != null ? Summoner.ownerOf(m) : FateCards.ownerOf(m);
		return (lord == null || lord == p) && !(m instanceof OwnableEntity pet && pet.getOwnerUUID() != null && !pet.getOwnerUUID().equals(p.getUUID()));
	}

	private static boolean possess(ServerPlayer p, long now) {
		if (SpiritState.isHunting(p) || SpiritState.isGhost(p)) return no(p, "Not now.");
		LivingEntity e = look(p, Math.max(1, AuraConfig.SPIRIT_POSSESS_RANGE), x -> mayPossess(p, x));
		if (e == null) return no(p, "Nobody there to slip into.");
		if (e instanceof ServerPlayer v) {
			int ticks = Math.max(1, AuraConfig.SPIRIT_POSSESS_PLAYER_TICKS);
			Stun.breakHolds(v);
			NetworkHandler.sendFx(v, FxPacket.SPIRIT, p.getId(), "stumble," + ticks);
			say(v, "Something is in your legs!", ChatFormatting.AQUA);
			sound(p.serverLevel(), null, v.position(), AuraSounds.SPIRIT_POSSESS_IN.value(), 0.9f, 1f);
			Casts.used(p, Ability.SOUL_PUNCH, now, AuraConfig.SPIRIT_POSSESS_COOLDOWN_FACTOR);
			return true;
		}
		Mob m = (Mob) e;
		if (TimeScale.isBoss(m) || m.getMaxHealth() > AuraConfig.SPIRIT_POSSESS_MAX_HEALTH) return no(p, "Too mighty to be steered.");
		State s = state(p);
		int ticks = Math.max(20, AuraConfig.SPIRIT_POSSESS_TICKS);
		s.steer = new Steer(m, now, now + ticks);
		if (s.out == null) {
			if (!leave(p, s, now, ticks)) {
				s.steer = null;
				return false;
			}
			s.out.forMob = true;
			sound(s.level, p, p.position(), AuraSounds.SPIRIT_LEAVE.value(), 0.5f, 1f);
		} else {
			s.out.until = Math.max(s.out.until, now + ticks);
			s.out.total = Math.max(s.out.total, (int) (s.out.until - s.out.since));
		}
		STEERED.put(m.getUUID(), p.getUUID());
		KNOCKED.remove(m.getUUID());
		SpiritState.set(p, What.POSSESSING, true);
		m.setTarget(null);
		m.getNavigation().stop();
		m.stopUsingItem();
		if (m.isPassenger()) m.stopRiding();
		Rooted.lock(p, p.position(), false);
		show(p, s, now);
		sound(s.level, null, m.position(), AuraSounds.SPIRIT_POSSESS_IN.value(), 0.9f, 1f);
		say(p, "Steer it with your keys and your view; press again to leave.", ChatFormatting.GRAY);
		Casts.used(p, Ability.SOUL_PUNCH, now, AuraConfig.SPIRIT_POSSESS_COOLDOWN_FACTOR);
		return true;
	}

	private static void letGo(ServerPlayer p, State s) {
		Steer t = s.steer;
		s.steer = null;
		Mob m = t.mob;
		STEERED.remove(m.getUUID());
		SpiritState.set(p, What.POSSESSING, false);
		Rooted.unlock(p);
		m.setXxa(0);
		m.setYya(0);
		m.setZza(0);
		m.setJumping(false);
		if (m instanceof Creeper c) c.setSwellDir(-1);
		tell(p, s.level, m.position(), "possess," + m.getId() + ",0");
		sound(s.level, null, m.position(), AuraSounds.SPIRIT_POSSESS_OUT.value(), 0.9f, 1f);
	}

	private static void tickSteer(ServerPlayer p, State s, long now) {
		Steer t = s.steer;
		Mob m = t.mob;
		if (!m.isAlive() || m.isRemoved() || m.level() != s.level || now >= t.until || m.distanceToSqr(s.out.at) > 64 * 64 || !Flash.sameGround(s.out.body, m.position())) {
			end(p, s, How.HOME);
			return;
		}
		int keys = KEYS.getOrDefault(p.getUUID(), 0);
		float yaw = p.getYRot(), pitch = Mth.clamp(p.getXRot(), -80, 80);
		m.setYRot(yaw);
		m.yBodyRot = yaw;
		m.setYHeadRot(yaw);
		m.setXRot(pitch);
		double fwd = ((keys & W) != 0 ? 1 : 0) - ((keys & S) != 0 ? 1 : 0), side = ((keys & A) != 0 ? 1 : 0) - ((keys & D) != 0 ? 1 : 0);
		double len = Math.sqrt(fwd * fwd + side * side);
		double walk = m.getAttribute(Attributes.MOVEMENT_SPEED) == null ? 0.25 : m.getAttributeValue(Attributes.MOVEMENT_SPEED);
		// (a mob's own steps are its speed times its speed; the factor is on top of its run)
		m.setSpeed((float) (walk * Math.max(0, AuraConfig.SPIRIT_POSSESS_SPEED)));
		m.setZza(len == 0 ? 0 : (float) (walk * 1.2 * fwd / len));
		m.setXxa(len == 0 ? 0 : (float) (walk * 1.2 * side / len));
		boolean flies = m.isNoGravity() || m instanceof net.minecraft.world.entity.FlyingMob;
		m.setYya(!flies ? 0 : (keys & JUMP) != 0 ? 1 : (keys & SNEAK) != 0 ? -1 : 0);
		m.setJumping((keys & JUMP) != 0 && !flies);
		m.fallDistance = Math.min(m.fallDistance, 3);
	}

	/** The mob's own attack at whoever it looks at. */
	private static void attack(ServerPlayer p, Steer t, long now) {
		Mob m = t.mob;
		if (now < t.nextHit || !m.isAlive()) return;
		if (m instanceof Creeper c) {
			t.nextHit = now + 40;
			c.setSwellDir(1);
			return;
		}
		t.nextHit = now + 20;
		m.swing(InteractionHand.MAIN_HAND);
		boolean shoots = m instanceof RangedAttackMob;
		double reach = shoots ? 20 : 2.4 + m.getBbWidth();
		Vec3 eye = m.getEyePosition(), look = p.getLookAngle();
		LivingEntity best = ((ServerLevel) m.level()).getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(reach), e -> {
			if (e == m || !Summoner.mayHarm(p, e) || friends(p, e)) return false;
			Vec3 to = AuraFx.chest(e).subtract(eye);
			double far = to.length() - e.getBbWidth() / 2;
			return far <= reach && (far < 1 || to.normalize().dot(look) > (shoots ? 0.94 : 0.5)) && m.hasLineOfSight(e);
		}).stream().min(Comparator.comparingDouble(e -> -AuraFx.chest(e).subtract(eye).normalize().dot(look) * 4 + e.distanceTo(m) * 0.2)).orElse(null);
		if (best == null) return;
		if (shoots) ((RangedAttackMob) m).performRangedAttack(best, 1f);
		else if (m.getAttribute(Attributes.ATTACK_DAMAGE) != null) m.doHurtTarget(best);
	}

	private static boolean haunt(ServerPlayer p, long now) {
		LivingEntity e = look(p, Math.max(1, AuraConfig.SPIRIT_HAUNT_RANGE), x -> Handhelds.enemy(p, x) && !(x instanceof SpiritBody));
		if (e == null) return no(p, "Nobody there to haunt.");
		if (TimeScale.isBoss(e)) return no(p, "It is not afraid of anything.");
		State s = state(p);
		int ticks = Math.max(20, AuraConfig.SPIRIT_HAUNT_TICKS);
		for (Haunt old : new ArrayList<>(s.haunts)) if (old.e == e) endHaunt(p, s, old);
		Haunt h = new Haunt(e, now + ticks);
		h.nextThrow = now + 10;
		s.haunts.add(h);
		if (e instanceof ServerPlayer v) {
			NetworkHandler.sendFx(v, FxPacket.SPIRIT, p.getId(), "haunt," + p.getId() + "," + ticks + "," + (s.level.random.nextInt() & 0xFFFFFFFFL));
		} else if (e instanceof Mob m) {
			Haunt other = HAUNTED.get(m.getUUID());
			if (other != null && other.bait != null) other.bait.discard();
			SpiritBody bait = AuraPoints.SPIRIT_BODY.get().create(s.level);
			if (bait != null) {
				bait.of(p.getUUID(), true);
				bait.setNoGravity(true);
				h.bait = bait;
				place(p, h);
				s.level.addFreshEntity(bait);
				HAUNTED.put(m.getUUID(), h);
				if (m.getAttribute(Attributes.ATTACK_DAMAGE) != null) m.setTarget(bait);
			}
		}
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_SPIRIT, BendingAnimPacket.SPIRIT_HAUNT);
		say(p, e.getDisplayName().getString() + " is haunted.", ChatFormatting.GRAY);
		Casts.used(p, Ability.SOUL_PUNCH, now, AuraConfig.SPIRIT_HAUNT_COOLDOWN_FACTOR);
		return true;
	}

	/** The false one stands on the far side of the mob, now here, now there. */
	private static void place(ServerPlayer p, Haunt h) {
		Vec3 away = h.e.position().subtract(p.position()).multiply(1, 0, 1);
		double at = (away.lengthSqr() < 0.01 ? h.e.getRandom().nextDouble() * Math.PI * 2 : Math.atan2(away.z, away.x)) + (h.e.getRandom().nextDouble() - 0.5) * 2;
		ServerLevel level = (ServerLevel) h.e.level();
		for (double far = 7; far >= 2; far--) {
			Vec3 to = h.e.position().add(Math.cos(at) * far, 0, Math.sin(at) * far);
			double y = RootCanvas.surfaceY(level, to, 1, 3);
			if (Double.isNaN(y)) continue;
			h.bait.moveTo(to.x, y, to.z);
			if (level.noCollision(h.bait)) return;
		}
		h.bait.moveTo(h.e.getX(), h.e.getY(), h.e.getZ());
	}

	private static final Item[] LOOSE = {Items.FLOWER_POT, Items.BOOK, Items.BUCKET, Items.BONE, Items.GLASS_BOTTLE, Items.BOWL, Items.CANDLE, Items.BRICK, Items.CLAY_BALL, Items.IRON_SHOVEL};
	private static final int FLIGHT = 9;

	private static boolean tick(ServerPlayer p, State s, Haunt h, long now) {
		if (now >= h.until || !h.e.isAlive() || h.e.isRemoved() || h.e.level() != s.level) return false;
		if (h.bait != null) {
			h.bait.keepAlive();
			if (now >= h.nextStep) {
				h.nextStep = now + 30;
				place(p, h);
			}
			if (h.e instanceof Mob m && m.getTarget() == p) m.setTarget(p);
		}
		if (now >= h.nextThrow && AuraConfig.SPIRIT_BRANCH_POLTERGEIST_THROW_DAMAGE > 0 && Branch.is(p, Branch.POLTERGEIST) && mayHurt(p, h.e)) {
			h.nextThrow = now + Math.max(5, AuraConfig.SPIRIT_BRANCH_POLTERGEIST_THROW_EVERY_TICKS);
			throwAt(p, s.level, h.e);
		}
		return true;
	}

	private static void throwAt(ServerPlayer p, ServerLevel level, LivingEntity e) {
		Vec3 to = AuraFx.chest(e), from = null;
		for (int i = 0; i < 8 && from == null; i++) {
			double at = level.random.nextDouble() * Math.PI * 2, far = 3 + level.random.nextDouble() * 1.5;
			Vec3 try0 = to.add(Math.cos(at) * far, level.random.nextDouble() - 0.2, Math.sin(at) * far);
			if (Flash.sees(level, p, try0, to)) from = try0;
		}
		if (from == null) from = to.add(0, 2, 0);
		Vec3 start = from;
		Item item = LOOSE[level.random.nextInt(LOOSE.length)];
		tell(p, start, "thrown," + xyz(start) + "," + e.getId() + "," + BuiltInRegistries.ITEM.getKey(item));
		sound(level, null, start, AuraSounds.SPIRIT_HAUNT_THROW.value(), 0.9f, 1f);
		AuraFx.later(p.getServer(), FLIGHT, () -> {
			if (p.isRemoved() || e.isRemoved() || e.level() != p.level() || !mayHurt(p, e)) return;
			HitOrigin.mark(e, start);
			Handhelds.hurt(p, e, AuraConfig.SPIRIT_BRANCH_POLTERGEIST_THROW_DAMAGE);
		});
	}

	private static void endHaunt(ServerPlayer p, State s, Haunt h) {
		s.haunts.remove(h);
		HAUNTED.remove(h.e.getUUID(), h);
		if (h.bait == null) return;
		if (h.e instanceof Mob m && m.getTarget() == h.bait) m.setTarget(null);
		h.bait.discard();
	}

	// ---------------------------------------------------------------
	// Key 3: Last Kill (Seance, Soul Lantern: SpiritDeaths)
	// ---------------------------------------------------------------

	static boolean lastKill(ServerPlayer p, long now, CastMode mode) {
		if (!AuraAbilities.checkCooldown(p, Ability.LAST_KILL, Ability.LAST_KILL.cooldownTicks(), now)) return false;
		if (mode == CastMode.SNEAK) return SpiritDeaths.seance(p, now);
		if (mode == CastMode.CHARGED) return SpiritDeaths.lantern(p, now);
		SpiritKill k = SpiritKill.raise(p, now);
		if (k == null) return false;
		State s = state(p);
		if (s.kill != null) s.kill.fade();
		s.kill = k;
		Casts.used(p, Ability.LAST_KILL, now, 1.0);
		return true;
	}

	/** Jump Scare (Chains.Effect.SCARE), right after the cast. */
	static void jumpScare(ServerPlayer p, double power) {
		State s = STATES.get(p.getUUID());
		if (s != null && s.kill != null) s.kill.power *= (float) (1 + Math.max(0, power));
	}

	// ---------------------------------------------------------------
	// Second Sight
	// ---------------------------------------------------------------

	public static void tickPassives(ServerPlayer p, AuraPlayerData data, long now) {
		if (data.aura != AuraType.SPIRIT || (now + p.getId()) % 10 != 0 || !AuraAbilities.hasAbility(data, Ability.SECOND_SIGHT)) return;
		double r = Math.max(0, AuraConfig.SPIRIT_SIGHT_RANGE);
		StringBuilder ids = new StringBuilder();
		for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(r),
				e -> (e.isInvisible() || e.getHealth() < e.getMaxHealth() * AuraConfig.SPIRIT_SIGHT_HEALTH) && e.distanceToSqr(p) <= r * r && Handhelds.enemy(p, e))) ids.append(',').append(e.getId());
		if (!ids.isEmpty()) NetworkHandler.sendFx(p, FxPacket.SPIRIT, p.getId(), "sight" + ids);
	}

	// ---------------------------------------------------------------
	// Wild Hunt
	// ---------------------------------------------------------------

	static boolean wildHunt(ServerPlayer p, long now) {
		if (refuses(p, Ability.WILD_HUNT)) return false;
		if (!AuraAbilities.checkCooldown(p, Ability.WILD_HUNT, Ability.WILD_HUNT.cooldownTicks(), now)) return false;
		State s = state(p);
		if (s.hunt != null) return false;
		if (p.isPassenger()) return no(p, "Get off first.");
		int ticks = Math.max(20, AuraConfig.SPIRIT_HUNT_TICKS);
		p.stopFallFlying();
		s.hunt = new Hunt(now, now + ticks, p.position());
		SpiritState.set(p, What.HUNT, true);
		gallop(p);
		modifier(p, Attributes.STEP_HEIGHT, HUNT, 0.6, AttributeModifier.Operation.ADD_VALUE);
		modifier(p, Attributes.KNOCKBACK_RESISTANCE, HUNT, 1, AttributeModifier.Operation.ADD_VALUE);
		tell(p, p.position(), "hunt," + ticks + "," + ticks + "," + num(p.getYRot()));
		sound(s.level, null, p.position(), AuraSounds.SPIRIT_HUNT_CALL.value(), 2f, 1f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ULTIMATE, Ultimates.variant(Ability.WILD_HUNT));
		NetworkHandler.sendTitle(p, Component.empty(), Component.literal("☽ " + Ability.WILD_HUNT.displayName + " ☽").withStyle(x -> x.withColor(PALE).withBold(true)), 3, 26, 8);
		AuraAbilities.markUsed(p, Ability.WILD_HUNT, now);
		return true;
	}

	/** The horse is as fast as it is, whatever else is on the rider (a walking player goes 2.16 times their speed attribute a tick). */
	private static void gallop(ServerPlayer p) {
		var a = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (a == null) return;
		var mine = a.getModifier(HUNT);
		double without = a.getValue() / (1 + (mine == null ? 0 : mine.amount()));
		// stunned or held: so is the horse
		if (without < 1.0e-3) return;
		double want = Math.max(0.05, Math.min(1.5, AuraConfig.SPIRIT_HUNT_SPEED)) / 2.16;
		modifier(p, Attributes.MOVEMENT_SPEED, HUNT, want / without - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	}

	private static void tickHunt(ServerPlayer p, State s, long now) {
		Hunt h = s.hunt;
		if (now >= h.until || p.isPassenger()) {
			endHunt(p, s);
			return;
		}
		if (p.isFallFlying()) p.stopFallFlying();
		p.fallDistance = 0;
		gallop(p);
		if (now > h.since && (now - h.since) % 20 == 0) tell(p, p.position(), "hunt," + (h.until - now) + "," + Math.max(20, AuraConfig.SPIRIT_HUNT_TICKS) + "," + num(p.getYRot()));
		Vec3 at = p.position(), went = at.subtract(h.last).multiply(1, 0, 1);
		h.last = at;
		Vec3 way = went.lengthSqr() > 1.0e-4 ? went.normalize() : Vec3.directionFromRotation(0, p.getYRot());
		// standing horses trample nobody
		if (went.lengthSqr() < 0.0025 || went.lengthSqr() > 16) return;
		double wide = Math.max(0.5, AuraConfig.SPIRIT_HUNT_WIDTH) / 2;
		// from just in front of the horse back over the riders
		Vec3 front = at.add(way.scale(1.4)), back = at.subtract(way.scale(4.5));
		for (LivingEntity e : s.level.getEntitiesOfClass(LivingEntity.class, new AABB(front, back).inflate(wide + 1, 0, wide + 1).expandTowards(0, 2.2, 0).inflate(0, 0.6, 0), e -> mayHurt(p, e))) {
			Vec3 to = e.position().subtract(back).multiply(1, 0, 1), side = new Vec3(-way.z, 0, way.x);
			double along = to.dot(way), off = to.dot(side);
			if (along < 0 || along > 5.9 + e.getBbWidth() / 2 || Math.abs(off) > wide + e.getBbWidth() / 2 || now < h.hit.getOrDefault(e.getUUID(), 0L)) continue;
			// the first one they ride down
			if (h.hit.isEmpty()) ImpactFeel.frame(p, AuraFx.chest(e), 6, PALE, 60);
			h.hit.put(e.getUUID(), now + Math.max(5, AuraConfig.SPIRIT_HUNT_HIT_EVERY_TICKS));
			HitOrigin.mark(e, at);
			Handhelds.hurt(p, e, AuraConfig.SPIRIT_HUNT_DAMAGE);
			tell(p, e.position(), "trample," + e.getId());
			sound(s.level, null, AuraFx.chest(e), AuraSounds.SPIRIT_HUNT_TRAMPLE.value(), 1f, 1f);
			if (e.isAlive() && !TimeScale.isBoss(e)) {
				double kept = 1 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), force = Math.max(0, AuraConfig.SPIRIT_HUNT_THROW) * kept;
				if (force > 0) {
					e.setDeltaMovement(side.scale(off < 0 ? -force : force).add(way.scale(force * 0.4)).add(0, 0.42 * kept, 0));
					e.hurtMarked = true;
				}
			}
		}
	}

	private static void endHunt(ServerPlayer p, State s) {
		s.hunt = null;
		SpiritState.set(p, What.HUNT, false);
		modifier(p, Attributes.MOVEMENT_SPEED, HUNT, 0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		modifier(p, Attributes.STEP_HEIGHT, HUNT, 0, AttributeModifier.Operation.ADD_VALUE);
		modifier(p, Attributes.KNOCKBACK_RESISTANCE, HUNT, 0, AttributeModifier.Operation.ADD_VALUE);
		tell(p, s.level, p.position(), "hunt,0," + Math.max(20, AuraConfig.SPIRIT_HUNT_TICKS) + "," + num(p.getYRot()));
		sound(s.level, null, p.position(), AuraSounds.SPIRIT_HUNT_END.value(), 1.5f, 1f);
		if (p.isAlive()) Earth.safeFall(p);
	}

	// ---------------------------------------------------------------
	// Every tick
	// ---------------------------------------------------------------

	public static void tickAll(MinecraftServer server) {
		long now = server.getTickCount();
		SpiritDeaths.tickAll(server, now);
		if (!KNOCKED.isEmpty()) KNOCKED.values().removeIf(k -> {
			if (k.until - now == 4 && k.e.isAlive()) sound((ServerLevel) k.e.level(), null, k.e.position(), AuraSounds.SPIRIT_SOUL_RETURN.value(), 0.8f, 1f);
			return now >= k.until || !k.e.isAlive() || k.e.isRemoved();
		});
		if (now % 200 == 0) STEADY.values().removeIf(t -> t <= now);
		if (STATES.isEmpty()) return;
		for (UUID id : new ArrayList<>(STATES.keySet())) {
			State s = STATES.get(id);
			if (s == null) continue;
			ServerPlayer p = Handhelds.player(server, id);
			try {
				AuraPlayerData data = AuraState.get(server).getOrCreate(id);
				if (p == null || p.isRemoved() || !p.isAlive() || p.serverLevel() != s.level || Duel.isIn(p) != s.duel) drop(p, id, s, How.STAY);
				else if (data.aura != AuraType.SPIRIT || data.locked || AuraAbilities.allLocked || p.isSpectator()) drop(p, id, s, How.HOME);
				else tick(p, s, now);
			} catch (Exception e) {
				AuraPoints.LOGGER.error("Spirit failed", e);
				drop(p, id, s, How.HOME);
			}
		}
	}

	private static void tick(ServerPlayer p, State s, long now) {
		if (s.out != null) tickOut(p, s, now);
		if (s.steer != null) tickSteer(p, s, now);
		if (s.hunt != null) tickHunt(p, s, now);
		if (s.kill != null && !s.kill.tick(now)) s.kill = null;
		for (Haunt h : new ArrayList<>(s.haunts)) if (!tick(p, s, h, now)) endHaunt(p, s, h);
		s.flights.removeIf(f -> fly(p, s, f, now));
		if (s.empty()) STATES.remove(p.getUUID(), s);
	}

	/** Whatever they have running ends. {@code p} may be null. */
	private static void drop(ServerPlayer p, UUID id, State s, How how) {
		STATES.remove(id, s);
		for (Haunt h : new ArrayList<>(s.haunts)) endHaunt(p, s, h);
		if (s.kill != null) s.kill.fade();
		s.kill = null;
		if (p == null) {
			if (s.steer != null) STEERED.remove(s.steer.mob.getUUID());
			if (s.out != null) s.out.body.discard();
			SpiritState.forgetServer(id);
			return;
		}
		if (s.hunt != null) endHunt(p, s);
		end(p, s, how);
	}

	/** Stunned or frozen: nobody steers anything. */
	static void breakHolds(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s != null && s.steer != null) end(p, s, How.HOME);
	}

	/** Before another world, a new round, a log out: back into the body first, so nothing remembers where the soul was. */
	public static void forget(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s != null) drop(p, p.getUUID(), s, p.serverLevel() == s.level ? How.HOME : How.STAY);
		SpiritDeaths.lanternsOut(p.getUUID());
	}

	public static void logout(ServerPlayer p) {
		forget(p);
		SpiritDeaths.logout(p);
		SpiritKill.forget(p.getUUID());
		SpiritState.forgetServer(p.getUUID());
		KEYS.remove(p.getUUID());
		STEADY.remove(p.getUUID());
	}

	/** The server stops, before it saves anybody. */
	public static void clearAll(MinecraftServer server) {
		for (UUID id : new ArrayList<>(STATES.keySet())) {
			State s = STATES.get(id);
			try {
				if (s != null) drop(Handhelds.player(server, id), id, s, How.HOME);
			} catch (Exception e) {
				AuraPoints.LOGGER.error("Spirit failed", e);
			}
		}
		SpiritDeaths.clearAll();
		SpiritKill.clearAll();
		STATES.clear();
		STEERED.clear();
		KNOCKED.clear();
		HAUNTED.clear();
		STEADY.clear();
		KEYS.clear();
		SpiritState.clearServer();
	}

	// ---------------------------------------------------------------
	// Dev test only
	// ---------------------------------------------------------------

	public static SpiritBody devBody(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		return s == null || s.out == null ? null : s.out.body;
	}

	public static float devPower(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		return s == null || s.kill == null ? 0 : s.kill.power;
	}

	/** Lanterns, ghosts, recorded mobs, remembered deaths. */
	public static int[] devCounts() {
		return SpiritDeaths.devCounts();
	}

	/** Lanterns and business may save them again. */
	public static void devFresh(ServerPlayer p) {
		SpiritDeaths.devFresh(p.getUUID());
	}

	/** No longer a ghost. */
	public static void devSpare(ServerPlayer p) {
		SpiritDeaths.spare(p);
	}

	/** Their business is settled for now: the next death is a real one. */
	public static void devSettled(ServerPlayer p) {
		SpiritDeaths.devSettled(p);
	}

	public static SpiritBody devBait(LivingEntity e) {
		Haunt h = HAUNTED.get(e.getUUID());
		return h == null ? null : h.bait;
	}

	/** Everything still held in memory, "0" when all is over. */
	public static int devLeft() {
		return STATES.size() + STEERED.size() + KNOCKED.size() + HAUNTED.size();
	}
}
