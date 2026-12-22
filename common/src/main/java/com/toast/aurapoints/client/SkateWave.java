package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.toast.aurapoints.ability.Avalanche;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.RiftInputPacket;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLevelStageEvent;
import com.toast.aurapoints.shim.neoforge.client.event.ViewportEvent;
import com.toast.aurapoints.shim.neoforge.network.PacketDistributor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * CLIENT ONLY. The Skater's Avalanche (ability/Avalanche) as everybody sees it: a body of snow whose front carries the skater,
 * lumps rolling over its crest and down the face, powder flying off it. While someone rides, it is wherever they are and turns
 * with them; left alone it rolls straight on. It follows the ground; no block is ever touched.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class SkateWave {

	private SkateWave() {
	}

	private static final ResourceLocation SNOW = ResourceLocation.withDefaultNamespace("textures/block/snow.png"), ICE = ResourceLocation.withDefaultNamespace("textures/block/packed_ice.png");
	/** How far the snow reaches in front of the skater, how much further its two ends run ahead, and behind them. */
	private static final float AHEAD = 1.8f, HORNS = 2.4f, BEHIND = 6.5f;
	/** How high the snow lifts them. */
	static final float LIFT = 1.05f;
	private static final int COLUMNS = 9, ROWS = 4, SINK = 30;

	static final class Wave {
		final int owner, born = Skating.clock(), ticks;
		final double speed, turn;
		final float half, high;
		boolean ridden = true, placed;
		int ended = -1, held;
		double x, y, z, xO, yO, zO;
		float yaw, yawO;
		/** How far the snow has rolled, in passes from tail to toe. */
		float flow, flowO;
		/** The ground under it, as offsets to y: columns from left to right, rows from the front to the back. */
		final float[] ground = new float[COLUMNS * ROWS], groundO = new float[COLUMNS * ROWS];

		Wave(int owner, double speed, double turn, float half, float high, int ticks) {
			this.owner = owner;
			this.speed = speed;
			this.turn = turn;
			this.half = half;
			this.high = high;
			this.ticks = ticks;
		}

		int age() {
			return Skating.clock() - born;
		}
	}

	private static final Map<Integer, Wave> WAVES = new HashMap<>();

	static Iterable<Wave> all() {
		return WAVES.values();
	}

	/** The wave this player rides, null = none. */
	static Wave ridden(int id) {
		Wave w = WAVES.isEmpty() ? null : WAVES.get(id);
		return w != null && w.ridden && w.ended < 0 ? w : null;
	}

	/** wave,ride,speed,turn,half,high,ticks | wave,loose,x,y,z,yaw,speed | wave,end,1 = still ridden (ability/Avalanche). */
	static void onPacket(int id, String[] p) {
		try {
			Wave w = WAVES.get(id);
			switch (p[1]) {
				case "ride" -> WAVES.put(id, new Wave(id, Double.parseDouble(p[2]), Double.parseDouble(p[3]), Float.parseFloat(p[4]), Float.parseFloat(p[5]), Integer.parseInt(p[6])));
				case "loose" -> {
					if (w == null) return;
					double x = Double.parseDouble(p[2]), y = Double.parseDouble(p[3]), z = Double.parseDouble(p[4]);
					// your own already rolls on from where you left it
					if (w.ridden) {
						w.ridden = false;
						if (!w.placed) {
							w.x = w.xO = x;
							w.y = w.yO = y;
							w.z = w.zO = z;
							w.placed = true;
						}
						w.yaw = w.yawO + Mth.wrapDegrees(Float.parseFloat(p[5]) - w.yawO);
					}
				}
				case "end" -> {
					if (w == null || w.ended >= 0) return;
					w.ended = Skating.clock();
					if (p[2].equals("1") && Skating.own() != null && Skating.own().id == id) SkateDrive.fling();
				}
				default -> {
				}
			}
		} catch (RuntimeException ignored) {
			// not one of ours
		}
	}

	/** You jump off: it goes on without you. */
	static void leap(Wave w) {
		w.ridden = false;
		PacketDistributor.sendToServer(new RiftInputPacket(RiftInputPacket.SKATE_SPIN, 0, 2));
	}

	/** The top of the ground here: at most {@code up} above {@code near} or 6 below it (as Avalanche.floor); NaN = none. */
	private static double floor(Level level, double x, double z, double near, double up) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int y = Mth.floor(near + up); y >= Mth.floor(near) - 6; y--) {
			pos.set(Mth.floor(x), y, Mth.floor(z));
			var state = level.getBlockState(pos);
			if (state.isAir()) continue;
			var fluid = state.getFluidState();
			var shape = state.getCollisionShape(level, pos);
			double top = Math.max(shape.isEmpty() ? -1 : shape.max(Direction.Axis.Y), fluid.isEmpty() ? -1 : fluid.getHeight(level, pos));
			if (top >= 0 && y + top <= near + up + 0.01) return y + top;
		}
		return Double.NaN;
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		if (WAVES.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			WAVES.clear();
			return;
		}
		if (mc.isPaused()) return;
		for (Iterator<Wave> it = WAVES.values().iterator(); it.hasNext(); ) {
			Wave w = it.next();
			if (w.ended >= 0 && Skating.clock() - w.ended > SINK) {
				it.remove();
				continue;
			}
			// the server never said so (too far away, a lost rider)
			if (w.ended < 0 && w.age() > w.ticks + 60) w.ended = Skating.clock();
			tick(w, mc.level);
		}
	}

	private static void tick(Wave w, Level level) {
		w.xO = w.x;
		w.yO = w.y;
		w.zO = w.z;
		w.yawO = w.yaw;
		w.flowO = w.flow;
		System.arraycopy(w.ground, 0, w.groundO, 0, w.ground.length);
		boolean first = !w.placed;
		if (w.ended < 0) {
			if (w.ridden) {
				if (level.getEntity(w.owner) instanceof AbstractClientPlayer p) {
					Skating.Rider r = Skating.of(w.owner);
					w.x = p.getX();
					// in a hop the snow stays on the ground
					double y = floor(level, p.getX(), p.getZ(), p.getY(), 0.6);
					w.y = Double.isNaN(y) ? p.getY() : y;
					w.z = p.getZ();
					float yaw = r != null && r.headed ? r.heading : first ? p.getYRot() : w.yaw;
					w.yaw = first ? yaw : w.yaw + Mth.wrapDegrees(yaw - w.yaw) * 0.6f;
				}
			} else {
				double x = w.x - Mth.sin(w.yaw * Mth.DEG_TO_RAD) * w.speed, z = w.z + Mth.cos(w.yaw * Mth.DEG_TO_RAD) * w.speed, y = floor(level, x, z, w.y, Math.ceil(AuraConfig.FROST_SKATER_ULT_CLIMB + 1));
				if (!Double.isNaN(y)) {
					w.x = x;
					w.y = y;
					w.z = z;
				}
			}
			w.placed = true;
		}
		// the ground's offsets are measured from y: a step up must not lift the whole snow at once
		if (!first) for (int i = 0; i < w.ground.length; i++) w.ground[i] = (float) Mth.clamp(w.ground[i] - (w.y - w.yO), -6, 6);
		w.flow += 0.034f * (w.ended < 0 ? 1 : Math.max(0, 1 - (Skating.clock() - w.ended) / 14f));
		float sin = Mth.sin(w.yaw * Mth.DEG_TO_RAD), cos = Mth.cos(w.yaw * Mth.DEG_TO_RAD);
		for (int row = 0; row < ROWS; row++) {
			for (int c = 0; c < COLUMNS; c++) {
				float side = w.half * (2f * c / (COLUMNS - 1) - 1), ahead = AHEAD + HORNS - row * (AHEAD + HORNS + BEHIND) / (ROWS - 1);
				double y = floor(level, w.x - cos * side - sin * ahead, w.z - sin * side + cos * ahead, w.y, 3);
				// a wall or a cliff: the snow keeps its height there
				float at = Double.isNaN(y) ? 0 : (float) Mth.clamp(y - w.y, -5, 3);
				int i = row * COLUMNS + c;
				w.ground[i] = first ? at : w.ground[i] + (at - w.ground[i]) * 0.45f;
				if (first) w.groundO[i] = at;
			}
		}
		if (first) {
			w.xO = w.x;
			w.yO = w.y;
			w.zO = w.z;
			w.yawO = w.yaw;
		}
		powder(w, level, sin, cos);
	}

	/** Snow flying off the crest and out from under the toe. */
	private static void powder(Wave w, Level level, float sin, float cos) {
		float there = there(w, 1) * (1 - gone(w, 1));
		if (there < 0.1f) return;
		var random = level.random;
		var snow = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState());
		int n = Math.round(26 * there * AuraClientConfig.effectKeep());
		double go = w.ended < 0 ? w.speed : 0;
		boolean mine = w.ridden && Minecraft.getInstance().player != null && Minecraft.getInstance().player.getId() == w.owner;
		for (int i = 0; i < n; i++) {
			float u = random.nextFloat() * 2 - 1, side = u * w.half;
			boolean toe = random.nextInt(3) != 0;
			// not into the rider's own eyes
			if (mine && Math.abs(side) < 1.6f) continue;
			float ahead = toe ? front(u) - 0.3f : -2.2f - random.nextFloat() * 2.5f, up = toe ? 0.3f : w.high * there * (1 - 0.35f * u * u);
			double x = w.x - cos * side - sin * ahead, z = w.z - sin * side + cos * ahead, y = w.y + up + ground(w.ground, u, ahead);
			double vx = -sin * go * (toe ? 1.15 : 0.35) + (random.nextDouble() - 0.5) * 0.12, vz = cos * go * (toe ? 1.15 : 0.35) + (random.nextDouble() - 0.5) * 0.12;
			switch (random.nextInt(5)) {
				case 0 -> level.addParticle(snow, x, y, z, vx, 0.25, vz);
				case 1 -> level.addParticle(ParticleTypes.POOF, x, y, z, vx, toe ? 0.06 : 0.1, vz);
				default -> level.addParticle(ParticleTypes.SNOWFLAKE, x, y, z, vx, toe ? 0.1 : 0.16, vz);
			}
		}
	}

	// ---- its shape ----

	private static float ease(float t) {
		t = Mth.clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}

	/** 0..1: it breaks loose and grows. */
	private static float there(Wave w, float partial) {
		return ease((w.age() + partial) / Avalanche.BREAK_LOOSE);
	}

	/** 0..1: it has come to rest and settles into the ground. */
	private static float gone(Wave w, float partial) {
		return w.ended < 0 ? 0 : ease((Skating.clock() - w.ended + partial) / SINK);
	}

	private static float front(float u) {
		return AHEAD + HORNS * u * u;
	}

	private static float ground(float[] g, float u, float ahead) {
		float c = Mth.clamp((u + 1) / 2 * (COLUMNS - 1), 0, COLUMNS - 1.001f), r = Mth.clamp((AHEAD + HORNS - ahead) / (AHEAD + HORNS + BEHIND) * (ROWS - 1), 0, ROWS - 1.001f);
		int ci = (int) c, ri = (int) r, i = ri * COLUMNS + ci;
		return Mth.lerp(r - ri, Mth.lerp(c - ci, g[i], g[i + 1]), Mth.lerp(c - ci, g[i + COLUMNS], g[i + COLUMNS + 1]));
	}

	/** What one frame needs. */
	private static final class Look {
		final float[] ground = new float[COLUMNS * ROWS];
		float half, high, seat, time;

		/** The snow's thickness: u across -1..1, q from the toe (0) to the tail (1). */
		float thick(float u, float q) {
			float edge = (1 - (float) Math.pow(Math.abs(u), 7)) * (1 - 0.3f * u * u), h = high * edge * (q < 0.42f ? (float) Math.pow(ease(q / 0.42f), 0.8) : 1 - ease((q - 0.42f) / 0.58f));
			float x = u * half, z = ahead(u, q);
			h *= 1 + 0.1f * Mth.sin(1.7f * x + time * 0.21f) * Mth.cos(1.1f * z - time * 0.27f) + 0.05f * Mth.sin(3.9f * x - time * 0.3f);
			if (seat > 0) {
				// a hollow in the face where the skater stands
				float cup = LIFT + Math.max(0, Math.abs(x) - 0.75f) * 0.38f + Math.max(0, -z - 0.7f) * 1.7f;
				h = Mth.lerp(seat, h, Math.min(h, cup));
			}
			return h;
		}

		float ahead(float u, float q) {
			return Mth.lerp(q, front(u), -BEHIND);
		}
	}

	private static final Look LOOK = new Look();
	private static final int ACROSS = 24, ALONG = 16, LUMPS = 150;
	private static final Vector3f[][] NET = new Vector3f[ALONG + 1][ACROSS + 1];

	static {
		for (Vector3f[] row : NET) for (int i = 0; i < row.length; i++) row[i] = new Vector3f();
	}

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || WAVES.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		Vec3 camera = event.getCamera().getPosition();
		float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
		PoseStack pose = event.getPoseStack();
		MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
		for (Wave w : WAVES.values()) {
			if (!w.placed || camera.distanceToSqr(w.x, w.y, w.z) > 160 * 160) continue;
			Vec3 at = new Vec3(Mth.lerp(partial, w.xO, w.x), Mth.lerp(partial, w.yO, w.y), Mth.lerp(partial, w.zO, w.z));
			float there = there(w, partial), gone = gone(w, partial);
			Skating.Rider r = Skating.of(w.owner);
			Look l = LOOK;
			for (int i = 0; i < l.ground.length; i++) l.ground[i] = Mth.lerp(partial, w.groundO[i], w.ground[i]);
			l.half = w.half;
			l.high = w.high * (0.25f + 0.75f * there) * (1 - gone);
			l.seat = w.ridden && r != null ? ease(Mth.lerp(partial, r.waveO, r.wave)) : 0;
			l.time = w.age() + partial;
			pose.pushPose();
			pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
			pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180 - Mth.rotLerp(partial, w.yawO, w.yaw)));
			// breaking loose it comes up from behind; coming to rest it slumps forward a little
			pose.translate(0, -0.25f * gone, 10 * (1 - there) - 1.4f * gone);
			int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(at.x, at.y + 1.5, at.z));
			body(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(SNOW)), l, light);
			float flow = Mth.lerp(partial, w.flowO, w.flow), size = (0.4f + 0.6f * there) * (1 - 0.8f * gone);
			int n = Math.round(LUMPS * Math.max(0.45f, AuraClientConfig.effectKeep()));
			lumps(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(SNOW)), l, flow, size, 0, n, light);
			lumps(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(ICE)), l, flow, size * 0.6f, 1000, n / 8, light);
			pose.popPose();
		}
		buffers.endBatch();
	}

	/** The mass itself: in its own frame -z is ahead and +x to the right. */
	private static void body(PoseStack pose, VertexConsumer vc, Look l, int light) {
		for (int j = 0; j <= ALONG; j++) {
			float q = (float) j / ALONG;
			for (int i = 0; i <= ACROSS; i++) {
				float u = 2f * i / ACROSS - 1, z = l.ahead(u, q);
				NET[j][i].set(u * l.half, ground(l.ground, u, z) + l.thick(u, q) - 0.06f, -z);
			}
		}
		Vector3f a = new Vector3f(), b = new Vector3f();
		for (int j = 0; j < ALONG; j++) {
			for (int i = 0; i < ACROSS; i++) {
				Vector3f p = NET[j][i], q = NET[j][i + 1], r = NET[j + 1][i + 1], s = NET[j + 1][i];
				Vector3f normal = r.sub(p, a).cross(s.sub(q, b)).normalize();
				if (!normal.isFinite()) normal.set(0, 1, 0);
				if (normal.y < 0) normal.negate();
				// blue in the hollows and at the foot of the face, white on top
				float bright = Mth.clamp(0.45f + 0.75f * normal.y + 0.05f * p.y, 0.55f, 1);
				int red = Math.round(255 * Mth.lerp(bright, 0.62f, 1)), green = Math.round(255 * Mth.lerp(bright, 0.8f, 1));
				float slide = l.time * 0.05f;
				vertex(vc, pose, p, p.x, p.z + slide, red, green, normal, light);
				vertex(vc, pose, q, q.x, q.z + slide, red, green, normal, light);
				vertex(vc, pose, r, r.x, r.z + slide, red, green, normal, light);
				vertex(vc, pose, s, s.x, s.z + slide, red, green, normal, light);
			}
		}
	}

	private static float hash(int n) {
		n = (n << 13) ^ n;
		return ((n * (n * n * 15731 + 789221) + 1376312589) & 0x7fffffff) / 2147483647f;
	}

	/** Lumps rolling with it: up its back, over the crest, faster and faster down the face, and under. */
	private static void lumps(PoseStack pose, VertexConsumer vc, Look l, float flow, float scale, int seed, int n, int light) {
		Matrix3f turn = new Matrix3f();
		Vector3f at = new Vector3f();
		for (int i = 0; i < n; i++) {
			float t = flow * (0.8f + 0.5f * hash(seed + i * 5 + 1)) + hash(seed + i * 5 + 2);
			int pass = (int) t;
			t -= pass;
			int s = seed + i * 5 + pass * 7919;
			float u = (hash(s + 3) * 2 - 1) * 0.97f, q = 1 - (float) Math.pow(t, 1.5) * 1.02f;
			if (q < 0) q = 0;
			float z = l.ahead(u, q), x = u * l.half, size = (0.45f + 0.85f * hash(s + 4) * hash(s + 5)) * scale * ease(t / 0.15f) * ease((1 - t) / 0.08f) * (1 - 0.25f * u * u);
			// small around the skater, so that they stay in sight
			size = Math.min(size, Mth.lerp(l.seat, 9, 0.16f + 0.5f * Math.max(0, Mth.sqrt(x * x + (z + 0.3f) * (z + 0.3f)) - 0.9f)));
			if (size < 0.03f) continue;
			at.set(x, ground(l.ground, u, z) + l.thick(u, q) + size * 0.12f, -z);
			// over the top towards the front
			turn.rotationYXZ((hash(s + 6) - 0.5f) * 1.2f, -t * (9 + 5 * hash(s + 7)), hash(s + 8) * 3);
			cube(pose, vc, at, turn, size, light, hash(s + 9));
		}
	}

	private static final float[][] FACES = {{0, 1, 0, 1, 0, 0, 0, 0, 1}, {0, -1, 0, 1, 0, 0, 0, 0, 1}, {1, 0, 0, 0, 0, 1, 0, 1, 0}, {-1, 0, 0, 0, 0, 1, 0, 1, 0}, {0, 0, 1, 1, 0, 0, 0, 1, 0}, {0, 0, -1, 1, 0, 0, 0, 1, 0}};
	private static final int[][] CORNERS = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
	private static final Vector3f V = new Vector3f(), NORMAL = new Vector3f();

	private static void cube(PoseStack pose, VertexConsumer vc, Vector3f at, Matrix3f turn, float size, int light, float uv) {
		float h = size / 2;
		for (float[] f : FACES) {
			turn.transform(NORMAL.set(f[0], f[1], f[2]));
			float bright = 0.8f + 0.2f * Math.max(0, NORMAL.y);
			// snow is lit through: its shaded sides are never dark
			NORMAL.y += 1.1f;
			NORMAL.normalize();
			int red = Math.round(255 * Mth.lerp(bright, 0.7f, 1)), green = Math.round(255 * Mth.lerp(bright, 0.85f, 1));
			for (int[] c : CORNERS) {
				turn.transform(V.set(f[0] + c[0] * f[3] + c[1] * f[6], f[1] + c[0] * f[4] + c[1] * f[7], f[2] + c[0] * f[5] + c[1] * f[8]).mul(h)).add(at);
				vertex(vc, pose, V, uv + (c[0] + 1) * h * 0.9f, uv + (c[1] + 1) * h * 0.9f, red, green, NORMAL, light);
			}
		}
	}

	private static void vertex(VertexConsumer vc, PoseStack pose, Vector3f p, float u, float v, int red, int green, Vector3f n, int light) {
		vc.addVertex(pose.last(), p.x, p.y, p.z).setColor(red, green, 255, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose.last(), n.x, n.y, n.z);
	}

	// ---- the ground shakes ----

	@SubscribeEvent
	public static void onAngles(ViewportEvent.ComputeCameraAngles event) {
		if (WAVES.isEmpty() || AuraClientConfig.calm()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		float pt = (float) event.getPartialTick(), force = 0;
		for (Wave w : WAVES.values()) {
			if (!w.placed) continue;
			double far = Math.sqrt(mc.player.distanceToSqr(w.x, w.y, w.z));
			boolean mine = w.ridden && w.owner == mc.player.getId();
			float age = w.age() + pt, f = age < Avalanche.BREAK_LOOSE + 6 ? 1.3f * ease(age / 6) : mine ? 0.35f : 1;
			// coming to rest: one last blow
			if (w.ended >= 0) f = 1.8f * (1 - ease((Skating.clock() - w.ended + pt) / 16));
			force = Math.max(force, f * (float) Mth.clamp(1.2 - far / 32, 0, 1));
		}
		if (force <= 0) return;
		float t = Skating.clock() + pt;
		event.setPitch(event.getPitch() + force * 0.8f * Mth.sin(t * 2.3f) * Mth.cos(t * 0.9f));
		event.setYaw(event.getYaw() + force * 0.6f * Mth.sin(t * 1.9f + 1));
		event.setRoll(event.getRoll() + force * 0.9f * Mth.sin(t * 2.7f + 2));
	}
}
