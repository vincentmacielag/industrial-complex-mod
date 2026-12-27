/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.console;

import net.indcomplex.space.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/** Server side of the flight console and of the video: answers the screens and sends flight records to watch. */
public final class ConsoleServer {
    private ConsoleServer() {}
    public static final String CONSOLE = "flight_console";
    static final double REACH = 8;
    private static final Set<UUID> ANNOUNCED = new HashSet<>();

    static void init() {
        SpaceNet.consoleReqHandler = (p, r) -> send(p, r.pos(), r.tab(), "", false);
        SpaceNet.consoleActHandler = ConsoleServer::act;
        SpaceNet.replayHandler = ConsoleServer::watch;
        def("fleet", ConsoleServer::fleet, ConsoleServer::fleetAct);
        def("contracts", ConsoleServer::contracts, ConsoleServer::contractAct);
        def("countdown", ConsoleServer::countdown, ConsoleServer::launchAct);
        def("map", ConsoleServer::map, null);
        def("reports", ConsoleServer::reports, null);
    }

    private interface State { CompoundTag get(ServerPlayer p, String owner, BlockPos console); }
    private interface Do { String run(ServerPlayer p, String owner, BlockPos console, String act, CompoundTag data); }
    private static void def(String id, State st, Do act) {
        if (ConsoleTabs.get(id) != null) return;
        ConsoleTabs.register(id, new ConsoleTabs.Source() {
            @Override public CompoundTag state(ServerPlayer p, String owner, BlockPos console) { return st.get(p, owner, console); }
            @Override public String act(ServerPlayer p, String owner, BlockPos console, String a, CompoundTag d) {
                return act == null ? ConsoleTabs.Source.super.act(p, owner, console, a, d) : act.run(p, owner, console, a, d);
            }
        });
    }

