# ic_sea

Ports, the ships that come to them, the shipyard, warships and the shipping company. Area 11: `mod/area_sea.blood`, `shipyard.blood`, `warships.blood`,
`ship_guns.blood`, `ship_hulls.blood`, `shipping_desk.blood`, `port_office.blood`, `places_show.blood`, `helipads.blood`, `crates.blood`, `parcel_scenes.blood`, `ferry.blood`, `flights.blood`, `ship_hold.blood`, `ship_crew.blood`, `deck_view.blood`, `bay_store.blood` and `yard_app.blood`, `yard_manager.blood`. Pure rules and pages; seats and players' boats are `ic_move`'s (which uses `hull.blood` and `shipping.blood` from here), trade is
`ic_market`'s, models are listed in `spec/sea_models.md`.

| File | What |
|---|---|
| `port.blood` | where ports are, their names, the layout of a standard port, days, when a ship is due |
| `freight.blood` | the freight jobs of a port, loading a hold, what a delivery or a cancel comes to |
| `crew.blood` | who is aboard and where they stand |
| `decks.blood` | what there is to stand on aboard, and how somebody walks there |
| `hold.blood` | breaking open its hold: time, reach, loot |
| `visit.blood` | the container ship's way in, at the quay and out again |
| `sea.blood` | ports and yards together: the harbor master's page and their save |
| `hull.blood` | how a hull lies in the water and sails; every ship uses it |
| `shipping.blood` | vessels and their damage, the hold, what the harbor master pays, fares and times of ferries. Parcels and their prices are the market's |
| `yard.blood`, `yard_page.blood` | a dry dock from the first plate to the launch, and its project board |
| `hull_blocks.blood` | which block stands where in a hull that is being built |
| `yard_tables.blood` | made by `tools/assets/gen_sea_tables.py` from the original |
| `war.blood` | warships: patrols, targets, guns, missiles, damage |
| `places.blood` | the atlas of the shipping company: ports, yards, airports, bays, and the ways between them |
| `cargo.blood`, `trips.blood` | the shipping company: accounts, stores, vehicles, crews; trips, firms, standing routes |
| `company_page.blood`, `company_save.blood` | its desk and tablet page, and its save |
| `shown.blood`, `spots.blood`, `truck_way.blood` | which vehicles are seen at a place, where they fit, and a truck's way over a road |
| `pads.blood` | helipads, crates that ship by themselves, where ticket booths stand, and their save |
| `ferry.blood` | the harbours ferries go to, fares, the counter's page |
| `flights.blood` | the 44 airports with their ticket counters, how long a flight takes, fares of those in the air |
| `own_port.blood`, `sea_route.blood` | ports players build: survey, licence, closing, the line's daily call; the search for their sea ways |

## What a player can do in the original, and here

"done" is in the game and tested against Marrow's pretend server; "live" was also seen in the real game.

