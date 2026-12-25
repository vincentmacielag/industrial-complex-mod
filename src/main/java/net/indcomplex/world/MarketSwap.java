/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.world;

import net.indcomplex.IndComplex;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

final class MarketSwap {
    private MarketSwap() {}
    static final int VERSION = 1;
    /** Box around the town centre, as in tools/market_known.py. */
    private static final int KX = -42, KZ = -46, KW = 85, KD = 25, KH = 34;

    private static void shops031(ServerLevel ow) {
        WorldData d = WorldData.get(ow); net.minecraft.core.BlockPos t = net.indcomplex.core.Hooks.townCenter.get(ow);
        if (!d.townBuilt || t == null) { SafeSwap.done(ow, "materials", 1); SafeSwap.done(ow, "hartmann", 1); return; }
        int x0 = t.getX() - Town.CX, y = t.getY(), z0 = t.getZ() - Town.CZ;
        SafeSwap.Frame frame = new SafeSwap.Frame(x0, y, z0, 112, 104, net.minecraft.world.level.block.Rotation.NONE);
        SafeSwap.add(ow, "materials", 1, new net.minecraft.world.level.levelgen.structure.BoundingBox(x0 + 41, y, z0 + 43, x0 + 49, y + 5, z0 + 48), SafeSwap.plan(frame, Town::materialsStall, Town::materialsStall030));
        SafeSwap.add(ow, "hartmann", 1, new net.minecraft.world.level.levelgen.structure.BoundingBox(x0 + 5, y, z0 + 76, x0 + 37, y + 2, z0 + 98), SafeSwap.plan(frame, Town::hartmannDesk));
    }

    /** Call once the town data is known (server start). */
    static void arm(ServerLevel ow) {
        plaza(ow); NorthDistrict.swap(ow); shops031(ow);    
        WorldData d = WorldData.get(ow);
        if (!d.townBuilt || SafeSwap.version(ow, "market") >= VERSION) return;
        Known known = Known.load();
        if (known == null) return;   // logged; a fixed jar tries again
        BlockPos t = d.townCenter;
        final int x0 = t.getX() - Town.CX, z0 = t.getZ() - Town.CZ, y0 = t.getY();
        SafeSwap.add(ow, "market", VERSION, new BoundingBox(x0 + 14, y0, z0 + 6, x0 + 98, y0 + KH - 1, z0 + 31), new SafeSwap.Plan() {
            public void draw(Canvas c) { hall(c, "market_hall"); }
            public List<SafeSwap.Plan> old() {
                SafeSwap.Plan before = c -> hall(c, "market_hall_026");
                SafeSwap.Plan signs = c -> { for (int x : new int[]{56, 40, 72}) c.set(x, 7, 31, Blocks.DARK_OAK_WALL_SIGN.defaultBlockState()); };
                return List.of(before, signs);
            }
            public boolean ours(BlockPos p, Block plain) { return known.has(t, p, plain); }
            public SafeSwap.Frame frame(BoundingBox box) { return new SafeSwap.Frame(x0, y0, z0, 112, 104, Rotation.NONE); }
            public String would() { return "get the new market stalls"; }
        });
    }

    static final int PLAZA = 1;
    private static void plaza(ServerLevel ow) {
        WorldData d = WorldData.get(ow);
        if (!d.townBuilt || SafeSwap.version(ow, "plaza_shops") >= PLAZA) return;
        final int x0 = d.townCenter.getX() - Town.CX, z0 = d.townCenter.getZ() - Town.CZ, y0 = d.townCenter.getY();
        SafeSwap.add(ow, "plaza_shops", PLAZA, new BoundingBox(x0 + 36, y0, z0 + 35, x0 + 78, y0 + 5, z0 + 37),
                SafeSwap.plan(new SafeSwap.Frame(x0, y0, z0, 112, 104, Rotation.NONE), Town::plazaShops, Town::plazaStalls026));
    }

    private static void hall(Canvas c, String template) {
        // no skin: a new town is built without one, so the hall gets the same blocks here
        c.clear(15, 1, 6, 97, KH - 1, 30);
        c.clear(14, 9, 6, 14, KH - 1, 30); c.clear(98, 9, 6, 98, KH - 1, 30);   // roof eaves one block beyond the end walls
        Town.marketHall(c, template);
    }

    /** Block per cell of every hall we ever built here (one layer per layout). */
    private static final class Known {
        final List<Block> pal = new ArrayList<>(); final List<short[]> layers = new ArrayList<>();
        boolean has(BlockPos town, BlockPos p, Block b) {
            b = net.indcomplex.routines.Switcher.plain(b);   // the game itself turns town glass into lit windows near players
            int x = p.getX() - town.getX() - KX, y = p.getY() - town.getY(), z = p.getZ() - town.getZ() - KZ;
            if (x < 0 || x >= KW || y < 0 || y >= KH || z < 0 || z >= KD) return false;
            int k = (y * KD + z) * KW + x;
            for (short[] l : layers) if (l[k] != 0 && pal.get(l[k]) == b) return true;
            return false;
        }
        static Known load() {
            Known o = new Known();
            try (var in = MarketSwap.class.getClassLoader().getResourceAsStream("data/indcomplex/market/known_blocks.txt"); var r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                for (String s : r.readLine().substring(2).split(" ")) o.pal.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(ResourceLocation.parse(s)));
                short[] cur = null;
                for (String line; (line = r.readLine()) != null; ) {
                    if (line.equals("L")) { o.layers.add(cur = new short[KW * KD * KH]); continue; }
                    String[] f = line.split(" "); int k = (Integer.parseInt(f[0]) * KD + Integer.parseInt(f[1]) - KZ) * KW;
                    for (String run : f[2].split(",")) {
                        int m = run.indexOf('*'), n = m < 0 ? 1 : Integer.parseInt(run.substring(m + 1)); short id = Short.parseShort(m < 0 ? run : run.substring(0, m));
                        while (n-- > 0) cur[k++] = id;
                    }
                }
                return o;
            } catch (Exception ex) { IndComplex.LOG.error("market rebuild: list of known blocks unreadable, hall left alone", ex); return null; }
        }
    }
}
