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

    @Override public boolean runs(ServerPlayer p, String account) { return !sites(p, account).isEmpty() || !land(p, account).isEmpty(); }

    // 040 parity2: below - each data center by its land: what it does, pause, and what it lacks with the button that buys it
    private static boolean desk() { return net.indcomplex.core.Lanes.on("parity2"); }

    /** This account's properties with racks, consoles or coolers on them, and where those stand. */
    private static java.util.Map<net.indcomplex.property.Claim, List<Long>> land(ServerPlayer p, String account) {
        java.util.Map<net.indcomplex.property.Claim, List<Long>> out = new java.util.LinkedHashMap<>();
        if (!desk()) return out;
        var pd = net.indcomplex.property.PropertyData.get(p.server.overworld());
        UUID key = key(account);
        for (long at : DcData.get(p.server).nodes.keySet()) {
            var c = pd.claimAt(BlockPos.getX(at), BlockPos.getZ(at));
            if (c != null && c.owner != null && Hosting.key(c).equals(key)) out.computeIfAbsent(c, k -> new ArrayList<>()).add(at);
        }
        return out;
    }

    private static CompoundTag at(long pos) {
        CompoundTag t = new CompoundTag();
        t.putInt("x", BlockPos.getX(pos)); t.putInt("y", BlockPos.getY(pos)); t.putInt("z", BlockPos.getZ(pos));   // also says whose page it belongs on
        t.putLong("pos", pos);
        return t;
    }

    private static Action app(long pos, String app, String label) {
        CompoundTag t = at(pos);
        t.putString("app", app);
        return new Action("client:app", label, t, false);
    }

    /** A shop's price when one sells it. Shops have no server parts, so else the Server parts house: a third above list and a quarter above any buyer, and above every open contract for it, so taking them out to sell loses money. */
    static net.indcomplex.managerbuy.Supplies.Quote quote(ServerPlayer p, net.indcomplex.property.Claim c, String id, int n) {
        var q = net.indcomplex.managerbuy.Supplies.quote(p, c.owner, DataCenter.ITEMS.get(id).get(), n);
        if (q != null || n <= 0) return q;
        String full = "indcomplex:" + id;
        double each = Math.max(Prices.base(full) * 1.35, Prices.topAny(full, net.indcomplex.economy.Bank.day(p.server)) * 1.25);
        // never under what an open contract pays for one: else buying here and handing it in is money for nothing
        for (var k : net.indcomplex.economy.ContractBoard.get(p.server).contracts)
            if (k.item.equals(full) && k.qty > 0 && (k.state == net.indcomplex.economy.ContractBoard.S_BIDDING || k.state == net.indcomplex.economy.ContractBoard.S_AWARDED))
                each = Math.max(each, Math.max(k.budget, k.winBid) * 1.05 / k.qty);
        return each <= 0 ? null : new net.indcomplex.managerbuy.Supplies.Quote((long) Math.ceil(each * n), "the Server parts house");
    }

    /** Buys n of the item and fits it; no shop has it = a grey button that says so. */
    private static Action buy(ServerPlayer p, net.indcomplex.property.Claim c, long pos, String id, int n, String verb) {
        net.minecraft.world.item.Item item = DataCenter.ITEMS.get(id).get();
        var q = quote(p, c, id, n);
        String what = n + " " + new ItemStack(item).getHoverName().getString();
        CompoundTag t = at(pos);
        if (q == null) { t.putString("why", net.indcomplex.managerbuy.Supplies.why(p.server, item)); return new Action("client:why", verb + " " + what, t, false); }
        t.putString("item", id); t.putInt("n", n); t.putLong("shown", q.price());
        t.putString("ask", verb + " " + what + " for " + Money.fmt(q.price()) + "? It is put in place at once.");
        return new Action("fit", verb + " " + what + ": " + Money.fmt(q.price()), t, true);
    }

    private static Action pause(long pos, int to, String label, String ask) {
        CompoundTag t = at(pos);
        t.putInt("to", to);
        if (!ask.isEmpty()) t.putString("ask", ask);
        return new Action("pause", label, t, !ask.isEmpty());
    }

    private void centers(ServerPlayer p, String account, List<Row> out) {
        DcData d = DcData.get(p.server);
        int deals = deals(p, account).size();
        String risk = "This also stops " + (deals == 1 ? "your hosting deal" : "your " + deals + " hosting deals") + ". A deal that misses its days is lost. Pause everything?";
        land(p, account).forEach((c, at) -> {
            Long console = at.stream().filter(x -> d.nodes.get(x).kind() == DcBlock.Kind.CONSOLE && d.nodes.get(x).uplink()).findFirst().orElse(null);
            if (console == null) return;
            Hosting.Site s = sites(p, account).stream().filter(x -> x.key == console).findFirst().orElse(null);
            int mode = d.paused.getOrDefault(console, 0), n = at.stream().mapToInt(x -> d.nodes.get(x).racked()).sum();
            String where = " at " + BlockPos.getX(console) + ", " + BlockPos.getZ(console);
            List<Action> a = new ArrayList<>();
            if (mode == 1 && deals > 0) a.add(pause(console, 2, "Let the deals go on", ""));
            if (mode != 0) a.add(pause(console, 0, "Start again", ""));
            else if (deals > 0) { a.add(pause(console, 2, "Pause, deals go on", "")); a.add(pause(console, 1, "Pause everything", risk)); }
            else a.add(pause(console, 1, "Pause this data center", ""));
            String words = mode == 1 ? "The servers are off: no pay and no power bill." : mode == 2 ? "The servers run for your hosting deals only." : s == null ? "Starting up."
                    : s.away ? "Its generator is too far to see: no pay until somebody is near." : "Earns about " + Money.fmt(Math.round(s.net())) + " an hour, power bill " + Money.fmt(Math.round(s.bill)) + " taken off.";
            out.add(row("dc" + console, (mode == 1 ? "Paused" : mode == 2 ? "Paused, deals go on" : "Running") + ": data center" + where + ", " + n + " servers", words,
                    mode == 1 && deals > 0 ? "The pause also stops your hosting deals." : "", a).asGoing(mode != 1 && s != null && s.net() > 0));
        });
    }

    @Override protected void needs(ServerPlayer p, String account, List<Row> out) {
        DcData d = DcData.get(p.server);
        land(p, account).forEach((c, at) -> {
            List<Long> racks = at.stream().filter(x -> d.nodes.get(x).kind() == DcBlock.Kind.RACK).toList(), consoles = at.stream().filter(x -> d.nodes.get(x).kind() == DcBlock.Kind.CONSOLE).toList();
            long any = at.get(0);
            if (consoles.isEmpty()) out.add(row("dcconsole" + any, "The data center has no console", "Buy a Data Center Console and put it by the racks.", "The data center has no console.", List.of(app(any, "machines", "Open Machines"))));
            else if (consoles.stream().noneMatch(x -> d.nodes.get(x).uplink())) {
                long x = consoles.get(0);
                int have = p.server.overworld().isLoaded(BlockPos.of(x)) && p.server.overworld().getBlockEntity(BlockPos.of(x)) instanceof DcBE be ? be.count("fiber_cable") : 0;
                out.add(row("dcfiber" + x, "The console needs its fiber cable", have + " of " + DcBE.CABLES_NEEDED + " in place. Without it nothing is hosted.", "The console has no fiber cable.",
                        List.of(buy(p, c, x, "fiber_cable", DcBE.CABLES_NEEDED - have, "Fit"))));
            }
            if (racks.isEmpty()) { out.add(row("dcrack" + any, "The data center has no rack", "Buy a Server Rack and put it on this land.", "The data center has no rack.", List.of(app(any, "machines", "Open Machines")))); return; }
            for (long x : racks) if (d.nodes.get(x).racked() > 0 && !d.nodes.get(x).sw()) {
                out.add(row("dcswitch" + x, "A rack has no network switch", "Its servers do nothing without one.", "A rack has no network switch.", List.of(buy(p, c, x, "network_switch", 1, "Fit"))));
                break;
            }
            int broken = 0;
            for (long x : racks) broken += d.nodes.get(x).down();
            if (broken > 0) {
                long x = racks.stream().filter(k -> d.nodes.get(k).down() > 0).findFirst().orElseThrow();
                int n = d.nodes.get(x).down();
                long price = Prices.base("indcomplex:power_supply") * n;
                CompoundTag t = at(x);
                t.putInt("n", n); t.putLong("shown", price);
                t.putString("ask", "Mend " + n + " broken servers in this rack for " + Money.fmt(price) + "?");
                out.add(row("dcbroken" + x, broken + (broken == 1 ? " server is broken" : " servers are broken"), "A hired technician mends them by himself.", "Servers are broken.", List.of(new Action("repair", "Mend " + n + ": " + Money.fmt(price), t, true))));
            }
            for (Hosting.Site s : sites(p, account)) if (consoles.contains(s.key) && s.paused != 1) {
                if (s.hot) out.add(row("dchot" + s.key, "It is too warm for all servers", "Put another Room Cooler on this land: the servers that are too warm are off.", "Too warm: some servers are off.", List.of(app(s.key, "machines", "Open Machines"))));
                if (!s.power && !s.away && s.load > 0) out.add(row("dcdark" + s.key, "The data center has no power", s.nearGen ? "Your generators give " + s.rating + " kW, it needs " + String.format(java.util.Locale.ROOT, "%.1f", s.load) + "." : "Order town power for this land, or run a generator.",
                        "The data center has no power.", List.of(app(s.key, "power", "Town power"))));
            }
            int used = Hosting.racked(p.server.overworld(), BlockPos.of(any), false), free = racks.size() * DcBE.SERVERS - racks.stream().mapToInt(x -> d.nodes.get(x).racked()).sum();
            free = Math.min(free, Hosting.MAX_SERVERS - used);
            if (free > 0) {
                long x = racks.stream().filter(k -> d.nodes.get(k).racked() < DcBE.SERVERS).findFirst().orElse(racks.get(0));
                List<Action> a = new ArrayList<>(List.of(buy(p, c, x, "compute_server", 1, "Add"), buy(p, c, x, "storage_server", 1, "Add")));
                if (DataCenter.CHIPS && Hosting.racked(p.server.overworld(), BlockPos.of(any), true) < Hosting.MAX_AI) a.add(buy(p, c, x, "ai_server", 1, "Add"));
                boolean none = racks.stream().allMatch(k -> d.nodes.get(k).racked() == 0);
                out.add(row("dcfree" + x, none ? "The racks hold no servers" : "Room for " + free + " more servers", "Compute earns " + Money.fmt(Hosting.COMPUTE_PAY) + ", storage " + Money.fmt(Hosting.STORAGE_PAY)
                        + (DataCenter.CHIPS ? ", AI " + Money.fmt(Hosting.AI_PAY) : "") + " an hour each. More servers need more cooling and power.", none ? "The racks hold no servers." : "", a));
            }
        });
    }

    /** The buttons of the rows above. Rights: owner or partner, checked by StaffLine; the land must be this account's. */
    private static Outcome desk(ServerPlayer p, String account, String action, CompoundTag args) {
        long pos = args.getLong("pos");
        DcData d = DcData.get(p.server);
        var c = land(p, account).entrySet().stream().filter(e -> e.getValue().contains(pos)).map(java.util.Map.Entry::getKey).findFirst().orElse(null);
        if (c == null) return Outcome.no("That is not here any more.");
        if (action.equals("pause")) {
            int to = args.getInt("to"), was = d.paused.getOrDefault(pos, 0);
            if (to < 0 || to > 2 || d.nodes.get(pos).kind() != DcBlock.Kind.CONSOLE) return Outcome.no("That button does nothing here.");
            if (to == 1 && was != 1 && !args.contains("ask") && !deals(p, account).isEmpty()) return Outcome.no("You have a hosting deal. Look at the page again and choose.");
            if (to == 0) d.paused.remove(pos); else d.paused.put(pos, to);
            d.setDirty();
            seen = null;
            return Outcome.yes(to == 0 ? "Running again." : to == 1 ? "Paused. The servers are off." : "Paused. The servers run for your deals only.");
        }
        ServerLevel lv = p.server.overworld();
        lv.getChunk(BlockPos.of(pos));
        if (!(lv.getBlockEntity(BlockPos.of(pos)) instanceof DcBE be)) return Outcome.no("That is not here any more.");
        if (action.equals("repair")) {
            int n = Math.min(args.getInt("n"), be.broken());
            long price = Prices.base("indcomplex:power_supply") * n;
            if (n <= 0) return Outcome.no("Nothing is broken in that rack.");
            if (price > args.getLong("shown")) return Outcome.no("The price changed. Look at the page again.");
            if (!Crew.debit(p.server, account, price, "Parts for " + n + " servers")) return Outcome.no("You need " + Money.fmt(price) + ".");
            be.repair(n);
            seen = null;
            return Outcome.yes(n == 1 ? "1 server mended." : n + " servers mended.");
        }
        String id = args.getString("item");
        if (!List.of("fiber_cable", "network_switch", "compute_server", "storage_server", "ai_server").contains(id) || id.equals("ai_server") && !DataCenter.CHIPS) return Outcome.no("That does not go in there.");
        int n = Math.min(args.getInt("n"), be.room(id));
        if (n <= 0) return Outcome.no("There is no room for it.");
        var q = quote(p, c, id, n);
        if (q == null) return Outcome.no(net.indcomplex.managerbuy.Supplies.why(p.server, DataCenter.ITEMS.get(id).get()));
        if (q.price() > args.getLong("shown")) return Outcome.no("The price changed to " + Money.fmt(q.price()) + ". Look at the page again.");
        if (!Crew.debit(p.server, account, q.price(), n + "x " + Prices.nice("indcomplex:" + id) + " for the data center")) return Outcome.no("You need " + Money.fmt(q.price()) + ".");
        be.fit(id, n);
        seen = null;
        return Outcome.yes("Bought from " + q.shop() + " and put in place.");
    }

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
        if (desk()) centers(p, account, out);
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
        if (desk() && List.of("pause", "fit", "repair").contains(action)) return desk(p, account, action, args);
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
        if (DcData.get(boss.server).paused.size() > 0 && sites(boss, account).stream().anyMatch(s -> s.paused != 0)) return false;   // 040 parity2: paused: nothing new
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
