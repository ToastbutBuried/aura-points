package com.toast.aurapoints.client;

import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.config.AuraClientConfig.Anchor;
import com.toast.aurapoints.config.AuraClientConfig.BarPlace;
import net.minecraft.client.Minecraft;

/**
 * CLIENT ONLY. Where the ability panel and the charge bar go on screen (anchor + offset + scale from
 * the client config). Shared by the HUD and the drag-around editor, so both agree to the pixel.
 */
public final class HudLayout {

	private HudLayout() {
	}

	/** Room above the panel for its label (unscaled). */
	public static final int LABEL_SPACE = 10;
	/** The charge bar's size (unscaled): the bar itself plus its frame, icon above and text below. */
	public static final int BAR_W = 10, BAR_H = 90;

	public static float scale() {
		return (float) (double) AuraClientConfig.HUD_SCALE.get();
	}

	/** The charge bar's scale; by the crosshair it's half size to begin with. */
	public static float chargeScale() {
		float s = (float) (double) AuraClientConfig.CHARGE_SCALE.get();
		return AuraClientConfig.CHARGE_BAR.get() == BarPlace.CROSSHAIR ? s * 0.5f : s;
	}

	/** Top-left of the panel body (below its label) for a panel {@code w} x {@code h} (unscaled), with the offset. */
	public static int[] panel(Minecraft mc, int guiW, int guiH, int w, int h) {
		int[] base = panelBase(mc, guiW, guiH, w, h);
		return clampPanel(guiW, guiH, w, h, base[0] + AuraClientConfig.HUD_OFFSET_X.get(), base[1] + AuraClientConfig.HUD_OFFSET_Y.get());
	}

	/** The same, without the offset (the editor works out the offset from it). */
	public static int[] panelBase(Minecraft mc, int guiW, int guiH, int w, int h) {
		float s = scale();
		int sw = Math.round(w * s), sh = Math.round(h * s), label = Math.round(LABEL_SPACE * s);
		Anchor anchor = AuraClientConfig.HUD_ANCHOR.get();
		return switch (anchor) {
			case HOTBAR -> {
				boolean offhandLeft = mc.player == null || mc.player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
				int right = guiW / 2 - 91 - (offhandLeft ? 29 : 0) - 6;
				yield new int[]{right - sw, guiH - 1 - sh};
			}
			case TOP_LEFT -> new int[]{4, 3 + label};
			case TOP_CENTER -> new int[]{guiW / 2 - sw / 2, 3 + label};
			case TOP_RIGHT -> new int[]{guiW - 4 - sw, 3 + label};
			case BOTTOM_LEFT -> new int[]{4, guiH - 1 - sh};
			case BOTTOM_RIGHT -> new int[]{guiW - 4 - sw, guiH - 1 - sh};
		};
	}

	/** Keeps a panel (and its label) on screen. */
	public static int[] clampPanel(int guiW, int guiH, int w, int h, int x, int y) {
		float s = scale();
		int sw = Math.round(w * s), sh = Math.round(h * s), label = Math.round(LABEL_SPACE * s);
		x = Math.max(1, Math.min(guiW - sw - 1, x));
		y = Math.max(label + 1, Math.min(guiH - sh, y));
		return new int[]{x, y};
	}

	/** Top-left of the charge bar itself (unscaled size BAR_W x BAR_H; its frame, icon and text go around it). */
	public static int[] bar(int guiW, int guiH) {
		int[] base = barBase(guiW, guiH);
		float s = chargeScale();
		int x = base[0] + AuraClientConfig.CHARGE_OFFSET_X.get(), y = base[1] + AuraClientConfig.CHARGE_OFFSET_Y.get();
		x = Math.max(4, Math.min(guiW - 4 - Math.round(BAR_W * s), x));
		y = Math.max(Math.round(24 * s), Math.min(guiH - Math.round((BAR_H + 14) * s), y));
		return new int[]{x, y};
	}

