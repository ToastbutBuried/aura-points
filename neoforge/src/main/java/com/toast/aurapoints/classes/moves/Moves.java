package com.toast.aurapoints.classes.moves;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.Load;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.util.Locale;

/**
 * Bare hands, the server's side: input from the clients, guard and parry, who may do what, and every way a move can end
 * (death, logout, another dimension, a teleport, the server stopping). Fists are in {@link Strikes}, bodies in {@link Carry}.
 */
@EventBusSubscriber(modid = ClassesAddon.ID)
public final class Moves implements MovesApi.Impl {
	private Moves() {
	}

	private static final ResourceLocation GUARD = ClassesAddon.id("guard"), DOWN = ClassesAddon.id("downed");

	static {
		MovesApi.impl = new Moves();
		Net.onServer("mv", Moves::input);
	}

	// ---- who may

	/** The moves are switched on for this player, here and now. */
	static boolean active(ServerPlayer p) {
		return (ClassesAddon.hands() || ClassesAddon.awake() && ClassesAddon.heist(p)) && Fighter.on(p);
	}

	/** Able to do a move at all. */
	static boolean can(ServerPlayer p) {
		return p.isAlive() && !p.isSpectator() && !p.isPassenger() && !p.isSleeping() && !p.isFallFlying() && !Fighter.of(p).downed && !Balance.staggered(p) && !Carry.held(p);
	}

	/** Nothing in the main hand, or a place where that does not matter (the heist). */
	static boolean emptyHand(ServerPlayer p) {
		return p.getMainHandItem().isEmpty() || anyHands(p);
	}

	static boolean emptyHands(ServerPlayer p) {
		return p.getMainHandItem().isEmpty() && p.getOffhandItem().isEmpty() || anyHands(p);
	}

	static boolean anyHands(ServerPlayer p) {
		for (var h : MovesApi.HOOKS) if (h.emptyHands(p)) return true;
		return false;
	}

	// ---- input

	private static void input(ServerPlayer p, CompoundTag t) {
		String what = t.getString("a");
		if (what.equals("hello")) {
			me(p);
			return;
		}
		if (!active(p)) return;
		Fighter f = Fighter.of(p);
		switch (what) {
			case "hit" -> Strikes.click(p, Move.of(t.getInt("m")), t.contains("id") ? t.getInt("id") : -1);
			case "guard" -> guard(p, true);
			case "unguard" -> guard(p, false);
			case "grab" -> grab(p);
			case "charge" -> {
				if (Carry.holdOf(p) != null && f.chargeSince < 0) {
					f.chargeSince = p.server.getTickCount();
					state(p);
				}
			}
			case "throw" -> {
				if (Carry.holdOf(p) == null) return;
				// the client says how long it charged; it cannot have charged longer than we saw, give or take the way here
				long since = f.chargeSince < 0 ? 0 : p.server.getTickCount() - f.chargeSince + 4;
				float power = Math.min(t.getFloat("p"), since / (float) Math.max(1, AuraConfig.CARRY_CHARGE_TICKS));
				if (Carry.holdOf(p).load != null && power * AuraConfig.CARRY_CHARGE_TICKS < AuraConfig.CARRY_LOAD_HOLD_TICKS - 0.5f) Carry.shake(p);
				else Carry.toss(p, power);
			}
			case "wall" -> wallKick(p);
			default -> {
			}
		}
	}

	private static void grab(ServerPlayer p) {
		Fighter f = Fighter.of(p);
		long now = p.server.getTickCount();
		if (Carry.holdOf(p) != null) {
			Carry.drop(p, true);
			return;
		}
		boolean again = now - f.grabPressed < 5;
		f.grabPressed = now;
		if (again || !can(p) || !Carry.freeHands(p)) return;
		Carry.Pick pick = Carry.pick(p, 35, false);
		if (pick == null) {
			show(p, Move.REACH, null);
			Sounds.whoosh(p.serverLevel(), p.position().add(0, 1, 0), Move.REACH);
		} else if (pick.carried() != null) {
			show(p, Move.REACH, pick.body());
			pick.load().onHelp(p);
		} else {
			guard(p, false);
			Carry.grab(p, pick.body(), pick.load(), Carry.flightOf(pick.body()) != null);
		}
	}

