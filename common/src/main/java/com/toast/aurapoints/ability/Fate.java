package com.toast.aurapoints.ability;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.FateCards.Card;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Fate, the card aura: a card out of thin air (Draw), then it is thrown at someone, played on yourself (sneak) or slammed down
 * for everyone around (hold). What a card does lives in {@link FateCards}; here are the deck, the hand and the flight.
 * Loaded Dice: the deck knows how the dealer is doing. Bad Hand: a card that turns against them makes the next one stronger.
 * Everything seen is drawn by the clients (client/FateFx).
 */
public final class Fate {

	private Fate() {
	}

	private static final class Hand {
		final Card card;
		final long drawn;
		final double power;
		/** Turn Over: its other side faces out. */
		boolean turned;

		Hand(Card card, long drawn, double power) {
			this.card = card;
			this.drawn = drawn;
			this.power = power;
		}
	}

	/** A thrown card on its way. */
	private static final class Flight {
		final ServerPlayer p;
		final ServerLevel level;
		final Vec3 dir;
		final Hand hand;
		/** Raise went wrong: it comes back at the dealer. */
		final boolean back;
		/** Ace Up the Sleeve: the card behind the card. */
		final boolean second;
		Vec3 at;
		double left;

		Flight(ServerPlayer p, Vec3 at, Vec3 dir, Hand hand, boolean back, boolean second) {
			this.back = back;
			this.second = second;
			this.p = p;
			level = p.serverLevel();
			this.at = at;
			this.dir = dir;
			this.hand = hand;
			left = AuraConfig.FATE_DRAW_RANGE;
		}
	}

	private static final Map<UUID, Hand> HANDS = new HashMap<>();
	private static final Map<UUID, Card> LAST = new HashMap<>();
	/** Bad Hand: how many cards turned against them since the last draw. */
	private static final Map<UUID, Integer> LUCK = new HashMap<>();
	private static final List<Flight> FLIGHTS = new ArrayList<>();
	/** Up the Sleeve: the card put away. */
	private static final Map<UUID, Hand> SLEEVES = new HashMap<>();
	/** Encore: the last card used. */
	private static final Map<UUID, Card> USED = new HashMap<>();
	/** Borrowed Talent, played: the next press of the key is this. */
	private static final Map<UUID, Ability> LENT = new HashMap<>();
	private static final java.util.Set<UUID> RAISED = new java.util.HashSet<>();
	private static final Map<UUID, Long> MARKED = new HashMap<>();

	/** Ace Up the Sleeve (chain): the throw to come that brings a second card, until when and how strong. */
	private record Ace(long until, double power) {
	}

	private static final Map<UUID, Ace> ACES = new HashMap<>();
	/** The last throw and its tick: the chain is told only after the press. */
	private record Tossed(Flight flight, long tick) {
	}

	private static final Map<UUID, Tossed> TOSSED = new HashMap<>();

	/** Cards to choose from (Marked Deck, Blank): the client scrolls through them (AbilityKeyPacket.FATE_PICK), the key takes one. */
	private static final class Choice {
		final List<Card> cards;
		final long until;
		int at;

		Choice(List<Card> cards, long until) {
			this.cards = cards;
			this.until = until;
		}
	}

	private static final Map<UUID, Choice> CHOICES = new HashMap<>();

	/** Pick a Card: two face-down cards in front of someone. */
	private static final class Offer {
		final ServerPlayer p;
		final LivingEntity v;
		final Card[] cards;
		final Vec3[] spots;
		int left;

		Offer(ServerPlayer p, LivingEntity v, Card[] cards, Vec3[] spots, int left) {
			this.p = p;
			this.v = v;
			this.cards = cards;
			this.spots = spots;
			this.left = left;
		}
	}

	private static final List<Offer> OFFERS = new ArrayList<>();
	/** DEV ONLY (/auradev fate): the next card drawn is this one. */
	public static Card devNext;

	public static Card held(ServerPlayer p) {
		Hand h = HANDS.get(p.getUUID());
		return h == null ? null : h.card;
	}

	static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	static void say(ServerPlayer p, String text, int rgb) {
		p.displayClientMessage(Component.literal(text).withStyle(s -> s.withColor(rgb)), true);
	}

