/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.site;

import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Machines;
import net.indcomplex.space.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Rockets on their mounts: which one stands where, parts, propellant, build, service, and why one cannot launch.
 * The methods that take a SpaceData do not look at the world, so the self-check can run them on a throw-away copy.
 * Vehicle.engineGrades = {"0": grade A engines, "1": B, "2": C}; Atlas and ungraded engines count as B.
 * A vehicle whose mount is BlockPos.ZERO is stored away (its land was sold) until the owner opens another mount.
 */
public final class Assembly {
    private Assembly() {}

    /** True when rockets are switched on (both switches). */
    public static boolean on() { return Space.enabled() && Lanes.on("space"); }
    public static final String OFF = "Rockets are switched off on this server. Everything you own stays where it is.";
    /** The big rockets have their own switch. */
    public static boolean on(String type) { return Big.isBig(type) ? Big.on() : on(); }

    // ------------------------------------------------------------------ which rocket stands on which mount
    private static boolean mountOf(SpaceData d, BlockPos pos, String owner) {
        SiteRec r = d.piece(pos);
        return r != null && r.piece().equals("launch_mount") && r.owner().equals(owner);
    }

    /** The owner's rocket on this mount, or null. Changes nothing. */
    public static Vehicle find(SpaceData d, BlockPos mount, String owner) {
        for (Vehicle v : d.vehicles.values()) if (v.mountPos.equals(mount) && v.owner.equals(owner)
                && !Big.isShip(v)) return v;
        return null;
    }

    /** As find, but first stores away other owners' rockets (land sold) and brings a stored one of this owner onto the empty mount. */
    public static Vehicle claim(SpaceData d, BlockPos mount, String owner) {
        if (owner.isEmpty() || !mountOf(d, mount, owner)) return null;
        boolean changed = false;
        for (Vehicle v : d.vehicles.values())
            if (v.mountPos.equals(mount) && !v.owner.equals(owner) && v.state != Vehicle.State.FLYING) { v.mountPos = BlockPos.ZERO; v.restPos = null; changed = true; }
        Vehicle mine = find(d, mount, owner);
        if (mine == null)
            for (Vehicle v : d.vehicles.values())
                if (v.owner.equals(owner) && v.state != Vehicle.State.FLYING && !mountOf(d, v.mountPos, owner)
                        && !Big.isShip(v)
                        // (and a mount where a ship stands takes only an Anvil)
                        && (Big.ANVIL.equals(v.type) || !shipStands(d, mount, owner))) {
                    v.mountPos = mount.immutable(); v.restPos = null; mine = v; changed = true; break;
                }
        // a ship stored away by a land sale comes to the owner's next Anvil mount
        if (mine != null && Big.ANVIL.equals(mine.type) && Big.ship(d, mount, owner) == null) {
            Vehicle ship = storedShip(d, owner);
            if (ship != null) { ship.mountPos = mount.immutable(); ship.restPos = null; changed = true; }
        }
        if (changed) d.changed();
        return mine;
    }

    /** A mount that holds a rocket (or parts of one) or is counting down cannot be broken. */
    public static boolean holds(SpaceData d, BlockPos mount, String owner) {
        return d.activeFlightAt(mount) != null || find(d, mount, owner) != null || shipStands(d, mount, owner);
    }

    /** True when the owner's Argosy is on the ground at this mount. */
    public static boolean shipStands(SpaceData d, BlockPos mount, String owner) {
        Vehicle ship = Big.ship(d, mount, owner);
        return ship != null && ship.state != Vehicle.State.FLYING;
    }
    /** A ship of this owner whose mount is gone or sold, or null. */
    private static Vehicle storedShip(SpaceData d, String owner) {
        for (Vehicle v : d.vehicles.values())
            if (Big.isShip(v) && v.owner.equals(owner) && v.state != Vehicle.State.FLYING && !mountOf(d, v.mountPos, owner)) return v;
        return null;
    }
    /** The ship that belongs on this mount: the one homed here, else a stored one. Changes nothing. */
    public static Vehicle shipFor(SpaceData d, BlockPos mount, String owner) {
        Vehicle ship = Big.ship(d, mount, owner);
        return ship != null ? ship : storedShip(d, owner);
    }

