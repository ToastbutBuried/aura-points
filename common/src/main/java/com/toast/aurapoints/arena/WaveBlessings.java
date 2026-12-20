package com.toast.aurapoints.arena;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.Ultimates;
import com.toast.aurapoints.ability.WaveEcho;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Blessings (5.88.0): after each champion every player of a Wave Survival run picks one of three for the rest of the run.
 * The offers come from the run's seed, the wave and the player's place in the party; no pick in time = a random one. This
 * class owns the offers and everything the blessings do; Wild Magic's values and spins are {@link WaveWildMagic}'s, Echo's
 * second cast is {@link WaveEcho}'s, the picker is client/BlessingPicker (FxPacket.BLESSING). All of it lives in
 * {@link State} (run.state) and ends with the run; what sits on the player (two attribute modifiers) is transient and also
 * taken off when they leave, log in or the run ends.
 */
public final class WaveBlessings implements WaveModule {

	public enum Blessing {
		ECHO("echo", "Echo", 0x8FB8FF, 1),
		CHAIN_REACTION("chain_reaction", "Chain Reaction", 0xFF8A2E, 2),
		SECOND_WIND("second_wind", "Second Wind", 0xFFD34E, 1),
		GLASS_CANNON("glass_cannon", "Glass Cannon", 0xBFF3FF, 1),
		EXECUTIONERS_MARK("executioners_mark", "Executioner's Mark", 0xE0303C, 1),
		VAMPIRE("vampire", "Vampire", 0xB0122E, 2),
		MOMENTUM("momentum", "Momentum", 0x56F0B0, 1),
		LAST_STAND("last_stand", "Last Stand", 0xFF6A3C, 1),
		QUICK_HANDS("quick_hands", "Quick Hands", 0xF4F08A, 2),
		GUARDIAN("guardian", "Guardian", 0x6FA8FF, 1),
		/** Can be taken any number of times (each time brings new free rerolls). */
		WILD_MAGIC("wild_magic", "Wild Magic", 0xC77BFF, Integer.MAX_VALUE);

		public final String id;
		public final String displayName;
		public final int rgb;
		public final int max;

		Blessing(String id, String displayName, int rgb, int max) {
			this.id = id;
			this.displayName = displayName;
			this.rgb = rgb;
			this.max = max;
		}

		public static Blessing byId(String id) {
			for (Blessing b : values()) if (b.id.equalsIgnoreCase(id)) return b;
			return null;
		}

		/** What it does, from the live config; {@code have} = stacks already held, {@code mage} = the mana wording. */
		String blurb(int have, boolean mage) {
			int n = have + 1;
			return switch (this) {
				case ECHO -> "Every " + AuraConfig.WAVES_BLESSING_ECHO_EVERY + "th tap cast goes off again for free, at " + pct(AuraConfig.WAVES_BLESSING_ECHO_DAMAGE) + " damage.";
				case CHAIN_REACTION -> "Mobs your abilities kill explode: " + num(AuraConfig.WAVES_BLESSING_CHAIN_DAMAGE * n) + " damage, " + num(AuraConfig.WAVES_BLESSING_CHAIN_RADIUS) + " blocks.";
				case SECOND_WIND -> "Once this run: instead of going down you stay up at " + pct(AuraConfig.WAVES_BLESSING_WIND_HEALTH) + " health and blow the mobs away.";
				case GLASS_CANNON -> "+" + pct(AuraConfig.WAVES_BLESSING_GLASS_DAMAGE) + " damage, but " + pct(AuraConfig.WAVES_BLESSING_GLASS_HEALTH) + " less health.";
				case EXECUTIONERS_MARK -> "+" + pct(AuraConfig.WAVES_BLESSING_MARK_DAMAGE) + " damage to mobs below " + pct(AuraConfig.WAVES_BLESSING_MARK_BELOW) + " health.";
				case VAMPIRE -> "Ability kills heal you " + hearts(AuraConfig.WAVES_BLESSING_VAMPIRE_HEAL * n) + ".";
				case MOMENTUM -> "Each kill: +" + pct(AuraConfig.WAVES_BLESSING_MOMENTUM_STEP) + " speed and damage for " + num(AuraConfig.WAVES_BLESSING_MOMENTUM_TICKS / 20.0) + "s, up to " + AuraConfig.WAVES_BLESSING_MOMENTUM_MAX + " times.";
				case LAST_STAND -> "Below " + pct(AuraConfig.WAVES_BLESSING_STAND_BELOW) + " health you take " + pct(AuraConfig.WAVES_BLESSING_STAND_REDUCTION) + " less damage.";
				case QUICK_HANDS -> (mage ? "Spells cost " : "Cooldowns are ") + pct(Math.min(1, AuraConfig.WAVES_BLESSING_QUICK_HANDS * n)) + (mage ? " less mana." : " shorter.");
				case GUARDIAN -> "Allies within " + num(AuraConfig.WAVES_BLESSING_GUARDIAN_RADIUS) + " blocks of you take " + pct(AuraConfig.WAVES_BLESSING_GUARDIAN_REDUCTION) + " less damage.";
				case WILD_MAGIC -> have > 0 ? "+" + AuraConfig.WAVES_WILD_FREE_REROLLS + " free rerolls of your values."
						: "Every ability gets a random " + (mage ? "price" : "cooldown") + ": " + AuraConfig.WAVES_WILD_MIN + "% to " + AuraConfig.WAVES_WILD_MAX + "% of normal.";
			};
		}
	}

	static String pct(double v) {
		return Math.round(v * 100) + "%";
	}

	private static String num(double v) {
		return AuraAbilities.fmt((float) v);
	}

	private static String hearts(double health) {
		return num(health / 2) + (health == 2 ? " heart" : " hearts");
	}

