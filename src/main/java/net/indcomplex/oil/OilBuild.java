/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Ground;
import net.indcomplex.core.Hooks;
import net.indcomplex.heists.Lots;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.indcomplex.world.Canvas;
import net.indcomplex.world.Sites;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Builds gas stations and NPC oil fields: chunk-gated, one 16x16 column slice per tick (same deterministic design replayed per slice). */
public final class OilBuild {
    private OilBuild() {}

    static final class Job {
        ServerLevel lv; Plan d; int wx, wy, wz; Rotation rot; long seed; String name, key, nation;
        BoundingBox foot; List<BoundingBox> slices = new ArrayList<>(); int i; final Plan.Rec rec = new Plan.Rec(); long since; int ww, wd;
    }
    record Pending(ServerLevel lv, BlockPos centre, String nation, String kind, int radius, long since) {}

    static final ArrayDeque<Job> Q = new ArrayDeque<>();
    static final ArrayDeque<Pending> PENDING = new ArrayDeque<>();
    static final List<BoundingBox> claimed = new ArrayList<>();
    static final List<BlockPos> SIGNS = new ArrayList<>();

    public static int queued() { return Q.size(); }

    // ------------------------------------------------------------------ queue
    /** Claim the footprint now and queue the build. wx/wz = min corner of the rotated footprint. */
    public static Job queue(ServerLevel lv, Plan d, int wx, int wy, int wz, Direction front, String nation, String name, String key) {
        Rotation rot = Lots.rotFor(front);
        boolean sw = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90;
        Job j = new Job();
        j.lv = lv; j.d = d; j.rot = rot; j.nation = nation; j.name = name; j.key = key;
        j.ww = sw ? d.sz() : d.sx(); j.wd = sw ? d.sx() : d.sz();
        j.wx = wx; j.wy = wy; j.wz = wz;
        j.seed = (long) wx * 341873128712L + (long) wz * 132897987541L + d.id().hashCode();
        j.since = lv.getServer().getTickCount();
        j.foot = new BoundingBox(wx, wy - 10, wz, wx + j.ww - 1, wy + 60, wz + j.wd - 1);
        int GM = Ground.MARGIN;
        for (int cx = (wx - GM) >> 4; cx <= (wx + j.ww - 1 + GM) >> 4; cx++) for (int cz = (wz - GM) >> 4; cz <= (wz + j.wd - 1 + GM) >> 4; cz++)
            j.slices.add(new BoundingBox(Math.max(cx << 4, wx - GM), j.foot.minY(), Math.max(cz << 4, wz - GM), Math.min((cx << 4) + 15, wx + j.ww - 1 + GM), j.foot.maxY(), Math.min((cz << 4) + 15, wz + j.wd - 1 + GM)));
        Hooks.reservedAreas.add(j.foot); claimed.add(j.foot);
        OilData data = OilData.get(lv.getServer());
        data.keys.add(key);
        data.sites.add(new OilData.Site(d.kind(), nation == null ? "" : nation, name, wx + j.ww / 2, wy, wz + j.wd / 2, j.foot));
        data.setDirty();
        Q.add(j);
        IndComplex.LOG.info("oil: queued {} '{}' at {},{},{} facing {}", d.id(), name, wx, wy, wz, front);
        return j;
    }

    public static void tick(MinecraftServer server) {
        Job j = Q.peek();
        if (j == null) return;
        try {
            int GM = Ground.MARGIN;
            if (j.i == 0 && !ChunkGate.ready(j.lv, j.wx - GM - 2, j.wz - GM - 2, j.wx + j.ww + GM + 2, j.wz + j.wd + GM + 2)) {
                if (server.getTickCount() - j.since < 6000) return;   // wait for the chunk system; after 5 minutes build what is loaded
            }
            if (j.i < j.slices.size()) {
                BoundingBox clip = j.slices.get(j.i++);
                Canvas c = new Canvas(j.lv, clip, j.wx, j.wy, j.wz, j.d.sx(), j.d.sz(), j.rot, j.seed);
                if (c.isEmpty()) c.skirt();
                else {
                    j.d.paint().accept(c, j.rec);
                    c.finish();
                    Sites.spawnNpcs(j.lv, c);
                }
            } else {
                finish(j);
                Q.poll();
            }
        } catch (Exception ex) {
            IndComplex.LOG.error("oil: build of {} failed", j.name, ex);
            Q.poll();
        }
    }

