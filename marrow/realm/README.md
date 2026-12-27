# ic_realm

Nations, policies, relations and the rest of the realm. Pure data and rules: no Minecraft
classes, no blocks, entities, path finding, drawing, sounds or screens. Tables and proof rows are
written by `tools/dump/RealmOracle.java` on the VPS; rows live in `ic/data/oracle/realm_*.tsv`
and tables in `ic/data/realm/` (read-only tables for law, regions, business and security live in
their shared `ic/data/<area>/` folders) and are checked by `ic/tools/proof.ps1 realm`.

## Shared data owners

| Package | Data it owns | What `ic_realm` uses from it |
|---|---|---|
| `ic_core` | tables, clock, `Rng`, versioned save bytes, exact `sin/cos/atan2/pow/sqrt` | all tables, deterministic draws, save/load and exact floats |
| `ic_people` | residents and NPC identities, roles, names, skins, groups, talk lines, schedules, hired workers, shift whistles (`Routines`/`Whistle` port) | soldiers/quartermasters are spawned by the host from people role/name rules; realm stores only nation/role/spot specs; `ic_people.shift_*` owns 06:00/14:00/22:00 whistle slots and shift-change gates |
| `ic_market` | accounts, balances, deposits, charges, prices, shops, stock, licences, contracts, orders, news feed state/templates | every realm payment/reward goes through `Market.charge`/`deposit`/`pay`; realm keeps no balances, item stock or story feed. Market owns `news_post` dedup/retention and `news_market_day`; realm builds event stories into that feed (`news_*.blood`) |
| `ic_site` | captured structure pack, plans, districts, property, claims, chunk gates, roads, placement, lamps/window rules, terrain/blocks, compact `natmap` decode and map queries | planned capital/estate/outpost/town/front/hideout geometry, station/site lots, territory/safe-radius inputs, build delegation, map/nation lookup. `ic_site` owns `MiniMap`, `NationMapData`, `NationsBiomeSource`, `MapHeightFunction`, `MapCommands`, `StructureScan` through its `natmap`/map APIs; realm adds no duplicate code there |
| `ic_fight` | guns, ammo, projectiles, armour, turrets, guards, alarms, heist doors/guards/loot/restock | realm supplies nation, policy, relation, standing and `hostile_to`/provoke decisions and owns the wanted level (`wanted.blood`); group 8 uses `ic_fight.dmg_gun`/`Gaussian`; group 14 delegates vault, guard and loot rules to fight |
| `ic_work` / `ic_move` | machines/jobs/CNC/power/oil/robots/printing jobs; vehicles/ships/rail motion | hooks/inputs passed by the host; realm owns the nation-side rules and freight/travel decisions |

**Proof status (25 Dec, 0.3.8):** groups 1 to 9, 12, soldiers and the casino games are compared with rows from the original. In group 12 the wanted level fading over time, frisks of riders with escorts, and a roadblock with no room are only tested by hand. In group 13 the crime groups, stashes, fences, jobs, tips, launderer and courier follow 7,900 rows; who gets attacked, a made man's tips, loot at a fence desk, street events, stash site plans and the Ledger's people are not in them. Groups 10, 11 (except market), 14 and 16 to 21 are tested only against values typed by hand. They are NOT proven until oracle rows exist, whatever the table says.

## Rule groups (dependencies first)

