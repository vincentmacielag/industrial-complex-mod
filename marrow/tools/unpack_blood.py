#!/usr/bin/env python3
"""Unpack compressed Blood files: one statement per line, plain local names.

Usage: python ic/tools/unpack_blood.py FILE...
Splits statement `;` outside strings/comments, re-indents by brace depth, and
renames `var_x` locals to plain names without colliding with other names in the
same function.  Verifies every string literal outside `${...}` is unchanged.
"""
import re
import sys

KEYWORDS = {
    'fn', 'let', 'if', 'else', 'for', 'while', 'match', 'return', 'struct',
    'pub', 'priv', 'test', 'true', 'false', 'mut', 'move', 'as', 'in', 'loop',
    'break', 'continue', 'service', 'needs', 'fails', 'import', 'const', 'type',
    'namespace', 'and', 'or', 'not', 'is', 'Some', 'None', 'Ok', 'Err', 'provide',
}


def spans(text, base=0):
    """Code spans of text: strings, chars and comments excluded; interpolation
    expressions inside strings are included as code."""
    out = []
    i = 0
    n = len(text)
    start = 0
    while i < n:
        c = text[i]
        if c == '/' and i + 1 < n and text[i + 1] == '/':
            if start < i:
                out.append((base + start, base + i))
            j = text.find('\n', i)
            i = n if j < 0 else j
            start = i
            continue
        if c == '"':
            if start < i:
                out.append((base + start, base + i))
            j = i + 1
            while j < n:
                if text[j] == '\\':
                    j += 2
                    continue
                if text[j] == '$' and j + 1 < n and text[j + 1] == '{':
                    depth = 1
                    k = j + 2
                    while k < n and depth:
                        if text[k] == '"':
                            k += 1
                            while k < n:
                                if text[k] == '\\':
                                    k += 2
                                    continue
                                if text[k] == '"':
                                    k += 1
                                    break
                                k += 1
                            continue
                        if text[k] == '{':
                            depth += 1
                        elif text[k] == '}':
                            depth -= 1
                        k += 1
                    out.extend(spans(text[j + 2:k - 1], base + j + 2))
                    j = k
                    continue
                if text[j] == '"':
                    j += 1
                    break
                j += 1
            i = j
            start = i
            continue
        if c == "'":
            j = i + 1
            if j < n and text[j] == '\\':
                j += 2
            else:
                j += 1
            if j < n and text[j] == "'":
                if start < i:
                    out.append((base + start, base + i))
                i = j + 1
                start = i
                continue
        i += 1
    if start < n:
        out.append((base + start, base + n))
    out.sort()
    return out


def split_statements(raw):
    """Replace statement semicolons with newlines."""
    res = []
    code = [False] * len(raw)
    for a, b in spans(raw):
        for k in range(a, b):
            code[k] = True
    paren = bracket = 0
    for i, c in enumerate(raw):
        if not code[i]:
            res.append(c)
            continue
        if c == '(':
            paren += 1
        elif c == ')':
            paren = max(0, paren - 1)
        elif c == '[':
            bracket += 1
        elif c == ']':
            bracket = max(0, bracket - 1)
        if c == ';' and paren == 0 and bracket == 0:
            res.append('\n')
        else:
            res.append(c)
    return ''.join(res)


def reindent(text):
    """Trim lines and indent by brace depth from code braces."""
    mask = [False] * len(text)
    for a, b in spans(text):
        for k in range(a, b):
            mask[k] = True
    lines = text.split('\n')
    out = []
    depth = 0
    pos = 0
    for line in lines:
        start = pos
        pos += len(line) + 1
        if line.strip() == '':
            continue
        opens = closes = 0
        lead_close = 0
        seen_code = False
        for k, ch in enumerate(line):
            if not mask[start + k]:
                continue
            seen_code = True
            if ch == '}':
                closes += 1
                if not seen_code or all(ch2 in ' \t}' for ch2 in line[:k + 1]):
                    lead_close += 1
            elif ch == '{':
                opens += 1
        indent = max(0, depth - lead_close)
        out.append('    ' * indent + line.strip())
        depth = max(0, depth + opens - closes)
    return '\n'.join(out) + '\n'


