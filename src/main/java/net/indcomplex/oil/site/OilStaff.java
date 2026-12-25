/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil.site;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizOps;
import net.indcomplex.business.Business;
import net.indcomplex.core.Lanes;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.indcomplex.oil.FuelPrice;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

public final class OilStaff {
    private OilStaff() {}

    /** one wage period: a twentieth of a game day */
    public static final int PERIOD = 1200;
    /** most barrels the driver (or one "sell" click) moves at once */
    public static final int LOAD = 200;
    public static final int PIPE_PRICE = 10, PIPE_AFTER = 8;
    /** how far from the pad a player may be to take barrels */
    private static final int AT_SITE = 24;
    private static final Product[] BEST_FIRST = {Product.JET, Product.DIESEL, Product.GASOLINE, Product.REFINED, Product.CRUDE};

    // ------------------------------------------------------------------ who may

    /** Owner side: may look and take barrels. */
    public static boolean member(ServerPlayer p, RefinerySite s) {
        return s.biz.isEmpty() ? Business.canUse(p.getUUID(), s.owner) : Business.isMember(s.biz, p.getUUID());
    }

    /** May hire, fire, order and sell: the owner, or a partner of the owning company (it is the company's money). */
    public static boolean manages(ServerPlayer p, RefinerySite s) {
        if (s.biz.isEmpty()) return Business.canUse(p.getUUID(), s.owner);
        BizData.Biz b = BizData.get(p.server).biz.get(s.biz);
        return b != null && b.role(p.getUUID()) >= BizData.PARTNER;
    }

    // ------------------------------------------------------------------ money of the site

    private static BizData.Biz company(MinecraftServer server, RefinerySite s) {
        return s.biz.isEmpty() ? null : BizData.get(server).biz.get(s.biz);
    }

    static java.util.UUID actor(MinecraftServer server, RefinerySite s) {
        BizData.Biz b = company(server, s);
        if (b == null || b.role(s.owner) >= BizData.OWNER) return s.owner;
        for (java.util.UUID u : b.members.keySet()) if (b.role(u) >= BizData.OWNER) return u;
        return s.owner;
    }

    private static boolean charge(MinecraftServer server, RefinerySite s, long amount, String why) {
        if (!s.biz.isEmpty()) {
            BizData.Biz b = company(server, s);
            return b != null && BizOps.spend(BizData.get(server), b, actor(server, s), amount, why, Bank.day(server), new String[1]);
        }
        EconData d = EconData.get(server);
        if (d.balance(s.owner) < amount) return false;
        d.add(s.owner, -amount, why, Bank.day(server));
        return true;
    }

    static void pay(MinecraftServer server, RefinerySite s, long amount, String why) {
        if (!why.startsWith("Refinery ") || why.startsWith("Refinery sale")) net.indcomplex.hq.my.PlaceBook.take(server, "oil:" + s.plot, amount);
        BizData.Biz b = company(server, s);
        if (b != null) BizOps.income(BizData.get(server), b, actor(server, s), amount, why, Bank.day(server));
        else Bank.pay(server, s.owner, amount, why);   // also when the company has closed
    }

    // ------------------------------------------------------------------ while the owner side is away: no history lines, one summary later

    /** Runs a company booking without its history line (the books still count it). The history is put back as it was. */
    private static void unlogged(BizData.Biz b, Runnable r) {
        List<String> before = new ArrayList<>(b.log);
        r.run();
        b.log.clear();
        b.log.addAll(before);
    }

    /** The same for whatever r books on the site's account, a company's or the owner's own. */
    static void unlogged(MinecraftServer server, RefinerySite s, Runnable r) {
        BizData.Biz b = company(server, s);
        if (b != null) { unlogged(b, r); return; }
        EconData d = EconData.get(server);
        List<String> l = d.hist.get(s.owner), before = l == null ? null : new ArrayList<>(l);
        r.run();
        if (before == null) d.hist.remove(s.owner);
        else d.hist.put(s.owner, before);
    }

