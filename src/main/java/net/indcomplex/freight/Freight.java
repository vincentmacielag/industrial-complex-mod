/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.freight;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.Ship;
import net.indcomplex.world.IndustrialNpc;
import net.indcomplex.world.World;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class Freight {
    private Freight() {}

    static final String TAG = "indc_freight";
    static final int MAX = 3;
    private static final long SLICE = 2_000_000L;   // 2 ms of way finding per tick, over all shows

    static final List<Show> SHOWS = new ArrayList<>();
    /** one visit that waits until the truck at its spot has left */
    private record Next(ServerLevel lv, UUID owner, BlockPos at, int boxes, boolean delivery, long from) {}
    private static final List<Next> WAITING = new ArrayList<>();
    private static final Map<UUID, Long> COMPLAINED = new HashMap<>();
    private static boolean spawning;
    static boolean noPlayerNeeded;   // only while the self-check calls the two hooks

    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(Freight::tick);
        NeoForge.EVENT_BUS.addListener(Freight::onJoin);
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> clear());
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { SHOWS.clear(); WAITING.clear(); COMPLAINED.clear(); });
        Checks.add("freight", FreightCheck::run);
    }

    // ------------------------------------------------------------------ the two calls from shipping
    /** goods were just picked up at `at`: by truck, or by the truck that takes them to the train or the harbour */
    public static void leaving(ServerLevel lv, ServerPlayer owner, String method, int items, BlockPos at) {
        visit(lv, owner == null ? null : owner.getUUID(), method, items, at, false);
    }

    /** a big order was just put into its crate at `crate` */
    public static void arrived(ServerLevel lv, ServerPlayer owner, String method, int items, BlockPos crate) {
        visit(lv, owner == null ? null : owner.getUUID(), method, items, crate, true);
    }

    private static void visit(ServerLevel lv, UUID owner, String method, int items, BlockPos at, boolean delivery) {
        try {
            if (!Lanes.on("freight")) return;
            if (!method.equals("truck") && !method.equals("train") && !method.equals("ship")) return;
            if (!noPlayerNeeded && lv.getNearestPlayer(at.getX(), at.getY(), at.getZ(), 96, false) == null) return;   // nobody there to see it
            request(lv, owner, at, boxes(items), delivery, noPlayerNeeded);
        } catch (Throwable t) { IndComplex.LOG.warn("[freight] show skipped: {}", t.toString()); }
    }

    static int boxes(int items) { return Math.max(1, Math.min(4, 1 + (items - 1) / 64)); }

    /** One show per spot and direction: a second shipment adds boxes; one that comes while the truck is leaving waits for it. */
    static Show request(ServerLevel lv, UUID owner, BlockPos at, int boxes, boolean delivery, boolean test) {
        for (Show s : SHOWS) {
            if (s.lv != lv || s.delivery != delivery || s.phase == Show.DONE || s.at.distSqr(at) > 12 * 12) continue;
            if (s.phase != Show.OUT) { s.boxes = Math.min(4, s.boxes + boxes); return s; }
            if (WAITING.stream().noneMatch(n -> n.lv == lv && n.delivery == delivery && n.at.distSqr(at) <= 12 * 12))
                WAITING.add(new Next(lv, owner, at.immutable(), boxes, delivery, 0));
            return s;
        }
        if (SHOWS.size() >= MAX) return null;
        Show s = new Show(lv, owner, at, boxes, delivery, test);
        SHOWS.add(s);
        return s;
    }

    private static void tick(ServerTickEvent.Post e) {
        if (!Lanes.on("freight")) {   // switched off while something was on the way
            if (!SHOWS.isEmpty() || !WAITING.isEmpty() || DockShow.running() > 0) clear();
            return;
        }
        DockShow.tick();
        if (SHOWS.isEmpty() && WAITING.isEmpty()) return;
        long deadline = System.nanoTime() + SLICE;
        for (Show s : List.copyOf(SHOWS)) {
            try { s.tick(deadline); }
            catch (Throwable t) { IndComplex.LOG.error("[freight] show failed", t); s.end("error"); }
            if (s.phase == Show.DONE) {
                SHOWS.remove(s);
                if (!s.why.isEmpty()) IndComplex.LOG.info("[freight] show at {} ended early: {}", s.at.toShortString(), s.why);
                long from = s.lv.getGameTime() + 100;
                WAITING.replaceAll(n -> n.lv == s.lv && n.delivery == s.delivery && n.from == 0 && n.at.distSqr(s.at) <= 12 * 12
                        ? new Next(n.lv, n.owner, n.at, n.boxes, n.delivery, from) : n);
            }
        }
        for (Next n : List.copyOf(WAITING)) {
            if (n.from == 0 || n.lv.getGameTime() < n.from || SHOWS.size() >= MAX) continue;
            WAITING.remove(n);
            request(n.lv, n.owner, n.at, n.boxes, n.delivery, false);
        }
    }

    static void clear() {
        for (Show s : SHOWS) s.end("server stopping");
        SHOWS.clear();
        WAITING.clear();
        DockShow.clear();
    }

    // ------------------------------------------------------------------ rules
    static boolean foreign(ServerLevel lv, UUID owner, int x, int z) {
        Claim c = PropertyData.get(lv.getServer().overworld()).claimAt(x, z);
        if (c == null || lv != lv.getServer().overworld()) return false;
        if (owner == null || c.owner == null) return true;
        if (owner.equals(c.owner) || c.partners.containsKey(owner)) return false;
        ServerPlayer p = lv.getServer().getPlayerList().getPlayer(owner);
        return p == null || !Ship.canUse(p, c.owner);
    }

    static ServerPlayer near(ServerLevel lv, UUID owner, BlockPos at, int r) {
        ServerPlayer p = owner == null ? null : lv.getServer().getPlayerList().getPlayer(owner);
        return p != null && p.serverLevel() == lv && p.blockPosition().distSqr(at) <= (double) r * r ? p : null;
    }

    /** the "no truck" line at most every five minutes per player */
    static boolean mayComplain(ServerPlayer p) {
        long now = p.serverLevel().getGameTime();
        Long last = COMPLAINED.get(p.getUUID());
        if (last != null && now - last < 6000 && now >= last) return false;
        COMPLAINED.put(p.getUUID(), now);
        return true;
    }

    // ------------------------------------------------------------------ the props
    /** a prop saved by accident (a crash, a chunk that unloaded) is not let back in */
    private static void onJoin(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide() || spawning || !e.getEntity().getTags().contains(TAG)) return;
        for (Show s : SHOWS) if (s.truck == e.getEntity() || s.driver == e.getEntity() || s.box == e.getEntity()) return;
        if (DockShow.owns(e.getEntity())) return;
        e.setCanceled(true);
    }

    static boolean add(ServerLevel lv, Entity e) {
        spawning = true;
        try { return lv.addFreshEntity(e); } finally { spawning = false; }
    }

    static IndustrialNpc driver(ServerLevel lv, Vec3 at) {
        IndustrialNpc n = World.NPC.get().create(lv);
        if (n == null) return null;
        n.moveTo(at.x, at.y, at.z, 0, 0);
        n.setup("", "driver", null, null, BlockPos.containing(at));
        n.setNoAi(true);
        n.setInvulnerable(true);
        n.setSilent(true);
        n.addTag(TAG);
        return add(lv, n) ? n : null;
    }

    /** a small shipping crate as a block display: nothing can be taken out of it */
    static Entity box(ServerLevel lv, Vec3 at) {
        CompoundTag t = new CompoundTag();
        t.putString("id", "minecraft:block_display");
        CompoundTag bs = new CompoundTag(); bs.putString("Name", "indcomplex:ship_crate"); t.put("block_state", bs);
        CompoundTag tr = new CompoundTag();
        tr.put("scale", floats(0.5f, 0.5f, 0.5f));
        tr.put("translation", floats(-0.25f, 0f, -0.25f));
        tr.put("left_rotation", floats(0, 0, 0, 1));
        tr.put("right_rotation", floats(0, 0, 0, 1));
        t.put("transformation", tr);
        t.putInt("teleport_duration", 2);
        ListTag pos = new ListTag(); pos.add(DoubleTag.valueOf(at.x)); pos.add(DoubleTag.valueOf(at.y)); pos.add(DoubleTag.valueOf(at.z)); t.put("Pos", pos);
        Entity e = EntityType.loadEntityRecursive(t, lv, x -> x);
        if (e == null) return null;
        e.addTag(TAG);
        e.setNoGravity(true);
        return add(lv, e) ? e : null;
    }

    private static ListTag floats(float... f) {
        ListTag l = new ListTag();
        for (float v : f) l.add(FloatTag.valueOf(v));
        return l;
    }
}
