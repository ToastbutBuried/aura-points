package com.toast.aurapoints.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.entity.IronForm;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.Reader;
import java.util.ArrayList;
import java.util.List;

/**
 * Draws every metal form of the Ironbound branch (entity/IronForm) from one shard model, assets/aurapoints/iron/shard.json
 * (made by ~/blockbench-models/aurapoints/iron_fx/morph.py): 45 pieces that are a shard at t = 0 and five links of a chain
 * at t = 1, and 16 clods of soil that crumble off on the way. Everything is opaque and plain entityCutoutNoCull (no
 * half-transparency, no stretched blocks), so it looks the same under shaders.
 */
public class IronFormRenderer extends EntityRenderer<IronForm> {

	private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(AuraPoints.MOD_ID, "textures/entity/iron_shard.png");
	private static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath(AuraPoints.MOD_ID, "iron/shard.json");

	/** Model units per block. */
	private static final float UNIT = 16f;

	/** One of the 45 metal pieces or 16 clods: its box, its faces' UVs (n e s w u d, 4 each), and where it is as shard and as chain. */
	private record Piece(float[] size, float[] uv, float[] pos, float[] rot, int ring, float[] to, float toRot, float[] toSize, boolean stain, boolean glow) {
	}

	private static List<Piece> pieces, crust;
	private static float pitch = 2.96f;
	private static int rings = 5;

	public IronFormRenderer(EntityRendererProvider.Context context) {
		super(context);
		shadowRadius = 0f;
		load();
	}

	private static float[] floats(JsonArray a) {
		float[] f = new float[a.size()];
		for (int i = 0; i < f.length; i++) f[i] = a.get(i).getAsFloat();
		return f;
	}

	private static Piece piece(JsonObject o, boolean metal) {
		float[] uv = new float[24];
		String[] faces = {"north", "east", "south", "west", "up", "down"};
		for (int i = 0; i < 6; i++) System.arraycopy(floats(o.getAsJsonObject("uv").getAsJsonArray(faces[i])), 0, uv, i * 4, 4);
		float[] size = floats(o.getAsJsonArray("size"));
		if (!metal) return new Piece(size, uv, floats(o.getAsJsonArray("pos")), floats(o.getAsJsonArray("rot")), 0, null, 0, null, false, false);
		return new Piece(size, uv, floats(o.getAsJsonArray("pos")), new float[]{0, 0, o.get("rot").getAsFloat()}, o.get("ring").getAsInt(),
				floats(o.getAsJsonArray("to")), o.get("toRot").getAsFloat(), floats(o.getAsJsonArray("toSize")),
				o.has("stain") && o.get("stain").getAsBoolean(), o.has("glow") && o.get("glow").getAsBoolean());
	}

	/** Reads the model (again after a resource reload: the renderers are made anew then). */
	private static void load() {
		List<Piece> metal = new ArrayList<>(), soil = new ArrayList<>();
		try (Reader r = Minecraft.getInstance().getResourceManager().openAsReader(MODEL)) {
			JsonObject json = JsonParser.parseReader(r).getAsJsonObject();
			pitch = json.get("pitch").getAsFloat();
			rings = json.get("rings").getAsInt();
			for (var e : json.getAsJsonArray("pieces")) metal.add(piece(e.getAsJsonObject(), true));
			for (var e : json.getAsJsonArray("crust")) soil.add(piece(e.getAsJsonObject(), false));
		} catch (Exception ex) {
			AuraPoints.LOGGER.error("The iron shard model could not be read", ex);
		}
		pieces = metal;
		crust = soil;
	}

	@Override
	public ResourceLocation getTextureLocation(IronForm entity) {
		return TEXTURE;
	}

	/** Its parts reach far past its (tiny) box. */
	@Override
	public boolean shouldRender(IronForm entity, Frustum frustum, double x, double y, double z) {
		return entity.shouldRender(x, y, z);
	}

	// ---------------------------------------------------------------
	// The forms
	// ---------------------------------------------------------------