	/** Fate's key. No card in the hand: draw one. */
	static boolean press(ServerPlayer p, long now, CastMode mode) {
		if (CHOICES.containsKey(p.getUUID())) return take(p, now);
		Hand h = HANDS.get(p.getUUID());
		if (h == null) {
			Ability lent = LENT.get(p.getUUID());
			if (lent == null) return draw(p, now);
			if (!FateMore.cast(p, lent)) return false;
			LENT.remove(p.getUUID());
			return true;
		}
		if (now - h.drawn < AuraConfig.FATE_DRAW_REVEAL_TICKS) return false;
		LivingEntity bad = h.turned && mode == CastMode.SNEAK ? nearestEnemy(p) : null;
		if (h.turned && mode == CastMode.SNEAK && bad == null) {
			say(p, "Nobody near enough.", 0x9A94A8);
			return false;
		}
		HANDS.remove(p.getUUID());
		boolean back = false;
		if (RAISED.remove(p.getUUID())) {
			boolean was = h.turned;
			h = new Hand(h.card, h.drawn, h.power * AuraConfig.FATE_PICK_RAISE_POWER);
			h.turned = was;
			back = devRaise != null ? devRaise : p.getRandom().nextDouble() < AuraConfig.FATE_PICK_RAISE_RISK;
		}
		hold(p, null);
		FateCards.showYourself(p);
		switch (mode) {
			case TAP -> toss(p, h, back);
			case SNEAK -> play(p, h, bad, back);
			case CHARGED -> slam(p, h);
		}
		if (back && mode != CastMode.TAP) turnedOn(p);
		if (h.card != Card.ENCORE && h.card != Card.JOKER && h.card != Card.BLANK) USED.put(p.getUUID(), h.card);
		Casts.used(p, Ability.DRAW, now, CastMode.TAP);
		return true;
	}

	// ---------------------------------------------------------------
	// The deck
	// ---------------------------------------------------------------

