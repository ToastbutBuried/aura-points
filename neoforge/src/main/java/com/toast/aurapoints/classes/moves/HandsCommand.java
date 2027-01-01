package com.toast.aurapoints.classes.moves;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.core.Store;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** /hands: the moves in short, and the two switches every player has for themselves. */
@EventBusSubscriber(modid = ClassesAddon.ID)
public final class HandsCommand {
	private HandsCommand() {
	}

	@SubscribeEvent
	public static void register(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("hands").requires(s -> ClassesAddon.handsAnywhere())
				.executes(c -> list(c.getSource()))
				.then(Commands.literal("on").executes(c -> hands(c.getSource().getPlayerOrException(), true)))
				.then(Commands.literal("off").executes(c -> hands(c.getSource().getPlayerOrException(), false)))
				.then(Commands.literal("grabme")
						.then(Commands.literal("on").executes(c -> grabMe(c.getSource().getPlayerOrException(), true)))
						.then(Commands.literal("off").executes(c -> grabMe(c.getSource().getPlayerOrException(), false)))));
	}

	private static MutableComponent line(String key, String what) {
		return Component.literal(key).withStyle(ChatFormatting.GOLD).append(Component.literal("  " + what).withStyle(ChatFormatting.GRAY));
	}

	private static int list(CommandSourceStack src) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer p = src.getPlayerOrException();
		if (!Net.has(p)) p.sendSystemMessage(Component.literal("You need Aura Points 6.5.0 or newer for the moves. Without it, others can still pick you up.").withStyle(ChatFormatting.YELLOW));
		p.sendSystemMessage(Component.literal("Bare hands (nothing in your main hand)").withStyle(ChatFormatting.WHITE));
		p.sendSystemMessage(line("Left click", "jab, cross, heavy kick"));
		p.sendSystemMessage(line("Sprint + left click", "flying kick"));
		p.sendSystemMessage(line("Falling + left click", "axe kick"));
		p.sendSystemMessage(line("Hold right click", "guard, both hands empty. Just before a hit = parry"));
		p.sendSystemMessage(Component.empty().append(Component.keybind("key.aurapoints.grab").withStyle(ChatFormatting.GOLD)).append(Component.literal("  pick up a mob or a friend. Left click throws").withStyle(ChatFormatting.GRAY)));
		p.sendSystemMessage(line("/hands " + (Fighter.on(p) ? "off" : "on"), "your moves are " + (Fighter.on(p) ? "on" : "off")));
		p.sendSystemMessage(line("/hands grabme " + (Fighter.grabMe(p) ? "off" : "on"), Fighter.grabMe(p) ? "others can pick you up" : "nobody can pick you up"));
		return 1;
	}

	private static int hands(ServerPlayer p, boolean on) {
		if (!on) MovesApi.impl.release(p);
		Moves.guard(p, false);
		Store.of(p).putBoolean("handsOff", !on);
		Moves.me(p);
		p.sendSystemMessage(Component.literal(on ? "Your bare hand moves are on." : "Your bare hand moves are off. Clicks are normal again."));
		return 1;
	}

	private static int grabMe(ServerPlayer p, boolean on) {
		Store.of(p).putBoolean("noGrab", !on);
		if (!on) Carry.free(p);
		p.sendSystemMessage(Component.literal(on ? "Others can pick you up." : "Nobody can pick you up now, unless you are down in a heist."));
		return 1;
	}
}
