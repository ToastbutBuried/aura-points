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

/** CLIENT ONLY. Whenever a player's name tag is drawn, their aura line goes above it (client/AuraNametag). Skaters wear skates (client/SkateLayer), the overgrown their crust (client/SporeLayer). */
@Mixin(PlayerRenderer.class)
public abstract class PlayerRendererMixin extends LivingEntityRenderer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

	private PlayerRendererMixin(EntityRendererProvider.Context context, PlayerModel<AbstractClientPlayer> model, float shadow) {
		super(context, model, shadow);
	}

	@Inject(method = "<init>", at = @At("TAIL"))
	private void aurapoints$skates(EntityRendererProvider.Context context, boolean slim, CallbackInfo ci) {
		addLayer(new SkateLayer(this));
		addLayer(new com.toast.aurapoints.client.SporeLayer(this));
		addLayer(new com.toast.aurapoints.client.RedstoneLayer(this));
		addLayer(new com.toast.aurapoints.client.TriggerThumb(this));
	}

	/** Root Network: down into the ground and out of it again (client/SporeFx). The Wild Hunt: up on the horse (client/SpiritHunt). */
	@Inject(method = "getRenderOffset(Lnet/minecraft/client/player/AbstractClientPlayer;F)Lnet/minecraft/world/phys/Vec3;", at = @At("RETURN"), cancellable = true)
	private void aurapoints$sunk(AbstractClientPlayer player, float partial, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<net.minecraft.world.phys.Vec3> cir) {
		double down = com.toast.aurapoints.client.SporeFx.sunk(player, partial) + com.toast.aurapoints.client.SpiritHunt.lift(player, partial);
		if (down != 0) cir.setReturnValue(cir.getReturnValue().add(0, down, 0));
	}

	/** Trigger's New Face: they turn thin for a moment, and what turns back is the other one (client/TriggerFaces). */
	@Inject(method = "scale(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;F)V", at = @At("TAIL"))
	private void aurapoints$newFace(AbstractClientPlayer player, PoseStack pose, float partialTick, CallbackInfo ci) {
		com.toast.aurapoints.client.TriggerFaces.squeeze(player, pose, partialTick);
	}

	/** Trigger's New Face: the name that goes with it, over the head only. */
	@org.spongepowered.asm.mixin.injection.ModifyVariable(method = "renderNameTag(Lnet/minecraft/client/player/AbstractClientPlayer;Lnet/minecraft/network/chat/Component;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IF)V",
			at = @At("HEAD"), argsOnly = true)
	private Component aurapoints$otherName(Component name, AbstractClientPlayer player) {
		return com.toast.aurapoints.client.TriggerFaces.name(player, name);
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
		return com.toast.aurapoints.client.WhiteFire.isLight(player) ? com.toast.aurapoints.client.Unshaded.of(buffers) : com.toast.aurapoints.client.SpiritView.hand(buffers);
	}

	@org.spongepowered.asm.mixin.injection.ModifyVariable(method = "renderHand", at = @At("HEAD"), argsOnly = true)
	private int aurapoints$brightHand(int light, PoseStack pose, MultiBufferSource buffers, int same, AbstractClientPlayer player) {
		return com.toast.aurapoints.client.WhiteFire.isLight(player) ? net.minecraft.client.renderer.LightTexture.FULL_BRIGHT : light;
	}

	/** Redstone: the piston on the bare hand you see yourself (client/RedstoneLayer). */
	@Inject(method = "renderHand", at = @At("TAIL"))
	private void aurapoints$pistonHand(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, net.minecraft.client.model.geom.ModelPart arm,
									   net.minecraft.client.model.geom.ModelPart sleeve, CallbackInfo ci) {
		if (arm == getModel().rightArm) com.toast.aurapoints.client.RedstoneLayer.hand(pose, buffers, light, player, arm);
	}

	@Inject(method = "renderNameTag(Lnet/minecraft/client/player/AbstractClientPlayer;Lnet/minecraft/network/chat/Component;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IF)V",
			at = @At("HEAD"))
	private void aurapoints$auraLine(AbstractClientPlayer player, Component name, PoseStack pose, MultiBufferSource buffers, int light,
									 float partialTick, CallbackInfo ci) {
		AuraNametag.render(player, pose, buffers, light, partialTick);
	}
}
