package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.item.Icons;
import com.toast.aurapoints.network.TrialHud;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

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
	private static final int PAPER = 0x100F19;
	private static final long START = System.currentTimeMillis();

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
		return (System.currentTimeMillis() - START) / 1000f * (AuraClientConfig.calm() ? 0.3f : 1);
	}

	/** A pen drawing into the GUI, wherever the pose is at that moment. */
	static CardArt.Pen pen(GuiGraphics g) {
		return new CardArt.Pen((ax, ay, ac, bx, by, bc, cx, cy, cc) -> {
			Matrix4f m = g.pose().last().pose();
			VertexConsumer v = g.bufferSource().getBuffer(RenderType.gui());
			v.addVertex(m, ax, ay, 0).setColor(ac);
			// GUI quads are culled from behind: the same turn as fill()
			if ((bx - ax) * (cy - ay) - (by - ay) * (cx - ax) > 0) {
				v.addVertex(m, cx, cy, 0).setColor(cc);
				v.addVertex(m, bx, by, 0).setColor(bc);
				v.addVertex(m, bx, by, 0).setColor(bc);
			} else {
				v.addVertex(m, bx, by, 0).setColor(bc);
				v.addVertex(m, cx, cy, 0).setColor(cc);
				v.addVertex(m, cx, cy, 0).setColor(cc);
			}
		});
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
	void draw(GuiGraphics g, CardArt.Pen p, Font font, float bright, String tag, int tagRgb, boolean button, float lookX, float lookY) {
		boolean calm = AuraClientConfig.calm();
		float t = time();
		int x = -W / 2, y = -H / 2, tint = state == LOCKED ? HudColors.mix(rgb, 0x8A879C, 0.45f) : rgb;
		// the text first: the picture takes the room it leaves
		float s = 0.5625f;
		List<FormattedCharSequence> lines = lines(font, text, W - 12, s);
		if (lines.size() * 9 * s > 56) lines = lines(font, text, W - 10, s = 0.5f);
		int textH = Mth.ceil(lines.size() * 9 * s), art = Mth.clamp(H - 2 - 24 - textH - 16, 28, 70);

		CardArt.glow(p, W, H, 5 + 4 * bright + (calm ? 0 : 1.5f * Mth.sin(t * 2.2f)) * bright, tint, 0.2f + 0.45f * bright);
		p.rect(x + 1, y + 1, W - 2, H - 2, 0xFF000000 | PAPER);
		p.grad(x + 1, y + art, W - 2, H - art - 1, 0xFF000000 | HudColors.mix(PAPER, tint, 0.34f), 0xFF000000 | HudColors.mix(PAPER, tint, 0.1f));
		p.clip(x + 1, y + 1, W - 2, art);
		CardArt.scene(p, scene, rgb, x - 4 - 3 * lookX, y - 2 - 2 * lookY, W + 8, art + 5, t + id.hashCode() % 40, 1, calm);
		if (state == LOCKED) p.rect(x, y, W, art + 2, 0x6A100F19);
		// the icon and its shade stay inside the picture: long texts leave it little room, and the name is right below
		float size = Math.min(1.5f + 0.25f * bright, art / 19f) + (calm ? 0 : 0.04f * Mth.sin(t * 2.9f));
		float iconX = 2 * lookX, iconY = y + art * 0.5f + (calm ? 0 : 1.6f * Mth.sin(t * 2.1f)) + lookY;
		p.disc(iconX, iconY, 17 * size * 0.8f, 0x90000000, 0);
		// the picture sinks into the paper
		p.grad(x, y + art - 11, W, 12, HudColors.argb(0, PAPER), 0xFF000000 | HudColors.mix(PAPER, tint, 0.34f));
		p.free();
		CardArt.border(p, W, H, tint, t + id.hashCode() % 9, bright);

		g.pose().pushPose();
		g.pose().translate(iconX, iconY, 10);
		g.pose().scale(size, size, 1);
		g.renderFakeItem(icon, -8, -8);
		g.pose().popPose();

		float fit = Math.min(1, (W - 10f) / font.width(name));
		TrialHud.text(g, font, name, 0, y + art + 7 - 4 * fit, fit, 0xFF000000 | HudColors.mix(tint, 0xFFFFFF, 0.45f + 0.25f * bright));
		float subFit = Math.min(0.5625f, (W - 8f) / Math.max(1, font.width(sub)));
		TrialHud.text(g, font, sub, 0, y + art + 14, subFit, 0xFFB9B3CC);
		g.pose().pushPose();
		g.pose().translate(0, y + art + 22 + Math.max(0, (H - 2 - 24 - art - 16 - textH) / 2f), 0);
		g.pose().scale(s, s, 1);
		for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), -font.width(lines.get(i)) / 2, i * 9, 0xFFDEDBEA, false);
		g.pose().popPose();
		if (tag.isEmpty()) return;
		if (button) {
			p.rect(x + 8, -y - 15, W - 16, 11, HudColors.argb(0.35f + 0.25f * bright, tagRgb));
			TrialHud.outline(g, x + 8, -y - 15, W - 16, 11, 0xFF000000 | tagRgb);
		}
		float tagFit = Math.min(0.625f, (W - 22f) / font.width(tag));
		TrialHud.text(g, font, tag, 0, -y - 9.3f - 4 * tagFit, tagFit, 0xFF000000 | (button ? 0xFFFFFF : tagRgb));
	}

	/** A shade or a light over the whole card, icon included. */
	static void veil(GuiGraphics g, CardArt.Pen p, int argb) {
		if (argb >>> 24 == 0) return;
		g.pose().pushPose();
		g.pose().translate(0, 0, 175);
		p.rect(-W / 2f, -H / 2f + 1, W, H - 2, argb);
		p.rect(-W / 2f + 1, -H / 2f, W - 2, 1, argb);
		p.rect(-W / 2f + 1, H / 2f - 1, W - 2, 1, argb);
		g.pose().popPose();
	}
}
