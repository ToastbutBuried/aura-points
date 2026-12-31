package com.toast.aurapoints.classes.client;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.client.kits.ClassHud;
import com.toast.aurapoints.classes.client.moves.MovesAnimation;
import com.toast.aurapoints.classes.client.moves.MovesHud;
import com.mojang.blaze3d.platform.InputConstants;
import dev.kosmx.playerAnim.minecraftApi.PlayerAnimationFactory;
import net.minecraft.client.KeyMapping;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** CLIENT ONLY. Keys, HUD layers and the animation layer. */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class ClassesClient {
	private ClassesClient() {
	}

	/** Pick up, put down, catch. G is Toast's zoom, so H. */
	public static final KeyMapping GRAB = new KeyMapping("key.aurapoints.grab", InputConstants.KEY_H, "key.categories.aurapoints");

	@SubscribeEvent
	public static void keys(RegisterKeyMappingsEvent event) {
		event.register(GRAB);
	}

	@SubscribeEvent
	public static void setup(FMLClientSetupEvent event) {
		// over Aura Points' layers (100-1000), or its little idle moves would drop the arms of somebody who carries;
		// while they cast, the layer leaves the upper body to the cast by itself
		PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(ClassesAddon.id("moves"), 1100, MovesAnimation::new);
	}

	@SubscribeEvent
	public static void layers(RegisterGuiLayersEvent event) {
		event.registerAbove(VanillaGuiLayers.CROSSHAIR, ClassesAddon.id("moves"), MovesHud::render);
		event.registerAbove(ClassesAddon.id("moves"), ClassesAddon.id("class"), ClassHud::render);
	}
}
