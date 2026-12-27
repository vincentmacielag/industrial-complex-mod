/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.crew;

import net.indcomplex.space.Big;
import net.indcomplex.space.Vehicle;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.indcomplex.core.CalmTeleport;
import net.indcomplex.core.Lanes;
import net.indcomplex.space.*;
import net.indcomplex.space.moon.MoonTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.*;

public final class Trip {
    private Trip() {}

    public static final int SEATS = 4, MOON_OXYGEN = 180, MOON_METHANE = 50, TRANSIT_TICKS = 20 * 40;
    private static final int MOUNT_RANGE = 48, BOARD_RANGE = 48, SOFT_RADIUS = 1500;
    /** The Argosy: its cabin is three Crew Capsules (three times the Heron's seats), it needs no Moon Lander, twice the propellant. */
    public static final int ARGOSY_CAPSULES = 3, ARGOSY_SEATS = ARGOSY_CAPSULES * SEATS, ARGOSY_FUEL = 2;
    public static final BlockPos CABIN = new BlockPos(0, 128, 0);       // floor block under the middle of the cabin
    private static final ResourceLocation FLOAT = ResourceLocation.fromNamespaceAndPath("indcomplex", "orbit_float");

    static final String HOME = "indcTripHome";

    public static int oxygenNeed(net.minecraft.server.MinecraftServer s, UUID u) { return net.indcomplex.progress.Effects.of(s, u, "l4b") ? MOON_OXYGEN * 3 / 4 : MOON_OXYGEN; }
    public static int methaneNeed(net.minecraft.server.MinecraftServer s, UUID u) { return net.indcomplex.progress.Effects.of(s, u, "l4b") ? MOON_METHANE * 3 / 4 : MOON_METHANE; }

    public static volatile ServerPlayer standIn;
    public static ServerPlayer who(MinecraftServer s, UUID u) {
        ServerPlayer p = s.getPlayerList().getPlayer(u), q = standIn;
        return p != null ? p : q != null && q.getUUID().equals(u) ? q : null;
    }
    public static void checkEnd(MinecraftServer s, UUID u) { end(s, u); }
    public static void checkLogOff(MinecraftServer s, UUID u) { standIn = null; loggedOut(s, u); }

    public static boolean on() { return Lanes.on("moontrip") && Space.enabled(); }

    private static void say(ServerPlayer p, String s) { if (!s.isEmpty()) p.sendSystemMessage(Component.literal(s)); }

    // ------------------------------------------------------------------ the Argosy

    /** The Argosy of the launch mount beside this gantry, or null: then the gantry serves a Heron. */
    public static Vehicle argosy(MinecraftServer s, BlockPos gantry) {
        String owner = OwnerKey.of(s.overworld(), gantry);
        SpaceData d = SpaceData.get(s);
        BlockPos mount = owner.isEmpty() ? null : mountFor(d, gantry, owner);
        return mount == null ? null : Big.ship(d, mount, owner);
    }
    public static boolean fitted(TripData.Gantry g) { return g.deck.size() >= ARGOSY_CAPSULES; }

    /** True while anybody is away with this ship: it cannot be called home from under them. */
    public static boolean crewAboard(MinecraftServer s, UUID ship) {
        return TripData.get(s).away.values().stream().anyMatch(a -> ship.equals(a.ship));
    }

    static void loggedOut(MinecraftServer s, UUID who) {
        TripData d = TripData.get(s);
        TripData.Away a = d.away.get(who);
        if (d.moved) d.due = true;
        if (a == null || a.ship == null) return;
        a.ship = null;
        d.setDirty();
    }

    /** The server is starting: nobody is in the game, so nobody holds a ship (a killed server never ran loggedOut). */
    static void restarted(TripData d) {
        for (TripData.Away a : d.away.values()) a.ship = null;
        d.setDirty();
    }

    /** Back in the game while recorded away, or standing off the Earth with no record: home. */
    static void loggedIn(ServerPlayer p) {
        MoonTravel.Where w = MoonTravel.where(p);
        if (w == MoonTravel.Where.EARTH && !TripData.get(p.server).away.containsKey(p.getUUID())) return;
        if (w == MoonTravel.Where.ORBIT) toCabin(p);
        home(p, "Your trip ended when you left, so you are back on the ground.");
    }

