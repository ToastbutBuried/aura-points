package com.toast.aurapoints.client;

import com.toast.aurapoints.item.MjolnirItem;
import com.toast.aurapoints.item.WorldTreeBowItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLivingEvent;
import com.toast.aurapoints.shim.neoforge.client.extensions.common.IClientItemExtensions;
import com.toast.aurapoints.shim.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.DefaultedItemGeoModel;
import software.bernie.geckolib.renderer.GeoItemRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/**
 * CLIENT ONLY. GeckoLib-drawn handhelds (their item models are builtin/entity, which hands the drawing to these
 * renderers):
 * <ul>
 * <li>Mjolnir (geo/item/mjolnir_geo): the hammer with lightning arcs flickering around its head.</li>
 * <li>World Tree Bow (geo/item/world_tree_bow_geo): one model whose string pulls back smoothly with the real draw time,
 * the limbs bending and the arrow sliding in with it (instead of three fixed pulling models).</li>
 * <li>Mage staffs (5.81.0), looks 3 and 5 only (geo/item/staff_chrono, staff_black): their overrides in
 * apprentice_wand.json point at builtin/entity models (staff_*_geo), so only they reach this renderer; looks 1, 2 and 4
 * are still drawn as plain item models by the game. Chronomancer: the hourglass tips over forward on each cast and
 * its sand runs down afterwards (StaffHourglass). Black Mage: the gem hovers and tumbles (animation.staff.idle).</li>
 * </ul>
 * The models come from ~/blockbench-models/aurapoints/geo_items/convert.py (java coordinates below are the old item
 * models'; GeckoLib draws the geo at java (8, 8.16, 8), X mirrored).
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class GeoItems {

	private GeoItems() {
	}

	/** Whoever is being drawn right now (an item in their hand is theirs), null outside an entity's render. */
	private static LivingEntity holder;

	@SubscribeEvent
	public static void onRenderPre(RenderLivingEvent.Pre<?, ?> event) {
		holder = event.getEntity();
	}

	@SubscribeEvent
	public static void onRenderPost(RenderLivingEvent.Post<?, ?> event) {
		holder = null;
	}

	@SubscribeEvent
	public static void onRegisterExtensions(RegisterClientExtensionsEvent event) {
		com.toast.aurapoints.item.ApprenticeStaffItem.clientAnims = ElementTome::animate; // the tome's per-player animations
		event.registerItem(new IClientItemExtensions() {
			private BlockEntityWithoutLevelRenderer renderer;

			@Override
			public BlockEntityWithoutLevelRenderer getCustomRenderer() {
				if (renderer == null) {
					var r = new GeoItemRenderer<MjolnirItem>(new DefaultedItemGeoModel<>(id("mjolnir_geo")));
					r.addRenderLayer(new AutoGlowingGeoLayer<>(r));
					renderer = r;
				}
				return renderer;
			}
		}, com.toast.aurapoints.AuraPoints.MJOLNIR_ITEM.get());
		event.registerItem(new IClientItemExtensions() {
			private BlockEntityWithoutLevelRenderer renderer;

			@Override
			public BlockEntityWithoutLevelRenderer getCustomRenderer() {
				if (renderer == null) renderer = new BowRenderer();
				return renderer;
			}
		}, com.toast.aurapoints.AuraPoints.WORLD_TREE_BOW.get());
		event.registerItem(new IClientItemExtensions() {
			private BlockEntityWithoutLevelRenderer renderer;

			@Override
			public BlockEntityWithoutLevelRenderer getCustomRenderer() {
				if (renderer == null) renderer = staffRenderer();
				return renderer;
			}
		}, com.toast.aurapoints.AuraPoints.APPRENTICE_WAND.get());
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath("aurapoints", path);
	}

	// ---------------------------------------------------------------
	// The bow
	// ---------------------------------------------------------------

	/** Java-space points of the old model (pixels): the string's ends, its middle at rest, and the way it's drawn. */
	private static final float TIP_UP_X = 16.27f, TIP_UP_Y = 14.26f, TIP_DN_X = 1.74f, TIP_DN_Y = -0.27f;
	private static final float NOCK_X = 9.0f, NOCK_Y = 7.0f, DRAW = 4.0f, BACK_X = 0.7071f, BACK_Y = -0.7071f;
	/** Limb pivots (where they leave the grip) and how far they bend at full draw. */
	private static final float LIMB_UP_X = 6.4f, LIMB_UP_Y = 12.4f, LIMB_DN_X = 4.6f, LIMB_DN_Y = 8.6f, BEND = (float) Math.toRadians(7);

	private static final class BowRenderer extends GeoItemRenderer<WorldTreeBowItem> {

		BowRenderer() {
			super(new BowModel());
			addRenderLayer(new AutoGlowingGeoLayer<>(this));
		}

		@Override
		public void renderByItem(ItemStack stack, ItemDisplayContext context, com.mojang.blaze3d.vertex.PoseStack pose,
				net.minecraft.client.renderer.MultiBufferSource buffers, int light, int overlay) {
			LivingEntity who = context.firstPerson() ? Minecraft.getInstance().player : holder;
			((BowModel) model).pull = pull(who, stack);
			super.renderByItem(stack, context, pose, buffers, light, overlay);
		}
	}

	/** How far it's drawn, 0..1, like the vanilla bow's "pull" (20 ticks to full), smooth between ticks. */
	private static float pull(LivingEntity who, ItemStack stack) {
		// DEV ONLY (gradle runClient -Pgeotest): a bow nobody holds (an item display) draws by itself every 2 s
		if (who == null && com.toast.aurapoints.DevGeoTest.on()) return Mth.clamp((System.currentTimeMillis() % 2000) / 1500f, 0f, 1f);
		if (who == null || !who.isUsingItem() || who.getUseItem() != stack) return 0f;
		float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
		float ticks = stack.getUseDuration(who) - who.getUseItemRemainingTicks() + partial;
		return Mth.clamp(ticks / 20f, 0f, 1f);
	}

	private static final class BowModel extends DefaultedItemGeoModel<WorldTreeBowItem> {

		float pull;

		BowModel() {
			super(id("world_tree_bow_geo"));
		}

		@Override
		public void setCustomAnimations(WorldTreeBowItem item, long instanceId, AnimationState<WorldTreeBowItem> state) {
			super.setCustomAnimations(item, instanceId, state);
			// ease out: most of the bend comes early, like a real draw
			float p = 1f - (1f - pull) * (1f - pull);
			float nx = NOCK_X + BACK_X * DRAW * p, ny = NOCK_Y + BACK_Y * DRAW * p;
			float bendUp = -BEND * p, bendDn = BEND * p;
			GeoBone limbUp = getBone("limb_up").orElse(null), limbDn = getBone("limb_dn").orElse(null);
			if (limbUp != null) limbUp.setRotZ(limbUp.getRotZ() + bendUp);
			if (limbDn != null) limbDn.setRotZ(limbDn.getRotZ() + bendDn);
			aimString("string_up", TIP_UP_X, TIP_UP_Y, LIMB_UP_X, LIMB_UP_Y, limbUp, nx, ny);
			aimString("string_dn", TIP_DN_X, TIP_DN_Y, LIMB_DN_X, LIMB_DN_Y, limbDn, nx, ny);
			getBone("arrow").ifPresent(arrow -> {
				arrow.setHidden(pull <= 0f);
				// the model holds it fully drawn: slide it forward by what's not drawn yet (GeckoLib's X is mirrored)
				float off = DRAW * (1f - p);
				// (set, not added: no animation touches this bone, so GeckoLib doesn't reset it between frames)
				arrow.setPosX(BACK_X * off);
				arrow.setPosY(-BACK_Y * off);
			});
		}

		/** Turns and stretches one half of the string so it runs from its (bent) limb's tip to the nock. */
		private void aimString(String name, float tx, float ty, float px, float py, GeoBone limb, float nx, float ny) {
			GeoBone s = getBone(name).orElse(null);
			if (s == null) return;
			float bend = limb == null ? 0f : limb.getRotZ();
			// the tip, carried round the limb's pivot by its bend
			float dx = tx - px, dy = ty - py, c = Mth.cos(bend), sn = Mth.sin(bend);
			float wx = px + dx * c - dy * sn, wy = py + dx * sn + dy * c;
			float vx = nx - wx, vy = ny - wy;
			float len = Mth.sqrt(vx * vx + vy * vy);
			// the bar points along +Y: turn it onto (vx, vy), relative to the limb it hangs from
			s.setRotZ((float) Math.atan2(-vx, vy) - bend);
			s.setScaleY(len);
		}
	}

	// ---------------------------------------------------------------
	// The Mage staffs (looks 3 and 5)
	// ---------------------------------------------------------------

	/**
	 * The hourglass tips over forward, half round the axle through the brass arms (the model's X axis; Toast 2026-12-09:
	 * "spins forward", the old frame models turned it sideways round Z). Its top comes toward the model's -Z side
	 * (measured in Blockbench: keyframe +180 on X; GeckoLib negates X keyframes when it loads them, hence -PI here).
	 */
	private static final float HOURGLASS_TURN = (float) -Math.PI;

	private static StaffRenderer staff;

	/** The one staff renderer (the hand and ElementTome's circling book share it). */
	static StaffRenderer staffRenderer() {
		if (staff == null) staff = new StaffRenderer();
		return staff;
	}

	static final class StaffRenderer extends GeoItemRenderer<com.toast.aurapoints.item.ApprenticeStaffItem> {

		StaffRenderer() {
			super(new StaffModel());
			addRenderLayer(new AutoGlowingGeoLayer<>(this));
		}

		@Override
		public void renderByItem(ItemStack stack, ItemDisplayContext context, com.mojang.blaze3d.vertex.PoseStack pose,
				net.minecraft.client.renderer.MultiBufferSource buffers, int light, int overlay) {
			var cmd = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA);
			int look = cmd == null ? 0 : com.toast.aurapoints.ability.Mage.lookOf(cmd.value());
			if (look != 3 && look != 5 && look != ElementTome.LOOK) return; // (only these have builtin/entity models)
			((StaffModel) model).look = look;
			if (look == ElementTome.LOOK) {
				renderTome(stack, context, pose, buffers, light, overlay);
				return;
			}
			if (look == 3) {
				StaffHourglass.Pose glass = StaffHourglass.pose(context.firstPerson() ? Minecraft.getInstance().player : holder);
				turn = glass.turn();
				StaffHourglass.fills(glass.down(), sand);
			}
			super.renderByItem(stack, context, pose, buffers, light, overlay);
		}

		/**
		 * The Elementalist's tome in a hand, the GUI, on the ground or in a frame. Circling style: a holder's hands draw
		 * nothing in third person (ElementTome draws the book round them) and, with the first-person circling option on,
		 * nothing in your first person either; everywhere else it floats open over the palm (the held animations).
		 */
		private void renderTome(ItemStack stack, ItemDisplayContext context, com.mojang.blaze3d.vertex.PoseStack pose,
				net.minecraft.client.renderer.MultiBufferSource buffers, int light, int overlay) {
			if (ElementTome.isDrawing()) { // ElementTome's circling book
				super.renderByItem(stack, context, pose, buffers, light, overlay);
				return;
			}
			boolean inHand = context.firstPerson() || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
					|| context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
			// a hand context outside any entity's render: a first-person arm mod (Punchy) drawing YOUR hand items with
			// a third-person context, with or without shaders (Iris draws the hands its own way; 5.83.2)
			boolean armMod = inHand && !context.firstPerson() && holder == null;
			LivingEntity who = context.firstPerson() || armMod ? Minecraft.getInstance().player : holder;
			if (!inHand) who = null;
			// your own arms in first person during a gesture (Player Animator, third-person hand context): the book
			// stays in your hand there, turned towards your eye (5.83.0; it used to circle round your head instead)
			boolean ownGesture = who != null && !context.firstPerson() && ElementTome.ownFirstPersonPass(who);
			// a first-person arm mod's hand (Punchy) during a cast gesture: the gesture's own arms hold the book then
			// (vanilla hides its hand items meanwhile; that mod does not), so no second book here
			if (armMod && ElementTome.gestureArmsShown()) return;
			if (who != null && !ElementTome.heldStyle()) {
				if (!context.firstPerson() && !ownGesture) return;
				if (ElementTome.orbitFirstPerson()) return;
			}
			ElementTome.begin(who, true);
			pose.pushPose();
			try {
				if (ownGesture) ElementTome.faceEye(pose, context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND, armMod);
				super.renderByItem(stack, context, pose, buffers, light, overlay);
			} finally {
				pose.popPose();
				ElementTome.end();
			}
		}

		/** The hourglass of the staff drawn now: how far through a turn (0..1), how full each sand stage is. */
		private float turn;
		private final float[] sand = new float[4];
		private static final String[] SAND_BONES = {"sand_lo_wide", "sand_lo_narrow", "sand_hi_narrow", "sand_hi_wide"};

		/**
		 * Set per draw, not in setCustomAnimations: all staffs of a look share one animation instance, and GeckoLib
		 * runs the animation step only for the first of them each frame (the hotbar or a stand would set everyone's
		 * hourglass).
		 */
		@Override
		public void renderRecursively(com.mojang.blaze3d.vertex.PoseStack pose, com.toast.aurapoints.item.ApprenticeStaffItem animatable,
				GeoBone bone, net.minecraft.client.renderer.RenderType renderType, net.minecraft.client.renderer.MultiBufferSource buffers,
				com.mojang.blaze3d.vertex.VertexConsumer buffer, boolean isReRender, float partialTick, int light, int overlay, int colour) {
			// (no animation touches these bones, so GeckoLib never resets them: set them every draw)
			String name = bone.getName();
			if (name.equals("hourglass")) bone.setRotX(HOURGLASS_TURN * turn);
			else if (name.startsWith("sand_")) {
				for (int i = 0; i < SAND_BONES.length; i++) {
					if (!name.equals(SAND_BONES[i])) continue;
					// an empty stage hides its sand (a flat box would still show its underside)
					bone.setHidden(sand[i] <= 0.001f);
					bone.setScaleY(Math.max(sand[i], 0.001f));
				}
			}
			if (((StaffModel) model).look == ElementTome.LOOK) colour = ElementTome.bone(bone, colour);
			super.renderRecursively(pose, animatable, bone, renderType, buffers, buffer, isReRender, partialTick, light, overlay, colour);
		}

		/** One animation clock per look, shared by every staff of that look (no per-stack GeckoLib id). */
		@Override
		public long getInstanceId(com.toast.aurapoints.item.ApprenticeStaffItem animatable) {
			if (((StaffModel) model).look == ElementTome.LOOK && ElementTome.isDrawing()) return ElementTome.instanceId();
			return -1000L - ((StaffModel) model).look;
		}
	}

	private static final class StaffModel extends software.bernie.geckolib.model.GeoModel<com.toast.aurapoints.item.ApprenticeStaffItem> {

		int look;

		private static final ResourceLocation[] GEO = {id("geo/item/staff_chrono.geo.json"), id("geo/item/staff_black.geo.json"), id("geo/item/staff_elem.geo.json")};
		private static final ResourceLocation[] TEX = {id("textures/item/staff_chrono.png"), id("textures/item/staff_black.png"), id("textures/item/staff_elem.png")};
		private static final ResourceLocation[] ANIM = {id("animations/item/staff_chrono.animation.json"), id("animations/item/staff_black.animation.json"), id("animations/item/staff_elem.animation.json")};

		private int i() {
			return look == 5 ? 1 : look == ElementTome.LOOK ? 2 : 0;
		}

		@Override
		public ResourceLocation getModelResource(com.toast.aurapoints.item.ApprenticeStaffItem animatable) {
			return GEO[i()];
		}

		@Override
		public ResourceLocation getTextureResource(com.toast.aurapoints.item.ApprenticeStaffItem animatable) {
			return TEX[i()];
		}

		@Override
		public ResourceLocation getAnimationResource(com.toast.aurapoints.item.ApprenticeStaffItem animatable) {
			return ANIM[i()];
		}
	}
}
