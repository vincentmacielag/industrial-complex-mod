# ic_people

Rules of the people in towns and shops, and how they walk. Pure data and functions: no Minecraft types, no
drawing, no sound and no entity classes. The caller supplies blocks, positions, inventory and chunks through
arguments; in the mod that caller is `mod/area_people.blood`. It reuses `ic_core` (`clock`, `Rng`, `Table`, save bytes) and
`ic_site` (`glow_hash`, lamp/window/glass/epoch rules); money, licences, contracts and shops' prices stay in
`ic_market` and structure building in `ic_site`.

`People` is one struct with flat arrays per field: resident ids, roles as small integer ids, names, skins,
groups, nations, homes, alive/dead marks and deaths. Role names/titles/flags, hours/open-kind rows,
line pools, companies and nations are resolved once when `Tables` loads. `People.tick(now, work)` is a
plain phase step over indices `now % 60, +60, ...` (the original checks `++sched % 60 == id % 60`, one
check in 60 ticks). `People.save` / `load` write each field with `bind.Pack`: what residents are, then `commerce`
(per-player machine queues/pause/flags),
`network` (locations, reputation, known places, jobs, lockers and hideout keys) and `workers` (per-owner
workers with owed days). The property test round-trips seeded versions of all
sections, and the damaged-byte test cuts every byte and checks clean failures. Text and numbers live in
`ic/data/people/` and are written by `PeopleOracle` from the original classes on the VPS; expected
values are in `ic/data/oracle/people_*.tsv` and checked by `ic/tools/proof.ps1 people`.

## People in the world

- `crowd.blood`: one table of everybody who walks. An `Order` is plain data (role, place, goal, speed); one state
  machine carries all of them out. People far from every player only move on by the clock.
- `walk.blood`: path walking on a box of blocks that is copied in four slabs, a shared path cache, and 16 looks a
  tick. A search costs by the places it looks at (some 0.8 microseconds each): 768 at most for townsfolk and 1,024 for staff. A tick never looks at more than 1,024, and never searches and copies in one.
- `post.blood`: where a hired worker works (`Post`), their route, what they carry, what they say while they wait, and
  the pages of workers and residents.
- `roster.blood`, `training.blood`, `moving.blood`: staff of a company, training and foremen, moving a whole workshop.
- `mod/area_people.blood`: contracts, the Task Clipboard, carrying and tending with real chests and machines, entities to
  click and hit, wages, saves. Everybody is drawn as a prop of the scene (`ic_mesh.PERSON`); only the nearest 48 within 48
  blocks also have an entity, which is there to be clicked and hit.
- `mod/names.blood`: the names over heads. The server tells each player who is near them, only when that changes.
- `towns.blood`: who lives on the original's map, from `towns.tsv`, by squares of 64 blocks. A square fills when a player comes
  within 112 blocks and empties when all are 160 away. Dead townsfolk are back after 6,000 ticks. Company staff
  cannot be hurt, casino staff are back after 14,400 ticks, guards of a place that stays after 12,000 unless a wanted player is
  within 64 blocks, guards of trucks, ships and stashes never. All of that is saved. Only the nations world has these people. The table has 13,073 rows, written by `tools/dump/MapPeople.java` from the finished world; the closed airports have nobody.

- `mod/counters.blood`: what a click on staff opens: the company's counter, the bank, the land office, a nation's desk, the
  cashier, the gun shop with its licence, or the Machinists Hall, which sells the hiring contracts. All in opening hours.
  Ironclad, the power plants, and the desert's papers dealer, elder and folk only chat: no area has their pages yet.

## Bodies on a moving deck

`g.folk.crowd.fix(id, x, y, z, yaw)` puts somebody exactly there, without ground if need be, and keeps them from walking; call it
every tick while the place moves. Orders are remembered and alarms do not make them run. `let_go(id)` sends them on their way again.

## People for other areas: `Folk.show`

Guards, police, soldiers, crews and passengers belong to their own area, which decides who they are and what they do. This
area walks them, draws them, names them and takes the hits.

    g.folk.show(.Realm, wanted)      // wanted: Vec<ic_people.Part>

