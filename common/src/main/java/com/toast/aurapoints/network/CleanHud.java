package com.toast.aurapoints.network;

import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.CastMode;
import com.toast.aurapoints.client.ClientCooldowns;
import com.toast.aurapoints.client.HudColors;
import com.toast.aurapoints.config.AuraClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. The Clean HUD style (5.66.0, client config hud.style = CLEAN, the default): no frame, gems or label.
 * Icons float in a row; a dark rounded backing shows only behind slots that wait (cooldown, not enough mana/blood,
 * low health). Everything essential moves: the ready pop and ring, the almost-ready ramp, the Ultimate filling like a
 * vessel, a small motion in the aura's own style on ready slots. Reduced motion ({@code calm()}) stills all of it.
 * Layout, anchors, split panel and the handheld panel are ClientAuraHud's; this class only draws inside a panel.
 * Mock-up the look was picked from: vault Workflow/5.65 Check and GUI Rework §13.
 */
public final class CleanHud {

	private CleanHud() {
	}

	static final int SLOT = 22, GAP = 3, PAD = 4;
	static final int GOLD = 0xFFC83D, FLIGHT_RGB = 0x9FE3FF;
	private static final long POP_MILLIS = 400, PUNCH_MILLIS = 160, DENY_MILLIS = 350, FLARE_MILLIS = 500;

	/** When each Ultimate last became ready (for the screen-edge flare, once per cooldown). */
	private static final Map<Ability, Long> FLARED = new EnumMap<>(Ability.class);
	private static long flareAt = 0;
	/** Where the Ultimate's slot is on screen: its line along the bottom starts there. */
	private static float flareX = 0;
	/** Where each slot was drawn last: {middle x, middle y, scale} on screen, for the chain link. */
	static final Map<Ability, float[]> SLOT_AT = new EnumMap<>(Ability.class);

	static boolean calm() {
		return AuraClientConfig.calm();
	}

	static void clear() {
		FLARED.clear();
		SLOT_AT.clear();
		flareAt = 0;
		CleanExtras.clear();
		CleanMana.clear();
		HudMotes.clear();
	}

	/** Slot width of a Clean panel: no label to make room for. */
	static int width(int slots) {
		return PAD * 2 + slots * SLOT + (slots - 1) * GAP;
	}

	/**
	 * One Clean panel at ({@code x}, {@code y}) on screen, scaled by the HUD scale about that corner.
	 * {@code main}: the aura's own panel (the extras ride on it: aura name, buff ribbon, streak).
	 */
	static void panel(GuiGraphics g, Minecraft mc, AuraType aura, List<Ability> abilities, boolean flying, int rgb,
					  float x, float y, int width, long now, boolean main, long auraSince, float scale) {
		Font font = mc.font;
		int slotsWidth = abilities.size() * SLOT + (abilities.size() - 1) * GAP;
		int left = (width - slotsWidth) / 2;
		g.pose().pushPose();
		g.pose().translate(x, y, 0);
		g.pose().scale(scale, scale, 1);
		if (main) CleanExtras.panelTop(g, font, aura, rgb, width, now, auraSince);
		for (int i = 0; i < abilities.size(); i++) {
			Ability ability = abilities.get(i);
			boolean flight = flying && ClientAuraState.hasFlightVersion(ability);
			boolean ult = com.toast.aurapoints.ability.Ultimates.auraOf(ability) != null;
			int slotRgb = flight ? FLIGHT_RGB : ult ? GOLD : rgb;
			SLOT_AT.put(ability, new float[]{x + scale * (left + i * (SLOT + GAP) + SLOT / 2f), y + scale * (PAD + SLOT / 2f), scale});
			slot(g, mc, font, aura, ability, flight, left + i * (SLOT + GAP), PAD, slotRgb, rgb, now, i);
			if (main) com.toast.aurapoints.client.MasteryFeel.slotFlash(g, left + i * (SLOT + GAP), PAD, SLOT, i, now);
		}
		// Mastery progress (5.74): a thin line in the padding under the slots
		if (main) com.toast.aurapoints.client.MasteryFeel.drawLine(g, left, PAD + SLOT + 2, slotsWidth, rgb, now);
		g.pose().popPose();
	}

