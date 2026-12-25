/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.cargo;

import net.indcomplex.aviation.Airports;
import net.indcomplex.business.BizData;
import net.indcomplex.business.BizOps;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The engine's door to the server: clock, money, members. The self-check overrides the clock, who is online and which airports are open. */
public class Env {
    public final MinecraftServer server;
    public final CargoData data;
    public Env(MinecraftServer server, CargoData data) { this.server = server; this.data = data; }

    public long now() { return server.overworld().getGameTime(); }
    public boolean online(UUID u) { return server.getPlayerList().getPlayer(u) != null; }
    /** The server's off switch for this whole part. */
    public boolean on() { return net.indcomplex.core.Lanes.on("cargo"); }

    public boolean minesOn() { return net.indcomplex.mining.OreApi.on(); }
    /** Ids of the mine sites this account has a warehouse section at. */
    public List<String> mineSites(String account) { return net.indcomplex.mining.OreApi.sites(server, account); }

    public boolean airOpen(String placeId) {
        String id = placeId.substring(4);
        for (var a : Airports.all()) if (a.id.equals(id)) return Airports.ready(server, a);
        return false;
    }

    /** The finished ship lying in this dry dock, if the company can take one of that kind. */
    public VehicleType dockShip(String dock) {
        var st = net.indcomplex.shipyard.DockData.get(server.overworld()).docks.get(dock);
        if (st == null || st.stage < net.indcomplex.shipyard.ShipTypes.STAGES) return null;
        return st.ship.equals("coaster") ? VehicleType.COASTER : st.ship.equals("cargo_freighter") ? VehicleType.FREIGHTER : null;
    }

    public String launchDock(String account, UUID actor, String dock) {
        var st = net.indcomplex.shipyard.DockData.get(server.overworld()).docks.get(dock);
        if (st == null || st.ship.isEmpty()) return "There is no finished ship in that dry dock.";
        UUID owner;
        try { owner = UUID.fromString(st.owner); } catch (IllegalArgumentException e) { return "That dry dock is not yours."; }
        if (!owner.equals(actor) || role(account, actor) < BizData.PARTNER) return "That dry dock is not yours.";
        return net.indcomplex.shipyard.DockData.launchForCargo(server.overworld(), dock, account);
    }

    public static String bizId(String account) { return account.startsWith("biz:") ? account.substring(4) : ""; }

    public BizData.Biz biz(String account) {
        String id = bizId(account);
        return id.isEmpty() ? null : BizData.get(server).biz.get(id);
    }

    public int role(String account, UUID u) {
        if (bizId(account).isEmpty()) return account.equals(u.toString()) ? BizData.OWNER : -1;
        BizData.Biz b = biz(account);
        return b == null ? -1 : b.role(u);
    }

    public List<UUID> members(String account) {
        List<UUID> l = new ArrayList<>();
        if (bizId(account).isEmpty()) {
            try { l.add(UUID.fromString(account)); } catch (IllegalArgumentException ignored) {}
        } else {
            BizData.Biz b = biz(account);
            if (b != null) l.addAll(b.members.keySet());
        }
        return l;
    }

    public boolean away(String account) { return server != null && net.indcomplex.manage.Away.working(server, net.indcomplex.manage.Away.ofCargo(account)); }
    /** The away speed, as a share of the online speed. */
    public double awayRate(String account) { return server == null ? 0.5 : net.indcomplex.manage.AwayCap.rate(server, net.indcomplex.manage.Away.ofCargo(account)); }
    public boolean onShift(String account) { return away(account) && net.indcomplex.manage.Away.shift(server, net.indcomplex.manage.Away.ofCargo(account)); }
    public void earned(String account, long amount) { if (server != null) net.indcomplex.manage.Away.booked(server, net.indcomplex.manage.Away.ofCargo(account), amount); }
    /** The offline earning limit: may this sale be paid now? */
    public boolean fits(String account, long amount) { return server == null || net.indcomplex.manage.AwayCap.fits(server, net.indcomplex.manage.Away.ofCargo(account), amount); }
    public void wagesPaid(String account, long amount) { if (server != null) net.indcomplex.manage.Away.paid(server, net.indcomplex.manage.Away.ofCargo(account), amount); }

    public boolean anyOnline(String account) {
        for (UUID u : members(account)) if (online(u)) return true;
        return false;
    }

    public UUID person(String account, UUID fallback) {
        BizData.Biz b = biz(account);
        if (b == null) {
            try { return UUID.fromString(account); } catch (IllegalArgumentException e) { return fallback; }
        }
        for (var e : b.members.entrySet()) if (e.getValue() == BizData.OWNER) return e.getKey();
        return fallback;
    }

