package com.toast.aurapoints;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.toast.aurapoints.SpiritDevTest.Fake;
import com.toast.aurapoints.ability.Allies;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.CastMode;
import com.toast.aurapoints.ability.Gravity;
import com.toast.aurapoints.ability.GravityShots;
import com.toast.aurapoints.ability.Mastery;
import com.toast.aurapoints.ability.Stun;
import com.toast.aurapoints.ability.Ultimates;
import com.toast.aurapoints.arena.Arena;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.mixin.MobAccessor;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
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

/**
 * DEV ONLY (aurapoints.devtest): /auradev gravity - every rule of the Gravity aura with two players who really are on the server (SpiritDevTest.Fake). They have no
 * client of their own, so the server moves them as it would (Gravity.devDrive). Logs [gravitytest] lines, "ok" or "WRONG ... (must be ...)", and a count at the end.
 * /auradev gravityset: the aura for whoever runs it. /auradev gravitycast MOVE: one move.
 */
final class GravityDevTest {

	private GravityDevTest() {
	}

	private static boolean running;

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4))
				.then(Commands.literal("gravity").executes(ctx -> {
					run(ctx.getSource().getServer());
					return 1;
				}))
				.then(Commands.literal("gravityset").executes(ctx -> {
					ServerPlayer p = ctx.getSource().getPlayerOrException();
					AuraPlayerData d = kit(p);
					AuraState.get(p.getServer()).cooldownsDisabled = true;
					NetworkHandler.syncAura(p, d);
					NetworkHandler.syncOwned(p, d);
					return 1;
				}))
				.then(Commands.literal("gravitycast").then(Commands.argument("move", StringArgumentType.word()).executes(ctx ->
						show(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "move"))))));
	}

	private static void log(String s) {
		AuraPoints.LOGGER.info("[gravitytest] {}", s);
	}

	private static String f(double d) {
		return String.format(Locale.ROOT, "%.2f", d);
	}

	private static AuraPlayerData kit(ServerPlayer p) {
		AuraPlayerData d = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		d.aura = AuraType.GRAVITY;
		d.awakened.add(AuraType.GRAVITY);
		d.mastery.put(AuraType.GRAVITY, 5);
		d.owned.addAll(AuraType.GRAVITY.abilities);
		return d;
	}

	/** As the key would: a press that stops something first (Gravity.pressed), else the cast. */
	private static boolean cast(ServerPlayer p, Ability a, CastMode mode) {
		return Gravity.pressed(p, a, mode == CastMode.SNEAK) || AuraAbilities.tryActivate(p, a, p.getServer().getTickCount(), mode);
	}

	private static int show(ServerPlayer p, String name) {
		boolean done = switch (name) {
			case "shift" -> cast(p, Ability.SHIFT, CastMode.TAP);
			case "anchor" -> cast(p, Ability.SHIFT, CastMode.SNEAK);
			case "walk" -> cast(p, Ability.SHIFT, CastMode.CHARGED);
			case "wrong" -> cast(p, Ability.WRONG_WAY, CastMode.TAP);
			case "return" -> cast(p, Ability.WRONG_WAY, CastMode.SNEAK);
			case "catch" -> cast(p, Ability.WRONG_WAY, CastMode.CHARGED);
			case "moon" -> cast(p, Ability.MOON, CastMode.TAP);
			case "flyby" -> cast(p, Ability.MOON, CastMode.SNEAK);
			case "roll" -> cast(p, Ability.MOON, CastMode.CHARGED);
			case "reentry" -> {
				Ultimates.press(p, p.getServer().getTickCount());
				yield Gravity.gone(p);
			}
			default -> false;
		};
		log(name + " " + done + " (must be true)");
		return 1;
	}

	// ---------------------------------------------------------------

	private static void run(MinecraftServer server) {
		if (running) return;
		running = true;
		ServerLevel level = server.overworld();
		var spawn = level.getSharedSpawnPos();
		List<ChunkPos> all = new ArrayList<>(), forced = new ArrayList<>();
		for (int x = -4; x <= 5; x++) for (int z = -3; z <= 3; z++) all.add(new ChunkPos((spawn.getX() >> 4) + x, (spawn.getZ() >> 4) + z));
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
		final Fake me = new Fake("5d1e3c1a-0000-4000-8000-00000000e701", "GravityTest"), other = new Fake("5d1e3c1a-0000-4000-8000-00000000e702", "GravityOther");
		final AuraState state;
		final boolean before, party = AuraConfig.COMBO_PARTY_PROTECTION, spawning, respawn;
		final int keep = AuraConfig.GRAVITY_CATCH_KEEP_TICKS;
		final BlockPos floor;
		final Vec3 home;
		final List<BlockPos> built = new ArrayList<>(), walls = new ArrayList<>();
		final Deque<Object[]> steps = new ArrayDeque<>();
		boolean over;
		LivingEntity a, b, c;
		Projectile shot;
		Vec3 spot;
		int good, bad, blocks;
		double most;
		net.minecraft.world.Difficulty difficulty;

		Test(MinecraftServer server, ServerLevel level, List<ChunkPos> forced) {
			this.server = server;
			this.level = level;
			this.forced = forced;
			state = AuraState.get(server);
			before = state.cooldownsDisabled;
			spawning = level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING);
			respawn = level.getGameRules().getBoolean(GameRules.RULE_DO_IMMEDIATE_RESPAWN);
			var spawn = level.getSharedSpawnPos();
			floor = new BlockPos(spawn.getX(), 199, spawn.getZ());
			home = new Vec3(spawn.getX() + 0.5, 200, spawn.getZ() + 0.5);
		}

		// ---- checks

		void is(String what, Object got, Object must) {
			if (String.valueOf(got).equals(String.valueOf(must))) {
				good++;
				log("ok    " + what + ": " + got);
			} else {
				bad++;
				log("WRONG " + what + ": " + got + " (must be " + must + ")");
			}
		}

		void near(String what, double got, double low, double high) {
			if (got >= low - 1.0e-3 && got <= high + 1.0e-3) {
				good++;
				log("ok    " + what + ": " + f(got));
			} else {
				bad++;
				log("WRONG " + what + ": " + f(got) + " (must be " + f(low) + " to " + f(high) + ")");
			}
		}

		// ---- running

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
					bad++;
					AuraPoints.LOGGER.error("[gravitytest] step failed", e);
				}
				next();
			});
		}

		void ticks() {
			if (over) return;
			for (Fake x : List.of(me, other)) {
				try {
					x.tick();
				} catch (Throwable e) {
					AuraPoints.LOGGER.error("[gravitytest] tick failed", e);
				}
			}
			AuraFx.later(server, 1, this::ticks);
		}

		ServerPlayer p() {
			return me.p;
		}

		ServerPlayer o() {
			return other.p;
		}

		void clean() {
			walls.forEach(w -> level.setBlockAndUpdate(w, w.getY() == floor.getY() ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState()));
			walls.clear();
			for (Fake x : List.of(me, other)) {
				Gravity.forget(x.p);
				Allies.TEST_PARTY.remove(x.p.getUUID());
				Gravity.devDrive(x.p, true);
				x.p.setGameMode(GameType.SURVIVAL);
				x.p.removeAllEffects();
				x.p.getInventory().clearContent();
				x.p.setHealth(20);
				x.p.getFoodData().setFoodLevel(10);
				x.p.getFoodData().setSaturation(0);
				x.p.clearFire();
				x.p.invulnerableTime = 0;
				x.p.setDeltaMovement(Vec3.ZERO);
				x.read();
				x.fx.clear();
			}
			for (Entity e : level.getEntities((Entity) null, new AABB(home, home).inflate(90), e -> !(e instanceof ServerPlayer))) e.discard();
			put(p(), 0, 0);
			put(o(), 0, -13);
			AuraState.get(server).getOrCreate(o().getUUID()).aura = null;
			kit(p());
			state.cooldownsDisabled = true;
			AuraConfig.GRAVITY_CATCH_KEEP_TICKS = keep;
			a = b = c = null;
			shot = null;
			most = 0;
		}

		/** The "respawn" button: the connection is told by whoever calls respawn, or teleports go to the dead one. */
		void back() {
			me.p = server.getPlayerList().respawn(p(), false, Entity.RemovalReason.KILLED);
			me.p.connection.player = me.p;
			me.p.connection.resetPosition();
		}

		/** +x is where the test player looks. */
		void put(ServerPlayer x, double ahead, double right) {
			x.teleportTo(level, home.x + ahead, home.y, home.z + right, -90, 0);
			look(x, -90, 0);
			x.setOnGround(true);
			x.fallDistance = 0;
		}

		void lift(ServerPlayer x, double ahead, double up, double right) {
			x.teleportTo(level, home.x + ahead, home.y + up, home.z + right, -90, 0);
			x.setOnGround(false);
			x.setDeltaMovement(Vec3.ZERO);
		}

		void look(ServerPlayer x, float yaw, float pitch) {
			x.setYRot(yaw);
			x.setYHeadRot(yaw);
			x.setXRot(pitch);
		}

		Mob mob(EntityType<? extends Mob> type, double ahead, double right) {
			Mob e = type.create(level);
			e.moveTo(home.x + ahead, home.y, home.z + right, 90, 0);
			e.setPersistenceRequired();
			e.setSilent(true);
			e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
			if (e.getAttribute(Attributes.ARMOR) != null) e.getAttribute(Attributes.ARMOR).setBaseValue(0);
			e.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
			e.setHealth(200);
			e.setOnGround(true);
			// it stands there and is hit
			((MobAccessor) e).aurapoints$goals().removeAllGoals(g -> true);
			((MobAccessor) e).aurapoints$targets().removeAllGoals(g -> true);
			level.addFreshEntity(e);
			return e;
		}

		Mob husk(double ahead, double right) {
			return mob(EntityType.HUSK, ahead, right);
		}

		/** An arrow of {@code owner} from ahead to the test player's chest. */
		Arrow arrow(LivingEntity owner, double from, double right, double speed) {
			Arrow x = new Arrow(level, owner, new ItemStack(Items.ARROW), null);
			fire(x, from, right, speed);
			return x;
		}

		void fire(Projectile x, double from, double right, double speed) {
			x.setPos(home.x + from, home.y + 1.3, home.z + right);
			x.setDeltaMovement(-speed, 0, 0);
			level.addFreshEntity(x);
		}

		void wall(int ahead, int high) {
			for (int z = -6; z <= 6; z++) for (int y = 1; y <= high; y++) block(ahead, y, z);
		}

		void block(int x, int y, int z) {
			BlockPos w = floor.offset(x, y, z);
			walls.add(w);
			level.setBlockAndUpdate(w, Blocks.STONE.defaultBlockState());
		}

		double lost(LivingEntity e) {
			return (e.getMaxHealth() - e.getHealth()) / AuraAbilities.scaled(e, 1);
		}

		double ahead(Entity e) {
			return e.getX() - home.x;
		}

		double up(Entity e) {
			return e.getY() - home.y;
		}

		double right(Entity e) {
			return e.getZ() - home.z;
		}

		int items(net.minecraft.world.item.Item item) {
			return level.getEntitiesOfClass(ItemEntity.class, new AABB(home, home).inflate(60), e -> e.getItem().is(item)).stream().mapToInt(e -> e.getItem().getCount()).sum();
		}

		void go(Ability ability, CastMode mode) {
			is(ability.displayName + " " + mode + " goes off", cast(p(), ability, mode), true);
		}

		int print() {
			int h = 0;
			for (BlockPos q : BlockPos.betweenClosed(floor.offset(-32, -3, -16), floor.offset(52, 14, 16))) h = h * 31 + level.getBlockState(q).hashCode();
			return h;
		}

		/** A cooldown as this player has it (Mastery makes them shorter). */
		int cd(int ticks) {
			return Mastery.cooldown(p(), ticks);
		}

		long overs() {
			me.read();
			return me.fx.stream().filter("over"::equals).count();
		}

		/** Every tick for so long. */
		void during(int ticks, Runnable what) {
			for (int i = 1; i <= ticks; i++) AuraFx.later(server, i, what);
		}

		void start() {
			level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
			level.getGameRules().getRule(GameRules.RULE_DO_IMMEDIATE_RESPAWN).set(true, server);
			difficulty = server.getWorldData().getDifficulty();
			server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
			level.setDayTime(18000);
			for (int x = -30; x <= 50; x++) for (int z = -14; z <= 14; z++) built.add(floor.offset(x, 0, z));
			built.forEach(b -> level.setBlockAndUpdate(b, Blocks.STONE.defaultBlockState()));
			AuraConfig.COMBO_PARTY_PROTECTION = false;
			try {
				me.join(level);
				other.join(level);
			} catch (Exception e) {
				AuraPoints.LOGGER.error("[gravitytest] no players", e);
				running = false;
				return;
			}
			ticks();
			// (freshly joined players can't be hurt for three seconds)
			then(70, () -> {
				clean();
				blocks = print();
			});
			shift();
			anchor();
			walk();
			wrongWay();
			catching();
			moon();
			swings();
			rolling();
			passives();
			reEntry();
			friends();
			ends();
			next();
		}

		// ---------------------------------------------------------------

		void shift() {
			then(2, () -> {
				clean();
				p().setXRot(10); // a little down: along the ground
				go(Ability.SHIFT, CastMode.TAP);
				is("may stand in the air meanwhile", p().getAbilities().mayfly, true);
			});
			then(55, () -> {
				near("Shift straight ahead: blocks (40, and the way it takes to slow down)", ahead(p()), 40, 45);
				near("... and height", up(p()), 0, 0.01);
				is("over", Gravity.devState(p()) + p().getAbilities().mayfly, "false");
				log("      " + me.got("shift"));
				clean();
				look(p(), -90, 60);
				is("into the ground", cast(p(), Ability.SHIFT, CastMode.TAP), false);
				look(p(), -90, -90);
				go(Ability.SHIFT, CastMode.TAP);
			});
			then(12, () -> {
				is("a second press stops", cast(p(), Ability.SHIFT, CastMode.TAP) + " " + Gravity.devState(p()), "true hang");
				spot = p().position();
				near("Shift straight up, 12 ticks: height", up(p()), 5, 12);
			});
			then(8, () -> {
				near("hangs still: moved", p().position().distanceTo(spot), 0, 0.1);
				is("told", me.got("stop"), "1x stop," + AuraConfig.GRAVITY_SHIFT_HANG_TICKS);
			});
			then(60, () -> {
				near("down again: height", up(p()), 0, 0.01);
				near("no fall damage: lost", lost(p()), 0, 0);
				clean();
				wall(9, 4);
				go(Ability.SHIFT, CastMode.TAP);
			});
			then(20, () -> {
				near("into a wall at 8.5: you at", ahead(p()), 8, 8.3);
				is("over, unhurt", Gravity.devState(p()) + " " + f(lost(p())), " 0.00");
				clean();
				a = husk(6, 0);
				go(Ability.SHIFT, CastMode.TAP);
			});
			then(25, () -> {
				near("into an enemy at 6: they lost (3 + Inertia)", lost(a), 3.5, 5);
				near("... flew to", ahead(a), 7.5, 20);
				near("... you stop at", ahead(p()), 4, 7.5);
				is("told", me.got("slam").startsWith("1x slam," + a.getId()), true);
				clean();
				a = mob(EntityType.WITHER, 7, 0);
				((Mob) a).setNoAi(true);
				spot = a.position();
				go(Ability.SHIFT, CastMode.TAP);
			});
			then(20, () -> {
				near("into a boss: moved", a.position().distanceTo(spot), 0, 0.05);
				is("... hurt", lost(a) > 1, true);
				clean();
				state.cooldownsDisabled = false;
				AuraAbilities.setCooldown(p(), Ability.SHIFT, 0, server.getTickCount());
				go(Ability.SHIFT, CastMode.TAP);
				is("cooldown", AuraAbilities.cooldownTicksLeft(p(), Ability.SHIFT, server.getTickCount()), cd(180));
			});
			then(5, () -> {
				go(Ability.SHIFT, CastMode.SNEAK);
				is("sneak while shifting (key on cooldown): stop and Anchor", Gravity.devState(p()), "anchor");
				near("cooldown x0.8", AuraAbilities.cooldownTicksLeft(p(), Ability.SHIFT, server.getTickCount()), cd(180) * 0.8 - 1, cd(180) * 0.8 + 1);
				AuraAbilities.setCooldown(p(), Ability.SHIFT, 0, server.getTickCount());
				clean();
				go(Ability.SHIFT, CastMode.TAP);
			});
			then(5, () -> {
				Stun.stun(p(), 20);
				is("a stun ends it", Gravity.devState(p()), "");
			});
			then(25, () -> {
				clean();
				// nobody's client reports a move: stuck in the same place
				Gravity.devDrive(p(), false);
				go(Ability.SHIFT, CastMode.TAP);
			});
			then(16, () -> is("nothing moves for a while: over", Gravity.devState(p()), ""));
		}

		void anchor() {
			then(2, () -> {
				clean();
				lift(p(), 0, 6, 0);
				go(Ability.SHIFT, CastMode.SNEAK);
				spot = p().position();
			});
			then(10, () -> {
				p().knockback(2, 1, 0);
				p().setDeltaMovement(1, 0.5, 0);
				level.explode(null, p().getX() + 1, p().getY(), p().getZ(), 2, Level.ExplosionInteraction.NONE);
				is("may cast key 2", cast(p(), Ability.WRONG_WAY, CastMode.CHARGED), true);
				is("... and key 3", cast(p(), Ability.MOON, CastMode.TAP), true);
			});
			then(40, () -> {
				near("Anchor in the air, pushed and blown up: moved", p().position().distanceTo(spot), 0, 0.1);
				is("still up", Gravity.devState(p()).contains("anchor"), true);
			});
			then(32, () -> {
				is("over after 80 ticks", Gravity.devState(p()).contains("anchor"), false);
				is("may not fly", p().getAbilities().mayfly, false);
			});
			then(30, () -> {
				near("fell down: height", up(p()), 0, 0.01);
				clean();
				go(Ability.SHIFT, CastMode.SNEAK);
				is("key 1 lets go", cast(p(), Ability.SHIFT, CastMode.TAP) + " [" + Gravity.devState(p()) + "]", "true []");
				log("      " + me.got("anchor"));
				// an anchored player can't be thrown either
				kit(o());
				put(o(), 6, 0);
				cast(o(), Ability.SHIFT, CastMode.SNEAK);
				go(Ability.WRONG_WAY, CastMode.TAP);
				look(p(), -60, 0);
			});
			then(30, () -> near("Wrong Way on somebody at anchor: moved", Math.abs(ahead(o()) - 6) + Math.abs(right(o())), 0, 0.1));
		}

		void walk() {
			then(2, () -> {
				clean();
				a = husk(2, 0);
				b = husk(6, 0);
				go(Ability.SHIFT, CastMode.CHARGED);
				is("told", me.got("walk"), "1x walk,3,240");
				hop();
			});
			then(60, () -> {
				near("Moonwalk, a landing 2 blocks away: lost", lost(a), 3, 3);
				near("... 6 blocks away: lost", lost(b), 0, 0);
				is("jumps left", Gravity.devState(p()), "walk2");
				is("told", me.got("land").startsWith("1x land,"), true);
				hop();
			});
			then(60, this::hop);
			then(60, () -> {
				is("after three it is over", Gravity.devState(p()), "");
				near("three landings: lost", lost(a), 9, 9);
				is("told", me.got("walk").endsWith("walk,0,0"), true);
				clean();
				go(Ability.SHIFT, CastMode.CHARGED);
			});
			then(242, () -> is("12 seconds without a jump: over", Gravity.devState(p()), ""));
		}

		void hop() {
			p().setDeltaMovement(0, 0.9, 0);
			p().hasImpulse = true;
		}

		void wrongWay() {
			then(2, () -> {
				clean();
				a = husk(8, 0);
				go(Ability.WRONG_WAY, CastMode.TAP);
				is("grabbed", Gravity.devState(p()), "grab");
			});
			then(2, () -> look(p(), -80, 0));
			then(35, () -> {
				near("flick to the right (z+): they went right", right(a), 6, 60);
				near("... and not ahead", ahead(a), 7.5, 8.5);
				near("no block in the way: lost", lost(a), 0, 0);
				is("over", Gravity.devState(p()), "");
				log("      " + me.got("wrong"));
				clean();
				a = husk(4, 0);
				go(Ability.WRONG_WAY, CastMode.TAP);
			});
			then(36, () -> {
				near("no flick: away from you, at", ahead(a), 18, 45);
				near("... straight", right(a), -0.5, 0.5);
				clean();
				wall(12, 5);
				a = husk(4, 0);
				go(Ability.WRONG_WAY, CastMode.TAP);
			});
			then(36, () -> {
				near("into a wall 7 blocks behind them: lost (2 + 0.35 a block)", lost(a), 4, 4.8);
				is("told", me.got("crash").startsWith("1x crash," + a.getId()), true);
				clean();
				a = husk(6, 0);
				go(Ability.WRONG_WAY, CastMode.TAP);
			});
			then(2, () -> look(p(), -90, -10));
			then(14, () -> near("flick up: they rise", up(a), 4, 40));
			then(70, () -> {
				clean();
				a = husk(4, 0);
				b = husk(9, 0);
				go(Ability.WRONG_WAY, CastMode.TAP);
			});
			then(30, () -> {
				is("into another enemy: both hurt the same", f(lost(a)).equals(f(lost(b))) && lost(a) > 2.5, true);
				clean();
				a = mob(EntityType.WITHER, 8, 0);
				((Mob) a).setNoAi(true);
				spot = a.position();
				go(Ability.WRONG_WAY, CastMode.TAP);
			});
			then(25, () -> {
				near("a boss: lost", lost(a), 4, 4);
				near("... moved", a.position().distanceTo(spot), 0, 0.05);
				clean();
				put(o(), 6, 0);
				go(Ability.WRONG_WAY, CastMode.TAP);
				look(p(), -75, 0);
			});
			then(24, () -> {
				near("a player, aside: went", right(o()), 3, 9);
				is("over", Gravity.devState(p()), "");
				clean();
				is("nobody there", cast(p(), Ability.WRONG_WAY, CastMode.TAP), false);
				a = husk(30, 0);
				is("30 blocks away", cast(p(), Ability.WRONG_WAY, CastMode.TAP), false);
			});
		}

		void catching() {
			then(2, () -> {
				clean();
				is("Return without a shot", cast(p(), Ability.WRONG_WAY, CastMode.SNEAK), false);
				a = husk(20, 5);
				b = husk(12, 0);
				go(Ability.WRONG_WAY, CastMode.CHARGED);
				arrow(a, 7, 0, 1.6); // a mob's
				arrow(o(), 7, 0.4, 3); // a player's: an item
				shot = new ThrownTrident(level, o(), new ItemStack(Items.TRIDENT));
				fire(shot, 7, -0.5, 2);
				LargeFireball ball = new LargeFireball(level, a, new Vec3(-1, 0, 0), 1);
				fire(ball, 7, 0.2, 0.8);
				arrow(p(), 7, -0.2, 1.5).setDeltaMovement(-0.2, 0.3, 0); // your own
			});
			then(14, () -> {
				is("caught: two arrows and a fireball", Gravity.devState(p()), "ring caught=3");
				near("you lost", lost(p()), 0, 0);
				is("the trident is still there", !shot.isRemoved(), true);
				log("      " + me.got("caught"));
			});
			then(16, () -> {
				is("... it lies on the ground", up(shot) < 0.5 && ((ThrownTrident) shot).pickup == net.minecraft.world.entity.projectile.AbstractArrow.Pickup.ALLOWED, true);
				near("... near you", shot.position().distanceTo(p().position()), 0, 5);
				state.cooldownsDisabled = false;
				Gravity.devDrive(p(), true);
				int left = AuraAbilities.cooldownTicksLeft(p(), Ability.WRONG_WAY, server.getTickCount());
				go(Ability.WRONG_WAY, CastMode.SNEAK);
				is("Return starts no cooldown of its own", AuraAbilities.cooldownTicksLeft(p(), Ability.WRONG_WAY, server.getTickCount()), left);
				log("      " + me.got("return"));
			});
			then(12, () -> near("not down yet: lost", lost(b), 0, 0));
			then(16, () -> {
				near("Return, three shots: lost", lost(b), 9, 9);
				is("the player's arrow is an item again", items(Items.ARROW), 1);
				clean();
				a = husk(20, 5);
				go(Ability.WRONG_WAY, CastMode.CHARGED);
				for (int i = 0; i < 15; i++) arrow(a, 6 + i * 0.4, (i % 5 - 2) * 0.3, 1.6);
			});
			then(20, () -> {
				is("15 arrows", Gravity.devState(p()), "ring caught=12");
				clean();
				is("forgotten: nothing left", Gravity.devSizes().startsWith("0 "), true);
				AuraConfig.GRAVITY_CATCH_KEEP_TICKS = 70;
				go(Ability.WRONG_WAY, CastMode.CHARGED);
				arrow(o(), 7, 0, 1.6);
				arrow(o(), 7, 0.5, 1.6);
			});
			then(63, () -> is("the ring is down, the shots stay", Gravity.devState(p()), "caught=2"));
			then(20, () -> {
				is("after their time they are let go", Gravity.devState(p()), "");
				is("... as items", items(Items.ARROW) + p().getInventory().countItem(Items.ARROW), 2);
				clean();
				// behind you nothing is caught
				go(Ability.WRONG_WAY, CastMode.CHARGED);
				a = husk(-20, 5);
				Arrow x = arrow(a, -6, 0, 1.6);
				x.setDeltaMovement(1.6, 0, 0);
			});
			then(12, () -> {
				is("from behind: not caught, it hits", Gravity.devState(p()) + " " + (p().getHealth() < 20), "ring true");
				clean();
				state.cooldownsDisabled = false;
				AuraAbilities.setCooldown(p(), Ability.WRONG_WAY, 0, server.getTickCount());
				go(Ability.WRONG_WAY, CastMode.CHARGED);
				is("Catch: cooldown", AuraAbilities.cooldownTicksLeft(p(), Ability.WRONG_WAY, server.getTickCount()), cd(220));
				arrow(husk(20, 5), 7, 0, 1.6);
			});
			then(10, () -> {
				go(Ability.WRONG_WAY, CastMode.SNEAK);
				near("Return works during it and changes nothing", AuraAbilities.cooldownTicksLeft(p(), Ability.WRONG_WAY, server.getTickCount()), cd(220) - 12, cd(220) - 8);
				AuraAbilities.setCooldown(p(), Ability.WRONG_WAY, 0, server.getTickCount());
			});
			then(20, () -> {
				// a low ceiling over the target
				clean();
				for (int x = 6; x <= 10; x++) for (int z = -2; z <= 2; z++) block(x, 5, z);
				b = husk(8, 0);
				go(Ability.WRONG_WAY, CastMode.CHARGED);
				arrow(husk(20, 5), 7, 0, 1.6);
			});
			then(10, () -> {
				go(Ability.WRONG_WAY, CastMode.SNEAK);
				String[] w = me.got("return").split(",");
				near("under a ceiling at 4 they come from right below it: height", Double.parseDouble(w[2]) - home.y, 3, 4);
			});
		}

		void moon() {
			then(20, () -> {
				clean();
				look(p(), -90, 0);
				is("Flyby without a moon", cast(p(), Ability.MOON, CastMode.SNEAK), false);
				state.cooldownsDisabled = false;
				AuraAbilities.setCooldown(p(), Ability.MOON, 0, server.getTickCount());
				go(Ability.MOON, CastMode.TAP);
				spot = Gravity.devMoon(p());
				near("the moon: blocks away", spot.distanceTo(p().getEyePosition()), 15.9, 16.1);
				is("no cooldown yet", AuraAbilities.cooldownTicksLeft(p(), Ability.MOON, server.getTickCount()), 0);
				is("a second one", cast(p(), Ability.MOON, CastMode.TAP), false);
				is("a rolling one meanwhile", cast(p(), Ability.MOON, CastMode.CHARGED), false);
				a = husk(14, 1);
				b = mob(EntityType.WITHER, 19, -2);
				((Mob) b).setNoAi(true);
				c = husk(40, 12);
				shot = arrow(c, 26, 2, 2);
				LargeFireball ball = new LargeFireball(level, c, new Vec3(-1, 0, 0), 1);
				fire(ball, 26, -2, 0.8);
				double[] far = {99, 0};
				during(60, () -> {
					if (a == null || spot == null || a.getY() < home.y + 0.3) return;
					double d = a.position().subtract(spot).horizontalDistance();
					most = Math.max(most, Math.abs(d - AuraConfig.GRAVITY_MOON_ORBIT));
					far[0] = Math.min(far[0], d);
				});
			});
			then(12, () -> {
				is("the arrow goes round and doesn't tick", GravityShots.holds(shot), true);
				near("... near the moon", shot.position().distanceTo(spot), 1, 6.5);
				near("a boss is not moved", b.position().distanceTo(home.add(19, 0, -2)), 0, 0.05);
			});
			then(46, () -> {
				is("after a lap it is let go", GravityShots.holds(shot), false);
				near("a mob in orbit: height above the floor", up(a), 0.3, 2.5);
				near("... off its circle at most", most, 0, 2.6);
				near("... lost (1 every 10 ticks)", lost(a), 4, 6);
			});
			then(45, () -> {
				is("the arrow lies on the ground, not lost", !shot.isRemoved() && up(shot) < 1, true);
				near("you lost", lost(p()), 0, 0);
				near("the mob was let go: blocks from the moon", a.position().distanceTo(spot), 4.5, 60);
				near("... lost all in all (6, more only for a wall)", lost(a), 6, 6);
				near("boss lost", lost(b), 0, 0);
				a.teleportTo(spot.x + 2, home.y, spot.z);
			});
			then(30, () -> near("only once per mob: lost", lost(a), 6, 6));
			then(40, () -> {
				is("the moon is gone", Gravity.devState(p()) + " " + me.got("moonend").startsWith("1x"), " true");
				near("now the cooldown runs", AuraAbilities.cooldownTicksLeft(p(), Ability.MOON, server.getTickCount()), cd(360) - 40, cd(360));
				AuraAbilities.setCooldown(p(), Ability.MOON, 0, server.getTickCount());
				clean();
				go(Ability.MOON, CastMode.TAP);
				spot = Gravity.devMoon(p());
				put(o(), 16, 4);
			});
			then(40, () -> {
				near("a player near it: pushed sideways", o().position().subtract(home.add(16, 0, 4)).horizontalDistance(), 0.3, 6);
				near("... lost", lost(o()), 0, 0);
				is("... not carried", o().onGround(), true);
				spot = o().position();
			});
			then(15, () -> {
				near("... at most a second and a half", o().position().distanceTo(spot), 0, 0.3);
				go(Ability.MOON, CastMode.SNEAK);
				is("may stand in the air meanwhile", p().getAbilities().mayfly, true);
				log("      " + me.got("flyby"));
			});
			then(20, () -> {
				is("Flyby again at once", cast(p(), Ability.MOON, CastMode.SNEAK), false);
				is("over", Gravity.devState(p()) + p().getAbilities().mayfly, "moonfalse");
			});
			then(24, () -> {
				p().teleportTo(level, home.x, home.y, home.z, -90, 0);
				go(Ability.MOON, CastMode.SNEAK);
			});
			then(42, () -> {
				is("a third time", cast(p(), Ability.MOON, CastMode.SNEAK), false);
				clean();
				go(Ability.MOON, CastMode.TAP);
				lift(p(), -20, 0, 0);
				is("too far away", cast(p(), Ability.MOON, CastMode.SNEAK), false);
				Gravity.logout(p());
				Gravity.devDrive(p(), true);
				is("logged out: state, inertia, held and harmless shots", Gravity.devSizes().split(" ")[0] + Gravity.devSizes().substring(Gravity.devSizes().indexOf(' ', 2)), "0 0 0");
			});
		}

		/** Flyby from near, from the middle and from as far as it goes: no tick is a jump, and the last one is once round with you never inside a block. */
		void swings() {
			swing(4, 12, 12, 2.5, false);
			swing(12, 13, 16, AuraConfig.GRAVITY_FLYBY_TOP_SPEED, false);
			swing(23.8, 17, 21, AuraConfig.GRAVITY_FLYBY_TOP_SPEED, false);
			swing(12, 13, 16, AuraConfig.GRAVITY_FLYBY_TOP_SPEED, true);
		}

		private void swing(double far, int least, int most, double top, boolean wall) {
			double[] step = {0, 0, 99, 0, 0};
			Vec3[] last = {null};
			then(5, () -> {
				clean();
				go(Ability.MOON, CastMode.TAP);
				spot = Gravity.devMoon(p());
				p().teleportTo(level, spot.x - far, spot.y - p().getBbHeight() * 0.5, spot.z, -70, 0);
				look(p(), -70, 0);
				p().setOnGround(false);
				// beside the moon, where the way round comes through
				if (wall) for (int y = 1; y <= 5; y++) for (int z = 2; z <= 5; z++) block(16, y, z);
				go(Ability.MOON, CastMode.SNEAK);
				last[0] = p().position();
				during(30, () -> {
					if (!Gravity.devState(p()).contains("swing") || last[0] == null) return;
					double by = p().position().distanceTo(last[0]);
					last[0] = p().position();
					if (by < 1.0e-4 && step[4] == 0) return;
					if (step[4]++ == 0) step[0] = by;
					step[1] = Math.max(step[1], by);
					step[2] = Math.min(step[2], p().position().add(0, p().getBbHeight() * 0.5, 0).distanceTo(spot));
					if (!level.noCollision(p(), p().getBoundingBox().deflate(0.01))) step[3]++;
				});
			});
			then(34, () -> {
				String[] w = me.got("flyby").split(",");
				String from = "Flyby from " + f(far) + (wall ? " against a wall" : "") + ": ";
				near(from + "ticks", Double.parseDouble(w[w.length - 1].trim()), least, most);
				near(from + "longest tick", step[1], 0.5, top);
				near(from + "inside a block, ticks", step[3], 0, 0);
				is(from + "over", Gravity.devState(p()), "moon");
				if (wall) return;
				near(from + "first tick", step[0], 0.1, 1.2);
				near(from + "closest to the moon's middle", step[2], 2, 2.8);
			});
		}

		void rolling() {
			then(5, () -> {
				clean();
				a = husk(4, 0.5);
				b = husk(21, -0.5);
				c = husk(12, 6);
				go(Ability.MOON, CastMode.CHARGED);
				during(45, () -> {
					String[] w = me.got("roll").split(",");
					if (w.length > 8) most = Math.max(most, Double.parseDouble(w[7]));
				});
			});
			then(50, () -> {
				near("Rolling Moon, early: lost", lost(a), 5, 6);
				near("... thrown aside", Math.abs(right(a)), 1.5, 10);
				near("... late: lost (more with the burst)", lost(b), 8.5, 14);
				near("... 6 blocks beside it: lost", lost(c), 0, 0);
				String[] w = me.got("rollend").split(",");
				near("... rolled", Double.parseDouble(w[2]) - home.x, 24, 26.5);
				near("... grew to", Double.parseDouble(w[5]), 2.1, 2.2);
				clean();
				wall(6, 1); // a step up
				for (int x = 7; x <= 12; x++) for (int z = -3; z <= 3; z++) block(x, 1, z);
				wall(18, 4);
				a = husk(16, 0);
				go(Ability.MOON, CastMode.CHARGED);
				during(20, () -> {
					String[] w2 = me.got("roll").split(",");
					if (w2.length > 8) most = Math.max(most, Double.parseDouble(w2[3]) - home.y);
				});
			});
			then(50, () -> {
				near("over a step: highest", most, 1, 1);
				String[] w = me.got("rollend").split(",");
				near("breaks at a wall at 17.5", Double.parseDouble(w[2]) - home.x, 16, 17.5);
				near("... down again at", Double.parseDouble(w[3]) - home.y, 0, 0);
				near("somebody at the wall: lost (roll and burst)", lost(a), 8, 14);
				clean();
				wall(1, 3);
				is("right in front of a wall", cast(p(), Ability.MOON, CastMode.CHARGED), false);
			});
		}

		void passives() {
			then(2, () -> {
				clean();
				p().hurt(level.damageSources().fall(), 12);
				near("Soft Landing, 12 of fall damage: lost", lost(p()), 0, 0);
				a = husk(2, 0);
			});
			then(45, () -> {
				is("no Inertia standing still", f(Gravity.devInertia(p())), "0.00");
				p().attack(a);
				spot = new Vec3(lost(a), 0, 0);
				lift(p(), 0, 10, 0);
			});
			then(30, () -> {
				near("fell 10 blocks: Inertia", Gravity.devInertia(p()), 2.2, 2.6);
				log("      " + me.got("inertia"));
				double plus = Gravity.devInertia(p());
				a.setHealth(200);
				a.invulnerableTime = 0;
				a.teleportTo(home.x + 2, home.y, home.z);
				p().attack(a);
				near("the next blow does that much more (x mob scale)", 200 - a.getHealth(), plus, plus + 4);
				is("... and it is used up", f(Gravity.devInertia(p())), "0.00");
				is("told", me.got("inertia").endsWith("inertia,0"), true);
			});
			then(10, () -> {
				clean();
				lift(p(), 0, 60, 0);
			});
			then(60, () -> near("never more than", Gravity.devInertia(p()), 5.9, 6));
			then(60, () -> near("gone two seconds later", Gravity.devInertia(p()), 0, 0));
		}

		void reEntry() {
			then(2, () -> {
				clean();
				a = husk(10, 0);
				((Mob) a).setTarget(p());
				b = husk(10, 5);
				c = husk(10, -9);
				Ultimates.press(p(), server.getTickCount());
				is("Re-entry", Gravity.gone(p()), true);
				spot = p().position();
				Gravity.aim(p(), 10, 0);
			});
			then(12, () -> {
				is("not to be seen", p().hasEffect(MobEffects.INVISIBILITY), true);
				is("mobs lose them", ((Mob) a).getTarget() != p(), true);
				p().hurt(level.damageSources().mobAttack((Mob) a), 10);
				near("a hit: lost", lost(p()), 0, 0);
				near("the void still counts: left of 5", Gravity.onIncoming(p(), level.damageSources().fellOutOfWorld(), 5), 5, 5);
				is("no casting", cast(p(), Ability.MOON, CastMode.TAP) && Gravity.devState(p()).contains("moon"), false);
				o().teleportTo(level, home.x + 1, home.y, home.z, 0, 0);
				p().setDeltaMovement(0.5, 0.3, 0);
			});
			then(10, () -> {
				near("stays where they were", p().position().distanceTo(spot), 0, 0.1);
				is("told how far it goes", me.got("range"), "1x range,24.00");
				is("told where the shadow is", me.got("aim").contains("aim," + f(home.x + 10)), true);
				is("others are not", other.got("aim"), "0x ");
				put(o(), 0, -13);
				is("the key drops", Gravity.drop(p()), true);
			});
			then(2, () -> {
				is("fixed, everybody knows", me.got("fall").startsWith("1x") && other.got("fall").startsWith("1x"), true);
				Gravity.aim(p(), -10, 0);
			});
			then(24, () -> near("nobody hurt yet", lost(a) + lost(b), 0, 0));
			then(12, () -> {
				near("the hit, in the middle: lost", lost(a), 15.5, 16);
				near("... at 5 blocks: lost", lost(b), 7, 9);
				near("... at 9 blocks: lost", lost(c), 0, 0);
				near("you land there (the later aim did not count)", p().position().distanceTo(home.add(10, 0, 0)), 0, 0.8);
				is("over", Gravity.devState(p()) + " " + p().hasEffect(MobEffects.INVISIBILITY) + " " + p().getAbilities().mayfly, " false false");
				near("you lost", lost(p()), 0, 0);
				is("told", me.got("impact").startsWith("1x") && overs() == 1, true);
			});
			then(15, () -> {
				near("thrown out", b.position().subtract(home.add(10, 0, 0)).horizontalDistance(), 6, 30);
				clean();
				Ultimates.press(p(), server.getTickCount());
				Gravity.aim(p(), 40, 0);
			});
			then(130, () -> is("by itself after 6 seconds", me.got("fall").startsWith("1x"), true));
			then(36, () -> {
				near("never further than 24", ahead(p()), 22.9, 24.1);
				clean();
				// a closed room: walls at 5, ceiling at 4
				for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) for (int y = 1; y <= 5; y++)
					if (y == 5 || Math.abs(x) == 5 || Math.abs(z) == 5) block(x, y, z);
				Ultimates.press(p(), server.getTickCount());
				Gravity.aim(p(), 12, 0);
			});
			then(15, () -> Gravity.drop(p()));
			then(36, () -> {
				near("in a closed room: lands inside, at", ahead(p()), 3, 4.6);
				near("... on its floor", up(p()), 0, 0.02);
				is("... not in a block", level.noCollision(p()), true);
				clean();
				// two floors with half a block between them everywhere round the spot
				Ultimates.press(p(), server.getTickCount());
				Gravity.aim(p(), 10, 0);
			});
			then(14, () -> Gravity.drop(p()));
			then(4, () -> {
				for (int x = 3; x <= 17; x++) for (int z = -7; z <= 7; z++) for (int y = 1; y <= 8; y++) block(x, y, z);
			});
			then(32, () -> {
				near("the spot was filled up meanwhile: back at the start", p().position().distanceTo(home), 0, 0.5);
				is("... not in a block", level.noCollision(p()), true);
				clean();
				lift(p(), 0, 20, 0);
				Ultimates.press(p(), server.getTickCount());
				is("from the air", Gravity.gone(p()), true);
			});
			then(12, () -> Gravity.drop(p()));
			then(50, () -> {
				near("... lands below: height", up(p()), 0, 0.02);
				clean();
				Ultimates.press(p(), server.getTickCount());
			});
			then(5, () -> lift(p(), 30, 0, 5));
			then(3, () -> {
				is("teleported away meanwhile: over", Gravity.devState(p()) + " " + p().hasEffect(MobEffects.INVISIBILITY), " false");
				near("... and stays there", ahead(p()), 29.9, 30.1);
				clean();
				is("no block has changed", print() == blocks, true);
				// the arena's ring: nobody lands outside its wall
				ServerLevel arena = server.getLevel(Arena.KEY);
				arena.getChunk(BlockPos.containing(Arena.PAD_A));
				p().teleportTo(arena, Arena.PAD_A.x, Arena.PAD_A.y, Arena.PAD_A.z, 0, 0);
			});
			then(20, () -> {
				kit(p());
				for (int x = -2; x <= 1; x++) for (int z = -17; z <= -12; z++) p().serverLevel().getChunk(x, z);
				Ultimates.press(p(), server.getTickCount());
				is("in the ring", Gravity.gone(p()), true);
				Gravity.aim(p(), 0, -24);
			});
			then(14, () -> Gravity.drop(p()));
			then(36, () -> {
				double far = p().position().subtract(0.5, 0, Arena.RING_Z + 0.5).horizontalDistance();
				near("... lands inside, blocks from the middle", far, 24, Arena.RING_R - 0.9);
				near("... on the floor", p().getY() - Arena.PAD_A.y, -0.5, 1.5);
				p().teleportTo(level, home.x, home.y, home.z, -90, 0);
			});
			then(5, () -> {
			});
		}

		/** One party, with COMBO_PARTY_PROTECTION off: what the aura itself promises. clean() ends it. */
		void mates() {
			for (Fake x : List.of(me, other)) Allies.TEST_PARTY.add(x.p.getUUID());
		}

		/** Every move at a friend, with an enemy beside them who does get it. */
		void friends() {
			then(5, () -> {
				clean();
				mates();
				put(o(), 6, 0);
				go(Ability.SHIFT, CastMode.TAP);
			});
			then(25, () -> {
				near("Party: Shift through a friend: they lost", lost(o()), 0, 0);
				is("... no slam", me.got("slam"), "0x ");
				clean();
				mates();
				put(o(), 2, 0);
				a = husk(-2, 0);
				go(Ability.SHIFT, CastMode.CHARGED);
				hop();
			});
			then(60, () -> {
				near("Moonwalk's landing beside a friend: they lost", lost(o()), 0, 0);
				near("... an enemy there lost", lost(a), 1, 20);
				clean();
				mates();
				put(o(), 6, 0);
				is("Wrong Way at a friend", cast(p(), Ability.WRONG_WAY, CastMode.TAP), false);
				put(o(), 9, 0);
				a = husk(4, 0);
				go(Ability.WRONG_WAY, CastMode.TAP);
			});
			then(36, () -> {
				near("an enemy thrown at a friend: the friend lost", lost(o()), 0, 0);
				clean();
				mates();
				put(o(), 20, 5);
				a = husk(20, -5);
				go(Ability.WRONG_WAY, CastMode.CHARGED);
				arrow(o(), 7, 0.4, 1.6);
				arrow(a, 7, 0, 1.6);
				arrow(a, 7, -0.4, 1.6);
			});
			then(14, () -> {
				is("Catch: the enemy's two arrows, not the friend's", Gravity.devState(p()), "ring caught=2");
				put(o(), 8, 0.6);
				b = husk(8, -0.6);
				// at the ground between them
				look(p(), -90, 11.5f);
				go(Ability.WRONG_WAY, CastMode.SNEAK);
			});
			then(30, () -> {
				near("Return on a friend and an enemy: the friend lost", lost(o()), 0, 0);
				near("... the enemy got both", lost(b), 6, 6);
				clean();
				mates();
				go(Ability.MOON, CastMode.TAP);
				put(o(), 16, 4);
				spot = o().position();
			});
			then(40, () -> {
				near("the moon does not pull a friend: moved", o().position().distanceTo(spot), 0, 0.1);
				clean();
				mates();
				put(o(), 4, 0.5);
				a = husk(4, -0.5);
				go(Ability.MOON, CastMode.CHARGED);
			});
			// out of its way, then where it breaks
			then(20, () -> {
				near("Rolling Moon over a friend: they lost", lost(o()), 0, 0);
				near("... an enemy beside them lost", lost(a), 5, 6);
				put(o(), 25, 0.5);
			});
			then(30, () -> {
				is("... it broke", me.got("rollend").startsWith("1x"), true);
				near("... on a friend: they lost", lost(o()), 0, 0);
				clean();
				mates();
				put(o(), 11, 0);
				spot = o().position();
				a = husk(9, 0);
				Ultimates.press(p(), server.getTickCount());
				Gravity.aim(p(), 10, 0);
			});
			then(24, () -> is("the key drops", Gravity.drop(p()), true));
			then(38, () -> {
				near("Re-entry on a friend: they lost", lost(o()), 0, 0);
				near("... thrown", o().position().distanceTo(spot), 0, 0.3);
				near("... an enemy there lost", lost(a), 12, 16);
				clean();
			});
		}

		void ends() {
			for (String how : List.of("another aura", "a match begins", "another dimension", "death", "death, back at once")) for (boolean high : new boolean[]{false, true}) {
				String name = how + (high ? ", in the sky" : "");
				then(3, () -> {
					clean();
					if (high) Ultimates.press(p(), server.getTickCount());
					else {
						lift(p(), 0, 3, 0);
						cast(p(), Ability.SHIFT, CastMode.SNEAK);
						cast(p(), Ability.MOON, CastMode.TAP);
						cast(p(), Ability.WRONG_WAY, CastMode.CHARGED);
						Arrow x = arrow(o(), 7, 0, 1.6);
						x.setPos(x.getX(), x.getY() + 3, x.getZ());
						shot = arrow(husk(40, 12), 22, 2, 1.5);
					}
				});
				then(8, () -> {
					is(name + ": before", Gravity.devState(p()), high ? "flight" : "anchor ring caught=1 moon");
					switch (how) {
						case "another aura" -> AuraState.get(server).getOrCreate(p().getUUID()).aura = AuraType.FIRE;
						case "a match begins" -> Arena.resetCooldowns(p());
						case "another dimension" -> p().teleportTo(server.getLevel(Level.NETHER), 0, 200, 0, 0, 0);
						default -> {
							p().hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
							is(name + ": they died", p().isAlive(), false);
							if (!how.equals("death")) {
								back();
								is(name + ": alive again in the same tick", p().isAlive(), true);
							}
						}
					}
				});
				then(3, () -> {
					is(name + ": after", Gravity.devState(p()) + " " + p().getAbilities().mayfly + " " + p().hasEffect(MobEffects.INVISIBILITY), " false false");
					is(name + ": told", overs() > 0, true);
					if (!high) {
						is(name + ": the arrow it was going round is free", shot == null || !GravityShots.holds(shot), true);
						is(name + ": the caught arrow is an item", items(Items.ARROW) + p().getInventory().countItem(Items.ARROW), 1);
					}
					if (how.equals("death")) {
						back();
					}
					if (p().level() != level) p().teleportTo(level, home.x, home.y, home.z, -90, 0);
				});
				then(how.startsWith("death") ? 65 : 5, () -> {
				});
			}
			then(5, () -> {
				clean();
				// open since 6.4.0; the command gives the whole aura
				is("open", List.of(AuraType.open()).contains(AuraType.GRAVITY) + " " + AuraConfig.GRAVITY_ROLLABLE, AuraConfig.GRAVITY_ROLLABLE + " " + AuraConfig.GRAVITY_ROLLABLE);
				AuraState.get(server).getOrCreate(p().getUUID()).aura = AuraType.FIRE;
				AuraState.get(server).getOrCreate(p().getUUID()).mastery.remove(AuraType.GRAVITY);
				AuraState.get(server).getOrCreate(p().getUUID()).awakened.remove(AuraType.GRAVITY);
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "aura setaura GravityTest gravity");
			});
			then(5, () -> {
				is("/aura setaura gravity", AuraState.get(server).getOrCreate(p().getUUID()).aura, AuraType.GRAVITY);
				is("... Mastery and Ultimate", AuraState.get(server).getOrCreate(p().getUUID()).mastery.get(AuraType.GRAVITY) + " " + AuraState.get(server).getOrCreate(p().getUUID()).awakened.contains(AuraType.GRAVITY), "5 true");
				is("... keys", com.toast.aurapoints.ability.Loadouts.keySlots(AuraState.get(server).getOrCreate(p().getUUID())), List.of(Ability.SHIFT, Ability.WRONG_WAY, Ability.MOON));
				clean();
				is("no block has changed", print() == blocks, true);
				over = true;
				server.getPlayerList().remove(p());
				server.getPlayerList().remove(o());
				is("logged out: nothing remembered", Gravity.devSizes(), "0 0 0 0");
				built.forEach(x -> level.setBlockAndUpdate(x, Blocks.AIR.defaultBlockState()));
				state.cooldownsDisabled = before;
				AuraConfig.COMBO_PARTY_PROTECTION = party;
				level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(spawning, server);
				level.getGameRules().getRule(GameRules.RULE_DO_IMMEDIATE_RESPAWN).set(respawn, server);
				server.setDifficulty(difficulty, true);
				state.setDirty();
				forced.forEach(x -> level.setChunkForced(x.x, x.z, false));
				running = false;
				log("done: " + good + " ok, " + bad + " wrong (must be 0)");
			});
		}
	}
}
