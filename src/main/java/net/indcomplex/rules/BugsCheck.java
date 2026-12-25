/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rules;

import net.indcomplex.core.Checks;
import net.indcomplex.economy.Prices;
import net.indcomplex.oil.Barrels;
import net.indcomplex.oil.StorageTankBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

final class BugsCheck {
    private BugsCheck() {}
    private static final UUID ID = UUID.nameUUIDFromBytes("indc_check_bugs".getBytes());
    private static final int X = 830_000, Y = 150;

    private static Method method(Class<?> c, String name, Class<?>... args) throws Exception {
        Method m = c.getDeclaredMethod(name, args);
        m.setAccessible(true);
        return m;
    }
    private interface Part { void run() throws Exception; }
    private static void part(Checks.Report r, String name, Part p) {
        try { p.run(); } catch (Exception e) { r.check(name + " ran", false, String.valueOf(e.getCause() != null ? e.getCause() : e)); }
    }

    static void run(Checks.Report r) {
        var server = r.server;
        ServerLevel ow = server.overworld();
        ServerPlayer p = FakePlayerFactory.get(ow, new com.mojang.authlib.GameProfile(ID, "BugsCheck"));
        ow.setChunkForced(X >> 4, X >> 4, true);
        ow.getChunk(X >> 4, X >> 4);

        part(r, "prices", () -> {
            r.check("a 40 mm grenade is priced with its warhead", Prices.base("indcomplex:grenade_40mm") == 109, Prices.base("indcomplex:grenade_40mm"));
            long today = net.indcomplex.economy.Bank.day(server);
            double post = 0, door = 0;
            for (long day = today; day < today + 60; day++) {
                double best = 0;
                for (String id : new String[]{"indcomplex:barracks", "indcomplex:command_post"}) {
                    var bids = Prices.bids(id, day, ItemStack.EMPTY, "");
                    double top = bids.isEmpty() ? 0 : bids.get(0).unit();
                    for (var c : net.indcomplex.core.Companies.ALL.values()) for (var b : Prices.bids(id, day, ItemStack.EMPTY, c.id())) top = Math.max(top, b.unit());
                    best += top;
                }
                post = Math.max(post, best);
                if (!Prices.bids("indcomplex:steel_door", day, ItemStack.EMPTY, "").isEmpty()) door++;
            }
            long price = net.indcomplex.fort.FortOrders.price(net.indcomplex.fort.FortGrid.Choice.COMMAND_POST, "fence", 0, false);
            r.check("a command post costs more than its two blocks ever sell for", post < price * 0.9, "sells " + post + ", costs " + price);
            r.check("a steel door has a buyer", door == 60, door);
        });

        part(r, "freight", () -> {
            long now = ow.getGameTime();
            CompoundTag job = new CompoundTag();
            job.putLong("dl", now + 1000);
            net.indcomplex.manage.AwayClock.mark(server, ID, job);
            // only this account is moved on: the whole clock step would shift every away player's deadlines
            method(net.indcomplex.manage.AwayClock.class, "checkPause", net.minecraft.server.MinecraftServer.class, UUID.class, long.class)
                    .invoke(null, server, ID, 500L);
            r.check("a deadline kept by another module stands still while he is away", net.indcomplex.manage.AwayClock.due(server, job) > now + 1000,
                    net.indcomplex.manage.AwayClock.due(server, job) - now);
            method(net.indcomplex.manage.AwayClock.class, "checkForget", net.minecraft.server.MinecraftServer.class, UUID.class).invoke(null, server, ID);
        });

        part(r, "hire", () -> {
            var d = net.indcomplex.garrison.GarrisonData.get(ow);
            var t = new net.indcomplex.garrison.GarrisonData.Ticket();
            t.owner = ID; t.kind = "guard"; t.name = "Bugs"; t.paid = 500; t.profile = new CompoundTag();
            d.tickets.add(t);
            long had = net.indcomplex.core.Hooks.balance.balance(p);
            Method cancel = method(Class.forName("net.indcomplex.garrison.Respawns"), "cancel", ServerPlayer.class, UUID.class);
            boolean first = (boolean) cancel.invoke(null, p, t.id), second = (boolean) cancel.invoke(null, p, t.id);
            long got = net.indcomplex.core.Hooks.balance.balance(p) - had;
            r.check("a waiting hire is cancelled and refunded once", first && !second && got == 500 && !d.tickets.contains(t), got);
            d.tickets.remove(t); d.setDirty();
            // the account is the check's own: nothing of it stays
            var ed = net.indcomplex.economy.EconData.get(server);
            ed.bal.remove(ID); ed.hist.remove(ID); ed.inbox.remove(ID); ed.names.remove(ID); ed.setDirty();
        });

        part(r, "guards", () -> {
            var fd = net.indcomplex.factions.FactionData.get(ow);
            int x = X + 4000;
            var site = new net.indcomplex.factions.FactionData.Site("red_mesa", false, x, Y, x, "BugsCheck");
            fd.sites.add(site);
            var s = net.indcomplex.factions.Factions.SOLDIER.get().create(ow);
            s.setup("red_mesa", "guard", new BlockPos(x, Y, x), null, 0);
            s.moveTo(x, Y, x);
            p.moveTo(x + 2, Y, x);
            fd.setStanding(ID, "red_mesa", -100);
            Method hostile = method(net.indcomplex.factions.Factions.class, "hostileTo", s.getClass(), ServerPlayer.class);
            boolean before = (boolean) hostile.invoke(null, s, p);
            var pd = net.indcomplex.property.PropertyData.get(ow);
            var c = new net.indcomplex.property.Claim(net.indcomplex.property.Claim.Kind.EXT, -9501);
            c.x0 = x - 8; c.z0 = x - 8; c.x1 = x + 8; c.z1 = x + 8; c.y0 = Y - 4; c.y1 = Y + 8; c.owner = ID; c.ownerName = "BugsCheck"; c.lotKind = "mine_claim"; c.key = "bugscheck";
            pd.exts.add(c);
            boolean after = (boolean) hostile.invoke(null, s, p);
            pd.exts.remove(c); pd.setDirty();
            fd.sites.remove(site); fd.standing.remove(ID); fd.setDirty();
            r.check("a guard leaves a low-standing owner be on his own claim", before && !after, before + " then " + after);
        });

        part(r, "station", () -> {
            UUID ownerId = UUID.nameUUIDFromBytes("indc_check_bugs_owner".getBytes());
            ServerPlayer owner = FakePlayerFactory.get(ow, new com.mojang.authlib.GameProfile(ownerId, "BugsOwner"));
            Class<?> si = Class.forName("net.indcomplex.moonbase.StationItem");
            BlockPos o = new BlockPos(X + 4, Y + 20, X + 4);
            var east = net.minecraft.core.Direction.EAST;
            BlockPos core = (BlockPos) method(si, "core", BlockPos.class, net.minecraft.core.Direction.class).invoke(null, o, east);
            Object up = method(si, "setUp", ServerLevel.class, BlockPos.class, net.minecraft.core.Direction.class, UUID.class).invoke(null, ow, o, east, ID);
            Method pack = method(si, "packUp", ServerLevel.class, BlockPos.class, ServerPlayer.class);
            var pd = net.indcomplex.property.PropertyData.get(ow);
            var c = new net.indcomplex.property.Claim(net.indcomplex.property.Claim.Kind.EXT, -9502);
            c.x0 = core.getX() - 8; c.z0 = core.getZ() - 8; c.x1 = core.getX() + 8; c.z1 = core.getZ() + 8; c.y0 = Y; c.y1 = Y + 30; c.ownerName = "BugsOwner"; c.lotKind = "mine_claim"; c.key = "bugsstation";
            pd.exts.add(c);
            boolean stranger = (boolean) pack.invoke(null, ow, core, owner);
            c.owner = ownerId;
            boolean packed = (boolean) pack.invoke(null, ow, core, owner);
            pd.exts.remove(c); pd.setDirty();
            var bd = net.indcomplex.business.BizData.get(server);
            var kept = bd.owed.remove(ID);
            bd.setDirty();
            r.check("the land owner packs up a station module and it waits for the player who set it up",
                    up == null && !stranger && packed && kept != null && kept.size() == 1 && owner.getInventory().isEmpty(), up + " " + stranger + " " + packed + " " + kept);
        });

        part(r, "chest", () -> {
            var om = net.indcomplex.orders.OrderManager.get(server);
            BlockPos crate = new BlockPos(X + 2, Y, X + 2);
            ow.setBlock(crate, net.indcomplex.ship.Ship.CRATE.get().defaultBlockState(), 3);
            var box = (net.indcomplex.ship.ShipCrateBE) ow.getBlockEntity(crate);
            box.owner = ID;
            box.setItem(0, new ItemStack(Items.IRON_INGOT, 8));
            box.setItem(1, new ItemStack(Items.STICK, 8));
            var bot = net.indcomplex.automation.Automation.SHOP_ROBOT.get().create(ow);
            bot.owner = ID;
            bot.moveTo(X + 3.5, Y, X + 3.5);
            ow.addFreshEntity(bot);
            bot.startAuto();
            bot.posA = crate; bot.posB = crate;
            var o = new net.indcomplex.orders.Order();
            o.owner = ID; o.item = "minecraft:stick"; o.qty = 64; o.kind = net.indcomplex.orders.Order.QUICK; o.contractId = -1;
            var settings = om.settings(ID);
            settings.crate = crate;
            om.setSettings(ID, settings);
            r.after(5, () -> part(r, "chest look", () -> {
                method(om.getClass(), "look", UUID.class, List.class).invoke(om, ID, new java.util.ArrayList<>(List.of(o)));
                List<?> material = om.sources(o, Items.IRON_INGOT), goods = om.sources(o, Items.STICK);
                r.check("material in a robot's own chest that is the crate is fetched", material.contains(crate), material);
                r.check("the ordered goods in it stay", !goods.contains(crate), goods);
                // the order stops with its goods in the crate, and the next order is for something else
                var held = o.getClass().getDeclaredField("held");
                held.setAccessible(true);
                held.setInt(o, 8);
                method(om.getClass(), "end", net.indcomplex.orders.Order.class, net.indcomplex.orders.Order.State.class, String.class)
                        .invoke(om, o, net.indcomplex.orders.Order.State.CANCELLED, "check");
                var next = new net.indcomplex.orders.Order();
                next.owner = ID; next.item = "minecraft:iron_ingot"; next.qty = 64; next.kind = net.indcomplex.orders.Order.QUICK; next.contractId = -1;
                method(om.getClass(), "look", UUID.class, List.class).invoke(om, ID, new java.util.ArrayList<>(List.of(next)));
                List<?> after = om.sources(next, Items.STICK);
                r.check("an ended order's goods in that crate are still not material", !after.contains(crate), after);
                box.setItem(2, new ItemStack(Items.STICK, 4));
                var h = om.supply(ow, crate);
                int shown = h.getStackInSlot(1).getCount() + h.getStackInSlot(2).getCount();
                int got = h.extractItem(1, 64, true).getCount() + h.extractItem(2, 64, true).getCount();
                r.check("only what was added on top of them can be taken", shown == 4 && got == 4, shown + " " + got);
                box.setItem(1, ItemStack.EMPTY); box.setItem(2, ItemStack.EMPTY);
                method(om.getClass(), "sweepKept").invoke(om);
                box.setItem(1, new ItemStack(Items.STICK, 8));
                int free = om.supply(ow, crate).getStackInSlot(1).getCount();
                r.check("taken out, they are no longer held back", free == 8, free);
                // a save from before the count: a finished manual order still on the list holds its goods back
                var done = new net.indcomplex.orders.Order();
                var tag = done.getClass().getDeclaredMethod("save");
                tag.setAccessible(true);
                var state = done.getClass().getDeclaredField("state");
                state.setAccessible(true);
                state.set(done, net.indcomplex.orders.Order.State.DONE);
                done.owner = ID; done.item = "minecraft:stick"; done.qty = 5; done.kind = net.indcomplex.orders.Order.MANUAL;
                var at = done.getClass().getDeclaredField("skipAt");
                at.setAccessible(true);
                at.setLong(done, crate.asLong());
                var list = new net.minecraft.nbt.ListTag();
                list.add((net.minecraft.nbt.CompoundTag) tag.invoke(done));
                var old = new net.minecraft.nbt.CompoundTag();
                old.put("orders", list);
                Class<?> dc = Class.forName("net.indcomplex.orders.OrderData");
                Object loaded = method(dc, "load", net.minecraft.nbt.CompoundTag.class, net.minecraft.core.HolderLookup.Provider.class)
                        .invoke(null, old, ow.registryAccess());
                var kept = dc.getDeclaredField("kept");
                kept.setAccessible(true);
                r.check("a save from before keeps a finished order's goods back", ((java.util.Map<?, ?>) kept.get(loaded)).containsValue(5), kept.get(loaded));
                bot.discard();
                net.indcomplex.orders.RobotList.get(server).forget(bot.getUUID());
                Class<?> data = Class.forName("net.indcomplex.orders.OrderData");
                Object od = method(om.getClass(), "data").invoke(om);
                for (String name : new String[]{"settings", "chat", "kept", "held"}) {
                    var field = data.getDeclaredField(name);
                    field.setAccessible(true);
                    var map = (java.util.Map<?, ?>) field.get(od);
                    if (name.equals("kept")) map.keySet().removeIf(k -> k.toString().startsWith("minecraft:overworld " + crate.asLong() + " "));
                    else { map.remove(ID); map.remove(bot.getUUID()); }
                }
                ((net.minecraft.world.level.saveddata.SavedData) od).setDirty();
                net.indcomplex.economy.EconData.get(server).inbox.remove(ID);
                box.clearContent();
                ow.setBlock(crate, Blocks.AIR.defaultBlockState(), 3);
                tank(r);
            }));
        });
    }

