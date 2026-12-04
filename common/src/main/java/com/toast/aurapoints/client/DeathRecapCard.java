package com.toast.aurapoints.client;

import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.DeathScreen;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * CLIENT ONLY. Death recap (5.74, plan Z4): the card on the death screen with what hit you in your last ten seconds
 * (FxPacket.DEATH_RECAP from the server's DeathRecap), newest at the bottom like a fight log. It sits under the
 * respawn buttons, or left of them when the screen is too short. Drawn by mixin/DeathScreenMixin; option
 * combat.deathRecap; gone once you are alive again.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class DeathRecapCard {

	private DeathRecapCard() {
	}

	private record Line(String who, int rgb, char kind, float damage, int count, float ago) {
	}

	private static List<Line> lines = List.of();
	private static long receivedAt = 0;
	private static final int LINE_H = 10, PAD = 4;

	/** FxPacket.DEATH_RECAP: "who|rgb|kind|damage tenths|count|seconds before death tenths" per line. */
	public static void set(String text) {
		List<Line> out = new ArrayList<>();
		for (String row : text.split("\n")) {
			String[] f = row.split("\\|");
			if (f.length < 6 || f[2].isEmpty()) continue;
			try {
				out.add(new Line(f[0], Integer.parseInt(f[1]), f[2].charAt(0), Integer.parseInt(f[3]) / 10f, Integer.parseInt(f[4]), Integer.parseInt(f[5]) / 10f));
			} catch (NumberFormatException ignored) {
				// a line from a newer server we can't read: skip it
			}
		}
		lines = out;
		receivedAt = System.currentTimeMillis();
	}

	public static void clear() {
		lines = List.of();
	}

	/** Alive again (respawned, or the screen closed): the card is done. */
	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		if (lines.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || (!(mc.screen instanceof DeathScreen) && mc.player.isAlive() && System.currentTimeMillis() - receivedAt > 2000)) clear();
	}

	/** "fall" -> "Fall", "inFire" -> "Fire": the world's damage types as words. */
	static String worldName(String msgId) {
		return switch (msgId) {
			case "inFire", "onFire", "campfire" -> "Fire";
			case "lava" -> "Lava";
			case "hotFloor" -> "Magma";
			case "drown" -> "Drowning";
			case "outOfWorld", "outsideBorder" -> "The void";
			case "starve" -> "Hunger";
			case "freeze" -> "Freezing";
			case "inWall" -> "Suffocation";
			case "flyIntoWall" -> "A wall";
			case "sweetBerryBush" -> "Berry bush";
			case "lightningBolt" -> "Lightning";
			case "anvil" -> "Falling anvil";
			case "fallingStalactite", "stalagmite" -> "Dripstone";
			case "fallingBlock" -> "Falling block";
			// "someThing" -> "Some thing"
			default -> msgId.isEmpty() ? "Something" : Character.toUpperCase(msgId.charAt(0)) + msgId.substring(1).replaceAll("([A-Z])", " $1").toLowerCase(java.util.Locale.ROOT);
		};
	}

	private static String label(Line l) {
		String what = switch (l.kind) {
			case 'a' -> " ✦ ability";
			case 'm' -> " melee";
			case 'p' -> " shot";
			default -> "";
		};
		String who = l.kind == 'w' ? worldName(l.who) : l.who;
		return who + what + (l.count > 1 ? " ×" + l.count : "");
	}

	/** In hearts (2 health = 1 heart), like the health bar. */
	private static String damage(Line l) {
		float hearts = l.damage / 2f;
		return (hearts >= 10 ? Integer.toString(Math.round(hearts)) : String.format(Locale.ROOT, "%.1f", hearts)) + " ❤";
	}

	private static String ago(Line l) {
		return l.ago < 0.1f ? "  killing blow" : String.format(Locale.ROOT, "  %.1fs ago", l.ago);
	}

	/** DeathScreen.render, at the end: the card. */
	public static void render(GuiGraphics g, int width, int height) {
		if (lines.isEmpty() || !AuraClientConfig.DEATH_RECAP.get()) return;
		Font font = Minecraft.getInstance().font;
		String title = "What hit you";
		int labelW = font.width(title), dmgW = 0;
		for (Line l : lines) {
			labelW = Math.max(labelW, font.width(label(l)) + font.width(ago(l)));
			dmgW = Math.max(dmgW, font.width(damage(l)));
		}
		int cardW = PAD * 2 + labelW + 10 + dmgW;
		// under the buttons (they end at height/4 + 116), or left of them if that leaves no room for a line
		int top = height / 4 + 124;
		int rows = Math.min(lines.size(), (height - top - PAD * 2 - LINE_H - 2) / LINE_H);
		int x;
		if (rows >= 1) {
			x = (width - cardW) / 2;
		} else {
			x = 6;
			top = height / 4 + 72;
			if (width / 2 - 100 - 12 < cardW) return;
			rows = Math.min(lines.size(), (height - top - PAD * 2 - LINE_H - 2) / LINE_H);
			if (rows < 1) return;
		}
		int cardH = PAD * 2 + LINE_H + 2 + rows * LINE_H;
		g.fill(x, top, x + cardW, top + cardH, 0xA0100808);
		g.fill(x, top, x + cardW, top + 1, 0x80FF5555);
		g.drawString(font, title, x + PAD, top + PAD, 0xFFFF7070, true);
		// the newest hits, the killing blow at the bottom
		List<Line> shown = lines.subList(lines.size() - rows, lines.size());
		int y = top + PAD + LINE_H + 2;
		for (Line l : shown) {
			int lx = x + PAD;
			g.drawString(font, label(l), lx, y, 0xFF000000 | (l.rgb & 0xFFFFFF), true);
			g.drawString(font, ago(l), lx + font.width(label(l)), y, 0xFF909090, true);
			String d = damage(l);
			g.drawString(font, d, x + cardW - PAD - font.width(d), y, 0xFFFF5555, true);
			y += LINE_H;
		}
	}
}
