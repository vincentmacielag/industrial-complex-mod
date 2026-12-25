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
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class SlowTicks {
    private SlowTicks() { }
    private static volatile long start;
    private static volatile boolean running;
    private static volatile Thread server;
    private static int stacks;
    private static int count;
    private static long worst;

    public static void init() {
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, false, ServerTickEvent.Pre.class, e -> {
            start = System.nanoTime(); running = true;
            Thread now = Thread.currentThread();
            if (server != now) { server = now; watch(now); }
        });
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, false, ServerTickEvent.Post.class, e -> {
            running = false;
            if (start == 0) return;
            long ms = (System.nanoTime() - start) / 1_000_000L;
            if (ms < 100) return;
            count++; worst = Math.max(worst, ms);
            IndComplex.LOG.info("perf: slow tick {} ms at tick {} (#{}, worst {} ms)", ms, e.getServer().getTickCount(), count, worst);
        });
    }

    /** At most 60 stacks a server run; a new watcher replaces the old one when the server thread changes (single player: a new world). */
    private static void watch(Thread t) {
        Thread w = new Thread(() -> {
            while (server == t && t.isAlive()) {
                try { Thread.sleep(250); } catch (InterruptedException e) { return; }
                long began = start;
                long ms = (System.nanoTime() - began) / 1_000_000L;
                if (!running || ms < 500 || stacks >= 60) continue;
                StackTraceElement[] st = t.getStackTrace();
                if (!running || began != start || st.length == 0) continue;
                stacks++;
                StringBuilder top = new StringBuilder(), ours = new StringBuilder();
                for (int i = 0; i < st.length && i < 6; i++) top.append(' ').append(frame(st[i]));
                int n = 0;
                for (StackTraceElement f : st) if (f.getClassName().startsWith("net.indcomplex.") && n++ < 8) ours.append(' ').append(frame(f));
                IndComplex.LOG.info("perf: stall {} ms so far; ours:{}; top:{}", ms, n == 0 ? " none" : ours, top);
                try { Thread.sleep(250); } catch (InterruptedException e) { return; }
            }
        }, "indc-stall-watch");
        w.setDaemon(true); w.start();
    }
    private static String frame(StackTraceElement f) {
        String c = f.getClassName();
        return c.substring(c.lastIndexOf('.') + 1) + "." + f.getMethodName() + ":" + f.getLineNumber();
    }
}
