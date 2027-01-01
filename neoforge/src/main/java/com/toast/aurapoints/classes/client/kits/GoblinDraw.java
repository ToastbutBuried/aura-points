package com.toast.aurapoints.classes.client.kits;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.kits.GoblinTrinket;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

import java.util.EnumMap;
import java.util.Map;

/** CLIENT ONLY. Trinkets on belts, over the heads of thieves, in stashes and in the air, and a mob's weapon in a goblin's hand. Pictures: nothing of it is in the world. */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class GoblinDraw {
	private GoblinDraw() {
	}

	private static final Map<GoblinTrinket, net.minecraft.world.item.ItemStack> STACKS = new EnumMap<>(GoblinTrinket.class);

	@SubscribeEvent
	public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
		ClientGoblin.leave();
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		if (Minecraft.getInstance().level != null && !Minecraft.getInstance().isPaused()) ClientGoblin.clockTick();
	}

	// ---- a mob's weapon in the goblin's hand

	/** The picture this player holds, null = none, or something real is in the hand. */
	private static ClientGoblin.Held held(Player p) {
		return ClientGoblin.HELD.isEmpty() || !p.getMainHandItem().isEmpty() ? null : ClientGoblin.HELD.get(p.getId());
	}

	private static final class Stolen extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
		Stolen(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
			super(parent);
		}

		@Override
		public void render(PoseStack pose, MultiBufferSource to, int light, AbstractClientPlayer p, float a, float b, float t, float c, float d, float e) {
			ClientGoblin.Held h = held(p);
			if (h == null || p.isInvisible()) return;
			boolean left = p.getMainArm() == HumanoidArm.LEFT;
			pose.pushPose();
			// as vanilla holds an item
			getParentModel().translateToHand(p.getMainArm(), pose);
			pose.mulPose(Axis.XP.rotationDegrees(-90));
			pose.mulPose(Axis.YP.rotationDegrees(180));
			pose.translate((left ? -1 : 1) / 16f, 0.125f, -0.625f);
			Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer().renderItem(p, h.item(), left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, left, pose, to, light);
			pose.popPose();
		}
	}

	@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
	static final class Layers {
		private Layers() {
		}

		@SubscribeEvent
		public static void add(EntityRenderersEvent.AddLayers event) {
			for (var skin : event.getSkins()) if (event.getSkin(skin) instanceof PlayerRenderer r) r.addLayer(new Stolen(r));
		}
	}

	/** Through the own eyes: instead of the empty hand, up from below when it is new, with vanilla's swing. */
	/** Is what they stole drawn in the own hand right now? */
	static boolean draws(LocalPlayer p) {
		return held(p) != null;
	}

	@SubscribeEvent
	public static void onHand(RenderHandEvent event) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null || event.isCanceled() || event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().isEmpty()) return;
		ClientGoblin.Held h = held(p);
		if (h == null) return;
		event.setCanceled(true);
		int side = p.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
		float f = event.getSwingProgress(), root = Mth.sqrt(f), s = Mth.sin(root * Mth.PI), up = Mth.clamp((ClientGoblin.clock - h.since() + event.getPartialTick() - 8) / 6, 0, 1);
		PoseStack pose = event.getPoseStack();
		pose.pushPose();
		pose.translate(side * (0.56f - 0.4f * s), -0.52f - 0.6f * (1 - up) + 0.2f * Mth.sin(root * Mth.TWO_PI), -0.72f - 0.2f * Mth.sin(f * Mth.PI));
		pose.mulPose(Axis.YP.rotationDegrees(side * (45 - 20 * Mth.sin(f * f * Mth.PI))));
		pose.mulPose(Axis.ZP.rotationDegrees(side * -20 * s));
		pose.mulPose(Axis.XP.rotationDegrees(-80 * s));
		pose.mulPose(Axis.YP.rotationDegrees(side * -45));
		Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer().renderItem(p, h.item(), side > 0 ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND, side < 0, pose, event.getMultiBufferSource(), event.getPackedLight());
		pose.popPose();
	}

	/** A thrown trinket: tumbling on its way, then hopping a little where it lies, gone small at the end. */
	private static void toss(ClientGoblin.Toss x, float partial, Vec3 cam, MultiBufferSource to) {
		Minecraft mc = Minecraft.getInstance();
		float t = x.age + partial;
		int last = x.way.length - 1, i = Math.min((int) t, last);
		Vec3 at = i >= last ? x.way[last] : x.way[i].lerp(x.way[i + 1], t - i);
		if (at.distanceToSqr(cam) > 64 * 64 || !mc.level.isLoaded(BlockPos.containing(at))) return;
		float lies = t - last, gone = Mth.clamp((last + 1 + x.stay - t) / 6, 0, 1);
		PoseStack pose = new PoseStack();
		pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
		if (lies < 0) {
			pose.mulPose(Axis.YP.rotationDegrees(t * 24));
			pose.translate(0, 0.2f, 0);
			pose.mulPose(Axis.XP.rotationDegrees(t * 38));
			pose.translate(0, -0.2f, 0);
		} else {
			pose.translate(0, 0.16f * Math.abs(Mth.sin(lies * 0.35f)) * Math.max(0.25f, 1 - lies / 24), 0);
			pose.mulPose(Axis.YP.rotationDegrees(lies * 4));
		}
		pose.scale(gone, gone, gone);
		draw(x.what, pose, to, LevelRenderer.getLightColor(mc.level, BlockPos.containing(at.add(0, 0.3, 0))));
	}

	private static void block(PoseStack pose, MultiBufferSource to, BlockState s, int light, float x, float y, float z, float w, float h, float d) {
		pose.pushPose();
		pose.translate(x - w / 2, y, z - d / 2);
		pose.scale(w, h, d);
		Minecraft.getInstance().getBlockRenderer().renderSingleBlock(s, pose, to, light, OverlayTexture.NO_OVERLAY);
		pose.popPose();
	}

	/** One trinket, about half a block big, standing on the point the pose is at. */
	private static void draw(GoblinTrinket t, PoseStack pose, MultiBufferSource to, int light) {
		if (t == GoblinTrinket.DUCK) {
			BlockState yellow = Blocks.YELLOW_CONCRETE.defaultBlockState();
			block(pose, to, yellow, light, 0, 0, 0, 0.36f, 0.2f, 0.46f);
			block(pose, to, yellow, light, 0, 0.14f, 0.24f, 0.22f, 0.12f, 0.1f);
			block(pose, to, yellow, light, 0, 0.18f, -0.13f, 0.24f, 0.23f, 0.24f);
			block(pose, to, Blocks.ORANGE_CONCRETE.defaultBlockState(), light, 0, 0.24f, -0.29f, 0.16f, 0.06f, 0.1f);
			block(pose, to, Blocks.BLACK_CONCRETE.defaultBlockState(), light, 0.1f, 0.31f, -0.2f, 0.06f, 0.05f, 0.05f);
			block(pose, to, Blocks.BLACK_CONCRETE.defaultBlockState(), light, -0.1f, 0.31f, -0.2f, 0.06f, 0.05f, 0.05f);
			return;
		}
		pose.pushPose();
		pose.translate(0, 0.25f, 0);
		pose.scale(0.55f, 0.55f, 0.55f);
		Minecraft mc = Minecraft.getInstance();
		mc.getItemRenderer().renderStatic(STACKS.computeIfAbsent(t, k -> new net.minecraft.world.item.ItemStack(k.item)), ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, to, mc.level, 0);
		pose.popPose();
	}

	/** After BodyDraw and RunnerBody have put the body back: the pose stands at the feet, not turned. */
	@SubscribeEvent(priority = EventPriority.LOW)
	public static void onPlayer(RenderLivingEvent.Post<?, ?> event) {
		if (!(event.getEntity() instanceof AbstractClientPlayer p) || FirstPersonMode.isFirstPersonPass() || p.isInvisible() || p.isDeadOrDying()) return;
		// not the doll in the inventory
		if (Minecraft.getInstance().screen != null && p == Minecraft.getInstance().player && Minecraft.getInstance().options.getCameraType().isFirstPerson()) return;
		ClientGoblin.Pocket k = ClientGoblin.POCKETS.get(p.getUUID());
		if (k == null) return;
		float t = event.getPartialTick(), time = p.tickCount + t;
		PoseStack pose = event.getPoseStack();
		if (k.own() != null && (p.getPose() == Pose.STANDING || p.getPose() == Pose.CROUCHING) && !p.isPassenger()) {
			boolean low = p.getPose() == Pose.CROUCHING;
			pose.pushPose();
			pose.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(t, p.yBodyRotO, p.yBodyRot)));
			// dangling at the right hip, a little behind
			float swing = 12 * Mth.sin(p.walkAnimation.position(t) * 0.6662f) * Mth.clamp(p.walkAnimation.speed(t), 0, 1);
			pose.translate(0.3f, low ? 0.72f : 0.86f, low ? 0.32f : 0.1f);
			pose.mulPose(Axis.XP.rotationDegrees(swing));
			pose.mulPose(Axis.YP.rotationDegrees(90));
			pose.translate(0, -0.2f, 0);
			pose.scale(0.5f, 0.5f, 0.5f);
			draw(k.own(), pose, event.getMultiBufferSource(), event.getPackedLight());
			pose.popPose();
		}
		if (k.has() != null) {
			boolean mine = Minecraft.getInstance().player != null && Minecraft.getInstance().player.getUUID().equals(k.of());
			float s = mine ? 1.15f : 0.85f;
			pose.pushPose();
			pose.translate(0, p.getBbHeight() + 0.62f + 0.06f * Mth.sin(time * 0.15f), 0);
			pose.mulPose(Axis.YP.rotationDegrees(time * 5));
			pose.scale(s, s, s);
			draw(k.has(), pose, event.getMultiBufferSource(), event.getPackedLight());
			pose.popPose();
		}
	}

	@SubscribeEvent
	public static void onLevel(RenderLevelStageEvent event) {
		Minecraft mc = Minecraft.getInstance();
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || ClientGoblin.STASHES.isEmpty() && ClientGoblin.TOSSES.isEmpty() || mc.level == null) return;
		Vec3 cam = event.getCamera().getPosition();
		var to = mc.renderBuffers().bufferSource();
		boolean any = !ClientGoblin.TOSSES.isEmpty();
		for (ClientGoblin.Toss x : ClientGoblin.TOSSES) toss(x, event.getPartialTick().getGameTimeDeltaPartialTick(true), cam, to);
		for (ClientGoblin.Stash s : ClientGoblin.STASHES) {
			if (s.at().distanceToSqr(cam) > 80 * 80 || !mc.level.isLoaded(BlockPos.containing(s.at()))) continue;
			any = true;
			int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(s.at().add(0, 0.5, 0)));
			PoseStack pose = new PoseStack();
			pose.translate(s.at().x - cam.x, s.at().y - cam.y, s.at().z - cam.z);
			block(pose, to, Blocks.BARREL.defaultBlockState().setValue(net.minecraft.world.level.block.BarrelBlock.FACING, net.minecraft.core.Direction.UP), light, 0, 0, 0, 0.7f, 0.6f, 0.7f);
			int n = Math.min(12, s.in().length);
			for (int i = 0; i < n; i++) {
				GoblinTrinket t = GoblinTrinket.of(s.in()[s.in().length - 1 - i]);
				if (t == null) continue;
				pose.pushPose();
				if (i == 0) pose.translate(0, 0.62f, 0);
				else {
					// the others lie around it
					float a = i * 2.4f;
					pose.translate(Mth.cos(a) * 0.62f, 0, Mth.sin(a) * 0.62f);
					pose.mulPose(Axis.YP.rotation(-a * 1.7f));
				}
				pose.scale(0.8f, 0.8f, 0.8f);
				draw(t, pose, to, light);
				pose.popPose();
			}
		}
		if (any) to.endBatch();
	}
}
