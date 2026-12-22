package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLevelStageEvent;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * CLIENT ONLY. What a Skater's moves put into the world (ability/SkateMoves): the ramp under a launch, the slick patch, the
 * lance in the hand. The Ice Wall's blocks come from the server; here it is only known so that you can ride along your own.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class SkateForms {

	private SkateForms() {
	}

	private record Prop(String kind, int owner, double x, double y, double z, float yaw, float size, float height, int born, int life) {
	}

	private static final List<Prop> PROPS = new ArrayList<>();
	private static final int RISE = 3, SINK = 8;

	/** prop,KIND,x,y,z,yaw,size,height,ticks (SkateMoves.prop). */
	static void add(int owner, String[] p) {
		if (p.length < 9) return;
		try {
			PROPS.removeIf(o -> o.owner == owner && o.kind.equals(p[1]));
			PROPS.add(new Prop(p[1], owner, Double.parseDouble(p[2]), Double.parseDouble(p[3]), Double.parseDouble(p[4]), Float.parseFloat(p[5]), Float.parseFloat(p[6]), Float.parseFloat(p[7]),
					Skating.clock(), Integer.parseInt(p[8])));
		} catch (NumberFormatException ignored) {
			// not one of ours
		}
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		if (PROPS.isEmpty()) return;
		if (Minecraft.getInstance().level == null) PROPS.clear();
		else PROPS.removeIf(p -> Skating.clock() - p.born > p.life);
	}

	/**
	 * Skating into your own wall: the way goes on along it, with all the speed. Returns the new velocity, or null.
	 * Which way along: the one you are already going, straight on it the one you look towards.
	 */
	static double[] along(Player p, double vx, double vz) {
		for (Prop w : PROPS) {
			if (!w.kind.equals("wall") || w.owner != p.getId() || p.getY() > w.y + w.height || p.getY() + 1.5 < w.y) continue;
			double fx = -Mth.sin(w.yaw * Mth.DEG_TO_RAD), fz = Mth.cos(w.yaw * Mth.DEG_TO_RAD), rx = -fz, rz = fx;
			double dx = p.getX() - w.x, dz = p.getZ() - w.z, side = dx * fx + dz * fz, at = dx * rx + dz * rz, in = vx * fx + vz * fz;
			double near = 0.35 + 0.35, next = side + in;
			if (Math.abs(at) > w.size + 0.3 || side * in >= 0 || Math.abs(next) > near && side * next > 0) continue;
			double speed = Math.sqrt(vx * vx + vz * vz), go = vx * rx + vz * rz;
			if (Math.abs(go) < 0.12 * speed) {
				float yaw = p.getYRot() * Mth.DEG_TO_RAD;
				go = -Mth.sin(yaw) * rx + Mth.cos(yaw) * rz;
			}
			double s = go >= 0 ? speed : -speed, out = Math.signum(side) * near - side;
			// a hand's breadth beside it, never through it
			out = Mth.clamp(out, -0.4, 0.4);
			if (p.getRandom().nextInt(2) == 0) p.level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()), p.getX() - fx * side, p.getY() + 0.6, p.getZ() - fz * side, 0, 0.1, 0);
			return new double[]{rx * s + fx * out, rz * s + fz * out};
		}
		return null;
	}

	/** The trail breaks up: shards out of every piece of it. */
	static void shatter(Skating.Rider r) {
		var level = Minecraft.getInstance().level;
		if (r == null || level == null) return;
		var ice = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_ICE.defaultBlockState());
		var rnd = level.random;
		float keep = com.toast.aurapoints.config.AuraClientConfig.effectKeep();
		for (SkateTrail.Point p : r.trail) {
			for (int i = 0; i < 6; i++) {
				if (rnd.nextFloat() > keep) continue;
				double x = p.x() + (rnd.nextDouble() - 0.5) * 0.9, z = p.z() + (rnd.nextDouble() - 0.5) * 0.9;
				level.addParticle(i < 4 ? ice : ParticleTypes.SNOWFLAKE, x, p.y() + 0.1, z, (rnd.nextDouble() - 0.5) * 0.25, 0.25 + rnd.nextDouble() * 0.3, (rnd.nextDouble() - 0.5) * 0.25);
			}
		}
		r.trail.clear();
		r.lifted = true;
	}

	private static float ease(float t) {
		t = Mth.clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		Vec3 camera = event.getCamera().getPosition();
		float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
		PoseStack pose = event.getPoseStack();
		MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
		boolean drawn = false;
		for (Prop p : PROPS) {
			if (camera.distanceToSqr(p.x, p.y, p.z) > 96 * 96 || p.kind.equals("wall")) continue;
			float age = Skating.clock() + partial - p.born, there = ease(age / RISE) * (1 - ease((age - (p.life - SINK)) / SINK));
			if (there <= 0.01f) continue;
			int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(p.x, p.y + 0.5, p.z));
			pose.pushPose();
			pose.translate(p.x - camera.x, p.y - camera.y, p.z - camera.z);
			if (p.kind.equals("ramp")) {
				// the model climbs towards -z: turned so that it climbs the way they skate; out of the ground and back into it
				pose.mulPose(Axis.YP.rotationDegrees(180 - p.yaw));
				pose.scale(p.size, p.size * there, p.size);
				pose.translate(-0.5, 0.01, -0.65);
				EffectModels.render(EffectModels.ICE_RAMP, pose, buffers, light, OverlayTexture.NO_OVERLAY);
			} else if (p.kind.equals("slick") || p.kind.equals("print")) slick(p, buffers.getBuffer(RenderType.entityCutoutNoCull(SkateTrail.TEXTURE)), pose, ease(age / 7) * (1 - ease((age - (p.life - 25)) / 25)), light);
			pose.popPose();
			drawn = true;
		}
		for (Skating.Rider r : Skating.all()) {
			if (r.move != Skating.SLASH && r.move != Skating.WHIRL && (r.move != Skating.LANCE || r.broken) || !(mc.level.getEntity(r.id) instanceof AbstractClientPlayer p) || p.isInvisible()) continue;
			boolean eyes = p == mc.player && mc.options.getCameraType().isFirstPerson();
			if (r.move == Skating.LANCE) lance(r, p, eyes, pose, buffers, camera, partial);
			else arc(r, p, pose, buffers.getBuffer(RenderType.entityCutoutNoCull(SkateTrail.TEXTURE)), camera, partial);
			drawn = true;
		}
		if (drawn) buffers.endBatch();
	}

	/** The cut the blade leaves in the air: a crescent of ice running after the leg, across the front (slash) or all the way round (spin). */
	private static void arc(Skating.Rider r, AbstractClientPlayer p, PoseStack pose, VertexConsumer vc, Vec3 camera, float partial) {
		boolean whirl = r.move == Skating.WHIRL;
		float t = r.moving(partial), head = ease((t - (whirl ? 0.08f : 0.2f)) / (whirl ? 0.6f : 0.36f)), tail = ease((t - (whirl ? 0.34f : 0.36f)) / (whirl ? 0.6f : 0.42f));
		if (head - tail < 0.02f) return;
		// degrees from straight ahead, right = positive; the slash goes from the right to the left
		float from = whirl ? 0 : 105, to = whirl ? -400 : -95, near = whirl ? 1.55f : 1.35f, wide = whirl ? 0.5f : 0.6f;
		float yaw = r.headed ? Mth.rotLerp(partial, r.headingO, r.heading) : p.getViewYRot(partial);
		Vec3 at = p.getPosition(partial);
		int light = LevelRenderer.getLightColor(p.level(), BlockPos.containing(p.getEyePosition(partial))), n = whirl ? 36 : 20;
		pose.pushPose();
		pose.translate(at.x - camera.x, at.y - camera.y + (whirl ? 0.75 : 0.7), at.z - camera.z);
		pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
		if (!whirl) pose.mulPose(Axis.ZP.rotationDegrees(-11));
		for (int i = 0; i < n; i++) {
			float a = (float) i / n, b = (float) (i + 1) / n;
			edge(vc, pose, Mth.lerp(Mth.lerp(a, tail, head), from, to), near, wide * blade(a), Mth.lerp(Mth.lerp(b, tail, head), from, to), wide * blade(b), light);
		}
		pose.popPose();
	}

	/** Thin at its tail, widest just behind the blade. */
	private static float blade(float along) {
		return (float) Math.pow(along, 0.8) * Mth.sqrt(Math.max(0, 1 - (float) Math.pow(along, 9)));
	}

	private static void edge(VertexConsumer vc, PoseStack pose, float a, float near, float wa, float b, float wb, int light) {
		float sa = Mth.sin(a * Mth.DEG_TO_RAD), ca = -Mth.cos(a * Mth.DEG_TO_RAD), sb = Mth.sin(b * Mth.DEG_TO_RAD), cb = -Mth.cos(b * Mth.DEG_TO_RAD), out = near + 0.6f;
		corner(vc, pose, sa * (out - wa), 0, ca * (out - wa), 0.45f, a / 60, light);
		corner(vc, pose, sb * (out - wb), 0, cb * (out - wb), 0.45f, b / 60, light);
		corner(vc, pose, sb * out, 0, cb * out, 1, b / 60, light);
		corner(vc, pose, sa * out, 0, ca * out, 1, a / 60, light);
	}

	/** Out of the fist and forward, gripped a little behind its middle; it grows in as the arm draws back. */
	private static void lance(Skating.Rider r, AbstractClientPlayer p, boolean eyes, PoseStack pose, MultiBufferSource buffers, Vec3 camera, float partial) {
		float t = r.moveAge + partial, grown = ease(t / 4) * (1 - ease((t - Skating.LENGTH[Skating.LANCE] + 3) / 3));
		if (grown <= 0.01f) return;
		float thrust = ease((t - 3) / 3), yaw = eyes ? p.getViewYRot(partial) : r.headed ? Mth.rotLerp(partial, r.headingO, r.heading) : p.yBodyRot;
		Vec3 at = p.getPosition(partial);
		pose.pushPose();
		pose.translate(at.x - camera.x, at.y - camera.y + (eyes ? p.getEyeHeight() - 0.42 : 1.12), at.z - camera.z);
		pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
		pose.translate(0.36, 0, -0.1 - 0.55 * thrust);
		// the model stands upright, tip up
		pose.mulPose(Axis.XP.rotationDegrees(-90 + (eyes ? 3 : 0)));
		// close to your own eyes its guard would hide the target
		float thick = eyes ? 0.55f : 0.8f;
		pose.scale(thick, 0.8f * grown, thick);
		pose.translate(-0.5, 0.1, -0.5);
		EffectModels.render(EffectModels.ICE_LANCE, pose, buffers, LevelRenderer.getLightColor(p.level(), BlockPos.containing(p.getEyePosition(partial))), OverlayTexture.NO_OVERLAY);
		pose.popPose();
	}

	/** A round, uneven sheet: the trail's ice, its white edge all the way round. */
	private static void slick(Prop p, VertexConsumer vc, PoseStack pose, float grown, int light) {
		int n = 40;
		float lie = 0.03f;
		for (int i = 0; i < n; i++) {
			float a = Mth.TWO_PI * i / n, b = Mth.TWO_PI * (i + 1) / n, ra = p.size * grown * edge(a, p.born), rb = p.size * grown * edge(b, p.born);
			corner(vc, pose, 0, lie, 0, 0.5f, i * 0.25f, light);
			corner(vc, pose, 0, lie, 0, 0.5f, (i + 1) * 0.25f, light);
			corner(vc, pose, Mth.cos(b) * rb, lie, Mth.sin(b) * rb, 1, (i + 1) * 0.25f, light);
			corner(vc, pose, Mth.cos(a) * ra, lie, Mth.sin(a) * ra, 1, i * 0.25f, light);
		}
	}

	private static float edge(float a, int seed) {
		return 0.93f + 0.05f * Mth.sin(3 * a + seed) + 0.03f * Mth.sin(7 * a + seed * 2);
	}

	private static void corner(VertexConsumer vc, PoseStack pose, float x, float y, float z, float u, float v, int light) {
		vc.addVertex(pose.last(), x, y, z).setColor(255, 255, 255, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose.last(), 0, 1, 0);
	}
}
