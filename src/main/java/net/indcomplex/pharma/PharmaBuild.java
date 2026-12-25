/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharma;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.heists.Lots;
import net.indcomplex.map.NationMap;
import net.indcomplex.pharma.PharmaWire.Marks;
import net.indcomplex.security.SecBlocks;
import net.indcomplex.townlife.Builder;
import net.indcomplex.townlife.Plot;
import net.indcomplex.world.Lamps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Pharmacies (one per capital / town, on a free lot) and the four pharma HQ campuses. The SHELLS here are simple code boxes; every function block comes
 * from {@link PharmaWire} marks, so a hand-drawn template can replace a shell and feed its own marks.
 */
public final class PharmaBuild {
    private PharmaBuild() {}
    static final Direction N = Direction.NORTH, S = Direction.SOUTH, E = Direction.EAST, W = Direction.WEST;
    /** Pharmacy lot (local x 0..16, z 0..14; front / door on the +z side). */
    public static final int PH_W = 17, PH_D = 15;
    /** HQ campus (local x 0..55, z 0..47; front / gate on the +z side). */
    public static final int HQ_W = 56, HQ_D = 48;
    private static final List<BoundingBox> CLAIMED = new ArrayList<>();
    private static final Map<String, Integer> TRIES = new HashMap<>();

    // ------------------------------------------------------------------ pharmacy
    /** Marks for the pharmacy shell below (local coordinates). */
    public static Marks pharmacyMarks() {
        Marks m = new Marks();
        for (int x : new int[]{6, 7, 9, 10}) m.add("counter", x, 1, 8, S);
        m.add("till", 8, 1, 8, S);
        m.add("cabinet", 4, 1, 4, S).add("cabinet", 7, 1, 4, S).add("cabinet", 10, 1, 4, S);
        m.add("npc", 8, 1, 7, S, "resident|chemist|Pharmacist");
        m.add("guard", 4, 1, 10, S, "shop");
        return m;
    }

    public static void pharmacyShell(Plot p) {
        Block wall = Blocks.WHITE_CONCRETE, trim = Blocks.LIGHT_GRAY_CONCRETE, green = Blocks.LIME_CONCRETE;
        p.fill(0, 0, 0, PH_W - 1, 0, PH_D - 1, Blocks.STONE_BRICKS);
        p.checker(2, 3, 14, 12, 0, Blocks.WHITE_CONCRETE, Blocks.LIGHT_GRAY_CONCRETE);
        p.walls(2, 1, 3, 14, 5, 12, wall);
        p.fill(2, 6, 3, 14, 6, 12, trim);
        p.walls(2, 7, 3, 14, 7, 12, trim);
        p.fill(2, 1, 3, 14, 1, 3, trim); p.fill(2, 1, 12, 14, 1, 12, trim);
        for (int x : new int[]{3, 4, 5, 6, 10, 11, 12, 13}) { p.set(x, 2, 12, Blocks.LIGHT_BLUE_STAINED_GLASS); p.set(x, 3, 12, Blocks.LIGHT_BLUE_STAINED_GLASS); }
        p.air(8, 1, 12); p.air(8, 2, 12); p.door(8, 1, 12, Blocks.BIRCH_DOOR, S, false);
        p.fill(2, 4, 12, 14, 5, 12, Blocks.BLACK_CONCRETE);                       // sign board
        p.fill(7, 4, 13, 9, 4, 13, green); p.fill(8, 3, 13, 8, 5, 13, green);     // green cross over the door
        p.set(2, 2, 8, Blocks.LIGHT_BLUE_STAINED_GLASS); p.set(14, 2, 8, Blocks.LIGHT_BLUE_STAINED_GLASS);
        // back room: partition with a door, staff side shelves
        p.fill(3, 1, 6, 13, 3, 6, wall); p.air(12, 1, 6); p.air(12, 2, 6); p.door(12, 1, 6, Blocks.BIRCH_DOOR, S, false);
        for (int x = 3; x <= 13; x += 2) { p.set(x, 1, 7, Blocks.SMOOTH_QUARTZ_SLAB); }
        for (int x : new int[]{3, 4, 12, 13}) { p.set(x, 2, 3, Blocks.WHITE_STAINED_GLASS); p.set(x, 3, 3, Blocks.LIME_STAINED_GLASS); }
        // customer shelves and bench
        for (int x : new int[]{4, 5, 11, 12}) { p.set(x, 1, 10, Blocks.SMOOTH_QUARTZ); p.set(x, 2, 10, Blocks.LIGHT_BLUE_STAINED_GLASS); }
        p.set(3, 1, 11, Blocks.BIRCH_STAIRS.defaultBlockState().setValue(net.minecraft.world.level.block.StairBlock.FACING, E));
        for (int x : new int[]{5, 11}) for (int z : new int[]{4, 9}) p.set(x, 5, z, Lamps.ceiling());
        p.set(3, 5, 13, Lamps.wall(S)); p.set(13, 5, 13, Lamps.wall(S));
        p.set(1, 1, 13, Blocks.POTTED_FERN); p.set(15, 1, 13, Blocks.POTTED_FERN);
        PharmaBuild.label(p, 3, 13, 5, 12, 3.0f, "CITYCARE PHARMACY", 0x7CFF8A);
    }

