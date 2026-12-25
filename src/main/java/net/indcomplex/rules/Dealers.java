/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rules;

import net.indcomplex.IndComplex;
import net.indcomplex.casino.GameBE;
import net.indcomplex.casino.GameKind;
import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

/** Every casino table that needs a dealer (blackjack, roulette, craps, poker) and every cashier cage gets one, standing behind the table facing the players. */
public final class Dealers {
    private Dealers() {}
    static String lastStatus = "";
    /** Tables of the last scan (kind, dealer spot, direction the dealer looks): used by /indcrules view. */
    record Seen(String kind, BlockPos spot, Direction face) {}
    static final List<Seen> lastTables = new ArrayList<>();

    static void init() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> { if (e.getServer().getTickCount() % 100 == 41) scan(e.getServer()); });
    }

    static boolean needs(GameKind k) { return k != GameKind.SLOT; }

    /** World cell where this table's dealer stands: behind the controller, in the middle of the table. */
    static BlockPos spot(BlockPos o, Direction f, GameKind k) {
        return GameKind.cell(o, f, k == GameKind.CASHIER ? 0 : k.w / 2, 0, -1);
    }

    /** Scan the chunks around every player. Returns dealers spawned. */
    static int scan(MinecraftServer srv) {
        ServerLevel ow = srv.overworld();
        if (srv.getPlayerList().getPlayers().isEmpty()) return 0;
        RulesData d = RulesData.get(ow);
        Set<Long> chunks = new HashSet<>();
        for (ServerPlayer p : srv.getPlayerList().getPlayers()) {
            if (p.level() != ow) continue;
            ChunkPos c = p.chunkPosition();
            for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) chunks.add(ChunkPos.asLong(c.x + dx, c.z + dz));
        }
        List<GameBE> tables = new ArrayList<>();
        for (long cl : chunks) {
            LevelChunk ch = ow.getChunkSource().getChunkNow(ChunkPos.getX(cl), ChunkPos.getZ(cl));
            if (ch == null) continue;
            for (BlockEntity be : ch.getBlockEntities().values()) if (be instanceof GameBE g && needs(g.kind())) tables.add(g);
        }
        return handle(ow, d, tables, false);
    }

    static int handle(ServerLevel ow, RulesData d, List<GameBE> tables, boolean force) {
        Set<UUID> claimed = new HashSet<>();
        long now = ow.getGameTime();
        int made = 0, ok = 0, waiting = 0;
        tables.sort(Comparator.comparingLong(g -> g.getBlockPos().asLong()));
        for (GameBE g : tables) {
            BlockPos spot = spot(g.getBlockPos(), g.facing(), g.kind());
            if (!force && !ow.isPositionEntityTicking(spot)) continue;
            String role = g.kind() == GameKind.CASHIER ? "cashier" : "dealer";
            Mob found = null; double bd = 36;
            for (Mob m : ow.getEntitiesOfClass(Mob.class, new AABB(spot).inflate(5, 3, 5), m -> m.isAlive() && !claimed.contains(m.getUUID()) && isRole(m, role))) {
                double dd = m.distanceToSqr(spot.getX() + .5, spot.getY(), spot.getZ() + .5);
                if (dd < bd) { bd = dd; found = m; }
            }
            RulesData.Table t = d.tables.computeIfAbsent(g.getBlockPos().asLong(), k -> new RulesData.Table());
            if (found != null) {
                claimed.add(found.getUUID());
                if (!t.everSeen || t.missingSince >= 0) { t.everSeen = true; t.missingSince = -1; d.setDirty(); }
                ok++;
                continue;
            }
            if (t.everSeen && t.missingSince < 0) { t.missingSince = now; d.setDirty(); }
            if (!force && t.everSeen && now - t.missingSince < RulesConfig.dealerTicks()) { waiting++; continue; }
            BlockPos at = free(ow, spot, g.facing());
            if (at == null) continue;
            Entity n = null;
            try { n = Hooks.spawnNpc.spawn(ow, at, "golden_spindle", role); } catch (Exception ex) { IndComplex.LOG.warn("rules: dealer spawn failed", ex); }
            if (n != null) {
                float yaw = g.facing().toYRot();
                n.setYRot(yaw); n.setYHeadRot(yaw); n.setYBodyRot(yaw); n.setXRot(0);
                claimed.add(n.getUUID());
                t.everSeen = true; t.missingSince = -1; d.setDirty(); made++;
            }
        }
        lastTables.clear(); for (GameBE g : tables) lastTables.add(new Seen(g.kind().name().toLowerCase(), spot(g.getBlockPos(), g.facing(), g.kind()), g.facing()));
        lastStatus = tables.size() + " tables seen, " + ok + " staffed, " + made + " dealers added, " + waiting + " waiting out the respawn delay";
        if (made > 0) IndComplex.LOG.info("rules: {}", lastStatus);
        return made;
    }

    static boolean isRole(Mob m, String role) {
        try {
            var id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(m.getType());
            if (!id.getNamespace().equals("indcomplex") || !id.getPath().contains("npc")) return false;
            return m instanceof net.indcomplex.world.IndustrialNpc n && n.role().equals(role);
        } catch (Throwable t) { return false; }
    }

    /** The spot itself or one block further behind, whichever has room for a person. */
    static BlockPos free(ServerLevel ow, BlockPos spot, Direction f) {
        for (int i = 0; i < 3; i++) {
            BlockPos p = spot.relative(f.getOpposite(), i);
            if (ow.getBlockState(p).getCollisionShape(ow, p).isEmpty() && ow.getBlockState(p.above()).getCollisionShape(ow, p.above()).isEmpty()
                    && !ow.getBlockState(p.below()).getCollisionShape(ow, p.below()).isEmpty()) return p;
        }
        return null;
    }
}
