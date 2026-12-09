# Mage

> *"Magic was never a gift. It is a muscle, and the mage trains it every day."*
> *Its pillar was carved by apprentices, one rune per lesson, until it glowed on its own.*
> *The awakened hold a prism that splits light like a scholar splits hairs.*
>
> The keeper of the Awakening Altar (`/aura altar lore mage`)

Rollable since 5.80.0 (`MAGE_ROLLABLE` in `aurapoints-mage.json`). Admins can also hand it out with `/aura setaura <player> mage`.

**Role:** spellcaster. No cooldowns: every spell spends **mana**. The default kit is the Apprentice's: weak on purpose. The power comes from training your mana and, later, from the branch you pick.

| | |
|---|---|
| Keys | Ability 1: **Arcane Ray**, 2: **Arcane Barrier**, 3: **Arcane Orb** (right-click with the staff: **Arcane Bolt**) |
| Passives | Focus |
| Ultimate | **Last Prism** |
| Branches (Mastery V) | [**Healer**](#healer-branch), [**Chronomancer**](#chronomancer-branch), [**Warden**](#warden-branch); more coming one per update (protection, summoning and more) |
| Handheld | the **Apprentice Staff** (right-click = Arcane Bolt; needed for the keys) |
| Strong against | nobody |
| Weak against | nobody |
| Reaction mark | none |

## Mana
- A pool of mana instead of cooldowns, shown as a blue bar under your ability slots with your **mana level**. A slot you can't pay for fills blue up to its cost.
- Mana flows back a few points a second, starting a moment after your last spell.
- **Focus** *(passive)*: sneak to focus. Mana flows back twice as fast and starts sooner after a spell (1 s instead of 2).
- **Mana levels**: hits and kills with your spells, the mana you spend and focusing all give mana XP. Every level makes the pool bigger and the regen faster.
- **Mana wisps**: a mob killed near a Mage may leave a little spirit flame behind. Walk close and it flies into you: mana and a bit of XP.
- No sneak or hold-for-power casts: Mage keys are tap or hold only.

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
A support kit, paid in mana like the rest of the Mage. Pick it at Mastery V (`/aura branch`, or the Aura Book); the new spells are yours free. `/aura branch default` brings back the Apprentice's spells. The first pick is free, every switch after it costs Aura.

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
| **Time Skip** (key 1) | You step out of time: +40% speed and +30% attack speed, and every enemy within 16 blocks (and their arrows) slows by 60%. Tap: 1.5 s. Hold: as long as you hold, up to 5 s (mana drains while it runs). The price: spells cost **double** while it runs, only one critical hit counts every 3 s (others land as normal hits), and when it ends you are slowed for 3 s (5 s after a full hold). Each use fills your **strain** (the mana bar's edge: amber, red past half); 10 s of skipping fills it and it empties over 40 s. Past half your screen glitches; **from 80% strain on it hurts you 2 hearts a second, and it can kill**. With cooldowns off (`/aura cooldowns off` or the arena's free cooldowns) there is no wear: no strain and no slow after. | 10, then 6 a second |
| **Delay** (key 2, tap) | For 2 s, every hit you take is held back and lands 3 s later, one by one. Use it to spread a burst out, or to get a heal in first. Falling into the void is never held back. | 15 |
| **Rewind** (key 2, hold) | You run backwards along the last 3 s of your path, twice as fast as you came (so 1.5 s at most). Where you let go your health goes back toward what it was then, by up to 3 hearts (never lower). Delayed hits still land. | 12, then 8 a second |
| **Tempo Field** (key 3, tap) | A slow-time bubble at the spot you aim at (up to 16 blocks): 5 blocks wide for 6 s, enemies and projectiles inside slowed by 60%. | 16 |
| **Haste Field** (key 3, hold) | Let go to set it at your feet: 6 blocks around for 8 s, you and your friends inside move 20% faster, running ability cooldowns tick 30% faster (not Ultimates) and Mage friends regain mana 1.3 times as fast. | 20 |
| **Stopped Clock** (Ultimate) | You strike the pose and wind the clock for 1.2 s (its face spreads out round you, the ticks come faster; stunned or frozen meanwhile, it fizzles). Then the clock stops for everything within 12 blocks for 4 s: enemies freeze in place (players: slowed by 80%; bosses: halved). Hits on a frozen enemy are stored and land as one hit when time runs again (up to 15 hearts each). 300 s cooldown. | 40 |

- **Dilation** *(passive)*: a spell that lands on a slowed or stopped target gives a quarter of its mana back.

Options (Aura Points client settings): **Time Skip screen** (the tint and the strain glitch; reduced motion keeps a still red rim), **Time Skip afterimages** (the coloured copies trailing anyone in a Time Skip), **Own afterimages in first person** (off by default; images close to your camera or in the middle of your view are left out) and **Time Skip muffle** (the world sounds slow and muffled while you skip).

The Apprentice chains (Overload, Retort) use spells the Chronomancer doesn't have.

## Warden branch
The team's tank: hold enemies on you, block for your friends and take their hits. Picked and switched like the Healer.

| | |
|---|---|
| Keys | Ability 1: **War Cry**, 2: **Rune Wall** (hold: **Slateskin**), 3: **Rune Boulder** (hold: **Rune Slam**) (right-click with the whip: **Rune Whip**) |
| Passives | Focus, Stone Tithe |
| Ultimate | **Aegis** |
| Handheld | the **Rune Whip** (a rune chain in place of the staff; your staff changes by itself). Rune Wall, Rune Boulder and Rune Slam need it |

**Taunted** mobs go for you instead of your friends, as long as you stay within 32 blocks.

The numbers below are the defaults (`MAGE_WARDEN_*` in the config).

| Spell | What it does | Mana |
|---|---|---|
| **Rune Whip** (right-click) | Tap: a chain lashes out up to 10 blocks, deals 1 heart and **shackles** the target for 3 s: it can't get further than 8 blocks from you, and a mob is taunted for 4 s. Hold: **Drag**, 1.5 hearts and the target is yanked to your feet (bosses are only taunted). | 6 |
| **War Cry** (key 1) | Tap: a roar that taunts every mob within 10 blocks for 5 s. Hold to keep roaring, up to 4 s (mana drains): the mobs stay taunted and friends within 8 blocks get Resistance I. | 10, then 5 a second |
| **Rune Wall** (key 2, tap) | A wall of rune plates 5 wide and 3 high rises where you aim (up to 6 blocks away) for 6 s. Shots die in it and enemies can't pass. | 14 |
| **Slateskin** (key 2, hold) | Your skin turns to slate for as long as you hold, up to 4 s: nothing can hurt you (except the void), mobs within 10 blocks go for you, but you are 70% slower, can't sprint and can't cast. When it ends the slate cracks off and hits enemies within 4 blocks: 1 heart plus a quarter of what it soaked (up to 4 hearts), and pushes them back. 2 s before the next one. | 8, then a drain that grows (4 to 12 a second) |
| **Rune Boulder** (key 3, tap) | A rune-carved boulder flies where you aim (up to 24 blocks): 1.5 hearts and the target is **staggered**, half a second of no attacks, no bow and no held spell, then a short slow. A hit player's view swims for 3 s. | 10 |
| **Rune Slam** (key 3, hold) | Hold and let go to slam the ground: enemies within 5 blocks take 1 heart, are pushed back and slowed for 3 s. | 16 |
| **Aegis** (Ultimate) | For 8 s every hit on a friend within 12 blocks comes to you instead, at half its size (it can kill you). When it ends, a shockwave within 8 blocks deals half of all you took for them (up to 10 hearts). 300 s cooldown. | 40 |

- **Stone Tithe** *(passive)*: damage you block pays you mana: Slateskin, Aegis and shots stopped by your Rune Wall give half a mana per point of damage, up to 6 a second.

Options (Aura Points client settings): **Slateskin screen** (a stone-grey rim while it holds), **Rune Boulder daze** (the blur and sway when a Rune Boulder hits you; off: only a dark rim) and the **whip light** colour for shader packs (`/stafflight`).

The Apprentice chains (Overload, Retort) use spells the Warden doesn't have.

---

[← back to all auras](overview.md)
