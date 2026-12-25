/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.dev;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.*;

/** /indc dooraudit [radius]: door sanity + enclosed-room reachability scan around the player (loaded chunks only). */
public final class DoorAudit {
    private DoorAudit() {}

    private static final byte AIRY = 0, SOLID = 1, WOOD_DOOR = 2, IRON_DOOR = 3, GATE = 4;

    public static int run(CommandSourceStack src, int r) {
        ServerLevel lv = src.getLevel();
        BlockPos c0 = BlockPos.containing(src.getPosition());
        int x0 = c0.getX() - r, z0 = c0.getZ() - r, w = 2 * r + 1;
        int y0 = Math.max(lv.getMinBuildHeight() + 1, c0.getY() - 10), y1 = Math.min(lv.getMaxBuildHeight() - 3, c0.getY() + 56), h = y1 - y0 + 1;
        BlockState[] st = new BlockState[w * w * h];
        byte[] k = new byte[w * w * h];
        boolean[] loaded = new boolean[w * w];
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int cx = x0 >> 4; cx <= (x0 + w - 1) >> 4; cx++) for (int cz = z0 >> 4; cz <= (z0 + w - 1) >> 4; cz++) {
            LevelChunk ch = lv.getChunkSource().getChunkNow(cx, cz);
            if (ch == null) continue;
            for (int x = Math.max(x0, cx << 4); x <= Math.min(x0 + w - 1, (cx << 4) + 15); x++)
                for (int z = Math.max(z0, cz << 4); z <= Math.min(z0 + w - 1, (cz << 4) + 15); z++) {
                    loaded[(x - x0) + (z - z0) * w] = true;
                    for (int y = y0; y <= y1; y++) {
                        BlockState s = ch.getBlockState(mp.set(x, y, z));
                        int i = idx(w, h, x - x0, y - y0, z - z0);
                        st[i] = s;
                        Block b = s.getBlock();
                        if (b instanceof DoorBlock) k[i] = s.is(Blocks.IRON_DOOR) ? IRON_DOOR : WOOD_DOOR;
                        else if (b instanceof FenceGateBlock || b instanceof TrapDoorBlock) k[i] = GATE;
                        else if (b instanceof LadderBlock || b instanceof VineBlock) k[i] = AIRY;
                        else k[i] = s.getCollisionShape(lv, mp, CollisionContext.empty()).isEmpty() ? AIRY : SOLID;
                    }
                }
        }
        LAD = new boolean[k.length];
        for (int i = 0; i < k.length; i++) if (st[i] != null && st[i].getBlock() instanceof LadderBlock) LAD[i] = true;
        DOORS.clear();
        List<String> out = new ArrayList<>(); List<String> slices = new ArrayList<>();
        int missing = 0, noFloor = 0, blocked = 0, iron = 0, drop = 0, doors = 0, hingeless = 0;
        // door checks
        for (int x = 0; x < w; x++) for (int z = 0; z < w; z++) for (int y = 0; y < h; y++) {
            int i = idx(w, h, x, y, z);
            BlockState s = st[i];
            if (s == null || !(s.getBlock() instanceof DoorBlock)) continue;
            String at = (x0 + x) + " " + (y0 + y) + " " + (z0 + z);
            boolean lower = s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER;
            if (lower) {
                doors++;
                DOORS.add(new Object[]{x0 + x, y0 + y, z0 + z, f0(s), s.getBlock().builtInRegistryHolder().key().location().getPath()});
                out.add("DOOR " + at + " " + s.getValue(DoorBlock.FACING) + " " + s.getBlock().builtInRegistryHolder().key().location().getPath());
                BlockState up = y + 1 < h ? st[idx(w, h, x, y + 1, z)] : null;
                if (up == null || !(up.getBlock() instanceof DoorBlock) || up.getValue(DoorBlock.HALF) != DoubleBlockHalf.UPPER) { missing++; out.add("MISSING_UPPER " + at); }
                if (y == 0 || k[idx(w, h, x, y - 1, z)] != SOLID) { noFloor++; out.add("NO_FLOOR " + at); }
                Direction f = s.getValue(DoorBlock.FACING);
                for (int sgn = -1; sgn <= 1; sgn += 2) {
                    int fx = x + f.getStepX() * sgn, fz = z + f.getStepZ() * sgn;
                    if (fx < 0 || fz < 0 || fx >= w || fz >= w || !loaded[fx + fz * w]) continue;
                    boolean clear = y + 1 < h && isFree(k[idx(w, h, fx, y, fz)]) && isFree(k[idx(w, h, fx, y + 1, fz)]);
                    if (!clear) { blocked++; { BlockState b0 = st[idx(w, h, fx, y, fz)], b1 = y + 1 < h ? st[idx(w, h, fx, y + 1, fz)] : null; out.add("BLOCKED_" + (sgn > 0 ? "FRONT" : "BACK") + " " + at + " " + f + " by " + (b0 == null ? "?" : b0.getBlock().builtInRegistryHolder().key().location().getPath()) + "/" + (b1 == null ? "?" : b1.getBlock().builtInRegistryHolder().key().location().getPath())); } }
                    else {
                        boolean ground = false;
                        for (int d = 1; d <= 2 && y - d >= 0; d++) if (k[idx(w, h, fx, y - d, fz)] == SOLID) { ground = true; break; }
                        if (!ground) { drop++; out.add("DROP_" + (sgn > 0 ? "FRONT" : "BACK") + " " + at + " " + f); }
                    }
                }
                if (s.is(Blocks.IRON_DOOR) && !hasTrigger(st, w, h, x, y, z)) { iron++; out.add("IRON_NO_TRIGGER " + at); }
            } else {
                BlockState lo = y > 0 ? st[idx(w, h, x, y - 1, z)] : null;
                if (lo == null || !(lo.getBlock() instanceof DoorBlock) || lo.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) { missing++; out.add("MISSING_LOWER " + at); }
            }
        }
        // iron doors with triggers count as passable
        for (int i = 0; i < k.length; i++) if (k[i] == IRON_DOOR) {
            int z = i / (w * h), rem = i % (w * h), y = rem / w, x = rem % w;
            if (hasTrigger(st, w, h, x, y, z)) k[i] = WOOD_DOOR;
        }
        // walkability
        boolean[] stand = new boolean[k.length];
        for (int x = 0; x < w; x++) for (int z = 0; z < w; z++) { if (!loaded[x + z * w]) continue; for (int y = 1; y + 1 < h; y++) {
            int i = idx(w, h, x, y, z);
            if (LAD[i] && isFree(k[idx(w, h, x, y + 1, z)])) { stand[i] = true; continue; }
            if (isFree(k[i]) && isFree(k[idx(w, h, x, y + 1, z)]) && (k[idx(w, h, x, y - 1, z)] == SOLID || k[idx(w, h, x, y - 1, z)] == WOOD_DOOR)) {
                // the cell below being a door means the door's upper half: not a floor
                if (k[idx(w, h, x, y - 1, z)] == WOOD_DOOR) continue;
                stand[i] = true;
            }
        } }
        // columns' highest solid -> sky-open cells = seeds
        int[] top = new int[w * w];
        for (int x = 0; x < w; x++) for (int z = 0; z < w; z++) { int t = -1; for (int y = h - 1; y >= 0; y--) { byte kk = k[idx(w, h, x, y, z)]; if (kk == SOLID) { t = y; break; } } top[x + z * w] = t; }
        boolean[] seen = new boolean[k.length];
        ArrayDeque<Integer> q = new ArrayDeque<>();
        for (int x = 0; x < w; x++) for (int z = 0; z < w; z++) { int tt = top[x + z * w]; for (int y = Math.max(1, tt + 1); y + 1 < h; y++) { int i = idx(w, h, x, y, z); if (stand[i]) { seen[i] = true; q.add(i); } } }
        bfs(q, seen, stand, k, w, h);
        // unreachable roofed components
        int rooms = 0, roomCells = 0, whitelisted = 0, pockets = 0;
        boolean[] done = new boolean[k.length];
        for (int i0 = 0; i0 < k.length; i0++) {
            if (!stand[i0] || seen[i0] || done[i0]) continue;
            // component over unseen standable cells (same move rules)
            List<Integer> comp = new ArrayList<>(); boolean leaky = false;
            ArrayDeque<Integer> q2 = new ArrayDeque<>(); q2.add(i0); done[i0] = true;
            while (!q2.isEmpty()) {
                int cur = q2.poll(); comp.add(cur);
                for (int nb : neighbours(cur, stand, k, w, h)) { if (seen[nb]) leaky = true; else if (!done[nb]) { done[nb] = true; q2.add(nb); } }
            }
            if (comp.size() < 6 || leaky) continue;
            int glass = 0; for (int cur : comp) { int z = cur / (w * h), rem = cur % (w * h), y = rem / w, x = rem % w; for (int[] d : DIRS) for (int dy = 0; dy <= 1; dy++) { int nx = x + d[0], nz = z + d[1]; if (nx < 0 || nz < 0 || nx >= w || nz >= w) continue; BlockState g = st[idx(w, h, nx, y + dy, nz)]; if (g != null && (g.getBlock() instanceof IronBarsBlock || g.getBlock() instanceof StainedGlassBlock || g.is(Blocks.GLASS))) glass++; } }
            final int glassF = glass;
            long sx = 0, sy = 0, sz = 0; int minx = 1 << 30, maxx = -1, minz = 1 << 30, maxz = -1;
            boolean locked = false; int open = 0;
            for (int cur : comp) {
                int z = cur / (w * h), rem = cur % (w * h), y = rem / w, x = rem % w;
                sx += x; sy += y; sz += z; minx = Math.min(minx, x); maxx = Math.max(maxx, x); minz = Math.min(minz, z); maxz = Math.max(maxz, z);
                if (top[x + z * w] <= y + 1) open++;
            }
            if (open * 2 > comp.size()) continue;
            // whitelist: vault door/frame, or special locked blocks within 4 of component
            outer:
            for (int cur : comp) {
                int z = cur / (w * h), rem = cur % (w * h), y = rem / w, x = rem % w;
                for (int dx = -4; dx <= 4; dx++) for (int dy = -1; dy <= 3; dy++) for (int dz = -4; dz <= 4; dz++) {
                    int nx = x + dx, ny = y + dy, nz = z + dz;
                    if (nx < 0 || nz < 0 || ny < 0 || nx >= w || nz >= w || ny >= h) continue;
                    BlockState s = st[idx(w, h, nx, ny, nz)];
                    if (s != null) { String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
                        if (id.startsWith("vault_") || id.contains("keypad") || id.contains("secret") || id.contains("hidden") || id.contains("vip") || id.contains("cashier")) { locked = true; break outer; } }
                }
            }
            if (locked) { whitelisted++; continue; }
            if (comp.size() < 20) { pockets++; out.add("POCKET cells=" + comp.size() + " glassAdj=" + glassF + " centre=" + (x0 + sx / comp.size()) + " " + (y0 + sy / comp.size()) + " " + (z0 + sz / comp.size())); continue; }
            rooms++; roomCells += comp.size();
            int n = comp.size();
            { int ly = 1 << 30; for (int cur : comp) ly = Math.min(ly, (cur % (w * h)) / w);
              Set<Integer> cs = new HashSet<>(comp);
              StringBuilder sl = new StringBuilder("  slice y=" + (y0 + ly) + " x" + (x0 + minx - 2) + ".. z" + (z0 + minz - 2) + "..\n");
              for (int zz = Math.max(0, minz - 2); zz <= Math.min(w - 1, maxz + 2); zz++) { sl.append("  ");
                for (int xx = Math.max(0, minx - 2); xx <= Math.min(w - 1, maxx + 2); xx++) {
                    int ii = idx(w, h, xx, ly, zz); BlockState bs = st[ii]; char ch;
                    if (cs.contains(ii)) ch = '+'; else if (k[ii] == WOOD_DOOR) ch = 'D'; else if (k[ii] == IRON_DOOR) ch = 'I'; else if (k[ii] == SOLID) ch = (bs != null && (bs.getBlock() instanceof IronBarsBlock || bs.getBlock() instanceof StainedGlassBlock || bs.is(Blocks.GLASS))) ? 'g' : '#'; else ch = '.';
                    sl.append(ch); }
                sl.append('\n'); }
              slices.add(sl.toString()); }
            out.add("UNREACHABLE_ROOM glassAdj=" + glassF + " cells=" + n + " centre=" + (x0 + sx / n) + " " + (y0 + sy / n) + " " + (z0 + sz / n) + " box x" + (x0 + minx) + ".." + (x0 + maxx) + " z" + (z0 + minz) + ".." + (z0 + maxz));
        }
        String summary = "dooraudit r=" + r + " doors=" + doors + " missingHalf=" + missing + " noFloor=" + noFloor + " blockedSide=" + blocked + " drop=" + drop
                + " ironNoTrigger=" + iron + " unreachableRooms=" + rooms + " pockets(<20 cells)=" + pockets + " (cells " + roomCells + ", whitelisted locked " + whitelisted + ")";
        try {
            java.nio.file.Files.writeString(net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("dooraudit_" + c0.getX() + "_" + c0.getZ() + ".txt"), summary + "\n" + String.join("\n", out) + "\n" + String.join("\n", slices) + "\n");
        } catch (java.io.IOException ignored) {}
        net.indcomplex.IndComplex.LOG.info("[dooraudit] {}", summary);
        { int n80 = 0; for (String ol : out) { if (ol.startsWith("DOOR ")) continue; if (n80++ >= 80) break; net.indcomplex.IndComplex.LOG.info("[dooraudit] {}", ol); } }
        src.sendSuccess(() -> Component.literal(summary), false);
        return 1;
    }

    static final List<Object[]> DOORS = new ArrayList<>();
    private static Direction f0(BlockState s) { return s.getValue(DoorBlock.FACING); }
    /** /indc doorview X Z [filter]: stand 3 blocks in front of the door (from the last audit) nearest to column X,Z, looking at it. */
    public static int view(CommandSourceStack src, int tx, int tz, String filter) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Object[] best = null; double bd = 1e18;
        for (Object[] d : DOORS) {
            if (filter != null && !((String) d[4]).contains(filter)) continue;
            double dd = Math.pow((int) d[0] - tx, 2) + Math.pow((int) d[2] - tz, 2);
            if (dd < bd) { bd = dd; best = d; }
        }
        if (best == null) { src.sendFailure(Component.literal("no door in last audit")); return 0; }
        ServerLevel lv = src.getLevel();
        int dx = (int) best[0], dy = (int) best[1], dz = (int) best[2]; Direction f = (Direction) best[3];
        Direction pick = f; int bestFree = -1;
        for (Direction d : new Direction[]{f, f.getOpposite()}) {
            int free = 0;
            for (int k = 1; k <= 4; k++) { BlockPos p = new BlockPos(dx + d.getStepX() * k, dy, dz + d.getStepZ() * k); if (lv.getBlockState(p).getCollisionShape(lv, p).isEmpty() && lv.getBlockState(p.above()).getCollisionShape(lv, p.above()).isEmpty()) free++; else break; }
            if (free > bestFree) { bestFree = free; pick = d; }
        }
        double cx = dx + 0.5 + pick.getStepX() * 3.0, cz = dz + 0.5 + pick.getStepZ() * 3.0;
        float yaw = (float) Math.toDegrees(Math.atan2(-(dx + 0.5 - cx), dz + 0.5 - cz));
        net.minecraft.server.level.ServerPlayer pl = src.getPlayerOrException();
        pl.teleportTo(lv, cx, dy, cz, yaw, 6f);
        final String msg = "doorview " + dx + " " + dy + " " + dz + " " + best[4] + " facing " + f + " free " + bestFree; src.sendSuccess(() -> Component.literal(msg), false);
        net.indcomplex.IndComplex.LOG.info("[dooraudit] doorview {} {} {} {} free={}", dx, dy, dz, best[4], bestFree);
        return 1;
    }

    private static boolean isFree(byte kk) { return kk == AIRY || kk == WOOD_DOOR || kk == GATE; }
    private static int idx(int w, int h, int x, int y, int z) { return x + w * (y + h * z); }

    private static boolean hasTrigger(BlockState[] st, int w, int h, int x, int y, int z) {
        for (int dx = -2; dx <= 2; dx++) for (int dy = -1; dy <= 2; dy++) for (int dz = -2; dz <= 2; dz++) {
            int nx = x + dx, ny = y + dy, nz = z + dz;
            if (nx < 0 || nz < 0 || ny < 0 || nx >= w || nz >= w || ny >= h) continue;
            BlockState s = st[idx(w, h, nx, ny, nz)];
            if (s != null && (s.getBlock() instanceof ButtonBlock || s.getBlock() instanceof PressurePlateBlock || s.getBlock() instanceof LeverBlock)) return true;
        }
        return false;
    }

    private static boolean[] LAD;
    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static List<Integer> neighbours(int cur, boolean[] stand, byte[] k, int w, int h) {
        List<Integer> res = new ArrayList<>(6);
        int z = cur / (w * h), rem = cur % (w * h), y = rem / w, x = rem % w;
        if (LAD[cur]) for (int dy = -1; dy <= 1; dy += 2) { int ny = y + dy; if (ny >= 1 && ny + 1 < h) { int ni = idx(w, h, x, ny, z); if (stand[ni] && LAD[ni]) res.add(ni); } }
        for (int[] d : DIRS) {
            int nx = x + d[0], nz = z + d[1];
            if (nx < 0 || nz < 0 || nx >= w || nz >= w) continue;
            for (int dy = 1; dy >= -8; dy--) {
                int ny = y + dy;
                if (ny < 1 || ny + 1 >= h) continue;
                int ni = idx(w, h, nx, ny, nz);
                if (!stand[ni]) continue;
                if (dy == 1 && !isFree(k[idx(w, h, x, y + 2, z)])) continue;
                if (dy < 0 && !(isFree(k[idx(w, h, nx, y, nz)]) && isFree(k[idx(w, h, nx, y + 1, nz)]))) continue;
                res.add(ni);
                break;
            }
        }
        // symmetric: lower neighbour cell may reach us by a drop; handled by BFS from both sides being included via 'done' sets of comps
        return res;
    }
    private static void bfs(ArrayDeque<Integer> q, boolean[] seen, boolean[] stand, byte[] k, int w, int h) {
        while (!q.isEmpty()) {
            int cur = q.poll();
            for (int nb : neighbours(cur, stand, k, w, h)) if (!seen[nb]) { seen[nb] = true; q.add(nb); }
        }
    }
}
