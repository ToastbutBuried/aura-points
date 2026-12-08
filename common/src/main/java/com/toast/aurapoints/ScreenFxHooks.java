package com.toast.aurapoints;

import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.event.entity.player.PlayerEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server side of the screen effects that need the server to notice something (FxPacket):
 *  - hit confirm: an ability's hit (or a fireball / wind charge of yours), not plain melee or arrows;
 *  - points toast: the aura_points score went up, whatever raised it (quests, bosses, datapacks, commands).
 * The roll reel, stunt popups, stuns and lifesteal pulses are sent where they happen.
 */
@EventBusSubscriber(modid = AuraPoints.MOD_ID)
public final class ScreenFxHooks {

	private ScreenFxHooks() {
	}

	/** The entity an ability's hurt() just went into (marked in the incoming-damage event), and the tick. */
	private static Entity abilityVictim = null;
	private static long abilityTick = -1;
	/** The aura_points score last seen per player (absent = not seen yet, no toast for the first look). */
	private static final Map<UUID, Integer> POINTS = new HashMap<>();
	/** Kill flourish (5.74): each player's recent mob kills (game ticks), for the kill chain. */
	private static final Map<UUID, java.util.ArrayDeque<Long>> MOB_KILLS = new HashMap<>();
	/** A kill chain: this many mob kills within KILL_CHAIN_TICKS (draft, tune with Toast). */
	static final int KILL_CHAIN_COUNT = 3, KILL_CHAIN_TICKS = 6 * 20;
	/** DAMAGE flags 8 (this kill is part of a kill chain) and 16 (the last mob of a Wave Survival wave). */
	public static final int FLAG_CHAIN_KILL = 8, FLAG_LAST_WAVE_MOB = 16;
	/** Mastery progress last sent per player: level * 10000 + permille (absent = not sent yet). */
	private static final Map<UUID, Integer> MASTERY_SENT = new HashMap<>();

	/** This damage is an ability's (AuraAbilities.vsMob marked it): the hit confirm may show for it. */
	public static void abilityHit(Entity victim) {
		abilityVictim = victim;
		abilityTick = victim.level().getGameTime();
	}

	/** This damage on {@code victim} is an ability's, without using the mark up (the death recap asks first). */
	public static boolean isAbilityHit(Entity victim) {
		return abilityVictim == victim && abilityTick == victim.level().getGameTime();
	}

