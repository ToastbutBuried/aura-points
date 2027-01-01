package com.toast.aurapoints.client.anim;

import com.mojang.blaze3d.vertex.PoseStack;
import com.zigythebird.playeranim.accessors.IAnimatedPlayer;
import com.zigythebird.playeranim.animation.PlayerAnimManager;
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import com.zigythebird.playeranimcore.bones.PlayerAnimBone;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.function.Function;

/** CLIENT ONLY. The door to PAL (Player Animation Library): our layers go in here, and everything we ask the library goes through here. */
public final class PlayerAnimations {

	private PlayerAnimations() {
	}

	/** Every player gets a layer like this; higher priorities are drawn over lower ones. In client setup. */
	public static void register(ResourceLocation id, int priority, Function<AbstractClientPlayer, IAnimation> layer) {
		PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(id, priority, p -> new PalLayer(p, layer.apply(p)));
	}

	/** This player's layer with that name, null before PAL has made it. */
	@Nullable
	public static IAnimation get(AbstractClientPlayer player, ResourceLocation id) {
		return ((IAnimatedPlayer) player).playerAnimLib$getAnimation(id) instanceof PalLayer l ? l.ours : null;
	}

	/** What is seen of this player in their own first person right now, any mod's layer: THIRD_PERSON_MODEL = PAL draws the arms, not the game. */
	public static FirstPersonMode firstPersonMode(AbstractClientPlayer player) {
		PlayerAnimManager m = manager(player);
		return m == null ? FirstPersonMode.NONE : switch (m.getFirstPersonMode()) {
			case THIRD_PERSON_MODEL -> FirstPersonMode.THIRD_PERSON_MODEL;
			case VANILLA -> FirstPersonMode.VANILLA;
			default -> FirstPersonMode.NONE;
		};
	}

	@Nullable
	static PlayerAnimManager manager(AbstractClientPlayer player) {
		return ((IAnimatedPlayer) player).playerAnimLib$getAnimManager();
	}

	/** Mixin PlayerPoseTickMixin: our layers tick before the player does, lowest first, and only while active. */
	public static void tick(AbstractClientPlayer player) {
		PlayerAnimManager m = manager(player);
		if (m == null) return;
		for (var pair : m.getLayers()) {
			if (pair.right() instanceof PalLayer l && l.ours.isActive()) l.ours.tick();
		}
	}

	/** No other layer has touched the pose before this one. */
	static boolean first(AbstractClientPlayer player, PalLayer layer) {
		PlayerAnimManager m = manager(player);
		if (m == null) return true;
		boolean pass = FirstPersonMode.isFirstPersonPass();
		for (var pair : m.getLayers()) {
			if (pair.right() == layer) return true;
			if (pair.right().isActive() && (!pass || pair.right().getFirstPersonMode().isEnabled())) return false;
		}
		return true;
	}

	/** One of our layers is moving this player. */
	public static boolean active(AbstractClientPlayer player) {
		PlayerAnimManager m = manager(player);
		if (m == null) return false;
		for (var pair : m.getLayers()) {
			if (pair.right() instanceof PalLayer l && l.isActive()) return true;
		}
		return false;
	}

	/** 1 = one of our layers decides what is seen in first person, 0 = nobody does, -1 = another mod's layer. */
	public static int firstPersonOwner(PlayerAnimManager m) {
		var layers = m.getLayers();
		for (int i = layers.size() - 1; i >= 0; i--) {
			var l = layers.get(i).right();
			if (l.isActive() && l.getFirstPersonMode() != com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode.NONE) return l instanceof PalLayer ? 1 : -1;
		}
		return 0;
	}

	// ---- cape and elytra: flat on the back of the torso while one of our layers is active (mixins CapePoseMixin, ElytraPoseMixin)

	/** Takes {@code pose} back to {@code base} and lays it on the turned torso; {@code pivot} = how far behind the spine (blocks) it turns. */
	private static void onTorso(PoseStack pose, Matrix4f base, Matrix3f normals, float x, float y, float z, Quaternionf turn, float pivot) {
		pose.last().pose().set(base);
		pose.last().normal().set(normals);
		if (pivot != 0) pose.translate(0, 0, pivot);
		pose.translate(x / 16, y / 16, z / 16);
		if (pivot != 0) pose.translate(0, 0, -pivot);
		pose.mulPose(turn);
		pose.translate(0, 0, 0.125f);
	}

	public static void cape(PoseStack pose, Matrix4f base, Matrix3f normals, net.minecraft.client.model.geom.ModelPart torso, net.minecraft.client.model.geom.ModelPart cloak) {
		onTorso(pose, base, normals, torso.x, torso.y, torso.z, new Quaternionf().rotateXYZ(torso.xRot, torso.yRot, torso.zRot), 0);
		pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180));
		cloak.setPos(0, 0, 0);
		cloak.setRotation(0, 0, 0);
	}

	public static void elytra(PoseStack pose, Matrix4f base, Matrix3f normals, AbstractClientPlayer player) {
		PlayerAnimBone torso = manager(player).get3DTransform(new PlayerAnimBone("torso"));
		onTorso(pose, base, normals, torso.positionX, -torso.positionY, torso.positionZ, new Quaternionf().rotateXYZ(torso.rotX, torso.rotY, torso.rotZ), 0.125f);
	}
}
