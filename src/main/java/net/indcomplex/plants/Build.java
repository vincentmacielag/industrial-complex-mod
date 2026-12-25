/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.plants;

import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.MachineType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Build {
    private Build() {}

    /** One choice for one slot. Speed multiplies; better / worse are grade odds. */
    public record Part(String id, String slot, String name, float speed, float better, float worse) {}
    public static final String[] SLOTS = {"base", "ways", "screws", "spindle", "drive", "control", "enclosure"};
    static final String[] SLOT_NAMES = {"Base", "Ways", "Ball screws", "Spindle", "Drives", "Control", "Enclosure (optional)"};
    public static final List<Part> PARTS = List.of(
            new Part("welded_machine_base", "base", "rings and chatters", 0.95f, 0, 0.06f),
            new Part("cast_machine_base", "base", "stiff", 1.03f, 0, 0),
            new Part("epoxy_granite_base", "base", "best damping", 1.0f, 0.04f, 0),
            new Part("linear_rail_set", "ways", "fast rapids", 1.03f, 0, 0),
            new Part("box_way_set", "ways", "stiff and damped, slow", 0.95f, 0.03f, 0),
            new Part("rolled_ball_screw_set", "screws", "C7 accuracy", 1.0f, 0, 0.04f),
            new Part("ground_ball_screw_set", "screws", "C5 accuracy", 1.0f, 0.10f, 0),
            new Part("belt_spindle", "spindle", "torque at low rpm", 1.0f, 0, 0),
            new Part("highspeed_spindle", "spindle", "high rpm", 1.10f, 0, 0),
            new Part("stepper_drive_kit", "drive", "open loop, can lose steps", 0.92f, 0, 0.08f),
            new Part("servo_drive_kit", "drive", "closed loop", 1.03f, 0.02f, 0),
            new Part("hobby_control_kit", "control", "breakout board", 0.95f, 0, 0.03f),
            new Part("control_cabinet", "control", "industrial", 1.02f, 0.02f, 0),
            new Part("machine_enclosure", "enclosure", "keeps chips off the ways", 1.02f, 0.02f, 0));

    /** The classes that can be built, and how many of each slot's part each takes. */
    public record Frame(MachineType type, int[] count) {}
    public static final Frame[] FRAMES = {
            new Frame(MachineType.TOOLROOM_LATHE, new int[]{1, 1, 1, 1, 1, 1, 1}),
            new Frame(MachineType.CNC_LATHE, new int[]{2, 2, 1, 1, 1, 1, 2}),
            new Frame(MachineType.CNC_MILL, new int[]{3, 3, 2, 1, 2, 1, 3}),
            new Frame(MachineType.GANG_LATHE, new int[]{3, 2, 2, 2, 2, 1, 3})};

    public static Frame frame(MachineType t) {
        for (Frame f : FRAMES) if (f.type() == t) return f;
        return null;
    }
    static Part part(String id) {
        for (Part p : PARTS) if (p.id().equals(id)) return p;
        return null;
    }
    static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse("indcomplex:" + id)); }
    static String itemName(String id) { return new ItemStack(item(id)).getHoverName().getString(); }

    // ---------- what a build does (spec = part ids joined with ','; "" = a dealer machine) ----------
    public static float speed(String spec) {
        if (spec.isEmpty()) return 1f;
        float s = 1f;
        for (String id : spec.split(",")) { Part p = part(id); if (p != null) s *= p.speed(); }
        return Math.max(0.75f, Math.min(1.2f, s));
    }
    public static float better(String spec) {
        float v = 0;
        if (!spec.isEmpty()) for (String id : spec.split(",")) { Part p = part(id); if (p != null) v += p.better(); }
        return Math.min(0.22f, v);
    }
    public static float worse(String spec) {
        float v = 0;
        if (!spec.isEmpty()) for (String id : spec.split(",")) { Part p = part(id); if (p != null) v += p.worse(); }
        return Math.min(0.25f, v);
    }
    /** What the parts in this machine list for. A built machine never resells for more than this (ListPaid). */
    public static long partsValue(MachineType t, String spec) {
        Frame f = frame(t);
        if (f == null || spec.isEmpty()) return 0;
        long v = 0;
        for (String id : spec.split(",")) {
            Part p = part(id);
            if (p == null) continue;
            for (int i = 0; i < SLOTS.length; i++) if (SLOTS[i].equals(p.slot())) v += f.count()[i] * Prices.base("indcomplex:" + id);
        }
        return Math.max(1, v);
    }

    // ---------- the bench ----------
    public static class Bench extends Block implements EntityBlock {
        private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 14, 16);
        public Bench(Properties p) { super(p); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new BenchBE(pos, state); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }
        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer sp) {
                if (!net.indcomplex.core.Lanes.on("plants")) sp.displayClientMessage(net.minecraft.network.chat.Component.literal("Machine building is switched off on this server."), true);
                else PlantsNet.open(sp, "bench", pos, "");
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
            if (!state.is(newState.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof BenchBE be)
                for (ItemStack s : be.takeAll()) Containers.dropItemStack(level, pos.getX() + .5, pos.getY() + .9, pos.getZ() + .5, s);
            super.onRemove(state, level, pos, newState, moved);
        }
    }

    public static class BenchBE extends BlockEntity {
        /** index into FRAMES */
        int frame;
        /** slot -> the fitted stack */
        final Map<Integer, ItemStack> fitted = new LinkedHashMap<>();
        public BenchBE(BlockPos pos, BlockState state) { super(Plants.BENCH_BE.get(), pos, state); }

        /** Fits the whole count of one part from the player's inventory. Returns "" or why not. */
        public String fit(Player p, String id) {
            Part part = part(id);
            if (part == null) return "";
            int slot = java.util.Arrays.asList(SLOTS).indexOf(part.slot()), need = FRAMES[frame].count()[slot];
            if (fitted.containsKey(slot)) return "That slot is full. Take the part back first.";
            Item it = item(id);
            if (p.getInventory().countItem(it) < need) return "You need " + need + " x " + itemName(id) + " in your inventory.";
            ItemStack held = ItemStack.EMPTY;
            var inv = p.getInventory();
            for (int i = 0, left = need; i < inv.getContainerSize() && left > 0; i++) {
                ItemStack s = inv.getItem(i);
                if (!s.is(it)) continue;
                ItemStack got = s.split(Math.min(left, s.getCount()));
                left -= got.getCount();
                if (held.isEmpty()) held = got; else held.grow(got.getCount());
            }
            fitted.put(slot, held);
            setChanged();
            return "Fitted " + need + " x " + itemName(id) + ".";
        }
        public String takeBack(Player p, int slot) {
            ItemStack s = fitted.remove(slot);
            if (s == null) return "";
            give(p, s);
            setChanged();
            return "Taken back.";
        }
        public String frame(Player p, int i) {
            if (i < 0 || i >= FRAMES.length) return "";
            if (!fitted.isEmpty()) return "Take the fitted parts back before changing the machine class.";
            frame = i;
            setChanged();
            return "";
        }
        public String spec() {
            List<String> ids = new ArrayList<>();
            for (int i = 0; i < SLOTS.length; i++) {
                ItemStack s = fitted.get(i);
                if (s != null) ids.add(BuiltInRegistries.ITEM.getKey(s.getItem()).getPath());
            }
            return String.join(",", ids);
        }
        public boolean complete() {
            for (int i = 0; i < SLOTS.length - 1; i++) if (!fitted.containsKey(i)) return false;   // the enclosure is optional
            return true;
        }
        /** The finished machine (parts used up), or empty when something is missing. */
        public ItemStack assemble() {
            if (!complete()) return ItemStack.EMPTY;
            ItemStack out = new ItemStack(Machines.MACHINE_ITEMS.get(FRAMES[frame].type()).get());
            out.set(Plants.BUILD.get(), spec());
            fitted.clear();
            setChanged();
            return out;
        }
        List<ItemStack> takeAll() {
            List<ItemStack> out = new ArrayList<>(fitted.values());
            fitted.clear();
            return out;
        }
        @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider reg) {
            super.saveAdditional(t, reg);
            t.putInt("frame", frame);
            fitted.forEach((k, v) -> t.put("part" + k, v.save(reg)));
        }
        @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider reg) {
            super.loadAdditional(t, reg);
            frame = Math.max(0, Math.min(FRAMES.length - 1, t.getInt("frame")));
            fitted.clear();
            for (int i = 0; i < SLOTS.length; i++)
                if (t.contains("part" + i)) {
                    int slot = i;
                    ItemStack.parse(reg, t.getCompound("part" + i)).ifPresent(s -> fitted.put(slot, s));
                }
        }
    }

    static void give(Player p, ItemStack s) {
        if (!p.getInventory().add(s) || !s.isEmpty()) p.drop(s, false);
    }

    static final PlantsNet.Handler MENU = new PlantsNet.Handler() {
        @Override public PlantsNet.Menu menu(ServerPlayer p, BlockPos pos) {
            if (!(p.level().getBlockEntity(pos) instanceof BenchBE be) || !Hooks.canBuild.can(p, pos)) return null;
            Frame f = FRAMES[be.frame];
            var m = new PlantsNet.Menu("Machine Build Bench");
            for (int i = 0; i < FRAMES.length; i++)
                m.row("Build a " + FRAMES[i].type().display + " (dealer $" + String.format("%,d", FRAMES[i].type().price) + ")", "frame:" + i, i == be.frame ? "Chosen" : "Choose", i != be.frame);
            String spec = be.spec();
            m.text(String.format("Fitted so far: speed x%.2f, better grade +%d%%, worse grade +%d%%", speed(spec), Math.round(better(spec) * 100), Math.round(worse(spec) * 100)));
            m.row(be.complete() ? "Ready. It keeps these parts for life." : "Fit one part in every slot (enclosure optional).", "assemble", "Assemble", be.complete());
            for (int i = 0; i < SLOTS.length; i++) {
                ItemStack s = be.fitted.get(i);
                if (s != null) { m.row(SLOT_NAMES[i] + ": " + s.getCount() + " x " + s.getHoverName().getString(), "take:" + i, "Take back", true); continue; }
                m.text(SLOT_NAMES[i] + ": needs " + f.count()[i] + " of one of these");
                for (Part part : PARTS) if (part.slot().equals(SLOTS[i]))
                    m.row("  " + itemName(part.id()) + " - " + part.name() + " (have " + p.getInventory().countItem(item(part.id())) + ")",
                            "fit:" + part.id(), "Fit", p.getInventory().countItem(item(part.id())) >= f.count()[i]);
            }
            return m;
        }
        @Override public String act(ServerPlayer p, BlockPos pos, String action) {
            if (!(p.level().getBlockEntity(pos) instanceof BenchBE be) || !Hooks.canBuild.can(p, pos)) return "This bench is not yours.";
            String arg = action.substring(action.indexOf(':') + 1);
            if (action.startsWith("frame:")) return be.frame(p, parse(arg));
            if (action.startsWith("fit:")) return be.fit(p, arg);
            if (action.startsWith("take:")) return be.takeBack(p, parse(arg));
            if (action.equals("assemble")) {
                ItemStack out = be.assemble();
                if (out.isEmpty()) return "Some parts are still missing.";
                String name = out.getHoverName().getString();
                give(p, out);
                return "Built a " + name + ". Place it like any machine.";
            }
            return "";
        }
    };
    static int parse(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return -1; }
    }
}
