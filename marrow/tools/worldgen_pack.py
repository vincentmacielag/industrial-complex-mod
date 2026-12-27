#!/usr/bin/env python3
"""Writes the nation map as Minecraft 26.4.1 world generation data (vanilla codecs only).

    python tools/worldgen_pack.py ../ref/ic-src MINECRAFT_CLIENT_JAR

Heights and biomes are rasters of 8-block cells, one byte each, that Marrow's own density function `marrow:grid`
reads (Marrow 0.3.9 or newer): 4,096 rows from north to south of 4,096 bytes from west to east, compressed with
zlib, in data/indcomplex/marrow_worldgen/. The game's own `upscale` interpolates between the cells exactly like the
original's bilinear height function. tools/worldgen_same.py proves that two versions of these files give the same map.
"""
import json
import pathlib
import sys
import zipfile
import zlib

import numpy as np
from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parents[1]
OUT = ROOT / "mod" / "data"
CELLS, CELL, ORIGIN = 4096, 8, -16384
OUTSIDE = {"height": 38, "biome": 23}  # beyond the map: what most of its edge has, deep sea
SEA_FLOOR_EXACT = 52  # deeper floors are rounded to 4 blocks, nobody walks there
NS = "indcomplex"
MAP = f"{NS}:nations/"
MARKER = "minecraft:reinforced_deepslate"


def write(kind, name, value):
    path = OUT / (name.split(":")[0]) / "worldgen" / kind / (name.split(":")[1] + ".json")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, separators=(",", ":")) + "\n", encoding="utf-8", newline="\n")
    return path.stat().st_size


def fn(kind, **fields):
    return {"type": "minecraft:" + kind, **fields}


def along(axis, first, last, **more):
    return fn("gradient", axis=axis, from_coordinate=ORIGIN, from_value=first, to_value=last, **more)


def select(index, starts, values):
    return fn("interval_select", input=MAP + index, thresholds=starts[1:], functions=values)


def raster(name, grid, outside):
    """Writes the cells and the function that reads them."""
    if grid.shape != (CELLS, CELLS) or grid.min() < 0 or grid.max() > 255:
        raise SystemExit(name + " does not fit one byte a cell")
    path = OUT / NS / "marrow_worldgen/nations" / (name + ".bin")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(zlib.compress(grid.astype(np.uint8).tobytes(), 9))
    write("density_function", MAP + name + "_cells", {
        "type": "marrow:grid", "file": f"{NS}:nations/{name}.bin", "width": CELLS, "height": CELLS, "format": "u8",
        "compression": "deflate", "cell": CELL, "origin": [ORIGIN, ORIGIN], "outside": outside})
    return path.stat().st_size

def upscale(source, size, mode):
    axis = {"cell_size": size, "mode": mode}
    return fn("upscale", input=source, x=axis, y={"cell_size": 1, "mode": mode}, z=axis)


def replace(value, swaps):
    if isinstance(value, dict):
        return {k: replace(v, swaps) for k, v in value.items()}
    if isinstance(value, list):
        return [replace(v, swaps) for v in value]
    return swaps.get(value, value) if isinstance(value, str) else value


def resolve(tags, names):
    """The biomes behind a list of biome ids and #tags."""
    found = set()
    for name in names:
        found |= resolve(tags, tags(name[1:])["values"]) if name.startswith("#") else {name}
    return found


def features(source, jar, vanilla, points):
    """The original's ores, and the overworld biomes with them added (there are no biome modifiers here)."""
    from_mod = source / NS / "worldgen"
    missing = set()
    for path in sorted((from_mod / "configured_feature").glob("*.json")):
        old = json.loads(path.read_text(encoding="utf-8"))
        config = {k: v for k, v in old["config"].items() if k != "targets"}
        targets = [{"target": t["target"], "state": t["state"]["Name"]} for t in old["config"]["targets"]]
        blocks = [t["state"].split(":")[1] for t in targets]
        if not all((OUT / f"../assets/{NS}/blockstates/{b}.json").exists() for b in blocks):
            missing.add(f"{NS}:{path.stem}")
            continue
        write("feature", f"{NS}:{path.stem}", {"type": old["type"], **config, "targets": targets})
    for path in sorted((from_mod / "placed_feature").glob("*.json")):
        body = json.loads(path.read_text(encoding="utf-8"))
        if body["feature"] in missing:
            missing.add(f"{NS}:{path.stem}")
            continue
        for step in body["placement"]:
            if step["type"] == "minecraft:random_offset":
                side, up = step.pop("xz_spread"), step.pop("y_spread")
                step.update(type="minecraft:offset", x=side, y=up, z=side)
        write("placed_feature", f"{NS}:{path.stem}", body)
    print("left out until the mod has their blocks:", sorted(missing))

    def tags(name):
        space, path = name.split(":")
        if space == "minecraft":
            return vanilla(f"tags/worldgen/biome/{path}")
        return json.loads((source / space / f"tags/worldgen/biome/{path}.json").read_text(encoding="utf-8"))

    steps = {"underground_ores": 6, "top_layer_modification": 10}
    added = {}
    for path in sorted((source / NS / "neoforge/biome_modifier").glob("*.json")):
        rule = json.loads(path.read_text(encoding="utf-8"))
        if rule["features"] in missing:
            continue
        for biome in resolve(tags, [rule["biomes"]]):
            added.setdefault(biome, []).append((steps[rule["step"]], rule["features"]))
    for biome, extra in sorted(added.items()):
        body = vanilla("worldgen/biome/" + biome.split(":")[1])
        for step, feature in extra:
            body["features"] += [[] for _ in range(step + 1 - len(body["features"]))]
            body["features"][step].append(feature)
        write("biome", biome, body)
    return len(added)


