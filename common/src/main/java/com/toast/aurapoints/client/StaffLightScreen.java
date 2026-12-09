package com.toast.aurapoints.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterClientCommandsEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterKeyMappingsEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.util.List;
import java.util.function.IntConsumer;

/**
 * CLIENT ONLY (5.74.9, picker 5.74.12). The staff's light: a colour picker (saturation/brightness square, hue bar, hex box,
 * eyedropper that samples the world, last five colours), the brightness under shader packs and the level of the normal
 * light without shaders, for the Apprentice Staff and the Healer Staff. Opened with /stafflight, the "Staff light" key
 * (unbound at first) or the link in the one-time shaders warning. Writes the client config as you drag.
 */
public class StaffLightScreen extends Screen {

	public static final KeyMapping OPEN = com.toast.aurapoints.shim.ClientPlatform.get().inGameKey("key.aurapoints.staff_light",
			InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.aurapoints");

	private static boolean openNextTick = false;

	private static final int PW = 170, SQ_H = 96, HUE_H = 10;

	/** Which staff's colour is edited: Mage.staffLook (0 Apprentice, 2 Healer, 3 Chronomancer, 4 Warden). */
	private int look = 0;
	private final Screen parent;
	/** The picker's own state (kept apart from the rgb so a grey does not lose its hue while you drag). */
	private float hue, sat, val;
	private EditBox hexBox;
	private boolean settingHex = false;
	private boolean pickMode = false;
	private int dragging = 0; // 1 = square, 2 = hue bar
	private int px, py; // top-left of the picker

	public StaffLightScreen(Screen parent) {
		this(parent, 0);
	}

	/** Starts on a staff look (0 Apprentice, 2 Healer, 3 Chronomancer, 4 Warden): the Aura Book opens it on your own. */
	public StaffLightScreen(Screen parent, int look) {
		super(Component.literal("Staff light"));
		this.parent = parent;
		this.look = look >= 2 && look <= 5 ? look : 0;
		loadHsv(AuraClientConfig.staffRgb(this.look));
	}

	/** The look the next opening starts on (the Aura Book's button); the key and /stafflight start on the Apprentice. */
	private static int openLook = 0;

	/** Opens the screen on the next tick with no screen up, on this staff look (the Aura Book's Staff light button). */
	public static void requestOpen(int look) {
		openLook = look;
		openNextTick = true;
	}

	@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
	public static final class Events {
		private Events() {
		}

		@SubscribeEvent
		public static void onKeys(RegisterKeyMappingsEvent event) {
			event.register(OPEN);
		}

		@SubscribeEvent
		public static void onCommands(RegisterClientCommandsEvent event) {
			event.getDispatcher().register(net.minecraft.commands.Commands.literal("stafflight").executes(ctx -> {
				openNextTick = true;
				return 1;
			}));
		}

		@SubscribeEvent
		public static void onTick(ClientTickEvent.Post event) {
			Minecraft mc = Minecraft.getInstance();
			while (OPEN.consumeClick()) {
				openNextTick = true;
				openLook = 0;
			}
			if (openNextTick && mc.player != null && (mc.screen == null || mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen)) {
				openNextTick = false;
				mc.setScreen(new StaffLightScreen(null, openLook));
				openLook = 0;
			}
		}
	}

	/** A whole-number slider writing straight through to a setting. */
	private static final class IntSlider extends AbstractSliderButton {
		private final int min, max;
		private final String label;
		private final IntConsumer onChange;
		private final java.util.function.IntFunction<String> text;

		IntSlider(int x, int y, int w, String label, int min, int max, int now, java.util.function.IntFunction<String> text, IntConsumer onChange) {
			super(x, y, w, 20, Component.empty(), (double) (now - min) / (max - min));
			this.min = min;
			this.max = max;
			this.label = label;
			this.text = text;
			this.onChange = onChange;
			updateMessage();
		}

		int current() {
			return Mth.clamp(min + (int) Math.round(value * (max - min)), min, max);
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.literal(label + ": " + text.apply(current())));
		}

		@Override
		protected void applyValue() {
			onChange.accept(current());
		}
	}

	// ---- colour maths

	private void loadHsv(int rgb) {
		float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
		float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
		val = max;
		sat = max <= 0 ? 0 : d / max;
		if (d > 1e-5f) {
			float h = max == r ? ((g - b) / d) % 6 : max == g ? (b - r) / d + 2 : (r - g) / d + 4;
			hue = ((h / 6f) % 1f + 1f) % 1f;
		} else if (sat == 0) {
			hue = Math.min(hue, 0.9999f); // keep the hue the bar had
		}
	}

	private int rgb() {
		return Mth.hsvToRgb(hue, sat, val) & 0xFFFFFF;
	}

