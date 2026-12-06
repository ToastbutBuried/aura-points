package com.toast.aurapoints.network;

import com.toast.aurapoints.ability.AuraType;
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
import net.minecraft.util.Mth;

import java.util.Locale;

/**
 * CLIENT ONLY. Duel cards (5.76 W3, FxPacket.DUEL_CARD from arena/Duel), option combat.duelCards:
 * <ul>
 * <li>value 1, the clash banner (2 s, intro): two slabs in the fighters' aura colours slide in from the screen edges
 * and meet in the middle with a flash and sparks; names, aura names and a VS. Upper third, clear of the title.</li>
 * <li>value 2, the end card (6.5 s): both fighters side by side in the upper area, above the VICTORY / DEFEAT title, the rounds, damage
 * dealt (with a share bar), hits, chains and reactions; the better value of each row is bright. Spectators get it too.</li>
 * </ul>
 * Reduced motion: no slide, shake or sparks, only fades.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class DuelCards {

	private DuelCards() {
	}

	private static final long BANNER_MILLIS = 2000, CLASH_AT = 300, CARD_MILLIS = 6500;
	private static final int GOLD = 0xF2C43A;

	private record Side(String name, int rgb, String aura, float damage, int hits, int chains, int reactions, int wins) {
	}

	private static Side[] banner, card;
	private static long bannerAt, cardAt;
	/** The end card's winner: 0 = side a, 1 = side b, -1 = none. */
	private static int winner = -1;

	public static void onPacket(int value, String text) {
		String[] parts = text.split("\u001E", -1);
		if (parts.length < 2) return;
		try {
			Side a = side(parts[0], value), b = side(parts[1], value);
			if (value == 1) {
				banner = new Side[]{a, b};
				bannerAt = System.currentTimeMillis();
			} else if (value == 2) {
				card = new Side[]{a, b};
				winner = parts.length > 2 && parts[2].equals("a") ? 0 : parts.length > 2 && parts[2].equals("b") ? 1 : -1;
				cardAt = System.currentTimeMillis();
				banner = null;
			}
		} catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
			// from a newer server: skip
		}
	}

	private static Side side(String s, int value) {
		String[] f = s.split("\u001F", -1);
		int rgb = Integer.parseInt(f[1], 16);
		if (value == 1) {
			AuraType aura = f.length > 2 ? AuraType.byId(f[2]) : null;
			return new Side(f[0], rgb, aura == null ? "" : aura.displayName, 0, 0, 0, 0, 0);
		}
		return new Side(f[0], rgb, "", Integer.parseInt(f[2]) / 10f, Integer.parseInt(f[3]), Integer.parseInt(f[4]), Integer.parseInt(f[5]), Integer.parseInt(f[6]));
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAboveAll(ResourceLocation.fromNamespaceAndPath("aurapoints", "duel_cards"), DuelCards::render);
	}

	private static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.options.hideGui || !AuraClientConfig.DUEL_CARDS.get()) return;
		long now = System.currentTimeMillis();
		if (banner != null) {
			if (now - bannerAt > BANNER_MILLIS) banner = null;
			else drawBanner(g, mc.font, banner, now - bannerAt);
		}
		if (card != null) {
			if (now - cardAt > CARD_MILLIS) card = null;
			else drawCard(g, mc.font, card, now - cardAt);
		}
	}

	// ---------------------------------------------------------------
	// The clash banner
	// ---------------------------------------------------------------

	private static void drawBanner(GuiGraphics g, Font font, Side[] s, long t) {
		boolean calm = CleanHud.calm();
		int w = g.guiWidth(), cx = w / 2, h = 30, y = Math.round(g.guiHeight() * 0.2f);
		float slide = calm ? 1f : 1f - (float) Math.pow(1 - Math.min(1f, t / (float) CLASH_AT), 3);
		float alpha = t > BANNER_MILLIS - 300 ? (BANNER_MILLIS - t) / 300f : calm ? Math.min(1f, t / 200f) : 1f;
		int slab = Math.min(cx, 200);
		// a small knock-back right at the clash
		float shake = !calm && t >= CLASH_AT && t < CLASH_AT + 220 ? Mth.sin((t - CLASH_AT) / 22f) * 2.5f * (1 - (t - CLASH_AT) / 220f) : 0f;
		float leftEdge = Mth.lerp(slide, 0, cx) - shake, rightEdge = Mth.lerp(slide, w, cx) + shake;
		slabStrips(g, leftEdge, -1, slab, y, h, s[0].rgb, alpha);
		slabStrips(g, rightEdge, 1, slab, y, h, s[1].rgb, alpha);
		// the clash: a white seam, a ring and sparks in both colours
		if (t >= CLASH_AT) {
			float k = Math.min(1f, (t - CLASH_AT) / 450f);
			int seam = HudColors.argb(alpha * (1 - k * 0.7f), 0xFFFFFF);
			g.fill(cx - 2, y - 3, cx + 2, y + h + 3, seam);
			if (!calm) {
				CleanHud.ring(g, cx, y + h / 2f, 6 + 40 * k, HudColors.argb((1 - k) * alpha, 0xFFFFFF));
				for (int i = 0; i < 14; i++) {
					double ang = i * 2.399963 + 0.4; // golden angle: spread with no pattern
					float len = (10 + (i * 7 % 11)) * k * 2.2f, sx = cx + (float) Math.cos(ang) * len, sy = y + h / 2f + (float) Math.sin(ang) * len * 0.6f;
					int col = HudColors.argb((1 - k) * alpha, HudColors.mix(i % 2 == 0 ? s[0].rgb : s[1].rgb, 0xFFFFFF, 0.5f));
					g.fill(Math.round(sx), Math.round(sy), Math.round(sx) + 2, Math.round(sy) + 1, col);
				}
			}
		}
		// names, aura names and the VS, once they have met
		float text = calm ? alpha : Math.min(1f, Math.max(0f, (t - CLASH_AT) / 150f)) * alpha;
		if (text <= 0.02f) return;
		drawName(g, font, s[0], cx - 16, y, true, text);
		drawName(g, font, s[1], cx + 16, y, false, text);
		CleanHud.round(g, cx - 10, y + h / 2 - 7, 20, 14, HudColors.argb(0.85f * text, 0x0A0A14));
		g.drawCenteredString(font, Component.literal("VS").withStyle(ChatFormatting.BOLD), cx, y + h / 2 - 4, HudColors.argb(text, 0xFFFFFF));
	}

	/** One slab: its inner edge at {@code edge}, fading out toward the screen side ({@code dir} -1 = it lies to the left). */
	private static void slabStrips(GuiGraphics g, float edge, int dir, int width, int y, int h, int rgb, float alpha) {
		int strips = 10;
		for (int i = 0; i < strips; i++) {
			float a0 = (1 - i / (float) strips) * 0.62f * alpha;
			int x0 = Math.round(edge + dir * width * i / (float) strips), x1 = Math.round(edge + dir * width * (i + 1) / (float) strips);
			g.fill(Math.min(x0, x1), y, Math.max(x0, x1), y + h, HudColors.argb(a0, HudColors.mix(rgb, 0x000000, 0.25f)));
		}
		// a bright inner edge
		int e = Math.round(edge);
		g.fill(dir < 0 ? e - 2 : e, y, dir < 0 ? e : e + 2, y + h, HudColors.argb(0.9f * alpha, HudColors.mix(rgb, 0xFFFFFF, 0.45f)));
	}

	private static void drawName(GuiGraphics g, Font font, Side s, int x, int y, boolean rightAligned, float a) {
		Component name = Component.literal(s.name).withStyle(ChatFormatting.BOLD);
		float scale = 1.25f;
		int nw = Math.round(font.width(name) * scale);
		g.pose().pushPose();
		g.pose().translate(rightAligned ? x - nw : x, y + 5, 0);
		g.pose().scale(scale, scale, 1);
		g.drawString(font, name, 0, 0, HudColors.argb(a, 0xFFFFFF), true);
		g.pose().popPose();
		if (!s.aura.isEmpty()) {
			float sm = 0.75f;
			int aw = Math.round(font.width(s.aura) * sm);
			g.pose().pushPose();
			g.pose().translate(rightAligned ? x - aw : x, y + 19, 0);
			g.pose().scale(sm, sm, 1);
			g.drawString(font, s.aura, 0, 0, HudColors.argb(a, HudColors.mix(s.rgb, 0xFFFFFF, 0.55f)), true);
			g.pose().popPose();
		}
	}

	// ---------------------------------------------------------------
	// The end card
	// ---------------------------------------------------------------

	private static void drawCard(GuiGraphics g, Font font, Side[] s, long t) {
		boolean calm = CleanHud.calm();
		float in = Math.min(1f, t / 250f), alpha = Math.min(in, t > CARD_MILLIS - 400 ? (CARD_MILLIS - t) / 400f : 1f);
		int w = 200, rowH = 11, head = 16, rows = 4, h = head + rows * rowH + 8;
		int x = g.guiWidth() / 2 - w / 2;
		// upper area (the banner is gone by then): clear of the VICTORY title in the middle and of the chat (5.76 playtest)
		float y = Math.max(14, g.guiHeight() * 0.12f) - (calm ? 0 : (1 - in) * 8);
		g.pose().pushPose();
		g.pose().translate(x, y, 0);
		CleanHud.round(g, 0, 0, w, h, HudColors.argb(0.62f * alpha, 0x0A0A14));
		// the stripes in each fighter's colour
		g.fill(2, 3, 4, h - 3, HudColors.argb(alpha, s[0].rgb));
		g.fill(w - 4, 3, w - 2, h - 3, HudColors.argb(alpha, s[1].rgb));
		// names (crown for the winner) and the rounds in the middle
		header(g, font, s[0], 8, 4, false, winner == 0, alpha);
		header(g, font, s[1], w - 8, 4, true, winner == 1, alpha);
		String score = s[0].wins + " - " + s[1].wins;
		g.drawCenteredString(font, score, w / 2, 4, HudColors.argb(alpha, 0xFFFFFF));
		float ry = head + 1;
		row(g, font, "Damage", fmt(s[0].damage), fmt(s[1].damage), Float.compare(s[0].damage, s[1].damage), w, ry, alpha);
		// the damage share as a bar in both colours
		float total = s[0].damage + s[1].damage, share = total > 0 ? s[0].damage / total : 0.5f;
		int bx = 30, bw = w - 60, by = Math.round(ry + 8);
		int split = bx + Math.round(bw * share);
		g.fill(bx, by, split, by + 1, HudColors.argb(0.9f * alpha, s[0].rgb));
		g.fill(split, by, bx + bw, by + 1, HudColors.argb(0.9f * alpha, s[1].rgb));
		row(g, font, "Hits", String.valueOf(s[0].hits), String.valueOf(s[1].hits), Integer.compare(s[0].hits, s[1].hits), w, ry + rowH, alpha);
		row(g, font, "Chains", String.valueOf(s[0].chains), String.valueOf(s[1].chains), Integer.compare(s[0].chains, s[1].chains), w, ry + rowH * 2, alpha);
		row(g, font, "Reactions", String.valueOf(s[0].reactions), String.valueOf(s[1].reactions), Integer.compare(s[0].reactions, s[1].reactions), w, ry + rowH * 3, alpha);
		g.pose().popPose();
	}

	private static String fmt(float v) {
		return v >= 100 ? String.valueOf(Math.round(v)) : String.format(Locale.ROOT, "%.1f", v);
	}

	private static void header(GuiGraphics g, Font font, Side s, int x, int y, boolean rightAligned, boolean won, float a) {
		String name = s.name;
		int room = 70;
		if (font.width(name) > room) name = font.plainSubstrByWidth(name, room - font.width("…")) + "…";
		String crown = won ? "♛ " : "";
		Component line = Component.literal(rightAligned ? name + (won ? " ♛" : "") : crown + name);
		int lw = font.width(line);
		g.drawString(font, line, rightAligned ? x - lw : x, y, HudColors.argb(a, won ? GOLD : HudColors.mix(s.rgb, 0xFFFFFF, 0.35f)), true);
	}

	/** A stat row: the label in the middle, a value each side; the better one bright, the other grey. */
	private static void row(GuiGraphics g, Font font, String label, String left, String right, int cmp, int w, float y, float a) {
		CleanHud.small(g, font, label, w / 2f, y + 1, 0.75f, HudColors.argb(0.8f * a, 0xA8A8B4));
		int bright = HudColors.argb(a, 0xFFFFFF), dim = HudColors.argb(a, 0x9A9AA2);
		g.drawCenteredString(font, left, 34, Math.round(y), cmp > 0 ? bright : cmp == 0 ? HudColors.argb(a, 0xD0D0D8) : dim);
		g.drawCenteredString(font, right, w - 34, Math.round(y), cmp < 0 ? bright : cmp == 0 ? HudColors.argb(a, 0xD0D0D8) : dim);
	}
}
