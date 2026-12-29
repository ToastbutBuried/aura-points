# Arcane

*Called Mage until 5.94.0. Commands, scoreboards and datapacks still use the id `mage`; commands take `arcane` too.*

> *"Magic was never a gift. It is a muscle, and the mage trains it every day."*
> *Its crystal was carved by apprentices, one rune per lesson, until it glowed on its own.*
> *The awakened hold a prism that splits light like a scholar splits hairs.*
>
> The keeper of the Awakening Altar (`/aura altar lore mage`)

**Rollable** since 5.80.0: `/aura roll` and rerolls can land on it (`MAGE_ROLLABLE`; admins can turn it off again). Admins can also hand it out with `/aura setaura <player> mage`.

**Role:** spellcaster. No cooldowns: every spell spends **mana**. The default kit is the Apprentice's: weak on purpose. The power comes from training your mana and, later, from the branch you pick.

| | |
|---|---|
| Keys | Ability 1: **Arcane Ray**, 2: **Arcane Barrier**, 3: **Arcane Orb** (right-click with the staff: **Arcane Bolt**) |
| Passives | Focus |
| Ultimate | **Last Prism** |
| Branches (Mastery V) | [**Healer**](#healer-branch), [**Chronomancer**](#chronomancer-branch), **Warden**, **Black Mage**, **Elementalist**, **Summoner**, [**Blood Mage**](#blood-mage-branch) |
| Handheld | the **Apprentice Staff** (right-click = Arcane Bolt; needed for the keys) |
| Strong against | nobody |
| Weak against | nobody |
| Reaction mark | none |

## Mana
- A pool of mana instead of cooldowns, shown as a blue bar under your ability slots with your **mana level**. A slot you can't pay for fills blue up to its cost.
- Mana flows back a few points a second, starting a moment after your last spell.
- **Focus** *(passive)*: sneak to focus. Mana flows back twice as fast and starts sooner after a spell (1 s instead of 2).
- **Mana levels**: hits and kills with your spells, the mana you spend and focusing all give mana XP. Every level makes the pool bigger and the regen faster.
- **Mana wisps**: a mob killed near an Arcane player may leave a little spirit flame behind. Walk close and it flies into you: mana and a bit of XP.
- No sneak or hold-for-power casts: Arcane keys are tap or hold only.

## Abilities
- **Arcane Ray**: a beam of light falls from the sky onto the enemy you aim at. Hold the key: a ritual circle marks the spot on the ground and grows while mana drains; let go and a far bigger beam hits everything inside it.
- **Arcane Bolt** (right-click with the staff, free with the aura): Tap: a quick shock that locks onto what you look at. Hold to charge it (mana drains while you hold): a lone target takes a big hit; with others close by it chains to up to three of them and the damage is shared evenly.
- **Arcane Barrier**: runes close around you: a few hearts of shield for some seconds or until it breaks.
- **Arcane Orb**: hold the key: you raise your staff and a glowing orb forms over its head, pulling motes of light into itself and growing (mana drains while it grows). Let go to fire it: bigger orb, bigger burst.

Lost your staff? `/aura wand` gives a new one. With `/aura cooldowns off` (and in the Training Hall) mana is infinite.

## Chains ([how chains work](../features/chains.md))
- **Overload**: Arcane Ray, then Arcane Orb: the orb hits harder and slows.
- **Retort**: Arcane Barrier, then Arcane Ray: the ray hits harder and weakens.

## Ultimate: Last Prism
Hold the Ultimate key: you put the staff away and raise the Last Prism (a nod to Terraria). Six rainbow beams fan out and spiral inward until they merge into one thick beam that hits three times as hard. Your aim turns slowly while you channel and the mana it eats rises as the beams close in; it ends when you let go or run dry. No cooldown.

## Healer branch
A support kit, paid in mana like the rest of Arcane. Pick it at Mastery V (`/aura branch`, or the Aura Book); the new spells are yours free. `/aura branch default` brings back the Apprentice's spells. The first pick is free, every switch after it costs Aura.

| | |
|---|---|
| Keys | Ability 1: **Purify**, 2: **Spirit Tether**, 3: **Bloom Orb** (right-click with the staff: **Mending Bolt**) |
| Passives | Focus, Overflow |
| Ultimate | **Sanctum** |
| Handheld | the Healer's staff (birch with a green gem in a gold setting; your staff changes by itself) |

**Rules for the whole kit:** friends are other players. Heals on yourself count half. Undead take double from Healer spells. Look at your feet to cast on yourself. In arena PvP (duels, Free-for-All, King of the Hill, the Spar Pit) parties and teams don't count; in Wave Survival everyone is a friend.

The numbers below are the defaults (`MAGE_HEALER_*` in the config).

| Spell | What it does | Mana |
|---|---|---|
| **Mending Bolt** (right-click) | A green-gold wisp locks onto what you look at: a friend heals 2 hearts, an enemy takes 1. Hold to charge it: 5 hearts on a friend (2 to friends around them), or 2 hearts of damage to an enemy. | 8 |
| **Purify** (key 1) | A pulse 5 blocks around you takes poison, wither, slowness, weakness, blindness, darkness, mining fatigue, hunger, nausea and fire off you and your friends, and gives a little Regeneration. Frozen, stunned or nulled friends are freed (with a moment of Slowness or Weakness after) and rooted ones get help breaking out. Hold to widen it up to 9 blocks and add Resistance. | 12 |
| **Spirit Tether** (key 2) | Links you to the friend you look at for 10 s: you share damage half and half (30% for hits from players), each of you gets half of the other's heals, and their hits give you mana. Once, when they drop to 3 hearts, they are pulled to you. Hold and sweep to link up to 3 friends (each extra link is a little weaker, and there is no rescue pull). It breaks beyond 16 blocks; press again to cut it. | 15, +8 per extra link |
| **Bloom Orb** (key 3) | Hold to grow a golden sphere, let go to throw it. It bursts into a heal of 1.5 to 5 hearts for friends within 1.5 to 4 blocks and stings enemies. Fully grown, it leaves 3 seeds of life that each heal the most hurt friend nearby. | 10, more while it grows |
| **Sanctum** (Ultimate) | A dome of 8 blocks radius where you stand, for 8 s: friends inside heal 1 heart a second and take 30% less damage, enemy projectiles from outside fizzle on it, and undead inside burn. 300 s cooldown. | 45 |

- **Overflow** *(passive)*: healing past full health becomes absorption (up to 4 hearts) that fades after 10 s. Healing others trains your mana.

The Apprentice chains (Overload, Retort) use spells the Healer doesn't have.

## Chronomancer branch
Control through time: slow your enemies, speed yourself and your friends, hold damage back and stop the clock. Picked and switched like the Healer.

| | |
|---|---|
| Keys | Ability 1: **Time Skip**, 2: **Delay** (hold: **Rewind**), 3: **Tempo Field** (hold: **Haste Field**) (right-click with the staff: **Chrono Bolt**) |
| Passives | Focus, Dilation |
| Ultimate | **Stopped Clock** |
| Handheld | the Chronomancer's staff (brass with a floating hourglass; your staff changes by itself) |

**Slowed** means slower in everything: walking, jumping, flying, attacking (a mob's whole brain runs slower) and projectiles in the air. **Stopped** means frozen in place. Players are never stopped: at worst they move at a fifth of their speed. Bosses are only ever slowed, never stopped.

The numbers below are the defaults (`MAGE_CHRONO_*` in the config).

| Spell | What it does | Mana |
|---|---|---|
| **Chrono Bolt** (right-click) | A brass bolt locks onto what you look at: 1.5 hearts and the target is slowed by 40% for 3 s. Hold to charge it into **Stasis**: 2 hearts and the target stops for 2 s (players: slowed by 80%; bosses: only the slow). | 8 |
| **Time Skip** (key 1) | You step out of time: you move at your normal speed, and every enemy within 16 blocks (and their arrows) slows to 15% speed. Tap: 1.5 s. Hold: as long as you hold, up to 5 s (mana drains while it runs). The price: spells cost **double** while it runs, only one critical hit counts every 3 s (others land as normal hits), and when it ends you are slowed for 3 s (5 s after a full hold). Each use fills your **strain** (the mana bar's edge: amber, red past half); 10 s of skipping fills it and it empties over 40 s. Past half your screen glitches; **from 80% strain on it hurts you 2 hearts a second, and it can kill**. With cooldowns off (`/aura cooldowns off` or the arena's free cooldowns) there is no wear (no strain, no slow after) and no time limit: you can stay in it for as long as you hold. | 10, then 6 a second |
| **Delay** (key 2, tap) | For 2 s, every hit you take is held back and lands 3 s later, one by one. Use it to spread a burst out, or to get a heal in first. Falling into the void is never held back. | 15 |
| **Rewind** (key 2, hold) | You run backwards along the last 3 s of your path, twice as fast as you came (so 1.5 s at most). Where you let go your health goes back toward what it was then, by up to 3 hearts (never lower). Delayed hits still land. | 12, then 8 a second |
| **Tempo Field** (key 3, tap) | A slow-time bubble at the spot you aim at (up to 16 blocks): 5 blocks wide for 6 s, enemies and projectiles inside slowed by 60%. | 16 |
| **Haste Field** (key 3, hold) | Let go to set it at your feet: 6 blocks around for 8 s, you and your friends inside move 20% faster, running ability cooldowns tick 30% faster (not Ultimates) and Arcane friends regain mana 1.3 times as fast. | 20 |
| **Stopped Clock** (Ultimate) | You strike the pose and wind the clock for 1.2 s (its face spreads out round you, the ticks come faster; stunned or frozen meanwhile, it fizzles). Then the clock stops for everything within 12 blocks for 4 s: enemies freeze in place (players: slowed by 80%; bosses: halved). Hits on a frozen enemy are stored and land as one hit when time runs again (up to 15 hearts each). 300 s cooldown. | 40 |

- **Dilation** *(passive)*: a spell that lands on a slowed or stopped target gives a quarter of its mana back.

Options (Aura Points client settings): **Time Skip screen** (the tint and the strain glitch; reduced motion keeps a still red rim), **Time Skip afterimages** (the coloured copies trailing anyone in a Time Skip), **Own afterimages in first person** (off by default; images close to your camera or in the middle of your view are left out) and **Time Skip muffle** (the world sounds slow and muffled while you skip).

The Apprentice chains (Overload, Retort) use spells the Chronomancer doesn't have.

## Blood Mage branch
Health is the currency: your bolt costs health instead of mana, and when the mana runs out your other spells take the rest from your health. Picked and switched like the Healer.

| | |
|---|---|
| Keys | Ability 1: **Blood Boil**, 2: **Blood Ward**, 3: **Blood Pact** (right-click with the staff: **Blood Lance**) |
| Passives | Focus, Last Drop |
| Ultimate | **Borrowed Time** |
| Handheld | the Blood Staff (your staff changes by itself) |

**Paying with health:** every missing 5 mana costs 1 health (half a heart). A spell never takes you below 1 heart; if it would, it doesn't fire.

The numbers below are the defaults (`MAGE_BLOOD_*` in the config). Damage is before Last Drop; mobs take more, as from every ability.

| Spell | What it does | Cost |
|---|---|---|
| **Blood Lance** (right-click) | A lance of blood at what you look at: 2 hearts. Hold to pour in more health, up to 5.5 hearts. | half a heart, more while you hold |
| **Blood Boil** (key 1) | Makes an enemy's blood boil for 2.5 s. If they move more than 4 blocks in that time (1.5 for mobs; walking, jumping, falling and being pushed all count; the first half second is free), it bursts at once: 3 hearts to them and 2 to enemies within 3 blocks. If they hold still, there is no burst and they only take 1.5 hearts. Purify stops it. | 14 mana |
| **Blood Ward** (key 2) | Red crystals circle you for 3 s. An enemy's hit does no damage meanwhile and heals you for half of it instead (3 hearts a hit, 5 in all at most, then the ward breaks), with a bit of saturation. If nobody hits you, you get nothing. Again after 15 s. | 20 mana |
| **Blood Pact** (key 3) | Ties you to a friend or an enemy for 5 s: health flows from whoever has the bigger share left to the other. Press again to cut it. | 18 mana |
| **Borrowed Time** (Ultimate) | For 5 s nothing hurts you, but every hit is written down. Damage you deal pays off half of its amount. What is left is taken at the end, and it can kill you. | 40 mana |

- **Last Drop** *(passive)*: the less health you have, the harder your spells hit, up to 40% more.

## Knowing what hit you
When an Arcane player's spell sticks to you (a hex, a slow, a shackle, boiling blood and so on), its name shows under your crosshair with a bar for the time left, and the edge of your screen takes its colour. Turn it off with **Spells on you** in the client settings.

---

[← back to all auras](overview.md)
