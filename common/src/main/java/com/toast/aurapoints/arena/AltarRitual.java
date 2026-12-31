package com.toast.aurapoints.arena;

import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.AuraCurrency;
import com.toast.aurapoints.ability.AuraLabel;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.ability.Mastery;
import com.toast.aurapoints.ability.Ultimates;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.phys.Vec3;

import com.mojang.math.Transformation;
import com.toast.aurapoints.mixin.DisplayAccessor;
import com.toast.aurapoints.mixin.ItemDisplayAccessor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;

/**
 * The awakening altar (5.26): an island east of the arena lobby (ArenaBuilder.buildAltar) with a crystal per aura. An
 * aura's Awakening quest unlocks its ritual ({@link #unlock}); the ritual ({@link #begin}) asks for ULT_ALTAR_COST
 * Aura and ULT_ALTAR_MASTERY of the aura held, awakens it at once (saved before the show, so a disconnect loses
 * nothing) and plays about 20 s: the player is held on the dais, the crystals leave their plinths and circle them, the aura shows
 * itself, the player rises into a beam, then the reveal. The ritual's player watches it through a cinematic camera
 * (FxPacket.RITUAL -> client/RitualCutscene); everyone near sees the world side. One ritual at a time.
 *
 * Phases (ticks): APPROACH 0, GATHER 60, VISION 160, ASCEND 260, REVEAL 340, END 400 - client/RitualCutscene keeps
 * the same numbers for its camera.
 */
public final class AltarRitual {

	private AltarRitual() {
	}

	public static final int GATHER = 60, VISION = 160, ASCEND = 260, REVEAL = 340, END = 400;

	/** The auras with a crystal in the hall, in order: every aura that has an Ultimate and can be rolled, no secret one. One more here is laid out by {@link #arrange}, without a new map. */
	public static List<AuraType> auras() {
		List<AuraType> out = new ArrayList<>();
		for (AuraType a : AuraType.open()) if (Ultimates.of(a) != null) out.add(a);
		return out;
	}

	/** Where great pillar {@code i} of the Arena.PILLARS stands (block centre, floor level), in a ring round the dais. */
	public static Vec3 pillar(int i) {
		// half a step off the axes: the way in from the door (west) runs between two pillars
		return onRing(pillarAngle(i), Arena.PILLAR_RING);
	}

	private static double pillarAngle(int i) {
		return 2 * Math.PI * (i + 0.5) / Arena.PILLARS;
	}

	/** Left free on both sides of the door (radians): the way in, the exit portal and the keeper. */
	private static final double DOOR_GAP = 0.4;

	/** Where the plinth of crystal {@code i} of {@code n} stands (block centre, floor level): evenly along the windows, from the door's left round to its right. */
	public static Vec3 crystal(int i, int n) {
		return onRing(crystalAngle(i, n), Arena.CRYSTAL_RING);
	}

	private static double crystalAngle(int i, int n) {
		return Math.PI + DOOR_GAP + (n < 2 ? 0.5 : i / (n - 1.0)) * 2 * (Math.PI - DOOR_GAP);
	}

	/** On a block centre, rounded away from zero (Math.round takes -5.5 to -5 but 5.5 to 6): mirror-symmetric. */
	private static Vec3 onRing(double angle, double radius) {
		return new Vec3(Arena.ALTAR_X + 0.5 + away(Math.cos(angle) * radius), Arena.FLOOR + 1, 0.5 + away(Math.sin(angle) * radius));
	}

	private static long away(double v) {
		return (long) Math.signum(v) * Math.round(Math.abs(v));
	}

	private static final class Run {
		final UUID id;
		final AuraType aura;
		final boolean replay;
		int t;
		Display.ItemDisplay sigil, core;
		/** The hall's own crystals and glowing veins: borrowed for the show, not ours to remove. */
		Hall hall;
		double sigilYaw, coreYaw;

		Run(UUID id, AuraType aura, boolean replay) {
			this.id = id;
			this.aura = aura;
			this.replay = replay;
		}
	}

	private static Run run;

	public static boolean running() {
		return run != null;
	}

	public static boolean inRitual(ServerPlayer player) {
		return run != null && run.id.equals(player.getUUID());
	}

	// ---------------------------------------------------------------
	// Unlocking, the menu
	// ---------------------------------------------------------------

