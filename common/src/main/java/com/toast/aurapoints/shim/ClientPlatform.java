package com.toast.aurapoints.shim;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;


/** Client-only loader services. Never touch on a server. */
public interface ClientPlatform {
	static ClientPlatform get() {
		ClientPlatform p = Holder.instance;
		if (p == null) throw new IllegalStateException("Aura Points: no ClientPlatform set (the loader entry point sets it first)");
		return p;
	}

	/** Called once, first thing, by the loader entry point. */
	static void set(ClientPlatform platform) {
		Holder.instance = platform;
	}

	final class Holder {
		private Holder() {
		}

		private static volatile ClientPlatform instance;
	}

	boolean isNameplateInRenderDistance(Entity entity, double squareDistance);

	/** The id an extra (non block/item) model is loaded and looked up under. */
	ModelResourceLocation standaloneModel(ResourceLocation id);

	void renderModel(ModelBlockRenderer renderer, PoseStack.Pose pose, VertexConsumer consumer, BlockState state, BakedModel model,
			float red, float green, float blue, int light, int overlay, RenderType renderType);

	/** A key that only works (and only conflicts) in game, not in screens. */
	KeyMapping inGameKey(String name, InputConstants.Type type, int key, String category);

	/**
	 * Is this (in-game) key held right now? NeoForge: the mapping itself (key contexts let it share a button).
	 * Plain Minecraft lets only one mapping per button react, so the loader may look at the button instead.
	 */
	default boolean isKeyDown(KeyMapping key) {
		return key.isDown();
	}

	/** Would these two keys clash if bound to the same button? */
	boolean keysConflict(KeyMapping a, KeyMapping b);

	/** The mod list's config button for the client settings (NeoForge's own screen; Fabric: Mod Menu, if installed). */
	void registerConfigScreen();

	/** The mod's full client settings screen (NeoForge's config screen, our own on Fabric), back to {@code parent} when done. */
	net.minecraft.client.gui.screens.Screen configScreen(net.minecraft.client.gui.screens.Screen parent);
}
