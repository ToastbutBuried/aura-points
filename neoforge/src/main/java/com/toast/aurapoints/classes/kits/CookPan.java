package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.moves.Move;
import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Fireball;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownEgg;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The cook's pan: an empty bowl in the main hand, which is never touched. Held up it knocks projectiles to the ground (only the
 * Duelist sends them back), fresh from the fire it burns, and on somebody who is staggered it rings like a bell.
 */
@EventBusSubscriber(modid = ClassesAddon.ID)
final class CookPan {
	private final Cook cook;
	private long upUntil = -1, ready, hotUntil = -1, clanged = -1;
	/** The finisher on its way down, and whom it is for. */
	private long hitAt = -1;
	@Nullable
	private LivingEntity target, dizzy;
	private long dizzyUntil = -1;

	CookPan(Cook cook) {
		this.cook = cook;
	}

	static int upTicks() {
		return Math.max(1, AuraConfig.COOK_PAN_UP_TICKS);
	}

	static int restTicks() {
		return Math.max(0, AuraConfig.COOK_PAN_REST_TICKS);
	}

	boolean held() {
		return cook.player.getMainHandItem().is(Items.BOWL);
	}

	private boolean usable() {
		return held() && MovesApi.impl.able(cook.player) && MovesApi.impl.carried(cook.player) == null;
	}

