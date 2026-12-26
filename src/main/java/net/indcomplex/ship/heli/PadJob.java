/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.ship.heli;

import net.indcomplex.airdef.AirDef;
import net.indcomplex.airdef.AirSpots;
import net.indcomplex.economy.Money;
import net.indcomplex.campus.PadGround;
import net.indcomplex.campus.Works;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.land.PlotRoads;
import net.indcomplex.landsale.Area;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.Helipads;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

public final class PadJob {
    private PadJob() {}

    private static final int W = 2 * PadBuy.HALF + 1, COLUMNS = W * W, ROWS = 13;
    private static final int FLAGS = 2 | 16;

    /** why a job is waiting, by pad base: shown to the buyer and on the screen */
    private static final Map<Long, String> WAITING = new HashMap<>();
    static void stopped() { WAITING.clear(); }
    public static String waiting(long base) { return WAITING.get(base); }

    /** what goes back if the job stops now: ground already levelled stays levelled, so its share of the price is kept */
    public static long refundable(FlightData.Build b) {
        long work = AirSpots.ours(b.kind()) ? AirSpots.work(b.kind()) : b.amount() - Heli.PAD;   // 042 airdef
        return b.level() ? b.amount() - work * Math.min(b.cursor(), COLUMNS) / COLUMNS : b.amount();
    }

    /** 042 airdef: how far the job is, 0 to 100 */
    public static int percent(FlightData.Build b) { return Math.min(100, b.cursor() * 100 / (COLUMNS + ROWS)); }
    /** 042 airdef: an air defense unit gets a plain hardstand instead of the painted deck */
    private static BlockState deck(FlightData.Build b, int dx, int dz) { return AirSpots.ours(b.kind()) ? AirSpots.hardstand(dx, dz) : Helipads.deck(dx, dz); }
    private static String crew(FlightData.Build b) { return AirSpots.ours(b.kind()) ? "The air defense crew" : "The helipad crew"; }

    /** the ground of every column when it was paid: earth that appears on top later is not dug */
    public static int[] heights(ServerLevel ow, BlockPos base) {
        int[] out = new int[COLUMNS];
        for (int at = 0; at < COLUMNS; at++) out[at] = PadBuy.ground(ow, base.getX() - PadBuy.HALF + at / W, base.getZ() - PadBuy.HALF + at % W);
        return out;
    }

    static void onTick(ServerTickEvent.Post ev) {
        MinecraftServer sv = ev.getServer();
        FlightData d = FlightData.get(sv);
        if (d.builds.isEmpty()) return;
        for (FlightData.Build b : new ArrayList<>(d.builds.values())) {
            try { step(sv, b, 4, sv.getTickCount() % 5 == 0); }
            catch (Exception ex) {
                net.indcomplex.IndComplex.LOG.error("[heli] pad crew failed", ex);
                fail(sv, b, "something went wrong", true);
            }
        }
    }

    /** the self-check: do the whole job now */
    public static void finishNow(MinecraftServer sv) {
        for (int i = 0; i < 100; i++) for (FlightData.Build b : new ArrayList<>(FlightData.get(sv).builds.values())) step(sv, b, COLUMNS, true);
    }

