package com.toast.aurapoints.classes.client.kits;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.client.moves.ClientMoves;
import com.toast.aurapoints.classes.client.moves.HandCurve;
import com.toast.aurapoints.classes.client.moves.MotionBlend;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.ItemAbilities;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * CLIENT ONLY. Everybody's thrown shields: flown here leg by leg as the server says, drawn as the very item the thrower holds
 * (banner and all), and not drawn in their hand meanwhile. And how the own shield moves in first person.
 */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
public final class BulwarkShield {
	private BulwarkShield() {
	}

	private static final class Flight {
		int kind, target, silent, age;
		boolean off;
		Vec3 pos, old, dir;
		float speed, tilt, tiltO;
	}

	private static final int AT = 1, HOME = 2, OVER = 3;
	private static final Map<Integer, Flight> ALL = new HashMap<>();

	static {
		Net.onClient("bulfly", BulwarkShield::leg);
	}

	private static void leg(CompoundTag t) {
		int id = t.getInt("id"), kind = t.getInt("k");
		if (kind == OVER) {
			ALL.remove(id);
			return;
		}
		Flight f = ALL.computeIfAbsent(id, k -> new Flight());
		Vec3 at = new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
		if (f.pos == null) f.old = at;
		f.pos = at;
		f.dir = new Vec3(t.getDouble("dx"), t.getDouble("dy"), t.getDouble("dz"));
		f.kind = kind;
		f.target = t.getInt("t");
		f.speed = t.getFloat("s");
		f.off = t.getBoolean("off");
		f.silent = 0;
	}

	static boolean isShield(ItemStack s) {
		return !s.isEmpty() && s.canPerformAction(ItemAbilities.SHIELD_BLOCK);
	}

	/** Which arm the shield poses are for. */
	public static boolean onRight(Player p) {
		Flight f = ALL.get(p.getId());
		boolean main = f != null ? !f.off : p.isUsingItem() && isShield(p.getUseItem()) ? p.getUsedItemHand() == InteractionHand.MAIN_HAND : isShield(p.getMainHandItem());
		return main == (p.getMainArm() == HumanoidArm.RIGHT);
	}

	/** Is what this arm holds in the air right now? */
	public static boolean away(LivingEntity who, HumanoidArm arm, ItemStack stack) {
		Flight f = ALL.isEmpty() ? null : ALL.get(who.getId());
		return f != null && isShield(stack) && (arm == who.getMainArm()) != f.off;
	}

