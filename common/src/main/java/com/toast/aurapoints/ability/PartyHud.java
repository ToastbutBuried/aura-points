package com.toast.aurapoints.ability;

import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Party frames (5.76 W1): every 10 ticks each player gets a small snapshot of their allies ({@link Allies#allied}: the
 * FTB party, or their side in an arena match) for the frames on the left edge of the screen (network/PartyFrames):
 * name, aura colour, health, whether the Ultimate is ready. At most {@link #MAX} allies, by name. See FxPacket.PARTY_HUD.
 */
public final class PartyHud {

	private PartyHud() {
	}

	public static final int MAX = 4;
	private static final char RS = '\u001E', US = '\u001F';
	/** Players whose frames are up (so the hide goes out once, when the last ally leaves). */
	private static final Set<UUID> SHOWN = new HashSet<>();

	public static void tick(MinecraftServer server) {
		if (server.getTickCount() % 10 != 0) return;
		List<ServerPlayer> all = server.getPlayerList().getPlayers();
		if (all.size() < 2 && SHOWN.isEmpty()) return;
		long now = server.getTickCount();
		AuraState state = AuraState.get(server);
		for (ServerPlayer p : all) {
			List<ServerPlayer> mates = new ArrayList<>();
			for (ServerPlayer q : all) if (q != p && Allies.allied(p, q)) mates.add(q);
			if (mates.isEmpty()) {
				if (SHOWN.remove(p.getUUID())) NetworkHandler.sendFx(p, FxPacket.PARTY_HUD, 0, "");
				continue;
			}
			mates.sort(Comparator.comparing(q -> q.getGameProfile().getName(), String.CASE_INSENSITIVE_ORDER));
			StringBuilder b = new StringBuilder();
			for (int i = 0; i < Math.min(MAX, mates.size()); i++) {
				ServerPlayer q = mates.get(i);
				AuraPlayerData d = state.getOrCreate(q.getUUID());
				if (i > 0) b.append(RS);
				int flags = (q.level() != p.level() ? 1 : 0) | (q.isDeadOrDying() || q.isSpectator() ? 2 : 0);
				b.append(q.getGameProfile().getName()).append(US)
						.append(Integer.toHexString(com.toast.aurapoints.arena.ArenaFx.rgbOf(d.aura))).append(US)
						.append(Math.round(Math.max(0, q.getHealth()) * 10)).append(US)
						.append(Math.round(q.getMaxHealth() * 10)).append(US)
						.append(ultimate(q, d, now)).append(US)
						.append(flags);
			}
			SHOWN.add(p.getUUID());
			NetworkHandler.sendFx(p, FxPacket.PARTY_HUD, 1, b.toString());
		}
	}

	/** 0 = no Ultimate (none on this aura or not awakened), 1 = cooling down, 2 = ready, 3 = running now. */
	public static int ultimate(ServerPlayer q, AuraPlayerData d, long now) {
		if (d.aura == null) return 0;
		AuraAbilities.Ability ult = Ultimates.of(d.aura, Branch.current(d));
		if (ult == null || !d.awakened.contains(d.aura) || !AuraAbilities.hasAbility(d, ult)) return 0;
		if (Ultimates.isRunning(q)) return 3;
		return AuraAbilities.onCooldown(q, ult, now) ? 1 : 2;
	}

	public static void onLogout(ServerPlayer p) {
		SHOWN.remove(p.getUUID());
	}
}