	@Override
	public void render(IronForm e, float yaw, float partial, PoseStack ps, MultiBufferSource buffers, int light) {
		VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
		Vec3 origin = new Vec3(Mth.lerp(partial, e.xOld, e.getX()), Mth.lerp(partial, e.yOld, e.getY()), Mth.lerp(partial, e.zOld, e.getZ()));
		float age = e.tickCount + partial, since = e.tickCount - e.stateTick + partial;
		Entity owner = e.level().getEntity(e.ownerId());
		if (owner != null && owner.isInvisible() && Minecraft.getInstance().player != owner && (e.kind() == IronForm.ORBIT || e.kind() == IronForm.BLADES)) return;
		switch (e.kind()) {
			case IronForm.ORBIT -> orbit(e, owner, origin, partial, age, ps, vc, light);
			case IronForm.SHARD -> shard(e, age, since, ps, vc, light);
			case IronForm.LINK -> link(e, owner, origin, partial, age, since, ps, vc);
			case IronForm.GRIP -> grip(e, age, since, ps, vc, light);
			case IronForm.DOME -> dome(e, owner, origin, partial, age, since, ps, vc, light);
			case IronForm.BLADES -> blades(e, owner, origin, partial, age, ps, vc, light);
			default -> {
			}
		}
	}

	private static boolean firstPerson(Entity owner) {
		Minecraft mc = Minecraft.getInstance();
		return owner == mc.player && owner == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
	}

	/** While you choose a shard (sneak + scroll): how far the ring is open (0..1), and how far it is turned so that the chosen one is in front. */
	private static float open, turned, phase;
	private static boolean choosing;
	private static long lastFrame;

	private static void carousel(int pick, float yaw, float age, int slots) {
		long now = System.nanoTime();
		float dt = Mth.clamp((now - lastFrame) / 1.0e9f, 0f, 0.1f), ease = 1f - (float) Math.exp(-dt * 14f);
		lastFrame = now;
		open += ((pick >= 0 ? 1f : 0f) - open) * ease;
		// the ring stands still while you choose, and goes on from there
		if (pick >= 0 && !choosing) phase = turned + age * 0.07f;
		choosing = pick >= 0;
		if (!choosing) return;
		float off = (yaw * Mth.DEG_TO_RAD + Mth.HALF_PI - pick * Mth.TWO_PI / slots - phase) % Mth.TWO_PI;
		if (off > Mth.PI) off -= Mth.TWO_PI;
		if (off < -Mth.PI) off += Mth.TWO_PI;
		phase = (phase + off * ease) % Mth.TWO_PI;
		turned = phase - age * 0.07f;
	}

	/** The shards round their owner: each one climbs out of the ground into its place, tip down, bobbing a little. */
	private static void orbit(IronForm e, Entity owner, Vec3 origin, float partial, float age, PoseStack ps, VertexConsumer vc, int light) {
		if (owner == null || owner.isSpectator()) return;
		Vec3 c = owner.getPosition(partial).subtract(origin);
		// your own stay under your view: low and a bit wider, seen when you look down
		boolean own = firstPerson(owner);
		float radius = own ? 0.95f : 0.85f + owner.getBbWidth() * 0.1f, height = own ? 0.5f : 0.95f;
		int slots = Math.max(1, (int) e.scale());
		boolean mine = owner == Minecraft.getInstance().player;
		int pick = mine ? IronHud.picked() : -1;
		if (mine) {
			carousel(pick, owner.getViewYRot(partial), age, slots);
			radius = Mth.lerp(open, radius, own ? 1.05f : 1.15f);
			height = Mth.lerp(open, height, own ? owner.getEyeHeight() - 0.4f : 1.1f);
		}
		for (int i = 0; i < slots; i++) {
			float g = Mth.lerp(partial, e.grownO[i], e.grown[i]);
			if (g <= 0.001f) continue;
			float k = smooth(g);
			float a = age * 0.07f + i * Mth.TWO_PI / slots + (mine ? turned : 0f);
			float bob = Mth.sin(age * 0.11f + i * 1.7f) * 0.06f;
			ps.pushPose();
			ps.translate(c.x + Mth.cos(a) * radius, c.y + Mth.lerp(k, -0.6f, height + bob), c.z + Mth.sin(a) * radius);
			// flat side out, tip down and swept back a little against the turn
			ps.mulPose(new Quaternionf().rotateY(-a - Mth.HALF_PI).rotateZ(Mth.PI - 0.25f));
			float s = (own ? 0.52f : 0.72f) * Math.min(1f, 0.6f + k * 0.4f) * (i == pick ? 1.45f : 1f);
			ps.scale(s, s, s);
			ps.translate(0, -0.5, 0);
			// the chosen one is lit and clean of soil, the others step back
			tint = pick < 0 || i == pick ? RUST[e.wear(i)] : FastColor.ARGB32.multiply(RUST[e.wear(i)], 0xFF8C8C8C);
			model(ps, vc, i == pick ? LightTexture.FULL_BRIGHT : light, 0f, 0f, 0, i != pick, i != pick, -1);
			tint = RUST[0];
			ps.popPose();
		}
	}

