package com.toast.aurapoints.classes.core;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Something you can carry in your arms that is not a mob or a player: loot. The heist implements it, the moves
 * (moves/Carry) hold it over the carrier's head, throw it and let it fall. {@link #body} is what gets moved about.
 */
public interface Load {
	/** The entity that is moved (a display, or a live chicken). It may have passengers. */
	Entity body();

	/** 0 = light, 1 = a big slowdown, above 1 = a crawl. Asked every tick, so it may change (a helper lends a hand). */
	float weight();

	/** What it is called, for the line with the keys. */
	default String label() {
		return "";
	}

	default boolean canGrab(ServerPlayer p) {
		return true;
	}

	void onGrab(ServerPlayer p);

	/** Another player pressed Grab at it while it is already carried: they lend a hand, or let go again. */
	default void onHelp(ServerPlayer helper) {
	}

	default void tickCarried(ServerPlayer p) {
	}

	/** Put down gently, or dropped where the carrier was hit or went down ({@code gentle} false). */
	void onPut(@Nullable ServerPlayer p, Vec3 at, boolean gentle);

	default void onThrow(ServerPlayer p, Vec3 velocity) {
	}

	/** A thrown load came down or hit somebody. {@code catcher}: a player who caught it (it is in their arms already). */
	void onLand(@Nullable ServerPlayer thrower, Vec3 at, @Nullable LivingEntity hit, @Nullable ServerPlayer catcher, double speed);
}