	private void play(Vec3 at, SoundEvent s, float volume, float pitch) {
		cook.player.serverLevel().playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch * (0.97f + cook.player.getRandom().nextFloat() * 0.06f));
	}

	void tick() {
		if (hitAt >= 0 && cook.now() >= hitAt) land();
		if (hot() && cook.now() % 40 == 0) sendHot();
		if (dizzy == null) return;
		if (cook.now() >= dizzyUntil || !dizzy.isAlive() || dizzy.isRemoved()) dizzy = null;
		else if (cook.now() % 3 == 0 && dizzy.level() instanceof ServerLevel l) {
			// golden stars round the head
			double a = cook.now() * 0.4, r = 0.25 + dizzy.getBbWidth() * 0.45;
			for (int i = 0; i < 3; i++) {
				double w = a + Math.PI * 2 / 3 * i;
				Aura.particles(l, ParticleTypes.WAX_ON, dizzy.getX() + Math.cos(w) * r, dizzy.getY() + dizzy.getBbHeight() + 0.25, dizzy.getZ() + Math.sin(w) * r, 1, 0, 0, 0, 0);
			}
		}
	}

	void stop() {
		upUntil = hitAt = -1;
		target = dizzy = null;
		if (!hot()) return;
		hotUntil = -1;
		sendHot();
	}

	@Override
	public String toString() {
		return "pan " + (hot() ? "hot" : "cold") + (cook.now() <= upUntil ? " up" : "") + (finishing() ? " finishing" : "");
	}

	// ---- held up

	void up() {
		if (!usable() || finishing() || cook.now() < ready - 2) return;
		// the way of the packet is on the house, up to 3 ticks
		upUntil = cook.now() + upTicks() + Math.min(3, cook.player.connection.latency() / 50);
		ready = cook.now() + upTicks() + restTicks();
		MovesApi.impl.showMove(cook.player, Move.PAN_UP, null);
		play(cook.player.getEyePosition(), SoundEvents.ARMOR_EQUIP_IRON.value(), 0.5f, 1.5f);
	}

	void lower() {
		upUntil = -1;
	}

	private boolean stops(Projectile a) {
		if (cook.now() > upUntil || !usable() || !blockable(a)) return false;
		Vec3 from = a.getDeltaMovement().multiply(-1, 0, -1);
		// straight down on the head: there is no pan
		return from.lengthSqr() > 1.0E-4 && from.normalize().dot(Vec3.directionFromRotation(0, cook.player.getYRot())) >= 0;
	}

	/** What a shield would stop. No potions, no pearls, nothing that goes through shields. */
	private static boolean blockable(Projectile a) {
		return a instanceof AbstractArrow arrow ? arrow.getPierceLevel() == 0
				: a instanceof Fireball || a instanceof WitherSkull || a instanceof ShulkerBullet || a instanceof LlamaSpit || a instanceof Snowball || a instanceof ThrownEgg || a instanceof FireworkRocketEntity;
	}

	/** Arrows that were knocked down, until when they hurt nobody (long on the ground by then). */
	private static final Map<UUID, Long> FALLEN = new HashMap<>();

	/** Here and not at the damage: a hit that is refused there makes vanilla turn the arrow round. Before the Duelist: what falls is no arrow to parry. */
	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onImpact(ProjectileImpactEvent event) {
		Projectile a = event.getProjectile();
		if (a.level().isClientSide || !(event.getRayTraceResult() instanceof EntityHitResult hit)) return;
		if (FALLEN.containsKey(a.getUUID())) {
			event.setCanceled(true);
			return;
		}
		if (!(hit.getEntity() instanceof ServerPlayer p) || a.getOwner() == p) return;
		Cook k = Classes.kit(p, Cook.class);
		if (k == null || !k.pan().stops(a)) return;
		event.setCanceled(true);
		k.pan().clang(a);
	}

	private void clang(Projectile a) {
		ServerPlayer p = cook.player;
		Vec3 from = a.position(), v = a.getDeltaMovement();
		// at the pan, not behind it
		AABB body = p.getBoundingBox().inflate(0.45, 0, 0.45);
		Vec3 at = body.contains(from) ? from : body.clip(from, from.add(v)).orElse(from);
		if (a instanceof AbstractArrow arrow) drop(arrow, at, v);
		else {
			// nothing of these could lie on the ground
			Aura.particles(p.serverLevel(), ParticleTypes.POOF, at.x, at.y, at.z, 8, 0.1, 0.1, 0.1, 0.04);
			a.discard();
		}
		// a whole volley is one clang
		if (clanged == cook.now()) return;
		clanged = cook.now();
		MovesApi.impl.showMove(p, Move.PAN_CLANG, a.getOwner());
		play(at, SoundEvents.BELL_BLOCK, 1, 1.7f);
		play(at, SoundEvents.ANVIL_LAND, 0.35f, 1.7f);
		play(at, SoundEvents.SHIELD_BLOCK, 0.5f, 1.4f);
		Aura.particles(p.serverLevel(), ParticleTypes.CRIT, at.x, at.y, at.z, 12, 0.05, 0.05, 0.05, 0.5);
		if (hot()) Aura.particles(p.serverLevel(), ParticleTypes.LAVA, at.x, at.y, at.z, 2, 0.05, 0.05, 0.05, 0);
	}

	/** Off the pan and down. Whose arrow it is and who may pick it up stays as it was. */
	private void drop(AbstractArrow a, Vec3 at, Vec3 v) {
		long now = cook.now();
		FALLEN.values().removeIf(t -> t < now);
		FALLEN.put(a.getUUID(), now + 600);
		Vec3 back = v.multiply(-1, 0, -1).normalize();
		double side = (cook.player.getRandom().nextDouble() - 0.5) * 0.16;
		Vec3 fall = back.scale(0.1).add(-back.z * side, 0.14, back.x * side);
		a.setPos(at);
		a.setDeltaMovement(fall);
		a.setCritArrow(false);
		a.clearFire();
		a.hasImpulse = true;
		CompoundTag t = new CompoundTag();
		t.putInt("id", a.getId());
		t.putDouble("x", at.x);
		t.putDouble("y", at.y);
		t.putDouble("z", at.z);
		t.putDouble("vx", fall.x);
		t.putDouble("vy", fall.y);
		t.putDouble("vz", fall.z);
		Net.sendTracking(cook.player, "cookdrop", t);
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		FALLEN.clear();
	}

	// ---- hot from the fire

	void heat() {
		hotUntil = cook.now() + Math.max(0, AuraConfig.COOK_PAN_HOT_TICKS);
		sendHot();
	}

	boolean hot() {
		return cook.now() < hotUntil;
	}

	/** To everybody around, again and again: whoever comes along later sees the smoke too. */
	private void sendHot() {
		CompoundTag t = new CompoundTag();
		t.putInt("id", cook.player.getId());
		t.putInt("t", (int) Math.max(0, hotUntil - cook.now()));
		Net.sendTracking(cook.player, "cookhot", t);
	}

	void burn(LivingEntity e) {
		int ticks = AuraConfig.COOK_PAN_FIRE_TICKS;
		if (!hot() || ticks <= 0 || !e.isAlive() || e.fireImmune() || e.getTags().contains(MovesApi.TAG_UNBEATABLE)) return;
		if (e.getRemainingFireTicks() < ticks) e.igniteForTicks(ticks);
		Vec3 at = new Vec3(e.getX(), e.getY() + e.getBbHeight(), e.getZ());
		play(at, SoundEvents.FIRE_EXTINGUISH, 0.35f, 1.5f);
		Aura.particles(cook.player.serverLevel(), ParticleTypes.FLAME, at.x, at.y, at.z, 8, 0.15, 0.1, 0.15, 0.04);
	}

	// ---- the finisher

	boolean finishing() {
		return hitAt >= 0;
	}

	void finish(LivingEntity e) {
		ServerPlayer p = cook.player;
		lower();
		target = e;
		hitAt = cook.now() + Move.FINISH_PAN.contact;
		MovesApi.impl.showMove(p, Move.FINISH_PAN, e);
		p.resetAttackStrengthTicker();
		p.swing(InteractionHand.MAIN_HAND, false);
		play(p.getEyePosition(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.7f, 0.6f);
	}

	private void land() {
		LivingEntity e = target;
		hitAt = -1;
		target = null;
		if (e == null || !usable() || !cook.finisherHit(e)) return;
		Vec3 top = new Vec3(e.getX(), e.getY() + e.getBbHeight(), e.getZ());
		play(top, SoundEvents.BELL_BLOCK, 1.6f, 0.75f);
		play(top, SoundEvents.ANVIL_LAND, 0.4f, 0.9f);
		play(top, SoundEvents.BAMBOO_WOOD_HIT, 1, 0.5f);
		burn(e);
		if (!e.isAlive()) return;
		boolean boss = Aura.boss(e);
		int ticks = Math.max(0, AuraConfig.COOK_FINISH_DIZZY_TICKS) / (boss ? 3 : 1);
		if (ticks == 0) return;
		dizzy = e;
		dizzyUntil = cook.now() + ticks;
		if (Cook.better(e, MobEffects.MOVEMENT_SLOWDOWN, ticks, boss ? 0 : 1)) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, boss ? 0 : 1), cook.player);
		if (e instanceof Player && Cook.better(e, MobEffects.CONFUSION, ticks, 0)) e.addEffect(new MobEffectInstance(MobEffects.CONFUSION, ticks, 0), cook.player);
	}
}
