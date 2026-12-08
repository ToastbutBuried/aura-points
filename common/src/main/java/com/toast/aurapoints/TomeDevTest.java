package com.toast.aurapoints;

import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.config.AuraBalance;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * DEV ONLY (aurapoints.devtest): /auradev tomedump writes tome-dump.txt in the run folder - every Balance Tome page,
 * its groups (with the title the tome shows) and their keys, so the grouping can be read and diffed without clicking.
 */
final class TomeDevTest {

	private TomeDevTest() {
	}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("tomepage")
				.then(Commands.argument("page", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(ctx -> {
					com.toast.aurapoints.editor.BalanceEditor.devOpen(ctx.getSource().getPlayerOrException(),
							com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "page"));
					return 1;
				}))));
		// /auradev bookdump aura,rifts: the Aura Book pages' items and tooltips into book-dump.txt
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("bookdump")
				.then(Commands.argument("pages", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(ctx -> {
					var player = ctx.getSource().getPlayerOrException();
					StringBuilder out = new StringBuilder();
					for (String page : com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "pages").split(",")) {
						out.append(com.toast.aurapoints.menu.AuraBook.devDump(player, page.trim()));
					}
					player.closeContainer();
					try {
						Files.writeString(Path.of("book-dump.txt"), out.toString(), StandardCharsets.UTF_8);
					} catch (Exception ex) {
						AuraPoints.LOGGER.error("bookdump", ex);
					}
					AuraPoints.LOGGER.info("[tometest] book dump written");
					return 1;
				}))));
		// /auradev tometour main,fire,chains: each page in turn, 3 s apart (client screenshots of several pages in one run)
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("tometour")
				.then(Commands.argument("pages", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(ctx -> {
					var player = ctx.getSource().getPlayerOrException();
					var server = ctx.getSource().getServer();
					String[] pages = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "pages").split(",");
					Thread t = new Thread(() -> {
						for (String page : pages) {
							String spec = page.trim();
							server.execute(() -> {
								if (spec.equals("openhud")) {
									// what the Aura Book's "HUD & client options" button does
									player.closeContainer();
									com.toast.aurapoints.network.NetworkHandler.sendFx(player, com.toast.aurapoints.network.FxPacket.OPEN_HUD, 0, "");
								} else if (spec.startsWith("opt:")) {
									// what a client option button on the Settings page does (5.79.4): the client switches it and answers
									com.toast.aurapoints.network.NetworkHandler.sendFx(player, com.toast.aurapoints.network.FxPacket.CLIENT_OPTS, 1, spec.substring(4));
								} else if (spec.startsWith("run:")) {
									// a command as the player between pages (switch aura or branch mid-tour)
									server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), spec.substring(4).replace('+', ' '));
								} else if (spec.startsWith("book:")) com.toast.aurapoints.menu.AuraBook.devOpen(player, spec.substring(5));
								else com.toast.aurapoints.editor.BalanceEditor.devOpen(player, spec);
							});
							AuraPoints.LOGGER.info("[tometest] page {}", page.trim());
							try {
								Thread.sleep(3000);
							} catch (InterruptedException e) {
								return;
							}
						}
					}, "tome-tour");
					t.setDaemon(true);
					t.start();
					return 1;
				}))));
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("tomedump").executes(ctx -> {
			Map<String, Map<String, StringBuilder>> pages = new LinkedHashMap<>();
			for (AuraBalance.Entry e : AuraBalance.entries()) {
				pages.computeIfAbsent(e.page(), k -> new LinkedHashMap<>())
						.computeIfAbsent(e.group(), k -> new StringBuilder()).append(' ').append(e.key());
			}
			StringBuilder out = new StringBuilder();
			for (String section : AuraBalance.sections()) {
				Map<String, StringBuilder> groups = pages.get(section);
				if (groups == null) continue;
				out.append("== ").append(section).append(" (").append(groups.size()).append(" groups)\n");
				for (var g : groups.entrySet()) {
					out.append("  [").append(g.getKey()).append("] ").append(AuraBalance.groupTitle(g.getKey())).append(":").append(g.getValue()).append('\n');
				}
			}
			try {
				Files.writeString(Path.of("tome-dump.txt"), out.toString(), StandardCharsets.UTF_8);
			} catch (Exception ex) {
				AuraPoints.LOGGER.error("tomedump", ex);
			}
			AuraPoints.LOGGER.info("[tometest] dump written: {} pages", pages.size());
			return 1;
		})));
	}
}
