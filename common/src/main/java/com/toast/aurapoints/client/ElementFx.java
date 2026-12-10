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
 * <li>The kept pages: one small square per Keep slot along the bottom of the Keep slot, filled in the page's element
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
			int n = Math.max(KEEP_SLOTS, KEPT.size());
			int sq = 3, gap = 1, w = n * sq + (n - 1) * gap;
			int sx = x0 + (size - w) / 2, sy = y0 + size - sq - 2;
			for (int i = 0; i < n; i++) {
				int x = sx + i * (sq + gap);
				g.fill(x - 1, sy - 1, x + sq + 1, sy + sq + 1, 0xC0000000);
				g.fill(x, sy, x + sq, sy + sq, i < KEPT.size() ? 0xFF000000 | KEPT_RGB.get(i) : 0xFF2A2A36);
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
		private static final int STRIP = 22, W = 124, H = 32, ROW = 11;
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
			int frame = landed ? rgb : 0xFFC857;
			// tension: the last stretch the frame glows brighter and the window trembles a little
			float tense = landed || calm ? 0f : Mth.clamp((t - 0.55f) / 0.45f, 0f, 1f);
			if (!landed && !calm) {
				float jx = tense * tense * 0.9f * Mth.sin(now / 23f), jy = tense * tense * 0.6f * Mth.sin(now / 17f + 1f);
				cx += Math.round(jx);
				cy += Math.round(jy);
			}
			// the landing: light rays shoot out of the window in the element's colour
			if (landed && !calm && since < 420) {
				float rf = since / 420f;
				int rays = strong ? 16 : 10;
				g.pose().pushPose();
				g.pose().translate(cx, cy, 0);
				for (int i = 0; i < rays; i++) {
					g.pose().pushPose();
					g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(360f * i / rays + (strong ? 7f : 0f)));
					float r0 = 14 + 26 * rf, len = (strong ? 30 : 20) * (1 - rf);
					int col = i % 2 == 0 ? rgb : (strong ? GOLD : 0xFFFFFF);
					g.fill(Math.round(r0), -1, Math.round(r0 + len), 1, HudColors.argb(alpha * (1 - rf), col));
					g.pose().popPose();
				}
				g.pose().popPose();
			}
			if (tense > 0) {
				for (int i = 1; i <= 2; i++) {
					g.renderOutline(cx - W / 2 - i, cy - H / 2 - i, W + 2 * i, H + 2 * i, HudColors.argb(alpha * tense * (0.5f / i), 0xFFC857));
				}
			}

			g.pose().pushPose();
			g.pose().translate(cx, cy, 0);
			g.pose().scale(1 + 0.14f * pop, 1 + 0.14f * pop, 1);
			g.fillGradient(-W / 2, -H / 2, W / 2, H / 2, HudColors.argb(0.82f * alpha, 0x141420), HudColors.argb(0.82f * alpha, 0x050508));
			g.renderOutline(-W / 2, -H / 2, W, H, HudColors.argb(alpha, frame));
			g.fill(-W / 2 + 2, -H / 2 + 1, W / 2 - 2, -H / 2 + 2, HudColors.argb(alpha, frame));
			if (landed && strong) g.renderOutline(-W / 2 - 2, -H / 2 - 2, W + 4, H + 4, HudColors.argb(alpha, GOLD));
			g.pose().popPose();
			// the names: the middle one big and bright, its neighbours small and dim above and below
			float frac = pos - (float) Math.floor(pos);
			int base = (int) Math.floor(pos);
			float sPop = 1 + 0.14f * pop;
			g.enableScissor(cx - Math.round(W / 2f * sPop) + 1, cy - Math.round(H / 2f * sPop) + 1, cx + Math.round(W / 2f * sPop) - 1, cy + Math.round(H / 2f * sPop) - 1);
			for (int k = -2; k <= 2; k++) {
				int idx = base + k;
				if (idx < 0 || idx >= strip.size()) continue;
				Ability a = strip.get(idx);
				float off = (k - frac) * ROW;
				float near = 1f - Math.min(1f, Math.abs(off) / 17f);
				String name = a.displayName.toUpperCase(Locale.ROOT);
				// the middle name fits the window (the longest names shrink instead of running out)
				float fit = Math.min(1f, (W - 18) / (float) Math.max(1, font.width(name)));
				float sc = (0.62f + 0.38f * near) * (near > 0.5f ? fit : Math.min(1f, fit * 1.3f)) * sPop;
				boolean hit = landed && idx == last;
				int col = hit ? HudColors.mix(rgb, 0xFFFFFF, 0.6f * pop) : 0xF2F2F6;
				g.pose().pushPose();
				g.pose().translate(cx, cy + off * sPop, 0);
				g.pose().scale(sc, sc, 1);
				g.drawString(font, name, -font.width(name) / 2, -4, HudColors.argb(alpha * (0.3f + 0.7f * near), col), true);
				g.pose().popPose();
			}
			g.disableScissor();
			g.pose().pushPose();
			g.pose().translate(cx, cy, 0);
			g.pose().scale(sPop, sPop, 1);
			// the pointer marks on both sides
			g.fill(-W / 2 + 3, -1, -W / 2 + 7, 1, HudColors.argb(alpha, landed ? rgb : 0xFFFFFF));
			g.fill(W / 2 - 7, -1, W / 2 - 3, 1, HudColors.argb(alpha, landed ? rgb : 0xFFFFFF));
			if (pop > 0) g.fill(-W / 2 + 1, -H / 2 + 1, W / 2 - 1, H / 2 - 1, HudColors.argb(0.45f * pop, 0xFFFFFF));
			g.pose().popPose();
			fx.draw(g, now, alpha);
			return true;
		}
	}

	// --------------------------------------------------------------- the toast

	/** "Fireball (FIRE)" with the ability's icon, after the reel lands; a reroll while it shows updates it. */
	private static final class RollToast implements Toast {
		static final Object TOKEN = new Object();
		private static final ResourceLocation BACKGROUND = ResourceLocation.withDefaultNamespace("toast/advancement");
		private static final long SHOW = 3500;
		private Ability ability;
		private AuraType element;
		private long changedAt = -1;
		private boolean changed = true;

		RollToast(Ability ability, AuraType element) {
			set(ability, element);
		}

		void set(Ability ability, AuraType element) {
			this.ability = ability;
			this.element = element;
			changed = true;
		}

		@Override
		public Object getToken() {
			return TOKEN;
		}

		@Override
		public Visibility render(GuiGraphics g, ToastComponent toasts, long time) {
			if (changed) {
				changedAt = time;
				changed = false;
			}
			long age = time - changedAt;
			boolean calm = AuraClientConfig.calm();
			int rgb = element == null ? GOLD : element.rgb;
			g.blitSprite(BACKGROUND, 0, 0, width(), height());
			// a strip in the element's colour down the left edge
			g.fill(3, 4, 5, height() - 4, 0xFF000000 | rgb);
			float bump = calm ? 0f : Math.max(0f, 1f - age / 300f);
			ItemStack icon = com.toast.aurapoints.item.Icons.ability(ability);
			g.pose().pushPose();
			g.pose().translate(17, 16, 0);
			g.pose().scale(1 + 0.3f * bump, 1 + 0.3f * bump, 1);
			if (!icon.isEmpty()) g.renderFakeItem(icon, -8, -8);
			g.pose().popPose();
			Font font = toasts.getMinecraft().font;
			// "Name (ELEMENT)", shrunk to fit if long (Super Wind Charge (WIND))
			Component line = Component.literal(ability.displayName).withStyle(s -> s.withBold(true).withColor(HudColors.mix(0xFFFFFF, rgb, 0.25f)))
					.append(Component.literal(element == null ? "" : " (" + element.displayName.toUpperCase(Locale.ROOT) + ")").withStyle(s -> s.withBold(true).withColor(rgb)));
			int room = width() - 32 - 4;
			float fit = Math.min(1f, room / (float) Math.max(1, font.width(line)));
			g.pose().pushPose();
			g.pose().translate(32, 7 + (1 - fit) * 4, 0);
			g.pose().scale(fit, fit, 1);
			g.drawString(font, line, 0, 0, 0xFFFFFFFF, false);
			// an underline in the element's colour draws itself in as it arrives
			int uw = Math.round(font.width(line) * (calm ? 1f : Math.min(1f, age / 350f)));
			g.fill(0, 9, uw, 10, HudColors.argb(0.8f, rgb));
			g.pose().popPose();
			g.drawString(font, "Rolled from your tome", 32, 19, 0xFFA8A8B4, false);
			return age >= SHOW ? Visibility.HIDE : Visibility.SHOW;
		}
	}
}
