/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.site;

import net.indcomplex.core.Companies;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.moon2.Capsules;
import net.indcomplex.moon2.Kinds;
import net.indcomplex.space.Big;
import net.indcomplex.space.Kits;
import net.indcomplex.space.SpaceApi;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.Vehicle;
import net.indcomplex.space.contracts.Payouts;
import net.indcomplex.space.crew.CrewInit;
import net.indcomplex.space.crew.MountCrew;
import net.indcomplex.space.crew.Trip;
import net.indcomplex.space.crew.TripData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** From an empty mount to liftoff in six steps: what is done, the one next thing and its button, and the crew side of the mount. */
final class MountPlan {
    private MountPlan() {}
    static final int ROCKET = 1, MISSION = 2, PARTS = 3, BUILD = 4, PROPELLANT = 5, LAUNCH = 6;

    /** One thing "Buy all" pays for. s = the kit row's stage, "crew" for a capsule. */
    record Buy(String s, String id, int n, long unit) {}

    static boolean handles(String act, CompoundTag data) {
        return switch (act) {
            case "pick", "mission", "justfly", "buyall", "accept", "giveup", "crew_board", "crew_fit", "crew_lander", "crew_fuel", "crew_invite" -> true;
            case "order" -> data.getString("s").equals("crew");
            default -> false;
        };
    }

    static String act(ServerPlayer p, SpaceData d, BlockPos pos, String owner, Vehicle v, boolean big, String act, CompoundTag data) {
        MinecraftServer s = p.server;
        if (act.equals("giveup")) { String no = Payouts.giveUp(p, owner); return no.isEmpty() ? "Job given up." : no; }
        if (d.activeFlightAt(pos) != null) return "Not during a countdown or flight.";
        if (act.equals("pick")) {
            if (v != null || Assembly.shipStands(d, pos, owner)) return "A rocket already stands here: take it apart first.";
            String t = data.getString("pick");
            if (!t.equals(Kits.CRICKET) && !t.equals(Kits.HERON) && !t.equals(Big.ANVIL)) return "";
            if (!t.equals(Mission.type(d, pos, owner))) Mission.setType(d, pos, owner, t);
            return "";
        }
        if (act.equals("mission")) {
            String m = data.getString("m");
            if (!m.equals(Mission.SAT) && !m.equals(Mission.CREW) && !m.equals(Mission.FLY)) return "";
            if (!m.equals(Mission.chosen(d, pos, owner))) Mission.choose(d, pos, owner, m);
            return "";
        }
        if (act.equals("justfly")) { Mission.choose(d, pos, owner, Mission.FLY); return ""; }
        if (act.equals("accept")) { String no = SpaceApi.money.accept(p, owner, data.getInt("id")); return no.isEmpty() ? "Job accepted: this mount flies it." : no; }
        if (act.equals("buyall") || act.equals("order")) return buy(Hands.of(p), d, pos, owner, v, big, data.getString("type"), act.equals("order"), data.getLong("total"));
        BlockPos g = MountCrew.gantry(s, pos, owner);
        if (g == null) return "There is no Crew Gantry within 48 blocks of this mount.";
        String said = switch (act) {
            case "crew_board" -> Trip.gantry(p, g, "board");
            case "crew_fit" -> Trip.gantry(p, g, big ? "fit_deck" : "fit_capsule");
            case "crew_lander" -> Trip.gantry(p, g, "fit_lander");
            case "crew_fuel" -> Trip.gantry(p, g, "fuel");
            case "crew_invite" -> data.hasUUID("who") ? MountCrew.invite(p, pos, g, data.getUUID("who")) : "";
            default -> "";
        };
        d.changed();     // the capsule on the pad is drawn from this
        return said;
    }

    // ------------------------------------------------------------------ buying
    private static boolean crewed(MinecraftServer s, SpaceData d, BlockPos pos, String owner, boolean big) {
        return big ? Mission.crewKind(SpaceApi.money.accepted(s, owner).getString("kind")) : Mission.of(s, d, pos, owner).equals(Mission.CREW);
    }

