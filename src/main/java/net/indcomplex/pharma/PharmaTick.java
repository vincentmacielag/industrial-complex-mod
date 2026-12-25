/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharma;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

/** One cheap server tick for pharma: timed cuts, restock sweep (game time, saved), crash effects, building scans. */
public final class PharmaTick {
    private PharmaTick() {}
    private record Cut(UUID who, BlockPos pos, InteractionHand hand, long end, int total) {}
    private static final Map<UUID, Cut> CUTS = new HashMap<>();

    static void init() {
        NeoForge.EVENT_BUS.addListener(PharmaTick::tick);
        NeoForge.EVENT_BUS.addListener(PharmaTick::started);
    }

    static void started(ServerStartedEvent e) {
        PharmaData d = PharmaData.get(e.getServer());
        for (PharmaData.Placed p : d.placed) if (p.hasBox && !Hooks.reservedAreas.contains(p.box())) Hooks.reservedAreas.add(p.box());
    }

    public static long minutesLeft(ServerLevel l, BlockPos p) {
        Long due = PharmaData.get(l.getServer()).restock.get(p.asLong());
        return due == null ? 1 : Math.max(1, (due - l.getGameTime() + 1199) / 1200L);
    }

    /** Start (or restart) a timed cut of the cabinet at pos with the item in the given hand. */
    static void startCut(ServerPlayer sp, BlockPos pos, InteractionHand h, int unused) {
        ItemStack tool = sp.getItemInHand(h);
        if (!(sp.level().getBlockState(pos).getBlock() instanceof CabinetBlock cb)) return;
        int t = cb.cutTicks(tool);
        if (t < 0) return;
        Cut old = CUTS.get(sp.getUUID());
        if (old != null && old.pos.equals(pos)) return;   // already cutting this one
        CUTS.put(sp.getUUID(), new Cut(sp.getUUID(), pos, h, sp.level().getGameTime() + t, t));
        sp.displayClientMessage(Component.literal("Cutting... stay close and keep the tool in hand.").withStyle(ChatFormatting.GOLD), true);
    }

    static void tick(ServerTickEvent.Post e) {
        MinecraftServer srv = e.getServer();
        ServerLevel lv = srv.overworld();
        long t = lv.getGameTime();
        if (!CUTS.isEmpty()) {
            for (Iterator<Cut> it = CUTS.values().iterator(); it.hasNext(); ) {
                Cut c = it.next();
                ServerPlayer p = srv.getPlayerList().getPlayer(c.who);
                if (p == null || !p.isAlive() || p.level() != lv || p.blockPosition().distSqr(c.pos) > 36) { it.remove(); continue; }
                BlockState st = lv.getBlockState(c.pos);
                if (!(st.getBlock() instanceof CabinetBlock cb) || st.getValue(CabinetBlock.OPEN) || cb.cutTicks(p.getItemInHand(c.hand)) < 0) {
                    p.displayClientMessage(Component.literal("Cut interrupted.").withStyle(ChatFormatting.GRAY), true); it.remove(); continue;
                }
                long left = c.end - t;
                if (left <= 0) { it.remove(); cb.open(lv, c.pos, p); continue; }
                if (left % 7 == 0) lv.playSound(null, c.pos, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 0.9f, 0.7f + (left % 21) * 0.02f);
                if (left % 10 == 0) {
                    lv.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, c.pos.getX() + 0.5, c.pos.getY() + 0.6, c.pos.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0.05);
                    int pct = (int) (100 - left * 100 / Math.max(1, c.total));
                    p.displayClientMessage(Component.literal("Cutting " + pct + "%").withStyle(ChatFormatting.GOLD), true);
                }
            }
        }
        long tc = srv.getTickCount();
        if (tc % 20 == 7) for (ServerPlayer p : lv.players()) Meds.crashTick(p);
        if (tc % 100 == 31) sweep(lv, t);
        if (tc % 200 == 57 && !lv.players().isEmpty()) {
            try { PharmaBuild.scan(srv, lv); } catch (Exception ex) { IndComplex.LOG.warn("pharma: scan failed", ex); }
        }
        if (tc % 400 == 211 && !lv.players().isEmpty()) {
            try { PharmaLabs.upkeep(srv, lv); } catch (Exception ex) { IndComplex.LOG.warn("pharma: lab upkeep failed", ex); }
        }
    }

    /** Close every looted cabinet whose restock time (world game time) has passed and whose chunk is loaded. */
    static void sweep(ServerLevel lv, long t) {
        PharmaData d = PharmaData.get(lv.getServer());
        if (d.restock.isEmpty()) return;
        List<Long> due = new ArrayList<>();
        for (var en : d.restock.entrySet()) if (en.getValue() <= t) due.add(en.getKey());
        for (long k : due) {
            BlockPos p = BlockPos.of(k);
            if (!net.indcomplex.core.ChunkGate.has(lv, p)) continue;
            BlockState s = lv.getBlockState(p);
            if (s.getBlock() instanceof CabinetBlock && s.getValue(CabinetBlock.OPEN)) lv.setBlock(p, s.setValue(CabinetBlock.OPEN, false), 3);
            d.restock.remove(k); d.setDirty();
        }
    }
    /** Op command: refill everything now. */
    static int restockAll(ServerLevel lv) {
        PharmaData d = PharmaData.get(lv.getServer());
        int n = 0;
        for (long k : new ArrayList<>(d.restock.keySet())) {
            BlockPos p = BlockPos.of(k);
            if (net.indcomplex.core.ChunkGate.has(lv, p)) { BlockState s = lv.getBlockState(p); if (s.getBlock() instanceof CabinetBlock) lv.setBlock(p, s.setValue(CabinetBlock.OPEN, false), 3); }
            d.restock.remove(k); n++;
        }
        d.setDirty();
        return n;
    }
}