| Group | Original sources | Rules in `ic_realm` | Not rules (elsewhere) | Status |
|---|---|---|---|---|
| 1. Nations, policies and leaders | `factions/Nation.java`, `NewNations.java`, `Policy.java`, `Diplo.pol/taxMul/provokeTicks/hostileBelow/hasCurfew/curfewFine/sellsToBoth` | nation record fields, short names, rival/coastal, policy fields, tax multiplier, provoke ticks, hostile-below threshold, curfew flag/fine, sells-to-both | chat colours/rendering, company registration, entity names | Done |
| 2. Relations, truces and diplomacy state | `factions/Diplo.java` (`key`, `baseline`, `relation`, `setRel`, `addRel`, `truce`, `warLimit`, `reason`, `Rel` fields), `FactionData.warA/warB/atWar/warBetween/enemyOf` | keyed relation overrides, baseline table, clamp/add, truces, war limits, war pair/enemy queries, per-player missions and reason lists (max 5 newest first), versioned save | packets, NBT, client screens, world events | Done |
| 3. Standing and Dust Reckoning standing | `FactionData.getStanding/addStanding/setStanding`, `Factions.addStanding`, `Diplo.extraStanding/reason` | per-player standing per nation, defaults/start standing, dust default -40, clamp -100..100, reason text, action-bar message | command sender, player entity | Done |
| 4. Territory, hostility and law | `FactionData.territoryAt`, `Factions.hostileTo/provoke/gunLaw/domestic`, `Diplo.sanctioned`, `FactionData.sites` | safe radius, capital/outpost territory radius, map-mode delegation, provoke expiry, hostile threshold, gun-law warnings/fines/provoke, curfew warnings/fines, Tarnfell-papers checks, sanctions query; market-paid fines | block scans, player inventory queries, patrol spawning, world time, wanted stars/guards/alarms (`ic_fight`) | Done |
| 5. Quartermaster contracts and diplomatic actions | `Diplomacy.java`, `Diplo.request/gift/letter/trade/truce/finance/rumour/falseflag/smuggle/crate` data | seeded contract offers (supply/arms/ammo/citizen/war), reward/unit formulas, contract delivery, action costs/cooldowns/standing/relation deltas, letter missions, naval contracts/sunk, smuggle destinations/crate deadlines/delivery | item stacks, GUI pages, mission delivery travel, news writes | Done |
| 6. Embassy, citizenship and supply agreements | `Embassy.java`, `Diplo.perks` | citizenship prices/limits/perks, buy/renounce/revocation, daily gift/env/part/favour caps, envoy deals/parts/favours, agreement start/deliver/cancel/miss/sync rules; all payments/fees through market | player inventory, held-item actions, calendar notifications, screen layout | Done |
| 7. Wars, drift and world step | `Diplo.worldStep/warLimit/statement`, `Factions.startWar/pickPair/wars/atWar` | relation drift, random statements, low-relation war declaration, war duration, truce offers, ceasefire by finance, last-war state; full seeded runs compared day by day | random entity caravans/fleets, news writes, server tick scheduling | Done |
| 8. Soldiers, patrols, skirmishes and shore batteries | `Soldier.java`, `Factions.skirmishes/squad/patrol`, `ShoreBattery.java`, `Factions.shipSunk/vehicleStolen` | rank/role prefixes, armed/health, target/hostility choices, rifle damage/cooldown/spread/LOS/range, patrol route step/refresh, squad counts, skirmish conditions, contraband patrol, sink/theft standing/provoke deltas, battery targeting/facing/damage/period/offset | entity AI/pathfinding, ray cast, particles/sounds, projectile damage, block entities | Done |
| 9. Nation shops, taxes and desert market | `Factions.sellFactor/buyFactor/shopFactor/openMarket/openShop`, `desert/Market.java` (`h`, `left`, seller/buyer factors, stock caps, sayings) | per-nation sell/buy/shop factor rules, tax application, shop access gate, daily trade standing, desert price/quantity hashes, daily sold caps, fence/arms buyer rules, folk sayings | item stacks, shop screens, delivery inventory, trade GUI | Done |
| 10. Settlement planning and roads | `Factions` planner/place/seaward, `Spots`, `SiteCheck`, `Towns`, `Roads`, `Estate`, `MapSites` | spot local rotation, spacing/gap/euclidean rules, cell-grid wet/range/slope/cost score, candidate safe/dry/coastal checks, capital/town/rung candidate geometry, estate/capital/outpost/town spacing, stored planned sites, site sizes (`site_side`); block/template placement, terrain scans and road building stay in `ic_site` | block placing, chunk loading, structure templates, tile transform, claims | Done |
| 11. Desert Reckoning | `desert/Desert.java`, `DesertData.java`, `Layout.java`, `Bld.java`, `Ents.java`, `Pen.java`, `Temper.java`, `Raids.java` | site identity/name/market/radius/cap seed rules, market temper marks/peace/aim/colour/vehicle/open-dealing triggers and cooling, war-nation switch/enemy weighting, raid warning/start/cleanup/early-wipe/win rules, raider bounty and peace reward, site discovery; block layout/drawing and entity AI stay host/site | world block drawing, entity spawning/AI, particles/sounds, shop menu | Done |
| 12. Wanted level, police, arrest and stations | `security/Wanted.java`, `law/*.java` | `wanted.blood`: stars, fading, sirens state. `police.blood`: the chase as `PoliceOrder` values for whoever drives cars, helicopters and officers; arrest, cells, bail, bribes, breakouts, lockpick, drill, taser, station tries. `frisk.blood`: stop and search | entity AI, block placement, shooting, screens; station queue, restock and board placement still to port | Done, see proof status |
| 13. Gangs, crime, fences and stash houses | `crime/Crime.java`, `CrimeData.java`, `Events.java`, `Camp.java`, `Insurgent.java`, `Jewelry.java`, `Shops.java`, `LootSpots.java`, `LedgerJobs.java`, `Hot.java`, `underworld/Underworld.java`, `Fac.java`, `UwData.java`, `Sites.java`, `Fences.java`, `StashCrateBlock.java` | six gangs/wants/tiers/standing clamp + ledger rep bonus, heat 0..100/decay/warn threshold, fence unit rates/own-goods penalty/refusal/standing gain/job pay, hot goods values/roll, jewelry values/fence 70%, stash site plans/crates/restock/crack outcomes/discovery tick, crime event schedules/kind odds/actors/cleanup, job state | entity AI/models/particles, site builders, inventory item actions, UI screens | Done |
| 14. Heists and vault sites | `heists/Heists.java`, `HeistData.java`, `Jobs.java`, `Casinos.java`, `CasinoVault.java`, `Design.java`, `Lots.java`, `Banks.java`, `Parts.java`, `HBlocks.java`, `HCommands.java`, `HConfig.java` | bank/casino design tables, branch port titles, site keys, capital/casino/branch search stages/passes/radius/slope/wait, job rotation/centred placement/footprint/seed/slices, settlement queue, vault-key dedup, restock queue, guard replacement cooldown/safe radius; guard posts/loose guards/alarms/turrets/wanted/vault doors/loot/restock/SecItems/heist upgrades stay `ic_fight` README groups 7-8 | structure block generators, mesh/UI | Done |
| 15. Casino | `casino/Casino.java`, `CasinoBuilder.java`, `CasinoConfig.java`, `CasinoCrime.java`, `CasinoData.java`, `CasinoNet.java`, `Chips.java`, `GameBE.java`, `GameBlock.java`, `GameKind.java`, `Games.java`, `SignBE.java`, `SignBlock.java`, `VipGateBlock.java`, `FillerBlock.java` | exact slot/roulette/craps/blackjack/poker outcomes and schedules, chip buy/cashout ledger, jackpot growth/reset, table claim/leave/takeover, server-stop settle, daily loss/limit/VIP wager, game kind cells/dealer spots, till robbery/restock, staff death drops/restaff, config edge; all money flows via `ic_market`, wanted/alarms via callbacks/host | block shapes/models/screens/sounds/animations, entities | Done |
| 16. Travel and fast travel | `travel/Travel.java`, `core/CalmTeleport.java` | `/spawn`/`/back` start refusals/order, 5 s countdown/tick messages, move/wanted/vehicle/hurt cancel, back mark save/consume, cooldown (spawn-only), plaza spawn dest, travel logout clear; CalmTeleport move/wait/deadline/ready/command-clear/logout rules | chunk loading, entity teleport, sounds/screens, host world hooks | Done |
| 17. Freight show | `freight/Freight.java`, `Show.java`, `DockShow.java`, `Path.java`, `FreightCheck.java` | box counts, method/near-player gates, show merge/queue/limit/retry delay, waiting tick, speed/brake/top/blocked drive rules, arrival/end thresholds, unload trip math, whistle offset, dock lift pose/sounds, complaint cooldown | actual entity movement/nav physics, block displays, particles/sounds; quotes in `ic_market` | Done |
| 18. News | `news/News.java`, `NewsData.java`, `NewsConfig.java`, `NewsNet.java` | event builders for war/naval/sunk/vehicle theft/vault drill/robbery types/truck/contract/space/property/jackpot, exact headlines/details/keys/amounts, cumulative loot story merge, feed writes through `ic_market.news_post`; market owns feed retention/dedup/seen/market-day | screens/tablets/toasts (`ui`), network packets, chat formatting | Done |
| 19. Regional places, discovery, atlas and region traders | `regions/Regions.java`, `RegData.java`, `Places.java`, `RegionShops.java`, `Bazaar.java`, `Outposts.java`, `Industry.java`, `Build.java`, `Canvas.java`, `Kit.java`, `Gen.java`, `RStructure.java`, `RPiece.java`, `Pumpjack.java`; site-side `MiniMap`/map sources | nine place table queries, distance/compass/8-way track line, place add/knows/discover/near-discover messages, GPS range/cost/refund/track, rumor order/tip/message, region trader info and sell/buy factor parsing; builders/maps belong to `ic_site` | captured structure pack and map raster data in `ic_site`; worldgen JSON, block placement, rendered map textures, screens; `MiniMap`, `NationMapData`, `NationsBiomeSource`, `MapHeightFunction`, `MapCommands`, `StructureScan` delegated to `ic_site` `natmap`/map code | Done |
| 20. Server rules, rebuild queue and dealer restaffing | `rules/Rules.java`, `RulesConfig.java`, `RulesData.java`, `Rebuild.java`, `Dealers.java`, `RulesCommands.java`, `TownBreakCheck.java`, `FuelKeepCheck.java` | respawn protection/spare/lethal/attacker-clear, spawn-area rectangle, guard calm/attack warning, thief warning/arrest delay, death clear/forgiveness, death standing loss/floor, note alive/loss/respawn readiness, extra zones, site-side/zone/floor/natural/ore/ground/capture rules, rebuild place/capture/due sorted application, dealer needs/spot/free-step/scan/wait/force respawn | block metadata capture (host), world ticking/scheduling, commands output, particles/sounds | Done |
| 21. Store foods, store layout and printing registration | `stores/StoreFoods.java`, `stores/StoreBuilder.java` layout, `printing/Printing.java`, `PrintCommands.java`; tables `store_foods/store_prices/store_types/store_palettes` | store food nutrition/saturation/price/drink/speed effects, store type/name/palette lookups, printing item roles/prices, shop registration categories, seller factor, nation buy and buyer factors, contract pools; store layout plan already in `ic_people.buildings.store_plan`; work owns the 19 print/assembly jobs and PRINT machines | models/screens in `ui`/`mesh`; commands left out | Done |

