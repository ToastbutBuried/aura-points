package com.toast.aurapoints.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.toast.aurapoints.ability.TimeScale;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Ticket #29 (5.84.7): being slowed by time (a Time Skip, a Chrono Bolt) pulled the FOV in hard, because vanilla zooms by
 * movement speed. The FOV now only sees {@link #FOV_SHARE} of the time slow; other slows and boosts zoom as usual.
 */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {

	private static final double FOV_SHARE = 0.3;

	@WrapOperation(method = "getFieldOfViewModifier",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/AbstractClientPlayer;getAttributeValue(Lnet/minecraft/core/Holder;)D"))
	private double aurapoints$softTimeFov(AbstractClientPlayer self, Holder<Attribute> attribute, Operation<Double> original) {
		double value = original.call(self, attribute);
		if (attribute != Attributes.MOVEMENT_SPEED) return value;
		AttributeInstance speed = self.getAttribute(Attributes.MOVEMENT_SPEED);
		AttributeModifier slow = speed == null ? null : speed.getModifier(TimeScale.ID);
		if (slow == null || slow.amount() >= 0 || slow.amount() <= -1) return value;
		// ADD_MULTIPLIED_TOTAL: value = rest * (1 + amount); keep only FOV_SHARE of that factor
		double factor = 1 + slow.amount();
		return value / factor * (1 + slow.amount() * FOV_SHARE);
	}
}
