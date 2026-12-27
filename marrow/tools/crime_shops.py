#!/usr/bin/env python3
"""crime_shops.py TOUR_DIR: where the jewelry, pawn and electronics shops and the syndicate houses of the nations map are.

TOUR_DIR is the server folder of tools/dump/SiteTour.java. Writes data/law/crime_shops.tsv, x y z being the place in front
of the door. Run tools/assets/gen_realm_tables.py after it. The bakeries, groceries and gun shops come with their clerks,
in data/people/towns.tsv (tools/dump/MapPeople.java).
"""
import gzip
import pathlib
import sys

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
    saved = pathlib.Path(sys.argv[1]) / "nations/data/indc_crime.dat"
    shops = Nbt(gzip.open(saved).read()).value(10)["data"]["shops"]
    rows = sorted((*spot(s["f"]), s["t"], s["n"]) for s in shops)
    out = pathlib.Path(__file__).resolve().parents[1] / "data/law/crime_shops.tsv"
    lines = ["type\tx\ty\tz\tnation"] + [f"{kind}\t{x}\t{y}\t{z}\t{nation}" for x, y, z, kind, nation in rows]
    out.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
    print(f"{out.name}: {len(rows)} shops")


if __name__ == "__main__":
    main()