- **Who calls it:** the area itself, from its own tick, with its own `Area`. `.People` is taken by the staff of the towns.
- **The list is the whole truth.** Whoever is new in it appears at `from`, whoever is missing from it is gone at once, the others
  get their `order`. An empty list takes all of the area's people away. Other areas' people are not touched.
- **How often:** when something changed, and otherwise every 20 to 100 ticks. Not every tick: the list allocates, and its cost
  is people times list length. Calling again matters, as it is also what frees somebody who found no way after three tries: they
  are then put at the place of their order.
- **`key`** is the area's own number for somebody and must stay the same for as long as they are the same person. Name, look
  and `safe` are read when they first appear; to change them, use a new key.
- **`look`** is the name of a body, of an outfit, or a role.
- **`order`** is `{role, place, goal, speed}`. `place` is the block their feet are in. The goal starts once they are there:
  `Stand`, `Guard`, `Work`, `Sit`, `Sleep`, `Drive`; `Carry` shows full hands on the way. The same order again changes nothing. Use role
  `STEADY`, or they run from shots like townsfolk. For the speed use `walk_speed(attribute, modifier)` with the original's numbers.
- **Are they there?** `g.folk.cast.is_there(g.folk.crowd, area.number(), key)`.
- **When somebody dies** they leave the scene, and `g.folk.cast.fallen` gets `{area, key, at}`. The area takes its own entries
  out, and leaves the key out of its next list: a key still asked for comes back alive at `from`. With `safe` hits do nothing.
- **Nothing is saved.** After a load the area asks again.
- Only somebody within 48 blocks of a player has an entity, so nobody further away can be hit.

`StaffOracle` writes `staff.tsv`, `staff_names.tsv`, `grades.tsv` and `staff_rules.tsv` and the expected rows
`staff_grade` (66), `staff_move_price` (400), `staff_training` (560) and `staff_roster` (1,800). Its `chat` column came
out empty, so the wording of `work_message` and `course_message` is copied from the source and not checked.
`tools/assets/gen_work_tables.py` puts the tables into `mod/people_tables.blood`.

## Rule groups

