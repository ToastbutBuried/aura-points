# Aura Points – Changelog (4.10 → 6.5.2)

Everyone needs the newest jar for their loader (NeoForge or Fabric) on their client, plus **GeckoLib**, **Pufferfish's Skills + Attributes** and **Player Animation Library (PAL)** from 6.5.1 on. Up to 6.5.0, and on Fabric, it is **Player Animator** instead; Fabric also needs **Fabric API**. See the [requirements](README.md#requirements).

4.36 and later come from the in-game changelog ([`aurapoints-changelog.txt`](common/src/main/resources/aurapoints-changelog.txt), shown by `/changelog`); 5.4.0 and some versions before it have extra detail here. 4.35.6 and older are the original detailed notes. Downloads are on the [releases page](https://github.com/ToastbutBuried/aura-points/releases).

---

## 6.5.2
- Swimming: your head turns smoothly when you start or stop. In 6.5.1 it jumped.
- Bosses and summoned creatures have their own heads on the minimap (Xaero's Minimap).

## 6.5.1
- New library: animations now run on Player Animation Library (PAL) instead of Player Animator, which is no longer developed. Everyone needs PAL on their client from this version on. The Aura Points updater installs it for you, otherwise get it on Modrinth. Your animations look the same, and you can delete Player Animator if no other mod needs it.
- Every cast, Ultimate and class move now plays in one smooth motion instead of stopping at each pose. Casting during another cast no longer makes your arms jump.
- Works with the Punchy mod: you no longer see your weapon twice during a parry, bonk, big swing or shield bash.
- Gravity spares your party: no damage, pushing or pulling for your friends.
- Gravity, Flyby: the camera moves back a little, so you see the moon you swing round (not with reduced motion). From far away it is a smooth swing and takes a moment longer.
- Gravity: your arms no longer cover the screen in Rolling Moon, and the Re-entry title no longer covers the ring you aim with.
- Redstone: walking backwards on stilts no longer drags the standing foot along.
- Field Cook: the campfire's flames no longer stick out of the pot, the fourth ingredient counts as 4/4, and the smoke of a hot pan rises from the pan.
- Fixed: an idle animation could start in the middle of a class move such as cooking.
- Fixed: blocks on the aura cards have their real colours again (Sand looked like gravel).
- Fixed: after a cast at high speed, such as Flyby, your arms no longer flash up at the edges of the screen.

## 6.5.0
- New: classes, an addon next to your aura. Your aura is your power, your class is how you fight. Pick one with /class: Bulwark, Freerunner, Monster Hunter, Field Cook, Loot Goblin or Duelist. /class duelist picks one directly.
- Every class has its own finisher: when an enemy is staggered, click to finish them. A short line under the crosshair shows what you can do right now.
- Duelist: three ripostes. Stand still for a stab, move sideways to cut past them, jump for a cut from above.
- Bulwark: everybody sees who is covered, and a full Grudge makes the bash a wide sweep.
- Freerunner: double-tap left, right or back for a quick step. At full Flow, sprint and click for a flying kick.
- Monster Hunter: your hits find weak spots too, and the bow has a Power Shot.
- Field Cook: right click with an empty bowl knocks arrows away. Cook all four kinds of food together for the Chef's Special.
- Loot Goblin: sneak and click to take a mob's weapon for a moment, or throw your trinket to distract them.
- Fixed: after switching or rolling an aura, the icon of your awakened Ultimate was missing.
- For server owners: the classes are off at first. CLASSES_ENABLED in config/aurapoints-classes.json switches them on. NeoForge only.
- A 6.4.0 player can still join, but needs this version for the classes.

## 6.4.0
- New aura: Gravity. You decide where down is: fall in any direction, make your enemies fall, catch their shots and let them rain down, and hang up a small moon that pulls everybody in. Its Ultimate, Re-entry: you shoot into the sky, steer your shadow over the ground and come down on it as a meteor. You can roll it now.
- Gravity has its own card, quests, and a crystal in the Altar Hall.
- Up in the sky you can look round slowly with the mouse. The shadow moves with your movement keys.
- For admins: /aura setaura now also gives Mastery V and the awakened Ultimate.
- Every player has to update to join a server with this version.

## 6.3.0
- A new aura is being tested. You can't roll it yet; it opens once it is ready.
- Every player has to update to join a server with this version.

## 6.2.1
- Redstone's stilts: your legs now line up with them and step slowly, without lifting high.
- Fixed: the aura cards of Redstone, Fate, Sand and Spirit showed a star instead of their own icon.

## 6.2.0
- New aura: Redstone. You wear the machine: piston boots that kick you off the ground, a piston fist that slams enemies into walls, and a dispenser pack on your back that shoots, blows steam or keeps watch behind you. Its Ultimate, Last Stop: you throw a bundle of rails, the track builds itself to your enemy, and a TNT minecart comes down it. You can roll it now.
- New: impact frames. At the biggest moments (every Ultimate, very heavy hits, finishing blows on players and bosses) the picture stands still for a blink, in black and white and then in your aura's colour.
- Impact frames are yours to set: /impactcolor (or the mod options) turns them off or softer, and picks the colour: your aura's, black and white, or any you like.
- A red redstone crystal for the Altar Hall.
- Every player has to update to join a server with this version.
- Working on now: Redstone's branches. They are still being planned, and the next release is about them.

## 6.1.0
- New aura: Spirit. Walk out of your body, knock the soul out of an enemy, slip into a mob and steer it, or bring back what you killed last. Its Ultimate is the Wild Hunt, its branches are Shepherd and Poltergeist. Nothing of it hurts your party.
- New Altar Hall: eight great pillars, and a crystal of its own for every aura. In the ritual the crystals fly to you and circle you.
- Fixed: a pillar stood right in front of the altar hall's entrance, and Arcane's pillar wore Shadow's crystal.
- Every player has to update to join a server with this version.
- Working on now: impact frames, a short black-and-white freeze for the biggest moments (Ultimates, big explosions, finishing blows).
- Next release: the Redstone aura. You wear the machine: piston boots, a piston fist and a dispenser pack, and an Ultimate that lays rails to your enemy and sends a TNT minecart down them.

## 6.0.2
- Fixed: the Thorn Sentinel and the tentacles of Maelstrom always faced the same way too. Now the sentinel turns to its target and the tentacles to the middle of the whirlpool.

## 6.0.1
- Fixed: Trigger's Seeker, the head of the Verdant Viper and the shadow clone (Umbral Ambush, Phantom's decoy) always faced the same way. Now they turn to where they are going.

## 6.0.0
- Two new branches, each with its own moves, models, animations and sounds: Spore (Verdant) and Trigger (Fire).
- Spore: infect them and let it spread. An infection grows through three stages, and whoever dies of it passes it on. Nine moves on three keys: Puffball, Bounce Cap, Root Network, Hijack, Sprout, Pop, Trap Cap, Bad Trip and Overgrown.
- Hijack makes an infected mob fight for you, creepers too: theirs is a blast that breaks no blocks and spares your friends. Pop bursts everyone infected at once. Two chains: Harvest (Sprout, then Pop) and Spore Rain (Bounce Cap, then Puffball in the air).
- Spore's Ultimate is Shroom Titan: a giant mushroom grows under you, and you ride it while it stomps.
- Trigger: anything you touch is a bomb, and only you know. Nine moves on three keys: Prime, Loose Change, Don't Touch, Air Bomb, Click, New Face, Seeker, Warm Spot and Catch. No block ever breaks.
- Hold the Prime key while looking at something in reach for Don't Touch, into the air for Air Bomb. New Face sets off the bomb and gives you the look of whoever it was on. Two chains: Exact Change (Loose Change, then Click) and Look Over Here (Warm Spot, then Seeker).
- Trigger's Ultimate is One More Time: for 10 seconds, dying or a second press takes you and the enemies near you back to where you stood. Everyone who hit you in that time explodes.
- Fixed: using Nothing But Light twice in a row let you keep flying.
- Everyone has to update for this version. NeoForge only.

## 5.100.0
- New Thunder branch: Flash. Throw marked knives, and you are wherever one of them is. Up to three knives at once; the bright mark on your screen is where you go next.
- Nine moves on three keys: Marked Knife, Tag, Fan, Flash, Switch, Circuit, Divert, Recall and Live Wire. Tag marks who you look at (friends first), Switch trades places with them. Bosses can't be moved.
- Divert sends the next hit on you to one of your knives. Two chains: Full Circle (Fan, then Circuit) and Bait (Switch, then Recall).
- A knife you don't use for five minutes fades. The Summon key makes all of them fade within 20 seconds.
- Its Ultimate is Everywhere at Once: for 10 seconds a golden afterimage of you stands at every knife. They hit when you hit and throw when you throw.
- Everyone has to update for this version. NeoForge only.

## 5.99.0
- New aura: Sand, and you can roll it. Slip through hits as sand, dive under the ground, blind them, sink them, bury them. Nine moves on three keys: Sand Slip, Burrow, Dust Devil, Sand Blast, Quicksand, Glass Spear, Sand Wall, Tomb and Dune Wave.
- Quicksand never holds you fast: struggle and you sink, walk calmly and you get out. A Tomb holds one enemy but protects them too, until a Glass Spear breaks it (chain: Shatterglass). Quicksand, then Dune Wave is Landslide.
- Its Ultimate is Sandstorm: a storm that goes where you go and hides you. Two branches: Dune (control) and Glass (damage). Its quests are in Aura Mastery and Aura Trials II.
- New Light branch: Incandescent. A white flame for close combat. Every cast makes you hotter, and the hotter you are, the harder you hit. When the bar on the left is full, every cast costs you a heart. It heals nobody.
- Nine moves on three keys: Kindle, Sear, Long Blade, Call Fire, Hand Over, Comet, Streak, Glare and Lodestar. Two chains: Forged (Call Fire, then Kindle) and Shooting Star (Streak, then Long Blade).
- Its Ultimate is Nothing But Light: for 8 seconds you are light itself. You float, arrows burn up before they reach you, and it eats your health.
- Fixed: opening the Balance Editor could crash the server.
- Everyone has to update for this version. NeoForge only.

## 5.98.0
- Something new is hiding in here. No roll will ever give it to you, and we are not saying what it is.
- Everyone has to update for this version. NeoForge only.

## 5.97.0
- New Frost branch: Skater. Ice skates on your feet, ice under them wherever you go, even on water. The faster you skate, the harder you hit. A new bar under your crosshair shows your speed.
- Get faster: skate downhill, duck, or jump again right as you land while looking where you fly. The marks on the speed bar meet at the right moment. At high speed your jumps become spins.
- Nine moves on three keys: Glide, Hard Stop, Ramp, Skate Slash, Spin, Ice Lance, Slick, Trail Burst and Ice Wall.
- Two chains: Drop In (Ramp, then Skate Slash in the air: slam down on everyone below) and Clean Sweep (Slick, then Skate Slash: enemies on the ice take 40% more). All of it with its own sounds.
- Its Ultimate is Avalanche: ride a wall of snow that carries your enemies along and buries them. Mash your movement keys to dig yourself out.
- Everyone has to update for this version. NeoForge only.
- In the works: Flash (new Thunder branch), Spore (new Verdant branch) and Gravity (new aura). WIP, not playable yet.

## 5.96.0
- Ironbound: take a shard into your hand. Sneak and scroll to choose one of the shards round you, let go of sneak to take it. It hits like a weak blade and soon breaks; right-click throws it. Your inventory needs a free slot.
- Switch to another slot and the shard circles you again. Everyone has to update for this version.

## 5.95.0
- Ironbound: shards wear out. After 3 throws a shard shatters where it lands; new ones grow back from the ground. They rust as they wear.
- Your shards now show on screen, one small blade each: the fuller the blade, the less worn it is. Choose where they sit and how they line up in /aurahud.
- New: Shard Burst. Hold Shard Volley and let go while looking down: your shards fly out all round you, and one always goes for the nearest enemy.

## 5.94.5
- Ironbound: press jump while Metal Cable or Slingshot pulls you, or right after, to leap off the chain with a boost upwards. Good for climbing.

## 5.94.4
- Ironbound: when Metal Cable pulls you to a wall just below its edge, you get a boost that lifts you up onto it. Slingshot flings you over it.

## 5.94.3
- Ironbound: press the Metal Cable key again during the pull, with no block in reach under your crosshair, to let go. You keep your speed.
- While an admin has switched cooldowns off, Metal Cable, Slingshot and Shackle have no length limit, and firing at another block during the pull takes you there right away.

## 5.94.2
- Ironbound: a tap on Shard Volley now throws one shard, as fast as you can tap. Holding the key still throws them all as the Iron Lance. Calling the shards back now starts the 8 second cooldown.

## 5.94.1
- Fixed: sneak casts did nothing if you sneak with Alt or Ctrl and another mod uses that combo, like Alt + X in Sophisticated Backpacks. Calling Ironbound's shards back was one of them.

## 5.94.0
- Announcement: the Mage aura is now called Arcane. Only the name changed: your mastery, mana, branch and staff are all still there, and Black Mage and Blood Mage keep their names.
- New Earth branch: Ironbound. Metal shards from the ground orbit you as armor. Line them up into a chain that pulls you or ties an enemy to a block, fire them and call them back, or trap someone in an iron grip. Its Ultimate is Thousand Blades.
- Wave Survival: Menders are slower, a hit stops their healing for a moment, and only a few can appear in one wave.
- Admins: /aura waves start \<wave> starts Wave Survival at any wave. Nothing is earned in such a run.
- NeoForge only: Fabric support is paused for now. The last Fabric version is 5.93.0.
- Everyone needs to update for this version.

## 5.93.0
- Seven new ring maps for duels and matches: Overgrowth, Frozen Lake, Updraft, Low Tide, Clockwork, Eruption and Blackout. The ring is bigger, and a duel's vote offers three random maps.
- New style meter: a rank word in the top right corner climbs while you fight, from Spark up to Aurakill, which you have to earn and which burns in the color of your aura. Move it or turn it off with /aurahud.
- All cards are pixel art now, and the roll is smooth from start to end: your cards become the deck.
- The HUD reacts better: a big moment when your Ultimate is ready, a flash when a spell goes off, chains link the two slots, and Aura gains count up.

## 5.91.2
- Fixed: on cards with a long description (like Blood Mage) the shadow of the icon covered the name.
- Aura Points has its own icon in the mod list now.

## 5.91.1
- The aura cards only show auras you have had. If you have none yet, /aura switch, /aura roll and the Aura Book open the deck right away.

## 5.91.0
- Rolling an aura is now a card trick. The deck is shuffled face down, you scroll through it and hold the button to pull a card out. It cracks, flips into bright light and shows your new aura. Then the other cards turn over too. Looking at the deck is free, you only pay when you pull a card.
- The aura and branch cards take up much less of the screen: one card in front, scroll to turn to the next. Every card has its own moving picture: flames, waves, lightning, a beating heart.
- Rolling a new aura is now its own button below the cards. It is greyed out once you have had every aura; before, it just disappeared.
- New sounds for the cards. Everyone needs to update for this version.

## 5.90.0
- Idle animations reworked: all of them move more naturally, hips first, then arms, head last. Water Flow, Fire Juggle, Wind Lean, Shadow Puppet, Thunder Overcharge and Waiting were redone from scratch.
- New idles for Earth, Light, Blood and Mage, three each: stack pebbles, polish your halo, crush a blood crystal, nod off on your staff. Every Mage branch has one of its own too.
- Holding a sword or tool? You may rest it on your shoulder or check the blade.
- Stand still face to face with a friend and you may play rock, paper, scissors or bump fists.
- Fireball, Quake and Chidori have smoother cast animations. Their timing has not changed.

## 5.89.1
- Blood Boil (Blood Mage) now punishes moving: if the target moves more than 4 blocks, falling included, it bursts at once for full damage. If they hold still, there is no burst and they only take half.

## 5.89.0
- New Mage branch: the Blood Mage. Your bolt costs health instead of mana, and when your mana runs out the other spells take the rest from your health. The less health you have, the harder you hit.
- Blood Ward: red crystals circle the Mage. Whoever hits them meanwhile does no damage and heals them, so watch out for the crystals.
- New arena mode for 1-8 players: Hold the Crystal. Mobs come through all four gates to break the crystal, stronger every wave, without end. Every 5 waves you hold are worth 20 Aura, paid when you lose or leave.
- When a Mage's spell sticks to you, its name and the time left show under your crosshair. Turn it off with "Spells on you" in the settings.
- Auras and branches are now picked from cards. After a Wave Survival boss they come first, before blessings and votes. Switching has a small, clean effect in your aura's colours. Everyone needs to update for this version.

## 5.88.1
- Fixed: the twist card in Wave Survival was empty when many mods are installed. The same fix covers the mod's other HUD panels.
- The blessing cards and the Wild Magic spinner now sit in front of the chat, and the weekly recap waits until you have picked.

## 5.88.0
- Wave Survival overhaul, for solo players and groups. Beat a boss and you pick a Blessing: a bonus for the rest of the run, such as Echo (free extra casts), Vampire, Glass Cannon or Second Wind.
- Wild Magic blessing: a spinner gives each of your abilities a random cooldown from 20% to 150%. Don't like it? Reroll.
- Real boss fights: the Ravager (wave 5), the Evoker (10), both together (15) and the Reaper (20). Every attack is marked on the floor before it lands. Later rounds bring extra attacks.
- Special waves (Thunderstorm, Bounty, Hot Floor, Blackout, Elemental Tide) and mid-wave events (Supply Drop, Cursed Chest, Aura Well).
- New mobs with their own tricks: Shieldbearer, Bomber, Mender, Hunter and Splitter.
- Lost a wave? Buy it back with Aura, the price is split between everyone who chips in. Every 10 waves is a checkpoint you can start from next time. Everyone needs to update for this version.

## 5.87.0
- Mage abilities now earn Mastery XP.
- Lots of new quests: Mage Mastery and a new "Aura Trials II" chapter for Frost, Verdant, Thunder, Earth, Light, Blood and Mage.

## 5.86.0
- New for datapack makers: the Collision Platform (aurapoints:platform), a solid flat box you can stand on, with seats, Motion, rotation and scaling - give mounts and models a floor. It can be made invisible with the Invisibility effect. Set it up with /aura platform or NBT; details in the docs (Collision platform).
- Everyone needs to update for this version (new entity).

## 5.85.2
- The HUD editor (/aurahud) got a cleaner look: one compact menu in the middle that stays off your HUD; Tab folds it away, and it hides while you drag.
- The settings screen no longer lists the staff light and crosshair colours as hex codes: a button opens the colour picker instead.

## 5.85.1
- Crosshair: now takes its colour on any mob or player in range, whatever your abilities do. Pick a style (dot, small cross, cross with gap, circle, corners) and set what it reacts to in /crosshair > Filters: range, ignore players, ignore friendly mobs, and a list of mobs to ignore (type a name or add the mob you just looked at).
- Charged-cast previews also work for abilities you swapped onto a key with a loadout.

## 5.85.0
- Aim help: the crosshair turns red on an enemy a ready ability would lock onto (Vine Hook, Blood Tether, Thunderbolt...), and while you hold a charged cast a ring on the ground shows where it lands and how big it is. Pick the crosshair's colour and strength in /crosshair; both can be turned off.
- Earth, Light, Blood and Mage get their own "ability ready" sounds, as loud as the other auras' (Light's was nearly silent).
- Duels: a [Rematch] button after every duel (same rounds, wager and map) with a running series score, and spectators see both fighters' health and cooldowns at the top of the screen. Clients must update.
- Time Skip: caught in someone's Time Skip, a teal rim tells you and the view no longer zooms in so hard; two Time Skippers in each other's range move normally; players slowed by time fall slowly too (half gravity, same jump height).

