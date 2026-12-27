/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.site;

import net.indcomplex.economy.Bank;
import net.indcomplex.space.*;
import net.indcomplex.space.flight.BigLaunch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Map;

/** Server side of the mount screen (and of the test site screen, see TestSite). Every button ends here. */
public final class MountMenu {
    private MountMenu() {}

    static void handle(ServerPlayer p, BlockPos pos, String act, CompoundTag data) {
        ServerLevel lv = p.server.overworld();
        if (p.level() != lv || p.blockPosition().distSqr(pos) > (double) SiteNumbers.USE_REACH * SiteNumbers.USE_REACH || !lv.isLoaded(pos)) return;
        if (!(lv.getBlockState(pos).getBlock() instanceof PieceBlock b)) return;
        SpaceData d = SpaceData.get(p.server);
        if (d.broken()) { say(p, "The rocket records could not be read, so nothing can be changed; ask the server owner to look at the log."); return; }
        String owner = OwnerKey.of(lv, pos);
        if (owner.isEmpty()) { say(p, "This stands on land nobody owns: buy a land deed here first (Realty desk)."); return; }
        if (!OwnerKey.isMember(owner, p.getUUID())) { say(p, "This belongs to " + OwnerKey.name(p.server, owner) + "."); return; }
        if (d.piece(pos) == null) d.addPiece(pos, b.piece, lv.getBlockState(pos).getValue(PieceBlock.FACING), owner);
        d.setPieceOwner(pos, owner);
        if (b.piece.equals("flame_deflector")) TestSite.handle(p, d, pos, owner, act, data);
        else if (b.piece.equals("launch_mount")) mount(p, d, pos, owner, act, data);
    }

    private static void mount(ServerPlayer p, SpaceData d, BlockPos pos, String owner, String act, CompoundTag data) {
        Vehicle v = Assembly.claim(d, pos, owner);
        // the rocket picked for an empty mount is kept with the mount, not only in the open screen
        if (v == null && !Mission.type(d, pos, owner).isEmpty()) data.putString("type", Mission.type(d, pos, owner));
        if (act.equals("unload") || act.equals("dismantle") || act.equals("satback")) Hands.stopped.accept(p.server, pos);
        boolean stack = big(d, pos, owner, v, data.getString("type"));
        if (MountPlan.handles(act, data)) {
            String said = MountPlan.act(p, d, pos, owner, v, stack, act, data);
            String t = act.equals("pick") && !Mission.type(d, pos, owner).isEmpty() ? Mission.type(d, pos, owner) : stack ? Big.ANVIL : data.getString("type");
            SpaceNet.send(p, new SpaceNet.MountState(pos, state(p, d, pos, owner, t, said, false)));
            return;
        }
        if (stack && !act.equals("go") && !act.equals("abort")) {
            String said = bigAct(p, d, pos, owner, v, act, data);
            SpaceNet.send(p, new SpaceNet.MountState(pos, state(p, d, pos, owner, Big.ANVIL, said, act.equals("refresh"))));
            return;
        }
        String msg = switch (act) {
            case "open", "refresh" -> "";
            case "deliver" -> deliver(Hands.of(p), d, pos, owner, v, data.getString("type"));
            case "order" -> order(Hands.of(p), d, pos, owner, v, data.getString("type"), data.getString("id"), data.getString("s"), data.getLong("total"));
            case "build" -> build(Hands.of(p), d, v);
            case "load" -> load(Hands.of(p), d, pos, v);
            case "unload" -> unload(p, d, pos, v);
            case "service" -> service(Hands.of(p), d, v);
            case "satback" -> satBack(p, d, pos, v);
            case "dismantle" -> dismantle(p, d, pos, v);
            case "test" -> v == null ? "There is no rocket on this mount yet." : !Assembly.on() ? Assembly.OFF : SpaceApi.launch.testFire(p, v.id, pos);
            case "go" -> SpaceApi.launch.go(p, pos);
            case "abort" -> SpaceApi.launch.abort(p, pos);
            default -> "";
        };
        if (msg.isEmpty() && act.equals("test")) msg = "Static fire started: stand back and watch.";
        if (msg.isEmpty() && act.equals("go")) msg = "Countdown started.";   // the next line on the screen says where to stand
        if (msg.isEmpty() && act.equals("abort")) msg = "Countdown stopped. Nothing was lost.";
        SpaceNet.send(p, new SpaceNet.MountState(pos, state(p, d, pos, owner, data.getString("type"), msg, act.equals("refresh"))));
    }

    private static boolean busy(SpaceData d, BlockPos pos, Vehicle v) { return v != null && (v.state == Vehicle.State.FLYING || d.activeFlightAt(pos) != null); }

