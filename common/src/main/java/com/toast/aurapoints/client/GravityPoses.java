package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.ClientAuraState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * CLIENT ONLY. LivingEntityRendererMixin: whoever falls sideways or upwards (Shift, Wrong Way, Flyby) really falls that way: their feet point
 * where down is for them, arms and legs are left behind, the head still looks where they look.
 */
public final class GravityPoses {

	private GravityPoses() {
	}

	private static final Vector3f DOWN = new Vector3f(0, -1, 0);

	private static GravityFx.Fall of(Entity e) {
		return GravityFx.FALLS.isEmpty() ? null : GravityFx.FALLS.get(e.getId());
	}

	/** Before the game turns the body: the axes are still the world's, the feet at the origin. */
	public static void turn(LivingEntity e, PoseStack pose, float partial) {
		GravityFx.Fall f = of(e);
		float k = f == null ? 0 : f.k(partial) * 0.88f;
		if (k <= 0) return;
		Vec3 w = f.way;
		// straight up would be any way round: over the back
		Vec3 back = Vec3.directionFromRotation(0, e.yBodyRot).scale(0.05);
		Quaternionf q = new Quaternionf().rotationTo(DOWN, new Vector3f((float) (w.x + back.x), (float) w.y, (float) (w.z + back.z)).normalize());
		float half = e.getBbHeight() / 2 / Math.max(0.05f, e.getScale());
		pose.translate(0, half, 0);
		pose.mulPose(new Quaternionf().slerp(q, k));
		pose.translate(0, -half, 0);
	}

	public static void after(EntityModel<?> model, Entity e, float age) {
		GravityFx.Fall f = of(e);
		if (f == null || !(model instanceof HumanoidModel<?> m)) return;
		float k = f.k(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
		if (k <= 0) return;
		float flap = Mth.sin(age * 0.9f), flap2 = Mth.cos(age * 0.73f + 1);
		// how far they lie on their back, seen from their own front
		Vec3 ahead = Vec3.directionFromRotation(0, e instanceof LivingEntity l ? l.yBodyRot : e.getYRot());
		float lying = (float) (f.way.x * ahead.x + f.way.z * ahead.z), upside = (float) Math.max(0, f.way.y);
		m.head.xRot = Mth.lerp(k, m.head.xRot, Mth.clamp(m.head.xRot + lying * 1.1f - upside * 0.5f, -1.2f, 1.25f));
		long[] cast = ClientAuraState.bendState(e.getId());
		boolean casting = cast != null && cast[0] == BendingAnimPacket.GESTURE && System.currentTimeMillis() - cast[1] < 400;
		if (!casting) for (ModelPart arm : new ModelPart[]{m.rightArm, m.leftArm}) {
			boolean right = arm == m.rightArm;
			// up over the shoulders, the wind has them
			arm.xRot = Mth.lerp(k, arm.xRot, -2.35f + 0.16f * (right ? flap : flap2));
			arm.yRot = Mth.lerp(k, arm.yRot, 0);
			arm.zRot = Mth.lerp(k, arm.zRot, (right ? 1 : -1) * (0.62f + 0.12f * (right ? flap2 : flap)));
		}
		m.rightLeg.xRot = Mth.lerp(k, m.rightLeg.xRot, -0.5f + 0.12f * flap2);
		m.leftLeg.xRot = Mth.lerp(k, m.leftLeg.xRot, 0.16f + 0.12f * flap);
		m.rightLeg.zRot = Mth.lerp(k, m.rightLeg.zRot, 0.12f);
		m.leftLeg.zRot = Mth.lerp(k, m.leftLeg.zRot, -0.12f);
		m.hat.copyFrom(m.head);
		if (m instanceof PlayerModel<?> p) {
			p.rightSleeve.copyFrom(p.rightArm);
			p.leftSleeve.copyFrom(p.leftArm);
			p.rightPants.copyFrom(p.rightLeg);
			p.leftPants.copyFrom(p.leftLeg);
		}
	}
}
