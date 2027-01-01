package com.toast.aurapoints.classes.client.moves;

import com.toast.aurapoints.classes.client.ClassesClient;
import com.toast.aurapoints.classes.client.ClientNet;
import com.toast.aurapoints.classes.client.moves.ClientMoves.Body;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** CLIENT ONLY. Under the crosshair: the Balance of whoever you fight, the charge of a throw, one line with what a key would do now. */
public final class MovesHud {
	private MovesHud() {
	}

	private static final int W = 40;
	/** The carry hint goes away after a while: by then everybody knows. */
	private static int carried = -1, carriedSince;

	/** The name in the grab line right now ("" = there is none): nobody else has to write it again. */
	public static String grabbing() {
		return ClientMoves.on && ClientMoves.hint.endsWith("grab") ? ClientMoves.hintName : "";
	}

	/** Somebody else has something more urgent to say: the carry line waits. */
	public static boolean quiet;

	/** A click would finish somebody right now (the test client asks). */
	public static boolean finishing() {
		return ClientMoves.on && ClientMoves.hint.startsWith("finish");
	}

	/** Sneak and a click would take somebody down from behind right now: a class leaves both to the hands. */
	public static boolean takingDown() {
		return ClientMoves.on && (ClientMoves.hint.startsWith("takedown") || ClientMoves.hint.startsWith("sneakdown"));
	}

	public static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || mc.options.hideGui || !ClientMoves.on || !ClientNet.live() || p.isSpectator()) return;
		float t = delta.getGameTimeDeltaPartialTick(true);
		int cx = g.guiWidth() / 2, y = g.guiHeight() / 2 + 14;
		Body me = ClientMoves.get(p.getId());

		float charge = MovesInput.charge(t);
		Body foe = ClientMoves.foe < 0 ? null : ClientMoves.get(ClientMoves.foe);
		if (charge >= 0) {
			bar(g, cx, y, charge, charge >= 1 ? 0xFFC83C : 0xFFFFFF, 1, charge >= 1 && ClientMoves.clock() % 6 < 3);
		} else if (foe != null && foe.balanceAge < 80 && foe.balanceShown > 0.01f && foe.id != p.getId()) {
			boolean full = foe.stun > 0;
			float fade = full ? 1 : Mth.clamp((80 - foe.balanceAge - t) / 20f, 0, 1);
			float v = full ? Mth.clamp(foe.stun / 40f, 0, 1) : foe.balanceShown;
			bar(g, cx, y, v, full ? 0xFFC83C : Mth.hsvToRgb(0.13f - 0.08f * v, 0.25f + 0.6f * v, 1), fade, full && ClientMoves.clock() % 6 < 3);
		}

		Component line = line(mc, p, me);
		if (line != null) {
			Font font = mc.font;
			int w = font.width(line), max = g.guiWidth() - 20;
			float s = w > max ? (float) max / w : 1;
			g.pose().pushPose();
			// with somebody or something in the arms the line stays for long: down over the hotbar, out of the way
			g.pose().translate(cx, me != null && me.carries >= 0 ? g.guiHeight() - 84 : y + 9, 0);
			g.pose().scale(s, s, 1);
			g.drawString(font, line, -w / 2, 0, 0xF0FFFFFF, true);
			g.pose().popPose();
		}
	}

	private static Component line(Minecraft mc, LocalPlayer p, Body me) {
		Component grab = name(ClassesClient.GRAB), hit = name(mc.options.keyAttack), jump = name(mc.options.keyJump);
		if (me != null && me.by >= 0) return key(jump).append(" x" + Math.max(1, me.tapsOf - me.taps) + "  get free");
		if (me != null && me.carries >= 0) {
			if (carried != me.carries) {
				carried = me.carries;
				carriedSince = ClientMoves.clock();
			}
			if (quiet || MovesInput.charge(0) >= 0 || ClientMoves.clock() - carriedSince > 120 && !ClientMoves.hunted && !ClientMoves.anyHands) return null;
			return (me.load ? Component.literal("Hold ").append(key(hit)) : key(hit)).append("  throw   ").append(key(grab)).append("  put down");
		}
		carried = -1;
		if (me != null && (me.down || me.flying)) return null;
		if (me != null && me.arrows > 0) return key(hit).append("  throw it back");
		String h = ClientMoves.hint;
		if (h.isEmpty()) return null;
		var out = Component.empty();
		if (h.startsWith("finish")) out.append(key(hit)).append("  finish");
		else if (h.startsWith("takedown")) out.append(key(hit)).append("  take down");
		else if (h.startsWith("sneakdown")) out.append(key(Component.literal("Sneak"))).append(" + ").append(key(hit)).append("  take down");
		if (h.endsWith("grab")) {
			if (h.length() > 4) out.append("   ");
			out.append(key(grab)).append("  grab").append(h.length() > 4 || ClientMoves.hintName.isEmpty() ? "" : " " + ClientMoves.hintName);
		} else if (h.equals("help")) out.append(key(grab)).append("  help carry");
		return out;
	}

	/** "Click" says more than "Left Button". */
	public static Component name(net.minecraft.client.KeyMapping k) {
		if (k.getKey().getType() == com.mojang.blaze3d.platform.InputConstants.Type.MOUSE) {
			if (k.getKey().getValue() == 0) return Component.literal("Click");
			if (k.getKey().getValue() == 1) return Component.literal("Right click");
		}
		return k.getTranslatedKeyMessage();
	}

	public static net.minecraft.network.chat.MutableComponent key(Component k) {
		return Component.empty().append(Component.literal("[").append(k).append("]").withStyle(s -> s.withColor(0xFFC83C)));
	}

	private static void bar(GuiGraphics g, int cx, int y, float v, int rgb, float alpha, boolean flash) {
		int a = (int) (alpha * 255), x = cx - W / 2;
		if (a < 8) return;
		g.fill(x - 1, y - 1, x + W + 1, y + 4, (int) (alpha * 150) << 24);
		int w = Math.round(W * Mth.clamp(v, 0, 1));
		g.fill(x, y, x + w, y + 3, a << 24 | (flash ? 0xFFFFFF : rgb));
	}
}
