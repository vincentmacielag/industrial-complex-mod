#!/usr/bin/env python3
"""ledger_places.py TOUR_DIR: where the Black Ledger has its fronts and hideouts on the nations map.

TOUR_DIR is the server folder of tools/dump/SiteTour.java, which is only read. Writes data/law/ledger_places.tsv, x y z
being the transfer pad. Run tools/assets/gen_realm_tables.py after it.
"""
import gzip
import pathlib
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from rail_lines import Nbt


def spot(packed):
    """x, y and z of a place the game packed into one number."""
    def part(low, bits):
        n = packed >> low & (1 << bits) - 1
        return n - (1 << bits) if n >> bits - 1 else n
    return part(38, 26), part(0, 12), part(12, 26)


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    saved = pathlib.Path(sys.argv[1]) / "nations/data/indc_townlife_ledger.dat"
    places = Nbt(gzip.open(saved).read()).value(10)["data"]["locs"]
    rows = sorted((p["id"], p["n"], p["k"], p["na"], *spot(p["p"])) for p in places)
    out = pathlib.Path(__file__).resolve().parents[1] / "data/law/ledger_places.tsv"
    lines = ["name\tkind\tnation\tx\ty\tz"] + ["\t".join(map(str, row[1:])) for row in rows]
    out.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
    print(f"{out.name}: {len(rows)} places")


if __name__ == "__main__":
    main()
