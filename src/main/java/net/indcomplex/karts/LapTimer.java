/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.karts;

import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

/**
 * Times karts on the server. Every tick the path from the last position to the new one is walked; driving onto a
 * timing strip that belongs to a gate counts as crossing that gate.
 */
public final class LapTimer {
    private LapTimer() {}

    /** one driver in one kart */
    static final class Run {
        double top = 0.55;   // fastest the vehicle can go, for the too-fast rule
        UUID kart;
        Vec3 last;
        String track, onGate;
        LapRules rules;
        TrackData.Track on;
        int rev;
        long wall0, game0;
    }

    private record Gate(String track, int index) {}

    private static final Map<UUID, Run> RUNS = new HashMap<>();
    private static Map<String, Gate> strips = new HashMap<>();
    private static TrackData built;
    private static int builtLayout = -1;

    private static String at(String dim, long pos) { return dim + "@" + pos; }

    private static Map<String, Gate> strips(TrackData d) {
        if (d == built && d.layout == builtLayout) return strips;
        Map<String, Gate> m = new HashMap<>();
        for (TrackData.Track t : d.all()) {
            if (!t.active) continue;
            for (int i = 0; i < t.gates.size(); i++)
                for (long p : t.gates.get(i)) m.put(at(t.dim, p), new Gate(TrackData.key(t.dim, t.board), i));
        }
        strips = m; built = d; builtLayout = d.layout;
        return m;
    }

    /** is this strip part of a gate already? */
    static boolean taken(TrackData d, String dim, BlockPos p) { return strips(d).containsKey(at(dim, p.asLong())); }