	public static int[] barBase(int guiW, int guiH) {
		float s = chargeScale();
		int h = Math.round(BAR_H * s), w = Math.round(BAR_W * s);
		BarPlace place = AuraClientConfig.CHARGE_BAR.get();
		return switch (place) {
			case LEFT -> new int[]{10, guiH / 2 - h / 2};
			case RIGHT -> new int[]{guiW - 10 - w, guiH / 2 - h / 2};
			// beside the crosshair, out of the way of the bubble guide below it
			case CROSSHAIR -> new int[]{guiW / 2 + 24, guiH / 2 - h / 2};
		};
	}

	// ---- the Mage mana bar (5.68: one place for both HUD styles and the editor) ----

	public static float manaScale() {
		return (float) (double) AuraClientConfig.MANA_SCALE.get();
	}

	/** The mana bar's well {width, height} (unscaled) in the current HUD style and place. */
	public static int[] manaSize() {
		boolean upright = AuraClientConfig.MANA_BAR.get() != AuraClientConfig.ManaBarPlace.HOTBAR, clean = AuraClientConfig.clean();
		return upright ? new int[]{clean ? 4 : 5, clean ? 56 : 52} : new int[]{81, clean ? 3 : 4};
	}

	/** Top-left of the mana bar's well without the offset: at a screen edge a little below the middle, or above the hearts. */
	public static float[] manaBase(int guiW, int guiH) {
		int[] size = manaSize();
		float s = manaScale();
		int margin = AuraClientConfig.clean() ? 9 : 8;
		return switch (AuraClientConfig.MANA_BAR.get()) {
			case LEFT -> new float[]{margin, guiH / 2f - size[1] * s / 2f + 20};
			case RIGHT -> new float[]{guiW - margin - size[0] * s, guiH / 2f - size[1] * s / 2f + 20};
			default -> new float[]{guiW / 2f - size[0] * s / 2f, guiH - 60 - size[1] * s};
		};
	}

	/** Top-left of the mana bar's well with the offset, kept on screen (room for its number above and below). */
	public static float[] mana(int guiW, int guiH) {
		int[] size = manaSize();
		float s = manaScale();
		float[] base = manaBase(guiW, guiH);
		float x = Math.max(2, Math.min(guiW - 2 - size[0] * s, base[0] + AuraClientConfig.MANA_OFFSET_X.get()));
		float y = Math.max(12 * s, Math.min(guiH - 12 * s - size[1] * s, base[1] + AuraClientConfig.MANA_OFFSET_Y.get()));
		return new float[]{x, y};
	}

	// ---- the style meter (5.93.0) ----

	public static float styleScale() {
		return (float) (double) AuraClientConfig.STYLE_SCALE.get();
	}

	/** Top-left of the style meter without the offset: the top right corner (StyleMeter slides it below toasts and effect icons). */
	public static int[] styleBase(int guiW, int guiH) {
		return new int[]{guiW - 4 - Math.round(StyleMeter.W * styleScale()), 11};
	}

	/** Top-left of the style meter with the offset, kept on screen. */
	public static int[] style(int guiW, int guiH) {
		int[] base = styleBase(guiW, guiH);
		int w = Math.round(StyleMeter.W * styleScale()), h = Math.round(StyleMeter.H * styleScale());
		return new int[]{Math.max(2, Math.min(guiW - 2 - w, base[0] + AuraClientConfig.STYLE_OFFSET_X.get())),
				Math.max(2, Math.min(guiH - 2 - h, base[1] + AuraClientConfig.STYLE_OFFSET_Y.get()))};
	}

	// ---- the Ironbound's shards (5.95.0) ----

	/** One blade (unscaled, without its outline), and the step to the next across and along the blade. */
	public static final int SHARD_W = 7, SHARD_H = 14, SHARD_STEP = 7, SHARD_STEP_LONG = 15;

	public static float shardScale() {
		return (float) (double) AuraClientConfig.SHARD_SCALE.get();
	}

	/** {width, height} (unscaled) of {@code n} shards the way they are lined up. */
	public static int[] shardSize(int n) {
		boolean upright = AuraClientConfig.SHARD_TIP.get().upright(), row = AuraClientConfig.SHARD_LINE.get() == AuraClientConfig.ShardLine.ROW;
		int w = upright ? SHARD_W : SHARD_H, h = upright ? SHARD_H : SHARD_W, more = Math.max(0, n - 1) * (upright == row ? SHARD_STEP : SHARD_STEP_LONG);
		return new int[]{row ? w + more : w, row ? h : h + more};
	}