    public static void step(MinecraftServer sv, FlightData.Build b, int columns, boolean rowDue) {
        ServerLevel ow = sv.overworld();
        FlightData d = FlightData.get(sv);
        if (d.builds.get(b.base()) != b) return;
        BlockPos base = BlockPos.of(b.base());
        boolean air = AirSpots.ours(b.kind());   // 042 airdef
        if (air && !AirDef.on()) { fail(sv, b, "air defense is switched off on this server", true); return; }
        if (!air && !Heli.on()) { fail(sv, b, "helicopters are switched off on this server", true); return; }
        Claim c = Heli.claimAt(sv, base);
        if (c == null || c.id != b.claim() || !c.kind.name().equals(air ? AirSpots.land(b.kind()) : b.kind()) || c.owner == null
                || !(b.owner().equals(c.owner) || !b.biz().isEmpty() && b.biz().equals(c.biz))) { fail(sv, b, "the land changed hands", false); return; }
        for (int dx = -12; dx <= 12; dx += 12) for (int dz = -12; dz <= 12; dz += 12)
            if (!ChunkGate.hasChunk(ow, (base.getX() + dx) >> 4, (base.getZ() + dz) >> 4)) {
                boolean sent = air && AirSpots.fetch(ow, base);   // the center orders things for far away: the ground there is loaded for the few seconds of work
                WAITING.put(b.base(), sent ? "The crew is on its way." : air ? "The crew is waiting: go to the spot." : "The crew is waiting: go to the pad."); return;
            }
        List<Claim> hold = PadBuy.holding(PropertyData.get(ow), c);
        int reach = PadBuy.HALF + PadBuy.EDGE;
        if (!PadBuy.covered(hold, base.getX() - reach, base.getZ() - reach, base.getX() + reach, base.getZ() + reach)) { fail(sv, b, "part of the land under it changed hands", false); return; }
        int[] ids = hold.stream().mapToInt(h -> h.id).toArray();
        int at = b.cursor();
        AABB keep = new AABB(base).inflate(PadBuy.HALF, 8, PadBuy.HALF);
        if (at >= COLUMNS + ROWS) { done(sv, b, c, ids); return; }   // 042 airdef: only the unit is still to be set down
        if (at < COLUMNS) {
            BlockState cover = Works.cover(ow, base.getX() - 8, base.getZ() - 8, base.getX() + 8, base.getZ() + 8);
            for (int n = 0; n < columns && at < COLUMNS; n++, at++) {
                int x = base.getX() - PadBuy.HALF + at / W, z = base.getZ() - PadBuy.HALF + at % W;
                int y = PadBuy.ground(ow, x, z);
                if (!ground(ow, base, x, y, z)) { fail(sv, at(b, at), "something was put in the way at " + x + ", " + z, false); return; }
                if (b.level() && b.was().length == COLUMNS && y > b.was()[at]) { fail(sv, at(b, at), "earth was piled up at " + x + ", " + z + " and it is not dug away", false); return; }
                fellTrees(ow, x, z, y, ids);
                if (!b.level()) continue;
                Entity there = inTheWay(ow, x, z, Math.min(y, base.getY()), Math.max(y, base.getY()), keep);
                if (there != null) { blocked(sv, b, there, x, z); break; }
                if (!column(ow, x, z, y, base.getY(), cover)) { fail(sv, at(b, at), "something was built at " + x + ", " + z, false); return; }
            }
        } else {
            if (!rowDue) return;
            int dx = at - COLUMNS - 6;
            for (int dz = -6; dz <= 6; dz++) {
                int x = base.getX() + dx, z = base.getZ() + dz, y = PadBuy.ground(ow, x, z);
                if (y > base.getY() || !ground(ow, base, x, y, z)) { fail(sv, b, "something was put in the way at " + x + ", " + z, false); return; }
                Entity there = inTheWay(ow, x, z, Math.min(y, base.getY()), base.getY(), keep);
                if (there != null) { blocked(sv, b, there, x, z); return; }
            }
            for (int dz = -6; dz <= 6; dz++) {
                BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos(base.getX() + dx, base.getY() - 1, base.getZ() + dz);
                for (int k = 1; k <= 12 && !ow.getBlockState(q.setY(base.getY() - k)).isSolid(); k++) ow.setBlock(q, Blocks.STONE.defaultBlockState(), FLAGS);
                ow.setBlock(q.setY(base.getY()), deck(b, dx, dz), 2);
                // plants and snow over this row go now; a laid row is never cleared again, so what is put on it stays
                for (int k = 1; k <= 8; k++) {
                    BlockState s = ow.getBlockState(q.setY(base.getY() + k));
                    if (!s.isAir() && !s.hasBlockEntity() && (PadBuy.soft(s) || PadGround.wildLeaves(s))) ow.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
                }
            }
            ow.playSound(null, base.offset(dx, 0, 0), SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 1.5f, 0.8f);
            at++;
        }
        if (at >= COLUMNS + ROWS) { done(sv, b, c, ids); return; }
        if (at != b.cursor()) {
            WAITING.remove(b.base());
            d.builds.put(b.base(), at(b, at));
            d.setDirty();
        }
    }

