/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.indcomplex.core.Lanes;
import net.indcomplex.economy.EconData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

public final class OilPlantServer {
    private OilPlantServer() {}

    /** what the "Keep" button steps through: as much as fits, 2000, 500, 100, stop */
    private static final int[] LIMITS = {-1, 2000, 500, 100, 0};

    static void act(ServerPlayer p, String action, CompoundTag d) {
        OilSites sites = OilSites.get(p.server);
        String plot = d.getString("plot");
        RefinerySite s = sites.sites.get(plot);
        if (action.equals("open")) { send(p, plot, "", d.getBoolean("first")); return; }
        if (s == null || !OilStaff.member(p, s)) { send(p, "", "That is not your refinery.", false); return; }
        if (!Lanes.on("oil")) { send(p, plot, "The oil business is switched off on this server.", false); return; }
        if (!OilStaff.manages(p, s)) { send(p, plot, "Only the owner (or a partner of the company) can change that.", false); return; }
        OilPlantData data = OilPlantData.get(p.server);
        OilPlantData.Plant pl = data.plant(plot);
        Product pr = Product.values()[Math.floorMod(d.getInt("product"), Product.values().length)];
        String say = "";
        switch (action) {
            case "onoff" -> {
                String spot = d.getString("spot");
                UnitKind k = s.units.get(spot);
                if (k == null) break;
                boolean wasOff = pl.off.remove(spot);
                if (!wasOff) pl.off.add(spot);
                say = k.title + (wasOff ? " switched on." : " switched off.");
            }
            case "limit" -> {
                int i = 0;
                while (i < LIMITS.length - 1 && LIMITS[i] != pl.limit[pr.ordinal()]) i++;
                // LIMITS runs from most to least: "+" (dir 1) goes toward All it can, "-" toward Stop; the ends stay
                pl.limit[pr.ordinal()] = LIMITS[Math.max(0, Math.min(LIMITS.length - 1, i - Integer.signum(d.getInt("dir"))))];
                say = OilStaff.name(pr) + ": " + limitText(pl.limit[pr.ordinal()]) + ".";
            }
            case "barrel" -> {
                pl.barrel ^= 1 << pr.ordinal();
                say = OilStaff.name(pr) + (pl.barrels(pr) ? " is put into barrels." : " stays in the tanks.");
            }
            default -> { }
        }
        OilUnits.refresh(s, pl, p.server.overworld().getGameTime());
        data.setDirty();
        sites.setDirty();
        OilPlant.sync(p.server.overworld(), s);
        send(p, plot, say, false);
    }

    static String limitText(int l) { return l < 0 ? "make as much as fits" : l == 0 ? "stop making it" : "keep " + l + " barrels"; }

    /** Opens or refreshes the page. */
    static void send(ServerPlayer p, String plot, String say, boolean first) {
        OilSites sites = OilSites.get(p.server);
        RefinerySite s = sites.sites.get(plot);
        if (s != null && !OilStaff.member(p, s)) s = null;
        if (s == null) for (RefinerySite x : sites.sites.values()) if (OilStaff.member(p, x)) { s = x; break; }
        CompoundTag t = new CompoundTag();
        t.putString("say", say);
        t.putBoolean("first", first);
        if (s != null) view(p, s, t);
        PacketDistributor.sendToPlayer(p, new OilPlantNet.View(t));
    }

    private static void view(ServerPlayer p, RefinerySite s, CompoundTag t) {
        OilSites sites = OilSites.get(p.server);
        OilPlantData.Plant pl = OilPlantData.get(p.server).plant(s.plot);
        long now = p.server.overworld().getGameTime(), day = net.indcomplex.economy.Bank.day(p.server);
        t.putString("plot", s.plot);
        ListTag units = new ListTag();
        for (OilPlots.Spot spot : OilPlots.spots()) {
            if (spot.kind() == UnitKind.TANK) continue;
            CompoundTag u = new CompoundTag();
            UnitKind k = spot.kind();
            u.putString("spot", spot.id());
            u.putString("name", k.title + " " + spot.id().replaceAll("[a-z]", ""));
            u.putString("flow", k.in == null ? "Tanks > barrels" : OilStaff.name(k.in) + " > " + OilStaff.name(k.out));
            u.putInt("rate", k.perHour);
            boolean has = s.units.containsKey(spot.id());
            OilUnits.State st = has ? OilUnits.State.of(pl.state.getOrDefault(spot.id(), 0)) : OilUnits.State.EMPTY;
            u.putBoolean("has", has);
            u.putBoolean("off", pl.off.contains(spot.id()));
            u.putInt("lamp", st.lamp());
            u.putString("status", has ? st.text + (s.handRun.getOrDefault(spot.id(), 0L) > now && !s.staff.contains(Role.REFINERY_OPERATOR)
                    ? " (started by hand, " + (s.handRun.get(spot.id()) - now) / 1200 + " min left)" : "")
                    : "Empty. Put a " + k.title + " on the " + OilUnits.colour(k) + " spot.");
            units.add(u);
        }
        t.put("units", units);
        ListTag stock = new ListTag();
        for (Product pr : Product.values()) {
            CompoundTag x = new CompoundTag();
            x.putString("name", OilStaff.name(pr));
            x.putLong("tank", s.amount(pr) / RefinerySite.MB);
            x.putLong("cap", s.capacity(pr) / RefinerySite.MB);
            x.putInt("limit", pl.limit[pr.ordinal()]);
            x.putBoolean("barrel", pl.barrels(pr));
            x.putInt("filler", s.atFiller[pr.ordinal()]);
            x.putInt("depot", s.depot[pr.ordinal()]);
            x.putLong("price", OilStaff.price(p.server, pr));
            x.putInt("sold", pr.perDay - sites.left(s.owner, pr, day));
            x.putInt("day", pr.perDay);
            stock.add(x);
        }
        t.put("stock", stock);
        int wages = 0;
        for (Role r : Role.values()) if (StaffData.get(p.server).crew(s.plot).has(r)) wages += r.wage;
        t.putInt("wages", wages);
        net.indcomplex.business.BizData.Biz b = s.biz.isEmpty() ? null : net.indcomplex.business.BizData.get(p.server).biz.get(s.biz);
        t.putLong("money", b != null ? b.balance : EconData.get(p.server).balance(s.owner));
        t.putString("account", b != null ? b.name : "Your account");
        t.putString("pipeline", OilStaff.pipeLine(s));
        t.putString("lastSale", StaffData.get(p.server).crew(s.plot).lastSale);
    }
}
