package com.toast.aurapoints.mixin;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * CLIENT ONLY. The awakening ritual's camera (client/RitualCutscene): while it runs, the camera goes where the cutscene
 * says after the game set it up, and counts as detached so the player's own body is drawn.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {

	@Shadow
	private boolean detached;

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Shadow
	public abstract net.minecraft.world.phys.Vec3 getPosition();

	@Shadow
	protected abstract void setRotation(float yaw, float pitch);

	@Inject(method = "setup", at = @At("TAIL"))
	private void aurapoints$ritualCamera(BlockGetter level, Entity entity, boolean detached, boolean thirdPersonReverse, float partialTick, CallbackInfo ci) {
		double[] pose = com.toast.aurapoints.client.RiftCamera.pose(partialTick);
		if (pose == null) pose = com.toast.aurapoints.client.RitualCutscene.pose(partialTick);
		if (pose == null) pose = com.toast.aurapoints.client.DevSkateClient.pose(partialTick);
		if (pose == null) pose = com.toast.aurapoints.client.DevFateClient.pose(partialTick);
		if (pose == null) pose = com.toast.aurapoints.client.DevSandClient.pose(partialTick);
		if (pose == null) pose = com.toast.aurapoints.client.DevSporeClient.pose(partialTick);
		if (pose == null) pose = com.toast.aurapoints.client.DevSpiritClient.pose();
		if (pose == null) pose = com.toast.aurapoints.client.DevGravityClient.pose();
		if (pose == null) pose = com.toast.aurapoints.client.SpiritView.pose(partialTick);
		if (pose == null) pose = com.toast.aurapoints.client.GravityReentry.pose(partialTick);
		if (pose == null) pose = com.toast.aurapoints.client.GravityMove.pose(partialTick);
		if (pose == null) {
			// on ice skates, steps of the ground come in softly (5.97.0); Root Network takes you down into it, the Wild Hunt up into the saddle
			float step = com.toast.aurapoints.client.Skating.cameraStep(entity, partialTick) + com.toast.aurapoints.client.SporeFx.cameraStep(entity, partialTick)
					+ com.toast.aurapoints.client.SpiritHunt.cameraStep(entity, partialTick);
			if (step != 0) setPosition(getPosition().x, getPosition().y + step, getPosition().z);
			return;
		}
		setPosition(pose[0], pose[1], pose[2]);
		setRotation((float) pose[3], (float) pose[4]);
		// your own body is drawn only while the camera is away from your eyes (or it fills the screen on the way home)
		net.minecraft.world.phys.Vec3 eye = entity.getEyePosition(partialTick);
		this.detached = eye.distanceToSqr(pose[0], pose[1], pose[2]) > 1.5 * 1.5;
	}
}
