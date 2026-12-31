package com.toast.aurapoints.classes.kits;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.toast.aurapoints.classes.ClassesAddon;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** /class for everybody; /classdev ... only on dev servers (system property aurapoints.devtest). */
@EventBusSubscriber(modid = ClassesAddon.ID)
final class ClassCommand {
	private ClassCommand() {
	}

	@SubscribeEvent
	public static void register(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("class").requires(s -> ClassesAddon.on()).executes(c -> {
			ClassMenu.open(c.getSource().getPlayerOrException());
			return 1;
		}));
		if (!Boolean.getBoolean("aurapoints.devtest")) return;
		event.getDispatcher().register(Commands.literal("classdev").requires(s -> s.hasPermission(2))
				// /classdev set <player> <class|none> <level>
				.then(Commands.literal("set").then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("class", StringArgumentType.word()).then(Commands.argument("level", IntegerArgumentType.integer(1, 3)).executes(c -> {
					ServerPlayer p = EntityArgument.getPlayer(c, "player");
					PlayerClass k = PlayerClass.of(StringArgumentType.getString(c, "class"));
					if (k != null) Classes.setLevel(p, k, IntegerArgumentType.getInteger(c, "level"));
					Classes.pick(p, k);
					return 1;
				})))))
				// /classdev do <player> <action>: as if the client had sent it
				.then(Commands.literal("do").then(Commands.argument("player", EntityArgument.player()).then(Commands.argument("action", StringArgumentType.greedyString()).executes(c -> {
					ClassKit k = Classes.kit(EntityArgument.getPlayer(c, "player"));
					if (k == null) {
						c.getSource().sendFailure(Component.literal("no class running"));
						return 0;
					}
					k.perform(StringArgumentType.getString(c, "action"));
					return 1;
				}))))
				.then(Commands.literal("state").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
					ServerPlayer p = EntityArgument.getPlayer(c, "player");
					ClassKit k = Classes.kit(p);
					c.getSource().sendSuccess(() -> Component.literal(p.getScoreboardName() + ": " + Classes.of(p) + " level " + Classes.level(p) + ", " + (k == null ? "resting" : "bar " + k.resource() + ", " + k.state())), false);
					return 1;
				}))));
	}
}
