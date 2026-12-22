package com.toast.aurapoints.item;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.Ironbound;
import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * One of the Ironbound's shards in their hand (5.96.0): a weak blade that wears out fast, right-click throws it. It is only
 * real while its owner holds it: ability/Ironbound keeps the shard itself, any other copy vanishes.
 */
public class IronShardItem extends Item {

	private static final double SPEED = 2.0;

	public IronShardItem(Properties properties) {
		super(properties.stacksTo(1));
	}

	/** A shard with {@code worn} of its {@code life} used up ({@code life} 0: it never wears). */
	public static ItemStack of(int worn, int life) {
		ItemStack stack = new ItemStack(AuraPoints.IRON_SHARD.get());
		if (life > 0) {
			stack.set(DataComponents.MAX_DAMAGE, life);
			stack.set(DataComponents.DAMAGE, Math.min(worn, life));
		}
		stack.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID, AuraConfig.EARTH_IRON_SHARD_MELEE_DAMAGE - 1.0, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID, SPEED - 4.0, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.build());
		return stack;
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (hand != InteractionHand.MAIN_HAND) return InteractionResultHolder.pass(stack);
		if (level.isClientSide) return InteractionResultHolder.success(stack);
		// the same stack goes back untouched: Ironbound has already changed what is in the slot
		return player instanceof ServerPlayer p && Ironbound.throwHeld(p) ? InteractionResultHolder.consume(stack) : InteractionResultHolder.pass(stack);
	}

	@Override
	public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
		if (attacker instanceof ServerPlayer p) Ironbound.heldHit(p, stack, target);
		return false;
	}

	@Override
	public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
		if (entity instanceof ServerPlayer p && !Ironbound.holds(p, stack)) stack.setCount(0);
	}

	@Override
	public boolean canFitInsideContainerItems() {
		return false;
	}

	@Override
	public boolean isEnchantable(ItemStack stack) {
		return false;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag type) {
		tooltip.add(Component.literal("Right-click to throw it.").withStyle(ChatFormatting.GRAY));
		tooltip.add(Component.literal("Put it away and it circles you again.").withStyle(ChatFormatting.GRAY));
		super.appendHoverText(stack, context, tooltip, type);
	}
}