	/** One shard flying tip first, stuck in what it hit, or drawn back to its owner. A big scale = the lance. */
	private static void shard(IronForm e, float age, float since, PoseStack ps, VertexConsumer vc, int light) {
		float s = 0.55f * e.scale();
		Vec3 dir = e.dir();
		ps.pushPose();
		ps.mulPose(along(dir));
		boolean stuck = e.state() == IronForm.SECOND;
		if (stuck) {
			// a short shiver as it bites
			float shake = Math.max(0f, 1f - since / 8f);
			ps.mulPose(new Quaternionf().rotateZ(Mth.sin(since * 2.6f) * 0.16f * shake));
		} else {
			ps.mulPose(new Quaternionf().rotateY(age * 0.55f));
		}
		ps.scale(s, s, s);
		// the entity is at the tip; a stuck one sits a quarter deep
		ps.translate(0, stuck ? -0.75 : -1.0, 0);
		tint = RUST[e.wear(0)];
		model(ps, vc, light, 0f, 0f, 0, e.scale() <= 1.2f, true, -1);
		tint = RUST[0];
		ps.popPose();
	}

	/** Where a link's end is now: a fixed point, an entity's middle, or the owner's hand. */
	private static Vec3 end(IronForm e, Entity owner, int id, Vec3 point, float partial) {
		if (id < 0) return point;
		if (owner != null && id == owner.getId()) return hand(owner, partial);
		Entity on = e.level().getEntity(id);
		return on == null ? point : on.getPosition(partial).add(0, on.getBbHeight() * 0.55, 0);
	}

	private static Vec3 hand(Entity owner, float partial) {
		if (firstPerson(owner)) {
			var cam = Minecraft.getInstance().gameRenderer.getMainCamera();
			var look = cam.getLookVector();
			var up = cam.getUpVector();
			var left = cam.getLeftVector();
			return cam.getPosition().add(look.x * 0.55 - left.x * 0.42 - up.x * 0.38, look.y * 0.55 - left.y * 0.42 - up.y * 0.38, look.z * 0.55 - left.z * 0.42 - up.z * 0.38);
		}
		float yaw = (owner instanceof LivingEntity l ? Mth.rotLerp(partial, l.yBodyRotO, l.yBodyRot) : owner.getViewYRot(partial)) * Mth.DEG_TO_RAD;
		double fx = -Mth.sin(yaw), fz = Mth.cos(yaw);
		return owner.getPosition(partial).add(fx * 0.55 - fz * 0.32, owner.getBbHeight() * 0.7, fz * 0.55 + fx * 0.32);
	}

	/** Ticks the head of a link needs from the hand to the far end; the shards turn into chain behind it, from the tip back. */
	private static final float SHOOT = 4f, TURN = 9f;
	private static final double LINK_FAR = 40;
	/** Worn metal: fresh, thrown before, one throw left (the last entry is never sent). What {@link #model} draws with now. */
	private static final int[] RUST = {0xFFFFFFFF, 0xFFDDAA80, 0xFFB8663C, 0xFFB8663C};
	private static int tint = RUST[0];

