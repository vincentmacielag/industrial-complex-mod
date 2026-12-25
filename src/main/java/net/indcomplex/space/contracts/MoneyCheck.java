/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.contracts;

import net.indcomplex.core.Checks;
import net.indcomplex.economy.Prices;
import net.indcomplex.space.Flight;
import net.indcomplex.space.Kits;
import net.indcomplex.space.SpaceApi;
import net.indcomplex.space.Vehicle;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.List;

/** MONEY part of /indc check space. Works on throwaway tags only; no real record or account is touched. */
public final class MoneyCheck {
    private MoneyCheck() {}

    public static void run(Checks.Report r) {
        r.check("the government job desk is in place", SpaceApi.money instanceof Desk);

        String owner = "p:00000000-0000-0000-0000-000000000002";
        List<String[]> nations = List.of(new String[] {"ostrand", "Ostrand"}, new String[] {"valemont", "Valemont"});
        CompoundTag a = new CompoundTag(), b = new CompoundTag();
        Offers.refresh(a, owner, 5, nations, 3);
        Offers.refresh(b, owner, 5, nations, 3);
        r.check("offers: the same owner and day give the same list", Offers.list(a, owner).equals(Offers.list(b, owner)));
        r.check("offers: 3 government jobs and 3 own-satellite rows", Offers.list(a, owner).size() == 6, Offers.list(a, owner).size());
        r.check("offers: looking again does not reroll", !Offers.refresh(a, owner, 5, nations, 3));
        CompoundTag used = new CompoundTag();
        Offers.refresh(used, owner, 5, nations, 3);
        Offers.list(used, owner).removeIf(t -> !Offers.OWN.equals(((CompoundTag) t).getString("kind")));
        r.check("offers: flown or given up jobs do not come back the same day", !Offers.refresh(used, owner, 5, nations, 3));
        CompoundTag late = new CompoundTag();
        Offers.refresh(late, owner, 5, List.of(), 3);
        r.check("offers: a day that started with nobody dealing with you fills once somebody does", Offers.refresh(late, owner, 5, nations, 3));

        CompoundTag taken = new CompoundTag();
        boolean three2 = Offers.count(taken, owner, 5, 3) && Offers.count(taken, owner, 5, 3) && Offers.count(taken, owner, 5, 3);
        r.check("offers: one person takes 3 government jobs a day, not a 4th", three2 && !Offers.count(taken, owner, 5, 3) && Offers.count(taken, owner, 6, 3));
        CompoundTag pair = new CompoundTag(), hour = new CompoundTag();
        Ledger.add(pair, "b:one", 100_000);
        Ledger.add(pair, "b:two", 100_000);
        long x = Ledger.take(pair, hour, "b:one", owner, 10_000_000L, 150_000), y = Ledger.take(pair, hour, "b:two", owner, 10_000_001L, 150_000);
        r.check("ledger: one person's two companies share the hourly limit", x == 100_000 && y == 50_000, x + " / " + y);

        boolean formula = true;
        CompoundTag job = null;
        for (Tag t : Offers.list(a, owner)) {
            CompoundTag o = (CompoundTag) t;
            if (o.getString("kind").equals(Offers.OWN)) { formula &= o.getLong("pay") == 0; continue; }
            long sat = o.getString("sat").isEmpty() ? 0 : Prices.base(o.getString("sat"));
            formula &= o.getLong("pay") == o.getLong("fee") + Math.round(1.1 * (Offers.expended() + Offers.propellant())) + Math.round(1.3 * sat);
            if (job == null) job = o;
        }
        r.check("offers: pay is fee + 1.1 x used parts and propellant (+1.3 x your satellite)", formula);
        long booster = Offers.value(Kits.HERON_BOOSTER);
        r.check("a lost booster still costs real money (over 14,000 at list price)", booster > 14_000, booster);
        for (String sat : Offers.SATS) r.check("price of " + sat, Prices.base(sat) > 0);

        CompoundTag h = new CompoundTag(), hOwed = new CompoundTag();
        r.check("heavy: not listed without a built Anvil and Argosy", !Offers.heavy(h, owner, 5, nations, false) && Offers.list(h, owner).isEmpty());
        r.check("heavy: listed once a day with them", Offers.heavy(h, owner, 5, nations, true) && !Offers.heavy(h, owner, 5, nations, true) && Offers.list(h, owner).size() == 1);
        CompoundTag heavy = (CompoundTag) Offers.list(h, owner).get(0);
        r.check("heavy: pays fee + 1.1 x propellant = 1,002,464", heavy.getLong("pay") == 1_002_464, heavy.getLong("pay"));
        r.check("heavy: a lost Anvil costs more than the job pays", net.indcomplex.space.site.AssemblyCost.value(net.indcomplex.space.Big.ANVIL) > heavy.getLong("pay"), net.indcomplex.space.site.AssemblyCost.value(net.indcomplex.space.Big.ANVIL));
        heavy.putString("state", Offers.ACCEPTED);
        heavy.putUUID("by", new java.util.UUID(0, 2));
        Flight hop = new Flight();
        hop.owner = owner;
        hop.offerId = heavy.getInt("id");
        hop.profile = net.indcomplex.space.Profiles.ORBIT;
        r.check("heavy: a Heron cannot earn it", Payouts.settle(h, hOwed, hop) == null && !hop.paid);
        Flight stack = new Flight();
        stack.owner = owner;
        stack.offerId = hop.offerId;
        stack.profile = net.indcomplex.space.Big.ASCENT;
        boolean paid = Payouts.settle(h, hOwed, stack) != null, again = Payouts.settle(h, hOwed, stack) != null;
        r.check("heavy: a stack earns it once", paid && !again && hOwed.getLong(owner) == 1_002_464, hOwed.getLong(owner));
        r.check("heavy: flown, it does not come back the same day", !Offers.heavy(h, owner, 5, nations, true));

        // paid exactly once
        CompoundTag owed = new CompoundTag(), window = new CompoundTag();
        if (job != null) {
            job.putString("state", Offers.ACCEPTED);
            job.putUUID("by", new java.util.UUID(0, 2));
            long pay = job.getLong("pay");
            Flight f = new Flight();
            f.owner = owner;
            f.offerId = job.getInt("id");
            boolean one = Payouts.settle(a, owed, f) != null, two = Payouts.settle(a, owed, f) != null;
            Flight g = new Flight();
            g.owner = owner;
            g.offerId = f.offerId;
            boolean three = Payouts.settle(a, owed, g) != null;
            r.check("pay: one deployment pays once, a second flight on the same job pays nothing", one && !two && !three && owed.getLong(owner) == pay, owed.getLong(owner));
        }

        // hourly cap: held, not lost
        owed = new CompoundTag();
        Ledger.add(owed, owner, 100_000);
        long t0 = 10_000_000L;
        long first = Ledger.take(owed, window, owner, t0, 80_000), blocked = Ledger.take(owed, window, owner, t0 + 1000, 80_000);
        long later = Ledger.take(owed, window, owner, t0 + Ledger.HOUR_MS + 1, 80_000);
        r.check("ledger: 100,000 pays 80,000 now and 20,000 an hour later", first == 80_000 && blocked == 0 && later == 20_000 && owed.getLong(owner) == 0,
                first + " / " + blocked + " / " + later);

        // only a satellite item counts as yours
        Vehicle v = new Vehicle();
        CompoundTag item = new CompoundTag();
        item.putString("id", Offers.SATS[0]);
        ListTag upper = new ListTag();
        upper.add(item);
        v.upper = upper;
        boolean real = Payouts.satItem(v).equals(Offers.SATS[0]);
        v.upper = new ListTag();
        v.upperBought.putInt(Offers.SATS[0], 1);
        r.check("an Atlas satellite never counts as one of yours", real && Payouts.satItem(v).isEmpty());
    }
}
