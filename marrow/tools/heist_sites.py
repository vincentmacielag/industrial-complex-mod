#!/usr/bin/env python3
"""heist_sites.py TOUR_DIR [OUT.tsv]: the banks, bank branches and casinos of the nations map, whose list the original keeps.

TOUR_DIR is the server folder of tools/dump/SiteTour.java, which is only read. Writes mod/assets/indcomplex/data/site/heist_sites.tsv:
both corners of the ground, y being its floor and y1 the highest block that belongs to it.
"""
import gzip
import pathlib
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from rail_lines import Nbt
from ledger_places import spot


def main():
    if len(sys.argv) not in (2, 3):
        sys.exit(__doc__)
    saved = pathlib.Path(sys.argv[1]) / "nations/data/indc_heists.dat"
    rows = []
    for s in Nbt(gzip.open(saved).read()).value(10)["data"]["sites"]:
        x0, _, z0, x1, y1, z1 = s["box"]
        rows.append((s["kind"], s["nation"], s["name"], x0, spot(s["pos"])[1], z0, x1, y1, z1))
    out = pathlib.Path(sys.argv[2]) if len(sys.argv) == 3 else pathlib.Path(__file__).resolve().parents[1] / "mod/assets/indcomplex/data/site/heist_sites.tsv"
    lines = ["kind\tnation\tname\tx\ty\tz\tx1\ty1\tz1"] + ["\t".join(map(str, row)) for row in sorted(rows)]
    out.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
    print(f"{out.name}: {len(rows)} sites")


if __name__ == "__main__":
    main()