    private static int holdStacks(TripData.Gantry g) {
        int n = 0;
        for (ItemStack s : g.hold.getItems()) if (!s.isEmpty()) n++;
        return n;
    }
    public static String holdLine(TripData.Gantry g) { return "Cargo hold: " + holdStacks(g) + " of " + g.hold.getContainerSize() + " slots used."; }

    /** Items moved between a player and the world data: both are written together, at most once a second, so a hard
     *  stop cannot keep one side of the move only. */
    static void flush(MinecraftServer s) {
        TripData d = TripData.get(s);
        if (!d.due || s.getTickCount() - d.savedAt < 20) return;
        d.due = d.moved = false;
        d.savedAt = s.getTickCount();
        s.getPlayerList().saveAll();
        s.overworld().getDataStorage().save();
    }

    public static void itemsMoved(MinecraftServer s) { TripData.get(s).due = true; }

    /** The cargo hold as a chest screen. On the ground from the gantry, on the Moon from the hatch. */
    static void openHold(ServerPlayer p, BlockPos gantry) {
        TripData d = TripData.get(p.server);
        TripData.Gantry g = d.gantry(gantry);
        g.hold.open = q -> {
            if (!(q instanceof ServerPlayer sp) || !q.isAlive() || TripData.get(sp.server).gantries.get(gantry) != g) return false;
            TripData.Away a = TripData.get(sp.server).away.get(q.getUUID());
            if (MoonTravel.where(sp) == MoonTravel.Where.EARTH) return !d.inUse(sp.server, gantry) && may(sp, gantry).isEmpty() && q.distanceToSqr(gantry.getCenter()) <= 100;
            return MoonTravel.where(sp) == MoonTravel.Where.MOON && mayHold(a, gantry);
        };
        if (!g.hold.open.test(p)) return;
        p.openMenu(new SimpleMenuProvider((id, inv, q) -> ChestMenu.sixRows(id, inv, g.hold), Component.literal("Argosy cargo hold")));
    }

    /** On the Moon: only the crew of this ship opens its hold, not a guest. */
    static boolean mayHold(TripData.Away a, BlockPos gantry) { return a != null && a.ship != null && !a.guest && a.gantry.equals(gantry); }

    /** A free flat spot on the landing plain for one more ship, or null. The hatch block goes there, the hull east of it. */
    private static BlockPos park(ServerLevel moon, TripData d, TripData.Away a) {
        for (TripData.Away x : d.away.values()) if (x != a && x.shipAt != null && a.ship.equals(x.ship)) return x.shipAt;
        for (int dz : new int[] {-22, -32, -42, 22, 32, 42}) {
            BlockPos at = MoonTravel.SITE.offset(4, 0, dz);
            moon.getChunk(at);
            if (d.away.values().stream().anyMatch(x -> at.equals(x.shipAt))) continue;
            if (!moon.getBlockState(at).isAir() && !moon.getBlockState(at).is(CrewInit.DESCENT.get())) continue;
            boolean free = true;
            for (BlockPos q : BlockPos.betweenClosed(at.offset(-2, 0, -2), at.offset(5, 8, 2)))
                free &= moon.getBlockState(q).isAir() || moon.getBlockState(q).is(net.indcomplex.moon2.Moon2.SHELL.get());
            if (free) return at.immutable();
        }
        return null;
    }

    /** Takes the hatch and the unseen hull away when the last of the crew has left. */
    static void unpark(ServerLevel moon, BlockPos at) {
        moon.getChunk(at);
        if (moon.getBlockState(at).is(CrewInit.DESCENT.get())) moon.removeBlock(at, false);
        for (BlockPos q : BlockPos.betweenClosed(at.offset(1, 0, -2), at.offset(5, 31, 2)))
            if (moon.getBlockState(q).is(net.indcomplex.moon2.Moon2.SHELL.get())) moon.removeBlock(q, false);
    }

    /** The return button: the last of an Argosy crew to come home also brings the ship down, by the ship's own rules. */
    static void returnHome(ServerPlayer p, String msg) {
        TripData.Away a = TripData.get(p.server).away.get(p.getUUID());
        UUID flew = a == null ? null : a.ship;          // home() lets go of the ship
        home(p, msg);
        if (flew == null || crewAboard(p.server, flew)) return;
        Vehicle ship = SpaceData.get(p.server).vehicles.get(flew);
        if (ship == null || !Big.inOrbit(ship)) return;
        String no = net.indcomplex.space.site.ShipReturn.call.go(p, ship.mountPos);
        say(p, no.isEmpty() ? "Your Argosy is coming home to the tower." : "Your Argosy waits in orbit: " + no);
    }

