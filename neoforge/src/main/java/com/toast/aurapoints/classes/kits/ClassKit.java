package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * One player's class at work, server side. A fresh one is made whenever the class starts to count and thrown away when it
 * stops (another class, death, logout, another dimension, a teleport into an arena, server stop), so state lives in plain fields.
 * {@link #stop} must undo EVERYTHING that outlives the object: attribute modifiers, display entities, tags on others.
 */
public abstract class ClassKit {
	/** Set right after the constructor. Never kept anywhere else: a respawn makes a new player object (and a new kit). */
	protected ServerPlayer player;

	protected void start() {
	}

	protected void stop() {
	}

	/** Every server tick while the class counts. */
	protected void tick() {
	}

	/** The player's client pressed something ({@code ClientKit.send}). Never trust it: check range, state and time here. */
	protected void input(String action, CompoundTag data) {
	}

	/** 0..1 for the bar on the HUD, below 0 = no bar. */
	protected float resource() {
		return -1;
	}

	/** Something hits this player. Runs before armour, after the bare hands' guard (a parried hit does not get here). */
	protected void incoming(LivingIncomingDamageEvent event) {
	}

	/** This player hits somebody, with anything (weapon, arrow, aura, class). */
	protected void outgoing(LivingEntity target, LivingIncomingDamageEvent event) {
	}

	/** A hit made through {@link MovesApi.Impl#hit} landed (fists and class hits). */
	protected void landed(LivingEntity target, MovesApi.Kind kind) {
	}

	protected void killed(LivingEntity target, LivingDeathEvent event) {
	}

	protected void fall(LivingFallEvent event) {
	}

	/** Could this class finish a staggered enemy right now (the right thing in the hand, nothing else going on)? Also decides about the hint on the HUD. */
	protected boolean canFinish(LivingEntity e) {
		return false;
	}

	/** This class's finisher on a staggered enemy: show the move, and at its contact call {@link #finisherHit}. Only called after {@link #canFinish}. */
	protected void finish(LivingEntity e) {
	}

	/**
	 * Any click of this player on somebody. True = it became the finisher and nothing else may happen. Clicks on an enemy in
	 * vanilla's reach come here by themselves; a kit that takes clicks on the client calls it first in its own input.
	 */
	protected final boolean tryFinish(@Nullable LivingEntity e) {
		if (e == null || now() < finishReady || finished(e) || !e.isAlive() || !MovesApi.impl.staggered(e) || !Aura.enemy(player, e) || !MovesApi.impl.able(player)
				|| MovesApi.impl.carried(player) != null || player.distanceToSqr(e) > 36 || !player.hasLineOfSight(e) || !canFinish(e)) return false;
		finishReady = now() + 10;
		lastFinished = e.getUUID();
		againAt = now() + AuraConfig.CLASSES_FINISHER_AGAIN_TICKS;
		finish(e);
		return true;
	}

	private long finishReady, againAt;
	private UUID lastFinished;

	/** This player finished them a moment ago. */
	final boolean finished(LivingEntity e) {
		return now() < againAt && e.getUUID().equals(lastFinished);
	}

	/** The finisher lands: the stagger is used up, the same damage for every class, a crack everybody hears. Pushes and extras are the kit's own. False = it missed. */
	protected final boolean finisherHit(LivingEntity e) {
		if (!e.isAlive() || e.level() != player.level() || player.distanceToSqr(e) > 49) return false;
		MovesApi.impl.endStagger(e);
		if (!MovesApi.impl.hit(player, e, MovesApi.Kind.CLASS, AuraConfig.CLASSES_FINISHER_DAMAGE, 0)) return false;
		Vec3 c = e.getBoundingBox().getCenter();
		player.serverLevel().playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1, 0.7f);
		Aura.particles(player.serverLevel(), ParticleTypes.CRIT, c.x, c.y, c.z, 18, 0.15, 0.2, 0.15, 0.7);
		return true;
	}

	/** Lines "keys|what it does|level" for the /class menu, in the order to learn them. */
	public abstract List<String> moves();

	/** For the dev command: does an action as if the client had sent it. */
	protected void perform(String action) {
		input(action, new CompoundTag());
	}

	/** One line for tests: what this kit remembers right now. */
	protected String state() {
		return "";
	}

	protected final int level() {
		return Classes.level(player);
	}

	protected final long now() {
		return player.server.getTickCount();
	}

	protected final void feat(String id, int amount) {
		Classes.feat(player, id, amount);
	}
}