	private static void wallKick(ServerPlayer p) {
		if (!MovesApi.has(p, MovesApi.Technique.WALL_KICK) || !can(p) || p.onGround() || Carry.holdOf(p) != null) return;
		Fighter f = Fighter.of(p);
		f.softFallUntil = -1;
		p.resetFallDistance();
		show(p, Move.WALL_KICK, null);
		Sounds.whoosh(p.serverLevel(), p.position(), Move.WALL_KICK);
		Carry.dust(p.serverLevel(), p.position(), 4);
	}

	// ---- guard

	static void guard(ServerPlayer p, boolean up) {
		Fighter f = Fighter.of(p);
		if (f.guard == up) return;
		if (up && (!can(p) || Carry.holdOf(p) != null || !emptyHands(p))) return;
		long now = p.server.getTickCount();
		f.guard = up;
		if (up) f.guardSince = now;
		else f.guardEnded = now;
		var speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			if (up) speed.addOrUpdateTransientModifier(new AttributeModifier(GUARD, -AuraConfig.MOVES_GUARD_SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			else speed.removeModifier(GUARD);
		}
		state(p);
	}

	private static boolean inFront(ServerPlayer p, @Nullable Vec3 from) {
		if (from == null) return false;
		Vec3 to = from.subtract(p.position()).multiply(1, 0, 1);
		return to.lengthSqr() < 1.0E-3 || to.normalize().dot(Vec3.directionFromRotation(0, p.getYRot())) > 0.2;
	}

	/** Raised just now, and not flickered up and down. The time a packet needs is on the house (up to 3 ticks). */
	private static boolean parrying(ServerPlayer p, Fighter f) {
		long up = p.server.getTickCount() - f.guardSince;
		return up <= AuraConfig.MOVES_PARRY_TICKS + Math.min(3, p.connection.latency() / 50) && f.guardSince - f.guardEnded > 8;
	}

	private static void parry(ServerPlayer p, @Nullable Entity attacker) {
		Fighter f = Fighter.of(p);
		// the next one may be parried straight away: a good guard flows on
		f.guardSince = p.server.getTickCount();
		f.guardEnded = f.guardSince - 100;
		show(p, Move.PARRY, attacker);
		Vec3 at = p.getEyePosition().add(p.getLookAngle().scale(0.8)).add(0, -0.25, 0);
		Sounds.parry(p.serverLevel(), at);
		Aura.particles(p.serverLevel(), ParticleTypes.CRIT, at.x, at.y, at.z, 14, 0.05, 0.05, 0.05, 0.5);
		Aura.particles(p.serverLevel(), ParticleTypes.ENCHANTED_HIT, at.x, at.y, at.z, 10, 0.05, 0.05, 0.05, 0.6);
		Aura.particles(p.serverLevel(), ParticleTypes.END_ROD, at.x, at.y, at.z, 4, 0.02, 0.02, 0.02, 0.09);
		if (attacker instanceof LivingEntity l && l.distanceToSqr(p) < 36) {
			if (l.getTags().contains(MovesApi.TAG_UNBEATABLE)) Balance.add(l, p, 0.5f);
			else if (l.getType().is(net.neoforged.neoforge.common.Tags.EntityTypes.BOSSES)) Strikes.shove(l, l.position().subtract(p.position()).normalize().scale(0.3));
			else Balance.stagger(l, p, l instanceof ServerPlayer ? AuraConfig.MOVES_STAGGER_PLAYER_TICKS : AuraConfig.MOVES_STAGGER_TICKS, false);
		}
		for (var h : MovesApi.HOOKS) h.onParry(p, attacker);
	}

	/** In a fist fight the loot of the last one must not land in the fist: it waits on the ground until the fight is over. */
	@SubscribeEvent
	public static void onPickup(net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent.Pre e) {
		if (!(e.getPlayer() instanceof ServerPlayer p) || !p.getMainHandItem().isEmpty()) return;
		Fighter f = Fighter.of(p);
		if (f.last == Move.NONE || p.server.getTickCount() - f.lastAt > 60) return;
		var bag = p.getInventory();
		var stack = e.getItemEntity().getItem();
		if (bag.getSlotWithRemainingSpace(stack) < 0 && bag.getFreeSlot() == bag.selected) e.setCanPickup(net.neoforged.neoforge.common.util.TriState.FALSE);
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onIncoming(LivingIncomingDamageEvent event) {
		LivingEntity e = event.getEntity();
		if (e.level().isClientSide) return;
		var source = event.getSource();
		// nobody hits while they see stars
		if (source.getDirectEntity() instanceof LivingEntity by && by != e && Balance.staggered(by)) {
			event.setCanceled(true);
			return;
		}
		if (source.is(DamageTypeTags.IS_FALL) && Carry.held(e)) event.setCanceled(true);
		if (source.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL) && Carry.held(e)) {
			event.setCanceled(true);
			return;
		}
		if (!(e instanceof ServerPlayer p)) return;
		Fighter f = Fighter.of(p);
		if (!f.guard || source.is(DamageTypeTags.BYPASSES_SHIELD) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || !inFront(p, source.getSourcePosition())) return;
		boolean direct = source.getDirectEntity() instanceof LivingEntity || source.getDirectEntity() instanceof Projectile;
		if (direct && parrying(p, f)) {
			event.setCanceled(true);
			parry(p, source.getEntity());
			return;
		}
		event.setAmount(event.getAmount() * AuraConfig.MOVES_GUARD_KEEPS);
		Sounds.block(p.serverLevel(), p.getEyePosition());
		show(p, Move.BLOCK, source.getEntity());
	}

	/** CATCH_ARROWS: while guarding, an arrow from the front ends in your hand. A click throws it back. */
	@SubscribeEvent
	public static void onImpact(ProjectileImpactEvent event) {
		if (!(event.getRayTraceResult() instanceof EntityHitResult hit) || !(hit.getEntity() instanceof ServerPlayer p) || !(event.getProjectile() instanceof AbstractArrow a)) return;
		Fighter f = Fighter.of(p);
		if (!f.guard || a.getOwner() == p || f.caughtArrows >= 3 || !MovesApi.has(p, MovesApi.Technique.CATCH_ARROWS)) return;
		if (a instanceof net.minecraft.world.entity.projectile.ThrownTrident || !inFront(p, a.position().subtract(a.getDeltaMovement()))) return;
		event.setCanceled(true);
		f.caughtArrows++;
		f.caughtAt = p.server.getTickCount();
		// somebody's own arrow stays an item
		if (a.pickup == AbstractArrow.Pickup.ALLOWED) p.getInventory().placeItemBackInInventory(a.getPickupItemStackOrigin().copy());
		a.discard();
		show(p, Move.PARRY, a.getOwner());
		Sounds.caught(p.serverLevel(), p.getEyePosition());
		for (var h : MovesApi.HOOKS) h.onParry(p, a.getOwner());
		state(p);
	}

	@SubscribeEvent
	public static void onHurt(LivingDamageEvent.Post event) {
		if (event.getEntity() instanceof ServerPlayer p && event.getNewDamage() > 0) Carry.onHurt(p, event.getNewDamage());
	}

	@SubscribeEvent
	public static void onAttack(AttackEntityEvent event) {
		// clicks from a client without the classes, too
		if (event.getEntity() instanceof ServerPlayer p && (Fighter.of(p).downed || Balance.staggered(p) || Carry.holding(p) != null)) event.setCanceled(true);
	}

	@SubscribeEvent
	public static void onFall(LivingFallEvent event) {
		if (event.getEntity() instanceof ServerPlayer p && Fighter.of(p).softFallUntil >= p.server.getTickCount()) event.setCanceled(true);
	}

	@SubscribeEvent
	public static void onJump(LivingEvent.LivingJumpEvent event) {
		if (event.getEntity() instanceof ServerPlayer p && active(p)) Carry.onJump(p);
	}

	// ---- telling the clients

	static void show(ServerPlayer p, Move m, @Nullable Entity target) {
		// whoever does something is not idle: a little idle move would hide what is in their hand
		com.toast.aurapoints.ability.IdleAnimations.markActive(p);
		CompoundTag t = new CompoundTag();
		t.putInt("id", p.getId());
		t.putInt("m", m.ordinal());
		t.putInt("t", target == null ? -1 : target.getId());
		Net.sendTracking(p, "mv", t);
	}

	private static CompoundTag stateTag(ServerPlayer p) {
		Fighter f = Fighter.of(p);
		CompoundTag t = new CompoundTag();
		t.putInt("id", p.getId());
		t.putBoolean("guard", f.guard);
		t.putBoolean("down", f.downed);
		t.putBoolean("charge", f.chargeSince >= 0);
		t.putInt("arrows", f.caughtArrows);
		return t;
	}

	/** Guard, charge, downed: to everybody around. */
	static void state(ServerPlayer p) {
		Net.sendTracking(p, "state", stateTag(p));
	}

	/** What this player's own client needs to know. */
	static void me(ServerPlayer p) {
		CompoundTag t = new CompoundTag();
		if (!ClassesAddon.awake()) {
			t.putBoolean("on", false);
			Net.send(p, "me", t);
			return;
		}
		t.putBoolean("on", active(p));
		t.putBoolean("wall", MovesApi.has(p, MovesApi.Technique.WALL_KICK));
		t.putFloat("fly", AuraConfig.MOVES_FLYING_SPEED);
		t.putInt("flycd", AuraConfig.MOVES_FLYING_COOLDOWN);
		t.putInt("axecd", AuraConfig.MOVES_AXE_COOLDOWN);
		t.putBoolean("any", anyHands(p));
		t.putBoolean("hunted", Fighter.of(p).hunted);
		t.putInt("hold", AuraConfig.CARRY_LOAD_HOLD_TICKS);
		t.putFloat("sprint", AuraConfig.CARRY_SPRINT_WEIGHT);
		Net.send(p, "me", t);
	}

	static void noise(@Nullable ServerPlayer p, Vec3 at, float loud) {
		for (var h : MovesApi.HOOKS) h.onNoise(p, at, loud);
	}

	/** Lying flat: carried, thrown or down. Set on both sides, else the own client stands up again. */
	static void pose(ServerPlayer p) {
		boolean flat = Fighter.of(p).downed || Carry.held(p);
		Pose now = p.getForcedPose();
		if (flat && now != Pose.SWIMMING) p.setForcedPose(Pose.SWIMMING);
		else if (!flat && now == Pose.SWIMMING) p.setForcedPose(null);
		CompoundTag t = new CompoundTag();
		t.putBoolean("flat", flat);
		Net.send(p, "flat", t);
	}

	// ---- every tick

	@SubscribeEvent
	public static void onTick(ServerTickEvent.Post event) {
		if (!ClassesAddon.awake()) return;
		MinecraftServer server = event.getServer();
		long now = server.getTickCount();
		Balance.tick(server);
		Strikes.tick(server);
		Carry.tick(server);
		for (ServerPlayer p : java.util.List.copyOf(server.getPlayerList().getPlayers())) {
			Fighter f = Fighter.of(p);
			if (f.guard && (!can(p) || !emptyHands(p))) guard(p, false);
			if (Carry.holding(p) != null) {
				boolean jump = jumping(p);
				if (jump && !f.jumping) Carry.tap(p);
				f.jumping = jump;
			}
			if (now % 4 == p.getId() % 4 && Net.has(p)) hint(p, f);
			boolean any = anyHands(p), hunted = now % 10 == 0 ? hunted(p) : f.hunted;
			if (Net.has(p) && (now % 100 == 0 || any != f.anyHands || hunted != f.hunted)) {
				f.anyHands = any;
				f.hunted = hunted;
				me(p);
			}
		}
	}

	/** Is a mob after them? Then the line with the keys stays. */
	private static boolean hunted(ServerPlayer p) {
		return !p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(20, 8, 20), m -> m.getTarget() == p && m.isAlive()).isEmpty();
	}

