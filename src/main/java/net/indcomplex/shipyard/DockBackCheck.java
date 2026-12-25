/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import com.mojang.authlib.GameProfile;
import net.indcomplex.core.Checks;
import net.indcomplex.property.Claim;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.UUID;

/** "/indc check dockback": a scrapped ship project gives every part back once; a broken or repaired generator and refinery keep nothing twice. */
public final class DockBackCheck {
    private DockBackCheck() {}

    private static final String KEEL = ShipTypes.KEEL, HULL = ShipTypes.HULL;

    private static int bag(FakePlayer p, String id) { return DockOps.count(p, ShipParts.item(id)); }
    private static int list(DockData.State st, String id) { return st.back.values().stream().mapToInt(m -> m.getOrDefault(id, 0)).sum(); }
    private static void give(FakePlayer p, String id, int n) { p.getInventory().add(new ItemStack(ShipParts.item(id), n)); }
    private static void stone(FakePlayer p) { for (int i = 0; i < 36; i++) p.getInventory().items.set(i, new ItemStack(Items.STONE, 64)); }

    /** a patrol boat with stage 0 built (2 keel sections) and 4 hull modules on the slip */
    private static DockData.State half(net.minecraft.server.level.ServerLevel lv, FakePlayer p) {
        DockData.State st = new DockData.State();
        st.ship = "patrol_boat"; st.owner = p.getUUID().toString();
        p.getInventory().clearContent(); give(p, KEEL, 2); give(p, HULL, 4);
        DockOps.deliver(lv, null, st, p, KEEL);
        st.stage = 1; st.delivered.clear(); st.placed = 100;   // as progress() does when a stage is done
        DockOps.deliver(lv, null, st, p, HULL);
        return st;
    }

