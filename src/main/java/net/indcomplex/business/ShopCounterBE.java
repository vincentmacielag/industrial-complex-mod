/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.business;

import net.indcomplex.business.BizData.Biz;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A shop counter: up to 8 items with a price each, a stock count, a sales log, an OPEN/CLOSED switch. Sales money goes to the owner or the business. */
public class ShopCounterBE extends BlockEntity {
    public static final int MAX_LISTINGS = 8, MAX_STOCK = 4096, MAX_PRICE = 1_000_000, NPC_PER_DAY = 8;

    public static final class Listing {
        public ItemStack sample = ItemStack.EMPTY;   // count 1, defines the item
        public int stock;
        public long price = 10;
    }

    public UUID owner;
    public String ownerName = "";
    public String bizId = "";
    public String customName = "";
    public boolean open = true;
    public final List<Listing> listings = new ArrayList<>();
    public final List<String> sales = new ArrayList<>();
    public long totalSales;
    private long npcDay = -1; private int npcToday;

    public ShopCounterBE(BlockPos pos, BlockState state) { super(Business.COUNTER_BE.get(), pos, state); }

    // ---- who may do what
    /** 0 = customer, 1 = employee (may stock), 2 = manager (everything). */
    public int level(ServerPlayer p) {
        if (!(level instanceof ServerLevel sl)) return 0;
        handBack(sl);
        if (!bizId.isEmpty()) {
            Biz b = BizData.get(sl.getServer()).biz.get(bizId);
            if (b != null) { int r = b.role(p.getUUID()); return r < 0 ? 0 : r == BizData.EMPLOYEE ? 1 : 2; }
        }
        return p.getUUID().equals(owner) || net.indcomplex.property.CompanyLand.shared(sl, worldPosition, owner, p.getUUID()) ? 2 : 0;
    }

    private void handBack(ServerLevel sl) {
        Biz b = bizId.isEmpty() ? null : BizData.get(sl.getServer()).biz.get(bizId);
        if (b == null || owner == null || b.role(owner) >= 0) return;
        for (var m : b.members.entrySet()) if (m.getValue() == BizData.OWNER) { owner = m.getKey(); ownerName = b.nameOf(owner); setChanged(); return; }
    }

    public String displayName() {
        if (!customName.isEmpty()) return customName;
        if (!bizId.isEmpty() && level instanceof ServerLevel sl) { Biz b = BizData.get(sl.getServer()).biz.get(bizId); if (b != null) return b.name; }
        return ownerName.isEmpty() ? "Shop" : ownerName + "'s Shop";
    }
    /** Client copy: the name is stored on the BE so the sign can draw it. */
    public String signName = "";
    public int signColor = 0x2563EB;

    public void refreshSign() {
        signName = displayName();
        if (!bizId.isEmpty() && level instanceof ServerLevel sl) { Biz b = BizData.get(sl.getServer()).biz.get(bizId); if (b != null) signColor = b.color; }
        changed();
    }
    public void changed() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    public void note(ServerLevel sl) {
        if (owner == null || sl.dimension() != Level.OVERWORLD || !net.indcomplex.core.Lanes.on("places")) return;
        var s = new net.indcomplex.hq.my.PlaceBook.Shop();
        s.pos = worldPosition.asLong(); s.owner = owner; s.biz = bizId; s.name = displayName(); s.open = open; s.total = totalSales;
        for (Listing l : listings) {
            if (l.sample.isEmpty()) continue;
            s.stock.add(l.stock + "x " + l.sample.getHoverName().getString() + " at " + Money.fmt(l.price));
            if (l.stock <= 0) s.empty++;
        }
        s.sales.addAll(sales.subList(0, Math.min(10, sales.size())));
        net.indcomplex.hq.my.PlaceBook.get(sl.getServer()).shop(s);
    }

