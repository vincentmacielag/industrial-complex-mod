# ic_rail

Trains, road traffic, roller coasters and go-kart tracks. The rules are here and call nothing of the game; `mod/area_rail.blood`
is the area that brings them into the world, with `rail_station`, `rail_freight`, `rail_gunmen`, `rail_commands`, `area_coaster`, `area_laps` and `area_traffic` beside it.

## What a player can do

| In the original | Rules | In the game |
|---|---|---|
| Read the departure board, buy a ticket at the desk or in the Trains app, wait on the platform, ride in the coach, get off at the other end | done | done, on the three lines of the nations world |
| Put a locomotive of their own on a line, paint and name it, drive it by notches, sound the horn, be paid for a run | done | done |
| Pull the emergency brake, shoot the engine until it stops, stand on the rails and be run over | done | done |
| See the lights flash and hear the bell at a level crossing | done | done |
| Lay a roller coaster block by block, with lifts, launches, brakes and loops, link up to six cars and ride it | done | done |
| Lay a kart track with timing strips and a board, drive laps against the clock | done | done |
| Meet cars, buses and trucks on the roads that brake, sound the horn, flee and can be wrecked | done | done, on the 567 roads of the nations world |
| Find cars parked in towns, at offices and plants, locked and part full, break into one and drive off; its place fills again after 20 minutes, out of sight | done | done, on the 934 places the original has in the nations world (`data/move/parked.tsv`, made by `tools/dump/ParkedCarsOracle.java`); ordinary worlds have none yet, and nobody has seen it in the game |
| Escort, rob or destroy an army convoy and change what a nation has in supply | done | done; nothing but the convoys themselves uses the supply yet (`nation_supply`) |
| Fight off raiders who ambush a convoy | done | done; nobody has seen it in the game yet |
| Hire on at the freight desk as a train's escort and be paid for the cars that arrive unrobbed | done | done |
| Fight off bandits who block the line | done | done, also with `/indc rail ambush`; in the game the train was seen to stop for them, not yet how they fight |
| Rob a boxcar with a thermal drill or bolt cutters | done | done: loot, the train's three guards, alarm and reinforcements, wanted stars and news |
| Watch a line being planned and built between two places: rails, embankment, viaducts, tunnels, level crossings, both stations | done | done with `/indc rail line X1 Z1 X2 Z2 [NAME NAME]`; that capitals of ordinary worlds are linked by themselves waits for those capitals (RL1 in `spec/open.md`) |

**People who walk and shoot** are in `mod/rail_gunmen.blood`: the guards of a train, bandits and raiders, shown to `ic_people` together,
since an area shows all of its people at once. `fight` steers them through `person_fights`. Bandits go for every player, raiders only for
those who hit one of them, and guards for who raises an alarm. The dead stay dead; bandits and raiders are not saved.

The original has no flat rides, park prices or guests. Its other rides (motorcycle, jet ski, submarine and so on) are in `ic_move`.
Not ported: carts that pick up animals, and coaster cars set on the game's own rails. A coaster train rumbles once, at its front car,
where the original's cars each do; its riders hear the inside of their car on top of that.

Models asked for are in `spec/rail_models.md`. All of them are there, those of the road traffic as other names of models that existed.
Train, coaster, convoy and cars were looked at in the game; a line the builder laid only on flat land.

## How it works

`path.blood` is the one way anything gets along: points, how far along each lies, what lies there (`flag`) and lean (`bank`).
Rails have a point every metre, so finding a place on them is a division; other paths keep their distances and are searched by
halves. `Path.at` gives the place, `Path.heading` the yaw and pitch, `Path.lean` the roll.

A look at land nobody has been to costs milliseconds (`tools/dump/HeightCost.java`: 6 to 7 on a busy server), so a step of a plan
looks once at most and no place is looked at twice while a way is searched. `find_way` in `mod/rail_works.blood` repeats steps until
the tick's time is used up, 3 ms for all of it, and goes on in the next tick. The line comes out the same.

