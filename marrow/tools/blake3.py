"""blake3.py FILE: the BLAKE3 checksum of a whole file, as Marrow's registry wants it. `marrow fuse` and `marrow inspect` name another one, which leaves out the place it is written to."""
import sys

import numpy as np

IV = np.array([0x6A09E667, 0xBB67AE85, 0x3C6EF372, 0xA54FF53A, 0x510E527F, 0x9B05688C, 0x1F83D9AB, 0x5BE0CD19], np.uint32)
ORDER = [2, 6, 3, 10, 7, 0, 4, 13, 1, 11, 12, 5, 9, 14, 15, 8]
MIX = ((0, 4, 8, 12), (1, 5, 9, 13), (2, 6, 10, 14), (3, 7, 11, 15), (0, 5, 10, 15), (1, 6, 11, 12), (2, 7, 8, 13), (3, 4, 9, 14))
START, END, PARENT, ROOT = 1, 2, 4, 8


def turn(x, n): return (x >> np.uint32(n)) | (x << np.uint32(32 - n))


def compress(cv, words, counter, size, flags):
    """cv 8 x n, words 16 x n -> the next cv, for n blocks at once."""
    n = cv.shape[1]
    v = [cv[i].copy() for i in range(8)] + [np.full(n, IV[i], np.uint32) for i in range(4)]
    v += [(counter & 0xFFFFFFFF).astype(np.uint32), (counter >> np.uint64(32)).astype(np.uint32), np.full(n, size, np.uint32), np.full(n, flags, np.uint32)]
    m = list(words)
    for _ in range(7):
        for i, (a, b, c, d) in enumerate(MIX):
            for word, r1, r2 in ((m[2 * i], 16, 12), (m[2 * i + 1], 8, 7)):
                v[a] = v[a] + v[b] + word
                v[d] = turn(v[d] ^ v[a], r1)
                v[c] = v[c] + v[d]
                v[b] = turn(v[b] ^ v[c], r2)
        m = [m[i] for i in ORDER]
    return np.stack([v[i] ^ v[i + 8] for i in range(8)])


def chunks(data, first, last_flag):
    """The values of whole chunks of 1024 bytes, or of one shorter chunk."""
    n = max(1, len(data) // 1024)
    size = len(data) // n
    counter = np.arange(first, first + n, dtype=np.uint64)
    cv = np.repeat(IV[:, None], n, axis=1)
    blocks = max(1, (size + 63) // 64)
    padded = np.frombuffer(data.ljust(n * blocks * 64, b'\0') if n == 1 else data, '<u4').reshape(n, blocks, 16)
    for b in range(blocks):
        flags = (START if b == 0 else 0) | (END | last_flag if b == blocks - 1 else 0)
        cv = compress(cv, padded[:, b, :].T, counter, min(64, size - 64 * b), flags)
    return cv


def blake3(data):
    if len(data) <= 1024: return chunks(data, 0, ROOT).T.astype('<u4').tobytes().hex()
    whole = (len(data) - 1) // 1024  # the last chunk may be short
    step = 16384
    parts = [chunks(data[i * 1024:min(i + step, whole) * 1024], i, 0) for i in range(0, whole, step)]
    level = np.concatenate(parts + [chunks(data[whole * 1024:], whole, 0)], axis=1)
    while level.shape[1] > 1:
        pairs = level.shape[1] // 2
        words = np.concatenate([level[:, 0:2 * pairs:2], level[:, 1:2 * pairs:2]])
        up = compress(np.repeat(IV[:, None], pairs, axis=1), words, np.zeros(pairs, np.uint64), 64, PARENT | (ROOT if level.shape[1] == 2 else 0))
        level = np.concatenate([up, level[:, 2 * pairs:]], axis=1)
    return level.T.astype('<u4').tobytes().hex()


if __name__ == '__main__':
    with open(sys.argv[1], 'rb') as f: print(blake3(f.read()))