    private static FlightData.Build at(FlightData.Build b, int cursor) {
        return new FlightData.Build(b.base(), b.kind(), b.claim(), b.owner(), b.biz(), b.payer(), b.payBiz(), b.amount(), b.level(), cursor, b.was());
    }

    private static Entity inTheWay(ServerLevel ow, int x, int z, int lo, int hi, AABB keepOut) {
        return PadGround.clearWay(ow, new AABB(x, lo - 1, z, x + 1, hi + 4, z + 1), keepOut);
    }

    private static void blocked(MinecraftServer sv, FlightData.Build b, Entity there, int x, int z) {
        String line = there instanceof ServerPlayer p
                ? crew(b) + " is waiting: " + p.getGameProfile().getName() + " is standing in the way at " + x + ", " + z + ". Step off the pad."
                : crew(b) + " is waiting: " + there.getName().getString() + " is in the way at " + x + ", " + z + ". Move it off the pad.";
        if (!line.equals(WAITING.put(b.base(), line))) tell(sv, b, line, net.minecraft.ChatFormatting.YELLOW);
    }

    /** nature's ground, or (042 airdef) the empty concrete of a unit that stood on this very spot */
    private static boolean ground(ServerLevel ow, BlockPos base, int x, int y, int z) {
        BlockState s = ow.getBlockState(new BlockPos(x, y, z));
        return PadBuy.natural(s) || AirSpots.oldStand(s, x - base.getX(), z - base.getZ());
    }

