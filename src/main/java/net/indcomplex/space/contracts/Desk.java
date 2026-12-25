/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.contracts;

import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.factions.Nation;
import net.indcomplex.space.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/** SpaceApi.Money and the console's "contracts" tab. Every button is checked here again on the server. */
final class Desk implements SpaceApi.Money, ConsoleTabs.Source {
    static final int MIN_STANDING = -20;

    private static List<String[]> nations(ServerPlayer p) {
        List<String[]> out = new ArrayList<>();
        for (Nation n : Nation.list()) if (Hooks.standing.get(p, n.id()) >= MIN_STANDING) out.add(new String[] {n.id(), Nation.shortName(n.id())});
        return out;
    }

    @Override public ListTag offers(ServerPlayer p, String owner) {
        ListTag out = new ListTag();
        SpaceData d = SpaceData.get(p.server);
        if (d.broken() || !OwnerKey.isMember(owner, p.getUUID())) return out;
        CompoundTag bag = d.bag(SpaceData.BAG_OFFERS);
        if (Payouts.on() && Offers.refresh(bag, owner, Bank.day(p.server), nations(p), SpaceConfig.offersPerDay())) d.setDirty();
        if (Big.on() && SpaceConfig.offersPerDay() > 0 && Offers.heavy(bag, owner, Bank.day(p.server), nations(p), hasStack(d, owner))) d.setDirty();
        if (net.indcomplex.moon2.Moon2.on() && SpaceConfig.offersPerDay() > 0) crewRows(p, d, bag, owner);
        for (Tag t : Offers.list(bag, owner)) if (Offers.OPEN.equals(((CompoundTag) t).getString("state"))) out.add(t.copy());
        return out;
    }

    private static void crewRows(ServerPlayer p, SpaceData d, CompoundTag bag, String owner) {
        boolean capsule = false, lander = false, heron = false, cabin = false;
        for (var e : net.indcomplex.space.crew.TripData.get(p.server).gantries.entrySet()) {
            if (!OwnerKey.of(p.server.overworld(), e.getKey()).equals(owner)) continue;
            capsule |= !e.getValue().capsule.isEmpty();
            lander |= !e.getValue().lander.isEmpty();
            cabin |= net.indcomplex.space.crew.Trip.fitted(e.getValue());
        }
        for (Vehicle v : d.vehicles.values()) heron |= v.owner.equals(owner) && Kits.HERON.equals(v.type) && net.indcomplex.space.site.Assembly.built(v);
        boolean crewed = net.indcomplex.space.crew.Trip.on();
        long day = Bank.day(p.server);
        boolean argosy = cabin && Big.on() && hasStack(d, owner);      // lands itself: no Moon Lander
        boolean changed = Offers.crew(bag, owner, day, nations(p), net.indcomplex.moon2.Kinds.CREW_ORBIT, crewed && (capsule && heron || argosy));
        changed |= Offers.crew(bag, owner, day, nations(p), net.indcomplex.moon2.Kinds.CREW_MOON, crewed && (capsule && lander && heron || argosy));
        changed |= Offers.crew(bag, owner, day, nations(p), net.indcomplex.moon2.Kinds.MOON_CARGO,
                net.indcomplex.core.Lanes.on("moonbase") && net.indcomplex.moonbase.Base.owners(p.server).contains(owner));
        if (changed) d.setDirty();
    }

    /** True when this owner has a built Anvil and a built Argosy, wherever they are. */
    static boolean hasStack(SpaceData d, String owner) {
        boolean booster = false, ship = false;
        for (Vehicle v : d.vehicles.values()) {
            if (!v.owner.equals(owner) || !net.indcomplex.space.site.Assembly.built(v)) continue;
            booster |= Big.ANVIL.equals(v.type);
            ship |= Big.ARGOSY.equals(v.type);
        }
        return booster && ship;
    }

    private static boolean heronOut(SpaceData d, String owner) {
        for (Flight f : d.flightsOf(owner)) if (f.active() && (Profiles.ORBIT.equals(f.profile) || Big.ASCENT.equals(f.profile))) return true;
        return false;
    }

    @Override public String accept(ServerPlayer p, String owner, int offerId) {
        if (!Payouts.on() && !Big.on()) return "Rockets are switched off on this server, so there are no new jobs.";
        SpaceData d = SpaceData.get(p.server);
        if (d.broken()) return "The space records could not be read, so no job can be taken; the server log says why.";
        if (!OwnerKey.isMember(owner, p.getUUID())) return "Only members of " + OwnerKey.name(p.server, owner) + " can take jobs for it.";
        offers(p, owner);   // today's list
        CompoundTag bag = d.bag(SpaceData.BAG_OFFERS);
        CompoundTag o = Offers.find(bag, owner, offerId);
        if (o == null || !Offers.OPEN.equals(o.getString("state"))) return "That offer is gone; pick one from the list as it is now.";
        if (Offers.isHeavy(o) ? !Big.on() : !Payouts.on()) return "Those rockets are switched off on this server, so that job cannot be taken.";
        if (Offers.accepted(bag, owner) != null) return "You already have a job: fly it, or press Give up first.";
        if (heronOut(d, owner)) return "A rocket is counting down or flying: take the next job when it is done.";
        String nation = o.getString("nation");
        if (!nation.isEmpty() && Hooks.standing.get(p, nation) < MIN_STANDING)
            return Nation.shortName(nation) + " won't deal with you: bring your standing with them back to " + MIN_STANDING + " by filling their orders.";
        if (!Offers.OWN.equals(o.getString("kind"))
                && !Offers.count(bag, OwnerKey.person(p.server, owner), Bank.day(p.server), SpaceConfig.offersPerDay()))
            return "You have taken your " + SpaceConfig.offersPerDay() + " government jobs for today (your companies count together): more can be taken tomorrow.";
        o.putString("state", Offers.ACCEPTED);
        o.putLong("acceptedDay", Bank.day(p.server));
        o.putUUID("by", p.getUUID());
        d.changed();
        return "";
    }

