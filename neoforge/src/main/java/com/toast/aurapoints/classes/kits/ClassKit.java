package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.core.MovesApi;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.List;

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
