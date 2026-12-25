/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.ship;

import net.indcomplex.business.BizNet;
import net.indcomplex.business.ShopCounterBE;
import net.indcomplex.core.Checks;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.UUID;

final class SendAllCheck {
    private SendAllCheck() {}

    static void run(Checks.Report r) {
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        UUID who = new UUID(0, 7041);
        var p = net.neoforged.neoforge.common.util.FakePlayerFactory.get(server.overworld(), new com.mojang.authlib.GameProfile(who, "SendCheck"));
        ShipData d = ShipData.get(server);
        ShipData.Shipment a = held(d, who, "one"), b = held(d, who, "two");
        try {
            // a company member's order is listed but never goes with "ship all"
            var bd = net.indcomplex.business.BizData.get(server);
            var biz = new net.indcomplex.business.BizData.Biz();
            biz.id = "sendcheck"; biz.name = "Check";
            UUID mate = new UUID(0, 7042);
            biz.members.put(who, net.indcomplex.business.BizData.OWNER);
            biz.members.put(mate, net.indcomplex.business.BizData.EMPLOYEE);
            bd.biz.put(biz.id, biz);
            ShipData.Shipment c = held(d, mate, "theirs");
            d.auto.put(who, "self");
            try {
                boolean listed = Ship.canUse(p, mate);
                String mine = ShipNet.shipAll(p);
                r.check("ship all: a company member's order stays", listed && c.stage == ShipData.HELD && mine.startsWith("Shipped 2 of 2"), mine);
            } finally {
                d.list.remove(c); bd.biz.remove(biz.id); bd.setDirty();
            }
            a.stage = ShipData.HELD; b.stage = ShipData.HELD;
            d.auto.remove(who);
            String no = ShipNet.shipAll(p);
            r.check("ship all: refused while the default is Ask me", a.stage == ShipData.HELD && b.stage == ShipData.HELD, no);
            d.auto.put(who, "self");
            String yes = ShipNet.shipAll(p);
            r.check("ship all: every waiting order goes by the default", a.stage == ShipData.CARRY && b.stage == ShipData.CARRY && yes.startsWith("Shipped 2 of 2"), yes);
            String again = ShipNet.shipAll(p);
            r.check("ship all: a second press sends nothing", again.startsWith("Shipped 0 of 0") && a.fee == 0 && a.count() == 3, again);

            ShopCounterBE.Listing l = new ShopCounterBE.Listing();
            l.sample = new ItemStack(Items.BREAD);
            var inv = p.getInventory();
            inv.clearContent();
            inv.items.set(0, new ItemStack(Items.BREAD, 64));
            inv.items.set(20, new ItemStack(Items.BREAD, 10));
            inv.items.set(5, new ItemStack(Items.DIRT, 7));
            inv.offhand.set(0, new ItemStack(Items.BREAD, 2));
            int moved = BizNet.stockFromBag(p, l);
            r.check("shop: stock all takes every matching stack and nothing else", moved == 76 && l.stock == 76
                    && inv.countItem(Items.BREAD) == 0 && inv.countItem(Items.DIRT) == 7, moved + " moved");
            l.stock = ShopCounterBE.MAX_STOCK - 5;
            inv.items.set(0, new ItemStack(Items.BREAD, 64));
            r.check("shop: a shelf takes only what fits", BizNet.stockFromBag(p, l) == 5 && inv.countItem(Items.BREAD) == 59, inv.countItem(Items.BREAD) + " left");
        } finally {
            p.getInventory().clearContent();
            d.list.remove(a); d.list.remove(b); d.auto.remove(who); d.setDirty();
        }
        r.done();
    }

    private static ShipData.Shipment held(ShipData d, UUID who, String title) {
        ShipData.Shipment s = new ShipData.Shipment();
        s.id = d.nextId++; s.stage = ShipData.HELD; s.owner = who; s.title = title;
        s.items.add(new ItemStack(Items.BREAD, 3));
        d.list.add(s);
        return s;
    }
}
