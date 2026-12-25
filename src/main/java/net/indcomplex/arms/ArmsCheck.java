/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.arms;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.indcomplex.factions.FactionData;
import net.indcomplex.factions.Nation;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/** /indcarms check (op): runs the standing and money rules through every case and prints the numbers. Restores everything afterwards. */
final class ArmsCheck {
    private ArmsCheck() {}

    private static CommandSourceStack src;
    private static void say(String s) { IndComplex.LOG.info("[arms-check] {}", s); if (src != null) src.sendSuccess(() -> Component.literal(s), false); }
    private static String st(ServerPlayer p, String... ns) { StringBuilder sb = new StringBuilder(); for (String n : ns) sb.append(n).append('=').append(Trade.standing(p, n)).append(' '); return sb.toString().trim(); }

    static void run(ServerPlayer p, CommandSourceStack s) {
        src = s;
        FactionData fd = FactionData.get(p.server.overworld());
        Map<String, Integer> saved = new HashMap<>();
        for (Nation n : Nation.list()) saved.put(n.id(), fd.getStanding(p.getUUID(), n.id()));
        ArmsData d = ArmsData.get(p.server); ArmsData.P pd = d.of(p.getUUID());
        double heat0 = pd.heat; long hs0 = pd.heatStamp; var hist0 = new ArrayList<>(pd.hist); var act0 = new ArrayList<>(pd.active);
        long bal0 = Hooks.balance.balance(p);
        for (Nation n : Nation.list()) fd.setStanding(p.getUUID(), n.id(), 0);
        pd.heat = 0; pd.hist.clear(); pd.active.clear();
        long now = p.serverLevel().getGameTime();
        DefCo.Co ost = DefCo.get("krenz_waffen");
        try {
            say("=== 1. OPEN SALE IN WAR (Ostrand at war with Valemont), $3000 to " + ost.name() + " ===");
            Trade.testWars = Set.of("ostrand|valemont");
            say("before: " + st(p, "ostrand", "valemont", "ironhaven"));
            say("preview: " + Trade.warning(ost, 3000));
            Trade.applyEffects(p, ost, 3000, "check");
            say("after:  " + st(p, "ostrand", "valemont", "ironhaven") + "  (expect ostrand up, valemont down, ironhaven same)");
            say("=== 2. OPEN SALE IN PEACE, $3000 ===");
            Trade.testWars = Set.of();
            for (Nation n : Nation.list()) fd.setStanding(p.getUUID(), n.id(), 0);
            say("preview: '" + Trade.warning(ost, 3000) + "' (expect empty)");
            Trade.applyEffects(p, ost, 3000, "check");
            say("after:  " + st(p, "ostrand", "valemont") + "  (expect valemont 0)");
            Trade.testWars = Set.of("ostrand|valemont");
            for (Nation n : Nation.list()) fd.setStanding(p.getUUID(), n.id(), 0);
            Hooks.clearWanted.accept(p);

            say("=== 3. GUN RUN NOT CAUGHT (for Ostrand, $2400 reward) ===");
            ArmsData.Run r = mk("check:3", "ostrand", 2400);
            pd.active.add(r);
            long b = Hooks.balance.balance(p);
            List<String> why = new ArrayList<>();
            say("catch chance " + Math.round(Runs.catchChance(p, pd, r, 0, why) * 100) + "% = " + String.join(", ", why));
            Runs.resolve(p, d, pd, r, 0.99);
            say("money " + (Hooks.balance.balance(p) - b) + "  standing: " + st(p, "ostrand", "valemont") + "  (expect +2400, no change)  heat " + Math.round(pd.heat(now)));
            say("=== 4. GUN RUN CAUGHT (for Valemont, hist cleared) ===");
            pd.hist.clear(); pd.heat = 0;
            r = mk("check:4", "valemont", 2400); pd.active.add(r);
            b = Hooks.balance.balance(p);
            say("catcher " + Runs.catcher(r));
            Runs.resolve(p, d, pd, r, 0.0);
            say("money " + (Hooks.balance.balance(p) - b) + "  standing: " + st(p, "ostrand", "valemont") + "  wanted=" + Hooks.isWanted.is(p) + "  (expect ostrand down only, wanted)");
            Hooks.clearWanted.accept(p);
            say("=== 5. BOTH SIDES: run for Ostrand OK, then for Valemont caught ===");
            for (Nation n : Nation.list()) fd.setStanding(p.getUUID(), n.id(), 0);
            pd.hist.clear(); pd.heat = 0;
            r = mk("check:5a", "ostrand", 2400); pd.active.add(r);
            Runs.resolve(p, d, pd, r, 0.99);
            say("after run 1 (ostrand, ok): " + st(p, "ostrand", "valemont") + " (expect no change)");
            r = mk("check:5b", "valemont", 2400); pd.active.add(r);
            why.clear(); say("catch chance now " + Math.round(Runs.catchChance(p, pd, r, 0, why) * 100) + "% = " + String.join(", ", why));
            Runs.resolve(p, d, pd, r, 0.0);
            say("after run 2 (valemont, caught): " + st(p, "ostrand", "valemont") + " (expect BOTH down)");
            Hooks.clearWanted.accept(p);
            say("=== 6. CATCH CHANCE BY NATION (no heat, no route) ===");
            pd.heat = 0; pd.hist.clear();
            for (Nation n : Nation.list()) { Trade.testWars = Set.of(); ArmsData.Run q = mk("check:6", n.id(), 100); q.terr.put(n.rival(), 1.0); say(n.id() + " (caught by " + Runs.catcher(q) + "): " + Math.round(Runs.catchChance(p, pd, q, 0, null) * 100) + "%"); }
        } finally {
            Trade.testWars = null;
            for (var e : saved.entrySet()) fd.setStanding(p.getUUID(), e.getKey(), e.getValue());
            pd.heat = heat0; pd.heatStamp = hs0; pd.hist.clear(); pd.hist.addAll(hist0); pd.active.clear(); pd.active.addAll(act0); d.setDirty();
            long diff = Hooks.balance.balance(p) - bal0;
            if (diff > 0) Hooks.charge.charge(p, diff, "arms check refund");
            Hooks.clearWanted.accept(p);
            say("=== done, standings and money restored ===");
            src = null;
        }
    }

