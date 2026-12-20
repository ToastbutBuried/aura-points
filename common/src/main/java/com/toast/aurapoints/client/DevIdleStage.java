package com.toast.aurapoints.client;

import com.mojang.authlib.GameProfile;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.BendingAnimPacket.Hold;
import com.toast.aurapoints.network.BendingAnimPacket.Idle;
import com.toast.aurapoints.network.ClientAuraState;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * DEV ONLY (aurapoints.idlestage=all, or names: earth_pebbles,pair_rps,cast_quake): client-side actors in two rows before
 * the camera, each playing one idle (staff, sword and partner included) or a cast, waves of twelve places one after another.
 * Saves run/screenshots/stage_[wave]_[tick].png and logs who stands where ("[idlestage]"). Used with clientcmd.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class DevIdleStage {

	private DevIdleStage() {
	}

	private record Part(String name, int kind, int variant, int length, Hold hold, AuraType aura, int yaw) {
		int places() {
			return hold == Hold.PAIR ? 2 : 1;
		}
	}

	private static final int COLUMNS = 6, START = 140, GAP = 24, ID = 2_000_000_000;
	private static final double APART = 1.35, ROW = 2.45, AWAY = 8.6;
	private static List<List<Part>> waves;
	private static final List<RemotePlayer> ACTORS = new ArrayList<>();
	private static int ticks, wave, waveStart;

	private static List<List<Part>> plan(String only) {
		List<Part> all = new ArrayList<>();
		for (Idle i : Idle.values()) {
			int variant = i == Idle.PAIR_BUMP ? i.with(30) : i == Idle.PAIR_RPS ? i.with(1) : i.ordinal();
			all.add(new Part(i.name().toLowerCase(Locale.ROOT), BendingAnimPacket.GESTURE_IDLE, variant, i.length, i.hold, i.aura, 25));
		}
		for (int v = 0; v < 4; v++) all.add(new Part("cast_fireball_" + v, BendingAnimPacket.GESTURE_FIREBALL, v, 22, Hold.FREE, AuraType.FIRE, 25));
		all.add(new Part("cast_chidori", BendingAnimPacket.GESTURE_CHIDORI, 0, 24, Hold.FREE, AuraType.THUNDER, 25));
		all.add(new Part("cast_quake", BendingAnimPacket.GESTURE_EARTH, 2, 28, Hold.FREE, AuraType.EARTH, 25));
		if (!only.equals("all")) {
			// name, or name@yaw for another side (90 = the actor's left)
			List<Part> asked = new ArrayList<>();
			for (String want : only.split(",")) {
				if (want.equals("all")) {
					asked.addAll(all);
					continue;
				}
				String[] f = want.split("@");
				for (Part p : all) if (p.name.equals(f[0])) asked.add(f.length == 1 ? p : new Part(p.name, p.kind, p.variant, p.length, p.hold, p.aura, Integer.parseInt(f[1])));
			}
			all = asked;
		}
		List<List<Part>> out = new ArrayList<>();
		// casts by themselves: a shot every tick
		for (boolean casts : new boolean[]{false, true}) {
			List<Part> now = new ArrayList<>();
			int used = 0;
			for (Part p : all) {
				if (p.name.startsWith("cast_") != casts) continue;
				// two places side by side, never split over the rows
				int at = p.places() == 2 && used % COLUMNS == COLUMNS - 1 ? used + 1 : used;
				if (at + p.places() > COLUMNS * 2) {
					out.add(now);
					now = new ArrayList<>();
					at = 0;
				}
				now.add(p);
				used = at + p.places();
			}
			if (!now.isEmpty()) out.add(now);
		}
		return out;
	}

	private static RemotePlayer actor(Minecraft mc, int place, double shift, float yaw, Part part) {
		double x = mc.player.getX() - (place % COLUMNS - (COLUMNS - 1) / 2.0) * APART - shift, y = mc.player.getY() + place / COLUMNS * ROW, z = mc.player.getZ() + AWAY;
		RemotePlayer a = new RemotePlayer(mc.level, new GameProfile(new UUID(7, place * 2L), "stage" + place));
		a.setId(ID + wave * 100 + place);
		a.moveTo(x, y, z, yaw, 0);
		a.setOldPosAndRot();
		a.yHeadRot = a.yHeadRotO = a.yBodyRot = a.yBodyRotO = yaw;
		a.setOnGround(true);
		if (part.hold == Hold.STAFF) a.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AuraPoints.APPRENTICE_WAND.get()));
		if (part.hold == Hold.WEAPON) a.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
		mc.level.addEntity(a);
		if (part.aura != null) ClientAuraState.setPlayerAura(a.getId(), part.aura.name().toLowerCase(Locale.ROOT));
		ACTORS.add(a);
		return a;
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		String only = System.getProperty("aurapoints.idlestage", "");
		Minecraft mc = Minecraft.getInstance();
		if (only.isEmpty() || mc.player == null || mc.level == null) return;
		if (waves == null) waves = plan(only);
		ticks++;
		if (ticks == 20) {
			mc.options.hideGui = true;
			mc.options.fov().set(30);
			mc.getWindow().setWindowed(1280, 720);
		}
		if (ticks < START || wave >= waves.size()) return;
		mc.player.setXRot(-4f);
		mc.player.setYRot(0f);
		List<Part> parts = waves.get(wave);
		int t = ticks - START - waveStart, length = parts.stream().mapToInt(Part::length).max().orElse(0);
		boolean casts = parts.getFirst().name.startsWith("cast_");
		if (t == 0) {
			int place = 0;
			for (Part p : parts) {
				if (p.places() == 2 && place % COLUMNS == COLUMNS - 1) place++;
				AuraPoints.LOGGER.info("[idlestage] wave {} place {} {} {}", wave, place, p.name, p.length);
				if (p.places() == 1) {
					actor(mc, place, 0, 180 - p.yaw, p);
				} else {
					// close enough to touch, seen from the side (x runs to the left of the picture)
					double apart = p.name.equals("pair_bump") ? 1.5 : 1.9;
					actor(mc, place, (APART - apart) / 2, 90, p);
					actor(mc, place + 1, -(APART - apart) / 2, -90, p);
				}
				place += p.places();
			}
		}
		if (t == 10) {
			int n = 0;
			for (Part p : parts) {
				for (int k = 0; k < p.places(); k++) {
					int variant = k == 1 && p.name.equals("pair_rps") ? Idle.PAIR_RPS.with(1 << 2) : p.variant;
					ClientAuraState.setBendState(ACTORS.get(n++).getId(), BendingAnimPacket.GESTURE, p.kind, variant);
				}
			}
		}
		int s = t - 10;
		if (s > 0 && s <= length && (casts || s % 5 == 0)) {
			Screenshot.grab(mc.gameDirectory, String.format("stage_%d_%03d.png", wave, s), mc.getMainRenderTarget(), msg -> {
			});
		}
		if (s == 40) {
			int playing = 0;
			for (RemotePlayer a : ACTORS) if (BendingAnimation.of(a) != null && BendingAnimation.of(a).idleVariant() >= 0) playing++;
			AuraPoints.LOGGER.info("[idlestage] wave {} tick 40: {} of {} actors idling, {} fps", wave, playing, ACTORS.size(), mc.getFps());
		}
		if (s >= length + GAP) {
			for (RemotePlayer a : ACTORS) mc.level.removeEntity(a.getId(), Entity.RemovalReason.DISCARDED);
			ACTORS.clear();
			wave++;
			waveStart = ticks - START + 1;
			if (wave >= waves.size()) AuraPoints.LOGGER.info("[idlestage] done");
		}
	}
}
