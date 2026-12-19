package com.toast.aurapoints.arena;

import com.toast.aurapoints.AuraCurrency;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.ability.Mage;
import com.toast.aurapoints.ability.Ultimates;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Wild Magic's values (the blessing is {@link WaveBlessings}'): every ability gets a random percent of its cooldown, or of
 * its mana price, for the rest of the run. The server rolls the whole set first and then tells the client to spin it
 * (client/WildMagicSpinner); the spin is only show. All players spin at once when everyone has picked their blessing,
 * then each says Ready or rerolls the whole set; the next wave waits for them, at most WAVES_WILD_READY_SECONDS.
 */
public final class WaveWildMagic {

	private WaveWildMagic() {
	}

	enum Phase { IDLE, SPINNING, ASKING }

	/** One player's Wild Magic. */
	static final class Wild {
		final Map<Ability, Integer> values = new EnumMap<>(Ability.class);
		boolean owned;
		int free;
		/** Counts the sets rolled; a reroll names the one it replaces, so a double click can't pay twice. */
		int set;
		Phase phase = Phase.IDLE;
		int ticks;
		/** Taken in this break: spins (or asks, when there is nothing new to spin) as soon as everyone has picked. */
		boolean wanted;

		double factor(Ability a) {
			return owned ? values.getOrDefault(a, 100) / 100.0 : 1;
		}
	}

	/** How long one ability takes in the first set and in a reroll, and the start and end round them: what the client plays too. */
	public static final int SPIN_TICKS = 90, REROLL_TICKS = 24, LEAD_TICKS = 10, TAIL_TICKS = 12;

	/** The length of a whole set in ticks. */
	public static int length(int abilities, boolean first) {
		return LEAD_TICKS + TAIL_TICKS + abilities * (first ? SPIN_TICKS : REROLL_TICKS);
	}

	static boolean isMage(ServerPlayer p) {
		return AuraState.get(p.getServer()).getOrCreate(p.getUUID()).aura == AuraType.MAGE;
	}

	/** What gets a value: the key abilities this player owns that cost something (a cooldown, or mana), and an awakened Ultimate. */
	static List<Ability> abilities(ServerPlayer p) {
		var data = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		List<Ability> out = new ArrayList<>();
		if (data.aura == null) return out;
		for (Ability a : data.aura.abilities(Branch.current(data))) {
			if (a.active && AuraAbilities.hasAbility(data, a) && (a.cooldownTicks() > 0 || Mage.cost(a) > 0)) out.add(a);
		}
		Ability ult = Ultimates.of(data.aura, Branch.current(data));
		if (ult != null && AuraAbilities.hasAbility(data, ult)) out.add(ult);
		return out;
	}

	/** The value an ability lands on. Steps of 5; a weekly run gives everyone the same ones. */
	static int roll(Random r, boolean ultimate) {
		int min = ultimate ? AuraConfig.WAVES_WILD_ULT_MIN : AuraConfig.WAVES_WILD_MIN;
		int max = Math.max(min, ultimate ? AuraConfig.WAVES_WILD_ULT_MAX : AuraConfig.WAVES_WILD_MAX);
		return Math.min(max, min + 5 * r.nextInt((max - min) / 5 + 1));
	}

	/** Chosen as a blessing (again): new free rerolls, and the spinner comes up once the picks are done. */
	static void taken(ServerPlayer p, Wild w) {
		w.owned = true;
		w.free += Math.max(0, AuraConfig.WAVES_WILD_FREE_REROLLS);
		w.wanted = true;
	}

	private static List<Ability> missing(ServerPlayer p, Wild w) {
		List<Ability> out = abilities(p);
		out.removeIf(w.values::containsKey);
		return out;
	}

	/** Still to spin, spinning, or not answered yet. */
	static boolean busy(ServerPlayer p, WaveBlessings.Held h) {
		Wild w = h.wild;
		return w.owned && (w.phase != Phase.IDLE || w.wanted || !missing(p, w).isEmpty());
	}

