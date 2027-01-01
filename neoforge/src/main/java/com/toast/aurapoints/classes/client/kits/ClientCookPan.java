package com.toast.aurapoints.classes.client.kits;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.client.AuraClient;
import com.toast.aurapoints.classes.client.moves.ClientMoves;
import com.toast.aurapoints.classes.client.moves.HandCurve;
import com.toast.aurapoints.classes.client.moves.MotionBlend;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.kits.PlayerClass;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * CLIENT ONLY. A cook's empty bowl looks like a frying pan in the hand (only drawn: in every slot and on the ground it stays the
 * bowl it is), how it moves in first person, and the smoke while it is hot.
 */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class ClientCookPan {
	private ClientCookPan() {
	}

	/** Cook -> ticks the pan is still hot. */
	private static final Map<Integer, Integer> HOT = new HashMap<>();
	/** Arrows a pan knocked down -> ticks until forgotten. The own client must not let them hit anybody either. */
	private static final Map<Integer, Integer> FALLEN = new HashMap<>();

	static void init() {
	}

	static {
		Net.onClient("cookhot", t -> {
			if (t.getInt("t") > 0) HOT.put(t.getInt("id"), t.getInt("t"));
			else HOT.remove(t.getInt("id"));
		});
		Net.onClient("cookdrop", t -> {
			FALLEN.put(t.getInt("id"), 200);
			var level = Minecraft.getInstance().level;
			if (level == null || !(level.getEntity(t.getInt("id")) instanceof AbstractArrow a)) return;
			a.setPos(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
			a.setDeltaMovement(t.getDouble("vx"), t.getDouble("vy"), t.getDouble("vz"));
			a.clearFire();
		});
	}

	static boolean hot(int id) {
		return HOT.containsKey(id);
	}

	@SubscribeEvent
	public static void onImpact(ProjectileImpactEvent event) {
		if (!event.getEntity().level().isClientSide || !(event.getRayTraceResult() instanceof EntityHitResult hit)) return;
		if (!FALLEN.containsKey(event.getProjectile().getId())) {
			// what our own pan stops does not bounce off here before the server's word has come
			LocalPlayer p = Minecraft.getInstance().player;
			if (p == null || hit.getEntity() != p || !(event.getProjectile() instanceof AbstractArrow a) || a.getOwner() == p || a.getPierceLevel() > 0 || ClientMoves.time(p.getId(), Move.PAN_UP, 1) < 0) return;
			if (a.getDeltaMovement().multiply(1, 0, 1).dot(Vec3.directionFromRotation(0, p.getYRot())) > 0) return;
			a.setDeltaMovement(Vec3.ZERO);
		}
		event.setCanceled(true);
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (HOT.isEmpty() && FALLEN.isEmpty() || mc.level == null || mc.isPaused()) return;
		HOT.replaceAll((k, v) -> v - 1);
		HOT.values().removeIf(v -> v <= 0);
		FALLEN.replaceAll((k, v) -> v - 1);
		FALLEN.values().removeIf(v -> v <= 0);
		for (int id : HOT.keySet()) if (mc.level.getEntity(id) instanceof Player p && p.isAlive() && !p.isInvisible() && pan(p, p.getMainHandItem())) smoke(mc, p);
	}

	private static void smoke(Minecraft mc, Player p) {
		RandomSource r = p.getRandom();
		if (p.tickCount % 4 != 0) return;
		int side = p.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
		boolean own = p == mc.player && mc.options.getCameraType().isFirstPerson();
		float up = ClientMoves.time(p.getId(), Move.PAN_UP, 1);
		boolean front = up >= 0 && up < 11;
		Vec3 at;
		if (own) {
			// over the pan as it is drawn: low on the right of the view, in front while it is up. The hand is always drawn with a field
			// of view of 70, the world with the player's own
			Vec3 look = p.getViewVector(1), right = Vec3.directionFromRotation(0, p.getYRot() + 90), above = right.cross(look);
			double wide = Math.tan(mc.options.fov().get() * Mth.DEG_TO_RAD / 2) / Math.tan(35 * Mth.DEG_TO_RAD);
			at = p.getEyePosition().add(look).add(right.scale(side * (front ? 0.33 : 0.72) * wide)).add(above.scale((front ? 0.16 : -0.16) * wide));
		} else {
			Vec3 look = Vec3.directionFromRotation(0, p.yBodyRot), right = Vec3.directionFromRotation(0, p.yBodyRot + 90);
			at = p.position().add(look.scale(0.75)).add(right.scale(side * (front ? 0 : 0.4))).add(0, (front ? 1.9 : 0.85) * p.getScale(), 0);
		}
		mc.level.addParticle(ParticleTypes.SMOKE, at.x + (r.nextDouble() - 0.5) * 0.2, at.y, at.z + (r.nextDouble() - 0.5) * 0.2, 0, 0.015, 0);
		if (!own && r.nextInt(5) == 0) mc.level.addParticle(ParticleTypes.SMALL_FLAME, at.x, at.y - 0.03, at.z, 0, 0.005, 0);
	}

	@SubscribeEvent
	public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
		HOT.clear();
		FALLEN.clear();
	}

	// ---- is somebody shooting at us?

	private static int asked = -1;
	private static boolean shot;

	/** From the front: something flies this way, or somebody takes aim. Looked up every third tick. */
	static boolean shotAt(LocalPlayer p) {
		if (asked >= 0 && p.tickCount - asked >= 0 && p.tickCount - asked < 3) return shot;
		asked = p.tickCount;
		shot = false;
		Vec3 middle = p.getBoundingBox().getCenter(), front = Vec3.directionFromRotation(0, p.getYRot());
		for (Projectile a : p.level().getEntitiesOfClass(Projectile.class, p.getBoundingBox().inflate(20))) {
			Vec3 v = a.getDeltaMovement(), to = middle.subtract(a.position());
			if (a.getOwner() == p || v.lengthSqr() < 0.04 || FALLEN.containsKey(a.getId()) || to.dot(front) > 0) continue;
			if (v.normalize().dot(to.normalize()) > 0.9) return shot = true;
		}
		for (Mob m : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(20), m -> m instanceof Enemy && m.isAlive() && aims(m))) {
			Vec3 to = middle.subtract(m.getEyePosition());
			if (to.dot(front) < 0 && m.getViewVector(1).dot(to.normalize()) > 0.85 && p.hasLineOfSight(m)) return shot = true;
		}
		return shot;
	}

	private static boolean aims(Mob m) {
		return m.isUsingItem() && m.getUseItem().getItem() instanceof ProjectileWeaponItem || CrossbowItem.isCharged(m.getMainHandItem()) || m instanceof Ghast g && g.isCharging() || m instanceof Blaze b && b.isOnFire();
	}

	// ---- the pan

	/** Is this bowl a cook's pan? In the main hand, and also while it is still going down out of the view. */
	private static boolean pan(LivingEntity who, ItemStack s) {
		if (!(who instanceof Player p) || !s.is(Items.BOWL) || s == p.getOffhandItem()) return false;
		return (p == Minecraft.getInstance().player ? ClientClasses.mine : ClientClasses.of(p.getId())) == PlayerClass.COOK;
	}

	private static boolean hand(ItemDisplayContext c) {
		return switch (c) {
			case FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND, THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> true;
			default -> false;
		};
	}

	/** The bowl as everybody knows it, but in a hand it steps aside for the pan. */
	private static final class InHand extends BakedModelWrapper<BakedModel> {
		private final BakedModel pan;

		InHand(BakedModel bowl, BakedModel pan) {
			super(bowl);
			this.pan = pan;
		}

		@Override
		public ItemOverrides getOverrides() {
			return ItemOverrides.EMPTY;
		}

		@Override
		public BakedModel applyTransform(ItemDisplayContext context, PoseStack pose, boolean left) {
			return hand(context) ? pan.applyTransform(context, pose, left) : super.applyTransform(context, pose, left);
		}
	}

	private static final class Bowl extends BakedModelWrapper<BakedModel> {
		private final ItemOverrides overrides;

		Bowl(BakedModel bowl, BakedModel pan, BakedModel glowing) {
			super(bowl);
			BakedModel cold = new InHand(bowl, pan), hot = new InHand(bowl, glowing);
			overrides = new ItemOverrides() {
				@Override
				public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity who, int seed) {
					if (who != null && pan(who, stack)) return hot(who.getId()) ? hot : cold;
					// a resource pack may have its own bowls
					return bowl.getOverrides().resolve(bowl, stack, level, who, seed);
				}
			};
		}

		@Override
		public ItemOverrides getOverrides() {
			return overrides;
		}
	}

	@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
	static final class Models {
		private Models() {
		}

		private static final ModelResourceLocation PAN = ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(ClassesAddon.ID, "item/class_pan")), HOT_PAN = ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(ClassesAddon.ID, "item/class_pan_hot"));

		@SubscribeEvent
		public static void add(ModelEvent.RegisterAdditional event) {
			event.register(PAN);
			event.register(HOT_PAN);
		}

		@SubscribeEvent
		public static void bake(ModelEvent.ModifyBakingResult event) {
			ModelResourceLocation id = ModelResourceLocation.inventory(ResourceLocation.withDefaultNamespace("bowl"));
			BakedModel bowl = event.getModels().get(id), pan = event.getModels().get(PAN), hot = event.getModels().get(HOT_PAN);
			// without a proper pan (a broken pack) the bowl stays a bowl
			if (bowl != null && there(pan)) event.getModels().put(id, new Bowl(bowl, pan, there(hot) ? hot : pan));
		}

		/** A model file that is missing or broken comes as the purple cube, a texture that is missing as its purple squares. */
		private static boolean there(@Nullable BakedModel m) {
			return m != null && m.getParticleIcon() != null && !m.getParticleIcon().contents().name().equals(MissingTextureAtlasSprite.getLocation());
		}
	}

	// ---- first person: when, then x to the side of the hand, y up, z back, then turns about x, y, z

	private static final float[] REST = {0.56f, -0.52f, -0.72f, 0, 0, 0}, FRONT = {0.2f, -0.4f, -0.78f, 46, -8, -4};
	private static final float[][] UP = {k(0, REST), k(1.3f, FRONT), k(10, FRONT), k(14, REST)},
			CLANG = {k(0, FRONT), {1, 0.2f, -0.36f, -0.62f, 58, -12, -12}, {4, 0.2f, -0.39f, -0.73f, 49, -9, -2}, k(9, REST)},
			BONK = {{0, 0.5f, -0.2f, -0.72f, 44, 0, -8}, {2, 0.2f, -0.36f, -0.86f, -30, 8, 6}, {4, 0.22f, -0.4f, -0.84f, -26, 8, 6}, k(11, REST)},
			FINISH = {k(0, REST), {1.7f, 0.42f, -0.02f, -0.62f, 74, 0, -10}, {3, 0.12f, -0.3f, -0.86f, -34, 6, 4}, {5.5f, 0.12f, -0.46f, -0.8f, -44, 6, 2}, {9, 0.16f, -0.44f, -0.8f, -36, 6, 2}, k(18, REST)};

	private static float[] k(float when, float[] at) {
		return new float[]{when, at[0], at[1], at[2], at[3], at[4], at[5]};
	}

	private static final MotionBlend BLEND = new MotionBlend();
	private static final Move[] MOVES = {Move.PAN_UP, Move.PAN_CLANG, Move.BONK, Move.FINISH_PAN};

	@Nullable
	private static Move move(LocalPlayer p) {
		for (Move m : MOVES) if (ClientMoves.time(p.getId(), m, 0) >= 0) return m;
		return null;
	}

	/** Is the pan in the own hand drawn here right now? */
	static boolean draws(LocalPlayer p) {
		return AuraClient.firstPerson() && p.getMainHandItem().is(Items.BOWL) && move(p) != null;
	}

	@SubscribeEvent
	public static void onHand(RenderHandEvent event) {
		LocalPlayer p = Minecraft.getInstance().player;
		ItemStack item = event.getItemStack();
		if (p == null || event.getHand() != InteractionHand.MAIN_HAND || !item.is(Items.BOWL) || !AuraClient.firstPerson()) return;
		Move m = move(p);
		if (m == null) return;
		event.setCanceled(true);
		float t = event.getPartialTick(), time = ClientMoves.time(p.getId(), m, t);
		float[][] keys = m == Move.PAN_UP ? UP : m == Move.PAN_CLANG ? CLANG : m == Move.BONK ? BONK : FINISH;
		float[] at = new float[6];
		HandCurve.at(keys, time, at);
		BLEND.apply(m, time, keys[1][0], t, at);
		int side = p.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
		PoseStack pose = event.getPoseStack();
		pose.pushPose();
		pose.translate(side * at[0], at[1], at[2]);
		pose.mulPose(Axis.YP.rotationDegrees(side * at[4]));
		pose.mulPose(Axis.ZP.rotationDegrees(side * at[5]));
		pose.mulPose(Axis.XP.rotationDegrees(at[3]));
		Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer().renderItem(p, item, side > 0 ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND, side < 0, pose,
				event.getMultiBufferSource(), event.getPackedLight());
		pose.popPose();
	}
}
