"""gen.py: writes every table in mod/ that is made from data/, and names those that were out of date. snap.ps1 and t.ps1 run it."""
import pathlib
import subprocess
import sys

IC = pathlib.Path(__file__).resolve().parent.parent
sys.path.insert(0, str(IC / "tools"))
import headers

# the market reads what work wrote
FIRST = [IC / "tools/dump/gen_tables.py", IC / "tools/assets/gen_work_tables.py"]
LATER = sorted(p for p in (IC / "tools/assets").glob("gen_*_table*.py") if p not in FIRST)


def tables(): return {p.name: p.read_bytes() for p in (IC / "mod").glob("*_table*.blood")}


before = tables()
for script in FIRST + LATER:
    run = subprocess.run([sys.executable, "-I", str(script)], cwd=IC, capture_output=True, text=True, encoding="utf-8", errors="replace")
    if run.returncode: sys.exit(f"{script.name} failed:\n{run.stdout[-600:]}{run.stderr[-1500:]}")
headers.again()
stale = sorted(name for name, text in tables().items() if before.get(name) != text)
if stale: print("rewritten, commit them:", ", ".join(stale))