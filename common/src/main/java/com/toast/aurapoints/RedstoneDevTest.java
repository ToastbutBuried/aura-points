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
import com.toast.aurapoints.ability.Redstone;
import com.toast.aurapoints.ability.Ultimates;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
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
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * DEV ONLY (aurapoints.devtest): /auradev redstone - every rule of the Redstone aura with two players who really are on the server (SpiritDevTest.Fake).
 * Logs [redstonetest] lines with "(must be ...)". /auradev redstoneset: the aura for whoever runs it. /auradev redstonecast MOVE: one move.
 * /auradev redstonefilm: all of it one after the other, for the client playtest.
 */
final class RedstoneDevTest {

	private RedstoneDevTest() {
	}

	private static boolean running;

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4))
				.then(Commands.literal("redstone").executes(ctx -> {
					run(ctx.getSource().getServer());
					return 1;
				}))
				.then(Commands.literal("redstonepush").executes(ctx -> {
					ServerLevel level = ctx.getSource().getServer().overworld();
					var spawn = level.getSharedSpawnPos();
					for (int x = -4; x <= 4; x++) for (int z = -3; z <= 3; z++) level.setChunkForced((spawn.getX() >> 4) + x, (spawn.getZ() >> 4) + z, true);
					Vec3 home = new Vec3(spawn.getX() + 0.5, 200, spawn.getZ() + 0.5);
					for (int x = -5; x <= 40; x++) for (int z = -3; z <= 25; z++) level.setBlockAndUpdate(BlockPos.containing(home).offset(x, -1, z), Blocks.STONE.defaultBlockState());
					double[] speeds = {0.5, 0.75, 1, 1.25, 1.5};
					AuraFx.later(ctx.getSource().getServer(), 60, () -> {
						for (int i = 0; i < speeds.length; i++) for (int up = 0; up < 2; up++) {
							double v = speeds[i], y = up == 0 ? 0.28 : 0.4;
							Mob e = husk(level, home.add(0, 0, i * 4 + up * 2), 200);
							AuraFx.later(level.getServer(), 10, () -> e.setDeltaMovement(v, y, 0));
							AuraFx.later(level.getServer(), 45, () -> {
								log("push " + v + " up " + y + ": " + f(e.getX() - home.x) + " blocks, per unit " + f((e.getX() - home.x) / v));
								e.discard();
							});
						}
					});
					return 1;
				}))
				.then(Commands.literal("redstoneset").executes(ctx -> set(ctx.getSource().getPlayerOrException())))
				.then(Commands.literal("redstonefilm").executes(ctx -> film(ctx.getSource().getPlayerOrException())))
				.then(Commands.literal("redstonecast").then(Commands.argument("move", StringArgumentType.word()).executes(ctx ->
						show(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "move"))))));
	}

	private static void log(String s) {
		AuraPoints.LOGGER.info("[redstonetest] {}", s);
	}

	private static String f(double d) {
		return String.format(Locale.ROOT, "%.2f", d);
	}

	private static AuraPlayerData kit(ServerPlayer p) {
		AuraPlayerData d = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		d.aura = AuraType.REDSTONE;
		d.awakened.add(AuraType.REDSTONE);
		d.mastery.put(AuraType.REDSTONE, 5);
		d.owned.addAll(AuraType.REDSTONE.abilities);
		return d;
	}

	private static int set(ServerPlayer p) {
		AuraPlayerData d = kit(p);
		AuraState.get(p.getServer()).cooldownsDisabled = true;
		NetworkHandler.syncAura(p, d);
		NetworkHandler.syncOwned(p, d);
		return 1;
	}

	private static boolean cast(ServerPlayer p, Ability a, CastMode mode) {
		return AuraAbilities.tryActivate(p, a, p.getServer().getTickCount(), mode);
	}

	private static int show(ServerPlayer p, String name) {
		boolean done = switch (name) {
			case "kick" -> cast(p, Ability.KICK_OFF, CastMode.TAP);
			case "stilts" -> cast(p, Ability.KICK_OFF, CastMode.SNEAK);
			case "dozer" -> cast(p, Ability.KICK_OFF, CastMode.CHARGED);
			case "fist" -> cast(p, Ability.PISTON_FIST, CastMode.TAP);
			case "sticky" -> cast(p, Ability.PISTON_FIST, CastMode.SNEAK);
			case "hammer" -> cast(p, Ability.PISTON_FIST, CastMode.CHARGED);
			case "volley" -> cast(p, Ability.VOLLEY, CastMode.TAP);
			case "steam" -> cast(p, Ability.VOLLEY, CastMode.SNEAK);
			case "watch" -> cast(p, Ability.VOLLEY, CastMode.CHARGED);
			case "last" -> {
				Ultimates.press(p, p.getServer().getTickCount());
				yield !Redstone.devTrack(p).isEmpty();
			}
			default -> false;
		};
		log(name + " " + done + " (must be true)");
		return 1;
	}

	private static Mob husk(ServerLevel level, Vec3 at, double health) {
		Mob e = EntityType.HUSK.create(level);
		e.moveTo(at.x, at.y, at.z, 180, 0);
		e.setYHeadRot(180);
		e.setYBodyRot(180);
		e.setPersistenceRequired();
		e.setSilent(true);
		e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
		e.getAttribute(Attributes.ARMOR).setBaseValue(0);
		e.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
		e.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
		e.setHealth((float) health);
		e.setOnGround(true);
		level.addFreshEntity(e);
		return e;
	}

	// ---------------------------------------------------------------
	// The film
	// ---------------------------------------------------------------

	private static void view(int camera) {
		try {
			Class.forName("com.toast.aurapoints.client.DevShowcaseClient").getMethod("camera", int.class).invoke(null, camera);
		} catch (ReflectiveOperationException e) {
			log("no camera here");
		}
	}

	private static int film(ServerPlayer p) {
		set(p);
		p.setGameMode(GameType.SURVIVAL);
		MinecraftServer server = p.getServer();
		ServerLevel level = p.serverLevel();
		Vec3 home = new Vec3(Math.floor(p.getX()) + 0.5, p.getY(), Math.floor(p.getZ()) + 0.5);
		BlockPos base = BlockPos.containing(home);
		for (int x = -4; x <= 4; x++) for (int y = 0; y < 3; y++) {
			level.setBlockAndUpdate(base.offset(x, y, 11), Blocks.STONE_BRICKS.defaultBlockState());
			level.setBlockAndUpdate(base.offset(x, y, 12), Blocks.STONE_BRICKS.defaultBlockState());
		}
		scene(p, home, 0);
		return 1;
	}

	private static void scene(ServerPlayer p, Vec3 home, int i) {
		MinecraftServer server = p.getServer();
		ServerLevel level = p.serverLevel();
		Object[][] scenes = {
				// move, camera (0 first person, 1 from behind, 2 from the front), ticks, pitch, start z, enemies {x, z}...
				{"kick", 1, 50, -25f, 0.0, new double[][]{}},
				{"stilts", 1, 150, 10f, 2.0, new double[][]{}},
				{"dozer", 1, 60, 5f, 0.0, new double[][]{{0, 4}, {1, 5}, {-1, 5.5}}},
				{"dozer", 2, 40, 5f, 13.0, new double[][]{}},
				{"kick", 1, 40, 0f, 13.0, new double[][]{}},
				{"fist", 0, 50, 5f, 0.0, new double[][]{{0, 4}}},
				{"fist", 1, 50, 5f, 6.0, new double[][]{{0, 10}}},
				{"sticky", 0, 45, 3f, 0.0, new double[][]{{0, 9}}},
				{"sticky", 1, 45, 3f, 0.0, new double[][]{{0, 9}}},
				{"hammer", 1, 75, 15f, 0.0, new double[][]{{0, 2}, {1, 2.6}}},
				{"hammer", 0, 75, 20f, 0.0, new double[][]{{0, 2.4}}},
				{"volley", 0, 45, 1f, 0.0, new double[][]{{0, 9}}},
				{"volley", 2, 45, 1f, 0.0, new double[][]{{0, 9}}},
				{"steam", 1, 50, 10f, 0.0, new double[][]{{0, 2}, {2, 1}, {-2, 1}, {1.5, -1.5}}},
				{"watch", 2, 90, 5f, 4.0, new double[][]{{0.5, -1}}},
				{"part", 1, 60, 20f, 4.0, new double[][]{}},
				{"last", 0, 110, 3f, 14.0, new double[][]{{0, 40}, {1.4, 41}, {-1.5, 40.6}, {0.2, 28}}},
				{"last", 1, 110, 3f, 14.0, new double[][]{{0, 34}, {1.5, 35}, {-1.5, 35}}},
				{"last", 2, 110, 3f, 14.0, new double[][]{{0, 34}, {1.5, 35}, {-1.5, 35}}},
				{"drop", 1, 60, 10f, 4.0, new double[][]{}},
		};
		if (i >= scenes.length) {
			log("film done");
			return;
		}
			Object[] s = scenes[i];
			String move = (String) s[0];
			Vec3 from = home.add(0, 0, (double) s[4]);
			AuraFx.later(server, 1, () -> {
				Redstone.forget(p);
				level.getEntitiesOfClass(Mob.class, new AABB(home, home).inflate(60)).forEach(Entity::discard);
				p.setHealth(20);
				p.teleportTo(level, from.x, from.y, from.z, 0, (float) s[3]);
				view((int) s[1]);
				for (double[] e : (double[][]) s[5]) husk(level, home.add(e[0], 0, e[1]), 60);
			});
			AuraFx.later(server, 14, () -> {
				if (move.equals("part")) p.hurt(level.damageSources().mobAttack(husk(level, from.add(0, 0, 3), 60)), 8);
				else if (move.equals("drop")) p.teleportTo(level, from.x, from.y + 6, from.z, 0, 10);
			else show(p, move);
			});
			// on the stilts somebody has to walk: over the wall
			if (move.equals("stilts")) for (int t = 34; t < 135; t += 1) AuraFx.later(server, t, () -> {
				p.connection.send(new net.minecraft.network.protocol.game.ClientboundExplodePacket(p.getX(), p.getY(), p.getZ(), 0, List.of(), new Vec3(0, 0, 0.09),
						net.minecraft.world.level.Explosion.BlockInteraction.KEEP, net.minecraft.core.particles.ParticleTypes.SMOKE, net.minecraft.core.particles.ParticleTypes.SMOKE,
						net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(net.minecraft.sounds.SoundEvents.EMPTY)));
			});
		// turned aside after the throw, or your own back hides the track
		if (move.equals("last") && (int) s[1] > 0) AuraFx.later(server, 18, () -> p.teleportTo(level, from.x, from.y, from.z, (int) s[1] == 1 ? 38 : 150, 8));
		int length = (int) s[2] + 14;
		AuraFx.later(server, length, () -> {
			log("  " + move + " from " + f(from.z - home.z) + " to " + f(p.getZ() - home.z));
			scene(p, home, i + 1);
		});
	}

	// ---------------------------------------------------------------
	// The rules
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
		final Fake me = new Fake("5d1e3c1a-0000-4000-8000-00000000e601", "RedstoneTest"), other = new Fake("5d1e3c1a-0000-4000-8000-00000000e602", "RedstoneOther");
		final AuraState state;
		final boolean before, party = AuraConfig.COMBO_PARTY_PROTECTION, spawning;
		final BlockPos floor;
		final Vec3 home;
		final List<BlockPos> built = new ArrayList<>(), walls = new ArrayList<>();
		final Deque<Object[]> steps = new ArrayDeque<>();
		boolean over;
		LivingEntity a, b, c;
		Vec3 spot;
		int count;
		net.minecraft.world.Difficulty difficulty;

		Test(MinecraftServer server, ServerLevel level, List<ChunkPos> forced) {
			this.server = server;
			this.level = level;
			this.forced = forced;
			state = AuraState.get(server);
			before = state.cooldownsDisabled;
			spawning = level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING);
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
					AuraPoints.LOGGER.error("[redstonetest] step failed", e);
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
					AuraPoints.LOGGER.error("[redstonetest] tick failed", e);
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
				Redstone.forget(x.p);
				x.p.setGameMode(GameType.SURVIVAL);
				x.p.removeAllEffects();
				x.p.setHealth(20);
				x.p.getFoodData().setFoodLevel(10);
				x.p.getFoodData().setSaturation(0);
				x.p.clearFire();
				x.p.invulnerableTime = 0;
				x.p.setDeltaMovement(Vec3.ZERO);
				x.read();
				x.fx.clear();
				AuraAbilities.setCooldown(x.p, Ability.LAST_STOP, 0, server.getTickCount());
			}
			for (Entity e : level.getEntities((Entity) null, new AABB(home, home).inflate(70), e -> !(e instanceof ServerPlayer))) e.discard();
			put(p(), 0, 0);
			put(o(), 0, -12);
			party(false);
			AuraState.get(server).getOrCreate(o().getUUID()).aura = null;
			kit(p());
			state.cooldownsDisabled = true;
			a = b = c = null;
		}

		void party(boolean on) {
			AuraConfig.COMBO_PARTY_PROTECTION = false;
			for (Fake x : List.of(me, other)) {
				if (on) Allies.TEST_PARTY.add(x.p.getUUID());
				else Allies.TEST_PARTY.remove(x.p.getUUID());
			}
		}

		/** +x is where the test player looks. */
		void put(ServerPlayer x, double ahead, double right) {
			x.teleportTo(level, home.x + ahead, home.y, home.z + right, -90, 0);
			x.setYRot(-90);
			x.setYHeadRot(-90);
			x.setXRot(0);
			x.setOnGround(true);
			x.fallDistance = 0;
		}

		Mob mob(double ahead, double right) {
			return husk(level, home.add(ahead, 0, right), 200);
		}

		void wall(int ahead, int high) {
			for (int z = -4; z <= 4; z++) for (int y = 1; y <= high; y++) {
				BlockPos w = floor.offset(ahead, y, z);
				walls.add(w);
				level.setBlockAndUpdate(w, Blocks.STONE.defaultBlockState());
			}
		}

		double lost(LivingEntity e) {
			return (e.getMaxHealth() - e.getHealth()) / AuraAbilities.scaled(e, 1);
		}

		double ahead(Entity e) {
			return e.getX() - home.x;
		}

		void go(Ability ability, CastMode mode) {
			log("  " + ability.displayName + " " + mode + " " + cast(p(), ability, mode) + " (must be true)");
		}

		void start() {
			level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
			difficulty = server.getWorldData().getDifficulty();
			server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true); // (easy takes half of what mobs do)
			level.setDayTime(18000);
			for (int x = -30; x <= 50; x++) for (int z = -14; z <= 14; z++) built.add(floor.offset(x, 0, z));
			built.forEach(b -> level.setBlockAndUpdate(b, Blocks.STONE.defaultBlockState()));
			try {
				me.join(level);
				other.join(level);
			} catch (Exception e) {
				AuraPoints.LOGGER.error("[redstonetest] no players", e);
				running = false;
				return;
			}
			ticks();
			// (freshly joined players can't be hurt for three seconds)
			then(70, this::clean);
			boots();
			fist();
			pack();
			passives();
			last();
			ends();
			next();
		}

		void boots() {
			then(2, () -> go(Ability.KICK_OFF, CastMode.TAP));
			then(30, () -> {
				log("Kick-Off, looking straight ahead: " + f(ahead(p())) + " blocks (must be about 8), " + me.got("kick"));
				clean();
				go(Ability.KICK_OFF, CastMode.SNEAK);
				log("Stilts: may stand in the air " + p().getAbilities().mayfly + " (must be true), " + me.got("stilts"));
			});
			then(AuraConfig.REDSTONE_STILTS_TICKS + 3, () -> {
				log("Stilts over: " + p().getAbilities().mayfly + ", state " + Redstone.devState(p()) + " (must be false, 0 0 0 0 0 0 0), " + me.got("stilts"));
				clean();
				wall(9, 3);
				a = mob(4, 0);
				b = mob(5, 1);
				party(true);
				put(o(), 5, -1);
				go(Ability.KICK_OFF, CastMode.CHARGED);
			});
			then(20, () -> {
				log("Bulldoze into a wall at 8.5: pushed to " + f(ahead(a)) + " and " + f(ahead(b)) + " (must be about 8), lost " + f(lost(a)) + " and " + f(lost(b)) + " (must be 4 4), you at " + f(ahead(p())) + ", over "
						+ Redstone.devState(p()) + ", packets " + me.got("crush"));
				log("a friend in the way: at " + f(ahead(o())) + ", lost " + f(20 - o().getHealth()) + " (must be 5.00 0.00)");
				clean();
				a = mob(4, 0);
				go(Ability.KICK_OFF, CastMode.CHARGED);
			});
			then(20, () -> log("Bulldoze in the open: you " + f(ahead(p())) + " (must be about 10), they " + f(ahead(a)) + " (must be further), lost " + f(lost(a)) + " (must be 0)"));
		}

		void fist() {
			then(2, () -> {
				clean();
				a = mob(4, 0);
				go(Ability.PISTON_FIST, CastMode.TAP);
			});
			then(25, () -> {
				log("Piston Fist: lost " + f(lost(a)) + " (must be 5), from 4 to " + f(ahead(a)) + " (must be 5 or more further), " + me.got("fist"));
				clean();
				wall(8, 3);
				a = mob(4, 0);
				go(Ability.PISTON_FIST, CastMode.TAP);
			});
			then(25, () -> {
				log("with a wall behind them: lost " + f(lost(a)) + " (must be 8)");
				clean();
				party(true);
				put(o(), 4, 0);
				cast(p(), Ability.PISTON_FIST, CastMode.TAP);
			});
			then(10, () -> {
				log("a friend there: lost " + f(20 - o().getHealth()) + ", at " + f(ahead(o())) + " (must be 0.00, 4.00)");
				clean();
				a = mob(9, 0);
				go(Ability.PISTON_FIST, CastMode.SNEAK);
			});
			then(25, () -> {
				log("Sticky Fist: lost " + f(lost(a)) + " (must be 2), from 9 to " + f(ahead(a)) + " (must be about 2)");
				clean();
				party(true);
				put(o(), 9, 0);
				go(Ability.PISTON_FIST, CastMode.SNEAK);
			});
			then(25, () -> {
				log("Sticky Fist on a friend: lost " + f(20 - o().getHealth()) + " (must be 0), from 9 to " + f(ahead(o())) + " (must be about 2)");
				clean();
				wall(9, 5);
				p().setXRot(-15);
				go(Ability.PISTON_FIST, CastMode.SNEAK);
			});
			then(12, () -> {
				log("Sticky Fist on a wall at 8.5: you at " + f(ahead(p())) + " (must be about 8)");
				clean();
				a = mob(2, 0);
				b = mob(8, 0);
				go(Ability.PISTON_FIST, CastMode.CHARGED);
			});
			then(4 * 14 + 8, () -> log("Jackhammer: lost " + f(lost(a)) + " (must be 6), slowed " + a.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) + " (must be true), one further away " + f(lost(b)) + " (must be 0), " + me.got("thump") + " (must be 4x)"));
		}

		void pack() {
			then(2, () -> {
				clean();
				a = mob(12, 0);
				go(Ability.VOLLEY, CastMode.TAP);
			});
			then(30, () -> {
				log("Volley: lost " + f(lost(a)) + " (must be 6), " + me.got("bolt") + " (must be 4x)");
				clean();
				party(true);
				put(o(), 2, 0);
				o().setRemainingFireTicks(200);
				p().setRemainingFireTicks(200);
				a = mob(0, 3);
				b = mob(-3, 0);
				go(Ability.VOLLEY, CastMode.SNEAK);
				log("Blow Off Steam: you burn " + p().isOnFire() + ", the friend burns " + o().isOnFire() + " (must be false false)");
			});
			then(20, () -> {
				log("blown away: " + f(a.position().distanceTo(p().position())) + " " + f(b.position().distanceTo(p().position())) + " (must be 6 or more), lost " + f(lost(a)) + ", the friend at " + f(ahead(o())) + " (must be 0.00, 2.00)");
				clean();
				a = mob(-4, 0);
				b = mob(4, 0);
				go(Ability.VOLLEY, CastMode.CHARGED);
			});
			then(75, () -> {
				log("Watch My Back for 75 ticks: behind lost " + f(lost(a)) + " (must be 4), in front " + f(lost(b)) + " (must be 0)");
				clean();
				party(true);
				put(o(), -4, 0);
				go(Ability.VOLLEY, CastMode.CHARGED);
			});
			then(40, () -> log("a friend behind you: lost " + f(20 - o().getHealth()) + " (must be 0)"));
		}

		void passives() {
			then(2, () -> {
				clean();
				a = mob(2, 0);
				p().hurt(level.damageSources().mobAttack((Mob) a), 5);
				log("Spare Parts, a hit of 5: lost " + f(20 - p().getHealth()) + ", " + Redstone.devState(p()) + " (must be 5.00, nothing off)");
				clean();
				a = mob(2, 0);
				state.cooldownsDisabled = false;
				for (Ability k : List.of(Ability.KICK_OFF, Ability.PISTON_FIST, Ability.VOLLEY)) AuraAbilities.setCooldown(p(), k, 0, server.getTickCount());
				p().hurt(level.damageSources().mobAttack((Mob) a), 8);
				spot = Redstone.devLost(p());
				log("a hit of 8: lost " + f(20 - p().getHealth()) + " (must be 4), " + Redstone.devState(p()) + " (must be one off), it lies " + (spot == null ? "nowhere" : f(spot.distanceTo(p().position())) + " away") + ", " + me.got("lost"));
				int refused = 0;
				for (Ability k : List.of(Ability.KICK_OFF, Ability.PISTON_FIST, Ability.VOLLEY)) if (AuraAbilities.cooldownTicksLeft(p(), k, server.getTickCount()) > 100) refused++;
				log("keys gone " + refused + " (must be 1)");
			});
			then(16, () -> p().teleportTo(level, spot.x, spot.y, spot.z, -90, 0));
			then(3, () -> {
				int refused = 0;
				for (Ability k : List.of(Ability.KICK_OFF, Ability.PISTON_FIST, Ability.VOLLEY)) if (AuraAbilities.cooldownTicksLeft(p(), k, server.getTickCount()) > 0) refused++;
				log("picked up: keys gone " + refused + ", " + Redstone.devState(p()) + " (must be 0, nothing off), " + me.got("found"));
				clean();
				a = mob(2, 0);
				p().hurt(level.damageSources().mobAttack((Mob) a), 8);
				put(p(), -14, 6);
				int fired = 0;
				for (Ability k : List.of(Ability.KICK_OFF, Ability.PISTON_FIST, Ability.VOLLEY)) if (cast(p(), k, CastMode.TAP)) fired++;
				log("with cooldowns off a part that is off still refuses: " + fired + " of 3 went off (must be 2)");
			});
			then(AuraConfig.REDSTONE_SPARE_TICKS + 3, () -> {
				log("left lying: " + Redstone.devState(p()) + " (must be nothing off), " + me.got("found") + " (must end with 0)");
				clean();
				p().hurt(level.damageSources().fall(), 6);
				log("Shock Absorbers, 6 of fall damage: lost " + f(20 - p().getHealth()) + " (must be 3)");
				clean();
				p().teleportTo(level, home.x, home.y + 6, home.z, -90, 0);
				p().setOnGround(false);
			});
			// (nobody's client reports the fall: written down as the server would have)
			then(2, () -> p().fallDistance = 6);
			then(2, () -> {
				put(p(), 0, 0);
				p().fallDistance = 0;
			});
			then(3, () -> {
				log("a fall of 6: " + me.got("spring") + " (must be 1x)");
				p().setHealth(20);
				a = mob(4, 0);
				go(Ability.PISTON_FIST, CastMode.TAP);
				log("the next Piston Fist: lost " + f(lost(a)) + " (must be 7)");
			});
		}

		void last() {
			then(3, () -> {
				clean();
				// a step up, a ditch, and it has to bend
				wall(12, 1);
				for (int z = -4; z <= 4; z++) for (int x = 16; x <= 18; x++) {
					BlockPos hole = floor.offset(x, 0, z);
					walls.add(hole);
					level.setBlockAndUpdate(hole, Blocks.AIR.defaultBlockState());
				}
				a = mob(26, 0);
				c = mob(26, 4);
				party(true);
				put(o(), 25, -1.5);
				Ultimates.press(p(), server.getTickCount());
				count = Redstone.devTrack(p()).size();
				b = mob(7, 0.4);
			});
			then(4, () -> log("Last Stop: points at the press " + count + ", after 4 ticks " + Redstone.devTrack(p()).size() + " (must be 1 1: still in the air)"));
			then(6, () -> {
				count = Redstone.devTrack(p()).size();
				log("after 10 ticks " + count + " (must be about 9), nobody hurt " + f(lost(a) + lost(b)) + " (must be 0)");
			});
			then(12, () -> {
				var t = Redstone.devTrack(p());
				double gap = 0, high = 0, low = 0;
				for (int i = 1; i < t.size(); i++) gap = Math.max(gap, t.get(i).distanceTo(t.get(i - 1)));
				for (Vec3 v : t) {
					high = Math.max(high, v.y - home.y);
					low = Math.min(low, v.y - home.y);
				}
				log("laid: " + t.size() + " points, the end " + (t.isEmpty() ? "?" : f(t.get(t.size() - 1).distanceTo(a.position()))) + " from them (must be under 1), over the step at " + f(high) + " (must be 1), lowest " + f(low) + " (must be 0: over the gap), longest piece " + f(gap));
				log(me.got("rail") + "; " + me.got("cart") + " (must be 1x)");
			});
			then(45, () -> {
				log("the cart: at the end lost " + f(lost(a)) + " (must be 14), 4 blocks beside " + f(lost(c)) + " (must be between 6 and 14), on the track " + f(lost(b)) + " and beside it now " + f(b.getZ() - home.z) + " (must be 4, thrown aside), the friend " + f(20 - o().getHealth())
						+ " (must be 0), " + me.got("boom") + ", over " + Redstone.devState(p()));
				clean();
				a = mob(20, 0);
				Ultimates.press(p(), server.getTickCount());
			});
			then(26, () -> a.teleportTo(home.x + 20, home.y, home.z + 9));
			then(45, () -> {
				log("ran away when the cart came: lost " + f(lost(a)) + " (must be 0), " + me.got("boom") + " (must be 1x)");
				clean();
				put(o(), 20, 0);
				Ultimates.press(p(), server.getTickCount());
			});
			then(70, () -> {
				log("an enemy player at the end: lost " + f(20 - o().getHealth()) + " of 20 (14 x the damage players take " + AuraConfig.ABILITY_PLAYER_DAMAGE_MULTIPLIER + "), " + me.got("boom"));
				o().setHealth(20);
			});
		}

		void ends() {
			for (String how : List.of("another aura", "a match begins", "another dimension")) {
				then(3, () -> {
					clean();
					a = mob(20, 0);
					cast(p(), Ability.KICK_OFF, CastMode.SNEAK);
					cast(p(), Ability.VOLLEY, CastMode.CHARGED);
					Ultimates.press(p(), server.getTickCount());
				});
				then(8, () -> {
					String had = Redstone.devState(p());
					switch (how) {
						case "another aura" -> AuraState.get(server).getOrCreate(p().getUUID()).aura = AuraType.FIRE;
						case "a match begins" -> com.toast.aurapoints.arena.Arena.resetCooldowns(p());
						default -> p().teleportTo(server.getLevel(net.minecraft.world.level.Level.NETHER), 0, 200, 0, 0, 0);
					}
					log(how + ": before " + had + " (must be 1 0 0 1 0 0 1)");
				});
				then(3, () -> {
					log(how + ": after " + Redstone.devState(p()) + ", may fly " + p().getAbilities().mayfly + " (must be all 0, false), " + me.got("over"));
					if (p().level() != level) p().teleportTo(level, home.x, home.y, home.z, -90, 0);
				});
			}
			then(5, () -> {
				clean();
				Redstone.forget(p());
				log("all over " + Redstone.devState(p()));
				over = true;
				server.getPlayerList().remove(p());
				server.getPlayerList().remove(o());
				built.forEach(x -> level.setBlockAndUpdate(x, Blocks.AIR.defaultBlockState()));
				state.cooldownsDisabled = before;
				AuraConfig.COMBO_PARTY_PROTECTION = party;
				level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(spawning, server);
				server.setDifficulty(difficulty, true);
				state.setDirty();
				forced.forEach(x -> level.setChunkForced(x.x, x.z, false));
				running = false;
				log("done");
			});
		}
	}
}
