package com.toast.aurapoints.menu;

import com.toast.aurapoints.AuraCurrency;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.AuraStats;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.arena.AuraTrial;
import com.toast.aurapoints.arena.Duel;
import com.toast.aurapoints.arena.Match;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Rolling an aura as a card trick (FxPacket.ROLL -> client/RollDeck): the server shuffles a deck of the auras you never had
 * and keeps it to itself, you pull a card without knowing what it is, and that card is your aura. It is paid when the card is
 * pulled, so looking at the deck costs nothing. The order is only sent once the card is yours.
 */
public final class AuraRoll {

	private AuraRoll() {
	}

	private static final char FIELD = '\u001F';
	private static final Random RANDOM = new Random();
	/** From the pulled card to its face: the client plays to the same length (RollDeck.REVEAL). */
	public static final int REVEAL_TICKS = 50;
	/** A roll without picking (/aura roll confirm) shows the shuffle first. */
	private static final int SHUFFLE_TICKS = 36;
	/** A deck is never thinner than this; with fewer auras left, each is in it more than once (the same number of times). */
	private static final int MIN_CARDS = 7;

	private record Deck(List<AuraType> cards, boolean preview) {
	}

	private static final Map<UUID, Deck> DECKS = new HashMap<>();
	/** Whose card is turning right now, until when (milliseconds): a second pull would pay twice. */
	private static final Map<UUID, Long> TURNING = new HashMap<>();

	/** What a roll can still give: the rollable auras this player never had. */
	public static List<AuraType> unrolled(AuraPlayerData data) {
		List<AuraType> out = new ArrayList<>();
		for (AuraType type : AuraType.values()) if (type != data.aura && type.rollable() && !data.rolled.contains(type)) out.add(type);
		return out;
	}

	public static int price(AuraPlayerData data) {
		return data.freeRollUsed ? AuraConfig.REROLL_COST : 0;
	}

	/** Why this player can't roll now, or null. */
	private static String blocker(ServerPlayer player, AuraPlayerData data) {
		// same rule as /aura switch: a Wave Survival run holds the real aura in arenaRealAura and puts it back afterwards
		if (data.arenaRealAura != null || Duel.isIn(player) || Match.isIn(player)) return "Not during a duel, match or Wave Survival run.";
		if (unrolled(data).isEmpty()) {
			return data.freeRollUsed ? "You've had every aura. Switch back to one with /aura switch (" + AuraConfig.SWITCH_COST + " Aura)."
					: "There is no other aura to roll right now.";
		}
		return turning(player) ? "Your card is still turning." : null;
	}

	private static boolean turning(ServerPlayer player) {
		return TURNING.getOrDefault(player.getUUID(), 0L) > System.currentTimeMillis();
	}

	private static Deck shuffle(List<AuraType> auras, boolean preview) {
		List<AuraType> cards = new ArrayList<>();
		do cards.addAll(auras);
		while (cards.size() < MIN_CARDS);
		Collections.shuffle(cards, RANDOM);
		return new Deck(cards, preview);
	}

	private static int fail(CommandSourceStack source, String why) {
		source.sendFailure(Component.literal(why));
		return 0;
	}

	/** /aura roll deck: a fresh deck on the player's screen. {@code preview} (owners): the whole trick, and nothing changes. */
	public static int deck(CommandSourceStack source, boolean preview) {
		ServerPlayer player = source.getPlayer();
		if (player == null) return fail(source, "Only players can roll an aura.");
		AuraPlayerData data = AuraState.get(source.getServer()).getOrCreate(player.getUUID());
		String why = preview ? null : blocker(player, data);
		if (why != null) return fail(source, why);
		List<AuraType> auras = preview ? new ArrayList<>() : unrolled(data);
		if (preview) for (AuraType t : AuraType.values()) if (t.rollable()) auras.add(t);
		if (auras.isEmpty()) return fail(source, "There is no other aura to roll right now.");
		deal(player, data, shuffle(auras, preview));
		return 1;
	}

