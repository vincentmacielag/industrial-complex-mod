/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.science;

import net.indcomplex.business.Business;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.moonbase.Base;
import net.indcomplex.space.OwnerKey;
import net.indcomplex.space.lab.Lab;
import net.indcomplex.space.moon.MoonTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Hired explorers and the unmanned rover: sent from a Moon base to one region, back after some minutes with samples for the base
 * store while the owner does something else. One team and one rover per person at a time. Saved in the science records:
 * trips/{owner} = [{kind, region, left, by, goods}]; goods is set when they are back and shrinks as it goes into the store.
 */
final class Trips {
    private Trips() {}

    static final int TEAM = 0, ROVER = 1;
    static final int[] MINUTES = {12, 20};
    static final Contract.Area[] REGION = {Contract.Area.HIGHLANDS, Contract.Area.MARIA, Contract.Area.POLAR, Contract.Area.FAR};
    static final String[] NAME = {"the highlands", "the dark plains", "the polar shade", "the far side"};
    /** what a team costs; more than their samples sell for, so sending them pays through the laboratory and missions */
    static final long[] FEE = {300, 900, 1_800, 1_300};
    private static final String[] BRING = {"12 moon rocks and 8 soil samples, sometimes a crystal", "5 basalt cores", "4 ice cores", "3 basalt cores, often a meteorite fragment"};
    static final String RIG = "rover_science_rig", BATTERY = "battery_pack";

    static ListTag of(MinecraftServer s, String owner) { return Book.list(Book.map(Book.root(s), "trips"), owner); }
    /** already out: counted over everything this person owns */
    static boolean out(MinecraftServer s, String owner, int kind) {
        CompoundTag all = Book.map(Book.root(s), "trips");
        String me = OwnerKey.person(s, owner);
        for (String k : all.getAllKeys()) if (OwnerKey.person(s, k).equals(me))
            for (Tag t : all.getList(k, Tag.TAG_COMPOUND)) if (((CompoundTag) t).getInt("kind") == kind) return true;
        return false;
    }
    /** "" = can be sent */
    static String refuse(ServerPlayer p, String owner, int kind, int region) {
        MinecraftServer s = p.server;
        if (!Science.on()) return Science.OFF;
        if (!Book.usable(s)) return "The space records could not be read; the server log says why.";
        if (kind < 0 || kind > 1 || region < 0 || region >= REGION.length) return "There is no such trip.";
        if (!OwnerKey.isMember(owner, p.getUUID())) return "Only members can send somebody for " + OwnerKey.name(s, owner) + ".";
        if (!Base.owners(s).contains(owner) || !Base.powered(Base.record(s, owner))) return "It needs a Moon base with a finished solar array.";
        if (out(s, owner, kind)) return kind == TEAM ? "Your team is still out." : "Your rover is still out.";
        if (kind == ROVER) {
            CompoundTag b = Base.record(s, owner);
            if (Base.stored(b, Science.item(RIG)) < 1) return "Put a Rover Science Rig in the base store (it comes back).";
            if (Base.stored(b, Science.item(BATTERY)) < 1) return "Put a Battery Pack in the base store (it is used up).";
        }
        return "";
    }
    static String send(ServerPlayer p, String owner, int id) {
        MinecraftServer s = p.server;
        int kind = id / 10, region = id % 10;
        String no = refuse(p, owner, kind, region);
        if (!no.isEmpty()) return no;
        CompoundTag b = Base.record(s, owner);
        if (kind == TEAM) {
            if (!Bank.charge(p, FEE[region], "Moon explorers")) return "You can't pay " + Money.fmt(FEE[region]) + ".";
        } else {
            Base.draw(b, Science.item(RIG), 1, s);
            Base.draw(b, Science.item(BATTERY), 1, s);
            Base.changed(s);
        }
        CompoundTag t = new CompoundTag();
        t.putInt("kind", kind);
        t.putInt("region", region);
        t.putInt("left", MINUTES[kind] * 1200);
        t.putUUID("by", p.getUUID());
        of(s, owner).add(t);
        Book.dirty(s);
        ServerLevel moon = s.getLevel(MoonTravel.MOON);
        if (kind == TEAM && moon != null) Suits.walkOff(moon, Base.site(b), new double[] {0.6, 2.4, -Math.PI / 2, 0}[region]);
        return "";
    }

    /** what they found; the rover brings about half and its science rig back */
    static ListTag goods(int kind, int region, RandomSource r) {
        ListTag l = new ListTag();
        int part = kind == TEAM ? 1 : 2;
        switch (REGION[region]) {
            case HIGHLANDS -> { add(l, Samples.ROCK_ID, 12 / part); add(l, Samples.SOIL_ID, 8 / part); if (r.nextInt(4 * part) == 0) add(l, "moon_crystal", 1); }
            case MARIA -> add(l, Samples.BASALT_ID, kind == TEAM ? 5 : 3);
            case POLAR -> add(l, Samples.ICE_ID, 4 / part);
            default -> { add(l, Samples.BASALT_ID, kind == TEAM ? 3 : 2); if (r.nextInt(2 * part) == 0) add(l, Samples.METEOR_ID, 1); }
        }
        if (kind == ROVER) add(l, RIG, 1);
        return l;
    }
    private static void add(ListTag l, String id, int n) {
        CompoundTag c = new CompoundTag();
        c.putString("id", id);
        c.putInt("n", n);
        l.add(c);
    }

