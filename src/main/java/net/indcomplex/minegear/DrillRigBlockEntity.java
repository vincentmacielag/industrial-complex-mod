/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.minegear;

import net.indcomplex.armor.Armor;
import net.indcomplex.core.Hooks;
import net.indcomplex.mining.MiningZones;
import net.indcomplex.mining.MineRegrow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.List;

/** Mines a 3x3 shaft below itself, one block per cycle, top layer first, and hands the drops to a chest (or any inventory) next to it. */
public class DrillRigBlockEntity extends BlockEntity {
    public static final int PERIOD = 14, COST = 25, MAX_DEPTH = 120, SIDE_R = 1;
    private ItemStack bit = ItemStack.EMPTY, cell = ItemStack.EMPTY;
    private final List<ItemStack> pending = new ArrayList<>();
    private int step, wear;           // step walks the 3x3 columns layer by layer
    private String why = "idle";
    private int cooldown;

    public DrillRigBlockEntity(BlockPos pos, BlockState state) { super(MineGear.DRILL_RIG_BE.get(), pos, state); }

    public ItemStack bit() { return bit; }
    public ItemStack cell() { return cell; }
    public void setBit(ItemStack s) { bit = s; setChanged(); }
    public void setCell(ItemStack s) { cell = s; setChanged(); }
    public ItemStack takeBit() { ItemStack s = bit; bit = ItemStack.EMPTY; setChanged(); return s; }
    public ItemStack takeCell() { ItemStack s = cell; cell = ItemStack.EMPTY; setChanged(); return s; }
    public void dropAll() {
        if (level == null) return;
        for (ItemStack s : new ItemStack[]{bit, cell}) if (!s.isEmpty()) Block.popResource(level, worldPosition, s);
        for (ItemStack s : pending) Block.popResource(level, worldPosition, s);
        bit = cell = ItemStack.EMPTY; pending.clear();
    }
    public String status() {
        int depth = step / 9;
        return "Drill rig: " + why + " | depth " + depth + " | bit " + (bit.isEmpty() ? "none" : (bit.getMaxDamage() - bit.getDamageValue()) + " left")
                + " | power " + (grid() ? "town grid" : cell.isEmpty() ? "no cell" : Math.round(100f * Armor.energy(cell) / Armor.MAX_ENERGY) + "% cell");
    }
    private boolean grid() { return net.indcomplex.power.Power.gridPowered(level, worldPosition); }

    private void setWorking(boolean w, String reason) {
        why = reason;
        BlockState s = getBlockState();
        if (s.getValue(DrillRigBlock.WORKING) != w) level.setBlock(worldPosition, s.setValue(DrillRigBlock.WORKING, w), 3);
    }

    /** Hand pending drops to touching inventories. True when nothing is left over. */
    private boolean flush() {
        if (pending.isEmpty()) return true;
        for (Direction d : Direction.values()) {
            IItemHandler h = level.getCapability(Capabilities.ItemHandler.BLOCK, worldPosition.relative(d), d.getOpposite());
            if (h == null) continue;
            for (int i = 0; i < pending.size(); i++) {
                ItemStack left = ItemHandlerHelper.insertItem(h, pending.get(i), false);
                pending.set(i, left);
            }
            pending.removeIf(ItemStack::isEmpty);
            if (pending.isEmpty()) return true;
        }
        return false;
    }

    public static void tick(Level level, BlockPos pos, BlockState state, DrillRigBlockEntity be) {
        if (!(level instanceof ServerLevel sl)) return;
        if (be.cooldown-- > 0) return;
        be.cooldown = PERIOD;
        if (Hooks.protectedArea.is(sl, pos) && !MiningZones.allowsMining(sl, pos)) { be.setWorking(false, "not allowed here (protected town)"); return; }
        if (be.bit.isEmpty()) { be.setWorking(false, "needs a carbide bit"); return; }
        boolean grid = be.grid();
        if (!grid && Armor.energy(be.cell) < COST) { be.setWorking(false, be.cell.isEmpty() ? "needs a Power Cell or grid power" : "cell empty"); return; }
        if (!be.flush()) { be.setWorking(false, "output full: put a chest next to it"); return; }
        // find the next block to mine
        for (int guard = 0; guard < 40; guard++) {
            int layer = be.step / 9, col = be.step % 9;
            if (layer >= MAX_DEPTH) { be.setWorking(false, "finished (max depth)"); return; }
            BlockPos t = pos.offset(col % 3 - SIDE_R, -1 - layer, col / 3 - SIDE_R);
            if (t.getY() <= level.getMinBuildHeight()) { be.setWorking(false, "finished (bedrock)"); return; }
            BlockState s = level.getBlockState(t);
            if (s.isAir() || s.getDestroySpeed(level, t) < 0 || s.hasBlockEntity() || !s.getFluidState().isEmpty()) { be.step++; continue; }
            if (Hooks.protectedArea.is(sl, t) && !MiningZones.allowsMining(sl, t)) { be.step++; continue; }
            // mine it
            BlockEntity tbe = level.getBlockEntity(t);
            for (ItemStack d : Block.getDrops(s, sl, t, tbe, null, new ItemStack(Items.NETHERITE_PICKAXE))) be.pending.add(d);
            MineRegrow.record(sl, t, s);   // ore and rock of a public mine come back
            level.destroyBlock(t, false);
            be.step++;
            if (!grid) Armor.setEnergy(be.cell, Armor.energy(be.cell) - COST);
            if (++be.wear >= 8) {
                be.wear = 0;
                be.bit.setDamageValue(be.bit.getDamageValue() + 1);
                if (be.bit.getDamageValue() >= be.bit.getMaxDamage()) { be.bit = ItemStack.EMPTY; sl.playSound(null, pos, SoundEvents.ITEM_BREAK, SoundSource.BLOCKS, 1f, 0.8f); }
            }
            be.setWorking(true, "drilling");
            sl.sendParticles(ParticleTypes.CRIT, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 4, 0.2, 0.1, 0.2, 0.15);
            sl.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 2, 0.15, 0.1, 0.15, 0.01);
            sl.playSound(null, pos, SoundEvents.NETHERITE_BLOCK_BREAK, SoundSource.BLOCKS, 0.7f, 0.5f);
            sl.playSound(null, pos, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 0.5f, 1.7f);
            be.flush();
            be.setChanged();
            return;
        }
        // 40 empty cells in a row (air shaft below): keep walking next tick
        be.setWorking(true, "drilling (clearing air)");
        be.setChanged();
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (!bit.isEmpty()) tag.put("bit", bit.save(reg));
        if (!cell.isEmpty()) tag.put("cell", cell.save(reg));
        tag.putInt("step", step); tag.putInt("wear", wear);
        ListTag l = new ListTag();
        for (ItemStack s : pending) l.add(s.save(reg));
        tag.put("pending", l);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        bit = tag.contains("bit") ? ItemStack.parse(reg, tag.getCompound("bit")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
        cell = tag.contains("cell") ? ItemStack.parse(reg, tag.getCompound("cell")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
        step = tag.getInt("step"); wear = tag.getInt("wear");
        pending.clear();
        for (Tag t : tag.getList("pending", Tag.TAG_COMPOUND)) ItemStack.parse(reg, (CompoundTag) t).ifPresent(pending::add);
    }
}
