/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.underworld;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.*;

/** Where hot goods are sold: the fence desk at a faction site (that faction's prices) or a pawn shop's back room (neutral, 40%). */
public final class Fences {
    private Fences() {}
    public static final double BASE = 0.50, PAWN = 0.40, RIVAL_PREMIUM = 1.30;
    private static final Map<UUID, Long> TIP = new HashMap<>();

    public static UwData.Site siteAt(ServerLevel lv, BlockPos desk) { return UwData.get(lv.getServer()).siteNear(desk, 24); }

    /** Price for one stack at this fence; -1 = refused. fac == null is the pawn broker. */
    public static double unitMult(Fac fac, int standing, String type, String from) {
        if (fac == null) return PAWN;
        double m = BASE * fac.want(type) * Fac.standingMult(standing);
        if (!from.isEmpty() && fac.rivalOf(from)) m *= RIVAL_PREMIUM;
        return m;
    }

    // 0362 fencerun: the courier prices and settles with the same three as a sale by hand
    public static long pay(Fac fac, int standing, ItemStack s) { return Math.round(Hot.unit(s) * s.getCount() * unitMult(fac, standing, Hot.type(s), Hot.from(s))); }
    public static boolean deals(ServerPlayer sp, Fac fac) { return Underworld.standing(sp, fac.id()) > Fac.HOSTILE && Underworld.heat(sp, fac.id()) < 80; }
    public static void after(ServerPlayer sp, Fac fac, long total, Set<String> origins) {
        if (fac != null) {
            Underworld.addStanding(sp, fac.id(), (int) Math.max(1, Math.min(6, total / 2500)), "fenced goods");
            for (String o : origins) if (!o.equals(fac.id()) && Fac.get(o) != null) Underworld.addStanding(sp, o, -1, "you sold their goods");
        } else for (String o : origins) if (Fac.get(o) != null) Underworld.addStanding(sp, o, -1, "you sold their goods");
    }

