/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.turnkey.launch;

import net.indcomplex.campus.Campus;
import net.indcomplex.campus.CampusData;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.Looks;
import net.indcomplex.hq.Outcome;
import net.indcomplex.landsale.Land;
import net.indcomplex.landsale.LandQuote;
import net.indcomplex.landsale.LandSize;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.turnkey.Spot;
import net.indcomplex.turnkey.Spots;
import net.indcomplex.turnkey.Turnkey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

final class LaunchOrder {
    private LaunchOrder() {}

    static final String SITE = "launch_site", SITE_ANVIL = "launch_site_anvil";
    /** the same number as campus/CrewRates.GROUND_PER_BLOCK: only for the "about" price on this page */
    private static final double GROUND_PER_BLOCK = 3.0;

    /** the spot ids of a piece that a package installs: everything it needs, nothing optional */
    static List<String> needed(String piece, int style) {
        return Spots.of(piece, style).stream().filter(Spot::needed).map(Spot::id).toList();
    }
    /** one turbine for the Heron and test areas; two more when the Anvil area is there */
    static List<String> generators(boolean first, boolean anvil) {
        List<String> out = new ArrayList<>();
        if (first) out.add("power_1");
        if (anvil) { out.add("power_2"); out.add("power_3"); }
        return out;
    }

    /** one row per kind of item: name, count, list price and installation fee of all of them */
    private static void list(ListTag out, String piece, int style, List<String> ids) {
        for (Spot s : Spots.of(piece, style)) {
            if (!ids.contains(s.id())) continue;
            long price = net.indcomplex.turnkey.install.Install.price(s);
            if (price <= 0) continue;
            String name = net.indcomplex.turnkey.install.Install.itemName(s.item());
            CompoundTag row = null;
            for (int i = 0; i < out.size(); i++) if (out.getCompound(i).getString("name").equals(name)) row = out.getCompound(i);
            if (row == null) { row = new CompoundTag(); row.putString("name", name); out.add(row); }
            row.putInt("n", row.getInt("n") + 1);
            row.putLong("list", row.getLong("list") + price);
            row.putLong("fee", row.getLong("fee") + Spots.fee(price));
        }
    }
    /** a finished power yard on this land, or null */
    private static ConstructData.Site powerYard(ServerPlayer p, Claim c) {
        for (ConstructData.Site s : ConstructData.get(p.server.overworld()).sites.values())
            if (c != null && s.done && s.what.equals("launch_power") && c.contains(s.cx, s.cz)) return s;
        return null;
    }
    /** what the installer would charge for this package */
    static long equipment(int style, boolean anvil, boolean gens) {
        long sum = quote("launch_heron", style, needed("launch_heron", style)) + quote("launch_test", style, needed("launch_test", style));
        if (anvil) sum += quote("launch_anvil", style, needed("launch_anvil", style));
        if (gens) sum += quote("launch_power", style, generators(true, anvil));
        return sum;
    }
    private static long quote(String piece, int style, List<String> ids) { return Turnkey.installer.quote(piece, style, ids); }

    static long buildings(Catalogue.Firm f, boolean anvil) {
        long sum = 0;
        for (String id : new String[]{"launch_control", "launch_test", "launch_heron", anvil ? "launch_anvil" : "launch_ground", "launch_power"}) {
            Catalogue.Piece p = Catalogue.piece(id);
            if (p != null) sum += Catalogue.price(f, p, 0);
        }
        return sum + Math.round((double) LandSize.M.side * LandSize.M.side * GROUND_PER_BLOCK * f.mult());
    }

    static void handle(ServerPlayer p, String action, CompoundTag d) {
        String say = "";
        if (!Turnkey.on()) say = Turnkey.OFF;
        else if (p.level() != p.server.overworld()) say = "Builders only work in the overworld. Go there first.";
        else if (action.equals("order")) say = order(p, d);
        else if (action.equals("anvil")) say = addAnvil(p, d);
        CompoundTag t = state(p, d);
        t.putString("say", say);
        LaunchNet.send(p, t);
    }

    private static Catalogue.Firm firm(String id) {
        for (Catalogue.Firm f : Campus.firms()) if (f.id().equals(id)) return f;
        return Campus.firms().isEmpty() ? null : Campus.firms().get(0);
    }
    private static int style(CompoundTag d) {
        List<Integer> looks = Looks.of("launch_control");
        return looks.isEmpty() ? 0 : looks.get(Math.floorMod(d.getInt("look"), looks.size()));
    }

