package com.toast.aurapoints.client.anim;

import com.zigythebird.playeranim.animation.PlayerAnimManager;
import com.zigythebird.playeranimcore.animation.AnimationData;
import com.zigythebird.playeranimcore.bones.PlayerAnimBone;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;

/**
 * CLIENT ONLY. One of our {@link IAnimation} layers inside PAL (Player Animation Library). The only place that knows both ways to write a
 * pose; checked against PAL 1.1.7's PlayerRendererMixin, PlayerModelMixin, ItemInHandLayerMixin and RenderUtil:
 * <ul>
 * <li>body: pixels, x mirrored; x and y rotation negated; turned about a point 0.75 (ours: 0.7) above the feet</li>
 * <li>head, torso, limbs: the position is the way from the part's rest pose, y up</li>
 * <li>items: moved before the hand's own turn and scaled last, ours the other way round</li>
 * </ul>
 */
final class PalLayer implements com.zigythebird.playeranimcore.animation.layered.IAnimation {

	/** Our turning point of the whole body against PAL's, in blocks. */
	private static final float PIVOT = 0.75f - 0.7f;

	final IAnimation ours;
	private final AbstractClientPlayer player;

	PalLayer(AbstractClientPlayer player, IAnimation ours) {
		this.player = player;
		this.ours = ours;
	}

	private float partial() {
		PlayerAnimManager m = PlayerAnimations.manager(player);
		return m == null ? 0 : m.getTickDelta();
	}

	/** Nothing here: PAL ticks at the end of the player's tick, and sleeping layers too. Ours tick in {@link PlayerAnimations#tick}. */
	@Override
	public void tick(AnimationData state) {
	}

	@Override
	public void setupAnim(AnimationData state) {
		ours.setupAnim(state.getPartialTick());
	}

	@Override
	public boolean isActive() {
		return ours.isActive();
	}

	@Override
	public com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode getFirstPersonMode() {
		return switch (ours.getFirstPersonMode(partial())) {
			case NONE -> com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode.NONE;
			case VANILLA -> com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode.VANILLA;
			case THIRD_PERSON_MODEL -> com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode.THIRD_PERSON_MODEL;
		};
	}

	@Override
	public com.zigythebird.playeranimcore.api.firstPerson.FirstPersonConfiguration getFirstPersonConfiguration() {
		FirstPersonConfiguration c = ours.getFirstPersonConfiguration(partial());
		return new com.zigythebird.playeranimcore.api.firstPerson.FirstPersonConfiguration(c.showRightArm(), c.showLeftArm(), c.showRightItem(), c.showLeftItem());
	}

	@Override
	public PlayerAnimBone get3DTransform(PlayerAnimBone bone) {
		switch (bone.getName()) {
			case "body" -> body(bone);
			case "right_item" -> item(bone, "rightItem");
			case "left_item" -> item(bone, "leftItem");
			case "head" -> part(bone, "head");
			case "torso" -> part(bone, "torso");
			case "right_arm" -> part(bone, "rightArm");
			case "left_arm" -> part(bone, "leftArm");
			case "right_leg" -> part(bone, "rightLeg");
			case "left_leg" -> part(bone, "leftLeg");
			default -> {
			}
		}
		return bone;
	}

	private void body(PlayerAnimBone b) {
		float partial = partial();
		Vec3f rot = new Vec3f(-b.rotX, -b.rotY, b.rotZ), off = pivot(rot);
		Vec3f pos = new Vec3f(-b.positionX / 16 - off.getX(), b.positionY / 16 - off.getY(), b.positionZ / 16 - off.getZ());
		pos = ours.get3DTransform("body", TransformType.POSITION, partial, pos);
		rot = ours.get3DTransform("body", TransformType.ROTATION, partial, rot);
		scale(b, "body", partial);
		off = pivot(rot);
		b.updatePosition(-(pos.getX() + off.getX()) * 16, (pos.getY() + off.getY()) * 16, (pos.getZ() + off.getZ()) * 16);
		b.updateRotation(-rot.getX(), -rot.getY(), rot.getZ());
	}