	@SubscribeEvent
	public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
		POINTS.remove(event.getEntity().getUUID());
		MOB_KILLS.remove(event.getEntity().getUUID());
		MASTERY_SENT.remove(event.getEntity().getUUID());
	}

	/**
	 * After damage was dealt (LivingDamageEvent.Post): confirmed for an ability's hit, or a projectile of the
	 * player's that isn't an arrow (fireballs, wind charges). Plain melee, sweeps, Thorns and arrows have
	 * their own feedback and stay out.
	 */
	public static void onDamageDealt(ServerPlayer attacker, LivingEntity victim, DamageSource source, float damage) {
		if (damage <= 0 || victim == attacker) return;
		boolean ability = abilityVictim == victim && abilityTick == victim.level().getGameTime();
		if (ability) abilityVictim = null;
		Entity direct = source.getDirectEntity();
		// vanilla checks the Totem of Undying only after this event: a held totem saves them, no kill
		boolean kill = victim.isDeadOrDying() && !holdsTotem(victim);
		// the kill flourish's cases: a kill inside a kill chain, the last mob of a wave
		int killFlags = 0;
		if (kill && !(victim instanceof Player)) {
			if (chainKill(attacker, victim.level().getGameTime())) killFlags |= FLAG_CHAIN_KILL;
			if (com.toast.aurapoints.arena.Waves.isLastOfWave(victim)) killFlags |= FLAG_LAST_WAVE_MOB;
		}
		// the floating number: every hit of yours, PvE and PvP styled apart on the client
		NetworkHandler.sendFx(attacker, FxPacket.DAMAGE, Math.round(damage * 10f),
				victim.getId() + ";" + ((victim instanceof Player ? 1 : 0) | (kill ? 2 : 0) | (ability ? 4 : 0) | killFlags
						| (!ability && direct == attacker && meleeCrit(attacker) ? com.toast.aurapoints.ability.ImpactFeel.FLAG_CRIT : 0)));
		boolean projectile = direct != null && direct != attacker && !(direct instanceof AbstractArrow);
		if (!ability && !projectile) return;
		int flags = (kill ? 1 : 0) | (victim instanceof Player ? 2 : 0);
		NetworkHandler.sendFx(attacker, FxPacket.HIT, flags, "");
	}

	private static boolean holdsTotem(LivingEntity e) {
		return e.getMainHandItem().is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING) || e.getOffhandItem().is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING);
	}

	/** Counts a mob kill; true when it makes (or continues) a kill chain. */
	static boolean chainKill(ServerPlayer attacker, long now) {
		java.util.ArrayDeque<Long> kills = MOB_KILLS.computeIfAbsent(attacker.getUUID(), k -> new java.util.ArrayDeque<>());
		kills.addLast(now);
		while (!kills.isEmpty() && now - kills.peekFirst() > KILL_CHAIN_TICKS) kills.pollFirst();
		return kills.size() >= KILL_CHAIN_COUNT;
	}

	/**
	 * Vanilla's critical-hit stance (falling, not on the ground, a ladder, in water, blind, riding or sprinting). The
	 * attack-strength part can't be checked any more after the swing (it was reset), so a weak falling hit counts too.
	 */
	/** The vanilla crit stance (attack strength can't be checked after the swing). Also Chronomancer's crit limit. */
	public static boolean meleeCrit(ServerPlayer p) {
		return p.fallDistance > 0 && !p.onGround() && !p.onClimbable() && !p.isInWater() && !p.isPassenger() && !p.isSprinting()
				&& !p.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS);
	}

	/** Mastery progress for the HUD line (5.74), sent when it changed. */
	private static void sendMastery(ServerPlayer player) {
		var data = com.toast.aurapoints.data.AuraState.get(player.getServer()).getOrCreate(player.getUUID());
		int level = data.aura == null ? 0 : data.mastery.getOrDefault(data.aura, 0);
		int permille = 0;
		if (data.aura != null) {
			if (level >= com.toast.aurapoints.ability.Mastery.MAX) permille = 1000;
			else {
				int xp = com.toast.aurapoints.ability.Mastery.xp(player, data.aura);
				int from = level <= 0 ? 0 : com.toast.aurapoints.ability.Mastery.xpFor(level), to = com.toast.aurapoints.ability.Mastery.xpFor(level + 1);
				permille = to <= from ? 1000 : Math.max(0, Math.min(1000, Math.round(1000f * (xp - from) / (to - from))));
			}
		}
		int key = (data.aura == null ? 0 : data.aura.ordinal() + 1) * 1_000_000 + level * 10000 + permille;
		Integer before = MASTERY_SENT.put(player.getUUID(), key);
		if (before == null || before != key) NetworkHandler.sendFx(player, FxPacket.MASTERY, permille, level + ";" + (data.aura == null ? "" : data.aura.id()));
	}

	/** Call every server tick: watches everyone's aura points a few times a second. */
	public static void tick(MinecraftServer server) {
		if (server.getTickCount() % 10 != 0) return;
		Objective objective = server.getScoreboard().getObjective(AuraConfig.CURRENCY_OBJECTIVE);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			sendMastery(player);
			if (objective == null) continue;
			ReadOnlyScoreInfo info = server.getScoreboard().getPlayerScoreInfo(player, objective);
			int now = info == null ? 0 : info.value();
			Integer before = POINTS.put(player.getUUID(), now);
			if (before != null && now > before) NetworkHandler.sendFx(player, FxPacket.POINTS, now - before, String.valueOf(now));
		}
	}
}