    // ------------------------------------------------------------------ the gantry

    /** Nearest own launch mount this gantry serves, or null. */
    public static BlockPos mountFor(SpaceData d, BlockPos gantry, String owner) {
        BlockPos best = null;
        double at = (double) MOUNT_RANGE * MOUNT_RANGE;
        for (SiteRec r : d.pieces())
            if (r.piece().equals("launch_mount") && r.owner().equals(owner) && r.pos().distSqr(gantry) <= at) { best = r.pos(); at = r.pos().distSqr(gantry); }
        return best;
    }

    /** "" = this player may use this gantry. */
    public static String may(ServerPlayer p, BlockPos gantry) {
        String owner = OwnerKey.of(p.server.overworld(), gantry);
        if (owner.isEmpty()) return "This gantry stands on land nobody owns: buy a land deed here first (Realty desk).";
        if (!OwnerKey.isMember(owner, p.getUUID())) return "This gantry belongs to " + OwnerKey.name(p.server, owner) + ".";
        return "";
    }

    private static int takeOne(Inventory inv, Item item, CompoundTag[] out, ServerPlayer p) {
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.is(item)) continue;
            out[0] = (CompoundTag) s.copyWithCount(1).save(p.server.registryAccess());
            s.shrink(1);
            return 1;
        }
        return 0;
    }

    private static void give(ServerPlayer p, ItemStack s) {
        if (!s.isEmpty() && !p.getInventory().add(s)) p.drop(s, false);
    }

    private static ItemStack stored(MinecraftServer s, CompoundTag t) {
        return t.isEmpty() ? ItemStack.EMPTY : ItemStack.parse(s.registryAccess(), t).orElse(ItemStack.EMPTY);
    }

    private static int take(Inventory inv, Item item, int max) {
        int got = 0;
        for (int i = 0; i < inv.getContainerSize() && got < max; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.is(item)) continue;
            int n = Math.min(max - got, s.getCount());
            s.shrink(n);
            got += n;
        }
        return got;
    }

    private static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)); }

    private static void stacks(List<ItemStack> out, Item item, int n) {
        while (n > 0) { int k = Math.min(n, new ItemStack(item).getMaxStackSize()); out.add(new ItemStack(item, k)); n -= k; }
    }

    /** One button of the gantry screen. Returns the sentence to show. */
    public static String gantry(ServerPlayer p, BlockPos pos, String act) {
        if (!on()) return "Crewed flights are switched off on this server. Everything you own stays where it is.";
        String no = may(p, pos);
        if (!no.isEmpty()) return no;
        TripData d = TripData.get(p.server);
        TripData.Gantry g = d.gantry(pos);
        d.setDirty();
        CompoundTag[] out = new CompoundTag[1];
        Vehicle ship = argosy(p.server, pos);
        int fuel = ship == null ? 1 : ARGOSY_FUEL;
        switch (act) {
            case "fit_deck" -> {
                if (!Big.on()) return Big.OFF;
                if (fitted(g)) return "The crew cabin is already fitted.";
                int put = 0;
                while (!fitted(g) && takeOne(p.getInventory(), CrewInit.CAPSULE.get(), out, p) == 1) { g.deck.add(out[0]); put++; }
                if (put == 0) return "Carry Crew Capsules: the Argosy cabin takes " + ARGOSY_CAPSULES + ".";
                d.due = true;
                return fitted(g) ? "Crew cabin fitted: " + ARGOSY_SEATS + " seats. Load propellant, take a seat, launch from the mount."
                        : "Fitted " + g.deck.size() + " of " + ARGOSY_CAPSULES + " Crew Capsules.";
            }
            case "hold" -> {
                if (d.inUse(p.server, pos)) return "Somebody who left from here is still away, and the cargo is with them.";
                openHold(p, pos);
                return "";
            }
            case "fit_capsule" -> {
                if (!g.capsule.isEmpty()) return "A capsule is already fitted.";
                if (takeOne(p.getInventory(), CrewInit.CAPSULE.get(), out, p) == 0) return "Carry a Crew Capsule to fit it (made on an Assembly Bay).";
                g.capsule = out[0];
                d.due = true;
                return "Capsule fitted. Press Board, then launch a Heron from the mount.";
            }
            case "fit_lander" -> {
                if (!g.lander.isEmpty()) return "A lander is already fitted.";
                if (takeOne(p.getInventory(), CrewInit.LANDER_ITEM.get(), out, p) == 0) return "Carry a Moon Lander to fit it (made on an Assembly Bay).";
                g.lander = out[0];
                d.due = true;
                return "Moon Lander fitted. Now load its propellant.";
            }
            case "fuel" -> {
                int ox = take(p.getInventory(), item(Kits.OXYGEN), Math.max(0, oxygenNeed(p.server, p.getUUID()) * fuel - g.oxygen));
                int ch = take(p.getInventory(), item(Big.METHANE), Math.max(0, methaneNeed(p.server, p.getUUID()) * fuel - g.methane));
                g.oxygen += ox; g.methane += ch;
                if (ox + ch > 0) d.due = true;
                return ox + ch == 0 ? "Carry liquid oxygen or liquid methane to load it (Bedrock Builders sells both)."
                        : "Loaded " + ox + " liquid oxygen and " + ch + " liquid methane.";
            }
            case "board" -> {
                if (ship != null && !fitted(g)) return "Fit the Argosy crew cabin first.";
                if (ship == null && g.capsule.isEmpty()) return "Fit a Crew Capsule first.";
                if (g.seats.remove(p.getUUID())) return "You left your seat.";
                return seat(p, pos, g);
            }
            case "unfit" -> {
                if (d.inUse(p.server, pos)) return "Somebody who left from here is still away.";
                List<ItemStack> back = contents(p.server, g);
                if (back.isEmpty()) return "Nothing is fitted or loaded.";
                clear(g);
                for (ItemStack s : back) give(p, s);
                d.due = true;
                return "You took everything back.";
            }
            default -> { return ""; }
        }
    }

    static String seat(ServerPlayer p, BlockPos gantry, TripData.Gantry g) {
        Vehicle ship = argosy(p.server, gantry);
        if (ship == null ? g.capsule.isEmpty() : !fitted(g)) return "No Crew Capsule is fitted yet.";
        int seats = ship == null ? SEATS : ARGOSY_SEATS;
        if (g.seats.size() >= seats) return "All " + seats + " seats are taken.";
        g.seats.add(p.getUUID());
        TripData.get(p.server).setDirty();
        return "You have a seat. Stay within " + BOARD_RANGE + " blocks: you go up when the " + (ship == null ? "Heron" : "Argosy") + " lifts off.";
    }

    public static List<ItemStack> contents(MinecraftServer s, TripData.Gantry g) {
        List<ItemStack> out = new ArrayList<>();
        ItemStack c = stored(s, g.capsule), l = stored(s, g.lander);
        if (!c.isEmpty()) out.add(c);
        if (!l.isEmpty()) out.add(l);
        for (net.minecraft.nbt.Tag t : g.deck) {
            ItemStack k = stored(s, (CompoundTag) t);
            if (!k.isEmpty()) out.add(k);
        }
        for (ItemStack k : g.hold.getItems()) if (!k.isEmpty()) out.add(k.copy());
        stacks(out, item(Kits.OXYGEN), g.oxygen);
        stacks(out, item(Big.METHANE), g.methane);
        return out;
    }

    private static void clear(TripData.Gantry g) {
        g.capsule = new CompoundTag(); g.lander = new CompoundTag(); g.oxygen = 0; g.methane = 0; g.seats.clear(); g.guests.clear(); g.deck = new net.minecraft.nbt.ListTag(); g.hold.clearContent();
    }

    /** The gantry block is gone: what was on it drops where it stood. */
    static void gantryGone(ServerLevel lv, BlockPos pos) {
        TripData d = TripData.get(lv.getServer());
        net.indcomplex.moon2.Station.gantryGone(lv, pos);
        TripData.Gantry g = d.gantries.remove(pos);
        if (g == null) return;
        for (ItemStack s : contents(lv.getServer(), g)) Block.popResource(lv, pos, s);
        g.hold.clearContent();
        d.setDirty();
    }

    // ------------------------------------------------------------------ the flight

    /** Space.LISTENERS: a Heron takes the seated crew of a gantry beside its mount. */
    static void event(MinecraftServer s, Flight f, String event) {
        boolean big = Big.ASCENT.equals(f.profile);
        if (!big && !Profiles.ORBIT.equals(f.profile)) return;
        TripData d = TripData.get(s);
        switch (event) {
            case "liftoff" -> {
                if (!on() || big && !Big.on()) return;
                // the Argosy of this stack, when the flight is a stack
                UUID shipId = null;
                if (big) for (UUID v : f.vehicleIds) {
                    Vehicle x = SpaceData.get(s).vehicles.get(v);
                    if (x != null && Big.isShip(x)) shipId = x.id;
                }
                if (big && shipId == null) return;
                if (!f.reveal.getBoolean("capsule") && net.indcomplex.moon2.Capsules.on(s, f.mountPos, f.owner)) { f.reveal.putBoolean("capsule", true); SpaceData.get(s).changed(); }
                SpaceData space = SpaceData.get(s);
                for (var e : d.gantries.entrySet()) {
                    TripData.Gantry g = e.getValue();
                    if ((big ? !fitted(g) : g.capsule.isEmpty()) || g.seats.isEmpty() || !f.mountPos.equals(mountFor(space, e.getKey(), f.owner))) continue;
                    if (!OwnerKey.of(s.overworld(), e.getKey()).equals(f.owner)) continue;
                    for (UUID u : new ArrayList<>(g.seats)) {
                        ServerPlayer p = who(s, u);
                        boolean room = big || d.away.values().stream().filter(x -> x.flight.equals(f.id)).count() < SEATS;
                        if (p != null && room && board(p, e.getKey(), f)) {
                            d.away.get(u).ship = shipId;
                            if (big) { aboard(f, u); SpaceData.get(s).changed(); }
                            // an Argosy with people aboard carries no satellites (its cabin is not the Heron capsule checked above)
                            if (big && !f.reveal.getBoolean("capsule")) { f.reveal.putBoolean("capsule", true); SpaceData.get(s).changed(); }
                            say(p, "Liftoff. You are aboard; " + (big ? "the Argosy takes you to orbit." : "engine cutoff puts you in orbit."));
                        }
                        else if (p != null) say(p, "The rocket left without you: you were not by the gantry.");
                    }
                    g.seats.clear();
                    g.guests.clear();
                    d.setDirty();
                    break;
                }
            }
            case "seco", "done", "in_orbit" -> {
              // a stack carries no crew job on its flight record (that is the Heavy job's): the Argosy's crew is paid here,
              // from the flight, because a restart or a log-off lets go of the ship on the traveller's record
              if (crewFlew(f)) {
                  net.indcomplex.space.contracts.Payouts.argosyOrbit(s, f);
                  SpaceData.get(s).changed();
              }
              if (!f.extra.getBoolean(LOST)) d.away.forEach((u, a) -> {
                if (!ascending(a, f.id)) return;
                a.phase = TripData.Phase.ORBIT;
                d.setDirty();
                net.indcomplex.moon2.Firsts.crewInOrbit(s, f.owner, u);
                ServerPlayer p = s.getPlayerList().getPlayer(u);
                if (p != null) say(p, "Engine cutoff: you are in orbit. Use the cabin panel to go home or on to the Moon.");
              });
            }
            case "ascent_fail", "abort" -> {
                lost(f);   // for everyone aboard, also who has logged off: "done" still follows a break-up
                SpaceData.get(s).changed();
                for (var e : new ArrayList<>(d.away.entrySet())) {
                    if (!e.getValue().flight.equals(f.id)) continue;
                    ServerPlayer p = who(s, e.getKey());
                    if (p != null) home(p, !big ? "The launch failed. The escape system fired and set the capsule down by the pad."
                            : event.equals("abort") ? "The engines shut down on the pad. You stepped off safely."
                            : "The launch failed. The escape system fired and set the crew cabin down by the pad.");
                }
            }
            default -> {}
        }
    }

    static boolean ascending(TripData.Away a, UUID flight) {
        return a.phase == TripData.Phase.ASCENT && !a.leaving && a.flight.equals(flight);
    }

    /** Who is riding an Argosy up, kept on the flight itself. */
    static void aboard(Flight f, UUID who) {
        CompoundTag c = f.extra.getCompound("crew");
        c.putBoolean(who.toString(), true);
        f.extra.put("crew", c);
    }

    static void stepOff(Flight f, UUID who) { f.extra.getCompound("crew").remove(who.toString()); }

    /** Flight.extra: it never reached orbit, so nobody aboard counts as flown. */
    private static final String LOST = "crewLost";
    static void lost(Flight f) { f.extra.putBoolean(LOST, true); f.extra.remove("crew"); }

    /** True once: the flight reached orbit with a crew. */
    static boolean crewFlew(Flight f) {
        boolean any = !f.extra.getBoolean(LOST) && !f.extra.getCompound("crew").isEmpty();
        f.extra.remove("crew");
        return any;
    }

    static boolean board(ServerPlayer p, BlockPos gantry, Flight f) {
        if (p.level() != p.server.overworld() || !p.isAlive() || p.isSpectator()
                || p.blockPosition().distSqr(gantry) > (double) BOARD_RANGE * BOARD_RANGE
                || !may(p, gantry).isEmpty() && (TripData.get(p.server).gantries.get(gantry) == null || !TripData.get(p.server).gantries.get(gantry).guests.contains(p.getUUID()))) return false;
        TripData d = TripData.get(p.server);
        TripData.Away a = new TripData.Away();
        a.phase = TripData.Phase.ASCENT; a.gantry = gantry.immutable(); a.home = p.blockPosition().immutable(); a.flight = f.id;
        a.guest = !may(p, gantry).isEmpty();
        CompoundTag job = net.indcomplex.space.contracts.Payouts.acceptedJob(SpaceData.get(p.server), f.owner);
        a.job = job != null && net.indcomplex.moon2.Kinds.crewMoon(job.getString("kind")) ? job.getInt("id") : 0;
        d.away.put(p.getUUID(), a);
        d.setDirty();
        p.getPersistentData().putLong(HOME, a.home.asLong());
        toCabin(p);
        SpaceNet.send(p, new SpaceNet.FeedOpen(f.publicTag()));
        return true;
    }

    private static boolean toCabin(ServerPlayer p) {
        if (p == standIn) return true;
        ServerLevel orbit = p.server.getLevel(MoonTravel.ORBIT);
        if (orbit == null) return false;
        Places.cabin(orbit);
        p.stopRiding();
        p.teleportTo(orbit, CABIN.getX() + 0.5, CABIN.getY() + 1, CABIN.getZ() + 0.5, p.getYRot(), 0);
        p.fallDistance = 0;
        return true;
    }

    // ------------------------------------------------------------------ orbit and moon

    static final String GUEST = "You are a guest on this flight: only its owners open the cargo hold and set off for the Moon.";

    /** The cabin panel's Moon button: everybody in orbit from the same gantry goes together, on one load of propellant. */
    public static String depart(ServerPlayer p) {
        if (!on()) return "Crewed flights are switched off on this server: take the capsule home.";
        TripData d = TripData.get(p.server);
        TripData.Away a = d.away.get(p.getUUID());
        if (a == null || a.leaving || a.phase != TripData.Phase.ORBIT) return "You can only set off for the Moon from orbit.";
        if (a.guest) return GUEST;
        TripData.Gantry g = d.gantries.get(a.gantry);
        int fuel = 1;
        if (a.ship != null) {
            Vehicle ship = SpaceData.get(p.server).vehicles.get(a.ship);
            if (ship == null || g == null) return "The ship or its crew gantry is gone: go home.";
            if (!Big.inOrbit(ship)) return "Wait until the booster has been dealt with: the ship is not in its orbit yet.";
            for (ItemStack s : g.hold.getItems())
                if (net.indcomplex.moon2.Guards.banned(s)) return "The cargo hold holds " + s.getHoverName().getString() + ", which may not go to the Moon: go home and take it out.";
            fuel = ARGOSY_FUEL;
        } else if (g == null || g.lander.isEmpty()) return "No Moon Lander is fitted at your crew gantry: go home, fit one and fly again.";
        int needOx = oxygenNeed(p.server, p.getUUID()) * fuel, needCh = methaneNeed(p.server, p.getUUID()) * fuel;
        if (g.oxygen < needOx || g.methane < needCh)
            return (a.ship != null ? "The Argosy needs " : "The lander needs ") + needOx + " liquid oxygen and " + needCh + " liquid methane (there and back); "
                    + g.oxygen + " and " + g.methane + " are loaded.";
        if (net.indcomplex.core.Lanes.on("moonbase")) for (var e : d.away.entrySet()) {
            if (e.getValue().phase != TripData.Phase.ORBIT || e.getValue().leaving || !e.getValue().gantry.equals(a.gantry)) continue;
            ServerPlayer q = who(p.server, e.getKey());
            if (q != null && !q.isCreative() && !net.indcomplex.moonbase.Life.suited(q))
                return q.getGameProfile().getName() + " is not wearing all four moon suit pieces. Nothing was used up.";
        }
        g.oxygen -= needOx; g.methane -= needCh;
        long at = p.server.overworld().getGameTime() + TRANSIT_TICKS;
        for (var e : d.away.entrySet()) {
            TripData.Away x = e.getValue();
            if (!goes(x, a, who(p.server, e.getKey()) != null)) continue;
            x.phase = TripData.Phase.TRANSIT; x.arriveAt = at; x.oxygen = needOx; x.methane = needCh;
            ServerPlayer q = who(p.server, e.getKey());
            if (q != null) say(q, "Leaving orbit for the Moon. Landing in " + TRANSIT_TICKS / 20 + " seconds.");
        }
        d.setDirty();
        return "";
    }

    static boolean goes(TripData.Away x, TripData.Away lead, boolean online) {
        return online && x.phase == TripData.Phase.ORBIT && !x.leaving && x.gantry.equals(lead.gantry) && Objects.equals(x.ship, lead.ship);
    }

    /** Still on the way on the load of the same departure (same gantry, same arrival tick). */
    private static boolean sameLoad(TripData.Away x, TripData.Away a) {
        return x.phase == TripData.Phase.TRANSIT && x.gantry.equals(a.gantry) && x.arriveAt == a.arriveAt;
    }

    /** That load is burnt or handed back: nobody else on it gets it again. */
    static void spend(TripData d, TripData.Away a) {
        for (TripData.Away x : d.away.values()) if (sameLoad(x, a)) { x.oxygen = 0; x.methane = 0; }
    }

    /** a has left the records: the last of a departure that never landed puts its propellant back on the gantry. */
    static void refund(TripData d, TripData.Away a) {
        if (a.phase != TripData.Phase.TRANSIT || d.away.values().stream().anyMatch(x -> !x.leaving && sameLoad(x, a))) return;
        TripData.Gantry g = d.gantry(a.gantry);
        g.oxygen += a.oxygen; g.methane += a.methane;
        spend(d, a);
    }

    public static boolean toMoon(ServerPlayer p) {
        ServerLevel moon = p.server.getLevel(MoonTravel.MOON);
        if (moon == null || !on()) return false;
        TripData d = TripData.get(p.server);
        TripData.Away a = d.away.get(p.getUUID());
        if (a == null) {
            a = new TripData.Away();
            a.home = p.level() == p.server.overworld() ? p.blockPosition().immutable() : p.server.overworld().getSharedSpawnPos();
            d.away.put(p.getUUID(), a);
        }
        boolean flew = a.phase == TripData.Phase.TRANSIT;
        a.phase = TripData.Phase.MOON;
        a.leaving = false;
        p.getPersistentData().putLong(HOME, a.home.asLong());
        // one of them has landed, so the propellant is burnt: nobody still on the way (or logged off) gets it back
        if (flew) spend(d, a);
        d.setDirty();
        BlockPos at = Places.landingSite(moon);
        p.stopRiding();
        gravity(p, false);
        float yaw = -90;
        if (a.ship != null) {
            BlockPos spot = a.shipAt != null ? a.shipAt : park(moon, d, a);
            if (spot != null) {
                a.shipAt = spot;
                moon.setBlock(spot, CrewInit.DESCENT.get().defaultBlockState(), 3);
                at = spot.west(2);
            }
        }
        if (p != standIn) p.teleportTo(moon, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, a.ship != null ? -35 : 0);
        p.fallDistance = 0;
        if (flew) net.indcomplex.moon2.Firsts.crewLanded(p, OwnerKey.of(p.server.overworld(), a.gantry), at, a.job, a.ship != null);
        say(p, "Touchdown on the Moon. Right-click the " + (a.ship != null ? "ship's hatch for the cargo hold and to fly home" : "lander to fly home") + "; /moontrip home always works.");
        return true;
    }

    /** Ends the trip record. Propellant of a Moon trip that never landed goes back on the gantry. */
    static TripData.Away end(MinecraftServer s, UUID who) {
        TripData d = TripData.get(s);
        TripData.Away a = d.away.remove(who);
        if (a == null) return null;
        d.setDirty();
        if (a.shipAt != null && d.away.values().stream().noneMatch(x -> a.shipAt.equals(x.shipAt))) {
            ServerLevel moon = s.getLevel(MoonTravel.MOON);
            if (moon != null) unpark(moon, a.shipAt);
        }
        refund(d, a);
        return a;
    }

    public static void home(ServerPlayer p, String msg) {
        TripData d = TripData.get(p.server);
        TripData.Away a = d.away.get(p.getUUID());
        if (a == null && MoonTravel.where(p) == MoonTravel.Where.EARTH) return;
        gravity(p, false);
        p.stopRiding();
        p.fallDistance = 0;
        ServerLevel over = p.server.overworld();
        BlockPos h = a != null ? a.home : p.getPersistentData().contains(HOME) ? BlockPos.of(p.getPersistentData().getLong(HOME)) : over.getSharedSpawnPos();
        if (a != null) {
            if (a.phase == TripData.Phase.ASCENT && a.ship != null) {
                Flight f = SpaceData.get(p.server).flights.get(a.flight);
                if (f != null) { stepOff(f, p.getUUID()); SpaceData.get(p.server).changed(); }
            }
            a.leaving = true; a.ship = null; d.setDirty();
        }
        if (p == standIn) { end(p.server, p.getUUID()); return; }
        CalmTeleport.whenReady(p, over, h.getX() + 0.5, h.getZ() + 0.5, () -> {
            BlockPos at = Places.ground(over, h);
            p.teleportTo(over, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, p.getYRot(), 0);
            p.setDeltaMovement(0, 0, 0);
            p.fallDistance = 0;
            p.getPersistentData().remove(HOME);
            end(p.server, p.getUUID());
        });
        say(p, msg);
    }

    static void gravity(ServerPlayer p, boolean floating) {
        AttributeInstance a = p.getAttribute(Attributes.GRAVITY);
        if (a == null) return;
        if (!floating) a.removeModifier(FLOAT);
        else if (a.getModifier(FLOAT) == null) a.addTransientModifier(new AttributeModifier(FLOAT, -0.85, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    static void watch(ServerPlayer p) {
        MoonTravel.Where w = MoonTravel.where(p);
        TripData d = TripData.get(p.server);
        TripData.Away a = d.away.get(p.getUUID());
        gravity(p, w == MoonTravel.Where.ORBIT);
        if (CalmTeleport.pending(p) || !p.isAlive()) return;
        if (w == MoonTravel.Where.EARTH) {
            if (a != null) { end(p.server, p.getUUID()); p.getPersistentData().remove(HOME); }      // brought down some other way
            return;
        }
        boolean staff = p.isCreative() || p.isSpectator();
        if (a == null) { if (!staff) home(p, "No flight brought you here, so you are back on the ground."); return; }
        if (a.leaving) { home(p, ""); return; }
        if (!on()) { home(p, "Crewed flights were switched off: you are back on the ground."); return; }
        if (a.phase == TripData.Phase.ASCENT) {
            Flight f = SpaceData.get(p.server).flights.get(a.flight);
            if (f == null || !f.active()) {
                if (f != null && f.state == Flight.State.DONE) { a.phase = TripData.Phase.ORBIT; d.setDirty(); }
                else { home(p, "The flight ended early: you are back on the ground."); return; }
            }
        }
        if (a.phase == TripData.Phase.TRANSIT) {
            long left = a.arriveAt - p.server.overworld().getGameTime();
            if (left <= 0) { if (!toMoon(p)) home(p, "The Moon could not be reached: you are back on the ground."); return; }
            p.displayClientMessage(Component.literal("To the Moon: " + (left + 19) / 20 + " s"), true);
        }
        if (w == MoonTravel.Where.ORBIT && !staff && p.blockPosition().distSqr(CABIN) > 24 * 24) toCabin(p);
        if (w == MoonTravel.Where.MOON && !staff) {
            double x = p.getX() - MoonTravel.SITE.getX(), z = p.getZ() - MoonTravel.SITE.getZ(), r = Math.hypot(x, z);
            if (r > SOFT_RADIUS) {
                toMoon(p);
                say(p, "Too far from the landing site for your air and radio: you were brought back.");
            }
        }
    }
}
