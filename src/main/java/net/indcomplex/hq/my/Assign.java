/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.hq.my;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.indcomplex.business.BizData;
import net.indcomplex.business.ShopCounterBE;
import net.indcomplex.campus.CampusData;
import net.indcomplex.campus.Order;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.space.SiteRec;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.site.Assembly;
import net.indcomplex.turnkey.install.InstallData;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.company.CompanyData;
import net.indcomplex.company.CompanySales;
import net.indcomplex.economy.Bank;
import net.indcomplex.estate.EstateData;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.indcomplex.landsale.LandData;
import net.indcomplex.landsale.LandNumbers;
import net.indcomplex.manage.Crew;
import net.indcomplex.minemgmt.MineBook;
import net.indcomplex.mining.MineSites;
import net.indcomplex.mining.OreApi;
import net.indcomplex.mining.OreWork;
import net.indcomplex.property.BuildQueue;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.PropertyExt;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public final class Assign {
    private Assign() {}

    private static final int NAME_MAX = 28;

    // ------------------------------------------------------------------ land
    /** These claims and the rest of any joined site they are part of (same owner side), so a site is never split. */
    public static List<Claim> whole(ServerLevel ow, List<Claim> claims) {
        Set<Claim> out = new LinkedHashSet<>(claims);
        PropertyData pd = PropertyData.get(ow);
        for (Claim c : claims) {
            if (c.kind != Claim.Kind.DEED) continue;
            for (EstateData.Site s : EstateData.get(ow.getServer()).sites.values()) {
                if (!s.claims.contains(c.id)) continue;
                String cb = c.company() ? c.biz : "";
                for (Claim d : pd.deeds) {
                    String db = d.company() ? d.biz : "";
                    if (s.claims.contains(d.id) && (cb.isEmpty() ? java.util.Objects.equals(d.owner, c.owner) && db.isEmpty() : cb.equals(db))) out.add(d);
                }
            }
        }
        return new ArrayList<>(out);
    }

    private static String nameOf(MinecraftServer s, String account) {
        if (!account.startsWith("b:")) return "you";
        BizData.Biz b = BizData.get(s).biz.get(account.substring(2));
        return b == null ? "a closed company" : b.name;
    }

    private static String accountOf(Claim c) { return Places.accountOf(c.company() ? c.biz : "", c.owner); }

    /** Why the player may not put anything into this account, or null. */
    private static String target(MinecraftServer s, UUID u, String to) {
        if (to.equals("p:" + u)) return null;
        BizData.Biz b = to.startsWith("b:") ? BizData.get(s).biz.get(to.substring(2)) : null;
        if (b == null || b.role(u) < BizData.OWNER) return "You can only move things into a company you own.";
        if (onSale(s, b.id)) return b.name + " is offered for sale. Cancel the offer first.";
        return null;
    }

    private static boolean onSale(MinecraftServer s, String bizId) {
        CompanySales.Sale sale = CompanyData.get(s).sales.get(bizId);
        return sale != null && Bank.day(s) < sale.expiresDay;
    }

    /** Why this land cannot go from where it is to the account, or null. Changes nothing. */
    public static String why(MinecraftServer s, UUID u, List<Claim> claims, String to) {
        String no = target(s, u, to);
        if (no != null) return no;
        BizData bd = BizData.get(s);
        List<Claim> moving = new ArrayList<>();
        for (Claim c : claims) {
            if (c.owner == null) return "That property is not there any more.";
            if (c.company()) {
                BizData.Biz from = bd.biz.get(c.biz);
                if (from == null || from.role(u) < BizData.OWNER) return "Only an owner of " + c.ownerLabel() + " can move it.";
                if (onSale(s, c.biz)) return from.name + " is offered for sale. Cancel the offer first.";
            } else if (!c.owner.equals(u) && !c.heirs.containsKey(u)) return "Only " + c.ownerName + ", who is on the deed, can move it.";
            if (!accountOf(c).equals(to)) moving.add(c);
        }
        if (moving.isEmpty()) return (to.startsWith("b:") ? nameOf(s, to) + " already has it." : "It is already yours.");
        for (Claim c : moving) {
            if (!c.heirs.isEmpty() && !(c.heirs.containsKey(u) && (c.heirs.size() == 1 || !c.company()))) return "This land came from a closed company and stays as it is until it is sold.";
            String held = net.indcomplex.landsale.Busy.whyMove(c);   // 042: a running refinery moves with all that is in it
            if (held != null) return held;
            String racks = net.indcomplex.datacenter.DataCenter.handover(s, c);
            if (racks != null) return racks;
            String rocket = launch(s, c, accountOf(c));
            if (rocket != null) return rocket;
            String coming = onTheWay(s, c, to);
            if (coming != null) return coming;
            String goods = goods(s, c, Crew.cargoId(accountOf(c)), moving);
            if (goods != null) return goods;
            MineSites.Site site = OreWork.mineSite(c);
            if (site != null && !OreApi.hasAccess(s, Crew.cargoId(to), site.id))
                return (to.startsWith("b:") ? nameOf(s, to) + " needs" : "You need") + " site access to " + site.name + " first.";
        }
        String cut = net.indcomplex.campus.SiteSale.cut(s.overworld(), moving);   // 042 milsite
        if (cut != null) return cut;
        LandData land = LandData.get(s);
        int parcels = 0, held = 0;
        for (Claim c : moving) if (c.kind == Claim.Kind.DEED && land.isParcel(c.id) && !net.indcomplex.estate.Estate.extraPiece(c.id) && !c.key.startsWith("park_")) parcels++;
        for (Claim c : PropertyData.get(s.overworld()).deeds)
            if (land.isParcel(c.id) && !net.indcomplex.estate.Estate.extraPiece(c.id) && !c.key.startsWith("park_") && c.owner != null && accountOf(c).equals(to)) held++;
        if (parcels > 0 && held + parcels > LandNumbers.MAX_PARCELS)
            return "No one may hold more than " + LandNumbers.MAX_PARCELS + " parcels: " + (to.startsWith("b:") ? nameOf(s, to) + " has " : "you have ") + held + " and this is " + parcels + " more.";
        return null;
    }

    /** A rocket, ship or countdown keeps its saved owner: moving the mount from under it would strand it. */
    private static String launch(MinecraftServer s, Claim c, String old) {
        SpaceData d = SpaceData.get(s);
        for (SiteRec r : d.pieces())
            if (r.piece().equals("launch_mount") && c.contains(r.pos().getX(), r.pos().getZ()) && Assembly.holds(d, r.pos(), old))
                return "A rocket, ship or countdown is on a launch mount there. Unload or finish it first.";
        return null;
    }

    /** Machines still on the way were paid by someone: they may not end up with another account. */
    private static String onTheWay(MinecraftServer s, Claim c, String to) {
        ConstructData cons = ConstructData.get(s.overworld());
        for (InstallData.Line l : InstallData.get(s).lines.values()) {
            String paid = l.account.bizId().isEmpty() ? "p:" + l.account.player() : "b:" + l.account.bizId();
            if (paid.equals(to)) continue;
            boolean here;
            if (l.order > 0) {
                Order o = CampusData.get(s).orders.get(l.order);
                here = o != null && o.on(c);
            } else {
                ConstructData.Site site = cons.sites.get(l.site);
                here = site != null && c.contains(site.cx, site.cz);
            }
            if (here) return "Machines paid for by " + nameOf(s, paid) + " are still on the way to it. Let them arrive, or cancel them, first.";
        }
        return null;
    }

    /** Goods that are kept per account would stay with the old side while their land goes: they must be gone first. */
    private static String goods(MinecraftServer s, Claim c, String old, List<Claim> moving) {
        CargoData data = CargoData.get(s);
        Set<String> keys = new LinkedHashSet<>();
        MineSites.Site site = OreWork.mineSite(c);
        if (site != null) {
            keys.add(OreApi.key(site.id));
            MineBook.Cfg cfg = MineBook.get(s).plots.get(c.key);
            if (cfg != null && cfg.account.equals(old) && (!cfg.owed.isEmpty() || !cfg.toMill.isEmpty()))
                return "Goods of " + site.name + " are still waiting to be delivered. Sell or deliver them first.";
        }
        Set<String> stays = new java.util.HashSet<>();   // a cargo store that another Loading Bay of the old side still reaches
        for (BlockPos bay : data.bayList(old)) {
            String key = data.key(old, net.indcomplex.cargo.Places.bayId(bay));
            boolean goes = false;
            for (Claim m : moving) goes |= m.contains(bay.getX(), bay.getZ());
            if (!goes) stays.add(key);
            else if (c.contains(bay.getX(), bay.getZ())) keys.add(key);
        }
        keys.removeAll(stays);
        for (String key : keys) {
            for (ItemStack stack : data.store(old, key))
                if (!stack.isEmpty()) return "Its " + (CargoData.isBayKey(key) || site == null ? "cargo store" : "warehouse") + " still holds goods. Sell or deliver them first.";
            for (CargoData.Job j : data.jobs.values())
                if (j.account.equals(old) && (key.equals(j.from) || key.equals(j.to))) return "A truck or ship is still working for it. Let the delivery finish first.";
        }
        for (EstateData.Site es : EstateData.get(s).sites.values())
            for (EstateData.Delivery d : es.inbox)
                if (d.account.equals(old) && c.contains(BlockPos.of(d.bay).getX(), BlockPos.of(d.bay).getZ()))
                    return "Goods are waiting to be unloaded at its warehouse. Let that finish first.";
        return null;
    }

    /** Moves the land, all of it or nothing. null = moved. */
    public static String land(MinecraftServer s, UUID u, List<Claim> claims, String to) {
        if (claims.isEmpty()) return "That property is not there any more.";
        String no = why(s, u, claims, to);
        if (no != null) return no;
        ServerLevel ow = s.overworld();
        BizData bd = BizData.get(s);
        BizData.Biz dest = to.startsWith("b:") ? bd.biz.get(to.substring(2)) : null;
        ServerPlayer p = s.getPlayerList().getPlayer(u);
        String me = dest != null ? dest.nameOf(u) : p != null ? p.getGameProfile().getName() : "";
        Map<String, String> from = new LinkedHashMap<>();   // company that loses some -> what it was
        String first = "";
        net.indcomplex.estate.Estate.staleRunBy(s, claims.stream().filter(c -> !accountOf(c).equals(to)).toList(), null, true);
        for (Claim c : claims) {
            if (accountOf(c).equals(to)) continue;
            String title = c.business.isEmpty() ? (c.kind == Claim.Kind.DEED ? "Land" : "Lot") + " at " + (c.x0 + c.x1) / 2 + ", " + (c.z0 + c.z1) / 2 : c.business;
            if (first.isEmpty()) first = title;
            if (c.company()) from.putIfAbsent(c.biz, title);
            String name = me.isEmpty() ? c.ownerName : me;
            c.biz = dest == null ? "" : dest.id;
            c.owner = u;
            c.ownerName = name;
            c.partners.remove(u);
            if (c.heirs.containsKey(u)) { c.heirs.clear(); c.heirsOf = ""; }
            net.indcomplex.power.TownPower.ownerMoved(ow, c);
            if (c.kind == Claim.Kind.EXT) PropertyExt.refresh(ow, c);
            else if (c.kind == Claim.Kind.LOT) BuildQueue.refreshSigns(ow, c);
            OreWork.follow(s, c);
        }
        PropertyData.get(ow).setDirty();
        net.indcomplex.oil.site.OilLand.follow(s);
        Places.forget();
        long day = Bank.day(s);
        from.forEach((id, title) -> {
            BizData.Biz b = bd.biz.get(id);
            if (b != null) b.note("D" + day + "  " + b.nameOf(u) + " moved " + title + " to " + (dest == null ? b.nameOf(u) : dest.name));
        });
        if (dest != null) dest.note("D" + day + "  " + dest.nameOf(u) + " moved " + first + " in");
        bd.setDirty();
        return null;
    }

    // ------------------------------------------------------------------ one facility, shops too
    private static ShopCounterBE counter(MinecraftServer s, Places.Place q) {
        BlockPos at = BlockPos.of(q.shop.pos);
        ServerLevel ow = s.overworld();
        net.indcomplex.core.ChunkGate.loadBriefly(ow, at);
        return ow.isLoaded(at) && ow.getBlockEntity(at) instanceof ShopCounterBE be ? be : null;
    }

    /** Why the player cannot move this facility there, or null. */
    static String why(ServerPlayer p, Places.Place q, String to) {
        MinecraftServer s = p.server;
        UUID u = p.getUUID();
        if (q.shop == null) {
            if (q.claims.isEmpty()) return "It has no land of its own, so there is nothing to move.";
            return why(s, u, whole(s.overworld(), q.claims), to);
        }
        String no = target(s, u, to);
        if (no != null) return no;
        ShopCounterBE be = counter(s, q);
        if (be == null) return "Go to the shop first: its counter is too far away.";
        BizData.Biz from = be.bizId.isEmpty() ? null : BizData.get(s).biz.get(be.bizId);
        if (from != null ? from.role(u) < BizData.OWNER : !u.equals(be.owner)) return "Only the shop's owner can move it.";
        if (from != null && onSale(s, from.id)) return from.name + " is offered for sale. Cancel the offer first.";
        if (Places.accountOf(from == null ? "" : from.id, be.owner).equals(to)) return to.startsWith("b:") ? nameOf(s, to) + " already has it." : "It is already yours.";
        return null;
    }

    static Outcome move(ServerPlayer p, String key, String to) {
        Places.Place q = Places.find(p, key);
        if (q == null) return Outcome.no("That is not yours any more.");
        String no = why(p, q, to);
        if (no != null) return Outcome.no(no);
        if (q.shop == null) {
            no = land(p.server, p.getUUID(), whole(p.server.overworld(), q.claims), to);
            if (no != null) return Outcome.no(no);
        } else {
            ShopCounterBE be = counter(p.server, q);
            be.bizId = to.startsWith("b:") ? to.substring(2) : "";
            be.owner = p.getUUID();
            be.ownerName = p.getGameProfile().getName();
            be.refreshSign();
            be.note(p.serverLevel().getServer().overworld());
            Places.forget();
        }
        return Outcome.yes(q.name + " now belongs to " + nameOf(p.server, to) + ". Nothing was charged.");
    }

    private static String renameWhy(ServerPlayer p, Places.Place q) {
        UUID u = p.getUUID();
        if (q.shop != null) {
            ShopCounterBE be = counter(p.server, q);
            if (be == null) return "Go to the shop first: its counter is too far away.";
            return be.level(p) >= 2 ? null : "Only partners and owners name the shop.";
        }
        if (q.claims.isEmpty()) return "It has no land of its own, so it cannot be named.";
        for (Claim c : q.claims) {
            BizData.Biz b = c.company() ? BizData.get(p.server).biz.get(c.biz) : null;
            if (!(u.equals(c.owner) || b != null && b.role(u) >= BizData.OWNER)) return "Only the owner can rename it.";
        }
        return null;
    }

    /** An empty name goes back to the automatic one. The same name goes on the signs. */
    static Outcome rename(ServerPlayer p, String key, String name) {
        Places.Place q = Places.find(p, key);
        if (q == null) return Outcome.no("That is not yours any more.");
        String no = renameWhy(p, q);
        if (no != null) return Outcome.no(no);
        String n = name.replace("§", "").strip();
        if (n.length() > NAME_MAX) n = n.substring(0, NAME_MAX).strip();
        if (q.shop != null) {
            ShopCounterBE be = counter(p.server, q);
            be.customName = n.length() > 24 ? n.substring(0, 24).strip() : n;
            be.refreshSign();
            be.note(p.server.overworld());
        } else {
            ServerLevel ow = p.server.overworld();
            for (Claim c : q.claims) {
                c.business = n;
                if (c.kind == Claim.Kind.EXT) PropertyExt.refresh(ow, c);
                else if (c.kind == Claim.Kind.LOT) BuildQueue.refreshSigns(ow, c);
            }
            PropertyData.get(ow).setDirty();
        }
        return Outcome.yes(n.isEmpty() ? "The name is automatic again." : "Named " + n + ".");
    }

    // ------------------------------------------------------------------ what the screen shows
    private static String question(ServerPlayer p, Places.Place q, String to) {
        String what = q.name + (q.buildings.isEmpty() ? "" : " (" + String.join(", ", q.buildings) + ")");
        if (what.length() > 140) what = what.substring(0, 137) + "...";
        int land = q.shop == null ? whole(p.server.overworld(), q.claims).size() : 0;
        if (land > 1) what += ", all " + land + " pieces of its land";
        String who = (to.startsWith("b:") ? "Everyone in " + nameOf(p.server, to) + " can then use it."
                : "Only you (and partners you added) keep it.")
                + " Staff you hire on its page are paid by whoever has it; staff hired elsewhere keep their old payer, and factory sales go to whoever sells.";
        List<String> shared = q.shop != null ? List.of()
                : net.indcomplex.estate.Estate.staleRunBy(p.server, whole(p.server.overworld(), q.claims), null, false);
        if (!shared.isEmpty()) who += " 'Who may use this building' is reset for: " + String.join(", ", shared) + ".";
        return "Move " + what + " to " + nameOf(p.server, to) + "? " + (q.shop != null ? "Its stock goes with it. " : "") + "Free: no money changes hands. " + who;
    }

    private static Action moveTo(ServerPlayer p, Places.Place q, String to, String label) {
        String no = why(p, q, to);
        CompoundTag a = new CompoundTag();
        if (no != null) {
            a.putString("why", label + ": " + no);
            return new Action("client:why", label, a, false);
        }
        a.putString("key", q.key);
        a.putString("to", to);
        a.putString("ask", question(p, q, to));
        return new Action("move", label, a, true);
    }

    private static boolean his(ServerPlayer p, String account) {
        if (account.equals("p:" + p.getUUID())) return true;
        BizData.Biz b = account.startsWith("b:") ? BizData.get(p.server).biz.get(account.substring(2)) : null;
        return b != null && b.role(p.getUUID()) >= BizData.OWNER;
    }

    /** The "Belongs to" line of a facility page, with its Move and Rename buttons. */
    static Row belongs(ServerPlayer p, Places.Place q) {
        List<Action> buttons = new ArrayList<>();
        boolean heirCan = q.claims.stream().anyMatch(c -> !c.company() && c.heirs.containsKey(p.getUUID()));
        boolean can = (his(p, q.account) || heirCan) && (q.shop != null || !q.claims.isEmpty());
        if (can) {
            if (!q.account.equals("p:" + p.getUUID())) buttons.add(moveTo(p, q, "p:" + p.getUUID(), "Move to Myself"));
            for (BizData.Biz b : BizData.get(p.server).biz.values())
                if (b.role(p.getUUID()) >= BizData.OWNER && !q.account.equals("b:" + b.id)) buttons.add(moveTo(p, q, "b:" + b.id, "Move to " + b.name));
        }
        if ((q.shop != null || !q.claims.isEmpty()) && renameWhy(p, q) == null) buttons.add(new Action("client:rename", "Rename", new CompoundTag(), false));
        String owner = q.account.startsWith("b:") ? nameOf(p.server, q.account) : q.account.equals("p:" + p.getUUID()) ? "Myself" : "another player";
        return new Row(Places.BUY, "belongs", "Belongs to: " + owner, can ? "Moving it is free and changes nothing on the land." : "Only an owner can move it.", "", buttons);
    }

    static List<Row> buildRows(ServerPlayer p, String to) {
        List<Row> out = new ArrayList<>();
        if (target(p.server, p.getUUID(), to) != null) return out;
        BizData.Biz pays = net.indcomplex.business.Business.active(p);
        String payer = pays == null ? "your own money" : pays.name, payId = pays == null ? "p:" + p.getUUID() : "b:" + pays.id;
        List<Action> fix = new ArrayList<>();
        if (to.startsWith("b:") && !to.equals(payId)) {
            net.minecraft.nbt.CompoundTag a = new net.minecraft.nbt.CompoundTag();
            a.putString("to", to);
            fix.add(new Action("client:paywith", "Pay with " + nameOf(p.server, to), a, false));
        }
        for (Places.Place q : Places.list(p)) {
            if (q.shop != null || !(q.account.equals(to) || !to.startsWith("b:") && q.account.startsWith("p:"))) continue;
            Claim deed = q.claims.stream().filter(c -> c.kind == Claim.Kind.DEED && c.isMember(p.getUUID())).findFirst().orElse(null);
            if (deed == null) continue;
            net.minecraft.nbt.CompoundTag a = new net.minecraft.nbt.CompoundTag();
            a.putInt("claim", deed.id);
            List<Action> buttons = new ArrayList<>();
            buttons.add(new Action("client:build", "Choose a building", a, false));
            buttons.addAll(fix);
            out.add(new Row(Places.BUY, "build" + q.key, "Build on " + q.name, "The builders are paid with your \"Pay with\" choice, now " + payer
                    + ". Name the new facility afterwards with Rename on its page.", "", buttons));
        }
        List<Action> buttons = new ArrayList<>();
        net.minecraft.nbt.CompoundTag app = new net.minecraft.nbt.CompoundTag();
        app.putString("app", "land");
        buttons.add(new Action("client:app", "Buy land", app, false));
        buttons.addAll(fix);
        String name = to.startsWith("b:") ? nameOf(p.server, to) : "you";
        out.add(new Row(Places.BUY, "buyland", out.isEmpty() ? "First buy land for " + name : "Buy more land",
                "A building needs land. Land bought now is paid with " + payer + "; if it is not listed under " + name + " after buying, press Add on it below.", "", buttons));
        return out;
    }

    static List<Row> addRows(ServerPlayer p, String to) {
        List<Row> out = new ArrayList<>();
        if (target(p.server, p.getUUID(), to) != null) return out;
        for (Places.Place q : Places.list(p)) {
            if (q.account.equals(to) || !his(p, q.account)) continue;
            String about = (q.label.isEmpty() ? q.kind : q.buildings.isEmpty() ? q.label : String.join(", ", q.buildings))
                    + ". Now in " + (q.account.startsWith("b:") ? nameOf(p.server, q.account) : "Myself") + ".";
            out.add(new Row(Places.BUY, "add" + q.key, q.name, about, "", List.of(moveTo(p, q, to, "Add"))));
        }
        return out;
    }
}
