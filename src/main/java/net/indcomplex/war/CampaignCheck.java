/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.war;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.factions.FactionData;
import net.indcomplex.factions.Sides;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.shop.ShopRegistry;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.nio.charset.StandardCharsets;
import java.util.*;

/** /indc check campaign: a country against a player, every step of it, with test players and test land that are removed again. /indccamp: operator tool. */
final class CampaignCheck {
    private CampaignCheck() {}

    static void register() {
        Checks.add("campaign", CampaignCheck::run);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(CampaignCheck::commands);
    }

    private static final int M = Threat.MINUTE;
    private static ServerPlayer fake(MinecraftServer s, String n) {
        return FakePlayerFactory.get(s.overworld(), new GameProfile(UUID.nameUUIDFromBytes(("camp-" + n).getBytes(StandardCharsets.UTF_8)), n));
    }
    private static ShopRegistry.Rec machine(ServerPlayer p, int x, int z) {
        ShopRegistry.Rec r = new ShopRegistry.Rec();
        r.pos = new BlockPos(x, -60, z); r.owner = p.getUUID(); r.snap.putString("typeId", "cnc_mill"); r.snap.putString("type", "CNC mill");
        ShopRegistry.get(p.server).recs.put(r.key(), r);
        return r;
    }
    private static Claim land(ServerPlayer p, int id, int x, int z) {
        Claim c = new Claim(Claim.Kind.DEED, id);
        c.owner = p.getUUID(); c.x0 = x; c.x1 = x + 31; c.z0 = z; c.z1 = z + 31; c.y0 = p.server.overworld().getMinBuildHeight(); c.paid = 100_000;
        PropertyData d = PropertyData.get(p.serverLevel()); d.deeds.add(c); d.setDirty();
        return c;
    }
    /** Guns that defend it, as remembered from the last visit; the position is far off so the memory stays. */
    private static void guns(ServerPlayer p, String site, int points) {
        ThreatData.P t = Campaign.threat(p);
        t.seen.computeIfAbsent(site, k -> new HashMap<>()).put("d:check", new long[]{points, new BlockPos(29_000, 64, 29_000).asLong()});
    }
    private static void money(ServerPlayer p, long to) { EconData d = EconData.get(p.server); d.add(p.getUUID(), to - d.balance(p.getUUID()), "check", Bank.day(p.server)); }
    private static void own(ServerPlayer p, String id, int kind, int n) { for (int i = 0; i < n; i++) Assets.Data.get(p.server).all.put(UUID.randomUUID(), new Assets.Rec(p.getUUID(), id, kind)); }
    private static void stand(ServerPlayer p, String n, int v) { FactionData.get(p.server.overworld()).setStanding(p.getUUID(), n, v); }
    private static int st(ServerPlayer p, String n) { return FactionData.get(p.server.overworld()).getStanding(p.getUUID(), n); }
    private static void to(ServerPlayer p, long minutes) { ThreatData.P t = Campaign.threat(p); t.online = Math.max(t.online + M, minutes * M); t.online -= t.online % M; Campaign.step(p, t, 0); }
    private static long clock(ServerPlayer p) { return Campaign.threat(p).online / M; }

    private static void wipe(MinecraftServer s, ServerPlayer p) {
        Director.abortAll(p); Battles.stop(p.getUUID());
        WarData.get(s).players.remove(p.getUUID()); ThreatData.get(s).players.remove(p.getUUID()); DamageData.get(s).owners.remove(p.getUUID());
        Assets.Data.get(s).all.values().removeIf(r -> r.owner().equals(p.getUUID()));
        FactionData f = FactionData.get(s.overworld());
        for (var n : net.indcomplex.factions.Nation.list()) f.setStanding(p.getUUID(), n.id(), 0);
        PropertyData.get(s.overworld()).deeds.removeIf(c -> p.getUUID().equals(c.owner));
        net.indcomplex.business.BizData.get(s).biz.remove("campbiz");
        ShopRegistry.get(s).recs.values().removeIf(r -> p.getUUID().equals(r.owner));
        money(p, 0); p.getInventory().clearContent();
        Threat.sites(p, true);
    }

