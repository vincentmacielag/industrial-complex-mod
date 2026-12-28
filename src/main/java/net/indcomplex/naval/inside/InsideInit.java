/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval.inside;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.NavyApi;
import net.indcomplex.naval.WarShip;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredItem;

public final class InsideInit {
    private InsideInit() {}
    /** Used at the treatment table aboard: 8 points at once. */
    public static final DeferredItem<Item> FIRST_AID_KIT = Reg.item("first_aid_kit", Reg.Tab.DEFENSE);

    public static void init(IEventBus modBus) {
        modBus.addListener(InsideNet::register);
        NeoForge.EVENT_BUS.addListener(InsidePeople::tick);
        NeoForge.EVENT_BUS.addListener(InsidePeople::joined);
        NeoForge.EVENT_BUS.addListener(InsidePeople::left);
        NeoForge.EVENT_BUS.addListener(InsidePeople::reborn);
        NeoForge.EVENT_BUS.addListener(InsideInit::commands);
        Shops.price("indcomplex:first_aid_kit", 40, Shops.GEAR);
        NavyApi.Rooms before = NavyApi.rooms;
        NavyApi.rooms = new NavyApi.Rooms() {
            @Override public InteractionResult shipUse(WarShip s, Player p, InteractionHand h) { return before.shipUse(s, p, h); }
            @Override public void onSink(WarShip s) { before.onSink(s); if (s instanceof FleetShip f) InsidePeople.sinking(f); }
        };
        Checks.add("inside_walk", InsideCheck::walk);
        Checks.add("inside_use", InsideCheck::use);
        Checks.add("inside_people", InsideCheck::people);
        Checks.add("all_interiors", InsideCheck::allInteriors);
        Checks.add("fleet_audit_e2e", FleetAuditCheck::run);
    }

    /** /indc ship room &lt;id&gt; [across] [along] [yaw] [pitch], /indc ship inside &lt;doors open 0|1&gt; &lt;crew bits&gt;: for looking at the rooms. */
    private static void commands(net.neoforged.neoforge.event.RegisterCommandsEvent e) {
        var f = com.mojang.brigadier.arguments.FloatArgumentType.floatArg();
        e.getDispatcher().register(net.minecraft.commands.Commands.literal("indc").requires(c -> c.hasPermission(2)).then(net.minecraft.commands.Commands.literal("ship")
            .then(net.minecraft.commands.Commands.literal("room").then(net.minecraft.commands.Commands.argument("id", com.mojang.brigadier.arguments.StringArgumentType.word())
                .then(net.minecraft.commands.Commands.argument("across", f).then(net.minecraft.commands.Commands.argument("along", f).then(net.minecraft.commands.Commands.argument("yaw", f).then(net.minecraft.commands.Commands.argument("pitch", f).executes(c -> {
                    var p = c.getSource().getPlayerOrException();
                    FleetShip s = near(p);
                    InsidePlan plan = s == null ? null : s.inside.plan();
                    int i = plan == null ? -1 : plan.room(com.mojang.brigadier.arguments.StringArgumentType.getString(c, "id"));
                    if (i < 0) { c.getSource().sendFailure(net.minecraft.network.chat.Component.literal(plan == null ? "No big ship with rooms here." : "Rooms: " + String.join(", ", plan.rooms.stream().map(r -> r.id).toList()))); return 0; }
                    InsidePlan.Room r = plan.rooms.get(i);
                    float[] b = r.box;
                    double u = arg(c, "across"), v = arg(c, "along"), y = r.platforms.isEmpty() ? b[1] : r.platforms.get(0)[4];
                    double[] at = s.inside.solids().clearest(r, b[0] + (b[3] - b[0]) * u, y + 0.02, b[2] + (b[5] - b[2]) * v);
                    var w = net.indcomplex.naval.DeckPhysics.world(s, at[0], at[1], at[2]);
                    p.stopRiding();
                    p.teleportTo(p.serverLevel(), w.x, w.y, w.z, s.getYRot() + arg(c, "yaw"), arg(c, "pitch"));
                    p.setNoGravity(true);
                    return 1;
                })))))))
            .then(net.minecraft.commands.Commands.literal("inside").then(net.minecraft.commands.Commands.argument("open", f).then(net.minecraft.commands.Commands.argument("crew", f).executes(c -> {
                FleetShip s = near(c.getSource().getPlayerOrException());
                if (s == null || s.inside.plan() == null) return 0;
                s.inside.held = arg(c, "open") > 0;
                for (InsidePlan.Door d : s.inside.plan().closing) s.inside.set(d, s.inside.held);
                net.indcomplex.naval.InsideHook.hireForTest(s, (int) arg(c, "crew"));
                return 1;
            }))))));
    }
    private static float arg(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c, String n) { return com.mojang.brigadier.arguments.FloatArgumentType.getFloat(c, n); }
    private static FleetShip near(net.minecraft.server.level.ServerPlayer p) {
        FleetShip best = null;
        for (FleetShip s : p.serverLevel().getEntitiesOfClass(FleetShip.class, p.getBoundingBox().inflate(150))) if (best == null || s.distanceToSqr(p) < best.distanceToSqr(p)) best = s;
        return best;
    }
}
