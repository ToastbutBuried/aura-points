package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLevelStageEvent;
import com.toast.aurapoints.shim.neoforge.client.event.ViewportEvent;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.phys.Vec3;

/**
 * CLIENT ONLY. Skating through your own eyes: your arms swing with the stride at the edges of the view, your legs and skates are
 * there when you look down, the view leans into curves, opens up with speed and dips on a landing, wind streaks past and is
 * heard. No head-bob: ice is flat. The arms and the body go with the option skateView, all the motion with reduced motion.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class SkateView {

	private SkateView() {
	}

	private static final SkatingPose POSE = new SkatingPose();

	private static Skating.Rider rider() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player == null || mc.getCameraEntity() != mc.player || !mc.options.getCameraType().isFirstPerson() ? null : Skating.of(mc.player.getId());
	}

	/** Your own arms are drawn here instead of the empty hand (mixin/ItemInHandRendererMixin); a cast's arms go first. */
	public static boolean ownArms() {
		Skating.Rider r = rider();
		if (r == null || r.weight <= 0 || !AuraClientConfig.SKATE_VIEW.get() || AuraClientConfig.ANIMATIONS.get() == AuraClientConfig.AnimationMode.OFF) return false;
		LocalPlayer p = Minecraft.getInstance().player;
		if (p.isInvisible() || p.isSpectator() || p.isScoping()) return false;
		BendingAnimation cast = BendingAnimation.of(p);
		return cast == null || cast.getFirstPersonMode(0f) != dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode.THIRD_PERSON_MODEL;
	}

	// ---- the view ----

	@SubscribeEvent
	public static void onAngles(ViewportEvent.ComputeCameraAngles event) {
		Skating.Rider r = rider();
		if (r == null || AuraClientConfig.calm()) return;
		float pt = (float) event.getPartialTick(), w = Mth.lerp(pt, r.weightO, r.weight), bar = Mth.lerp(pt, r.barO, r.bar);
		float turn = Mth.lerp(pt, r.turnO, r.turn), dip = Mth.lerp(pt, r.dipO, r.dip), wobble = Mth.lerp(pt, r.wobbleO, r.wobble);
		float roll = turn * (3f + 5f * bar) + 4f * wobble * wobble * Mth.sin((Skating.clock() + pt) * 0.9f);
		event.setRoll(event.getRoll() + roll * w);
		event.setPitch(event.getPitch() + dip * 9 * w);
	}

	// ---- your body ----

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || !ownArms()) return;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		Skating.Rider r = rider();
		if (r == null || !(mc.getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer renderer)) return;
		float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
		PlayerModel<AbstractClientPlayer> m = renderer.getModel();
		PoseStack pose = event.getPoseStack();
		MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
		int light = LevelRenderer.getLightColor(p.level(), net.minecraft.core.BlockPos.containing(p.getEyePosition(pt)));
		POSE.solve(r, pt, p.getViewYRot(pt), p.tickCount + pt);
		legs(r, p, m, pose, buffers, light, event.getCamera().getPosition(), pt);
		arms(r, p, m, pose, buffers, light, pt);
		buffers.endBatch();
	}

	/** Your hips sit this far behind your eyes (blocks), the legs reach this much further forward (degrees), the blades stay level. */
	private static final float BACK = 0.34f, FORWARD = 24;

	/** The legs in the same pose others see, but set back and reaching forward: looking down shows your skates, not your thighs. */
	private static void legs(Skating.Rider r, LocalPlayer p, PlayerModel<AbstractClientPlayer> m, PoseStack pose, MultiBufferSource buffers, int light, Vec3 camera, float pt) {
		Vec3 at = p.getPosition(pt).subtract(camera);
		pose.pushPose();
		pose.translate(at.x, at.y, at.z);
		pose.mulPose(Axis.YP.rotationDegrees(180 - p.getViewYRot(pt)));
		pose.translate(0, 0, BACK);
		pose.translate(POSE.bodyPos.x, POSE.bodyPos.y + 0.7f, POSE.bodyPos.z);
		// while the body spins in the jump, your view and legs don't: that would only make you sick
		float spin = r.jump < 0 ? 0 : Mth.lerp(pt, r.spinO, r.spin);
		if (r.jump < 0 && r.move != Skating.WHIRL) {
			pose.mulPose(Axis.ZP.rotation(POSE.bodyRot.z));
			pose.mulPose(Axis.YP.rotation(POSE.bodyRot.y));
			pose.mulPose(Axis.XP.rotation(POSE.bodyRot.x));
		} else {
			pose.mulPose(Axis.ZP.rotation(POSE.lean));
			pose.mulPose(Axis.YP.rotationDegrees(12 * Mth.sin(spin * Mth.DEG_TO_RAD)));
		}
		pose.translate(0, -0.7f, 0);
		pose.scale(-0.9375f, -0.9375f, 0.9375f);
		pose.translate(0, -1.501f, 0);
		// in the air they hang further back: from a duck your eyes are low, and a boot would fill the view
		float forward = FORWARD * (1 - 0.7f * Mth.lerp(pt, r.airO, r.air));
		POSE.legR.x -= forward * Mth.DEG_TO_RAD;
		POSE.legL.x -= forward * Mth.DEG_TO_RAD;
		var skin = buffers.getBuffer(RenderType.entityCutoutNoCull(p.getSkin().texture()));
		leg(pose, skin, m.rightLeg, m.rightPants, -1.9f, POSE.legR, p.isModelPartShown(PlayerModelPart.RIGHT_PANTS_LEG), light);
		leg(pose, skin, m.leftLeg, m.leftPants, 1.9f, POSE.legL, p.isModelPartShown(PlayerModelPart.LEFT_PANTS_LEG), light);
		skate(pose, buffers, m.rightLeg, -1.9f, POSE.legR, EffectModels.SKATE_RIGHT, POSE.skateR - forward, light);
		skate(pose, buffers, m.leftLeg, 1.9f, POSE.legL, EffectModels.SKATE_LEFT, POSE.skateL - forward, light);
		pose.popPose();
	}

	private static void leg(PoseStack pose, VertexConsumer vc, ModelPart leg, ModelPart pants, float x, org.joml.Vector3f rot, boolean pantsOn, int light) {
		draw(pose, vc, leg, x, 12, 0, rot.x, rot.y, rot.z, light);
		if (pantsOn) draw(pose, vc, pants, x, 12, 0, rot.x, rot.y, rot.z, light);
	}

	private static void skate(PoseStack pose, MultiBufferSource buffers, ModelPart leg, float x, org.joml.Vector3f rot, net.minecraft.client.resources.model.ModelResourceLocation model, float tilt, int light) {
		PartPose was = leg.storePose();
		leg.setPos(x, 12, 0);
		leg.setRotation(rot.x, rot.y, rot.z);
		// in first person the shared model's legs are switched off
		boolean shown = leg.visible;
		leg.visible = true;
		SkateLayer.skate(pose, buffers, light, OverlayTexture.NO_OVERLAY, leg, model, tilt, 1);
		leg.visible = shown;
		leg.loadPose(was);
	}

	/** Draws one part of the shared player model somewhere else, and puts it back as it was. */
	private static void draw(PoseStack pose, VertexConsumer vc, ModelPart part, float x, float y, float z, float rx, float ry, float rz, int light) {
		PartPose was = part.storePose();
		boolean shown = part.visible;
		part.visible = true;
		part.setPos(x, y, z);
		part.setRotation(rx, ry, rz);
		part.render(pose, vc, light, OverlayTexture.NO_OVERLAY);
		part.visible = shown;
		part.loadPose(was);
	}

	private static float ease(float t) {
		t = Mth.clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}

	/**
	 * The arms, hung on the view: {forward from hanging down, out to the side, turned in} in degrees, right then left. Each push
	 * brings one hand up into view and takes the other away.
	 */
	private static float[] reach(Skating.Rider r, float pt) {
		float bar = Mth.lerp(pt, r.barO, r.bar), push = Mth.lerp(pt, r.pushO, r.push), down = Mth.lerp(pt, r.downO, r.down), turn = Mth.lerp(pt, r.turnO, r.turn),
				brake = ease(Mth.lerp(pt, r.brakeO, r.brake)), air = Mth.lerp(pt, r.airO, r.air), k = Mth.sin(Mth.TWO_PI * Mth.lerp(pt, r.phaseO, r.phase));
		float swing = (26 + 10 * bar) * push * (1 - 0.35f * down), up = 52 + 8 * bar + 16 * down;
		float[] a = {up + swing * k, 16 + 8 * (1 - push), 10 + 14 * Math.max(0, k) * push, up - swing * k, 16 + 8 * (1 - push), 10 + 14 * Math.max(0, -k) * push};
		// a curve: the inside hand goes down to the ice, the outside one out for balance
		float right = Math.max(0, turn), left = Math.max(0, -turn);
		mix(a, 0, 48, 30, 0, right);
		mix(a, 3, 76, 58, -10, right);
		mix(a, 3, 48, 30, 0, left);
		mix(a, 0, 76, 58, -10, left);
		float duck = ease(Mth.lerp(pt, r.tuckO, r.tuck));
		mix(a, 0, 78, 2, 24, duck);
		mix(a, 3, 74, 2, 24, duck);
		mix(a, 0, 74, 46, 0, Math.max(air * 0.9f, brake));
		mix(a, 3, 74, 46, 0, Math.max(air * 0.9f, brake));
		float wave = ease(Mth.lerp(pt, r.waveO, r.wave)) * (1 - air), rock = 5 * Mth.sin((Skating.clock() + pt) * 0.31f);
		mix(a, 0, 72 + rock, 44, 0, wave);
		mix(a, 3, 72 - rock, 44, 0, wave);
		float t = r.moving(pt);
		if (t >= 0) {
			float[] m = HANDS[r.move];
			float in = ease(t / 0.2f), go = ease((t - 0.24f) / 0.24f), out = 1 - ease((t - 0.74f) / 0.26f);
			for (int i = 0; i < 6; i++) a[i] = Mth.lerp(in * out, a[i], Mth.lerp(go, m[i], m[i + 6]));
		}
		float jump = r.jumpO < 0 || r.jump < 0 ? r.jump : Mth.lerp(pt, r.jumpO, r.jump);
		if (jump >= 0) {
			// the spin: arms crossed tight on the chest, then thrown wide for the landing
			float tuck = ease((jump - SkatingPose.TAKE_OFF) / 0.14f) * (1 - ease((jump - SkatingPose.OPEN_UP) / 0.13f)), wide = ease((jump - SkatingPose.OPEN_UP) / 0.2f) * (1 - ease((jump - 1.7f) / 0.45f));
			mix(a, 0, 84, -4, 48, tuck);
			mix(a, 3, 76, -4, 48, tuck);
			mix(a, 0, 86, 40, -6, wide);
			mix(a, 3, 86, 40, -6, wide);
		}
		return a;
	}

	/** Your hands in each move (Skating.SLASH ..): first right then left as in {@link #reach}, drawn back; then the same at its height. */
	private static final float[][] HANDS = {{},
			{80, 0, 34, 60, 30, 0, 78, 62, 0, 84, -6, 30},
			{78, 40, 0, 70, 50, 0, 72, 58, 0, 66, 66, 0},
			{80, 20, 10, 80, 20, 10, 84, 66, 0, 84, 66, 0},
			{44, 26, 0, 78, 6, 10, 86, 2, 4, 40, 40, 0},
			{30, 10, 0, 30, 10, 0, 108, 22, 0, 108, 22, 0},
			{40, 40, 0, 66, 60, 0, 40, 50, 0, 72, -10, 44},
			{120, 4, 10, 50, 30, 0, 56, 0, 20, 44, 40, 0},
			{48, 6, 8, 48, 6, 8, 104, 18, 0, 104, 18, 0},
			{112, 48, 0, 112, 48, 0, 46, 10, 10, 60, 62, 0}};

	private static void mix(float[] a, int at, float forward, float out, float in, float share) {
		a[at] = Mth.lerp(share, a[at], forward);
		a[at + 1] = Mth.lerp(share, a[at + 1], out);
		a[at + 2] = Mth.lerp(share, a[at + 2], in);
	}

	private static void arms(Skating.Rider r, LocalPlayer p, PlayerModel<AbstractClientPlayer> m, PoseStack pose, MultiBufferSource buffers, int light, float pt) {
		float w = ease(Mth.lerp(pt, r.weightO, r.weight));
		float[] a = reach(r, pt);
		boolean rightMain = p.getMainArm() == HumanoidArm.RIGHT;
		// a held item keeps its usual hand
		boolean right = p.getItemInHand(rightMain ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND).isEmpty(), left = p.getItemInHand(rightMain ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND).isEmpty();
		var skin = buffers.getBuffer(RenderType.entityCutoutNoCull(p.getSkin().texture()));
		pose.pushPose();
		pose.mulPose(Axis.YP.rotationDegrees(180 - p.getViewYRot(pt)));
		// they follow the look up and down, not all the way: looking down shows more of them
		pose.mulPose(Axis.XP.rotationDegrees(-0.75f * p.getViewXRot(pt)));
		pose.scale(-0.9375f, -0.9375f, 0.9375f);
		pose.translate(0, 0.38f + 0.5f * (1 - w), 0.06f);
		float swing = p.getAttackAnim(pt), hit = Mth.sin(Mth.sqrt(swing) * Mth.PI) * 40;
		if (right) arm(pose, skin, m.rightArm, m.rightSleeve, -1, a[0] + (rightMain ? hit : 0), a[1], a[2], p.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE), light);
		if (left) arm(pose, skin, m.leftArm, m.leftSleeve, 1, a[3] + (rightMain ? 0 : hit), a[4], a[5], p.isModelPartShown(PlayerModelPart.LEFT_SLEEVE), light);
		pose.popPose();
	}

	private static void arm(PoseStack pose, VertexConsumer vc, ModelPart arm, ModelPart sleeve, int side, float forward, float out, float in, boolean sleeveOn, int light) {
		// lift it forward, then swing the lifted arm outwards (or in across the chest) about the shoulder
		var rot = new org.joml.Matrix3f().rotateY(-side * (out - in) * Mth.DEG_TO_RAD).rotateX(-forward * Mth.DEG_TO_RAD).getEulerAnglesZYX(new org.joml.Vector3f());
		draw(pose, vc, arm, side * 5.5f, 0, 0, rot.x, rot.y, rot.z, light);
		if (sleeveOn) draw(pose, vc, sleeve, side * 5.5f, 0, 0, rot.x, rot.y, rot.z, light);
	}

	// ---- the wind ----

	private static float hash(int n) {
		n = (n << 13) ^ n;
		return ((n * (n * n * 15731 + 789221) + 1376312589) & 0x7fffffff) / 2147483647f;
	}

	/** Thin streaks at the edges of the screen, flying outwards: from half speed on, thick at full speed and in the spin. */
	public static void renderWind(GuiGraphics g, DeltaTracker delta) {
		Skating.Rider r = rider();
		if (r == null || AuraClientConfig.calm() || Minecraft.getInstance().options.hideGui) return;
		float pt = delta.getGameTimeDeltaPartialTick(false), bar = Mth.lerp(pt, r.barO, r.bar), down = Mth.lerp(pt, r.downO, r.down);
		float force = Math.max(ease((bar - 0.45f) / 0.55f) * (0.7f + 0.3f * Math.max(down, r.tuck)), r.jump >= 0 && r.jump < SkatingPose.TOUCH_DOWN ? 0.9f : 0) * Mth.lerp(pt, r.weightO, r.weight);
		if (force < 0.03f) return;
		int w = g.guiWidth(), h = g.guiHeight(), n = Math.round(34 * AuraClientConfig.effectKeep());
		float now = System.currentTimeMillis() % 3_600_000L / 1000f;
		g.drawManaged(() -> {
			for (int i = 0; i < n; i++) {
				float life = 0.22f + 0.16f * hash(i * 7 + 1), t = now / life + hash(i * 7 + 2);
				int turn = (int) t, seed = i * 131 + turn * 977;
				t -= turn;
				if (hash(seed) > force) continue;
				float angle = Mth.TWO_PI * hash(seed + 1), cos = Mth.cos(angle), sin = Mth.sin(angle);
				float far = 0.78f + 0.2f * hash(seed + 2) + 0.4f * t, x = w / 2f + cos * w * 0.6f * far, y = h / 2f + sin * h * 0.6f * far;
				int alpha = Math.round(230 * force * Mth.sin(Mth.PI * t) * (0.5f + 0.5f * hash(seed + 4)));
				if (alpha < 6) continue;
				g.pose().pushPose();
				g.pose().translate(x, y, 0);
				g.pose().mulPose(Axis.ZP.rotation((float) Mth.atan2(sin * h, cos * w)));
				g.pose().scale(12 + 26 * hash(seed + 3) * force, 1.1f, 1);
				g.fill(0, 0, 1, 1, alpha << 24 | (hash(seed + 5) < 0.5f ? 0xFFFFFF : 0xBFE9FF));
				g.pose().popPose();
			}
		});
	}
}