| Original | Here |
|---|---|
| **Ports** (`naval`) | |
| Puerto Esmeral Harbor stands on the nations map | done: it is in the map (`tools/map_port.py`), with its five people; the game knows it, or any other standard port, once its desk loads |
| Ports along the coasts of normal worlds | done, `sea/wild_port.blood` and `mod/wild_ports.blood`, not yet seen in the real game |
| Ports that were never visited are known to the next one | done (`port_asks` in `mod/wild_ports.blood`) |
| Harbor master's desk: five freight jobs a day, load, deliver, cancel | done |
| A container ship comes every day, moors, is worked by two cranes, sails, and export contracts at the dock are paid | done |
| With nobody near, the visit still pays | done |
| Walking on the decks of the container ship, freighters and warships, their ladders and the gangway; one sails and turns with them | done, not yet seen in the real game; items and mobs do not ride along, and the ladders are not drawn |
| Breaking open the hold: a click on the hull from the quay, five seconds near it, loot once per ship; it and any hit raise the alarm with two stars | done, with the story in the news; a robbed ship keeps its containers in the picture |
| Hands and guards on the deck, who ride along; the guards shoot from there at who raises the alarm | done |
| Port staff, trucks and ferry stop at the port | missing |
| **Ships of players** (`naval`, `marine`) | |
| Patrol boat, cargo freighter, gunboat: place, steer, load, pack up; the freighter shows up to 4 containers by how full its hold is | done in `move`, the containers here, not yet seen in the real game |
| Hull plates mend them, 25% each; a sunk ship blows up and leaves hull plates and its cargo | done |
| Gunboat's and patrol boat's guns: the second seat aims, right click held fires, shells and rifle rounds from the bag | done |
| Jet ski, submarine | done in `move` |
| The 15 ship parts, the Marine Outfit Shop that makes them, their buyer and orders (`marine`) | done in the tables of `work` and `market` |
| **Shipyard** (`shipyard`) | |
| Buying a dry dock, project board, a hull that grows block by block in stages, welders, fitting out, flooding, gate, launching, selling, scrapping | done |
| Shipyards on the tablet: what is built where, welders, buying missing parts, bidding on ship orders | done; a hired manager bids, starts the ordered ship, hires the first welder, buys parts within the staff's limit and launches, while an owner or partner is here |
| "Made in" for every part on the board; scrapping hands the parts back at once, the rest waits there | done |
| Foreman and clerks at the yard | missing |
| **Warships** (`naval`, `ship`) | |
| Every gun, rocket box and machine gun of a warship turns, lifts and flashes by itself | done; the barrels do not spring back at a shot |
| Patrols, corvettes and frigates of nations at war: they sail, fight each other and players' boats, burn and sink | done, on the nations map |
| Players' bullets, rockets and blasts hit them, and the nation is after the player for ten minutes | done |
| A nation low on supplies sends fewer | missing: `realm` has no supplies yet |
| **Shipping** (`cargo`, `ship`) | |
| Dispatch desk and "Shipping co." on the tablet: buy trucks, ships and planes, hire crews, take loads from the board, send own goods, firms, standing routes, map | done |
| Loading Bay: goods in by hand, own or a company's; named, worn and enchanted things stay as they are, shulker boxes are refused | done; more than 8 KB written on one stack is refused |
| A coaster or freighter from the dry dock into the fleet | done |
| Own trucks fetch goods at the warehouses of mines and barrels at a refinery | done, `mod/mine_trucks.blood` from the desk, `mod/energy_ship.blood` from the page of a plot, `mod/oil_plots.blood` at a refinery, not yet seen in the real game |
| The haulage firm fetches goods at the warehouses of mines for a fee | done, `mod/mine_trucks.blood`, not yet seen in the real game |
| Estate warehouses: sorters put "ship out" chests into the Loading Bay's store and deliveries into the other chests | done, `mod/estate_ship.blood`, not yet seen in the real game |
| Hangar spaces: rent, buy, pay, give back; without a space no plane is sold, with unpaid rent it stays on the ground; a plane built on a site is sent there | done, `mod/hangar_spaces.blood` with the rules and the page of `build/hangars.blood`; not yet seen in the real game |
| A hired Manager books trips, hires a driver, stays within the staff's daily limit and takes his part; the business goes on, slower and dearer, while its owner and partners are away; no time runs on the due hour of a trip meanwhile, and the login tells how many waited | done, `mod/cargo_staff.blood`, not yet seen in the real game |
| Managers who stand in | missing |
| Planes, loads, stands and firms only at open airports: 23 of the 33 the company knows | done |
| Hired workers use a Loading Bay like a chest, on land of the account it serves | done; robots only hand on between machines, and work orders do not look into bays |
| Port Office: survey of a spot, sea route, licence, own warehouse, the line's daily call, a share of the firms' fees, closing and moving; `/cargoport` and `/cargo` | done, on the nations map; the survey is a page here, not lines in the chat |
| Trucks, ships and planes seen coming, standing and leaving at the places, their loaders, the owner's name above them; the desk says when a Loading Bay has no driveway | done; trucks come over a road within 96 blocks, else over a straight strip |
| Parcels: ways, fees and times, robbery, carrying, big orders, the page | done in `market`; `/ship` opens it |
| Shipping Crate: sneak and click with an empty hand picks a way; a won contract whose goods are all in it goes by itself; bought goods are set down in crates once their owner is within 70 blocks | done |
| One lorry with its driver comes for a parcel or brings it, also from the train and the harbour (`mod/office_trucks.blood`); helicopter, freight train and cargo drone; a container ship calls at a harbour near by | done, not yet seen in the real game |
| Helipad kit: $12,000, 13 x 13 blocks, a helicopter comes to the nearest one of the owner | done on the ground; on roofs missing: the lots of the home park are not here |
| Trucks, trains and drones outside the nations map | missing: the original asks the biomes between two places |
| Ferry: ticket booths with a clerk at the harbours, fare by distance, everybody at the counter and the vehicle they sit in, a sign over the booth | done on the nations map; a booth that the map brings is used, else one is built; `open_tickets(mut g, player, dim, x, y, z)` opens the counter nearest to a clerk; a horse or a boat of the game's own stays on the quay, the original takes it along |
| For operators: `/indc naval`, `/indc drydock`, `/indc ferry` | written: a container ship sent or moored, warships and battles, a hull finished at once, launching, ferry stops |
| Flights between the 23 open airports: the counter in the terminal, price and time by distance, everybody at the counter, boarding to landing, the fare back for who leaves, dies or is in the air when the server stops | done on the nations map |
| Flights from the other 21 airports | done: they sell once an operator has opened the airport (`/indc air open`) and all of it stands; until then the counter says that it is still being built |
| Clerks behind the airport counters | the people list has them at 5 of 23 airports, `site`'s `airports.tsv` will have them all; the counter itself sells everywhere |
