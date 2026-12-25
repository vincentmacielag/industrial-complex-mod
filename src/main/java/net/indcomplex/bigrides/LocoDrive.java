/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.bigrides;

import net.indcomplex.economy.Bank;
import net.indcomplex.rail.Rail;
import net.indcomplex.rail.RailNet;
import net.indcomplex.rail.Timetable;
import net.indcomplex.rail.TrainEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

import java.util.HashMap;
import java.util.Map;

/**
 * Driving the player's locomotive. The train stays the line's one train on its timetable; the owner only takes over the speed.
 * W/S move the throttle one notch (-1 brake, 0 coast, 1..5), A/D sound the horn, sneak gets off. The automatic speed
 * limit (curves, station stop) always holds: coming in far too fast gets an automatic brake and loses the on-time bonus.
 */
public final class LocoDrive {
    private LocoDrive() {}

    public static final int PAY = 150, BONUS = 50, MIN_LEG = 500;
    static final int WAIT = 500;   // ticks a departure waits for the driver (30 game minutes)
    static final int IDLE = 600;

    static final class Run {
        final ServerPlayer p;
        int notch;
        long nextNotch, hornAt, lastInput, dueSince = -1;
        double driven;
        boolean penalty, unseated;   // unseated: the self check, whose stand-in player cannot mount anything
        Run(ServerPlayer p, long gt) { this.p = p; lastInput = gt; }
    }
    private static final Map<Integer, Run> RUNS = new HashMap<>();   // train id -> the driver's run
    /** what the last arrival paid, for the self check */
    static int lastPay;

    public static void forget() { RUNS.clear(); }

    private static Run run(RailNet.TrainRec r) {
        Run run = RUNS.get(r.id);
        if (run == null) return null;
        boolean seated = run.unseated || !run.p.isRemoved() && run.p.isAlive() && run.p.getVehicle() instanceof TrainEntity e
                && e.getEntityData().get(TrainEntity.TRAIN) == r.id;
        if (!seated || !Bigrides.on()) { RUNS.remove(r.id); return null; }
        return run;
    }

    public static boolean driving(TrainEntity e, Entity p) {
        Run run = RUNS.get(e.getEntityData().get(TrainEntity.TRAIN));
        return run != null && run.p == p && p.getVehicle() == e;
    }

    /** the entity id of the driver, -1 = nobody */
    public static int driverId(TrainEntity e, RailNet.TrainRec r) {
        Run run = run(r);
        return run != null && run.p.getVehicle() == e ? run.p.getId() : -1;
    }

    /** true when this line runs a player's locomotive (drawn in its livery) */
    public static boolean owned(ServerLevel lv, int line) { return Bigrides.on() && LocoData.get(lv).owner(line) != null; }

    /** right-click on a train part; null = not ours, the train's own handling goes on */
    public static InteractionResult interact(TrainEntity e, RailNet.TrainRec r, String car, ServerPlayer sp, InteractionHand h) {
        if (!car.startsWith("LOCO")) return null;
        ServerLevel lv = sp.serverLevel();
        LocoData d = LocoData.get(lv);
        LocoData.Owned o = d.owner(r.line);
        if (driving(e, sp)) return InteractionResult.CONSUME;   // a click from the cab must not pull the emergency brake
        ItemStack held = sp.getItemInHand(h);
        if (held.is(Bigrides.LOCOMOTIVE.get())) {
            if (!Bigrides.on()) return say(sp, Bigrides.OFF);
            if (r.v > 0.5) return say(sp, "Wait for the train to stop.");
            if (o != null) return say(sp, o.owner().equals(sp.getUUID()) ? "Your locomotive already runs this line." : o.name() + "'s locomotive already runs this line.");
            d.set(r.line, fromItem(held, sp.getUUID(), sp.getGameProfile().getName()));
            if (!sp.getAbilities().instabuild) held.shrink(1);
            return say(sp, "Your locomotive now runs this line. Right-click the engine with an empty hand to drive; sneak and right-click to take it back.");
        }
        if (o != null && o.owner().equals(sp.getUUID()) && Bigrides.on() && held.getItem() instanceof DyeItem dye) {
            d.set(r.line, new LocoData.Owned(o.owner(), o.name(), dye.getDyeColor().getId(), o.title()));
            if (!sp.getAbilities().instabuild) held.shrink(1);
            return say(sp, "Painted " + dye.getDyeColor().getName().replace('_', ' ') + ".");
        }
        if (o != null && o.owner().equals(sp.getUUID()) && Bigrides.on() && held.is(Items.NAME_TAG)) {
            Component name = held.get(DataComponents.CUSTOM_NAME);
            if (name == null) return say(sp, "Name the tag on an anvil first.");
            String title = clip(name.getString());
            d.set(r.line, new LocoData.Owned(o.owner(), o.name(), o.paint(), title));
            if (!sp.getAbilities().instabuild) held.shrink(1);
            return say(sp, "Your locomotive is now called " + title + ".");
        }
        if (!held.isEmpty() || h != InteractionHand.MAIN_HAND || o == null || !o.owner().equals(sp.getUUID())) return null;
        if (sp.isSecondaryUseActive()) {
            if (r.v > 0.5) return say(sp, "Wait for the train to stop.");
            d.remove(r.line);
            Run run = RUNS.remove(r.id);
            if (run != null) run.p.stopRiding();
            Bank.give(sp, toItem(o));
            return say(sp, "You took your locomotive off the line.");
        }
        if (!Bigrides.on() || r.v > 0.5 || r.state == RailNet.DISABLED) return null;
        sit(e, r, sp, lv.getGameTime());
        return InteractionResult.CONSUME;
    }

