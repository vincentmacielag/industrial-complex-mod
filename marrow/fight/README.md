# ic_fight

Rules for guns, ammo, firing, reload, spread, damage, range, projectiles, armor, suits, sentries, drones, launchers, alarms
and police units, with no Minecraft types, no drawing, no sound and no entity classes. The game meets them in
`mod/area_fight.blood` (guns, ticks, save) and the `mod/fight_*.blood` files beside it, area 5.
The caller supplies the world through callbacks (`clip`, entities,
`hurt`, `protected`, `near`) exactly as `ic_move.step_land` takes `ground_at`. It reuses
`ic_core` (`Table`, `Rng`, `SaveWriter`/`SaveReader`, `java_math` Mth table/sin/cos/sqrt/log).

## What is a rule and what is not

A rule is a number or decision the original makes: gun stats, capacity and item bar, fire/spread/
falloff/head/pierce damage, recoil, cooldown, reload timing and ammo consumption, minigun spin gate,
attachment effects on firing, RPG/frag/40mm/tactical/orbital/SAM flight, bounce, fuse, detonation
point, blast power and block-damage flag, launch items and SAM lock progression, saved state.
Not rules here: block collision/ray march, entity lists and bounding boxes, applying damage or
explosions, particles, tracers, sound events, item tooltips/icons, screens, rendering, entity
classes, and vanilla throwable physics (drag/gravity/collision movement of frag and 40mm grenades;
this package owns their fuse, bounce response and explosion parameters instead).

## Rule groups (in the order other packages need them)

| # | Group | Original classes | Status | Rules / not rules |
|---|---|---|---|---|
| 1 | Guns, ammo, firing, reload, spread, damage, range | `defense.GunType`, `GunItem`, `Gunplay`, `heavy.Minigun`, `arsenal.Arsenal:burst`, `arsenal.Attach` fields | **Done** | Rules: 16 gun rows, ammo rows, capacity/bar, fire checks, empty click, grenade branch, per-pellet spread/falloff/head/pierce, recoil, cooldown, reload start/tick, minigun spin. Not rules: item use/requip/tooltips, particles/tracers/sounds, burst scheduling packet loop (host), inventory containers (caller passes ammo stack counts) |
| 2 | Projectiles | `defense.RpgLauncherItem`, `RpgRocketEntity`, `FragGrenadeItem`, `FragGrenadeEntity`, `TacticalMissileEntity`, `OrbitalRocketEntity`, `heavy.Heavy.launch40`, `Grenade40Entity`, `Sam`, `SamLauncherItem`, `SamMissileEntity` | **Done** | Rules: launch items and ammo consumption, RPG flight/detonation, tactical path/detonation, orbital flight/burn box/orbit, SAM launch/lock/guidance/detonation/vehicle damage, frag bounce/fuse, 40mm fuse, throw formula. Not rules: vanilla throwable movement, entity spawning, explosion application, orbit perk messages/sync, particles/sounds |
| 3 | Attachments, bench and rack | `arsenal.Attach`, `Bench`, `ArsItems`, `GunsmithBenchBlock`, `GunRackBlock`, `GunRackBlockEntity` | **Done** | Fit/swap/remove, take/give items, rack slots. No oracle rows for the bench and the rack: tests by hand |
| 4 | Armor and protection | `armor.ArmorTier`, `Armor`, `BallisticArmorItem`, `ExoChestItem`, `PowerCellItem`, `ArmorEvents`, `ChargingStationBlockEntity` | **Done** | `armor.blood`: tiers/pieces/camo/cell bar, Exo-cell use, incoming reduction/wear/energy, fall/stomp, slow/modifiers, drain, fire/flight, NVG, auto-load warnings, charging station. Unreached: 0.95/0.25 caps, slam-onLand true (group 5) |
| 5 | Suit abilities and client input | `armor.SuitAbilities`, `SuitClientState`, `client.armor.SuitClient` | **Done** | Jump/double/hover/slam/missiles/blaster/minigun/grenade, cooldowns, energy, sync flags, client key state |
| 6 | Turrets and emplaced guns | `sentry.SentryBE`, `Sentry`, `fortify.Emplaced`, `Fortify`, `RocketEntity` | **Done core + oracle** | `turrets.blood`: kind/gun/ammo tables, ammo/fill/range/mode/status/space/feed/validity ownership/friends keyed by id, dimension-aware grid scan with original 4-tick cadence, LOS muzzle/aim, flak radius, commands, emplaced heat/jam/ray limit, rocket tick/boom. SentryBE full firing state machine and host audio/particles remain unreached |
| 7 | Guards, alarms | `security.SecurityGuard`, `Security`, `Alarms`, `AlarmSirenBlockEntity`, `SecurityCameraBlockEntity`, `LooseGuards` | **Done** (`security.blood`, `guard.blood`) | Alarms, waves, sirens, cameras; a guard's grudge, distance, bursts, side steps and cover, guards at a drill. Alarms and waves have oracle rows; the guard has tests by hand, since the original only knows it as an entity. Stars are `ic_realm`'s, posts and who replaces the dead are `ic_people`'s. Orders of hired guards belong to group 9. Of the police only how one unit moves and fights is here (`officer.blood`, `cruiser.blood`), who is chased is `ic_realm`'s |
| 8 | Explosives and heist objects | `security.Breach`, `VaultDoorBlockEntity`, `VaultDoorBlock`, `SecuredCrateBlock`, `VaultShelfBlock`, `BankTillBlock`, `Loot`, `Restock`; `core.Dmg` blast helpers | **Done** (`blast.blood`, `heist.blood`, `guard.blood`) | Blast damage, vault and drill, breaching charges and what they take out, loot rolls. In the game: charges here (`mod/fight_guards.blood`), vaults and loot in `ic_realm`'s area. Missing: `HeistUpgrade`, `PlaqueRackBlock` |
| 9 | Garrison | `garrison.Garrison`, `GarrisonData`, `HiredGuard`, `AmmoRunner`, `AmmoDumpBE`, `BarracksBlock`, `Payroll`, `Respawns`, `Tier` | Planned | Hiring/cap/payroll/respawns/orders/gear, ammo dump transfer |
| 10 | Defense economy and gun running | `arms.DefCo`, `Trade`, `Runs`, `Arms`, `ArmsData`, `DefenseOffice` | Planned | Companies/orders/selling/standing, runs offers/catch/resolve, Defense Office plan; money, prices and licences stay in `ic_market` |

