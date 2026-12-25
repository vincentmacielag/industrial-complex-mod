/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.flight;

import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Machines;
import net.indcomplex.space.Kits;
import net.indcomplex.space.Vehicle;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * The one risk model. The odds are worked out from the vehicle and shown before GO; the result is drawn from a saved seed
 * at launch and stays on the server until it happens. The Cricket hopper always lands.
 */
public final class Outcome {
    private Outcome() {}

    /** grade: worst rocket engine, 0 = A, 1 = B, 2 = C. */
    public record Odds(boolean heron, int grade, boolean staticFired, boolean serviced, boolean thunder, int goodLandings, int tech) {
        public Odds(boolean heron, int grade, boolean staticFired, boolean serviced, boolean thunder, int goodLandings) {
            this(heron, grade, staticFired, serviced, thunder, goodLandings, 0);
        }
        public double landing() {
            if (!heron) return 1;
            double p = 0.97;
            if (grade == 1) p -= 0.02;
            if (grade >= 2) p -= 0.10;
            if (!staticFired) p -= 0.15;
            if (!serviced) p -= 0.10;
            if (thunder) p -= 0.08;
            p += 0.005 * Math.min(5, goodLandings);
            if ((tech & THROTTLE) != 0) p += 0.015;
            if ((tech & (LEGS | SHIELD)) != 0) p += (1 - Math.min(1, p)) * 0.5;
            return Math.max(0.05, Math.min(tech == 0 ? 0.98 : 0.99, p));
        }
        public double engineFailure() {
            if (!heron) return 0;
            return ((grade >= 2 ? 0.05 : 0) + (staticFired ? 0 : 0.05)) * ((tech & THROTTLE) != 0 ? 0.5 : 1);
        }
        /** Every part of the number, in plain words, for the screen before GO. */
        public List<String> lines() {
            List<String> l = new ArrayList<>();
            if (!heron) { l.add("The Cricket is a test hopper: it always lands."); return l; }
            l.add("Booster landing chance: " + pct(landing()) + " (a perfect one starts at 97%).");
            if (grade == 1) l.add("  -2%: your worst rocket engine is grade B.");
            if (grade >= 2) l.add("  -10%: a rocket engine is grade C. Swap it for a better one next build.");
            if (!staticFired) l.add("  -15%: no static fire. Press Static fire on the mount first.");
            if (!serviced) l.add("  -10%: not serviced since the last flight. Press Service on the mount.");
            if (thunder) l.add("  -8%: thunderstorm. Wait for it to pass.");
            if (goodLandings > 0) l.add("  +" + pct(0.005 * Math.min(5, goodLandings)) + ": this booster has landed " + goodLandings + " times.");
            l.addAll(research(tech));
            if (engineFailure() > 0) l.add("Chance of an engine failure that ends the flight: " + pct(engineFailure())
                    + " (about 4 in 10 of those shut down on the pad and nothing is lost).");
            return l;
        }
    }
    /** Bits of Odds.tech. */
    public static final int THROTTLE = 1, LEGS = 2, SHIELD = 4;
    static int tech(MinecraftServer s, String owner, boolean ship) {
        return (net.indcomplex.progress.Effects.ofKey(s, owner, "r2") ? THROTTLE : 0)
                | (net.indcomplex.progress.Effects.ofKey(s, owner, ship ? "r3b" : "r3") ? ship ? SHIELD : LEGS : 0);
    }
    static List<String> research(int tech) {
        List<String> l = new ArrayList<>();
        if ((tech & THROTTLE) != 0) l.add("  Research, throttling engines: +1.5%, engine failures halved.");
        if ((tech & LEGS) != 0) l.add("  Research, landing guidance and legs: half the remaining risk gone.");
        if ((tech & SHIELD) != 0) l.add("  Research, reusable heat shield: half the remaining risk gone.");
        return l;
    }
    static String pct(double p) {
        double v = Math.round(p * 1000) / 10.0;
        return (v == Math.floor(v) ? Long.toString((long) v) : Double.toString(v)) + "%";
    }

    public static Odds odds(MinecraftServer s, Vehicle v) {
        boolean heron = Kits.HERON.equals(v.type);
        int g = 0;
        if (heron) {
            for (ListTag l : new ListTag[] {v.delivered, v.upper})
                for (Tag x : l) {
                    ItemStack st = ItemStack.parseOptional(s.registryAccess(), (CompoundTag) x);
                    if (st.isEmpty() || !BuiltInRegistries.ITEM.getKey(st.getItem()).toString().equals(Kits.ENGINE)) continue;
                    Integer grade = st.get(Machines.GRADE.get());
                    g = Math.max(g, grade == null ? 1 : grade);   // ungraded engines count as B, as on the engine test stand
                }
        }
        return new Odds(heron, g, v.staticFired, v.serviced, s.overworld().isThundering(), v.goodLandings, heron ? tech(s, v.owner, false) : 0);
    }

