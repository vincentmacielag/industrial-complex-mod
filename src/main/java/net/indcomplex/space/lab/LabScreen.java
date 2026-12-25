/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.lab;

import net.indcomplex.moonbase.BaseNet;
import net.indcomplex.moonbase.Moonbase;
import net.indcomplex.space.OwnerKey;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/** What a lab machine shows and its buttons. It uses the screen and the packets of the base console. */
public final class LabScreen {
    private LabScreen() {}

    /** who may use it: the members of the base it stands at, on Earth the members of the claim; on free ground anybody */
    static String refuse(ServerPlayer p, LabBE be) {
        if (!Lab.on()) return Lab.OFF;
        if (p.blockPosition().distSqr(be.getBlockPos()) > 100) return "Stand closer to it.";
        String owner = be.owner();
        return owner.isEmpty() || OwnerKey.isMember(owner, p.getUUID()) || p.hasPermissions(2) ? null : "That belongs to " + OwnerKey.name(p.server, owner) + ".";
    }
    private static void say(ServerPlayer p, String s) { p.displayClientMessage(Component.literal(s), true); }

    static void feed(ServerPlayer p, LabBE be, ItemStack held) {
        String no = refuse(p, be);
        if (no != null) { say(p, no); return; }
        int before = held.getCount();
        ItemStack rest = be.put(held, false);
        int n = before - rest.getCount();
        if (n == 0) { say(p, "It is full."); return; }
        held.shrink(n);
        say(p, "Put in " + n + ".");
    }

    /** true = the block there is a lab machine and this took the button */
    public static boolean act(ServerPlayer p, BlockPos pos, String act, String arg) {
        if (!p.level().isLoaded(pos) || !(p.level().getBlockEntity(pos) instanceof LabBE be)) return false;
        String no = refuse(p, be), said = "";
        if (no != null) { say(p, no); return true; }
        switch (act) {
            case "lab_in" -> {
                int n = 0;
                for (int i = 0; i < p.getInventory().items.size(); i++) {
                    ItemStack st = p.getInventory().items.get(i);
                    if (st.isEmpty() || !LabBE.accepts(be.kind(), st)) continue;
                    int had = st.getCount();
                    st.setCount(be.put(st, false).getCount());
                    n += had - st.getCount();
                }
                said = n == 0 ? "You carry nothing that fits, or it is full." : "Put in " + n + ".";
            }
            case "lab_out", "lab_empty" -> {
                int n = 0, from = act.equals("lab_out") && be.kind() != LabKind.FREEZER ? LabBE.IN : 0, to = act.equals("lab_out") ? be.items.getSlots() : be.inSlots();
                for (int i = from; i < to; i++) {
                    ItemStack st = be.items.getStackInSlot(i).copy();
                    if (st.isEmpty()) continue;
                    int had = st.getCount();
                    p.getInventory().add(st);   // what does not fit in the pockets stays in the machine
                    be.items.setStackInSlot(i, st.isEmpty() ? ItemStack.EMPTY : st);
                    n += had - st.getCount();
                }
                said = n == 0 ? "Nothing to take, or your pockets are full." : "You take " + n + ".";
            }
            case "lab_print" -> { be.print = Math.floorMod(be.print + 1, Lab.PRINTS.size()); be.setChanged(); }
            default -> { }
        }
        open(p, be, said);
        return true;
    }

    private static CompoundTag line(ListTag out, String text, String... buttons) {
        CompoundTag t = new CompoundTag();
        t.putString("t", text);
        ListTag bs = new ListTag();
        for (int i = 0; i + 1 < buttons.length; i += 2) { CompoundTag b = new CompoundTag(); b.putString("l", buttons[i]); b.putString("a", buttons[i + 1]); b.putString("g", ""); bs.add(b); }
        t.put("b", bs);
        out.add(t);
        return t;
    }
    private static void head(ListTag out, String text) { line(out, text).putBoolean("h", true); }

    static void open(ServerPlayer p, LabBE be, String said) {
        String no = refuse(p, be);
        if (no != null) { say(p, no); return; }
        CompoundTag v = new CompoundTag();
        v.putString("title", be.kind().title);
        v.putString("said", said);
        v.put("lines", lines(p, be));
        PacketDistributor.sendToPlayer(p, new BaseNet.View(be.getBlockPos(), v));
    }
    static ListTag lines(ServerPlayer p, LabBE be) {
        LabKind k = be.kind();
        ListTag out = new ListTag();
        line(out, k.about);
        if (k == LabKind.MAST) { line(out, be.sunny() ? "In the sun: power is on." : "No sun here: it needs open sky" + (p.level().dimension() == Moonbase.MOON ? "." : " and clear daylight.")); return out; }
        boolean cold = k == LabKind.FREEZER;
        if (!cold) {
            // look again now, so the text fits what was just put in
            if (be.left <= 0) { if (be.powered()) preview(p, be); else be.why = "No power. Build a solar array at your base, or set up a Solar Mast within " + LabBE.MAST_REACH + " blocks."; }
            head(out, "Work");
            if (be.left > 0) {
                int s = (be.left + 19) / 20;
                CompoundTag t = line(out, be.what + ": " + (s >= 60 ? s / 60 + " min " : "") + s % 60 + " s left" + (be.powered() ? "" : " (no power, waiting)"));
                t.putInt("bar", be.total <= 0 ? 0 : 100 - be.left * 100 / be.total);
            } else line(out, be.why.isEmpty() ? "Ready, it starts in a moment." : be.why);
            if (k == LabKind.PRINTER) line(out, "Prints: " + new ItemStack(Lab.find(Lab.PRINTS.get(Math.floorMod(be.print, Lab.PRINTS.size())))).getHoverName().getString(), "Change", "lab_print");
        }
        head(out, cold ? "Samples in the cold" : "Loaded");
        int n = list(out, be, 0, be.inSlots());
        if (n == 0) line(out, "Empty.");
        line(out, "", "Put in from pockets", "lab_in", "Take out", cold ? "lab_out" : "lab_empty");
        if (!cold) {
            head(out, "Tray");
            if (list(out, be, LabBE.IN, LabBE.SLOTS) == 0) line(out, "Nothing finished yet."); else line(out, "", "Take results", "lab_out");
        }
        return out;
    }
    /** only looks: a freezer pull happens in the real step */
    private static void preview(ServerPlayer p, LabBE be) {
        if (be.kind() != LabKind.ANALYSER) be.next(p.serverLevel());
    }
    private static int list(ListTag out, LabBE be, int from, int to) {
        int n = 0;
        for (int i = from; i < to; i++) {
            ItemStack st = be.items.getStackInSlot(i);
            if (st.isEmpty()) continue;
            line(out, st.getCount() + " x " + st.getHoverName().getString()).putString("i", BuiltInRegistries.ITEM.getKey(st.getItem()).toString());
            n++;
        }
        return n;
    }
}