	private static void deal(ServerPlayer player, AuraPlayerData data, Deck deck) {
		DECKS.put(player.getUUID(), deck);
		NetworkHandler.sendFx(player, FxPacket.ROLL, 0, String.join(String.valueOf(FIELD), "deck", String.valueOf(deck.cards.size()),
				String.valueOf(deck.preview ? 0 : price(data)), String.valueOf(AuraCurrency.get(player)), deck.preview ? "1" : "0"));
	}

	/** /aura roll draw N: the card is pulled, paid and yours. {@code index} -1 = /aura roll confirm, any card. */
	public static int draw(CommandSourceStack source, int index) {
		ServerPlayer player = source.getPlayer();
		if (player == null) return fail(source, "Only players can roll an aura.");
		AuraState state = AuraState.get(source.getServer());
		AuraPlayerData data = state.getOrCreate(player.getUUID());
		Deck deck = DECKS.get(player.getUUID());
		boolean preview = deck != null && deck.preview && index >= 0;
		if (!preview) {
			String why = blocker(player, data);
			if (why != null) return fail(source, why);
			// no deck, or your auras changed since it was dealt: a new one, unseen like the old
			if (index < 0 || deck == null || deck.preview || !EnumSet.copyOf(deck.cards).equals(EnumSet.copyOf(unrolled(data)))) deck = shuffle(unrolled(data), false);
			int price = price(data);
			if (price > 0 && !AuraCurrency.take(player, price)) return fail(source, "A reroll costs " + price + " Aura - you have " + AuraCurrency.get(player) + ".");
		}
		boolean any = index < 0;
		if (any) deal(player, data, deck);
		index = any ? RANDOM.nextInt(deck.cards.size()) : Math.min(index, deck.cards.size() - 1);
		DECKS.remove(player.getUUID());
		AuraType rolled = deck.cards.get(index);
		int ticks = REVEAL_TICKS + (any ? SHUFFLE_TICKS : 0);
		StringBuilder order = new StringBuilder();
		for (AuraType t : deck.cards) order.append(order.isEmpty() ? "" : ",").append(t.id());
		NetworkHandler.sendFx(player, FxPacket.ROLL, ticks, String.join(String.valueOf(FIELD), "drawn", String.valueOf(index), order, AuraCards.rolled(data, rolled)));
		if (preview) return 1;

		// saved before the show: a disconnect in the middle loses nothing
		data.aura = rolled;
		data.rolled.add(rolled);
		data.freeRollUsed = true;
		state.markDirty();
		AuraAbilities.refreshBerserkerModifier(player, AuraAbilities.hasAbility(data, AuraAbilities.Ability.BERSERKER));
		TURNING.put(player.getUUID(), System.currentTimeMillis() + ticks * 50L);
		show(source.getServer(), player, rolled, ticks);
		return 1;
	}

	/** What everyone around sees while the card turns; the player has the sounds of the cards instead. */
	private static void show(MinecraftServer server, ServerPlayer player, AuraType rolled, int ticks) {
		AuraType[] all = AuraType.values();
		int frames = ticks / 2;
		others(player, AuraSounds.BEACON_ACTIVATE.value(), 0.8f, 1.6f);
		for (int i = 0; i < frames; i++) {
			AuraType shown = all[i % all.length];
			int frame = i;
			AuraFx.later(server, i * 2, () -> {
				if (!AuraFx.alive(player)) return;
				double y = player.getY() + 0.2 + 1.9 * frame / frames, r = 1.1 - 0.5 * frame / frames;
				for (int k = 0; k < 3; k++) {
					double a = frame * 0.9 + k * Math.PI * 2 / 3;
					AuraFx.particles(player.serverLevel(), AuraFx.dust(shown.rgb, 1.5f), player.getX() + Math.cos(a) * r, y, player.getZ() + Math.sin(a) * r, 2, 0.03, 0.03, 0.03, 0.0);
				}
				if (frame % 3 == 0) others(player, AuraSounds.AMETHYST_BLOCK_CHIME.value(), 0.6f, Math.min(2, 0.8f + frame * 0.04f));
			});
		}
		AuraFx.later(server, ticks, () -> {
			TURNING.remove(player.getUUID());
			if (AuraFx.alive(player)) {
				reveal(player, rolled);
				return;
			}
			// died meanwhile: no show, but the HUD, aura_type score, hook and advancement still catch up
			ServerPlayer respawned = server.getPlayerList().getPlayer(player.getUUID());
			if (respawned == null) return; // logged out: the login does it
			AuraPlayerData now = AuraState.get(server).getOrCreate(respawned.getUUID());
			AuraStats.grantAuraAdvancement(respawned, now);
			NetworkHandler.syncAura(respawned, now);
		});
	}