	/**
	 * A cable or chain: shards shot out of the hand in one line, tip to tail, each turning into five links as the line
	 * runs tight. Built from the far end B back to A, so the rings stay put while the near end moves.
	 */
	private static void link(IronForm e, Entity owner, Vec3 origin, float partial, float age, float since, PoseStack ps, VertexConsumer vc) {
		Vec3 a = end(e, owner, e.endA(), e.pointA(), partial), b = end(e, owner, e.endB(), e.pointB(), partial);
		e.lastA = a;
		// the near end was just hooked onto something else: it flies over there
		float moved = (e.tickCount - e.endTick + partial) / 4f;
		if (moved < 1f && e.endFrom != null) a = e.endFrom.lerp(a, smooth(Math.max(0f, moved)));
		float t = age - 2f;
		if (e.state() != IronForm.IDLE) {
			// let go: it runs back into the hand and is shards again
			float back = Mth.clamp(since / 5f, 0f, 1f);
			if (back >= 1f) return;
			Vec3 home = owner == null ? a : hand(owner, partial);
			a = a.lerp(home, back);
			b = b.lerp(home, back);
			t = (1f - back) * TURN;
		} else if (age < SHOOT) {
			b = a.lerp(b, age / SHOOT);
		}
		Vec3 line = a.subtract(b);
		double len = line.length();
		if (len < 0.05) return;
		float near = 0.8f * e.scale();
		// slack hangs down: the shorter it is than it could be, the deeper (LINK count = its full length in tenths of a block; 0 = always tight)
		double slack = e.count() <= 0 ? 0 : Mth.clamp((e.count() / 10.0 - len) * 0.3, 0, 0.9);
		Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
		double done = 0;
		for (int k = 0; k < 400 && done < len - 1.0e-4; k++) {
			Vec3 at0 = b.add(line.scale(done / len));
			// past LINK_FAR blocks from the camera the links grow with the distance: a chain over hundreds of blocks stays visible and cheap
			float s = near * (float) Math.max(1, at0.distanceTo(eye) / LINK_FAR);
			double step = pitch * rings * s / UNIT, d0 = done / len, d1 = Math.min(1.0, (done + step) / len);
			Vec3 tip = at0.subtract(0, slack * 4 * d0 * (1 - d0), 0);
			Vec3 next = b.add(line.scale(d1)).subtract(0, slack * 4 * d1 * (1 - d1), 0);
			Vec3 dir = tip.subtract(next);
			if (dir.lengthSqr() < 1.0e-6) dir = line.scale(-1);
			float turn = Mth.clamp((t - Math.min(k, 60) * 0.18f) / TURN, 0f, 1f);
			Vec3 at = tip.subtract(origin);
			ps.pushPose();
			ps.translate(at.x, at.y, at.z);
			ps.mulPose(along(dir));
			ps.scale(s, s, s);
			ps.translate(0, -pitch * rings / UNIT, 0);
			int light = LevelRenderer.getLightColor(e.level(), BlockPos.containing(tip));
			// the last shard ends at the hand: only the rings that still fit
			int fits = (int) Math.ceil((len - done) / (step / rings));
			model(ps, vc, light, turn, turn, k * rings, true, turn < 1f, fits);
			ps.popPose();
			done += step;
		}
	}

	/** Iron Grip: a ring of big shards bursts out of the ground and leans in on whoever stands in it; then it crushes. */
	private static void grip(IronForm e, float age, float since, PoseStack ps, VertexConsumer vc, int light) {
		int n = Math.max(3, e.count());
		float rise = smooth(Mth.clamp(age / 4f, 0f, 1f)), lean = 0.22f, r = e.scale(), sink = 0f;
		if (e.state() != IronForm.IDLE) {
			float c = smooth(Mth.clamp(since / 3f, 0f, 1f));
			if (e.state() == IronForm.SECOND) {
				lean = Mth.lerp(c, lean, 0.5f);
				r *= Mth.lerp(c, 1f, 0.72f);
			} else {
				sink = Mth.clamp(since / 8f, 0f, 1f);
			}
		}
		for (int i = 0; i < n; i++) {
			float a = i * Mth.TWO_PI / n + 0.3f;
			float big = i % 2 == 0 ? 1f : 0.82f;
			ps.pushPose();
			ps.translate(Mth.cos(a) * r, -1.75f * (1f - rise) - 1.75f * sink * sink - 0.12f, Mth.sin(a) * r);
			// local +X points at the middle: the tip leans that way
			ps.mulPose(new Quaternionf().rotateY(-a + Mth.PI).rotateZ(-lean * rise).rotateY(Mth.HALF_PI));
			ps.scale(1.75f * big, 1.6f * big, 1.5f * big);
			model(ps, vc, light, 0f, 0f, 0, true, true, -1);
			ps.popPose();
		}
	}

	private static final int[] DOME_ROWS = {14, 12, 8, 3};