    static void label(Plot p, int x0, int x1, int y, int z, float scale, String text, int color) {
        BlockPos a = p.wp(x0, y, z), b = p.wp(x1, y, z), f = p.wp(x0, y, z + 1);
        double cx = (a.getX() + b.getX()) / 2.0 + 0.5, cz = (a.getZ() + b.getZ()) / 2.0 + 0.5;
        int fx = f.getX() - a.getX(), fz = f.getZ() - a.getZ();
        Direction dir = Direction.fromDelta(fx, 0, fz);
        if (dir == null) return;
        double lx = cx + fx * 0.56, lz = cz + fz * 0.56, ly = a.getY() + 0.5;
        ServerLevel lvl = p.lv;
        p.then(() -> { try { net.indcomplex.world.Sites.label(lvl, lx, ly, lz, dir, scale, text, color); } catch (Throwable ignored) { } });
    }

    /** Lot for a template pharmacy: 11x15 building + 1 block yard behind (the rear door opens there) + 1 block apron in front. */
    public static final int TPL_W = 13, TPL_D = 17;

    static String tplNation(String nat) { return nat == null ? "tarnfell" : net.indcomplex.world.NationArt.landmarks(nat); }

    /** The hand-drawn pharmacy (or _b) for this nation, never a corner version; null when the nation has none. */
    public static net.indcomplex.world.Arch.Choice pharmChoice(String nat, long seed) {
        String tn = tplNation(nat);
        for (int pass = 0; pass < 2; pass++) {
            List<net.indcomplex.world.Arch.Choice> l = new ArrayList<>();
            for (var c : net.indcomplex.world.Arch.choices(tn, "shop")) if (c.name().startsWith("pharmacy") && !c.name().contains("corner")) l.add(c);
            if (!l.isEmpty()) return l.get((int) Math.floorMod(seed, (long) l.size()));
            tn = "tarnfell";
        }
        return null;
    }

    /** Template marks (world space) -> pharma function marks. THE one mapping for hand-drawn pharmacies. */
    static List<PharmaWire.WMark> pharmacyMarks(net.indcomplex.world.Arch.Placed pl) {
        List<PharmaWire.WMark> o = new ArrayList<>();
        BlockPos safe = null;
        for (var m : pl.marks()) if (m.kind().equals("safe")) safe = m.pos();
        BlockPos shelf = null;
        for (var m : pl.marks()) if (m.kind().equals("shelf") && safe != null && (shelf == null || m.pos().distSqr(safe) < shelf.distSqr(safe))) shelf = m.pos();
        if (shelf != null) o.add(new PharmaWire.WMark("cabinet", shelf, Direction.SOUTH, ""));    // dispensary shelf nearest the safe room = second cabinet
        for (var m : pl.marks()) {
            switch (m.kind()) {
                case "clerk" -> o.add(new PharmaWire.WMark("npc", m.pos(), m.facing(), "resident|chemist|Pharmacist"));
                case "counter" -> o.add(new PharmaWire.WMark("counter", m.pos(), m.facing(), ""));     // buy medication here
                case "alarm" -> o.add(new PharmaWire.WMark("till", m.pos(), m.facing(), ""));         // the bell cell on the counter becomes the (robbable) till
                case "safe" -> o.add(new PharmaWire.WMark("cabinet", m.pos(), m.facing(), ""));       // locked drug cabinet in the safe room
                default -> { }
            }
        }
        if (pl.door() != null) o.add(new PharmaWire.WMark("guard", pl.door().north(2), Direction.SOUTH, "shop"));
        return o;
    }

