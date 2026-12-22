package com.toast.aurapoints;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.CastMode;
import com.toast.aurapoints.ability.Fate;
import com.toast.aurapoints.ability.FateCards;
import com.toast.aurapoints.ability.FateMore;
import com.toast.aurapoints.ability.FateCards.Card;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * DEV ONLY (aurapoints.devtest): /auradev fate - every card of Fate thrown at a husk and played by a fake player, and that nothing
 * stays behind. Logs [fatetest] lines with "(must be X)". /auradev fateset: the aura for whoever runs it.
 * /auradev fatecard CARD MODE: that card in the hand, a target in front, used half a second later (tap, sneak, slam).
 */
final class FateDevTest {

	private FateDevTest() {
	}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4))
				.then(Commands.literal("fate").executes(ctx -> {
					run(ctx.getSource().getServer());
					return 1;
				}))
				.then(Commands.literal("fatemore").executes(ctx -> {
					more(ctx.getSource().getServer());
					return 1;
				}))
				.then(Commands.literal("fatekeys").executes(ctx -> {
					keys(ctx.getSource().getServer());
					return 1;
				}))
				.then(Commands.literal("fatetalent").executes(ctx -> {
					talents(ctx.getSource().getServer());
					return 1;
				}))
				.then(Commands.literal("faterules").executes(ctx -> {
					rules(ctx.getSource().getServer());
					return 1;
				}))
				.then(Commands.literal("fatechains").executes(ctx -> {
					chains(ctx.getSource().getServer());
					return 1;
				}))
				.then(Commands.literal("faterule").then(Commands.argument("rule", StringArgumentType.word()).executes(ctx ->
						rule(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "rule")))))
				.then(Commands.literal("fatekey").then(Commands.argument("key", StringArgumentType.word()).executes(ctx ->
						key(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "key")))))
				.then(Commands.literal("fateset").executes(ctx -> {
					ServerPlayer p = ctx.getSource().getPlayerOrException();
					AuraPlayerData d = kit(p);
					AuraState.get(p.getServer()).cooldownsDisabled = true;
					NetworkHandler.syncAura(p, d);
					NetworkHandler.syncOwned(p, d);
					return 1;
				}))
				.then(Commands.literal("fatecard").then(Commands.argument("card", StringArgumentType.word()).then(Commands.argument("mode", StringArgumentType.word()).executes(ctx ->
						card(ctx.getSource().getPlayerOrException(), Card.valueOf(StringArgumentType.getString(ctx, "card").toUpperCase(Locale.ROOT)), StringArgumentType.getString(ctx, "mode")))))));
	}

	private static void log(String s) {
		AuraPoints.LOGGER.info("[fatetest] {}", s);
	}

	private static AuraPlayerData kit(ServerPlayer p) {
		AuraPlayerData d = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		d.aura = AuraType.FATE;
		d.awakened.add(AuraType.FATE);
		d.mastery.put(AuraType.FATE, 5);
		d.owned.addAll(List.of(Ability.DRAW, Ability.SLEEVE, Ability.PICK_A_CARD));
		return d;
	}

	private static Mob target(ServerLevel level, Vec3 at, float yaw, boolean still) {
		Mob e = EntityType.HUSK.create(level);
		e.moveTo(at.x, at.y, at.z, yaw, 0);
		e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(60);
		e.getAttribute(Attributes.ARMOR).setBaseValue(0);
		e.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(0);
		if (still) e.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
		e.setHealth(60);
		e.setSilent(true);
		level.addFreshEntity(e);
		return e;
	}

	/** The second and third key for the film (client/DevFateClient): marked, sleeve, turn, offer, house. */
	private static int key(ServerPlayer p, String key) {
		Fate.forget(p);
		kit(p);
		AuraState.get(p.getServer()).cooldownsDisabled = true;
		Mob v = target(p.serverLevel(), p.position().add(0, 0, 6), 180, key.equals("house"));
		Object[][] steps = switch (key) {
			case "marked" -> new Object[][]{{10, Ability.SLEEVE, CastMode.CHARGED}, {80, Ability.DRAW, CastMode.TAP}};
			case "sleeve" -> new Object[][]{{2, Ability.DRAW, CastMode.TAP}, {20, Ability.SLEEVE, CastMode.TAP}, {40, Ability.DRAW, CastMode.TAP}, {80, Ability.SLEEVE, CastMode.TAP}};
			case "turn" -> new Object[][]{{2, Ability.DRAW, CastMode.TAP}, {25, Ability.SLEEVE, CastMode.SNEAK}, {52, Ability.PICK_A_CARD, CastMode.SNEAK}, {80, Ability.DRAW, CastMode.SNEAK}};
			case "offer" -> new Object[][]{{10, Ability.PICK_A_CARD, CastMode.TAP}};
			default -> new Object[][]{{10, Ability.PICK_A_CARD, CastMode.CHARGED}};
		};
		for (Object[] s : steps) AuraFx.later(p.getServer(), (int) s[0], () -> log(key + " " + s[1] + " " + s[2] + " " + AuraAbilities.tryActivate(p, (Ability) s[1], p.getServer().getTickCount(), (CastMode) s[2]) + " (must be true)"));
		if (key.equals("house")) for (int t : new int[]{45, 55, 70}) AuraFx.later(p.getServer(), t, () -> in(p, v, 4, false));
		AuraFx.later(p.getServer(), 97, () -> {
			v.discard();
			Fate.forget(p);
		});
		return 1;
	}

	private static int card(ServerPlayer p, Card card, String mode) {
		kit(p);
		AuraState.get(p.getServer()).cooldownsDisabled = true;
		float yaw = p.getYRot() * (float) (Math.PI / 180);
		Vec3 fwd = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
		List<Mob> mobs = new ArrayList<>();
		if (mode.equals("slam")) for (int i = -1; i <= 1; i++) mobs.add(target(p.serverLevel(), p.position().add(fwd.scale(4)).add(-fwd.z * i * 2.6, 0, fwd.x * i * 2.6), p.getYRot() + 180, false));
		else mobs.add(target(p.serverLevel(), p.position().add(fwd.scale(mode.equals("sneak") ? 5 : 7)), p.getYRot() + 180, false));
		mobs.forEach(m -> m.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD)));
		mobs.forEach(FateMore::devNote);
		if (card == Card.HANDCUFFS) mobs.add(target(p.serverLevel(), p.position().add(4, 0, 6), 180, false));
		Fate.devNext = card;
		long now = p.getServer().getTickCount();
		if (Fate.held(p) == null) AuraAbilities.tryActivate(p, Ability.DRAW, now, CastMode.TAP);
		AuraFx.later(p.getServer(), 30, () -> {
			CastMode m = switch (mode) {
				case "sneak" -> CastMode.SNEAK;
				case "slam" -> CastMode.CHARGED;
				default -> CastMode.TAP;
			};
			log(card + " " + mode + " used " + AuraAbilities.tryActivate(p, Ability.DRAW, p.getServer().getTickCount(), m) + " (must be true)");
		});
		AuraFx.later(p.getServer(), 130, () -> {
			for (Mob e : mobs) {
				log(card + " " + mode + ": target " + (60 - e.getHealth()) + " damage, " + FateCards.devState(e) + "; me " + p.getHealth() + " " + FateCards.devState(p));
				e.discard();
			}
			Fate.devNext = null;
		});
		return 1;
	}

	/** One check a while after a card did its thing. */
	private interface Check {
		void look(ServerPlayer p, Mob v, int which);
	}

	private static void run(MinecraftServer server) {
		ServerLevel level = server.overworld();
		int cx = 3000, cz = 3000, y = 200;
		for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced((cx >> 4) + x, (cz >> 4) + z, true);
		for (int x = -16; x <= 16; x++) for (int z = -9; z <= 9; z++) level.setBlockAndUpdate(new net.minecraft.core.BlockPos(cx + x, y - 1, cz + z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
		ServerPlayer p = com.toast.aurapoints.shim.Platform.get().fakePlayer(level, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("5d1e3c1a-0000-4000-8000-00000000fa7e"), "FateTest"));
		p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
		p.moveTo(cx + 0.5, y, cz - 4.5, 0, 0);
		AuraPlayerData d = kit(p);
		AuraState state = AuraState.get(server);
		boolean was = state.cooldownsDisabled;
		state.cooldownsDisabled = true;

		// the deck: never the same twice, all eight come up, and Loaded Dice favours rescue when hurt
		java.util.Set<Card> seen = new java.util.HashSet<>();
		int twice = 0;
		Card last = null;
		for (int i = 0; i < 400; i++) {
			Fate.forget(p, last);
			AuraAbilities.tryActivate(p, Ability.DRAW, server.getTickCount() + i, CastMode.TAP);
			Card c = Fate.held(p);
			if (c == last) twice++;
			seen.add(c);
			last = c;
		}
		log("cards seen " + seen.size() + " (must be " + Card.values().length + "), twice in a row " + twice + " (must be 0)");
		Fate.forget(p);

		float mob = AuraAbilities.vsMob(EntityType.HUSK.create(level), 1);
		// with cooldowns on: drawing costs nothing, using the card does (on a player of its own, the others need theirs off)
		AuraFx.later(server, 345, () -> {
			state.cooldownsDisabled = false;
			long now = server.getTickCount() + 10000;
			boolean draw = AuraAbilities.tryActivate(p, Ability.DRAW, now, CastMode.TAP), early = AuraAbilities.tryActivate(p, Ability.DRAW, now + 2, CastMode.TAP);
			boolean use = AuraAbilities.tryActivate(p, Ability.DRAW, now + 10, CastMode.SNEAK), soon = AuraAbilities.tryActivate(p, Ability.DRAW, now + 60, CastMode.TAP);
			boolean later = AuraAbilities.tryActivate(p, Ability.DRAW, now + 10 + 121, CastMode.TAP);
			log("cooldown: draw " + draw + ", too early " + early + ", use " + use + ", draw at 50 " + soon + ", draw at 121 " + later + " (must be true, false, true, false, true)");
			Fate.forget(p);
			state.cooldownsDisabled = was;
			p.discard();
			log("done");
		});
		int t = 45; // the chunks have to wake up first
		// one row each, all at once: x of the row, when, the card, then what to look at and when
		one(server, p, t, 0, Card.HEADS_UP, new int[]{30}, (q, v, i) -> log("heads up damage " + lost(v) + " (must be " + 3 * mob + ".." + 10 * mob + ")"));
		one(server, p, t, 7, Card.PIANO, new int[]{40}, (q, v, i) -> log("piano damage " + lost(v) + " (must be " + 9 * mob + ")"));
		one(server, p, t, -7, Card.WRONG_FLOOR, new int[]{90}, (q, v, i) -> log("wrong floor damage " + lost(v) + " (must be " + 8 * mob + ")"));
		one(server, p, t + 50, 0, Card.CHICKEN, new int[]{20, 125}, (q, v, i) -> {
			log("chicken: " + FateCards.devState(v) + " (must be chicken " + (i == 0) + ")");
			if (i == 0) log("a chicken hits 10 for " + FateCards.onIncoming(q, q.damageSources().mobAttack(v), 10) + " (must be 1.5)");
		});
		one(server, p, t + 50, 7, Card.BOAT, new int[]{20, 100}, (q, v, i) -> log("boat: " + FateCards.devState(v) + " (must be boat and rooted " + (i == 0) + ")"));
		one(server, p, t, -13, Card.DEATH, new int[]{270}, (q, v, i) -> log("death ran out: " + lost(v) + " (must be " + 14 * mob + ")"));
		one(server, p, t, 13, Card.SPECIAL_DELIVERY, new int[]{60, 215}, (q, v, i) -> {
			var ms = FateCards.devDelivered();
			if (i == 1) {
				log("delivered left " + ms.size() + " (must be 0)");
				return;
			}
			log("delivered " + ms.size() + " (must be 1), angry at the target " + (!ms.isEmpty() && ms.get(0).getTarget() == v) + " (must be true), its bites so far " + lost(v));
			if (!ms.isEmpty()) log("bite on its owner leaves " + FateCards.onIncoming(q, q.damageSources().mobAttack(ms.get(0)), 5) + " (must be -1.0)");
		});
		one(server, p, t + 100, -7, Card.DEATH, new int[]{30}, (q, v, i) -> {
			log("death: " + FateCards.devState(v) + " (must be doomed true)");
			FateCards.onIncoming(q, q.damageSources().mobAttack(v), 1);
			log("after its hit: " + FateCards.devState(v) + " (must be doomed false)");
		});
		AuraFx.later(server, t + 179, () -> FateCards.devHeads = true);
		one(server, p, t + 180, 0, Card.COIN_FLIP, new int[]{35}, (q, v, i) -> log("coin heads: target lost " + lost(v) + " (must be 20), me " + q.getHealth() + " (must be 20)"));
		AuraFx.later(server, t + 219, () -> FateCards.devHeads = false);
		one(server, p, t + 220, 0, Card.COIN_FLIP, new int[]{35}, (q, v, i) -> log("coin tails: target lost " + lost(v) + " (must be 0), me " + q.getHealth()
				+ " (must be 13.3), luck " + Fate.luck(q) + " (must be 1)"));
		t += 285;
		// played: the next death does not count, but a /kill does
		AuraFx.later(server, t, () -> {
			FateCards.devPlay(p, Card.DEATH);
			p.setHealth(10);
			log("spared from 50: " + FateCards.spared(p, 50, p.damageSources().generic()) + " (must be 0.0), health " + p.getHealth() + " (must be 6)");
			log("the next one: " + FateCards.spared(p, 50, p.damageSources().generic()) + " (must be 50.0)");
			FateCards.devPlay(p, Card.BOAT);
			log("own boat speed x" + String.format(Locale.ROOT, "%.2f", p.getAttributeValue(Attributes.MOVEMENT_SPEED) / 0.1) + " (must be 1.80)");
			FateCards.devPlay(p, Card.CHICKEN);
			log("own chicken: " + FateCards.isPlainChicken(p) + " (must be true)");
			Fate.forget(p);
			log("all gone: " + FateCards.devState(p) + " speed x" + String.format(Locale.ROOT, "%.2f", p.getAttributeValue(Attributes.MOVEMENT_SPEED) / 0.1) + " (must be all false, 1.00)");
			FateCards.devHeads = null;
			for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced((cx >> 4) + x, (cz >> 4) + z, false);
		});
	}

	private static ServerPlayer fake(ServerLevel level, int i, Vec3 at) {
		ServerPlayer p = com.toast.aurapoints.shim.Platform.get().fakePlayer(level, new com.mojang.authlib.GameProfile(new java.util.UUID(0x5d1e3c1a00004000L, 0x80000000fa000000L + i), "Fate" + i));
		p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
		p.moveTo(at.x, at.y, at.z, 0, 0);
		p.setHealth(20);
		kit(p);
		return p;
	}

	private static String look(LivingEntity v, Vec3 from, ServerPlayer p, float was) {
		return String.format(Locale.ROOT, "lost %.1f moved %.1f %s guests %d speed x%.2f size x%.2f", was - v.getHealth(), v.position().distanceTo(from), com.toast.aurapoints.ability.FateStates.devList(v),
				com.toast.aurapoints.ability.FateGuests.devCount(p), v.getAttribute(Attributes.MOVEMENT_SPEED).getValue() / v.getAttribute(Attributes.MOVEMENT_SPEED).getBaseValue(), v.getScale());
	}

	/** The cards after the first eight, each on a platform and with a player of its own: thrown at a husk, then played. */
	private static void more(MinecraftServer server) {
		ServerLevel level = server.overworld();
		AuraState.get(server).cooldownsDisabled = true;
		Card[] cards = java.util.Arrays.copyOfRange(Card.values(), 8, Card.values().length);
		for (int i = 0; i < cards.length; i++) {
			int x0 = 4000 + i * 48, z0 = 4000, y = 200;
			Card card = cards[i];
			for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced((x0 >> 4) + x, (z0 >> 4) + z, true);
			for (int x = -13; x <= 13; x++) for (int z = -13; z <= 13; z++) level.setBlockAndUpdate(new net.minecraft.core.BlockPos(x0 + x, y - 1, z0 + z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
			ServerPlayer p = fake(level, i, new Vec3(x0 + 0.5, y, z0 - 2.5));
			AuraFx.later(server, 60, () -> {
				Mob v = target(level, new Vec3(x0 + 0.5, y, z0 + 3.5), 180, false), w = target(level, new Vec3(x0 + 4.5, y, z0 + 3.5), 180, false);
				Vec3 at = v.position();
				FateMore.devNote(v);
				StringBuilder out = new StringBuilder(card + " thrown");
				AuraFx.later(server, 4, () -> FateCards.devThrown(p, v, card));
				for (int t : new int[]{12, 40, 100, 330}) AuraFx.later(server, t, () -> out.append(" | @").append(t).append(' ').append(look(v, at, p, 60)));
				AuraFx.later(server, 331, () -> {
					log(out + " | other lost " + lost(w) + " me " + p.getHealth());
					v.discard();
					w.discard();
				});
				AuraFx.later(server, 340, () -> {
					Fate.forget(p);
					p.moveTo(x0 + 0.5, y, z0 - 2.5, 0, 0);
					p.setHealth(10);
					Mob u = target(level, new Vec3(x0 + 0.5, y, z0 + 2.5), 180, false);
					Vec3 me = p.position();
					StringBuilder own = new StringBuilder(card + " played");
					FateCards.devPlay(p, card);
					for (int t : new int[]{8, 60, 330}) AuraFx.later(server, t, () -> own.append(" | @").append(t).append(' ').append(look(p, me, p, 10)).append(" husk lost ").append(lost(u)));
					AuraFx.later(server, 331, () -> {
						log(own.toString());
						u.discard();
						Fate.forget(p);
						p.discard();
						for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced((x0 >> 4) + x, (z0 >> 4) + z, false);
						if (card == cards[cards.length - 1]) log("done, guests left " + level.getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(3980, 150, 3980, 6000, 260, 4020)).size() + " (must be 0)");
					});
				});
			});
		}
	}

	/** Every ability a thrown Borrowed Talent can be, at 4 and at 11 blocks. */
	private static void talents(MinecraftServer server) {
		ServerLevel level = server.overworld();
		AuraState.get(server).cooldownsDisabled = true;
		int i = 0;
		for (Ability a : FateMore.devTalents()) for (int far : new int[]{4, 11}) {
			int x0 = 4000 + i * 48, z0 = 5000, y = 200;
			for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced((x0 >> 4) + x, (z0 >> 4) + z, true);
			for (int x = -13; x <= 13; x++) for (int z = -13; z <= 13; z++) level.setBlockAndUpdate(new net.minecraft.core.BlockPos(x0 + x, y - 1, z0 + z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
			ServerPlayer p = fake(level, 100 + i++, new Vec3(x0 + 0.5, y, z0 - 5.5));
			AuraFx.later(server, 60, () -> {
				Mob v = target(level, new Vec3(x0 + 0.5, y, z0 - 5.5 + far), 180, true);
				p.setYRot(90); // looking somewhere else
				boolean cast = FateMore.devCastAt(p, v, a);
				AuraFx.later(server, 70, () -> {
					log("talent " + a + " at " + far + ": cast " + cast + ", lost " + lost(v) + ", still looks at " + p.getYRot() + " (must be 90.0)");
					v.discard();
					Fate.forget(p);
					p.discard();
					for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced((x0 >> 4) + x, (z0 >> 4) + z, false);
				});
			});
		}
	}

	private static float in(LivingEntity victim, LivingEntity by, float amount, boolean ability) {
		return com.toast.aurapoints.ability.FateStates.onIncoming(victim, by instanceof ServerPlayer q ? q.damageSources().playerAttack(q) : by.damageSources().mobAttack(by), amount, ability);
	}

	/** What the lasting cards do to hits, and the second and third key. */
	private static void keys(MinecraftServer server) {
		ServerLevel level = server.overworld();
		AuraState state = AuraState.get(server);
		state.cooldownsDisabled = true;
		int x0 = 3300, z0 = 3300, y = 200;
		for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced((x0 >> 4) + x, (z0 >> 4) + z, true);
		for (int x = -13; x <= 13; x++) for (int z = -13; z <= 13; z++) level.setBlockAndUpdate(new net.minecraft.core.BlockPos(x0 + x, y - 1, z0 + z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
		ServerPlayer p = fake(level, 900, new Vec3(x0 + 0.5, y, z0 - 2.5));
		AuraFx.later(server, 50, () -> {
			Mob v = target(level, new Vec3(x0 + 0.5, y, z0 + 2.5), 180, true);
			Object[][] hits = {
					{Card.STATUE, "their hit", -1f, "hit on them", 5f}, {Card.POCKET_SIZE, "their hit", 4f, "hit on them", 10f}, {Card.BIG_BONED, "their hit", 10f, "hit on them", 11.5f},
					{Card.BUTTERFINGERS, "their hit", 1.5f, "hit on them", 10f}, {Card.GLASS_CANNON, "their hit", 10f, "hit on them", 20f}, {Card.SPOTLIGHT, "their hit", 10f, "hit on them", 11.5f},
					{Card.PRIVATE_MATTER, "their hit", 10f, "hit on them", 10f}, {Card.SHORT_TRIP, "their hit", -1f, "hit on them", -1f}};
			for (Object[] h : hits) {
				Fate.forget(p);
				FateCards.devThrown(p, v, (Card) h[0]);
				log(h[0] + " thrown: their hit " + in(p, v, 10, false) + " (must be " + h[2] + "), hit on them " + in(v, p, 10, false) + " (must be " + h[4] + ")");
			}
			Object[][] own = {{Card.STATUE, -1f, -1f}, {Card.MIRROR_WORLD, -1f, 10f}, {Card.RUBBER, 6f, 10f}, {Card.GLASS_CANNON, 15f, 20f}, {Card.BIG_BONED, 10f, 13f}, {Card.PRIVATE_MATTER, -1f, -1f}, {Card.LAWYER, -1f, 10f},
					{Card.FAN_CLUB, 6f, 10f}, {Card.GOAT, 10f, 12f}, {Card.BUTTERFINGERS, 10f, 5f}, {Card.REVERSE, 10f, 10f}};
			for (Object[] h : own) {
				Fate.forget(p);
				v.setHealth(60);
				FateCards.devPlay(p, (Card) h[0]);
				log(h[0] + " played: hit on me " + in(p, v, 10, false) + " (must be " + h[1] + "), my hit " + in(v, p, 10, false) + " (must be " + h[2] + "), it got back " + lost(v));
			}
			Fate.forget(p);
			FateCards.devPlay(p, Card.REVERSE);
			log("reverse against an ability " + in(p, v, 10, true) + " (must be -1.0), the next " + in(p, v, 10, true) + " (must be 10.0)");
			Fate.forget(p);
			Mob w = target(level, new Vec3(x0 + 3.5, y, z0 + 2.5), 180, true);
			v.setHealth(60);
			FateCards.devThrown(p, v, Card.HANDCUFFS);
			in(v, p, 10, false);
			log("handcuffs: the other one lost " + lost(w) + " (must be 5.0)");
			Fate.forget(p);
			v.setHealth(60);
			FateCards.devPlay(p, Card.MIDAS);
			for (int i = 0; i < 9; i++) in(v, p, 1, false);
			int gold = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, v.getBoundingBox().inflate(4)).size();
			log("midas: nuggets " + gold + " (must be 5)");
			level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, v.getBoundingBox().inflate(4)).forEach(net.minecraft.world.entity.Entity::discard);
			w.discard();
			Fate.forget(p);

			// the second key
			long now = server.getTickCount();
			Fate.devNext = Card.PIANO;
			AuraAbilities.tryActivate(p, Ability.DRAW, now, CastMode.TAP);
			log("sleeve " + AuraAbilities.tryActivate(p, Ability.SLEEVE, now + 20, CastMode.TAP) + " (must be true): hand " + Fate.held(p) + " sleeve " + Fate.devSleeve(p) + " (must be null, PIANO)");
			Fate.devNext = Card.GOAT;
			AuraAbilities.tryActivate(p, Ability.DRAW, now + 40, CastMode.TAP);
			AuraAbilities.tryActivate(p, Ability.SLEEVE, now + 60, CastMode.TAP);
			log("swapped: hand " + Fate.held(p) + " sleeve " + Fate.devSleeve(p) + " (must be PIANO, GOAT)");
			Fate.devNext = null;
			log("marked deck " + AuraAbilities.tryActivate(p, Ability.SLEEVE, now + 80, CastMode.CHARGED) + " (must be true): " + Fate.devChoice(p) + ", hand " + Fate.held(p) + " (must be 3 cards, null)");
			List<Card> three = List.copyOf(Fate.devChoice(p));
			Fate.look(p, 2);
			AuraAbilities.tryActivate(p, Ability.DRAW, now + 90, CastMode.TAP);
			log("took the third " + (Fate.held(p) == three.get(2)) + " (must be true), choice left " + Fate.devChoice(p) + " (must be [])");
			Fate.forget(p);
			// turned over and played: the nearest enemy gets the bad side
			Fate.devNext = Card.POCKET_SIZE;
			AuraAbilities.tryActivate(p, Ability.DRAW, now + 100, CastMode.TAP);
			AuraAbilities.tryActivate(p, Ability.SLEEVE, now + 120, CastMode.SNEAK);
			AuraAbilities.tryActivate(p, Ability.DRAW, now + 140, CastMode.SNEAK);
			log("turned over: size of the enemy x" + v.getScale() + " (must be 0.35), mine x" + p.getScale() + " (must be 1.0)");
			Fate.forget(p);
			// raise, right and wrong
			for (boolean wrong : new boolean[]{false, true}) {
				Fate.devRaise = wrong;
				AuraAbilities.tryActivate(p, Ability.PICK_A_CARD, now + 160, CastMode.SNEAK);
				AuraAbilities.tryActivate(p, Ability.DRAW, now + 180, CastMode.TAP);
				AuraAbilities.tryActivate(p, Ability.DRAW, now + 200, CastMode.SNEAK);
				log("raised, wrong " + wrong + ": my speed x" + String.format(Locale.ROOT, "%.2f", p.getAttributeValue(Attributes.MOVEMENT_SPEED) / 0.1) + " (must be " + (wrong ? "1.00" : "1.40") + "), left " + Fate.devRaised(p) + " (must be false)");
				Fate.forget(p);
			}
			Fate.devRaise = null;
			Fate.devNext = null;
			// the third key: a mob picks one, the other is mine
			v.setHealth(60);
			log("pick a card " + AuraAbilities.tryActivate(p, Ability.PICK_A_CARD, now + 220, CastMode.TAP) + " (must be true), offers " + Fate.devOffers() + " (must be 1)");
			AuraFx.later(server, 60, () -> {
				log("picked: offers " + Fate.devOffers() + " (must be 0), mine " + Fate.held(p) + " (must be a card), theirs did: lost " + lost(v) + " " + FateCards.devState(v));
				Fate.forget(p);
				p.moveTo(x0 + 0.5, y, z0 - 2.5, 0, 0);
				Mob u = target(level, new Vec3(x0 + 0.5, y, z0 + 4.5), 180, true);
				v.discard();
				log("house " + AuraAbilities.tryActivate(p, Ability.PICK_A_CARD, server.getTickCount() + 400, CastMode.CHARGED) + " (must be true), hit through it " + in(p, u, 5, false) + " (must be -1.0), cards " + com.toast.aurapoints.ability.FateHouse.devCards(p) + " (must be 9)");
				for (int i = 0; i < 9; i++) in(p, u, 5, false);
				log("ten hits later " + com.toast.aurapoints.ability.FateHouse.devCards(p) + " (must be -1), the next hit " + in(p, u, 5, false));
				Fate.forget(p);
				u.discard();
				p.discard();
				for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced((x0 >> 4) + x, (z0 >> 4) + z, false);
				log("keys done");
			});
		});
	}

	/** House Rules for the film (client/DevFateClient): LAVA, CHAIRS ... with four targets that walk about. "ace" and "falls" are the chains. */
	private static final List<Mob> CAST = new ArrayList<>();
	private static int take;

	private static int rule(ServerPlayer p, String rule) {
		int mine = ++take;
		CAST.forEach(Mob::discard);
		CAST.clear();
		Fate.forget(p);
		kit(p);
		MinecraftServer server = p.getServer();
		AuraState.get(server).cooldownsDisabled = true;
		List<Mob> mobs = new ArrayList<>();
		boolean chain = rule.equals("ace") || rule.equals("falls");
		for (int i = 0; i < (chain ? 2 : 4); i++) mobs.add(target(p.serverLevel(), p.position().add(chain ? i * 2.5 : i * 3 - 4.5, 0, 5 + i % 2 * 3), 180, chain));
		mobs.forEach(m -> m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(400));
		mobs.forEach(m -> m.setHealth(400));
		CAST.addAll(mobs);
		p.setHealth(20);
		if (chain) {
			Fate.devNext = rule.equals("ace") ? Card.BIG_BONED : Card.POCKET_SIZE;
			Object[][] steps = rule.equals("ace") ? new Object[][]{{2, Ability.DRAW, CastMode.TAP}, {14, Ability.SLEEVE, CastMode.TAP}, {28, Ability.SLEEVE, CastMode.TAP}, {44, Ability.DRAW, CastMode.TAP}}
					: new Object[][]{{2, Ability.DRAW, CastMode.TAP}, {14, Ability.PICK_A_CARD, CastMode.CHARGED}, {44, Ability.DRAW, CastMode.CHARGED}};
			for (Object[] s : steps) AuraFx.later(server, (int) s[0], () -> log(rule + " " + s[1] + " " + s[2] + " " + AuraAbilities.tryActivate(p, (Ability) s[1], server.getTickCount(), (CastMode) s[2]) + " (must be true)"));
		} else {
			com.toast.aurapoints.ability.FateRules.devNext = com.toast.aurapoints.ability.FateRules.Rule.valueOf(rule.toUpperCase(Locale.ROOT));
			AuraFx.later(server, 5, () -> com.toast.aurapoints.ability.Ultimates.press(p, server.getTickCount()));
			float[] was = {p.getHealth()};
			for (int t = 6; t < 180; t++) {
				int at = t;
				AuraFx.later(server, t, () -> {
					if (p.getHealth() != was[0]) log(rule + " tick " + at + ": my health " + was[0] + " -> " + p.getHealth());
					was[0] = p.getHealth();
				});
			}
		}
		AuraFx.later(server, chain ? 95 : 385, () -> {
			if (mine != take) return;
			for (Mob m : mobs) {
				log(rule + ": lost " + (400 - m.getHealth()));
				m.discard();
			}
			Fate.devNext = null;
			com.toast.aurapoints.ability.FateRules.devNext = null;
			Fate.forget(p);
		});
		return 1;
	}

	/** Every rule at a table of its own: one husk that never moves, one that never stops. */
	private static void rules(MinecraftServer server) {
		ServerLevel level = server.overworld();
		AuraState.get(server).cooldownsDisabled = true;
		var all = com.toast.aurapoints.ability.FateRules.Rule.values();
		for (int i = 0; i < all.length; i++) {
			var rule = all[i];
			int x0 = 3600 + i * 48, z0 = 3600, y = 200, n = i;
			for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) level.setChunkForced((x0 >> 4) + x, (z0 >> 4) + z, true);
			for (int x = -17; x <= 17; x++) for (int z = -17; z <= 17; z++) level.setBlockAndUpdate(new net.minecraft.core.BlockPos(x0 + x, y - 1, z0 + z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
			ServerPlayer p = fake(level, 950 + i, new Vec3(x0 + 0.5, y, z0 - 6.5));
			AuraFx.later(server, 60, () -> {
				// a server stopped mid-test keeps its husks: they would sit at this table too
				level.getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(x0 - 20, y - 20, z0 - 20, x0 + 20, y + 20, z0 + 20)).forEach(Mob::discard);
				Mob still = target(level, new Vec3(x0 + 2.5, y, z0 + 5.5), 180, true), runs = target(level, new Vec3(x0 - 3.5, y, z0 + 4.5), 180, true);
				for (Mob m : List.of(still, runs)) {
					m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(400);
					m.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
					m.setHealth(400);
				}
				com.toast.aurapoints.ability.FateRules.devNext = rule;
				com.toast.aurapoints.ability.Ultimates.press(p, server.getTickCount());
				com.toast.aurapoints.ability.FateRules.devNext = null;
				log("rule " + rule + " starts: " + com.toast.aurapoints.ability.FateRules.devState(p));
				if (rule != com.toast.aurapoints.ability.FateRules.Rule.MOON) for (int t = 1; t < 340; t++) {
					double a = t * 0.06;
					AuraFx.later(server, t, () -> {
						if (runs.isAlive()) runs.setPos(x0 - 3.5 + Math.cos(a) * 3, y, z0 + Math.sin(a) * 3);
					});
				}
				for (int t : new int[]{100, 180, 260}) AuraFx.later(server, t, () -> log(rule + " at " + t + ": still lost " + (400 - still.getHealth()) + ", runs lost " + (400 - runs.getHealth()) + ", me " + p.getHealth() + " | " + com.toast.aurapoints.ability.FateRules.devState(p)));
				AuraFx.later(server, 120, () -> {
					switch (rule) {
						case PUNCH -> log("punch: first " + in(still, p, 10, false) + " (must be 30.0), second " + in(still, p, 10, false) + " (must be 4.0), theirs on me " + in(p, still, 10, false) + " (must be 20.0)");
						case OPPOSITE -> {
							p.setHealth(10);
							log("opposite: hit on me " + in(p, still, 10, false) + " (must be -1.0), health " + p.getHealth() + " (must be 14.0)");
						}
						case MOON -> log("moon: gravity " + still.getAttributeValue(Attributes.GRAVITY) + " (must be 0.016), a fall " + com.toast.aurapoints.ability.FateStates.onIncoming(p, p.damageSources().fall(), 10, false) + " (must be -1.0)");
						case SEAT -> {
							in(still, p, 10, false); // if it is me, this passes it on
							log("seat: hits on the two " + in(still, p, 10, false) + " and " + in(runs, p, 10, false) + " (must be 20.0 for one and 10.0 for the other), " + com.toast.aurapoints.ability.FateRules.devState(p));
						}
						default -> {
						}
					}
				});
				AuraFx.later(server, 420, () -> {
					log("rule " + rule + " over: " + com.toast.aurapoints.ability.FateRules.devState(p) + " (must be none), still lost " + (400 - still.getHealth()) + ", runs lost " + (400 - runs.getHealth()) + ", me " + p.getHealth()
							+ ", gravity " + still.getAttributeValue(Attributes.GRAVITY) + " (must be 0.08)");
					still.discard();
					runs.discard();
					Fate.forget(p);
					p.discard();
					for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) level.setChunkForced((x0 >> 4) + x, (z0 >> 4) + z, false);
					if (n == all.length - 1) log("rules done");
				});
			});
		}
	}

	private static void chains(MinecraftServer server) {
		ServerLevel level = server.overworld();
		AuraState.get(server).cooldownsDisabled = true;
		int x0 = 3300, z0 = 3700, y = 200;
		for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced((x0 >> 4) + x, (z0 >> 4) + z, true);
		for (int x = -13; x <= 13; x++) for (int z = -13; z <= 13; z++) level.setBlockAndUpdate(new net.minecraft.core.BlockPos(x0 + x, y - 1, z0 + z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
		ServerPlayer p = fake(level, 990, new Vec3(x0 + 0.5, y, z0 - 5.5));
		Mob[] two = new Mob[2];
		Runnable fresh = () -> {
			for (int i = 0; i < 2; i++) {
				if (two[i] != null) two[i].discard();
				two[i] = target(level, new Vec3(x0 + 0.5 + i * 3, y, z0 + 2.5), 180, true);
			}
			Fate.forget(p);
			com.toast.aurapoints.ability.Chains.forget(p.getUUID());
			p.moveTo(x0 + 0.5, y, z0 - 5.5, 0, 12);
			Fate.devNext = Card.PIANO;
		};
		int t = 60;
		// taken back and thrown at once; put away and another one drawn; no sleeve: no second card
		Object[][][] ways = {{{0, Ability.DRAW, CastMode.TAP}, {10, Ability.SLEEVE, CastMode.TAP}, {20, Ability.SLEEVE, CastMode.TAP}, {30, Ability.DRAW, CastMode.TAP}},
				{{0, Ability.DRAW, CastMode.TAP}, {10, Ability.SLEEVE, CastMode.TAP}, {20, Ability.DRAW, CastMode.TAP}, {30, Ability.DRAW, CastMode.TAP}},
				{{0, Ability.DRAW, CastMode.TAP}, {30, Ability.DRAW, CastMode.TAP}},
				{{0, Ability.DRAW, CastMode.TAP}, {10, Ability.PICK_A_CARD, CastMode.CHARGED}, {30, Ability.DRAW, CastMode.CHARGED}},
				{{0, Ability.DRAW, CastMode.TAP}, {30, Ability.DRAW, CastMode.CHARGED}}};
		String[] want = {"ace, taken back: both hit, the second half as hard", "ace, drawn: both hit, the second half as hard", "no chain: only the first", "house falls: 5 cards of 3.4 each and the slam", "slam alone"};
		for (int w = 0; w < ways.length; w++) {
			int n = w;
			AuraFx.later(server, t, fresh);
			for (Object[] s : ways[w]) AuraFx.later(server, t + 2 + (int) s[0], () -> {
				boolean ok = AuraAbilities.tryActivate(p, (Ability) s[1], server.getTickCount(), (CastMode) s[2]);
				if (!ok) log("chain " + n + ": " + s[1] + " " + s[2] + " did nothing (must be true)");
			});
			AuraFx.later(server, t + 38, () -> log("chain " + n + " active " + com.toast.aurapoints.ability.Chains.active(p) + ", wall " + com.toast.aurapoints.ability.FateHouse.devCards(p)));
			AuraFx.later(server, t + 90, () -> log("chain " + n + ": lost " + lost(two[0]) + " and " + lost(two[1]) + " (" + want[n] + ")"));
			t += 100;
		}
		AuraFx.later(server, t, () -> {
			for (Mob m : two) m.discard();
			Fate.devNext = null;
			Fate.forget(p);
			p.discard();
			for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced((x0 >> 4) + x, (z0 >> 4) + z, false);
			log("chains done");
		});
	}

	private static float lost(LivingEntity e) {
		return Math.round((60 - e.getHealth()) * 10) / 10f;
	}

	/** The card on a husk of its own, in the row {@code dx} beside the player; {@code check} after each of {@code waits} ticks. */
	private static void one(MinecraftServer server, ServerPlayer p, int at, double dx, Card card, int[] waits, Check check) {
		AuraFx.later(server, at, () -> {
			p.setHealth(20);
			Mob v = target(p.serverLevel(), p.position().add(dx, 0, 6), 180, true);
			FateCards.devThrown(p, v, card);
			for (int i = 0; i < waits.length; i++) {
				int n = i;
				AuraFx.later(server, waits[i], () -> {
					check.look(p, v, n);
					if (n == waits.length - 1) v.discard();
				});
			}
		});
	}
}