def main():
    source = pathlib.Path(sys.argv[1]) / "src/main/resources/data"
    picture = lambda name: np.asarray(Image.open(source / NS / "nations_map" / name)).astype(np.int32)
    height, biome = picture("height.png") - 64, picture("biome.png")
    deep = height < SEA_FLOOR_EXACT
    height[deep] = height[deep] // 4 * 4 + 2
    jar = zipfile.ZipFile(sys.argv[2])
    vanilla = lambda path: json.loads(jar.read(f"data/minecraft/{path}.json"))
    preset = json.loads((source / NS / "worldgen/world_preset/nations.json").read_text(encoding="utf-8"))
    for old in (OUT / NS / "worldgen/density_function/nations").glob("*.json"):
        old.unlink()
    sizes = raster("height", height, OUTSIDE["height"]), raster("biome", biome, OUTSIDE["biome"])

    # The original interpolates between cell centres, half a cell away from the corners `upscale` uses.
    half = -CELL // 2
    write("density_function", MAP + "height", fn("cache", input=fn(
        "domain_warp", input=upscale(MAP + "height_cells", CELL, "interpolate_linear"), offset_x=half, offset_z=half)))
    write("density_function", MAP + "sloped_cheese", fn("cache", input=fn("mul", right=1 / 16, left=fn(
        "sub", left=MAP + "height", right="minecraft:y"))))
    # Highest multiple of 8 where the original's density without caves passes 0.390625.
    write("density_function", MAP + "surface_level", fn(
        "floor", input=fn("sub", left=MAP + "height", right=1.5625), multiple=8))

    write("density_function", MAP + "final_density", replace(
        vanilla("worldgen/density_function/overworld/final_density"),
        {"minecraft:overworld/sloped_cheese": MAP + "sloped_cheese"}))

    # Minecraft warns on every opening of a world whose overworld lacks its own biome list. So the
    # list stays, and the map sets the climate to a point inside the wanted biome's box
    # (data/world/biome_climate.json, picked from the game's `--reports` biome parameters).
    generator = preset["dimensions"]["minecraft:overworld"]["generator"]
    points = json.loads((ROOT / "data/world/biome_climate.json").read_text(encoding="utf-8"))
    order = [points[biome] for biome in generator["biome_source"]["biomes"]]
    generator["biome_source"] = {"type": "minecraft:multi_noise", "preset": "minecraft:overworld"}
    write("density_function", MAP + "biome", fn("cache", input=MAP + "biome_cells"))
    climate = {name: select("biome", list(range(len(order))), [point[i] for point in order]) for i, name in
               enumerate(("temperature", "vegetation", "continents", "erosion", "ridges"))}

    settings = vanilla("worldgen/noise_settings/overworld")
    settings["aquifers"]["surface_level"] = MAP + "surface_level"
    settings["debug_functions"] = [{"label": "Map height", "function": MAP + "height"}]
    settings["spawn_target"] = []
    # The very bottom tells this world from any other; the mod asks for it.
    bottom = {"type": "minecraft:not", "invert": {"type": "minecraft:y_above", "anchor": {"above_bottom": 1}, "surface_depth_multiplier": 0, "add_stone_depth": False}}
    settings["material_rule"] = {"type": "minecraft:sequence", "sequence": [
        {"type": "minecraft:condition", "if_true": bottom, "then_run": {"type": "minecraft:block", "result_state": MARKER}}, settings["material_rule"]]}
    settings["noise_router"] = {
        "chunk_surface_level": upscale(MAP + "surface_level", 16, "interpolate_linear"),
        **climate, "depth": 0,
        "final_density": MAP + "final_density",
    }
    write("noise_settings", NS + ":nations", settings)

    write("world_preset", NS + ":nations", preset)
    tag = OUT / "minecraft/tags/worldgen/world_preset/normal.json"
    tag.parent.mkdir(parents=True, exist_ok=True)
    tag.write_bytes((source / "minecraft/tags/worldgen/world_preset/normal.json").read_bytes())
    print("height bytes", sizes[0], "biome bytes", sizes[1], "biomes with ores", features(source, jar, vanilla, points))


if __name__ == "__main__":
    main()
