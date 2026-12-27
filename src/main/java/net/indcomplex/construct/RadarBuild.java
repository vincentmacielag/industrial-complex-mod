/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.construct;

import net.indcomplex.airdef.AirBigBlock;
import net.indcomplex.airdef.AirDefServer;
import net.indcomplex.airdef.RadarForm;
import net.indcomplex.airdef.RadarStation;
import net.indcomplex.construct.ConstructData.Site;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

public final class RadarBuild {
    private RadarBuild() {}
    static final int PATIENCE = 6000;
    /** The loan takes its part of a refund by these first words (Loans.share): building credit must not turn into cash. */
    public static final String REASON = "Construction cancelled";
    private static final List<Site> FAILED = new ArrayList<>();

    static boolean is(String what) { return RadarForm.ofPiece(what) != null; }
    static boolean core(BlockState s) { return s.is(RadarStation.CORE.get()); }
    private static boolean wall(BlockState s) { return core(s) || s.is(RadarStation.SHELL.get()); }

    /** null = it may be ordered here. */
    static String refuse(ServerLevel lv, String what, int x, int z) {
        if (!is(what)) return null;
        if (!RadarStation.on()) return RadarStation.OFF_TEXT;
        if (!net.indcomplex.airdef.AirDef.on()) return net.indcomplex.airdef.AirDef.OFF_TEXT;
        String full = AirDefServer.full(lv, new BlockPos(x, 64, z));
        return full.isEmpty() ? null : full;
    }

    private static void tell(ServerLevel lv, Site s, String text, ChatFormatting c) {
        ServerPlayer o = lv.getServer().getPlayerList().getPlayer(s.owner);
        if (o != null) o.sendSystemMessage(Component.literal("[Construction] " + text).withStyle(c));
    }

    /** All blocks are set: does the whole wall stand? Puts in what is missing. False = wait, or it has just been given up. */
    static boolean ready(ServerLevel lv, Site s) {
        if (!is(s.what)) return true;
        int late = s.elapsed - s.duration;
        if (late > 0 && late % 20 != 0 && late < PATIENCE) return false;
        BlockPos bad = null;
        for (int i = 0; i < s.pos.size(); i++) {
            BlockState want = s.state.get(i);
            if (!wall(want)) continue;
            BlockPos q = s.pos.get(i);
            BlockState now = lv.getBlockState(q);
            if (now.is(want.getBlock())) continue;
            if (now.canBeReplaced()) lv.setBlock(q, want, 2 | 16); else if (bad == null) bad = q;
        }
        if (bad == null) return true;
        String what = lv.getBlockState(bad).getBlock().getName().getString() + " at " + bad.toShortString();
        if (late >= PATIENCE) { FAILED.add(s); return false; }
        if (late % 1200 < 20) tell(lv, s, "The radar station cannot be finished: " + what + " stands in its wall. Take it away within " + Math.max(1, (PATIENCE - late) / 1200) + " min, else the crew clears the site and you get all your money back.", ChatFormatting.GOLD);
        return false;
    }

    /** self-check: the crew has set everything it could */
    public static void rush(ServerLevel lv, Site s, boolean late) { Jobs.apply(lv, s, s.pos.size()); s.elapsed = s.duration + (late ? PATIENCE : -1); }

    /** After the crews' round: the jobs that could not be finished. */
    static void giveUp(ServerLevel lv) {
        if (FAILED.isEmpty()) return;
        List<Site> all = List.copyOf(FAILED);
        FAILED.clear();
        ConstructData d = ConstructData.get(lv);
        for (Site s : all) {
            if (d.sites.get(s.id) != s) continue;
            Jobs.cleanup(lv, s);
            d.sites.remove(s.id);
            d.setDirty();
            long back = Math.max(0, s.paid - clear(lv, s));
            new net.indcomplex.campus.Account(s.owner, s.payer == null ? "" : s.payer).refund(lv.getServer(), back, REASON + ": radar station not finished");
            tell(lv, s, "The radar station could not be finished. The crew has cleared the ground and " + Jobs.money(back) + " went back to the account that paid.", ChatFormatting.RED);
            net.indcomplex.IndComplex.LOG.info("[construct] radar station #{} given up at {} {}, refund {}", s.id, s.cx, s.cz, back);
        }
    }

