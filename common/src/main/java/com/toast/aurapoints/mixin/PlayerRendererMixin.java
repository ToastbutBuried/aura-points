package com.toast.aurapoints.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.toast.aurapoints.client.AuraNametag;
import com.toast.aurapoints.client.SkateLayer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** CLIENT ONLY. Whenever a player's name tag is drawn, their aura line goes above it (client/AuraNametag). Skaters wear skates (client/SkateLayer). */
@Mixin(PlayerRenderer.class)
public abstract class PlayerRendererMixin extends LivingEntityRenderer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

	private PlayerRendererMixin(EntityRendererProvider.Context context, PlayerModel<AbstractClientPlayer> model, float shadow) {
		super(context, model, shadow);
	}

	@Inject(method = "<init>", at = @At("TAIL"))
	private void aurapoints$skates(EntityRendererProvider.Context context, boolean slim, CallbackInfo ci) {
		addLayer(new SkateLayer(this));
	}

	/** A body of light (Incandescent's Ultimate) is as bright in the dark. */
	@org.spongepowered.asm.mixin.injection.ModifyVariable(method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At("HEAD"), argsOnly = true)
	private int aurapoints$bright(int light, AbstractClientPlayer player) {
		return com.toast.aurapoints.client.WhiteFire.isLight(player) ? net.minecraft.client.renderer.LightTexture.FULL_BRIGHT : light;
	}

	@org.spongepowered.asm.mixin.injection.ModifyVariable(method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At("HEAD"), argsOnly = true)
	private MultiBufferSource aurapoints$unshaded(MultiBufferSource buffers, AbstractClientPlayer player) {
		return com.toast.aurapoints.client.WhiteFire.isLight(player) ? com.toast.aurapoints.client.Unshaded.of(buffers) : buffers;
	}

	@org.spongepowered.asm.mixin.injection.ModifyVariable(method = "renderHand", at = @At("HEAD"), argsOnly = true)
	private MultiBufferSource aurapoints$unshadedHand(MultiBufferSource buffers, PoseStack pose, MultiBufferSource same, int light, AbstractClientPlayer player) {
		return com.toast.aurapoints.client.WhiteFire.isLight(player) ? com.toast.aurapoints.client.Unshaded.of(buffers) : buffers;
	}

	@org.spongepowered.asm.mixin.injection.ModifyVariable(method = "renderHand", at = @At("HEAD"), argsOnly = true)
	private int aurapoints$brightHand(int light, PoseStack pose, MultiBufferSource buffers, int same, AbstractClientPlayer player) {
		return com.toast.aurapoints.client.WhiteFire.isLight(player) ? net.minecraft.client.renderer.LightTexture.FULL_BRIGHT : light;
	}

	@Inject(method = "renderNameTag(Lnet/minecraft/client/player/AbstractClientPlayer;Lnet/minecraft/network/chat/Component;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IF)V",
			at = @At("HEAD"))
	private void aurapoints$auraLine(AbstractClientPlayer player, Component name, PoseStack pose, MultiBufferSource buffers, int light,
									 float partialTick, CallbackInfo ci) {
		AuraNametag.render(player, pose, buffers, light, partialTick);
	}
}
