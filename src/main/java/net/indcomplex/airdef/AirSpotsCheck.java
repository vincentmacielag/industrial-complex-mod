/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.airdef;

import com.mojang.authlib.GameProfile;
import net.indcomplex.business.BizData;
import net.indcomplex.core.Checks;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.EconData;
import net.indcomplex.hq.Outcome;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.ship.heli.FlightData;
import net.indcomplex.ship.heli.Heli;
import net.indcomplex.ship.heli.PadBuy;
import net.indcomplex.ship.heli.PadJob;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.*;

/** /indc check airspots: a test plot far out, spots found and bought by a stand-in player, every refusal and refund, then everything is removed. */
final class AirSpotsCheck {
    private AirSpotsCheck() {}
    private static final int X = 26000, Z = 24000, Y = 120, SIZE = 112, ID = 990101;

    static void run(Checks.Report r) { new Run(r).start(); }

    private static final class Run {
        final Checks.Report r;
        final MinecraftServer sv;
        final ServerLevel ow;
        final PropertyData pd;
        final ServerPlayer p, other;
        final Claim a, tiny, far;
        final long[] paid = {0};
        final boolean[] poor = {false};
        final Set<Long> forced;
        Hooks.Money was;
        long bank0;

        Run(Checks.Report r) {
            this.r = r;
            sv = r.server; ow = sv.overworld(); pd = PropertyData.get(ow);
            p = player("airspots-check"); other = player("airspots-stranger");
            a = deed(ID, X, Z, SIZE); tiny = deed(ID + 1, X - 400, Z, 40); far = deed(ID + 2, X + 2000, Z, 80);
            forced = new HashSet<>(ow.getForcedChunks());
        }
        ServerPlayer player(String name) {
            GameProfile who = new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name);
            ServerPlayer s = new ServerPlayer(sv, ow, who, net.minecraft.server.level.ClientInformation.createDefault());
            s.connection = FakePlayerFactory.get(ow, who).connection;
            s.moveTo(X + 4.5, Y + 1, Z + 4.5);
            return s;
        }
        Claim deed(int n, int x, int z, int size) {
            Claim c = new Claim(Claim.Kind.DEED, n);
            c.x0 = x; c.z0 = z; c.x1 = x + size - 1; c.z1 = z + size - 1; c.owner = p.getUUID(); c.ownerName = "airspots-check";
            return c;
        }
        void force(boolean on) {
            for (int cx = (X - 32) >> 4; cx <= (X + SIZE + 32) >> 4; cx++) for (int cz = (Z - 32) >> 4; cz <= (Z + SIZE + 32) >> 4; cz++) ow.setChunkForced(cx, cz, on);
        }
        void ground() {
            BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
            for (int x = a.x0; x <= a.x1; x++) for (int z = a.z0; z <= a.z1; z++) for (int y = Y - 1; y <= Y + 12; y++)
                ow.setBlock(q.set(x, y, z), (y == Y ? Blocks.GRASS_BLOCK : y < Y ? Blocks.DIRT : Blocks.AIR).defaultBlockState(), 2);
        }

        void start() {
            force(true);
            ground();
            pd.deeds.addAll(List.of(a, tiny, far));
            was = Hooks.charge;
            Hooks.charge = (who, amount, why) -> { if (poor[0]) return false; paid[0] += amount; return true; };
            Heli.testPlayer(p.getUUID(), p);
            PadBuy.testAnyHeight = true;
            bank0 = bank();
            r.after(40, () -> safe(this::asks));
        }
        void safe(Runnable run) {
            try { run.run(); }
            catch (Exception ex) {
                net.indcomplex.IndComplex.LOG.error("[airspots check]", ex);
                r.check("the check ran without an error", false, ex);
                finish();
            }
        }
        long bank() { return EconData.get(sv).balance(p.getUUID()); }
        AirDefData data() { return AirDefData.get(sv); }
        Map<Long, FlightData.Build> builds() { return FlightData.get(sv).builds; }
        List<AirSpots.Spot> spots() { return AirSpots.state(ow, a, PadBuy.holding(pd, a), true); }
        AirSpots.Spot spot(int n) { return spots().get(n - 1); }
        Outcome buy(int n, String item) { return AirSpots.buy(p, a, n, item, "", AirSpots.price(item) + spot(n).work()); }

