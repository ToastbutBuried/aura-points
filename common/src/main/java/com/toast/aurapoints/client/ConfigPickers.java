package com.toast.aurapoints.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Set;

/**
 * CLIENT ONLY (5.85.2, Toast: "remove these options, I want only the rgb picker"). Options that have their own menu are
 * not shown as raw text rows in the config screens (NeoForge's ConfigurationScreen through its filter, the Fabric
 * ConfigScreen through its loop): the staff light hex codes and their history become ONE row with a button that opens
 * /stafflight, the crosshair colour one that opens /crosshair; the crosshair's mob list is hidden too. The values stay
 * in the config file.
 */
public final class ConfigPickers {

	private ConfigPickers() {
	}

	/** Rows that are not shown at all (their picker row stands for them). */
	private static final Set<String> HIDDEN = Set.of("shaderHealerRgb", "shaderChronoRgb", "shaderWardenRgb", "shaderBlackRgb",
			"staffLightHistory", "aimIgnoredMobs");

	public static boolean hidden(String key) {
		return HIDDEN.contains(key);
	}

	/** Whether this row becomes a button that opens a picker. */
	public static boolean picker(String key) {
		return key.equals("shaderStaffRgb") || key.equals("aimHintRgb");
	}

	public static Component name(String key) {
		return Component.literal(key.equals("aimHintRgb") ? "Crosshair colour, style, filters" : "Staff light colours");
	}

	public static Component tooltip(String key) {
		return Component.literal(key.equals("aimHintRgb")
				? "Colour, strength and style of the crosshair on a target, and what it reacts to (also /crosshair)."
				: "The light colour of every staff under a shader pack, with a colour picker (also /stafflight).");
	}

	/** The button of a picker row; it opens the picker over the screen it was clicked on and comes back to it. */
	public static Button button(String key, int width) {
		Button b = Button.builder(Component.literal("Open colour picker..."), x -> {
			Minecraft mc = Minecraft.getInstance();
			Screen back = mc.screen;
			mc.setScreen(key.equals("aimHintRgb") ? new CrosshairColorScreen(back) : new StaffLightScreen(back));
		}).bounds(0, 0, width, 20).build();
		b.setTooltip(Tooltip.create(tooltip(key)));
		return b;
	}
}