    /** self check only: take the player on as driver without mounting */
    static void seatForCheck(RailNet.TrainRec r, ServerPlayer p, long gt) {
        Run run = new Run(p, gt);
        run.unseated = true;
        RUNS.put(r.id, run);
    }

    static boolean sit(TrainEntity e, RailNet.TrainRec r, ServerPlayer sp, long gt) {
        if (sp.getVehicle() == e && driving(e, sp)) return true;
        sp.stopRiding();
        RUNS.put(r.id, new Run(sp, gt));
        e.getEntityData().set(TrainEntity.DRIVER, sp.getId());
        if (!sp.startRiding(e, true)) { RUNS.remove(r.id); return false; }
        say(sp, "Driver's seat. W faster, S slower or brake, A or D horn, sneak to get off.");
        return true;
    }

    private static String clip(String s) { return s.length() > 18 ? s.substring(0, 18) : s; }

    /** a locomotive taken off a line keeps its paint and name in the item */
    static ItemStack toItem(LocoData.Owned o) {
        ItemStack st = new ItemStack(Bigrides.LOCOMOTIVE.get());
        if (o.paint() >= 0) CustomData.update(DataComponents.CUSTOM_DATA, st, t -> t.putInt("Paint", o.paint()));
        if (!o.title().isEmpty()) st.set(DataComponents.CUSTOM_NAME, Component.literal(o.title()));
        return st;
    }

    static LocoData.Owned fromItem(ItemStack st, java.util.UUID owner, String who) {
        CustomData cd = st.get(DataComponents.CUSTOM_DATA);
        int paint = cd != null && cd.copyTag().contains("Paint") ? cd.copyTag().getInt("Paint") : -1;
        Component name = st.get(DataComponents.CUSTOM_NAME);
        return new LocoData.Owned(owner, who, paint, name == null ? "" : clip(name.getString()));
    }

    private static InteractionResult say(ServerPlayer sp, String s) {
        sp.displayClientMessage(Component.literal(s), true);
        return InteractionResult.CONSUME;
    }

    /** read the driver's keys, once a tick */
    public static void input(ServerLevel lv, RailNet.TrainRec r, long gt) {
        Run run = run(r);
        if (run == null) return;
        ServerPlayer p = run.p;
        if (p.zza > 0.5f || p.zza < -0.5f) {
            if (gt >= run.nextNotch) { run.notch = Math.max(-1, Math.min(5, run.notch + (p.zza > 0 ? 1 : -1))); run.nextNotch = gt + 8; }
            run.lastInput = gt;
        }
        if (Math.abs(p.xxa) > 0.5f && gt >= run.hornAt) {
            run.hornAt = gt + 40; run.lastInput = gt;
            lv.playSound(null, p.getX(), p.getY(), p.getZ(), Rail.HORN.get(), SoundSource.NEUTRAL, 6f, 1f);
        }
        if (r.state == RailNet.DWELL && run.notch < 0) run.notch = 0;
        // standing with the throttle shut and nobody touching anything: the train drives itself again
        if (run.notch <= 0 && r.v < 0.5 && gt - run.lastInput > IDLE && r.state == RailNet.RUN) {
            RUNS.remove(r.id);
            say(p, "Autodrive has taken over.");
        }
    }

    /** a departure that is due: with a driver it waits for the throttle, but not for ever */
    public static boolean letGo(RailNet.TrainRec r, long gt) {
        Run run = run(r);
        if (run == null) return true;
        if (run.dueSince < 0) run.dueSince = gt;
        if (run.notch > 0 || gt - run.dueSince >= WAIT) return true;
        if (gt % 20 == 0) say(run.p, "Time to leave: press W");
        return false;
    }

    public static void departed(RailNet.TrainRec r) {
        Run run = run(r);
        if (run == null) return;
        run.driven = 0; run.penalty = false; run.dueSince = -1;
    }

    /**
     * The speed the driver asks for, never above the automatic one.
     * @param vt automatic target speed @param dec automatic braking @return {target, braking}
     */
    public static double[] control(RailNet.TrainRec r, double vt, double dec, double vmax, double toStation, long gt) {
        Run run = run(r);
        if (run == null) return new double[]{vt, dec};
        double want = run.notch <= 0 ? 0 : run.notch * vmax / 5.0;
        boolean auto = want > vt + 6 && r.v > vt;
        if (auto) run.penalty = true;
        double out = Math.min(vt, want);
        double brake = r.v > vt ? dec : run.notch == 0 ? 0.15 : Math.max(dec, 0.5);
        run.driven += r.v * 0.05;
        if (gt % 10 == 0) say(run.p, (auto ? "AUTO BRAKE  " : "") + "Notch " + run.notch + "  " + Math.round(r.v * 3.6) + " km/h (limit "
                + Math.round(vt * 3.6) + ")  station " + Math.round(Math.max(0, toStation)) + " m");
        return new double[]{out, brake};
    }

    /** end of a leg: pay when the owner drove 90% of it */
    public static void arrived(ServerLevel lv, RailNet.TrainRec r, double leg) {
        lastPay = 0;
        Run run = run(r);
        if (run == null) return;
        run.notch = 0;
        if (leg >= MIN_LEG && run.driven >= 0.9 * leg) {
            boolean onTime = !run.penalty && Timetable.abs(lv) - r.planArrAbs <= Timetable.MARGIN;
            lastPay = PAY + (onTime ? BONUS : 0);
            Bank.deposit(run.p, lastPay, "Driving run");
            run.p.sendSystemMessage(Component.literal("Run complete: $" + lastPay + (onTime ? " (on time)" : run.penalty ? " (no bonus: automatic brake)" : " (late)")));
        }
        run.driven = 0; run.penalty = false;
    }
}