    /** Build a pharmacy with its lot origin at (ox, oy, oz) (oy = ground block). nat = nation of the town (null = tarnfell templates). */
    public static BoundingBox pharmacy(ServerLevel lv, int ox, int oy, int oz) { return pharmacy(lv, ox, oy, oz, null); }
    public static BoundingBox pharmacy(ServerLevel lv, int ox, int oy, int oz, String nat) {
        long seed = BlockPos.asLong(ox, oy, oz);
        var ch = pharmChoice(nat, seed);
        int W = ch != null ? TPL_W : PH_W, D = ch != null ? TPL_D : PH_D;
        Plot p = new Plot(lv, ox, oy, oz, 0, seed);
        if (ch != null) {
            // paved apron + yard, then the hand-drawn building, then the function blocks on its marks
            p.fill(0, 0, 0, W - 1, 0, D - 1, Blocks.STONE_BRICKS);
            var put = (net.indcomplex.world.Arch.Put) (x, y, z, st) -> p.ops.add(new Plot.Op(new BlockPos(x, y, z), st, null));
            var pl = net.indcomplex.world.Arch.place(put, tplNation(nat), ch, ox + 1, oy, oz + 1, Direction.SOUTH, seed, "CityCare Pharmacy");
            if (pl != null) {
                // stands inside a town: the town's own ground is level, nothing to blend
                for (var l : pl.labels()) p.then(() -> { try { net.indcomplex.world.Sites.label(lv, l.x(), l.y(), l.z(), l.facing(), l.scale(), l.text(), l.color()); } catch (Throwable ignored) { } });
                PharmaWire.wireWorld(p, pharmacyMarks(pl), null, null);
            } else { ch = null; }
        }
        if (ch == null) {
            W = PH_W; D = PH_D;
            pharmacyShell(p);
            PharmaWire.wire(p, pharmacyMarks(), null, null);
            // BLEND: fallback shell only (no template for this nation)
        }
        BoundingBox box = new BoundingBox(ox - 1, oy - 3, oz - 1, ox + W, oy + 28, oz + D);
        if (Hooks.claimed.test(box)) { IndComplex.LOG.info("pharma: pharmacy at {} {} {} not built, a player's land claim is there", ox, oy, oz); return box; }
        Hooks.reservedAreas.add(box);
        PharmaData d = PharmaData.get(lv.getServer());
        PharmaData.Placed pp = new PharmaData.Placed();
        pp.kind = "pharmacy"; pp.centre = new BlockPos(ox + W / 2, oy + 1, oz + D / 2).asLong(); pp.hasBox = true;
        pp.box = new int[]{box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()};
        d.placed.add(pp); d.setDirty();
        net.indcomplex.world.SafeSwap.done(lv.getServer().overworld(), PharmacySwap.key(ox, oz), PharmacySwap.VERSION);   // drawn new: nothing to swap
        Builder.submit(lv, p, box);
        IndComplex.LOG.info("pharma: pharmacy ({}) at {} {} {}", ch != null ? ch.name() : "shell", ox, oy, oz);
        return box;
    }

    // ------------------------------------------------------------------ HQ
    /** Marks for the HQ shell (local coordinates). */
    public static Marks hqMarks() {
        Marks m = new Marks();
        m.add("desk", 24, 1, 28, S).add("desk", 31, 1, 28, S);
        m.add("npc", 24, 1, 27, S, "resident|exec|Receptionist");
        m.add("vault_door", 35, 1, 13, W);
        for (int z : new int[]{11, 13, 15}) m.add("fridge", 46, 1, z, W);
        m.add("fridge", 44, 1, 16, N);
        m.add("safe", 38, 1, 10, S).add("safe", 42, 1, 10, S);
        m.add("siren", 8, 5, 22, S).add("siren", 47, 5, 22, S).add("siren", 27, 6, 33, S);
        m.add("camera", 20, 6, 22, S).add("camera", 36, 5, 18, W).add("camera", 40, 5, 11, S).add("camera", 26, 6, 32, S);
        m.add("guard", 20, 1, 30, S).add("guard", 36, 1, 30, S).add("guard", 12, 1, 15, S).add("guard", 24, 1, 19, S).add("guard", 30, 1, 12, S)
         .add("guard", 41, 1, 13, S).add("guard", 22, 1, 44, S).add("guard", 33, 1, 44, S);
        return m;
    }

