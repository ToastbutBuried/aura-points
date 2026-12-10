package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.item.ApprenticeStaffItem;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLevelStageEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLivingEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.cache.object.GeoBone;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * CLIENT ONLY. The Elementalist's tome (staff look 6, 5.82.0; model + animations from
 * ~/blockbench-models/aurapoints/mage_staffs/elem/tome_geo.py, built with Toast live in Blockbench).
 * <ul>
 * <li><b>Circling</b> (default): the book circles its holder on a tilted ring, now and then speeds up and riffles its
 * pages. Drawn here at the player (body-yaw frame), not in the hand: the hand draws nothing in third person. In your own
 * first person it circles only with the option effects.elementTomeOrbitFirstPerson (off: it floats over your palm).</li>
 * <li><b>Held</b> (option effects.elementTomeHeld): the book floats open over the palm of whichever hand holds it.</li>
 * </ul>
 * On a roll (FxPacket.ELEMENT "roll", now sent to everyone tracking the caster) it swoops into the hand and its pages
 * flap; on the slam ("slam,RGB,...") it is slammed shut and a rune ring in that element's colour bursts off the cover.
 * Every player's tome has its own GeckoLib animation instance (one per player and mode), so one player's roll never
 * turns another's pages.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class ElementTome {

	private ElementTome() {
	}

	public static final int LOOK = 6;
	private static final int IDLE = 0, ROLL = 1, SLAM = 2;
	/** The animations' lengths (tome_geo.py: roll 1.4 s = Elementalist.ROLL_ANIM_TICKS, slam 1.0 s). */
	private static final long ROLL_MS = 1400, SLAM_MS = 1000, ROLL_GIVE_UP_MS = 4000;
	/** Where the roll's orbit angle ends (tome_geo.py HAND_ORBIT, keyframe degrees). */
	private static final float HAND_ORBIT_RAD = (float) Math.toRadians(144.2);

	private static final class Tome {
		int mode = IDLE, rev;
		long start;
		int rgb = 0xFFC857;
		/** The orbit bone's last idle angle (bone radians) and where the current roll starts from. */
		float lastIdle, rollFrom;
	}

	private static final Map<Integer, Tome> TOMES = new HashMap<>();

	private static Tome tome(int id) {
		return TOMES.computeIfAbsent(id, k -> new Tome());
	}

	/** From ElementFx (any player's roll or slam). */
	static void onPacket(int id, String kind, int rgb) {
		Tome t = tome(id);
		long now = System.currentTimeMillis();
		if (kind.equals("roll")) {
			t.mode = ROLL;
			t.rollFrom = t.lastIdle;
		} else {
			t.mode = SLAM;
			t.rgb = rgb;
		}
		t.start = now;
		t.rev++;
	}

	private static int mode(Tome t, long now) {
		if (t.mode == SLAM && now - t.start >= SLAM_MS) t.mode = IDLE;
		if (t.mode == ROLL && now - t.start >= ROLL_GIVE_UP_MS) t.mode = IDLE; // no slam came (the cast was cancelled)
		return t.mode;
	}

	// --------------------------------------------------------------- what is being drawn right now

	private static Tome drawing;
	private static boolean drawingHeld;
	private static int drawingId;

	/** True while GeoItems draws a tome. */
	static boolean isDrawing() {
		return drawing != null || drawingId == -1;
	}

	static void begin(LivingEntity who, boolean held) {
		drawing = who == null ? null : tome(who.getId());
		drawingId = who == null ? -1 : who.getId();
		drawingHeld = held;
	}

	static void end() {
		drawing = null;
		drawingId = 0;
	}

	/** Per player and mode; GUI, ground and frames share one. */
	static long instanceId() {
		return drawingId == -1 ? -1006L : -3_000_000L - drawingId * 2L - (drawingHeld ? 1 : 0);
	}

	private static final RawAnimation[] ORBIT = {
			RawAnimation.begin().thenLoop("animation.staff_elem.idle"),
			RawAnimation.begin().thenPlayAndHold("animation.staff_elem.roll"),
			RawAnimation.begin().thenPlayAndHold("animation.staff_elem.slam")};
	private static final RawAnimation[] HELD = {
			RawAnimation.begin().thenLoop("animation.staff_elem.held_idle"),
			RawAnimation.begin().thenPlayAndHold("animation.staff_elem.held_roll"),
			RawAnimation.begin().thenPlayAndHold("animation.staff_elem.held_slam")};
	private static final Map<AnimationController<?>, Integer> SEEN = new WeakHashMap<>();

	/** ApprenticeStaffItem's controller asks this first (client only); null = not a tome. */
	static PlayState animate(AnimationState<ApprenticeStaffItem> state) {
		if (drawingId == 0) return null;
		AnimationController<ApprenticeStaffItem> c = state.getController();
		c.transitionLength(0); // the orbit angle is corrected per frame (orbitBone): a GeckoLib blend would fight it
		RawAnimation[] set = drawingHeld ? HELD : ORBIT;
		Tome t = drawing;
		if (t == null) return state.setAndContinue(set[IDLE]);
		int m = mode(t, System.currentTimeMillis());
		Integer seen = SEEN.get(c);
		if (seen == null || seen != t.rev) {
			SEEN.put(c, t.rev);
			if (seen != null) c.forceAnimationReset();
		}
		return state.setAndContinue(set[m]);
	}

	/**
	 * Per bone while a tome draws (GeoItems.StaffRenderer.renderRecursively): the orbit bone's angle on a roll starts
	 * where the book was on its ring (the baked roll starts at angle 0), and the rune ring takes the element's colour.
	 * Returns the colour to draw the bone with.
	 */
	static int bone(GeoBone bone, int colour) {
		String n = bone.getName();
		if (n.equals("runes") && drawing != null) return 0xFF000000 | drawing.rgb;
		if (!n.equals("orbit") || drawing == null || drawingHeld) return colour;
		float baked = bone.getRotY();
		if (drawing.mode == IDLE) {
			drawing.lastIdle = baked;
		} else if (drawing.mode == ROLL) {
			// baked = hand * e (e 0..1): carry the start angle along so the swoop begins where the book was, the short
			// way round to the hand
			float e = Mth.clamp(Math.abs(baked) / HAND_ORBIT_RAD, 0f, 1f);
			float hand = Math.signum(baked) * HAND_ORBIT_RAD;
			if (hand == 0f) hand = HAND_ORBIT_RAD;
			// the same place on the ring, taken within half a turn of the hand (the short way round)
			float from = hand + Mth.wrapDegrees((float) Math.toDegrees(drawing.rollFrom - hand)) * Mth.DEG_TO_RAD;
			bone.setRotY(baked + from * (1f - e));
		}
		return colour;
	}

	// --------------------------------------------------------------- who holds one, and which hand

	/** The tome a player holds (main hand first), or EMPTY. */
	static ItemStack held(LivingEntity e) {
		ItemStack s = e.getMainHandItem();
		if (isTome(s)) return s;
		s = e.getOffhandItem();
		return isTome(s) ? s : ItemStack.EMPTY;
	}

	/** Whether the arm on that side holds a tome (main hand on the main arm). */
	static boolean inArm(LivingEntity e, boolean rightArm) {
		boolean mainRight = !(e instanceof net.minecraft.world.entity.player.Player p) || p.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
		return isTome(rightArm == mainRight ? e.getMainHandItem() : e.getOffhandItem());
	}

	static boolean isTome(ItemStack s) {
		if (!(s.getItem() instanceof ApprenticeStaffItem)) return false;
		var cmd = s.get(DataComponents.CUSTOM_MODEL_DATA);
		return cmd != null && com.toast.aurapoints.ability.Mage.lookOf(cmd.value()) == LOOK;
	}

	static boolean heldStyle() {
		return AuraClientConfig.ELEMENT_TOME_HELD.get();
	}

	static boolean orbitFirstPerson() {
		return AuraClientConfig.ELEMENT_TOME_ORBIT_FIRST_PERSON.get();
	}

	// --------------------------------------------------------------- the circling tome

	@SubscribeEvent
	public static void onRenderLiving(RenderLivingEvent.Post<?, ?> event) {
		LivingEntity e = event.getEntity();
		if (heldStyle() || e.isInvisible() || e.isSpectator()) return;
		// you in first person during a gesture (Player Animator draws your arms through the player renderer): never the
		// circling book round your own head; the hand holds it (GeoItems.renderTome), or onRenderLevel circles it (option)
		if (ownFirstPersonPass(e)) return;
		ItemStack s = held(e);
		if (s.isEmpty()) return;
		orbit(e, s, event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight(), event.getPartialTick());
	}

	/** Your own circling tome in first person (option; the player model isn't drawn then). */
	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
		Minecraft mc = Minecraft.getInstance();
		var p = mc.player;
		if (p == null || heldStyle() || !orbitFirstPerson() || event.getCamera().isDetached() || p.isSpectator()) return;
		ItemStack s = held(p);
		if (s.isEmpty()) return;
		float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
		Vec3 at = p.getPosition(partial).subtract(event.getCamera().getPosition());
		PoseStack pose = event.getPoseStack();
		pose.pushPose();
		pose.translate(at.x, at.y, at.z);
		MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
		int light = LevelRenderer.getLightColor(p.level(), BlockPos.containing(p.getEyePosition(partial)));
		orbit(p, s, pose, buffers, light, partial);
		buffers.endBatch();
		pose.popPose();
	}

	// --------------------------------------------------------------- your own first person, gestures

	/** Rendering {@code e} = you, seen from your own eyes (Player Animator's first-person arms during a gesture). */
	/** True while GameRenderer draws the first-person hands (GameRendererHandPassMixin): see {@link #faceEye}. */
	public static boolean handPass;
	/** The book's size in a first-person arm mod's hand (Punchy holds it with the third-person scale). */
	private static final float HAND_SCALE = 0.95f;
	/** ... and how low its bottom edge may go there: this share of the lower half of the screen (the hearts start
	 * ~68 % down at GUI height 240, the hotbar ~85 %; Toast 5.83.2: 0.6 floated above the palm, 0.85 too low; that pass
	 * draws with a fixed 70 deg FOV, whatever the FOV setting). */
	private static final float HAND_FLOOR = 0.72f;

	/** Your cast gesture shows its own first-person arms (Player Animator) with the book in hand right now. */
	static boolean gestureArmsShown() {
		var p = Minecraft.getInstance().player;
		BendingAnimation a = p == null ? null : BendingAnimation.of(p);
		return a != null && a.getFirstPersonMode(0f) == dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode.THIRD_PERSON_MODEL;
	}

	static boolean ownFirstPersonPass(LivingEntity e) {
		Minecraft mc = Minecraft.getInstance();
		return e != null && e == mc.player && mc.getCameraEntity() == e && !mc.gameRenderer.getMainCamera().isDetached();
	}

	/** How far the book turns its pages towards your eye in your own first-person gestures (0 = as the hand holds it). */
	private static final float FACE_EYE = 0.5f, FACE_EYE_MAX_DEG = 50f;
	/** ... and a little bigger and higher (screen up, blocks), so the arm crosses it less (Toast 5.83.0, max FOV). */
	private static final float FP_SCALE = 1.05f, FP_RAISE = 0.07f;
	/** Never over the crosshair (two-handed gestures like Boulder Toss lift it right in front of the eye): the book's
	 * middle stays at least this far off the view axis, slid sideways (to its hand's side) if it comes closer. */
	private static final float CLEAR_DEG = 28f;
	/** ... and never low behind the hotbar and HUD (Toast 5.83.0: "still not high enough"): the book's bottom edge
	 * stays at most this far below the view axis (the HUD band at GUI height 240 starts ~38 deg down at FOV 110). */
	private static final float FLOOR_DEG = 30f;
	/** The open book's corners in item space round its middle (pages face item +Y: 14 px wide open, 10 px tall),
	 * both ways round, as (x, z) in blocks: their size through the pose is the book's size on screen. */
	private static final float[][] BOOK_CORNERS = {
			{7 / 16f, 5 / 16f}, {-7 / 16f, 5 / 16f}, {7 / 16f, -5 / 16f}, {-7 / 16f, -5 / 16f},
			{5 / 16f, 7 / 16f}, {-5 / 16f, 7 / 16f}, {5 / 16f, -7 / 16f}, {-5 / 16f, -7 / 16f}};
	/** A hand right at the face (a wind-up) would blow the book up to half the screen: closer than this (blocks, along
	 * the view) it shrinks with the distance, down to NEAR_MIN of its size. */
	private static final float NEAR = 0.65f, NEAR_MIN = 0.5f;

	/**
	 * Your tome in your own hand in a first-person gesture (third-person hand context, pose = item space after the
	 * display transform, camera-relative world axes, eye at the origin): turned part way to face your eye whatever
	 * the arm does, a bit bigger, and raised towards the top of the screen. The pages face item +Y (tome_geo.py held
	 * mode, rot [0, 0, 90]); the open book's middle sits ~2.9 px above the item centre (HELD_Y 5.6, the open V hangs
	 * 2.7 below it; measured in a dev client).
	 */
	static void faceEye(PoseStack pose, boolean leftHand) {
		PoseStack.Pose last = pose.last();
		org.joml.Matrix4f m = last.pose();
		// the hand pass: the pose is not always in view space by itself (Punchy turns the model-view 180 deg round Y);
		// work in true view space = model-view * pose, and turn the correction back into the pose's frame at the end
		org.joml.Matrix4f mv = handPass ? new org.joml.Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix()) : null;
		org.joml.Matrix4f view = mv != null ? new org.joml.Matrix4f(mv).mul(m) : m;
		org.joml.Matrix3f mvRot = mv != null ? new org.joml.Matrix3f(mv).normal() : new org.joml.Matrix3f();
		org.joml.Vector3f c = view.transformPosition(new org.joml.Vector3f(0.5f, 0.51f + 2.9f / 16f, 0.5f));
		org.joml.Vector3f n = mvRot.transform(last.normal().transform(new org.joml.Vector3f(0, 1, 0))).normalize();
		org.joml.Vector3f eye = new org.joml.Vector3f(c).negate();
		if (eye.lengthSquared() < 1.0e-6f) return;
		eye.normalize();
		org.joml.Quaternionf turn = new org.joml.Quaternionf();
		float angle = (float) Math.acos(Mth.clamp(n.dot(eye), -1f, 1f));
		org.joml.Vector3f axis = new org.joml.Vector3f(n).cross(eye);
		if (axis.lengthSquared() > 1.0e-8f && angle > 1.0e-3f) {
			float by = Math.min(angle * FACE_EYE, (float) Math.toRadians(FACE_EYE_MAX_DEG));
			turn.rotationAxis(by, axis.normalize());
		}
		// the pose's axes: the world pass (Player Animator's first-person body) is camera-relative WORLD axes; the hand
		// pass (a first-person arm mod like Punchy holding it THIRD_PERSON) is view space: x right, y up, -z forward
		var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
		org.joml.Vector3f fwd, upDir, right;
		// the hand pass draws with a fixed 70 deg FOV: limits in tangents scale by it to cover the same screen share
		float k = 1f;
		if (handPass) {
			fwd = new org.joml.Vector3f(0, 0, -1);
			upDir = new org.joml.Vector3f(0, 1, 0);
			right = new org.joml.Vector3f(1, 0, 0);
			int fov = Minecraft.getInstance().options.fov().get();
			k = (float) (Math.tan(Math.toRadians(35)) / Math.tan(Math.toRadians(Mth.clamp(fov, 30, 110) / 2.0)));
		} else {
			fwd = new org.joml.Vector3f(camera.getLookVector()).normalize();
			upDir = new org.joml.Vector3f(camera.getUpVector());
			right = new org.joml.Vector3f(camera.getLeftVector()).negate().normalize();
		}
		org.joml.Vector3f up = new org.joml.Vector3f(upDir).mul(handPass ? 0f : FP_RAISE);
		// (the near-face shrink is for gestures in the world pass; a hand-pass arm always holds it this close and
		// with the bigger third-person scale: a fixed size there keeps it near the palm once lifted over the HUD)
		float near = handPass ? HAND_SCALE : Mth.clamp(new org.joml.Vector3f(fwd).dot(c) / NEAR, NEAR_MIN, 1f);
		float size = FP_SCALE * near;
		// where the middle sits on screen (tangents off the view axis): never below FLOOR_DEG, never within CLEAR_DEG of
		// the crosshair (then slid sideways to its hand's side, never down)
		org.joml.Vector3f at = new org.joml.Vector3f(c).add(up);
		float depth = at.dot(fwd);
		if (depth > 0.05f) {
			float h = at.dot(right) / depth, v = at.dot(upDir) / depth;
			// (tangent units: the book's half height/width as seen from the eye, from its real corners through this
			// pose, so any hold scale counts: vanilla first person, Player Animator's body, Punchy's arm)
			float ev = 0f, eh = 0f;
			for (float[] q : BOOK_CORNERS) {
				org.joml.Vector3f d = view.transformDirection(new org.joml.Vector3f(q[0], 0, q[1]));
				turn.transform(d).mul(size);
				ev = Math.max(ev, Math.abs(d.dot(upDir)));
				eh = Math.max(eh, Math.abs(d.dot(right)));
			}
			float rv = ev / depth, rh = eh / depth;
			// (the hand pass: down to HAND_FLOOR of the lower half screen, just over the hearts, so it stays near the palm)
			float floor = rv - (handPass ? HAND_FLOOR * (float) Math.tan(Math.toRadians(35))
					: (float) Math.tan(Math.toRadians(FLOOR_DEG)));
			float clear = Math.max(k * (float) Math.tan(Math.toRadians(CLEAR_DEG)), rh + 0.08f * k);
			float v2 = Math.max(v, floor), h2 = h;
			if (h2 * h2 + v2 * v2 < clear * clear) {
				float side = Math.abs(h) > 1.0e-3f ? Math.signum(h) : (leftHand ? -1f : 1f);
				h2 = side * (float) Math.sqrt(clear * clear - v2 * v2);
			}
			up.add(new org.joml.Vector3f(right).mul((h2 - h) * depth)).add(new org.joml.Vector3f(upDir).mul((v2 - v) * depth));
		}
		// W = T(c + up) * R * S * T(-c), applied on the world side of the pose
		org.joml.Matrix4f w = new org.joml.Matrix4f().translation(c.x + up.x, c.y + up.y, c.z + up.z)
				.rotate(turn).scale(size).translate(-c.x, -c.y, -c.z);
		org.joml.Matrix3f turnM = new org.joml.Matrix3f().set(turn);
		if (mv != null) { // back into the pose's frame: mv^-1 * W * mv
			w = new org.joml.Matrix4f(mv).invert().mul(w).mul(mv);
			turnM = new org.joml.Matrix3f(mvRot).transpose().mul(turnM).mul(mvRot);
		}
		m.set(new org.joml.Matrix4f(w).mul(m));
		last.normal().set(turnM.mul(last.normal()));
	}

	/** Draws the tome's orbit model at the entity's feet (pose already there), turned with its body. */
	private static void orbit(LivingEntity e, ItemStack s, PoseStack pose, MultiBufferSource buffers, int light, float partial) {
		var r = GeoItems.staffRenderer();
		if (r == null) return;
		pose.pushPose();
		pose.mulPose(Axis.YP.rotationDegrees(180f - Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot)));
		pose.translate(-0.5, -0.51, -0.5); // GeoItemRenderer moves to the item's centre first
		begin(e, false);
		try {
			r.renderByItem(s, ItemDisplayContext.NONE, pose, buffers, light, OverlayTexture.NO_OVERLAY);
		} finally {
			end();
		}
		pose.popPose();
	}
}