	private void apply(int rgb) {
		AuraClientConfig.staffRgbValue(look).set(AuraClientConfig.hex(rgb));
		if (hexBox != null) {
			settingHex = true;
			hexBox.setValue(String.format("%06X", rgb));
			settingHex = false;
		}
	}

	private void commit() {
		AuraClientConfig.pushLightHistory(rgb());
	}

	// ---- layout

	@Override
	protected void init() {
		int top = Math.max(26, height / 2 - 100);
		int left = width / 2 - PW - 10;
		px = left;
		py = top;
		int rx = width / 2 + 10;
		loadHsv(AuraClientConfig.staffRgb(look));

		// hex box + eyedropper under the picker
		int hy = py + SQ_H + HUE_H + 12;
		hexBox = new EditBox(font, px + 12, hy, PW - 12 - 26, 20, Component.literal("hex"));
		hexBox.setMaxLength(6);
		hexBox.setFilter(t -> t.matches("[0-9a-fA-F]*"));
		hexBox.setValue(String.format("%06X", AuraClientConfig.staffRgb(look)));
		hexBox.setResponder(t -> {
			if (settingHex || t.length() != 6) return;
			int c = Integer.parseInt(t, 16);
			loadHsv(c);
			apply(c);
		});
		addRenderableWidget(hexBox);
		Button dropper = Button.builder(Component.literal("◉"), b -> pickMode = true).bounds(px + PW - 22, hy, 22, 20).build();
		dropper.setTooltip(Tooltip.create(Component.literal("Eyedropper: click anywhere in the world to take that colour (Esc cancels).")));
		addRenderableWidget(dropper);

		// history
		int sy = hy + 26;
		List<Integer> hist = AuraClientConfig.lightHistory();
		for (int i = 0; i < 5; i++) {
			if (i >= hist.size()) break;
			int c = hist.get(i);
			Button sw = Button.builder(Component.empty(), b -> {
				loadHsv(c);
				apply(c);
				commit();
			}).bounds(px + i * 35, sy, 30, 18).build();
			sw.setTooltip(Tooltip.create(Component.literal(AuraClientConfig.hex(c))));
			addRenderableWidget(sw);
		}

		// right column
		int ry = top;
		addRenderableWidget(Button.builder(Component.literal("Staff: " + (look == 2 ? "Healer" : look == 3 ? "Chronomancer" : look == 4 ? "Warden" : look == 5 ? "Black Mage" : "Apprentice")), b -> {
			commit();
			look = look == 0 ? 2 : look == 2 ? 3 : look == 3 ? 4 : look == 4 ? 5 : 0;
			rebuildWidgets();
		}).bounds(rx, ry, PW, 20).build());
		ry += 30;
		addRenderableWidget(new IntSlider(rx, ry, PW, "Shader brightness", 1, 15, AuraClientConfig.SHADER_STAFF_BRIGHTNESS.get(), String::valueOf,
				v -> AuraClientConfig.SHADER_STAFF_BRIGHTNESS.set(v)));
		ry += 24;
		addRenderableWidget(new IntSlider(rx, ry, PW, "No shaders", -1, 15, AuraClientConfig.STAFF_BLOCK_LIGHT.get(),
				v -> v < 0 ? "default" : v == 0 ? "off" : String.valueOf(v), v -> AuraClientConfig.STAFF_BLOCK_LIGHT.set(v)));
		ry += 62;
		addRenderableWidget(Button.builder(Component.literal("Reset this staff"), b -> {
			int c = Integer.parseInt(AuraClientConfig.defaultStaffRgb(look).substring(1), 16);
			loadHsv(c);
			apply(c);
			AuraClientConfig.SHADER_STAFF_BRIGHTNESS.set(14);
			AuraClientConfig.STAFF_BLOCK_LIGHT.set(-1);
			rebuildWidgets();
		}).bounds(rx, ry, PW / 2 - 2, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(rx + PW / 2 + 2, ry, PW / 2 - 2, 20).build());
	}

	// ---- drawing

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
		if (pickMode) { // draw nothing: the world behind must be clean to be sampled
			String hint = "Click a colour in the world  (Esc cancels)";
			g.drawCenteredString(font, hint, width / 2, 6, 0xFFFFFF);
			return;
		}
		// Screen.render draws the (blurred) background itself, first; everything of ours goes on top of it afterwards,
		// or the second background pass would blur the picker (Blur+ and the vanilla menu blur alike)
		super.render(g, mouseX, mouseY, partial);
		g.drawCenteredString(font, title, width / 2, py - 14, 0xFFFFFF);
		// saturation / value square: one vertical gradient per column
		int base = Mth.hsvToRgb(hue, 1f, 1f) & 0xFFFFFF;
		for (int i = 0; i < PW; i++) {
			float s = i / (float) (PW - 1);
			int topC = 0xFF000000 | Mth.hsvToRgb(hue, s, 1f), botC = 0xFF000000;
			g.fillGradient(px + i, py, px + i + 1, py + SQ_H, topC, botC);
		}
		g.renderOutline(px - 1, py - 1, PW + 2, SQ_H + 2, 0xFF000000);
		int mx = px + Math.round(sat * (PW - 1)), my = py + Math.round((1f - val) * (SQ_H - 1));
		g.renderOutline(mx - 3, my - 3, 7, 7, 0xFF000000);
		g.renderOutline(mx - 2, my - 2, 5, 5, 0xFFFFFFFF);
		// hue bar
		int hy = py + SQ_H + 4;
		for (int i = 0; i < PW; i++) g.fill(px + i, hy, px + i + 1, hy + HUE_H, 0xFF000000 | Mth.hsvToRgb(i / (float) PW, 1f, 1f));
		g.renderOutline(px - 1, hy - 1, PW + 2, HUE_H + 2, 0xFF000000);
		int hx = px + Math.round(hue * (PW - 1));
		g.fill(hx - 1, hy - 2, hx + 2, hy + HUE_H + 2, 0xFFFFFFFF);
		g.renderOutline(hx - 2, hy - 3, 5, HUE_H + 6, 0xFF000000);
		// "#" before the hex box
		g.drawString(font, "#", px + 3, py + SQ_H + HUE_H + 18, 0xE0E0E0, false);
		// history swatch colours go on top of their buttons
		int sy = py + SQ_H + HUE_H + 12 + 26;
		List<Integer> hist = AuraClientConfig.lightHistory();
		for (int i = 0; i < Math.min(5, hist.size()); i++) g.fill(px + i * 35 + 2, sy + 2, px + i * 35 + 28, sy + 16, 0xFF000000 | hist.get(i));
		// the right column: what you get
		int rx = width / 2 + 10, ry = py + 30 + 24 * 2 + 8;
		g.fill(rx, ry, rx + 26, ry + 22, 0xFF000000 | rgb());
		g.renderOutline(rx - 1, ry - 1, 28, 24, 0xFFFFFFFF);
		g.drawString(font, "Photon-style packs: " + StaffLightColors.nearest(rgb()).name(), rx + 32, ry + 7, 0xE0E0E0, false);
		// the warning
		List<FormattedCharSequence> lines = font.split(Component.literal("Your shader pack has to support this: Photon-style packs snap to the nearest of their fixed light colours, other packs may show another colour or none.")
				.withStyle(ChatFormatting.YELLOW), width - 24);
		int wy = py + SQ_H + HUE_H + 12 + 26 + 26;
		for (int i = 0; i < lines.size(); i++) g.drawCenteredString(font, lines.get(i), width / 2, wy + i * 10, 0xFFFFFF);
	}

