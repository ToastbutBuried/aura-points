package com.toast.aurapoints.network;

import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.Ultimates;
import com.toast.aurapoints.client.HudColors;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.mixin.BossHealthOverlayAccessor;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. Wave Survival's run moments (5.88.0, FxPacket.WAVE_RUN): the ability slots refilling one after another
 * once a wave is cleared, the card of a chosen twist slamming down in its colour, the retry panel (price, time, who pays
 * what) and the coins flying together when it is paid. Everything stays in the upper part of the screen, clear of the
 * crosshair. Reduced motion: no slam, shake or flying coins, only the panels and numbers.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class WaveRunHud {

	private WaveRunHud() {
	}

	private static final int GOLD = 0xFFC83D, GREEN = 0x6CD96C, RED = 0xFF6A6A, INK = 0xF00A0A14;

	public static void onPacket(int value, String text) {
		try {
			switch (value) {
				case 1 -> refill(text.equals("1"));
				case 2 -> card(text);
				case 3 -> panel(text);
				case 4 -> coins(text);
				default -> {
					// from a newer server: skip
				}
			}
		} catch (RuntimeException e) {
			// from a newer server: skip
		}
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAboveAll(ResourceLocation.fromNamespaceAndPath("aurapoints", "wave_run"), WaveRunHud::render);
	}

	// ---------------------------------------------------------------
	// The refill: each slot's cooldown drains in a quick sweep, one slot after another
	// ---------------------------------------------------------------

	private static final int SLOT_GAP_MILLIS = 130, SWEEP_MILLIS = 240;
	/** Ability -> when its sweep begins. */
	private static final Map<Ability, Long> REFILL = new EnumMap<>(Ability.class);

	private static void refill(boolean ultimate) {
		long now = System.currentTimeMillis();
		REFILL.clear();
		// the server has them all ready already; only what the HUD shows gets the show
		for (AuraAbilities.Slot slot : AuraAbilities.Slot.values()) ClientAuraState.EXTRA_COOLDOWNS.get(slot).clear();
		List<Ability> shown = ClientAuraState.aura == null ? List.of() : ClientAuraHud.shownAbilities(ClientAuraState.aura);
		int i = 0;
		for (Ability a : shown) {
			if (ClientAuraState.COOLDOWNS.containsKey(a) && (ultimate || Ultimates.auraOf(a) == null)) REFILL.put(a, now + SLOT_GAP_MILLIS * (long) i++);
		}
		ClientAuraState.COOLDOWNS.keySet().removeIf(a -> !REFILL.containsKey(a) && (ultimate || Ultimates.auraOf(a) == null));
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		if (Minecraft.getInstance().player == null) {
			REFILL.clear();
			card = null;
			panel = null;
			coins = null;
			return;
		}
		if (REFILL.isEmpty()) return;
		long now = System.currentTimeMillis();
		REFILL.entrySet().removeIf(e -> {
			if (now < e.getValue()) return false;
			long[] cd = ClientAuraState.COOLDOWNS.get(e.getKey());
			if (cd != null && cd[1] > now && cd[1] > cd[0]) {
				// the same fill as now, but the rest runs out within the sweep; ClientCooldowns then pops and chimes it
				double left = Mth.clamp((cd[1] - now) / (double) (cd[1] - cd[0]), 0.05, 1.0);
				cd[0] = now - Math.round((1 - left) * SWEEP_MILLIS);
				cd[1] = now + Math.round(left * SWEEP_MILLIS);
			}
			return true;
		});
	}

	// ---------------------------------------------------------------
	// Drawing
	// ---------------------------------------------------------------

	private static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.options.hideGui || card == null && panel == null && coins == null) return;
		long now = System.currentTimeMillis();
		int bosses = ((BossHealthOverlayAccessor) mc.gui.getBossOverlay()).aurapoints$events().size();
		int top = bosses > 0 ? 8 + 19 * bosses : 6;
		if (panel != null) {
			if (now - panel.at > 3000) panel = null;
			else drawPanel(g, mc.font, panel, now, top);
		}
		if (coins != null) {
			if (now - coins.at > COINS_MILLIS) coins = null;
			else drawCoins(g, mc.font, coins, now - coins.at, top);
		}
		if (card != null) {
			if (now - card.at > CARD_MILLIS) card = null;
			else drawCard(g, mc.font, card, now - card.at, top);
		}
	}

	private static boolean plain() {
		return CleanHud.calm() || AuraClientConfig.effectLevel() == AuraClientConfig.EffectLevel.MINIMAL;
	}

	// ---- the twist card

	private static final long CARD_MILLIS = 3000, FALL_MILLIS = 170;
	private static final int CARD_W = 136;

	private record Card(int rgb, ItemStack icon, String name, String blurb, long at) {
	}

	private static Card card;

	private static void card(String text) {
		String[] f = text.split("\u001F", -1);
		ResourceLocation id = ResourceLocation.tryParse(f[1]);
		card = new Card(Integer.parseInt(f[0], 16), id == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(id)), f[2], f[3], System.currentTimeMillis());
	}

	private static void drawCard(GuiGraphics g, Font font, Card c, long t, int top) {
		boolean plain = plain();
		List<FormattedCharSequence> lines = font.split(Component.literal(c.blurb), (int) ((CARD_W - 14) / 0.75f));
		int h = 47 + lines.size() * 8;
		// falls in from above, big and tilted, and stops dead
		float fall = plain ? 1f : Math.min(1f, t / (float) FALL_MILLIS);
		float scale = 1f + (1 - fall) * 1.4f, tilt = (1 - fall) * -14f;
		float drop = (1 - fall * fall) * -70f;
		float sx = 0, sy = 0;
		long hit = t - FALL_MILLIS;
		if (!plain && hit >= 0 && hit < 320) {
			float k = 1 - hit / 320f, amp = 4f * k * k * (float) Math.min(1.5, AuraClientConfig.CAMERA_SHAKE.get());
			sx = Mth.sin(hit / 13f) * amp;
			sy = Mth.cos(hit / 17f) * amp;
		}
		// leaves upwards
		float out = t > CARD_MILLIS - 220 ? 1 - (CARD_MILLIS - t) / 220f : 0f;
		if (plain && out > 0) return;
		drop -= out * out * (h + top + 10);
		float cx = g.guiWidth() / 2f, cy = top + h / 2f;
		g.pose().pushPose();
		g.pose().translate(cx + sx, cy + sy + drop, 300);
		g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(tilt));
		g.pose().scale(scale, scale, 1);
		int x = -CARD_W / 2, y = -h / 2;
		// the hit: a ring and sparks thrown off the card's edge, behind it
		if (!plain && hit >= 0 && hit < 520) {
			float k = hit / 520f, ease = 1 - (1 - k) * (1 - k);
			for (int i = 0; i < 26; i++) {
				double a = i * 2.399963 + 0.3;
				float ex = (float) Math.cos(a) * (CARD_W / 2f + ease * (14 + i * 7 % 23)), ey = (float) Math.sin(a) * (h / 2f + ease * (10 + i * 5 % 17)) + k * k * 8;
				int size = i % 3 == 0 ? 3 : 2;
				if (k > 0.65f) size--;
				g.fill(Math.round(ex), Math.round(ey), Math.round(ex) + size, Math.round(ey) + size, 0xFF000000 | HudColors.mix(c.rgb, 0xFFFFFF, i % 2 == 0 ? 0.55f : 0.1f));
			}
		}
		CleanHud.round(g, x, y, CARD_W, h, 0xFF000000 | HudColors.mix(0x0A0A14, c.rgb, 0.16f));
		CleanHud.roundOutline(g, x, y, CARD_W, h, 0xFF000000 | c.rgb);
		CleanHud.roundOutline(g, x + 2, y + 2, CARD_W - 4, h - 4, 0xFF000000 | HudColors.mix(0x0A0A14, c.rgb, 0.5f));
		// white-hot for a moment as it lands
		if (hit >= 0 && hit < 160) CleanHud.round(g, x, y, CARD_W, h, HudColors.argb((1 - hit / 160f) * 0.75f * Math.min(1f, AuraClientConfig.flash()), 0xFFFFFF));
		CleanHud.small(g, font, "TWIST", 0, y + 5, 0.75f, 0xFF000000 | HudColors.mix(c.rgb, 0xFFFFFF, 0.45f));
		g.renderItem(c.icon, -8, y + 12);
		g.pose().translate(0, 0, 200);
		float name = Math.min(1f, (CARD_W - 12) / (float) Math.max(1, font.width(c.name)));
		CleanHud.small(g, font, c.name, 0, y + 30, name, 0xFFFFFFFF);
		for (int i = 0; i < lines.size(); i++) {
			g.pose().pushPose();
			g.pose().translate(0, y + 41 + i * 8, 0);
			g.pose().scale(0.75f, 0.75f, 1);
			g.drawString(font, lines.get(i), -font.width(lines.get(i)) / 2, 0, 0xFFC8C8D2, true);
			g.pose().popPose();
		}
		g.pose().popPose();
	}

	// ---- the retry panel

	private record Row(String name, int rgb, int share, int state, boolean you) {
	}

	private record Panel(int price, int wave, int left, int total, boolean paused, int more, List<Row> rows, long at) {
	}

	private static Panel panel;
	private static long panelSince;

	private static void panel(String text) {
		if (text.isEmpty()) {
			panel = null;
			return;
		}
		String[] parts = text.split("\u001E", -1);
		String[] f = parts[0].split("\u001F", -1);
		List<Row> rows = new ArrayList<>();
		for (int i = 1; i < parts.length; i++) {
			String[] r = parts[i].split("\u001F", -1);
			rows.add(new Row(r[0], Integer.parseInt(r[1], 16), Integer.parseInt(r[2]), Integer.parseInt(r[3]), r[4].equals("1")));
		}
		if (panel == null) panelSince = System.currentTimeMillis();
		panel = new Panel(Integer.parseInt(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]), f[4].equals("1"), Integer.parseInt(f[5]), rows, System.currentTimeMillis());
	}

	private static void drawPanel(GuiGraphics g, Font font, Panel p, long now, int top) {
		int w = 152, h = 33 + p.rows.size() * 9 + 3;
		float in = plain() ? 1f : Math.min(1f, (now - panelSince) / 220f);
		in = 1 - (1 - in) * (1 - in);
		int x = g.guiWidth() / 2 - w / 2, y = Math.round(top - (1 - in) * (h + top));
		float left = p.paused ? p.left : Math.max(0, p.left - (now - p.at) / 50f);
		boolean hurry = left < 100 && !p.paused;
		CleanHud.round(g, x, y, w, h, INK);
		CleanHud.roundOutline(g, x, y, w, h, 0xFF000000 | (hurry && (now / 250) % 2 == 0 && !plain() ? RED : GOLD));
		g.drawString(font, "Retry wave " + p.wave + "?", x + 7, y + 6, 0xFFFFFFFF, true);
		// the price, with its coin
		String price = String.valueOf(p.price);
		coin(g, x + w - 31 - font.width(price) - 9, y + 6, 1f);
		g.drawString(font, price, x + w - 31 - font.width(price), y + 6, 0xFF000000 | GOLD, true);
		// the seconds in a ring on the right
		float cx = x + w - 15.5f, cy = y + 14.5f;
		int ring = 0xFF000000 | (hurry ? RED : GOLD);
		CleanHud.ring(g, cx, cy, 9.5f, 0xFF3A3A48);
		CleanHud.arc(g, cx, cy, 9.5f, left / Math.max(1, p.total), ring);
		CleanHud.arc(g, cx, cy, 8.5f, left / Math.max(1, p.total), ring);
		CleanHud.small(g, font, p.paused ? "II" : String.valueOf((int) Math.ceil(left / 20f)), cx, cy - 3, 0.75f, 0xFFFFFFFF);
		// what is missing, or what you have to do
		int sum = 0, confirmed = 0, in2 = 0;
		Row you = null;
		for (Row r : p.rows) {
			if (r.share >= 0) sum += r.share;
			if (r.state == 2) confirmed++;
			if (r.state == 1 || r.state == 2) in2++;
			if (r.you) you = r;
		}
		String hint = p.paused ? "paused" : you == null ? "" : you.state == 2 ? confirmed + "/" + in2 + " confirmed" : you.state == 1 ? (sum > 0 ? "Confirm in chat: " + you.share : "Not enough Aura yet")
				: you.state == 3 ? "You don't pay" : "Chip in? Click in chat";
		small(g, font, hint, x + 7, y + 18, 0xFF000000 | (you != null && you.state == 1 && sum > 0 ? GREEN : 0xC8C8D2));
		g.fill(x + 6, y + 28, x + w - 6, y + 29, 0xFF3A3A48);
		int ry = y + 32;
		for (Row r : p.rows) {
			g.fill(x + 7, ry, x + 9, ry + 6, 0xFF000000 | r.rgb);
			String name = r.name;
			if (font.width(name) * 0.75f > 78) name = font.plainSubstrByWidth(name, (int) (74 / 0.75f)) + "…";
			small(g, font, name, x + 12, ry, r.you ? 0xFFFFFFFF : 0xFFC8C8D2);
			String what = r.state == 3 ? "no" : r.state == 0 ? "..." : r.share >= 0 ? String.valueOf(r.share) : "in";
			int rgb = r.state == 2 ? GREEN : r.state == 1 ? GOLD : 0x8A8A98;
			small(g, font, what, x + w - 17 - font.width(what) * 0.75f, ry, 0xFF000000 | rgb);
			if (r.state == 2) check(g, x + w - 13, ry);
			else if (r.state == 1) {
				g.fill(x + w - 11, ry + 2, x + w - 9, ry + 4, 0xFF000000 | GOLD);
			}
			ry += 9;
		}
	}

	/** Small text from its left edge. */
	private static void small(GuiGraphics g, Font font, String s, float x, float y, int color) {
		g.pose().pushPose();
		g.pose().translate(x, y, 0);
		g.pose().scale(0.75f, 0.75f, 1);
		g.drawString(font, s, 0, 0, color, true);
		g.pose().popPose();
	}

	private static void check(GuiGraphics g, int x, int y) {
		int c = 0xFF000000 | GREEN;
		for (int i = 0; i < 2; i++) g.fill(x + i, y + 3 + i, x + i + 1, y + 5 + i, c);
		for (int i = 0; i < 4; i++) g.fill(x + 2 + i, y + 4 - i, x + 3 + i, y + 6 - i, c);
	}

	/** A 7x7 gold coin; {@code turn} 0-1 = how much of its face shows (it spins as it flies). */
	private static void coin(GuiGraphics g, int x, int y, float turn) {
		int half = Math.max(0, Math.round(3 * turn)), m = x + 3;
		g.fill(m - half, y + 1, m + half + 1, y + 6, 0xFFB07A10);
		if (half > 0) {
			g.fill(m - half + 1, y, m + half, y + 7, 0xFFB07A10);
			g.fill(m - half + 1, y + 1, m + half, y + 6, 0xFF000000 | GOLD);
			g.fill(m - half + 1, y + 1, m - half + 2, y + 5, 0xFFFFF0B0);
		}
		if (half == 3) g.fill(m, y + 2, m + 1, y + 5, 0xFFB07A10);
	}

	// ---- paid: the coins fly together

	private static final long COINS_MILLIS = 2600, TOGETHER_AT = 1150;

	private record Payer(String name, int rgb, int amount) {
	}

	private record Coins(int price, List<Payer> payers, long at) {
	}

	private static Coins coins;

	private static void coins(String text) {
		String[] parts = text.split("\u001E", -1);
		List<Payer> payers = new ArrayList<>();
		for (int i = 1; i < parts.length; i++) {
			String[] f = parts[i].split("\u001F", -1);
			payers.add(new Payer(f[0], Integer.parseInt(f[1], 16), Integer.parseInt(f[2])));
		}
		panel = null;
		coins = new Coins(Integer.parseInt(parts[0]), payers, System.currentTimeMillis());
	}

	private static void drawCoins(GuiGraphics g, Font font, Coins c, long t, int top) {
		boolean plain = plain();
		float cx = g.guiWidth() / 2f, cy = top + 34;
		int n = c.payers.size();
		// where each payer stands: a row over the pot
		float gap = Math.min(74, (g.guiWidth() - 60) / (float) Math.max(1, n));
		boolean met = t >= TOGETHER_AT;
		if (!met) {
			for (int i = 0; i < n; i++) {
				Payer p = c.payers.get(i);
				float px = cx + (i - (n - 1) / 2f) * gap;
				String name = p.name;
				if (font.width(name) * 0.75f > gap - 4) name = font.plainSubstrByWidth(name, (int) ((gap - 10) / 0.75f)) + "…";
				CleanHud.small(g, font, name, px, top, 0.75f, 0xFF000000 | HudColors.mix(p.rgb, 0xFFFFFF, 0.4f));
				CleanHud.small(g, font, "-" + p.amount, px, top + 8, 0.75f, 0xFF000000 | GOLD);
				if (plain) continue;
				int count = Math.min(9, 3 + p.amount / 60);
				for (int k = 0; k < count; k++) {
					float start = 120 + k * 60 + i * 35, go = (t - start) / (TOGETHER_AT - start);
					if (go <= 0 || go >= 1) continue;
					float ease = go * go * (3 - 2 * go);
					// out to the side first, then into the pot
					float side = (k % 2 == 0 ? 1 : -1) * (8 + k * 4 % 15) * Mth.sin(go * Mth.PI);
					float x = Mth.lerp(ease, px, cx) + side, y = Mth.lerp(ease, top + 16, cy) + Mth.sin(go * Mth.PI) * (14 + k % 3 * 5);
					coin(g, Math.round(x) - 3, Math.round(y) - 3, Math.abs(Mth.cos(go * 14 + k)));
				}
			}
		}
		float count = Mth.clamp((t - 350) / (float) (TOGETHER_AT - 350), 0f, 1f);
		float since = t - TOGETHER_AT, punch = plain || since < 0 ? 1f : 1f + 0.7f * Math.max(0f, 1 - since / 260f);
		if (met && !plain && since < 520) {
			float k = since / 520f, r = 6 + 34 * (1 - (1 - k) * (1 - k));
			for (int i = 0; i < 18; i++) {
				double a = i * 2.399963;
				float len = r * (0.6f + (i * 5 % 9) / 20f);
				int size = k < 0.6f ? 2 : 1, x = Math.round(cx + (float) Math.cos(a) * len * 1.5f), y = Math.round(cy + (float) Math.sin(a) * len * 0.8f);
				g.fill(x, y, x + size, y + size, i % 3 == 0 ? 0xFFFFFFFF : 0xFF000000 | GOLD);
			}
		}
		if (t > COINS_MILLIS - 200 && !plain) punch *= (COINS_MILLIS - t) / 200f;
		if (punch < 0.05f) return;
		g.pose().pushPose();
		g.pose().translate(cx, cy, 0);
		g.pose().scale(punch * 1.5f, punch * 1.5f, 1);
		String total = String.valueOf(Math.round(c.price * count));
		float w = font.width(total) + 9;
		coin(g, Math.round(-w / 2), -4, 1f);
		g.drawString(font, total, Math.round(-w / 2) + 9, -4, 0xFF000000 | (met ? 0xFFE9A8 : GOLD), true);
		g.pose().popPose();
		if (met) CleanHud.small(g, font, "One more try!", cx, cy + 10, 1f, 0xFFFFFFFF);
	}
}
