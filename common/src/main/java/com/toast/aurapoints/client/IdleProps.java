package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.network.BendingAnimPacket.Idle;
import com.toast.aurapoints.network.ClientAuraState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static com.toast.aurapoints.client.IdleFx.add;
import static com.toast.aurapoints.client.IdleFx.breath;
import static com.toast.aurapoints.client.IdleFx.dust;
import static com.toast.aurapoints.client.IdleFx.jitter;
import static com.toast.aurapoints.client.IdleFx.sound;
import static com.toast.aurapoints.client.IdleMoves.*;

/**
 * CLIENT ONLY. What the idles of 5.90.0 play with: things drawn every frame where the hands are (pebbles, a little sun, the
 * halo, a coin...), and their particles and sounds (called by IdleFx, every tick). Where something is comes from the time
 * alone, so every client draws the same without a word from the server.
 */
final class IdleProps {

	private IdleProps() {
	}

	private static final DustParticleOptions SUN = dust(0xFFE08A, 0.5f), SUN_PALE = dust(0xFFF6D8, 0.4f), BLOOD = dust(0xB0121B, 0.6f), BLOOD_FINE = dust(0xD0161F, 0.5f), BLOOD_DARK = dust(0x6E0A12, 0.8f),
			GRIT = dust(0xA98C64, 0.8f), GRIT_PALE = dust(0xC9B594, 1.0f), VIOLET = dust(0x7A6CFF, 0.4f), CYAN = dust(0x6FE7FF, 0.35f), GOLD = dust(0xF2C14E, 0.4f),
			WARD = dust(0x35B8A8, 0.45f), WARD_PALE = dust(0xA6F2E4, 0.4f), HEX = dust(0x5B2A86, 0.6f), MEND = dust(0x7CF0A0, 0.5f);

	/** One frame of one player's props: where things go and how they're drawn. */
	private record Stage(AbstractClientPlayer p, float partial, Vec3 cam, PoseStack pose, MultiBufferSource buffers, Vec3 feet, Vec3 fwd, Vec3 right, float yaw) {

		/** A spot in the player's own frame: forward, to the right, up (blocks). */
		Vec3 at(double f, double r, double up) {
			double s = p.getScale();
			return feet.add(fwd.scale(f * s)).add(right.scale(r * s)).add(0, up * s, 0);
		}

		int light(Vec3 at) {
			return LevelRenderer.getLightColor(p.level(), BlockPos.containing(at));
		}

		/** An item {@code size} blocks big, turned with the player (then by {@code turn}). */
		void item(ItemStack stack, Vec3 at, float size, Quaternionf turn, boolean bright) {
			if (size <= 0.005f) return;
			pose.pushPose();
			pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
			pose.mulPose(new Quaternionf().rotationY((float) Math.toRadians(180 - yaw)).mul(turn));
			float s = size * 2 * p.getScale(); // (FIXED draws at half size)
			pose.scale(s, s, s);
			Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, bright ? LightTexture.FULL_BRIGHT : light(at),
					OverlayTexture.NO_OVERLAY, pose, buffers, p.level(), 0);
			pose.popPose();
		}

