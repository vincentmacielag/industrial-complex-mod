/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cars;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.indcomplex.vehicles.ParkedCars;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Comparator;
import java.util.List;

/** /mycar ... : own-car commands for everybody. /indc car ... : the same plus test and admin commands, operator only like all of /indc. */
public final class CarCommands {
    private CarCommands() {}

    public static void register(RegisterCommandsEvent e) {
        var car = Commands.literal("car")
                .then(Commands.literal("lock").executes(c -> lock(c.getSource(), true)))
                .then(Commands.literal("unlock").executes(c -> lock(c.getSource(), false)))
                .then(Commands.literal("trust").then(Commands.argument("player", EntityArgument.player()).executes(c -> trust(c.getSource(), EntityArgument.getPlayer(c, "player")))))
                .then(Commands.literal("sell").executes(c -> sell(c.getSource())))
                .then(Commands.literal("info").executes(c -> info(c.getSource())))
                .then(Commands.literal("stats").requires(s -> s.hasPermission(2)).executes(c -> { c.getSource().sendSuccess(() -> Component.literal(ParkedCars.stats(c.getSource().getLevel())), false); return 1; }))
                .then(Commands.literal("clear").requires(s -> s.hasPermission(2)).executes(c -> { ParkedCars.clear(c.getSource().getLevel()); return 1; }))
                .then(Commands.literal("spawn").requires(s -> s.hasPermission(2))
                        .then(Commands.argument("kind", StringArgumentType.word())
                                .executes(c -> spawn(c.getSource(), StringArgumentType.getString(c, "kind"), -1))
                                .then(Commands.argument("color", IntegerArgumentType.integer(0, 7)).executes(c -> spawn(c.getSource(), StringArgumentType.getString(c, "kind"), IntegerArgumentType.getInteger(c, "color"))))))
                .then(Commands.literal("lot").requires(s -> s.hasPermission(2))
                        .then(Commands.argument("kind", StringArgumentType.word()).then(Commands.argument("count", IntegerArgumentType.integer(1, 120))
                                .executes(c -> lot(c.getSource(), StringArgumentType.getString(c, "kind"), IntegerArgumentType.getInteger(c, "count"))))))
                .then(Commands.literal("dealer").requires(s -> s.hasPermission(2)).executes(c -> dealer(c.getSource(), "", false))
                        .then(Commands.literal("tp").executes(c -> dealer(c.getSource(), "sunreach", true)))
                        .then(Commands.argument("nation", StringArgumentType.word()).executes(c -> dealer(c.getSource(), StringArgumentType.getString(c, "nation"), false))));
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(car));
        e.getDispatcher().register(Commands.literal("mycar")
                .then(Commands.literal("info").executes(c -> info(c.getSource())))
                .then(Commands.literal("lock").executes(c -> lock(c.getSource(), true)))
                .then(Commands.literal("unlock").executes(c -> lock(c.getSource(), false)))
                .then(Commands.literal("trust").then(Commands.argument("player", EntityArgument.player()).executes(c -> trust(c.getSource(), EntityArgument.getPlayer(c, "player")))))
                .then(Commands.literal("sell").executes(c -> sell(c.getSource()))));
    }

    /** Signs on dealers already standing still say "/indc car sell", which a normal player cannot run: answer with the new command. */
    @EventBusSubscriber(modid = IndComplex.MODID)
    static final class OldName {
        @SubscribeEvent
        static void typed(CommandEvent e) {
            if (!(e.getParseResults().getContext().getSource().getEntity() instanceof ServerPlayer p) || p.hasPermissions(2)) return;
            String s = e.getParseResults().getReader().getString();
            if (s.startsWith("/")) s = s.substring(1);
            if (!s.equals("indc car") && !s.startsWith("indc car ")) return;
            e.setCanceled(true);
            p.sendSystemMessage(Component.literal("For your own car type /mycar sell (also /mycar info, lock, unlock, trust <player>)."));
        }
    }

    private static CivilianCar nearest(CommandSourceStack s, double r, boolean ownOnly) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = s.getPlayerOrException();
        if (p.getVehicle() instanceof CivilianCar rc && (!ownOnly || rc.ownedBy(p))) return rc;   // sitting in someone else's car gives no rights over it
        List<CivilianCar> l = p.level().getEntitiesOfClass(CivilianCar.class, p.getBoundingBox().inflate(r), x -> !x.display() && (!ownOnly || x.ownedBy(p)));
        return l.stream().min(Comparator.comparingDouble(x -> x.distanceToSqr(p))).orElse(null);
    }

    private static int lock(CommandSourceStack s, boolean on) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CivilianCar c = nearest(s, 8, true);
        if (c == null) { s.sendFailure(Component.literal("No car of yours within 8 blocks.")); return 0; }
        c.setLocked(on);
        s.sendSuccess(() -> Component.literal("Your " + c.kind.label + " is " + (on ? "locked." : "unlocked.")), false);
        return 1;
    }
    private static int trust(CommandSourceStack s, ServerPlayer other) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CivilianCar c = nearest(s, 8, true);
        if (c == null) { s.sendFailure(Component.literal("No car of yours within 8 blocks.")); return 0; }
        c.trusted.add(other.getUUID());
        s.sendSuccess(() -> Component.literal(other.getName().getString() + " has a key to your " + c.kind.label + "."), false);
        return 1;
    }
    private static int info(CommandSourceStack s) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CivilianCar c = nearest(s, 8, false);
        if (c == null) { s.sendFailure(Component.literal("No car within 8 blocks.")); return 0; }
        String t = c.kind.label + ", " + CarKind.paintName(c.colorIndex()) + ", hull " + (int) c.health() + "/" + (int) c.maxHealth() + ", fuel " + (int) c.fuel() + " L, "
                + (c.locked() ? "locked" : "unlocked") + (c.ownerId == null ? ", no owner" : ", owned") + (c.hot ? ", STOLEN" : "") + (c.parked() ? ", parked" : "");
        s.sendSuccess(() -> Component.literal(t), false);
        return 1;
    }
    private static int sell(CommandSourceStack s) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = s.getPlayerOrException();
        if (p.getVehicle() instanceof CivilianCar rc && !rc.ownedBy(p)) { s.sendFailure(Component.literal("You are sitting in a car that isn't yours. Get out to sell your own with /mycar sell.")); return 0; }
        if (nearest(s, 8, true) == null) { s.sendFailure(Component.literal("No car of yours within 8 blocks.")); return 0; }
        return CarDealer.sell(p) ? 1 : 0;
    }
    private static int spawn(CommandSourceStack s, String kind, int color) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        CarKind k = CarKind.byId(kind);
        if (k == null) { s.sendFailure(Component.literal("Kinds: sedan hatchback pickup van box_truck sports police")); return 0; }
        ServerPlayer p = s.getPlayerOrException();
        ServerLevel lv = p.serverLevel();
        CivilianCar c = Cars.TYPES.get(k).get().create(lv);
        double yr = Math.toRadians(p.getYRot());
        c.moveTo(p.getX() - Math.sin(yr) * 4, p.getY(), p.getZ() + Math.cos(yr) * 4, p.getYRot() + 90, 0);
        c.setColorIndex(color >= 0 ? color : lv.random.nextInt(8));
        c.setOwner(p);
        lv.addFreshEntity(c);
        return 1;
    }
    private static int lot(CommandSourceStack s, String kind, int count) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = s.getPlayerOrException();
        ServerLevel lv = p.serverLevel();
        double yr = Math.toRadians(p.getYRot());
        double fx = -Math.sin(yr), fz = Math.cos(yr), rx = Math.cos(yr), rz = Math.sin(yr);
        int perRow = 10;
        for (int i = 0; i < count; i++) {
            int row = i / perRow, col = i % perRow;
            double lat = (col - perRow / 2.0 + 0.5) * 3.4, fwd = 8 + row * 7.5;
            double x = p.getX() + fx * fwd + rx * lat, z = p.getZ() + fz * fwd + rz * lat;
            ParkedCars.spot(lv, x, p.getY(), z, p.getYRot() + 90 * ((row % 2) * 0), kind);
        }
        s.sendSuccess(() -> Component.literal(count + " spots added. " + ParkedCars.stats(lv)), false);
        return 1;
    }
    private static int dealer(CommandSourceStack s, String nation, boolean tp) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = s.getPlayerOrException();
        if (tp) {   // dev: stand 16 blocks in front of the nearest built dealer (looking at it); none yet = build one ahead as below
            Object[] d = CarDealer.nearestDealer(p.serverLevel(), p.blockPosition());
            if (d != null) {
                net.minecraft.core.BlockPos bp = (net.minecraft.core.BlockPos) d[0]; net.minecraft.core.Direction f = (net.minecraft.core.Direction) d[1];
                double x = bp.getX() + 0.5 + f.getStepX() * 16, z = bp.getZ() + 0.5 + f.getStepZ() * 16;
                int y = p.serverLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) x, (int) z);
                p.teleportTo(p.serverLevel(), x, y, z, f.getOpposite().toYRot(), 3f);
                s.sendSuccess(() -> Component.literal("Dealer delivery spot " + bp.toShortString() + " facing " + f), false);
                return 1;
            }
            s.sendFailure(Component.literal("No dealer built yet")); return 0;
        }
        Hooks.SiteBuilder b = Hooks.siteBuilders.get("car_dealer");
        if (b == null) return 0;
        double yr = Math.toRadians(p.getYRot());
        net.minecraft.core.BlockPos at = net.minecraft.core.BlockPos.containing(p.getX() - Math.sin(yr) * 24, p.getY(), p.getZ() + Math.cos(yr) * 24);
        b.build(p.serverLevel(), at, net.minecraft.world.level.block.Rotation.NONE, nation, "Tamarack Motors");
        s.sendSuccess(() -> Component.literal("Dealer lot queued at " + at.toShortString()), false);
        return 1;
    }
}
