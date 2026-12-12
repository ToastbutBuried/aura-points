package com.toast.aurapoints.menu;

import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.AuraCommand;
import com.toast.aurapoints.AuraCurrency;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Aura Book: a chest menu over the player commands (like the Balance Tome, everything runs on the
 * server, so no client code). The book holds no data: it always shows whoever opens it. Buttons run the
 * same /aura commands a player could type, so permissions (CommandRules) and messages stay identical.
 */
public final class AuraBook {

	private AuraBook() {
	}

	/** The book or /aura menu: the tutorial prompt first if it is still on offer, else the main menu. */
	public static void open(ServerPlayer player) {
		AuraPlayerData data = data(player);
		if (Tutorial.wantsPrompt(player, data)) open(player, new PromptPage());
		else open(player, new MainPage());
	}

	/** DEV ONLY (/auradev tometour book:...): main, aura, branches, rifts, world, combos, earn, settings, news, newsmine. */
	public static void devOpen(ServerPlayer player, String page) {
		Page p = switch (page) {
			case "aura" -> new AuraPage();
			case "branches" -> new BranchPage();
			case "rifts" -> new RiftsPage();
			case "world" -> new WorldPage();
			case "combos" -> new CombosPage();
			case "earn" -> new EarnPage();
			case "settings" -> new SettingsPage();
			case "news" -> new NewsPage();
			case "newsmine" -> {
				NewsPage n = new NewsPage();
				n.mine = true;
				yield n;
			}
			default -> new MainPage();
		};
		open(player, p);
	}

	/** DEV ONLY (/auradev bookdump): every item of a page with its name and tooltip lines, as text. */
	public static String devDump(ServerPlayer player, String page) {
		devOpen(player, page);
		StringBuilder out = new StringBuilder("== book:" + page + "\n");
		if (!(player.containerMenu instanceof BookMenu menu)) return out.append("(not open)\n").toString();
		for (int i = 0; i < menu.box.getContainerSize(); i++) {
			ItemStack st = menu.box.getItem(i);
			if (st.isEmpty() || st.is(Items.BLACK_STAINED_GLASS_PANE)) continue;
			out.append(String.format("[%2d] %s%n", i, st.getHoverName().getString()));
			for (Component c : st.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()) out.append("       ").append(c.getString()).append('\n');
		}
		return out.toString();
	}

	static void openMain(ServerPlayer player) {
		open(player, new MainPage());
	}

	static void open(ServerPlayer player, Page page) {
		page.opened(player, data(player));
		if (com.toast.aurapoints.shim.Platform.get().isFakePlayer(player)) {
			// dev tests: a fake player's openMenu does nothing, so hand it the menu directly
			player.containerMenu = new BookMenu(0, player.getInventory(), page, player);
			return;
		}
		player.openMenu(new MenuProvider() {
			@Override
			public Component getDisplayName() {
				return page.title(player);
			}

			@Override
			public AbstractContainerMenu createMenu(int id, Inventory inv, Player p) {
				return new BookMenu(id, inv, page, player);
			}
		});
	}

	static AuraPlayerData data(ServerPlayer player) {
		return AuraState.get(player.getServer()).getOrCreate(player.getUUID());
	}

