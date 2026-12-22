package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.entity.IronForm;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * CLIENT ONLY. The Ironbound's shards on the HUD: a row of pips on the Shard Volley slot, and a dark slot for whatever there
 * are too few shards for. Counted from the player's own orbiting form (entity/IronForm), so it needs no packet.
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
		if (f == null) return;
		int have = f.count(), max = Math.max(1, Math.min(12, (int) f.scale()));
		g.pose().pushPose();
		g.pose().translate(0, 0, 210);
		if (have < need) g.fill(x + 1, y + 1, x + size - 1, y + size - 1, 0x90000008);
		if (ability == Ability.SHARD_VOLLEY) {
			// 2 px pips, 1 px apart, centred along the bottom edge
			int w = max * 3 - 1, x0 = x + (size - w) / 2, y0 = y + size - 5;
			g.fill(x0 - 1, y0 - 1, x0 + w + 1, y0 + 4, 0xC0101016);
			for (int i = 0; i < max; i++) {
				g.fill(x0 + i * 3, y0, x0 + i * 3 + 2, y0 + 3, i < have ? 0xFFE8EEF5 : 0xFF3A414C);
				if (i < have) g.fill(x0 + i * 3, y0 + 2, x0 + i * 3 + 2, y0 + 3, 0xFFA9B6C6);
			}
		}
		g.pose().popPose();
	}
}