Not here (owned elsewhere): police response/arrest units, nations/war/raids/gangs/casino/underworld
(`ic_realm`); vehicle motion, health and crash damage (`ic_move`); money/accounting/prices/contracts/
licences (`ic_market`); building/lot/blueprint placement (`ic_site`); machine jobs/parts (`ic_work`);
NPC names/dialogue/routines (`ic_people`); the actual Marrow calls/blocks/items/entities/screens
(`ic_host`, `ic_mod`). No code from those packages is copied here.

## Soldiers, guards and officers of any area

Everybody on foot goes into the world the same way, so nobody needs an entity of their own. Say who should be there, as
often as you like, and read who fell:

```
let parts: Vec<ic_people.Part> = []
parts.push(ic_people.Part {
    key: id, name: "Rifleman", look: "trooper_dust", from: camp, safe: false,
    order: ic_people.Order { role: ic_people.STEADY, place: trench, goal: .Guard, speed: ic_people.walk_speed(0.29, 1.2) },
    health: 40.0, armor: 6.0, held: "carbine",
})
g.folk.show(.Realm, parts)
```

- `key` is your own number for them. The same key is the same person: a new `place` is an order to go there, whoever is
  left out of the list goes away.
- `look` is a skin, an outfit (`trooper_*`, `police_*`) or a job; `held` the item name of a gun, `""` for what the look has.
- `held` and `armor` may change at any time. `health` counts only when they first appear: a wounded one stays wounded,
  also when nobody was near for a while.