    /** Everything still missing on this rocket that is for sale here. onlyCrew = just the capsules. */
    static List<Buy> buys(MinecraftServer s, SpaceData d, BlockPos pos, String owner, Vehicle booster, Vehicle ship, boolean big, boolean onlyCrew) {
        List<Buy> out = new ArrayList<>();
        if (!onlyCrew) {
            if (!Assembly.built(booster)) add(out, "kit", Kits.reusable(booster.type), booster.delivered, booster.bought);
            add(out, "upper", Kits.expended(booster.type), booster.upper, booster.upperBought);
            String sat = Assembly.wantedSatellite(s, booster);
            if (!sat.isEmpty()) add(out, "sat", Map.of(sat, 1), booster.upper, booster.upperBought);
            if (ship != null && !Assembly.built(ship)) add(out, "ship", Big.ARGOSY_KIT, ship.delivered, ship.bought);
        }
        if (Trip.on() && !Kits.CRICKET.equals(booster.type) && (onlyCrew || crewed(s, d, pos, owner, big))) {
            BlockPos g = MountCrew.gantry(s, pos, owner);
            int n = MountCrew.need(big) - MountCrew.have(MountCrew.at(s, g), big);
            if (g != null && n > 0 && MountCrew.price() > 0) out.add(new Buy("crew", MountCrew.CAPSULE, n, MountCrew.price()));
        }
        return out;
    }
    private static void add(List<Buy> out, String stage, Map<String, Integer> need, ListTag list, CompoundTag bought) {
        for (var e : need.entrySet()) {
            int n = e.getValue() - Assembly.have(list, bought, e.getKey());
            long unit = Assembly.atlasPrice(e.getKey());
            if (n > 0 && unit > 0) out.add(new Buy(stage, e.getKey(), n, unit));
        }
    }
    static long total(List<Buy> l) { long t = 0; for (Buy b : l) t += b.unit * b.n; return t; }

    /** One charge for all of it, and only then the parts: nothing is half bought. */
    static String buy(Hands p, SpaceData d, BlockPos pos, String owner, Vehicle v, boolean big, String type, boolean onlyCrew, long shown) {
        if (big ? !Big.on() : !Assembly.on()) return big ? Big.OFF : Assembly.OFF;
        if (v != null && v.state == Vehicle.State.FLYING || d.activeFlightAt(pos) != null) return "Not during a countdown or flight.";
        Vehicle booster = big ? MountMenu.anvil(v, pos, owner) : MountMenu.orNew(v, pos, owner, type), ship = big ? MountMenu.argosy(d, pos, owner) : null;
        if (ship != null && ship.state == Vehicle.State.FLYING && !onlyCrew) ship = null;
        List<Buy> l = buys(p.server, d, pos, owner, booster, ship, big, onlyCrew);
        long total = total(l);
        if (total <= 0) return onlyCrew ? "There is nothing to buy: no Crew Gantry stands here, or the capsule is fitted already." : "Nothing that is still missing is for sale here.";
        if (shown != total) return "The price is now $" + String.format("%,d", total) + ": press the button again if that is fine.";
        if (!p.charge(total, "Atlas Aerospace: " + (onlyCrew ? "Crew Capsule" : "rocket parts"))) return "That costs $" + String.format("%,d", total) + " and you can't afford it.";
        int n = 0, caps = 0;
        boolean onShip = false;
        for (Buy b : l) {
            n += b.n;
            if (b.s.equals("crew")) { caps += b.n; continue; }
            CompoundTag into = b.s.equals("ship") ? ship.bought : b.s.equals("kit") ? booster.bought : booster.upperBought;
            into.putInt(b.id, into.getInt(b.id) + b.n);
            onShip |= b.s.equals("ship");
        }
        if (caps > 0) MountCrew.fitBought(p.server, MountCrew.gantry(p.server, pos, owner), big, caps);
        if (n > caps) {
            Assembly.recountGrades(booster, p.server.registryAccess());
            if (ship != null) Assembly.recountGrades(ship, p.server.registryAccess());
            if (big) MountMenu.keepStack(d, pos, booster, ship, onShip); else MountMenu.keep(d, booster);
        }
        d.changed();
        return "Bought and fitted: " + n + (n == 1 ? " part" : " parts") + " for $" + String.format("%,d", total) + ".";
    }