    public static CompoundTag consoleStep(ServerPlayer p, SpaceData d, BlockPos pos, String owner) {
        CompoundTag t = new CompoundTag();
        Vehicle v = Assembly.find(d, pos, owner);
        if (v == null || v.state != Vehicle.State.READY || d.activeFlightAt(pos) != null) return t;
        boolean big = Big.ANVIL.equals(v.type), some = false;
        StringBuilder dry = new StringBuilder();
        for (var e : (big ? Map.of(Kits.OXYGEN, Big.STACK_OXYGEN, Big.METHANE, Big.STACK_METHANE) : Kits.propellant(v.type)).entrySet()) {
            int n = e.getValue() - (e.getKey().equals(Kits.OXYGEN) ? v.oxygen : e.getKey().equals(Big.METHANE) ? Big.methane(v) : v.kerosene), carry = p.getInventory().countItem(Assembly.item(e.getKey()));
            if (n <= 0) continue;
            dry.append(dry.isEmpty() ? "Still to load: " : ", ").append(n).append(' ').append(Assembly.itemName(e.getKey())).append(" (you carry ").append(carry).append(')');
            some |= carry > 0;
        }
        boolean near = p.blockPosition().distSqr(pos) <= (double) SiteNumbers.USE_REACH * SiteNumbers.USE_REACH;
        if (!dry.isEmpty()) {
            t.putString("label", "Load propellant"); t.putString("act", some && near ? "load" : "");
            t.putString("text", dry + (near ? some ? "." : ". Bedrock Builders sells it (Market tablet)." : ". Come within " + SiteNumbers.USE_REACH + " blocks of the mount to load it."));
        } else if (!v.staticFired) { t.putString("label", "Static fire"); t.putString("act", "test"); t.putString("text", ""); }
        return t;
    }
    /** The same load and static fire as on the mount screen, pressed at the console. The caller has checked the owner. */
    public static String consoleAct(ServerPlayer p, SpaceData d, BlockPos pos, String owner, String act) {
        Vehicle v = Assembly.find(d, pos, owner);
        if (v == null) return "There is no rocket on this mount yet.";
        if (d.activeFlightAt(pos) != null) return "Not during a countdown or flight.";
        boolean big = Big.ANVIL.equals(v.type);
        if (act.equals("load")) {
            if (p.blockPosition().distSqr(pos) > (double) SiteNumbers.USE_REACH * SiteNumbers.USE_REACH || !p.serverLevel().isLoaded(pos)) return "Come within " + SiteNumbers.USE_REACH + " blocks of the mount to load it.";
            return big ? bigLoad(Hands.of(p), d, v) : load(Hands.of(p), d, pos, v);
        }
        String no = big ? bigTest(p, d, pos, v) : !Assembly.on() ? Assembly.OFF : SpaceApi.launch.testFire(p, v.id, pos);
        return no.isEmpty() ? "Static fire started. This page says how it went." : no;
    }

    /** The rocket to put parts on: the one standing there, or a new record of the chosen type (not yet saved). */
    static Vehicle orNew(Vehicle v, BlockPos pos, String owner, String type) {
        if (v != null) return v;
        Vehicle n = new Vehicle();
        n.type = Kits.HERON.equals(type) ? Kits.HERON : Kits.CRICKET;
        n.owner = owner;
        n.mountPos = pos.immutable();
        return n;
    }
    static void keep(SpaceData d, Vehicle v) { d.vehicles.put(v.id, v); d.changed(); }

    private static boolean big(SpaceData d, BlockPos pos, String owner, Vehicle v, String chosen) {
        if (v != null) return Big.ANVIL.equals(v.type);
        return Assembly.shipStands(d, pos, owner) || Big.ANVIL.equals(chosen) || chosen.isEmpty() && BigLaunch.inOrbit(d, pos, owner) != null;
    }
    /** The mount's Anvil, or a new record that is not yet saved. */
    static Vehicle anvil(Vehicle v, BlockPos pos, String owner) { return v != null ? v : fresh(Big.ANVIL, pos, owner); }
    /** The Argosy that belongs here, or a new record that is not yet saved. */
    static Vehicle argosy(SpaceData d, BlockPos pos, String owner) {
        Vehicle s = Assembly.shipFor(d, pos, owner);
        return s != null ? s : fresh(Big.ARGOSY, pos, owner);
    }
    private static Vehicle fresh(String type, BlockPos pos, String owner) {
        Vehicle n = new Vehicle();
        n.type = type;
        n.owner = owner;
        n.mountPos = pos.immutable();
        return n;
    }
    /** True when this saved record stands at this mount (not flying, not in orbit). */
    private static boolean here(SpaceData d, Vehicle v) { return d.vehicles.containsKey(v.id) && v.state != Vehicle.State.FLYING; }

