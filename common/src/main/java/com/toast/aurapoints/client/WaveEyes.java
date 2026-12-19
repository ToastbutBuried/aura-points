package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * CLIENT ONLY. Blackout in Wave Survival (5.88.0, FxPacket.WAVE_EVENT from arena/WaveEvents): while it is dark every
 * mob shows two burning eyes. They are drawn solid and without fog, so they reach you through the darkness; walls
 * still hide them.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class WaveEyes {

	private WaveEyes() {
	}

	private static boolean dark;

	static void onPacket(String text) {
		dark = text.equals("dark");
	}

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (!dark || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || !mc.level.dimension().location().getPath().equals("arena")) {
			dark = false; // left without being told
			return;
		}
		Vec3 cam = event.getCamera().getPosition();
		float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
		var buffers = mc.renderBuffers().bufferSource();
		VertexConsumer out = buffers.getBuffer(RenderType.debugQuads());
		PoseStack pose = event.getPoseStack();
		long now = System.currentTimeMillis();
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!(e instanceof Mob m) || !m.isAlive() || m.isInvisible()) continue;
			// a short blink now and then, each in its own time
			if ((now + e.getId() * 977L) % 3700 < 110) continue;
			Vec3 at = e.getPosition(pt);
			double far = at.distanceTo(cam);
			if (far > 64) continue;
			float s = Math.max(0.6f, e.getBbWidth() / 0.6f), size = Math.max(0.055f * s, (float) far * 0.0042f);
			pose.pushPose();
			pose.translate(at.x - cam.x, at.y + e.getEyeHeight() + 0.02 - cam.y, at.z - cam.z);
			pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(pt, ((LivingEntity) e).yHeadRotO, ((LivingEntity) e).yHeadRot)));
			pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(pt, e.xRotO, e.getXRot())));
			Matrix4f mat = pose.last().pose();
			float z = 0.3f * s, gap = Math.max(0.115f * s, size * 1.5f);
			for (int side = -1; side <= 1; side += 2) {
				// a red rim and a hot middle
				quad(out, mat, side * gap, 0, z, size * 1.35f, size * 0.95f, 0xFFB01010);
				quad(out, mat, side * gap, 0, z + 0.004f, size * 0.85f, size * 0.5f, 0xFFFFC23A);
			}
			pose.popPose();
		}
		buffers.endBatch(RenderType.debugQuads());
	}

	private static void quad(VertexConsumer out, Matrix4f mat, float x, float y, float z, float w, float h, int argb) {
		out.addVertex(mat, x - w, y - h, z).setColor(argb);
		out.addVertex(mat, x + w, y - h, z).setColor(argb);
		out.addVertex(mat, x + w, y + h, z).setColor(argb);
		out.addVertex(mat, x - w, y + h, z).setColor(argb);
	}
}
