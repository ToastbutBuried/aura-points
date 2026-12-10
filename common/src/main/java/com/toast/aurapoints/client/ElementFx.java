package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Elementalist;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import com.toast.aurapoints.shim.neoforge.client.gui.VanillaGuiLayers;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * CLIENT ONLY. The Elementalist on your screen (FxPacket.ELEMENT, 5.82.0):
 * <ul>
 * <li>The held roll: the Conjure slot shows the rolled ability's icon instead of its own (both HUDs), the Page slot the
 * next kept page's.</li>
 * <li>The kept pages: one small gem per Keep slot on the middle of the Keep icon's top, left and right sides (hollow while free), filled in the page's element
 * colour.</li>
 * <li>A roll (5.83.0): a reel of the pool's ability names spins below the crosshair, names only (white, no element),
 * slows and lands on the roll as the tome slams; then the toast "Name (ELEMENT)" with its icon. Until then the Conjure
 * slot keeps its own icon, so nothing gives the roll away early (option rollReel off: no reel, the toast at the slam).</li>
 * <li>The roll's edge flicker is neutral gold; the slam: a short rune flash from the edges in the element's colour
 * (option effects.elementRunes; reduced motion: no flicker, a softer flash).</li>
 * </ul>
 * Solid rims only, never half-transparent world overlays (shader packs).
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class ElementFx {

	private ElementFx() {
	}

	/** How many Keep slots the squares show (the server's default MAGE_ELEM_KEEP_SLOTS; more kept pages widen it). */
	private static final int KEEP_SLOTS = 3;
	private static final int GOLD = 0xFFC857;
	/** A Keep gem, 6x6: per row the rim's inset (2,4,6,6,4,2 px wide), then the fill's inset on rows 1-4. */
	private static final int[] GEM_ROWS = {2, 1, 0, 0, 1, 2}, INNER_ROWS = {2, 1, 1, 2};
	private static final int EMPTY_GEM = 0xFF6E6E80;

	/** The gem's top facet: its colour a third of the way to white. */
	private static int lighten(int rgb) {
		int r = rgb >> 16 & 0xFF, gr = rgb >> 8 & 0xFF, b = rgb & 0xFF;
		return (r + (255 - r) / 3) << 16 | (gr + (255 - gr) / 3) << 8 | (b + (255 - b) / 3);
	}
	private static final long ROLL_MILLIS = 1400, SLAM_MILLIS = 650;

	/**
	 * The reel's centre below the crosshair: its box (+-16, +-18 with the landing pop) stays clear of the action bar
	 * (h - 68) and the held item's name down to GUI height 240 (854x480 at scale 2).
	 */
	private static final int REEL_DY = 30;
	private static Ability held;
	/** Your roll still spinning (no reel: until the slam): kept off the Conjure slot until it lands. */
	private static Ability pending;
	private static ElementReel reel;
	private static final List<Ability> KEPT = new ArrayList<>();
	private static final List<Integer> KEPT_RGB = new ArrayList<>();
	private static long rollAt = 0, slamAt = 0;
	private static int rollRgb = GOLD, slamRgb = GOLD;

	/** From ScreenFx: value = the Elementalist's entity id, text = see FxPacket.ELEMENT. */
	public static void onPacket(int id, String text) {
		Minecraft mc = Minecraft.getInstance();
		String[] parts = text.split(",", -1);
		// every Elementalist's tome swoops and slams (roll/slam reach everyone tracking them); the rest is yours only
		if (parts[0].equals("roll") || parts[0].equals("slam")) ElementTome.onPacket(id, parts[0], parts.length > 1 ? parse(parts[1], GOLD) : GOLD);
		if (mc.player == null || mc.player.getId() != id) return;
		long now = System.currentTimeMillis();
		switch (parts[0]) {
			case "roll" -> {
				rollAt = now;
				rollRgb = GOLD; // neutral: the element shows at the slam
				Ability rolled = parts.length > 2 ? ability(parts[2]) : null;
				List<Ability> pool = Elementalist.pool();
				if (rolled != null && pool.contains(rolled)) { // (a Wild Roll's "roll" spins no reel)
					pending = rolled;
					reel = AuraClientConfig.ROLL_REEL.get() ? new ElementReel(rolled, pool, now) : null;
				}
			}
			case "slam" -> {
				slamAt = now;
				rollAt = 0;
				slamRgb = parts.length > 1 ? parse(parts[1], GOLD) : GOLD;
				// the reel lands with the tome (a Page swap's slam has nothing pending)
				if (reel != null) reel.land(now);
				else if (pending != null) reveal(pending);
			}
			case "held" -> {
				held = parts.length > 1 ? ability(parts[1]) : null;
				// the roll was cast, kept or lost before it landed: no reveal
				if (pending != null && held != pending) {
					pending = null;
					reel = null;
				}
			}
			case "keep" -> {
				KEPT.clear();
				KEPT_RGB.clear();
				if (parts.length > 1 && !parts[1].isEmpty()) {
					for (String n : parts[1].split("\\|")) {
						Ability a = ability(n);
						if (a == null) continue;
						KEPT.add(a);
						KEPT_RGB.add(rgbOf(a));
					}
				}
			}
			default -> {
			}
		}
	}

	private static Ability ability(String name) {
		if (name == null || name.isEmpty() || name.equals("none")) return null;
		try {
			return Ability.valueOf(name.trim());
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static int parse(String s, int fallback) {
		try {
			return Integer.parseInt(s.trim()) & 0xFFFFFF;
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	/** The colour of the element an ability belongs to (the same rule as the server's Elementalist.color). */
	private static int rgbOf(Ability a) {
		for (com.toast.aurapoints.ability.AuraType t : com.toast.aurapoints.ability.AuraType.values()) {
			if (t == com.toast.aurapoints.ability.AuraType.MAGE) continue;
			if (t.keySlots().contains(a)) return t.rgb;
		}
		return GOLD;
	}

	/** The rolled ability you hold, or null (a roll still spinning doesn't count yet). */
	public static Ability held() {
		return held == pending ? null : held;
	}

	/** The roll has landed: the toast, and the Conjure slot shows it. */
	private static void reveal(Ability a) {
		pending = null;
		AuraType el = Elementalist.elementOf(a);
		ToastComponent toasts = Minecraft.getInstance().getToasts();
		RollToast open = toasts.getToast(RollToast.class, RollToast.TOKEN);
		if (open != null) open.set(a, el);
		else toasts.addToast(new RollToast(a, el));
	}

	/**
	 * What an Elementalist slot shows instead of its own icon (ClientAuraHud.icon): Conjure the held roll, Page the next
	 * kept page. Null = its own icon.
	 */
	public static Ability shown(Ability slot) {
		if (slot == Ability.CONJURE) return held();
		if (slot == Ability.PAGE_TURN) return KEPT.isEmpty() ? null : KEPT.get(0);
		return null;
	}

	/**
	 * Over a slot's icon (both HUDs): the Keep slot's squares, one per Keep slot, filled in the kept page's colour; the
	 * Conjure slot a thin edge in the held roll's colour. {@code x0, y0, size} = the slot's square in the current pose.
	 */
	public static void decorate(GuiGraphics g, Ability slot, int x0, int y0, int size) {
		if (slot != Ability.KEEP && (slot != Ability.CONJURE || held() == null)) return;
		g.pose().pushPose();
		g.pose().translate(0, 0, 250); // above the item icon
		decorateTop(g, slot, x0, y0, size);
		g.pose().popPose();
	}

	private static void decorateTop(GuiGraphics g, Ability slot, int x0, int y0, int size) {
		if (slot == Ability.KEEP) {
			// one small gem per Keep slot, each with its own dark rim, set on the middle of a side of the icon: top, left,
			// right (5.83.5; a 4th Keep slot takes the bottom). Never the bottom-right corner: the key hint lives there.
			// Even sizes so each gem centres exactly on its side.
			int n = Math.min(4, Math.max(KEEP_SLOTS, KEPT.size()));
			int gem = GEM_ROWS.length, mid = (size - gem) / 2, far = size - gem;
			int[][] at = {{mid, 0}, {0, mid}, {far, mid}, {mid, far}};
			for (int i = 0; i < n; i++) {
				int x = x0 + at[i][0], sy = y0 + at[i][1];
				boolean kept = i < KEPT.size();
				int rgb = kept ? KEPT_RGB.get(i) : 0;
				for (int r = 0; r < gem; r++) {
					int in = GEM_ROWS[r];
					g.fill(x + in, sy + r, x + gem - in, sy + r + 1, 0xE0000000); // rim
					if (r == 0 || r == gem - 1) continue;
					int fi = INNER_ROWS[r - 1];
					if (kept) g.fill(x + fi, sy + r, x + gem - fi, sy + r + 1, 0xFF000000 | (r == 1 ? lighten(rgb) : rgb));
					else if (r == 1 || r == gem - 2) g.fill(x + fi, sy + r, x + gem - fi, sy + r + 1, EMPTY_GEM);
					else { // an empty slot: just a faint hollow outline, so the free slots don't read as one dark bar
						g.fill(x + fi, sy + r, x + fi + 1, sy + r + 1, EMPTY_GEM);
						g.fill(x + gem - fi - 1, sy + r, x + gem - fi, sy + r + 1, EMPTY_GEM);
					}
				}
			}
		} else if (slot == Ability.CONJURE && held() != null) {
			int rgb = rgbOf(held());
			g.fill(x0 + 1, y0 + size - 2, x0 + size - 1, y0 + size - 1, 0xFF000000 | rgb);
		}
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			held = null;
			pending = null;
			reel = null;
			KEPT.clear();
			KEPT_RGB.clear();
			rollAt = slamAt = 0;
		}
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ResourceLocation.fromNamespaceAndPath("aurapoints", "elementalist"), ElementFx::render);
	}

	private static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.options.hideGui) return;
		int w = g.guiWidth(), h = g.guiHeight();
		long now = System.currentTimeMillis();
		if (reel != null) {
			ElementReel r = reel;
			if (!r.draw(g, mc.font, w / 2, h / 2 + REEL_DY, now)) {
				if (reel == r) reel = null;
			}
			// landed (on time or with the slam): the toast
			if (r.landed && pending == r.rolled) reveal(r.rolled);
		}
		if (!AuraClientConfig.ELEMENT_RUNES.get()) return;
		boolean calm = AuraClientConfig.calm();
		// the roll: the pages turning, a thin flicker at the edges until the slam
		long sinceRoll = now - rollAt;
		if (rollAt > 0 && sinceRoll < ROLL_MILLIS && !calm) {
			float in = Mth.clamp(sinceRoll / 200f, 0f, 1f);
			float flick = 0.5f + 0.5f * Mth.sin(sinceRoll / 45f);
			StatusOverlays.edges(g, w, h, rollRgb, 0.18f * in * flick, Math.round(h * 0.02f) + 1);
		}
		// the slam: runes burst in from the edges in the element's colour and fade
		long sinceSlam = now - slamAt;
		if (slamAt > 0 && sinceSlam < SLAM_MILLIS) {
			float f = 1f - sinceSlam / (float) SLAM_MILLIS;
			float strength = calm ? 0.3f : 0.55f;
			StatusOverlays.edges(g, w, h, slamRgb, strength * f, Math.round(h * (calm ? 0.06f : 0.04f + 0.14f * f)) + 2);
			StatusOverlays.edges(g, w, h, 0xFFFFFF, 0.25f * f * f, Math.round(h * 0.012f) + 1);
		}
	}

	// --------------------------------------------------------------- the reel

	/**
	 * The roll reel (after ScreenFx's aura reel, smaller: it plays mid-fight): a window of ability names, names only,
	 * spinning down, slowing and landing on the roll as the tome slams. Spinning names are white; the landed one takes
	 * its element's colour with a pop, a ring and sparks.
	 */
	private static final class ElementReel {
		private static final Random RANDOM = new Random();
		/** The tome's roll beat (Elementalist.ROLL_ANIM_TICKS), a hair short so the reel is still when the slam hits. */
		private static final long SPIN = Elementalist.ROLL_ANIM_TICKS * 50L - 60, HOLD = 650, FADE = 300;
		private static final int STRIP = 22, W = 112, H = 30, ROW = 10;
		final Ability rolled;
		/** A strong roll (Elementalist.isStrong): a bigger landing, gold rim. */
		private final boolean strong;
		private final List<Ability> strip = new ArrayList<>();
		private final long start;
		private long landedAt = -1;
		private int lastShown = -1;
		private long lastTick = 0;
		boolean landed;
		private final HudParticles fx = new HudParticles();

		ElementReel(Ability rolled, List<Ability> pool, long start) {
			this.rolled = rolled;
			this.strong = Elementalist.isStrong(rolled);
			this.start = start;
			// a fresh random strip every roll, never the same name twice in a row, ending on the roll
			Ability prev = null;
			for (int i = 0; i < STRIP - 1; i++) {
				Ability a;
				do a = pool.get(RANDOM.nextInt(pool.size()));
				while (pool.size() > 2 && (a == prev || i >= STRIP - 3 && a == rolled));
				strip.add(a);
				prev = a;
			}
			strip.add(rolled);
			// two names past the end, so the stop has neighbours below it
			for (int i = 0; i < 2; i++) strip.add(pool.get(RANDOM.nextInt(pool.size())));
		}

		/** The slam came: stop now (snaps the last bit if it was still creeping). */
		void land(long now) {
			if (landed) return;
			landed = true;
			landedAt = now;
			int rgb = rgbOf(rolled);
			ClientSounds.ui(AuraSounds.UI_ROLL_LAND.value(), 0.8f, strong ? 0.9f : 1.15f);
			if (!AuraClientConfig.calm()) {
				int cx = Minecraft.getInstance().getWindow().getGuiScaledWidth() / 2;
				int cy = Minecraft.getInstance().getWindow().getGuiScaledHeight() / 2 + REEL_DY;
				fx.ring(cx, cy, 30, rgb);
				fx.ring(cx, cy, 18, 0xFFFFFF);
				fx.sparks(cx, cy, strong ? 22 : 12, rgb);
				if (strong) {
					fx.ring(cx, cy, 44, GOLD);
					fx.sparks(cx, cy, 10, GOLD);
				}
				// a small jolt with the slam (CameraFx respects the screen-shake option)
				CameraFx.punch(strong ? 0.3f : 0.18f, strong ? 0.012f : 0.006f);
			}
		}

		/** False once it's over. */
		boolean draw(GuiGraphics g, Font font, int cx, int cy, long now) {
			long age = now - start;
			float t = Mth.clamp(age / (float) SPIN, 0f, 1f);
			if (t >= 1f) land(now);
			if (landed && now - landedAt > HOLD + FADE) return false;
			int last = STRIP - 1;
			// fast at first, easing into the stop (quartic out); landed = exactly on the roll
			float pos = landed ? last : last * (1 - (1 - t) * (1 - t) * (1 - t) * (1 - t));
			int shown = Math.round(pos);
			if (shown != lastShown && !landed) {
				lastShown = shown;
				// a tick per name, never closer than 30 ms (the first names fly by), rising as it slows
				if (now - lastTick >= 30) {
					lastTick = now;
					ClientSounds.ui(AuraSounds.UI_ROLL_TICK.value(), 0.55f, 0.95f + 0.5f * t);
				}
			}
			long since = landed ? now - landedAt : 0;
			float alpha = landed && since > HOLD ? 1f - (since - HOLD) / (float) FADE : Math.min(1f, age / 120f);
			boolean calm = AuraClientConfig.calm();
			float pop = landed && !calm ? Math.max(0f, 1f - since / 260f) : 0f;
			int rgb = rgbOf(rolled);
			// tension: the last stretch the accent brightens and the window trembles a little
			float tense = landed || calm ? 0f : Mth.clamp((t - 0.55f) / 0.45f, 0f, 1f);
			float jx = 0, jy = 0;
			if (tense > 0) {
				jx = tense * tense * 0.9f * Mth.sin(now / 23f);
				jy = tense * tense * 0.6f * Mth.sin(now / 17f + 1f);
			}
			float sc = com.toast.aurapoints.client.HudLayout.scale() * (1 + 0.1f * pop);

			g.pose().pushPose();
			g.pose().translate(cx + jx, cy + jy, 0);
			g.pose().scale(sc, sc, 1);
			// the landing: thin light rays out of the window in the element's colour
			if (landed && !calm && since < 420) {
				float rf = since / 420f;
				int rays = strong ? 14 : 10;
				for (int i = 0; i < rays; i++) {
					g.pose().pushPose();
					g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(360f * i / rays + (strong ? 7f : 0f)));
					float r0 = 13 + 22 * rf, len = (strong ? 24 : 16) * (1 - rf);
					int col = strong && i % 2 == 1 ? GOLD : rgb;
					g.fill(Math.round(r0), 0, Math.round(r0 + len), 1, HudColors.argb(alpha * (1 - rf) * 0.9f, col));
					g.pose().popPose();
				}
			}
			// the Clean HUD's rounded dark backing (TrialHud), no frame; a soft outline only while it builds and lands
			com.toast.aurapoints.network.TrialHud.backing(g, -W / 2, -H / 2, W, H);
			if (tense > 0) com.toast.aurapoints.network.TrialHud.outline(g, -W / 2, -H / 2, W, H, HudColors.argb(alpha * 0.55f * tense, GOLD));
			if (landed) com.toast.aurapoints.network.TrialHud.outline(g, -W / 2, -H / 2, W, H, HudColors.argb(alpha * (0.35f + 0.65f * pop), strong ? GOLD : rgb));
			if (pop > 0) g.fill(-W / 2 + 2, -H / 2 + 2, W / 2 - 2, H / 2 - 2, HudColors.argb(0.22f * pop, 0xFFFFFF));
			g.pose().popPose();
			// the names: the middle one bright, its neighbours small and faint above and below (clipped to the window,
			// the clip in plain screen space, so outside the scaled pose)
			float frac = pos - (float) Math.floor(pos);
			int base = (int) Math.floor(pos);
			int sx = Math.round(cx + jx), sy = Math.round(cy + jy);
			g.enableScissor(sx - Math.round(W / 2f * sc) + 2, sy - Math.round(H / 2f * sc) + 2, sx + Math.round(W / 2f * sc) - 2, sy + Math.round(H / 2f * sc) - 2);
			g.pose().pushPose();
			g.pose().translate(cx + jx, cy + jy, 0);
			g.pose().scale(sc, sc, 1);
			for (int k = -2; k <= 2; k++) {
				int idx = base + k;
				if (idx < 0 || idx >= strip.size()) continue;
				Ability a = strip.get(idx);
				float off = (k - frac) * ROW;
				float near = 1f - Math.min(1f, Math.abs(off) / 16f);
				String name = a.displayName.toUpperCase(Locale.ROOT);
				// the middle name fits the window (the longest names shrink instead of running out)
				float fit = Math.min(1f, (W - 14) / (float) Math.max(1, font.width(name)));
				float ns = (0.55f + 0.3f * near) * Math.min(1f, near > 0.5f ? fit : fit * 1.4f);
				boolean hit = landed && idx == last;
				int col = hit ? HudColors.mix(rgb, 0xFFFFFF, 0.35f + 0.5f * pop) : 0xF2F2F6;
				com.toast.aurapoints.network.TrialHud.text(g, font, name, 0, off - 4 * ns, ns, HudColors.argb(alpha * (0.22f + 0.78f * near * near), col));
			}
			g.pose().popPose();
			g.disableScissor();
			g.pose().pushPose();
			g.pose().translate(cx + jx, cy + jy, 0);
			g.pose().scale(sc, sc, 1);
			// the accent under the middle name: gold and growing while it spins, the element's colour once it lands
			float uw = landed ? 34 : 14 + 20 * tense;
			int acc = landed ? rgb : GOLD;
			g.fill(Math.round(-uw / 2), 5, Math.round(uw / 2), 6, HudColors.argb(alpha * (landed ? 1f : 0.5f + 0.5f * tense), acc));
			g.pose().popPose();
			fx.draw(g, now, alpha);
			return true;
		}
	}

	// --------------------------------------------------------------- the toast

	/**
	 * One small line after the reel lands: the icon and "Fireball (FIRE)" on the Clean HUD's dark backing, outlined in
	 * the element's colour; a reroll while it shows updates it. Timed with the wall clock: the time the ToastComponent
	 * passes in restarts when a hiding toast is shown again (a reroll as it slides out), which made the old toast's
	 * age go negative and blew its icon pop and underline up across the screen (5.83.1).
	 */
	private static final class RollToast implements Toast {
		static final Object TOKEN = new Object();
		private static final long SHOW = 3000, POP = 220;
		private static final int H = 20, PAD = 5, ICON = 12;
		private Ability ability;
		private AuraType element;
		private long changedAt;
		private int width = 120;

		RollToast(Ability ability, AuraType element) {
			set(ability, element);
		}

		void set(Ability ability, AuraType element) {
			this.ability = ability;
			this.element = element;
			changedAt = System.currentTimeMillis();
			width = PAD + ICON + 4 + Minecraft.getInstance().font.width(line()) + PAD + 1;
		}

		private Component line() {
			int rgb = element == null ? GOLD : element.rgb;
			return Component.literal(ability.displayName).withStyle(s -> s.withColor(0xF2F2F6))
					.append(Component.literal(element == null ? "" : " (" + element.displayName.toUpperCase(Locale.ROOT) + ")").withStyle(s -> s.withColor(rgb)));
		}

		@Override
		public Object getToken() {
			return TOKEN;
		}

		@Override
		public int width() {
			return width;
		}

		@Override
		public int height() {
			return H;
		}

		@Override
		public Visibility render(GuiGraphics g, ToastComponent toasts, long time) {
			long age = Math.max(0, System.currentTimeMillis() - changedAt);
			boolean calm = AuraClientConfig.calm();
			int rgb = element == null ? GOLD : element.rgb;
			// the Clean HUD's rounded dark backing, an outline in the element's colour that flashes white as it arrives
			float pop = calm ? 0f : Mth.clamp(1f - age / (float) POP, 0f, 1f);
			com.toast.aurapoints.network.TrialHud.backing(g, 0, 0, width, H);
			com.toast.aurapoints.network.TrialHud.outline(g, 0, 0, width, H, 0xFF000000 | HudColors.mix(rgb, 0xFFFFFF, 0.6f * pop));
			ItemStack icon = com.toast.aurapoints.item.Icons.ability(ability);
			if (!icon.isEmpty()) {
				float sc = ICON / 16f * (1 + 0.15f * pop);
				g.pose().pushPose();
				g.pose().translate(PAD + ICON / 2f, H / 2f, 0);
				g.pose().scale(sc, sc, 1);
				g.renderFakeItem(icon, -8, -8);
				g.pose().popPose();
			}
			g.drawString(toasts.getMinecraft().font, line(), PAD + ICON + 4, (H - 8) / 2 + 1, 0xFFFFFFFF, true);
			return age >= SHOW ? Visibility.HIDE : Visibility.SHOW;
		}
	}
}