	private static void slot(GuiGraphics g, Minecraft mc, Font font, AuraType aura, Ability ability, boolean flight, int sx, int sy,
							 int rgb, int auraRgb, long now, int index) {
		AuraAbilities.Slot slotKind = flight ? AuraAbilities.Slot.FLIGHT : null;
		long[] cd = ability == Ability.ICE_SHELL ? null : ClientAuraState.cooldown(ability, slotKind);
		boolean cooling = cd != null && now < cd[1];
		float frac = cooling ? (cd[1] - now) / (float) Math.max(1, cd[1] - cd[0]) : 0f;
		float secs = cooling ? (cd[1] - now) / 1000f : 0f;
		// Blood Moon waits on the blood bar, a Mage spell on its mana: "thirsty" until there is enough
		float fill = ability == Ability.BLOOD_MOON ? ClientAuraState.bloodMoonFill() : 1f;
		int cost = ClientAuraState.mana >= 0 ? ClientAuraState.manaCost(ability) : 0;
		if (cost > 0) fill = Math.min(1f, ClientAuraState.mana / cost);
		boolean manaSlot = cost > 0, thirsty = fill < 1f && !cooling;
		boolean ult = com.toast.aurapoints.ability.Ultimates.auraOf(ability) != null;
		boolean ready = !cooling && !thirsty;
		boolean calm = calm();

		// how it moves: the ready pop, the press punch, the too-early shake, a nervous last second
		float scale = 1f, shakeX = 0f, denied = 0f;
		Long readyAt = ability == Ability.ICE_SHELL ? (Long) ClientCooldowns.shellWholeAt() : ClientCooldowns.readyAt(ability, flight);
		boolean popping = readyAt != null && ready && now - readyAt < POP_MILLIS;
		if (!calm) {
			Long pressed = ClientCooldowns.pressedAt(ability);
			if (pressed != null && now - pressed < PUNCH_MILLIS) scale -= 0.1f * Mth.sin((now - pressed) / (float) PUNCH_MILLIS * Mth.PI);
			if (cooling && secs < 1f) scale += 0.03f * Mth.sin(now / 55f);
		}
		Long deniedAt = ClientCooldowns.deniedAt(ability);
		if (deniedAt != null && now - deniedAt < DENY_MILLIS) {
			float t = (now - deniedAt) / (float) DENY_MILLIS;
			denied = 1 - t;
			if (!calm) shakeX = Mth.sin(t * 40f) * 2f * (1 - t);
		}
		// an Ultimate that just came back: one flare along the screen edge
		if (ult && popping && !readyAt.equals(FLARED.get(ability))) {
			FLARED.put(ability, readyAt);
			flareAt = now;
			flareX = SLOT_AT.containsKey(ability) ? SLOT_AT.get(ability)[0] : g.guiWidth() / 2f;
		}
		// the Ultimate dips a pixel before its frame bursts out
		int dip = ult && popping && !calm && now - readyAt < 80 ? 1 : 0;

		g.pose().pushPose();
		g.pose().translate(sx + SLOT / 2f + shakeX, sy + SLOT / 2f + dip, 0);
		g.pose().scale(scale, scale, 1);
		// slot space: (0,0) is the slot's middle, the slot runs -11..11

		float danger = CleanExtras.danger(mc, now);
		// the backing: only behind a slot that waits (or everywhere while in danger)
		if (cooling || thirsty || danger > 0) {
			int back = danger > 0 ? HudColors.argb(0.5f + 0.15f * danger, HudColors.mix(0x0A0A14, 0x9A0C10, danger)) : 0x940A0A14;
			round(g, -11, -11, 22, 22, back);
		}
		// ready: a soft glow in the slot's colour that breathes
		if (ready && (ability != Ability.ICE_SHELL || ClientAuraHud.iceShellWhole())) {
			float breath = calm ? 0.22f : 0.18f + 0.06f * Mth.sin(now / 420f + index);
			glow(g, rgb, breath);
		}
		// the Ultimate: a vessel filling from the bottom with a moving surface, and its thin gold ring
		if (ult) {
			if (cooling) {
				float level = 1f - frac;
				int col = HudColors.argb(0.32f, GOLD);
				for (int px = -10; px < 10; px++) {
					float wave = calm ? 0 : Mth.sin(px * 0.6f + now / 200f) * 0.8f;
					int top = Math.round(10 - 20 * level + wave);
					if (top < 10) g.fill(px, Math.max(-10, top), px + 1, 10, col);
				}
			}
			float ring = cooling ? 0.35f : calm ? 0.95f : 0.75f + 0.25f * Mth.sin(now / 250f);
			roundOutline(g, -11, -11, 22, 22, HudColors.argb(ring, GOLD));
			if (ready && !calm) {
				roundOutline(g, -12, -12, 24, 24, HudColors.argb(0.25f + 0.2f * Mth.sin(now / 250f), GOLD));
				// now and then the gold splashes a few droplets off the ring (random, never a loop)
				HudMotes.splash(g, ability, GOLD, now);
			}
		}
		// a small motion in the aura's own style while ready
		if (ready && !calm && ability != Ability.ICE_SHELL) AuraIdle.draw(g, aura, ability, auraRgb, now);

		// the icon (a handheld shows the item in hand)
		g.renderItem(com.toast.aurapoints.ability.Handhelds.auraOf(ability) != null ? mc.player.getMainHandItem() : ClientAuraHud.icon(ability), -8, -8);
		com.toast.aurapoints.client.ElementFx.decorate(g, ability, -11, -11, 22);
		com.toast.aurapoints.client.WildMagicSpinner.slot(g, ability, -11, -11, 22);
		com.toast.aurapoints.client.BlessingPicker.slot(g, ability, -11, -11, 22);
		com.toast.aurapoints.client.IronHud.slot(g, ability, -11, -11, 22);
		if (ability == Ability.ICE_SHELL) {
			ClientAuraHud.drawIceShell(g, font, -11, -11, rgb, now);
			if (popping) readyMoment(g, now - readyAt, 1, rgb, calm);
			g.pose().popPose();
			return;
		}

		g.pose().pushPose();
		g.pose().translate(0, 0, 200); // above the item icon
		if (thirsty) {
			// what it still needs fills the icon from below
			int h = Math.round(20 * fill);
			g.fill(-10, -10, 10, 10, 0x50000008);
			if (h > 0) g.fill(-10, 10 - h, 10, 10, manaSlot ? 0x485A78FF : 0x48C01020);
			String text = manaSlot ? String.valueOf(cost) : Math.round(fill * 100) + "%";
			small(g, font, text, 0, -3, 0.75f, manaSlot ? 0xFF9FB4FF : 0xFFFF9090);
		}
		if (cooling) {
			g.fill(-10, -10, 10, 10, 0x40000008);
			// the last 20 % brightens toward ready
			float ramp = frac < 0.2f ? 1f - frac / 0.2f : 0f;
			int edge = HudColors.argb(0.6f + 0.4f * ramp, HudColors.mix(rgb, 0xFFFFFF, 0.3f + 0.5f * ramp));
			ClientAuraHud.sweep(g, -10, -10, 20, frac, 0x8C04040A, edge);
			if (ramp > 0) {
				float flick = calm ? 1f : 0.7f + 0.3f * Mth.sin(now / 50f);
				roundOutline(g, -11, -11, 22, 22, HudColors.argb((0.25f + 0.6f * ramp) * flick, rgb));
			}
			String text = switch (AuraClientConfig.COOLDOWN_TEXT.get()) {
				case DECIMAL -> secs >= 3 ? String.valueOf((int) Math.ceil(secs)) : String.format(java.util.Locale.ROOT, "%.1f", secs);
				case SECONDS -> String.valueOf((int) Math.ceil(secs));
				case OFF -> "";
			};
			if (!text.isEmpty()) {
				int col = secs < 3 ? HudColors.mix(0xFFE066, 0xFFFFFF, ramp * 0.4f) : 0xEDEDF5;
				small(g, font, text, 0, -3, 0.75f, 0xFF000000 | col);
			}
		}
		if (denied > 0) roundOutline(g, -11, -11, 22, 22, HudColors.argb(denied, HudColors.denied()));
		// W4: a press the cast buffer held just went off: a quick white flash
		float buffered = ClientCooldowns.bufferedFlash(ability, now);
		if (buffered > 0) {
			round(g, -10, -10, 20, 20, HudColors.argb(0.5f * buffered, 0xFFFFFF));
			roundOutline(g, -12, -12, 24, 24, HudColors.argb(buffered, HudColors.mix(rgb, 0xFFFFFF, 0.6f)));
		}
		// it comes back: the longer the wait, the bigger the moment
		if (popping || ult && ready && readyAt != null && now - readyAt < ULT_MILLIS) {
			if (ult) ultMoment(g, now - readyAt, calm);
			else {
				long span = ClientCooldowns.span(ability);
				readyMoment(g, now - readyAt, span < 5000 ? 0 : span <= 20_000 ? 1 : 2, rgb, calm);
			}
		}
		// a Mage spell can be paid again
		Long refilled = manaSlot ? ClientCooldowns.refilledAt(ability) : null;
		if (refilled != null && ready && now - refilled < 120) roundOutline(g, -11, -11, 22, 22, HudColors.argb(0.95f, HudColors.mix(0x5A78FF, 0xFFFFFF, 0.35f)));
		// it went off: the icon flashes and a few bits of it fly up (below the slot the screen ends)
		Long went = ClientAuraState.wentOffAt(ability);
		if (went != null && now - went < 200) {
			long age = now - went;
			if (calm) {
				if (age < 100) round(g, -10, -10, 20, 20, HudColors.argb(0.35f, auraRgb));
			} else if (age < 50) round(g, -10, -10, 20, 20, 0xE6FFFFFF);
			else {
				int up = -12 - (int) ((age - 50) / 25), col = HudColors.argb(age < 140 ? 1f : 0.55f, HudColors.mix(auraRgb, 0xFFFFFF, 0.3f));
				for (int k = 0; k < 4; k++) g.fill(-8 + k * 5, up + k % 2, -7 + k * 5, up + k % 2 + 1, col);
			}
		}
		// a sneak or charged cast is open to you: a tiny glowing corner dot
		if (!cooling && hasVariant(mc, ability)) {
			float p = calm ? 1f : 0.6f + 0.4f * Mth.sin(now / 330f + index);
			g.fill(8, -10, 10, -8, HudColors.argb(p, HudColors.mix(rgb, 0xFFFFFF, 0.5f)));
		}
		// the chain's next link
		CleanExtras.chainMark(g, ability, now);
		// W2: an ally's combo zone in reach that this ability can set off
		ComboPrompt.mark(g, ability, 0, 0, 11, cooling, now);
		// Wind's launch recharging on its own: a thin strip along the bottom
		if (!flight) {
			long[] launch = ClientAuraState.cooldown(ability, AuraAbilities.Slot.LAUNCH);
			if (launch != null && now < launch[1]) {
				float lf = (launch[1] - now) / (float) Math.max(1, launch[1] - launch[0]);
				g.fill(-10, 8, 10, 10, 0xC0000000);
				g.fill(-10, 8, -10 + Math.max(1, Math.round(20 * lf)), 10, 0xFF000000 | FLIGHT_RGB);
			}
		}
		// the key: always there but faint, bright while the player list key (Tab) is held
		if (AuraClientConfig.HUD_KEYBINDS.get()) {
			String key = ClientAuraHud.keyLabel(ability);
			boolean unbound = key == null;
			if (unbound) key = "?";
			// short names keep the hint inside the slot ("Left Alt" -> "LAlt")
			key = key.replace("Left ", "L").replace("Right ", "R");
			boolean peek = mc.options.keyPlayerList.isDown();
			int col = unbound ? 0xFF5555 : 0xE0E0EA;
			g.pose().pushPose();
			g.pose().translate(10, 10, 0);
			g.pose().scale(0.5f, 0.5f, 1);
			g.drawString(font, key, -font.width(key), -8, HudColors.argb(peek || unbound ? 1f : 0.4f, col), true);
			g.pose().popPose();
		}
		g.pose().popPose();
		g.pose().popPose();
	}

