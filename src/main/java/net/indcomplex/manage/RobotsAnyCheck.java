/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.manage;

import net.indcomplex.automation.Automation;
import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.Machines;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.managerbuy.Supplies;
import net.indcomplex.orders.Order;
import net.indcomplex.orders.OrderManager;
import net.indcomplex.orders.RobotList;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.shop.ShopServer;
import net.indcomplex.ship.Ship;
import net.indcomplex.ship.ShipCrateBE;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class RobotsAnyCheck {
    private RobotsAnyCheck() {}
    private static final int X = 8008, Z = 8008, Y = 200, ID = 2_000_000_200;

    static void init() {
        Checks.add("robotsany", r -> new Run(r, false).start());
        Checks.add("robotsany_setup", r -> new Run(r, true).start());
        Checks.add("robotsany_after", r -> new Run(r, true).after());
        Checks.add("robotsany_load", RobotsAnyCheck::load);
    }

    /** Three working sites 320 blocks apart, far from any player: the average tick with them against the tick without. */
    private static void load(Checks.Report r) {
        if (!RobotList.on()) { r.check("robotsany: switched off, nothing to measure", true); r.done(); return; }
        List<Run> sites = new ArrayList<>();
        for (int i = 0; i < 3; i++) sites.add(new Run(r, false, i * 320));
        Run first = sites.get(0);
        if (first.real == null) AwayChunks.pretend.add(first.owner);
        for (Run x : sites) x.force(true);
        first.step(100, () -> {
            for (int i = 0; i < 3; i++) { Run x = sites.get(i); x.idx = i; x.built = () -> {}; x.build(); }
            first.step(80, () -> {
                for (Run x : sites) x.force(false);
                first.step(900, () -> {
                    long before = first.s.getAverageTickTimeNanos();
                    int quiet = AwayChunks.held();
                    if (first.real == null) AwayChunks.pretend.add(first.owner);
                    for (Run x : sites) x.work();
                    first.step(900, () -> {
                        long with = first.s.getAverageTickTimeNanos();
                        int held = AwayChunks.held();
                        double extra = (with - before) / 1e6;
                        r.check("robotsany: 3 far working sites are held", held >= 3, "chunks held " + quiet + " -> " + held);
                        r.check("robotsany: 3 far working sites cost under 5 ms a tick", extra < 5,
                                String.format(java.util.Locale.ROOT, "%.2f ms -> %.2f ms (+%.2f)", before / 1e6, with / 1e6, extra));
                        for (Order o : new ArrayList<>(first.om().orders(first.owner))) if (!o.state.over()) first.om().cancel(o.id);
                        AwayChunks.pretend.clear();
                        for (Run x : sites) x.force(true);
                        first.step(100, () -> {
                            for (Run x : sites) x.clearSite();
                            for (Run x : sites) x.force(false);
                            r.done();
                        });
                    });
                });
            });
        });
    }

    private static final class Run {
        final Checks.Report r;
        final net.minecraft.server.MinecraftServer s;
        final ServerLevel lv;
        final boolean restart;
        final ServerPlayer real;
        final UUID owner;
        final ServerPlayer p;
        final String account;
        final Job job = Jobs.get("fin_set");
        final BlockPos base, chest, crate, second;
        final List<BlockPos> machines;
        int idx;                // which of the load check's sites
        Runnable built;
        long money;
        Order order;
        int qty;

        Run(Checks.Report r, boolean restart) { this(r, restart, 0); }

        Run(Checks.Report r, boolean restart, int east) {
            base = new BlockPos(X + east, Y, Z);
            chest = base.offset(-4, 0, 4);
            crate = base.offset(2, 0, 4);
            second = base.offset(5, 0, 4);
            machines = List.of(base.offset(-4, 0, -3), base.offset(2, 0, -3));
            this.r = r;
            this.restart = restart;
            s = r.server;
            lv = s.overworld();
            real = s.getPlayerList().getPlayers().stream().findFirst().orElse(null);
            owner = real != null ? real.getUUID() : UUID.nameUUIDFromBytes("indc-robotsany".getBytes());
            p = real != null ? real : Away.standIn(s, owner);
            account = "p:" + owner;
        }

        OrderManager om() { return OrderManager.get(s); }
        RobotList list() { return RobotList.get(s); }
        List<RobotList.Rec> recs() { return list().list(x -> x.owner.equals(owner) && x.pos.closerThan(base, 60)); }
        List<RobotList.Rec> far() { return RobotList.far(s, x -> x.owner.equals(owner) && x.pos.closerThan(base, 60)); }
        Item out() { return job.output().get(); }
        String why() {
            var c = lv.getChunkSource().getChunkNow(X >> 4, Z >> 4);
            return "held " + AwayChunks.held() + ", forced " + lv.getForcedChunks().size() + ", chunk " + (c == null ? "gone" : c.getFullStatus()) + " " + lv.getChunkSource().getChunkDebugData(new ChunkPos(base));
        }
        boolean loaded() { return lv.areEntitiesLoaded(ChunkPos.asLong(base)); }

        void force(boolean on) {
            ChunkPos c = new ChunkPos(base);
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) lv.setChunkForced(c.x + x, c.z + z, on);
        }

        void step(int ticks, Runnable next) {
            r.after(ticks, () -> {
                try { next.run(); }
                catch (RuntimeException ex) { end(); throw ex; }
            });
        }

        void until(int ticks, java.util.function.BooleanSupplier done, Runnable then) {
            step(20, () -> {
                Away.forceShift = true;
                AwayCap.forceLimit = 0L;   // the money the check hands out is not earnings: the offline limit has its own check
                if (done.getAsBoolean() || ticks <= 0) then.run(); else until(ticks - 20, done, then);
            });
        }

        void start() {
            if (!RobotList.on()) { r.check("robotsany: switched off, nothing to check", true); r.done(); return; }
            if (restart && !r.check("robotsany: a player is online for the restart test", real != null)) { r.done(); return; }
            if (real != null) r.check("robotsany: the player is thousands of blocks from the site", Math.hypot(real.getX() - X, real.getZ() - Z) > 4000,
                    real.blockPosition().toShortString());
            force(true);
            step(100, this::build);
        }

        void build() {
            wipe();
            int bx = base.getX();
            Claim c = new Claim(Claim.Kind.DEED, -81 - idx);
            c.x0 = bx - 16; c.z0 = Z - 16; c.x1 = bx + 16; c.z1 = Z + 16;
            c.owner = owner;
            PropertyData.get(lv).deeds.add(0, c);
            for (int x = -12; x <= 12; x++) for (int z = -10; z <= 10; z++) lv.setBlock(base.offset(x, -1, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
            for (BlockPos m : machines) {
                lv.setBlock(m, Machines.PRODUCTION.get(MachineType.LASER_CUTTER).get().defaultBlockState(), 3);
                ShopRegistry.touchNow((ProductionMachineBlockEntity) lv.getBlockEntity(m));
                ShopRegistry.get(s).recs.get(lv.dimension().location() + "|" + m.asLong()).owner = owner;
            }
            lv.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
            lv.setBlock(second, Blocks.CHEST.defaultBlockState(), 3);
            lv.setBlock(crate, Ship.CRATE.get().defaultBlockState(), 3);
            ((ShipCrateBE) lv.getBlockEntity(crate)).owner = owner;
            // the crate is crammed with material nobody ordered
            Item junk = Jobs.get("body_panel").inputs().get(0).ingredient().getItems()[0].getItem();
            if (junk == job.inputs().get(0).ingredient().getItems()[0].getItem()) junk = Jobs.get("frame_rail").inputs().get(0).ingredient().getItems()[0].getItem();
            // an order for it left on the list (another check's, "crew_mill" for one) keeps it in every crate: then other material
            for (String id : List.of("copper_plate", "titanium_plate", "nickel_plate", "steel_plate", "aluminum_plate")) {
                if (Supplies.loose(s, junk)) break;
                Item other = Prices.item("indcomplex:" + id);
                if (job.inputs().stream().noneMatch(in -> in.ingredient().test(new ItemStack(other)))) junk = other;
            }
            r.check("robotsany: the crate is full of material nobody ordered", Supplies.loose(s, junk), Prices.idOf(junk));
            Container box = (Container) lv.getBlockEntity(crate);
            for (int i = 0; i < box.getContainerSize(); i++) box.setItem(i, new ItemStack(junk, junk.getDefaultMaxStackSize()));
            for (int i = 0; i < 4; i++) {
                AutomatonEntity a = Automation.SHOP_ROBOT.get().create(lv);
                a.moveTo(bx - 3 + 2 * i + .5, Y, Z + .5, 0, 0);
                a.owner = owner;
                a.ownerName = p.getGameProfile().getName();
                lv.addFreshEntity(a);
                a.startAuto();
                a.posA = chest; a.posB = chest;
            }
            EconData e = EconData.get(s);
            for (String sup : Catalog.suppliers()) e.meet(owner, sup);
            e.rep.put(owner, 100000);
            Crew.credit(s, account, 2_000_000, "check");
            ManageData d = ManageData.get(s);
            ManageData.Account a = d.of(account);
            ManageData.Hire h = new ManageData.Hire();
            h.id = d.nextId++; h.role = StaffRole.MANAGER.name(); h.name = "Check"; h.lastDay = net.indcomplex.core.Days.of(lv);
            a.staff.add(h);
            a.auto = false;
            d.crates.put(account, crate.asLong());
            d.setDirty();
            if (built != null) built.run();
            else step(60, restart ? this::take : this::listed);
        }

        /** The load check's order for this site, its material already in the chest. */
        void work() {
            Container c = (Container) lv.getChunk(chest).getBlockEntity(chest);
            int slot = 0;
            for (var in : job.inputs()) {
                Item item = in.ingredient().getItems()[0].getItem();
                for (int left = in.count() * 12; left > 0 && slot < c.getContainerSize(); left -= item.getDefaultMaxStackSize())
                    c.setItem(slot++, new ItemStack(item, Math.min(left, item.getDefaultMaxStackSize())));
            }
            ContractBoard b = ContractBoard.get(s);
            ContractBoard.Contract k = new ContractBoard.Contract();
            k.id = ID + 1 + idx; k.kind = ContractBoard.QUICK; k.state = ContractBoard.S_BIDDING; k.item = Prices.idOf(out()); k.issuer = "meridian_motors";
            k.qty = job.outCount() * 8; k.minGrade = -1; k.budget = 500_000;
            k.closeAt = net.indcomplex.economy.Bank.now(s) + 20L * 3600;
            b.contracts.removeIf(x -> x.id == k.id);
            b.contracts.add(k);
            b.setDirty();
            r.check("robotsany: site " + (idx + 1) + " has its order", om().create(owner, Order.QUICK, k.id, k.item, k.qty) != null);
        }

        void clearSite() {
            wipe();
            for (int x = -12; x <= 12; x++) for (int z = -10; z <= 10; z++) lv.setBlock(base.offset(x, -1, z), Blocks.AIR.defaultBlockState(), 3);
        }

        void listed() {
            force(false);
            until(900, () -> !loaded() && far().size() == 4, () -> {
                r.check("robotsany: with the site unloaded all 4 robots are listed with their place", far().size() == 4 && recs().size() == 4, "far " + far().size() + ", listed " + recs().size() + ", loaded " + loaded() + ", " + why());
                int shown = 0;
                for (Tag t : ShopServer.snapshot(p, "", "").getList("crew", Tag.TAG_COMPOUND))
                    if (((CompoundTag) t).getBoolean("farbot") && ((CompoundTag) t).getString("status").contains("Far away at")) shown++;
                r.check("robotsany: Shop floor crew shows them far away", shown >= 4, shown);
                long rows = net.indcomplex.hq.Hq.rows(p, net.indcomplex.hq.Tab.ROBOTS).stream().filter(x -> x.detail().contains("Far away at")).count();
                r.check("robotsany: headquarters robots tab shows them", rows >= 4, rows);
                if (real == null) AwayChunks.pretend.add(owner);
                RobotList.Rec one = far().isEmpty() ? null : far().get(0);
                if (one == null) { end(); return; }
                ShopServer.farRobot(p, one.id.toString(), "stop");
                until(600, () -> one.pending.isEmpty(), () -> {
                    r.check("robotsany: Stop from away is applied", one.pending.isEmpty() && !one.auto, one.pending);
                    net.indcomplex.shop.AutoAssign.all(p, "allauto");
                    until(600, () -> recs().stream().allMatch(x -> x.auto && x.pending.isEmpty()), () -> {
                        r.check("robotsany: All robots: Auto from away switches all 4", recs().stream().filter(x -> x.auto).count() == 4, recs().stream().filter(x -> x.auto).count());
                        take();
                    });
                });
            });
        }

        void take() {
            if (restart) force(false);
            if (real == null) { AwayChunks.pretend.add(owner); r.check("robotsany: nobody online, the owner's presence is pretended", true); }
            ManageData.get(s).of(account).auto = true;
            // one finished part already lies in the second chest: it has to be collected
            until(900, () -> restart || lv.getBlockEntity(second) != null, () -> {
                ((Container) lv.getBlockEntity(second)).setItem(0, new ItemStack(out(), 1));
                qty = job.outCount() * 3 + 1;
                ContractBoard b = ContractBoard.get(s);
                b.contracts.removeIf(c -> c.id == ID);
                ContractBoard.Contract c = new ContractBoard.Contract();
                c.id = ID; c.kind = ContractBoard.QUICK; c.state = ContractBoard.S_BIDDING; c.item = Prices.idOf(out()); c.issuer = "meridian_motors";
                c.qty = qty; c.minGrade = -1; c.budget = 500_000;
                c.closeAt = net.indcomplex.economy.Bank.now(s) + 20L * 3600;
                b.contracts.add(c);
                b.setDirty();
                money = Crew.balance(s, account);
                order = om().create(owner, Order.QUICK, ID, c.item, c.qty);
                if (!r.check("robotsany: the order is taken while the robots are far away", order != null)) { end(); return; }
                if (restart) {
                    step(200, () -> {
                        r.check("robotsany: before the restart the site is held", AwayChunks.held() > 0, "held " + AwayChunks.held() + ", " + order.state + " " + order.note);
                        r.done();
                    });
                } else watch();
            });
        }

        void after() {
            order = om().orders(owner).stream().filter(o -> o.contractId == ID).findFirst().orElse(null);
            if (!r.check("robotsany: the order and 4 robots are still there after the restart", order != null && recs().size() == 4, "robots " + recs().size())) { r.done(); return; }
            r.check("robotsany: the player is thousands of blocks from the site", real != null && Math.hypot(real.getX() - X, real.getZ() - Z) > 4000);
            money = Crew.balance(s, account);
            watch();
        }

        void watch() {
            int[] ticks = {0}, held = {0};
            boolean[] roomKept = {false};
            until(11000, () -> {
                held[0] = Math.max(held[0], AwayChunks.held());
                if ((ticks[0] += 20) % 600 == 0) net.indcomplex.IndComplex.LOG.info("CHECK robotsany .. {}s order {} {} held {}", ticks[0] / 20, order.state, order.note, AwayChunks.held());
                if (lv.getChunkSource().getChunkNow(X >> 4, Z >> 4) != null && lv.getBlockEntity(crate) instanceof Container box)
                    for (int i = 0; i < box.getContainerSize(); i++) roomKept[0] |= box.getItem(i).isEmpty();
                // the truck needs a quarter of an hour for 8000 blocks: it is let arrive at once
                if (order.state == Order.State.SHIPPING)
                    for (var x : net.indcomplex.ship.ShipData.get(s).list) if (x.contractId == ID && x.eta > net.indcomplex.economy.Bank.now(s)) x.eta = net.indcomplex.economy.Bank.now(s);
                return order.state.over();
            }, () -> {
                r.check("robotsany: bought, made, packed, shipped from away", order.state == Order.State.DONE, order.state + " " + order.note);
                r.check("robotsany: the manager bought the material", Supplies.boughtLines(s, account) > 0);
                r.check("robotsany: the full crate was given room", roomKept[0]);
                long now = Crew.balance(s, account);
                r.check("robotsany: paid", now > money, money + " -> " + now);
                r.check("robotsany: 4 robots still listed", recs().size() == 4, recs().size());
                r.check("robotsany: chunk limit kept", held[0] > 0 && held[0] <= net.indcomplex.core.Config.siteChunksPerOwner() + 4, held[0]);
                ManageData.get(s).of(account).auto = false;
                for (Order o : new ArrayList<>(om().orders(owner))) if (!o.state.over()) om().cancel(o.id);
                step(300, () -> {
                    r.check("robotsany: nothing left to do, the site is let go", AwayChunks.held() == 0, AwayChunks.held());
                    end();
                });
            });
        }

        /** Takes away what an earlier run left. */
        void wipe() {
            for (Order o : new ArrayList<>(om().orders(owner))) if (o.contractId >= ID && o.contractId <= ID + 3) om().cancel(o.id);
            for (var a : lv.getEntitiesOfClass(AutomatonEntity.class, new net.minecraft.world.phys.AABB(base).inflate(40))) a.discard();
            for (BlockPos b : new BlockPos[]{chest, second, crate}) if (lv.getBlockEntity(b) instanceof Container c) c.clearContent();
            for (BlockPos b : new BlockPos[]{chest, second, crate, machines.get(0), machines.get(1)}) lv.setBlock(b, Blocks.AIR.defaultBlockState(), 3);
            PropertyData.get(lv).deeds.removeIf(c -> owner.equals(c.owner) && c.x0 == base.getX() - 16);
            Supplies.forget(s, owner, account);
            ManageData d = ManageData.get(s);
            ManageData.Account a = d.accounts.get(account);
            if (a != null) a.staff.removeIf(h -> h.name.equals("Check"));
            if (real == null) d.accounts.remove(account);
            d.setDirty();
            ContractBoard.get(s).contracts.removeIf(c -> c.id >= ID && c.id <= ID + 3);
        }

        void end() {
            Away.forceShift = null;
            AwayCap.forceLimit = null;
            AwayChunks.pretend.clear();
            force(true);
            r.after(100, () -> {
                wipe();
                for (int x = -12; x <= 12; x++) for (int z = -10; z <= 10; z++) lv.setBlock(base.offset(x, -1, z), Blocks.AIR.defaultBlockState(), 3);
                force(false);
                r.done();
            });
        }
    }
}
