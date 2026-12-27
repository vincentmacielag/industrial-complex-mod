# Industrial Complex mod package

`lib.blood` holds `register_content`; every id, number and name comes from the registry tables.
No block, item, entity, tab or sound id is written in Blood code.

## Tables at fuse time and at run time

`register_content` runs inside `marrow fuse --compile` with no capabilities, so it cannot open
files (`std.sys.Fs` is not allowed in its signature). `ic/tools/dump/gen_tables.py` reads
`ic/data/registry/*.tsv` (shapes.tsv is split into shape_defs.tsv + shape_states.tsv) and
embeds each as a raw `str` constant in `ic/mod/out/tables.blood` (inside `out/`, ignored by
`ic/.gitignore`). The live rig (`ic/tools/live/run.ps1`) runs that script before every fuse.
`register_content` (fuse time), the exported `block_count`/`item_count`/`entity_count` and
`tests.blood` (run time) all read those constants through `ic_core.Table.parse(...)`.

Proof: `blood test ic_mod` parses 681 blocks, 1615 items and 80 entities and reads real cells
(hardness, tool, stack, durability, food, attributes) via `ic_core.Table`; `marrow fuse`
produces an `MCNT` of those counts (mcnt=2492 records incl. tabs/sounds/props) and the live game
gives/places them. `ic/tools/assets/convert.py` builds `ic/mod/assets/indcomplex` and
`ic/mod/data/indcomplex` for 26.4.1 (missing blockstate/model/texture total: 0); terrain is `ic/tools/worldgen_pack.py`. Shape states
come from `ic/tools/dump/IcDump.java` (`shapes.tsv`, 11702 state rows) and are registered as
`MSH2` boxes under the dump's state index.

## Adding an area

1. One line in `enum Area` in `areas.blood`, one in `AREAS`, a save name and a number that never change. The compiler then names every
   `match` that has to know the area.
2. `area_NAME.blood` with the entry points called there; `area_work.blood` is the example. Rules and pages stay in the area's own pure
   package, which depends on `ic_ui` and, if it shows things in the world, `ic_scene`.
3. Its blocks come from `NAME_blocks`; place, break and use events of those blocks reach only that area.
4. `NAME_save` and `NAME_load` handle one blob with a version of its own. Reading, copying a bad one, telling players and writing only when
   changed is done in `saves.blood`. A save must carry ids, not table numbers, or the next version of the tables mixes everything up:
   see `work/names.blood`.

## Screens

A screen is an `ic_ui.Page`, built on the server from state: `NAME_page(g, view) -> Option<Page>`. `Game.open(player, View {..})` shows it. Open
pages are built again every 4 ticks and after each action, and sent only when their bytes changed; `.None` closes the screen. The client draws
any page, so an area never writes drawing code.

What a player does arrives in `NAME_act` as `Action { verb, a, b, text }`, already checked for player, screen, state and distance; money,
owner and stock are for the area to check. Verbs start at 10. `text` holds all fields of the page, one per line. `View.anchored = false` is for
screens that are not about a place, such as the Tablet. Item slots 0.. belong to the area (`NAME_slots`, `_get`, `_set`, `_room`, `_first`);
moving stacks is done in `hands.blood`.

An area shows up on the tablet by adding tiles in its case of `area_apps`: `App { order, label, item, color, badge, view }`, smallest `order` first.
`g.go(player, view)` opens a screen from another one and Back returns there; `g.turn(player, view)` changes what the same screen is about.
`area_enter` sees every view that is opened, whichever way, and may prepare it. Anything a player types is in `commands.blood`: answer a
command that is ours, give `.None` for the rest.

The guide's text is `data/registry/guide.tsv`, written from the original by `tools/dump/GuideDump.java`; run `tools/assets/gen_guide_table.py`
after changing it. A step is paid when its `needs` hold (`need_met` in `area_tablet.blood`): "prop", "standing" and "wanted" wait for the areas
that know land, nations and police.

Live tests find widgets by id: `title`, `close`, `back`, `tile.LABEL`, `row.KEY`, `bar.LABEL`, `b.VERB.A.B`, `l.VERB.A`, `f.VERB.A`, `s.SLOT` (the player's own from
100), `tab.N`, `tip.name`. `tools/assets/gen_mod_proof.py` has the steps to write a scenario with.

## Things in the world

Vehicles, people, moving machine parts and projectiles are props, not entities. Server side, in any area:

    g.scene.put(ic_scene.prop_id(a.number(), n), ic_scene.Prop { model: ic_scene.model_key("truck"), dim: 0, x: 1.5, y: 64.0, z: 2.0, yaw: 0.25 })
    g.scene.remove(id)

`put` as often as you like: the same values again cost a lookup and send nothing. Angles are in turns. Give what turns evenly a `spin` and leave
`phase` alone, then it is sent once. `far` is how many blocks away it is seen. Each player gets what is near them, in their dimension, 10 times
a second up to 64 blocks and less often beyond; new props come in the next tick.

Client side, in a draw hook: `for i in 0..c.stage.len() { let p = c.stage.at(i, seconds()) .. }` gives each prop as it is at that moment, moved
smoothly between two words from the server. `c.stage.id(i)` is the id it was put under. No allocation in either half once warm.

## Server and client

The two halves run in parallel and never share state: `Halves { game, client }` holds a box for each. The client sends actions and gets pages and
props back. The acting player is always the packet's sender. Packets that cannot be read are dropped and logged.

Grade, wear and "inspected" live on the item stack itself (`indcomplex:stack`), so stacks merge only when they are equal. What is on the cursor
of a screen is the game's own carried stack.

Saves: `NAME_save`, one per area. One that cannot be read is copied to `NAME_save_bad_N`, the copy is read back, and players are told in chat;
without a verified copy, or with a save from a newer version, that area is not saved in this session and the original is left alone.
