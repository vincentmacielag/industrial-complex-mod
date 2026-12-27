/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.power;

import com.mojang.authlib.GameProfile;
import net.indcomplex.business.BizData;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Bank;
import net.indcomplex.manage.Crew;
import net.indcomplex.hq.my.Line;
import net.indcomplex.hq.my.Lines;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.turnkey.power.SiteData;
import net.indcomplex.turnkey.power.SitePower;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.List;
import java.util.UUID;

/** "/indc check waterpump": who may install a pump, what it costs and who pays, install on all, a long run on fuel alone, saving, breaking and placing again. */
final class TurbinePumpCheck {
    private TurbinePumpCheck() {}

    static void register() {
        Checks.add("waterpump", r -> {
            if (!TurbinePump.on()) { r.check("switched off on this server, not run", true); r.done(); return; }
            ServerLevel ow = r.server.overworld();
            BlockPos s = ow.getSharedSpawnPos(), o = new BlockPos(s.getX() + 2600, 200, s.getZ() - 2400);
            force(ow, o, true);
            r.after(100, () -> {
                try { run(r, ow, o); }
                finally { force(ow, o, false); r.done(); }
            });
        });
    }

    private static void force(ServerLevel ow, BlockPos o, boolean on) {
        for (int x = o.getX() - 40 >> 4; x <= o.getX() + 40 >> 4; x++) for (int z = o.getZ() - 40 >> 4; z <= o.getZ() + 40 >> 4; z++) ow.setChunkForced(x, z, on);
    }

