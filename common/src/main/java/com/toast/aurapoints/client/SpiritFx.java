package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.ability.SpiritState;
import com.toast.aurapoints.ability.SpiritState.What;
import com.toast.aurapoints.client.SpiritDraw.Figure;
import com.toast.aurapoints.client.SpiritGhosts.Look;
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
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. The Spirit aura as you see it (ability/Spirit, FxPacket.SPIRIT): bodies left standing and the souls out of them, the thread between the two,
 * souls knocked out, mobs that are steered, the ghosts of Last Kill, the lights only you see. The rest has its own file: lanterns client/SpiritLanterns,
 * the replay client/SpiritSeance, the riders client/SpiritHunt, being haunted client/SpiritHaunt, your own screen client/SpiritHud, the camera and the keys
 * client/SpiritView, loops client/SpiritSounds. How a ghost is drawn: client/SpiritGhosts.
 * What lasts is sent again every second and ends here by itself when nothing comes any more.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class SpiritFx {

	private SpiritFx() {
	}

	/** Without word from the server something that lasts is over after this many ticks. */
	private static final int SILENCE = 50;

	/** Somebody out of their body. */
	static final class Out {
		Vec3 at;
		/** Where the soul was the last two ticks. */
		Vec3 soul, soulO;
		float yaw;
		int born, live, ends, total, hit = -100;
		Figure body;
	}

	/** One of the two on the way to the other along the thread. */
	private static final class Pull {
		static final int TICKS = 6;
		int who, born;
		Vec3 from, to;
		/** The body goes to the soul, or the soul goes home. */
		boolean came;
		Figure body;
	}

	/** A soul knocked out of somebody. */
	static final class Struck {
		int born, ends;
		Vec3 way;
	}

	static final class Steer {
		int owner, mob, born, live, ends, over = -1;
		/** Where the hand with the strings is in its rocking, 0..30. */
		float rock;
	}

	private static final class Kill {
		int entity, born, live, ends, gone = -1;
		boolean attacks;
		LivingEntity last;
	}

	static final class Soul {
		int why, born, live, ends, total;
	}

	private static final class Cast {
		int owner, born, ticks;
		Vec3 from, way;
		double range;
		Figure soul;
	}

	private static final class Thrown {
		int born, entity;
		Vec3 from;
		ItemStack item;
	}

	static final Map<Integer, Out> OUT = new HashMap<>();
	private static final List<Pull> PULLS = new ArrayList<>();
	static final Map<Integer, Struck> STRUCK = new HashMap<>();
	static final Map<Integer, Steer> STEERED = new HashMap<>();
	/** Let go a moment ago: the strings are pulled up. */
	private static final List<Steer> LET_GO = new ArrayList<>();
	private static final Map<Integer, Kill> KILLS = new HashMap<>();
	static final Map<Integer, Soul> SOULS = new HashMap<>();
	private static final List<Cast> CASTS = new ArrayList<>();
	private static final List<Thrown> THROWN = new ArrayList<>();
	/** Entity id -> until when you see its outline: Soul Cast, Second Sight. */
	private static final Map<Integer, Integer> REVEALED = new HashMap<>(), SIGHTED = new HashMap<>();
	/** How everybody is drawn who is not as usual, worked out every tick. */
	private static final Map<Integer, Look> LOOKS = new HashMap<>();
	static int clock;
	static double range = 24;
	private static ClientLevel world;

	// ---------------------------------------------------------------
	// Packets
	// ---------------------------------------------------------------

	static double num(String[] p, int i) {
		return Double.parseDouble(p[i]);
	}

	static int whole(String[] p, int i) {
		return Integer.parseInt(p[i]);
	}

	static Vec3 vec(String[] p, int i) {
		return new Vec3(num(p, i), num(p, i + 1), num(p, i + 2));
	}

	public static void onPacket(int owner, String text) {
		try {
			if (text.startsWith("trace,")) {
				SpiritSeance.trace(text);
				return;
			}
			String[] p = text.split(",");
			switch (p[0]) {
				case "out" -> out(owner, p);
				case "bodyhit" -> {
					Out o = OUT.get(owner);
					if (o == null) return;
					o.hit = clock;
					if (o.body != null) o.body.hurtTime = o.body.hurtDuration = 10;
					if (owner == me()) SpiritHud.hurt();
				}
				case "in" -> in(owner, vec(p, 1), whole(p, 4) == 1);
				case "cast" -> cast(owner, p);
				case "punch" -> punch(owner, p);
				case "possess" -> possess(owner, whole(p, 1), whole(p, 2));
				case "kill" -> kill(owner, p);
				case "killgone" -> {
					Kill k = KILLS.get(whole(p, 1));
					if (k != null && k.gone < 0) k.gone = clock;
				}
				case "lantern" -> SpiritLanterns.lantern(owner, p);
				case "lanterngone" -> SpiritLanterns.gone(whole(p, 1), whole(p, 2) == 1);
				case "soul" -> soul(p);
				case "back" -> back(whole(p, 1));
				case "hunt" -> SpiritHunt.hunt(owner, p);
				case "trample" -> SpiritHunt.trample(whole(p, 1));
				case "thrown" -> thrown(p);
				case "reveal" -> {
					for (int i = 2; i < p.length; i++) REVEALED.put(whole(p, i), clock + whole(p, 1));
				}
				case "sight" -> {
					for (int i = 1; i < p.length; i++) if (!p[i].isEmpty()) SIGHTED.put(whole(p, i), clock + 16);
				}
				case "haunt" -> SpiritHaunt.start(whole(p, 1), whole(p, 2), Long.parseLong(p[3]));
				case "stumble" -> SpiritView.stumble(whole(p, 1));
				case "range" -> range = Math.max(1, num(p, 1));
				case "seance" -> {
					gesture(owner, BendingAnimPacket.SPIRIT_SEANCE);
					SpiritSeance.open(p);
				}
				default -> {
				}
			}
		} catch (IllegalArgumentException | ArrayIndexOutOfBoundsException ignored) {
			// not one of ours
		}
	}

	private static int me() {
		var p = Minecraft.getInstance().player;
		return p == null ? -1 : p.getId();
	}

	static Entity entity(int id) {
		var level = Minecraft.getInstance().level;
		return level == null ? null : level.getEntity(id);
	}

	static void gesture(int id, int variant) {
		if (entity(id) instanceof AbstractClientPlayer) ClientAuraState.setBendState(id, BendingAnimPacket.GESTURE, BendingAnimPacket.GESTURE_SPIRIT, variant);
	}

	private static void out(int owner, String[] p) {
		Vec3 at = vec(p, 1);
		int left = whole(p, 6), total = Math.max(1, whole(p, 7));
		Out o = OUT.get(owner);
		boolean fresh = o == null;
		if (fresh) {
			o = new Out();
			// somebody who comes into sight out of their body did not leave it just now
			o.born = left < total - 10 ? clock - 100 : clock;
			OUT.put(owner, o);
			if (o.born == clock) {
				if (!STEERED.containsKey(owner)) gesture(owner, BendingAnimPacket.SPIRIT_LEAVE);
				SpiritDraw.burst(SpiritDraw.MIST, at.add(0, 1, 0), 16, 0.5, 0.03);
			}
		}
		o.at = at;
		o.yaw = (float) num(p, 4);
		o.live = clock + SILENCE;
		o.ends = clock + left;
		o.total = total;
		if (entity(owner) instanceof AbstractClientPlayer who) {
			if (o.body == null || o.body.level() != who.level()) o.body = Figure.of(who);
			// (what they hold stays with the body)
			o.body.dress(who);
			o.body.put(at, o.yaw, 0);
			o.body.setYHeadRot(o.yaw);
			o.body.still();
			if (o.soul == null) o.soul = o.soulO = who.position();
		}
	}

	/** {@code came}: the body came to the soul. */
	private static void in(int owner, Vec3 at, boolean came) {
		Out o = OUT.remove(owner);
		letGo(STEERED.remove(owner));
		if (o == null) return;
		// the mob is let go in the packet right before this one
		Steer steer = null;
		for (Steer s : LET_GO) if (s.owner == owner && clock - s.over <= 2) steer = s;
		Entity e = entity(owner), mob = steer == null ? null : entity(steer.mob);
		// out of the mob, or from where the soul was
		Vec3 soul = mob != null ? mob.position() : o.soul != null ? o.soul : e != null ? e.position() : at;
		gesture(owner, came ? BendingAnimPacket.SPIRIT_COME : BendingAnimPacket.SPIRIT_BACK);
		if (owner == me()) SpiritView.pulled(came ? null : soul, o.at);
		Pull p = new Pull();
		p.who = owner;
		p.born = clock;
		p.from = came ? o.at : soul;
		p.to = came ? soul : o.at;
		p.came = came;
		p.body = o.body;
		if (p.from.distanceToSqr(p.to) > 1) PULLS.add(p);
	}

	private static void cast(int owner, String[] p) {
		gesture(owner, BendingAnimPacket.SPIRIT_CAST);
		Cast c = new Cast();
		c.owner = owner;
		c.from = vec(p, 1);
		c.way = vec(p, 4).normalize();
		c.range = num(p, 7);
		c.ticks = Mth.clamp(whole(p, 8), 4, 40);
		c.born = clock;
		if (entity(owner) instanceof AbstractClientPlayer who) c.soul = Figure.of(who);
		CASTS.add(c);
	}

	/** As long as the fist is seen; whoever has no more than that is not knocked out. */
	private static final int BLOW = 9;

	private static void punch(int owner, String[] p) {
		gesture(owner, BendingAnimPacket.SPIRIT_PUNCH);
		int id = whole(p, 1), ticks = whole(p, 5);
		Vec3 way = vec(p, 2);
		if (!(entity(id) instanceof LivingEntity e)) return;
		Vec3 at = e.position().add(0, e.getBbHeight() * 0.6, 0);
		Vec3 flat = new Vec3(way.x, 0, way.z);
		flat = flat.lengthSqr() < 1.0e-4 ? new Vec3(0, 0, 1) : flat.normalize();
		// what flies out on the far side
		for (int i = 0; i < 14; i++) {
			var r = e.getRandom();
			Vec3 v = flat.scale(0.18 + 0.2 * r.nextDouble()).add(r.nextGaussian() * 0.04, r.nextGaussian() * 0.05, r.nextGaussian() * 0.04);
			SpiritDraw.mote(i % 3 == 0 ? SpiritDraw.WISP : SpiritDraw.MIST, at.x + flat.x * 0.3, at.y, at.z + flat.z * 0.3, v.x, v.y, v.z);
		}
		if (id == me()) SpiritHud.struck(ticks);
		Struck s = new Struck();
		s.born = clock;
		s.ends = clock + Math.max(BLOW, ticks);
		s.way = flat;
		STRUCK.put(id, s);
	}

	private static void possess(int owner, int mob, int left) {
		if (left <= 0) {
			letGo(STEERED.remove(owner));
			return;
		}
		Steer s = STEERED.get(owner);
		if (s == null || s.mob != mob) {
			s = new Steer();
			s.owner = owner;
			s.mob = mob;
			s.born = clock;
			STEERED.put(owner, s);
			gesture(owner, BendingAnimPacket.SPIRIT_POSSESS);
			Entity e = entity(mob);
			if (e != null) SpiritDraw.shed(SpiritDraw.MIST, e, 16, 0.03, 0.03);
		}
		s.live = clock + SILENCE;
		s.ends = clock + left;
	}

	private static void letGo(Steer s) {
		if (s == null) return;
		s.over = clock;
		LET_GO.add(s);
	}

	private static void kill(int owner, String[] p) {
		Kill k = KILLS.get(whole(p, 1));
		int left = whole(p, 4), total = whole(p, 5);
		if (k == null) {
			k = new Kill();
			k.born = left < total - 10 ? clock - 100 : clock;
			KILLS.put(whole(p, 1), k);
			if (k.born == clock) gesture(owner, BendingAnimPacket.SPIRIT_RAISE);
		}
		k.entity = whole(p, 2);
		k.attacks = p[6].equals("1");
		k.live = clock + SILENCE;
		k.ends = clock + left;
	}

	private static void soul(String[] p) {
		int id = whole(p, 1), left = whole(p, 3);
		Soul s = SOULS.get(id);
		if (left <= 0) {
			SOULS.remove(id);
			return;
		}
		if (s == null) {
			s = new Soul();
			s.born = clock;
			SOULS.put(id, s);
			Entity e = entity(id);
			if (e != null) SpiritDraw.shed(SpiritDraw.WISP, e, 10, 0.02, 0.04);
		}
		s.why = whole(p, 2);
		s.live = clock + SILENCE;
		s.ends = clock + left;
		s.total = Math.max(1, whole(p, 4));
	}

	/** They live again. */
	private static void back(int id) {
		SOULS.remove(id);
		Entity e = entity(id);
		if (e == null) return;
		SpiritDraw.ring(SpiritDraw.MIST, e.position().add(0, 0.2, 0), 26, 1.8, -0.11);
		SpiritDraw.ring(ParticleTypes.END_ROD, e.position().add(0, 0.4, 0), 12, 1.2, 0.06);
		if (id == me()) SpiritHud.alive();
	}

	private static void thrown(String[] p) {
		Thrown t = new Thrown();
		t.born = clock;
		t.from = vec(p, 1);
		t.entity = whole(p, 4);
		t.item = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(p[5])));
		if (t.item.isEmpty()) return;
		THROWN.add(t);
		SpiritDraw.burst(SpiritDraw.MIST, t.from, 6, 0.3, 0.02);
	}

	// ---------------------------------------------------------------
	// What the mixins ask
	// ---------------------------------------------------------------

	/** How this one is drawn, null = as always. */
	static Look look(Entity e) {
		return LOOKS.isEmpty() ? null : LOOKS.get(e.getId());
	}

	/** EntityRenderDispatcherMixin: not drawn at all right now. */
	public static boolean hidden(Entity e) {
		if (SpiritGhosts.drawing()) return false;
		int id = e.getId();
		if (!STEERED.isEmpty()) {
			// your eyes are in its head
			if (SpiritView.eyesIn(id)) return true;
			// whoever steers is not beside their body
			if (STEERED.containsKey(id) && OUT.containsKey(id)) return true;
		}
		// what is left of it is drawn by hand while it fades
		for (Kill k : KILLS.values()) if (k.gone >= 0 && k.entity == id) return true;
		// it is on its way, its body still stands there
		for (Pull p : PULLS) if (p.who == id && !p.came) return true;
		return false;
	}

	/** LivingEntityRendererMixin: 1 = nobody is in this body; it hangs. */
	public static float limp(LivingEntity e, float partial) {
		if (SpiritGhosts.drawing()) return 0;
		if (e instanceof Figure f) return Mth.lerp(partial, f.limpO, f.limp);
		if (STRUCK.isEmpty() && STEERED.isEmpty()) return 0;
		Struck s = STRUCK.get(e.getId());
		if (s != null && s.ends - s.born > BLOW) return Math.min(SpiritDraw.ease((clock + partial - s.born) / 4), SpiritDraw.ease((s.ends - clock - partial) / 4));
		Steer st = STEERED.get(e.getId());
		return st == null || OUT.containsKey(e.getId()) ? 0 : SpiritDraw.ease((clock + partial - st.born - 4) / 6);
	}

	/** Your own view of them: an outline through walls. */
	public static boolean outlined(Entity e) {
		return !REVEALED.isEmpty() && REVEALED.containsKey(e.getId()) || !SIGHTED.isEmpty() && SIGHTED.containsKey(e.getId());
	}

	// ---------------------------------------------------------------
	// Ticks
	// ---------------------------------------------------------------

	static void clear() {
		OUT.clear();
		PULLS.clear();
		STRUCK.clear();
		STEERED.clear();
		LET_GO.clear();
		KILLS.clear();
		SOULS.clear();
		CASTS.clear();
		THROWN.clear();
		REVEALED.clear();
		SIGHTED.clear();
		LOOKS.clear();
		SpiritState.clearClient();
		SpiritLanterns.clear();
		SpiritSeance.clear();
		SpiritHunt.clear();
		SpiritHaunt.clear();
		SpiritView.clear();
		SpiritHud.clear();
		SpiritSounds.clear();
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != world) {
			// another dimension, another server, or none
			world = mc.level;
			clear();
			if (world == null) SpiritGhosts.clear();
		}
		if (mc.level == null || mc.player == null || mc.isPaused()) return;
		clock++;
		OUT.values().removeIf(o -> clock >= o.live);
		STEERED.values().removeIf(s -> clock >= s.live);
		STRUCK.entrySet().removeIf(en -> {
			if (clock < en.getValue().ends) return false;
			Entity e = entity(en.getKey());
			if (e != null) SpiritDraw.shed(SpiritDraw.MIST, e, 10, 0.02, 0.01);
			return true;
		});
		SOULS.values().removeIf(s -> clock >= s.live);
		PULLS.removeIf(p -> clock - p.born > Pull.TICKS);
		CASTS.removeIf(c -> clock - c.born > c.ticks);
		REVEALED.values().removeIf(until -> clock >= until);
		SIGHTED.values().removeIf(until -> clock >= until);
		KILLS.values().removeIf(k -> k.gone >= 0 && clock - k.gone > FADE);
		for (Kill k : KILLS.values()) {
			if (entity(k.entity) instanceof LivingEntity e) k.last = e;
			if (k.gone < 0 && (clock >= k.live || k.last != null && entity(k.entity) == null)) k.gone = clock;
			if (k.gone < 0 && k.last != null) {
				int age = clock - k.born;
				// it comes up through the ground
				if (age < RISE) SpiritDraw.ring(age % 2 == 0 ? SpiritDraw.MIST : SpiritDraw.WISP, k.last.position().add(0, 0.1, 0), 5, k.last.getBbWidth() * 0.7, 0.01);
				else if (age % 5 == 0) SpiritDraw.shed(SpiritDraw.MIST, k.last, 1, 0.01, 0.02);
			} else if (k.last != null && clock - k.gone < 8) SpiritDraw.shed(SpiritDraw.MIST, k.last, 3, 0.01, 0.06);
		}
		THROWN.removeIf(t -> clock - t.born > FLIGHT);
		OUT.forEach(SpiritFx::tickOut);
		for (Cast c : CASTS) {
			Vec3 at = along(c, 1);
			SpiritDraw.burst(clock % 2 == 0 ? SpiritDraw.MIST : SpiritDraw.WISP, at, 3, 0.3, 0.01);
		}
		LET_GO.removeIf(s -> clock - s.over > 8);
		for (Steer s : STEERED.values()) {
			if (SpiritView.eyesIn(s.mob) || !(entity(s.mob) instanceof LivingEntity e)) continue;
			if (clock % 4 == 0) SpiritDraw.shed(SpiritDraw.MIST, e, 1, 0.01, 0.02);
			// it plays faster while the mob walks
			s.rock = (s.rock + (e.walkAnimation.speed() > 0.1f ? 1 : 0.34f)) % 30;
		}
		SpiritLanterns.tick();
		SpiritSeance.tick();
		SpiritHunt.tick();
		SpiritHaunt.tick();
		SpiritView.tick();
		SpiritSounds.tick();
		looks();
		flags();
	}

	private static void tickOut(int id, Out o) {
		if (o.body != null) {
			Figure b = o.body;
			b.limpO = b.limp;
			// it takes a moment until it knows
			b.limp = SpiritDraw.ease((clock - o.born - 2) / 7f);
			b.tickCount++;
			if (b.hurtTime > 0) b.hurtTime--;
		}
		Entity e = entity(id);
		if (e == null) return;
		o.soulO = o.soul == null ? e.position() : o.soul;
		o.soul = e.position();
		if (STEERED.containsKey(id)) return;
		boolean own = id == me() && Minecraft.getInstance().options.getCameraType().isFirstPerson();
		// wisps come off behind it, more the faster it goes
		Vec3 v = o.soul.subtract(o.soulO);
		if (!own && (clock % 3 == 0 || v.lengthSqr() > 0.02)) {
			var r = e.getRandom();
			SpiritDraw.mote(r.nextInt(4) == 0 ? SpiritDraw.WISP : SpiritDraw.MIST, e.getRandomX(0.4), e.getY() + 0.15 + r.nextDouble() * 0.9, e.getRandomZ(0.4), -v.x * 0.2, 0.01, -v.z * 0.2);
		}
	}

	private static final int RISE = 13, FADE = 12, FLIGHT = 9;

	private static void looks() {
		LOOKS.clear();
		for (int id : OUT.keySet()) LOOKS.put(id, new Look(SpiritGhosts.SOUL, true, false));
		for (Kill k : KILLS.values()) {
			if (k.gone >= 0) continue;
			int age = clock - k.born, left = k.ends - clock;
			float there = Math.min(1, age / (float) RISE);
			// one that only scares is thinner
			int full = k.attacks ? 11 : SpiritGhosts.SOUL;
			// right before your eyes you look through it
			Minecraft mc = Minecraft.getInstance();
			Entity e = entity(k.entity);
			if (e != null && mc.options.getCameraType().isFirstPerson() && e.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition()) < 3.2 * 3.2) full = SpiritGhosts.THIN;
			// about to go: it flickers
			LOOKS.put(k.entity, new Look(there < 1 ? SpiritGhosts.level(there * full / 16) : left < 30 && left / 3 % 2 == 0 ? SpiritGhosts.THIN : full, false, false));
		}
		SOULS.forEach((id, s) -> {
			int left = s.ends - clock;
			boolean fights = s.why == 2;
			LOOKS.put(id, new Look(left < 30 && left / 3 % 2 == 0 ? SpiritGhosts.THIN : fights ? 11 : SpiritGhosts.SOUL, !fights, false));
		});
	}

	/** ability/SpiritState, for the code both sides share: written anew every tick, so nobody who went out of sight stays in it. */
	private static void flags() {
		SpiritState.clearClient();
		for (int id : OUT.keySet()) flag(id, What.SOUL);
		for (int id : STEERED.keySet()) {
			flag(id, What.SOUL);
			flag(id, What.POSSESSING);
		}
		for (int id : SOULS.keySet()) flag(id, What.GHOST);
		for (int id : SpiritHunt.riders()) flag(id, What.HUNT);
	}

	private static void flag(int id, What what) {
		Entity e = entity(id);
		if (e != null) SpiritState.set(e, what, true);
	}

	// ---------------------------------------------------------------
	// Drawing
	// ---------------------------------------------------------------

	private static boolean idle() {
		return OUT.isEmpty() && PULLS.isEmpty() && STRUCK.isEmpty() && STEERED.isEmpty() && LET_GO.isEmpty() && KILLS.isEmpty() && SOULS.isEmpty() && CASTS.isEmpty() && THROWN.isEmpty() && REVEALED.isEmpty() && SIGHTED.isEmpty()
				&& SpiritLanterns.idle() && SpiritSeance.idle() && SpiritHunt.idle() && SpiritHaunt.idle();
	}

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || idle()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.level != world) return;
		Camera camera = event.getCamera();
		Vec3 cam = camera.getPosition();
		float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false), now = clock + partial;
		PoseStack pose = event.getPoseStack();
		MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
		OUT.forEach((id, o) -> left(id, o, pose, buffers, camera, partial, now));
		for (Pull p : PULLS) pull(p, pose, buffers, cam, partial, now);
		STRUCK.forEach((id, s) -> struck(id, s, pose, buffers, cam, partial, now));
		for (Steer s : STEERED.values()) steered(s, pose, buffers, camera, partial, now);
		for (Steer s : LET_GO) if (entity(s.mob) instanceof LivingEntity e && e.distanceToSqr(cam) > 9) steered(s, pose, buffers, camera, partial, now);
		for (Kill k : KILLS.values()) if (k.gone >= 0 && k.last != null && k.last.level() == mc.level) fading(k, pose, buffers, cam, partial, now);
		for (Cast c : CASTS) flying(c, pose, buffers, cam, partial, now);
		for (Thrown t : THROWN) thrown(t, pose, buffers, cam, partial, now);
		SpiritLanterns.render(pose, buffers, camera, partial, now);
		SpiritSeance.render(pose, buffers, camera, partial, now);
		SpiritHunt.render(pose, buffers, camera, partial, now);
		SpiritHaunt.render(pose, buffers, camera, partial, now);
		if (!mc.options.hideGui) signs(pose, buffers, camera, partial);
		buffers.endBatch();
	}

	/** The body where it was left, the thread, and for its owner the way back. */
	private static void left(int id, Out o, PoseStack pose, MultiBufferSource buffers, Camera camera, float partial, float now) {
		Vec3 cam = camera.getPosition();
		if (o.at.distanceToSqr(cam) > 128 * 128) return;
		if (o.body != null && !SpiritDraw.inTheWay(o.at, 1.8, cam, 0.95)) SpiritDraw.figure(o.body, cam, partial, pose, buffers);
		Steer s = STEERED.get(id);
		Entity soul = entity(s == null ? id : s.mob);
		if (soul == null) return;
		Vec3 to = soul.getPosition(partial).add(0, soul.getBbHeight() * 0.62, 0).subtract(soul.getViewVector(partial).multiply(1, 0, 1).scale(0.2)), from = o.at.add(0, 1.2, 0);
		// it grows out of the body when you leave
		thread(from, from.lerp(to, SpiritDraw.ease((now - o.born) / 5)), 1 - (now - o.hit) / 10, pose, buffers, cam, now);
	}

	/** How long one piece of the thread is, in blocks, before it is stretched. */
	private static final double PIECE = 1;

	/** Slack and waving near the body, straight and shivering at the end of it. {@code jerk} above 0: something hit the body. */
	private static void thread(Vec3 from, Vec3 to, float jerk, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float now) {
		double far = from.distanceTo(to);
		if (far < 0.4) return;
		float tight = (float) Mth.clamp(far / range, 0, 1), slack = 1 - tight;
		int n = Mth.clamp((int) Math.ceil(far / PIECE), 2, 64);
		Vec3 way = to.subtract(from).normalize(), side = Math.abs(way.y) > 0.95 ? new Vec3(1, 0, 0) : way.cross(new Vec3(0, 1, 0)).normalize();
		double sag = slack * slack * Math.min(0.8, far * 0.14), wave = AuraClientConfig.calm() ? 0 : 0.16 * slack + 0.025 * Math.max(0, tight - 0.8) / 0.2 + 0.2 * Math.max(0, jerk);
		float beat = tight > 0.8f ? 2.6f : 0.16f;
		if (jerk > 0) beat = 2.2f;
		Vec3 last = from;
		for (int i = 1; i <= n; i++) {
			float t = i / (float) n, belly = 4 * t * (1 - t);
			Vec3 next = from.lerp(to, t).add(0, -sag * belly, 0).add(side.scale(wave * belly * Mth.sin(t * 7 - now * beat))).add(0, wave * 0.6 * belly * Mth.cos(t * 5 - now * beat * 0.8f), 0);
			// never across your own eyes
			if (last.distanceToSqr(cam) > 1.2 && next.distanceToSqr(cam) > 1.2) {
				Vec3 d = next.subtract(last);
				pose.pushPose();
				pose.translate(last.x - cam.x, last.y - cam.y, last.z - cam.z);
				pose.mulPose(new Quaternionf().rotationTo(0, 1, 0, (float) d.x, (float) d.y, (float) d.z));
				// all pieces turn alike, so the strands stay joined; thinner the harder it is pulled
				pose.mulPose(Axis.YP.rotationDegrees(now * 9 % 360));
				float thick = tight > 0.8f ? 0.68f + 0.12f * Mth.sin(now * Mth.TWO_PI / 10) : 1 - 0.25f * tight;
				pose.scale(thick, (float) d.length() * 1.02f, thick);
				pose.translate(0, 0.5, 0);
				SpiritDraw.model("body_thread", pose, buffers, LightTexture.FULL_BRIGHT);
				pose.popPose();
			}
			last = next;
		}
	}

	private static void pull(Pull p, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial, float now) {
		float t = Mth.clamp((now - p.born) / Pull.TICKS, 0, 1), gone = t * t;
		Entity e = entity(p.who);
		if (e == null) return;
		Vec3 up = new Vec3(0, 1.1, 0), here = p.from.lerp(p.to, gone);
		// the thread is what pulls
		if (t < 0.95f) thread(p.to.add(up), here.add(up), 0.5f, pose, buffers, cam, now);
		Vec3 way = p.to.subtract(p.from);
		float yaw = (float) (Mth.atan2(-way.x, way.z) * Mth.RAD_TO_DEG);
		if (p.came) {
			// dragged feet last
			if (p.body == null) return;
			if (SpiritDraw.inTheWay(here, 1.8, cam, 1.3)) return;
			p.body.limp = p.body.limpO = 1;
			p.body.put(here, yaw + 180, 0);
			SpiritDraw.figure(p.body, cam, partial, pose, buffers);
			return;
		}
		if (!(e instanceof AbstractClientPlayer who)) return;
		// (your own eyes are on the way into it)
		if (p.body != null && !SpiritDraw.inTheWay(p.to, 1.8, cam, 2)) SpiritDraw.figure(p.body, cam, partial, pose, buffers);
		// three of it, each a little behind the other
		for (int i = 0; i < 3; i++) {
			float back = Mth.clamp(t - i * 0.13f, 0, 1);
			Vec3 at = p.from.lerp(p.to, back * back);
			if (SpiritDraw.inTheWay(at, 1.8, cam, 1.6)) continue;
			SpiritGhosts.draw(who, at.x - cam.x, at.y - cam.y, at.z - cam.z, partial, pose, buffers, new Look(i == 0 ? SpiritGhosts.SOUL : i == 1 ? 6 : 4, true, false));
		}
	}

	/** Their soul behind them; it hangs there and is drawn back in. */
	private static void struck(int id, Struck s, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial, float now) {
		if (!(entity(id) instanceof LivingEntity e) || !e.isAlive() || e.isInvisible()) return;
		fist(s, e, pose, buffers, cam, partial, now);
		// (bosses keep theirs)
		if (s.ends - s.born <= BLOW) return;
		float t = now - s.born, all = s.ends - s.born, out = t < 4 ? 1 - (1 - t / 4) * (1 - t / 4) : 1 - SpiritDraw.ease((t - 4) / Math.max(1, all - 4)) * 0.55f;
		if (t > all - 5) out *= Mth.clamp((all - t) / 5, 0, 1);
		if (out < 0.04f) return;
		double far = (1.1 + e.getBbWidth() * 0.9) * out;
		Vec3 at = e.getPosition(partial).add(s.way.scale(far)).add(0, 0.12 + 0.07 * Mth.sin(now * 0.13f), 0);
		if (SpiritDraw.inTheWay(at, e.getBbHeight(), cam, 1.1)) return;
		pose.pushPose();
		pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
		// knocked over backwards, it rights itself
		Vec3 axis = new Vec3(s.way.z, 0, -s.way.x);
		pose.mulPose(new Quaternionf().rotateAxis(0.6f * out, (float) axis.x, 0, (float) axis.z));
		SpiritGhosts.draw(e, 0, 0, 0, partial, pose, buffers, new Look(SpiritGhosts.SOUL, true, false));
		pose.popPose();
	}

	/** The cross with the strings hangs over its head and rocks like a hand that plays them (spirit_fx ANIMATION.md, possess_mark). */
	private static void steered(Steer s, PoseStack pose, MultiBufferSource buffers, Camera camera, float partial, float now) {
		if (SpiritView.eyesIn(s.mob) || !(entity(s.mob) instanceof LivingEntity e) || e.isInvisible()) return;
		Vec3 cam = camera.getPosition(), at = e.getPosition(partial).add(0, e.getBbHeight() - 0.3, 0);
		if (at.distanceToSqr(cam) > 64 * 64) return;
		float t = now - s.born, size = Mth.clamp(0.8f * e.getBbWidth(), 0.6f, 1.4f), xz = 1, y = 1, up, rx = 0, rz = 0;
		if (s.over >= 0) {
			float g = now - s.over;
			up = SpiritDraw.key(g, 0, 0, 2, -1, 8, 18);
			xz = SpiritDraw.key(g, 2, 1, 8, 0.2f);
			y = SpiritDraw.key(g, 2, 1, 8, 1.4f);
		} else if (t < 9) {
			up = SpiritDraw.key(t, 0, 16, 5, -1.5f, 9, 0);
			xz = SpiritDraw.key(t, 0, 0.4f, 5, 1);
			y = SpiritDraw.key(t, 0, 0.4f, 5, 1.1f, 9, 1);
		} else {
			float i = s.rock;
			rx = SpiritDraw.key(i, 0, 0, 8, 7, 15, 0, 23, -7, 30, 0);
			rz = SpiritDraw.key(i, 0, 9, 8, 0, 15, -9, 23, 0, 30, 9);
			up = SpiritDraw.key(i, 0, 0, 8, 1, 15, 0, 23, 1, 30, 0);
		}
		pose.pushPose();
		pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
		pose.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot)));
		pose.scale(size, size, size);
		SpiritDraw.part("possess_mark", pose, buffers, LightTexture.FULL_BRIGHT, 8, 13, 8, up, rx, 0, rz, xz, y, xz);
		pose.popPose();
	}

	/** The blow itself: it was a tick or two under way when the server says it hit (soul_fist, "punch"). */
	private static void fist(Struck s, LivingEntity e, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial, float now) {
		float t = now - s.born + 3;
		if (t >= 12) return;
		Vec3 at = e.getPosition(partial).add(0, e.getBbHeight() * 0.62, 0);
		if (at.distanceToSqr(cam) < 1.6 * 1.6) return;
		float xy = SpiritDraw.key(t, 2, 1, 4, 0.92f, 5, 1.18f, 7, 1, 12, 0), z = SpiritDraw.key(t, 2, 1, 4, 1.3f, 5, 0.8f, 7, 1, 12, 0), along = SpiritDraw.key(t, 2, 17, 4, -14, 5, -14, 12, -22);
		pose.pushPose();
		pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
		pose.mulPose(Axis.YP.rotation((float) Mth.atan2(-s.way.x, -s.way.z)));
		pose.scale(1.2f, 1.2f, 1.2f);
		pose.translate(0, -0.5f, along / 16);
		SpiritDraw.part("soul_fist", pose, buffers, LightTexture.FULL_BRIGHT, 8, 8, 11.6f, 0, 0, 0, SpiritDraw.key(t, 2, -70, 4, 0), xy, xy, z);
		pose.popPose();
	}

	private static void fading(Kill k, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial, float now) {
		float t = (now - k.gone) / FADE;
		if (t >= 1) return;
		Vec3 at = k.last.getPosition(1).add(0, 0.5 * t * t, 0).subtract(cam);
		SpiritGhosts.draw(k.last, at.x, at.y, at.z, 1, pose, buffers, new Look(SpiritGhosts.level(0.6f * (1 - t)), false, false));
	}

	/** How far the soul has got. */
	private static Vec3 along(Cast c, float partial) {
		float t = Mth.clamp((clock + partial - 1 - c.born) / c.ticks, 0, 1);
		return c.from.add(c.way.scale(c.range * t));
	}

	/** Head first through everything in the way. */
	private static void flying(Cast c, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial, float now) {
		if (c.soul == null) return;
		float yaw = (float) (Mth.atan2(-c.way.x, c.way.z) * Mth.RAD_TO_DEG), down = (float) (-Mth.atan2(c.way.y, c.way.horizontalDistance()) * Mth.RAD_TO_DEG);
		Vec3 head = along(c, partial);
		if (head.subtract(c.from).dot(c.way) > 0.3 && head.distanceToSqr(cam) > 2.6 * 2.6) {
			pose.pushPose();
			pose.translate(head.x - cam.x, head.y - cam.y, head.z - cam.z);
			pose.mulPose(Axis.YP.rotationDegrees(-yaw));
			pose.mulPose(Axis.XP.rotationDegrees(80 + down));
			pose.translate(0, -0.9, 0);
			c.soul.put(head, 0, -70);
			SpiritGhosts.draw(c.soul, 0, 0, 0, partial, pose, buffers, new Look(SpiritGhosts.SOUL, true, false));
			pose.popPose();
		}
		// two wisps are drawn along behind it (soul_wisp, "flies")
		Vec3 side = new Vec3(-c.way.z, 0, c.way.x);
		for (int i = 0; i < 2; i++) {
			Vec3 at = head.subtract(c.way.scale(1.9 + i)).add(side.scale((i == 0 ? 0.55 : -0.5) + 0.12 * Mth.sin(now * 0.4f + i * 2)));
			if (at.subtract(c.from).dot(c.way) < 0.3 || at.distanceToSqr(cam) < 2.6 * 2.6) continue;
			pose.pushPose();
			pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
			pose.mulPose(Axis.YP.rotationDegrees(180 - yaw));
			pose.mulPose(Axis.XP.rotationDegrees(-50 - down));
			pose.scale(0.72f, 0.9f, 0.72f);
			SpiritDraw.model("soul_wisp", pose, buffers, LightTexture.FULL_BRIGHT);
			pose.popPose();
		}
	}

	/** Poltergeist: picked up by nobody, it turns over once and flies. */
	private static void thrown(Thrown t, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial, float now) {
		Entity e = entity(t.entity);
		if (e == null) return;
		float age = now - t.born, go = Mth.clamp((age - 2) / (FLIGHT - 2), 0, 1);
		Vec3 to = e.getPosition(partial).add(0, e.getBbHeight() * 0.6, 0), at = t.from.lerp(to, go * go).add(0, 0.35 * SpiritDraw.ease(age / 3) * (1 - go), 0);
		if (at.distanceToSqr(cam) < 0.8) return;
		pose.pushPose();
		pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
		pose.mulPose(Axis.YP.rotationDegrees(now * 24));
		pose.mulPose(Axis.XP.rotationDegrees(now * 31));
		pose.scale(1.1f, 1.1f, 1.1f);
		Minecraft mc = Minecraft.getInstance();
		mc.getItemRenderer().renderStatic(t.item, net.minecraft.world.item.ItemDisplayContext.GROUND, SpiritDraw.light(at), net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, pose, buffers, mc.level, 0);
		pose.popPose();
	}

	/** Through everything: your body with the way to it, and whoever your soul has seen (shader packs may not show outlines). */
	private static void signs(PoseStack pose, MultiBufferSource buffers, Camera camera, float partial) {
		Out o = OUT.get(me());
		if (o != null) {
			Vec3 at = o.at.add(0, 2.35, 0);
			double far = at.distanceTo(camera.getPosition());
			SpiritDraw.sign(pose, buffers, camera, at, 1.15f, "◆", clock - o.hit < 10 ? 0xFFFF6A5E : 0xFFBFF5E6, far > 6 ? Math.round(far) + " m" : null, 0xFFE6FFF8);
		}
		for (int id : REVEALED.keySet()) eye(id, "◇", pose, buffers, camera, partial);
		for (int id : SIGHTED.keySet()) if (!REVEALED.containsKey(id)) eye(id, "◦", pose, buffers, camera, partial);
	}

	private static void eye(int id, String sign, PoseStack pose, MultiBufferSource buffers, Camera camera, float partial) {
		Entity e = entity(id);
		if (e != null && e.isAlive()) SpiritDraw.sign(pose, buffers, camera, e.getPosition(partial).add(0, e.getBbHeight() + 0.4, 0), 0.8f, sign, 0xFF000000 | SpiritGhosts.PALE, null, 0);
	}
}
