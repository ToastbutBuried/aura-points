package com.toast.aurapoints.classes.client.kits;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.client.AuraClient;
import com.toast.aurapoints.classes.client.moves.ClientMoves;
import com.toast.aurapoints.classes.client.moves.HandCurve;
import com.toast.aurapoints.classes.client.moves.MotionBlend;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/** CLIENT ONLY. The Duelist's own sword in first person, and the glint on whoever is about to hit them. */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class ClientDuelistLook {
	private ClientDuelistLook() {
	}

	/** Entity -> age of its glint in ticks. */
	private static final Map<Integer, Integer> GLINTS = new HashMap<>();
	private static final int LIFE = 7;

	static void init() {
	}

	static {
		Net.onClient("dueltell", t -> {
			GLINTS.put(t.getInt("id"), 0);
			var level = Minecraft.getInstance().level;
			Entity e = level == null ? null : level.getEntity(t.getInt("id"));
			// from where it is: the ear knows the side, too
			if (e != null) level.playLocalSound(e.getX(), e.getEyeY(), e.getZ(), SoundEvents.AMETHYST_CLUSTER_HIT, SoundSource.PLAYERS, 0.55f, 2f, false);
		});
	}

	static void tick() {
		if (GLINTS.isEmpty()) return;
		GLINTS.replaceAll((k, v) -> v + 1);
		GLINTS.values().removeIf(v -> v > LIFE);
	}

	// ---- the glint: a star with four thin points

	@SubscribeEvent
	public static void onRender(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || GLINTS.isEmpty() || !(ClientClasses.kit() instanceof ClientDuelist)) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		float t = event.getPartialTick().getGameTimeDeltaPartialTick(true);
		Vec3 cam = event.getCamera().getPosition();
		var buffers = mc.renderBuffers().bufferSource();
		VertexConsumer to = buffers.getBuffer(RenderType.lightning());
		for (var g : GLINTS.entrySet()) {
			Entity e = mc.level.getEntity(g.getKey());
			if (e == null) continue;
			float age = Math.max(0, g.getValue() - 1 + t), u = age / LIFE;
			if (u >= 1) continue;
			// there at once, gone softly
			float size = age < 1 ? 0.4f + 0.6f * age : 1 - Mth.square((age - 1) / (LIFE - 1));
			Vec3 at = e.getPosition(t).add(0, e instanceof AbstractArrow ? 0.05 : e.getEyeHeight() + 0.05, 0);
			Vec3 look = cam.subtract(at);
			double far = look.length();
			// in front of the face, not inside it
			if (!(e instanceof AbstractArrow)) at = at.add(look.normalize().scale(Math.min(far * 0.4, e.getBbWidth() * 0.5 + 0.3)));
			float big = size * (0.42f + 0.045f * (float) Math.min(far, 24));
			PoseStack pose = new PoseStack();
			pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
			pose.mulPose(event.getCamera().rotation());
			pose.mulPose(Axis.ZP.rotationDegrees(12 + 30 * u));
			Matrix4f m = pose.last().pose();
			star(to, m, big, big * 0.085f, 0xFF, 0xC8, 0x7A, 170);
			star(to, m, big * 0.72f, big * 0.05f, 0xFF, 0xFF, 0xFF, 255);
			pose.mulPose(Axis.ZP.rotationDegrees(45));
			star(to, pose.last().pose(), big * 0.4f, big * 0.05f, 0xFF, 0xE6, 0xC0, 200);
		}
		buffers.endBatch(RenderType.lightning());
	}

	private static void star(VertexConsumer to, Matrix4f m, float r, float w, int red, int green, int blue, int alpha) {
		for (int i = 0; i < 4; i++) {
			float x = i == 0 ? 1 : i == 2 ? -1 : 0, y = i == 1 ? 1 : i == 3 ? -1 : 0;
			// from the middle to a thin point; both sides, whichever way round it is seen
			for (int side = 0; side < 2; side++) {
				float s = side == 0 ? 1 : -1;
				to.addVertex(m, -y * w * s, x * w * s, 0).setColor(red, green, blue, alpha);
				to.addVertex(m, x * r, y * r, 0).setColor(red, green, blue, 0);
				to.addVertex(m, x * r, y * r, 0).setColor(red, green, blue, 0);
				to.addVertex(m, y * w * s, -x * w * s, 0).setColor(red, green, blue, alpha);
			}
		}
	}

	// ---- first person: when, then x to the side of the hand, y up, z back, then turns about x, y, z and round the blade itself

	private static final float[] REST = {0.56f, -0.52f, -0.72f, 0, 0, 0, 0};
	/** Blade across the view, point up to the left, its flat side to the eye. */
	private static final float[] ACROSS = {0.42f, -0.5f, -0.8f, 0, 0, 52, 80};
	private static final float[][] READY = {k(0, REST), k(1.2f, ACROSS), k(8, ACROSS), k(10, REST)},
			PARRY = {k(0, ACROSS), {1, 0.6f, -0.42f, -0.72f, 0, 0, -16, 80}, {3.5f, 0.58f, -0.45f, -0.72f, 0, 0, -12, 74}, k(9, REST)},
			MISS = {k(0, ACROSS), {2.4f, 0.5f, -0.56f, -0.78f, -10, 0, -64, 80}, {9, 0.5f, -0.6f, -0.78f, -10, 0, -58, 80}, k(14, REST)},
			RIPOSTE = {{0, 0.6f, -0.5f, -0.4f, -50, 6, 0, 0}, {1.8f, 0.34f, -0.4f, -1.05f, -62, 14, 0, 0}, {4.5f, 0.34f, -0.41f, -1.0f, -60, 14, 0, 0}, k(12, REST)},
			DRAW = {{0, 0.1f, -0.62f, -0.7f, 0, 0, 78, 80}, {1.6f, -0.1f, -0.5f, -0.7f, -10, 0, 86, 80}, {3, 0.42f, -0.36f, -0.85f, -20, 0, -34, 80}, {6, 0.56f, -0.42f, -0.8f, -20, 0, -52, 80}, k(14, REST)},
			// low from the left to far out on the right, and it stays there while they run past
			PASS = {{0, 0, -0.62f, -0.7f, -8, 0, 74, 80}, {2, 0.4f, -0.44f, -0.92f, -24, 0, -26, 80}, {3.6f, 0.64f, -0.46f, -0.76f, -18, 0, -80, 80}, {8, 0.63f, -0.49f, -0.76f, -16, 0, -74, 80}, k(13, REST)},
			// over the head, then straight down
			FALL = {{0, 0.46f, -0.12f, -0.66f, 38, 0, 8, 0}, {2, 0.34f, -0.48f, -0.98f, -78, 4, 8, 0}, {3.6f, 0.33f, -0.68f, -0.92f, -100, 4, 8, 0}, {8, 0.33f, -0.67f, -0.9f, -97, 4, 8, 0}, k(14, REST)},
			// one long cut from the right to the left, then the blade rests out there
			FINISH = {{0, 0.78f, -0.38f, -0.62f, -8, 0, -76, 80}, {2, 0.24f, -0.36f, -0.96f, -30, 0, 14, 80}, {3.6f, -0.24f, -0.42f, -0.86f, -20, 0, 80, 80}, {12, -0.22f, -0.45f, -0.85f, -17, 0, 75, 80}, k(18, REST)};

	@Nullable
	private static float[][] keys(Move m) {
		return switch (m) {
			case SWORD_READY -> READY;
			case SWORD_PARRY -> PARRY;
			case PARRY_MISS -> MISS;
			case RIPOSTE -> RIPOSTE;
			case RIPOSTE_PASS -> PASS;
			case RIPOSTE_FALL -> FALL;
			case FINISH_CUT -> FINISH;
			case DRAW_CUT -> DRAW;
			default -> null;
		};
	}

	private static final Move[] MOVES = {Move.SWORD_READY, Move.SWORD_PARRY, Move.PARRY_MISS, Move.RIPOSTE, Move.RIPOSTE_PASS, Move.RIPOSTE_FALL, Move.FINISH_CUT, Move.DRAW_CUT};

	private static float[] k(float when, float[] at) {
		return new float[]{when, at[0], at[1], at[2], at[3], at[4], at[5], at[6]};
	}

	private static final MotionBlend BLEND = new MotionBlend();

	@Nullable
	private static Move move(LocalPlayer p) {
		for (Move m : MOVES) if (ClientMoves.time(p.getId(), m, 0) >= 0) return m;
		return null;
	}

	/** Is the sword in the own hand drawn here right now? */
	static boolean draws(LocalPlayer p) {
		return AuraClient.firstPerson() && !p.getMainHandItem().isEmpty() && move(p) != null;
	}

	@SubscribeEvent
	public static void onHand(RenderHandEvent event) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null || event.getHand() != InteractionHand.MAIN_HAND || !AuraClient.firstPerson()) return;
		ItemStack item = event.getItemStack();
		Move m = move(p);
		if (m == null || item.isEmpty()) return;
		event.setCanceled(true);
		float t = event.getPartialTick(), time = ClientMoves.time(p.getId(), m, t);
		float[][] keys = keys(m);
		float[] at = new float[7];
		HandCurve.at(keys, time, at);
		BLEND.apply(m, time, keys[1][0], t, at);
		int side = p.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
		PoseStack pose = event.getPoseStack();
		pose.pushPose();
		pose.translate(side * at[0], at[1], at[2]);
		pose.mulPose(Axis.YP.rotationDegrees(side * at[4]));
		pose.mulPose(Axis.ZP.rotationDegrees(side * at[5]));
		pose.mulPose(Axis.XP.rotationDegrees(at[3]));
		pose.mulPose(Axis.YP.rotationDegrees(side * at[6]));
		Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer().renderItem(p, item, side > 0 ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND, side < 0, pose,
				event.getMultiBufferSource(), event.getPackedLight());
		pose.popPose();
	}
}
