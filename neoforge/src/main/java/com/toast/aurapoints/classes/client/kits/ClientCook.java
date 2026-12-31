package com.toast.aurapoints.classes.client.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.kits.CookFood;
import com.toast.aurapoints.classes.kits.HunterGear;
import com.toast.aurapoints.classes.kits.PlayerClass;
import com.toast.aurapoints.classes.client.ClientNet;
import com.toast.aurapoints.classes.client.moves.ClientMoves;
import com.toast.aurapoints.classes.client.moves.MovesHud;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;

import javax.annotation.Nullable;

/** CLIENT ONLY. The own cook's clicks, and the click of a friend who puts food into a feast. The pictures: {@link ClientCookDraw}. */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class ClientCook extends ClientKit {
	private static final double REACH = 16;

	private static String good = "", prank = "", said = "";
	private static int saidLeft;

	static {
		ClientCookDraw.init();
		Net.onClient("cookme", t -> {
			good = t.getString("g");
			prank = t.getString("p");
		});
		Net.onClient("cooksay", t -> {
			said = t.getString("s");
			saidLeft = 40;
		});
	}

	/** See {@link ClientHunter}: only a new press starts something, and what was ours stays ours until the button is up. */
	private static boolean fresh = true, ours;
	private static int clock, ready;

	@Nullable
	private Component hint;

	@Override
	void clear() {
		hint = null;
		ready = saidLeft = 0;
	}

	private static void take(InputEvent.InteractionKeyMappingTriggered event) {
		event.setCanceled(true);
		event.setSwingHand(false);
	}

	/** Friends without this class: their food goes into an open feast. Same order as the classes' own clicks. */
	@SubscribeEvent(priority = EventPriority.LOW)
	public static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (ClientClasses.mine == PlayerClass.COOK || p == null || p.isSpectator() || !ClientNet.live() || !event.isUseItem() || event.isCanceled()) return;
		right(p, event, false);
	}

	/** True = the click went into a pot, or belongs to a press that did. */
	private static boolean right(LocalPlayer p, InputEvent.InteractionKeyMappingTriggered event, boolean cook) {
		if (ours) {
			take(event);
			return true;
		}
		if (event.getHand() != InteractionHand.MAIN_HAND) return true;
		boolean first = fresh;
		fresh = false;
		if (!first) return true;
		BlockPos fire = fire(p);
		if (fire == null || !food(p, fire, cook)) return false;
		CompoundTag t = new CompoundTag();
		t.putLong("pos", fire.asLong());
		ClientNet.send("cookadd", t);
		ours = true;
		take(event);
		return true;
	}

	/** The burning campfire under the crosshair. */
	@Nullable
	private static BlockPos fire(LocalPlayer p) {
		if (!(Minecraft.getInstance().hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return null;
		BlockState s = p.level().getBlockState(hit.getBlockPos());
		return s.is(BlockTags.CAMPFIRES) && s.hasProperty(CampfireBlock.LIT) && s.getValue(CampfireBlock.LIT) ? hit.getBlockPos() : null;
	}

	/** Is what they hold meant for a pot? Raw food without sneaking is the fire's. */
	private static boolean food(LocalPlayer p, BlockPos fire, boolean cook) {
		ItemStack s = p.getMainHandItem();
		if (CookFood.refuse(s, p) != null) return false;
		if (!cook && !ClientCookDraw.feast(fire, p.getId())) return false;
		return p.isShiftKeyDown() || !CookFood.raw(s, p.level());
	}

	@Override
	void click(LocalPlayer p, InputEvent.InteractionKeyMappingTriggered event) {
		if (event.isAttack()) {
			bonk(p, event);
			return;
		}
		if (!event.isUseItem() || right(p, event, true)) return;
		// from here on: a new press, and not food for a fire
		if (!hands(p)) return;
		BlockPos fire = fire(p);
		if (fire != null && ClientCookDraw.own(fire, p.getId()) != null) {
			CompoundTag t = new CompoundTag();
			t.putLong("pos", fire.asLong());
			send("done", t);
		} else {
			if (clock < ready || !QuietClick.nothing(p, Minecraft.getInstance().hitResult)) return;
			LivingEntity to = target(p);
			if (to != null) {
				CompoundTag t = new CompoundTag();
				t.putInt("id", to.getId());
				send("toss", t);
				ready = clock + Move.DISH_TOSS.cooldown;
			} else if (p.isShiftKeyDown() && !good.isEmpty() && !QuietClick.threatened(p)) {
				send("eat");
				ready = clock + 20;
			} else return;
		}
		ours = true;
		take(event);
	}

	private static void bonk(LocalPlayer p, InputEvent.InteractionKeyMappingTriggered event) {
		if (!p.getMainHandItem().is(Items.BOWL) || !(Minecraft.getInstance().hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof LivingEntity e) || !ClientMoves.free()) return;
		take(event);
		if (clock < ready) return;
		ready = clock + Move.BONK.cooldown;
		CompoundTag t = new CompoundTag();
		t.putInt("id", e.getId());
		send("bonk", t);
		ClientMoves.show(Move.BONK, e.getId());
		// the hand in first person
		p.swing(InteractionHand.MAIN_HAND);
	}

	private static boolean hands(LocalPlayer p) {
		return p.getMainHandItem().isEmpty() && !HunterGear.acts(p, p.getOffhandItem()) && ClientMoves.free();
	}

	/**
	 * Who would catch a dish: a player with a good one ready, a monster with a bad one. With monsters near the click is the
	 * guard's, unless a player is in the crosshair and no monster in front of them.
	 */
	@Nullable
	private static LivingEntity target(LocalPlayer p) {
		if (good.isEmpty() && prank.isEmpty()) return null;
		boolean fight = QuietClick.threatened(p);
		Vec3 eye = p.getEyePosition(), look = p.getViewVector(1), end = eye.add(look.scale(REACH));
		LivingEntity best = null;
		double least = Double.MAX_VALUE;
		for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(1.5), e -> e != p && e.isAlive() && !e.isSpectator() && !e.isInvisible())) {
			if (e instanceof Player ? good.isEmpty() : !(e instanceof Enemy) || prank.isEmpty() && !fight) continue;
			// a little help from afar
			AABB box = e.getBoundingBox().inflate(0.15 + 0.03 * eye.distanceTo(e.position()));
			var at = box.clip(eye, end);
			double d = box.contains(eye) ? 0 : at.isPresent() ? at.get().distanceTo(eye) : Double.MAX_VALUE;
			if (d < least && p.hasLineOfSight(e)) {
				least = d;
				best = e;
			}
		}
		return fight && !(best instanceof Player) ? null : best;
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		clock++;
		if (!mc.options.keyUse.isDown()) {
			fresh = true;
			ours = false;
		}
		LocalPlayer p = mc.player;
		if (p == null || clock % 10 != 0 || ClientClasses.mine == PlayerClass.COOK || !ClientNet.live() || mc.screen != null) return;
		BlockPos fire = fire(p);
		if (fire != null && ClientCookDraw.feast(fire, p.getId())) {
			Component c = put(p, fire, false);
			if (c != null) mc.gui.setOverlayMessage(c, false);
		}
	}

	private static Component use() {
		return MovesHud.key(MovesHud.name(Minecraft.getInstance().options.keyUse));
	}

	private static Component sneak() {
		return MovesHud.key(Component.literal("Sneak"));
	}

	@Nullable
	private static Component put(LocalPlayer p, BlockPos fire, boolean cook) {
		String no = CookFood.refuse(p.getMainHandItem(), p);
		if (no != null) return no.isEmpty() ? null : Component.literal(no);
		if (food(p, fire, cook)) return Component.empty().append(use()).append("  into the pot");
		return Component.empty().append(sneak()).append(" + ").append(use()).append("  into the pot");
	}

	@Override
	void tick(LocalPlayer p) {
		// once a tick is enough: this looks at recipes and at everybody around
		if (saidLeft > 0) saidLeft--;
		hint = saidLeft > 0 ? Component.literal(said) : say(p);
	}

	@Nullable
	private static Component say(LocalPlayer p) {
		BlockPos fire = fire(p);
		if (fire != null) {
			ClientCookDraw.Pot own = ClientCookDraw.own(fire, p.getId());
			String count = own == null ? "" : "   " + own.items.size() + "/" + own.max;
			if (p.getMainHandItem().isEmpty()) return own == null ? null : Component.empty().append(use()).append("  finish the dish" + count);
			Component c = put(p, fire, true);
			return c == null ? null : c.copy().append(count);
		}
		if (good.isEmpty() && prank.isEmpty() || !hands(p) || !QuietClick.nothing(p, Minecraft.getInstance().hitResult)) return null;
		LivingEntity to = target(p);
		if (to != null) return Component.empty().append(use()).append("  toss " + (to instanceof Player ? good : prank) + " to " + to.getName().getString());
		return p.isShiftKeyDown() && !good.isEmpty() && !QuietClick.threatened(p) ? Component.empty().append(use()).append("  eat " + good) : null;
	}

	@Nullable
	@Override
	Component hint(LocalPlayer p) {
		return hint;
	}
}
