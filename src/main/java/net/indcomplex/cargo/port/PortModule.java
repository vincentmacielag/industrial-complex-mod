/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo.port;

import net.indcomplex.business.BizData;
import net.indcomplex.cargo.*;
import net.indcomplex.economy.Money;
import net.indcomplex.map.NationMap;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

/** Own ports: the survey, the Port Office, /cargoport, and the once-in-a-while upkeep. */
public final class PortModule {
    private PortModule() {}

    /** A finished or running survey of one player. */
    private static final class Survey {
        UUID player;
        BlockPos office;
        String account = "";
        SeaRoute route;
        long made;
    }

    private static Survey running;
    private static final Map<UUID, Survey> ready = new HashMap<>();
    private static final long KEEP = 20 * 60 * 10, SLICE = 8_000_000L;

    public static void init(IEventBus modBus) {
        PortBlocks.init();
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> ops(e.getServer()).registerAll());
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { running = null; ready.clear(); });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener(PortModule::commands);
    }

    static PortOps ops(MinecraftServer s) { return new PortOps(Cargo.engine(s), PortData.get(s)); }

    static void say(ServerPlayer p, String m) { p.sendSystemMessage(Component.literal("[Port] " + m)); }

    static Map<String, List<List<int[]>>> lanesByPort() {
        Map<String, List<List<int[]>>> out = new LinkedHashMap<>();
        for (Place a : Places.of(Place.Type.PORT)) {
            if (!Places.ownerOf(a.id()).isEmpty() || Places.landing(a.id())) continue;
            for (Place b : Places.of(Place.Type.PORT))
                if (a != b && !Places.landing(b.id()) && Places.ownerOf(b.id()).isEmpty() && SeaLanes.has(a.id(), b.id()))
                    out.computeIfAbsent(a.id(), k -> new ArrayList<>()).add(SeaLanes.path(a.id(), b.id()));
        }
        return out;
    }

    // ------------------------------------------------------------------ the survey
    static void survey(ServerPlayer p, BlockPos office) {
        if (!net.indcomplex.core.Lanes.on("cargo")) { say(p, "Shipping is switched off on this server right now."); return; }
        ServerLevel lv = p.server.overworld();
        if (p.level() != lv) { say(p, "Ports only work in the overworld."); return; }
        ready.remove(p.getUUID());
        if (running != null) { say(p, "A survey is already running. Try again in a few seconds."); return; }
        CargoEngine g = Cargo.engine(p.server);
        String account = PortRules.landAccount(lv, office);
        boolean land = !account.isEmpty() && g.env.role(account, p.getUUID()) >= BizData.PARTNER;
        say(p, "Survey of " + office.getX() + " " + office.getZ() + ". A port needs four things.");
        say(p, "1. Your land: " + (land ? "yes, " + g.env.name(account) + "." : account.isEmpty()
                ? "NO. Buy this coast land, or a dry dock, first." : "NO. It belongs to " + g.env.name(account) + ", and you must be its owner or partner."));
        PortRules.Water water = PortRules.water(lv, office);
        say(p, "2. Deep water within " + PortRules.WATER_RADIUS + " blocks: " + (water.enough() ? "yes." : "NO. Ships need a wide stretch of water at sea level, "
                + PortRules.WATER_DEPTH + " blocks deep or more. Move closer to the sea."));
        boolean road = PortRules.truckAccess(lv, office);
        say(p, "3. Truck access: " + (road ? "yes." : "NO. Clear a flat strip 3 wide and 8 long, level with the office, on one side of it."));
        if (!land || !water.enough() || !road) { say(p, "Nothing to pay. Fix what says NO and survey again."); return; }
        PortData.Port has = ops(p.server).openPortOf(account);
        if (has != null) { say(p, "You already run a port at " + has.office.getX() + " " + has.office.getZ() + ". Break its Port Office first; you keep the licence."); return; }
        say(p, "4. Sea route: working it out on the map, this takes a few seconds.");
        Survey s = new Survey();
        s.player = p.getUUID();
        s.office = office.immutable();
        s.account = account;
        s.route = new SeaRoute(NationMap.get()::heightAt, water.nearest().getX(), water.nearest().getZ(), lanesByPort());
        running = s;
    }

    private static void finished(MinecraftServer server, Survey s) {
        ServerPlayer p = server.getPlayerList().getPlayer(s.player);
        if (p == null) return;
        if (s.route.result() == null) { say(p, "4. Sea route: NO. " + s.route.problem() + " Nothing to pay."); return; }
        double near = Double.MAX_VALUE;
        String name = "";
        for (var e : s.route.result().entrySet()) {
            double len = 0;
            for (int i = 1; i < e.getValue().size(); i++)
                len += Math.hypot(e.getValue().get(i)[0] - e.getValue().get(i - 1)[0], e.getValue().get(i)[1] - e.getValue().get(i - 1)[1]);
            if (len < near) { near = len; name = Places.name(e.getKey()); }
        }
        s.made = server.overworld().getGameTime();
        ready.put(s.player, s);
        long price = ops(server).price(s.account);
        say(p, "4. Sea route: yes, to all " + s.route.result().size() + " country ports. Nearest: " + name + ", " + String.format(Locale.ROOT, "%.1f", near / 1000) + " km.");
        String what = price == 0 ? "Open the port (licence already paid)" : "Pay " + Money.fmt(price) + " and open the port";
        p.sendSystemMessage(Component.literal("[" + what + "]").withStyle(st -> st.withColor(ChatFormatting.GREEN).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/cargoport open"))));
        say(p, "Click the green line or type /cargoport open within 10 minutes. A shipping line then pays " + Money.fmt(CargoPrices.PORT_CALL_FEE)
                + " per game day while you are online. A Port Office block must stand on the surveyed spot.");
    }

    static void open(ServerPlayer p) {
        Survey s = ready.get(p.getUUID());
        ServerLevel lv = p.server.overworld();
        if (s == null || lv.getGameTime() - s.made > KEEP) { say(p, "Survey the spot first: right-click your Port Office."); return; }
        if (!net.indcomplex.core.Lanes.on("cargo")) { say(p, "Shipping is switched off on this server right now."); return; }
        if (!lv.isLoaded(s.office) || !lv.getBlockState(s.office).is(PortBlocks.OFFICE.get())) {
            say(p, "Place a Port Office on the surveyed spot " + s.office.getX() + " " + s.office.getY() + " " + s.office.getZ() + " and stand near it.");
            return;
        }
        if (!PortRules.landAccount(lv, s.office).equals(s.account) || !PortRules.water(lv, s.office).enough() || !PortRules.truckAccess(lv, s.office)) {
            say(p, "Something about the spot has changed since the survey. Right-click the Port Office to survey again. Nothing was paid.");
            return;
        }
        Result r = ops(p.server).open(s.account, p.getUUID(), s.office, s.route.result());
        if (r.ok()) ready.remove(p.getUUID());
        say(p, r.message());
    }

    static void status(ServerPlayer p) {
        CargoEngine g = Cargo.engine(p.server);
        int n = 0;
        for (PortData.Port port : PortData.get(p.server).ports.values()) {
            if (g.env.role(port.account, p.getUUID()) < 0) continue;
            n++;
            say(p, port.name + " at " + port.office.getX() + " " + port.office.getZ() + " (" + g.env.name(port.account) + "): "
                    + (port.open ? "open" : "closed") + ", " + g.data.used(port.account, port.id) + " of " + g.capacity(port.account, port.id) + " stacks stored.");
        }
        if (n == 0) say(p, "You have no port. Buy a Port Office at Harbor Supply Co., or check a spot for free with /cargoport survey.");
    }

    private static void tick(MinecraftServer s) {
        if (running != null) {
            running.route.step(SLICE);
            if (running.route.done()) {
                Survey done = running;
                running = null;
                finished(s, done);
            }
        }
        if (s.getTickCount() % 100 != 0 || PortData.get(s).ports.isEmpty()) return;
        PortOps ops = ops(s);
        ops.handOver();
        ServerLevel lv = s.overworld();
        for (PortData.Port p : ops.data.ports.values()) {
            if (!p.open) continue;
            if (!PortRules.landAccount(lv, p.office).equals(p.account)) ops.close(p, "the land is no longer yours");
            else if (lv.isLoaded(p.office) && !lv.getBlockState(p.office).is(PortBlocks.OFFICE.get())) ops.close(p, "the Port Office is gone");
        }
        ops.calls();
    }

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("cargoport")
                .executes(c -> { status(c.getSource().getPlayerOrException()); return 1; })
                .then(Commands.literal("survey").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    survey(p, p.blockPosition());
                    return 1;
                }))
                .then(Commands.literal("open").executes(c -> { open(c.getSource().getPlayerOrException()); return 1; })));
    }
}