    // ------------------------------------------------------------------ where a part comes from
    private static final Map<String, String> FROM = new HashMap<>();
    private static long fromDay = -1;
    static String from(MinecraftServer s, String id) {
        long day = Bank.day(s);
        if (day != fromDay) { FROM.clear(); fromDay = day; }
        return FROM.computeIfAbsent(id, k -> {
            if (Assembly.atlasPrice(k) > 0) return "Atlas Aerospace";
            for (Companies.Company c : Companies.ALL.values())
                if (c.kind() == Companies.Kind.SUPPLIER && Catalog.sells(c.id(), k, day)) return "Buy: " + c.name();
            var job = Jobs.producing(Assembly.item(k));
            if (job.isPresent()) {
                MachineType best = null;
                for (MachineType m : MachineType.values()) if (m.canRun(job.get()) && (best == null || m.price < best.price)) best = m;
                return "Make: " + (best == null ? "on your machines" : best.display);
            }
            return "Make or buy it";
        });
    }

    // ------------------------------------------------------------------ what the screen shows
    private record Next(int step, String text, String label, String act, long money) {}
    private static Next say(int step, String text) { return new Next(step, text, "", "", 0); }

    /** Adds the crew side, the offers, the prices and the next step to the mount's state. v = what stands there or null, shown = its record or a new one. */
    static void fill(ServerPlayer p, SpaceData d, BlockPos pos, String owner, Vehicle v, Vehicle shown, Vehicle ship, boolean big, CompoundTag t) {
        MinecraftServer s = p.server;
        boolean cricket = Kits.CRICKET.equals(shown.type);
        for (Tag x : t.getList("kit", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) x;
            r.putInt("carry", p.getInventory().countItem(Assembly.item(r.getString("id"))));
            r.putString("from", from(s, r.getString("id")));
        }
        boolean picked = t.getBoolean("has") || !Mission.type(d, pos, owner).isEmpty();
        t.putBoolean("picked", picked);
        String mission = Mission.of(s, d, pos, owner);
        t.putString("mission", mission);
        CompoundTag job = SpaceApi.money.accepted(s, owner);
        if (!job.isEmpty()) {
            CompoundTag j = offer(Payouts.view(s, owner, p.getUUID(), job));
            boolean flies = big ? j.getString("cat").equals("heavy") || Trip.on() && j.getString("cat").equals(Mission.CREW) : !cricket && (Mission.flies(Mission.chosen(d, pos, owner), job) || Kinds.CREW_MOON.equals(job.getString("kind")) && mission.equals(Mission.CREW));
            j.putBoolean("flies", flies);
            String kind = job.getString("kind");
            j.putString("how", !flies ? "" : Kinds.crewMoon(kind) ? "It is paid when a player lands on the Moon: take a seat, and in orbit press Fly to the Moon."
                    : big && Kinds.crewOrbit(kind) ? "It is paid once, when a player rides the Argosy to orbit. With empty seats it pays nothing." : "");
            t.put("job", j);
        } else {
            ListTag l = new ListTag();
            for (Tag o : SpaceApi.money.offers(p, owner)) { CompoundTag j = offer((CompoundTag) o); if (((CompoundTag) o).getString("group").equals(big ? "big" : "heron")) l.add(j); }
            t.put("offers", l);
        }
        List<Buy> buys = cricket ? List.of() : buys(s, d, pos, owner, shown, ship, big, false);
        t.putLong("buyTotal", total(buys));

        // the crew
        boolean trips = Trip.on() && !cricket;
        t.putBoolean("crewOn", trips);
        BlockPos g = trips ? MountCrew.gantry(s, pos, owner) : null;
        TripData.Gantry gan = MountCrew.at(s, g);
        int need = MountCrew.need(big), have = MountCrew.have(gan, big);
        boolean moonJob = Kinds.crewMoon(job.getString("kind"));
        if (trips) {
            t.putBoolean("gantry", g != null);
            t.putLong("gantryPrice", CrewInit.GANTRY_PRICE);
            t.putInt("caps", have); t.putInt("capsNeed", need);
            t.putInt("capsCarry", p.getInventory().countItem(CrewInit.CAPSULE.get()));
            t.putLong("capsPrice", have < need ? MountCrew.price() * (need - have) : 0);
            t.putBoolean("lander", gan != null && !gan.lander.isEmpty());
            t.putInt("landerCarry", p.getInventory().countItem(CrewInit.LANDER_ITEM.get()));
            t.putIntArray("moonLoad", MountCrew.moonLoad(p, gan, big));
            t.putInt("seatMax", big ? Trip.ARGOSY_SEATS : Trip.SEATS);
            t.putBoolean("seated", gan != null && gan.seats.contains(p.getUUID()));
            ListTag seats = new ListTag(), near = new ListTag();
            if (gan != null) for (UUID u : gan.seats) seats.add(StringTag.valueOf(MountCrew.name(s, u)));
            for (ServerPlayer q : MountCrew.near(p, pos, gan)) {
                CompoundTag c = new CompoundTag();
                c.putUUID("who", q.getUUID()); c.putString("name", q.getScoreboardName());
                c.putBoolean("asked", gan != null && gan.guests.contains(q.getUUID()));
                near.add(c);
            }
            t.put("seats", seats); t.put("near", near);
            String look = have < need ? g == null ? "No capsule on the rocket yet: it needs a Crew Gantry first." : "No capsule on the rocket yet: fit or buy one here."
                    : big ? "The crew cabin is fitted." : !Assembly.built(shown) || !Assembly.upperComplete(shown) || shown.state != Vehicle.State.READY
                    ? "The capsule is fitted. It goes on top as soon as the upper stage is built." : Capsules.on(s, pos, owner) ? "The capsule sits on top of the rocket."
                    : "The capsule is fitted, but this flight carries a satellite under a fairing.";
            t.putString("look", look);
        }

        Next n = next(p, d, pos, owner, v, shown, ship, big, t, mission, job, total(buys), g, have >= need, moonJob);
        t.putInt("step", n.step);
        t.putString("next", n.text); t.putString("nextLabel", n.label); t.putString("nextAct", n.act); t.putLong("nextMoney", n.money);
    }