| Group | Original source | Rule in `ic_people` | Not rules (entity, path, drawing, sound, UI) | Status |
|---|---|---|---|---|
| 1. Identity, names, looks, jobs | `people/People.java`, `people/PeopleNames.java` | `region_of_nation`, `job_of_role`, `look_pick`, `job_variants`, `full_name`; tables `regions`, `variants`, `jobs`, `name_first`, `name_last` | Skin texture pixels/compositing, `LookPayload` packets, entity type paths | Done |
| 2. Resident roles, spawn and respawn | `townlife/Residents.java`, `townlife/TownNpc.java`, `townlife/TownData.java` | `role_title`, `role_armed`, `role_routine_out`, `spawn_role_for_roll`, `spawn_resident` (one function for direct and plot spawn, exact f32 yaw), `add_resident`, `role_of`, `record_death`, `respawn_ready`, `respawn`; tables `roles`, `spawn_roles` | TownNpc entity/AI/attributes/equipment/name tag, spawning entities, packets, death drops, random callers | Done |
| 3. Opening hours and day parts | `routines/Hours.java`, `core/clock.blood` | `is_open`, `kind_always_open`, `is_night`, `opens_at`, `company_open`, `display_name`; tables `hours`, `open_kinds`, `companies`, `nations` | Closed-door messages/toasts, block door swapping, world fixed-time dimension lookup (passed as `fixed_time`) | Done |
| 4. Talk lines, flavor pool and picking | `townlife/Lines.java`, `townlife/Dialogue.java`, `factions/NewNations.java` | `flavor_pool` (pool size), `flavor_line` (sum sizes, draw once, walk to the line without building a line vector) using `lines`, `nation_lines`, role titles from group 2 | Talk screen layout/portrait/fade, packet session, barter/trader/buyer/rumor actions, item drops, `CarDealer`/Ledger page scripts | Done |
| 5. Daily schedules, routine targets and actions | `routines/Routine.java`, `townlife/Residents.java:schedule`, `routines/RoutData.java`, `routines/Zones.java`, `routines/Glow.java` | `routine_post`, `routine_around`, `routine_work`, `routine_lunch`, `routine_evening`, `routine_bed`, `nearest_bar`, `routine_town_npc`, `routine_industrial`; `resident_schedule`; `zones_industrial`; `ic_site.glow_hash`/`lamp_on`/`window_on`/`convert_glass`/`epoch`/`transition` | Navigation/path finding and movement speed use, entity look/target, entity random callers, routine block lighting (`ic_site` owns the world side), `RoutData` NBT save/load persistence | Done |
| 6. Town placement, buildings, spawn numbers and limits | `townlife/District.java`, `townlife/Houses.java`, `townlife/LedgerSites.java`, `stores/StoreBuilder.java`, `townlife/Plot.java` | `biome_style`, `district_kind`, `district_choose_avenues`, `district_pos`, `lot_pick`, `plot_hash`, `plot_wp`, `plot_plan` (house/front/hideout NPC specs, cafe bar point, store role/apartment floors/variant), `store_plan` (store seed/look/rotation/origin, clerk and guard specs); tables `buildings`, `district_kinds` | Block/palette ops, structure layout, doors/signs/beds, chunk gates, construction queue (`ic_site`/`work`), entity creation, `District.step` block/queue side effects, `StoreBuilder.layout` | Done |
| 7. Shopping and shop queues | `shop/ShopRegistry.java`, `shop/ShopServer.java`, `shop/Shop.java`, `shop/AutoAssign.java`, `stores/Stores.java`, `stores/StoreData.java`, `stores/StoreBuilder.java` | `Commerce` holds player-keyed machine lists; `machine_action` (queue max 5, order, run/queue/stop/qclear/resume, ownership, remote operator, moved job, reputation, loaded/unloaded branches), `machine_queue_pop` (40-tick stride, parse fallback 1), `machine_remote_allowed`, `store_gun_service`, `store_buy_licence`, `nice_nation`; money, charges and licences stay in `ic_market` (`charge`, `store_licence`, `StoreLic`) | Block entities, chest/hopper item transports, particles, machine processing (`ic_work`), store building blocks, claim/business lookups supplied by callers, `AutoAssign` robot/chest scanning and link actions | Done |
| 8. Hiring, wages, mood and worker talk | `shop/ShopServer.java`, `world/IndustrialNpc.java`, `world/WorldConfig.java` | `worker_wage` from `wages.tsv`, `hire_worker` fees/reasons/messages for guards, workers, machinists and crew, `WorkerBook` (owner-keyed worker debts and pay), `worker_pay` owed days/quit message, `worker_action` fire/pause/ownership, `worker_status`, `worker_small_talk`; tables `wages`, `worker_talk` | Entity spawning, inventory/order carrying, pathfinding/route/holding items, robot actions, UI snapshot trees | Done |
| 9. Relations, reputation and Ledger | `townlife/Ledger.java`, `townlife/NetworkData.java`, `townlife/Dialogue.java` Ledger branches, `routines/Routines.java`, `routines/Whistle.java` | `Network` keyed by player id (rep, known locations, job, locker, hideout keys); `ledger_rank`/`ledger_member`, `Network.set_rep/add_rep`, `ledger_fee`, `fence_page`/`fence_sale`, `launder_page`/`launder_bundles`, `ledger_run_offer`, `ledger_deliver`, `ledger_rumor_base`/`ledger_rumor_loc`, `guard_tick`, `quick_site_positions`/`quick_site`; deposits stay in `ic_market` | SavedData/NBT, transfer pads/doors/lockers/vans, block triggers, map markers, UI pages, world site placement, ledger intro/arms/smuggler menus | Done |
| 10. TownLife/Builder/Unfinished lifecycle | `townlife/TownLife.java`, `townlife/Builder.java`, `townlife/Unfinished.java` | Delayed task timing, district queue, snapshot/resume state rules | Block placing (450 ops/tick), chunk loading, player claim checks, real block snapshots, save file format | Next (with `ic_site`) |
| 11. Entities, path walking, models and drawing | `world/TownNpc.java`, `world/IndustrialNpc.java`, `people/PeopleClient.java`, `client/townlife/*`, `client/shop/*`, `client/townlife/TownNpcRenderer.java`, `client/people/PeopleClient.java` | None here | Goals/navigation/AI, entity dimensions/attributes, skin compositor, renderers, screens, sounds, packets | Host/entities later through caller hooks |

