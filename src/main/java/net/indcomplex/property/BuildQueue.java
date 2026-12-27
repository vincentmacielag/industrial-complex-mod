/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.property;

import net.indcomplex.core.Hooks;
import net.indcomplex.IndComplex;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.state.properties.WallSide;

import java.util.*;

/** Server-side builder: lays out the Industrial Park chunk by chunk and applies building blueprints a few thousand blocks per tick. */
public final class BuildQueue {
    private BuildQueue() {}

    interface Task { /** @return true when finished */ boolean run(ServerLevel level, int[] budget); }

    private static final ArrayDeque<Task> TASKS = new ArrayDeque<>();
    public static boolean turbo;
    private static boolean groundQueued, extrasQueued;
    private static final Set<Integer> BUILD_QUEUED = new HashSet<>(), CLEAR_QUEUED = new HashSet<>();
    private static final int F = 2 | 16;   // update clients, skip neighbour shape updates

    public static boolean busy() { return !TASKS.isEmpty(); }
    public static int queued() { return TASKS.size(); }
    public static void reset() { TASKS.clear(); groundQueued = false; extrasQueued = false; BUILD_QUEUED.clear(); CLEAR_QUEUED.clear(); turbo = false; }

    // ---------------------------------------------------------------- tick
    public static void tick(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        if (ow == null) return;
        PropertyData d = PropertyData.get(ow);
        if (d.parkState == PropertyData.STATE_NONE && TASKS.isEmpty()) { if ((ow.getGameTime() % 20) == 7 && !d.exts.isEmpty()) PropertyExt.tick(ow, d); return; }
        if (d.parkState == PropertyData.STATE_GROUND && !groundQueued) { groundQueued = true; TASKS.addFirst(new GroundTask(d)); }
        if (d.parkState == PropertyData.STATE_DONE) {
            if (!d.extrasPlaced && !extrasQueued) queueExtras(ow, d);
            if (d.extrasPlaced && (ow.getGameTime() % 40) == 13) { ParkSwap.arm(ow, d); ParkSwap.ownedDoors(ow, d); ParkSwap.moveLamps(ow, d); }
            if (d.extrasPlaced) lotWork(ow, d);
        }
        // owned park lots: the wall signs follow who owns them (a company rename or move made while unloaded) (loaded chunks only, written only on a change)
        if (ow.getGameTime() % 100 == 13) for (Claim c : d.lots.values()) if (c.owner != null && !c.signs.isEmpty()) refreshSigns(ow, c);
        int[] budget = {turbo ? 60000 : 4500};
        int guard = 0;
        while (!TASKS.isEmpty() && budget[0] > 0 && guard++ < 50) {
            Task t = TASKS.peekFirst();
            boolean done;
            try { done = t.run(ow, budget); }
            catch (Exception e) { IndComplex.LOG.error("property build task failed", e); done = true; }
            if (done) TASKS.pollFirst();
        }
        if (TASKS.isEmpty()) turbo = false;
        if ((ow.getGameTime() & 63) == 0) d.drift(ow.getGameTime(), ow.random);
        if ((ow.getGameTime() % 20) == 7 && !d.exts.isEmpty()) PropertyExt.tick(ow, d);
    }

    static void lotWork(ServerLevel ow, PropertyData d) {
        for (Claim c : d.lots.values()) {
            boolean clear = c.clearing || c.owner == null && c.built;
            if (!clear && (c.owner == null || c.built)) continue;
            if (clear && !c.clearing) { c.clearing = true; d.setDirty(); }   // now: bought before its chunks are there it must still be cleared first
            if ((clear ? CLEAR_QUEUED : BUILD_QUEUED).contains(c.id) || !loaded(ow, c.x0 - 1, c.z0 - 1, c.x1 + 1, c.z1 + 1)) continue;
            if (clear) { CLEAR_QUEUED.add(c.id); clear(d, c); }
            else { BUILD_QUEUED.add(c.id); queueBuild(ow, d, c); }
        }
    }