    private static String bigAct(ServerPlayer p, SpaceData d, BlockPos pos, String owner, Vehicle old, String act, CompoundTag data) {
        if (act.equals("open") || act.equals("refresh")) return "";
        if (act.equals("return")) {
            String no = returnProblem(p, d, pos, owner);
            if (no.isEmpty()) no = ShipReturn.call.go(p, pos);
            return no.isEmpty() ? "Deorbit burn started: your Argosy is on its way." : no;
        }
        if (d.activeFlightAt(pos) != null) return "Not during a countdown or flight.";
        if (act.equals("repair")) return repair(Hands.of(p), d, pos, owner);
        Vehicle booster = anvil(old, pos, owner), ship = argosy(d, pos, owner);
        return switch (act) {
            case "deliver" -> bigDeliver(Hands.of(p), d, pos, booster, ship);
            case "order" -> bigOrder(Hands.of(p), d, pos, data.getString("s").equals("ship") ? ship : booster, booster, data.getString("id"), data.getLong("total"));
            case "build" -> data.getLong("total") != buildCost(d, booster, ship)
                    ? "The assembly price is $" + String.format("%,d", buildCost(d, booster, ship)) + "; press Build again if that is fine."
                    : bigBuild(Hands.of(p), d, booster, ship);
            case "load" -> bigLoad(Hands.of(p), d, booster);
            case "unload" -> bigUnload(p, d, booster);
            case "service" -> bigService(Hands.of(p), d, booster, ship);
            case "dismantle" -> data.getInt("take") != mask(apart(d, booster, ship), booster, ship)
                    ? "The rocket changed since that button was drawn; look at it and press Take apart again."
                    : bigDismantle(p, d, booster, ship);
            case "test" -> bigTest(p, d, pos, booster);
            default -> "";
        };
    }

    /** Saves both records as far as something is in them. The Anvil holds the mount, so a ship never stands without one. */
    static void keepStack(SpaceData d, BlockPos pos, Vehicle booster, Vehicle ship, boolean shipToo) {
        if (shipToo) { ship.mountPos = pos.immutable(); ship.restPos = null; keep(d, ship); }
        keep(d, booster);
    }

    static String bigDeliver(Hands p, SpaceData d, BlockPos pos, Vehicle booster, Vehicle ship) {
        if (!Big.on()) return Big.OFF;
        if (booster.state == Vehicle.State.FLYING) return "Not during a countdown or flight.";
        HolderLookup.Provider reg = p.server.registryAccess();
        var inv = p.getInventory();
        int n = 0, m = 0;
        if (!Assembly.built(booster)) n = Assembly.deliver(inv, booster.delivered, booster.bought, Big.ANVIL_KIT, reg);
        if (!Assembly.built(ship) && ship.state != Vehicle.State.FLYING) m = Assembly.deliver(inv, ship.delivered, ship.bought, Big.ARGOSY_KIT, reg);
        if (n + m == 0) return "You are not carrying any of the missing parts; the list shows what is still needed.";
        Assembly.recountGrades(booster, reg);
        Assembly.recountGrades(ship, reg);
        keepStack(d, pos, booster, ship, m > 0);
        return "Delivered " + n + " parts to the Anvil and " + m + " to the Argosy.";
    }

    static String bigOrder(Hands p, SpaceData d, BlockPos pos, Vehicle into, Vehicle booster, String id, long shown) {
        if (!Big.on()) return Big.OFF;
        if (into.state == Vehicle.State.FLYING || booster.state == Vehicle.State.FLYING) return "Not during a countdown or flight.";
        long unit = Assembly.atlasPrice(id);
        int n = missing(p, into, id, "kit");
        if (unit <= 0 || n <= 0) return "Atlas Aerospace has nothing like that to send for this rocket.";
        long total = unit * n;
        if (shown != total) return "The price changed to $" + String.format("%,d", total) + "; press the button again if that is fine.";
        if (!p.charge(total, "Atlas Aerospace: " + n + " " + Assembly.itemName(id))) return "That costs $" + String.format("%,d", total) + " and you can't afford it.";
        into.bought.putInt(id, into.bought.getInt(id) + n);
        Assembly.recountGrades(into, p.server.registryAccess());
        keepStack(d, pos, booster, into, Big.isShip(into));
        return "Atlas Aerospace fitted " + n + " " + Assembly.itemName(id) + " to your " + Assembly.typeName(into.type) + " for $" + String.format("%,d", total) + ".";
    }

    /** True when Build would start this record now. */
    private static boolean startable(SpaceData d, Vehicle v) {
        return here(d, v) && v.state == Vehicle.State.BUILDING && v.readyAt <= 0 && Assembly.boosterComplete(v);
    }
    /** The assembly money one press of Build takes: every record it would start. */
    static long buildCost(SpaceData d, Vehicle booster, Vehicle ship) {
        long sum = 0;
        for (Vehicle v : new Vehicle[] {booster, ship}) if (startable(d, v)) sum += AssemblyCost.due(v);
        return sum;
    }

    static String bigBuild(Hands p, SpaceData d, Vehicle booster, Vehicle ship) {
        if (!Big.on()) return Big.OFF;
        java.util.List<Vehicle> go = new java.util.ArrayList<>();
        StringBuilder started = new StringBuilder();
        for (Vehicle v : new Vehicle[] {booster, ship}) {
            if (!startable(d, v)) continue;
            go.add(v);
            started.append(started.length() == 0 ? "" : " and the ").append(Assembly.typeName(v.type));
        }
        if (go.isEmpty()) return "There is nothing to build: deliver or order the missing parts first.";
        long cost = buildCost(d, booster, ship);
        String price = "$" + String.format("%,d", cost);
        if (cost > 0) {
            if (p.payer == null) return "Assembly costs " + price + ": only a person can start it, with Build on the mount screen.";
            if (!p.charge(cost, "Assembly of the " + started)) return "Assembly costs " + price + " and you can't afford it. Nothing was started.";
        }
        for (Vehicle v : go) {
            long due = AssemblyCost.due(v);
            if (due > 0) AssemblyCost.paid(v, due, p.payer, p.company);
            v.readyAt = p.server.overworld().getGameTime() + Assembly.buildTicks(v);
        }
        d.changed();
        return "Assembly of the " + started + " started" + (cost > 0 ? " for " + price : "") + ".";
    }

