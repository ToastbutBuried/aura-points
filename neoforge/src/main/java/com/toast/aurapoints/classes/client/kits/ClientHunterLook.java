package com.toast.aurapoints.classes.client.kits;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.client.moves.ClientMoves;
import com.toast.aurapoints.classes.client.moves.HandCurve;
import com.toast.aurapoints.classes.client.moves.MotionBlend;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.kits.HunterGear;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;

import java.util.HashMap;
import java.util.Map;

/** CLIENT ONLY. The weapon in the own hand while it is wound up, swung or sharpened, and the trophy on everybody's back. */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class ClientHunterLook {
	private ClientHunterLook() {
	}

	private static final Map<Integer, ItemStack> TROPHIES = new HashMap<>();
	private static final ItemStack STONE = new ItemStack(Items.FLINT);

	static void init() {
	}

	static {
		Net.onClient("huntrophy", t -> {
			ResourceLocation id = ResourceLocation.tryParse(t.getString("i"));
			if (t.getString("i").isEmpty() || id == null) TROPHIES.remove(t.getInt("id"));
			else TROPHIES.put(t.getInt("id"), new ItemStack(BuiltInRegistries.ITEM.get(id)));
		});
	}

	@SubscribeEvent
	public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
		TROPHIES.clear();
	}

	// ---- first person: x to the side of the hand, y up, z back; then turns about x, y, z

	private static final float[] REST = {0.56f, -0.52f, -0.72f, 0, 0, 0}, UP = {0.58f, -0.26f, -0.86f, 12, -8, -10}, FULL = {0.62f, -0.1f, -0.88f, 30, -14, -14};
	private static final float[][] SWING = {{0, 0.62f, -0.1f, -0.88f, 30, -14, -14}, {1.8f, 0.1f, -0.2f, -0.86f, -58, 30, 40}, {3.6f, -0.75f, -0.42f, -0.8f, -74, 74, 62}, {6.5f, -0.95f, -0.62f, -0.7f, -70, 84, 66}, {6.6f, 0.7f, -1.3f, -0.72f, 0, 0, 0}, {15, 0.56f, -0.52f, -0.72f, 0, 0, 0}};

	/** The heavy blow: up behind the head, straight down, and it sticks there for a moment. */
	private static final float[][] CLEAVE = {{0, 0.56f, -0.52f, -0.72f, 0, 0, 0}, {2.6f, 0.5f, 0.02f, -0.8f, 52, -4, -8}, {4, 0.16f, -0.36f, -0.98f, -70, 6, 10}, {6, 0.12f, -0.58f, -0.92f, -88, 8, 10},
			{11, 0.14f, -0.62f, -0.9f, -84, 8, 10}, {20, 0.56f, -0.52f, -0.72f, 0, 0, 0}};
	/** The bow after the strong shot: from where it was drawn it jumps forward and tips over. */
	private static final float[][] LOOSED = {{0, 0.28f, -0.34f, -0.58f, -14, -10, -10}, {1.2f, 0.3f, -0.28f, -0.8f, -40, -12, -16}, {4.5f, 0.38f, -0.38f, -0.75f, -24, -8, -11}, {11, 0.56f, -0.52f, -0.72f, 0, 0, 0}};

	private static final MotionBlend BLEND = new MotionBlend();

	private static boolean on(LocalPlayer p, Move m) {
		return ClientMoves.time(p.getId(), m, 0) >= 0;
	}

	/** Is the weapon in the own hand drawn here right now? Not for the next draw, or something else in the hand by now: the game's own picture. */
	static boolean draws(LocalPlayer p) {
		ItemStack item = p.getMainHandItem();
		if (item.isEmpty()) return false;
		if (on(p, Move.BOW_POWER)) return !p.isUsingItem() && HunterGear.longbow(item);
		if (on(p, Move.FINISH_CLEAVE)) return HunterGear.blade(item);
		return on(p, Move.BIG_CHARGE) || on(p, Move.BIG_SWING) || on(p, Move.WHET);
	}

	@SubscribeEvent
	public static void onHand(RenderHandEvent event) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null) return;
		float t = event.getPartialTick();
		float charge = ClientMoves.time(p.getId(), Move.BIG_CHARGE, t), swing = ClientMoves.time(p.getId(), Move.BIG_SWING, t), whet = ClientMoves.time(p.getId(), Move.WHET, t);
		float cleave = ClientMoves.time(p.getId(), Move.FINISH_CLEAVE, t), loosed = ClientMoves.time(p.getId(), Move.BOW_POWER, t);
		if (charge < 0 && swing < 0 && whet < 0 && cleave < 0 && loosed < 0) return;
		int side = p.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
		if (event.getHand() == InteractionHand.OFF_HAND) {
			if (whet >= 0) event.setCanceled(true);
			return;
		}
		ItemStack item = event.getItemStack();
		// the next draw, or something else in the hand by now: the game's own picture
		if (item.isEmpty() || loosed >= 0 && (p.isUsingItem() || !HunterGear.longbow(item)) || cleave >= 0 && !HunterGear.blade(item)) return;
		event.setCanceled(true);
		float[] at = new float[6];
		if (charge >= 0) {
			float a = ease(charge / 6), b = ease((charge - 6) / 12);
			for (int i = 0; i < 6; i++) at[i] = Mth.lerp(b, Mth.lerp(a, REST[i], UP[i]), FULL[i]);
			float shake = 0.006f * Mth.clamp(charge / 18, 0, 1) * Mth.sin((p.tickCount + t) * 2.7f);
			at[0] += shake;
			at[1] += shake;
		} else if (swing >= 0) {
			HandCurve.at(SWING, swing, at);
		} else if (cleave >= 0) {
			HandCurve.at(CLEAVE, cleave, at);
		} else if (loosed >= 0) {
			HandCurve.at(LOOSED, loosed, at);
		} else {
			float a = ease(whet / 3) * (1 - ease((whet - 22) / 4));
			float[] lie = {0.42f, -0.46f, -0.95f, 0, 24, 52};
			for (int i = 0; i < 6; i++) at[i] = Mth.lerp(a, REST[i], lie[i]);
			// the stone goes up and down the blade
			float stroke = Mth.sin(whet * Mth.TWO_PI / 8);
			PoseStack pose = event.getPoseStack();
			pose.pushPose();
			pose.translate(side * (0.06f + 0.16f * stroke), -0.27f - 0.3f * (1 - a) - 0.09f * stroke, -0.82f);
			pose.mulPose(Axis.ZP.rotationDegrees(side * 40));
			pose.scale(0.2f, 0.2f, 0.2f);
			mc.getItemRenderer().renderStatic(STONE, ItemDisplayContext.FIXED, event.getPackedLight(), OverlayTexture.NO_OVERLAY, pose, event.getMultiBufferSource(), p.level(), 0);
			pose.popPose();
		}
		if (cleave >= 0) BLEND.apply(Move.FINISH_CLEAVE, cleave, CLEAVE[1][0], t, at);
		else if (swing >= 0) BLEND.apply(Move.BIG_SWING, swing, SWING[1][0], t, at);
		else BLEND.apply(charge >= 0 ? Move.BIG_CHARGE : loosed >= 0 ? Move.BOW_POWER : Move.WHET, Math.max(charge, Math.max(loosed, whet)), loosed >= 0 ? LOOSED[1][0] : 0, t, at);
		PoseStack pose = event.getPoseStack();
		pose.pushPose();
		pose.translate(side * at[0], at[1], at[2]);
		pose.mulPose(Axis.YP.rotationDegrees(side * at[4]));
		pose.mulPose(Axis.ZP.rotationDegrees(side * at[5]));
		pose.mulPose(Axis.XP.rotationDegrees(at[3]));
		mc.getEntityRenderDispatcher().getItemInHandRenderer().renderItem(p, item, side > 0 ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND, side < 0, pose, event.getMultiBufferSource(), event.getPackedLight());
		pose.popPose();
	}

	static float ease(float t) {
		t = Mth.clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}

	// ---- the trophy

	private static final class Trophy extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
		Trophy(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
			super(parent);
		}

		@Override
		public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer p, float a, float b, float t, float c, float d, float e) {
			ItemStack s = TROPHIES.get(p.getId());
			// wings need the place
			if (s == null || p.isInvisible() || p.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) return;
			pose.pushPose();
			getParentModel().body.translateAndRotate(pose);
			boolean head = s.getItem() instanceof BlockItem;
			boolean armor = !p.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
			pose.translate(0.12f, 0.42f, (head ? 0.25f : 0.17f) + (armor ? 0.06f : 0));
			// the model is upside down; hung on a strap, a little askew
			pose.mulPose(Axis.ZP.rotationDegrees(180 + 14));
			if (head) pose.mulPose(Axis.YP.rotationDegrees(180));
			float size = head ? 0.62f : 0.42f;
			pose.scale(size, size, size);
			Minecraft.getInstance().getItemRenderer().renderStatic(p, s, ItemDisplayContext.FIXED, false, pose, buffers, p.level(), light, OverlayTexture.NO_OVERLAY, p.getId());
			pose.popPose();
		}
	}

	@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
	static final class Layers {
		private Layers() {
		}

		@SubscribeEvent
		public static void add(EntityRenderersEvent.AddLayers event) {
			for (var skin : event.getSkins()) if (event.getSkin(skin) instanceof PlayerRenderer r) r.addLayer(new Trophy(r));
		}
	}
}
