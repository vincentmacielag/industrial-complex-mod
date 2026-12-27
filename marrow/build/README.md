# ic_build

What stands on a player's land and opens, goes up or gets carried away: garage doors with keypads and remotes, builder firms, sites and
campuses, hangars, movers, shop fixtures. Rules and pages are here; `mod/area_build.blood` (doors, area 13) and `mod/builders.blood` (crews)
are the parts that touch the world. The courier for stolen goods is in `realm/underworld.blood`, hired in `work/staff.blood`.

| File | What |
|---|---|
| `doors.blood` | one door of any size and style, its run, its lock, keypads, remotes |
| `plans.blood` | the price list and every plan of the builder firms, walls laid out of their pieces |
| `jobs.blood` | prices, refunds, which blocks change in what order, the pace of the crew |
| `builder_pages.blood` | the Builders app |
| `fixtures.blood` | goods on show, sign boards, two blocks high fixtures |

Plans and prices: `tools/oracle.ps1 build BuildOracle -Get` writes `data/building/` and `data/oracle/build_*.tsv` with the original itself,
`tools/build_pack.py` packs them into `mod/assets/indcomplex/data/build/plans.bin`.

## What a player can do in the original, and here

**done**: works in the real game. **tested**: its tests pass, not yet seen in the real game. **written**: code is there, its tests have not
passed yet. **part**: some of it, the rest is named. **missing**: nothing yet. **other**: belongs to another area. Kept true with every commit.

### doors
| What a player can do | Numbers | Here |
|---|---|---|
| Buy or craft a whole garage door | 3x3 $270-405, 5x4 $575-875, 7x5 $980-1,120; 5 styles, 7x5 only steel, white, red | written |
| Place it whole, centred on the spot clicked | free space, build rights, a frame between doors of one style | done |
| Build other sizes from panels | up to 128 panels act as one door | done for a panel on an open door, the rest tested |
| Open and close it with a click | 1.2 s for a full run | done |
| Be refused at a locked door; let yourself out from inside | owner and partners, else placer and company; 6 blocks behind it | tested |
| See a closing door stop for people, items and vehicles | does not start when blocked, opens again when blocked midway | done for a player in it; items and stopping midway tested, not with a vehicle |
| Work it with a wall button | nearest door within 4 blocks, 3 up or down | written |
| Set and enter a keypad code | 3 to 8 digits; 5 wrong ones lock for 30 s | tested |
| Use a remote, on foot or in a vehicle | 24 blocks, 0.5 s | done on foot |
| Drive it with redstone | on opens, off closes | done, not for unowned doors in towns |
| See your robots open it | 2 blocks, open for 8 s | tested without a real robot |
| Take the whole door down by breaking one panel | drops the door, or its panels when the size is not for sale | tested |

### construct
| What a player can do | Numbers | Here |
|---|---|---|
| Open Builders on the tablet: Buildings, Walls, My jobs | app order 41 | done |
| Open it with a Site Planner or Wall Planner | $150 | written; `war` decides about its own Defenses page |
| Claim nine chunks with a Land Grant | $750 plus $300-2,400 a chunk | tested |
| Buy or craft fortified blocks | 65 blocks, $6-40 | other (`market`, `work`) |
| Compare three firms by price and speed | x1.4, x1.3, x1.4 with speed 1.6 | tested |
| Order a facility or a big hall | $2,500-10,000,000; halls only on open natural ground | tested block for block against the original, ordered in the game only as a tower and a fence |
| Order a fortification | 8 pieces, 3 tiers, $1,200-60,000 | done for a gatehouse, the others tested |
| Pick a national style or a look | up to 11 styles, 4 looks | tested, without pictures |
| Put down the outline, turn it, confirm | within 200 blocks, quarter turns | done, in the world and on the map |
| Draw a straight or bent wall and choose its gate | 4 to 256 blocks, $45-400 a block and $800-4,500 | done for a straight one with its gate, bent tested |
| Be told before paying what is in the way | land, containers, overlap, height, money | written |
| Watch scaffolding, a crew and the building go up | 1 to 4 minutes, 2 to 4 people, stops while nobody has it loaded | done; that it stops while nobody has it loaded is tested |
| Follow it by percent and be told when it is done | 99% until done | done for the message, percent tested |
| Cancel | 90% of the part not built, less the list price of launch pieces that are up | tested |
| Upgrade a fortification or wall in place | 1.15 times the difference | tested |
| Walk through your own gate | 4 blocks, looked at every half second | done, also after a restart; your guards do not open it yet |
| Open the VIP gate of a casino | $10,000 wagered in chips; stays open 6 seconds, longer while somebody stands in it | done, also a gate put in the place of an open one and one saved open; shutting after a crash tested |
| Find it shut while raiders are near, also for you | 16 blocks, 6 up or down | done with the raiders of an ambushed convoy, `Part.raider`; raid troops come with `war` |
| Get a working ammo dump, command post or barracks | | part: the block is put there, `war` owns what it does |

