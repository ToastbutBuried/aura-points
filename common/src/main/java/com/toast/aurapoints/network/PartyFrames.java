package com.toast.aurapoints.network;

import com.toast.aurapoints.client.HudColors;
import com.toast.aurapoints.client.HudLayout;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. Party frames (5.76 W1, FxPacket.PARTY_HUD from ability/PartyHud): one small Clean-look frame per ally on
 * the left edge, vertically centred (Toast's pick, 2026-12-06): an aura-coloured stripe, the name, a health sliver and
 * a dot for the Ultimate (gold = ready, hollow = cooling, gold with a ring = running). Dimmed when the ally is in
 * another dimension, greyed when down. Option hud.partyHud; hidden 3 s after the last packet.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class PartyFrames {

	private PartyFrames() {
	}

	/** Compact (Toast 2026-12-06): 64 x 13 per ally, 1 px apart. */
	private static final int W = 64, H = 13, GAP = 1, GOLD = 0xF2C43A;

	record Mate(String name, int rgb, float hp, float max, int ult, int flags) {
	}

	private static List<Mate> mates = List.of();
	private static long lastPacket;
	/** The health each frame shows, eased toward the real value (by name), and a fading "just lost" part. */
	private static final Map<String, float[]> SHOWN_HP = new HashMap<>();

	/** Whether {@code name} is in your party (5.85.0: never a red-crosshair target). */
	public static boolean isMate(String name) {
		for (Mate m : mates) if (m.name().equals(name)) return true;
		return false;
	}

	public static void onPacket(int value, String text) {
		if (value <= 0 || text.isEmpty()) {
			mates = List.of();
			return;
		}
		List<Mate> list = new ArrayList<>();
		for (String entry : text.split("\u001E")) {
			String[] f = entry.split("\u001F", -1);
			if (f.length < 6) continue;
			try {
				list.add(new Mate(f[0], Integer.parseInt(f[1], 16), Integer.parseInt(f[2]) / 10f, Math.max(0.1f, Integer.parseInt(f[3]) / 10f),
						Integer.parseInt(f[4]), Integer.parseInt(f[5])));
			} catch (NumberFormatException e) {
				// a bad entry: skip it
			}
		}
		mates = list;
		lastPacket = System.currentTimeMillis();
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAboveAll(ResourceLocation.fromNamespaceAndPath("aurapoints", "party_frames"), PartyFrames::render);
	}

	private static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		List<Mate> list = mates;
		if (list.isEmpty() || mc.player == null || mc.options.hideGui || !AuraClientConfig.PARTY_HUD.get()) return;
		long now = System.currentTimeMillis();
		if (now - lastPacket > 3000) {
			mates = List.of();
			SHOWN_HP.clear();
			return;
		}
		float scale = HudLayout.scale();
		int total = list.size() * H + (list.size() - 1) * GAP;
		float top = g.guiHeight() / 2f - total * scale / 2f;
		g.pose().pushPose();
		g.pose().translate(leftOfBars(g.guiWidth(), g.guiHeight(), top, top + total * scale), top, 0);
		g.pose().scale(scale, scale, 1);
		for (int i = 0; i < list.size(); i++) frame(g, mc.font, list.get(i), 0, i * (H + GAP), now);
		g.pose().popPose();
	}

	/**
	 * The frames' x: 4, or right of a bar standing at the left edge that they would cover (the Mage mana bar while it
	 * shows, the charge bar wherever it is placed, even between charges so the frames don't jump), offsets and scale included.
	 */
	static float leftOfBars(int guiW, int guiH, float top, float bottom) {
		float x = 4;
		if (ClientAuraState.aura == com.toast.aurapoints.ability.AuraType.MAGE && ClientAuraState.mana >= 0
				&& AuraClientConfig.MANA_BAR.get() != AuraClientConfig.ManaBarPlace.OFF) {
			float[] at = HudLayout.mana(guiW, guiH);
			int[] size = HudLayout.manaSize();
			float s = HudLayout.manaScale();
			// its number sits above and below the well, a little wider than it
			x = clear(x, at[0] - 6, at[1] - 10 * s, at[0] + size[0] * s + 6, at[1] + (size[1] + 10) * s, top, bottom);
		}
		if (com.toast.aurapoints.client.IronHud.on()) {
			int room = com.toast.aurapoints.client.IronHud.room();
			float[] at = HudLayout.shards(guiW, guiH, room);
			int[] size = HudLayout.shardSize(room);
			float s = HudLayout.shardScale();
			x = clear(x, at[0] - 2, at[1] - 2, at[0] + size[0] * s + 2, at[1] + size[1] * s + 2, top, bottom);
		}
		if (AuraClientConfig.CHARGE_BAR.get() != AuraClientConfig.BarPlace.CROSSHAIR) {
			int[] at = HudLayout.bar(guiW, guiH);
			float s = HudLayout.chargeScale();
			// frame, icon above and text below
			x = clear(x, at[0] - 3, at[1] - 14 * s, at[0] + (HudLayout.BAR_W + 3) * s, at[1] + (HudLayout.BAR_H + 14) * s, top, bottom);
		}
		return x;
	}

	/** x moved right of the box (x0,y0)-(x1,y1) if the frames (x .. x + W*scale, top .. bottom) would overlap it. */
	private static float clear(float x, float x0, float y0, float x1, float y1, float top, float bottom) {
		float w = W * HudLayout.scale();
		boolean overlap = x < x1 && x + w > x0 && top < y1 && bottom > y0;
		return overlap ? Math.max(x, x1 + 3) : x;
	}

	private static void frame(GuiGraphics g, Font font, Mate m, int x, int y, long now) {
		boolean away = (m.flags & 1) != 0, down = (m.flags & 2) != 0;
		float a = away ? 0.55f : 1f;
		CleanHud.round(g, x, y, W, H, HudColors.argb(0.58f * a, 0x0A0A14));
		// the aura stripe
		g.fill(x + 2, y + 2, x + 3, y + H - 2, HudColors.argb(a, down ? 0x707078 : m.rgb));
		// the name, 0.75 size, cut to fit
		String name = m.name;
		int room = (int) ((W - 14) / 0.75f);
		if (font.width(name) > room) name = font.plainSubstrByWidth(name, room - font.width("…")) + "…";
		g.pose().pushPose();
		g.pose().translate(x + 5, y + 2, 0);
		g.pose().scale(0.75f, 0.75f, 1);
		g.drawString(font, name, 0, 0, HudColors.argb(a, down ? 0x9A9AA2 : 0xEDEDF5), true);
		g.pose().popPose();
		// health: eased, with the part just lost fading in white
		float frac = down ? 0f : Mth.clamp(m.hp / m.max, 0f, 1f);
		float[] shown = SHOWN_HP.computeIfAbsent(m.name, k -> new float[]{frac, frac});
		shown[0] += (frac - shown[0]) * 0.25f;
		shown[1] = frac >= shown[1] ? frac : Math.max(frac, shown[1] - 0.006f);
		int bx = x + 5, by = y + H - 3, bw = W - 14;
		g.fill(bx, by, bx + bw, by + 2, HudColors.argb(0.35f * a, 0xFFFFFF));
		int lost = Math.round(bw * shown[1]), cur = Math.round(bw * shown[0]);
		if (lost > cur) g.fill(bx + cur, by, bx + lost, by + 2, HudColors.argb(0.8f * a, 0xFFFFFF));
		int hpRgb = HudColors.mix(0xE04848, 0x6CD96C, Mth.clamp((frac - 0.25f) / 0.5f, 0f, 1f));
		if (cur > 0) g.fill(bx, by, bx + cur, by + 2, HudColors.argb(a, hpRgb));
		// the Ultimate dot
		int cx = x + W - 5, cy = y + H / 2;
		boolean calm = CleanHud.calm();
		switch (m.ult) {
			case 1 -> {
				dot(g, cx, cy, HudColors.argb(0.6f * a, 0xFFFFFF));
				g.fill(cx, cy, cx + 1, cy + 1, HudColors.argb(0.9f * a, 0x0A0A14));
			}
			case 2 -> dot(g, cx, cy, HudColors.argb(a * (calm ? 1f : 0.75f + 0.25f * Mth.sin(now / 250f)), GOLD));
			case 3 -> {
				dot(g, cx, cy, HudColors.argb(a, HudColors.mix(GOLD, 0xFFFFFF, 0.4f)));
				if (!calm) {
					float t = (now % 900) / 900f;
					CleanHud.ring(g, cx + 0.5f, cy + 0.5f, 2 + 2.5f * t, HudColors.argb((1 - t) * a, GOLD));
				}
			}
			default -> {
			}
		}
	}

	/** A 3x3 round dot (a plus with a full middle row) centred on (cx, cy). */
	private static void dot(GuiGraphics g, int cx, int cy, int color) {
		g.fill(cx, cy - 1, cx + 1, cy + 2, color);
		g.fill(cx - 1, cy, cx + 2, cy + 1, color);
	}
}
