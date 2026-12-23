package com.toast.aurapoints;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.ability.CastMode;
import com.toast.aurapoints.ability.Sand;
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
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * DEV ONLY (aurapoints.devtest): /auradev sand - every Sand move of a fake player on husks, both branches, the first chain, and
 * that nothing stays behind. Logs [sandtest] lines with "(must be X)". /auradev sandset [dune|glass]: the aura for whoever runs it.
 * /auradev sandcast CAST: one move at a husk in front of you, for the client playtest.
 */
final class SandDevTest {

	private SandDevTest() {
	}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4))
				.then(Commands.literal("sand").executes(ctx -> {
					run(ctx.getSource().getServer());
					return 1;
				}))
				.then(Commands.literal("sandset").executes(ctx -> set(ctx.getSource().getPlayerOrException(), null))
						.then(Commands.argument("branch", StringArgumentType.word()).executes(ctx ->
								set(ctx.getSource().getPlayerOrException(), Branch.valueOf(StringArgumentType.getString(ctx, "branch").toUpperCase(Locale.ROOT))))))
				.then(Commands.literal("sandcast").then(Commands.argument("cast", StringArgumentType.word()).executes(ctx ->
						cast(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "cast"))))));
	}

	private static void log(String s) {
		AuraPoints.LOGGER.info("[sandtest] {}", s);
	}

	private static AuraPlayerData kit(ServerPlayer p, Branch branch) {
		AuraPlayerData d = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		d.aura = AuraType.SAND;
		d.awakened.add(AuraType.SAND);
		d.mastery.put(AuraType.SAND, 5);
		d.owned.addAll(AuraType.SAND.keySlots());
		if (branch == null) d.branches.remove(AuraType.SAND);
		else d.branches.put(AuraType.SAND, branch);
		return d;
	}

	private static int set(ServerPlayer p, Branch branch) {
		AuraPlayerData d = kit(p, branch);
		AuraState.get(p.getServer()).cooldownsDisabled = true;
		NetworkHandler.syncAura(p, d);
		NetworkHandler.syncOwned(p, d);
		return 1;
	}

	private static Mob husk(ServerLevel level, Vec3 at, float yaw) {
		Mob e = EntityType.HUSK.create(level);
		e.moveTo(at.x, at.y, at.z, yaw, 0);
		e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
		e.getAttribute(Attributes.ARMOR).setBaseValue(0);
		e.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(0);
		e.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0001);
		e.setHealth(200);
		e.setSilent(true);
		level.addFreshEntity(e);
		return e;
	}

	private static float lost(Mob e) {
		return Math.round((200 - e.getHealth()) * 100) / 100f;
	}

	private static float r(double v) {
		return Math.round(v * 100) / 100f;
	}

	/** One move at a husk in front of the player: slip, burrow, devil, blast, quicksand, spear, wall, tomb, dune, shatter, storm. */
	private static int cast(ServerPlayer p, String cast) {
		MinecraftServer server = p.getServer();
		Sand.forget(p);
		float yaw = p.getYRot() * (float) (Math.PI / 180);
		Vec3 fwd = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
		Mob v = husk(p.serverLevel(), p.position().add(fwd.scale(cast.equals("devil") ? 2 : cast.equals("flight") ? 18 : 5)), p.getYRot() + 180);
		Object[] what = switch (cast) {
			case "slip" -> new Object[]{Ability.SAND_SLIP, CastMode.TAP};
			case "burrow" -> new Object[]{Ability.SAND_SLIP, CastMode.SNEAK};
			case "devil" -> new Object[]{Ability.SAND_SLIP, CastMode.CHARGED};
			case "blast" -> new Object[]{Ability.SAND_BLAST, CastMode.TAP};
			case "spear", "flight" -> new Object[]{Ability.SAND_BLAST, CastMode.CHARGED};
			case "wall" -> new Object[]{Ability.SAND_WALL, CastMode.TAP};
			case "tomb", "shatter" -> new Object[]{Ability.SAND_WALL, CastMode.SNEAK};
			case "dune" -> new Object[]{Ability.SAND_WALL, CastMode.CHARGED};
			default -> null;
		};
		AuraFx.later(server, 5, () -> {
			if (cast.equals("storm")) Ultimates.press(p, server.getTickCount());
			else if (cast.equals("quicksand")) Sand.devPit(p, v.position());
			else log(cast + " fired " + AuraAbilities.tryActivate(p, (Ability) what[0], server.getTickCount(), (CastMode) what[1]) + " (must be true)");
		});
		if (cast.equals("shatter")) AuraFx.later(server, 45, () -> AuraAbilities.tryActivate(p, Ability.SAND_BLAST, server.getTickCount(), CastMode.CHARGED));
		AuraFx.later(server, 200, v::discard);
		return 1;
	}

	private static void run(MinecraftServer server) {
		ServerLevel level = server.overworld();
		int cx = 4000, cz = 4000, y = 200;
		for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) level.setChunkForced((cx >> 4) + x, (cz >> 4) + z, true);
		for (int x = -20; x <= 20; x++) for (int z = -6; z <= 24; z++) level.setBlockAndUpdate(new BlockPos(cx + x, y - 1, cz + z), Blocks.STONE.defaultBlockState());
		ServerPlayer p = com.toast.aurapoints.shim.Platform.get().fakePlayer(level, new com.mojang.authlib.GameProfile(UUID.fromString("5d1e3c1a-0000-4000-8000-00000000da7e"), "SandTest"));
		ServerPlayer other = com.toast.aurapoints.shim.Platform.get().fakePlayer(level, new com.mojang.authlib.GameProfile(UUID.fromString("5d1e3c1a-0000-4000-8000-00000000da7f"), "SandOther"));
		for (ServerPlayer q : List.of(p, other)) q.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
		Vec3 home = new Vec3(cx + 0.5, y, cz + 0.5);
		p.moveTo(home.x, home.y, home.z, 0, 0);
		AuraPlayerData d = kit(p, null);
		AuraState state = AuraState.get(server);
		boolean was = state.cooldownsDisabled;
		state.cooldownsDisabled = true;
		Sand.devPlayer(p);
		float mob = AuraAbilities.vsMob(EntityType.HUSK.create(level), 1);
		// Desert Born: this spot is dry and no desert unless the test world says so
		int t = 40; // the chunks have to wake up first

		// Blast: damage, push, blind
		later(server, t, () -> {
			Mob v = husk(level, home.add(0, 0, 4), 180), behind = husk(level, home.add(0, 0, -3), 0);
			fire(p, Ability.SAND_BLAST, CastMode.TAP);
			log("blast damage " + lost(v) + " (must be " + r(AuraConfig.SAND_BLAST_DAMAGE * mob) + "), behind " + lost(behind) + " (must be 0.0), blinded " + Sand.isBlinded(v) + " (must be true)");
			v.setTarget(p);
			log("a blinded mob's target: " + v.getTarget() + " (must be null)");
			later(server, 15, () -> {
				log("blast pushed it " + r(v.getZ() - home.z - 4) + " (must be 2 to 5)");
				v.discard();
				behind.discard();
			});
		});
		// Slip and Burrow: nothing hurts sand
		t += 30;
		later(server, t, () -> {
			Mob v = husk(level, home.add(0, 0, 1.5), 180);
			fire(p, Ability.SAND_SLIP, CastMode.TAP);
			log("slipping: a hit of 5 leaves " + Sand.onIncoming(p, p.damageSources().mobAttack(v), 5, false) + " (must be -1.0), its own blow " + Sand.onIncoming(v, p.damageSources().playerAttack(p), 5, false)
					+ " (must be -1.0), its own ability " + Sand.onIncoming(v, p.damageSources().playerAttack(p), 5, true) + " (must be 5.0), the void " + Sand.onIncoming(p, p.damageSources().fellOutOfWorld(), 5, false) + " (must be 5.0)");
			later(server, AuraConfig.SAND_SLIP_TICKS + 2, () -> {
				log("after the slip: " + Sand.onIncoming(p, p.damageSources().mobAttack(v), 5, false) + " (must be 5.0), " + Sand.devState(p) + ", invisible " + p.isInvisible() + " (must be false)");
				p.moveTo(home.x, home.y, home.z, 0, 0);
				p.setOnGround(true);
				fire(p, Ability.SAND_SLIP, CastMode.SNEAK);
				later(server, 10, () -> {
					log("burrowed: " + Sand.devState(p) + " (must be BURROW), a hit leaves " + Sand.onIncoming(p, p.damageSources().mobAttack(v), 5, false) + " (must be -1.0), speed x"
							+ r(p.getAttributeValue(Attributes.MOVEMENT_SPEED) / 0.1) + " (must be " + r(1 + AuraConfig.SAND_BURROW_SPEED) + ")");
					log("came up " + Sand.surfaced(p) + " (must be true): damage " + lost(v) + " (must be " + r(AuraConfig.SAND_BURROW_DAMAGE * mob) + "), speed x" + r(p.getAttributeValue(Attributes.MOVEMENT_SPEED) / 0.1) + " (must be 1.0)");
					v.discard();
				});
			});
		});
		// Dust Devil
		t += 50;
		later(server, t, () -> {
			Mob v = husk(level, home.add(0, 0, 1.5), 180);
			p.moveTo(home.x, home.y, home.z, 0, 0);
			fire(p, Ability.SAND_SLIP, CastMode.CHARGED);
			log("dust devil: damage " + lost(v) + " (must be " + r(AuraConfig.SAND_DEVIL_DAMAGE * mob) + "), it goes up " + r(v.getDeltaMovement().y) + " (must be over 0.5), you go up");
			later(server, 5, () -> {
				log("rising at " + r(p.getDeltaMovement().y) + " (must be " + r(AuraConfig.SAND_DEVIL_RISE) + ")");
				Sand.forget(p);
				p.setDeltaMovement(Vec3.ZERO);
				p.moveTo(home.x, home.y, home.z, 0, 0);
				v.discard();
			});
		});
		// Quicksand: a mob, and a player who struggles, stands, then walks out calmly
		t += 30;
		later(server, t, () -> {
			Mob v = husk(level, home.add(0, 0, 8), 180);
			v.setOnGround(true);
			other.moveTo(home.x + 1, home.y, home.z + 8, 0, 0);
			other.setOnGround(true);
			if (!level.players().contains(other)) level.addFreshEntity(other);
			p.setXRot(12);
			log("quicksand fired " + AuraAbilities.tryActivate(p, Ability.SAND_BLAST, server.getTickCount(), CastMode.SNEAK) + " (must be true)");
			Sand.devPit(p, home.add(0, 0, 8));
			p.setXRot(0);
			later(server, 20, () -> {
				double before = Sand.devSunk(other);
				log("in the pit: husk " + r(Sand.devSunk(v)) + ", player " + r(before) + " (must be over 0, the husk deeper), jump " + r(other.getAttributeValue(Attributes.JUMP_STRENGTH)) + " (must be 0.0)");
				for (int i = 0; i < 6; i++) Sand.keys(other, i % 2 == 0 ? 1 : 2);
				double deep = Sand.devSunk(other);
				log("struggled: " + r(deep) + " (must be " + r(before + 5 * AuraConfig.SAND_QUICK_STRUGGLE) + "), speed x" + r(other.getAttributeValue(Attributes.MOVEMENT_SPEED) / 0.1) + " (never 0)");
				// calm: small steps, no new key
				for (int i = 1; i <= 30; i++) later(server, i, () -> other.setPos(other.getX() + 0.01, other.getY(), other.getZ()));
				later(server, 31, () -> log("walked calmly: " + r(Sand.devSunk(other)) + " (must be under " + r(deep) + ")"));
				later(server, 33, () -> {
					other.setPos(home.x + 15, home.y, home.z + 8);
					later(server, 6, () -> {
						log("out of it: " + Sand.devSunk(other) + " (must be -1.0), speed x" + r(other.getAttributeValue(Attributes.MOVEMENT_SPEED) / 0.1) + " (must be 1.0)");
						Sand.forget(p);
						v.discard();
						other.discard();
					});
				});
			});
		});
		// Spear alone, then on a Tomb with and without the chain
		t += 80;
		later(server, t, () -> spear(server, level, p, home, "spear", false, AuraConfig.SAND_SPEAR_DAMAGE * mob));
		t += 25;
		later(server, t, () -> spear(server, level, p, home, "spear on a Tomb, chained", true, AuraConfig.SAND_SPEAR_DAMAGE * mob * 1.5));
		// Tomb: half damage, held, then let go
		t += 40;
		later(server, t, () -> {
			Mob v = husk(level, home.add(0, 0, 6), 180);
			fire(p, Ability.SAND_WALL, CastMode.SNEAK);
			log("entombed " + Sand.entombed(v) + " (must be true)");
			later(server, 15, () -> {
				v.hurt(p.damageSources().generic(), 10);
				log("a hit of 10 in the Tomb: " + lost(v) + " (must be " + r(10 * AuraConfig.SAND_TOMB_DAMAGE_TAKEN) + "), its own blow " + Sand.onIncoming(p, p.damageSources().mobAttack(v), 5, false) + " (must be -1.0)");
			});
			later(server, AuraConfig.SAND_TOMB_TICKS + 5, () -> {
				log("the Tomb let go " + !Sand.entombed(v) + " (must be true)");
				v.discard();
			});
		});
		// Wall: arrows, hits, bodies
		t += AuraConfig.SAND_TOMB_TICKS + 20;
		later(server, t, () -> {
			fire(p, Ability.SAND_WALL, CastMode.TAP);
			Arrow a = new Arrow(level, home.x, home.y + 1.4, home.z + 8, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), null);
			a.setDeltaMovement(0, 0.05, -1.5);
			level.addFreshEntity(a);
			later(server, 8, () -> {
				log("the arrow is gone " + a.isRemoved() + " (must be true), " + Sand.devState(p) + "(must be under " + AuraConfig.SAND_WALL_WIDTH * AuraConfig.SAND_WALL_HEIGHT + " blocks)");
				Interaction box = level.getEntitiesOfClass(Interaction.class, new AABB(home, home).inflate(5)).get(0);
				for (int i = 0; i < AuraConfig.SAND_WALL_HITS; i++) Sand.onHitbox(null, box);
				later(server, 3, () -> log("beaten down: " + Sand.devState(p) + " (must have no wall)"));
			});
		});
		// Dune Wave
		t += 25;
		later(server, t, () -> {
			Mob v = husk(level, home.add(1, 0, 4), 180);
			fire(p, Ability.SAND_WALL, CastMode.CHARGED);
			later(server, 40, () -> {
				log("dune: damage " + lost(v) + " (must be " + r(AuraConfig.SAND_DUNE_DAMAGE * mob) + "), carried " + r(v.getZ() - home.z - 4) + " blocks (must be over 6), " + Sand.devState(p));
				v.discard();
			});
		});
		// branches
		t += 50;
		later(server, t, () -> {
			d.branches.put(AuraType.SAND, Branch.GLASS);
			Mob near = husk(level, home.add(2, 0, 6), 180);
			spear(server, level, p, home, "Glass spear", false, AuraConfig.SAND_SPEAR_DAMAGE * mob * AuraConfig.SAND_BRANCH_GLASS_SPEAR);
			later(server, 15, () -> {
				log("splinters: " + lost(near) + " (must be " + r(AuraConfig.SAND_SPEAR_DAMAGE * mob * AuraConfig.SAND_BRANCH_GLASS_SPEAR * AuraConfig.SAND_BRANCH_GLASS_SPLINTERS) + ")");
				near.discard();
				log("Glass Crumble: 10 leaves " + Sand.crumble(p, d, p.damageSources().generic(), 10) + " (must be " + r(10 * (1 - AuraConfig.SAND_BRANCH_GLASS_CRUMBLE)) + ")");
				Sand.forget(p);
				d.branches.put(AuraType.SAND, Branch.DUNE);
				Mob v = husk(level, home.add(0, 0, 4), 180);
				fire(p, Ability.SAND_BLAST, CastMode.TAP);
				log("Dune blast: " + lost(v) + " (must be " + r(AuraConfig.SAND_BLAST_DAMAGE * mob * AuraConfig.SAND_BRANCH_DUNE_DAMAGE) + ")");
				v.discard();
				d.branches.remove(AuraType.SAND);
				log("Crumble: 10 leaves " + Sand.crumble(p, d, p.damageSources().generic(), 10) + " (must be " + r(10 * (1 - AuraConfig.SAND_CRUMBLE_REDUCTION)) + "), the next 10 leaves "
						+ Sand.crumble(p, d, p.damageSources().generic(), 10) + " (must be 10.0), a light hit " + Sand.crumble(p, d, p.damageSources().generic(), 3) + " (must be 3.0)");
			});
		});
		// the storm
		t += 40;
		later(server, t, () -> {
			Mob v = husk(level, home.add(0, 0, 5), 180);
			Ultimates.press(p, server.getTickCount());
			later(server, 60, () -> {
				log("storm: " + Sand.devState(p) + ", damage after 3 s " + lost(v) + " (must be " + r(3 * AuraConfig.SAND_STORM_DAMAGE * mob) + ")");
				later(server, AuraConfig.SAND_STORM_TICKS - 50, () -> {
					v.discard();
					log("all over: " + Sand.devState(p) + " (must be spears=0 tombs=0 sinking=0), invisible " + p.isInvisible() + " (must be false)");
					int left = 0;
					for (Display x : level.getEntitiesOfClass(Display.class, new AABB(home, home).inflate(40))) left++;
					log("displays left " + left + " (must be 0), hitboxes " + level.getEntitiesOfClass(Interaction.class, new AABB(home, home).inflate(40)).size() + " (must be 0)");
					Sand.forget(p);
					Sand.devPlayer(null);
					state.cooldownsDisabled = was;
					p.discard();
					for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) level.setChunkForced((cx >> 4) + x, (cz >> 4) + z, false);
					log("done");
				});
			});
		});
	}

	private static void later(MinecraftServer server, int ticks, Runnable what) {
		AuraFx.later(server, ticks, what);
	}

	private static void fire(ServerPlayer p, Ability a, CastMode m) {
		log(a + " " + m + " fired " + AuraAbilities.tryActivate(p, a, p.getServer().getTickCount(), m) + " (must be true)");
	}

	private static void spear(MinecraftServer server, ServerLevel level, ServerPlayer p, Vec3 home, String name, boolean tomb, double damage) {
		Mob v = husk(level, home.add(0, 0, 6), 180);
		if (tomb) fire(p, Ability.SAND_WALL, CastMode.SNEAK);
		later(server, tomb ? 12 : 1, () -> fire(p, Ability.SAND_BLAST, CastMode.CHARGED));
		later(server, tomb ? 24 : 12, () -> {
			log(name + ": " + lost(v) + " (must be " + r(damage) + "), entombed " + Sand.entombed(v) + " (must be false)");
			v.discard();
		});
	}
}
