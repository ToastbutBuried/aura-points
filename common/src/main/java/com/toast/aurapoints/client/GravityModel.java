package com.toast.aurapoints.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.toast.aurapoints.AuraPoints;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FaceInfo;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.Reader;
import java.util.HashMap;
import java.util.Map;

/**
 * CLIENT ONLY. The Gravity aura's models, read from their item model files but kept in parts, because every part moves on its own
 * (assets/aurapoints/gravity/motion.json says which element belongs to which part, and how the parts move).
 * All in model pixels: 16 = a block.
 */
final class GravityModel {

	/** x, y, z of the four corners, u, v of the four corners, the normal. */
	static final int QUAD = 23;

	/** {@code lit}: shaded by the world; {@code glow}: gives its own light. */
	record Part(Vector3f pivot, float[] lit, float[] glow) {
	}

	/** The keys of one channel: smooth (1) or even (0), then tick, x, y, z over and over. */
	private record Move(float[] scale, float[] offset, float[] rot) {
	}

	record Clip(float length, boolean loop, Map<String, Move> parts) {
		/** The tick to draw: round and round, or held at the end. */
		float time(float t) {
			return loop ? (t % length + length) % length : Math.min(t, length);
		}
	}

	final ResourceLocation texture;
	final Map<String, Part> parts = new HashMap<>();
	private final Map<String, Clip> clips = new HashMap<>();

	private GravityModel(String name, JsonObject motion) throws Exception {
		texture = ResourceLocation.fromNamespaceAndPath("aurapoints", "textures/item/gravity_" + name + ".png");
		Map<String, FloatArrayList> lit = new HashMap<>(), glow = new HashMap<>();
		JsonObject pivots = motion.getAsJsonObject("pivots");
		JsonArray of = motion.getAsJsonArray("of"), elements = json("models/item/gravity_" + name + ".json").getAsJsonArray("elements");
		for (int i = 0; i < elements.size(); i++) {
			JsonObject e = elements.get(i).getAsJsonObject();
			boolean bright = e.get("name").getAsString().endsWith("_glow");
			element(e, (bright ? glow : lit).computeIfAbsent(of.get(i).getAsString(), k -> new FloatArrayList()));
		}
		for (String part : pivots.keySet()) {
			float[] p = floats(pivots.get(part));
			parts.put(part, new Part(new Vector3f(p[0], p[1], p[2]), lit.getOrDefault(part, new FloatArrayList()).toFloatArray(), glow.getOrDefault(part, new FloatArrayList()).toFloatArray()));
		}
		motion.getAsJsonObject("clips").entrySet().forEach(c -> {
			JsonObject clip = c.getValue().getAsJsonObject();
			Map<String, Move> moves = new HashMap<>();
			clip.getAsJsonObject("parts").entrySet().forEach(p -> {
				JsonObject m = p.getValue().getAsJsonObject();
				moves.put(p.getKey(), new Move(floats(m.get("scale")), floats(m.get("offset")), floats(m.get("rot"))));
			});
			clips.put(c.getKey(), new Clip(clip.get("len").getAsFloat(), clip.get("loop").getAsBoolean(), moves));
		});
	}

	// ---------------------------------------------------------------
	// Reading
	// ---------------------------------------------------------------

	private static final Map<String, GravityModel> LOADED = new HashMap<>();
	/** The game makes a new one of these with every reload of the resource packs. */
	private static Object reload;
	private static boolean broken;

	/** moon, meteor, anchor, catch, down. Null = the files are missing or broken (said once in the log). */
	static GravityModel of(String name) {
		Object now = Minecraft.getInstance().getModelManager().getMissingModel();
		if (now != reload) {
			reload = now;
			LOADED.clear();
			broken = false;
			try {
				JsonObject motion = json("gravity/motion.json");
				for (String model : motion.keySet()) LOADED.put(model, new GravityModel(model, motion.getAsJsonObject(model)));
			} catch (Exception e) {
				AuraPoints.LOGGER.error("Gravity: the models can't be read", e);
				broken = true;
			}
		}
		return broken ? null : LOADED.get(name);
	}

	static JsonObject json(String path) throws Exception {
		try (Reader in = Minecraft.getInstance().getResourceManager().openAsReader(ResourceLocation.fromNamespaceAndPath("aurapoints", path))) {
			return JsonParser.parseReader(in).getAsJsonObject();
		}
	}

	static float[] floats(JsonElement e) {
		if (e == null) return null;
		JsonArray a = e.getAsJsonArray();
		float[] out = new float[a.size()];
		for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsFloat();
		return out;
	}

	/** A corner of a face as the game counts them: 0 = u0 v0, 1 = u0 v1, 2 = u1 v1, 3 = u1 v0. */
	static Vector3f corner(Direction face, int i, float[] from, float[] to) {
		FaceInfo.VertexInfo v = FaceInfo.fromFacing(face).getVertexInfo(i);
		return new Vector3f(side(v.xFace, from, to), side(v.yFace, from, to), side(v.zFace, from, to));
	}

	private static float side(int face, float[] from, float[] to) {
		Direction d = Direction.from3DDataValue(face);
		return (d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? to : from)[d.getAxis().ordinal()];
	}