    private static CompoundTag offer(CompoundTag o) {
        CompoundTag j = new CompoundTag();
        String kind = o.getString("kind");
        j.putInt("id", o.getInt("id"));
        j.putString("who", o.getString("customer"));
        j.putString("kind", switch (kind) {
            case Kinds.CREW_ORBIT, Kinds.ARGOSY_ORBIT -> "Crew to orbit";
            case Kinds.CREW_MOON, Kinds.ARGOSY_MOON -> "Crew to the Moon";
            case Big.HEAVY -> "Heavy cargo to orbit";
            case Kinds.MOON_CARGO -> "Moon cargo delivery";
            default -> kind.isEmpty() ? "" : Character.toUpperCase(kind.charAt(0)) + kind.substring(1).replace('_', ' ') + (kind.equals("own") ? "" : " satellite");
        });
        if (kind.equals("own")) j.putString("kind", Assembly.itemName(id(o.getString("sat"))));
        j.putString("cat", Kinds.MOON_CARGO.equals(kind) ? "" : Big.HEAVY.equals(kind) ? "heavy" : Mission.crewKind(kind) ? Mission.CREW : Mission.SAT);
        for (String k : new String[] {"pay", "cost", "staff", "keep"}) j.putLong(k, o.getLong(k));
        j.putString("no", o.getString("no"));
        j.putString("supply", o.getString("supply"));
        return j;
    }
    private static String id(String sat) { return sat.contains(":") ? sat : "indcomplex:" + sat; }

    private static boolean offered(CompoundTag t, String cat) {
        for (Tag x : t.getList("offers", Tag.TAG_COMPOUND)) if (((CompoundTag) x).getString("cat").equals(cat)) return true;
        return false;
    }
    private static String clock(long ticks) { long x = (ticks + 19) / 20; return x / 60 + ":" + String.format("%02d", x % 60); }