    private static boolean chargeAway(MinecraftServer server, RefinerySite s, long amount) {
        String account = OilSiteModule.account(s);
        // a stand-in: every wage comes out of earnings, and nobody waits for it
        if (net.indcomplex.manage.TempManager.active(server, account)) {
            net.indcomplex.manage.TempManager.owe(server, account, amount);
            s.awayWages += net.indcomplex.manage.TempManager.payOwed(server, account);
            return true;
        }
        BizData.Biz b = company(server, s);
        if (b != null) {
            boolean[] ok = new boolean[1];
            unlogged(b, () -> ok[0] = charge(server, s, amount, "Refinery wage"));
            if (ok[0]) { s.awayWages += amount; net.indcomplex.manage.AwayCap.count(server, account, -amount); }
            return ok[0];
        }
        if (!s.biz.isEmpty()) return false;
        EconData d = EconData.get(server);
        if (d.balance(s.owner) < amount) return false;
        d.bal.merge(s.owner, -amount, Long::sum);
        d.setDirty();
        s.awayWages += amount;
        net.indcomplex.manage.AwayCap.count(server, account, -amount);
        return true;
    }

    private static void payAway(MinecraftServer server, RefinerySite s, long amount) {
        BizData.Biz b = company(server, s);
        if (b != null) unlogged(b, () -> pay(server, s, amount, "Refinery sale"));
        else {
            EconData d = EconData.get(server);
            d.bal.merge(s.owner, amount, Long::sum);
            d.setDirty();
        }
        String account = OilSiteModule.account(s);
        net.indcomplex.manage.AwayCap.count(server, account, amount);
        s.awayWages += net.indcomplex.manage.TempManager.payOwed(server, account);
    }

    /** The stand-in leaves: what the earnings cover of the wages still owed is paid. */
    static void standInGone(MinecraftServer server, String account) {
        for (RefinerySite s : OilSites.get(server).sites.values())
            if (account.equals(OilSiteModule.account(s))) { s.awayWages += net.indcomplex.manage.TempManager.payOwed(server, account); return; }
    }

    /** The dearest barrel today: with less room than that under the offline limit a site stops. */
    static long dearest(MinecraftServer server) { return unitPrice(Product.JET, event(server)); }

    /** The one line about the time away, or null when nothing happened. */
    static String awayLine(MinecraftServer server, RefinerySite s) {
        if (s.awaySold == 0 && s.awayPiped == 0 && s.awayWages == 0 && s.awayShipped == 0 && !s.awayShort) return null;
        String line = "While you were away: " + tally(s) + ".";
        StaffData.Crew c = StaffData.get(server).crew(s.plot);
        List<String> short_ = new ArrayList<>();
        for (Role r : Role.values()) if (c.has(r) && c.waits(r)) short_.add(r.title);
        if (!short_.isEmpty()) line += " Waiting for pay: " + String.join(", ", short_) + ".";
        return line;
    }

    private static String tally(RefinerySite s) {
        List<String> l = new ArrayList<>();
        if (s.awaySold != 0 || s.awayShipped == 0) l.add(String.format(java.util.Locale.US, "sold %,d barrels for %s", s.awaySold, OilLand.money(s.awayMoney - s.awayPipeMoney)));
        if (s.awayPiped != 0) l.add(String.format(java.util.Locale.US, "the pipeline took %,d barrels of crude for %s", s.awayPiped, OilLand.money(s.awayPipeMoney)));
        if (s.awayShipped != 0) l.add(String.format(java.util.Locale.US, "your trucks took %,d barrels (trips %s)", s.awayShipped, OilLand.money(s.awayTrips)));
        l.add("wages " + OilLand.money(s.awayWages));
        return String.join(", ", l);
    }

    /** Writes the time away into the money history as one line and forgets the tally. */
    static void settle(MinecraftServer server, RefinerySite s) {
        long net = s.awayMoney - s.awayWages - s.awayTrips;
        if (s.awaySold != 0 || s.awayPiped != 0 || s.awayWages != 0 || s.awayShipped != 0) {
            String what = "Refinery while away: " + tally(s);
            long day = Bank.day(server);
            BizData.Biz b = company(server, s);
            if (b != null) {
                b.note("D" + day + "  " + (net >= 0 ? "+" : "-") + Money.fmt(Math.abs(net)) + "  " + what);
                BizData.get(server).setDirty();
            } else EconData.get(server).log(s.owner, "D" + day + "  " + (net >= 0 ? "+" : "-") + Money.fmt(Math.abs(net)) + "  " + what);
        }
        s.awaySold = s.awayMoney = s.awayWages = s.awayShipped = s.awayTrips = s.awayPiped = s.awayPipeMoney = 0;
        s.awayShort = false;
        OilSites.get(server).setDirty();
    }

