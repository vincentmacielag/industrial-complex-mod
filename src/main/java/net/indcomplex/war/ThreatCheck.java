/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.war;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.machine.ProductionMachineBlockEntity.Status;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.UUID;

/** /indc check threat: the numbers, the caps and the saved record. Nothing in the world is touched. */
final class ThreatCheck {
    private ThreatCheck() {}

    static void register() {
        Checks.add("threat", r -> { run(r.server, r::check); r.done(); });
    }

    private interface Out { void line(String point, boolean ok, String info); }

    private static void run(MinecraftServer s, Out out) {
        long base = Threat.gapTicks(500_000, -10, 1), mid = Threat.gapTicks(2_000_000, -10, 1), top = Threat.gapTicks(9_000_000, -10, 1);
        out.line("gaps", base == 4 * Threat.HOUR && mid == 3 * Threat.HOUR && top == 2 * Threat.HOUR, base + " " + mid + " " + top);
        out.line("gap floor", Threat.gapTicks(9_000_000, -80, 0.8) == 90 * Threat.MINUTE, "ticks " + Threat.gapTicks(9_000_000, -80, 0.8));
        out.line("outcome", Threat.outcome(14, 14) == 0 && Threat.outcome(7, 14) == 1 && Threat.outcome(6, 14) == 2, "14/14, 7/14, 6/14");
        out.line("cap", Threat.budget(500_000) == 10_000 && Threat.budget(100_000_000) == 50_000, "2% of worth, at most $50,000");
        out.line("prices", Threat.repairPrice(100_000) == 2000 && Threat.buyBack(100, 16) == 320 && Threat.buyBack(0, 16) == 0, "repair 2%, buy back 20%");
        out.line("warning", WarConfig.threatWarningSeconds() >= 60, WarConfig.threatWarningSeconds() + " s, strength setting " + WarConfig.threatStrength());
        out.line("damaged status last", Status.DAMAGED.ordinal() == Status.values().length - 1 && Status.DAMAGED.text().startsWith("Damaged"), "ordinal " + Status.DAMAGED.ordinal());

        ThreatData a = new ThreatData();
        UUID id = new UUID(35, 2);
        ThreatData.P p = a.of(id);
        p.online = 12345; p.next = 99999; a.lastPlayerWarDay = 7;
        p.coming = new ThreatData.Coming(); p.coming.source = "black_ledger"; p.coming.site = "claim:DEED:1"; p.coming.warn = 600;
        ThreatData.Damage d = new ThreatData.Damage(); d.price = 500; d.left = 40; d.name = "Lathe"; p.damaged.put(42L, d);
        ThreatData.Held h = new ThreatData.Held(); h.stack = new ItemStack(Items.IRON_INGOT, 16); h.source = "black_ledger"; h.price = 32; h.left = 100; p.held.add(h);
        CompoundTag saved = a.save(new CompoundTag(), s.registryAccess());
        ThreatData.P q = ThreatData.load(saved, s.registryAccess()).players.get(id);
        boolean ok = q != null && q.online == 12345 && q.next == 99999 && q.coming != null && q.coming.warn == 600 && q.coming.site.equals("claim:DEED:1")
                && q.damaged.containsKey(42L) && q.damaged.get(42L).price == 500
                && q.held.size() == 1 && q.held.get(0).stack.getCount() == 16 && q.held.get(0).stack.is(Items.IRON_INGOT) && q.held.get(0).price == 32;
        out.line("save and load", ok, ok ? "warning, damage and held goods come back" : "lost something");
        java.util.Set<Long> wall = new java.util.HashSet<>();
        for (int i = 0; i <= 10; i++) { wall.add(Rings.column(i, 0)); wall.add(Rings.column(i, 10)); wall.add(Rings.column(0, i)); wall.add(Rings.column(10, i)); }
        java.util.List<long[]> mid2 = java.util.List.of(new long[]{5, 5});
        boolean shut = Rings.closed(wall, -8, -8, 18, 18, mid2);
        wall.remove(Rings.column(5, 0));
        out.line("wall ring", shut && !Rings.closed(wall, -8, -8, 18, 18, mid2), "a full square is closed, one gap opens it");
        java.util.List<net.indcomplex.property.Claim> land = new java.util.ArrayList<>();
        for (int n = 0; n < 3; n++) {
            var c = new net.indcomplex.property.Claim(net.indcomplex.property.Claim.Kind.DEED, n);
            c.owner = id; c.x0 = n == 2 ? 64 : n * 16; c.x1 = c.x0 + 15; c.z0 = 0; c.z1 = 15; land.add(c);
        }
        out.line("touching deeds", Facilities.merge(land).size() == 2, "two chunks side by side are one site, a far one is its own");
        out.line("switch", Threat.lane() == Lanes.on("threat"), Lanes.on("threat") ? "on" : "off");
    }
}