        void asks() {
            for (String item : AirSpots.ITEMS) r.check(item + " has a price", AirSpots.list(item) > 1000, AirSpots.list(item));
            r.check("nothing is offered before somebody looks", !data().spots.containsKey(ID) && builds().values().stream().noneMatch(b -> b.payer().equals(p.getUUID())));
            String no = AirSpots.page(other, a, "", true, true).getString("why");
            r.check("a stranger gets a reason and no page", no.contains("owner"), no);
            no = AirSpots.page(p, tiny, "", true, true).getString("why");
            r.check("small land without a control center gets a reason", no.contains(AirDef.CENTER_NAME) && no.contains("64"), no);
            no = AirSpots.page(p, null, "", true, true).getString("why");
            r.check("no land gets a reason", !no.isEmpty());
            AirSpots.page(p, far, "", true, true, 7);
            CompoundTag second = AirSpots.page(p, a, "", true, true, 8);
            r.check("his own page looks at the ground first", second.getBoolean("busy"));
            AirSpots.Look l = AirSpots.LOOKS.get(p.getUUID());
            r.check("a page of other land takes the place of the first, and its answers carry its number", l != null && l.claim() == a.id && l.q() == 8 && second.getInt("q") == 8, l);
            wait(0);
        }
        void wait(int n) {
            if (data().spots.containsKey(ID) || n > 60) safe(this::buys);
            else r.after(10, () -> wait(n + 1));
        }

