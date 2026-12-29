package com.toast.aurapoints.client;

import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.config.AuraClientConfig.ImpactColor;
import com.toast.aurapoints.config.AuraClientConfig.ImpactFrames;
import com.toast.aurapoints.network.ClientAuraState;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterClientCommandsEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * CLIENT ONLY (6.2, Toast: "an option in the client to customize that color, or just a monochrome toggle"). The impact
 * frames ({@link ImpactFrame}): full, soft or off; the aura's colour, black and white, or one picked here (square, hue
 * bar, hex, the shared last five colours); and Try it, which plays one behind the menu. Opened with /impactcolor or from
 * the config screen ({@link ConfigPickers}).
 */
public class ImpactColorScreen extends Screen {

	private static final int PW = 170, SQ_H = 96, HUE_H = 10, PREVIEW_H = 44;
	/** Milliseconds the menu is out of the way for a try. */
	private static final int TRY = 900;

	private static boolean openNextTick = false;
	private final Screen parent;
	private float hue, sat, val;
	private EditBox hexBox;
	private boolean settingHex = false;
	private int dragging = 0; // 1 = square, 2 = hue bar
	private int px, py, rx;
	private long tryUntil = 0;

	public ImpactColorScreen(Screen parent) {
		super(Component.literal("Impact frames"));
		this.parent = parent;
		loadHsv(AuraClientConfig.impactFrameRgb());
	}

	@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
	public static final class Events {
		private Events() {
		}

		@SubscribeEvent
		public static void onCommands(RegisterClientCommandsEvent event) {
			event.getDispatcher().register(net.minecraft.commands.Commands.literal("impactcolor").executes(ctx -> {
				openNextTick = true;
				return 1;
			}));
		}

		@SubscribeEvent
		public static void onTick(ClientTickEvent.Post event) {
			Minecraft mc = Minecraft.getInstance();
			if (openNextTick && mc.player != null && (mc.screen == null || mc.screen instanceof ChatScreen)) {
				openNextTick = false;
				mc.setScreen(new ImpactColorScreen(null));
			}
		}
	}

