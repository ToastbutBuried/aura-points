package com.toast.aurapoints.client;

import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.config.AuraClientConfig.EffectLevel;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * CLIENT ONLY. Auto performance (5.76 W6, option effects.autoPerformance): once a second it reads the FPS. Under
 * {@link #LOW_FPS} for {@link #LOW_SECONDS} s in a row the effect level steps down one (Full, Reduced, Minimal);
 * over {@link #HIGH_FPS} for {@link #HIGH_SECONDS} s it steps back up, never above the level the player picked.
 * The step lives in {@link AuraClientConfig#autoDrop}, read through {@link AuraClientConfig#effectLevel()}.
 * A frame limit under 60 lowers both thresholds, so a capped game is not read as a slow one.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class AutoPerformance {

	private AutoPerformance() {
	}

	static final int LOW_FPS = 40, HIGH_FPS = 55, LOW_SECONDS = 3, HIGH_SECONDS = 10;
	/** At most one action-bar note per minute. */
	private static final long NOTE_GAP_MILLIS = 60_000;

	private static int ticks, lowSeconds, highSeconds;
	private static long lastNote = Long.MIN_VALUE / 2;

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (!AuraClientConfig.AUTO_PERFORMANCE.get()) {
			AuraClientConfig.autoDrop = 0;
			lowSeconds = highSeconds = 0;
			return;
		}
		if (mc.player == null || mc.isPaused() || ++ticks % 20 != 0) return;
		int limit = mc.options.framerateLimit().get();
		boolean capped = limit < 60;
		int low = capped ? Math.min(LOW_FPS, limit * 3 / 4) : LOW_FPS;
		int high = capped ? Math.min(HIGH_FPS, limit - 3) : HIGH_FPS;
		step(mc, mc.getFps(), low, high);
	}

	/** One second's reading. */
	static void step(Minecraft mc, int fps, int low, int high) {
		EffectLevel picked = AuraClientConfig.EFFECT_LEVEL.get();
		int room = EffectLevel.values().length - 1 - picked.ordinal();
		AuraClientConfig.autoDrop = Math.min(AuraClientConfig.autoDrop, room); // the picked level changed meanwhile
		if (fps < low) {
			highSeconds = 0;
			if (++lowSeconds >= LOW_SECONDS && AuraClientConfig.autoDrop < room) {
				AuraClientConfig.autoDrop++;
				lowSeconds = 0;
				note(mc, true, low);
			}
		} else if (fps > high) {
			lowSeconds = 0;
			if (++highSeconds >= HIGH_SECONDS && AuraClientConfig.autoDrop > 0) {
				AuraClientConfig.autoDrop--;
				highSeconds = 0;
				note(mc, false, low);
			}
		} else {
			lowSeconds = 0;
			highSeconds = 0;
		}
	}

	private static void note(Minecraft mc, boolean down, int low) {
		long now = System.currentTimeMillis();
		if (mc.player == null || now - lastNote < NOTE_GAP_MILLIS) return;
		lastNote = now;
		Component level = Component.translatable("aurapoints.autoperf.level." + AuraClientConfig.effectLevel().name().toLowerCase(java.util.Locale.ROOT));
		mc.player.displayClientMessage(Component.translatable(down ? "aurapoints.autoperf.down" : "aurapoints.autoperf.up", level, low)
				.withStyle(ChatFormatting.GRAY), true);
	}
}
