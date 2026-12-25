/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.datacenter;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The one place a racked server, a rack's switch or a console's uplink cable exists. DcData only keeps the counts, so that racks
 * go on earning while their chunk is not loaded; it is rewritten from here on every change and on load.
 */
public class DcBE extends BlockEntity implements net.minecraft.world.Container {
    public static final int SERVERS = 6, SWITCH = 6, CABLE = 0, CABLES_NEEDED = 8;
    private final NonNullList<ItemStack> items = NonNullList.withSize(7, ItemStack.EMPTY);

    public DcBE(BlockPos pos, BlockState state) { super(DataCenter.BE.get(), pos, state); }

    public DcBlock.Kind kind() { return ((DcBlock) getBlockState().getBlock()).kind; }

    private static boolean is(ItemStack s, String id) { var i = DataCenter.ITEMS.get(id); return i != null && !s.isEmpty() && s.is(i.get()); }
    static boolean server(ItemStack s) { return is(s, "compute_server") || is(s, "storage_server") || is(s, "ai_server"); }

    /** Working (not broken) servers of this kind. */
    public int working(String id) {
        int n = 0;
        for (ItemStack s : items) if (is(s, id) && !Wear.broken(s)) n += s.getCount();
        return n;
    }

    private int down(boolean aiOnly) {
        int n = 0;
        for (ItemStack s : items) if (server(s) && Wear.broken(s) && (!aiOnly || is(s, "ai_server"))) n++;
        return n;
    }

    /** Puts the work done since the last time onto the servers in this rack. */
    void settle() {
        if (!(level instanceof ServerLevel sl) || kind() != DcBlock.Kind.RACK) return;
        DcData d = DcData.get(sl.getServer());
        int ticks = d.worked.getOrDefault(worldPosition.asLong(), 0), days = ticks / Wear.DAY;
        if (days <= 0) return;
        d.worked.put(worldPosition.asLong(), ticks - days * Wear.DAY);
        d.setDirty();
        for (ItemStack s : items) if (server(s)) Wear.work(s, days, sl.random);
        changed();
    }

    /** A drive or power supply mends one broken server; a service kit restores the most worn one. */
    private boolean mend(ServerPlayer p, ItemStack held) {
        boolean part = is(held, "storage_drive") || is(held, "power_supply"), kit = is(held, "server_service_kit");
        if (!part && !kit) return false;
        ItemStack worst = ItemStack.EMPTY;
        for (ItemStack s : items) {
            if (!server(s) || (part ? !Wear.broken(s) : Wear.condition(s) >= Wear.NEW)) continue;
            if (worst.isEmpty() || Wear.condition(s) < Wear.condition(worst)) worst = s;
        }
        if (worst.isEmpty()) { say(p, part ? "nothing_broken" : "nothing_worn"); return true; }
        if (part) Wear.set(worst, Math.max(Wear.condition(worst), Wear.FAILS_BELOW), false);
        else Wear.set(worst, Wear.condition(worst) + Wear.KIT, Wear.broken(worst));
        held.shrink(1);
        changed();
        say(p, part ? "mended" : "serviced", Wear.condition(worst));
        return true;
    }

    public boolean accepts(ItemStack s) {
        return switch (kind()) {
            case RACK -> server(s) || is(s, "network_switch") || is(s, "storage_drive") || is(s, "power_supply") || is(s, "server_service_kit");
            case CONSOLE -> is(s, "fiber_cable");
            case COOLER, UPS, CHILLER -> false;
        };
    }

    public int count(String id) {
        int n = 0;
        for (ItemStack s : items) if (is(s, id)) n += s.getCount();
        return n;
    }

    private static void say(ServerPlayer p, String key, Object... args) { p.displayClientMessage(Component.translatable("dc.indcomplex." + key, args), false); }

    /** A line for each server in the rack: how worn it is. */
    void condition(ServerPlayer p) {
        for (int i = 0; i < SERVERS; i++) {
            ItemStack s = items.get(i);
            if (!s.isEmpty()) say(p, Wear.broken(s) ? "slot_broken" : "slot", i + 1, s.getHoverName(), Wear.condition(s));
        }
    }

    public void insert(ServerPlayer p, ItemStack held) {
        ServerLevel lv = (ServerLevel) level;
        if (!Hosting.mayUse(lv, worldPosition, p.getUUID())) { say(p, "not_yours"); return; }
        if (kind() == DcBlock.Kind.CONSOLE) {
            int have = items.get(CABLE).getCount(), take = Math.min(held.getCount(), CABLES_NEEDED - have);
            if (take <= 0) { say(p, "uplink_done"); return; }
            if (have == 0) items.set(CABLE, held.copyWithCount(take)); else items.get(CABLE).grow(take);
            held.shrink(take);
            changed();
            say(p, "uplink", have + take, CABLES_NEEDED);
            return;
        }
        settle();
        if (mend(p, held)) return;
        if (is(held, "network_switch")) {
            if (!items.get(SWITCH).isEmpty()) { say(p, "switch_there"); return; }
            items.set(SWITCH, held.split(1));
            changed();
            say(p, "switch_in");
            return;
        }
        int slot = -1;
        for (int i = 0; i < SERVERS; i++) if (items.get(i).isEmpty()) { slot = i; break; }
        if (slot < 0) { say(p, "rack_full"); return; }
        int racked = Hosting.racked(lv, worldPosition, false);
        if (racked >= Hosting.MAX_SERVERS) { say(p, "cap_full", Hosting.MAX_SERVERS); return; }
        if (is(held, "ai_server") && Hosting.racked(lv, worldPosition, true) >= Hosting.MAX_AI) { say(p, "ai_full", Hosting.MAX_AI); return; }
        items.set(slot, held.split(1));
        changed();
        say(p, "server_in", racked + 1, Hosting.MAX_SERVERS);
        if (racked + 1 == Hosting.MAX_SERVERS) say(p, "cap_reached", Hosting.MAX_SERVERS);
    }