	/** The iron dome (sneak): rings of shards turning against each other round the owner. */
	private static void dome(IronForm e, Entity owner, Vec3 origin, float partial, float age, float since, PoseStack ps, VertexConsumer vc, int light) {
		Vec3 c = owner == null ? Vec3.ZERO : owner.getPosition(partial).subtract(origin);
		float open = smooth(Mth.clamp(age / 6f, 0f, 1f)), fall = e.state() == IronForm.ENDING ? Mth.clamp(since / 9f, 0f, 1f) : 0f;
		float r = e.scale() * Mth.lerp(open, 0.35f, 1f);
		for (int row = 0; row < DOME_ROWS.length; row++) {
			float up = (10f + row * 25f) * Mth.DEG_TO_RAD;
			for (int i = 0; i < DOME_ROWS[row]; i++) {
				float a = i * Mth.TWO_PI / DOME_ROWS[row] + age * (row % 2 == 0 ? 0.05f : -0.06f);
				float h = Mth.sin(up) * r, w = Mth.cos(up) * r;
				ps.pushPose();
				ps.translate(c.x + Mth.cos(a) * w, c.y + 0.1 + h - fall * fall * (h + 0.6f), c.z + Mth.sin(a) * w);
				// standing on the sphere: tip up along it, the flat side out
				ps.mulPose(new Quaternionf().rotateY(-a - Mth.HALF_PI).rotateX(up + fall * (1.2f + i % 3)));
				float s = 1.35f * (1f - fall * 0.5f);
				ps.scale(s, s, s);
				ps.translate(0, -0.5, 0);
				model(ps, vc, light, 0f, 0f, 0, true, false, -1);
				ps.popPose();
			}
		}
	}

	/** Thousand Blades: a fan of blades hanging behind the owner, tips out; the ones left are the ones not thrown yet. */
	private static void blades(IronForm e, Entity owner, Vec3 origin, float partial, float age, PoseStack ps, VertexConsumer vc, int light) {
		if (owner == null) return;
		Vec3 feet = owner.getPosition(partial);
		float yaw = owner.getViewYRot(partial);
		Vec3 heart = feet.add(0, 0.9, 0);
		Vector3f view = new Vector3f(-Mth.sin(yaw * Mth.DEG_TO_RAD), 0, Mth.cos(yaw * Mth.DEG_TO_RAD));
		for (int i = 0; i < e.grown.length; i++) {
			float g = Mth.lerp(partial, e.grownO[i], e.grown[i]);
			if (g <= 0.001f) continue;
			float k = smooth(g);
			Vec3 at = IronForm.bladeSlot(feet, yaw, i);
			Vec3 out = at.subtract(heart).normalize().scale(0.8).add(0, 0.35, 0);
			ps.pushPose();
			ps.translate(at.x - origin.x, at.y - origin.y - (1f - k) * (at.y - feet.y + 1.2) + Mth.sin(age * 0.09f + i) * 0.04, at.z - origin.z);
			// tip out, and the flat side to whoever stands before or behind you
			Vector3f up = out.toVector3f().normalize(), side = up.cross(view, new Vector3f()).normalize();
			ps.mulPose(new Matrix3f(side, up, side.cross(up, new Vector3f())).getNormalizedRotation(new Quaternionf()));
			ps.scale(0.8f, 1.05f, 0.8f);
			ps.translate(0, -0.5, 0);
			model(ps, vc, light, 0f, 0f, 0, true, false, -1);
			ps.popPose();
		}
	}

	// ---------------------------------------------------------------
	// The shard model
	// ---------------------------------------------------------------

	private static float smooth(float x) {
		x = Mth.clamp(x, 0f, 1f);
		return x * x * (3 - 2 * x);
	}

	/** Turns +Y onto {@code dir}. */
	private static Quaternionf along(Vec3 dir) {
		Vec3 n = dir.lengthSqr() < 1.0e-8 ? new Vec3(0, 1, 0) : dir.normalize();
		return new Quaternionf().rotationTo(0f, 1f, 0f, (float) n.x, (float) n.y, (float) n.z);
	}