    // ---- money
    public void pay(ServerLevel sl, long amt, String line, String buyer) {
        long day = Bank.day(sl.getServer());
        totalSales += amt;
        net.indcomplex.hq.my.PlaceBook.take(sl.getServer(), "shop:" + worldPosition.asLong(), amt);
        sales.add(0, "D" + day + "  " + buyer + ": " + line + "  +" + Money.fmt(amt));
        while (sales.size() > 30) sales.remove(sales.size() - 1);
        handBack(sl);
        BizData bd = BizData.get(sl.getServer());
        Biz b = bizId.isEmpty() ? null : bd.biz.get(bizId);
        if (b != null) BizOps.income(bd, b, null, amt, "Shop: " + line, day);
        else if (owner != null) {
            Bank.pay(sl.getServer(), owner, amt, "Shop sale: " + line);
            ServerPlayer o = sl.getServer().getPlayerList().getPlayer(owner);
            if (o != null) o.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Shop] " + buyer + " bought " + line + " for " + Money.fmt(amt)));
        }
        setChanged();
    }

    /** Server tick: modest passing customers, only while a player is near (this entity is only ticked in loaded chunks). */
    public static void serverTick(Level lvl, BlockPos pos, BlockState st, ShopCounterBE be) {
        if (!(lvl instanceof ServerLevel sl)) return;
        if ((lvl.getGameTime() + pos.hashCode()) % 200 != 0) return;
        be.handBack(sl);
        be.note(sl);
        if (!be.open) return;
        if (lvl.getNearestPlayer(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 48, false) == null) return;
        long day = lvl.getGameTime() / 24000L;
        if (day != be.npcDay) { be.npcDay = day; be.npcToday = 0; }
        if (be.npcToday >= NPC_PER_DAY || lvl.random.nextInt(100) >= 40) return;
        npcSale(sl, be);
    }

    /** One modest passing customer buys one listed item at a fair price (also called by the dev command). */
    static boolean npcSale(ServerLevel sl, ShopCounterBE be) {
        Level lvl = sl;
        List<Listing> ok = new ArrayList<>();
        for (Listing l : be.listings) {
            if (l.stock <= 0 || l.sample.isEmpty() || net.indcomplex.managerbuy.Supplies.isImport(l.sample)) continue;
            long ref = Prices.base(Prices.idOf(l.sample.getItem()));
            if (ref > 0 && l.price <= Math.round(ref * 1.25)) ok.add(l);
        }
        if (ok.isEmpty()) return false;
        CounterLimit limit = CounterLimit.get(sl.getServer());
        java.util.UUID who = CounterLimit.ownerOf(sl.getServer(), be);
        long today = sl.getGameTime() / 24000L;
        if (limit.usedUp(who, today)) return false;
        Listing l = ok.get(lvl.random.nextInt(ok.size()));
        l.stock--; be.npcToday++;
        limit.count(who, today);
        be.pay(sl, net.indcomplex.economy.PriceRules.counterPays(l.sample, l.price), "1x " + l.sample.getHoverName().getString(), "A customer");
        be.changed();
        return true;
    }

    // ---- save / sync
    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r);
        if (owner != null) t.putUUID("owner", owner);
        t.putString("ownerName", ownerName); t.putString("biz", bizId); t.putString("name", customName);
        t.putBoolean("open", open); t.putLong("total", totalSales); t.putLong("npcDay", npcDay); t.putInt("npcToday", npcToday);
        t.putString("signName", signName); t.putInt("signColor", signColor);
        ListTag ll = new ListTag();
        for (Listing l : listings) {
            CompoundTag c = new CompoundTag();
            c.put("item", l.sample.save(r)); c.putInt("stock", l.stock); c.putLong("price", l.price);
            ll.add(c);
        }
        t.put("listings", ll);
        ListTag sl = new ListTag(); for (String s : sales) sl.add(StringTag.valueOf(s)); t.put("sales", sl);
    }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        owner = t.hasUUID("owner") ? t.getUUID("owner") : null;
        ownerName = t.getString("ownerName"); bizId = t.getString("biz"); customName = t.getString("name");
        open = !t.contains("open") || t.getBoolean("open"); totalSales = t.getLong("total"); npcDay = t.contains("npcDay") ? t.getLong("npcDay") : -1; npcToday = t.getInt("npcToday");
        signName = t.getString("signName"); signColor = t.contains("signColor") ? t.getInt("signColor") : 0x2563EB;
        listings.clear();
        for (Tag x : t.getList("listings", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            Listing l = new Listing();
            l.sample = ItemStack.parse(r, c.getCompound("item")).orElse(ItemStack.EMPTY);
            l.stock = c.getInt("stock"); l.price = c.getLong("price");
            if (!l.sample.isEmpty()) listings.add(l);
        }
        sales.clear();
        for (Tag x : t.getList("sales", Tag.TAG_STRING)) sales.add(x.getAsString());
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag t = new CompoundTag();
        t.putString("signName", signName); t.putInt("signColor", signColor); t.putBoolean("open", open);
        ListTag ll = new ListTag();      // the goods lying on the counter (sample items only; stock and prices stay on the server)
        for (Listing l : listings) { if (ll.size() >= 6) break; CompoundTag c = new CompoundTag(); c.put("item", l.sample.save(r)); c.putInt("stock", l.stock); ll.add(c); }
        t.put("listings", ll);
        return t;
    }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