    /** Takes away all that is built so far and mends the ground. Returns the list price of the sold pieces (lamps, doors) somebody has taken out of it. */
    private static long clear(ServerLevel lv, Site s) {
        long kept = taken(lv, s);
        for (int i = 0; i < Math.min(s.next, s.pos.size()); i++) {
            BlockState st = s.state.get(i);
            BlockPos q = s.pos.get(i);
            if (st.isAir() || !lv.getBlockState(q).is(st.getBlock())) continue;
            lv.setBlock(q, (q.getY() > s.floorY ? Blocks.AIR : q.getY() == s.floorY ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), 2 | 16);
        }
        return kept;
    }
    private static long taken(ServerLevel lv, Site s) {
        long kept = 0;
        for (int i = 0; i < Math.min(s.next, s.pos.size()); i++)
            if (s.state.get(i).getBlock() instanceof SoldPiece b && lv.isLoaded(s.pos.get(i)) && !lv.getBlockState(s.pos.get(i)).is((net.minecraft.world.level.block.Block) b))
                kept += net.indcomplex.economy.Prices.base(BuiltInRegistries.BLOCK.getKey((net.minecraft.world.level.block.Block) b).toString());
        return kept;
    }

    /** What Cancel pays: nothing of it stays, so it is the refund share of the whole price; all of it once the crew only waits for the owner to clear the wall. */
    static long back(ServerLevel lv, Site s) {
        boolean waits = s.elapsed >= s.duration && s.next >= s.pos.size();
        return Math.max(0, (waits ? s.paid : Catalogue.refund(s.paid)) - taken(lv, s));
    }

    /** Stopped by the owner: half a wall that nobody can see or break must not stay, so the whole site is cleared. Returns the money to give back. */
    static long stopped(ServerLevel lv, Site s) {
        for (BlockPos q : s.pos) lv.getChunkAt(q);   // the owner may be far away
        long back = back(lv, s);
        clear(lv, s);
        return back;
    }

    /** The operations room: wall display, stations, chairs, cabinets. They come at the end, because they are many cells big. */
    static int furnish(ServerLevel lv, Site s) {
        RadarForm form = RadarForm.ofPiece(s.what);
        if (form == null) return 0;
        int put = 0, skipped = 0;
        for (BlockPos core : s.pos) {
            BlockState c = lv.getBlockState(core);
            if (!core(c)) continue;
            Direction f = c.getValue(AirBigBlock.FACING);
            var turn = RadarForm.turn(f);
            for (RadarForm.Furniture x : form.data().furniture) {
                BlockPos a = core.offset(new BlockPos(x.x(), x.y(), x.z()).rotate(turn)), b = core.offset(new BlockPos(x.x() + x.w() - 1, x.y(), x.z() + x.d() - 1).rotate(turn));
                BlockPos o = new BlockPos(Math.min(a.getX(), b.getX()), a.getY(), Math.min(a.getZ(), b.getZ()));
                if (!(BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("indcomplex", x.block())) instanceof AirBigBlock big)) continue;
                Direction look = turn.rotate(x.facing());
                if (!big.blocked(lv, o, look).isEmpty()) { skipped++; continue; }
                BlockState st = big.defaultBlockState().setValue(AirBigBlock.FACING, look);
                lv.setBlock(o, st, 3);
                big.setPlacedBy(lv, o, st, null, ItemStack.EMPTY);
                put++;
            }
            break;
        }
        if (skipped > 0) tell(lv, s, skipped + " things of the operations room had no room and were left out.", ChatFormatting.GOLD);
        tell(lv, s, "The radar station needs power (a generator in its power room or town power)"
                + (RadarStation.crewNeeded() ? " and a radar operator: sit down at a control station inside, press Crew and base and hire one." : "."), ChatFormatting.WHITE);
        return put;
    }
}