	// ---- the flight

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (ALL.isEmpty() || mc.level == null || mc.isPaused()) return;
		ALL.entrySet().removeIf(e -> !fly(mc.level, e.getKey(), e.getValue()));
	}

	private static boolean fly(ClientLevel level, int id, Flight f) {
		Entity owner = level.getEntity(id);
		// a leg takes a second or so: no word for longer than the longest flight = the end got lost
		if (owner == null || !owner.isAlive() || ++f.silent > 90) return false;
		f.old = f.pos;
		f.age++;
		double step = f.speed;
		Vec3 aim = null;
		if (f.kind == HOME) {
			aim = owner.position().add(0, 1.2, 0);
			step = f.speed * 1.2 + 0.03 * f.age;
		} else if (f.kind == AT && level.getEntity(f.target) instanceof LivingEntity e) aim = e.position().add(0, e.getBbHeight() * 0.6, 0);
		if (aim != null) {
			Vec3 to = aim.subtract(f.pos);
			if (to.length() <= step) f.pos = aim;
			else {
				f.dir = to.normalize();
				f.pos = f.pos.add(f.dir.scale(step));
			}
		} else f.pos = f.pos.add(f.dir.scale(step));
		f.tiltO = f.tilt;
		f.tilt += (Mth.clamp((float) f.dir.y, -0.7f, 0.7f) - f.tilt) * 0.4f;
		Vec3 mid = f.old.lerp(f.pos, 0.5);
		level.addParticle(ParticleTypes.CRIT, mid.x, mid.y, mid.z, 0, 0, 0);
		// the white arc is as big as a player: not right before the eyes
		if (f.age % 2 == 0 && f.old.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) > 9) level.addParticle(ParticleTypes.SWEEP_ATTACK, f.old.x, f.old.y, f.old.z, 0.6, 0, 0);
		return true;
	}

	@SubscribeEvent
	public static void onRender(RenderLevelStageEvent event) {
		if (ALL.isEmpty() || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		float t = event.getPartialTick().getGameTimeDeltaPartialTick(true);
		Vec3 cam = event.getCamera().getPosition();
		PoseStack pose = event.getPoseStack();
		var buffers = mc.renderBuffers().bufferSource();
		for (var e : ALL.entrySet()) {
			Flight f = e.getValue();
			if (!(mc.level.getEntity(e.getKey()) instanceof LivingEntity owner)) continue;
			ItemStack held = f.off ? owner.getOffhandItem() : owner.getMainHandItem();
			ItemStack stack = isShield(held) ? held : new ItemStack(Items.SHIELD);
			Vec3 at = f.old.lerp(f.pos, t);
			// not into the own eyes
			if (owner == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson() && at.distanceToSqr(cam) < 0.8) continue;
			pose.pushPose();
			pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
			// like a disc: flat, a little tilted into its way, spinning about its own middle
			pose.mulPose(Axis.YP.rotationDegrees((float) (-Mth.atan2(f.dir.z, f.dir.x) * Mth.RAD_TO_DEG)));
			pose.mulPose(Axis.ZP.rotation(Mth.lerp(t, f.tiltO, f.tilt)));
			pose.mulPose(Axis.XP.rotationDegrees(16));
			pose.mulPose(Axis.YP.rotationDegrees((f.age + t) * 58));
			pose.mulPose(Axis.XP.rotationDegrees(-90));
			pose.scale(0.9f, 0.9f, 0.9f);
			// the item renderer moves it by half a block, and the plate lies a little beside the middle
			pose.translate(0.5, 0.5, 0.5 - 1.5 / 16);
			int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(at));
			mc.getItemRenderer().renderStatic(stack, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY, pose, buffers, mc.level, 0);
			pose.popPose();
		}
		buffers.endBatch();
	}

	// ---- first person

	@Nullable
	private static Matrix4f before;
	private static Matrix3f beforeNormal;

	/** {tick, right, up, back (blocks), turned in, tipped, rolled (degrees)}: from the shield's place in the hand; to the outside is +. */
	private static final float[][] BASH = {{0, 0, 0, 0, 0, 0, 0}, {1, 0.12f, -0.06f, 0.28f, 14, 0, 6}, {2.2f, -0.34f, 0.1f, -0.62f, -10, -8, -4}, {4.4f, -0.3f, 0.08f, -0.52f, -8, -6, -3}, {10, 0, 0, 0, 0, 0, 0}},
			THROW = {{0, 0, 0, 0, 0, 0, 0}, {1.7f, -0.6f, -0.06f, 0.2f, 38, 10, 24}, {3, 0.1f, 0.12f, -0.9f, -30, 24, -30}, {6, 0.7f, 0, -1.4f, -60, 40, -50}, {13, 0, -0.6f, 0, 0, 0, 0}},
			CATCH = {{0, 0, 0, 0, 0, 0, 0}, {1.1f, -0.06f, 0.08f, 0.32f, 8, 14, 9}, {3.4f, -0.04f, 0.05f, 0.2f, 5, 9, 6}, {9, 0, 0, 0, 0, 0, 0}},
			LEAP = {{0, 0, 0, 0, 0, 0, 0}, {2.4f, -0.2f, 0.14f, -0.2f, -6, -6, 8}, {8, -0.18f, 0.12f, -0.18f, -6, -5, 7}, {10, -0.1f, -0.14f, 0, 0, 6, 0}, {14, 0, 0, 0, 0, 0, 0}},
			UP = {{0, 0, -0.2f, 0, 0, 0, 0}, {1.4f, -0.2f, 0.62f, -0.1f, 0, -40, 0}, {4.6f, -0.2f, 0.52f, -0.1f, 0, -34, 0}, {10, 0, 0, 0, 0, 0, 0}},
			WIDE = {{0, 0, 0, 0, 0, 0, 0}, {1.7f, -0.72f, 0.02f, 0.1f, 34, 0, 10}, {3, -0.2f, 0.1f, -0.62f, -6, -6, -6}, {5.4f, 0.42f, 0.06f, -0.5f, -46, -4, -14}, {9, 0.3f, -0.08f, -0.2f, -24, 0, -6}, {16, 0, 0, 0, 0, 0, 0}},
			FINISH = {{0, 0, 0, 0, 0, 0, 0}, {1.8f, -0.22f, 0.62f, 0.15f, 0, 38, 0}, {3, -0.32f, -0.04f, -0.72f, -4, -52, 0}, {7, -0.3f, -0.08f, -0.64f, -4, -48, 0}, {18, 0, 0, 0, 0, 0, 0}};

	private static float[][] keys(Move m) {
		return switch (m) {
			case SHIELD_BASH -> BASH;
			case SHIELD_THROW -> THROW;
			case SHIELD_CATCH -> CATCH;
			case COVER_LEAP -> LEAP;
			case BASH_WIDE -> WIDE;
			case FINISH_SHIELD -> FINISH;
			default -> UP;
		};
	}

	private static final Move[] MOVES = {Move.SHIELD_BASH, Move.SHIELD_THROW, Move.SHIELD_CATCH, Move.COVER_LEAP, Move.SPRING, Move.BASH_WIDE, Move.FINISH_SHIELD};

	private static final MotionBlend BLEND = new MotionBlend();

	/** Is the shield in the own hand moved (or left out) here right now? */
	static boolean draws(LocalPlayer p) {
		boolean main = isShield(p.getMainHandItem());
		if (!main && !isShield(p.getOffhandItem())) return false;
		if (ALL.containsKey(p.getId())) return true;
		for (Move m : MOVES) if (ClientMoves.time(p.getId(), m, 0) >= 0) return true;
		return false;
	}

	@SubscribeEvent
	public static void onHand(RenderHandEvent event) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null) return;
		var top = event.getPoseStack().last();
		// both hands are drawn on the same stack: what we did to it for the first one goes before the second
		if (event.getHand() == InteractionHand.OFF_HAND && before != null) {
			top.pose().set(before);
			top.normal().set(beforeNormal);
		}
		before = null;
		if (!isShield(event.getItemStack())) return;
		HumanoidArm arm = event.getHand() == InteractionHand.MAIN_HAND ? p.getMainArm() : p.getMainArm().getOpposite();
		if (away(p, arm, event.getItemStack())) {
			event.setCanceled(true);
			return;
		}
		if ((arm == HumanoidArm.RIGHT) != onRight(p)) return;
		for (Move m : MOVES) {
			float t = ClientMoves.time(p.getId(), m, event.getPartialTick());
			if (t < 0) continue;
			before = new Matrix4f(top.pose());
			beforeNormal = new Matrix3f(top.normal());
			float[][] k = keys(m);
			float[] v = new float[6];
			HandCurve.at(k, t, v);
			BLEND.apply(m, t, k[1][0], event.getPartialTick(), v);
			int side = arm == HumanoidArm.RIGHT ? 1 : -1;
			PoseStack pose = event.getPoseStack();
			pose.translate(side * v[0], v[1], v[2]);
			pose.translate(side * 0.56f, -0.52f, -0.72f);
			pose.mulPose(Axis.YP.rotationDegrees(side * v[3]));
			pose.mulPose(Axis.XP.rotationDegrees(v[4]));
			pose.mulPose(Axis.ZP.rotationDegrees(-side * v[5]));
			pose.translate(-side * 0.56f, 0.52f, 0.72f);
			return;
		}
	}

	@SubscribeEvent
	public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
		ALL.clear();
	}

	@SubscribeEvent
	public static void onClone(ClientPlayerNetworkEvent.Clone event) {
		ALL.clear();
	}
}
