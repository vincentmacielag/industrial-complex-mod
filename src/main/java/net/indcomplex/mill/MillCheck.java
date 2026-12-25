/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.mill;

import net.indcomplex.business.BizData;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.PriceRules;
import net.indcomplex.economy.Prices;
import net.indcomplex.mining.MineSites;
import net.indcomplex.mining.OreApi;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

final class MillCheck {
    private static final UUID ID = UUID.nameUUIDFromBytes("indc-mill-check".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static final UUID OTHER = UUID.nameUUIDFromBytes("indc-mill-check-2".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static final String ACC = ID.toString(), BIZ = "indc-mill-check";

    private final Checks.Report r;
    private final MinecraftServer s;
    private final ServerLevel lv;
    private final BlockPos mid, a, b, c;
    private final Claim claim = new Claim(Claim.Kind.DEED, -81);
    private final ServerPlayer p;

    private MillCheck(Checks.Report r) {
        this.r = r;
        s = r.server;
        lv = s.overworld();
        mid = lv.getSharedSpawnPos().above(70);
        a = mid.offset(2, 0, 2); b = mid.offset(-2, 0, 2); c = mid.offset(2, 0, -2);
        p = FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(ID, "IndcCheckMill"));
    }

    static void run(Checks.Report r) {
        if (!Mill.on()) { r.check("millserv: switched off, nothing to check", true); r.done(); return; }
        MillCheck k = new MillCheck(r);
        k.build();
        r.after(40, () -> {
            try { k.points(); k.loops(); } finally { k.clear(); }
            r.done();
        });
    }

    private void build() {
        clear();
        lv.setChunkForced(mid.getX() >> 4, mid.getZ() >> 4, true);
        claim.x0 = mid.getX() - 8; claim.z0 = mid.getZ() - 8; claim.x1 = mid.getX() + 8; claim.z1 = mid.getZ() + 8;
        claim.owner = ID;
        PropertyData.get(lv).deeds.add(0, claim);
        for (BlockPos x : new BlockPos[]{a, b, c}) { lv.setBlock(x.below(), Blocks.STONE_BRICKS.defaultBlockState(), 3); lv.setBlock(x, Blocks.CHEST.defaultBlockState(), 3); }
        money(100_000);
    }

    private void clear() {
        for (BlockPos x : new BlockPos[]{a, b, c}) {
            if (lv.getBlockEntity(x) instanceof Container k) k.clearContent();
            lv.setBlock(x, Blocks.AIR.defaultBlockState(), 3);
            lv.setBlock(x.below(), Blocks.AIR.defaultBlockState(), 3);
        }
        PropertyData.get(lv).deeds.removeIf(x -> ID.equals(x.owner));
        MillData d = MillData.get(s);
        d.orders.values().removeIf(o -> ID.equals(o.actor) || OTHER.equals(o.actor));
        d.credit.remove(ACC); d.credit.remove(OTHER.toString()); d.credit.remove("biz:" + BIZ);
        d.setDirty();
        for (MineSites.Site m : MineSites.all()) CargoData.get(s).store(ACC, OreApi.key(m.id)).clear();
        CargoData.get(s).setDirty();
        BizData.get(s).biz.remove(BIZ);
        EconData e = EconData.get(s);
        e.bal.remove(ID); e.bal.remove(OTHER); e.known.remove(ID);
        lv.setChunkForced(mid.getX() >> 4, mid.getZ() >> 4, false);
    }

    private void money(long n) { EconData.get(s).bal.put(ID, n); }
    private long money() { return EconData.get(s).balance(ID); }

    private static List<ItemStack> load(Object... pairs) {
        List<ItemStack> l = new ArrayList<>();
        for (int i = 0; i < pairs.length; i += 2) {
            Item it = pairs[i] instanceof Item x ? x : Mill.item((String) pairs[i]);
            for (int left = (Integer) pairs[i + 1]; left > 0; left -= 64) l.add(new ItemStack(it, Math.min(64, left)));
        }
        return l;
    }

    private static int count(List<ItemStack> l, Item it) { return l.stream().filter(x -> x.is(it)).mapToInt(ItemStack::getCount).sum(); }

    private int inChest(BlockPos x, Item it) {
        Container k = (Container) lv.getBlockEntity(x);
        int n = 0;
        for (int i = 0; i < k.getContainerSize(); i++) if (k.getItem(i).is(it)) n += k.getItem(i).getCount();
        return n;
    }

    private Mill.Result send(List<ItemStack> l, String choice, BlockPos to, boolean feeIn) {
        return Mill.send(s, ACC, ID, l, choice, to == null ? Mill.Dest.me() : Mill.Dest.chest(lv, to), mid, feeIn, -1);
    }

    private MillData.Order order(int id) { return MillData.get(s).orders.get(id); }
    private void arrive() { Mill.arrive(s, net.indcomplex.economy.Bank.now(s) + 1_000_000 + (++passes) * 1000L); }
    private long passes;

    private void points() {
        Item rawIron = Items.RAW_IRON, iron = Items.IRON_INGOT, gold = Items.GOLD_INGOT;
        Item steel = Mill.item("indcomplex:steel_ingot"), rawW = Mill.item("indcomplex:raw_tungsten"), w = Mill.item("indcomplex:tungsten_ingot");

        // same metal
        List<ItemStack> l = load(rawIron, 640);
        Mill.Quote q = Mill.quote(s, ACC, ID, l, Mill.SAME, Mill.Dest.chest(lv, a), mid, false);
        r.check("same metal: 640 raw iron -> " + q.out + ", fee $" + q.fee + " delivery $" + q.delivery + " km " + q.km, q.why == null && q.out.getOrDefault("minecraft:iron_ingot", 0) == 640 && q.cash == q.fee + q.delivery);
        r.check("a quote changes nothing", count(l, rawIron) == 640 && money() == 100_000);
        Mill.Result res = send(l, Mill.SAME, a, false);
        r.check("sent, goods taken, exactly the quoted money", res.ok() && count(l, rawIron) == 0 && money() == 100_000 - q.cash);
        r.check("a second send of the emptied load is refused", !send(l, Mill.SAME, a, false).ok());
        arrive();
        r.check("640 iron ingots in the chest, order gone", inChest(a, iron) == 640 && order(res.order()) == null);
        ((Container) lv.getBlockEntity(a)).clearContent();

        // chosen metal
        l = load(rawIron, 640);
        q = Mill.quote(s, ACC, ID, l, "indcomplex:steel_ingot", Mill.Dest.chest(lv, a), mid, false);
        long value = 640 * Mill.creditCentsPerItem(Mill.specs().get("minecraft:raw_iron"));
        long worth = q.out.getOrDefault("indcomplex:steel_ingot", 0) * Mill.listCents(s, "indcomplex:steel_ingot");
        r.check("chosen metal: 640 raw iron -> " + q.out + " worth " + worth + "c of " + value + "c, credit " + q.creditAfter, q.why == null && worth <= value && worth + q.creditAfter == value);
        r.check("gold from raw iron is a trade: " + Mill.quote(s, ACC, ID, l, "minecraft:gold_ingot", Mill.Dest.me(), mid, false).out, Mill.quote(s, ACC, ID, l, "minecraft:gold_ingot", Mill.Dest.me(), mid, false).out.getOrDefault("minecraft:gold_ingot", 0) < 30);
        r.check("too little for one ingot is refused", Mill.quote(s, ACC, ID, load(Items.RAW_COPPER, 3), "minecraft:gold_ingot", Mill.Dest.me(), mid, false).why != null);

        long raw2 = 2 * Mill.creditCentsPerItem(Mill.specs().get("indcomplex:raw_tungsten")), crushed3 = 3 * Mill.creditCentsPerItem(Mill.specs().get("indcomplex:crushed_tungsten"));
        r.check("crushing before a trade adds nothing: 3 crushed " + crushed3 + "c, 2 raw " + raw2 + "c", crushed3 <= raw2);

        // tungsten yield, nothing lost in the remainder
        l = load(rawW, 9);
        res = send(l, Mill.SAME, a, false);
        r.check("3 for 4: 9 raw tungsten -> 6 ingots, 1 stays", res.ok() && order(res.order()).out.get("indcomplex:tungsten_ingot") == 6 && count(l, rawW) == 1);
        arrive();
        r.check("tungsten arrived", inChest(a, w) == 6);
        ((Container) lv.getBlockEntity(a)).clearContent();

        // mixed load with stone
        l = load(rawIron, 100, Items.COBBLESTONE, 64, Items.DIAMOND, 3, "indcomplex:raw_nickel", 50, Items.RAW_IRON_BLOCK, 2);
        res = send(l, Mill.SAME, a, false);
        r.check("mixed load: stone and diamonds stay", res.ok() && count(l, Items.COBBLESTONE) == 64 && count(l, Items.DIAMOND) == 3 && count(l, rawIron) == 0);
        arrive();
        r.check("mixed load: 118 iron and 50 nickel", inChest(a, iron) == 118 && inChest(a, Mill.item("indcomplex:nickel_ingot")) == 50);
        ((Container) lv.getBlockEntity(a)).clearContent();

        // fee out of the ingots
        money(0);
        l = load(rawIron, 640);
        q = Mill.quote(s, ACC, ID, l, Mill.SAME, Mill.Dest.chest(lv, a), mid, false);
        r.check("no money: cash order refused, goods stay", !send(l, Mill.SAME, a, false).ok() && count(l, rawIron) == 640 && money() == 0);
        res = send(l, Mill.SAME, a, true);
        int got = res.ok() ? order(res.order()).out.getOrDefault("minecraft:iron_ingot", 0) : 0;
        r.check("fee in ingots with no cash: " + got + " of 640 delivered", res.ok() && money() == 0 && got > 0 && got < 640);
        r.check("fee in ingots covers the fee at 46%", (640 - got) * 0.46 * Mill.listCents(s, "minecraft:iron_ingot") >= (q.fee + q.delivery) * 100 - 1);
        arrive();
        ((Container) lv.getBlockEntity(a)).clearContent();
        money(100_000);

        // target full
        Container box = (Container) lv.getBlockEntity(a);
        for (int i = 1; i < box.getContainerSize(); i++) box.setItem(i, new ItemStack(Items.DIRT, 64));
        res = send(load(rawIron, 200), Mill.SAME, a, false);
        arrive();
        r.check("full chest: 64 in, 136 wait", res.ok() && inChest(a, iron) == 64 && order(res.order()) != null && order(res.order()).out.get("minecraft:iron_ingot") == 136 && order(res.order()).told);
        arrive();
        r.check("still full: nothing doubles", inChest(a, iron) == 64 && order(res.order()).out.get("minecraft:iron_ingot") == 136);

        // save and load in the middle of an order
        CompoundTag tag = MillData.get(s).save(new CompoundTag(), s.registryAccess());
        MillData back = MillData.load(tag, s.registryAccess());
        MillData.Order o1 = order(res.order()), o2 = back.orders.get(res.order());
        r.check("save and load keeps the order and the credit", o2 != null && o2.out.equals(o1.out) && o2.account.equals(o1.account) && o2.destPos == o1.destPos && o2.arrive == o1.arrive
                && back.credit.equals(MillData.get(s).credit) && back.nextId == MillData.get(s).nextId && back.orders.size() == MillData.get(s).orders.size());

        for (int i = 1; i < box.getContainerSize(); i++) box.setItem(i, ItemStack.EMPTY);
        arrive();
        r.check("room made: the rest arrives, 200 in all", inChest(a, iron) == 200 && order(res.order()) == null);
        box.clearContent();

        // target gone, then moved
        res = send(load(rawIron, 30), Mill.SAME, b, false);
        ((Container) lv.getBlockEntity(b)).clearContent();
        lv.setBlock(b, Blocks.AIR.defaultBlockState(), 3);
        arrive();
        r.check("chest gone: goods wait, one note", res.ok() && order(res.order()) != null && order(res.order()).told && order(res.order()).note.equals("target gone"));
        r.check("a stranger cannot redirect the order", Mill.redirect(s, OTHER, res.order(), Mill.Dest.me()) != null);
        CompoundTag forged = new CompoundTag();
        forged.putInt("order", res.order());
        forged.putString("dest", "c:minecraft:overworld:" + BlockPos.ZERO.asLong());
        MillNet.handle(p, "here", forged);
        r.check("forged destination refused", order(res.order()).destPos == b.asLong());
        r.check("redirected to another chest", Mill.redirect(s, ID, res.order(), Mill.Dest.chest(lv, c)) == null);
        arrive();
        r.check("arrived at the new chest", inChest(c, iron) == 30 && order(res.order()) == null);

        // to me while away: waits
        res = send(load(rawIron, 10), Mill.SAME, null, false);
        arrive();
        r.check("to me while offline: waits", res.ok() && order(res.order()) != null && order(res.order()).out.get("minecraft:iron_ingot") == 10);

        // rights
        r.check("a stranger cannot deliver into his chest", Mill.quote(s, OTHER.toString(), OTHER, load(rawIron, 10), Mill.SAME, Mill.Dest.chest(lv, a), mid, false).why != null);
        r.check("a stranger cannot use his account", Mill.quote(s, ACC, OTHER, load(rawIron, 10), Mill.SAME, Mill.Dest.me(), mid, false).why != null);
        BizData.Biz biz = new BizData.Biz();
        biz.id = BIZ; biz.name = "Check Mill Co";
        biz.members.put(OTHER, BizData.OWNER); biz.members.put(ID, BizData.EMPLOYEE);
        BizData.get(s).biz.put(BIZ, biz);
        r.check("an employee cannot send company goods", Mill.quote(s, "biz:" + BIZ, ID, load(rawIron, 10), Mill.SAME, Mill.Dest.me(), mid, false).why != null);

        BizData.get(s).biz.remove(BIZ);   // membership makes the lot shared, where only containers with a placer on record count

        // forged packets: nothing moves
        Container src = (Container) lv.getBlockEntity(a);
        src.setItem(0, new ItemStack(rawIron, 20));
        int orders = MillData.get(s).orders.size();
        long had = money();
        CompoundTag f = new CompoundTag();
        f.putString("src", "c:minecraft:overworld:" + BlockPos.ZERO.asLong());
        MillNet.handle(p, "send", f);
        f.putString("src", "m:biz:" + BIZ + "|nowhere");
        MillNet.handle(p, "send", f);
        f.putString("src", "c:minecraft:overworld:" + a.asLong());
        f.putLong("stamp", 12345);
        MillNet.handle(p, "send", f);
        r.check("forged source or price stamp: nothing taken, nothing charged", inChest(a, rawIron) == 20 && money() == had && MillData.get(s).orders.size() == orders);
        src.clearContent();

        // a warehouse section
        MineSites.Site m = MineSites.all().get(0);
        String why = OreApi.buyAccess(s, ACC, ID, m.id);
        if (why == null) {
            for (ItemStack st : load(rawIron, 128, Items.COBBLESTONE, 64)) OreApi.deposit(s, ACC, m.id, st);
            res = Mill.sendSection(s, ACC, ID, m.id, Mill.SAME, Mill.Dest.chest(lv, a), false);
            List<ItemStack> left = CargoData.get(s).store(ACC, OreApi.key(m.id));
            r.check("warehouse section: ore gone, stone stays (" + res.why() + ", " + count(left, rawIron) + " ore, " + count(left, Items.COBBLESTONE) + " stone)", res.ok() && count(left, rawIron) == 0 && count(left, Items.COBBLESTONE) == 64);
            r.check("status shows it", Mill.status(s, ACC).stream().anyMatch(x -> x.text().contains("128 ")));
            arrive();
            r.check("warehouse load arrived", inChest(a, iron) == 128);
        } else r.check("warehouse section (" + why + ")", !OreApi.on());
    }

    /** No pair of ore and ingot may earn money by being traded, at today's prices and at the extremes. */
    private void loops() {
        long day = s.overworld().getDayTime() / 24000;
        List<String> bad = new ArrayList<>();
        int pairs = 0, sameUp = 0;
        for (var e : Mill.specs().entrySet()) {
            Mill.Spec sp = e.getValue();
            long credit = Mill.creditCentsPerItem(sp);
            // the cheapest a shop can ever ask: lowest daily swing, bulk discount, the cheapest markup of a list price
            double buyFloor = 0.85 * 0.88 * 0.94 * Prices.base(sp.raw()) * sp.units() * 100;
            // the most the ingots can fetch: 85% of the shop price, after the price rose by half while the order ran
            if (credit * 0.85 * 1.5 > buyFloor) bad.add("bound " + e.getKey());
            long shop = PriceRules.cheapest(e.getKey(), day);
            for (String ing : Mill.ingots(s, ID)) {
                pairs++;
                long n = 640 * credit / Mill.listCents(s, ing);
                var bids = Prices.bids(ing, day, new ItemStack(Mill.item(ing)), "");
                double sale = bids.isEmpty() ? 0 : bids.get(0).exact() * n;
                if (shop > 0 && sale > shop * 640.0) bad.add(e.getKey() + " to " + ing + " sells " + (long) sale + " bought " + shop * 640);
            }
            var own = Prices.bids(sp.ingot(), day, new ItemStack(Mill.item(sp.ingot())), "");
            if (shop > 0 && !own.isEmpty() && own.get(0).exact() * sp.units() * sp.num() / sp.den() > shop) sameUp++;
        }
        net.indcomplex.IndComplex.LOG.info("CHECK millserv loops: {} pairs, {} inputs where shop ore -> own ingot pays today (as with a smelter)", pairs, sameUp);
        r.check("trading never earns: " + pairs + " ore and ingot pairs " + (bad.size() > 4 ? bad.subList(0, 4) : bad), bad.isEmpty() && pairs > 300);
    }
}
