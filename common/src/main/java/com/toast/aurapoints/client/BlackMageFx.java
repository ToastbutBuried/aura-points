package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.GhostState;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import com.toast.aurapoints.shim.neoforge.client.gui.VanillaGuiLayers;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * CLIENT ONLY. The Black Mage on your screen (FxPacket.BLACK, 5.81.0):
 * <ul>
 * <li>Your Ghost (No-clip held): {@link GhostState#client} is set so mixin/PlayerMixin keeps your collision off on this
 * side too (no pushing yourself out of the wall), with a timeout in case the "off" is lost. A dark, cold rim
 * (option effects.blackGhostScreen).</li>
 * <li>Your Corruption: the mana bar's edge (network/CleanMana.strainEdge) and, past half, violet veins creeping in from
 * the screen edges (option effects.corruptionScreen).</li>
 * <li>A curse: a short flash in its colour.</li>
 * <li>Marked by a Black Mage's Theft: a toast warns that your next ability gets stolen (it goes when the mark ends).</li>
 * </ul>
 * Solid rims only, never half-transparent world overlays (shader packs).
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class BlackMageFx {

	private BlackMageFx() {
	}

	private static final int VOID = 0x12061C, HEX = 0xA35BFF, BILE = 0x9BE84A, BLOOD = 0x8A0F1E;

	/** The ghost ends here at the latest (ms), even if the server's "off" never comes. */
	private static long ghostUntil = 0, ghostFrom = 0, ghostOff = 0;
	private static float corruption = 0f;
	private static long curseAt = 0;
	private static int curseRgb = HEX;

	/** From ScreenFx: value = the Black Mage's entity id, text = see FxPacket.BLACK. */
	public static void onPacket(int id, String text) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.player.getId() != id) return;
		String[] parts = text.split(",");
		long now = System.currentTimeMillis();
		switch (parts[0]) {
			case "ghost" -> {
				boolean on = parts.length > 1 && parts[1].equals("on");
				if (on) {
					int ticks = parts.length > 2 ? parse(parts[2]) : 100;
					if (GhostState.client == null) ghostFrom = now;
					// a little slack over the server's own cap, then the client lets go by itself
					ghostUntil = now + (Math.max(1, ticks) + 40) * 50L;
					GhostState.client = mc.player.getUUID();
				} else {
					if (GhostState.client != null) ghostOff = now;
					GhostState.client = null;
					ghostUntil = 0;
				}
			}
			case "corrupt" -> corruption = Mth.clamp((parts.length > 1 ? parse(parts[1]) : 0) / 1000f, 0f, 1f);
			case "curse" -> {
				curseAt = now;
				curseRgb = switch (parts.length > 1 ? parts[1] : "") {
					case "blood" -> BLOOD;
					case "void" -> 0x3A6CFF;
					case "recoil" -> BILE;
					default -> VOID;
				};
			}
			case "marked" -> {
				int ticks = parts.length > 1 ? parse(parts[1]) : 300;
				String by = parts.length > 2 ? parts[2] : "?";
				var toasts = mc.getToasts();
				MarkToast open = toasts.getToast(MarkToast.class, MarkToast.TOKEN);
				if (open != null) open.reset(by, ticks);
				else toasts.addToast(new MarkToast(by, ticks));
			}
			case "unmarked" -> {
				MarkToast open = mc.getToasts().getToast(MarkToast.class, MarkToast.TOKEN);
				if (open != null) open.end();
			}
			default -> {
			}
		}
	}

	/** "Marked by X / Your next ability gets stolen", with the Theft icon; it leaves when the mark ends. */
	private static final class MarkToast implements net.minecraft.client.gui.components.toasts.Toast {
		static final Object TOKEN = new Object();
		private static final ResourceLocation BACKGROUND = ResourceLocation.withDefaultNamespace("toast/advancement");
		private String by;
		private long lengthMs;
		private long shownAt = -1;
		private boolean ended, restarted;

		MarkToast(String by, int ticks) {
			reset(by, ticks);
		}

		void reset(String by, int ticks) {
			this.by = by;
			this.lengthMs = Math.max(1, ticks) * 50L;
			this.ended = false;
			this.restarted = true;
		}

		void end() {
			ended = true;
		}

		@Override
		public Object getToken() {
			return TOKEN;
		}

		@Override
		public Visibility render(GuiGraphics g, net.minecraft.client.gui.components.toasts.ToastComponent toasts, long time) {
			if (restarted) {
				shownAt = time;
				restarted = false;
			}
			g.blitSprite(BACKGROUND, 0, 0, width(), height());
			g.renderFakeItem(com.toast.aurapoints.item.Icons.ability(com.toast.aurapoints.ability.AuraAbilities.Ability.THEFT), 8, 8);
			var font = toasts.getMinecraft().font;
			String title = font.plainSubstrByWidth("Marked by " + by, width() - 36);
			g.drawString(font, title, 30, 7, 0xFF000000 | HEX, false);
			g.drawString(font, "Next ability gets stolen", 30, 18, 0xFFE6DDF2, false);
			// the time left, as a thin bar along the bottom
			float left = Mth.clamp(1f - (time - shownAt) / (float) lengthMs, 0f, 1f);
			g.fill(3, height() - 3, 3 + Math.round((width() - 6) * left), height() - 2, 0xFF000000 | HEX);
			return ended || time - shownAt >= lengthMs ? Visibility.HIDE : Visibility.SHOW;
		}
	}

	private static int parse(String s) {
		try {
			return Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/** 0..1: your Corruption (for the mana bar's edge). */
	public static float corruption() {
		return corruption;
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			GhostState.client = null;
			corruption = 0f;
			ghostUntil = 0;
			return;
		}
		if (GhostState.client != null && System.currentTimeMillis() > ghostUntil) {
			GhostState.client = null;
			ghostOff = System.currentTimeMillis();
		}
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ResourceLocation.fromNamespaceAndPath("aurapoints", "black_mage"), BlackMageFx::render);
	}

	private static float ghostStrength(long now) {
		if (GhostState.client != null) return Mth.clamp((now - ghostFrom) / 200f, 0f, 1f);
		return Mth.clamp(1f - (now - ghostOff) / 300f, 0f, 1f);
	}

	private static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.options.hideGui) return;
		int w = g.guiWidth(), h = g.guiHeight();
		long now = System.currentTimeMillis();
		float gs = ghostStrength(now);
		if (gs > 0 && AuraClientConfig.BLACK_GHOST_SCREEN.get()) {
			StatusOverlays.edges(g, w, h, VOID, 0.6f * gs, Math.round(h * 0.16f));
			StatusOverlays.edges(g, w, h, HEX, 0.16f * gs, Math.round(h * 0.025f));
		}
		if (!AuraClientConfig.CORRUPTION_SCREEN.get()) return;
		// veins from half full on, thicker and darker towards full; a slow throb near the top unless motion is calm
		if (corruption > 0.5f) {
			float c = (corruption - 0.5f) / 0.5f;
			float throb = AuraClientConfig.calm() ? 1f : 0.8f + 0.2f * Mth.sin(now / 160f);
			StatusOverlays.edges(g, w, h, HEX, 0.28f * c * throb, Math.round(h * (0.03f + 0.06f * c)));
			if (c > 0.8f) StatusOverlays.edges(g, w, h, BILE, 0.15f * (c - 0.8f) / 0.2f * throb, Math.round(h * 0.015f));
		}
		long since = now - curseAt;
		if (curseAt > 0 && since < 700) {
			float f = 1f - since / 700f;
			StatusOverlays.edges(g, w, h, curseRgb, 0.7f * f, Math.round(h * 0.3f * f + 4));
		}
	}
}