    static void tell(MinecraftServer server, RefinerySite s, String msg) {
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (manages(p, s)) p.sendSystemMessage(Component.literal("[Refinery] " + msg).withStyle(ChatFormatting.GOLD));
    }

    // ------------------------------------------------------------------ hire, fire

    /** The wage of one period; over 20 periods it adds up to exactly one day's wage. */
    public static int charge(Role r, int periodsPaid) {
        int n = periodsPaid % 20;
        return r.wage * (n + 1) / 20 - r.wage * n / 20;
    }

    /** Hires the role; the person appears at the gate at once. Null = done. */
    public static String hire(ServerPlayer p, RefinerySite s, Role r) {
        if (!Lanes.on("oil")) return "The oil business is switched off on this server. Your site is safe.";
        if (!manages(p, s)) return "Only the owner of this refinery (or a partner of the company) can hire.";
        if (!s.facility) return "Order the refinery building first. Then people can be hired.";
        StaffData d = StaffData.get(p.server);
        StaffData.Crew c = d.crew(s.plot);
        if (c.has(r)) return "You already have a " + r.title + ".";
        int i = r.ordinal();
        // the first period is paid at once, so firing and hiring again never gives free work
        int cost = charge(r, c.periods[i]);
        if (c.left[i] <= 0) {
            if (!charge(p.server, s, cost, "Refinery wage: " + r.title))
                return "Not enough money for the first wage of the " + r.title + ": " + Money.fmt(cost) + " is due.";
            c.left[i] = PERIOD;
            c.periods[i]++;
        }
        c.hired |= 1 << i;
        c.waiting &= ~(1 << i);
        s.staff.add(r);
        d.setDirty();
        OilSites.get(p.server).setDirty();
        StaffCrew.refresh(p.server, s);
        return null;
    }

    /** Barrels and liquids stay in the site record; time already paid is kept for the next hire of that role. */
    public static void fire(MinecraftServer server, RefinerySite s, Role r) {
        StaffData d = StaffData.get(server);
        StaffData.Crew c = d.crew(s.plot);
        c.hired &= ~(1 << r.ordinal());
        c.waiting &= ~(1 << r.ordinal());
        s.staff.remove(r);
        d.setDirty();
        OilSites.get(server).setDirty();
        StaffCrew.refresh(server, s);
    }

    /** One button: every role that is missing. Returns a sentence for the player. */
    public static String hireAll(ServerPlayer p, RefinerySite s) {
        int n = 0;
        StaffData.Crew c = StaffData.get(p.server).crew(s.plot);
        for (Role r : Role.values()) {
            if (c.has(r)) continue;
            String why = hire(p, s, r);
            if (why != null) return (n > 0 ? "Hired " + n + ", then stopped. " : "") + why;
            n++;
        }
        return n == 0 ? "Every role is already filled." : "Hired " + n + ". They are at work.";
    }

    // ------------------------------------------------------------------ the tick

    /** Wages, loader and driver for this many ticks of site time. away = nobody of the owner side is online. */
    static void run(MinecraftServer server, RefinerySite s, long now, int ticks, boolean away) {
        StaffData d = StaffData.get(server);
        StaffData.Crew c = d.crew(s.plot);
        boolean standIn = away && OilSiteModule.standIn(server, s);
        for (Role r : Role.values()) {
            int i = r.ordinal();
            boolean temp = standIn && r == Role.MANAGER;
            if (!c.has(r) && !temp) continue;
            if (c.left[i] > 0) c.left[i] -= ticks;
            if (c.left[i] > 0) continue;
            // away, the site takes only its share of the steps, so twice the wage per period is the same money per real hour
            int cost = charge(r, c.periods[i]) * (away ? net.indcomplex.manage.Away.WAGE_FACTOR : 1);
            if (away ? chargeAway(server, s, cost) : charge(server, s, cost, "Refinery wage: " + r.title)) {
                c.left[i] = Math.max(1, c.left[i] + PERIOD);
                c.periods[i]++;
                if (c.waits(r)) {
                    c.waiting &= ~(1 << i);
                    tell(server, s, "Wages are paid again: the " + r.title + " is back at work.");
                }
                if (!temp) s.staff.add(r);
            } else {
                c.left[i] = 0;
                s.staff.remove(r);
                if (!c.waits(r)) {
                    c.waiting |= 1 << i;
                    if (away) s.awayShort = true;
                    tell(server, s, "The " + r.title + " is waiting for his pay (" + Money.fmt(cost) + "). He starts again as soon as the account has it.");
                }
            }
        }
        d.setDirty();
        if (s.staff.contains(Role.DEPOT_LOADER)) load(s);
        if (s.staff.contains(Role.DRIVER) && s.shipping == RefinerySite.Shipping.STAFF_SELLS)
            sell(server, s, LOAD, now / net.indcomplex.economy.ContractBoard.DAY, away);
        OilSites.get(server).setDirty();
    }

