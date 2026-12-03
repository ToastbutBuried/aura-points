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
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.util.List;
import java.util.function.IntConsumer;

/**
 * CLIENT ONLY (5.74.9). The staff's light: colour (R, G, B), brightness under shader packs, and the level of the normal
 * light without shaders, for the Apprentice Staff and the Healer Staff. Opened with /stafflight, the "Staff light" key
 * (unbound at first) or the link in the one-time shaders warning. Writes the client config as you drag.
 */
public class StaffLightScreen extends Screen {

	public static final KeyMapping OPEN = com.toast.aurapoints.shim.ClientPlatform.get().inGameKey("key.aurapoints.staff_light",
			InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.aurapoints");

	private static boolean openNextTick = false;

	private boolean healer = false;
	private final Screen parent;

	public StaffLightScreen(Screen parent) {
		super(Component.literal("Staff light"));
		this.parent = parent;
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
			while (OPEN.consumeClick()) openNextTick = true;
			if (openNextTick && mc.player != null && (mc.screen == null || mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen)) {
				openNextTick = false;
				mc.setScreen(new StaffLightScreen(null));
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

	private int rgb() {
		return AuraClientConfig.staffRgb(healer);
	}

	private void setRgb(int rgb) {
		(healer ? AuraClientConfig.SHADER_HEALER_RGB : AuraClientConfig.SHADER_STAFF_RGB).set(AuraClientConfig.hex(rgb));
	}

	@Override
	protected void init() {
		int w = Math.min(220, width - 20), x = width / 2 - w / 2, y = height / 2 - 110, step = 24;
		addRenderableWidget(Button.builder(Component.literal("Editing: " + (healer ? "Healer Staff" : "Apprentice Staff") + " (click to switch)"), b -> {
			healer = !healer;
			rebuildWidgets();
		}).bounds(x, y, w, 20).build());
		y += step;
		int rgb = rgb();
		addRenderableWidget(new IntSlider(x, y, w, "Red", 0, 255, (rgb >> 16) & 255, String::valueOf, v -> setRgb((v << 16) | (rgb() & 0xFFFF))));
		y += step;
		addRenderableWidget(new IntSlider(x, y, w, "Green", 0, 255, (rgb >> 8) & 255, String::valueOf, v -> setRgb((rgb() & 0xFF00FF) | (v << 8))));
		y += step;
		addRenderableWidget(new IntSlider(x, y, w, "Blue", 0, 255, rgb & 255, String::valueOf, v -> setRgb((rgb() & 0xFFFF00) | v)));
		y += step + 22;
		addRenderableWidget(new IntSlider(x, y, w, "Shader brightness", 1, 15, AuraClientConfig.SHADER_STAFF_BRIGHTNESS.get(), String::valueOf,
				v -> AuraClientConfig.SHADER_STAFF_BRIGHTNESS.set(v)));
		y += step;
		addRenderableWidget(new IntSlider(x, y, w, "Light without shaders", -1, 15, AuraClientConfig.STAFF_BLOCK_LIGHT.get(),
				v -> v < 0 ? "server default" : v == 0 ? "off" : String.valueOf(v), v -> AuraClientConfig.STAFF_BLOCK_LIGHT.set(v)));
		y += step + 4;
		addRenderableWidget(Button.builder(Component.literal("Reset this staff"), b -> {
			setRgb(Integer.parseInt((healer ? AuraClientConfig.DEFAULT_HEALER_RGB : AuraClientConfig.DEFAULT_STAFF_RGB).substring(1), 16));
			AuraClientConfig.SHADER_STAFF_BRIGHTNESS.set(14);
			AuraClientConfig.STAFF_BLOCK_LIGHT.set(-1);
			rebuildWidgets();
		}).bounds(x, y, w / 2 - 2, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x + w / 2 + 2, y, w / 2 - 2, 20).build());
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
		renderBackground(g, mouseX, mouseY, partial);
		super.render(g, mouseX, mouseY, partial);
		int w = Math.min(220, width - 20), x = width / 2 - w / 2, top = height / 2 - 110;
		g.drawCenteredString(font, title, width / 2, top - 16, 0xFFFFFF);
		// swatch + what the shader pack will make of it
		int sy = top + 24 * 4 + 2;
		g.fill(x, sy, x + 18, sy + 16, 0xFF000000 | rgb());
		g.renderOutline(x, sy, 18, 16, 0xFFFFFFFF);
		var preset = StaffLightColors.nearest(rgb());
		g.drawString(font, AuraClientConfig.hex(rgb()) + "  ->  Photon-style packs: " + preset.name(), x + 24, sy + 4, 0xE0E0E0, false);
		// the warning
		List<FormattedCharSequence> lines = font.split(Component.literal("Your shader pack has to support this: Photon-style packs snap to the nearest of their fixed light colours, other packs may show another colour or none.")
				.withStyle(ChatFormatting.YELLOW), Math.min(w + 120, width - 20));
		int wy = top + 24 * 7 + 30;
		for (int i = 0; i < lines.size(); i++) g.drawCenteredString(font, lines.get(i), width / 2, wy + i * 10, 0xFFFFFF);
	}

	@Override
	public void onClose() {
		AuraClientConfig.SPEC.save();
		minecraft.setScreen(parent);
	}
}
