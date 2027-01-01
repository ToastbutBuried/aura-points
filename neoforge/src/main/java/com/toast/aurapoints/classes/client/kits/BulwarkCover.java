package com.toast.aurapoints.classes.client.kits;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.kits.PlayerClass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * CLIENT ONLY. The see-through shield in front of a covered friend, on the side their Bulwark faces: from there hits go to the
 * Bulwark. Only while it really works: their shield up and both close together. A few flat pieces, no entity.
 */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class BulwarkCover {
	private BulwarkCover() {
	}

	private static final class Cover {
		int friend, left, clang = -1;
		/** How far it has come up, 0..1. */
		float up, upO;
	}

	/** By the Bulwark's id. */
	private static final Map<Integer, Cover> ALL = new HashMap<>();
	private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
	private static final int CLANG = 7;

	static {
		Net.onClient("bulcov", t -> {
			if (t.getInt("n") <= 0) {
				ALL.remove(t.getInt("by"));
				return;
			}
			Cover c = new Cover();
			c.friend = t.getInt("id");
			c.left = t.getInt("n");
			ALL.put(t.getInt("by"), c);
		});
		Net.onClient("bulclang", t -> {
			Cover c = ALL.get(t.getInt("by"));
			if (c != null) c.clang = 0;
		});
	}

	/** The same the server asks before it hands a hit on. */
	private static boolean works(LivingEntity by, LivingEntity friend) {
		return by.isUsingItem() && BulwarkShield.isShield(by.getUseItem()) && by.distanceToSqr(friend) <= 25;
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (ALL.isEmpty() || mc.level == null || mc.isPaused()) return;
		ALL.entrySet().removeIf(e -> {
			Cover c = e.getValue();
			if (--c.left < 0 || !(mc.level.getEntity(e.getKey()) instanceof LivingEntity by) || !(mc.level.getEntity(c.friend) instanceof LivingEntity f) || !by.isAlive() || !f.isAlive()) return true;
			c.upO = c.up;
			c.up = works(by, f) ? Math.min(1, c.up + 0.34f) : 0;
			if (c.clang >= 0 && ++c.clang > CLANG) c.clang = -1;
			return false;
		});
	}

	@SubscribeEvent
	public static void onRender(RenderLevelStageEvent event) {
		if (ALL.isEmpty() || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		float t = event.getPartialTick().getGameTimeDeltaPartialTick(true);
		Vec3 cam = event.getCamera().getPosition();
		var buffers = mc.renderBuffers().bufferSource();
		// colour only: anything that writes depth would hide what is behind it
		RenderType type = RenderType.entityTranslucentEmissive(WHITE);
		for (var e : ALL.entrySet()) {
			Cover c = e.getValue();
			if (c.up <= 0 || !(mc.level.getEntity(e.getKey()) instanceof LivingEntity by) || !(mc.level.getEntity(c.friend) instanceof LivingEntity f) || !works(by, f)) continue;
			boolean own = f == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
			float yaw = Mth.rotLerp(t, by.yHeadRotO, by.yHeadRot), up = Mth.lerp(t, c.upO, c.up), hit = c.clang < 0 ? 0 : Math.max(0, 1 - (c.clang + t) / CLANG);
			float size = f.getBbHeight() / 1.8f * 1.25f * (1.3f - 0.3f * up);
			// it gives way a little under a hit
			double far = (own ? 1.1 : 0.45 + f.getBbWidth() / 2) - 0.14 * hit;
			// through their own eyes: only the edge, below what they look at
			double high = own ? f.getEyeHeight() - 0.42 - 0.44 * size : f.getBbHeight() * 0.5 + 0.12;
			Vec3 at = f.getPosition(t).add(Vec3.directionFromRotation(0, yaw).scale(far)).add(0, high, 0);
			float near = own ? 0.6f : Mth.clamp(((float) at.distanceTo(cam) - 0.5f) / 0.8f, 0, 1);
			if (near <= 0) continue;
			PoseStack pose = new PoseStack();
			pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
			pose.mulPose(Axis.YP.rotationDegrees(-yaw));
			pose.scale(size, size, size);
			draw(buffers.getBuffer(type), pose.last(), up * near, hit, own);
		}
		buffers.endBatch(type);
	}

	// ---- the shape: flat on top, sides going down into a point, bent a little round the friend

	private static final int N = 8;
	/** The edge, once round: {x, y}. The first N + 1 points are the top from left to right, the rest the bottom back again. */
	private static final float[][] EDGE = new float[2 * N + 2][];

	static {
		for (int i = 0; i <= N; i++) {
			float u = 2f * i / N - 1;
			EDGE[i] = new float[]{u * 0.44f, 0.44f - 0.05f * u * u};
			EDGE[2 * N + 1 - i] = new float[]{u * 0.44f, 0.02f - 0.62f * (1 - (float) Math.pow(Math.abs(u), 1.8))};
		}
	}

	private static void draw(VertexConsumer to, PoseStack.Pose at, float a, float hit, boolean edge) {
		int rgb = FastColor.ARGB32.lerp(hit, PlayerClass.BULWARK.color, 0xFFFFFF);
		int fill = (int) (a * ((edge ? 0 : 46) + 90 * hit)), rim = (int) (a * (180 + 75 * hit)), mark = (int) (a * (edge ? 0 : 90 + 120 * hit));
		if (fill > 0) for (int i = 0; i < N; i++) {
			int under = 2 * N + 1 - i;
			quad(to, at, EDGE[i], 1, EDGE[i + 1], 1, EDGE[under - 1], 1, EDGE[under], 1, rgb, fill);
		}
		ring(to, at, 1, 0.9f, rgb, rim);
		if (mark > 0) {
			float[][] v = {{-0.025f, 0.36f}, {0.025f, 0.36f}, {0.025f, -0.46f}, {-0.025f, -0.46f}}, h = {{-0.36f, 0.16f}, {0.36f, 0.16f}, {0.36f, 0.11f}, {-0.36f, 0.11f}};
			quad(to, at, v[0], 1, v[1], 1, v[2], 1, v[3], 1, rgb, mark);
			quad(to, at, h[0], 1, h[1], 1, h[2], 1, h[3], 1, rgb, mark);
		}
		// the clang runs outwards
		if (hit > 0) ring(to, at, 1.06f + 0.5f * (1 - hit), 1.0f + 0.5f * (1 - hit), 0xFFFFFF, (int) (a * 220 * hit));
	}

	private static void ring(VertexConsumer to, PoseStack.Pose at, float outer, float inner, int rgb, int alpha) {
		for (int i = 0; i < EDGE.length; i++) {
			float[] p = EDGE[i], q = EDGE[(i + 1) % EDGE.length];
			quad(to, at, p, outer, q, outer, q, inner, p, inner, rgb, alpha);
		}
	}

	private static void quad(VertexConsumer to, PoseStack.Pose at, float[] a, float sa, float[] b, float sb, float[] c, float sc, float[] d, float sd, int rgb, int alpha) {
		point(to, at, a, sa, rgb, alpha);
		point(to, at, b, sb, rgb, alpha);
		point(to, at, c, sc, rgb, alpha);
		point(to, at, d, sd, rgb, alpha);
	}

	private static void point(VertexConsumer to, PoseStack.Pose at, float[] p, float s, int rgb, int alpha) {
		float x = p[0] * s, y = p[1] * s;
		to.addVertex(at, x, y, -0.55f * x * x).setColor(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, Mth.clamp(alpha, 0, 255)).setUv(0.5f, 0.5f).setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(LightTexture.FULL_BRIGHT).setNormal(at, 0, 1, 0);
	}

	@SubscribeEvent
	public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
		ALL.clear();
	}

	@SubscribeEvent
	public static void onClone(ClientPlayerNetworkEvent.Clone event) {
		ALL.clear();
	}
}
