/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.minemgmt;

import com.mojang.authlib.GameProfile;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.cargo.Env;
import net.indcomplex.core.Checks;
import net.indcomplex.mill.MillData;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.mining.MineBridge;
import net.indcomplex.mining.MineSites;
import net.indcomplex.mining.OreApi;
import net.indcomplex.mining.OreData;
import net.indcomplex.mining.OreWork;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class MineMgmtCheck {
    private MineMgmtCheck() {}

    static void register() {
        Checks.add("minemgmt", r -> {
            var server = r.server;
            var ow = server.overworld();
            MineSites.Site site = MineSites.all().get(0);
            String pad = site.pads().get(0).id();
            PropertyData props = PropertyData.get(ow);
            OreData ore = OreData.get(server);
            if (MineBridge.claim(server, pad) != null && MineBridge.claim(server, pad).owner != null || ore.plots.containsKey(pad)) {
                r.check("the first plot is free for the test", false);
                r.done();
                return;
            }
            UUID u = new UUID(0x1dc, 36), other = new UUID(0x1dc, 37);
            var p = FakePlayerFactory.get(ow, new GameProfile(u, "minecheck"));
            p.getInventory().clearContent();
            EconData econ = EconData.get(server);
            econ.add(u, 1_000_000 - econ.balance(u), "check", 0);
            Claim mine = new Claim(Claim.Kind.EXT, 990001);
            mine.key = pad; mine.lotKind = site.quarry() ? "quarry_claim" : "mine_claim"; mine.owner = u; mine.ownerName = "minecheck";
            var a = site.pads().get(0);
            mine.x0 = a.x0(); mine.z0 = a.z0(); mine.x1 = a.x1(); mine.z1 = a.z1(); mine.y0 = a.y() - 6; mine.y1 = a.y() + 40;
            BlockPos at = new BlockPos(8, 250, 8);
            Claim land = new Claim(Claim.Kind.EXT, 990002);
            land.key = "minemgmt_check"; land.lotKind = "lot"; land.owner = u; land.ownerName = "minecheck";
            land.x0 = 0; land.z0 = 0; land.x1 = 15; land.z1 = 15; land.y0 = 240; land.y1 = 260;
            Claim real = MineBridge.claim(server, pad);
            if (real != null) props.exts.remove(real);
            props.exts.add(0, mine);
            props.exts.add(0, land);
            CargoData cargo = CargoData.get(server);
            String acc = u.toString(), key = OreApi.key(site.id);
            try {
                Env env = new Env(server, cargo);
                CompoundTag none = new CompoundTag();

                // assign and take back
                MineOps.act(p, mine, null, "fillminers", none);
                OreData.Plot plot = ore.plots.get(pad);
                r.check("Fill all hires six miners", plot != null && plot.miners.size() == OreWork.MAX_MINERS);
                MineOps.act(p, mine, null, "dismiss", none);
                r.check("- Miner lets one go", plot.miners.size() == OreWork.MAX_MINERS - 1);
                p.getInventory().add(new ItemStack(Supply.robot(), 2));
                MineOps.act(p, mine, null, "robot", none);
                r.check("+ Robot takes one from the inventory", plot.robots == 1 && MineOps.robotsCarried(p) == 1);
                long price = MineOps.robotPrice(p), money = econ.balance(u);
                CompoundTag agree = new CompoundTag();
                agree.putLong("price", price - 1);
                MineOps.act(p, mine, null, "robot", none);   // the carried one
                MineOps.act(p, mine, null, "robot", agree);
                r.check("a robot is not bought at a price he did not agree to", plot.robots == 2 && econ.balance(u) == money);
                agree.putLong("price", price);
                MineOps.act(p, mine, null, "robot", agree);
                r.check("a robot bought costs exactly the price shown", plot.robots == 3 && econ.balance(u) == money - price, price + "");
                agree.putLong("price", price * (OreWork.MAX_ROBOTS - 3));
                MineOps.act(p, mine, null, "fillrobots", agree);
                r.check("Fill all robots: eight, five bought", plot.robots == 8 && econ.balance(u) == money - price * 6);
                MineOps.act(p, mine, null, "unrobot", none);
                r.check("- Robot gives the item back", plot.robots == 7 && MineOps.robotsCarried(p) == 1);

                // rights
                var stranger = FakePlayerFactory.get(ow, new GameProfile(other, "stranger"));
                r.check("a stranger can change nothing", !MineOps.act(stranger, mine, null, "fillminers", none).ok() && plot.miners.size() == 5
                        && !MineOps.act(stranger, mine, null, "sellnow", none).ok());

                // supply
                r.check("keep it supplied is off at first", !MineBook.get(server).cfg(pad, acc).supply);
                MineBook.Cfg cfg = MineBook.get(server).cfg(pad, acc);
                money = econ.balance(u);
                plot.robotDays = 6;
                Supply.before(env, cfg, plot, site);
                r.check("off: nothing is bought", Supply.packs(plot) == 0 && econ.balance(u) == money);
                MineOps.act(p, mine, null, "supply", none);
                cfg.limit = 250;
                long pack = Supply.price(server, u, Supply.battery());
                int need = Supply.needed(plot);
                Supply.before(env, cfg, plot, site);
                int got = Supply.packs(plot);
                r.check("on: buys what the day needs, within the limit", got == (int) Math.min(need, 250 / pack) && econ.balance(u) == money - got * pack && cfg.spent == got * pack,
                        need + " needed, " + got + " bought at " + pack);
                cfg.limit = 1;
                plot.robotDays = 48;
                money = econ.balance(u);
                Supply.before(env, cfg, plot, site);
                r.check("over the daily limit: nothing bought and it says so", econ.balance(u) == money && !cfg.problem.isEmpty());

                // sell
                String cob = "minecraft:cobblestone", iron = "minecraft:raw_iron";
                List<ItemStack> store = cargo.store(acc, key);
                store.clear();
                store.add(new ItemStack(Items.RAW_IRON, 64));
                Map<String, Integer> want = new LinkedHashMap<>(Map.of(iron, 40));
                long quote = MineOps.quote(env, acc, site, want);
                money = econ.balance(u);
                long paid = Ship.sell(env, acc, site, want, false);
                r.check("sell: paid what was quoted, those items leave", paid == quote && paid > 0 && econ.balance(u) == money + paid
                        && Ship.stock(env, acc, site).get(iron) == 24, paid + " for 40");
                r.check("selling never pays more than the best buyer", paid <= Prices.bids(iron, 0, new ItemStack(Items.RAW_IRON), "").get(0).exact() * 40 + 40);

                ItemStack named = new ItemStack(Items.COBBLESTONE, 8);
                named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("keepsake"));
                store = cargo.store(acc, key);
                store.clear();
                store.add(named);
                r.check("a named or stamped stack is never sold in bulk", Ship.stock(env, acc, site).isEmpty() && !MineOps.act(p, mine, null, "sellnow", none).ok()
                        && store.get(0).getCount() == 8);

                // the rack button cannot open a desk that is not this claim's own
                ow.getChunk(at.getX() >> 4, at.getZ() >> 4);
                ow.setBlock(at, net.indcomplex.mining.Mining.DESK.get().defaultBlockState(), 3);
                p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 1.5);
                r.check("the tool rack of another desk stays shut", !MineBridge.openRack(p, at, mine));
                ow.setBlock(at, Blocks.AIR.defaultBlockState(), 3);

                // deliver
                ow.getChunk(0, 0);
                ow.setBlock(at, Blocks.CHEST.defaultBlockState(), 3);
                List<Claim> claims = Ship.claims(ow);
                var targets = Ship.targets(ow, acc, claims, 500, 8);
                r.check("his chest is offered as a facility, a stranger sees none", targets.stream().anyMatch(t -> t.pos() == at.asLong())
                        && Ship.targets(ow, other.toString(), claims, 0, 0).isEmpty());
                CompoundTag to = new CompoundTag();
                to.putLong("pos", at.asLong());
                to.putString("name", "check chest");
                MineOps.act(p, mine, null, "target", to);
                cfg = MineBook.get(server).cfg(pad, acc);
                store = cargo.store(acc, key);
                store.clear();
                store.add(new ItemStack(Items.COBBLESTONE, 64));
                store.add(new ItemStack(Items.RAW_IRON, 10));
                money = econ.balance(u);
                long fee = Ship.fee(2, Ship.away(site, at.asLong()));
                var res = MineOps.act(p, mine, null, "delivernow", none);
                ChestBlockEntity chest = (ChestBlockEntity) ow.getBlockEntity(at);
                r.check("deliver: the goods are in the chest, none twice, fee as shown", res.ok() && count(chest, Items.COBBLESTONE) == 64 && count(chest, Items.RAW_IRON) == 10
                        && Ship.stock(env, acc, site).isEmpty() && econ.balance(u) == money - fee, res.say());

                // a load, and a full target
                for (int i = 0; i < chest.getContainerSize(); i++) chest.setItem(i, new ItemStack(Items.STICK, 64));
                store = cargo.store(acc, key);
                store.add(new ItemStack(Items.COBBLESTONE, 30));
                money = econ.balance(u);
                Ship.load(env, ow, cfg, acc, u, site, List.of(new ItemStack(Items.COBBLESTONE, 30)), claims, false);
                r.check("full target: goods wait, nothing is charged", Ship.stock(env, acc, site).get(cob) == 30 && cfg.owed.get(cob) == 30 && econ.balance(u) == money
                        && cfg.note.contains("wait"), cfg.note);
                var reg = server.registryAccess();
                MineBook copy = MineBook.load(MineBook.get(server).save(new CompoundTag(), reg), reg);
                MineBook.Cfg q = copy.plots.get(pad);
                r.check("choices and waiting goods survive save and load", q != null && q.mode == MineBook.DELIVER && q.target == at.asLong() && q.supply && q.limit == 1
                        && Integer.valueOf(30).equals(q.owed.get(cob)) && q.targetName.startsWith("Lot: "));
                chest.setItem(0, ItemStack.EMPTY);
                Ship.load(env, ow, q, acc, u, site, List.of(), claims, false);
                r.check("room again: the waiting goods arrive once", count(chest, Items.COBBLESTONE) == 30 && Ship.stock(env, acc, site).isEmpty() && q.owed.isEmpty());
                ow.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
                store = cargo.store(acc, key);
                store.add(new ItemStack(Items.COBBLESTONE, 5));
                money = econ.balance(u);
                Ship.load(env, ow, q, acc, u, site, List.of(new ItemStack(Items.COBBLESTONE, 5)), claims, false);
                r.check("target gone: goods wait in the warehouse", Ship.stock(env, acc, site).get(cob) == 5 && econ.balance(u) == money && q.note.contains("wait"));

                mill(r, server, ow, p, mine, pad, acc, u, site, at, env, econ, cargo);

                // the page itself, and a real day of work through the same tick the server runs
                CompoundTag page = MinePage.state(p, mine, "", "", true);
                r.check("the page builds with its cards", !page.contains("no") && page.getList("cards", 10).size() >= 7, page.getList("cards", 10).size() + " cards");
                r.check("a stranger gets no page", MinePage.state(stranger, mine, "", "", true).contains("no"));
                MineOps.act(p, mine, null, "mode", new CompoundTag());
                store = cargo.store(acc, key);
                store.clear();
                plot.rack.clear();
                plot.robotDays = 6;
                Env online = new Env(server, cargo) {
                    @Override public boolean anyOnline(String account) { return true; }
                };
                int before = cargo.used(acc, key);
                
                plot.progress = 0;
                cfg = MineBook.get(server).cfg(pad, acc);
                cfg.limit = 25_000;
                cfg.day = -1;
                MineBridge.workDay(online, ore, plot, site);
                r.check("a day of work with supply on: robots run, load noted", plot.status.isEmpty() && cargo.used(acc, key) > before && !cfg.last.isEmpty() && cfg.spent > 0,
                        plot.status + " / " + cfg.last);
            } finally {
                ow.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
                props.exts.remove(mine);
                props.exts.remove(land);
                if (real != null) props.exts.add(real);
                props.setDirty();
                ore.plots.remove(pad);
                ore.setDirty();
                MineBook.get(server).plots.remove(pad);
                cargo.stores.remove(acc);
                cargo.setDirty();
                econ.add(u, -econ.balance(u), "check", 0);
                p.getInventory().clearContent();
            }
            r.done();
        });
    }

    private static void mill(Checks.Report r, net.minecraft.server.MinecraftServer server, net.minecraft.server.level.ServerLevel ow, net.minecraft.server.level.ServerPlayer p,
                             Claim mine, String pad, String acc, UUID u, MineSites.Site site, BlockPos at, Env env, EconData econ, CargoData cargo) {
        r.check("delivery is $15 plus $1 a stack per km", Ship.fee(11, 8_000) == 103 && Ship.fee(11, 0) == 16 && Ship.fee(11, 8_000) == net.indcomplex.mill.Mill.DELIVERY_BASE + 88, Ship.fee(11, 8_000) + "");
        if (!net.indcomplex.mill.Mill.on()) return;
        String key = OreApi.key(site.id), iron = "minecraft:raw_iron", cob = "minecraft:cobblestone";
        MillData mills = MillData.get(server);
        java.util.function.LongSupplier orders = () -> mills.orders.values().stream().filter(o -> o.account.equals(acc)).count();
        ow.setBlock(at, Blocks.CHEST.defaultBlockState(), 3);
        ChestBlockEntity chest = (ChestBlockEntity) ow.getBlockEntity(at);
        CompoundTag to = new CompoundTag();
        to.putLong("pos", at.asLong());
        MineOps.act(p, mine, null, "millto", to);
        MineOps.act(p, mine, null, "millauto", new CompoundTag());
        MineBook.Cfg c = MineBook.get(server).cfg(pad, acc);
        r.check("mill chosen: each load, ingots to his chest", c.mode == MineBook.MILL && !c.millToMe && c.millPos == at.asLong() && c.millChoice.isEmpty());
        var store = cargo.store(acc, key);
        store.clear();
        store.add(new ItemStack(Items.RAW_IRON, 40));
        store.add(new ItemStack(Items.COBBLESTONE, 10));
        List<ItemStack> load = List.of(new ItemStack(Items.RAW_IRON, 40), new ItemStack(Items.COBBLESTONE, 10));
        econ.add(u, 100_000 - econ.balance(u), "check", 0);
        List<Claim> claims = Ship.claims(ow);
        var q = MillShip.quote(env, ow, c, acc, u, site, Map.of(iron, 40));
        long money = econ.balance(u);
        Ship.load(env, ow, c, acc, u, site, load, claims, false);
        var stock = Ship.stock(env, acc, site);
        r.check("a load: the ore is on order, the stone stays, fee and delivery paid", q.why == null && orders.getAsLong() == 1 && !stock.containsKey(iron) && stock.get(cob) == 10
                && econ.balance(u) == money - q.cash && c.toMill.isEmpty(), c.note);
        mills.orders.values().removeIf(o -> o.account.equals(acc));
        mills.credit.remove(acc);
        store = cargo.store(acc, key);
        store.add(new ItemStack(Items.RAW_IRON, 40));
        econ.add(u, -econ.balance(u), "check", 0);
        Ship.load(env, ow, c, acc, u, site, List.of(new ItemStack(Items.RAW_IRON, 40)), claims, false);
        r.check("no money: the ore stays, nothing on order, the page says why", Ship.stock(env, acc, site).get(iron) == 40 && orders.getAsLong() == 0 && c.toMill.get(iron) == 40
                && econ.balance(u) == 0 && c.note.contains("waits"), c.note);
        econ.add(u, 100_000, "check", 0);
        for (int i = 0; i < chest.getContainerSize(); i++) chest.setItem(i, new ItemStack(Items.STICK, 64));
        Ship.load(env, ow, c, acc, u, site, List.of(), claims, false);
        r.check("full target: the ore stays and nothing is charged", Ship.stock(env, acc, site).get(iron) == 40 && orders.getAsLong() == 0 && econ.balance(u) == 100_000 && c.note.contains("full"), c.note);
        ow.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
        Ship.load(env, ow, c, acc, u, site, List.of(), claims, false);
        r.check("target gone: the ore stays and nothing is charged", Ship.stock(env, acc, site).get(iron) == 40 && orders.getAsLong() == 0 && econ.balance(u) == 100_000 && c.note.contains("gone"), c.note);
        MineOps.act(p, mine, null, "millto", new CompoundTag());
        CompoundTag stamp = new CompoundTag();
        stamp.putLong("stamp", 1);
        r.check("Send now at other numbers than shown is refused", !MineOps.act(p, mine, null, "millnow", stamp).ok() && orders.getAsLong() == 0 && econ.balance(u) == 100_000);
        CompoundTag page = MinePage.state(p, mine, "mill", "", true);
        r.check("the mill page offers Send now with the price in its question", page.toString().contains("millnow") && page.toString().contains("delivery $"));
        var all = MillShip.quote(env, ow, c, acc, u, site, Map.of(iron, 40));
        stamp.putLong("stamp", all.stamp());
        var sent = MineOps.act(p, mine, null, "millnow", stamp);
        r.check("Send now: the whole warehouse's ore goes, to him, at the price shown", sent.ok() && orders.getAsLong() == 1 && !Ship.stock(env, acc, site).containsKey(iron)
                && Ship.stock(env, acc, site).get(cob) == 10 && econ.balance(u) == 100_000 - all.cash, sent.say());
        MineBook.Cfg back = MineBook.load(MineBook.get(server).save(new CompoundTag(), server.registryAccess()), server.registryAccess()).plots.get(pad);
        r.check("the mill choice survives save and load", back != null && back.mode == MineBook.MILL && back.millToMe && u.equals(back.millBy));
        mills.orders.values().removeIf(o -> o.account.equals(acc));
        mills.credit.remove(acc);

        // loads bigger than one chest: part goes, the rest waits, nothing is lost
        ow.setBlock(at, Blocks.CHEST.defaultBlockState(), 3);
        chest = (ChestBlockEntity) ow.getBlockEntity(at);
        MineOps.act(p, mine, null, "millto", to);
        store = cargo.store(acc, key);
        store.clear();
        for (int i = 0; i < 64; i++) store.add(new ItemStack(Items.RAW_IRON, 64));
        econ.add(u, 100_000 - econ.balance(u), "check", 0);
        c.toMill.clear();
        c.toMill.put(iron, 4096);
        Ship.load(env, ow, c, acc, u, site, List.of(), claims, false);
        int left = Ship.stock(env, acc, site).getOrDefault(iron, 0), ingots = 0;
        for (var o : mills.orders.values()) if (o.account.equals(acc)) ingots += o.out.values().stream().mapToInt(Integer::intValue).sum();
        r.check("a load bigger than the chest: what fits goes, the rest stays and waits", ingots > 1000 && ingots <= 27 * 64 && left > 0 && left < 4096
                && c.toMill.get(iron) == left, ingots + " ingots, " + left + " raw left: " + c.note);
        mills.orders.values().removeIf(o -> o.account.equals(acc));
        mills.credit.remove(acc);
        MineOps.act(p, mine, null, "mode", new CompoundTag());
        store = cargo.store(acc, key);
        store.clear();
        for (int i = 0; i < 40; i++) store.add(new ItemStack(Items.COBBLESTONE, 64));
        var waiting = new java.util.LinkedHashMap<String, Integer>(Map.of(cob, 2560));
        long before = econ.balance(u);
        Ship.deliver(env, ow, delivery(at), acc, u, site, waiting, claims);
        r.check("delivery bigger than the chest: full chest, the rest waits, fee for what moved", count(chest, Items.COBBLESTONE) == 27 * 64
                && Ship.stock(env, acc, site).get(cob) == 2560 - 27 * 64 && waiting.get(cob) == 2560 - 27 * 64 && econ.balance(u) == before - Ship.fee(27, Ship.away(site, at.asLong())));
        chest.clearContent();
        ow.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
        store.clear();
        mills.setDirty();
        MineOps.act(p, mine, null, "mode", new CompoundTag());

        // 043 multi-material / multi-destination routing checks
        multiRoute(r, server, ow, p, mine, pad, acc, u, site, at, env, econ, cargo);
    }

    /** 043: multi-select milling, per-material ingot/destination routing, NBT round-trip, and multi-chest raw delivery. */
    private static void multiRoute(Checks.Report r, net.minecraft.server.MinecraftServer server, net.minecraft.server.level.ServerLevel ow,
                                   net.minecraft.server.level.ServerPlayer p, Claim mine, String pad, String acc, UUID u,
                                   MineSites.Site site, BlockPos at, Env env, EconData econ, CargoData cargo) {
        String key = OreApi.key(site.id);
        String iron = "minecraft:raw_iron", copper = "minecraft:raw_copper", gold = "minecraft:raw_gold", cob = "minecraft:cobblestone";
        BlockPos at2 = at.east(2);
        MillData mills = MillData.get(server);
        List<Claim> claims = Ship.claims(ow);
        try {
            ow.setBlock(at, Blocks.CHEST.defaultBlockState(), 3);
            ow.setBlock(at2, Blocks.CHEST.defaultBlockState(), 3);
            ChestBlockEntity chest1 = (ChestBlockEntity) ow.getBlockEntity(at);
            ChestBlockEntity chest2 = (ChestBlockEntity) ow.getBlockEntity(at2);
            MineBook.Cfg c = MineBook.get(server).cfg(pad, acc);
            c.items.clear();
            c.millRoutes.clear();
            c.deliverRoutes.clear();
            c.hasTarget = false;
            c.owed.clear();
            c.toMill.clear();
            MineOps.act(p, mine, null, "mode", new CompoundTag());

            // 1. Multi-select: iron + copper on, gold -> SELL, cob -> KEEP (plot default)
            CompoundTag tIron = new CompoundTag(); tIron.putString("id", iron);
            CompoundTag tCopper = new CompoundTag(); tCopper.putString("id", copper);
            r.check("milltoggle enables iron and copper", MineOps.act(p, mine, null, "milltoggle", tIron).ok()
                    && MineOps.act(p, mine, null, "milltoggle", tCopper).ok()
                    && c.goesToMill(iron) && c.goesToMill(copper) && !c.goesToMill(gold));

            CompoundTag goldSell = new CompoundTag(); goldSell.putString("id", gold); goldSell.putInt("m", MineBook.SELL);
            r.check("itemmode switches gold to SELL at 0 stock", MineOps.act(p, mine, null, "itemmode", goldSell).ok() && c.mode(gold) == MineBook.SELL);

            // Route iron -> copper_ingot (different ingot) -> Chest 1, copper -> same metal -> Chest 2
            CompoundTag ironIngot = new CompoundTag(); ironIngot.putString("item", iron); ironIngot.putString("id", "minecraft:copper_ingot");
            CompoundTag ironDest = new CompoundTag(); ironDest.putString("item", iron); ironDest.putLong("pos", at.asLong());
            CompoundTag copperIngot = new CompoundTag(); copperIngot.putString("item", copper); copperIngot.putString("id", "");
            CompoundTag copperDest = new CompoundTag(); copperDest.putString("item", copper); copperDest.putLong("pos", at2.asLong());
            r.check("per-material mill routes set cleanly",
                    MineOps.act(p, mine, null, "millingot", ironIngot).ok()
                            && MineOps.act(p, mine, null, "millto", ironDest).ok()
                            && MineOps.act(p, mine, null, "millingot", copperIngot).ok()
                            && MineOps.act(p, mine, null, "millto", copperDest).ok());

            var store = cargo.store(acc, key);
            store.clear();
            store.add(new ItemStack(Items.RAW_IRON, 40));
            store.add(new ItemStack(Items.RAW_COPPER, 40));
            store.add(new ItemStack(Items.RAW_GOLD, 20));
            store.add(new ItemStack(Items.COBBLESTONE, 15));
            econ.add(u, 100_000 - econ.balance(u), "check", 0);
            mills.orders.values().removeIf(o -> o.account.equals(acc));
            mills.credit.remove(acc);

            List<ItemStack> load = List.of(
                    new ItemStack(Items.RAW_IRON, 40),
                    new ItemStack(Items.RAW_COPPER, 40),
                    new ItemStack(Items.RAW_GOLD, 20),
                    new ItemStack(Items.COBBLESTONE, 15));
            Ship.load(env, ow, c, acc, u, site, load, claims, false);
            var myOrders = mills.orders.values().stream().filter(o -> o.account.equals(acc)).toList();
            boolean hasIronOrder = myOrders.stream().anyMatch(o -> o.destKind.equals("chest") && o.destPos == at.asLong() && o.out.getOrDefault("minecraft:copper_ingot", 0) > 0);
            boolean hasCopperOrder = myOrders.stream().anyMatch(o -> o.destKind.equals("chest") && o.destPos == at2.asLong() && Integer.valueOf(40).equals(o.out.get("minecraft:copper_ingot")));
            var stAfter = Ship.stock(env, acc, site);
            r.check("multi-route mill: 2 orders to 2 chests, gold sold, cobblestone kept",
                    myOrders.size() == 2 && hasIronOrder && hasCopperOrder
                            && !stAfter.containsKey(iron) && !stAfter.containsKey(copper) && !stAfter.containsKey(gold)
                            && Integer.valueOf(15).equals(stAfter.get(cob)),
                    "orders=" + myOrders.size() + " stock=" + stAfter + " note=" + c.note);

            // Verify parameterized views render without errors
            CompoundTag millView = MinePage.state(p, mine, "mill", "", true);
            CompoundTag routeView = MinePage.state(p, mine, "millroute:" + iron, "", true);
            CompoundTag pickView = MinePage.state(p, mine, "pick:" + iron, "", true);
            r.check("multi-route views build cleanly",
                    !millView.contains("no") && !routeView.contains("no") && !pickView.contains("no")
                            && millView.toString().contains("milltoggle") && routeView.toString().contains("millingot") && pickView.toString().contains("target"));

            // 2. NBT save/load round-trip of millRoutes & deliverRoutes
            CompoundTag cobDeliv = new CompoundTag(); cobDeliv.putString("item", cob); cobDeliv.putLong("pos", at2.asLong());
            MineOps.act(p, mine, null, "target", cobDeliv);
            var reg = server.registryAccess();
            MineBook reloaded = MineBook.load(MineBook.get(server).save(new CompoundTag(), reg), reg);
            MineBook.Cfg rc = reloaded.plots.get(pad);
            r.check("millRoutes and deliverRoutes survive save and load",
                    rc != null
                            && rc.millRoutes.containsKey(iron) && "minecraft:copper_ingot".equals(rc.millRoutes.get(iron).choice) && !rc.millRoutes.get(iron).toMe && rc.millRoutes.get(iron).pos == at.asLong()
                            && rc.millRoutes.containsKey(copper) && rc.millRoutes.get(copper).choice.isEmpty() && !rc.millRoutes.get(copper).toMe && rc.millRoutes.get(copper).pos == at2.asLong()
                            && rc.deliverRoutes.containsKey(cob) && rc.deliverRoutes.get(cob).pos == at2.asLong());

            // 3. Deselect (milltoggle), millclear, milloff (preserving millRoutes memory)
            MineOps.act(p, mine, null, "milltoggle", tIron);
            MineOps.act(p, mine, null, "millclear", tCopper);
            boolean afterToggleClear = !c.goesToMill(iron) && c.goesToMill(copper) && !c.millRoutes.containsKey(copper) && c.millRoutes.containsKey(iron);
            MineOps.act(p, mine, null, "milloff", new CompoundTag());
            r.check("milltoggle deselect, millclear, and milloff work while preserving route memory",
                    afterToggleClear && !c.goesToMill(copper) && c.mode != MineBook.MILL && c.toMill.isEmpty() && c.millRoutes.containsKey(iron));

            // 4. Per-material raw delivery to 2 different chests in one Ship.load
            c.items.clear();
            c.millRoutes.clear();
            c.deliverRoutes.clear();
            c.hasTarget = false;
            c.owed.clear();
            c.toMill.clear();
            chest1.clearContent();
            chest2.clearContent();
            MineOps.act(p, mine, null, "mode", new CompoundTag());
            CompoundTag dIron = new CompoundTag(); dIron.putString("item", iron); dIron.putLong("pos", at.asLong());
            CompoundTag dCopper = new CompoundTag(); dCopper.putString("item", copper); dCopper.putLong("pos", at2.asLong());
            r.check("per-material raw targets set", MineOps.act(p, mine, null, "target", dIron).ok() && MineOps.act(p, mine, null, "target", dCopper).ok());
            store = cargo.store(acc, key);
            store.clear();
            store.add(new ItemStack(Items.RAW_IRON, 32));
            store.add(new ItemStack(Items.RAW_COPPER, 24));
            store.add(new ItemStack(Items.COBBLESTONE, 10));
            econ.add(u, 100_000 - econ.balance(u), "check", 0);
            Ship.load(env, ow, c, acc, u, site, List.of(
                    new ItemStack(Items.RAW_IRON, 32),
                    new ItemStack(Items.RAW_COPPER, 24),
                    new ItemStack(Items.COBBLESTONE, 10)), claims, false);
            r.check("per-material raw delivery: 2 chests filled independently, cobblestone kept",
                    count(chest1, Items.RAW_IRON) == 32 && count(chest1, Items.RAW_COPPER) == 0
                            && count(chest2, Items.RAW_COPPER) == 24 && count(chest2, Items.RAW_IRON) == 0
                            && Integer.valueOf(10).equals(Ship.stock(env, acc, site).get(cob))
                            && !Ship.stock(env, acc, site).containsKey(iron)
                            && !Ship.stock(env, acc, site).containsKey(copper)
                            && c.owed.isEmpty(),
                    c.note);
        } finally {
            if (ow.getBlockEntity(at) instanceof ChestBlockEntity c1) c1.clearContent();
            if (ow.getBlockEntity(at2) instanceof ChestBlockEntity c2) c2.clearContent();
            ow.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
            ow.setBlock(at2, Blocks.AIR.defaultBlockState(), 3);
            mills.orders.values().removeIf(o -> o.account.equals(acc));
            mills.credit.remove(acc);
            mills.setDirty();
            MineBook.Cfg c = MineBook.get(server).cfg(pad, acc);
            c.items.clear();
            c.millRoutes.clear();
            c.deliverRoutes.clear();
            c.hasTarget = false;
            c.owed.clear();
            c.toMill.clear();
            cargo.store(acc, key).clear();
            MineOps.act(p, mine, null, "mode", new CompoundTag());
        }
    }

    private static MineBook.Cfg delivery(BlockPos at) {
        MineBook.Cfg c = new MineBook.Cfg();
        c.hasTarget = true;
        c.target = at.asLong();
        return c;
    }

    private static int count(ChestBlockEntity c, net.minecraft.world.item.Item item) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(item)) n += c.getItem(i).getCount();
        return n;
    }
}
