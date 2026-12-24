package com.toast.aurapoints.geo;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

/**
 * CLIENT ONLY. An {@link AuraGeoRenderer} whose model turns with its entity. GeckoLib hands every entity that is not a
 * LivingEntity a yaw of 0, so the plain one always faces the same way.
 */
public class TurningGeoRenderer<T extends AuraGeoEntity> extends AuraGeoRenderer<T> {

	public TurningGeoRenderer(EntityRendererProvider.Context context, String name, boolean glow) {
		super(context, name, glow);
	}

	@Override
	protected void applyRotations(T entity, PoseStack pose, float age, float yaw, float partialTick, float nativeScale) {
		// the models face -Z, and preRender turns them by another 180
		pose.mulPose(Axis.YP.rotationDegrees(-entity.facing(partialTick)));
	}
}
