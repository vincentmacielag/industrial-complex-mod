/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.security;

import net.indcomplex.IndComplex;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.heists.HeistData;
import net.indcomplex.property.PropertyData;
import net.indcomplex.world.B;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

public final class HeistUpgrade {
    private HeistUpgrade() {}
    public static final int EXTRAS = 1, TILLS = 2, EXIT = 4, TUNNEL = 8, VAULT = 16, ALL = 31;

    private static final class Job { BlockPos pos; Direction f; boolean branch; String key; long next; int mask = ALL; }
    private static final ArrayDeque<Job> QUEUE = new ArrayDeque<>();
    private static final Set<String> KNOWN = new HashSet<>();
    private static final Set<Long> SCANNED = new HashSet<>();

    public static void init() { NeoForge.EVENT_BUS.addListener(HeistUpgrade::tick);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { QUEUE.clear(); KNOWN.clear(); SCANNED.clear(); }); }

    // ------------------------------------------------------------------ discovery
    private static void tick(ServerTickEvent.Post e) {
        MinecraftServer srv = e.getServer();
        long t = srv.getTickCount();
        ServerLevel lv = srv.overworld();
        if (t % 200 == 37) { try { scan(srv, lv); } catch (Exception ex) { IndComplex.LOG.warn("heistup: scan failed", ex); } }
        if (t % 20 == 3 && !QUEUE.isEmpty()) {
            Job j = QUEUE.poll();
            if (t < j.next) { QUEUE.add(j); return; }
            HeistData hd = HeistData.get(srv);
            if (hd.keys.contains(j.key)) return;
            String r;
            try { r = apply(lv, j.pos, j.f, j.branch, j.mask); }
            catch (Exception ex) { IndComplex.LOG.warn("heistup: apply failed at " + j.pos.toShortString(), ex); r = "error"; }
            if (r == null) { j.next = t + 400; QUEUE.add(j); return; }   // chunks not loaded yet: try again later
            hd.keys.add(j.key); if (j.key.startsWith("up13:d:")) hd.keys.add("up12:d:" + j.key.substring(7)); hd.setDirty();
            IndComplex.LOG.info("heistup: {} -> {}", j.pos.toShortString(), r);
        }
    }

    private static void scan(MinecraftServer srv, ServerLevel lv) {
        HeistData hd = HeistData.get(srv);
        for (ServerPlayer p : lv.players()) {
            ChunkPos c = p.chunkPosition();
            for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) {
                int cx = c.x + dx, cz = c.z + dz;
                long k = ChunkPos.asLong(cx, cz);
                if (SCANNED.contains(k)) continue;
                LevelChunk ch = lv.getChunkSource().getChunkNow(cx, cz);
                if (ch == null) continue;
                SCANNED.add(k);
                scanChunk(lv, ch);
            }
        }
        for (HeistData.Site s : new ArrayList<>(hd.sites)) {
            if (!s.kind().equals("branch")) continue;
            String key = "up12:b:" + s.pos().asLong();
            if (hd.keys.contains(key) || KNOWN.contains(key)) continue;
            BoundingBox b = s.box();
            boolean ok = true;
            for (int x = b.minX() >> 4; x <= b.maxX() >> 4 && ok; x++) for (int z = b.minZ() >> 4; z <= b.maxZ() >> 4; z++) if (!ChunkGate.hasChunk(lv, x, z)) { ok = false; break; }
            if (!ok) continue;
            KNOWN.add(key);
            scanBranch(lv, s, key, hd);
        }
    }

    private static void scanBranch(ServerLevel lv, HeistData.Site s, String key, HeistData hd) {
        BoundingBox b = s.box();
        int y0 = b.minY() + 8, y1 = Math.min(b.maxY(), b.minY() + 20);
        for (int y = y0; y <= y1; y++) for (int x = b.minX(); x <= b.maxX(); x++) for (int z = b.minZ(); z <= b.maxZ(); z++) {
            BlockPos p = new BlockPos(x, y, z);
            BlockState st = lv.getBlockState(p);
            if (st.getBlock() instanceof SecuredCrateBlock) {
                Job j = new Job(); j.pos = p.immutable(); j.f = st.getValue(HorizontalDirectionalBlock.FACING); j.branch = true; j.key = key;
                QUEUE.add(j);
                return;
            }
        }
        hd.keys.add(key); hd.setDirty();   // no crate (not a standard branch): nothing to upgrade
    }

    private static void scanChunk(ServerLevel lv, LevelChunk ch) {
        for (BlockEntity be : new ArrayList<>(ch.getBlockEntities().values())) {
            if (!(be instanceof VaultDoorBlockEntity)) continue;
            BlockState s = be.getBlockState();
            if (s.getBlock() instanceof VaultDoorBlock) enqueueDoor(lv, be.getBlockPos(), s.getValue(HorizontalDirectionalBlock.FACING));
        }
    }

    /** Called by builders (Jobs.finish, CasinoVault.build, test bank) after the vault door exists. */
    public static void scanBox(ServerLevel lv, BoundingBox box) {
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
            LevelChunk ch = lv.getChunkSource().getChunkNow(x, z);
            if (ch != null) scanChunk(lv, ch);
        }
    }

    private static void enqueueDoor(ServerLevel lv, BlockPos p, Direction f) {
        String key = "up13:d:" + p.asLong();
        HeistData hd0 = HeistData.get(lv.getServer());
        if (hd0.keys.contains(key) || !KNOWN.add(key)) return;
        Job j = new Job(); j.pos = p.immutable(); j.f = f; j.key = key;
        if (hd0.keys.contains("up12:d:" + p.asLong())) j.mask = VAULT;
        QUEUE.add(j);
    }

    // ------------------------------------------------------------------ world access (never loads a chunk)
    private static final class Ctx {
        final ServerLevel lv; boolean miss;
        Ctx(ServerLevel l) { lv = l; }
        BlockState get(BlockPos p) {
            if (!ChunkGate.has(lv, p)) { miss = true; return Blocks.BARRIER.defaultBlockState(); }
            return lv.getBlockState(p);
        }
        void set(BlockPos p, BlockState s) { if (ChunkGate.has(lv, p)) lv.setBlock(p, s, 2 | 16); else miss = true; }
        int top(int x, int z) {   // y of the top solid block
            if (!ChunkGate.hasBlock(lv, x, z)) { miss = true; return Integer.MIN_VALUE / 2; }
            return lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
        }
        boolean free(BlockPos p) { BlockState s = get(p); return s.isAir() || (s.getCollisionShape(lv, p).isEmpty() && s.getFluidState().isEmpty()); }
        boolean stand(BlockPos p) { return free(p) && free(p.above()) && get(p.below()).isFaceSturdy(lv, p.below(), Direction.UP); }
        boolean wall(BlockPos p) {   // plain full block: not a vault fitting, not a block entity
            BlockState s = get(p); Block b = s.getBlock();
            return s.isSolidRender(lv, p) && !s.hasBlockEntity() && !ours(b);
        }
    }
    private static boolean ours(Block b) {
        return b instanceof VaultShelfBlock || b instanceof SecuredCrateBlock || b instanceof VaultDoorBlock || b instanceof VaultFrameBlock || b instanceof BankTillBlock
                || b instanceof CrackedVaultWallBlock || b instanceof SecurityCameraBlock || b instanceof AlarmSirenBlock;
    }
    private static boolean natural(BlockState s) {
        return !s.isAir() && s.getFluidState().isEmpty() && !s.hasBlockEntity()
                && (s.is(BlockTags.OVERWORLD_CARVER_REPLACEABLES) || s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.TERRACOTTA)
                || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE));
    }
    private static boolean topGround(BlockState s) { return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(Blocks.GRAVEL) || s.is(Blocks.STONE) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE) || s.is(BlockTags.TERRACOTTA); }

    private static BlockPos at(BlockPos d, Direction back, int j, Direction lat, int l) { return d.relative(back, j).relative(lat, l); }

    // ------------------------------------------------------------------ the pass
    /** Applies the parts in mask at a vault door (pos = door controller, f = lobby side) or a branch (pos = crate, f = crate facing).
     *  Returns a one-line report, or null when chunks it needs are not loaded (nothing was changed). */
    public static String apply(ServerLevel lv, BlockPos pos, Direction f, boolean branch, int mask) {
        Ctx c = new Ctx(lv);
        Direction back = f.getOpposite(), lat = f.getClockWise();
        BlockPos d = branch ? pos.relative(f) : pos;   // d: anchor cell in the vault, the same height as the door controller
        boolean casino = !branch && casinoNear(c, d);

        // ---- plan everything first (reads only) so a missing chunk changes nothing
        Plan plan = (mask & TUNNEL) != 0 ? planTunnel(c, d, f, back, lat) : null;
        Set<BlockPos> inside = (mask & (EXTRAS | VAULT)) != 0 && !branch ? flood(c, d, back, 1, 600, true) : null;
        BlockPos s0 = null;
        if ((mask & (TILLS | EXIT)) != 0) {
            for (int k = branch ? 3 : 1; k <= (branch ? 6 : 4) && s0 == null; k++) { BlockPos q = (branch ? pos : d).relative(f, k); if (c.stand(q)) s0 = q; }
        }
        LinkedHashSet<BlockPos> staff = s0 == null ? null : flood(c, s0, null, 0, 6000, false);
        List<BlockPos> tills = new ArrayList<>();
        if (staff != null && (mask & TILLS) != 0 && !casino) {
            for (BlockPos x : staff) {
                if (tills.size() >= 4) break;
                BlockPos n = x.relative(f);
                if (!c.stand(x) || !c.get(n).isSolidRender(lv, n) || !(c.get(n.above()).getBlock() instanceof SlabBlock)) continue;
                boolean near = false;
                for (BlockPos o : tills) if (o.distManhattan(x) < 4) near = true;
                if (!near) tills.add(x);
            }
        }
        BlockPos[] exit = (staff != null && (mask & EXIT) != 0) ? findExit(c, staff, d) : null;
        Annex ann = (mask & VAULT) != 0 && inside != null ? planAnnex(c, d, back, lat, inside, plan) : null;
        List<Object[]> extras = inside != null && (mask & EXTRAS) != 0 ? planExtras(c, inside, d, back, lat, plan, ann == null ? null : ann.ladder) : List.of();
        if (c.miss) return null;

        // ---- place
        StringBuilder rep = new StringBuilder();
        int sh = 0, cr = 0;
        for (Object[] e : extras) {
            BlockPos p = (BlockPos) e[0]; Direction face = (Direction) e[1];
            if (e[2] instanceof Loot.ShelfKind k) { c.set(p, SecBlocks.VAULT_SHELF.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, face).setValue(VaultShelfBlock.KIND, k)); sh++; }
            else { c.set(p, SecBlocks.SECURED_CRATE.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, face).setValue(SecuredCrateBlock.KIND, Loot.CrateKind.CASH)); cr++; }
        }
        if ((mask & EXTRAS) != 0) rep.append("extras ").append(sh).append(" shelves/").append(cr).append(" crates; ");
        for (BlockPos x : tills) c.set(x, SecBlocks.BANK_TILL.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, f));
        if ((mask & TILLS) != 0) for (BlockPos x : tills) rep.append("till@").append(x.toShortString()).append(" "); rep.append("tills ").append(tills.size()).append(casino ? " (casino: own tills); " : "; ");
        if (exit != null) {
            BlockPos w = exit[0]; Direction h = Direction.fromDelta(exit[1].getX(), 0, exit[1].getZ());
            c.set(w, Blocks.DARK_OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, h).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
            c.set(w.above(), Blocks.DARK_OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, h).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
            rep.append("exit door at ").append(w.toShortString()).append("; ");
        } else if ((mask & EXIT) != 0) rep.append("no exit wall found; ");
        if ((mask & VAULT) != 0 && !branch) {
            if (ann != null) {
                { double sx = 0, sz = 0; for (BlockPos q : ann.cols) { sx += q.getX(); sz += q.getZ(); } sx /= ann.cols.size(); sz /= ann.cols.size();
                  BlockPos bq = null; double bd = 1e18; for (BlockPos q : ann.cols) { double dd = (q.getX() - sx) * (q.getX() - sx) + (q.getZ() - sz) * (q.getZ() - sz); if (dd < bd && !ann.fit.stream().anyMatch(o -> o[0].equals(q)) && !ann.bars.contains(q) && !q.equals(ann.ladder)) { bd = dd; bq = q; } }
                  goAnnex = (bq == null ? ann.ladder : bq).atY(ann.ay).immutable(); goFace = back; } carveAnnex(c, ann, d, back, lat); rep.append("vault annex hatch ").append(ann.ladder.toShortString()).append(" +").append(ann.cols.size()).append(" cells (").append(inside.size()).append(" before), cage + ").append(ann.shelves).append(" shelves/").append(ann.crates).append(" crates; "); }
            else rep.append("no annex (").append(inside == null ? "no vault room" : why).append("); ");
        }
        if (plan != null) { goTunnel = plan.feet.get(plan.feet.size() / 2); goExit = new BlockPos(plan.shaft.getX(), plan.shaftTop + 1, plan.shaft.getZ()).relative(plan.shaftDir.getOpposite(), 2); goExitLook = plan.shaftDir; goWall = at(d, back, plan.K, lat, plan.l0).immutable(); goFace = back; carve(c, plan, d); rep.append("tunnel ").append(plan.length).append(" long, exit ").append(plan.shaft.toShortString()).append("; "); }
        else if ((mask & TUNNEL) != 0) rep.append("no tunnel route; ");
        return c.miss ? null : rep.toString();
    }

    private static boolean casinoNear(Ctx c, BlockPos d) {
        for (BlockPos p : BlockPos.betweenClosed(d.offset(-9, -1, -9), d.offset(9, 3, 9)))
            if (BuiltInRegistries.BLOCK.getKey(c.get(p).getBlock()).getPath().equals("plaque_rack")) return true;
        return false;
    }

    /** Horizontal flood of standable cells. start = d.relative(back) when back != null (the vault, never past the door plane). */
    private static LinkedHashSet<BlockPos> flood(Ctx c, BlockPos d, Direction back, int minDepth, int cap, boolean strict) {
        BlockPos start = back != null ? d.relative(back, minDepth) : d;
        LinkedHashSet<BlockPos> seen = new LinkedHashSet<>();
        if (!c.stand(start)) return strict ? null : seen;
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        q.add(start); seen.add(start);
        int radius = back != null ? 14 : 60;
        while (!q.isEmpty()) {
            BlockPos p = q.poll();
            for (Direction h : Direction.Plane.HORIZONTAL) {
                BlockPos n = p.relative(h);
                if (seen.contains(n) || Math.abs(n.getX() - d.getX()) > radius || Math.abs(n.getZ() - d.getZ()) > radius) continue;
                if (back != null) { int depth = (n.getX() - d.getX()) * back.getStepX() + (n.getZ() - d.getZ()) * back.getStepZ(); if (depth < minDepth) continue; }
                BlockState s = c.get(n);
                boolean door = s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER && back == null;
                if (!door && !c.stand(n)) continue;
                seen.add(n); q.add(n);
                if (seen.size() > cap) return strict ? null : seen;
            }
        }
        return seen;
    }

    private static BlockPos[] findExit(Ctx c, Set<BlockPos> staff, BlockPos d) {
        for (BlockPos x : staff) {
            if (c.get(x).getBlock() instanceof DoorBlock) continue;
            for (Direction h : Direction.Plane.HORIZONTAL) {
                BlockPos w = x.relative(h), o = w.relative(h);
                if (!c.wall(w) || !c.wall(w.above())) continue;
                if (!c.stand(o)) continue;
                if (!c.stand(o) || c.top(o.getX(), o.getZ()) > o.getY() + 1) continue;   // outside = open sky above
                return new BlockPos[]{w, new BlockPos(h.getStepX(), 0, h.getStepZ())};
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ vault extras
    private static List<Object[]> planExtras(Ctx c, Set<BlockPos> inside, BlockPos d, Direction back, Direction lat, Plan plan, BlockPos hatch) {
        List<Object[]> out = new ArrayList<>();
        Set<BlockPos> open = new LinkedHashSet<>(inside);
        Set<BlockPos> reserved = new HashSet<>();
        if (hatch != null) reserved.add(hatch);
        if (plan != null) for (int ln = plan.l0; ln <= plan.l0 + 1; ln++) for (int j = plan.K - 2; j < plan.K; j++) reserved.add(at(d, back, j, lat, ln));
        List<BlockPos> cand = new ArrayList<>(inside);
        Random rnd = new Random(d.asLong());
        Collections.shuffle(cand, rnd);
        Loot.ShelfKind[] kinds = {Loot.ShelfKind.JEWELS, Loot.ShelfKind.GOLD, Loot.ShelfKind.JEWELS, Loot.ShelfKind.CASH, Loot.ShelfKind.GOLD, Loot.ShelfKind.JEWELS};
        int shelves = 0, crates = 0;
        for (BlockPos p : cand) {
            if (shelves >= kinds.length && crates >= 3) break;
            int dk = (p.getX() - d.getX()) * back.getStepX() + (p.getZ() - d.getZ()) * back.getStepZ();
            int dl = (p.getX() - d.getX()) * lat.getStepX() + (p.getZ() - d.getZ()) * lat.getStepZ();
            if (reserved.contains(p) || (dk <= 2 && Math.abs(dl) <= 2)) continue;
            Direction wallDir = null;
            for (Direction h : new Direction[]{back, lat, lat.getOpposite(), back.getOpposite()}) if (c.wall(p.relative(h)) && c.wall(p.relative(h).above())) { wallDir = h; break; }
            if (wallDir == null) continue;
            // never cut a free cell off from the door
            Set<BlockPos> rest = new HashSet<>(open); rest.remove(p);
            if (!connected(c, rest, d.relative(back))) continue;
            open.remove(p);
            if (shelves < kinds.length) out.add(new Object[]{p, wallDir.getOpposite(), kinds[shelves++]});
            else { out.add(new Object[]{p, wallDir.getOpposite(), "crate"}); crates++; }
        }
        return out;
    }

    private static boolean connected(Ctx c, Set<BlockPos> cells, BlockPos start) {
        if (cells.isEmpty()) return true;
        if (!cells.contains(start)) return false;
        Set<BlockPos> seen = new HashSet<>(); ArrayDeque<BlockPos> q = new ArrayDeque<>();
        q.add(start); seen.add(start);
        while (!q.isEmpty()) { BlockPos p = q.poll(); for (Direction h : Direction.Plane.HORIZONTAL) { BlockPos n = p.relative(h); if (cells.contains(n) && seen.add(n)) q.add(n); } }
        return seen.size() == cells.size();
    }


    // ------------------------------------------------------------------ bigger vault: underground annex (second room + gold/jewel cage)
    private static final class Annex {
        int ay; BlockPos ladder; Direction ladderFace; int shelves, crates;
        final LinkedHashSet<BlockPos> cols = new LinkedHashSet<>(), ring = new LinkedHashSet<>();
        final Set<BlockPos> bars = new HashSet<>();
        final List<Object[]> fit = new ArrayList<>();
    }
    private static int dkOf(BlockPos d, Direction back, BlockPos p) { return (p.getX() - d.getX()) * back.getStepX() + (p.getZ() - d.getZ()) * back.getStepZ(); }
    private static int dlOf(BlockPos d, Direction lat, BlockPos p) { return (p.getX() - d.getX()) * lat.getStepX() + (p.getZ() - d.getZ()) * lat.getStepZ(); }

    /** A second vault room straight under the first (same footprint, so the floor area doubles): hatch + ladder from a vault corner, iron walls, a barred cage with gold/jewel shelves at the far end.
     *  Only under the vault's own footprint (+1 wall ring), never under claims or the escape tunnel; ground must be plain earth/stone/foundation. */
    static String why = "";
    /** Last upgrade's interesting spots for the dev command /indc heist go annex|tunnel|exit|wall. */
    static BlockPos goAnnex, goTunnel, goExit, goWall; static Direction goFace = Direction.NORTH, goExitLook = Direction.NORTH;
    private static Annex planAnnex(Ctx c, BlockPos d, Direction back, Direction lat, Set<BlockPos> inside, Plan plan) {
        if (inside.size() < 12) return null;
        int y0 = d.getY();
        Annex a = new Annex(); a.ay = y0 - 5; a.cols.addAll(inside);
        for (BlockPos p : inside) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            if (dx == 0 && dz == 0) continue;
            BlockPos n = p.offset(dx, 0, dz);
            if (!a.cols.contains(n)) a.ring.add(n);
        }
        PropertyData pd = PropertyData.get(c.lv);
        Set<Long> xz = new HashSet<>();
        int air = 0, total = 0;
        for (Set<BlockPos> set : List.of(a.cols, a.ring)) for (BlockPos p : set) {
            if (pd.claimAt(p.getX(), p.getZ()) != null || pd.inPark(p.getX(), p.getZ())) { why = "claim/park at " + p.toShortString(); return null; }
            xz.add(BlockPos.asLong(p.getX(), 0, p.getZ()));
            for (int y = y0 - 6; y <= y0 - 2; y++) {
                BlockPos q = p.atY(y); BlockState s = c.get(q);
                if (c.miss) return null;
                total++;
                if (s.isAir()) { air++; continue; }
                if (!s.getFluidState().isEmpty() || s.hasBlockEntity() || ours(s.getBlock()) || s.is(Blocks.BEDROCK)) { why = "blocked by " + s.getBlock() + " at " + q.toShortString(); return null; }
                if (!(natural(s) || c.wall(q))) { why = "ground " + s.getBlock() + " at " + q.toShortString(); return null; }
            }
        }
        if (air * 5 > total) { why = "cave " + air + "/" + total; return null; }   // a cave under the bank: leave it alone
        if (plan != null) for (BlockPos q : plan.feet) if (xz.contains(BlockPos.asLong(q.getX(), 0, q.getZ())) && q.getY() + 3 >= y0 - 6 && q.getY() - 1 <= y0 - 2) return null;

        int kmin = Integer.MAX_VALUE, kmax = Integer.MIN_VALUE;
        for (BlockPos p : a.cols) { int k = dkOf(d, back, p); kmin = Math.min(kmin, k); kmax = Math.max(kmax, k); }
        boolean cage = kmax - kmin + 1 >= 6;
        int kc = kmax - 3;   // barred partition row; the cage is the 3 rows behind it
        // hatch + ladder: a vault cell beside a plain wall, away from the door and out of the cage
        BlockPos best = null; Direction bh = null; int bs = -1;
        for (BlockPos p : a.cols) {
            int k = dkOf(d, back, p), l = dlOf(d, lat, p);
            if (k <= 2 && Math.abs(l) <= 2) continue;
            if (cage && k >= kc) continue;
            for (Direction h : Direction.Plane.HORIZONTAL) {
                BlockPos n = p.relative(h);
                if (a.cols.contains(n) || !c.wall(n) || !c.wall(n.above())) continue;
                int sc = Math.abs(l) * 2 + (k > 2 ? 1 : 0);
                if (sc > bs) { bs = sc; best = p; bh = h; }
            }
        }
        if (best == null) return null;
        a.ladder = best; a.ladderFace = bh.getOpposite();
        Set<BlockPos> open = new LinkedHashSet<>(a.cols);
        BlockPos gap = null;
        if (cage) {
            for (BlockPos p : a.cols) {
                if (dkOf(d, back, p) != kc || !a.cols.contains(p.relative(back)) || !a.cols.contains(p.relative(back.getOpposite()))) continue;
                if (gap == null || Math.abs(dlOf(d, lat, p)) < Math.abs(dlOf(d, lat, gap))) gap = p;
            }
            if (gap != null) {
                for (BlockPos p : a.cols) if (dkOf(d, back, p) == kc && !p.equals(gap)) { a.bars.add(p); open.remove(p); }
                if (!connected(c, open, a.ladder)) { a.bars.clear(); open.clear(); open.addAll(a.cols); gap = null; cage = false; }
            } else cage = false;
        }
        Loot.ShelfKind J = Loot.ShelfKind.JEWELS, G = Loot.ShelfKind.GOLD, C = Loot.ShelfKind.CASH, B2 = Loot.ShelfKind.BONDS;
        Loot.ShelfKind[] cageK = {J, G, J, G, J, J, G, J, G, J, G, J}, outK = {C, G, B2, C, J, G, C, J};
        int cs = 0, os = 0, cc = 0, oc = 0;
        List<BlockPos> cand = new ArrayList<>(a.cols);
        cand.sort(Comparator.comparingInt((BlockPos p) -> -dkOf(d, back, p)).thenComparingInt(p -> dlOf(d, lat, p)));
        for (BlockPos p : cand) {
            if (p.equals(a.ladder) || a.bars.contains(p)) continue;
            int k = dkOf(d, back, p);
            if (cage && gap != null && dlOf(d, lat, p) == dlOf(d, lat, gap) && Math.abs(k - kc) <= 1) continue;   // keep the cage doorway clear
            Direction wd = null;
            for (Direction h : new Direction[]{back, lat, lat.getOpposite(), back.getOpposite()}) if (!a.cols.contains(p.relative(h))) { wd = h; break; }
            if (wd == null) continue;
            boolean inCage = k > kc && kmax - kmin + 1 >= 6;
            Set<BlockPos> rest = new HashSet<>(open); rest.remove(p);
            if (!connected(c, rest, a.ladder)) continue;
            Object kind = null;
            if (inCage) { if (cs < cageK.length) kind = cageK[cs++]; else if (cc < 2) { kind = "crate"; cc++; } }
            else if (((k + dlOf(d, lat, p)) & 1) == 0 && os < outK.length) kind = outK[os++];
            else if (oc < 3 && k > 0) { kind = "crate"; oc++; }
            if (kind == null) continue;
            open.remove(p);
            a.fit.add(new Object[]{p, wd.getOpposite(), kind});
            if (kind instanceof Loot.ShelfKind) a.shelves++; else a.crates++;
        }
        return c.miss ? null : a;
    }

    private static void carveAnnex(Ctx c, Annex a, BlockPos d, Direction back, Direction lat) {
        int y0 = d.getY();
        BlockState air = Blocks.AIR.defaultBlockState();
        for (BlockPos p : a.ring) for (int y = y0 - 6; y <= y0 - 2; y++) c.set(p.atY(y), B.IRON);
        for (BlockPos p : a.cols) {
            int k = dkOf(d, back, p), l = dlOf(d, lat, p);
            c.set(p.atY(y0 - 6), l == 0 && (k & 3) == 0 ? B.GOLD : B.DEEP_P);
            for (int y = y0 - 5; y <= y0 - 3; y++) c.set(p.atY(y), air);
            c.set(p.atY(y0 - 2), ((k & 1) == 0 && Math.floorMod(l, 3) == 0) ? B.SEA_LANTERN : B.IRON);
        }
        for (BlockPos p : a.bars) for (int y = y0 - 5; y <= y0 - 3; y++) c.set(p.atY(y), B.IRON_BARS);
        for (Object[] e : a.fit) {
            BlockPos p = ((BlockPos) e[0]).atY(a.ay); Direction face = (Direction) e[1];
            if (e[2] instanceof Loot.ShelfKind kd) c.set(p, SecBlocks.VAULT_SHELF.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, face).setValue(VaultShelfBlock.KIND, kd));
            else c.set(p, SecBlocks.SECURED_CRATE.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, face).setValue(SecuredCrateBlock.KIND, Loot.CrateKind.CASH));
        }
        BlockPos l0 = a.ladder;
        for (int y = y0 - 5; y <= y0 - 2; y++) c.set(l0.atY(y), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, a.ladderFace));
        c.set(l0.atY(y0 - 1), Blocks.DARK_OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.FACING, a.ladderFace).setValue(TrapDoorBlock.HALF, Half.TOP));
    }

    // ------------------------------------------------------------------ escape tunnel
    private static final class Plan {
        int l0, K, length; Direction lat, back, shaftDir; BlockPos shaft; int shaftTop;
        final List<BlockPos> feet = new ArrayList<>();
    }

    private static Plan planTunnel(Ctx c, BlockPos d, Direction f, Direction back, Direction lat) {
        int y = d.getY();
        int[] ls = {0, -1, 1, -2, 2, -3, 3, -4, 4, -5, 5};
        for (int l0 : ls) {
            int K = -2; boolean ok = true; boolean access = false;
            for (int lane = l0; lane <= l0 + 1 && ok; lane++) {
                int kk = -1;
                for (int j = 1; j <= 16; j++) {
                    BlockPos p = at(d, back, j, lat, lane);
                    if (c.wall(p)) { kk = j; break; }
                    BlockState s = c.get(p);
                    if (!(s.isAir() || ours(s.getBlock()) || c.free(p))) break;
                }
                if (kk < 2 || (K != -2 && kk != K)) ok = false; else K = kk;
                if (ok) {
                    boolean rows = true;
                    for (int dy = 0; dy <= 2; dy++) if (!c.wall(at(d, back, K, lat, lane).above(dy))) rows = false;
                    if (!rows) ok = false;
                    if (c.free(at(d, back, K - 1, lat, lane)) && c.free(at(d, back, K - 1, lat, lane).above())) access = true;
                }
            }
            if (!ok || !access) continue;
            for (int total : new int[]{38, 34, 42, 30, 44}) for (int turn : new int[]{0, 1, -1}) {
                Plan pl = build(c, d, back, lat, l0, K, total, turn);
                if (pl != null) return pl;
                if (c.miss) return null;
            }
            return null;   // the wall is right, the ground is not
        }
        return null;
    }

    private static Plan build(Ctx c, BlockPos d, Direction back, Direction lat, int l0, int K, int total, int turn) {
        int y = d.getY(), R = 7;
        int s1 = turn == 0 ? total : 12, s2 = total - s1;
        Plan pl = new Plan(); pl.l0 = l0; pl.K = K; pl.lat = lat; pl.back = back; pl.length = R + total;
        for (int i = 1; i <= R; i++) for (int lane = l0; lane <= l0 + 1; lane++) pl.feet.add(at(d, back, K + i, lat, lane).atY(y - i));
        int jT = K + R + s1;
        for (int j = K + R + 1; j <= jT; j++) for (int lane = l0; lane <= l0 + 1; lane++) pl.feet.add(at(d, back, j, lat, lane).atY(y - R));
        if (turn == 0) { pl.shaft = at(d, back, jT + 1, lat, l0).atY(y - R); pl.shaftDir = back; }
        else {
            Direction t = turn > 0 ? lat : lat.getOpposite();
            for (int s = 1; s <= s2; s++) for (int dj = 0; dj <= 1; dj++) {
                int l = turn > 0 ? l0 + 1 + s : l0 - s;
                pl.feet.add(at(d, back, jT - dj, lat, l).atY(y - R));
            }
            int lEnd = turn > 0 ? l0 + 1 + s2 : l0 - s2;
            pl.shaft = at(d, back, jT, lat, lEnd).relative(t).atY(y - R); pl.shaftDir = t;
        }
        // validate the corridor
        Set<Long> xz = new HashSet<>();
        for (BlockPos q : pl.feet) {
            for (int dy = 0; dy <= 2; dy++) {
                BlockState s = c.get(q.above(dy));
                boolean under = q.getY() + dy <= y - 2;   // below the floor layer it must be plain ground; above it the building / open air is fine
                if (under ? !natural(s) : (s.hasBlockEntity() || !s.getFluidState().isEmpty() || ours(s.getBlock()))) return null;
            }
            BlockState fl = c.get(q.below());
            if (fl.isAir() || !fl.getFluidState().isEmpty()) return null;
            if (q.getY() <= y - 6) {
                if (c.top(q.getX(), q.getZ()) < q.getY() + 5) return null;   // keep 2+ blocks of ground on top
                if (!c.get(q.above(3)).isSolidRender(c.lv, q.above(3))) return null;
            }
            xz.add(BlockPos.asLong(q.getX(), 0, q.getZ()));
            if (c.miss) return null;
        }
        // the shaft
        BlockPos s = pl.shaft;
        int top = c.top(s.getX(), s.getZ());
        if (c.miss || top - s.getY() < 5 || top - s.getY() > 30) return null;
        if (!topGround(c.get(new BlockPos(s.getX(), top, s.getZ())))) return null;
        if (!c.free(new BlockPos(s.getX(), top + 1, s.getZ())) || !c.free(new BlockPos(s.getX(), top + 2, s.getZ()))) return null;
        for (BoundingBox b : net.indcomplex.core.Hooks.reservedAreas) if (b.isInside(new BlockPos(s.getX(), top, s.getZ())) || b.isInside(new BlockPos(s.getX(), s.getY(), s.getZ()))) return null;
        for (int yy = s.getY(); yy < top; yy++) {
            if (!natural(c.get(new BlockPos(s.getX(), yy, s.getZ())))) return null;
            if (!natural(c.get(new BlockPos(s.getX(), yy, s.getZ()).relative(pl.shaftDir)))) return null;
        }
        if (c.get(s.below()).isAir()) return null;
        pl.shaftTop = top;
        return c.miss ? null : pl;
    }

    private static void carve(Ctx c, Plan pl, BlockPos d) {
        BlockState air = Blocks.AIR.defaultBlockState();
        Set<Long> xz = new HashSet<>();
        for (BlockPos q : pl.feet) xz.add(BlockPos.asLong(q.getX(), 0, q.getZ()));
        Random r = new Random(d.asLong() ^ 0x5eedL);
        for (BlockPos q : pl.feet) for (int dy = 0; dy <= 2; dy++) c.set(q.above(dy), air);
        for (BlockPos q : pl.feet) {
            c.set(q.below(), ((q.getX() + q.getZ()) & 1) == 0 ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.POLISHED_ANDESITE.defaultBlockState());
            for (Direction h : Direction.Plane.HORIZONTAL) {
                BlockPos n = q.relative(h);
                if (xz.contains(BlockPos.asLong(n.getX(), 0, n.getZ()))) continue;
                for (int dy = 0; dy <= 2; dy++) if (natural(c.get(n.above(dy)))) c.set(n.above(dy), r.nextInt(7) == 0 ? Blocks.MOSSY_STONE_BRICKS.defaultBlockState() : Blocks.STONE_BRICKS.defaultBlockState());
            }
            if (natural(c.get(q.above(3)))) c.set(q.above(3), Blocks.STONE_BRICKS.defaultBlockState());
        }
        for (int i = 0; i < pl.feet.size(); i++) {
            BlockPos q = pl.feet.get(i);
            if (i % 12 == 6 || i % 12 == 7) {   // support beam: planks across the ceiling, log posts in the walls
                if (!c.get(q.above(3)).isAir()) c.set(q.above(3), Blocks.SPRUCE_PLANKS.defaultBlockState());
                for (Direction h : Direction.Plane.HORIZONTAL) {
                    BlockPos n = q.relative(h);
                    if (xz.contains(BlockPos.asLong(n.getX(), 0, n.getZ())) || c.get(n).isAir()) continue;
                    c.set(n, Blocks.SPRUCE_LOG.defaultBlockState()); c.set(n.above(), Blocks.SPRUCE_LOG.defaultBlockState());
                }
            }
            if (i % 12 == 0 && !c.get(q.above(3)).isAir()) c.set(q.above(2), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        }
        // ladder shaft + hatch
        BlockPos s = pl.shaft;
        Direction face = pl.shaftDir.getOpposite();
        for (int yy = s.getY(); yy < pl.shaftTop; yy++) {
            BlockPos p = new BlockPos(s.getX(), yy, s.getZ());
            c.set(p, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, face));
        }
        c.set(s.below(), Blocks.STONE_BRICKS.defaultBlockState());
        c.set(new BlockPos(s.getX(), pl.shaftTop, s.getZ()), Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.FACING, face));
        // the weak patch last, so a failed plan never leaves one behind
        for (int lane = pl.l0; lane <= pl.l0 + 1; lane++) for (int dy = 0; dy <= 2; dy++)
            c.set(at(d, pl.back, pl.K, pl.lat, lane).above(dy), SecBlocks.CRACKED_VAULT_WALL.get().defaultBlockState());
    }

    // ------------------------------------------------------------------ test commands
    /** /indc heist tunnel|upgrade: force the parts in mask at the nearest vault door within 60 blocks of pos. */
    public static String force(ServerLevel lv, BlockPos at, int mask) {
        VaultDoorBlockEntity be = HeistCommands.nearestDoor(lv, at);
        if (be == null) return "no vault door within 40 blocks";
        BlockState s = be.getBlockState();
        String r = apply(lv, be.getBlockPos(), s.getValue(HorizontalDirectionalBlock.FACING), false, mask);
        return r == null ? "chunks around the door are not loaded yet" : "door " + be.getBlockPos().toShortString() + ": " + r;
    }

    /** Dev: teleports the player to a spot of the last upgrade (annex floor, tunnel middle, tunnel exit, the cracked wall) looking along the way in. */
    public static String go(net.minecraft.server.level.ServerPlayer p, String what) {
        BlockPos t = switch (what) { case "annex" -> goAnnex; case "tunnel" -> goTunnel; case "exit" -> goExit; case "wall" -> goWall == null ? null : goWall.relative(goFace.getOpposite(), 2); default -> null; };
        if (t == null) return "nothing recorded for " + what;
        Direction look = switch (what) { case "annex" -> goFace; case "tunnel" -> goFace; case "exit" -> goExitLook; default -> goFace; };
        p.teleportTo((ServerLevel) p.level(), t.getX() + .5, t.getY(), t.getZ() + .5, look.toYRot(), what.equals("exit") ? 40f : 8f);
        return what + " at " + t.toShortString();
    }
    public static BlockPos wall() { return goWall; }
}