	/**
	 * One shard, 1 block long, tip up, its base at 0. {@code t}: 0 = shard .. 1 = five links (the same curves as in the
	 * Blockbench animation). {@code crumble}: how far the soil is off. {@code from}: how many links hang on beyond its tip
	 * (every other one is turned across). {@code fits}: draw only this many rings from the tip (-1 = all).
	 */
	private static void model(PoseStack ps, VertexConsumer vc, int light, float t, float crumble, int from, boolean soil, boolean clods, int fits) {
		if (pieces == null) return;
		ps.pushPose();
		ps.scale(1 / UNIT, 1 / UNIT, 1 / UNIT);
		for (Piece p : pieces) {
			int fromTip = rings - 1 - p.ring;
			if (fits >= 0 && fromTip >= fits) continue;
			float e = smooth((t - 0.30f * fromTip / (rings - 1f)) / 0.70f);
			ps.pushPose();
			if ((from + fromTip) % 2 != 0 && e > 0) ps.mulPose(new Quaternionf().rotateY(Mth.HALF_PI * e));
			float side = p.pos[0] >= 0 ? 1f : -1f;
			ps.translate(Mth.lerp(e, p.pos[0], p.to[0]) + side * Mth.sin(Mth.PI * e) * 0.9f, Mth.lerp(e, p.pos[1], p.to[1]), Mth.lerp(e, p.pos[2], p.to[2]));
			float turn = Mth.lerp(e, p.rot[2], p.toRot);
			if (turn != 0) ps.mulPose(new Quaternionf().rotateZ(turn * Mth.DEG_TO_RAD));
			float x = Mth.lerp(e, p.size[0], p.toSize[0]) / 2f, y = Mth.lerp(e, p.size[1], p.toSize[1]) / 2f, z = Mth.lerp(e, p.size[2], p.toSize[2]) / 2f;
			box(ps.last(), vc, p.glow ? LightTexture.FULL_BRIGHT : light, p.uv, 0f, x, y, z);
			// the soil's stain on the metal: a skin just over it, gone as soon as the piece starts to turn
			if (soil && p.stain && e < 0.12f) box(ps.last(), vc, light, p.uv, 0.5f, x + 0.06f, y + 0.06f, z + 0.06f);
			ps.popPose();
		}
		if (clods) {
			int i = 0;
			for (Piece p : crust) {
				float u = Mth.clamp((crumble - 0.02f * (i++ % 5)) / 0.55f, 0f, 1f), s = 1 - u * u;
				if (s <= 0.01f) continue;
				ps.pushPose();
				ps.translate(p.pos[0] * (1 + 0.5f * u), p.pos[1] - 2.6f * u * u, p.pos[2] * (1 + 0.8f * u));
				ps.mulPose(new Quaternionf().rotationZYX((p.rot[2] + 50 * u) * Mth.DEG_TO_RAD, (p.rot[1] + 50 * u) * Mth.DEG_TO_RAD, (p.rot[0] + 50 * u) * Mth.DEG_TO_RAD));
				box(ps.last(), vc, light, p.uv, 0f, p.size[0] / 2f * s, p.size[1] / 2f * s, p.size[2] / 2f * s);
				ps.popPose();
			}
		}
		ps.popPose();
	}

	/** A box of half sizes x, y, z round the origin; {@code uv}: north east south west up down, 4 each, moved {@code du} to the right. */
	private static void box(PoseStack.Pose pose, VertexConsumer vc, int light, float[] uv, float du, float x, float y, float z) {
		quad(pose, vc, light, uv, 0, du, x, y, -z, -x, y, -z, -x, -y, -z, x, -y, -z, 0, 0, -1);
		quad(pose, vc, light, uv, 4, du, x, y, z, x, y, -z, x, -y, -z, x, -y, z, 1, 0, 0);
		quad(pose, vc, light, uv, 8, du, -x, y, z, x, y, z, x, -y, z, -x, -y, z, 0, 0, 1);
		quad(pose, vc, light, uv, 12, du, -x, y, -z, -x, y, z, -x, -y, z, -x, -y, -z, -1, 0, 0);
		quad(pose, vc, light, uv, 16, du, -x, y, -z, x, y, -z, x, y, z, -x, y, z, 0, 1, 0);
		quad(pose, vc, light, uv, 20, du, -x, -y, z, x, -y, z, x, -y, -z, -x, -y, -z, 0, -1, 0);
	}

	/** Corners in the face's own order: top left, top right, bottom right, bottom left. */
	private static void quad(PoseStack.Pose pose, VertexConsumer vc, int light, float[] uv, int o, float du,
			float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3, float x4, float y4, float z4, float nx, float ny, float nz) {
		float u0 = uv[o] + du, v0 = uv[o + 1], u1 = uv[o + 2] + du, v1 = uv[o + 3];
		// counter-clockwise seen from outside, like vanilla's cubes
		vertex(pose, vc, light, x4, y4, z4, u0, v1, nx, ny, nz);
		vertex(pose, vc, light, x3, y3, z3, u1, v1, nx, ny, nz);
		vertex(pose, vc, light, x2, y2, z2, u1, v0, nx, ny, nz);
		vertex(pose, vc, light, x1, y1, z1, u0, v0, nx, ny, nz);
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer vc, int light, float x, float y, float z, float u, float v, float nx, float ny, float nz) {
		vc.addVertex(pose, x, y, z).setColor(tint).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
	}
}