    /** Hold hot goods and right-click the desk: sells every hot stack in the inventory. */
    public static void sell(ServerPlayer sp, Level l, BlockPos desk) {
        if (!(l instanceof ServerLevel lv)) return;
        UwData d = UwData.get(lv.getServer()); UwData.Site site = siteAt(lv, desk);
        Fac fac = site == null ? null : Fac.get(site.faction);
        if (site != null) Underworld.discover(sp, site);
        int st = fac == null ? 0 : Underworld.standing(sp, fac.id());
        if (fac != null) {
            if (st <= Fac.HOSTILE) { sp.displayClientMessage(Component.literal("\"You are not welcome here.\" " + fac.name() + " knows you.").withStyle(ChatFormatting.RED), true); Underworld.provokeSite(lv, site, sp); return; }
            if (Underworld.heat(sp, fac.id()) >= 80) { sp.displayClientMessage(Component.literal("\"Too hot. Come back when the heat dies down.\"").withStyle(ChatFormatting.RED), true); return; }
        }
        long total = 0; int sold = 0, own = 0; Set<String> origins = new HashSet<>();
        Inventory inv = sp.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!Hot.is(s)) continue;
            String from = Hot.from(s);
            if (fac != null && from.equals(fac.id())) { own += s.getCount(); continue; }
            long pay = pay(fac, st, s);
            total += pay; sold += s.getCount(); if (!from.isEmpty()) origins.add(from);
            inv.setItem(i, ItemStack.EMPTY);
        }
        if (own > 0) {
            sp.displayClientMessage(Component.literal("\"That is OUR stuff. You have some nerve.\"").withStyle(ChatFormatting.RED), true);
            Underworld.addStanding(sp, fac.id(), -4, "tried to sell their own goods back");
            Underworld.provokeSite(lv, site, sp);
            if (sold == 0) return;
        }
        if (sold == 0) { sp.displayClientMessage(Component.literal("Nothing hot to sell. Hold (or carry) stolen goods and right-click.").withStyle(ChatFormatting.GRAY), true); return; }
        Hooks.deposit.deposit(sp, total, fac == null ? "Pawn back room" : fac.name() + " fence");
        l.playSound(null, desk, ModSounds.CASH_REGISTER.get(), SoundSource.BLOCKS, 1f, 1f);
        sp.sendSystemMessage(Component.literal((fac == null ? "The broker" : fac.name()) + " paid $" + String.format("%,d", total) + " for " + sold + " hot items" + (fac == null ? " (40%, a pawn broker lowballs; a faction fence pays more)." : ".")).withStyle(ChatFormatting.GREEN));
        after(sp, fac, total, origins);
        Underworld.sync(sp, false);
    }

    /** Empty-hand click: what this fence buys, your standing, tip-offs and jobs. Sneak = take the job offer. Returns the lines to show. */
    public static void talk(ServerPlayer sp, Level l, BlockPos desk) {
        if (!(l instanceof ServerLevel lv)) return;
        UwData d = UwData.get(lv.getServer()); UwData.Site site = siteAt(lv, desk);
        if (site == null) {
            sp.displayClientMessage(Component.literal("Back-room broker: hold hot goods and right-click. I pay 40%. A faction's own fence pays better, if you can find one.").withStyle(ChatFormatting.GOLD), true);
            return;
        }
        Fac fac = Fac.get(site.faction); if (fac == null) return;
        Underworld.discover(sp, site);
        int st = Underworld.standing(sp, fac.id());
        long gt = lv.getGameTime(); UUID u = sp.getUUID();
        sp.sendSystemMessage(Component.literal("== " + fac.name() + " fence ==  standing " + st + " (" + Fac.tier(st) + "), heat " + d.heat(u, fac.id())).withStyle(ChatFormatting.GOLD));
        StringBuilder b = new StringBuilder("Buys: ");
        List<String> ks = new ArrayList<>(fac.wants().keySet()); ks.sort((x, y) -> Double.compare(fac.want(y), fac.want(x)));
        for (String k : ks) b.append(Hot.LABEL.get(k)).append(" ").append((int) Math.round(Fences.unitMult(fac, st, k, "") * 100)).append("%, ");
        sp.sendSystemMessage(Component.literal(b.toString()).withStyle(ChatFormatting.GRAY));
        Fac rv = Fac.get(fac.rivals()[0]);
        sp.sendSystemMessage(Component.literal("Goods stolen from " + (rv == null ? "their rivals" : rv.name()) + " pay +30%. Their own goods they refuse.").withStyle(ChatFormatting.GRAY));
        if (st <= Fac.HOSTILE) { sp.sendSystemMessage(Component.literal("\"Get out.\"").withStyle(ChatFormatting.RED)); Underworld.provokeSite(lv, site, sp); return; }
        // tip-off for the trusted
        if (st >= Fac.TRUSTED && gt - TIP.getOrDefault(u, -99999L) > 12000) {
            UwData.Site best = null; double bd = 1e18;
            for (UwData.Site s : d.sites) if (!d.known(u).contains(s.id) && (fac.rivalOf(s.faction) || st >= Fac.MADE)) { double dd = s.pos().distSqr(desk); if (dd < bd) { bd = dd; best = s; } }
            if (best != null) { TIP.put(u, gt); sp.sendSystemMessage(Component.literal("\"Between us: " + Fac.get(best.faction).name() + " has a place at " + best.pos().getX() + " " + best.pos().getZ() + ".\"").withStyle(ChatFormatting.AQUA)); Underworld.discover(sp, best); }
        }
        // job
        CompoundTag job = d.job(u);
        if (job != null && net.indcomplex.manage.AwayClock.due(lv.getServer(), job) < gt) { d.jobs.remove(u); d.setDirty(); job = null; sp.sendSystemMessage(Component.literal("Your last job ran out of time.").withStyle(ChatFormatting.GRAY)); }
        if (job != null) { sp.sendSystemMessage(Component.literal(Underworld.jobText(lv.getServer(), job, gt)).withStyle(ChatFormatting.YELLOW)); return; }
        if (st < 10) { sp.sendSystemMessage(Component.literal("Fence goods here to earn standing. At 10 they start offering jobs.").withStyle(ChatFormatting.GRAY)); return; }
        List<String> targets = new ArrayList<>();
        for (String r : fac.rivals()) { for (UwData.Site s : d.sites) if (s.faction.equals(r) && !s.crates.isEmpty()) { targets.add(r); break; } }
        if (targets.isEmpty()) { sp.sendSystemMessage(Component.literal("No jobs right now: none of their rivals' stashes are known.").withStyle(ChatFormatting.GRAY)); return; }
        String tgt = targets.get(lv.random.nextInt(targets.size()));
        long pay = Math.round((6000 + 2500 * site.tier) * (st >= Fac.MADE ? 1.5 : 1.0));
        if (sp.isShiftKeyDown()) {
            CompoundTag j = new CompoundTag(); j.putString("f", fac.id()); j.putString("t", tgt); j.putLong("dl", gt + 48000); j.putLong("pay", pay);
            net.indcomplex.manage.AwayClock.mark(lv.getServer(), u, j); d.jobs.put(u, j); d.setDirty();
            sp.sendSystemMessage(Component.literal("Job taken. " + Underworld.jobText(lv.getServer(), j, gt) + " Find one with the Underworld app or the rumours.").withStyle(ChatFormatting.GREEN));
            Underworld.sync(sp, false);
        } else sp.sendSystemMessage(Component.literal("Job on offer: rob a " + Fac.get(tgt).name() + " stash for $" + String.format("%,d", pay) + " (40 min). Sneak + right-click to take it.").withStyle(ChatFormatting.YELLOW));
    }
}
