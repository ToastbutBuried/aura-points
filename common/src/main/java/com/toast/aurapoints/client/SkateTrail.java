package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Iterator;

/**
 * CLIENT ONLY. The ice a Skater glides on: a strip that forms just ahead of the blades and melts from the sides after a few
 * seconds. Only drawn (one opaque cutout texture, so shader packs are fine with it): the world has no block of it.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class SkateTrail {

	private SkateTrail() {
	}

	static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("aurapoints", "textures/entity/skate_ice.png");
	private static final float HALF = 0.46f, GAP = 0.4f;
	/** How far the ice runs ahead of the blades: of others, and of your own seen through your own eyes (more with speed). */
	private static final float AHEAD = 0.9f, AHEAD_OWN = 2.4f, AHEAD_FAST = 2.6f;
	/** Blocks per repeat of the texture. */
	private static final float REPEAT = 2f;

	/** {@code sx, sz} = to the right of the way; {@code open} = the strip goes on from the point before. */
	record Point(double x, double y, double z, float sx, float sz, float along, int born, boolean open, int n) {
	}

	/** The strip ends here; the next point starts a new one. */
	static void lift(Skating.Rider r) {
		r.lifted = true;
	}

	private static void add(Skating.Rider r, double x, double y, double z, float way, boolean open) {
		Point last = r.trail.peekLast();
		double dist = open && last != null ? Math.sqrt((x - last.x) * (x - last.x) + (z - last.z) * (z - last.z)) : 0;
		r.trail.addLast(new Point(x, y, z, -Mth.cos(way * Mth.DEG_TO_RAD), -Mth.sin(way * Mth.DEG_TO_RAD), open && last != null ? last.along + (float) dist / REPEAT : 0,
				Skating.clock(), open && last != null, last == null ? 0 : last.n + 1));
	}

	private static float way(Skating.Rider r, AbstractClientPlayer p) {
		return r.headed ? r.heading : p.yBodyRot;
	}

	/** The blades are on the ground here. */
	static void lay(Skating.Rider r, AbstractClientPlayer p) {
		double y = r.y + r.ramp;
		float way = way(r, p);
		r.gx = r.x;
		r.gy = y;
		r.gz = r.z;
		if (r.lifted) {
			// a new strip starts a little behind the blades, with a round end: even a hop of one tick leaves a streak
			double back = Mth.clamp(r.speed, 0.55, 1.1), bx = r.x + Mth.sin(way * Mth.DEG_TO_RAD) * back, bz = r.z - Mth.cos(way * Mth.DEG_TO_RAD) * back;
			float h = SkateGround.height(p.level(), bx, bz, r.y);
			boolean room = !Float.isNaN(h);
			if (room) add(r, bx, Math.max(h, y - 0.5), bz, way, false);
			add(r, r.x, y, r.z, way, room);
			r.lifted = false;
			return;
		}
		Point last = r.trail.peekLast();
		if (last != null) {
			double dx = r.x - last.x, dz = r.z - last.z;
			if (dx * dx + dz * dz < GAP * GAP && Math.abs(y - last.y) < 0.1) return;
		}
		add(r, r.x, y, r.z, way, true);
	}

	/** The blades leave the ice: what had grown out ahead of them stays there, as the round end of this strip. */
	static void leave(Skating.Rider r, AbstractClientPlayer p) {
		if (r.lifted) return;
		r.lifted = true;
		float way = r.headed ? r.headingO : p.yBodyRot;
		Point last = r.trail.peekLast();
		if (last == null) return;
		if ((r.gx - last.x) * (r.gx - last.x) + (r.gz - last.z) * (r.gz - last.z) > 0.0025) add(r, r.gx, r.gy, r.gz, way, true);
		float length = plan(r, p, r.gx, r.gy, r.gz, way, Math.max(length(r, p, 0), (float) Mth.clamp(r.speed * 1.5, 0.6, 1.8)), 0);
		for (int i = 2; i * PIECE < length; i += 2) add(r, PX[i], PY[i], PZ[i], PW[i], true);
		if (length > 0.1f) {
			int i = (int) (length / PIECE);
			float t = length / PIECE - i;
			add(r, Mth.lerp(t, PX[i], PX[i + 1]), Mth.lerp(t, PY[i], PY[i + 1]), Mth.lerp(t, PZ[i], PZ[i + 1]), PW[i], true);
		}
	}

	/** Takes away what has melted. */
	static void age(Skating.Rider r) {
		int life = r.params.trail();
		for (Iterator<Point> it = r.trail.iterator(); it.hasNext(); ) {
			if (Skating.clock() - it.next().born < life) break;
			it.remove();
		}
	}

	/** How wide the ice is at this age: as wide as it came out ahead of the blades, then it melts in from the sides. */
	private static float width(float age, int life) {
		float grow = Mth.clamp(0.9f + age / 20f, 0, 1), melt = Mth.clamp((life - age) / (life * 0.35f), 0, 1);
		return HALF * grow * (float) Math.sqrt(melt);
	}

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		Vec3 camera = event.getCamera().getPosition();
		float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
		MultiBufferSource.BufferSource buffers = null;
		VertexConsumer vc = null;
		PoseStack pose = event.getPoseStack();
		int every = AuraClientConfig.effectLevel() == AuraClientConfig.EffectLevel.MINIMAL ? 48 : 96;
		for (Skating.Rider r : Skating.all()) {
			if (r.trail.isEmpty()) continue;
			if (vc == null) {
				buffers = mc.renderBuffers().bufferSource();
				vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
				pose.pushPose();
			}
			float now = Skating.clock() + partial;
			int life = r.params.trail();
			boolean live = r.on && r.ground && !r.lifted && mc.level.getEntity(r.id) instanceof AbstractClientPlayer;
			RUN.clear();
			for (Point b : r.trail) {
				if (!b.open && !RUN.isEmpty()) {
					run(vc, pose, camera, now, life, every, true);
					RUN.clear();
				}
				RUN.add(b);
			}
			Point a = RUN.get(RUN.size() - 1);
			run(vc, pose, camera, now, life, every, !live);
			// on to the blades, and ahead of them
			if (live && mc.level.getEntity(r.id) instanceof AbstractClientPlayer p) {
				Vec3 at = p.getPosition(partial);
				double y = at.y + Mth.lerp(partial, r.rampO, r.ramp);
				float way = r.headed ? Mth.rotLerp(partial, r.headingO, r.heading) : p.yBodyRot, sx = -Mth.cos(way * Mth.DEG_TO_RAD), sz = -Mth.sin(way * Mth.DEG_TO_RAD);
				float along = a.along + (float) Math.sqrt((at.x - a.x) * (at.x - a.x) + (at.z - a.z) * (at.z - a.z)) / REPEAT;
				Point feet = new Point(at.x, y, at.z, sx, sz, along, a.born, true, a.n);
				// between ticks the feet can still be behind the newest point: the front then starts from that
				boolean ahead = (at.x - a.x) * -sz + (at.z - a.z) * sx >= 0;
				if (RUN.size() > 1 || ahead) strip(vc, pose, camera, a, at.x, y, at.z, sx, sz, along, width(now - a.born, life), HALF * 0.9f);
				front(r, p, feet, way, vc, pose, camera, partial);
			}
		}
		if (vc == null) return;
		buffers.endBatch();
		pose.popPose();
	}

	private static final float PIECE = 0.25f, CAP = 0.8f;
	/** Samples before and after a spot that lift the ice over a step (as SkateGround.ice): 1 block. */
	private static final int RAMP = 4, MOST = 24, SAMPLES = MOST + 3 * RAMP + 1;
	private static final float[] GROUND = new float[SAMPLES], HULL = new float[SAMPLES], PW = new float[SAMPLES];
	private static final double[] XS = new double[SAMPLES], ZS = new double[SAMPLES], PX = new double[SAMPLES], PY = new double[SAMPLES], PZ = new double[SAMPLES];
	private static final java.util.ArrayList<Point> RUN = new java.util.ArrayList<>();

	/** The share of the width this far from a strip's end: a round end. */
	private static float cap(float left) {
		return left >= CAP ? 1 : Mth.sqrt(Math.max(0, 1 - (1 - left / CAP) * (1 - left / CAP)));
	}

	/** One strip, from where the blades came down to where they left ({@code ended}) or are now; its ends are round. */
	private static void run(VertexConsumer vc, PoseStack pose, Vec3 camera, float now, int life, int every, boolean ended) {
		float total = 0;
		for (int i = 1; i < RUN.size(); i++) total += (RUN.get(i).along - RUN.get(i - 1).along) * REPEAT;
		boolean started = !RUN.get(0).open;
		float done = 0;
		for (int i = 1; i < RUN.size(); i++) {
			Point a = RUN.get(i - 1), b = RUN.get(i);
			float length = (b.along - a.along) * REPEAT, wa = width(now - a.born, life), wb = width(now - b.born, life);
			if (camera.distanceToSqr(b.x, b.y, b.z) < every * every) {
				boolean round = started && done < CAP || ended && total - done - length < CAP;
				int parts = round ? Math.max(1, Mth.ceil(length / 0.1f)) : 1;
				Point from = a;
				float w0 = wa * ends(done, total, started, ended);
				for (int k = 1; k <= parts; k++) {
					float t = (float) k / parts, w1 = Mth.lerp(t, wa, wb) * (round ? ends(done + length * t, total, started, ended) : 1);
					Point to = k == parts ? b : new Point(Mth.lerp(t, a.x, b.x), Mth.lerp(t, a.y, b.y), Mth.lerp(t, a.z, b.z), Mth.lerp(t, a.sx, b.sx), Mth.lerp(t, a.sz, b.sz), Mth.lerp(t, a.along, b.along), a.born, true, a.n);
					strip(vc, pose, camera, from, to.x, to.y, to.z, to.sx, to.sz, to.along, w0, w1);
					from = to;
					w0 = w1;
				}
			}
			done += length;
		}
	}

	private static float ends(float at, float total, boolean started, boolean ended) {
		return (started ? cap(at) : 1) * (ended ? cap(total - at) : 1);
	}

	/** How far the ice reaches ahead of the blades; a little even when standing, so it never ends in a straight cut. */
	private static float length(Skating.Rider r, AbstractClientPlayer p, float partial) {
		Minecraft mc = Minecraft.getInstance();
		boolean eyes = p == mc.player && mc.options.getCameraType().isFirstPerson();
		return Math.max(0.55f, (eyes ? AHEAD_OWN + AHEAD_FAST * Mth.lerp(partial, r.barO, r.bar) : AHEAD) * Mth.lerp(partial, r.reachO, r.reach));
	}

	/**
	 * Works out the way of the ice ahead of a spot into PX, PY, PZ (one entry every PIECE, 0 = the spot itself) and PW (its
	 * heading): it bends with the curve and lies over steps as a ramp. Returns how long it can be: a wall or a drop ends it.
	 */
	private static float plan(Skating.Rider r, AbstractClientPlayer p, double x, double y, double z, float way, float length, float partial) {
		int parts = Math.min(MOST, Mth.ceil(length / PIECE)), feet = 2 * RAMP, n = feet + parts + RAMP + 1;
		double speed = Mth.lerp(partial, r.speedO, r.speed);
		float bend = speed < 0.05 ? 0 : (float) Mth.clamp(Mth.lerp(partial, r.curveO, r.curve) / speed * PIECE, -5, 5);
		XS[feet] = x;
		ZS[feet] = z;
		float to = way;
		PW[0] = way;
		for (int i = feet + 1; i < n; i++) {
			if (i - feet <= parts) to += bend;
			PW[i - feet] = to;
			XS[i] = XS[i - 1] - Mth.sin(to * Mth.DEG_TO_RAD) * PIECE;
			ZS[i] = ZS[i - 1] + Mth.cos(to * Mth.DEG_TO_RAD) * PIECE;
		}
		for (int i = feet - 1; i >= 0; i--) {
			XS[i] = XS[i + 1] + Mth.sin(way * Mth.DEG_TO_RAD) * PIECE;
			ZS[i] = ZS[i + 1] - Mth.cos(way * Mth.DEG_TO_RAD) * PIECE;
		}
		GROUND[feet] = level(p, XS[feet], ZS[feet], y, 0);
		int end = n;
		for (int i = feet + 1; i < n; i++) {
			float h = end < n ? Float.NaN : SkateGround.height(p.level(), XS[i], ZS[i], y + GROUND[i - 1]);
			if (Float.isNaN(h) && end == n) end = i;
			GROUND[i] = Float.isNaN(h) ? GROUND[i - 1] : (float) (h - y);
		}
		for (int i = feet - 1; i >= 0; i--) GROUND[i] = level(p, XS[i], ZS[i], y, GROUND[i + 1]);
		for (int i = 0; i < n; i++) {
			HULL[i] = GROUND[i];
			for (int j = Math.max(0, i - RAMP); j <= Math.min(n - 1, i + RAMP); j++) HULL[i] = Math.max(HULL[i], GROUND[j]);
		}
		float off = -mean(feet, n);
		for (int i = 0; i <= parts; i++) {
			PX[i] = XS[feet + i];
			PZ[i] = ZS[feet + i];
			PY[i] = y + mean(feet + i, n) + off * Math.max(0, 1 - i * PIECE / 1.5f);
		}
		return Math.min(Math.min(length, parts * PIECE), (end - 1 - feet) * PIECE) - 0.001f;
	}

	/** The ice growing ahead of the blades: one even sheet with a round front that glides along between ticks too. */
	private static void front(Skating.Rider r, AbstractClientPlayer p, Point from, float way, VertexConsumer vc, PoseStack pose, Vec3 camera, float partial) {
		float length = plan(r, p, from.x, from.y, from.z, way, length(r, p, partial), partial), wa = HALF * 0.9f, at = 0;
		if (length < 0.05f) return;
		while (at < length) {
			// finer towards the round end
			float left = length - at, next = left > CAP + PIECE ? (Mth.floor(at / PIECE + 0.001f) + 1) * PIECE : Math.min(length, at + 0.08f), t = next / PIECE;
			int i = Math.min((int) t, MOST - 1);
			t -= i;
			double x = Mth.lerp(t, PX[i], PX[i + 1]), y = Mth.lerp(t, PY[i], PY[i + 1]), z = Mth.lerp(t, PZ[i], PZ[i + 1]);
			float head = Mth.lerp(t, PW[i], PW[i + 1]), sx = -Mth.cos(head * Mth.DEG_TO_RAD), sz = -Mth.sin(head * Mth.DEG_TO_RAD), wb = HALF * 0.9f * cap(length - next), along = from.along + (next - at) / REPEAT;
			strip(vc, pose, camera, from, x, y, z, sx, sz, along, wa, wb);
			from = new Point(x, y, z, sx, sz, along, from.born, true, from.n);
			wa = wb;
			at = next;
		}
	}

	private static float level(AbstractClientPlayer p, double x, double z, double base, float or) {
		float h = SkateGround.height(p.level(), x, z, base + or);
		return Float.isNaN(h) ? or : (float) (h - base);
	}

	private static float mean(int at, int n) {
		float sum = 0;
		for (int j = at - RAMP; j <= at + RAMP; j++) sum += HULL[Mth.clamp(j, 0, n - 1)];
		return sum / (2 * RAMP + 1);
	}

	private static void strip(VertexConsumer vc, PoseStack pose, Vec3 camera, Point a, double x, double y, double z, float sx, float sz, float along, float wa, float wb) {
		int light = LevelRenderer.getLightColor(Minecraft.getInstance().level, BlockPos.containing(x, y + 0.3, z));
		// crossing strips must not flicker: each one lies a hair higher than the one before
		double lie = 0.016 + (a.n & 15) * 0.0008;
		quad(vc, pose, camera, a.x, a.y + lie, a.z, a.sx, a.sz, wa, a.along, x, y + lie, z, sx, sz, wb, along, light);
	}

	private static void quad(VertexConsumer vc, PoseStack pose, Vec3 c, double ax, double ay, double az, float asx, float asz, float aw, float av,
							 double bx, double by, double bz, float bsx, float bsz, float bw, float bv, int light) {
		vertex(vc, pose, ax - c.x - asx * aw, ay - c.y, az - c.z - asz * aw, 0, av, light);
		vertex(vc, pose, bx - c.x - bsx * bw, by - c.y, bz - c.z - bsz * bw, 0, bv, light);
		vertex(vc, pose, bx - c.x + bsx * bw, by - c.y, bz - c.z + bsz * bw, 1, bv, light);
		vertex(vc, pose, ax - c.x + asx * aw, ay - c.y, az - c.z + asz * aw, 1, av, light);
	}

	private static void vertex(VertexConsumer vc, PoseStack pose, double x, double y, double z, float u, float v, int light) {
		vc.addVertex(pose.last(), (float) x, (float) y, (float) z).setColor(255, 255, 255, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(light).setNormal(pose.last(), 0, 1, 0);
	}
}
