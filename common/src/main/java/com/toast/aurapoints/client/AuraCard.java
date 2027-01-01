package com.toast.aurapoints.client;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.item.Icons;
import com.toast.aurapoints.network.TrialHud;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * CLIENT ONLY. An aura (or branch) card face up: its living scene ({@link CardArt}), name and text. {@link ChoiceScreen}
 * shows them one at a time, {@link RollDeck} turns one over.
 */
record AuraCard(String id, int state, String name, int rgb, ItemStack icon, String sub, String text, CardArt.Scene scene) {

	static final int PICK = 0, YOURS = 1, LOCKED = 2;
	static final int W = 104, H = 146;
	static final char PART = '\u001D';
	private static final double START = Util.getNanos() / 1e6;

	/** From "id PART state PART sub PART text"; {@code aura} = whose branches these are, null for auras. */
	static AuraCard of(String packed, AuraType aura) {
		String[] p = packed.split(String.valueOf(PART), -1);
		if (p.length < 4) return null;
		int state = p[1].equals("1") ? YOURS : p[1].equals("2") ? LOCKED : PICK;
		if (aura != null) {
			Branch b = Branch.byId(p[0]);
			CardArt.Scene scene = CardArt.scene(aura.id(), b == null ? "" : b.id());
			if (b == null) return new AuraCard(p[0], state, "Default", HudColors.palette(aura), new ItemStack(AuraPoints.APPRENTICE_WAND.get()), p[2], p[3], scene);
			Integer rgb = b.color.getColor();
			return new AuraCard(p[0], state, b.displayName, rgb == null ? 0xFFFFFF : rgb, new ItemStack(b.icon), p[2], p[3], scene);
		}
		AuraType a = AuraType.byId(p[0]);
		return new AuraCard(p[0], state, a == null ? p[0] : a.displayName, a == null ? 0x9A94A8 : HudColors.palette(a), Icons.tome(p[0]), p[2], p[3], CardArt.scene(p[0], ""));
	}

	/** Seconds for everything that moves (slow with reduced motion). */
	static float time() {
		return (float) ((now() - START) / 1000 * (AuraClientConfig.calm() ? 0.3f : 1));
	}

	/** Milliseconds with their fractions: at 180 pictures a second whole ones make movement uneven. */
	static double now() {
		return Util.getNanos() / 1e6;
	}

	/** The nearest text size to {@code scale} whose dots are whole screen pixels. */
	static float crisp(float scale) {
		float gui = (float) Minecraft.getInstance().getWindow().getGuiScale();
		return Math.max(1, Math.round(scale * gui)) / gui;
	}

	/** The nearest place on a whole screen pixel: slow movement and text stay sharp. */
	static float onPixel(float v) {
		float gui = (float) Minecraft.getInstance().getWindow().getGuiScale();
		return Math.round(v * gui) / gui;
	}

	/** Square bits of light at the pose. */
	static CardArt.Dots dots(GuiGraphics g) {
		return (x, y, size, argb) -> {
			if (argb >>> 24 == 0) return;
			g.pose().pushPose();
			g.pose().translate(x - size / 2, y - size / 2, 0);
			g.fill(0, 0, (int) size, (int) size, argb);
			g.pose().popPose();
		};
	}