	private static boolean draw(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.DRAW, Ability.DRAW.cooldownTicks(), now)) return false;
		give(p, devNext != null ? devNext : deal(p, List.of()), now);
		return true;
	}

	/** This card into their hand, its face shown to everyone. */
	private static void give(ServerPlayer p, Card card, long now) {
		LAST.put(p.getUUID(), card);
		Integer luck = LUCK.remove(p.getUUID());
		double power = 1 + (luck == null ? 0 : luck * AuraConfig.FATE_HAND_BONUS);
		HANDS.put(p.getUUID(), new Hand(card, now, power));
		NetworkHandler.sendFxTracking(p, FxPacket.FATE, p.getId(), "draw," + card.name());
		Vec3 c = AuraFx.chest(p);
		ServerLevel level = p.serverLevel();
		sound(level, c, (power > 1 ? AuraSounds.FATE_DRAW_STRONG : AuraSounds.FATE_DRAW).value(), 1.0f, 1.0f);
		p.displayClientMessage(Component.literal(card.title).withStyle(s -> s.withColor(card.rgb).withBold(true))
				.append(Component.literal(power > 1 ? " +" + Math.round((power - 1) * 100) + "%" : "").withStyle(ChatFormatting.GOLD))
				.append(Component.literal("  Throw: ").withStyle(s -> s.withColor(0x9A94A8).withBold(false)))
				.append(Component.literal(card.thrown).withStyle(s -> s.withColor(0xFFFFFF).withBold(false)))
				.append(Component.literal("  Sneak: ").withStyle(s -> s.withColor(0x9A94A8).withBold(false)))
				.append(Component.literal(card.played).withStyle(s -> s.withColor(0xFFFFFF).withBold(false))), true);
	}

	/** Loaded Dice's weights: hurt = rescue cards, outnumbered = chaos cards. Never the same card twice in a row. */
	static double weight(Card card, Card last, boolean hurt, boolean crowded) {
		if (card == last) return 0;
		return card.mood == FateCards.Mood.RESCUE && hurt || card.mood == FateCards.Mood.CHAOS && crowded ? Math.max(1, AuraConfig.FATE_DICE_WEIGHT) : 1;
	}

	private static Card deal(ServerPlayer p, List<Card> not) {
		AuraPlayerData data = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		boolean dice = AuraAbilities.hasAbility(data, Ability.LOADED_DICE);
		boolean hurt = dice && p.getHealth() < p.getMaxHealth() * AuraConfig.FATE_DICE_HURT;
		boolean crowded = dice && Handhelds.enemies(p, p.serverLevel(), AuraFx.chest(p), 10).size() >= AuraConfig.FATE_DICE_CROWD;
		Card last = LAST.get(p.getUUID());
		double all = 0;
		for (Card c : Card.values()) if (!not.contains(c)) all += weight(c, last, hurt, crowded);
		double r = p.getRandom().nextDouble() * all;
		for (Card c : Card.values()) {
			if (not.contains(c)) continue;
			r -= weight(c, last, hurt, crowded);
			if (r < 0) return c;
		}
		return Card.values()[0];
	}

	/** A card turned against them. */
	static void badHand(ServerPlayer p) {
		if (p.getServer() == null || !AuraAbilities.hasAbility(AuraState.get(p.getServer()).getOrCreate(p.getUUID()), Ability.BAD_HAND)) return;
		LUCK.merge(p.getUUID(), 1, (a, b) -> Math.min(AuraConfig.FATE_HAND_MAX, a + b));
	}

	public static int luck(ServerPlayer p) {
		return LUCK.getOrDefault(p.getUUID(), 0);
	}

	// ---------------------------------------------------------------
	// Throw, play, slam
	// ---------------------------------------------------------------

	private static LivingEntity nearestEnemy(ServerPlayer p) {
		LivingEntity found = null;
		for (LivingEntity e : Handhelds.enemies(p, p.serverLevel(), AuraFx.chest(p), 12)) if (!FateCards.isDelivered(e) && (found == null || e.distanceToSqr(p) < found.distanceToSqr(p))) found = e;
		return found;
	}

	private static void turnedOn(ServerPlayer p) {
		say(p, "It turned on you.", 0xE0525A);
		sound(p.serverLevel(), p.position(), AuraSounds.FATE_BACKFIRE.value(), 1.0f, 1.0f);
		badHand(p);
	}

	private static void toss(ServerPlayer p, Hand h, boolean back) {
		Vec3 look = p.getLookAngle(), eye = p.getEyePosition();
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		Vec3 left = new Vec3(Mth.cos(yaw), 0, Mth.sin(yaw));
		Vec3 from = eye.add(look.scale(0.5)).add(left.scale(0.35)).add(0, -0.25, 0);
		// out of the hand to the crosshair; not through a wall right beside them
		if (p.level().clip(new ClipContext(eye, from, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) from = eye;
		Vec3 dir = Handhelds.aim(p, AuraConfig.FATE_DRAW_RANGE).subtract(from);
		dir = dir.lengthSqr() < 0.25 ? look : dir.normalize();
		Flight f = new Flight(p, from, dir, h, back, false);
		launch(f);
		long now = p.getServer().getTickCount();
		TOSSED.put(p.getUUID(), new Tossed(f, now));
		Ace ace = ACES.remove(p.getUUID());
		if (ace != null && now <= ace.until) second(f, ace.power);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_THUNDERBOLT, 1);
		sound(p.serverLevel(), from, AuraSounds.FATE_THROW.value(), 1.0f, 1.0f);
	}

	private static void launch(Flight f) {
		FLIGHTS.add(f);
		NetworkHandler.sendFxTracking(f.p, FxPacket.FATE, f.p.getId(), String.format(Locale.ROOT, "throw,%s,%.3f,%.3f,%.3f,%.4f,%.4f,%.4f,%.3f,%d", f.hand.card.name(),
				f.at.x, f.at.y, f.at.z, f.dir.x, f.dir.y, f.dir.z, AuraConfig.FATE_DRAW_SPEED, f.second ? 1 : 0));
	}

	/** Ace Up the Sleeve (Chains): the card just thrown, or else the next one, brings a second. */
	static void ace(ServerPlayer p, double power) {
		long now = p.getServer().getTickCount();
		Tossed last = TOSSED.get(p.getUUID());
		if (last != null && last.tick == now) second(last.flight, power);
		else ACES.put(p.getUUID(), new Ace(now + 120, power));
	}

	/** The same card again, weaker: at someone else in front of them if there is anyone, else after the first. */
	private static void second(Flight first, double power) {
		ServerPlayer p = first.p;
		Vec3 from = first.at;
		LivingEntity aimed = null, other = null;
		double best = 0.8, next = 0.8; // about 37 degrees to each side
		for (LivingEntity e : Handhelds.enemies(p, first.level, from, AuraConfig.FATE_DRAW_RANGE)) {
			if (FateCards.isDelivered(e) || !p.hasLineOfSight(e)) continue;
			double dot = AuraFx.chest(e).subtract(from).normalize().dot(first.dir);
			if (dot > best) {
				other = aimed;
				next = best;
				aimed = e;
				best = dot;
			} else if (dot > next) {
				other = e;
				next = dot;
			}
		}
		LivingEntity to = first.hand.turned ? null : other;
		Hand h = new Hand(first.hand.card, first.hand.drawn, first.hand.power * power);
		h.turned = first.hand.turned;
		AuraFx.later(p.getServer(), 4, () -> {
			if (p.isRemoved() || !p.isAlive() || p.level() != first.level) return;
			launch(new Flight(p, from, to != null && to.isAlive() ? AuraFx.chest(to).subtract(from).normalize() : first.dir, h, false, true));
			sound(first.level, from, AuraSounds.FATE_ACE.value(), 1.0f, 1);
		});
	}

	private static void play(ServerPlayer p, Hand h, LivingEntity bad, boolean back) {
		Vec3 c = AuraFx.chest(p);
		NetworkHandler.sendFxTracking(p, FxPacket.FATE, p.getId(), "play," + h.card.name());
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_VANISH, 0);
		sound(p.serverLevel(), c, AuraSounds.FATE_PLAY.value(), 1.0f, 1.0f);
		AuraFx.particles(p.serverLevel(), AuraFx.dust(h.card.rgb, 1.0f), c.x, c.y, c.z, 16, 0.35, 0.5, 0.35, 0);
		if (back) FateCards.thrown(p, p, h.card, h.power);
		else if (bad != null) FateCards.thrown(p, bad, h.card, h.power);
		else FateCards.play(p, h.card, h.power);
	}

	/** Table Slam: the card, as big as a table, for everyone around, the dealer too. */
	private static void slam(ServerPlayer p, Hand h) {
		ServerLevel level = p.serverLevel();
		Vec3 at = p.position();
		double r = AuraConfig.FATE_DRAW_SLAM_RADIUS, power = h.power * AuraConfig.FATE_DRAW_SLAM_POWER;
		NetworkHandler.sendFxTracking(p, FxPacket.FATE, p.getId(), String.format(Locale.ROOT, "slam,%s,%.3f,%.3f,%.3f,%.2f", h.card.name(), at.x, at.y, at.z, p.getYRot()));
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_SHOCKWAVE, 0);
		sound(level, at, AuraSounds.FATE_SLAM.value(), 1.4f, 1.0f);
		AuraFx.ring(level, at.x, at.y + 0.15, at.z, r, AuraFx.dust(h.card.rgb, 1.4f), 48);
		if (h.turned) { // the good side, for everyone on your side
			for (LivingEntity e : FateStates.friends(p, r)) if (e instanceof ServerPlayer q) FateCards.play(q, h.card, power);
			return;
		}
		List<LivingEntity> hit = new ArrayList<>(Handhelds.enemies(p, level, AuraFx.chest(p), r));
		hit.removeIf(FateCards::isDelivered);
		hit.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(p)));
		for (LivingEntity e : hit.subList(0, Math.min(hit.size(), Math.max(1, AuraConfig.FATE_DRAW_SLAM_MOST)))) FateCards.thrown(p, e, h.card, power);
		FateCards.thrown(p, p, h.card, power);
		badHand(p);
	}

	/** One tick of a card in the air; true = over. */
	private static boolean fly(Flight f) {
		if (f.p.isRemoved() || f.p.level() != f.level) return true;
		Vec3 to = f.at.add(f.dir.scale(Math.min(f.left, AuraConfig.FATE_DRAW_SPEED)));
		HitResult wall = f.level.clip(new ClipContext(f.at, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, f.p));
		if (wall.getType() != HitResult.Type.MISS) to = wall.getLocation();
		var hit = ProjectileUtil.getEntityHitResult(f.level, f.p, f.at, to, new AABB(f.at, to).inflate(1), e -> f.hand.turned ? e instanceof ServerPlayer q && q != f.p && Light.friend(f.p, q) : Handhelds.enemy(f.p, e), 0.35f);
		if (hit != null && hit.getEntity() instanceof LivingEntity v) {
			land(f, hit.getLocation(), true);
			HitOrigin.flying(v, f.dir);
			sound(f.level, hit.getLocation(), AuraSounds.FATE_HIT.value(), 1.5f, 1.0f);
			if (f.back) {
				turnedOn(f.p);
				FateCards.thrown(f.p, f.p, f.hand.card, f.hand.power);
			} else if (f.hand.turned && v instanceof ServerPlayer friend) {
				FateCards.play(friend, f.hand.card, f.hand.power);
				say(friend, f.hand.card.title + " from " + f.p.getGameProfile().getName(), f.hand.card.rgb);
			} else FateCards.thrown(f.p, v, f.hand.card, f.hand.power);
			return true;
		}
		AuraFx.particles(f.level, AuraFx.dust(f.hand.card.rgb, 0.7f), to.x, to.y, to.z, 2, 0.05, 0.05, 0.05, 0);
		f.left -= AuraConfig.FATE_DRAW_SPEED;
		f.at = to;
		if (wall.getType() == HitResult.Type.MISS && f.left > 0) return false;
		land(f, to, false);
		sound(f.level, to, AuraSounds.FATE_FLUTTER.value(), 1.0f, 1.0f);
		return true;
	}

	private static void land(Flight f, Vec3 at, boolean hit) {
		NetworkHandler.sendFxTracking(f.p, FxPacket.FATE, f.p.getId(), f.second ? "land,1" : "land");
		AuraFx.burst(f.level, at.x, at.y, at.z, AuraFx.dust(f.hand.card.rgb, 1.1f), hit ? 24 : 10, 0.2, 0.05);
		AuraFx.burst(f.level, at.x, at.y, at.z, ParticleTypes.WAX_ON, hit ? 10 : 3, 0.2, 0.2);
	}

	private static void hold(ServerPlayer p, Card card) {
		NetworkHandler.sendFxTracking(p, FxPacket.FATE, p.getId(), "hold," + (card == null ? "none" : card.name()) + "," + (card != null && HANDS.containsKey(p.getUUID()) && HANDS.get(p.getUUID()).turned ? 1 : 0));
	}

	static Card lastUsed(ServerPlayer p) {
		return USED.get(p.getUUID());
	}

	/** Borrowed Talent: the next press of the key casts this. */
	static void lend(ServerPlayer p, Ability a) {
		LENT.put(p.getUUID(), a);
		say(p, "Yours, once: " + a.displayName + ". Press the key again.", Card.BORROWED_TALENT.rgb);
	}

	// ---------------------------------------------------------------
	// Choosing (Marked Deck, Blank)
	// ---------------------------------------------------------------

	static void choose(ServerPlayer p, List<Card> cards) {
		CHOICES.put(p.getUUID(), new Choice(cards, p.getServer().getTickCount() + 200L));
		StringBuilder all = new StringBuilder();
		for (Card c : cards) all.append(all.isEmpty() ? "" : "|").append(c.name());
		NetworkHandler.sendFx(p, FxPacket.FATE, p.getId(), "choose," + all);
	}

	/** The client scrolled (NetworkHandler). */
	public static void look(ServerPlayer p, int at) {
		Choice c = CHOICES.get(p.getUUID());
		if (c != null && at >= 0 && at < c.cards.size()) c.at = at;
	}

	private static boolean take(ServerPlayer p, long now) {
		Choice c = CHOICES.remove(p.getUUID());
		if (c == null) return false;
		NetworkHandler.sendFx(p, FxPacket.FATE, p.getId(), "choose,");
		give(p, c.cards.get(c.at), now);
		return true;
	}

	// ---------------------------------------------------------------
	// The second key: Up the Sleeve, Turn Over, Marked Deck
	// ---------------------------------------------------------------

	static boolean sleeve(ServerPlayer p, long now, CastMode mode) {
		if (mode == CastMode.CHARGED) return marked(p, now);
		if (CHOICES.containsKey(p.getUUID()) || !AuraAbilities.checkCooldown(p, Ability.SLEEVE, Ability.SLEEVE.cooldownTicks(), now)) return false;
		Hand h = HANDS.get(p.getUUID());
		Vec3 c = AuraFx.chest(p);
		if (mode == CastMode.SNEAK) {
			if (h == null) {
				say(p, "No card to turn over.", 0x9A94A8);
				return false;
			}
			h.turned = !h.turned;
			NetworkHandler.sendFxTracking(p, FxPacket.FATE, p.getId(), "turn," + (h.turned ? 1 : 0));
			say(p, h.turned ? h.card.title + ", turned over. Throw it at a friend, or sneak: the nearest enemy gets it." : h.card.title + ", the right way round.", h.card.rgb);
		} else {
			Hand put = SLEEVES.remove(p.getUUID());
			if (h == null && put == null) {
				say(p, "Nothing up your sleeve.", 0x9A94A8);
				return false;
			}
			if (h != null) {
				SLEEVES.put(p.getUUID(), h);
				HANDS.remove(p.getUUID());
			}
			if (put != null) {
				Hand back = new Hand(put.card, now, put.power);
				back.turned = put.turned;
				HANDS.put(p.getUUID(), back);
			}
			NetworkHandler.sendFx(p, FxPacket.FATE, p.getId(), "sleeve," + (h == null ? "none" : h.card.name()));
			hold(p, put == null ? null : put.card);
			say(p, put == null ? h.card.title + " goes up your sleeve." : put.card.title + ", out of your sleeve.", (put == null ? h : put).card.rgb);
		}
		sound(p.serverLevel(), c, (mode == CastMode.SNEAK ? AuraSounds.FATE_TURN : AuraSounds.FATE_SLEEVE).value(), 1.0f, 1.0f);
		Casts.used(p, Ability.SLEEVE, now, CastMode.TAP);
		return true;
	}

	/** The next three cards: pick one. What was in the hand goes back into the deck. */
	private static boolean marked(ServerPlayer p, long now) {
		Long ready = MARKED.get(p.getUUID());
		if (ready != null && now < ready && !AuraAbilities.cooldownsDisabled(p)) {
			say(p, String.format(Locale.ROOT, "Marked Deck on cooldown: %.1fs left", (ready - now) / 20.0), 0x9A94A8);
			return false;
		}
		MARKED.put(p.getUUID(), now + AuraConfig.FATE_SLEEVE_MARKED_COOLDOWN_TICKS);
		HANDS.remove(p.getUUID());
		hold(p, null);
		List<Card> three = new ArrayList<>();
		for (int i = 0; i < 3; i++) three.add(deal(p, three));
		choose(p, three);
		for (int i = 0; i < 3; i++) AuraFx.later(p.getServer(), i * 3, () -> sound(p.serverLevel(), AuraFx.chest(p), AuraSounds.FATE_DEAL.value(), 1.0f, 1.0f));
		return true;
	}

	// ---------------------------------------------------------------
	// The third key: Pick a Card, Raise, House of Cards
	// ---------------------------------------------------------------

	static boolean third(ServerPlayer p, long now, CastMode mode) {
		if (!AuraAbilities.checkCooldown(p, Ability.PICK_A_CARD, Ability.PICK_A_CARD.cooldownTicks(), now)) return false;
		Vec3 c = AuraFx.chest(p);
		int cooldown;
		switch (mode) {
			case SNEAK -> {
				if (!RAISED.add(p.getUUID())) return false;
				NetworkHandler.sendFxTracking(p, FxPacket.FATE, p.getId(), "raise,1");
				say(p, "Raised: your next card counts double. Or turns on you.", 0xFFD45A);
				sound(p.serverLevel(), c, AuraSounds.FATE_RAISE.value(), 1.0f, 1.0f);
				cooldown = AuraConfig.FATE_PICK_RAISE_COOLDOWN_TICKS;
			}
			case CHARGED -> {
				FateHouse.build(p);
				NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_SHOCKWAVE, 0);
				cooldown = AuraConfig.FATE_HOUSE_COOLDOWN_TICKS;
			}
			default -> {
				LivingEntity v = Mage.lockOn(p, AuraConfig.FATE_PICK_RANGE);
				if (v == null || FateCards.isDelivered(v)) {
					say(p, "Nobody to pick a card.", 0x9A94A8);
					return false;
				}
				offer(p, v);
				cooldown = Ability.PICK_A_CARD.cooldownTicks();
			}
		}
		AuraAbilities.startCooldown(p, Ability.PICK_A_CARD, cooldown, now);
		return true;
	}

	private static void offer(ServerPlayer p, LivingEntity v) {
		Card a = deal(p, List.of(Card.BLANK, Card.ENCORE)), b = deal(p, List.of(Card.BLANK, Card.ENCORE, a));
		Vec3 to = p.getEyePosition().subtract(v.getEyePosition()).multiply(1, 0, 1);
		to = to.lengthSqr() < 1.0e-3 ? new Vec3(0, 0, 1) : to.normalize();
		Vec3 mid = v.getEyePosition().add(to.scale(1.7)).add(0, 0.1, 0), side = new Vec3(-to.z, 0, to.x).scale(0.75);
		Vec3[] spots = {mid.add(side), mid.subtract(side)};
		int ticks = v instanceof Player ? AuraConfig.FATE_PICK_PLAYER_TICKS : AuraConfig.FATE_PICK_TICKS;
		OFFERS.add(new Offer(p, v, new Card[]{a, b}, spots, ticks));
		float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90;
		for (int i = 0; i < 2; i++) NetworkHandler.sendFxTracking(p, FxPacket.FATE, p.getId(), String.format(Locale.ROOT, "offer,%d,%.3f,%.3f,%.3f,%.2f,%d,%s", i, spots[i].x, spots[i].y, spots[i].z, yaw, ticks + 14, (i == 0 ? a : b).name()));
		if (v instanceof ServerPlayer q) say(q, "Pick a card: look at one of them.", 0xFFD45A);
		sound(p.serverLevel(), mid, AuraSounds.FATE_OFFER.value(), 1.0f, 1.0f);
	}

	private static boolean tickOffer(Offer o) {
		if (o.p.isRemoved() || !o.p.isAlive() || !o.v.isAlive() || o.v.isRemoved() || o.v.level() != o.p.level()) return true;
		if (o.left % 10 == 0) sound(o.p.serverLevel(), o.v.position(), AuraSounds.NOTE_BLOCK_HAT.value(), 0.6f, 1.2f);
		if (--o.left > 0) return false;
		// a player's is the one they look at more, a mob has no idea
		int took = o.p.getRandom().nextInt(2);
		if (o.v instanceof Player) {
			Vec3 eye = o.v.getEyePosition(), look = o.v.getLookAngle();
			took = o.spots[0].subtract(eye).normalize().dot(look) >= o.spots[1].subtract(eye).normalize().dot(look) ? 0 : 1;
		}
		Card theirs = o.cards[took], other = o.cards[1 - took];
		NetworkHandler.sendFxTracking(o.p, FxPacket.FATE, o.p.getId(), "picked," + took + "," + theirs.name() + "," + other.name());
		say(o.p, "They picked " + theirs.title + (HANDS.containsKey(o.p.getUUID()) ? "." : ". " + other.title + " is yours."), theirs.rgb);
		sound(o.p.serverLevel(), o.spots[took], AuraSounds.FATE_PICKED.value(), 1.0f, 1.0f);
		AuraFx.later(o.p.getServer(), 8, () -> {
			if (o.p.isRemoved() || !o.p.isAlive()) return;
			if (o.v.isAlive() && o.v.level() == o.p.level()) FateCards.thrown(o.p, o.v, theirs, 1);
			UUID id = o.p.getUUID();
			if (HANDS.containsKey(id) || CHOICES.containsKey(id)) return;
			// the one nobody took: into the hand, quietly (its line would cover who picked what)
			HANDS.put(id, new Hand(other, o.p.getServer().getTickCount(), 1));
			LAST.put(id, other);
			hold(o.p, other);
		});
		return true;
	}

	/** DEV ONLY: whether the next raised card turns on them. */
	public static Boolean devRaise;

	/** DEV ONLY: a card into the hand, just like that. */
	public static void devHand(ServerPlayer p) {
		HANDS.put(p.getUUID(), new Hand(Card.PIANO, 0, 1));
	}

	public static Card devSleeve(ServerPlayer p) {
		Hand h = SLEEVES.get(p.getUUID());
		return h == null ? null : h.card;
	}

	public static List<Card> devChoice(ServerPlayer p) {
		Choice c = CHOICES.get(p.getUUID());
		return c == null ? List.of() : c.cards;
	}

	public static int devOffers() {
		return OFFERS.size();
	}

	/** Can they do anything with this key right now without a card? (HUD-free hint for the tests.) */
	public static boolean devRaised(ServerPlayer p) {
		return RAISED.contains(p.getUUID());
	}

	// ---------------------------------------------------------------
	// Ticks and cleaning up
	// ---------------------------------------------------------------

	public static void tickAll(MinecraftServer server) {
		if (!FLIGHTS.isEmpty()) {
			for (Flight f : new ArrayList<>(FLIGHTS)) if (fly(f)) FLIGHTS.remove(f);
		}
		FateCards.tickAll(server);
		FateRules.tickAll();
		if (!OFFERS.isEmpty()) for (Offer o : new ArrayList<>(OFFERS)) if (tickOffer(o)) OFFERS.remove(o);
		if (!CHOICES.isEmpty()) {
			long t = server.getTickCount();
			for (UUID id : new ArrayList<>(CHOICES.keySet())) {
				ServerPlayer p = Handhelds.player(server, id);
				if (p != null && t > CHOICES.get(id).until) take(p, t); // too slow: the one they are looking at
			}
		}
		if (HANDS.isEmpty() || server.getTickCount() % 20 != 0) return;
		// whoever comes into view learns of the card; another aura has no use for it
		for (Iterator<Map.Entry<UUID, Hand>> it = HANDS.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			ServerPlayer p = Handhelds.player(server, e.getKey());
			if (p == null) continue;
			AuraPlayerData data = AuraState.get(server).getOrCreate(p.getUUID());
			if (data.aura != AuraType.FATE && data.borrowed != Ability.DRAW || !p.isAlive()) {
				it.remove();
				hold(p, null);
				drop(p);
			} else hold(p, e.getValue().card);
		}
	}

	/** Everything but the card in the hand: the sleeve, a raise, a borrowed talent. */
	private static void drop(ServerPlayer p) {
		UUID id = p.getUUID();
		if (SLEEVES.remove(id) != null) NetworkHandler.sendFx(p, FxPacket.FATE, p.getId(), "sleeve,none");
		if (CHOICES.remove(id) != null) NetworkHandler.sendFx(p, FxPacket.FATE, p.getId(), "choose,");
		RAISED.remove(id);
		LENT.remove(id);
		ACES.remove(id);
	}

	/** Frozen or stunned: the card stays, nothing else is held. */
	static void breakHolds(ServerPlayer p) {
		FateCards.showYourself(p);
	}

	public static void forget(ServerPlayer p) {
		HANDS.remove(p.getUUID());
		LAST.remove(p.getUUID());
		LUCK.remove(p.getUUID());
		FLIGHTS.removeIf(f -> f.p == p);
		OFFERS.removeIf(o -> o.p == p || o.v == p);
		SLEEVES.remove(p.getUUID());
		CHOICES.remove(p.getUUID());
		RAISED.remove(p.getUUID());
		LENT.remove(p.getUUID());
		MARKED.remove(p.getUUID());
		USED.remove(p.getUUID());
		ACES.remove(p.getUUID());
		TOSSED.remove(p.getUUID());
		FateRules.forget(p);
		FateCards.forget(p);
	}

	/** DEV ONLY: an empty hand again, with {@code last} as the card before. */
	public static void forget(ServerPlayer p, Card last) {
		HANDS.remove(p.getUUID());
		if (last != null) LAST.put(p.getUUID(), last);
	}

	public static void clearAll() {
		HANDS.clear();
		LAST.clear();
		LUCK.clear();
		FLIGHTS.clear();
		OFFERS.clear();
		SLEEVES.clear();
		CHOICES.clear();
		RAISED.clear();
		LENT.clear();
		MARKED.clear();
		USED.clear();
		ACES.clear();
		TOSSED.clear();
		FateRules.clearAll();
		FateCards.clearAll();
	}
}
