/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.automation;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.indcomplex.dev.DevCommands;
import net.indcomplex.machine.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;

/** Dev/test commands: /indauto demo X Y Z builds a working automation line; /indauto drone sends a delivery to your nearest pad. */
public final class AutoDemo {
    private AutoDemo() {}

    public static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indauto").requires(s -> s.hasPermission(2))
                .then(Commands.literal("demo").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(c -> demo(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos")))))
                .then(Commands.literal("drone").executes(c -> drone(c.getSource())))
                .then(Commands.literal("report").executes(c -> report(c.getSource()))));
    }

    private static void chest(ServerLevel l, BlockPos p, ItemStack... fill) {
        l.setBlock(p, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH), 3);
        if (l.getBlockEntity(p) instanceof Container c) for (int i = 0; i < fill.length; i++) c.setItem(i, fill[i]);
    }

    private static BlockPos last = BlockPos.ZERO;
    private static int demo(CommandSourceStack src, BlockPos o) {
        last = o;
        ServerLevel l = src.getLevel();
        ServerPlayer player = src.getPlayer();
        BlockState air = Blocks.AIR.defaultBlockState();
        for (BlockPos p : BlockPos.betweenClosed(o.offset(-2, 0, -4), o.offset(24, 6, 18))) l.setBlock(p, air, 2);
        l.getEntitiesOfClass(AutomatonEntity.class, new net.minecraft.world.phys.AABB(o).inflate(40)).forEach(e -> e.discard());
        l.getEntitiesOfClass(CargoDroneEntity.class, new net.minecraft.world.phys.AABB(o).inflate(60)).forEach(e -> e.discard());

        // ---- line 1: chest -> conveyor -> lathe -> arm -> bin
        Job job = Jobs.get("shaft");
        ItemStack[] stock = job.inputs().stream().map(i -> i.ingredient().getItems()[0].copyWithCount(64)).toArray(ItemStack[]::new);
        chest(l, o, stock);
        BlockState belt = Automation.CONVEYOR.get().defaultBlockState().setValue(ConveyorBlock.FACING, Direction.EAST);
        l.setBlock(o.east(1), belt, 3);
        l.setBlock(o.east(2), belt, 3);
        l.setBlock(o.east(3), belt, 3);
        BlockPos lathe = o.east(4);
        DevCommands.place(l, lathe, Direction.SOUTH, MachineType.MANUAL_LATHE);
        if (l.getBlockEntity(lathe) instanceof ProductionMachineBlockEntity be) {
            be.selectJob(be.jobs().indexOf(job));
            be.inv.setStackInSlot(ProductionMachineBlockEntity.INSERT, new ItemStack(Machines.CARBIDE_INSERT.get()));
            be.toggleRunning();
        }
        BlockPos armPos = o.offset(5, 0, 3);
        l.setBlock(armPos, Automation.ROBOT_ARM.get().defaultBlockState().setValue(RobotArmBlock.FACING, Direction.NORTH), 3);
        BlockPos bin = o.offset(8, 0, 4);
        l.setBlock(bin, Automation.PART_BIN.get().defaultBlockState().setValue(PartBinBlock.FACING, Direction.WEST), 3);
        if (l.getBlockEntity(armPos) instanceof RobotArmBE arm) { arm.src = o.offset(5, 0, 0); arm.tgt = bin; arm.sync(); }
        // a second belt run with a slope to show the animation: bin-side ramp
        BlockPos rb = o.offset(11, 0, 4);
        l.setBlock(rb, belt, 3);
        l.setBlock(rb.east(), belt.setValue(ConveyorBlock.SLOPE, ConveyorBlock.Slope.UP), 3);
        l.setBlock(rb.east(2).above(), belt, 3);
        l.setBlock(rb.east(3).above(), belt, 3);
        chest(l, rb.east(4).above(), new ItemStack(Items.IRON_INGOT, 2));
        l.setBlock(rb.west(), Automation.PART_BIN.get().defaultBlockState().setValue(PartBinBlock.FACING, Direction.EAST), 3);
        if (l.getBlockEntity(rb.west()) instanceof PartBinBE b) for (int i = 0; i < 30; i++) b.setItem(i, new ItemStack(Items.IRON_INGOT, 64));

        // ---- line 2: AGV hauls chest A -> chest B, dock nearby
        BlockPos a = o.offset(0, 0, 9), b = o.offset(10, 0, 9), dockPos = o.offset(5, 0, 12);
        chest(l, a, new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.COPPER_INGOT, 64), new ItemStack(Items.GOLD_INGOT, 40));
        chest(l, b);
        l.setBlock(dockPos, Automation.CHARGING_DOCK.get().defaultBlockState().setValue(ChargingDockBlock.FACING, Direction.NORTH), 3);
        AgvEntity agv = Automation.AGV.get().create(l);
        agv.moveTo(o.getX() + 5.5, o.getY(), o.getZ() + 9.5, 90, 0);
        owner(agv, player);
        agv.posA = a; agv.posB = b; agv.dock = dockPos;
        agv.setMode(AutomatonEntity.Mode.HAUL);
        l.addFreshEntity(agv);

        // ---- shop robot tends a second lathe
        BlockPos lathe2 = o.offset(16, 0, 9);
        DevCommands.place(l, lathe2, Direction.SOUTH, MachineType.MANUAL_LATHE);
        if (l.getBlockEntity(lathe2) instanceof ProductionMachineBlockEntity be) {
            be.selectJob(be.jobs().indexOf(job));
            be.inv.setStackInSlot(ProductionMachineBlockEntity.INSERT, new ItemStack(Machines.CARBIDE_INSERT.get()));
            be.toggleRunning();
        }
        BlockPos inA = o.offset(14, 0, 13), outB = o.offset(18, 0, 13);
        chest(l, inA, stock);
        chest(l, outB);
        ShopRobotEntity bot = Automation.SHOP_ROBOT.get().create(l);
        bot.moveTo(o.getX() + 16.5, o.getY(), o.getZ() + 12.5, 0, 0);
        owner(bot, player);
        bot.posA = inA; bot.posB = outB; bot.machines.add(lathe2);
        bot.setMode(AutomatonEntity.Mode.TEND);
        l.addFreshEntity(bot);

