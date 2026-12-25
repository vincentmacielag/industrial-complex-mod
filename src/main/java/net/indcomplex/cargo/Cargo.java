/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Random;
import java.util.UUID;

public final class Cargo {
    private Cargo() {}
    private static final Random RANDOM = new Random();

    public static void init(IEventBus modBus) {
        modBus.addListener(CargoNet::register);
        CargoBlocks.init();
        modBus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent e) -> e.registerBlock(
                net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,
                (level, pos, state, be, side) -> CargoBlocks.bayHandler(level, pos, side), CargoBlocks.BAY.get()));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            MinecraftServer s = e.getServer();
            if (s.getTickCount() % 20 != 0) return;
            engine(s).tick();
            CargoShow.send(s);
            DeskServer.refresh(s);
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {
            Places.clearAdded();
            DeskServer.clear();
            CargoShow.clear();
        });
        NeoForge.EVENT_BUS.addListener(Cargo::commands);
        net.indcomplex.cargo.port.PortModule.init(modBus);
        CargoCheck.init();
        net.indcomplex.cargo.show.ShowCheck.init();
    }

    /** The engine of this server: all state is in the saved data, so it is cheap to make one each time. */
    public static CargoEngine engine(MinecraftServer s) {
        CargoData d = CargoData.get(s);
        return new CargoEngine(d, new Env(s, d), RANDOM);
    }

    /** A dry dock has let a ship out for the shipping company (called by the dock, once per launch). */
    public static void dockLaunched(net.minecraft.server.level.ServerLevel lv, net.indcomplex.shipyard.DockDef dock, String shipId, String account) {
        VehicleType t = shipId.equals("coaster") ? VehicleType.COASTER : VehicleType.FREIGHTER;
        var item = t == VehicleType.FREIGHTER
                ? new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(t.item)))
                : net.minecraft.world.item.ItemStack.EMPTY;
        engine(lv.getServer()).launched(account, t, dock.x, dock.z, item);
    }

    // ------------------------------------------------------------------ /cargo, for players and the console
    private static final String HELP = "Use: /cargo status, or /cargo <action> key=value ... Actions: account, select, hire, fire, buy, register, fromdock, "
            + "withdraw, repair, autorepair, offers, book, bring, minerun, transfer, send, turnback, redirect, hauling, route, routeoff, own, put, putall, take. "
            + "The console adds as=<player name>.";

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("cargo").executes(c -> run(c.getSource(), "status"))
                .then(Commands.argument("line", StringArgumentType.greedyString()).executes(c -> run(c.getSource(), StringArgumentType.getString(c, "line")))));
    }

    private static void say(CommandSourceStack src, String m) { src.sendSystemMessage(Component.literal(m)); }

    private static int run(CommandSourceStack src, String line) {
        String[] words = line.trim().split("\\s+");
        String action = words[0].toLowerCase(java.util.Locale.ROOT);
        CompoundTag data = new CompoundTag();
        for (int i = 1; i < words.length; i++) {
            int eq = words[i].indexOf('=');
            if (eq < 1) { say(src, HELP); return 0; }
            String k = words[i].substring(0, eq), v = words[i].substring(eq + 1);
            switch (k) {
                case "vehicle", "crew", "job", "slot" -> {
                    try { data.putInt(k, Integer.parseInt(v)); } catch (NumberFormatException x) { say(src, k + " must be a number."); return 0; }
                }
                case "on", "back", "once", "empty" -> data.putBoolean(k, v.equals("true") || v.equals("yes") || v.equals("on"));
                default -> data.putString(k, v);
            }
        }
        MinecraftServer s = src.getServer();
        ServerPlayer p = src.getPlayer();
        UUID actor = p == null ? null : p.getUUID();
        if (data.contains("as")) {
            if (!src.hasPermission(2)) { say(src, "Only operators can use as=."); return 0; }
            String who = data.getString("as");
            p = s.getPlayerList().getPlayerByName(who);
            actor = p != null ? p.getUUID() : null;
            if (actor == null) try { actor = UUID.fromString(who); } catch (IllegalArgumentException x) { say(src, "That player is not online."); return 0; }
        }
        if (actor == null) { say(src, HELP); return 0; }
        CargoEngine g = engine(s);
        if (action.equals("status")) {
            for (String a : DeskServer.accounts(g, actor, false)) {
                CargoApi.Summary sum = CargoApi.summary(s, a);
                say(src, g.env.name(a) + " [account=" + a + "]: " + sum.vehicles() + " vehicles, " + sum.crew() + " crew, " + sum.jobs() + " trips; hired crews "
                        + net.indcomplex.economy.Money.fmt(sum.earnedThisHour()) + " of " + net.indcomplex.economy.Money.fmt(sum.capPerHour()) + " this hour.");
                for (String l : sum.lines()) say(src, "  " + l);
                for (String l : sum.attention()) say(src, "  ! " + l);
            }
            say(src, HELP);
            return 1;
        }
        String account = data.contains("account") && !action.equals("account") ? data.getString("account") : DeskServer.selected(actor);
        if (account.equals("me")) account = actor.toString();
        if (action.equals("offers")) {
            var v = g.data.vehicles.get(data.getInt("vehicle"));
            if (v == null || !v.account.equals(account)) { say(src, "Give vehicle=<number> of this account."); return 0; }
            for (DeskSnapshot.Offer o : DeskServer.offers(g, v, 15))
                say(src, o.id() + "  " + Places.name(o.from()) + " to " + Places.name(o.to()) + ": " + o.cargo() + ", pays " + net.indcomplex.economy.Money.fmt(o.pay())
                        + ", costs " + net.indcomplex.economy.Money.fmt(o.cost()) + ", " + Math.round(o.minutes()) + " min");
            return 1;
        }
        Result r = DeskServer.act(g, p, actor, account, action, data);
        say(src, "[Shipping] " + r.message());
        return r.ok() ? 1 : 0;
    }
}
