# ic_work

Rules and state of machines, power, oil, data centres, robots, drones and staff. No Marrow calls: the host (`mod/area_work.blood`)
hands in what it needs of the world as closures and carries out what `Work` leaves for it (`stale`, `dropped`, `notices`, `booked`).

## How it fits together

- Everything that stands in the world is a row of `t.machines` with a `Role`. `Cell { role, idx }` points into the list of that role,
  `Work.cell_at(dim, pos)` finds it from any of its blocks.
- `floor.blood` is the one way in: `put`, `take_down`, slots, `takes`/`give`/`draw`, and `Work.tick`.
- A new kind of thing is a role, a list in `Work`, a line in each match of `floor.blood`, and its `touch`, `page` and `act`.
- `Work.page(cell, tab)` builds a screen as `ic_ui.Page`; `Work.act(cell, action)` does what was clicked and gives the line to say.
- An owner is a player's number (robots, orders, `placed`) or a market account, `"p:<number>"` or `"b:<company>"` (money, staff, hosting).

## Building on it (`energy`, `lab`)

**A machine family is rows, not code.**

1. `data/machines/machines.tsv`: one row per machine: footprint, `tier`, `speed`, `batch`, `power_kw`, `max_size`, and `jobs`, the parts it can make.
   `kind` ties it to jobs, `needs_power` makes it wait for power, `clean_zone` for a clean room.
2. `data/machines/jobs.tsv`: one row per part: `kind`, `tier`, `ticks`, `graded`, `insert`, `size`, `inputs` as `2*steel_plate|1*gear`.
   `only` names the one machine that may make it.
3. The block has to be in `data/registry/blocks.tsv` under the same id. Then run `python tools\dump\gen_tables.py` and `python tools\assets\gen_work_tables.py`.

Placing, breaking, slots, belts, arms, robots, shop orders, the page and the save work from the rows. Something that is not a machine with jobs
goes in `data/machines/devices.tsv` with a role (`store`, `node`, `tank`, ...). Only a new role needs code: `Role` in `data.blood`, a list in `Work`,
and its line in each match of `floor.blood`, `touch.blood`, `look.blood` and `pages.blood`; the compiler names each of them that lacks it, except where a match has a `_` line (`touch.blood`).
`Work` and `Saved` list the same fields: a new list goes in both, in `save` and `load`. `SAVE_VERSION` stays until the first release.

**Power.** There are no wires and no kW balance, as in the original: a place has power when a running generator covers it or town power is on there.
- To draw: ask `w.grid_powered(dim, pos)`. Ask rarely; machines do every 100 ticks (`tick_machine_at`). `power_kw` is only shown and billed, never subtracted.
- To feed: a row in `data/energy/generators.tsv` (`range`, `tank_ticks`, `own_fuels`, ...) for a machine of `machines.tsv`. `run_generator` burns the fuel.
  A source with rules of its own needs a list of its own that `grid_powered` also asks. Set `w.power_dirty` when a source starts or stops: lamps look again.

**Grades.** 0 is A, 1 is B, 2 is C, -1 has none. `finish_cycle` gives each cycle of a job with `graded = yes` one `roll_grade`: C from tier 0 and 1, B from tier 2,
then precision kit, tier, brand, collet, bench build and the operator's skill. It is stored in `Stack.grade`. The quality lab sets `Stack.inspected` (`tick_inspect`).
Something made elsewhere gets a grade by making its `Stack` with one. Random numbers come from `m.rand()`, so a save goes on with the same ones.

**A cell from outside.** `w.cell_at(dim, pos)`, then `takes`, `give`, `on_offer`, `draw`. These keep what the slots allow; do not write to slots yourself.

**Kits and bags.** A kit is a row of `data/materials/kits.tsv` (size of its yard) and its rows in `kit_plan.tsv`: boxes of blocks seen from the gate,
`u` right, `v` away, `h` up; `@id` places one of our machines, `load` fills its first slot. `kits.blood` turns a row into places, `mod/kits.blood` looks at the ground
and builds a little each tick. `Work.yards` is not saved: as in the original, a yard not finished at a stop stays as it is.
A backpack is a container in the dimension `BAG_DIM`; the item carries only its number (in `Stack.wear`), so its contents are saved with the other containers.
**What is here of your areas.** "Played" is reachable in the game and tested; nothing below was compared with the original in a live game.

| Area | Played | Rules only, not reachable | Missing |
|---|---|---|---|
| `energy` generators | all eight with both reactors, solar batteries, service kits, jerrycans, range and showing it | | |
| `energy` town power | lamps, switches, blackouts, sabotage as a crime, repair crew, accounts and fees, app "Town power" | | |
| `lab` CNC | desktop lathe and mill, G-code, stock removal, 12 wizards, program cards | | reading a program from a book, drawing the finished part |
| `lab` metrology | quality lab inspection, grade and mark on the item | | everything else |
| `lab` printing | whatever is a row in `machines.tsv` | | everything else |
| `lab` pharma | rows and jobs of the machines | `clean_problem` in `jobs.blood`: nobody sets `Machine.clean`, so **every machine with `clean_zone = yes` refuses to start**; `med_tooltip`, `cabinet_*` in `automation.blood` | lot records and release, tooltips in the game |

The host also leaves these fields of `Machine` at their start value: `perk`, `skill`, `serviced_until`, `build`, `lot_rank`, `damaged`, `setup_until`; and `Smelter.researched`.

## Files

- `data`, `model`, `multiblock`: tables, stacks and machines, footprints.
- `jobs`, `feed`: the one job engine, and how things pass items on (belts, arms, neighbours).
- `cnc`, `cnc_machine`, `wizard`: G-code, the desktop CNC, program templates.
- `power`, `oil`, `refinery`, `plot_page`: generators and town power, wells, the refinery plot.
- `oil_place`: where the refinery's things stand on its pad and what using them does; `mod/oil_site.blood` puts them into the world.
- `hosting`: data centre racks and hosting contracts.
- `planner`, `orders`, `robots`: what must be made, shop orders with the reason they wait, robots that do it.
- `staff`: hired people, wages, supplies bought within a budget, work while the owner is away, loads a hired driver is out with (`drives`; the host picks load and truck, `mod/move_haul.blood`).
- `drones`: cargo drones and pads, and which chunks have to stay awake because work goes on without a player near.
- `plants`, `automation`: plant contracts; stores, chip and medicine names, locked cabinets.
- `kits`: yards built from one item.
- `touch`, `names`, `pages`: the click before any screen, titles, screens.
- `work`: the state, its save (`SAVE_VERSION`), and a far machine's elapsed time.

## Tests

`work_tests.blood` holds worked examples and properties (items are conserved, elapsed time equals ticking, save and load agree),
`oracle_tests.blood` compares with tables dumped from the original. Run `tools\t.ps1 work test ic_work`; after a change under
`data/` run `python tools\assets\gen_work_tables.py` first.
