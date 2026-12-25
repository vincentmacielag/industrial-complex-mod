/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

import static net.indcomplex.machine.ProductionMachineBlockEntity.*;

/** Layout (GUI 256 x 236): job list on the left (x 4..128), machine slots on the right, player inventory at the bottom. */
public class MachineMenu extends AbstractContainerMenu {
    public static final int GUI_W = 256, GUI_H = 236;
    public static final int IN_X = 140, IN_Y = 23, INSERT_X = 140, INSERT_Y = 87, UP_X = 178, UP_Y = 87, OUT_X = 214, OUT_Y = 23;
    public static final int INV_X = 48, INV_Y = 158;

    public final ProductionMachineBlockEntity be; // may be null on client if the BE vanished
    public final BlockPos pos;
    public final MachineType type;
    private final ContainerData data;
    private final Player owner;
    private final net.minecraft.world.inventory.DataSlot repSlot = net.minecraft.world.inventory.DataSlot.standalone();

    public MachineMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, buf.readBlockPos());
    }
    private MachineMenu(int id, Inventory inv, BlockPos pos) {
        this(id, inv, inv.player.level().getBlockEntity(pos) instanceof ProductionMachineBlockEntity m ? m : null, pos, new SimpleContainerData(6));
    }
    public MachineMenu(int id, Inventory inv, ProductionMachineBlockEntity be) {
        this(id, inv, be, be.getBlockPos(), be.data);
    }
    private MachineMenu(int id, Inventory inv, ProductionMachineBlockEntity be, BlockPos pos, ContainerData data) {
        super(Machines.MACHINE_MENU.get(), id);
        this.be = be; this.pos = pos; this.data = data; this.owner = inv.player;
        this.type = be != null ? be.machineType() : MachineType.CNC_LATHE;
        IItemHandler h = be != null ? be.inv : new ItemStackHandler(SLOTS);
        for (int r = 0; r < 3; r++) for (int c = 0; c < 2; c++) addSlot(new SlotItemHandler(h, r * 2 + c, IN_X + c * 18, IN_Y + r * 18));
        addSlot(new SlotItemHandler(h, INSERT, INSERT_X, INSERT_Y));
        for (int i = 0; i < UP_N; i++) addSlot(new SlotItemHandler(h, UP0 + i, UP_X + i * 18, UP_Y));
        for (int r = 0; r < 3; r++) for (int c = 0; c < 2; c++)
            addSlot(new SlotItemHandler(h, OUT0 + r * 2 + c, OUT_X + c * 18, OUT_Y + r * 18) {
                @Override public boolean mayPlace(ItemStack stack) { return false; }
            });
        for (int r = 0; r < 3; r++) for (int c = 0; c < 2; c++) addSlot(new SlotItemHandler(h, MORE0 + r * 2 + c, IN_X + (c + 2) * 18, IN_Y + r * 18));   // menu 16..21 = handler 16..21
        for (int r = 0; r < 3; r++) for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c + r * 9 + 9, INV_X + c * 18, INV_Y + r * 18));
        for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c, INV_X + c * 18, INV_Y + 58));
        addDataSlots(data);
        addDataSlot(repSlot);
        refreshRep();
    }

    private void refreshRep() {
        if (owner instanceof net.minecraft.server.level.ServerPlayer sp)
            repSlot.set(net.indcomplex.economy.EconData.get(sp.server).rep(sp.getUUID()));
    }
    @Override public void broadcastChanges() { refreshRep(); super.broadcastChanges(); }
    public int playerRep() { return repSlot.get(); }

    public float progress() { return data.get(0) / 1000f; }
    public boolean running() { return (data.get(2) & 1) != 0; }
    public boolean inProcess() { return (data.get(2) & 2) != 0; }
    public boolean repeat() { return (data.get(2) & 4) != 0; }
    public Status status() { return Status.values()[Math.max(0, Math.min(Status.values().length - 1, data.get(3)))]; }
    public int selectedJob() { return data.get(4); }
    public ItemStack movedItem() {
        int id = data.get(5) & 0xFFFF;
        return id == 0 ? ItemStack.EMPTY : new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.byId(id));
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (be == null) return false;
        if (id == 0) {
            if (be.getLevel() instanceof net.minecraft.server.level.ServerLevel sl) be.stoppedByPlayer(net.indcomplex.orders.Triggers.attended(sl, be.getBlockPos()));
            be.toggleRunning();
            if (be.running()) be.startedByPlayer();
        }
        else if (id == 1) be.toggleRepeat();
        else if (id >= 100) {
            var list = be.jobs();
            int i = id - 100;
            if (i >= 0 && i < list.size() && player instanceof net.minecraft.server.level.ServerPlayer sp) {
                int need = net.indcomplex.economy.JobGate.repFor(list.get(i).output().get());
                int have = net.indcomplex.economy.EconData.get(sp.server).rep(sp.getUUID());
                if (have < need) {
                    sp.displayClientMessage(net.minecraft.network.chat.Component.literal("Locked: needs " + need + " reputation ("
                            + net.indcomplex.economy.JobGate.tierName(need) + " or better). You have " + have + ".").withStyle(net.minecraft.ChatFormatting.RED), true);
                    return true;
                }
            }
            if (i >= 0 && i < list.size() && player instanceof net.minecraft.server.level.ServerPlayer lp && !net.indcomplex.licensing.Gate.selectOk(lp, be, list.get(i))) return true;   // licensing
            be.selectJob(i);
        }
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), copy = stack.copy();
        int machineSlots = SLOTS, invStart = machineSlots, invEnd = invStart + 36;
        if (index < machineSlots) {
            if (!moveItemStackTo(stack, invStart, invEnd, true)) return ItemStack.EMPTY;
        } else {
            boolean moved;
            if (stack.getItem() instanceof MachineItems.InsertItem) moved = moveItemStackTo(stack, INSERT, INSERT + 1, false);
            else if (stack.getItem() instanceof MachineItems.UpgradeItem) moved = moveItemStackTo(stack, UP0, UP0 + UP_N, false);
            else {
                int before = stack.getCount();
                for (int i = MORE0; i < SLOTS && !stack.isEmpty(); i++) if (ItemStack.isSameItemSameComponents(slots.get(i).getItem(), stack)) moveItemStackTo(stack, i, i + 1, false);   // a started stack first
                if (!stack.isEmpty()) moveItemStackTo(stack, 0, INSERT, false);
                if (!stack.isEmpty()) moveItemStackTo(stack, MORE0, SLOTS, false);
                moved = stack.getCount() < before;
            }
            if (!moved) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY); else slot.setChanged();
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return be != null && !be.isRemoved() && player.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 100;
    }
}