### turnkey (rows kept by `campus`)
| What a player can do | Numbers | Here |
|---|---|---|
| Add equipment to an order, with or without generators | list price and 10% an item | written |
| Open Equipment; buy a package or one spot | 6 packages, 12 buildings at once | tested |
| See the machines appear once the building stands; read why one waits; get it refunded | 100% back | tested |
| See coloured frames on the floor and fill a spot by hand | within 72 blocks | written |
| Power the site from its generators and pay only for the rest | 10-150 kW, reactor 600, fusion 2,000 | tested |

### estate (rows kept by `estate`)
| What a player can do | Numbers | Here |
|---|---|---|
| See what fits on a parcel | 33x25, 51x39, 97x65 | done |
| Open "Your site"; name it; switch between sites | 32 characters | done, naming and switching tested |
| Grow it by a strip, a plot or the next size; join a plot next door; sell a piece | 48-192 deep; 96 to 608; 85% back | tested |
| Let a company run a building; share its warehouse or not | | tested |
| Pick and order a facility or a ready layout | 19 kinds, $37,800-6,300,000 | done for a small headquarters, the others tested |
| Be refused oil works on a site | | done |
| Run big aerospace machines inside a finished plant | rank 4 to 6 | tested |
| Hire, fire and follow sorters; mark chests for them | $55 a day, 8 a site, 64 chests each | done for hiring one, the others tested |
| Ship from the warehouse and get deliveries into it | needs a Loading Bay | done by `sea`, `mod/estate_ship.blood`; not yet seen in the real game |
| See, rent, buy, sell a hangar; send an aircraft there | 2, 4, 8 spaces; $14,000-45,000 a day; $2.8M-9M; 50% back | done by `sea`, `mod/hangar_spaces.blood`; not yet seen in the real game |

### campus (rows kept by `campus`)
| What a player can do | Numbers | Here |
|---|---|---|
| Open Sites and see every order with its state | app order 43 | missing |
| Survey a layout or a building for nothing, read its plan, confirm | 10 layouts, 5 buildings; deposit 20% or the first step | missing |
| Order the Anvil add-on on launch ground | $110,000 | missing |
| Pay the next step or all, also from headquarters | $5,000 at a time from there | missing |
| Watch crew and crane, also while away | 2 orders at once | missing |
| Read why it waits; skip a building; cancel | 90% of what is not done | missing |

### movers (rows kept by `estate`)
| What a player can do | Numbers | Here |
|---|---|---|
| Book movers for one of your properties and tick what goes | $750-20,000 | tested |
| Wait for the truck, or cancel before it comes | 60 to 300 s, all back | tested |
| Get everything set up at the new place, or set down what is left | 4 turns are tried | tested |

### fencerun
| What a player can do | Numbers | Here |
|---|---|---|
| Hire a courier on the Staff page | $350 a game day, 2 at most | done |
| Send a courier or a runner with stolen goods and marked cash | keeps 20% or 30%; couriers go first, one runner at a time | done for a courier with goods, runner and cash tested |
| Sell what lies in chests on your own land | loaded chunks; with partners only chests you placed | done, with partners tested |
| Wait for the money, also while offline with a Manager | 120 to 480 s, paid when you are back | done while online, offline tested |
| Get the goods back when the fence is gone or the courier was let go | what does not fit waits | tested |

### fixtures
| What a player can do | Numbers | Here |
|---|---|---|
| Place shop fixtures and lights | 18 kinds, $3-24, light 7 to 15 | other (plain blocks of `mod`) |
| Put down a shelf, wall display, fridge, clothes rail or directory two blocks high | needs both blocks free | done; under a ceiling it stays in the hand and the grass there stays, and either half takes the other with it |
| Change the goods shown | 15 looks, fridge 4 | done for a fridge |
| Join sign boards and colour them all | 6 colours, 64 boards | done for two boards |
| Have a counter's corner meet the counters beside it | | done |
| Open a market directory and set a waypoint | sellers 96 blocks, streets 192 | other (`maps`) |

### living
| What a player can do | Numbers | Here |
|---|---|---|
| Walk into towns, roads, bridges and piers that were built as they came near | 48 towns | other (`site` puts the finished map into new chunks) |
| Buy new houses and bare lots | 192 houses, 192 lots | written; a shop lot of the home park done |

## Not as in the original

- The original has no elevators, escalators or conveyors for people, and no rent for homes: rent exists for hangars and for mine and quarry plots.
- Tracks and roll of a garage door show only on open or passed cells.
- A door that opened for a robot and could not shut because something stood there tries again; the original leaves it open.
- Partners of a company count as such when they have standing with it.
- The keypad's page stays open after the right code.
- In a world without land for sale builders may be ordered on any ground. With land, the whole footprint has to be the player's own.
- A finished building keeps no list of its blocks: they are worked out again from its plan, turn and place.
- Doors have no holes after explosions, and hired workers do not open garage doors.
