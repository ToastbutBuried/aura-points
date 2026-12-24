package com.toast.aurapoints.network;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.CastMode;
import com.toast.aurapoints.client.ClientCooldowns;
import com.toast.aurapoints.client.HudColors;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * CLIENT ONLY. The Clean HUD's extras: the chain glow on the slot that chains next (FxPacket.CHAIN), the hit streak
 * counter (FxPacket.DAMAGE), the buff ribbon over the slots, the danger cue, the aura's name for a moment after it
 * changes, and the charge ring round the crosshair (charge bar, charged casts, the Mage orb).
 */
public final class CleanExtras {

	private CleanExtras() {
	}

	private static final int GOLD = 0xFFC83D;
	private static final long STREAK_MILLIS = 3500;

	// the chain: which abilities chain next, until when; when a chain fired and how long its empower lasts
	private static final Set<Ability> CHAIN_NEXT = EnumSet.noneOf(Ability.class);
	private static long chainFrom = 0, chainUntil = 0, chainHitAt = 0, empowerFrom = 0, empowerUntil = 0;
	// the streak
	private static int streak = 0, shattered = 0;
	private static long lastHit = 0, streakPop = 0, shatterAt = 0;
	// stunned until (FxPacket.STUNNED)
	private static long stunnedFrom = 0, stunnedUntil = 0;
	// the charge ring: when each key went down, the last charge, when the ring was let go
	private static final long[] KEY_DOWN = new long[ClientKeyHandler.KEYS.length];
	private static float lastCharge = 0;
	private static long releaseAt = 0, fullSince = 0;
	/** The ability whose charged cast fills the ring now (null: the charge bar or nothing). */
	private static Ability charging = null;

	static void clear() {
		CHAIN_NEXT.clear();
		chainUntil = empowerUntil = stunnedUntil = chainHitAt = 0;
		streak = 0;
		shatterAt = 0;
		lastCharge = 0;
	}

	// ---------------------------------------------------------------
	// Packets (ScreenFx)
	// ---------------------------------------------------------------

	/** FxPacket.CHAIN: value = ticks the window stays open, text = "next abilities,comma separated;empower ticks;the ability that fired it". */
	public static void onChain(int windowTicks, String text) {
		long now = System.currentTimeMillis();
		String[] parts = text.split(";", -1);
		CHAIN_NEXT.clear();
		if (!parts[0].isEmpty()) for (String name : parts[0].split(",")) {
			try {
				CHAIN_NEXT.add(Ability.valueOf(name));
			} catch (IllegalArgumentException ignored) {
				// a newer server's ability: skip it
			}
		}
		chainFrom = now;
		chainUntil = now + windowTicks * 50L;
		int empower = parts.length > 1 && !parts[1].isEmpty() ? Integer.parseInt(parts[1]) : 0;
		if (empower > 0) {
			chainHitAt = now;
			lastChained = null;
			if (parts.length > 2 && !parts[2].isEmpty()) {
				try {
					lastChained = Ability.valueOf(parts[2]);
				} catch (IllegalArgumentException ignored) {
					// unknown here
				}
			}
			linkFrom = lastCast(lastChained);
			com.toast.aurapoints.client.ClientSounds.chainLatch();
			com.toast.aurapoints.client.StyleMeter.onChain();
			empowerFrom = now;
			empowerUntil = now + empower * 50L;
		}
	}

	/** FxPacket.DAMAGE: one of your hits; a gap longer than STREAK_MILLIS ends the streak (it shatters). */
	public static void onHit() {
		long now = System.currentTimeMillis();
		if (now - lastHit > STREAK_MILLIS) {
			if (streak >= 2) shatter(now);
			streak = 0;
		}
		streak++;
		lastHit = now;
		streakPop = now;
	}

	public static void onStunned(int ticks) {
		long now = System.currentTimeMillis();
		stunnedFrom = now;
		stunnedUntil = now + ticks * 50L;
	}

	private static void shatter(long now) {
		shattered = streak;
		shatterAt = now;
	}

	// ---------------------------------------------------------------
	// On the panel
	// ---------------------------------------------------------------

