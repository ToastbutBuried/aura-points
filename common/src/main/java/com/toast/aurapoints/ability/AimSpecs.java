package com.toast.aurapoints.ability;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;

/**
 * Aim data for the client (5.85.0, QoL release A): per ability on the player's keys, how far its tap cast locks onto a
 * target (the crosshair turns red over an enemy one of them would hit) and the shape of its charged cast (the ground
 * preview while the key is held). Sizes come from the same config values and branch rules the casts use, so the client
 * never guesses. Sent as FxPacket.AIM with the aura sync ({@link NetworkHandler#syncAura}).
 * <p>
 * Wire: entries split by ';', each "ABILITY,tapRange,kind,range,radius,angle" (0 = none). Kinds: {@link #NONE},
 * {@link #SELF} (ring round you, radius), {@link #POINT} (ring where you aim, up to range), {@link #CONE} (range, full
 * angle in degrees), {@link #TARGET} (an enemy you aim at within range).
 * <p>
 * Only casts that lock on at once count for the red crosshair: projectiles (Fireball, Ice Spike, the boulder) can still
 * miss, so they don't. Changing a cast's range or shape: change it here too.
 */
public final class AimSpecs {

	public static final int NONE = 0, SELF = 1, POINT = 2, CONE = 3, TARGET = 4;

	private AimSpecs() {
	}

	/** How far the tap cast of {@code a} locks onto an enemy under the crosshair (0 = it doesn't lock on). */
	static double tapRange(ServerPlayer p, Ability a) {
		return switch (a) {
			case VINE_HOOK -> AuraConfig.VINE_HOOK_RANGE;
			case ENTANGLEMENT -> AuraConfig.ENTANGLE_RANGE;
			case PILLAR_LIFT -> Math.max(2, AuraConfig.EARTH_PILLAR_RANGE);
			case BLOOD_TETHER -> Math.max(2, AuraConfig.BLOOD_TETHER_RANGE);
			case THUNDERBOLT -> AuraConfig.THUNDERBOLT_RANGE;
			case SOLAR_FLASH -> Math.max(2, AuraConfig.LIGHT_FLASH_RANGE);
			case PRISM_BEAM -> Math.max(4, AuraConfig.LIGHT_BEAM_RANGE);
			case VOID_PULL -> Math.max(2, AuraConfig.VOID_PULL_RANGE);
			case IRON_GRIP -> Math.max(2, AuraConfig.EARTH_IRON_GRIP_RANGE);
			case ARCANE_RAY -> Math.max(4, AuraConfig.MAGE_RAY_RANGE);
			case THEFT -> Math.max(2, AuraConfig.MAGE_BLACK_STEAL_RANGE);
			case HIJACK -> Math.max(4, AuraConfig.VERDANT_SPORE_HIJACK_RANGE);
			case POUNCE -> Math.max(4, AuraConfig.MAGE_SUMMON_POUNCE_RANGE);
			case BLOOD_BOIL -> Math.max(4, AuraConfig.MAGE_BLOOD_BOIL_RANGE);
			case BLOOD_PACT -> Math.max(4, AuraConfig.MAGE_BLOOD_PACT_RANGE);
			default -> 0;
		};
	}