	// ---- input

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
		if (pickMode) {
			if (button == 0) pickFromWorld();
			return true;
		}
		if (button == 0) {
			int hy = py + SQ_H + 4;
			if (mx >= px && mx < px + PW && my >= py && my < py + SQ_H) dragging = 1;
			else if (mx >= px && mx < px + PW && my >= hy && my < hy + HUE_H) dragging = 2;
			if (dragging != 0) {
				dragTo(mx, my);
				return true;
			}
		}
		return super.mouseClicked(mx, my, button);
	}

	@Override
	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		if (dragging != 0) {
			dragTo(mx, my);
			return true;
		}
		return super.mouseDragged(mx, my, button, dx, dy);
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		if (dragging != 0) {
			dragging = 0;
			commit();
			return true;
		}
		return super.mouseReleased(mx, my, button);
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (pickMode && key == 256) { // Esc: back to the picker
			pickMode = false;
			return true;
		}
		return super.keyPressed(key, scan, mods);
	}

	/** Reads the colour under the mouse from the last frame (the picker was not drawn in pick mode, so it is the world). */
	@SuppressWarnings("deprecation")
	private void pickFromWorld() {
		Minecraft mc = Minecraft.getInstance();
		try (com.mojang.blaze3d.platform.NativeImage img = net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
			int x = Mth.clamp((int) (mc.mouseHandler.xpos() * img.getWidth() / Math.max(1, mc.getWindow().getScreenWidth())), 0, img.getWidth() - 1);
			int y = Mth.clamp((int) (mc.mouseHandler.ypos() * img.getHeight() / Math.max(1, mc.getWindow().getScreenHeight())), 0, img.getHeight() - 1);
			int abgr = img.getPixelRGBA(x, y);
			int c = ((abgr & 255) << 16) | (abgr & 0xFF00) | ((abgr >> 16) & 255);
			loadHsv(c);
			apply(c);
			commit();
		} catch (RuntimeException ignored) {
		}
		pickMode = false;
		rebuildWidgets();
	}

	@Override
	public void onClose() {
		commit();
		AuraClientConfig.SPEC.save();
		minecraft.setScreen(parent);
	}
}
