/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.area;

import net.indcomplex.business.Business;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.landsale.LandData;
import net.indcomplex.landsale.LandNumbers;
import net.indcomplex.landsale.LandSize;
import net.indcomplex.landsale.Parcel;
import net.indcomplex.property.Claim;
import net.indcomplex.property.LandDeedItem;
import net.indcomplex.property.LotPrice;
import net.indcomplex.property.PropertyData;
import net.indcomplex.world.NoStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

public final class Parks {
    private Parks() {}

    /** Streets, fence, lamps and power already laid to the plot. */
    public static final long GROUND_WORKS = 155_000L;

    public static String money(long v) { return String.format("$%,d", v); }

    /** The deed claim standing for this plot, or null while it is free. */
    public static Claim owned(MinecraftServer sv, String plotId) {
        for (Claim c : PropertyData.get(sv.overworld()).deeds) if (c.key.equals(plotId)) return c;
        return null;
    }

    public static long price(ServerPlayer p, AreaData.Zone a, AreaData.Plot plot) {
        ServerLevel ow = p.server.overworld();
        int[] r = plot.r();
        int standing = a.nation().isEmpty() ? 0 : Hooks.standing.get(p, a.nation());
        BlockPos town = Hooks.townCenter.get(ow);
        long perChunk = LandDeedItem.landPrice(Math.hypot((r[0] + r[2]) / 2 - town.getX(), (r[1] + r[3]) / 2 - town.getZ()));
        int chunks = (LandSize.M.side / 16) * (LandSize.M.side / 16);
        return LandNumbers.price(chunks, perChunk, LandSize.M.factor, LotPrice.nation(a.nation()), false, standing) + GROUND_WORKS;
    }

    /** What the Industrial parks screen shows. */
    public static CompoundTag state(ServerPlayer p) {
        CompoundTag t = new CompoundTag();
        ListTag parks = new ListTag();
        for (AreaData.Zone a : AreaData.all()) {
            if (a.id().startsWith("big_")) continue;
            if (a.plots().isEmpty()) continue;
            CompoundTag park = new CompoundTag();
            park.putString("area", a.id());
            park.putString("name", a.title() + " Industrial Park");
            ListTag plots = new ListTag();
            for (AreaData.Plot plot : a.plots()) {
                CompoundTag e = new CompoundTag();
                Claim c = owned(p.server, plot.id());
                e.putString("id", plot.id());
                e.putInt("x", (plot.r()[0] + plot.r()[2]) / 2);
                e.putInt("z", (plot.r()[1] + plot.r()[3]) / 2);
                e.putLong("price", price(p, a, plot));
                e.putString("owner", c == null ? "" : c.ownerLabel());
                e.putBoolean("mine", c != null && c.isMember(p.getUUID()));
                plots.add(e);
            }
            park.put("plots", plots);
            parks.add(park);
        }
        t.put("parks", parks);
        t.putString("paying", Business.payerName(p));
        return t;
    }

    /** Buys one plot (plotId) or every free plot of a park (areaId) for one charge. shown = the sum on the player's screen. Returns the line to say. */
    public static String buy(ServerPlayer p, String areaId, String plotId, long shown) {
        if (!Lanes.on("parks")) return "Industrial park plots are not for sale right now.";
        for (AreaData.Zone a : AreaData.all()) {
            if (a.id().startsWith("big_")) continue;
            if (!a.id().equals(areaId)) continue;
            List<AreaData.Plot> take = new ArrayList<>();
            long sum = 0;
            for (AreaData.Plot plot : a.plots()) {
                if (!plotId.isEmpty() && !plot.id().equals(plotId)) continue;
                if (owned(p.server, plot.id()) != null) continue;
                take.add(plot);
                sum += price(p, a, plot);
            }
            if (take.isEmpty()) return plotId.isEmpty() ? "Every plot of this park is sold." : "This plot is already sold.";
            if (!a.nation().isEmpty() && Hooks.standing.get(p, a.nation()) < 0)
                return net.indcomplex.factions.Nation.shortName(a.nation()) + " will not sell to you: your standing needs 0 or better.";
            if (shown != sum) return "The price is now " + money(sum) + ". Press Buy again.";
            if (!Hooks.charge.charge(p, sum, "Industrial park plot")) return "This costs " + money(sum) + " and it could not be paid.";
            String biz = Business.takePaid(p);
            ServerLevel ow = p.server.overworld();
            PropertyData d = PropertyData.get(ow);
            for (AreaData.Plot plot : take) {
                int[] r = plot.r();
                Claim c = new Claim(Claim.Kind.DEED, d.nextDeed++);
                c.key = plot.id();
                c.x0 = r[0]; c.z0 = r[1]; c.x1 = r[2] - 1; c.z1 = r[3] - 1;
                c.owner = p.getUUID(); c.ownerName = p.getGameProfile().getName(); c.paid = price(p, a, plot); c.business = ""; c.biz = biz;
                d.deeds.add(c);
                LandData.get(p.server).put(new Parcel(c.id, a.nation(), LandSize.M, false, ow.getGameTime()));
            }
            d.setDirty();
            NoStructures.changed();
            return "You bought " + (take.size() == 1 ? "a plot" : take.size() + " plots") + " in the " + a.title() + " Industrial Park for " + money(sum)
                    + ". To build there, open Sites on your tablet.";
        }
        return "There is no such park.";
    }
}
