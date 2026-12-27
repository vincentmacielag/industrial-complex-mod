#!/usr/bin/env python3
"""natmap_pack.py SOURCE_ROOT: the 0.3.8 nation map as mod/assets/indcomplex/data/site/natmap.bin, read by site/natmap.blood.

u32 length, zlib table (spawn, nations, sites, roads, rails), then one u32 end offset per tile of 64 x 64 cells
and the tiles: zlib of 4,096 heights (each minus the one before) and 4,096 nation numbers. All big endian."""
import json
import pathlib
import struct
import sys
import zlib

import numpy as np
from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parents[1]
CELLS, TILE = 4096, 64
HEAD = "row id nation kind from to x z y size rot w d landmass points".split()


def main():
    source = pathlib.Path(sys.argv[1]) / "src/main/resources/data/indcomplex/nations_map"
    data = json.loads((source / "map.json").read_text(encoding="utf-8"))
    assert (data["n"], data["cell"], data["org"]) == (CELLS, 8, -16384)
    rows = [HEAD]

    def row(**cells):
        text = [str(cells.get(name, "")) for name in HEAD]
        assert not any("\t" in t or "\n" in t for t in text)
        rows.append(text)

    x, z, y = data["spawn"]
    row(row="spawn", x=x, z=z, y=y, landmass=data["main_landmass"])
    for nation in data["nations"]:
        row(row="nation", id=nation)
    for site in data["sites"]:
        dock = site["harbour"]
        row(row="site", **{**{k: site[k] for k in HEAD if k in site}, "from": site["variant"], "to": site["name"],
                           "points": f"{dock[0]},{dock[1]};{'NESW'.index(dock[2])},0" if dock else ""})
    for line in data["roads"] + data["rails"]:
        row(**{"row": "line", "id": line["id"], "nation": line["nation"], "kind": line["kind"], "from": line["a"],
               "to": line["b"], "points": ";".join(f"{a},{b}" for a, b in line["pts"])})
    table = zlib.compress("\n".join("\t".join(r) for r in rows).encode() + b"\n", 9)

    grids = [np.asarray(Image.open(source / name)) for name in ("height.png", "nation.png")]
    ends, tiles, at = [], [], 0
    for j in range(0, CELLS, TILE):
        for i in range(0, CELLS, TILE):
            height, nation = (g[j:j + TILE, i:i + TILE].ravel() for g in grids)
            packed = zlib.compress(np.diff(height, prepend=np.uint8(0)).tobytes() + nation.tobytes(), 9)
            at += len(packed)
            ends.append(at)
            tiles.append(packed)
    out = ROOT / "mod/assets/indcomplex/data/site/natmap.bin"
    out.write_bytes(struct.pack(">I", len(table)) + table + struct.pack(f">{len(ends)}I", *ends) + b"".join(tiles))
    print(out.stat().st_size, "bytes, table", len(table))


if __name__ == "__main__":
    main()