What is built is counted, not timed: `Works.lay` and `Works.station` stop after the column with which they have looked at the world
or changed it `WORK_ROOM` times (`mod/rail_works.blood`), and at the end of eight metres. A column is read 32 blocks at a time.
What is not counted has ticks without other work: `Works.learn` asks for the numbers of the blocks, eight a tick, each clerk is
settled in a tick, and the last metre, with which the line opens and gets its timetable, is laid alone.
`Laying` says where in a metre a line is and which columns are done, `Rails.pad` how far its stations are; both are saved, so what
is built depends neither on the room nor on restarts.

| File | What it decides | From |
|---|---|---|
| `route.blood` | the way of a new line round water, hills, towns, stations, other lines and players' land; a plan from two places to a finished line | `Planner`, `LineJob` |
| `works.blood` | which block goes where: bed, bank, cutting, viaduct, tunnel, crossing, station | `LineBuilder`, `StationBuilder` |
| `lay.blood` | curves of a route, its height over the land, where it needs a viaduct or a tunnel | `Track.fromPolyline`, `Profile`, `Planner.relax` |
| `train.blood` | the cars, where each stands, speed limits, the engine's states | `Cars`, `TrainPose`, `Track`, `TrainManager.sim` |
| `driver.blood` | the throttle, waiting for the driver, what a run pays | `bigrides.LocoDrive` |
| `timetable.blood` | when trains leave, the station clock | `Timetable` |
| `board.blood` | what the departure board says | `Timetable.rows` |
| `net.blood` | stations and lines, a line's whole tick, owners, saves | `RailNet`, `TrainManager` |
| `freight.blood` | what an escort is paid, how long a boxcar's door holds | `Desks`, `Ambush`, `TrainManager` |
| `holdup.blood` | where bandits block a line, when they have robbed it, where guards get out | `Ambush` |
| `join.blood` | how a piece of coaster track joins its neighbours | `BaseRailBlock`, `RailState` of the game |
| `coaster.blood` | a coaster train on its blocks, the loop, the trail its cars follow | `rides.CoasterCar`, `CoasterTrail` |
| `laps.blood` | timing strips crossed, laps, best times | `karts.*` |
| `roads.blood` | the road map: where roads meet, the nearest one, ways at random and the shortest | `RoadNet`, `Route` |
| `traffic.blood` | how a car or a convoy drives, what hits do, supply of nations | `TrafficVehicle`, `TrafficData` |
| `street.blood` | a car that finds its own way, what is ahead of it, the convoys of a war | `TrafficVehicle`, `TrafficManager` |

The nations world brings its own lines and roads: `tools/rail_lines.py` and `tools/road_map.py` write them to
`mod/assets/indcomplex/data/rail`, and saves hold only what was added.

`Engine.tick` is a train's whole behaviour. The caller hands it `Orders`: where the ends are, whether the timetable lets it go,
what was seen on the rails, and the driver's notch or `AUTO`. It neither reads the world nor allocates. How long the test with
200 trains takes: `tools\t.ps1 rail test ic_rail -k 'two hundred trains' --release --slowest 1`.

## Proof

`tools\oracle.ps1 rail RailOracle -Normal -Get` writes `data/oracle/rail_*.tsv` with the original's own classes on real terrain:
curves, height, timetables, runs, the clock, the departure board and three driven runs. `move_train_*` come from `MoveOracle`, the
`transport_traffic_*` tables too. Numbers are compared bit for bit.

Not proved by rows, only read from the source: what a run or an escort pays and when a train stops waiting for its driver.

`LineOracle` writes `line_*` on real terrain: seven searches with every height the original asked for (six find a way), its corners
before and after `relax`, water, and the land before and after it built pieces of four lines and three stations, block for block.

`CoasterOracle`, `LapsOracle` and `RoadsOracle` write `coaster_*`, `laps_*` and `roads_*` the same way: how 1,098 pieces join, whole
coaster runs, laps, and on the real road map all links, 300 nearest places, 200 ways at random, 160 routes (119 find a way), eight
cars for two minutes each and four convoys. Roads, cars and convoys agree bit for bit. A coaster agrees within 1.0e-9 blocks,
1.0e-5 degrees of turn and lean and 1.0e-4 of climb; the lean of the cars behind is not compared, for ours take the front car's.

Not proved by rows: which places cars appear at, and what a car sees in front of it. In both the original asks the world.