	/** The Awakening quest's reward: the aura's ritual is open (or closed again). Returns whether it changed. */
	public static boolean unlock(ServerPlayer player, AuraType aura, boolean on) {
		MinecraftServer server = player.getServer();
		if (server == null || Ultimates.of(aura) == null) return false;
		AuraState state = AuraState.get(server);
		AuraPlayerData data = state.getOrCreate(player.getUUID());
		boolean changed = on ? data.altarUnlocked.add(aura) : data.altarUnlocked.remove(aura);
		if (!changed) return false;
		state.markDirty();
		if (on && !data.awakened.contains(aura)) {
			player.sendSystemMessage(Component.literal("✦ The Awakening Altar answers to your ").withStyle(ChatFormatting.GOLD).append(AuraLabel.of(aura))
					.append(Component.literal(" aura. Go to the altar in the Aura Arena (east of the lobby) for the ritual: "
							+ AuraConfig.ULT_ALTAR_COST + " Aura and Mastery " + Mastery.roman(AuraConfig.ULT_ALTAR_MASTERY) + ".").withStyle(ChatFormatting.GOLD)));
			player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(), AuraSounds.BEACON_POWER_SELECT.value(), SoundSource.PLAYERS, 1.0f, 1.2f);
		}
		return true;
	}

	private static Component check(boolean ok, String text) {
		return Component.literal(ok ? "  ✔ " : "  ✘ ").withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED)
				.append(Component.literal(text).withStyle(ok ? ChatFormatting.GRAY : ChatFormatting.WHITE));
	}

	private static MutableComponent button(String text, ChatFormatting color, String command, String hover) {
		return Component.literal(text).withStyle(s -> s.withColor(color).withBold(true)
				.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
				.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hover))));
	}

	/** The altar's keeper (or /aura altar): what the ritual asks of you for the aura you hold, and the button. */
	public static void menu(ServerPlayer player) {
		MinecraftServer server = player.getServer();
		if (server == null) return;
		AuraPlayerData data = AuraState.get(server).getOrCreate(player.getUUID());
		player.sendSystemMessage(Component.literal("━━━━━ ✦ AWAKENING ALTAR ✦ ━━━━━").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
		// the keeper's stories, one per aura
		MutableComponent lore = Component.literal("  Hear of: ").withStyle(ChatFormatting.GRAY);
		for (AuraType a : auras()) {
			lore.append(Component.literal("[" + a.displayName + "] ").withStyle(st -> st.withColor(net.minecraft.network.chat.TextColor.fromRgb(a.rgb))
					.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/aura altar lore " + a.id()))
					.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("The keeper's story of the " + a.displayName + " crystal")))));
		}
		player.sendSystemMessage(lore);
		AuraType aura = data.aura;
		if (aura == null) {
			player.sendSystemMessage(Component.literal("  You have no aura yet.").withStyle(ChatFormatting.GRAY));
			return;
		}
		Ability ult = Ultimates.of(aura, Branch.current(data));
		if (ult == null) {
			player.sendSystemMessage(Component.literal("  ").append(AuraLabel.of(aura)).append(Component.literal(" has no Ultimate to awaken (yet).").withStyle(ChatFormatting.GRAY)));
			return;
		}
		if (data.awakened.contains(aura)) {
			player.sendSystemMessage(Component.literal("  ").append(AuraLabel.of(aura)).append(Component.literal(" is awakened: " + ult.displayName + ".  ").withStyle(ChatFormatting.YELLOW))
					.append(button("[Watch the ritual again]", ChatFormatting.AQUA, "/aura altar replay", "Free; sneak skips it")));
			return;
		}
		int mastery = data.mastery.getOrDefault(aura, 0), have = AuraCurrency.get(player);
		player.sendSystemMessage(Component.literal("  The ritual awakens ").withStyle(ChatFormatting.YELLOW).append(AuraLabel.of(aura))
				.append(Component.literal(": " + ult.displayName + ".").withStyle(ChatFormatting.YELLOW)));
		player.sendSystemMessage(check(data.altarUnlocked.contains(aura), aura.displayName + " Awakening quest (Aura Mastery chapter of the quest book)"));
		player.sendSystemMessage(check(mastery >= AuraConfig.ULT_ALTAR_MASTERY, "Mastery " + Mastery.roman(AuraConfig.ULT_ALTAR_MASTERY) + " (you: " + Mastery.roman(mastery) + ")"));
		player.sendSystemMessage(check(have >= AuraConfig.ULT_ALTAR_COST, AuraConfig.ULT_ALTAR_COST + " Aura (you: " + have + ")"));
		String why = refusal(player, data, aura, false);
		if (why == null) {
			player.sendSystemMessage(Component.literal("  ").append(button("[Begin the ritual]", ChatFormatting.GOLD, "/aura altar ritual",
					"Costs " + AuraConfig.ULT_ALTAR_COST + " Aura. About 20 seconds; you can't move while it runs.")));
		}
	}

	/** Why the ritual can't start now (null = it can). */
	private static String refusal(ServerPlayer player, AuraPlayerData data, AuraType aura, boolean replay) {
		if (aura == null) return "You have no aura yet.";
		if (Ultimates.of(aura, Branch.current(data)) == null) return aura.displayName + " has no Ultimate to awaken (yet).";
		if (replay) {
			if (!data.awakened.contains(aura)) return "Your " + aura.displayName + " aura isn't awakened yet.";
		} else {
			if (data.awakened.contains(aura)) return "Your " + aura.displayName + " aura is awakened already (watch it again: /aura altar replay).";
			if (!data.altarUnlocked.contains(aura)) return "The altar doesn't answer yet: finish the " + aura.displayName + " Awakening quest first.";
			if (data.mastery.getOrDefault(aura, 0) < AuraConfig.ULT_ALTAR_MASTERY) return "The ritual asks for " + aura.displayName + " Mastery " + Mastery.roman(AuraConfig.ULT_ALTAR_MASTERY) + ".";
			if (AuraCurrency.get(player) < AuraConfig.ULT_ALTAR_COST) return "The ritual costs " + AuraConfig.ULT_ALTAR_COST + " Aura (you have " + AuraCurrency.get(player) + ").";
		}
		if (!Arena.inAltarRoom(player)) return "Step through the altar portal on the island east of the arena lobby.";
		if (Duel.holdsStill(player) || data.arenaRealAura != null) return "Not in the middle of a match.";
		if (run != null) return "A ritual is under way - wait for it to end.";
		return null;
	}

	// ---------------------------------------------------------------
	// The ritual
	// ---------------------------------------------------------------

	/** Starts the ritual for the aura the player holds ({@code replay}: free, for an awakened aura). Returns the refusal, or null when it began. */
	public static String begin(ServerPlayer player, boolean replay) {
		MinecraftServer server = player.getServer();
		if (server == null) return "No server.";
		AuraState state = AuraState.get(server);
		AuraPlayerData data = state.getOrCreate(player.getUUID());
		AuraType aura = data.aura;
		String why = refusal(player, data, aura, replay);
		if (why != null) return why;
		if (!replay) {
			if (!AuraCurrency.take(player, AuraConfig.ULT_ALTAR_COST)) return "The ritual costs " + AuraConfig.ULT_ALTAR_COST + " Aura.";
			// saved now: whatever happens to the show, the awakening is yours
			data.awakened.add(aura);
			state.markDirty();
			NetworkHandler.syncOwned(player, data);
		}
		start(player, aura, replay);
		return null;
	}

	/** The show itself, no checks and no cost (begin and the dev command). */
	public static void start(ServerPlayer player, AuraType aura, boolean replay) {
		if (run != null) end(player.getServer(), true);
		run = new Run(player.getUUID(), aura, replay);
		ServerLevel level = player.serverLevel();
		player.stopRiding();
		// on the dais, facing the lobby (west)
		player.teleportTo(level, Arena.ALTAR.x, Arena.ALTAR.y, Arena.ALTAR.z, 90f, 0f);
		Ultimates.hold(player);
		Ultimates.move(player, Vec3.ZERO);
		Ability ult = Ultimates.of(aura, Branch.current(player));
		NetworkHandler.sendFx(player, FxPacket.RITUAL, END, String.format(Locale.ROOT, "%s;%s;%d;%.2f;%.2f;%.2f",
				aura.id(), ult == null ? "" : ult.displayName, replay ? 1 : 0, Arena.ALTAR.x, Arena.ALTAR.y, Arena.ALTAR.z));
		sound(level, Arena.ALTAR, AuraSounds.BEACON_ACTIVATE.value(), 1.6f, 0.5f);
		sound(level, Arena.ALTAR, AuraSounds.WARDEN_HEARTBEAT.value(), 2.0f, 0.6f);
		spawnProps(level, run);
		if (player.getServer().getPlayerList().getPlayer(player.getUUID()) != null) invite(player, aura);
	}

	/** Sneak during a replay: straight to the end. */
	public static boolean skip(ServerPlayer player) {
		if (!inRitual(player) || !run.replay) return false;
		end(player.getServer(), true);
		return true;
	}

	public static void onLogout(ServerPlayer player) {
		PORTAL_COOLDOWN.remove(player.getUUID());
		if (ENTERING.remove(player.getUUID()) != null) Ultimates.release(player);
		if (inRitual(player)) end(player.getServer(), true);
	}

	public static void clear() {
		PORTAL_COOLDOWN.clear();
		ENTERING.clear();
		PULSED.clear();
		for (Iris iris : IRISES.values()) {
			LIVE.remove(iris.overlay.getUUID());
			iris.overlay.discard();
		}
		IRISES.clear();
		removeProps(run);
		run = null;
	}

	private static void end(MinecraftServer server, boolean early) {
		Run r = run;
		run = null;
		removeProps(r);
		if (r == null || server == null) return;
		ServerPlayer p = player(server, r.id);
		if (p == null) return;
		Ultimates.release(p);
		if (!early) offerReturn(server, p.getUUID());
		if (early) {
			NetworkHandler.sendFx(p, FxPacket.RITUAL, 0, "");
			if (Arena.in(p)) p.teleportTo(p.serverLevel(), Arena.ALTAR.x, Arena.ALTAR.y, Arena.ALTAR.z, p.getYRot(), p.getXRot());
		}
		Ultimates.move(p, Vec3.ZERO);
	}

	/** Fake players of the dev test (not in the player list). */
	public static ServerPlayer testPlayer;

	private static ServerPlayer player(MinecraftServer server, UUID id) {
		ServerPlayer p = server.getPlayerList().getPlayer(id);
		return p != null || testPlayer == null || !testPlayer.getUUID().equals(id) ? p : testPlayer;
	}

	public static void tickAll(MinecraftServer server) {
		tickPortals(server);
		Run r = run;
		if (r == null) return;
		ServerPlayer p = player(server, r.id);
		ServerLevel arena = Arena.level(server);
		if (p == null || !p.isAlive() || arena == null || p.level() != arena) {
			end(server, true);
			return;
		}
		int t = r.t++;
		if (t >= END) {
			end(server, false);
			return;
		}
		try {
			show(arena, p, r, t);
		} catch (Exception ex) {
			com.toast.aurapoints.AuraPoints.LOGGER.error("The awakening ritual failed at tick {} - ending it.", t, ex);
			end(server, true);
		}
	}

	private static void show(ServerLevel level, ServerPlayer p, Run r, int t) {
		AuraType aura = r.aura;
		List<AuraType> auras = auras();
		// an aura without a crystal (not rollable yet, or secret) starts with the first one
		int n = auras.size(), own = Math.max(0, auras.indexOf(aura));
		Vec3 c = Arena.ALTAR;
		ParticleOptions dust = AuraFx.dust(aura.rgb, 1.5f), gold = AuraFx.dust(0xFFC83D, 1.2f), mote = mote(aura);
		Vec3 chest = p.position().add(0, 1.1, 0);

		animateProps(r, t, own, n);

		// held in place until the ascent
		if (t < ASCEND) {
			if (p.position().distanceToSqr(c) > 0.25) p.teleportTo(level, c.x, c.y, c.z, p.getYRot(), p.getXRot());
			Ultimates.move(p, Vec3.ZERO);
		}

		// APPROACH: the dais wakes
		if (t < GATHER) {
			if (t % 4 == 0) AuraFx.ring(level, c.x, c.y + 0.1, c.z, 1.6 + t * 0.03, gold, 28);
			if (t % 20 == 0) sound(level, c, AuraSounds.WARDEN_HEARTBEAT.value(), 2.0f, 0.6f + t * 0.004f);
			if (t == 30) sound(level, c, AuraSounds.RESPAWN_ANCHOR_CHARGE.value(), 1.4f, 0.6f);
		}

		// GATHER: the aura's crystal wakes, then all of them come over and pour their light into the player; rune rings rise
		if (t >= GATHER && t < ASCEND) {
			Vec3 mine = capHome(own, n);
			if (t == GATHER) {
				sound(level, mine, AuraSounds.BEACON_POWER_SELECT.value(), 2.0f, 0.8f);
				sound(level, mine, AuraSounds.FIRECHARGE_USE.value(), 1.5f, 0.7f);
				AuraFx.burst(level, mine.x, mine.y, mine.z, dust, 60, 0.5, 0.2);
			}
			if (t % 2 == 0 && t < VISION) for (int y = 0; y < 14; y++) AuraFx.particles(level, dust, mine.x, mine.y + y * 0.9, mine.z, 1, 0.1, 0.3, 0.1, 0);
			for (int i = 0; i < n; i++) {
				// one crystal after the other joins in
				int lit = lit((i - own + n) % n, n);
				if (t < lit) continue;
				Vec3 from = flight(i, own, n, t);
				if ((t + i * 3) % 4 == 0) stream(level, from, chest, AuraFx.dust(auras.get(i).rgb, 1.0f), (t * 0.06 + i) % 1.0);
				if (t == lit) sound(level, from, AuraSounds.AMETHYST_BLOCK_CHIME.value(), 2.0f, 0.6f + 0.9f * ((i - own + n) % n) / n);
			}
			// two rune rings, turning against each other, rising with the phase
			double rise = Math.min(1.0, (t - GATHER) / 80.0);
			if (t % 2 == 0) {
				runeRing(level, c.add(0, 0.3 + rise * 1.4, 0), 2.2, t * 0.07, dust, 14);
				runeRing(level, c.add(0, 0.3 + rise * 2.6, 0), 1.5, -t * 0.09, gold, 10);
			}
			if (t % 25 == 0) sound(level, c, AuraSounds.BEACON_AMBIENT.value(), 2.0f, (float) (0.7 + rise * 0.6));
		}

		// VISION: the aura shows itself round the altar
		if (t >= VISION && t < ASCEND) {
			double k = (t - VISION) / (double) (ASCEND - VISION);
			double rad = 2.5 + k * 3.5;
			for (int arm = 0; arm < 3; arm++) {
				double a = t * 0.16 + arm * 2 * Math.PI / 3;
				double y = 0.4 + ((t * 0.05 + arm * 0.33) % 1.0) * 6.0;
				AuraFx.particles(level, mote, c.x + Math.cos(a) * rad, c.y + y, c.z + Math.sin(a) * rad, 3, 0.15, 0.15, 0.15, 0.01);
				AuraFx.particles(level, dust, c.x + Math.cos(a) * rad, c.y + y, c.z + Math.sin(a) * rad, 2, 0.1, 0.1, 0.1, 0);
			}
			if ((t - VISION) % 20 == 0) {
				AuraFx.ring(level, c.x, c.y + 0.2, c.z, rad, mote, 40);
				sound(level, c, voice(aura), 1.8f, 0.7f + (float) k * 0.5f);
				if (aura == AuraType.THUNDER || t == VISION + 60) strike(level, c.add(Math.cos(t) * rad, 0, Math.sin(t) * rad));
			}
		}

		// ASCEND: lifted into a beam
		if (t >= ASCEND && t < REVEAL) {
			Ultimates.move(p, t < ASCEND + 40 ? new Vec3(0, 0.1, 0) : Vec3.ZERO);
			if (t == ASCEND) {
				sound(level, c, AuraSounds.BEACON_ACTIVATE.value(), 2.0f, 0.9f);
				sound(level, c, AuraSounds.ELYTRA_FLYING.value(), 1.2f, 0.6f);
			}
			if (t % 2 == 0) for (int y = 0; y < 30; y += 2) AuraFx.particles(level, ParticleTypes.END_ROD, c.x, c.y - 1 + y, c.z, 1, 0.2, 0.6, 0.2, 0);
			if (t % 3 == 0) runeRing(level, p.position().add(0, 0.2, 0), 1.2 + (t - ASCEND) * 0.01, t * 0.2, dust, 12);
			for (int i = 0; i < n; i++) if ((t + i * 2) % 3 == 0) stream(level, flight(i, own, n, t), chest, AuraFx.dust(auras.get(i).rgb, 1.0f), (t * 0.1 + i * 0.1) % 1.0);
			if (t % 8 == 0) sound(level, c, AuraSounds.NOTE_BLOCK_CHIME.value(), 2.0f, 0.5f + (t - ASCEND) * 0.018f);
		}

		// REVEAL
		if (t == REVEAL) {
			Ability ult = Ultimates.of(aura, Branch.current(p));
			String name = ult == null ? "" : ult.displayName;
			AuraFx.burst(level, chest.x, chest.y, chest.z, ParticleTypes.TOTEM_OF_UNDYING, 120, 0.8, 0.7);
			AuraFx.burst(level, chest.x, chest.y, chest.z, dust, 120, 1.5, 0.3);
			AuraFx.burst(level, chest.x, chest.y, chest.z, ParticleTypes.FLASH, 3, 0.1, 0);
			for (int i = 0; i < n; i++) {
				Vec3 top = flight(i, own, n, t);
				AuraFx.burst(level, top.x, top.y, top.z, AuraFx.dust(auras.get(i).rgb, 1.6f), 30, 0.4, 0.3);
			}
			strike(level, c.add(0, -1, 0));
			sound(level, c, AuraSounds.TOTEM_USE.value(), 1.4f, 1.0f);
			sound(level, c, AuraSounds.UI_TOAST_CHALLENGE_COMPLETE.value(), 0.4f, 1.0f);
			sound(level, c, AuraSounds.END_PORTAL_SPAWN.value(), 0.5f, 1.3f);
			// clients with the cutscene draw their own title; the vanilla one is for everyone else looking on
			Component sub = Component.empty().append(AuraLabel.of(aura)).append(Component.literal("  " + name).withStyle(ChatFormatting.YELLOW));
			for (ServerPlayer near : level.players()) {
				if (near != p && near.position().distanceTo(c) < 40) {
					AuraFx.title(near, Component.literal(p.getGameProfile().getName() + " AWAKENED").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), sub);
				}
			}
			if (!r.replay) {
				p.sendSystemMessage(Component.literal("✦ Ultimate unlocked: " + name + " - press ").withStyle(ChatFormatting.YELLOW)
						.append(Component.keybind("key.aurapoints.ultimate").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
						.append(Component.literal(" while you hold " + aura.displayName + ".").withStyle(ChatFormatting.YELLOW)));
				level.getServer().getPlayerList().broadcastSystemMessage(Component.literal("✦ " + p.getGameProfile().getName() + " has awakened ")
						.withStyle(ChatFormatting.GOLD).append(AuraLabel.of(aura)).append(Component.literal(" at the altar and unlocked " + name + "!")
								.withStyle(ChatFormatting.GOLD)), false);
			}
		}
		if (t > REVEAL) {
			// set down again
			boolean above = p.getY() > c.y + 0.15;
			Ultimates.move(p, above ? new Vec3(0, -0.1, 0) : Vec3.ZERO);
			if (t % 3 == 0) AuraFx.particles(level, gold, chest.x, chest.y, chest.z, 6, 0.6, 0.8, 0.6, 0.02);
			if (t % 2 == 0 && t < REVEAL + 40) for (int y = 0; y < 30; y += 3) AuraFx.particles(level, ParticleTypes.END_ROD, c.x, c.y - 1 + y, c.z, 1, 0.2, 0.6, 0.2, 0);
		}
	}

	/** A few specks along the way from {@code from} to {@code to}, bunched round {@code phase} (0..1) so they read as flowing. */
	private static void stream(ServerLevel level, Vec3 from, Vec3 to, ParticleOptions particle, double phase) {
		for (int k = 0; k < 5; k++) {
			double f = (phase + k * 0.2) % 1.0;
			Vec3 at = from.lerp(to, f).add(0, Math.sin(f * Math.PI) * 1.2, 0);
			AuraFx.particles(level, particle, at.x, at.y, at.z, 2, 0.06, 0.06, 0.06, 0);
		}
	}

	/** A ring of {@code marks} short dashes, turned by {@code spin}. */
	private static void runeRing(ServerLevel level, Vec3 centre, double radius, double spin, ParticleOptions particle, int marks) {
		for (int i = 0; i < marks; i++) {
			double a = spin + 2 * Math.PI * i / marks;
			for (int k = 0; k < 2; k++) {
				double b = a + k * 0.07;
				AuraFx.particles(level, particle, centre.x + Math.cos(b) * radius, centre.y, centre.z + Math.sin(b) * radius, 1, 0, 0, 0, 0);
			}
		}
	}

	private static void strike(ServerLevel level, Vec3 at) {
		LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
		if (bolt == null) return;
		bolt.moveTo(at.x, at.y, at.z);
		bolt.setVisualOnly(true);
		level.addFreshEntity(bolt);
	}

	/** The particle each aura shows itself with. */
	private static ParticleOptions mote(AuraType aura) {
		return switch (aura) {
			case FIRE -> ParticleTypes.FLAME;
			case WATER -> ParticleTypes.BUBBLE_POP;
			case WIND -> ParticleTypes.CLOUD;
			case FROST -> ParticleTypes.SNOWFLAKE;
			case VERDANT -> ParticleTypes.CHERRY_LEAVES;
			case THUNDER -> ParticleTypes.ELECTRIC_SPARK;
			case EARTH -> ParticleTypes.MYCELIUM;
			case LIGHT -> ParticleTypes.END_ROD;
			case BLOOD -> ParticleTypes.DAMAGE_INDICATOR;
			case SHADOW -> ParticleTypes.SQUID_INK;
			case MAGE -> ParticleTypes.ENCHANT;
			case FATE -> ParticleTypes.WAX_ON;
			case SAND -> new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.FALLING_DUST, net.minecraft.world.level.block.Blocks.SAND.defaultBlockState());
			case SPIRIT -> ParticleTypes.SCULK_SOUL;
			case REDSTONE -> net.minecraft.core.particles.DustParticleOptions.REDSTONE;
			case GRAVITY -> ParticleTypes.REVERSE_PORTAL;
			default -> ParticleTypes.ENCHANT;
		};
	}

	private static SoundEvent voice(AuraType aura) {
		return switch (aura) {
			case FIRE -> AuraSounds.BLAZE_SHOOT.value();
			case WATER -> AuraSounds.PLAYER_SPLASH_HIGH_SPEED.value();
			case WIND -> AuraSounds.BREEZE_WIND_CHARGE_BURST.value();
			case FROST -> AuraSounds.GLASS_BREAK.value();
			case VERDANT -> AuraSounds.AZALEA_LEAVES_BREAK.value();
			case THUNDER -> AuraSounds.TRIDENT_THUNDER.value();
			case EARTH -> AuraSounds.DEEPSLATE_BREAK.value();
			case LIGHT -> AuraSounds.AMETHYST_BLOCK_RESONATE.value();
			case BLOOD -> AuraSounds.WARDEN_HEARTBEAT.value();
			case SHADOW -> AuraSounds.ENDERMAN_STARE.value();
			case MAGE -> AuraSounds.ILLUSIONER_CAST_SPELL.value();
			case FATE -> AuraSounds.BOOK_PAGE_TURN.value();
			case SAND -> AuraSounds.SAND_BREAK.value();
			case SPIRIT -> AuraSounds.SOUL_ESCAPE.value();
			case REDSTONE -> AuraSounds.REDSTONE_UNFOLD.value();
			case GRAVITY -> AuraSounds.GRAVITY_MOON.value();
			default -> AuraSounds.BEACON_AMBIENT.value();
		};
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	// ---- the props: item displays with the altar models (altar_sigil under the player, altar_core over the head).
	// Spawned with the show, gone when it ends; tagged ones from a crash are dropped on load. ----

	private static final String PROP_TAG = "aurapoints_altar_prop";
	private static final Set<UUID> LIVE = new HashSet<>();
	/** Where the core hovers over the dais, and where the sigil turns (just over the dais steps). */
	private static final double CORE_Y = 3.9, SIGIL_Y = -0.35;
	private static final float CORE_SCALE = 2.2f, SIGIL_SCALE = 7.5f;
	/** The great pillars reach the ceiling with their cradle (37.6 px over the foot) and the lantern crystal in it. */
	private static final float KEYSTONE_SCALE = 2.6f;
	static final float PILLAR_SX = 4f, PILLAR_SY = (Arena.HALL_CEIL_H - 1 - KEYSTONE_SCALE - 0.2f) * 16f / 37.6f;
	/** A plinth is the same pillar, small: a good block wide, its cradle over head height; the crystal floats in it. */
	private static final float PLINTH_SX = 1.75f, PLINTH_SY = 1.05f, CAP_SCALE = 2.4f, CAP_HOVER = 0.2f;
	/** ... and its size on the way to and round the player. */
	private static final float FLY_SCALE = 1.2f;
	/** Where a crystal's middle floats over its plinth's foot: the model's cradle ends 29.6 px up from the foot at -8, the crystal's base is 7.6 px under its middle. */
	private static final double CAP_Y = (29.6 + 8) / 16.0 * PLINTH_SY + 7.6 / 16.0 * CAP_SCALE + CAP_HOVER;

	private static Vec3 capHome(int i, int n) {
		return crystal(i, n).add(0, CAP_Y, 0);
	}

	public static boolean isLeftover(Entity e) {
		if (e.getTags().contains(CRYSTAL_TAG)) return e.getServer() != null && !e.getTags().contains(layoutTag(serial(AuraState.get(e.getServer()))));
		return e.getTags().contains(PROP_TAG) && !LIVE.contains(e.getUUID());
	}

	/** How many ritual props are up (the dev test). */
	public static int liveProps() {
		return LIVE.size();
	}

	private static Display.ItemDisplay prop(ServerLevel level, Vec3 at, ItemStack stack) {
		Display.ItemDisplay d = new Display.ItemDisplay(EntityType.ITEM_DISPLAY, level);
		d.setPos(at.x, at.y, at.z);
		((ItemDisplayAccessor) d).aurapoints$setItemStack(stack);
		((ItemDisplayAccessor) d).aurapoints$setItemTransform(ItemDisplayContext.FIXED);
		DisplayAccessor acc = (DisplayAccessor) d;
		acc.aurapoints$setPosRotInterpolationDuration(3);
		acc.aurapoints$setViewRange(3.0f);
		acc.aurapoints$setBrightnessOverride(new Brightness(15, 15));
		acc.aurapoints$setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.001f), null));
		d.addTag(PROP_TAG);
		LIVE.add(d.getUUID());
		level.addFreshEntity(d);
		return d;
	}

	/** Scale and turn about Y, the client easing over {@code ticks}. */
	private static void pose(Display.ItemDisplay d, float scale, double yaw, int ticks) {
		if (d == null || d.isRemoved()) return;
		DisplayAccessor acc = (DisplayAccessor) d;
		acc.aurapoints$setTransformation(new Transformation(new Vector3f(), new Quaternionf().rotationY((float) yaw), new Vector3f(Math.max(0.001f, scale)), null));
		acc.aurapoints$setInterpolationDuration(ticks);
		d.getEntityData().set(DisplayAccessor.aurapoints$startDelta(), 0, true);
	}

	/** The pillar body: a (non-uniform) scale, no turn, no easing. */
	private static void poseXyz(Display.ItemDisplay d, Vector3f scale) {
		if (d == null || d.isRemoved()) return;
		((DisplayAccessor) d).aurapoints$setTransformation(new Transformation(new Vector3f(), new Quaternionf(), scale, null));
	}

	private static void spawnProps(ServerLevel level, Run r) {
		Vec3 c = Arena.ALTAR;
		r.sigil = prop(level, c.add(0, SIGIL_Y, 0), new ItemStack(com.toast.aurapoints.AuraPoints.ALTAR_SIGIL.get()));
		r.core = prop(level, c.add(0, CORE_Y, 0), new ItemStack(com.toast.aurapoints.AuraPoints.ALTAR_CORE.get()));
		r.hall = Hall.of(level, auras().size());
	}

	// ---- the Altar Hall's glow (5.30, 6.1): eight great pillars (vanilla blackstone textures, not lit up: they sit in the room's
	// own light) round barrier columns, each with six altar_vein sections, bottom to top; and per aura a small copy of the pillar
	// as a plinth with its crystal. Idle only the lowest sections glow. The great pillars wear the colour of the last aura awakened
	// here; in the ritual they light up from the bottom. All are arena build entities (ArenaBuilder.claim); the plinths also
	// carry the number of their layout, so an older layout goes when it loads. ----

	/** The models are 1 unit = 1/16 block at scale 1; the pillar is 1/4 block per unit across (its 12-unit shaft = the 3x3 barrier) and
	 * PILLAR_SY/16 block per unit up (5.34: the pillar meets the hall's ceiling at Arena.HALL_CEIL_H). */
	static final int VEIN_SECTIONS = 6;
	private static final String PILLAR_TAG = "aurapoints_altar_pillar", RIB_TAG = "aurapoints_altar_rib", PORTAL_TAG = "aurapoints_altar_portal",
			CRYSTAL_TAG = "aurapoints_altar_crystal", VEIN_TAG = "aurapoints_altar_vein", CAP_TAG = "aurapoints_altar_cap";
	/** The great pillars' colour before the first ritual: Arcane's violet, the hall's own. */
	private static final AuraType HALL_COLOUR = AuraType.MAGE;

	private static ItemStack model(net.minecraft.world.item.Item item, int number) {
		ItemStack stack = new ItemStack(item);
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(number));
		return stack;
	}

	private static ItemStack vein(AuraType aura, int section) {
		return model(com.toast.aurapoints.AuraPoints.ALTAR_VEIN.get(), (capModel(aura) - 1) * VEIN_SECTIONS + section + 1);
	}

	/** ArenaBuilder.buildAltarHall: the great pillars and their veins (the barrier column inside is ArenaBuilder's). */
	static void spawnPillars(ServerLevel level) {
		for (int i = 0; i < Arena.PILLARS; i++) {
			// model y -8 = the pillar's foot (floor + 1); the display sits on the model's middle
			Vec3 at = pillar(i).add(0, PILLAR_SY, 0);
			Display.ItemDisplay body = staticDisplay(level, at, new ItemStack(com.toast.aurapoints.AuraPoints.ALTAR_PILLAR.get()), false);
			poseXyz(body, new Vector3f(PILLAR_SX, PILLAR_SY, PILLAR_SX));
			body.addTag(PILLAR_TAG);
			for (int k = 0; k < VEIN_SECTIONS; k++) {
				Display.ItemDisplay d = staticDisplay(level, at, vein(HALL_COLOUR, k), true);
				d.addTag(RIB_TAG);
				d.addTag(RIB_TAG + "_" + i + "_" + k);
				rib(d, k == 0, 0);
			}
		}
	}

	private static int serial(AuraState state) {
		int cut = state.altarLayout.indexOf('|');
		return cut < 0 ? 0 : Integer.parseInt(state.altarLayout.substring(0, cut));
	}

	private static String layoutTag(int serial) {
		return CRYSTAL_TAG + "_layout_" + serial;
	}

	/**
	 * The crystals on their plinths, one per aura. They are no part of the map: when the auras are others than the ones that
	 * stand there (a new aura, a ..._ROLLABLE switch), only they are laid out again. {@code force}: the hall was just built.
	 */
	public static void arrange(ServerLevel level, boolean force) {
		if (run != null) return;
		AuraState state = AuraState.get(level.getServer());
		List<AuraType> auras = auras();
		String want = String.join(",", auras.stream().map(AuraType::id).toList());
		if (!force && state.altarLayout.substring(state.altarLayout.indexOf('|') + 1).equals(want)) return;
		int serial = serial(state) + 1;
		for (Display.ItemDisplay d : displays(level)) if (d.getTags().contains(CRYSTAL_TAG)) d.discard(); // the unloaded ones: isLeftover
		state.altarLayout = serial + "|" + want;
		state.markDirty();
		// their collision: a barrier post two high (the great pillars' columns are further in)
		int r = (int) Math.ceil(Arena.CRYSTAL_RING) + 1;
		for (BlockPos pos : BlockPos.betweenClosed(Arena.ALTAR_X - r, Arena.FLOOR + 1, -r, Arena.ALTAR_X + r, Arena.FLOOR + 2, r)) {
			double d = Math.hypot(pos.getX() - Arena.ALTAR_X, pos.getZ());
			if (d > Arena.CRYSTAL_RING - 2 && level.getBlockState(pos).is(Blocks.BARRIER)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		int n = auras.size();
		for (int i = 0; i < n; i++) {
			Vec3 foot = crystal(i, n);
			for (int y = 0; y < 2; y++) level.setBlock(BlockPos.containing(foot.x, foot.y + y, foot.z), Blocks.BARRIER.defaultBlockState(), Block.UPDATE_CLIENTS);
			Vec3 at = foot.add(0, PLINTH_SY, 0);
			Display.ItemDisplay body = staticDisplay(level, at, new ItemStack(com.toast.aurapoints.AuraPoints.ALTAR_PILLAR.get()), false, CRYSTAL_TAG, layoutTag(serial));
			poseXyz(body, new Vector3f(PLINTH_SX, PLINTH_SY, PLINTH_SX));
			for (int k = 0; k < VEIN_SECTIONS; k++) {
				light(staticDisplay(level, at, vein(auras.get(i), k), true, CRYSTAL_TAG, layoutTag(serial), VEIN_TAG, VEIN_TAG + "_" + i + "_" + k), k < IDLE_VEINS, 0);
			}
			Display.ItemDisplay cap = staticDisplay(level, capHome(i, n), model(com.toast.aurapoints.AuraPoints.ALTAR_CAP.get(), capModel(auras.get(i))), true,
					CRYSTAL_TAG, layoutTag(serial), CAP_TAG, CAP_TAG + "_" + i);
			((DisplayAccessor) cap).aurapoints$setPosRotInterpolationDuration(3);
			pose(cap, CAP_SCALE, i, 0);
		}
		com.toast.aurapoints.AuraPoints.LOGGER.info("Altar Hall: {} crystals laid out (layout {}).", n, serial);
	}

	/** This many of a plinth's vein sections glow while nothing happens. */
	private static final int IDLE_VEINS = 4;

	private static List<Display.ItemDisplay> displays(ServerLevel level) {
		Vec3 c = Arena.ALTAR;
		return level.getEntitiesOfClass(Display.ItemDisplay.class, new net.minecraft.world.phys.AABB(c, c).inflate(Arena.ROOM_R, 20, Arena.ROOM_R));
	}

	/** What glows in the hall, by its tags (loaded ones only, the rest is null): the crystals, their plinths' veins and the great pillars' ribs. */
	private record Hall(Display.ItemDisplay[] caps, Display.ItemDisplay[][] veins, Display.ItemDisplay[][] ribs) {

		static Hall of(ServerLevel level, int n) {
			Hall h = new Hall(new Display.ItemDisplay[n], new Display.ItemDisplay[n][VEIN_SECTIONS], new Display.ItemDisplay[Arena.PILLARS][VEIN_SECTIONS]);
			for (Display.ItemDisplay d : displays(level)) {
				for (String tag : d.getTags()) {
					if (tag.startsWith(CAP_TAG + "_")) put(h.caps, d, tag, CAP_TAG);
					else if (tag.startsWith(VEIN_TAG + "_")) put(h.veins, d, tag, VEIN_TAG);
					else if (tag.startsWith(RIB_TAG + "_")) put(h.ribs, d, tag, RIB_TAG);
				}
			}
			return h;
		}

		/** Every crystal is found (what belongs to them loads together with them). */
		boolean whole() {
			for (Display.ItemDisplay cap : caps) if (cap == null || cap.isRemoved()) return false;
			return true;
		}

		private static void put(Object[] into, Display.ItemDisplay d, String tag, String head) {
			String[] at = tag.substring(head.length() + 1).split("_");
			int i = Integer.parseInt(at[0]);
			if (i >= into.length) return;
			if (into[i] instanceof Display.ItemDisplay[] col) col[Integer.parseInt(at[1])] = d;
			else if (into instanceof Display.ItemDisplay[] row) row[i] = d;
		}
	}

	/** The swirl in the island's arch ({@code foot}: the opening's bottom middle), facing along x. */
	static void spawnPortal(ServerLevel level, Vec3 foot) {
		Display.ItemDisplay d = staticDisplay(level, foot.add(0, Arena.PORTAL_H / 2.0, 0), new ItemStack(com.toast.aurapoints.AuraPoints.ALTAR_PORTAL.get()), true);
		d.setYRot(90f);
		d.addTag(PORTAL_TAG);
		DisplayAccessor acc = (DisplayAccessor) d;
		acc.aurapoints$setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(Arena.PORTAL_W, Arena.PORTAL_H, 1f), null));
	}

	/** The same in the hall's west door. */
	static void spawnExitPortal(ServerLevel level, Vec3 foot) {
		spawnPortal(level, foot);
	}

	private static Display.ItemDisplay staticDisplay(ServerLevel level, Vec3 at, ItemStack stack, boolean glow, String... tags) {
		Display.ItemDisplay d = new Display.ItemDisplay(EntityType.ITEM_DISPLAY, level);
		d.setPos(at.x, at.y, at.z);
		((ItemDisplayAccessor) d).aurapoints$setItemStack(stack);
		((ItemDisplayAccessor) d).aurapoints$setItemTransform(ItemDisplayContext.FIXED);
		DisplayAccessor acc = (DisplayAccessor) d;
		acc.aurapoints$setViewRange(4.0f);
		if (glow) acc.aurapoints$setBrightnessOverride(new Brightness(15, 15));
		for (String tag : tags) d.addTag(tag); // before it joins: isLeftover asks for them
		ArenaBuilder.claim(d);
		level.addFreshEntity(d);
		return d;
	}

	/** A plinth's vein section on (full size) or off (shrunk to nothing), easing over {@code ticks}. */
	static void light(Display.ItemDisplay d, boolean on, int ticks) {
		shine(d, on ? new Vector3f(PLINTH_SX, PLINTH_SY, PLINTH_SX) : new Vector3f(0.001f), ticks);
	}

	/** The same for a great pillar's. */
	private static void rib(Display.ItemDisplay d, boolean on, int ticks) {
		shine(d, on ? new Vector3f(PILLAR_SX, PILLAR_SY, PILLAR_SX) : new Vector3f(0.001f), ticks);
	}

	private static void shine(Display.ItemDisplay d, Vector3f scale, int ticks) {
		if (d == null || d.isRemoved()) return;
		DisplayAccessor acc = (DisplayAccessor) d;
		acc.aurapoints$setTransformation(new Transformation(new Vector3f(), new Quaternionf(), scale, null));
		acc.aurapoints$setInterpolationDuration(ticks);
		d.getEntityData().set(DisplayAccessor.aurapoints$startDelta(), 0, true);
	}


	// ---- the keeper's lore (5.31): a few lines per aura ----

	private static final Map<AuraType, String[]> LORE = new java.util.EnumMap<>(AuraType.class);

	static {
		LORE.put(AuraType.SHADOW, new String[]{"Before the first dawn there was only the dark, and it was not empty.",
				"Shadow is what learned to move in it unseen. Its crystal was raised in a night that never lifted.",
				"Those who wake it learn the dark was never against them."});
		LORE.put(AuraType.WATER, new String[]{"The deep remembers every shore it ever touched.",
				"Water's crystal stood under a sea that has long since left, and the veins still run like a tide.",
				"It heals as easily as it drowns. The awakened decide which."});
		LORE.put(AuraType.FIRE, new String[]{"The first flame was stolen, they say, and it has burned angry ever since.",
				"Fire's crystal is the warmest stone in the hall; keepers once cooked on it.",
				"Waking it is easy. Keeping it from waking you is the hard part."});
		LORE.put(AuraType.WIND, new String[]{"Wind has no home, so it built one out of the space between things.",
				"Its crystal hums when no one is near, a note too high to hear for long.",
				"The awakened stop falling. They only ever land."});
		LORE.put(AuraType.FROST, new String[]{"Frost is patience made into a weapon.",
				"Its crystal was cut from a glacier that took ten thousand winters to reach the sea.",
				"What it holds, it holds still. Even time, for a breath."});
		LORE.put(AuraType.VERDANT, new String[]{"Everything that grows is a little bit stubborn.",
				"Verdant's crystal had roots before the hall had walls; the floor around it is still cracked.",
				"It feeds, it binds, it poisons - and it always comes back."});
		LORE.put(AuraType.THUNDER, new String[]{"Thunder is the sky losing its temper.",
				"Its crystal was struck a hundred times on the night it was raised and never fell.",
				"The awakened move first and explain later."});
		LORE.put(AuraType.EARTH, new String[]{"Under every island here is older stone, and it is listening.",
				"Earth's crystal is the only one the hall was built around rather than beside.",
				"It asks for nothing but weight. Give it yours."});
		LORE.put(AuraType.LIGHT, new String[]{"Light does not chase the dark away. It just refuses to leave.",
				"Its crystal was the last raised, to see the others by.",
				"Those who wake it carry a little dawn with them."});
		LORE.put(AuraType.BLOOD, new String[]{"Every aura costs something. Blood just says so out loud.",
				"Its crystal was the price of the hall; the keepers do not say whose.",
				"The awakened know exactly what they can spare - and spend it."});
		LORE.put(AuraType.MAGE, new String[]{"Magic was never a gift. It is a muscle, and the mage trains it every day.",
				"Its crystal was carved by apprentices, one rune per lesson, until it glowed on its own.",
				"The awakened hold a prism that splits light like a scholar splits hairs."});
		LORE.put(AuraType.FATE, new String[]{"Fate is not written. It is dealt, face down, by someone who will not say who shuffled.",
				"It has no crystal here. The keepers lost it in a game, and never told the hall what they had bet.",
				"The awakened know every card in the deck, and still they gasp at each one."});
		LORE.put(AuraType.SAND, new String[]{"Every mountain ends as sand, if you wait. Sand is what is left when stone stops being proud.",
				"Its crystal was raised twice. In the morning there was only a heap, and it looked pleased with itself.",
				"The awakened never hold their ground. They let it go, and see who sinks."});
		LORE.put(AuraType.SPIRIT, new String[]{"The dead do not leave. They stand a little to the side, and wait to be asked.",
				"Its crystal went up last. The builders counted the crystals every evening, and always found one too many.",
				"The awakened call the riders by name. Nobody has ever heard one answer, but they always come."});
		LORE.put(AuraType.REDSTONE, new String[]{"It was no gift. Somebody built it, and the crystal let them.",
				"Its crystal was still ticking when they carried it in. The builders took it apart to look, and had two parts left over.",
				"The awakened are never finished. Ask one about the noise in the left boot, and bring a chair."});
		LORE.put(AuraType.GRAVITY, new String[]{"Everything falls. The only question is where, and this aura asks it out loud.",
				"The builders hung its crystal up first and built the pillar under it later. It never noticed.",
				"The awakened leave the ground without saying goodbye. Look up, and then step aside."});
	}

	/** /aura altar lore [aura]: the keeper's story of a pillar (the aura you hold without an argument). */
	public static void lore(ServerPlayer player, AuraType aura) {
		boolean hidden = aura != null && aura.hidden() && !com.toast.aurapoints.AuraCommand.isOwner(player) && AuraState.get(player.getServer()).getOrCreate(player.getUUID()).aura != aura;
		if (aura == null || hidden || !LORE.containsKey(aura)) {
			player.sendSystemMessage(Component.literal("The keeper has no story for that.").withStyle(ChatFormatting.GRAY));
			return;
		}
		player.sendSystemMessage(Component.literal("✦ The " + aura.displayName + " crystal ✦").withStyle(st -> st.withColor(net.minecraft.network.chat.TextColor.fromRgb(aura.rgb)).withBold(true)));
		for (String line : LORE.get(aura)) player.sendSystemMessage(Component.literal("  " + line).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
	}

	// ---- the living hall (5.31): the crystals turn on their plinths; your aura's answers you; each murmurs its element ----

	private static final Map<Integer, Long> PULSED = new HashMap<>();

	private static void tickHall(MinecraftServer server, ServerLevel arena) {
		long now = server.getTickCount();
		if (now % 10 != 0 || run != null) return;
		List<AuraType> auras = auras();
		int n = auras.size();
		Hall hall = null;
		java.util.Set<Integer> heard = new java.util.HashSet<>();
		for (ServerPlayer p : arena.players()) {
			if (p.isSpectator() || !Arena.inAltarRoom(p)) continue;
			AuraType own = AuraState.get(server).getOrCreate(p.getUUID()).aura;
			if (hall == null) hall = Hall.of(arena, n);
			for (int i = 0; i < n; i++) {
				Vec3 at = crystal(i, n);
				double dx = p.getX() - at.x, dz = p.getZ() - at.z, d2 = dx * dx + dz * dz;
				// next to a pillar: its name and how to hear its story
				if (d2 <= 2.5 * 2.5 && now % 20 == 0) {
					AuraType a = auras.get(i);
					p.displayClientMessage(Component.literal(a.displayName + " crystal  ·  ").withStyle(st -> st.withColor(net.minecraft.network.chat.TextColor.fromRgb(a.rgb)))
							.append(Component.literal("/aura altar lore " + a.id()).withStyle(ChatFormatting.GRAY)), true);
				}
				// your own aura's pillar: its veins rise to the top and settle again
				if (auras.get(i) == own && d2 <= 4 * 4 && now >= PULSED.getOrDefault(i, 0L)) {
					PULSED.put(i, now + 80);
					Display.ItemDisplay[] col = hall.veins[i];
					for (int k = IDLE_VEINS; k < VEIN_SECTIONS; k++) {
						Display.ItemDisplay d = col[k];
						int up = k * 3;
						AuraFx.later(server, up, () -> light(d, true, 3));
						AuraFx.later(server, 30 + (VEIN_SECTIONS - k) * 3, () -> {
							if (run == null) light(d, false, 8);
						});
					}
					sound(arena, at.add(0, 2, 0), AuraSounds.AMETHYST_BLOCK_RESONATE.value(), 0.7f, 0.8f);
				}
				if (d2 <= 6 * 6) heard.add(i);
			}
		}
		if (hall != null && now % 40 == 0) {
			for (int i = 0; i < n; i++) {
				Display.ItemDisplay cap = hall.caps[i];
				if (cap == null) continue;
				if (cap.position().distanceToSqr(capHome(i, n)) > 0.001) cap.setPos(capHome(i, n)); // a stop in the middle of a ritual left it out
				pose(cap, CAP_SCALE, i + now / 40 * 0.8, 40);
			}
		}
		// the murmur: now and then, quietly, from a crystal someone stands near
		if (now % 40 == 0) {
			for (int i : heard) {
				if (arena.random.nextInt(3) != 0) continue;
				Vec3 at = crystal(i, n).add(0, 2, 0);
				level(arena, at, murmur(auras.get(i)));
			}
		}
	}

	private static void level(ServerLevel level, Vec3 at, SoundEvent sound) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.AMBIENT, 0.35f, 0.8f + level.random.nextFloat() * 0.3f);
	}

	/** Each pillar's quiet sound. */
	private static SoundEvent murmur(AuraType aura) {
		return switch (aura) {
			case FIRE -> AuraSounds.CAMPFIRE_CRACKLE.value();
			case WATER -> AuraSounds.POINTED_DRIPSTONE_DRIP_WATER.value();
			case WIND -> AuraSounds.BREEZE_IDLE_AIR.value();
			case FROST -> AuraSounds.POWDER_SNOW_STEP.value();
			case VERDANT -> AuraSounds.AZALEA_LEAVES_STEP.value();
			case THUNDER -> AuraSounds.COPPER_BULB_TURN_ON.value();
			case EARTH -> AuraSounds.DEEPSLATE_STEP.value();
			case LIGHT -> AuraSounds.AMETHYST_BLOCK_CHIME.value();
			case BLOOD -> AuraSounds.WARDEN_HEARTBEAT.value();
			case SHADOW -> AuraSounds.SCULK_CLICKING.value();
			case MAGE -> AuraSounds.AMETHYST_BLOCK_RESONATE.value();
			case FATE -> AuraSounds.NOTE_BLOCK_CHIME.value();
			case SAND -> AuraSounds.SAND_STEP.value();
			case SPIRIT -> AuraSounds.AMBIENT_SOUL_SAND_VALLEY_ADDITIONS.value();
			case REDSTONE -> AuraSounds.REDSTONE_FOLD.value();
			case GRAVITY -> AuraSounds.GRAVITY_SHIFT.value();
			default -> AuraSounds.AMETHYST_BLOCK_CHIME.value();
		};
	}

	// ---- watching (5.31): when a ritual starts, everyone else in the arena may come and watch ----

	private static void invite(ServerPlayer p, AuraType aura) {
		ServerLevel arena = Arena.level(p.getServer());
		if (arena == null) return;
		Component name = Component.literal(p.getGameProfile().getName()).withStyle(ChatFormatting.WHITE);
		for (ServerPlayer o : arena.players()) {
			if (o == p) continue;
			if (Arena.inAltarRoom(o)) {
				AuraFx.title(o, Component.literal(p.getGameProfile().getName() + "'s ritual").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
						Component.empty().append(AuraLabel.of(aura)).append(Component.literal(" awakens").withStyle(ChatFormatting.GRAY)));
			} else {
				o.sendSystemMessage(Component.literal("✦ ").withStyle(ChatFormatting.GOLD).append(name)
						.append(Component.literal(" begins the Awakening ritual of ").withStyle(ChatFormatting.GOLD)).append(AuraLabel.of(aura))
						.append(Component.literal("  ")).append(button("[Watch]", ChatFormatting.GREEN, "/aura altar watch", "Into the Altar Hall to watch")));
			}
		}
	}

	/** /aura altar watch: into the hall while a ritual runs. */
	public static void watch(ServerPlayer player) {
		Run r = run;
		if (r == null || r.id.equals(player.getUUID())) {
			player.sendSystemMessage(Component.literal("No ritual to watch right now.").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (!Arena.in(player) || Duel.isIn(player) || Match.isIn(player)) {
			player.sendSystemMessage(Component.literal("Join the Aura Arena (and leave your match) to watch.").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (!Arena.inAltarRoom(player)) travel(player, Arena.ROOM_ENTRY);
	}

	// ---- the portal's colour (5.31): it flashes the aura of whoever walks through ----


	/** Dev test: auras in the hall without a story. */
	public static List<AuraType> devLoreMissing() {
		return auras().stream().filter(a -> !LORE.containsKey(a)).toList();
	}

	/** Dev test: crystals more than half a block off their plinth. */
	public static int devAway(ServerLevel level) {
		int away = 0, n = auras().size();
		Display.ItemDisplay[] caps = Hall.of(level, n).caps();
		for (int i = 0; i < n; i++) if (caps[i] != null && caps[i].position().distanceTo(capHome(i, n)) > 0.5) away++;
		return away;
	}

	/** Dev test: portals flashed for {@code p} walking from the island arch into the hall (count tinted). */
	public static int devFlash(ServerPlayer p) {
		flashPortals(p, new Vec3(Arena.ISLAND_X + 0.5, Arena.FLOOR + 3.5, 0.5), Arena.ROOM_ENTRY);
		return IRISES.size();
	}

	/** A portal's colour overlay while it is open: the display, and when it starts closing. */
	private record Iris(Display.ItemDisplay overlay, long closeAt) {
	}

	/** Base portal display uuid -> its open overlay. */
	private static final Map<UUID, Iris> IRISES = new HashMap<>();
	private static final int IRIS_OPEN = 8, IRIS_HOLD = 50, IRIS_CLOSE = 14;

	/**
	 * The colour change as an iris (5.33): a second swirl in the walker's aura colour, a hair thicker than the base one
	 * (no z-fighting), opens from the middle over the purple, holds, and closes back to it - no hard swap. A new walker
	 * while it is open recolours it and keeps it open.
	 */
	private static void flashPortals(ServerPlayer p, Vec3 from, Vec3 to) {
		AuraType aura = AuraState.get(p.getServer()).getOrCreate(p.getUUID()).aura;
		if (aura == null || !LORE.containsKey(aura)) return;
		ServerLevel level = p.serverLevel();
		long now = p.getServer().getTickCount();
		for (Vec3 near : new Vec3[]{from, to}) {
			for (Display.ItemDisplay d : level.getEntitiesOfClass(Display.ItemDisplay.class, new net.minecraft.world.phys.AABB(near, near).inflate(7, 9, 7),
					d -> d.getTags().contains(PORTAL_TAG))) {
				ItemStack tinted = new ItemStack(com.toast.aurapoints.AuraPoints.ALTAR_PORTAL.get());
				tinted.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(capModel(aura)));
				Iris open = IRISES.get(d.getUUID());
				Display.ItemDisplay overlay;
				if (open != null && !open.overlay.isRemoved()) {
					overlay = open.overlay;
					((ItemDisplayAccessor) overlay).aurapoints$setItemStack(tinted);
					irisScale(overlay, 1f, 4);
				} else {
					overlay = prop(level, d.position(), tinted);
					overlay.setYRot(90f);
					irisScale(overlay, 0.02f, 0);
					// next tick, so the client has the small size to ease from
					Display.ItemDisplay o = overlay;
					AuraFx.later(p.getServer(), 1, () -> irisScale(o, 1f, IRIS_OPEN));
				}
				IRISES.put(d.getUUID(), new Iris(overlay, now + IRIS_OPEN + IRIS_HOLD));
				AuraFx.burst(level, d.getX(), d.getY(), d.getZ(), AuraFx.dust(aura.rgb, 1.6f), 50, 1.4, 0.12);
				AuraFx.ring(level, d.getX(), d.getY(), d.getZ(), 2.5, AuraFx.dust(aura.rgb, 1.2f), 30);
			}
		}
	}

	/** The overlay at {@code k} of the opening's size (thicker than the base pane so it sits in front on both sides). */
	private static void irisScale(Display.ItemDisplay d, float k, int ticks) {
		if (d == null || d.isRemoved()) return;
		DisplayAccessor acc = (DisplayAccessor) d;
		float kk = Math.max(0.001f, k);
		acc.aurapoints$setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(Arena.PORTAL_W * kk, Arena.PORTAL_H * kk, 1.6f), null));
		acc.aurapoints$setInterpolationDuration(ticks);
		d.getEntityData().set(DisplayAccessor.aurapoints$startDelta(), 0, true);
	}

	/** Every tick: open irises past their hold close, closed ones go; the portals breathe a few particles out. */
	private static void tickIrises(MinecraftServer server, ServerLevel arena) {
		long now = server.getTickCount();
		for (var it = IRISES.entrySet().iterator(); it.hasNext(); ) {
			Iris iris = it.next().getValue();
			if (iris.overlay.isRemoved()) {
				it.remove();
				continue;
			}
			if (now == iris.closeAt) irisScale(iris.overlay, 0.02f, IRIS_CLOSE);
			if (now >= iris.closeAt + IRIS_CLOSE) {
				LIVE.remove(iris.overlay.getUUID());
				iris.overlay.discard();
				it.remove();
			}
		}
		// the swirl breathes: specks drift out of each portal someone is near
		if (now % 3 != 0) return;
		for (Vec3 c : new Vec3[]{new Vec3(Arena.ISLAND_X + 0.5, Arena.FLOOR + 1 + Arena.PORTAL_H / 2.0, 0.5),
				new Vec3(Arena.ALTAR_X - Arena.ROOM_R - 0.5, Arena.FLOOR + 1 + Arena.PORTAL_H / 2.0, 0.5)}) {
			if (arena.getNearestPlayer(c.x, c.y, c.z, 24, false) == null) continue;
			for (int k = 0; k < 2; k++) {
				double z = c.z + (arena.random.nextDouble() - 0.5) * (Arena.PORTAL_W - 1);
				double y = c.y + (arena.random.nextDouble() - 0.5) * (Arena.PORTAL_H - 1.5);
				double side = arena.random.nextBoolean() ? 1 : -1;
				arena.sendParticles(ParticleTypes.REVERSE_PORTAL, c.x + side * 0.2, y, z, 1, 0.05 * side, 0.02, 0, 0.05);
				if (arena.random.nextInt(4) == 0) arena.sendParticles(AuraFx.dust(0xB060FF, 0.8f), c.x + side * 0.3, y, z, 1, 0.1, 0.1, 0.1, 0);
			}
		}
	}

	// ---- the portals: walk into the island's arch to reach the hall, into the hall's door to get back ----

	private static final Map<UUID, Long> PORTAL_COOLDOWN = new HashMap<>();

	/** Where a portal at this spot sends you, or null: the island's arch to the hall, the hall's door to the island. */
	public static Vec3 portalTarget(Vec3 pos) {
		if (pos.y < Arena.FLOOR + 1 - 0.01 || pos.y >= Arena.FLOOR + 1 + Arena.PORTAL_H || Math.abs(pos.z - 0.5) > Arena.PORTAL_W / 2.0) return null;
		if (Math.abs(pos.x - (Arena.ISLAND_X + 0.5)) <= 0.35) return Arena.ROOM_ENTRY;
		if (Math.abs(pos.x - (Arena.ALTAR_X - Arena.ROOM_R - 0.5)) <= 0.35) return Arena.ISLAND_RETURN;
		return null;
	}

	private static void tickPortals(MinecraftServer server) {
		tickEntering(server);
		ServerLevel arena = Arena.level(server);
		if (arena == null) return;
		tickIrises(server, arena);
		if (arena.players().isEmpty()) return;
		if (server.getTickCount() % 200 == 0) arrange(arena, false);
		tickHall(server, arena);
		long now = server.getTickCount();
		for (ServerPlayer p : arena.players()) {
			if (p.isSpectator() || inRitual(p) || ENTERING.containsKey(p.getUUID())) continue;
			Vec3 to = portalTarget(p.position());
			if (to == null || now < PORTAL_COOLDOWN.getOrDefault(p.getUUID(), 0L)) continue;
			PORTAL_COOLDOWN.put(p.getUUID(), now + ENTER_TICKS + 40);
			enter(p, to);
		}
	}

	// ---- going in (5.32): held at the portal for ENTER_TICKS while a spiral winds up round you and the screen goes purple ----

	static final int ENTER_TICKS = 18;
	private record Entering(Vec3 to, Vec3 at, long start) {
	}

	private static final Map<UUID, Entering> ENTERING = new HashMap<>();

	private static void enter(ServerPlayer p, Vec3 to) {
		Vec3 at = p.position();
		ENTERING.put(p.getUUID(), new Entering(to, at, p.getServer().getTickCount()));
		Ultimates.hold(p);
		Ultimates.move(p, Vec3.ZERO);
		AuraType aura = AuraState.get(p.getServer()).getOrCreate(p.getUUID()).aura;
		NetworkHandler.sendFx(p, FxPacket.PORTAL, ENTER_TICKS, Integer.toHexString(aura == null ? 0x9A3CFF : aura.rgb));
		ServerLevel level = p.serverLevel();
		level.playSound(null, at.x, at.y, at.z, AuraSounds.PORTAL_TRIGGER.value(), SoundSource.PLAYERS, 0.5f, 1.6f);
		level.playSound(null, at.x, at.y, at.z, AuraSounds.BEACON_POWER_SELECT.value(), SoundSource.PLAYERS, 0.8f, 1.4f);
	}

	private static void tickEntering(MinecraftServer server) {
		if (ENTERING.isEmpty()) return;
		long now = server.getTickCount();
		for (var it = ENTERING.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			Entering en = e.getValue();
			if (p == null || !p.isAlive() || !Arena.in(p)) {
				if (p != null) Ultimates.release(p);
				it.remove();
				continue;
			}
			int t = (int) (now - en.start);
			ServerLevel level = p.serverLevel();
			AuraType aura = AuraState.get(server).getOrCreate(p.getUUID()).aura;
			ParticleOptions dust = AuraFx.dust(aura == null ? 0x9A3CFF : aura.rgb, 1.2f);
			// a spiral winding up round you, tighter as it goes
			double k = t / (double) ENTER_TICKS;
			for (int arm = 0; arm < 3; arm++) {
				double ang = t * 0.55 + arm * 2 * Math.PI / 3;
				double rad = 1.3 - k * 0.9;
				double y = 0.1 + ((t * 0.12 + arm * 0.3) % 1.0) * 2.2;
				AuraFx.particles(level, dust, p.getX() + Math.cos(ang) * rad, p.getY() + y, p.getZ() + Math.sin(ang) * rad, 2, 0.03, 0.03, 0.03, 0);
				AuraFx.particles(level, ParticleTypes.REVERSE_PORTAL, p.getX() + Math.cos(ang) * rad, p.getY() + y, p.getZ() + Math.sin(ang) * rad, 1, 0, 0, 0, 0.02);
			}
			p.teleportTo(level, en.at.x, en.at.y, en.at.z, p.getYRot(), p.getXRot());
			Ultimates.move(p, Vec3.ZERO);
			if (t == ENTER_TICKS / 2) level.playSound(null, p.getX(), p.getY(), p.getZ(), AuraSounds.AMETHYST_BLOCK_RESONATE.value(), SoundSource.PLAYERS, 1.0f, 0.7f);
			if (t >= ENTER_TICKS) {
				it.remove();
				Ultimates.release(p);
				travel(p, en.to);
				flashPortals(p, en.at, en.to);
			}
		}
	}

	/** Through a portal: there, facing in, with a whoosh (both ends). */
	private static void travel(ServerPlayer p, Vec3 to) {
		ServerLevel level = p.serverLevel();
		boolean in = to == Arena.ROOM_ENTRY;
		AuraFx.burst(level, p.getX(), p.getY() + 1, p.getZ(), ParticleTypes.REVERSE_PORTAL, 40, 0.5, 0.1);
		p.teleportTo(level, to.x, to.y, to.z, in ? -90f : 90f, 0f);
		p.fallDistance = 0;
		level.playSound(null, to.x, to.y, to.z, AuraSounds.ENDERMAN_TELEPORT.value(), SoundSource.PLAYERS, 0.8f, 0.6f);
		AuraFx.burst(level, to.x, to.y + 1, to.z, ParticleTypes.REVERSE_PORTAL, 40, 0.5, 0.1);
		if (in) {
			AuraFx.title(p, Component.literal("The Altar Hall").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
					Component.literal("Talk to the keeper  ·  /aura leave to go back").withStyle(ChatFormatting.GRAY));
		}
	}

	/** /aura leave in the Altar Hall: back through the portal (a ritual running ends early). False when not in the hall. */
	public static boolean leaveRoom(ServerPlayer p) {
		if (!Arena.inAltarRoom(p)) return false;
		if (inRitual(p)) end(p.getServer(), true);
		travel(p, Arena.ISLAND_RETURN);
		PORTAL_COOLDOWN.put(p.getUUID(), (long) p.getServer().getTickCount() + 40);
		return true;
	}

	/** 5 s after the show: the way back, as a button. */
	private static void offerReturn(MinecraftServer server, UUID id) {
		AuraFx.later(server, 100, () -> {
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p == null || !Arena.inAltarRoom(p) || inRitual(p)) return;
			p.sendSystemMessage(Component.literal("✦ The ritual is done. ").withStyle(ChatFormatting.GOLD)
					.append(button("[Return to the arena]", ChatFormatting.GREEN, "/aura leave", "Back through the portal to the altar island")));
		});
	}

	/** altar_cap's custom_model_data for an aura (the model's override order; the art comes from altar/add_auras.py). An aura without one looks like Arcane. */
	static int capModel(AuraType aura) {
		return switch (aura) {
			case SHADOW -> 1;
			case WATER -> 2;
			case FIRE -> 3;
			case WIND -> 4;
			case FROST -> 5;
			case VERDANT -> 6;
			case THUNDER -> 7;
			case EARTH -> 8;
			case LIGHT -> 9;
			case BLOOD -> 10;
			case SAND -> 12;
			case SPIRIT -> 13;
			case REDSTONE -> 14;
			case GRAVITY -> 15;
			default -> 11;
		};
	}

	private static void removeProps(Run r) {
		if (r == null) return;
		// the crystals and veins are the hall's: home, and back to idle, from the top down
		if (r.hall != null) {
			int n = r.hall.caps.length;
			for (int i = 0; i < n; i++) {
				if (r.hall.caps[i] != null) r.hall.caps[i].setPos(capHome(i, n));
				pose(r.hall.caps[i], CAP_SCALE, i, 10);
				for (int k = IDLE_VEINS; k < VEIN_SECTIONS; k++) light(r.hall.veins[i][k], false, 10 + (VEIN_SECTIONS - k) * 6);
			}
			for (Display.ItemDisplay[] col : r.hall.ribs) for (int k = 1; k < VEIN_SECTIONS; k++) rib(col[k], false, 10 + (VEIN_SECTIONS - k) * 6);
		}
		r.hall = null;
		List<Display.ItemDisplay> all = new ArrayList<>();
		all.add(r.sigil);
		all.add(r.core);
		for (Display.ItemDisplay d : all) {
			if (d == null) continue;
			LIVE.remove(d.getUUID());
			d.discard();
		}
		r.sigil = r.core = null;
	}

	/** When the {@code k}-th crystal to join wakes: the aura's own at GATHER, the last one within 72 ticks after the second, however many there are. */
	private static int lit(int k, int n) {
		return k == 0 ? GATHER : GATHER + 20 + (int) (k * Math.min(6.0, 72.0 / n));
	}

	/**
	 * Where crystal {@code i} is at tick {@code t} of the show: on its plinth until it wakes, then over to a ring round the
	 * player, which turns, draws in and climbs with the ascent, bursts outwards at the reveal, and home again.
	 */
	private static Vec3 flight(int i, int own, int n, int t) {
		Vec3 home = capHome(i, n), c = Arena.ALTAR;
		double u = away(i, own, n, t);
		if (u <= 0) return home;
		double up = Math.max(0, Math.min(t, REVEAL) - ASCEND), pull = smooth(up / (REVEAL - ASCEND)), burst = smooth((t - REVEAL) / 12.0);
		double spin = 0.02 * (Math.min(t, REVEAL) - GATHER) + 0.0006 * up * up;
		double ring = 4.6 - 2.2 * pull + 5.5 * burst, high = c.y + 2.9 + 0.1 * Math.min(40, up) + 0.3 * Math.sin(t * 0.08 + i * 1.3);
		double from = Math.atan2(home.z - c.z, home.x - c.x), to = Math.PI + 2 * Math.PI * (i + 0.5) / n + spin;
		double turn = Math.IEEEremainder(to - from, 2 * Math.PI);
		double angle = from + turn * u, r = Math.hypot(home.x - c.x, home.z - c.z) * (1 - u) + ring * u;
		// round the great pillars, not through them
		double near = Math.max(0, 1 - Math.abs(r - Arena.PILLAR_RING) / 5.0);
		if (near > 0) {
			double step = 2 * Math.PI / Arena.PILLARS, off = Math.IEEEremainder(angle - pillarAngle(0), step), clear = 2.8 / r;
			if (Math.abs(off) < clear) angle += (off < 0 ? -1 : 1) * (clear - Math.abs(off)) * smooth(near * 1.8);
		}
		return new Vec3(c.x + Math.cos(angle) * r, home.y + (high - home.y) * u + 1.5 * Math.sin(Math.PI * u), c.z + Math.sin(angle) * r);
	}

	/** Turned the way it is at tick {@code t}: upright at home, over the player with its tip at them; big again on the way back. */
	private static void aim(Display.ItemDisplay cap, int i, int own, int n, int t) {
		if (cap == null || cap.isRemoved()) return;
		float u = (float) away(i, own, n, t), yaw = i + t * 0.04f;
		Vec3 to = Arena.ALTAR.add(0, 1.1 + 0.1 * Math.max(0, Math.min(40, t - ASCEND)), 0).subtract(flight(i, own, n, t)).normalize();
		Quaternionf up = new Quaternionf().rotationY(yaw), at = new Quaternionf().rotationTo(0, 1, 0, (float) to.x, (float) to.y, (float) to.z).rotateY(yaw);
		float scale = (CAP_SCALE + (FLY_SCALE - CAP_SCALE) * u) * (t >= REVEAL && t < REVEAL + 12 ? 1.5f : 1f);
		DisplayAccessor acc = (DisplayAccessor) cap;
		acc.aurapoints$setTransformation(new Transformation(new Vector3f(), up.slerp(at, u), new Vector3f(scale), null));
		acc.aurapoints$setInterpolationDuration(4);
		cap.getEntityData().set(DisplayAccessor.aurapoints$startDelta(), 0, true);
	}

	/** 0 = on its plinth, 1 = in the ring round the player. */
	private static double away(int i, int own, int n, int t) {
		return smooth((t - lit((i - own + n) % n, n) - 8) / 34.0) * (1 - smooth((t - REVEAL - 14) / 38.0));
	}

	private static double smooth(double x) {
		x = Math.max(0, Math.min(1, x));
		return x * x * (3 - 2 * x);
	}

	private static void animateProps(Run r, int t, int own, int n) {
		if (r.hall == null) return;
		// the hall may have been loading still when the ritual began
		if (t % 5 == 0 && !r.hall.whole() && r.sigil.level() instanceof ServerLevel level) r.hall = Hall.of(level, r.hall.caps.length);
		// the sigil: grows out of the dais, turns all the way, faster as the power builds
		if (t == 2) pose(r.sigil, SIGIL_SCALE, 0, 40);
		if (t > 2 && t % 10 == 0) {
			double speed = t < GATHER ? 0.25 : t < ASCEND ? 0.45 : t < REVEAL ? 0.9 : 0.2;
			r.sigilYaw += speed;
			pose(r.sigil, t >= REVEAL + 30 ? SIGIL_SCALE * Math.max(0.05f, 1 - (t - REVEAL - 30) / 30f) : SIGIL_SCALE, r.sigilYaw, 10);
		}
		// the crystals: the aura's own wakes first, the rest join one by one; each fills its plinth's veins and comes over (flight)
		for (int i = 0; i < n; i++) {
			Display.ItemDisplay cap = r.hall.caps[i];
			int lit = lit((i - own + n) % n, n);
			if (t == lit) pose(cap, CAP_SCALE * 1.25f, i, 6);
			if (t > lit && t <= lit + VEIN_SECTIONS * 3 && (t - lit) % 3 == 0) light(r.hall.veins[i][(t - lit) / 3 - 1], true, 3);
			if (t > lit + 6 && t % 4 == 0 || t == REVEAL) aim(cap, i, own, n, t + 4);
			if (cap != null && t > lit) {
				Vec3 at = flight(i, own, n, t);
				cap.setPos(at.x, at.y, at.z);
			}
		}
		// the great pillars take the aura's colour and fill from the bottom, one after the other
		for (int i = 0; i < Arena.PILLARS; i++) {
			int since = t - GATHER - i * 8;
			if (since < 0 || since > VEIN_SECTIONS * 5 || since % 5 != 0) continue;
			for (int k = 0; since == 0 && k < VEIN_SECTIONS; k++) if (r.hall.ribs[i][k] != null) ((ItemDisplayAccessor) r.hall.ribs[i][k]).aurapoints$setItemStack(vein(r.aura, k));
			if (since > 0) rib(r.hall.ribs[i][since / 5 - 1], true, 4);
		}
		// the core: wakes in the gathering, rises ahead of the ascent, breaks at the reveal
		if (r.core != null) {
			if (t == GATHER) pose(r.core, CORE_SCALE * 0.6f, 0, 30);
			if (t > GATHER && t < REVEAL && t % 10 == 0) {
				r.coreYaw += t < ASCEND ? 0.5 : 1.1;
				float grow = t < VISION ? 0.6f + 0.4f * (t - GATHER) / (VISION - GATHER) : 1f;
				pose(r.core, CORE_SCALE * grow, r.coreYaw, 10);
			}
			// keeps ahead of the player rising 0.1 a tick for 40 ticks
			if (t >= ASCEND && t < ASCEND + 40) r.core.setPos(r.core.getX(), r.core.getY() + 0.11, r.core.getZ());
			if (t == REVEAL) {
				ServerLevel level = (ServerLevel) r.core.level();
				Vec3 at = r.core.position();
				AuraFx.burst(level, at.x, at.y, at.z, ParticleTypes.END_ROD, 80, 0.4, 0.4);
				sound(level, at, AuraSounds.AMETHYST_CLUSTER_BREAK.value(), 2.0f, 0.6f);
				LIVE.remove(r.core.getUUID());
				r.core.discard();
				r.core = null;
			}
		}
	}

}
