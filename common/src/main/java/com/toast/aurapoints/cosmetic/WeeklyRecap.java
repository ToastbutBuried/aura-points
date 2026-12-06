package com.toast.aurapoints.cosmetic;

import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.server.level.ServerPlayer;

import java.time.LocalDate;

/**
 * Weekly recap (5.76 W8): what a player did in a week (casts, chains, kills, best DPS, Aura earned, Mastery XP,
 * reactions, team combos, weekly challenges done), shown as a card (client/WeeklyRecapCard, FxPacket.WEEKLY_RECAP)
 * on their first login after the week ended (Monday 00:00 server time, the same weeks as {@link Weekly}).
 * Own counters per week in AuraPlayerData (vanilla stats stop counting in the arena, these do not). The week rolls
 * over in {@link #roll}, called before {@link Weekly} resets its done bits so they can still be read.
 */
public final class WeeklyRecap {

	private WeeklyRecap() {
	}

	public static final int CASTS = 0, CHAINS = 1, KILLS = 2, AURA = 3, MXP = 4, REACTIONS = 5, COMBOS = 6, DPS_TENTHS = 7, COUNT = 8;
	private static final String[] KEYS = {"casts", "chains", "kills", "aura", "mxp", "reactions", "combos", "dps"};
	/** Ticks after login before the card goes out (after the join messages and the changelog). */
	private static final int LOGIN_DELAY = 200;

	private static AuraPlayerData data(ServerPlayer p) {
		return p.getServer() == null ? null : AuraState.get(p.getServer()).getOrCreate(p.getUUID());
	}

	/** Counts {@code amount} of {@code what} for this week. */
	public static void add(ServerPlayer p, int what, int amount) {
		if (amount <= 0 || p == null || com.toast.aurapoints.shim.Platform.get().isFakePlayer(p)) return;
		AuraPlayerData d = data(p);
		if (d == null) return;
		roll(d);
		d.recap[what] = (int) Math.min(Integer.MAX_VALUE, (long) d.recap[what] + amount);
		AuraState.get(p.getServer()).markDirty();
	}

	/** A Training Hall DPS result: keeps the week's best. */
	public static void dps(ServerPlayer p, double dps) {
		AuraPlayerData d = data(p);
		if (d == null || com.toast.aurapoints.shim.Platform.get().isFakePlayer(p)) return;
		roll(d);
		d.recap[DPS_TENTHS] = Math.max(d.recap[DPS_TENTHS], (int) Math.round(dps * 10));
		AuraState.get(p.getServer()).markDirty();
	}

	/**
	 * A new week: last week's counters (and how many weekly challenges were done in it) become the recap to show,
	 * the counters start again. A week with nothing in it shows nothing.
	 */
	public static void roll(AuraPlayerData d) {
		long week = Weekly.week();
		if (d.recapWeek == week) return;
		boolean any = false;
		for (int v : d.recap) any |= v > 0;
		int done = d.weeklyWeek == d.recapWeek ? Integer.bitCount(d.weeklyDone) : 0;
		if (d.recapWeek != Long.MIN_VALUE && (any || done > 0)) {
			System.arraycopy(d.recap, 0, d.recapLast, 0, COUNT);
			d.recapLastWeek = d.recapWeek;
			d.recapLastDone = done;
			d.recapPending = true;
		}
		java.util.Arrays.fill(d.recap, 0);
		d.recapWeek = week;
	}

	/** Called by Weekly right before it starts a new week of challenges. */
	static void beforeWeeklyReset(AuraPlayerData d) {
		roll(d);
	}

	public static void onLogin(ServerPlayer p) {
		AuraPlayerData d = data(p);
		if (d == null) return;
		roll(d);
		if (!d.recapPending || p.getServer() == null) return;
		AuraFx.later(p.getServer(), LOGIN_DELAY, () -> {
			if (!AuraFx.alive(p) || !d.recapPending) return;
			send(p, d);
			d.recapPending = false;
			AuraState.get(p.getServer()).markDirty();
		});
	}

	/** The card text, see FxPacket.WEEKLY_RECAP. */
	static void send(ServerPlayer p, AuraPlayerData d) {
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < COUNT; i++) b.append(KEYS[i]).append('=').append(d.recapLast[i]).append('\u001F');
		b.append("weekly=").append(d.recapLastDone).append('\u001F');
		b.append("all=").append(d.recapLastDone >= 3 ? 1 : 0).append('\u001F');
		b.append("week=").append(LocalDate.ofEpochDay(d.recapLastWeek));
		NetworkHandler.sendFx(p, FxPacket.WEEKLY_RECAP, 1, b.toString());
	}

	/** /auradev weeklyrecap: shows the card now with this week's numbers so far (the real one is untouched). */
	public static void devShow(ServerPlayer p) {
		AuraPlayerData d = data(p);
		if (d == null) return;
		roll(d);
		int[] keep = d.recapLast.clone();
		long keepWeek = d.recapLastWeek;
		int keepDone = d.recapLastDone;
		System.arraycopy(d.recap, 0, d.recapLast, 0, COUNT);
		d.recapLastWeek = d.recapWeek;
		d.recapLastDone = d.weeklyWeek == d.recapWeek ? Integer.bitCount(d.weeklyDone) : 0;
		send(p, d);
		System.arraycopy(keep, 0, d.recapLast, 0, COUNT);
		d.recapLastWeek = keepWeek;
		d.recapLastDone = keepDone;
	}
}