    static String bigLoad(Hands p, SpaceData d, Vehicle booster) {
        if (!Big.on()) return Big.OFF;
        if (!here(d, booster)) return "Deliver the Anvil's parts first: its tanks hold the propellant.";
        int o = take(p, Kits.OXYGEN, Big.STACK_OXYGEN - booster.oxygen), m = take(p, Big.METHANE, Big.STACK_METHANE - Big.methane(booster));
        if (o + m == 0) return "You are not carrying the missing propellant (Liquid Oxygen and Liquid Methane from Bedrock Builders).";
        booster.oxygen += o;
        Big.setMethane(booster, Big.methane(booster) + m);
        d.changed();
        return "Loaded " + o + " Liquid Oxygen and " + m + " Liquid Methane.";
    }

    private static String bigUnload(ServerPlayer p, SpaceData d, Vehicle booster) {
        if (!here(d, booster) || booster.oxygen + booster.kerosene + Big.methane(booster) == 0) return "The tanks are empty.";
        drain(p, booster);
        d.changed();
        return "Propellant is back in your inventory.";
    }

    static String bigService(Hands p, SpaceData d, Vehicle booster, Vehicle ship) {
        if (!Big.on()) return Big.OFF;
        int started = 0, ticks = Kits.SERVICE_TICKS;
        String short_ = "";
        for (Vehicle v : new Vehicle[] {booster, ship}) {
            if (!here(d, v) || v.state != Vehicle.State.NEEDS_SERVICE || v.readyAt > 0) continue;
            String no = service(p, d, v, true);
            if (v.readyAt > 0) { started++; ticks = serviceTicks(p.server, v); } else short_ = no;
        }
        if (started == 0) return short_.isEmpty() ? "Nothing here needs service." : short_;
        return "Service started on " + started + (started == 1 ? " vehicle; " : " vehicles; ") + "it takes " + ticks / 1200 + " minutes."
                + (short_.isEmpty() ? "" : " The other one waits: " + short_);
    }

    /** What Take apart takes: the whole stack, but while one is building and the other is finished only the one building. */
    static java.util.List<Vehicle> apart(SpaceData d, Vehicle booster, Vehicle ship) {
        java.util.List<Vehicle> all = new java.util.ArrayList<>(), building = new java.util.ArrayList<>();
        boolean finished = false;
        for (Vehicle v : new Vehicle[] {booster, ship}) {
            if (!here(d, v)) continue;
            all.add(v);
            if (Assembly.built(v)) finished = true;
            else if (v.readyAt > 0) building.add(v);
        }
        return finished && !building.isEmpty() ? building : all;
    }
    private static int mask(java.util.List<Vehicle> taken, Vehicle booster, Vehicle ship) {
        return (taken.contains(booster) ? 1 : 0) + (taken.contains(ship) ? 2 : 0);
    }
    /** True when Take apart leaves a finished rocket standing. */
    private static boolean onlyOne(SpaceData d, java.util.List<Vehicle> taken, Vehicle booster, Vehicle ship) {
        return taken.size() == 1 && here(d, booster) && here(d, ship);
    }
    /** An Argosy never stands without an Anvil record: a stopped Anvil build beside a finished ship leaves an empty one. */
    static void removeApart(SpaceData d, java.util.List<Vehicle> taken, Vehicle booster, Vehicle ship) {
        boolean keepMount = onlyOne(d, taken, booster, ship) && taken.contains(booster);
        for (Vehicle v : taken) d.vehicles.remove(v.id);
        if (keepMount) keep(d, fresh(Big.ANVIL, booster.mountPos, booster.owner));
        d.changed();
    }

    private static String bigDismantle(ServerPlayer p, SpaceData d, Vehicle booster, Vehicle ship) {
        java.util.List<Vehicle> two = apart(d, booster, ship);
        boolean one = onlyOne(d, two, booster, ship);
        if (two.isEmpty()) return "There is no rocket on this mount.";
        HolderLookup.Provider reg = p.server.registryAccess();
        for (Vehicle v : two) {
            if (v.state == Vehicle.State.NEEDS_SERVICE) return "Service the " + Assembly.typeName(v.type) + " before taking it apart.";
            if (!Assembly.readable(v.delivered, reg) || !Assembly.readable(v.upper, reg))
                return "One stored part belongs to something this version does not have, so the rocket is kept as it is.";
        }
        long back = 0;
        for (Vehicle v : two) {
            back += AssemblyCost.refund(p.server, v, p.server.overworld().getGameTime());
            for (ItemStack s : Assembly.stacks(v.delivered, reg)) Bank.give(p, s);
            for (ItemStack s : Assembly.stacks(v.upper, reg)) Bank.give(p, s);
            drain(p, v);
        }
        removeApart(d, two, booster, ship);
        return (one ? "Stopped the " + Assembly.typeName(two.get(0).type) + " build; its own parts are back in your inventory and the finished rocket stays."
                : "Taken apart; your own parts are back in your inventory.")
                + (back > 0 ? " $" + String.format("%,d", back) + " of unused assembly money went back to who paid it." : "") + (Big.inOrbit(ship) ? " Your Argosy stays in orbit." : "");
    }

