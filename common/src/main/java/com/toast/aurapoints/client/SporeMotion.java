package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.util.Mth;

/**
 * CLIENT ONLY. How Spore's mushrooms, puffballs and crust move (client/SporeFx, client/SporeLayer): per model one or two parts, per part the
 * clips appear, idle (a loop), react and vanish. The keys are the model's own, in ticks; between them it goes smoothly ("~" = evenly).
 */
enum SporeMotion {

	PUFFBALL(9, 40, 5, 9, whole(EffectModels.PUFFBALL, 0,
			"scale 0:0.1 4:0.88,1.2,0.88 6:1.12,0.9,1.12 9:1",
			"scale 0:1 20:1.04,0.97,1.04 40:1",
			"scale 0:1 2:1.25,0.7,1.25 4:1.4,1.35,1.4 5:0",
			"scale 0:1 3:1.1,0.85,1.1 9:0.2,0.05,0.2")),
	BOUNCE(11, 60, 12, 10, whole(EffectModels.BOUNCE_CAP_STEM, 0,
			"scale 0:0.4,0.1,0.4 5:0.88,1.18,0.88 8:1.08,0.92,1.08 11:1",
			"scale 0:1 30:1.02,0.98,1.02 60:1",
			"scale 0:1 2:1.35,0.45,1.35 5:0.82,1.35,0.82 8:1.1,0.88,1.1 10:0.98,1.04,0.98 12:1",
			"scale 0:1 3:1.1,0.85,1.1 10:0.5,0.05,0.5"),
			whole(EffectModels.BOUNCE_CAP_CAP, 5.8f,
			"offset 0:0,-5.22,0 5:0,1.04,0 8:0,-0.46,0 11:0,0,0; scale 0:0.2 6:0.9 9:1.08,0.95,1.08 11:1",
			"rot 0:0,0,0 15:0,0,1.5 45:0,0,-1.5 60:0,0,0",
			"offset 0:0,0,0 2:0,-3.19,0 5:0,2.03,0 8:0,-0.7,0 10:0,0.23,0 12:0,0,0; scale 0:1 2:1.1,0.7,1.1 5:0.93,1.15,0.93 8:1.03,0.96,1.03 12:1",
			"offset 0:0,0,0 3:0,-0.87,0 10:0,-5.51,0; scale 0:1 4:1.05,0.8,1.05 10:0.2,0.1,0.2; rot 0:0,0,0 10:0,0,14")),
	ROOT(14, 80, 10, 14, whole(EffectModels.ROOT_CAP, 0,
			"scale 0:0.5,0.8,0.5 9:1.08,1.06,1.08 14:1; rot 0:0,-50,0 10:0,4,0 14:0,0,0; offset 0:0,-14,0 9:0,0.6,0 14:0,0,0",
			"rot 0:0,0,0 20:0,0,1.2 60:0,0,-1.2 80:0,0,0",
			"scale 0:1 3:1.15,0.8,1.15 6:0.92,1.14,0.92 10:1",
			"rot 0:0,0,0 14:0,60,0; offset 0:0,0,0 4:0,0.8,0 14:0,-16,0; scale 0:1 14:0.6,1,0.6")),
	SPROUT(9, 40, 6, 12, whole(EffectModels.SPROUT_CAP, 0,
			"scale 0:0.05 5:1.1,1.22,1.1 7:1.05,0.92,1.05 9:1; rot 0:0,0,12 6:0,0,-3 9:0,0,0",
			"rot 0:0,0,0 10:2,0,2 30:-2,0,-2 40:0,0,0",
			"scale 0:1 1:1.1,0.8,1.1 4:1.4,1.2,1.4 6:0",
			"scale 0:1 12:0.7,0.1,0.7; rot 0:0,0,0 12:30,0,8")),
	HEALING(12, 60, 5, 8, whole(EffectModels.HEALING_CAP, 0,
			"scale 0:0.3 5:1 8:1.12,0.82,1.12 12:1; offset 0:0,0,0 4:0,7,0 8:0,0,0 10:0,1,0 12:0,0,0",
			"rot~ 0:0,0,0 60:0,360,0; offset 0:0,0,0 30:0,1.6,0 60:0,0,0",
			"scale 0:1 2:1.2 5:0; offset 0:0,0,0 5:0,5,0",
			"scale 0:1 8:0")),
	/** It never stirs: a real mushroom stands still. */
	TRAP(16, 0, 8, 8, whole(EffectModels.TRAP_CAP_STEM, 0,
			"scale 0:0.1 16:1",
			"",
			"scale 0:1 1:1.1,0.8,1.1 3:0.8,2,0.8 5:1.15,0.85,1.15 8:1",
			"scale 0:1 8:0.6,0.05,0.6"),
			whole(EffectModels.TRAP_CAP_CAP, 4,
			"offset 0:0,-3.6,0 16:0,0,0; scale 0:0.1 16:1",
			"",
			"offset 0:0,0,0 1:0,-0.8,0 3:0,4,0 5:0,-0.6,0 8:0,0,0; scale 0:1 1:1.1,0.7,1.1 3:1.7,1.5,1.7 5:1.25,0.7,1.25 8:1; rot 0:0,0,0 3:0,40,0 8:0,0,0",
			"offset 0:0,0,0 8:0,-3.8,0; scale 0:1 8:0.1")),
	TRIP(12, 80, 16, 10, whole(EffectModels.TRIP_CAP_STEM, 0,
			"scale 0:0.4,0.1,0.4 5:0.88,1.18,0.88 8:1.08,0.92,1.08 11:1 12:1",
			"",
			"",
			"scale 0:1 3:1.1,0.85,1.1 10:0.5,0.05,0.5"),
			part(EffectModels.TRIP_CAP_CAP, 8.6f, 8.6f,
			"offset 0:0,-7.74,0 5:0,1.55,0 8:0,-0.69,0 11:0,0,0 12:0,0,0; scale 0:0.1 7:1.1,0.9,1.1 10:0.96,1.05,0.96 12:1; rot 0:0,-270,0 12:0,0,0",
			"rot~ 0:0,0,0 20:0,90,6 40:0,180,0 60:0,270,-6 80:0,360,0",
			"rot 0:0,0,0 16:0,720,0; scale 0:1 3:1.25,0.75,1.25 7:0.9,1.25,0.9 11:1.08,0.94,1.08 16:1",
			"offset 0:0,0,0 3:0,-1.29,0 10:0,-8.17,0; scale 0:1 10:0.05; rot 0:0,0,0 10:0,300,0")),
	/** The models are SporeLayer's: one a limb. */
	CRUST(10, 50, 5, 6, whole(null, 6,
			"scale 0:0.45 7:1.08 10:1",
			"scale 0:1 25:1.02,1,1.02 50:1",
			"scale 0:1 1:0.94 3:1.05 5:1",
			"scale 0:1 1:0.95 3:1.22 6:0"));