    /** Sneak and right click with an empty hand: the last server comes out first, then the switch or the cable. */
    public void takeOut(ServerPlayer p) {
        if (!Hosting.mayUse((ServerLevel) level, worldPosition, p.getUUID())) { say(p, "not_yours"); return; }
        settle();
        int[] order = kind() == DcBlock.Kind.RACK ? new int[]{5, 4, 3, 2, 1, 0, SWITCH} : new int[]{CABLE};
        for (int slot : order) {
            ItemStack s = items.get(slot);
            if (s.isEmpty()) continue;
            items.set(slot, ItemStack.EMPTY);
            changed();
            p.getInventory().add(s);
            if (!s.isEmpty()) p.drop(s, false);   // add() can take only a part of a stack: the rest must not vanish
            return;
        }
        say(p, "empty");
    }

    public void dropAll() {
        settle();
        for (int i = 0; i < items.size(); i++) {
            ItemStack s = items.get(i);
            if (s.isEmpty()) continue;
            items.set(i, ItemStack.EMPTY);
            Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), s);
        }
        setChanged();
    }

    /** 040 parity2: how many of this item still fit in here (a switch, cable, servers under the owner's limit). */
    int room(String id) {
        ServerLevel lv = (ServerLevel) level;
        if (kind() == DcBlock.Kind.CONSOLE) return id.equals("fiber_cable") ? CABLES_NEEDED - count(id) : 0;
        if (kind() != DcBlock.Kind.RACK) return 0;
        if (id.equals("network_switch")) return items.get(SWITCH).isEmpty() ? 1 : 0;
        if (!id.endsWith("_server")) return 0;
        int n = 0;
        for (int i = 0; i < SERVERS; i++) if (items.get(i).isEmpty()) n++;
        n = Math.min(n, Hosting.MAX_SERVERS - Hosting.racked(lv, worldPosition, false));
        return Math.max(0, id.equals("ai_server") ? Math.min(n, Hosting.MAX_AI - Hosting.racked(lv, worldPosition, true)) : n);
    }

    /** Fits n of them, already paid; n is not more than room(). */
    void fit(String id, int n) {
        var item = DataCenter.ITEMS.get(id).get();
        if (kind() == DcBlock.Kind.CONSOLE) items.set(CABLE, new ItemStack(item, count(id) + n));
        else if (id.equals("network_switch")) items.set(SWITCH, new ItemStack(item));
        else {
            settle();
            for (int i = 0; i < SERVERS && n > 0; i++) if (items.get(i).isEmpty()) { items.set(i, new ItemStack(item)); n--; }
        }
        changed();
    }

    /** Mends up to n broken servers with parts already paid. */
    void repair(int n) {
        for (ItemStack s : items) if (n > 0 && server(s) && Wear.broken(s)) { Wear.set(s, Math.max(Wear.condition(s), Wear.FAILS_BELOW), false); n--; }
        changed();
    }
    int broken() { settle(); return down(false); }

    /** A hired technician mended a server in here: save and show it. */
    void mended() { changed(); }

    private void changed() { setChanged(); sync(); }

    private void sync() {
        if (level instanceof ServerLevel sl) DcData.get(sl.getServer()).put(sl, worldPosition, kind(), working("compute_server"), working("storage_server"), working("ai_server"), down(false), down(true),
                kind() == DcBlock.Kind.RACK && count("network_switch") > 0, kind() == DcBlock.Kind.CONSOLE && count("fiber_cable") >= CABLES_NEEDED);
    }

    @Override public void onLoad() { super.onLoad(); sync(); }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        ContainerHelper.saveAllItems(tag, items, reg);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        items.clear();
        ContainerHelper.loadAllItems(tag, items, reg);
    }

    // A container in name only: a lot sale, the town and the world swap see that something is inside and warn or keep off.
    // It has no slots, so no hopper, robot or worker can take from it or put into it.
    @Override public boolean isEmpty() { return items.stream().allMatch(ItemStack::isEmpty); }
    @Override public int getContainerSize() { return 0; }
    @Override public ItemStack getItem(int slot) { return ItemStack.EMPTY; }
    @Override public ItemStack removeItem(int slot, int n) { return ItemStack.EMPTY; }
    @Override public ItemStack removeItemNoUpdate(int slot) { return ItemStack.EMPTY; }
    @Override public void setItem(int slot, ItemStack s) {}
    @Override public boolean stillValid(net.minecraft.world.entity.player.Player p) { return false; }
    @Override public void clearContent() {}
}
