package com.toast.aurapoints.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.config.AuraClientConfig;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. The rolling moon: it gets covered in torn pieces of the ground it rolls over. They are copies made from the blocks' own textures
 * (assets/aurapoints/gravity/rolling_shapes.json has their shapes), the world itself is only read. Pieces that hold are baked into one list of
 * corners per group and only turned with the moon; pieces that fall are moved one by one, never many at a time.
 */
final class GravityRoll {

	private GravityRoll() {
	}

	/** Where the moon model's rock ends, in its pixels; the packet's size is this in blocks. */
	private static final float ROCK = 8.4f;
	/** Position 12, uv 8, normal 3, tint 1. */
	private static final int QUAD = 24;
	private static final int FALLS_APART = 40;

	/** One torn piece round its own middle, in the moon's pixels. */
	private record Piece(float[] quads, Quaternionf turn, Vector3f at, boolean big) {
	}

	/** What one spot of the ground left on it. */
	private static final class Group {
		final List<Piece> pieces = new ArrayList<>();
		float[] baked;
		final Vector3f out = new Vector3f();
		int born = GravityFx.clock, pressed = GravityFx.clock, sunk;
	}

	private static final class Roll {
		Vec3 at, atO, target;
		Vec3 dir;
		double size, sizeO, wants;
		int steps, live, gone = -1, born = GravityFx.clock, next;
		final Quaternionf turn = new Quaternionf(), turnO = new Quaternionf();
		final Deque<Group> groups = new ArrayDeque<>();
	}

	/** A piece on its own: it falls, bounces, lies there and shrinks. */
	private static final class Loose {
		final float[] quads;
		final Quaternionf turn, turnO, spin;
		Vec3 at, atO, v;
		final float size;
		final int born = GravityFx.clock, life;
		boolean lies;

		Loose(float[] quads, Quaternionf turn, Vec3 at, Vec3 v, float size, int life) {
			this.quads = quads;
			this.turn = turn;
			this.turnO = new Quaternionf(turn);
			this.at = this.atO = at;
			this.v = v;
			this.size = size;
			this.life = life;
			var r = random();
			spin = new Quaternionf().rotateXYZ((r.nextFloat() - 0.5f) * 0.8f, (r.nextFloat() - 0.5f) * 0.5f, (r.nextFloat() - 0.5f) * 0.8f);
		}
	}

	private static final Map<Integer, Roll> ROLLS = new HashMap<>();
	private static final List<Loose> LOOSE = new ArrayList<>();

	static void clear() {
		ROLLS.clear();
		LOOSE.clear();
	}

	static boolean idle() {
		return ROLLS.isEmpty() && LOOSE.isEmpty();
	}

	private static RandomSource random() {
		return level().random;
	}

	private static ClientLevel level() {
		return Minecraft.getInstance().level;
	}

	private static int most(int full, int reduced, int minimal) {
		return switch (AuraClientConfig.effectLevel()) {
			case FULL -> full;
			case REDUCED -> reduced;
			case MINIMAL -> minimal;
		};
	}

	// ---------------------------------------------------------------
	// Packets
	// ---------------------------------------------------------------

	static void roll(int id, Vec3 at, Vec3 dir, double size, int left) {
		if (left <= 0) {
			end(id, at, size);
			return;
		}
		Roll r = ROLLS.get(id);
		if (r != null && r.gone >= 0) return;
		if (r == null) {
			ROLLS.put(id, r = new Roll());
			r.at = r.atO = at;
			r.size = r.sizeO = size;
		}
		r.target = at;
		r.steps = 2;
		if (dir.horizontalDistanceSqr() > 1.0e-6) r.dir = dir.multiply(1, 0, 1).normalize();
		r.wants = Math.max(0.2, size);
		r.live = GravityFx.clock + Math.min(left + 10, 40);
	}

