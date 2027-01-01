package com.toast.aurapoints.classes.client.moves;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.moves.Move;
import com.toast.aurapoints.client.BendingAnimation;
import com.toast.aurapoints.client.Gestures;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.ClientAuraState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * DEV ONLY (-Paurapoints.posedump=FILE): draws made-up players in every pose we have through the real player renderer and writes down where
 * every model part and every corner (body, held items, armor, cape, elytra) ends up. Two builds with the same numbers look the same.
 * Nothing in here knows which animation library is in use, except {@link #pass} and {@link #poseTick}, which find it by name.
 */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class DevPoseDump {
	private DevPoseDump() {
	}

	private static final String FILE = System.getProperty("aurapoints.posedump", "");
	private static int ticks;

	/** Somebody with a cape, whatever their account says. */
	private static final class Actor extends RemotePlayer {
		private final boolean slim;

		Actor(net.minecraft.client.multiplayer.ClientLevel level, int n, boolean slim) {
			super(level, new GameProfile(new UUID(7, n), "pose" + n));
			this.slim = slim;
		}

		@Override
		public PlayerSkin getSkin() {
			ResourceLocation t = ResourceLocation.withDefaultNamespace(slim ? "textures/entity/player/slim/alex.png" : "textures/entity/player/wide/steve.png");
			return new PlayerSkin(t, null, ResourceLocation.withDefaultNamespace("textures/entity/elytra.png"), null, slim ? PlayerSkin.Model.SLIM : PlayerSkin.Model.WIDE, true);
		}

		@Override
		public boolean isModelPartShown(PlayerModelPart part) {
			return true;
		}
	}

	private interface Prep {
		void on(AbstractClientPlayer p);
	}

	private record Look(String name, boolean slim, boolean left, int gear, Pose pose, float walk) {
	}

	/** gear: 0 = empty hands, cape; 1 = sword, shield, diamond armor, cape; 2 = elytra, trident. */
	private static final Look[] LOOKS = {new Look("wide", false, false, 1, Pose.STANDING, 0), new Look("slim_walk", true, false, 0, Pose.STANDING, 0.7f),
			new Look("left", false, true, 1, Pose.STANDING, 0.3f), new Look("sneak", false, false, 1, Pose.CROUCHING, 0.3f), new Look("elytra_sneak", true, false, 2, Pose.CROUCHING, 0),
			new Look("elytra", false, false, 2, Pose.STANDING, 0.5f), new Look("swim", false, false, 0, Pose.SWIMMING, 0.8f)};

	private static int made;
	private static PrintWriter out;

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (FILE.isEmpty() || mc.player == null || mc.level == null || ++ticks != 100) return;
		try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of(FILE)))) {
			out = w;
			AuraClientConfig.ELEMENT_TOME_HELD.set(true);
			AuraClientConfig.ANIMATIONS.set(AuraClientConfig.AnimationMode.ALL);
			AuraClientConfig.IDLE_BREATHING.set(AuraClientConfig.IdleBreathing.FULL);
			AuraClientConfig.IDLE_FIRST_PERSON.set(true);
			all(mc);
			AuraPoints.LOGGER.info("[posedump] done, {} players", made);
		} catch (Exception e) {
			AuraPoints.LOGGER.error("[posedump] failed", e);
		}
	}

	private static void all(Minecraft mc) throws Exception {
		for (Look l : LOOKS) {
			shot(l, "rest", 3, 0.37f, p -> {
			}, null);
			for (int t : new int[]{61, 75, 110, 150}) shot(l, "breathing", t, 0.37f, p -> ClientAuraState.setPlayerAura(p.getId(), "fire*5"), null);
			for (int t : new int[]{1, 3, 20}) shot(l, "tome", t, 0.37f, DevPoseDump::tome, null);
			// casts and held poses
			for (byte s = 1; s <= 19; s++) {
				if (s == BendingAnimPacket.GESTURE) continue;
				byte state = s;
				for (int t : new int[]{1, 2, 4, 6, 9, 14}) shot(l, "state" + s, t, 0.37f, p -> ClientAuraState.setBendState(p.getId(), state, 7, 7), null);
			}
			// thrown from the raised arm, fading out at the end
			for (int t : new int[]{9, 11, 14, 17, 19}) {
				shot(l, "raised_throw", t, 0.37f, p -> ClientAuraState.setBendState(p.getId(), BendingAnimPacket.AIR_RAISED, 0, 0),
						(p, tick) -> {
							if (tick == 8) ClientAuraState.setBendState(p.getId(), BendingAnimPacket.THROW);
						});
			}
			for (int kind = 1; kind <= 36; kind++) {
				int variants = kind == BendingAnimPacket.GESTURE_IDLE ? BendingAnimPacket.Idle.values().length : 12;
				for (int v = 0; v < variants; v++) {
					float length = Gestures.length(kind, v);
					if (length <= 0) continue;
					int k = kind, variant = v;
					for (float at : new float[]{0.12f, 0.35f, 0.6f, 0.9f, 1.02f}) {
						shot(l, "gesture" + kind + "_" + v, Math.max(1, Math.round(at * length)), 0.37f, p -> {
							ClientAuraState.setBendState(p.getId(), BendingAnimPacket.GESTURE, k, variant);
							if (k == BendingAnimPacket.GESTURE_IDLE && BendingAnimPacket.Idle.byId(variant).hold == BendingAnimPacket.Hold.STAFF) staff(p, 0);
						}, null);
					}
				}
			}
			// the classes' moves
			for (Move m : Move.values()) {
				if (m == Move.NONE) continue;
				for (float at : new float[]{0.15f, 0.4f, 0.7f, 0.95f}) {
					shot(l, "move_" + m.name().toLowerCase(Locale.ROOT), 2, 0.37f, p -> move(p, m, at), null);
				}
			}
			for (int s = 1; s <= 5; s++) {
				int state = s;
				shot(l, "runner" + s, 2, 0.37f, p -> runner(p, state), null);
			}
			shot(l, "guard", 2, 0.37f, p -> ClientMoves.of(p.getId()).guardW = ClientMoves.of(p.getId()).guardO = 0.8f, null);
			shot(l, "prone", 2, 0.37f, p -> ClientMoves.of(p.getId()).proneW = ClientMoves.of(p.getId()).proneO = 0.7f, null);
			shot(l, "carry", 2, 0.37f, p -> {
				ClientMoves.Body b = ClientMoves.of(p.getId());
				b.carryW = b.carryO = 1;
				b.weight = 0.8f;
			}, null);
			// the Skater, every move of it
			for (int i = 0; i < 10; i++) {
				int mv = i;
				shot(l, "skate" + i, 2, 0.37f, p -> skate(p, mv), null);
			}
			// one over the other
			shot(l, "skate_cast", 4, 0.37f, p -> {
				skate(p, 0);
				ClientAuraState.setBendState(p.getId(), BendingAnimPacket.GESTURE, BendingAnimPacket.GESTURE_FIREBALL, 0);
			}, null);
			shot(l, "tome_cast", 8, 0.37f, p -> {
				tome(p);
				ClientAuraState.setBendState(p.getId(), BendingAnimPacket.READY_SIDE);
			}, null);
			shot(l, "skate_move", 2, 0.37f, p -> {
				skate(p, 0);
				move(p, Move.JAB, 0.3f);
			}, null);
			shot(l, "cast_move", 3, 0.37f, p -> {
				ClientAuraState.setBendState(p.getId(), BendingAnimPacket.ICE_AIM);
				move(p, Move.SLIDE, 0.5f);
			}, null);
			shot(l, "swing_cast", 2, 0.37f, p -> {
				p.attackAnim = p.oAttackAnim = 0.4f;
				ClientAuraState.setBendState(p.getId(), BendingAnimPacket.CHARGING);
			}, null);
		}
		for (Look l : LOOKS) {
			for (byte state : new byte[]{BendingAnimPacket.ICE_AIM, BendingAnimPacket.BOULDER_HOLD, BendingAnimPacket.READY_SIDE}) {
				images = true;
				shot(l, "image" + state, 9, 0.37f, p -> ClientAuraState.setBendState(p.getId(), state, 0, 0), null);
				images = false;
			}
		}
		cuts();
		own(mc);
		first(mc);
	}

	/** Casts that cut each other off: {state, kind, variant} first, then the other, seen for the ticks after the switch. */
	private static final int[][] CASTS = {{BendingAnimPacket.GESTURE, BendingAnimPacket.GESTURE_FIREBALL, 0}, {BendingAnimPacket.GESTURE, BendingAnimPacket.GESTURE_CHIDORI, 0},
			{BendingAnimPacket.GESTURE, BendingAnimPacket.GESTURE_EARTH, 2}, {BendingAnimPacket.GESTURE, BendingAnimPacket.GESTURE_GRAVITY, 0}, {BendingAnimPacket.GESTURE, BendingAnimPacket.GESTURE_ULTIMATE, 1},
			{BendingAnimPacket.SLAM, 7, 7}, {BendingAnimPacket.BOULDER_HOLD, 0, 0}, {BendingAnimPacket.ICE_AIM, 0, 0}, {BendingAnimPacket.CHARGING, 0, 0}, {BendingAnimPacket.THROW, 0, 0}};

	private static void cuts() throws Exception {
		for (Look l : LOOKS) for (int a = 0; a < CASTS.length; a++) for (int b = 0; b < CASTS.length; b++) {
			if (a == b && CASTS[a][0] != BendingAnimPacket.GESTURE) continue;
			int[] one = CASTS[a], two = CASTS[b];
			for (int cut : new int[]{3, 8}) for (int after = 0; after < 5; after++) {
				shot(l, "cut" + a + "to" + b + "_" + cut, cut + after, 0.37f, p -> ClientAuraState.setBendState(p.getId(), (byte) one[0], one[1], one[2]), (p, tick) -> {
					if (tick != cut - 1) return;
					// two casts are told apart by the millisecond they came in
					long now = System.currentTimeMillis();
					while (System.currentTimeMillis() == now) Thread.onSpinWait();
					ClientAuraState.setBendState(p.getId(), (byte) two[0], two[1], two[2]);
				});
			}
		}
	}

	/** Yourself from outside (some mods only touch the own player). */
	private static void own(Minecraft mc) throws Exception {
		AbstractClientPlayer p = mc.player;
		ItemStack was = p.getMainHandItem(), off = p.getOffhandItem();
		mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
		float partial = 0.5f;
		p.setXRot(10);
		p.xRotO = 10;
		p.yBodyRot = p.yBodyRotO = p.getYRot() + 20;
		p.yHeadRot = p.yHeadRotO = p.getYRot();
		p.getInventory().items.set(p.getInventory().selected, new ItemStack(Items.DIAMOND_SWORD));
		p.getInventory().offhand.set(0, new ItemStack(Items.SHIELD));
		for (int kind = 1; kind <= 36; kind++) for (int v = 0; v < (kind == BendingAnimPacket.GESTURE_IDLE ? BendingAnimPacket.Idle.values().length : 12); v++) {
			float length = Gestures.length(kind, v);
			if (length <= 0) continue;
			still(p);
			ClientAuraState.setBendState(p.getId(), BendingAnimPacket.GESTURE, kind, v);
			for (int i = 0; i < Math.round(length * 0.4f); i++) poseTick(p);
			dump("own/gesture" + kind + "_" + v, p, partial += 0.0005f);
		}
		still(p);
		for (Move m : Move.values()) {
			if (m == Move.NONE) continue;
			move(p, m, 0.5f);
			dump("own/move_" + m.name().toLowerCase(Locale.ROOT), p, partial += 0.0005f);
		}
		ClientMoves.me().move = Move.NONE;
		dump("own/rest", p, partial += 0.0005f);
		tome(p);
		for (int i = 0; i < 12; i++) poseTick(p);
		dump("own/tome", p, partial + 0.0005f);
		p.getInventory().items.set(p.getInventory().selected, was);
		p.getInventory().offhand.set(0, off);
		for (int i = 0; i < 12; i++) poseTick(p);
		mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
	}

	/** Whatever they cast is over and faded out. */
	private static void still(AbstractClientPlayer p) throws ReflectiveOperationException {
		ClientAuraState.setBendState(p.getId(), BendingAnimPacket.THROW);
		ClientAuraState.setBendState(p.getId(), BendingAnimPacket.NONE);
		for (int i = 0; i < 12; i++) poseTick(p);
	}

	/** Instead of the player: their model posed by hand, the way the afterimages do it (ChronoFx, FlashKnives). */
	private static boolean images;

	private static void image(PlayerModel<AbstractClientPlayer> model, AbstractClientPlayer p, Recorder rec) throws ReflectiveOperationException {
		Class<?> fx = Class.forName("com.toast.aurapoints.client.ChronoFx"), snap = Class.forName("com.toast.aurapoints.client.ChronoFx$Snap");
		var make = snap.getDeclaredConstructors()[0];
		make.setAccessible(true);
		Object[] args = new Object[make.getParameterCount()];
		for (int i = 0; i < args.length; i++) {
			Class<?> t = make.getParameterTypes()[i];
			args[i] = t == double.class ? (Object) (double) i : t == float.class ? (Object) (0.3f * i) : t == boolean.class ? (Object) p.isCrouching() : t == long.class ? (Object) 0L : t == int.class ? (Object) 0 : null;
		}
		for (var m : fx.getDeclaredMethods()) {
			if (!m.getName().equals("drawImage")) continue;
			m.setAccessible(true);
			m.invoke(null, new PoseStack(), rec, net.minecraft.client.renderer.RenderType.entityTranslucent(p.getSkin().texture()), model, p, make.newInstance(args), net.minecraft.world.phys.Vec3.ZERO, -1);
		}
	}

	private interface During {
		void at(AbstractClientPlayer p, int tick);
	}

	static void tome(AbstractClientPlayer p) {
		staff(p, 6);
	}

	private static void staff(AbstractClientPlayer p, int look) {
		ItemStack s = new ItemStack(AuraPoints.APPRENTICE_WAND.get());
		if (look > 0) s.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(look));
		p.setItemInHand(InteractionHand.MAIN_HAND, s);
	}

	static void move(AbstractClientPlayer p, Move m, float at) {
		ClientMoves.Body b = ClientMoves.of(p.getId());
		b.play(m, -1);
		b.at = b.atO = at * m.length;
	}

	static void runner(AbstractClientPlayer p, int state) {
		try {
			var s = RunnerBody.class.getDeclaredMethod("state", int.class, int.class, int.class);
			s.setAccessible(true);
			s.invoke(null, p.getId(), state, -1);
			Field all = RunnerBody.class.getDeclaredField("ALL");
			all.setAccessible(true);
			Object r = ((Map<?, ?>) all.get(null)).get(p.getId());
			for (String n : new String[]{"back", "backO", "lean", "leanO"}) set(r, n, state == 1 && n.startsWith("back") || state == 2 && n.startsWith("lean") ? 0.8f : 0f);
			if (state <= 3) move(p, state == 1 ? Move.SLIDE : state == 2 ? Move.WALL_RUN : Move.PICKPOCKET, 0.5f);
			if (state == 4) set(r, "dodge", 5);
			if (state == 5) move(p, Move.STEP_DASH, 0.5f);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
	}

	static void skate(AbstractClientPlayer p, int mv) {
		try {
			Class<?> k = Class.forName("com.toast.aurapoints.client.Skating");
			k.getMethod("onPacket", int.class, String.class).invoke(null, p.getId(), "on,5,9,14,20,3,5,0.5,40,1,1.3,0.7,1.5,0.6,1,0.5,6,40,1.2,0.5");
			Field all = k.getDeclaredField("RIDERS");
			all.setAccessible(true);
			Object r = ((Map<?, ?>) all.get(null)).get(p.getId());
			for (String n : new String[]{"weight", "weightO"}) set(r, n, 1f);
			for (String n : new String[]{"bar", "barO", "push", "pushO"}) set(r, n, 0.7f);
			for (String n : new String[]{"turn", "turnO"}) set(r, n, 0.6f);
			for (String n : new String[]{"phase", "phaseO"}) set(r, n, 0.2f);
			for (String n : new String[]{"speed", "speedO"}) set(r, n, 0.4);
			set(r, "move", mv);
			set(r, "moveAge", 4);
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException(e);
		}
	}

	private static void set(Object o, String field, Object value) throws ReflectiveOperationException {
		Field f = o.getClass().getDeclaredField(field);
		f.setAccessible(true);
		f.set(o, value);
	}

	/** A new player, its ticks as the level would do them, then one frame. */
	private static void shot(Look l, String name, int t, float partial, Prep prep, During during) throws Exception {
		Minecraft mc = Minecraft.getInstance();
		Actor p = new Actor(mc.level, made, l.slim);
		p.setId(1_900_000_000 + made++);
		p.moveTo(mc.player.getX() + 3, mc.player.getY(), mc.player.getZ(), 30, 20);
		p.setOldPosAndRot();
		p.setMainArm(l.left ? HumanoidArm.LEFT : HumanoidArm.RIGHT);
		p.setPose(l.pose);
		if (l.pose == Pose.SWIMMING) p.setSwimming(true);
		if (l.pose == Pose.CROUCHING) p.setShiftKeyDown(true);
		if (l.gear == 1) {
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
			p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
			p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
			p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
			p.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
			p.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
		} else if (l.gear == 2) {
			p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TRIDENT));
		}
		p.setOnGround(true);
		prep.on(p);
		for (int i = 0; i < t; i++) {
			if (during != null) during.at(p, i);
			p.setOldPosAndRot();
			p.tickCount++;
			p.setPose(l.pose);
			p.setOnGround(true);
			p.tick();
			p.setPose(l.pose);
		}
		// what the tick makes of somebody who is not in the world is not the point: the same stance for everybody
		p.setOnGround(true);
		p.yBodyRot = 30;
		p.yBodyRotO = 27;
		p.yHeadRot = 55;
		p.yHeadRotO = 50;
		p.setXRot(20);
		p.xRotO = 15;
		for (int i = 0; i < 12; i++) p.walkAnimation.update(l.walk, 0.4f);
		p.xCloak = p.xCloakO = p.getX() - 0.3;
		p.yCloak = p.yCloakO = p.getY() + 0.1;
		p.zCloak = p.zCloakO = p.getZ() + 0.4;
		dump(l.name + "/" + name + "@" + t, p, partial);
		ClientAuraState.setBendState(p.getId(), BendingAnimPacket.THROW);
		ClientAuraState.setBendState(p.getId(), BendingAnimPacket.NONE);
	}

	private static void dump(String name, AbstractClientPlayer p, float partial) throws Exception {
		Minecraft mc = Minecraft.getInstance();
		PlayerRenderer r = (PlayerRenderer) mc.getEntityRenderDispatcher().getRenderer(p);
		BendingAnimation b = BendingAnimation.of(p);
		Recorder rec = new Recorder();
		// poses that tremble with the clock on the wall: at the start of a millisecond, always the same age
		long now = System.currentTimeMillis();
		while (System.currentTimeMillis() == now) Thread.onSpinWait();
		if (b != null) set(b, "heldSince", System.currentTimeMillis() - 700);
		// a few frames before it: some mods let the arms glide from frame to frame
		if (!images) for (int i = 3; i > 0; i--) r.render(p, p.getYRot(), partial - i * 0.07f, new PoseStack(), new Recorder(), 0xF000F0);
		if (b != null) set(b, "heldSince", System.currentTimeMillis() - 700);
		if (images) image(r.getModel(), p, rec);
		else r.render(p, p.getYRot(), partial, new PoseStack(), rec, 0xF000F0);
		out.println("#" + name);
		PlayerModel<AbstractClientPlayer> m = r.getModel();
		ModelPart[] parts = {m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg, m.hat, m.jacket, m.rightSleeve, m.leftSleeve, m.rightPants, m.leftPants};
		String[] names = {"head", "torso", "rightArm", "leftArm", "rightLeg", "leftLeg", "hat", "jacket", "rightSleeve", "leftSleeve", "rightPants", "leftPants"};
		for (int i = 0; i < parts.length; i++) {
			ModelPart q = parts[i];
			out.println("P " + names[i] + " " + (q.visible ? 1 : 0) + " " + n(q.x) + " " + n(q.y) + " " + n(q.z) + " " + n(q.xRot) + " " + n(q.yRot) + " " + n(q.zRot) + " " + n(q.xScale) + " " + n(q.yScale) + " " + n(q.zScale));
		}
		for (var e : rec.all.entrySet()) out.println("V " + e.getKey() + e.getValue());
	}

	private static String n(float f) {
		return String.format(Locale.ROOT, "%.5f", f);
	}

	private static final class Recorder implements MultiBufferSource {
		final Map<String, StringBuilder> all = new LinkedHashMap<>();

		@Override
		public VertexConsumer getBuffer(net.minecraft.client.renderer.RenderType type) {
			String s = type.toString(), name = type.hashCode() == 0 ? s : s;
			java.util.regex.Matcher m = java.util.regex.Pattern.compile("texture\\[Optional\\[([^\\]]+)]").matcher(name);
			String key = s.substring(s.indexOf('[') + 1).split(":")[0] + (m.find() ? ":" + m.group(1) : "");
			StringBuilder b = all.computeIfAbsent(key.replace(' ', '_'), k -> new StringBuilder());
			return new VertexConsumer() {
				@Override
				public VertexConsumer addVertex(float x, float y, float z) {
					b.append(' ').append(n(x)).append(' ').append(n(y)).append(' ').append(n(z));
					return this;
				}

				@Override
				public VertexConsumer setColor(int r, int g, int b, int a) {
					return this;
				}

				@Override
				public VertexConsumer setUv(float u, float v) {
					return this;
				}

				@Override
				public VertexConsumer setUv1(int u, int v) {
					return this;
				}

				@Override
				public VertexConsumer setUv2(int u, int v) {
					return this;
				}

				@Override
				public VertexConsumer setNormal(float x, float y, float z) {
					return this;
				}
			};
		}
	}

	// ---- through the own eyes

	private static void pass(boolean on) throws ReflectiveOperationException {
		for (String n : new String[]{"dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode", "com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode"}) {
			try {
				Class.forName(n).getMethod("setFirstPersonPass", boolean.class).invoke(null, on);
			} catch (ClassNotFoundException ignored) {
				// the other one
			}
		}
	}

	private static void poseTick(AbstractClientPlayer p) throws ReflectiveOperationException {
		Class<?> ours;
		try {
			ours = Class.forName("com.toast.aurapoints.client.anim.PlayerAnimations");
		} catch (ClassNotFoundException e) {
			Object stack = Class.forName("dev.kosmx.playerAnim.impl.IAnimatedPlayer").getMethod("getAnimationStack").invoke(p);
			stack.getClass().getMethod("tick").invoke(stack);
			return;
		}
		ours.getMethod("tick", AbstractClientPlayer.class).invoke(null, p);
	}

	private static void first(Minecraft mc) throws Exception {
		AbstractClientPlayer p = mc.player;
		ItemStack was = p.getMainHandItem();
		float partial = 0.3f;
		ClientMoves.Body b = ClientMoves.me();
		for (float pitch : new float[]{-40, 0, 35}) {
			p.setXRot(pitch);
			p.xRotO = pitch;
			p.yBodyRot = p.yBodyRotO = p.getYRot() + 20;
			p.yHeadRot = p.yHeadRotO = p.getYRot();
			p.getInventory().items.set(p.getInventory().selected, ItemStack.EMPTY);
			for (Move m : Move.values()) {
				if (m == Move.NONE) continue;
				for (float at : new float[]{0.15f, 0.5f, 0.8f}) {
					move(p, m, at);
					pass(true);
					dump("first" + (int) pitch + "/move_" + m.name().toLowerCase(Locale.ROOT) + "@" + at, p, partial += 0.0001f);
					pass(false);
				}
			}
			b.move = Move.NONE;
			for (int kind = 1; kind <= 36; kind++) {
				if (kind == BendingAnimPacket.GESTURE_IDLE) continue;
				for (int v = 0; v < 12; v++) {
					float length = Gestures.length(kind, v);
					if (length <= 0) continue;
					ClientAuraState.setBendState(p.getId(), BendingAnimPacket.THROW);
					ClientAuraState.setBendState(p.getId(), BendingAnimPacket.NONE);
					for (int i = 0; i < 12; i++) poseTick(p);
					if (v % 2 == 1) tome(p);
					else p.getInventory().items.set(p.getInventory().selected, new ItemStack(Items.DIAMOND_SWORD));
					ClientAuraState.setBendState(p.getId(), BendingAnimPacket.GESTURE, kind, v);
					for (int i = 0; i < Math.round(length * 0.4f); i++) poseTick(p);
					pass(true);
					dump("first" + (int) pitch + "/gesture" + kind + "_" + v, p, partial += 0.0001f);
					pass(false);
				}
			}
			ClientAuraState.setBendState(p.getId(), BendingAnimPacket.THROW);
			ClientAuraState.setBendState(p.getId(), BendingAnimPacket.NONE);
			for (int i = 0; i < 12; i++) poseTick(p);
		}
		p.getInventory().items.set(p.getInventory().selected, was);
	}
}
