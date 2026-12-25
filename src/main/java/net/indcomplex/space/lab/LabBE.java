/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.lab;

import net.indcomplex.moonbase.Base;
import net.indcomplex.moonbase.Moonbase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/** What a lab machine holds and does. It works only while its chunk is loaded and it has power; a broken machine gives back what it had taken in. */
public class LabBE extends BlockEntity {
    static final int IN = 4, SLOTS = 9, STEP = 20, QUAKE_GAP = 48, SCOPE_GAP = 24, CELL = 32, CORES = 3, MAST_REACH = 16, FREEZER_REACH = 8, BASE_REACH = 64;
    /** loaded machines on the server, so neighbours are found without scanning the world */
    static final Set<LabBE> LOADED = Collections.newSetFromMap(new WeakHashMap<>());
    static void init() { NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> LOADED.clear()); }

    /** one piece of work: what it eats, what it gives, how long */
    record Run(String what, int seconds, List<ItemStack> eats, List<ItemStack> gives) {}

    final ItemStackHandler items = new ItemStackHandler(SLOTS) {
        @Override protected void onContentsChanged(int slot) { setChanged(); }
    };
    int left, total, print;
    String what = "", why = "";
    /** who set it down (041; counts loose samples on free ground, and tells a mission whose machine it is) */
    String by = "";
    private boolean loose;
    private final List<ItemStack> eaten = new ArrayList<>(), made = new ArrayList<>();

    public LabBE(BlockPos pos, BlockState s) {
        super(Lab.BE.get(), pos, s);
        if (kind() == LabKind.FREEZER) items.setSize(27);
    }
    public LabKind kind() { return ((LabBlock) getBlockState().getBlock()).kind; }
    @Override public void onLoad() { super.onLoad(); if (level instanceof ServerLevel) LOADED.add(this); }
    @Override public void setRemoved() { super.setRemoved(); LOADED.remove(this); }
    @Override public void onChunkUnloaded() { super.onChunkUnloaded(); LOADED.remove(this); }

    // ------------------------------------------------------------------ goods
    static boolean accepts(LabKind k, ItemStack st) {
        if (st.isEmpty()) return false;
        boolean dust = st.is(orAir("moon_regolith_sample"));
        return switch (k) {
            case ANALYSER -> st.is(Lab.CARTRIDGE.get()) || Lab.worth(st) > 0;
            case EXTRACTOR -> dust;
            case DRILL -> st.is(Lab.TUBE.get());
            case SEISMO, SCOPE -> st.is(Lab.CARTRIDGE.get());
            case PRINTER -> dust || st.is(Lab.WATER.get());
            case ELECTRO -> st.is(net.indcomplex.moon2.Moon2.ICE.get().asItem()) || st.is(Items.COAL) || st.is(Items.CHARCOAL);
            case FREEZER -> Lab.worth(st) > 0;
            case MAST -> false;
        };
    }
    private static Item orAir(String id) { Item i = Lab.find(id); return i == null ? Items.BARRIER : i; }
    int inSlots() { return kind() == LabKind.FREEZER ? items.getSlots() : IN; }

    /** puts in what fits (never more than two slots of one thing, so one good cannot block the other) and returns the rest */
    ItemStack put(ItemStack st, boolean sim) {
        if (!accepts(kind(), st)) return st;
        ItemStack rest = st.copy();
        int same = 0;
        for (int i = 0; i < inSlots() && !rest.isEmpty(); i++) {
            ItemStack has = items.getStackInSlot(i);
            if (!has.isEmpty() && ItemStack.isSameItem(has, st)) { same++; rest = items.insertItem(i, rest, sim); }
        }
        for (int i = 0; i < inSlots() && !rest.isEmpty(); i++) {
            if (!items.getStackInSlot(i).isEmpty()) continue;
            if (kind() != LabKind.FREEZER && same++ >= 2) break;
            rest = items.insertItem(i, rest, sim);
        }
        return rest;
    }
    int count(Item item) { int n = 0; for (int i = 0; i < inSlots(); i++) if (items.getStackInSlot(i).is(item)) n += items.getStackInSlot(i).getCount(); return n; }
    private void take(ItemStack st) {
        int n = st.getCount();
        for (int i = 0; i < inSlots() && n > 0; i++) if (ItemStack.isSameItem(items.getStackInSlot(i), st)) n -= items.extractItem(i, n, false).getCount();
    }
    /** room for finished goods */
    private boolean room(List<ItemStack> out) {
        ItemStackHandler test = new ItemStackHandler(SLOTS - IN);
        for (int i = IN; i < SLOTS; i++) test.setStackInSlot(i - IN, items.getStackInSlot(i).copy());
        for (ItemStack st : out) if (!ItemHandlerHelper.insertItemStacked(test, st.copy(), false).isEmpty()) return false;
        return true;
    }
    private void store(ItemStack st) {
        ItemStack rest = st.copy();
        for (int pass = 0; pass < 2; pass++) for (int i = IN; i < SLOTS && !rest.isEmpty(); i++)
            if (pass == 1 || ItemStack.isSameItem(items.getStackInSlot(i), rest)) rest = items.insertItem(i, rest, false);
        if (!rest.isEmpty() && level != null) Block.popResource(level, worldPosition, rest);
    }
    /** pipes too: at most two slots of one thing, or samples alone would fill it and no cartridge could get in */
    private boolean roomFor(int slot, ItemStack st) {
        if (kind() == LabKind.FREEZER || !items.getStackInSlot(slot).isEmpty()) return true;
        int same = 0;
        for (int i = 0; i < inSlots(); i++) if (ItemStack.isSameItem(items.getStackInSlot(i), st)) same++;
        return same < 2;
    }
    /** pipes and conveyors: goods in at the front end, results out */
    final IItemHandler pipes = new IItemHandler() {
        @Override public int getSlots() { return items.getSlots(); }
        @Override public ItemStack getStackInSlot(int s) { return items.getStackInSlot(s); }
        @Override public ItemStack insertItem(int s, ItemStack st, boolean sim) { return s < inSlots() && accepts(kind(), st) && roomFor(s, st) ? items.insertItem(s, st, sim) : st; }
        @Override public ItemStack extractItem(int s, int n, boolean sim) { return kind() == LabKind.FREEZER || s >= IN ? items.extractItem(s, n, sim) : ItemStack.EMPTY; }
        @Override public int getSlotLimit(int s) { return items.getSlotLimit(s); }
        @Override public boolean isItemValid(int s, ItemStack st) { return s < inSlots() && accepts(kind(), st); }
    };

    // ------------------------------------------------------------------ power and place
    /** whose machine it is: on the Moon the base it stands at, on Earth the owner of the claim, "" on free ground */
    String owner() {
        if (!(level instanceof ServerLevel lv)) return "";
        if (!moon()) return net.indcomplex.space.OwnerKey.of(lv, worldPosition);
        String near = Base.ownerNear(lv.getServer(), worldPosition);
        if (near.isEmpty()) return "";
        BlockPos at = Base.site(Base.record(lv.getServer(), near));
        return Math.abs(at.getX() - worldPosition.getX()) <= BASE_REACH && Math.abs(at.getZ() - worldPosition.getZ()) <= BASE_REACH ? near : "";
    }
    private boolean moon() { return level != null && level.dimension() == Moonbase.MOON; }
    private boolean near(BlockPos p, int reach) { return Math.abs(p.getX() - worldPosition.getX()) <= reach && Math.abs(p.getZ() - worldPosition.getZ()) <= reach && Math.abs(p.getY() - worldPosition.getY()) <= reach; }
    boolean sunny() { return level != null && level.canSeeSky(worldPosition.above(2)) && (moon() || level.isDay() && !level.isRaining()); }
    boolean powered() {
        if (!(level instanceof ServerLevel lv)) return false;
        if (moon()) {
            String owner = Base.ownerNear(lv.getServer(), worldPosition);
            if (!owner.isEmpty()) {
                CompoundTag b = Base.record(lv.getServer(), owner);
                BlockPos at = Base.site(b);
                if (Base.powered(b) && Math.abs(at.getX() - worldPosition.getX()) <= BASE_REACH && Math.abs(at.getZ() - worldPosition.getZ()) <= BASE_REACH) return true;
            }
        }
        for (LabBE m : LOADED) if (m.kind() == LabKind.MAST && m.level == level && near(m.worldPosition, MAST_REACH) && m.sunny()) return true;
        return false;
    }
    private boolean crowded(int gap) {
        for (LabBE m : LOADED) if (m != this && m.kind() == kind() && m.level == level && Math.abs(m.worldPosition.getX() - worldPosition.getX()) < gap && Math.abs(m.worldPosition.getZ() - worldPosition.getZ()) < gap) return true;
        return false;
    }
    private boolean onGround() {
        if (!moon()) return false;
        for (int d = 1; d <= 2; d++) {
            BlockState s = level.getBlockState(worldPosition.below(d));
            if (s.is(Base.GROUND)) return true;   // the tag, so basalt of the dark plains counts too
        }
        return false;
    }
    /** what the ground here gives: basalt only on the dark plains, ice only in the polar shade, plain rock in the highlands */
    static ItemStack core(int x, int z) {
        var land = net.indcomplex.space.science.MoonRegions.of(x, z);
        Item i = Lab.find(switch (land) { case POLAR -> "polar_ice_core"; case MARIA -> "basalt_core"; default -> "moon_rock"; });
        return i == null ? ItemStack.EMPTY : new ItemStack(i, i == Lab.find("moon_rock") ? 4 : 1);
    }
    /** 041: a machine of this kind at work near a spot that belongs to this account, or was set down by one of its people */
    static boolean working(ServerLevel lv, String id, int x, int z, int reach, String owner) {
        for (LabBE m : LOADED) {
            if (m.level != lv || !m.kind().id.equals(id) || m.left <= 0 || !m.getBlockState().getValue(LabBlock.LIT)) continue;
            if (Math.hypot(m.worldPosition.getX() - x, m.worldPosition.getZ() - z) > reach) continue;
            if (!m.by.isEmpty() ? net.indcomplex.space.OwnerKey.isMember(owner, java.util.UUID.fromString(m.by)) : m.owner().equals(owner)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ work
    private Run wait(String text) { why = text; return null; }
    private static ItemStack of(Item i, int n) { return new ItemStack(i, n); }

    /** the next piece of work with what is here, or null and why says what is missing */
    Run next(ServerLevel lv) {
        why = "";
        switch (kind()) {
            case ANALYSER -> {
                if (count(Lab.CARTRIDGE.get()) < 1) return wait("Put in a blank Data Cartridge.");
                String mine = owner(), who = Soil.who(lv.getServer(), mine, by);
                boolean spent = false;
                loose = false;
                for (int i = 0; i < IN; i++) {
                    ItemStack st = items.getStackInSlot(i);
                    if (Lab.worth(st) == 0) continue;
                    int n = Soil.need(lv.getServer(), who, st);
                    if (n == 0) { spent = true; continue; }
                    loose = Soil.loose(st);
                    if (n <= count(st.getItem())) return new Run("Analysing " + st.getHoverName().getString(), 240, List.of(st.copyWithCount(n), of(Lab.CARTRIDGE.get(), 1)), List.of(of(Lab.DATA.get(), Lab.worth(st))));
                }
                for (LabBE f : LOADED) {   // straight out of a freezer of the same owner
                    if (f.kind() != LabKind.FREEZER || f.level != level || !near(f.worldPosition, FREEZER_REACH) || !f.owner().equals(mine)) continue;
                    for (int i = 0; i < f.items.getSlots(); i++) {
                        ItemStack st = f.items.getStackInSlot(i);
                        if (Lab.worth(st) == 0) continue;
                        int n = Soil.need(lv.getServer(), who, st);
                        if (n == 0) { spent = true; continue; }
                        if (f.count(st.getItem()) < n) continue;
                        loose = Soil.loose(st);
                        boolean ice = st.is(orAir("polar_ice_core"));
                        ItemStack eat = st.copyWithCount(n);
                        List<ItemStack> out = List.of(of(Lab.DATA.get(), Lab.worth(st) + (ice ? 1 : 0)));
                        if (!room(out)) return wait("The tray is full: take the results out.");
                        f.take(eat);
                        eaten.add(eat);   // already out of the freezer
                        return new Run("Analysing " + eat.getHoverName().getString() + " from the freezer", 240, List.of(of(Lab.CARTRIDGE.get(), 1)), out);
                    }
                }
                if (spent) return wait(Soil.DONE);
                int n = Soil.need(lv.getServer(), who, new ItemStack(orAir("moon_rock")));
                return wait("Put in a lunar sample (" + (n == 0 ? "" : n + " of loose rock or dust, ") + "1 of a core or meteorite).");
            }
            case EXTRACTOR -> {
                Item ox = Lab.find("liquid_oxygen"), dust = Lab.find("moon_regolith_sample");
                if (ox == null) return wait("There is no liquid oxygen on this server.");
                if (onGround()) return new Run("Baking Moon dust", 90, List.of(), List.of(of(ox, 1)));
                if (dust == null) return wait("Stand it on Moon ground.");
                if (count(dust) < 4) return wait("Stand it on Moon ground, or put in 4 Moon Soil Samples.");
                return new Run("Baking Moon Soil Samples", 45, List.of(of(dust, 4)), List.of(of(ox, 1)));
            }
            case DRILL -> {
                if (!onGround()) return wait("Stand it on Moon ground.");
                if (count(Lab.TUBE.get()) < 1) return wait("Put in a Core Tube.");
                if (LabData.get(lv.getServer()).bag("drilled").getInt(cell()) >= CORES) return wait("This patch is drilled out. Set the rig up " + CELL + " blocks away.");
                ItemStack core = core(worldPosition.getX(), worldPosition.getZ());
                if (core.isEmpty()) return wait("This server has no such cores yet.");
                return new Run("Drilling a core", 180, List.of(of(Lab.TUBE.get(), 1)), List.of(core));
            }
            case SEISMO -> {
                if (!onGround()) return wait("Stand it on Moon ground.");
                if (crowded(QUAKE_GAP)) return wait("Another station is within " + QUAKE_GAP + " blocks: they hear the same quakes.");
                if (count(Lab.CARTRIDGE.get()) < 1) return wait("Put in a blank Data Cartridge.");
                return new Run("Listening for moonquakes", 900, List.of(of(Lab.CARTRIDGE.get(), 1)), List.of(of(Lab.DATA.get(), 2)));
            }
            case SCOPE -> {
                if (!level.canSeeSky(worldPosition.above(2))) return wait("It needs open sky above it.");
                if (!moon() && (level.isDay() || level.isRaining())) return wait(level.isRaining() ? "Cloud. It waits for clear weather." : "Too bright. It works after dark, or any time on the Moon.");
                if (crowded(SCOPE_GAP)) return wait("Another telescope is within " + SCOPE_GAP + " blocks: they see the same sky.");
                if (count(Lab.CARTRIDGE.get()) < 1) return wait("Put in a blank Data Cartridge.");
                return new Run("Watching the sky", 600, List.of(of(Lab.CARTRIDGE.get(), 1)), List.of(of(Lab.DATA.get(), 1)));
            }
            case PRINTER -> {
                Item dust = Lab.find("moon_regolith_sample");
                boolean ground = onGround();
                if (count(Lab.WATER.get()) < 1) return wait("Put in a Water Canister (an Ice Electrolyser makes them).");
                if (!ground && (dust == null || count(dust) < 4)) return wait("Stand it on Moon ground, or put in 4 Moon Soil Samples.");
                String id = Lab.PRINTS.get(Math.floorMod(print, Lab.PRINTS.size()));
                ItemStack out = of(Lab.find(id), id.endsWith("slab") ? 16 : 8);
                List<ItemStack> eat = new ArrayList<>(List.of(of(Lab.WATER.get(), 1)));
                if (!ground) eat.add(of(dust, 4));
                return new Run("Printing " + out.getHoverName().getString(), 40, eat, List.of(out));
            }
            case ELECTRO -> {
                Item ice = net.indcomplex.moon2.Moon2.ICE.get().asItem(), ox = Lab.find("liquid_oxygen"), gas = Lab.find("liquid_methane");
                if (count(ice) < 4) return wait("Put in 4 Lunar Ice.");
                if (ox == null) return wait("There is no liquid oxygen on this server.");
                Item coal = count(Items.COAL) > 0 ? Items.COAL : count(Items.CHARCOAL) > 0 ? Items.CHARCOAL : null;
                if (coal != null && gas != null) return new Run("Making methane and oxygen", 60, List.of(of(ice, 4), of(coal, 1)), List.of(of(gas, 1), of(ox, 1)));
                return new Run("Splitting ice", 40, List.of(of(ice, 4)), List.of(of(Lab.WATER.get(), 2), of(ox, 1)));
            }
            default -> { return null; }
        }
    }
    private String cell() { return LabData.cell(worldPosition.getX(), worldPosition.getZ(), CELL); }

    void tick() {
        if (!(level instanceof ServerLevel lv) || Math.floorMod(lv.getGameTime() + worldPosition.asLong(), (long) STEP) != 0) return;
        if (!Lab.on()) { lamp(false); return; }
        if (kind() == LabKind.MAST) { lamp(sunny()); return; }
        step(lv, STEP, powered());
    }
    /** so many ticks of work */
    void step(ServerLevel lv, int ticks, boolean power) {
        if (left <= 0) {
            Run r = power ? next(lv) : null;
            if (!power) why = "No power. It needs a finished solar array at your base (within " + BASE_REACH + " blocks) or a Solar Mast within " + MAST_REACH + " blocks.";
            if (r != null && !room(r.gives)) { why = "The tray is full: take the results out."; r = null; }
            if (r == null) { lamp(false); return; }
            for (ItemStack st : r.eats) { take(st); eaten.add(st.copy()); }
            for (ItemStack st : r.gives) made.add(st.copy());
            if (kind() == LabKind.ANALYSER && loose) Soil.count(lv.getServer(), Soil.who(lv.getServer(), owner(), by));
            if (kind() == LabKind.DRILL) {
                LabData d = LabData.get(lv.getServer());
                d.bag("drilled").putInt(cell(), d.bag("drilled").getInt(cell()) + 1);
                d.setDirty();
            }
            left = total = r.seconds * 20;
            what = r.what;
            setChanged();
        }
        lamp(power);
        if (!power) { why = "No power: the work waits."; return; }
        why = "";
        left -= ticks;
        setChanged();
        if (left > 0) return;
        left = 0;
        for (ItemStack st : made) store(st);
        made.clear();
        eaten.clear();
    }
    private void lamp(boolean on) {
        BlockState s = getBlockState();
        if (level != null && s.getValue(LabBlock.LIT) != on) level.setBlock(worldPosition, s.setValue(LabBlock.LIT, on), 2);
    }
    /** broken or replaced: everything in it falls out, also what a half-done run had taken in */
    void spill() {
        if (level == null || level.isClientSide) return;
        for (ItemStack st : empty()) Block.popResource(level, worldPosition, st);
    }
    List<ItemStack> empty() {
        List<ItemStack> all = new ArrayList<>(eaten);
        for (int i = 0; i < items.getSlots(); i++) { ItemStack st = items.getStackInSlot(i); items.setStackInSlot(i, ItemStack.EMPTY); if (!st.isEmpty()) all.add(st); }
        eaten.clear();
        made.clear();
        left = 0;
        return all;
    }

    // ------------------------------------------------------------------ saving
    private static ListTag save(List<ItemStack> all, HolderLookup.Provider reg) { ListTag l = new ListTag(); for (ItemStack st : all) if (!st.isEmpty()) l.add(st.save(reg)); return l; }
    private static void load(List<ItemStack> all, ListTag l, HolderLookup.Provider reg) { all.clear(); for (Tag t : l) ItemStack.parse(reg, t).ifPresent(all::add); }
    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider reg) {
        super.saveAdditional(t, reg);
        t.put("items", items.serializeNBT(reg));
        t.putInt("left", left);
        t.putInt("total", total);
        t.putInt("print", print);
        t.putString("what", what);
        if (!by.isEmpty()) t.putString("by", by);
        t.put("eaten", save(eaten, reg));
        t.put("made", save(made, reg));
    }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider reg) {
        super.loadAdditional(t, reg);
        if (t.contains("items")) items.deserializeNBT(reg, t.getCompound("items"));
        left = t.getInt("left");
        total = t.getInt("total");
        print = t.getInt("print");
        what = t.getString("what");
        by = t.getString("by");
        load(eaten, t.getList("eaten", Tag.TAG_COMPOUND), reg);
        load(made, t.getList("made", Tag.TAG_COMPOUND), reg);
    }
}
