/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.metals;

import net.indcomplex.machine.MultiblockBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.List;

/**
 * A smelter. Slots: 0..2 inputs, 3 fuel, 4 output. It picks the recipe from what is in the input slots, melts up to a batch of units at once and
 * takes heat from the fuel. Hoppers and conveyors can fill the inputs and fuel and empty the output, from any side.
 */
public class SmelterBlockEntity extends MultiblockBlockEntity implements MenuProvider, net.indcomplex.machine.KeepsMaterial {
    /** What the running melt took out of the input slots. */
    private final List<ItemStack> used = new ArrayList<>();
    public static final int IN0 = 0, FUEL = 3, OUT = 4, SLOTS = 5;
    public final ItemStackHandler items = new ItemStackHandler(SLOTS) {
        @Override protected void onContentsChanged(int slot) { setChanged(); }
        @Override public boolean isItemValid(int slot, ItemStack s) {
            if (slot == OUT) return false;
            if (slot == FUEL) return burnTime(s) > 0;
            return isInput(s);
        }
    };
    private final IItemHandler outside = new Outside();
    /** Heat in the bath (burn ticks), the biggest it has been, and the running cycle. */
    public int heat, heatMax = 1600, progress, cycle, units, active = -1;
    public boolean running;
    public float speed, phase;
    private int check;

    public final ContainerData data = new ContainerData() {
        @Override public int get(int i) { return switch (i) { case 0 -> heat; case 1 -> heatMax; case 2 -> progress; case 3 -> cycle; case 4 -> active; case 5 -> units; default -> grid() ? 1 : 0; }; }
        @Override public void set(int i, int v) { switch (i) { case 0 -> heat = v; case 1 -> heatMax = v; case 2 -> progress = v; case 3 -> cycle = v; case 4 -> active = v; case 5 -> units = v; default -> { } } }
        @Override public int getCount() { return 7; }
    };

    public SmelterBlockEntity(BlockPos pos, BlockState state) { super(Metals.SMELTER_BE.get(), pos, state); }

    /** The brand and the bought list price go from the item to the placed furnace and back to the drop (see ListPaid). */
    private long listPaid;
    private String brandId = "";
    @Override protected void applyImplicitComponents(DataComponentInput in) {
        super.applyImplicitComponents(in);
        brandId = in.getOrDefault(net.indcomplex.machine.brand.Brands.BRAND.get(), "");
        listPaid = in.getOrDefault(net.indcomplex.machine.ListPaid.LIST_PAID.get(), 0L);
    }
    @Override protected void collectImplicitComponents(net.minecraft.core.component.DataComponentMap.Builder b) {
        super.collectImplicitComponents(b);
        if (!brandId.isEmpty()) b.set(net.indcomplex.machine.brand.Brands.BRAND.get(), brandId);
        if (listPaid > 0) b.set(net.indcomplex.machine.ListPaid.LIST_PAID.get(), listPaid);
    }

    private boolean gridCache; private long gridAt = -100;
    public boolean grid() {
        if (level == null || level.isClientSide || kind() == Smelters.Kind.CRUCIBLE) return false;
        long now = level.getGameTime();
        if (now - gridAt >= 20 || now < gridAt) { gridAt = now; gridCache = Smelters.gridPowered(level, worldPosition); }
        return gridCache;
    }

    public Smelters.Kind kind() { return ((SmelterBlock) getBlockState().getBlock()).kind; }
    public IItemHandler handler() { return net.indcomplex.npclaunch.Company.owned(getBlockState()) ? null : outside; }

    public static int burnTime(ItemStack s) { return s.isEmpty() ? 0 : s.getBurnTime(RecipeType.SMELTING); }
    private boolean isInput(ItemStack s) {
        for (SmeltRecipe r : Smelters.forKind(kind())) for (SmeltRecipe.In in : r.inputs()) if (in.matches(s)) return true;
        return false;
    }

    @Override public boolean animActive() { return net.indcomplex.npclaunch.Company.owned(getBlockState()) || running; }
    @Override public float animProgress(float pt) { return net.indcomplex.npclaunch.Company.owned(getBlockState()) ? (clientTicks + pt) % 400 / 400f : cycle <= 0 ? 0 : Math.min(1f, (progress + pt) / cycle); }