    // ---------------------------------------------------------------- park setup
    /** Pick the park origin and ground level the first time anyone needs the park. */
    public static void ensurePark(ServerLevel ow) {
        PropertyData d = PropertyData.get(ow);
        if (d.parkState != PropertyData.STATE_NONE) return;
        BlockPos c = Hooks.townCenter.get(ow);
        d.ox = c.getX() + 89; d.oz = c.getZ() - 40;
        int[] hs = new int[9]; int k = 0;
        for (int dx = 0; dx < 3; dx++) for (int dz = 0; dz < 3; dz++)
            { int sx = d.ox + 40 + dx * 100, sz = d.oz + 20 + dz * 40; ow.getChunk(sx >> 4, sz >> 4); hs[k++] = ow.getHeight(Heightmap.Types.WORLD_SURFACE, sx, sz) - 1; }
        Arrays.sort(hs);
        int sea = ow.getChunkSource().getGenerator().getSeaLevel();
        d.groundY = net.indcomplex.world.SpawnRoads.active(ow) ? c.getY() : Math.max(hs[4], sea);   // same level as the town it joins
        d.initLots();
        int cx0 = (d.ox + ParkLayout.X_MIN) >> 4, cx1 = (d.ox + ParkLayout.X_MAX) >> 4, cz0 = (d.oz + ParkLayout.Z_MIN) >> 4, cz1 = (d.oz + ParkLayout.Z_MAX) >> 4;
        d.pendingChunks.clear();
        d.groundStep = 0;
        for (int x = cx0 - 3; x <= cx1 + 3; x++) for (int z = cz0 - 3; z <= cz1 + 3; z++) d.pendingChunks.add(ChunkPos.asLong(x, z));
        d.parkState = PropertyData.STATE_GROUND;
        d.setDirty();
        IndComplex.LOG.info("Industrial Park: origin ({}, {}, {}), {} chunks", d.ox, d.groundY, d.oz, d.pendingChunks.size());
    }

    private static void queueExtras(ServerLevel ow, PropertyData d) {
        extrasQueued = true;
        d.initLots();
        BlockPos gateMin = new BlockPos(d.ox - 28, d.groundY, d.oz - 6);
        TASKS.add(new BlueprintTask(Buildings.gate(gateMin), null));
        BlockPos offMin = new BlockPos(d.ox + ParkLayout.OFF_X0, d.groundY, d.oz + ParkLayout.OFF_Z0);
        TASKS.add(new BlueprintTask(Buildings.office(offMin, Property.REALTY_DESK.get()), null));
        for (Claim c : d.lots.values()) {
            final Claim claim = c;
            TASKS.add((lv, b) -> {
                if (claim.owner != null) return true;
                if (!loaded(lv, claim.x0, claim.z0, claim.x1, claim.z1)) { b[0] = 0; return false; }
                placeForSale(lv, d, claim);
                return true;
            });
        }
        TASKS.add((lv, b) -> { d.extrasPlaced = true; d.setDirty(); ParkSwap.drawnNew(lv); return true; });
    }

    /** Dev: draw a building at pos (its min corner), front south as on the north row (office too), gate front west. */
    public static boolean preview(ServerLevel lv, String what, BlockPos pos) {
        Tier t = Tier.byId(what);
        Blueprint bp = t != null ? Buildings.build(t, pos, Direction.SOUTH) : what.equals("office") ? Buildings.office(pos, Property.REALTY_DESK.get())
                : what.equals("gate") ? Buildings.gate(pos) : null;
        if (bp == null) return false;
        TASKS.add(new BlueprintTask(bp, () -> {   // a sample name on the owner's signs
            List<BlockPos> cells = bp.signs.stream().filter(s -> s[4] == 0).map(s -> new BlockPos((int) s[0], (int) s[1], (int) s[2])).toList();
            if (t != null && NameBoard.is(cells)) NameBoard.write(lv, cells, Direction.SOUTH, t.label, "preview");
            for (long[] sg : bp.signs) {
                BlockPos sp = new BlockPos((int) sg[0], (int) sg[1], (int) sg[2]);
                if (sg[4] == 0) writeSign(lv, sp, new String[]{"", t == null ? "REALTY" : t.label, "", ""});
                else if (fixedLines((int) sg[4]) != null) writeSign(lv, sp, fixedLines((int) sg[4]));
            }
        }));
        turbo = true;
        return true;
    }

