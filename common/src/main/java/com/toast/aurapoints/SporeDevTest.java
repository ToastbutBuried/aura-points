package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.toast.aurapoints.ability.Allies;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.ability.CastMode;
import com.toast.aurapoints.ability.Spore;
import com.toast.aurapoints.ability.Ultimates;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.geo.ShroomTitan;
import com.toast.aurapoints.shim.neoforge.common.util.FakePlayerFactory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * DEV ONLY (aurapoints.devtest): /auradev spore - Verdant's Spore branch on a fake player: every cast, the passives, both chains, the Ultimate,
 * the caps and what cleans up; logs [sporetest] lines with "(must be X)", about 80 s. /auradev sporeset = the branch for whoever runs it,
 * /auradev sporemove NAME = one move of it with something to hit.
 */
final class SporeDevTest {

	private SporeDevTest() {
	}

	private static final UUID ID = UUID.fromString("5d1e3c1a-0000-4000-8000-000000005b0e"), MATE = UUID.fromString("5d1e3c1a-0000-4000-8000-000000005b0f"),
			FOE = UUID.fromString("5d1e3c1a-0000-4000-8000-000000005b10");
	private static boolean running;

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4))
				.then(Commands.literal("spore").executes(ctx -> {
					run(ctx.getSource().getServer());
					return 1;
				}))
				.then(Commands.literal("sporeset").executes(ctx -> {
					ServerPlayer p = ctx.getSource().getPlayerOrException();
					AuraPlayerData d = kit(p);
					AuraState.get(p.getServer()).cooldownsDisabled = true;
					com.toast.aurapoints.network.NetworkHandler.syncAura(p, d);
					com.toast.aurapoints.network.NetworkHandler.syncOwned(p, d);
					return 1;
				}))
				.then(Commands.literal("sporemove").then(Commands.argument("move", StringArgumentType.word()).executes(ctx ->
						show(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "move"))))));
	}

	private static AuraPlayerData kit(ServerPlayer p) {
		AuraPlayerData d = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		d.aura = AuraType.VERDANT;
		d.mastery.put(AuraType.VERDANT, Math.max(AuraConfig.BRANCH_MASTERY_REQUIRED, 5));
		d.branches.put(AuraType.VERDANT, Branch.SPORE);
		d.branchUsed.add(AuraType.VERDANT);
		d.awakened.add(AuraType.VERDANT);
		d.owned.addAll(Branch.SPORE.abilities());
		d.owned.add(Ability.WELL_FED);
		d.owned.add(Ability.THORNLESS);
		return d;
	}

	private static void log(String s) {
		AuraPoints.LOGGER.info("[sporetest] {}", s);
	}

	private static String f(double d) {
		return String.format(Locale.ROOT, "%.2f", d);
	}

	private static String at(Vec3 v, Vec3 home) {
		Vec3 d = v.subtract(home);
		return "(" + f(d.x) + " " + f(d.y) + " " + f(d.z) + ")";
	}

	private static Mob dummy(ServerPlayer p, double ahead, double right) {
		return dummy(p, EntityType.HUSK, ahead, right);
	}

	/** Something {@code ahead} blocks in front and {@code right} to the side, looking at them. */
	private static Mob dummy(ServerPlayer p, EntityType<? extends Mob> type, double ahead, double right) {
		float yaw = (float) Math.toRadians(p.getYRot());
		Vec3 fwd = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw)), at = p.position().add(fwd.scale(ahead)).add(-fwd.z * right, 0, fwd.x * right);
		Mob e = type.create(p.serverLevel());
		e.moveTo(at.x, p.getY(), at.z, p.getYRot() + 180, 0);
		e.setYHeadRot(e.getYRot());
		e.setYBodyRot(e.getYRot());
		e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
		e.getAttribute(Attributes.ARMOR).setBaseValue(0);
		e.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
		e.setHealth(200);
		e.setNoAi(true);
		e.setSilent(true);
		p.serverLevel().addFreshEntity(e);
		return e;
	}

	private static double lost(LivingEntity e) {
		return e.getMaxHealth() - e.getHealth();
	}

	private static boolean cast(ServerPlayer p, Ability a, CastMode mode) {
		return AuraAbilities.tryActivate(p, a, p.getServer().getTickCount(), mode);
	}

	private static final List<Mob> SHOWN = new ArrayList<>();

	private static int show(ServerPlayer p, String name) {
		MinecraftServer server = p.getServer();
		switch (name) {
			case "mobs", "live" -> {
				SHOWN.forEach(Mob::discard);
				SHOWN.clear();
				SHOWN.add(dummy(p, 7, 2.4));
				SHOWN.add(dummy(p, EntityType.PILLAGER, 7.5, -2.4));
				SHOWN.add(dummy(p, 6, 0));
				if (name.equals("live")) SHOWN.forEach(m -> m.setNoAi(false));
			}
			case "nomobs" -> {
				SHOWN.forEach(Mob::discard);
				SHOWN.clear();
			}
			case "infect1", "infect2", "infect3" -> SHOWN.forEach(m -> Spore.devInfect(p, m, name.charAt(6) - '0'));
			case "puff" -> cast(p, Ability.PUFFBALL, CastMode.TAP);
			case "bounce" -> cast(p, Ability.PUFFBALL, CastMode.SNEAK);
			case "root" -> cast(p, Ability.PUFFBALL, CastMode.CHARGED);
			case "hijack" -> cast(p, Ability.HIJACK, CastMode.TAP);
			case "sprout" -> cast(p, Ability.HIJACK, CastMode.SNEAK);
			case "pop" -> cast(p, Ability.HIJACK, CastMode.CHARGED);
			case "trap" -> cast(p, Ability.TRAP_CAP, CastMode.TAP);
			case "trip" -> cast(p, Ability.TRAP_CAP, CastMode.SNEAK);
			case "crust" -> cast(p, Ability.TRAP_CAP, CastMode.CHARGED);
			// the whole charge
			case "crustfull" -> {
				com.toast.aurapoints.ability.Casts.devHeld(p, 200);
				cast(p, Ability.TRAP_CAP, CastMode.CHARGED);
			}
			case "titan" -> Ultimates.press(p, server.getTickCount());
			case "off" -> p.stopRiding();
			// onto the mushroom
			case "jump" -> {
				var caps = Spore.devCaps(p, "bounce");
				if (!caps.isEmpty()) p.teleportTo(p.serverLevel(), caps.get(0).x, caps.get(0).y + 1.6, caps.get(0).z, p.getYRot(), p.getXRot());
			}
			// onto the nearest mushroom that feeds or heals
			case "eat" -> {
				var caps = new ArrayList<>(Spore.devCaps(p, "feed"));
				caps.addAll(Spore.devCaps(p, "heal"));
				if (!caps.isEmpty()) p.teleportTo(p.serverLevel(), caps.get(0).x, caps.get(0).y, caps.get(0).z, p.getYRot(), p.getXRot());
			}
			// somebody walks into the trap
			case "bait" -> {
				var caps = Spore.devCaps(p, "trap");
				if (SHOWN.isEmpty()) SHOWN.add(dummy(p, 12, 6));
				if (!caps.isEmpty()) SHOWN.get(0).teleportTo(caps.get(0).x + 1.2, caps.get(0).y, caps.get(0).z + 0.3);
			}
			case "drop" -> {
				for (Mob m : SHOWN) {
					m.invulnerableTime = 0;
					m.hurt(p.damageSources().playerAttack(p), 1);
				}
			}
			case "kill" -> SHOWN.forEach(m -> {
				m.invulnerableTime = 0;
				m.hurt(p.damageSources().playerAttack(p), 1000);
			});
			case "hurt" -> {
				p.invulnerableTime = 0;
				p.setHealth(Math.max(p.getHealth(), 16));
				if (SHOWN.isEmpty()) SHOWN.add(dummy(p, 1.5, 4));
				p.hurt(p.damageSources().mobAttack(SHOWN.get(0)), 4);
			}
			case "hungry" -> {
				p.setHealth(8);
				p.getFoodData().setFoodLevel(6);
			}
			case "copies" -> com.toast.aurapoints.network.NetworkHandler.sendFx(p, com.toast.aurapoints.network.FxPacket.SPORE, p.getId(), "copies,100");
			case "stumble" -> com.toast.aurapoints.network.NetworkHandler.sendFx(p, com.toast.aurapoints.network.FxPacket.SPORE, p.getId(), "stumble,20");
			// another player (a fake one), infected and hijacked by you
			case "foe" -> {
				ServerPlayer foe = FakePlayerFactory.get(p.serverLevel(), new GameProfile(FOE, "SporeFoe"));
				foe.moveTo(p.getX(), p.getY(), p.getZ() + 5, 180, 0);
				foe.setHealth(20);
				p.serverLevel().addFreshEntity(foe);
				log("infect a stranger " + Spore.devInfect(p, foe, 2) + ", hijack " + cast(p, Ability.HIJACK, CastMode.TAP) + ", " + Spore.devState(p) + " (must be true, true, ill 1)");
				Allies.TEST_PARTY.add(p.getUUID());
				Allies.TEST_PARTY.add(FOE);
				Spore.forget(p);
				log("once in your party " + Spore.devInfect(p, foe, 2) + " (must be false)");
				Allies.TEST_PARTY.clear();
				AuraFx.later(server, 60, () -> p.serverLevel().removePlayerImmediately(foe, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED));
			}
			case "clear" -> Spore.forget(p);
			default -> log("no move " + name);
		}
		return 1;
	}

	// ---------------------------------------------------------------

	private static void run(MinecraftServer server) {
		if (running) return;
		running = true;
		ServerLevel level = server.overworld();
		var spawn = level.getSharedSpawnPos();
		List<ChunkPos> all = new ArrayList<>(), forced = new ArrayList<>();
		for (int x = -2; x <= 3; x++) for (int z = -2; z <= 2; z++) all.add(new ChunkPos((spawn.getX() >> 4) + x, (spawn.getZ() >> 4) + z));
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
		new Run(server, level, forced).start();
	}

	private static final class Run {
		final MinecraftServer server;
		final ServerLevel level;
		final List<ChunkPos> forced;
		final AuraState state;
		final boolean before;
		final ServerPlayer p;
		final AuraPlayerData data;
		final Vec3 home;
		final BlockPos floor;
		final List<BlockPos> built = new ArrayList<>();
		final List<Mob> mobs = new ArrayList<>();
		final double[] kept = new double[4];
		int t;
		final BiConsumer<Integer, Runnable> then;

		Run(MinecraftServer server, ServerLevel level, List<ChunkPos> forced) {
			this.server = server;
			this.level = level;
			this.forced = forced;
			p = FakePlayerFactory.get(level, new GameProfile(ID, "Spore"));
			state = AuraState.get(server);
			before = state.cooldownsDisabled;
			var spawn = level.getSharedSpawnPos();
			floor = new BlockPos(spawn.getX(), 199, spawn.getZ());
			home = new Vec3(spawn.getX() + 0.5, 200, spawn.getZ() + 0.5);
			data = kit(p);
			then = (wait, step) -> AuraFx.later(server, t += wait, () -> {
				try {
					step.run();
				} catch (Exception e) {
					AuraPoints.LOGGER.error("[sporetest] step failed", e);
				}
			});
		}

		/** Another row of steps (AuraFx.later takes 1200 ticks at most). */
		void next(int wait, Runnable part) {
			then.accept(wait, () -> {
				if (t >= 1200) log("part too long: " + t + " (must be under 1200)");
				t = 0;
				part.run();
			});
		}

		void clean() {
			mobs.forEach(Mob::discard);
			mobs.clear();
			Spore.forget(p);
			p.moveTo(home.x, home.y, home.z, -90, 0);
			p.setOnGround(true);
			p.setHealth(20);
			p.getFoodData().setFoodLevel(20);
			p.setShiftKeyDown(false);
			p.invulnerableTime = 0;
		}

		Mob mob(double ahead, double right) {
			Mob m = dummy(p, ahead, right);
			mobs.add(m);
			return m;
		}

		/** Looking down at a spot this far ahead. */
		void look(double ahead) {
			p.setXRot((float) Math.toDegrees(Math.atan2(p.getEyeHeight(), ahead)));
		}

		String stages() {
			StringBuilder s = new StringBuilder();
			for (Mob m : mobs) s.append(Spore.devStage(p, m)).append(' ');
			return s.toString().trim();
		}

		boolean owns(Ability a) {
			return AuraAbilities.hasAbility(data, a);
		}

		void start() {
			Spore.devPlayer(p);
			level.setWeatherParameters(12000, 0, false, false);
			state.cooldownsDisabled = true;
			for (int x = -6; x <= 22; x++) for (int z = -9; z <= 9; z++) built.add(floor.offset(x, 0, z));
			built.forEach(b -> level.setBlockAndUpdate(b, Blocks.STONE.defaultBlockState()));
			clean();
			log("kit " + Branch.current(data) + " number " + Branch.SPORE.number() + ", keys " + AuraType.VERDANT.keySlots(Branch.SPORE) + " (must be SPORE 3, [PUFFBALL, HIJACK, TRAP_CAP])");
			log("passives: contagion " + owns(Ability.CONTAGION) + ", decomposer " + owns(Ability.DECOMPOSER) + ", green thumb " + owns(Ability.GREEN_THUMB) + ", well fed " + owns(Ability.WELL_FED) + ", thornless "
					+ owns(Ability.THORNLESS) + ", bloom " + owns(Ability.BLOOM) + ", virulence " + owns(Ability.VIRULENCE) + " (must be true true true, then false four times)");
			data.branches.remove(AuraType.VERDANT);
			log("without the branch: well fed " + owns(Ability.WELL_FED) + ", thornless " + owns(Ability.THORNLESS) + ", contagion " + owns(Ability.CONTAGION) + " (must be true true false)");
			data.branches.put(AuraType.VERDANT, Branch.SPORE);
			log("nobody infected: hijack " + cast(p, Ability.HIJACK, CastMode.TAP) + ", sprout " + cast(p, Ability.HIJACK, CastMode.SNEAK) + ", pop " + cast(p, Ability.HIJACK, CastMode.CHARGED) + ", root "
					+ cast(p, Ability.PUFFBALL, CastMode.CHARGED) + " (must be false every time)");
			puffball();
		}

		void puffball() {
			then.accept(2, () -> {
				clean();
				mob(8, 0);
				mob(8, 2);
				mob(8, 6);
				log("puffball " + cast(p, Ability.PUFFBALL, CastMode.TAP) + ": " + Spore.devState(p) + " (must be true: balls 1)");
			});
			then.accept(14, () -> {
				kept[0] = Spore.devCloud(p);
				log("hit: lost " + f(lost(mobs.get(0))) + ", stages " + stages() + ", cloud " + f(kept[0]) + " (must be about " + f(AuraAbilities.scaled(mobs.get(0), AuraConfig.VERDANT_SPORE_PUFF_DAMAGE)) + ", 1 1 0, "
						+ f(AuraConfig.VERDANT_SPORE_CLOUD_RADIUS) + ")");
			});
			then.accept(AuraConfig.VERDANT_SPORE_CLOUD_EVERY_TICKS + 5, () -> log("stood in the cloud: stages " + stages() + " (must be 2 2 0)"));
			then.accept(AuraConfig.VERDANT_SPORE_CLOUD_TICKS - AuraConfig.VERDANT_SPORE_CLOUD_EVERY_TICKS, () -> log("cloud over: " + Spore.devState(p) + " (must be ill 2, clouds 0)"));
			then.accept(AuraConfig.VERDANT_SPORE_STAGE_TICKS, () -> {
				kept[1] = lost(mobs.get(0));
				log("by itself: stages " + stages() + " (must be 3 3 0)");
			});
			then.accept(AuraConfig.VERDANT_SPORE_DOT_EVERY_TICKS * 2, () -> log("two bites at stage 3: " + f(lost(mobs.get(0)) - kept[1]) + " (must be about " + f(2 * (AuraConfig.VERDANT_SPORE_DOT + 2 * AuraConfig.VERDANT_SPORE_DOT_STAGE))
					+ " times the PvE factor)"));
			then.accept(AuraConfig.VERDANT_SPORE_INFECT_TICKS - AuraConfig.VERDANT_SPORE_STAGE_TICKS - AuraConfig.VERDANT_SPORE_DOT_EVERY_TICKS * 2, () -> log("ran out: stages " + stages() + ", " + Spore.devState(p) + " (must be 0 0 0, nothing)"));
			// Spore Rain
			then.accept(100, () -> {
				clean();
				look(4);
				log("bounce cap " + cast(p, Ability.PUFFBALL, CastMode.SNEAK) + ": " + Spore.devState(p) + " at " + at(Spore.devCaps(p, "bounce").get(0), home) + " (must be true: bounce 1, x about 4)");
				p.setPos(home.add(0, 3, 0));
				p.setOnGround(false);
				p.setXRot(10);
				cast(p, Ability.PUFFBALL, CastMode.TAP);
			});
			then.accept(30, () -> log("Spore Rain: cloud " + f(Spore.devCloud(p)) + " (must be " + f(AuraConfig.VERDANT_SPORE_CLOUD_RADIUS * 1.6) + ")"));
			next(2, this::caps);
		}

		void caps() {
			then.accept(1, () -> {
				clean();
				for (int i = 0; i < 5; i++) {
					look(3 + i);
					cast(p, Ability.PUFFBALL, CastMode.SNEAK);
				}
				log("five bounce caps: " + Spore.devState(p) + " (must be bounce " + AuraConfig.VERDANT_SPORE_BOUNCE_MAX + ")");
				Vec3 c = Spore.devCaps(p, "bounce").get(0);
				Mob m = mob(3, 6);
				m.setNoAi(false);
				m.moveTo(c.x, c.y + 6, c.z);
			});
			then.accept(9, () -> kept[0] = 0);
			for (int i = 0; i < 30; i++) then.accept(1, () -> kept[0] = Math.max(kept[0], mobs.get(0).getDeltaMovement().y));
			then.accept(1, () -> {
				log("fell on one: thrown up at " + f(kept[0]) + ", lost " + f(lost(mobs.get(0))) + ", stage " + stages() + " (must be over 0.8, 0.00, 1)");
				Vec3 c = Spore.devCaps(p, "bounce").get(0);
				log("caught " + catches(c.add(0, 0.2, 0)) + ", next to it " + catches(c.add(0, 0.2, 2)) + " (must be true, false)");
				level.setBlockAndUpdate(BlockPos.containing(c.add(0, -0.5, 0)), Blocks.AIR.defaultBlockState());
				kept[1] = c.x;
			});
			then.accept(12, () -> {
				log("its ground dug away: " + Spore.devState(p) + " (must be bounce 2)");
				built.forEach(b -> level.setBlockAndUpdate(b, Blocks.STONE.defaultBlockState()));
				// Root Network: to the one looked at
				clean();
				look(5);
				cast(p, Ability.PUFFBALL, CastMode.SNEAK);
				p.moveTo(home.x + 15, home.y, home.z + 3, 90, 5);
				log("root network " + cast(p, Ability.PUFFBALL, CastMode.CHARGED) + ": " + Spore.devState(p) + " (must be true: root true)");
			});
			then.accept(AuraConfig.VERDANT_SPORE_ROOT_SINK_TICKS + 2, () -> {
				log("came out " + f(p.position().distanceTo(Spore.devCaps(p, "bounce").get(0))) + " from it at " + at(p.position(), home) + ", " + Spore.devState(p) + ", free " + level.noCollision(p)
						+ " (must be under 1.5, y about 0, root false, true)");
				// walled in while on the way
				p.moveTo(home.x + 15, home.y, home.z + 3, 90, 5);
				cast(p, Ability.PUFFBALL, CastMode.CHARGED);
				Vec3 c = Spore.devCaps(p, "bounce").get(0);
				for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = 0; y <= 1; y++) level.setBlockAndUpdate(BlockPos.containing(c).offset(x, y, z), Blocks.STONE.defaultBlockState());
			});
			then.accept(AuraConfig.VERDANT_SPORE_ROOT_SINK_TICKS + 2, () -> {
				log("the way out filled up: at " + at(p.position(), home) + ", " + Spore.devState(p) + " (must be (15.00 0.00 3.00), root false)");
				for (int x = -8; x <= 24; x++) for (int z = -9; z <= 9; z++) for (int y = 1; y <= 2; y++) level.setBlockAndUpdate(floor.offset(x, y, z), Blocks.AIR.defaultBlockState());
				clean();
			});
			// Trap Cap
			then.accept(2, () -> {
				look(6);
				log("trap " + cast(p, Ability.TRAP_CAP, CastMode.TAP) + " (must be true)");
				mob(6, 1);
			});
			then.accept(10, () -> log("not armed yet: " + Spore.devState(p) + ", stage " + stages() + " (must be trap 1, 0)"));
			then.accept(15, () -> {
				log("snapped: " + Spore.devState(p) + ", stage " + stages() + ", lost " + f(lost(mobs.get(0))) + " (must be trap 0, " + AuraConfig.VERDANT_SPORE_TRAP_STAGES + ", about "
						+ f(AuraAbilities.scaled(mobs.get(0), AuraConfig.VERDANT_SPORE_TRAP_DAMAGE)) + ")");
				clean();
				for (int i = 0; i < 5; i++) {
					look(3 + i);
					cast(p, Ability.TRAP_CAP, CastMode.TAP);
				}
				log("five traps: " + Spore.devState(p) + " (must be trap " + AuraConfig.VERDANT_SPORE_TRAP_MAX + ")");
				clean();
			});
			next(2, this::infected);
		}

		boolean catches(Vec3 at) {
			Mob probe = EntityType.HUSK.create(level);
			probe.setPos(at);
			return Spore.catches(probe);
		}

		void infected() {
			// Pop at each stage, alone and after Sprout
			then.accept(1, () -> {
				for (int i = 0; i < 3; i++) Spore.devInfect(p, mob(6, i * 5 - 5), i + 1);
				log("pop " + cast(p, Ability.HIJACK, CastMode.CHARGED) + " (must be true)");
			});
			then.accept(12, () -> {
				kept[0] = lost(mobs.get(0));
				kept[1] = lost(mobs.get(1));
				kept[2] = lost(mobs.get(2));
				float a = AuraConfig.VERDANT_SPORE_POP_DAMAGE, b = AuraConfig.VERDANT_SPORE_POP_DAMAGE_STAGE;
				log("pop at stage 1 2 3: " + f(kept[0]) + " " + f(kept[1]) + " " + f(kept[2]) + ", stages " + stages() + " (must be about " + f(AuraAbilities.scaled(mobs.get(0), a)) + " " + f(AuraAbilities.scaled(mobs.get(0), a + b)) + " "
						+ f(AuraAbilities.scaled(mobs.get(0), a + 2 * b)) + " and up to one bite, 0 0 0)");
				clean();
			});
			then.accept(230, () -> {
				Mob m = mob(6, 0);
				Spore.devInfect(p, m, 3);
				kept[3] = m.getAttributeValue(Attributes.MOVEMENT_SPEED);
				log("sprout " + cast(p, Ability.HIJACK, CastMode.SNEAK) + ": speed " + f(m.getAttributeValue(Attributes.MOVEMENT_SPEED) / kept[3]) + " of before (must be true: "
						+ f(1 - AuraConfig.VERDANT_SPORE_SPROUT_SLOW - 2 * AuraConfig.VERDANT_SPORE_SPROUT_SLOW_STAGE) + ")");
				kept[0] = lost(m);
				cast(p, Ability.HIJACK, CastMode.CHARGED);
			});
			then.accept(8, () -> {
				Mob m = mobs.get(0);
				log("Harvest: " + f(lost(m) - kept[0]) + " (must be about " + f(kept[2] * 1.4) + "), speed " + f(m.getAttributeValue(Attributes.MOVEMENT_SPEED) / kept[3]) + " (must be 1.00 again)");
				clean();
				// healing caps
				m = mob(3, 0);
				Spore.devInfect(p, m, 1);
				cast(p, Ability.HIJACK, CastMode.SNEAK);
			});
			for (int i = 0; i < 6; i++) then.accept(7, () -> {
				mobs.get(0).invulnerableTime = 0;
				mobs.get(0).hurt(p.damageSources().playerAttack(p), 1);
			});
			then.accept(14, () -> {
				var caps = Spore.devCaps(p, "heal");
				log("six hits: " + Spore.devState(p) + " (must be heal " + AuraConfig.VERDANT_SPORE_SPROUT_CAPS + ")");
				p.setHealth(10);
				if (!caps.isEmpty()) p.moveTo(caps.get(0).x, caps.get(0).y, caps.get(0).z);
				log("a fake player is not in the world, so nobody eats here; health " + f(p.getHealth()) + " (must be 10.00)");
				clean();
			});
			// Contagion: 3 of the 5 near, one stage less, dying in turn it does not go on for ever
			then.accept(2, () -> {
				Mob m = mob(6, 0);
				for (int i = 0; i < 5; i++) mob(5 + i * 0.5, 1.2 + i * 0.3);
				mob(6, 8);
				Spore.devInfect(p, m, 3);
				m.kill();
			});
			then.accept(2, () -> log("contagion: stages " + stages() + ", " + Spore.devState(p) + " (must be 0, then three 2s and the rest 0; ill 3)"));
			for (int g = 0; g < 4; g++) then.accept(4, () -> {
				for (Mob m : new ArrayList<>(mobs)) if (Spore.devStage(p, m) > 0 && m.isAlive()) {
					m.kill();
					return;
				}
			});
			then.accept(4, () -> {
				log("after four more deaths in turn: " + mobs.stream().filter(m -> !m.isAlive() || m.isRemoved()).count() + " dead (must be 5)");
				clean();
				// the most at once
				for (int i = 0; i < AuraConfig.VERDANT_SPORE_INFECT_MAX + 4; i++) Spore.devInfect(p, mob(3 + i % 6, i / 6 * 2 - 3), 1);
				log("many: " + Spore.devState(p) + " (must be ill " + AuraConfig.VERDANT_SPORE_INFECT_MAX + ")");
				clean();
				Mob villager = dummy(p, EntityType.VILLAGER, 4, 0);
				mobs.add(villager);
				Mob wolf = dummy(p, EntityType.WOLF, 4, 2);
				((net.minecraft.world.entity.animal.Wolf) wolf).setOwnerUUID(p.getUUID());
				mobs.add(wolf);
				log("villager " + Spore.devInfect(p, villager, 1) + ", own wolf " + Spore.devInfect(p, wolf, 1) + " (must be false false)");
				clean();
				// Decomposer
				Mob m = mob(4, 0);
				m.hurt(p.damageSources().playerAttack(p), 10000);
				Mob n = mob(4, 2);
				n.hurt(p.damageSources().playerAttack(p), 10000);
				log("two kills at once: " + Spore.devState(p) + " (must be feed 1)");
			});
			then.accept(3, () -> {
				clean();
				Mob m = mob(4, 0);
				Spore.devInfect(p, m, 2);
				log("purify " + Spore.purify(m) + ": stage " + stages() + ", again " + Spore.purify(m) + " (must be true: 0, false)");
				clean();
			});
			next(4, this::minds);
		}

		void minds() {
			then.accept(1, () -> {
				Mob a = mob(6, 0), b = mob(9, 1), boss = dummy(p, EntityType.WITHER, 8, -5), creeper = dummy(p, EntityType.CREEPER, 5, 5);
				mobs.add(boss);
				mobs.add(creeper);
				b.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
				Spore.devInfect(p, a, 2);
				Spore.devInfect(p, boss, 1);
				Spore.devInfect(p, creeper, 1);
				look(100);
				a.setNoAi(false);
				b.setNoAi(false);
				b.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
				log("hijack " + cast(p, Ability.HIJACK, CastMode.TAP) + ": it goes for " + (Spore.devPrey(a) == null ? "nobody" : Spore.devPrey(a) == p ? "you" : "one of them") + " (must be true: one of them)");
				a.setTarget(p);
				log("made to look at you it goes for " + (a.getTarget() == p ? "you" : "somebody else") + " (must be somebody else)");
				log("its hits on you stopped " + Spore.ownSide(p, level.damageSources().mobAttack(a)) + ", on its prey " + Spore.ownSide(Spore.devPrey(a), level.damageSources().mobAttack(a)) + " (must be true, false)");
				p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, boss.position().add(0, 1.5, 0));
				log("hijack the wither " + cast(p, Ability.HIJACK, CastMode.TAP) + " (must be false)");
				p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, creeper.position().add(0, 1, 0));
				Mob near = mob(5, 7);
				near.moveTo(creeper.getX() + 2, creeper.getY(), creeper.getZ()); // you have turned: not where mob() would put it
				near.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
				near.setHealth(200);
				log("hijack a creeper " + cast(p, Ability.HIJACK, CastMode.TAP) + ", its blast stopped on you " + Spore.ownSide(p, level.damageSources().mobAttack(creeper)) + " (must be true, true)");
				boss.discard();
				net.minecraft.core.BlockPos under = creeper.blockPosition().below();
				var ground = level.getBlockState(under);
				((net.minecraft.world.entity.monster.Creeper) creeper).ignite();
				AuraFx.later(server, 40, () -> log("the creeper went off " + creeper.isRemoved() + ", ground whole " + (!ground.isAir() && level.getBlockState(under) == ground) + ", the one next to it lost " + f(200 - near.getHealth()) + " (must be true, true, over 2)"));
			});
			then.accept(AuraConfig.VERDANT_SPORE_HIJACK_TICKS + AuraConfig.VERDANT_SPORE_HIJACK_STAGE_TICKS - 5, () -> log("they fought: the other lost " + f(lost(mobs.get(1))) + " (must be over 2)"));
			then.accept(10, () -> {
				log("free again: prey " + Spore.devPrey(mobs.get(0)) + " (must be null)");
				clean();
				// Bad Trip: two infected, one healthy, a boss
				Mob a = mob(6, 0), b = mob(7, 1.5), c = mob(5, -2), boss = dummy(p, EntityType.WITHER, 9, -4);
				mobs.add(boss);
				for (Mob m : List.of(a, b, boss)) Spore.devInfect(p, m, 1);
				look(6);
				log("bad trip " + cast(p, Ability.TRAP_CAP, CastMode.SNEAK) + ": " + Spore.devState(p) + " (must be true: trip 1)");
			});
			then.accept(35, () -> log("tripping go for: " + prey(0) + ", " + prey(1) + "; healthy " + prey(2) + "; boss " + prey(3) + " (must be a mob, a mob; null; null)"));
			then.accept(AuraConfig.VERDANT_SPORE_TRIP_TICKS + AuraConfig.VERDANT_SPORE_TRIP_LAST_TICKS + 2 * AuraConfig.VERDANT_SPORE_TRIP_LAST_STAGE_TICKS, () -> {
				log("over: " + prey(0) + ", " + Spore.devState(p) + " (must be null, trip 0)");
				clean();
			});
			next(2, this::crust);
		}

		String prey(int i) {
			LivingEntity e = Spore.devPrey(mobs.get(i));
			return e == null ? "null" : e instanceof Mob ? "a mob" : "a player";
		}

		void crust() {
			then.accept(1, () -> {
				Mob m = mob(2, 0);
				var hit = level.damageSources().mobAttack(m);
				com.toast.aurapoints.ability.Casts.devHeld(p, 0);
				log("overgrown " + cast(p, Ability.TRAP_CAP, CastMode.CHARGED) + ": takes " + f(Spore.devCrust(p)) + ", speed modifier "
						+ p.getAttribute(Attributes.MOVEMENT_SPEED).getModifiers().stream().anyMatch(x -> x.id().getPath().equals("spore_crust")) + " (must be true: " + f(AuraConfig.VERDANT_SPORE_CRUST_MIN) + ", true)");
				log("a second one " + cast(p, Ability.TRAP_CAP, CastMode.CHARGED) + " (must be false)");
				log("a hit of 5: " + f(Spore.soak(p, hit, 5)) + ", left " + f(Spore.devCrust(p)) + ", the attacker's stage " + stages() + " (must be -1.00, " + f(AuraConfig.VERDANT_SPORE_CRUST_MIN - 5) + ", 1)");
				log("the same moment again: " + f(Spore.soak(p, hit, 5)) + ", left " + f(Spore.devCrust(p)) + " (must be -1.00, the same)");
			});
			then.accept(11, () -> log("a hit of 10: " + f(Spore.soak(p, level.damageSources().mobAttack(mobs.get(0)), 10)) + ", left " + f(Spore.devCrust(p)) + " (must be " + f(10 - (AuraConfig.VERDANT_SPORE_CRUST_MIN - 5)) + ", 0.00)"));
			then.accept(4, () -> {
				log("its cloud: " + Spore.devState(p) + ", " + f(Spore.devCloud(p)) + " (must be clouds 1, crusts 0, " + f(AuraConfig.VERDANT_SPORE_CRUST_CLOUD_RADIUS) + ")");
				clean();
				com.toast.aurapoints.ability.Casts.devHeld(p, 500);
				cast(p, Ability.TRAP_CAP, CastMode.CHARGED);
				log("fully charged: " + f(Spore.devCrust(p)) + " (must be " + f(AuraConfig.VERDANT_SPORE_CRUST_MAX) + ")");
			});
			then.accept(8, () -> p.setShiftKeyDown(true));
			then.accept(3, () -> p.setShiftKeyDown(false));
			then.accept(3, () -> p.setShiftKeyDown(true));
			then.accept(2, () -> {
				log("sneaked twice: " + f(Spore.devCrust(p)) + ", speed modifier " + p.getAttribute(Attributes.MOVEMENT_SPEED).getModifiers().stream().anyMatch(x -> x.id().getPath().equals("spore_crust"))
						+ " (must be 0.00, false)");
				clean();
				Spore.devInfect(p, mob(4, 0), 2);
				look(4);
				cast(p, Ability.PUFFBALL, CastMode.SNEAK);
				cast(p, Ability.TRAP_CAP, CastMode.CHARGED);
				log("before the change: " + Spore.devState(p) + " (must be ill 1, bounce 1, crusts 1)");
				data.branches.put(AuraType.VERDANT, Branch.VENOMWEAVER);
			});
			then.accept(2, () -> {
				log("another branch: " + Spore.devState(p) + ", crust " + f(Spore.devCrust(p)) + ", well fed " + owns(Ability.WELL_FED) + ", thornless " + owns(Ability.THORNLESS) + " (must be nothing, 0.00)");
				data.branches.put(AuraType.VERDANT, Branch.SPORE);
				clean();
				Spore.devInfect(p, mob(4, 0), 2);
				Spore.logout(p);
				log("logged out: " + Spore.devState(p) + ", stage " + stages() + " (must be nothing, 0)");
				clean();
			});
			players();
			next(5, this::titan);
		}

		/** Two more fake players, in the world this time. */
		void players() {
			ServerPlayer mate = FakePlayerFactory.get(level, new GameProfile(MATE, "SporeMate")), foe = FakePlayerFactory.get(level, new GameProfile(FOE, "SporeFoe"));
			then.accept(2, () -> {
				Allies.TEST_PARTY.add(ID);
				Allies.TEST_PARTY.add(MATE);
				mate.moveTo(home.x + 5, home.y, home.z, 90, 0);
				foe.moveTo(home.x + 5, home.y, home.z + 4, 90, 0);
				for (ServerPlayer o : List.of(mate, foe)) {
					o.setHealth(20);
					level.addFreshEntity(o);
				}
				log("in the world: " + level.players().contains(mate) + " " + level.players().contains(foe) + " (must be true true)");
				log("infect the friend " + Spore.devInfect(p, mate, 2) + ", the stranger " + Spore.devInfect(p, foe, 2) + " (must be false, and false as well: a fake player may not harm players; /auradev sporemove foe does it with you)");
				look(100);
				com.toast.aurapoints.ability.Casts.devHeld(p, 0);
				log("overgrown on the friend " + cast(p, Ability.TRAP_CAP, CastMode.CHARGED) + ": theirs " + f(Spore.devCrust(mate)) + ", yours " + f(Spore.devCrust(p)) + " (must be true: " + f(AuraConfig.VERDANT_SPORE_CRUST_MIN) + ", 0.00)");
				p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, mate.position().add(0, 1, 0));
			});
			then.accept(8, () -> mate.setShiftKeyDown(true));
			then.accept(3, () -> mate.setShiftKeyDown(false));
			then.accept(3, () -> mate.setShiftKeyDown(true));
			then.accept(2, () -> {
				mate.setShiftKeyDown(false);
				log("the friend shook it off: " + f(Spore.devCrust(mate)) + ", again " + cast(p, Ability.TRAP_CAP, CastMode.CHARGED) + " (must be 0.00, false)");
				// the friend eats: Decomposer's mushroom
				mate.setHealth(8);
				mate.getFoodData().setFoodLevel(5);
				Mob m = dummy(p, 8, -4);
				mobs.add(m);
				m.hurt(p.damageSources().playerAttack(p), 10000);
				Vec3 c = Spore.devCaps(p, "feed").isEmpty() ? mate.position() : Spore.devCaps(p, "feed").get(0);
				mate.moveTo(c.x, c.y, c.z);
				foe.moveTo(c.x + 0.3, c.y, c.z);
			});
			then.accept(16, () -> {
				log("the friend ate: health " + f(mate.getHealth()) + ", food " + mate.getFoodData().getFoodLevel() + ", " + Spore.devState(p) + " (must be " + f(8 + AuraConfig.VERDANT_SPORE_DECOMPOSER_HEAL) + ", "
						+ (5 + AuraConfig.VERDANT_SPORE_DECOMPOSER_FOOD) + ", feed 0)");
				for (ServerPlayer o : List.of(mate, foe)) {
					Spore.logout(o);
					level.removePlayerImmediately(o, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
				}
				Allies.TEST_PARTY.clear();
				clean();
			});
		}

		void titan() {
			then.accept(1, () -> {
				mob(3.5, 0);
				mob(3, 2);
				mob(9, 0);
				Ultimates.press(p, server.getTickCount());
				ShroomTitan t = Spore.devTitan(p);
				log("titan: " + Spore.devState(p) + ", health " + (t == null ? "none" : f(t.getHealth())) + " (must be titan true, " + f(AuraConfig.VERDANT_SPORE_ULT_HEALTH) + ")");
			});
			then.accept(ShroomTitan.GROW - 4, () -> log("still growing: " + f(lost(mobs.get(0))) + " (must be 0.00)"));
			then.accept(ShroomTitan.STOMP_HIT + 8, () -> log("one stomp: lost " + f(lost(mobs.get(0))) + " " + f(lost(mobs.get(1))) + " " + f(lost(mobs.get(2))) + ", stages " + stages() + " (must be twice about "
					+ f(AuraAbilities.scaled(mobs.get(0), AuraConfig.VERDANT_SPORE_ULT_DAMAGE)) + ", 0.00; 1 1 0)"));
			then.accept(AuraConfig.VERDANT_SPORE_ULT_STOMP_TICKS, () -> {
				ShroomTitan t = Spore.devTitan(p);
				log("second stomp: stages " + stages() + " (must be 2 2 0)");
				t.hurt(p.damageSources().playerAttack(p), 10);
				float own = t.getHealth();
				t.hurt(level.damageSources().mobAttack(mobs.get(0)), 10);
				log("hit by its rider " + f(own) + ", by a mob " + f(t.getHealth()) + " (must be " + f(AuraConfig.VERDANT_SPORE_ULT_HEALTH) + ", 10 less)");
				t.invulnerableTime = 0;
				t.hurt(level.damageSources().mobAttack(mobs.get(0)), 500);
				log("beaten: down " + t.isDown() + " (must be true)");
			});
			then.accept(3, () -> log("sinking: " + Spore.devState(p) + ", in the world " + titans() + " (must be titan false, 1)"));
			then.accept(ShroomTitan.SINK + 2, () -> {
				log("gone: " + titans() + " (must be 0)");
				clean();
				Ultimates.press(p, server.getTickCount());
			});
			then.accept(ShroomTitan.GROW + AuraConfig.VERDANT_SPORE_ULT_TICKS - 5, () -> log("nearly over: " + Spore.devState(p) + " (must be titan true)"));
			then.accept(ShroomTitan.SINK + 10, () -> {
				log("over: " + Spore.devState(p) + ", in the world " + titans() + " (must be nothing, 0)");
				// no room above
				for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setBlockAndUpdate(floor.offset(x, 5, z), Blocks.STONE.defaultBlockState());
				Ultimates.press(p, server.getTickCount());
				log("under a roof: " + Spore.devState(p) + " (must be nothing)");
				for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setBlockAndUpdate(floor.offset(x, 5, z), Blocks.AIR.defaultBlockState());
			});
			then.accept(2, () -> {
				clean();
				built.forEach(b -> level.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState()));
				state.cooldownsDisabled = before;
				Spore.devPlayer(null);
				state.setDirty();
				forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
				running = false;
				log("done");
			});
		}

		long titans() {
			return level.getEntitiesOfClass(ShroomTitan.class, new net.minecraft.world.phys.AABB(home, home).inflate(40)).size();
		}
	}
}