		/** A box of a block's material about its middle; the mod's own effect materials where there is one. */
		void box(BlockState state, Vec3 at, float x, float y, float z, Quaternionf turn, boolean bright) {
			if (x <= 0.003f || y <= 0.003f || z <= 0.003f) return;
			pose.pushPose();
			pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
			pose.mulPose(new Quaternionf().rotationY((float) Math.toRadians(180 - yaw)).mul(turn));
			float s = p.getScale();
			pose.scale(x * s, y * s, z * s);
			pose.translate(-0.5f, -0.5f, -0.5f);
			int light = bright ? LightTexture.FULL_BRIGHT : light(at);
			if (!EffectModels.renderBlock(state, pose, buffers, light)) {
				Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state, pose, buffers, light, OverlayTexture.NO_OVERLAY);
			}
			pose.popPose();
		}

		/** A box of light in a colour: every face at full strength (the usual shading by side makes it look like grey stone). */
		void glow(Vec3 at, float x, float y, float z, Quaternionf turn, int rgb) {
			new Stage(p, partial, cam, pose, type -> new Glow(buffers.getBuffer(type), rgb), feet, fwd, right, yaw).box(LIGHT, at, x, y, z, turn, true);
		}

		/** A thin bar of a material from a to b. */
		void bar(BlockState state, Vec3 a, Vec3 b, float thick, boolean bright) {
			Vec3 d = b.subtract(a);
			if (d.lengthSqr() < 1e-6) return;
			// (box turns with the player first: take that back out, then point z along the bar)
			Quaternionf turn = new Quaternionf().rotationY((float) -Math.toRadians(180 - yaw))
					.mul(new Quaternionf().rotationTo(new Vector3f(0, 0, 1), new Vector3f((float) d.x, (float) d.y, (float) d.z).normalize()));
			box(state, a.add(b).scale(0.5), thick, thick, (float) d.length() / p.getScale() + thick * 0.5f, turn, bright);
		}
	}

	/** Passes a model's vertices on tinted, and all facing up, so no side is shaded. */
	private record Glow(VertexConsumer to, int rgb) implements VertexConsumer {
		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			to.addVertex(x, y, z);
			return this;
		}

		@Override
		public VertexConsumer setColor(int r, int g, int b, int a) {
			to.setColor(r * (rgb >> 16 & 255) / 255, g * (rgb >> 8 & 255) / 255, b * (rgb & 255) / 255, a);
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			to.setUv(u, v);
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			to.setUv1(u, v);
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			to.setUv2(u, v);
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			to.setNormal(0, 1, 0);
			return this;
		}
	}

	private static final int GLOW = 0xFFF8E0, GLOW_GOLD = 0xFFD45C;

	private static Quaternionf turn(float x, float y, float z) {
		return new Quaternionf().rotationYXZ(y, x, z);
	}

	private static final Quaternionf NONE = new Quaternionf();

	/** 0 before {@code from}, 1 after {@code to}, smooth between. */
	private static float ramp(float t, float from, float to) {
		float u = Mth.clamp((t - from) / (to - from), 0f, 1f);
		return u * u * (3 - 2 * u);
	}

	/** Thrown from a to b, {@code high} blocks over the straight line at the middle. */
	private static Vec3 toss(Vec3 a, Vec3 b, double u, double high) {
		return a.lerp(b, u).add(0, high * 4 * u * (1 - u), 0);
	}

	private static Vec3 palm(AbstractClientPlayer p, boolean right, float partial, double up) {
		return ArmPose.point(p, right, partial, ArmPose.middle(p, right), 10f, 0f).add(0, up * p.getScale(), 0);
	}

	private static Vec3 between(AbstractClientPlayer p, float partial) {
		return ArmPose.fingertip(p, true, partial).add(ArmPose.fingertip(p, false, partial)).scale(0.5);
	}

	/** The top of the head, wherever the body has it. */
	private static Vec3 overHead(AbstractClientPlayer p, float partial, double up) {
		Vec3 neck = ArmPose.point(p, true, partial, 5f, 0f, 0f);
		Vec3 other = ArmPose.point(p, false, partial, -5f, 0f, 0f);
		Vec3 feet = ArmPose.feet(p, partial);
		Vec3 mid = neck.add(other).scale(0.5);
		return new Vec3((mid.x + feet.x) / 2, feet.y + (1.88 + up) * p.getScale(), (mid.z + feet.z) / 2);
	}

	// ---------------------------------------------------------------
	// Drawn every frame
	// ---------------------------------------------------------------

	private static final BlockState LIGHT = Blocks.WHITE_CONCRETE.defaultBlockState(), CRYSTAL = Blocks.REDSTONE_BLOCK.defaultBlockState();
	private static final ItemStack[] PEBBLES = {new ItemStack(Items.COBBLESTONE), new ItemStack(Items.STONE), new ItemStack(Items.ANDESITE)};
	private static final float[] PEBBLE_SIZE = {0.2f, 0.16f, 0.12f};
	private static final ItemStack[] ELEMENTS = {new ItemStack(Items.FIRE_CHARGE), new ItemStack(Items.HEART_OF_THE_SEA), new ItemStack(Items.WIND_CHARGE)};
	private static final ItemStack[] SIGNS = {new ItemStack(Items.STONE), new ItemStack(Items.PAPER), new ItemStack(Items.SHEARS)};
	private static final ItemStack WILTED = new ItemStack(Items.DEAD_BUSH), COIN = new ItemStack(Items.GOLD_NUGGET), SKULL = new ItemStack(Items.SKELETON_SKULL),
			DARK_SKULL = new ItemStack(Items.WITHER_SKELETON_SKULL);
	private static final Item[] FLOWERS = {Items.POPPY, Items.CORNFLOWER, Items.OXEYE_DAISY, Items.PINK_TULIP, Items.ALLIUM};

	/** Draws what this idle plays with, {@code t} ticks in. True when something was drawn. */
	static boolean draw(AbstractClientPlayer p, Idle idle, int extra, float t, float partial, Vec3 cam, PoseStack pose, MultiBufferSource buffers) {
		Stage s = new Stage(p, partial, cam, pose, buffers, ArmPose.feet(p, partial), ArmPose.forward(p, partial), ArmPose.right(p, partial),
				Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot));
		switch (idle) {
			case EARTH_PEBBLES -> {
				for (int i = 0; i < 3; i++) {
					Vec3 at = pebble(s, i, t);
					if (at == null) continue;
					float spin = t < PEBBLE_UP[i] + PEBBLE_FLIGHT ? (t - PEBBLE_UP[i]) * 0.5f : t > PEBBLE_FALL ? (Math.min(t, PEBBLE_FALL + 14) - PEBBLE_FALL) * 0.4f : 0;
					float size = PEBBLE_SIZE[i] * ramp(t, PEBBLE_UP[i], PEBBLE_UP[i] + 2) * (1 - ramp(t, 112 + 3 * i, 120 + 3 * i));
					s.item(PEBBLES[i], at, size, turn(spin, i * 0.9f + spin * 0.6f, 0), false);
				}
			}
			case EARTH_STOMP -> {
				BlockState ground = groundUnder(p);
				float up = t < STOMP_SINK ? ramp(t, STOMP, STOMP + 5) + 0.16f * ramp(t, STOMP + 2, STOMP + 5) * (1 - ramp(t, STOMP + 5, STOMP + 9)) : 1 - ramp(t, STOMP_SINK, STOMP_SINK + 9);
				if (up <= 0.01f) return false;
				s.box(ground, s.at(0.64, 0.13, 0.31 * up - 0.2), 0.44f, 0.4f, 0.4f, turn(0.04f, 0.25f, 0.03f), false);
			}
			case LIGHT_SUN -> {
				Vec3 at = sun(p, t, partial);
				float size = 0.17f * ramp(t, SUN_ON, SUN_ON + 7) * (1 - ramp(t, SUN_OUT - 3, SUN_OUT));
				s.glow(at, size, size, size, turn(t * 0.13f, t * 0.1f, 0), GLOW);
				s.glow(at, size, size, size, turn(t * 0.13f + 0.78f, t * 0.1f + 0.78f, 0.6f), GLOW_GOLD);
			}
			case LIGHT_HALO -> {
				float size = ramp(t, 0, 8) * (1 - ramp(t, 112, 120)), held = ramp(t, HALO_TAKE - 1, HALO_TAKE + 2) * (1 - ramp(t, HALO_LEAVE - 1, HALO_LEAVE + 3));
				if (size <= 0.01f) return false;
				Vec3 home = overHead(p, partial, 0.28 + 0.03 * Mth.sin(t * 0.15f)), at = home.lerp(between(p, partial).add(s.fwd.scale(0.05)), held);
				// flat over the head, stood up to be looked at
				float stand = 1.35f * ramp(t, 18, 28) * (1 - ramp(t, 86, 95));
				Quaternionf tilt = turn(stand, 0, 0);
				for (int i = 0; i < 12; i++) {
					float a = i * Mth.TWO_PI / 12 + t * 0.03f;
					Vector3f o = tilt.transform(new Vector3f(Mth.cos(a) * 0.25f * size, 0, Mth.sin(a) * 0.25f * size)).rotateY((float) Math.toRadians(180 - s.yaw)).mul(p.getScale());
					s.glow(at.add(o.x, o.y, o.z), 0.05f * size, 0.045f * size, 0.14f * size, new Quaternionf(tilt).rotateY(-a), GLOW_GOLD);
				}
			}
			case LIGHT_DAZZLE -> {
				if (t < 12 || t > DAZZLE + 2) return false;
				float size = 0.05f + 0.2f * ramp(t, 12, DAZZLE) + 0.02f * Mth.sin(t * 0.9f);
				if (t > DAZZLE) size *= 2.2f * (1 - (t - DAZZLE) / 2f);
				Vec3 at = between(p, partial).add(0, 0.1, 0);
				s.glow(at, size, size, size, turn(t * 0.2f, t * 0.15f, 0), GLOW);
				s.glow(at, size, size, size, turn(t * 0.2f + 0.78f, t * 0.15f + 0.78f, 0.6f), GLOW_GOLD);
			}
			case BLOOD_CRYSTAL -> {
				if (t < 10 || t > CRYSTAL_CRUSH) return false;
				Vec3 at = bloodDrop(p, t, partial);
				float set = ramp(t, CRYSTAL_SET - 5, CRYSTAL_SET + 2), drop = 0.07f * (1 - set) * ramp(t, 10, 14);
				s.box(CRYSTAL, at, drop, drop, drop, turn(t * 0.3f, t * 0.2f, 0), true);
				if (set > 0) {
					float spin = t * 0.09f + (t > CRYSTAL_TOSS ? (Math.min(t, CRYSTAL_CATCH) - CRYSTAL_TOSS) * 0.5f : 0);
					s.box(CRYSTAL, at, 0.1f * set, 0.22f * set, 0.1f * set, turn(0.25f, spin, 0), true);
					s.box(CRYSTAL, at, 0.07f * set, 0.3f * set, 0.07f * set, turn(0.25f, spin + 0.78f, 0), true);
				}
			}
			case HEALER_FLOWER -> {
				float gone = ramp(t, 103, 110);
				Vec3 at = palm(p, false, partial, 0.17).add(s.fwd.scale(gone * 0.5)).add(0, gone * 0.5, 0);
				ItemStack flower = t < FLOWER_BLOOM ? WILTED : new ItemStack(FLOWERS[Math.floorMod(p.getId(), FLOWERS.length)]);
				float size = 0.3f * ramp(t, 6, 14) * (1 - gone) * (t < FLOWER_BLOOM ? 1 : 0.75f + 0.25f * ramp(t, FLOWER_BLOOM, FLOWER_BLOOM + 5));
				s.item(flower, at, size, turn(0, 0.5f + gone * 4, t < FLOWER_BLOOM ? 0.2f * Mth.sin(t * 0.2f) : 0), false);
			}
			case CHRONO_COIN -> {
				if (t < 9 || t > 119) return false;
				s.item(COIN, coin(s, t), 0.2f * ramp(t, 9, 12) * (1 - ramp(t, 115, 119)), coinTurn(t), false);
			}
			case BLACK_WHISPER -> {
				if (t < WHISPER_IN || t > WHISPER_SHOO + 11) return false;
				float size = 0.26f * ramp(t, WHISPER_IN, WHISPER_IN + 8) * (1 - ramp(t, WHISPER_SHOO + 4, WHISPER_SHOO + 11));
				boolean left = t > (WHISPER_SIDE + 84) / 2f;
				// it looks at the ear, its jaw going a little with the words
				s.item(DARK_SKULL, skull(s, t), size, turn(0.12f * Mth.sin(t * 1.1f), (left ? 1 : -1) * 1.2f + (t > WHISPER_SHOO ? (t - WHISPER_SHOO) * 0.6f : 0), 0), false);
			}
			case ELEMENT_JUGGLE -> {
				for (int b = 0; b < 3; b++) {
					float size = 0.17f * ramp(t, 5 + 3 * b, 11 + 3 * b) * (1 - ramp(t, 107, 110));
					s.item(ELEMENTS[b], ball(p, b, t, partial), size, turn(t * 0.15f, t * 0.22f + b, 0), true);
				}
			}
			case SUMMONER_SKULL -> {
				if (t < SKULL_UP || t > SKULL_GONE) return false;
				float nod = 0;
				for (int at : SKULL_PATS) nod += 0.35f * Math.max(0, 1 - Math.abs(t - at) / 3f);
				// it faces the way it hops, then him
				float look = Mth.PI * ramp(t, 10, 18) - 0.35f * ramp(t, 36, 42) + 0.5f * ramp(t, 70, 75) + Mth.PI * ramp(t, SKULL_OFF - 4, SKULL_OFF);
				s.item(SKULL, helper(s, t), 0.3f, turn(nod, look, 0.12f * Mth.sin(t * 0.35f)), false);
			}
			case BLOODMAGE_THREAD -> {
				if (t < THREAD_FROM || t > THREAD_SNAP + 7) return false;
				Vec3 a = ArmPose.fingertip(p, true, partial), b = ArmPose.fingertip(p, false, partial);
				float back = ramp(t, THREAD_SNAP, THREAD_SNAP + 7), sag = 0.1f * ramp(t, 24, 34) * (1 - ramp(t, 68, 75)), hum = 0;
				for (int at : new int[]{42, 51, 60}) if (t > at) hum += 0.035f * Math.max(0, 1 - (t - at) / 12f);
				int n = 12;
				Vec3 last = null;
				for (int i = 0; i <= n; i++) {
					double u = i / (double) n;
					// torn: each half runs back to its hand
					if (back > 0) u = u < 0.5 ? u * (1 - back) : 1 - (1 - u) * (1 - back);
					Vec3 q = a.lerp(b, u).add(0, -Math.sin(u * Math.PI) * sag + Math.sin(u * Math.PI * 2) * hum * Mth.sin(t * 2.4f), 0);
					if (last != null && !(back > 0 && i == n / 2 + 1)) s.bar(CRYSTAL, last, q, 0.022f, true);
					last = q;
				}
			}
			case PAIR_RPS -> {
				if (t < RPS_SHOW || t > 84) return false;
				float size = 0.26f * ramp(t, RPS_SHOW, RPS_SHOW + 3) * (1 - ramp(t, 78, 84));
				Vec3 at = s.at(0.3, 0, 2.1 + 0.03 * Mth.sin(t * 0.2f)); // (over the own head: in front it would hang at the other one)
				s.item(SIGNS[Math.min(2, extra & 3)], at, size, turn(0, (extra & 3) == 0 ? t * 0.06f : Mth.HALF_PI + 0.25f * Mth.sin(t * 0.12f), 0), false);
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	/** The ground the player stands on, as the rock's material (plain stone when it's nothing solid). */
	private static BlockState groundUnder(AbstractClientPlayer p) {
		BlockPos at = p.blockPosition().below();
		BlockState state = p.level().getBlockState(at);
		return state.getRenderShape() == RenderShape.MODEL && state.isCollisionShapeFullBlock(p.level(), at) ? state : Blocks.STONE.defaultBlockState();
	}

	/** Pebble i: out of the ground, up onto the pile on the palm, swaying, and down. */
	private static Vec3 pebble(Stage s, int i, float t) {
		if (t < PEBBLE_UP[i] || t > 124) return null;
		double high = 0.09;
		for (int k = 0; k < i; k++) high += PEBBLE_SIZE[k];
		high += PEBBLE_SIZE[i] / 2;
		float sway = ramp(t, 54, 78) * 0.05f * i;
		Vec3 pile = palm(s.p, true, s.partial, high).add(s.right.scale(sway * Mth.sin((t - 54) * 0.6f)));
		float land = PEBBLE_UP[i] + PEBBLE_FLIGHT;
		if (t < land) return toss(s.at(1.0, 0.1 + 0.2 * i, 0.05), pile, (t - PEBBLE_UP[i]) / PEBBLE_FLIGHT, 0.35);
		if (t < PEBBLE_FALL) return pile;
		// the top one goes first; a hop where it hits the ground, then it lies there
		float u = t - PEBBLE_FALL - (2 - i) * 1.2f, ground = 8f;
		Vec3 from = s.at(0.72, 0.3 + sway, 1.33 + high), down = s.at(0.85 + 0.12 * i, 0.55 + 0.16 * i, PEBBLE_SIZE[i] / 2), rest = s.at(0.95 + 0.2 * i, 0.65 + 0.25 * i, PEBBLE_SIZE[i] / 2);
		if (u <= 0) return pile;
		if (u < ground) {
			double q = u / ground;
			Vec3 flat = pile.lerp(down, q);
			return new Vec3(flat.x, Mth.lerp(q * q, from.y, down.y), flat.z);
		}
		return u < ground + 6 ? toss(down, rest, (u - ground) / 6, 0.14) : rest;
	}

	/** The little sun: on the right hand, along the arms and behind the neck to the left one, and back. */
	private static Vec3 sun(AbstractClientPlayer p, float t, float partial) {
		float u = t < SUN_BACK ? roll(t, SUN_GO, SUN_LEFT) : 1 - roll(t, SUN_BACK, SUN_RIGHT);
		Vec3 at = along(p, u, partial);
		// from the top of the arm into the palm as the arm comes round to the front
		return at.lerp(palm(p, true, partial, 0.2), ramp(t, SUN_RIGHT + 1, SUN_RIGHT + 10));
	}

	/** Rolling: gathers speed, runs, slows - not as hard as a smoothstep. */
	private static float roll(float t, float from, float to) {
		float u = Mth.clamp((t - from) / (to - from), 0f, 1f);
		return Mth.lerp(0.6f, u, u * u * (3 - 2 * u));
	}

	private static Vec3 along(AbstractClientPlayer p, float u, float partial) {
		float top = 3f + 1.6f;
		if (u < 0.38f) return ArmPose.point(p, true, partial, -top, Mth.lerp(u / 0.38f, 9.5f, -1f), 0f);
		if (u > 0.62f) return ArmPose.point(p, false, partial, top, Mth.lerp((u - 0.62f) / 0.38f, -1f, 9.5f), 0f);
		float v = (u - 0.38f) / 0.24f;
		Vec3 a = ArmPose.point(p, true, partial, -top, -1f, 0f), b = ArmPose.point(p, false, partial, top, -1f, 0f);
		return a.lerp(b, v).add(ArmPose.forward(p, partial).scale(-0.34 * p.getScale() * Math.sin(v * Math.PI))).add(0, 0.05 * Math.sin(v * Math.PI), 0);
	}

	/** Blood's drop circling the raised fingers ever tighter, then the crystal over the palm, thrown up and caught. */
	private static Vec3 bloodDrop(AbstractClientPlayer p, float t, float partial) {
		Vec3 over = palm(p, true, partial, 0.24);
		if (t < CRYSTAL_SET) {
			float u = (t - 10) / (CRYSTAL_SET - 10), a = t * 0.22f + u * u * 9f, r = 0.24f * (1 - u * u);
			return over.add(Math.cos(a) * r, -0.16 * (1 - u) + 0.06 * Math.sin(a * 0.5), Math.sin(a) * r);
		}
		if (t < CRYSTAL_TOSS || t > CRYSTAL_CATCH) return over;
		return toss(over, over, (t - CRYSTAL_TOSS) / (CRYSTAL_CATCH - CRYSTAL_TOSS), 0.62);
	}

	/** Where time stands still for the coin: before his eyes, a fingertip away. */
	private static Vec3 coinStop(Stage s) {
		return s.at(0.72, 0.28, 1.76);
	}

	private static Vec3 coin(Stage s, float t) {
		Vec3 hand = palm(s.p, true, s.partial, 0.14), stop = coinStop(s);
		if (t < COIN_FLIP) return hand;
		if (t < COIN_STOP) {
			float u = (t - COIN_FLIP) / (COIN_STOP - COIN_FLIP);
			return hand.lerp(stop, 1 - (1 - u) * (1 - u));
		}
		if (t < COIN_SNAP) return stop.add(s.fwd.scale(t > COIN_POKE ? 0.05 * ramp(t, COIN_POKE, COIN_POKE + 2) : 0));
		if (t < COIN_CATCH) {
			float u = (t - COIN_SNAP) / (COIN_CATCH - COIN_SNAP);
			return stop.lerp(hand, u * u);
		}
		// under the right hand onto the left wrist, and there it stays
		Vec3 wrist = ArmPose.point(s.p, false, s.partial, ArmPose.middle(s.p, false), 8.5f, -2.4f);
		return hand.add(0, -0.1, 0).lerp(wrist, ramp(t, COIN_CATCH + 3, COIN_SLAP));
	}

	private static Quaternionf coinTurn(float t) {
		float fly = Mth.clamp(t - COIN_FLIP, 0, COIN_STOP - COIN_FLIP) * 1.1f;
		// poked, it swings a little on the spot
		float poke = t > COIN_POKE && t < COIN_SNAP ? 0.9f * Mth.sin((t - COIN_POKE) * 0.7f) * Math.max(0, 1 - (t - COIN_POKE) / 16f) : 0;
		float fall = Mth.clamp(t - COIN_SNAP, 0, COIN_CATCH - COIN_SNAP) * 1.3f;
		return t > COIN_CATCH + 4 ? turn(Mth.HALF_PI, 0, 0) : turn(fly + fall, poke + 0.35f, 0);
	}

	/** The Black Mage's whisperer: from behind to the right ear, a step back, round behind the head to the left, and swatted off. */
	private static Vec3 skull(Stage s, float t) {
		double bob = 0.025 * Mth.sin(t * 0.25f);
		Vec3 behind = s.at(-0.7, 0.5, 1.25), right = s.at(0.02, 0.52, 1.66 + bob), off = s.at(0.2, 0.75, 1.7 + bob), back = s.at(-0.6, 0, 1.85), left = s.at(0.05, -0.54, 1.68 + bob);
		if (t < 54) return behind.lerp(right, ramp(t, WHISPER_IN, WHISPER_IN + 12));
		if (t < WHISPER_SIDE) return right.lerp(off, ramp(t, 54, 59));
		if (t < WHISPER_SHOO) {
			float u = ramp(t, WHISPER_SIDE, WHISPER_SIDE + 12);
			return off.lerp(back, Math.min(1, u * 2)).lerp(left, Math.max(0, u * 2 - 1));
		}
		float u = (t - WHISPER_SHOO) / 11;
		return left.add(s.right.scale(-1.1 * u)).add(s.fwd.scale(0.5 * u)).add(0, 0.35 * u, 0);
	}

	/** Ball b of the Elementalist's cascade: every third throw is its own; thrown up and in, caught in the other hand. */
	private static Vec3 ball(AbstractClientPlayer p, int b, float t, float partial) {
		int air = 2 * JUGGLE_BEAT;
		Vec3 at = palm(p, b % 2 == 0, partial, b == 2 ? 0.2 : 0.1);
		for (int k = b; k < JUGGLE_THROWS; k += 3) {
			float from = JUGGLE_FROM + k * JUGGLE_BEAT;
			if (t < from) break;
			boolean right = k % 2 == 0;
			Vec3 out = palm(p, right, partial, 0.1), in = palm(p, !right, partial, 0.1);
			at = t < from + air ? toss(out, in, (t - from) / air, 0.75) : in;
		}
		return at.lerp(between(p, partial).add(0, 0.05, 0), ramp(t, 103, 109));
	}

	/** The Summoner's small helper: out of the ground, onto the left hand, off again and under. */
	private static Vec3 helper(Stage s, float t) {
		Vec3 hole = s.at(1.0, -0.15, 0), up = hole.add(0, 0.14 * s.p.getScale(), 0), hand = palm(s.p, false, s.partial, 0.24);
		if (t < SKULL_HOP) return hole.add(0, -0.2, 0).lerp(up, ramp(t, SKULL_UP, SKULL_UP + 9));
		if (t < SKULL_LAND) return toss(up, hand, (t - SKULL_HOP) / (SKULL_LAND - SKULL_HOP), 0.4);
		if (t < SKULL_OFF) return hand;
		if (t < SKULL_DOWN) return toss(hand, up, (t - SKULL_OFF) / (SKULL_DOWN - SKULL_OFF), 0.3);
		return up.add(0, -0.36 * ramp(t, SKULL_DOWN + 2, SKULL_GONE), 0);
	}

	// ---------------------------------------------------------------
	// Every tick
	// ---------------------------------------------------------------

	private static boolean in(int t, int[] times) {
		for (int at : times) if (at == t) return true;
		return false;
	}

	/** Ticks since the last of {@code times} (999 before the first). */
	private static int since(int t, int[] times) {
		int s = 999;
		for (int at : times) if (t >= at) s = t - at;
		return s;
	}

	private static void puff(Minecraft mc, ParticleOptions what, Vec3 at, int n, double wide, double speed, RandomSource r) {
		for (int i = 0; i < n; i++) add(mc, what, jitter(at, r, wide), r.nextGaussian() * speed, r.nextDouble() * speed, r.nextGaussian() * speed);
	}

	private static void ring(Minecraft mc, ParticleOptions what, Vec3 c, Vec3 x, Vec3 y, double radius, int n, double phase) {
		for (int k = 0; k < n; k++) {
			double a = phase + Math.PI * 2 * k / n;
			add(mc, what, c.add(x.scale(Math.cos(a) * radius)).add(y.scale(Math.sin(a) * radius)), 0, 0, 0);
		}
	}

	/** A spot on the held staff, {@code up} pixels along it from the grip. */
	private static Vec3 staff(AbstractClientPlayer p, float up) {
		boolean right = p.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
		Matrix4f m = ArmPose.held(p, right, 1f);
		Vector3f v = m.transformPosition(new Vector3f(0, (up - 4f) / 16f, 1f / 16f));
		return new Vec3(v.x, v.y, v.z);
	}

	static void effects(Minecraft mc, AbstractClientPlayer p, IdleFx.State st, Idle idle, int t) {
		RandomSource r = p.getRandom();
		float partial = 1f;
		Vec3 fwd = ArmPose.forward(p, 1f), right = ArmPose.right(p, 1f), feet = ArmPose.feet(p, 1f), up = new Vec3(0, 1, 0);
		Stage s = new Stage(p, partial, Vec3.ZERO, null, null, feet, fwd, right, p.yBodyRot);
		var ground = new BlockParticleOption(ParticleTypes.BLOCK, groundUnder(p));
		switch (idle) {
			case EARTH_PEBBLES -> {
				for (int i = 0; i < 3; i++) {
					if (t == PEBBLE_UP[i]) {
						puff(mc, ground, s.at(1.0, 0.1 + 0.2 * i, 0.05), 6, 0.1, 0.05, r);
						sound(mc, p, AuraSounds.GRAVEL_HIT.value(), 0.3f, 1.2f + 0.1f * i);
					}
					if (t == PEBBLE_UP[i] + PEBBLE_FLIGHT) sound(mc, p, AuraSounds.STONE_HIT.value(), 0.35f, 1.2f + 0.25f * i);
					if (t == PEBBLE_FALL + Math.round((2 - i) * 1.2f) + 8) {
						puff(mc, ground, s.at(0.85 + 0.12 * i, 0.55 + 0.16 * i, 0.05), 4, 0.08, 0.04, r);
						sound(mc, p, AuraSounds.STONE_HIT.value(), 0.35f, 1.5f - 0.2f * i);
					}
				}
			}
			case EARTH_STOMP -> {
				if (t == STOMP) {
					puff(mc, ground, s.at(0.1, 0.12, 0.05), 14, 0.2, 0.1, r);
					puff(mc, ground, s.at(0.64, 0.13, 0.1), 18, 0.25, 0.12, r);
					sound(mc, p, AuraSounds.MACE_SMASH_GROUND.value(), 0.22f, 1.3f);
					sound(mc, p, AuraSounds.STONE_BREAK.value(), 0.4f, 0.7f);
				}
				if (t == 35) sound(mc, p, AuraSounds.STONE_HIT.value(), 0.3f, 0.9f);
				if (t >= STOMP_SINK && t < STOMP_SINK + 8 && t % 2 == 0) puff(mc, ground, s.at(0.64, 0.13, 0.05), 3, 0.25, 0.03, r);
				if (t == STOMP_SINK) sound(mc, p, AuraSounds.GRAVEL_BREAK.value(), 0.3f, 0.7f);
			}
			case EARTH_DUST -> {
				if (in(t, DUST_STROKES)) {
					// under the brushing hand: the other shoulder
					boolean first = t < 30;
					Vec3 shoulder = ArmPose.point(p, !first, 1f, ArmPose.middle(p, !first), 0f, -2f);
					puff(mc, GRIT, shoulder, 6, 0.12, 0.3, r);
					sound(mc, p, AuraSounds.WOOL_HIT.value(), 0.25f, 1.3f);
				}
				if (in(t, DUST_CLAPS)) {
					Vec3 hands = between(p, 1f);
					puff(mc, GRIT_PALE, hands, 14, 0.14, 0.6, r);
					puff(mc, ParticleTypes.WHITE_ASH, hands, 8, 0.15, 0.02, r);
					sound(mc, p, AuraSounds.WOOL_HIT.value(), 0.5f, 1.7f);
				}
				if (t > 64 && t < 78) puff(mc, GRIT_PALE, between(p, 1f).lerp(ArmPose.mouth(p, 1f), 0.6), 1, 0.2, 0.2, r);
				if (t == 73 || t == 80) {
					breath(mc, ArmPose.mouth(p, 1f), fwd, 4, r);
					sound(mc, p, AuraSounds.PLAYER_BURP.value(), 0.1f, 1.9f);
				}
			}
			case LIGHT_SUN -> {
				if (t < SUN_ON || t > SUN_OUT) return;
				Vec3 at = sun(p, t, 1f);
				if (t % 2 == 0) add(mc, r.nextBoolean() ? SUN : SUN_PALE, jitter(at, r, 0.1), 0, 0, 0);
				if (t == SUN_ON) sound(mc, p, AuraSounds.AMETHYST_CLUSTER_PLACE.value(), 0.4f, 1.6f);
				if (t == SUN_GO || t == SUN_BACK) sound(mc, p, AuraSounds.NOTE_BLOCK_CHIME.value(), 0.12f, t == SUN_GO ? 1.2f : 1.5f);
				if (t == (SUN_GO + SUN_LEFT) / 2 || t == (SUN_BACK + SUN_RIGHT) / 2) sound(mc, p, AuraSounds.NOTE_BLOCK_CHIME.value(), 0.08f, 1.8f);
				if (t == SUN_OUT) {
					Vec3 fist = ArmPose.hand(p, true, 1f);
					puff(mc, SUN, fist, 10, 0.12, 0.5, r);
					for (int i = 0; i < 5; i++) add(mc, ParticleTypes.END_ROD, fist, r.nextGaussian() * 0.04, r.nextDouble() * 0.05, r.nextGaussian() * 0.04);
					sound(mc, p, AuraSounds.NOTE_BLOCK_BELL.value(), 0.15f, 1.6f);
				}
			}
			case LIGHT_HALO -> {
				if (t == HALO_TAKE) sound(mc, p, AuraSounds.AMETHYST_CLUSTER_HIT.value(), 0.35f, 1.5f);
				if (t >= 31 && t <= 37) breath(mc, ArmPose.mouth(p, 1f), between(p, 1f).subtract(ArmPose.mouth(p, 1f)).normalize(), 2, r);
				if (t >= 43 && t <= 73) {
					if (t % 5 == 3) sound(mc, p, AuraSounds.WOOL_HIT.value(), 0.12f, 1.8f);
					if (t % 4 == 0) add(mc, SUN_PALE, jitter(ArmPose.fingertip(p, true, 1f), r, 0.08), 0, 0.1, 0);
				}
				if (t == 80) {
					Vec3 glint = between(p, 1f).add(right.scale(0.18)).add(0, 0.18, 0);
					for (int i = 0; i < 4; i++) add(mc, ParticleTypes.END_ROD, glint, r.nextGaussian() * 0.02, r.nextGaussian() * 0.02, r.nextGaussian() * 0.02);
					sound(mc, p, AuraSounds.NOTE_BLOCK_BELL.value(), 0.18f, 2.0f);
				}
				if (t == HALO_LEAVE) sound(mc, p, AuraSounds.AMETHYST_CLUSTER_PLACE.value(), 0.35f, 1.3f);
			}
			case LIGHT_DAZZLE -> {
				Vec3 c = between(p, 1f).add(0, 0.1, 0);
				if (t >= 14 && t < DAZZLE && t % 2 == 0) {
					double a = r.nextDouble() * Math.PI * 2;
					Vec3 o = new Vec3(Math.cos(a) * 0.35, r.nextDouble() * 0.3 - 0.1, Math.sin(a) * 0.35);
					add(mc, SUN, c.add(o), -o.x * 2, -o.y * 2, -o.z * 2);
				}
				if (t == 14) sound(mc, p, AuraSounds.BEACON_AMBIENT.value(), 0.25f, 1.9f);
				if (t == DAZZLE) {
					add(mc, ParticleTypes.FLASH, c, 0, 0, 0);
					for (int i = 0; i < 16; i++) add(mc, ParticleTypes.END_ROD, c, r.nextGaussian() * 0.12, r.nextGaussian() * 0.12, r.nextGaussian() * 0.12);
					sound(mc, p, AuraSounds.FIREWORK_ROCKET_BLAST.value(), 0.25f, 1.7f);
				}
				// stars round the head
				if (t > 44 && t < 82) ring(mc, t % 2 == 0 ? SUN : SUN_PALE, overHead(p, 1f, 0.12), right, fwd, 0.32, 3, t * 0.3);
			}
			case BLOOD_CRYSTAL -> {
				if (t >= 10 && t < CRYSTAL_SET) {
					for (float f = 0.25f; f <= 1f; f += 0.25f) add(mc, BLOOD, bloodDrop(p, t - 1 + f, 1f), 0, 0, 0);
					if (t % 12 == 0) sound(mc, p, AuraSounds.BUBBLE_COLUMN_BUBBLE_POP.value(), 0.15f, 0.7f + t * 0.01f);
				}
				if (t == CRYSTAL_SET) {
					puff(mc, BLOOD, palm(p, true, 1f, 0.24), 8, 0.1, 0.3, r);
					sound(mc, p, AuraSounds.AMETHYST_CLUSTER_PLACE.value(), 0.5f, 0.8f);
				}
				if (t == CRYSTAL_TOSS) sound(mc, p, AuraSounds.AMETHYST_CLUSTER_HIT.value(), 0.35f, 1.4f);
				if (t == CRYSTAL_CATCH) sound(mc, p, AuraSounds.AMETHYST_CLUSTER_HIT.value(), 0.45f, 1.0f);
				if (t == CRYSTAL_CRUSH) {
					Vec3 fist = ArmPose.hand(p, true, 1f).add(0, 0.1, 0);
					puff(mc, new BlockParticleOption(ParticleTypes.BLOCK, CRYSTAL), fist, 12, 0.1, 0.1, r);
					puff(mc, BLOOD_DARK, fist, 12, 0.18, 0.4, r);
					sound(mc, p, AuraSounds.AMETHYST_CLUSTER_BREAK.value(), 0.5f, 0.7f);
				}
			}
			case BLOOD_PULSE -> {
				Vec3 chest = feet.add(0, 1.15 * p.getScale(), 0).add(fwd.scale(0.24 * p.getScale()));
				int k = since(t, PULSE);
				if (k == 0) {
					sound(mc, p, AuraSounds.WARDEN_HEARTBEAT.value(), 0.35f, 1.1f);
					puff(mc, BLOOD, ArmPose.fingertip(p, true, 1f), 2, 0.04, 0, r);
				}
				if (k == 1 || k == 4) ring(mc, BLOOD_FINE, chest, right, up, 0.1 + 0.05 * k, 8 + k, k * 0.2);
			}
			case BLOOD_FLICK -> {
				Vec3 tip = ArmPose.fingertip(p, true, 1f);
				var drop = new BlockParticleOption(ParticleTypes.BLOCK, CRYSTAL);
				if (t >= 8 && t < 30 && t % 5 == 0) {
					add(mc, drop, tip, 0, -0.05, 0);
					add(mc, BLOOD, tip, 0, -0.3, 0);
					sound(mc, p, AuraSounds.POINTED_DRIPSTONE_DRIP_WATER.value(), 0.5f, 0.8f);
				}
				if (in(t, FLICKS)) {
					Vec3 out = fwd.add(right.scale(0.7)).normalize();
					for (int i = 0; i < 12; i++) {
						double v = 0.12 + r.nextDouble() * 0.2;
						add(mc, drop, jitter(tip, r, 0.05), out.x * v + r.nextGaussian() * 0.04, 0.05 + r.nextDouble() * 0.08, out.z * v + r.nextGaussian() * 0.04);
					}
					puff(mc, BLOOD, tip.add(out.scale(0.15)), 6, 0.1, 0.5, r);
					sound(mc, p, AuraSounds.PLAYER_ATTACK_SWEEP.value(), 0.12f, 1.8f);
					sound(mc, p, AuraSounds.GENERIC_SPLASH.value(), 0.08f, 1.9f);
				}
				if (t == 69 || t == 75) sound(mc, p, AuraSounds.WOOL_HIT.value(), 0.2f, 1.1f);
			}
			case MAGE_TWIRL -> {
				if (t >= 12 && t < TWIRL_CATCH) {
					add(mc, VIOLET, staff(p, 13f), 0, 0, 0);
					add(mc, CYAN, staff(p, -13f), 0, 0, 0);
				}
				if (t == 16 || t == 23 || t == 30 || t == 37) sound(mc, p, AuraSounds.PLAYER_ATTACK_SWEEP.value(), 0.1f, 1.6f + (t - 16) * 0.015f);
				if (t == TWIRL_TOSS) sound(mc, p, AuraSounds.PLAYER_ATTACK_SWEEP.value(), 0.16f, 1.3f);
				if (t == TWIRL_CATCH) sound(mc, p, AuraSounds.WOOD_HIT.value(), 0.4f, 1.4f);
				if (t == TWIRL_PLANT) sound(mc, p, AuraSounds.WOOD_HIT.value(), 0.6f, 0.8f);
				if (t >= TWIRL_PLANT && t < TWIRL_PLANT + 6) ring(mc, VIOLET, s.at(0.6, 0.25, 0.06), right, fwd, 0.12 + 0.09 * (t - TWIRL_PLANT), 12, t);
			}
			case MAGE_DOZE -> {
				if (t == DOZE_PLANT) sound(mc, p, AuraSounds.WOOD_HIT.value(), 0.4f, 0.9f);
				if (t >= DOZE_OFF && t < DOZE_SLIP) {
					// the bubble at his nose: out with every breath
					float b = 0.5f - 0.5f * Mth.cos((t - DOZE_OFF) * Mth.TWO_PI / 29f);
					if (b > 0.1f) IdleFx.sphere(mc, ArmPose.mouth(p, 1f).add(fwd.scale(0.08)).add(0, -0.05, 0), 0.03 + 0.1 * b, r);
					if ((t - DOZE_OFF) % 29 == 4) sound(mc, p, AuraSounds.BREEZE_INHALE.value(), 0.06f, 0.6f);
				}
				if (t == DOZE_SLIP) {
					puff(mc, ParticleTypes.SPLASH, ArmPose.mouth(p, 1f), 6, 0.1, 0.1, r);
					sound(mc, p, AuraSounds.BUBBLE_COLUMN_BUBBLE_POP.value(), 0.6f, 1.2f);
				}
				if (t == DOZE_SLIP + 2) sound(mc, p, AuraSounds.WOOD_HIT.value(), 0.5f, 1.2f);
			}
			case MAGE_RUNE -> {
				if (t >= RUNE_FROM && t <= RUNE_TO) {
					for (float f = 0f; f < 1f; f += 1 / 3f) st.points.add(ArmPose.fingertip(p, true, f));
					if (t % 8 == 0) sound(mc, p, AuraSounds.AMETHYST_BLOCK_HIT.value(), 0.25f, 1.2f + (t - RUNE_FROM) * 0.015f);
				}
				// it hangs there, then stutters
				if (t >= RUNE_FROM && t < RUNE_POP && (t < 55 || r.nextInt(3) > 0)) {
					for (int i = t % 2; i < st.points.size(); i += 2) add(mc, r.nextInt(4) == 0 ? CYAN : VIOLET, st.points.get(i), 0, 0, 0);
				}
				if (t == 48) sound(mc, p, AuraSounds.ENCHANTMENT_TABLE_USE.value(), 0.25f, 1.5f);
				if (t == 56 || t == 60) sound(mc, p, AuraSounds.CANDLE_EXTINGUISH.value(), 0.4f, 1.4f);
				if (t == RUNE_POP) {
					Vec3 c = ArmPose.mouth(p, 1f).add(fwd.scale(0.35));
					for (Vec3 q : st.points) if (r.nextInt(3) == 0) add(mc, ParticleTypes.ENCHANT, q, r.nextGaussian() * 0.3, 0.3, r.nextGaussian() * 0.3);
					puff(mc, ParticleTypes.LARGE_SMOKE, c, 8, 0.2, 0.04, r);
					puff(mc, ParticleTypes.POOF, c, 6, 0.15, 0.05, r);
					st.points.clear();
					sound(mc, p, AuraSounds.FIREWORK_ROCKET_BLAST.value(), 0.3f, 1.4f);
				}
				if (t > RUNE_POP && t < 102 && t % 3 == 0) add(mc, ParticleTypes.SMOKE, jitter(p.getEyePosition(1f), r, 0.25), 0, 0.03, 0);
				if (t == 79 || t == 87) {
					breath(mc, ArmPose.mouth(p, 1f), fwd, 3, r);
					sound(mc, p, AuraSounds.PLAYER_BURP.value(), 0.1f, 1.8f);
				}
			}
			case HEALER_FLOWER -> {
				Vec3 flower = palm(p, false, 1f, 0.2);
				if (t >= 24 && t < FLOWER_BLOOM) {
					if (t % 2 == 0) add(mc, MEND, jitter(flower.lerp(ArmPose.hand(p, true, 1f), r.nextDouble()), r, 0.08), 0, -0.1, 0);
					if (t % 5 == 0) add(mc, ParticleTypes.HAPPY_VILLAGER, jitter(flower, r, 0.15), 0, 0, 0);
				}
				if (t == 26) sound(mc, p, AuraSounds.AMETHYST_BLOCK_RESONATE.value(), 0.4f, 1.4f);
				if (t == FLOWER_BLOOM) {
					puff(mc, ParticleTypes.HAPPY_VILLAGER, flower, 7, 0.2, 0, r);
					puff(mc, MEND, flower, 8, 0.12, 0.4, r);
					sound(mc, p, AuraSounds.BONE_MEAL_USE.value(), 0.5f, 1.2f);
					sound(mc, p, AuraSounds.NOTE_BLOCK_CHIME.value(), 0.15f, 1.7f);
				}
				if (t == 78) sound(mc, p, AuraSounds.SNIFFER_SNIFFING.value(), 0.25f, 1.6f);
				if (t == 83) add(mc, ParticleTypes.HEART, p.getEyePosition(1f).add(0, 0.5, 0), 0, 0, 0);
				if (t >= 103 && t < 109) puff(mc, ParticleTypes.CHERRY_LEAVES, flower.add(fwd.scale(0.3)).add(0, 0.3, 0), 2, 0.2, 0, r);
			}
			case CHRONO_COIN -> {
				Vec3 stop = coinStop(s);
				if (t == COIN_FLIP) sound(mc, p, AuraSounds.AMETHYST_CLUSTER_HIT.value(), 0.4f, 1.9f);
				if (t == COIN_STOP) sound(mc, p, AuraSounds.CHRONO_STASIS.value(), 0.25f, 1.4f);
				if (t >= COIN_STOP && t < COIN_SNAP && t % 4 == 0) ring(mc, GOLD, stop, right, up, 0.19, 8, t * 0.04);
				if (t > 32 && t < COIN_POKE && t % 10 == 0) sound(mc, p, t % 20 == 0 ? AuraSounds.CHRONO_TICK.value() : AuraSounds.CHRONO_TOCK.value(), 0.15f, 1.2f);
				if (t == COIN_POKE) {
					puff(mc, GOLD, stop, 4, 0.05, 0.2, r);
					sound(mc, p, AuraSounds.NOTE_BLOCK_BELL.value(), 0.12f, 1.9f);
				}
				if (t == COIN_SNAP) {
					puff(mc, ParticleTypes.CRIT, ArmPose.fingertip(p, true, 1f), 4, 0.05, 0.1, r);
					puff(mc, GOLD, stop, 8, 0.12, 0.4, r);
					sound(mc, p, AuraSounds.LEVER_CLICK.value(), 0.4f, 2.0f);
					sound(mc, p, AuraSounds.CHRONO_CLOCK_RESUME.value(), 0.15f, 1.5f);
				}
				if (t == COIN_SLAP) sound(mc, p, AuraSounds.WOOL_HIT.value(), 0.6f, 1.2f);
			}
			case WARDEN_KNOCK -> {
				if (t < 10 || t > 88) return;
				// the ward: on the outside of the left forearm, its rim rippling where it's hit
				float mid = ArmPose.middle(p, false) + 3.4f;
				Vec3 c = ArmPose.point(p, false, 1f, mid, 7f, 0f), x = ArmPose.point(p, false, 1f, mid, 8f, 0f).subtract(c).scale(16), y = ArmPose.point(p, false, 1f, mid, 7f, 1f).subtract(c).scale(16);
				if (t % 2 == 0 && t < 84) ring(mc, WARD, c, x, y, 0.34, 10, t * 0.05);
				int k = t >= KNOCK_PUNCH ? t - KNOCK_PUNCH : since(t, KNOCKS);
				if (k < 5) ring(mc, WARD_PALE, c, x, y, 0.07 * (k + 1), 6 + k, 0);
				if (t == 13) sound(mc, p, AuraSounds.LODESTONE_COMPASS_LOCK.value(), 0.3f, 1.4f);
				if (in(t, KNOCKS)) sound(mc, p, AuraSounds.SHIELD_BLOCK.value(), 0.25f, 1.4f);
				if (t == KNOCK_PUNCH) {
					puff(mc, ParticleTypes.CRIT, c, 10, 0.12, 0.25, r);
					sound(mc, p, AuraSounds.SHIELD_BLOCK.value(), 0.5f, 0.8f);
				}
				if (t == KNOCK_PUNCH + 2) sound(mc, p, AuraSounds.PLAYER_HURT.value(), 0.25f, 1.2f);
			}
			case BLACK_WHISPER -> {
				if (t < WHISPER_IN || t > WHISPER_SHOO + 10) return;
				Vec3 at = skull(s, t);
				if (t % 2 == 0) add(mc, HEX, jitter(at, r, 0.08), 0, -0.1, 0);
				if (t % 7 == 0) add(mc, ParticleTypes.SMOKE, at, 0, 0.01, 0);
				if (t == 24 || t == 34 || t == 45 || t == 86 || t == 93) sound(mc, p, AuraSounds.SOUL_ESCAPE.value(), 0.35f, 1.4f + r.nextFloat() * 0.3f);
				if (t == WHISPER_SHOO) sound(mc, p, AuraSounds.PLAYER_ATTACK_SWEEP.value(), 0.12f, 1.4f);
				if (t == WHISPER_SHOO + 8) {
					for (int i = 0; i < 4; i++) add(mc, ParticleTypes.SOUL, jitter(at, r, 0.1), 0, 0.05, 0);
					sound(mc, p, AuraSounds.SOUL_ESCAPE.value(), 0.5f, 0.8f);
				}
			}
			case ELEMENT_JUGGLE -> {
				if (t < 10 || t > 110) return;
				ParticleOptions[] trail = {ParticleTypes.SMALL_FLAME, dust(0x5FC8FF, 0.45f), dust(0xF4FBFF, 0.4f)};
				if (t < 106) add(mc, trail[t % 3], ball(p, t % 3, t, 1f), 0, 0, 0);
				int k = (t - JUGGLE_FROM) / JUGGLE_BEAT;
				if (t >= JUGGLE_FROM && (t - JUGGLE_FROM) % JUGGLE_BEAT == 0 && k < JUGGLE_THROWS) {
					sound(mc, p, (k % 3 == 0 ? AuraSounds.FIRECHARGE_USE : k % 3 == 1 ? AuraSounds.BUBBLE_COLUMN_BUBBLE_POP : AuraSounds.WIND_CHARGE_THROW).value(), k % 3 == 1 ? 0.35f : 0.1f, 1.8f);
				}
				if (t == 110) {
					Vec3 c = between(p, 1f);
					for (ParticleOptions what : trail) puff(mc, what, c, 8, 0.12, what == ParticleTypes.SMALL_FLAME ? 0.04 : 0.6, r);
					puff(mc, ParticleTypes.POOF, c, 5, 0.1, 0.05, r);
					sound(mc, p, AuraSounds.BREEZE_WIND_CHARGE_BURST.value(), 0.15f, 1.7f);
				}
			}
			case SUMMONER_SKULL -> {
				Vec3 hole = s.at(1.0, -0.15, 0.05);
				if (t >= SKULL_UP && t < SKULL_UP + 8 && t % 2 == 0 || t >= SKULL_DOWN + 2 && t < SKULL_GONE && t % 2 == 0) puff(mc, ground, hole, 4, 0.14, 0.05, r);
				if (t == SKULL_UP || t == SKULL_DOWN + 2) sound(mc, p, AuraSounds.ROOTED_DIRT_BREAK.value(), 0.4f, 1.3f);
				if (t == SKULL_HOP || t == SKULL_OFF) sound(mc, p, AuraSounds.BONE_BLOCK_BREAK.value(), 0.15f, 2.0f);
				if (t == 39 || t == 42 || t == 71 || t == 74) sound(mc, p, AuraSounds.NOTE_BLOCK_HAT.value(), 0.12f, 1.8f);
				if (in(t, SKULL_PATS)) {
					add(mc, MEND, palm(p, false, 1f, 0.5), 0, 0.1, 0);
					sound(mc, p, AuraSounds.WOOL_HIT.value(), 0.2f, 1.5f);
				}
				if (t == 68) add(mc, ParticleTypes.HEART, palm(p, false, 1f, 0.6), 0, 0, 0);
			}
			case BLOODMAGE_THREAD -> {
				if (t == THREAD_FROM) sound(mc, p, AuraSounds.BUBBLE_COLUMN_BUBBLE_POP.value(), 0.3f, 0.7f);
				if (t == 42 || t == 51 || t == 60) sound(mc, p, AuraSounds.NOTE_BLOCK_HARP.value(), 0.22f, t == 42 ? 0.9f : t == 51 ? 1.2f : 1.06f);
				if (t >= 24 && t < THREAD_SNAP && t % 9 == 0) add(mc, BLOOD, between(p, 1f).add(0, -0.12, 0), 0, -0.4, 0);
				if (t == THREAD_SNAP) {
					puff(mc, new BlockParticleOption(ParticleTypes.BLOCK, CRYSTAL), between(p, 1f), 10, 0.15, 0.08, r);
					puff(mc, BLOOD, between(p, 1f), 8, 0.2, 0.4, r);
					sound(mc, p, AuraSounds.NOTE_BLOCK_HARP.value(), 0.35f, 1.9f);
					sound(mc, p, AuraSounds.PLAYER_ATTACK_SWEEP.value(), 0.1f, 1.9f);
				}
			}
			case WEAPON_SHOULDER -> {
				if (t == 12 || t == 118) sound(mc, p, AuraSounds.PLAYER_ATTACK_SWEEP.value(), 0.12f, 1.2f);
				if (t == 22) sound(mc, p, AuraSounds.ARMOR_EQUIP_CHAIN.value(), 0.3f, 1.0f);
				if (in(t, SHOULDER_TAPS)) sound(mc, p, AuraSounds.ARMOR_EQUIP_CHAIN.value(), 0.18f, 1.4f);
			}
			case WEAPON_INSPECT -> {
				if (t >= INSPECT_FROM && t <= INSPECT_TO && t % 3 == 0) add(mc, ParticleTypes.CRIT, jitter(ArmPose.fingertip(p, false, 1f), r, 0.04), 0, 0, 0);
				if (t == INSPECT_FROM) sound(mc, p, AuraSounds.GRINDSTONE_USE.value(), 0.06f, 1.9f);
				if (t == INSPECT_TO + 2) {
					add(mc, ParticleTypes.END_ROD, ArmPose.fingertip(p, false, 1f), 0, 0.01, 0);
					sound(mc, p, AuraSounds.AMETHYST_CLUSTER_HIT.value(), 0.3f, 2.0f);
				}
				if (t == 81 || t == 93) sound(mc, p, AuraSounds.PLAYER_ATTACK_SWEEP.value(), 0.18f, 1.5f);
			}
			case PAIR_RPS -> {
				BendingAnimation anim = BendingAnimation.of(p);
				int extra = anim == null ? 0 : anim.idleExtra(), won = IdleMoves.result(extra & 3, extra >> 2 & 3);
				if (in(t, RPS_PUMPS)) sound(mc, p, AuraSounds.WOOL_HIT.value(), 0.25f, 1.0f + 0.15f * since(t, new int[]{13}) / 8f);
				if (t == RPS_SHOW) {
					puff(mc, ParticleTypes.CRIT, s.at(0.3, 0, 2.1), 4, 0.1, 0.1, r);
					sound(mc, p, AuraSounds.PLAYER_ATTACK_STRONG.value(), 0.15f, 1.6f);
				}
				if (t == 60 && won > 0) {
					for (int i = 0; i < 18; i++) {
						add(mc, dust(Mth.hsvToRgb(r.nextFloat(), 0.7f, 1f), 0.8f), jitter(overHead(p, 1f, 0.4), r, 0.4), r.nextGaussian(), 1, r.nextGaussian());
					}
					sound(mc, p, AuraSounds.FIREWORK_ROCKET_TWINKLE.value(), 0.25f, 1.3f);
				}
				if (t == 72 && won < 0) puff(mc, ParticleTypes.SMOKE, overHead(p, 1f, 0.15), 6, 0.15, 0.01, r);
			}
			case PAIR_BUMP -> {
				if (t == BUMP) {
					AuraType aura = ClientAuraState.playerAura(p.getId());
					Vec3 fist = ArmPose.fingertip(p, true, 1f);
					puff(mc, dust(aura == null ? 0xFFFFFF : aura.rgb, 0.8f), fist, 12, 0.1, 1.2, r);
					puff(mc, ParticleTypes.CRIT, fist, 5, 0.05, 0.2, r);
					sound(mc, p, AuraSounds.PLAYER_ATTACK_KNOCKBACK.value(), 0.2f, 1.6f);
				}
			}
			default -> {
			}
		}
	}
}
