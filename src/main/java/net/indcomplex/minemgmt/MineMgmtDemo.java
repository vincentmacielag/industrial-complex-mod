/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.minemgmt;

import net.indcomplex.IndComplex;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.economy.EconData;
import net.indcomplex.mining.MineBridge;
import net.indcomplex.mining.MineSites;
import net.indcomplex.mining.MineShow;
import net.indcomplex.mining.Mining;
import net.indcomplex.mining.OreApi;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

final class MineMgmtDemo {
    private MineMgmtDemo() {}

    private static MineSites.Site site() {
        for (MineSites.Site s : MineSites.all()) if (s.quarry()) return s;
        return MineSites.all().get(0);
    }

    static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("minemgmtdemo").requires(s -> s.hasPermission(2))
                .then(Commands.literal("go").executes(c -> { go(c.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("claim").executes(c -> { claim(c.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("view").executes(c -> { view(c.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("walkers").executes(c -> { walkers(c.getSource().getPlayerOrException()); return 1; })));
    }

    private static void go(ServerPlayer p) {
        var a = site().pads().get(0);
        p.teleportTo(p.server.overworld(), (a.x0() + a.x1()) / 2 + 0.5, a.y() + 8, (a.z0() + a.z1()) / 2 + 0.5, 0, 45);
    }

    private static void claim(ServerPlayer p) {
        var ow = p.server.overworld();
        MineSites.Site s = site();
        var a = s.pads().get(0);
        Claim c = MineBridge.claim(p.server, a.id());
        if (c == null) { IndComplex.LOG.warn("minemgmtdemo: no claim {} yet", a.id()); return; }
        c.owner = p.getUUID(); c.ownerName = p.getGameProfile().getName(); c.biz = ""; c.business = "";
        PropertyData.get(ow).setDirty();
        EconData.get(p.server).add(p.getUUID(), 250_000, "demo", 0);
        String acc = p.getUUID().toString();
        OreApi.buyAccess(p.server, acc, p.getUUID(), s.id);
        MineBridge.record(p.server, c);
        var plot = net.indcomplex.mining.OreData.get(p.server).plots.get(a.id());   // a full crew with jackhammer and packs
        plot.miners.clear();
        for (int i = 0; i < 6; i++) plot.miners.add(java.util.UUID.randomUUID());
        plot.robots = 8;
        plot.rack.set(0, new ItemStack(Supply.tool()));
        plot.rack.set(9, new ItemStack(Supply.battery(), 16));
        net.indcomplex.mining.OreData.get(p.server).setDirty();
        var last = MineBook.get(p.server).cfg(a.id(), acc).last;
        last.put("minecraft:raw_iron", 57);
        last.put("minecraft:raw_copper", 33);
        var store = CargoData.get(p.server).store(acc, OreApi.key(s.id));
        store.clear();
        for (int i = 0; i < 5; i++) store.add(new ItemStack(Items.COBBLESTONE, 64));
        store.add(new ItemStack(Items.RAW_IRON, 57));
        store.add(new ItemStack(Items.RAW_COPPER, 33));
        CargoData.get(p.server).setDirty();
        p.getInventory().add(new ItemStack(Mining.ROBOT.get(), 4));
        int lx = a.x0() + 200, lz = a.z0();
        Claim land = new Claim(Claim.Kind.EXT, 990100);
        land.key = "minemgmt_demo"; land.lotKind = "factory"; land.owner = p.getUUID(); land.ownerName = c.ownerName;
        land.x0 = lx; land.z0 = lz; land.x1 = lx + 8; land.z1 = lz + 8; land.y0 = 60; land.y1 = 200;
        PropertyData.get(ow).exts.add(land);
        ow.getChunk(lx >> 4, lz >> 4);
        ow.setBlock(new BlockPos(lx + 2, 150, lz + 2), Blocks.CHEST.defaultBlockState(), 3);
        BlockPos desk = null;
        for (BlockPos q : BlockPos.betweenClosed(a.x0(), a.y() - 3, a.z0(), a.x1(), a.y() + 6, a.z1()))
            if (ow.getBlockState(q).is(Mining.DESK.get())) { desk = q.immutable(); break; }
        if (desk == null) { IndComplex.LOG.warn("minemgmtdemo: no desk on the pad"); return; }
        var front = desk.relative(ow.getBlockState(desk).getValue(net.indcomplex.mining.MineDeskBlock.FACING), 2);
        double x = front.getX() + 0.5, z = front.getZ() + 0.5, dx = desk.getX() + 0.5 - x, dz = desk.getZ() + 0.5 - z;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz)), pitch = (float) Math.toDegrees(Math.atan2(desk.getY() + 0.5 - (front.getY() + 1.62), Math.hypot(dx, dz))) * -1;
        p.teleportTo(ow, x, front.getY(), z, yaw, pitch);
        IndComplex.LOG.info("minemgmtdemo: desk at {}", desk);
    }

    /** Above a corner of the plot, looking down at the face. */
    private static void view(ServerPlayer p) {
        var a = site().pads().get(0);
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        p.teleportTo(p.server.overworld(), a.x0() - 2.5, a.y() + 11, a.z0() - 2.5, -45, 36);
    }

    private static void walkers(ServerPlayer p) {
        for (IndustrialNpc n : p.serverLevel().getEntitiesOfClass(IndustrialNpc.class, p.getBoundingBox().inflate(64), x -> x.role().equals(MineShow.MINER) || x.role().equals(MineShow.ROBOT)))
            IndComplex.LOG.info("minemgmtdemo: walker {} at {} {} {} holding {} [{}]", n.npcName(), n.getBlockX(), n.getBlockY(), n.getBlockZ(), n.getMainHandItem().getItem(), n.company().replaceAll(".*\\|", ""));
    }
}
