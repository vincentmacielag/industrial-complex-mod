Power plants, town power, mines and the steel mill. Rules, tables and screens; `mod/area_energy.blood` connects them to the game.
Generators, lamps, substations, blackouts and the accounts of town power are `work/power.blood`'s.

| What a player can do in the original | State |
|---|---|
| Generators, solar and wind power machines and lights in range | done, in `ic_work` |
| Switches, street lights, floodlights, battery banks | done, in `ic_work` |
| Cut a substation: ten minutes of blackout, two stars, an alarm and a line in the papers | done, in `ic_work`; the map's 77 substations are put in place here |
| Town power for a property: 3 free days, then a daily fee; whoever gets the land starts anew, a move to the own company changes nothing | done; own generators on the site make the bill smaller |
| App "Town power" | done |
| The towns' own lamps go out with the country's power or a substation | done |
| App "Power Plants": prices, contracts, map | done |
| Sell parts at a plant's trade desk, contracts with a shared bonus, good will | done, by clicking the clerk |
| A plant that is hit stops, the country goes dark, the right part or ten minutes bring it back | done for this mod's weapons, TNT and creepers, see `plant_shaken` |
| Delivered parts are seen in the hall | done, laid out of blocks as in the original, with the label that names size and part |
| Turning rotors, steam, smoke and flames at a plant | done, `mod/energy_seen.blood` |
| The pumpjacks of the oil fields stand there and move, also one that a player puts down | done, `jack_stands` in `mod/energy_seen.blood`: not seen in the real game yet |
| Showpieces: eight real parts at real size that players put up | done, `mod/energy_seen.blood` |
| An oil plot's land is cleared and levelled, and the ordered refinery built in one of four looks | done, `mod/oil_site.blood` |
| Refinery units, tanks, lamps and drums stand on the pad; units set and taken back by hand; barrels poured in | done, `mod/oil_site.blood` and `work/oil_place.blood` |
| App "Refinery": plots for sale, one's own; a starter set and a whole crew with one button | done |
| The refinery's hired people go their rounds and say what they do, to strangers only that they work for someone else | done, `oil_says` |
| A partner over their limit is told so, and nothing is charged | done for plot, building, equipment and hiring |
| Wars and oil shocks move the refinery's prices; the papers write of a move of 12% or more | done |
| Pickup of barrels by one's own shipping company: a free truck takes 64 or more to the warehouse at the nearest port, also while the owner is away | done, `sea/pickup.blood` and `mod/oil_plots.blood` |
| The plants' own staff, who all open the trade desk | done, they are among `people`'s people of the map |
| App "Services": machine service, installers, robot setup and programming, house calls | done; a house call also cures poison and the like |
| App "Mines": access, plots bought or rented, crews, robots, battery packs, tools, warehouse, selling, supplies | done |
| Mines go on while everybody is away, on the manager's shifts, for twice the wage | done |
| Miners and mining robots are seen at a plot: they dig, one at a time carries to the warehouse, a stopped crew stands still and says why; those of a plot of one's own, not a company's, are "Your miner" and "Your mining robot" | done, `mine_crews` in `mod/energy_mines.blood`; pickaxe, jackhammer and raw iron in their hands: not seen in the real game yet |
| Claim desk opens its plot, for employees of a company without its buttons; a mining robot in the hand starts work there | done, `mine_use` in `mod/energy_mines.blood` |
| The ore counter opens the player's own section of the warehouse as a chest, also after the rent has ended | done, `mod/energy_store.blood`; anything that is neither ore nor a plain stack or tool stays out |
| Robots, battery packs and tools come back into the hands when a player ends the rent or sells the plot | done, `plot_home` |
| A plot only goes to a company, or back to a person, that has access to its mine | done, `move_gate` |
| A hired manager sells ore from a full warehouse, eight stacks a round, also while the owner is away | done, `mine_managers` |
| A delivery that has to wait is told once | done, `tell_waiting` |
| Ore and rock of public mines grow back | done |
| Mines shut while the player's country, or the player alone, is at war with theirs | done, `war_shuts` |
| Jackhammer: five blocks of a vein, three abreast, charge from power cells, charge and mode under its name | done; without charge it tires the arm, the original slows the tool itself |
| Dynamite, blasting charges with their detonator (its count of charges under its name), ore scanner, hard hat lamp | done |
| Drill rig: bit, cell or grid power, chests beside it | done; a bit lasts eight blocks, as in the original |
| Explosions shut plants down and cut a substation's town off, and what they blow out of a mine grows back | done, for TNT and creepers too |
| The warehouse building of a mine: the first buyer picks one of four looks, it goes up when its ground is free | done; the original also refuses land somebody spent a minute on |
| Hoppers and belts bring a claim desk battery packs and tools, a hopper below takes them out | done, `rack_in` in `mod/energy_mines.blood`, through `mod/hoppers.blood` |
| Nobody breaks or blows up a warehouse, its racks are only for show | done |
| Loads go to a chest or barrel of one's own, now or each new one, for a carrier's fee | done; only containers put up or opened since the player owns the land |
| Loads go to the mill by themselves, ingots to a chosen chest | done |
| Mine goods into part bins | done |
| Mine goods into the store of one's shipping company, at a Loading Bay, port or airport on the same land: with an own truck or the haulage firm | done, `sea/pickup.blood` and `mod/energy_ship.blood` |
| A generator shows how far it reaches | done, 20 seconds; blue while a generator is held |
| App "Mill": ore to ingots, the same metal or a trade, fee in money, credit or ingots | done, from the hands, chests and mine warehouses, to a chest or the player, by drone when a pad of theirs has one; partners see and redirect the orders of their company |
| In an ordinary world way, fee and time of the mill count to the first steel mill, smelter, titanium works or foundry the world placed, to the town while there is none | done, `mill_works` |
| Alloys at the mill after research | done |

Money moves in two steps: the host fills `Mines.purses`, the rules pay out of those and note `bills`, which the host then books.
`tools/mine_facts.py` makes the mine tables from the original's source.
`tools/power_facts.py` reads plants, staff, substations, lamps and orders out of the original's finished world.
After a change to `data/energy` run `tools/assets/gen_energy_tables.py`.
