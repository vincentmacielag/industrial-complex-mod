/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.contracts;

import net.indcomplex.economy.Prices;
import net.indcomplex.moon2.Kinds;
import net.indcomplex.space.Kits;
import net.indcomplex.space.SpaceConfig;
import net.indcomplex.space.crew.Trip;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Government satellite jobs. Offer: {id, kind, nation, customer, vehicle, fee, expended, propellant, pay, sat, supply, state, day, by}.
 * The saved tag: {nextId, owners: {owner: {day, list: [offer]}}}. Pure apart from the price table, so it can be checked on a throwaway tag.
 * kind "own" = fly your own satellite: no pay, its bonus and any orbital order you won.
 */
final class Offers {
    private Offers() {}
    static final String OPEN = "OPEN", ACCEPTED = "ACCEPTED", OWN = "own";
    static final int EXPIRE_DAYS = 3;
    static final String[] KINDS = {"weather", "network", "navigation", "observation", "science"};
    static final String[] SATS = {"indcomplex:comms_satellite", "indcomplex:recon_satellite", "indcomplex:gps_satellite"};

    static long value(Map<String, Integer> items) {
        long sum = 0;
        for (var e : items.entrySet()) sum += Prices.base(e.getKey()) * e.getValue();
        return sum;
    }
    /** What one government flight uses up, at list price: upper stage and fairing. */
    static long expended() { return value(Kits.HERON_UPPER); }
    static long propellant() { return value(Kits.propellant(Kits.HERON)); }
    /** pay = fee + 1.1 x (used up parts and propellant) + 1.3 x your satellite, if you supply it. */
    static long pay(long fee, long expended, long propellant, long satPrice) {
        return fee + Math.round(1.1 * (expended + propellant)) + Math.round(1.3 * satPrice);
    }
    static String satName(String id) {
        return id.endsWith("comms_satellite") ? "Comms Satellite" : id.endsWith("recon_satellite") ? "Recon Satellite" : id.endsWith("gps_satellite") ? "GPS Satellite" : id;
    }

    static CompoundTag owner(CompoundTag bag, String owner) {
        CompoundTag all = bag.getCompound("owners");
        bag.put("owners", all);
        CompoundTag o = all.getCompound(owner);
        all.put(owner, o);
        return o;
    }
    static ListTag list(CompoundTag bag, String owner) {
        CompoundTag o = owner(bag, owner);
        ListTag l = o.getList("list", Tag.TAG_COMPOUND);
        o.put("list", l);
        return l;
    }
    static CompoundTag find(CompoundTag bag, String owner, int id) {
        for (Tag t : list(bag, owner)) if (((CompoundTag) t).getInt("id") == id) return (CompoundTag) t;
        return null;
    }
    /** The accepted job, or null. */
    static CompoundTag accepted(CompoundTag bag, String owner) {
        for (Tag t : list(bag, owner)) if (ACCEPTED.equals(((CompoundTag) t).getString("state"))) return (CompoundTag) t;
        return null;
    }
    static void remove(CompoundTag bag, String owner, int id) { list(bag, owner).removeIf(t -> ((CompoundTag) t).getInt("id") == id); }

    private static int nextId(CompoundTag bag) {
        int id = bag.getInt("nextId") + 1;
        bag.putInt("nextId", id);
        return id;
    }

