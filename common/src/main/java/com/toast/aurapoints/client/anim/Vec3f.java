package com.toast.aurapoints.client.anim;

/** Three numbers of a pose. */
public record Vec3f(float getX, float getY, float getZ) {
	public static final Vec3f ZERO = new Vec3f(0f, 0f, 0f);
}
