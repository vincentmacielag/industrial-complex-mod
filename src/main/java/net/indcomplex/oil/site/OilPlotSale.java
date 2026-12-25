/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.oil.site;

import net.indcomplex.core.Lanes;
import net.indcomplex.map.MapLayers;
import net.indcomplex.property.Claim;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

final class OilPlotSale {
    private OilPlotSale() {}

    static final String LAYER = "oil_plots";

    private record Ask(String plot, long at) {}
    private static final Map<UUID, Ask> ASKED = new HashMap<>();

    static void init() {
        MapLayers.layer(new MapLayers.Layer(LAYER, "Oil plots", MapLayers.Icon.LAND_SALE, 0xFFD97706, true));
        MapLayers.add(LAYER, OilPlotSale::marks);
    }

    private static String size(OilPlots.Rect r) { return (r.x1() - r.x0() + 1) + " x " + (r.z1() - r.z0() + 1); }
    private static String country(OilPlots.Plot p) { return net.indcomplex.factions.Nation.shortName(p.country()); }

    private static String facts(OilPlots.Plot p) {
        return "Sure oil (rich) all over the pumpjack field, " + size(p.field()) + " blocks. Refinery ground " + size(p.pad()) + ".";
    }

    private static void marks(ServerPlayer pl, Consumer<MapLayers.Mark> out) {
        if (!Lanes.on("oil")) return;
        ServerLevel ow = pl.server.overworld();
        var sites = OilSites.get(pl.server).sites;
        for (OilPlots.Plot p : OilPlots.all()) {
            var a = OilLand.area(p);
            RefinerySite s = sites.get(p.id());
            Claim c = s == null ? null : OilLand.claim(ow, p);
            boolean mine = c != null && c.isMember(pl.getUUID());
            MapLayers.Mark m = MapLayers.Mark.at(p.id(), mine ? "Your oil plot, " + country(p) : s != null ? "Oil plot (sold), " + country(p) : "Oil plot for sale, " + country(p), a.cx(), a.cz())
                    .area(a.width(), a.depth());
            if (mine) m.icon(MapLayers.Icon.LAND_OWN).text(facts(p) + "\n" + s.pumpjacks.size() + " pumpjacks working for the site.");
            else if (s != null) m.color(0xFF6B7280).text("Already sold.");
            else m.text(OilLand.money(OilPlots.price()) + ". " + facts(p)).button("Buy this plot", q -> press(q, p.id()));
            out.accept(m);
            var f = p.field();                                    // the pumpjack field, outlined on its own
            MapLayers.Mark field = MapLayers.Mark.at(p.id() + "_field", "Pumpjack field, " + size(f), (f.x0() + f.x1()) / 2, (f.z0() + f.z1()) / 2)
                    .area(f.x1() - f.x0() + 1, f.z1() - f.z0() + 1).color(0xFF16A34A).text("Pumpjacks go anywhere in here. The rest of the plot is the refinery ground.");
            out.accept(field);
        }
    }

    /** First press asks, the second one within 30 seconds buys. */
    private static String press(ServerPlayer p, String plot) {
        long now = p.server.overworld().getGameTime();
        Ask a = ASKED.get(p.getUUID());
        if (a == null || !a.plot.equals(plot) || now - a.at > 600 || now < a.at) {
            ASKED.put(p.getUUID(), new Ask(plot, now));
            return "Press Buy again: " + net.indcomplex.business.Business.payerName(p) + " pays " + OilLand.money(OilPlots.price()) + ".";
        }
        String no = OilLand.buy(p, plot);
        if (no != null) return no;
        ASKED.remove(p.getUUID());
        return "Bought. The plot's edges are marked while you are there. Place pumpjacks on its field. Next: order the refinery on your Tablet, Refinery app (or My businesses).";
    }

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("oilplots")
                .executes(c -> list(c.getSource()))
                .then(Commands.literal("buy").then(Commands.argument("plot", StringArgumentType.word()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    String plot = StringArgumentType.getString(c, "plot");
                    Ask a = ASKED.get(p.getUUID());
                    boolean second = a != null && a.plot.equals(plot);
                    String said = press(p, plot);
                    MutableComponent m = Component.literal(said);
                    if (!second || said.startsWith("Still looking")) m.append(Component.literal(" ")).append(click("[Buy]", "/oilplots buy " + plot));
                    p.sendSystemMessage(m);
                    return 1;
                }))));
    }

    private static MutableComponent click(String label, String command) {
        return Component.literal(label).withStyle(s -> s.withColor(ChatFormatting.GREEN).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)));
    }

    private static int list(CommandSourceStack src) {
        if (!Lanes.on("oil")) { src.sendFailure(Component.literal("Oil plots are switched off on this server.")); return 0; }
        var sites = OilSites.get(src.getServer()).sites;
        src.sendSuccess(() -> Component.literal("Oil plots, " + OilLand.money(OilPlots.price()) + " each. Sure oil all over the field. Also on the map, layer Oil plots."), false);
        for (OilPlots.Plot p : OilPlots.all()) {
            var a = OilLand.area(p);
            MutableComponent m = Component.literal(country(p) + " at " + a.cx() + ", " + a.cz() + ": field " + size(p.field()) + ", refinery ground " + size(p.pad()) + " ");
            m.append(sites.containsKey(p.id()) ? Component.literal("sold").withStyle(ChatFormatting.GRAY) : click("[Buy]", "/oilplots buy " + p.id()));
            src.sendSuccess(() -> m, false);
        }
        return 1;
    }
}
