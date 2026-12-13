package com.toast.aurapoints;

import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.entity.CollisionPlatform;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * DEV ONLY (registered by DevTest): /auradev platform sets up aurapoints:platform cases high over spawn, wait ~3 s,
 * then /auradev platformcheck logs [platformtest] lines with "(must be ...)" and removes everything.
 */
public final class PlatformDevTest {

	private static final Map<String, Entity> E = new HashMap<>();

	private PlatformDevTest() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("platform").executes(ctx -> {
			ServerLevel level = ctx.getSource().getServer().overworld();
			BlockPos spawn = level.getSharedSpawnPos();
			double x = spawn.getX() + 0.5, y = 250, z = spawn.getZ() + 0.5;
			E.values().forEach(Entity::discard);
			E.clear();

			// A: 40 wide, a stand dropped 19.5 off centre (other chunk sections: only the EntityMixin hook finds it) must land on the edge
			CollisionPlatform big = platform(level, "big", x - 19, y - 10, z, 40f, 0.5f);
			stand(level, "bigStand", x + 0.5, y - 8, z);
			// B: lifted by Motion, carries the stand on top
			CollisionPlatform lift = platform(level, "lift", x - 16, y, z, 2f, 0.5f);
			stand(level, "liftStand", x - 16, y + 0.5, z);
			lift.setDeltaMovement(0, 0.3, 0);
			// C: turned 90 degrees, carries a stand 0.75 east to 0.75 south... (yaw +90 = clockwise seen from above)
			CollisionPlatform turn = platform(level, "turn", x - 8, y, z + 10, 3f, 0.5f);
			stand(level, "turnStand", x - 7.25, y + 0.5, z + 10);
			// D: 3 seats with spread 1, a 4th rider must be refused
			CollisionPlatform seats = platform(level, "seats", x + 8, y, z + 10, 3f, 0.5f);
			seats.setSeats(3);
			seats.setSeatSpread(1f);
			int riders = 0;
			for (int i = 0; i < 4; i++) if (stand(level, "seat" + i, x + 8, y + 3, z + 10).startRiding(seats, true)) riders++;
			log("seats: forced riders=" + riders + " (4, the tick drops one)");
			// E: rides a pig: centre on the pig's seat point
			Mob pig = EntityType.PIG.create(level);
			pig.moveTo(x + 16, y, z, 0, 0);
			pig.setNoAi(true);
			pig.setNoGravity(true);
			level.addFreshEntity(pig);
			E.put("pig", pig);
			CollisionPlatform mount = platform(level, "mount", x + 16, y + 3, z, 2f, 0.5f);
			log("mount: rides=" + mount.startRiding(pig, true) + " (must be true)");
			// F: effects
			CollisionPlatform fx = platform(level, "fx", x, y, z + 22, 2f, 0.5f);
			log("effects: invisibility=" + fx.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 2000)) + " (must be true) speed="
					+ fx.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 2000)) + " (must be false)");
			big.setYaw(0);
			return 1;
		})));

		dispatcher.register(Commands.literal("auradev").then(Commands.literal("platformcheck").executes(ctx -> {
			if (E.isEmpty()) return 0;
			CollisionPlatform big = (CollisionPlatform) E.get("big");
			log(String.format("big: stand feet=%.3f top=%.3f (must be equal) bbWidth=%.1f", E.get("bigStand").getY(), big.getBoundingBox().maxY, big.getBbWidth()));
			CollisionPlatform lift = (CollisionPlatform) E.get("lift");
			log(String.format("lift: rose=%.3f stand feet=%.3f top=%.3f (must be equal, rose > 1)", lift.getY() - 250, E.get("liftStand").getY(), lift.getBoundingBox().maxY));
			CollisionPlatform turn = (CollisionPlatform) E.get("turn");
			turn.setYaw(90); // the turn is carried on its next tick: checked in check2 below
			Vec3 seat0 = E.get("seat0").position(), seat1 = E.get("seat1").position();
			CollisionPlatform seats = (CollisionPlatform) E.get("seats");
			log("seats: passengers after ticks=" + seats.getPassengers().size() + " (must be 3)");
			log(String.format("seats: seat0 dist=%.2f seat1 dist=%.2f (must be 1.00) seat y=%.3f (must be %.3f minus the stand's own seat offset)",
					horiz(seat0, seats.position()), horiz(seat1, seats.position()), seat0.y, seats.getY() + 0.25));
			CollisionPlatform mount = (CollisionPlatform) E.get("mount");
			Vec3 want = E.get("pig").getPassengerRidingPosition(mount);
			log(String.format("mount: centre y=%.3f pig seat y=%.3f (must be equal)", mount.getY() + mount.getBbHeight() / 2, want.y));
			CollisionPlatform fx = (CollisionPlatform) E.get("fx");
			log("effects: invisible=" + fx.isInvisible() + " (must be true) collides=" + fx.canBeCollidedWith() + " (must be true)");
			return 1;
		})));

		dispatcher.register(Commands.literal("auradev").then(Commands.literal("platformcheck2").executes(ctx -> {
			if (E.isEmpty()) return 0;
			CollisionPlatform turn = (CollisionPlatform) E.get("turn");
			Entity st = E.get("turnStand");
			log(String.format("turn: stand offset x=%.2f z=%.2f (must be 0.00 / -0.75 or +0.75 rotated) yaw=%.1f", st.getX() - turn.getX(), st.getZ() - turn.getZ(), turn.getYRot()));
			E.values().forEach(Entity::discard);
			E.clear();
			return 1;
		})));
	}

	private static double horiz(Vec3 a, Vec3 b) {
		return Math.sqrt((a.x - b.x) * (a.x - b.x) + (a.z - b.z) * (a.z - b.z));
	}

	private static CollisionPlatform platform(ServerLevel level, String key, double x, double y, double z, float w, float h) {
		CollisionPlatform p = AuraPoints.PLATFORM.get().create(level);
		p.moveTo(x, y, z, 0, 0);
		p.setSize(w, h);
		level.addFreshEntity(p);
		E.put(key, p);
		return p;
	}

	private static ArmorStand stand(ServerLevel level, String key, double x, double y, double z) {
		ArmorStand s = new ArmorStand(level, x, y, z);
		level.addFreshEntity(s);
		E.put(key, s);
		return s;
	}

	private static void log(String s) {
		AuraPoints.LOGGER.info("[platformtest] " + s);
	}
}
