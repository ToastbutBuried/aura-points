package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.entity.IronForm;
import com.toast.aurapoints.network.ClientAuraState;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/**
 * CLIENT ONLY. The Ironbound's shards on the HUD: one little blade for each you have (place, direction and line-up are
 * client options, dragged in /aurahud), and a dark slot for whatever there are too few shards for. Counted from the player's own orbiting form (entity/IronForm), so it needs no packet.
 */
public final class IronHud {

	private IronHud() {
	}

	private static IronForm orbit, blades;

	/** The player's own form of that kind (their shards, or the Ultimate's blades), null when there is none. */
	private static IronForm own(int kind, IronForm last) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return null;
		if (last != null && !last.isRemoved() && last.level() == mc.level && last.ownerId() == mc.player.getId()) return last;
		if (mc.player.tickCount % 5 != 0) return null;
		for (IronForm f : mc.level.getEntitiesOfClass(IronForm.class, mc.player.getBoundingBox().inflate(6))) {
			if (f.kind() == kind && f.ownerId() == mc.player.getId()) return f;
		}
		return null;
	}

	/** Your cable is pulling you: its key works although the ability cools down (it lets go). */
	public static boolean pulled() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return false;
		int me = mc.player.getId();
		return !mc.level.getEntitiesOfClass(IronForm.class, mc.player.getBoundingBox().inflate(6),
				f -> f.kind() == IronForm.LINK && f.state() == IronForm.IDLE && f.ownerId() == me && f.endA() == me && f.endB() == -1).isEmpty();
	}

	/** Draws on a finished slot whose top left corner is at (x, y). */
	public static void slot(GuiGraphics g, Ability ability, int x, int y, int size) {
		if (ability == Ability.THOUSAND_BLADES) {
			// how many are left to throw
			blades = own(IronForm.BLADES, blades);
			if (blades == null || blades.count() <= 0) return;
			var font = Minecraft.getInstance().font;
			String text = String.valueOf(blades.count());
			g.pose().pushPose();
			g.pose().translate(x + size - 1 - font.width(text), y + size - 8, 210);
			g.drawString(font, text, 0, 0, 0xFFFFFFFF, true);
			g.pose().popPose();
			return;
		}
		int need = switch (ability) {
			case METAL_CABLE, SHARD_VOLLEY -> 1;
			case IRON_GRIP -> AuraConfig.EARTH_IRON_GRIP_SHARDS;
			default -> 0;
		};
		if (need == 0) return;
		IronForm f = orbit = own(IronForm.ORBIT, orbit);
		if (f == null || f.count() >= need) return;
		g.pose().pushPose();
		g.pose().translate(0, 0, 210);
		g.fill(x + 1, y + 1, x + size - 1, y + size - 1, 0x90000008);
		g.pose().popPose();
	}

	// ---- your shards, one little blade each (5.95.0) ----

	/** Frames of 9 x 16 (a blade and its outline): fresh, two throws left, the last throw, all white. */
	private static final ResourceLocation SHEET = ResourceLocation.fromNamespaceAndPath("aurapoints", "textures/gui/iron_shards.png");
	private static final int[] SAMPLE = {0, 0, 0, 1, 1, 2};
	/** What is shown, freshest first, and since when each blade is there. */
	private static int[] shown = {};
	private static long[] since = {};
	private static int room = SAMPLE.length;

	/** An Ironbound with the shards switched on (the editor shows a sample when they have none). */
	public static boolean on() {
		return ClientAuraState.aura == AuraType.EARTH && ClientAuraState.branch == Branch.IRONBOUND
				&& AuraClientConfig.SHARD_BAR.get() != AuraClientConfig.ManaBarPlace.OFF;
	}

	/** How many shards there must be room for. */
	public static int room() {
		return room;
	}

	/** The HUD layer: only the shards you have, filled as far as they are unworn. */
	public static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (!on() || mc.player == null || mc.options.hideGui || mc.player.isSpectator()) {
			shown = new int[0];
			since = new long[0];
			return;
		}
		IronForm f = orbit = own(IronForm.ORBIT, orbit);
		if (f != null) room = Math.max(1, Math.min(12, (int) f.scale()));
		int[] now = new int[f == null ? 0 : Math.min(room, f.count())];
		for (int i = 0; i < now.length; i++) now[i] = Math.min(2, f.wear(i));
		long time = System.currentTimeMillis();
		boolean calm = AuraClientConfig.calm();
		if (mc.screen instanceof HudEditorScreen && now.length == 0) {
			now = SAMPLE;
			room = Math.max(room, SAMPLE.length);
			calm = true;
		}
		track(now, time);
		if (now.length == 0) return;

		boolean upright = AuraClientConfig.SHARD_TIP.get().upright(), row = AuraClientConfig.SHARD_LINE.get() == AuraClientConfig.ShardLine.ROW;
		var place = AuraClientConfig.SHARD_BAR.get();
		int step = upright == row ? HudLayout.SHARD_STEP : HudLayout.SHARD_STEP_LONG;
		int[] full = HudLayout.shardSize(room), used = HudLayout.shardSize(now.length);
		float[] at = HudLayout.shards(g.guiWidth(), g.guiHeight(), room);
		float s = HudLayout.shardScale();
		int w = upright ? HudLayout.SHARD_W : HudLayout.SHARD_H, h = upright ? HudLayout.SHARD_H : HudLayout.SHARD_W;
		g.pose().pushPose();
		g.pose().translate(at[0], at[1], 0);
		g.pose().scale(s, s, 1);
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		for (int i = 0; i < now.length; i++) {
			// the freshest at the screen edge (or the bottom), so the ones thrown next leave from the open end
			int x = !row ? 0 : place == AuraClientConfig.ManaBarPlace.RIGHT ? full[0] - w - i * step
					: (place == AuraClientConfig.ManaBarPlace.HOTBAR ? (full[0] - used[0]) / 2 : 0) + i * step;
			int y = row ? 0 : full[1] - h - i * step;
			float age = calm ? 1000 : time - since[i];
			g.pose().pushPose();
			g.pose().translate(x + w / 2f, y + h / 2f, 0);
			g.pose().mulPose(Axis.ZP.rotationDegrees(90 * AuraClientConfig.SHARD_TIP.get().ordinal()));
			g.pose().translate(-HudLayout.SHARD_W / 2f - 1, -HudLayout.SHARD_H / 2f - 1, 0);
			blade(g, now[i], Math.min(1f, age / 180f));
			// a new one flashes white
			if (age < 500) blade(g, 3, 1f - age / 500f);
			g.pose().popPose();
		}
		g.setColor(1, 1, 1, 1);
		RenderSystem.disableBlend();
		g.pose().popPose();
	}

	private static void blade(GuiGraphics g, int frame, float alpha) {
		g.setColor(1, 1, 1, alpha);
		g.blit(SHEET, 0, 0, frame * 9f, 0f, 9, 16, 36, 16);
	}

	/** Both lists run from fresh to worn: whatever has no partner in the old one has just come. */
	private static void track(int[] now, long time) {
		if (java.util.Arrays.equals(now, shown)) return;
		long[] times = new long[now.length];
		for (int i = 0, old = 0; i < now.length; i++) {
			while (old < shown.length && shown[old] < now[i]) old++;
			times[i] = old < shown.length && shown[old] == now[i] ? since[old++] : time;
		}
		shown = now;
		since = times;
	}
}
