#!/usr/bin/env python3
"""Puts the line about author, licence and change that NOTICE asks for into every .blood file. No line of code gets another number.

  python -I tools/headers.py                  says what would change
  python -I tools/headers.py --write          writes it; --by NAME for another porter than Bagel, run again it only changes the name

The line takes the place of the empty second line after `namespace`, else it goes to the end of the file.
Once mod/lib.blood has it, gen.py gives it to the generated files again after each writing (`again`), and
release_check.py refuses a file without it (`lacks`).
"""
import argparse
import pathlib
import re
import subprocess
import sys

IC = pathlib.Path(__file__).resolve().parent.parent
PORTER = 'Bagel'
START = '// Industrial Complex, created by Vincent Macielag (github.com/vincentmacielag, x.com/JoyfulDynamics). Copyright (C) 2026 Vincent Macielag. '
LINE = re.compile('^' + re.escape(START) + r'Changed: ported to Blood by (.+), see NOTICE\. SPDX-License-Identifier: LGPL-3\.0-only$', re.M)
GENERATED = ('mod/*_table*.blood', 'mod/out/tables.blood', 'core/setting_table.blood', 'sea/yard_tables.blood', 'mesh/models.blood', 'mesh/people_names.blood')


def line(by): return f'{START}Changed: ported to Blood by {by}, see NOTICE. SPDX-License-Identifier: LGPL-3.0-only'


def lacks(text): return not LINE.search(text)


def by_whom(text):
    found = LINE.search(text)
    return found and found[1]


def with_line(text, by):
    if not lacks(text): return LINE.sub(lambda _: line(by), text, count=1)
    first, _, rest = text.partition('\n')
    if first.startswith('namespace ') and rest.startswith('\n'): return f'{first}\n{line(by)}{rest}'
    return text.rstrip('\n') + '\n' + line(by) + '\n'


def put(paths, by, write=True):
    """-> the files that did not have this very line."""
    changed = []
    for p in paths:
        old = p.read_bytes().decode('utf-8')
        new = with_line(old, by)
        if new != old:
            changed.append(p)
            if write: p.write_bytes(new.encode('utf-8'))
    return changed


def generated(): return [p for pattern in GENERATED for p in sorted(IC.glob(pattern))]


def again():
    """For gen.py: does nothing before the whole tree got the line."""
    by = by_whom((IC / 'mod/lib.blood').read_text(encoding='utf-8'))
    if by: put(generated(), by)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--by', default=PORTER)
    ap.add_argument('--write', action='store_true')
    args = ap.parse_args()
    if not args.by.strip() or not args.by.isprintable(): sys.exit('--by: a name on one line')
    listed = subprocess.run(['git', 'ls-files', '-z', '*.blood'], cwd=IC, capture_output=True, check=True).stdout.decode('utf-8')
    files = sorted({IC / name for name in listed.split('\0') if name} | set(generated()))
    changed = put([p for p in files if p.exists()], args.by.strip(), args.write)
    print(f'{len(changed)} of {len(files)} files {"changed" if args.write else "would change, add --write"}')


if __name__ == '__main__':
    main()
