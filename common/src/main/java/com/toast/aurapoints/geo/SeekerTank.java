package com.toast.aurapoints.geo;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;

/** Trigger's Seeker (ability/Trigger): a small tank that looks about, drives, goes wide-eyed when it sees somebody, and snaps shut just before it goes off. */
public class SeekerTank extends AuraGeoEntity {

	public static final int DRIVE = 0, IDLE = 1, BITE = 2, SPOT = 3;
	/** How big it is drawn (the model is a block wide), and how long its one-shot moves are; its mouth is shut at tick 6 of the bite. */
	public static final float SIZE = 0.65f;
	public static final int SPOT_TICKS = 12, BITE_TICKS = 12;
	/** The drive animation's tracks fit this many blocks a tick at size 1. */
	private static final double TRACKS = 0.144;

	private static final RawAnimation DRIVES = RawAnimation.begin().thenLoop("animation.seeker.drive");
	private static final RawAnimation WAITS = RawAnimation.begin().thenLoop("animation.seeker.idle");
	private static final RawAnimation BITES = RawAnimation.begin().thenPlayAndHold("animation.seeker.bite");
	private static final RawAnimation SPOTS = RawAnimation.begin().thenPlayAndHold("animation.seeker.spot");

	private boolean leaving;

	public SeekerTank(EntityType<? extends SeekerTank> type, Level level) {
		super(type, level);
	}

	/** It is done: it shrinks away. */
	public void leave() {
		leaving = true;
		setState(IDLE);
	}

	@Override
	public void tick() {
		super.tick();
		if (level().isClientSide) {
			if (tickCount % 5 == 0 && scale() > 0.5f) level().addParticle(ParticleTypes.SMOKE, getX(), getY() + scale(), getZ(), 0, 0.03, 0);
		} else if (leaving) {
			setScale(scale() - 0.13f);
			if (scale() < 0.1f) discard();
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<>(this, "action", 2, state -> state.setAndContinue(switch (state.getAnimatable().actionState(state)) {
			case BITE -> BITES;
			case IDLE -> WAITS;
			case SPOT -> SPOTS;
			default -> DRIVES;
		})).setAnimationSpeedHandler(tank -> tank.state() != DRIVE ? 1 : Math.max(0.3, Math.sqrt(tank.distanceToSqr(tank.xo, tank.yo, tank.zo)) / (TRACKS * SIZE))));
	}
}