    public static void hqShell(Plot p, Block accent, String name) {
        Block wall = Blocks.WHITE_CONCRETE, gray = Blocks.LIGHT_GRAY_CONCRETE, dark = Blocks.GRAY_CONCRETE;
        p.fill(0, 0, 0, HQ_W - 1, 0, HQ_D - 1, gray);
        for (int x : new int[]{3, 34}) { p.fill(x, 0, 39, x + 18, 0, 45, Blocks.GRASS_BLOCK); p.fill(x, 1, 45, x + 18, 1, 45, Blocks.OAK_LEAVES); }
        p.fill(24, 0, 36, 31, 0, 47, dark);
        for (int x = 9; x <= 47; x += 4) p.fill(x, 0, 37, x, 0, 38, Blocks.WHITE_CONCRETE);   // parking stripes
        // perimeter fence with pillars, gate gap at x 25..30
        for (int x = 0; x < HQ_W; x++) { if (x < 25 || x > 30) { p.set(x, 1, HQ_D - 1, Blocks.IRON_BARS); p.set(x, 2, HQ_D - 1, Blocks.IRON_BARS); } p.set(x, 1, 0, Blocks.IRON_BARS); p.set(x, 2, 0, Blocks.IRON_BARS); }
        for (int z = 0; z < HQ_D; z++) for (int x : new int[]{0, HQ_W - 1}) { p.set(x, 1, z, Blocks.IRON_BARS); p.set(x, 2, z, Blocks.IRON_BARS); }
        for (int[] c : new int[][]{{0, 0}, {HQ_W - 1, 0}, {0, HQ_D - 1}, {HQ_W - 1, HQ_D - 1}, {24, HQ_D - 1}, {31, HQ_D - 1}})
            { p.fill(c[0], 1, c[1], c[0], 3, c[1], Blocks.STONE_BRICKS); p.set(c[0], 4, c[1], Lamps.flood(S)); }
        // main building
        p.checker(7, 9, 48, 33, 0, Blocks.WHITE_CONCRETE, Blocks.LIGHT_GRAY_CONCRETE);
        p.walls(6, 1, 8, 49, 7, 34, wall);
        p.walls(6, 1, 8, 49, 1, 34, dark);
        p.fill(6, 8, 8, 49, 8, 34, gray); p.walls(6, 9, 8, 49, 9, 34, dark);
        for (int x : new int[]{6, 13, 20, 33, 41, 49}) p.fill(x, 1, 34, x, 7, 34, gray);
        for (int x = 8; x <= 47; x++) { if (x == 13 || x == 20 || x == 33 || x == 41) continue; if (x >= 26 && x <= 29) continue; for (int y = 2; y <= 5; y++) p.set(x, y, 34, Blocks.LIGHT_BLUE_STAINED_GLASS); }
        for (int x : new int[]{27, 28}) { p.air(x, 1, 34); p.air(x, 2, 34); p.door(x, 1, 34, Blocks.BIRCH_DOOR, S, false); }
        p.fill(7, 6, 34, 48, 7, 34, accent);                                                      // company colour band
        p.fill(24, 2, 35, 31, 2, 35, Blocks.SMOOTH_QUARTZ_SLAB.defaultBlockState());              // entrance canopy
        p.fill(24, 5, 35, 31, 5, 36, gray);
        // lobby / lab partition (door gap x 27..28)
        p.fill(7, 1, 23, 48, 6, 23, wall); for (int x : new int[]{27, 28}) { p.air(x, 1, 23); p.air(x, 2, 23); p.door(x, 1, 23, Blocks.BIRCH_DOOR, S, false); }
        p.fill(8, 1, 22, 47, 1, 22, Blocks.AIR);
        // vault: reinforced shell, 3x3 opening on its west face (the door goes in from the marks)
        p.walls(35, 1, 9, 47, 6, 17, Blocks.REINFORCED_DEEPSLATE);
        p.fill(36, 6, 10, 46, 6, 16, Blocks.REINFORCED_DEEPSLATE);
        p.clear(36, 1, 10, 46, 5, 16);
        p.clear(35, 1, 12, 35, 3, 14);
        p.fill(36, 0, 10, 46, 0, 16, Blocks.POLISHED_BLACKSTONE);
        for (int x : new int[]{38, 42, 46}) p.set(x, 5, 13, Lamps.ceiling());
        // lab hall: benches, bioreactors, lamps
        for (int x = 9; x <= 31; x += 2) { p.set(x, 1, 13, Blocks.SMOOTH_QUARTZ); p.set(x, 2, 13, Blocks.LIGHT_BLUE_STAINED_GLASS); p.set(x, 1, 18, Blocks.SMOOTH_QUARTZ); }
        for (int x : new int[]{9, 13, 17}) { p.fill(x, 1, 10, x + 1, 3, 11, Blocks.IRON_BLOCK); p.set(x, 4, 10, Blocks.GLASS); p.set(x + 1, 4, 11, Blocks.GLASS); p.set(x, 3, 12, Blocks.COPPER_BLOCK); }
        p.fill(22, 1, 9, 31, 1, 9, Blocks.LIGHT_GRAY_CONCRETE); p.fill(22, 2, 9, 31, 4, 9, Blocks.WHITE_STAINED_GLASS);
        for (int x = 11; x <= 31; x += 5) for (int z : new int[]{11, 17}) p.set(x, 7, z, Lamps.ceiling());
        // lobby: benches, plants, lamps
        for (int x : new int[]{11, 14, 17, 38, 41, 44}) p.stair(x, 1, 31, Blocks.BIRCH_STAIRS, N, false);
        for (int x : new int[]{9, 46}) { p.set(x, 1, 32, Blocks.POTTED_FERN); p.set(x, 1, 25, Blocks.POTTED_FERN); }
        p.fill(22, 1, 28, 33, 1, 28, Blocks.SMOOTH_QUARTZ_SLAB.defaultBlockState());
        for (int x = 12; x <= 44; x += 8) for (int z : new int[]{26, 31}) p.set(x, 7, z, Lamps.ceiling());
        p.set(8, 5, 35, Lamps.wall(S)); p.set(47, 5, 35, Lamps.wall(S));
        PharmaBuild.label(p, 12, 43, 7, 34, 7.0f, name.toUpperCase(Locale.ROOT), 0xFFFFFF);
    }