## 5.84.6
- Summoner: your minions come with you whenever you teleport (a match or Wave Survival start, /tp, a pearl), and one that gets stuck far behind you catches up after two seconds.

## 5.84.5
- Summoner: Pounce and your minions leave the arena's NPCs alone.

## 5.84.4
- Summoner: minions in the arena only go for your opponent mid-fight, never people watching from the stands.
- Summoner: the Attack order is gone. Follow now keeps them close and they fight only mobs right next to you, or whatever you mark with Pounce.

## 5.84.3
- Summoner: the minion picker now shows the real models, each centred on its own rounded tile: the one you pick spins big in the middle, the others wait smaller and see-through beside it. The army badge follows the Clean or Legacy HUD style.

## 5.84.2
- Summoner: sneak and right-click one of your minions with an empty hand to send it away.

## 5.84.1
- The Mage branch menu shows all branches again: Summoner and Default were cut off. The Balance Tome's branch page is centred too.

## 5.84.0
- New Mage branch: Summoner. Raise an army of risen zombies, skeletons, spiders and a Brute, order them with the Summon key, and sacrifice them in the Soul Ritual for a Soul Giant. Clients must update.
- Mobs your Soul Bolt kills rise and fight for you for 5 minutes.

## 5.83.5
- The Keep slot's gems now sit on the middle of the icon's top, left and right sides, clear of the key hint.

## 5.83.4
- Elementalist: the Keep slot's kept pages now show as three small gems (hollow while free) instead of a dark bar.

## 5.83.3
- First person with Punchy: the tome now also sits right with shaders on and in your offhand (5.83.2 only caught it without shaders).

## 5.83.2
- The Elementalist roll toast is smaller (just "Vine Hook (VERDANT)", Clean HUD look); fixed its icon blowing up across the screen on a quick reroll (the Aura gain toast too).
- First person with Punchy: the tome now sits above your hotbar facing you, and a cast no longer shows two books.

## 5.83.1
- The Elementalist roll reel now uses the Clean HUD look.
- First person: the tome sits higher, above your hotbar, and while you cast it stays clear of the HUD and the crosshair.

## 5.83.0
- Elementalist rolls now spin: a reel of spell names slows down and lands as the tome slams, then a toast shows the spell and its element. Bigger glyph spiral and slam, strong rolls land harder.
- First person: the tome sits a bit bigger and higher, turned towards you, and stays in your hand while you cast instead of circling through your view.

## 5.82.4
- Time Skip confuses mobs: half their hits miss you and their arrows fly off target. Players are never confused.

## 5.82.3
- Time Skip: a slowed creeper's fuse burns slowly too.
- Balance Tome: all five Mage branches show (Warden, Black Mage and Elementalist were missing).

## 5.82.2
- Time Skip: mobs now at 10% speed. Slowed mobs are in real slow motion: jumps, spider leaps, knockback and falling are slow too, not only walking.

## 5.82.1
- Chronomancer Time Skip buffed: mobs (and their shots) now crawl at 5% speed instead of 15%. Players in it stay as slow as before.

## 5.82.0
- New Mage branch: Elementalist. Your tome rolls a random element spell - turn pages, keep the good ones, conjure them, Wild Roll as the Ultimate.
- The Elementalist's tome circles you and swoops into your hand on a roll; or hold it and read it (option "Hold the tome"). Idle breathing now really shows.

## 5.81.2
- Aura Book and Balance Tome show the normal item icons again when "reworked icons" is off (they all showed a purple heart since 5.81.0).

## 5.81.1
- Black Mage has its own sounds now (hollow, cursed glass) and clearer icons for all five spells. Everyone must update the mod.
- Cheat Death needs 30 seconds before you can arm it again (was 5). Hex Bolt only fills Corruption when it hits, and Mana Void no longer strikes during the Forbidden Rite.

## 5.81.0
- New Mage branch: Black Mage (Mastery V), forbidden magic where every spell breaks a rule. Hex Bolt stops healing (hold: Drain Life), No-clip phases you through a wall (hold: fly as a ghost), Cheat Death makes a killing blow miss (hold: swap places with your target), Theft steals an enemy's spell (or a mob's attack) for you to cast once, and the Forbidden Rite ultimate trades half your health for free spells. Every spell fills your Corruption: when it is full, a random curse strikes you. Your staff becomes the Hex Staff, its gem hovering and tumbling.
- The Chronomancer's hourglass now tips over smoothly on each cast, and its sand runs down afterwards. Everyone must update the mod.

## 5.80.3
- Wave Survival: after a boss wave you can now swap your aura branch in the break too (chat buttons, or /aura branch). It costs Aura like outside the arena.

## 5.80.2
- Safer saves: one damaged player entry no longer wipes everyone's aura progress, and an item set aside during a wave vote (or a kept Mjölnir) can no longer be lost or doubled by a crash right after logging out.
- Fixes: rolling is blocked during duels, matches and Wave Survival; new players aren't shown the changelog on every join; the Rift boss keeps its full toughness in big parties; cooldown numbers always use a dot.

## 5.80.1
- Chronomancer: arrows and fireballs frozen by the Stopped Clock can no longer hit anyone, and shots fired into a stopped clock freeze too.
- Slowed shots now keep their real speed when blocked by a shield or punched back, and fireballs no longer fall after a chunk reload.

## 5.80.0
- The Mage can now be rolled: /aura roll and rerolls can land on it. Servers that had it switched off get it turned on once by this update (admins can switch it off again).
- Time Skip: you now move at your normal speed, and enemies and their arrows crawl much slower (15% speed).
- The Warden's Drag now hooks your target and rolls it in smoothly. Hold the whip key while someone is hooked to roll them in, and you can only hold one entity at a time.
- With cooldowns off (command or arena), time limits are off too: Time Skip and charged abilities can be held for as long as you like.

## 5.79.4
- The Warden's whip now sits properly in your hand in third person: the grip in your fist at the same angle as the staffs, the coil hanging just in front of your hand, the same in either hand.

## 5.79.3
- The Warden now shows in the Aura Book's Mage branches page, together with the Default button to go back to the Mage's own spells (the page only had room for two).
- The Aura Book's Settings page now only shows what your aura uses (Chronomancer: afterimages, Time Skip screen and muffle; Mage: staff light; Shadow: self-hide and Night Vision; and so on), and you can switch those client options right there.

