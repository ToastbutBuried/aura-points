package com.toast.aurapoints.arena;

import com.toast.aurapoints.AuraCurrency;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Buying a lost wave again (5.88.0). Everyone is down: Match asks for WAVES_RETRY_SECONDS whether the party wants the
 * same wave once more, for the run's next price (WAVES_RETRY_PRICES). Players chip in, the price is split over those
 * who did ({@link #split}), each of them confirms their exact share, and all pay in one go or nobody does
 * ({@link #pay}). Any change to who pays what throws every confirmation away. A bought wave that a normal server stop
 * or an owner cuts short is paid back ({@link #refund}).
 */
final class WaveRetry {

	private WaveRetry() {
	}

	/** Everyone who chipped in has confirmed, but someone hasn't answered yet: they get this long to join in. */
	private static final int SETTLE_TICKS = 8 * 20;
	/** From the payment to the wave starting over: coins, then the pillars of light. */
	static final int RISE_TICKS = 70;

	static final class State {
		/** Retries bought in this run. */
		int used;
		// ---- the open question
		boolean asking, rising;
		int price;
		/** Everyone in the run when it was overrun (the score is theirs if it ends here). */
		final Map<UUID, String> roster = new LinkedHashMap<>();
		/** Who chips in, in the order they did. */
		final List<UUID> in = new ArrayList<>();
		final Set<UUID> declined = new HashSet<>();
		final Set<UUID> confirmed = new HashSet<>();
		/** What each of them pays; empty while they can't cover the price together. */
		Map<UUID, Integer> shares = Map.of();
		int settle = -1;
		// ---- the wave that was bought
		/** Who paid what for the wave being fought again; empty once it's cleared or lost. */
		final Map<UUID, Integer> paid = new LinkedHashMap<>();
	}

	static State state(Waves.Run run) {
		return run.state(State.class, State::new);
	}

	// ---------------------------------------------------------------
	// The price and its split
	// ---------------------------------------------------------------

	/** The prices, from the config text; anything that isn't a whole number above 0 is skipped. */
	static List<Integer> prices() {
		List<Integer> out = new ArrayList<>();
		for (String s : AuraConfig.WAVES_RETRY_PRICES == null ? new String[0] : AuraConfig.WAVES_RETRY_PRICES.split("[,;\\s]+")) {
			try {
				int n = Integer.parseInt(s.trim());
				if (n > 0) out.add(n);
			} catch (NumberFormatException e) {
				// a typo in the config: that price is left out
			}
		}
		return out;
	}

	/**
	 * Splits {@code price} over these balances: evenly, but whoever can't afford an even share gives all they have and
	 * the others share the rest. Odd Aura go to the first ones. Null when they can't cover it together.
	 */
	static int[] split(int price, int[] balances) {
		long total = 0;
		for (int b : balances) total += Math.max(0, b);
		if (price <= 0 || balances.length == 0 || total < price) return null;
		Integer[] order = new Integer[balances.length];
		for (int i = 0; i < order.length; i++) order[i] = i;
		// the poorest first; of equals the last one to join, so the first ones carry the odd Aura
		java.util.Arrays.sort(order, (a, b) -> balances[a] != balances[b] ? Integer.compare(balances[a], balances[b]) : Integer.compare(b, a));
		int[] out = new int[balances.length];
		int rest = price;
		for (int k = 0; k < order.length; k++) {
			int share = Math.min(Math.max(0, balances[order[k]]), rest / (order.length - k));
			out[order[k]] = share;
			rest -= share;
		}
		return rest == 0 ? out : null;
	}

	// ---------------------------------------------------------------
	// The question
	// ---------------------------------------------------------------

	/** Everyone is down. True = the party is asked; false = the run is over. */
	static boolean open(MinecraftServer server, ServerLevel arena, Waves.Run run, Map<UUID, String> players, List<ServerPlayer> here) {
		State s = state(run);
		s.paid.clear(); // a bought wave was fought and lost: that Aura is gone
		if (!AuraConfig.WAVES_RETRY_ENABLED || run.weekly || arena == null || here.isEmpty()) return false;
		List<Integer> prices = prices();
		if (s.used >= prices.size()) {
			if (s.used > 0) for (ServerPlayer p : here) p.sendSystemMessage(Component.literal("No retries left in this run.").withStyle(ChatFormatting.GRAY));
			return false;
		}
		int price = prices.get(s.used);
		long party = 0;
		for (ServerPlayer p : here) party += Math.max(0, AuraCurrency.get(p));
		if (party < price) {
			for (ServerPlayer p : here) p.sendSystemMessage(Component.literal("A retry costs " + price + " Aura and the party has " + party + " together.").withStyle(ChatFormatting.GRAY));
			return false;
		}
		s.asking = true;
		s.rising = false;
		s.price = price;
		s.roster.clear();
		s.roster.putAll(players);
		s.in.clear();
		s.declined.clear();
		s.confirmed.clear();
		s.shares = Map.of();
		s.settle = -1;
		int secs = seconds();
		for (ServerPlayer p : here) {
			ArenaFx.title(p, Component.literal("OVERRUN").withStyle(ChatFormatting.RED, ChatFormatting.BOLD),
					Component.literal("Retry wave " + run.wave + "? Open the chat").withStyle(ChatFormatting.GOLD));
			p.sendSystemMessage(Component.literal("☠ Everyone is down. ").withStyle(ChatFormatting.RED)
					.append(Component.literal("Retry wave " + run.wave + " for " + price + " Aura? ").withStyle(ChatFormatting.GOLD))
					.append(button("[Chip in]", ChatFormatting.GREEN, "/aura arena match retry in", "Share the price. Nothing is paid before you confirm your share."))
					.append(Component.literal(" "))
					.append(button("[No]", ChatFormatting.RED, "/aura arena match retry no", "You don't pay. If the others do, you get up too.")));
			p.sendSystemMessage(Component.literal("  " + secs + "s. The same wave again, blessings and twists stay. Those who don't pay get up too; the run sets no record after a retry.").withStyle(ChatFormatting.GRAY));
			AuraFx.sound(p.serverLevel(), p, AuraSounds.WAVE_RETRY_ASK.value(), 1f, 1f);
		}
		return true;
	}

	static int seconds() {
		return Math.max(5, AuraConfig.WAVES_RETRY_SECONDS);
	}

	/** /aura arena match retry in */
	static int chipIn(ServerPlayer player, Waves.Run run, List<ServerPlayer> here) {
		State s = state(run);
		UUID id = player.getUUID();
		if (s.in.contains(id)) return say(player, "You're in already." + (s.shares.containsKey(id) ? " Confirm your " + s.shares.get(id) + " Aura." : ""));
		if (AuraCurrency.get(player) <= 0) return say(player, "You have no Aura to chip in. If the others pay, you get up too.");
		s.in.add(id);
		s.declined.remove(id);
		for (ServerPlayer p : here) AuraFx.sound(p.serverLevel(), p, AuraSounds.WAVE_CHIP_IN.value(), 0.8f, 1f);
		AuraFx.burst(player.serverLevel(), player.getX(), player.getY() + 1, player.getZ(), AuraFx.dust(0xFFC83D, 1.2f), 12, 0.4, 0);
		reshare(s, here, player.getGameProfile().getName() + " chips in.");
		return 1;
	}

	/** /aura arena match retry no: out of it (also after chipping in or confirming). */
	static int decline(ServerPlayer player, Waves.Run run, List<ServerPlayer> here) {
		State s = state(run);
		UUID id = player.getUUID();
		if (!s.declined.add(id)) return say(player, "You said no already. You can still chip in.");
		if (s.in.remove(id)) reshare(s, here, player.getGameProfile().getName() + " doesn't pay after all.");
		else for (ServerPlayer p : here) p.sendSystemMessage(Component.literal(player.getGameProfile().getName() + " doesn't chip in.").withStyle(ChatFormatting.GRAY));
		return 1;
	}

	/** /aura arena match retry confirm N: only counts when N is their share right now (an old button can't agree to a new price). */
	static int confirm(ServerPlayer player, Waves.Run run, List<ServerPlayer> here, int amount) {
		State s = state(run);
		UUID id = player.getUUID();
		if (!s.in.contains(id)) return say(player, "Chip in first: /aura arena match retry in");
		Integer share = s.shares.get(id);
		if (share == null) return say(player, "Not enough Aura chipped in yet.");
		if (amount != share) {
			askShare(player, s);
			return say(player, "The shares have changed: yours is " + share + " Aura now.");
		}
		if (AuraCurrency.get(player) < share) return say(player, "You don't have " + share + " Aura any more.");
		if (!s.confirmed.add(id)) return say(player, "You confirmed already.");
		for (ServerPlayer p : here) {
			p.sendSystemMessage(Component.literal("✔ " + player.getGameProfile().getName() + " pays " + share + " Aura (" + s.confirmed.size() + "/" + s.in.size() + " confirmed)").withStyle(ChatFormatting.GREEN));
			AuraFx.sound(p.serverLevel(), p, AuraSounds.WAVE_CHIP_IN.value(), 0.9f, 1.15f);
		}
		return 1;
	}

	/** They left the run (or the server) while it was asked. */
	static void left(Waves.Run run, UUID id, String name, List<ServerPlayer> here) {
		State s = state(run);
		if (!s.asking) return;
		s.declined.remove(id);
		if (s.in.remove(id)) reshare(s, here, name + " is gone.");
	}

	private static int say(ServerPlayer player, String why) {
		player.sendSystemMessage(Component.literal(why).withStyle(ChatFormatting.YELLOW));
		return 0;
	}

	/** New shares from the balances as they are now. Every confirmation is void and everyone sees their new share. */
	private static void reshare(State s, List<ServerPlayer> here, String why) {
		s.confirmed.clear();
		s.settle = -1;
		s.shares = Map.of();
		int[] balances = new int[s.in.size()];
		long total = 0;
		for (int i = 0; i < balances.length; i++) {
			ServerPlayer p = find(here, s.in.get(i));
			balances[i] = p == null ? 0 : AuraCurrency.get(p);
			total += Math.max(0, balances[i]);
		}
		int[] split = split(s.price, balances);
		if (split != null) {
			Map<UUID, Integer> shares = new LinkedHashMap<>();
			for (int i = 0; i < split.length; i++) shares.put(s.in.get(i), split[i]);
			s.shares = shares;
		}
		for (ServerPlayer p : here) {
			p.sendSystemMessage(Component.literal("⛁ " + why + (split == null ? " " + Math.max(0, s.price - total) + " Aura still missing." : "")).withStyle(ChatFormatting.GOLD));
			askShare(p, s);
		}
	}

	private static void askShare(ServerPlayer p, State s) {
		Integer share = s.shares.get(p.getUUID());
		if (share == null) return;
		p.sendSystemMessage(Component.literal("  Your share: ").withStyle(ChatFormatting.GRAY)
				.append(Component.literal(share + " Aura ").withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD))
				.append(button("[Confirm " + share + "]", ChatFormatting.GREEN, "/aura arena match retry confirm " + share, "Pays " + share + " Aura once everyone has confirmed"))
				.append(Component.literal(" "))
				.append(button("[Out]", ChatFormatting.RED, "/aura arena match retry no", "You don't pay")));
	}

	enum Answer { WAIT, PAID, OVER }

	/** Every tick while it's asked. {@code here} = the players of the run who are online. */
	static Answer tick(MinecraftServer server, ServerLevel arena, Waves.Run run, List<ServerPlayer> here, int ticksLeft) {
		State s = state(run);
		if (here.isEmpty()) return Answer.OVER;
		// someone is gone, or can't pay their share any more: new shares, new confirmations
		boolean gone = s.in.removeIf(id -> find(here, id) == null);
		boolean poorer = false;
		for (var e : s.shares.entrySet()) {
			ServerPlayer p = find(here, e.getKey());
			if (p != null && AuraCurrency.get(p) < e.getValue()) poorer = true;
		}
		if (gone || poorer) reshare(s, here, gone ? "Someone is gone." : "Someone's Aura changed.");
		else if (s.shares.isEmpty() && !s.in.isEmpty() && covers(s, here)) reshare(s, here, "Enough Aura is there now.");

		boolean all = !s.shares.isEmpty() && s.confirmed.containsAll(s.in);
		boolean answered = true;
		for (ServerPlayer p : here) if (!s.in.contains(p.getUUID()) && !s.declined.contains(p.getUUID())) answered = false;
		if (all) {
			if (s.settle < 0) s.settle = SETTLE_TICKS;
			if (answered || s.settle-- <= 0 || ticksLeft <= 0) {
				if (pay(run, here)) return Answer.PAID;
				reshare(s, here, "The payment didn't go through, nobody paid.");
			}
		} else {
			s.settle = -1;
			if (answered && s.in.isEmpty()) return Answer.OVER; // everyone said no
		}
		if (ticksLeft <= 0) {
			for (ServerPlayer p : here) p.sendSystemMessage(Component.literal("Time's up, nobody paid.").withStyle(ChatFormatting.GRAY));
			return Answer.OVER;
		}
		if (ticksLeft % 5 == 0) panel(run, here, ticksLeft, false);
		if (ticksLeft <= 100 && ticksLeft % 20 == 0) for (ServerPlayer p : here) AuraFx.sound(p.serverLevel(), p, AuraSounds.NOTE_BLOCK_HAT.value(), 0.8f, 1f);
		return Answer.WAIT;
	}

	private static boolean covers(State s, List<ServerPlayer> here) {
		long total = 0;
		for (UUID id : s.in) {
			ServerPlayer p = find(here, id);
			if (p != null) total += Math.max(0, AuraCurrency.get(p));
		}
		return total >= s.price;
	}

	// ---------------------------------------------------------------
	// Paying
	// ---------------------------------------------------------------

	/** Takes every confirmed share at once. False = nothing was taken from anyone. */
	static boolean pay(Waves.Run run, List<ServerPlayer> here) {
		State s = state(run);
		if (!s.asking || s.rising || s.shares.isEmpty() || !s.shares.keySet().equals(new HashSet<>(s.in)) || !s.confirmed.containsAll(s.in)) return false;
		Map<ServerPlayer, Integer> before = new LinkedHashMap<>();
		long sum = 0;
		for (var e : s.shares.entrySet()) {
			ServerPlayer p = find(here, e.getKey());
			if (p == null || e.getValue() < 0) return false;
			int has = AuraCurrency.get(p);
			if (has < e.getValue()) return false;
			before.put(p, has);
			sum += e.getValue();
		}
		if (sum != s.price) return false;
		Map<ServerPlayer, Integer> taken = new LinkedHashMap<>();
		try {
			for (ServerPlayer p : before.keySet()) {
				int share = s.shares.get(p.getUUID());
				if (share > 0 && !AuraCurrency.take(p, share)) throw new IllegalStateException("balance changed");
				taken.put(p, share);
			}
		} catch (RuntimeException e) {
			AuraPoints.LOGGER.error("[arena] a retry payment failed, giving back what was taken", e);
			for (ServerPlayer p : taken.keySet()) AuraCurrency.set(p, before.get(p));
			return false;
		}
		s.asking = false;
		s.rising = true;
		s.used++;
		run.retried = true;
		s.paid.clear();
		s.paid.putAll(s.shares);
		AuraPoints.LOGGER.info("[arena] retry {} of wave {} bought for {} Aura: {}", s.used, run.wave, s.price, s.paid.values());
		return true;
	}

	/** The bought wave was cleared: the Aura is spent for good. */
	static void settled(Waves.Run run) {
		state(run).paid.clear();
	}

	/** The run is cut short (server stop, an owner's stop) before the bought wave was decided: whoever paid and is online gets it back. */
	static void refund(MinecraftServer server, Waves.Run run, java.util.function.Function<UUID, ServerPlayer> online) {
		if (run == null || server == null) return;
		State s = state(run);
		if (s.paid.isEmpty()) return;
		Map<UUID, Integer> back = new LinkedHashMap<>(s.paid);
		s.paid.clear(); // first, so it can't happen twice
		back.forEach((id, amount) -> {
			ServerPlayer p = online.apply(id);
			if (p == null || amount <= 0) return;
			// set, not add: this isn't Aura earned this week
			AuraCurrency.set(p, (int) Math.min(Integer.MAX_VALUE, (long) AuraCurrency.get(p) + amount));
			p.sendSystemMessage(Component.literal("⛁ The run was cut short: your " + amount + " Aura for the retry are back.").withStyle(ChatFormatting.GOLD));
			AuraPoints.LOGGER.info("[arena] gave {} their {} Aura for the retry back", p.getGameProfile().getName(), amount);
		});
	}

	// ---------------------------------------------------------------
	// Looks
	// ---------------------------------------------------------------

	private static final String US = "\u001F", RS = "\u001E";

	private static String rgb(MinecraftServer server, UUID id) {
		return Integer.toHexString(0xFFFFFF & ArenaFx.rgbOf(AuraState.get(server).getOrCreate(id).aura));
	}

	/** The panel on everyone's HUD: price, time, who pays what. */
	static void panel(Waves.Run run, List<ServerPlayer> here, int ticksLeft, boolean paused) {
		State s = state(run);
		if (!s.asking) return;
		for (ServerPlayer to : here) {
			StringBuilder b = new StringBuilder().append(s.price).append(US).append(run.wave).append(US).append(Math.max(0, ticksLeft)).append(US).append(seconds() * 20)
					.append(US).append(paused ? 1 : 0).append(US).append(Math.max(0, prices().size() - s.used - 1));
			for (ServerPlayer p : here) {
				UUID id = p.getUUID();
				int status = s.confirmed.contains(id) ? 2 : s.in.contains(id) ? 1 : s.declined.contains(id) ? 3 : 0;
				b.append(RS).append(p.getGameProfile().getName()).append(US).append(rgb(p.getServer(), id)).append(US).append(s.shares.getOrDefault(id, -1))
						.append(US).append(status).append(US).append(p == to ? 1 : 0);
			}
			NetworkHandler.sendFx(to, FxPacket.WAVE_RUN, 3, b.toString());
		}
	}

	static void hidePanel(List<ServerPlayer> here) {
		for (ServerPlayer p : here) NetworkHandler.sendFx(p, FxPacket.WAVE_RUN, 3, "");
	}

	/** Paid: the coins fly together on every screen and over the ring. */
	static void coins(ServerLevel arena, Waves.Run run, List<ServerPlayer> here) {
		State s = state(run);
		StringBuilder b = new StringBuilder().append(s.price);
		for (ServerPlayer p : here) {
			int amount = s.paid.getOrDefault(p.getUUID(), 0);
			if (amount > 0) b.append(RS).append(p.getGameProfile().getName()).append(US).append(rgb(p.getServer(), p.getUUID())).append(US).append(amount);
		}
		for (ServerPlayer p : here) {
			NetworkHandler.sendFx(p, FxPacket.WAVE_RUN, 4, b.toString());
			AuraFx.sound(arena, p, AuraSounds.WAVE_COINS.value(), 1f, 1f);
		}
	}

	/** {@code t} ticks after the payment: they rise in a pillar of light. */
	static void riseTick(ServerLevel arena, List<ServerPlayer> here, int t) {
		if (t == 24) for (ServerPlayer p : here) AuraFx.sound(arena, p, AuraSounds.WAVE_RISE.value(), 1f, 1f);
		if (t < 24 || t > 62) return;
		for (ServerPlayer p : here) {
			double x = p.getX(), y = p.getY(), z = p.getZ();
			int rgb = ArenaFx.rgbOf(AuraState.get(arena.getServer()).getOrCreate(p.getUUID()).aura);
			// the pillar: a ring of light that climbs, and its glow around the feet
			double up = (t - 24) / 38.0 * 7;
			for (int i = 0; i < 6; i++) {
				double a = t * 0.35 + i * Math.PI / 3;
				AuraFx.particles(arena, AuraFx.dust(0xFFF3C4, 1.6f), x + Math.cos(a) * 0.9, y + up, z + Math.sin(a) * 0.9, 1, 0, 0, 0, 0);
				AuraFx.particles(arena, AuraFx.dust(rgb, 1.3f), x - Math.cos(a) * 0.9, y + up * 0.6, z - Math.sin(a) * 0.9, 1, 0, 0, 0, 0);
			}
			if (t % 2 == 0) AuraFx.particles(arena, ParticleTypes.END_ROD, x, y + 0.2, z, 3, 0.5, 0.1, 0.5, 0.12);
			if (t == 62) {
				AuraFx.ring(arena, x, y + 0.1, z, 1.6, ParticleTypes.END_ROD, 14);
				AuraFx.burst(arena, x, y + 1.2, z, AuraFx.dust(rgb, 1.8f), 18, 0.5, 0);
			}
		}
	}

	// ---------------------------------------------------------------

	private static ServerPlayer find(List<ServerPlayer> here, UUID id) {
		for (ServerPlayer p : here) if (p.getUUID().equals(id)) return p;
		return null;
	}

	private static MutableComponent button(String text, ChatFormatting color, String command, String hover) {
		return Component.literal(text).withStyle(s -> s.withColor(color).withBold(true)
				.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
				.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hover))));
	}

	/** Dev tests. */
	static String debug(Waves.Run run) {
		State s = state(run);
		return "asking=" + s.asking + " price=" + s.price + " in=" + s.in.size() + " shares=" + s.shares.values() + " confirmed=" + s.confirmed.size() + " used=" + s.used + " paid=" + s.paid.values();
	}
}