        void buys() {
            CompoundTag page = AirSpots.page(p, a, "", true, false);
            long[] first = data().spots.getOrDefault(ID, new long[0]);
            if (!r.check("a big plot gets 8 numbers, all free", first.length == AirDef.SPOTS && spots().stream().allMatch(s -> s.state().equals("free") && s.work() == 0), spots())) { finish(); return; }
            boolean apart = true;
            for (int i = 0; i < 8; i++) for (int k = 0; k < i; k++) { BlockPos q = BlockPos.of(first[i]), o = BlockPos.of(first[k]); if (Math.max(Math.abs(q.getX() - o.getX()), Math.abs(q.getZ() - o.getZ())) < 17) apart = false; }
            r.check("no two numbers share ground", apart);
            r.check("the page has all air defense things, prices and an account", page.getList("prices", Tag.TAG_COMPOUND).size() == AirSpots.ITEMS.size() && !page.getList("pay", Tag.TAG_COMPOUND).isEmpty() && page.getList("list", Tag.TAG_COMPOUND).size() == 8);

            // money
            long price = AirSpots.price("radar_dish");
            long today = net.indcomplex.economy.Bank.day(sv);
            for (String item : AirSpots.ITEMS) {
                double top = 0;
                for (int i = 0; i <= 30; i++) top = Math.max(top, net.indcomplex.economy.Prices.topAny("indcomplex:" + item, today + i));
                r.check(item + " costs at least list price + 10 percent and can never be sold for more", AirSpots.price(item) >= AirSpots.list(item) * 1.1 && AirSpots.price(item) > top, AirSpots.price(item) + " list " + AirSpots.list(item) + " best buyer " + top);
            }
            r.check("a wrong price is refused without charging", !AirSpots.buy(p, a, 1, "radar_dish", "", price - 1).ok() && paid[0] == 0);
            r.check("an unknown thing, number or land is refused without charging", !AirSpots.buy(p, a, 1, "diamond", "", 0).ok() && !AirSpots.buy(p, a, 9, "radar_dish", "", price).ok()
                    && !AirSpots.buy(p, a, 0, "radar_dish", "", price).ok() && !AirSpots.buy(p, null, 1, "radar_dish", "", price).ok() && paid[0] == 0);
            r.check("a stranger cannot buy here", !AirSpots.buy(other, a, 1, "radar_dish", "", price).ok() && paid[0] == 0);
            poor[0] = true;
            r.check("without the money nothing is ordered", !buy(1, "radar_dish").ok() && builds().get(first[0]) == null);
            poor[0] = false;
            Outcome o = buy(1, "radar_dish");
            r.check("a dish is bought once for its price", o.ok() && paid[0] == price, o.say() + " " + paid[0]);
            r.check("the same number twice is refused without charging", !buy(1, "sam_launcher").ok() && paid[0] == price);
            FlightData.Build job = FlightData.load(FlightData.get(sv).save(new CompoundTag(), sv.registryAccess()), sv.registryAccess()).builds.get(first[0]);
            r.check("the paid job survives a save and load", job != null && AirSpots.ours(job.kind()) && AirSpots.item(job.kind()).equals("radar_dish") && AirSpots.land(job.kind()).equals("DEED") && job.amount() == price, job);
            PadJob.finishNow(sv);
            BlockPos at = BlockPos.of(first[0]);
            r.check("the dish stands on its number", builds().isEmpty() && ow.getBlockState(at.above()).getBlock().getDescriptionId().endsWith(".radar_dish")
                    && ow.getBlockState(at).equals(AirSpots.hardstand(0, 0)), ow.getBlockState(at.above()));
            r.check("a taken number is refused without charging", !spot(1).state().equals("free") && !spot(1).why().isEmpty() && !buy(1, "sam_launcher").ok() && paid[0] == price, spot(1));

            // the dish is destroyed: its empty concrete does not block the number, and the crew builds there again
            ow.setBlock(at.above(), Blocks.AIR.defaultBlockState(), 3);
            r.check("a destroyed dish frees its number", spot(1).state().equals("free") && spot(1).work() == 0, spot(1));
            long before = paid[0];
            o = buy(1, "radar_dish");
            PadJob.finishNow(sv);
            r.check("and a new one is set up there", o.ok() && paid[0] - before == price && builds().isEmpty() && ow.getBlockState(at.above()).getBlock().getDescriptionId().endsWith(".radar_dish"), o.say());

            // the big one, every cell
            paid[0] = 0;
            o = buy(2, AirDef.BATTERY);
            PadJob.finishNow(sv);
            at = BlockPos.of(first[1]);
            Direction f = AirSpots.facing(ow, at);
            int big = 0;
            for (BlockPos q : BlockPos.betweenClosed(at.offset(-8, 1, -8), at.offset(8, 6, 8))) if (ow.getBlockState(q).getBlock() instanceof AirBigBlock || ow.getBlockState(q).getBlock() instanceof AirFillerBlock) big++;
            r.check("the battery stands whole on its number", o.ok() && big == 3 * 4 * 11, o.say() + " cells " + big);
            BlockPos mid = new BlockPos((a.x0 + a.x1) / 2, Y, (a.z0 + a.z1) / 2);
            r.check("it looks away from the middle of the land", at.relative(f, 8).distSqr(mid) >= at.distSqr(mid), f);

            // something is put on the finished pad: all money back to the account that paid, here a company
            BizData firms = BizData.get(sv);
            BizData.Biz firm = new BizData.Biz();
            firm.id = "airspots-check"; firm.name = "airspots-check"; firm.balance = 5_000_000; firm.members.put(p.getUUID(), BizData.OWNER);
            firms.biz.put(firm.id, firm);
            paid[0] = 0;
            o = AirSpots.buy(p, a, 3, AirDef.ARRAY_RADAR, firm.id, AirSpots.price(AirDef.ARRAY_RADAR));
            r.check("a company can pay", o.ok() && paid[0] == 0 && firm.balance == 5_000_000 - AirSpots.price(AirDef.ARRAY_RADAR), o.say() + " " + firm.balance);
            at = BlockPos.of(first[2]);
            for (int i = 0; i < 12 && builds().get(first[2]) != null; i++) PadJob.step(sv, builds().get(first[2]), 400, true);
            ow.setBlockAndUpdate(at.above(), Blocks.CHEST.defaultBlockState());
            PadJob.finishNow(sv);
            r.check("blocked pad: the chest stays, the company has all its money back", builds().isEmpty() && firm.balance == 5_000_000 && ow.getBlockState(at.above()).is(Blocks.CHEST), firm.balance);
            firms.biz.remove(firm.id);
            r.check("a chest on a number: refused with the reason, not charged", spot(3).state().equals("blocked") && !buy(3, "radar_dish").ok() && paid[0] == 0, spot(3));

            // calling the crew off
            o = buy(4, "sam_launcher");
            long cost = paid[0], had = bank();
            r.check("a stranger cannot call the crew off", o.ok() && !AirSpots.stop(other, first[3]).ok() && builds().containsKey(first[3]));
            r.check("called off on flat ground: everything back", AirSpots.stop(p, first[3]).ok() && bank() - had == cost && builds().isEmpty(), bank() - had);
            r.check("the number is free again", spot(4).state().equals("free"), spot(4));

            // the ground changes: the number stays, the price moves, nothing is paid at the old price
            at = BlockPos.of(first[4]);
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) for (int y = 0; y <= 5; y++) ow.setBlock(at.offset(x, y, z), (y == 5 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), 2);
            paid[0] = 0;
            AirSpots.Spot s = spot(5);
            o = AirSpots.buy(p, a, 5, "sam_launcher", "", AirSpots.price("sam_launcher"));
            r.check("a hill grew on it: same number, levelling is added, the old price is refused", s.state().equals("free") && s.work() > 0 && s.at().getX() == at.getX() && !o.ok() && o.say().contains("price") && paid[0] == 0, s + " " + o.say());
            o = buy(5, "sam_launcher");
            job = builds().values().stream().filter(b -> b.payer().equals(p.getUUID())).findFirst().orElse(null);
            r.check("the new price is paid", o.ok() && job != null && paid[0] == AirSpots.price("sam_launcher") + s.work(), o.say());
            if (job != null) {
                PadJob.step(sv, job, 145, false);
                had = bank();
                AirSpots.stop(p, job.base());
                long back = bank() - had;
                r.check("called off half way: only the levelling already done is kept", back < paid[0] && back >= paid[0] - s.work() && back > AirSpots.price("sam_launcher"), back + " of " + paid[0]);
            }