	/** Over the main panel (panel space, unscaled): the aura's name for 2 s after a change, the buff ribbon, the streak. */
	static void panelTop(GuiGraphics g, Font font, AuraType aura, int rgb, int width, long now, long auraSince) {
		boolean calm = CleanHud.calm();
		long since = now - auraSince;
		if (since >= 0 && since < 2400) {
			float a = since < 300 ? since / 300f : since > 1800 ? 1 - (since - 1800) / 600f : 1f;
			CleanHud.small(g, font, aura.displayName, width / 2f, -17, 0.75f, HudColors.argb(Math.max(0.05f, a), HudColors.mix(rgb, 0xFFFFFF, 0.25f)));
		}
		// the ribbon: our own timed states, each in a little ring that empties with its time
		List<Buff> buffs = buffs(now);
		for (int k = 0; k < buffs.size(); k++) {
			Buff b = buffs.get(k);
			float left = Mth.clamp((b.until - now) / (float) Math.max(1, b.until - b.from), 0f, 1f);
			float pop = calm ? 1f : 1f + 0.4f * Math.max(0, 1 - (now - b.from) / 250f);
			g.pose().pushPose();
			g.pose().translate(CleanHud.PAD + 3 + k * 12, -7, 0);
			g.pose().scale(pop, pop, 1);
			CleanHud.round(g, -5, -5, 10, 10, 0x990A0A14);
			CleanHud.arc(g, 0, 0, 4.5f, left, HudColors.argb(0.95f, b.rgb));
			CleanHud.small(g, font, b.label, 0, -2, 0.5f, 0xFF000000 | b.rgb);
			g.pose().popPose();
		}
		// the style meter counts the hits (5.93.0)
		if (com.toast.aurapoints.client.StyleMeter.on()) {
			streak = 0;
			shatterAt = 0;
			return;
		}
		// the streak, top right; it shatters when it ends
		if (streak >= 2 && now - lastHit > STREAK_MILLIS) {
			shatter(now);
			streak = 0;
		}
		if (streak >= 2) {
			String text = "×" + streak;
			float p = calm ? 1f : 1f + 0.5f * Math.max(0, 1 - (now - streakPop) / 180f);
			g.pose().pushPose();
			g.pose().translate(width - 2, -8, 0);
			g.pose().scale(p, p, 1);
			g.drawString(font, text, -font.width(text), -4, 0xFF000000 | HudColors.mix(GOLD, 0xFFFFFF, 0.3f), true);
			g.pose().popPose();
		}
		if (shatterAt > 0 && now - shatterAt < 600) {
			float k = (now - shatterAt) / 600f;
			if (calm) {
				String text = "×" + shattered;
				g.drawString(font, text, width - 2 - font.width(text), -12, HudColors.argb(Math.max(0.05f, 1 - k), GOLD), true);
			} else for (int i = 0; i < 9; i++) {
				double a = i / 9.0 * Math.PI * 2 + 0.3;
				float v = 14 + (i * 7) % 11;
				int px = (int) Math.floor(width - 6 + Math.cos(a) * v * k), py = (int) Math.floor(-8 + Math.sin(a) * v * k + 8 * k * k);
				g.fill(px, py, px + 2, py + 2, HudColors.argb(1 - k, GOLD));
			}
		}
	}

	private record Buff(String label, int rgb, long from, long until) {
	}

	private static long frozenFrom = 0, invisFrom = 0;