    public String name(String account) {
        BizData.Biz b = biz(account);
        if (b != null) return b.name;
        if (bizId(account).isEmpty()) try { return EconData.get(server).names.getOrDefault(UUID.fromString(account), "Your own money"); } catch (IllegalArgumentException ignored) {}
        return account;
    }

    public long balance(String account) {
        BizData.Biz b = biz(account);
        if (b != null) return b.balance;
        try { return EconData.get(server).balance(UUID.fromString(account)); } catch (IllegalArgumentException e) { return 0; }
    }

    /** null = paid, else why not (one sentence). */
    public String debit(String account, UUID actor, long amount, String why) {
        if (amount <= 0) return null;
        if (server != null && net.indcomplex.manage.TempManager.refuses(server, net.indcomplex.manage.Away.ofCargo(account), amount))
            return "The stand-in manager only spends what was earned while you were away.";
        if (!net.indcomplex.manage.Away.quiet && away(account)) {
            String[] no = new String[1];
            net.indcomplex.manage.Away.quietly(server, net.indcomplex.manage.Away.ofCargo(account), () -> no[0] = debit(account, actor, amount, why));
            return no[0];
        }
        if (!bizId(account).isEmpty()) {
            BizData.Biz b = biz(account);
            if (b == null) return "That business is closed.";
            if (b.role(actor) < BizData.PARTNER) return "Only owners and partners can spend " + b.name + "'s money on shipping.";
            return spend(b, actor, amount, why);
        }
        return take(UUID.fromString(account), amount, why);
    }

    /** Every payment and refund goes through here. Works while everybody is offline. */
    public void credit(String account, long amount, String why) {
        if (amount <= 0) return;
        if (!net.indcomplex.manage.Away.quiet && away(account)) {
            net.indcomplex.manage.Away.quietly(server, net.indcomplex.manage.Away.ofCargo(account), () -> credit(account, amount, why));
            return;
        }
        // at the offline limit nothing is "away working": a refund or cost share must still count, or it would make room
        if (!net.indcomplex.manage.Away.quiet && server != null) net.indcomplex.manage.AwayCap.count(server, net.indcomplex.manage.Away.ofCargo(account), amount);
        if (!bizId(account).isEmpty()) {
            BizData.Biz b = biz(account);
            if (b != null) { income(b, amount, why); return; }
            UUID heir = data.closed.getOrDefault(account, data.owners.get(account));   // closed a moment ago: never lost
            if (heir != null) pay(heir, amount, why);
            return;
        }
        pay(UUID.fromString(account), amount, why);
    }

    /** A trip has just unloaded n of this at a Loading Bay: a warehouse there may take exactly that much in. */
    public void landed(String account, net.minecraft.core.BlockPos bay, net.minecraft.world.item.ItemStack what, int n) {
        if (getClass() == Env.class) net.indcomplex.estate.Warehouse.landed(server, account, bay, what, n);
    }
    // Hangar rule for cargo aircraft. Only the real server env has it: the self-checks' subclasses leave it open.
    public String hangarRefusal(String account, VehicleType t) { return getClass() == Env.class ? net.indcomplex.estate.Hangars.refusal(server, account, t) : null; }
    public void hangarPark(String account, int vehicle, VehicleType t, int x, int z) { if (getClass() == Env.class) net.indcomplex.estate.Hangars.park(server, account, vehicle, t, x, z); }
    public String hangarGrounded(int vehicle) { return getClass() == Env.class ? net.indcomplex.estate.Hangars.grounded(server, vehicle) : null; }

    // the four places money really moves (the self-check swaps them for a counted wallet)
    protected String spend(BizData.Biz b, UUID actor, long amount, String why) {
        String[] out = new String[1];
        return BizOps.spend(BizData.get(server), b, actor, amount, why, Bank.day(server), out) ? null : out[0];
    }

    protected String take(UUID u, long amount, String why) {
        EconData d = EconData.get(server);
        if (d.balance(u) < amount) return "You need " + net.indcomplex.economy.Money.fmt(amount) + " and have " + net.indcomplex.economy.Money.fmt(d.balance(u)) + ".";
        d.add(u, -amount, why, Bank.day(server));
        return null;
    }

    protected void income(BizData.Biz b, long amount, String why) { BizOps.income(BizData.get(server), b, null, amount, why, Bank.day(server)); }
    protected void pay(UUID u, long amount, String why) { Bank.pay(server, u, amount, why); }

    public void note(String account, String msg) {
        for (UUID u : members(account)) Bank.tell(server, u, "[Shipping] " + msg, false);
    }

    public void tell(String account, String msg) {
        for (UUID u : members(account)) {
            ServerPlayer p = server.getPlayerList().getPlayer(u);
            if (p != null) p.sendSystemMessage(Component.literal("[Shipping] " + msg));
        }
    }
}
