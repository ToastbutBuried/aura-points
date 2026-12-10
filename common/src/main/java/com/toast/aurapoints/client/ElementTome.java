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
