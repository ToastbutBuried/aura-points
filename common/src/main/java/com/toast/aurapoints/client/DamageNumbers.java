package com.toast.aurapoints.client;

import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * CLIENT ONLY. Floating damage numbers (5.61, ticket #18) over what you hit, from FxPacket.DAMAGE: gold for
 * monsters and animals (PvE), red for players (PvP), bigger with a "!" on a kill. They rise and fade in a second.
 * 5.73 (Y6): size grows with the hit (ImpactFeel.size), big ones shake for a moment, melee crits are orange and
 * bigger, and a kill number pops and throws a burst of glints as the kill bell rings. Also feeds ImpactFx.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class DamageNumbers {

	private DamageNumbers() {
	}

	private record Num(Vec3 pos, String text, int rgb, float scale, long born, float drift, float size, boolean kill) {
	}

	private static final List<Num> NUMBERS = new ArrayList<>();
	/** How long a number floats: the client option damageNumberTime. */
	private static long life() {
		return Math.round(AuraClientConfig.DAMAGE_NUMBER_TIME.get() * 1000);
	}
	private static final int PVE_RGB = 0xFFC93C, PVP_RGB = 0xFF5555, KILL_RGB = 0xFFFFFF, CRIT_RGB = 0xFF8A2A;
	private static final long SHAKE_MILLIS = 220, POP_MILLIS = 150;

	/** From the Fx packet: value = tenths of a health point, text = "entity id;flags". */
	public static void add(Minecraft mc, int tenths, String text) {
		if (mc.level == null) return;
		String[] parts = text.split(";");
		if (parts.length < 2) return;
		Entity e;
		int flags;
		try {
			e = mc.level.getEntity(Integer.parseInt(parts[0]));
			flags = Integer.parseInt(parts[1]);
		} catch (NumberFormatException ex) {
			return;
		}
		if (e == null || tenths <= 0) return;
		float dmg = tenths / 10f;
		ImpactFx.onHit(mc, e, dmg, flags);
		if (!AuraClientConfig.DAMAGE_NUMBERS.get()) return;
		boolean player = (flags & 1) != 0, kill = (flags & 2) != 0, ability = (flags & 4) != 0,
				crit = (flags & com.toast.aurapoints.ability.ImpactFeel.FLAG_CRIT) != 0;
		float size = com.toast.aurapoints.ability.ImpactFeel.size(dmg);
		String s = (dmg >= 10 ? Integer.toString(Math.round(dmg)) : String.format(java.util.Locale.ROOT, "%.1f", dmg))
				+ (kill ? "!" : ability ? " ✦" : crit ? " ✸" : "");
		float spread = (e.getRandom().nextFloat() - 0.5f) * e.getBbWidth();
		Vec3 pos = new Vec3(e.getX() + spread, e.getY() + e.getBbHeight() + 0.25, e.getZ() + spread);
		int rgb = kill ? KILL_RGB : crit ? CRIT_RGB : player ? PVP_RGB : PVE_RGB;
		float scale = (kill ? 0.04f : ability ? 0.034f : 0.027f) * (0.85f + 0.5f * size) * (crit ? 1.35f : 1f)
				* (float) (double) AuraClientConfig.DAMAGE_NUMBER_SIZE.get();
		NUMBERS.add(new Num(pos, s, rgb, scale, System.currentTimeMillis(), 0.9f + e.getRandom().nextFloat() * 0.4f, size, kill));
		if (kill && !AuraClientConfig.calm()) burst(mc, pos);
		while (NUMBERS.size() > 40) NUMBERS.remove(0);
	}

	/** The kill number bursts: a ring of white glints flies out from it. */
	private static void burst(Minecraft mc, Vec3 at) {
		int n = Math.max(3, Math.round(12 * AuraClientConfig.effectKeep()));
		for (int i = 0; i < n; i++) {
			double a = Math.PI * 2 * i / n;
			mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.END_ROD, at.x, at.y + 0.1, at.z,
					Math.cos(a) * 0.09, 0.03 + Math.sin(a * 3) * 0.02, Math.sin(a) * 0.09);
		}
	}

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || NUMBERS.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			NUMBERS.clear();
			return;
		}
		long now = System.currentTimeMillis();
		long life = life();
		NUMBERS.removeIf(n -> now - n.born > life);
		Vec3 cam = event.getCamera().getPosition();
		var pose = event.getPoseStack();
		var buffers = mc.renderBuffers().bufferSource();
		Font font = mc.font;
		boolean calm = AuraClientConfig.calm();
		for (Num n : NUMBERS) {
			long age = now - n.born;
			float t = age / (float) life;
			float rise = (1f - (1f - t) * (1f - t)) * n.drift;
			float alpha = t < 0.6f ? 1f : (1f - t) / 0.4f;
			int argb = (Math.max(4, (int) (alpha * 255)) << 24) | n.rgb;
			pose.pushPose();
			pose.translate(n.pos.x - cam.x, n.pos.y + rise - cam.y, n.pos.z - cam.z);
			pose.mulPose(event.getCamera().rotation());
			float grow = n.kill && !calm
					? (age < POP_MILLIS ? 1.7f - age / (float) POP_MILLIS * 0.7f : 1f)
					: (t < 0.12f ? 0.7f + t / 0.12f * 0.3f : 1f);
			float s = n.scale * grow;
			// x positive like vanilla's name tags: camera.rotation() already faces us, a mirrored x turned the text away and it was culled (5.61-5.72: never drawn)
			pose.scale(s, -s, s);
			float x = -font.width(n.text) / 2f, y = 0;
			// a big hit's number shakes for a moment, harder the bigger it is
			if (!calm && n.size >= 0.3f && age < SHAKE_MILLIS) {
				float amp = n.size * 2.5f * (1f - age / (float) SHAKE_MILLIS);
				x += amp * (float) Math.sin(age * 0.6);
				y += amp * (float) Math.cos(age * 0.83);
			}
			font.drawInBatch(n.text, x, y, argb, true, pose.last().pose(), buffers, Font.DisplayMode.SEE_THROUGH, 0, 0xF000F0);
			pose.popPose();
		}
		buffers.endBatch();
	}
}
