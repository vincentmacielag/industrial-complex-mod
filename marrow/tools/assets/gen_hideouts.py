"""Writes data/law/hideouts.tsv: size, guard posts and crates of the crime groups' buildings, from the original's templates.

    python -I tools/assets/gen_hideouts.py ../ref/ic-src

Positions are counted from the building's lowest corner, y from its ground. Every crate is looked up in the captured
building (data/structures/underworld), so a wrong offset between template and capture ends in an error.
"""
import gzip
import io
import json
import pathlib
import re
import struct
import sys

IC = pathlib.Path(__file__).resolve().parents[2]
SRC = pathlib.Path(sys.argv[1])
JAVA = (SRC / "src/main/java/net/indcomplex/underworld/Sites.java").read_text(encoding="utf-8")
ARCH = SRC / "src/main/resources/data/indcomplex/arch"


def nbt(path):
    data = io.BytesIO(gzip.open(path).read())

    def num(f):
        return struct.unpack(">" + f, data.read(struct.calcsize(">" + f)))[0]

    def text():
        return data.read(num("H")).decode("utf-8", "replace")

    def value(kind):
        if kind <= 6:
            return num(" bhiqfd"[kind])
        if kind == 7:
            return data.read(num("i"))
        if kind == 8:
            return text()
        if kind == 9:
            inner, n = num("b"), num("i")
            return [value(inner) for _ in range(n)]
        if kind == 10:
            out = {}
            while (inner := num("b")) != 0:
                name = text()
                out[name] = value(inner)
            return out
        return [num("i" if kind == 11 else "q") for _ in range(num("i"))]

    kind = num("b")
    text()
    return value(kind)


rows = ["gang\ttier\tw\td\tleft\tground\tback\tposts\tcrates"]
templates = re.findall(r'"(\w+)", new String\[\]\{"(\w+)", "(\w+)", "(\w+)", "(\w+)"\}', JAVA)
assert len(templates) == 6, templates
for gang, nation, *names in templates:
    marks = {o["name"]: o for o in json.loads((ARCH / (nation + ".json")).read_text(encoding="utf-8"))}
    for tier, name in enumerate(names, 1):
        o = marks[name]
        house = nbt(IC / f"data/structures/underworld/stash_{gang}_t{tier}.nbt")
        pal = [p["Name"] for p in house["palette"]]
        cash = [p.get("Properties", {}).get("cash") for p in house["palette"]]
        seen = {(*b["pos"], cash[b["state"]] == "true") for b in house["blocks"] if pal[b["state"]] == "indcomplex:stash_crate"}
        said = {(m["x"], m["y"], m["z"], m["kind"] == "crate_cash") for m in o["marks"] if m["kind"].startswith("crate")}
        fits = [(dx, dy, dz) for dx in range(4) for dy in range(12) for dz in range(20)
                if {(x + dx, y + dy, z + dz, c) for x, y, z, c in said} == seen]
        assert len(fits) == 1, (gang, tier, fits, sorted(seen), sorted(said))
        posts = [f'{m["x"]},{m["y"]},{m["z"]}' for m in o["marks"] if m["kind"] == "guard"]
        rows.append("\t".join(map(str, (gang, tier, o["w"], o["d"], *fits[0], "|".join(posts), len(said)))))
# The insurgents' camp is tier 0. Its raiders stand where the captured ones stood, counted from its middle.
camp = (SRC / "src/main/java/net/indcomplex/crime/Camp.java").read_text(encoding="utf-8")
size = int(re.search(r"SIZE = (\d+)", camp)[1])
around = [tuple(map(int, p)) for p in re.findall(r"\{(-?\d+), (-?\d+)\}", re.search(r"POSTS = \{(.*)\};", camp)[1])]
high = {}
for line in (IC / "data/structures/spawns.tsv").read_text(encoding="utf-8").splitlines():
    cells = line.split("\t")
    if cells[0] == "insurgent_camp" and cells[1] == "indcomplex:insurgent":
        high[int(re.search(r"Slot=(\d+)", line)[1])] = int(float(cells[4]))
house = nbt(IC / "data/structures/crime_property/insurgent_camp.nbt")
assert house["size"] == [size, 15, size] and sorted(high) == list(range(len(around))), (house["size"], high)
posts = [f"{size // 2 + x},{high[i]},{size // 2 + z}" for i, (x, z) in enumerate(around)]
rows.append("\t".join(map(str, ("dust_reckoning", 0, size, size, 0, 0, 0, "|".join(posts), 0))))
# Places of the Black Ledger, whose people come from ic_people's plot plans.
for name in ("ledger_front", "ledger_hideout"):
    size = nbt(IC / f"data/structures/townlife/{name}.nbt")["size"]
    rows.append("\t".join(map(str, (name, 0, size[0], size[2], 0, 0, 0, "0,0,0", 0))))
# Drug labs, by their captures: the jungle one and the one for everywhere else. Their first guards stand where the captured
# ones did, which had walked out of the furniture they were put into.
for name, nation, mark, capture in (("lab_sol_negro", "dust_reckoning", "pharma_lab_desert", "lab_black_ledger"), ("lab_verdant", "verdant", "pharma_lab_jungle", "lab_verdant")):
    o = next(o for o in json.loads((ARCH / (nation + ".json")).read_text(encoding="utf-8")) if o["name"] == mark)
    house = nbt(IC / f"data/structures/pharma/{name}.nbt")
    pal = [p["Name"] for p in house["palette"]]
    dealers = [b["pos"] for b in house["blocks"] if pal[b["state"]] == "indcomplex:street_dealer"]
    said = [m for m in o["marks"] if m["kind"] == "dealer"]
    assert len(dealers) == len(said) == 1, (name, dealers, said)
    left, ground, back = (dealers[0][i] - said[0][k] for i, k in enumerate("xyz"))
    assert house["size"][0] == o["w"] + 2 * left and house["size"][2] == o["d"] + 2 * back, (name, house["size"], left, back)
    posts = set()
    for line in (IC / "data/structures/spawns.tsv").read_text(encoding="utf-8").splitlines():
        cells = line.split("\t")
        if cells[0] == capture and cells[1] == "indcomplex:security_guard":
            posts.add((int(float(cells[3])) - left, int(float(cells[4])) - ground, int(float(cells[5])) - back))
    crates = sum(pal[b["state"]] == "indcomplex:stash_crate" for b in house["blocks"])
    rows.append("\t".join(map(str, (name, 0, o["w"], o["d"], left, ground, back, "|".join(",".join(map(str, p)) for p in sorted(posts)), crates))))
(IC / "data/law/hideouts.tsv").write_text("\n".join(rows) + "\n", encoding="utf-8", newline="\n")
print("\n".join(rows))