- `armor` is points as of worn armor. The game's own damage rule takes them off, there is no other one.
- Without a player near they are numbers, walking by the clock. Within 48 blocks of one they are entities that can be hit.
- `STEADY` people do not run from shots.
- `guard: true` makes them a guard: calm until somebody hits them or an alarm goes near, then `fight` steers them by the
  rules of `guard.blood` and gives them their order back when it is over. Nothing else to do for a bank, a town or a
  laboratory. Call `raise_alarm` for the alarm; `guards_at_drill(g, dim, point)` says how many hold up
  a drill: its progress each tick is 1 less that number, not below 0.

Areas whose people fight without being provoked, like raiders and a garrison, keep a `Fighter` for each of them:

```
// when the fight starts
if Fighter.new(g, area, key) is .Some(f) { fighters.push(f) }
// every tick; the list of who is there is made once for all of them
let near = threats(g, players, true)
let how = person_fights(mut g, mut fighters[i], near, ic_fight.Skill {}, who, players, { s => is_enemy(s) })
```

- `s` is a `Someone`: `.Player { player }` or `.Person { area, key, id }`. Who is no enemy is never shot at, and whoever
  stands in the way makes them hold fire. The closure may not look into `g`, so take your own list out first.
- `.Busy`, `.Calm` (they got their order back) or `.Gone` (dead or shown no more) comes back. Keep calling it while calm,
  they look for enemies every half second.
- `Skill { damage, spread, pause }` are factors: a rookie is 0.8, 1.4, 1.15, an elite 1.3, 0.65, 0.85. `hit` is a fixed
  damage instead, `sees` and `fires` are how far they notice and shoot. A train's bandit is
  `Skill { hit: 3.5, pause: 2.0, sees: 40.0, fires: 30.0 }`, with 26 `health` in their `Part`.
- Hitting somebody who is not `guard: true` raises no alarm and no stars, and they tell the police nothing.
- `person_fires` is one shot alone, for those who are steered by other rules.
- `g.folk.cast.fallen` lists who died, with your area's number and key; take yours out.
- `g.folk.cast.is_there(g.folk.crowd, area, key)` says whether they reached their place.

How one of them fights is a rule like `Officer.step`: it gets the place, who is near and a way to look, and says where to
go and what to do. It knows no world, so a soldier needs only a table row and a rule of its own where it differs.

## State, saves and callbacks

`Fight { t: Tables, players: Vec<PlayerState>, projectiles: Vec<Projectile>, next_projectile }`.
Per-player state is keyed by player id and holds held gun (`gun`, `mag`, attachment ids, `slot`,
`creative`), RNG state (`LegacyRng` 48-bit seed), per-gun cooldowns, reload record, minigun spin,
launcher cooldowns and SAM lock. Shared projectiles carry dimension (`dim`) and position (`x,y,z`).
Transient fields (cooldowns, reload, spin, locks) are not saved; persistent players (held state,
RNG) and saved projectile kinds (tactical, orbital) are written through `ic_core.SaveWriter`/
`SaveReader`, `SAVE_VERSION = 2`.

`Fight.save(writer)` / `Fight.load(reader) fails { SaveError }`. Damaged-byte tests try every
prefix of the blob and reject wrong versions.

World input is passed as function arguments: `clip(from, to) -> BlockHit` (segment block hit point
and face normal), entity slices (`ShotEntity` / `ProjEntity` / `SamTarget`) pre-collected by the
host in its own order, `hurt(entity, damage, head) -> alive_after`, `protected(bx,by,bz) -> bool`,
`near(dim,x,y,z) -> bool`, and `on_detonate` / `on_orbital` callbacks. `Fight.tick_projectiles`
skips projectiles in other dimensions or where `near` is false and allocates nothing.

## Method inventory (groups 1 and 2)

- Tables: `Tables.load()`, `Tables.load_from(root)`, `Tables.gun_id(name)`, `Tables.gun(index)`,
  `Tables.ammo_name(gun)`, `Tables.message(key)`.
- Guns: `gun_capacity`, `gun_bar_width`, `gun_bar_color`, `Fight.fire`, `Fight.minigun_spun`,
  `Fight.minigun_tick`, `Fight.minigun_spin`, `Fight.start_reload`, `Fight.reload_tick`,
  `Fight.set_held`, `Fight.held`, `Fight.set_player_seed`, `Fight.set_cooldown`,
  `Fight.cooldown_until`, `Fight.cooldown_end`, `Fight.on_cooldown`, `Fight.add_cooldown`,
  `Fight.clear_cooldown`, `Fight.reloading`, `Fight.player_slot`.
