# ic_site
The nation map, land and lots, captured buildings, roads. Pure rules; `mod/area_site.blood`, `mod/map_build.blood`
and `mod/captured.blood` connect them to the game.

## For other areas

### Place a captured building
```blood
let .Some(plain) = g.captured.get("property_shop") else { return }          // ic_site.Pack.entry_ids lists the names
let shape = ic_site.transform_packed(plain, ic_site.MIRROR_NONE, turns)     // quarter turns clockwise
let job = Placing.new(shape, dim, x, ground_y, z)                           // lowest corner, height of its ground
if job.step(200) { /* it stands */ }                                        // once a tick, up to so many blocks
```
- `shape.w` and `shape.d` are its size after turning. `job.done` of `job.total()` is how far it is.
- What hangs on something (torches, signs, doors) comes last. Ground that is not loaded makes `step` wait.
- `shape.spawns` are the people and things that stood in it (`role`, `entity`, position, `yaw`), turned with it.
- `shape.block_entity` holds chest contents and sign texts. `Placing` writes the signs; loot is up to the area that raises the house.
- Block numbers for single states: `state_number(name)`.
- `Placing` is not saved. Keep the name, turn, place and `done` in your own save and make it again.
- Buildings a player orders, with crew, refund and upgrade, are in the `build` package.

### Ask who owns land
```blood
let why = g.ground_refused(player, dim, ic_site.Area { x0: x0, z0: z0, x1: x1, z1: z1 })   // "" or a sentence to show
match g.realty.land.at(x, z) { .Free => .., .Park => .., .Sale { lot } => .., .Owned { deed } => .. }
```
- `ground_refused` looks at the whole piece and knows partners, companies and admins. Ask it before taking money.
- `land.deeds[deed]` has `owner`, `company`, `partners`, `area` and `what`. Keep `Deed.id`, never the index.
- Single blocks placed, broken or used by a player are already refused by `land_refused`.
- Only the nations world has lots; elsewhere (`g.realty.open` is false) nothing is refused.

### Police stations
`g.police_station(x, z)` is the nearest one, or `.None` in a world without the map. A `Station` has `name`, `nation`,
`front` (where the released walk out), `desk`, `pad` with `pad_yaw`, six `bays` and four `cells`; a cell has `spawn`,
the lower half of its `door`, and `intercom`. There are eleven: every capital and the spawn town.

## Modules
- `land.blood`, `land_pages.blood`: lots, chunks and parcels, deeds, prices, partners, companies; their screens.
- `natmap.blood`: heights, nations, sites and roads of the map.
- `maps_*.blood`: every map a player sees: `land` paints tiles into one picture, `view` is the window on it, `marks` the layers and what is told, `book` the page beside it, `sheet` the symbols.
- `built.blood`: what stands on the map, packed by chunk, and what to change in a chunk to make it so.
- `stations.blood`: police stations.
- `pack.blood`, `blocks.blood`: captured buildings, turning them.
- `roads.blood`: a road or track in pieces of eight steps, with bridges, walls, lamps and trees cleared. Nothing in the game
  lays one yet: kept for the roads between places of ordinary worlds (row W32), with `map_gate`, where a road meets a site.
- `placement.blood`, `blend.blood`, `routines.blood`, `tables.blood`: where works may stand, joining ground,
  lamps and windows by the hour, price tables.

## Data
- `site/pack.bin` (6.1 MB, only for tests and tools): 865 captured structures, 80 town plans, 20 building indexes.
  `tools/pack/shipped.py` takes the 23 houses the game raises by itself (`data/law/hideouts.tsv`) into the mod's own, 80 KB. A new row there: run it.
  `tools/pack/pack.py` makes it, `tools/pack/verify.py --write-sums` checks it.
- `mod/assets/indcomplex/data/site/natmap.bin` (2.8 MB): the nation map.
- `mod/assets/indcomplex/data/site/map/`: what the original built on the whole map. `tools/dump/SiteTour.java` has the
  original's server build it, `tools/map_cut.py` packs it.
- `data/world/road_caps.bin`: 40 real roads before and after. `data/world/road_work.tsv`: the most work each of their
  pieces may take.
- Readers take plain bytes, so how a file is wrapped in the release does not matter to them.

## Proof
- `data/oracle/site_*.tsv` come from the original (`tools/dump/SiteOracle.java`): prices, placement, plans, 2,850 map
  samples, 663 gates.
- Every block of the 40 roads equals the original's, saved and loaded between pieces.
- Tests count work, never time.

## Missing
See `AUDIT.md`.
