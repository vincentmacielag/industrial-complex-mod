/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.gcode;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Revolved lathe result: N slices from Z=0 (stock face) to Z=-length. Slice i is the radial interval
 * [innerRadius[i], outerRadius[i]]; a slice whose outer radius is not above the inner radius has no material.
 */
public final class LatheProfile implements SimResult {
    public static final int N = 96;
    public static final int VERSION = 1;

    public final double stockDiameterMm, stockLengthMm;
    public final float[] outerRadius = new float[N];
    public final float[] innerRadius = new float[N];
    /** Depth (mm below the stock face, positive) where the part was parted off; -1 if not parted. */
    public float cutOffAt = -1f;

    public LatheProfile(double stockDiameterMm, double stockLengthMm) {
        this.stockDiameterMm = stockDiameterMm;
        this.stockLengthMm = stockLengthMm;
        Arrays.fill(outerRadius, (float) (stockDiameterMm / 2));
    }

    public boolean isParted() { return cutOffAt >= 0; }
    public double sliceHeightMm() { return stockLengthMm / N; }
    /** Z (negative) of the centre of slice i. */
    public double sliceZ(int i) { return -(i + 0.5) * sliceHeightMm(); }
    public boolean hasMaterial(int i) { return outerRadius[i] - innerRadius[i] > 0.01f; }

    /** Number of slices belonging to the finished piece (all of them unless parted off). */
    public int pieceSlices() {
        if (!isParted()) return N;
        int c = (int) Math.floor(cutOffAt / sliceHeightMm() + 1e-6);
        return Math.max(0, Math.min(N, c));
    }

    /** Finished piece length in mm (cut-off depth when parted, otherwise full stock). */
    public double pieceLengthMm() { return isParted() ? cutOffAt : stockLengthMm; }

    @Override public MachineKind kind() { return MachineKind.LATHE; }

    @Override public boolean isEmpty() {
        int n = pieceSlices();
        for (int i = 0; i < n; i++) if (hasMaterial(i)) return false;
        return true;
    }

    /** True if nothing has been cut yet. */
    public boolean isUntouched() {
        float R = (float) (stockDiameterMm / 2);
        for (int i = 0; i < N; i++) if (outerRadius[i] < R - 1e-4f || innerRadius[i] > 1e-4f) return false;
        return !isParted();
    }

    private static int q(double v, double R) { return (int) Math.max(0, Math.min(255, Math.round(v / R * 255.0))); }

    @Override public byte[] encode() {
        ByteBuffer b = ByteBuffer.allocate(2 + 12 + 2 * N);
        b.put((byte) VERSION).put((byte) 1);
        b.putFloat((float) stockDiameterMm).putFloat((float) stockLengthMm).putFloat(cutOffAt);
        double R = stockDiameterMm / 2;
        for (int i = 0; i < N; i++) b.put((byte) q(outerRadius[i], R));
        for (int i = 0; i < N; i++) b.put((byte) q(innerRadius[i], R));
        return b.array();
    }

    public static LatheProfile decode(byte[] data) {
        ByteBuffer b = ByteBuffer.wrap(data);
        int ver = b.get() & 0xFF;
        if (ver != VERSION) throw new IllegalArgumentException("unsupported lathe profile version " + ver);
        if (b.get() != 1) throw new IllegalArgumentException("not a lathe profile");
        double d = b.getFloat(), l = b.getFloat();
        LatheProfile p = new LatheProfile(d, l);
        p.cutOffAt = b.getFloat();
        double R = d / 2;
        for (int i = 0; i < N; i++) p.outerRadius[i] = (float) ((b.get() & 0xFF) / 255.0 * R);
        for (int i = 0; i < N; i++) p.innerRadius[i] = (float) ((b.get() & 0xFF) / 255.0 * R);
        return p;
    }
}