    static Block accentFor(String company) {
        return switch (company) { case "halvorsen_biologics" -> Blocks.BLUE_CONCRETE; case "meridian_pharma" -> Blocks.RED_CONCRETE; case "calloway_therapeutics" -> Blocks.GREEN_CONCRETE; default -> Blocks.ORANGE_CONCRETE; };
    }

    /** Template for a pharma company's works: its own nation's drawing when it exists, else the Meridian campus (valemont) for all four. */
    static String[] worksTemplate(String company) {
        String[][] own = {{"halvorsen_biologics", "ostmark", "pharma_halvorsen_works"}, {"meridian_pharma", "valemont", "pharma_meridian_works"},
                {"calloway_therapeutics", "red_mesa", "pharma_calloway_works"}, {"kestrel_biosciences", "verdant", "pharma_kestrel_works"}};
        for (String[] t : own) if (t[0].equals(company) && net.indcomplex.world.Arch.landmarkSize(t[1], t[2]) != null) return new String[]{t[1], t[2]};
        return new String[]{"valemont", "pharma_meridian_works"};
    }

    static Direction frontOf(String f) { return switch (f == null ? "S" : f) { case "N" -> N; case "E" -> E; case "W" -> W; default -> S; }; }

    /** Template marks (world space) -> HQ function marks. */
    static List<PharmaWire.WMark> hqMarks(net.indcomplex.world.Arch.Placed pl) {
        List<PharmaWire.WMark> o = new ArrayList<>();
        BlockPos vc = null; int nv = 0, vx = 0, vy = 0, vz = 0;
        for (var m : pl.marks()) if (m.kind().equals("vault_box")) { vx += m.pos().getX(); vy += m.pos().getY(); vz += m.pos().getZ(); nv++; }
        if (nv > 0) vc = new BlockPos(vx / nv, vy / nv, vz / nv);
        int guards = 0, sirens = 0, cams = 0, clerks = 0;
        for (var m : pl.marks()) {
            Direction f = m.facing();
            switch (m.kind()) {
                case "clerk" -> { if (clerks++ < 3) o.add(new PharmaWire.WMark("npc", m.pos(), f, "resident|exec|Clerk")); }
                case "counter" -> o.add(new PharmaWire.WMark("counter", m.pos(), f, ""));
                case "desk" -> o.add(new PharmaWire.WMark("desk", m.pos(), f, ""));
                case "till" -> o.add(new PharmaWire.WMark("till", m.pos(), f, ""));
                case "cabinet", "stash" -> o.add(new PharmaWire.WMark("cabinet", m.pos(), f, ""));
                case "fridge", "vault_box" -> o.add(new PharmaWire.WMark("fridge", m.pos(), f, ""));
                case "safe" -> o.add(new PharmaWire.WMark("safe", m.pos(), f, ""));
                case "camera" -> { if (cams++ < 4) o.add(new PharmaWire.WMark("camera", m.pos(), f, "")); }
                case "alarm" -> { if (sirens++ < 4) o.add(new PharmaWire.WMark("siren", m.pos(), f, "")); }
                case "guard" -> { if (guards++ < 10) o.add(new PharmaWire.WMark("guard", m.pos(), f, "hq")); }
                case "vault_door" -> {
                    // controller faces the robbers' side = away from the vault contents
                    Direction fd = f;
                    if (vc != null) { int dx = m.pos().getX() - vc.getX(), dz = m.pos().getZ() - vc.getZ(); fd = Math.abs(dx) >= Math.abs(dz) ? (dx >= 0 ? E : W) : (dz >= 0 ? S : N); }
                    o.add(new PharmaWire.WMark("vault_door", m.pos(), fd, ""));
                }
                default -> { }
            }
        }
        return o;
    }

