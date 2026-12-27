"""Finds block states in our code that the real game does not know: python -I tools/check_states.py [ROOT]

When two blocks share a property name but not its values, the registry gives one of them a new name (data/registry/prop_renames.tsv).
A test that registers the original's name in the simulator cannot notice, so this reads every "block[prop=value]" in the code.
Exits 1 when something is wrong. LOOK lines are fragments such as "half=upper" near no block name: read those by eye.
"""
import csv, os, re, sys

root = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), ".."))
reg = os.path.join(root, "data", "registry")


def rows(name):
    with open(os.path.join(reg, name), encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f, delimiter="\t", quoting=csv.QUOTE_NONE))


renamed = {}
for r in rows("prop_renames.tsv"):
    renamed.setdefault(r["id"], {})[r["orig"]] = r["prop"]
known = {}
for r in rows("blocks.tsv"):
    props = {}
    for part in filter(None, (r["properties"] or "").split("|")):
        name, _, values = part.partition("=")
        props[renamed.get(r["id"], {}).get(name, name)] = set(filter(None, values.split(",")))
    known[r["id"]] = props
# Our own state, added by tools/dump/gen_tables.py.
known["vault_frame"]["open"] = {"true", "false"}
old_names = {o for m in renamed.values() for o in m} - {"north", "east", "south", "west"}

# These speak the original's words on purpose: they read its recordings, or hand names to state_like, which translates.
ORIGINAL = {"site/blocks.blood", "site/lights.blood", "site/roads.blood", "site/site_tests.blood", "site/canvas_tests.blood", "mod/site_tests.blood", "space/base.blood",
            "host/build_tests.blood", "rail/coaster_tests.blood", "work/look.blood", "work/work_tests.blood", "realm/robbery.blood"}

full = re.compile(r"(?:indcomplex:)?\b([a-z][a-z0-9_]*)\[([a-z_]+=[^\]\"\n]*)\]?")
part_only = re.compile(r"\"[^\"\n]*?\b(%s)=" % "|".join(sorted(old_names)))
bad = look = 0
for folder, dirs, files in os.walk(root):
    dirs[:] = [d for d in dirs if d not in ("out", ".git", "data", "dump")]
    for f in files:
        path = os.path.join(folder, f)
        if not f.endswith(".blood") or os.path.relpath(path, root).replace(os.sep, "/") in ORIGINAL:
            continue
        with open(path, encoding="utf-8", errors="replace") as h:
            for n, line in enumerate(h, 1):
                where = "%s:%d" % (os.path.relpath(path, root), n)
                seen = False
                for m in full.finditer(line):
                    if m[1] not in known:
                        continue
                    seen = True
                    for pair in m[2].split(","):
                        name, _, value = pair.partition("=")
                        if name in known[m[1]]:
                            values = known[m[1]][name]
                            if not values or not re.fullmatch(r"[a-z0-9_]+", value) or value in values:
                                continue
                        bad += 1
                        print("BAD  %s  %s[%s]  known: %s" % (where, m[1], pair, renamed.get(m[1], {}).get(name) or ",".join(known[m[1]])))
                if not seen and part_only.search(line) and "minecraft:" not in line:
                    look += 1
                    print("LOOK %s  %s" % (where, line.strip()[:150]))
print("%d wrong, %d to read" % (bad, look))
sys.exit(bad > 0)
