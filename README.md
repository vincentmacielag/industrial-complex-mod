# Industrial Complex (Minecraft mod)

**Created by Vincent Macielag** · [GitHub](https://github.com/vincentmacielag) · [X: @JoyfulDynamics](https://x.com/JoyfulDynamics) · [Portfolio](https://vincentmacielag.github.io)

Minecraft Java Edition 1.21.1, NeoForge. Run your own machine shop and defense company in a world of made-up nations.

- CNC lathes and mills, 5-axis machines, wire EDM, waterjet, plasma, presses, robots and full production lines
- Ores for aluminum, titanium, nickel and Inconel
- Contracts, exports, hiring workers and robots, power plants
- Nations with their own towns and architecture, trains, ships, vehicles, guns and a crime side

## Download

Get the latest zip from **[Releases](https://github.com/vincentmacielag/industrial-complex-mod/releases/latest)**.

## Install

1. Install NeoForge for Minecraft 1.21.1 (21.1.268 or newer) from https://neoforged.net and choose "Install client".
2. Put the .jar from the zip in your mods folder (Windows: press Win+R, type `%appdata%\.minecraft\mods`, Enter).
3. Give the game at least 6 GB: Minecraft Launcher > Installations > NeoForge > Edit > More options, change `-Xmx2G` to `-Xmx6G`.
4. Play the NeoForge profile, make a new world and open the Tablet you start with. The Guide app walks you through everything.

Prism Launcher, Modrinth App or CurseForge: make a NeoForge 1.21.1 profile and drop the jar in its mods folder.

Multiplayer: the server needs the same jar (NeoForge server, 6 GB or more).

## Source code

The code here is version 0.3.8, the same version as the download. All textures, models, buildings and sounds were made for this mod.

- `src/main/java`: the mod code
- `src/main/resources`: textures, models, buildings, maps, recipes and text
- `src/main/templates`: the mod info file

### Build it

You need Java 21 (a JDK) and an internet connection the first time.

```
./gradlew build
```

On Windows use `gradlew.bat build`. The jar ends up in `build/libs`. To start a test game run `./gradlew runClient`.

## License

LGPL-3.0, see [LICENSE](LICENSE) and [COPYING](COPYING). You can use, change and share this mod. If you share a changed version, share its source code under the same license.

Copyright (C) 2026 Vincent Macielag. Every copy, port and changed version must keep the credit to Vincent Macielag with the GitHub and X links. The exact terms are in [NOTICE](NOTICE).

The Gradle project setup comes from the NeoForged MDK template (MIT, see [TEMPLATE_LICENSE.txt](TEMPLATE_LICENSE.txt)). Minecraft belongs to Mojang and is not included. This is not an official Minecraft product.

## Contributions

Versions and ports of this mod made by other people. Each one has its own branch here, and the credit for that work goes to the person who made it.

| Version | Made by | What it is | Where | Status |
|---|---|---|---|---|
| Marrow port | Bagel | Industrial Complex running on Marrow | [`marrow` branch](https://github.com/vincentmacielag/industrial-complex-mod/tree/marrow) | In progress |

Made your own version? [CONTRIBUTING.md](CONTRIBUTING.md) explains how to get it listed here.

## Contributing

Pull requests are welcome. By sending one you agree that your changes are under the same license and that the credit in [NOTICE](NOTICE) stays. You get credit for your own changes. See [CONTRIBUTING.md](CONTRIBUTING.md) for the steps.