    /** Build an HQ. (ox, oz) = lowest corner of its footprint (56x48, or 48x56 on an east/west front), oy = ground. front: which side faces the capital. */
    public static BoundingBox hq(ServerLevel lv, String company, String name, int ox, int oy, int oz) { return hq(lv, company, name, ox, oy, oz, S); }
    public static BoundingBox hq(ServerLevel lv, String company, String name, int ox, int oy, int oz, Direction front) {
        boolean turned = front == E || front == W;
        int bw = turned ? HQ_D : HQ_W, bd = turned ? HQ_W : HQ_D;
        Plot p = new Plot(lv, ox, oy, oz, 0, BlockPos.asLong(ox, oy, oz));
        String[] tp = worksTemplate(company);
        var put = (net.indcomplex.world.Arch.Put) (x, y, z, st) -> p.ops.add(new Plot.Op(new BlockPos(x, y, z), st, null));
        var pl = net.indcomplex.world.Arch.landmark(put, tp[0], tp[1], ox, oy, oz, front);
        if (pl != null) {
            net.indcomplex.world.Blend.queue(lv, new net.indcomplex.world.Blend.Spec("pharma_hq_" + company, ox, oz, ox + bw - 1, oz + bd - 1, oy).width(6, 40).seed(company.hashCode()));   // grade the land round the campus
            for (var l : pl.labels()) p.then(() -> { try { net.indcomplex.world.Sites.label(lv, l.x(), l.y(), l.z(), l.facing(), l.scale(), l.text(), l.color()); } catch (Throwable ignored) { } });
            PharmaWire.wireWorld(p, hqMarks(pl), null, null);
        } else {
            hqShell(p, accentFor(company), name);   // BLEND: fallback shell
            PharmaWire.wire(p, hqMarks(), null, null);
            bw = HQ_W; bd = HQ_D;
        }
        BoundingBox box = new BoundingBox(ox - 2, oy - 7, oz - 2, ox + bw + 1, oy + 40, oz + bd + 1);
        if (Hooks.claimed.test(box)) {   // noted as built, so the fixed spot is not tried again
            PharmaData skipped = PharmaData.get(lv.getServer()); skipped.hqBuilt.add(company); skipped.setDirty();
            IndComplex.LOG.info("pharma: HQ {} at {} {} {} not built, a player's land claim is there", company, ox, oy, oz);
            return box;
        }
        Hooks.reservedAreas.add(box);
        PharmaData d = PharmaData.get(lv.getServer());
        d.placed.removeIf(q -> q.kind.equals("hq") && q.company.equals(company));
        PharmaData.Placed pp = new PharmaData.Placed();
        pp.kind = "hq"; pp.company = company; pp.centre = new BlockPos(ox + bw / 2, oy + 1, oz + bd / 2).asLong(); pp.hasBox = true;
        pp.box = new int[]{box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()};
        d.placed.add(pp); d.hqBuilt.add(company); d.setDirty();
        Builder.submit(lv, p, box);
        IndComplex.LOG.info("pharma: HQ {} ({}) at {} {} {}", company, pl != null ? tp[1] : "shell", ox, oy, oz);
        return box;
    }

