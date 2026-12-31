package com.toast.aurapoints.classes.client.kits;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.kits.GoblinTrinket;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

import java.util.EnumMap;
import java.util.Map;

/** CLIENT ONLY. Trinkets on belts, over the heads of thieves and in stashes. Pictures: nothing of it is in the world. */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class GoblinDraw {
	private GoblinDraw() {
	}

	private static final Map<GoblinTrinket, net.minecraft.world.item.ItemStack> STACKS = new EnumMap<>(GoblinTrinket.class);

	@SubscribeEvent
	public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
		ClientGoblin.POCKETS.clear();
		ClientGoblin.STASHES.clear();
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
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || ClientGoblin.STASHES.isEmpty() || mc.level == null) return;
		Vec3 cam = event.getCamera().getPosition();
		var to = mc.renderBuffers().bufferSource();
		boolean any = false;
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