            // levelled first, then something is put on the pad: the levelling is kept, the rest goes back
            paid[0] = 0;
            s = spot(5);
            o = buy(5, "sam_launcher");
            job = builds().values().stream().filter(b -> b.payer().equals(p.getUUID())).findFirst().orElse(null);
            if (r.check("the hill is bought again", o.ok() && job != null && s.work() > 0, o.say())) {
                long key = job.base();
                for (int i = 0; i < 12 && builds().get(key) != null && builds().get(key).cursor() < 289; i++) PadJob.step(sv, builds().get(key), 145, true);
                had = bank();
                BlockPos lid = BlockPos.of(key).above();
                ow.setBlockAndUpdate(lid, Blocks.CHEST.defaultBlockState());
                PadJob.finishNow(sv);
                r.check("no free levelling: only the price of the launcher comes back", builds().isEmpty() && bank() - had == paid[0] - s.work(), (bank() - had) + " of " + paid[0] + ", levelling " + s.work());
                ow.setBlockAndUpdate(lid, Blocks.AIR.defaultBlockState());
            }

            // the land changes hands under a paid job
            paid[0] = 0;
            o = buy(6, "radar_dish");
            had = bank();
            a.owner = other.getUUID();
            PadJob.finishNow(sv);
            r.check("the land was sold while the crew worked: job gone, money back to who paid", o.ok() && builds().isEmpty() && bank() - had == paid[0], bank() - had);
            r.check("the old owner cannot buy there", !AirSpots.buy(p, a, 7, "radar_dish", "", price).ok());
            a.owner = p.getUUID();
            r.check("numbers never moved", Arrays.equals(first, data().spots.get(ID)));
            AirSpots.find(ow, a, PadBuy.holding(pd, a));
            long[] more = data().spots.get(ID);
            r.check("a blocked number does not use up one of the 8: a new one is found behind the old ones", more.length == 9 && Arrays.equals(first, Arrays.copyOf(more, 8)) && spot(9).state().equals("free"), more.length + " " + spots());

