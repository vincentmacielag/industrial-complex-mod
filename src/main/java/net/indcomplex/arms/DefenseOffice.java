/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.arms;

import net.indcomplex.IndComplex;
import net.indcomplex.world.Canvas;
import net.indcomplex.world.Sites;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

import java.util.concurrent.ConcurrentHashMap;

/** The defense office lot (21 x 21, front faces south): showroom, reception with a sales officer, conference room, guard at the door. */
final class DefenseOffice {
    private DefenseOffice() {}
    private static final ConcurrentHashMap<String, Integer> COUNT = new ConcurrentHashMap<>();
    private static BlockState s(Block b) { return b.defaultBlockState(); }

    static void build(ServerLevel level, BlockPos centre, Rotation rot, String nation, String name) {
        String nat = nation == null || nation.isEmpty() ? "ostrand" : nation;
        var cos = DefCo.of(nat);
        DefCo.Co co = cos.get(Math.floorMod(COUNT.merge(nat, 1, Integer::sum) - 1, cos.size()));
        buildFor(level, centre, rot, nat, co);
    }

    static void buildFor(ServerLevel level, BlockPos centre, Rotation rot, String nat, DefCo.Co co) {
        var site = new Sites.Site("defense_office", "Defense Office", 21, 21, 12, c -> body(c, nat, co));
        Sites.placeLive(level, site, centre.getX(), centre.getZ(), rot, centre.asLong(), centre.getY());
    }

    private static final java.util.Random RND = new java.util.Random();

    /** Picks the nation's hand-made template: office, then warehouse, shop (not a bakery), home; a nation without one uses tarnfell's. */
    private static net.indcomplex.world.Arch.Choice pick(String nat, long seed) {
        for (String n : new String[]{nat, "tarnfell"}) for (String use : new String[]{"office", "warehouse", "shop", "home"}) {
            var l = new java.util.ArrayList<>(net.indcomplex.world.Arch.choices(n, use));
            l.removeIf(ch -> ch.name().contains("bakery") || ch.name().contains("cafe") || ch.w() > 19 || ch.d() > 15);
            if (!l.isEmpty()) return l.get((int) Math.floorMod(seed, (long) l.size()));
        }
        return null;
    }
    private static String tplNation(String nat, net.indcomplex.world.Arch.Choice ch) {
        for (String use : new String[]{"office", "warehouse", "shop", "home"}) for (var x : net.indcomplex.world.Arch.choices(nat, use)) if (x.equals(ch)) return nat;
        return "tarnfell";
    }