    /** After every slice: multiblock machines (pumpjacks) and the live price signs. */
    static void finish(Job j) {
        Canvas f = new Canvas(j.lv, j.foot, j.wx, j.wy, j.wz, j.d.sx(), j.d.sz(), j.rot, j.seed);
        int pj = 0;
        for (Plan.Rec.Late l : new java.util.LinkedHashSet<>(j.rec.late)) {
            if (l.what().equals("pumpjack")) {
                placeMachine(j.lv, Oil.PUMPJACK.get(), f.pos(l.x(), l.y(), l.z()), f.dir(l.f()), MachineType.PUMPJACK, true);
                pj++;
            }
        }
        List<BlockPos> sp = new ArrayList<>();
        for (Plan.Rec.Sign s : new java.util.LinkedHashSet<>(j.rec.signs)) sp.add(f.pos(s.x(), s.y(), s.z()));
        SIGNS.addAll(sp);
        OilData d = OilData.get(j.lv.getServer());
        for (BlockPos p : sp) d.signs.add(p.immutable());
        d.setDirty();
        f.finish();
        refreshSigns(j.lv, sp);
        IndComplex.LOG.info("oil: finished {} '{}' ({} pumpjacks, {} price signs)", j.d.id(), j.name, pj, sp.size());
    }

    /** Place a controller block with its filler cells (what MultiblockItem does). */
    public static void placeMachine(ServerLevel lv, MultiblockControllerBlock block, BlockPos pos, Direction facing, MachineType t, boolean npc) {
        for (BlockPos p : net.indcomplex.machine.Multiblock.cells(pos, facing, t)) lv.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        BlockState st = block.defaultBlockState().setValue(MultiblockControllerBlock.FACING, facing);
        lv.setBlock(pos, st, 3);
        block.setPlacedBy(lv, pos, st, null, ItemStack.EMPTY);
        if (npc && lv.getBlockEntity(pos) instanceof PumpjackBlockEntity be) { be.npc = true; be.running = true; be.sync(); }
    }

    // ------------------------------------------------------------------ signs
    static void glow(Canvas c, int x, int y, int z) {
        BlockPos p = c.pos(x, y, z);
        if (c.inClip(x, y, z) && c.lv.getBlockEntity(p) instanceof SignBlockEntity sbe) {
            SignText t = sbe.getFrontText().setHasGlowingText(true).setColor(DyeColor.YELLOW);
            writeText(c.lv, sbe, t);
        }
    }
    static void writeText(net.minecraft.world.level.LevelAccessor lv, SignBlockEntity sbe, SignText t) {
        if (sbe.getLevel() != null) { sbe.setText(t, true); sbe.setChanged(); return; }
        var ops = ((net.minecraft.world.level.WorldGenLevel) lv).registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        SignText.DIRECT_CODEC.encodeStart(ops, t).result().ifPresent(n -> tag.put("front_text", n));
        sbe.loadCustomOnly(tag, ((net.minecraft.world.level.WorldGenLevel) lv).registryAccess());
    }

    /** Rewrite the price lines of each loaded price sign: the middle sign shows the live price per litre. */
    public static void refreshSigns(ServerLevel lv, List<BlockPos> list) {
        String price = FuelPrice.perLitreText(lv);
        for (BlockPos p : list) {
            if (!net.indcomplex.core.ChunkGate.has(lv, p) || !(lv.getBlockEntity(p) instanceof SignBlockEntity sbe)) continue;
            SignText t = sbe.getFrontText();
            t = t.setMessage(1, Component.literal(price)).setMessage(2, Component.literal("cr / L")).setHasGlowingText(true).setColor(DyeColor.YELLOW);
            sbe.setText(t, true); sbe.setChanged();
            lv.sendBlockUpdated(p, sbe.getBlockState(), sbe.getBlockState(), 3);
        }
    }

    static long lastSignRefresh;
    static String lastPrice = "";
    public static void signTick(MinecraftServer s) {
        long t = s.getTickCount();
        if (t - lastSignRefresh < 200) return;
        lastSignRefresh = t;
        ServerLevel lv = s.overworld();
        String now = FuelPrice.perLitreText(lv);
        if (now.equals(lastPrice)) return;
        lastPrice = now;
        List<BlockPos> all = OilData.get(s).signs;
        refreshSigns(lv, all);
    }

    // ------------------------------------------------------------------ settlements
    public static void onSettlement(ServerLevel lv, BlockPos centre, String nation, String kind, int radius) {
        if (lv.dimension() != Level.OVERWORLD || nation == null) return;
        PENDING.add(new Pending(lv, centre.immutable(), nation.toLowerCase(Locale.ROOT), kind, radius, lv.getServer().getTickCount()));
    }