    // ------------------------------------------------------------------ HQ list (offline plot) + scanning
    public record HqSite(String company, String name, String nation, int cx, int cz, int y, String front) {}
    private static List<HqSite> HQS;
    public static synchronized List<HqSite> hqSites() {
        if (HQS != null) return HQS;
        List<HqSite> l = new ArrayList<>();
        try (var r = new InputStreamReader(PharmaBuild.class.getResourceAsStream("/data/indcomplex/pharma_hqs.json"), StandardCharsets.UTF_8)) {
            JsonArray a = JsonParser.parseReader(r).getAsJsonArray();
            for (JsonElement e : a) { JsonObject o = e.getAsJsonObject(); l.add(new HqSite(o.get("company").getAsString(), o.get("name").getAsString(), o.get("nation").getAsString(), o.get("cx").getAsInt(), o.get("cz").getAsInt(), o.get("y").getAsInt(), o.has("front") ? o.get("front").getAsString() : "S")); }
        } catch (Exception ex) { IndComplex.LOG.warn("pharma: no pharma_hqs.json", ex); }
        return HQS = l;
    }
    /** the ground each company HQ is built on (core/Planned) */
    public static List<int[]> plannedFootprints() {
        List<int[]> out = new ArrayList<>();
        for (HqSite h : hqSites()) {
            String f = h.front() == null || h.front().isEmpty() ? "" : h.front().substring(0, 1).toUpperCase(java.util.Locale.ROOT);
            int w = f.equals("E") || f.equals("W") ? 48 : 56, d = 104 - w;
            out.add(new int[]{h.cx() - w / 2 - 2, h.cz() - d / 2 - 2, h.cx() + w / 2 + 1, h.cz() + d / 2 + 1});
        }
        return out;
    }
    public static HqSite hqSite(String company) { for (HqSite s : hqSites()) if (s.company.equals(company)) return s; return null; }

    static void scan(MinecraftServer srv, ServerLevel lv) {
        if (Builder.pending() > 1) return;
        PharmaData d = PharmaData.get(srv);
        if (hqScan(srv, lv, d)) return;
        pharmacyScan(srv, lv, d);
    }

    private static boolean hqScan(MinecraftServer srv, ServerLevel lv, PharmaData d) {
        for (HqSite h : hqSites()) {
            if (d.hqBuilt.contains(h.company)) continue;
            boolean near = false;
            for (ServerPlayer p : lv.players()) if (!p.isSpectator() && Math.abs(p.getX() - h.cx) < 200 && Math.abs(p.getZ() - h.cz) < 200) near = true;
            if (!near) continue;
            Direction hf = frontOf(h.front); boolean tn = hf == E || hf == W; int bw = tn ? HQ_D : HQ_W, bd = tn ? HQ_W : HQ_D;
            int ox = h.cx - bw / 2, oz = h.cz - bd / 2;
            if (!ChunkGate.ready(lv, ox - 8, oz - 8, ox + bw + 8, oz + bd + 8)) return false;
            Integer by = hqGround(lv, ox, oz, bw, bd);
            if (by == null) {
                int t = TRIES.merge("hq:" + h.company, 1, Integer::sum);
                if (t >= 6) { d.hqBuilt.add(h.company); d.setDirty(); IndComplex.LOG.warn("pharma: HQ {} site unusable, skipped", h.company); }
                continue;
            }
            hq(lv, h.company, h.name, ox, by, oz, hf);
            return true;
        }
        return false;
    }

