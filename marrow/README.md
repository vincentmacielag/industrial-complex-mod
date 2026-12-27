# Industrial Complex for Marrow

**Industrial Complex, created by Vincent Macielag ([github.com/vincentmacielag](https://github.com/vincentmacielag), [x.com/JoyfulDynamics](https://x.com/JoyfulDynamics))**

Run your own machine shop and defense company in a world of made-up nations: lathes, mills and whole production lines, ores, contracts, workers and robots, power plants, trains, ships, vehicles, guns, rockets and a crime side.

This is a changed version: Industrial Complex **0.3.8**, rewritten for [Marrow](https://marrowmc.com) and Minecraft 26.4.1 by [Bagel](https://github.com/G9Pedro). It is the first version of the port. Automated tests cover it, but nobody has played it from start to end yet, so expect faults. Please report them to Bagel.

What the original added in 0.4.0 to 0.4.3 is not in it, such as the new companies, warships, radar and air defense.

## What you need

To play:

- Minecraft Java Edition 26.4.1, [PrismLauncher](https://prismlauncher.org) and Java 25 (a JDK)
- Marrow 0.3.18, the version this was tested on. It also builds with 0.3.19, but has not been played on it yet.
  - Windows, in PowerShell: `$env:MARROW_VERSION='v0.3.18'; irm https://marrowmc.com/install.ps1 | iex`
  - macOS and Linux: `curl -fsSL https://marrowmc.com/install.sh | MARROW_VERSION=v0.3.18 sh`

To build it from this folder, also:

- [Blood](https://github.com/anomalyco/blood) 0.0.25 on your PATH, and a C toolchain for linking (on Windows the Visual Studio C++ Build Tools)
- Python 3 with numpy and Pillow: `python -m pip install numpy pillow`
- About 10 GB of free memory. The build took about 15 minutes on the PC it was made on.

It has been built on Windows and Linux, and played only on Windows.

## Build and play

There is no ready-made file in this repository, so build it once. In a terminal, in this folder (`marrow`):

```sh
python tools/stage.py
marrow fuse --compile out/pack-stage -o out/indcomplex.clot --mc 26.4.1
```

1. `stage.py` writes the generated tables and puts the mod and its packages into one folder, `out/pack-stage/indcomplex`.
2. `marrow fuse` compiles that folder into one file, `out/indcomplex.clot`, of about 90 MB.

Then make a new PrismLauncher instance with it. Put the **full path** of the file after `--clot`, because the instance loads it from there. Do not move or delete the file afterwards.

```sh
marrow install --prism 26.4.1 --create --name indcomplex --clot <full path>/out/indcomplex.clot
```

Start the instance `indcomplex` in PrismLauncher, make a **new world** and open the Tablet you start with. Its Guide explains everything.

- Marrow gives the instance 4 GB of memory. The original asks for 6 GB: if the game runs short, raise it in PrismLauncher under Edit > Settings > Memory.
- To install a newer build, close the game and run `stage.py` and `marrow fuse` again.
- To get a package for sharing instead, a `.marrow` file and its assets, run `marrow pack out/pack-stage/indcomplex -o out/release`.

## Good to know

- Worlds of the NeoForge version cannot be opened with this one.
- A server needs the mod too. Its settings are in one file, `config/indcomplex/settings.json`, and in `/indc set`. Playing this port on a server has not been tried enough to promise anything.
- E closes a page. On a page with a search it starts the search; Escape closes that one.

## Known limits

- The top 0.4 block of the sale sign, and up to 0.44 block at the top and the table end of the MRI scanner, cannot be clicked or stood on.
- The land office does not see chests and furnaces of others in land that is not loaded. Go there before you buy.
- Robots know a chest that was there before them once somebody has opened it.
- A chest renamed "keep" or "private" does not keep sorters out. Sneak and click it with an empty hand instead.
- A robot cannot be beaten down. `Pick up` on its screen gives it back with all it carries.
- The webcast of a launch shows booster and upper stage by turns, not side by side.
- Some roads of the nation map end early, most of them in Ironhaven, as in the world the map was taken from.

## What is different from the original

What you do and what it pays is meant to be as in 0.3.8. The differences you are most likely to notice:

- **Land:** oil plots are bought, shared and sold back like any other land. Land with an open build order cannot be sold until the order is cancelled or done.
- **Building:** builders wait and name the block in their way. A long railway or a large hall takes longer, so that the game does not stutter.
- **Shops:** a street trader refuses when you have no room, where goods used to fall on the ground. A gun shop opens the page with its licence at once.
- **Casino:** a table that is taken away pays out what was won and gives open bets back.
- **Crime:** a robbed till stays empty for its half hour through a restart. A bribed officer really opens the cell.
- **Fights:** soldiers, raiders and bandits take cover and fire in bursts of three; the damage over time is the same. A raid that no player sees waits.
- **Trains:** a train stops before a bandits' barrier, where it used to drive through.
- **Flying:** a hard landing damages the craft you fly. A fixed-wing drone turns back before it loses its signal.
- **Space:** a hired launch crew leaves jobs for the Moon to you. Suit weapons do not fire off the Earth, like all others.
- **Ordinary worlds:** towns, bases and ports are copies of those on the nation map, and never stand on what a player has built.

This version also has 55 small repairs that the original made after 0.3.8, up to 0.4.3. For example, a ship belongs to whoever launched it, refunds go back to the account that paid, stars say what they are for, and you can fire the gun of an APC when you are alone in it.

Not in this version: repairs for worlds made with older versions, and the original's test commands.

## What lies where

| Folder | What it is |
| --- | --- |
| `mod` | the mod itself: how the parts work together in the game, with its textures, models, sounds, recipes and texts |
| `core`, `host`, `ui`, `mesh`, `scene` | what all parts share: tables and settings, everything asked of Marrow, pages, models, things that move |
| `work`, `energy`, `market`, `lab` | machines and robots, power and mining, trade and orders; CNC programs, 3D printing, measuring and medicine |
| `site`, `build`, `rail`, `move`, `sea`, `space` | land and towns, buildings, railways, vehicles, ships, rockets |
| `realm`, `people`, `war`, `fight`, `guide` | nations and crime, people, raids and defense, guns, the Guide |
| `data` | the tables all of this is made from, the buildings of the map, and what the tests compare with (`data/oracle`) |
| `tools` | Python scripts. `gen.py` writes the generated tables, `stage.py` the folder to build from, `release_check.py` names files Marrow would refuse |

The code is written in [Blood](https://github.com/anomalyco/blood). Files named `*_tests.blood` hold the tests.

## Run the tests

The tests run inside a checkout of Marrow, where this folder has to be named `ic`:

1. Run `python tools/gen.py` in this folder. It writes the tables that git does not hold.
2. `git clone --branch v0.3.18 https://github.com/MarrowMC/marrow.git marrow-src`
3. Copy this folder to `marrow-src/ic`.
4. In `marrow-src/workspace.blood`, add the packages to the list `members`:

   ```
   "ic/build", "ic/core", "ic/energy", "ic/fight", "ic/guide", "ic/host", "ic/lab", "ic/market", "ic/mesh", "ic/mod", "ic/move",
   "ic/people", "ic/rail", "ic/realm", "ic/scene", "ic/sea", "ic/site", "ic/space", "ic/ui", "ic/war", "ic/work",
   ```
5. In `marrow-src`, run `blood test ic_core`. The other packages are named the same way: `ic_` and the folder. `blood test ic_mod` runs the tests of the whole mod and takes by far the longest.

`gradlew build` in the folder above builds the original for NeoForge, not this port.

## Credits and licence

Industrial Complex, created by Vincent Macielag (github.com/vincentmacielag, x.com/JoyfulDynamics). Copyright (C) 2026 Vincent Macielag.
Marrow port: Bagel, https://github.com/G9Pedro.

LGPL-3.0, see [LICENSE](LICENSE) and [COPYING](COPYING), with the additional terms in [NOTICE](NOTICE). It comes with no warranty.
Minecraft belongs to Mojang and is not included. This is not an official Minecraft product.