    public static CompoundTag draw(Odds o, long seed) {
        CompoundTag t = new CompoundTag();
        String fail = "";
        int failAt = 0, out = -1, outAt = 0;
        if (o.heron()) {
            Random r = new Random(seed);
            HeronPath p = HeronPath.get();
            double engine = r.nextDouble(), where = r.nextDouble(), land = r.nextDouble(), how = r.nextDouble(), one = r.nextDouble();
            int when = r.nextInt(Math.max(1, p.mecoTick - p.maxQTick - 60));
            if (engine < o.engineFailure()) {
                if (where < 0.4) { fail = "abort"; failAt = HeronPath.LIFTOFF_TICK / 2; }
                else { fail = "ascent"; failAt = p.maxQTick + when; }
            } else if (land >= o.landing()) {
                fail = how < 0.6 ? "hard" : "miss";
                failAt = fail.equals("hard") ? p.touchTick : p.landTick;
            }
            if (one < 0.03) {   // one of nine stops; never one of the three used to come back
                int[] spare = {2, 3, 4, 6, 7, 8};
                out = spare[r.nextInt(spare.length)];
                outAt = HeronPath.LIFTOFF_TICK + 60 + r.nextInt(p.maxQTick - HeronPath.LIFTOFF_TICK - 60);
            }
        }
        t.putString("fail", fail); t.putInt("failAt", failAt); t.putInt("out", out); t.putInt("outAt", outAt);
        return t;
    }

    /** Cause and fix, for the report after a failure. */
    static List<String> report(String fail, Odds o) {
        List<String> l = new ArrayList<>();
        List<String> why = new ArrayList<>();
        if (o.grade() >= 2) why.add("a grade C engine");
        if (!o.staticFired()) why.add("no static fire");
        switch (fail) {
            case "abort" -> {
                l.add("The computer shut the engines down before liftoff. Nothing was lost.");
                l.add("Likely cause: " + join(why, "an engine fault") + ". Press Static fire on the mount, then launch again.");
            }
            case "ascent" -> {
                l.add("The rocket broke up on the way up. Booster, upper stage, satellite and propellant are gone.");
                l.add("Cause: " + join(why, "an engine fault") + ". Fix: use grade A or B engines and press Static fire on the mount before the next launch.");
            }
            case "hard", "miss" -> {
                l.add(fail.equals("hard") ? "The booster came down too hard and was destroyed." : "The booster missed the pad and was destroyed.");
                List<String> w = new ArrayList<>();
                if (!o.serviced()) w.add("not serviced");
                if (o.thunder()) w.add("thunderstorm");
                if (!o.staticFired()) w.add("no static fire");
                if (o.grade() >= 1) w.add("grade " + (o.grade() >= 2 ? "C" : "B") + " engine");
                l.add("The landing chance was " + pct(o.landing()) + (w.isEmpty() ? ": bad luck." : ". What lowered it: " + String.join(", ", w) + "."));
                l.add("The satellite still reaches orbit and is paid. Build a new booster on the mount.");
            }
            default -> {}
        }
        return l;
    }
    private static String join(List<String> l, String none) { return l.isEmpty() ? none : String.join(" and ", l); }

    public static long value(Map<String, Integer> items) {
        long sum = 0;
        for (var e : items.entrySet()) sum += Prices.base(e.getKey()) * e.getValue();
        return sum;
    }
    /** How much of "need" the vehicle holds: stacks delivered by hand plus parts ordered from Atlas. Returns what is still missing. */
    static Map<String, Integer> missing(Map<String, Integer> need, ListTag stacks, CompoundTag bought) {
        Map<String, Integer> left = new LinkedHashMap<>(need);
        for (Tag x : stacks) {
            CompoundTag c = (CompoundTag) x;
            left.computeIfPresent(c.getString("id"), (k, n) -> n - Math.max(1, c.getInt("count")));
        }
        for (String id : bought.getAllKeys()) left.computeIfPresent(id, (k, n) -> n - bought.getInt(id));
        left.values().removeIf(n -> n <= 0);
        return left;
    }
    static String names(Map<String, Integer> items) {
        List<String> l = new ArrayList<>();
        for (var e : items.entrySet())
            l.add(e.getValue() + " x " + new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(e.getKey()))).getHoverName().getString());
        return String.join(", ", l);
    }
}
