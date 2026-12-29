package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.toast.aurapoints.network.BendingAnimPacket;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/** CLIENT ONLY. Soul Lanterns (spirit_fx ANIMATION.md, soul_lantern): the lantern, the edge of its light on the ground, and the way to it for whoever has to reach it. */
final class SpiritLanterns {

	private SpiritLanterns() {
	}

	static final class Lantern {
		int born, live, ends, gone = -1;
		boolean saved;
		Vec3 at;
		double radius;
		Edge edge;
	}

	static final Map<Integer, Lantern> LANTERNS = new HashMap<>();
	private static final int APPEAR = 16, SAVES = 24, OUT = 20;

	static void lantern(int owner, String[] p) {
		int id = SpiritFx.whole(p, 1), left = SpiritFx.whole(p, 6), total = SpiritFx.whole(p, 7);
		Lantern l = LANTERNS.get(id);
		if (l == null) {
			l = new Lantern();
			l.born = left < total - 10 ? SpiritFx.clock - 100 : SpiritFx.clock;
			LANTERNS.put(id, l);
			if (l.born == SpiritFx.clock) SpiritFx.gesture(owner, BendingAnimPacket.SPIRIT_LANTERN);
		}
		l.at = SpiritFx.vec(p, 2);
		l.radius = SpiritFx.num(p, 5);
		l.live = SpiritFx.clock + 50;
		l.ends = SpiritFx.clock + left;
	}

	static void gone(int id, boolean saved) {
		Lantern l = LANTERNS.get(id);
		if (l == null || l.gone >= 0) return;
		l.gone = SpiritFx.clock;
		l.saved = saved;
		if (saved) SpiritDraw.ring(SpiritDraw.MIST, l.at.add(0, 0.6, 0), 24, 1.1, 0.16);
	}

	static void clear() {
		LANTERNS.clear();
	}

	static boolean idle() {
		return LANTERNS.isEmpty();
	}

	static void tick() {
		int clock = SpiritFx.clock;
		LANTERNS.values().removeIf(l -> l.gone >= 0 && clock - l.gone > (l.saved ? SAVES : OUT));
		for (Lantern l : LANTERNS.values()) {
			if (l.gone < 0 && clock >= l.live) l.gone = clock;
			if (l.gone >= 0) continue;
			// the ground may change under it
			if (l.edge == null || (clock - l.born) % 60 == 0) l.edge = new Edge(l.at, l.radius, 72);
			if (clock - l.born == 6) SpiritDraw.ring(SpiritDraw.MIST, l.at.add(0, 0.1, 0), 14, 0.7, 0.05);
			if (clock % 2 == 0) {
				Vec3 at = l.edge.points[Minecraft.getInstance().level.random.nextInt(l.edge.n)];
				if (at != null) SpiritDraw.mote(SpiritDraw.MIST, at.x, at.y + 0.1, at.z, 0, 0.03, 0);
			}
		}
	}

	/** The nearest one that still burns, or null. */
	static Lantern nearest(Vec3 to) {
		Lantern best = null;
		for (Lantern l : LANTERNS.values()) if (l.gone < 0 && (best == null || l.at.distanceToSqr(to) < best.at.distanceToSqr(to))) best = l;
		return best;
	}

	static void render(PoseStack pose, MultiBufferSource buffers, Camera camera, float partial, float now) {
		if (LANTERNS.isEmpty()) return;
		Vec3 cam = camera.getPosition();
		Minecraft mc = Minecraft.getInstance();
		for (Lantern l : LANTERNS.values()) {
			boolean wanted = false;
			for (var s : SpiritFx.SOULS.entrySet()) {
				if (s.getValue().why != 1) continue;
				Entity e = SpiritFx.entity(s.getKey());
				if (e != null && e.position().distanceToSqr(l.at) < (l.radius + 4) * (l.radius + 4)) wanted = true;
			}
			pose.pushPose();
			pose.translate(l.at.x - cam.x, l.at.y - cam.y, l.at.z - cam.z);
			model(l, wanted, pose, buffers, now);
			pose.popPose();
			if (l.edge == null) continue;
			float t = now - l.born, open = SpiritDraw.ease((t - 8) / 8), left = l.ends - now;
			if (l.gone >= 0) open *= 1 - SpiritDraw.ease((now - l.gone) / 12);
			// it draws in at the very end
			else if (left < 40) open *= 0.55f + 0.45f * Math.max(0, left) / 40;
			l.edge.render(SpiritDraw.band(buffers), pose.last(), cam, open, wanted ? 0xFFE6FFF5 : 0xFF8FE3CF, now);
			if (l.gone < 0 && mc.player != null && !mc.options.hideGui) {
				var own = SpiritFx.SOULS.get(mc.player.getId());
				if (own != null && own.why == 1) SpiritDraw.sign(pose, buffers, camera, l.at.add(0, 1.9, 0), 1.3f, "▼", 0xFFE6FFF5, null, 0);
			}
		}
	}