	/** True when this ability has a sneak or charged cast the player's Mastery has opened. */
	private static boolean hasVariant(Minecraft mc, Ability ability) {
		if (!com.toast.aurapoints.config.AuraConfig.CAST_VARIANTS_ENABLED) return false;
		int mastery = ClientAuraState.playerMastery(mc.player.getId());
		return CastMode.has(ability, CastMode.SNEAK) && mastery >= com.toast.aurapoints.config.AuraConfig.CAST_SNEAK_MASTERY
				|| CastMode.has(ability, CastMode.CHARGED) && mastery >= com.toast.aurapoints.config.AuraConfig.CAST_CHARGED_MASTERY;
	}

	private static final long ULT_MILLIS = 600;

	/**
	 * A slot is ready again, in hard steps. tier 0 (under 5 s): a thin frame, 120 ms; 1: the frame jumps 22, 26, 30 px;
	 * 2 (over 20 s): four sparks fly off its corners too. Calm: the frame stands still for a moment.
	 */
	private static void readyMoment(GuiGraphics g, long age, int tier, int rgb, boolean calm) {
		int col = HudColors.mix(rgb, 0xFFFFFF, 0.6f);
		if (calm || tier == 0) {
			if (age < (calm ? 250 : 120)) roundOutline(g, -11, -11, 22, 22, HudColors.argb(0.95f, col));
			return;
		}
		if (age < 150) {
			int r = 11 + 2 * (int) (age / 50);
			roundOutline(g, -r, -r, 2 * r, 2 * r, HudColors.argb(1f - 0.25f * (r - 11) / 2f, col));
		}
		if (tier == 2 && age >= 50 && age < 300) {
			int d = 11 + 2 * (int) ((age - 50) / 50);
			for (int k = 0; k < 4; k++) bit(g, k % 2 == 0 ? -d : d, k < 2 ? -d : d, HudColors.argb(age < 200 ? 1f : 0.6f, col));
		}
	}