- Projectiles: `Projectile.new_projectile`, `.rpg_launch`, `.tactical_launch`, `.tactical_path`,
  `.orbital_setup`, `.sam_launch`, `.step`, `.step_rpg`, `.step_tactical`, `.step_sam`,
  `.step_orbital`, `orbital_speed_at`, `grenade_bounce`, `grenade_tick`, `Fight.tick_projectiles`,
  `Fight.rpg_fire`, `Fight.sam_fire`, `Fight.frag_use`, `Fight.sam_lock_step`,
  `projectile_save`, `projectile_load`.
- Math/RNG: `Vec3`, `vec3`, add/sub/scale/dot/cross/norm/length/distance helpers, `aabb_clip`,
  `clip_point_at`, `shoot_from_rotation`, `dmg_off`, `floor_i64`, `clamp_f64`, `LegacyRng`
  (`from_seed`, `from_i64`, `next_long`, `next_float`, `next_double`, `next_int`, `next_bits`),
  `Gaussian.new/.next`, `next_gaussian3`.

## Data tables (`ic/data/fight`, written by `FightOracle.java` on the VPS)

| File | Rows | Contents |
|---|---:|---|
| `guns.tsv` | 16 | id, damage/spread/kick bits, pellets, delay, mag, range, reload, pierce, auto, ammo, sound, pitch bits, bolt, pump, long falloff, hip spread override/add, grenade/minigun/AMR flags |
| `ammo.tsv` | 11 | ammo id, source map, used by, item display name |
| `rules.tsv` | 119 | named gun/projectile/throw constants: raw f32/f64 bits or integers |
| `messages.tsv` | 21 | exact action-bar and orbital/armor message strings |
| `orbit_items.tsv` | 6 | orbital payload id, hover name, perk id |
| `armor.tsv` / `armor_pieces.tsv` | 4 / 18 | armor tiers and per-item defense/max damage/bullet/blast/energy/chargeable |
| `sentry_kinds.tsv` / `fortify_guns.tsv` / `fortify_ammo.tsv` | 7 / 5 / 8 | sentry kinds, emplaced gun stats, ammo item -> rounds |

Unit-arity floats are stored as raw bits so tests compare bits exactly. Tables are produced by
`FightOracle.writeTables()` from the original enum/fields; oracle rows come from calling the
original methods on the VPS server (`ic/tools/dump/fight_oracle.sh`).

## Oracle rows and branch counts

45 server-written oracle files are checked byte-for-byte by `proof.ps1 fight` and replayed in
`fight_tests.blood`: `fight_rng` 800, `fight_gun_capacity` 224, `fight_minigun` 81, `fight_throw`
136, `fight_grenade` 152, `fight_grenade_flight` 40, `fight_gun_fire` 1361, `fight_gun_reload`
132, `fight_rpg` 160, `fight_tactical` 160, `fight_orbital` 90, `fight_sam` 140, `fight_sam_lock`
120, `fight_launch_items` 96; Dmg 392 rows; armor 904 rows; sentry/emplaced/rocket 386 rows.
Earlier branches that were unreached (own-ride root skip, throw inaccuracy 0, grenade
block-damage/protected configs, orbital owner/payload/perks, SAM >260, full throwable flight,
`Dmg.*`) are now covered by the rows listed below.

## Added oracle rows (Dmg, armor, turrets)

New server-written files: `fight_dmg_raw` 128, `fight_dmg_amount` 90,
`fight_dmg_misc` 80; `fight_grenade_flight` 40; `fight_armor_tiers` 4,
`fight_armor_pieces` 18, `fight_armor_cell` 21, `fight_armor_exouse` 44,
`fight_armor_incoming` 130, `fight_armor_fall` 31, `fight_armor_nvg` 56, `fight_armor_autoload` 124,
`fight_armor_tick` 262; `fight_sentry_kinds` 7, `fight_sentry_ammo` 70,
`fight_sentry_ops` 84, `fight_emplaced_ops` 88, `fight_emplaced_tick` 112, `fight_emplaced_shot` 16,
`fight_rocket` 9. Updated files: `fight_throw` 136 (incl. 16 zero-inaccuracy rows), `fight_grenade`
152 (32 config/protected fuse rows), `fight_gun_fire` 1361 (24 own-root rows), `fight_rpg`/`fight_sam`/
`fight_tactical` 160/140/160 (config + protected rows), `fight_orbital` 90 (owner/payload/perk rows),
`fight_sam_lock` 120 (8 own-root + 16 far >260 rows with loaded chunks). All 37 oracle files pass
`proof.ps1 fight`.

