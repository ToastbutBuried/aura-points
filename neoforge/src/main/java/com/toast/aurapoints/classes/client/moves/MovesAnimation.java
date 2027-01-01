package com.toast.aurapoints.classes.client.moves;

import com.toast.aurapoints.classes.client.AuraClient;
import com.toast.aurapoints.classes.client.moves.ClientMoves.Body;
import com.toast.aurapoints.classes.moves.Move;
import com.toast.aurapoints.client.anim.TransformType;
import com.toast.aurapoints.client.anim.FirstPersonConfiguration;
import com.toast.aurapoints.client.anim.FirstPersonMode;
import com.toast.aurapoints.client.anim.IAnimation;
import com.toast.aurapoints.client.anim.Vec3f;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * CLIENT ONLY. The bare hands on a player's body: a Player Animator layer, one per player, worked out anew for every frame from
 * {@link ClientMoves} by {@link Rig}. In first person the arms come from {@link FirstPerson} instead.
 */
public final class MovesAnimation implements IAnimation {
	private static final Vector3f HIP_R = new Vector3f(-1.9f, 12, 0), HIP_L = new Vector3f(1.9f, 12, 0);

	private final AbstractClientPlayer player;
	private final Rig rig = new Rig();
	private float solvedAt = -1;
	private int solvedTick = -1;

	public MovesAnimation(AbstractClientPlayer player) {
		this.player = player;
	}

	private Body body() {
		return ClientMoves.get(player.getId());
	}

	@Override
	public void tick() {
	}

	@Override
	public boolean isActive() {
		Body b = body();
		return b != null && !b.idle() && AuraClient.animations();
	}

	@Override
	public void setupAnim(float tickDelta) {
	}

	private static Vec3f mix(float w, Vec3f from, Vector3f to) {
		return new Vec3f(Mth.lerp(w, from.getX(), to.x), Mth.lerp(w, from.getY(), to.y), Mth.lerp(w, from.getZ(), to.z));
	}

	@Override
	public Vec3f get3DTransform(String part, TransformType type, float tickDelta, Vec3f value0) {
		if (type != TransformType.ROTATION && type != TransformType.POSITION) return value0;
		Body b = body();
		if (b == null) return value0;
		boolean rot = type == TransformType.ROTATION;
		if (FirstPersonMode.isFirstPersonPass()) return AuraClient.casting(player.getId()) ? value0 : FirstPerson.arm(player, b, part, rot, tickDelta, value0);
		if (solvedAt != tickDelta || solvedTick != ClientMoves.clock()) {
			solvedAt = tickDelta;
			solvedTick = ClientMoves.clock();
			rig.solve(player, b, tickDelta);
		}
		float w = rig.weight;
		if (w <= 0) return value0;
		// lying in somebody's arms or flying, the whole body is laid down by BodyDraw
		boolean carried = b.by >= 0 || b.flying;
		if (!carried && !part.endsWith("Leg") && AuraClient.casting(player.getId())) return value0;
		return switch (part) {
			case "body" -> {
				if (carried || player.isVisuallySwimming()) yield value0;
				Vector3f v = rot ? rig.bodyRot : rig.bodyPos;
				yield new Vec3f(value0.getX() + v.x, value0.getY() + v.y, value0.getZ() + v.z);
			}
			case "torso" -> mix(w, value0, rot ? rig.torsoRot : rig.torsoPos);
			case "head" -> {
				if (!rot) yield mix(w, value0, rig.torsoPos);
				float own = rig.headOwn;
				Vec3f look = new Vec3f(value0.getX() + (carried ? 0 : rig.bodyTilt()), value0.getY() + (carried ? 0 : rig.bodyYaw()), value0.getZ());
				yield mix(own, look, rig.headRot);
			}
			case "rightArm" -> mix(w, value0, rot ? rig.armR : rig.armRPos);
			case "leftArm" -> mix(w, value0, rot ? rig.armL : rig.armLPos);
			case "rightLeg" -> mix(w * rig.legs, value0, rot ? rig.legR : HIP_R);
			case "leftLeg" -> mix(w * rig.legs, value0, rot ? rig.legL : HIP_L);
			case "rightItem", "leftItem" -> {
				// the wrist: only a sword move turns it, and only the hand with the sword
				if (!rot || !Poses.sword(b.move) || part.equals("rightItem") != (player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT)) yield value0;
				float[] r = Poses.wrist(b.move, Mth.lerp(tickDelta, b.atO, b.at));
				float side = part.equals("rightItem") ? 1 : -1, k = w * Mth.DEG_TO_RAD;
				yield new Vec3f(value0.getX() + r[0] * k, value0.getY() + side * r[1] * k, value0.getZ() + side * r[2] * k);
			}
			default -> value0;
		};
	}

	@Override
	public FirstPersonMode getFirstPersonMode(float tickDelta) {
		Body b = body();
		if (b == null || player != Minecraft.getInstance().player || !AuraClient.firstPerson() || AuraClient.casting(player.getId())) return FirstPersonMode.NONE;
		// the sword stays in the game's own hand, also while an idle move of Aura Points still fades out below
		if (Poses.sword(b.move) && !FirstPerson.shows(b, tickDelta)) return FirstPersonMode.VANILLA;
		return FirstPerson.shows(b, tickDelta) ? FirstPersonMode.THIRD_PERSON_MODEL : FirstPersonMode.NONE;
	}

	@Override
	public FirstPersonConfiguration getFirstPersonConfiguration(float tickDelta) {
		return new FirstPersonConfiguration(true, true, false, false);
	}
}
