package com.toast.aurapoints.ability;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * House Rules, Fate's Ultimate. A giant Dealer rises at the far end of the table, lays down one rule for everyone in the circle
 * (the caster too, at half the price), and in the end his hand comes down on whoever broke it most. Friends only watch. Bosses take
 * the damage but are never moved. Everything seen is drawn by client/FateDealer from "rule..." texts over FxPacket.FATE.
 */
public final class FateRules {

	private FateRules() {
	}

	public enum Rule {
		LAVA("The Floor Is Lava", "Keep moving. Standing still burns.", "You stood still.", "rulelava", 0xFF7A2E),
		CHAIRS("Musical Chairs", "When the music stops, get to a chair.", "No chair for you.", "rulechairs", 0xC98BFF),
		SWAP("Everyone Swaps", "Every few seconds everyone changes places.", "", "ruleswap", 0x7BD88F),
		LIGHT("Red Light, Green Light", "Move on green. Stand still on red.", "You moved on red.", "rulelight", 0xF25C5C),
		OPPOSITE("Opposite Day", "Damage heals. The Dealer's medicine hurts.", "", "ruleopposite", 0xF08FC0),
		PUNCH("One Punch", "Your first hit is huge, the ones after it are weak.", "", "rulepunch", 0xFFD45A),
		MOON("Low Gravity", "Everyone floats. Sneak as you land, or it hurts.", "That landing hurt.", "rulemoon", 0xB9C4FF),
		SEAT("Hot Seat", "Whoever burns takes far more damage. Hit someone to pass it on.", "You held it too long.", "ruleseat", 0xFF9A3C);

		public final String title, line, broke, picture;
		public final int rgb;

		Rule(String title, String line, String broke, String picture, int rgb) {
			this.title = title;
			this.line = line;
			this.broke = broke;
			this.picture = picture;
			this.rgb = rgb;
		}
	}

	/** Ticks: the card hits the ground, the rule begins, the hand comes down after its end, the Dealer is gone after its end. */
	public static final int LAID = 30, BEGINS = 44, FALLS = 18, GONE = 42;
	/** How far behind the middle of the table he stands; ticks before it lands in which the hand no longer follows. */
	public static final double STANDS = 11;
	public static final int LOCK = 5;
	/** Musical Chairs: the tune, the time to sit down, one round. */
	private static final int TUNE = 100, SIT = 130, ROUND = 140;

	private static final class Note {
		Vec3 last;
		int still, strikes, air, reds, struck = -100;
		/** One Punch: from when on the next hit is a huge one. */
		int punch;
		boolean told;

		Note(Vec3 last) {
			this.last = last;
		}
	}

	private static final class Table {
		final ServerPlayer p;
		final ServerLevel level;
		final Vec3 at;
		final float yaw;
		final Rule rule;
		final int ticks;
		final Map<LivingEntity, Note> notes = new HashMap<>();
		final List<Vec3> chairs = new ArrayList<>();
		int age, until;
		boolean red;
		LivingEntity hot, worst;
		int hotSince;
		Vec3 falls;

		Table(ServerPlayer p, Vec3 at, Rule rule) {
			this.p = p;
			level = p.serverLevel();
			this.at = at;
			yaw = p.getYRot();
			this.rule = rule;
			ticks = rule == Rule.CHAIRS ? 2 * ROUND : AuraConfig.FATE_ULT_TICKS;
		}

		boolean on() {
			return age >= BEGINS && age < BEGINS + ticks;
		}

		boolean covers(LivingEntity e) {
			double r = AuraConfig.FATE_ULT_RADIUS;
			return e.level() == level && e.position().subtract(at).horizontalDistanceSqr() <= r * r && Math.abs(e.getY() - at.y) < r;
		}

		Note note(LivingEntity e) {
			return notes.computeIfAbsent(e, k -> new Note(e.position()));
		}
	}

	private static final Map<UUID, Table> TABLES = new HashMap<>();
	private static final Map<UUID, Rule> LAST = new HashMap<>();
	private static final ResourceLocation MOON = ResourceLocation.fromNamespaceAndPath("aurapoints", "fate_moon");
	/** A hit of the rules themselves: no rule changes it. */
	private static boolean own;