	/** Runs an /aura command as the player (no leading slash), exactly as if they typed it. */
	static void run(ServerPlayer player, String command) {
		player.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), command);
	}

	static void pageSound(ServerPlayer player) {
		player.playNotifySound(AuraSounds.BOOK_PAGE_TURN.value(), SoundSource.PLAYERS, 0.7f, 1.0f);
	}

	// ---------------------------------------------------------------
	// Menu + icons
	// ---------------------------------------------------------------

	private static final class BookMenu extends ChestMenu {
		private final Page page;
		private final SimpleContainer box;
		private final ServerPlayer viewer;

		BookMenu(int id, Inventory inv, Page page, ServerPlayer viewer) {
			this(id, inv, page, viewer, new SimpleContainer(page.rows() * 9));
		}

		private BookMenu(int id, Inventory inv, Page page, ServerPlayer viewer, SimpleContainer box) {
			super(page.rows() == 3 ? MenuType.GENERIC_9x3 : MenuType.GENERIC_9x6, id, inv, box, page.rows());
			this.page = page;
			this.box = box;
			this.viewer = viewer;
			fill();
		}

		private void fill() {
			ItemStack[] slots = new ItemStack[page.rows() * 9];
			java.util.Arrays.fill(slots, ItemStack.EMPTY);
			page.fill(viewer, data(viewer), slots);
			for (int i = 0; i < slots.length; i++) box.setItem(i, slots[i]);
		}

		/** Fills again and sends what changed (an answer that came in while the page is open). */
		void refresh() {
			fill();
			broadcastChanges();
		}

		@Override
		public void clicked(int slot, int button, ClickType type, Player player) {
			if (player == viewer && slot >= 0 && slot < page.rows() * 9 && type != ClickType.PICKUP_ALL && type != ClickType.QUICK_CRAFT
					&& !box.getItem(slot).isEmpty()) {
				page.click(viewer, data(viewer), slot);
			}
			if (viewer.containerMenu == this) {
				fill();
				setCarried(ItemStack.EMPTY);
				sendAllDataToRemote();
			}
		}

		@Override
		public ItemStack quickMoveStack(Player player, int index) {
			return ItemStack.EMPTY;
		}

		@Override
		public boolean stillValid(Player player) {
			return true;
		}

		@Override
		public void removed(Player player) {
			setCarried(ItemStack.EMPTY);
			super.removed(player);
		}
	}

	static ItemStack icon(Item item, Component name, List<Component> lore, boolean glint) {
		return icon(new ItemStack(item), name, lore, glint);
	}

	static ItemStack icon(ItemStack base, Component name, List<Component> lore, boolean glint) {
		ItemStack stack = base.copy();
		stack.set(DataComponents.CUSTOM_NAME, name.copy().withStyle(st -> st.withItalic(false)));
		List<Component> lines = new ArrayList<>();
		for (Component c : lore) lines.add(c.copy().withStyle(st -> st.withItalic(false)));
		stack.set(DataComponents.LORE, new ItemLore(lines));
		stack.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY.withTooltip(false));
		stack.set(DataComponents.HIDE_ADDITIONAL_TOOLTIP, net.minecraft.util.Unit.INSTANCE);
		if (glint) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		return stack;
	}

	static Component text(String s, ChatFormatting... style) {
		return Component.literal(s).withStyle(style);
	}

	/** Splits a long description into tooltip lines of about {@code width} characters. */
	static List<Component> wrap(String s, int width, ChatFormatting color) {
		List<Component> out = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : s.split(" ")) {
			if (line.length() > 0 && line.length() + word.length() + 1 > width) {
				out.add(text(line.toString(), color));
				line.setLength(0);
			}
			if (line.length() > 0) line.append(' ');
			line.append(word);
		}
		if (line.length() > 0) out.add(text(line.toString(), color));
		return out;
	}

	/** The aura's own icon (5.70: the drawn element icons of the Balance Tome: a flame, a drop, a snowflake...). */
	static ItemStack auraStack(AuraType aura) {
		return aura == null ? new ItemStack(Items.ENDER_EYE) : com.toast.aurapoints.item.Icons.tome(aura.id());
	}

	static Item auraIcon(AuraType aura) {
		if (aura == null) return Items.ENDER_EYE;
		return switch (aura) {
			case SHADOW -> Items.ECHO_SHARD;
			case WATER -> Items.HEART_OF_THE_SEA;
			case FIRE -> Items.BLAZE_POWDER;
			case WIND -> Items.FEATHER;
			case FROST -> Items.BLUE_ICE;
			case VERDANT -> Items.OAK_SAPLING;
			case THUNDER -> Items.LIGHTNING_ROD;
			case RESONANCE -> Items.SCULK_SENSOR;
			case EARTH -> Items.MOSSY_COBBLESTONE;
			case LIGHT -> Items.GLOWSTONE_DUST;
			case BLOOD -> Items.REDSTONE;
			case MAGE -> Items.AMETHYST_SHARD;
		};
	}

	static Component auraName(AuraType aura) {
		return Component.literal(aura.displayName + " Aura").withStyle(aura.color, ChatFormatting.BOLD);
	}

	static final int BACK = 45, CLOSE = 49;

	/** Bottom row of a 6-row page: glass, Back (unless main), Close. */
	static void bar(ItemStack[] slots, boolean back) {
		ItemStack pane = icon(Items.BLACK_STAINED_GLASS_PANE, Component.literal(" "), List.of(), false);
		for (int i = 45; i < 54; i++) slots[i] = pane;
		if (back) slots[BACK] = icon(Items.OAK_DOOR, text("Back", ChatFormatting.WHITE), List.of(), false);
		slots[CLOSE] = icon(Items.BARRIER, text("Close", ChatFormatting.RED), List.of(), false);
	}

	/** Handles Back/Close; true if the click was one of them. */
	static boolean barClick(ServerPlayer player, int slot) {
		if (slot == BACK) {
			pageSound(player);
			openMain(player);
			return true;
		}
		if (slot == CLOSE) {
			player.closeContainer();
			return true;
		}
		return slot > 44;
	}

	// ---------------------------------------------------------------
	// Pages
	// ---------------------------------------------------------------

	abstract static class Page {
		abstract Component title(ServerPlayer player);

		int rows() {
			return 6;
		}

		/** Called once when the page opens (the tutorial counts page visits). */
		void opened(ServerPlayer player, AuraPlayerData data) {
		}

		abstract void fill(ServerPlayer player, AuraPlayerData data, ItemStack[] slots);

		abstract void click(ServerPlayer player, AuraPlayerData data, int slot);
	}

	/** "Tutorial?" with Yes / No / Don't show again, nothing else. */
	static final class PromptPage extends Page {
		static final int YES = 11, NO = 13, NEVER = 15;

		@Override
		Component title(ServerPlayer player) {
			return Component.literal(Tutorial.started(data(player)) ? "Continue the tutorial?" : "Tutorial?");
		}

		@Override
		int rows() {
			return 3;
		}

		@Override
		void fill(ServerPlayer player, AuraPlayerData data, ItemStack[] slots) {
			boolean resume = Tutorial.started(data);
			slots[YES] = icon(Items.LIME_DYE, text(resume ? "Yes, continue" : "Yes", ChatFormatting.GREEN, ChatFormatting.BOLD), List.of(
					text(resume ? "Pick up where you left off." : "A short walk through your aura,", ChatFormatting.GRAY),
					text(resume ? "" : "the Aura Book and how to get stronger.", ChatFormatting.GRAY)), true);
			slots[NO] = icon(Items.GRAY_DYE, text("No", ChatFormatting.YELLOW), List.of(
					text("Not now. The book asks again", ChatFormatting.GRAY),
					text("next time you open it.", ChatFormatting.GRAY)), false);
			slots[NEVER] = icon(Items.BARRIER, text("Don't show again", ChatFormatting.RED), List.of(
					text("The book stops asking.", ChatFormatting.GRAY),
					text("You can still start it from the menu.", ChatFormatting.DARK_GRAY)), false);
		}

		@Override
		void click(ServerPlayer player, AuraPlayerData data, int slot) {
			switch (slot) {
				case YES -> {
					pageSound(player);
					Tutorial.start(player, data);
					openMain(player);
				}
				case NO -> {
					pageSound(player);
					openMain(player);
				}
				case NEVER -> {
					pageSound(player);
					Tutorial.dismiss(player, data);
					openMain(player);
				}
				default -> {
				}
			}
		}
	}

	static final class MainPage extends Page {
		static final int HEADER = 4, AURA = 20, ROLL = 21, SKILLS = 22, COSMETICS = 23, WEEKLY = 24, TRIAL = 25, SETTINGS = 30, EARN = 31, TUTORIAL = 32, ARENA = 29, REACTIONS = 33, NEWS = 34, TRAINER = 35,
				RIFTS = 39, WORLD = 40, COMBOS = 41;

		@Override
		Component title(ServerPlayer player) {
			return Component.literal("Aura Book");
		}

		@Override
		void fill(ServerPlayer player, AuraPlayerData data, ItemStack[] slots) {
			int balance = AuraCurrency.get(player);
			List<Component> head = new ArrayList<>();
			head.add(text("Aura: " + balance, ChatFormatting.LIGHT_PURPLE));
			head.add(text(EarnPage.questsLoaded() ? "Earn more: quests, mobs, weeklies, arena." : "Earn more: mobs, weeklies, arena.", ChatFormatting.GRAY));
			head.add(text("Click: ways to earn Aura", ChatFormatting.YELLOW));
			head.add(text("Every command still works: /aura", ChatFormatting.DARK_GRAY));
			slots[HEADER] = icon(Items.WRITTEN_BOOK, text(player.getGameProfile().getName() + "'s Aura", ChatFormatting.GOLD), head, false);

			if (data.aura == null) {
				slots[AURA] = icon(Items.ENDER_EYE, text("No aura yet", ChatFormatting.GRAY), List.of(
						text("Roll one first (next to this).", ChatFormatting.DARK_GRAY)), false);
			} else {
				List<Component> lore = new ArrayList<>(wrap(AuraCommand.role(data.aura), 36, ChatFormatting.GRAY));
				lore.add(text("Mastery " + data.mastery.getOrDefault(data.aura, 0) + " / 5"
						+ (data.awakened.contains(data.aura) ? "  ·  Awakened" : data.altarUnlocked.contains(data.aura) ? "  ·  Altar open: visit the arena" : ""), ChatFormatting.AQUA));
				lore.add(text("Click: abilities, buy actives", ChatFormatting.YELLOW));
				slots[AURA] = icon(auraStack(data.aura), auraName(data.aura), lore, data.awakened.contains(data.aura));
			}
			List<Component> rollLore = new ArrayList<>();
			if (data.freeRollUsed) {
				rollLore.addAll(wrap("Reroll: " + AuraConfig.REROLL_COST + " Aura, always an aura you never had.", 36, ChatFormatting.GRAY));
				rollLore.addAll(wrap("Switch back to one you had: " + AuraConfig.SWITCH_COST + " Aura.", 36, ChatFormatting.GRAY));
			} else {
				rollLore.add(text("Your first roll is free.", ChatFormatting.GRAY));
			}
			rollLore.add(text("Click: see every aura", ChatFormatting.YELLOW));
			// 5.75: a nether star (a new fate); the amethyst shard stays Mage's, the recovery compass is Branches
			slots[ROLL] = icon(Items.NETHER_STAR, text(data.freeRollUsed ? "Reroll or switch" : "Roll your aura", ChatFormatting.GREEN), rollLore, !data.freeRollUsed);
			slots[SKILLS] = icon(Items.EXPERIENCE_BOTTLE, text("Skill points", ChatFormatting.LIGHT_PURPLE), List.of(
					text("Next point: " + AuraCurrency.nextSkillPointCost(data) + " Aura", ChatFormatting.GRAY),
					text("Click: buy points for the skill trees", ChatFormatting.YELLOW)), false);
			if (AuraConfig.COSMETICS_ENABLED) {
				slots[COSMETICS] = icon(Items.FIREWORK_STAR, text("Cosmetics", ChatFormatting.LIGHT_PURPLE), List.of(
						text("Halos, trails, kill effects, titles, poses", ChatFormatting.GRAY),
						text("Click: open the list in chat", ChatFormatting.YELLOW)), false);
			}
			slots[WEEKLY] = icon(Items.CLOCK, text("Weekly challenges", ChatFormatting.AQUA), List.of(
					text(data.weeklyDone + " done this week", ChatFormatting.GRAY),
					text("Click: show them in chat", ChatFormatting.YELLOW)), false);
			slots[SETTINGS] = icon(Items.COMPARATOR, text("Settings", ChatFormatting.WHITE), List.of(
					text("Your aura's own settings and the HUD", ChatFormatting.GRAY),
					text("Keys: Options > Controls > Aura Points", ChatFormatting.DARK_GRAY)), false);
			slots[EARN] = icon(Items.EMERALD, text("Earn Aura", ChatFormatting.GOLD, ChatFormatting.BOLD), List.of(
					text(EarnPage.questsLoaded() ? "Quest book, aura-touched mobs," : "Aura-touched mobs,", ChatFormatting.GRAY),
					text("weekly challenges, arena and more", ChatFormatting.GRAY),
					text("Click: see every way to earn", ChatFormatting.YELLOW)), EarnPage.questsLoaded());
			slots[ARENA] = icon(com.toast.aurapoints.item.Icons.tome("arena"), text("Arena", ChatFormatting.RED), List.of(
					text("Duels, team matches, Wave Survival", ChatFormatting.GRAY),
					text("and the Training Hall.", ChatFormatting.GRAY),
					text("Click: join the Arena lobby", ChatFormatting.YELLOW)), false);
			slots[REACTIONS] = icon(com.toast.aurapoints.item.Icons.tome("reactions"), text("Reactions", ChatFormatting.GOLD), List.of(
					text("What happens when two elements meet.", ChatFormatting.GRAY),
					text("Click: all reactions", ChatFormatting.YELLOW)), false);
			slots[RIFTS] = icon(com.toast.aurapoints.item.Icons.tome("rifts"), text("Rifts & Trials", ChatFormatting.LIGHT_PURPLE), List.of(
					text("Tears into another realm: four puzzle", ChatFormatting.GRAY),
					text("trials, then the Relic Warden.", ChatFormatting.GRAY),
					text("Click: how they work", ChatFormatting.YELLOW)), false);
			slots[WORLD] = icon(com.toast.aurapoints.item.Icons.tome("shrines"), text("The World", ChatFormatting.GREEN), List.of(
					text("Shrines, local storms and relics.", ChatFormatting.GRAY),
					text("Click: what's out there", ChatFormatting.YELLOW)), false);
			slots[COMBOS] = icon(com.toast.aurapoints.item.Icons.tome("combos"), text("Team combos", ChatFormatting.GOLD), List.of(
					text("Your ability through a friend's zone.", ChatFormatting.GRAY),
					text("Click: all seven combos", ChatFormatting.YELLOW)), false);
			if (data.aura != null && AuraConfig.TRAINING_CARDS_ENABLED) {
				int done = 0;
				for (int i = 0; i < 3; i++) if (com.toast.aurapoints.arena.TrainerCards.done(player, i)) done++;
				slots[TRAINER] = icon(Items.TARGET, text("Training cards", ChatFormatting.AQUA), List.of(
						text(done + " / 3 done today", done == 3 ? ChatFormatting.GREEN : ChatFormatting.GRAY),
						text("Daily challenges in the Training Hall", ChatFormatting.GRAY),
						text("Click: today's cards", ChatFormatting.YELLOW)), done < 3);
			}
			String newest = com.toast.aurapoints.Changelog.newest();
			if (!newest.isEmpty()) {
				boolean fresh = com.toast.aurapoints.Changelog.unseen(data);
				slots[NEWS] = icon(Items.KNOWLEDGE_BOOK, text("What's new", ChatFormatting.AQUA), List.of(
						text("Latest: " + newest + (fresh ? "  ·  new since you looked" : ""), fresh ? ChatFormatting.GREEN : ChatFormatting.GRAY),
						text("Click: the last updates", ChatFormatting.YELLOW)), fresh);
			}
			if (data.aura != null) {
				boolean running = com.toast.aurapoints.arena.AuraTrial.running(player);
				List<Component> trialLore = new ArrayList<>(wrap("Try every ability, cast and chain of " + data.aura.displayName
						+ " in the Training Hall, before you buy or master anything.", 36, ChatFormatting.GRAY));
				trialLore.add(text(data.trialDone.contains(data.aura) ? "Done ✔ - retake it any time" : "Not taken yet", data.trialDone.contains(data.aura) ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY));
				trialLore.add(text(running ? "Click: show the checklist" : "Click: take the trial", ChatFormatting.YELLOW));
				slots[TRIAL] = icon(Items.TARGET, text("Aura Trial", ChatFormatting.GOLD), trialLore, !data.trialDone.contains(data.aura));
			}
			slots[TUTORIAL] = Tutorial.menuIcon(data);
			bar(slots, false);
			Tutorial.highlight(data, slots);
		}

		@Override
		void click(ServerPlayer player, AuraPlayerData data, int slot) {
			if (barClick(player, slot)) return;
			switch (slot) {
				case HEADER, EARN -> {
					pageSound(player);
					open(player, new EarnPage());
				}
				case AURA -> {
					if (data.aura != null) {
						pageSound(player);
						open(player, new AuraPage());
					}
				}
				case ROLL -> {
					pageSound(player);
					open(player, new RollPage());
				}
				case SKILLS -> {
					pageSound(player);
					open(player, new SkillsPage());
				}
				case COSMETICS -> {
					player.closeContainer();
					run(player, "aura cosmetics");
				}
				case WEEKLY -> {
					player.closeContainer();
					run(player, "aura weekly");
				}
				case SETTINGS -> {
					pageSound(player);
					open(player, new SettingsPage());
				}
				case ARENA -> {
					pageSound(player);
					open(player, new ArenaPage());
				}
				case REACTIONS -> {
					pageSound(player);
					open(player, new ReactionsPage());
				}
				case RIFTS -> {
					pageSound(player);
					open(player, new RiftsPage());
				}
				case WORLD -> {
					pageSound(player);
					open(player, new WorldPage());
				}
				case COMBOS -> {
					pageSound(player);
					open(player, new CombosPage());
				}
				case TRAINER -> {
					if (data.aura == null) return;
					pageSound(player);
					open(player, new TrainerPage());
				}
				case NEWS -> {
					if (com.toast.aurapoints.Changelog.newest().isEmpty()) return;
					pageSound(player);
					open(player, new NewsPage());
				}
				case TUTORIAL -> Tutorial.menuClick(player, data);
				case TRIAL -> {
					if (data.aura == null) return;
					player.closeContainer();
					if (com.toast.aurapoints.arena.AuraTrial.running(player)) com.toast.aurapoints.arena.AuraTrial.show(player);
					else com.toast.aurapoints.arena.AuraTrial.start(player);
				}
				default -> {
				}
			}
		}
	}

	/** Your aura: role, matchups, actives (buy here) and passives. */
	static final class AuraPage extends Page {
		static final int[] ACTIVE_SLOTS = {19, 20, 21, 22, 23, 24, 25};
		static final int[] PASSIVE_SLOTS = {37, 38, 39, 40, 41, 42, 43};
		static final int INFO = 47, ULTIMATE = 15, WEAPON = 16;

		/** The ability's own HUD icon (a book if it has none), grey when it's switched off. */
		private static ItemStack abilityStack(AuraAbilities.Ability a, boolean off) {
			if (off) return new ItemStack(Items.GRAY_DYE);
			ItemStack icon = com.toast.aurapoints.item.Icons.bookAbility(a);
			return icon.isEmpty() ? new ItemStack(Items.BOOK) : icon;
		}

		/** The handheld weapon item itself (the World Tree Bow for Thorn Sentinel), a book if none is found. */
		private static ItemStack weaponStack(AuraAbilities.Ability h) {
			for (Item item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
				if (item instanceof com.toast.aurapoints.item.HandheldItem hi && hi.ability == h
						|| h == AuraAbilities.Ability.THORN_SENTINEL && item instanceof com.toast.aurapoints.item.WorldTreeBowItem) return new ItemStack(item);
			}
			return new ItemStack(Items.BOOK);
		}

		/** Which key fires it: the loadout's Ability key, jumping, the staff... */
		private static String keyText(AuraPlayerData data, AuraAbilities.Ability a) {
			int key = com.toast.aurapoints.ability.Loadouts.keySlots(data).indexOf(a);
			if (key >= 0) return "Key: Ability " + (key + 1);
			return switch (a) {
				case DOUBLE_JUMP -> "Key: jump again in the air";
				case ARCANE_BOLT, MENDING_BOLT, CHRONO_BOLT, HEX_BOLT -> "Staff: right-click";
				case RUNE_WHIP -> "Whip: right-click";
				default -> com.toast.aurapoints.ability.Ultimates.auraOf(a) != null ? "Key: Ultimate" : "No key: works by itself";
			};
		}

		/**
		 * Live numbers (5.70, Y10): the cooldown at your Mastery and branch (the branch's part in its colour) or a spell's
		 * mana price, and what your branch changes about this ability.
		 */
		private static List<Component> live(ServerPlayer player, AuraPlayerData data, AuraAbilities.Ability a, com.toast.aurapoints.ability.Branch branch) {
			List<Component> out = new ArrayList<>();
			double mana = com.toast.aurapoints.ability.Mage.cost(a);
			if (mana > 0) {
				out.add(text("Mana: " + Math.round(mana) + (a == AuraAbilities.Ability.ARCANE_ORB ? " (more while you hold it)" : ""), ChatFormatting.BLUE));
			} else if (a.cooldownTicks() > 0) {
				int base = a.cooldownTicks();
				int withBranch = branch != null ? com.toast.aurapoints.ability.Branch.cooldown(player, a, base) : base;
				int now = com.toast.aurapoints.ability.Mastery.cooldown(player, withBranch);
				var line = Component.literal("Cooldown: " + AuraAbilities.fmt(now / 20f) + "s").withStyle(ChatFormatting.WHITE);
				if (withBranch != base && branch != null) {
					line.append(Component.literal("  " + branch.displayName + ": " + AuraAbilities.fmt(base / 20f) + "s → " + AuraAbilities.fmt(withBranch / 20f) + "s")
							.withStyle(branch.color));
				}
				int level = com.toast.aurapoints.ability.Mastery.level(player);
				if (now != withBranch && level > 0) {
					line.append(Component.literal("  Mastery " + com.toast.aurapoints.ability.Mastery.roman(level) + " -"
							+ Math.round((1 - now / (double) withBranch) * 100) + "%").withStyle(ChatFormatting.AQUA));
				}
				out.add(line);
			}
			if (branch != null) {
				for (String l : branch.description()) {
					if (l.contains(a.displayName)) for (Component c : wrap("◆ " + l, 38, ChatFormatting.WHITE)) out.add(c.copy().withStyle(branch.color));
				}
			}
			return out;
		}

		@Override
		Component title(ServerPlayer player) {
			AuraType aura = data(player).aura;
			return Component.literal(aura == null ? "Your aura" : aura.displayName + " Aura");
		}

		@Override
		void opened(ServerPlayer player, AuraPlayerData data) {
			Tutorial.visited(player, data, Tutorial.Step.AURA);
		}

		private static List<AuraAbilities.Ability> actives(AuraType aura, com.toast.aurapoints.ability.Branch branch) {
			return aura.abilities(branch).stream().filter(a -> a.active).toList();
		}

		private static List<AuraAbilities.Ability> passives(AuraType aura, com.toast.aurapoints.ability.Branch branch) {
			List<AuraAbilities.Ability> out = new ArrayList<>(aura.abilities(branch).stream().filter(a -> !a.active).toList());
			out.addAll(AuraType.GLOBAL);
			return out;
		}

		@Override
		void fill(ServerPlayer player, AuraPlayerData data, ItemStack[] slots) {
			AuraType aura = data.aura;
			bar(slots, true);
			if (aura == null) return;
			com.toast.aurapoints.ability.Branch branch = com.toast.aurapoints.ability.Branch.current(data);
			List<Component> head = new ArrayList<>(wrap(AuraCommand.role(aura), 36, ChatFormatting.GRAY));
			if (!aura.strongAgainst(branch).isEmpty()) {
				head.add(text("Strong against: " + String.join(", ", aura.strongAgainst(branch).stream().map(t -> t.displayName).toList()), ChatFormatting.GREEN));
			}
			if (!aura.weakAgainst(branch).isEmpty()) {
				head.add(text("Weak against: " + String.join(", ", aura.weakAgainst(branch).stream().map(t -> t.displayName).toList()), ChatFormatting.RED));
			}
			if (AuraConfig.ABILITY_PVE_DAMAGE_MULTIPLIER != 1.0) {
				head.add(text("Ability damage vs mobs: x" + AuraAbilities.fmt((float) AuraConfig.ABILITY_PVE_DAMAGE_MULTIPLIER) + " (not bosses)", ChatFormatting.DARK_GRAY));
			}
			head.add(text("Aura: " + AuraCurrency.get(player), ChatFormatting.LIGHT_PURPLE));
			slots[4] = icon(auraStack(aura), auraName(aura), head, data.awakened.contains(aura));
			if (!com.toast.aurapoints.ability.Branch.of(aura).isEmpty() && AuraConfig.BRANCHES_ENABLED) {
				var picked = com.toast.aurapoints.ability.Branch.current(data);
				boolean open = com.toast.aurapoints.ability.Branch.unlocked(data);
				slots[6] = icon(open ? Items.RECOVERY_COMPASS : Items.COMPASS, text("Branches", open ? ChatFormatting.GOLD : ChatFormatting.GRAY), List.of(
						text(picked != null ? picked.label() : open ? "Choose your branch" : "Unlocks at Mastery " + com.toast.aurapoints.ability.Mastery.roman(AuraConfig.BRANCH_MASTERY_REQUIRED),
								picked != null ? picked.color : ChatFormatting.GRAY),
						text("Click: see both branches", ChatFormatting.YELLOW)), picked != null);
			}

			if (AuraConfig.LOADOUT_ENABLED && aura == data.aura) {
				var preset = com.toast.aurapoints.ability.Loadouts.active(data);
				slots[2] = icon(Items.ARMOR_STAND, text("Loadouts", ChatFormatting.AQUA), List.of(
						text("Now: " + (preset == null ? "Loadout 1" : preset.name), ChatFormatting.WHITE),
						text(com.toast.aurapoints.ability.Loadouts.describeKeys(data), ChatFormatting.GRAY),
						text("Your own key order, tap/sneak swaps,", ChatFormatting.DARK_GRAY),
						text("up to " + AuraConfig.LOADOUT_MAX + " presets.", ChatFormatting.DARK_GRAY),
						text("Click: edit and switch", ChatFormatting.YELLOW)), false);
			}
			if (AuraConfig.RELIC_ENABLED && aura == data.aura) {
				slots[8] = icon(Items.AMETHYST_CLUSTER, text("Relics", ChatFormatting.LIGHT_PURPLE), List.of(
						text("Wear another aura's relic for a", ChatFormatting.GRAY),
						text("small echo of its passives.", ChatFormatting.GRAY),
						text("Click: all relics, buy one", ChatFormatting.YELLOW)), false);
			}
			slots[10] = icon(Items.BLAZE_ROD, text("Actives", ChatFormatting.GOLD), List.of(
					text("Bought once, used with your keys.", ChatFormatting.GRAY),
					text("Sneak + key / hold the key: extra casts", ChatFormatting.DARK_AQUA),
					text("at Mastery " + com.toast.aurapoints.ability.Mastery.roman(AuraConfig.CAST_SNEAK_MASTERY) + " / "
							+ com.toast.aurapoints.ability.Mastery.roman(AuraConfig.CAST_CHARGED_MASTERY) + " (see each ability).", ChatFormatting.DARK_AQUA)), false);
			List<AuraAbilities.Ability> actives = actives(aura, branch);
			int price = AuraCommand.nextShopPrice(data);
			for (int i = 0; i < actives.size() && i < ACTIVE_SLOTS.length; i++) {
				AuraAbilities.Ability a = actives.get(i);
				boolean owned = data.owned.contains(a), off = AuraAbilities.DISABLED.contains(a);
				List<Component> lore = new ArrayList<>(wrap(a.description(), 38, ChatFormatting.GRAY));
				for (String cast : com.toast.aurapoints.ability.Casts.describe(a, aura)) lore.addAll(wrap(cast, 38, ChatFormatting.DARK_AQUA));
				for (String chain : com.toast.aurapoints.ability.Chains.describe(a, aura)) lore.addAll(wrap(chain, 38, ChatFormatting.GOLD));
				lore.addAll(live(player, data, a, branch));
				lore.add(text(keyText(data, a), ChatFormatting.DARK_AQUA));
				if (off) lore.add(text("Switched off on this server", ChatFormatting.RED));
				else if (owned) lore.add(text("✔ Owned", ChatFormatting.GREEN));
				else lore.add(text("Click: buy for " + price + " Aura", ChatFormatting.YELLOW));
				slots[ACTIVE_SLOTS[i]] = icon(abilityStack(a, off), text(a.displayName, owned ? ChatFormatting.GREEN : ChatFormatting.WHITE, ChatFormatting.BOLD), lore, owned && !off);
			}
			slots[28] = icon(Items.GLOWSTONE_DUST, text("Passives", ChatFormatting.AQUA), List.of(
					text("Always on, free.", ChatFormatting.GRAY)), false);
			List<AuraAbilities.Ability> passives = passives(aura, branch);
			for (int i = 0; i < passives.size() && i < PASSIVE_SLOTS.length; i++) {
				AuraAbilities.Ability a = passives.get(i);
				List<Component> lore = new ArrayList<>(wrap(a.description(), 38, ChatFormatting.GRAY));
				lore.addAll(live(player, data, a, branch));
				if (AuraAbilities.DISABLED.contains(a)) lore.add(text("Switched off on this server", ChatFormatting.RED));
				ItemStack base = AuraAbilities.DISABLED.contains(a) ? new ItemStack(Items.GRAY_DYE) : AuraType.GLOBAL.contains(a) ? new ItemStack(Items.PAPER) : auraStack(aura);
				slots[PASSIVE_SLOTS[i]] = icon(base, text(a.displayName, ChatFormatting.AQUA), lore, false);
			}
			// the Ultimate and how to get it
			AuraAbilities.Ability ult = com.toast.aurapoints.ability.Ultimates.of(aura, branch);
			if (ult != null) {
				boolean awake = data.awakened.contains(aura), off = AuraAbilities.DISABLED.contains(ult);
				List<Component> lore = new ArrayList<>(wrap(ult.description(), 38, ChatFormatting.GRAY));
				lore.addAll(live(player, data, ult, branch));
				lore.add(text("Key: Ultimate", ChatFormatting.DARK_AQUA));
				if (off) lore.add(text("Switched off on this server", ChatFormatting.RED));
				else if (awake) lore.add(text("✔ Awakened: it's yours", ChatFormatting.GREEN));
				else {
					lore.addAll(wrap(data.altarUnlocked.contains(aura)
							? "The Awakening Altar is open to you: go to the arena island, pay " + AuraConfig.ULT_ALTAR_COST + " Aura at Mastery "
									+ com.toast.aurapoints.ability.Mastery.roman(AuraConfig.ULT_ALTAR_MASTERY) + "."
							: "Awakening: finish " + aura.displayName + "'s Awakening quest, then the ritual at the Awakening Altar (arena island) costs "
									+ AuraConfig.ULT_ALTAR_COST + " Aura at Mastery " + com.toast.aurapoints.ability.Mastery.roman(AuraConfig.ULT_ALTAR_MASTERY) + ".",
							38, ChatFormatting.YELLOW));
				}
				slots[ULTIMATE] = icon(abilityStack(ult, off), text("Ultimate: " + ult.displayName, ChatFormatting.GOLD, ChatFormatting.BOLD), lore, awake && !off);
			}
			// the aura's handheld weapon
			for (AuraAbilities.Ability h : AuraAbilities.Ability.values()) {
				if (com.toast.aurapoints.ability.Handhelds.auraOf(h) != aura) continue;
				List<Component> lore = new ArrayList<>(wrap(h.description(), 38, ChatFormatting.GRAY));
				lore.addAll(live(player, data, h, branch));
				lore.add(text("Weapon: right-click it, or the Item Use key", ChatFormatting.DARK_AQUA));
				if (AuraConfig.HANDHELD_AURA_ONLY) lore.add(text("Only " + aura.displayName + " players can use it.", ChatFormatting.DARK_GRAY));
				if (AuraAbilities.DISABLED.contains(h)) lore.add(text("Switched off on this server", ChatFormatting.RED));
				slots[WEAPON] = icon(AuraAbilities.DISABLED.contains(h) ? new ItemStack(Items.GRAY_DYE) : weaponStack(h), text("Weapon: " + h.displayName, ChatFormatting.WHITE, ChatFormatting.BOLD), lore, false);
				break;
			}
			slots[INFO] = icon(Items.WRITABLE_BOOK, text("Full info in chat", ChatFormatting.WHITE), List.of(
					text("Same as /aura info", ChatFormatting.DARK_GRAY)), false);
			Tutorial.highlightAura(data, slots, 6, ULTIMATE);
		}

		@Override
		void click(ServerPlayer player, AuraPlayerData data, int slot) {
			if (slot == INFO) {
				player.closeContainer();
				run(player, "aura info");
				return;
			}
			if (barClick(player, slot) || data.aura == null) return;
			if (slot == 6 && !com.toast.aurapoints.ability.Branch.of(data.aura).isEmpty() && AuraConfig.BRANCHES_ENABLED) {
				open(player, new BranchPage());
				return;
			}
			if (slot == ULTIMATE) {
				Tutorial.visited(player, data, Tutorial.Step.ULTIMATE);
				return;
			}
			if (slot == 8 && AuraConfig.RELIC_ENABLED) {
				pageSound(player);
				open(player, new RelicPage());
				return;
			}
			if (slot == 2 && AuraConfig.LOADOUT_ENABLED) {
				pageSound(player);
				open(player, new LoadoutPage());
				return;
			}
			List<AuraAbilities.Ability> actives = actives(data.aura, com.toast.aurapoints.ability.Branch.current(data));
			for (int i = 0; i < actives.size() && i < ACTIVE_SLOTS.length; i++) {
				AuraAbilities.Ability a = actives.get(i);
				if (ACTIVE_SLOTS[i] == slot && !data.owned.contains(a) && !AuraAbilities.DISABLED.contains(a)) {
					run(player, "aura shop buy " + a.name().toLowerCase(Locale.ROOT));
					return;
				}
			}
		}
	}

	/** The branches of the held aura (plus the Mage's Default): what each changes, the pick (free the first time, then BRANCH_SWITCH_COST). */
	static final class BranchPage extends Page {
		/** 5.79.3: centred in row 3 for 2, 3 or 4 entries (a fixed 2 hid the Warden and Default); 5.81.0: 5 use the whole row with gaps;
		 *  5.84.1: 6 to 9 (the Mage's 6 branches + Default = 7) side by side, centred (5 spots hid the Summoner and Default). */
		static int[] spots(int n) {
			if (n <= 2) return new int[]{21, 23};
			if (n == 3) return new int[]{20, 22, 24};
			if (n == 4) return new int[]{19, 21, 23, 25};
			if (n == 5) return new int[]{18, 20, 22, 24, 26};
			int k = Math.min(n, 9), start = 18 + (9 - k) / 2;
			int[] at = new int[k];
			for (int i = 0; i < k; i++) at[i] = start + i;
			return at;
		}

		/** Branches first, then the Default spot when the aura has one. */
		static int[] spots(AuraType aura, int branches) {
			return spots(branches + (com.toast.aurapoints.ability.Branch.hasDefault(aura) ? 1 : 0));
		}

		@Override
		void opened(ServerPlayer player, AuraPlayerData data) {
			Tutorial.visited(player, data, Tutorial.Step.BRANCHES);
		}

		@Override
		Component title(ServerPlayer player) {
			AuraType aura = data(player).aura;
			return Component.literal(aura == null ? "Branches" : aura.displayName + " branches");
		}

		@Override
		void fill(ServerPlayer player, AuraPlayerData data, ItemStack[] slots) {
			bar(slots, true);
			if (data.aura == null) return;
			String blocker = com.toast.aurapoints.ability.Branch.blocker(data);
			List<com.toast.aurapoints.ability.Branch> branches = com.toast.aurapoints.ability.Branch.of(data.aura);
			var mine = data.branches.get(data.aura);
			int[] at = spots(data.aura, branches.size());
			slots[4] = icon(Items.RECOVERY_COMPASS, text("Branches", ChatFormatting.GOLD), blocker != null
					? List.of(text(blocker, ChatFormatting.RED))
					: List.of(text(com.toast.aurapoints.ability.Branch.firstPickFree(data) ? "Pick one (free the first time)." : "Switching costs " + AuraConfig.BRANCH_SWITCH_COST + " Aura.", ChatFormatting.GRAY),
							text("Aura: " + AuraCurrency.get(player), ChatFormatting.LIGHT_PURPLE)), false);
			for (int i = 0; i < branches.size() && i < at.length; i++) {
				var b = branches.get(i);
				List<Component> lore = new ArrayList<>();
				lore.add(text(b.role, ChatFormatting.DARK_AQUA));
				for (String line : b.description()) lore.addAll(wrap(line, 38, ChatFormatting.GRAY));
				if (b == mine) lore.add(text("✔ Your branch", ChatFormatting.GREEN));
				else if (blocker == null) lore.add(text(com.toast.aurapoints.ability.Branch.firstPickFree(data) ? "Click: choose (free)" : "Click: switch for " + AuraConfig.BRANCH_SWITCH_COST + " Aura", ChatFormatting.YELLOW));
				slots[at[i]] = icon(b.icon,
						text(b.displayName, b.color, ChatFormatting.BOLD), lore, b == mine);
			}
			// 5.72.4: the Mage's own spells, to go back to after a branch (the spot after its branches)
			if (com.toast.aurapoints.ability.Branch.hasDefault(data.aura) && branches.size() < at.length) {
				List<Component> lore = new ArrayList<>();
				lore.add(text("Your own spells", ChatFormatting.DARK_AQUA));
				lore.addAll(wrap(com.toast.aurapoints.ability.Branch.defaultKit(data.aura), 38, ChatFormatting.GRAY));
				if (mine == null) lore.add(text("✔ Your branch", ChatFormatting.GREEN));
				else if (blocker == null) lore.add(text("Click: switch back for " + AuraConfig.BRANCH_SWITCH_COST + " Aura", ChatFormatting.YELLOW));
				slots[at[branches.size()]] = icon(com.toast.aurapoints.AuraPoints.APPRENTICE_WAND.get(),
						text("Default", ChatFormatting.AQUA, ChatFormatting.BOLD), lore, mine == null);
			}
		}

		@Override
		void click(ServerPlayer player, AuraPlayerData data, int slot) {
			if (barClick(player, slot) || data.aura == null) return;
			List<com.toast.aurapoints.ability.Branch> branches = com.toast.aurapoints.ability.Branch.of(data.aura);
			int[] at = spots(data.aura, branches.size());
			for (int i = 0; i < branches.size() && i < at.length; i++) {
				if (at[i] == slot) {
					run(player, "aura branch " + branches.get(i).id());
					return;
				}
			}
			if (com.toast.aurapoints.ability.Branch.hasDefault(data.aura) && branches.size() < at.length && at[branches.size()] == slot
					&& data.branches.get(data.aura) != null) {
				run(player, "aura branch " + com.toast.aurapoints.ability.Branch.DEFAULT_ID);
			}
		}
	}

	/** Every rollable aura, plus the roll button (a reroll needs a second click). Auras you had switch back on a second click too. */
	static final class RollPage extends Page {
		static final int ROLL = 49;
		private boolean armed;
		/** The aura you had whose icon was clicked once; the second click switches to it. */
		private AuraType armedSwitch;
		/** Slot -> the aura you had shown there. */
		private final java.util.Map<Integer, AuraType> hadAt = new java.util.HashMap<>();

		@Override
		Component title(ServerPlayer player) {
			return Component.literal("Roll an aura");
		}

		/** How many rollable auras the player never had. */
		private static int unrolled(AuraPlayerData data) {
			int n = 0;
			for (AuraType aura : AuraType.values()) if (aura.rollable() && aura != data.aura && !data.rolled.contains(aura)) n++;
			return n;
		}

		@Override
		void fill(ServerPlayer player, AuraPlayerData data, ItemStack[] slots) {
			int i = 10, left = 0;
			hadAt.clear();
			for (AuraType aura : AuraType.values()) {
				if (!aura.rollable()) continue;
				if (i % 9 == 8) i += 2;
				if (i > 43) break;
				List<Component> lore = new ArrayList<>(wrap(AuraCommand.role(aura), 36, ChatFormatting.GRAY));
				boolean had = aura != data.aura && data.rolled.contains(aura);
				if (aura == data.aura) {
					lore.add(text("Yours", ChatFormatting.DARK_GRAY));
				} else if (had) {
					hadAt.put(i, aura);
					lore.add(text("You had this one. Mastery " + com.toast.aurapoints.ability.Mastery.roman(data.mastery.getOrDefault(aura, 0)), ChatFormatting.DARK_GRAY));
					lore.add(text(armedSwitch == aura ? "Click again: switch back for " + AuraConfig.SWITCH_COST + " Aura"
							: "Click: switch back for " + AuraConfig.SWITCH_COST + " Aura", ChatFormatting.YELLOW));
				} else {
					left++;
					lore.add(text("Not had yet - a roll can give it.", ChatFormatting.DARK_GRAY));
				}
				slots[i++] = icon(auraStack(aura), auraName(aura), lore, aura == data.aura || armedSwitch == aura);
			}
			bar(slots, true);
			boolean free = !data.freeRollUsed;
			if (!free && left == 0) {
				slots[ROLL] = icon(Items.GRAY_DYE, text("You've had every aura", ChatFormatting.GRAY, ChatFormatting.BOLD), List.of(
						text("Click an aura above to switch back to it.", ChatFormatting.DARK_GRAY)), false);
			} else {
				String label = free ? "Roll - free" : armed ? "Click again to reroll" : "Reroll - " + AuraConfig.REROLL_COST + " Aura";
				slots[ROLL] = icon(armed ? Items.LIME_CONCRETE : Items.AMETHYST_CLUSTER, text(label, ChatFormatting.GREEN, ChatFormatting.BOLD), List.of(
						text("You have " + AuraCurrency.get(player) + " Aura.", ChatFormatting.GRAY),
						text(free ? "Your aura is picked at random." : "Always an aura you never had (" + left + " left).", ChatFormatting.DARK_GRAY),
						text(free ? "" : "Bought actives come back when you return to an aura.", ChatFormatting.DARK_GRAY)), true);
			}
			slots[53] = icon(Items.BARRIER, text("Close", ChatFormatting.RED), List.of(), false);
		}

		@Override
		void click(ServerPlayer player, AuraPlayerData data, int slot) {
			if (slot == ROLL) {
				if (data.freeRollUsed && unrolled(data) == 0) {
					pageSound(player);
					return;
				}
				if (data.freeRollUsed && !armed) {
					armed = true;
					armedSwitch = null;
					pageSound(player);
					return;
				}
				player.closeContainer();
				run(player, "aura roll confirm");
				return;
			}
			AuraType back = hadAt.get(slot);
			if (back != null) {
				if (armedSwitch != back) {
					armedSwitch = back;
					armed = false;
					pageSound(player);
					return;
				}
				player.closeContainer();
				run(player, "aura switch " + back.id());
				return;
			}
			if (slot == 53) {
				player.closeContainer();
				return;
			}
			if (slot == BACK) barClick(player, slot);
		}
	}

	static final class SkillsPage extends Page {
		static final int MAIN = 20, MAIN5 = 21, PVP = 24;

		@Override
		Component title(ServerPlayer player) {
			return Component.literal("Skill points");
		}

		@Override
		void opened(ServerPlayer player, AuraPlayerData data) {
			Tutorial.visited(player, data, Tutorial.Step.SKILLS);
		}

		@Override
		void fill(ServerPlayer player, AuraPlayerData data, ItemStack[] slots) {
			int next = AuraCurrency.nextSkillPointCost(data);
			slots[4] = icon(Items.EXPERIENCE_BOTTLE, text("Skill points", ChatFormatting.LIGHT_PURPLE), List.of(
					text("Buy points with Aura, then spend them", ChatFormatting.GRAY),
					text("in the skill tree screen (Puffish's Skills).", ChatFormatting.GRAY),
					text("Every point costs " + AuraConfig.SKILL_POINT_COST_STEP + " Aura more than the last.", ChatFormatting.DARK_GRAY),
					text("Aura: " + AuraCurrency.get(player), ChatFormatting.LIGHT_PURPLE)), false);
			slots[MAIN] = icon(Items.LAPIS_LAZULI, text("Buy 1 point (Aura tree)", ChatFormatting.LIGHT_PURPLE), List.of(
					text("Costs " + next + " Aura", ChatFormatting.GRAY)), false);
			int five = 0;
			for (int i = 0; i < 5; i++) five += AuraConfig.SKILL_POINT_BASE_COST + (data.skillPointsBought + i) * AuraConfig.SKILL_POINT_COST_STEP;
			slots[MAIN5] = icon(Items.LAPIS_BLOCK, text("Buy 5 points (Aura tree)", ChatFormatting.LIGHT_PURPLE), List.of(
					text("Costs " + five + " Aura", ChatFormatting.GRAY)), false);
			slots[PVP] = data.pvpUnlocked
					? icon(Items.REDSTONE, text("Buy 1 point (PvP tree)", ChatFormatting.RED), List.of(text("Costs " + next + " Aura", ChatFormatting.GRAY)), false)
					: icon(Items.GRAY_DYE, text("PvP tree locked", ChatFormatting.DARK_GRAY), List.of(text("Unlocks when you defeat a boss.", ChatFormatting.GRAY)), false);
			bar(slots, true);
		}

		@Override
		void click(ServerPlayer player, AuraPlayerData data, int slot) {
			if (barClick(player, slot)) return;
			switch (slot) {
				case MAIN -> run(player, "aura redeem");
				case MAIN5 -> run(player, "aura redeem 5");
				case PVP -> {
					if (data.pvpUnlocked) run(player, "aura redeem pvp");
				}
				default -> {
				}
			}
		}
	}

	/** Every way to earn Aura: the FTB quest book (when installed) first, then the built-in sources with this server's values. */
	public static final class EarnPage extends Page {
		static final int QUESTS = 20, MOBS = 22, WEEKLY = 24, ARENA = 29, WAVES = 31, COMBOS = 33, RIFTS = 38, BOSSES = 40, STUNTS = 42;

		public static boolean questsLoaded() {
			return com.toast.aurapoints.shim.fml.ModList.get() != null && com.toast.aurapoints.shim.fml.ModList.get().isLoaded("ftbquests");
		}

		/** FTB's own quest book item as the icon, so it looks like the thing it opens. */
		private static Item questBookItem() {
			return net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("ftbquests", "book"))
					.orElse(Items.WRITABLE_BOOK);
		}

		@Override
		Component title(ServerPlayer player) {
			return Component.literal("Earn Aura");
		}

		@Override
		void fill(ServerPlayer player, AuraPlayerData data, ItemStack[] slots) {
			slots[4] = icon(Items.EMERALD, text("Earn Aura", ChatFormatting.GOLD, ChatFormatting.BOLD), List.of(
					text("You have " + AuraCurrency.get(player) + " Aura.", ChatFormatting.LIGHT_PURPLE),
					text("Spend it on actives, rerolls,", ChatFormatting.GRAY),
					text("skill points and cosmetics.", ChatFormatting.GRAY)), false);
			if (questsLoaded()) {
				slots[QUESTS] = icon(questBookItem(), text("Quest book", ChatFormatting.GOLD, ChatFormatting.BOLD), List.of(
						text("The main way to earn Aura.", ChatFormatting.GRAY),
						text("Quests pay Aura when you claim them;", ChatFormatting.GRAY),
						text("harder quests pay more.", ChatFormatting.GRAY),
						text("Click: open the quest book", ChatFormatting.YELLOW)), true);
			}
			if (AuraConfig.TOUCHED_ENABLED && AuraConfig.TOUCHED_KILL_POINTS > 0) {
				slots[MOBS] = icon(Items.GLOW_INK_SAC, text("Aura-touched mobs", ChatFormatting.LIGHT_PURPLE), List.of(
						text("Glowing, named monsters with an aura.", ChatFormatting.GRAY),
						text("They hit harder and use abilities.", ChatFormatting.GRAY),
						text(AuraConfig.TOUCHED_KILL_POINTS + " Aura per kill", ChatFormatting.GREEN)), false);
			}
			if (AuraConfig.WEEKLY_ENABLED) {
				int lo = AuraConfig.WEEKLY_REWARD_BASE, hi = lo + 2 * AuraConfig.WEEKLY_REWARD_PER_TIER;
				slots[WEEKLY] = icon(Items.CLOCK, text("Weekly challenges", ChatFormatting.AQUA), List.of(
						text("3 new challenges every Monday.", ChatFormatting.GRAY),
						text(lo + "-" + hi + " Aura each, +" + AuraConfig.WEEKLY_ALL_BONUS + " for all three", ChatFormatting.GREEN),
						text(data.weeklyDone + " done this week", ChatFormatting.DARK_GRAY),
						text("Click: show them in chat", ChatFormatting.YELLOW)), false);
			}
			slots[ARENA] = icon(com.toast.aurapoints.item.Icons.tome("arena"), text("Arena", ChatFormatting.RED), List.of(
					text("Win a duel: " + AuraConfig.DUEL_PRIZE_AURA + " Aura + the wager pot", ChatFormatting.GREEN),
					text("Win a match: " + AuraConfig.MATCH_PRIZE_AURA + " Aura", ChatFormatting.GREEN),
					text("Click: open the arena menu", ChatFormatting.YELLOW)), false);
			slots[WAVES] = icon(Items.ZOMBIE_HEAD, text("Wave Survival", ChatFormatting.DARK_GREEN), List.of(
					text("Arena mode: fight waves of monsters.", ChatFormatting.GRAY),
					text(AuraConfig.WAVES_AURA_PER_WAVE + " Aura per wave, +" + AuraConfig.WAVES_BOSS_BONUS + " per boss wave", ChatFormatting.GREEN)), false);
			if (AuraConfig.COMBO_AURA_REWARD > 0) {
				slots[COMBOS] = icon(Items.BLAZE_POWDER, text("Team combos", ChatFormatting.GOLD), List.of(
						text("Mix your ability with a teammate's.", ChatFormatting.GRAY),
						text(AuraConfig.COMBO_AURA_REWARD + " Aura each when it hits", ChatFormatting.GREEN),
						text("(outside the arena, with a cooldown)", ChatFormatting.DARK_GRAY)), false);
			}
			List<Component> boss = new ArrayList<>();
			if (AuraConfig.BOSS_AURA_PER_KILL > 0) boss.add(text(AuraConfig.BOSS_AURA_PER_KILL + " Aura per boss", ChatFormatting.GREEN));
			boss.add(text("Your first boss unlocks the PvP skill tree.", ChatFormatting.GRAY));
			slots[BOSSES] = icon(Items.WITHER_SKELETON_SKULL, text("Bosses", ChatFormatting.DARK_PURPLE), boss, false);
			if (AuraConfig.RIFT_ENABLED) {
				slots[RIFTS] = icon(com.toast.aurapoints.item.Icons.tome("rifts"), text("Aura Rifts", ChatFormatting.LIGHT_PURPLE), List.of(
						text(AuraConfig.RIFT_ROOM_AURA + " Aura per solved trial,", ChatFormatting.GREEN),
						text(AuraConfig.RIFT_BOSS_AURA + " for the Relic Warden", ChatFormatting.GREEN),
						text("plus mastery XP and the relic.", ChatFormatting.GRAY),
						text("Click: how rifts work", ChatFormatting.YELLOW)), false);
			}
			slots[STUNTS] = icon(Items.FEATHER, text("Stunts", ChatFormatting.AQUA), List.of(
					text("Kill a monster in a fun way with", ChatFormatting.GRAY),
					text("your abilities: mastery XP and an", ChatFormatting.GRAY),
					text("advancement (quests pay for those).", ChatFormatting.GRAY)), false);
			bar(slots, true);
		}

		@Override
		void click(ServerPlayer player, AuraPlayerData data, int slot) {
			if (barClick(player, slot)) return;
			switch (slot) {
				case QUESTS -> {
					if (questsLoaded()) {
						player.closeContainer();
						run(player, "ftbquests open_book");
					}
				}
				case WEEKLY -> {
					player.closeContainer();
					run(player, "aura weekly");
				}
				case ARENA -> {
					pageSound(player);
					open(player, new ArenaPage());
				}
				case RIFTS -> {
					pageSound(player);
					open(player, new RiftsPage());
				}
				default -> {
				}
			}
		}
	}

	/** Dev tests: where the reaction icons sit. */
	public static int[] reactionSlots() {
		return ReactionsPage.SPOTS;
	}

	/** The Aura Arena: one click to its lobby, then the NPCs there explain the rest. */
	static final class ArenaPage extends Page {
		static final int LOBBY = 20, HALL = 22, RING = 24, MATCH = 29, SPECTATE = 31, LEAVE = 33;

		@Override
		Component title(ServerPlayer player) {
			return Component.literal("Arena");
		}

		@Override
		void fill(ServerPlayer player, AuraPlayerData data, ItemStack[] slots) {
			boolean in = com.toast.aurapoints.arena.Arena.in(player);
			slots[4] = icon(Items.IRON_SWORD, text("The Aura Arena", ChatFormatting.RED, ChatFormatting.BOLD), List.of(
					text("Its own dimension. Your items and spot", ChatFormatting.GRAY),
					text("outside are safe; /aura leave brings you back.", ChatFormatting.GRAY),
					text(in ? "You are in the arena right now." : "You are not in the arena.", in ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY)), false);
			slots[LOBBY] = icon(Items.ENDER_PEARL, text("Join the lobby", ChatFormatting.GREEN, ChatFormatting.BOLD), List.of(
					text("Start here. The NPCs in the lobby set up", ChatFormatting.GRAY),
					text("duels, team matches and Wave Survival.", ChatFormatting.GRAY),
					text("Click: go to the lobby", ChatFormatting.YELLOW)), true);
			slots[HALL] = icon(Items.TARGET, text("Training Hall", ChatFormatting.AQUA), List.of(
					text("Dummies, a 30 s damage test and the", ChatFormatting.GRAY),
					text("Spar Pit for free PvP.", ChatFormatting.GRAY),
					text("Click: go to the hall", ChatFormatting.YELLOW)), false);
			slots[RING] = icon(Items.SHIELD, text("The ring", ChatFormatting.GOLD), List.of(
					text("Where duels and matches are fought.", ChatFormatting.GRAY),
					text("Click: go to the ring's rim", ChatFormatting.YELLOW)), false);
			slots[MATCH] = icon(Items.WRITABLE_BOOK, text("Join an open match", ChatFormatting.LIGHT_PURPLE), List.of(
					text("If someone opened a match lobby,", ChatFormatting.GRAY),
					text("sign up from anywhere.", ChatFormatting.GRAY),
					text("Click: join", ChatFormatting.YELLOW)), false);
			slots[SPECTATE] = icon(Items.ENDER_EYE, text("Spectate", ChatFormatting.WHITE), List.of(
					text("Watch the running fight.", ChatFormatting.GRAY),
					text("Click: spectate", ChatFormatting.YELLOW)), false);
			slots[LEAVE] = icon(Items.OAK_DOOR, text("Leave", ChatFormatting.RED), List.of(
					text("Out of the arena or a match", ChatFormatting.GRAY),
					text("and back to where you were.", ChatFormatting.GRAY),
					text("Click: /aura leave", ChatFormatting.YELLOW)), false);
			bar(slots, true);
		}

		@Override
		void click(ServerPlayer player, AuraPlayerData data, int slot) {
			if (barClick(player, slot)) return;
			String command = switch (slot) {
				case LOBBY -> "aura arena lobby";
				case HALL -> "aura arena hall";
				case RING -> "aura arena ring";
				case MATCH -> "aura arena match join";
				case SPECTATE -> "aura arena spectate";
				case LEAVE -> "aura leave";
				default -> null;
			};
			if (command == null) return;
			player.closeContainer();
			run(player, command);
		}
	}

	/** Every elemental reaction: what sets it off and what it does. Your own aura's part is marked. */
	static final class ReactionsPage extends Page {
		static final int[] SPOTS = {19, 21, 23, 25, 28, 30, 32, 34};

		@Override
		Component title(ServerPlayer player) {
			return Component.literal("Reactions");
		}

		private static Item iconFor(com.toast.aurapoints.ability.Reactions.Reaction r) {
			return switch (r) {
				case FREEZE -> Items.PACKED_ICE;
				case CONDUCT -> Items.LIGHTNING_ROD;
				case FIRESTORM -> Items.FIRE_CHARGE;
				case TOXIC_CLOUD -> Items.FERMENTED_SPIDER_EYE;
				case STEAM -> Items.WATER_BUCKET;
				case MELT -> Items.MAGMA_CREAM;
				case OVERGROWTH -> Items.VINE;
				case STORM -> Items.WIND_CHARGE;
			};
		}

		@Override
		void fill(ServerPlayer player, AuraPlayerData data, ItemStack[] slots) {
			var reactions = com.toast.aurapoints.ability.Reactions.Reaction.values();
			slots[4] = icon(Items.BLAZE_POWDER, text("Elemental reactions", ChatFormatting.GOLD, ChatFormatting.BOLD), List.of(
					text("Water, Fire, Frost, Verdant and Thunder hits", ChatFormatting.GRAY),
					text("leave a mark on the target for " + (AuraConfig.REACTION_MARK_TICKS / 20) + "s.", ChatFormatting.GRAY),
					text("Hit a marked enemy with the right element", ChatFormatting.GRAY),
					text("and the reaction goes off, using the mark up.", ChatFormatting.GRAY),
					text("Wind sets reactions off but leaves no mark.", ChatFormatting.GRAY),
					text("Enemies only; a reaction has a short cooldown", ChatFormatting.DARK_GRAY),
					text("per target.", ChatFormatting.DARK_GRAY)), false);
			AuraType mine = data.aura;
			for (int i = 0; i < reactions.length && i < SPOTS.length; i++) {
				var r = reactions[i];
				AuraType trigger = r.triggerAura();
				boolean yours = mine != null && mine == trigger;
				List<Component> lore = new ArrayList<>();
				lore.add(Component.literal("Needs: ").withStyle(ChatFormatting.GRAY)
						.append(Component.literal(r.markName()).withStyle(s -> s.withColor(r.markRgb()))));
				lore.add(Component.literal("Then hit with: ").withStyle(ChatFormatting.GRAY)
						.append(Component.literal(trigger.displayName).withStyle(trigger.color)));
				lore.add(text(r.effect(), ChatFormatting.WHITE));
				if (yours) lore.add(text("Your aura sets this off.", ChatFormatting.GREEN));
				if (!r.enabled() || !AuraConfig.REACTION_ENABLED) lore.add(text("Switched off on this server.", ChatFormatting.RED));
				slots[SPOTS[i]] = icon(iconFor(r), Component.literal(r.symbol() + " " + r.displayName).withStyle(s -> s.withColor(r.rgb()).withBold(true)), lore, yours);
			}
			if (mine != null) {
				String leaves = com.toast.aurapoints.ability.Reactions.markLeftBy(mine);
				slots[40] = icon(auraStack(mine), auraName(mine), List.of(
						text(leaves != null ? "Your hits leave: " + leaves : "Your hits leave no mark,", leaves != null ? ChatFormatting.AQUA : ChatFormatting.GRAY),
						text(leaves != null ? "so allies' elements can react to them." : "but they set off reactions.", ChatFormatting.GRAY)), false);
			}
			bar(slots, true);
		}

		@Override
		void click(ServerPlayer player, AuraPlayerData data, int slot) {
			barClick(player, slot);
		}
	}

	/** Elemental relics (ability/Relics): every relic with its echo, the ones you wear glowing, and a buy button. */
	static final class RelicPage extends Page {
		static final int[] SPOTS = {19, 20, 21, 22, 23, 28, 29, 30, 31, 32};
		static final int BUY = 25, REROLL = 34;

		@Override
		Component title(ServerPlayer player) {
			return Component.literal("Relics");
		}

		@Override
		void fill(ServerPlayer player, AuraPlayerData data, ItemStack[] slots) {
			var worn = com.toast.aurapoints.ability.Relics.scan(player);
			slots[4] = icon(Items.AMETHYST_CLUSTER, text("Elemental relics", ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD), List.of(
					text("Wear one in an accessory slot (next to", ChatFormatting.GRAY),
					text("your armor). Up to " + com.toast.aurapoints.ability.Relics.maxEquipped() + " different ones count;", ChatFormatting.GRAY),
					text("your own aura's relic does nothing.", ChatFormatting.GRAY),
					text("Found in dungeon and temple chests and rifts.", ChatFormatting.DARK_GRAY)), false);
			var auras = com.toast.aurapoints.ability.Relics.AURAS;
			for (int i = 0; i < auras.size() && i < SPOTS.length; i++) {
				var a = auras.get(i);
				ItemStack s = com.toast.aurapoints.ability.Relics.stack(a);
				boolean on = worn.contains(a);
				List<Component> lore = new ArrayList<>();
				lore.add(text(com.toast.aurapoints.ability.Relics.describe(a), ChatFormatting.GRAY));
				if (on) lore.add(text("Wearing it", ChatFormatting.GREEN));
				else if (a == data.aura) lore.add(text("Your own aura: no effect for you", ChatFormatting.DARK_GRAY));
				slots[SPOTS[i]] = icon(s.getItem(), text(com.toast.aurapoints.ability.Relics.name(a), a.color), lore, on);
			}
			slots[BUY] = icon(Items.EMERALD, text("Buy a random relic", ChatFormatting.GREEN), List.of(
					text(AuraConfig.RELIC_SHOP_COST + " Aura, never your own aura's.", ChatFormatting.GRAY),
					text("Click: buy", ChatFormatting.YELLOW)), false);
			slots[REROLL] = icon(Items.GRINDSTONE, text("Reroll the relic in your hand", ChatFormatting.AQUA), List.of(
					text(AuraConfig.RELIC_REROLL_COST + " Aura: trade it for a different one.", ChatFormatting.GRAY),
					text("Click: reroll", ChatFormatting.YELLOW)), false);
			bar(slots, true);
		}

		@Override
		void click(ServerPlayer player, AuraPlayerData data, int slot) {
			if (barClick(player, slot)) return;
			if (slot == BUY) run(player, "aura relic buy");
			else if (slot == REROLL) run(player, "aura relic reroll");
		}
	}

	/**
	 * Loadouts (ability/Loadouts): the presets on top (click one to switch), the keys of the one you have
	 * on below (click two keys to swap them), and under each key its tap/sneak swap. Every click runs the
	 * same /aura loadout command a player could type, so the rules (combat, duels, trial) apply.
	 */
	static final class LoadoutPage extends Page {
		static final int[] PRESETS = {11, 13, 15}, KEYS = {29, 31, 33}, CASTS = {38, 40, 42};
		/** The first key clicked for a swap (-1 = none). */
		int picked = -1;

		@Override
		Component title(ServerPlayer player) {
			return Component.literal("Loadouts");
		}

		@Override
		void fill(ServerPlayer player, AuraPlayerData data, ItemStack[] slots) {
			if (data.aura == null) return;
			var list = data.loadouts.getOrDefault(data.aura, List.of());
			int active = list.isEmpty() ? 0 : data.activeLoadout.getOrDefault(data.aura, 0);
			slots[4] = icon(Items.ARMOR_STAND, text("Loadouts · " + data.aura.displayName, ChatFormatting.AQUA, ChatFormatting.BOLD), List.of(
					text("Click a preset to switch (not in combat,", ChatFormatting.GRAY),
					text("a duel, a match or the trial).", ChatFormatting.GRAY),
					text("Click two keys to swap their abilities.", ChatFormatting.GRAY),
					text("Rename: /aura loadout name <name>", ChatFormatting.DARK_GRAY)), false);
			for (int i = 0; i < PRESETS.length && i < AuraConfig.LOADOUT_MAX; i++) {
				boolean on = i == active;
				String name = i < list.size() ? list.get(i).name : "Loadout " + (i + 1);
				slots[PRESETS[i]] = icon(on ? Items.LIME_BANNER : i < list.size() ? Items.WHITE_BANNER : Items.GRAY_BANNER,
						text(name, on ? ChatFormatting.GREEN : ChatFormatting.WHITE), List.of(
								text(on ? "On now" : i < list.size() ? "Click: switch to it" : "Click: new, a copy of the one on now",
										on ? ChatFormatting.GREEN : ChatFormatting.YELLOW)), on);
			}
			var keys = com.toast.aurapoints.ability.Loadouts.keySlots(data);
			for (int i = 0; i < keys.size() && i < KEYS.length; i++) {
				AuraAbilities.Ability a = keys.get(i);
				boolean sel = picked == i;
				slots[KEYS[i]] = icon(sel ? Items.ENCHANTED_BOOK : Items.BOOK, text("Ability " + (i + 1) + ": " + a.displayName, sel ? ChatFormatting.GOLD : ChatFormatting.WHITE),
						List.of(text(sel ? "Now click another key to swap" : "Click, then another key: swap them", ChatFormatting.YELLOW)), sel);
				String sneakName = com.toast.aurapoints.ability.Casts.variantName(a, data.aura, com.toast.aurapoints.ability.CastMode.SNEAK);
				if (sneakName == null) continue;
				boolean swapped = com.toast.aurapoints.ability.Loadouts.swapped(data, a);
				slots[CASTS[i]] = icon(swapped ? Items.REDSTONE_TORCH : Items.LEVER, text(swapped ? "Casts swapped" : "Casts normal", swapped ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY), List.of(
						text("Tap: " + (swapped ? sneakName : a.displayName), ChatFormatting.WHITE),
						text("Sneak + key: " + (swapped ? a.displayName : sneakName), ChatFormatting.WHITE),
						text("Click: swap them", ChatFormatting.YELLOW)), swapped);
			}
			slots[44] = icon(Items.BARRIER, text("Reset keys and casts", ChatFormatting.RED), List.of(
					text("Back to the aura's own order.", ChatFormatting.GRAY)), false);
			bar(slots, true);
		}

		@Override
		void click(ServerPlayer player, AuraPlayerData data, int slot) {
			if (barClick(player, slot) || data.aura == null) return;
			for (int i = 0; i < PRESETS.length; i++) {
				if (PRESETS[i] == slot) {
					run(player, "aura loadout use " + (i + 1));
					return;
				}
			}
			for (int i = 0; i < KEYS.length; i++) {
				if (KEYS[i] != slot || i >= com.toast.aurapoints.ability.Loadouts.keySlots(data).size()) continue;
				if (picked < 0) picked = i;
				else {
					if (picked != i) run(player, "aura loadout swap " + (picked + 1) + " " + (i + 1));
					picked = -1;
				}
				return;
			}
			for (int i = 0; i < CASTS.length; i++) {
				if (CASTS[i] == slot) {
					run(player, "aura loadout cast " + (i + 1));
					return;
				}
			}
			if (slot == 44) {
				run(player, "aura loadout reset");
			}
		}

	}

	/** The Training Hall's daily challenge cards (arena/TrainerCards) and what the trainer does. */
	static final class TrainerPage extends Page {
		static final int[] SPOTS = {20, 22, 24};

		@Override
		Component title(ServerPlayer player) {
			return Component.literal("Training cards");
		}

		@Override
		void fill(ServerPlayer player, AuraPlayerData data, ItemStack[] slots) {
			slots[4] = icon(Items.TARGET, text("Combo trainer", ChatFormatting.AQUA, ChatFormatting.BOLD), List.of(
					text("In the Training Hall the dummy you hit shows", ChatFormatting.GRAY),
					text("your chains, reactions, casts and combo.", ChatFormatting.GRAY),
					text("ROTATION kiosk: 30 s, scored on damage", ChatFormatting.GRAY),
					text("plus chains, reactions and different casts.", ChatFormatting.GRAY),
					text("Cards count with your cooldowns on.", ChatFormatting.DARK_GRAY)), false);
			var cards = com.toast.aurapoints.arena.TrainerCards.cards(player);
			for (int i = 0; i < cards.size() && i < SPOTS.length; i++) {
				boolean done = com.toast.aurapoints.arena.TrainerCards.done(player, i);
				List<Component> lore = new ArrayList<>(wrap(cards.get(i).text(), 36, done ? ChatFormatting.DARK_GRAY : ChatFormatting.WHITE));
				lore.add(text(done ? "Done today" : com.toast.aurapoints.arena.TrainerCards.progressText(player, i), done ? ChatFormatting.GREEN : ChatFormatting.DARK_AQUA));
				lore.add(text("+" + AuraConfig.TRAINING_CARD_AURA + " Aura", ChatFormatting.LIGHT_PURPLE));
				slots[SPOTS[i]] = icon(done ? Items.LIME_DYE : switch (cards.get(i).kind()) {
					case CHAIN -> Items.CHAIN;
					case CAST -> Items.BLAZE_ROD;
					case COMBO -> Items.FIREWORK_ROCKET;
					case DAMAGE -> Items.IRON_SWORD;
				}, text("Card " + (i + 1), done ? ChatFormatting.GREEN : ChatFormatting.GOLD), lore, done);
			}
			slots[40] = icon(Items.GOLD_NUGGET, text("All three: +" + AuraConfig.TRAINING_CARDS_BONUS + " Aura", ChatFormatting.GOLD), List.of(
					text("New cards every day, for the aura you hold.", ChatFormatting.GRAY)), false);
			bar(slots, true);
		}

		@Override
		void click(ServerPlayer player, AuraPlayerData data, int slot) {
			barClick(player, slot);
		}
	}

	/** What's new: the last few changelog entries, the ones you have not looked at yet glow. Opening it marks them seen. */
	static final class NewsPage extends Page {
		static final int[] SPOTS = {20, 21, 22, 23, 24};
		static final int MINE = 40;
		/** What the player had seen when the page opened (opening marks everything seen, the glow still shows what was new). */
		private String seenBefore = "";
		/** 5.70 (X9): only the lines about your aura, its branch and its abilities. */
		private boolean mine = false;

		@Override
		Component title(ServerPlayer player) {
			return Component.literal(mine ? "What's new for my aura" : "What's new");
		}

		/** Words that make a changelog line about this player's aura: its name, its branch, its abilities. */
		private static List<String> words(AuraPlayerData data) {
			List<String> out = new ArrayList<>();
			if (data.aura == null) return out;
			out.add(data.aura.displayName);
			var branch = com.toast.aurapoints.ability.Branch.current(data);
			if (branch != null) out.add(branch.displayName);
			for (AuraAbilities.Ability a : data.aura.abilities(branch)) out.add(a.displayName);
			AuraAbilities.Ability ult = com.toast.aurapoints.ability.Ultimates.of(data.aura, branch);
			if (ult != null) out.add(ult.displayName);
			return out;
		}

		/** Up to SPOTS entries: all of them, or (mine) only the entries with a line about the aura, only those lines. */
		private List<com.toast.aurapoints.Changelog.View> entries(AuraPlayerData data) {
			if (!mine) return com.toast.aurapoints.Changelog.recent(SPOTS.length);
			List<String> words = words(data);
			List<com.toast.aurapoints.Changelog.View> out = new ArrayList<>();
			for (var e : com.toast.aurapoints.Changelog.recent(200)) {
				List<String> hits = e.points().stream().filter(pt -> words.stream().anyMatch(pt::contains)).toList();
				if (!hits.isEmpty()) out.add(new com.toast.aurapoints.Changelog.View(e.version(), hits));
				if (out.size() >= SPOTS.length) break;
			}
			return out;
		}

		@Override
		void fill(ServerPlayer player, AuraPlayerData data, ItemStack[] slots) {
			slots[4] = icon(Items.KNOWLEDGE_BOOK, text("Aura Points - What's New", ChatFormatting.GOLD, ChatFormatting.BOLD), List.of(
					text(mine ? "Updates that touched your aura." : "The latest updates, newest first.", ChatFormatting.GRAY),
					text("Glowing = new since you last looked.", ChatFormatting.DARK_GRAY)), false);
			var entries = entries(data);
			for (int i = 0; i < entries.size(); i++) {
				var e = entries.get(i);
				boolean fresh = com.toast.aurapoints.Changelog.isNew(seenBefore, e.version());
				List<Component> lore = new ArrayList<>();
				for (String point : e.points()) lore.addAll(wrap("• " + point, 38, ChatFormatting.WHITE));
				if (fresh) lore.add(text("New since you last looked", ChatFormatting.GREEN));
				slots[SPOTS[i]] = icon(i == 0 ? Items.WRITTEN_BOOK : Items.PAPER, text(e.version(), ChatFormatting.AQUA, ChatFormatting.BOLD), lore, fresh);
			}
			if (mine && entries.isEmpty()) slots[22] = icon(Items.PAPER, text("Nothing about your aura yet", ChatFormatting.GRAY), List.of(), false);
			slots[31] = icon(Items.BOOK, text("Older updates", ChatFormatting.GRAY), List.of(
					text("Type /changelog for the list in chat.", ChatFormatting.DARK_GRAY)), false);
			if (data.aura != null) {
				slots[MINE] = icon(mine ? new ItemStack(Items.LIME_DYE) : auraStack(data.aura), text(mine ? "Showing: my aura only" : "Only my aura", ChatFormatting.AQUA),
						mine ? List.of(text("Click: every update again", ChatFormatting.YELLOW))
								: List.of(text("Only the updates and lines about", ChatFormatting.GRAY),
										text(data.aura.displayName + ", your branch and abilities.", ChatFormatting.GRAY),
										text("Click: filter", ChatFormatting.YELLOW)), mine);
			}
			bar(slots, true);
		}

		@Override
		void opened(ServerPlayer player, AuraPlayerData data) {
			seenBefore = data.changelogSeen;
			com.toast.aurapoints.Changelog.markSeen(player, data);
		}

		@Override
		void click(ServerPlayer player, AuraPlayerData data, int slot) {
			if (slot == MINE && data.aura != null) {
				mine = !mine;
				pageSound(player);
				return; // the menu refills itself after a click
			}
			barClick(player, slot);
		}
	}

	/** Aura Rifts and the Relic Trials, two lines each (5.70). */
	static final class RiftsPage extends Page {
		@Override
		Component title(ServerPlayer player) {
			return Component.literal("Rifts & Trials");
		}

		@Override
		void opened(ServerPlayer player, AuraPlayerData data) {
			Tutorial.visited(player, data, Tutorial.Step.RIFTS);
		}

		private static ItemStack trial(Item item, String name, String how, String twist) {
			List<Component> lore = new ArrayList<>(wrap(how, 38, ChatFormatting.GRAY));
			lore.addAll(wrap(twist, 38, ChatFormatting.DARK_AQUA));
			return icon(item, text(name, ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD), lore, false);
		}

		@Override
		void fill(ServerPlayer player, AuraPlayerData data, ItemStack[] slots) {
			List<Component> head = new ArrayList<>(wrap("Now and then a Rift Gate tears open near a player (announced in chat). Step in, alone or with up to "
					+ (AuraConfig.RIFT_MAX_PLAYERS - 1) + " others: a realm with an altar and four trial islands.", 38, ChatFormatting.GRAY));
			head.addAll(wrap("Each solved trial frees a Relic Shard. Four shards on the altar forge the relic - and wake its guardian.", 38, ChatFormatting.GRAY));
			head.add(text("Mistakes are strikes; the third one hurts.", ChatFormatting.DARK_GRAY));
			head.add(text("Leave a run: /aura rift leave", ChatFormatting.DARK_GRAY));
			slots[4] = icon(com.toast.aurapoints.item.Icons.tome("rifts"), text("Aura Rifts", ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD), head, false);
			slots[19] = trial(Items.BRUSH, "Resonance Dig", "Sound the pylons: tiles lit at the right distance point to the shard. Probe tiles, then dig.",
					"A cursed tile collapses into a pit of mobs.");
			slots[20] = trial(Items.ECHO_SHARD, "Hall of Echoes", "Cross a floor where only one hidden path holds. With friends, the Seer sees it and calls it out.",
					"Alone, an echo shows the path for a moment.");
			slots[21] = trial(Items.BELL, "Choir of Bells", "The choir sings a song on four bell towers; ring it back. In a group each hears only some bells.",
					"Hard: backwards. Extreme: skip the false notes.");
			slots[22] = trial(Items.LECTERN, "Glyph Vault", "Two sealed rooms: the Operator turns rune pillars, the Readers find which rule is true. Talk!",
					"Alone, a lever swaps you between the rooms.");
			slots[23] = trial(Items.PRISMARINE_CRYSTALS, "Prism Chamber", "Turn mirrors to lead the beam, tint it with prisms and feed each receiver its colour, in order.",
					"A wrong receiver overloads in 5 s: a strike.");
			slots[24] = trial(Items.CHISELED_STONE_BRICKS, "Weeping Statues", "Carry four sigils to the altar. Statues only move while nobody looks at them.",
					"Watchers hold their gaze while carriers walk.");
			slots[25] = trial(Items.ELYTRA, "Skyward Rings", "Lent wings, a wind cannon and a ring course in the sky: fly through rings, land with the score.",
					"Always a trial in Wind, Light and Thunder rifts.");
			List<Component> boss = new ArrayList<>(wrap("A stone colossus in the aura's colours with the relic in its chest. Five phases: it hurls its arm, "
					+ "sheds shards, sweeps a Core Beam (jump it) and makes a last stand at 10%.", 38, ChatFormatting.GRAY));
			boss.add(text("Lethal hits knock you out for a while.", ChatFormatting.DARK_AQUA));
			slots[31] = icon(com.toast.aurapoints.item.Icons.tome("relics"), text("The Relic Warden", ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD), boss, false);
			slots[40] = icon(Items.EMERALD, text("Rewards", ChatFormatting.GREEN), List.of(
					text(AuraConfig.RIFT_ROOM_AURA + " Aura per trial, " + AuraConfig.RIFT_BOSS_AURA + " for the Warden", ChatFormatting.GREEN),
					text("Mastery XP, and the relic itself", ChatFormatting.GRAY),
					text("(always on your first clear of an aura).", ChatFormatting.GRAY)), false);
			bar(slots, true);
		}

		@Override
		void click(ServerPlayer player, AuraPlayerData data, int slot) {
			barClick(player, slot);
		}
	}

	/** True if the player may run this command (permissions included): buttons for commands only some may use. */
	static boolean canRun(ServerPlayer player, String command) {
		var parse = player.getServer().getCommands().getDispatcher().parse(command, player.createCommandSourceStack());
		return !parse.getReader().canRead() && parse.getExceptions().isEmpty() && parse.getContext().getCommand() != null;
	}

	/** Shrines, local storms and relics: what's out in the world (5.70). */
	static final class WorldPage extends Page {
		static final int SHRINES = 20, STORMS = 22, RELICS = 24, RIFTS = 31;

		@Override
		Component title(ServerPlayer player) {
			return Component.literal("The World");
		}

		@Override
		void fill(ServerPlayer player, AuraPlayerData data, ItemStack[] slots) {
			slots[4] = icon(com.toast.aurapoints.item.Icons.tome("shrines"), text("The World", ChatFormatting.GREEN, ChatFormatting.BOLD), List.of(
					text("What your aura finds out there.", ChatFormatting.GRAY)), false);
			if (AuraConfig.SHRINE_ENABLED) {
				List<Component> lore = new ArrayList<>(wrap("Ruined shrines wait all over the overworld. Bring the repair materials to the core to rebuild one, "
						+ "then channel and pay Aura to attune it to your FTB team and your aura.", 38, ChatFormatting.GRAY));
				lore.addAll(wrap("Nearby your team deals +" + Math.round(AuraConfig.SHRINE_TEAM_DAMAGE * 100) + "% damage (more for its own aura). "
						+ "Its power fades by the day: top it up with Aura. A rival at the core drains it.", 38, ChatFormatting.DARK_AQUA));
				if (canRun(player, "aura shrine list")) lore.add(text("Click: your shrines", ChatFormatting.YELLOW));
				slots[SHRINES] = icon(com.toast.aurapoints.item.Icons.tome("shrines"), text("Shrines", ChatFormatting.GOLD, ChatFormatting.BOLD), lore, false);
			}
			if (AuraConfig.STORM_ENABLED) {
				List<Component> lore = new ArrayList<>(wrap("A few storms drift over the overworld, one kind per aura. Inside, that aura deals +"
						+ Math.round(AuraConfig.STORM_DAMAGE_BONUS * 100) + "% damage with " + Math.round(AuraConfig.STORM_COOLDOWN_CUT * 100)
						+ "% shorter cooldowns, and everything carries the storm's mark for reactions.", 38, ChatFormatting.GRAY));
				for (var t : com.toast.aurapoints.weather.StormType.values()) {
					lore.add(Component.literal(t.displayName + ": " + t.aura.displayName + (t.nightOnly ? " (night)" : "")).withStyle(st -> st.withColor(t.rgb)));
				}
				if (canRun(player, "aura storm where")) lore.add(text("Click: where are they now?", ChatFormatting.YELLOW));
				slots[STORMS] = icon(com.toast.aurapoints.item.Icons.tome("weather"), text("Local Storms", ChatFormatting.AQUA, ChatFormatting.BOLD), lore, false);
			}
			if (AuraConfig.RELIC_ENABLED) {
				slots[RELICS] = icon(com.toast.aurapoints.item.Icons.tome("relics"), text("Elemental Relics", ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD), List.of(
						text("Wear another aura's relic for a", ChatFormatting.GRAY),
						text("small echo of its passives. Found in", ChatFormatting.GRAY),
						text("chests and rifts, or bought.", ChatFormatting.GRAY),
						text("Click: all relics", ChatFormatting.YELLOW)), false);
			}
			slots[RIFTS] = icon(com.toast.aurapoints.item.Icons.tome("rifts"), text("Rifts & Trials", ChatFormatting.LIGHT_PURPLE), List.of(
					text("Click: how rifts work", ChatFormatting.YELLOW)), false);
			bar(slots, true);
		}

		@Override
		void click(ServerPlayer player, AuraPlayerData data, int slot) {
			if (barClick(player, slot)) return;
			switch (slot) {
				case SHRINES -> {
					if (canRun(player, "aura shrine list")) {
						player.closeContainer();
						run(player, "aura shrine list");
					}
				}
				case STORMS -> {
					if (canRun(player, "aura storm where")) {
						player.closeContainer();
						run(player, "aura storm where");
					}
				}
				case RELICS -> {
					if (AuraConfig.RELIC_ENABLED && data.aura != null) {
						pageSound(player);
						open(player, new RelicPage());
					}
				}
				case RIFTS -> {
					pageSound(player);
					open(player, new RiftsPage());
				}
				default -> {
				}
			}
		}
	}

	/** The seven team combos (5.70): your ability through an ally's zone. */
	static final class CombosPage extends Page {
		@Override
		Component title(ServerPlayer player) {
			return Component.literal("Team combos");
		}

		private static ItemStack combo(Item item, String name, String recipe, String does) {
			List<Component> lore = new ArrayList<>();
			lore.add(text(recipe, ChatFormatting.GOLD));
			lore.addAll(wrap(does, 38, ChatFormatting.GRAY));
			return icon(item, text(name, ChatFormatting.WHITE, ChatFormatting.BOLD), lore, false);
		}

		@Override
		void fill(ServerPlayer player, AuraPlayerData data, ItemStack[] slots) {
			List<Component> head = new ArrayList<>(wrap("Some abilities leave a zone for a moment: fire (Heat Wave embers, a Fireball's flames, the held Fire Bending orb), "
					+ "the held Abyssal Bubble, poison clouds. When an ALLY's ability (same FTB party or arena side) passes through it, the zone turns into a combo.", 38, ChatFormatting.GRAY));
			if (AuraConfig.COMBO_AURA_REWARD > 0) head.add(text(AuraConfig.COMBO_AURA_REWARD + " Aura each when it hits (outside the arena)", ChatFormatting.GREEN));
			slots[4] = icon(com.toast.aurapoints.item.Icons.tome("combos"), text("Team combos", ChatFormatting.GOLD, ChatFormatting.BOLD), head, false);
			slots[19] = combo(Items.BLAZE_POWDER, "Fire Tornado", "Fire + a Wind burst", "Pulls in, burns, then flings everyone out.");
			slots[20] = combo(Items.LIGHTNING_ROD, "Electrified Bubble", "Bubble + Thunder", "Zaps and paralyzes everyone inside.");
			slots[21] = combo(Items.WIND_CHARGE, "Toxic Gale", "Poison cloud + a Wind burst", "The cloud is blown along as a moving wall of poison.");
			slots[22] = combo(Items.BLUE_ICE, "Glacier", "Bubble + Ice Spike", "Everyone inside frozen solid, then it shatters.");
			slots[23] = combo(Items.MAGMA_BLOCK, "Magma Field", "Fire + Earth's Quake", "Molten ground that slows and burns.");
			slots[24] = combo(Items.CAULDRON, "Boiling Bubble", "Bubble + Fire", "Scalding steam: burns and blinds.");
			slots[25] = combo(Items.PRISMARINE_CRYSTALS, "Prism Burst", "Bubble + Prism Beam", "The beam splits into rays at the enemies around.");
			slots[31] = icon(com.toast.aurapoints.item.Icons.tome("reactions"), text("Reactions", ChatFormatting.GOLD), List.of(
					text("Not the same: reactions need no ally,", ChatFormatting.GRAY),
					text("just two elements on one target.", ChatFormatting.GRAY),
					text("Click: all reactions", ChatFormatting.YELLOW)), false);
			bar(slots, true);
		}

		@Override
		void click(ServerPlayer player, AuraPlayerData data, int slot) {
			if (slot == 31) {
				pageSound(player);
				open(player, new ReactionsPage());
				return;
			}
			barClick(player, slot);
		}
	}

	/** The Settings page heard back from the client (RiftInputPacket.OPTS): shows the new states if it is still open. */
	public static void onClientOptions(ServerPlayer player, int mask) {
		if (player.containerMenu instanceof BookMenu menu && menu.page instanceof SettingsPage settings) {
			settings.clientMask = mask;
			menu.refresh();
		}
	}

	/**
	 * Only the settings of the aura you hold now (5.79.4): Shadow self-hide + Night Vision, Verdant Bloom, Wind's
	 * shader-safe wind charges, the Mage's staff light, the Chronomancer's Time Skip options, the Warden's Slateskin
	 * screen. Server toggles run their /aura command; client options live in the player's aurapoints-client.toml, so the
	 * page asks the client for them (FxPacket.CLIENT_OPTS) and switches them there. Everything else: the HUD button.
	 */
	static final class SettingsPage extends Page {
		static final int HUD = 40;

		/** The client's options as a bit mask per BookClientOpt; -1 = not heard yet (in flight, or an older client). */
		int clientMask = -1;
		/** What each slot of the last fill does. */
		private final java.util.Map<Integer, java.util.function.Consumer<ServerPlayer>> actions = new java.util.HashMap<>();

		private record Entry(ItemStack stack, java.util.function.Consumer<ServerPlayer> click) {
		}

		@Override
		Component title(ServerPlayer player) {
			return Component.literal("Settings");
		}

		@Override
		void opened(ServerPlayer player, AuraPlayerData data) {
			Tutorial.visited(player, data, Tutorial.Step.SETTINGS);
			if (!com.toast.aurapoints.shim.Platform.get().isFakePlayer(player))
				com.toast.aurapoints.network.NetworkHandler.sendFx(player, com.toast.aurapoints.network.FxPacket.CLIENT_OPTS, 0, "");
		}

		private static ItemStack toggle(boolean on, String name, String what, String where) {
			List<Component> lore = new ArrayList<>(wrap(what, 38, ChatFormatting.GRAY));
			lore.add(text(where, ChatFormatting.DARK_GRAY));
			lore.add(text("Click to switch", ChatFormatting.YELLOW));
			return icon(on ? Items.LIME_DYE : Items.GRAY_DYE, text(name + ": " + (on ? "ON" : "OFF"), on ? ChatFormatting.GREEN : ChatFormatting.GRAY), lore, false);
		}

		private Entry server(boolean on, String name, String what, String command) {
			return new Entry(toggle(on, name, what, "Saved on the server"), p -> run(p, command));
		}

		private Entry client(com.toast.aurapoints.config.BookClientOpt opt) {
			ItemStack stack;
			if (clientMask < 0) {
				List<Component> lore = new ArrayList<>(wrap(opt.what, 38, ChatFormatting.GRAY));
				lore.add(text("Asking your game... (needs Aura Points", ChatFormatting.DARK_GRAY));
				lore.add(text("5.79.4 or newer on your side)", ChatFormatting.DARK_GRAY));
				stack = icon(Items.LIGHT_GRAY_DYE, text(opt.label + ": ?", ChatFormatting.GRAY), lore, false);
			} else {
				stack = toggle((clientMask & opt.bit()) != 0, opt.label, opt.what, "Saved on this computer");
			}
			return new Entry(stack, p -> {
				if (clientMask >= 0) clientMask ^= opt.bit(); // shown at once; the client's answer confirms it
				com.toast.aurapoints.network.NetworkHandler.sendFx(p, com.toast.aurapoints.network.FxPacket.CLIENT_OPTS, 1, opt.id);
			});
		}

		/** What the held aura (and branch) can set, in page order. */
		private List<Entry> entries(AuraPlayerData data) {
			List<Entry> out = new ArrayList<>();
			if (data.aura == null) return out;
			var branch = com.toast.aurapoints.ability.Branch.current(data);
			switch (data.aura) {
				case SHADOW -> {
					out.add(server(data.selfHide, "Self-hide", "Hide your own body and armor in third person while cloaked", "aura selfhide"));
					out.add(server(data.nightVisionOn, "Night Vision", "Nightstalker's Night Vision in the dark", "aura nightvision"));
				}
				case VERDANT -> out.add(server(data.bloomOn, "Bloom", "Sneak to make plants grow around you", "aura bloom"));
				case WIND -> out.add(client(com.toast.aurapoints.config.BookClientOpt.SHADER_SAFE_WIND_CHARGES));
				case MAGE -> {
					int look = com.toast.aurapoints.ability.Mage.staffLook(branch);
					ItemStack staff = new ItemStack(com.toast.aurapoints.AuraPoints.APPRENTICE_WAND.get());
					if (look > 0) staff.set(DataComponents.CUSTOM_MODEL_DATA, new net.minecraft.world.item.component.CustomModelData(look));
					String name = branch == com.toast.aurapoints.ability.Branch.WARDEN ? "Whip light" : "Staff light";
					out.add(new Entry(icon(staff, text(name, ChatFormatting.AQUA), List.of(
							text("Colour and brightness of its light,", ChatFormatting.GRAY),
							text("with and without shaders.", ChatFormatting.GRAY),
							text("Same as /stafflight. Click: open", ChatFormatting.YELLOW)), false), p -> {
						p.closeContainer();
						com.toast.aurapoints.network.NetworkHandler.sendFx(p, com.toast.aurapoints.network.FxPacket.CLIENT_OPTS, 2, String.valueOf(look));
					}));
					out.add(client(com.toast.aurapoints.config.BookClientOpt.SHADER_STAFF_LIGHT));
					if (branch == com.toast.aurapoints.ability.Branch.CHRONOMANCER) {
						out.add(client(com.toast.aurapoints.config.BookClientOpt.CHRONO_AFTERIMAGES));
						out.add(client(com.toast.aurapoints.config.BookClientOpt.CHRONO_AFTERIMAGES_FIRST_PERSON));
						out.add(client(com.toast.aurapoints.config.BookClientOpt.TIME_SKIP_SCREEN));
						out.add(client(com.toast.aurapoints.config.BookClientOpt.TIME_SKIP_MUFFLE));
					} else if (branch == com.toast.aurapoints.ability.Branch.WARDEN) {
						out.add(client(com.toast.aurapoints.config.BookClientOpt.SLATESKIN_SCREEN));
					} else if (branch == com.toast.aurapoints.ability.Branch.BLACK_MAGE) {
						out.add(client(com.toast.aurapoints.config.BookClientOpt.BLACK_GHOST_SCREEN));
						out.add(client(com.toast.aurapoints.config.BookClientOpt.CORRUPTION_SCREEN));
					} else if (branch == com.toast.aurapoints.ability.Branch.ELEMENTALIST) {
						out.add(client(com.toast.aurapoints.config.BookClientOpt.ELEMENT_RUNES));
						out.add(client(com.toast.aurapoints.config.BookClientOpt.ELEMENT_TOME_HELD));
						out.add(client(com.toast.aurapoints.config.BookClientOpt.ELEMENT_TOME_ORBIT_FIRST_PERSON));
					}
				}
				default -> {
				}
			}
			return out;
		}

		/** Slots for n entries: rows of up to 7 from row 3, centred; up to 4 in a row get a gap between them. */
		static int[] spots(int n) {
			int[] at = new int[n];
			for (int i = 0, row = 0; i < n; row++) {
				int k = Math.min(7, n - i), centre = 22 + row * 9;
				for (int j = 0; j < k; j++, i++) at[i] = k <= 4 ? centre - (k - 1) + 2 * j : centre - k / 2 + j;
			}
			return at;
		}

		@Override
		void fill(ServerPlayer player, AuraPlayerData data, ItemStack[] slots) {
			actions.clear();
			List<Entry> list = entries(data);
			var branch = com.toast.aurapoints.ability.Branch.current(data);
			List<Component> head = new ArrayList<>();
			if (data.aura == null) {
				head.add(text("No aura yet: roll one, and its", ChatFormatting.GRAY));
				head.add(text("settings show up here.", ChatFormatting.GRAY));
			} else {
				head.add(text("Only what your aura" + (branch != null ? " and branch" : "") + " uses.", ChatFormatting.GRAY));
				if (branch != null) head.add(text("Branch: " + branch.displayName, branch.color));
				if (list.isEmpty()) head.add(text("Nothing to set for this aura.", ChatFormatting.GRAY));
			}
			head.add(text("Ability keys: Options > Controls > Aura Points", ChatFormatting.DARK_GRAY));
			slots[4] = icon(auraStack(data.aura), data.aura == null ? text("Settings", ChatFormatting.WHITE)
					: Component.literal("Settings · ").withStyle(ChatFormatting.WHITE).append(auraName(data.aura)), head, false);
			int[] at = spots(list.size());
			for (int i = 0; i < at.length && at[i] < 45; i++) {
				slots[at[i]] = list.get(i).stack();
				actions.put(at[i], list.get(i).click());
			}
			slots[HUD] = icon(com.toast.aurapoints.item.Icons.tome("general"), text("HUD & client options", ChatFormatting.AQUA), List.of(
					text("Move the HUD, pick a preset, see a", ChatFormatting.GRAY),
					text("live preview; every client option.", ChatFormatting.GRAY),
					text("Same as /aurahud. Click: open", ChatFormatting.YELLOW)), false);
			bar(slots, true);
		}

		@Override
		void click(ServerPlayer player, AuraPlayerData data, int slot) {
			if (barClick(player, slot)) return;
			if (slot == HUD) {
				player.closeContainer();
				com.toast.aurapoints.network.NetworkHandler.sendFx(player, com.toast.aurapoints.network.FxPacket.OPEN_HUD, 0, "");
				return;
			}
			var action = actions.get(slot);
			if (action != null) action.accept(player);
		}
	}
}
