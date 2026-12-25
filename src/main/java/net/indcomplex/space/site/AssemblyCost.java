/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.site;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizOps;
import net.indcomplex.economy.Bank;
import net.indcomplex.space.Big;
import net.indcomplex.space.Kits;
import net.indcomplex.space.SpaceConfig;
import net.indcomplex.space.Vehicle;
import net.indcomplex.space.flight.Outcome;
import net.minecraft.server.MinecraftServer;

import java.util.UUID;

public final class AssemblyCost {
    private AssemblyCost() {}

    private static final String PAID = "asmPaid", BY = "asmBy", COMPANY = "asmCompany";

    public static long price(String type) {
        return Big.ANVIL.equals(type) ? SpaceConfig.assemblyBooster() : Big.ARGOSY.equals(type) ? SpaceConfig.assemblyShip() : 0;
    }
    /** What losing one really costs: its parts at list price plus its assembly. */
    public static long value(String type) { return Outcome.value(Kits.reusable(type)) + price(type); }
    /** What pressing Build still has to pay for this record: nothing once it is built or being built. */
    public static long due(Vehicle v) { return Assembly.built(v) || v.readyAt > 0 ? 0 : price(v.type); }

    static void paid(Vehicle v, long amount, UUID by, String company) {
        v.extra.putLong(PAID, amount);
        v.extra.putUUID(BY, by);
        v.extra.putString(COMPANY, company);
    }

    /** The share of the paid assembly that is not built yet. 0 for a finished rocket, and for one that was never charged. */
    public static long unbuilt(Vehicle v, long now) {
        if (v.state != Vehicle.State.BUILDING || v.readyAt <= now || !v.extra.hasUUID(BY)) return 0;
        long ticks = Assembly.buildTicks(v);
        return v.extra.getLong(PAID) * Math.min(ticks, v.readyAt - now) / ticks;
    }

    /** Paid assembly that taking these apart throws away: the built share of each. 0 for one that was never charged. */
    public static long lost(java.util.List<Vehicle> taken, long now) {
        long sum = 0;
        for (Vehicle v : taken) if (v.extra.hasUUID(BY)) sum += v.extra.getLong(PAID) - unbuilt(v, now);
        return sum;
    }

    /** The second-click text of Take apart. only: the one build being stopped while the other rocket stays, else "". */
    public static String confirm(long back, long lost, long atlas, String only) {
        String gone = lost > 0 ? money(lost) + " assembly" : "";
        if (atlas > 0) gone += (gone.isEmpty() ? "" : " + ") + money(atlas) + " Atlas";
        String head = !only.isEmpty() ? "Stop " + only + " only" : back > 0 ? "Stop" : "Take apart";
        String s = head + (back > 0 ? ": " + money(back) + " back" : "");
        if (!gone.isEmpty()) s += (back > 0 ? ", " : ": ") + gone + " lost";
        return s + ": sure?";
    }
    private static String money(long n) { return "$" + String.format("%,d", n); }

    /** Why a company cannot be closed yet: its money is in a running assembly, and stopping that must pay it back to the company. */
    public static String closeBlock(MinecraftServer s, String biz) {
        long now = s.overworld().getGameTime();
        for (Vehicle v : net.indcomplex.space.SpaceData.get(s).vehicles.values())
            if (biz.equals(v.extra.getString(COMPANY)) && unbuilt(v, now) > 0)
                return "A rocket is being assembled with this company's money. Wait for it to finish or take it apart first.";
        return null;
    }

    static long refund(MinecraftServer s, Vehicle v, long now) {
        long back = unbuilt(v, now);
        if (back > 0) {
            UUID by = v.extra.getUUID(BY);
            String why = "Refund: " + Assembly.typeName(v.type) + " assembly stopped";
            BizData bd = BizData.get(s);
            BizData.Biz b = bd.biz.get(v.extra.getString(COMPANY));
            if (b != null) BizOps.income(bd, b, by, back, why, Bank.day(s));
            else Bank.pay(s, by, back, why);
        }
        v.extra.remove(PAID); v.extra.remove(BY); v.extra.remove(COMPANY);
        return back;
    }
}