    // ---------------------------------------------------------------- lot actions
    public static void requestBuild(ServerLevel ow, PropertyData d, Claim lot) {
        // not loaded, or the last owner's building still comes down: lotWork starts it
        if (!lot.clearing && loaded(ow, lot.x0, lot.z0, lot.x1, lot.z1) && BUILD_QUEUED.add(lot.id)) queueBuild(ow, d, lot);
    }
    public static void queueBuild(ServerLevel ow, PropertyData d, Claim lot) {
        ParkLayout.LotSpec spec = ParkLayout.lot(lot.id);
        BlockPos fp = new BlockPos(d.ox + spec.bx0, d.groundY, d.oz + spec.bz0);
        Blueprint bp = Buildings.build(spec.tier, fp, spec.front);
        removeForSale(ow, d, lot);
        TASKS.add(new BlueprintTask(bp, () -> {
            lot.signs.clear();
            for (long[] s : bp.signs) if (s[4] == 0) lot.signs.add(BlockPos.asLong((int) s[0], (int) s[1], (int) s[2]));
            lot.built = true;
            refreshSigns(ow, lot);
            d.setDirty();
        }, lot.owner));
    }

    /** Wipe a sold-back lot (everything above ground), restore the yard and put the FOR SALE board back. */
    public static void queueClear(ServerLevel ow, PropertyData d, Claim lot) {
        BUILD_QUEUED.remove(lot.id);
        lot.clearing = true;   // saved; lotWork does it
        d.setDirty();
    }
    private static void clear(PropertyData d, Claim lot) {
        ParkLayout.LotSpec spec = ParkLayout.lot(lot.id);
        int gy = d.groundY;
        TASKS.add(new Task() {
            int x = lot.x0 - 1, z = lot.z0 - 1;
            public boolean run(ServerLevel lv, int[] b) {
                if (!loaded(lv, lot.x0 - 1, lot.z0 - 1, lot.x1 + 1, lot.z1 + 1)) { b[0] = 0; return false; }
                while (x <= lot.x1 + 1 && b[0] > 0) {
                    for (int zz = lot.z0 - 1; zz <= lot.z1 + 1; zz++) {
                        BlockPos g = new BlockPos(x, gy, zz);
                        boolean rim = ParkLayout.onPlotRim(spec, x - d.ox, zz - d.oz);
                        if (x >= lot.x0 && x <= lot.x1 && zz >= lot.z0 && zz <= lot.z1) {
                            lv.setBlock(g, ParkGround.surface(x - d.ox, zz - d.oz), F);
                            lv.setBlock(g.below(), Blocks.DIRT.defaultBlockState(), F);
                            for (int y = gy + 1; y <= gy + 40; y++) { BlockPos p = new BlockPos(x, y, zz); if (!lv.getBlockState(p).isAir()) lv.setBlock(p, Blocks.AIR.defaultBlockState(), F); b[0]--; }
                            ParkGround.decor(lv, d, x - d.ox, zz - d.oz, gy);
                        }
                    }
                    x++;
                }
                if (x > lot.x1 + 1) { lot.built = false; lot.clearing = false; CLEAR_QUEUED.remove(lot.id); NameBoard.clear(lv, lot.signs.stream().map(BlockPos::of).toList(), "lot" + lot.id); lot.signs.clear(); if (lot.owner == null) placeForSale(lv, d, lot); d.setDirty(); return true; }
                return false;
            }
        });
    }