    /** A bent tower is named as such; everything else is the flight side's to say. */
    private static String returnProblem(ServerPlayer p, SpaceData d, BlockPos pos, String owner) {
        Tower t = Tower.find(d, pos, owner);
        return t != null && t.damaged() ? Tower.problem(d, pos, owner) : ShipReturn.call.poll(p, pos);
    }

    static String repair(Hands p, SpaceData d, BlockPos pos, String owner) {
        if (!Big.on()) return Big.OFF;
        Tower t = Tower.find(d, pos, owner);
        if (t == null || !t.damaged()) return "The tower here is not damaged.";
        var inv = p.getInventory();
        for (var e : TowerDamage.REPAIR.entrySet())
            if (inv.countItem(Assembly.item(e.getKey())) < e.getValue())
                return "Repair needs " + String.join(", ", TowerDamage.repairList()) + " in your inventory.";
        for (var e : TowerDamage.REPAIR.entrySet()) take(p, e.getKey(), e.getValue());
        TowerDamage.clear(d, t.base(), owner);
        return "The catch arms are straight again.";
    }

    private static String bigTest(ServerPlayer p, SpaceData d, BlockPos pos, Vehicle booster) {
        if (!Big.on()) return Big.OFF;
        if (!here(d, booster)) return "There is no Anvil on this mount yet.";
        return SpaceApi.launch.testFire(p, booster.id, pos);
    }

    static String deliver(Hands p, SpaceData d, BlockPos pos, String owner, Vehicle old, String type) {
        if (!Assembly.on()) return Assembly.OFF;
        if (busy(d, pos, old)) return "Not during a countdown or flight.";
        if (old == null && d.activeFlightAt(pos) != null) return "Not during a countdown or flight.";
        Vehicle v = orNew(old, pos, owner, type);
        HolderLookup.Provider reg = p.server.registryAccess();
        var inv = p.getInventory();
        int n = 0;
        if (!Assembly.built(v)) n += Assembly.deliver(inv, v.delivered, v.bought, Kits.reusable(v.type), reg);
        n += Assembly.deliver(inv, v.upper, v.upperBought, Kits.expended(v.type), reg);
        String sat = Assembly.wantedSatellite(p.server, v);
        if (!sat.isEmpty()) n += Assembly.deliver(inv, v.upper, v.upperBought, Map.of(sat, 1), reg);
        if (n == 0) return "You are not carrying any of the missing parts; the list shows what is still needed.";
        Assembly.recountGrades(v, reg);
        keep(d, v);
        return "Delivered " + n + " parts to the " + Assembly.typeName(v.type) + ".";
    }

    /** Parts of one kind still missing in one stage of this rocket ("kit", "upper" or "sat"); all of them are bought at once. */
    static int missing(Hands p, Vehicle v, String id, String stage) {
        int need;
        if (stage.equals("kit")) need = Assembly.built(v) ? 0 : Kits.reusable(v.type).getOrDefault(id, 0);
        else if (stage.equals("upper")) need = Kits.expended(v.type).getOrDefault(id, 0);
        else need = id.equals(Assembly.wantedSatellite(p.server, v)) ? 1 : 0;
        int have = stage.equals("kit") ? Assembly.have(v.delivered, v.bought, id) : Assembly.have(v.upper, v.upperBought, id);
        return Math.max(0, need - have);
    }

    static String order(Hands p, SpaceData d, BlockPos pos, String owner, Vehicle old, String type, String id, String stage, long shown) {
        if (!Assembly.on()) return Assembly.OFF;
        if (busy(d, pos, old) || d.activeFlightAt(pos) != null) return "Not during a countdown or flight.";
        Vehicle v = orNew(old, pos, owner, type);
        long unit = Assembly.atlasPrice(id);
        int n = missing(p, v, id, stage);
        if (unit <= 0 || n <= 0) return "Atlas Aerospace has nothing like that to send for this rocket.";
        long total = unit * n;
        if (shown != total) return "The price changed to $" + String.format("%,d", total) + "; press the button again if that is fine.";
        if (!p.charge(total, "Atlas Aerospace: " + n + " " + Assembly.itemName(id))) return "That costs $" + String.format("%,d", total) + " and you can't afford it.";
        CompoundTag into = stage.equals("kit") ? v.bought : v.upperBought;
        into.putInt(id, into.getInt(id) + n);
        Assembly.recountGrades(v, p.server.registryAccess());
        keep(d, v);
        return "Atlas Aerospace fitted " + n + " " + Assembly.itemName(id) + " to your rocket for $" + String.format("%,d", total) + ".";
    }