            // far away: no spot is paid before its ground was really looked at, and nobody waits for it
            BlockPos q = new BlockPos(far.x0 + 40, 70, far.z0 + 40);
            data().spots.put(ID + 2, new long[]{q.asLong()});
            paid[0] = 0;
            boolean there = ChunkGate.hasBlock(ow, q.getX(), q.getZ());
            long t = System.nanoTime();
            o = AirSpots.buy(p, far, 1, "radar_dish", "", price);
            long ms = (System.nanoTime() - t) / 1_000_000;
            r.check("far away: asked to press again, not charged, no wait", !there && !o.ok() && paid[0] == 0 && o.say().contains("Nothing was charged") && ms < 200, there + " " + o.say() + " " + ms + " ms");
            far(0);
        }
        void far(int n) {
            Outcome o = AirSpots.buy(p, far, 1, "radar_dish", "", 1);   // a wrong price: this never pays
            if (o.say().contains("Nothing was charged") && n < 60) { r.after(10, () -> safe(() -> far(n + 1))); return; }
            r.check("far away: the ground is there soon after", !o.ok() && !o.say().contains("Nothing was charged") && paid[0] == 0, o.say());
            // natural ground, measured for real: in slices, never one long stop
            PadBuy.testAnyHeight = false;
            AirSpots.slowest = 0;
            AirSpots.page(p, far, "", true, true);
            r.after(20, () -> safe(() -> natural(0)));
        }
        void natural(int n) {
            if (AirSpots.LOOKS.containsKey(p.getUUID()) && n < 70) { r.after(20, () -> safe(() -> natural(n + 1))); return; }
            long t = System.nanoTime();
            CompoundTag page = AirSpots.page(p, far, "", true, false);
            long ms = (System.nanoTime() - t) / 1_000_000, slice = AirSpots.slowest / 1_000_000;
            r.check("natural ground: looked at in slices, the server never stops for long", n < 70 && slice < 150 && ms < 150, "slowest slice " + slice + " ms, page " + ms + " ms, after " + n * 20 + " ticks, numbers " + data().spots.get(ID + 2).length + " " + page.getString("none"));
            force(false);
            Set<Long> now = new HashSet<>(ow.getForcedChunks());
            r.check("no chunk stays forced", now.equals(forced), now.size() + " / " + forced.size());
            force(true);
            finish();
        }

        void finish() {
            Hooks.charge = was;
            PadBuy.testAnyHeight = false;
            builds().values().removeIf(b -> b.payer().equals(p.getUUID()));
            FlightData.get(sv).notes.remove(p.getUUID());
            FlightData.get(sv).setDirty();
            ground();   // takes the units down
            data().spots.keySet().removeAll(List.of(ID, ID + 1, ID + 2));
            data().units.keySet().removeIf(k -> { BlockPos q = BlockPos.of(k); return q.getX() >= a.x0 && q.getX() <= a.x1 && q.getZ() >= a.z0 && q.getZ() <= a.z1; });
            data().setDirty();
            AirSpots.clear();
            EconData.get(sv).add(p.getUUID(), bank0 - bank(), "check over", 0);
            Heli.testPlayer(p.getUUID(), null);
            pd.deeds.removeIf(c -> c.id >= ID && c.id <= ID + 2);
            pd.setDirty();
            force(false);
            r.done();
        }
    }
}