## What of war is here, for `war`

These rules stay here until `war` asks to move them. All of them are plain rules: nothing here places, moves or shoots.

| What | Where | How to call it |
|---|---|---|
| Who is at war | `state.blood` | `realm.at_war()`, `realm.war_between(a, b)`; the pair is `war_a`, `war_b`, the last day `war_end` |
| Starting a war | `wars.blood` | `start_war(mut realm, tables, day, a, b, mut rng)`; two empty names pick a pair |
| Truces | `state.blood` | `realm.truce_active(a, b, day)`, `realm.set_truce(a, b, until)` |
| Drift, outbreaks and endings | `wars.blood`, `nation_pages.blood` | `Realm.world_minute` runs `Realm.world_step` each minute, writes the news and gives the lines everyone hears; `mod` already calls it, so do not call it again |
| War contracts, naval contracts, paying for a war | `diplomacy.blood` | the quartermaster's desk and the Nations app; `Realm.naval_contract`, `Realm.naval_sunk` |
| Sunk ships, stolen vehicles | `soldiers.blood` | `Realm.ship_sunk`, `Realm.vehicle_stolen`, both called by `mod` |
| Soldiers, squads, skirmishes, contraband patrols | `soldiers.blood` | `squad_plan`, `skirmish_plan`, `contraband_plan`, `soldier_*`; `mod/area_regions.blood` calls them, `fight` aims and shoots |
| Shore batteries | `soldiers.blood` | `battery_*`; nothing in the game calls them yet |

