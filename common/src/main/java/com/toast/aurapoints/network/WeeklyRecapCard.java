package com.toast.aurapoints.network;

import com.toast.aurapoints.client.HudColors;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * CLIENT ONLY. Weekly recap (5.76 W8, FxPacket.WEEKLY_RECAP from cosmetic/WeeklyRecap): on the first login of a new
 * week a card slides in from the right with last week's numbers counting up (casts, chains, kills, best DPS, Aura,
 * Mastery XP, reactions, team combos) and three pips for the weekly challenges. About 10 s, then it slides away.
 * One chat line keeps it in the history; with hud.weeklyRecap off only that line shows.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class WeeklyRecapCard {

	private WeeklyRecapCard() {
	}

	private static final long SHOW_MILLIS = 10_000, SLIDE_MILLIS = 350, COUNT_MILLIS = 900;
	private static final int GOLD = 0xF2C43A, W = 176, COL_W = (W - 12) / 2;
	private static final String[][] STATS = {
			{"casts", "Casts"}, {"chains", "Chains"}, {"kills", "Kills"}, {"dps", "Best DPS"},
			{"aura", "Aura earned"}, {"mxp", "Mastery XP"}, {"reactions", "Reactions"}, {"combos", "Team combos"}};

	private static Map<String, String> values;
	private static long shownAt;

	public static void onPacket(String text) {
		Map<String, String> m = new HashMap<>();
		for (String kv : text.split("\u001F")) {
			int eq = kv.indexOf('=');
			if (eq > 0) m.put(kv.substring(0, eq), kv.substring(eq + 1));
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) mc.player.displayClientMessage(chatLine(m), false);
		if (!AuraClientConfig.WEEKLY_RECAP.get()) return;
		values = m;
		shownAt = System.currentTimeMillis();
	}

	private static int num(Map<String, String> m, String key) {
		try {
			return Integer.parseInt(m.getOrDefault(key, "0"));
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private static String value(Map<String, String> m, String key, float k) {
		int v = Math.round(num(m, key) * k);
		if (key.equals("dps")) return v == 0 ? "–" : String.format(Locale.ROOT, "%.1f", v / 10f);
		return v == 0 && k >= 1f ? "–" : String.format(Locale.ROOT, "%,d", v);
	}

	private static String weekText(Map<String, String> m) {
		try {
			LocalDate from = LocalDate.parse(m.getOrDefault("week", ""));
			DateTimeFormatter f = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);
			return from.format(f) + " – " + from.plusDays(6).format(f);
		} catch (RuntimeException e) {
			return "last week";
		}
	}

	private static Component chatLine(Map<String, String> m) {
		StringBuilder b = new StringBuilder();
		for (String[] s : STATS) {
			String v = value(m, s[0], 1f);
			if (v.equals("–")) continue;
			if (b.length() > 0) b.append(" · ");
			b.append(v).append(' ').append(s[1].toLowerCase(Locale.ROOT));
		}
		if (b.length() > 0) b.append(" · ");
		b.append(num(m, "weekly")).append("/3 weeklies");
		return Component.literal("✦ Your week (" + weekText(m) + "): ").withStyle(ChatFormatting.GOLD).append(Component.literal(b.toString()).withStyle(ChatFormatting.GRAY));
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAboveAll(ResourceLocation.fromNamespaceAndPath("aurapoints", "weekly_recap"), WeeklyRecapCard::render);
	}

	private static void render(GuiGraphics g, DeltaTracker delta) {
		Map<String, String> m = values;
		Minecraft mc = Minecraft.getInstance();
		if (m == null || mc.player == null || mc.options.hideGui) return;
		if (com.toast.aurapoints.client.BlessingPicker.busy()) {
			// never over the cards: it comes once the pick is done
			shownAt = System.currentTimeMillis();
			return;
		}
		long t = System.currentTimeMillis() - shownAt;
		if (t > SHOW_MILLIS) {
			values = null;
			return;
		}
		boolean calm = CleanHud.calm();
		Font font = mc.font;
		int rowH = 11, rows = STATS.length / 2, h = 18 + rows * rowH + 16;
		// slides in from the right edge, out the same way
		float in = Math.min(1f, t / (float) SLIDE_MILLIS), out = t > SHOW_MILLIS - 400 ? (SHOW_MILLIS - t) / 400f : 1f;
		float shown = calm ? 1f : 1f - (float) Math.pow(1 - Math.min(in, out), 3);
		float alpha = calm ? Math.min(in, out) : 1f;
		int x = Math.round(g.guiWidth() - (W + 6) * shown);
		int y = Math.round(g.guiHeight() * 0.28f);
		g.pose().pushPose();
		g.pose().translate(x, y, 300);
		CleanHud.round(g, 0, 0, W, h, HudColors.argb(0.72f * alpha, 0x0A0A14));
		g.fill(2, 3, 4, h - 3, HudColors.argb(alpha, GOLD));
		g.drawString(font, "Your week", 8, 5, HudColors.argb(alpha, GOLD), true);
		CleanHud.small(g, font, weekText(m), W - 6 - font.width(weekText(m)) * 0.75f / 2f, 6, 0.75f, HudColors.argb(0.85f * alpha, 0xA8A8B4));
		// the numbers count up one after another
		for (int i = 0; i < STATS.length; i++) {
			int col = i % 2, row = i / 2;
			float k = calm ? 1f : Math.max(0f, Math.min(1f, (t - SLIDE_MILLIS - i * 90) / (float) COUNT_MILLIS));
			k = 1 - (1 - k) * (1 - k);
			int cx = 8 + col * COL_W, cy = 18 + row * rowH;
			g.pose().pushPose();
			g.pose().translate(cx, cy + 1, 0);
			g.pose().scale(0.75f, 0.75f, 1);
			g.drawString(font, STATS[i][1], 0, 0, HudColors.argb(0.8f * alpha, 0xA8A8B4), true);
			g.pose().popPose();
			String v = value(m, STATS[i][0], k);
			boolean none = num(m, STATS[i][0]) == 0;
			g.drawString(font, v, cx + COL_W - 6 - font.width(v), cy, HudColors.argb(alpha, none ? 0x70707A : 0xFFFFFF), true);
		}
		// the weekly challenges: three pips, gold when all three were done
		int done = Math.min(3, num(m, "weekly"));
		boolean all = num(m, "all") == 1;
		int py = h - 11;
		g.pose().pushPose();
		g.pose().translate(8, py + 1, 0);
		g.pose().scale(0.75f, 0.75f, 1);
		g.drawString(font, "Weekly challenges", 0, 0, HudColors.argb(0.8f * alpha, 0xA8A8B4), true);
		g.pose().popPose();
		for (int i = 0; i < 3; i++) {
			int px = W - 34 + i * 9, c = i < done ? HudColors.argb(alpha, all ? GOLD : 0x6CD96C) : HudColors.argb(0.5f * alpha, 0xFFFFFF);
			g.fill(px, py, px + 5, py + 5, c);
			if (i >= done) g.fill(px + 1, py + 1, px + 4, py + 4, HudColors.argb(0.9f * alpha, 0x0A0A14));
		}
		g.pose().popPose();
	}
}