    private static void run(Checks.Report r) {
        MinecraftServer s = r.server;
        ServerPlayer p = fake(s, "CampA"), q = fake(s, "CampB");
        r.limit(3000);
        WarConfig.TEST.putAll(Map.of("attacks", 1L, "damage", 1L, "assets", 5_000_000L, "defence", 8L, "gap", 60L, "units", 24L, "ships", 2L, "planes", 2L));
        BlockPos chestPos = new BlockPos(6012, -60, 6012), wallPos = new BlockPos(6013, -60, 6012);
        var ow = s.overworld();
        var oldChest = ow.getBlockState(chestPos); var oldWall = ow.getBlockState(wallPos);
        Runnable clean = () -> {
            if (ow.getBlockEntity(chestPos) instanceof net.minecraft.world.Container ct) ct.clearContent();
            ow.setBlock(chestPos, oldChest, 3); ow.setBlock(wallPos, oldWall, 3);
            wipe(s, p); wipe(s, q); WarConfig.TEST.clear(); Campaign.dice = null;
        };
        if (!Campaign.attacks()) { r.check("lane is off here", true); clean.run(); r.done(); return; }
        try {
            wipe(s, p); wipe(s, q);
            ThreatData.P t = Campaign.threat(p); WarData.P d = Campaign.data(p);
            Campaign.dice = true;
            // ---- who can be attacked
            Claim c = land(p, 990_001, 6000, 6000); machine(p, 6010, 6010); machine(p, 6014, 6010);
            // player company, company claim, building block, and stored chest inventory for hard safety verification
            var biz = new net.indcomplex.business.BizData.Biz();
            biz.id = "campbiz"; biz.name = "Camp Test Corp"; biz.balance = 500_000;
            biz.members.put(p.getUUID(), net.indcomplex.business.BizData.OWNER);
            net.indcomplex.business.BizData.get(s).biz.put(biz.id, biz);
            Claim cBiz = land(p, 990_002, 6100, 6100); cBiz.biz = biz.id;
            ow.setBlock(wallPos, net.minecraft.world.level.block.Blocks.BRICKS.defaultBlockState(), 3);
            ow.setBlock(chestPos, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 3);
            if (ow.getBlockEntity(chestPos) instanceof net.minecraft.world.Container ct) {
                ct.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 32));
                ct.setItem(1, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 16));
            }
            String site = "claim:DEED:990001";
            stand(p, "ostrand", -80); guns(p, site, 20); money(p, 200_000); d.countryDay = 0;
            Campaign.May m = Campaign.may(p, t, true);
            r.check("a small business with guns is no target", !m.ok() && m.why().contains("too little"), m.why());
            Campaign.roll(p, t, d);
            r.check("... and nothing starts for him", d.camp == null);
            money(p, 9_000_000); t.seen.clear();
            m = Campaign.may(p, t, true); Campaign.roll(p, t, d);
            r.check("rich without defences is no target", !m.ok() && m.why().contains("defences") && d.camp == null, m.why());
            guns(p, site, 20);
            m = Campaign.may(p, t, true);
            r.check("rich with defences can be a target", m.ok() && m.sites() == 1, m.why() + " assets " + m.assets());
            stand(p, "ostrand", 0); Campaign.roll(p, t, d);
            r.check("without a reason nothing happens", d.camp == null);
            stand(q, "ostrand", -80); c.partners.put(q.getUUID(), "CampB");
            r.check("a partner on his land is no target through him", !Campaign.may(q, Campaign.threat(q), true).ok() && Campaign.anger(p, "ostrand") == null);
            c.partners.remove(q.getUUID());

            // ---- warning, ultimatum, three ways out
            stand(p, "ostrand", -80);
            Campaign.roll(p, t, d);
            r.check("a warning comes first", d.camp != null && d.camp.stage == Camp.WARNED && t.coming == null);
            to(p, clock(p) + 10); int s10 = d.camp.stage; to(p, clock(p) + 11);
            r.check("the ultimatum follows after 20 min", s10 == Camp.WARNED && d.camp.stage == Camp.ULTIMATUM && d.camp.demand >= 90_000, "demand " + d.camp.demand);
            long was = Bank.balance(p), price = Campaign.price(p, d.camp);
            String no = Campaign.pay(p, "ostrand");
            r.check("paying ends it: exact money, seven days of peace", no.isEmpty() && d.camp == null && was - Bank.balance(p) == price && d.truce.get("ostrand") > Campaign.game(p) + 6L * Director.DAY && st(p, "ostrand") >= -35, was - Bank.balance(p));
            stand(p, "ostrand", -80); Campaign.roll(p, t, d);
            r.check("no new trouble while the peace holds", d.camp == null);
            d.truce.clear(); money(p, 0); c.paid = 9_000_000;
            Campaign.roll(p, t, d); to(p, clock(p) + 21);
            r.check("without the money the demand is refused and nothing is taken", !Campaign.pay(p, "ostrand").isEmpty() && d.camp != null && Bank.balance(p) == 0);
            Campaign.promise(p, false);
            r.check("a promise to stop the arms ends it", d.camp == null && d.pledge.containsKey("ostrand"));
            r.check("the sale warning names the promise", Sides.warning(p, "valemont", 100_000).contains("promise"));
            Campaign.dice = false; int s0 = st(p, "ostrand");
            c.paid = 100_000; money(p, 9_000_000);
            // the test player is not in the player list, so the sale itself only drops the promise; the anger is the same call
            Sides.arms(s, p.getUUID(), "valemont", 100_000, "check");
            r.check("selling anyway breaks it", !d.pledge.containsKey("ostrand") && !d.truce.containsKey("ostrand") && st(p, "ostrand") <= s0 - 10 + 100 * (s0 - 10 < -100 ? 1 : 0), s0 + " to " + st(p, "ostrand"));

            // expired pledge must never falsely break
            d.pledge.put("ostrand", net.indcomplex.core.Days.of(ow) - 1);
            int stPre = st(p, "ostrand");
            String expWarn = Campaign.breaks(s, p.getUUID(), "valemont");
            Campaign.sold(s, p.getUUID(), "valemont");
            r.check("expired arms promise does not trigger broken-promise penalty", expWarn.isEmpty() && st(p, "ostrand") == stPre && !d.pledge.containsKey("ostrand"), expWarn);
            stand(p, "ostrand", -80); d.camp = null; Campaign.begin(p, t, d, "ostrand", "You are their enemy");
            to(p, clock(p) + 21); to(p, clock(p) + 31);
            r.check("no answer means strikes", d.camp.stage == Camp.STRIKES && t.coming == null);
            to(p, clock(p) + 6);
            boolean warned = t.coming != null && t.coming.warn >= 60 * 20 && t.coming.site.equals(site);
            int str = t.coming == null ? 0 : t.coming.strength, def = Threat.defence(p, t, Threat.site(p, site), "ostrand");
            r.check("a strike is announced for one site, sized to its defence", warned && str <= def, "strength " + str + " defence " + def);
            // the condition is checked again at the moment of the attack
            Facilities.Facility f = Threat.site(p, site);
            t.seen.clear();
            r.check("guns gone before it begins: called off", !Campaign.callOff(p, t, t.coming, f).isEmpty(), Campaign.callOff(p, t, t.coming, f));
            guns(p, site, 20); money(p, 100_000);
            r.check("poor before it begins: called off", !Campaign.callOff(p, t, t.coming, f).isEmpty());
            money(p, 9_000_000);
            r.check("both fine: goes on", Campaign.callOff(p, t, t.coming, f).isEmpty());
            // leaving in the middle of the fight
            t.coming.warn = 0; Threat.loggedOut(p, true); int w1 = t.coming.warn; Threat.loggedOut(p, true); int w2 = t.coming.warn; Threat.loggedOut(p, true);
            r.check("leaving in the fight pauses it twice, then numbers decide", w1 == Threat.GRACE && w2 == Threat.GRACE && t.coming.warn == -1, w1 + " " + w2 + " " + t.coming.warn);
            // saved in the middle
            t.coming.warn = 0;
            WarData wd = WarData.load(WarData.get(s).save(new CompoundTag(), s.registryAccess()), s.registryAccess());
            ThreatData td = ThreatData.load(ThreatData.get(s).save(new CompoundTag(), s.registryAccess()), s.registryAccess());
            Camp k = wd.of(p.getUUID()).camp; ThreatData.P tk = td.of(p.getUUID());
            r.check("a restart in the middle keeps the quarrel and warns again", k != null && k.enemy.equals("ostrand") && k.stage == Camp.STRIKES && tk.coming != null && tk.coming.warn == 0 && tk.coming.strength == str);
            // held and lost by numbers
            was = Bank.balance(p);
            Threat.byNumbers(p, t, t.coming, f);
            r.check("good defences hold it alone", d.camp.held == 1 && t.damaged.isEmpty() && Bank.balance(p) == was && t.coming == null, "held " + d.camp.held);
            to(p, clock(p) + 30);
            r.check("not two attacks within the hour", t.coming == null);
            to(p, clock(p) + 35);
            r.check("the next one comes later", t.coming != null);
            if (t.coming != null) {
                t.coming.strength = 200; Threat.byNumbers(p, t, t.coming, f);
                int hurt = t.damaged.size(); long cost = 0; for (var b : Threat.broken(p)) cost += b.price();
                r.check("a lost one puts machines out of order, no money, no goods", hurt > 0 && Bank.balance(p) == was && t.held.isEmpty() && ShopRegistry.get(s).recs.values().stream().filter(x -> p.getUUID().equals(x.owner)).count() == 2, hurt + " machines, repair $" + cost);
                Campaign.fix(p);
                r.check("one button repairs all of it cheaply", t.damaged.isEmpty() && was - Bank.balance(p) == cost && cost <= 50_000, was - Bank.balance(p));
                WarConfig.TEST.put("damage", 0L);
                Threat.lost(p, f, "ostrand", true);
                r.check("damage switched off: nothing breaks", t.damaged.isEmpty());
                WarConfig.TEST.put("damage", 1L);
            }
            d.camp.held = 2; d.camp.lost = 0; to(p, clock(p) + 1);
            r.check("two held strikes end it", d.camp == null && d.truce.containsKey("ostrand"));

            // ---- switched off
            d.truce.clear(); Campaign.begin(p, t, d, "ostrand", "check"); d.camp.stage = Camp.STRIKES; d.camp.next = 0; d.lastAttack = -1; to(p, clock(p) + 1);
            boolean on = t.coming != null; WarConfig.TEST.put("attacks", 0L); to(p, clock(p) + 1);
            r.check("attacks switched off: everything stops at once", on && d.camp == null && t.coming == null && !Campaign.may(p, t, true).ok() && !Campaign.declare(p, "ostrand").isEmpty(), Campaign.may(p, t, true).why());
            WarConfig.TEST.put("attacks", 1L);

            // ---- full war
            r.check("no war without a navy and an air force", !Campaign.declare(p, "ostrand").isEmpty() && d.camp == null, Campaign.cannotDeclare(p, "ostrand"));
            own(p, "gunboat", Assets.WARSHIP, 2); own(p, "fighter_jet", Assets.AIRCRAFT, 2);
            stand(p, "sunreach", 70);
            no = Campaign.declare(p, "ostrand");
            r.check("with both he can declare war, a friend helps him", no.isEmpty() && d.camp != null && d.camp.war() && Director.warWith(p, "ostrand") && st(p, "ostrand") <= -60 && d.camp.helper.equals("sunreach"), no + " helper " + (d.camp == null ? "" : d.camp.helper));
            Camp war = d.camp;
            long before = Bank.balance(p);
            Campaign.sunk("ostrand", "destroyer", p); Campaign.sunk("ostrand", "corvette", p); Campaign.sunk("red_mesa", "corvette", p); Campaign.shotDown(p, war, "ostrand", true);
            r.check("score comes from real losses of the enemy only", war.sunk == 2 && war.shot == 1 && war.score == 25 && war.ships == 10, war.score);
            war.draft.money = -400_000;
            r.check("they never pay for a war that cost him nothing", !Campaign.sign(p, false).isEmpty() && d.camp == war && Bank.balance(p) == before, Campaign.verdict(p, war));
            to(p, clock(p) + 61);
            r.check("an ally joins late", !war.ally.isEmpty() && Sides.friendsOf(s, "ostrand").contains(war.ally), war.ally);
            war.score = 60; war.costs = 30_000; war.lastOffer = 0; war.lastFight = t.online; to(p, clock(p) + 1);
            r.check("the losing side offers peace", war.offer != null && war.offer.money == -30_000, war.offer == null ? "none" : Campaign.words(war, war.offer));
            war.score = -60; war.draft = new Camp.Terms(); war.prisoners = 0;
            boolean refuse = !Campaign.sign(p, false).isEmpty();
            war.draft.money = Campaign.need(p, war, war.draft); long pay = war.draft.money; before = Bank.balance(p);
            war.draft.stop = 0;
            no = Campaign.sign(p, false);
            r.check("the loser pays more, and the sum they name is accepted", refuse && pay >= 250_000 && no.isEmpty() && d.camp == null && before - Bank.balance(p) == pay && st(p, "ostrand") >= -39, "pays " + pay);
            r.check("peace holds against a new war", !Campaign.declare(p, "ostrand").isEmpty(), Campaign.cannotDeclare(p, "ostrand"));
            // a loop of wars earns nothing
            before = Bank.balance(p); int signed = 0;
            for (int i = 0; i < 5; i++) {
                d.truce.clear(); Campaign.declare(p, "ostrand"); d.camp.score = 100; d.camp.draft.money = -500_000;
                Campaign.sign(p, false); if (d.camp != null) { d.camp.draft.money = 0; if (Campaign.sign(p, false).isEmpty()) signed++; }
            }
            r.check("five won wars in a row pay nothing", signed == 5 && Bank.balance(p) == before, Bank.balance(p) - before);
            d.truce.clear(); Campaign.declare(p, "ostrand");
            d.camp.gear.add(new net.minecraft.world.item.ItemStack(net.indcomplex.naval.Naval.GUNBOAT_ITEM.get()));
            for (int i = 0; i < 13; i++) { d.lastAttack = t.online; to(p, clock(p) + 10); }
            r.check("a war nobody fights ends by itself, lost ships come back", d.camp == null && p.getInventory().countItem(net.indcomplex.naval.Naval.GUNBOAT_ITEM.get()) == 1);
            r.check("land, machines and buildings are all still his", PropertyData.get(s.overworld()).deeds.contains(c) && p.getUUID().equals(c.owner) && ShopRegistry.get(s).recs.values().stream().filter(x -> p.getUUID().equals(x.owner)).count() == 2);
            // HARD SAFETY RULE: player land claims, companies, buildings, and stored inventory NEVER lost from war or peace treaty
            var bizNow = net.indcomplex.business.BizData.get(s).biz.get("campbiz");
            boolean chestSafe = ow.getBlockEntity(chestPos) instanceof net.minecraft.world.Container ct
                    && ct.getItem(0).is(net.minecraft.world.item.Items.DIAMOND) && ct.getItem(0).getCount() == 32
                    && ct.getItem(1).is(net.minecraft.world.item.Items.IRON_INGOT) && ct.getItem(1).getCount() == 16;
            boolean buildingSafe = ow.getBlockState(wallPos).is(net.minecraft.world.level.block.Blocks.BRICKS);
            boolean companySafe = bizNow != null && bizNow.balance == 500_000 && bizNow.role(p.getUUID()) == net.indcomplex.business.BizData.OWNER
                    && PropertyData.get(ow).deeds.contains(cBiz) && "campbiz".equals(cBiz.biz);
            r.check("HARD SAFETY: company, company claim, building, and stored chest inventory untouched by war & peace treaties",
                    companySafe && chestSafe && buildingSafe, "company=" + companySafe + " chest=" + chestSafe + " building=" + buildingSafe);
            // sea/air battle explosions break ZERO blocks
            Battles.registerTestBattle(p.getUUID(), ow, new net.minecraft.world.phys.Vec3(6012, -60, 6012));
            List<BlockPos> battleBlast = new ArrayList<>(List.of(wallPos, chestPos));
            War.filterExplosion(ow, new net.minecraft.world.phys.Vec3(6012, -60, 6012), false, battleBlast);
            Battles.stop(p.getUUID());
            r.check("sea/air battle explosions break zero blocks", battleBlast.isEmpty() && ow.getBlockState(wallPos).is(net.minecraft.world.level.block.Blocks.BRICKS), battleBlast.size());
            Assets.Worth w = Assets.of(s, p.getUUID());
            r.check("assets add up", w.total() == w.cash() + w.companies() + w.land() + w.machines() + w.vehicles() && w.companies() == 500_000 && w.land() == 170_000 && w.machines() > 0 && w.vehicles() > 0, w);
            long n0 = System.nanoTime(); for (int i = 0; i < 100; i++) Campaign.sync(p, new CompoundTag());
            long us = (System.nanoTime() - n0) / 100_000;
            com.mojang.logging.LogUtils.getLogger().info("campaign numbers: page {} us", us);
            r.check("the page is cheap", us < 2000, us + " us each");

            // ---- the largest attack, for real
            d.truce.clear(); Campaign.declare(p, "ostrand");
            double idle = s.getAverageTickTimeNanos() / 1e6;
            p.moveTo(6016, -60, 6016);
            boolean go = Director.startSite(p, "ostrand", f, 96, new BlockPos(6016, -60, 6016), false);
            Raid raid = Director.raid(p.getUUID());
            for (int i = 0; i < 6 && raid != null && raid.units.isEmpty(); i++) Director.siteWave(raid, p, s.overworld().getGameTime());
            int units = raid == null ? 0 : raid.units.size();
            r.check("the largest attack stays under the cap", go && units >= 12 && units <= 24, units + " units");
            // country strike explosion protects non-fortification buildings & chests
            List<BlockPos> strikeBlast = new ArrayList<>(List.of(wallPos, chestPos));
            War.filterExplosion(ow, new net.minecraft.world.phys.Vec3(6016, -60, 6016), false, strikeBlast);
            r.check("country strike explosions protect buildings and stored chests", strikeBlast.isEmpty() && ow.getBlockState(wallPos).is(net.minecraft.world.level.block.Blocks.BRICKS) && ow.getBlockEntity(chestPos) instanceof net.minecraft.world.Container ct2 && ct2.getItem(0).getCount() == 32);
            long[] sum = {0, 0, 0};
            for (int i = 1; i <= 200; i++) r.after(i, () -> { long v = s.getTickTimesNanos()[(s.getTickCount() + 99) % 100]; sum[0] += v; sum[1]++; sum[2] = Math.max(sum[2], v); });
            r.after(205, () -> {
                double avg = sum[0] / 1e6 / Math.max(1, sum[1]);
                com.mojang.logging.LogUtils.getLogger().info("campaign numbers: {} units, {} ms a tick, worst {}, before {}", units, avg, sum[2] / 1e6, idle);
                r.check("server time in it", avg < 45, String.format(Locale.ROOT, "%.2f ms a tick, worst %.1f, before %.2f", avg, sum[2] / 1e6, idle));
                Campaign.data(p).camp.draft.money = 0; WarConfig.TEST.put("attacks", 0L);
                to(p, clock(p) + 1);
                r.check("switched off in the middle of a fight: units gone, walls whole", Director.raid(p.getUUID()) == null && Campaign.camp(p) == null && raid != null && raid.units.isEmpty());
                clean.run(); r.done();
            });
        } catch (Throwable e) {
            com.mojang.logging.LogUtils.getLogger().error("campaign check", e);
            r.check("ran to the end", false, e.toString()); clean.run(); r.done();
        }
    }

    // ------------------------------------------------------------------ operator tool
    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indccamp").requires(x -> x.hasPermission(3))
                .then(Commands.literal("warn").then(Commands.argument("nation", StringArgumentType.word()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException(); String n = StringArgumentType.getString(c, "nation");
                    if (!Campaign.country(n) || Campaign.camp(p) != null) return 0;
                    String a = Campaign.anger(p, n);
                    Campaign.begin(p, Campaign.threat(p), Campaign.data(p), n, a == null ? "You are their enemy" : a); return 1; })))
                .then(Commands.literal("skip").executes(c -> {   // the next step now
                    ServerPlayer p = c.getSource().getPlayerOrException(); Camp k = Campaign.camp(p); ThreatData.P t = Campaign.threat(p);
                    if (k == null) return 0;
                    k.until = t.online; k.next = t.online; k.battle = t.online; Campaign.data(p).lastAttack = -1;
                    if (t.coming != null) t.coming.warn = Math.min(t.coming.warn, 100);
                    else if (k.stage >= Camp.STRIKES) Campaign.strike(p, t, Campaign.data(p), k, t.online, t.online - Threat.AFTER_LOGIN);
                    Director.sync(p, false); return 1; }))
                .then(Commands.literal("war").then(Commands.argument("nation", StringArgumentType.word()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException(); String no = Campaign.declare(p, StringArgumentType.getString(c, "nation"));
                    if (!no.isEmpty()) Director.say(p, no, net.minecraft.ChatFormatting.GOLD); return no.isEmpty() ? 1 : 0; })))
                .then(Commands.literal("score").then(Commands.argument("by", IntegerArgumentType.integer(-100, 100)).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException(); Camp k = Campaign.camp(p); if (k == null || !k.war()) return 0;
                    Campaign.score(p, k, IntegerArgumentType.getInteger(c, "by"), "set by an operator"); Director.sync(p, false); return 1; })))
                .then(Commands.literal("fight").executes(c -> { ServerPlayer p = c.getSource().getPlayerOrException(); Director.act(p, "c_fight", ""); return 1; }))
                .then(Commands.literal("testsite").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException(); int x = p.getBlockX() - 16, z = p.getBlockZ() - 16;
                    PropertyData d = PropertyData.get(p.server.overworld());
                    Claim k = land(p, d.nextDeed++, x, z); machine(p, x + 12, z + 12); machine(p, x + 20, z + 12);
                    guns(p, "claim:DEED:" + k.id, 24); money(p, 12_000_000); own(p, "gunboat", Assets.WARSHIP, 2); own(p, "fighter_jet", Assets.AIRCRAFT, 3);
                    Threat.sites(p, true); Director.sync(p, false); return 1; })));
    }
}
