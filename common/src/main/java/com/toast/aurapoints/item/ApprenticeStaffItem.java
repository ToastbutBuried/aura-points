package com.toast.aurapoints.item;

import com.toast.aurapoints.ability.Mage;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * The Mage's Apprentice Staff (5.62.0; its own right-click since 5.63.0): right-click = Arcane Bolt (tap = a quick shock,
 * hold = the charged bolt, fired when you let go). The Mage's keys need it in hand too.
 */
public class ApprenticeStaffItem extends Item implements software.bernie.geckolib.animatable.GeoItem {

	public ApprenticeStaffItem(Properties properties) {
		super(properties);
	}

	// GeckoLib (5.81.0): looks 3 (Chronomancer), 5 (Black Mage) and 6 (Elementalist tome, 5.82.0) are drawn by client/GeoItems, the other looks stay
	// plain item models. Each look's geo has its own "animation.staff.idle" (client/GeoItems gives every look its own
	// animation instance).
	private final software.bernie.geckolib.animatable.instance.AnimatableInstanceCache geoCache = software.bernie.geckolib.util.GeckoLibUtil.createInstanceCache(this);

	private static final software.bernie.geckolib.animation.RawAnimation STAFF_IDLE =
			software.bernie.geckolib.animation.RawAnimation.begin().thenLoop("animation.staff.idle");

	/**
	 * Set by the client (client/ElementTome, 5.82.0): picks the Elementalist tome's animations (look 6: its idle, roll and
	 * slam per player); answers null for every other look. A hook, so this common class never loads client code.
	 */
	public static java.util.function.Function<software.bernie.geckolib.animation.AnimationState<ApprenticeStaffItem>,
			software.bernie.geckolib.animation.PlayState> clientAnims;

