package com.toast.aurapoints.classes.client.moves;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.client.moves.ClientMoves.Body;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** CLIENT ONLY. While a throw charges: dots along the way it will fly, and a ring where it comes down or whom it hits. */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class ThrowArc {
	private ThrowArc() {
	}

	@SubscribeEvent
	public static void onRender(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null) return;
		float t = event.getPartialTick().getGameTimeDeltaPartialTick(true), power = MovesInput.charge(t);
		if (power < 0) return;
		Body b = ClientMoves.me();
		Vec3 cam = event.getCamera().getPosition();
		Vec3 at = new Vec3(Mth.lerp(t, p.xo, p.getX()), Mth.lerp(t, p.yo, p.getY()) + (b.low ? 0.9 : 1.75) + 0.3, Mth.lerp(t, p.zo, p.getZ()));
		Vec3 v = p.getViewVector(t).scale(Mth.lerp(power, b.throwMin, b.throwMax)).add(0, b.throwUp, 0);
		PoseStack pose = new PoseStack();
		var buffers = mc.renderBuffers().bufferSource();
		VertexConsumer to = buffers.getBuffer(RenderType.debugQuads());
		var turn = event.getCamera().rotation();
		int rgb = power >= 1 ? 0xFFC83C : 0xFFFFFF;
		float run = (ClientMoves.clock() + t) * 0.35f;
		for (int i = 0; i < 70; i++) {
			Vec3 next = at.add(v);
			HitResult hit = p.level().clip(new ClipContext(at, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
			LivingEntity who = null;
			if (i > 1) {
				for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(at, next).inflate(0.5), e -> e != p && e.isAlive() && e.getId() != b.carries)) {
					if (e.getBoundingBox().inflate(0.3).clip(at, next).isPresent() || e.getBoundingBox().inflate(0.3).contains(at)) who = e;
				}
			}
			for (int k = 0; k < 2; k++) {
				Vec3 dot = at.lerp(hit.getLocation(), k * 0.5);
				float glow = 0.45f + 0.4f * Mth.sin(run - (i * 2 + k) * 0.7f), fade = Mth.clamp((float) dot.distanceTo(cam) / 1.6f - 0.5f, 0, 1);
				pose.pushPose();
				pose.translate(dot.x - cam.x, dot.y - cam.y, dot.z - cam.z);
				pose.mulPose(turn);
				float s = 0.035f + 0.02f * glow;
				quad(to, pose.last().pose(), s, rgb, fade * (0.45f + 0.5f * glow));
				pose.popPose();
			}
			if (who != null) {
				ring(to, pose, who.position().subtract(cam).add(0, 0.05, 0), who.getBbWidth() * 0.75f + 0.15f, 0xFF5A3C);
				break;
			}
			if (hit instanceof BlockHitResult bh && hit.getType() == HitResult.Type.BLOCK) {
				Vec3 n = Vec3.atLowerCornerOf(bh.getDirection().getNormal()).scale(0.03);
				if (bh.getDirection() == net.minecraft.core.Direction.UP) ring(to, pose, hit.getLocation().subtract(cam).add(n), 0.45f, rgb);
				break;
			}
			at = next;
			v = new Vec3(v.x * b.drag, (v.y - b.gravity) * b.drag, v.z * b.drag);
		}
		buffers.endBatch(RenderType.debugQuads());
	}

	private static void quad(VertexConsumer to, Matrix4f m, float s, int rgb, float alpha) {
		int c = Mth.clamp((int) (alpha * 255), 0, 255) << 24 | rgb;
		to.addVertex(m, -s, -s, 0).setColor(c);
		to.addVertex(m, s, -s, 0).setColor(c);
		to.addVertex(m, s, s, 0).setColor(c);
		to.addVertex(m, -s, s, 0).setColor(c);
	}

	private static void ring(VertexConsumer to, PoseStack pose, Vec3 at, float r, int rgb) {
		pose.pushPose();
		pose.translate(at.x, at.y, at.z);
		Matrix4f m = pose.last().pose();
		int c = 0xC0000000 | rgb;
		float in = r - 0.07f;
		for (int i = 0; i < 28; i++) {
			float a = i * Mth.TWO_PI / 28, z = (i + 1) * Mth.TWO_PI / 28;
			to.addVertex(m, Mth.cos(a) * r, 0, Mth.sin(a) * r).setColor(c);
			to.addVertex(m, Mth.cos(z) * r, 0, Mth.sin(z) * r).setColor(c);
			to.addVertex(m, Mth.cos(z) * in, 0, Mth.sin(z) * in).setColor(c);
			to.addVertex(m, Mth.cos(a) * in, 0, Mth.sin(a) * in).setColor(c);
		}
		pose.popPose();
	}
}