	private static void element(JsonObject e, FloatArrayList out) {
		float[] from = floats(e.get("from")), to = floats(e.get("to")), origin = null;
		Quaternionf turn = new Quaternionf();
		if (e.has("rotation")) {
			JsonObject r = e.getAsJsonObject("rotation");
			origin = floats(r.get("origin"));
			float a = (float) Math.toRadians(r.get("angle").getAsFloat());
			switch (r.get("axis").getAsString()) {
				case "x" -> turn.rotationX(a);
				case "y" -> turn.rotationY(a);
				default -> turn.rotationZ(a);
			}
		}
		for (var f : e.getAsJsonObject("faces").entrySet()) {
			Direction face = Direction.byName(f.getKey());
			float[] uv = floats(f.getValue().getAsJsonObject().get("uv"));
			for (int i = 0; i < 4; i++) {
				Vector3f v = corner(face, i, from, to);
				if (origin != null) turn.transform(v.sub(origin[0], origin[1], origin[2])).add(origin[0], origin[1], origin[2]);
				out.add(v.x);
				out.add(v.y);
				out.add(v.z);
			}
			for (int i = 0; i < 4; i++) {
				out.add(uv[i < 2 ? 0 : 2] / 16);
				out.add(uv[i == 0 || i == 3 ? 1 : 3] / 16);
			}
			Vector3f n = turn.transform(new Vector3f(face.getStepX(), face.getStepY(), face.getStepZ()));
			out.add(n.x);
			out.add(n.y);
			out.add(n.z);
		}
	}

	// ---------------------------------------------------------------
	// Moving
	// ---------------------------------------------------------------

	private static final Vector3f KEY = new Vector3f();

	/** Into KEY. */
	private static Vector3f at(float[] keys, float t) {
		int last = keys.length - 4;
		if (t <= keys[1]) return KEY.set(keys[2], keys[3], keys[4]);
		for (int i = 1; i < last; i += 4) {
			float b = keys[i + 4];
			if (t > b) continue;
			float a = keys[i], x = (t - a) / Math.max(1.0e-4f, b - a);
			if (keys[0] == 1) x = x * x * (3 - 2 * x);
			return KEY.set(keys[i + 1] + (keys[i + 5] - keys[i + 1]) * x, keys[i + 2] + (keys[i + 6] - keys[i + 2]) * x, keys[i + 3] + (keys[i + 7] - keys[i + 3]) * x);
		}
		return KEY.set(keys[last + 1], keys[last + 2], keys[last + 3]);
	}

	Clip clip(String name) {
		return clips.get(name);
	}

	/** Moves {@code m} on by what this part does at tick {@code t} of the clip. False = there is nothing of it to see now. */
	boolean move(Matrix4f m, String clip, float t, String part) {
		return move(m, clip, t, part, 1, 1);
	}

	/** {@code wide}, {@code tall}: times its own size (more air under shader packs). */
	boolean move(Matrix4f m, String clip, float t, String part, float wide, float tall) {
		Clip c = clips.get(clip);
		Move move = c == null ? null : c.parts.get(part);
		if (move == null && wide == 1 && tall == 1) return true;
		Vector3f p = parts.get(part).pivot;
		if (move == null) {
			m.translate(p).scale(wide, tall, wide).translate(-p.x, -p.y, -p.z);
			return true;
		}
		t = c.time(t);
		m.translate(p);
		if (move.offset != null) m.translate(at(move.offset, t));
		if (move.rot != null) {
			Vector3f r = at(move.rot, t);
			m.rotateZYX((float) Math.toRadians(r.z), (float) Math.toRadians(r.y), (float) Math.toRadians(r.x));
		}
		if (move.scale != null) {
			Vector3f s = at(move.scale, t);
			if (Math.max(s.x, s.z) < 0.01f) return false;
			m.scale(s.x * wide, Math.max(0.01f, s.y) * tall, s.z * wide);
		} else m.scale(wide, tall, wide);
		m.translate(-p.x, -p.y, -p.z);
		return true;
	}

	// ---------------------------------------------------------------
	// Drawing
	// ---------------------------------------------------------------

	private static final Matrix3f NORMAL = new Matrix3f();
	private static final Vector3f V = new Vector3f(), N = new Vector3f();

	/** The solid way: into an entity buffer of {@link #texture}. */
	void draw(String part, Matrix4f m, VertexConsumer to, int light) {
		Part p = parts.get(part);
		m.normal(NORMAL);
		for (int i = 0; i < p.lit.length; i += QUAD) {
			NORMAL.transform(N.set(p.lit[i + 20], p.lit[i + 21], p.lit[i + 22])).normalize();
			quad(p.lit, i, m, to, light, N.x, N.y, N.z);
		}
		// what glows has no shadow side
		for (int i = 0; i < p.glow.length; i += QUAD) quad(p.glow, i, m, to, LightTexture.FULL_BRIGHT, 0, 1, 0);
	}

	private static void quad(float[] q, int i, Matrix4f m, VertexConsumer to, int light, float nx, float ny, float nz) {
		for (int k = 0; k < 4; k++) {
			m.transformPosition(V.set(q[i + k * 3], q[i + k * 3 + 1], q[i + k * 3 + 2]));
			to.addVertex(V.x, V.y, V.z, -1, q[i + 12 + k * 2], q[i + 13 + k * 2], OverlayTexture.NO_OVERLAY, light, nx, ny, nz);
		}
	}

	/** The see-through way: into client/GravityAir. {@code argb} on top of the texture's own. */
	void air(String part, Matrix4f m, VertexConsumer to, int argb) {
		Part p = parts.get(part);
		air(p.lit, m, to, argb);
		air(p.glow, m, to, argb);
	}

	private static void air(float[] q, Matrix4f m, VertexConsumer to, int argb) {
		for (int i = 0; i < q.length; i += QUAD) for (int k = 0; k < 4; k++) {
			m.transformPosition(V.set(q[i + k * 3], q[i + k * 3 + 1], q[i + k * 3 + 2]));
			to.addVertex(V.x, V.y, V.z).setUv(q[i + 12 + k * 2], q[i + 13 + k * 2]).setColor(argb).setLight(LightTexture.FULL_BRIGHT);
		}
	}
}
