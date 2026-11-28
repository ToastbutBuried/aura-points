package com.toast.aurapoints.mixin;

import net.minecraft.client.renderer.item.ClampedItemPropertyFunction;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** CLIENT ONLY. Vanilla's per-item model property registration (private in vanilla), for both loaders. */
@Mixin(ItemProperties.class)
public interface ItemPropertiesInvoker {
	@Invoker("register")
	static void aurapoints$register(Item item, ResourceLocation id, ClampedItemPropertyFunction function) {
		throw new AssertionError();
	}
}