	final int appear, idle, react, vanish;
	private final Part[] parts;

	SporeMotion(int appear, int idle, int react, int vanish, Part... parts) {
		this.appear = appear;
		this.idle = idle;
		this.react = react;
		this.vanish = vanish;
		this.parts = parts;
	}

	/** Pivot x and y in model pixels (z is always the middle). */
	private record Part(ModelResourceLocation model, float x, float y, Track[] appear, Track[] idle, Track[] react, Track[] vanish) {
	}

	private static Part whole(ModelResourceLocation model, float y, String appear, String idle, String react, String vanish) {
		return part(model, 8, y, appear, idle, react, vanish);
	}

	private static Part part(ModelResourceLocation model, float x, float y, String appear, String idle, String react, String vanish) {
		return new Part(model, x, y, tracks(appear), tracks(idle), tracks(react), tracks(vanish));
	}

	private static final int SCALE = 0, ROT = 1, OFFSET = 2;

	private record Track(boolean even, float[] t, float[][] v) {

		float at(float now, int axis) {
			int n = t.length;
			if (now <= t[0]) return v[0][axis];
			if (now >= t[n - 1]) return v[n - 1][axis];
			int i = 0;
			while (now >= t[i + 1]) i++;
			float u = (now - t[i]) / (t[i + 1] - t[i]);
			return Mth.lerp(even ? u : u * u * (3 - 2 * u), v[i][axis], v[i + 1][axis]);
		}
	}