    private static void body(Canvas c, String nat, DefCo.Co co) {
        BlockState dark = s(Blocks.GRAY_CONCRETE), quartz = s(Blocks.QUARTZ_BLOCK), pillar = s(Blocks.QUARTZ_PILLAR);
        BlockState wool = s(switch (nat) { case "ostrand" -> Blocks.RED_WOOL; case "valemont" -> Blocks.LIGHT_BLUE_WOOL; case "red_mesa" -> Blocks.ORANGE_WOOL; case "verdant" -> Blocks.LIME_WOOL;
            case "ironhaven" -> Blocks.CYAN_WOOL; case "brinehold" -> Blocks.PURPLE_WOOL; case "tarnfell" -> Blocks.WHITE_WOOL; case "kaldera" -> Blocks.GRAY_WOOL; case "sunreach" -> Blocks.YELLOW_WOOL; default -> Blocks.GREEN_WOOL; });
        Direction S = Direction.SOUTH, N = Direction.NORTH;
        var ch = pick(nat, co.id().hashCode());
        int bw = ch == null ? 11 : ch.w(), bd = ch == null ? 13 : ch.d();
        int x0 = (21 - bw) / 2, z0 = 19 - bd;   // building box at the front of the lot, forecourt z 19..20, yard behind
        c.foundation(0, 0, 20, 20, s(Blocks.STONE), 16);
        c.fillPick(0, 0, 0, 20, 0, 20, s(Blocks.STONE_BRICKS), s(Blocks.ANDESITE), s(Blocks.STONE_BRICKS));
        c.fill(0, 0, 19, 20, 0, 20, s(Blocks.SMOOTH_STONE));
        c.fill(9, 0, 19, 11, 0, 20, s(Blocks.POLISHED_ANDESITE));
        // ---- fenced yard behind: concrete pad, crates, one supply truck, flood lamp
        int yardZ = z0 - 1;
        if (yardZ >= 3) {
            c.fill(1, 0, 1, 19, 0, yardZ, s(Blocks.GRAY_CONCRETE));
            for (int x = 0; x <= 20; x++) c.set(x, 1, 0, s(Blocks.IRON_BARS));
            for (int z = 0; z <= yardZ; z++) { c.set(0, 1, z, s(Blocks.IRON_BARS)); c.set(20, 1, z, s(Blocks.IRON_BARS)); }
            for (int z = 0; z <= yardZ; z += 4) { c.fill(0, 1, z, 0, 2, z, s(Blocks.STONE_BRICK_WALL)); c.fill(20, 1, z, 20, 2, z, s(Blocks.STONE_BRICK_WALL)); }
            for (int x = 0; x <= 20; x += 5) c.fill(x, 1, 0, x, 2, 0, s(Blocks.STONE_BRICK_WALL));
            for (int[] cr : new int[][]{{2, 2}, {3, 2}, {2, 3}, {17, 2}, {18, 2}, {18, 3}}) { c.set(cr[0], 1, cr[1], s(Blocks.BARREL)); }
            c.set(3, 2, 2, s(Blocks.BARREL)); c.set(18, 2, 2, s(Blocks.BARREL));
            c.set(10, 1, 1, net.indcomplex.world.Lamps.flood(S));
        }
        c.autoLight = false;
        // ---- forecourt: hedges, planters, street lamps, flag
        for (int x = 0; x <= 20; x++) { if (x >= 8 && x <= 12) continue; c.set(x, 1, 20, s(Blocks.OAK_LEAVES).setValue(LeavesBlock.PERSISTENT, true)); }
        for (int z = yardZ + 1; z <= 19; z++) { c.set(0, 1, z, s(Blocks.OAK_LEAVES).setValue(LeavesBlock.PERSISTENT, true)); c.set(20, 1, z, s(Blocks.OAK_LEAVES).setValue(LeavesBlock.PERSISTENT, true)); }
        for (int x : new int[]{7}) { var base = c.pos(x, 1, 19); net.indcomplex.world.Lamps.street((p, st) -> c.lv.setBlock(p, st, 2), base, c.dir(S)); }
        c.fill(2, 1, 19, 2, 9, 19, s(Blocks.COBBLESTONE_WALL)); c.set(2, 10, 19, s(Blocks.GOLD_BLOCK));
        {   BlockState wh = s(Blocks.WHITE_WOOL);
            c.fill(3, 7, 19, 5, 7, 19, wool); c.fill(3, 10, 19, 5, 10, 19, wool); c.fill(3, 8, 19, 5, 9, 19, wh); c.set(4, 8, 19, wool); c.set(4, 9, 19, wool); }
        c.stair(7, 1, 20, Blocks.QUARTZ_STAIRS, N, false); c.stair(13, 1, 20, Blocks.QUARTZ_STAIRS, N, false);
        {   // freestanding name board right of the path: black board, lit by flood lamps, company name large + DEFENSE SALES line
            BlockState blk = s(Blocks.BLACK_CONCRETE);
            c.fill(13, 1, 19, 13, 2, 19, s(Blocks.STONE_BRICK_WALL)); c.fill(19, 1, 19, 19, 2, 19, s(Blocks.STONE_BRICK_WALL));
            c.fill(13, 3, 19, 19, 6, 19, blk);
            for (int x : new int[]{14, 16, 18}) c.set(x, 7, 19, net.indcomplex.world.Lamps.flood(S));
        }
        c.finish();
        ServerLevel lv = c.lv instanceof ServerLevel x ? x : null;
        if (lv == null || c.isEmpty() || ch == null) return;
        // ---- the hand-made building
        Direction front = c.dir(S);
        BlockPos a = c.pos(x0, 0, z0), b = c.pos(x0 + bw - 1, 0, z0 + bd - 1);
        BlockPos corner = new BlockPos(Math.min(a.getX(), b.getX()), c.wy, Math.min(a.getZ(), b.getZ()));
        String company = shortName(co.name()).toUpperCase();
        var placed = net.indcomplex.world.Arch.place((x, y, z, st) -> lv.setBlock(new BlockPos(x, y, z), st, 2), tplNation(nat, ch), ch, corner.getX(), corner.getY(), corner.getZ(), front, co.id().hashCode(), company);
        if (placed == null) return;
        signName(c, lv, S, shortName(co.name()).toUpperCase(), "DEFENSE SALES - " + nationName(nat).toUpperCase());
        for (var l : placed.labels()) Sites.label(lv, l.x(), l.y(), l.z(), l.facing(), l.scale(), l.text(), l.color());
        // clerk at the template's own mark, else 3 blocks inside the door
        BlockPos door = placed.door(); Direction inward = front.getOpposite();
        BlockPos cl = door.relative(inward, 3); Direction cf = front;
        for (var m : placed.marks()) if (m.kind().equals("clerk")) { cl = m.pos(); cf = m.facing(); break; }
        clerk(lv, cl, cf, co);
        Direction back = cf.getOpposite();
        productWall(lv, cl, back, co);
        mannequins(lv, cl, cf);
        // guard stands beside the door, outside
        BlockPos g = door.relative(front, 2).relative(front.getClockWise(), 3);
        for (int dy = 0; dy < 4 && !lv.getBlockState(g).isAir(); dy++) g = g.above();
        c.guards.add(new Canvas.GuardSpawn(g, "gate"));
    }
    private static void signName(Canvas c, ServerLevel lv, Direction S, String name, String line) {
        String a = name, b = null;
        if (name.length() > 14 && name.contains(" ")) { int best = -1, mid = name.length() / 2; for (int i = 0; i < name.length(); i++) if (name.charAt(i) == ' ' && (best < 0 || Math.abs(i - mid) < Math.abs(best - mid))) best = i; a = name.substring(0, best); b = name.substring(best + 1); }
        int len = Math.max(a.length(), b == null ? 0 : b.length());
        float sc = (float) Math.min(5.0, 5.4 / (Math.max(6, len) * 0.105));
        if (b == null) lab(c, lv, 16.5, 5.1, 19.55, S, sc, a, 0xFFFFFF); else { lab(c, lv, 16.5, 5.6, 19.55, S, sc, a, 0xFFFFFF); lab(c, lv, 16.5, 4.6, 19.55, S, sc, b, 0xFFFFFF); }
        lab(c, lv, 16.5, 3.5, 19.55, S, 1.0f, line.length() > 24 ? line.substring(0, 24) : line, 0xFFD060);
    }
    private static void lab(Canvas c, ServerLevel lv, double x, double y, double z, Direction facing, float scale, String text, int color) {
        BlockPos p = c.pos((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
        double dx = x - Math.floor(x) - 0.5, dz = z - Math.floor(z) - 0.5;
        double rx = switch (c.rot) { case NONE -> dx; case CLOCKWISE_90 -> -dz; case CLOCKWISE_180 -> -dx; case COUNTERCLOCKWISE_90 -> dz; };
        double rz = switch (c.rot) { case NONE -> dz; case CLOCKWISE_90 -> dx; case CLOCKWISE_180 -> -dz; case COUNTERCLOCKWISE_90 -> -dx; };
        Sites.label(lv, p.getX() + 0.5 + rx, c.wy + y, p.getZ() + 0.5 + rz, c.dir(facing), scale, text, color);
    }
    private static String shortName(String n) { return n.length() > 26 ? n.substring(0, 26) : n; }
    static String nationName(String id) { var n = net.indcomplex.factions.Nation.get(id); return n == null ? id : n.name(); }

    private static ItemStack stack(String path) {
        var it = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", path));
        return it == null || it == net.minecraft.world.item.Items.AIR ? ItemStack.EMPTY : new ItemStack(it);
    }
    private static void productWall(ServerLevel lv, BlockPos clerk, Direction back, DefCo.Co co) {
        java.util.List<String> items = new java.util.ArrayList<>();
        for (DefCo.Cat k : co.wants()) for (String id : k.items) { String p = id.substring(id.indexOf(':') + 1); if (!stack(p).isEmpty() && !items.contains(p)) items.add(p); }
        BlockPos w = clerk; int n = 0;
        while (n++ < 6 && lv.getBlockState(w.relative(back)).isAir()) w = w.relative(back);
        if (lv.getBlockState(w.relative(back)).isAir()) return;
        Direction side = back.getClockWise(); int i = 0;
        for (int dy = 2; dy <= 3; dy++) for (int dx = -2; dx <= 2; dx++) { if (i >= items.size()) return; BlockPos p = w.relative(side, dx).above(dy - 1); if (frame(lv, p, back.getOpposite(), items.get(i))) i++; }
    }
    private static void clerk(ServerLevel lv, BlockPos p, Direction face, DefCo.Co co) {
        try {
            var e = net.indcomplex.core.Hooks.spawnNpc.spawn(lv, p, co.id(), "clerk");
            if (e != null) { float yaw = face.toYRot(); e.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, yaw, 0); e.setYHeadRot(yaw); e.setYBodyRot(yaw); }
        } catch (Exception ex) { IndComplex.LOG.warn("arms clerk failed", ex); }
    }
    private static boolean frame(ServerLevel lv, BlockPos p, Direction face, String item) {
        try {
            ItemStack st = stack(item);
            if (st.isEmpty() || !lv.getBlockState(p).isAir() || lv.getBlockState(p.relative(face.getOpposite())).isAir()) return false;
            ItemFrame f = new ItemFrame(lv, p, face); f.setItem(st, false); lv.addFreshEntity(f); return true;
        } catch (Exception ex) { IndComplex.LOG.warn("arms frame failed", ex); return false; }
    }
    /** Two armoured mannequins to the sides of the clerk, 3 blocks away, when the floor there is free. */
    private static void mannequins(ServerLevel lv, BlockPos clerk, Direction cf) {
        for (int sd : new int[]{-3, 3}) {
            try {
                BlockPos p = clerk.relative(cf.getClockWise(), sd);
                if (!lv.getBlockState(p).isAir() || !lv.getBlockState(p.above()).isAir() || lv.getBlockState(p.below()).isAir()) continue;
                ArmorStand st = new ArmorStand(lv, p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
                st.setYRot(cf.toYRot());
                st.setItemSlot(EquipmentSlot.HEAD, stack("ballistic_helmet")); st.setItemSlot(EquipmentSlot.CHEST, stack("ballistic_vest"));
                st.setItemSlot(EquipmentSlot.LEGS, stack("ballistic_pants")); st.setItemSlot(EquipmentSlot.FEET, stack("ballistic_boots"));
                lv.addFreshEntity(st);
            } catch (Exception ex) { IndComplex.LOG.warn("arms stand failed", ex); }
        }
    }
}