    public static void run(Checks.Report r) {
        var lv = r.server.overworld();
        var reg = r.server.registryAccess();
        FakePlayer p = FakePlayerFactory.getMinecraft(lv), q = FakePlayerFactory.get(lv, new GameProfile(UUID.fromString("5b0c6c4e-3a1d-4f57-9a57-000000000035"), "indc_other"));
        p.getInventory().clearContent(); q.getInventory().clearContent();

        DockData.State st = half(lv, p);
        r.check("delivering empties the bag", bag(p, KEEL) == 0 && bag(p, HULL) == 0, bag(p, KEEL) + " " + bag(p, HULL));
        DockOps.cancel(lv, null, st, p);
        r.check("cancel mid build: built-in and waiting parts all come back", bag(p, KEEL) == 2 && bag(p, HULL) == 4 && st.back.isEmpty() && st.paid.isEmpty() && !DockOps.active(st), bag(p, KEEL) + " " + bag(p, HULL) + " " + st.back);
        DockOps.cancel(lv, null, st, p);
        r.check("a second cancel and collect give nothing", DockOps.collect(lv, null, st, p) == 0 && bag(p, KEEL) == 2 && bag(p, HULL) == 4);

        st = half(lv, p); stone(p);
        DockOps.cancel(lv, null, st, p);
        r.check("full inventory: everything waits in the list", list(st, KEEL) == 2 && list(st, HULL) == 4 && bag(p, KEEL) == 0, st.back);
        p.getInventory().items.set(0, new ItemStack(ShipParts.item(KEEL), 63));
        int got = DockOps.collect(lv, null, st, p);
        r.check("one free place: one part handed over, the rest stays", got == 1 && bag(p, KEEL) == 64 && list(st, KEEL) == 1 && list(st, HULL) == 4, got + " " + st.back);

        // save and load
        DockData d = new DockData(); d.docks.put("x", st);
        DockData.add(st.paid, p.getUUID().toString(), KEEL, 3);
        DockData.State back = DockData.load(d.save(new CompoundTag(), reg), reg).st("x");
        r.check("the list and the record survive a save", back.back.equals(st.back) && back.paid.equals(st.paid), back.back + " " + back.paid);
        st.paid.clear();
        d.reset("x");
        r.check("an admin reset keeps the list", list(d.st("x"), KEEL) == 1 && list(d.st("x"), HULL) == 4, d.st("x").back);

        // not allowed, then the next project
        p.getInventory().clearContent();
        r.check("another player gets nothing", DockOps.collect(lv, null, st, q) == 0 && q.getInventory().isEmpty() && list(st, HULL) == 4);
        st.ship = "patrol_boat"; st.stage = 1; give(p, HULL, 5);
        int n = DockOps.deliver(lv, null, st, p, HULL);
        r.check("the next project uses the list first", n == 6 && list(st, HULL) == 0 && bag(p, HULL) == 3, n + " " + list(st, HULL) + " " + bag(p, HULL));
        DockOps.cancel(lv, null, st, p);
        r.check("counts stay exact after using the list", bag(p, HULL) == 9 && bag(p, KEEL) == 1 && st.back.isEmpty(), bag(p, HULL) + " " + bag(p, KEEL) + " " + st.back);

        // a partner, and a yard that was sold
        Claim c = new Claim(Claim.Kind.DEED, 987655); c.owner = p.getUUID(); c.partners.put(q.getUUID(), "q");
        DockData.State s2 = new DockData.State(); DockData.add(s2.back, p.getUUID().toString(), KEEL, 2);
        r.check("a partner of the yard may collect", DockOps.waiting(c, s2, q) == 2);
        c.owner = q.getUUID(); c.partners.clear();
        r.check("sold yard: the buyer gets none of it, the one who delivered still does", DockOps.waiting(c, s2, q) == 0 && DockOps.waiting(c, s2, p) == 2);

        // round and round
        st = new DockData.State(); p.getInventory().clearContent(); give(p, KEEL, 2);
        boolean same = true;
        for (int i = 0; i < 5; i++) {
            st.ship = "patrol_boat"; st.stage = 0;
            DockOps.deliver(lv, null, st, p, KEEL);
            if (i % 2 == 1) stone(p);
            DockOps.cancel(lv, null, st, p);
            if (i % 2 == 1) { same &= list(st, KEEL) == 2; p.getInventory().clearContent(); DockOps.collect(lv, null, st, p); }
            same &= bag(p, KEEL) == 2 && st.back.isEmpty();
        }
        r.check("deliver, cancel and collect five times keeps the count", same, bag(p, KEEL) + " " + st.back);
        p.getInventory().clearContent();

        var bd = net.indcomplex.business.BizData.get(r.server);
        var firm = new net.indcomplex.business.BizData.Biz();
        firm.id = "dock-check"; firm.name = "Dock Check";
        bd.biz.put(firm.id, firm);
        r.check("a company's dock sells the ship for the company", DockOps.sellsFor(firm.id) == net.indcomplex.manage.Crew.on());
        bd.biz.remove(firm.id);
        r.check("company closed while she was built: the ship's owner is paid", !DockOps.sellsFor(firm.id) && !DockOps.sellsFor(""));

        // a save from before the record
        CompoundTag old = new CompoundTag(); old.putString("id", "o"); old.putString("ship", "patrol_boat"); old.putInt("stage", 2); old.putString("owner", p.getUUID().toString());
        CompoundTag dl = new CompoundTag(); dl.putInt(ShipTypes.ENGINE, 1); old.put("deliv", dl);
        ListTag l = new ListTag(); l.add(old); CompoundTag root = new CompoundTag(); root.put("docks", l);
        st = DockData.load(root, reg).st("o");
        DockOps.cancel(lv, null, st, p);
        r.check("old save: finished stages and the slip come back", bag(p, KEEL) == 2 && bag(p, HULL) == 6 && bag(p, ShipTypes.ENGINE) == 1, bag(p, KEEL) + " " + bag(p, HULL) + " " + bag(p, ShipTypes.ENGINE));
        p.getInventory().clearContent();

        net.indcomplex.rules.FuelKeepCheck.run(r, new net.minecraft.core.BlockPos(3400, 250, 3400), r::done);
    }
}
