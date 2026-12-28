/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.defense.industry;

import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Contracts;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.factions.Diplo;
import net.indcomplex.factions.Nation;
import net.indcomplex.factions.Sides;
import net.indcomplex.licensing.Gate;
import net.indcomplex.licensing.LicData;
import net.indcomplex.machine.Job;
import net.indcomplex.machine.Jobs;
import net.indcomplex.machine.MachineType;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.ManageData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/**
 * 043 defense_industry: High-pay country defense contracts (Sections 5 & 6).
 *  - Issuer format: "def_<nation>" (e.g. "def_valemont", "def_ostrand").
 *  - Uses Bloc.pick(role, nation): NEVER crosses sides!
 *  - Pay = P * Bloc.payFactor(nation) (Valemont 1.5x, Ostrand 1.3x, others 1.0x).
 *  - Advance paid at signing (10% West/other, 25% East), balance paid on delivery.
 *  - Requires Western/Eastern Defense License (Gate.DEFENSE_WEST / Gate.DEFENSE_EAST), nation standing,
 *    no sanctions, and one open contract per nation+product with 1 game day cooldown.
 *  - Delivery strictly requires company-built origin mark (DefenseOrigin.isCompanyBuilt) and matching bloc model.
 *  - Fires Sides.arms(...) event on completion.
 */
public final class DefenseContracts {
    private DefenseContracts() {}

    public static final String PREFIX = "def_";
    public static final int DAYS = 10;

    public record Offer(Bloc.Role role, String nation, String itemPath, int qty, long unitPay, long totalPay, long advance) {
        public String title() { return qty + " " + Bloc.shortName(itemPath) + " " + role.label + " for " + Nation.shortName(nation); }
    }

    public static String issuer(String nation) { return PREFIX + nation; }
    public static boolean ours(ContractBoard.Contract c) { return c != null && c.issuer != null && c.issuer.startsWith(PREFIX); }
    public static String nation(ContractBoard.Contract c) { return ours(c) ? c.issuer.substring(PREFIX.length()) : ""; }
    public static String accountOf(MinecraftServer s, ContractBoard.Contract c) {
        return ManageData.get(s).contracts.getOrDefault(c.id, "p:" + c.winner);
    }

    /** Generates all currently available offers for this nation and account (strictly respecting bloc & cooldown). */
    public static List<Offer> offers(MinecraftServer s, String account, String nation) {
        List<Offer> out = new ArrayList<>();
        if (Nation.get(nation) == null) return out;
        long now = Bank.now(s);
        double factor = Bloc.payFactor(nation);
        double advShare = Bloc.advanceShare(nation);
        for (Bloc.Role role : Bloc.Role.values()) {
            String path = Bloc.pick(role, nation);
            if (path == null) continue;
            long p = DefenseBase.askP(path);
            if (p <= 0 || !Prices.exists(Prices.ind(path))) continue;
            String full = Prices.ind(path);
            boolean busy = ContractBoard.get(s).contracts.stream().anyMatch(c ->
                    ours(c) && c.issuer.equals(issuer(nation)) && c.item.equals(full)
                            && accountOf(s, c).equals(account)
                            && (c.state == ContractBoard.S_AWARDED || (c.endedAt > 0 && now - c.endedAt < ContractBoard.DAY)));
            if (busy) continue;
            long unit = Math.round(p * factor);
            int qty = role.minQty;
            long total = unit * qty;
            out.add(new Offer(role, nation, path, qty, unit, total, Math.round(total * advShare)));
        }
        return out;
    }

