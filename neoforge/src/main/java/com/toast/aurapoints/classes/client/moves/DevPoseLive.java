package com.toast.aurapoints.classes.client.moves;

import com.mojang.authlib.GameProfile;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.moves.Move;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.ClientAuraState;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * DEV ONLY (-Paurapoints.poselive=true): in the running game, which hands are drawn in first person from frame to frame (the game's or the
 * model's) and how high the game's hands are, around casts and class moves; then pictures of other players and of yourself.
 */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class DevPoseLive {
	private DevPoseLive() {
	}

	private static final boolean ON = Boolean.getBoolean("aurapoints.poselive");
	private static int ticks = -1;
	private static boolean hand, model;
	private static String last = "";
	private static final List<RemotePlayer> ACTORS = new ArrayList<>();

	@SubscribeEvent
	public static void onHand(RenderHandEvent event) {
		hand = true;
	}

	@SubscribeEvent
	public static void onBody(RenderLivingEvent.Pre<?, ?> event) {
		if (event.getEntity() == Minecraft.getInstance().player) model = true;
	}

	@SubscribeEvent
	public static void onFrame(RenderFrameEvent.Post event) throws ReflectiveOperationException {
		if (!ON || ticks < 100 || ticks >= 500) return;
		var f = ItemInHandRenderer.class.getDeclaredField("mainHandHeight");
		f.setAccessible(true);
		String now = String.format(Locale.ROOT, "%d game=%b model=%b height=%.3f", ticks, hand, model, f.getFloat(Minecraft.getInstance().gameRenderer.itemInHandRenderer));
		if (!now.equals(last)) AuraPoints.LOGGER.info("[poselive] {}", now);
		last = now;
		hand = model = false;
	}

	private static void cast(int id, int kind, int variant) {
		ClientAuraState.setBendState(id, BendingAnimPacket.GESTURE, kind, variant);
	}

	private static void shot(String name) {
		Minecraft mc = Minecraft.getInstance();
		Screenshot.grab(mc.gameDirectory, "pose_" + name + ".png", mc.getMainRenderTarget(), c -> {
		});
	}

	// ---- -Paurapoints.posefilm=true: one scene after the other, first through the own eyes, then from outside (for other mods next to ours)

	private static final boolean FILM = Boolean.getBoolean("aurapoints.posefilm");
	private static final String[] SCENES = {"parry", "bonk", "bigswing", "bash", "gravity", "fireball", "chidori", "skate", "tome", "swap", "nohands", "cutoff"};
	private static final int SCENE = 64, FIRST = 120;
	private static int film = -1;
	private static String filmLast = "";
	private static java.lang.reflect.Method punchyOn;
	private static boolean punchyAsked;

	private static boolean punchy() {
		try {
			if (!punchyAsked) {
				punchyAsked = true;
				punchyOn = Class.forName("punchy.config.PunchyConfig").getMethod("isModEnabled");
			}
			return punchyOn != null && (boolean) punchyOn.invoke(null);
		} catch (ReflectiveOperationException e) {
			return false;
		}
	}

	@SubscribeEvent
	public static void onFilmFrame(RenderFrameEvent.Post event) throws ReflectiveOperationException {
		if (!FILM || film < FIRST) return;
		int n = (film - FIRST) / SCENE, t = (film - FIRST) % SCENE;
		if (n >= SCENES.length) return;
		var f = ItemInHandRenderer.class.getDeclaredField("mainHandHeight");
		f.setAccessible(true);
		String now = String.format(Locale.ROOT, "%s %d game=%b model=%b punchy=%b height=%.2f", SCENES[n], t, hand, model, punchy(), f.getFloat(Minecraft.getInstance().gameRenderer.itemInHandRenderer));
		if (!now.equals(filmLast)) AuraPoints.LOGGER.info("[posefilm] {}", now);
		filmLast = now;
		hand = model = false;
	}

	private static void hold(AbstractClientPlayer p, net.minecraft.world.item.Item main, net.minecraft.world.item.Item off) {
		p.getInventory().items.set(p.getInventory().selected, new ItemStack(main));
		p.getInventory().offhand.set(0, new ItemStack(off));
	}

	@SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
	public static void onFilm(ClientTickEvent.Post event) throws ReflectiveOperationException {
		Minecraft mc = Minecraft.getInstance();
		if (!FILM || mc.player == null || mc.level == null) return;
		if (mc.screen != null) mc.setScreen(null);
		AbstractClientPlayer p = mc.player;
		int id = p.getId();
		if (++film == 10) {
			mc.options.fov().set(70);
			mc.options.bobView().set(false);
			AuraClientConfig.SHOW_IDLE_ANIMATIONS.set(false);
			AuraClientConfig.ELEMENT_TOME_HELD.set(true);
			mc.getToasts().clear();
		}
		p.setYRot(0);
		p.setXRot(5);
		if (film < FIRST) return;
		int n = (film - FIRST) / SCENE, t = (film - FIRST) % SCENE;
		if (n >= 2 * SCENES.length) {
			if (n == 2 * SCENES.length && t == 0) AuraPoints.LOGGER.info("[posefilm] done");
			return;
		}
		mc.options.setCameraType(n < SCENES.length ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_FRONT);
		String s = SCENES[n % SCENES.length];
		if (t == 0) {
			ClientMoves.me().move = Move.NONE;
			switch (s) {
				case "bonk" -> hold(p, Items.BOWL, Items.AIR);
				case "bash" -> hold(p, Items.DIAMOND_SWORD, Items.SHIELD);
				case "tome" -> DevPoseDump.tome(p);
				case "skate" -> hold(p, Items.AIR, Items.AIR);
				default -> hold(p, Items.DIAMOND_SWORD, Items.AIR);
			}
		}
		if (t == 20) switch (s) {
			case "parry" -> RunnerBody.play(Move.SWORD_PARRY, -1);
			case "bonk" -> RunnerBody.play(Move.BONK, -1);
			case "bigswing" -> RunnerBody.play(Move.BIG_SWING, -1);
			case "bash" -> RunnerBody.play(Move.SHIELD_BASH, -1);
			case "gravity" -> cast(id, BendingAnimPacket.GESTURE_GRAVITY, 0);
			case "fireball", "swap", "cutoff" -> cast(id, BendingAnimPacket.GESTURE_FIREBALL, 0);
			case "chidori" -> cast(id, BendingAnimPacket.GESTURE_CHIDORI, 0);
			default -> {
			}
		}
		if (s.equals("cutoff") && t == 27) cast(id, BendingAnimPacket.GESTURE_CHIDORI, 0);
		if (s.equals("swap") && t == 38) hold(p, Items.GOLDEN_AXE, Items.AIR);
		if (s.equals("skate") && t < 55) DevPoseDump.skate(p, 0);
		if (s.equals("nohands")) {
			// as on the way to the moon: the view hides the hands
			Class<?> g = Class.forName("com.toast.aurapoints.client.GravityMove");
			for (String name : new String[]{"back", "backO"}) setStatic(g, name, t >= 20 && t < 45 ? 1f : 0f);
			setStatic(g, "moon", t >= 20 && t < 45 ? p.position().add(0, 6, 8) : null);
		}
		for (int at : s.equals("swap") ? new int[]{30, 38, 39, 40, 41, 42, 43, 44, 46, 50} : new int[]{18, 22, 24, 27, 30, 33, 37, 42, 47, 55}) {
			if (t == at) shot("film_" + (n < SCENES.length ? "first_" : "third_") + s + "_" + String.format(Locale.ROOT, "%02d", at));
		}
	}

	private static void setStatic(Class<?> in, String field, Object value) throws ReflectiveOperationException {
		var f = in.getDeclaredField(field);
		f.setAccessible(true);
		f.set(null, value);
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (!ON || mc.player == null || mc.level == null) return;
		AbstractClientPlayer p = mc.player;
		int id = p.getId(), t = ++ticks;
		if (t == 10) {
			// (the game's hands go with the HUD: it is only hidden for the pictures)
			AuraClientConfig.SHOW_IDLE_ANIMATIONS.set(false);
			mc.options.fov().set(40);
			mc.options.bobView().set(false);
			AuraClientConfig.ELEMENT_TOME_HELD.set(true);
			p.getInventory().items.set(p.getInventory().selected, new ItemStack(Items.DIAMOND_SWORD));
		}
		p.setYRot(0);
		p.setXRot(5);
		// the game's hands against the model's: a cast, a slam, a held pose let go, a class move
		if (t == 110) cast(id, BendingAnimPacket.GESTURE_FIREBALL, 0);
		if (t == 170) ClientAuraState.setBendState(id, BendingAnimPacket.SLAM, 7, 7);
		if (t == 230) ClientAuraState.setBendState(id, BendingAnimPacket.BOULDER_HOLD);
		if (t == 260) ClientAuraState.setBendState(id, BendingAnimPacket.NONE);
		if (t == 310) p.getInventory().items.set(p.getInventory().selected, ItemStack.EMPTY);
		if (t == 340) RunnerBody.play(Move.JAB, -1);
		if (t == 400) RunnerBody.play(Move.PICKPOCKET, -1);
		// through the own eyes
		if (t == 505) {
			mc.options.hideGui = true;
			mc.options.fov().set(90);
		}
		if (t == 510) p.getInventory().items.set(p.getInventory().selected, new ItemStack(Items.DIAMOND_SWORD));
		if (t == 530) cast(id, BendingAnimPacket.GESTURE_FIREBALL, 0);
		if (t == 538) shot("first_fireball");
		if (t == 580) ClientAuraState.setBendState(id, BendingAnimPacket.CHARGING);
		if (t == 600) shot("first_charging");
		if (t == 601) ClientAuraState.setBendState(id, BendingAnimPacket.NONE);
		if (t == 630) p.getInventory().items.set(p.getInventory().selected, ItemStack.EMPTY);
		if (t == 650) RunnerBody.play(Move.JAB, -1);
		if (t == 652) shot("first_jab");
		if (t == 680) RunnerBody.play(Move.PICKPOCKET, -1);
		if (t == 700) shot("first_pickpocket");
		// yourself from outside
		if (t == 745) mc.options.fov().set(40);
		if (t == 750) mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
		if (t == 760) cast(id, BendingAnimPacket.GESTURE_FIREBALL, 0);
		if (t == 768) shot("self_front_fireball");
		if (t == 800) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		if (t == 810) ClientAuraState.setBendState(id, BendingAnimPacket.BOULDER_HOLD);
		if (t == 830) shot("self_back_boulder");
		if (t == 831) ClientAuraState.setBendState(id, BendingAnimPacket.NONE);
		if (t == 850) mc.options.setCameraType(CameraType.FIRST_PERSON);
		// others: breathing, tome, skating, fireball, slam, boulder, punch, pickpocket, slide; from the front, then from the side
		stage(mc, t - 870, 180, "front");
		stage(mc, t - 1070, 90, "side");
		if (t == 1290) AuraPoints.LOGGER.info("[poselive] done");
	}

	private static void stage(Minecraft mc, int t, float yaw, String name) {
		if (t < 0 || t > 190) return;
		if (t == 0) {
			for (int i = 0; i < 9; i++) {
				RemotePlayer a = new RemotePlayer(mc.level, new GameProfile(new UUID(7, i), ""));
				a.setId(1_800_000_000 + i);
				a.moveTo(mc.player.getX() + (4 - i) * 1.25, mc.player.getY(), mc.player.getZ() + 10.5, yaw, 0);
				a.setOldPosAndRot();
				a.yHeadRot = a.yHeadRotO = a.yBodyRot = a.yBodyRotO = yaw;
				a.setOnGround(true);
				mc.level.addEntity(a);
				ACTORS.add(a);
				if (i == 0) ClientAuraState.setPlayerAura(a.getId(), "fire*5");
				if (i == 1) DevPoseDump.tome(a);
				if (i == 3 || i == 5) a.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
				if (i == 5) ClientAuraState.setBendState(a.getId(), BendingAnimPacket.BOULDER_HOLD);
			}
		}
		for (Entity e : ACTORS) e.setOnGround(true);
		DevPoseDump.skate(ACTORS.get(2), 0);
		if (t == 170) cast(ACTORS.get(3).getId(), BendingAnimPacket.GESTURE_FIREBALL, 0);
		if (t == 171) ClientAuraState.setBendState(ACTORS.get(4).getId(), BendingAnimPacket.SLAM, 7, 7);
		if (t >= 170) {
			DevPoseDump.move(ACTORS.get(6), Move.JAB, 0.2f);
			DevPoseDump.runner(ACTORS.get(7), 3);
			DevPoseDump.runner(ACTORS.get(8), 1);
		}
		if (t == 176) shot("others_" + name);
		if (t == 190) {
			for (RemotePlayer a : ACTORS) mc.level.removeEntity(a.getId(), Entity.RemovalReason.DISCARDED);
			ACTORS.clear();
		}
	}
}
