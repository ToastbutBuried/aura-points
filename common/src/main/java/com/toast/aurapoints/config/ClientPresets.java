package com.toast.aurapoints.config;

import com.toast.aurapoints.config.AuraClientConfig.CooldownText;
import com.toast.aurapoints.config.AuraClientConfig.HudStyle;
import com.toast.aurapoints.config.AuraClientConfig.Palette;
import com.toast.aurapoints.config.AuraClientConfig.Shimmer;
import com.toast.aurapoints.shim.neoforge.common.ModConfigSpec;

import java.util.List;

/**
 * One-click client presets (5.68.0, Y9) in /aurahud. A preset first puts every option it manages back to its default,
 * then sets its own, so presets never stack. Places and sizes you dragged in the editor, shader/dragon fixes and the
 * sound volumes are not touched (except the Accessibility preset's bigger panel).
 */
public final class ClientPresets {
	private ClientPresets() {
	}

	public enum Preset {
		MINIMAL("Minimal", "Less on screen: no label, key hints, frame effects or crosshair marks; whole seconds; the panel fades when idle; no damage numbers, style meter, stunt or points popups; no shimmer."),
		DEFAULT("Default", "Everything a preset changes goes back to how the mod ships."),
		CINEMATIC("Cinematic", "All the show: Clean HUD with frame effects, bigger damage numbers, more camera shake, shimmer on you too, full body animations and effects."),
		ACCESSIBILITY("Accessibility", "Calm and clear: reduced motion, no camera shake or zoom punches, faint flashes, high-contrast colours, a bigger panel and numbers that stay longer, no arm tremble.");

		public final String label, tip;

		Preset(String label, String tip) {
			this.label = label;
			this.tip = tip;
		}
	}

	/** Every option some preset sets: all go back to their default first. */
	private static List<ModConfigSpec.ConfigValue<?>> managed() {
		return List.of(AuraClientConfig.HUD_STYLE, AuraClientConfig.HUD_LABEL, AuraClientConfig.HUD_KEYBINDS, AuraClientConfig.HUD_EFFECTS,
				AuraClientConfig.CROSSHAIR_PIPS, AuraClientConfig.COOLDOWN_TEXT, AuraClientConfig.HUD_FADE_IDLE, AuraClientConfig.HUD_SCALE,
				AuraClientConfig.DAMAGE_NUMBERS, AuraClientConfig.DAMAGE_NUMBER_SIZE, AuraClientConfig.DAMAGE_NUMBER_TIME,
				AuraClientConfig.STUNT_POPUPS, AuraClientConfig.STYLE_METER, AuraClientConfig.POINTS_TOAST, AuraClientConfig.TITLE_SIZE, AuraClientConfig.AURA_SHIMMER,
				AuraClientConfig.EFFECT_LEVEL, AuraClientConfig.FULL_BODY, AuraClientConfig.HELD_SHAKE, AuraClientConfig.REDUCED_MOTION,
				AuraClientConfig.CAMERA_SHAKE, AuraClientConfig.FOV_KICK, AuraClientConfig.FLASH_INTENSITY, AuraClientConfig.PALETTE,
				AuraClientConfig.OVERLAY_STRENGTH);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void apply(Preset preset) {
		for (ModConfigSpec.ConfigValue v : managed()) v.set(v.getDefault());
		switch (preset) {
			case MINIMAL -> {
				AuraClientConfig.HUD_STYLE.set(HudStyle.CLEAN);
				AuraClientConfig.HUD_LABEL.set(false);
				AuraClientConfig.HUD_KEYBINDS.set(false);
				AuraClientConfig.HUD_EFFECTS.set(false);
				AuraClientConfig.CROSSHAIR_PIPS.set(false);
				AuraClientConfig.COOLDOWN_TEXT.set(CooldownText.SECONDS);
				AuraClientConfig.HUD_FADE_IDLE.set(4);
				AuraClientConfig.DAMAGE_NUMBERS.set(false);
				AuraClientConfig.STUNT_POPUPS.set(false);
				AuraClientConfig.STYLE_METER.set(false);
				AuraClientConfig.POINTS_TOAST.set(false);
				AuraClientConfig.AURA_SHIMMER.set(Shimmer.OFF);
			}
			case DEFAULT -> {
			}
			case CINEMATIC -> {
				AuraClientConfig.HUD_STYLE.set(HudStyle.CLEAN);
				AuraClientConfig.HUD_EFFECTS.set(true);
				AuraClientConfig.DAMAGE_NUMBER_SIZE.set(1.25);
				AuraClientConfig.CAMERA_SHAKE.set(1.4);
				AuraClientConfig.AURA_SHIMMER.set(Shimmer.ALL);
				AuraClientConfig.EFFECT_LEVEL.set(AuraClientConfig.EffectLevel.FULL);
				AuraClientConfig.FULL_BODY.set(true);
			}
			case ACCESSIBILITY -> {
				AuraClientConfig.REDUCED_MOTION.set(true);
				AuraClientConfig.CAMERA_SHAKE.set(0.0);
				AuraClientConfig.FOV_KICK.set(false);
				AuraClientConfig.FLASH_INTENSITY.set(0.2);
				AuraClientConfig.PALETTE.set(Palette.HIGH_CONTRAST);
				AuraClientConfig.HUD_SCALE.set(1.25);
				AuraClientConfig.DAMAGE_NUMBER_SIZE.set(1.4);
				AuraClientConfig.DAMAGE_NUMBER_TIME.set(1.8);
				AuraClientConfig.TITLE_SIZE.set(1.25);
				AuraClientConfig.HELD_SHAKE.set(false);
				AuraClientConfig.OVERLAY_STRENGTH.set(0.6);
			}
		}
		AuraClientConfig.SPEC.save();
	}
}