## 5.79.2
- New client option "Own afterimages in first person": see your own Time Skip trail in first person too. Images close to your camera or in the middle of your view are left out, so they never block what you see.
- With cooldowns off (the command or the arena), Time Skip has no wear: no strain, no strain damage and no slow after it.

## 5.79.1
- Chronomancer: Rewind now plays your exact movement back smoothly (camera and all), Stopped Clock has a short windup with a pose before time stops, the Time Skip afterimage trail is twice as long, and the staff's hourglass turns over with every cast.
- Time Skip strain hurts sooner and harder: from 80% strain on, 2 hearts a second.

## 5.79.0
- New Mage branch: Warden (Mastery V), the team's tank. Your staff becomes a Rune Whip: tap to shackle and taunt a mob, hold to hook it and drag it to you. Rune Wall (hold: Slateskin, no damage taken but very slow), Rune Boulder that dazes (hold: slam it down), War Cry to pull mobs off your friends, and the Aegis ultimate that takes your team's damage and releases it.
- Blocked damage gives you mana back. Everyone must update the mod.

## 5.78.0
- New Mage branch: Chronomancer (Mastery V). Chrono Bolt slows (hold: Stasis), Time Skip speeds you up and slows enemies around you at a price (double spell costs, a slow after, and strain that can kill), Delay holds hits back (hold: Rewind runs you back along your path), Tempo Field slows an area (hold: a Haste Field for friends), and Stopped Clock freezes enemies and lands every stored hit at once.
- The Chronomancer has its own brass staff with a floating hourglass and its own clockwork sounds, plus options for the Time Skip screen, afterimages and muffled sound. Everyone must update the mod.

## 5.77.1
- The movement key scoreboards are now called aura_key_w, a, s, d, space, shift and ctrl.

## 5.77.0
- Datapacks can now read which movement keys you hold: the scoreboards aura_key_forward, back, left, right, jump, sneak and sprint are 1 while held. Update your game for this.

## 5.76.1
- The ready ability slots of Fire, Frost, Thunder, Water, Shadow, Blood, Verdant, Earth, Light and Wind now have random drifting motes instead of a repeating loop.

## 5.76.0
- Team play: party frames on the left show your allies' health and a dot when their Ultimate is ready, and a slot lights up when it can set off an ally's combo zone near you.
- An ability pressed just before its cooldown ends now fires the moment it's ready; duels open with a clash banner and end on a stats card; a weekly recap card greets you each Monday; effects step down by themselves when FPS drops (each one has an option).

## 5.75.0
- Rift trials: a small panel under the boss bar shows your strikes, the Rings timer, the stages and your role (Seer, Walker, the bells you hear); the skill check bar matches it.
- Standing still, players breathe with their aura (stronger with Mastery), and all ability icons are redrawn in a cleaner vanilla style.

## 5.74.17
- Clean HUD: the ability rings and the crosshair pips are now evenly round on every side.

## 5.74.16
- Mage: casting Arcane Barrier while walking or jumping no longer freezes your legs.

## 5.74.15
- Mage: Arcane Barrier's spell book no longer floats off to one side after you walked: you square up to where you look as you cast, and the book sits on your palms.

## 5.74.14
- Mage: Arcane Barrier's spell book now really opens on your palms, turns a page and claps shut between your hands. On the Clean HUD, Mage runes drift round your ready slots at random and a ready Ultimate's gold ring splashes now and then.
- Fixes: the admin commands /aura set, /aura mana and /aura touched need op again (anyone could use them); the staff's light no longer leaves stray light blocks behind; a Totem of Undying save no longer counts as a kill; a Mjölnir waiting for your respawn survives a server restart; small death recap and kill flourish fixes.

## 5.74.13
- Fixed the /stafflight picker looking blurry with background-blur mods (Blur+): the colour square, hue bar and title are sharp now.

## 5.74.12
- /stafflight is a real colour picker now: drag in the colour square and the hue bar, type a hex code, use the eyedropper on the world, or click one of your last five colours.

## 5.74.11
- `/aura mana` now tells you how much mana the player can carry after the change.

## 5.74.10
- Admin commands: `/aura set \<players> \<amount>` sets someone's Aura balance, and `/aura mana give|set \<players> level|xp \<amount>` changes a Mage's mana level or XP.

## 5.74.9
- New /stafflight menu: pick any colour for your staff's light (Apprentice and Healer each), its brightness with shaders, and its level without shaders. Your shader pack has to support the colours (Photon-style packs snap to their nearest one).

## 5.74.8
- The staff's shader light has a colour setting for each staff (Apprentice: blue, Healer: lime by default) with white, gold, orange, green, violet and more. Your shader pack has to support it (made for Photon).

## 5.74.7
- The staff's shader light is no longer blown out white next to your face: it is medium now, with a new option "Shader staff light strength" (1 strong, 2 medium, 3 weak).

## 5.74.6
- Fixed the staff's shader light hook (it was blocked by Iris' read-only item list): with Photon the staff should now light smoothly without flashing.

## 5.74.5
- Less staff flashing: when the staff's light block moves, the old one now stays a moment so the light never drops out in between. The shader warning also says whether the shader hook worked.

## 5.74.4
- The staff now lights up with shader packs like Photon: Aura Points adds it to the pack's light list, so the light is smooth with no flashing. With shaders on you get a one-time chat warning, and the option "Shader staff light" turns it off again.

## 5.74.3
- Fixed the staff giving no light on some shader packs (Photon): it uses the normal light again. New option "Shader hand light (experimental)" for packs that support the smooth version.

## 5.74.2
- The "Aura Points was updated" line now shows up once you start moving after joining, instead of getting lost in the join messages.

## 5.74.1
- Mjölnir no longer jumps back into your inventory when you die: it stands up in the ground a few blocks from where you fell, clear of your grave. Wave Survival's "No cooldowns" twist now makes Mage spells free too.
- The staff's light follows you smoothly with shader packs (they light it from your hand now, no more flashing as you walk); without shaders it moves less often. Tickets can answer "when did it happen?" with "doesn't matter".

## 5.74.0
- Big kills feel big: a player kill, a kill chain (3 mob kills in 6 s) or a wave's last mob narrows the view, greys the screen edges and rings the big kill bell (option Kill flourish).
- A card on the death screen shows what hit you in your last ten seconds, and a thin line under your ability slots shows your Mastery progress: on a level-up the slots flash and a chord plays.

## 5.73.0
- Hits feel heavier: the camera kicks by the damage, big hits pause for a moment, your hand recoils on casts and ground hits throw up dust (option Impact feel). Damage numbers really show now (they were drawn facing away since 5.61), grow with the hit, crits are orange and kills burst.
- Others now see a ring on the ground when someone winds up a charged cast or an Ultimate, and the Training Hall readout shows each hit's size, its hit-stop and the chain window.

## 5.72.7
- Frost: the Ice Shell's layers are now a frost ring round its icon on the HUD, one arc per layer: it shortens as the layer cracks and fills back in as it grows.

## 5.72.6
- Aura Points is now licensed under GPL-3.0-or-later (was LGPL).
- Healer fixes: a frozen or stunned Healer can no longer keep charging Purify and break free with it; tapping the Ultimate key no longer throws away a Purify charge; Spirit Tether no longer passes /kill and void damage on; Sanctum ends when you leave the Healer branch.

## 5.72.5
- Mage spells now come out of the staff: you thrust the staff at your target and bolts, Mending Bolts and tethers leave its crystal, where the charge sparks build too.

## 5.72.4
- Mages can go back to their default spells after picking a branch: the Default icon on the Aura Book's branch page, or /aura branch default. It costs the same as switching branches.

## 5.72.3
- Mage staffs are held further up the shaft, so they no longer stick far out of your hand.

## 5.72.2
- New look for the Mage's staff: a blue staff with a floating faceted crystal between two curved horns.
- Every Mage branch now gets its own staff: Healers carry a birch staff with a green gem in a gold setting. Your staff changes by itself when you pick a branch.

## 5.72.1
- Holding Purify now draws a green-gold ritual circle around you that grows with the charge, like the Arcane Ray's.

## 5.72.0
- New Mage branch: Healer (Mastery V). Mending Bolt, Purify, Spirit Tether and Bloom Orb heal, cleanse and link your friends, Sanctum raises a healing dome, and Overflow turns extra healing into absorption.
- In arena PvP (duels, Free-for-All, King of the Hill, the Spar Pit) parties and teams no longer count: everyone is an opponent. Null Orb now weakens a player's ability damage instead of silencing their aura. Everyone must update the mod.

## 5.71.2
- The Aura Book and the Balance Tome show vanilla items as icons again. The drawn icons (lighter now, in vanilla style) and the abilities' own icons are a client option: Effects & animations > Reworked menu icons.

## 5.71.1
- Mjölnir Unleash flies straight from enemy to enemy instead of curving round them. /aura cooldowns off now also frees Unleash, the Summon and the Mjölnir flight.

## 5.71.0
- Mjölnir answers its call: on Thunder, the Summon key calls your hammer to your hand from anywhere - it tears loose and flies in through walls, comes in from the horizon when it's far, or drops out of a lightning bolt from another dimension. Drop it to set it down head-first in the ground: only you can lift it again. You keep it when you die, and an old copy of it crumbles.
- Sneak + Summon (or the new Mjölnir Unleash key) lets it go: it hunts every enemy in sight once, then comes home.