	static void end(int id, Vec3 at, double size) {
		Roll r = ROLLS.get(id);
		if (r == null || r.gone >= 0) return;
		r.at = at;
		r.gone = GravityFx.clock;
		int most = most(110, 50, 20), n = 0;
		for (Iterator<Group> it = r.groups.descendingIterator(); it.hasNext() && n < most; ) for (Piece p : it.next().pieces) {
			if (n++ >= most) break;
			Vec3 out = way(r, p.at);
			loose(r, p, out.scale(0.06 + 0.1 * random().nextFloat()).add(r.dir == null ? Vec3.ZERO : r.dir.scale(0.05)).add(0, 0.05 + 0.08 * random().nextFloat(), 0), FALLS_APART);
		}
		r.groups.clear();
		debris(at, r.size * 0.8, 8);
	}

	/** Pieces of the ground at a spot fly up from it. */
	static void debris(Vec3 at, double spread, int n) {
		n = most(n, n / 2, n / 4);
		for (int i = 0; i < n; i++) {
			double a = random().nextDouble() * Math.PI * 2, far = spread * Math.sqrt(random().nextDouble());
			Vec3 from = at.add(Math.cos(a) * far, 0.4, Math.sin(a) * far);
			BlockPos p = under(from);
			if (p == null) continue;
			boolean big = i % 3 != 0;
			float[] q = bake(p, big ? "clod" : "crumb", 1);
			if (q == null) continue;
			float s = (big ? 0.7f : 0.9f) * (0.7f + 0.6f * random().nextFloat()) / 16;
			LOOSE.add(new Loose(q, any(), from, new Vec3(Math.cos(a) * (0.08 + 0.2 * random().nextDouble()), 0.25 + 0.35 * random().nextDouble(), Math.sin(a) * (0.08 + 0.2 * random().nextDouble())), s, 34 + random().nextInt(16)));
		}
	}

	private static Quaternionf any() {
		return new Quaternionf().rotateXYZ(random().nextFloat() * 6.28f, random().nextFloat() * 6.28f, random().nextFloat() * 6.28f);
	}

	private static double pixel(Roll r) {
		return r.size / ROCK;
	}

	/** From the moon's middle outward, in the world. */
	private static Vec3 way(Roll r, Vector3f at) {
		return new Vec3(r.turn.transform(new Vector3f(at)).normalize());
	}

	private static void loose(Roll r, Piece p, Vec3 v, int life) {
		if (LOOSE.size() > 160) return;
		Vector3f at = r.turn.transform(new Vector3f(p.at)).mul((float) pixel(r));
		LOOSE.add(new Loose(p.quads, new Quaternionf(r.turn).mul(p.turn), r.at.add(at.x, at.y + r.size, at.z), v, (float) pixel(r), life));
	}

	// ---------------------------------------------------------------
	// Every tick
	// ---------------------------------------------------------------

	static void tick() {
		int clock = GravityFx.clock;
		ROLLS.values().removeIf(r -> r.gone >= 0 && clock - r.gone > 14);
		ROLLS.forEach((id, r) -> {
			if (r.gone < 0 && clock >= r.live) end(id, r.at, r.size);
			if (r.gone < 0) tick(r);
		});
		LOOSE.removeIf(l -> clock - l.born >= l.life);
		LOOSE.forEach(GravityRoll::tick);
	}