	@Override
	public void registerControllers(software.bernie.geckolib.animation.AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new software.bernie.geckolib.animation.AnimationController<>(this, "idle", 0, state -> {
			var hook = clientAnims;
			if (hook != null) {
				var play = hook.apply(state);
				if (play != null) return play;
			}
			return state.setAndContinue(STAFF_IDLE);
		}));
	}

	@Override
	public software.bernie.geckolib.animatable.instance.AnimatableInstanceCache getAnimatableInstanceCache() {
		return geoCache;
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		// either hand; with a staff in both, the main hand's casts
		if (hand == InteractionHand.OFF_HAND && player.getMainHandItem().getItem() instanceof ApprenticeStaffItem) return InteractionResultHolder.pass(stack);
		// both sides hold the use, so the client reports the let-go (releaseUsing on the server fires the bolt)
		player.startUsingItem(hand);
		if (player instanceof ServerPlayer sp && !Mage.boltPress(sp, sp.server.getTickCount())) {
			player.stopUsingItem();
			return InteractionResultHolder.fail(stack);
		}
		return InteractionResultHolder.consume(stack);
	}

	@Override
	public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeLeft) {
		if (entity instanceof ServerPlayer sp) Mage.boltRelease(sp, sp.server.getTickCount());
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity entity) {
		return 72000;
	}

	@Override
	public UseAnim getUseAnimation(ItemStack stack) {
		return UseAnim.NONE;
	}

	/**
	 * Shader hand light (ticket #21). Iris mixes its {@code IrisItemLightProvider} into every Item and asks the held
	 * item for its light; these two methods have the same signatures, so they override Iris' defaults (0 for a non-block
	 * item) and the shader pack lights the holder's surroundings from the staff, smoothly and per pixel. Without Iris
	 * nothing calls them, so the mod needs no Iris dependency. The server leaves out its light block for these clients
	 * (client/HandLight).
	 */
	public int getLightEmission(Player player, ItemStack stack) {
		return net.minecraft.util.Mth.clamp(com.toast.aurapoints.config.AuraClientConfig.SHADER_STAFF_BRIGHTNESS.get(), 0, 15);
	}

	/** The light colour for packs that tint hand light: the client setting per staff look (azure, a Healer staff's lime, a Chronomancer's amber). */
	public org.joml.Vector3f getLightColor(Player player, ItemStack stack) {
		var cmd = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA);
		int rgb = com.toast.aurapoints.config.AuraClientConfig.staffRgb(cmd == null ? 0 : Mage.lookOf(cmd.value()));
		return new org.joml.Vector3f(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f);
	}

	/** A Warden's staff is a rune-chain whip (5.79.0): it is called that too. A Black Mage's is the Hex Staff (5.81.0, after Hex Bolt). */
	@Override
	public Component getName(ItemStack stack) {
		var cmd = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA);
		int look = cmd == null ? 0 : Mage.lookOf(cmd.value());
		if (look == Mage.staffLook(com.toast.aurapoints.ability.Branch.WARDEN)) {
			return Component.translatable("item.aurapoints.apprentice_wand.warden");
		}
		if (look == Mage.staffLook(com.toast.aurapoints.ability.Branch.BLACK_MAGE)) {
			return Component.translatable("item.aurapoints.apprentice_wand.black_mage");
		}
		if (look == Mage.staffLook(com.toast.aurapoints.ability.Branch.ELEMENTALIST)) {
			return Component.translatable("item.aurapoints.apprentice_wand.elementalist");
		}
		if (look == Mage.staffLook(com.toast.aurapoints.ability.Branch.SUMMONER)) {
			return Component.translatable("item.aurapoints.apprentice_wand.summoner");
		}
		if (look == Mage.staffLook(com.toast.aurapoints.ability.Branch.BLOOD_MAGE)) {
			return Component.translatable("item.aurapoints.apprentice_wand.blood_mage");
		}
		return super.getName(stack);
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag type) {
		var cmd = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA);
		int look = cmd == null ? 0 : Mage.lookOf(cmd.value());
		if (look == Mage.staffLook(com.toast.aurapoints.ability.Branch.WARDEN)) {
			tooltip.add(Component.literal("Right-click: Rune Whip, a shackling lash. Hold to Drag.").withStyle(ChatFormatting.BLUE));
			tooltip.add(Component.literal("Warden spells are cast with it in hand.").withStyle(ChatFormatting.GRAY));
			super.appendHoverText(stack, context, tooltip, type);
			return;
		}
		if (look == Mage.staffLook(com.toast.aurapoints.ability.Branch.BLACK_MAGE)) {
			tooltip.add(Component.literal("Right-click: Hex Bolt. Hold to Drain Life.").withStyle(ChatFormatting.BLUE));
			tooltip.add(Component.literal("Arcane spells are cast with it in hand.").withStyle(ChatFormatting.GRAY));
			super.appendHoverText(stack, context, tooltip, type);
			return;
		}
		if (look == Mage.staffLook(com.toast.aurapoints.ability.Branch.ELEMENTALIST)) {
			tooltip.add(Component.literal("Right-click: Tome Bolt rolls an element. Hold to cast the roll at full power.").withStyle(ChatFormatting.BLUE));
			tooltip.add(Component.literal("Arcane spells are cast with it in hand.").withStyle(ChatFormatting.GRAY));
			super.appendHoverText(stack, context, tooltip, type);
			return;
		}
		if (look == Mage.staffLook(com.toast.aurapoints.ability.Branch.SUMMONER)) {
			tooltip.add(Component.literal("Right-click: Soul Bolt; what it kills rises for you. Hold to charge it.").withStyle(ChatFormatting.BLUE));
			tooltip.add(Component.literal("On your own minion: heal it.").withStyle(ChatFormatting.BLUE));
			tooltip.add(Component.literal("Arcane spells are cast with it in hand.").withStyle(ChatFormatting.GRAY));
			super.appendHoverText(stack, context, tooltip, type);
			return;
		}
		if (look == Mage.staffLook(com.toast.aurapoints.ability.Branch.BLOOD_MAGE)) {
			tooltip.add(Component.literal("Right-click: Blood Lance, paid with health. Hold to put more in.").withStyle(ChatFormatting.BLUE));
			tooltip.add(Component.literal("Arcane spells are cast with it in hand.").withStyle(ChatFormatting.GRAY));
			super.appendHoverText(stack, context, tooltip, type);
			return;
		}
		String bolt = look == Mage.staffLook(com.toast.aurapoints.ability.Branch.HEALER) ? "Mending Bolt"
				: look == Mage.staffLook(com.toast.aurapoints.ability.Branch.CHRONOMANCER) ? "Chrono Bolt" : "Arcane Bolt";
		tooltip.add(Component.literal("Right-click: " + bolt + ". Hold to charge it.").withStyle(ChatFormatting.BLUE));
		tooltip.add(Component.literal("Arcane spells are cast with it in hand.").withStyle(ChatFormatting.GRAY));
		super.appendHoverText(stack, context, tooltip, type);
	}
}
