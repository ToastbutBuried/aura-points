package com.toast.aurapoints.entity;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.toast.aurapoints.AuraPoints;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.function.Consumer;

/**
 * /aura platform ... for aurapoints:platform (permission level 2: ops, command blocks, datapack functions). Every value
 * is also an NBT tag (see {@link CollisionPlatform}); scale with /attribute ... minecraft:generic.scale.
 * <pre>
 * /aura platform spawn [width] [height]                  here, facing your way
 * /aura platform size &lt;targets&gt; &lt;width&gt; &lt;height&gt;
 * /aura platform seats &lt;targets&gt; &lt;count&gt; [spread] [seatY]
 * /aura platform mounty &lt;targets&gt; &lt;y&gt;              centre height over a vehicle's seat point
 * /aura platform rotate &lt;targets&gt; &lt;yaw&gt;
 * /aura platform carry|followyaw &lt;targets&gt; &lt;true|false&gt;
 * </pre>
 */
public final class PlatformCommand {

	private PlatformCommand() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		float min = CollisionPlatform.MIN_SIZE, max = CollisionPlatform.MAX_SIZE, off = CollisionPlatform.MAX_OFFSET;
		dispatcher.register(Commands.literal("aura").then(Commands.literal("platform")
				.requires(s -> s.hasPermission(2))
				.then(Commands.literal("spawn")
						.executes(ctx -> spawn(ctx, 2f, 0.5f))
						.then(Commands.argument("width", FloatArgumentType.floatArg(min, max))
								.executes(ctx -> spawn(ctx, FloatArgumentType.getFloat(ctx, "width"), 0.5f))
								.then(Commands.argument("height", FloatArgumentType.floatArg(min, max))
										.executes(ctx -> spawn(ctx, FloatArgumentType.getFloat(ctx, "width"), FloatArgumentType.getFloat(ctx, "height"))))))
				.then(Commands.literal("size").then(targets()
						.then(Commands.argument("width", FloatArgumentType.floatArg(min, max))
								.then(Commands.argument("height", FloatArgumentType.floatArg(min, max))
										.executes(ctx -> each(ctx, "size", p -> p.setSize(FloatArgumentType.getFloat(ctx, "width"), FloatArgumentType.getFloat(ctx, "height"))))))))
				.then(Commands.literal("seats").then(targets()
						.then(Commands.argument("count", IntegerArgumentType.integer(0, CollisionPlatform.MAX_SEATS))
								.executes(ctx -> each(ctx, "seats", p -> p.setSeats(IntegerArgumentType.getInteger(ctx, "count"))))
								.then(Commands.argument("spread", FloatArgumentType.floatArg(0, CollisionPlatform.MAX_SPREAD))
										.executes(ctx -> each(ctx, "seats", p -> {
											p.setSeats(IntegerArgumentType.getInteger(ctx, "count"));
											p.setSeatSpread(FloatArgumentType.getFloat(ctx, "spread"));
										}))
										.then(Commands.argument("seatY", FloatArgumentType.floatArg(-off, off))
												.executes(ctx -> each(ctx, "seats", p -> {
													p.setSeats(IntegerArgumentType.getInteger(ctx, "count"));
													p.setSeatSpread(FloatArgumentType.getFloat(ctx, "spread"));
													p.setSeatY(FloatArgumentType.getFloat(ctx, "seatY"));
												})))))))
				.then(Commands.literal("mounty").then(targets()
						.then(Commands.argument("y", FloatArgumentType.floatArg(-off, off))
								.executes(ctx -> each(ctx, "mount offset", p -> p.setMountY(FloatArgumentType.getFloat(ctx, "y")))))))
				.then(Commands.literal("rotate").then(targets()
						.then(Commands.argument("yaw", FloatArgumentType.floatArg(-360, 360))
								.executes(ctx -> each(ctx, "rotation", p -> p.setYaw(FloatArgumentType.getFloat(ctx, "yaw")))))))
				.then(Commands.literal("carry").then(targets()
						.then(Commands.argument("on", BoolArgumentType.bool())
								.executes(ctx -> each(ctx, "carry", p -> p.setCarry(BoolArgumentType.getBool(ctx, "on")))))))
				.then(Commands.literal("followyaw").then(targets()
						.then(Commands.argument("on", BoolArgumentType.bool())
								.executes(ctx -> each(ctx, "follow yaw", p -> p.setFollowYaw(BoolArgumentType.getBool(ctx, "on")))))))));
	}

	private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, ?> targets() {
		return Commands.argument("targets", EntityArgument.entities());
	}

	private static int spawn(CommandContext<CommandSourceStack> ctx, float width, float height) {
		CommandSourceStack src = ctx.getSource();
		ServerLevel level = src.getLevel();
		CollisionPlatform p = AuraPoints.PLATFORM.get().create(level);
		if (p == null) return 0;
		Vec3 at = src.getPosition();
		p.moveTo(at.x, at.y, at.z, src.getRotation().y, 0);
		p.setYaw(src.getRotation().y);
		p.setSize(width, height);
		level.addFreshEntity(p);
		src.sendSuccess(() -> Component.literal("Platform " + width + " x " + height + " spawned."), true);
		return 1;
	}

	/** Runs {@code change} on every platform among the targets; other entities are skipped. */
	private static int each(CommandContext<CommandSourceStack> ctx, String what, Consumer<CollisionPlatform> change) throws CommandSyntaxException {
		Collection<? extends Entity> targets = EntityArgument.getEntities(ctx, "targets");
		int n = 0;
		for (Entity e : targets) {
			if (e instanceof CollisionPlatform p) {
				change.accept(p);
				n++;
			}
		}
		if (n == 0) {
			ctx.getSource().sendFailure(Component.literal("No aurapoints:platform among the targets."));
			return 0;
		}
		int count = n;
		ctx.getSource().sendSuccess(() -> Component.literal("Platform " + what + " set on " + count + "."), true);
		return n;
	}
}
