/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.prog3;

import net.indcomplex.economy.ContractBoard;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.MachineMenu;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.progress.Feed;
import net.indcomplex.progress.Progress;
import net.indcomplex.progress.ProgressData;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;

import java.util.UUID;

/** Personal skills. XP from making parts and delivering orders; perks are small and only add. */
public final class Skills {
    private Skills() {}

    public static final String[] IDS = {"turning", "milling", "fab", "finishing", "assembly", "programming"};
    public static final String[] NAMES = {"Turning", "Milling", "Welding and Fab", "Finishing", "Assembly", "Programming"};
    static final int PROGRAMMING = 5, MAX = 10;

    static int skillOf(MachineType.Kind k) {
        return switch (k) {
            case TURNING -> 0;
            case MILLING, ROUTER, GEAR -> 1;
            case WELD, BEND, FORGE, TUBE, SAW, LASER, JET, PLASMA, CAST, MOLD, LAYUP, CURING, AEROFAB, ROLL -> 2;
            case GRIND, EDM, HEAT, COAT -> 3;
            default -> 4;
        };
    }

    /** Level L needs 100 x L x L XP. */
    public static int levelFor(long xp) { return (int) Math.min(MAX, Math.floor(Math.sqrt(Math.max(0, xp) / 100.0))); }

    public static long xp(MinecraftServer s, UUID u, int skill) { return Careers.Store.get(s).player(u).getCompound("xp").getLong(IDS[skill]); }

    public static int level(MinecraftServer s, UUID u, int skill) { return levelFor(xp(s, u, skill)); }

    static void add(MinecraftServer s, UUID u, int skill, long n, int capLevel) {
        if (n <= 0 || u == null) return;
        Careers.Store d = Careers.Store.get(s);
        CompoundTag x = Careers.Store.sub(d.player(u), "xp");
        long had = x.getLong(IDS[skill]), cap = 100L * capLevel * capLevel;
        if (had >= cap) return;
        long now = Math.min(cap, had + n);
        x.putLong(IDS[skill], now);
        d.setDirty();
        if (levelFor(now) > levelFor(had)) Progress.tell(s, u, NAMES[skill] + " skill level " + levelFor(now) + ". See Progress > Skills.");
    }

    /** XP one cycle of a job is worth. */
    static int value(int ticks, int tier) {
        double tm = tier <= 1 ? 1 : tier == 2 ? 1.5 : tier == 3 ? 2 : 3;
        return (int) Math.max(10, Math.min(150, Math.round(10 * Math.sqrt(ticks / 200.0) * tm)));
    }

    private static UUID ownerOf(ProductionMachineBlockEntity be) {
        if (!(be.getLevel() instanceof ServerLevel sl)) return null;
        var r = ShopRegistry.get(sl.getServer()).recs.get(sl.dimension().location() + "|" + be.getBlockPos().asLong());
        return r == null ? null : r.owner;
    }

    /** Whoever last opened the machine's screen is its operator. */
    static void opened(PlayerContainerEvent.Open e) {
        if (e.getContainer() instanceof MachineMenu m && m.be != null && !e.getEntity().level().isClientSide)
            m.be.getPersistentData().putUUID("prog3op", e.getEntity().getUUID());
    }

    static UUID operator(ProductionMachineBlockEntity be) {
        return be.getPersistentData().hasUUID("prog3op") ? be.getPersistentData().getUUID("prog3op") : ownerOf(be);
    }

    /** A machine finished a cycle. */
    public static void made(ProductionMachineBlockEntity be, Job job) {
        if (!Careers.on() || !(be.getLevel() instanceof ServerLevel sl)) return;
        try {
            Workers.cycle(sl, be);
            MinecraftServer s = sl.getServer();
            UUID owner = ownerOf(be), op = operator(be);
            if (owner == null) return;
            int tier = be.machineType().tier, skill = skillOf(job.kind()), p = value(job.ticks(), tier);
            Careers.Store d = Careers.Store.get(s);
            CompoundTag made = Careers.Store.sub(d.player(owner), "made");
            int n = made.getInt(job.id());
            if (n < 20) { made.putInt(job.id(), n + 1); d.setDirty(); }
            if (n == 0) {
                for (UUID u : ProgressData.members(s, owner)) add(s, u, skill, u.equals(owner) ? 3L * p : 3L * p / 2, MAX);
                if (tier >= 2) add(s, owner, PROGRAMMING, Math.round(0.4 * p), MAX);
            } else if (n < 20 && !Workers.tended(sl, be)) add(s, op, skill, p / 5, MAX);
        } catch (Exception ex) { net.indcomplex.IndComplex.LOG.error("careers: skill xp: {}", ex.toString(), ex); }
    }