	/** Top-left of the room for a full set without the offset: low at a screen edge, or above the hearts and the action bar's text. */
	public static float[] shardBase(int guiW, int guiH, int n) {
		int[] size = shardSize(n);
		float s = shardScale(), w = size[0] * s, h = size[1] * s;
		return switch (AuraClientConfig.SHARD_BAR.get()) {
			case LEFT -> new float[]{9, guiH / 2f + 47 - h};
			case RIGHT -> new float[]{guiW - 9 - w, guiH / 2f + 47 - h};
			default -> new float[]{guiW / 2f - w / 2, guiH - 72 - h};
		};
	}

	/** The same with the offset, kept on screen. */
	public static float[] shards(int guiW, int guiH, int n) {
		int[] size = shardSize(n);
		float s = shardScale();
		float[] base = shardBase(guiW, guiH, n);
		return new float[]{Math.max(2, Math.min(guiW - 2 - size[0] * s, base[0] + AuraClientConfig.SHARD_OFFSET_X.get())),
				Math.max(2, Math.min(guiH - 2 - size[1] * s, base[1] + AuraClientConfig.SHARD_OFFSET_Y.get()))};
	}

	// ---- the Skater's speed bar (5.97.0) ----

	public static float speedScale() {
		return (float) (double) AuraClientConfig.SPEED_SCALE.get();
	}

	/** Top-left of the arc's box without the offset: the arc runs round the crosshair, below it. */
	public static float[] speedBase(int guiW, int guiH) {
		float s = speedScale();
		return new float[]{guiW / 2f - SpeedHud.CX * s, guiH / 2f - SpeedHud.CY * s};
	}

	/** The same with the offset, kept on screen. */
	public static float[] speed(int guiW, int guiH) {
		float s = speedScale();
		float[] base = speedBase(guiW, guiH);
		return new float[]{Math.max(2, Math.min(guiW - 2 - SpeedHud.W * s, base[0] + AuraClientConfig.SPEED_OFFSET_X.get())),
				Math.max(2, Math.min(guiH - 2 - SpeedHud.H * s, base[1] + AuraClientConfig.SPEED_OFFSET_Y.get()))};
	}

	// ---- the Incandescent's heat bar ----

	public static float heatScale() {
		return (float) (double) AuraClientConfig.HEAT_SCALE.get();
	}

	/** Top-left of the heat bar without the offset: the middle of the left edge. */
	public static float[] heatBase(int guiW, int guiH) {
		return new float[]{6, guiH / 2f - HeatHud.H * heatScale() / 2};
	}

	/** The same with the offset, kept on screen. */
	public static float[] heat(int guiW, int guiH) {
		float s = heatScale();
		float[] base = heatBase(guiW, guiH);
		return new float[]{Math.max(2, Math.min(guiW - 2 - HeatHud.W * s, base[0] + AuraClientConfig.HEAT_OFFSET_X.get())),
				Math.max(2, Math.min(guiH - 2 - HeatHud.H * s, base[1] + AuraClientConfig.HEAT_OFFSET_Y.get()))};
	}

	// ---- the Summoner's army badge (5.84.0) ----

	/** The badge's size (unscaled): the 22 px slot plus the mode's name below it. */
	public static final int ARMY_W = 22, ARMY_H = 31;

	/** Top-left of the army badge without the offset: top right, below two rows of effect icons. */
	public static int[] armyBase(int guiW, int guiH) {
		return new int[]{guiW - 4 - ARMY_W, 54};
	}

	/** Top-left of the army badge with the offset, kept on screen. */
	public static int[] army(int guiW, int guiH) {
		int[] base = armyBase(guiW, guiH);
		int x = Math.max(2, Math.min(guiW - 2 - ARMY_W, base[0] + AuraClientConfig.ARMY_OFFSET_X.get()));
		int y = Math.max(2, Math.min(guiH - 2 - ARMY_H, base[1] + AuraClientConfig.ARMY_OFFSET_Y.get()));
		return new int[]{x, y};
	}
}