    /** Process one pending settlement every few ticks (the Lots search is cheap, the chunk wait is what takes time). */
    public static void pendingTick(MinecraftServer server) {
        if (PENDING.isEmpty() || Q.size() >= 3 || server.getTickCount() % 10 != 0) return;
        Pending p = PENDING.poll();
        try { if (!place(p)) PENDING.add(p); }
        catch (Exception ex) { IndComplex.LOG.error("oil: placing for {} failed", p.nation(), ex); }
    }

    static boolean place(Pending p) {
        ServerLevel lv = p.lv();
        OilData d = OilData.get(lv.getServer());
        long now = lv.getServer().getTickCount();
        int cx = p.centre().getX(), cz = p.centre().getZ();
        boolean cap = p.kind().equals("capital");
        String skey = "station:" + cx + "," + cz;
        boolean ok = true;
        if (!d.keys.contains(skey)) {
            int R = (cap ? 110 : Math.max(52, p.radius() + 16)) + 24;
            boolean ready = ChunkGate.ready(lv, cx - R, cz - R, cx + R, cz + R);
            if (!ready && now - p.since() < 3600) return false;
            int sq = Math.max(Stations.SX, Stations.SZ);
            Lots.Lot lot = cap ? Lots.find(lv, p.centre(), sq, sq, 28, 110, claimed, 3, false) : Lots.find(lv, p.centre(), sq, sq, 12, Math.max(30, p.radius()), claimed, 3, false);
            if (lot == null) lot = Lots.find(lv, p.centre(), sq, sq, 10, Math.max(60, p.radius() + 30), claimed, 8, false);
            if (lot == null) lot = Lots.find(lv, p.centre(), sq, sq, 8, Math.max(100, p.radius() + 60), claimed, 14, false);
            if (lot == null) IndComplex.LOG.warn("oil: no gas station lot found near {} {}", p.nation(), p.kind());
            else {
                boolean sw = Lots.rotFor(lot.front()) == Rotation.CLOCKWISE_90 || Lots.rotFor(lot.front()) == Rotation.COUNTERCLOCKWISE_90;
                int ww = sw ? Stations.SZ : Stations.SX, wd = sw ? Stations.SX : Stations.SZ;
                queue(lv, Stations.STATION, lot.wx() + (sq - ww) / 2, lot.baseY(), lot.wz() + (sq - wd) / 2, lot.front(), p.nation(), "Ridgeway Fuel (" + p.nation() + ")", skey);
                IndComplex.LOG.info("oil: gas station for {} {} placed at {},{}", p.nation(), p.kind(), lot.wx(), lot.wz());
            }
        }
        // NPC oil field near the nearest worthwhile deposit (capitals always, other settlements about half the time)
        String fkey = "field:" + cx + "," + cz;
        if (!d.keys.contains(fkey) && (cap || (cx * 31 + cz * 17 & 1) == 0)) {
            d.keys.add(fkey); d.setDirty();
            OilField.Deposit dep = OilField.nearest(lv, p.centre(), 420);
            if (dep != null && dep.peak() >= 0.4 && Math.hypot(dep.x() - cx, dep.z() - cz) > p.radius() + 30) {
                int R = 70;
                BlockPos dc = new BlockPos(dep.x(), 64, dep.z());
                if (!ChunkGate.ready(lv, dep.x() - R, dep.z() - R, dep.x() + R, dep.z() + R) && now - p.since() < 7200) { d.keys.remove(fkey); return false; }
                Lots.Lot lot = Lots.find(lv, dc, Fields.SX, Fields.SZ, 0, 70, claimed, 5, false);
                if (lot == null) lot = Lots.find(lv, dc, Fields.SX, Fields.SZ, 0, 120, claimed, 10, false);
                if (lot != null) {
                    boolean sw = Lots.rotFor(lot.front()) == Rotation.CLOCKWISE_90 || Lots.rotFor(lot.front()) == Rotation.COUNTERCLOCKWISE_90;
                    int sq = Math.max(Fields.SX, Fields.SZ);
                    int ww = sw ? Fields.SZ : Fields.SX, wd = sw ? Fields.SX : Fields.SZ;
                    queue(lv, Fields.FIELD, lot.wx() + (Fields.SX - ww) / 2, lot.baseY(), lot.wz() + (Fields.SZ - wd) / 2, lot.front(), p.nation(), "Pioneer Oil Field (" + p.nation() + ")", fkey);
                } else IndComplex.LOG.warn("oil: no oil field lot near deposit {},{}", dep.x(), dep.z());
            }
        }
        return ok;
    }

    public static void reclaim(MinecraftServer s) {
        OilData d = OilData.get(s);
        for (OilData.Site st : d.sites) if (!Hooks.reservedAreas.contains(st.box())) { Hooks.reservedAreas.add(st.box()); claimed.add(st.box()); }
    }
}