    /** "" when the player may use the console at pos, else one sentence. */
    static String mayUse(ServerPlayer p, BlockPos pos) {
        SpaceData d = SpaceData.get(p.server);
        if (d.broken()) return "The space records could not be read, so the console is off; the server log says why.";
        SiteRec r = d.piece(pos);
        if (r == null || !r.piece().equals(CONSOLE) || p.serverLevel() != p.server.overworld()) return "There is no flight console here.";
        if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > REACH * REACH) return "Walk up to the flight console first.";
        if (r.owner().isEmpty()) return "This console stands on nobody's land: buy a deed here (or move the console onto your own land).";
        if (!OwnerKey.isMember(r.owner(), p.getUUID())) return "This console belongs to " + OwnerKey.name(p.server, r.owner()) + "; only its members can use it.";
        return "";
    }

    /** Opens the console screen for a player, or says why not. */
    public static void open(ServerPlayer p, BlockPos pos, String tab) { send(p, pos, tab, "", true); }

    static void send(ServerPlayer p, BlockPos pos, String tab, String note, boolean open) {
        String no = mayUse(p, pos);
        if (!no.isEmpty()) {
            if (open) p.displayClientMessage(Component.literal(no), false);
            return;
        }
        SiteRec r = SpaceData.get(p.server).piece(pos);
        CompoundTag t = new CompoundTag();
        t.putString("tab", tab);
        t.putString("owner", OwnerKey.name(p.server, r.owner()));
        t.putString("note", note);
        t.putBoolean("open", open);
        ConsoleTabs.Source src = ConsoleTabs.get(tab);
        if (src != null) t.put("state", src.state(p, r.owner(), pos));
        SpaceNet.send(p, new SpaceNet.ConsoleState(pos, t));
    }

    private static void act(ServerPlayer p, BlockPos pos, String act, CompoundTag data) {
        if (!mayUse(p, pos).isEmpty()) return;
        int cut = act.indexOf('/');
        if (cut < 0) return;
        String tab = act.substring(0, cut);
        ConsoleTabs.Source src = ConsoleTabs.get(tab);
        if (src == null) return;
        String owner = SpaceData.get(p.server).piece(pos).owner();
        String said = src.act(p, owner, pos, act.substring(cut + 1), data);
        send(p, pos, tab, said.isEmpty() ? "Done." : said, false);
    }

    // the plain tabs

    static String nameOf(Vehicle v) { return v.name.isEmpty() ? net.indcomplex.space.site.Assembly.typeName(v.type) : v.name; }

    private static CompoundTag fleet(ServerPlayer p, String owner, BlockPos console) {
        ListTag rows = new ListTag();
        for (Vehicle v : SpaceData.get(p.server).vehiclesOf(owner)) {
            CompoundTag e = new CompoundTag();
            e.putString("name", nameOf(v));
            e.putString("state", Big.inOrbit(v) ? "IN_ORBIT" : v.state.name());
            e.putInt("flights", v.flights);
            e.putInt("landings", v.goodLandings);
            e.putString("at", (v.restPos != null ? v.restPos : v.mountPos).toShortString());
            rows.add(e);
        }
        CompoundTag t = new CompoundTag();
        t.put("rows", rows);
        return t;
    }

    private static CompoundTag contracts(ServerPlayer p, String owner, BlockPos console) {
        CompoundTag t = new CompoundTag();
        t.put("offers", SpaceApi.money.offers(p, owner));
        t.put("accepted", SpaceApi.money.accepted(p.server, owner));
        t.put("quote", SpaceApi.money.quote(p.server, owner));
        return t;
    }
    private static String contractAct(ServerPlayer p, String owner, BlockPos console, String act, CompoundTag data) {
        if (!act.equals("accept")) return "That button does nothing here.";
        String s = SpaceApi.money.accept(p, owner, data.getInt("id"));
        return s.isEmpty() ? "Job accepted." : s;
    }

    /** The mounts of this owner, nearest to the console first. */
    private static List<SiteRec> mounts(SpaceData d, String owner, BlockPos console) {
        List<SiteRec> l = new ArrayList<>();
        for (SiteRec r : d.pieces()) if (r.piece().equals("launch_mount") && r.owner().equals(owner)) l.add(r);
        l.sort(Comparator.comparingDouble(r -> r.pos().distSqr(console)));
        return l;
    }
    /** What this pad can launch, judged by what stands around it. */
    private static String padKind(SpaceData d, SiteRec m) {
        if (net.indcomplex.space.site.Tower.find(d, m.pos(), m.owner()) != null) return "Anvil pad";
        for (String type : new String[] {Kits.HERON, Kits.CRICKET})
            if (net.indcomplex.space.site.Assembly.needs(d, m.pos(), m.owner(), type).stream().allMatch(net.indcomplex.space.site.Assembly.Need::ok))
                return type.equals(Kits.HERON) ? "Heron pad" : "Cricket pad";
        return "Unfinished pad";
    }

    private static CompoundTag countdown(ServerPlayer p, String owner, BlockPos console) {
        SpaceData d = SpaceData.get(p.server);
        ListTag mounts = new ListTag();
        for (SiteRec r : mounts(d, owner, console)) {
            if (mounts.size() >= 40) break;
            CompoundTag e = new CompoundTag();
            e.putLong("mount", r.pos().asLong());
            e.putString("name", padKind(d, r) + " " + (mounts.size() + 1));
            e.putInt("away", (int) Math.sqrt(r.pos().distSqr(p.blockPosition())));
            Vehicle v = d.vehicleOnMount(r.pos());
            Vehicle ship = Big.ship(d, r.pos(), owner);
            e.putString("vehicle", v == null ? ship == null ? "" : nameOf(ship) : Big.ANVIL.equals(v.type) && ship != null ? nameOf(v) + " + " + nameOf(ship) : nameOf(v));
            Flight f = d.activeFlightAt(r.pos());
            if (f != null) e.putUUID("flight", f.id);
            CompoundTag st = SpaceApi.launch.status(p.server, r.pos());
            ListTag lines = st.getList("lines", 8).copy();
            if (lines.isEmpty() && f != null) lines.add(StringTag.valueOf("Launch running."));
            e.put("lines", lines);
            String why = f != null ? "A launch is running here." : SpaceApi.launch.poll(p, r.pos());
            e.putString("why", why);
            e.put("step", net.indcomplex.space.site.MountMenu.consoleStep(p, d, r.pos(), owner));
            if (v != null && f == null) {
                boolean big = Big.ANVIL.equals(v.type);
                if (big || net.indcomplex.space.site.Mission.of(p.server, d, r.pos(), owner).equals(net.indcomplex.space.site.Mission.CREW))
                    e.putString("warn", net.indcomplex.space.crew.MountCrew.unpaid(p, r.pos(), owner, big, SpaceApi.money.accepted(p.server, owner).getString("kind")));
            }
            mounts.add(e);
        }
        CompoundTag t = new CompoundTag();
        t.put("mounts", mounts);
        return t;
    }

    /** Opens the mount screen from the console; it works as far from the mount as the screen itself does. */
    private static String openMount(ServerPlayer p, BlockPos mount) {
        int away = (int) Math.sqrt(mount.distSqr(p.blockPosition()));
        if (away >= net.indcomplex.space.site.SiteNumbers.USE_REACH || !p.serverLevel().isLoaded(mount))
            return "That mount is " + away + " blocks away, at " + mount.toShortString() + ": walk up to it and right-click it.";
        SpaceNet.mountHandler.handle(p, mount, "open", new CompoundTag());
        return "The mount screen is open.";
    }
    /** Fleet, "Build a rocket": the nearest empty mount. */
    private static String fleetAct(ServerPlayer p, String owner, BlockPos console, String act, CompoundTag data) {
        if (!act.equals("build")) return "That button does nothing here.";
        SpaceData d = SpaceData.get(p.server);
        List<SiteRec> l = mounts(d, owner, console);
        if (l.isEmpty()) return "You have no Launch Mount: Hartmann Machine Tools sells it (Market tablet). Place it on this land.";
        for (SiteRec r : l) if (!net.indcomplex.space.site.Assembly.holds(d, r.pos(), owner)) return openMount(p, r.pos());
        return "Every mount of yours holds a rocket already: open one on the Launch tab.";
    }

    private static String launchAct(ServerPlayer p, String owner, BlockPos console, String act, CompoundTag data) {
        BlockPos mount = BlockPos.of(data.getLong("mount"));
        SiteRec r = SpaceData.get(p.server).piece(mount);
        if (r == null || !r.piece().equals("launch_mount") || !r.owner().equals(owner)) return "That launch mount is not yours anymore.";
        if (act.equals("open")) return openMount(p, mount);
        if (!Space.enabled() && !act.equals("abort")) return "Rockets are switched off on this server, so nothing can launch.";
        return switch (act) {
            case "poll" -> { String s = SpaceApi.launch.poll(p, mount); yield s.isEmpty() ? "All stations are go." : s; }
            case "go" -> { String s = SpaceApi.launch.go(p, mount); yield s.isEmpty() ? "Countdown started. Press Watch live to see it." : s; }
            case "load", "test" -> net.indcomplex.space.site.MountMenu.consoleAct(p, SpaceData.get(p.server), mount, owner, act);
            case "abort" -> { String s = SpaceApi.launch.abort(p, mount); yield s.isEmpty() ? "Countdown stopped. Nothing was lost." : s; }
            default -> "That button does nothing here.";
        };
    }

    /** Pads and every flight still on record, newest first. */
    private static CompoundTag map(ServerPlayer p, String owner, BlockPos console) {
        CompoundTag t = new CompoundTag();
        ListTag l = new ListTag();
        for (Flight f : newestFirst(SpaceData.get(p.server), owner)) {
            if (l.size() >= 6) break;
            if (f.profile.equals(Profiles.STATIC_FIRE)) continue;
            l.add(f.publicTag());
        }
        t.put("flights", l);
        t.putLong("now", p.server.overworld().getGameTime());
        return t;
    }

    private static CompoundTag reports(ServerPlayer p, String owner, BlockPos console) {
        ListTag l = new ListTag();
        for (Flight f : newestFirst(SpaceData.get(p.server), owner)) {
            CompoundTag e = new CompoundTag();
            e.putUUID("id", f.id);
            e.putString("profile", f.profile);
            e.putString("state", f.state.name());
            e.putLong("day", f.startTick / 24000 + 1);
            // SIM keeps the report as a list of lines
            StringBuilder said = new StringBuilder();
            for (net.minecraft.nbt.Tag line : f.reveal.getList("report", net.minecraft.nbt.Tag.TAG_STRING))
                said.append(said.isEmpty() ? "" : " ").append(line.getAsString());
            e.putString("report", said.toString());
            l.add(e);
        }
        CompoundTag t = new CompoundTag();
        t.put("rows", l);
        return t;
    }

    private static List<Flight> newestFirst(SpaceData d, String owner) {
        List<Flight> l = new ArrayList<>(d.flightsOf(owner));
        l.sort(Comparator.comparingLong((Flight f) -> f.startTick).reversed());
        return l;
    }

    // video

    /** Sends one flight record to watch: live if it is running, else as a replay. Works from anywhere. */
    static void watch(ServerPlayer p, UUID id) {
        SpaceData d = SpaceData.get(p.server);
        Flight f = d.flights.get(id);
        if (f == null) { p.displayClientMessage(Component.literal("That flight is no longer on record; only the last 20 are kept."), false); return; }
        if (!OwnerKey.isMember(f.owner, p.getUUID()) && !p.hasPermissions(2)) {
            p.displayClientMessage(Component.literal("That launch belongs to " + OwnerKey.name(p.server, f.owner) + "; only its members get the video."), false);
            return;
        }
        CompoundTag t = f.publicTag();
        t.putString("ownerName", OwnerKey.name(p.server, f.owner));
        SpaceNet.send(p, new SpaceNet.FeedOpen(t));
    }

    /** /webcast: the running launch of anything you belong to, else the latest one as a replay. */
    static int webcast(ServerPlayer p, boolean replayOnly) {
        Flight best = null;
        for (Flight f : SpaceData.get(p.server).flights.values()) {
            if (!OwnerKey.isMember(f.owner, p.getUUID()) || (replayOnly && f.active())) continue;
            if (best == null || (f.active() && !best.active()) || (f.active() == best.active() && f.startTick > best.startTick)) best = f;
        }
        if (best == null) {
            p.displayClientMessage(Component.literal("No launch to show yet: place a Launch Mount and a Landing Pad on your land, then right-click the mount and choose the Cricket."), false);
            return 0;
        }
        watch(p, best.id);
        return 1;
    }

    /** Tells the members once when a countdown starts, with a link to the video. */
    static void announce(MinecraftServer s) {
        SpaceData d = SpaceData.get(s);
        if (d.broken()) return;
        ANNOUNCED.retainAll(d.flights.keySet());
        for (Flight f : d.flights.values()) {
            if (f.state != Flight.State.COUNTDOWN || !ANNOUNCED.add(f.id)) continue;
            Component link = Component.literal("[Watch live]").withStyle(st -> st.withColor(ChatFormatting.AQUA).withUnderlined(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/webcast")));
            for (ServerPlayer p : OwnerKey.online(s, f.owner))
                p.displayClientMessage(Component.literal("Launch countdown is running. ").append(link).append(Component.literal(" or type /webcast")), false);
        }
    }
}
