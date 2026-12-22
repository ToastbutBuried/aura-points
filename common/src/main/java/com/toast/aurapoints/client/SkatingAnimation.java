package com.toast.aurapoints.client;

import com.toast.aurapoints.config.AuraClientConfig;
import dev.kosmx.playerAnim.api.TransformType;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode;
import dev.kosmx.playerAnim.api.layered.IAnimation;
import dev.kosmx.playerAnim.core.util.Vec3f;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * CLIENT ONLY. The Skater's body on the ice (one instance per player, a Player Animator layer): strides, leans, crossovers,
 * the tuck downhill, the brake and the spin jump, all from client/SkatingPose. It sits under BendingAnimation, so casts take the arms
 * over while the legs skate on. In first person nothing of it shows: the view stays calm.
 */
public class SkatingAnimation implements IAnimation {

	private static final Vector3f HIP_R = new Vector3f(-1.9f, 12, 0), HIP_L = new Vector3f(1.9f, 12, 0);

	private final AbstractClientPlayer player;
	private final SkatingPose pose = new SkatingPose();
	private float solvedAt = -1;
	private int solvedTick = -1;

	public SkatingAnimation(AbstractClientPlayer player) {
		this.player = player;
	}

	private Skating.Rider rider() {
		return Skating.of(player.getId());
	}

	@Override
	public void tick() {
	}

	@Override
	public boolean isActive() {
		Skating.Rider r = rider();
		return r != null && (r.weight > 0 || r.weightO > 0);
	}

	@Override
	public void setupAnim(float tickDelta) {
	}

	/** The pose at this moment, worked out once per frame. */
	SkatingPose pose(Skating.Rider r, float partial) {
		if (solvedAt != partial || solvedTick != Skating.clock()) {
			solvedAt = partial;
			solvedTick = Skating.clock();
			pose.solve(r, partial, Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot), player.tickCount + partial);
		}
		return pose;
	}

	private static Vec3f mix(float w, Vec3f from, Vector3f to) {
		return new Vec3f(Mth.lerp(w, from.getX(), to.x), Mth.lerp(w, from.getY(), to.y), Mth.lerp(w, from.getZ(), to.z));
	}

	@Override
	public Vec3f get3DTransform(String part, TransformType type, float tickDelta, Vec3f value0) {
		Skating.Rider r = rider();
		if (r == null || FirstPersonMode.isFirstPersonPass() || type != TransformType.ROTATION && type != TransformType.POSITION) return value0;
		SkatingPose p = pose(r, tickDelta);
		boolean rot = type == TransformType.ROTATION, body = part.equals("body");
		if (AuraClientConfig.ANIMATIONS.get() == AuraClientConfig.AnimationMode.OFF) {
			// no moves, but the blades still lift the feet
			return body && !rot ? new Vec3f(value0.getX(), value0.getY() + SkatingPose.BLADE / 16f * p.weight, value0.getZ()) : value0;
		}
		float w = p.weight;
		return switch (part) {
			case "body" -> {
				Vector3f v = rot ? p.bodyRot : p.bodyPos;
				// vanilla draws a sneaking player lower and bent: that is taken back, the tuck is our own
				float sneak = rot || !player.isCrouching() ? 0 : 0.125f * w;
				yield new Vec3f(value0.getX() + v.x, value0.getY() + v.y + sneak, value0.getZ() + v.z);
			}
			case "torso" -> mix(w, value0, rot ? p.torsoRot : p.torsoPos);
			case "head" -> {
				if (!rot) yield mix(w, value0, p.torsoPos);
				// it keeps looking where the player looks, level; in the spin it goes round with the rest
				float look = w * (1 - p.dizzy);
				yield new Vec3f(value0.getX() * (1 - w * p.dizzy), (value0.getY() + p.headYaw * w) * (1 - w * p.dizzy), value0.getZ() + p.headRoll * look);
			}
			case "rightArm" -> mix(w, value0, rot ? p.armR : p.armRPos);
			case "leftArm" -> mix(w, value0, rot ? p.armL : p.armLPos);
			case "rightLeg" -> mix(w, value0, rot ? p.legR : HIP_R);
			case "leftLeg" -> mix(w, value0, rot ? p.legL : HIP_L);
			default -> value0;
		};
	}

	static SkatingAnimation of(AbstractClientPlayer player) {
		var anim = dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess.getPlayerAssociatedData(player).get(ClientAnimations.SKATING);
		return anim instanceof SkatingAnimation s ? s : null;
	}
}