	/** Its parts, moved by the tables. */
	private static void model(Lantern l, boolean wanted, PoseStack pose, MultiBufferSource buffers, float now) {
		float t = now - l.born, up = 0, frameXZ = 1, frameY = 1, flameXZ, flameY, flameRx = 0, flameRz = 0, ringUp = 0, ringTurn, ringXZ = 1, ringY = 1;
		if (l.gone >= 0) {
			float g = now - l.gone;
			if (l.saved) {
				flameXZ = SpiritDraw.key(g, 0, 1, 3, 0.5f, 7, 1.3f, 12, 1.2f, 24, 0);
				flameY = SpiritDraw.key(g, 0, 1, 3, 0.5f, 7, 1.6f, 12, 1.4f, 24, 0);
				frameXZ = frameY = SpiritDraw.key(g, 0, 1, 17, 1, 24, 0);
				ringUp = SpiritDraw.key(g, 0, 0, 7, 9, 24, 22);
				ringXZ = SpiritDraw.key(g, 0, 1, 7, 1.15f, 24, 0);
				ringTurn = SpiritDraw.key(g, 0, 0, 24, 400);
			} else {
				flameXZ = SpiritDraw.key(g, 0, 1, 4, 1.1f, 7, 0.8f, 12, 0);
				flameY = SpiritDraw.key(g, 0, 1, 4, 0.5f, 7, 0.7f, 12, 0);
				ringUp = SpiritDraw.key(g, 0, 0, 5, 0, 12, -3.1f);
				ringTurn = SpiritDraw.key(g, 0, 0, 12, 20);
				frameXZ = frameY = ringXZ = ringY = SpiritDraw.key(g, 0, 1, 14, 1, 20, 0);
			}
		} else if (t < APPEAR) {
			up = SpiritDraw.key(t, 0, 14, 6, 0);
			frameXZ = SpiritDraw.key(t, 0, 0.3f, 4, 1, 6, 1.06f, 9, 1);
			frameY = SpiritDraw.key(t, 0, 0.3f, 4, 1, 6, 0.92f, 9, 1);
			flameXZ = SpiritDraw.key(t, 8, 0, 11, 0.8f, 16, 1);
			flameY = SpiritDraw.key(t, 8, 0, 11, 1.5f, 16, 1);
			ringXZ = ringY = SpiritDraw.key(t, 6, 0, 16, 1);
			ringTurn = SpiritDraw.key(t, 6, 0, 16, 120);
		} else {
			float i = (t - APPEAR) % 160, w = now % 20;
			ringTurn = 120 + i * 2.25f;
			if (wanted) {
				flameXZ = SpiritDraw.key(w, 0, 1, 3, 1.12f, 10, 0.9f, 20, 1);
				flameY = SpiritDraw.key(w, 0, 1, 3, 1.4f, 10, 0.85f, 20, 1);
				ringUp = SpiritDraw.key(w, 0, 0, 4, 1.6f, 20, 0);
				ringTurn = now * 9 % 360;
			} else {
				flameXZ = SpiritDraw.key(i, 0, 1, 13, 0.95f, 29, 1.04f, 47, 0.97f, 66, 1, 84, 1.05f, 101, 0.95f, 123, 1.02f, 142, 0.97f, 160, 1);
				flameY = SpiritDraw.key(i, 0, 1, 13, 1.09f, 29, 0.95f, 47, 1.06f, 66, 1, 84, 0.92f, 101, 1.1f, 123, 0.97f, 142, 1.05f, 160, 1);
				flameRx = SpiritDraw.key(i, 0, 0, 31, 3, 73, -3, 118, 2, 160, 0);
				flameRz = SpiritDraw.key(i, 0, 0, 31, 4, 73, -2, 118, -4, 160, 0);
				ringUp = 0.5f * Mth.sin(i / 160 * Mth.TWO_PI);
			}
		}
		int light = SpiritDraw.light(l.at.add(0, 0.5, 0)), lit = LightTexture.pack(Math.max(LightTexture.block(light), flameY > 0.1f ? 12 : 0), LightTexture.sky(light));
		SpiritDraw.part("soul_lantern_frame", pose, buffers, lit, 8, 0, 8, up, 0, 0, 0, frameXZ, frameY, frameXZ);
		SpiritDraw.part("soul_lantern_flame", pose, buffers, LightTexture.FULL_BRIGHT, 8, 2.5f, 8, up, flameRx, 0, flameRz, flameXZ, flameY, flameXZ);
		SpiritDraw.part("soul_lantern_ring", pose, buffers, lit, 8, 8, 8, up + ringUp, 0, ringTurn, 0, ringXZ, ringY, ringXZ);
	}

	// ---------------------------------------------------------------

	/** A thin broken line on the ground all round a point, over steps and slopes. */
	static final class Edge {
		final int n;
		final Vec3[] points;
		private final Vec3 middle;

		Edge(Vec3 middle, double radius, int n) {
			this.middle = middle;
			this.n = n;
			points = new Vec3[n];
			for (int i = 0; i < n; i++) {
				double a = Math.PI * 2 * i / n;
				points[i] = SpiritDraw.ground(middle.add(Math.cos(a) * radius, 0, Math.sin(a) * radius), 2.5, 5);
			}
		}

		void render(VertexConsumer to, PoseStack.Pose pose, Vec3 cam, float open, int argb, float now) {
			if (open < 0.03f) return;
			for (int i = 0; i < n; i++) {
				// three strokes, a gap; it turns slowly
				if (Math.floorMod(i + (int) (now / 6), 4) == 3) continue;
				Vec3 a = points[i], b = points[(i + 1) % n];
				if (a == null || b == null || Math.abs(a.y - b.y) > 0.6) continue;
				SpiritDraw.quad(to, pose, cam, argb, in(a, open, 0.08), in(a, open, 0), in(b, open, 0), in(b, open, 0.08));
			}
		}

		/** Drawn in to {@code open} of the way, and {@code less} blocks more. */
		private Vec3 in(Vec3 p, float open, double less) {
			double dx = p.x - middle.x, dz = p.z - middle.z, far = Math.max(0.01, Math.sqrt(dx * dx + dz * dz)), k = Math.max(0, open - less / far);
			return new Vec3(middle.x + dx * k, p.y + 0.03, middle.z + dz * k);
		}
	}
}