    // ------------------------------------------------------------------ parts
    public static String typeName(String type) {
        if (Big.isBig(type)) return Big.ANVIL.equals(type) ? "Anvil" : "Argosy";
        return Kits.HERON.equals(type) ? "Heron" : "Cricket";
    }
    public static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)); }
    public static String itemName(String id) { return item(id).getDescription().getString(); }

    /** True once the reusable part (Cricket, or the Heron booster) has been built. */
    public static boolean built(Vehicle v) { return v.extra.getBoolean("built") || v.state != Vehicle.State.BUILDING || v.flights > 0; }

    /** How many of this item sit in the list plus were bought. */
    public static int have(ListTag list, CompoundTag bought, String id) {
        int n = bought.getInt(id);
        for (Tag t : list) if (((CompoundTag) t).getString("id").equals(id)) n += Math.max(1, ((CompoundTag) t).getInt("count"));
        return n;
    }
    private static boolean complete(ListTag list, CompoundTag bought, Map<String, Integer> need) {
        for (var e : need.entrySet()) if (have(list, bought, e.getKey()) < e.getValue()) return false;
        return true;
    }
    public static boolean boosterComplete(Vehicle v) { return built(v) || complete(v.delivered, v.bought, Kits.reusable(v.type)); }
    public static boolean upperComplete(Vehicle v) { return complete(v.upper, v.upperBought, Kits.expended(v.type)); }

    /** Takes what is still needed from the container into the list. Returns how many items moved. */
    public static int deliver(Container inv, ListTag into, CompoundTag bought, Map<String, Integer> need, HolderLookup.Provider reg) {
        int moved = 0;
        for (var e : need.entrySet()) {
            int missing = e.getValue() - have(into, bought, e.getKey());
            Item want = item(e.getKey());
            for (int i = 0; i < inv.getContainerSize() && missing > 0; i++) {
                ItemStack s = inv.getItem(i);
                if (s.isEmpty() || !s.is(want)) continue;
                ItemStack part = s.split(Math.min(missing, s.getCount()));
                into.add(part.save(reg));
                missing -= part.getCount();
                moved += part.getCount();
            }
        }
        if (moved > 0) inv.setChanged();
        return moved;
    }

    /** The real items in a list, to give back. */
    public static List<ItemStack> stacks(ListTag list, HolderLookup.Provider reg) {
        List<ItemStack> out = new ArrayList<>();
        for (Tag t : list) ItemStack.parse(reg, t).ifPresent(out::add);
        return out;
    }
    /** True when every entry of the list can be turned back into an item (checked before a record is removed). */
    static boolean readable(ListTag list, HolderLookup.Provider reg) { return stacks(list, reg).size() == list.size(); }

    public static void recountGrades(Vehicle v, HolderLookup.Provider reg) {
        int[] n = new int[3];
        for (ListTag l : new ListTag[] {v.delivered, v.upper})
            for (ItemStack s : stacks(l, reg)) {
                if (!s.is(item(Kits.ENGINE))) continue;
                Integer g = s.get(Machines.GRADE.get());
                n[g == null ? 1 : Math.max(0, Math.min(2, g))] += s.getCount();
            }
        n[1] += v.bought.getInt(Kits.ENGINE) + v.upperBought.getInt(Kits.ENGINE);
        CompoundTag t = new CompoundTag();
        for (int i = 0; i < 3; i++) if (n[i] > 0) t.putInt(Integer.toString(i), n[i]);
        v.engineGrades = t;
    }
    /** 0 = A, 1 = B, 2 = C: the worst engine counts. A Cricket (no rocket_engine) counts as A. */
    public static int worstGrade(Vehicle v) { return v.engineGrades.getInt("2") > 0 ? 2 : v.engineGrades.getInt("1") > 0 ? 1 : 0; }

    /** Price of one part from Atlas Aerospace, 0 if Atlas does not sell it. */
    public static long atlasPrice(String id) {
        if (!SiteNumbers.ATLAS.contains(id)
                && !Big.ATLAS.contains(id)) return 0;
        long base = Prices.base(id);
        return base <= 0 ? 0 : Math.round(base * SpaceConfig.atlasMarkup());
    }
    /** What Atlas was paid for the parts in this record (lost when the rocket is taken apart). */
    public static long boughtValue(Vehicle v) {
        long sum = 0;
        for (CompoundTag t : new CompoundTag[] {v.bought, v.upperBought})
            for (String id : t.getAllKeys()) sum += atlasPrice(id) * t.getInt(id);
        return sum;
    }

    // ------------------------------------------------------------------ government satellite to supply
    public static String wantedSatellite(MinecraftServer s, Vehicle v) {
        if (!Kits.HERON.equals(v.type)) return "";
        String chosen = Mission.chosen(SpaceData.get(s), v.mountPos, v.owner);
        if (chosen.equals(Mission.CREW) || chosen.equals(Mission.FLY)) return "";      // the satellite job waits
        String sat = SpaceApi.money.accepted(s, v.owner).getString("sat");
        return sat.isEmpty() || sat.contains(":") ? sat : "indcomplex:" + sat;
    }
    /** A satellite stacked on the rocket, "" if none. */
    public static String stackedSatellite(Vehicle v) {
        for (String id : SiteNumbers.ATLAS)
            if (id.endsWith("_satellite") && have(v.upper, v.upperBought, id) > 0) return id;
        return "";
    }

    // ------------------------------------------------------------------ pieces
    public record Need(String piece, String label, int need, int have, String text) {
        public boolean ok() { return have >= need; }
    }

    static int count(SpaceData d, BlockPos mount, String owner, String piece, int min, int max) {
        int n = 0;
        for (SiteRec r : d.pieces()) {
            if (!r.piece().equals(piece) || !r.owner().equals(owner)) continue;
            double dist = Math.hypot(r.pos().getX() - mount.getX(), r.pos().getZ() - mount.getZ());
            if (dist >= min && dist <= max) n++;
        }
        return n;
    }

    /** The pieces this vehicle type needs around the mount, and how many stand there now. */
    public static List<Need> needs(SpaceData d, BlockPos mount, String owner, String type) {
        if (Big.ANVIL.equals(type)) return Tower.needs(d, mount, owner);
        List<Need> out = new ArrayList<>();
        out.add(new Need("landing_pad", "Landing Pad", 1, count(d, mount, owner, "landing_pad", SiteNumbers.PAD_MIN, SiteNumbers.PAD_MAX),
                SiteNumbers.PAD_MIN + " to " + SiteNumbers.PAD_MAX + " blocks from the mount"));
        if (Kits.HERON.equals(type)) {
            String near = "within " + SiteNumbers.RANGE + " blocks";
            out.add(new Need("flight_console", "Flight Console", 1, count(d, mount, owner, "flight_console", 0, SiteNumbers.RANGE), near));
            out.add(new Need("tracking_dish", "Tracking Dish", 1, count(d, mount, owner, "tracking_dish", 0, SiteNumbers.RANGE), near));
            out.add(new Need("propellant_tank", "Propellant Tank", 1, count(d, mount, owner, "propellant_tank", 0, SiteNumbers.RANGE), near));
        }
        return out;
    }

    // ------------------------------------------------------------------ can it go?
    private static String list(Map<String, Integer> m) {
        StringBuilder b = new StringBuilder();
        for (var e : m.entrySet()) b.append(b.length() == 0 ? "" : ", ").append(e.getValue()).append(' ').append(itemName(e.getKey()));
        return b.toString();
    }

    /** "" when this mount's site and rocket are ready, else one sentence: what is missing and how to get it. Countdown rules are not checked here. */
    public static String launchProblem(MinecraftServer s, SpaceData d, BlockPos mount, String owner) {
        Vehicle v = find(d, mount, owner);
        if (v != null && Big.ANVIL.equals(v.type)) return bigProblem(d, mount, owner, v);
        if (v == null && shipStands(d, mount, owner)) return "Your Argosy is here without its booster: put the Anvil's parts on the Launch Mount.";
        if (!on()) return OFF;
        if (v == null) return "There is no rocket on this mount yet: right-click the Launch Mount to build one.";
        if (v.state == Vehicle.State.FLYING || d.activeFlightAt(mount) != null) return "This rocket is already counting down or flying.";
        if (v.state == Vehicle.State.NEEDS_SERVICE)
            return v.readyAt > 0 ? "Service is still running: wait until it is done."
                    : "The rocket needs service first: bring " + list(Kits.SERVICE) + " to the Launch Mount.";
        if (v.state == Vehicle.State.BUILDING)
            return v.readyAt > 0 ? "The rocket is still being built: wait until it is done."
                    : boosterComplete(v) && upperComplete(v) ? "All parts are here: start the assembly at the Launch Mount."
                    : "The rocket is missing parts: the Launch Mount lists them under Parts, with where to get each one.";
        if (!upperComplete(v)) return "The upper stage and fairing are missing: the Launch Mount lists them under Parts.";
        if (mount.getY() > SiteNumbers.MOUNT_MAX_Y) return "This mount is too high: put it at height " + SiteNumbers.MOUNT_MAX_Y + " or lower.";
        for (Need n : needs(d, mount, owner, v.type))
            if (!n.ok()) return "Missing: a " + n.label() + " " + n.text() + " on your land; buy one from Hartmann Machine Tools and place it.";
        String crew = Kits.HERON.equals(v.type) ? Mission.problem(s, d, mount, owner) : "";
        if (!crew.isEmpty()) return crew;
        String sat = stackedSatellite(v), want = s == null ? sat : wantedSatellite(s, v);
        if (!want.isEmpty() && have(v.upper, v.upperBought, want) < 1)
            return "Your government job needs your own " + itemName(want) + ": bring one to the Launch Mount or buy it there from Atlas Aerospace.";
        if (!sat.isEmpty() && !sat.equals(want)) return "A " + itemName(sat) + " is stacked on the rocket but this flight does not carry it: take it back at the Launch Mount, under Parts.";
        Map<String, Integer> prop = Kits.propellant(v.type);
        if (v.oxygen < prop.get(Kits.OXYGEN) || v.kerosene < prop.get(Kits.KEROSENE))
            return "Not fuelled: bring " + list(prop) + " to the Launch Mount (Bedrock Builders sells both).";
        return "";
    }

    /** The same for a stack: the Anvil v, the Argosy homed on this mount, the tower and the propellant. */
    static String bigProblem(SpaceData d, BlockPos mount, String owner, Vehicle v) {
        if (!Big.on()) return Big.OFF;
        if (d.activeFlightAt(mount) != null) return "This rocket is already counting down or flying.";
        Vehicle ship = Big.ship(d, mount, owner);
        if (ship == null) return "There is no Argosy for this booster: put the ship's parts on the Launch Mount.";
        if (Big.inOrbit(ship)) return "Your Argosy is still in orbit: bring it home before the next launch.";
        for (Vehicle x : new Vehicle[] {v, ship}) {
            String name = typeName(x.type);
            if (x.state == Vehicle.State.FLYING) return "Your " + name + " is still out flying.";
            if (x.state == Vehicle.State.NEEDS_SERVICE)
                return x.readyAt > 0 ? "The " + name + " is still being serviced: wait until it is done."
                        : "The " + name + " needs service first: bring " + list(Kits.SERVICE) + " to the Launch Mount.";
            if (x.state == Vehicle.State.BUILDING)
                return x.readyAt > 0 ? "The " + name + " is still being built: wait until it is done."
                        : boosterComplete(x) ? "All parts of the " + name + " are here: start the assembly at the Launch Mount."
                        : "The " + name + " is missing parts: the Launch Mount lists them under Parts.";
        }
        if (mount.getY() > SiteNumbers.MOUNT_MAX_Y) return "This mount is too high: put it at height " + SiteNumbers.MOUNT_MAX_Y + " or lower.";
        String tower = Tower.problem(d, mount, owner);
        if (!tower.isEmpty()) return tower;
        for (Need n : needs(d, mount, owner, Big.ANVIL))
            if (!n.ok()) return "A stack needs " + n.need() + " " + n.label() + "s " + n.text() + ", and you have " + n.have()
                    + ": buy from Hartmann Machine Tools and place them.";
        if (v.oxygen < Big.STACK_OXYGEN || Big.methane(v) < Big.STACK_METHANE)
            return "Not fuelled: bring " + Big.STACK_OXYGEN + " Liquid Oxygen and " + Big.STACK_METHANE + " Liquid Methane to the Launch Mount (Bedrock Builders sells both).";
        if (!v.staticFired) return "A stack must pass a static fire before it may launch: press Static fire.";
        return "";
    }

    // ------------------------------------------------------------------ build and service clocks
    /** Ticks the build that is about to start takes. */
    public static int buildTicks(Vehicle v) {
        if (Big.isBig(v.type)) return Big.ANVIL.equals(v.type) ? Big.BUILD_TICKS_ANVIL : Big.BUILD_TICKS_ARGOSY;
        if (!Kits.HERON.equals(v.type)) return Kits.BUILD_TICKS_CRICKET;
        return built(v) ? Kits.BUILD_TICKS_UPPER : Kits.BUILD_TICKS_HERON + Kits.BUILD_TICKS_UPPER;
    }

    /** Ends builds and services whose time is over. Returns the vehicles that just finished. */
    public static List<Vehicle> finishDue(SpaceData d, long now) {
        List<Vehicle> done = new ArrayList<>();
        for (Vehicle v : d.vehicles.values()) {
            if (v.readyAt <= 0 || now < v.readyAt || v.state == Vehicle.State.FLYING) continue;
            v.readyAt = 0;
            v.extra.putBoolean("built", true);
            if (v.state == Vehicle.State.NEEDS_SERVICE) {
                v.serviced = true;
                v.restPos = null;
                v.state = upperComplete(v) ? Vehicle.State.READY : Vehicle.State.BUILDING;
            } else v.state = Vehicle.State.READY;
            done.add(v);
        }
        if (!done.isEmpty()) d.changed();
        return done;
    }

    static void tick(MinecraftServer s) {
        SpaceData d = SpaceData.get(s);
        if (d.broken()) return;
        for (Vehicle v : finishDue(d, s.overworld().getGameTime()))
            for (ServerPlayer p : OwnerKey.online(s, v.owner))
                p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Space] Your " + typeName(v.type)
                        + (v.state == Vehicle.State.READY ? " is ready on its mount." : " is serviced. Its upper stage is still missing.")));
    }
}