	static void tickBreak(Waves.Run run, WaveBlessings.State s, List<ServerPlayer> players, boolean picking) {
		for (ServerPlayer p : players) {
			Wild w = s.held(p).wild;
			if (!w.owned) continue;
			switch (w.phase) {
				case IDLE -> {
					if (picking) continue;
					// the first set, or an aura or branch switched to that has abilities without a value (those are free)
					List<Ability> fresh = missing(p, w);
					if (!fresh.isEmpty()) spin(run, p, w, fresh, true);
					else if (w.wanted) ask(run, p, w);
					w.wanted = false;
				}
				case SPINNING -> {
					if (--w.ticks <= 0) ask(run, p, w);
				}
				case ASKING -> {
					List<Ability> fresh = missing(p, w);
					if (!fresh.isEmpty()) spin(run, p, w, fresh, true);
					else if (--w.ticks <= 0) ready(p, w);
				}
			}
		}
		if (s.clock % 10 == 0) tellWaiting(s, players);
	}

	private static void tellWaiting(WaveBlessings.State s, List<ServerPlayer> players) {
		int all = 0, done = 0;
		for (ServerPlayer p : players) {
			Wild w = s.held(p).wild;
			if (!w.owned) continue;
			all++;
			if (w.phase == Phase.IDLE && !w.wanted) done++;
		}
		for (ServerPlayer p : players) {
			Wild w = s.held(p).wild;
			if (w.phase == Phase.ASKING) fx(p, "wait" + WaveBlessings.FIELD + done + WaveBlessings.FIELD + all + WaveBlessings.FIELD + w.ticks);
		}
	}

