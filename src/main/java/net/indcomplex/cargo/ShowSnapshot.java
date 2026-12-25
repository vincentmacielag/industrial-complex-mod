/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.cargo;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;

/**
 * What can be seen near one player (places within 96 blocks, airports within 260 for planes), for the visuals. Sent every second while there is something,
 * and once empty when it stops. Show only: nothing here is ever read back. At most {@link CargoShow#MAX} scenes, one per spot.
 */
public record ShowSnapshot(long time, List<Scene> scenes) {
    public record Scene(int job, String vehicle, String step, String doing, String place, BlockPos pos, String other,
                        long start, long end, String crew, String owner, int colour, int loads, List<BlockPos> in, List<BlockPos> out, int rev, boolean outBack) {
        public Scene(int job, String vehicle, String step, String doing, String place, BlockPos pos, String other,
                     long start, long end, String crew, String owner, int colour, int loads) {
            this(job, vehicle, step, doing, place, pos, other, start, end, crew, owner, colour, loads, List.of(), List.of(), -1, false);
        }
    }

    public static final StreamCodec<FriendlyByteBuf, ShowSnapshot> CODEC = StreamCodec.of((b, v) -> {
        b.writeLong(v.time); b.writeVarInt(v.scenes.size());
        for (Scene s : v.scenes) {
            b.writeVarInt(s.job); b.writeUtf(s.vehicle); b.writeUtf(s.step); b.writeUtf(s.doing); b.writeUtf(s.place); b.writeBlockPos(s.pos); b.writeUtf(s.other);
            b.writeLong(s.start); b.writeLong(s.end); b.writeUtf(s.crew); b.writeUtf(s.owner); b.writeInt(s.colour); b.writeVarInt(s.loads);
            points(b, s.in); points(b, s.out); b.writeVarInt(s.rev + 1); b.writeBoolean(s.outBack);
        }
    }, b -> {
        long time = b.readLong(); int n = b.readVarInt();
        List<Scene> l = new ArrayList<>(Math.min(n, 64));
        for (int i = 0; i < n; i++) l.add(new Scene(b.readVarInt(), b.readUtf(), b.readUtf(), b.readUtf(), b.readUtf(), b.readBlockPos(), b.readUtf(),
                b.readLong(), b.readLong(), b.readUtf(), b.readUtf(), b.readInt(), b.readVarInt(), points(b), points(b), b.readVarInt() - 1, b.readBoolean()));
        return new ShowSnapshot(time, l);
    });

    private static void points(FriendlyByteBuf b, List<BlockPos> l) {
        b.writeVarInt(l.size());
        for (BlockPos p : l) b.writeBlockPos(p);
    }

    private static List<BlockPos> points(FriendlyByteBuf b) {
        int n = b.readVarInt();
        List<BlockPos> l = new ArrayList<>(Math.min(n, 64));
        for (int i = 0; i < n; i++) l.add(b.readBlockPos());
        return l;
    }
}