        // ---- drone pad
        BlockPos pad = o.offset(22, 0, 3);
        l.setBlock(pad, Automation.DRONE_PAD.get().defaultBlockState(), 3);
        if (player != null && l.getBlockEntity(pad) instanceof DronePadBE pb) {
            pb.owner = player.getUUID(); pb.ownerName = player.getGameProfile().getName(); pb.setChanged(); l.sendBlockUpdated(pad, pb.getBlockState(), pb.getBlockState(), 3);
            PadRegistry.get(l).add(player.getUUID(), pad);
        }
        src.sendSuccess(() -> Component.literal("Automation demo built at " + Links.fmt(o)), true);
        return 1;
    }

    private static void owner(AutomatonEntity e, Player p) { if (p != null) { e.owner = p.getUUID(); e.ownerName = p.getGameProfile().getName(); } }

    private static int drone(CommandSourceStack src) {
        ServerPlayer p = src.getPlayer();
        if (p == null) return 0;
        Delivery.deliver(p, List.of(new ItemStack(Items.DIAMOND, 3), new ItemStack(Items.IRON_INGOT, 32)), "autotest");
        return 1;
    }

    private static int report(CommandSourceStack src) {
        ServerLevel l = src.getLevel();
        StringBuilder sb = new StringBuilder("automation report:");
        for (AutomatonEntity e : l.getEntitiesOfClass(AutomatonEntity.class, new net.minecraft.world.phys.AABB(src.getPosition(), src.getPosition()).inflate(80)))
            sb.append(String.format(" [%s mode=%s state=%d bat=%d pos=%.1f,%.1f,%.1f carry=%s]", e.getType().builtInRegistryHolder().key().location().getPath(),
                    e.mode(), e.state(), (int) (e.batteryFrac() * 100), e.getX(), e.getY(), e.getZ(), e.carried().getItem()))
                .append(String.format("{navDone=%b noAi=%b speed=%.3f attr=%.3f ground=%b path=%s dm=%s}", e.getNavigation().isDone(), e.isNoAi(), e.getSpeed(), e.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED), e.onGround(), e.getNavigation().getPath() != null, e.getDeltaMovement()));
        for (CargoDroneEntity d : l.getEntitiesOfClass(CargoDroneEntity.class, new net.minecraft.world.phys.AABB(src.getPosition(), src.getPosition()).inflate(200)))
            sb.append(String.format(" [drone phase=%d pos=%.1f,%.1f,%.1f crate=%b]", d.phase(), d.getX(), d.getY(), d.getZ(), d.hasCrate()));
        if (src.getPlayer() != null) sb.append(" findPad=").append(Delivery.findPad(src.getPlayer()));
        for (String[] q : new String[][]{{"binline", "8,0,4"}, {"chestB", "10,0,9"}, {"outB", "18,0,13"}, {"rampchest", "15,1,4"}, {"chestA", "0,0,9"}, {"inA", "14,0,13"}}) {
            String[] c = q[1].split(",");
            BlockPos p = last.offset(Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2]));
            int n = 0;
            if (l.getBlockEntity(p) instanceof Container ct) for (int i = 0; i < ct.getContainerSize(); i++) n += ct.getItem(i).getCount();
            sb.append(" ").append(q[0]).append("=").append(n);
        }
        if (l.getBlockEntity(last.offset(0, 0, 0)) instanceof Container c0) { int n = 0; for (int i = 0; i < c0.getContainerSize(); i++) n += c0.getItem(i).getCount(); sb.append(" chestIn=").append(n); }
        if (l.getBlockEntity(last.offset(22, 0, 3)) instanceof Container pc) { int n = 0; for (int i = 0; i < pc.getContainerSize(); i++) n += pc.getItem(i).getCount(); sb.append(" padItems=").append(n); }
        if (l.getBlockEntity(last.offset(16, 0, 9)) instanceof ProductionMachineBlockEntity pm) {
            int in = 0, out = 0;
            for (int i : net.indcomplex.machine.ProductionMachineBlockEntity.STOCK) in += pm.inv.getStackInSlot(i).getCount();
            for (int i = net.indcomplex.machine.ProductionMachineBlockEntity.OUT0; i < net.indcomplex.machine.ProductionMachineBlockEntity.OUT0 + net.indcomplex.machine.ProductionMachineBlockEntity.OUT_N; i++) out += pm.inv.getStackInSlot(i).getCount();
            sb.append(" lathe2[status=").append(pm.status()).append(" in=").append(in).append(" out=").append(out).append(" insert=").append(pm.inv.getStackInSlot(net.indcomplex.machine.ProductionMachineBlockEntity.INSERT)).append("]");
        }
        var ies = l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(last).inflate(40));
        sb.append(" groundItems=").append(ies.size());
        for (int i = 0; i < Math.min(8, ies.size()); i++) { var ie = ies.get(i); sb.append(String.format(" <%s x%d @%.0f,%.0f,%.0f>", ie.getItem().getItem(), ie.getItem().getCount(), ie.getX(), ie.getY(), ie.getZ())); }
        net.indcomplex.IndComplex.LOG.info("autotest: {}", sb);
        return 1;
    }
}