	/** Rolls {@code list} and starts the show. */
	private static void spin(Waves.Run run, ServerPlayer p, Wild w, List<Ability> list, boolean first) {
		w.set++;
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < list.size(); i++) {
			Ability a = list.get(i);
			Random r = run.weekly ? new Random(run.seed * 977L + w.set * 6151L + i * 389L) : new Random();
			if (run.weekly) r.nextInt(); // close seeds start alike
			int v = roll(r, Ultimates.auraOf(a) != null);
			w.values.put(a, v);
			sb.append(i > 0 ? "," : "").append(a.name()).append(':').append(v);
		}
		w.phase = Phase.SPINNING;
		w.ticks = length(list.size(), first);
		fx(p, "spin" + WaveBlessings.FIELD + w.set + WaveBlessings.FIELD + (first ? 1 : 0) + WaveBlessings.FIELD + (isMage(p) ? 1 : 0) + WaveBlessings.FIELD + sb);
		pricesChanged(p);
	}

	/** The show is over: Ready or Reroll? */
	private static void ask(Waves.Run run, ServerPlayer p, Wild w) {
		w.phase = Phase.ASKING;
		w.ticks = Math.max(1, AuraConfig.WAVES_WILD_READY_SECONDS) * 20;
		fx(p, "ask" + WaveBlessings.FIELD + w.set + WaveBlessings.FIELD + w.free + WaveBlessings.FIELD + price(run, w) + WaveBlessings.FIELD + w.ticks + WaveBlessings.FIELD + tags(p, w));
		MutableComponent line = Component.literal("✦ Wild Magic: ").withStyle(st -> st.withColor(WaveBlessings.Blessing.WILD_MAGIC.rgb).withBold(true));
		boolean comma = false;
		for (Ability a : abilities(p)) {
			int v = w.values.getOrDefault(a, 100);
			line.append(Component.literal((comma ? " · " : "") + a.displayName + " ").withStyle(st -> st.withColor(ChatFormatting.GRAY).withBold(false)))
					.append(Component.literal(v + "%").withStyle(st -> st.withColor(v < 100 ? ChatFormatting.GREEN : v > 100 ? ChatFormatting.RED : ChatFormatting.YELLOW).withBold(false)));
			comma = true;
		}
		p.sendSystemMessage(line);
		MutableComponent buttons = WaveBlessings.button("  [Ready] ", ChatFormatting.GREEN, "/aura arena match blessing ready", "Keep these values");
		int cost = price(run, w);
		if (cost >= 0) {
			buttons.append(WaveBlessings.button("[Reroll all: " + (cost == 0 ? w.free + " free" : cost + " Aura") + "]", ChatFormatting.LIGHT_PURPLE,
					"/aura arena match blessing reroll " + w.set, "New values for every ability; these ones are gone"));
		}
		p.sendSystemMessage(buttons);
	}

	/** Aura for the next reroll: 0 = a free one, -1 = not possible (a weekly run without free ones left). */
	private static int price(Waves.Run run, Wild w) {
		return w.free > 0 ? 0 : run.weekly ? -1 : Math.max(0, AuraConfig.WAVES_WILD_REROLL_AURA);
	}

	private static void ready(ServerPlayer p, Wild w) {
		close(p, w);
		fx(p, "done" + WaveBlessings.FIELD + tags(p, w));
	}

	/** The break is over (or the player is done): no question left open. */
	static void close(ServerPlayer p, Wild w) {
		if (!w.owned) return;
		w.phase = Phase.IDLE;
		w.wanted = false;
		fx(p, "tags" + WaveBlessings.FIELD + tags(p, w));
	}

	private static String tags(ServerPlayer p, Wild w) {
		StringBuilder sb = new StringBuilder();
		for (Ability a : abilities(p)) {
			if (w.values.containsKey(a)) sb.append(sb.length() > 0 ? "," : "").append(a.name()).append(':').append(w.values.get(a));
		}
		return sb.toString();
	}

	private static Wild mine(ServerPlayer p) {
		Waves.Run run = Match.waveRun();
		if (run == null || !Match.inWaves(p)) return null;
		WaveBlessings.Held h = WaveBlessings.state(run).players.get(p.getUUID());
		return h == null || !h.wild.owned || h.wild.phase == Phase.IDLE ? null : h.wild;
	}

	/** /aura arena match blessing ready */
	static int answerReady(ServerPlayer p) {
		Wild w = mine(p);
		if (w == null) return fail(p, "There's nothing to be ready for right now.");
		ready(p, w);
		return 1;
	}

	/** /aura arena match blessing seen SET: the player skipped through this set's show (the values are long decided). */
	static int answerSeen(ServerPlayer p, int set) {
		Wild w = mine(p);
		if (w == null || w.phase != Phase.SPINNING || w.set != set) return 0;
		w.ticks = 1;
		return 1;
	}

	/** /aura arena match blessing reroll SET: the whole set again, if SET is the one the player has in front of them. */
	static int answerReroll(ServerPlayer p, int set) {
		Wild w = mine(p);
		Waves.Run run = Match.waveRun();
		if (w == null) return fail(p, "You can reroll Wild Magic in the break after you got it.");
		if (set != w.set) return 0; // clicked twice: that set is gone already
		int cost = price(run, w);
		if (cost < 0) return fail(p, "A weekly run has only the free rerolls.");
		if (cost > 0 && !AuraCurrency.take(p, cost)) return fail(p, "A reroll costs " + cost + " Aura, you have " + AuraCurrency.get(p) + ".");
		if (cost == 0) w.free--;
		spin(run, p, w, abilities(p), false);
		return 1;
	}

	private static int fail(ServerPlayer p, String why) {
		p.sendSystemMessage(Component.literal(why).withStyle(ChatFormatting.RED));
		return 0;
	}

	private static void fx(ServerPlayer p, String text) {
		NetworkHandler.sendFx(p, FxPacket.WILD_MAGIC, p.getId(), text);
	}

	/** A Mage's HUD shows the new prices. */
	static void pricesChanged(ServerPlayer p) {
		if (p.getServer() != null && isMage(p)) Mage.sync(p, AuraState.get(p.getServer()).getOrCreate(p.getUUID()), true);
	}
}
