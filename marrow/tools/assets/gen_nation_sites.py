#!/usr/bin/env python3
"""gen_nation_sites.py MAP_JSON: data/realm/nation_sites.tsv, where the nation map puts capitals and outposts."""
import json
import pathlib
import sys

IC = pathlib.Path(__file__).resolve().parents[2]
sites = json.loads(pathlib.Path(sys.argv[1]).read_text(encoding="utf-8"))["sites"]
rows = ["id\tnation\tcapital\tx\ty\tz\tname"]
for s in sorted(sites, key=lambda s: (s["kind"] != "capital", s["id"])):
    if s["kind"] in ("capital", "outpost") and s["nation"]:
        capital = "yes" if s["kind"] == "capital" else "no"
        rows.append("\t".join(map(str, (s["id"], s["nation"], capital, s["x"], s["y"], s["z"], s["name"]))))
(IC / "data/realm/nation_sites.tsv").write_text("\n".join(rows) + "\n", encoding="utf-8", newline="\n")
print(len(rows) - 1, "sites")