	private static List<Buff> buffs(long now) {
		List<Buff> out = new ArrayList<>(4);
		if (now < empowerUntil) out.add(new Buff("C", GOLD, empowerFrom, empowerUntil));
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null && ClientAuraState.aura == AuraType.SHADOW) {
			var inv = mc.player.getEffect(MobEffects.INVISIBILITY);
			if (inv != null && !inv.isInfiniteDuration()) {
				if (invisFrom == 0) invisFrom = now;
				out.add(new Buff("V", 0xB07BFF, invisFrom, now + inv.getDuration() * 50L));
			} else invisFrom = 0;
		}
		if (ClientAuraState.isFrozen()) {
			if (frozenFrom == 0) frozenFrom = now;
			out.add(new Buff("F", 0xA8E4FF, frozenFrom, Math.max(now + 1, ClientAuraState.frozenUntil)));
		} else frozenFrom = 0;
		if (now < stunnedUntil) out.add(new Buff("S", 0xFFE066, stunnedFrom, stunnedUntil));
		return out;
	}

	/** 0 = fine; else how strongly the slots tint red right now (low health, stunned, frozen). */
	static float danger(Minecraft mc, long now) {
		if (mc.player == null) return 0f;
		boolean low = mc.player.getHealth() < mc.player.getMaxHealth() * 0.3f;
		boolean held = now < stunnedUntil || ClientAuraState.isFrozen();
		if (!low && !held) return 0f;
		return CleanHud.calm() ? 0.6f : 0.45f + 0.35f * Mth.sin(now / 140f);
	}

	/** In slot space: the gold edge, a countdown running round it and a little arrow on a slot that chains next. */
	static void chainMark(GuiGraphics g, Ability ability, long now) {
		if (now >= chainUntil || !CHAIN_NEXT.contains(ability)) return;
		boolean calm = CleanHud.calm();
		float left = (chainUntil - now) / (float) Math.max(1, chainUntil - chainFrom);
		// the countdown: the edge's pixels from 12 o'clock clockwise, as many as there is time left
		int per = 4 * 22, lit = Math.round(per * left);
		int col = HudColors.argb(0.95f, GOLD);
		for (int p = 0; p < lit; p++) {
			int q = (p + 11) % per, side = q / 22, o = q % 22;
			int x = switch (side) { case 0 -> -12 + o; case 1 -> 11; case 2 -> 11 - o; default -> -12; };
			int y = switch (side) { case 0 -> -12; case 1 -> -12 + o; case 2 -> 11; default -> 11 - o; };
			g.fill(x, y, x + 1, y + 1, col);
		}
		if (!calm) CleanHud.roundOutline(g, -11, -11, 22, 22, HudColors.argb(0.4f + 0.2f * Mth.sin(now / 80f), GOLD));
		int bob = calm ? 0 : Math.round(Mth.sin(now / 125f) * 1.2f);
		// a small arrow pointing down at the slot
		for (int r = 0; r < 3; r++) g.fill(-2 + r, -19 + r + bob, 3 - r, -18 + r + bob, col);
	}

	private static Ability lastChained = null, linkFrom = null;
	private static final long LINK_MILLIS = 160, LINK_HOLD = 360;

	/** The last ability you used before {@code now}: where a chain started. */
	private static Ability lastCast(Ability now) {
		Ability best = null;
		long at = System.currentTimeMillis() - 15_000;
		for (Ability a : Ability.values()) {
			if (a == now) continue;
			Long p = ClientCooldowns.pressedAt(a), w = ClientAuraState.wentOffAt(a);
			long t = Math.max(p == null ? 0 : p, w == null ? 0 : w);
			if (t > at) {
				at = t;
				best = a;
			}
		}
		return best;
	}

	/** On screen, after the panels: a chain fired, gold pixels run from the old slot to the new one, which then lights up. */
	static void link(GuiGraphics g, long now) {
		long age = now - chainHitAt;
		if (chainHitAt == 0 || age < 0 || age >= LINK_HOLD || lastChained == null) return;
		float[] to = CleanHud.SLOT_AT.get(lastChained), from = linkFrom == null ? null : CleanHud.SLOT_AT.get(linkFrom);
		if (to == null) return;
		// a split panel has the hotbar between its halves: nothing runs across that, both slots just light up
		boolean apart = from != null && (Math.abs(to[0] - from[0]) > 110 * to[2] || Math.abs(to[1] - from[1]) > 4), calm = CleanHud.calm();
		if (from != null && !apart && !calm) {
			int dir = to[0] > from[0] ? 1 : -1, steps = Math.min(4, 1 + (int) (age * 4 / LINK_MILLIS));
			int length = Math.round(Math.abs(to[0] - from[0])), head = length * steps / 4, y = Math.round(from[1] - 13 * from[2]);
			float fade = age < 240 ? 1f : 0.5f;
			for (int d = 0; d <= head; d += 4) {
				int x = Math.round(from[0]) + dir * d;
				g.fill(x - 1, y - 1, x + 1, y + 1, HudColors.argb(fade, d + 4 > head ? 0xFFF3C8 : GOLD));
			}
		} else if (from != null && age < 200) lit(g, from);
		if (from == null || apart || calm ? age < 200 : age >= LINK_MILLIS) lit(g, to);
	}

	/** A gold frame round a slot on screen. */
	private static void lit(GuiGraphics g, float[] slot) {
		g.pose().pushPose();
		g.pose().translate(slot[0], slot[1], 200);
		g.pose().scale(slot[2], slot[2], 1);
		CleanHud.roundOutline(g, -12, -12, 24, 24, HudColors.argb(1f, GOLD));
		CleanHud.roundOutline(g, -11, -11, 22, 22, HudColors.argb(0.6f, GOLD));
		g.pose().popPose();
	}

	// ---------------------------------------------------------------
	// The crosshair pips (Clean): thin arc segments under the crosshair
	// ---------------------------------------------------------------

	/** Pixels per crosshair pip and between two (both odd: the row is then the same left and right for any count). */
	private static final int PIP = 5, PIP_GAP = 1;

	/**
	 * One short curved segment per ability on an arc under the crosshair (outside the charge ring): a dim track that
	 * fills along its length while cooling down (brighter in the last 20 %), a full bright segment when ready that
	 * flashes white and pops out a pixel as it comes back. The Ultimate is gold; a Mage spell short of mana fills blue.
	 * 5.74.17: the segments are cut from the same mirrored circle as the charge ring, each exactly {@link #PIP} pixels
	 * long, centred under the crosshair, so the row is round and even instead of lumpy.
	 */
	static void pips(GuiGraphics g, List<Ability> abilities, boolean flying, int rgb, long now) {
		boolean calm = CleanHud.calm();
		float cx = crossX(g), cy = crossY(g);
		int n = abilities.size();
		int[] ring = CleanHud.ringPath(cx, cy, 13);
		int len = ring.length / 2, bottom = 0;
		for (int k = 1; k < len; k++) if (ring[2 * k + 1] > ring[2 * bottom + 1] || ring[2 * k + 1] == ring[2 * bottom + 1]
				&& Math.abs(ring[2 * k] + 0.5f - cx) < Math.abs(ring[2 * bottom] + 0.5f - cx)) bottom = k;
		// clockwise runs right to left along the bottom: slot 1 (on the left, as on the HUD) starts furthest round
		int left = bottom + (n * PIP + (n - 1) * PIP_GAP) / 2;
		for (int i = 0; i < n; i++) {
			Ability a = abilities.get(i);
			boolean flight = flying && ClientAuraState.hasFlightVersion(a);
			boolean ult = com.toast.aurapoints.ability.Ultimates.auraOf(a) != null;
			int col = ult ? GOLD : rgb;
			long[] cd = ClientAuraState.cooldown(a, flight ? com.toast.aurapoints.ability.AuraAbilities.Slot.FLIGHT : null);
			boolean cooling = cd != null && now < cd[1];
			float fill = a == Ability.BLOOD_MOON ? ClientAuraState.bloodMoonFill() : 1f;
			int cost = ClientAuraState.mana >= 0 ? ClientAuraState.manaCost(a) : 0;
			if (cost > 0) fill = Math.min(1f, ClientAuraState.mana / cost);
			int first = left - i * (PIP + PIP_GAP);
			if (cooling || fill < 1f) {
				float done = cooling ? 1f - (cd[1] - now) / (float) Math.max(1, cd[1] - cd[0]) : fill;
				float ramp = cooling && done > 0.8f ? (done - 0.8f) / 0.2f : 0f;
				int lit = cooling ? HudColors.argb(0.5f + 0.4f * ramp, HudColors.mix(col, 0xFFFFFF, 0.2f + 0.4f * ramp))
						: HudColors.argb(0.7f, cost > 0 ? 0x5A78FF : 0xC01020);
				segment(g, ring, cx, cy, first, PIP, 0, 0x40A0A0B0);
				segment(g, ring, cx, cy, first, PIP * Mth.clamp(done, 0f, 1f), 0, lit);
			} else {
				Long readyAt = ClientCooldowns.readyAt(a, flight);
				float flare = readyAt == null || calm ? 0f : Math.max(0f, 1f - (now - readyAt) / 450f);
				int pop = flare > 0 ? Math.round((float) Math.sin(flare * Math.PI)) : 0;
				int c = HudColors.argb(0.95f, HudColors.mix(col, 0xFFFFFF, flare * 0.8f));
				segment(g, ring, cx, cy, first, PIP, pop, c);
				if (flare > 0.3f) segment(g, ring, cx, cy, first, PIP, pop + 1, HudColors.argb(flare * 0.6f, 0xFFFFFF));
			}
		}
	}

	/**
	 * {@code amount} pixels of the ring path going back from index {@code first} (left to right along the bottom), a
	 * part pixel at the end drawn faint, each pushed {@code push} pixels outward from the centre.
	 */
	private static void segment(GuiGraphics g, int[] ring, float cx, float cy, int first, float amount, int push, int color) {
		int len = ring.length / 2;
		for (int k = 0; k < amount; k++) {
			int j = Math.floorMod(first - k, len), x = ring[2 * j], y = ring[2 * j + 1];
			if (push != 0) {
				double dx = x + 0.5 - cx, dy = y + 0.5 - cy, d = Math.max(1e-6, Math.sqrt(dx * dx + dy * dy));
				x += (int) Math.round(dx / d * push);
				y += (int) Math.round(dy / d * push);
			}
			float part = Math.min(1f, amount - k);
			int c = part >= 1f ? color : ((int) ((color >>> 24) * part) << 24) | (color & 0xFFFFFF);
			g.fill(x, y, x + 1, y + 1, c);
		}
	}

	// ---------------------------------------------------------------
	// The charge ring round the crosshair
	// ---------------------------------------------------------------

	/** GUI layer above the crosshair. Clean style only. */
	static void renderCross(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (!AuraClientConfig.clean() || mc.player == null || mc.options.hideGui || mc.player.isSpectator()
				|| !com.toast.aurapoints.client.CrosshairState.shown(delta)) return;
		long now = System.currentTimeMillis();
		boolean calm = CleanHud.calm();
		float charge = charge(mc, now);
		float cx = crossX(g), cy = crossY(g);
		if (charge > 0) {
			boolean full = charge >= 0.999f;
			if (full && fullSince == 0) fullSince = now;
			if (!full) fullSince = 0;
			int rgb = ClientAuraState.aura == null ? 0xFFFFFF : HudColors.of(ClientAuraState.aura);
			CleanHud.ring(g, cx, cy, 10, 0x2EFFFFFF);
			CleanHud.arc(g, cx, cy, 10, charge, full ? 0xF2FFFFFF : HudColors.argb(0.95f, HudColors.mix(rgb, 0xFFFFFF, 0.35f)));
			// the ready notch of the charge bar (Fire Bending & co): where it can be let go
			if (ClientAuraState.fireBending && ClientAuraState.fireReadyAt > 0 && ClientAuraState.fireReadyAt < 1) {
				int[] notch = CleanHud.ringPath(cx, cy, 12);
				int j = Math.floorMod(Math.round(ClientAuraState.fireReadyAt * notch.length / 2), notch.length / 2);
				g.fill(notch[2 * j], notch[2 * j + 1], notch[2 * j] + 1, notch[2 * j + 1] + 1, 0xFFFFFFFF);
			}
			if (full && !calm) {
				// it hums: a white ring ticks outward twice a second
				float tick = ((now - fullSince) % 500) / 500f;
				CleanHud.ring(g, cx, cy, 10 + 3 * tick, HudColors.argb(0.6f * (1 - tick), 0xFFFFFF));
			}
			String hint = full ? fullHint(now) : null;
			if (hint != null) {
				// what the full charge opens up, under the cooldown arcs; fades in over a fifth of a second
				float in = Math.min(1f, (now - fullSince) / 200f);
				CleanHud.small(g, mc.font, hint, cx, cy + 17, 0.75f, HudColors.argb(0.95f * in, HudColors.mix(rgb, 0xFFFFFF, 0.6f)));
			}
		} else if (lastCharge > 0.15f) {
			releaseAt = now;
		}
		lastCharge = charge;
		if (releaseAt > 0 && now - releaseAt < 350 && !calm) {
			float k = (now - releaseAt) / 350f;
			CleanHud.ring(g, cx, cy, 10 + 12 * (1 - (1 - k) * (1 - k) * (1 - k)), HudColors.argb(1 - k, 0xFFFFFF));
		}
	}

	/** 0..1 while something charges: the charge bar (Fire/Wind/Frost/Thunder holds), a charged cast, the Mage orb. */
	private static float charge(Minecraft mc, long now) {
		if (ClientAuraState.fireBending) return Mth.clamp(ClientAuraState.fireCharge, 0f, 1f);
		AuraType aura = ClientAuraState.aura;
		if (aura == null || mc.screen != null) {
			java.util.Arrays.fill(KEY_DOWN, 0);
			return 0;
		}
		float best = 0;
		charging = null;
		List<Ability> keys = ClientAuraState.keySlots();
		int mastery = ClientAuraState.playerMastery(mc.player.getId());
		for (int i = 0; i < AuraType.KEY_SLOTS; i++) {
			boolean down = ClientKeyHandler.KEYS[i].isDown();
			if (!down) {
				KEY_DOWN[i] = 0;
				continue;
			}
			if (KEY_DOWN[i] == 0) KEY_DOWN[i] = now;
			// the loadout's key order (5.38), as everywhere else a key is read
			Ability a = i < keys.size() ? keys.get(i) : null;
			if (a == null || !ClientAuraState.isOwned(a)) continue;
			long[] cd = ClientAuraState.cooldown(a, null);
			if (cd != null && now < cd[1] && a != Ability.ARCANE_ORB && a != Ability.BLOOM_ORB) continue;
			long held = now - KEY_DOWN[i];
			if (a == Ability.ARCANE_ORB || a == Ability.BLOOM_ORB) {
				// the orb only grows in a staff's hand
				if (!(mc.player.getMainHandItem().getItem() instanceof com.toast.aurapoints.item.ApprenticeStaffItem)
						&& !(mc.player.getOffhandItem().getItem() instanceof com.toast.aurapoints.item.ApprenticeStaffItem)) continue;
				best = Math.max(best, Mth.clamp(held / (AuraConfig.MAGE_ORB_MAX_HOLD_TICKS * 50f), 0f, 1f));
			} else if (AuraConfig.CAST_VARIANTS_ENABLED && CastMode.has(a, CastMode.CHARGED) && mastery >= AuraConfig.CAST_CHARGED_MASTERY
					&& !mc.player.isShiftKeyDown() && held > 120) {
				// a tap stays a tap: the ring only shows once the press is clearly a hold
				float c = Mth.clamp(held / (AuraConfig.CAST_CHARGE_TICKS * 50f), 0f, 1f);
				if (c >= best) charging = a;
				best = Math.max(best, c);
			}
		}
		return best;
	}

	/**
	 * The hint under a full ring: Fire Bending full + Heat Wave ready = "[R] Inferno Slam"; a full charged cast =
	 * "release: Spread Shot". Null when the full charge opens nothing new.
	 */
	private static String fullHint(long now) {
		AuraType aura = ClientAuraState.aura;
		if (aura == null) return null;
		if (ClientAuraState.fireBending) {
			if (aura != AuraType.FIRE || !AuraConfig.INFERNO_SLAM_ENABLED || !ClientAuraState.isOwned(Ability.HEAT_WAVE)) return null;
			int key = ClientAuraState.keySlots().indexOf(Ability.HEAT_WAVE);
			long[] cd = ClientAuraState.cooldown(Ability.HEAT_WAVE, null);
			if (key < 0 || cd != null && now < cd[1]) return null;
			return "[" + ClientKeyHandler.KEYS[key].getTranslatedKeyMessage().getString() + "] Inferno Slam";
		}
		if (charging == null) return null;
		String name = com.toast.aurapoints.ability.Casts.variantName(charging, aura, CastMode.CHARGED);
		// Ironbound: looking down turns the lance into the burst
		var me = Minecraft.getInstance().player;
		if (charging == Ability.SHARD_VOLLEY && me != null && me.getXRot() >= com.toast.aurapoints.config.AuraConfig.EARTH_IRON_BURST_PITCH) name = "Shard Burst";
		// Trigger: its holds start by themselves when they are full
		if (charging == Ability.PRIME) name = com.toast.aurapoints.client.TriggerFx.release();
		else if (charging == Ability.SEEKER) return null;
		return name == null ? null : "release: " + name;
	}

	/**
	 * The middle of the vanilla crosshair (drawn 15 px wide at (width - 15) / 2): always a pixel's centre, so rings
	 * round it come out even on every side and sit on the crosshair whatever the window size.
	 */
	private static float crossX(GuiGraphics g) {
		return (g.guiWidth() - 15) / 2 + 7.5f;
	}

	private static float crossY(GuiGraphics g) {
		return (g.guiHeight() - 15) / 2 + 7.5f;
	}
}