Not here: facilities and their repair, raids on a player's property with their warnings (`war/Threat`, `Warnings`), guard sites,
war supply, and `Diplo.playerWar`.

An area of `mod` changes what a nation thinks of a player only with `nation_standing(mut g, key, nation, change, why)`.

## Missing

- A hired courier who keeps 20% (the runner at 30% is there): staff of `people` have no such job yet.

- Dying at the hands of a nation costs no standing yet (`rule_death_standing`): `mod` cannot tell whose the killer is.
- A cell door left open when the server stops stays open. It waits for players in the doorway, not yet for animals and other mobs.

## Police, for `fight`

`fight` spawns, drives and arms every police unit. Realm decides who is chased, with what, and makes the arrest. In
`mod/area_realm.blood`; `player` is always the player in the game, and every call is safe for one who is not wanted.

| Call | When | What comes back |
|---|---|---|
| `police_orders(mut g, player, units)` | once a second for every player | `PoliceOrder`s for that player's squad; messages and news are already out. `units` is what is still alive: `cars` (vans too), `vans`, `heli`, `block_cars`, and `all` police in the world |
| `police_roadblock(mut g, player, built)` | after trying a `Roadblock` | nothing; the next one waits 70 s, or 5 s when there was no place |
| `police_saw(mut g, player)` | a unit sees the player | nothing; without it for 40 s the chase ends |
| `police_hit(mut g, player, amount, rifle)` | before every blow or shot at a player | `Hurts`: deal the damage; `Arrested`: done, stop attacking; `Spared`: do nothing, also for creative players, spectators, prisoners and the dead |
| `police_attacked(mut g, player, unit, destroyed)` | a player hurt or destroyed a unit | nothing; raises the stars |
| `arrest_player(mut g, player)` | officers stood over a stunned player for `CUFF_STEPS` within `CUFF_REACH_SQ` | true when the player is in a cell now; false when police leave them alone |