	/** What a run knows about its blessings. */
	static final class State {
		/** Ticks this run was not paused: every timer here counts in these. */
		long clock;
		/** The party in the order it came: a player's place picks their part of the seed. */
		final List<UUID> slots = new ArrayList<>();
		final Map<UUID, Held> players = new HashMap<>();
		/** Cursed Chest: choices more in the next offer, and in the one that is open now. */
		int bonusNext, bonusNow;

		Held held(ServerPlayer p) {
			if (!slots.contains(p.getUUID())) slots.add(p.getUUID());
			return players.computeIfAbsent(p.getUUID(), k -> new Held());
		}
	}

	/** One player's blessings. */
	static final class Held {
		final Map<Blessing, Integer> stacks = new EnumMap<>(Blessing.class);
		final WaveWildMagic.Wild wild = new WaveWildMagic.Wild();
		/** Picks still to come, how many offers there were, and the open one (empty = none). */
		int owed, offers, offerTicks, gap;
		/** Let one offer run out: the rest of the owed picks is chosen for them at once. */
		boolean asleep;
		final List<Blessing> offer = new ArrayList<>();
		int taps;
		boolean windUsed;
		int momentum;
		long momentumUntil;
		long healSecond = -1;
		int heals;

		int stacks(Blessing b) {
			return stacks.getOrDefault(b, 0);
		}

		boolean has(Blessing b) {
			return stacks.containsKey(b);
		}

		boolean picking() {
			return owed > 0 || !offer.isEmpty();
		}
	}

	static final char FIELD = '\u001F', CARD = '\u001E', PART = '\u001D';
	private static final ResourceLocation GLASS_ID = ResourceLocation.fromNamespaceAndPath(AuraPoints.MOD_ID, "wave_blessing_glass");
	private static final ResourceLocation MOMENTUM_ID = ResourceLocation.fromNamespaceAndPath(AuraPoints.MOD_ID, "wave_blessing_momentum");
	/** Between one pick and the next one owed: the card's burst plays out first. */
	private static final int GAP_TICKS = 16;

	/** A Chain Reaction blast is hurting things right now: no bonus on it, and what it kills sets off nothing. */
	private static boolean blasting;

	static State state(Waves.Run run) {
		return run.state(State.class, State::new);
	}

	/** This player's blessings in the run that is on; null when they are in none. */
	private static Held heldNow(ServerPlayer p) {
		Waves.Run run = Match.waveRun();
		return run == null || !Match.inWaves(p) ? null : state(run).players.get(p.getUUID());
	}

	// ---------------------------------------------------------------
	// For the other modules
	// ---------------------------------------------------------------

	/** This player gets {@code picks} more blessing picks, offered one after another (checkpoint starts, late joiners). */
	static void owePicks(Waves.Run run, ServerPlayer player, int picks) {
		if (!AuraConfig.WAVES_BLESSINGS_ENABLED || picks <= 0) return;
		Held h = state(run).held(player);
		h.owed += picks;
		h.asleep = false;
	}

	/** Cursed Chest: the party's next blessing offer shows one more choice. */
	static void bonusChoice(Waves.Run run) {
		state(run).bonusNext++;
	}

	// ---------------------------------------------------------------
	// The offers
	// ---------------------------------------------------------------

	static boolean enabled(Blessing b) {
		for (String off : AuraConfig.WAVES_BLESSINGS_OFF.split(",")) if (off.trim().equalsIgnoreCase(b.id)) return false;
		return true;
	}

	private static boolean available(ServerPlayer p, Held h, Blessing b, int party) {
		if (!enabled(b) || h.stacks(b) >= b.max) return false;
		return switch (b) {
			case GUARDIAN -> party > 1;
			case ECHO -> WaveEcho.hasAny(p);
			case WILD_MAGIC -> !WaveWildMagic.abilities(p).isEmpty();
			default -> true;
		};
	}

	/** What this player is offered now: the same for the same seed, wave, place in the party and number of offers. */
	static List<Blessing> roll(Waves.Run run, ServerPlayer p, int party) {
		State s = state(run);
		Held h = s.held(p);
		List<Blessing> pool = new ArrayList<>(List.of(Blessing.values()));
		Collections.shuffle(pool, new Random(run.seed * 131L + run.wave * 7919L + s.slots.indexOf(p.getUUID()) * 104729L + h.offers * 31L));
		pool.removeIf(b -> !available(p, h, b, party));
		int n = Math.max(1, AuraConfig.WAVES_BLESSING_CHOICES) + s.bonusNow;
		return new ArrayList<>(pool.subList(0, Math.min(Math.min(n, 5), pool.size())));
	}