    /** own parcels big enough for the site, with no order on them */
    private static List<Claim> parcels(ServerPlayer p) {
        List<Claim> out = new ArrayList<>();
        for (Claim c : PropertyData.get(p.server.overworld()).deeds)
            if (c.isMember(p.getUUID()) && c.x1 - c.x0 + 1 >= LandSize.M.side && c.z1 - c.z0 + 1 >= LandSize.M.side
                    && Campus.orderOn(p.server, c.kind, c.id) == null) out.add(c);
        return out;
    }
    private static List<ConstructData.Site> grounds(ServerPlayer p) {
        ServerLevel ow = p.server.overworld();
        List<ConstructData.Site> out = new ArrayList<>();
        for (ConstructData.Site s : ConstructData.get(ow).sites.values())
            if (s.done && s.what.equals("launch_ground") && claimAt(p, s) != null) out.add(s);
        return out;
    }
    private static Claim claimAt(ServerPlayer p, ConstructData.Site s) {
        for (Claim c : PropertyData.get(p.server.overworld()).deeds) if (c.isMember(p.getUUID()) && c.contains(s.cx, s.cz)) return c;
        return null;
    }

    private static CompoundTag state(ServerPlayer p, CompoundTag d) {
        CompoundTag t = new CompoundTag();
        boolean on = Turnkey.on();
        t.putBoolean("on", on);
        if (!on) return t;
        Catalogue.Firm f = firm(d.getString("firm"));
        if (f == null) return t;
        int style = style(d);
        boolean anvil = d.getBoolean("anvil"), gens = d.getBoolean("gens"), equip = d.getBoolean("equip");
        t.putString("firm", f.id());
        ListTag firms = new ListTag();
        for (Catalogue.Firm x : Campus.firms()) firms.add(net.minecraft.nbt.StringTag.valueOf(x.id()));
        t.put("firms", firms);
        t.putInt("firmAt", Math.max(0, Campus.firms().indexOf(f)));
        t.putInt("firmPct", (int) Math.round((f.mult() - 1) * 100));
        t.putInt("lookAt", Math.floorMod(d.getInt("look"), Math.max(1, Looks.of("launch_control").size())));
        t.putInt("looks", Looks.of("launch_control").size());
        t.putString("firmName", f.name());
        t.putString("lookName", Looks.name(style));
        t.putString("picture", Looks.picture("launch_control", style));
        t.putLong("buildings", buildings(f, anvil));
        t.putLong("equipment", equip ? equipment(style, anvil, gens) : 0);
        List<Claim> own = parcels(p);
        t.putInt("parcels", own.size());
        int pick = Math.floorMod(d.getInt("parcel"), own.size() + 1);
        if (pick < own.size()) {
            Claim c = own.get(pick);
            t.putString("land", "Your parcel at " + (c.x0 + c.x1) / 2 + ", " + (c.z0 + c.z1) / 2);
            t.putLong("landPrice", 0);
        } else {
            LandQuote q = Land.quote(p, LandSize.M, p.blockPosition().getX(), p.blockPosition().getZ());
            t.putString("land", "Buy a " + LandSize.M.side + " x " + LandSize.M.side + " parcel where you stand");
            t.putLong("landPrice", q.price());
            if (!q.ok()) t.putString("landNo", q.refusals().get(0).say());
        }
        ListTag g = new ListTag();
        for (ConstructData.Site s : grounds(p)) {
            CompoundTag c = new CompoundTag();
            c.putInt("site", s.id);
            c.putString("name", "Anvil ground at " + s.cx + ", " + s.cz);
            Claim at = claimAt(p, s);
            boolean yard = powerYard(p, at) != null;
            int look = Looks.has("launch_anvil", s.style) ? s.style : style;
            c.putBoolean("noYard", equip && gens && !yard);
            c.putLong("equipment", equip ? quote("launch_anvil", look, needed("launch_anvil", look))
                    + (gens && yard ? quote("launch_power", look, generators(false, true)) : 0) : 0);
            g.add(c);
        }
        t.put("grounds", g);
        t.putLong("anvilPrice", Catalogue.price(f, Catalogue.piece("launch_anvil"), 0));
        t.putString("site", "textures/gui/turnkey/site_" + Looks.picture("launch_control", style).replaceAll(".*__|\\.png$", "") + ".png");
        ListTag items = new ListTag();
        if (equip) {
            list(items, "launch_heron", style, needed("launch_heron", style));
            list(items, "launch_test", style, needed("launch_test", style));
            if (anvil) list(items, "launch_anvil", style, needed("launch_anvil", style));
            if (gens) list(items, "launch_power", style, generators(true, anvil));
        }
        t.put("items", items);
        return t;
    }

