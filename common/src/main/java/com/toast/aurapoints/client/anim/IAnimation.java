package com.toast.aurapoints.client.anim;

/**
 * CLIENT ONLY. One layer of poses on one player, registered with {@link PlayerAnimations#register}. The numbers are the ones this mod's
 * poses have always been written in (Player Animator's); {@link PalLayer} turns them into the library's:
 * <ul>
 * <li>parts: body (the whole player), head, torso, rightArm, leftArm, rightLeg, leftLeg, rightItem, leftItem</li>
 * <li>rotations in radians, put on as z, y, x; the body's about a point 0.7 blocks above the feet</li>
 * <li>positions: the body in blocks, y up; the other parts their pivot in model pixels, y down; items in pixels in the hand's own frame</li>
 * </ul>
 */
public interface IAnimation {

	/** Every tick while {@link #isActive}, before the player's own tick. */
	void tick();

	boolean isActive();

	/** Before a frame. */
	void setupAnim(float tickDelta);

	/** The part's value after this layer; {@code value0} is what the game and the layers below made of it. */
	Vec3f get3DTransform(String part, TransformType type, float tickDelta, Vec3f value0);

	default FirstPersonMode getFirstPersonMode(float tickDelta) {
		return FirstPersonMode.NONE;
	}

	default FirstPersonConfiguration getFirstPersonConfiguration(float tickDelta) {
		return new FirstPersonConfiguration(false, false, true, true);
	}
}
