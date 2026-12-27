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
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.vehicles.Fighter;
import net.indcomplex.vehicles.Vehicles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ParkedJets {
    private ParkedJets() {}
    static final String SITE = "military_base";
    /** Where a block jet was drawn (nose tip side, local) and where the real one stands now, turn in degrees. */
    record Stand(int bx, int bz, boolean grey, double x, double z, float turn) {}
    static final Stand[] STANDS = {new Stand(84, 19, false, 84.5, 22.5, 0), new Stand(88, 46, true, 84.5, 48.5, 0), new Stand(96, 56, false, 106.5, 64.5, 0)};
    public record Parked(double x, double y, double z, float yaw) {}

    public static void init() { NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> { if (e.getServer().getTickCount() % 100 == 50) tick(e.getServer()); }); }

    // ------------------------------------------------------------------ new bases
    private static boolean old;   // draw the base as it was before
    /** Called by the base's builder instead of drawing a jet. */
    static void stand(Canvas c, int i) {
        Stand s = STANDS[i];
        if (old || !Lanes.on("jets")) { draw(c, s); return; }
        if (c.inClip((int) s.x, 1, (int) s.z)) c.parked.add(at(c, s));
    }
    static void draw(Canvas c, Stand s) { Defense.plane(c, s.bx, 1, s.bz, s.grey ? B.CG : B.CLG, B.LB_GLASS); }
    private static Parked at(Canvas c, Stand s) {
        BlockPos p = c.pos((int) s.x, 1, (int) s.z);
        return new Parked(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, c.dir(Direction.NORTH).toYRot() + s.turn);
    }
    static void spawn(WorldGenLevel lv, Canvas c) { for (Parked p : c.parked) spawn(lv, p); }
    /** Assigns bloc-accurate nation markings and airframe modelId (e.g. Su-27/MiG-29 in Kaldera, F-15/F-16 in Valemont) to a parked display Fighter. */
    public static void assignDoctrine(ServerLevel lv, Fighter f) {
        String nation = net.indcomplex.core.Hooks.nationAt.at(lv, f.blockPosition());
        if (nation == null || nation.isEmpty()) return;
        String[] pool = net.indcomplex.factions.FactionDoctrine.airframes(nation);
        String chosen = null;
        int pick = Math.abs(f.blockPosition().getX() * 31 + f.blockPosition().getZ()) % Math.max(1, pool.length);
        for (int i = 0; i < pool.length; i++) {
            String cand = pool[(pick + i) % pool.length];
            if (!net.indcomplex.factions.FactionDoctrine.isStealthAirframe(cand)) { chosen = cand; break; }
        }
        if (chosen == null) chosen = net.indcomplex.factions.Sides.bloc(nation) < 0 ? "jet_medium_e" : "fighter_jet";
        if (f.faction().isEmpty()) f.setFaction(nation, 1 + Math.abs(f.blockPosition().getX()) % 99);
        f.setModelId(chosen);
        f.addTag("indc_air:" + chosen);
    }
    private static boolean spawn(WorldGenLevel lv, Parked p) {
        Fighter f = Vehicles.JET.get().create(lv.getLevel());
        if (f == null) return false;
        f.moveTo(p.x, p.y, p.z, p.yaw, 0);
        f.addTag(Fighter.DISPLAY_TAG);
        assignDoctrine(lv.getLevel(), f);
        return lv.addFreshEntity(f);
    }

    // ------------------------------------------------------------------ standing bases
    static final class Data extends SavedData {
        final Set<String> done = new HashSet<>();
        static Data get(ServerLevel ow) {
            return ow.getDataStorage().computeIfAbsent(new Factory<>(Data::new, (t, p) -> { Data d = new Data(); d.done.addAll(t.getCompound("done").getAllKeys()); return d; }, null), "indc_parkedjets");
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
            CompoundTag c = new CompoundTag();
            for (String id : done) c.putBoolean(id, true);
            t.put("done", c);
            return t;
        }
    }
    enum Result { SWAPPED, CHANGED, OWNED, UNLOADED }

    private static void tick(MinecraftServer s) {
        if (!Lanes.on("jets") || s.getPlayerList().getPlayerCount() == 0 || net.indcomplex.factions.BuildSlices.busy()) return;
        ServerLevel ow = s.overworld();
        Data d = Data.get(ow);
        for (WorldData.Entry e : List.copyOf(WorldData.get(ow).structures)) {
            if (!e.id().equals(SITE) || d.done.contains(e.x() + "," + e.z())) continue;
            if (ow.getChunkSource().getChunkNow(e.x() >> 4, e.z() >> 4) == null) continue;
            for (var start : ow.structureManager().startsForStructure(new ChunkPos(e.x() >> 4, e.z() >> 4), x -> x instanceof IndStructure))
                for (var piece : start.getPieces()) if (piece instanceof IndPiece ip && ip.site().equals(SITE)) { if (base(ow, ip.x0(), ip.baseY(), ip.z0(), ip.rot(), d)) { d.done.add(e.x() + "," + e.z()); d.setDirty(); } }
        }
    }
    /** True when every stand of this base is settled for good. */
    static boolean base(ServerLevel lv, int x0, int baseY, int z0, Rotation rot, Data d) {
        boolean all = true;
        for (int i = 0; i < STANDS.length; i++) {
            String key = x0 + "," + z0 + "#" + i;
            if (d.done.contains(key)) continue;
            Result r = swap(lv, x0, baseY, z0, rot, STANDS[i]);
            if (r == Result.SWAPPED || r == Result.CHANGED) {
                d.done.add(key); d.setDirty();
                IndComplex.LOG.info("jets: base at {} {}, jet {}: {}", x0, z0, i, r == Result.SWAPPED ? "real jet parked" : "left as it is: " + why);
            } else all = false;
        }
        return all;
    }
    private static String why = "";
    private static Result changed(ServerLevel lv, BlockPos p, BlockState built) { why = p.toShortString() + " is " + lv.getBlockState(p).getBlock() + ", built " + (built == null ? "nothing" : built.getBlock()); return Result.CHANGED; }
    static Result swap(ServerLevel lv, int x0, int baseY, int z0, Rotation rot, Stand s) {
        Sites.Site site = Sites.get(SITE);
        Canvas c = new Canvas(lv, new BoundingBox(x0 - 1, baseY - 2, z0 - 1, x0 + 120, baseY + 40, z0 + 120), x0, baseY, z0, site.sx(), site.sz(), rot, 0).defer();
        Map<BlockPos, BlockState> was = new LinkedHashMap<>();
        BlockPos a = c.pos(s.bx - 8, 0, s.bz - 2), b = c.pos(s.bx + 8, 8, s.bz + 13);
        BoundingBox box = BoundingBox.fromCorners(a, b);
        for (int cx = box.minX() - 8 >> 4; cx <= box.maxX() + 8 >> 4; cx++) for (int cz = box.minZ() - 8 >> 4; cz <= box.maxZ() + 8 >> 4; cz++)
            if (lv.getChunkSource().getChunkNow(cx, cz) == null || !lv.areEntitiesLoaded(ChunkPos.asLong(cx, cz))) return Result.UNLOADED;
        draw(c, s);
        for (BlockPos p : BlockPos.betweenClosed(a, b)) { BlockState st = c.recordedState(p); if (st != null) was.put(p.immutable(), st); }
        Set<BlockPos> odd = new HashSet<>();   // a street light of the base stands in a wing: such blocks are its own too, and stay
        for (var e : was.entrySet()) if (!lv.getBlockState(e.getKey()).is(e.getValue().getBlock())) odd.add(e.getKey());
        Fighter probe = Vehicles.JET.get().create(lv);   // the real one stands a little further on: nothing of anybody may be in its way there
        if (probe != null) {
            Parked at = at(c, s);
            probe.moveTo(at.x, at.y, at.z, at.yaw, 0);
            for (var h : probe.hull()) for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(h.minX + 0.1, h.minY + 0.1, h.minZ + 0.1), BlockPos.containing(h.maxX - 0.1, h.maxY - 0.1, h.maxZ - 0.1)))
                if (!was.containsKey(p) && !lv.getBlockState(p).canBeReplaced()) odd.add(p.immutable());
        }
        if (!odd.isEmpty()) {   // the base's own towers and walls reach into the wide hit boxes: only what the base did not build counts
            Canvas own = new Canvas(lv, BoundingBox.encapsulatingPositions(odd).orElseThrow(), x0, baseY, z0, site.sx(), site.sz(), rot, 0).defer();
            old = true;
            try { site.build().accept(own); } finally { old = false; }
            for (BlockPos p : odd) { BlockState st = own.recordedState(p); if (st == null || !lv.getBlockState(p).is(st.getBlock())) return changed(lv, p, st); }
            was.keySet().removeAll(odd);
        }
        if (Hooks.claimed.test(box) || SafeSwap.owner(lv, box) != null) return Result.OWNED;
        List<BlockPos> floor = new ArrayList<>();
        BlockState ground = lv.getBlockState(c.pos(s.bx + 1, 0, s.bz + 3));
        if (!ground.isCollisionShapeFullBlock(lv, c.pos(s.bx + 1, 0, s.bz + 3)) || ground.is(B.CBK.getBlock())) ground = B.CG;
        for (var e : was.entrySet()) {
            if (e.getKey().getY() == baseY) floor.add(e.getKey());
            else lv.setBlock(e.getKey(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
        }
        for (BlockPos p : floor) lv.setBlock(p, ground, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
        spawn(lv, at(c, s));
        return Result.SWAPPED;
    }

    // ------------------------------------------------------------------ check (part of /indc check jets)
    private static List<Fighter> parked(ServerLevel lv, int x0, int y, int z0) {
        return lv.getEntitiesOfClass(Fighter.class, new net.minecraft.world.phys.AABB(x0 - 5, y - 5, z0 - 5, x0 + 115, y + 30, z0 + 115), Fighter::display);
    }
    public static void check(net.indcomplex.core.Checks.Report r, ServerLevel lv, int x0, int y, int z0, net.minecraft.server.level.ServerPlayer p) {
        Sites.Site site = Sites.get(SITE);
        for (Rotation rot : Rotation.values()) {
            Canvas c = new Canvas(lv, new BoundingBox(x0 - 1, y - 2, z0 - 1, x0 + 120, y + 40, z0 + 120), x0, y, z0, site.sx(), site.sz(), rot, 0);
            c.fill(70, 0, 10, 107, 0, 75, B.CG);
            for (Stand s : STANDS) draw(c, s);
            BlockPos touched = c.pos(96, 2, 60);
            lv.setBlock(touched, Blocks.GOLD_BLOCK.defaultBlockState(), 2);
            Data d = new Data();
            var was = Hooks.claimed;
            Hooks.claimed = b -> true;
            boolean owned = !base(lv, x0, y, z0, rot, d) && parked(lv, x0, y, z0).isEmpty() && !lv.getBlockState(c.pos(88, 2, 50)).isAir();
            Hooks.claimed = was;
            boolean all = base(lv, x0, y, z0, rot, d);
            List<Fighter> jets = parked(lv, x0, y, z0);
            int n = jets.size();
            boolean again = base(lv, x0, y, z0, rot, d) && parked(lv, x0, y, z0).size() == 2;
            r.check("base " + rot + ": owned land is left alone", owned);
            r.check("base " + rot + ": two block jets become real ones once, the one somebody changed stays", all && n == 2 && again && lv.getBlockState(c.pos(88, 2, 50)).isAir() && lv.getBlockState(c.pos(88, 0, 49)).is(B.CG.getBlock())
                    && lv.getBlockState(touched).is(Blocks.GOLD_BLOCK) && !lv.getBlockState(c.pos(96, 2, 64)).isAir(), n + " " + all + " " + again);
            if (rot == Rotation.NONE && !jets.isEmpty()) {
                Fighter f = jets.get(0);
                f.interactAt(p, new net.minecraft.world.phys.Vec3(0, 1, 0), net.minecraft.world.InteractionHand.MAIN_HAND);
                p.setShiftKeyDown(true); f.interactAt(p, new net.minecraft.world.phys.Vec3(0, 1, 0), net.minecraft.world.InteractionHand.MAIN_HAND); p.setShiftKeyDown(false);
                r.check("parked jet: nobody gets in or packs it", !p.isPassenger() && !f.isRemoved() && f.getPassengers().isEmpty());
                float hp = f.health(); f.hurt(lv.damageSources().playerAttack(p), 10);
                r.check("parked jet: can be shot up, leaves nothing", f.health() < hp && f.wreckLeft().isEmpty(), f.health());
            }
            jets.forEach(net.minecraft.world.entity.Entity::discard);
            for (BlockPos q : BlockPos.betweenClosed(x0 - 1, y - 1, z0 - 1, x0 + 110, y + 9, z0 + 110)) if (!lv.getBlockState(q).isAir()) lv.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
        }
        // a whole base as older versions built it: its own towers and fences are in nobody's way, a block set where the real jet will stand is
        for (boolean extra : new boolean[]{false, true}) {
            old = true;
            Canvas f = new Canvas(lv, new BoundingBox(x0 - 1, y - 2, z0 - 1, x0 + 120, y + 40, z0 + 120), x0, y, z0, site.sx(), site.sz(), Rotation.NONE, 0);
            try { site.build().accept(f); } finally { old = false; }   // without finish(): it would set pillars down to the ground
            BlockPos mine = null;
            if (extra) {
                Fighter probe = Vehicles.JET.get().create(lv); Parked at = at(f, STANDS[1]);
                probe.moveTo(at.x, at.y, at.z, at.yaw, 0);
                for (var h : probe.hull()) for (BlockPos q : BlockPos.betweenClosed(BlockPos.containing(h.minX + 0.1, h.minY + 0.1, h.minZ + 0.1), BlockPos.containing(h.maxX - 0.1, h.minY + 0.2, h.maxZ - 0.1))) if (mine == null && lv.getBlockState(q).isAir()) mine = q.immutable();
                if (mine != null) lv.setBlock(mine, Blocks.CHEST.defaultBlockState(), 2);
            }
            Data d = new Data();
            boolean all = base(lv, x0, y, z0, Rotation.NONE, d);
            int n = parked(lv, x0, y, z0).size();
            r.check(extra ? "whole old base: the jet with a chest beside it stays, the chest too" : "whole old base: all three jets become real", all && (extra ? n == 2 && mine != null && lv.getBlockState(mine).is(Blocks.CHEST) : n == 3), n + " " + mine + " " + why);
            parked(lv, x0, y, z0).forEach(net.minecraft.world.entity.Entity::discard);
            for (BlockPos q : BlockPos.betweenClosed(x0 - 1, y - 2, z0 - 1, x0 + 120, y + 40, z0 + 120)) if (!lv.getBlockState(q).isAir()) lv.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
        }
        Canvas n = new Canvas(lv, new BoundingBox(x0 - 1, y - 2, z0 - 1, x0 + 120, y + 40, z0 + 120), x0, y, z0, site.sx(), site.sz(), Rotation.CLOCKWISE_90, 0);
        for (int i = 0; i < STANDS.length; i++) stand(n, i);
        spawn(lv, n);
        r.check("new base: three real jets, no block jet", parked(lv, x0, y, z0).size() == 3 && lv.getBlockState(n.pos(88, 2, 50)).isAir(), parked(lv, x0, y, z0).size());
        parked(lv, x0, y, z0).forEach(net.minecraft.world.entity.Entity::discard);
    }
}
