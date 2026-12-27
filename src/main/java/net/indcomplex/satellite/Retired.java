/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.satellite;

import net.indcomplex.IndComplex;
import net.indcomplex.defense.DefItems;
import net.indcomplex.defense.Defense;
import net.indcomplex.core.Hooks;
import net.indcomplex.defense.LaunchPadBlockEntity;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.MachineType;
import net.indcomplex.manage.Crew;
import net.indcomplex.npclaunch.Company;
import net.indcomplex.estate.Estate;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.Ship;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class Retired {
    private Retired() {}

    public static final String ROCKET = "indcomplex:orbital_rocket", PAD = "indcomplex:launch_pad", INSTEAD = "indcomplex:comms_satellite";
    private static final int EVERY = 100;

    static void init() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (e.getServer().getTickCount() % EVERY == 0) sweep(e.getServer());
        });
        // an old pad set down by hand is a new one, also where one was paid before
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> {
            if (e.getLevel() instanceof ServerLevel l && e.getPlacedBlock().is(Defense.PAD_BLOCK.get())) {
                Data d = Data.get(l.getServer());
                if (d.pads.remove(key(l, e.getPos()))) d.setDirty();
            }
        });
    }

    public static boolean is(String item) { return ROCKET.equals(item) || PAD.equals(item); }
    public static boolean is(ItemStack s) { return s.is(DefItems.ORBITAL_ROCKET.get()) || s.is(Defense.PAD_BLOCK.get().asItem()); }

    /** What one is worth: its price, or what the best dealer pays today if that is more. */
    public static long value(MinecraftServer s, String item) {
        long v = Math.max(Prices.base(item), Math.round(Prices.topBid(item, Bank.now(s) / ContractBoard.DAY)));
        return PAD.equals(item) ? Math.max(v, MachineType.LAUNCH_PAD.price) : v;
    }
    private static String name(String item) { return PAD.equals(item) ? "Launch Pad" : "Orbital Rocket"; }

    static void sweep(MinecraftServer s) {
        for (ServerPlayer p : s.getPlayerList().getPlayers()) bag(p);
        board(s);
        orders(s);
    }

    static void bag(ServerPlayer p) {
        MinecraftServer s = p.server;
        int rockets = 0, pads = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (st.isEmpty() || !is(st)) continue;
            if (st.is(DefItems.ORBITAL_ROCKET.get())) rockets += st.getCount(); else pads += st.getCount();
            p.getInventory().setItem(i, ItemStack.EMPTY);
        }
        if (rockets + pads > 0) {
            long pay = rockets * value(s, ROCKET) + pads * value(s, PAD);
            Bank.pay(s, p.getUUID(), pay, "Old rocket gear bought back");
            Bank.tell(s, p.getUUID(), (rockets > 0 ? rockets + "x Orbital Rocket" : "") + (rockets > 0 && pads > 0 ? " and " : "") + (pads > 0 ? pads + "x Launch Pad" : "")
                    + " bought back for " + Money.fmt(pay) + ", the full value. They are not used any more: satellites fly on a Heron from a Launch Mount now.", true);
        }
        Data d = Data.get(s);
        List<ItemStack> got = d.waiting.remove(p.getUUID());
        if (got != null) { d.setDirty(); for (ItemStack st : got) Bank.give(p, st); }
    }

    /** Market offers are paid out; orders become orders for a satellite, with the same pay and a fresh deadline. */
    static void board(MinecraftServer s) {
        ContractBoard b = ContractBoard.get(s);
        for (var l : List.copyOf(b.listings)) if (is(l.stack)) {
            String item = Prices.idOf(l.stack.getItem());
            long pay = value(s, item) * l.stack.getCount();
            b.listings.remove(l);
            b.setDirty();
            Bank.pay(s, l.seller, pay, "Old rocket gear bought back");
            Bank.tell(s, l.seller, "Your market offer of " + l.stack.getCount() + "x " + name(item) + " was bought back for " + Money.fmt(pay) + ", the full value. They are not used any more.", true);
        }
        long now = Bank.now(s);
        launches(s, b, now);
        for (var c : b.contracts) if (c.item.equals(ROCKET) && !Ship.inTransit(s, c.id)   /* its rocket is on the way: it is paid as agreed */ && (c.state == ContractBoard.S_BIDDING || c.state == ContractBoard.S_AWARDED)) {
            boolean won = c.state == ContractBoard.S_AWARDED && c.winner != null;
            c.item = INSTEAD; c.kind = ContractBoard.BID; c.minGrade = -1;
            c.excused.addAll(c.bids.keySet());
            if (won) {
                c.excused.add(c.winner);
                c.deliverBy = Math.max(c.deliverBy, now + 3 * ContractBoard.DAY);
                gift(s, c.winner, new ItemStack(DefItems.COMMS_SAT.get(), Math.max(1, c.qty - c.delivered)));
                Bank.tell(s, c.winner, "Contract #" + c.id + ": Orbital Rockets are not used any more. It now asks for a Comms Satellite, for the same " + Money.fmt(c.winBid)
                        + ". You were given one, free. Hand it in for your pay.", true);
            } else for (UUID u : c.bids.keySet()) Bank.tell(s, u, "Contract #" + c.id + " you bid on now asks for a Comms Satellite instead of an Orbital Rocket. The pay is the same. If you win and do not deliver, it costs no reputation.", false);
            b.setDirty();
        }
    }

    /**
     * Once per world: launch orders for a satellite taken while the old pad could still fly them. A won one may now be handed in
     * (or flown, as before) for the same pay; nobody who took or bid on one loses reputation.
     */
    private static void launches(MinecraftServer s, ContractBoard b, long now) {
        Data d = Data.get(s);
        if (d.began) return;
        d.began = true;
        d.setDirty();
        for (var c : b.contracts) if (c.kind == ContractBoard.ORBITAL && Satellites.is(Prices.path(c.item))) {
            if (c.state != ContractBoard.S_BIDDING && c.state != ContractBoard.S_AWARDED) continue;
            c.excused.addAll(c.bids.keySet());
            if (c.state == ContractBoard.S_AWARDED && c.winner != null) {
                c.excused.add(c.winner);
                c.kind = ContractBoard.BID;
                c.deliverBy = Math.max(c.deliverBy, now + 3 * ContractBoard.DAY);
                d.handIn.add(c.id);
                Bank.tell(s, c.winner, "Contract #" + c.id + ": the old Launch Pad is gone, so this " + Prices.nice(c.item) + " may simply be handed in for the same " + Money.fmt(c.winBid)
                        + ". Flying it on a Heron counts too. You have 3 days, and it costs no reputation if you cannot.", true);
            }
            b.setDirty();
        }
    }
    /** A launch order that may be handed in since the old pad went. */
    public static boolean handIn(MinecraftServer s, int contract) { return Data.get(s).handIn.contains(contract); }

    /** Robot and crew orders for a rocket stop; what was made for it stays where it is. */
    static void orders(MinecraftServer s) {
        OrderManager m = OrderManager.get(s);
        for (Order o : m.openOrders()) if (is(o.item)) {
            m.cancel(o.id);
            Bank.tell(s, o.owner, "Order #" + o.id + " stopped: Orbital Rockets are not made any more. The parts are still yours.", false);
        }
    }

    private static void gift(MinecraftServer s, UUID u, ItemStack st) {
        ServerPlayer p = s.getPlayerList().getPlayer(u);
        if (p != null) { Bank.give(p, st); return; }
        Data d = Data.get(s);
        d.waiting.computeIfAbsent(u, k -> new ArrayList<>()).add(st);
        d.setDirty();
    }

    private static String key(ServerLevel l, BlockPos p) { return l.dimension().location() + " " + p.asLong(); }

    /** An old pad that is not counting down is paid and taken away as soon as it is known whose it is; until then it stands. */
    public static void pad(ServerLevel l, LaunchPadBlockEntity be) { pad(l, be, null); }

    /** Right-click on an old pad nobody could be paid for by himself: whoever may build here is paid. */
    public static void click(ServerPlayer p, LaunchPadBlockEntity be) {
        if (!Hooks.canBuild.can(p, be.getBlockPos())) p.displayClientMessage(Component.literal("This old Launch Pad is not on your land."), true);
        else pad(p.serverLevel(), be, p);
    }

    private static void pad(ServerLevel l, LaunchPadBlockEntity be, ServerPlayer asks) {
        if (be.phase != LaunchPadBlockEntity.IDLE || Company.owned(be.getBlockState())) return;
        MinecraftServer s = l.getServer();
        BlockPos pos = be.getBlockPos();
        Claim c = l == s.overworld() ? PropertyData.get(l).claimAt(pos.getX(), pos.getZ()) : null;
        String biz = c == null ? "" : Estate.companyAt(l, pos);
        if (biz.isEmpty() && c != null && c.company()) biz = c.biz;
        UUID to = be.starter();
        if (c != null && c.owner != null && (to == null || !c.isMember(to))) to = c.owner;
        if (to == null && asks != null) to = asks.getUUID();
        if (to == null) return;
        ItemStack rocket = be.inv.getStackInSlot(0).copy(), load = be.inv.getStackInSlot(1).copy();
        Data d = Data.get(s);
        boolean first = d.pads.add(key(l, pos));   // a chunk older than the bank after a crash: not paid twice
        d.setDirty();
        be.inv.setStackInSlot(0, ItemStack.EMPTY);
        be.inv.setStackInSlot(1, ItemStack.EMPTY);
        l.removeBlock(pos, false);
        if (!first) { IndComplex.LOG.warn("old launch pad at {} was paid before (a crash brought it back): taken away", pos); return; }
        long pay = value(s, PAD) + (rocket.isEmpty() ? 0 : value(s, ROCKET));
        if (!biz.isEmpty()) Crew.credit(s, "b:" + biz, pay, "Old Launch Pad bought back");
        else Bank.pay(s, to, pay, "Old Launch Pad bought back");
        if (!load.isEmpty()) gift(s, to, load);
        String what = "The old Launch Pad at " + pos.getX() + ", " + pos.getZ() + " was taken away and bought back for " + Money.fmt(pay) + (rocket.isEmpty() ? "" : ", its rocket included");
        String company = biz.isEmpty() ? "" : net.indcomplex.business.Business.nameOf(biz);
        Bank.tell(s, to, what + (biz.isEmpty() ? "" : ". The money is in the account of " + company) + "." + (load.isEmpty() ? "" : " Its " + load.getHoverName().getString() + " is back in your bag.")
                + " Satellites fly on a Heron from a Launch Mount now.", true);
        if (c != null && c.owner != null && !c.owner.equals(to))
            Bank.tell(s, c.owner, what + ". It was paid to " + (biz.isEmpty() ? "your partner who last launched from it" : company) + ".", true);
        IndComplex.LOG.info("old launch pad at {} bought back for {}", pos, pay);
    }

    /** Things for players who were offline, and the pads already paid. */
    static final class Data extends SavedData {
        final Map<UUID, List<ItemStack>> waiting = new HashMap<>();
        final Set<String> pads = new HashSet<>();
        final Set<Integer> handIn = new HashSet<>();
        boolean began;

        static Data get(MinecraftServer s) {
            return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), "indc_old_rocket");
        }
        static Data load(CompoundTag t, HolderLookup.Provider reg) {
            Data d = new Data();
            for (Tag x : t.getList("pads", Tag.TAG_STRING)) d.pads.add(x.getAsString());
            for (int x : t.getIntArray("handIn")) d.handIn.add(x);
            d.began = t.getBoolean("began");
            CompoundTag w = t.getCompound("waiting");
            for (String k : w.getAllKeys()) {
                List<ItemStack> l = new ArrayList<>();
                for (Tag x : w.getList(k, Tag.TAG_COMPOUND)) ItemStack.parse(reg, x).ifPresent(l::add);
                d.waiting.put(UUID.fromString(k), l);
            }
            return d;
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
            ListTag p = new ListTag(); for (String x : pads) p.add(StringTag.valueOf(x));
            t.put("pads", p);
            t.putIntArray("handIn", List.copyOf(handIn));
            t.putBoolean("began", began);
            CompoundTag w = new CompoundTag();
            waiting.forEach((u, l) -> { ListTag x = new ListTag(); for (ItemStack st : l) if (!st.isEmpty()) x.add(st.save(reg)); w.put(u.toString(), x); });
            t.put("waiting", w);
            return t;
        }
    }
}