    // ---- recipe matching ----
    private int have(SmeltRecipe.In in) {
        int n = 0;
        for (int i = IN0; i < IN0 + 3; i++) if (in.matches(items.getStackInSlot(i))) n += items.getStackInSlot(i).getCount();
        return n;
    }
    /** How many units of r the input slots can make right now (0 = none). */
    private int unitsFor(SmeltRecipe r) {
        int k = kind().batch;
        for (SmeltRecipe.In in : r.inputs()) k = Math.min(k, have(in) / in.count);
        if (k <= 0) return 0;
        ItemStack out = items.getStackInSlot(OUT);
        ItemStack res = r.icon();
        if (!out.isEmpty()) {
            if (!ItemStack.isSameItemSameComponents(out, res)) return 0;
            k = Math.min(k, (out.getMaxStackSize() - out.getCount()) / r.outCount());
        } else k = Math.min(k, res.getMaxStackSize() / r.outCount());
        return Math.max(0, k);
    }
    private void take(SmeltRecipe.In in, int n) {
        for (int i = IN0; i < IN0 + 3 && n > 0; i++) {
            ItemStack s = items.getStackInSlot(i);
            if (!in.matches(s)) continue;
            int t = Math.min(n, s.getCount());
            used.add(items.extractItem(i, t, false));
            n -= t;
        }
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, SmelterBlockEntity be) {
        be.clientTicks++;
        be.speed += ((be.running ? 1f : 0f) - be.speed) * 0.05f;
        be.phase += be.speed;
        if (be.running) net.indcomplex.client.machine.MachineEffects.clientTick(be);
        net.indcomplex.client.metals.MetalsClient.fx(level, be);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SmelterBlockEntity be) {
        boolean was = be.running; int h0 = be.heat, p0 = be.progress;
        if ((level.getGameTime() + pos.asLong()) % 200 == 0 && level instanceof net.minecraft.server.level.ServerLevel sl) Furnaces.note(sl, pos, be);   // 040 parity2
        List<SmeltRecipe> rs = Smelters.forKind(be.kind());
        if (be.units > 0 && be.active >= 0) {
            // a cycle is running
            be.running = true;
            if (++be.progress >= be.cycle) {
                be.used.clear();   // the material is in the metal now, before any output exists
                SmeltRecipe r = rs.get(be.active);
                ItemStack res = r.icon();
                res.setCount(res.getCount() * be.units);
                ItemStack out = be.items.getStackInSlot(OUT);
                if (out.isEmpty()) be.items.setStackInSlot(OUT, res); else out.grow(res.getCount());
                be.units = 0; be.progress = 0; be.cycle = 0;
                be.items.setStackInSlot(OUT, be.items.getStackInSlot(OUT));
                level.playSound(null, pos, net.minecraft.sounds.SoundEvents.LAVA_EXTINGUISH, net.minecraft.sounds.SoundSource.BLOCKS, 0.5f, 1.0f);
            }
        } else if (++be.check >= 10) {
            be.check = 0;
            be.running = false;
            for (int idx = 0; idx < rs.size(); idx++) {
                SmeltRecipe r = rs.get(idx);
                int k = be.unitsFor(r);
                if (k <= 0) continue;
                if (level.getServer() != null && !net.indcomplex.progress.Research.mayMelt(level.getServer(), be.researcher, r.id())) continue;
                boolean grid = be.grid();
                int cost = grid ? 0 : k * be.kind().heatPerUnit;
                // light more fuel until the bath has enough heat
                while (be.heat < cost) {
                    ItemStack f = be.items.getStackInSlot(FUEL);
                    int bt = burnTime(f);
                    if (bt <= 0) break;
                    ItemStack rem = f.getCraftingRemainingItem();
                    f.shrink(1);
                    if (f.isEmpty()) be.items.setStackInSlot(FUEL, rem); else be.items.setStackInSlot(FUEL, f);
                    be.heat += bt; be.heatMax = Math.max(be.heatMax, be.heat);
                }
                if (be.heat < cost) {   // not enough fuel for the full batch: melt what the heat covers (at least 1 unit)
                    k = be.heat / be.kind().heatPerUnit;
                    if (k <= 0) continue;
                    cost = k * be.kind().heatPerUnit;
                }
                be.used.clear();
                for (SmeltRecipe.In in : r.inputs()) be.take(in, in.count * k);
                be.heat -= cost;
                be.units = k; be.active = idx;
                be.cycle = Math.max(20, Math.round(r.ticks() * (0.25f + 0.75f * k / be.kind().batch)));
                be.progress = 0; be.running = true;
                break;
            }
        }
        if (!be.running && be.units == 0) { be.active = -1; be.progress = 0; }
        if (was != be.running || be.heat != h0 || (be.progress != p0 && be.progress % 20 == 0) || be.progress == 0 && p0 != 0) be.sync();
    }

