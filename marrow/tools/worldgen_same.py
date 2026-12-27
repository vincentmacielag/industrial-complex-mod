#!/usr/bin/env python3
"""Proves that two versions of the nation map's functions give the same map.

    python tools/worldgen_same.py OLD_NATIONS_FOLDER [NEW_NATIONS_FOLDER]

Works out height_cells and biome_cells at every one of the 4,096 by 4,096 cells and at 2 million single blocks,
following the functions in the files as the game does. Every other file must be equal. What lies beyond the map is
told but may differ: heights there were a repeated edge before, and are deep sea now.
"""
import json
import pathlib
import sys
import zlib

import numpy as np

NEW = pathlib.Path(__file__).resolve().parents[1] / "mod/data/indcomplex/worldgen/density_function/nations"
CELLS, CELL, ORIGIN = 4096, 8, -16384


class Map:
    def __init__(self, folder):
        self.data, self.grids = pathlib.Path(folder).parents[2], {}
        self.files = {p.stem: json.loads(p.read_text(encoding="utf-8")) for p in pathlib.Path(folder).glob("*.json")}

    def at(self, f, x, z):
        """The values of a function at these blocks."""
        if isinstance(f, (int, float)):
            return np.full(len(x), float(f))
        if isinstance(f, str):
            return self.at(self.files[f.removeprefix("indcomplex:nations/")], x, z)
        kind = f["type"].removeprefix("minecraft:")
        if kind == "cache":
            return self.at(f["input"], x, z)
        if kind == "floor" and "multiple" not in f:
            return np.floor(self.at(f["input"], x, z))
        if kind in ("add", "mul"):
            a, b = self.at(f["left"], x, z), self.at(f["right"], x, z)
            return a + b if kind == "add" else a * b
        if kind == "gradient":
            c = {"x": x, "z": z}[f["axis"]]
            part = (c - f["from_coordinate"]) / (f["to_coordinate"] - f["from_coordinate"])
            part = part % 1.0 if f.get("tiling") == "repeat" else np.clip(part, 0, 1)
            return f["from_value"] + part * (f["to_value"] - f["from_value"])
        if kind == "marrow:grid":
            if f["file"] not in self.grids:
                space, path = f["file"].split(":")
                raw = zlib.decompress((self.data / "marrow_worldgen" / path).read_bytes())
                self.grids[f["file"]] = np.frombuffer(raw, np.uint8).reshape(f["height"], f["width"])
            grid = self.grids[f["file"]]
            i, j = (x - f["origin"][0]) // f["cell"], (z - f["origin"][1]) // f["cell"]
            inside = (i >= 0) & (j >= 0) & (i < f["width"]) & (j < f["height"])
            return np.where(inside, grid[j.clip(0, f["height"] - 1), i.clip(0, f["width"] - 1)], f["outside"]).astype(float)
        if kind == "interval_select":
            index = np.searchsorted(np.array(f["thresholds"]), self.at(f["input"], x, z), side="right")
            if len(f["functions"]) != len(f["thresholds"]) + 1:
                raise SystemExit("a list of functions has the wrong length")
            if all(isinstance(g, (int, float)) for g in f["functions"]):
                return np.array(f["functions"], dtype=float)[index]
            out = np.empty(len(x))
            order = np.argsort(index, kind="stable")
            for some in np.split(order, np.flatnonzero(np.diff(index[order])) + 1):
                out[some] = self.at(f["functions"][index[some[0]]], x[some], z[some])
            return out
        raise SystemExit("this check does not know the function " + kind)


def main():
    old, new = Map(sys.argv[1]), Map(sys.argv[2] if len(sys.argv) > 2 else NEW)
    where = ORIGIN + CELL * np.arange(CELLS)
    x, z = np.tile(where, CELLS), np.repeat(where, CELLS)
    bad = 0
    for name in ("height_cells", "biome_cells"):
        a, b = old.at(name, x, z), new.at(name, x, z)
        wrong = int((a != b).sum())
        bad += wrong
        print(f"{name}: {len(a)} cells, {len(np.unique(a))} values from {a.min():g} to {a.max():g}, {wrong} different")
        any_x, any_z = np.random.default_rng(1).integers(ORIGIN, -ORIGIN, (2, 2_000_000))
        any_x[:4], any_z[:4] = (-1, 0, ORIGIN, -ORIGIN - 1), (0, -1, -ORIGIN - 1, ORIGIN)
        wrong = int((old.at(name, any_x, any_z) != new.at(name, any_x, any_z)).sum())
        bad += wrong
        print(f"  {len(any_x)} single blocks, half of them at negative places: {wrong} different")
        far_x, far_z = np.random.default_rng(2).integers(4 * ORIGIN, -4 * ORIGIN, (2, 1_000_000))
        far = (far_x < ORIGIN) | (far_x >= -ORIGIN) | (far_z < ORIGIN) | (far_z >= -ORIGIN)
        a, b = old.at(name, far_x[far], far_z[far]), new.at(name, far_x[far], far_z[far])
        print(f"  beyond the map: {a.min():g} to {a.max():g} before, {b.min():g} to {b.max():g} now, the same at {(a == b).mean():.0%} of places")
    for name in ("height", "biome", "sloped_cheese", "surface_level", "final_density"):
        if old.files[name] != new.files[name]:
            bad += 1
            print(name, "is not the same")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
