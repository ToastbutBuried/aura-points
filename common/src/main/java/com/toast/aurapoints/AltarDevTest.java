package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.arena.AltarRitual;
import com.toast.aurapoints.arena.Arena;
import com.toast.aurapoints.arena.ArenaNpc;
import com.toast.aurapoints.arena.NpcKind;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.shim.neoforge.common.util.FakePlayerFactory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

/**
 * DEV ONLY (registered by DevTest): the awakening altar (5.26).
 * <ul>
 * <li>/auradev altartest - the island is built, and a fake player goes through every refusal (quest, Mastery, Aura,
 * place, busy, no Ultimate), the ritual itself (awakened, the cost taken, it runs and ends) and the replay with its
 * skip. Logs [altartest] lines with "(must be ...)".</li>
 * <li>/auradev ritual &lt;aura&gt; - a real player: taken to the altar, the show plays for that aura, nothing checked,
 * nothing taken, nothing awakened (to look at the cutscene).</li>
 * </ul>
 */
public final class AltarDevTest {

	private AltarDevTest() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("ritual")
				.then(Commands.argument("aura", StringArgumentType.word()).executes(ctx -> {
					ServerPlayer player = ctx.getSource().getPlayerOrException();
					AuraType aura = AuraType.byId(StringArgumentType.getString(ctx, "aura"));
					ServerLevel arena = Arena.level(player.getServer());
					if (aura == null || arena == null) return 0;
					if (player.level() != arena) player.teleportTo(arena, Arena.ALTAR.x, Arena.ALTAR.y, Arena.ALTAR.z, 90f, 0f);
					AuraFx.later(player.getServer(), 20, () -> AltarRitual.start(player, aura, true));
					return 1;
				}))));

		// the portals for screenshots (the dev camera films from in front of the player, so they stand facing away from the arch)
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("portalview").executes(ctx -> {
			ServerPlayer player = ctx.getSource().getPlayerOrException();
			ServerLevel arena = Arena.level(player.getServer());
			MinecraftServer server = player.getServer();
			if (arena == null) return 0;
			int fl = Arena.FLOOR;
			player.teleportTo(arena, Arena.ISLAND_X - 4.5, fl + 1, 0.5, 90f, -12f);
			AuraFx.later(server, 60, () -> AltarRitual.devFlash(player));
			AuraFx.later(server, 160, () -> player.teleportTo(arena, Arena.ROOM_ENTRY.x - 1, Arena.ROOM_ENTRY.y, Arena.ROOM_ENTRY.z, -90f, -12f));
			AuraFx.later(server, 200, () -> AltarRitual.devFlash(player));
			return 1;
		})));

		// a look round for screenshots: the lobby's islets from high up, the portal island, the hall, then the ritual
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("altartour")
				.then(Commands.argument("aura", StringArgumentType.word()).executes(ctx -> {
					ServerPlayer player = ctx.getSource().getPlayerOrException();
					AuraType aura = AuraType.byId(StringArgumentType.getString(ctx, "aura"));
					ServerLevel arena = Arena.level(player.getServer());
					MinecraftServer server = player.getServer();
					if (aura == null || arena == null) return 0;
					int fl = Arena.FLOOR;
					player.teleportTo(arena, -34.5, fl + 24, 34.5, -135f, 20f);
					AuraFx.later(server, 80, () -> player.teleportTo(arena, 34.5, fl + 22, -34.5, 45f, 22f));
					AuraFx.later(server, 160, () -> player.teleportTo(arena, Arena.ISLAND_X - 6.5, fl + 1, 0.5, -90f, -8f));
					AuraFx.later(server, 240, () -> player.teleportTo(arena, Arena.ROOM_ENTRY.x, Arena.ROOM_ENTRY.y, Arena.ROOM_ENTRY.z, -90f, -10f));
					AuraFx.later(server, 320, () -> player.teleportTo(arena, Arena.ALTAR_X + 15.5, fl + 3, 12.5, 130f, -2f));
					AuraFx.later(server, 400, () -> AltarRitual.start(player, aura, true));
					return 1;
				}))));

		dispatcher.register(Commands.literal("auradev").then(Commands.literal("altartest").executes(ctx -> {
			MinecraftServer server = ctx.getSource().getServer();
			ServerLevel arena = Arena.level(server);
			if (arena == null) {
				log("no arena dimension (must not happen)");
				return 0;
			}
			AuraState state = AuraState.get(server);
			// the map
			int ax = Arena.ALTAR_X, fl = Arena.FLOOR;
			int n = AltarRitual.auras().size(), glass = 0, posts = 0;
			int ring = (int) Math.ceil(Arena.CRYSTAL_RING) + 2;
			for (BlockPos pos : BlockPos.betweenClosed(ax - ring, fl + 2, -ring, ax + ring, fl + 2, ring)) {
				if (!arena.getBlockState(pos).is(Blocks.BARRIER)) continue;
				if (Math.hypot(pos.getX() - ax, pos.getZ()) < Arena.CRYSTAL_RING - 2) glass++;
				else posts++;
			}
			// the great pillars are mirror-symmetric on both axes (Toast saw them off centre before 5.29), the crystals across the way in
			boolean mirrored = true;
			java.util.Set<String> spots = new java.util.HashSet<>(), plinths = new java.util.HashSet<>();
			for (int i = 0; i < Arena.PILLARS; i++) {
				var pp = AltarRitual.pillar(i);
				spots.add(Math.round(pp.x - ax - 0.5) + "," + Math.round(pp.z - 0.5));
			}
			for (int i = 0; i < n; i++) {
				var pp = AltarRitual.crystal(i, n);
				plinths.add(Math.round(pp.x - ax - 0.5) + "," + Math.round(pp.z - 0.5));
			}
			for (String sp : spots) {
				String[] xz = sp.split(",");
				int px = Integer.parseInt(xz[0]), pz = Integer.parseInt(xz[1]);
				if (!spots.contains((-px) + "," + pz) || !spots.contains(px + "," + (-pz))) mirrored = false;
			}
			for (String sp : plinths) {
				String[] xz = sp.split(",");
				if (!plinths.contains(xz[0] + "," + (-Integer.parseInt(xz[1])))) mirrored = false;
			}
			log("pillars and crystals mirror-symmetric " + mirrored + " (must be true): " + spots + " / " + plinths);
			// room to grow: with 24 auras no two plinths are closer than 4 blocks, and none stands in the way in
			double tight = 99, way = 99;
			for (int i = 0; i < 24; i++) {
				var a = AltarRitual.crystal(i, 24);
				if (i > 0) tight = Math.min(tight, a.distanceTo(AltarRitual.crystal(i - 1, 24)));
				if (a.x < ax) way = Math.min(way, Math.abs(a.z - 0.5));
			}
			log("24 auras would fit: nearest plinths " + tight + " apart, " + way + " beside the way in " + (tight > 4 && way > 5) + " (must be true)");
			// entities only load with their chunk: hold the keeper's while the test runs
			// the Altar Hall (R 26 + wall) spans chunks x (ax - 31) >> 4 .. (ax + 31) >> 4, z -2 .. 1: hold them all while the test runs
			for (int cxk = (ax - 31) >> 4; cxk <= (ax + 31) >> 4; cxk++) for (int czk = -2; czk <= 1; czk++) arena.setChunkForced(cxk, czk, true);
			for (int czk = -1; czk <= 0; czk++) arena.setChunkForced(Arena.ISLAND_X >> 4, czk, true); // the island's portal
			log("map version " + state.arenaMapVersion + " current " + (state.arenaMapVersion == com.toast.aurapoints.arena.ArenaBuilder.MAP_VERSION) + " (must be true), dais heart " + arena.getBlockState(new BlockPos(ax, fl + Arena.PODIUM_TIERS, 0)).is(Blocks.CRYING_OBSIDIAN)
					+ " (must be true), bridge " + arena.getBlockState(new BlockPos(29, fl, 0)).is(Blocks.QUARTZ_BRICKS) + " (must be true), rail gap "
					+ arena.getBlockState(new BlockPos(26, fl + 1, 0)).isAir() + " (must be true)");
			int islets = com.toast.aurapoints.arena.ArenaBuilder.lobbyIsletsMade();
			if (islets < 0) log("lobby islets not checked: the map was built on an earlier start (they are only counted while it is built)");
			else log("lobby islets all round " + islets + " (must be 26), placed " + (islets == 26) + " (must be true)");
			log("great pillars' barrier " + glass + ", crystals' " + posts + " " + (glass == Arena.PILLARS * 9 && posts == n) + " (must be true: 3x3 each, 1 each)");

			ServerPlayer fake = FakePlayerFactory.get(arena, new GameProfile(UUID.fromString("5d1e3c1a-0000-4000-8000-00000000c301"), "AltarTest"));
			fake.moveTo(Arena.ALTAR.x - 3, Arena.ALTAR.y - 1, Arena.ALTAR.z, 0, 0);
			AltarRitual.testPlayer = fake;
			AuraPlayerData data = state.getOrCreate(fake.getUUID());
			data.aura = AuraType.FIRE;
			data.rolled.add(AuraType.FIRE);
			data.awakened.clear();
			data.altarUnlocked.clear();
			data.arenaRealAura = null;
			data.mastery.put(AuraType.FIRE, 3);
			AuraCurrency.set(fake, 500);
			log("no quest: '" + AltarRitual.begin(fake, false) + "' (must name the Awakening quest)");
			log("unlock " + AltarRitual.unlock(fake, AuraType.FIRE, true) + " again " + AltarRitual.unlock(fake, AuraType.FIRE, true) + " (must be true false)");
			log("Mastery III: '" + AltarRitual.begin(fake, false) + "' (must ask for Mastery " + AuraConfig.ULT_ALTAR_MASTERY + ")");
			data.mastery.put(AuraType.FIRE, 5);
			log("500 Aura: '" + AltarRitual.begin(fake, false) + "' (must name the cost)");
			AuraCurrency.set(fake, 1000);
			fake.moveTo(Arena.ALTAR.x - 60, Arena.ALTAR.y - 1, Arena.ALTAR.z, 0, 0);
			log("60 blocks away: '" + AltarRitual.begin(fake, false) + "' (must say come to the altar)");
			fake.moveTo(Arena.ALTAR.x - 3, Arena.ALTAR.y - 1, Arena.ALTAR.z, 0, 0);
			log("watch with no ritual running: refused " + (AltarRitual.running() == false) + " (must be true)");
			log("replay before awakening: '" + AltarRitual.begin(fake, true) + "' (must say not awakened)");
			String began = AltarRitual.begin(fake, false);
			log("ritual: refusal " + began + " awakened " + data.awakened.contains(AuraType.FIRE) + " balance " + AuraCurrency.get(fake) + " running " + AltarRitual.running()
					+ " (must be null true " + (1000 - AuraConfig.ULT_ALTAR_COST) + " true)");
			log("a second one meanwhile: '" + AltarRitual.begin(fake, true) + "' (must say under way), skip a first ritual " + AltarRitual.skip(fake) + " (must be false)");
			AuraFx.later(server, 30, () -> {
				log("30 ticks in: running " + AltarRitual.running() + " in ritual " + AltarRitual.inRitual(fake) + " (must be true true)");
				long keepers = arena.getEntitiesOfClass(ArenaNpc.class, new AABB(ax - 22, fl - 2, -22, ax + 22, fl + 8, 22), npc -> npc.kind() == NpcKind.ALTAR).size();
				log("altar keepers " + keepers + " (must be 1)");
				long pillars = tagged(arena, "aurapoints_altar_pillar"), ribs = tagged(arena, "aurapoints_altar_rib"), caps = tagged(arena, "aurapoints_altar_cap"),
						slitCount = tagged(arena, "aurapoints_altar_vein");
				log("great pillars " + pillars + " ribs " + ribs + " crystals " + caps + " veins " + slitCount + " "
						+ (pillars == Arena.PILLARS && ribs == Arena.PILLARS * 6 && caps == n && slitCount == n * 6) + " (must be true)");
				// the portals: the island's arch takes you in, the hall's door back out, nowhere else
				log("portal: island arch -> hall " + (AltarRitual.portalTarget(new net.minecraft.world.phys.Vec3(Arena.ISLAND_X + 0.5, fl + 1, 0.5)) == Arena.ROOM_ENTRY)
						+ ", hall door -> island " + (AltarRitual.portalTarget(new net.minecraft.world.phys.Vec3(Arena.ALTAR_X - Arena.ROOM_R - 0.5, fl + 1, 0.8)) == Arena.ISLAND_RETURN)
						+ ", beside the arch nothing " + (AltarRitual.portalTarget(new net.minecraft.world.phys.Vec3(Arena.ISLAND_X - 1.5, fl + 1, 0.5)) == null)
						+ " (must be true true true)");
				long props = tagged(arena, "aurapoints_altar_prop");
				log("keeper's lore for every crystal " + (AltarRitual.devLoreMissing().isEmpty()) + " " + AltarRitual.devLoreMissing() + " (must be true [])");
				// the portal flashes the walker's aura (both portals: the island arch and the hall door)
				int flashed = AltarRitual.devFlash(fake);
				log("portals flashed in Fire's colour " + flashed + ", both " + (flashed == 2) + " (must be true)");
				log("ritual props " + AltarRitual.liveProps() + " (in loaded chunks " + props + ") sigil, core and the two portals' colours " + (AltarRitual.liveProps() == 4) + " (must be true)");
				AuraFx.later(server, 200, () -> log("the crystals left their plinths " + AltarRitual.devAway(arena) + " of " + n + " " + (AltarRitual.devAway(arena) == n) + " (must be true)"));

				AuraFx.later(server, AltarRitual.END, () -> {
					log("crystals still away " + AltarRitual.devAway(arena) + " (must be 0)");
					log("after its length: running " + AltarRitual.running() + " (must be false), no gravity " + fake.isNoGravity() + " (must be false)");
					log("again: '" + AltarRitual.begin(fake, false) + "' (must say awakened already)");
					String replay = AltarRitual.begin(fake, true);
					log("replay: refusal " + replay + " balance " + AuraCurrency.get(fake) + " running " + AltarRitual.running() + " (must be null " + (1000 - AuraConfig.ULT_ALTAR_COST) + " true)");
					log("skip the replay " + AltarRitual.skip(fake) + " running " + AltarRitual.running() + " (must be true false)");
					for (int cxk = (ax - 31) >> 4; cxk <= (ax + 31) >> 4; cxk++) for (int czk = -2; czk <= 1; czk++) arena.setChunkForced(cxk, czk, false);
					for (int czk = -1; czk <= 0; czk++) arena.setChunkForced(Arena.ISLAND_X >> 4, czk, false);
					log("props left after the skip " + (AltarRitual.liveProps() == 0 && arena.getEntitiesOfClass(net.minecraft.world.entity.Display.ItemDisplay.class, new AABB(ax - 16, fl - 2, -16, ax + 16, fl + 24, 16), d -> d.getTags().contains("aurapoints_altar_prop")).size() == 0) + " (must be true)");
					data.aura = AuraType.RESONANCE;
					log("Resonance: '" + AltarRitual.begin(fake, false) + "' (must say no Ultimate)");
					data.aura = AuraType.FIRE;
					data.awakened.clear();
					data.altarUnlocked.clear();
					AltarRitual.testPlayer = null;
					log("altartest done");
				});
			});
			return 1;
		})));
	}

	private static long tagged(ServerLevel arena, String tag) {
		int r = Arena.ROOM_R + 1;
		return arena.getEntitiesOfClass(net.minecraft.world.entity.Display.ItemDisplay.class, new AABB(Arena.ALTAR_X - r, Arena.FLOOR - 2, -r, Arena.ALTAR_X + r, Arena.FLOOR + 24, r),
				d -> d.getTags().contains(tag)).size();
	}

	private static void log(String what) {
		AuraPoints.LOGGER.info("[altartest] {}", what);
	}
}
