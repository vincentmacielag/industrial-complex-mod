/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.datacenter;

import net.indcomplex.business.BizData;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.hq.Action;
import net.indcomplex.hq.Outcome;
import net.indcomplex.hq.Row;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.manage.Crew;
import net.indcomplex.manage.ManageData;
import net.indcomplex.manage.StaffLine;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class DcStaff extends StaffLine {
    public DcStaff() { super("data", "Data center"); }

    @Override public boolean on() { return super.on() && net.indcomplex.core.Lanes.on("data"); }
    @Override protected List<StaffRole> roles() { return List.of(StaffRole.TECHNICIAN); }

    /** The key the data center books this account under (Hosting.key). */
    private static UUID key(String account) {
        String biz = Crew.bizId(account);
        return biz.isEmpty() ? Crew.person(account) : UUID.nameUUIDFromBytes(("indc-company:" + biz).getBytes(StandardCharsets.UTF_8));
    }

    /** All sites, built at most every 5 seconds (or when a block of a data center is added or gone). */
    private static java.util.Map<UUID, List<Hosting.Site>> seen;
    private static int seenTick, seenNodes;
    private static net.minecraft.server.MinecraftServer seenIn;

    private static List<Hosting.Site> sites(ServerPlayer p, String account) {
        int tick = p.server.getTickCount(), nodes = DcData.get(p.server).nodes.size();
        if (seen == null || seenIn != p.server || seenNodes != nodes || tick - seenTick >= 100 || tick < seenTick) {
            seen = Hosting.sites(p.server); seenTick = tick; seenNodes = nodes; seenIn = p.server;
        }
        return seen.getOrDefault(key(account), List.of());
    }

    @Override public boolean runs(ServerPlayer p, String account) { return !sites(p, account).isEmpty(); }

    private static List<Deals.Deal> deals(ServerPlayer p, String account) { return DcData.get(p.server).deals.getOrDefault(key(account), List.of()); }

    /** Null if the racks carry this offer on top of the deals already running. */
    private static String cannot(ServerPlayer p, String account, Deals.Offer o) {
        List<Deals.Deal> mine = deals(p, account);
        if (mine.stream().anyMatch(d -> d.offer == o)) return "You already have it";
        if (mine.size() >= Deals.MAX_DEALS) return "You have " + Deals.MAX_DEALS + " deals, the most";
        int c = 0, s = 0, a = 0;
        boolean ups = false;
        for (Hosting.Site x : sites(p, account)) { c += x.compute; s += x.storage; a += x.ai; ups |= x.upsKw > 0; }
        for (Deals.Deal d : mine) { c -= d.offer.compute(); s -= d.offer.storage(); a -= d.offer.ai(); }
        if (c < o.compute() || s < o.storage() || a < o.ai()) return "Needs " + o.compute() + " compute, " + o.storage() + " storage, " + o.ai() + " AI servers free";
        return o.ups() && !ups ? "Needs a UPS" : null;
    }

    private static boolean offered(Deals.Offer o) { return o.ai() == 0 || DataCenter.CHIPS; }

    private static void take(ServerPlayer p, String account, Deals.Offer o) {
        DcData d = DcData.get(p.server);
        d.deals.computeIfAbsent(key(account), k -> new ArrayList<>()).add(new Deals.Deal(o));
        d.setDirty();
    }

    @Override protected void jobs(ServerPlayer p, String account, List<Row> out) {
        for (Deals.Offer o : Deals.OFFERS) {
            if (!offered(o)) continue;
            boolean has = deals(p, account).stream().anyMatch(d -> d.offer == o);
            String why = cannot(p, account, o);
            List<Action> a = new ArrayList<>();
            if (has) a.add(new Action("cancel", "Cancel", tag(o.id()), true));
            else if (why == null) a.add(new Action("accept", "Accept", tag(o.id()), false));
            out.add(row(o.id(), "Hosting deal: " + o.id(), Money.fmt(Math.round(o.perHour())) + " bonus an hour for " + o.days() + " days" + (has ? ", running" : why == null ? "" : ". " + why), "", a).asGoing(has));
        }
    }

    private static CompoundTag tag(String id) { CompoundTag t = new CompoundTag(); t.putString("deal", id); return t; }

    @Override protected Outcome press(ServerPlayer p, String account, String action, CompoundTag args) {
        for (Deals.Offer o : Deals.OFFERS) {
            if (!o.id().equals(args.getString("deal")) || !offered(o)) continue;
            if (action.equals("accept")) {
                String why = cannot(p, account, o);
                if (why != null) return Outcome.no(why + ".");
                take(p, account, o);
                return Outcome.yes("Deal taken.");
            }
            if (action.equals("cancel")) {
                DcData d = DcData.get(p.server);
                List<Deals.Deal> mine = d.deals.get(key(account));
                if (mine == null || !mine.removeIf(x -> x.offer == o)) return Outcome.no("You do not have that deal.");
                d.setDirty();
                return Outcome.yes("Deal dropped.");
            }
        }
        return super.press(p, account, action, args);
    }

    @Override public boolean work(ServerPlayer boss, String account) {
        if (!on()) return false;
        if (Roster.api.count(boss.server, account, StaffRole.TECHNICIAN) > 0 && mend(boss, account)) return true;
        if (net.indcomplex.manage.Away.acting || Roster.api.count(boss.server, account, StaffRole.MANAGER) == 0) return false;
        for (Deals.Offer o : Deals.OFFERS) {
            if (!offered(o) || cannot(boss, account, o) != null) continue;
            take(boss, account, o);
            ManageData.get(boss.server).log(account, "Manager took the " + o.id() + " hosting deal");
            return true;
        }
        return false;
    }

    /** One broken or worn server of a loaded rack; the part is bought at list price inside the staff's limit. */
    private boolean mend(ServerPlayer boss, String account) {
        ServerLevel lv = boss.server.overworld();
        for (Hosting.Site s : sites(boss, account)) for (long at : s.racks) {
            BlockPos pos = BlockPos.of(at);
            if (!lv.isLoaded(pos) || !(lv.getBlockEntity(pos) instanceof DcBE be)) continue;
            for (int i = 0; i < be.getContainerSize(); i++) {
                ItemStack st = be.getItem(i);
                if (!DcBE.server(st) || !Wear.broken(st) && Wear.condition(st) >= Wear.FAILS_BELOW + 10) continue;
                String part = Wear.broken(st) ? "indcomplex:power_supply" : "indcomplex:server_service_kit";
                long price = Prices.base(part);
                if (price <= 0 || !Roster.api.spend(boss.server, account, price, Prices.nice(part) + " for a server")) return false;
                if (Wear.broken(st)) Wear.set(st, Math.max(Wear.condition(st), Wear.FAILS_BELOW), false);
                else Wear.set(st, Wear.condition(st) + Wear.KIT, false);
                be.mended();
                return true;
            }
        }
        return false;
    }
}