    static void tick(ServerTickEvent.Post e) {
        if (!Karts.on()) { RUNS.clear(); return; }
        MinecraftServer s = e.getServer();
        TrackData data = null;
        Set<UUID> seen = new HashSet<>();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            VehicleBase kart = Karts.driven(p);
            if (kart == null) continue;
            seen.add(p.getUUID());
            if (data == null) data = TrackData.get(s);
            Run r = RUNS.computeIfAbsent(p.getUUID(), k -> new Run());
            if (!kart.getUUID().equals(r.kart)) { r.kart = kart.getUUID(); r.last = null; r.rules = null; r.track = null; r.onGate = null; }
            r.top = Math.max(0.55, net.indcomplex.rides.Rides.topSpeed(kart));
            step(data, (ServerLevel) p.level(), r, kart.position(), System.currentTimeMillis(), s.overworld().getGameTime(), p, vehicleId(kart));
            if (r.rules != null && r.rules.next > 0 && r.rules.valid && p.tickCount % 4 == 0) {
                TrackData.Track t = data.track(r.track);
                long best = t == null ? 0 : t.bestOf(vehicleId(kart));
                p.displayClientMessage(Component.literal("Lap " + (r.rules.laps + 1) + "   "
                        + LapRules.time(elapsed(r, System.currentTimeMillis(), s.overworld().getGameTime()))
                        + (best > 0 ? "   record " + LapRules.time(best) : "")), true);
            }
        }
        if (RUNS.size() > seen.size()) RUNS.keySet().retainAll(seen);   // got out: the lap is over
    }

    public static long testLap(ServerLevel level, java.util.List<Vec3> path, long[] millis, String vehicle, double top) {
        TrackData data = TrackData.get(level.getServer());
        Run r = new Run();
        r.top = top;
        for (int i = 0; i < path.size(); i++) step(data, level, r, path.get(i), millis[i], 0, null, vehicle);
        return r.rules == null || r.rules.laps == 0 ? 0 : r.rules.lastLap;   // a refused lap keeps its time but is not counted
    }

    static String vehicleId(VehicleBase v) { return BuiltInRegistries.ITEM.getKey(v.vehicleItem()).toString(); }

    /**
     * The time of the running lap in the rules' own clock: the longer of real time and game time, so a lagging
     * server can never give anyone a faster lap.
     */
    private static long elapsed(Run r, long wall, long game) {
        return Math.max(wall - r.wall0, (game - r.game0) * 50);
    }

    /** moves a run to its new position; also used by the self check, which gives its own times and no player */
    static LapRules.Event step(TrackData data, ServerLevel level, Run r, Vec3 to, long wall, long game, ServerPlayer p, String vehicle) {
        Vec3 from = r.last;
        r.last = to;
        if (from == null) return LapRules.Event.NONE;
        double dist = from.distanceTo(to);
        if (dist > 12) { r.rules = null; r.track = null; r.onGate = null; return LapRules.Event.NONE; }   // moved there, not driven
        if (r.track != null && (data.track(r.track) != r.on || r.on.rev != r.rev)) { r.rules = null; r.track = null; }
        Map<String, Gate> m = strips(data);
        if (m.isEmpty()) return LapRules.Event.NONE;
        String dim = level.dimension().location().toString();
        int n = Math.max(1, (int) Math.ceil(dist / 0.2));
        LapRules.Event out = LapRules.Event.NONE;
        for (int i = 1; i <= n; i++) {
            Vec3 q = from.lerp(to, i / (double) n);
            BlockPos cell = BlockPos.containing(q.x, q.y + 0.1, q.z);
            Gate g = m.get(at(dim, cell.asLong()));
            if (g == null) g = m.get(at(dim, cell.below().asLong()));   // cresting a step
            if (g != null && !level.getBlockState(cell).is(Karts.STRIP.get()) && !level.getBlockState(cell.below()).is(Karts.STRIP.get())) g = null;
            String id = g == null ? null : g.track() + "#" + g.index();
            if (Objects.equals(id, r.onGate)) continue;
            r.onGate = id;
            if (g == null) continue;
            TrackData.Track t = data.track(g.track());
            if (t == null) continue;
            if (!g.track().equals(r.track)) {
                if (g.index() != 0) continue;   // another track's checkpoint means nothing until its start line
                r.track = g.track();
                r.on = t;
                r.rev = t.rev;
                r.rules = new LapRules(t.gates.size(), Math.round(t.loopLength() / (r.top * 1.15) * 50)    );
            }
            // when in this tick the line was reached
            long back = Math.round((1 - i / (double) n) * 50);
            long now = r.rules.next > 0 ? r.rules.startedAt + elapsed(r, wall - back, game) : wall - back;
            LapRules.Event ev = r.rules.cross(g.index(), now);
            if (g.index() == 0) { r.wall0 = wall - back; r.game0 = game; }
            if (ev != LapRules.Event.NONE) { out = ev; tell(data, level, t, r, ev, g.index(), p, vehicle, wall - back, game); }
        }
        return out;
    }

    private static void tell(TrackData data, ServerLevel level, TrackData.Track t, Run r, LapRules.Event ev, int gate,
                             ServerPlayer p, String vehicle, long wall, long game) {
        if (ev == LapRules.Event.FINISHED) {
            long lap = r.rules.lastLap;
            long had = t.bestOf(vehicle);
            UUID who = p == null ? new UUID(0, 0) : p.getUUID();
            boolean top = t.record(vehicle, who, p == null ? "Test driver" : p.getGameProfile().getName(), lap);
            data.setDirty();
            TimingBoardBlockEntity.refresh(level.getServer(), t);
            if (p == null) return;
            String diff = had > 0 ? "   " + (lap < had ? "-" : "+") + String.format("%.2f", Math.abs(lap - had) / 1000.0) : "";
            p.sendSystemMessage(Component.literal((top ? "New track record! " : "Lap ") + LapRules.time(lap) + diff)
                    .withStyle(top ? ChatFormatting.GOLD : ChatFormatting.WHITE));
            level.playSound(null, p.blockPosition(), top ? SoundEvents.PLAYER_LEVELUP : SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, 0.7f, 1.2f);
            return;
        }
        if (p == null) return;
        switch (ev) {
            case STARTED -> level.playSound(null, p.blockPosition(), SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 0.6f, 1.6f);
            case SPLIT -> level.playSound(null, p.blockPosition(), SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.PLAYERS, 0.6f, 1.4f);
            case MISSED -> p.sendSystemMessage(Component.literal("Lap not counted: a checkpoint was missed").withStyle(ChatFormatting.RED));
            case TOO_FAST -> p.sendSystemMessage(Component.literal("Lap not counted: too fast to be a full lap").withStyle(ChatFormatting.RED));
            default -> {}
        }
    }
}
