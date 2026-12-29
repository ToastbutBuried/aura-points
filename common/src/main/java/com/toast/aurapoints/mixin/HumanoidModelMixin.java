package com.toast.aurapoints.mixin;

import com.toast.aurapoints.client.RedstoneFx;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** CLIENT ONLY. On Redstone's stilts the legs step slowly and stay nearly straight, in line with the stilts under them. */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin {

	@Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
	private void aurapoints$stiltWalk(LivingEntity entity, float swing, float amount, float age, float yaw, float pitch, CallbackInfo ci) {
		float on = RedstoneFx.stilts(entity);
		if (on <= 0) return;
		HumanoidModel<?> model = (HumanoidModel<?>) (Object) this;
		model.rightLeg.xRot = Mth.lerp(on, model.rightLeg.xRot, RedstoneFx.stiltAngle(swing, amount, true));
		model.leftLeg.xRot = Mth.lerp(on, model.leftLeg.xRot, RedstoneFx.stiltAngle(swing, amount, false));
	}
}