    /** Slots and the material of the running melt; the melt ends with it. */
    @Override public List<ItemStack> takeContents() {
        List<ItemStack> all = new ArrayList<>(used);
        for (int i = 0; i < items.getSlots(); i++) {
            ItemStack s = items.getStackInSlot(i);
            if (!s.isEmpty()) { all.add(s); items.setStackInSlot(i, ItemStack.EMPTY); }
        }
        if (!used.isEmpty()) { units = 0; progress = 0; cycle = 0; active = -1; running = false; }
        used.clear();
        return all;
    }

    // ---- menu ----
    @Override public Component getDisplayName() { return Component.translatable("block.indcomplex." + kind().id); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player p) {
        if (p instanceof net.minecraft.server.level.ServerPlayer sp && net.indcomplex.progress.Research.anyAlloy(sp.server, sp.getUUID())) { researcher = sp.getUUID(); setChanged(); }
        return new SmelterMenu(id, inv, this);
    }
    private java.util.UUID researcher;
    public void worksFor(java.util.UUID who) {
        if (level != null && level.getServer() != null && net.indcomplex.progress.Research.anyAlloy(level.getServer(), who)) { researcher = who; setChanged(); }
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (listPaid > 0) tag.putLong("listPaid", listPaid);
        if (researcher != null) tag.putUUID("researcher", researcher);
        if (!brandId.isEmpty()) tag.putString("brand", brandId);
        tag.put("items", items.serializeNBT(reg));
        tag.putInt("heat", heat); tag.putInt("heatMax", heatMax); tag.putInt("progress", progress); tag.putInt("cycle", cycle);
        tag.putInt("units", units); tag.putInt("active", active); tag.putBoolean("running", running);
        if (!used.isEmpty()) {
            net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
            for (ItemStack s : used) l.add(s.save(reg));
            tag.put("used", l);
        }
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        researcher = tag.hasUUID("researcher") ? tag.getUUID("researcher") : null;
        listPaid = tag.getLong("listPaid"); brandId = tag.getString("brand");
        items.deserializeNBT(reg, tag.getCompound("items"));
        heat = tag.getInt("heat"); heatMax = Math.max(1600, tag.getInt("heatMax")); progress = tag.getInt("progress"); cycle = tag.getInt("cycle");
        units = tag.getInt("units"); active = tag.contains("active") ? tag.getInt("active") : -1; running = tag.getBoolean("running");
        used.clear();
        for (net.minecraft.nbt.Tag u : tag.getList("used", 10)) ItemStack.parse(reg, u).ifPresent(used::add);
    }

    /** What hoppers and conveyors see: inputs and fuel can be filled, only the output can be emptied. */
    private final class Outside implements IItemHandler {
        @Override public int getSlots() { return SLOTS; }
        @Override public ItemStack getStackInSlot(int s) { return items.getStackInSlot(s); }
        @Override public ItemStack insertItem(int s, ItemStack st, boolean sim) { return s == OUT ? st : items.insertItem(s, st, sim); }
        @Override public ItemStack extractItem(int s, int n, boolean sim) { return s == OUT ? items.extractItem(s, n, sim) : ItemStack.EMPTY; }
        @Override public int getSlotLimit(int s) { return items.getSlotLimit(s); }
        @Override public boolean isItemValid(int s, ItemStack st) { return items.isItemValid(s, st); }
    }
}