    /** Sells the surplus crude. Runs after the driver, so away the offline limit's room goes to the refined barrels first. */
    static void pipe(MinecraftServer server, RefinerySite s, boolean away) {
        long n = s.pipeMb / RefinerySite.MB;
        s.pipeMb %= RefinerySite.MB;
        if (away && n > 0) {
            long fit = Math.max(0, net.indcomplex.manage.AwayCap.room(server, OilSiteModule.account(s))) / PIPE_PRICE;
            if (fit < n) {
                net.indcomplex.manage.AwayCap.hit(server, OilSiteModule.account(s));
                n = fit;
            }
        }
        s.pipeLast = (int) n;
        if (n <= 0) return;
        long money = n * PIPE_PRICE;
        if (away) {
            payAway(server, s, money);
            s.awayPiped += n;
            s.awayMoney += money;
            s.awayPipeMoney += money;
        } else unlogged(server, s, () -> pay(server, s, money, "Crude pipeline"));   // every few seconds: no history line
    }

    /** "" = nothing went out by pipeline in the last step. */
    static String pipeLine(RefinerySite s) {
        if (s.pipeLast <= 0 || !Lanes.on("pumps")) return "";
        long hour = s.pipeLast * (72_000L / OilSiteModule.EVERY);
        return String.format(java.util.Locale.US, "Pipeline: %,d crude an hour, %s an hour", hour, OilLand.money(hour * PIPE_PRICE));
    }

    /** Every filled barrel at the filler into the depot, best paying first. Returns barrels moved. */
    public static int load(RefinerySite s) {
        int n = 0;
        for (Product p : BEST_FIRST) n += s.toDepot(p, s.atFiller[p.ordinal()]);
        return n;
    }

    /** What the buyers pay a barrel today (event = fuel price now / normal). Crude follows no event. */
    public static long unitPrice(Product p, double event) {
        return p == Product.CRUDE ? p.list : Math.round(0.92 * p.list * event);
    }

    private static double event(MinecraftServer server) {
        return FuelPrice.barrelAtDay(FuelPrice.day(server.overworld())) / FuelPrice.BASE_BARREL;
    }

    static long[] everything(MinecraftServer server, RefinerySite s) {
        OilSites d = OilSites.get(server);
        int[] left = new int[Product.values().length];
        for (Product p : Product.values()) left[p.ordinal()] = d.left(s.owner, p, Bank.day(server));
        int[] n = RefinerySite.plan(s.depot, left, -1, LOAD);
        long barrels = 0, money = 0;
        for (Product p : Product.values()) { barrels += n[p.ordinal()]; money += n[p.ordinal()] * unitPrice(p, event(server)); }
        return new long[]{barrels, money};
    }

    /** Sell now, pressed by a player: barrels sold. */
    public static int sell(MinecraftServer server, RefinerySite s, int most) { return sell(server, s, most, Bank.day(server), false); }

    /** Sell the ticked products (bit = Product ordinal), pressed by a player: barrels sold. */
    static int sellTicked(MinecraftServer server, RefinerySite s, int mask) { return sell(server, s, mask, LOAD, Bank.day(server), false); }

    /** What a barrel fetches today. */
    static long price(MinecraftServer server, Product p) { return unitPrice(p, event(server)); }