    private static void tank(Checks.Report r) {
        ServerLevel ow = r.server.overworld();
        BlockPos o = new BlockPos(X + 8, Y, X + 8);
        AABB near = new AABB(o).inflate(6);
        ow.setBlock(o, BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("indcomplex:storage_tank")).defaultBlockState(), 3);
        if (!(ow.getBlockEntity(o) instanceof StorageTankBlockEntity be)) { r.check("a tank stands", false); end(r, o); return; }
        Barrels.Kind kind = Barrels.Kind.values()[0];
        be.insert(kind, 40);
        ow.getEntitiesOfClass(ItemEntity.class, near).forEach(e -> e.discard());
        Rules.registerZone(ow, o, 4);
        Rebuild.zonesAt = -1_000_000;
        r.check("the repair list takes the tank", Rebuild.capture(ow, RulesData.get(ow), o));
        Rebuild.silentRemove(ow, o);
        RulesData.Entry mine = RulesData.get(ow).byPos.get(o.asLong());   // only the test's own repair, not every one waiting
        if (mine != null) mine.due = ow.getGameTime();
        r.after(60, () -> {
            int loose = ow.getEntitiesOfClass(ItemEntity.class, near).stream().mapToInt(e -> e.getItem().getCount()).sum();
            int back = ow.getBlockEntity(o) instanceof StorageTankBlockEntity t ? t.amount : -1;
            r.check("a repaired tank holds what it held and nothing lies loose", back == 40 && loose == 0, back + " in it, " + loose + " loose");
            end(r, o);
        });
    }

    private static void end(Checks.Report r, BlockPos o) {
        ServerLevel ow = r.server.overworld();
        ow.setBlock(o, Blocks.AIR.defaultBlockState(), 2 | 32);
        RulesData d = RulesData.get(ow);
        RulesData.Entry mine = d.byPos.get(o.asLong());
        if (mine != null) d.remove(mine);
        d.extraZones.rem(o.asLong());
        d.extraHalf.remove(o.asLong());
        d.setDirty();
        Rebuild.zonesAt = -1_000_000;
        ow.setChunkForced(X >> 4, X >> 4, false);
        r.done();
    }
}
