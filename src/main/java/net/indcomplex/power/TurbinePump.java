/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.power;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.business.Business;
import net.indcomplex.economy.Money;
import net.indcomplex.manage.Crew;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.turnkey.power.SiteData;
import net.indcomplex.turnkey.power.SitePower;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class TurbinePump {
    private TurbinePump() {}

    public static final long PRICE = 3_500;
    private static final String KEY = "indc_water_pump";

    public static boolean on() { return Lanes.on("waterpump"); }

    // ------------------------------------------------------------------ rights and money
    private static Claim land(ServerLevel l, BlockPos pos) {
        return l.dimension() == Level.OVERWORLD ? PropertyData.get(l).claimAt(pos.getX(), pos.getZ()) : null;
    }

    static String denied(ServerPlayer p, ServerLevel l, BlockPos pos) {
        if (!on()) return "Water pumps are switched off on this server.";
        Claim c = land(l, pos);
        return (c == null ? Hooks.canBuild.can(p, pos) : c.owner != null && c.isMember(p.getUUID())) ? "" : "Only the owner of this land or a partner can install a pump.";
    }

    static String payer(ServerPlayer p, ServerLevel l, BlockPos pos) {
        Claim c = land(l, pos);
        return c != null && c.company() && Business.isMember(c.biz, p.getUUID()) ? "b:" + c.biz : "p:" + p.getUUID();
    }
    private static String payerName(String account) { return account.startsWith("b:") ? Business.nameOf(account.substring(2)) : "you"; }

    private static String poor(ServerPlayer p, String account, long price) {
        long has = Crew.balance(p.server, account);
        return has >= price ? "" : "It costs " + Money.fmt(price) + ", and " + payerName(account) + (account.startsWith("b:") ? " has " : " have ") + Money.fmt(has) + ".";
    }

    // ------------------------------------------------------------------ which turbines
    /** The steam turbines without a pump on this land and the same owner's land that touches it, each once. Loads their chunks: not for every tick. */
    static List<GeneratorBE> without(ServerPlayer p, ServerLevel l, GeneratorBE be) {
        Set<BlockPos> at = new LinkedHashSet<>();
        at.add(be.getBlockPos());
        Claim c = land(l, be.getBlockPos());
        if (c != null && c.owner != null) {
            List<Claim> site = SitePower.site(l, c).stream().filter(m -> m.isMember(p.getUUID())).toList();
            Set<BlockPos> known = new LinkedHashSet<>(PowerBiz.get(p.server).turbines());
            for (var g : PowerGrid.gensOf(l)) if (g.tier() == Gen.STEAM.ordinal()) known.add(g.pos());
            SiteData.get(l).gens.forEach((k, g) -> { if (g.tier == Gen.STEAM.ordinal()) known.add(BlockPos.of(k)); });
            for (BlockPos k : known) for (Claim m : site) if (m.contains(k.getX(), k.getZ())) { at.add(k); break; }
        }
        List<GeneratorBE> out = new ArrayList<>();
        for (BlockPos k : at) {
            l.getChunk(k);
            if (l.getBlockEntity(k) instanceof GeneratorBE g && g.gen == Gen.STEAM && !g.pump) out.add(g);
        }
        return out;
    }

    private record Seen(long pos, int n) {}
    /** What each player's open turbine screen shows: counted when it opens and after a purchase, not at each refresh. */
    private static final Map<UUID, Seen> SEEN = new HashMap<>();
    static void forget(ServerPlayer p) { SEEN.remove(p.getUUID()); }
    static void reset() { SEEN.clear(); }

    // ------------------------------------------------------------------ the screen
    static void tag(ServerPlayer p, GeneratorBE be, CompoundTag t) {
        if (be.gen != Gen.STEAM) return;
        t.putBoolean("pump", be.pump);
        if (be.pump) t.putString("fuelText", "Coal, wood, gasoline barrels or a jerrycan");
        if (!on()) return;
        ServerLevel l = (ServerLevel) be.getLevel();
        BlockPos pos = be.getBlockPos();
        String no = denied(p, l, pos), account = payer(p, l, pos);
        int n = 0;
        if (no.isEmpty()) {
            Seen s = SEEN.get(p.getUUID());
            if (s == null || s.pos() != pos.asLong()) SEEN.put(p.getUUID(), s = new Seen(pos.asLong(), without(p, l, be).size()));
            n = s.n();
        }
        t.putBoolean("pumpSale", true);
        t.putLong("pumpPrice", PRICE);
        t.putInt("pumpN", n);
        t.putLong("pumpAll", n * PRICE);
        t.putString("pumpWhy", no.isEmpty() ? poor(p, account, PRICE) : no);
        t.putString("pumpAllWhy", no.isEmpty() ? poor(p, account, n * PRICE) : no);
        t.putString("pumpPayer", account.startsWith("b:") ? "Paid by " + payerName(account) + "." : "Paid with your own money.");
    }

    // ------------------------------------------------------------------ buying
    /** One turbine, or every one without a pump on this land. "" = installed and paid once, else why not (then nothing changed). */
    public static String install(ServerPlayer p, ServerLevel l, BlockPos pos, boolean all, long shown) {
        if (!(l.getBlockEntity(pos) instanceof GeneratorBE be) || be.gen != Gen.STEAM) return "That turbine is gone.";
        String no = denied(p, l, pos);
        if (!no.isEmpty()) return no;
        if (!all && be.pump) return "This turbine has a pump already.";
        List<GeneratorBE> to = all ? without(p, l, be) : List.of(be);
        if (to.isEmpty()) return "Every turbine here has a pump already.";
        long price = to.size() * PRICE;
        if (price != shown) return "It costs " + Money.fmt(price) + " now. Press again.";
        String account = payer(p, l, pos);
        no = poor(p, account, price);
        if (!no.isEmpty()) return no;
        if (!Crew.debit(p.server, account, price, to.size() == 1 ? "Water pump for a steam turbine" : to.size() + " water pumps for steam turbines")) return "The money could not be taken.";
        for (GeneratorBE g : to) fit(l, g);
        return "";
    }

    private static void fit(ServerLevel l, GeneratorBE g) {
        SitePower.before(l, g);   // the time nobody saw it is burnt by the old rule first
        g.pump = true;
        g.water = g.gen.cap;
        SitePower.after(l, g);
        g.sync();
    }

    // ------------------------------------------------------------------ in the item
    public static boolean in(ItemStack s) { CustomData d = s.get(DataComponents.CUSTOM_DATA); return d != null && d.contains(KEY); }
    static void put(ItemStack s) { CustomData.update(DataComponents.CUSTOM_DATA, s, t -> t.putBoolean(KEY, true)); }
}
