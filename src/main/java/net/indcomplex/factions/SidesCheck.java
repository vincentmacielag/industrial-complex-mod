/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.factions;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.indcomplex.business.BizData;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** "/indc check sides", and "/indcsides set V | arms NATION VALUE | day" for ops. */
@EventBusSubscriber(modid = IndComplex.MODID)
public final class SidesCheck {
    private SidesCheck() {}

    static { Checks.add(Sides.LANE, SidesCheck::run); }

    private static ServerPlayer fake(MinecraftServer s, String n) {
        return FakePlayerFactory.get(s.overworld(), new GameProfile(UUID.nameUUIDFromBytes(("sides-" + n).getBytes(StandardCharsets.UTF_8)), n));
    }
    private static void wipe(MinecraftServer s, ServerPlayer p) {
        Sides.Data.get(s).all.remove(p.getUUID());
        FactionData d = Factions.data(s);
        d.standing.remove(p.getUUID()); d.done.remove(p.getUUID()); d.setDirty();
        Diplo.Rel.get(s.overworld()).reasons.remove(p.getUUID());
        p.getInventory().clearContent();
    }
    private static int st(ServerPlayer p, String n) { return Factions.data(p.server).getStanding(p.getUUID(), n); }

    private static void run(Checks.Report r) {
        MinecraftServer s = r.server;
        ServerPlayer p = fake(s, "SideA"), q = fake(s, "SideB");
        FactionData d = Factions.data(s);
        String wa = d.warA, wb = d.warB;
        Factions.lastData = d;
        BizData bd = BizData.get(s);
        long cash = Hooks.balance.balance(p);
        try {
            d.warA = ""; d.warB = "";
            wipe(s, p); wipe(s, q);
            r.check("a new player stands in the middle", Sides.value(s, p.getUUID()) == 0);
            d.setStanding(p.getUUID(), "ostrand", -100); d.setStanding(p.getUUID(), "ironhaven", -100); d.setStanding(p.getUUID(), "valemont", 100);
            Sides.Data.get(s).all.remove(p.getUUID());
            double v0 = Sides.value(s, p.getUUID());
            r.check("an old world starts from its standings, nobody refuses anything new", v0 > 5 && v0 <= 15 && Sides.stage(p, "ostrand") == 0 && Sides.stage(p, "ironhaven") == 0, v0);

            wipe(s, p);
            r.check("a small sale is not noticed in peace", Sides.warning(p, "ostrand", 3000).isEmpty(), Sides.warning(p, "ostrand", 3000));
            String w = Sides.warning(p, "ostrand", 100_000);
            Sides.arms(p, "ostrand", 100_000, "check");
            int peace = -st(p, "valemont");
            r.check("the warning says what the sale then does", w.contains("Valemont -" + peace) && w.contains("Sunreach -" + (Nation.get("sunreach").startStanding() - st(p, "sunreach"))), w + " / " + peace);
            r.check("a big sale moves East and angers the West only", Sides.value(s, p.getUUID()) < -5 && peace >= 5 && st(p, "kaldera") == Nation.get("kaldera").startStanding(), Sides.value(s, p.getUUID()));
            wipe(s, p); d.warA = "ostrand"; d.warB = "valemont";
            Sides.arms(p, "ostrand", 100_000, "check");
            int war = -st(p, "valemont");
            r.check("clearly more anger in wartime", war >= peace * 2, war + " against " + peace);
            d.warA = ""; d.warB = "";
            wipe(s, p); for (int i = 0; i < 20; i++) Sides.arms(p, "ostrand", 5_000, "check");
            r.check("many small sales count like one big one", Math.abs(-st(p, "valemont") - peace) <= 1, st(p, "valemont"));
            wipe(s, p); Sides.civil(p, "ostrand", 100_000);
            r.check("civil goods hardly move the bar and anger nobody", Math.abs(Sides.value(s, p.getUUID())) < 0.6 && st(p, "valemont") == 0);
            wipe(s, p); Factions.addStanding(p, "valemont", -15, "Killed a trader");
            r.check("an attack moves away from that side", Sides.value(s, p.getUUID()) < -5);

            // the ladder
            boolean ok = true; StringBuilder said = new StringBuilder();
            for (int k = 0; k < 5; k++) {
                wipe(s, p); Sides.of(s, p.getUUID()).v = -Sides.STEP[k];
                int got = Sides.stage(p, "valemont"); ok &= got == k + 1 && Sides.friend(p, "ostrand") == k + 1 && Sides.pay(p, "ostrand") > 1 && Sides.pay(p, "valemont") < 1;
                said.append(got).append(' ');
            }
            r.check("five steps down on one side, five up on the other", ok, said);
            r.check("the last step shuts the ports, and only there", Sides.portsShut(s, p.getUUID().toString()).equals(java.util.Set.of("valemont", "sunreach", "verdant")), Sides.portsShut(s, p.getUUID().toString()));
            r.check("sanctions reach the old check too", Diplo.sanctioned(p, "valemont") != null);
            var offer = new net.indcomplex.economy.ContractBoard.Contract();
            offer.issuer = "corvi_aero"; offer.item = "indcomplex:shaft";
            boolean cold = !net.indcomplex.economy.OrderSlots.need(s, p, offer).isEmpty();
            offer.winner = p.getUUID();
            r.check("new offers are frozen, an accepted one stays", cold && net.indcomplex.economy.OrderSlots.need(s, p, offer).isEmpty());
            r.check("a new market order of theirs is refused, others are not", Sides.refuses(p, "valemont") && !Sides.refuses(p, "ostrand") && !Sides.refuses(p, "saltmarsh"));

            // both sides
            wipe(s, p);
            for (int day = 0; day < 10; day++) { Sides.arms(p, "ostrand", 5_000, "a"); Sides.arms(p, "valemont", 5_000, "b"); Sides.of(s, p.getUUID()).volDay = -1; }
            r.check("small sales to both sides stay possible", st(p, "valemont") > -5 && st(p, "ostrand") > -5 && Sides.stage(p, "valemont") == 0, st(p, "valemont") + " " + st(p, "ostrand"));
            wipe(s, p);
            for (int day = 0; day < 10; day++) { Sides.arms(p, "ostrand", 300_000, "a"); Sides.arms(p, "valemont", 300_000, "b"); Sides.of(s, p.getUUID()).volDay = -1; }
            r.check("large sales to both sides end badly on both", Sides.stage(p, "valemont") >= 4 && Sides.stage(p, "ostrand") >= 4, Sides.stage(p, "valemont") + " " + Sides.stage(p, "ostrand"));

            // the ways back
            Hooks.deposit.deposit(p, 500_000, "sides check");
            int before = st(p, "valemont"), stage = Sides.stage(p, "valemont"); long bal = Hooks.balance.balance(p);
            r.check("gifts do not wipe it out", Sides.noGifts(p, "valemont"));
            String m = Sides.act(p, "side_talk", "valemont");
            r.check("a talk softens it by a step", Sides.stage(p, "valemont") == stage - 1 && Hooks.balance.balance(p) == bal - 5_000, m);
            m = Sides.act(p, "side_fine", "valemont");
            r.check("a fine settles old deals", st(p, "valemont") == Math.min(0, before + 3 + 15) && Hooks.balance.balance(p) < bal - 5_000 - 19_999 && Sides.of(s, p.getUUID()).open.getOrDefault("east", 0L) == 0, m + " " + st(p, "valemont"));
            bal = Hooks.balance.balance(p); m = Sides.act(p, "side_fine", "valemont");
            r.check("not twice in a row, and then nothing is charged", Hooks.balance.balance(p) == bal, m);
            double at = Sides.value(s, p.getUUID()); Sides.act(p, "side_aid", "valemont");
            r.check("aid moves towards them", Math.abs(Sides.value(s, p.getUUID()) - at - 3) < 0.01 && Hooks.balance.balance(p) == bal - 25_000);
            var g = Diplomacy.contracts(p, "valemont").get(0);
            var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(g.item()));
            m = Sides.act(p, "side_goods", "valemont"); boolean none = m.startsWith("You have 0");
            for (int left = g.count() * 2; left > 0; left -= 64) p.getInventory().add(new ItemStack(item, Math.min(64, left)));
            Sides.act(p, "side_goods", "valemont");
            r.check("civil goods are taken once and only when he has them", none && Diplomacy.count(p, g.item()) == 0, m);

            // drift, company, saving
            Sides.P x = Sides.of(s, p.getUUID()); x.v = 40; x.seen -= 2;
            r.check("one point a day back to the middle", Math.abs(Sides.value(s, p.getUUID()) - 38) < 0.01);
            BizData.Biz b = new BizData.Biz(); b.id = "sidescheck"; b.name = "Sides check"; b.members.put(q.getUUID(), BizData.OWNER); b.members.put(p.getUUID(), BizData.EMPLOYEE);
            bd.biz.put(b.id, b); bd.payAs.put(p.getUUID(), b.id);
            double mine = Sides.value(s, p.getUUID());
            Sides.arms(p, "ostrand", 100_000, "company");
            r.check("a company sale counts for its owner", Sides.value(s, q.getUUID()) < -5 && st(q, "valemont") < 0 && Sides.value(s, p.getUUID()) == mine);
            Sides.of(s, q.getUUID()).v = -90;
            r.check("the company's ships find the ports shut", Sides.portsShut(s, "biz:sidescheck").contains("valemont"));
            CompoundTag saved = Sides.Data.get(s).save(new CompoundTag(), s.registryAccess());
            Sides.P back = Sides.Data.load(saved, s.registryAccess()).all.get(q.getUUID());
            r.check("saved and loaded the same", back != null && back.v == -90 && back.moves.size() == Sides.of(s, q.getUUID()).moves.size() && back.sold.equals(Sides.of(s, q.getUUID()).sold));
            bd.payAs.remove(p.getUUID());

            wipe(s, p);
            int plain = Diplomacy.contracts(p, "valemont").size(); Sides.of(s, p.getUUID()).v = 40;
            var cs = Diplomacy.contracts(p, "valemont");
            r.check("a partner gets one more order", cs.size() == plain + 1 && cs.get(plain).kind().equals("ally"));
            var c = cs.get(plain);
            double shop = net.indcomplex.economy.PriceRules.cap(c.item(), net.indcomplex.core.Days.of(s.overworld()));
            r.check("it never pays more for the goods than a buyer may", Diplomacy.payOf(p, "valemont", c) <= 2500 + shop * c.count() + 1);
            r.check("the page has all nations and four ways each", Sides.page(p).getCompound("n").size() == Nation.list().size() && Sides.page(p).getCompound("n").getCompound("ostrand").getList("ways", 10).size() == 4);

            // 043 sides: distinct West (3) vs East (3, NO lasers) vs Middle (2) vs Outside (2), alliances, migration, smuggling & warmongering
            int westN = 0, eastN = 0, midN = 0;
            for (Nation n : Nation.list()) { int b0 = Sides.defaultBloc(n.id()); if (b0 > 0) westN++; else if (b0 < 0) eastN++; else if (n.id().equals("red_mesa") || n.id().equals("saltmarsh")) midN++; }
            r.check("3 Western, 3 Eastern, 2 Middle nations", westN == 3 && eastN == 3 && midN == 2, westN + "/" + eastN + "/" + midN);
            r.check("Eastern nations NEVER get lasers or Western rail rifles",
                    !Sides.allowsItem("ostrand", "indcomplex:laser_w") && !Sides.allowsItem("ironhaven", "indcomplex:sentry_laser")
                    && !Sides.allowsItem("kaldera", "indcomplex:laser_module") && !Sides.allowsItem("ostrand", "indcomplex:rail_rifle")
                    && Sides.allowsItem("ostrand", "indcomplex:laser_cutter")
                    && Sides.allowsItem("valemont", "indcomplex:laser_w") && Sides.allowsItem("valemont", "indcomplex:sentry_laser")
                    && !Sides.allowsItem("red_mesa", "indcomplex:laser_w"));
            wipe(s, p);
            r.check("Valemont has lowest Western leader tax and highest pay",
                    Policy.of("valemont").tax() <= 0.101 && Diplomacy.payOf(p, "valemont", new Diplomacy.Contract("arms", "indcomplex:battle_rifle", 4, 4000, false, "", 4))
                            > Diplomacy.payOf(p, "ostrand", new Diplomacy.Contract("arms", "indcomplex:battle_rifle", 4, 4000, false, "", 4)));
            wipe(s, p); Sides.of(s, p.getUUID()).v = 90;
            r.check("Ironhaven stands fully with East (can reach stage 5)", Sides.stage(p, "ironhaven") == 5 && Sides.portsShut(s, p.getUUID().toString()).contains("ironhaven"), Sides.stage(p, "ironhaven"));

            // alliances, baselines, cohesion floor, migration, alliance call, dynamic shifts (on isolated Rel)
            Diplo.Rel rel = new Diplo.Rel();
            r.check("alliance baselines: allies +75, West/East leaders -50, middle -15",
                    Diplo.relation(rel, "valemont", "sunreach") == 75 && Diplo.relation(rel, "ostrand", "ironhaven") == 75
                    && Diplo.relation(rel, "ostrand", "kaldera") == 75 && Diplo.relation(rel, "ostrand", "valemont") == -50
                    && Diplo.relation(rel, "red_mesa", "valemont") == -15 && Diplo.relation(rel, "red_mesa", "ostrand") == -15);
            Diplo.setRel(rel, "valemont", "verdant", -95);
            r.check("a bloc never fights itself (cohesion floor -20)", Diplo.relation(rel, "valemont", "verdant") == -20, Diplo.relation(rel, "valemont", "verdant"));
            Diplo.Rel oldRel = new Diplo.Rel();
            oldRel.rel.put(Diplo.key("ironhaven", "kaldera"), -40);
            Diplo.migrateBlocs(s, oldRel);
            r.check("standing-world migration shifts old rivals onto new alliance baseline", Diplo.relation(oldRel, "ironhaven", "kaldera") == 75, Diplo.relation(oldRel, "ironhaven", "kaldera"));
            // alliance call when Ostrand attacks Valemont
            Diplo.Rel callRel = new Diplo.Rel();
            d.warA = "ostrand"; d.warB = "valemont";
            callRel.warAggressor = "ostrand"; callRel.warStartDay = 10; callRel.warCallDay = 10; callRel.allianceDay = 11;
            int sunBefore = Diplo.relation(callRel, "sunreach", "ostrand");
            Diplo.allianceStep(s, d, callRel, 11);
            r.check("alliance call: allies escalate -20/day after 1-day warning", Diplo.relation(callRel, "sunreach", "ostrand") == sunBefore - 20, sunBefore + " -> " + Diplo.relation(callRel, "sunreach", "ostrand"));
            d.warA = ""; d.warB = "";
            // dynamic alliance shift: 5 days <0 leaves bloc, 10 days >40 joins bloc, leaders never change
            Diplo.Rel shiftRel = new Diplo.Rel();
            Diplo.setRel(shiftRel, "verdant", "valemont", -10);
            Diplo.setRel(shiftRel, "red_mesa", "ostrand", 55);
            Diplo.setRel(shiftRel, "valemont", "ostrand", -90);
            for (int dy = 1; dy <= 5; dy++) Diplo.allianceStep(s, d, shiftRel, 100 + dy);
            boolean leftBloc = Diplo.allianceOf(shiftRel, "verdant") == 0;
            for (int dy = 6; dy <= 10; dy++) Diplo.allianceStep(s, d, shiftRel, 100 + dy);
            r.check("dynamic alliances: member leaves after 5d <0, middle joins after 10d >40, leaders stay",
                    leftBloc && Diplo.allianceOf(shiftRel, "red_mesa") == -1 && Diplo.allianceOf(shiftRel, "valemont") == 1 && Diplo.allianceOf(shiftRel, "ostrand") == -1);

            // warmongering & smuggling vs open contracts
            wipe(s, p);
            Factions.addStanding(p, "valemont", -70, "Declared war on them");
            r.check("declaring war moves the Sides bar away from that bloc", Sides.value(s, p.getUUID()) < -10, Sides.value(s, p.getUUID()));
            wipe(s, p);
            Factions.addStanding(p, "valemont", -20, "Courier caught gun running");
            r.check("caught gun-running (including couriers) moves the Sides bar", Sides.value(s, p.getUUID()) < -2, Sides.value(s, p.getUUID()));
        } finally {
            d.warA = wa; d.warB = wb; d.setDirty();
            bd.biz.remove("sidescheck"); bd.payAs.remove(p.getUUID());
            long diff = Hooks.balance.balance(p) - cash;
            if (diff > 0) Hooks.charge.charge(p, (int) diff, "sides check");
            wipe(s, p); wipe(s, q);
        }
        r.done();
    }

    @SubscribeEvent
    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indcsides").requires(x -> x.hasPermission(2))
                .then(Commands.literal("set").then(Commands.argument("v", IntegerArgumentType.integer(-100, 100)).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException(); double was = Sides.value(p.server, Sides.who(p));
                    Sides.move(p.server, Sides.who(p), IntegerArgumentType.getInteger(c, "v") - was, "Set by an operator"); return 1; })))
                .then(Commands.literal("arms").then(Commands.argument("nation", StringArgumentType.word()).then(Commands.argument("value", IntegerArgumentType.integer(1)).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException(); String n = StringArgumentType.getString(c, "nation");
                    Sides.arms(p, n, IntegerArgumentType.getInteger(c, "value"), "Arms for " + Nation.shortName(n)); return 1; })))));
    }
}