	/** The Ultimate is back: a dip, a gold frame in three jumps, eight gold bits. Calm: a still gold frame. */
	private static void ultMoment(GuiGraphics g, long age, boolean calm) {
		if (calm) {
			roundOutline(g, -13, -13, 26, 26, HudColors.argb(1f, GOLD));
			roundOutline(g, -12, -12, 24, 24, HudColors.argb(1f, GOLD));
			return;
		}
		if (age >= 80 && age < 260) {
			int step = (int) ((age - 80) / 60), r = 11 + 4 * step;
			int col = HudColors.argb(1f - 0.2f * step, step == 0 ? 0xFFFFFF : GOLD);
			roundOutline(g, -r, -r, 2 * r, 2 * r, col);
			roundOutline(g, -r - 1, -r - 1, 2 * r + 2, 2 * r + 2, col);
		}
		if (age >= 80 && age < 440) {
			int d = 12 + 3 * (int) ((age - 80) / 45);
			int[][] ways = {{-1, -1}, {0, -1}, {1, -1}, {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}};
			int col = HudColors.argb(age < 300 ? 1f : 0.6f, HudColors.mix(GOLD, 0xFFFFFF, 0.3f));
			for (int[] w : ways) {
				int far = w[0] != 0 && w[1] != 0 ? d * 3 / 4 : d;
				bit(g, w[0] * far, w[1] * far, col);
			}
		}
	}

