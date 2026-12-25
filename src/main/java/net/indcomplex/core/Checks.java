/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.core;

import net.indcomplex.IndComplex;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import com.mojang.brigadier.arguments.StringArgumentType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Checks {
    private Checks() {}

    public interface Check { void run(Report r) throws Exception; }

    private static final Map<String, Check> ALL = new LinkedHashMap<>();
    private static final List<Report> RUNNING = new ArrayList<>();
    private static final int LIMIT = 20 * 60 * 10;

    private static Deque<String> queue;
    private static Report current;
    private static int allFails;

    public static void add(String lane, Check c) { ALL.put(lane, c); }

    private static int start(MinecraftServer server, String lane) {
        Report r = new Report(server, lane);
        Check k = ALL.get(lane);
        if (k == null) { r.check("no check is registered for this lane", false); r.done(); return 0; }
        RUNNING.add(r);
        current = r;
        r.guard("the check ran without an error", k);
        return 1;
    }

    private static int startAll(MinecraftServer server) {
        if (queue != null && current != null && current.server == server) {
            IndComplex.LOG.info("CHECK all is already running");
            return 0;
        }
        queue = new ArrayDeque<>(ALL.keySet());
        current = null;
        allFails = 0;
        return 1;
    }

    private static void next(MinecraftServer server) {
        if (queue == null || current != null && !current.over && current.server == server) return;
        if (current != null) allFails += current.fails;
        current = null;
        String lane = queue.poll();
        if (lane == null) {
            IndComplex.LOG.info("CHECK all DONE {}", allFails);
            queue = null;
        } else if (!Lanes.on(lane)) {
            IndComplex.LOG.info("CHECK {} PASS switched off on this server, not run", lane);
        } else start(server, lane);
    }

    public static final class Report {
        public final MinecraftServer server;
        public final String lane;
        private final List<long[]> when = new ArrayList<>();
        private final List<Runnable> then = new ArrayList<>();
        private int fails;
        private long age;
        private boolean over;
        private long limit = LIMIT;
        public void limit(int ticks) { limit = ticks; }

        private Report(MinecraftServer server, String lane) { this.server = server; this.lane = lane; }

        public boolean check(String point, boolean ok) { return check(point, ok, ""); }

        /** info is printed only on a fail. */
        public boolean check(String point, boolean ok, Object info) {
            if (!ok) fails++;
            IndComplex.LOG.info("CHECK {} {} {}", lane, ok ? "PASS" : "FAIL", ok || String.valueOf(info).isEmpty() ? point : point + " [" + info + "]");
            return ok;
        }

        public void after(int ticks, Runnable r) { when.add(new long[]{age + Math.max(1, ticks)}); then.add(r); }

        public void done() {
            if (over) return;
            over = true;
            IndComplex.LOG.info("CHECK {} DONE {}", lane, fails);
        }

        private void guard(String point, Check c) {
            try { c.run(this); }
            catch (Throwable t) {
                IndComplex.LOG.error("check {} threw", lane, t);
                check(point, false, t);
                done();
            }
        }
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> e.getDispatcher().register(
                Commands.literal("indc").requires(s -> s.hasPermission(2)).then(Commands.literal("check")
                        .then(Commands.argument("lane", StringArgumentType.word()).executes(c -> {
                            String lane = StringArgumentType.getString(c, "lane");
                            MinecraftServer server = c.getSource().getServer();
                            if (lane.equals("all")) return startAll(server);
                            if (queue != null && current != null && current.server == server) {
                                IndComplex.LOG.info("CHECK all is running: try {} when it is done", lane);
                                return 0;
                            }
                            return start(server, lane);
                        })))));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            next(e.getServer());
            if (RUNNING.isEmpty()) return;
            for (Report r : List.copyOf(RUNNING)) {
                if (r.server != e.getServer()) { RUNNING.remove(r); continue; }
                r.age++;
                for (int i = 0; i < r.when.size() && !r.over; i++) {
                    if (r.when.get(i)[0] > r.age) continue;
                    r.when.remove(i);
                    Runnable next = r.then.remove(i--);
                    r.guard("a later step ran without an error", x -> next.run());
                }
                if (!r.over && r.age > r.limit) { r.check("finished within 10 minutes", false); r.done(); }
                if (r.over) RUNNING.remove(r);
            }
        });
    }
}
