package com.toast.aurapoints.network;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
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
import java.util.List;

/**
 * CLIENT ONLY. The duel watchers' panel (5.85.0, QoL release B; FxPacket.WATCH from arena/Spectate): while you spectate a
 * duel, both fighters at the top of the screen, left and right of the middle - aura stripe, name, health bar, and each
 * ability key's icon, dimmed with the seconds left while it cools down (a Mage shows mana instead). Under the boss bar
 * area so it never covers the duel's titles. Shown with the duelCards option.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class WatchFrames {

	private WatchFrames() {
	}

	private static final int W = 92, H = 26, ICON = 10;

	record Fighter(String name, int rgb, float hp, float max, List<Ability> keys, List<Integer> left, int mana) {
	}

	private static List<Fighter> fighters = List.of();
	private static long lastPacket;
	/** Health shown per side, eased toward the real value. */
	private static final float[] SHOWN = {1f, 1f};

	public static void onPacket(String text) {
		lastPacket = System.currentTimeMillis();
		if (text == null || text.isEmpty()) {
			fighters = List.of();
			return;
		}
		List<Fighter> list = new ArrayList<>();
		for (String entry : text.split("\u001E")) {
			String[] f = entry.split("\\|", -1);
			if (f.length < 6) continue;
			try {
				List<Ability> keys = new ArrayList<>();
				List<Integer> left = new ArrayList<>();
				if (!f[4].isEmpty()) for (String k : f[4].split(",")) {
					String[] kv = k.split(":");
					try {
						keys.add(Ability.valueOf(kv[0]));
						left.add(Integer.parseInt(kv[1]));
					} catch (IllegalArgumentException ignored) {
						// unknown ability: leave it out
					}
				}
				list.add(new Fighter(f[0], Integer.parseInt(f[1], 16), Float.parseFloat(f[2]), Math.max(0.1f, Float.parseFloat(f[3])), keys, left, Integer.parseInt(f[5])));
			} catch (NumberFormatException ignored) {
				// a bad entry: skip it
			}
		}
		fighters = list;
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAboveAll(ResourceLocation.fromNamespaceAndPath("aurapoints", "watch_frames"), WatchFrames::render);
	}

	private static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		List<Fighter> list = fighters;
		if (list.isEmpty() || mc.player == null || mc.options.hideGui || !AuraClientConfig.DUEL_CARDS.get()) return;
		if (System.currentTimeMillis() - lastPacket > 1500) {
			fighters = List.of();
			return;
		}
		float scale = HudLayout.scale();
		// below the boss bars (one bar is ~19 px; the duel uses none, other mods might)
		float top = 4 + 19 * ((com.toast.aurapoints.mixin.BossHealthOverlayAccessor) mc.gui.getBossOverlay()).aurapoints$events().size();
		float mid = g.guiWidth() / 2f;
		for (int i = 0; i < list.size() && i < 2; i++) {
			g.pose().pushPose();
			float x = i == 0 ? mid - 4 - W * scale : mid + 4;
			g.pose().translate(x, top, 0);
			g.pose().scale(scale, scale, 1);
			frame(g, mc, mc.font, list.get(i), i, i == 1);
			g.pose().popPose();
		}
		if (list.size() >= 2) {
			g.pose().pushPose();
			g.pose().translate(mid, top + H * scale / 2f - 4 * scale, 0);
			g.pose().scale(scale, scale, 1);
			g.drawCenteredString(mc.font, "⚔", 0, 0, 0xFFF2C43A);
			g.pose().popPose();
		}
	}

	/** One fighter; {@code right} mirrors the layout so both read from the middle out. */
	private static void frame(GuiGraphics g, Minecraft mc, Font font, Fighter f, int side, boolean right) {
		CleanHud.round(g, 0, 0, W, H, HudColors.argb(0.6f, 0x0A0A14));
		g.fill(right ? W - 3 : 2, 2, right ? W - 2 : 3, H - 2, HudColors.argb(1f, f.rgb()));
		// name, 0.75 size, cut to fit
		String name = f.name();
		int room = (int) ((W - 10) / 0.75f);
		if (font.width(name) > room) name = font.plainSubstrByWidth(name, room - font.width("…")) + "…";
		g.pose().pushPose();
		float nameW = font.width(name) * 0.75f;
		g.pose().translate(right ? W - 5 - nameW : 5, 2, 0);
		g.pose().scale(0.75f, 0.75f, 1);
		g.drawString(font, name, 0, 0, 0xFFEDEDF5, true);
		g.pose().popPose();
		// health, eased; the number on the far side
		float frac = Mth.clamp(f.hp() / f.max(), 0f, 1f);
		SHOWN[side] += (frac - SHOWN[side]) * 0.25f;
		int bx = 5, by = 10, bw = W - 10;
		g.fill(bx, by, bx + bw, by + 2, HudColors.argb(0.35f, 0xFFFFFF));
		int cur = Math.round(bw * SHOWN[side]);
		int hpRgb = HudColors.mix(0xE04848, 0x6CD96C, Mth.clamp((frac - 0.25f) / 0.5f, 0f, 1f));
		if (cur > 0) {
			if (right) g.fill(bx + bw - cur, by, bx + bw, by + 2, HudColors.argb(1f, hpRgb));
			else g.fill(bx, by, bx + cur, by + 2, HudColors.argb(1f, hpRgb));
		}
		// ability keys: icon, dimmed with seconds left while cooling down
		int n = f.keys().size();
		for (int k = 0; k < n; k++) {
			int ix = right ? W - 5 - ICON - k * (ICON + 2) : 5 + k * (ICON + 2), iy = 14;
			g.pose().pushPose();
			g.pose().translate(ix, iy, 0);
			g.pose().scale(ICON / 16f, ICON / 16f, 1);
			g.renderItem(ClientAuraHud.icon(f.keys().get(k)), 0, 0);
			g.pose().popPose();
			int left = f.left().get(k);
			if (left > 0) {
				g.pose().pushPose();
				g.pose().translate(0, 0, 200);
				g.fill(ix, iy, ix + ICON, iy + ICON, HudColors.argb(0.62f, 0x0A0A14));
				String secs = left >= 20 ? String.valueOf((left + 19) / 20) : "·";
				g.pose().translate(ix + ICON / 2f, iy + 2.5f, 0);
				g.pose().scale(0.6f, 0.6f, 1);
				g.drawCenteredString(font, secs, 0, 0, 0xFFEDEDF5);
				g.pose().popPose();
			}
		}
		// Mage: mana instead of cooldowns, a thin blue bar on the inner side of the icons
		if (f.mana() >= 0) {
			int mw = W - 10 - n * (ICON + 2) - 2;
			if (mw > 8) {
				int mx = right ? 5 : W - 5 - mw, my = 18;
				g.fill(mx, my, mx + mw, my + 2, HudColors.argb(0.35f, 0xFFFFFF));
				int fill = Math.round(mw * Mth.clamp(f.mana() / 100f, 0f, 1f));
				if (right) g.fill(mx + mw - fill, my, mx + mw, my + 2, 0xFF5AA8FF);
				else g.fill(mx, my, mx + fill, my + 2, 0xFF5AA8FF);
			}
		}
	}
}
