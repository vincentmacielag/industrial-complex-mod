"""uncalled.py [PACKAGE or FILE ...]: functions the game never reaches: only tests, or other unreached functions, name them.
Either the feature is not connected yet (then connect it, and until then it has a row in spec/open.md), or the code is dead (delete it
with its tests). It goes by names, so a function that shares its name with a living one is not found."""
import collections
import pathlib
import re
import sys

IC = pathlib.Path(__file__).resolve().parent.parent
FN = re.compile(r'^(?:pub |priv )*fn (?:mut )?(?:([A-Z]\w*)(?:<[^>]*>)?\.)?(\w+)')
WORD = re.compile(r'[A-Za-z_]\w*')
# Marrow calls these by name
ENTRY = {'hooks.blood', 'draw.blood', 'lib.blood'}
functions, reached, waiting = [], set(), []

for path in sorted(p for d in IC.iterdir() if d.is_dir() and d.name not in ('out', 'tools', 'data', 'spec', '.git') for p in d.glob('*.blood')):
    if path.name.endswith(('tests.blood', '_table.blood', '_tables.blood')): continue
    name, begin, words = None, 0, []
    for number, line in enumerate(path.read_text(encoding='utf-8').splitlines() + ['}'], 1):
        if line.startswith('test "'): name = 'test'
        elif m := FN.match(line):
            name, begin, words = m, number, WORD.findall(line[m.end():])
            if not line.rstrip().endswith('}') or line.count('{') != line.count('}'): continue
        elif name is None: waiting += WORD.findall(line.split('//')[0])
        elif name != 'test': words += WORD.findall(line.split('//')[0])
        if name and (line.startswith('}') or name != 'test' and begin == number):
            if name != 'test':
                if path.parent.name == 'mod' and path.name in ENTRY: waiting += words
                else: functions.append((path, begin, number, (name[1] + '.' if name[1] else '') + name[2], name[2], words))
            name = None

by_name = collections.defaultdict(list)
for f in functions: by_name[f[4]].append(f)
while waiting:
    word = waiting.pop()
    if word in reached: continue
    reached.add(word)
    for f in by_name.get(word, ()): waiting += f[5]

dead = [f for f in functions if f[4] not in reached]
lines = collections.Counter()
for path, begin, end, full, _, _ in dead:
    where = f'{path.parent.name}/{path.name}'
    lines[path.parent.name] += end - begin + 1
    if any(a.replace('\\', '/').rstrip('/') in (path.parent.name, where) for a in sys.argv[1:]): print(f'{where}:{begin} {full} ({end - begin + 1})')
print(len(dead), 'of', len(functions), 'functions,', sum(lines.values()), 'lines:', ', '.join(f'{k} {v}' for k, v in lines.most_common()))