	/** One 2x2 pixel spark round a point. */
	static void bit(GuiGraphics g, int x, int y, int color) {
		g.fill(x - 1, y - 1, x + 1, y + 1, color);
	}

	/** After the panels: the Ultimate's gold line, running in steps from its slot along the bottom of the screen. */
	static void flare(GuiGraphics g, long now) {
		if (calm() || now - flareAt >= FLARE_MILLIS) return;
		float k = (float) (double) AuraClientConfig.FLASH_INTENSITY.get();
		if (k <= 0.01f) return;
		int w = g.guiWidth(), h = g.guiHeight(), x = Math.round(flareX), step = (int) ((now - flareAt) / 31);
		int far = Math.max(x, w - x) * (step + 1) / 16;
		// a bright head and three weaker pieces behind it, to both sides
		int piece = Math.max(8, w / 24);
		for (int i = 0; i < 4; i++) {
			int a = far - i * piece, b = Math.max(0, a - piece);
			if (a <= 0) break;
			int col = HudColors.argb(k * (1f - i * 0.25f), i == 0 ? HudColors.mix(GOLD, 0xFFFFFF, 0.5f) : GOLD);
			g.fill(x + b, h - 2, x + a, h, col);
			g.fill(x - a, h - 2, x - b, h, col);
		}
	}

