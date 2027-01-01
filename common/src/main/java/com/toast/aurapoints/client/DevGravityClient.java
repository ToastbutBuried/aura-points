package com.toast.aurapoints.client;

import com.mojang.authlib.GameProfile;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.IntConsumer;

/**
 * DEV ONLY (system property aurapoints.gravitytest = ticks to wait in the world): every picture of the Gravity aura in turn, from packets made up
 * here, so it needs no server side: a flat world of its own, another player who is not there, some mobs. run/screenshots/gravity_*.png.
 * aurapoints.gravityonly = some of the scenes: shift,moon. aurapoints.gravityrate = ticks a second
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class DevGravityClient {

	private DevGravityClient() {
	}

	private static final int WAIT = Integer.getInteger("aurapoints.gravitytest", -1);
	private static final String ONLY = System.getProperty("aurapoints.gravityonly", "");
	/** Ticks a second, for a machine that draws slowly (shader packs without a graphics card); 0 = as always. */
	private static final int RATE = Integer.getInteger("aurapoints.gravityrate", 0);

	/** Where the camera stands and what it looks at, from the middle of the stage; null = your own eyes. */
	private record View(double x, double y, double z, double tx, double ty, double tz) {
	}

	/** {@code run} gets the tick of the scene, from 0 on. */
	private record Scene(String name, View view, int length, IntConsumer run, int... shots) {
	}

	private static final View SIDE = new View(0, 1.9, 5.6, 1.2, 0.95, 0), NEAR = new View(0.6, 1.7, 3.8, 0, 1.0, 0), WIDE = new View(-5, 4.5, 11, 3, 1.5, 0), HIGH = new View(3, 6, 13, 3, 4, 0), FAR = new View(-6, 7, 26, 0, 12, 0), EYES = null;
	private static final Vec3 STAGE = new Vec3(0.5, -60, 0.5);

	private static RemotePlayer other;
	private static int scene = -1, at, waited, asked;
	private static boolean done;

	private static LocalPlayer me() {
		return Minecraft.getInstance().player;
	}

	private static void say(String text, Object... with) {
		GravityFx.onPacket(other.getId(), String.format(Locale.ROOT, text, with));
	}

	private static void own(String text, Object... with) {
		GravityFx.onPacket(me().getId(), String.format(Locale.ROOT, text, with));
	}

	private static String at(Vec3 v) {
		return String.format(Locale.ROOT, "%.2f,%.2f,%.2f", v.x, v.y, v.z);
	}

	private static Vec3 stage(double x, double z) {
		return STAGE.add(x, 0, z);
	}

	private static void command(String c) {
		me().connection.sendCommand(c);
	}

	/** The other player stands here and looks there. */
	private static void put(double x, double z, float yaw) {
		Vec3 v = stage(x, z);
		other.setPos(v);
		other.setYRot(yaw);
		other.setXRot(0);
		other.yHeadRot = other.yBodyRot = yaw;
		other.setOldPosAndRot();
		other.yHeadRotO = other.yBodyRotO = yaw;
	}

	private static void eyes(double x, double z, float yaw, float pitch) {
		Vec3 v = stage(x, z);
		me().setPos(v);
		me().setYRot(yaw);
		me().setXRot(pitch);
		me().setOldPosAndRot();
		me().setDeltaMovement(Vec3.ZERO);
	}

	private static int mob(Class<?> what) {
		LivingEntity best = null;
		for (Entity e : Minecraft.getInstance().level.entitiesForRendering())
			if (what.isInstance(e) && e instanceof LivingEntity l && l.isAlive() && (best == null || l.distanceToSqr(STAGE) < best.distanceToSqr(STAGE))) best = l;
		return best == null ? -1 : best.getId();
	}

	private static void summon(String type, double x, double z, float yaw) {
		command(String.format(Locale.ROOT, "summon %s %.2f -60 %.2f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[%.1ff,0f],Tags:[\"film\"],ArmorItems:[{},{},{},{id:\"minecraft:leather_helmet\",count:1}]}", type, STAGE.x + x, STAGE.z + z, yaw));
	}

	private static final Class<?> ZOMBIE = net.minecraft.world.entity.monster.Zombie.class;

	private static void gesture(int variant) {
		com.toast.aurapoints.network.ClientAuraState.setBendState(other.getId(), BendingAnimPacket.GESTURE, BendingAnimPacket.GESTURE_GRAVITY, variant);
	}

	private static void film(String name, String text, Object... with) {
		AuraPoints.LOGGER.info("[gravityfilm] {} {}: {}", name, at, String.format(Locale.ROOT, text, with));
	}

	private static void where(String name) {
		Vec3 p = me().position(), v = me().getDeltaMovement();
		film(name, "at %.2f %.2f %.2f speed %.2f %.2f %.2f", p.x - STAGE.x, p.y - STAGE.y, p.z - STAGE.z, v.x, v.y, v.z);
	}

	/** The steering keys, held. */
	private static void keys(boolean ahead, boolean right) {
		var o = Minecraft.getInstance().options;
		o.keyUp.setDown(ahead);
		o.keyRight.setDown(right);
	}

	private static void moon(boolean mine, Vec3 v, int left) {
		String s = String.format(Locale.ROOT, "moon,%s,6,%d,160", at(v), left);
		if (mine) own("%s", s);
		else say("%s", s);
	}

	private static void tap(int key, boolean down) {
		com.toast.aurapoints.network.ClientKeyHandler.KEYS[key].setDown(down);
	}

	private static void cast(String move) {
		command("auradev gravitycast " + move);
	}

	/** With the real rules, on the film's own server (needs -Paurapoints.devtest=true): one's own eyes, and from behind from {@code behind} on. */
	private static Scene real(String name, int length, int behind, IntConsumer run, int... shots) {
		return new Scene(name, EYES, length, t -> {
			var o = Minecraft.getInstance().options;
			if (t == 0) {
				put(0, -30, 0);
				for (String c : List.of("gamerule sendCommandFeedback false", "gamemode survival", "kill @e[type=!player]", "fill -14 -60 -14 14 -50 44 air", "gamerule doImmediateRespawn true", "gamerule fallDamage true", "effect give @s minecraft:instant_health 1 5", "auradev gravityset")) command(c);
				command(String.format(Locale.ROOT, "tp @s %.2f %.2f %.2f 0 0", STAGE.x, STAGE.y, STAGE.z));
			}
			if (t == behind) o.setCameraType(CameraType.THIRD_PERSON_BACK);
			run.accept(t);
			if (t == length - 1) {
				keys(false, false);
				o.keyJump.setDown(false);
			}
		}, shots);
	}

	/** A cast through one's own eyes at FOV 110, in a window of this size and GUI scale (854x480 at 2 lays out like 1440p at 6): is the view free? */
	private static Scene view(String name, String move, int w, int h, int gui, int... shots) {
		// Re-entry has to be over before the next scene, or the next cast only drops it
		int length = move.equals("reentry") ? 190 : 70;
		return real(name, length, name.endsWith("back") ? 2 : 400, t -> {
			var mc = Minecraft.getInstance();
			if (t == 1) for (int i = 0; i < 3; i++) command(String.format(Locale.ROOT, "summon husk %.1f -60 %.1f {Silent:1b,NoAI:1b}", 1.5 - i, 9.5 + 4 * i));
			if (t == 2) {
				mc.options.fov().set(110);
				window(w, h, gui);
			}
			if (t == 12) cast(move);
			if (t == length - 1) window(854, 480, 2);
		}, shots);
	}

	private static void window(int w, int h, int gui) {
		var mc = Minecraft.getInstance();
		mc.getWindow().setWindowed(w, h);
		mc.options.guiScale().set(gui);
		mc.resizeDisplay();
	}

	private static void look(float yaw, float pitch) {
		me().setYRot(yaw);
		me().setXRot(pitch);
	}

	private static void health(String name) {
		StringBuilder all = new StringBuilder();
		for (Entity e : Minecraft.getInstance().level.entitiesForRendering())
			if (e instanceof LivingEntity l && !(e instanceof net.minecraft.world.entity.player.Player)) all.append(String.format(Locale.ROOT, " %.0f@%.1f/%.1f/%.1f", l.getHealth(), e.getX() - STAGE.x, e.getY() - STAGE.y, e.getZ() - STAGE.z));
		film(name, "you %.1f, they%s", me().getHealth(), all);
	}

	private static long nanos, worst;
	private static int frames;

	/** The moon of the swing being measured, its ticks (game time) on and off the screen, and where you were a tick ago. */
	private static Vec3 round;
	private static double seen, part, whole, lastFrame;
	private static Vec3 was;
	private static int inBlock;
	private static final StringBuilder steps = new StringBuilder();
	/** About the moon's radius in the picture. */
	private static final double DISC = 1.1;

	private static final int GO = 10;

	/** Your own swing from {@code far} blocks away, looking {@code yaw} and {@code pitch} past the moon: how far a tick, how long it is on the screen. */
	private static Scene swing(String name, double far, int fov, float yaw, float pitch) {
		return swing(name, far, fov, yaw, pitch, false, false);
	}

	private static Scene swing(String name, double far, int fov, float yaw, float pitch, boolean calm, boolean wall) {
		int ticks = swingTicks(far, yaw, pitch);
		int[] shots = new int[ticks + 4];
		for (int i = 0; i < shots.length; i++) shots[i] = GO - 1 + i;
		return new Scene(name, EYES, GO + ticks + 14, t -> {
			LocalPlayer me = me();
			if (t < GO) {
				eyes(0, 0, yaw, pitch);
				me.setPos(stage(0, 0).add(0, 12, 0));
				me.setOldPosAndRot();
			}
			Vec3 m = stage(0, far).add(0, 12 + me.getBbHeight() * 0.5, 0);
			if (t == 0) {
				Minecraft.getInstance().options.fov().set(fov);
				put(0, -30, 0);
				moon(true, m, 160);
				was = null;
				steps.setLength(0);
				AuraClientConfig.REDUCED_MOTION.set(calm);
				if (wall) command(String.format(Locale.ROOT, "fill -12 -60 %1$d 12 -38 %1$d stone", -2));
			}
			if (t == GO) {
				round = m;
				seen = part = whole = inBlock = 0;
				lastFrame = -1;
				was = me.position();
				own("flyby,%s,%d", at(m), ticks);
			} else if (was != null) {
				if (t <= GO + ticks + 2) steps.append(String.format(Locale.ROOT, " %.1f", me.position().distanceTo(was)));
				was = me.position();
			}
			if (t == GO + ticks) {
				round = null;
				film(name, "on the screen: middle %.0f%%, any of it %.0f%% of %d ticks", 100 * seen / whole, 100 * part / whole, ticks);
			}
			if (t == GO + ticks + 4) film(name, "blocks a tick:%s, pictures from inside a block or the moon: %d", steps, inBlock);
			if (t == GO + ticks + 13) {
				AuraClientConfig.REDUCED_MOTION.set(false);
				if (wall) command("fill -12 -60 -2 12 -38 -2 air");
			}
		}, shots);
	}

	private static int swingTicks(double far, float yaw, float pitch) {
		return new com.toast.aurapoints.ability.GravitySwing(new Vec3(0, 0, far), Vec3.ZERO, Vec3.directionFromRotation(pitch, yaw)).ticks();
	}

	/** Every picture of a measured swing counts for the game time since the one before. */
	@SubscribeEvent
	public static void onFrame(RenderLevelStageEvent event) {
		if (round == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
		double now = at + event.getPartialTick().getGameTimeDeltaPartialTick(false), by = lastFrame < 0 ? 0 : Math.max(0, now - lastFrame);
		lastFrame = now;
		var cam = event.getCamera();
		Vec3 to = round.subtract(cam.getPosition());
		double ahead = to.dot(new Vec3(cam.getLookVector())), up = to.dot(new Vec3(cam.getUpVector())), left = to.dot(new Vec3(cam.getLeftVector())), side = Math.hypot(up, left);
		if (to.length() < DISC || !Minecraft.getInstance().level.getBlockState(net.minecraft.core.BlockPos.containing(cam.getPosition())).isAir()) inBlock++;
		// how wide the picture is towards the moon
		double wide = 1 / event.getProjectionMatrix().m00(), high = 1 / event.getProjectionMatrix().m11();
		double edge = side < 1.0e-6 ? 1 : Math.atan(Math.min(wide * side / Math.max(1.0e-6, Math.abs(left)), high * side / Math.max(1.0e-6, Math.abs(up)))), off = Math.atan2(side, ahead);
		whole += by;
		if (off < edge) seen += by;
		if (off - Math.asin(Math.min(1, DISC / to.length())) < edge) part += by;
	}

	private static List<Scene> scenes() {
		return List.of(
				swing("swing4", 4, 110, 20, -15), swing("swing12", 12, 110, 20, -15), swing("swing24", 24, 110, 20, -15),
				swing("swing4n", 4, 70, 20, -15), swing("swing12n", 12, 70, 20, -15), swing("swing24n", 24, 70, 20, -15),
				swing("swing12side", 12, 110, 60, -10), swing("swing12siden", 12, 70, 60, -10),
				swing("swing12calm", 12, 110, 20, -15, true, false), swing("swing12calmn", 12, 70, 20, -15, true, false), swing("swing4wall", 4, 110, 20, -15, false, true),
				new Scene("shift", WIDE, 46, t -> {
					if (t == 0) put(-6, 0, -90);
					if (t == 6) gesture(BendingAnimPacket.GRAVITY_SHIFT);
					if (t >= 8 && t < 24) {
						if ((t - 8) % 20 == 0) say("shift,%d,50,1,0.12,0", 50 - (t - 8));
						double v = com.toast.aurapoints.ability.Gravity.shiftSpeed(t - 8) * 0.6;
						other.setPos(other.position().add(v, v * 0.12, 0));
					}
					if (t == 24) say("stop,10");
				}, 7, 9, 11, 13, 16, 20, 24, 26, 30),
				new Scene("shiftup", HIGH, 40, t -> {
					if (t == 0) put(2, 0, 0);
					if (t == 6) say("shift,50,50,0,1,0");
					if (t >= 6 && t < 26) other.setPos(other.position().add(0, 0.35, 0));
					if (t == 26) say("slam,1,%s", at(other.position().add(0, 1.8, 0)));
				}, 8, 12, 18, 24, 27, 30),
				// your own: over the grass, against a wall, stopped by the key
				new Scene("ownshift", EYES, 70, t -> {
					if (t == 0) {
						command("fill -6 -60 34 8 -50 34 stone");
						eyes(0, 0, 0, 0);
						put(0, -9, 0);
					}
					if (t == 8) own("shift,50,50,0,0,1");
					if (t == 28) own("shift,30,50,0,0,1");
					if (t >= 8 && t < 44 && t % 3 == 0) where("ownshift");
					if (t == 50) own("shift,0,50,0,0,1");
				}, 7, 10, 14, 20, 26, 40, 60),
				new Scene("ownstop", EYES, 60, t -> {
					if (t == 0) eyes(0, 0, 0, -50);
					if (t == 8) own("shift,50,50,0,0.77,0.64");
					if (t == 20) own("stop,10");
					if (t >= 18 && t < 40 && t % 2 == 0) where("ownstop");
				}, 12, 19, 22, 28),
				new Scene("ownshiftback", EYES, 50, t -> {
					var o = Minecraft.getInstance().options;
					if (t == 0) {
						eyes(0, 0, 0, -30);
						o.setCameraType(CameraType.THIRD_PERSON_BACK);
					}
					if (t == 8) own("shift,50,50,0,0.5,0.87");
					if (t == 24) own("stop,10");
				}, 10, 14, 20, 26),
				new Scene("anchor", SIDE, 70, t -> {
					if (t == 0) {
						put(-1, 0, -60);
						other.setPos(stage(-1, 0).add(0, 0, 0));
					}
					if (t == 4) gesture(BendingAnimPacket.GRAVITY_ANCHOR);
					if (t == 6 || t == 26) say("anchor,%d,80,%s", 86 - t, at(other.position()));
					if (t == 30) {
						other.hurtTime = other.hurtDuration = 10;
					}
					if (t == 50) say("anchor,0,80,%s", at(other.position()));
				}, 8, 11, 16, 24, 32, 36, 51, 54),
				new Scene("anchorair", new View(0, 4.4, 6.5, 0, 3.6, 0), 60, t -> {
					if (t == 0) put(0, 0, -30);
					if (t < 50) other.setPos(stage(0, 0).add(0, 3.6, 0));
					if (t == 6 || t == 26) say("anchor,%d,80,%s", 86 - t, at(other.position()));
					if (t == 30) other.hurtTime = other.hurtDuration = 10;
					if (t == 48) say("anchor,0,80,%s", at(other.position()));
				}, 8, 11, 16, 24, 32, 35, 50, 53),
				new Scene("ownanchor", EYES, 60, t -> {
					if (t == 0) {
						eyes(0, 0, 0, 40);
						me().setDeltaMovement(0, 0.4, 0);
					}
					if (t == 6) own("anchor,40,40,%s", at(me().position()));
					keys(t > 10 && t < 40, false);
					if (t % 8 == 0) where("ownanchor");
				}, 10, 20, 30, 50),
				new Scene("walk", EYES, 130, t -> {
					var o = Minecraft.getInstance().options;
					if (t == 0) {
						eyes(0, 0, 0, 10);
						own("walk,3,240");
					}
					if (t == 50) o.setCameraType(CameraType.THIRD_PERSON_BACK);
					keys(t > 4 && t < 110, false);
					o.keyJump.setDown(t == 6 || t == 7 || t == 70 || t == 71);
					if (t == 9) own("walk,2,231");
					if (t == 72) own("walk,0,170");
					if (t % 4 == 0) where("walk");
					if (t == 56) own("land,%s,3", at(me().position()));
					if (t == 129) own("walk,0,0");
				}, 12, 24, 40, 56, 58, 60, 76, 90, 110),
				new Scene("wrong", WIDE, 60, t -> {
					if (t == 0) {
						put(-4, 0, -90);
						summon("zombie", 0, 0, 90);
					}
					if (t == 12) {
						gesture(BendingAnimPacket.GRAVITY_WRONG);
						say("grab,%d", mob(ZOMBIE));
					}
					if (t == 18) say("wrong,%d,24,0.8,0.6,0", mob(ZOMBIE));
					if (t >= 18 && t < 34) command(String.format(Locale.ROOT, "tp @e[tag=film] %.2f %.2f %.2f", STAGE.x + (t - 17) * 0.45, STAGE.y + (t - 17) * 0.33, STAGE.z));
					if (t == 35) say("crash,%d,%s,9", mob(ZOMBIE), at(stage(7.5, 0).add(0, 6, 0)));
				}, 14, 17, 19, 22, 26, 32, 36, 38, 42),
				new Scene("catch", SIDE, 90, t -> {
					if (t == 0) {
						command("kill @e[tag=film]");
						put(-1, 0, -90);
					}
					if (t == 4) gesture(BendingAnimPacket.GRAVITY_CATCH);
					if (t == 6 || t == 26) say("catch,%d,60", 66 - t);
					if (t == 14) say("caught,1,minecraft:arrow");
					if (t == 18) say("caught,3,minecraft:arrow;minecraft:arrow;minecraft:small_fireball");
					if (t == 26) say("caught,7,minecraft:arrow;minecraft:arrow;minecraft:small_fireball;minecraft:trident;minecraft:snowball;minecraft:arrow;minecraft:arrow");
					if (t == 50) say("catch,0,60");
					if (t == 70) {
						gesture(BendingAnimPacket.GRAVITY_RETURN);
						say("caught,0,");
					}
				}, 7, 9, 12, 15, 20, 32, 44, 51, 53, 64),
				new Scene("owncatch", EYES, 70, t -> {
					if (t == 0) {
						eyes(0, 0, 0, 0);
						put(0, 8, 180);
					}
					if (t == 6 || t == 26) own("catch,%d,60", 66 - t);
					if (t == 14) own("caught,1,minecraft:arrow");
					if (t == 26) {
						own("caught,7,minecraft:arrow;minecraft:arrow;minecraft:small_fireball;minecraft:trident;minecraft:snowball;minecraft:arrow;minecraft:arrow");
						own("inertia,34");
					}
					if (t == 46) own("catch,0,60");
				}, 8, 12, 16, 34, 50),
				new Scene("return", new View(-7, 6, 14, 0, 5, 0), 50, t -> {
					if (t == 0) {
						put(-5, 0, -90);
						summon("zombie", 0, 0, 90);
						say("caught,7,minecraft:arrow;minecraft:arrow;minecraft:small_fireball;minecraft:trident;minecraft:snowball;minecraft:arrow;minecraft:arrow");
					}
					if (t == 6) {
						gesture(BendingAnimPacket.GRAVITY_RETURN);
						say("return,%s,7,14", at(stage(0, 0).add(0, 12, 0)));
					}
				}, 7, 9, 12, 15, 17, 19, 21, 24, 28, 32),
				new Scene("moon", new View(-7, 5.5, 12, 0, 4.2, 0), 100, t -> {
					Vec3 m = stage(0, 0).add(0, 4.5, 0);
					if (t == 0) {
						command("kill @e[tag=film]");
						put(-5, 2, -110);
					}
					if (t == 2) gesture(BendingAnimPacket.GRAVITY_MOON);
					if (t >= 4 && t < 80 && (t - 4) % 20 == 0) moon(false, m, 160 - (t - 4));
					if (t == 40) {
						summon("zombie", 2, 0, 90);
						say("pull,1");
					}
					if (t == 60) say("flyby,%s,12", at(m));
					if (t >= 60 && t < 76) {
						double a = (t - 60) / 12.0 * Math.PI * 2 + Math.PI;
						other.setPos(m.add(Math.cos(a) * 3.3, -0.9, Math.sin(a) * 3.3));
					}
					if (t == 82) say("moonend,%s", at(m));
				}, 6, 9, 12, 16, 30, 42, 44, 61, 64, 67, 70, 73, 83, 86, 90),
				new Scene("moonnear", new View(-2.5, 4.6, 3.4, 0, 4.4, 0), 40, t -> {
					if (t == 0) moon(false, stage(0, 0).add(0, 4.5, 0), 100);
				}, 14, 24, 34),
				new Scene("ownflyby", EYES, 80, t -> {
					Vec3 m = stage(0, 9).add(0, 5, 0);
					if (t == 0) {
						eyes(0, 0, 0, -20);
						put(0, -9, 0);
						moon(true, m, 160);
					}
					if (t == 20) own("flyby,%s,12", at(m));
					if (t >= 20 && t < 40) where("ownflyby");
					if (t == 60) own("moonend,%s", at(m));
				}, 18, 22, 24, 26, 28, 30, 32, 34, 40),
				new Scene("roll", new View(4, 3.2, 8, 5, 1.2, 0), 86, t -> {
					if (t == 0) {
						command("kill @e[tag=film]");
						put(-5, 0, -90);
						command("fill 4 -61 -4 7 -61 5 sand");
						command("fill 8 -61 -4 11 -61 5 stone_bricks");
						nanos = worst = frames = 0;
					}
					if (t == 1) gesture(BendingAnimPacket.GRAVITY_ROLL);
					double x = -3 + 0.36 * (t - 6);
					if (t >= 6 && t < 60 && t % 2 == 0) say("roll,7,%s,1,0,%.2f,%d", at(stage(x, 0)), 1 + 1.2 * (t - 6) / 54, 60 - t);
					if (t == 60) say("rollend,7,%s,2.2", at(stage(x, 0)));
					if (t > 40 && t < 60) {
						nanos += GravityRoll.nanos;
						worst = Math.max(worst, GravityRoll.nanos);
						frames++;
					}
					if (t == 59) film("roll", "%.3f ms a frame, worst %.3f, %d faces, %d fps", nanos / 1.0e6 / Math.max(1, frames), worst / 1.0e6, GravityRoll.faces, Minecraft.getInstance().getFps());
				}, 8, 12, 20, 28, 36, 44, 52, 58, 61, 64, 68, 74, 80, 85),
				new Scene("reentry", FAR, 150, t -> {
					Vec3 s = stage(0, 0);
					if (t == 0) {
						put(-3, 0, -90);
						summon("zombie", 2, 1, 90);
					}
					if (t == 4) {
						GravityFx.clear();
						say("up,%s,10", at(stage(-3, 0)));
					}
					if (t == 14) put(-3, -9, 0);
					if (t == 40) say("fall,%s,32,6", at(s));
					if (t == 72) say("impact,%s,6", at(s));
				}, 6, 9, 12, 44, 50, 52, 53, 54, 56, 58, 60, 63, 66, 69, 71, 73, 75, 78, 84, 100),
				new Scene("meteor", new View(-10, 3, 16, 0, 7, 0), 60, t -> {
					Vec3 s = stage(0, 0);
					if (t == 4) say("fall,%s,32,6", at(s));
					if (t == 36) say("impact,%s,6", at(s));
				}, 20, 24, 28, 30, 32, 34, 35, 36, 37, 38, 40, 44),
				new Scene("ownreentry", EYES, 170, t -> {
					if (t == 0) {
						eyes(0, 0, 0, 0);
						put(3, 6, 180);
						summon("zombie", -2, 5, 90);
						summon("cow", 4, 9, 90);
					}
					if (t == 4) {
						own("up,%s,10", at(stage(0, 0)));
						own("range,24");
					}
					if (t >= 14 && t < 90 && t % 20 == 14) own("aim,%s,%d", at(me().position()), 134 - t);
					keys(t > 24 && t < 36, t > 40 && t < 48);
					if (t == 90) own("fall,%s,32,6", at(stage(0, 7)));
					if (t == 122) own("impact,%s,6", at(stage(0, 7)));
					if (t == 124) own("over");
					if (t % 20 == 0) where("ownreentry");
				}, 6, 9, 14, 24, 36, 50, 80, 94, 101, 103, 105, 110, 116, 120, 122, 123, 125, 128, 134, 150),
				// under a roof of rock, 5 high
				new Scene("cave", EYES, 90, t -> {
					if (t == 0) {
						command("kill @e[tag=film]");
						command("fill -14 -55 -14 14 -52 20 stone");
						command("fill 3 -60 3 4 -56 4 stone");
						eyes(0, 0, 0, 0);
						put(0, 7, 180);
					}
					if (t == 6) {
						own("up,%s,10", at(stage(0, 0)));
						own("range,24");
					}
					if (t >= 16 && t < 50 && t % 20 == 16) own("aim,%s,%d", at(stage(0, 0)), 130 - t);
					keys(t > 18 && t < 34, false);
					if (t == 50) own("fall,%s,32,6", at(stage(0, 7)));
					if (t == 82) own("over");
				}, 10, 16, 30, 45, 60, 70, 80, 84, 89),
				// from here on with the real rules
				real("realshift", 90, 30, t -> {
					if (t == 4) look(0, -35);
					if (t == 12 || t == 13) tap(0, t == 12);
					if (t == 26 || t == 27) tap(0, t == 26);
					if (t == 50 || t == 51) tap(0, t == 50);
					if (t > 10 && t % 3 == 0) where("realshift");
				}, 16, 22, 28, 34, 54, 60, 66, 80),
				real("realwall", 80, 200, t -> {
					if (t == 1) command("fill -6 -60 34 8 -50 34 stone");
					if (t == 12) cast("shift");
					if (t > 10 && t % 4 == 0) where("realwall");
				}, 20, 30, 50),
				real("realslam", 60, 200, t -> {
					if (t == 1) command("summon husk 0.5 -60 14.5 {Silent:1b,Rotation:[180f,0f]}");
					if (t == 12) cast("shift");
					if (t > 10 && t % 3 == 0) health("realslam");
				}, 18, 22, 24, 26, 30),
				real("realanchor", 110, 24, t -> {
					if (t == 4) look(0, -80);
					if (t == 12) cast("shift");
					if (t == 20) cast("anchor");
					if (t == 40) command("damage @s 1");
					keys(t > 24 && t < 90, false);
					if (t > 10 && t % 6 == 0) where("realanchor");
				}, 18, 23, 30, 41, 44, 60, 104),
				real("realwalk", 200, 60, t -> {
					if (t == 1) command("summon husk 2.5 -60 9.5 {Silent:1b,NoAI:1b}");
					if (t == 12) cast("walk");
					keys(t > 16 && t < 60, false);
					Minecraft.getInstance().options.keyJump.setDown(t % 60 == 20 || t % 60 == 21);
					if (t > 10 && t % 5 == 0) where("realwalk");
					if (t % 40 == 0) health("realwalk");
				}, 14, 26, 36, 52, 58, 60, 62, 90, 110),
				real("realwrong", 80, 200, t -> {
					if (t == 1) {
						command("summon husk 0.5 -60 8.5 {Silent:1b}");
						command("fill 9 -60 0 9 -52 20 stone");
					}
					if (t == 12) cast("wrong");
					if (t >= 14 && t < 18) me().setYRot(me().getYRot() - 9);
					if (t > 10 && t % 3 == 0) health("realwrong");
				}, 11, 14, 17, 20, 23, 26, 29, 32, 36),
				real("realcatch", 150, 70, t -> {
					if (t == 1) command("summon husk 0.5 -60 14.5 {Silent:1b,NoAI:1b}");
					if (t == 12) cast("catch");
					if (t > 16 && t < 40 && t % 4 == 0) command("summon arrow " + (0.1 + t % 3 * 0.4) + " -58.4 12.5 {Motion:[0.0,0.0,-1.6]}");
					if (t == 90) Minecraft.getInstance().options.setCameraType(CameraType.FIRST_PERSON);
					if (t == 100) cast("return");
					if (t % 10 == 0) health("realcatch");
				}, 16, 22, 28, 34, 44, 76, 84, 102, 108, 114, 118, 122, 128),
				real("realmoon", 220, 200, t -> {
					if (t == 1) for (int i = 0; i < 3; i++) command(String.format(Locale.ROOT, "summon husk %.1f -60 %.1f {Silent:1b}", 2.5 - 2 * i, 11.5 + i));
					if (t == 4) look(0, -12);
					if (t == 12) cast("moon");
					if (t > 40 && t < 60 && t % 6 == 0) command("summon arrow 6.5 -57 9.5 {Motion:[-1.2,0.1,0.0]}");
					if (t == 90) cast("flyby");
					if (t > 88 && t < 112) where("realmoon");
					if (t % 15 == 0) health("realmoon");
				}, 20, 30, 40, 50, 60, 75, 92, 95, 98, 101, 104, 110, 130, 172, 176),
				real("realroll", 100, 200, t -> {
					if (t == 1) for (int i = 0; i < 3; i++) command(String.format(Locale.ROOT, "summon husk %.1f -60 %.1f {Silent:1b,NoAI:1b}", 1.5 - i, 9.5 + 4 * i));
					if (t == 12) cast("roll");
					if (t % 8 == 0) health("realroll");
				}, 14, 18, 24, 30, 36, 44, 52, 56, 60, 70, 80),
				real("realreentry", 220, 200, t -> {
					var o = Minecraft.getInstance().options;
					if (t == 1) for (int i = 0; i < 3; i++) command(String.format(Locale.ROOT, "summon husk %.1f -60 %.1f {Silent:1b,NoAI:1b}", 3.5 - 2 * i, 15.5 + i));
					if (t == 12) cast("reentry");
					keys(t > 30 && t < 55, false);
					// the mouse: hard to the right, then down
					if (t > 40 && t < 58) me().turn(400, 0);
					if (t > 58 && t < 68) me().turn(0, 300);
					o.keyAttack.setDown(t == 80 || t == 81);
					if (t % 4 == 0 && t < 80 && GravityReentry.pose(1) != null) film("realreentry", "look yaw %.1f pitch %.1f", GravityReentry.pose(1)[3], GravityReentry.pose(1)[4]);
					if (t % 10 == 0) {
						where("realreentry");
						health("realreentry");
					}
				}, 14, 18, 24, 40, 60, 78, 90, 96, 100, 104, 108, 112, 114, 116, 118, 122, 130),
				view("viewroll", "roll", 854, 480, 2, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 26, 28, 30, 34),
				view("viewrollback", "roll", 854, 480, 2, 14, 16, 18, 20, 22, 24, 26, 30),
				view("viewmoon", "moon", 854, 480, 2, 14, 15, 16, 17, 18, 19, 20, 21, 22, 24, 26, 28, 30, 32, 36),
				view("viewup", "reentry", 854, 480, 2, 14, 16, 18, 20, 22, 24, 26, 28, 32, 36, 40, 44, 50, 54),
				view("viewupsmall", "reentry", 640, 480, 2, 18, 22, 24, 28, 40),
				view("viewupbig", "reentry", 1280, 720, 1, 18, 22, 24, 28, 40),
				real("realcard", 90, 200, t -> {
					if (t == 2) command("aura setaura @s gravity");
					if (t == 12) command("aura switch");
					if (t == 85) Minecraft.getInstance().setScreen(null);
				}, 40, 60, 80),
				// the camera is back however it ends
				real("realdeath", 90, 200, t -> {
					if (t == 12) cast("reentry");
					if (t == 40) command("kill @s");
					if (t % 6 == 0) film("realdeath", "camera away %s, hands hidden %s, health %.0f", GravityReentry.pose(1) != null, GravityReentry.noHands(), me().getHealth());
				}, 38, 44, 60),
				real("realnether", 120, 200, t -> {
					if (t == 12) cast("reentry");
					if (t == 40) command("execute in minecraft:the_nether run tp @s 0 100 0");
					if (t % 6 == 0) film("realnether", "camera away %s, hands hidden %s, in %s", GravityReentry.pose(1) != null, GravityReentry.noHands(), Minecraft.getInstance().level.dimension().location());
					if (t == 90) command("execute in minecraft:overworld run tp @s 0.5 -60 0.5");
				}, 38, 60, 110));
	}

	private static List<Scene> scenes;

	/** mixin/CameraMixin: where the film looks from; null = the game's own camera. */
	public static double[] pose() {
		if (WAIT < 0 || done || scene < 0 || scenes == null || scene >= scenes.size() || scenes.get(scene).view == null) return null;
		View v = scenes.get(scene).view;
		Vec3 from = STAGE.add(v.x, v.y, v.z), way = STAGE.add(v.tx, v.ty, v.tz).subtract(from);
		return new double[]{from.x, from.y, from.z, Math.toDegrees(Math.atan2(-way.x, way.z)), -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance()))};
	}

	/** A flat world, made new for the film. */
	private static void world(Minecraft mc) {
		mc.createWorldOpenFlows().createFreshLevel("gravity_film_" + System.currentTimeMillis() / 1000, new LevelSettings("gravity_film", GameType.CREATIVE, false, Difficulty.NORMAL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
				new WorldOptions(1, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		if (WAIT < 0 || done) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			if (mc.screen instanceof TitleScreen && ++asked == 40) world(mc);
			return;
		}
		if (mc.player == null || mc.isPaused()) return;
		if (++waited < WAIT) {
			if (waited == 5) for (String c : List.of("gamerule sendCommandFeedback false", "gamerule doMobLoot false", "time set 5000", "weather clear", "gamerule doDaylightCycle false", "gamerule doMobSpawning false", "gamerule doWeatherCycle false",
					"tp @s 0.5 -60 0.5 0 0", "item replace entity @s weapon.mainhand with iron_sword")) command(c);
			return;
		}
		if (scenes == null) {
			scenes = scenes();
			mc.setScreen(null);
			mc.options.fov().set(70);
			other = new RemotePlayer(mc.level, new GameProfile(new UUID(7, 7), "Film"));
			other.setId(-77);
			other.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
			other.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
			put(0, 0, 0);
			mc.level.addEntity(other);
		}
		if (scene < 0 && RATE > 0) command("tick rate " + RATE);
		if (mc.screen != null && (scene < 0 || !scenes.get(scene).name.equals("realcard"))) mc.setScreen(null);
		if (scene < 0 || ++at >= scenes.get(scene).length) {
			do scene++;
			while (scene < scenes.size() && !ONLY.isEmpty() && !("," + ONLY + ",").contains("," + scenes.get(scene).name + ","));
			if (scene >= scenes.size()) {
				done = true;
				AuraPoints.LOGGER.info("[gravityfilm] done");
				return;
			}
			at = 0;
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			// your own eyes as wide as people play
			mc.options.fov().set(scenes.get(scene).view == null ? 90 : 70);
			mc.options.hideGui = scenes.get(scene).view != null;
			// nothing is left of the one before
			GravityFx.clear();
			AuraPoints.LOGGER.info("[gravityfilm] {}", scenes.get(scene).name);
			// your own body is out of the picture
			if (scenes.get(scene).view != null) eyes(-30, -30, 0, 0);
		}
		Scene s = scenes.get(scene);
		s.run.accept(at);
		for (int shot : s.shots) if (at == shot) Screenshot.grab(mc.gameDirectory, String.format(Locale.ROOT, "gravity_%s_%03d.png", s.name, at), mc.getMainRenderTarget(), m -> {
		});
	}
}