def fn_ranges(text):
    """(header_start, body_start, body_end) of each fn/test at top level."""
    mask = [False] * len(text)
    for a, b in spans(text):
        for k in range(a, b):
            mask[k] = True
    out = []
    i = 0
    n = len(text)
    depth = 0
    while i < n:
        if mask[i] and text[i] == '{':
            if depth == 0:
                line_start = text.rfind('\n', 0, i) + 1
                before = text[line_start:i]
                if re.search(r'\b(needs|fails)\s*$', before):
                    # signature clause, skip its block
                    d = 1
                    j = i + 1
                    while j < n and d:
                        if mask[j] and text[j] == '{':
                            d += 1
                        elif mask[j] and text[j] == '}':
                            d -= 1
                        j += 1
                    i = j
                    continue
                sig_start = line_start
                j = line_start
                while j > 0:
                    prev_end = j - 1
                    prev_start = text.rfind('\n', 0, prev_end) + 1
                    prev = text[prev_start:prev_end].strip()
                    if prev == '' or re.match(r'^(pub\s+)?(fn|test|struct|const|@derive|namespace)\b', prev):
                        break
                    if text[prev_end - 1:prev_end] in ('{', '}'):
                        break
                    sig_start = prev_start
                    j = prev_start
                header = text[sig_start:i]
                if re.search(r'\b(fn|test)\b', header) and 'struct' not in header.split('(')[0]:
                    out.append((sig_start, i + 1, None))
            depth += 1
        elif mask[i] and text[i] == '}':
            depth -= 1
            if depth == 0 and out and out[-1][2] is None:
                a, b, _ = out[-1]
                out[-1] = (a, b, i)
        i += 1
    return out


def literal_skeletons(text):
    """String/char literal bytes with interpolation bodies replaced by ${}."""
    out = []
    i = 0
    n = len(text)
    while i < n:
        c = text[i]
        if c == '/' and i + 1 < n and text[i + 1] == '/':
            j = text.find('\n', i)
            i = n if j < 0 else j
            continue
        if c == '"':
            j = i + 1
            buf = ['"']
            while j < n:
                d = text[j]
                if d == '\\':
                    buf.append(text[j:j + 2])
                    j += 2
                    continue
                if d == '$' and j + 1 < n and text[j + 1] == '{':
                    depth = 1
                    k = j + 2
                    while k < n and depth:
                        if text[k] == '"':
                            k += 1
                            while k < n:
                                if text[k] == '\\':
                                    k += 2
                                    continue
                                if text[k] == '"':
                                    k += 1
                                    break
                                k += 1
                            continue
                        if text[k] == '{':
                            depth += 1
                        elif text[k] == '}':
                            depth -= 1
                        k += 1
                    buf.append('${}')
                    j = k
                    continue
                if d == '"':
                    buf.append('"')
                    j += 1
                    break
                buf.append(d)
                j += 1
            out.append(''.join(buf))
            i = j
            continue
        if c == "'":
            j = i + 1
            if j < n and text[j] == '\\':
                j += 2
            else:
                j += 1
            if j < n and text[j] == "'":
                out.append(text[i:j + 1])
                i = j + 1
                continue
        i += 1
    return out


def params_of(header):
    a = header.find('(')
    if a < 0:
        return set()
    depth = 0
    b = a
    for k in range(a, len(header)):
        if header[k] == '(':
            depth += 1
        elif header[k] == ')':
            depth -= 1
            if depth == 0:
                b = k
                break
    names = set()
    for m in re.finditer(r'\b([a-z_][A-Za-z0-9_]*)\s*:', header[a + 1:b]):
        names.add(m.group(1))
    return names


def rename_vars(text):
    ident_re = re.compile(r'\bvar_([A-Za-z0-9_]+)\b')
    ranges = fn_ranges(text)
    for ha, ba, be in reversed(ranges):
        body = text[ba:be]
        mask = [False] * len(body)
        for a, b in spans(body):
            for k in range(a, b):
                mask[k] = True
        used_var = set()
        plain = set(params_of(text[ha:ba]))
        for m in re.finditer(r'[A-Za-z_][A-Za-z0-9_]*', body):
            if not mask[m.start()]:
                continue
            name = m.group(0)
            prev = body[m.start() - 1] if m.start() > 0 else ' '
            if ident_re.fullmatch(name):
                used_var.add(name)
            elif prev != '.' and (name[0].islower() or name[0] == '_'):
                plain.add(name)
        chosen = set()
        mapping = {}
        for v in sorted(used_var):
            base = v[4:]
            cand = base
            if cand in KEYWORDS or cand in plain or cand in chosen:
                n = 2
                while True:
                    cand = f'{base}{n}'
                    if cand not in KEYWORDS and cand not in plain and cand not in chosen:
                        break
                    n += 1
            mapping[v] = cand
            chosen.add(cand)
        if not mapping:
            continue
        out = []
        pos = 0
        for a, b in spans(body):
            out.append(body[pos:a])
            out.append(ident_re.sub(lambda m: mapping.get(m.group(0), m.group(0)), body[a:b]))
            pos = b
        out.append(body[pos:])
        text = text[:ba] + ''.join(out) + text[be:]
    return text


def main():
    for path in sys.argv[1:]:
        with open(path, encoding='utf-8') as f:
            raw = f.read()
        new = rename_vars(reindent(split_statements(raw)))
        if literal_skeletons(raw) != literal_skeletons(new):
            raise SystemExit(f'{path}: string literal changed!')
        with open(path, 'w', encoding='utf-8', newline='\n') as f:
            f.write(new)
        print(f'{path}: ok')


if __name__ == '__main__':
    main()