    String drop(ServerPlayer p, String owner) {
        SpaceData d = SpaceData.get(p.server);
        if (d.broken() || !OwnerKey.isMember(owner, p.getUUID())) return "You can't change the jobs of this account.";
        CompoundTag bag = d.bag(SpaceData.BAG_OFFERS);
        CompoundTag a = Offers.accepted(bag, owner);
        if (a == null) return "There is no job to give up.";
        if (heronOut(d, owner)) return "A rocket is counting down or flying with this job: wait until it is done.";
        if (a.getBoolean("flying")) return "The government pod is already on its way to the Moon: it pays when it lands.";
        if (Offers.OWN.equals(a.getString("kind"))) a.putString("state", Offers.OPEN);
        else {
            Payouts.standing(d, a.getUUID("by"), a.getString("nation"), -2, "space job given up");
            Offers.remove(bag, owner, a.getInt("id"));
        }
        d.changed();
        return "";
    }

    /** The accepted job as the mount and the launch read it. An "own satellite" job pays 0. */
    @Override public CompoundTag accepted(MinecraftServer s, String owner) {
        SpaceData d = SpaceData.get(s);
        if (d.broken()) return new CompoundTag();
        CompoundTag a = Offers.accepted(d.bag(SpaceData.BAG_OFFERS), owner);
        return a == null ? new CompoundTag() : a.copy();
    }

    @Override public CompoundTag quote(MinecraftServer s, String owner) {
        CompoundTag t = new CompoundTag();
        SpaceData d = SpaceData.get(s);
        if (d.broken()) return t;
        long used = Ledger.used(d.bag(SpaceData.BAG_WINDOW), OwnerKey.person(s, owner), System.currentTimeMillis());
        long held = Ledger.owed(d.bag(SpaceData.BAG_OWED), owner), cap = SpaceConfig.hourCap();
        CompoundTag a = accepted(s, owner);
        t.putLong("pay", a.getLong("pay"));
        t.putLong("cap", cap);
        t.putLong("used", used);
        t.putLong("held", held);
        ListTag lines = new ListTag();
        if (a.getLong("pay") > 0 && (net.indcomplex.moon2.Kinds.crew(a.getString("kind")) || net.indcomplex.moon2.Kinds.moon(a.getString("kind"))))
            lines.add(StringTag.valueOf(net.indcomplex.moon2.Kinds.words(a.getString("kind")) + " job: " + a.getString("customer") + " pays " + Money.fmt(a.getLong("pay")) + "."));
        else if (a.getLong("pay") > 0)
            lines.add(StringTag.valueOf((Offers.isHeavy(a) ? "Heavy job: " : "Heron job: ") + a.getString("customer") + " pays " + Money.fmt(a.getLong("pay"))
                    + (Offers.isHeavy(a) ? " when the Argosy deploys the load." : " when the satellite deploys.")));
        if (held > 0 || used >= cap / 2)
            lines.add(StringTag.valueOf("Hourly pay limit: " + Money.fmt(used) + " of " + Money.fmt(cap) + " used, " + Money.fmt(held) + " waiting."));
        t.put("lines", lines);
        return t;
    }

    // the console tab

    @Override public CompoundTag state(ServerPlayer p, String owner, BlockPos console) {
        CompoundTag t = new CompoundTag();
        t.put("offers", offers(p, owner));
        t.put("accepted", accepted(p.server, owner));
        t.put("quote", quote(p.server, owner));
        SpaceData d = SpaceData.get(p.server);
        ListTag sats = new ListTag();
        if (!d.broken()) sats = d.bag(SpaceData.BAG_SATELLITES).getList(owner, Tag.TAG_COMPOUND).copy();
        t.put("satellites", sats);
        return t;
    }

    @Override public String act(ServerPlayer p, String owner, BlockPos console, String act, CompoundTag data) {
        String no = switch (act) {
            case "accept" -> accept(p, owner, data.getInt("id"));
            case "drop" -> drop(p, owner);
            default -> "That button does nothing here.";
        };
        if (!no.isEmpty()) return no;
        if (!act.equals("accept")) return "Job given up.";
        SpaceData d = SpaceData.get(p.server);
        CompoundTag a = Offers.accepted(d.bag(SpaceData.BAG_OFFERS), owner);
        if (a != null && (net.indcomplex.moon2.Kinds.crew(a.getString("kind")) || net.indcomplex.moon2.Kinds.moon(a.getString("kind"))))
            return "Job accepted. " + a.getString("supply");
        return "Job accepted: now get the " + (a != null && Offers.isHeavy(a) ? "Anvil and Argosy" : "Heron") + " ready on your mount.";
    }
}
