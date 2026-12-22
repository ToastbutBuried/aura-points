package com.toast.aurapoints.neoforge;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.toast.aurapoints.shim.ClientPlatform;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

import java.util.HashSet;
import java.util.Set;

final class NeoClientPlatform implements ClientPlatform {
	private final ModContainer container;

	NeoClientPlatform(ModContainer container) {
		this.container = container;
	}

	@Override
	public boolean isNameplateInRenderDistance(Entity entity, double squareDistance) {
		return ClientHooks.isNameplateInRenderDistance(entity, squareDistance);
	}

	@Override
	public ModelResourceLocation standaloneModel(ResourceLocation id) {
		return ModelResourceLocation.standalone(id);
	}

	@Override
	public void renderModel(ModelBlockRenderer renderer, PoseStack.Pose pose, VertexConsumer consumer, BlockState state, BakedModel model,
			float red, float green, float blue, int light, int overlay, RenderType renderType) {
		renderer.renderModel(pose, consumer, state, model, red, green, blue, light, overlay, ModelData.EMPTY, renderType);
	}

	@Override
	public KeyMapping inGameKey(String name, InputConstants.Type type, int key, String category) {
		return new KeyMapping(name, KeyConflictContext.IN_GAME, type, key, category);
	}

	/** Keys held through {@link #takenWhileMoving}: they stay down until the button itself comes up, whatever happens to the modifier. */
	private final Set<KeyMapping> held = new HashSet<>();

	/**
	 * With Alt held, NeoForge gives X only to mappings on exactly Alt + X; one on plain X gets nothing. Someone who sneaks
	 * with Alt then lost every sneak cast on a key another mod uses with Alt (Sophisticated Backpacks: Alt + X, Alt + Z).
	 */
	@Override
	public boolean isKeyDown(KeyMapping key) {
		if (key.isUnbound() || !buttonDown(key.getKey())) {
			held.remove(key);
			return key.isDown();
		}
		if (key.isDown() || held.contains(key)) return true;
		return takenWhileMoving(key) && held.add(key);
	}

	/** Another mod's modifier combo took this button, but the modifier is only down because it is the sneak or sprint key. */
	private static boolean takenWhileMoving(KeyMapping key) {
		if (key.getKeyModifier() != KeyModifier.NONE || !key.isConflictContextAndModifierActive()) return false;
		Options options = Minecraft.getInstance().options;
		boolean taken = false;
		for (KeyMapping other : options.keyMappings) {
			KeyModifier modifier = other.getKeyModifier();
			if (modifier == KeyModifier.NONE || !other.isActiveAndMatches(key.getKey())) continue;
			// two of our own keys on one button (X and Alt + X): the combo is meant
			if (other.getCategory().equals(key.getCategory())) return false;
			if (modifier.matches(options.keyShift.getKey()) || modifier.matches(options.keySprint.getKey())) taken = true;
		}
		return taken;
	}

	private static boolean buttonDown(InputConstants.Key button) {
		long window = Minecraft.getInstance().getWindow().getWindow();
		return switch (button.getType()) {
			case KEYSYM -> InputConstants.isKeyDown(window, button.getValue());
			case MOUSE -> GLFW.glfwGetMouseButton(window, button.getValue()) == GLFW.GLFW_PRESS;
			default -> false;
		};
	}

	@Override
	public boolean keysConflict(KeyMapping a, KeyMapping b) {
		return a.getKeyConflictContext().conflicts(b.getKeyConflictContext());
	}

	@Override
	public void registerConfigScreen() {
		container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> configScreen(parent));
	}

	@Override
	public net.minecraft.client.gui.screens.Screen configScreen(net.minecraft.client.gui.screens.Screen parent) {
		// rows with their own menu: a button that opens it, or hidden (ConfigPickers, 5.85.2)
		return new ConfigurationScreen(container, parent, (ctx, key, original) -> {
			if (com.toast.aurapoints.client.ConfigPickers.hidden(key)) return null;
			if (com.toast.aurapoints.client.ConfigPickers.picker(key))
				return new net.neoforged.neoforge.client.gui.ConfigurationScreen.ConfigurationSectionScreen.Element(
						com.toast.aurapoints.client.ConfigPickers.name(key), com.toast.aurapoints.client.ConfigPickers.tooltip(key),
						com.toast.aurapoints.client.ConfigPickers.button(key, net.minecraft.client.gui.components.Button.DEFAULT_WIDTH), false);
			return original;
		});
	}
}