	/** The Dealer is hitting right now: that is his damage, so it never heals the caster (their own share would not count). */
	public static boolean dealing() {
		return own;
	}
	/** DEV ONLY (/auradev faterule): the next rule. */
	public static Rule devNext;

	private static void tell(Table t, String text) {
		NetworkHandler.sendFxTracking(t.p, FxPacket.FATE, t.p.getId(), text);
	}

	private static String at(Vec3 v) {
		return String.format(Locale.ROOT, "%.2f/%.2f/%.2f", v.x, v.y, v.z);
	}

	private static void puff(LivingEntity e, ParticleOptions what, int n, double speed) {
		AuraFx.particles((ServerLevel) e.level(), what, e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), n, 0.35, 0.45, 0.35, speed);
	}

	// ---------------------------------------------------------------
	// The Ultimate key
	// ---------------------------------------------------------------

	static boolean start(ServerPlayer p, long now) {
		if (TABLES.containsKey(p.getUUID())) return false;
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw)), at = FateCards.ground(p.serverLevel(), p, p.position().add(fwd.scale(4)));
		if (Math.abs(at.y - p.getY()) > 3) at = FateCards.ground(p.serverLevel(), p, p.position());
		Table t = new Table(p, at, pick(p, at));
		TABLES.put(p.getUUID(), t);
		LAST.put(p.getUUID(), t.rule);
		tell(t, String.format(Locale.ROOT, "rule,%s,%.3f,%.3f,%.3f,%.2f,%.2f,%d", t.rule.name(), at.x, at.y, at.z, t.yaw, AuraConfig.FATE_ULT_RADIUS, t.ticks));
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ULTIMATE, Ultimates.variant(Ability.HOUSE_RULES));
		AuraFx.telegraph(p, AuraType.FATE.rgb, 4);
		NetworkHandler.sendTitle(p, Component.empty(), Component.literal("✦ House Rules ✦").withStyle(s -> s.withColor(AuraType.FATE.rgb).withBold(true)), 3, 22, 6);
		Fate.sound(t.level, stand(t), AuraSounds.FATE_DEALER_RISE.value(), 2.5f, 1);
		AuraAbilities.markUsed(p, Ability.HOUSE_RULES, now);
		return true;
	}

	private static Rule pick(ServerPlayer p, Vec3 at) {
		if (devNext != null) return devNext;
		boolean alone = Handhelds.enemies(p, p.serverLevel(), at.add(0, 1, 0), AuraConfig.FATE_ULT_RADIUS).isEmpty();
		List<Rule> all = new ArrayList<>();
		for (Rule r : Rule.values()) {
			// these need company
			if (alone && (r == Rule.CHAIRS || r == Rule.SWAP || r == Rule.SEAT)) continue;
			if (r != LAST.get(p.getUUID())) all.add(r);
		}
		return all.get(p.getRandom().nextInt(all.size()));
	}

	private static Vec3 stand(Table t) {
		float yaw = t.yaw * Mth.DEG_TO_RAD;
		return t.at.add(-Mth.sin(yaw) * STANDS, 0, Mth.cos(yaw) * STANDS);
	}

	// ---------------------------------------------------------------
	// Every tick
	// ---------------------------------------------------------------

	static void tickAll() {
		if (TABLES.isEmpty()) return;
		for (Table t : List.copyOf(TABLES.values())) {
			boolean over;
			float boost = AuraFx.boost;
			AuraFx.boost = Mastery.particleBoost(t.p);
			try {
				over = tick(t);
			} catch (Exception ex) {
				AuraPoints.LOGGER.error("House Rules failed ({})", t.rule, ex);
				over = true;
			} finally {
				AuraFx.boost = boost;
			}
			if (over) end(t);
		}
	}

	private static void end(Table t) {
		if (TABLES.remove(t.p.getUUID(), t)) {
			lift(t);
			if (t.age < BEGINS + t.ticks + GONE) tell(t, "ruleend");
		}
	}

	/** Whoever the rule is for: enemies in the circle, and the caster. */
	private static List<LivingEntity> under(Table t) {
		List<LivingEntity> all = new ArrayList<>(Handhelds.enemies(t.p, t.level, t.at.add(0, 1, 0), AuraConfig.FATE_ULT_RADIUS + 2));
		all.removeIf(e -> !t.covers(e) || FateCards.isDelivered(e));
		if (t.covers(t.p) && !t.p.isSpectator()) all.add(t.p);
		return all;
	}

	private static boolean tick(Table t) {
		if (t.p.isRemoved() || !t.p.isAlive() || t.p.level() != t.level) return true;
		t.age++;
		if (t.age < LAID) {
			Vec3 s = stand(t);
			if (t.age % 2 == 0) AuraFx.particles(t.level, ParticleTypes.LARGE_SMOKE, s.x, s.y + 0.3, s.z, 14, 2.6, 0.2, 2.6, 0.03);
			return false;
		}
		if (t.age == LAID) laid(t);
		if (t.age < BEGINS) return false;
		int run = t.age - BEGINS;
		if (run < t.ticks) {
			List<LivingEntity> all = under(t);
			for (LivingEntity e : all) if (e instanceof ServerPlayer q && !t.note(e).told) announce(t, q);
			rule(t, run, all);
			return false;
		}
		if (run == t.ticks) {
			lift(t);
			collect(t);
		}
		int after = run - t.ticks;
		if (t.worst != null) {
			if (after <= FALLS - LOCK && t.worst.isAlive() && t.worst.level() == t.level) t.falls = t.worst.position();
			if (after == FALLS) crash(t);
		}
		if (after == GONE - 18) Fate.sound(t.level, stand(t), AuraSounds.FATE_DEALER_LEAVE.value(), 2.0f, 1);
		return after >= GONE;
	}

	/** The card hits the table: a thump for whoever stands on it. */
	private static void laid(Table t) {
		Fate.sound(t.level, t.at, AuraSounds.FATE_DEALER_LAY.value(), 2.5f, 1);
		AuraFx.ring(t.level, t.at.x, t.at.y + 0.2, t.at.z, 5, AuraFx.dust(t.rule.rgb, 1.8f), 64);
		AuraFx.particles(t.level, ParticleTypes.POOF, t.at.x, t.at.y + 0.2, t.at.z, 40, 3, 0.1, 3, 0.05);
		for (LivingEntity e : under(t)) {
			if (e == t.p || e.position().distanceToSqr(t.at) > 25) continue;
			hurt(t, e, AuraConfig.FATE_ULT_LAY_DAMAGE);
			if (!FateCards.boss(e)) FateCards.push(e, e.position().subtract(t.at), 0.5, 0.45);
		}
		if (t.p != null) ImpactFeel.frame(t.p, t.at.add(0, 0.5, 0), 6, t.rule.rgb, 60);
	}

	private static void announce(Table t, ServerPlayer q) {
		t.note(q).told = true;
		NetworkHandler.sendTitle(q, Component.empty(), Component.literal(t.rule.title).withStyle(s -> s.withColor(t.rule.rgb).withBold(true)), 3, 40, 10);
		Fate.say(q, t.rule.line, 0xFFFFFF);
	}

	private static void hurt(Table t, LivingEntity e, double damage) {
		own = true;
		try {
			FateCards.sting(t.p, e, damage);
		} finally {
			own = false;
		}
	}

	/** They broke the rule. */
	private static void strike(Table t, LivingEntity e, double damage, boolean loud) {
		Note n = t.note(e);
		n.strikes++;
		n.struck = t.age;
		hurt(t, e, damage);
		if (loud && AuraFx.ready(t.p, "fate_strike", 4)) Fate.sound(t.level, e.position(), AuraSounds.FATE_RULE_STRIKE.value(), 1.2f, 1);
		puff(e, ParticleTypes.ANGRY_VILLAGER, 3, 0);
		if (e instanceof ServerPlayer q && !t.rule.broke.isEmpty()) Fate.say(q, t.rule.broke, 0xE0525A);
	}

	/** Every fourth tick: did they go anywhere since the last look? */
	private static boolean moved(Note n, LivingEntity e) {
		boolean far = e.position().distanceToSqr(n.last) > 0.25 * 0.25;
		n.last = e.position();
		return far;
	}

	private static void rule(Table t, int run, List<LivingEntity> all) {
		switch (t.rule) {
			case LAVA -> {
				if (run % 5 == 0) {
					double a = t.p.getRandom().nextDouble() * Math.PI * 2, r = Math.sqrt(t.p.getRandom().nextDouble()) * AuraConfig.FATE_ULT_RADIUS;
					AuraFx.particles(t.level, ParticleTypes.LAVA, t.at.x + Math.cos(a) * r, t.at.y + 0.2, t.at.z + Math.sin(a) * r, 2, 0.4, 0, 0.4, 0);
				}
				if (run % 4 != 0) return;
				for (LivingEntity e : all) {
					Note n = t.note(e);
					n.still = moved(n, e) || run < 24 ? 0 : n.still + 4;
					if (n.still < 16 || (n.still - 16) % 12 != 0) continue;
					strike(t, e, AuraConfig.FATE_ULT_LAVA_DAMAGE, false);
					Fate.sound(t.level, e.position(), AuraSounds.FATE_RULE_LAVA.value(), 0.9f, 1);
					AuraFx.particles(t.level, ParticleTypes.FLAME, e.getX(), e.getY() + 0.1, e.getZ(), 12, 0.35, 0.1, 0.35, 0.03);
				}
			}
			case CHAIRS -> chairs(t, run % ROUND, all);
			case SWAP -> {
				if (run % 50 == 40) swap(t, all);
			}
			case LIGHT -> light(t, run, all);
			case OPPOSITE -> {
				if (run % 20 != 10) return;
				Fate.sound(t.level, t.at, AuraSounds.FATE_RULE_OPPOSITE.value(), 0.9f, 1);
				for (LivingEntity e : all) {
					strike(t, e, AuraConfig.FATE_ULT_OPPOSITE_DAMAGE, false);
					puff(e, ParticleTypes.DAMAGE_INDICATOR, 4, 0.1);
				}
			}
			case PUNCH -> {
				if (run % 8 != 0) return;
				for (LivingEntity e : all) if (t.age >= t.note(e).punch) puff(e, ParticleTypes.WAX_ON, 3, 0.5);
			}
			case MOON -> moon(t, run, all);
			case SEAT -> seat(t, all);
		}
	}

	// ---------------------------------------------------------------
	// Musical Chairs
	// ---------------------------------------------------------------

	private static void chairs(Table t, int run, List<LivingEntity> all) {
		if (run == 0) {
			t.chairs.clear();
			int n = Mth.clamp(all.size() - 1, 1, 8);
			double turn = t.p.getRandom().nextDouble() * Math.PI * 2;
			StringBuilder s = new StringBuilder("rulechairs");
			for (int i = 0; i < n; i++) {
				double a = turn + Math.PI * 2 * i / n;
				Vec3 c = FateCards.ground(t.level, t.p, t.at.add(Math.cos(a) * 5.5, 0.5, Math.sin(a) * 5.5));
				t.chairs.add(c);
				s.append(',').append(at(c));
			}
			tell(t, s.toString());
			Fate.sound(t.level, t.at.add(0, 2, 0), AuraSounds.FATE_RULE_MUSIC.value(), 2, 1);
		} else if (run < TUNE) {
			if (run % 6 == 0) for (Vec3 c : t.chairs) AuraFx.particles(t.level, ParticleTypes.NOTE, c.x, c.y + 1.9, c.z, 1, 0.3, 0.1, 0.3, 1);
		} else if (run == TUNE) {
			tell(t, "rulestop");
			Fate.sound(t.level, t.at.add(0, 2, 0), AuraSounds.FATE_RULE_MUSIC_STOP.value(), 2, 1);
			for (LivingEntity e : all) {
				if (e instanceof ServerPlayer q) Fate.say(q, "Sit down!", t.rule.rgb);
				// half of the mobs know the game
				else if (e instanceof Mob m && m.getRandom().nextBoolean()) {
					Vec3 c = t.chairs.get(m.getRandom().nextInt(t.chairs.size()));
					m.getNavigation().moveTo(c.x, c.y, c.z, 1.4);
				}
			}
		} else if (run == SIT) {
			List<LivingEntity> standing = new ArrayList<>(all);
			for (Vec3 c : t.chairs) {
				LivingEntity sits = null;
				for (LivingEntity e : standing) if (e.position().distanceToSqr(c) < 1.7 * 1.7 && (sits == null || e.distanceToSqr(c) < sits.distanceToSqr(c))) sits = e;
				if (sits == null) continue;
				standing.remove(sits);
				puff(sits, ParticleTypes.HAPPY_VILLAGER, 8, 0);
				if (sits instanceof ServerPlayer q) Fate.say(q, "Yours.", 0x7BD88F);
			}
			for (LivingEntity e : standing) strike(t, e, AuraConfig.FATE_ULT_CHAIRS_DAMAGE, true);
			t.chairs.clear();
			tell(t, "rulechairs");
		}
	}

	// ---------------------------------------------------------------
	// Everyone Swaps, Red Light Green Light
	// ---------------------------------------------------------------

	private static void swap(Table t, List<LivingEntity> all) {
		List<LivingEntity> who = new ArrayList<>(all);
		who.removeIf(FateCards::boss);
		if (who.size() < 2) return;
		java.util.Collections.shuffle(who, new java.util.Random(t.p.getRandom().nextLong()));
		List<Vec3> spots = who.stream().map(LivingEntity::position).toList();
		for (int i = 0; i < who.size(); i++) {
			LivingEntity e = who.get(i);
			Vec3 to = FateMore.fit(e, spots.get((i + 1) % who.size()));
			puff(e, ParticleTypes.REVERSE_PORTAL, 16, 0.05);
			if (to != null) FateStates.go(e, to);
			if (e != t.p) strike(t, e, AuraConfig.FATE_ULT_SWAP_DAMAGE, false);
		}
		Fate.sound(t.level, t.at, AuraSounds.FATE_RULE_SWAP.value(), 1.8f, 1);
	}

	private static void light(Table t, int run, List<LivingEntity> all) {
		if (run >= t.until) {
			boolean first = run == 0;
			t.red = !first && !t.red;
			t.until = run + (t.red ? 40 : 34 + t.p.getRandom().nextInt(24));
			tell(t, "rulelight," + (t.red ? 1 : 0));
			Fate.sound(t.level, t.at.add(0, 2, 0), (t.red ? AuraSounds.FATE_RULE_RED : AuraSounds.FATE_RULE_GREEN).value(), 2, 1);
			for (LivingEntity e : all) {
				t.note(e).reds = 0;
				if (!first && e instanceof ServerPlayer q) Fate.say(q, t.red ? "RED! Stand still." : "Green. Go!", t.red ? 0xF25C5C : 0x7BD88F);
			}
		}
		if (run % 4 != 0) return;
		boolean counts = t.red && t.until - run <= 28; // a moment to stop
		for (LivingEntity e : all) {
			Note n = t.note(e);
			if (!moved(n, e) || !counts || n.reds >= 3 || t.age - n.struck < 8) continue;
			n.reds++;
			strike(t, e, AuraConfig.FATE_ULT_LIGHT_DAMAGE, true);
		}
	}

	// ---------------------------------------------------------------
	// Low Gravity, Hot Seat
	// ---------------------------------------------------------------

	private static void moon(Table t, int run, List<LivingEntity> all) {
		if (run == 0) Fate.sound(t.level, t.at, AuraSounds.FATE_RULE_FLOAT.value(), 2, 1);
		if (run % 3 == 0) AuraFx.particles(t.level, ParticleTypes.END_ROD, t.at.x, t.at.y + 2.5, t.at.z, 3, AuraConfig.FATE_ULT_RADIUS * 0.6, 2, AuraConfig.FATE_ULT_RADIUS * 0.6, 0.01);
		for (LivingEntity e : all) {
			Note n = t.note(e);
			if (FateCards.boss(e)) {
				if (run % 60 == 30) strike(t, e, AuraConfig.FATE_ULT_MOON_DAMAGE, false);
				continue;
			}
			var gravity = e.getAttribute(Attributes.GRAVITY);
			if (gravity != null && gravity.getModifier(MOON) == null) gravity.addTransientModifier(new AttributeModifier(MOON, -0.8, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			if (run % 60 == 5 && run < t.ticks - 40 && e != t.p && e.onGround()) {
				Vec3 m = FateStates.moving(e);
				e.setDeltaMovement(m.x, 0.42, m.z);
				e.hurtMarked = true;
				n.air = 0;
			} else if (!e.onGround()) n.air++;
			else {
				if (n.air > 12 && e != t.p && !e.isShiftKeyDown()) {
					strike(t, e, AuraConfig.FATE_ULT_MOON_DAMAGE, true);
					AuraFx.ring(t.level, e.getX(), e.getY() + 0.1, e.getZ(), 1.2, ParticleTypes.POOF, 12);
				}
				n.air = 0;
			}
		}
		// out of the circle: heavy again
		for (LivingEntity e : t.notes.keySet()) if (!t.covers(e)) heavy(e);
	}

	private static void heavy(LivingEntity e) {
		var gravity = e.getAttribute(Attributes.GRAVITY);
		if (gravity == null || !gravity.removeModifier(MOON)) return;
		e.fallDistance = 0;
	}

	private static void lift(Table t) {
		if (t.rule == Rule.MOON) t.notes.keySet().forEach(FateRules::heavy);
	}

	private static void seat(Table t, List<LivingEntity> all) {
		if (t.hot != null && (!all.contains(t.hot) || !t.hot.isAlive())) t.hot = null;
		if (t.hot != null && t.age - t.hotSince >= AuraConfig.FATE_ULT_SEAT_TICKS) {
			LivingEntity was = t.hot;
			strike(t, was, AuraConfig.FATE_ULT_SEAT_DAMAGE, true);
			all.remove(was);
			if (all.isEmpty()) all.add(was);
			t.hot = null;
		}
		if (t.hot == null) {
			all.removeIf(e -> !e.isAlive());
			if (all.isEmpty()) return;
			hot(t, all.get(t.p.getRandom().nextInt(all.size())));
		}
		if (t.age % 3 == 0) puff(t.hot, ParticleTypes.FLAME, 3, 0.02);
	}

	private static void hot(Table t, LivingEntity e) {
		t.hot = e;
		t.hotSince = t.age;
		tell(t, "ruleseat," + e.getId());
		Fate.sound(t.level, e.position(), AuraSounds.FATE_RULE_HOTSEAT.value(), 1.4f, 1);
		if (e instanceof ServerPlayer q) Fate.say(q, "You are on the hot seat! Hit someone to pass it on.", t.rule.rgb);
	}

	// ---------------------------------------------------------------
	// The end: the hand
	// ---------------------------------------------------------------

	private static void collect(Table t) {
		int most = 0;
		for (var e : t.notes.entrySet()) {
			LivingEntity v = e.getKey();
			if (v == t.p || !v.isAlive() || v.level() != t.level || !Handhelds.enemy(t.p, v) || v.position().distanceToSqr(t.at) > 30 * 30 || e.getValue().strikes <= most) continue;
			most = e.getValue().strikes;
			t.worst = v;
		}
		tell(t, "rulecollect," + (t.worst == null ? -1 : t.worst.getId()));
		if (t.worst instanceof ServerPlayer q) Fate.say(q, "The house collects.", 0xFFD45A);
		Fate.say(t.p, t.worst == null ? "Nobody broke the rule. The Dealer tips his hat." : "The house collects from " + t.worst.getDisplayName().getString() + ".", 0xFFD45A);
	}

	private static void crash(Table t) {
		Vec3 at = t.falls == null ? t.at : t.falls;
		Fate.sound(t.level, at, AuraSounds.FATE_DEALER_COLLECT.value(), 2.5f, 1);
		AuraFx.particles(t.level, ParticleTypes.EXPLOSION, at.x, at.y + 0.4, at.z, 3, 1, 0.1, 1, 0);
		AuraFx.ring(t.level, at.x, at.y + 0.15, at.z, 3, ParticleTypes.POOF, 40);
		for (LivingEntity e : Handhelds.enemies(t.p, t.level, at.add(0, 0.8, 0), 3.2)) {
			hurt(t, e, AuraConfig.FATE_ULT_COLLECT_DAMAGE * (e == t.worst ? 1 : 0.5));
			if (!FateCards.boss(e)) FateCards.push(e, e.position().subtract(at), e == t.worst ? 0 : 0.7, 0.35);
		}
	}

	// ---------------------------------------------------------------
	// Hits
	// ---------------------------------------------------------------

	static boolean none() {
		return TABLES.isEmpty();
	}

	/** FateStates.onIncoming: what is left of the hit, negative = no hit at all. */
	static float onIncoming(LivingEntity victim, DamageSource source, float amount) {
		if (own || TABLES.isEmpty()) return amount;
		for (Table t : TABLES.values()) {
			if (!t.on() || !t.covers(victim) || victim != t.p && !Handhelds.enemy(t.p, victim)) continue;
			LivingEntity by = source.getEntity() instanceof LivingEntity e && e != victim && t.covers(e) && (e == t.p || Handhelds.enemy(t.p, e)) ? e : null;
			switch (t.rule) {
				case OPPOSITE -> {
					victim.heal((float) (Math.min(amount, AuraConfig.FATE_ULT_OPPOSITE_HEAL_MOST) * AuraConfig.FATE_ULT_OPPOSITE_HEAL));
					puff(victim, ParticleTypes.HEART, 2, 0);
					return -1;
				}
				case MOON -> {
					if (source.is(DamageTypeTags.IS_FALL)) return -1;
				}
				case PUNCH -> {
					if (by == null) continue;
					Note n = t.note(by);
					if (t.age >= n.punch) {
						n.punch = t.age + AuraConfig.FATE_ULT_PUNCH_TICKS;
						amount = (float) Math.min(amount * AuraConfig.FATE_ULT_PUNCH_POWER, amount + AuraConfig.FATE_ULT_PUNCH_MOST * (victim instanceof Player ? 1 : 2.25));
						if (!FateCards.boss(victim)) FateCards.push(victim, victim.position().subtract(by.position()), 1.6, 0.5);
						Fate.sound(t.level, victim.position(), AuraSounds.FATE_RULE_PUNCH.value(), 1.6f, 1);
						AuraFx.particles(t.level, ParticleTypes.EXPLOSION, victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(), 1, 0, 0, 0, 0);
					} else {
						amount *= (float) AuraConfig.FATE_ULT_PUNCH_WEAK;
						if (t.age - n.struck >= 10) {
							n.strikes++;
							n.struck = t.age;
						}
					}
				}
				case SEAT -> {
					if (victim == t.hot) amount *= (float) (victim instanceof Player ? AuraConfig.FATE_ULT_SEAT_PLAYER_POWER : AuraConfig.FATE_ULT_SEAT_POWER);
					else if (by != null && by == t.hot && t.age - t.hotSince > 8) hot(t, victim);
				}
				default -> {
				}
			}
		}
		return amount;
	}

	// ---------------------------------------------------------------
	// Cleaning up
	// ---------------------------------------------------------------

	static void forget(ServerPlayer p) {
		Table t = TABLES.get(p.getUUID());
		if (t != null) end(t);
		LAST.remove(p.getUUID());
		for (Table o : TABLES.values()) {
			o.notes.remove(p);
			if (o.hot == p) o.hot = null;
			if (o.worst == p) o.worst = null;
		}
		heavy(p);
	}

	static void clearAll() {
		for (Table t : List.copyOf(TABLES.values())) end(t);
		TABLES.clear();
		LAST.clear();
	}

	/** DEV ONLY: the rule on the table and how often each broke it. */
	public static String devState(ServerPlayer p) {
		Table t = TABLES.get(p.getUUID());
		if (t == null) return "none";
		StringBuilder s = new StringBuilder(t.rule + " " + (t.age - BEGINS) + "/" + t.ticks);
		t.notes.forEach((e, n) -> s.append(' ').append(e == p ? "me" : e.getType().toShortString()).append(':').append(n.strikes));
		if (t.rule == Rule.LIGHT) s.append(t.red ? " red" : " green");
		if (t.rule == Rule.CHAIRS) s.append(" chairs ").append(t.chairs.size());
		if (t.rule == Rule.SEAT) s.append(" hot ").append(t.hot == null ? "nobody" : t.hot == p ? "me" : t.hot.getType().toShortString());
		return s.toString();
	}

	public static List<Vec3> devChairs(ServerPlayer p) {
		Table t = TABLES.get(p.getUUID());
		return t == null ? List.of() : List.copyOf(t.chairs);
	}
}
