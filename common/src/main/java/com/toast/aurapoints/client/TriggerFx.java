package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.Trigger;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.ClientAuraState;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. Everything of the Trigger branch that is seen (ability/Trigger, FxPacket.TRIGGER): the mark on your own bomb (nobody else gets it),
 * the coin, the air bubble, the print of the Warm Spot, the hand that catches, the shot on its way back, the watch of One More Time and the blasts.
 * Everything moves like clockwork: it stands still, then snaps on (the tables below: tick, then the value, straight lines in between).
 * Faces: client/TriggerFaces. The Seeker: an entity (geo/SeekerTank).
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class TriggerFx {

	private TriggerFx() {
	}

	private static final class Mark {
		int id, kind, entity, born, until, over = -1;
		Vec3 at, side;
		boolean armed, blown;
	}

	private static final class Coin {
		int id, born, landed = -100, until, over = -1;
		Vec3 old, at, v;
		boolean flying, blown;
	}

	static final class Bubble {
		Vec3 old, at, to;
		int born, until, over = -1;
	}

	private static final class Print {
		Vec3 at;
		Direction side;
		float yaw;
		int born, until, eaten = -100;
	}

	private static final class Hand {
		int born, until, caught = -1, over = -1;
	}

	private static final class Shot {
		Vec3 old, at, to;
		int born, ends = -1, until;
	}

	private static final class Watch {
		Vec3 at;
		int born, until, ticks, back = -1, backTicks, over = -1;
		/** The hands and charges when it began to run back. */
		float minute, hour;
		int lit;
	}

	private static Mark mark;
	private static final List<Mark> MARKS_OVER = new ArrayList<>();
	private static final Map<Integer, Coin> COINS = new HashMap<>();
	private static final List<Coin> COINS_OVER = new ArrayList<>();
	static final Map<Integer, Bubble> BUBBLES = new HashMap<>();
	private static final Map<Integer, Print> PRINTS = new HashMap<>();
	private static final List<Print> PRINTS_OVER = new ArrayList<>();
	private static final Map<Integer, Hand> HANDS = new HashMap<>();
	private static final Map<Integer, Shot> SHOTS = new HashMap<>();
	private static final Map<Integer, Watch> WATCHES = new HashMap<>();
	private static final List<Watch> WATCHES_OVER = new ArrayList<>();
	/** When somebody's last blast was: what ends with it went off, everything else just goes. */
	private static final Map<Integer, Integer> BLASTS = new HashMap<>();
	private static int clock;
	private static boolean quiet;

	// ---------------------------------------------------------------
	// Packets
	// ---------------------------------------------------------------

	private static double num(String[] p, int i) {
		return Double.parseDouble(p[i]);
	}

	private static int whole(String[] p, int i) {
		return Integer.parseInt(p[i]);
	}

	private static Vec3 vec(String[] p, int i) {
		return new Vec3(num(p, i), num(p, i + 1), num(p, i + 2));
	}

	public static void onPacket(int owner, String text) {
		if (text.startsWith("face,")) {
			TriggerFaces.onPacket(owner, text);
			return;
		}
		String[] p = text.split(",");
		try {
			switch (p[0]) {
				case "mark" -> mark(owner, p);
				case "quiet" -> quiet = p[1].equals("1");
				case "coin" -> coin(owner, p);
				case "blast" -> {
					BLASTS.put(owner, clock);
					blast(vec(p, 1), (float) num(p, 4), whole(p, 5));
				}
				case "bubble" -> bubble(owner, p);
				case "warm" -> warm(owner, p);
				case "catch" -> {
					int ticks = whole(p, 1);
					Hand h = HANDS.get(owner);
					if (ticks > 0) {
						h = new Hand();
						h.born = clock;
						h.until = clock + ticks;
						HANDS.put(owner, h);
					} else if (h != null && h.over < 0 && h.caught < 0) h.over = clock;
				}
				case "caught" -> {
					HANDS.computeIfAbsent(owner, i -> new Hand()).caught = clock;
					Vec3 at = vec(p, 1);
					spray(ParticleTypes.CRIT, at, 10, 0.25);
					spray(EMBERS, at, 8, 0);
				}
				case "shot" -> {
					Vec3 at = vec(p, 2);
					Shot s = SHOTS.get(whole(p, 1));
					if (s == null) {
						s = new Shot();
						s.old = s.at = at;
						s.born = clock;
						SHOTS.put(whole(p, 1), s);
					}
					s.to = at;
					s.until = clock + 10;
					if (whole(p, 5) == 1) s.ends = clock;
				}
				case "time" -> time(owner, p);
				case "rewind" -> {
					Watch w = WATCHES.get(owner);
					if (w == null) return;
					float t = running(w, clock);
					w.minute = jump(t, 36);
					w.hour = jump(t, 3);
					w.lit = lit(t);
					w.back = clock;
					w.backTicks = Math.max(1, whole(p, 4));
				}
				case "over" -> over(owner);
				default -> {
				}
			}
		} catch (NumberFormatException | ArrayIndexOutOfBoundsException ignored) {
			// not one of ours
		}
	}

	private static boolean blown(int owner) {
		return clock - BLASTS.getOrDefault(owner, -100) <= 1;
	}

	private static void end(Mark m, boolean blown) {
		if (m == null) return;
		m.over = clock;
		m.blown = blown;
		MARKS_OVER.add(m);
	}

	private static void end(Coin c, boolean blown) {
		if (c == null) return;
		c.over = clock;
		c.blown = blown;
		COINS_OVER.add(c);
	}

	private static void mark(int owner, String[] p) {
		int id = whole(p, 1);
		if (mark != null && mark.id != id) {
			end(mark, blown(owner));
			mark = null;
		}
		if (id < 0) return;
		if (mark == null) {
			mark = new Mark();
			mark.id = id;
			mark.born = clock;
		}
		mark.kind = whole(p, 2);
		mark.entity = whole(p, 3);
		mark.at = vec(p, 4);
		mark.side = vec(p, 7);
		mark.until = clock + whole(p, 10);
		mark.armed = p[11].equals("1");
	}

	private static void coin(int owner, String[] p) {
		int id = whole(p, 1);
		Coin c = COINS.get(owner);
		if (c != null && c.id != id) {
			end(COINS.remove(owner), blown(owner));
			c = null;
		}
		if (id < 0) return;
		boolean flying = p[8].equals("1");
		if (c == null) {
			c = new Coin();
			c.id = id;
			c.born = clock;
			c.old = c.at = vec(p, 2);
			c.v = vec(p, 5);
			c.flying = flying;
			COINS.put(owner, c);
		} else if (!flying || !c.flying) {
			// we fly it ourselves: only the server's word on where it lies counts
			if (c.flying) c.landed = clock;
			c.at = vec(p, 2);
			c.v = vec(p, 5);
			c.flying = flying;
		}
		c.until = clock + whole(p, 9);
	}

	private static void bubble(int owner, String[] p) {
		Bubble b = BUBBLES.get(owner);
		if (p[1].equals("off")) {
			if (b != null && b.over < 0) b.over = clock;
			return;
		}
		Vec3 at = vec(p, 1);
		if (b == null || b.over >= 0) {
			b = new Bubble();
			b.old = b.at = at;
			b.born = clock - Math.min(5, whole(p, 4));
			BUBBLES.put(owner, b);
		}
		b.to = at;
		b.until = clock + whole(p, 5) - whole(p, 4);
	}

	private static void warm(int owner, String[] p) {
		Vec3 at = vec(p, 1);
		Print w = PRINTS.get(owner);
		if (w != null && w.at.distanceToSqr(at) > 0.001) {
			cool(PRINTS.remove(owner));
			w = null;
		}
		if (w == null) {
			w = new Print();
			w.at = at;
			w.side = Direction.from3DDataValue(whole(p, 4));
			w.yaw = (float) num(p, 5);
			w.born = clock - (whole(p, 6) < whole(p, 7) - 5 ? 9 : 0);
			PRINTS.put(owner, w);
		}
		w.until = clock + whole(p, 6);
	}

	private static void cool(Print w) {
		if (w == null) return;
		w.until = clock;
		PRINTS_OVER.add(w);
	}

	private static void time(int owner, String[] p) {
		if (p[1].equals("off")) {
			shut(WATCHES.remove(owner));
			return;
		}
		Watch w = WATCHES.get(owner);
		int left = whole(p, 4), ticks = Math.max(1, whole(p, 5));
		if (w == null) {
			w = new Watch();
			// in front of the spot and over the crosshair: it must not stand in the way of a fight; not in a wall
			Vec3 spot = vec(p, 1).add(0, 2.2, 0), to = spot.add(Vec3.directionFromRotation(0, (float) num(p, 6)).scale(1.7));
			Minecraft mc = Minecraft.getInstance();
			if (mc.level != null && mc.player != null) {
				var wall = mc.level.clip(new ClipContext(spot, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
				if (wall.getType() != HitResult.Type.MISS) to = spot.lerp(wall.getLocation(), 0.6);
			}
			w.at = to;
			w.born = clock - (left < ticks - 5 ? 12 : 0);
			WATCHES.put(owner, w);
		}
		w.until = clock + left;
		w.ticks = ticks;
	}

	private static void shut(Watch w) {
		if (w == null) return;
		w.over = clock;
		WATCHES_OVER.add(w);
	}

	private static void over(int owner) {
		LocalPlayer me = Minecraft.getInstance().player;
		if (me != null && me.getId() == owner) {
			end(mark, false);
			mark = null;
			quiet = false;
		}
		end(COINS.remove(owner), false);
		cool(PRINTS.remove(owner));
		shut(WATCHES.remove(owner));
		Bubble b = BUBBLES.get(owner);
		if (b != null && b.over < 0) b.over = clock;
		Hand h = HANDS.get(owner);
		if (h != null && h.over < 0) h.over = clock;
	}

	// ---------------------------------------------------------------
	// The thumb: on the press itself, not when the server answers
	// ---------------------------------------------------------------

	/** An Ability key went down (network/ClientKeyHandler): sound and pose of a plain Click start here. The server shows them to everybody else only. */
	public static void onKey(int slot) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		var slots = ClientAuraState.keySlots();
		if (p == null || mc.level == null || slot >= slots.size() || slots.get(slot) != Ability.CLICK || p.isShiftKeyDown() || !p.isAlive() || p.isSpectator()
				|| !ClientAuraState.isOwned(Ability.CLICK) || ClientAuraState.isDisabled(Ability.CLICK)) return;
		long[] cooldown = ClientAuraState.cooldown(Ability.CLICK, null);
		if (cooldown != null && cooldown[1] > System.currentTimeMillis()) return;
		mc.level.playLocalSound(p.getX(), p.getEyeY(), p.getZ(), AuraSounds.TRIGGER_CLICK.value(), SoundSource.PLAYERS, 0.8f, 0.97f + 0.06f * mc.level.random.nextFloat(), false);
		ClientAuraState.setBendState(p.getId(), BendingAnimPacket.GESTURE, BendingAnimPacket.GESTURE_TRIGGER, BendingAnimPacket.TRIGGER_CLICK);
	}

	/** What letting go of a held key 1 does (network/CleanExtras): the bubble bursts. A Don't Touch is on by then. */
	public static String release() {
		LocalPlayer p = Minecraft.getInstance().player;
		Bubble b = p == null ? null : BUBBLES.get(p.getId());
		return b != null && b.over < 0 ? "Burst" : null;
	}

	// ---------------------------------------------------------------
	// Ticks
	// ---------------------------------------------------------------

	private static final ParticleOptions EMBERS = new DustParticleOptions(new Vector3f(1f, 0.42f, 0.17f), 0.9f);

	private static void spray(ParticleOptions what, Vec3 at, int n, double speed) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) return;
		RandomSource r = level.random;
		float keep = AuraClientConfig.effectKeep();
		for (int i = 0; i < n; i++) {
			if (r.nextFloat() >= keep) continue;
			double x = r.nextGaussian(), y = r.nextGaussian(), z = r.nextGaussian();
			level.addParticle(what, at.x + x * 0.12, at.y + y * 0.12, at.z + z * 0.12, x * speed, y * speed, z * speed);
		}
	}

	/** What a blast looks like: as far as it reaches. No block ever breaks. */
	private static void blast(Vec3 at, float radius, int look) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null || mc.player == null) return;
		RandomSource r = level.random;
		float keep = AuraClientConfig.effectKeep();
		boolean air = look == Trigger.AIR, small = look == Trigger.SMALL, soft = look == Trigger.SOFT, wide = look == Trigger.WIDE;
		double far = mc.gameRenderer.getMainCamera().getPosition().distanceTo(at);
		CameraFx.add(0, (small ? 0.25f : 0.6f) * (float) Mth.clamp(1.2 - far / 14, 0, 1), 0);
		if (!wide) {
			if (!AuraClientConfig.calm() && !small && !soft) level.addParticle(ParticleTypes.FLASH, true, at.x, at.y, at.z, 0, 0, 0);
			// right in front of you: smaller ones, behind it, or they are all you see
			boolean close = far < 5;
			Vec3 way = at.subtract(mc.gameRenderer.getMainCamera().getPosition()).normalize();
			int puffs = small || soft ? 1 : close ? 3 : 4;
			for (int i = 0; i < puffs; i++) {
				double off = i == 0 ? 0 : radius * 0.32;
				Vec3 to = new Vec3((r.nextDouble() - 0.5) * 2 * off, (r.nextDouble() - 0.4) * off, (r.nextDouble() - 0.5) * 2 * off);
				if (close) to = to.add(way.scale(0.4 + Math.max(0, -2 * to.dot(way))));
				level.addParticle(air ? ParticleTypes.POOF : ParticleTypes.EXPLOSION, true, at.x + to.x, at.y + to.y, at.z + to.z, air ? 0 : small ? 0.9 : close ? 0.8 : 0.3, 0, 0);
			}
		}
		// everything flies out evenly and is spent where the blast ends
		int n = Math.round((air ? 46 : small ? 16 : soft ? 20 : 34) * keep);
		for (int i = 0; i < n; i++) {
			double y = 1 - 2 * (i + 0.5) / n, flat = Math.sqrt(1 - y * y), a = i * 2.399963, v = radius * (0.05 + 0.03 * r.nextDouble());
			Vec3 d = new Vec3(Math.cos(a) * flat, y * 0.8, Math.sin(a) * flat);
			ParticleOptions what = air ? (i % 3 == 0 ? ParticleTypes.CLOUD : ParticleTypes.POOF) : i % 4 == 0 ? ParticleTypes.LARGE_SMOKE : i % 4 == 1 && !small ? ParticleTypes.SMALL_FLAME : ParticleTypes.FLAME;
			level.addParticle(what, true, at.x + d.x * 0.3, at.y + d.y * 0.3, at.z + d.z * 0.3, d.x * v, d.y * v, d.z * v);
		}
		if (!air && !small && !soft) spray(ParticleTypes.LAVA, at, 4, 0);
		// how far it reaches, level with it
		int ring = Math.round((wide ? 40 : small || soft ? 0 : 22) * keep);
		for (int i = 0; i < ring; i++) {
			double a = Math.PI * 2 * i / ring;
			level.addParticle(air ? ParticleTypes.POOF : ParticleTypes.FLAME, at.x + Math.cos(a) * 0.4, at.y, at.z + Math.sin(a) * 0.4, Math.cos(a) * radius * 0.09, 0, Math.sin(a) * radius * 0.09);
		}
		if (small) for (Print w : PRINTS.values()) if (w.at.distanceToSqr(at) < 9) w.eaten = clock;
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			mark = null;
			quiet = false;
			for (var all : List.of(MARKS_OVER, COINS_OVER, PRINTS_OVER, WATCHES_OVER)) all.clear();
			for (var all : List.of(COINS, BUBBLES, PRINTS, HANDS, SHOTS, WATCHES, BLASTS)) all.clear();
			return;
		}
		if (mc.isPaused()) return;
		clock++;
		ClientLevel level = mc.level;
		float keep = AuraClientConfig.effectKeep();
		if (mark != null && clock >= mark.until + 30) mark = null;
		MARKS_OVER.removeIf(m -> clock - m.over > 5);
		COINS_OVER.removeIf(c -> clock - c.over > 4);
		COINS.values().removeIf(c -> clock >= c.until + 30);
		for (Coin c : COINS.values()) {
			c.old = c.at;
			if (!c.flying) continue;
			Vec3[] next = Trigger.flick(level, mc.player, c.at, c.v);
			c.at = next[0];
			c.v = next[1];
			if (c.v == Vec3.ZERO) {
				c.flying = false;
				c.landed = clock;
			} else if (clock % 2 == 0 && level.random.nextFloat() < keep) level.addParticle(EMBERS, c.at.x, c.at.y, c.at.z, 0, 0, 0);
		}
		BUBBLES.values().removeIf(b -> b.over >= 0 && clock - b.over > 4 || clock >= b.until + 30);
		for (Bubble b : BUBBLES.values()) {
			b.old = b.at;
			b.at = b.to;
		}
		PRINTS.values().removeIf(w -> clock >= w.until && PRINTS_OVER.add(w));
		PRINTS_OVER.removeIf(w -> clock - w.until > 66);
		for (Print w : PRINTS.values()) {
			if (clock % 4 != 0 || level.random.nextFloat() >= keep) continue;
			Vec3 n = Vec3.atLowerCornerOf(w.side.getNormal());
			level.addParticle(ParticleTypes.SMOKE, w.at.x + n.x * 0.1 + level.random.nextGaussian() * 0.12, w.at.y + n.y * 0.1, w.at.z + n.z * 0.1 + level.random.nextGaussian() * 0.12, 0, 0.02, 0);
		}
		HANDS.values().removeIf(h -> h.caught >= 0 && clock - h.caught > 6 || h.over >= 0 && clock - h.over > 4);
		for (Hand h : HANDS.values()) if (h.caught < 0 && h.over < 0 && clock >= h.until) h.over = clock;
		SHOTS.values().removeIf(s -> s.ends >= 0 && clock - s.ends > 1 || clock >= s.until);
		for (Shot s : SHOTS.values()) {
			s.old = s.at;
			s.at = s.to;
			spray(EMBERS, s.at, 2, 0);
		}
		WATCHES.values().removeIf(w -> clock >= w.until + 60);
		WATCHES_OVER.removeIf(w -> clock - w.over > 6);
		for (var en : WATCHES.entrySet()) {
			Watch w = en.getValue();
			// running back: what was streams home into the watch
			if (w.back < 0 || !(level.getEntity(en.getKey()) instanceof LivingEntity e)) continue;
			Vec3 from = e.position().add(0, e.getBbHeight() * 0.6, 0);
			float s = (clock - w.back) / (float) w.backTicks;
			for (int i = -1; i < 2; i++) spray(EMBERS, from.lerp(w.at, Mth.clamp(s + i * 0.12, 0, 1)), 2, 0);
		}
	}

	// ---------------------------------------------------------------
	// Drawing: the motion tables
	// ---------------------------------------------------------------

	/** Keys as tick, value, tick, value ...; straight lines between them. */
	private static float key(float t, float... keys) {
		if (t <= keys[0]) return keys[1];
		for (int i = 2; i < keys.length; i += 2) {
			if (t < keys[i]) return Mth.lerp((t - keys[i - 2]) / (keys[i] - keys[i - 2]), keys[i - 1], keys[i + 1]);
		}
		return keys[keys.length - 1];
	}

	private static void draw(String model, PoseStack pose, MultiBufferSource buffers, int light) {
		EffectModels.render(EffectModels.TRIGGER.get(model), pose, light == LightTexture.FULL_BRIGHT ? Unshaded.of(buffers) : buffers, light, OverlayTexture.NO_OVERLAY);
	}

	/** A part of a model whose middle (8, 8, 8) is here: moved by {@code oy, oz}, turned about {@code turn} and scaled round its pivot (all in pixels). */
	private static void part(String model, PoseStack pose, MultiBufferSource buffers, int light, float px, float py, float pz, float oy, float oz, Axis turn, float degrees, float sx, float sy, float sz) {
		if (sx < 0.01f) return;
		pose.pushPose();
		pose.translate((px - 8) / 16, (py + oy - 8) / 16, (pz + oz - 8) / 16);
		if (degrees != 0) pose.mulPose(turn.rotationDegrees(degrees));
		pose.scale(sx, sy, sz);
		pose.translate(-px / 16, -py / 16, -pz / 16);
		draw(model, pose, buffers, light);
		pose.popPose();
	}

	private static void part(String model, PoseStack pose, MultiBufferSource buffers, int light, float degrees, float size) {
		part(model, pose, buffers, light, 8, 8, 8, 0, 0, Axis.ZP, degrees, size, size, size);
	}

	/** Here from now on, seen from the camera. */
	private static void to(PoseStack pose, Vec3 at, Vec3 cam) {
		pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
	}

	/** The front (-z) to whoever looks. */
	private static void face(PoseStack pose, Camera camera) {
		pose.mulPose(camera.rotation());
		pose.mulPose(Axis.YP.rotationDegrees(180));
	}

	private static int light(Vec3 at) {
		return LevelRenderer.getLightColor(Minecraft.getInstance().level, BlockPos.containing(at));
	}

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
		if (mark == null && MARKS_OVER.isEmpty() && COINS.isEmpty() && COINS_OVER.isEmpty() && BUBBLES.isEmpty() && PRINTS.isEmpty() && PRINTS_OVER.isEmpty() && HANDS.isEmpty() && SHOTS.isEmpty()
				&& WATCHES.isEmpty() && WATCHES_OVER.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		Camera camera = event.getCamera();
		Vec3 cam = camera.getPosition();
		float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false), now = clock + partial;
		PoseStack pose = event.getPoseStack();
		MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
		for (Coin c : COINS.values()) coin(c, pose, buffers, cam, partial, now);
		for (Coin c : COINS_OVER) coin(c, pose, buffers, cam, 1, now);
		for (Print w : PRINTS.values()) print(w, pose, buffers, cam, now);
		for (Print w : PRINTS_OVER) print(w, pose, buffers, cam, now);
		HANDS.forEach((id, h) -> hand(id, h, pose, buffers, camera, partial, now));
		for (Shot s : SHOTS.values()) {
			pose.pushPose();
			to(pose, s.old.lerp(s.at, partial), cam);
			face(pose, camera);
			pose.scale(0.6f, 0.6f, 0.6f);
			float grow = key(now - s.born, 0, 0.4f, 2, 1);
			part("prime_mark_core", pose, buffers, LightTexture.FULL_BRIGHT, 0, grow);
			part("prime_mark_ring", pose, buffers, LightTexture.FULL_BRIGHT, -now * 18, grow);
			pose.popPose();
		}
		for (Watch w : WATCHES.values()) watch(w, pose, buffers, cam, now);
		for (Watch w : WATCHES_OVER) watch(w, pose, buffers, cam, now);
		if (mark != null) mark(mark, pose, buffers, camera, partial, now);
		for (Mark m : MARKS_OVER) mark(m, pose, buffers, camera, partial, now);
		for (Bubble b : BUBBLES.values()) bubble(b, pose, buffers, camera, partial, now);
		if (mark != null && AuraClientConfig.BOMB_MARKER.get() && !mc.options.hideGui) marker(pose, buffers, camera, partial);
		buffers.endBatch();
	}

	/** Where the bomb is now. */
	private static Vec3 where(Mark m, float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (m.kind == 3) {
			Coin c = COINS.get(mc.player.getId());
			return c == null || c.id != m.id ? m.at : c.old.lerp(c.at, partial).add(0, c.flying ? 0 : 0.15, 0);
		}
		if (m.entity < 0) return m.at.add(m.side.scale(0.1));
		Entity e = mc.level.getEntity(m.entity);
		// (picked up or gone: the server says so in a moment)
		return e == null ? m.at : e.getPosition(partial).add(0, m.kind == 0 ? e.getBbHeight() * 0.6 : 0.3, 0);
	}

	private static void mark(Mark m, PoseStack pose, MultiBufferSource buffers, Camera camera, float partial, float now) {
		Vec3 at = where(m, partial), cam = camera.getPosition(), way = cam.subtract(at);
		double far = way.length();
		if (far > 96 || far < 0.3) return;
		// on this side of whoever wears it
		if (m.kind == 0 && Minecraft.getInstance().level.getEntity(m.entity) instanceof LivingEntity e) at = at.add(way.scale(Math.min(far - 0.3, e.getBbWidth() * 0.75 + 0.1) / far));
		float ring, core, turn, size = m.kind == 3 ? 0.55f : m.kind == 0 ? 0.6f : 0.5f, t = now - (m.over >= 0 ? m.over : m.born);
		if (m.over >= 0 && m.blown) {
			ring = key(t, 0, 1, 2, 0.55f, 3, 0);
			core = key(t, 0, 1, 2, 1.1f, 3, 0);
			turn = 0;
		} else if (m.over >= 0) {
			ring = key(t, 0, 1, 3, 1.4f, 4, 0);
			core = key(t, 0, 1, 2, 0);
			turn = key(t, 0, 0, 1, 45);
		} else if (t < 5) {
			ring = key(t, 0, 1.7f, 3, 1);
			// a fingertip comes down and presses
			core = key(t, 1, 0, 2, 1.4f, 4, 1);
			turn = key(t, 3, 45, 4, 0);
		} else {
			// the ring ticks; an armed one twice as fast, and it stands on its edge. The print pulses by itself (its texture)
			float beat = m.armed ? 20 : 40, i = (t - 5) % beat + 40 - beat;
			ring = key(i, 34, 1, 35, 0.93f, 37, 0.93f, 38, 1);
			core = 1;
			turn = m.armed ? key(t, 9, 0, 10, 45) : 0;
		}
		pose.pushPose();
		to(pose, at, cam);
		face(pose, camera);
		pose.scale(size, size, size);
		part("prime_mark_ring", pose, buffers, LightTexture.FULL_BRIGHT, turn, ring);
		// (on a coin the print would hide the coin)
		if (m.kind != 3) part("prime_mark_core", pose, buffers, LightTexture.FULL_BRIGHT, 0, core);
		pose.popPose();
	}

	/** Through walls, always the same size: where your bomb is, how far, and whether Quiet Life is with you (brighter). */
	private static void marker(PoseStack pose, MultiBufferSource buffers, Camera camera, float partial) {
		Vec3 to = where(mark, partial).add(0, mark.kind == 0 ? 1 : 0.6, 0).subtract(camera.getPosition());
		double far = to.length();
		if (far < 3) return;
		double near = Math.min(far, 40);
		to = to.scale(near / far);
		float s = (float) near * 0.0036f;
		pose.pushPose();
		pose.translate(to.x, to.y, to.z);
		pose.mulPose(camera.rotation());
		pose.scale(s, -s, s);
		Font font = Minecraft.getInstance().font;
		String sign = mark.armed ? "◈" : "◆";
		font.drawInBatch(sign, -font.width(sign) / 2f, -4, quiet ? 0xFFFFE9B0 : 0xFFFF8A4A, false, pose.last().pose(), buffers, Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
		if (far > 8) {
			String way = Math.round(far) + " m";
			font.drawInBatch(way, -font.width(way) / 2f, -15, 0xFFFFD9B8, false, pose.last().pose(), buffers, Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
		}
		pose.popPose();
	}

	/** A coin that landed rattles this long. */
	private static final float RATTLE = 14;

	private static void coin(Coin c, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial, float now) {
		Vec3 at = c.old.lerp(c.at, partial);
		if (at.distanceToSqr(cam) > 96 * 96) return;
		float size = 0.55f * key(now - c.born, 0, 0.5f, 2, 1);
		if (c.over >= 0) size *= c.blown ? key(now - c.over, 0, 1, 1, 1.25f, 2, 0) : key(now - c.over, 0, 1, 3, 0);
		if (size < 0.01f) return;
		pose.pushPose();
		to(pose, at, cam);
		if (c.flying) {
			pose.mulPose(Axis.YP.rotation((float) Mth.atan2(c.v.x, c.v.z)));
			pose.mulPose(Axis.XP.rotationDegrees(-36 * (now - c.born)));
		} else {
			// it comes down on its edge and rattles, flatter and faster, until it lies still
			float flat = Math.min(RATTLE, now - c.landed), left = 1 - flat / RATTLE, round = 70 * flat * (1 + flat / RATTLE);
			pose.translate(0, 0.02 + 0.11 * left * left, 0);
			pose.mulPose(Axis.YP.rotationDegrees(c.id * 47 + round));
			pose.mulPose(Axis.XP.rotationDegrees(38 * left * left));
			pose.mulPose(Axis.YP.rotationDegrees(-round));
			pose.mulPose(Axis.XP.rotationDegrees(90));
		}
		part("coin", pose, buffers, light(at.add(0, 0.2, 0)), 0, size);
		pose.popPose();
	}

	private static void print(Print w, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float now) {
		if (w.at.distanceToSqr(cam) > 96 * 96) return;
		String look;
		float size = 1, t = now - w.born, over = now - w.until, eaten = now - w.eaten;
		if (over >= 0) {
			look = over < 10 ? "warm" : over < 20 ? "cold" : "scorch";
			size = key(over, 60, 1, 66, 0);
		} else if (t < 9) look = t < 2 ? "scorch" : t < 5 ? "cold" : t < 8 ? "warm" : "hot";
		// the Seeker took the heat; it comes back
		else if (eaten < 12) look = eaten < 3 || eaten >= 8 ? "warm" : "cold";
		else {
			float i = (t - 9) % 40;
			look = i < 26 || i >= 29 && i < 33 || i >= 35 ? "hot" : "warm";
		}
		if (size < 0.02f) return;
		Vec3 n = Vec3.atLowerCornerOf(w.side.getNormal());
		pose.pushPose();
		to(pose, w.at.add(n.scale(0.008)), cam);
		// the fingers (-z) go the way they looked, up on a wall; its top (+y) off the surface
		if (w.side.getAxis() == Direction.Axis.Y) {
			pose.mulPose(Axis.YP.rotationDegrees(180 - w.yaw));
			if (w.side == Direction.DOWN) pose.mulPose(Axis.ZP.rotationDegrees(180));
		} else {
			pose.mulPose(Axis.YP.rotation((float) Mth.atan2(n.x, n.z)));
			pose.mulPose(Axis.XP.rotationDegrees(90));
		}
		pose.scale(0.7f, 0.7f, 0.7f);
		// (8, 0, 8) of the model lies on the spot; it shrinks into the palm
		pose.translate(0.5 / 16, 0, 2.3 / 16);
		pose.scale(size, 1, size);
		pose.translate(-8.5 / 16, 0, -10.3 / 16);
		draw("warm_spot_" + look, pose, buffers, look.equals("hot") || look.equals("warm") ? LightTexture.FULL_BRIGHT : light(w.at.add(n.scale(0.3))));
		pose.popPose();
	}

	private static void hand(int id, Hand h, PoseStack pose, MultiBufferSource buffers, Camera camera, float partial, float now) {
		Minecraft mc = Minecraft.getInstance();
		if (!(mc.level.getEntity(id) instanceof LivingEntity e) || e.isInvisible()) return;
		boolean eyes = e == mc.player && mc.getCameraEntity() == e && mc.options.getCameraType().isFirstPerson();
		float yaw = e.getViewYRot(partial), pitch = e.getViewXRot(partial);
		Vec3 look = Vec3.directionFromRotation(pitch, yaw), left = Vec3.directionFromRotation(0, yaw - 90), cam = camera.getPosition();
		Vec3 at = eyes ? cam.add(look.scale(1.15)).add(left.scale(0.32)).add(0, -0.12, 0) : e.getPosition(partial).add(0, e.getBbHeight() * 0.72, 0).add(look).add(left.scale(0.3));
		float ring = 1, turn = 0, hand = 1, x = 1, y = 1, z = 1, up = 0, out = 0, t = now - h.born;
		if (h.caught >= 0) {
			t = now - h.caught;
			ring = key(t, 0, 1, 2, 0.6f, 4, 0.6f, 6, 0);
			hand = key(t, 0, 1, 1, 1.1f, 2, 1, 4, 1, 6, 0);
			x = key(t, 1, 1, 2, 0.72f);
			y = key(t, 1, 1, 2, 0.8f);
			z = key(t, 1, 1, 2, 1.25f);
			out = key(t, 0, 0, 1, -1.5f, 2, 0);
		} else if (h.over >= 0) {
			t = now - h.over;
			ring = key(t, 0, 1, 4, 0);
			hand = key(t, 0, 1, 3, 0);
			up = key(t, 0, 0, 3, -3);
		} else if (t < 5) {
			ring = key(t, 0, 1.5f, 3, 1);
			turn = key(t, 0, -45, 3, 0);
			hand = key(t, 0, 0.3f, 3, 1);
			up = key(t, 0, -3, 3, 0);
		} else turn = 15 * ((int) ((t - 5) / 5) + Math.max(0, (t - 5) % 5 - 4)); // a click every five ticks
		float size = eyes ? 0.5f : 0.75f;
		pose.pushPose();
		to(pose, at, cam);
		pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
		pose.mulPose(Axis.XP.rotationDegrees(-pitch));
		pose.scale(size, size, size);
		part("catch_mark_ring", pose, buffers, LightTexture.FULL_BRIGHT, turn, ring);
		part("catch_mark_hand", pose, buffers, LightTexture.FULL_BRIGHT, 8, 4, 8, up, out, Axis.ZP, 0, hand * x, hand * y, hand * z);
		pose.popPose();
	}

	// ---------------------------------------------------------------
	// The watch of One More Time
	// ---------------------------------------------------------------

	/** How far it has run, on the table's 200 ticks. */
	private static float running(Watch w, float now) {
		return Mth.clamp((w.ticks - (w.until - now)) * 200 / w.ticks, 0, 200);
	}

	/** A hand stands, then jumps on by a tenth, a little too far and back. */
	private static float jump(float t, float step) {
		int k = (int) (t / 20);
		return step * k + key(t - 20 * k, 18, 0, 19, step + 2, 20, step);
	}

	private static int lit(float t) {
		return Mth.clamp((int) ((t + 1) / 20), 0, 10);
	}

	private static void watch(Watch w, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float now) {
		double far = w.at.distanceTo(cam);
		// at your nose it would fill the view
		if (far > 128 || far < 0.6) return;
		float t = running(w, now), born = now - w.born, size = key(born, 0, 0.2f, 4, 1), lid = key(born, 6, 90, 9, -30, 10, -25), minute, hour;
		int lit;
		if (w.back >= 0) {
			float s = Math.min(20, (now - w.back) * 20 / w.backTicks);
			minute = key(s, 0, w.minute, 2, w.minute + 8, 6, w.minute / 2, 12, -540, 20, -1800);
			hour = key(s, 0, w.hour, 20, -360);
			lit = Math.max(0, w.lit - (int) (s * w.lit / 20));
			lid = key(s, 17, -25, 20, 90);
		} else {
			minute = jump(t, 36);
			hour = jump(t, 3);
			lit = lit(t);
		}
		if (w.over >= 0) {
			float s = now - w.over;
			lid = w.back < 0 ? key(s, 0, -25, 3, 90) : 90;
			size *= key(s, 3, 1, 6, 0);
		}
		if (size < 0.02f) return;
		int light = light(w.at);
		pose.pushPose();
		to(pose, w.at.add(0, 0.025 * key(t % 40, 0, 0, 20, 1, 40, 0), 0), cam);
		pose.mulPose(Axis.YP.rotation((float) Mth.atan2(w.at.x - cam.x, w.at.z - cam.z)));
		pose.scale(size, size, size);
		part("time_bomb_case", pose, buffers, light, 0, 1);
		part("time_bomb_lid", pose, buffers, light, 14.3f, 8, 6.4f, 0, 0, Axis.YP, lid, 1, 1, 1);
		part("time_bomb_hour", pose, buffers, light, hour, 1);
		part("time_bomb_minute", pose, buffers, light, minute, 1);
		for (int i = 0; i < 10; i++) part(i < lit ? "time_bomb_charge_on" : "time_bomb_charge_off", pose, buffers, i < lit ? LightTexture.FULL_BRIGHT : light, 36 * i, 1);
		pose.popPose();
	}

	// ---------------------------------------------------------------
	// The bubble: a real sphere, made once
	// ---------------------------------------------------------------

	private static final int ROUND = 24, ROWS = 16;
	private static final float RADIUS = 0.5f, RIM = 0.0275f;
	/** x, y, z, u, v of every corner, four to a face. */
	private static final float[] SPHERE = sphere();
	private static final RenderType FILM = skin("air_bubble"), GLINT = skin("air_bubble_glint"), EDGE = skin("air_bubble_rim");

	private static RenderType skin(String name) {
		return RenderType.entityCutoutNoCull(ResourceLocation.fromNamespaceAndPath("aurapoints", "textures/entity/" + name + ".png"));
	}

	private static float[] sphere() {
		float[] out = new float[ROUND * ROWS * 4 * 5];
		int n = 0;
		for (int row = 0; row < ROWS; row++) for (int col = 0; col < ROUND; col++) for (int i = 0; i < 4; i++) {
			float u = (col + (i == 1 || i == 2 ? 1 : 0)) / (float) ROUND, v = (row + (i >= 2 ? 1 : 0)) / (float) ROWS;
			// the middle of the picture looks to +z, u goes to +x, v = 0 is the top
			double a = (u - 0.5) * Math.PI * 2, b = (0.5 - v) * Math.PI, flat = Math.cos(b);
			out[n++] = (float) (Math.sin(a) * flat);
			out[n++] = (float) Math.sin(b);
			out[n++] = (float) (Math.cos(a) * flat);
			out[n++] = u;
			out[n++] = v;
		}
		return out;
	}

	private static void vertex(VertexConsumer to, PoseStack.Pose pose, float x, float y, float z, float u, float v) {
		to.addVertex(pose, x, y, z).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
	}

	private static void ball(RenderType type, PoseStack pose, MultiBufferSource buffers) {
		VertexConsumer to = buffers.getBuffer(type);
		PoseStack.Pose last = pose.last();
		for (int i = 0; i < SPHERE.length; i += 5) vertex(to, last, SPHERE[i], SPHERE[i + 1], SPHERE[i + 2], SPHERE[i + 3], SPHERE[i + 4]);
	}

	private static void bubble(Bubble b, PoseStack pose, MultiBufferSource buffers, Camera camera, float partial, float now) {
		Vec3 at = b.old.lerp(b.at, partial), cam = camera.getPosition(), way = cam.subtract(at), v = b.at.subtract(b.old);
		double far = way.length();
		if (far > 160) return;
		float t = now - b.born, size = key(t, 0, 0.1f, 5, 1) * key(t % 100, 0, 1, 50, 1.01f, 100, 1), wobble = 1;
		if (b.over >= 0) size *= key(now - b.over, 0, 1, 1, 0.8f, 2, 1.25f, 3, 0);
		else if (b.until - now < 12) {
			// out of time: it draws tight
			size *= key(b.until - now, 0, 0.82f, 12, 1);
			wobble = 2;
		}
		if (size < 0.02f) return;
		// longer the way it goes, and it shivers across that
		float speed = (float) Math.min(1, v.length() / 0.5), shiver = AuraClientConfig.calm() ? 0 : 0.035f * wobble * speed * Mth.sin(now * 1.1f), r = RADIUS * size;
		pose.pushPose();
		to(pose, at, cam);
		pose.pushPose();
		if (speed > 0.05f) {
			pose.mulPose(Axis.YP.rotation((float) Mth.atan2(v.x, v.z)));
			pose.mulPose(Axis.XP.rotation((float) -Mth.atan2(v.y, v.horizontalDistance())));
		}
		pose.scale(r * (1 - 0.03f * speed + shiver), r * (1 - 0.03f * speed - shiver), r * (1 + 0.06f * speed));
		pose.mulPose(Axis.YP.rotationDegrees(now * 1.8f));
		ball(FILM, pose, buffers);
		pose.popPose();
		// the glint and the outline look at you, from wherever you see it
		pose.mulPose(Axis.YP.rotation((float) Mth.atan2(way.x, way.z)));
		pose.mulPose(Axis.XP.rotation((float) -Mth.atan2(way.y, way.horizontalDistance())));
		pose.scale(1 + shiver, 1 - shiver, 1);
		pose.pushPose();
		pose.scale(r * 1.0025f, r * 1.0025f, r * 1.0025f);
		ball(GLINT, pose, buffers);
		pose.popPose();
		if (far > r * 1.15) {
			// the edge you see of a ball is wider the closer you are; never thinner than you can see
			float in = (float) (r * far / Math.sqrt(far * far - r * r)) * 1.02f, out = in + Math.max(r * RIM, (float) far * 0.0012f);
			VertexConsumer to = buffers.getBuffer(EDGE);
			PoseStack.Pose last = pose.last();
			int n = 64;
			for (int i = 0; i < n; i++) {
				float a = Mth.TWO_PI * i / n, c = Mth.TWO_PI * (i + 1) / n;
				vertex(to, last, Mth.cos(a) * in, Mth.sin(a) * in, 0, 0, 0);
				vertex(to, last, Mth.cos(a) * out, Mth.sin(a) * out, 0, 1, 0);
				vertex(to, last, Mth.cos(c) * out, Mth.sin(c) * out, 0, 1, 1);
				vertex(to, last, Mth.cos(c) * in, Mth.sin(c) * in, 0, 0, 1);
			}
		}
		pose.popPose();
	}
}