Every explosion goes to `cells_blown(mut g, by, dim, x, y, z)`: cell doors within 8 blocks open. `by` is the player behind it, or 0.

When a blow from inside the tick kills a player, call `player_died(mut g, player)` before it. All other deaths come by themselves.

A click on the desk officer opens the front desk (fines and bribes): `police_desk(mut g, player, dim, x, y, z)`.

Orders: `Car { van }` send one, a parked one within 170 blocks first, else from 62 to 100 blocks away; `Heli` the same (parked within
900 blocks, else 120 blocks away and 45 up); `HeliLeave`, `RoadblockLeave`, `AllLeave` retire them; `Roadblock` two cars across the
road 82 to 100 blocks ahead, barriers beside them, two officers 3.5 blocks behind, for 150 s. Stunning is `tase` in `police.blood`.

Where the original has officers:

| Place | Who |
|---|---|
| Station (`realm.police.stations`) | one desk officer at `desk`, unarmed and never chasing; nobody on patrol. Six parked vehicles at `bays`, the last one a van, and one helicopter at `pad`. Every 30 s, with a player within 110 blocks, up to two missing vehicles come back |
| Car after a player | two officers when it stops near the player, a van three |
| Roadblock | two officers |

Officers have 30 health and 6 armour, a taser and a baton. From a van at five stars they are SWAT: 44 health, 12 armour, a rifle. A station has four
cells. A field cell (`field` is set) has no desk, vehicles or pad. The stations of the map are handed over by
`know_stations` within a second after the world opens; an arrest goes to the nearest, however far. Worlds without the map get field cells.

## Alarms and vaults, for `fight` and `lab`

In `mod/area_realm_heists.blood`:

- `raise_alarm(mut g, at, player, radius, heist, least)`: every robbery, camera and siren calls this. It feeds
  `g.combat.fixtures.security` (sirens, guard waves) and gives the stars. `fight` turns the guards within `radius` against the player here.
- `vault_blown(mut g, by, at)`: `fight` calls it once for a breaching charge at a vault door or its frame.
  One charge does half the drilling; true when that opened the door.

## Vault doors

Rules in `realm/vault.blood`, the game part in `mod/area_realm_vault.blood`. A door is one `vault_door` with eight `vault_frame` blocks around it.

- Clamping a thermal drill on it takes 90 seconds without guards near it; each guard near the drill slows or undoes it. Sneak and click pulls
  the drill off and keeps the progress. From inside, a click opens the door.
- The way through is free at once; the model swings for `SWING_TICKS`.
- Its blocks show nothing: `show_vault` puts `render`'s model `vault_door` on the scene. Every door is in `HeistState.vaults`, untouched ones too.
  A player's door gets there by itself. **Whoever builds one with a building calls `realm_stands(mut g, dim, x, y, z, state)`**, or nobody
  sees it before it is clicked. The same call makes the casino games of a building playable.
- For the model: `vault_look(g, at)` gives how far the door stands open (0 to 1), whether a drill is on it and how far it has cut.
  `ic_realm.drill_point` is the exact point of the drill.