	private void loadHsv(int rgb) {
		float[] h = java.awt.Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null);
		// a grey has no hue of its own: the bar stays where it was
		if (h[1] > 0) hue = h[0];
		sat = h[1];
		val = h[2];
	}

	private int rgb() {
		return Mth.hsvToRgb(hue, sat, val) & 0xFFFFFF;
	}

	/** Picking a colour also switches to it. */
	private void apply(int rgb) {
		AuraClientConfig.IMPACT_FRAME_RGB.set(AuraClientConfig.hex(rgb));
		AuraClientConfig.IMPACT_FRAME_COLOR.set(ImpactColor.CUSTOM);
		if (colour != null) colour.setMessage(colourText());
		settingHex = true;
		if (hexBox != null) hexBox.setValue(String.format("%06X", rgb));
		settingHex = false;
	}

	private void commit() {
		if (AuraClientConfig.IMPACT_FRAME_COLOR.get() == ImpactColor.CUSTOM) AuraClientConfig.pushLightHistory(AuraClientConfig.impactFrameRgb());
	}

	private static int own() {
		return HudColors.of(ClientAuraState.aura);
	}

	private static Component strengthText() {
		return Component.literal("Impact frames: " + switch (AuraClientConfig.IMPACT_FRAMES.get()) {
			case OFF -> "OFF";
			case SOFT -> "Soft";
			case FULL -> "Full";
		});
	}

	private static Component colourText() {
		return Component.literal("Colour: " + switch (AuraClientConfig.IMPACT_FRAME_COLOR.get()) {
			case AURA -> "Your aura's";
			case MONOCHROME -> "Black and white";
			case CUSTOM -> "Your own";
		});
	}

	/** Why a try would show nothing, or null. */
	private static String silent() {
		if (AuraClientConfig.IMPACT_FRAMES.get() == ImpactFrames.OFF) return "Off: you will not see any";
		if (AuraClientConfig.calm()) return "Reduced motion keeps them off";
		if (AuraClientConfig.FLASH_INTENSITY.get() <= 0) return "Flash intensity 0 keeps them off";
		return null;
	}

	private Button colour, attempt;

	@Override
	protected void init() {
		int top = Math.max(26, height / 2 - 90);
		px = width / 2 - PW - 10;
		py = top;
		rx = width / 2 + 10;

		int hy = py + SQ_H + HUE_H + 12;
		hexBox = new EditBox(font, px + 12, hy, PW - 12, 20, Component.literal("hex"));
		hexBox.setMaxLength(6);
		hexBox.setFilter(t -> t.matches("[0-9a-fA-F]*"));
		hexBox.setValue(String.format("%06X", AuraClientConfig.impactFrameRgb()));
		hexBox.setResponder(t -> {
			if (settingHex || t.length() != 6) return;
			int c = Integer.parseInt(t, 16);
			loadHsv(c);
			apply(c);
		});
		addRenderableWidget(hexBox);
		List<Integer> hist = AuraClientConfig.lightHistory();
		for (int i = 0; i < Math.min(5, hist.size()); i++) {
			int c = hist.get(i);
			Button sw = Button.builder(Component.empty(), b -> {
				loadHsv(c);
				apply(c);
			}).bounds(px + i * 35, hy + 26, 30, 18).build();
			sw.setTooltip(Tooltip.create(Component.literal(AuraClientConfig.hex(c))));
			addRenderableWidget(sw);
		}

		int ry = top;
		addRenderableWidget(Button.builder(strengthText(), b -> {
			AuraClientConfig.IMPACT_FRAMES.set(switch (AuraClientConfig.IMPACT_FRAMES.get()) {
				case FULL -> ImpactFrames.SOFT;
				case SOFT -> ImpactFrames.OFF;
				case OFF -> ImpactFrames.FULL;
			});
			b.setMessage(strengthText());
			attempt.active = silent() == null;
		}).bounds(rx, ry, PW, 20).build());
		ry += 24;
		colour = addRenderableWidget(Button.builder(colourText(), b -> {
			ImpactColor[] all = ImpactColor.values();
			AuraClientConfig.IMPACT_FRAME_COLOR.set(all[(AuraClientConfig.IMPACT_FRAME_COLOR.get().ordinal() + 1) % all.length]);
			b.setMessage(colourText());
		}).bounds(rx, ry, PW, 20).build());
		ry += 24 + PREVIEW_H + 16;
		attempt = addRenderableWidget(Button.builder(Component.literal("Try it"), b -> {
			tryUntil = System.currentTimeMillis() + TRY;
			var p = minecraft.player;
			ImpactFrame.show(p == null ? null : p.getEyePosition().add(p.getLookAngle().scale(6)), own(), 250, true);
		}).bounds(rx, ry, PW, 20).build());
		attempt.active = silent() == null && minecraft.level != null;
		ry += 24;
		addRenderableWidget(Button.builder(Component.literal("Reset"), b -> {
			AuraClientConfig.IMPACT_FRAMES.set(ImpactFrames.FULL);
			AuraClientConfig.IMPACT_FRAME_RGB.set(AuraClientConfig.DEFAULT_IMPACT_FRAME_RGB);
			AuraClientConfig.IMPACT_FRAME_COLOR.set(ImpactColor.AURA);
			loadHsv(AuraClientConfig.impactFrameRgb());
			rebuildWidgets();
		}).bounds(rx, ry, PW / 2 - 2, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(rx + PW / 2 + 2, ry, PW / 2 - 2, 20).build());
	}

	private boolean trying() {
		return System.currentTimeMillis() < tryUntil;
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
		if (trying()) return;
		super.render(g, mouseX, mouseY, partial);
		g.drawCenteredString(font, title, width / 2, py - 14, 0xFFFFFF);
		for (int i = 0; i < PW; i++) {
			float s = i / (float) (PW - 1);
			g.fillGradient(px + i, py, px + i + 1, py + SQ_H, 0xFF000000 | Mth.hsvToRgb(hue, s, 1f), 0xFF000000);
		}
		g.renderOutline(px - 1, py - 1, PW + 2, SQ_H + 2, 0xFF000000);
		int mx = px + Math.round(sat * (PW - 1)), my = py + Math.round((1f - val) * (SQ_H - 1));
		g.renderOutline(mx - 3, my - 3, 7, 7, 0xFF000000);
		g.renderOutline(mx - 2, my - 2, 5, 5, 0xFFFFFFFF);
		int hy = py + SQ_H + 4;
		for (int i = 0; i < PW; i++) g.fill(px + i, hy, px + i + 1, hy + HUE_H, 0xFF000000 | Mth.hsvToRgb(i / (float) PW, 1f, 1f));
		g.renderOutline(px - 1, hy - 1, PW + 2, HUE_H + 2, 0xFF000000);
		int hx = px + Math.round(hue * (PW - 1));
		g.fill(hx - 1, hy - 2, hx + 2, hy + HUE_H + 2, 0xFFFFFFFF);
		g.renderOutline(hx - 2, hy - 3, 5, HUE_H + 6, 0xFF000000);
		g.drawString(font, "#", px + 3, py + SQ_H + HUE_H + 18, 0xE0E0E0, false);
		int sy = py + SQ_H + HUE_H + 12 + 26;
		List<Integer> hist = AuraClientConfig.lightHistory();
		for (int i = 0; i < Math.min(5, hist.size()); i++) g.fill(px + i * 35 + 2, sy + 2, px + i * 35 + 28, sy + 16, 0xFF000000 | hist.get(i));

		// the two pictures, one after the other: black figure on white, then the colour on black
		int top = py + 50, half = PW / 2 - 1;
		int tint = 0xFF000000 | AuraClientConfig.impactTint(own());
		picture(g, rx, top, half, 0xFFFFFFFF, 0xFF000000);
		picture(g, rx + half + 2, top, half, 0xFF000000, tint);
		String why = silent();
		g.drawString(font, why == null ? "First this, then that" : why, rx, top + PREVIEW_H + 3, why == null ? 0xA0A0A0 : 0xFFC857, false);
	}

	/** A figure on the ground, with lines from the edge towards it. */
	private static void picture(GuiGraphics g, int x, int y, int w, int back, int ink) {
		g.fill(x, y, x + w, y + PREVIEW_H, back);
		int cx = x + w / 2, ground = y + PREVIEW_H - 8;
		g.fill(x, ground, x + w, y + PREVIEW_H, ink);
		g.fill(cx - 3, ground - 24, cx + 3, ground - 18, ink);
		g.fill(cx - 4, ground - 17, cx + 4, ground - 7, ink);
		g.fill(cx - 4, ground - 7, cx - 1, ground, ink);
		g.fill(cx + 1, ground - 7, cx + 4, ground, ink);
		for (int i = 0; i < 5; i++) {
			int ly = y + 4 + i * 7, len = 12 + i * 5 % 9;
			g.fill(x, ly, x + len, ly + 1, ink);
			g.fill(x + w - len, ly + 2, x + w, ly + 3, ink);
		}
	}

	private void dragTo(double mx, double my) {
		if (dragging == 1) {
			sat = Mth.clamp((float) (mx - px) / (PW - 1), 0f, 1f);
			val = 1f - Mth.clamp((float) (my - py) / (SQ_H - 1), 0f, 1f);
		} else if (dragging == 2) {
			hue = Mth.clamp((float) (mx - px) / (PW - 1), 0f, 0.9999f);
		} else return;
		apply(rgb());
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (trying()) return true;
		if (button == 0 && mx >= px && mx < px + PW) {
			int hy = py + SQ_H + 4;
			if (my >= py && my < py + SQ_H) dragging = 1;
			else if (my >= hy && my < hy + HUE_H) dragging = 2;
			if (dragging != 0) {
				dragTo(mx, my);
				return true;
			}
		}
		return super.mouseClicked(mx, my, button);
	}

	@Override
	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		if (dragging == 0) return super.mouseDragged(mx, my, button, dx, dy);
		dragTo(mx, my);
		return true;
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		if (dragging == 0) return super.mouseReleased(mx, my, button);
		dragging = 0;
		return true;
	}

	@Override
	public void onClose() {
		commit();
		AuraClientConfig.SPEC.save();
		minecraft.setScreen(parent);
	}
}
