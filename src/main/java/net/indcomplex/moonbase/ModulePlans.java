/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.moonbase;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.List;

/** The base modules as box lists. y = 0 is the floor, level with the top ground block. Lists are sorted bottom up. */
public final class ModulePlans {
    private ModulePlans() {}

    public record Piece(BlockPos at, BlockState state) {}
    /** offset from the site, half width (x and z), height above the floor, how many one base may have, pressurised */
    public record Type(String id, String name, int[][] spots, int half, int height, boolean air) {}

    public static final List<Type> TYPES = List.of(
            new Type("hab", "Habitat", new int[][]{{0, 0}, {12, 0}}, 4, 4, true),
            new Type("power", "Solar array", new int[][]{{0, -20}, {12, -20}}, 4, 2, false),
            new Type("pad", "Landing pad", new int[][]{{35, 0}}, 6, 1, false),
            new Type("greenhouse", "Greenhouse", new int[][]{{-12, 0}}, 4, 4, true),
            new Type("garage", "Rover garage", new int[][]{{24, 0}}, 4, 4, false),
            // 040 moonsci: north of the greenhouse, clear of where the cargo ships come down (30 west)
            new Type("lab", "Laboratory", new int[][]{{-12, -14}}, 4, 4, true),
            new Type("quarters", "Crew quarters", new int[][]{{-24, -14}}, 4, 4, true));

    public static Type type(String id) {
        for (Type t : TYPES) if (t.id.equals(id)) return t;
        return null;
    }
    public static String kit(Type t) { return t.id + "_kit"; }

    /** the inside of a pressurised module at origin o (the floor centre) */
    public static BoundingBox air(Type t, BlockPos o) {
        return new BoundingBox(o.getX() - t.half + 1, o.getY() + 1, o.getZ() - t.half + 1, o.getX() + t.half - 1, o.getY() + t.height - 1, o.getZ() + t.half - 1);
    }
    public static BoundingBox outer(Type t, BlockPos o) {
        return new BoundingBox(o.getX() - t.half, o.getY(), o.getZ() - t.half, o.getX() + t.half, o.getY() + t.height, o.getZ() + t.half);
    }

    /** 040 moonsci: the layouts are data (data/indcomplex/moonbase, written by tools/gen_moonlab.py), offsets from the floor centre */
    private static final java.util.Map<String, List<Piece>> LAYOUTS = new java.util.concurrent.ConcurrentHashMap<>();
    private static List<Piece> layout(String id) {
        return LAYOUTS.computeIfAbsent(id, k -> {
            List<Piece> out = new ArrayList<>();
            try (var in = ModulePlans.class.getResourceAsStream("/data/indcomplex/moonbase/" + k + ".json")) {
                var root = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                List<BlockState> pal = new ArrayList<>();
                for (var e : root.getAsJsonArray("palette")) pal.add(net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(
                        net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup(), e.getAsString(), false).blockState());
                var b = root.getAsJsonArray("blocks");
                for (int i = 0; i < b.size(); i += 4) out.add(new Piece(new BlockPos(b.get(i).getAsInt(), b.get(i + 1).getAsInt(), b.get(i + 2).getAsInt()), pal.get(b.get(i + 3).getAsInt())));
            } catch (Exception e) {
                throw new IllegalStateException("moon module layout " + k, e);
            }
            return List.copyOf(out);
        });
    }

    public static List<Piece> pieces(Type t, BlockPos o) {
        boolean fit = net.indcomplex.core.Lanes.on("nvisual");
        List<Piece> out = new ArrayList<>();
        for (Piece p : layout(t.id)) if (fit || !p.state.is(Moonbase.OUTFIT.get())) out.add(new Piece(o.offset(p.at), p.state));
        out.sort(java.util.Comparator.comparingInt((Piece p) -> p.at.getY()));
        return out;
    }
    /** Shell and furniture only the builders place (none has an item): a finished module of an older version may swap these, and nothing else. */
    static boolean ours(BlockState s) {
        return s.is(Moonbase.HULL.get()) || s.is(Moonbase.WINDOW.get()) || s.is(Moonbase.LAMP.get()) || s.is(Moonbase.SOLAR.get()) || s.is(Moonbase.PAD.get())
                || s.is(Moonbase.FITTING.get()) || s.is(Moonbase.SHELL.get()) || s.is(Moonbase.FRAME.get()) || s.is(Moonbase.OUTFIT.get());
    }
}