    /** cuts or fills one column to the deck height. false = something not natural is in the part to be dug */
    private static boolean column(ServerLevel ow, int x, int z, int y, int deck, BlockState cover) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos(x, deck, z);
        for (int k = deck + 1; k <= y; k++) {
            BlockState s = ow.getBlockState(q.setY(k));
            if (s.hasBlockEntity() || !PadBuy.soft(s) && !PadBuy.natural(s)) return false;
        }
        int top = ow.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z) - 1;
        // natural ground and wild plants above the deck go; trees are felled whole
        for (int k = Math.max(top, y); k > deck; k--) {
            BlockState s = ow.getBlockState(q.setY(k));
            if (!s.isAir() && (PadBuy.natural(s) || PadBuy.soft(s))) ow.setBlock(q, Blocks.AIR.defaultBlockState(), FLAGS);
        }
        if (y == deck) return true;
        for (int k = y + 1; k < deck; k++) ow.setBlock(q.setY(k), Blocks.DIRT.defaultBlockState(), FLAGS);
        ow.setBlock(q.setY(deck), cover, FLAGS);
        return true;
    }

    /** wild trees standing on the spot come down whole */
    private static void fellTrees(ServerLevel ow, int x, int z, int ground, int[] claims) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos(x, ground, z);
        for (int k = ground + 1; k <= ground + 24; k++) {
            if (!ow.getBlockState(q.setY(k)).is(BlockTags.OVERWORLD_NATURAL_LOGS)) continue;
            PropertyData pd = PropertyData.get(ow);
            for (BlockPos log : PadGround.tree(ow, q.immutable())) {
                Claim on = pd.claimAt(log.getX(), log.getZ());
                if (on != null && Arrays.stream(claims).anyMatch(id -> id == on.id)) ow.setBlock(log, Blocks.AIR.defaultBlockState(), 2);
            }
        }
    }

    private static void done(MinecraftServer sv, FlightData.Build b, Claim c, int[] ids) {
        ServerLevel ow = sv.overworld();
        FlightData d = FlightData.get(sv);
        BlockPos base = BlockPos.of(b.base());
        if (AirSpots.ours(b.kind())) {   // 042 airdef
            b = at(b, COLUMNS + ROWS);
            d.builds.put(b.base(), b); d.setDirty();
            Entity there = PadGround.clearWay(ow, AirSpots.room(ow, base, AirSpots.item(b.kind())), new AABB(base).inflate(PadBuy.HALF, 8, PadBuy.HALF));
            if (there != null) { blocked(sv, b, there, there.getBlockX(), there.getBlockZ()); return; }
            String why = AirSpots.delivered(sv, base, AirSpots.item(b.kind()));
            if (!why.isEmpty()) { fail(sv, b, why, false); return; }   // the levelled ground stays, so its share is kept
            d.builds.remove(b.base());
            WAITING.remove(b.base());
            if (b.level() && c.kind == Claim.Kind.DEED)
                for (int id : ids) PlotRoads.yardEdge(ow, id, new Area(base.getX() - 8, base.getZ() - 8, base.getX() + 8, base.getZ() + 8), base.getY());
            tell(sv, b, AirSpots.finished(ow, base, AirSpots.item(b.kind())), net.minecraft.ChatFormatting.GREEN);
            return;
        }
        d.builds.remove(b.base());
        WAITING.remove(b.base());
        ServerPlayer p = HeliTrips.player(sv, b.payer());
        String name = p != null ? p.getGameProfile().getName() : c.ownerName;
        BlockPos landing = Helipads.register(ow, base, b.payer(), name);   // the deck is laid: nothing on it is touched
        d.sites.put(landing.asLong(), new FlightData.Site(landing.asLong(), b.kind(), b.claim(), b.owner(), b.biz(), false));
        d.setDirty();
        if (b.level() && c.kind == Claim.Kind.DEED)
            for (int id : ids) PlotRoads.yardEdge(ow, id, new Area(base.getX() - 8, base.getZ() - 8, base.getX() + 8, base.getZ() + 8), base.getY());
        tell(sv, b, "Your helipad at " + base.getX() + ", " + base.getZ() + " is finished. Open the land's helipad screen to add a flight terminal.", net.minecraft.ChatFormatting.GREEN);
    }

    /** stops the job: the deck rows it laid become ground again, and what is not used up goes back to who paid (all of it if full) */
    public static void fail(MinecraftServer sv, FlightData.Build b, String why, boolean full) {
        ServerLevel ow = sv.overworld();
        FlightData d = FlightData.get(sv);
        if (d.builds.remove(b.base()) == null) return;
        d.setDirty();
        WAITING.remove(b.base());
        BlockPos base = BlockPos.of(b.base());
        for (int row = 0; row < b.cursor() - COLUMNS; row++) for (int dz = -6; dz <= 6; dz++) {
            BlockPos at = base.offset(row - 6, 0, dz);
            if (ow.getBlockState(at).equals(deck(b, row - 6, dz))) ow.setBlock(at, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
        }
        long back = full ? b.amount() : refundable(b);
        boolean air = AirSpots.ours(b.kind());
        Heli.giveBack(sv, b.payer(), b.payBiz(), back, air ? "Air defense not installed" : "Helipad not built");
        if (!air && !b.level()) net.indcomplex.campus.Campus.padFailed(sv, base.getX(), base.getZ(), b.payer(), back);   // 042 milsite
        tell(sv, b, "The " + (air ? AirSpots.name(AirSpots.item(b.kind())) : "helipad") + " could not be finished: " + why + ". " + Money.fmt(back) + " went back to the account that paid."
                + (back < b.amount() ? " " + Money.fmt(b.amount() - back) + " is kept for the ground already levelled." : ""), net.minecraft.ChatFormatting.RED);
    }

    private static void tell(MinecraftServer sv, FlightData.Build b, String text, net.minecraft.ChatFormatting f) {
        ServerPlayer p = HeliTrips.player(sv, b.payer());
        if (p != null && AirSpots.ours(b.kind())) p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Air defense] " + text).withStyle(f));
        else if (p != null) Heli.say(p, text, f);
        else FlightData.get(sv).note(b.payer(), text);
    }
}
