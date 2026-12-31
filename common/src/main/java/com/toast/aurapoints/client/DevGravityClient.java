package com.toast.aurapoints.client;

import com.mojang.authlib.GameProfile;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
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
 * aurapoints.gravityonly = some of the scenes: shift,moon
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class DevGravityClient {

	private DevGravityClient() {
	}

	private static final int WAIT = Integer.getInteger("aurapoints.gravitytest", -1);
	private static final String ONLY = System.getProperty("aurapoints.gravityonly", "");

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

	private static long nanos, worst;
	private static int frames;

	private static List<Scene> scenes() {
		return List.of(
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
				}, 10, 16, 30, 45, 60, 70, 80, 84, 89));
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
		if (mc.screen != null) mc.setScreen(null);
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
			mc.options.fov().set(scenes.get(scene).name.startsWith("own") ? 90 : 70);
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