	// ---------------------------------------------------------------
	// Little drawing helpers (whole GUI pixels)
	// ---------------------------------------------------------------

	/** A filled box with its corners cut (radius 2). */
	static void round(GuiGraphics g, int x, int y, int w, int h, int color) {
		g.fill(x + 2, y, x + w - 2, y + 1, color);
		g.fill(x + 1, y + 1, x + w - 1, y + 2, color);
		g.fill(x, y + 2, x + w, y + h - 2, color);
		g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color);
		g.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
	}

	/** The outline of {@link #round}. */
	static void roundOutline(GuiGraphics g, int x, int y, int w, int h, int color) {
		g.fill(x + 2, y, x + w - 2, y + 1, color);
		g.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
		g.fill(x, y + 2, x + 1, y + h - 2, color);
		g.fill(x + w - 1, y + 2, x + w, y + h - 2, color);
		g.fill(x + 1, y + 1, x + 2, y + 2, color);
		g.fill(x + w - 2, y + 1, x + w - 1, y + 2, color);
		g.fill(x + 1, y + h - 2, x + 2, y + h - 1, color);
		g.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, color);
	}

	/** A soft square glow round the slot's middle: three layers fading out. */
	private static void glow(GuiGraphics g, int rgb, float a) {
		round(g, -13, -13, 26, 26, HudColors.argb(a * 0.3f, rgb));
		round(g, -11, -11, 22, 22, HudColors.argb(a * 0.45f, rgb));
		round(g, -8, -8, 16, 16, HudColors.argb(a * 0.5f, rgb));
	}

	/** A one-pixel circle of radius {@code r} round ({@code cx}, {@code cy}). */
	static void ring(GuiGraphics g, float cx, float cy, float r, int color) {
		arc(g, cx, cy, r, 1f, color);
	}

	/**
	 * Part of a circle, clockwise from 12 o'clock over {@code frac} of a turn. The ring and every arc of the same
	 * size walk the same pixel path, so a filling arc covers its track pixel for pixel.
	 */
	static void arc(GuiGraphics g, float cx, float cy, float r, float frac, int color) {
		int[] path = ringPath(cx, cy, r);
		int n = Math.round(path.length / 2 * Mth.clamp(frac, 0f, 1f));
		for (int k = 0; k < n; k++) g.fill(path[2 * k], path[2 * k + 1], path[2 * k] + 1, path[2 * k + 1] + 1, color);
	}

	/** Ring shapes by radius (in half pixels; negative = centred on a pixel corner) as offsets, see ringOffsets. */
	private static final Map<Integer, int[]> RINGS = new java.util.HashMap<>();

	/**
	 * The pixels of a circle in order, clockwise from 12 o'clock, as x0,y0,x1,y1... (5.74.17: one eighth is worked
	 * out and mirrored into the other seven, so the circle is the same on every side; before, each point was floored
	 * on its own and the right and bottom came out flatter than the left and top). Centred on a pixel's middle
	 * ({@code cx} at .5) it has one top, bottom and side pixel; centred on a pixel corner, a matching pair of each.
	 * The radius snaps to half pixels.
	 */
	static int[] ringPath(float cx, float cy, float r) {
		boolean corner = Math.abs(cx - Mth.floor(cx) - 0.5f) > 0.25f;
		int halves = Math.max(1, Math.round(r * 2));
		int[] off = RINGS.computeIfAbsent(corner ? -halves : halves, k -> ringOffsets(corner, halves / 2.0));
		// the pixel holding the centre, or the one right/below the corner it sits on
		int ox = corner ? Math.round(cx) : Mth.floor(cx), oy = corner ? Math.round(cy) : Mth.floor(cy);
		int[] out = new int[off.length];
		for (int k = 0; k < off.length; k += 2) {
			out[k] = ox + off[k];
			out[k + 1] = oy + off[k + 1];
		}
		return out;
	}

	/**
	 * A circle's pixels as offsets from the centre pixel, clockwise from 12 o'clock. Walks the eighth from 12 to half
	 * past one: one pixel across per step and at most one down, so the line stays one pixel thin with no doubled
	 * corners, each pixel the one nearest the true circle (a tie goes inward). Then mirrors it eight ways.
	 */
	static int[] ringOffsets(boolean corner, double r) {
		double h = corner ? 0.5 : 0;
		java.util.List<double[]> pts = new java.util.ArrayList<>();
		java.util.Set<Long> seen = new java.util.HashSet<>();
		for (int i = 0; ; i++) {
			double u = i + h;
			double v = Math.ceil(Math.sqrt(Math.max(0, r * r - u * u)) - h - 0.5) + h;
			if (v < u) break;
			for (int sx = -1; sx <= 1; sx += 2) {
				for (int sy = -1; sy <= 1; sy += 2) {
					for (double[] p : new double[][] { { sx * u, sy * v }, { sx * v, sy * u } }) {
						int dx = (int) Math.floor(p[0]), dy = (int) Math.floor(p[1]);
						if (seen.add(((long) dx << 32) ^ (dy & 0xFFFFFFFFL))) pts.add(new double[] { p[0], p[1], dx, dy });
					}
				}
			}
		}
		// clockwise from straight up (screen y points down)
		pts.sort(java.util.Comparator.comparingDouble(p -> {
			double a = Math.atan2(p[0], -p[1]);
			return a < 0 ? a + Math.PI * 2 : a;
		}));
		int[] out = new int[pts.size() * 2];
		for (int k = 0; k < pts.size(); k++) {
			out[2 * k] = (int) pts.get(k)[2];
			out[2 * k + 1] = (int) pts.get(k)[3];
		}
		return out;
	}

	/** For client/SpiritHud: a thin circle and how much of it is left. */
	public static void track(GuiGraphics g, float cx, float cy, float r, float frac, int under, int color) {
		ring(g, cx, cy, r, under);
		arc(g, cx, cy, r, frac, color);
	}

	/** For client/SpiritHud, see {@link #small}. */
	public static void tiny(GuiGraphics g, Font font, String text, float x, float y, float scale, int color) {
		small(g, font, text, x, y, scale, color);
	}

	/** Text centred on {@code x} at {@code scale}, its top at {@code y}. */
	static void small(GuiGraphics g, Font font, String text, float x, float y, float scale, int color) {
		g.pose().pushPose();
		g.pose().translate(x, y, 0);
		g.pose().scale(scale, scale, 1);
		g.drawString(font, text, -font.width(text) / 2, 0, color, true);
		g.pose().popPose();
	}
}
