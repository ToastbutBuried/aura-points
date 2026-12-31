package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.ability.CastMode;
import com.toast.aurapoints.ability.Spirit;
import com.toast.aurapoints.ability.SpiritState;
import com.toast.aurapoints.ability.Ultimates;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.entity.SpiritBody;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * DEV ONLY (aurapoints.devtest): /auradev spirit - every rule of the Spirit aura with two players who really are on the server (a connection to nowhere, so
 * they can be hit, die, respawn, travel and log out). Logs [spirittest] lines with "(must be ...)". /auradev spiritset [shepherd|poltergeist]: the aura for
 * whoever runs it. /auradev spiritcast MOVE: one move, for the client playtest.
 */
final class SpiritDevTest {

	private SpiritDevTest() {
	}

	private static boolean running;

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4))
				.then(Commands.literal("spirit").executes(ctx -> {
					run(ctx.getSource().getServer());
					return 1;
				}))
				.then(Commands.literal("spiritset").executes(ctx -> set(ctx.getSource().getPlayerOrException(), null))
						.then(Commands.argument("branch", StringArgumentType.word()).executes(ctx ->
								set(ctx.getSource().getPlayerOrException(), Branch.valueOf(StringArgumentType.getString(ctx, "branch").toUpperCase(Locale.ROOT))))))
				.then(Commands.literal("spiritcast").then(Commands.argument("move", StringArgumentType.word()).executes(ctx ->
						show(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "move"))))));
	}

	private static void log(String s) {
		AuraPoints.LOGGER.info("[spirittest] {}", s);
	}

	private static String f(double d) {
		return String.format(Locale.ROOT, "%.2f", d);
	}

	private static AuraPlayerData kit(ServerPlayer p, Branch branch) {
		AuraPlayerData d = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		d.aura = AuraType.SPIRIT;
		d.awakened.add(AuraType.SPIRIT);
		d.mastery.put(AuraType.SPIRIT, 5);
		d.owned.addAll(AuraType.SPIRIT.abilities);
		if (branch == null) d.branches.remove(AuraType.SPIRIT);
		else d.branches.put(AuraType.SPIRIT, branch);
		return d;
	}

	private static int set(ServerPlayer p, Branch branch) {
		AuraPlayerData d = kit(p, branch);
		AuraState.get(p.getServer()).cooldownsDisabled = true;
		NetworkHandler.syncAura(p, d);
		NetworkHandler.syncOwned(p, d);
		return 1;
	}

	private static boolean cast(ServerPlayer p, Ability a, CastMode mode) {
		return AuraAbilities.tryActivate(p, a, p.getServer().getTickCount(), mode);
	}

	private static <T extends Mob> T mob(EntityType<T> type, ServerLevel level, Vec3 at, boolean ai) {
		T e = type.create(level);
		e.moveTo(at.x, at.y, at.z, 90, 0);
		e.setYHeadRot(90);
		e.setYBodyRot(90);
		e.setPersistenceRequired();
		e.setSilent(true);
		e.setNoAi(!ai);
		level.addFreshEntity(e);
		return e;
	}

	/** What there is to see: leave, back, come, cast, punch, possess, haunt, kill (with "die" first), seance, lantern, business, hunt, clear. */
	private static int show(ServerPlayer p, String name) {
		MinecraftServer server = p.getServer();
		Vec3 ahead = p.position().add(Vec3.directionFromRotation(0, p.getYRot()).scale(name.equals("punch") ? 2.5 : 6));
		switch (name) {
			case "leave" -> cast(p, Ability.LEAVE_BODY, CastMode.TAP);
			case "back" -> Spirit.pressed(p, Ability.LEAVE_BODY, false);
			case "come" -> cast(p, Ability.LEAVE_BODY, CastMode.SNEAK);
			case "cast" -> {
				mob(EntityType.HUSK, p.serverLevel(), ahead, false);
				cast(p, Ability.LEAVE_BODY, CastMode.CHARGED);
			}
			case "punch", "possess", "haunt" -> {
				Mob e = mob(EntityType.HUSK, p.serverLevel(), ahead, true);
				p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, e.getEyePosition());
				AuraFx.later(server, 2, () -> log(name + " " + cast(p, Ability.SOUL_PUNCH, name.equals("punch") ? CastMode.TAP : name.equals("possess") ? CastMode.SNEAK : CastMode.CHARGED) + " (must be true)"));
			}
			case "die", "diegolem", "diecreeper", "dieslime" -> {
				EntityType<? extends Mob> type = name.equals("die") ? EntityType.HUSK : name.equals("diegolem") ? EntityType.IRON_GOLEM : name.equals("diecreeper") ? EntityType.CREEPER : EntityType.SLIME;
				LivingEntity e = mob(type, p.serverLevel(), ahead, true);
				AuraFx.later(server, 30, () -> e.hurt(p.damageSources().playerAttack(p), 500));
			}
			case "kill" -> cast(p, Ability.LAST_KILL, CastMode.TAP);
			case "seance" -> cast(p, Ability.LAST_KILL, CastMode.SNEAK);
			case "lantern" -> cast(p, Ability.LAST_KILL, CastMode.CHARGED);
			case "business" -> p.hurt(p.damageSources().mobAttack(mob(EntityType.HUSK, p.serverLevel(), ahead, true)), 500);
			case "hunt" -> Ultimates.press(p, server.getTickCount());
			case "clear" -> {
				Spirit.forget(p);
				p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(40)).forEach(Entity::discard);
			}
			default -> log("no move " + name);
		}
		return 1;
	}

	// ---------------------------------------------------------------
	// A player on a connection to nowhere
	// ---------------------------------------------------------------

	static final class Fake {
		final GameProfile profile;
		final List<String> fx = new ArrayList<>(), deaths = new ArrayList<>();
		EmbeddedChannel channel;
		ServerPlayer p;

		Fake(String id, String name) {
			profile = new GameProfile(UUID.fromString(id), name);
		}

		void join(ServerLevel level) throws Exception {
			CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
			p = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
			Connection c = new Connection(PacketFlow.SERVERBOUND);
			channel = new EmbeddedChannel(new ChannelInitializer<Channel>() {
				@Override
				protected void initChannel(Channel ch) {
					ch.pipeline().addLast("packet_handler", c);
				}
			});
			// (NeoForge's own way for its game tests; this file never runs anywhere but on the dev server)
			Class.forName("net.neoforged.neoforge.network.registration.NetworkRegistry").getMethod("configureMockConnection", Connection.class).invoke(null, c);
			level.getServer().getPlayerList().placeNewPlayer(c, p, cookie);
			p.setGameMode(GameType.SURVIVAL);
		}

		void read() {
			for (Object o; (o = channel.readOutbound()) != null; ) {
				if (o instanceof ClientboundCustomPayloadPacket c && c.payload() instanceof FxPacket x && (x.kind() == FxPacket.SPIRIT || x.kind() == FxPacket.REDSTONE || x.kind() == FxPacket.GRAVITY || x.kind() == FxPacket.IMPACT)) fx.add(x.text());
				if (o instanceof ClientboundPlayerCombatKillPacket k) deaths.add(k.message().getString());
			}
		}

		void tick() {
			read();
			if (p.isRemoved() || p.hasDisconnected()) return;
			if (p.isChangingDimension()) p.hasChangedDimension();
			p.doTick();
		}

		/** How many packets of a kind came, and the last one. */
		String got(String kind) {
			read();
			int n = 0;
			String last = "";
			for (String s : fx) if (s.startsWith(kind + ",")) {
				n++;
				last = s;
			}
			return n + "x " + (last.length() > 150 ? last.substring(0, 150) + "..." : last);
		}

		int died() {
			return p.getStats().getValue(Stats.CUSTOM.get(Stats.DEATHS));
		}
	}

	// ---------------------------------------------------------------

	private static void run(MinecraftServer server) {
		if (running) return;
		running = true;
		ServerLevel level = server.overworld();
		var spawn = level.getSharedSpawnPos();
		List<ChunkPos> all = new ArrayList<>(), forced = new ArrayList<>();
		for (int x = -4; x <= 4; x++) for (int z = -3; z <= 3; z++) all.add(new ChunkPos((spawn.getX() >> 4) + x, (spawn.getZ() >> 4) + z));
		for (ChunkPos c : all) if (level.setChunkForced(c.x, c.z, true)) forced.add(c);
		whenAwake(server, level, all, forced, 0);
	}

	private static void whenAwake(MinecraftServer server, ServerLevel level, List<ChunkPos> all, List<ChunkPos> forced, int waited) {
		boolean awake = all.stream().allMatch(c -> level.isPositionEntityTicking(c.getMiddleBlockPosition(200)));
		if (!awake && waited < 400) {
			AuraFx.later(server, 1, () -> whenAwake(server, level, all, forced, waited + 1));
			return;
		}
		log("chunks awake " + awake + " after " + waited + " ticks (must be true)");
		new Test(server, level, forced).start();
	}

	private static final class Test {
		final MinecraftServer server;
		final ServerLevel level;
		final List<ChunkPos> forced;
		final Fake me = new Fake("5d1e3c1a-0000-4000-8000-00000000e501", "SpiritTest"), other = new Fake("5d1e3c1a-0000-4000-8000-00000000e502", "SpiritOther");
		final AuraState state;
		final boolean before, party = AuraConfig.COMBO_PARTY_PROTECTION, spawning, respawn;
		final BlockPos floor;
		final Vec3 home;
		final List<BlockPos> built = new ArrayList<>();
		final Deque<Object[]> steps = new ArrayDeque<>();
		AuraPlayerData data;
		boolean over;
		// what one step leaves for the next
		LivingEntity a, b;
		float had;
		int count;
		Vec3 spot;

		Test(MinecraftServer server, ServerLevel level, List<ChunkPos> forced) {
			this.server = server;
			this.level = level;
			this.forced = forced;
			state = AuraState.get(server);
			before = state.cooldownsDisabled;
			spawning = level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING);
			respawn = level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DO_IMMEDIATE_RESPAWN);
			var spawn = level.getSharedSpawnPos();
			floor = new BlockPos(spawn.getX(), 199, spawn.getZ());
			home = new Vec3(spawn.getX() + 0.5, 200, spawn.getZ() + 0.5);
		}

		void then(int wait, Runnable step) {
			steps.add(new Object[]{wait, step});
		}

		void next() {
			Object[] s = steps.poll();
			if (s == null) return;
			AuraFx.later(server, (int) s[0], () -> {
				try {
					((Runnable) s[1]).run();
				} catch (Throwable e) {
					AuraPoints.LOGGER.error("[spirittest] step failed", e);
				}
				next();
			});
		}

		void ticks() {
			if (over) return;
			try {
				me.tick();
				other.tick();
			} catch (Throwable e) {
				AuraPoints.LOGGER.error("[spirittest] tick failed", e);
			}
			AuraFx.later(server, 1, this::ticks);
		}

		ServerPlayer p() {
			return me.p;
		}

		ServerPlayer o() {
			return other.p;
		}

		/** Everything as at the start: both alive, whole, at their places. */
		void clean() {
			for (Fake x : List.of(me, other)) {
				if (x.p.isDeadOrDying()) {
					var line = x.p.connection;
					x.p = server.getPlayerList().respawn(x.p, false, Entity.RemovalReason.KILLED);
					line.player = x.p;
				}
				try {
					// three seconds after a respawn nothing hurts them
					var fresh = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
					fresh.setAccessible(true);
					fresh.setInt(x.p, 0);
				} catch (ReflectiveOperationException e) {
					log("no way to end the respawn protection: " + e);
				}
				Spirit.devSpare(x.p);
				Spirit.forget(x.p);
				x.p.setGameMode(GameType.SURVIVAL);
				x.p.removeAllEffects();
				x.p.getInventory().clearContent();
				x.p.setHealth(20);
				x.p.getFoodData().setFoodLevel(10); // no healing from food
				x.p.getFoodData().setSaturation(0);
				x.p.clearFire();
				x.p.invulnerableTime = 0;
				x.p.setDeltaMovement(Vec3.ZERO);
				x.p.setLastHurtByMob(null);
				x.p.setLastHurtByPlayer(null);
				x.read();
				x.fx.clear();
				x.deaths.clear();
				Spirit.keys(x.p, 0);
				Spirit.devFresh(x.p);
			}
			for (Entity e : level.getEntities((Entity) null, new AABB(home, home).inflate(70), e -> !(e instanceof ServerPlayer))) e.discard();
			at(p(), 0, 0);
			at(o(), 0, -5);
			look(-90, 0);
			party(false);
			AuraState.get(server).getOrCreate(o().getUUID()).aura = null;
			data = kit(p(), null);
			state.cooldownsDisabled = true;
		}

		/** Friends, or (the mod's rule for everybody else) enemies. */
		void party(boolean on) {
			AuraConfig.COMBO_PARTY_PROTECTION = on;
			for (Fake x : List.of(me, other)) {
				if (on) com.toast.aurapoints.ability.Allies.TEST_PARTY.add(x.p.getUUID());
				else com.toast.aurapoints.ability.Allies.TEST_PARTY.remove(x.p.getUUID());
			}
		}

		/** One party, with the mod's own protection off, as on a server that never touched it. */
		void mates(boolean on) {
			party(on);
			AuraConfig.COMBO_PARTY_PROTECTION = false;
		}

		/** What the other player loses by this. */
		float costs(Runnable what) {
			o().setHealth(20);
			o().invulnerableTime = 0;
			what.run();
			return 20 - o().getHealth();
		}

		/** +x is where the test player looks. */
		void at(ServerPlayer x, double ahead, double right) {
			x.teleportTo(level, home.x + ahead, home.y, home.z + right, -90, 0);
			x.setOnGround(true);
			x.fallDistance = 0;
		}

		void look(float yaw, float pitch) {
			p().setYRot(yaw);
			p().setYHeadRot(yaw);
			p().setXRot(pitch);
		}

		/** 200 health, no armour, so what they lose can be read off. */
		<T extends Mob> T husk(EntityType<T> type, double ahead, double right, boolean ai) {
			T e = mob(type, level, home.add(ahead, 0, right), ai);
			if (type != EntityType.HUSK) return e;
			e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
			e.getAttribute(Attributes.ARMOR).setBaseValue(0);
			e.setHealth(200);
			return e;
		}

		/** One that may be steered. */
		Mob weak(double ahead) {
			Mob e = husk(EntityType.HUSK, ahead, 0, true);
			e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
			return e;
		}

		double lost(LivingEntity e) {
			return (e.getMaxHealth() - e.getHealth()) / AuraAbilities.scaled(e, 1);
		}

		String at(Vec3 v) {
			Vec3 d = v.subtract(home);
			return "(" + f(d.x) + " " + f(d.y) + " " + f(d.z) + ")";
		}

		int bodies() {
			return level.getEntitiesOfClass(SpiritBody.class, new AABB(home, home).inflate(200)).size();
		}

		int items() {
			return level.getEntitiesOfClass(ItemEntity.class, new AABB(home, home).inflate(60)).stream().mapToInt(i -> i.getItem().getCount()).sum();
		}

		int orbs() {
			return level.getEntitiesOfClass(ExperienceOrb.class, new AABB(home, home).inflate(60)).size();
		}

		boolean soul() {
			return SpiritState.isSoul(p());
		}

		boolean ghost(ServerPlayer x) {
			return SpiritState.isGhost(x);
		}

		long left(Ability a) {
			return AuraAbilities.cooldownTicksLeft(p(), a, server.getTickCount());
		}

		/** The cooldowns count from here on. */
		void clocks() {
			state.cooldownsDisabled = false;
			AuraAbilities.clearCooldowns(p());
		}

		double factor() {
			return com.toast.aurapoints.ability.Mastery.cooldown(p(), 1000) / 1000.0;
		}

		void start() {
			level.setWeatherParameters(12000, 0, false, false);
			level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING).set(false, server);
			level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DO_IMMEDIATE_RESPAWN).set(true, server);
			level.setDayTime(18000);
			for (int x = -30; x <= 50; x++) for (int z = -14; z <= 14; z++) built.add(floor.offset(x, 0, z));
			built.forEach(b -> level.setBlockAndUpdate(b, Blocks.STONE.defaultBlockState()));
			try {
				me.join(level);
				other.join(level);
			} catch (Exception e) {
				AuraPoints.LOGGER.error("[spirittest] no players", e);
				running = false;
				return;
			}
			ticks();
			// (freshly joined players can't be hurt for three seconds)
			then(70, this::clean);
			body();
			punch();
			possess();
			haunt();
			kill();
			seance();
			lantern();
			business();
			hunt();
			end();
			next();
		}

		// --- Leave Body ---

		void body() {
			then(2, () -> {
				clean();
				p().hurt(level.damageSources().playerAttack(o()), 4);
				had = 20 - p().getHealth();
				clean();
				p().setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
				p().getAttributes();
			});
			then(3, () -> {
				p().hurt(level.damageSources().playerAttack(o()), 4);
				spot = new Vec3(20 - p().getHealth(), 0, 0); // with armour
				clean();
				a = husk(EntityType.HUSK, 6, 0, true);
				a.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
				((Mob) a).setTarget(p());
				double speed = p().getAttributeValue(Attributes.MOVEMENT_SPEED);
				log("Come Here in the body: " + cast(p(), Ability.LEAVE_BODY, CastMode.SNEAK) + " (must be false)");
				boolean fired = cast(p(), Ability.LEAVE_BODY, CastMode.TAP);
				log("Leave Body " + fired + ", a soul " + soul() + ", bodies " + bodies() + ", speed x" + f(p().getAttributeValue(Attributes.MOVEMENT_SPEED) / speed) + " (must be true true 1 x" + f(1 + AuraConfig.SPIRIT_BODY_SPEED) + ")");
				log("the husk goes for " + ((Mob) a).getTarget() + " (must be the SpiritBody)");
				at(p(), 8, 3);
			});
			then(2, () -> {
				float h = p().getHealth();
				boolean hit = p().hurt(level.damageSources().playerAttack(o()), 4) | p().hurt(level.damageSources().mobAttack((Mob) a), 4);
				log("the soul is hit: " + hit + " " + f(h - p().getHealth()) + " (must be false 0.00)");
				SpiritBody body = Spirit.devBody(p());
				hit = body.hurt(level.damageSources().playerAttack(o()), 4);
				float once = h - p().getHealth();
				body.hurt(level.damageSources().playerAttack(o()), 4);
				log("the body is hit for 4: " + hit + " " + f(once) + ", again at once " + f(h - p().getHealth()) + ", the soul stays out " + soul() + ", by " + p().getLastHurtByMob() + " (must be true " + f(had) + " " + f(had) + " true, by SpiritOther)");
				log("the soul hits: " + swing(a) + ", stands at " + at(p().position()) + " (must be 0.00, (8.00 0.00 3.00))");
				level.addFreshEntity(new ItemEntity(level, p().getX(), p().getY(), p().getZ(), new ItemStack(Items.DIAMOND)));
				level.setBlockAndUpdate(floor.offset(9, 1, 3), Blocks.CHEST.defaultBlockState());
			});
			then(45, () -> {
				var at = floor.offset(9, 1, 3);
				p().gameMode.useItemOn(p(), level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(at), net.minecraft.core.Direction.UP, at, false));
				log("the soul picks up " + p().getInventory().countItem(Items.DIAMOND) + ", opens the chest " + (p().containerMenu != p().inventoryMenu) + " (must be 0 false)");
				level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
				log("other keys: Wild Hunt " + refused(Ability.WILD_HUNT) + ", out packets " + me.got("out") + ", bodyhit " + me.got("bodyhit") + ", range " + me.got("range") + " (must be refused, 3-4 with 8 numbers, 1, 24)");
				p().setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
				p().invulnerableTime = 0;
				at(p(), 25.4, 0);
			});
			then(2, () -> {
				log("24 blocks at most: " + at(p().position()) + " still a soul " + soul() + " (must be the last place inside, true)");
				float h = p().getHealth();
				Spirit.devBody(p()).hurt(level.damageSources().playerAttack(o()), 4);
				log("in armour the body's 4 cost " + f(h - p().getHealth()) + " (must be " + f(spot.x) + ")");
				p().setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
			});
			then(12, () -> {
				p().setHealth(20);
				Spirit.devBody(p()).hurt(level.damageSources().playerAttack(o()), 8);
				log("a hit of 8: a soul " + soul() + " at " + at(p().position()) + ", bodies " + bodies() + ", husk goes for " + ((Mob) a).getTarget() + ", " + me.got("in") + " (must be false (0 0 0) 0, SpiritTest, 1x HOW 0)");
				clean();
				clocks();
				cast(p(), Ability.LEAVE_BODY, CastMode.TAP);
				log("out: cooldown " + left(Ability.LEAVE_BODY) + " (must be 0, it starts on the way back)");
				at(p(), 5, 2);
			});
			then(10, () -> {
				log("the key on the press: " + Spirit.pressed(p(), Ability.LEAVE_BODY, false) + ", at " + at(p().position()) + ", cooldown " + left(Ability.LEAVE_BODY) + " (must be true (0 0 0) " + Math.round(AuraConfig.SPIRIT_BODY_COOLDOWN_TICKS * factor()) + ")");
				clocks();
				cast(p(), Ability.LEAVE_BODY, CastMode.TAP);
				at(p(), 6, 2);
			});
			then(10, () -> {
				log("Come Here " + cast(p(), Ability.LEAVE_BODY, CastMode.SNEAK) + ", at " + at(p().position()) + ", bodies " + bodies() + ", cooldown " + left(Ability.LEAVE_BODY) + ", " + me.got("in") + " (must be true (6 0 2) 0 "
						+ Math.round(AuraConfig.SPIRIT_BODY_COOLDOWN_TICKS * AuraConfig.SPIRIT_COME_COOLDOWN_FACTOR * factor()) + ", HOW 1)");
				clean();
				cast(p(), Ability.LEAVE_BODY, CastMode.TAP);
				at(p(), 5, 0);
				count = server.getTickCount();
			});
			then(AuraConfig.SPIRIT_BODY_TICKS - 5, () -> log("shortly before the end a soul " + soul() + " (must be true)"));
			then(8, () -> {
				log("time is up: a soul " + soul() + " at " + at(p().position()) + " (must be false (0 0 0))");
				data = kit(p(), Branch.POLTERGEIST);
				cast(p(), Ability.LEAVE_BODY, CastMode.TAP);
			});
			then(AuraConfig.SPIRIT_BRANCH_POLTERGEIST_BODY_TICKS + 3, () -> {
				log("a poltergeist's time is up after 6 s: " + !soul() + " (must be true)");
				clean();
				give(p(), 3);
				cast(p(), Ability.LEAVE_BODY, CastMode.TAP);
				count = me.died();
				at(p(), 7, 0);
			});
			then(3, () -> {
				Spirit.devSettled(p());
				Spirit.devBody(p()).hurt(level.damageSources().playerAttack(o()), 500);
				log("killed in the body: dead " + p().isDeadOrDying() + ", deaths +" + (me.died() - count) + ", at " + at(p().position()) + ", bodies " + bodies() + ", items " + items() + " (must be true +1 (0 0 0) 0 3)");
			});
			then(3, () -> {
				log("the message: " + me.deaths + " (must be 1, slain by SpiritOther)");
				clean();
				cast(p(), Ability.LEAVE_BODY, CastMode.TAP);
				at(p(), 7, 0);
			});
			then(3, () -> {
				server.getPlayerList().remove(p());
				log("logged out as a soul: bodies " + bodies() + ", saved at " + at(p().position()) + " (must be 0 (0 0 0))");
				try {
					me.join(level);
				} catch (Exception e) {
					AuraPoints.LOGGER.error("[spirittest] no way back", e);
				}
			});
			then(70, () -> {
				log("back in at " + at(p().position()) + ", a soul " + soul() + ", speed " + f(p().getAttributeValue(Attributes.MOVEMENT_SPEED)) + " (must be (0 0 0) false 0.10)");
				clean();
				cast(p(), Ability.LEAVE_BODY, CastMode.TAP);
				at(p(), 7, 0);
			});
			then(3, () -> {
				ServerLevel nether = server.getLevel(Level.NETHER);
				p().teleportTo(nether, 0.5, 200, 0.5, 0, 0);
				log("taken to another world: in " + p().level().dimension().location() + ", a soul " + soul() + ", bodies " + bodies() + " (must be the_nether false 0)");
			});
			then(3, () -> {
				at(p(), 0, 0);
				clean();
				cast(p(), Ability.LEAVE_BODY, CastMode.TAP);
			});
			then(3, () -> {
				at(p(), 45, 0);
			});
			then(2, () -> {
				log("teleported 45 blocks away: at " + at(p().position()) + ", a soul " + soul() + ", bodies " + bodies() + " (must be (45 0 0) false 0)");
				clean();
				cast(p(), Ability.LEAVE_BODY, CastMode.TAP);
				at(p(), 5, 0);
			});
			then(2, () -> {
				Spirit.devBody(p()).discard();
			});
			then(2, () -> {
				log("the body is gone from the world: a soul " + soul() + " at " + at(p().position()) + " (must be false (0 0 0))");
				clean();
				cast(p(), Ability.LEAVE_BODY, CastMode.TAP);
				at(p(), 5, 0);
			});
			then(2, () -> {
				data.aura = AuraType.FIRE;
			});
			then(2, () -> {
				log("another aura: a soul " + soul() + ", bodies " + bodies() + " (must be false 0)");
				clean();
				// Soul Cast through a wall
				for (int y = 1; y <= 4; y++) for (int z = -4; z <= 4; z++) level.setBlockAndUpdate(floor.offset(5, y, z), Blocks.STONE.defaultBlockState());
				a = husk(EntityType.HUSK, 15, 3, false);
				b = husk(EntityType.HUSK, 15, 9, false);
				log("Soul Cast " + cast(p(), Ability.LEAVE_BODY, CastMode.CHARGED) + ", " + me.got("cast") + " (must be true, 40 16)");
			});
			then(AuraConfig.SPIRIT_CAST_TICKS + 3, () -> {
				log("it shows " + me.got("reveal") + " (must be " + AuraConfig.SPIRIT_CAST_GLOW_TICKS + "," + a.getId() + "), the other one sees " + other.got("reveal") + " (must be 0x)");
				for (int y = 1; y <= 4; y++) for (int z = -4; z <= 4; z++) level.setBlockAndUpdate(floor.offset(5, y, z), Blocks.AIR.defaultBlockState());
				a.setHealth(40);
				me.fx.clear();
				a.moveTo(home.x + 8, home.y, home.z);
			});
			then(12, () -> log("Second Sight: " + me.got("sight") + " (must name " + a.getId() + ", not " + b.getId() + ")"));
		}

		String refused(Ability a) {
			return cast(p(), a, CastMode.TAP) ? "not refused" : "refused";
		}

		/** What a plain blow of the test player does. */
		String swing(LivingEntity e) {
			float h = e.getHealth();
			e.invulnerableTime = 0;
			p().attack(e);
			return f(h - e.getHealth());
		}

		void give(ServerPlayer x, int diamonds) {
			x.getInventory().add(new ItemStack(Items.DIAMOND, diamonds));
		}

		// --- Soul Punch ---

		void punch() {
			then(2, () -> {
				clean();
				a = husk(EntityType.HUSK, 2.5, 0, true);
				((Mob) a).setTarget(o());
				clocks();
				log("Soul Punch " + cast(p(), Ability.SOUL_PUNCH, CastMode.TAP) + ", damage " + f(lost(a)) + ", cooldown " + left(Ability.SOUL_PUNCH) + ", " + me.got("punch") + " (must be true " + f(AuraConfig.SPIRIT_PUNCH_DAMAGE) + " "
						+ Math.round(AuraConfig.SPIRIT_PUNCH_COOLDOWN_TICKS * factor()) + ")");
				spot = a.position();
				float h = o().getHealth();
				o().hurt(level.damageSources().mobAttack(a), 4);
				log("a limp mob's blow costs " + f(h - o().getHealth()) + " (must be 0.00)");
				a.setDeltaMovement(Vec3.ZERO);
			});
			then(AuraConfig.SPIRIT_PUNCH_MOB_TICKS - 6, () -> {
				spot = a.position();
			});
			then(3, () -> log("limp: it went " + f(a.position().distanceTo(spot)) + " in the last 3 ticks (must be 0.00)"));
			then(40, () -> {
				log("its soul is back: it went " + f(a.position().distanceTo(spot)) + " towards its target (must be over 1)");
				clean();
				a = husk(EntityType.WITHER, 3, 0, false);
				log("a boss: " + cast(p(), Ability.SOUL_PUNCH, CastMode.TAP) + " " + me.got("punch") + " (must be true, 0 ticks)");
				clean();
				data = kit(p(), Branch.SHEPHERD);
				a = husk(EntityType.HUSK, 2.5, 0, false);
				cast(p(), Ability.SOUL_PUNCH, CastMode.TAP);
				log("a shepherd's punch: " + f(lost(a)) + " (must be " + f(AuraConfig.SPIRIT_PUNCH_DAMAGE * AuraConfig.SPIRIT_BRANCH_SHEPHERD_PUNCH) + ")");
				clean();
				o().teleportTo(level, home.x + 2.5, home.y, home.z, 90, 0);
				party(true);
				log("a friend is not punched: " + cast(p(), Ability.SOUL_PUNCH, CastMode.TAP) + " (must be false)");
				mates(true);
				log("nor with party protection off: " + cast(p(), Ability.SOUL_PUNCH, CastMode.TAP) + ", lost " + f(20 - o().getHealth()) + " (must be false 0.00)");
				other.fx.clear();
				log("but Possess at a friend " + cast(p(), Ability.SOUL_PUNCH, CastMode.SNEAK) + ", they get " + other.got("stumble") + " (must be true, 1x stumble)");
				party(false);
				log("another player is: " + cast(p(), Ability.SOUL_PUNCH, CastMode.TAP) + ", lost " + f(20 - o().getHealth()) + ", stunned " + com.toast.aurapoints.ability.Stun.isStunned(o()) + ", " + me.got("punch") + " (must be true, over 0, true, 25 ticks)");
				o().invulnerableTime = 0;
				cast(p(), Ability.SOUL_PUNCH, CastMode.TAP);
				log("again at once: " + me.got("punch") + " (must be 0 ticks)");
			});
			then(AuraConfig.SPIRIT_PUNCH_PLAYER_TICKS + 3, () -> {
				log("stunned " + com.toast.aurapoints.ability.Stun.isStunned(o()) + " (must be false)");
				other.fx.clear();
				log("Possess at a player " + cast(p(), Ability.SOUL_PUNCH, CastMode.SNEAK) + ", they get " + other.got("stumble") + ", steering " + SpiritState.isPossessing(p()) + " (must be true 20 false)");
				log("Haunt at a player " + cast(p(), Ability.SOUL_PUNCH, CastMode.CHARGED) + ", they get " + other.got("haunt") + ", you " + me.got("haunt") + " (must be true 120, 0x)");
				clean();
				kit(o(), null);
				a = null;
				cast(p(), Ability.LEAVE_BODY, CastMode.TAP);
				at(p(), 0, 6);
				at(o(), -2.5, 0);
				o().setYRot(-90);
				o().setXRot(0);
				float h = p().getHealth();
				log("their Soul Punch at the body you left: " + cast(o(), Ability.SOUL_PUNCH, CastMode.TAP) + ", you lose " + f(h - p().getHealth()) + " (must be true, over 0)");
			});
		}

		// --- Possess ---

		void possess() {
			then(2, () -> {
				clean();
				a = weak(6);
				b = husk(EntityType.HUSK, 6, 8, false);
				((Mob) a).setTarget(p());
				clocks();
				log("Possess " + cast(p(), Ability.SOUL_PUNCH, CastMode.SNEAK) + ", steering " + SpiritState.isPossessing(p()) + ", cooldown " + left(Ability.SOUL_PUNCH) + ", " + me.got("possess") + ", body " + bodies() + " (must be true true "
						+ Math.round(AuraConfig.SPIRIT_PUNCH_COOLDOWN_TICKS * AuraConfig.SPIRIT_POSSESS_COOLDOWN_FACTOR * factor()) + ", 160, 1)");
				look(0, 0);
				spot = a.position();
				Spirit.keys(p(), 1);
			});
			then(20, () -> {
				Vec3 went = a.position().subtract(spot);
				log("W for a second, looking to +z: it went (" + f(went.x) + " " + f(went.z) + "), you stand at " + at(p().position()) + " (must be about 0 and 2.5 to 6; (0 0 0))");
				Spirit.keys(p(), 0);
				a.moveTo(home.x + 6, home.y, home.z + 6.4);
				a.setDeltaMovement(Vec3.ZERO);
			});
			then(3, () -> {
				float h = b.getHealth();
				Spirit.strike(p());
				float once = h - b.getHealth();
				b.invulnerableTime = 0;
				Spirit.strike(p());
				log("its blow at the one ahead: " + f(once) + ", again at once " + f(h - b.getHealth()) + " (must be over 1, the same)");
				mates(true);
				float mate = costs(() -> o().hurt(level.damageSources().mobAttack(a), 4));
				party(false);
				log("its blow at a friend of yours: " + f(mate) + ", at another player " + f(costs(() -> o().hurt(level.damageSources().mobAttack(a), 4))) + " (must be 0.00, over 0)");
				float mine = p().getHealth();
				Spirit.devBody(p()).hurt(level.damageSources().mobAttack(a), 4);
				log("it can't hurt your body: " + f(mine - p().getHealth()) + ", Ultimate " + refused(Ability.WILD_HUNT) + " (must be 0.00 refused)");
				log("press again: " + Spirit.pressed(p(), Ability.SOUL_PUNCH, false) + ", steering " + SpiritState.isPossessing(p()) + ", a soul " + soul() + ", bodies " + bodies() + ", " + me.got("possess") + " (must be true false false 0, LEFT 0)");
				((Mob) a).setTarget(p());
				spot = a.position();
			});
			then(40, () -> {
				log("its own mind again: it came " + f(spot.distanceTo(a.position())) + " towards you, no AI off " + !((Mob) a).isNoAi() + " (must be over 1 true)");
				clean();
				a = husk(EntityType.CREEPER, 5, 0, true);
				b = husk(EntityType.HUSK, 6.5, 0, false);
				b.moveTo(home.x + 5, home.y, home.z + 2);
				cast(p(), Ability.SOUL_PUNCH, CastMode.SNEAK);
			});
			then(4, () -> Spirit.strike(p()));
			then(40, () -> {
				int holes = 0;
				for (BlockPos q : built) if (level.getBlockState(q).isAir()) holes++;
				log("a steered creeper: gone " + a.isRemoved() + ", the husk lost " + f(200 - b.getHealth()) + ", holes " + holes + ", you are back " + !soul() + ", bodies " + bodies() + " (must be true over 5 0 true 0)");
				clean();
				a = husk(EntityType.WARDEN, 6, 0, false);
				log("a boss " + cast(p(), Ability.SOUL_PUNCH, CastMode.SNEAK) + " (must be false)");
				clean();
				a = weak(6);
				cast(p(), Ability.SOUL_PUNCH, CastMode.SNEAK);
			});
			then(3, () -> a.kill());
			then(3, () -> {
				log("the steered mob dies: steering " + SpiritState.isPossessing(p()) + ", a soul " + soul() + ", bodies " + bodies() + " (must be false false 0)");
				clean();
				a = weak(6);
				cast(p(), Ability.SOUL_PUNCH, CastMode.SNEAK);
			});
			then(AuraConfig.SPIRIT_POSSESS_TICKS + 4, () -> log("8 s are over: steering " + SpiritState.isPossessing(p()) + ", a soul " + soul() + " (must be false false)"));
		}

		// --- Haunt ---

		void haunt() {
			then(2, () -> {
				clean();
				data = kit(p(), Branch.POLTERGEIST);
				a = husk(EntityType.HUSK, 8, 0, true);
				((Mob) a).setTarget(p());
				clocks();
				log("Haunt " + cast(p(), Ability.SOUL_PUNCH, CastMode.CHARGED) + ", cooldown " + left(Ability.SOUL_PUNCH) + ", it goes for the false one " + (((Mob) a).getTarget() == Spirit.devBait(a) && Spirit.devBait(a) != null) + " (must be true "
						+ Math.round(AuraConfig.SPIRIT_PUNCH_COOLDOWN_TICKS * AuraConfig.SPIRIT_HAUNT_COOLDOWN_FACTOR * factor()) + " true)");
				((Mob) a).setTarget(p());
				log("told to go for you: " + ((Mob) a).getTarget() + " (must be a SpiritBody)");
				spot = Spirit.devBait(a).position();
			});
			then(AuraConfig.SPIRIT_HAUNT_TICKS - 5, () -> log("the false one moved " + f(spot.distanceTo(Spirit.devBait(a).position())) + ", things thrown " + me.got("thrown") + ", damage " + f(lost(a)) + " (must be over 0, 6x, " + f(5 * AuraConfig.SPIRIT_BRANCH_POLTERGEIST_THROW_DAMAGE) + "), you lost " + f(20 - p().getHealth()) + " (must be 0.00)"));
			then(8, () -> log("over: false ones " + bodies() + ", held in memory " + Spirit.devLeft() + " (must be 0 0)"));
			then(2, () -> {
				clean();
				data = kit(p(), Branch.POLTERGEIST);
				mates(true);
				at(o(), 6, 0);
				o().setHealth(20);
				me.fx.clear();
				other.fx.clear();
				log("a friend can be haunted: " + cast(p(), Ability.SOUL_PUNCH, CastMode.CHARGED) + ", they get " + other.got("haunt") + " (must be true, 1x haunt)");
			});
			then(60, () -> {
				log("but nothing is thrown at them: " + me.got("thrown") + ", lost " + f(20 - o().getHealth()) + " (must be 0x, 0.00)");
				party(false);
				clean();
				com.toast.aurapoints.ability.Chains.forget(p().getUUID()); // else the next Last Kill is a Jump Scare
			});
		}

		// --- Last Kill ---

		void slay(LivingEntity e) {
			e.invulnerableTime = 0;
			e.hurt(level.damageSources().playerAttack(p()), 1000);
		}

		void kill() {
			then(2, () -> {
				clean();
				a = mob(EntityType.HUSK, level, home.add(3, 0, 0), false);
				a.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
				slay(a);
			});
			then(25, () -> {
				level.getEntitiesOfClass(ItemEntity.class, new AABB(home, home).inflate(30)).forEach(Entity::discard);
				level.getEntitiesOfClass(ExperienceOrb.class, new AABB(home, home).inflate(30)).forEach(Entity::discard);
				b = husk(EntityType.HUSK, 6, 0, false);
				clocks();
				party(true);
				log("Last Kill " + cast(p(), Ability.LAST_KILL, CastMode.TAP) + ", cooldown " + left(Ability.LAST_KILL) + ", " + me.got("kill") + ", in its hand " + (ghostMob() == null ? null : ghostMob().getMainHandItem()) + " (must be true "
						+ Math.round(AuraConfig.SPIRIT_LAST_COOLDOWN_TICKS * factor()) + ", husk 160 160 1, an iron sword)");
				a = ghostMob();
				float h = o().getHealth();
				o().hurt(level.damageSources().mobAttack(a), 5);
				float friend = h - o().getHealth();
				b.hurt(level.damageSources().mobAttack(a), 10);
				log("its blow of 10: " + f(200 - b.getHealth()) + ", at a friend " + f(friend) + " (must be " + f(10 * AuraConfig.SPIRIT_LAST_SMALL_DAMAGE) + " 0.00)");
				b.setHealth(200);
			});
			then(80, () -> {
				log("it fights: " + f(200 - b.getHealth()) + " damage in 4 s, goes for " + ((Mob) a).getTarget() + " (must be over 2, the husk)");
				a.invulnerableTime = 0;
				a.hurt(level.damageSources().mobAttack((Mob) b), 1000);
				log("beaten: removed " + a.isRemoved() + ", " + me.got("killgone") + " (must be true 1x)");
			});
			then(3, () -> {
				log("it leaves items " + items() + ", xp " + orbs() + " (must be 0 0)");
				log("again, with the chain: Soul Cast, Soul Punch held, Last Kill");
				com.toast.aurapoints.ability.Chains.forget(p().getUUID());
				state.cooldownsDisabled = true;
				boolean haunted = cast(p(), Ability.SOUL_PUNCH, CastMode.CHARGED);
				boolean fired = cast(p(), Ability.LAST_KILL, CastMode.TAP);
				log("haunted " + haunted + ", raised " + fired + ", chain " + com.toast.aurapoints.ability.Chains.active(p()) + ", power " + f(Spirit.devPower(p())) + " (must be true true Jump Scare " + f(AuraConfig.SPIRIT_LAST_SMALL_DAMAGE * 1.4) + ")");
			});
			then(AuraConfig.SPIRIT_LAST_SMALL_TICKS + 3, () -> {
				log("8 s later: ghosts " + (ghostMob() == null ? 0 : 1) + " (must be 0)");
				clean();
				Slime s = mob(EntityType.SLIME, level, home.add(4, 0, 0), false);
				s.setSize(2, true);
				a = s;
				slay(a);
			});
			then(25, () -> {
				level.getEntitiesOfClass(Slime.class, new AABB(home, home).inflate(30)).forEach(Entity::discard);
				cast(p(), Ability.LAST_KILL, CastMode.TAP);
				Mob g = ghostMob();
				int size = g instanceof Slime s ? s.getSize() : 0;
				g.hurt(level.damageSources().generic(), 1000);
				log("a slime of size " + size + ", beaten: slimes left " + level.getEntitiesOfClass(Slime.class, new AABB(home, home).inflate(30)).stream().filter(x -> !x.isRemoved()).count() + " (must be 2 0)");
				clean();
				a = mob(EntityType.CREEPER, level, home.add(4, 0, 0), false);
				slay(a);
			});
			then(25, () -> {
				b = husk(EntityType.HUSK, 5, 0, false);
				log("a creeper's ghost " + cast(p(), Ability.LAST_KILL, CastMode.TAP) + " (must be true)");
			});
			then(80, () -> {
				int holes = 0;
				for (BlockPos q : built) if (level.getBlockState(q).isAir()) holes++;
				log("it blew up: ghosts " + (ghostMob() == null ? 0 : 1) + ", the husk lost " + f(200 - b.getHealth()) + ", you " + f(20 - p().getHealth()) + ", holes " + holes + " (must be 0, over 3, 0.00, 0)");
				clean();
				a = mob(EntityType.IRON_GOLEM, level, home.add(4, 0, 0), false);
				slay(a);
			});
			then(25, () -> {
				b = husk(EntityType.HUSK, 8, 0, true);
				((Mob) b).setTarget(p());
				cast(p(), Ability.LAST_KILL, CastMode.TAP);
			});
			then(15, () -> log("a golem only scares: " + me.got("kill") + ", the husk goes for " + ((Mob) b).getTarget() + " (must be 50 50 0, the golem)"));
			then(AuraConfig.SPIRIT_LAST_BIG_TICKS - 10, () -> {
				log("2.5 s later ghosts " + (ghostMob() == null ? 0 : 1) + " (must be 0)");
				clean();
				o().hurt(level.damageSources().playerAttack(p()), 1000);
			});
			then(3, () -> {
				log("a player's ghost " + cast(p(), Ability.LAST_KILL, CastMode.TAP) + ", " + me.got("kill") + ", head " + (ghostMob() == null ? null : ghostMob().getItemBySlot(EquipmentSlot.HEAD)) + " (must be true, minecraft:player 50 50 0, a player head)");
				clean();
			});
		}

		Mob ghostMob() {
			return level.getEntitiesOfClass(Mob.class, new AABB(home, home).inflate(60), e -> Spirit.isRaised(e) && !e.isRemoved()).stream().findFirst().orElse(null);
		}

		// --- Seance ---

		void seance() {
			then(2, () -> {
				clean();
				at(p(), -22, 10);
				a = mob(EntityType.HUSK, level, home.add(-18, 0, 10), false);
				a.hurt(level.damageSources().playerAttack(p()), 1);
			});
			then(60, () -> {
				at(p(), -21, 11);
				slay(a);
				me.fx.clear();
				clocks();
				log("Seance " + cast(p(), Ability.LAST_KILL, CastMode.SNEAK) + ", cooldown " + left(Ability.LAST_KILL) + ", " + me.got("seance") + " (must be true " + Math.round(AuraConfig.SPIRIT_SEANCE_COOLDOWN_TICKS * factor()) + ", at the husk)");
			});
			then(3, () -> {
				for (String s : me.fx) if (s.startsWith("trace,")) log("trace " + s.substring(0, Math.min(170, s.length())) + "... " + (s.split(";").length - 1) + " pictures (must be v husk and k SpiritTest with about 30 each: the jump here, 60 ticks ago, began a new track)");
				int[] n = Spirit.devCounts();
				log("lanterns, ghosts, recorded mobs, deaths: " + n[0] + " " + n[1] + " " + n[2] + " " + n[3] + " (must be 0 0 0, up to 64)");
				// as many fights as there can be
				for (int i = 0; i < 90; i++) mob(EntityType.HUSK, level, home.add(-20 + i % 10, 0, -10 + i / 10.0), false).hurt(level.damageSources().playerAttack(p()), 1);
				long t = System.nanoTime();
				for (int i = 0; i < 200; i++) Spirit.tickAll(server);
				log("90 fights at once: recorded " + Spirit.devCounts()[2] + ", 200 server ticks of Spirit take " + (System.nanoTime() - t) / 1000 + " us (must be 48, far under 200 x 50000)");
				clean();
				at(p(), 40, 10);
				log("nobody died here: " + cast(p(), Ability.LAST_KILL, CastMode.SNEAK) + " (must be false)");
			});
		}

		// --- Soul Lantern ---

		void blow(ServerPlayer x, LivingEntity by) {
			x.invulnerableTime = 0;
			x.hurt(level.damageSources().mobAttack(by), 500);
		}

		void lit(boolean shepherd) {
			clean();
			if (shepherd) data = kit(p(), Branch.SHEPHERD);
			party(true);
			cast(p(), Ability.LAST_KILL, CastMode.CHARGED);
			at(o(), 6, 0);
			give(o(), 4);
			a = husk(EntityType.HUSK, 8, 0, false);
			count = other.died();
		}

		void lantern() {
			then(2, () -> {
				lit(false);
				clocks();
				log("Soul Lantern " + cast(p(), Ability.LAST_KILL, CastMode.CHARGED) + ", cooldown " + left(Ability.LAST_KILL) + ", lanterns " + Spirit.devCounts()[0] + ", " + me.got("lantern") + " (must be true "
						+ Math.round(AuraConfig.SPIRIT_LAST_COOLDOWN_TICKS * AuraConfig.SPIRIT_LANTERN_COOLDOWN_FACTOR * factor()) + " 1, 8.00 300 300)");
				o().setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
				blow(o(), a);
				log("with a totem: a ghost " + ghost(o()) + ", totem left " + o().getOffhandItem().getCount() + ", alive " + o().isAlive() + " (must be false 0 true)");
				blow(o(), a);
				log("a friend dies in the light: dead " + o().isDeadOrDying() + ", a ghost " + ghost(o()) + ", deaths +" + (other.died() - count) + ", items " + items() + ", " + other.got("soul") + " (must be false true +0 0, WHY 1 100 100)");
				float h = a.getHealth();
				o().attack(a);
				blow(o(), a);
				log("the ghost hits " + f(h - a.getHealth()) + ", is hit " + f(1 - o().getHealth()) + " (must be 0.00 0.00)");
			});
			then(12, () -> at(o(), 1.2, 0.3));
			then(3, () -> {
				log("touched the lantern: a ghost " + ghost(o()) + ", health " + f(o().getHealth()) + ", diamonds " + o().getInventory().countItem(Items.DIAMOND) + ", " + me.got("back") + ", " + me.got("lanterngone") + " (must be false " + f(20 * AuraConfig.SPIRIT_LANTERN_HEALTH) + " 4 1x, HOW 1)");
				at(o(), 5, 0);
				cast(p(), Ability.LAST_KILL, CastMode.CHARGED);
				state.cooldownsDisabled = true;
				cast(p(), Ability.LAST_KILL, CastMode.CHARGED);
				blow(o(), a);
				log("again within 2 min: dead " + o().isDeadOrDying() + ", deaths +" + (other.died() - count) + ", items " + items() + " (must be true +1 4)");
			});
			then(3, () -> lit(true));
			then(2, () -> {
				log("a shepherd's lantern: " + me.got("lantern") + " (must be 12.00 500 500)");
				at(o(), 11, 0);
				blow(o(), a);
				at(o(), -3, 0);
			});
			then(AuraConfig.SPIRIT_LANTERN_SOUL_TICKS - 5, () -> log("still a ghost " + ghost(o()) + " (must be true)"));
			then(8, () -> {
				log("too slow: dead " + o().isDeadOrDying() + ", deaths +" + (other.died() - count) + ", items " + items() + ", fell at " + at(o().position()) + ", told " + other.deaths + ", ghosts " + Spirit.devCounts()[1] + " (must be true +1 4 (11 0 0), once by the Husk, 0)");
				lit(true);
				blow(o(), a);
			});
			then(12, () -> at(o(), 1.2, 0));
			then(3, () -> {
				log("a shepherd's friend: health " + f(o().getHealth()) + " (must be " + f(20 * AuraConfig.SPIRIT_BRANCH_SHEPHERD_LANTERN_HEALTH) + ")");
				lit(false);
				blow(o(), a);
			});
			then(5, () -> {
				server.getPlayerList().remove(o());
				log("logs out as a ghost: items " + items() + ", deaths +" + (other.died() - count) + ", health " + f(o().getHealth()) + ", ghosts " + Spirit.devCounts()[1] + " (must be 4 +1 0.00 0)");
				try {
					other.join(level);
				} catch (Exception e) {
					AuraPoints.LOGGER.error("[spirittest] no way back", e);
				}
			});
			then(3, () -> {
				log("back in: dead " + o().isDeadOrDying() + ", deaths +" + (other.died() - count) + ", diamonds on them " + o().getInventory().countItem(Items.DIAMOND) + ", items " + items() + " (must be true +1 0 4)");
				clean();
			});
			then(70, () -> {
				lit(false);
				at(p(), 5, 1);
				p().invulnerableTime = 0;
				Spirit.devSettled(p());
				blow(p(), a);
				log("your own lantern doesn't save you: dead " + p().isDeadOrDying() + ", a ghost " + ghost(p()) + " (must be true false)");
			});
			then(3, () -> {
				lit(false);
				blow(o(), a);
				o().hurt(level.damageSources().fellOutOfWorld(), 500);
				log("the void doesn't wait: dead " + o().isDeadOrDying() + ", deaths +" + (other.died() - count) + ", items " + items() + " (must be true +1 4)");
			});
		}

		// --- Unfinished Business ---

		void business() {
			then(3, () -> {
				clean();
				give(p(), 5);
				a = husk(EntityType.HUSK, 3, 0, false);
				b = husk(EntityType.HUSK, 3, 3, false);
				count = me.died();
				blow(p(), a);
				log("killed by a husk: dead " + p().isDeadOrDying() + ", a ghost " + ghost(p()) + ", items " + items() + ", " + me.got("soul") + " (must be false true 0, WHY 2 120 120)");
				a.setHealth(200);
				b.setHealth(200);
				float h = hit(a, 10), other = hit(b, 10);
				log("the ghost's 10: its killer " + f(h) + ", another " + f(other) + " (must be " + f(10 * AuraConfig.SPIRIT_BUSINESS_DAMAGE) + " 0.00)");
				a.setHealth(200);
				log("Soul Punch at its killer " + cast(p(), Ability.SOUL_PUNCH, CastMode.TAP) + ", Leave Body " + refused(Ability.LEAVE_BODY) + ", husk goes for " + ((Mob) a).getTarget() + " (must be true refused null)");
				at(p(), 2, 2);
			});
			then(5, () -> {
				a.setHealth(1);
				hit(a, 10);
				log("settled: a ghost " + ghost(p()) + ", health " + f(p().getHealth()) + ", at " + at(p().position()) + ", deaths +" + (me.died() - count) + ", " + me.got("back") + " (must be false " + f(20 * AuraConfig.SPIRIT_BUSINESS_HEALTH) + " (2 0 2) +0 1x)");
				state.cooldownsDisabled = false;
				blow(p(), b);
				log("again within 5 min: dead " + p().isDeadOrDying() + ", deaths +" + (me.died() - count) + ", items " + items() + " (must be true +1 5 and what the husk left)");
			});
			then(3, () -> {
				clean();
				give(p(), 5);
				a = husk(EntityType.HUSK, 3, 0, false);
				count = me.died();
				blow(p(), a);
				at(p(), 9, 4);
			});
			then(AuraConfig.SPIRIT_BUSINESS_TICKS + 3, () -> {
				log("not settled: dead " + p().isDeadOrDying() + ", deaths +" + (me.died() - count) + ", items " + items() + ", fell at " + at(p().position()) + ", told " + me.deaths + " (must be true +1 5 (0 0 0), once by the Husk)");
				clean();
				count = me.died();
				p().hurt(level.damageSources().generic(), 500);
				log("nobody killed them: dead " + p().isDeadOrDying() + " (must be true)");
			});
			then(3, () -> {
				clean();
				mates(true);
				p().hurt(level.damageSources().playerAttack(o()), 500);
				log("killed by a friend: dead " + p().isDeadOrDying() + ", a ghost " + ghost(p()) + " (must be true false)");
				party(false);
			});
			then(3, () -> {
				clean();
				count = me.died();
				o().hurt(level.damageSources().generic(), 0);
				p().hurt(level.damageSources().playerAttack(o()), 500);
				boolean g = ghost(p());
				float h = o().getHealth();
				hit(o(), 10);
				log("killed by a player: a ghost " + g + ", their 10 costs the killer " + f(h - o().getHealth()) + " (must be true " + f(10 * AuraConfig.SPIRIT_BUSINESS_DAMAGE) + ")");
				o().setHealth(1);
				hit(o(), 10);
				log("the killer: dead " + o().isDeadOrDying() + ", the ghost lives " + (p().isAlive() && !ghost(p())) + " (must be true true)");
			});
			then(3, () -> {
				clean();
				// a friend's lantern goes before their own business
				kit(o(), null);
				at(o(), 1, 0);
				AuraAbilities.tryActivate(o(), Ability.LAST_KILL, server.getTickCount(), CastMode.CHARGED);
				a = husk(EntityType.HUSK, 3, 0, false);
				blow(p(), a);
				log("a friend's lantern and their own business: " + me.got("soul") + " (must be WHY 1)");
				at(p(), 6, 0);
				a.discard();
			});
			then(4, () -> {
				ServerLevel nether = server.getLevel(Level.NETHER);
				p().teleportTo(nether, 0.5, 200, 0.5, 0, 0);
				log("a ghost through a portal: in " + p().level().dimension().location() + " (must be overworld)");
				p().kill();
				log("/kill on a ghost: dead " + p().isDeadOrDying() + " (must be true)");
			});
		}

		/** A blow of the test player with a number of its own. */
		float hit(LivingEntity e, float amount) {
			float h = e.getHealth();
			e.invulnerableTime = 0;
			e.hurt(level.damageSources().playerAttack(p()), amount);
			return h - e.getHealth();
		}

		// --- Wild Hunt ---

		void hunt() {
			then(3, () -> {
				clean();
				a = husk(EntityType.HUSK, 6, 0.5, false);
				a.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
				b = husk(EntityType.HUSK, 6, 6, false);
				mates(true);
				o().setHealth(20);
				at(o(), 5, -0.5);
				Ultimates.press(p(), server.getTickCount());
				log("Wild Hunt: riding " + SpiritState.isHunting(p()) + ", speed " + f(p().getAttributeValue(Attributes.MOVEMENT_SPEED) * 2.16) + " blocks a tick, step " + f(p().maxUpStep()) + ", Leave Body " + refused(Ability.LEAVE_BODY) + ", " + me.got("hunt") + " (must be true " + f(AuraConfig.SPIRIT_HUNT_SPEED)
						+ " 1.20 refused, 160 160)");
				rush(0);
			});
			then(18, () -> {
				log("a friend in the way: lost " + f(20 - o().getHealth()) + " (must be 0.00)");
				party(false);
				at(o(), 0, -5);
				log("the first pass: " + f(lost(a)) + ", the one aside " + f(lost(b)) + ", thrown (" + f(a.getDeltaMovement().y) + "), " + me.got("trample") + " (must be " + f(AuraConfig.SPIRIT_HUNT_DAMAGE) + " 0.00, over 0, 1x)");
				a.moveTo(home.x + 6, home.y, home.z);
				a.invulnerableTime = 0;
				rush(0);
			});
			then(14, () -> log("a second one later: " + f(lost(a)) + " (must be " + f(2 * AuraConfig.SPIRIT_HUNT_DAMAGE) + ")"));
			then(AuraConfig.SPIRIT_HUNT_TICKS - 25, () -> {
				log("over: riding " + SpiritState.isHunting(p()) + ", speed " + f(p().getAttributeValue(Attributes.MOVEMENT_SPEED)) + ", step " + f(p().maxUpStep()) + ", " + me.got("hunt") + " (must be false 0.10 0.60, 0)");
				cast(p(), Ability.LEAVE_BODY, CastMode.TAP);
				Ultimates.press(p(), server.getTickCount());
				log("a soul doesn't ride: " + SpiritState.isHunting(p()) + " (must be false)");
			});
		}

		/** Twelve ticks straight ahead, as fast as the horse. */
		void rush(int i) {
			if (i == 0) at(p(), 0, 0);
			if (i >= 14) return;
			p().setPos(home.x + i * AuraConfig.SPIRIT_HUNT_SPEED, home.y, home.z);
			AuraFx.later(server, 1, () -> rush(i + 1));
		}

		void end() {
			then(3, () -> {
				clean();
				give(p(), 2);
				count = me.died();
				// as a crash would leave them: a ghost on disk
				p().setHealth(1);
				p().addTag("aurapoints_spirit_doomed");
				server.getPlayerList().remove(p());
				try {
					me.join(level);
				} catch (Exception e) {
					AuraPoints.LOGGER.error("[spirittest] no way back", e);
				}
			});
			then(30, () -> {
				log("the server crashed while they were a ghost: dead " + p().isDeadOrDying() + ", deaths +" + (me.died() - count) + ", items " + items() + ", tag " + p().getTags() + " (must be true +1 2 [])");
				clean();
				cast(p(), Ability.LEAVE_BODY, CastMode.TAP);
				at(p(), 7, 2);
			});
			then(3, () -> {
				boolean in = com.toast.aurapoints.arena.Arena.enter(p());
				log("into the arena as a soul: " + in + ", in " + p().level().dimension().location() + ", a soul " + soul() + ", bodies " + bodies() + ", the way back leads to " + at(new Vec3(data.arenaReturnX, data.arenaReturnY, data.arenaReturnZ))
						+ " (must be true, aura arena, false 0 (0 0 0))");
				Vec3 there = p().position();
				cast(p(), Ability.LEAVE_BODY, CastMode.TAP);
				boolean out = soul();
				com.toast.aurapoints.arena.Arena.resetCooldowns(p());
				log("a round begins there: was a soul " + out + ", now " + soul() + " at the body " + (p().position().distanceTo(there) < 0.1) + " (must be true false true)");
				p().setGameMode(GameType.SURVIVAL);
			});
			then(3, () -> {
				com.toast.aurapoints.arena.Arena.leave(p());
				log("home again at " + at(p().position()) + " (must be (0 0 0))");
				clean();
				int[] n = Spirit.devCounts();
				log("all over: held in memory " + Spirit.devLeft() + ", bodies " + bodies() + ", lanterns " + n[0] + ", ghosts " + n[1] + " (must be 0 0 0 0)");
				over = true;
				server.getPlayerList().remove(p());
				server.getPlayerList().remove(o());
				built.forEach(b -> level.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState()));
				state.cooldownsDisabled = before;
				AuraConfig.COMBO_PARTY_PROTECTION = party;
				level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING).set(spawning, server);
				level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DO_IMMEDIATE_RESPAWN).set(respawn, server);
				state.setDirty();
				forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
				running = false;
				log("done");
			});
		}
	}
}
