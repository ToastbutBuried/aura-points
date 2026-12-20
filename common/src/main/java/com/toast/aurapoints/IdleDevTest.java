package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.ability.IdleAnimations;
import com.toast.aurapoints.ability.Mage;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.network.BendingAnimPacket.Hold;
import com.toast.aurapoints.network.BendingAnimPacket.Idle;
import com.toast.aurapoints.shim.neoforge.common.util.FakePlayerFactory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.phys.Vec3;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * DEV ONLY (registered by DevTest): /auradev idlepicktest - which idles the server picks (5.90.0): every aura has its own,
 * a branch's only for that branch, staff and weapon ones only with that in hand, and an idle for two only for two
 * players standing face to face, close, both idle, and not again at once.
 */
public final class IdleDevTest {

	private IdleDevTest() {
	}

	private static int failed;

	private static void check(String what, boolean ok) {
		if (!ok) failed++;
		AuraPoints.LOGGER.info("[idlepicktest] {} {}", ok ? "ok  " : "FAIL", what);
	}

	private static Map<Idle, Integer> picks(ServerPlayer p, AuraType aura, Branch branch, ItemStack hand) {
		AuraPlayerData data = new AuraPlayerData();
		data.aura = aura;
		if (branch != null) {
			data.branches.put(aura, branch);
			data.mastery.put(aura, 5); // (a branch only counts from a Mastery level on)
		}
		p.setItemInHand(InteractionHand.MAIN_HAND, hand);
		Map<Idle, Integer> n = new EnumMap<>(Idle.class);
		int last = -1;
		for (int i = 0; i < 2000; i++) {
			Idle idle = IdleAnimations.devPick(p, data, last);
			last = idle.ordinal();
			n.merge(idle, 1, Integer::sum);
		}
		return n;
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("idlepicktest").executes(ctx -> {
			failed = 0;
			ServerLevel level = ctx.getSource().getLevel();
			ServerPlayer a = FakePlayerFactory.get(level, new GameProfile(UUID.fromString("5d1e3c1a-0000-4000-8000-00000000c901"), "IdleA"));
			ServerPlayer b = FakePlayerFactory.get(level, new GameProfile(UUID.fromString("5d1e3c1a-0000-4000-8000-00000000c902"), "IdleB"));
			try {
				for (AuraType aura : AuraType.values()) {
					var n = picks(a, aura, null, ItemStack.EMPTY);
					long own = n.keySet().stream().filter(i -> i.aura == aura).count();
					boolean clean = n.keySet().stream().allMatch(i -> (i.aura == null || i.aura == aura) && i.branch == null && i.hold != Hold.STAFF && i.hold != Hold.WEAPON && i.hold != Hold.PAIR);
					check(aura + " empty hand: " + own + " own idles, nothing foreign " + n, clean && (own >= (aura == AuraType.MAGE ? 1 : 3) || aura == AuraType.RESONANCE));
				}
				check("no aura: only shared", picks(a, null, null, ItemStack.EMPTY).keySet().stream().allMatch(i -> i.aura == null && i.branch == null));
				for (Branch branch : Branch.values()) {
					if (branch.aura != AuraType.MAGE) continue;
					ItemStack staff = new ItemStack(AuraPoints.APPRENTICE_WAND.get());
					staff.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(Mage.staffLook(branch)));
					var n = picks(a, AuraType.MAGE, branch, staff);
					long mine = n.keySet().stream().filter(i -> i.branch == branch).count(), other = n.keySet().stream().filter(i -> i.branch != null && i.branch != branch).count();
					boolean twirls = n.containsKey(Idle.MAGE_TWIRL), holdsIt = branch != Branch.ELEMENTALIST && branch != Branch.WARDEN;
					check(branch + " with its staff: " + mine + " of its own, " + other + " of others, twirl " + twirls, mine == 1 && other == 0 && twirls == holdsIt);
				}
				check("sword: weapon idles", picks(a, AuraType.FIRE, null, new ItemStack(Items.IRON_SWORD)).containsKey(Idle.WEAPON_SHOULDER));
				check("stone block: no weapon idles", picks(a, AuraType.FIRE, null, new ItemStack(Items.STONE)).keySet().stream().noneMatch(i -> i.hold == Hold.WEAPON));
				a.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

				Vec3 at = ctx.getSource().getPosition().add(0, 0, 20);
				long now = 1_000_000;
				check("face to face, 1.6 apart", pair(a, b, at, 1.6, 0, 180, now, 400, true) != null);
				check("again at once: no", pair(a, b, at, 1.6, 0, 180, now + 200, 400, false) == null);
				check("a minute later: yes", pair(a, b, at, 1.6, 0, 180, now + 1200, 400, false) != null);
				check("looking the same way: no", pair(a, b, at, 1.6, 0, 0, now, 400, true) == null);
				check("back to back: no", pair(a, b, at, 1.6, 180, 0, now, 400, true) == null);
				check("5 apart: no", pair(a, b, at, 5, 0, 180, now, 400, true) == null);
				check("just stopped: no", pair(a, b, at, 1.6, 0, 180, now, 10, true) == null);
				boolean bump = false, rps = false, farBump = false, closeRps = false;
				for (int i = 0; i < 60; i++) {
					Idle near = pair(a, b, at, 1.8, 0, 180, now, 400, true), far = pair(a, b, at, 2.8, 0, 180, now, 400, true);
					bump |= near == Idle.PAIR_BUMP;
					rps |= near == Idle.PAIR_RPS;
					farBump |= far == Idle.PAIR_BUMP;
					closeRps |= pair(a, b, at, 1.4, 0, 180, now, 400, true) != Idle.PAIR_BUMP;
				}
				check("1.8 apart: both kinds, 2.8: never a fist bump, 1.4: always one", bump && rps && !farBump && !closeRps);
				check("0.9 apart: nothing", pair(a, b, at, 0.9, 0, 180, now, 400, true) == null);
			} finally {
				IdleAnimations.forget(a);
				IdleAnimations.forget(b);
			}
			AuraPoints.LOGGER.info("[idlepicktest] done, {} failed", failed);
			return 1;
		})));
	}

	/** a at {@code at} looking {@code yawA}, b {@code apart} blocks in front (+z) looking {@code yawB}. */
	private static Idle pair(ServerPlayer a, ServerPlayer b, Vec3 at, double apart, float yawA, float yawB, long now, int idle, boolean fresh) {
		a.moveTo(at.x, at.y, at.z, yawA, 0);
		b.moveTo(at.x, at.y, at.z + apart, yawB, 0);
		a.setYHeadRot(yawA);
		b.setYHeadRot(yawB);
		a.setOnGround(true);
		b.setOnGround(true);
		return IdleAnimations.devPair(a, b, now, idle, fresh);
	}
}