	private static void open(Waves.Run run, ServerPlayer p, Held h, List<ServerPlayer> players) {
		h.offer.clear();
		h.offer.addAll(roll(run, p, players.size()));
		if (h.offer.isEmpty()) {
			h.owed = 0; // everything taken
			return;
		}
		h.offers++;
		h.offerTicks = Math.max(1, AuraConfig.WAVES_BLESSING_PICK_SECONDS) * 20;
		if (h.asleep) {
			take(run, p, h.offer.get(p.getRandom().nextInt(h.offer.size())), true, players);
			return;
		}
		sendOffer(p, h);
		p.sendSystemMessage(Component.literal("✦ Choose a blessing - " + h.offerTicks / 20 + "s" + (h.owed > 1 ? " (" + h.owed + " to pick)" : "")).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
		boolean mage = WaveWildMagic.isMage(p);
		for (int i = 0; i < h.offer.size(); i++) {
			Blessing b = h.offer.get(i);
			int have = h.stacks(b);
			p.sendSystemMessage(button("  [" + (i + 1) + "] ", ChatFormatting.YELLOW, "/aura arena match blessing " + (i + 1), "Choose " + b.displayName)
					.append(Component.literal(b.displayName + (have > 0 ? " x" + (have + 1) : "")).withStyle(st -> st.withColor(b.rgb).withBold(true)))
					.append(Component.literal(" - " + b.blurb(have, mage)).withStyle(ChatFormatting.GRAY)));
		}
		tellMates(p, h, null, players);
	}

	private static void sendOffer(ServerPlayer p, Held h) {
		StringBuilder cards = new StringBuilder();
		boolean mage = WaveWildMagic.isMage(p);
		for (Blessing b : h.offer) {
			if (cards.length() > 0) cards.append(CARD);
			cards.append(b.id).append(PART).append(h.stacks(b)).append(PART).append(b.blurb(h.stacks(b), mage));
		}
		fx(p, "offer" + FIELD + h.offerTicks + FIELD + h.offers + FIELD + h.owed + FIELD + cards);
	}

	/** Dev: {@code n} cards on the screen, nothing behind them. */
	static void showOffer(ServerPlayer p, int n) {
		StringBuilder cards = new StringBuilder();
		List<Blessing> all = new ArrayList<>(List.of(Blessing.values()));
		Collections.shuffle(all);
		for (Blessing b : all.subList(0, Math.min(n, all.size()))) cards.append(cards.length() > 0 ? CARD : "").append(b.id).append(PART).append(0).append(PART).append(b.blurb(0, false));
		fx(p, "mate" + FIELD + UUID.randomUUID() + FIELD + "A_Friend" + FIELD + "" + FIELD + "echo,vampire,guardian");
		fx(p, "mate" + FIELD + UUID.randomUUID() + FIELD + "SixteenLetterNam" + FIELD + "wild_magic" + FIELD + "echo,vampire,wild_magic");
		fx(p, "offer" + FIELD + 300 + FIELD + 1 + FIELD + 1 + FIELD + cards);
		AuraFx.later(p.getServer(), 120, () -> fx(p, "took" + FIELD + all.get(Math.min(1, n - 1)).id + FIELD + 1 + FIELD + 0));
	}

	/** The party sees what {@code p} can choose from, and what it was ({@code taken}). */
	private static void tellMates(ServerPlayer p, Held h, Blessing taken, List<ServerPlayer> players) {
		StringBuilder ids = new StringBuilder();
		for (Blessing b : h.offer) ids.append(ids.length() > 0 ? "," : "").append(b.id);
		String text = "mate" + FIELD + p.getUUID() + FIELD + p.getGameProfile().getName() + FIELD + (taken == null ? "" : taken.id) + FIELD + ids;
		for (ServerPlayer o : players) if (o != p) fx(o, text);
	}

	/** /aura arena match blessing N, the cards and the chat buttons. */
	static int choose(ServerPlayer p, int n) {
		Waves.Run run = Match.waveRun();
		Held h = heldNow(p);
		if (run == null || h == null || n < 1 || n > h.offer.size()) {
			p.sendSystemMessage(Component.literal("There's no blessing " + n + " for you to choose right now.").withStyle(ChatFormatting.RED));
			return 0;
		}
		take(run, p, h.offer.get(n - 1), false, party(p.getServer(), run));
		return 1;
	}

	/** {@code p} gets {@code b}: the pick is done. */
	static void take(Waves.Run run, ServerPlayer p, Blessing b, boolean random, List<ServerPlayer> players) {
		Held h = state(run).held(p);
		tellMates(p, h, b, players);
		h.offer.clear();
		h.owed = Math.max(0, h.owed - 1);
		h.gap = h.asleep ? 1 : GAP_TICKS;
		give(run, p, b);
		int n = h.stacks(b);
		String name = b.displayName + (n > 1 ? " x" + n : "");
		fx(p, "took" + FIELD + b.id + FIELD + n + FIELD + (random ? 1 : 0));
		p.sendSystemMessage(Component.literal((random ? "✦ Time's up, you got: " : "✦ Your blessing: ") + name).withStyle(st -> st.withColor(b.rgb)));
		Component line = Component.literal("✦ " + p.getGameProfile().getName() + ": ").withStyle(ChatFormatting.GRAY).append(Component.literal(name).withStyle(st -> st.withColor(b.rgb)));
		for (ServerPlayer o : players) if (o != p) o.sendSystemMessage(line);
		// what the others see: a small burst on you, the sparks going in
		ServerLevel level = p.serverLevel();
		Vec3 c = AuraFx.chest(p);
		for (int step = 0; step < 4; step++) {
			double r = 1.3 - step * 0.35;
			AuraFx.later(p.getServer(), step * 2, () -> AuraFx.ring(level, c.x, c.y, c.z, r, AuraFx.dust(b.rgb, 1.1f), 14));
		}
		AuraFx.particles(level, AuraFx.dust(b.rgb, 1.3f), c.x, c.y, c.z, 18, 0.5, 0.6, 0.5, 0);
		AuraFx.particles(level, ParticleTypes.END_ROD, c.x, c.y, c.z, 6, 0.1, 0.1, 0.1, 0.08);
		for (ServerPlayer o : players) if (o != p && o.level() == level) AuraFx.particles(level, o, ParticleTypes.FLASH, false, c.x, c.y, c.z, 1, 0, 0, 0, 0);
		level.playSound(p, c.x, c.y, c.z, AuraSounds.WAVE_BLESSING_PICK.value(), net.minecraft.sounds.SoundSource.PLAYERS, 0.5f, 1.2f);
	}

	/** Adds the blessing itself (no offer involved). */
	static void give(Waves.Run run, ServerPlayer p, Blessing b) {
		Held h = state(run).held(p);
		h.stacks.merge(b, 1, Integer::sum);
		if (b == Blessing.GLASS_CANNON) glass(p, h);
		if (b == Blessing.QUICK_HANDS) WaveWildMagic.pricesChanged(p);
		if (b == Blessing.WILD_MAGIC) WaveWildMagic.taken(p, h.wild);
	}

	private static List<ServerPlayer> party(MinecraftServer server, Waves.Run run) {
		List<ServerPlayer> out = new ArrayList<>();
		for (UUID id : state(run).slots) {
			ServerPlayer p = online(server, id);
			if (p != null && Match.inWaves(p)) out.add(p);
		}
		return out;
	}

	private static ServerPlayer online(MinecraftServer server, UUID id) {
		ServerPlayer p = server == null ? null : server.getPlayerList().getPlayer(id);
		return p != null ? p : Duel.TEST_PLAYERS.get(id);
	}

	static void fx(ServerPlayer p, String text) {
		NetworkHandler.sendFx(p, FxPacket.BLESSING, p.getId(), text);
	}

	static MutableComponent button(String text, ChatFormatting color, String command, String hover) {
		return Component.literal(text).withStyle(st -> st.withColor(color).withBold(true)
				.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
				.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hover))));
	}

	/** "Echo, Vampire x2" (dev tests, the chat). */
	static String summary(Waves.Run run, ServerPlayer p) {
		Held h = state(run).players.get(p.getUUID());
		if (h == null || h.stacks.isEmpty()) return "none";
		List<String> out = new ArrayList<>();
		h.stacks.forEach((b, n) -> out.add(b.displayName + (n > 1 ? " x" + n : "")));
		return String.join(", ", out);
	}

	// ---------------------------------------------------------------
	// The break
	// ---------------------------------------------------------------

	@Override
	public void onWaveCleared(ServerLevel arena, Waves.Run run, List<ServerPlayer> players) {
		State s = state(run);
		for (ServerPlayer p : players) {
			Held h = s.held(p);
			if (run.bossWave() && AuraConfig.WAVES_BLESSINGS_ENABLED) owePicks(run, p, 1);
			h.asleep = false;
		}
	}

	@Override
	public int breakSeconds(Waves.Run run, int seconds) {
		boolean picks = false;
		for (Held h : state(run).players.values()) picks |= h.picking();
		if (!picks) return seconds;
		seconds = Math.max(seconds, AuraConfig.WAVES_BLESSING_BREAK_SECONDS);
		return WaveTwists.due(run) ? Math.max(seconds, AuraConfig.WAVES_BLESSING_VOTE_BREAK_SECONDS) : seconds;
	}

	@Override
	public void onBreakTick(ServerLevel arena, Waves.Run run, List<ServerPlayer> players, int ticksLeft) {
		State s = state(run);
		s.clock++;
		// the extra choice of a Cursed Chest counts for everyone's offers of one break
		if (s.bonusNow == 0 && s.bonusNext > 0 && anyPicking(s, players)) {
			s.bonusNow = s.bonusNext;
			s.bonusNext = 0;
		}
		for (ServerPlayer p : players) {
			Held h = s.held(p);
			momentum(p, h, s.clock);
			if (!h.offer.isEmpty()) {
				if (--h.offerTicks <= 0) {
					h.asleep = true;
					take(run, p, h.offer.get(p.getRandom().nextInt(h.offer.size())), true, players);
				} else if (h.offerTicks % 20 == 0) fx(p, "time" + FIELD + h.offerTicks);
			} else if (h.owed > 0 && !WaveAuraPick.choosing(run, p.getUUID()) && --h.gap <= 0) open(run, p, h, players); // aura and branch first
		}
		WaveWildMagic.tickBreak(run, s, players, anyPicking(s, players));
	}

	/** This player has blessing cards or Wild Magic values open. */
	static boolean busy(Waves.Run run, ServerPlayer p) {
		Held h = state(run).players.get(p.getUUID());
		return h != null && (h.picking() || WaveWildMagic.busy(p, h));
	}

	private static boolean anyPicking(State s, List<ServerPlayer> players) {
		for (ServerPlayer p : players) {
			Held h = s.players.get(p.getUUID());
			if (h != null && h.picking()) return true;
		}
		return false;
	}

	@Override
	public boolean holdsBreak(Waves.Run run, List<ServerPlayer> players) {
		State s = state(run);
		if (anyPicking(s, players)) return true;
		for (ServerPlayer p : players) if (WaveWildMagic.busy(p, s.held(p))) return true;
		return false;
	}

	@Override
	public boolean holdsTwistVote(Waves.Run run) {
		// the players Match knows aren't handed over here; someone who left is out of the map already (onLeave)
		for (Held h : state(run).players.values()) if (h.picking() || h.wild.phase != WaveWildMagic.Phase.IDLE || h.wild.wanted) return true;
		return false;
	}

	@Override
	public void onWaveStart(ServerLevel arena, Waves.Run run, List<ServerPlayer> players) {
		State s = state(run);
		s.bonusNow = 0;
		for (ServerPlayer p : players) {
			Held h = s.held(p);
			h.gap = 0;
			fx(p, "close");
			WaveWildMagic.close(p, h.wild);
		}
	}

	// ---------------------------------------------------------------
	// Blessings at work
	// ---------------------------------------------------------------

	@Override
	public void onWaveTick(ServerLevel arena, Waves.Run run, List<ServerPlayer> fighters, List<ServerPlayer> everyone) {
		State s = state(run);
		s.clock++;
		for (ServerPlayer p : fighters) {
			Held h = s.held(p);
			momentum(p, h, s.clock);
			if (h.stacks.isEmpty()) continue;
			if (h.has(Blessing.GLASS_CANNON) && s.clock % 20 == 0) glass(p, h);
			if (h.momentum > 0 && s.clock % 2 == 0 && p.getKnownMovement().horizontalDistanceSqr() > 0.002) {
				// the trail: one more streak per stack, sparks at the top
				for (int i = 0; i < h.momentum; i++) {
					AuraFx.particles(arena, AuraFx.dust(i % 2 == 0 ? Blessing.MOMENTUM.rgb : 0xD8FFE9, 0.6f + 0.1f * h.momentum), p.getX(), p.getY() + 0.15 + i * 0.28, p.getZ(), 1, 0.12, 0.05, 0.12, 0);
				}
				if (h.momentum >= AuraConfig.WAVES_BLESSING_MOMENTUM_MAX) AuraFx.particles(arena, ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY() + 0.6, p.getZ(), 1, 0.2, 0.4, 0.2, 0.02);
			}
			if (h.has(Blessing.LAST_STAND) && standing(p)) standFx(arena, p, s.clock);
			if (h.has(Blessing.EXECUTIONERS_MARK) && s.clock % 6 == 0) marks(arena, run, p, s.clock);
			if (h.has(Blessing.GUARDIAN) && s.clock % 8 == 0) {
				for (ServerPlayer o : fighters) {
					if (o != p && covers(p, o)) AuraFx.line(arena, AuraFx.chest(p).subtract(0, 0.4, 0), AuraFx.chest(o).subtract(0, 0.4, 0), AuraFx.dust(Blessing.GUARDIAN.rgb, 0.45f), Math.max(3, (int) (p.distanceTo(o) * 1.6)));
				}
			}
		}
	}

	private static boolean standing(ServerPlayer p) {
		return p.isAlive() && p.getHealth() < p.getMaxHealth() * AuraConfig.WAVES_BLESSING_STAND_BELOW;
	}

	/** The shell round you while Last Stand holds: two rings beating like a heart, none at eye height. */
	private static void standFx(ServerLevel arena, ServerPlayer p, long clock) {
		if (clock % 12 != 0) return;
		for (int k = 0; k < 2; k++) {
			double r = 0.75 + k * 0.25;
			AuraFx.later(p.getServer(), k * 3, () -> {
				if (!AuraFx.alive(p)) return;
				AuraFx.ring(arena, p.getX(), p.getY() + 0.15, p.getZ(), r, AuraFx.dust(Blessing.LAST_STAND.rgb, 1.0f), 14);
				AuraFx.ring(arena, p.getX(), p.getY() + 0.85, p.getZ(), r * 0.9, AuraFx.dust(0xFFB08A, 0.8f), 12);
			});
		}
		if (AuraFx.ready(p, "wave_stand", 24)) AuraFx.sound(arena, p, AuraSounds.WAVE_BLESSING_STAND.value(), 0.5f, 1f);
	}

	/** Executioner's Mark: a small red chevron over every weak mob, for the one who hunts them only. */
	private static void marks(ServerLevel arena, Waves.Run run, ServerPlayer p, long clock) {
		List<Mob> mobs = new ArrayList<>(run.alive);
		mobs.addAll(run.extras);
		if (run.boss != null) mobs.add(run.boss);
		var dust = AuraFx.dust(Blessing.EXECUTIONERS_MARK.rgb, 0.8f);
		for (Mob m : mobs) {
			if (!m.isAlive() || !weak(m) || m.distanceToSqr(p) > 28 * 28) continue;
			double y = m.getY() + m.getBbHeight() + 0.45 + 0.06 * Math.sin(clock * 0.25);
			Vec3 side = new Vec3(p.getZ() - m.getZ(), 0, m.getX() - p.getX()).normalize();
			for (int i = -2; i <= 2; i++) {
				AuraFx.particles(arena, p, dust, false, m.getX() + side.x * i * 0.13, y + Math.abs(i) * 0.13, m.getZ() + side.z * i * 0.13, 1, 0, 0, 0, 0);
			}
		}
	}

	private static boolean weak(LivingEntity e) {
		return e.getHealth() < e.getMaxHealth() * AuraConfig.WAVES_BLESSING_MARK_BELOW;
	}

	private static boolean covers(ServerPlayer guardian, ServerPlayer ally) {
		double r = Math.max(0, AuraConfig.WAVES_BLESSING_GUARDIAN_RADIUS);
		return guardian.isAlive() && !guardian.isSpectator() && guardian.level() == ally.level() && guardian.distanceToSqr(ally) <= r * r;
	}

	/** The damage the blessings add to this hit (0.6 = +60%), capped. */
	static double bonus(Held h, LivingEntity victim) {
		double add = 0;
		if (h.has(Blessing.GLASS_CANNON)) add += AuraConfig.WAVES_BLESSING_GLASS_DAMAGE;
		if (h.has(Blessing.EXECUTIONERS_MARK) && weak(victim)) add += AuraConfig.WAVES_BLESSING_MARK_DAMAGE;
		add += h.momentum * AuraConfig.WAVES_BLESSING_MOMENTUM_STEP;
		return Math.max(0, Math.min(add, Math.max(0, AuraConfig.WAVES_BLESSING_DAMAGE_CAP)));
	}

	@Override
	public float onDealt(ServerPlayer attacker, Waves.Run run, LivingEntity victim, DamageSource source, float damage) {
		if (blasting) return damage;
		Held h = state(run).players.get(attacker.getUUID());
		damage *= WaveEcho.share();
		if (h == null || h.stacks.isEmpty()) return damage;
		boolean marked = h.has(Blessing.EXECUTIONERS_MARK) && weak(victim);
		damage *= (float) (1 + bonus(h, victim));
		ServerLevel level = attacker.serverLevel();
		Vec3 c = AuraFx.chest(victim);
		if (h.has(Blessing.GLASS_CANNON) && damage >= 8 && AuraFx.ready(attacker, "wave_glass", 6)) {
			AuraFx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.GLASS.defaultBlockState()), c.x, c.y, c.z, (int) Math.min(40, 10 + damage), 0.25, 0.35, 0.25, 0.25);
			AuraFx.particles(level, ParticleTypes.CRIT, c.x, c.y, c.z, 8, 0.2, 0.3, 0.2, 0.4);
			AuraFx.sound(level, victim, AuraSounds.WAVE_BLESSING_GLASS.value(), 0.6f, 0.9f + level.random.nextFloat() * 0.3f);
		}
		if (marked && AuraFx.ready(attacker, "wave_mark", 5)) {
			AuraFx.particles(level, ParticleTypes.DAMAGE_INDICATOR, c.x, c.y, c.z, 4, 0.2, 0.2, 0.2, 0.1);
			AuraFx.particles(level, AuraFx.dust(Blessing.EXECUTIONERS_MARK.rgb, 1.2f), c.x, c.y, c.z, 8, 0.25, 0.4, 0.25, 0);
			AuraFx.sound(level, victim, AuraSounds.WAVE_BLESSING_MARK.value(), 0.5f, 1f);
		}
		return damage;
	}

	@Override
	public float onTaken(ServerPlayer victim, Waves.Run run, DamageSource source, float damage) {
		State s = state(run);
		Held h = s.players.get(victim.getUUID());
		if (h != null && h.has(Blessing.LAST_STAND) && standing(victim)) damage *= (float) (1 - clamp01(AuraConfig.WAVES_BLESSING_STAND_REDUCTION));
		for (var e : s.players.entrySet()) {
			if (!e.getValue().has(Blessing.GUARDIAN) || e.getKey().equals(victim.getUUID())) continue;
			ServerPlayer guardian = online(victim.getServer(), e.getKey());
			if (guardian == null || !covers(guardian, victim)) continue;
			damage *= (float) (1 - clamp01(AuraConfig.WAVES_BLESSING_GUARDIAN_REDUCTION));
			if (AuraFx.ready(victim, "wave_guardian", 15)) {
				AuraFx.line(victim.serverLevel(), AuraFx.chest(guardian).subtract(0, 0.4, 0), AuraFx.chest(victim).subtract(0, 0.4, 0), AuraFx.dust(0xD6E6FF, 0.8f), Math.max(4, (int) (guardian.distanceTo(victim) * 3)));
				AuraFx.sound(victim.serverLevel(), victim, AuraSounds.WAVE_BLESSING_GUARDIAN.value(), 0.5f, 1f);
			}
			break;
		}
		return damage;
	}

	private static double clamp01(double v) {
		return Math.max(0, Math.min(1, v));
	}

	@Override
	public void onMobDeath(ServerLevel arena, Waves.Run run, Mob mob, DamageSource source) {
		if (!(source.getEntity() instanceof ServerPlayer p) || !Match.inWaves(p)) return;
		State s = state(run);
		Held h = s.players.get(p.getUUID());
		if (h == null || h.stacks.isEmpty()) return;
		if (h.has(Blessing.MOMENTUM)) {
			h.momentum = Math.min(Math.max(1, AuraConfig.WAVES_BLESSING_MOMENTUM_MAX), h.momentum + 1);
			h.momentumUntil = s.clock + Math.max(1, AuraConfig.WAVES_BLESSING_MOMENTUM_TICKS);
			speed(p, h.momentum);
			AuraFx.sound(arena, p, AuraSounds.WAVE_BLESSING_MOMENTUM.value(), 0.4f, 0.8f + 0.15f * h.momentum);
		}
		if (blasting || !AuraAbilities.killedByAbility(mob)) return;
		if (h.has(Blessing.VAMPIRE)) vampire(arena, p, h, mob, s.clock);
		if (h.has(Blessing.CHAIN_REACTION)) blast(arena, run, p, AuraFx.chest(mob), h.stacks(Blessing.CHAIN_REACTION));
	}

	private static void vampire(ServerLevel arena, ServerPlayer p, Held h, Mob mob, long clock) {
		if (h.healSecond < 0 || clock - h.healSecond >= 20) {
			h.healSecond = clock;
			h.heals = 0;
		}
		if (h.heals >= Math.max(1, AuraConfig.WAVES_BLESSING_VAMPIRE_MAX_PER_SECOND)) return;
		h.heals++;
		p.heal((float) (AuraConfig.WAVES_BLESSING_VAMPIRE_HEAL * h.stacks(Blessing.VAMPIRE)));
		// three threads drawn out of the body, curling into you
		Vec3 from = AuraFx.chest(mob);
		for (int step = 0; step < 6; step++) {
			double f = step / 5.0;
			AuraFx.later(p.getServer(), step, () -> {
				if (!AuraFx.alive(p) || p.level() != arena) return;
				Vec3 to = AuraFx.chest(p).subtract(0, 0.35, 0);
				Vec3 d = to.subtract(from);
				Vec3 side = d.cross(new Vec3(0, 1, 0));
				side = side.lengthSqr() < 1.0e-4 ? new Vec3(1, 0, 0) : side.normalize();
				for (int k = -1; k <= 1; k++) {
					for (int i = 0; i < 3; i++) {
						double t = Math.max(0, f - i * 0.06), bow = Math.sin(t * Math.PI);
						Vec3 at = from.add(d.scale(t)).add(side.scale(k * 0.55 * bow)).add(0, 0.35 * bow * (1 - Math.abs(k)), 0);
						AuraFx.particles(arena, AuraFx.dust(i == 0 ? 0xFF3048 : Blessing.VAMPIRE.rgb, 0.9f - i * 0.2f), at.x, at.y, at.z, 1, 0, 0, 0, 0);
					}
				}
			});
		}
		AuraFx.sound(arena, p, AuraSounds.WAVE_BLESSING_VAMPIRE.value(), 0.5f, 1f);
	}

	/** The mob goes off a moment after it dies; the hits run out from it like a chain. Never sets off another one. */
	private static void blast(ServerLevel arena, Waves.Run run, ServerPlayer p, Vec3 at, int stacks) {
		AuraFx.later(p.getServer(), 3, () -> {
			if (Match.waveRun() != run || !AuraFx.alive(p)) return;
			double r = Math.max(0.5, AuraConfig.WAVES_BLESSING_CHAIN_RADIUS);
			AuraFx.particles(arena, ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0, 0, 0, 0);
			AuraFx.ring(arena, at.x, at.y - 0.3, at.z, r * 0.5, AuraFx.dust(Blessing.CHAIN_REACTION.rgb, 1.4f), 14);
			AuraFx.particles(arena, ParticleTypes.FLAME, at.x, at.y, at.z, 10, 0.2, 0.2, 0.2, 0.09);
			arena.playSound(null, at.x, at.y, at.z, AuraSounds.WAVE_BLESSING_CHAIN.value(), net.minecraft.sounds.SoundSource.PLAYERS, 0.6f, 0.95f + arena.random.nextFloat() * 0.2f);
			var hurt = new DamageSource(arena.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)
					.getHolderOrThrow(net.minecraft.world.damagesource.DamageTypes.PLAYER_EXPLOSION), null, p);
			float damage = (float) (AuraConfig.WAVES_BLESSING_CHAIN_DAMAGE * stacks);
			for (Mob m : arena.getEntitiesOfClass(Mob.class, new AABB(at, at).inflate(r), m -> m.isAlive() && Waves.isWaveMob(m))) {
				Vec3 c = AuraFx.chest(m);
				if (c.distanceTo(at) > r + m.getBbWidth() / 2) continue;
				AuraFx.line(arena, at, c, AuraFx.dust(Blessing.CHAIN_REACTION.rgb, 0.9f), 6);
				AuraFx.particles(arena, ParticleTypes.SMALL_FLAME, c.x, c.y, c.z, 8, 0.15, 0.2, 0.15, 0.05);
				boolean was = blasting;
				blasting = true;
				try {
					// it counts whatever else just hit, and leaves your next hit its own
					m.invulnerableTime = 0;
					m.hurt(hurt, damage);
					m.invulnerableTime = 0;
				} finally {
					blasting = was;
				}
			}
		});
	}

	@Override
	public boolean saves(ServerPlayer p, Waves.Run run, DamageSource source) {
		Held h = state(run).players.get(p.getUUID());
		if (h == null || !h.has(Blessing.SECOND_WIND) || h.windUsed) return false;
		h.windUsed = true;
		p.setHealth((float) Math.max(1, p.getMaxHealth() * clamp01(AuraConfig.WAVES_BLESSING_WIND_HEALTH)));
		p.invulnerableTime = 20;
		p.clearFire();
		ServerLevel level = p.serverLevel();
		Vec3 c = p.position();
		double r = Math.max(1, AuraConfig.WAVES_BLESSING_WIND_RADIUS);
		for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(r), Waves::isWaveMob)) {
			Vec3 away = m.position().subtract(c).multiply(1, 0, 1);
			away = away.lengthSqr() < 1.0e-4 ? new Vec3(1, 0, 0) : away.normalize();
			double push = 1.5 * (1 - Math.min(1, m.distanceTo(p) / (r * 1.6)));
			m.setDeltaMovement(away.x * push, 0.42, away.z * push);
			m.hurtMarked = true;
		}
		for (int step = 0; step < 8; step++) {
			double rr = r * (step + 1) / 8;
			int st = step;
			AuraFx.later(p.getServer(), step, () -> {
				AuraFx.ring(level, c.x, c.y + 0.2 + 0.5 * Math.sin(st / 7.0 * Math.PI), c.z, rr, AuraFx.dust(st % 2 == 0 ? Blessing.SECOND_WIND.rgb : 0xFFF2C0, 1.8f), (int) (rr * 9) + 8);
				if (st % 2 == 0) AuraFx.ring(level, c.x, c.y + 0.1, c.z, rr, ParticleTypes.CLOUD, (int) (rr * 3) + 4);
			});
		}
		AuraFx.particles(level, ParticleTypes.TOTEM_OF_UNDYING, c.x, c.y + 1, c.z, 40, 0.4, 0.6, 0.4, 0.35);
		AuraFx.helix(p, AuraFx.dust(Blessing.SECOND_WIND.rgb, 1.2f), 16, 0.8, 2.2);
		level.playSound(null, c.x, c.y, c.z, AuraSounds.WAVE_BLESSING_WIND.value(), net.minecraft.sounds.SoundSource.PLAYERS, 1.2f, 1f);
		ArenaFx.title(p, Component.literal("Second Wind").withStyle(st -> st.withColor(Blessing.SECOND_WIND.rgb).withBold(true)), Component.literal("Used up for this run").withStyle(ChatFormatting.GRAY));
		for (ServerPlayer o : party(p.getServer(), run)) if (o != p) o.sendSystemMessage(Component.literal("✦ " + p.getGameProfile().getName() + " got a Second Wind").withStyle(st -> st.withColor(Blessing.SECOND_WIND.rgb)));
		return true;
	}

	@Override
	public int cooldown(ServerPlayer player, Waves.Run run, AuraAbilities.Ability ability, int ticks) {
		Held h = state(run).players.get(player.getUUID());
		if (h == null || h.stacks.isEmpty()) return ticks;
		double f = quick(h) * h.wild.factor(ability);
		if (h.has(Blessing.QUICK_HANDS)) fx(player, "flick" + FIELD + ability.name());
		return f == 1.0 ? ticks : Math.max(1, (int) Math.round(ticks * f));
	}

	private static double quick(Held h) {
		return Math.max(0.1, 1 - AuraConfig.WAVES_BLESSING_QUICK_HANDS * h.stacks(Blessing.QUICK_HANDS));
	}

	/** A Mage spell's price for this player (1 = as always): Quick Hands, and Wild Magic where the spell has no cooldown to change. */
	public static double costFactor(ServerPlayer p, AuraAbilities.Ability ability) {
		if (Match.waveRun() == null) return 1;
		Held h = heldNow(p);
		if (h == null || h.stacks.isEmpty()) return 1;
		return quick(h) * (Ultimates.auraOf(ability) != null ? 1 : h.wild.factor(ability));
	}

	/** A Mage cast something (Mage.casted): the Quick Hands flick, at the mana bar. */
	public static void spellCast(ServerPlayer p) {
		Held h = Match.waveRun() == null ? null : heldNow(p);
		if (h != null && h.has(Blessing.QUICK_HANDS) && AuraFx.ready(p, "wave_flick", 4)) fx(p, "flick" + FIELD + "MANA");
	}

	/** Echo: a tap cast of {@code ability} went off; {@code again} casts it once more ({@link WaveEcho}). */
	public static void tapCast(ServerPlayer p, AuraAbilities.Ability ability, Runnable again) {
		Waves.Run run = Match.waveRun();
		Held h = run == null ? null : heldNow(p);
		if (h == null || !h.has(Blessing.ECHO)) return;
		if (++h.taps < Math.max(1, AuraConfig.WAVES_BLESSING_ECHO_EVERY)) return;
		h.taps = 0;
		AuraFx.later(p.getServer(), Math.max(1, AuraConfig.WAVES_BLESSING_ECHO_DELAY_TICKS), () -> {
			if (Match.waveRun() != run || !AuraFx.alive(p) || !p.isAlive() || p.isSpectator() || Duel.holdsStill(p)) return;
			ghost(p);
			AuraFx.sound(p.serverLevel(), p, AuraSounds.WAVE_BLESSING_ECHO.value(), 0.8f, 1f);
			WaveEcho.as((float) clamp01(AuraConfig.WAVES_BLESSING_ECHO_DAMAGE), again);
		});
	}

	/** The one who casts the echo: your outline in pale light, half a step back and to the side. */
	private static void ghost(ServerPlayer p) {
		ServerLevel level = p.serverLevel();
		double yaw = Math.toRadians(p.getYRot());
		Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw)), back = new Vec3(Math.sin(yaw), 0, -Math.cos(yaw));
		Vec3 o = p.position().add(right.scale(0.9)).add(back.scale(0.5));
		var pale = AuraFx.dust(0xDCE8FF, 0.9f);
		var blue = AuraFx.dust(Blessing.ECHO.rgb, 0.9f);
		for (int i = 0; i < 8; i++) {
			double y = 0.1 + i * 0.1;
			point(level, o, right, 0.13, y, pale);
			point(level, o, right, -0.13, y, blue);
		}
		for (int i = 0; i < 6; i++) {
			double y = 0.85 + i * 0.12;
			point(level, o, right, 0.25, y, blue);
			point(level, o, right, -0.25, y, pale);
		}
		for (int i = 0; i < 8; i++) {
			double a = Math.PI * 2 * i / 8;
			point(level, o, right, Math.cos(a) * 0.22, 1.72 + Math.sin(a) * 0.22, pale);
		}
		// the arm it casts with
		Vec3 look = p.getLookAngle();
		for (int i = 1; i <= 5; i++) {
			Vec3 at = o.add(right.scale(-0.3)).add(0, 1.35, 0).add(look.scale(i * 0.14));
			AuraFx.particles(level, blue, at.x, at.y, at.z, 1, 0, 0, 0, 0);
		}
	}

	private static void point(ServerLevel level, Vec3 o, Vec3 right, double side, double y, net.minecraft.core.particles.ParticleOptions dust) {
		AuraFx.particles(level, dust, o.x + right.x * side, o.y + y, o.z + right.z * side, 1, 0, 0, 0, 0);
	}

	// ---------------------------------------------------------------
	// What sits on the player
	// ---------------------------------------------------------------

	private static void glass(ServerPlayer p, Held h) {
		var health = p.getAttribute(Attributes.MAX_HEALTH);
		if (health == null || health.getModifier(GLASS_ID) != null || !h.has(Blessing.GLASS_CANNON)) return;
		health.addTransientModifier(new AttributeModifier(GLASS_ID, -clamp01(AuraConfig.WAVES_BLESSING_GLASS_HEALTH), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
	}

	private static void speed(ServerPlayer p, int stacks) {
		var speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) return;
		speed.removeModifier(MOMENTUM_ID);
		if (stacks > 0) speed.addTransientModifier(new AttributeModifier(MOMENTUM_ID, stacks * AuraConfig.WAVES_BLESSING_MOMENTUM_STEP, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
	}

	private static void momentum(ServerPlayer p, Held h, long clock) {
		if (h.momentum == 0 || clock < h.momentumUntil) return;
		h.momentum = 0;
		speed(p, 0);
	}

	/** Takes everything a blessing put on this player off again, and clears their screen. Safe any time (also on login). */
	public static void restore(ServerPlayer p) {
		var health = p.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) health.removeModifier(GLASS_ID);
		speed(p, 0);
	}

	private static void drop(ServerPlayer p) {
		restore(p);
		fx(p, "clear");
		NetworkHandler.sendFx(p, FxPacket.WILD_MAGIC, p.getId(), "clear");
	}

	// ---------------------------------------------------------------
	// Lifecycle
	// ---------------------------------------------------------------

	@Override
	public void onWaveReset(ServerLevel arena, Waves.Run run) {
		// a retry keeps the blessings (and a used Second Wind stays used); only the kill streak is this wave's
		for (var e : state(run).players.entrySet()) {
			e.getValue().momentum = 0;
			ServerPlayer p = online(arena == null ? null : arena.getServer(), e.getKey());
			if (p != null) speed(p, 0);
		}
	}

	@Override
	public void onJoin(ServerPlayer player, Waves.Run run) {
		state(run).held(player);
	}

	@Override
	public void onLeave(ServerPlayer player, Waves.Run run) {
		// the place in the party stays taken, so the others' offers don't change
		if (state(run).players.remove(player.getUUID()) != null) WaveWildMagic.pricesChanged(player);
		drop(player);
		for (ServerPlayer o : party(player.getServer(), run)) fx(o, "gone" + FIELD + player.getUUID());
	}

	@Override
	public void onEnd(MinecraftServer server, ServerLevel arena, Waves.Run run) {
		State s = state(run);
		List<ServerPlayer> were = new ArrayList<>();
		for (UUID id : s.players.keySet()) {
			ServerPlayer p = online(server, id);
			if (p != null) were.add(p);
		}
		s.players.clear();
		for (ServerPlayer p : were) {
			drop(p);
			WaveWildMagic.pricesChanged(p);
		}
	}
}