    /** Why this player cannot sign for this nation & item, or null if allowed. */
    public static String refusal(ServerPlayer p, String nation, String itemPath) {
        String n = Nation.shortName(nation);
        if (Diplo.sanctionedBy(p, nation) != null) return n + " has sanctions on you and signs nothing.";
        if (!Bloc.allows(nation, itemPath)) {
            Bloc.Role role = Bloc.roleOf(itemPath);
            String expected = role == null ? null : Bloc.pick(role, nation);
            return expected != null ? Bloc.wrongSideMessage(nation, expected, itemPath) : n + " does not order " + Bloc.shortName(itemPath) + ".";
        }
        int needSt = Bloc.minStanding(itemPath);
        int haveSt = Hooks.standing.get(p, nation);
        if (haveSt < needSt) return n + " needs standing " + needSt + " for " + Bloc.shortName(itemPath) + " (you have " + haveSt + ").";
        String lic = Bloc.requiredLicense(itemPath);
        if (lic != null && !LicData.get(p.server).has(p.getUUID(), lic, Gate.defenseNation(lic))) {
            return "Needs " + Gate.licenseName(lic) + " from " + Nation.shortName(Gate.defenseNation(lic)) + " ($50,000, standing 10+).";
        }
        return null;
    }

    /** Signs a country defense contract for {@code qty} units of {@code role} with {@code nation}. Returns contract or null (with error in errOut[0]). */
    public static ContractBoard.Contract sign(ServerPlayer p, String account, String nation, Bloc.Role role, int qty, String[] errOut) {
        String path = Bloc.pick(role, nation);
        if (path == null) {
            if (errOut != null && errOut.length > 0) errOut[0] = Nation.shortName(nation) + " does not field a " + role.label + ".";
            return null;
        }
        return signItem(p, account, nation, path, qty, errOut);
    }

    public static ContractBoard.Contract signItem(ServerPlayer p, String account, String nation, String itemPath, int qty, String[] errOut) {
        MinecraftServer s = p.server;
        String no = refusal(p, nation, itemPath);
        if (no != null) { if (errOut != null && errOut.length > 0) errOut[0] = no; return null; }
        long baseP = DefenseBase.askP(itemPath);
        if (baseP <= 0) { if (errOut != null && errOut.length > 0) errOut[0] = "Not a country defense product."; return null; }
        String full = Prices.ind(itemPath);
        long now = Bank.now(s);
        ContractBoard board = ContractBoard.get(s);
        boolean busy = board.contracts.stream().anyMatch(c ->
                ours(c) && c.issuer.equals(issuer(nation)) && c.item.equals(full)
                        && accountOf(s, c).equals(account)
                        && (c.state == ContractBoard.S_AWARDED || (c.endedAt > 0 && now - c.endedAt < ContractBoard.DAY)));
        if (busy) { if (errOut != null && errOut.length > 0) errOut[0] = Nation.shortName(nation) + " already has an open or recent contract for " + Bloc.shortName(itemPath) + "."; return null; }

        Bloc.Role role = Bloc.roleOf(itemPath);
        int q = role == null ? Math.max(1, qty) : Math.max(role.minQty, Math.min(role.maxQty, qty));
        long unit = Math.round(baseP * Bloc.payFactor(nation));
        long total = unit * q;
        long advance = Math.round(total * Bloc.advanceShare(nation));

        ContractBoard.Contract c = new ContractBoard.Contract();
        c.id = board.nextId++;
        c.kind = ContractBoard.BID;
        c.tier = 3;
        c.qty = q;
        c.issuer = issuer(nation);
        c.item = full;
        c.budget = c.winBid = total;
        c.advanced = advance;
        c.state = ContractBoard.S_AWARDED;
        c.winner = p.getUUID();
        c.winnerName = p.getGameProfile().getName();
        c.closeAt = now;
        c.deliverBy = now + DAYS * ContractBoard.DAY;
        board.contracts.add(c);
        board.setDirty();

        ManageData m = ManageData.get(s);
        m.contracts.put(c.id, account);
        m.setDirty();

        if (advance > 0) {
            Crew.credit(s, account, advance, "Defense contract #" + c.id + " advance: " + q + "x " + Bloc.shortName(itemPath) + " for " + Nation.shortName(nation));
            net.indcomplex.hq.my.PlantDesk.recordContractIncome(s, p.getUUID(), null, full, advance);
        }
        String warn = Sides.warning(p, nation, total);
        if (!warn.isEmpty()) p.sendSystemMessage(Component.literal("[Defense Contract] " + warn));
        net.indcomplex.chain.ChainNet.autoStart(p, c);
        return c;
    }

