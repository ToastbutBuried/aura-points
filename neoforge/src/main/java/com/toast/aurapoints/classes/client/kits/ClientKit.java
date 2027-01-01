package com.toast.aurapoints.classes.client.kits;

import com.toast.aurapoints.classes.client.ClientNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

import javax.annotation.Nullable;

/**
 * CLIENT ONLY. The own player's class: turns keys into actions at once and tells the server. Looks of OTHER players come by the
 * kit's own packets (Net.onClient in a static block; every kit class is loaded at startup).
 */
abstract class ClientKit {
	/** Forget everything: another class, another world, death. */
	void clear() {
	}

	void tick(LocalPlayer p) {
	}

	/** A click, before the bare hands see it. Take it with {@code event.setCanceled(true); event.setSwingHand(false)}. */
	void click(LocalPlayer p, InputEvent.InteractionKeyMappingTriggered event) {
	}

	void movement(LocalPlayer p, MovementInputUpdateEvent event) {
	}

	/** One short line under the bar: what a key would do right now. Null = nothing. */
	@Nullable
	Component hint(LocalPlayer p) {
		return null;
	}

	/** Anything of its own on the screen (markers, a ring). The bar and the hint are drawn by {@link ClassHud}. */
	void hud(GuiGraphics g, LocalPlayer p, float partial) {
	}

	static void send(String action) {
		send(action, new CompoundTag());
	}

	static void send(String action, CompoundTag t) {
		t.putString("a", action);
		ClientNet.send("cls", t);
	}
}