Honestly unreached branches after the new groups:
- `Dmg.raw` clamp-below-zero branch is unreachable for finite non-negative seen percent; other
  branches (out of radius, seen=0 inside, hit) are covered.
- Armor: 0.95 reduction cap and 0.25 non-ballistic defense cap are unreachable with available
  armor materials (max 0.8 and 0.2); `armor_fall` `suit_slam=true` depends on group 5 `SuitAbilities`;
  client-side checks and logging/cap 600 are host presentation; vanilla `ArmorItem.use` fallback
  equipping is delegated to the host (Exo-use rows confirm oracle chest-empty swap).
- Sentry/emplaced: sentry `valid`/`find`/`shoot`/`flak`/`damage` rules are present and used by the
  200-sentry scan test, but oracle rows do not yet cover every entity/class flag, line-of-sight
  raycast, multi-shot ray hit order, flak radius selection, sentry command/friend mutations, full
  sentry feed loop, emplaced rocket tick/boom, or host sound/particle events. Rocket speed/orient are
  oracle-covered (`fight_rocket` 9 rows). Full per-tick turret firing and the 200-turret/500-target
  benchmark use `sentry_tick_scan` with `@budget(max_heap_allocs: 0)`.

## Tests and measurements

`ic/tools/t.ps1 fight test ic_fight` (41 tests, all passing), `check ic_fight` clean, `lint ic_fight`
exits 0 with `large_copy_struct` and `bool_param_flag` advice only. `python ic/tools/size.py fight`:
32,772 code tokens, 30,368 test tokens, 0 cryptic names. Speed (`--show-output`): 500 RPG
projectiles tick at ~175,000 ns/tick (bound 1,000,000), skipped far ~15,500 ns/tick (bound 50,000);
`@budget(max_heap_allocs: 0)` covers projectile ticks, minigun tick/spin, idle reload and
`sentry_tick_scan` for 200 sentries / 500 targets. Final measured 200-sentry near scan: 471,656
ns/tick (0.472 ms), bound 2,000,000 ns (4.24x measured); nobody-near is under 50,000 ns/tick and
far < near/4, allocating nothing. The scan keeps the original per-sentry `++scan % 4` cadence and
target retention and queries a sorted-by-chunk grid while tie-breaking by original target index;
real sentries start at `scan = 0` (`sentry_state_new`); the benchmark only spreads initial phases
to measure average load; a test verifies grid and linear scan produce identical target bits across
chunks and dimensions (sentries carry `dim`).

## Missing in other packages (named, not copied)

- `ic_core.Rng` lacks `nextLong` (needed for player `LegacyRandomSource.nextLong()` in `Gunplay`)
  and `nextGaussian` (fresh `java.util.Random` in `Gunplay.shootRay`); `ic_fight` has a small
  `LegacyRng`/`Gaussian` extension with bit-exact oracle rows. `ic_core.java_math` has exact
  `atan2`, not Minecraft's fast `Mth.atan2` used only for visual yaw/pitch (not needed by these
  rules); no `round(float)` helper (kept as `round_f32_i32`). No `ic_core` edit was made.
- `ic_work` owns machine jobs and heavy items; `Minigun.spun` and `Heavy.launch40` rules live here
  because they gate/fire guns; the actual heavy block entities/items stay for `ic_work`/`ic_mod`.
- `ic_realm` owns police behaviour, war, gangs and heist placement; `ic_fight` only keeps wanted/
  alarm/guard state hooks for later groups.
- `ic_market` owns money/prices/contracts/licences; defense economy group 10 will call it.