    private static Next next(ServerPlayer p, SpaceData d, BlockPos pos, String owner, Vehicle v, Vehicle shown, Vehicle ship, boolean big, CompoundTag t,
                             String mission, CompoundTag job, long buyTotal, BlockPos gantry, boolean cabin, boolean moonJob) {
        MinecraftServer s = p.server;
        boolean heron = Kits.HERON.equals(shown.type);
        if (t.getBoolean("running"))
            return t.getBoolean("counting") ? new Next(LAUNCH, t.getBoolean("seated") ? "Countdown: you are aboard. Stay near the gantry." : "Countdown: step at least 24 blocks away from the mount.", "ABORT", "abort", 0)
                    : say(LAUNCH, "The rocket is flying.");
        if (big ? !Big.on() : !Assembly.on()) return say(ROCKET, big ? Big.OFF : Assembly.OFF);
        if (!t.getBoolean("picked")) return say(ROCKET, "Choose the rocket you want to build.");
        if (big && Big.inOrbit(ship)) {
            String no = t.getString("returnPoll");
            return no.isEmpty() ? new Next(LAUNCH, "Your Argosy is in orbit. Bring it home before the next launch.", "Bring it home", "return", 0) : say(LAUNCH, "Your Argosy is in orbit. " + no);
        }
        for (Assembly.Need n : Assembly.needs(d, pos, owner, shown.type))
            if (!n.ok()) return say(ROCKET, "Place " + (n.need() - n.have() == 1 ? "a " : n.need() - n.have() + " more: ") + n.label() + ", " + n.text() + ". Hartmann Machine Tools sells it (Market tablet).");
        if (t.getBoolean("damaged")) return new Next(ROCKET, "The tower is bent: bring the repair parts listed under Parts, then repair it.", "Repair tower", "repair", 0);
        // the flight
        if (heron) {
            String jk = job.getString("kind");
            if ((Kinds.stack(jk) || Kinds.MOON_CARGO.equals(jk)) && !mission.equals(Mission.FLY))
                return new Next(MISSION, Kinds.stack(jk) ? "Your accepted job flies on an Anvil with an Argosy, not on a Heron. This one can fly without a job."
                        : "Your accepted job goes with a cargo flight from the Moon Base Console, not on a Heron. This one can fly without a job.", "Just fly", "justfly", 0);
            if (mission.isEmpty()) return say(MISSION, "Choose what this flight is for: a satellite job, people, or just for fun.");
            boolean crewReady = cabin && Assembly.built(shown);
            if (job.isEmpty() && mission.equals(Mission.SAT))
                return say(MISSION, offered(t, Mission.SAT) ? "Accept a satellite job here, or choose No job, just fly." : "No satellite job is open: new ones come tomorrow. You can also just fly.");
            if (job.isEmpty() && mission.equals(Mission.CREW) && (crewReady || offered(t, Mission.CREW)))
                return say(MISSION, offered(t, Mission.CREW) ? "A government wants to fly people: accept the job here." : "No crew job is open today: a new one comes tomorrow. You can also just fly.");
            if (!job.isEmpty() && !t.getCompound("job").getBoolean("flies") && !mission.equals(Mission.FLY))
                return say(MISSION, "Your accepted job needs the other kind of flight: choose " + (Mission.crewKind(jk) ? "Crew job" : "Satellite job") + ", or No job, just fly.");
        }
        // service after a flight
        Vehicle[] both = ship == null ? new Vehicle[] {shown} : new Vehicle[] {shown, ship};
        for (Vehicle x : both) if (x.state == Vehicle.State.NEEDS_SERVICE) {
            if (x.readyAt > 0) return say(BUILD, "The " + Assembly.typeName(x.type) + " is being serviced: " + clock(x.readyAt - s.overworld().getGameTime()) + " left.");
            StringBuilder miss = new StringBuilder();
            for (var e : MountMenu.serviceParts(s, x).entrySet()) if (p.getInventory().countItem(Assembly.item(e.getKey())) < e.getValue())
                miss.append(miss.isEmpty() ? "" : ", ").append(e.getValue()).append(' ').append(Assembly.itemName(e.getKey()));
            return miss.isEmpty() ? new Next(BUILD, "The " + Assembly.typeName(x.type) + " flew: service it (you carry the parts).", "Start service", "service", 0)
                    : say(BUILD, "The " + Assembly.typeName(x.type) + " flew and needs service: carry " + miss + " here.");
        }
        // parts
        boolean carry = false, missing = false;
        for (Tag x : t.getList("kit", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) x;
            if (!java.util.Set.of("kit", "upper", "sat", "ship").contains(r.getString("s")) || r.getInt("have") >= r.getInt("need")) continue;
            missing = true;
            carry |= r.getInt("carry") > 0;
        }
        String sat = heron ? Assembly.stackedSatellite(shown) : "";
        if (!sat.isEmpty() && !sat.equals(Assembly.wantedSatellite(s, shown)))
            return new Next(PARTS, "A " + Assembly.itemName(sat) + " is on the rocket and this flight does not carry it.", "Take it back", "satback", 0);
        if (carry) return new Next(PARTS, "You carry parts this rocket needs: put them on.", "Put parts on", "deliver", 0);
        boolean bigCrew = big && Trip.on() && Mission.crewKind(job.getString("kind")), wantCrew = bigCrew || heron && mission.equals(Mission.CREW) && Trip.on();
        if (wantCrew && gantry == null) return say(PARTS, "Place a Crew Gantry within 48 blocks of the mount. Hartmann Machine Tools sells it for $" + String.format("%,d", CrewInit.GANTRY_PRICE) + ".");
        if (wantCrew && !cabin && t.getInt("capsCarry") > 0) return new Next(PARTS, "You carry a Crew Capsule: fit it.", "Fit capsule", "crew_fit", 0);
        if (buyTotal > 0) return new Next(PARTS, "Buy what is for sale, or make it yourself: the list says how.", "Buy all", "buyall", buyTotal);
        if (missing) return say(PARTS, "Make or buy the parts still marked in the list, carry them here and put them on.");
        if (moonJob && wantCrew) {
            if (!big && !t.getBoolean("lander")) return t.getInt("landerCarry") > 0 ? new Next(PARTS, "You carry a Moon Lander: fit it.", "Fit lander", "crew_lander", 0)
                    : say(PARTS, "A Moon job needs a Moon Lander: make one on an Assembly Bay and carry it here.");
            int[] m = t.getIntArray("moonLoad");
            if (m[0] < m[1] || m[2] < m[3]) return new Next(PARTS, (big ? "For the Moon the Argosy also needs " : "The lander needs ") + m[1] + " Liquid Oxygen and " + m[3] + " Liquid Methane: carry them here (Bedrock Builders sells both).", big ? "Load for Moon" : "Load lander", "crew_fuel", 0);
        }
        // assembly
        for (Vehicle x : both) if (x.state == Vehicle.State.BUILDING && x.readyAt > 0)
            return say(BUILD, "The " + Assembly.typeName(x.type) + " is being built: " + clock(x.readyAt - s.overworld().getGameTime()) + " left.");
        for (Vehicle x : both) if (x.state == Vehicle.State.BUILDING) {
            long cost = big ? t.getLong("buildCost") : 0;
            int min = Math.max(1, Assembly.buildTicks(x) / 1200);
            return new Next(BUILD, "All parts are here. Assembly " + (cost > 0 ? "costs $" + String.format("%,d", cost) : "is free") + " and takes "
                    + (x.type.equals(Kits.CRICKET) ? "20 seconds" : "about " + min + " minutes") + ".", "Build", "build", cost);
        }
        // propellant
        StringBuilder dry = new StringBuilder();
        boolean some = false;
        for (Tag x : t.getList("kit", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) x;
            int n = r.getInt("need") - r.getInt("have");
            if (!r.getString("s").equals("prop") || n <= 0) continue;
            dry.append(dry.isEmpty() ? "" : " and ").append(n).append(' ').append(Assembly.itemName(r.getString("id")));
            some |= r.getInt("carry") > 0;
        }
        if (some) return new Next(PROPELLANT, "You carry propellant: load it.", "Load it", "load", 0);
        if (!dry.isEmpty()) return say(PROPELLANT, "Carry " + dry + " here. Bedrock Builders sells it (Market tablet).");
        // go
        if (big && !shown.staticFired) return new Next(LAUNCH, "A stack needs a passed static fire first: the engines run for a few seconds on the mount.", "Static fire", "test", 0);
        String hold = t.getString("poll");
        if (!hold.isEmpty()) return say(LAUNCH, "Hold: " + hold);
        String unpaid = wantCrew ? MountCrew.unpaid(p, pos, owner, big, job.getString("kind")) : "";
        if (!unpaid.isEmpty()) return t.getList("seats", Tag.TAG_STRING).isEmpty() ? new Next(LAUNCH, unpaid, "Board", "crew_board", 0) : say(LAUNCH, unpaid);
        if (moonJob && wantCrew) return new Next(LAUNCH, "Ready. In orbit press Fly to the Moon on the cabin panel: the job pays at the landing.", "LAUNCH", "go", 0);
        boolean seats = t.getBoolean("crewOn") && cabin && t.getList("seats", Tag.TAG_STRING).isEmpty();
        return new Next(LAUNCH, seats && !mission.equals(Mission.SAT) ? "Ready. Press Board first if you want to go along." : "Everything is ready.", big || heron ? "LAUNCH" : "HOP", "go", 0);
    }
}
