package com.toast.aurapoints;

import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Death recap (5.74, plan Z4): the server keeps every player's hits of the last {@link #KEEP_TICKS}; when they die, the
 * list goes to them (FxPacket.DEATH_RECAP) and the death screen shows it as a card (client/DeathRecapCard). Hits in a
 * row from the same source in the same way are merged ("Zombie melee x3"). Nothing is saved.
 */
public final class DeathRecap {

	private DeathRecap() {
	}

	static final int KEEP_TICKS = 10 * 20, MAX_LINES = 6;

	private record Hit(long tick, String who, int rgb, char kind, float damage) {
	}

	private static final Map<UUID, ArrayDeque<Hit>> HITS = new HashMap<>();

	/** LivingDamageEvent.Post on a player (before ScreenFxHooks uses up the ability mark). */
	public static void onHurt(ServerPlayer victim, DamageSource source, float damage) {
		if (damage <= 0) return;
		long now = victim.level().getGameTime();
		Entity by = source.getEntity(), direct = source.getDirectEntity();
		char kind;
		if (ScreenFxHooks.isAbilityHit(victim)) kind = 'a';
		else if (!(by instanceof LivingEntity)) kind = 'w'; // nobody, or a thing: a falling anvil or dripstone, an end crystal
		else if (direct != null && direct != by) kind = 'p';
		else kind = 'm';
		String who;
		int rgb = 0xFFFFFF;
		if (by instanceof ServerPlayer p) {
			who = p.getGameProfile().getName();
			AuraType aura = p.getServer() == null ? null : AuraState.get(p.getServer()).getOrCreate(p.getUUID()).aura;
			if (aura != null) rgb = aura.rgb;
		} else if (by instanceof LivingEntity) {
			who = by.getDisplayName().getString();
			rgb = 0xFF8080;
		} else {
			// the world: what kind of damage it was (fall, lava, drown...)
			who = source.type().msgId();
			rgb = 0xC0C0C0;
		}
		ArrayDeque<Hit> hits = HITS.computeIfAbsent(victim.getUUID(), k -> new ArrayDeque<>());
		hits.addLast(new Hit(now, who, rgb, kind, damage));
		while (!hits.isEmpty() && now - hits.peekFirst().tick > KEEP_TICKS) hits.pollFirst();
		while (hits.size() > 64) hits.pollFirst();
	}

	/** LivingDeathEvent on a player: sends the recap, then forgets the hits. */
	public static void onDeath(ServerPlayer victim) {
		ArrayDeque<Hit> hits = HITS.remove(victim.getUUID());
		if (hits == null || hits.isEmpty()) return;
		String text = text(hits, victim.level().getGameTime());
		if (!text.isEmpty()) NetworkHandler.sendFx(victim, FxPacket.DEATH_RECAP, 0, text);
	}

	/** The packet text: merged runs, newest last, at most MAX_LINES (the newest ones). */
	static String text(ArrayDeque<Hit> hits, long deathTick) {
		List<String> lines = new ArrayList<>();
		Hit run = null;
		float sum = 0;
		int count = 0;
		for (Hit h : hits) {
			if (deathTick - h.tick > KEEP_TICKS) continue;
			if (run != null && run.who.equals(h.who) && run.kind == h.kind) {
				sum += h.damage;
				count++;
				run = h;
				continue;
			}
			if (run != null) lines.add(line(run, sum, count, deathTick));
			run = h;
			sum = h.damage;
			count = 1;
		}
		if (run != null) lines.add(line(run, sum, count, deathTick));
		if (lines.size() > MAX_LINES) lines = lines.subList(lines.size() - MAX_LINES, lines.size());
		return String.join("\n", lines);
	}

	private static String line(Hit last, float sum, int count, long deathTick) {
		// "|" and newlines would break the format: names never have them, damage types neither, but be safe
		String who = last.who.replace('|', '/').replace('\n', ' ');
		return who + "|" + last.rgb + "|" + last.kind + "|" + Math.round(sum * 10) + "|" + count + "|" + Math.max(0, (deathTick - last.tick) / 2);
	}

	public static void forget(UUID player) {
		HITS.remove(player);
	}

	/** Dev test: the recap text for these hits, as onDeath would send it. */
	static String devText(ServerPlayer victim) {
		ArrayDeque<Hit> hits = HITS.get(victim.getUUID());
		return hits == null ? "" : text(hits, victim.level().getGameTime());
	}
}
