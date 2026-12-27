"""size.py PACKAGE...: code size that short names and missing spaces cannot improve.
Counts tokens (a name, number, text or sign is one each) and names of one or two letters."""
import glob, os, re, subprocess, sys
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TOKEN = re.compile(r'"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])\'|\w+|[^\w\s]')
OK_SHORT = set("x y z i j k r w h d id dx dy dz cx cy cz t n a b c s m u8 at in if is fn or as of to ok".split())
def measure(text):
    text = re.sub(r"^\s*//.*$", "", text, flags=re.M)
    names = re.findall(r"\b(?:let|fn)\s+(?:mut\s+)?([a-z]\w*)", text)
    return len(TOKEN.findall(text)), len(text), len(names), sum(len(n) < 3 and n not in OK_SHORT for n in names)
def old(path):
    r = subprocess.run(["git", "-C", ROOT, "show", "HEAD:" + path], capture_output=True)
    return r.stdout.decode("utf-8", "ignore")
for pkg in sys.argv[1:]:
    code = {}, {}
    files = sorted(os.path.basename(f) for f in glob.glob(f"{ROOT}/{pkg}/*.blood"))
    for label, read in (("committed", lambda f: old(f"{pkg}/{f}")), ("now", lambda f: open(f"{ROOT}/{pkg}/{f}", encoding="utf-8").read())):
        for kind, pick in (("code", lambda f: "test" not in f), ("tests", lambda f: "test" in f)):
            t, c, n, s = map(sum, zip(*[measure(read(f)) for f in files if pick(f)] or [(0, 0, 0, 0)]))
            print(f"{pkg:8} {label:10} {kind:6} {t:7} tokens {c:8} chars {n:5} names {s:5} cryptic")