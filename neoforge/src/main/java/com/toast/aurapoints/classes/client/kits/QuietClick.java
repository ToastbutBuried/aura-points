package com.toast.aurapoints.classes.client.kits;

import com.toast.aurapoints.classes.kits.HunterGear;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.common.ItemAbilities;

import java.util.HashMap;
import java.util.Map;

/** CLIENT ONLY. Would this right click do nothing at all without us? Only then a class may take it. */
final class QuietClick {
	private QuietClick() {
	}

	private static final Map<Class<?>, Boolean> BLOCKS = new HashMap<>(), ITEMS = new HashMap<>();

	static boolean nothing(LocalPlayer p, HitResult hit) {
		ItemStack main = p.getMainHandItem(), off = p.getOffhandItem();
		if (HunterGear.acts(p, main) || HunterGear.acts(p, off)) return false;
		if (hit == null || hit.getType() == HitResult.Type.MISS) return true;
		if (hit instanceof EntityHitResult eh) return foe(eh.getEntity());
		if (!(hit instanceof BlockHitResult bh)) return true;
		BlockState state = p.level().getBlockState(bh.getBlockPos());
		// sneaking with something in a hand goes past the block, but not past what the items do to it
		return (p.isShiftKeyDown() && !(main.isEmpty() && off.isEmpty()) || !clickable(state)) && !worksOn(p, main, InteractionHand.MAIN_HAND, bh, state) && !worksOn(p, off, InteractionHand.OFF_HAND, bh, state);
	}

	/** Nobody to trade with, ride, feed or milk. */
	private static boolean foe(Entity e) {
		if (e instanceof OwnableEntity) return false;
		return e instanceof Player || e instanceof Enemy || e instanceof Mob m && m.isAggressive() && !(m instanceof Animal);
	}

	private static boolean worksOn(LocalPlayer p, ItemStack s, InteractionHand hand, BlockHitResult hit, BlockState state) {
		if (s.isEmpty()) return false;
		if (s.getItem() instanceof BlockItem) return true;
		if (s.getItem().getClass() == AxeItem.class) {
			var on = new UseOnContext(p, hand, hit);
			return state.getToolModifiedState(on, ItemAbilities.AXE_STRIP, true) != null || state.getToolModifiedState(on, ItemAbilities.AXE_SCRAPE, true) != null
					|| state.getToolModifiedState(on, ItemAbilities.AXE_WAX_OFF, true) != null;
		}
		// anything else that brings its own code for blocks
		return ITEMS.computeIfAbsent(s.getItem().getClass(), c -> own(c, Item.class, null, "useOn", UseOnContext.class));
	}

	/** Blocks that bring their own code for a click, with or without something in the hand. */
	static boolean clickable(BlockState state) {
		if (state.getBlock() instanceof BushBlock || state.hasBlockEntity()) return true;
		return BLOCKS.computeIfAbsent(state.getBlock().getClass(), c ->
				own(c, Block.class, BlockBehaviour.class, "useWithoutItem", BlockState.class, Level.class, BlockPos.class, Player.class, BlockHitResult.class)
						|| own(c, Block.class, BlockBehaviour.class, "useItemOn", ItemStack.class, BlockState.class, Level.class, BlockPos.class, Player.class, InteractionHand.class, BlockHitResult.class));
	}

	private static boolean own(Class<?> c, Class<?> end, Class<?> orEnd, String method, Class<?>... args) {
		for (Class<?> k = c; k != null && k != end && k != orEnd; k = k.getSuperclass()) {
			try {
				k.getDeclaredMethod(method, args);
				return true;
			} catch (NoSuchMethodException ignored) {
				// not here
			} catch (LinkageError | RuntimeException e) {
				return true;
			}
		}
		return false;
	}

	/** Is somebody near who bites? Then a right click with bare hands is the guard's. */
	static boolean threatened(LocalPlayer p) {
		return !p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(6), e -> e instanceof Enemy && e.isAlive()).isEmpty();
	}
}