    /**
     * A new day's offers for this owner (the accepted job stays). Same owner and day give the same offers.
     * nations: {id, shown name} of those who deal with the viewer. Returns true if the list was rebuilt.
     */
    static boolean refresh(CompoundTag bag, String owner, long day, List<String[]> nations, int count) {
        CompoundTag o = owner(bag, owner);
        boolean stale = !o.contains("day") || o.getLong("day") != day;
        boolean empty = o.getBoolean("noOffers") && !nations.isEmpty() && count > 0;     // flown or given up jobs never come back the same day
        if (!stale && !empty) return false;
        o.putLong("day", day);
        o.putBoolean("noOffers", nations.isEmpty() || count <= 0);
        ListTag l = list(bag, owner);
        l.removeIf(t -> !ACCEPTED.equals(((CompoundTag) t).getString("state")));
        Random r = new Random(owner.hashCode() * 31L + day * 1_000_003L);
        r.nextInt();
        long used = expended(), prop = propellant();
        for (int i = 0; i < count && !nations.isEmpty(); i++) {
            String[] n = nations.get(r.nextInt(nations.size()));
            boolean turnkey = count > 1 && i == count - 1;
            String kind, sat = "";
            if (turnkey) {
                int k = r.nextInt(SATS.length);
                sat = SATS[k];
                kind = k == 0 ? "network" : k == 1 ? "observation" : "navigation";
            } else kind = KINDS[r.nextInt(KINDS.length)];
            long fee = SpaceConfig.fee(turnkey ? "network" : kind), satPrice = sat.isEmpty() ? 0 : Prices.base(sat);
            CompoundTag e = offer(nextId(bag), kind, n[0], n[1] + " Space Agency", day);
            e.putLong("fee", fee);
            e.putLong("expended", used);
            e.putLong("propellant", prop);
            e.putLong("pay", pay(fee, used, prop, satPrice));
            e.putString("sat", sat);
            e.putString("supply", sat.isEmpty() ? "They supply the satellite. You fly it on a Heron."
                    : "You supply 1 " + satName(sat) + ": bring it, or buy it at the mount.");
            l.add(e);
        }
        for (String sat : SATS) {
            CompoundTag e = offer(nextId(bag), OWN, "", "Your own satellite", day);
            e.putString("sat", sat);
            e.putString("supply", "Bonus: " + bonus(sat) + " Carry it to the mount.");
            l.add(e);
        }
        return true;
    }
    static long heavyPropellant() { return value(net.indcomplex.space.Big.propellant(net.indcomplex.space.Big.ANVIL)); }
    static boolean isHeavy(CompoundTag offer) { return net.indcomplex.space.Big.HEAVY.equals(offer.getString("kind")); }
    static boolean isStack(CompoundTag offer) { return Kinds.stack(offer.getString("kind")); }
    static long service() { return value(Kits.SERVICE); }
    /** Propellant for one trip from orbit to the Moon and back, at list price. */
    static long moonLoad(int oxygen, int methane) { return Prices.base(Kits.OXYGEN) * oxygen + Prices.base(net.indcomplex.space.Big.METHANE) * methane; }
    private static long argosyMoonLoad() { return moonLoad(Trip.MOON_OXYGEN, Trip.MOON_METHANE) * Trip.ARGOSY_FUEL; }
    /** Offers of one kind a day: the big rocket's two of each, the others one. */
    static final int BIG_A_DAY = 2;