    /** Ground of a hand-picked HQ site. Caves, ravines and a few wet or built columns are fine (the builder fills up to 12 deep); null only when over 30 % is unusable. */
    public static Integer hqGround(ServerLevel lv, int x0, int z0, int w, int d) {
        List<Integer> hs = new ArrayList<>();
        int all = 0;
        for (int x = x0; x < x0 + w; x += 5) for (int z = z0; z < z0 + d; z += 5) {
            all++;
            int g = Builder.ground(lv, x, z);
            if (g != Integer.MIN_VALUE) hs.add(g);
        }
        if (hs.size() * 10 < all * 7) return null;
        Collections.sort(hs);
        return hs.get(hs.size() / 2);
    }

    /** Median natural ground y of a rectangle, or null if any sampled column is water / built / slope too steep. */
    static Integer groundMedian(ServerLevel lv, int x0, int z0, int w, int d, int maxSlope) {
        List<Integer> hs = new ArrayList<>();
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int x = x0; x < x0 + w; x += 5) for (int z = z0; z < z0 + d; z += 5) {
            int g = Builder.ground(lv, Math.min(x, x0 + w - 1), Math.min(z, z0 + d - 1));
            if (g == Integer.MIN_VALUE) return null;
            hs.add(g); lo = Math.min(lo, g); hi = Math.max(hi, g);
        }
        if (hi - lo > maxSlope) return null;
        Collections.sort(hs);
        return hs.get(hs.size() / 2);
    }

    private static void pharmacyScan(MinecraftServer srv, ServerLevel lv, PharmaData d) {
        List<String> nats = new ArrayList<>(); List<int[]> towns = new ArrayList<>(); List<String> keys = new ArrayList<>(); List<Integer> rad = new ArrayList<>();
        if (NationMap.active(lv)) {
            for (NationMap.Site s : NationMap.get().sites) if (s.kind().equals("capital") || s.kind().equals("town")) { towns.add(new int[]{s.x(), s.z()}); nats.add(s.nation()); keys.add("ph:" + s.id()); rad.add(Math.max(s.w(), s.d()) / 2); }
        } else { BlockPos c = Hooks.townCenter.get(lv); towns.add(new int[]{c.getX(), c.getZ()}); nats.add(null); keys.add("ph:town"); rad.add(60); }
        for (int i = 0; i < towns.size(); i++) {
            if (d.done.contains(keys.get(i))) continue;
            int cx = towns.get(i)[0], cz = towns.get(i)[1], r = rad.get(i);
            boolean near = false;
            for (ServerPlayer p : lv.players()) if (!p.isSpectator() && Math.abs(p.getX() - cx) < r + 60 && Math.abs(p.getZ() - cz) < r + 60) near = true;
            if (!near) continue;
            if (!ChunkGate.ready(lv, cx - r, cz - r, cx + r, cz + r)) return;
            if (Builder.ground(lv, cx, cz) != Integer.MIN_VALUE) continue;   // the town is not built yet: wait
            BlockPos centre = new BlockPos(cx, lv.getSeaLevel(), cz);
            String nat = nats.get(i);
            boolean tpl = pharmChoice(nat, 0) != null; int lw = tpl ? TPL_W : PH_W, ld = tpl ? TPL_D : PH_D;
            Lots.Lot lot = Lots.findAnywhere(lv, centre, lw, ld, 12, r + 25, CLAIMED, 3, false);
            if (lot == null) lot = Lots.findAnywhere(lv, centre, lw, ld, 12, r + 40, CLAIMED, 7, false);
            if (lot == null) {
                int t = TRIES.merge(keys.get(i), 1, Integer::sum);
                if (t >= 5) { d.done.add(keys.get(i)); d.setDirty(); }
                return;
            }
            CLAIMED.add(pharmacy(lv, lot.wx(), lot.baseY(), lot.wz(), nat));
            d.done.add(keys.get(i)); d.setDirty();
            return;
        }
    }
}
