/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.manage;

import net.indcomplex.arms.ArmsData;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.factions.Embassy;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.space.contracts.Payouts;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * No reputation lost by being offline: while the owner side of an account is away, the time left on what it accepted stands still.
 * The deadlines themselves are moved on by the server time that passed (and saved with their jobs), so restarts change nothing.
 * Offers and bids nobody won are not touched.
 */
public final class AwayClock {
    private AwayClock() {}
    private static final long EVERY = 20, AFTER_LOGIN = 12_000;   // 10 real minutes
    /** Set only by the self-checks: these persons count as online. */
    public static final Set<UUID> forceOnline = new HashSet<>();

    public static boolean on() { return Lanes.on("awayclock"); }

    private static boolean away(MinecraftServer s, UUID who, String account) {
        return !forceOnline.contains(who) && (account == null || Roster.api.boss(s, account) == null);
    }

    static void init() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Pre e) -> {
            if (e.getServer().getTickCount() % EVERY == 1 && on()) step(e.getServer(), e.getServer().overworld().getGameTime(), net.indcomplex.core.Days.of(e.getServer().overworld()));
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && !(p instanceof FakePlayer) && on()) {
                String text = login(p.server, p.getUUID(), p.server.overworld().getGameTime(), p.server.overworld().getDayTime());
                if (!text.isEmpty()) p.sendSystemMessage(Component.literal(text));
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && !(p instanceof FakePlayer) && on()) Embassy.closeDays(p);
        });
    }

    private static void pauseOwn(MinecraftServer s, OfflineData d, UUID u, long dt) { if (away(s, u, "p:" + u)) d.paused.merge(u, dt, Long::sum); }
    /** For /indc check, by name: one account's time away, with nobody else's deadlines moved. */
    private static void checkPause(MinecraftServer s, UUID u, long dt) { pauseOwn(s, OfflineData.get(s), u, dt); }
    /** For /indc check, by name: drops what a check left for its own account. */
    private static void checkForget(MinecraftServer s, UUID u) {
        OfflineData d = OfflineData.get(s);
        d.known.remove(u);
        d.paused.remove(u);
        d.waited.remove(u);
        d.setDirty();
    }

    /** Moves every accepted job of an away owner on by the time since the last call. */
    static void step(MinecraftServer s, long now, long day) {
        OfflineData d = OfflineData.get(s);
        boolean first = d.clockAt == Long.MIN_VALUE;
        long dt = first ? 0 : Math.max(0, now - d.clockAt), days = first ? 0 : Math.max(0, day - d.dayAt);
        d.clockAt = now;
        d.dayAt = day;
        d.setDirty();
        if (first) for (var p : net.indcomplex.economy.EconData.get(s).bal.keySet()) d.known.add(p);

        ManageData m = ManageData.get(s);
        ContractBoard b = ContractBoard.get(s);
        for (var c : b.contracts) {
            if (c.state != ContractBoard.S_AWARDED || c.winner == null) continue;
            if (!away(s, c.winner, m.contracts.getOrDefault(c.id, "p:" + c.winner))) continue;
            long to = Math.max(c.deliverBy + dt, now + 2 * EVERY);
            if (to == c.deliverBy) continue;
            c.deliverBy = to;
            b.setDirty();
            OrderManager.get(s).deadlineMoved(c.id, to);
            waited(d, c.winner, "c:" + c.id);
        }
        var arms = ArmsData.get(s);
        for (var e : arms.players.entrySet()) {
            if (!away(s, e.getKey(), "p:" + e.getKey())) continue;
            for (var r : e.getValue().active) {
                r.deadline = Math.max(r.deadline + dt, now + 2 * EVERY);
                arms.setDirty();
                waited(d, e.getKey(), "a:" + r.key);
            }
        }
        CargoData cargo = CargoData.get(s);
        for (var j : cargo.jobs.values()) {
            UUID who = Away.owner(s, Away.ofCargo(j.account));
            if (who == null || !away(s, who, Away.ofCargo(j.account))) continue;
            j.due += dt;
            cargo.setDirty();
            waited(d, who, "f:" + j.id);
        }
        Payouts.eachTaken(s, (who, job, key) -> {
            if (!away(s, who, "p:" + who)) return false;
            job.putLong("awayTicks", job.getLong("awayTicks") + dt);
            waited(d, who, "s:" + key);
            return true;
        });
        // things that carry their own deadline (delivery crates) read this total
        for (UUID u : d.known) pauseOwn(s, d, u, dt);
        for (UUID u : Embassy.signed(s)) {
            if (!away(s, u, "p:" + u)) continue;
            if (first) Embassy.fresh(s, u, day);
            else if (days > 0) Embassy.later(s, u, days);
            waited(d, u, "e:" + u);
        }
    }

    private static void waited(OfflineData d, UUID who, String job) {
        d.waited.computeIfAbsent(who, k -> new HashSet<>()).add(job);
    }

    /** Ten real minutes on each job, once per job; returns the one sentence for the login ("" = nothing waited). */
    static String login(MinecraftServer s, UUID who, long now, long dayTime) {
        OfflineData d = OfflineData.get(s);
        d.known.add(who);
        d.setDirty();
        Set<String> jobs = d.waited.remove(who);
        if (jobs == null) return "";
        long min = now + AFTER_LOGIN;
        ContractBoard b = ContractBoard.get(s);
        var arms = ArmsData.get(s).players.get(who);
        for (String key : jobs) {
            String id = key.substring(2);
            if (key.startsWith("c:")) {
                var c = b.find(Integer.parseInt(id));
                if (c != null && c.state == ContractBoard.S_AWARDED && c.deliverBy < min && d.floored.add(key)) {
                    c.deliverBy = min;
                    b.setDirty();
                    OrderManager.get(s).deadlineMoved(c.id, min);
                }
            } else if (key.startsWith("a:") && arms != null) {
                for (var r : arms.active) if (r.key.equals(id) && r.deadline < min && d.floored.add(key)) { r.deadline = min; ArmsData.get(s).setDirty(); }
            } else if (key.startsWith("f:")) {
                var j = CargoData.get(s).jobs.get(Integer.parseInt(id));
                if (j != null && j.due < min && d.floored.add(key)) { j.due = min; CargoData.get(s).setDirty(); }
            }
        }
        Payouts.eachTaken(s, (by, job, key) -> {
            if (!by.equals(who) || !jobs.contains("s:" + key)) return false;
            long end = (job.getLong("acceptedDay") + Payouts.expireDays()) * ContractBoard.DAY + job.getLong("awayTicks");
            if (end >= min || !d.floored.add("s:" + key)) return false;
            job.putLong("awayTicks", job.getLong("awayTicks") + min - end);
            return true;
        });
        if (jobs.contains("e:" + who) && dayTime % 24000 > 24000 - AFTER_LOGIN) Embassy.later(s, who, 1);
        long n = jobs.stream().filter(k -> !k.startsWith("e:")).count() + Embassy.count(s, who);
        return n == 0 ? "" : n + (n == 1 ? " job" : " jobs") + " waited while you were away: no time ran on " + (n == 1 ? "it." : "them.");
    }

    /** How long this person's own carried deadlines have stood still, over all time. */
    public static long paused(MinecraftServer s, UUID who) { return OfflineData.get(s).paused.getOrDefault(who, 0L); }

    /** For a deadline another module keeps: call when it is set and save the answer with it, then ask due(). */
    public static long mark(MinecraftServer s, UUID who) {
        OfflineData d = OfflineData.get(s);
        d.known.add(who);
        d.setDirty();
        return paused(s, who);
    }
    /** The deadline moved on by the time its owner was away; mark < 0 (saved before this) = as it was. */
    public static long due(MinecraftServer s, UUID who, long deadline, long mark) {
        return mark < 0 ? deadline : deadline + Math.max(0, paused(s, who) - mark);
    }
    public static void mark(MinecraftServer s, UUID who, net.minecraft.nbt.CompoundTag job) { job.putUUID("who", who); job.putLong("paused", mark(s, who)); }
    public static long due(MinecraftServer s, net.minecraft.nbt.CompoundTag job) {
        return job.hasUUID("who") ? due(s, job.getUUID("who"), job.getLong("dl"), job.getLong("paused")) : job.getLong("dl");
    }

    /** Marks a new delivery crate with what had stood still when it was made. */
    public static void stamp(ServerPlayer p, CompoundTag crate) {
        OfflineData d = OfflineData.get(p.server);
        d.known.add(p.getUUID());
        d.setDirty();
        crate.putLong("paused", paused(p.server, p.getUUID()));
    }

    /** The deadline written on a crate, moved on by the time its owner was away since it was made. */
    public static long crateDeadline(ServerPlayer p, CompoundTag crate) {
        return crate.getLong("deadline") + Math.max(0, paused(p.server, p.getUUID()) - crate.getLong("paused"));
    }
}