- `vault_frame` has a state `open` that the original's block does not have: the original asks the door for the frame's shape, we cannot.
  `tools/dump/gen_tables.py` adds it.

## Everything that can be robbed

One row per target in `realm/robbery.blood` (`marks()`): how it opens, stars, alarm, loot, what the block shows while full and robbed.
`mod/area_realm_heists.blood` does the rest for all of them: `robbery_use` (the click), `robbery_tick` (cutting and refilling), `rob` (loot,
paper, alarm). A new target that is a block is a new row, its loot in `Haul.roll`, and its name in `ROB_BLOCKS`.

- Cutting starts with a click; the player stays within 6 blocks and keeps the tool in hand. The original wants the button held.
- Refilling waits until the ground is loaded and no player is within 16 blocks. All of it is saved, bank tills too (`spec/changes.md`).
- The truck has its row and its loot, but nothing calls them until `move` drives it.
- Missing: an emptied crate or shelf that nobody robbed (one a map came with) starts its half hour at the first click, not when somebody comes near.

## Ownership notes

- **Fight boundary (confirmed by `ic/fight/README.md`)**: fight owns
  alarms/sirens/cameras, guards/loose guards/guard posts, heist objects (`SecItems`, `Loot`,
  `Restock`, vault doors, plaque racks, heist upgrades) and damage/projectiles. Realm owns
  `territory_at`, `sanctioned`, `hostile_to`, provoke state, `gun_law_step`, `curfew_step`,
  `papers_step`, the wanted level (`wanted.blood`, because arrests, bribes and
  breakouts all change it), police decisions, arrests/stations, casino/raid/nation rules.
- **Site boundary (groups 10/11, 12, 19)**: terrain checks, block/template placement, chunk gates,
  station/bank/casino structure geometry, road/plaza/build generators and compact `natmap` queries
  live in `ic_site`. Realm keeps pure planning sizes/passes/scores, ownership metadata, stored
  planned site lists, station queue/lot/spacing, region discovery/GPS/rumor rules; what the traders sell and pay is in `ic_market`.
  Ownerless map/nation classes (`client/map/MiniMap`, `NationMapData`, `NationsBiomeSource`,
  `MapHeightFunction`, `MapCommands`, `StructureScan`) are assigned to `ic_site`; its
  `natmap.blood`/map code owns those functions and realm adds no code for them.
- **People boundary**: `Routines`/`Whistle` shift whistles are ported to `ic_people.shift.blood`
  (slot schedule, key per day, spot dedup key, industrial selection, shiftChange AABB/gate jitter);
  existing people routines/zones remain in `ic_people`. `CalmTeleport` chunk-wait teleport is
  handled by realm group 16 with host chunk-readiness inputs and chunk loading/teleporting left to host.
- **Market boundary**: market owns accounts, prices, stocks, news feed and market-day reports.
  Realm's news builders only call `Market.news_post`; casino payments use `Market.charge`/`deposit`.

## Proof, saves and performance

Rows from `RealmOracle` cover all 48 realm oracle files: nations/policies/pairs, 2,200 relation
states, 1,000 war-pair states, 2,000 standing states, 800 standing calls, 2,200 territory states,
2,200 sanctioned states, 700 action requests, 2,496 contract offers, 180 embassy env, 140 embassy cit,
180 agreements, 600 faction factors, 400 desert factors, 300 desert hashes, 50 seeds x 400 days
world-step runs, 29 soldier role spawn rows, 360 faction event rows, 7 law config rows, 80 frisk
rows, 22 road block rows, 5,005 slot spins (including forced jackpot seeds) and 5,000 seeded rounds
each of roulette, craps, blackjack, poker plus reels/wheel/poker pays/kinds. Floats use `ic_core`
`java_math` and the oracle runs with `-XX:+UnlockDiagnosticVMOptions -XX:-UseLibmIntrinsic`
(exact libm disabled). `RealmLawOracle` adds 2,800 seconds of police chases, 2,500 arrest, bail and
breakout moves, and lockpick, drill, taser, unit damage and station placement rows.

The save is the whole `Realm` packed by `@derive(bind.Pack)` (`Realm.save`, `Realm.load`); a damaged
save loads as false and changes nothing.