	/** The charged cast's shape: {kind, range, radius, angle}; NONE for abilities without one or with nothing to show. */
	static double[] charged(ServerPlayer p, Ability a) {
		if (!CastMode.has(a, CastMode.CHARGED)) return new double[]{NONE, 0, 0, 0};
		return switch (a) {
			// Meteor: a straight, faster fireball; the ring is its blast where it would hit
			case FIREBALL -> new double[]{POINT, 64, AuraConfig.FIREBALL_CHARGED_BLAST_RADIUS, 0};
			case HEAT_WAVE -> new double[]{SELF, 0, AuraConfig.HEAT_WAVE_RADIUS * AuraConfig.HEAT_WAVE_CHARGED_RADIUS_FACTOR, 0};
			case SHOCKWAVE -> new double[]{SELF, 0, AuraConfig.SHOCKWAVE_RADIUS * AuraConfig.SHOCKWAVE_CHARGED_RADIUS_FACTOR, 0};
			case HEALING_TIDE -> new double[]{SELF, 0, Branch.is(p, Branch.TIDECALLER) ? AuraConfig.WATER_TIDECALLER_HEALING_RADIUS : AuraConfig.HEALING_TIDE_RADIUS, 0};
			case THUNDERBOLT -> new double[]{TARGET, AuraConfig.THUNDERBOLT_CHAIN_RANGE, 0, 0};
			case VINE_HOOK -> new double[]{TARGET, AuraConfig.VINE_HOOK_RANGE * AuraConfig.VINE_HOOK_CHARGED_RANGE_FACTOR, 0, 0};
			case ENTANGLEMENT -> new double[]{POINT, AuraConfig.ENTANGLE_RANGE, Math.max(1, AuraConfig.ENTANGLE_CHARGED_SPREAD), 0};
			case PILLAR_LIFT -> new double[]{TARGET, Math.max(2, AuraConfig.EARTH_PILLAR_RANGE), 0, 0};
			case IRON_GRIP -> new double[]{TARGET, Math.max(2, AuraConfig.EARTH_IRON_GRIP_RANGE), 0, 0};
			case QUAKE -> new double[]{SELF, 0, Math.max(2, Branch.is(p, Branch.TECTONIC) ? AuraConfig.EARTH_TECTONIC_QUAKE_RADIUS : AuraConfig.EARTH_QUAKE_RADIUS)
					* AuraConfig.EARTH_QUAKE_CHARGED_RADIUS_FACTOR, 0};
			case RADIANT_PULSE -> new double[]{SELF, 0, Math.max(1, AuraConfig.LIGHT_PULSE_RADIUS) * Math.max(0.1, AuraConfig.LIGHT_PULSE_CHARGED_FACTOR), 0};
			case SOLAR_FLASH -> new double[]{CONE, Math.max(2, AuraConfig.LIGHT_FLASH_RANGE), 0,
					Math.max(5, AuraConfig.LIGHT_FLASH_ANGLE * AuraConfig.LIGHT_FLASH_CHARGED_ANGLE_FACTOR)};
			case BLOOD_TETHER -> new double[]{TARGET, Math.max(2, AuraConfig.BLOOD_TETHER_RANGE), 0, 0};
			// Dash Phase and the Hemorrhage lunge go by speed, Vanish and the Great Boulder pick-up have no aim
			default -> new double[]{NONE, 0, 0, 0};
		};
	}

	/** The wire for the player's current keys (empty with no aura). */
	public static String wire(ServerPlayer p, AuraPlayerData data) {
		if (data.aura == null) return "";
		StringBuilder sb = new StringBuilder();
		// every ability, not only the branch's default keys: a loadout can put any of them on a key (5.85.1)
		for (Ability a : Ability.values()) {
			double tap = tapRange(p, a);
			double[] c = charged(p, a);
			if (tap <= 0 && c[0] == NONE) continue;
			if (!sb.isEmpty()) sb.append(';');
			sb.append(a.name()).append(',').append(String.format(Locale.ROOT, "%.2f,%d,%.2f,%.2f,%.1f", tap, (int) c[0], c[1], c[2], c[3]));
		}
		return sb.toString();
	}

	/** After a balance reload (/aura reload, the Balance Tome): everyone's ranges may have changed. */
	public static void sendAll(net.minecraft.server.MinecraftServer server) {
		if (server == null) return;
		var state = com.toast.aurapoints.data.AuraState.get(server);
		for (ServerPlayer p : server.getPlayerList().getPlayers()) send(p, state.getOrCreate(p.getUUID()));
	}

	public static void send(ServerPlayer p, AuraPlayerData data) {
		NetworkHandler.sendFx(p, FxPacket.AIM, 0, wire(p, data));
	}
}