    private static String order(ServerPlayer p, CompoundTag d) {
        Catalogue.Firm f = firm(d.getString("firm"));
        int style = style(d);
        boolean anvil = d.getBoolean("anvil"), gens = d.getBoolean("gens"), equip = d.getBoolean("equip");
        if (f == null || style == 0) return "The launch site cannot be ordered on this server right now.";
        List<Claim> own = parcels(p);
        int pick = Math.floorMod(d.getInt("parcel"), own.size() + 1);
        Claim land;
        String bought = "";
        if (pick < own.size()) land = own.get(pick);
        else {
            if (!net.indcomplex.core.Lanes.on("hq") || !net.indcomplex.hq.HqConfig.builders()) return net.indcomplex.hq.HqConfig.OFF;
            int x = p.blockPosition().getX(), z = p.blockPosition().getZ();
            LandQuote q = Land.quote(p, LandSize.M, x, z);
            if (!q.ok()) return q.refusals().get(0).say();
            if (d.getLong("shown") != q.price()) return "The land here now costs $" + q.price() + ". Press Order again.";
            String taken = Campus.spotTaken(p.server.overworld(), q.area().x0(), q.area().z0(), q.area().x1(), q.area().z1());
            if (taken != null) return taken;
            for (ConstructData.Site s : ConstructData.get(p.server.overworld()).sites.values())
                if (q.area().x0() <= s.x0b && q.area().x1() >= s.x0b && q.area().z0() <= s.z0b && q.area().z1() >= s.z0b)
                    return "Something is already built on this ground.";
            Outcome o = Land.buy(p, LandSize.M, x, z);
            if (!o.ok()) return o.say();
            var deeds = PropertyData.get(p.server.overworld()).deeds;
            land = deeds.get(deeds.size() - 1);
            bought = o.say() + " ";
        }
        Outcome o = Campus.survey(p, land.id, anvil ? SITE_ANVIL : SITE, f.id(), d.getInt("front"), style);
        if (!o.ok()) return bought + o.say();
        String say = bought + "The builders are surveying. Open Sites to check and confirm the buildings.";
        if (equip) {
            List<String> ids = new ArrayList<>(needed("launch_heron", style));
            ids.addAll(needed("launch_test", style));
            if (anvil) ids.addAll(needed("launch_anvil", style));
            if (gens) ids.addAll(generators(true, anvil));
            String no = Turnkey.installer.buy(p, CampusData.get(p.server).nextId - 1, true, ids);
            say = no.isEmpty() ? say + " The equipment is paid and is installed as the buildings stand." : "Equipment not bought: " + no + " " + say;
        }
        return say;
    }

    private static String addAnvil(ServerPlayer p, CompoundTag d) {
        Catalogue.Firm f = firm(d.getString("firm"));
        ConstructData.Site g = null;
        for (ConstructData.Site s : grounds(p)) if (s.id == d.getInt("site")) g = s;
        if (f == null || g == null) return "That reserved ground is not there any more.";
        Claim c = claimAt(p, g);
        int style = Looks.has("launch_anvil", g.style) ? g.style : style(d);
        Outcome o = Campus.addon(p, c.id, g.id, "launch_anvil", f.id(), style);
        if (!o.ok()) return o.say();
        String say = o.say();
        if (d.getBoolean("equip")) {
            List<String> ids = needed("launch_anvil", style);
            String no = Turnkey.installer.buy(p, CampusData.get(p.server).nextId - 1, true, ids);
            say = no.isEmpty() ? say + " The Anvil equipment is paid." : "Equipment not bought: " + no + " " + say;
            if (no.isEmpty() && d.getBoolean("gens")) {
                // the two extra turbines go into the standing power yard of the same land
                ConstructData.Site yard = powerYard(p, c);
                if (yard == null) say = "Turbines not bought: the power yard is not standing. " + say;
                else {
                    String gn = Turnkey.installer.buy(p, yard.id, false, generators(false, true));
                    if (!gn.isEmpty()) say = "Turbines not bought: " + gn + " " + say;
                }
            }
        }
        return say;
    }
}
