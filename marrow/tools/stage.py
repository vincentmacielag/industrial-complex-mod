#!/usr/bin/env python3
"""stage.py [OUT]: makes the folder that Marrow builds the mod from, OUT/indcomplex (out/pack-stage unless named).

Marrow takes only packages that lie inside a mod's own folder, and ours lie beside it. So this writes the generated tables,
copies mod/ and the code of every package it uses into one folder, and points package.blood at them.
"""
import pathlib
import re
import shutil
import subprocess
import sys

IC = pathlib.Path(__file__).resolve().parent.parent
LEFT_OUT = shutil.ignore_patterns('.marrow', '__pycache__', 'demo', 'preview', '*_tests.blood', 'tests.blood', 'README.md', 'AUDIT.md', '*.py')


def uses(package): return re.findall(r'name: "ic_(\w+)", caps', (IC / package / 'package.blood').read_text(encoding='utf-8'))


def main():
    out = pathlib.Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else IC / 'out/pack-stage'
    stage = out / 'indcomplex'
    if subprocess.run([sys.executable, '-I', str(IC / 'tools/gen.py')]).returncode: sys.exit('gen.py failed')
    want = ['mod']
    for name in want: want += [n for n in dict.fromkeys(uses(name)) if n not in want]
    if stage.exists():
        if not (stage / 'marrow.blood').exists(): sys.exit(f'{stage} is not a folder made by this script')
        shutil.rmtree(stage)
    shutil.copytree(IC / 'mod', stage, ignore=LEFT_OUT)
    for name in want[1:]:
        to = stage / f'ic_{name}'
        shutil.copytree(IC / name, to, ignore=LEFT_OUT)
        # of the packages only their code, without the small mods for trying things that some of them hold
        for inner in list(to.rglob('marrow.blood')): shutil.rmtree(inner.parent)
        for other in [p for p in to.rglob('*') if p.is_file() and p.suffix != '.blood']: other.unlink()
    package = stage / 'package.blood'
    text = package.read_text(encoding='utf-8').replace('ic/mod/marrow.blood', 'marrow.blood')
    text = re.sub(r'Dep \{ name: "ic_(\w+)", caps', r'Dep { name: "ic_\1", source: .Path { path: "ic_\1" }, caps', text)
    # packages that only other packages use are listed too, so that every one of them is packed
    direct = uses('mod')
    more = [f'        Dep {{ name: "ic_{n}", source: .Path {{ path: "ic_{n}" }}, caps: [] }},' for n in want[1:] if n not in direct]
    if more: text = text.replace('deps: [', 'deps: [\n' + '\n'.join(more), 1)
    package.write_bytes(text.encode('utf-8'))
    for name in ('NOTICE', 'LICENSE', 'COPYING'): shutil.copy2(IC / name, stage)
    if subprocess.run([sys.executable, '-I', str(IC / 'tools/release_check.py'), str(stage)]).returncode: sys.exit('Marrow would refuse this, see above')
    print(stage)


if __name__ == '__main__':
    main()
