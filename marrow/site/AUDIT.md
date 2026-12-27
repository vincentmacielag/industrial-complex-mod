# Site capture terrain-removal audit

This audit checks whether each kind of captured structure only stamps placed blocks or also
removes hills / air the way the original mod does.

Buildings, towns, airports and docks need no such rule here: the map is cut from the original's finished world, with every
block it put down or took away on real ground ("The map in the mod" below). Ordinary worlds get copies of those places.
Roads are the one thing that is laid by our own code:

| Kind | Original terrain rule | What the captures contain | Check / proof |
| --- | --- | --- | --- |
| Roads | `SpawnRoads.Road` reads live `block_at`, blends terrain, clears trees/plants/vines, emits air plus neighbour updates | **Fixed:** 40 real Nations Map captures, full before/after diff including air and below-ground query states (`ic/data/world/road_caps.bin`) | `roads_tests.blood` compares every changed block and full box, pieces with save/load |

## Buildings the original leaves out

Its lists name more than it builds. Checked in the finished world and in a second one of the same seed where players only walk to these towns.

- 23 pharmacies: `pharma/PharmaBuild.java` (`pharmacyScan`) waits until the middle of the town is no longer ground, and `kits/Site.java` (`natural`) takes andesite, stone and sandstone for ground. Those towns have a square of just that, so it waits for ever. All other towns with a middle of another block have theirs.
- The pharmacies of `sunreach_town_2` and `sunreach_town_4`, 5 town banks and 10 gas stations: "no lot found" in both worlds.
- The bank of `saltmarsh_town_1` was only missing from the tour: water had run into the lot before the original looked. It is built on the lot the second world gave it.

## Military outposts

The original strews them over a grid of 760 blocks, always at the same spots of the nation map. They are in the map, built by the original itself.

- `data/realm/army_camps.tsv` has a row for each of the 10 bases, 2 posts of towns and 252 scattered outposts: nation, kind, middle, tier, size along x and z (`wide`, `deep`), lowest and highest block (40 stands for 40 or deeper). The number of the row is what `army_spots.tsv` calls `camp`. Both come from `tools/dump/army_places.py` in one step.
- Not standing: 2 on planned land, the others within 320 blocks of an outpost that stands.
- As single pieces, unturned and with 3 blocks of ground around them, they are in `pack.bin`: `outpost_t1_NATION` to `outpost_t4_NATION`, for all ten nations. The one at x, z is turned by `(x * 7 + z * 13) mod 4` quarters clockwise.

## Damage the original does to its own buildings

The map keeps it as it is until the owner of the port decides. Both can be repaired at the cut, without another tour.

| What | Source | How much | What a repair would use |
| --- | --- | --- | --- |
| The dark oak logs of the four shops north of the spawn town (grocery, bakery, guns, jeweler) are gone: posts beside the door, corners, side pilasters, top beam | `world/NorthDistrict.java`: the shops are only noted (299) and built after the district's own blocks are recorded (587). `world/Sites.java`: `sweepTrees` (170 to 187) then takes every log nobody recorded, at once (134) and again after 20 seconds (136) | Those four shops, in every new world. A few logs stay. Seen in the tour's world at all four; at the jeweler's 13 logs are left | `stores/StoreBuilder.java` names every one of them: `pal.trim` |
| Roofs pushed down beside new building ground | `core/Ground.java` (54 to 58): `isNatural` takes terracotta, snow blocks, sandstone and red sandstone for soil, and levels them up to 44 blocks around | At least 26 buildings, about 2,000 columns | The plans, drawn again in memory (`LotTrees.states`); not tried. The Sandreach bazaar has its own builder, `regions/Bazaar.java` |

## The map in the mod

Cut from the finished world of the original (seed 7) with `tools/map_cut.py`: 204 files, 30.25 MiB, and `air/` with 29 files, 1.1 MiB, for the airports an operator opens.

- What the tour passed too far off was drawn afterwards by the original's plans: the 31 finished lots of the capitals (`tools/map_lots.py`) and the harbour of Puerto Esmeral (`tools/map_port.py`).
- `tools/place_check.py`: everything the game's tables point at stands on it.
- 6,000 chunks compared with that world (`tools/map_check.py`): none differs but for water, plants and lava that move by themselves.
- Nothing of a chance building is in it: no `street_dealer`, and the only stash crates are the 10 of the two planned insurgent camps. The seven streets and the wall of Sunder Well that stood under gang houses are laid again.
- All 59 places of the Ledger, 41 shops of the crime table, 264 outposts and bases, 205 gas stations, 73 oil fields and every site of the nation map stand.
- The 23 airports that stay closed until an operator opens them: `air/ID/X_Z.bin` has what opening one changes in the finished world, in the form of the other files. All 14,172 chunks of them were compared with the opened world: none is wrong. `ironhaven_intl_alone` and `valemont_intl_alone` are those two with the three lots their parks take over when the park is opened first.
- The original's own check refuses 21 of these 23 in the finished world; only `brinehold_brinehold_town_4_strip` and `valemont_park` pass. What it finds are mostly roads and paths of the map itself, laid before anybody opened the airport, and once a boulder of 75 blocks (it knows them up to 60). The files were made all the same.
