/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

import net.indcomplex.IndComplex;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;

import java.util.*;

public final class Timetable {
    private Timetable() {}
    public static final int DWELL_PLAN = 30, MARGIN = 10, LATE_MAX = 40, FIRST = 360;
    static final int MIN_DWELL_TICKS = 240;            // a late train stays at least 12 s at the platform
    static final double TICK_MIN = 0.06;                // game minutes per tick
    static long lastDay = Long.MIN_VALUE;
    static final Set<Integer> LOGGED = new HashSet<>();

    public static void init(net.neoforged.bus.api.IEventBus modBus) {
        Boards.items();
        TrainsNet.init(modBus);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(Boarding::onLogin);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { lastDay = Long.MIN_VALUE; Boarding.RESTORE.clear(); Boarding.GOT_OFF.clear(); });
    }

    // ------------------------------------------------------------------ clock
    /** game minutes since midnight (0 = 00:00, the world's day time 0 is 06:00) */
    public static double clock(ServerLevel lv) { double t = ((lv.getDayTime() % 24000L) + 24000L) % 24000L; return (t * TICK_MIN + FIRST) % 1440.0; }
    /** continuous game minutes (does not wrap at midnight); /time jumps move it, TrainRec.planArrAbs is shifted with it */
    public static double abs(ServerLevel lv) { return lv.getDayTime() * TICK_MIN; }
    public static String fmt(double min) { int m = (int) Math.floor(((min % 1440) + 1440) % 1440); return String.format("%02d:%02d", m / 60, m % 60); }
    static int up10(double m) { return (int) (Math.ceil(m / 10.0 - 1e-9) * 10); }

    // ------------------------------------------------------------------ the table
    static RailNet.Station st(RailNet n, int id) { return n.stations.get(id); }

    /** Makes the table of a built line (once; stored with the line). */
    static void ensure(RailNet n, RailNet.Line l) {
        if (l.ttCycle > 0 || l.track == null || !l.built) return;
        RailNet.Station a = n.stations.get(l.stA), b = n.stations.get(l.stB);
        if (a == null || b == null) return;
        double len = TrainPose.totalLength(TrainManager.CONSIST);
        double ab = simRun(l.track, a.s, b.s, 1, len, l.vmax), ba = simRun(l.track, b.s, a.s, -1, len, l.vmax);
        double game = Math.max(ab, ba) * 1.2;                     // real seconds -> game minutes
        int leg = up10(game + MARGIN), half = leg + DWELL_PLAN, cycle = 2 * half;
        l.ttRun = (int) Math.round(game);   // arrival on the board = real run time
        l.ttCycle = cycle; l.ttK = Math.max(1, 1440 / cycle); l.ttT0 = FIRST + 10 * (l.id % 4);
        int fr = 1; if (l.ttK >= 2) fr |= 1 << (l.ttK / 2);       // freight: the first trip and the one in the middle of the day
        l.ttFreight = fr;
        n.setDirty();
        IndComplex.LOG.info("[trains] timetable line {} '{}': run A>B {} s, B>A {} s = {} game min -> cycle {} min, {} trips a day, A leaves {} then every {} min, B {} min later, freight trips mask {}",
                l.id, l.name, (int) ab, (int) ba, (int) game, cycle, l.ttK, fmt(l.ttT0), cycle, half, Integer.toBinaryString(fr));
    }

    /** Seconds a train needs from rest at s0 to a stop at s1: the same rules as TrainManager.sim, without obstacles. */
    static double simRun(Track tr, double s0, double s1, int dir, double len, double lineMax) {
        double vmax = Math.min(24, lineMax); float[] lim = tr.limits((float) vmax);
        double sc = s0, v = 0, t = 0;
        while (t < 6000) {
            double dRem = (s1 - sc) * dir;
            double vt = Math.min(vmax, Math.sqrt(Math.max(0, 2 * 0.7 * (dRem - 0.3))));
            double sl = sc + dir * len / 2; int li = (int) Math.max(0, Math.min(tr.n - 1, Math.round(sl)));
            vt = Math.min(vt, lim[li]);
            if (v < vt) v = Math.min(vt, v + TrainManager.ACC * TrainManager.DT); else v = Math.max(vt, v - TrainManager.SERVICE * TrainManager.DT);
            sc += dir * v * TrainManager.DT; t += TrainManager.DT;
            if (dRem < 0.5 && v < 0.4) break;
            if (dRem < -2) break;
        }
        return t;
    }

    public static int depMin(RailNet.Line l, boolean atA, int k) { return (l.ttT0 + k * l.ttCycle + (atA ? 0 : l.ttCycle / 2)) % 1440; }
    public static boolean isFreight(RailNet.Line l, int k) { return k >= 0 && k < 32 && (l.ttFreight >> k & 1) != 0; }

    /** next slot of a terminal: trip number and minutes from now (negative = the slot was a moment ago and the train is late) */
    record Next(int k, double off) {}
    static Next next(RailNet.Line l, boolean atA, double now) {
        Next best = null;
        for (int k = 0; k < Math.max(1, l.ttK); k++) {
            double off = ((depMin(l, atA, k) - now + 720 + 2880) % 1440) - 720;
            if (off >= -LATE_MAX && (best == null || off < best.off)) best = new Next(k, off);
        }
        if (best == null) for (int k = 0; k < Math.max(1, l.ttK); k++) {
            double off = ((depMin(l, atA, k) - now) % 1440 + 1440) % 1440;
            if (best == null || off < best.off) best = new Next(k, off);
        }
        return best;
    }

    // ------------------------------------------------------------------ hooks from TrainManager
    static boolean mayDepart(ServerLevel lv, RailNet n, RailNet.Line line, RailNet.TrainRec r, RailNet.Station sa, RailNet.Station sb, long gt) {
        ensure(n, line);
        if (line.ttCycle <= 0) return false;
        if (r.arrTick > 0 && gt - r.arrTick < MIN_DWELL_TICKS) return false;
        boolean atA = r.sc < (sa.s + sb.s) / 2;
        Next nx = next(line, atA, clock(lv));
        if (nx.off > 0) return false;
        r.svcK = nx.k; r.freightSvc = isFreight(line, nx.k); r.lateMin = Math.max(0, -nx.off);
        return true;
    }

    static void departed(ServerLevel lv, RailNet n, RailNet.Line line, RailNet.TrainRec r, RailNet.Station from, RailNet.Station to) {
        double run = line.ttRun;
        r.planArrAbs = abs(lv) - r.lateMin + run; r.announcedArr = false;
        String log = String.format("[trains] DEP line %d train %d %s -> %s trip %d%s planned %s actual %s late %.1f min (clock %s)", line.id, r.id, from.name, to.name, r.svcK,
                r.freightSvc ? " FREIGHT" : "", fmt(clock(lv) - r.lateMin), fmt(clock(lv)), r.lateMin, fmt(clock(lv)));
        IndComplex.LOG.info(log);
        announce(lv, from, Component.literal("Platform 1: the " + fmt(clock(lv) - r.lateMin) + " " + (r.freightSvc ? "freight and passenger train" : "passenger train") + " to " + to.name + " is leaving. Doors closing."), true);
        Trains.onDeparted(lv, n, line, r, from);
    }

    static void arrived(ServerLevel lv, RailNet n, RailNet.Line line, RailNet.TrainRec r, RailNet.Station here, long gt) {
        r.arrTick = gt;
        double delay = abs(lv) - r.planArrAbs;
        if (r.planArrAbs <= 0) delay = 0;
        r.lateMin = Math.max(0, delay);
        IndComplex.LOG.info(String.format("[trains] ARR line %d train %d at %s planned %s actual %s delay %.1f min (clock %s)", line.id, r.id, here.name, fmt(r.planArrAbs + FIRST), fmt(abs(lv) + FIRST), delay, fmt(clock(lv))));
        if (!r.announcedArr) {
            r.announcedArr = true;
            RailNet.Station other = Desks.other(n, here);
            announce(lv, here, Component.literal("Platform 1: the train from " + (other == null ? "the line" : other.name) + " has arrived. Boarding now."), false);
        }
        Trains.onArrived(lv, n, line, r, here);
    }

    /** chat line + chime for everybody within 40 blocks of the platform */
    static void announce(ServerLevel lv, RailNet.Station s, Component text, boolean horn) {
        Component msg = Component.literal("[" + s.name + "] ").withStyle(ChatFormatting.YELLOW).append(text.copy().withStyle(ChatFormatting.WHITE));
        boolean any = false;
        for (ServerPlayer p : lv.players()) if (Math.hypot(p.getX() - s.x, p.getZ() - s.z) <= 40 && Math.abs(p.getY() - s.y) < 30) { p.sendSystemMessage(msg); any = true; }
        if (any || true) lv.playSound(null, s.x + 0.5, s.y + 3, s.z + 0.5, Rail.BELL.get(), SoundSource.NEUTRAL, 1.6f, horn ? 0.8f : 1.2f);
    }

    // ------------------------------------------------------------------ per tick (called from TrainManager.tick)
    static long costNs, costMax, costTicks;
    static void tick(ServerLevel lv, RailNet n, long gt) {
        long t0 = System.nanoTime();
        tick0(lv, n, gt);
        long dt = System.nanoTime() - t0; costNs += dt; costTicks++; if (dt > costMax) costMax = dt;
        if (costTicks >= 6000) { IndComplex.LOG.info("[trains] cost of the timetable code over {} ticks: avg {} us, worst {} us, {} lines", costTicks, costNs / costTicks / 1000, costMax / 1000, n.lines.size()); costNs = 0; costMax = 0; costTicks = 0; }
    }
    static void tick0(ServerLevel lv, RailNet n, long gt) {
        long d = lv.getDayTime();
        if (lastDay != Long.MIN_VALUE && Math.abs(d - lastDay) > 100) {      // /time set, /time add, sleeping: running trains keep their place in the table
            double shift = (d - lastDay) * TICK_MIN;
            for (RailNet.TrainRec r : n.trains.values()) if (r.state != RailNet.DWELL) r.planArrAbs += shift;
            IndComplex.LOG.info("[trains] clock jump of {} game min; running trains keep their schedule", (int) shift);
        }
        lastDay = d;
        if (gt % 40 == 3) for (RailNet.Line l : n.lines.values()) ensure(n, l);
        if (gt % 200 == 7) { boolean run = false; for (RailNet.TrainRec r : n.trains.values()) if (r.state != RailNet.DWELL) run = true; if (run) n.setDirty(); }   // positions survive a restart
        if (gt % 10 == 0) Boarding.tick(lv, n, gt);
        if (gt % 20 == 5) { Boards.tick(lv, n, gt); Reminders.tick(lv, gt); }
    }

    // ------------------------------------------------------------------ what the board and the Tablet show
    public record Row(int lineId, int k, int minute, String dest, int plat, String status, int colour, double offMin, boolean freight, int stationId, int toStationId) {}
    public static final int OK = 0, BOARDING = 1, LATE = 2;

    /** all lines that end at the station (the spawn station may have several) */
    static List<RailNet.Line> linesOf(RailNet n, RailNet.Station s) {
        List<RailNet.Line> out = new ArrayList<>();
        for (RailNet.Line l : n.lines.values()) if ((l.stA == s.id || l.stB == s.id) && l.built && l.track != null) out.add(l);
        return out;
    }

    public static List<Row> rows(ServerLevel lv, RailNet n, RailNet.Station s, int count) {
        double now = clock(lv);
        List<Row> out = new ArrayList<>();
        for (RailNet.Line l : linesOf(n, s)) {
            ensure(n, l);
            if (l.ttCycle <= 0) continue;
            boolean atA = l.stA == s.id;
            RailNet.Station to = n.stations.get(atA ? l.stB : l.stA);
            RailNet.TrainRec t = Desks.trainOf(n, l);
            Next nx = next(l, atA, now);
            for (int i = 0; i < count; i++) {
                int idx = (nx.k + i) % l.ttK; int laps = (nx.k + i) / l.ttK;
                double off = nx.off + (depMin(l, atA, idx) - depMin(l, atA, nx.k)) + laps * 1440.0;
                if (i > 0) off = nx.off + (((depMin(l, atA, idx) - depMin(l, atA, nx.k)) % 1440) + 1440) % 1440 + laps * 1440.0;
                String status = "On time"; int col = OK;
                if (i == 0 && t != null) {
                    double delay = delayOf(lv, n, l, t, s, atA, off);
                    boolean here = t.state == RailNet.DWELL && Math.abs(t.sc - s.s) < 4;
                    if (here) {
                        if (off <= -10) { status = "Delayed " + (int) (Math.ceil(-off / 5) * 5) + " min"; col = LATE; }
                        else if (off <= 0.5) { status = "Departing"; col = BOARDING; }
                        else { status = "Boarding"; col = BOARDING; }
                    } else if (delay >= 5) { status = "Delayed " + (int) (Math.ceil(delay / 5) * 5) + " min"; col = LATE; }
                    else if (t.state == RailNet.DISABLED || t.state == RailNet.HELD) { status = "Delayed 10 min"; col = LATE; }
                }
                out.add(new Row(l.id, idx, depMin(l, atA, idx), to == null ? "?" : to.name, 1, status, col, off, isFreight(l, idx), s.id, to == null ? -1 : to.id));
            }
        }
        out.sort(Comparator.comparingDouble(Row::offMin));
        return out.size() > count ? new ArrayList<>(out.subList(0, count)) : out;
    }

    /** minutes the next departure of the station will be late: the train is not here yet, or it is late leaving the other end */
    static double delayOf(ServerLevel lv, RailNet n, RailNet.Line l, RailNet.TrainRec t, RailNet.Station s, boolean atA, double off) {
        RailNet.Station sa = n.stations.get(l.stA), sb = n.stations.get(l.stB);
        if (sa == null || sb == null || l.track == null) return 0;
        double here = s.s;
        if (t.state == RailNet.DWELL) {
            if (Math.abs(t.sc - here) < 4) return Math.max(0, -off);
            // waiting at the other end: it leaves there at its slot (or late), runs ttRun, stands MIN_DWELL
            boolean otherA = !atA;
            Next o = next(l, otherA, clock(lv));
            double leave = Math.max(0, o.off), ready = leave + l.ttRun + 12;
            return Math.max(0, ready - off);
        }
        double dRem = Math.abs(here - t.sc);
        if ((t.dir > 0) != (here > t.sc)) return 0;                  // running away from this station
        double eta = dRem / Math.max(8, Math.min(18, t.v + 6)) * 1.2;   // game minutes
        double ready = eta + 12;
        return Math.max(0, ready - off);
    }
}