    /** Result of attempting to deliver units for a country defense contract. */
    public record Delivery(boolean ok, String message, long paid) {}

    /**
     * Delivers company-built units from player inventory to contract {@code c}.
     * Refuses wrong-bloc units with the exact true reason, and refuses dealer-bought / un-marked / legacy units.
     */
    public static Delivery deliver(ServerPlayer p, ContractBoard.Contract c) {
        if (p == null || c == null || !ours(c) || c.state != ContractBoard.S_AWARDED) {
            return new Delivery(false, "Contract is not open.", 0);
        }
        String acc = accountOf(p.server, c);
        boolean canDeliver = p.getUUID().equals(c.winner)
                || net.indcomplex.business.Business.canUse(p.getUUID(), c.winner)
                || Crew.role(p.server, acc, p.getUUID()) >= 0;
        if (!canDeliver) {
            return new Delivery(false, "Only the contract holder can deliver it.", 0);
        }
        String nation = nation(c);
        String expectedPath = Prices.path(c.item);
        Bloc.Role role = Bloc.roleOf(expectedPath);

        // Scan inventory: count valid company-built units, and record true refusal reason if short
        int valid = 0, unBuilt = 0;
        String wrongModel = null;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (st.isEmpty()) continue;
            String id = Prices.idOf(st.getItem());
            String path = Prices.path(id);
            if (id.equals(c.item)) {
                if (DefenseOrigin.isCompanyBuilt(st)) valid += st.getCount();
                else unBuilt += st.getCount();
            } else if (role != null && Bloc.roleOf(path) == role && wrongModel == null) {
                wrongModel = path;
            }
        }
        int need = c.qty - c.delivered;
        if (valid < need) {
            if (wrongModel != null && valid == 0 && unBuilt == 0) {
                return new Delivery(false, Bloc.wrongSideMessage(nation, expectedPath, wrongModel), 0);
            }
            if (unBuilt > 0) {
                return new Delivery(false, "Must be built by your company (dealer-bought, captured or older-pattern units are refused).", 0);
            }
            return new Delivery(false, "You need " + need + "x company-built " + Bloc.shortName(expectedPath) + " (have " + valid + ").", 0);
        }

