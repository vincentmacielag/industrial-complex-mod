/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class Space {
    private Space() {}

    public static final List<FlightListener> LISTENERS = new CopyOnWriteArrayList<>();
    public static DeferredItem<net.minecraft.world.item.Item> LIQUID_OXYGEN;
    public static final long OXYGEN_PRICE = 40;

    public static boolean enabled() { return SpaceConfig.enabled(); }

    public static void init(IEventBus modBus) {
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.COMMON, SpaceConfig.SPEC, "indcomplex-space.toml");
        modBus.addListener(SpaceConfig::onLoad);
        LIQUID_OXYGEN = Reg.item("liquid_oxygen", Reg.Tab.MATERIALS);
        Shops.price(Kits.OXYGEN, OXYGEN_PRICE, Shops.MATERIAL);   // sold by Bedrock Builders through the MATERIAL rule
        modBus.addListener(SpaceNet::register);
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> SpaceCommands.register(e));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                SpaceData d = SpaceData.get(p.server);
                SpaceNet.send(p, SpaceNet.sites(d));
                SpaceNet.send(p, SpaceNet.flights(d));
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        net.indcomplex.space.flight.SimInit.init();
        net.indcomplex.space.site.SiteInit.init(modBus);
        net.indcomplex.space.contracts.MoneyInit.init(modBus);
        net.indcomplex.space.console.FeedInit.init(modBus);
        Checks.add("space", r -> {
            // each part on its own: one that throws is a FAIL line and the others still run
            part(r, "foundation", () -> SpaceCheck.run(r));
            part(r, "flight", () -> net.indcomplex.space.flight.SimCheck.run(r));
            part(r, "site", () -> net.indcomplex.space.site.SiteCheck.run(r));
            part(r, "money", () -> net.indcomplex.space.contracts.MoneyCheck.run(r));
            part(r, "console", () -> net.indcomplex.space.console.FeedCheck.run(r));
            r.done();
        });
    }

    private static void tick(MinecraftServer s) {
        int n = s.getTickCount();
        if (n % 200 == 3) {
            SpaceData d = SpaceData.get(s);
            if (!d.broken()) {
                OwnerKey.settle(s, d);
                // land that changed hands: pieces follow the claim (vehicles keep their saved owner)
                for (SiteRec r : new ArrayList<>(d.pieces())) d.setPieceOwner(r.pos(), OwnerKey.of(s.overworld(), r.pos()));
            }
        }
        if (n % 5 == 0) {
            SpaceData d = SpaceData.get(s);
            if (d.resync) { d.resync = false; SpaceNet.syncAll(s, d); }
        }
    }

    /** Tells every listener; one that fails does not stop the others or the flight. */
    public static void fire(MinecraftServer s, Flight f, String event) {
        for (FlightListener l : LISTENERS) {
            try { l.on(s, f, event); }
            catch (Throwable t) { IndComplex.LOG.error("space listener failed on {}", event, t); }
        }
    }

    /** For the headquarters: a few plain lines about one account ("b:id", "p:uuid", or a bare business id / player uuid). */
    public static List<String> summary(MinecraftServer s, String account) {
        String key = account.startsWith("b:") || account.startsWith("p:") ? account
                : net.indcomplex.business.Business.nameOf(account) != null ? "b:" + account : "p:" + account;
        SpaceData d = SpaceData.get(s);
        List<String> out = new ArrayList<>();
        for (Vehicle v : d.vehiclesOf(key))
            out.add((v.name.isEmpty() ? net.indcomplex.space.site.Assembly.typeName(v.type) : v.name) + ": " + (Big.inOrbit(v) ? "in orbit" : v.state.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ')) + ", " + v.flights + " flights");
        for (Flight f : d.flightsOf(key)) if (f.active()) out.add("A launch is running now.");
        var q = SpaceApi.money.quote(s, key);
        if (q.getLong("held") > 0) out.add("$" + q.getLong("held") + " of space pay is waiting for the next hour.");
        out.addAll(net.indcomplex.space.contracts.Payouts.summaryLines(s, key));
        return out;
    }

    private interface Part { void run() throws Exception; }
    private static void part(Checks.Report r, String name, Part p) {
        try { p.run(); }
        catch (Throwable t) {
            net.indcomplex.IndComplex.LOG.error("space check part {} threw", name, t);
            r.check("the " + name + " part of the check ran without an error", false, t);
        }
    }
}
