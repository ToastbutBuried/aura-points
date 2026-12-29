package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.ability.SpiritState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** CLIENT ONLY. LivingEntityRendererMixin: how a body stands that nobody is in, and how the first of the Wild Hunt sits. */
public final class SpiritPoses {

	private SpiritPoses() {
	}

	public static void before(EntityModel<?> model, Entity e) {
		if (e instanceof Player && !SpiritHunt.idle() && SpiritState.isHunting(e)) model.riding = true;
	}

	public static void after(EntityModel<?> model, Entity e, float age) {
		if (!(e instanceof LivingEntity body) || !(model instanceof HumanoidModel<?> m)) return;
		float k = SpiritFx.limp(body, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
		if (k <= 0) return;
		float sway = Mth.sin(age * 0.045f) * 0.04f, bend = 0.36f;
		// the back gives way, the head hangs, the arms hang straight down from the shoulders
		m.body.xRot = Mth.lerp(k, m.body.xRot, bend);
		m.body.yRot *= 1 - k;
		m.body.y += 1.6f * k;
		m.head.xRot = Mth.lerp(k, m.head.xRot, 1.02f + sway);
		m.head.yRot *= 1 - k;
		m.head.zRot = Mth.lerp(k, m.head.zRot, 0.13f + sway);
		m.head.y += 1.9f * k;
		for (ModelPart arm : new ModelPart[]{m.rightArm, m.leftArm}) {
			boolean right = arm == m.rightArm;
			arm.xRot = Mth.lerp(k, arm.xRot, -0.1f + sway * (right ? 1.4f : -1.1f));
			arm.yRot *= 1 - k;
			arm.zRot = Mth.lerp(k, arm.zRot, right ? 0.05f : -0.05f);
			arm.y += 1.7f * k;
		}
		// the hips go back, the feet stay under them
		for (ModelPart leg : new ModelPart[]{m.rightLeg, m.leftLeg}) {
			boolean right = leg == m.rightLeg;
			leg.z += 12 * Mth.sin(bend) * k;
			leg.y += 0.4f * k;
			leg.xRot = Mth.lerp(k, leg.xRot, -0.24f);
			leg.yRot = Mth.lerp(k, leg.yRot, right ? -0.1f : 0.1f);
			leg.zRot = Mth.lerp(k, leg.zRot, right ? 0.05f : -0.05f);
		}
		m.hat.copyFrom(m.head);
		if (m instanceof PlayerModel<?> p) {
			p.jacket.copyFrom(p.body);
			p.rightSleeve.copyFrom(p.rightArm);
			p.leftSleeve.copyFrom(p.leftArm);
			p.rightPants.copyFrom(p.rightLeg);
			p.leftPants.copyFrom(p.leftLeg);
		}
	}

	/** Bodies that are no people: they sink and lean. */
	public static void hang(LivingEntity e, PoseStack pose, float partial) {
		float k = SpiritFx.limp(e, partial);
		if (k <= 0) return;
		if (Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(e) instanceof LivingEntityRenderer<?, ?> r && r.getModel() instanceof HumanoidModel<?>) return;
		pose.mulPose(Axis.ZP.rotationDegrees(9 * k));
		pose.mulPose(Axis.XP.rotationDegrees(-7 * k));
		pose.scale(1 + 0.03f * k, 1 - 0.09f * k, 1 + 0.03f * k);
	}
}
