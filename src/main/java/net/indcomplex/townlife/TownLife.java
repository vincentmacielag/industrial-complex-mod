/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.townlife;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.core.Hooks;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Town life: infill districts around settlements, residents with dialogue, and the Black Ledger criminal network. */
public final class TownLife {
    private TownLife() {}
    static long tick = 0;
    record Delayed(long at, Runnable r, net.minecraft.nbt.CompoundTag keep) {}
    static final List<Delayed> delayed = new ArrayList<>();
    static final ArrayDeque<District> districts = new ArrayDeque<>();
    static boolean spawnQueued = false;

    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(TownLife::onTick);
        NeoForge.EVENT_BUS.addListener(TownLife::onCommands);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { Builder.queue.clear(); districts.clear(); delayed.clear(); District.TOUR.clear(); tick = 0; spawnQueued = false; });
        Hooks.settlementBuilt.add((lv, center, nation, kind, radius) -> {
            if (lv.dimension() != Level.OVERWORLD) return;
            String k = kind.equals("port") ? "town" : kind;
            net.minecraft.nbt.CompoundTag keep = Unfinished.site("asked", center, nation);
            keep.putString("kind", k); keep.putInt("radius", radius);
            delayed.add(new Delayed(tick + 40, () -> startDistrict(lv, center, nation, k, radius, 0), keep));
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> Unfinished.restore(e.getServer()));
        Residents.init(modBus);
        Ledger.init(modBus);
    }

    public static void startDistrict(ServerLevel lv, BlockPos center, String nation, String kind, int radius, long seed) {
        TownData d = TownData.get(lv);
        String key = "district_" + kind + "_" + (center.getX() >> 4) + "_" + (center.getZ() >> 4);
        if (seed == 0) { if (d.flag(key)) return; d.setFlag(key); }
        String name = nation == null ? "Town" : Character.toUpperCase(nation.charAt(0)) + nation.substring(1).replace('_', ' ');
        District dist = new District(lv, center, nation, kind, seed != 0 ? seed : center.asLong() ^ 0x5DEECE66DL, radius, name);
        dist.radius = radius;
        dist.onFinish = (di, kd) -> Residents.onDistrictBuilt(lv, di.center, di.nation, di.kind);
        districts.add(dist);
    }

    static void snapshot(net.minecraft.nbt.ListTag plans, net.minecraft.nbt.ListTag sites) {
        for (District d : districts) if (!d.finished && d.lv.dimension() == Level.OVERWORLD) plans.add(d.state());
        for (Delayed d : delayed) if (d.keep() != null) (d.keep().getString("t").equals("asked") ? plans : sites).add(d.keep());
    }
    static void resumePlan(ServerLevel lv, net.minecraft.nbt.CompoundTag t) {
        BlockPos c = BlockPos.of(t.getLong("c"));
        String nation = Unfinished.nation(t), kind = t.getString("kind");
        int radius = t.getInt("radius");
        if (t.getString("t").equals("asked")) { startDistrict(lv, c, nation, kind, radius, 0); return; }
        District dist = new District(lv, c, nation, kind, t.getLong("seed"), radius, t.getString("town"));
        dist.radius = radius;
        dist.load(t);
        dist.onFinish = (di, kd) -> Residents.onDistrictBuilt(lv, di.center, di.nation, di.kind);
        districts.add(dist);
    }

    static void onTick(ServerTickEvent.Post e) {
        tick++;
        MinecraftServer s = e.getServer();
        Builder.tick();
        if (!delayed.isEmpty()) {
            for (int i = 0; i < delayed.size(); i++) if (delayed.get(i).at <= tick) { Delayed dl = delayed.remove(i--); try { dl.r.run(); } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("townlife delayed task failed", ex); } break; }
        }
        District cur = districts.peek();
        if (cur != null && Builder.pending() < 3) {
            try { if (!cur.step()) districts.poll(); } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("townlife district step failed", ex); districts.poll(); }
        }
        if (tick == 600 && !spawnQueued) {
            spawnQueued = true;
            ServerLevel ow = s.overworld();
            TownData d = TownData.get(ow);
            if (!d.flag("spawn_district") && ow.getSharedSpawnPos() != null) {
                d.setFlag("spawn_district");
                BlockPos c = Hooks.townCenter.get(ow);
                startDistrict(ow, c, null, "spawn", 56, 1L);
                Ledger.queueFront(ow, c, null, "spawn");
            }
        }
        Residents.tick(s, tick);
        Ledger.tick(s, tick);
    }

    static int tour(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c, int dyaw, int pitch) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        int i = IntegerArgumentType.getInteger(c, "i");
        if (i >= District.TOUR.size()) { c.getSource().sendFailure(Component.literal("no building " + i + " (have " + District.TOUR.size() + ")")); return 0; }
        var t = District.TOUR.get(i); var pl = t.plot();
        BlockPos w = pl.wp(IntegerArgumentType.getInteger(c, "lx"), IntegerArgumentType.getInteger(c, "ly"), IntegerArgumentType.getInteger(c, "lz"));
        net.minecraft.core.Direction in = pl.wd(net.minecraft.core.Direction.SOUTH);
        float yaw = in.toYRot() + dyaw;
        c.getSource().getPlayerOrException().teleportTo(c.getSource().getLevel(), w.getX() + 0.5, w.getY(), w.getZ() + 0.5, yaw, (float) pitch);
        c.getSource().sendSuccess(() -> Component.literal("Tour #" + i + " " + t.type()), false);
        return 1;
    }


    static int gotoRole(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c, String role, double dist) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        net.minecraft.server.level.ServerPlayer p = c.getSource().getPlayerOrException();
        net.minecraft.world.entity.Mob best = null; double bd = 1e18;
        for (net.minecraft.world.entity.Mob m : p.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, p.getBoundingBox().inflate(600, 400, 600))) {
            String r = m instanceof TownNpc t ? t.role() : m instanceof net.indcomplex.world.IndustrialNpc n ? n.role() : null;
            if (r == null || !r.equalsIgnoreCase(role)) continue;
            double d = m.distanceToSqr(p); if (d < bd) { bd = d; best = m; }
        }
        if (best == null) { c.getSource().sendFailure(Component.literal("no NPC with role " + role)); return 0; }
        net.minecraft.world.phys.Vec3 dir = p.position().subtract(best.position()).multiply(1, 0, 1);
        dir = dir.lengthSqr() < 1e-4 ? new net.minecraft.world.phys.Vec3(0, 0, 1) : dir.normalize();
        double x = best.getX() + dir.x * dist, z = best.getZ() + dir.z * dist, y = best.getY();
        float yaw = (float) Math.toDegrees(Math.atan2(-(best.getX() - x), best.getZ() - z));
        p.teleportTo(p.serverLevel(), x, y, z, yaw, 8f);
        final var fb = best;
        c.getSource().sendSuccess(() -> Component.literal("goto " + role + " -> " + fb.getName().getString() + " at " + fb.blockPosition().toShortString()), false);
        return 1;
    }
    static int gotoLoc(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c, String kind, int n) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        net.minecraft.server.level.ServerPlayer p = c.getSource().getPlayerOrException();
        NetworkData nd = NetworkData.get(p.server);
        int i = 0; boolean on = kind.startsWith("on"); if (on) kind = kind.substring(2);
        for (NetworkData.Loc l : nd.locs) if (l.kind().equals(kind) && i++ == n) {
            if (on) p.teleportTo(p.serverLevel(), l.pad().getX() + 0.5, l.pad().getY() + 1, l.pad().getZ() + 0.5, 0f, 10f);
            else p.teleportTo(p.serverLevel(), l.pad().getX() + 0.5, l.pad().getY() + 1, l.pad().getZ() + 3.5, 0f, 10f);
            c.getSource().sendSuccess(() -> Component.literal("goto " + l.kind() + " '" + l.name() + "' pad " + l.pad().toShortString()), false);
            return 1;
        }
        c.getSource().sendFailure(Component.literal("no " + kind + " #" + n + " (locs: " + nd.locs.size() + ")")); return 0;
    }
    static int locList(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c) {
        NetworkData nd = NetworkData.get(c.getSource().getServer());
        for (NetworkData.Loc l : nd.locs) c.getSource().sendSuccess(() -> Component.literal("LOC #" + l.id() + " " + l.kind() + " '" + l.name() + "' nation=" + l.nation() + " pad=" + l.pad().toShortString()), false);
        return nd.locs.size();
    }

    static int districtCmd(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c, long seed) {
        String k = StringArgumentType.getString(c, "kind");
        BlockPos p = new BlockPos(IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "y"), IntegerArgumentType.getInteger(c, "z"));
        startDistrict(c.getSource().getLevel(), p, null, k, k.equals("capital") ? 70 : 36, seed);
        c.getSource().sendSuccess(() -> Component.literal("Building a " + k + " district around " + p.toShortString()), false);
        return 1;
    }

    static void onCommands(RegisterCommandsEvent e) {
        var root = Commands.literal("indctown").requires(c -> c.hasPermission(2));
        root.then(Commands.literal("district").then(Commands.argument("kind", StringArgumentType.word())
                .then(Commands.argument("x", IntegerArgumentType.integer()).then(Commands.argument("y", IntegerArgumentType.integer()).then(Commands.argument("z", IntegerArgumentType.integer())
                        .executes(c -> districtCmd(c, System.nanoTime() | 1))
                        .then(Commands.argument("seed", IntegerArgumentType.integer(1)).executes(c -> districtCmd(c, IntegerArgumentType.getInteger(c, "seed")))))))));
        root.then(Commands.literal("tour").then(Commands.argument("i", IntegerArgumentType.integer(0)).then(Commands.argument("lx", IntegerArgumentType.integer()).then(Commands.argument("ly", IntegerArgumentType.integer()).then(Commands.argument("lz", IntegerArgumentType.integer())
                .executes(c -> tour(c, 0, 0))
                .then(Commands.argument("dyaw", IntegerArgumentType.integer()).executes(c -> tour(c, IntegerArgumentType.getInteger(c, "dyaw"), 0))
                        .then(Commands.argument("pitch", IntegerArgumentType.integer()).executes(c -> tour(c, IntegerArgumentType.getInteger(c, "dyaw"), IntegerArgumentType.getInteger(c, "pitch"))))))))));
        root.then(Commands.literal("goto").then(Commands.argument("role", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> gotoRole(c, com.mojang.brigadier.arguments.StringArgumentType.getString(c, "role"), 2.2))));
        root.then(Commands.literal("gotoloc").then(Commands.argument("kind", com.mojang.brigadier.arguments.StringArgumentType.word()).then(Commands.argument("n", IntegerArgumentType.integer(0)).executes(c -> gotoLoc(c, com.mojang.brigadier.arguments.StringArgumentType.getString(c, "kind"), IntegerArgumentType.getInteger(c, "n"))))));
        root.then(Commands.literal("loclist").executes(TownLife::locList));
        root.then(Commands.literal("tourlist").executes(c -> {
            for (int i = 0; i < District.TOUR.size(); i++) { var t = District.TOUR.get(i); int k = i; c.getSource().sendSuccess(() -> Component.literal("#" + k + " " + t.type() + " " + t.w() + "x" + t.d() + " at " + t.plot().ox + "," + t.plot().oz), false); }
            return 1;
        }));
        root.then(Commands.literal("front").then(Commands.argument("x", IntegerArgumentType.integer()).then(Commands.argument("y", IntegerArgumentType.integer()).then(Commands.argument("z", IntegerArgumentType.integer())
                .executes(c -> {
                    BlockPos p = new BlockPos(IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "y"), IntegerArgumentType.getInteger(c, "z"));
                    Ledger.buildFront(c.getSource().getLevel(), p, null, "dev", false);
                    c.getSource().sendSuccess(() -> Component.literal("Front building queued at " + p.toShortString()), false);
                    return 1;
                })))));
        root.then(Commands.literal("hideout").then(Commands.argument("x", IntegerArgumentType.integer()).then(Commands.argument("y", IntegerArgumentType.integer()).then(Commands.argument("z", IntegerArgumentType.integer())
                .executes(c -> {
                    BlockPos p = new BlockPos(IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "y"), IntegerArgumentType.getInteger(c, "z"));
                    Ledger.buildHideout(c.getSource().getLevel(), p, null);
                    c.getSource().sendSuccess(() -> Component.literal("Hideout queued at " + p.toShortString()), false);
                    return 1;
                })))));
        root.then(Commands.literal("rep").then(Commands.argument("n", IntegerArgumentType.integer(0, 100)).executes(c -> {
            var pl = c.getSource().getPlayerOrException();
            NetworkData.get(c.getSource().getServer()).setRep(pl.getUUID(), IntegerArgumentType.getInteger(c, "n"));
            c.getSource().sendSuccess(() -> Component.literal("Ledger rep set"), false);
            return 1;
        })));
        root.then(Commands.literal("know").executes(c -> {
            var pl = c.getSource().getPlayerOrException(); var nd = NetworkData.get(c.getSource().getServer());
            for (NetworkData.Loc l : nd.locs) nd.learn(pl.getUUID(), l.id());
            c.getSource().sendSuccess(() -> Component.literal("Learned " + nd.locs.size() + " ledger locations"), false);
            return 1;
        }));
        e.getDispatcher().register(root);
    }
}