    private static ServerPlayer fake(net.minecraft.server.level.ServerLevel lv, String name) {
        return net.neoforged.neoforge.common.util.FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes(("arms-" + name).getBytes()), name));
    }
    /** /indcarms sim two | persist_start | persist_verify : two separate players, and what survives a server restart. */
    static void sim(CommandSourceStack s, String what) {
        src = s;
        var lv = s.getLevel(); var fd = FactionData.get(lv.getServer().overworld());
        ServerPlayer a = fake(lv, "simA"), b = fake(lv, "simB");
        ArmsData d = ArmsData.get(lv.getServer());
        DefCo.Co ost = DefCo.get("krenz_waffen");
        switch (what) {
            case "two" -> {
                say("=== TWO PLAYERS: A sells to Kernstahl in a war and then is caught on a run; B runs safely ===");
                for (ServerPlayer p : new ServerPlayer[]{a, b}) { for (Nation n : Nation.list()) fd.setStanding(p.getUUID(), n.id(), 0); var pd = d.of(p.getUUID()); pd.heat = 0; pd.hist.clear(); pd.active.clear(); }
                Trade.testWars = Set.of("ostrand|valemont");
                Trade.applyEffects(a, ost, 3000, "sim");
                say("after A's open sale: A " + st(a, "ostrand", "valemont") + " | B " + st(b, "ostrand", "valemont"));
                ArmsData.Run r = mk("sim:a", "valemont", 2400); d.of(a.getUUID()).active.add(r);
                say("A run caught -> " + Runs.resolve(a, d, d.of(a.getUUID()), r, 0.0));
                ArmsData.Run q = mk("sim:b", "valemont", 2400); d.of(b.getUUID()).active.add(q);
                say("B run safe   -> " + Runs.resolve(b, d, d.of(b.getUUID()), q, 0.99));
                say("final: A " + st(a, "ostrand", "valemont") + " heat " + Math.round(d.of(a.getUUID()).heat(lv.getGameTime())) + " caught " + d.of(a.getUUID()).runsCaught
                        + " | B " + st(b, "ostrand", "valemont") + " heat " + Math.round(d.of(b.getUUID()).heat(lv.getGameTime())) + " ok " + d.of(b.getUUID()).runsOk);
                Trade.testWars = null;
                for (ServerPlayer p : new ServerPlayer[]{a, b}) { for (Nation n : Nation.list()) fd.setStanding(p.getUUID(), n.id(), 0); d.of(p.getUUID()).active.clear(); }
            }
            case "contract" -> {
                for (Nation n : Nation.list()) fd.setStanding(a.getUUID(), n.id(), 0);
                Trade.testWars = Set.of("ostrand|valemont");
                say("=== CONTRACT DELIVERY to Kernstahl (issuer id) while Ostrand and Valemont are at war ===");
                say("before: " + st(a, "ostrand", "valemont"));
                Arms.contractDelivered(a, "krenz_waffen", 3000);
                say("after contract $3000: " + st(a, "ostrand", "valemont"));
                Trade.testWars = Set.of();
                Arms.contractDelivered(a, "krenz_waffen", 3000);
                say("peace again, another $3000 contract: " + st(a, "ostrand", "valemont") + " (valemont must not fall further)");
                Trade.testWars = null;
                for (Nation n : Nation.list()) fd.setStanding(a.getUUID(), n.id(), 0);
            }
            case "persist_start" -> {
                for (Nation n : Nation.list()) fd.setStanding(a.getUUID(), n.id(), 0);
                var pd = d.of(a.getUUID()); pd.active.clear(); pd.heat = 0;
                long day = net.indcomplex.core.Days.of(lv);
                var offers = Runs.offers(lv, day);
                say("accept run " + offers.get(0).key() + ": " + Runs.accept(a, d, offers.get(0).key(), "crate"));
                String key = Trade.orders(lv.getServer(), d, ost, day, 0).get(0).key();
                d.delivered.merge(key, 7, Integer::sum); d.setDirty();
                say("persist_start: A active=" + pd.active.size() + " heat=" + Math.round(pd.heat(lv.getGameTime())) + " order " + key + " delivered=" + d.delivered.get(key));
            }
            case "persist_verify" -> {
                var pd = d.of(a.getUUID());
                long day = net.indcomplex.core.Days.of(lv);
                String key = Trade.orders(lv.getServer(), d, ost, day, 0).get(0).key();
                say("persist_verify: A active=" + pd.active.size() + (pd.active.isEmpty() ? "" : " key=" + pd.active.get(0).key + " mode=" + pd.active.get(0).mode + " reward=" + pd.active.get(0).reward)
                        + " heat=" + Math.round(pd.heat(lv.getGameTime())) + " order " + key + " delivered=" + d.delivered.getOrDefault(key, 0));
                pd.active.clear(); d.delivered.remove(key); d.setDirty();
            }
            default -> say("sim two | persist_start | persist_verify");
        }
        src = null;
    }

    private static ArmsData.Run mk(String key, String side, int reward) {
        ArmsData.Run r = new ArmsData.Run();
        r.key = key; r.side = side; r.mode = "own"; r.reward = reward; r.value = reward; r.source = "check";
        return r;
    }
}