    /**
     * Sells depot barrels, jet first, inside the owner's daily limit. Returns barrels sold. While the owner side is away the
     * driver sells at most the offline share of each limit, so sales are slower too even with a full depot.
     */
    static int sell(MinecraftServer server, RefinerySite s, int most, long day, boolean away) { return sell(server, s, -1, most, day, away); }

    private static int sell(MinecraftServer server, RefinerySite s, int mask, int most, long day, boolean away) {
        OilSites d = OilSites.get(server);
        double event = event(server);
        long money = 0;
        int sold = 0;
        List<String> what = new ArrayList<>();
        for (Product p : BEST_FIRST) {
            if ((mask & 1 << p.ordinal()) == 0) continue;
            int left = d.left(s.owner, p, day);
            if (away) left = Math.max(0, left - (p.perDay - (int) Math.round(p.perDay * net.indcomplex.manage.AwayCap.rate(server, OilSiteModule.account(s)))));
            if (away) {   // the offline limit: whole barrels at full price, the rest stays in the depot
                long fit = Math.max(0, net.indcomplex.manage.AwayCap.room(server, OilSiteModule.account(s)) - money) / Math.max(1, unitPrice(p, event));
                if (fit < left && s.depot[p.ordinal()] > fit) net.indcomplex.manage.AwayCap.hit(server, OilSiteModule.account(s));
                left = (int) Math.min(left, fit);
            }
            int n = s.takeDepot(p, Math.min(most - sold, left));
            if (n <= 0) continue;
            d.sold(s.owner, p, day, n);
            money += n * unitPrice(p, event);
            sold += n;
            what.add(n + " " + name(p));
        }
        if (sold == 0) return 0;
        if (away) {
            payAway(server, s, money);
            s.awaySold += sold;
            s.awayMoney += money;
        } else pay(server, s, money, "Refinery sale: " + String.join(", ", what));
        StaffData st = StaffData.get(server);
        st.crew(s.plot).lastSale = String.join(", ", what) + " for " + Money.fmt(money);
        st.setDirty();
        d.setDirty();
        return sold;
    }

    // ------------------------------------------------------------------ barrels by hand

