/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.gcode;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Mill result: 64x64 grid over the stock XY. top[j*64+i] is the height of remaining material in cell (i,j),
 * 0..sizeZ (0 = cut through). i grows with X, j grows with Y (j = 0 is the minimum-Y edge).
 */
public final class MillHeightfield implements SimResult {
    public static final int N = 64;
    public static final int VERSION = 1;

    public final double sizeXMm, sizeYMm, sizeZMm;
    public final float[] top = new float[N * N];

    public MillHeightfield(double sx, double sy, double sz) {
        sizeXMm = sx; sizeYMm = sy; sizeZMm = sz;
        Arrays.fill(top, (float) sz);
    }

    public float at(int i, int j) { return top[j * N + i]; }

    @Override public MachineKind kind() { return MachineKind.MILL; }

    @Override public boolean isEmpty() {
        for (float v : top) if (v > 0.01f) return false;
        return true;
    }

    public boolean isUntouched() {
        for (float v : top) if (v < sizeZMm - 1e-4f) return false;
        return true;
    }

    /** Fraction of the original volume still present (0..1). */
    public double volumeFraction() {
        double s = 0;
        for (float v : top) s += v;
        return s / (sizeZMm * top.length);
    }

    @Override public byte[] encode() {
        byte[] raw = new byte[N * N];
        for (int i = 0; i < raw.length; i++)
            raw[i] = (byte) Math.max(0, Math.min(255, Math.round(top[i] / sizeZMm * 255.0)));
        ByteArrayOutputStream rle = new ByteArrayOutputStream();
        int i = 0;
        while (i < raw.length) {
            int j = i;
            while (j < raw.length && raw[j] == raw[i] && j - i < 255) j++;
            rle.write(j - i); rle.write(raw[i] & 0xFF);
            i = j;
        }
        boolean useRle = rle.size() < raw.length;
        byte[] body = useRle ? rle.toByteArray() : raw;
        ByteBuffer b = ByteBuffer.allocate(2 + 12 + 1 + body.length);
        b.put((byte) VERSION).put((byte) 2);
        b.putFloat((float) sizeXMm).putFloat((float) sizeYMm).putFloat((float) sizeZMm);
        b.put((byte) (useRle ? 1 : 0));
        b.put(body);
        return b.array();
    }

    public static MillHeightfield decode(byte[] data) {
        ByteBuffer b = ByteBuffer.wrap(data);
        int ver = b.get() & 0xFF;
        if (ver != VERSION) throw new IllegalArgumentException("unsupported heightfield version " + ver);
        if (b.get() != 2) throw new IllegalArgumentException("not a mill heightfield");
        double sx = b.getFloat(), sy = b.getFloat(), sz = b.getFloat();
        MillHeightfield h = new MillHeightfield(sx, sy, sz);
        boolean rle = b.get() == 1;
        int k = 0;
        if (rle) {
            while (b.hasRemaining() && k < N * N) {
                int cnt = b.get() & 0xFF, v = b.get() & 0xFF;
                for (int c = 0; c < cnt && k < N * N; c++) h.top[k++] = (float) (v / 255.0 * sz);
            }
        } else {
            while (k < N * N) h.top[k++] = (float) ((b.get() & 0xFF) / 255.0 * sz);
        }
        return h;
    }
}