    static String build(Hands p, SpaceData d, Vehicle v) {
        if (!Assembly.on()) return Assembly.OFF;
        if (v == null || v.state != Vehicle.State.BUILDING) return "There is nothing to build here.";
        if (v.readyAt > 0) return "It is already being built.";
        if (!Assembly.boosterComplete(v) || !Assembly.upperComplete(v)) return "Some parts are still missing; deliver or order them first.";
        v.readyAt = p.server.overworld().getGameTime() + Assembly.buildTicks(v);
        d.changed();
        return "Assembly started.";
    }

    static String load(Hands p, SpaceData d, BlockPos pos, Vehicle v) {
        if (!Assembly.on()) return Assembly.OFF;
        if (v == null) return "Deliver the rocket's parts first.";
        if (busy(d, pos, v)) return "Not during a countdown or flight.";
        Map<String, Integer> need = Kits.propellant(v.type);
        int o = take(p, Kits.OXYGEN, need.get(Kits.OXYGEN) - v.oxygen), k = take(p, Kits.KEROSENE, need.get(Kits.KEROSENE) - v.kerosene);
        if (o + k == 0) return "You are not carrying the missing propellant (Liquid Oxygen and Jet Fuel Barrels from Bedrock Builders).";
        v.oxygen += o; v.kerosene += k;
        d.changed();
        return "Loaded " + o + " Liquid Oxygen and " + k + " Jet Fuel.";
    }