	private static void tick(Roll r) {
		int clock = GravityFx.clock;
		r.atO = r.at;
		r.sizeO = r.size;
		r.turnO.set(r.turn);
		if (r.steps > 0) {
			r.at = r.at.lerp(r.target, 1.0 / r.steps);
			r.size += (r.wants - r.size) / r.steps--;
		}
		SpiritSounds.loop(r, AuraSounds.GRAVITY_ROLL_LOOP.value(), 1.4f, 3, 4, () -> r.gone < 0 && ROLLS.containsValue(r) ? r.at : null, null, () -> new float[]{1, (float) Mth.clamp(1.05 - 0.2 * (r.size - 1) / 1.2, 0.85, 1.05)});
		Vec3 moved = r.at.subtract(r.atO).multiply(1, 0, 1);
		double far = moved.length();
		if (far < 0.01) return;
		Vec3 d = moved.scale(1 / far);
		r.turn.premul(new Quaternionf().rotateAxis((float) (far / r.size), (float) d.z, 0, (float) -d.x)).normalize();
		// what comes round to the ground again is pressed in
		for (Group g : r.groups) if (clock - g.pressed > 12 && r.turn.transform(new Vector3f(g.out)).y < -0.93f) {
			g.pressed = clock;
			g.sunk++;
		}
		if (clock % 2 == 0) {
			BlockState s = GravityFx.under(r.at);
			if (!s.isAir()) for (int i = 0; i < 4; i++) {
				double side = (random().nextDouble() - 0.5) * r.size * 1.3;
				SpiritDraw.mote(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, s), r.at.x - d.z * side - d.x * 0.3, r.at.y + 0.1, r.at.z + d.x * side - d.z * 0.3, -d.x * 2, 2, -d.z * 2);
			}
		}
		if (clock < r.next) return;
		r.next = clock + 3;
		pick(r, d);
		int most = most(30, 16, 8);
		while (r.groups.size() > most) {
			Group g = r.groups.removeFirst();
			for (int i = 0; i < Math.min(2, g.pieces.size()); i++) loose(r, g.pieces.get(i), way(r, g.pieces.get(i).at).scale(0.05), 30);
		}
		// some never hold: off behind it
		BlockPos p = under(r.at);
		boolean big = random().nextInt(5) == 0;
		float[] q = p == null ? null : bake(p, big ? "clod" : "crumb", big ? 0.5f : 0.65f);
		if (q != null) loose(r, new Piece(q, any(), new Quaternionf(r.turn).conjugate().transform(new Vector3f((float) -d.x * 6, 5, (float) -d.z * 6)), big), d.scale(-0.12).add((random().nextDouble() - 0.5) * 0.12, 0.16, (random().nextDouble() - 0.5) * 0.12), 30);
	}

	/** Tears one clod, one smear and some crumbs out of the ground under it. */
	private static void pick(Roll r, Vec3 d) {
		RandomSource rnd = random();
		Group g = new Group();
		float side = (rnd.nextFloat() - 0.5f) * 2.1f;
		Quaternionf back = new Quaternionf(r.turn).conjugate();
		add(g, r, d, back, "clod", side, 0, 0.30f + 0.26f * rnd.nextFloat(), -0.5f + 1.4f * rnd.nextFloat(), 32);
		float next = Mth.clamp(side + (rnd.nextBoolean() ? 1 : -1) * (0.35f + 0.35f * rnd.nextFloat()), -1.2f, 1.2f);
		add(g, r, d, back, "smear", next, (rnd.nextFloat() - 0.5f) * 0.4f, 0.42f + 0.2f * rnd.nextFloat(), -0.1f, 10);
		int crumbs = most(4 + rnd.nextInt(3), 3, 1);
		for (int i = 0; i < crumbs; i++) add(g, r, d, back, "crumb", Mth.clamp(side + (rnd.nextFloat() - 0.5f) * 1.1f, -1.25f, 1.25f), (rnd.nextFloat() - 0.5f) * 0.9f, 0.36f + 0.24f * rnd.nextFloat(), 0.4f * rnd.nextFloat(), 60);
		if (g.pieces.isEmpty()) return;
		g.out.set(g.pieces.get(0).at).normalize();
		FloatArrayList all = new FloatArrayList();
		Matrix4f m = new Matrix4f();
		Vector3f v = new Vector3f();
		for (Piece p : g.pieces) {
			m.translationRotate(p.at.x, p.at.y, p.at.z, p.turn);
			float[] q = p.quads;
			for (int i = 0; i < q.length; i += QUAD) {
				float[] now = new float[QUAD];
				boolean seen = false;
				for (int k = 0; k < 4; k++) {
					m.transformPosition(v.set(q[i + k * 3], q[i + k * 3 + 1], q[i + k * 3 + 2]));
					// deep in the rock nobody ever sees it
					seen |= v.length() > ROCK - 0.9f;
					now[k * 3] = v.x;
					now[k * 3 + 1] = v.y;
					now[k * 3 + 2] = v.z;
				}
				if (!seen) continue;
				System.arraycopy(q, i + 12, now, 12, QUAD - 12);
				p.turn.transform(v.set(q[i + 20], q[i + 21], q[i + 22]));
				now[20] = v.x;
				now[21] = v.y;
				now[22] = v.z;
				all.addElements(all.size(), now);
			}
		}
		g.baked = all.toFloatArray();
		r.groups.addLast(g);
	}

	/** {@code side}, {@code ahead}: round the moon from its lowest point, in radians. */
	private static void add(Group g, Roll r, Vec3 d, Quaternionf back, String kind, float side, float ahead, float size, float over, float tilt) {
		Vec3 right = new Vec3(-d.z, 0, d.x);
		BlockPos p = under(r.at.add(right.scale(Math.sin(side) * r.size)));
		float[] q = p == null ? null : bake(p, kind, size);
		if (q == null) return;
		Vector3f out = new Vector3f(0, -1, 0).rotateAxis(side, (float) d.x, 0, (float) d.z).rotateAxis(ahead, (float) right.x, 0, (float) right.z);
		back.transform(out).normalize();
		RandomSource rnd = random();
		float lean = (float) Math.toRadians(tilt) * rnd.nextFloat(), any = rnd.nextFloat() * Mth.TWO_PI;
		Quaternionf turn = new Quaternionf().rotationTo(new Vector3f(0, 1, 0), out).rotateAxis(lean, Mth.cos(any), 0, Mth.sin(any)).rotateY(rnd.nextFloat() * Mth.TWO_PI);
		g.pieces.add(new Piece(q, turn, out.mul(ROCK + over), kind.equals("clod")));
	}

	private static void tick(Loose l) {
		l.atO = l.at;
		l.turnO.set(l.turn);
		if (l.lies) return;
		l.v = l.v.add(0, -0.045, 0);
		Vec3 to = l.at.add(l.v);
		if (l.v.y < 0) {
			Vec3 g = SpiritDraw.ground(new Vec3(to.x, l.at.y, to.z), 0.2, l.at.y - to.y + 0.25);
			if (g != null && to.y < g.y + 0.1) {
				to = new Vec3(to.x, g.y + 0.1, to.z);
				if (l.v.y > -0.12) l.lies = true;
				l.v = new Vec3(l.v.x * 0.55, -l.v.y / 3, l.v.z * 0.55);
			}
		}
		l.at = to;
		if (!l.lies) l.turn.premul(l.spin);
	}

	// ---------------------------------------------------------------
	// Pieces of a block
	// ---------------------------------------------------------------

	private static JsonObject shapes;
	private static Object reload;

	private static JsonArray shape(String kind) {
		Object now = Minecraft.getInstance().getModelManager().getMissingModel();
		if (now != reload) {
			reload = now;
			shapes = null;
			try {
				shapes = GravityModel.json("gravity/rolling_shapes.json");
			} catch (Exception e) {
				AuraPoints.LOGGER.error("Gravity: the torn pieces can't be read", e);
			}
		}
		if (shapes == null) return null;
		JsonArray all = shapes.getAsJsonArray(kind);
		return all.get(random().nextInt(all.size())).getAsJsonArray();
	}

	/** The block it rolls over there: whole and solid, or null. */
	private static BlockPos under(Vec3 at) {
		BlockPos.MutableBlockPos p = BlockPos.containing(at.x, at.y + 0.9, at.z).mutable();
		for (int i = 0; i < 4; i++, p.move(0, -1, 0)) {
			BlockState s = level().getBlockState(p);
			if (s.getRenderShape() == RenderShape.MODEL && s.getFluidState().isEmpty() && s.isCollisionShapeFullBlock(level(), p)) return p.immutable();
		}
		return null;
	}

	/** A torn piece of this block, {@code size} moon pixels for one of the block's, its middle at 0. */
	private static float[] bake(BlockPos pos, String kind, float size) {
		JsonArray boxes = shape(kind);
		if (boxes == null) return null;
		var mc = Minecraft.getInstance();
		BlockState state = level().getBlockState(pos);
		BakedModel model = mc.getBlockRenderer().getBlockModel(state);
		TextureAtlasSprite[] sprites = new TextureAtlasSprite[6];
		int[] tints = new int[6];
		for (Direction side : Direction.values()) {
			List<BakedQuad> quads = model.getQuads(state, side, random());
			BakedQuad first = quads.isEmpty() ? null : quads.get(0);
			sprites[side.ordinal()] = first == null ? model.getParticleIcon() : first.getSprite();
			tints[side.ordinal()] = first == null || !first.isTinted() ? -1 : 0xFF000000 | mc.getBlockColors().getColor(state, level(), pos, first.getTintIndex());
		}
		float[] low = {16, 16, 16}, high = {0, 0, 0};
		for (var b : boxes) {
			float[] from = GravityModel.floats(b.getAsJsonObject().get("from")), to = GravityModel.floats(b.getAsJsonObject().get("to"));
			for (int i = 0; i < 3; i++) {
				low[i] = Math.min(low[i], from[i]);
				high[i] = Math.max(high[i], to[i]);
			}
		}
		FloatArrayList out = new FloatArrayList();
		for (var b : boxes) {
			JsonObject box = b.getAsJsonObject();
			float[] from = GravityModel.floats(box.get("from")), to = GravityModel.floats(box.get("to"));
			for (var f : box.getAsJsonArray("faces")) {
				Direction face = Direction.byName(f.getAsString());
				int axis = face.getAxis().ordinal();
				boolean up = face.getAxisDirection() == Direction.AxisDirection.POSITIVE, outside = up ? to[axis] >= 16 : from[axis] <= 0;
				int side = (outside ? face : Direction.DOWN).ordinal();
				TextureAtlasSprite sprite = sprites[side];
				float[] uv = new float[8];
				for (int k = 0; k < 4; k++) {
					Vector3f c = GravityModel.corner(face, k, from, to);
					float u = switch (face) {
						case NORTH -> 16 - c.x;
						case EAST -> 16 - c.z;
						case WEST -> c.z;
						default -> c.x;
					}, v = switch (face) {
						case UP -> c.z;
						case DOWN -> 16 - c.z;
						default -> 16 - c.y;
					};
					uv[k * 2] = sprite.getU(u / 16);
					uv[k * 2 + 1] = sprite.getV(v / 16);
					out.add((c.x - (low[0] + high[0]) / 2) * size);
					out.add((c.y - (low[1] + high[1]) / 2) * size);
					out.add((c.z - (low[2] + high[2]) / 2) * size);
				}
				out.addElements(out.size(), uv);
				out.add(face.getStepX());
				out.add(face.getStepY());
				out.add(face.getStepZ());
				out.add(Float.intBitsToFloat(tints[side]));
			}
		}
		return out.toFloatArray();
	}

	// ---------------------------------------------------------------
	// Drawing
	// ---------------------------------------------------------------

	private static final Matrix4f M = new Matrix4f(), G = new Matrix4f();
	private static final Matrix3f NORMAL = new Matrix3f();
	private static final Vector3f V = new Vector3f(), N = new Vector3f();
	private static final Quaternionf Q = new Quaternionf();
	/** For DevGravityClient: how long the last frame of it took, and how many faces it had. */
	static long nanos;
	static int faces;

	static void render(GravityModel moon, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial, float now) {
		if (idle()) return;
		long start = System.nanoTime();
		faces = 0;
		VertexConsumer rock = buffers.getBuffer(RenderType.entityCutout(moon.texture));
		for (Roll r : ROLLS.values()) if (place(r, pose, cam, partial, now)) {
			G.set(M).translate(-8, -8, -8);
			int light = SpiritDraw.light(r.at.add(0, r.size * 2, 0));
			moon.draw("whole", G, rock, light);
			if (moon.move(G, "idle", now - r.born, "cracks")) moon.draw("cracks", G, rock, light);
		}
		VertexConsumer to = buffers.getBuffer(RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS));
		for (Roll r : ROLLS.values()) if (place(r, pose, cam, partial, now)) {
			int light = SpiritDraw.light(r.at.add(0, r.size * 2, 0));
			for (Group g : r.groups) {
				float age = now - g.born, pop = age < 2 ? 1.25f * age / 2 : age < 4 ? Mth.lerp((age - 2) / 2, 1.25f, 0.94f) : age < 6 ? Mth.lerp((age - 4) / 2, 0.94f, 1) : 1;
				if (pop <= 0.02f) continue;
				float sink = Math.min(2, g.sunk) - (g.sunk > 0 && g.sunk < 3 ? 1 - Mth.clamp((now - g.pressed) / 3, 0, 1) : 0);
				G.set(M).translate(g.out.x * (ROCK * (1 - pop) - 0.8f * sink), g.out.y * (ROCK * (1 - pop) - 0.8f * sink), g.out.z * (ROCK * (1 - pop) - 0.8f * sink)).scale(pop);
				draw(g.baked, G, to, light);
			}
		}
		for (Loose l : LOOSE) {
			float age = now - l.born, s = l.size * Mth.clamp((l.life - age) / 9, 0, 1);
			// one that flies right past your eyes would fill the picture
			s *= (float) Mth.clamp((l.at.distanceTo(cam) - 1.2) / 2.3, 0, 1);
			if (s <= 0) continue;
			G.set(pose.last().pose()).translate((float) (Mth.lerp(partial, l.atO.x, l.at.x) - cam.x), (float) (Mth.lerp(partial, l.atO.y, l.at.y) - cam.y), (float) (Mth.lerp(partial, l.atO.z, l.at.z) - cam.z))
					.rotate(l.turnO.slerp(l.turn, partial, Q)).scale(s);
			draw(l.quads, G, to, SpiritDraw.light(l.at));
		}
		nanos = System.nanoTime() - start;
	}

	/** Into M: the moon's middle, turned, one unit a pixel. */
	private static boolean place(Roll r, PoseStack pose, Vec3 cam, float partial, float now) {
		float grow = Mth.clamp((now - r.born) / 4, 0.05f, 1);
		if (r.gone >= 0) {
			float t = now - r.gone;
			grow = t < 4 ? 1 - 0.08f * t / 4 : 0.92f * (1 - SpiritDraw.ease((t - 4) / 10));
			if (grow <= 0.01f) return false;
		}
		double size = Mth.lerp(partial, r.sizeO, r.size);
		M.set(pose.last().pose()).translate((float) (Mth.lerp(partial, r.atO.x, r.at.x) - cam.x), (float) (Mth.lerp(partial, r.atO.y, r.at.y) + size * grow - cam.y), (float) (Mth.lerp(partial, r.atO.z, r.at.z) - cam.z))
				.rotate(r.turnO.slerp(r.turn, partial, Q)).scale((float) (size / ROCK * grow));
		return true;
	}

	/** The camera is at 0: what is turned away from it is left out. */
	private static void draw(float[] q, Matrix4f m, VertexConsumer to, int light) {
		m.normal(NORMAL);
		for (int i = 0; i < q.length; i += QUAD) {
			NORMAL.transform(N.set(q[i + 20], q[i + 21], q[i + 22])).normalize();
			m.transformPosition(V.set(q[i], q[i + 1], q[i + 2]));
			if (V.dot(N) > 0) continue;
			faces++;
			int tint = Float.floatToRawIntBits(q[i + 23]);
			for (int k = 0; k < 4; k++) {
				if (k > 0) m.transformPosition(V.set(q[i + k * 3], q[i + k * 3 + 1], q[i + k * 3 + 2]));
				to.addVertex(V.x, V.y, V.z, tint, q[i + 12 + k * 2], q[i + 13 + k * 2], OverlayTexture.NO_OVERLAY, light, N.x, N.y, N.z);
			}
		}
	}
}