        // Consume exact needed count of company-built units
        int left = need;
        for (int i = 0; i < p.getInventory().getContainerSize() && left > 0; i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (st.isEmpty() || !Prices.idOf(st.getItem()).equals(c.item) || !DefenseOrigin.isCompanyBuilt(st)) continue;
            int take = Math.min(left, st.getCount());
            st.shrink(take);
            left -= take;
        }
        long paid = completeShipped(p, c, 0, null);
        return new Delivery(true, "Delivered " + c.qty + "x " + Bloc.shortName(expectedPath) + " to " + Nation.shortName(nation) + "! Paid " + Money.fmt(paid) + " (" + Money.fmt(c.winBid) + " total).", paid);
    }

    /**
     * Completes a country defense contract after goods have been collected (either via direct hand-in or Shipping Crate).
     * Credits the remaining balance (minus advance already paid at signing, plus any shipping adjustment) to the contract's
     * account, records facility income on PlantDesk so Today +$X updates, and grants reputation, standing, and bloc arms event.
     */
    public static long completeShipped(ServerPlayer p, ContractBoard.Contract c, long adjust, net.minecraft.core.BlockPos originPos) {
        MinecraftServer s = p.server;
        String nation = nation(c);
        String expectedPath = Prices.path(c.item);
        c.delivered = c.qty;
        c.state = ContractBoard.S_DONE;
        c.endedAt = Bank.now(s);
        long balance = Math.max(0, c.winBid - c.advanced);
        long pay = Math.max(0, balance + adjust);
        String account = accountOf(s, c);
        String biz = Crew.bizId(account);
        if (!biz.isEmpty() && net.indcomplex.business.BizData.get(s).biz.get(biz) == null) account = "p:" + c.winner;
        if (pay > 0) {
            Crew.credit(s, account, pay, "Defense contract #" + c.id + " complete: " + c.qty + "x " + Bloc.shortName(expectedPath) + " for " + Nation.shortName(nation));
        }
        ContractBoard.get(s).setDirty();

        if (pay > 0 && c.winner != null) {
            net.minecraft.core.BlockPos pos = originPos;
            if (pos == null) {
                var om = net.indcomplex.orders.OrderManager.get(s);
                for (var o : om.orders(c.winner)) {
                    if (o.contractId == c.id) { pos = om.target(o); if (pos != null) break; }
                }
                if (pos == null) pos = om.crateOf(c.winner);
            }
            net.indcomplex.hq.my.PlantDesk.recordContractIncome(s, c.winner, pos, c.item, pay);
        }

        EconData ed = EconData.get(s);
        int rep = Contracts.repGain(c);
        ed.rep.merge(p.getUUID(), rep, Integer::sum);
        ed.setDirty();
        Hooks.addStanding.add(p, nation, Math.min(8, Math.max(2, c.qty)), "Defense contract delivered");
        Sides.arms(p, nation, c.winBid, "Defense contract: " + c.qty + "x " + Bloc.shortName(expectedPath) + " for " + Nation.shortName(nation));
        Bank.sound(p, net.indcomplex.core.ModSounds.CONTRACT_WIN.get());
        net.indcomplex.progress.Feed.done(s, c, pay);
        return pay;
    }

    /** Called when a country defense contract expires late: refunds advance from contract account. */
    public static void failed(MinecraftServer s, ContractBoard.Contract c) {
        if (!ours(c) || c.advanced <= 0) return;
        String account = accountOf(s, c);
        long take = Math.min(c.advanced, Math.max(0, Crew.balance(s, account)));
        if (take > 0) Crew.debit(s, account, take, "Defense contract #" + c.id + " expired: advance returned");
        c.advanced = 0;
        ContractBoard.get(s).setDirty();
    }

    /** One-time old-world migration: grants Western Defense License & origin mark to pre-update defense builders. */
    public static void grantOldWorldWesternLicense(ServerPlayer p) {
        if (p == null) return;
        LicData d = LicData.get(p.server);
        if (!d.has(p.getUUID(), Gate.DEFENSE_WEST, "valemont")) {
            d.give(p.getUUID(), Gate.DEFENSE_WEST, "valemont");
        }
    }

    /**
     * Section 4a helper: computes how much owning {@code machine} saves per unit of {@code productPath}
     * (vs buying components at the Parts Desk) and how many units pay back the machine price.
     * Returns {savedPerUnit, unitsToPayback}.
     */
    public static long[] paybackInfo(MachineType machine, String productPath) {
        if (machine == null || productPath == null) return new long[]{0, 0};
        Item prod = Prices.item(Prices.ind(productPath));
        Job top = Jobs.producing(prod).orElse(null);
        if (top == null) return new long[]{0, 0};
        long saved = 0;
        for (Job.Input in : top.inputs()) {
            ItemStack[] alts = in.ingredient().getItems();
            if (alts.length == 0) continue;
            Item part = alts[0].getItem();
            String pid = Prices.idOf(part);
            String ppath = Prices.path(pid);
            if (!DefenseItems.COMPONENT_IDS.contains(ppath)) continue;
            Job pj = Jobs.producing(part).orElse(null);
            if (pj == null || !machine.canRun(pj)) continue;
            long list = PartsDesk.unitPrice(pid);
            long subCost = 0;
            for (Job.Input sub : pj.inputs()) {
                ItemStack[] sAlts = sub.ingredient().getItems();
                if (sAlts.length == 0) continue;
                String sid = Prices.idOf(sAlts[0].getItem());
                long sp = PartsDesk.unitPrice(sid);
                if (sp <= 0) sp = Prices.base(sid);
                subCost += sp * sub.count();
            }
            long ownCost = subCost + Math.round(list * 0.05);
            if (list > ownCost) saved += (list - ownCost) * in.count();
        }
        long units = saved > 0 ? (machine.price + saved - 1) / saved : 0;
        return new long[]{saved, units};
    }
}