	private static void others(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
		player.serverLevel().playSound(player, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
	}

	/** The new aura in the world and in the chat. Its name is on the card, so there is no title. */
	private static void reveal(ServerPlayer player, AuraType rolled) {
		ServerLevel level = player.serverLevel();
		AuraPlayerData data = AuraState.get(player.getServer()).getOrCreate(player.getUUID());
		AuraStats.grantAuraAdvancement(player, data);
		NetworkHandler.syncAura(player, data);
		AuraFx.burst(level, player.getX(), player.getY() + 1.0, player.getZ(), AuraFx.dust(rolled.rgb, 2.0f), 60, 0.8, 0.0);
		AuraFx.burst(level, player.getX(), player.getY() + 1.0, player.getZ(), ParticleTypes.END_ROD, 25, 0.3, 0.15);
		AuraFx.burst(level, player.getX(), player.getY() + 1.0, player.getZ(), ParticleTypes.TOTEM_OF_UNDYING, 30, 0.4, 0.4);
		AuraFx.ring(level, player.getX(), player.getY() + 0.1, player.getZ(), 1.6, AuraFx.dust(rolled.rgb, 1.6f), 32);
		AuraFx.helix(player, AuraFx.dust(rolled.rgb, 1.3f), 24, 0.7, 2.4);
		others(player, AuraSounds.UI_TOAST_CHALLENGE_COMPLETE.value(), 0.8f, 1.0f);

		player.sendSystemMessage(Component.literal("You rolled the ").withStyle(ChatFormatting.GOLD)
				.append(Component.literal(rolled.displayName).withStyle(rolled.color, ChatFormatting.BOLD))
				.append(Component.literal(" aura!").withStyle(ChatFormatting.GOLD)));
		List<AuraAbilities.Ability> all = new ArrayList<>(rolled.abilities);
		all.addAll(AuraType.GLOBAL);
		for (AuraAbilities.Ability ability : all) {
			player.sendSystemMessage(Component.literal("- " + ability.displayName + ": ").withStyle(ChatFormatting.AQUA)
					.append(Component.literal(ability.description()).withStyle(ChatFormatting.GRAY)));
		}
		player.sendSystemMessage(Component.literal("Its passives work right away. Buy its active abilities in ").withStyle(ChatFormatting.GRAY)
				.append(Component.literal("[/aura shop]").withStyle(style -> style.withColor(ChatFormatting.GREEN)
						.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/aura shop")))));
		if (rolled.abilities.stream().anyMatch(AuraAbilities.Ability::hasKey)) {
			player.sendSystemMessage(Component.literal("Bind its keys in Options > Controls > Aura Points.").withStyle(ChatFormatting.GRAY));
		}
		AuraTrial.offer(player, rolled);
	}

	/** The deck on this player's table, for the dev test. */
	public static List<AuraType> dealt(ServerPlayer player) {
		Deck deck = DECKS.get(player.getUUID());
		return deck == null ? List.of() : List.copyOf(deck.cards);
	}

	/** Dev test: the next pull needn't wait for the last card. */
	public static void settle(ServerPlayer player) {
		TURNING.remove(player.getUUID());
	}

	public static void onLogout(ServerPlayer player) {
		DECKS.remove(player.getUUID());
	}
}
