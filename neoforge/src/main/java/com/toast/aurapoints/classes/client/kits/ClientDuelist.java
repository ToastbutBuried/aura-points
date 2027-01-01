package com.toast.aurapoints.classes.client.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.kits.DuelistGear;
import com.toast.aurapoints.classes.client.moves.ClientMoves;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * CLIENT ONLY. The Duelist's clicks: a tap of the right button that would do nothing else is a parry; a left click is a
 * riposte (which one depends on how they move) or a Draw Cut only at an enemy and only when one is ready, else it stays the
 * game's own. The dash is flown here.
 */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class ClientDuelist extends ClientKit {
	/** The one instance, for the packets and the tick before the game's own. */
	private static ClientDuelist it;
	private static final Map<Class<?>, Boolean> BLOCKS = new HashMap<>(), ITEMS = new HashMap<>();
	/** Arrows a parry stopped: they hit nobody until they are sent back or lie on the ground. */
	private static final Map<Integer, Integer> STOPPED = new HashMap<>();
	private static int clock;

	private int openUntil = -1, riposteUntil = -1, by = -1, window = 7, tapped = -1000;
	private float riposteRange = 4.5f, drawRange = 6, passSpeed = 0.9f;
	private boolean draw;
	/** The right button was up since the last parry: holding it is no second tap. The left one still down after a cut. */
	private boolean released = true, swallow;
	@Nullable
	private LivingEntity offered;
	/** Which riposte the offer is, as they move right now. */
	private Move would = Move.NONE;

	// the dash: straight at them, past them (points measured from the enemy) or down on them
	private int dash = -1, dashLeft;
	private double dashSpeed;
	private boolean plunge;
	@Nullable
	private Vec3[] way;
	private int wayAt;

	ClientDuelist() {
		it = this;
		Net.onClient("duelme", t -> {
			openUntil = clock + t.getInt("open");
			riposteUntil = clock + t.getInt("rip");
			by = t.getInt("by");
			window = t.getInt("win");
			riposteRange = t.getFloat("rr");
			drawRange = t.getFloat("dr");
			passSpeed = t.getFloat("ps");
			draw = t.getBoolean("draw");
		});
		// the server saw it another way: no running past, no plunge that is none
		Net.onClient("duelcut", t -> {
			if (dash < 0) return;
			Move m = Move.of(t.getInt("m"));
			dash = t.getInt("id");
			way = null;
			plunge = m == Move.RIPOSTE_FALL || plunge && m == Move.FINISH_CUT;
			dashSpeed = 0.85;
			dashLeft = Math.min(dashLeft, 7);
		});
		Net.onClient("duelstop", t -> {
			STOPPED.put(t.getInt("id"), clock + 200);
			var level = Minecraft.getInstance().level;
			if (level == null || !(level.getEntity(t.getInt("id")) instanceof AbstractArrow a)) return;
			a.setPos(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
			a.setDeltaMovement(0, -0.02, 0);
		});
		// on its way back: from the blade, at the shooter
		Net.onClient("duelback", t -> {
			STOPPED.remove(t.getInt("id"));
			var level = Minecraft.getInstance().level;
			if (level == null || !(level.getEntity(t.getInt("id")) instanceof AbstractArrow a)) return;
			a.setPos(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
			a.lerpMotion(t.getDouble("vx"), t.getDouble("vy"), t.getDouble("vz"));
		});
		ClientDuelistLook.init();
		ClientDuelistClash.init();
	}

	@Override
	void clear() {
		openUntil = riposteUntil = by = -1;
		draw = swallow = false;
		released = true;
		dash = -1;
		way = null;
		plunge = false;
		offered = null;
		tapped = -1000;
	}

	private static boolean ready(LocalPlayer p) {
		return ClientMoves.free() && !p.isPassenger() && !p.isSleeping() && !p.isFallFlying() && !p.isUsingItem() && DuelistGear.sword(p.getMainHandItem());
	}

	// ---- right click: parry

	@Override
	void click(LocalPlayer p, InputEvent.InteractionKeyMappingTriggered event) {
		if (event.isAttack()) {
			attack(p, event);
			return;
		}
		if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND || !ready(p) || !quiet(p, Minecraft.getInstance().hitResult)) return;
		if (!released) return;
		event.setCanceled(true);
		event.setSwingHand(false);
		released = false;
		if (clock < openUntil || dash >= 0 || clock - tapped < window) return;
		tapped = clock;
		send("parry");
		ClientMoves.show(Move.SWORD_READY, -1);
	}

	/** Would this right click do nothing at all without us? */
	private static boolean quiet(LocalPlayer p, HitResult hit) {
		ItemStack main = p.getMainHandItem(), off = p.getOffhandItem();
		if (DuelistGear.acts(p, main) || DuelistGear.acts(p, off)) return false;
		if (hit instanceof EntityHitResult eh) return DuelistGear.foe(p, eh.getEntity());
		if (!(hit instanceof BlockHitResult bh) || hit.getType() == HitResult.Type.MISS) return true;
		BlockState state = p.level().getBlockState(bh.getBlockPos());
		// sneaking with something in the hand goes past the block, but not past what the items do to it
		return (p.isShiftKeyDown() || !clickable(state)) && !worksOn(main) && !worksOn(off);
	}

	private static boolean worksOn(ItemStack s) {
		return !s.isEmpty() && (s.getItem() instanceof BlockItem || ITEMS.computeIfAbsent(s.getItem().getClass(), c -> own(c, Item.class, null, "useOn", UseOnContext.class)));
	}

	/** Blocks that bring their own code for a click, and the crops that right-click harvest picks. */
	private static boolean clickable(BlockState state) {
		if (state.getBlock() instanceof BushBlock || state.getBlock() instanceof CocoaBlock || state.hasBlockEntity()) return true;
		return BLOCKS.computeIfAbsent(state.getBlock().getClass(), c ->
				own(c, Block.class, BlockBehaviour.class, "useWithoutItem", BlockState.class, Level.class, BlockPos.class, Player.class, BlockHitResult.class)
						|| own(c, Block.class, BlockBehaviour.class, "useItemOn", ItemStack.class, BlockState.class, Level.class, BlockPos.class, Player.class, InteractionHand.class, BlockHitResult.class));
	}

	private static boolean own(Class<?> c, Class<?> end, @Nullable Class<?> orEnd, String method, Class<?>... args) {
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

	// ---- left click: riposte, Draw Cut

	private void attack(LocalPlayer p, InputEvent.InteractionKeyMappingTriggered event) {
		if (swallow) {
			// the button is still down from the cut: it does not start to dig now
			event.setCanceled(true);
			event.setSwingHand(false);
			return;
		}
		var mode = Minecraft.getInstance().gameMode;
		if (mode == null || mode.isDestroying() || !ready(p)) return;
		boolean riposte = clock <= riposteUntil;
		LivingEntity e = riposte ? riposteAt(p) : drawAt(p);
		if (e == null) return;
		event.setCanceled(true);
		event.setSwingHand(false);
		swallow = true;
		int side = riposte && !ClientClasses.finish ? sideways(p) : 0;
		Move m = ClientClasses.finish ? Move.FINISH_CUT : riposte ? wish(p, e) : Move.DRAW_CUT;
		CompoundTag t = new CompoundTag();
		t.putInt("id", e.getId());
		t.putInt("side", m == Move.RIPOSTE_PASS ? side : 0);
		t.putInt("m", m.ordinal());
		send(riposte ? "riposte" : "draw", t);
		ClientMoves.show(m, e.getId());
		p.resetAttackStrengthTicker();
		riposteUntil = -1;
		draw = false;
		way = m == Move.RIPOSTE_PASS ? DuelistGear.pass(p, e, side) : null;
		plunge = riposte && DuelistGear.air(p);
		if (way != null || plunge) {
			dash = e.getId();
			dashSpeed = plunge ? 0.55 : passSpeed;
			dashLeft = plunge ? 9 : Mth.ceil(8 / dashSpeed);
			wayAt = 0;
		} else if (p.onGround() && !p.isInWater() && DuelistGear.gap(p, e) > 0.1 && DuelistGear.clear(p, e)) {
			dash = e.getId();
			dashLeft = 7;
			dashSpeed = riposte ? 0.85 : 1.1;
		}
	}

	/** 1 = only the left key and really moving that way, -1 = the right one, 0 = anything else. */
	private static int sideways(LocalPlayer p) {
		int side = Mth.sign(p.input.leftImpulse);
		if (side == 0 || p.input.forwardImpulse != 0) return 0;
		return new Vec3(p.getX() - p.xo, 0, p.getZ() - p.zo).dot(DuelistGear.left(p, side)) > 0.03 ? side : 0;
	}

	/** Which riposte a click would be right now. The server asks itself the same. */
	private static Move wish(LocalPlayer p, LivingEntity e) {
		if (DuelistGear.air(p)) return Move.RIPOSTE_FALL;
		int side = sideways(p);
		return side != 0 && DuelistGear.pass(p, e, side) != null ? Move.RIPOSTE_PASS : Move.RIPOSTE;
	}

	/** Whom a riposte would hit: who is under the crosshair, else the one just parried if they are about there. */
	@Nullable
	private LivingEntity riposteAt(LocalPlayer p) {
		LivingEntity e = aimed(p, riposteRange);
		if (e != null) return e;
		if (!(p.level().getEntity(by) instanceof LivingEntity l) || !DuelistGear.foe(p, l) || l.getBoundingBox().distanceToSqr(p.getEyePosition()) > riposteRange * riposteRange || !p.hasLineOfSight(l)) return null;
		Vec3 to = l.position().subtract(p.position()).multiply(1, 0, 1).normalize();
		return to.dot(Vec3.directionFromRotation(0, p.getYRot())) > 0.75 ? l : null;
	}

	/** Whom a Draw Cut would hit: only somebody right under the crosshair with a free way, so mining stays mining. */
	@Nullable
	private LivingEntity drawAt(LocalPlayer p) {
		if (!draw || !p.onGround() || p.isInWater()) return null;
		LivingEntity e = aimed(p, drawRange);
		return e != null && DuelistGear.clear(p, e) ? e : null;
	}

	/** The first enemy on the line of sight, before any block. */
	@Nullable
	private static LivingEntity aimed(LocalPlayer p, double range) {
		Vec3 eye = p.getEyePosition(), to = eye.add(p.getLookAngle().scale(range));
		HitResult wall = p.level().clip(new ClipContext(eye, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
		if (wall.getType() != HitResult.Type.MISS) to = wall.getLocation();
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(p, eye, to, new AABB(eye, to).inflate(1), e -> !e.isSpectator() && e.isPickable(), range * range);
		return hit != null && DuelistGear.foe(p, hit.getEntity()) ? (LivingEntity) hit.getEntity() : null;
	}

	// ---- the dash: on the ground, never over an edge

	@SubscribeEvent
	public static void before(ClientTickEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.isPaused() || it == null || it.dash < 0) return;
		it.fly(mc.player);
	}

	private void fly(LocalPlayer p) {
		Entity e = p.level().getEntity(dash);
		if (plunge) {
			fall(p, e);
			return;
		}
		if (way != null) {
			past(p, e);
			return;
		}
		double gap = e == null ? 0 : DuelistGear.gap(p, e);
		Vec3 dir = e == null ? Vec3.ZERO : e.position().subtract(p.position()).multiply(1, 0, 1).normalize(), v = p.getDeltaMovement();
		double step = Math.min(dashSpeed, gap);
		if (gap <= 0.05 || --dashLeft < 0 || !ready(p) || p.horizontalCollision && dashLeft < 5 || !DuelistGear.clear(p, dir, step)) {
			dash = -1;
			p.setDeltaMovement(v.x * 0.2, v.y, v.z * 0.2);
			return;
		}
		p.setDeltaMovement(dir.x * step, v.y, dir.z * step);
	}

	/** Along the way round them, as fast as the server says. It ends standing still behind them. */
	private void past(LocalPlayer p, @Nullable Entity e) {
		Vec3 v = p.getDeltaMovement(), here = p.position().multiply(1, 0, 1);
		Vec3 step = Vec3.ZERO;
		double left = dashSpeed;
		if (e != null) {
			Vec3 mid = e.position().multiply(1, 0, 1);
			while (wayAt < way.length && left > 1.0E-3) {
				Vec3 to = mid.add(way[wayAt]).subtract(here.add(step));
				double far = to.length();
				if (far > left) {
					step = step.add(to.scale(left / far));
					break;
				}
				step = step.add(to);
				left -= far;
				wayAt++;
			}
		}
		double far = step.length();
		if (e == null || far < 0.02 || --dashLeft < 0 || !ready(p) || p.horizontalCollision && dashLeft < 7 || !DuelistGear.clear(p, step.scale(1 / far), far)) {
			dash = -1;
			way = null;
			p.setDeltaMovement(0, v.y, 0);
			return;
		}
		p.setDeltaMovement(step.x, v.y, step.z);
	}

	/** Hangs for a tick, then comes down on them; pulled forward only where there is ground to land on. */
	private void fall(LocalPlayer p, @Nullable Entity e) {
		Vec3 v = p.getDeltaMovement();
		if (e == null || p.onGround() || --dashLeft < 0 || !ready(p) || p.isInWater()) {
			dash = -1;
			plunge = false;
			p.setDeltaMovement(v.x * 0.2, v.y, v.z * 0.2);
			return;
		}
		Vec3 step = e.position().subtract(p.position()).multiply(1, 0, 1).normalize().scale(Math.min(dashSpeed, DuelistGear.gap(p, e)));
		if (!DuelistGear.landing(p, step)) step = Vec3.ZERO;
		p.setDeltaMovement(step.x, dashLeft == 8 ? Math.min(v.y, 0.1) : Math.min(v.y, -0.55), step.z);
	}

	@Override
	void movement(LocalPlayer p, MovementInputUpdateEvent event) {
		if (dash < 0) return;
		var in = event.getInput();
		in.forwardImpulse = in.leftImpulse = 0;
		in.jumping = false;
	}

	// ---- arrows

	/** An arrow we stop does not bounce off here before the server's word has come. */
	@SubscribeEvent
	public static void onImpact(ProjectileImpactEvent event) {
		if (!event.getEntity().level().isClientSide || !(event.getProjectile() instanceof AbstractArrow a) || !(event.getRayTraceResult() instanceof EntityHitResult hit)) return;
		boolean stopped = STOPPED.containsKey(a.getId());
		if (!stopped) {
			LocalPlayer p = Minecraft.getInstance().player;
			if (hit.getEntity() != p || p == null || a.getOwner() == p || !(ClientClasses.kit() instanceof ClientDuelist k) || ClientClasses.level < 2 || clock - k.tapped > k.window) return;
			if (a.getDeltaMovement().multiply(1, 0, 1).normalize().dot(Vec3.directionFromRotation(0, p.getYRot())) > -0.2) return;
			a.setDeltaMovement(Vec3.ZERO);
		}
		event.setCanceled(true);
	}

	// ---- every tick, on the screen

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		if (Minecraft.getInstance().level == null || Minecraft.getInstance().isPaused()) return;
		clock++;
		if (!STOPPED.isEmpty()) STOPPED.values().removeIf(t -> t < clock);
		ClientDuelistLook.tick();
		ClientDuelistClash.tick();
	}

	@Override
	void tick(LocalPlayer p) {
		var o = Minecraft.getInstance().options;
		if (!o.keyUse.isDown()) released = true;
		if (!o.keyAttack.isDown()) swallow = false;
		offered = !ready(p) || dash >= 0 ? null : clock <= riposteUntil ? riposteAt(p) : drawAt(p);
		would = offered != null && clock <= riposteUntil ? wish(p, offered) : Move.NONE;
	}

	@Override
	@Nullable
	Component hint(LocalPlayer p) {
		if (offered == null) return null;
		if (clock > riposteUntil) return Component.literal("Click: Draw Cut");
		String s = switch (would) {
			case RIPOSTE_PASS -> "Click: cut past them";
			case RIPOSTE_FALL -> "Click: cut from above";
			default -> "Click: stab";
		};
		// bosses keep their feet
		return Component.literal(ClientClasses.bar >= 0.99f && !offered.getType().is(Tags.EntityTypes.BOSSES) ? s + ", they will stagger" : s);
	}

	/** Full Focus shines. */
	@Override
	void hud(GuiGraphics g, LocalPlayer p, float partial) {
		if (ClientClasses.bar < 0.99f) return;
		int x = g.guiWidth() / 2 - 20, y = g.guiHeight() / 2 + 38, a = 110 + (int) (100 * Mth.sin((clock + partial) * 0.35f));
		g.renderOutline(x - 1, y - 1, 42, 4, Mth.clamp(a, 0, 255) << 24 | 0xFFFFFF);
	}
}