### Machine records and the `ic_work` join

In the mod the machines live in `ic_work`. In `Machine`, `key`, `pos`, `owner` and `type_id` are only
copies of the `ic_work` machine's identity/type (the key is the same `dimension|pos.asLong` join key as
`ShopRegistry`); the shop state owned and saved here is `paused`, `upg`, `job_name` and `queue`. The host joins a work machine to its `Commerce.owners[].machines[]` record by `key` (and
checks `pos`), refreshes those four copy fields from `ic_work`, and changes queue/pause through the
`Commerce` methods; it never keeps or scans a second world-machine list in step from this package.

`machine_queue_pop` tests the 40-tick gate before touching the queue, and `Commerce.queue_pop` tests it
before cloning a machine; the `@budget(max_heap_allocs: 0)` test proves a not-due pop allocates nothing.

## Oracle coverage and unreached branches

Oracle files (server-written, checked by `ic/tools/proof.ps1 people`): `people_look` (960),
`people_region_job` (81), `people_names` (144), `people_roles` (16), `people_role_for` (110),
`people_spawn` (420), `people_plot_spawn` (160), `people_hours`, `people_dayparts`, `people_open`,
`people_company` (298), `people_biome_style` (38 paths/styles), `people_flavor` (3,848),
`people_glow` (320), `people_zones_names` (54),
 `people_avenues` (8),
`people_store_plan` (128: 39 bakery, 39 grocery, 50 guns; 50 guard specs),
`people_district_pos` (480), `people_district_pick` (480),
`people_plot_plan` (387: 252 houses - 38 cottage, 35 house, 27 row, 32 apart, 26 store, 27 cafe, 36
laundry, 31 park; 92 fronts; 43 hideouts), `people_routine` (2,000 seeded rows),
`people_industrial` (1,000 seeded rows), `people_shop_parse` (11), `people_shop_pop` (18),
`people_shop_action` (26), `people_store_gun` (121),
`people_store_licence` (244), `people_smalltalk` (210), `people_worker_status` (32),
`people_worker_pay` (70), `people_worker_action` (7), `people_hire` (21), `people_reputation` (100),
`people_fee` (186), `people_fence` (78), `people_launder` (40), `people_ledger_run` (12),
`people_ledger_deliver` (8), `people_rumor_base` (1), `people_rumors` (74), `people_guard` (19).

Seeded coverage counts:
- Routine 2,000 rows: one for every `town`/`schedule` branch, phase borders, roles, groups, target
  states, bars, helpers, goals, and today/yesterday work/lunch/bed caches. All rows move or schedule:
  1,162 move, 1,720 consult helpers, 1,493 bars, 902 bed-cache rows, 640 goal rows. Town branches:
  excluded 612, post_away 47, post_home 126, early_home 28, early_work 38, work_morning 28,
  work_prelunch 10, lunch 39, work_afternoon 29, evening 59, late_evening 54, night_home 92.
  Schedule branches: skip passenger/target 67, fixed_home 360, night 141, random 148, shop_home 85,
  evening_bar 37.
- Industrial 1,000 rows: 505 move, 828 consult helpers, 476 use the bed cache, 119 hired. Branches:
  hired_false 119, no_home_false 43, shift_gate_hold 39, shift_gate_move 45, non_office_false 258,
  office_home_rest 33, office_home_move 353, away_bed_at_bed 3, away_bed_move 107.

Missing market pieces named (not duplicated in `ic_people`): `ic_market` has no public store-licence
fee accessor or grant/reason call, so `store_buy_licence` uses the original `Stores.LICENCE_FEE` row
from `shop_rules.tsv` and records `ic_market.StoreLic` after `Market.charge`; it never keeps its own
balances, deposits or shop prices.

Branches no oracle row reaches:
- `Residents.schedule`: the `group == "park"` re-offset and `group == "shop"` sub-branch for normal
  roles are unreachable in the original because `Routine.townNpc` claims those roles first (only
  out-of-scope/armed/bar-group roles reach the schedule body); implemented and listed here.