    /**
     * Heavy, crew and Moon jobs: "count" new ones a day of this kind, only while "has". Flown or given up ones never come back the same day.
     * An open offer follows the fee as it is now; an accepted job keeps the pay it was accepted at. Returns true if the list changed.
     */
    static boolean daily(CompoundTag bag, String owner, long day, List<String[]> nations, String kind, int count, boolean has) {
        CompoundTag o = owner(bag, owner);
        ListTag l = list(bag, owner);
        boolean changed = l.removeIf(t -> kind.equals(((CompoundTag) t).getString("kind")) && !ACCEPTED.equals(((CompoundTag) t).getString("state"))
                && ((CompoundTag) t).getLong("day") != day);
        long fee = SpaceConfig.fee(kind);
        // the lander's Moon job never had its Heron paid on top
        long used = Kinds.CREW_ORBIT.equals(kind) ? expended() : 0;
        long prop = Kinds.CREW_ORBIT.equals(kind) ? propellant() : Kinds.stack(kind) ? heavyPropellant() + (Kinds.ARGOSY_MOON.equals(kind) ? argosyMoonLoad() : 0) : 0;
        for (Tag t : l) {
            CompoundTag e = (CompoundTag) t;
            if (!kind.equals(e.getString("kind")) || !OPEN.equals(e.getString("state")) || e.getLong("fee") == fee) continue;
            price(e, fee, used, prop);
            changed = true;
        }
        if (!has || count <= 0 || nations.isEmpty() || o.contains(kind + "Day") && o.getLong(kind + "Day") == day) return changed;
        o.putLong(kind + "Day", day);
        Random r = new Random(owner.hashCode() * 13L + day * 5_555L + kind.hashCode());
        for (int i = 0; i < count; i++) {
            String[] n = nations.get(r.nextInt(nations.size()));
            CompoundTag e = offer(nextId(bag), kind, n[0], n[1] + " Space Agency", day);
            e.putString("vehicle", Kinds.stack(kind) ? "Anvil" : Kinds.CREW_ORBIT.equals(kind) ? "Heron" : Kinds.CREW_MOON.equals(kind) ? "Moon Lander" : "cargo ship");
            price(e, fee, used, prop);
            e.putString("sat", "");
            e.putString("supply", switch (kind) {
                case Kinds.CREW_ORBIT -> "Their crew rides in your capsule: keep it fitted at the gantry.";
                case Kinds.CREW_MOON -> "Their crew rides along: fly your Moon Lander down yourself.";
                case Kinds.ARGOSY_ORBIT -> "Their crew rides along. It pays when a player flies up with them.";
                case Kinds.ARGOSY_MOON -> "Their crew rides along. It pays when a player lands on the Moon.";
                case Kinds.MOON_CARGO -> "Their pod goes on your next cargo flight (Moon Base Console).";
                default -> "They supply the load. It pays when the Argosy deploys it.";
            });
            l.add(e);
        }
        return true;
    }
    private static void price(CompoundTag e, long fee, long used, long prop) {
        e.putLong("fee", fee);
        e.putLong("expended", used);
        e.putLong("propellant", prop);
        e.putLong("pay", pay(fee, used, prop, 0));
    }

    /**
     * What flying this job uses up, at list price as it is now: parts, propellant, the satellite you supply, and the service afterwards.
     * moon = one Moon load for a lander, cargo = the charge for a cargo flight.
     */
    static long cost(CompoundTag offer, long moon, long cargo) {
        String kind = offer.getString("kind"), sat = offer.getString("sat");
        if (Kinds.MOON_CARGO.equals(kind)) return cargo;
        if (Kinds.stack(kind)) return heavyPropellant() + 2 * service() + (Kinds.ARGOSY_MOON.equals(kind) ? moon * Trip.ARGOSY_FUEL : 0);
        return expended() + propellant() + service() + (sat.isEmpty() ? 0 : Prices.base(sat.contains(":") ? sat : "indcomplex:" + sat)) + (Kinds.CREW_MOON.equals(kind) ? moon : 0);
    }
    /** Books one government job taken by this person today. False = the day's number is used up. */
    static boolean count(CompoundTag bag, String person, long day, int most) {
        CompoundTag all = bag.getCompound("taken"), e = all.getCompound(person);
        int n = e.getLong("day") == day ? e.getInt("n") : 0;
        if (n >= most) return false;
        e.putLong("day", day);
        e.putInt("n", n + 1);
        all.put(person, e);
        bag.put("taken", all);
        return true;
    }
    static String bonus(String sat) {
        return sat.endsWith("comms_satellite") ? "cheaper shipping." : sat.endsWith("recon_satellite") ? "Satellite Console places." : "GPS on your screen.";
    }
    private static CompoundTag offer(int id, String kind, String nation, String customer, long day) {
        CompoundTag e = new CompoundTag();
        e.putInt("id", id);
        e.putString("kind", kind);
        e.putString("nation", nation);
        e.putString("customer", customer);
        e.putString("vehicle", "Heron");
        e.putString("state", OPEN);
        e.putLong("day", day);
        return e;
    }
}
