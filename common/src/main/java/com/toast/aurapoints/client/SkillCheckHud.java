package com.toast.aurapoints.client;

import com.toast.aurapoints.network.RiftInputPacket;
import com.toast.aurapoints.network.TrialHud;
import com.toast.aurapoints.rift.SkillChecks;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.InputEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import com.toast.aurapoints.shim.neoforge.network.PacketDistributor;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/**
 * CLIENT ONLY. The hold-and-release bar (5.52, FxPacket.SKILL_CHECK, rift/SkillChecks): hold Use while it fills, let go
 * in the bright zone. A HUD layer, never a screen: you keep looking and walking around.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class SkillCheckHud {

	private SkillCheckHud() {
	}

	private static final int W = 150, H = 9;
	private static boolean active, waitUp;
	private static int id, ticks, t, rgb, flash, flashKind;
	private static float lo, hi;
	private static String label = "";

	/** value = ticks to fill (0 = stop), text = "id US rgb US lo US hi US label". */
	public static void onPacket(int value, String text) {
		active = false;
		if (value <= 0) {
			waitUp = true;
			return;
		}
		String[] f = text.split("\u001F", -1);
		if (f.length < 5) return;
		try {
			id = Integer.parseInt(f[0]);
			rgb = Integer.parseInt(f[1], 16);
			lo = Float.parseFloat(f[2]);
			hi = Float.parseFloat(f[3]);
		} catch (NumberFormatException e) {
			return;
		}
		label = f[4];
		ticks = value;
		t = 0;
		flash = 0;
		active = true;
	}

	private static double fill(float partial) {
		double u = (t + partial) / ticks;
		return SkillChecks.fill(u);
	}

	private static void answer(int value) {
		active = false;
		waitUp = true;
		flash = 10;
		flashKind = value;
		PacketDistributor.sendToServer(new RiftInputPacket(RiftInputPacket.SKILL, id, value));
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			active = waitUp = false;
			return;
		}
		if (mc.isPaused()) return;
		boolean down = mc.options.keyUse.isDown();
		if (flash > 0) flash--;
		if (waitUp && !down) waitUp = false;
		if (!active) return;
		t++;
		if (mc.screen != null) {
			answer(SkillChecks.CANCEL);
			return;
		}
		double v = fill(0);
		if (!down) {
			answer(v < lo ? SkillChecks.EARLY : v <= hi ? SkillChecks.GOOD : SkillChecks.LATE);
		} else if (t >= ticks) answer(SkillChecks.LATE);
	}

	/** Holding Use must not click over and over (nor start the next check before you let go). */
	@SubscribeEvent
	public static void onInteract(InputEvent.InteractionKeyMappingTriggered event) {
		if (!(active || waitUp) || event.getButton() != 1) return;
		event.setCanceled(true);
		event.setSwingHand(false);
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAboveAll(ResourceLocation.fromNamespaceAndPath("aurapoints", "skill_check"), SkillCheckHud::render);
	}

	/** 5.75: the Clean HUD's look (TrialHud's backing and small text), like the trial panel above it. */
	private static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.options.hideGui || (!active && flash <= 0)) return;
		float partial = delta.getGameTimeDeltaPartialTick(false);
		int x = (g.guiWidth() - W) / 2, y = g.guiHeight() / 2 + 34;
		int result = flashKind == SkillChecks.GOOD ? 0xFF6CFF8A : 0xFFFF5A5A;
		TrialHud.backing(g, x - 3, y - 3, W + 6, H + 6);
		if (!active) TrialHud.outline(g, x - 3, y - 3, W + 6, H + 6, result);
		g.fill(x, y, x + W, y + H, 0x60000008);
		int z0 = x + Math.round(lo * W), z1 = x + Math.round(hi * W);
		g.fill(z0, y, z1, y + H, 0x70B8FFC8);
		g.fill(z0, y, z0 + 1, y + H, 0xFFB8FFC8);
		g.fill(z1 - 1, y, z1, y + H, 0xFFB8FFC8);
		float cx = g.guiWidth() / 2f;
		if (active) {
			double v = fill(partial);
			int fx = x + (int) Math.round(v * W);
			boolean in = v >= lo && v <= hi;
			g.fill(x, y + 2, fx, y + H - 2, 0xD0000000 | (in ? 0xB8FFC8 : rgb));
			g.fill(fx - 1, y - 2, fx + 1, y + H + 2, 0xFFFFFFFF);
			TrialHud.text(g, mc.font, label, cx, y - 11, 0.75f, 0xFFFFFFFF);
			String hint = in ? "Let go!" : "Hold " + mc.options.keyUse.getTranslatedKeyMessage().getString() + ", let go in the green";
			TrialHud.text(g, mc.font, hint, cx, y + H + 5, 0.75f, in ? 0xFF9CFFB0 : 0xFFC0C0C8);
		} else {
			String s = flashKind == SkillChecks.GOOD ? "Good!" : flashKind == SkillChecks.EARLY ? "Too early" : flashKind == SkillChecks.LATE ? "Too late" : "";
			TrialHud.text(g, mc.font, s, cx, y + H + 5, 0.75f, result);
		}
	}
}