	private static Field jumping;

	private static boolean jumping(ServerPlayer p) {
		try {
			if (jumping == null) {
				jumping = LivingEntity.class.getDeclaredField("jumping");
				jumping.setAccessible(true);
			}
			return jumping.getBoolean(p);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** One line under the crosshair: what the Grab key or a click would do right now. */
	private static void hint(ServerPlayer p, Fighter f) {
		String kind = "", name = "";
		int id = -1;
		if (active(p) && can(p) && Carry.freeHands(p)) {
			LivingEntity e = Strikes.find(p);
			if (e != null && Balance.staggered(e) && Aura.enemy(p, e)) kind = "finish";
			else if (e != null && Strikes.takedownable(p, e)) kind = p.isShiftKeyDown() ? "takedown" : "sneakdown";
			if (!kind.isEmpty()) id = e.getId();
			Carry.Pick pick = Carry.pick(p, 16, true);
			if (pick != null) {
				kind = kind.isEmpty() ? pick.carried() != null ? "help" : "grab" : kind + "+grab";
				name = pick.load() == null ? pick.body().getName().getString() : pick.load().label();
				if (id < 0) id = pick.body().getId();
			}
		}
		String key = kind + "|" + id;
		if (key.equals(f.hint)) return;
		f.hint = key;
		CompoundTag t = new CompoundTag();
		t.putString("k", kind);
		t.putString("n", name);
		t.putInt("id", id);
		Net.send(p, "hint", t);
	}

	// ---- every way it can end

	/** Hit so hard, grabbed, down ...: whatever they were doing stops. */
	static void interrupt(ServerPlayer p) {
		guard(p, false);
		Fighter f = Fighter.of(p);
		f.calm();
		Carry.drop(p, false);
		state(p);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onDeath(LivingDeathEvent event) {
		LivingEntity e = event.getEntity();
		if (e.level().isClientSide) return;
		if (e instanceof ServerPlayer p) MovesApi.impl.reset(p);
		else {
			Carry.free(e);
			Balance.forget(e);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
		// before vanilla looks whom they ride: it would throw the carrier out of the world together with them
		if (!(event.getEntity() instanceof ServerPlayer p)) return;
		MovesApi.impl.reset(p);
		Strikes.forget(p);
		Fighter.forget(p);
	}

	@SubscribeEvent
	public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
		if (ClassesAddon.awake() && event.getEntity() instanceof ServerPlayer p) me(p);
	}

	@SubscribeEvent
	public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
		if (event.getEntity() instanceof ServerPlayer p) {
			MovesApi.impl.reset(p);
			me(p);
		}
	}

	@SubscribeEvent
	public static void onChanged(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (event.getEntity() instanceof ServerPlayer p) me(p);
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onTravel(EntityTravelToDimensionEvent event) {
		Entity e = event.getEntity();
		if (e.level().isClientSide) return;
		if (e instanceof ServerPlayer p) MovesApi.impl.release(p);
		else Carry.free(e);
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onTeleport(EntityTeleportEvent event) {
		if (event.getEntity().level().isClientSide) return;
		Carry.free(event.getEntity());
	}

	/** Sneaking does not get a held player out of somebody's arms (three jumps do). Everything else that takes them off may. */
	@SubscribeEvent
	public static void onMount(EntityMountEvent event) {
		if (event.getLevel().isClientSide || !event.isDismounting() || Carry.letting()) return;
		if (event.getEntityMounting() instanceof ServerPlayer o && o.isShiftKeyDown() && o.isAlive() && !o.hasDisconnected() && Carry.holding(o) != null) event.setCanceled(true);
	}

	@SubscribeEvent
	public static void onJoin(EntityJoinLevelEvent event) {
		if (event.getLevel().isClientSide) return;
		Carry.onJoin(event.getEntity());
	}

	@SubscribeEvent
	public static void onTrack(PlayerEvent.StartTracking event) {
		if (!(event.getEntity() instanceof ServerPlayer p) || !(event.getTarget() instanceof LivingEntity e)) return;
		Balance.sendTo(p, e);
		if (e instanceof ServerPlayer o) {
			// after the entity itself has arrived
			Aura.later(p.server, 1, () -> {
				if (p.hasDisconnected() || o.hasDisconnected()) return;
				Net.send(p, "state", stateTag(o));
				Carry.Hold h = Carry.holdOf(o);
				if (h != null) Carry.send(h, p);
			});
		}
	}

	@SubscribeEvent
	public static void onSave(PlayerEvent.SaveToFile event) {
		if (ClassesAddon.awake() && event.getEntity() instanceof ServerPlayer p) Carry.backUp(p.server);
	}

	@SubscribeEvent
	public static void onAboutToStart(ServerAboutToStartEvent event) {
		wipe();
	}

	@SubscribeEvent
	public static void onStarted(ServerStartedEvent event) {
		if (ClassesAddon.awake()) Carry.restore(event.getServer());
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onStopping(ServerStoppingEvent event) {
		for (ServerPlayer p : java.util.List.copyOf(event.getServer().getPlayerList().getPlayers())) MovesApi.impl.reset(p);
		Carry.clear();
		Balance.clear();
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		wipe();
	}

	private static void wipe() {
		Fighter.clear();
		Strikes.clear();
		Balance.clear();
	}

	// ---- MovesApi

	@Override
	public float balance(LivingEntity e) {
		return Balance.get(e);
	}

	@Override
	public void addBalance(LivingEntity e, @Nullable ServerPlayer by, float amount) {
		Balance.add(e, by, amount);
	}

	@Override
	public void stagger(LivingEntity e, int ticks) {
		Balance.stagger(e, null, ticks, false);
	}

	@Override
	public boolean staggered(LivingEntity e) {
		return Balance.staggered(e);
	}

	@Override
	@Nullable
	public Entity carried(ServerPlayer p) {
		Carry.Hold h = Carry.holdOf(p);
		return h == null ? null : h.body;
	}

	@Override
	@Nullable
	public Load load(ServerPlayer p) {
		Carry.Hold h = Carry.holdOf(p);
		return h == null ? null : h.load;
	}

	@Override
	public boolean held(Entity e) {
		return Carry.held(e);
	}

	@Override
	public void release(ServerPlayer p) {
		Carry.drop(p, false);
		Carry.free(p);
	}

	@Override
	public void reset(ServerPlayer p) {
		release(p);
		guard(p, false);
		Fighter f = Fighter.of(p);
		f.calm();
		if (f.downed) setDowned(p, false);
		Balance.forget(p);
		pose(p);
		state(p);
		me(p);
	}

	@Override
	public void setDowned(ServerPlayer p, boolean down) {
		Fighter f = Fighter.of(p);
		if (f.downed == down) return;
		if (down) interrupt(p);
		f.downed = down;
		var speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		var jump = p.getAttribute(Attributes.JUMP_STRENGTH);
		if (speed != null) {
			if (down) speed.addOrUpdateTransientModifier(new AttributeModifier(DOWN, -0.75, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			else speed.removeModifier(DOWN);
		}
		if (jump != null) {
			if (down) jump.addOrUpdateTransientModifier(new AttributeModifier(DOWN, -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			else jump.removeModifier(DOWN);
		}
		if (down) p.setSprinting(false);
		pose(p);
		state(p);
	}

	@Override
	public boolean hit(ServerPlayer p, LivingEntity e, MovesApi.Kind kind, float damage, float balance) {
		return Strikes.hit(p, e, kind, damage, balance);
	}

	@Override
	public void shove(LivingEntity e, Vec3 velocity) {
		Strikes.shove(e, velocity);
	}

	@Override
	public void watch(LivingEntity e, ServerPlayer by) {
		Strikes.watch(e, by);
	}

	@Override
	public void endStagger(LivingEntity e) {
		Balance.end(e);
	}

	@Override
	public LivingEntity aimed(ServerPlayer p) {
		return Strikes.find(p);
	}

	@Override
	public void trip(LivingEntity e, @Nullable ServerPlayer by, int ticks) {
		if (e.isAlive() && !e.getTags().contains(MovesApi.TAG_UNBEATABLE) && !e.getType().is(net.neoforged.neoforge.common.Tags.EntityTypes.BOSSES)) Balance.stagger(e, by, ticks, true);
	}

	@Override
	public void showMove(ServerPlayer p, Move move, @Nullable Entity target) {
		Moves.show(p, move, target);
	}

	@Override
	public boolean able(ServerPlayer p) {
		return Moves.can(p);
	}

	@Override
	public boolean downed(ServerPlayer p) {
		return Fighter.of(p).downed;
	}

	/** attack, jab, cross, heavy, kick, axe, finisher, takedown, guard, unguard, grab, throw[:0..1], slam, tap, wall. */
	@Override
	public void perform(ServerPlayer p, String input) {
		String[] a = input.toLowerCase(Locale.ROOT).split(":");
		Fighter f = Fighter.of(p);
		switch (a[0]) {
			case "attack" -> {
				f.ready = 0;
				Strikes.click(p, Move.NONE, -1);
			}
			case "jab" -> Strikes.start(p, f, Move.JAB, null);
			case "cross" -> Strikes.start(p, f, Move.CROSS, null);
			case "heavy" -> Strikes.start(p, f, Move.HEAVY, null);
			case "kick" -> {
				Strikes.start(p, f, Move.FLYING, null);
				Strikes.shove(p, Vec3.directionFromRotation(0, p.getYRot()).scale(AuraConfig.MOVES_FLYING_SPEED).add(0, 0.32, 0));
			}
			case "axe" -> Strikes.start(p, f, Move.AXE, null);
			case "finisher" -> Strikes.start(p, f, a.length > 1 ? Move.SPIN_KICK : Move.UPPERCUT, Strikes.find(p));
			case "takedown" -> Strikes.start(p, f, Move.TAKEDOWN, Strikes.find(p));
			case "guard" -> guard(p, true);
			case "unguard" -> guard(p, false);
			case "grab" -> {
				f.grabPressed = -1000;
				grab(p);
			}
			case "charge" -> {
				f.chargeSince = p.server.getTickCount();
				state(p);
			}
			case "throw" -> Carry.toss(p, a.length > 1 ? Mth.clamp(Float.parseFloat(a[1]), 0, 1) : 0.6f);
			case "slam" -> Carry.slam(p, a.length > 1 ? Float.parseFloat(a[1]) : 1);
			case "tap" -> Carry.tap(p);
			case "wall" -> wallKick(p);
			default -> ClassesAddon.LOG.warn("[classes] no move called {}", input);
		}
	}
}