    private static ServerPlayer who(ServerLevel ow, String name) { return FakePlayerFactory.get(ow, new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name)); }
    private static long has(ServerPlayer p) { return Crew.balance(p.server, "p:" + p.getUUID()); }
    private static void money(ServerPlayer p, long to) { EconData.get(p.server).add(p.getUUID(), to - has(p), "check", Bank.day(p.server)); }

    private static Claim claim(PropertyData pd, ServerPlayer owner, BlockPos a, BlockPos b) {
        Claim c = new Claim(Claim.Kind.EXT, pd.nextDeed++);
        c.x0 = a.getX(); c.z0 = a.getZ(); c.x1 = b.getX(); c.z1 = b.getZ();
        c.owner = owner.getUUID(); c.ownerName = owner.getGameProfile().getName(); c.lotKind = "workshop";
        pd.exts.add(0, c);
        return c;
    }

    private static GeneratorBE turbine(ServerLevel ow, BlockPos at, ItemStack from) {
        GeneratorBlock b = (GeneratorBlock) Power.GENS.get(Gen.STEAM).get();
        ow.setBlock(at, b.defaultBlockState(), 3);
        b.setPlacedBy(ow, at, ow.getBlockState(at), null, from);
        GeneratorBE be = (GeneratorBE) ow.getBlockEntity(at);
        PowerGrid.addGen(ow, be);
        return be;
    }

    private static void tick(ServerLevel ow, GeneratorBE be) { GeneratorBE.serverTick(ow, be.getBlockPos(), be.getBlockState(), be); }

    private static void run(Checks.Report r, ServerLevel ow, BlockPos o) {
        ServerPlayer p = who(ow, "pump_owner"), partner = who(ow, "pump_partner"), stranger = who(ow, "pump_stranger");
        PropertyData pd = PropertyData.get(ow);
        BizData bd = BizData.get(r.server);
        long[] had = {has(p), has(partner), has(stranger)};
        BlockPos a = o, b = o.offset(0, 0, 10), c = o.offset(20, 0, 0), d = o.offset(-20, 0, 0);
        Claim mine = claim(pd, p, o.offset(-9, 0, -9), o.offset(9, 0, 16)), next = claim(pd, p, o.offset(10, 0, -9), o.offset(30, 0, 16)), other = claim(pd, stranger, o.offset(-30, 0, -9), o.offset(-10, 0, 16));
        mine.partners.put(partner.getUUID(), "pump_partner");
        String firm = "pump_check_firm";
        final long one = TurbinePump.PRICE;
        try {
            GeneratorBE A = turbine(ow, a, ItemStack.EMPTY), B = turbine(ow, b, ItemStack.EMPTY), C = turbine(ow, c, ItemStack.EMPTY), D = turbine(ow, d, ItemStack.EMPTY);
            r.check("a new turbine has no pump", !A.pump && A.water == 0);
            CompoundTag old = A.saveWithoutMetadata(ow.registryAccess());
            r.check("without a pump nothing new is saved, so an old save reads as no pump", !old.contains("pump"));
            A.fuel = 1000;
            tick(ow, A);
            r.check("without a pump and water it stands still and says so", !A.running && PowerNet.genTag(p, A).getString("why").contains("water"), PowerNet.genTag(p, A).getString("why"));

            // who may
            money(p, 100_000); money(partner, 100_000); money(stranger, 100_000);
            String no = TurbinePump.install(stranger, ow, a, false, one), noAll = TurbinePump.install(stranger, ow, a, true, 3 * one);
            r.check("a stranger cannot install, one or all, and pays nothing", !no.isEmpty() && !noAll.isEmpty() && !A.pump && !B.pump && !C.pump && has(stranger) == 100_000 && has(p) == 100_000, no);
            TurbinePump.forget(stranger);
            r.check("his button is off and says why", PowerNet.genTag(stranger, A).getString("pumpWhy").equals(no) && PowerNet.genTag(stranger, A).getInt("pumpN") == 0);

            // money
            TurbinePump.forget(p);
            CompoundTag t = PowerNet.genTag(p, A);
            r.check("three of his turbines have none, the neighbour's is not counted", t.getInt("pumpN") == 3 && t.getLong("pumpAll") == 3 * one, t.getInt("pumpN"));
            money(p, one - 1);
            r.check("a dollar short: nothing happens and the button says why", !TurbinePump.install(p, ow, a, false, one).isEmpty() && !A.pump && has(p) == one - 1 && !PowerNet.genTag(p, A).getString("pumpWhy").isEmpty());
            money(p, 100_000);
            r.check("another price than shown is never taken", !TurbinePump.install(p, ow, a, false, one - 1).isEmpty() && !TurbinePump.install(p, ow, a, true, 2 * one).isEmpty() && has(p) == 100_000 && !A.pump);
            A.water = 0;
            String ok = TurbinePump.install(p, ow, a, false, one);
            r.check("the owner installs one and pays once", ok.isEmpty() && A.pump && !B.pump && has(p) == 100_000 - one, ok + " " + has(p));
            r.check("a second press charges nothing", !TurbinePump.install(p, ow, a, false, one).isEmpty() && has(p) == 100_000 - one);
            TurbinePump.forget(p);
            t = PowerNet.genTag(p, A);
            r.check("its screen: pump installed, two more to do, no water in the fuel line", t.getBoolean("pump") && t.getInt("pumpN") == 2 && !t.getString("fuelText").toLowerCase().contains("water"), t.getString("fuelText"));
            r.check("a bucket is not taken any more", A.addFuel(ItemStack.EMPTY, true) == 0);

            r.check("a partner pays with his own money, and only on land he is a partner of", TurbinePump.without(partner, ow, A).size() == 1 && TurbinePump.install(partner, ow, a, true, one).isEmpty()
                    && B.pump && !C.pump && has(partner) == 100_000 - one && has(p) == 100_000 - one, has(partner));
            B.pump = false; B.water = 0;
            r.check("install on all: the two that are left, paid once", TurbinePump.install(p, ow, a, true, 2 * one).isEmpty() && B.pump && C.pump && !D.pump && has(p) == 100_000 - 3 * one && has(stranger) == 100_000, has(p));
            r.check("again: every turbine has one, nothing is paid", !TurbinePump.install(p, ow, a, true, 0).isEmpty() && has(p) == 100_000 - 3 * one);

            // company land
            BizData.Biz biz = new BizData.Biz();
            biz.id = firm; biz.name = "Pump Check Works"; biz.balance = 50_000;
            biz.members.put(p.getUUID(), BizData.OWNER); biz.names.put(p.getUUID(), "pump_owner");
            bd.biz.put(firm, biz);
            next.biz = firm;
            C.pump = false;
            r.check("on company land the company pays for its member", TurbinePump.install(p, ow, c, false, one).isEmpty() && C.pump && biz.balance == 50_000 - one && has(p) == 100_000 - 3 * one, biz.balance);
            next.biz = "";
            bd.biz.remove(firm);

            // the Power page
            if (PowerBiz.on()) {
                PowerBiz.seen(r.server, B);
                B.pump = false;
                Line line = Lines.all().stream().filter(x -> x.id().equals("power")).findFirst().orElseThrow();
                String acc = "p:" + p.getUUID();
                CompoundTag args = null;
                for (var row : line.rows(p, acc, Line.Page.JOBS)) for (var x : row.actions()) if (x.id().equals("pump") && x.args().getLong("pos") == b.asLong()) args = x.args();
                long before = has(p);
                r.check("the Power page installs one for the same price", args != null && line.act(p, acc, "pump", args).ok() && B.pump && has(p) == before - one, args);
            }

            // a long time on fuel alone: ten full tanks, ten real hours
            A.fuel = 0; A.water = 0;
            int stopped = 0, tanks = 10;
            for (int i = 0; i < tanks; i++) {
                A.fuel = A.gen.cap;
                for (int k = 0; k < A.gen.cap; k++) { tick(ow, A); if (!A.running) stopped++; }
            }
            r.check("ten hours of running on fuel alone: never stopped, fuel used as before", stopped == 0 && A.fuel == 0 && A.water == A.gen.cap, stopped + " stops, fuel " + A.fuel);
            tick(ow, A);
            String why = PowerNet.genTag(p, A).getString("why");
            r.check("out of fuel it stops and asks for fuel only", !A.running && why.equals("Needs fuel"), why);

            // unwatched for a long time, as a turbine a builder placed in a generator spot
            A.fuel = A.gen.cap;
            tick(ow, A);
            SiteData.Gen g = new SiteData.Gen();
            g.tier = Gen.STEAM.ordinal(); g.fuel = A.fuel; g.water = A.water; g.running = true; g.last = ow.getGameTime() - 50_001;
            SiteData.get(ow).gens.put(a.asLong(), g);
            SitePower.before(ow, A);
            SitePower.after(ow, A);   // as the game does: the gap is written down as burnt
            int left = A.fuel;
            tick(ow, A);
            r.check("a site turbine nobody watched burnt its fuel, not its water", left == A.gen.cap - 1 - 50_000 && A.running && A.water == A.gen.cap, left + " " + A.water);
            SiteData.get(ow).gens.remove(a.asLong());

            // saving
            CompoundTag saved = A.saveWithFullMetadata(ow.registryAccess());
            BlockEntity back = BlockEntity.loadStatic(a, A.getBlockState(), saved, ow.registryAccess());
            r.check("saved and loaded: the pump is there", back instanceof GeneratorBE x && x.pump && x.water == x.gen.cap && x.fuel == A.fuel);
            saved.remove("pump");
            r.check("an old save loads without a pump", BlockEntity.loadStatic(a, A.getBlockState(), saved, ow.registryAccess()) instanceof GeneratorBE x && !x.pump && x.fuel == A.fuel);

            // broken and placed again
            List<ItemStack> drop = Block.getDrops(A.getBlockState(), ow, a, A);
            r.check("broken: one turbine item with the pump in it", drop.size() == 1 && TurbinePump.in(drop.get(0)), drop);
            r.check("a turbine without a pump drops a plain one", Block.getDrops(D.getBlockState(), ow, d, D).stream().noneMatch(TurbinePump::in));
            ow.removeBlock(a, false);
            GeneratorBE again = turbine(ow, a, drop.get(0));
            r.check("placed again it has its pump, free", again.pump && again.water == again.gen.cap);
            ow.removeBlock(a, false);
        } finally {
            for (BlockPos k : List.of(a, b, c, d)) {
                ow.removeBlock(k, false);
                for (BlockPos q : BlockPos.betweenClosed(k.offset(-4, 0, -4), k.offset(4, 3, 4))) if (!ow.isEmptyBlock(q)) ow.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
            }
            PowerBiz.forget(r.server, mine);
            pd.exts.removeAll(List.of(mine, next, other));
            bd.biz.remove(firm);
            money(p, had[0]); money(partner, had[1]); money(stranger, had[2]);
            pd.setDirty(); bd.setDirty();
        }
    }
}
