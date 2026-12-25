/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.mesh;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** One .icm mesh file (written by tools/mesh/icm.py): materials, and named parts in a near and a far version. */
public final class Mesh {
    static final int GLOW = 1, CLEAR = 2;
    /** Floats per vertex in {@link Group#v}: x y z (blocks), normal, u v (0..1 of the sprite). */
    static final int STRIDE = 8;

    record Material(String sprite, int tint, int flags) {}
    /** Quads of one material, four vertices each, already unpacked so drawing is one flat loop. */
    record Group(Material mat, float[] v) {}

    private final Map<String, Group[]> near = new HashMap<>(), far = new HashMap<>();

    /** A part the far version does not have (moving bits, lamps, panes) is drawn from the near one, so nothing vanishes. */
    Group[] part(String name, boolean distant) {
        Group[] g = distant ? far.get(name) : null;
        return g != null ? g : near.get(name);
    }

    static Mesh read(DataInputStream in) throws IOException {
        int magic = in.readInt();
        if (magic != 0x49434D31 && magic != 0x49434D32) throw new IOException("not an ICM file");
        float unit = magic == 0x49434D32 ? in.readUnsignedShort() : 256;   // ICM2: coarser steps, for things over 8 blocks
        Material[] mats = new Material[in.readUnsignedByte()];
        for (int i = 0; i < mats.length; i++) mats[i] = new Material(in.readUTF(), in.readInt(), in.readUnsignedByte());
        Mesh mesh = new Mesh();
        for (int parts = in.readUnsignedShort(); parts > 0; parts--) {
            String name = in.readUTF();
            boolean distant = in.readUnsignedByte() == 1;
            Group[] groups = new Group[in.readUnsignedByte()];
            for (int g = 0; g < groups.length; g++) {
                Material mat = mats[in.readUnsignedByte()];
                float[][] verts = new float[in.readUnsignedShort()][];
                for (int i = 0; i < verts.length; i++) {
                    float[] p = new float[STRIDE];
                    for (int k = 0; k < 3; k++) p[k] = in.readShort() / (unit * 16f);
                    for (int k = 3; k < 6; k++) p[k] = in.readByte() / 127f;
                    for (int k = 6; k < 8; k++) p[k] = in.readUnsignedShort() / 65535f;
                    verts[i] = p;
                }
                float[] flat = new float[in.readInt() * STRIDE];
                for (int at = 0; at < flat.length; at += STRIDE) System.arraycopy(verts[in.readUnsignedShort()], 0, flat, at, STRIDE);
                groups[g] = new Group(mat, flat);
            }
            (distant ? mesh.far : mesh.near).put(name, groups);
        }
        return mesh;
    }
}