    /** World position of a lot's FOR SALE board and the direction it faces. */
    public static BlockPos forSalePos(PropertyData d, ParkLayout.LotSpec spec) {
        Claim lot = d.lots.get(spec.id);
        if (lot != null && lot.signPlaced) return BlockPos.of(lot.signPos);   // its planned spot was taken: the board stands beside it
        int rz = spec.front == Direction.NORTH ? spec.pz0 + 1 : spec.pz1 - 1;
        return new BlockPos(d.ox + spec.px0 + 4, d.groundY + 1, d.oz + rz);
    }
    public static void placeForSale(ServerLevel lv, PropertyData d, Claim lot) {
        ParkLayout.LotSpec spec = ParkLayout.lot(lot.id);
        lot.signPlaced = false;
        BlockPos p = forSalePos(d, spec);
        BlockState s = Property.FOR_SALE_SIGN.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, spec.front);
        if (!PropertyExt.freeForBoard(lv, p)) {   // something of a player's stands there: leave it, the board goes to a free spot nearby
            boolean[] loaded = {false};
            BlockPos q = BoardSpot.find(lv, d, lot, p, spec.front, loaded);
            if (q == null) {
                net.indcomplex.IndComplex.LOG.info("property: no board for lot {}: {} is taken by {}", lot.id, p.toShortString(), lv.getBlockState(p).getBlock().getName().getString());
                return;
            }
            if (BoardSpot.wild(lv.getBlockState(q.above()))) lv.removeBlock(q.above(), false);
            p = q; lot.signPos = q.asLong(); lot.signPlaced = true; d.setDirty();
        }
        lv.setBlock(p, s, 3);
        if (lv.getBlockEntity(p) instanceof ForSaleSignBE be) be.setLines(forSaleLines(d, lot));
    }
    public static String[] forSaleLines(PropertyData d, Claim lot) {
        ParkLayout.LotSpec spec = ParkLayout.lot(lot.id);
        return new String[]{"LOT " + lot.id, spec.tier.label, spec.tier.w + "x" + spec.tier.d + " building", String.format("$%,d", d.priceOf(lot))};
    }
    public static void removeForSale(ServerLevel lv, PropertyData d, Claim lot) {
        BlockPos p = forSalePos(d, ParkLayout.lot(lot.id));
        if (lv.getBlockState(p).is(Property.FOR_SALE_SIGN.get())) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        lot.signPlaced = false;
    }
    public static void refreshForSaleSigns(ServerLevel lv, PropertyData d) {
        for (Claim c : d.lots.values()) {
            if (c.owner != null) continue;
            BlockPos p = forSalePos(d, ParkLayout.lot(c.id));
            if (net.indcomplex.core.ChunkGate.has(lv, p) && lv.getBlockEntity(p) instanceof ForSaleSignBE be) be.setLines(forSaleLines(d, c));
        }
    }

    // ---------------------------------------------------------------- signs
    public static void refreshSigns(ServerLevel lv, Claim c) {
        ParkLayout.LotSpec spec = c.kind == Claim.Kind.LOT ? ParkLayout.lot(c.id) : null;
        List<BlockPos> cells = c.signs.stream().map(BlockPos::of).toList();
        if (spec != null && NameBoard.is(cells)) {   // one board: the name alone, sized to fill it
            if (net.indcomplex.core.ChunkGate.has(lv, cells.get(0))) NameBoard.write(lv, cells, spec.front, boardName(c), "lot" + c.id);
            return;
        }
        for (long l : c.signs) {
            BlockPos p = BlockPos.of(l);
            if (!net.indcomplex.core.ChunkGate.has(lv, p)) continue;
            writeSign(lv, p, nameLines(c, spec));
        }
    }
    static String boardName(Claim c) {
        boolean own = c.business == null || c.business.isBlank();
        return own ? c.ownerLabel() : c.business;   // the company while it owns this, else the player
    }
    public static String[] nameLines(Claim c, ParkLayout.LotSpec spec) {
        boolean own = c.business == null || c.business.isBlank();
        String biz = !own ? c.business : c.ownerLabel();
        String l1 = biz, l2 = "";
        if (biz.length() > 15) {   // break after a space or hyphen; only a single word longer than a line is cut, and then with a hyphen
            int cut = Math.max(biz.lastIndexOf(' ', 15), biz.lastIndexOf('-', 14) + 1);
            if (cut < 3) { l1 = biz.substring(0, 14) + "-"; l2 = biz.substring(14); }
            else { l1 = biz.substring(0, cut).trim(); l2 = biz.substring(cut).trim(); }
            l2 = fit(l2);
        }
        String l3 = spec == null ? "" : spec.tier.label + " #" + c.id;
        String l4 = own ? "" : fit(c.ownerLabel());   // the player's or company's name is on top already
        return new String[]{l1, l2, l3, l4};
    }
    private static String fit(String s) { return s.length() > 15 ? s.substring(0, 13).trim() + "..." : s; }
    public static void writeSign(ServerLevel lv, BlockPos p, String[] lines) {
        BlockEntity be = lv.getBlockEntity(p);
        if (!(be instanceof SignBlockEntity sb)) return;
        boolean same = sb.isWaxed();
        for (int i = 0; i < 4 && same; i++) same = sb.getFrontText().getMessage(i, false).getString().equals(i < lines.length ? lines[i] : "");
        if (same) return;
        SignText t = new SignText().setHasGlowingText(true).setColor(DyeColor.WHITE);
        for (int i = 0; i < 4; i++) t = t.setMessage(i, Component.literal(i < lines.length ? lines[i] : ""));
        sb.setText(t, true);
        sb.setWaxed(true);
        sb.setChanged();
        BlockState st = lv.getBlockState(p);
        lv.sendBlockUpdated(p, st, st, 3);
    }
    static String[] fixedLines(int kind) {
        return switch (kind) {
            case 10 -> new String[]{"WELCOME TO", "THE", "", ""};
            case 11 -> new String[]{"INDUSTRIAL", "PARK", "", ""};
            case 12 -> new String[]{"Cornerstone", "Commercial", "Realty", ""};
                        case 2 -> new String[]{"CORNERSTONE", "REALTY", "Lots for sale", "Come on in"};
            default -> null;
        };
    }

    // ---------------------------------------------------------------- tasks
    /** Work on the first waiting chunk until the deadline. True = that chunk is finished and left the queue; false = not yet
     *  (still being generated, or out of time). The chunk and step are saved, so a restart goes on where it stopped. */
    static boolean groundSlice(ServerLevel lv, PropertyData d, long deadline) {
        boolean head = false;
        int i = 0;
        for (long c : d.pendingChunks) {   // ask for the next few early: the worker threads generate them, never the server thread
            int x = ChunkPos.getX(c) * 16, z = ChunkPos.getZ(c) * 16;
            boolean ok = net.indcomplex.core.ChunkGate.ready(lv, x - 16, z - 16, x + 31, z + 31);
            if (i == 0) head = ok;
            if (++i == 4) break;
        }
        if (!head) return false;
        long cp = d.pendingChunks.peekFirst();
        try { d.groundStep = ParkGround.buildChunk(lv, d, ChunkPos.getX(cp), ChunkPos.getZ(cp), d.groundStep, deadline); }
        catch (Exception e) {   // one bad chunk is skipped: left at the head it would stop the park for good and no lot could ever be bought
            IndComplex.LOG.error("park ground: chunk {} {} skipped", ChunkPos.getX(cp), ChunkPos.getZ(cp), e);
            d.groundStep = -1;
        }
        d.setDirty();
        if (d.groundStep >= 0) return false;
        d.groundStep = 0;
        d.pendingChunks.pollFirst();
        return true;
    }

    /** True once the chunks under this box and 16 blocks round it are there; asks for them without waiting. */
    private static boolean loaded(ServerLevel lv, int x0, int z0, int x1, int z1) { return net.indcomplex.core.ChunkGate.ready(lv, x0 - 16, z0 - 16, x1 + 16, z1 + 16); }

    /** Builds the park ground chunk by chunk (persisted queue, a small time slice per tick). */
    static final class GroundTask implements Task {
        final PropertyData d;
        private long sliceTick = -1, sliceEnd, worst;
        GroundTask(PropertyData d) { this.d = d; }
        public boolean run(ServerLevel lv, int[] budget) {
            int n = turbo ? 8 : 1;
            while (n-- > 0 && !d.pendingChunks.isEmpty()) {
                if (lv.getGameTime() != sliceTick) { sliceTick = lv.getGameTime(); sliceEnd = System.nanoTime() + (turbo ? 40 : 8) * 1_000_000L; }
                long t0 = System.nanoTime();
                boolean finished = t0 <= sliceEnd && groundSlice(lv, d, sliceEnd);
                worst = Math.max(worst, System.nanoTime() - t0);
                if (!finished) { budget[0] = 0; break; }
                budget[0] -= 2500;
            }
            if (d.pendingChunks.isEmpty()) { d.parkState = PropertyData.STATE_DONE; d.setDirty(); groundQueued = false; IndComplex.LOG.info("Industrial Park: ground laid, worst tick slice {} ms", worst / 1_000_000); return true; }
            return false;
        }
    }

    /** Applies a blueprint: solid blocks first, then support-dependent / connecting blocks, then sign text. */
    static final class BlueprintTask implements Task {
        final Blueprint bp; final Runnable done; final UUID owner;
        int i = 0, phase = 0, li = 0;
        final List<Integer> late = new ArrayList<>();
        BlueprintTask(Blueprint bp, Runnable done) { this(bp, done, null); }
        BlueprintTask(Blueprint bp, Runnable done, UUID owner) { this.bp = bp; this.done = done; this.owner = owner; }
        private void ownContainer(ServerLevel lv, BlockPos pos, BlockState s) {
            if (owner != null && lv.dimension() == net.minecraft.world.level.Level.OVERWORLD
                    && lv.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.BaseContainerBlockEntity) {
                if (!(s.getBlock() instanceof net.indcomplex.storage.StorageBlock sb) || sb.partOf(s) == 0)
                    net.indcomplex.orders.Sites.put(lv, pos, owner);
            }
        }
        public boolean run(ServerLevel lv, int[] b) {
            if (!loaded(lv, bp.ox - bp.m, bp.oz - bp.m, bp.ox + bp.w - 1 + bp.m, bp.oz + bp.d - 1 + bp.m)) { b[0] = 0; return false; }
            if (phase == 0) {
                while (i < bp.total() && b[0] > 0) {
                    BlockState s = bp.stateAt(i);
                    if (s == null) {   // nothing drawn here: grass, ferns and flowers under the new building still go
                        BlockPos at = bp.posOfIndex(i);
                        if (lv.getBlockState(at).getBlock() instanceof net.minecraft.world.level.block.BushBlock) lv.setBlock(at, Blocks.AIR.defaultBlockState(), F);
                        i++; if ((i & 15) == 0) b[0]--; continue;
                    }
                    if (delicate(s)) { late.add(i); i++; continue; }
                    BlockPos pos = bp.posOfIndex(i);
                    lv.setBlock(pos, s, F);
                    ownContainer(lv, pos, s);
                    i++; b[0]--;
                }
                if (i < bp.total()) return false;
                phase = 1;
            }
            if (phase == 1) {
                while (li < late.size() && b[0] > 0) {
                    int idx = late.get(li++);
                    BlockPos pos = bp.posOfIndex(idx);
                    BlockState s = bp.stateAt(idx);
                    lv.setBlock(pos, s, 2);
                    ownContainer(lv, pos, s);
                    b[0] -= 2;
                }
                if (li < late.size()) return false;
                for (long[] s : bp.signs) {
                    String[] fixed = fixedLines((int) s[4]);
                    if (fixed != null) writeSign(lv, new BlockPos((int) s[0], (int) s[1], (int) s[2]), fixed);
                }
                if (done != null) done.run();
                return true;
            }
            return true;
        }
    }

    static boolean delicate(BlockState s) {
        Block b = s.getBlock();
        return b instanceof net.minecraft.world.level.block.IronBarsBlock || b instanceof net.minecraft.world.level.block.FenceBlock
                || b instanceof net.minecraft.world.level.block.WallBlock || b instanceof net.minecraft.world.level.block.WallSignBlock
                || b instanceof net.minecraft.world.level.block.LanternBlock || b instanceof net.minecraft.world.level.block.LadderBlock
                || b instanceof net.minecraft.world.level.block.BaseRailBlock || b instanceof net.minecraft.world.level.block.CampfireBlock
                || b instanceof net.indcomplex.power.LightBlock || Kit.hangs(s)
                || b instanceof net.minecraft.world.level.block.ChainBlock || b instanceof net.minecraft.world.level.block.CarpetBlock;
    }
}
