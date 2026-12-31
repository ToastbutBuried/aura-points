package com.toast.aurapoints.classes.moves;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Balance: hits and parries fill it, full = staggered for a moment. Nothing of it is ever written to the entity's own saved
 * data (the stop is an unsaved attribute modifier), so a mob saved while staggered is a normal mob when it loads again.
 */
final class Balance {
	private Balance() {
	}

	private static final class Bal {
		final LivingEntity e;
		float value;
		long lastHit, staggerUntil = -1, restUntil = -1;
		boolean prone;
		@Nullable
		UUID by;

		Bal(LivingEntity e) {
			this.e = e;
		}
	}

	private static final Map<UUID, Bal> ALL = new HashMap<>();
	private static final ResourceLocation STOP = ClassesAddon.id("stagger");
	private static long now;

	static float get(LivingEntity e) {
		Bal b = ALL.get(e.getUUID());
		return b == null ? 0 : b.staggerUntil > now ? 1 : b.value;
	}

	static boolean staggered(LivingEntity e) {
		Bal b = ALL.get(e.getUUID());
		return b != null && b.staggerUntil > now;
	}

	private static Bal of(LivingEntity e) {
		Bal b = ALL.get(e.getUUID());
		if (b == null || b.e != e) ALL.put(e.getUUID(), b = new Bal(e));
		return b;
	}

	static void add(LivingEntity e, @Nullable ServerPlayer by, float amount) {
		if (!e.isAlive() || amount <= 0) return;
		boolean unbeatable = e.getTags().contains(MovesApi.TAG_UNBEATABLE);
		// real bosses keep their feet
		if (!unbeatable && e.getType().is(Tags.EntityTypes.BOSSES)) return;
		Bal b = of(e);
		if (by != null) b.by = by.getUUID();
		b.lastHit = now;
		if (b.staggerUntil > now) return;
		float size = net.minecraft.util.Mth.clamp((float) Math.sqrt(20 / Math.max(1f, e.getMaxHealth())), 0.35f, 1.3f);
		if (b.restUntil > now) size *= 0.35f;
		b.value = Math.min(1, b.value + amount * size);
		if (b.value >= 1) stagger(e, by, e instanceof ServerPlayer ? AuraConfig.MOVES_STAGGER_PLAYER_TICKS : AuraConfig.MOVES_STAGGER_TICKS, false);
		else send(b, by);
	}

	static void stagger(LivingEntity e, @Nullable ServerPlayer by, int ticks, boolean prone) {
		if (!e.isAlive() || ticks <= 0) return;
		Bal b = of(e);
		boolean fresh = b.staggerUntil <= now;
		b.staggerUntil = Math.max(b.staggerUntil, now + ticks);
		b.lastHit = now;
		b.value = 0;
		b.prone = prone;
		if (by != null) b.by = by.getUUID();
		var speed = e.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.addOrUpdateTransientModifier(new AttributeModifier(STOP, e instanceof ServerPlayer ? -0.7 : -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		if (e instanceof ServerPlayer p) Moves.interrupt(p);
		if (fresh) {
			if (!prone && e.level() instanceof ServerLevel l) Sounds.stagger(l, e.position());
			for (var h : MovesApi.HOOKS) h.onStagger(e, by);
		}
		send(b, by);
	}

	static void end(LivingEntity e) {
		Bal b = ALL.get(e.getUUID());
		if (b == null || b.staggerUntil <= now) return;
		b.staggerUntil = now;
		over(b);
	}

	private static void over(Bal b) {
		b.staggerUntil = -1;
		b.restUntil = now + AuraConfig.MOVES_STAGGER_REST_TICKS;
		b.prone = false;
		var speed = b.e.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.removeModifier(STOP);
		send(b, null);
	}

	static void forget(LivingEntity e) {
		Bal b = ALL.remove(e.getUUID());
		if (b == null) return;
		var speed = e.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.removeModifier(STOP);
		b.value = 0;
		b.staggerUntil = -1;
		send(b, null);
	}

	static void tick(MinecraftServer server) {
		now = server.getTickCount();
		if (ALL.isEmpty()) return;
		for (Bal b : new ArrayList<>(ALL.values())) {
			LivingEntity e = b.e;
			if (e.isRemoved() || !e.isAlive()) {
				ALL.remove(e.getUUID());
				continue;
			}
			if (b.staggerUntil > now) {
				if (e instanceof Mob m && !Carry.held(m)) {
					m.getNavigation().stop();
					m.setSprinting(false);
					if (m.isUsingItem()) m.stopUsingItem();
					if (m instanceof Creeper c) c.setSwellDir(-1);
				}
				// little stars going round the head
				if (now % 3 == 0 && e.level() instanceof ServerLevel l) {
					double a = now * 0.42;
					double r = 0.25 + e.getBbWidth() * 0.45, y = b.prone ? 0.7 : e.getBbHeight() + 0.25;
					for (int i = 0; i < 2; i++) {
						double w = a + Math.PI * i;
						Aura.particles(l, ParticleTypes.CRIT, e.getX() + Math.cos(w) * r, e.getY() + y, e.getZ() + Math.sin(w) * r, 1, 0, 0, 0, 0);
					}
				}
			} else if (b.staggerUntil > 0) {
				over(b);
			} else if (now - b.lastHit > 60) {
				b.value -= AuraConfig.MOVES_BALANCE_DECAY / 20f;
				if (b.value <= 0 && b.restUntil <= now) ALL.remove(e.getUUID());
			}
		}
	}

	static void clear() {
		for (Bal b : new ArrayList<>(ALL.values())) {
			var speed = b.e.getAttribute(Attributes.MOVEMENT_SPEED);
			if (speed != null) speed.removeModifier(STOP);
		}
		ALL.clear();
	}

	/** The one who fights sees the bar; a stagger is seen by everybody around. */
	private static void send(Bal b, @Nullable ServerPlayer by) {
		CompoundTag t = tag(b);
		if (b.staggerUntil > now || by == null) Net.sendTracking(b.e, "bal", t);
		else Net.send(by, "bal", t);
	}

	private static CompoundTag tag(Bal b) {
		CompoundTag t = new CompoundTag();
		t.putInt("id", b.e.getId());
		t.putFloat("v", Math.max(0, b.value));
		t.putInt("st", (int) Math.max(0, b.staggerUntil - now));
		t.putBoolean("prone", b.prone);
		return t;
	}

	static void sendTo(ServerPlayer p, LivingEntity e) {
		Bal b = ALL.get(e.getUUID());
		if (b != null && b.staggerUntil > now) Net.send(p, "bal", tag(b));
	}
}