	/** A raised plate in pixels: dark outline, light from the top left. */
	static void plate(GuiGraphics g, int x, int y, int w, int h, int rgb, float a) {
		int line = HudColors.argb(a, HudColors.mix(rgb, 0x05040C, 0.82f)), body = HudColors.argb(a, HudColors.mix(rgb, 0x100F19, 0.55f));
		g.fill(x + 1, y, x + w - 1, y + h, line);
		g.fill(x, y + 1, x + 1, y + h - 1, line);
		g.fill(x + w - 1, y + 1, x + w, y + h - 1, line);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, body);
		g.fill(x + 1, y + 1, x + w - 1, y + 2, HudColors.argb(a, HudColors.mix(rgb, 0xFFFFFF, 0.3f)));
		g.fill(x + 1, y + 2, x + 2, y + h - 1, HudColors.argb(a, rgb));
		g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, HudColors.argb(a, HudColors.mix(rgb, 0x05040C, 0.7f)));
	}

	/** Blocks get their light as in an inventory: the flat scale of a card tilts their sides away from it (sand looked like gravel). */
	static void lit(GuiGraphics g) {
		g.pose().last().normal().identity();
	}

	/** An item with a hard shadow, its middle at x, y. */
	static void icon(GuiGraphics g, ItemStack icon, float x, float y, float size) {
		g.pose().pushPose();
		g.pose().translate(x, y, 0);
		g.pose().scale(size, size, 1);
		lit(g);
		g.pose().pushPose();
		g.pose().translate(1, 1, -20);
		g.setColor(0.03f, 0.02f, 0.05f, 1);
		g.renderFakeItem(icon, -8, -8);
		g.flush();
		g.setColor(1, 1, 1, 1);
		g.pose().popPose();
		g.pose().translate(0, 0, 10);
		g.renderFakeItem(icon, -8, -8);
		g.pose().popPose();
	}

	/** The back all cards of the roll share; {@code key} = which texture ({@code heat} differs between them). */
	static void back(GuiGraphics g, String key, float heat, int rim, float strong) {
		PixelTexture tex = sheet(key, W, H);
		tex.paint(PixelTexture.step(time() * (heat > 0 ? 2 : 1), key), p -> {
			CardArt.back(p, W, H, time(), heat);
			CardArt.rim(p, W, H, CardArt.RIM - 1, rim, strong);
		});
		tex.draw(g, 1);
	}

	/** A texture for a card of this size, with room for the light round it. */
	static PixelTexture sheet(String key, int w, int h) {
		return PixelTexture.of(key, -w / 2f - CardArt.RIM, -h / 2f - CardArt.RIM, w + 2 * CardArt.RIM, h + 2 * CardArt.RIM, CardArt.CELL);
	}

	static List<FormattedCharSequence> lines(Font font, String text, int w, float scale) {
		List<FormattedCharSequence> out = new ArrayList<>();
		for (String part : text.split("\n")) out.addAll(font.split(Component.literal(part), (int) (w / scale)));
		return out;
	}

	/**
	 * Draws the card around 0, 0. {@code bright} 0..1 = how much it is the one you look at, {@code tag} = the line at the bottom,
	 * {@code lookX/lookY} -1..1 = where the mouse is: the picture leans after it.
	 */
	void draw(GuiGraphics g, Font font, float bright, String tag, int tagRgb, boolean button, float lookX, float lookY) {
		boolean calm = AuraClientConfig.calm();
		int x = -W / 2, y = -H / 2, tint = state == LOCKED ? HudColors.mix(rgb, 0x8A879C, 0.45f) : rgb;
		// the text first: the picture takes the room it leaves
		float s = crisp(0.5625f);
		List<FormattedCharSequence> lines = lines(font, text, W - 14, s);
		if (lines.size() * 9 * s > 56) lines = lines(font, text, W - 12, s = Math.min(s, 0.5f));
		int textH = Mth.ceil(lines.size() * 9 * s), art = Mth.clamp(H - 2 - 24 - textH - 16, 28, 70);

		String key = "card_" + id;
		PixelTexture tex = sheet(key, W, H);
		tex.paint(PixelTexture.step(time(), key), p -> {
			float t = time();
			p.clip(x + 1, y + 1, W - 2, art);
			CardArt.scene(p, scene, rgb, x - 4 - Math.round(3 * lookX), y - 2 - Math.round(2 * lookY), W + 8, art + 5, t + Math.floorMod(id.hashCode(), 40), 1, calm);
			if (state == LOCKED) p.rect(x, y, W, art + 2, 0x8A100F19);
			p.free();
			CardArt.paper(p, x + 1, y + art, W - 2, H - art - 1, tint);
			CardArt.frame(p, W, H, art, tint, t + Math.floorMod(id.hashCode(), 9), bright);
			CardArt.rim(p, W, H, 3 + 3 * bright + (calm ? 0 : Math.round(0.6f + 0.6f * Mth.sin(t * 2.2f)) * bright), tint, 0.45f + 0.5f * bright);
		});
		tex.draw(g, 1);

		// whole steps of size only: 1, 1.5 or 2 dots to the item's pixel
		icon(g, icon, lookX * 2, y + art * 0.5f + (calm ? 0 : onPixel(1.6f * Mth.sin(time() * 2.1f))) + lookY, art >= 42 ? 2 : art >= 32 ? 1.5f : 1);

		float fit = Math.min(1, (W - 12f) / font.width(name));
		TrialHud.text(g, font, name, 0, y + art + 8 - 4 * fit, fit, 0xFF000000 | HudColors.mix(tint, 0xFFFFFF, 0.45f + 0.25f * bright));
		float subFit = Math.min(crisp(0.5625f), (W - 10f) / Math.max(1, font.width(sub)));
		TrialHud.text(g, font, sub, 0, y + art + 14, subFit, 0xFFB9B3CC);
		g.pose().pushPose();
		g.pose().translate(0, onPixel(y + art + 22 + Math.max(0, (H - 2 - 24 - art - 16 - textH) / 2f)), 0);
		g.pose().scale(s, s, 1);
		for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), -font.width(lines.get(i)) / 2, i * 9, 0xFFDEDBEA, false);
		g.pose().popPose();
		if (tag.isEmpty()) return;
		if (button) plate(g, x + 8, -y - 16, W - 16, 11, tagRgb, 1);
		float tagFit = Math.min(crisp(0.625f), (W - 22f) / font.width(tag));
		TrialHud.text(g, font, tag, 0, -y - 10.3f - 4 * tagFit, tagFit, 0xFF000000 | (button ? 0xFFFFFF : tagRgb));
	}

	/** A shade or a light over the whole card, icon included. */
	static void veil(GuiGraphics g, int argb) {
		if (argb >>> 24 == 0) return;
		int x = -W / 2, y = -H / 2;
		g.pose().pushPose();
		g.pose().translate(0, 0, 175);
		g.fill(x, y + 2, x + W, y + H - 2, argb);
		for (int k = 0; k < 2; k++) {
			g.fill(x + 2 - k, y + k, x + W - 2 + k, y + k + 1, argb);
			g.fill(x + 2 - k, y + H - 1 - k, x + W - 2 + k, y + H - k, argb);
		}
		g.pose().popPose();
	}
}