## 5.70.0
- Aura Book: your aura's page shows each ability's own icon, its real cooldown at your Mastery and branch (your branch's changes in its colour), Mage mana costs, your Ultimate with how to awaken it, and your aura's weapon. New pages: Rifts & Trials, The World (shrines, storms, relics) and Team combos.
- "What's new" can show only what changed for your aura; Settings has a "HUD & client options" button; the tutorial covers branches, the Ultimate and rifts; Earn Aura lists rifts and stunts.

## 5.69.0
- Balance Tome rework (admins): a clear index with its own icon for every aura and system, Local Storms finally shows up, every ability shows its own icon with its sneak/charged cast values inside it, a search for any value, and a read-only chain table. Fixed the "(off)" marker on ~35 abilities.
- Tailwind and Gust values moved to aurapoints-wind.json (your values move along by themselves).

## 5.68.0
- Client settings are sorted into six sections (HUD, Mana & bars, Combat feedback, Effects & animations, Sound, Accessibility), your old settings move along. New options: fade the panel when idle, damage number size and time, kill bell volume, flash strength, arm tremble on charge.
- /aurahud: one-click presets (Minimal, Default, Cinematic, Accessibility), a live preview of your real HUD with made-up cooldowns, the mana bar can be dragged and sized, and an "All settings" button. The charge ring has no more holes, and a full Fire Bending flame tells you which key does the Inferno Slam.

## 5.67.1
- The marks round the crosshair (cooldown arcs, charge ring, bubble mark) hide while you zoom (Zoomify, OK Zoomer, the spyglass) or when another mod hides the crosshair.

## 5.67.0
- Mage: the Arcane Orb no longer freezes when fully charged - it swells, spins faster, beats, crackles and hums with a rune ring round it. Arcane Ray, the orb's throw and Last Prism have their own moves now.
- More moves: Flame Cloak, Diver's Bubble, Frost Path, Mending Beam, Vanish Step, Elytra Dash and Lift, Blue Bell. A fully charged Ice Spike and any held charged cast keep pulsing. Clean HUD: the crosshair marks are thin arcs now.

## 5.66.0
- New Clean HUD (now the default): floating ability icons that pop when ready, a living mana bar (number only, cost preview while you hold a spell key), a gold glow on the ability that chains next, a charge ring round the crosshair, a hit streak counter and a small buff ribbon. The old look is still there: client config > HUD > HUD style > LEGACY.
- New client option "Ready chime per slot": each slot rings at its own pitch.

## 5.65.0
- Fixes: branch cooldowns now apply to Thunderbolt and to sneak/charged casts (Surge and Conductor Thunderbolt follow their branch), Eclipse keeps a running Vanish, Vanish Step works in Deep Vanish, Rift Anchor's mark no longer counts as a cast.
- Rift trial fixes: the Prism Chamber waits while nobody is inside, Dig pit mobs respect the mob cap, a full inventory no longer drops your chestplate in Skyward Rings, the Choir ghost keeps its note, statue candles relight.

## 5.64.0
- Mage: bolts fly from the staff's crystal, Arcane Barrier pops a spell book open in your hands and snaps it shut, the Last Prism hits everything its beams sweep over, and Arcane Ray always strikes the ground (even aimed at the sky) as a tall round beam from the clouds.
- New client option: split the ability panel, half left and half right of the hotbar.

## 5.63.1
- Mage: Arcane Bolt no longer takes a slot on the ability panel (it's the staff's right-click now), so the panel fits next to the hotbar again.

## 5.63.0
- Mage: new Ability 1 Arcane Ray (a beam from the sky; hold for a ritual circle and a bigger strike), Arcane Bolt is now the staff's right-click, the wand is a tall Apprentice Staff, the Arcane Orb a real glowing ball, and the mana bar shows your exact mana at the left edge (client config: left, right, hotbar or off). Cooldowns off = infinite mana.
- Balance: Fire hits harder (Fireball 6, Heat Wave 4, Fire Bending 13), Vine Hook 3; Surge's Thunderbolt cooldown 18 s, Tectonic Boulder 9 and Pillar 5.

## 5.62.0
- New aura: Mage (not rollable yet). No cooldowns: spells spend mana. Arcane Bolt, Arcane Barrier, Arcane Orb with the Apprentice Staff, Last Prism as its Ultimate. Sneak to focus, train your mana level, collect mana wisps from mobs.
- Everyone must update the mod.

## 5.61.2
- Shadow Serpent datapacks: the collision score now only reacts to blocks; hitting entities has its own score (pluxshadowserpententitycollision).
- Small Reaper animation polish.

## 5.61.1
- The Reaper moves smoothly now: no more twisting arms, and its overhead slam winds the scythe far back over its head and hammers it down hard (same timing as before).

## 5.61.0
- Floating damage numbers over everything you hit: gold on monsters and animals, red on players, bigger on a kill (toggle: Damage numbers). Every ability now hits monsters and champions 25% harder; entities in the new #aurapoints:boss tag are left out. Everyone must update the mod.

## 5.60.0
- Kills now ring a soft glass bell, and a ring with little glints spreads from your crosshair in your aura's colour. Land a streak of hits and the kill rings a bigger bell with two rings; the hit marks grow with the streak. Everyone must update the mod.

## 5.59.0
- Verdant gets three farming perks: Green Thumb (a 25% chance of a second harvest from fully grown crops), Well Fed (plant foods fill you up 50% more) and Thornless (berry bushes and cacti hurt half as much, and not at all from Mastery V). Everyone must update the mod.

## 5.58.0
- Trial portals reworked: one opaque rippling plane per aura that also looks right under shader packs (checked in Photon, Bliss, Complementary Reimagined and Unbound), and the Hall of Echoes' way out too.
- The Shadow veil no longer has half-transparent pixels or full-bright glow, so shader packs show it properly.

## 5.57.1
- The Reaper looks the part: no more eyes, a slowly turning crown of violet spikes, shoulder horns, a glowing blade edge, and a faint aura of motes and mist around it.
- Its moves flow better: it breathes and hovers while ready, coils before a slam and settles after it. A slam ordered at summon first rises out of the ground (datapacks: Playing stays "slam", PlayingTicks run 14 higher, impact at 31).

## 5.57.0
- Tickets now ask "when did it happen?" after you write them (type it, like "5 min ago" or "19:15", or click a button). It lets us find the problem in the server log.

## 5.56.2
- Hall of Echoes with others: the Seer comes down from the perch when the sight passes to someone else and when the hall is solved.

## 5.56.1
- Rift fixes: Hardcore runs can't get stuck on a fallen player any more, knockouts no longer duplicate Keystones, Trial Wings can't give your chestplate twice, and the gate's relic shows in its curtain.
- The Blood Warden's drain has a blue tell; in the Hall of Bells whoever comes in during the song hears it too (it starts over).

## 5.56.0
- New for datapacks: the Reaper (aurapoints:reaper), a hooded scythe figure with a rising slash and a ground slam, sized by the scale attribute. Update your game: this adds a new entity.

## 5.55.0
- Relic Warden: a new entrance, bigger and tougher, and its phases no longer stop the fight. Instead of shulkers it loses four shards, each broken its own way.
- Reliquary trials: the Dig's pylons are rung and light up the tiles that answer, the Prism is harder again, Glyph rules never contradict, every trial has its own gate to rebuild (with scaffolding), and Shadow gates have a new portal. Clients must update.

## 5.54.0
- Titles keep the same size on your screen whatever your GUI scale, with a new client option titleSize; titles, subtitles and the action bar never run off the screen any more.
- Twelve ability icons redrawn so they show what the ability does (Boulder Toss, Fireball, Hemorrhage, Blood Tether, Blood Moon, Tidal Ascension, Permafrost, Quake, Eclipse, Null Orb and more). Clients must update.

## 5.53.0
- Rift music: the last two minutes of a run play hurry music that speeds up as time runs out, and a won run ends on a short sting (client option riftMusic, Music slider).
- Sounds: hundreds of mod sounds now follow the Aura Points volume slider, a few got their own new sounds (ready chime, impacts, crystal chime), and stacks that were too loud were turned down. Clients must update.

## 5.52.0
- Reliquary portals: take a compass off the pedestal's lodestone to find the Keystones, rebuild the arch from the stones in the hall by the model on the table, then rub the Keystones alight (hold right-click, let go in the green). The portal opens with a real scene.
- Prism Chamber: much easier, and every layout is proven solvable. Signs say which receiver is next, what it needs and why one is overloading. The beam no longer burns, your body just stops it.
- Choir of Bells: a sung bell lights its whole tower in its colour, throws a beam into the sky and is named on screen; the song is slower.
- Hall of Echoes: a veil holds each stage until you were shown its path, steps on tile edges count, and the great gate at the end is the way out.
- Skyward Rings: a far bigger sky, bigger rings, a rocket for every ring (two for a bonus star), and ring types you can tell apart.
- Weeping Statues and Resonance Dig: lifting a sigil and pulling out the shard are hold-and-release checks now. New sounds all over the trials. Clients must update.

## 5.51.0
- Relic Warden: four Aspects, one per wing colour, as its health falls (75 / 50 / 25%). The Chime: rings of sound roll across the crypt - jump them. The Garden: roots erupt under you and round it - keep moving. The Prism: the crypt's pillars charge beams at you - break the line behind a pillar. The Wrath: meteors fall. Each Aspect opens with a short scene (the Warden holds still and you take no damage meanwhile). Config RIFT_WARDEN_ASPECTS turns it off.

## 5.50.0
- Reliquary: the wing portals are broken ruins now. Hidden in decorated pots around the monument (each with a beam in its wing's colour) lie Keystones; set them in the repair pedestal beside a portal and its arch rises piece by piece, the last one opens the way to the puzzle. A lost Keystone comes back as a pot. Config RIFT_PORTAL_KEYSTONES (default 3, 0 = portals just work).
- Reliquary: the north-east bridge no longer ends in a railing wall - every bridge's doorway stays open.

## 5.49.9
- Hall of Echoes: the last row of every stage lights exactly one tile - it already leads onto the checkpoint, so no second "right" tile is free there.

## 5.49.8
- Hall of Echoes: no more mob pile-ups - a trial keeps at most 4 mistake mobs alive (config RIFT_TRIAL_MOB_CAP), they are cleared when the trial resets, stand still during the echo, and being knocked onto a tile by a mob no longer counts as a wrong step. The glowing path is now drawn in the wing's colour (it was white on white in Wind) and re-sent while it shows, so it appears the first time too.

## 5.49.7
- Reliquary: the portal rooms are no longer empty - a carpet runner in the wing's colour leads to the portal, pillars with braziers line both sides and the wing's banners hang on the walls.

## 5.49.6
- Reliquary: the doors scene after the vote has weight now: a rising bell theme, wind gushing out of the nave and down it, sparks in the aura's colour and a flash in the doorway as the last row opens. Config RIFT_CUTSCENE_DRAMA turns it off.

## 5.49.5
- Reliquary: no pillars on the vote plates any more, the paths to the north wings bend round the crossing's corner piers instead of running into them, and Wind/Light clouds no longer drift into the wing halls.

## 5.49.4
- Choir of Bells: everyone gets a Conductor's Baton. Right-click two bells to pick them, then sneak + right-click to ring both at once - chords are easy alone.
- Glyph Vault: no more signs with a rule that can never fire; the Seal over the door and each pillar's glyph name are written out clearly.

## 5.49.3
- Weeping Statues: at least 3 statues now (more with difficulty and players), and no one can stare for ever: dread builds while a statue is in your view, and when your eyes give the stone moves. Look away to calm down. Statue count and dread timings are in the config.

## 5.49.2
- Owners: /aura rift skip counts the trial you stand in as beaten and drops its shard at your feet.

## 5.49.1
- Choir of Bells: a chord now has two seconds between its two bells (was one), so you can ring it alone.

## 5.49.0
- Reliquary trials reworked: each wing is an antechamber with a portal into the trial's own big decorated arena, with a camera intro. New puzzles: Resonance Dig, Hall of Echoes, Choir of Bells, Glyph Vault, Prism Chamber and Weeping Statues - three strikes and the hazard mobs come, a third strike on Hardcore is a knockout. Wind, Light and Thunder rifts add the Skyward Rings elytra course. Clients must update.

## 5.48.0
- Every Reliquary now wears its element: Wind is a white-and-gold palace floating among clouds under a bright sky, Fire a black basalt forge under an ember sky, Frost an ice palace, Water a prismarine temple, Verdant an overgrown ruin, Thunder a copper storm citadel, Earth a sandstone canyon temple, Light a golden sanctum, Blood a nether keep - each with its own sky, fog and daylight. Clients must update.

## 5.47.1
- Rifts: falling off the Reliquary during the difficulty vote brings you back to the landing (it put you past the sealed doors). The bridges are wide and whole now, worn only at the edges, and the causeway has no gaps to jump.

## 5.47.0
- Rifts now lead into the Shattered Reliquary: a huge ruined cathedral-fortress floating in the void, with four trial wings across broken bridges and a crypt arena beneath. Vote on the difficulty (Easy to Hardcore - one life each) on the plates in the entry hall. Bigger, harder trials; each shard goes in the altar socket of its colour (a trail shows the way).
- Forging the relic breaks the floor: everyone falls into the crypt where the Relic Warden rises. Parrying is now about timing: yellow flash = one fully charged hit just before it lands; blue = dodge. Camera shots for the big moments. Clients must update.

## 5.46.0
- Relic Trials: Aura Rifts are now a real quest. Step through the gate into a realm of floating islands: four trials (rune sequences, lights puzzles, a buried shard you find with a Tuning Fork, a memory path over the void, carrying a heavy shard over a crumbling bridge) each free a Relic Shard. Mistakes call up the aura's mobs.
- Set the four shards on the altar to forge the relic - and the Relic Warden tears out to take it: five phases, combos, charges, barrages, a Core Beam to jump over, a shield of shard pylons and a last stand. Attacks that flash blue can be parried. Win and the relic is yours (always on your first clear). Clients must update.

## 5.45.2
- Wind's Dash has its own icon (it showed Shadow's purple one).
- Rifts now open as a real gate: a ring of floating stones around a swirling portal in the rift's colours, cracks in the ground and a beam into the sky you can see from afar. Step in and it pulls you through.

## 5.45.1
- The Summon key now only tells datapacks the key is pressed (scoreboard aura_key_summon); the datapack decides who may summon. Other players of the same aura can no longer call someone else's summon.

## 5.45.0
- Mjölnir: hold the Mjölnir Swing key while the thrown hammer flies to steer it where you look. It hits everyone on the way and flies on, for up to 10 s; let go and it comes back. Throw it out of a spin and you steer it from the start.

## 5.44.1
- The Shadow dragon no longer bumps into thin things (1-block walls, roofs, fences, pillars, trunks), leaves or water. Datapacks can add more pass-through blocks via the block tag aurapoints:dragon_passable.

## 5.44.0
- New key: Summon (in Controls, unbound by default). It calls your aura's summon; Shadow's is the Tyrant of Shadow dragon, once it has accepted you. Clients must update to get the key.

## 5.43.2
- Storm walls no longer draw over other mods (Distant Horizons, shaders) or look like a glass pane up close; new client option "Storm walls" to turn them off.

## 5.43.1
- Inside a storm your view is now framed in its element (frost, fire, rain, dust, darkness...), so you always know which one you're in.

## 5.43.0
- Storms got a full visual rework: each one now looks like its element (whiteout Blizzard, real rain and lightning in a Thunderhead, embers in a Heat Haze, darkness in Umbra, a heartbeat under the Crimson Moon...), and from outside you see a towering wall of it.
- Shadow's Dark branch keeps Phantom Step: sneak while falling to land without fall damage and vanish for a moment.

## 5.42.1
- Wave Survival: the host can pause a run with /aura match pause (mobs, shots and players freeze until it's run again). Leaving as the last one standing no longer saves the run as a record.
- Shadow: while you're invisible, mobs can't see or target you at all, even right after you hit them. Removing a shrine now gives back the ground it was built on.

## 5.42.0
- Territory shrines: ruined shrines wait out in the wild (/aura shrine finds the nearest). Bring stone bricks and gold to rebuild one, then attune it to your team and aura: your team hits harder near it and regenerates while it's well powered. Keep it powered with Aura; rivals can drain it and take it over.

## 5.41.0
- Aura Rifts: now and then a rift tears open near a player (/aura rift shows where). Walk in with up to 3 friends: four rooms of one aura's touched mobs, then its champion. Pays Aura, mastery XP and a relic of that aura (always on your first clear), plus the titles Riftwalker and Rift Breaker.

## 5.40.0
- Elemental relics: ten relics, one per aura, found in dungeon and temple chests or bought with Aura (/aura relic, Aura Book). Wear another aura's relic in an accessory slot for a small echo of its passives (two count at once).
- Loadouts can remember a relic set (/aura loadout relics) and put it on when you switch.

## 5.39.0
- Local storms: now and then a Thunderhead, Blizzard, Downpour, Heat Haze, Gale, Spore Bloom, Tremor, Aurora, Umbra or Crimson Moon drifts across the world. Inside one, its aura deals +10% damage with 10% shorter cooldowns, and everything inside carries its reaction mark. /aura storm shows where they are.

## 5.38.0
- Loadouts: put your abilities on the keys in your own order, swap an ability's tap and sneak casts, and keep up to 3 presets per aura (Aura Book > your aura > Loadouts, or /aura loadout). Switching waits until you're out of combat.

## 5.37.0
- Combo trainer in the Training Hall: the dummy you hit now shows your chains, reactions, casts and combo as they happen.
- New ROTATION kiosk (30 s, damage + chains, reactions and different casts, own record board) and three daily training cards for Aura (/aura trainer or the Aura Book).

## 5.36.1
- Cold Snap now really works: after an Ice Spike you have 18 s to follow up with Frost Path (the old 12 s ran out before the spike's cooldown did).

## 5.36.0
- The Aura Book has a new "What's new" page: the latest updates in one place, with the ones you haven't seen yet glowing.
- Frost gets a second chain, Cold Snap: after an Ice Spike, Frost Path comes back sooner.

## 5.35.0
- The Altar Hall is much bigger and airier: a wider floor, a high flat ceiling and slimmer, taller pillars that reach all the way up to it, with their crystals under the roof.

## 5.34.0
- The arena got a facelift: a floor inlay, outer buttresses, tall windows and a lantern crown on the Altar Hall, a paved aura wheel with planters and lamp posts in the lobby, a rounded hull and pier rim on the duel ring, and reworked Altar pillars with amethyst trim.

## 5.33.0
- Altar portals: the colour change now opens like an iris over the swirl and closes back softly, and the arches are deep carved gateways with rounded edges, amethyst and drifting specks instead of a flat pane.

## 5.32.0
- The Altar Hall is now a great offering temple: twice the size, a stepped podium to climb in the middle, and huge 3x3 pillars with veins that ring round them. The portal is bigger and pulls you through with its own animation.

## 5.31.0
- Altar Hall: the portal flashes the colour of your aura as you pass, your aura's pillar wakes when you stand by it, each pillar murmurs its element, and the keeper tells each pillar's story (/aura altar lore).
- When someone begins a ritual, everyone in the arena gets a [Watch] button into the hall.

## 5.30.0
- The Awakening Altar has its own hall: walk through the new portal on the altar island into a closed, domed Altar Hall. Its pillars are carved blackstone with branching aura-coloured veins that light up from the bottom during the ritual. A button 5 s after the cutscene (or /aura leave) takes you back.
- More floating islets all round the arena lobby.

## 5.29.0
- The Awakening Altar is rebuilt: carved pillars with glowing slits in each aura's colour (they fill from bottom to top during the ritual), a lantern-lit rim wall, paths and a candle-lit dais, and the pillar ring is now properly symmetrical.

## 5.28.1
- Aura Trial: each chain now says what it does, casts that need someone else say what to aim at, a Training Hall dummy stands in for the ally of Lifeline and Mending Beam, and the Ultimate ticks off when you use it. No DPS challenge during a trial.

## 5.28.0
- Earth: sneak + Boulder Toss throws Rubble Spray - three small rocks at once in a fan, no pick-up, on a shorter cooldown (Mastery II).

## 5.27.0
- The Aura Trial: whenever you get an aura (or any time from the Aura Book, /aura trial), try every one of its abilities, sneak and hold casts and chains in the Training Hall - the whole kit is lent to you there, whatever you bought or your Mastery. Retake it whenever you like.
- Resonance can't be rolled any more (whoever has it keeps it). Optional cap on how far a chained hit can stack with other bonuses (Balance Tome > General > Chains, off by default).

## 5.26.0
- The Awakening Altar: an island east of the arena lobby. Finishing an Awakening quest now opens that aura's ritual there; 800 Aura and Mastery V awaken the Ultimate in a 20 second cutscene with its own altar core, sigil and pillar crystals (sneak to skip, /aura altar replay to watch it again).

## 5.25.0
- More to do outside of fights: Fire's Flame Cloak smelts dropped items next to you, Frost Path puts out fires, Thunder's Static Rush drives your minecart or boat, Blood's Lifeline works on your pets.
- Dark: sneak + Rift Step sets a Rift Anchor, sneak + key again steps you back to it.

## 5.24.0
- Ability chains: use one ability, then another within 3 s, and the second hits harder and adds an effect (Fire Bending then Fireball = Stoked, Vanish then Dash = Shade Step ...). Every aura has its own; the gold lines on each ability in the Aura Book list them.
- New weekly challenge: pull off ability chains.

## 5.23.0
- Sneak and hold casts for Earth (Catapult, Titan Pillar, Great Boulder, Tunnel, Great Quake), Light (Guiding Light, Radiant Burst, Spotlight, Nova, Mending Beam) and Blood (Transfusion, Deep Cut, Lifeline, Leech, Pinprick). Every aura but Resonance has them now. Details in the Aura Book.

## 5.22.0
- Sneak and hold casts for Wind (Tailwind, Gust), Frost (Frost Path: walk on water), Thunder (Static Rush, Chain Lightning, Lightning Step) and Verdant (Harvest Hook, Long Hook, Overgrowth, Thicket, Venom Spit). Keys that already hold only get sneak casts. Details in the Aura Book.

## 5.21.0
- Sneak + key and holding a key give new casts, Fire, Water and Shadow first: sneak casts at Mastery II, charged casts at Mastery III (the normal cast of those abilities fires when you let go). Details on each ability in the Aura Book.
- A roll always gives an aura you never had; /aura switch (150 Aura) takes you back to one you had, with its Mastery, branch and awakening.

## 5.20.0
- New Basics Drill kiosk in the Training Hall: three quick steps that teach abilities and hitting dummies.
- New client setting "Effect level" (Full / Reduced / Minimal) for weaker computers: fewer particles, less shimmer, no sprint trails.
- Fix: Magma pools and Phantom decoys no longer carry over into the next world.

## 5.19.2
- Mjölnir: the spin no longer splays the legs, and they swing normally when you walk with it.
- Mjölnir flight: your body now lies along where you aim (level, up or down) and banks into turns.

## 5.19.1
- Fixed a server crash when an aura-touched mob used its ability while others spawned or died.
- The Blue Bell is blockier now, like a vanilla bell with a frosty cap. Update to see the new model.

## 5.19.0
- Frost Bear: the Frost Bear Sigil is gone (the owner calls the bear with /aura frostbear). The bear no longer leaves a Blue Bell by default (FROST_BEAR_BELLS_PER_PLAYER is 0; set it to 1 or more to bring the drop back).
- The Blue Bell is a 3D model now, in your hand, in your inventory and while it flies.
- New owner commands: /aura frostbear ai on|off [bears] switches the bear's AI and abilities, /aura frostbear anim \<idle|walk|run|swipe|spikes|eject|tired|stop> [bears] plays one animation on its own, without particles or sounds. Everybody must update (new model, removed item).

## 5.18.1
- Server owners: the SERVER_ONLINE_NOTIFY_URL setting from 5.17.1 is gone again. The server host announces that it is up on its own, the mod no longer sends anything.

## 5.18.0
- Wave Survival twists: after every 4th cleared wave the party votes for one of three twists (clickable chat buttons, or three items in hotbar slots 2, 4 and 6 - set WAVES_TWIST_VOTE_MODE). Stronger monsters, Swarm, Swift monsters and Bonus XP stack and can come back; No cooldowns and Half time pay can be taken once. They last the rest of the run, and a run with a hard twist sets no record. Numbers: WAVES_TWIST_ in the Arena page of the Balance Tome. Server side only.

## 5.17.1
- Server owners: new setting SERVER_ONLINE_NOTIFY_URL (Balance Tome, General page). When the server has finished starting it sends one small packet to that address, so a deploy script knows right away that it is up. Empty = off.

## 5.17.0
- New boss: the Frost Bear (Frost Bear Sigil, or /aura frostbear for the owner). A huge polar bear in four colours with an ice spike man inside it: spikes at first, then a BOOM when he is thrown out, then it goes mad, gets tired and runs. It never dies; everyone who hurt it gets a Blue Bell. Its size follows the normal scale attribute. New ice particles too. Everybody must update (new entity, items and particles).
- The Blue Bell flies out and strikes your enemies, every strike harder than the last, and the final one calls a blizzard. Numbers: FROST_BEAR_ and BLUE_BELL_ in the Frost page of the Balance Tome.

## 5.16.1
- Fixed: /aura worthy could be run by anyone (the command rules file had it open), so a player could make themselves worthy. It is owner only now, whatever the rules file says. Server owners: check /aura worthy for names you did not add.

## 5.16.0
- The worthy (server owner): /aura worthy add \<player> lets someone else wield Mjölnir, the aura handhelds and the World Tree Bow like you; /aura worthy remove \<player> takes it back, /aura worthy lists them. /aura mjolnir \<players> hands the hammer out. The whole system has a switch, WORTHY_ENABLED (Balance Tome, General page): off = only owners, whatever the list says. The list is aurapoints-worthy.json.

## 5.15.5
- Dragon transparency: real see-through (alpha blending) is the default again, also with shader packs. Photon cannot blend entities on 1.21.1 (it turns blending off), so there the transparency does nothing; the old holes (dither) are an opt-in: "Dragon transparency: dither mode". New client option "Dragon: hide head in first person" leaves the head out completely while you ride in first person: a clear view with any shader pack.

## 5.15.4
- Dragon transparency with shader packs (Photon...) now really works: with a shader pack on (or "Dragon transparency: shader mode" forced in the client config) the rider's dragon head gets a fine checker of holes instead of blending, more holes the higher the value (0.4-0.6 is a good start). Only the rider sees it.

## 5.15.3
- Dragon transparency with shader packs (Photon, Bliss, Complementary, Euphoria...): when Iris/Oculus has a shader pack on (or "Dragon transparency: shader mode" is forced on in the client config), the transparency no longer blends; the dragon's head parts disappear step by step as you raise it (decoration first, the whole head at 0.8). Only the rider sees it.

## 5.15.2
- Shadow dragon, rider in first person: the mane along the top of the skull and the nose horn are no longer drawn at all, so nothing blocks your view (works with shader packs). New client option "Dragon transparency: shader support": turn it on if the dragon transparency does nothing with your shader pack.

## 5.15.1
- Shadow dragon: when you ride it in first person, the horn right in front of you is now see-through so it no longer blocks your view. New client option "Dragon transparency (rider)" (Options > Mods > Aura Points > Feedback, default 0 = solid) makes the whole head see-through for you; only the rider sees it.

## 5.15.0
- Mjölnir (owner): spinning it now has its own key, "Mjölnir Swing" in Options > Controls > Aura Points (bind it; Ability 3 is free again). Flight: spin, then HOLD left click - you fly where you point and can change direction mid-air, and you keep flying until you let go of the button. All the new values (flight steering, max flight time) are in the Balance Tome under Thunder.

## 5.14.1
- The shadow dragon's body is now sent and drawn from up to 384 blocks away (the server's view distance and your own render distance still cap it). Before it stopped at 160.

## 5.14.0
- Balance Tome (admins): every aura's page has a Branches item. It shows the aura's two branches; click one to see and change its values (cooldowns, damage, prices, ...). The general switches (branches on/off, Mastery needed, switch price) are on the General page under "Branches".

## 5.13.2
- Blood, Sacrificial branch: Crimson Sacrifice always costs the full 10 HP. The blood bar no longer takes any off it (and is no longer spent on it).

## 5.13.1
- The shadow dragon's body (the item displays holding its segments) is drawn from up to 160 blocks away instead of 64, so a long dragon no longer loses its far half when you look up at it from the ground.

## 5.13.0
- The last four auras get their branches (pick at Mastery V in the Aura Book): Water (Tidecaller: bigger Healing Tide that soaks enemies Wet; Leviathan: Iron Skin stacks while you are hit), Thunder (Surge: faster Thunderbolt, Chidori and Static Charge; Conductor: wider chains, Chidori arcs, Charged targets spread damage), Wind (Skyrunner: two-use Dash and Double Jump, Gale Rider lingers; Cyclone: the wind blast pulls enemies in, harder Firestorm and Storm) and Resonance (Dirge: harder darts that deafen; Chorus: longer trees, 5 blossoms, Echolocation shows friends). Every aura has branches now.
- Fixed: Frostbite's Brittle bonus now sees Chilled marks left by Frost hits.

## 5.12.0
- Branches for Light and Blood (pick at Mastery V in the Aura Book): Light is Radiant (bigger heals, Halo gives friends Resistance I) or Prismatic (stronger Prism Beam that chains from targets your Solar Flash marked); Blood is Sanguine (Hemorrhage and bleeding heal you, faster blood bar, dearer Blood Moon) or Sacrificial (Crimson Sacrifice and Blood Tether cost more health for much bigger effects, cheaper Blood Moon). Every branch has a price, see the Branches page.

## 5.11.0
- Branches for three more auras (pick at Mastery V, Aura Book > your aura > Branches): Frost (Glacial: longer freeze and a 5-layer Ice Shell; Frostbite: Shatter in 2 hits and +15% damage to Chilled targets), Verdant (Venomweaver: stronger Virulence and stacking poison; Grove Warden: Bloom heals friends, tougher Entanglement) and Earth (Bulwark: tougher Stone Skin and Quake absorption; Tectonic: harder Pillar Lift, Boulder Toss and Quake). Every branch has a price, see the Branches page.
- Fixed: the Branches page showed a magma block for Phantom and Dark.

## 5.10.0
- Shadow gets two branches at Mastery V: Phantom (shorter Vanish and Dash cooldowns, Dash leaves a shadow clone that makes mobs lose you, longer Phantom Step and Vanish Step) and Dark, the former Void aura (Void Pull, Rift Step, Null Orb, Event Horizon, Entropy and Singularity, with Bloodrush and Nightstalker). Void is no longer an aura of its own: anyone who held it is now Shadow with the Dark branch.
- Everyone must update the mod (new network version).

## 5.9.0
- Aura branches: at Mastery V you pick one of two branches of your aura (Aura Book > your aura > Branches, or /aura branch). The first pick is free, switching costs 300 Aura. Fire goes first: Blue Flame (faster piercing Fireball, +20% damage to burning targets, harder Fire Bending shots) or Magma (pools of heat from Fireball, Heat Wave and Inferno Slam that burn enemies and shield you).

## 5.8.0
- Verdant gets a new passive, Virulence: poisoned targets take 25% more damage from you. Aura Book: new Arena page (one click to the lobby) and a Reactions page that explains every elemental reaction. Ice Shell breaks for good when you die.
- Duels: both fighters vote for the map (ring layout) before the intro. Wave Survival: pick a twist (Swift, Brutal, Tough, Flow) when you open a run, and the record board now keeps solo and party runs apart.

## 5.7.1
- Wave Survival: everyone in a run is a teammate (no damage to each other, heals reach them) and the mobs no longer fight each other. Healing Tide only heals friends now (in the arena: your teammates).
- Getting frozen or paralyzed breaks whatever you hold (flame, wind ball, bubble, Prism Beam, boulder, grasp). Fixed fires that could stay forever.

## 5.7.0
- Shadow dragon head: new, bigger look (glowing slit eyes, antlers, a flowing mane) and it moves smoothly now (vanilla Motion, interpolated like any mob). Datapacks can size it with the generic.scale attribute (model, hitbox and rider seat follow).
- Its collision score now looks one tick ahead along its Motion. Update your game: the entity changed.

## 5.6.0
- New for datapacks: a dark shadow dragon head entity (aurapoints:dragon_head) plus two body segment models, built for the shadow serpent. Update your game: this adds a new entity.

## 5.5.1
- Small fixes: Blood Moon's blood cost can no longer be set higher than the bar holds, and a few leftover effect marks are cleaned up properly.

## 5.5.0
- Blood aura: a new blood bar fills as your bleeds tick (players most, then monsters, then animals). Blood Moon now needs a full bar and spends it.
- Crimson Sacrifice can spend blood from the bar to cost far less health. The bar empties when you die. Update the mod on your client.

## 5.4.1
- Aura keys start unbound now: pick your own in Options > Controls > Aura Points (keys you already set stay). On Fabric they also work when another mod uses the same key.
- Fixed: the red/blue screen-edge effects (Lifesteal, Blood Moon, frost...) no longer wipe parts of a minimap.

## 5.4.0
- Fabric 1.21.1 support: one codebase builds a NeoForge jar (`aura-points-<version>.jar`, unchanged) and a Fabric jar
  (`aura-points-fabric-<version>.jar`). Same features and gameplay on both; worlds, configs and packets stay as they were on NeoForge.
- Fabric needs Fabric API, GeckoLib (Fabric), Pufferfish's Skills + Attributes (Fabric) and, on the client, Player Animator (Fabric).
  Mod Menu (optional) gives the client settings a config button.

## 5.3.0
- The Aura Book has an "Earn Aura" page with every way to earn Aura and a button for the quest book; the Aura Book and Balance Tome look like proper Minecraft books.

## 5.2.0
- Open source (LGPL-3.0-or-later). Everything uses the mod's own art: the new models, effects, scarecrow dummy, arena NPCs and ability icons are always on (the "New models" setting is gone); new Aura Book and Balance Tome textures.
- The skill trees ship inside the mod (Pufferfish's Skills is now a required dependency). The PvP tree unlocks when a boss in `#aurapoints:bosses` dies (Wither, Ender Dragon, Warden, Elder Guardian by default).
- Server owners are configured in `aurapoints-commands.json` (`owners`, empty = permission level 4); ticket reviewers default to none.
- Datapacks: the left-click hook is the function tag `#aurapoints:left_click` (the old advancement is gone).

## 5.1.0
- New Aura Book: everyone gets one (lost it? /aura book or craft book + amethyst shard). Right-click for your aura and abilities (buy right there), rolling, skill points, cosmetics, weeklies and settings. All commands still work; /aura menu opens it too.
- The book offers a short tutorial until you finish it or pick "Don't show again".

## 5.0.3
- New "Item Tertiary" key for datapack items (scoreboard itemtertiary).
- The keybind hint in chat now also warns about a missing or clashing Ultimate key (once awakened) and Item Use / Secondary / Tertiary keys.

## 5.0.2
- Shadow's Night Vision works again (a plain 1 min effect without particles) and goes away at once when you switch it off.
- Wave Survival: switching aura after a boss wave now shows that aura's Ultimate if you awakened it.

## 5.0.1
- Full Aura reset: everyone starts fresh (aura, Aura balance, shop, skill trees, Trials and Feats, awakenings, mastery, cosmetics, weekly challenges).

## 5.0.0
- New arena map: a dusk sky, floating islets, stands round the duel ring with a live board, barred wave gates, and three ring layouts (Pillars, Shattered, Terraces) rolled for each duel or match.
- Training Hall: higher ceiling, a Spar Pit (the only place to fight other players there), a 30-block shooting range with a raised platform and a moving target.

## 4.99.0
- New: /aura leave gets you out of any arena match, duel, Wave Survival or spectating, and back to where you were before the arena, however you got in.
- /arena is gone: every arena command is under /aura arena now (/aura duel and /aura match still work as shortcuts).

## 4.98.0
- Aura Arena: nothing wears out in any mode now. Tools, weapons and armor lose no durability in the arena.
- Wave Survival: after every boss wave you get a 20s break and can switch to any aura you've had before, for the rest of the run (click it in chat). You get your own aura back when the run ends.
- Arena announcements are shorter, and you can show them in chat instead: Mods > Aura Points > Config > Feedback > Arena messages.

## 4.97.0
- Training dummies take a hit properly now: they tip over on their pole away from the blow (further for a harder hit), spring back and forth and settle, arms flapping.

## 4.96.0
- Resonance: Sonic Blossom and Listening Tree are real animated models now. The blossom shoots up and curls shut over its glowing heart, breathes while it listens and bursts open for every dart; the tree rises straight, then rolls its tip over like an ear turning to listen, strains while it holds someone, shudders when it's hit and sinks away at the end.
- Fixed: animated ability models only played a one-off move (a shot, a burst) the first time.

## 4.95.0
- New: Team combos. Some abilities leave a zone for a moment (Heat Wave embers, a Fireball's fire, the Fire Bending flame, the Abyssal Bubble, poison clouds). When an ally's ability goes through it, you get a combo: Fire Tornado (fire + wind), Electrified Bubble (bubble + thunder), Toxic Gale (poison cloud + wind), Glacier (bubble + Ice Spike), Magma Field (fire + Quake), Boiling Bubble (bubble + fire) and Prism Burst (bubble + Prism Beam).
- Allies are your FTB Teams party and your side in an arena match. A combo never hurts either of you or your allies, pays both of you a few Aura and mastery XP (not in the arena, with a short cooldown), and weekly challenges can now ask for team combos.

## 4.94.0
- New: Wave Survival in the Aura Arena ring (1-8 players, solo works). Hold out against endless waves of mobs coming through four gates; every 5th wave brings an aura-touched champion with a boss bar, and from wave 3 more and more of them are aura-touched. Open it with /arena match create waves or the [Wave Survival] button at the Duels NPC.
- Knocked out = back in after the wave; others can join in the breaks between waves. Each cleared wave pays 2 Aura (+10 for a boss wave), ability cooldowns are halved while you fight, your best wave goes on the WAVE RECORDS board, wave 20 earns the title "Wave Breaker", and weekly challenges can now ask for a wave.

## 4.93.0
- New: group matches in the Aura Arena ring. Team Battle (2v2 up to 4v4, best of 3, no friendly fire), Free-for-All (3-8, last one standing takes the round) and King of the Hill (2-8, hold the middle of the ring alone to score). Open one with /arena match or at the Duels NPC; everyone gets a [Join] link.
- Winners get 30 Aura each, and match wins and rounds count toward the weekly arena challenges.

## 4.92.0
- Shadow (Nightstalker): you always see in the dark now (switch it with /aura nightvision), and the bonus is a percentage that grows the darker it is: up to +25% melee damage in full darkness.
- Stunts now also give you experience points (15 each, triple for a boss stunt).
- Datapacks: new scoreboards aura_mastery_<aura> (each aura's mastery level) and aura_mastery (the level of the aura you hold).

## 4.91.0
- New: weekly challenges. Three a week for everyone (new every Monday): an arena goal, a hunt and a stat goal, each paying Aura Points, plus a bonus for all three. See them with /aura weekly or on the board in the Training Hall.
- New: cosmetics (/aura cosmetics, or the link in /aura shop): halo styles, sprint trails, kill effects, titles in chat and tab, and duel victory poses. Some can only be earned - with weekly challenges, aura-touched mob hunts or elemental reactions.

## 4.90.0
- New: aura-touched mobs. A few monsters (2%) spawn with an aura: they glow in its color, wear its halo, have double health and use one small ability of their aura (Shadow steps behind you, Fire throws fire bolts, Void pulls you in...). Killing one pays 5 Aura Points and mastery XP.

## 4.89.0
- New: elemental reactions. An ability hit leaves its element on the target for 5 s (Wet, Burning, Chilled, Poisoned, Charged; water, rain, fire and poison count too). Hit it with the right element for a reaction: Freeze (Wet + Frost), Conduct (Wet + Thunder, jumps to other wet enemies), Firestorm (Burning + Wind), Toxic Cloud (Poisoned + Fire), Steam (Burning + Water), Melt (Chilled + Fire), Overgrowth (Wet + Verdant, roots) and Storm (Charged + Wind).
- Reactions only hit enemies, each target can react once every 2 s, and your first of each one is a stunt. Server owners: all of it is in aurapoints-reactions.json (its own Balance Tome section).

## 4.88.0
- New: Aura Points now needs GeckoLib (the updater installs it for you). The Verdant Viper is a real animated flytrap now: it rises from the ground, gapes while it hunts, snaps shut on a bite and sinks away.
- Balance Tome: every aura is split into one menu per ability (with its on/off switch inside), all Ultimates are in the Ultimates section, and each aura's first page has a dye that shows and switches whether it can be rolled.

## 4.87.0
- Every aura is public now: Earth, Light, Blood and Void join the roll, with mastery, duel lines, trails and arena colors of their own.
- Resonance, Earth, Light, Blood and Void abilities now count toward Aura Mastery.
- Fire (Fireborn): you can see much further in lava.
- Shadow gets a new passive, Nightstalker: in the dark you see clearly and hit harder.
- DPS challenge: no more cheating with cooldowns off (leftover blossoms and the like no longer count).

## 4.86.0
- New look (newModels on): all 43 ability icons redrawn - each one is unique now, centered in its slot, and shows what the ability does.

## 4.85.0
- Tickets: ask for changes with /aura ticket <title> <message> (or /aura ticket <title> and type it as your next chat message, only you see it).
- /aura ticket status shows what happened to your tickets: open, approved, being worked on, done or declined.

## 4.84.0
- Server owners: the Balance Tome (/aura balance) edits every balance value in a menu: click to change, Q to type a value, middle click to reset. Choose whether changes apply at once or after closing (with a final check). Owner only, plus a whitelist (/aura balance whitelist).

## 4.83.0
- Ice Spike: a new frost shard, slim and needle-sharp with splinters of ice.
- The shard now sits in your raised hand while charging instead of floating beside it.

## 4.82.0
- Sharper textures for the aura weapons, the World Tree Bow, the frost shard and the new models: crisp pixels with lit and shaded edges.

## 4.81.0
- New models, off by default: Mods > Aura Points > Config > New models. New Mjölnir, Boss Sigil, Rokaka Fruit, Zeus Gauntlets, ability effects (meteor, tentacles, viper, shadow clone, ice, roots, Ultimates), a scarecrow training dummy, arena staff and ability icons. Only you see your choice.

## 4.80.0
- Ice Spike is now a real frost shard: it grows in your hand while you charge and flies as a glowing crystal before it shatters.

## 4.79.0
- New 3D models for the aura weapons: Soul Reaper, Leviathan's Anchor, Phoenix Fangs, Stormcaller Glaive, Absolute Zero and the World Tree Bow (with a drawn arrow). Their runes and souls glow in the dark.

## 4.78.0
- Server owners: config/aurapoints-commands.json decides per Aura command if it's on, the op level it needs and who is blacklisted.

## 4.77.0
- Admins: /aura progress export and import - player progress as editable files in the aura-progress folder.

## 4.76.1
- Double Jump no longer works while frozen, entangled, rooted, nulled, steering a viper or held on the duel pad.

## 4.76.0
- New Shadow passive Vanish Step: land a Phantom Step while vanished to stay vanished 4s longer (no cooldown).

## 4.75.2
- /aura setaura is admin-only again.

## 4.75.1
- Resonance is open to everyone now, and Frost, Verdant, Thunder and Resonance can all be rolled.

## 4.75.0
- Behind-the-scenes changes.

## 4.74.0
- Behind-the-scenes changes.

## 4.73.0
- Behind-the-scenes changes.

## 4.72.0
- Behind-the-scenes changes.

## 4.71.0
- Awakening: reach Mastery V with an aura, beat 3 bosses and win 5 duels to awaken it in the quest book - a short ceremony, and that aura's Ultimate is yours on the new Aura Ultimate key (V, 5 min cooldown, a gold slot on the HUD).
- Seven Ultimates: Eclipse (Shadow), Tidal Ascension (Water), Phoenix (Fire), Tempest (Wind), Permafrost (Frost), Overgrowth (Verdant) and Judgement (Thunder), each with its own full-body move.

## 4.70.0
- Aura Mastery: using your aura earns its mastery XP; claim Mastery I to V in the quest book (new "Aura Mastery" chapter, with a trial from level II on). Each level makes your abilities look grander, cools them down a little faster and adds a star next to your aura over your name. /aura mastery shows your progress; it's kept per aura, so rerolling loses nothing.
- Frost, Verdant and Thunder now unlock their quest-book sections like the other auras.

## 4.69.0
- Idle animations: stand still for a few seconds and your character comes alive - three little idles for each aura (a Fire player doodles a heart in the air, sets their own fist on fire and panics, juggles a flame; a Shadow player makes a shadow-puppet wolf, ...) plus a few everyone has. Move and it stops at once.
- A soft trail in your aura's style behind you when you sprint. Both can be switched off in Mods > Aura Points > Config (idle animations, your own idles in first person, sprint trails).

## 4.68.0
- New: the Aura Arena (/arena), a floating hub with NPCs that take you to duels, the Training Hall and spectating. Duel anyone with a camera intro, rounds where nobody really dies, shifting pillars and a prize for the winner; watch running duels from above.
- The Training Hall: dummies with damage numbers and DPS, a moving target, a 30-second DPS challenge with records, free cooldowns and sparring (PvP only there and in duels, never in the lobby).

## 4.67.2
- Calmer stance while holding a bending orb: feet close together instead of spread wide, with a slow shift of weight from foot to foot, and your legs keep swinging when you walk.

## 4.67.1
- Smoother server: ability particles now go out bundled once per tick instead of as hundreds of separate packets (big abilities like Inferno Slam, Abyssal Bubble and lightning were the worst), and some per-tick lookups are cached.
- Bug fixes: dying while rooted or frozen can no longer leave you unable to move after respawning; Dash Dive, the Fire Bending flame, Wind's shove and the Abyssal Bubble leave spectators, creative players and armor stands alone; hit marks only show for ability hits (not Thorns or sweeps); and more small fixes.

## 4.67.0
- Big polish update: a livelier ability HUD (cooldowns sweep away, slots pop when ready, react when you press them), full-body ability animations, every aura with its own sounds and charge hums, hit marks, stunt popups, a points toast and a spinning reel for /aura roll.
- Lots of new settings in Mods > Aura Points > Config (HUD position and size, colorblind colors, volume, camera shake, reduced motion...), and /aurahud to drag the HUD where you like. Plus bug fixes.

## 4.66.1
- Wind's Dash launch, Air Bending and wind charges no longer work while you're entangled or steering a viper.
- Bug fixes: Chain Strike keeps your own invisibility and can't leave you floating after a crash; Heat Wave and Shockwave leave spectators and creative players alone.

## 4.66.0
- Behind-the-scenes changes.

## 4.65.3
- Fixed a server crash.

## 4.65.2
- Behind-the-scenes changes.

## 4.65.0
- Behind-the-scenes changes.

## 4.64.0
- Behind-the-scenes changes.

## 4.63.1
- Ability HUD tidied up: panels no longer run off the edge of the screen.

## 4.62.0
- Accessory slots: the server can allow whole stacks in them (ACCESSORY_SINGLE_ITEM in the general config, one item per slot by default).

## 4.61.0
- New accessory slots left of your armor in the inventory (2 for now, any item fits). They drop on death like the rest of your inventory.

## 4.60.0
- Datapacks: every ability cooldown is on a scoreboard now (aura_cd_<ability>, in ticks) and can be set with /scoreboard.
- Datapacks: every left click runs the advancement aurapoints:toastbutburiedm1 (reward: function pluss:generalm1).

## 4.59.2
- Verdant Viper climbs walls up to 2 blocks high now (a bit slower going up) instead of stopping at them.

## 4.59.1
- Entanglement's trap: more arms (11), bigger, and they thrash a little slower.

## 4.59.0
- Hitting someone caught in Entanglement's roots loosens them: an arm tears loose with every hit, and from the 3rd hit on each hit has a chance to free them at once.

## 4.58.0
- Entanglement's trap is now a nest of root arms thrashing about. Stay in reach too long and every arm grabs you, yanks you into the middle and wraps you up - no more poison when you're caught.
- If the trap catches nobody, its arms pump a poison cloud into the air before they sink.

## 4.57.0
- Entanglement's trap only springs if you stay in it for a moment (half a second) - step through quickly and you're fine.
- Caught: root arms burst out of the ground, thrash around you, then wind round you in a tangle.

## 4.56.0
- Entanglement is now a root trap: a nest of roots grows where you aim, rises as a warning, then cages whoever steps in (or stays in). The poison spike field is gone.

## 4.55.0
- Vine Hook: you have to aim properly now (much smaller grab area), and after a catch Entanglement needs 4s before it can cage them.

## 4.54.1
- The heavy thing stops spinning the moment you let go.

## 4.54.0
- The heavy thing flies straight now, head first, and it can take its wielder along.

## 4.53.0
- The heavy thing got a new look, and it can fly now. It always comes back.

## 4.52.0
- Something heavy has arrived. Only the worthy may lift it.

## 4.51.2
- Chidori's charge bar is now thunder blue with flickering sparks (was fire red).

## 4.51.1
- /aura lock and /aura unlock are now owner-only.

## 4.51.0
- Thunder: new ability Chidori (key 2) - hold to gather a chirping lightning blade in your hand, let go to lunge and run your target through.
- Admins can switch auras off with /aura lock <players|all> (and back on with /aura unlock).

## 4.50.0
- New aura in testing: Thunder! Thunderbolt of Zeus - leap into the sky and throw 3 bolts of chain lightning; the third is Wrath of Zeus, calling a storm down where you aim.
- Thunder passives: Static Charge (every 4th charged hit arcs lightning) and Stormborn (lightning can't hurt you, stronger in thunderstorms).

## 4.49.2
- Verdant Viper is now a carnivorous plant: a flytrap head on a green stem that snaps shut when it bites, and a bit bigger.

## 4.49.1
- Verdant Viper turns much quicker and snappier, is slimmer (thin root trail, leafy plant head), homes in on whoever your crosshair is on and bites far more reliably.

## 4.49.0
- Verdant: new ability Entanglement (key 2) - roots grab and cocoon a target with poison until they mash W A S D or cut the 3 green roots; aimed at nothing it plants poison spikes.
- Verdant: new ability Verdant Viper (key 3) - steer a root snake with your view to bite and poison someone; you can't move or be hurt meanwhile, but if a player kills it you're stunned.

## 4.48.7
- Getting grabbed by a Vine Hook no longer spins your camera around.

## 4.48.6
- Vine Hook: if the roots visibly reach a target, it gets pulled (no more near misses), and the roots sit deeper in the ground.

## 4.48.5
- Vine Hook roots grow out of the real ground (the earth bulges up round them) instead of floating, and being pulled glides smoothly instead of jerking your camera.

## 4.48.4
- Vine Hook roots rip straight up out of the ground before they lash out, and you can drag your aim a little while they reach.

## 4.48.3
- Vine Hook roots: no more gaps, warmer brown wood, wrapped in vines, cave vines and leaves, a slow rise then a fast lash - and a caught target always reaches you, straight through walls.

## 4.48.2
- Vine Hook: real roots now tear out of the ground and wrap the target, your hands reach out and yank them in.

## 4.48.1
- Verdant's Vine Hook: two vines now burst out of the ground beside you and grab the target like tentacles.
- Wind's Dash Dive hits harder the higher you dive from.

## 4.48.0
- Testing a new aura: Verdant (Vine Hook pulls targets to you, Bloom grows plants while you sneak). Not in /aura roll yet.

## 4.47.1
- New client setting "Ability animations" (Mods > Aura Points > Config): all, not in first person, or off.

## 4.47.0
- Ability keys are now just "Ability 1 / 2 / 3" (Left Alt, X, ` by default) - every aura uses the same keys. Check Controls once!
- New "Item Use" and "Item Secondary" keys for datapack items.
- Abyssal Bubble: much less shake, and getting hit no longer pops it.

## 4.46.1
- Fireball now always deals the same damage, however far it flies.

## 4.46.0
- New /aura info: what every ability of your aura does (or /aura info <aura> for any other).
- Elemental matchups: Fire is strong against Frost, Water against Fire (+25% damage between players).
- Frost's Ice Shell was nerfed hard for PvP: thinner, and it barely repairs mid-fight.

## 4.45.1
- Frozen means frozen: no more dashing or launching out of an Ice Spike freeze, and held flames, wind balls and bubbles break.

## 4.45.0
- New /changelog command: what changed since you last looked.

## 4.44.0
- Everyone's aura is now shown above their name (turn it off in Mods > Aura Points > Config).
- Removed the "Moneten" line under names.

## 4.43.0
- Every aura now has its own look: a halo over your head that drips particles, plus circling specks.

## 4.42.0
- Ability damage now ignores Protection enchantments (armor itself still counts).

## 4.40.0
- Water: in rain +15% damage and 15% shorter cooldowns, in water +25% and 25%.

## 4.39.0
- Frost's Ice Shell now has 3 layers that wear down and grow back (cracks mend fast, broken layers slowly).
- Air Bending: the fully charged arm pose was reworked.

## 4.38.0
- A fully charged Ice Spike freezes its target completely - until it thaws or gets hit.

## 4.37.0
- New aura: Frost (Ice Spike, Ice Shell, Shatter, Sure-Footed). Not in /aura roll yet.

## 4.36.0
- Abyssal Bubble slowly pulls everyone inside toward you.
- Shockwave hits harder the closer they are.

---

# Older (4.10 → 4.35.6)

## 4.35 – Raised wind
- **4.35.6:** Fully charged, you only see about a third of the wind circling your own charge (clearer view); everyone else still sees all of it. `AIR_BENDING_HOLDER_PARTICLES` (0.35; 0 = none, 1 = all).
- **4.35.5:** The held wind charge stays on the hand: each player's game checks where the raised hand is actually drawn and glides the charge there smoothly (no jumping), for your own arm and for anyone you watch. After the throw the correction fades out. Pose now 135° up, 50° forward, 5 px down (live values).
- **4.35.4:** The whole arm sits lower: it comes out of your side at the waist (still angled out like before), the wind charge on the hand. `AIR_BENDING_RAISED_DROP_PIXELS` (8; the shoulder is at pixel 2, the waist about 10). Network version 19.
- **4.35.3:** Back to the reference pose: the arm goes out **to the side** (100° from hanging, 20° forward), not forward. The wind charge now sits exactly on the hand - the server places it with the same arm math the game draws the arm with. Config is now the arm angles: `AIR_BENDING_RAISED_OUT_DEGREES` (90 = level with the shoulder, 180 = straight up) and `AIR_BENDING_RAISED_FORWARD_DEGREES` (replacing `_RIGHT` / `_FORWARD` / `_HEIGHT`).
- **4.35.2:** The arm now follows `AIR_BENDING_RAISED_RIGHT` / `_FORWARD` / `_HEIGHT` too: it points from the shoulder at that hand position, so moving it moves arm and wind charge together (also right after `/aura reload`, even mid-hold).
- **4.35.1:** The arm is lower and closer in: held at shoulder height in front of you, a little out to the right, with the wind charge just above the hand.
- **Air Bending, fully charged:** you raise your right arm up and out to the side and hold the wind charge above your hand, the other arm relaxed - instead of holding it in front of you. Firing hurls it from up there to wherever your crosshair points (overhead throw). Tunable: `AIR_BENDING_FULL_RAISED` (false = old behavior), `AIR_BENDING_RAISED_RIGHT` / `_FORWARD` / `_HEIGHT`.
- Network version 18: everyone needs the new jar.

## 4.34 – Shader-safe wind charges
- **Wind charges look black with your shaders?** New per-player client setting: **Mods → Aura Points → Config → Shader-safe wind charges** (or `shaderSafeWindCharges = true` in `config/aurapoints-client.toml` on your own PC). Wind charges are then drawn in a way shader packs can handle - they lose the scrolling wind texture but still spin. Off by default; it only changes how they look for you.

## 4.33 – Real wind charge
- **4.33.1:** Calmer circling wind: fewer and smaller specks, rarer gusts, and the rings sit right around the charge (centered on it, 0.25 → 0.6 blocks).
- **Air Bending is a real wind charge now:** while you hold it, an actual wind charge hangs in front of you, with wind specks circling it on three rings. The circling grows as you charge it (`AIR_BENDING_START_SIZE` → `AIR_BENDING_FULL_SIZE`, both in `aurapoints-wind.json`); a big one is held a bit farther out so it doesn't block your view. Fired, it flies as a wind charge with the rings around it and bursts with the big Air Bending blast.

## 4.32 – Air Bending
- **Launch moved to Dash (Wind):** hold **Dash** for 0.5 s to blast yourself high into the air (shoving everyone close away). A tap still dashes (now on release). The launch has its **own 20 s cooldown**, shown as a thin sky-blue bar on the Dash slot, so it no longer blocks anything. Tap Dash high up right after a launch to **dive** back down. Gliding: hold Dash for the big forward boost, tap for the small one (flight set). Shadow's Dash is unchanged.
- **Air Bending (Super Wind Charge):** hold the key for 0.5 s to gather a ball of wind in front of you. Swing it around to charge it like Fire Bending (charge bar in wind colors), then press again to fire it: where it hits, a huge blast hurls everything within 5 blocks far away and high up (some damage too). If you are inside your own blast, it throws you as well, with no fall damage. 30 s cooldown. A tap still throws the normal Super Wind Charge.
- Config (`aurapoints-wind.json`): `SUPER_WIND_CHARGE_LAUNCH_*` is now `WIND_LAUNCH_*` (values carried over), plus `WIND_LAUNCH_ALLOWS_DIVE` and all `AIR_BENDING_*` settings.
- Network version 17: everyone needs the new jar.

## 4.31 – Flight lift
- **Double Jump joins the flight set:** pressing jump while gliding with an elytra lifts you up a little (straight up, no forward push; any downward speed is cancelled first). Own 4 s cooldown, separate from the ground Double Jump, and not limited to once per landing. Tunable: `DOUBLE_JUMP_ELYTRA_LIFT`, `DOUBLE_JUMP_ELYTRA_COOLDOWN_TICKS` in `aurapoints-wind.json`.
- The Double Jump slot also shows its flight cooldown (sky-blue frame) while gliding.

## 4.30 – Flight set
- **Gliding with an elytra is its own ability set:** the elytra boosts of **Super Wind Charge** (hold) and **Dash** now have their own cooldowns, completely separate from the ground versions. You can launch up with Super Wind Charge, open your elytra and boost straight away.
- **No exploit:** using a flight ability never touches the ground cooldown, so swapping the elytra on and off resets nothing (before, the elytra boost overwrote the ground cooldown).
- **HUD:** while gliding, the panel reads "Wind · Flight" and the Dash / Super Wind Charge slots get a sky-blue frame and show their flight cooldowns.

## 4.29 – Water buffs
- **Healing Tide** now also washes away every negative effect (poison, wither, slowness, weakness…) from everyone it reaches, and gives **you** (not the others) Resistance I for 6 s. Tunable in `aurapoints-water.json`: `HEALING_TIDE_CLEANSE`, `HEALING_TIDE_RESISTANCE_DURATION_TICKS`, `HEALING_TIDE_RESISTANCE_AMPLIFIER`.
- **Abyssal Bubble:** while you hold it, **you** have Resistance I, and it lasts 2 s after the bubble ends. Tunable: `BUBBLE_RESISTANCE_AMPLIFIER` (-1 = off), `BUBBLE_RESISTANCE_AFTER_TICKS`.

## 4.28 – Elytra boosts
- **Wind launch while gliding:** holding Super Wind Charge with an elytra boosts you forward along your look direction instead of up. 12 s cooldown (`SUPER_WIND_CHARGE_LAUNCH_ELYTRA_BOOST` / `_COOLDOWN_TICKS`).
- **Dash while gliding** is a weak boost forward instead of the full dash, with its own 5 s cooldown (`DASH_ELYTRA_BOOST` / `DASH_ELYTRA_COOLDOWN_TICKS` in `aurapoints-general.json`).

## 4.27 – Wind launch
- **Super Wind Charge, hold version:** hold the key for 0.5 s to blast yourself high into the air and shove everything within 4 blocks away (a little lift, no damage). A quick tap still throws the charge, but now at the moment you let go. Your landing takes no fall damage. 20 s cooldown. Tunable via `SUPER_WIND_CHARGE_LAUNCH_*` in `aurapoints-wind.json`, or switch it off with `SUPER_WIND_CHARGE_LAUNCH_ENABLED`.

## 4.26 – Burning arm
- **4.26.6:** Balance pass. Fireball max damage 16 → 11, Fire Bending close damage 16 → 12. Fire sight sees through 2 blocks of wall (was 5) and reaches 15 blocks (was 20). Inferno Slam radius 8 → 6, burn 12 s → 8 s. Abyssal Bubble radius 6 → 5, air drain 28 → 22, cooldown 35 s → 45 s.
- **4.26.5:** More forgiving Fire Bending: when the held flame bursts on a mob or player, the cooldown is only **5 s** instead of 20 s (`FIRE_BENDING_CONTACT_COOLDOWN_TICKS` in `aurapoints-fire.json`).
- **4.26.4:** Bug check. Fixed a possible crash in single player when switching worlds while ability fires were still burning.
- **4.26.3:** The burning-arm flames reach just past the fingertips.
- **4.26.2:** Fully charged Fire Bending: the flame particles now wrap your arm from shoulder to fingertips instead of floating as a ball. Each player's own game draws them on your arm, so they don't lag behind with ping, and you see them in first person too.
- **4.26.1:** At full charge you hold the burning arm out to your side.
- **4.26.0:** First try at a burning arm with fire textures (replaced in 4.26.2).

## 4.25 – Animations for every aura
- **New animations**, with variations depending on whether you're on the ground, in the air or in water, plus random variety:
  - **Water:** Shockwave (hammer slam / backhand / air burst / water push), Healing Tide (rising palms / opening from the chest / water circles), Abyssal Bubble (arms out and trembling while held, a jerk when it pops, calm lowering when you let go)
  - **Shadow:** Vanish (crossed arms / cloak sweep), Dash (lunge / flying pose in the air), Phantom Step (low landing, one hand to the ground)
  - **Wind:** Super Wind Charge (palm thrust / two-handed shove / air slam), Dash Dive (arms up while diving, thrown wide on landing), Double Jump, Featherfall (wings spread while gliding)
  - **Fire:** Heat Wave (fling wide / circle sweep)
- **No stuck animations:** moves always finish cleanly, and poses end correctly when you let go, land, die or lose the ability.
- **Super Wind Charge** leaves your hand at the release (2 ticks after the press).
- **Fixed:** dying mid Dash Dive set off the landing shockwave at your respawn point.
- **Fixed:** Featherfall's slow fall while sneaking in mid-air didn't trigger.
- **4.25.1:** Air Dash no longer puts your arms in front of your legs.

## 4.24 – Fireball throws
- **Fireball throw animations:** overhand throw, sidearm hook or two-handed push on the ground (random), a hurl in the air, a push in water.
- The fireball leaves your hand at the release (3 ticks after the press), aimed where you look at that moment.

## 4.23 – Inferno Slam nerf + new config files
- **Inferno Slam:** a ~0.7 s windup where you move 60% slower, then a 0.5 s stun after the slam: no moving, jumping, attacking or abilities. The arms stay down during the stun.
- **Config split:** the balance file is now `aurapoints-general.json` (economy, bosses, shared abilities) plus one file per aura (`-shadow`, `-water`, `-fire`, `-wind`), each with its own on/off switches. All old values were carried over.

## 4.22 – Inferno Slam (Fire combo)
- With a **fully charged Fire Bending flame**, press **Heat Wave**: you raise your arms and slam the ground. The result is a huge fiery blast (8 blocks) that hurls everyone back and up, burns them for **12 s**, and sets lots of fire. The flame is used up.
- **4.22.1:** Fixed the arms showing the bending pose after the slam.

## 4.21 – Fireborn (new Fire passive)
- **Fire can't hurt you:** no fire, burning, campfire, magma block or fireball damage, and you never keep burning. Only lava still burns.

## 4.20 – Fire spreads
- **Fireball** sets up to 3 fires within 2 blocks of where it hits.
- **Heat Wave** is much mightier: an eruption and a rolling wall of fire. At its edge it lights a few random fires, and always one where each hit mob or player stood.
- Ability fires go out on their own after **5 s**, since fire doesn't burn out on this server.

## 4.19 – Abilities vs. monsters
- **All ability damage does 1.5×** against easy monsters (zombies, husks, skeletons, strays, boggeds, spiders, creepers…). The server currently has it at 1.8×.
- The **Abyssal Bubble** now drowns **every monster**, undead and sea monsters included.

## 4.18 – Abyssal Bubble (new Water active)
- **Hold** the key: a 5-block bubble follows you (you walk slower) and players and mobs inside run out of air and drown.
- **Skill check:** your camera shakes harder the longer you hold. If your crosshair drifts too far from where you started, the bubble breaks. Up to 10 s.
- **4.18.1:** Aim HUD with a target ring where you started, the allowed zone around it, a guide line back, and an edge arrow when the target is off screen.
- **4.18.2:** The bubble is much more visible: a dense shell, spinning rings, glow, and a rim on the ground.
- **Shockwave** and **Healing Tide** got new effects so they're easy to tell apart (a hard white slam vs. a soft teal wave).

## 4.17 – Fire Bending stance
- At **full charge**, a sound plays and the flame moves to your right hand at your side, held close to the body. Both arms reach for the flame while charging.
- **4.17.1:** Big bug fix round:
  - fire sight could kick players near large mob farms;
  - stuck poses after someone came back into view;
  - Turkish-language PCs broke Fire/Wind;
  - possible endless fall immunity after a Dash Dive;
  - a few config values that could crash the server.

## 4.16 – Fire Bending animations
- Arm animations for Fire Bending (reach while charging, thrust when firing), visible to everyone nearby. **Needs Player Animator** on every client from now on.

## 4.15 – Flame to the side
- The charged flame moves aside so your crosshair is clear; the shot still goes where you aim.

## 4.14 – Fire sight
- At full charge, every mob and player in front of you glows fire-orange, even through up to 5 blocks of wall. Only you see it.
- **4.14.1:** The held flame bursts on the first mob or player it touches (used up, cooldown starts).

## 4.13 – Fire Bending (new Fire active)
- Summon a flame that follows your look, charge it by swinging it around, then fire a fast shot. It hits harder up close, and the charge bar is shown on the HUD.
- **Fireball buff:** damage grows with distance flown (5 up close, up to 16).
- Pressing the key for an ability you haven't bought tells you to buy it in `/aura shop`.
- **4.13.1:** Fixed endless shot particles at max range and shots skipping close targets; the flame is held 3 blocks out.

## 4.12 – Ability shop
- Your aura's **passives are free**; its **actives are bought in `/aura shop`** (200 Aura, +50 per active you already own there).
- Bought actives stay yours if you roll that aura again later; the Rokaka Fruit refunds them.
- The HUD only shows actives you own.

## 4.11 – Wind rework + on/off switches
- **Wind:** Dash (with the dive), Super Wind Charge, Double Jump | Gale Rider, Featherfall.
- The dive is Wind-only now; Shadow's Dash is a plain dash.
- **`ABILITIES_ENABLED`:** every ability can be switched off server-wide.

## 4.10 – Dash Dive (Shadow at first, Wind-only since 4.11)
- Dash upward, then press Dash again 4+ blocks up to **dive down**: no fall damage, and a small shockwave in front of you on landing.
- **4.10.1:** Dash takes 20 s to recharge after a dive (normal Dash: 10 s).
