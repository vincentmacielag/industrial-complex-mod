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
import net.indcomplex.space.Kits;
import net.indcomplex.space.SpaceConfig;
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
                    : "You supply 1 " + satName(sat) + ": carry it to the mount and press Deliver.");
            l.add(e);
        }
        for (String sat : SATS) {
            CompoundTag e = offer(nextId(bag), OWN, "", "Your own satellite", day);
            e.putString("sat", sat);
            e.putString("supply", "No pay: " + bonus(sat) + " Carry 1 " + satName(sat) + " to the mount.");
            l.add(e);
        }
        return true;
    }
    static long heavyPropellant() { return value(net.indcomplex.space.Big.propellant(net.indcomplex.space.Big.ANVIL)); }
    static boolean isHeavy(CompoundTag offer) { return net.indcomplex.space.Big.HEAVY.equals(offer.getString("kind")); }
    /**
     * The "Heavy deploy" row: listed once a day, only to an owner with a built Anvil and Argosy (has). The customer supplies
     * the load and no part is used up, so pay = fee + 1.1 x propellant. Returns true if the list changed.
     */
    static boolean heavy(CompoundTag bag, String owner, long day, List<String[]> nations, boolean has) {
        CompoundTag o = owner(bag, owner);
        ListTag l = list(bag, owner);
        boolean changed = l.removeIf(t -> isHeavy((CompoundTag) t) && !ACCEPTED.equals(((CompoundTag) t).getString("state"))
                && ((CompoundTag) t).getLong("day") != day);
        if (!has || nations.isEmpty() || o.contains("heavyDay") && o.getLong("heavyDay") == day) return changed;
        for (Tag t : l) if (isHeavy((CompoundTag) t)) return changed;
        o.putLong("heavyDay", day);
        String[] n = nations.get(new Random(owner.hashCode() * 17L + day * 7_777L).nextInt(nations.size()));
        CompoundTag e = offer(nextId(bag), net.indcomplex.space.Big.HEAVY, n[0], n[1] + " Space Agency", day);
        e.putString("vehicle", "Anvil");
        e.putLong("fee", net.indcomplex.space.Big.HEAVY_FEE);
        e.putLong("expended", 0);
        e.putLong("propellant", heavyPropellant());
        e.putLong("pay", pay(net.indcomplex.space.Big.HEAVY_FEE, 0, heavyPropellant(), 0));
        e.putString("sat", "");
        e.putString("supply", "Heavy deploy: they supply the load. You fly it on your Anvil and Argosy.");
        l.add(e);
        return true;
    }
    /** A crew or Moon job: listed once a day per kind, only to an owner who has what flies it. Returns true if the list changed. */
    static boolean crew(CompoundTag bag, String owner, long day, List<String[]> nations, String kind, boolean has) {
        CompoundTag o = owner(bag, owner);
        ListTag l = list(bag, owner);
        boolean changed = l.removeIf(t -> kind.equals(((CompoundTag) t).getString("kind")) && !ACCEPTED.equals(((CompoundTag) t).getString("state"))
                && ((CompoundTag) t).getLong("day") != day);
        if (!has || nations.isEmpty() || o.contains(kind + "Day") && o.getLong(kind + "Day") == day) return changed;
        for (Tag t : l) if (kind.equals(((CompoundTag) t).getString("kind"))) return changed;
        o.putLong(kind + "Day", day);
        String[] n = nations.get(new Random(owner.hashCode() * 13L + day * 5_555L + kind.hashCode()).nextInt(nations.size()));
        CompoundTag e = offer(nextId(bag), kind, n[0], n[1] + " Space Agency", day);
        boolean orbit = net.indcomplex.moon2.Kinds.CREW_ORBIT.equals(kind), crewMoon = net.indcomplex.moon2.Kinds.CREW_MOON.equals(kind);
        long fee = orbit ? net.indcomplex.moon2.Kinds.CREW_ORBIT_FEE : crewMoon ? net.indcomplex.moon2.Kinds.CREW_MOON_FEE : net.indcomplex.moon2.Kinds.MOON_CARGO_FEE;
        long used = orbit ? expended() : 0, prop = orbit ? propellant() : 0;
        e.putString("vehicle", orbit ? "Heron" : crewMoon ? "Moon Lander" : "cargo ship");
        e.putLong("fee", fee);
        e.putLong("expended", used);
        e.putLong("propellant", prop);
        e.putLong("pay", pay(fee, used, prop, 0));
        e.putString("sat", "");
        e.putString("supply", orbit ? "Their astronauts ride your crew capsule: keep it fitted at the gantry and launch a Heron."
                : crewMoon ? "Their astronauts ride your Moon Lander: fly it to the Moon yourself."
                : "Their pod goes up with your next cargo flight (Moon Base Console, Launch).");
        l.add(e);
        return true;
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
