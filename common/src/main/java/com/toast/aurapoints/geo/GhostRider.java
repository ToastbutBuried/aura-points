package com.toast.aurapoints.geo;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;

/**
 * One ghost horse with its rider, of Spirit's Wild Hunt (ability/Spirit). The server never puts one into the world: it only says who rides
 * and for how long (FxPacket.SPIRIT "hunt"), every client keeps its own riders. The front horse hides the {@code rider} bone.
 */
public class GhostRider extends AuraGeoEntity {

	public static final int GALLOP = 0, IDLE = 1, REAR = 2, FADE = 3, RISE = 4;
	/** Clip lengths in ticks; at {@link #STRIDE} blocks a tick (scale 1) the hooves don't slide. */
	public static final int REAR_TICKS = 32, FADE_TICKS = 24, RISE_TICKS = 24;
	public static final double STRIDE = 0.47;

	private static final RawAnimation GALLOPS = RawAnimation.begin().thenLoop("animation.ghost_rider.gallop");
	private static final RawAnimation WAITS = RawAnimation.begin().thenLoop("animation.ghost_rider.idle");
	private static final RawAnimation REARS = RawAnimation.begin().thenPlay("animation.ghost_rider.rear").thenLoop("animation.ghost_rider.idle");
	private static final RawAnimation FADES = RawAnimation.begin().thenPlayAndHold("animation.ghost_rider.fade");
	private static final RawAnimation RISES = RawAnimation.begin().thenPlay("animation.ghost_rider.rise").thenLoop("animation.ghost_rider.gallop");

	/** How fast the gallop goes: whoever moves it says so (1 = {@link #STRIDE} blocks a tick). */
	public double pace = 1;

	public GhostRider(EntityType<? extends GhostRider> type, Level level) {
		super(type, level);
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<>(this, "main", 3, state -> state.setAndContinue(switch (state.getAnimatable().actionState(state)) {
			case IDLE -> WAITS;
			case REAR -> REARS;
			case FADE -> FADES;
			case RISE -> RISES;
			default -> GALLOPS;
		})).setAnimationSpeedHandler(r -> r.state() == GALLOP ? Math.max(0.3, Math.min(2.5, r.pace)) : 1));
	}
}
