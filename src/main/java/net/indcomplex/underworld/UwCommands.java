/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.underworld;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.List;

/** /indc crime ... (op): factions, sites, standing, build, discover, restock, give. */
final class UwCommands {
    private UwCommands() {}
    private static void say(CommandSourceStack s, String t) { s.sendSuccess(() -> Component.literal(t), false); }

    static void register(RegisterCommandsEvent e) {
        java.util.function.Supplier<com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String>> facArg = () -> Commands.argument("faction", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(Fac.ids(), b));
        var crime = Commands.literal("crime").requires(s -> s.hasPermission(2))
            .then(Commands.literal("factions").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                for (Fac f : Fac.ALL.values()) { int st = Underworld.standing(p, f.id()); say(c.getSource(), f.name() + " [" + f.id() + "] standing " + st + " " + Fac.tier(st) + ", heat " + Underworld.heat(p, f.id()) + ", rivals " + String.join("/", f.rivals())); }
                return 1; }))
            .then(Commands.literal("sites").executes(c -> {
                UwData d = UwData.get(c.getSource().getServer()); ServerPlayer p = c.getSource().getPlayer();
                for (UwData.Site s : d.sites) { BlockPos q = s.pos(); int lt = 0; for (UwData.Crate k : s.crates) if (k.looted) lt++;
                    say(c.getSource(), "#" + s.id + " " + s.name + " (" + s.kind + ", t" + s.tier + ") " + q.getX() + " " + q.getY() + " " + q.getZ() + " crates " + (s.crates.size() - lt) + "/" + s.crates.size() + (p != null && d.known(p.getUUID()).contains(s.id) ? " [found]" : "")); }
                say(c.getSource(), d.sites.size() + " sites"); return d.sites.size(); }))
            .then(Commands.literal("standing").then(facArg.get().then(Commands.argument("value", IntegerArgumentType.integer(-100, 100)).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException(); String f = StringArgumentType.getString(c, "faction");
                if (Fac.get(f) == null) { c.getSource().sendFailure(Component.literal("unknown faction")); return 0; }
                UwData d = UwData.get(c.getSource().getServer());
                int want = IntegerArgumentType.getInteger(c, "value"), cur = Underworld.standing(p, f);
                d.setStored(p.getUUID(), f, d.stored(p.getUUID(), f) + (want - cur));
                say(c.getSource(), f + " standing now " + Underworld.standing(p, f)); Underworld.sync(p, false); return 1; }))))
            .then(Commands.literal("heat").then(facArg.get().then(Commands.argument("value", IntegerArgumentType.integer(0, 100)).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException(); String f = StringArgumentType.getString(c, "faction");
                UwData.get(c.getSource().getServer()).setHeat(p.getUUID(), f, IntegerArgumentType.getInteger(c, "value")); say(c.getSource(), "heat set"); return 1; }))))
            .then(Commands.literal("build").then(facArg.get().then(Commands.argument("tier", IntegerArgumentType.integer(1, 3)).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException(); Fac f = Fac.get(StringArgumentType.getString(c, "faction"));
                if (f == null) { c.getSource().sendFailure(Component.literal("unknown faction")); return 0; }
                int tier = IntegerArgumentType.getInteger(c, "tier"); ServerLevel lv = p.serverLevel();
                BlockPos at = p.blockPosition().relative(p.getDirection(), 12 + Sites.dims(f, tier)[1] / 2);
                int g = net.indcomplex.townlife.Builder.ground(lv, at.getX(), at.getZ()); if (g == Integer.MIN_VALUE) g = p.getBlockY() - 1;
                UwData.Site s = Sites.build(lv, f, tier, new BlockPos(at.getX(), g, at.getZ()), tier == 1);
                say(c.getSource(), "building " + s.name + " #" + s.id + " ahead of you at " + at.getX() + " " + at.getZ()); return 1; }))))
            .then(Commands.literal("discover").then(Commands.literal("all").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException(); UwData d = UwData.get(c.getSource().getServer());
                for (UwData.Site s : new ArrayList<>(d.sites)) d.known(p.getUUID()).add(s.id);
                d.setDirty(); Underworld.sync(p, false); say(c.getSource(), "discovered " + d.sites.size() + " sites"); return d.sites.size(); })))
            .then(Commands.literal("goto").then(Commands.argument("what", StringArgumentType.word()).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException(); ServerLevel lv = p.serverLevel(); UwData d = UwData.get(c.getSource().getServer());
                UwData.Site best = null; double bd = 1e18; for (UwData.Site s : d.sites) { double dd = s.pos().distSqr(p.blockPosition()); if (dd < bd) { bd = dd; best = s; } }
                if (best == null) { c.getSource().sendFailure(Component.literal("no sites")); return 0; }
                String what = StringArgumentType.getString(c, "what"); BlockPos target = null;
                if (what.equals("fence")) {
                    BlockPos ctr = best.pos(); int r = best.radius + 6;
                    for (BlockPos q : BlockPos.betweenClosed(ctr.offset(-r, -8, -r), ctr.offset(r, 14, r))) if (lv.getBlockState(q).getBlock() instanceof net.indcomplex.security.FenceDeskBlock) { target = q.immutable(); break; }
                } else { boolean cash = what.equals("cash"); for (UwData.Crate k : best.crates) if (k.cash == cash && !k.looted) { target = BlockPos.of(k.pos); break; } }
                if (target == null) { c.getSource().sendFailure(Component.literal("none of " + what + " at " + best.name)); return 0; }
                for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                    BlockPos f = target.relative(dir);
                    if (lv.getBlockState(f).isAir() && lv.getBlockState(f.above()).isAir() && !lv.getBlockState(f.below()).isAir()) {
                        float yaw = dir.getOpposite().toYRot();
                        p.teleportTo(lv, f.getX() + 0.5, f.getY(), f.getZ() + 0.5, yaw, 35f);
                        say(c.getSource(), "at " + what + " " + target.getX() + " " + target.getY() + " " + target.getZ() + " of " + best.name + " #" + best.id); return 1;
                    }
                }
                c.getSource().sendFailure(Component.literal("no standing spot next to " + what + " at " + target.toShortString())); return 0; })))
            .then(Commands.literal("forget").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException(); UwData d = UwData.get(c.getSource().getServer()); d.known(p.getUUID()).clear(); d.setDirty(); Underworld.sync(p, false); return 1; }))
            .then(Commands.literal("restock").executes(c -> {
                ServerLevel lv = c.getSource().getServer().overworld(); UwData d = UwData.get(lv.getServer()); int n = 0;
                for (UwData.Site s : d.sites) { Underworld.restock(lv, s); n++; }
                say(c.getSource(), "restocked " + n + " sites"); return n; }))
            .then(Commands.literal("give").then(Commands.argument("type", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(new ArrayList<>(Hot.VALUE.keySet()), b))
                .then(Commands.argument("count", IntegerArgumentType.integer(1, 64)).executes(c -> give(c.getSource(), StringArgumentType.getString(c, "type"), IntegerArgumentType.getInteger(c, "count"), ""))
                    .then(facArg.get().executes(c -> give(c.getSource(), StringArgumentType.getString(c, "type"), IntegerArgumentType.getInteger(c, "count"), StringArgumentType.getString(c, "faction")))))));
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(crime));
    }

    private static int give(CommandSourceStack src, String type, int n, String from) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        if (!Hot.ITEMS.containsKey(type)) { src.sendFailure(Component.literal("types: " + String.join(", ", Hot.VALUE.keySet()))); return 0; }
        ServerPlayer p = src.getPlayerOrException();
        ItemStack s = Hot.make(type, n, from);
        ItemStack old = p.getMainHandItem().copy(); p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, s);   // in hand, so a fence desk sells at once
        if (!old.isEmpty() && !p.getInventory().add(old)) p.drop(old, false);
        say(src, "gave " + n + " hot " + type + (from.isEmpty() ? "" : " stolen from " + from)); return 1;
    }
}
