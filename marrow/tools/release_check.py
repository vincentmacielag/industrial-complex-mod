#!/usr/bin/env python3
"""What `marrow pack` will refuse, by name and early. Marrow itself only says that the assets layer failed.

  python tools/release_check.py [MOD_FOLDER]        exit 1 when a file or the size would stop a release

The rules are those of packages/core/manifest/archive.blood in Marrow 0.3.18, and that every .blood file has the line of tools/headers.py.
"""
import glob
import os
import re
import sys
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, 'tools'))
import headers

TYPES = ('.png', '.mcmeta', '.json', '.ogg', '.md', '.txt', '.lang', '.fsh', '.vsh', '.glsl')
NOTICE = re.compile(r'(license|notice|third_party|attribution|copying)[\w.-]*$', re.I)
MOST_FILES, MOST_BYTES = 32768, 256 << 20
OURS = 100 << 20  # far below Marrow's limit: players download it


def refused(path, size, full):
    """-> why, or None."""
    name = path.rsplit('/', 1)[-1]
    ext = os.path.splitext(name)[1].lower()
    fits = (ext in TYPES and name.lower() != ext
            or ext in ('.obj', '.mtl') and re.match(r'assets/[^/]+/models/', path)
            or ext == '.nbt' and re.match(r'data/[^/]+/structure/', path)
            or ext in ('.bin', '.dat', '.csv', '.tsv') and re.match(r'assets/[a-z0-9_.-]+/data/', path)
            or ext == '.bin' and re.match(r'data/[a-z0-9_.-]+/marrow_worldgen/', path)
            or ext == '.mcfunction' and re.match(r'data/[a-z0-9_.-]+/function/', path)
            or not ext and NOTICE.match(name))
    if not fits:
        return 'not taken here; plain data and models belong in assets/indcomplex/data'
    if any(part.startswith('.') or part.endswith(('.', ' ')) for part in path.split('/')):
        return 'a name may not begin with a dot, or end with a dot or a space'
    if size > 4096:
        # Marrow may press harder or softer than this, so stop a little before its limit.
        most = 45 if size <= 262144 else 22
        with open(full, 'rb') as f:
            ratio = size / len(zlib.compress(f.read(), 9))
        if ratio > most:
            return f'presses {ratio:.0f} to 1, which Marrow takes for a zip bomb'
    return None


def code_refused(path):
    """-> why a file that is no asset may not lie in the .marrow, or None."""
    name = path.rsplit('/', 1)[-1].lower()
    if path.split('/')[0].lower() in ('build', 'dist', 'target') and '/' in path:
        return 'no top folder of a release may be named build, dist or target'
    if name in ('build.blood', 'workspace.blood'):
        return 'Marrow takes no file of this name; give it another'
    if not (name.endswith(('.blood', '.md', '.txt')) or '.' not in name and NOTICE.match(name)):
        return 'only .blood, .md, .txt and notices go into the .marrow'
    return None


def main():
    mod = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, 'mod')
    bad, folders, seen, total = [], {}, {}, 0
    for top in ('assets', 'data', 'resourcepacks'):
        for folder, _, names in os.walk(os.path.join(mod, top)):
            for name in names:
                full = os.path.join(folder, name)
                path = os.path.relpath(full, mod).replace(os.sep, '/')
                size = os.path.getsize(full)
                total += size
                key = '/'.join(path.split('/')[:3])
                folders[key] = folders.get(key, 0) + size
                why = refused(path, size, full)
                if path.lower() in seen:
                    why = 'same name as ' + seen[path.lower()]
                seen[path.lower()] = path
                if why:
                    bad.append(f'{path}: {why}')
    packed = os.path.exists(os.path.join(mod, 'NOTICE'))  # a folder made by pack.ps1, with the code of every package
    if packed:
        code = [os.path.relpath(os.path.join(folder, name), mod).replace(os.sep, '/')
                for folder, _, names in os.walk(mod) for name in names]
    else:
        code = [os.path.relpath(p, ROOT).replace(os.sep, '/') for p in glob.glob(os.path.join(ROOT, '*', '*.blood'))]
        code = [p for p in code if p.startswith('mod/') or os.path.exists(os.path.join(ROOT, p.split('/')[0], 'package.blood'))]
        code = ['ic_' + p for p in code]
    for path in code:
        if path.split('/')[0] not in ('assets', 'data', 'resourcepacks'):
            why = code_refused(path)
            if why:
                bad.append(f'{path}: {why}')
            if path.endswith('.blood'):
                with open(os.path.join(mod, path) if packed else os.path.join(ROOT, path[3:]), encoding='utf-8') as f:
                    if headers.lacks(f.read()):
                        bad.append(f'{path}: without the line about author and licence, run tools/headers.py')
    for line in sorted(bad)[:40]:
        print('REFUSED ', line)
    if len(bad) > 40:
        print(f'and {len(bad) - 40} more')
    print(f'{len(seen)} files, {total / 1048576:.1f} MB unpacked; Marrow takes {MOST_FILES} files and {MOST_BYTES >> 20} MB')
    if total > OURS:
        print(f'TOO BIG  over our own limit of {OURS >> 20} MB. The largest folders:')
        for key, size in sorted(folders.items(), key=lambda x: -x[1])[:8]:
            print(f'  {size / 1048576:6.1f} MB  {key}')
    return 1 if bad or total > OURS or len(seen) > MOST_FILES else 0


if __name__ == '__main__':
    sys.exit(main())