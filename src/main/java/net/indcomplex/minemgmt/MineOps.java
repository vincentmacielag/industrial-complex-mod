/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.minemgmt;

import net.indcomplex.cargo.CargoData;
import net.indcomplex.cargo.Env;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.ListPaid;
import net.indcomplex.mining.MineBridge;
import net.indcomplex.mining.MineSites;
import net.indcomplex.mining.OreApi;
import net.indcomplex.mining.OreData;
import net.indcomplex.mining.OreWork;
import net.indcomplex.property.Claim;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class MineOps {
    private MineOps() {}

    public record Result(boolean ok, String say) {
        static Result yes(String s) { return new Result(true, s); }
        static Result no(String s) { return new Result(false, s); }
    }

    public static int robotsCarried(ServerPlayer p) { return p.getInventory().countItem(Supply.robot()); }

    public static long robotPrice(ServerPlayer p) { return Supply.price(p.server, p.getUUID(), Supply.robot()); }

    public static Map<String, Integer> loose(Env env, MineBook.Cfg c, String account, MineSites.Site site) {
        Map<String, Integer> m = new LinkedHashMap<>(Ship.stock(env, account, site));
        m.keySet().removeIf(id -> Integer.valueOf(MineBook.KEEP).equals(c.items.get(id)));
        return m;
    }

    public static long quote(Env env, String account, MineSites.Site site, Map<String, Integer> want) {
        long total = 0;
        for (var e : want.entrySet())
            for (ItemStack s : env.data.store(account, OreApi.key(site.id)))
                if (Ship.goods(s) && net.indcomplex.economy.Prices.idOf(s.getItem()).equals(e.getKey())) { total += Ship.pay(env, s, e.getValue()); break; }
        return total;
    }

    private static int fromInventory(ServerPlayer p, int n) {
        int took = 0;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize() && took < n; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.is(Supply.robot())) continue;
            int k = Math.min(n - took, s.getCount());
            s.shrink(k);
            took += k;
        }
        return took;
    }

    private static Result robots(ServerPlayer p, Env env, OreData.Plot plot, MineSites.Site site, int n, long agreed) {
        n = Math.min(n, OreWork.MAX_ROBOTS - plot.robots);
        if (n <= 0) return Result.no("This claim already runs " + OreWork.MAX_ROBOTS + " robots.");
        int own = Math.min(n, robotsCarried(p)), buy = n - own;
        long price = buy == 0 ? 0 : robotPrice(p) * buy;
        if (buy > 0 && agreed != price) {
            if (own == 0) return Result.no("The price is now " + Money.fmt(price) + ". Press again to agree.");
            buy = 0;
        }
        if (buy > 0) {
            String why = env.debit(plot.account, p.getUUID(), price, buy + " mining robot(s): " + site.name);
            if (why != null) {
                if (own == 0) return Result.no(why);
                buy = 0;
            }
        }
        int got = fromInventory(p, own) + buy;
        plot.robots += got;
        OreData.get(p.server).setDirty();
        return Result.yes(got + " robot(s) set to work (" + plot.robots + "/" + OreWork.MAX_ROBOTS + ")"
                + (buy > 0 ? ", " + buy + " bought for " + Money.fmt(price) : "") + ". Robots need battery packs.");
    }

    /** A stop that has been mended is not shown any longer. */
    static void mended(Env env, OreData.Plot plot, MineSites.Site site) {
        String s = plot.status;
        if (s.isEmpty()) return;
        boolean gone = s.equals(MineBridge.BATTERY) ? Supply.packs(plot) > 0 || plot.robots == 0
                : s.equals(MineBridge.FULL) ? env.data.used(plot.account, OreApi.key(site.id)) < OreApi.capacity(OreApi.key(site.id))
                : s.equals(MineBridge.UNPAID) && env.balance(plot.account) >= net.indcomplex.shop.ShopServer.wage("miner") * plot.miners.size();
        if (gone) { plot.status = ""; OreData.get(env.server).setDirty(); }
    }

    public static Result act(ServerPlayer p, Claim c, BlockPos desk, String action, CompoundTag a) {
        if (!MineMgmt.on()) return Result.no("The Mines page is switched off on this server.");
        if (c == null || c.owner == null || !MineBridge.runs(p.server, c, p.getUUID()))
            return Result.no("Only the owner (or a partner of the company) can do that.");
        OreData.Plot plot = MineBridge.record(p.server, c);
        MineSites.Site site = plot == null ? null : MineSites.byId(plot.site);
        if (site == null) return Result.no("That plot is not on a mine or quarry.");
        Env env = new Env(p.server, CargoData.get(p.server));
        MineBook book = MineBook.get(p.server);
        MineBook.Cfg cfg = book.cfg(plot.pad, plot.account);
        book.setDirty();
        var ow = p.server.overworld();
        Result r = switch (action) {
            case "hire" -> { int was = plot.miners.size(); String s = MineBridge.hire(p, c); yield new Result(plot.miners.size() > was, s); }
            case "dismiss" -> { int was = plot.miners.size(); String s = MineBridge.dismiss(p, c); yield new Result(plot.miners.size() < was, s); }
            case "fillminers" -> {
                int was = plot.miners.size();
                String s = "This claim already has " + OreWork.MAX_MINERS + " miners.";
                for (int i = was; i < OreWork.MAX_MINERS; i++) s = MineBridge.hire(p, c);
                yield new Result(plot.miners.size() > was, s);
            }
            case "robot" -> robots(p, env, plot, site, 1, a.getLong("price"));
            case "fillrobots" -> robots(p, env, plot, site, OreWork.MAX_ROBOTS, a.getLong("price"));
            case "unrobot" -> { int was = plot.robots; String s = MineBridge.takeRobot(p, c); yield new Result(plot.robots < was, s); }
            case "battery" -> {
                String why = Supply.buyPack(env, plot, p.getUUID(), site);
                yield why == null ? Result.yes("One battery pack is in the claim desk.") : Result.no(why);
            }
            case "supply" -> {
                cfg.supply = !cfg.supply;
                cfg.problem = "";
                yield Result.yes(cfg.supply ? "Keep it supplied is on: battery packs are bought when needed, up to " + Money.fmt(cfg.limit) + " a game day."
                        : "Keep it supplied is off.");
            }
            case "tools" -> {
                cfg.tools = !cfg.tools;
                yield Result.yes(cfg.tools ? "A jackhammer is bought whenever the desk has no working tool (within the daily limit)." : "Tools are not bought any more.");
            }
            case "limit" -> {
                int i = 0;
                while (i < MineBook.LIMITS.length - 1 && MineBook.LIMITS[i] < cfg.limit) i++;
                cfg.limit = MineBook.LIMITS[Math.max(0, Math.min(MineBook.LIMITS.length - 1, i + (a.getInt("d") > 0 ? 1 : -1)))];
                yield Result.yes("Daily limit: " + Money.fmt(cfg.limit) + ".");
            }
            case "mode" -> {
                cfg.mode = a.getInt("m") == MineBook.SELL ? MineBook.SELL : MineBook.KEEP;
                cfg.owed.keySet().removeIf(id -> cfg.mode(id) != MineBook.DELIVER);
                cfg.toMill.keySet().removeIf(id -> cfg.mode(id) != MineBook.MILL);
                cfg.note = cfg.problem = "";
                yield Result.yes(cfg.mode == MineBook.SELL ? "Each new load is sold as it comes up." : "Each new load stays in the warehouse.");
            }
            case "target" -> {
                long pos = a.getLong("pos");
                String item = a.getString("item");
                List<net.indcomplex.property.Claim> own = Ship.claims(ow);
                if (Ship.target(ow, plot.account, own, pos) == null) yield Result.no("That container is not there any more.");
                String name = Ship.name(ow, plot.account, own, pos);   // never the packet's own words
                if (item.isEmpty()) {
                    cfg.mode = MineBook.DELIVER;
                    cfg.toMill.keySet().removeIf(id -> cfg.mode(id) != MineBook.MILL);
                    cfg.hasTarget = true;
                    cfg.target = pos;
                    cfg.targetName = name;
                    cfg.note = "";
                    yield Result.yes("Each new load goes to " + cfg.targetName + ".");
                }
                cfg.items.put(item, MineBook.DELIVER);
                cfg.deliverRoutes.put(item, new MineBook.DeliverRoute(pos, name));
                cfg.toMill.remove(item);
                cfg.note = "";
                yield Result.yes(Prices.nice(item) + " goes to " + name + ".");
            }
            case "delivclear" -> {
                String id = a.getString("id");
                if (id.isEmpty()) yield Result.no("No material chosen.");
                cfg.deliverRoutes.remove(id);
                if (Integer.valueOf(MineBook.DELIVER).equals(cfg.items.get(id)) && !cfg.hasTarget) cfg.items.remove(id);
                if (cfg.mode(id) != MineBook.DELIVER || cfg.deliverRoute(id) == null) cfg.owed.remove(id);
                yield Result.yes(Prices.nice(id) + (cfg.hasTarget ? " now uses the plot's facility (" + cfg.targetName + ")." : " custom facility cleared."));
            }
            case "itemmode" -> {
                String id = a.getString("id");
                int m = a.getInt("m");
                if (id.isEmpty() || m < MineBook.KEEP || m > MineBook.MILL) yield Result.no("Unknown choice.");
                if (m == MineBook.DELIVER && cfg.deliverRoute(id) == null) yield Result.no("Pick a container for " + Prices.nice(id) + " first.");
                if (m == MineBook.MILL) {
                    if (!net.indcomplex.mill.Mill.on()) yield Result.no("The mill is closed on this server.");
                    if (!MillShip.millable(id)) yield Result.no("The mill does not take " + Prices.nice(id) + ".");
                    cfg.millBy = p.getUUID();
                }
                if (m == cfg.mode) cfg.items.remove(id); else cfg.items.put(id, m);
                if (cfg.mode(id) != MineBook.DELIVER) cfg.owed.remove(id);
                if (cfg.mode(id) != MineBook.MILL) cfg.toMill.remove(id);
                String desc = switch (m) {
                    case MineBook.SELL -> "sells each load.";
                    case MineBook.DELIVER -> "delivers to " + cfg.deliverRoute(id).name + ".";
                    case MineBook.MILL -> "goes to the mill.";
                    default -> "stays in the warehouse.";
                };
                yield Result.yes(Prices.nice(id) + ": " + desc);
            }
            case "itemclear" -> {
                String id = a.getString("id");
                if (id.isEmpty()) yield Result.no("No material chosen.");
                cfg.items.remove(id);
                cfg.millRoutes.remove(id);
                cfg.deliverRoutes.remove(id);
                if (cfg.mode(id) != MineBook.DELIVER) cfg.owed.remove(id);
                if (cfg.mode(id) != MineBook.MILL) cfg.toMill.remove(id);
                yield Result.yes(Prices.nice(id) + " reset to plot default.");
            }
            case "item" -> {
                String id = a.getString("id");
                if (!cfg.items.containsKey(id) && !Ship.stock(env, plot.account, site).containsKey(id)) yield Result.no("None of that is in the warehouse.");
                int now = cfg.items.getOrDefault(id, -1), next = now + 1;
                if (next == MineBook.DELIVER && cfg.deliverRoute(id) == null) next++;
                if (next == MineBook.MILL && !(net.indcomplex.mill.Mill.on() && MillShip.millable(id))) next++;
                if (next > MineBook.MILL) cfg.items.remove(id); else cfg.items.put(id, next);
                if (next == MineBook.MILL && cfg.millBy == null) cfg.millBy = p.getUUID();
                if (cfg.mode(id) != MineBook.DELIVER) cfg.owed.remove(id);
                if (cfg.mode(id) != MineBook.MILL) cfg.toMill.remove(id);
                yield Result.yes("Changed. It counts from the next load.");
            }
            case "delivernow" -> {
                Map<String, Integer> want = loose(env, cfg, plot.account, site);
                if (cfg.hasTarget || !cfg.deliverRoutes.isEmpty()) want.keySet().removeIf(id -> cfg.deliverRoute(id) == null);
                int had = want.values().stream().mapToInt(Integer::intValue).sum();
                String said = Ship.deliver(env, ow, cfg, plot.account, p.getUUID(), site, want, Ship.claims(ow));
                cfg.note = said;
                cfg.owed.clear();   // everything loose was just offered; what did not fit is still in the warehouse
                yield new Result(had > 0 && said.startsWith("Delivered"), said);
            }
            case "sellnow" -> {
                Map<String, Integer> want = loose(env, cfg, plot.account, site);
                long money = Ship.sell(env, plot.account, site, want, true);
                cfg.owed.clear();
                cfg.toMill.clear();
                net.indcomplex.hq.my.PlaceBook.take(p.server, "mine:" + plot.pad, money);
                yield money > 0 ? Result.yes("Sold for " + Money.fmt(money) + ".") : Result.no("Nothing in the warehouse can be sold.");
            }
            case "milltoggle" -> {
                if (!net.indcomplex.mill.Mill.on()) yield Result.no("The mill is closed on this server.");
                String id = a.getString("id");
                if (id.isEmpty() || !MillShip.millable(id)) yield Result.no("The mill does not take that.");
                if (cfg.goesToMill(id)) {
                    if (cfg.mode == MineBook.MILL) {
                        cfg.items.put(id, MineBook.KEEP);
                        List<String> known = MinePage.knownItems(env, cfg, plot.account, site, true);
                        if (!known.isEmpty() && known.stream().noneMatch(cfg::goesToMill)) {
                            cfg.mode = MineBook.KEEP;
                            for (String k : known) if (Integer.valueOf(MineBook.KEEP).equals(cfg.items.get(k))) cfg.items.remove(k);
                        }
                    } else {
                        cfg.items.remove(id);
                    }
                    cfg.toMill.remove(id);
                    yield Result.yes(Prices.nice(id) + " removed from milling.");
                } else {
                    if (cfg.mode == MineBook.MILL) cfg.items.remove(id); else cfg.items.put(id, MineBook.MILL);
                    cfg.millBy = p.getUUID();
                    cfg.owed.remove(id);
                    yield Result.yes(Prices.nice(id) + " will go to the mill.");
                }
            }
            case "millall" -> {
                if (!net.indcomplex.mill.Mill.on()) yield Result.no("The mill is closed on this server.");
                List<String> known = MinePage.knownItems(env, cfg, plot.account, site, true);
                for (String id : known) {
                    if (cfg.mode == MineBook.MILL) cfg.items.remove(id); else cfg.items.put(id, MineBook.MILL);
                    cfg.owed.remove(id);
                }
                if (known.isEmpty()) cfg.mode = MineBook.MILL;
                cfg.millBy = p.getUUID();
                cfg.note = cfg.problem = "";
                yield Result.yes("All millable ores selected for the mill.");
            }
            case "milloff" -> {
                if (cfg.mode == MineBook.MILL) cfg.mode = MineBook.KEEP;
                cfg.items.values().removeIf(v -> v == MineBook.MILL);
                cfg.toMill.clear();
                cfg.note = cfg.problem = "";
                yield Result.yes("Automatic milling switched off.");
            }
            case "millclear" -> {
                String id = a.getString("id");
                if (id.isEmpty()) yield Result.no("No material chosen.");
                cfg.millRoutes.remove(id);
                yield Result.yes(Prices.nice(id) + " now uses the plot's default mill route.");
            }
            case "millingot" -> {
                String id = a.getString("id");
                String item = a.getString("item");
                if (!id.isEmpty() && !net.indcomplex.mill.Mill.ingots(p.server, p.getUUID()).contains(id)) yield Result.no("The mill does not make that.");
                cfg.millBy = p.getUUID();
                if (item.isEmpty()) {
                    cfg.millChoice = id;
                    yield Result.yes("Ingots: " + (id.isEmpty() ? "same metal as the ore." : net.indcomplex.mill.Mill.nice(id) + "."));
                }
                if (!MillShip.millable(item)) yield Result.no("The mill does not take that.");
                MineBook.MillRoute mr = cfg.millRoutes.computeIfAbsent(item, k -> new MineBook.MillRoute(cfg.millChoice, cfg.millToMe, cfg.millPos, cfg.millName));
                mr.choice = id;
                if (!cfg.goesToMill(item)) {
                    if (cfg.mode == MineBook.MILL) cfg.items.remove(item); else cfg.items.put(item, MineBook.MILL);
                    cfg.owed.remove(item);
                }
                yield Result.yes(Prices.nice(item) + " ingots: " + (id.isEmpty() ? "same metal as the ore." : net.indcomplex.mill.Mill.nice(id) + "."));
            }
            case "millto" -> {
                String item = a.getString("item");
                boolean toMe = !a.contains("pos");
                long pos = 0L;
                String name = "";
                if (!toMe) {
                    pos = a.getLong("pos");
                    List<net.indcomplex.property.Claim> own = Ship.claims(ow);
                    if (Ship.target(ow, plot.account, own, pos) == null) yield Result.no("That container is not there any more.");
                    name = Ship.name(ow, plot.account, own, pos);
                }
                cfg.millBy = p.getUUID();
                if (item.isEmpty()) {
                    if (toMe) cfg.millToMe = true;
                    else { cfg.millToMe = false; cfg.millPos = pos; cfg.millName = name; }
                    yield Result.yes("Ingots go to " + MillShip.destText(cfg) + ".");
                }
                if (!MillShip.millable(item)) yield Result.no("The mill does not take that.");
                MineBook.MillRoute mr = cfg.millRoutes.computeIfAbsent(item, k -> new MineBook.MillRoute(cfg.millChoice, cfg.millToMe, cfg.millPos, cfg.millName));
                mr.toMe = toMe;
                if (toMe) { mr.pos = 0L; mr.name = ""; } else { mr.pos = pos; mr.name = name; }
                if (!cfg.goesToMill(item)) {
                    if (cfg.mode == MineBook.MILL) cfg.items.remove(item); else cfg.items.put(item, MineBook.MILL);
                    cfg.owed.remove(item);
                }
                yield Result.yes(Prices.nice(item) + " ingots go to " + MillShip.destText(mr) + ".");
            }
            case "millauto" -> {
                if (!net.indcomplex.mill.Mill.on()) yield Result.no("The mill is closed on this server.");
                cfg.mode = MineBook.MILL;
                cfg.millBy = p.getUUID();
                cfg.owed.keySet().removeIf(id -> cfg.mode(id) != MineBook.DELIVER);
                cfg.note = cfg.problem = "";
                yield Result.yes("Each new load goes to the mill; ingots to " + MillShip.destText(cfg) + ". Stone, coal and gems stay here.");
            }
            case "millnow" -> {
                cfg.millBy = p.getUUID();
                String item = a.getString("item");
                Map<String, Integer> want;
                if (!item.isEmpty()) {
                    int have = Ship.stock(env, plot.account, site).getOrDefault(item, 0);
                    want = new LinkedHashMap<>();
                    if (have > 0 && MillShip.millable(item)) want.put(item, have);
                } else {
                    List<String> known = MinePage.knownItems(env, cfg, plot.account, site, true);
                    want = MillShip.selectedStock(env, cfg, plot.account, site, known);
                }
                MillShip.Sent sent = MillShip.send(env, ow, cfg, plot.account, p.getUUID(), site, want, a.getLong("stamp"));
                if (sent.ok()) {   // what the container did not take still waits for the next load
                    if (!item.isEmpty()) {
                        cfg.toMill.remove(item);
                        if (cfg.goesToMill(item) && want.containsKey(item)) cfg.toMill.put(item, want.get(item));
                    } else {
                        cfg.toMill.clear();
                        want.forEach((k, v) -> { if (cfg.goesToMill(k) && v > 0) cfg.toMill.put(k, v); });
                    }
                }
                cfg.note = sent.say();
                yield new Result(sent.ok(), sent.say());
            }
            case "rack" -> desk != null && MineBridge.openRack(p, desk, c) ? Result.yes("") : Result.no("Stand at the claim desk to open its tool rack.");
            case "store" -> {
                String why = MineBridge.openStore(p, site.id, plot.account);
                yield why == null ? Result.yes("") : Result.no(why);
            }
            case "stoprent" -> Result.yes(MineBridge.stopRent(p, plot.pad));
            default -> Result.no("Unknown button.");
        };
        if (OreData.get(p.server).plots.containsKey(plot.pad)) mended(env, plot, site);
        return r;
    }
}
