/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.indcomplex.world.arch.House;
import net.indcomplex.world.arch.Props;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

public final class Arch {
    private Arch() {}
    public interface Put { void set(int x, int y, int z, BlockState s); }

    /** {width along the front, depth} of a prop. */
    public static int[] size(String kind) { return Props.size(kind); }

    /** What a placed building gives back: height above y, door (lower half of the street door), marks (clerk, clock ...) and sign labels in world coordinates (see Canvas.label). */
    public record Placed(int height, net.minecraft.core.BlockPos door, java.util.List<net.indcomplex.world.arch.Tpl.Mark> marks, java.util.List<Canvas.Label> labels, boolean template) {}
    private static final ThreadLocal<Placed> LAST = new ThreadLocal<>();
    /** Result of the last house/landmark call on this thread. */
    public static Placed last() { return LAST.get(); }

    /** House on the lot x..x+w-1, z..z+d-1 (w along the street; turned for east and west fronts), y = ground block. Returns the height above y. */
    public static int house(Put p, String nation, String use, int x, int y, int z, int width, int depth, int floors, Direction front, long seed) {
        return placeHouse(p, nation, use, x, y, z, width, depth, floors, front, seed, null).height();
    }
    /** Same, and every label (shop name signs) goes to labels. */
    public static int house(Put p, String nation, String use, int x, int y, int z, int width, int depth, int floors, Direction front, long seed, java.util.function.Consumer<Canvas.Label> labels) {
        Placed r = placeHouse(p, nation, use, x, y, z, width, depth, floors, front, seed, null); if (labels != null) r.labels().forEach(labels); return r.height();
    }
    /** Full result: shopName replaces $NAME on the signs (null = the sample text). */
    public static Placed placeHouse(Put p, String nation, String use, int x, int y, int z, int width, int depth, int floors, Direction front, long seed, String shopName) {
        Placed r = net.indcomplex.world.arch.Tpl.house(p, nation, use, x, y, z, width, depth, floors, front, seed, shopName);
        if (r == null) r = new Placed(House.build(p, nation, use, x, y, z, width, depth, floors, front, seed), null, java.util.List.of(), java.util.List.of(), false);
        LAST.set(r); return r;
    }
    /** Named landmark (use "landmark") for squares and gates: size {w, d} or null when the nation has none of that name. */
    public static int[] landmarkSize(String nation, String name) { return net.indcomplex.world.arch.Tpl.landmarkSize(nation, name); }
    public static Placed landmark(Put p, String nation, String name, int x, int y, int z, Direction front) {
        Placed r = net.indcomplex.world.arch.Tpl.landmark(p, nation, name, x, y, z, front); LAST.set(r); return r;
    }

    /** Square furniture; x,z = lowest corner of size(kind) (turned for east and west fronts), y = ground block. */
    public static void prop(Put p, String nation, String kind, int x, int y, int z, Direction front, long seed) {
        if (net.indcomplex.world.arch.Tpl.prop(p, nation, kind, x, y, z, front, seed)) return;
        Props.build(p, nation, kind, x, y, z, front, seed);
    }

    // ---- pick the building first, then the lot ----
    /** One hand-made building: sizes as seen from its street (w along the street, d away from it). */
    public record Choice(String use, String name, int w, int d, int h, int floors) {}
    /** A Choice in a street row: 'at' = offset of its left end along the street, seen from lower to higher x (or z). */
    public record Slot(Choice c, int at) {}
    public static java.util.List<Choice> choices(String nation, String use) { return net.indcomplex.world.arch.Tpl.choices(nation, use); }
    /** Fill 'length' blocks of street front with whole hand-made buildings no deeper than maxDepth. 'must' = uses that have to be in the row (as far as they fit), 'fill' = uses for the rest.
     *  Never the same building twice in a row; left over blocks become even alleys between the buildings. */
    public static java.util.List<Slot> row(String nation, java.util.List<String> must, java.util.List<String> fill, int length, int maxDepth, long seed) { return net.indcomplex.world.arch.Tpl.row(nation, must, fill, length, maxDepth, seed); }
    /** Place a chosen building; x,z = lowest world corner of its own box (w x d, turned with the front), y = ground block. null if the template is missing. */
    public static Placed place(Put p, String nation, Choice c, int x, int y, int z, Direction front, long seed, String shopName) {
        Placed r = net.indcomplex.world.arch.Tpl.named(p, nation, c, x, y, z, front, seed, shopName); if (r != null) LAST.set(r); return r;
    }
    /** How many houses the old generator had to stand in for since the start, per "nation/use WxD". Must be empty in a finished town. */
    public static java.util.Map<String, Integer> misses() { return net.indcomplex.world.arch.Tpl.MISSES; }
}