- `TownLife.startDistrict` town-name formatting (`town_name`) has no standalone original method to call
  in the oracle; it is unit-tested (`"red_mesa" -> "Red mesa"`, empty -> `"Town"`).
- `District.biomeStyle`: vanilla paths containing `mesa` (as opposed to `badlands`) and paths containing
  `moss`/`mangrove` reach `snow` before `swamp` in the original (`mangrove_swamp` row confirms this);
  the exact `"mesa"` substring branch has no vanilla biome path in the normal-world capture.
- `Routine`: the variadic multi-group `posts` call is only used with one group (`shop` or `park`);
  `RoutineWork` helper AABB outside-in-x/z is exercised in industrial via the vertical outside helper;
  `District.step`/`buildRoad`/`finish`/`Plot.fixDoors` block/queue side effects are explicitly not
  rules here (listed above).
- `StoreBuilder.layout`/`finish` structure layout/block placing/labels are not rules; only the
  deterministic seed/look/rotation/origin/clerk/guard plan is ported and oracle-checked.
- `ShopRegistry.touchNow` non-forced stride was not callable without changing server ticks; `queue_pop`
  rows cover the forced pop and `machine_queue_pop` unit coverage checks the 40-tick stride.
- `Ledger` intro/arms/smuggler menus, locker saves, pad teleport hops and site placement are not rules
  here; fence/launder/job/rumor/guard/fee/quick-site rules and the two-player keyed network state are.

## Tables (`ic/data/people`)

Written by `tools/dump/PeopleOracle.java` on the VPS (never copied by hand): `regions.tsv`,
`variants.tsv`, `jobs.tsv`, `name_first.tsv`, `name_last.tsv`, `roles.tsv`, `spawn_roles.tsv`,
`lines.tsv`, `nation_lines.tsv`, `hours.tsv`, `open_kinds.tsv`, `companies.tsv`, `nations.tsv`,
`buildings.tsv`, `district_kinds.tsv`, `wages.tsv`, `shop_rules.tsv`,
`worker_talk.tsv`. `towns.tsv` comes from `MapPeople.java`. Tests in `people_tests.blood` compare every oracle row plainly,
plus save/load property tests, damaged save bytes, cores and two 2,000-person tick benchmarks
(`--show-output` prints first empty-callback ns/tick = 941, asserting under 5,000 ns/tick; then real
routine-target-work ns/tick = 12,407, asserting under 40,000 ns/tick; each bound fails on a tenfold
slowdown (the tenfold values 9,410 and 124,070 are over their bounds).


## Shift whistles (`Routines`/`Whistle` port)

`shift.blood` ports the shift-whistle rules from `routines/Whistle.java` and `Routines` zone
selection: whistle slots at time-of-day 0..39 (06:00), 8000..8039 (14:00) and 16000..16039
(22:00), day-salted key (`dayTime / 24000 * 3 + slot`), spot dedup key (`x >> 3, z >> 3`),
industrial-name filtering, non-hired NPC AABB check (70/80/70), and 9-block gate assignment with
0..4 jitter and a 500-tick shift timer (`shift_whistle_slot`, `shift_whistle_tick`,
`whistle_spot_key`, `whistle_select_spots`, `shift_change_applies`, `shift_change_assign`).
`shift_tests.blood` covers every schedule boundary, dedup, bounds and exact gate jitter. The
remaining Routines zone/lamp/window switching stays in `routine.blood`; no realm
dependency is used by `ic_people`.

## Who places whom: `Folk.leave_out`

`data/people/towns.tsv` places everybody it lists. An area that puts some of them there itself says so once, with all of its places:

    g.folk.leave_out("regions", [ic_people.Placed { role: "soldier", low: ic_people.block(0, x0, y0, z0), high: ic_people.block(0, x1, y1, z1) }])

The box holds the people's posts, both corners included; an empty role means everybody in it. The next call with the same name
replaces the places of the last one, an empty list gives them all back.

## Whose trader was hit: `nation_person`

`nation_person(g, hurt)` gives nation and role of a nation's trader (`merchant`) or quartermaster (`officer`), nothing for anybody
else. Ask in `area_hurt` before `people_hurt`, and in `area_gone` before `people_died`, which takes the dead off the list.
