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
 * Spirit's Wild Hunt is nearly three times as fast as walking: a wide view would become a fisheye, so it only opens a little.
 */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {

	private static final double FOV_SHARE = 0.3;
	/** The horse's speed (ability/Spirit.gallop), and the walking speed the FOV sees instead: a tenth wider. */
	private static final net.minecraft.resources.ResourceLocation HUNT = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("aurapoints", "spirit_hunt");
	private static final double HUNT_SEEN = 1.2;

	/** The Incandescent's Ultimate: a body of white light instead of their skin, cape and elytra (client/WhiteFire). */
	@org.spongepowered.asm.mixin.injection.Inject(method = "getSkin", at = @At("HEAD"), cancellable = true)
	private void aurapoints$light(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<net.minecraft.client.resources.PlayerSkin> ci) {
		var skin = com.toast.aurapoints.client.WhiteFire.skin((AbstractClientPlayer) (Object) this);
		// Trigger's New Face: somebody else's
		if (skin == null) skin = com.toast.aurapoints.client.TriggerFaces.skin((AbstractClientPlayer) (Object) this);
		if (skin != null) ci.setReturnValue(skin);
	}

	@WrapOperation(method = "getFieldOfViewModifier",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/AbstractClientPlayer;getAttributeValue(Lnet/minecraft/core/Holder;)D"))
	private double aurapoints$softTimeFov(AbstractClientPlayer self, Holder<Attribute> attribute, Operation<Double> original) {
		double value = original.call(self, attribute);
		if (attribute != Attributes.MOVEMENT_SPEED) return value;
		AttributeInstance speed = self.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null && speed.hasModifier(HUNT)) return self.getAbilities().getWalkingSpeed() * HUNT_SEEN;
		AttributeModifier slow = speed == null ? null : speed.getModifier(TimeScale.ID);
		if (slow == null || slow.amount() >= 0 || slow.amount() <= -1) return value;
		// ADD_MULTIPLIED_TOTAL: value = rest * (1 + amount); keep only FOV_SHARE of that factor
		double factor = 1 + slow.amount();
		return value / factor * (1 + slow.amount() * FOV_SHARE);
	}
}
