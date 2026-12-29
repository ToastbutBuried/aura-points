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
 * DEV ONLY (system property aurapoints.spirittest = ticks to wait in the world): every picture of the Spirit aura in turn, from packets made up
 * here, so it needs no server side: a flat world of its own, another player who is not there, some mobs. run/screenshots/spirit_*.png.
 * aurapoints.spiritonly = some of the scenes: leave,punch
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class DevSpiritClient {

	private DevSpiritClient() {
	}

	private static final int WAIT = Integer.getInteger("aurapoints.spirittest", -1);
	private static final String ONLY = System.getProperty("aurapoints.spiritonly", "");

	/** Where the camera stands and what it looks at, from the middle of the stage; null = your own eyes. */
	private record View(double x, double y, double z, double tx, double ty, double tz) {
	}

	/** {@code run} gets the tick of the scene, from 0 on. */
	private record Scene(String name, View view, int length, IntConsumer run, int... shots) {
	}

	private static final View SIDE = new View(0, 1.9, 5.6, 1.2, 0.95, 0), NEAR = new View(0.6, 1.7, 3.4, 0, 1.0, 0), WIDE = new View(-5, 4.5, 11, 3, 1.0, 0), EYES = null;
	private static final Vec3 STAGE = new Vec3(0.5, -60, 0.5);

	private static RemotePlayer other;
	private static int scene = -1, at, waited, asked;
	private static boolean done;

	private static LocalPlayer me() {
		return Minecraft.getInstance().player;
	}

	private static void say(String text, Object... with) {
		SpiritFx.onPacket(other.getId(), String.format(Locale.ROOT, text, with));
	}

	private static void own(String text, Object... with) {
		SpiritFx.onPacket(me().getId(), String.format(Locale.ROOT, text, with));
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

	private static void walk(double dx, double dz) {
		other.setPos(other.position().add(dx, 0, dz));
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

	private static final Class<?> ZOMBIE = net.minecraft.world.entity.monster.Zombie.class, COW = net.minecraft.world.entity.animal.Cow.class;

	private static void gesture(int variant) {
		SpiritFx.gesture(other.getId(), variant);
	}

	/** With the real rules, on the film's own server (needs -Paurapoints.devtest=true): one's own eyes, and from behind from {@code behind} on. */
	private static Scene real(String name, int length, int behind, IntConsumer run, int... shots) {
		return new Scene(name, EYES, length, t -> {
			var o = Minecraft.getInstance().options;
			if (t == 0) {
				put(0, -9, 0);
				eyes(0, 0, 0, 0);
				for (String c : List.of("gamemode survival", "auradev spiritcast clear", "effect give @s minecraft:instant_health 1 5", "auradev spiritset")) command(c);
			}
			if (t == behind) o.setCameraType(CameraType.THIRD_PERSON_BACK);
			run.accept(t);
			if (t == length - 1) {
				o.keyUp.setDown(false);
				command("auradev spiritcast clear");
			}
		}, shots);
	}

	private static void go(boolean on) {
		Minecraft.getInstance().options.keyUp.setDown(on);
	}

	private static void cast(String move) {
		command("auradev spiritcast " + move);
	}

	private static final com.toast.aurapoints.geo.GhostRider[] RIDERS = new com.toast.aurapoints.geo.GhostRider[3];

	private static List<Scene> scenes() {
		return List.of(
				// the entity with its own renderer: looking at you, to the right, away; then all of them turn
				new Scene("rider", WIDE, 60, t -> {
					var level = Minecraft.getInstance().level;
					for (int i = 0; i < 3; i++) {
						if (t == 0) {
							RIDERS[i] = new com.toast.aurapoints.geo.GhostRider(AuraPoints.GHOST_RIDER.get(), level);
							RIDERS[i].setId(-90 - i);
							RIDERS[i].setPos(stage(-4 + 4 * i, 0));
							RIDERS[i].setYRot(-90 * i);
							level.addEntity(RIDERS[i]);
						}
						if (t > 20) RIDERS[i].setYRot(RIDERS[i].getYRot() + 6);
						if (t == 59) level.removeEntity(-90 - i, Entity.RemovalReason.DISCARDED);
					}
				}, 10, 30, 40, 50),
				// the Last Kill of a player: a zombie with their head and gear
				new Scene("killplayer", SIDE, 60, t -> {
					if (t == 0) {
						put(-2, 0, -90);
						command("summon zombie 1.5 -60 0.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[90f,0f],Tags:[\"film\"],ArmorItems:[{},{},{id:\"minecraft:diamond_chestplate\",count:1},{id:\"minecraft:player_head\",count:1}]}");
					}
					if (t == 12) say("kill,77,%d,minecraft:player,200,200,1", mob(ZOMBIE));
					if (t == 40) say("killgone,77");
					if (t == 58) command("kill @e[tag=film]");
				}, 16, 22, 30, 44),
				real("realleave", 110, 200, t -> {
					if (t == 8) cast("leave");
					if (t == 14) go(true);
					if (t == 44) go(false);
					if (t == 46) me().setYRot(180);
					if (t == 80) cast("back");
				}, 7, 12, 30, 45, 60, 78, 82, 84, 88, 100),
				real("realcome", 80, 200, t -> {
					if (t == 8) cast("leave");
					if (t == 14) go(true);
					if (t == 40) {
						go(false);
						me().setYRot(180);
					}
					if (t == 50) cast("come");
				}, 46, 52, 54, 56, 60, 70),
				real("realcast", 60, 200, t -> {
					if (t == 8) cast("cast");
				}, 10, 12, 16, 24, 40),
				real("realpunch", 90, 200, t -> {
					if (t == 8) cast("punch");
				}, 10, 12, 14, 18, 30, 60, 85),
				real("realpossess", 130, 80, t -> {
					if (t == 8) {
						cast("possess");
						command("summon cow ~ ~ ~10 {Silent:1b,NoAI:1b}");
					}
					if (t == 30) go(true);
					// a hit lands: the cow loses health
					if (t >= 40 && t % 12 == 4 && t < 80) net.minecraft.client.KeyMapping.click(Minecraft.getInstance().options.keyAttack.getKey());
					if (t == 20 || t == 95) for (Entity e : Minecraft.getInstance().level.entitiesForRendering())
						if (COW.isInstance(e)) AuraPoints.LOGGER.info("[spiritfilm] cow at {} health {}", t, ((LivingEntity) e).getHealth());
					if (t == 70) go(false);
					if (t == 100) cast("back");
				}, 12, 16, 28, 45, 64, 68, 75, 90, 99, 102, 105, 120),
				real("realkill", 170, 200, t -> {
					if (t == 8) cast("die");
					if (t == 70) cast("kill");
				}, 30, 45, 72, 78, 84, 100, 160),
				real("realseance", 260, 200, t -> {
					if (t == 8) cast("die");
					if (t == 70) cast("seance");
				}, 74, 90, 110, 150, 190, 230),
				real("reallantern", 90, 200, t -> {
					if (t == 8) cast("lantern");
				}, 12, 16, 24, 50, 85),
				real("realbusiness", 120, 200, t -> {
					if (t == 8) cast("business");
					if (t == 70) command("damage @e[type=husk,limit=1] 500 minecraft:player_attack by @s");
				}, 10, 14, 40, 55, 69, 73, 78, 100),
				real("realhunt", 140, 70, t -> {
					if (t == 8) cast("hunt");
					if (t == 30) go(true);
				}, 12, 20, 40, 60, 80, 100, 130),
				new Scene("leave", SIDE, 78, t -> {
					if (t == 0) put(0, 0, -60);
					if (t < 50 && t % 20 == 0) say("out,%s,-60.00,0.00,%d,200", at(stage(0, 0)), 200 - t);
					if (t > 5 && t < 34) walk(0.13, 0.02);
					if (t == 42) say("bodyhit,%s", at(stage(0, 0)));
					if (t == 56) {
						say("in,%s,0", at(stage(0, 0)));
						put(0, 0, -60);
					}
				}, 1, 3, 5, 8, 12, 24, 40, 43, 46, 57, 58, 59, 60, 61, 64),
				new Scene("body", NEAR, 40, t -> {
					if (t == 0) {
						put(0, 0, 20);
						say("out,%s,20.00,0.00,200,200", at(stage(0, 0)));
					}
					if (t == 1) put(3, -8, 20);
					if (t == 20) say("out,%s,20.00,0.00,180,200", at(stage(0, 0)));
				}, 4, 10, 30),
				new Scene("come", SIDE, 50, t -> {
					if (t == 0) {
						put(0, 0, -90);
						say("out,%s,-90.00,0.00,200,200", at(stage(-1, 0)));
					}
					if (t == 1) put(5, 0, 90);
					if (t == 20) say("in,%s,1", at(stage(5, 0)));
				}, 16, 21, 22, 23, 24, 25, 26, 28, 32),
				new Scene("own", EYES, 110, t -> {
					if (t == 0) {
						eyes(0, 0, 0, 0);
						put(0, -9, 0);
						own("out,%s,0.00,0.00,200,200", at(stage(0, 0)));
					}
					if (t % 20 == 0 && t < 100) own("out,%s,0.00,0.00,%d,200", at(stage(0, 0)), 200 - 2 * t);
					if (t == 6) eyes(0, 2.5, 0, 10);
					if (t == 22) eyes(1, 5, 170, 5);
					if (t == 44) eyes(4, 22.5, 170, 2);
					if (t == 60) eyes(4, 22.5, -60, 2);
					if (t == 72) own("bodyhit,%s", at(stage(0, 0)));
					if (t == 74) eyes(0, 9, 180, 0);
					if (t == 90) {
						own("in,%s,0", at(stage(0, 0)));
						eyes(0, 0, 180, 0);
					}
				}, 3, 14, 34, 54, 68, 73, 86, 91, 93, 95, 98, 104),
				new Scene("cast", WIDE, 34, t -> {
					if (t == 0) put(-4, 0, -90);
					if (t == 4) say("cast,%s,1.00,0.00,0.00,40.00,16", at(stage(-4, 0).add(0, 1.2, 0)));
				}, 5, 6, 7, 8, 9, 10, 12, 16),
				new Scene("reveal", EYES, 40, t -> {
					if (t == 0) {
						eyes(0, -6, 0, 0);
						command("fill -3 -60 6 5 -57 6 stone");
						summon("zombie", -1, 9, 180);
						summon("cow", 2, 10, 120);
					}
					if (t == 10) own("cast,%s,0.00,0.00,1.00,40.00,16", at(stage(0, -6).add(0, 1.2, 0)));
					if (t == 14) own("reveal,120,%d,%d", mob(ZOMBIE), mob(COW));
					if (t == 38) command("fill -3 -60 6 5 -57 6 air");
				}, 11, 13, 16, 30),
				new Scene("punch", SIDE, 90, t -> {
					if (t == 0) {
						command("kill @e[tag=film]");
						summon("zombie", 1.4, 0, 90);
						put(-0.2, 0, -90);
					}
					if (t == 20) say("punch,%d,1.00,0.00,0.00,60", mob(ZOMBIE));
				}, 19, 20, 21, 22, 23, 24, 26, 30, 40, 55, 70, 78, 82),
				new Scene("punchcow", SIDE, 60, t -> {
					if (t == 0) {
						command("kill @e[tag=film]");
						summon("cow", 1.6, 0, 60);
					}
					if (t == 20) say("punch,%d,1.00,0.00,0.00,35", mob(COW));
				}, 21, 23, 26, 34, 48, 55),
				new Scene("struck", EYES, 40, t -> {
					if (t == 0) {
						eyes(0, 0, 0, 0);
						put(0, 2.2, 180);
						command("kill @e[tag=film]");
					}
					if (t == 6) say("punch,%d,0.00,0.00,-1.00,25", me().getId());
				}, 7, 9, 14, 24, 34),
				new Scene("possess", SIDE, 80, t -> {
					if (t == 0) {
						put(-1, 0, -90);
						summon("cow", 2.4, 0, 30);
					}
					if (t == 20) {
						say("out,%s,-90.00,0.00,160,160", at(stage(-1, 0)));
						say("possess,%d,160", mob(COW));
					}
					if (t == 40) {
						say("out,%s,-90.00,0.00,140,160", at(stage(-1, 0)));
						say("possess,%d,140", mob(COW));
					}
					if (t == 60) {
						say("possess,%d,0", mob(COW));
						say("in,%s,0", at(stage(-1, 0)));
					}
				}, 21, 23, 25, 28, 36, 50, 61, 63, 66),
				new Scene("possessown", EYES, 70, t -> {
					if (t == 0) {
						eyes(-1, 0, -90, 5);
						put(5, 3, 120);
					}
					if (t == 6 || t == 26 || t == 46) {
						own("out,%s,-90.00,0.00,%d,160", at(stage(-1, 0)), 160 - t);
						own("possess,%d,%d", mob(COW), 160 - t);
					}
					if (t == 24) me().setYRot(90);
					if (t == 44) Minecraft.getInstance().options.setCameraType(CameraType.THIRD_PERSON_BACK);
					if (t == 60) {
						own("possess,%d,0", mob(COW));
						own("in,%s,0", at(stage(-1, 0)));
					}
				}, 5, 7, 9, 20, 36, 54, 62),
				new Scene("haunt", EYES, 170, t -> {
					if (t == 0) {
						command("kill @e[tag=film]");
						eyes(0, 0, 0, 0);
						put(0, -9, 0);
						say("haunt,%d,150,4711", other.getId());
					}
				}, 10, 40, 50, 60, 70, 80, 90, 100, 106, 108, 110, 112, 114, 116, 120, 130, 140, 150, 160),
				new Scene("hauntpose", NEAR, 30, t -> {
					if (t == 0) put(0, 0, 0);
					if (t == 4) gesture(BendingAnimPacket.SPIRIT_HAUNT);
				}, 7, 10, 13, 16),
				new Scene("kill", SIDE, 100, t -> {
					if (t == 0) {
						put(-1.5, 0, -90);
						summon("zombie", 1, 0, 0);
						summon("cow", 4, -1, 40);
					}
					if (t == 18) {
						say("kill,1,%d,minecraft:zombie,160,160,1", mob(ZOMBIE));
						say("kill,2,%d,minecraft:cow,50,50,0", mob(COW));
					}
					if (t == 38 || t == 58) {
						say("kill,1,%d,minecraft:zombie,%d,160,1", mob(ZOMBIE), 178 - t);
						say("kill,2,%d,minecraft:cow,%d,50,0", mob(COW), Math.max(1, 68 - t));
					}
					if (t == 72) {
						say("killgone,1");
						say("killgone,2");
						command("kill @e[tag=film]");
					}
				}, 19, 22, 25, 28, 32, 45, 60, 73, 75, 78, 82),
				new Scene("seance", WIDE, 130, t -> {
					if (t == 0) {
						put(-3, 2, -150);
						say("seance,1,80,%s", at(stage(-1, 1)));
						StringBuilder v = new StringBuilder("trace,1,0,v,Steve_Miller,").append(new UUID(5, 5)).append(",2"), k = new StringBuilder("trace,1,1,k,minecraft:zombie,,2");
						for (int i = 0; i <= 80; i += 2) {
							v.append(String.format(Locale.ROOT, ";%d:%.2f:%.2f:%.2f:%.1f:0.0:%d", i, STAGE.x + Math.min(3, i * 0.05), STAGE.y, STAGE.z - 1, -90f + i, i % 20 == 0 ? 1 : 0));
							k.append(String.format(Locale.ROOT, ";%d:%.2f:%.2f:%.2f:%.1f:0.0:%d", i, STAGE.x + 7 - Math.min(2.6, i * 0.05), STAGE.y, STAGE.z - 1, 90f, i > 50 && i % 16 == 0 ? 1 : 0));
						}
						say("%s", v);
						say("%s", k);
					}
				}, 3, 8, 14, 22, 40, 60, 80, 96, 102, 108, 116),
				new Scene("lantern", new View(-1.5, 1.6, 3.2, 0.3, 0.7, 0), 120, t -> {
					if (t == 0) put(-1, 0, -90);
					if (t % 20 == 4 && t < 60) say("lantern,1,%s,8.00,%d,300", at(stage(0.5, 0)), 304 - t);
					if (t == 50) say("soul,%d,1,100,100", other.getId());
					if (t == 90) {
						say("lanterngone,1,1");
						say("soul,%d,1,0,100", other.getId());
						say("back,%d", other.getId());
					}
				}, 5, 8, 10, 12, 15, 20, 40, 56, 62, 92, 95, 98, 104, 110),
				new Scene("lanternwide", new View(-9, 7, 12, 0, 0, 0), 70, t -> {
					if (t == 0) put(-1, 0, -90);
					if (t % 20 == 2 && t < 40) say("lantern,2,%s,8.00,%d,300", at(stage(0, 0)), 302 - t);
					if (t == 44) say("lanterngone,2,0");
				}, 12, 20, 40, 48, 54, 60),
				new Scene("reach", EYES, 60, t -> {
					if (t == 0) {
						eyes(0, -6, 25, 5);
						put(3, 0, 90);
						say("lantern,3,%s,8.00,300,300", at(stage(0, 0)));
						say("soul,%d,1,100,100", me().getId());
					}
					if (t % 20 == 0 && t < 40) {
						say("lantern,3,%s,8.00,%d,300", at(stage(0, 0)), 300 - t);
						say("soul,%d,1,%d,100", me().getId(), 100 - t);
					}
					if (t == 48) {
						say("lanterngone,3,1");
						say("soul,%d,1,0,100", me().getId());
						say("back,%d", me().getId());
					}
				}, 10, 30, 46, 49, 52, 56),
				new Scene("business", EYES, 60, t -> {
					if (t == 0) {
						eyes(0, -4, 0, 0);
						put(0, 0, 180);
					}
					if (t % 20 == 2 && t < 50) {
						own("soul,%d,2,%d,120", me().getId(), 122 - t);
						own("soul,%d,2,%d,120", other.getId(), 122 - t);
					}
					if (t == 50) {
						own("soul,%d,2,0,120", me().getId());
						own("soul,%d,2,0,120", other.getId());
						own("back,%d", other.getId());
					}
				}, 8, 30, 52, 55),
				new Scene("hunt", new View(4, 3.2, 13, 8, 1.2, 0), 120, t -> {
					if (t == 0) put(-2, 0, -90);
					if (t % 20 == 2 && t < 90) say("hunt,%d,160,-90.00", 162 - t);
					if (t > 14 && t < 34) walk(0.3, 0);
					else if (t >= 34 && t < 90) {
						double a = (t - 34) * 0.06;
						walk(Math.cos(a) * 0.45, -Math.sin(a) * 0.45);
						other.setYRot((float) (-90 - Math.toDegrees(a)));
						other.yHeadRot = other.getYRot();
					}
					if (t == 30) SpiritHunt.trample(other.getId());
					if (t == 92) say("hunt,0,160,-90.00");
				}, 3, 6, 10, 16, 22, 26, 31, 38, 46, 56, 70, 94, 98, 102, 108),
				new Scene("huntown", EYES, 90, t -> {
					if (t == 0) {
						eyes(-4, 0, -90, 0);
						put(6, 6, 90);
					}
					if (t % 20 == 2 && t < 60) own("hunt,%d,160,-90.00", 162 - t);
					if (t > 12 && t < 66) me().setPos(me().position().add(0.42, 0, 0));
					if (t == 40) me().setXRot(35);
					if (t == 48) {
						me().setXRot(0);
						me().setYRot(-10);
					}
					if (t == 56) Minecraft.getInstance().options.setCameraType(CameraType.THIRD_PERSON_BACK);
					if (t == 72) own("hunt,0,160,-90.00");
				}, 5, 10, 20, 24, 28, 34, 44, 54, 62, 70, 76, 84),
				new Scene("huntpose", new View(1.4, 1.9, 4.4, 0, 1.4, 0), 60, t -> {
					if (t == 0) put(0, 0, -90);
					if (t % 20 == 2) say("hunt,%d,160,-90.00", 162 - t);
					if (t == 58) say("hunt,0,160,-90.00");
				}, 12, 30, 50),
				new Scene("thrown", SIDE, 34, t -> {
					if (t == 0) put(2, 0, 90);
					if (t == 6) say("thrown,%s,%d,minecraft:oak_log", at(stage(-3, 1).add(0, 0.6, 0)), other.getId());
					if (t == 16) say("thrown,%s,%d,minecraft:iron_shovel", at(stage(0, -4).add(0, 0.6, 0)), other.getId());
				}, 7, 9, 11, 13, 14, 19, 23),
				new Scene("stumble", EYES, 34, t -> {
					if (t == 0) {
						eyes(0, 0, 0, 0);
						own("stumble,20");
					}
				}, 3, 8, 14),
				pose("poseleave", BendingAnimPacket.SPIRIT_LEAVE, 1, 2, 4, 6, 8, 11), pose("poseback", BendingAnimPacket.SPIRIT_BACK, 1, 2, 4, 6, 9), pose("posecome", BendingAnimPacket.SPIRIT_COME, 1, 2, 4, 6, 8, 11),
				pose("posecast", BendingAnimPacket.SPIRIT_CAST, 1, 2, 3, 4, 6, 8, 12), pose("posepunch", BendingAnimPacket.SPIRIT_PUNCH, 1, 2, 3, 5, 7, 10), pose("posepossess", BendingAnimPacket.SPIRIT_POSSESS, 1, 3, 5, 8),
				pose("poseraise", BendingAnimPacket.SPIRIT_RAISE, 2, 4, 6, 8, 10, 13, 17), pose("poseseance", BendingAnimPacket.SPIRIT_SEANCE, 3, 6, 12, 16, 19, 23), pose("poselantern", BendingAnimPacket.SPIRIT_LANTERN, 2, 4, 5, 6, 8, 12),
				new Scene("handpunch", EYES, 24, t -> {
					if (t == 0) {
						eyes(0, 0, 0, 0);
						put(0, -9, 0);
					}
					if (t == 2) SpiritFx.gesture(me().getId(), BendingAnimPacket.SPIRIT_PUNCH);
				}, 3, 4, 5, 7, 10),
				new Scene("handraise", EYES, 30, t -> {
					if (t == 2) SpiritFx.gesture(me().getId(), BendingAnimPacket.SPIRIT_RAISE);
				}, 5, 8, 12, 16),
				new Scene("handlantern", EYES, 30, t -> {
					if (t == 2) SpiritFx.gesture(me().getId(), BendingAnimPacket.SPIRIT_LANTERN);
				}, 4, 6, 8, 12));
	}

	/** A cast of the other one from in front, a little to the side. */
	private static Scene pose(String name, int variant, int... shots) {
		int[] later = new int[shots.length];
		for (int i = 0; i < shots.length; i++) later[i] = shots[i] + 2;
		return new Scene(name, NEAR, 34, t -> {
			if (t == 0) put(0, 0, 25);
			if (t == 2) gesture(variant);
		}, later);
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
		mc.createWorldOpenFlows().createFreshLevel("spirit_film_" + System.currentTimeMillis() / 1000, new LevelSettings("spirit_film", GameType.CREATIVE, false, Difficulty.NORMAL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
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
				AuraPoints.LOGGER.info("[spiritfilm] done");
				return;
			}
			at = 0;
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			// the ones with the real rules as wide as people play
			mc.options.fov().set(scenes.get(scene).name.startsWith("real") ? 110 : 70);
			mc.options.hideGui = scenes.get(scene).view != null && !scenes.get(scene).name.equals("seance");
			// nothing is left of the one before
			SpiritFx.clear();
			AuraPoints.LOGGER.info("[spiritfilm] {}", scenes.get(scene).name);
			// your own body is out of the picture
			if (scenes.get(scene).view != null) eyes(-30, -30, 0, 0);
		}
		Scene s = scenes.get(scene);
		s.run.accept(at);
		for (int shot : s.shots) if (at == shot) Screenshot.grab(mc.gameDirectory, String.format(Locale.ROOT, "spirit_%s_%03d.png", s.name, at), mc.getMainRenderTarget(), m -> {
		});
	}
}
