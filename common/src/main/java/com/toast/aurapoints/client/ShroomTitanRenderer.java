package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.geo.ShroomTitan;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/** CLIENT ONLY. Spore's Shroom Titan, turned by its own yaw; it sinks away instead of tipping over, and wears no name. */
public class ShroomTitanRenderer extends GeoEntityRenderer<ShroomTitan> {

	public ShroomTitanRenderer(EntityRendererProvider.Context context) {
		super(context, new DefaultedEntityGeoModel<>(ResourceLocation.fromNamespaceAndPath("aurapoints", "shroom_titan")));
		shadowRadius = 1.4f;
		// the eyes: shroom_titan_glowmask.png
		addRenderLayer(new AutoGlowingGeoLayer<>(this));
	}

	/** The model faces -Z. */
	@Override
	protected void applyRotations(ShroomTitan titan, PoseStack pose, float age, float yaw, float partial, float scale) {
		pose.mulPose(Axis.YP.rotationDegrees(180f - Mth.rotLerp(partial, titan.yRotO, titan.getYRot())));
	}

	@Override
	public boolean shouldShowName(ShroomTitan titan) {
		return false;
	}
}
