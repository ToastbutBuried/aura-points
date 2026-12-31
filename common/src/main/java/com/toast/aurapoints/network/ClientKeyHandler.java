package com.toast.aurapoints.network;

import com.mojang.blaze3d.platform.InputConstants;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.shim.Platform;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterKeyMappingsEvent;
import com.toast.aurapoints.shim.neoforge.network.PacketDistributor;

/**
 * CLIENT ONLY. One rebindable key per keyed active ability (Shockwave,
 * Vanish, Dash, Super Wind Charge). They start unbound so they never collide
 * with anything; players bind them in Options > Controls > Aura Points. Each
 * press and release is sent to the server as an {@link AbilityKeyPacket}.
 *
 * Double Jump has no key of its own: a fresh jump press while in mid-air
 * sends a {@link DoubleJumpPacket}. The client doesn't know the player's aura,
 * so it sends it regardless and the server ignores it for everyone but Wind.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class ClientKeyHandler {

	private ClientKeyHandler() {
	}

	/** Ability 1, 2, 3 (whatever the aura puts there), then Item Use and Item Secondary, then the Ultimate, then Item Tertiary. Index = AbilityKeyPacket key. */
	public static final KeyMapping[] KEYS = new KeyMapping[com.toast.aurapoints.ability.AuraType.KEY_SLOTS + 5];
	private static final boolean[] WAS_DOWN = new boolean[KEYS.length];
	private static final String[] NAMES = {"ability_1", "ability_2", "ability_3", "itemuse", "itemsecondary", "ultimate", "itemtertiary", "mjolnirswing"};
	/** The Summon key (AbilityKeyPacket.SUMMON): its own field, since index 8 (MJOLNIR_ATTACK_HELD) has no KeyMapping. */
	public static final KeyMapping SUMMON = com.toast.aurapoints.shim.ClientPlatform.get().inGameKey(
			"key.aurapoints.summon", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.aurapoints");
	private static boolean summonWasDown = false;
	/** Mjölnir Unleash (5.71.0, AbilityKeyPacket.MJOLNIR_UNLEASH): unbound at first; sneak + Summon does the same. */
	public static final KeyMapping UNLEASH = com.toast.aurapoints.shim.ClientPlatform.get().inGameKey(
			"key.aurapoints.mjolnirunleash", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.aurapoints");
	private static boolean unleashWasDown = false;
	private static boolean jumpWasDown = false;
	/**
	 * Cast buffer (5.76 W4, option combat.castBuffer): an Ability key pressed in the last {@link #BUFFER_MILLIS} of its
	 * cooldown is not sent yet. BUFFERED[i] = when that cooldown ends (0 = nothing held); it is sent on the first tick
	 * after, and a release that came in between is sent right behind it (a tap). Dropped if the cooldown moved on.
	 */
	public static final long BUFFER_MILLIS = 200;
	private static final long[] BUFFERED = new long[com.toast.aurapoints.ability.AuraType.KEY_SLOTS];
	private static final com.toast.aurapoints.ability.AuraAbilities.Ability[] BUFFERED_ABILITY = new com.toast.aurapoints.ability.AuraAbilities.Ability[BUFFERED.length];
	private static final boolean[] RELEASED_WHILE_BUFFERED = new boolean[BUFFERED.length];
	/** The cooldown slot each held press waited on (FLIGHT while gliding, else null = main), re-checked at flush. */
	private static final AuraAbilities.Slot[] BUFFERED_SLOT = new AuraAbilities.Slot[BUFFERED.length];
	/** Left mouse as last reported to the server (only while Mjölnir is held: it keeps the hammer flight going). */
	private static boolean attackWasDown = false;

	static {
		for (int i = 0; i < KEYS.length; i++) {
			KEYS[i] = com.toast.aurapoints.shim.ClientPlatform.get().inGameKey(
					"key.aurapoints." + NAMES[i],
					InputConstants.Type.KEYSYM,
					InputConstants.UNKNOWN.getValue(), // no defaults: players pick their own keys (the chat hint asks)
					"key.categories.aurapoints");
		}
	}

	@SubscribeEvent
	public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
		for (KeyMapping key : KEYS) {
			event.register(key);
		}
		event.register(SUMMON);
		event.register(UNLEASH);
	}

	private static boolean cableJumpWasDown;
	private static int cablePulled = -100;

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft client = Minecraft.getInstance();
		boolean inGame = client.player != null && client.screen == null;

		long now = System.currentTimeMillis();
		for (int i = 0; i < KEYS.length; i++) {
			boolean down = inGame && com.toast.aurapoints.shim.ClientPlatform.get().isKeyDown(KEYS[i]);
			if (down == WAS_DOWN[i]) continue;
			WAS_DOWN[i] = down;
			if (client.player == null) continue;
			if (i < BUFFERED.length) {
				if (!down && BUFFERED[i] != 0) {
					RELEASED_WHILE_BUFFERED[i] = true; // sent behind the buffered press
					continue;
				}
				if (down && buffer(i, now)) continue;
			}
			PacketDistributor.sendToServer(new AbilityKeyPacket(i, down));
			if (down) com.toast.aurapoints.client.TriggerFx.onKey(i);
			com.toast.aurapoints.client.SpiritView.onKey(i, down);
			com.toast.aurapoints.client.GravityMove.onKey(i, down);
			if (down && i < com.toast.aurapoints.ability.AuraType.KEY_SLOTS) com.toast.aurapoints.client.ClientCooldowns.onKeyPressed(i);
		}
		flushBuffered(client, now);

		boolean summon = inGame && com.toast.aurapoints.shim.ClientPlatform.get().isKeyDown(SUMMON);
		if (summon != summonWasDown) {
			summonWasDown = summon;
			if (client.player != null) PacketDistributor.sendToServer(new AbilityKeyPacket(AbilityKeyPacket.SUMMON, summon));
		}

		boolean unleash = inGame && com.toast.aurapoints.shim.ClientPlatform.get().isKeyDown(UNLEASH);
		if (unleash != unleashWasDown) {
			unleashWasDown = unleash;
			if (client.player != null) PacketDistributor.sendToServer(new AbilityKeyPacket(AbilityKeyPacket.MJOLNIR_UNLEASH, unleash));
		}

		// Metal Cable: the jump key during the pull, or up to half a second after it, jumps off the chain
		if (inGame && ClientAuraState.aura == com.toast.aurapoints.ability.AuraType.EARTH && com.toast.aurapoints.client.IronHud.pulled()) cablePulled = client.player.tickCount;
		boolean jump = inGame && client.options.keyJump.isDown();
		if (jump && !cableJumpWasDown && Math.abs(client.player.tickCount - cablePulled) <= 10) {
			PacketDistributor.sendToServer(new AbilityKeyPacket(AbilityKeyPacket.CABLE_JUMP, true));
		}
		cableJumpWasDown = jump;

		// Ironbound: letting go of sneak takes the chosen shard into the hand
		int shard = com.toast.aurapoints.client.IronHud.tickPick();
		if (shard >= 0) PacketDistributor.sendToServer(new AbilityKeyPacket(AbilityKeyPacket.SHARD_TAKE + shard, true));

		// Mjölnir flight: the server wants to know how long left mouse stays down (and that it was let go)
		boolean attack = inGame && client.options.keyAttack.isDown()
				&& client.player.getMainHandItem().is(com.toast.aurapoints.AuraPoints.MJOLNIR_ITEM.get());
		if (attack != attackWasDown) {
			attackWasDown = attack;
			if (client.player != null) PacketDistributor.sendToServer(new AbilityKeyPacket(AbilityKeyPacket.MJOLNIR_ATTACK_HELD, attack));
		}
	}

	/** W4: holds a press that came within BUFFER_MILLIS of its slot's cooldown end. True = held, send nothing now. */
	private static boolean buffer(int i, long now) {
		if (!com.toast.aurapoints.config.AuraClientConfig.CAST_BUFFER.get() || ClientAuraState.aura == com.toast.aurapoints.ability.AuraType.MAGE) return false; // Mage pays mana, no cooldowns
		var slots = ClientAuraState.keySlots();
		var ability = i < slots.size() ? slots.get(i) : null;
		Minecraft mc = Minecraft.getInstance();
		if (ability == null || mc.player == null || !ClientAuraState.isOwned(ability) || ClientAuraState.isDisabled(ability)) return false;
		boolean flight = mc.player.isFallFlying() && ClientAuraState.hasFlightVersion(ability);
		AuraAbilities.Slot slot = flight ? AuraAbilities.Slot.FLIGHT : null;
		long[] cd = ClientAuraState.cooldown(ability, slot);
		if (cd == null || cd[1] <= now || cd[1] - now > BUFFER_MILLIS) return false;
		BUFFERED[i] = cd[1];
		BUFFERED_ABILITY[i] = ability;
		BUFFERED_SLOT[i] = slot;
		RELEASED_WHILE_BUFFERED[i] = false;
		com.toast.aurapoints.client.ClientCooldowns.onBuffered(ability);
		return true;
	}

	/** W4: sends each held press once its cooldown is over (and the release behind it if the key went up meanwhile). */
	private static void flushBuffered(Minecraft client, long now) {
		for (int i = 0; i < BUFFERED.length; i++) {
			if (BUFFERED[i] == 0 || now < BUFFERED[i]) continue;
			var ability = BUFFERED_ABILITY[i];
			boolean released = RELEASED_WHILE_BUFFERED[i];
			var slot = BUFFERED_SLOT[i];
			BUFFERED[i] = 0;
			BUFFERED_ABILITY[i] = null;
			BUFFERED_SLOT[i] = null;
			RELEASED_WHILE_BUFFERED[i] = false;
			// the slot changed (aura/loadout switch) or a new cooldown came in: drop it, and let a key still down stay down
			var slots = ClientAuraState.keySlots();
			boolean same = i < slots.size() && slots.get(i) == ability;
			long[] cd = ability == null ? null : ClientAuraState.cooldown(ability, slot);
			if (client.player == null || !same || cd != null && cd[1] > now + 50) {
				if (!released && WAS_DOWN[i]) WAS_DOWN[i] = false; // a key still held counts as a fresh press next tick
				continue;
			}
			PacketDistributor.sendToServer(new AbilityKeyPacket(i, true));
			com.toast.aurapoints.client.TriggerFx.onKey(i);
			com.toast.aurapoints.client.SpiritView.onKey(i, true);
			com.toast.aurapoints.client.GravityMove.onKey(i, true);
			com.toast.aurapoints.client.ClientCooldowns.onBufferedCast(ability, now);
			if (released) PacketDistributor.sendToServer(new AbilityKeyPacket(i, false));
		}
	}

	/**
	 * Double Jump is checked BEFORE the player ticks. After the tick, the normal
	 * jump from that same press has already lifted the player off the ground, so
	 * the first press would look like a mid-air press. Before the tick, a press
	 * only counts if the player was already airborne when it happened.
	 */
	@SubscribeEvent
	public static void onClientTickPre(ClientTickEvent.Pre event) {
		Minecraft client = Minecraft.getInstance();
		boolean inGame = client.player != null && client.screen == null;
		sendMoveKeys(client, inGame);

		// Only a fresh press counts: holding jump through a normal jump never double jumps.
		boolean jumpDown = inGame && client.options.keyJump.isDown();
		if (jumpDown && !jumpWasDown && canDoubleJump(client.player)) {
			PacketDistributor.sendToServer(new DoubleJumpPacket());
		}
		jumpWasDown = jumpDown;
	}

	private static int sentKeys;
	private static LocalPlayer sentKeysFor;

	/** Ticket #24: tells the server which movement keys are held, only when that changes (a screen open = none). */
	private static void sendMoveKeys(Minecraft client, boolean inGame) {
		if (client.player == null) {
			sentKeysFor = null;
			return;
		}
		var o = client.options;
		KeyMapping[] keys = {o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint};
		int mask = 0;
		for (int i = 0; inGame && i < keys.length; i++) if (keys[i].isDown()) mask |= 1 << i;
		if (sentKeysFor == client.player && sentKeys == mask) return;
		// a server without the mod has no such channel
		if (!Platform.get().canSendToServer(RiftInputPacket.TYPE)) return;
		PacketDistributor.sendToServer(new RiftInputPacket(RiftInputPacket.KEYS, 0, mask));
		sentKeys = mask;
		sentKeysFor = client.player;
	}

	/** Mid-air (a double jump) or gliding with an elytra (the flight lift); the server tells them apart. */
	private static boolean canDoubleJump(LocalPlayer player) {
		return player != null && !player.onGround() && !player.isPassenger() && !player.getAbilities().flying
				&& !player.isInWater() && !player.onClimbable();
	}
}