    /** every 100 ticks: the clock runs while a member is online; back home the goods wait until there is room */
    static void slow(MinecraftServer s, int ticks) {
        CompoundTag all = Book.root(s).getCompound("trips");
        if (all.isEmpty()) return;
        for (String owner : new ArrayList<>(all.getAllKeys())) {
            ListTag l = all.getList(owner, Tag.TAG_COMPOUND);
            if (l.isEmpty()) { all.remove(owner); Book.dirty(s); continue; }
            boolean closed = OwnerKey.isBiz(owner) && Business.nameOf(OwnerKey.bizId(owner)) == null;
            for (Tag x : new ArrayList<>(l)) {
                CompoundTag t = (CompoundTag) x;
                ServerPlayer by = s.getPlayerList().getPlayer(t.getUUID("by"));
                List<ServerPlayer> here = closed ? by == null ? List.of() : List.of(by) : OwnerKey.online(s, owner);
                if (here.isEmpty()) continue;
                ServerPlayer to = here.get(0);
                if (!closed && !Base.owners(s).contains(owner)) {       // no store any more: only who sent them, or the owner, takes the goods
                    String boss = OwnerKey.person(s, owner);
                    to = by != null && here.contains(by) ? by : here.stream().filter(p -> boss.equals("p:" + p.getUUID())).findFirst().orElse(null);
                    if (to == null) continue;
                }
                if (step(s, owner, t, ticks, to, closed)) l.remove(t);
                Book.dirty(s);
            }
        }
    }
    /** true = done: everything has been handed over */
    static boolean step(MinecraftServer s, String owner, CompoundTag t, int ticks, ServerPlayer p, boolean closed) {
        int kind = t.getInt("kind"), region = t.getInt("region");
        if (!t.contains("goods")) {
            t.putInt("left", t.getInt("left") - ticks);
            if (t.getInt("left") > 0) return false;
            RandomSource r = s.overworld().random;
            t.put("goods", goods(kind, region, r));
            CompoundTag tip = r.nextInt(kind == TEAM ? 5 : 10) < 2 ? Places.unknown(p) : null;
            Book.tell(s, owner, (kind == TEAM ? "Your explorers are back from " : "Your rover is back from ") + NAME[region] + "." + (tip == null ? "" : " They saw something they could not reach, "
                    + MoonRegions.where(tip.getInt("x"), tip.getInt("z")) + "."));
        }
        boolean home = !closed && Base.owners(s).contains(owner);
        ListTag goods = t.getList("goods", Tag.TAG_COMPOUND);
        StringBuilder in = new StringBuilder();
        for (Tag x : new ArrayList<>(goods)) {
            CompoundTag g = (CompoundTag) x;
            int n = g.getInt("n");
            ItemStack st = new ItemStack(Science.item(g.getString("id")), n);
            if (home) Base.stash(Base.record(s, owner), st, s);
            else { Explore.give(p, g.getString("id"), n); st = ItemStack.EMPTY; }       // the base or the company is gone: whoever is there has it
            int left = st.isEmpty() ? 0 : st.getCount();
            if (left < n) in.append(in.isEmpty() ? "" : ", ").append(n - left).append(" ").append(Science.words(g.getString("id")));
            if (left == 0) goods.remove(g); else g.putInt("n", left);
        }
        if (home) Base.changed(s);
        if (!in.isEmpty()) Book.tell(s, owner, (home ? "In the base store: " : "Handed to " + p.getGameProfile().getName() + ": ") + in + ".");
        if (!goods.isEmpty() && !t.getBoolean("full")) { t.putBoolean("full", true); Book.tell(s, owner, "The base store is full: the rest waits outside until there is room."); }
        return goods.isEmpty();
    }

    /** rows for the screen: who is out, then what can be sent */
    static ListTag rows(ServerPlayer p, String owner) {
        ListTag l = new ListTag();
        MinecraftServer s = p.server;
        for (Tag x : of(s, owner)) {
            CompoundTag t = (CompoundTag) x, o = new CompoundTag();
            o.putInt("id", -1);
            o.putString("title", (t.getInt("kind") == TEAM ? "Explorers in " : "Rover in ").replace("in ", "sent to ") + NAME[t.getInt("region")]);
            o.putString("text", t.contains("goods") ? "Back. The base store is full: make room and they unload the rest." : (t.getInt("left") + 1199) / 1200 + " min left. The clock runs while one of you is online.");
            l.add(o);
        }
        for (int kind = 0; kind < 2; kind++) for (int i = 0; i < REGION.length; i++) {
            CompoundTag o = new CompoundTag();
            o.putInt("id", kind * 10 + i);
            o.putString("title", (kind == TEAM ? "Hire explorers: " : "Send the rover: ") + NAME[i]);
            o.putString("pay", kind == TEAM ? Money.fmt(FEE[i]) : "1 Battery Pack");
            o.putString("time", MINUTES[kind] + " min");
            o.putString("text", kind == TEAM ? "Bring back " + BRING[i] + "." : "Goes alone with your Rover Science Rig and brings about half of that. The rig comes back.");
            o.putString("no", refuse(p, owner, kind, i));
            l.add(o);
        }
        return l;
    }
}
