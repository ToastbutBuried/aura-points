package com.toast.aurapoints.classes.client.kits;

import com.toast.aurapoints.classes.client.moves.MovesHud;
import com.toast.aurapoints.classes.kits.PlayerClass;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * CLIENT ONLY. The class on the screen, under the line of the bare hands (crosshair +14 bar, +23 text): the kit's bar in the
 * class's colour, one hint line, and for a few seconds the feat that comes next.
 */
public final class ClassHud {
	private ClassHud() {
	}

	private static final int W = 40;

	public static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		ClientKit k = ClientClasses.kit();
		if (k == null || mc.options.hideGui) return;
		PlayerClass c = ClientClasses.mine;
		int cx = g.guiWidth() / 2, y = g.guiHeight() / 2 + 38;
		float v = ClientClasses.bar;
		if (v > 0.005f) {
			int x = cx - W / 2;
			g.fill(x - 1, y - 1, x + W + 1, y + 3, 0x96000000);
			g.fill(x, y, x + Math.round(W * Mth.clamp(v, 0, 1)), y + 2, 0xFF000000 | c.color);
		}
		Component line = ClientClasses.finish ? MovesHud.key(MovesHud.name(mc.options.keyAttack)).append(Component.literal("  Finisher!").withStyle(s -> s.withColor(0xFFC83D))) : k.hint(p);
		if (line == null && ClientClasses.featAge < 80 && !ClientClasses.feat.isEmpty())
			line = Component.literal(ClientClasses.feat + (ClientClasses.goal > 1 ? "  " + ClientClasses.have + "/" + ClientClasses.goal : "")).withStyle(s -> s.withColor(c.color));
		if (line != null) {
			int w = mc.font.width(line), max = g.guiWidth() - 20;
			float s = w > max ? (float) max / w : 1;
			g.pose().pushPose();
			g.pose().translate(cx, y + 6, 0);
			g.pose().scale(s, s, 1);
			g.drawString(mc.font, line, -w / 2, 0, 0xF0FFFFFF, true);
			g.pose().popPose();
		}
		k.hud(g, p, delta.getGameTimeDeltaPartialTick(true));
	}
}
