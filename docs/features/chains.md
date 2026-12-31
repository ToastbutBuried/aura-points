# Ability chains

Use one ability, then a second one soon after, and the second **hits harder and adds an effect**: a slow, poison, burn, a heal, a cooldown refund ... Each aura has its own chains, shown on the abilities in the Aura Book (in gold).

| Aura | Chain | Link | Effect |
|---|---|---|---|
| Shadow | Shade Step | Vanish > Dash | speed |
| Shadow | Slip Away | Dash > Vanish | cooldown refund |
| Dark | Collapse | Void Pull > Null Orb | slow |
| Dark | Rift Snare | Rift Step > Void Pull | weaken |
| Water | Undertow | Shockwave > Abyssal Bubble | wet |
| Water | Riptide | Healing Tide > Shockwave | heal |
| Fire | Stoked | Fire Bending > Fireball | ignite |
| Fire | Backdraft | Fireball > Heat Wave | extra damage |
| Fire (Trigger) | Exact Change | Loose Change > Click | with the coin still in the air: a harder, wider blast |
| Fire (Trigger) | Look Over Here | Warm Spot > Seeker | the Seeker is faster and hits harder |
| Wind | Slipstream | Dash > Super Wind Charge | knock up |
| Wind | Tailspin | Super Wind Charge > Dash | cooldown refund |
| Frost | Black Ice | Frost Path > Ice Spike | chill |
| Frost | Cold Snap | Ice Spike > Frost Path | cooldown refund |
| Frost (Skater) | Clean Sweep | Slick > Skate Slash | extra damage to enemies on your Slick |
| Frost (Skater) | Drop In | Ramp > Skate Slash | in the air: slam down on everyone below |
| Verdant | Snare | Vine Hook > Entanglement | slow |
| Verdant | Ambush Bite | Entanglement > Verdant Viper | poison |
| Verdant (Spore) | Spore Rain | Bounce Cap > Puffball, thrown in the air | a wider cloud |
| Verdant (Spore) | Harvest | Sprout > Pop | they burst harder |
| Thunder | Overcharge | Thunderbolt > Chidori | charged |
| Thunder | Arc Return | Chidori > Thunderbolt | cooldown refund |
| Thunder (Flash) | Full Circle | Fan > Circuit | the cuts hit harder |
| Thunder (Flash) | Bait | Switch > Recall | the knives hit harder on their way back |
| Earth | Skyfall | Pillar Lift > Boulder Toss | slow |
| Earth | Aftershock | Boulder Toss > Quake | knock up |
| Earth (Ironbound) | Iron Rain | Iron Grip > Shard Volley | weaken |
| Earth (Ironbound) | Skewer | Shackle > Iron Lance | slow |
| Light | Focused Light | Solar Flash > Prism Beam | weaken |
| Light | Afterglow | Radiant Pulse > Solar Flash | heal |
| Light (Incandescent) | Forged | Call Fire > Kindle | the fire you caught goes into your blade |
| Light (Incandescent) | Shooting Star | Streak > Long Blade | the sweep out of the dash hits harder |
| Blood | Blood Price | Crimson Sacrifice > Hemorrhage | lifesteal |
| Blood | Open Vein | Hemorrhage > Blood Tether | weaken |
| Sand | Shatterglass | Tomb > Glass Spear | the spear breaks the Tomb and hits much harder |
| Sand | Landslide | Quicksand > Dune Wave | slow |
| Spirit | Out of Body | Leave Body > Soul Punch | the punch hits harder |
| Spirit | Jump Scare | Haunt > Last Kill | the ghost hits harder |
| Redstone | Running Start | Kick-Off > Piston Fist | the punch hits harder |
| Redstone | Scrapyard | Sticky Fist > Volley | the bolts hit harder |
| Gravity | Drop Shot | Shift > Wrong Way | the fall hits harder |
| Gravity | Full Orbit | Flyby > Return | the shots hit harder |
| Resonance | Echo Crush | Sonic Blossom > Abyssal Grasp | weaken |
| Resonance | Attuned | Listening Tree > Sonic Blossom | cooldown refund |

These are the defaults. Server owners edit them in `config/aurapoints-chains.json` (see the [configuration reference](../reference/configuration.md#chains)). Bonuses are capped so stacked chains cannot run away (`CHAINS_MAX_BONUS`, `CHAINS_STACK_CAP`).

[← docs index](../README.md)
