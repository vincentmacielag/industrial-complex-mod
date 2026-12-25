/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cnc;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.indcomplex.gcode.LatheProfile;
import net.indcomplex.gcode.MachineKind;
import net.indcomplex.gcode.MillHeightfield;
import net.indcomplex.gcode.SimResult;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.Arrays;
import java.util.Base64;

/** A machined part: encoded SimResult + which machine made it + material + program name. */
public final class PartData {
    public final String kind, material, name;
    public final byte[] data;
    private SimResult cache;
    private boolean tried;

    public PartData(String kind, String material, String name, byte[] data) {
        this.kind = kind; this.material = material; this.name = name; this.data = data;
    }

    public static final Codec<PartData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("kind").forGetter(p -> p.kind),
            Codec.STRING.fieldOf("material").forGetter(p -> p.material),
            Codec.STRING.fieldOf("name").forGetter(p -> p.name),
            Codec.STRING.fieldOf("data").forGetter(p -> Base64.getEncoder().encodeToString(p.data)))
            .apply(i, (k, m, n, d) -> new PartData(k, m, n, Base64.getDecoder().decode(d))));
    public static final StreamCodec<RegistryFriendlyByteBuf, PartData> STREAM = StreamCodec.of(
            (b, p) -> { b.writeUtf(p.kind, 16); b.writeUtf(p.material, 32); b.writeUtf(p.name, 128); b.writeByteArray(p.data); },
            b -> new PartData(b.readUtf(16), b.readUtf(32), b.readUtf(128), b.readByteArray(16384)));

    public MachineKind machineKind() { return "MILL".equals(kind) ? MachineKind.MILL : MachineKind.LATHE; }

    /** Decoded result (cached), or null if the data is damaged. */
    public synchronized SimResult result() {
        if (!tried) {
            tried = true;
            try { cache = machineKind() == MachineKind.LATHE ? LatheProfile.decode(data) : MillHeightfield.decode(data); }
            catch (RuntimeException e) { cache = null; }
        }
        return cache;
    }

    @Override public boolean equals(Object o) {
        return o instanceof PartData p && kind.equals(p.kind) && material.equals(p.material) && name.equals(p.name) && Arrays.equals(data, p.data);
    }
    @Override public int hashCode() { return Arrays.hashCode(data) * 31 + name.hashCode(); }
}
