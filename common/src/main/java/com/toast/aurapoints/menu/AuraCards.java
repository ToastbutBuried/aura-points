package com.toast.aurapoints.menu;

import com.toast.aurapoints.AuraCommand;
import com.toast.aurapoints.AuraCurrency;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.ability.Mastery;
import com.toast.aurapoints.arena.Arena;
import com.toast.aurapoints.arena.Duel;
import com.toast.aurapoints.arena.Match;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * The aura and branch cards (5.89.0, FxPacket.CHOICE -> client/ChoiceScreen): /aura switch, /aura roll, /aura branch, the
 * Aura Book and the break after a Wave Survival boss (arena/WaveAuraPick). The server only sends what to show; a pick comes
 * back as the normal command, which checks and charges as ever.
 */
public final class AuraCards {

	private AuraCards() {
	}

	private static final char FIELD = '\u001F', CARD = '\u001E', PART = '\u001D';
	/** How a card stands: pickable, the one you have, or only to look at. */
	private static final int PICK = 0, YOURS = 1, LOCKED = 2;

	private static AuraPlayerData data(ServerPlayer p) {
		return AuraState.get(p.getServer()).getOrCreate(p.getUUID());
	}

	/** Yours and the auras to switch back to, plus the roll button. Without any there is nothing to choose: straight to the deck. */
	public static void auras(ServerPlayer p) {
		AuraPlayerData data = data(p);
		String hint = data.arenaRealAura != null || Duel.isIn(p) || Match.isIn(p) ? "Not during a duel, match or Wave Survival run." : "";
		List<String> cards = new ArrayList<>();
		for (AuraType t : AuraType.values()) {
			boolean yours = t == data.aura;
			if (!yours && !(t.rollable() && data.rolled.contains(t))) continue;
			cards.add(aura(data, t, yours ? YOURS : hint.isEmpty() ? PICK : LOCKED));
		}
		if (cards.isEmpty()) {
			AuraRoll.deck(p.createCommandSourceStack(), false);
			return;
		}
		// "price,auras left"; none left = the button is there but off, empty = no button
		String roll = hint.isEmpty() ? AuraRoll.price(data) + "," + AuraRoll.unrolled(data).size() : "";
		send(p, "aura", "menu", 0, AuraConfig.SWITCH_COST, roll, hint, data.aura, cards);
	}

	/** The break after a boss wave: the auras held before, free. */
	public static void waveAuras(ServerPlayer p, List<AuraType> unlocked, int ticks, boolean force) {
		AuraPlayerData data = data(p);
		List<String> cards = new ArrayList<>();
		for (AuraType t : unlocked) cards.add(aura(data, t, t == data.aura ? YOURS : PICK));
		send(p, "aura", force ? "wave!" : "wave", ticks, 0, "", "", data.aura, cards);
	}

	/** The card of a freshly rolled aura, for the end of the roll. */
	static String rolled(AuraPlayerData data, AuraType t) {
		return aura(data, t, YOURS);
	}

	private static String aura(AuraPlayerData data, AuraType t, int state) {
		int level = data.mastery.getOrDefault(t, 0);
		Branch branch = AuraConfig.BRANCHES_ENABLED && level >= AuraConfig.BRANCH_MASTERY_REQUIRED ? data.branches.get(t) : null;
		String sub = (level > 0 ? "Mastery " + Mastery.roman(level) : "No Mastery yet") + (branch == null ? "" : " · " + branch.displayName);
		List<String> keys = new ArrayList<>();
		for (AuraAbilities.Ability a : t.keySlots(branch)) keys.add(a.displayName);
		return card(t.id(), state, sub, AuraCommand.role(t) + "\n" + String.join(", ", keys));
	}

	/** True when there is something to choose between (or to look at) for the held aura. */
	public static boolean hasBranches(AuraPlayerData data) {
		return AuraConfig.BRANCHES_ENABLED && data.aura != null && !Branch.of(data.aura).isEmpty();
	}

	/** The held aura's branches; {@code ticks} 0 = no time limit (outside the boss break). */
	public static void branches(ServerPlayer p, boolean wave, int ticks) {
		AuraPlayerData data = data(p);
		String hint = Branch.blocker(data);
		if (hint == null) hint = !Arena.in(p) || Match.branchSwitchOpen(p) ? "" : "Pick your branch outside the arena, or in the break after a Wave Survival boss.";
		Branch mine = data.branches.get(data.aura);
		List<String> cards = new ArrayList<>();
		for (Branch b : Branch.of(data.aura)) {
			cards.add(card(b.id(), b == mine ? YOURS : hint.isEmpty() ? PICK : LOCKED, b.role, String.join("\n", b.description())));
		}
		if (Branch.hasDefault(data.aura)) {
			cards.add(card(Branch.DEFAULT_ID, mine == null ? YOURS : hint.isEmpty() ? PICK : LOCKED, "Your own spells", Branch.defaultKit(data.aura)));
		}
		Tutorial.visited(p, data, Tutorial.Step.BRANCHES);
		send(p, "branch", wave ? "wave" : "menu", ticks, Branch.firstPickFree(data) ? 0 : AuraConfig.BRANCH_SWITCH_COST, "", hint, data.aura, cards);
	}

	public static void time(ServerPlayer p, int ticks) {
		NetworkHandler.sendFx(p, FxPacket.CHOICE, 0, "time" + FIELD + ticks);
	}

	/** Takes the boss break's cards away (time up, the wave starts). Cards opened by hand stay. */
	public static void close(ServerPlayer p) {
		NetworkHandler.sendFx(p, FxPacket.CHOICE, 0, "close");
	}

	private static String card(String id, int state, String sub, String text) {
		return id + PART + state + PART + sub + PART + text;
	}

	private static void send(ServerPlayer p, String kind, String mode, int ticks, int price, String roll, String hint, AuraType aura, List<String> cards) {
		NetworkHandler.sendFx(p, FxPacket.CHOICE, 0, String.join(String.valueOf(FIELD), "open", kind, mode, String.valueOf(ticks), String.valueOf(AuraCurrency.get(p)),
				String.valueOf(price), roll, hint, aura == null ? "" : aura.id(), String.join(String.valueOf(CARD), cards)));
	}
}
