# ic_lab

CNC parts from the player's own G-code, 3D printers, measuring, and medicine from supplies to sale.
Ported from the original's `cnc`, `gcode`, `printing`, `metrology`, `pharma` and `pharmalab`.

The machines themselves, their jobs, the G-code simulator, its checks and the program wizard are in `work`. This package holds
what is not a machine: `measure.blood` (drawings, gauges, truing up), `lots.blood` (the lot records of the medicine lab),
`meds.blood` (what medicine does) and `bench.blood` (what players see on a desktop CNC and a stand, and the save).
What touches the game is in `mod\area_lab.blood`, `benches.blood`, `lab_meds.blood` and `lab_pharmacy.blood`.

## What a player can do in the original

"Done" means it works in the game and has a test. "Written" means the code is there but nobody has seen it work yet.

### CNC (desktop lathe and mill)

| What | State |
|---|---|
| Write a program over several lines, with colours and line numbers | done |
| Mark, copy and paste in it | done |
| See warnings while writing, with a jump to the line (as in the original nothing a player writes is an error) | done |
| See the tool path and the cut result before running | done |
| Generate a program with the wizard (12 templates) | done |
| Save to a program card, run from the card in any machine | done |
| Load the program of a card into the editor | written |
| Run it: stock is used up, 12 to 100 seconds, progress and line on the screen, stop gives the stock back | done |
| Get a part with the shape that was cut | done |
| Watch the tool, the spindle and the shrinking stock in the machine, with chips and sound | written |
| Edit a program card in the hand, away from a machine | done |
| Load a program out of a book the player carries (the machine has no slot for the book itself) | done |
| Load one of the two samples | done |
| Load a `.nc` file from `config/indcomplex/cnc_programs` | written |
| Save a program to `exports/indcomplex/cnc_programs` as `.txt` | done |
| Load a saved program again, from the same list | done |
| Put a part on a display stand, where it turns above its name | done |
| See the part's name and size when pointing at the item | written, for program cards too |

### Production lathes and mills

| What | State |
|---|---|
| Jobs with tools, inserts, wear, coolant, spindles, grades and batches | done (`work`) |
| True up a lathe or a mill with a dial indicator for better parts | done |
| The needle swings between the two readings while truing up | done |
| A machinist trues up by themselves, with both gauges in the chest | done |
| A robot does so too, with both gauges in its supply chest | written |

### Measuring

| What | State |
|---|---|
| Make calipers, micrometers, indicators and magnetic bases, and sell them | done (rows in `work` and `market`) |
| Measure a graded part: size, off nominal, pass, fail or too close to call | done |
| Measure a part of your own program | done |
| Measure what stands on a display stand | done |
| Inspect parts in the CMM quality lab | done (`work`) |

### 3D printers

| What | State |
|---|---|
| Four printers with 17 printed parts, from spools, powders and inconel | done (rows in `work`) |
| Drones and robots assembled from them | done (rows in `work`) |
| Buy the supplies from Layerline, sell trinkets to The Curio Cabinet and robots to nations | to be checked in the game |
| Watch the part grow in the printer, on a bed that sinks | written, with the models of `spec\lab_printers.md` |

### Medicine

| What | State |
|---|---|
| Nine lab machines from formula drum to packed medicine | done (rows in `work`) |
| A machine waits for a clean room: a roof and a GMP Air Unit within 12 blocks | done |
| Release packs in the QC lab, grade A, B or C | to be checked in the game |
| Orders take only released medicine of grade B or better; nobody buys what is half made | to be checked in the game |
| A medicine order is locked until every lab machine of its chain stands; the lock names the missing ones and their price | written |
| Lot records (`/pharmalab records`) | done |
| Check all your lab machines (`/pharmalab audit`) | done |
| Take medicine and feel what it does | done |
| The street kind crashes later | written |
| Buy medicine at a pharmacy counter | done |
| A pharmacy in every town | to be checked in the game |
| Rob a pharmacy's till and cabinets, which fill up again after 30 or 60 minutes | done, with the sirens and guards of `fight`; `realm` will take the cutting into its common way to break in |
| Buy street medicine from the dealer of a drug lab | written |
| Drug labs that appear in the world | written by `hideouts`, nobody has seen one in the game yet |
| Company headquarters of the four medicine makers | the desk is written, the building is to be checked in the game |

## Proof

`data\oracle\oracle_measure.tsv`, `oracle_setup.tsv` and `oracle_lots.tsv` come from the original (`tools\oracle.ps1 lab LabOracle -Get`).
G-code is proven in `work`: 54 programs with the same errors, warnings, path length, run time and result bytes.