    /** Orders from the version 1 feed: contract XP, failed orders for the loan score, owned rivals' trust. */
    public static void event(MinecraftServer s, Feed.Ev e) {
        if (!Careers.on()) return;
        ContractBoard.Contract c = e.contract();
        if (e.type() == Feed.Type.PRINTED) {
            Careers.Store d = Careers.Store.get(s);
            int n = d.player(e.owner()).getInt("prints");
            if (n < 60) { d.player(e.owner()).putInt("prints", n + 1); add(s, e.owner(), PROGRAMMING, 20, MAX); }
        } else if (e.type() == Feed.Type.ORDER_DONE && c != null) {
            Job job = Jobs.get(c.item.substring(c.item.indexOf(':') + 1));
            int skill = job == null ? 4 : skillOf(job.kind());
            int cap = Math.min(MAX, 4 + 2 * c.tier);
            add(s, e.owner(), skill, Math.round(30 * Math.pow(c.tier + 1, 1.5)), cap);
            Rivals.delivered(s, e.owner(), c);
        } else if (e.type() == Feed.Type.ORDER_FAILED && c != null) {
            Careers.Store d = Careers.Store.get(s);
            d.player(e.owner()).putInt("fails", d.player(e.owner()).getInt("fails") + 1);
            d.setDirty();
        }
    }

    /** Speed from skill (operator, else owner) and a trained machinist, never more than half again. */
    public static float boost(ProductionMachineBlockEntity be) {
        if (!(be.getLevel() instanceof ServerLevel sl) || !Careers.on()) return 1f;
        Job job = be.job();
        UUID who = operator(be);
        double bonus = Workers.speed(sl, be);
        if (who != null && job != null) {
            bonus += 0.01 * level(sl.getServer(), who, skillOf(job.kind()));
            if (be.machineType().tier >= 2) bonus += 0.005 * level(sl.getServer(), who, PROGRAMMING);
        }
        return (float) (1 + Math.min(0.5, bonus));
    }

    /** Level 4: inserts wear 20% less. */
    public static float wear(ProductionMachineBlockEntity be, Job job) {
        UUID who = operator(be);
        if (who == null || !(be.getLevel() instanceof ServerLevel sl) || !Careers.on()) return 1f;
        return level(sl.getServer(), who, skillOf(job.kind())) >= 4 ? 0.8f : 1f;
    }

    /** Level 6: 5%, level 9: 10% chance of one grade better. */
    public static void better(ProductionMachineBlockEntity be, Job job, ItemStack out) {
        UUID who = operator(be);
        if (who == null || !(be.getLevel() instanceof ServerLevel sl) || !Careers.on()) return;
        Integer g = out.get(Machines.GRADE.get());
        int l = level(sl.getServer(), who, skillOf(job.kind()));
        if (g != null && g > 0 && sl.random.nextFloat() < (l >= 9 ? 0.10f : l >= 6 ? 0.05f : 0f)) out.set(Machines.GRADE.get(), g - 1);
    }

    static String nextPerk(int skill, int level) {
        String each = skill == PROGRAMMING ? "+0.5% speed on CNC (tier 2+) per level" : "+1% speed on its machines per level";
        if (level >= MAX) return "Mastered: " + each.replace(" per level", " at 10");
        String next = level < 4 ? "level 4: 20% less insert wear" : level < 6 ? "level 6: 5% chance of one grade better" : level < 9 ? "level 9: 10% chance of one grade better" : "level 10: a master's trophy";
        if (skill == PROGRAMMING) next = level < 10 ? "level 10: a master's trophy" : next;
        return each + "; next perk at " + next;
    }
}