	/** How much further PAL has to move a body turned like this, because it turns it about a higher point. */
	private static Vec3f pivot(Vec3f rot) {
		float sx = (float) Math.sin(rot.getX()), cx = (float) Math.cos(rot.getX()), sy = (float) Math.sin(rot.getY()), cy = (float) Math.cos(rot.getY()),
				sz = (float) Math.sin(rot.getZ()), cz = (float) Math.cos(rot.getZ());
		// "up" after the turn, against up
		return new Vec3f(PIVOT * (cz * sx * sy - sz * cx), PIVOT * (sz * sx * sy + cz * cx - 1), PIVOT * sx * cy);
	}

	private void part(PlayerAnimBone b, String part) {
		float partial = partial();
		PartPose rest = rest(part);
		Vec3f pos = ours.get3DTransform(part, TransformType.POSITION, partial, new Vec3f(b.positionX + rest.x, rest.y - b.positionY, b.positionZ + rest.z));
		// the game's own angles come in once round at most: blending with one further round would take the long way
		boolean first = PlayerAnimations.first(player, this);
		Vec3f rot = ours.get3DTransform(part, TransformType.ROTATION, partial,
				first ? new Vec3f(wrap(b.rotX), wrap(b.rotY), wrap(b.rotZ)) : new Vec3f(b.rotX, b.rotY, b.rotZ));
		scale(b, part, partial);
		b.updatePosition(pos.getX() - rest.x, rest.y - pos.getY(), pos.getZ() - rest.z);
		b.updateRotation(rot.getX(), rot.getY(), rot.getZ());
	}

	/** Into -pi..pi, half a turn to -pi: a swimming arm is at exactly that, and blends from that side. */
	private static float wrap(float a) {
		double b = (a + Math.PI) % (2 * Math.PI);
		return (float) ((b < 0 ? b + 2 * Math.PI : b) - Math.PI);
	}

	/** Where the part hangs at rest (slim arms half a pixel lower). */
	private PartPose rest(String part) {
		if (Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer) {
			PlayerModel<?> m = renderer.getModel();
			ModelPart p = switch (part) {
				case "head" -> m.head;
				case "torso" -> m.body;
				case "rightArm" -> m.rightArm;
				case "leftArm" -> m.leftArm;
				case "rightLeg" -> m.rightLeg;
				default -> m.leftLeg;
			};
			return p.getInitialPose();
		}
		return PartPose.ZERO;
	}

	private void item(PlayerAnimBone b, String part) {
		float partial = partial();
		// PAL: move, the hand's turn (x -90, y 180), turn, scale; ours: the hand's turn, scale, move, turn (all our scales are even ones)
		Vec3f pos = new Vec3f(over(-b.positionX, b.scaleX), over(-b.positionZ, b.scaleY), over(b.positionY, b.scaleZ));
		pos = ours.get3DTransform(part, TransformType.POSITION, partial, pos);
		Vec3f rot = ours.get3DTransform(part, TransformType.ROTATION, partial, new Vec3f(-b.rotX, -b.rotZ, -b.rotY));
		scale(b, part, partial);
		b.updatePosition(-pos.getX() * b.scaleX, pos.getZ() * b.scaleZ, -pos.getY() * b.scaleY);
		b.updateRotation(-rot.getX(), -rot.getZ(), -rot.getY());
	}

	private static float over(float a, float scale) {
		return scale == 0 ? 0 : a / scale;
	}

	private void scale(PlayerAnimBone b, String part, float partial) {
		Vec3f s = ours.get3DTransform(part, TransformType.SCALE, partial, new Vec3f(b.scaleX, b.scaleY, b.scaleZ));
		b.updateScale(s.getX(), s.getY(), s.getZ());
	}
}