    private static int take(Hands p, String id, int max) {
        if (max <= 0) return 0;
        var inv = p.getInventory();
        var want = Assembly.item(id);
        int got = 0;
        for (int i = 0; i < inv.getContainerSize() && got < max; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && s.is(want)) got += s.split(Math.min(max - got, s.getCount())).getCount();
        }
        if (got > 0) inv.setChanged();
        return got;
    }

    private static void give(ServerPlayer p, String id, int n) {
        var item = Assembly.item(id);
        int max = new ItemStack(item).getMaxStackSize();
        for (; n > 0; n -= max) Bank.give(p, new ItemStack(item, Math.min(n, max)));
    }

    private static void drain(ServerPlayer p, Vehicle v) {
        if (Big.methane(v) > 0) { give(p, Big.METHANE, Big.methane(v)); Big.setMethane(v, 0); }
        give(p, Kits.OXYGEN, v.oxygen);
        give(p, Kits.KEROSENE, v.kerosene);
        v.oxygen = 0; v.kerosene = 0;
    }

    private static String unload(ServerPlayer p, SpaceData d, BlockPos pos, Vehicle v) {
        if (v == null || v.oxygen + v.kerosene == 0) return "The tanks are empty.";
        if (busy(d, pos, v)) return "Not during a countdown or flight.";
        drain(p, v);
        d.changed();
        return "Propellant is back in your inventory.";
    }

    static String service(Hands p, SpaceData d, Vehicle v) { return service(p, d, v, false); }
    public static java.util.Map<String, Integer> serviceParts(net.minecraft.server.MinecraftServer s, Vehicle v) {
        boolean booster = Kits.HERON.equals(v.type) || net.indcomplex.space.Big.ANVIL.equals(v.type);
        return booster && net.indcomplex.progress.Effects.ofKey(s, v.owner, "r4a") ? java.util.Map.of() : Kits.SERVICE;
    }
    public static int serviceTicks(net.minecraft.server.MinecraftServer s, Vehicle v) {
        return net.indcomplex.progress.Effects.ofKey(s, v.owner, "r4b") ? Kits.SERVICE_TICKS / 2 : Kits.SERVICE_TICKS;
    }
    static String service(Hands p, SpaceData d, Vehicle v, boolean bigOne) {
        if (!(bigOne ? Big.on() : Assembly.on())) return bigOne ? Big.OFF : Assembly.OFF;
        if (v == null || v.state != Vehicle.State.NEEDS_SERVICE) return "This rocket does not need service.";
        if (v.readyAt > 0) return "Service is already running.";
        var inv = p.getInventory();
        for (var e : serviceParts(p.server, v).entrySet()) {
            int have = inv.countItem(Assembly.item(e.getKey()));
            if (have < e.getValue()) return "Service needs " + e.getValue() + " " + Assembly.itemName(e.getKey()) + " in your inventory and you carry " + have + ".";
        }
        for (var e : serviceParts(p.server, v).entrySet()) take(p, e.getKey(), e.getValue());
        v.readyAt = p.server.overworld().getGameTime() + serviceTicks(p.server, v);
        d.changed();
        return "Service started; it takes " + serviceTicks(p.server, v) / 1200 + " minutes.";
    }

    private static String satBack(ServerPlayer p, SpaceData d, BlockPos pos, Vehicle v) {
        String sat = v == null ? "" : Assembly.stackedSatellite(v);
        if (sat.isEmpty()) return "There is no satellite on this rocket.";
        if (busy(d, pos, v)) return "Not during a countdown or flight.";
        HolderLookup.Provider reg = p.server.registryAccess();
        ListTag stay = new ListTag();
        int back = 0;
        for (Tag t : v.upper) {
            ItemStack s = ItemStack.parse(reg, t).orElse(ItemStack.EMPTY);
            if (!s.isEmpty() && s.is(Assembly.item(sat))) { back += s.getCount(); Bank.give(p, s); } else stay.add(t);
        }
        v.upper = stay;
        if (back == 0) return "That satellite came from Atlas Aerospace, so it stays on the rocket record and cannot be taken out as an item.";
        d.changed();
        return "The satellite is back in your inventory.";
    }

    private static String dismantle(ServerPlayer p, SpaceData d, BlockPos pos, Vehicle v) {
        if (v == null) return "There is no rocket on this mount.";
        if (busy(d, pos, v)) return "Not during a countdown or flight.";
        if (v.state == Vehicle.State.NEEDS_SERVICE) return "Service the rocket before taking it apart.";
        HolderLookup.Provider reg = p.server.registryAccess();
        if (!Assembly.readable(v.delivered, reg) || !Assembly.readable(v.upper, reg))
            return "One stored part belongs to something this version does not have, so the rocket is kept as it is.";
        for (ItemStack s : Assembly.stacks(v.delivered, reg)) Bank.give(p, s);
        for (ItemStack s : Assembly.stacks(v.upper, reg)) Bank.give(p, s);
        drain(p, v);
        d.vehicles.remove(v.id);
        d.changed();
        return "The rocket is taken apart; your own parts are back in your inventory.";
    }

    // ------------------------------------------------------------------ what the screen shows
    private static void row(ListTag l, String stage, String id, int have, int need, long price) {
        CompoundTag t = new CompoundTag();
        t.putString("s", stage); t.putString("id", id); t.putInt("have", have); t.putInt("need", need); t.putLong("price", price);
        l.add(t);
    }

    static CompoundTag state(ServerPlayer p, SpaceData d, BlockPos pos, String owner, String type, String msg, boolean refresh) {
        CompoundTag t = new CompoundTag();
        t.putString("mode", "mount");
        t.putBoolean("refresh", refresh);
        t.putString("msg", msg);
        t.putString("owner", OwnerKey.name(p.server, owner));
        Vehicle v = Assembly.find(d, pos, owner);
        boolean bigShown = big(d, pos, owner, v, type);
        boolean has = v != null || bigShown && Assembly.shipStands(d, pos, owner);
        Vehicle shown = bigShown ? anvil(v, pos, owner) : orNew(v, pos, owner, type);
        t.putBoolean("has", has);
        t.putString("type", shown.type);
        t.putString("state", shown.state.name());
        t.putBoolean("built", Assembly.built(shown));
        long now = p.server.overworld().getGameTime();
        t.putInt("readyIn", shown.readyAt > 0 ? (int) Math.max(1, shown.readyAt - now) : 0);
        t.putInt("flights", shown.flights);
        t.putInt("landings", shown.goodLandings);
        t.putBoolean("fired", shown.staticFired);
        t.putInt("grade", Assembly.worstGrade(shown));
        t.putLong("boughtValue", Assembly.boughtValue(shown));

        ListTag pieces = new ListTag();
        for (Assembly.Need n : Assembly.needs(d, pos, owner, shown.type)) {
            CompoundTag c = new CompoundTag();
            c.putBoolean("ok", n.ok());
            c.putString("piece", n.piece());
            c.putString("text", n.label() + " " + Math.min(n.have(), n.need()) + "/" + n.need() + (n.ok() || bigShown ? "" : " (" + n.text() + "; about $" + String.format("%,d", net.indcomplex.economy.Prices.base("indcomplex:" + n.piece())) + ")"));
            if (bigShown && !n.ok()) t.putString("siteHelp", "Hartmann sells the pieces: a tower of " + Tower.SECTIONS + " sections in one column " + Tower.MIN + " to " + Tower.MAX
                    + " blocks from the mount, " + Tower.ARMS + " arms on its 8th section; consoles, dishes and tanks within " + SiteNumbers.RANGE + " blocks.");
            pieces.add(c);
        }
        t.put("pieces", pieces);
        boolean roof = !p.level().canSeeSky(pos.above());
        t.putBoolean("roof", roof);

        ListTag kit = new ListTag();
        if (!Assembly.built(shown))
            for (var e : Kits.reusable(shown.type).entrySet())
                row(kit, "kit", e.getKey(), Assembly.have(shown.delivered, shown.bought, e.getKey()), e.getValue(), Assembly.atlasPrice(e.getKey()));
        for (var e : Kits.expended(shown.type).entrySet())
            row(kit, "upper", e.getKey(), Assembly.have(shown.upper, shown.upperBought, e.getKey()), e.getValue(), Assembly.atlasPrice(e.getKey()));
        if (bigShown) bigState(p, d, pos, owner, shown, t, kit);
        String sat = Assembly.wantedSatellite(p.server, shown);
        if (sat.isEmpty()) sat = Assembly.stackedSatellite(shown);
        if (!sat.isEmpty())
            row(kit, "sat", sat, Assembly.have(shown.upper, shown.upperBought, sat), Assembly.wantedSatellite(p.server, shown).isEmpty() ? 0 : 1, Assembly.atlasPrice(sat));
        for (var e : Kits.propellant(shown.type).entrySet())
            if (e.getValue() > 0)
                row(kit, "prop", e.getKey(), e.getKey().equals(Kits.OXYGEN) ? shown.oxygen : e.getKey().equals(Big.METHANE) ? Big.methane(shown) : shown.kerosene, e.getValue(), 0);
        if (shown.state == Vehicle.State.NEEDS_SERVICE && shown.readyAt == 0)
            for (var e : serviceParts(p.server, shown).entrySet())
                row(kit, "service", e.getKey(), p.getInventory().countItem(Assembly.item(e.getKey())), e.getValue(), 0);
        t.put("kit", kit);

        Flight f = d.activeFlightAt(pos);
        t.putBoolean("running", f != null);
        t.putBoolean("counting", f != null && f.state == Flight.State.COUNTDOWN);
        // (a stack's sentence comes from the site rules, which also speak when only the ship is here)
        t.putString("poll", f != null || !has ? "" : bigShown && v == null ? Assembly.launchProblem(p.server, d, pos, owner) : SpaceApi.launch.poll(p, pos));
        ListTag lines = new ListTag();
        for (Tag x : SpaceApi.launch.status(p.server, pos).getList("lines", Tag.TAG_STRING)) lines.add(x.copy());
        if (roof) lines.add(0, StringTag.valueOf("Warning: there is a roof over the mount."));
        t.put("lines", lines);
        MountPlan.fill(p, d, pos, owner, v, shown, bigShown ? shipOf(d, pos, owner) : null, bigShown, t);
        return t;
    }

    private static Vehicle shipOf(SpaceData d, BlockPos pos, String owner) {
        Vehicle up = BigLaunch.inOrbit(d, pos, owner);
        return up != null ? up : argosy(d, pos, owner);
    }
    private static void bigState(ServerPlayer p, SpaceData d, BlockPos pos, String owner, Vehicle booster, CompoundTag t, ListTag kit) {
        Vehicle up = BigLaunch.inOrbit(d, pos, owner);
        Vehicle ship = up != null ? up : argosy(d, pos, owner);
        t.putBoolean("big", true);
        t.putBoolean("shipHas", d.vehicles.containsKey(ship.id));
        t.putBoolean("shipOrbit", Big.inOrbit(ship));
        t.putString("shipState", ship.state.name());
        // (assembly: what Build takes now, what is still to pay at all, and what stopping would give back)
        long time = p.server.overworld().getGameTime();
        t.putLong("buildCost", buildCost(d, booster, ship));
        t.putLong("boosterDue", AssemblyCost.due(booster));
        t.putLong("shipDue", Big.inOrbit(ship) ? 0 : AssemblyCost.due(ship));
        var taken = apart(d, booster, ship);
        long back = 0, atlas = 0;
        for (Vehicle v : taken) { back += AssemblyCost.unbuilt(v, time); atlas += Assembly.boughtValue(v); }
        t.putInt("take", mask(taken, booster, ship));
        t.putString("apartText", AssemblyCost.confirm(back, AssemblyCost.lost(taken, time), atlas,
                onlyOne(d, taken, booster, ship) ? Assembly.typeName(taken.get(0).type) : ""));
        t.putBoolean("shipBuilt", Assembly.built(ship));
        t.putInt("shipReadyIn", ship.readyAt > 0 ? (int) Math.max(1, ship.readyAt - p.server.overworld().getGameTime()) : 0);
        t.putInt("shipFlights", ship.flights);
        long bought = Assembly.boughtValue(ship);
        t.putLong("boughtValue", t.getLong("boughtValue") + bought);
        if (!Assembly.built(ship))
            for (var e : Big.ARGOSY_KIT.entrySet())
                row(kit, "ship", e.getKey(), Assembly.have(ship.delivered, ship.bought, e.getKey()), e.getValue(), Assembly.atlasPrice(e.getKey()));
        if (here(d, ship) && ship.state == Vehicle.State.NEEDS_SERVICE && ship.readyAt == 0 && !(here(d, booster) && booster.state == Vehicle.State.NEEDS_SERVICE && booster.readyAt == 0))
            for (var e : serviceParts(p.server, ship).entrySet())
                row(kit, "service", e.getKey(), p.getInventory().countItem(Assembly.item(e.getKey())), e.getValue(), 0);
        Tower tower = Tower.find(d, pos, owner);
        boolean damaged = tower != null && tower.damaged();
        t.putBoolean("damaged", damaged);
        if (damaged)
            for (var e : TowerDamage.REPAIR.entrySet())
                row(kit, "repair", e.getKey(), p.getInventory().countItem(Assembly.item(e.getKey())), e.getValue(), 0);
        t.putString("returnPoll", up != null && d.activeFlightAt(pos) == null ? returnProblem(p, d, pos, owner) : "");
    }

    private static void say(ServerPlayer p, String s) { p.displayClientMessage(Component.literal(s), false); }
}