    public static Item item(Product p) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", p.item));
    }

    public static String name(Product p) {
        return switch (p) {
            case CRUDE -> "crude oil";
            case REFINED -> "refined oil";
            case GASOLINE -> "gasoline";
            case DIESEL -> "diesel";
            case JET -> "jet fuel";
        };
    }

    public static boolean atSite(ServerPlayer p, RefinerySite s) {
        OilPlots.Plot pl = OilPlots.plot(s.plot);
        if (pl == null || p.level() != p.server.overworld()) return false;
        OilPlots.Rect r = pl.pad();
        return p.getBlockX() >= r.x0() - AT_SITE && p.getBlockX() <= r.x1() + AT_SITE && p.getBlockZ() >= r.z0() - AT_SITE && p.getBlockZ() <= r.z1() + AT_SITE;
    }

    public static int collect(ServerPlayer p, RefinerySite s, Product product, int barrels) {
        if (!member(p, s) || !atSite(p, s)) return 0;
        Item item = item(product);
        if (item == Items.AIR) return 0;
        ItemStack probe = new ItemStack(item);
        int max = probe.getMaxStackSize(), room = 0;
        for (ItemStack in : p.getInventory().items) {
            if (in.isEmpty()) room += max;
            else if (ItemStack.isSameItemSameComponents(in, probe)) room += Math.max(0, max - in.getCount());
        }
        int n = s.takeDepot(product, Math.min(barrels, room));
        for (int left = n; left > 0; left -= max) Bank.give(p, new ItemStack(item, Math.min(left, max)));
        if (n > 0) OilSites.get(p.server).setDirty();
        return n;
    }

    // ------------------------------------------------------------------ status in plain words

    /** What this person is doing, or why not. Never empty. */
    public static String status(MinecraftServer server, RefinerySite s, Role r) {
        StaffData.Crew c = StaffData.get(server).crew(s.plot);
        if (r == Role.MANAGER) {
            boolean runs = net.indcomplex.manage.Away.enabled();
            String does = "Runs the site while you are away, at " + Math.round(net.indcomplex.manage.AwayCap.base() * 100) + "% speed with all wages doubled. "
                    + (net.indcomplex.manage.AwayCap.slower() && net.indcomplex.manage.AwayCap.limit() > 0 ? "Past " + net.indcomplex.economy.Money.fmt(net.indcomplex.manage.AwayCap.limit())
                    + " earned away in 24 hours: " + Math.round(net.indcomplex.core.Config.offlineRateAfter() * 100) + "%. " : "");
            if (!runs) return does + "Switched off on this server: the site stops when you leave.";
            if (!c.has(r)) return does + "Not hired: the site will STOP when you leave.";
            if (c.waits(r)) return does + "Waiting for pay: the site will STOP when you leave.";
            return does + "The site will keep running when you leave.";
        }
        if (!c.has(r)) return "Not hired. " + byHand(r);
        if (!Lanes.on("oil")) return "Stopped: the oil business is switched off on this server.";
        if (c.waits(r)) return "Waiting for pay: the account is short of " + Money.fmt(charge(r, c.periods[r.ordinal()])) + ".";
        return switch (r) {
            case REFINERY_OPERATOR -> operator(s);
            case BARREL_FILLER -> filler(s);
            case DEPOT_LOADER -> {
                if (sum(s.depot) >= RefinerySite.DEPOT_CAP) yield "Waiting: the barrel depot is full (" + RefinerySite.DEPOT_CAP + ").";
                if (sum(s.atFiller) == 0) yield "Waiting for filled barrels.";
                yield "Carrying " + sum(s.atFiller) + " barrels to the depot.";
            }
            case DRIVER -> {
                if (s.shipping == RefinerySite.Shipping.OWN_COMPANY) yield "Not selling (own trucks). " + OilPickup.note(server, s);
                if (s.shipping == RefinerySite.Shipping.KEEP) yield "Not selling: barrels are kept in the depot.";
                String last = c.lastSale.isEmpty() ? "" : " Last load: " + c.lastSale + ".";
                if (sum(s.depot) == 0) yield "Waiting for barrels in the depot." + last;
                OilSites d = OilSites.get(server);
                long day = Bank.day(server);
                boolean any = false;
                for (Product p : Product.values()) any |= s.depot[p.ordinal()] > 0 && d.left(s.owner, p, day) > 0;
                yield (any ? "Selling to the best buyer." : "Waiting: today's sales limit is reached. More sells tomorrow.") + last;
            }
            case MANAGER -> "";   // answered above
        };
    }

    private static String byHand(Role r) {
        return switch (r) {
            case REFINERY_OPERATOR -> "By hand: use a unit's lamp post.";
            case BARREL_FILLER -> "By hand: use the barrel filler.";
            case DEPOT_LOADER -> "By hand: Move to depot.";
            case DRIVER -> "By hand: sell on the Barrels tab, or take the barrels.";
            case MANAGER -> "";
        };
    }

    private static String operator(RefinerySite s) {
        int running = 0;
        List<String> stuck = new ArrayList<>();
        boolean any = false;
        for (UnitKind k : s.units.values()) {
            if (k.in == null || k.out == null) continue;
            any = true;
            if (s.amount(k.in) <= 0) add(stuck, "no " + name(k.in) + " for the " + k.title);
            else if (s.amount(k.out) >= s.capacity(k.out)) add(stuck, "the " + name(k.out) + " tanks are full");
            else running++;
        }
        if (!any) return "Waiting: no unit stands on a marked spot yet.";
        String why = stuck.isEmpty() ? "" : " Waiting: " + stuck.get(0) + (stuck.size() > 1 ? " (+" + (stuck.size() - 1) + " more)" : "") + ".";
        return "Running " + running + " units." + why;
    }

    private static void add(List<String> l, String s) { if (!l.contains(s)) l.add(s); }

    private static String filler(RefinerySite s) {
        if (!s.units.containsValue(UnitKind.FILLER)) return "Waiting: place a Barrel Filler on a white spot.";
        if (sum(s.atFiller) >= RefinerySite.FILLER_CAP) return "Waiting: the filler platform is full. The loader or the depot button clears it.";
        for (Product p : Product.values()) if (s.amount(p) >= RefinerySite.MB) return "Filling barrels.";
        return "Waiting: less than one barrel in the tanks.";
    }

    private static int sum(int[] a) { int n = 0; for (int x : a) n += x; return n; }
}