	/** "scale 0:0.1 9:1; rot~ 0:0,0,0 60:0,360,0": by channel. */
	private static Track[] tracks(String text) {
		Track[] out = new Track[3];
		if (text.isEmpty()) return out;
		for (String channel : text.split("; ")) {
			String[] p = channel.split(" ");
			boolean even = p[0].endsWith("~");
			String name = even ? p[0].substring(0, p[0].length() - 1) : p[0];
			float[] t = new float[p.length - 1];
			float[][] v = new float[t.length][];
			for (int i = 0; i < t.length; i++) {
				String[] key = p[i + 1].split(":"), xyz = key[1].split(",");
				t[i] = Float.parseFloat(key[0]);
				v[i] = new float[3];
				for (int a = 0; a < 3; a++) v[i][a] = Float.parseFloat(xyz[xyz.length == 1 ? 0 : a]);
			}
			out[name.equals("scale") ? SCALE : name.equals("rot") ? ROT : OFFSET] = new Track(even, t, v);
		}
		return out;
	}

	/** Where in its life a thing is, in ticks: since it appeared, since it last reacted and since it began to vanish (below 0 = not). */
	record Moment(float age, float reacted, float vanished) {
	}

	/** Moves the pose for this part; the model's box is (0,0,0) to (1,1,1) from here on. */
	private void move(PoseStack pose, Part p, Moment m) {
		float[] s = {1, 1, 1}, r = new float[3], o = new float[3];
		if (m.age < appear) add(p.appear, m.age, s, r, o);
		if (idle > 0) add(p.idle, m.age < 0 ? 0 : m.age % idle, s, r, o);
		if (m.reacted >= 0 && m.reacted <= react) add(p.react, m.reacted, s, r, o);
		if (m.vanished >= 0) add(p.vanish, m.vanished, s, r, o);
		pose.translate((p.x + o[0]) / 16, (p.y + o[1]) / 16, 0.5f + o[2] / 16);
		if (r[2] != 0) pose.mulPose(Axis.ZP.rotationDegrees(r[2]));
		if (r[1] != 0) pose.mulPose(Axis.YP.rotationDegrees(r[1]));
		if (r[0] != 0) pose.mulPose(Axis.XP.rotationDegrees(r[0]));
		// 0 would leave the normals without a direction
		pose.scale(Math.max(0.001f, s[0]), Math.max(0.001f, s[1]), Math.max(0.001f, s[2]));
		pose.translate(-p.x / 16, -p.y / 16, -0.5f);
	}

	private static void add(Track[] clip, float t, float[] s, float[] r, float[] o) {
		for (int a = 0; a < 3; a++) {
			if (clip[SCALE] != null) s[a] *= clip[SCALE].at(t, a);
			if (clip[ROT] != null) r[a] += clip[ROT].at(t, a);
			if (clip[OFFSET] != null) o[a] += clip[OFFSET].at(t, a);
		}
	}

	/** Every part; from the middle of the foot. */
	void draw(PoseStack pose, MultiBufferSource buffers, int light, Moment m) {
		for (Part p : parts) {
			pose.pushPose();
			pose.translate(-0.5f, 0, -0.5f);
			move(pose, p, m);
			EffectModels.render(p.model, pose, buffers, light, OverlayTexture.NO_OVERLAY);
			pose.popPose();
		}
	}

	/** One model with this one's moves; the pose is already at the corner of its box. */
	void draw(ModelResourceLocation model, PoseStack pose, MultiBufferSource buffers, int light, int overlay, Moment m) {
		pose.pushPose();
		move(pose, parts[0], m);
		EffectModels.render(model, pose, buffers, light, overlay);
		pose.popPose();
	}
}
