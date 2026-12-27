/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.news;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.MarketEvents;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.economy.StockData;
import net.indcomplex.factions.Nation;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.*;

public final class News {
    private News() {}

    public static final Set<String> KINDS = new LinkedHashSet<>(List.of("heist", "war", "naval", "contract", "market", "police", "crime",
            "traffic", "rail", "oil", "military", "town", "space"));
    private static final Set<String> BIG_KINDS = Set.of("heist", "war", "space");
    private static final long KEY_WINDOW = 6000L;

    public static void init(IEventBus modBus) {
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.COMMON, NewsConfig.SPEC, "indcomplex-news.toml");
        Hooks.postNews = (l, k, h, p) -> post(l, k, h.getString(), "", p, null, null, BIG_KINDS.contains(k), null, 0);
        modBus.addListener(NewsNet::register);
        NeoForge.EVENT_BUS.addListener(News::commands);
        Hooks.shipSunk.add(News::shipSunk);
        Hooks.vehicleStolen.add(News::stolen);
    }

    // ------------------------------------------------------------------ the feed

    /** Post a story. key != null: a later story with the same key within 5 minutes updates this one instead (robbery loot adds up). */
    public static NewsData.Story post(ServerLevel level, String kind, String headline, String detail, BlockPos pos, String nation,
                                      String players, boolean big, String key, long amount) {
        if (level == null || headline == null || headline.isBlank()) return null;
        MinecraftServer sv = level.getServer();
        ServerLevel ow = sv.overworld();
        NewsData d = NewsData.get(sv);
        long now = ow.getGameTime();
        if (!KINDS.contains(kind)) kind = "town";
        if (nation == null && pos != null) { try { nation = Hooks.nationAt.at(level, pos); } catch (Exception ignored) { } }
        if (nation == null) nation = "";
        if (key != null && !key.isEmpty()) {
            for (int i = d.stories.size() - 1; i >= 0 && i >= d.stories.size() - 40; i--) {
                NewsData.Story s = d.stories.get(i);
                if (key.equals(s.key) && now - s.time < KEY_WINDOW) {
                    s.headline = headline; s.detail = detail == null ? "" : detail; s.amount = amount; s.time = now;
                    if (pos != null) { s.hasPos = true; s.x = pos.getX(); s.y = pos.getY(); s.z = pos.getZ(); }
                    d.setDirty();
                    return s;
                }
            }
        } else {
            for (int i = d.stories.size() - 1; i >= 0 && i >= d.stories.size() - 15; i--) {
                NewsData.Story s = d.stories.get(i);
                if (s.headline.equals(headline) && now - s.time < 2400L) return s;   // same headline twice in two minutes: drop
            }
        }
        NewsData.Story s = new NewsData.Story();
        s.id = d.nextId++;
        s.kind = kind; s.headline = headline; s.nation = nation; s.players = players == null ? "" : players;
        s.key = key == null ? "" : key; s.time = now; s.amount = amount; s.big = big;
        s.color = nationColor(nation);
        if (pos != null) { s.hasPos = true; s.x = pos.getX(); s.y = pos.getY(); s.z = pos.getZ(); }
        s.detail = detail == null ? "" : detail;
        d.stories.add(s);
        int max = NewsConfig.max();
        while (d.stories.size() > max) d.stories.remove(0);
        d.setDirty();
        if (big && NewsConfig.breaking()) NewsNet.breaking(sv, s);
        return s;
    }

    public static int nationColor(String nation) {
        if (nation == null || nation.isEmpty()) return 0xFF8794A8;
        try { return Hooks.factionColor.argb(nation); } catch (Exception e) { return 0xFF8794A8; }
    }
    public static String nationName(String id) {
        Nation n = id == null || id.isEmpty() ? null : Nation.get(id);
        if (n == null) return null;
        String nm = n.name();
        for (String suf : new String[]{" Free States", " Union", " Republic", " Syndicate", " Admiralty", " Isles"}) if (nm.endsWith(suf)) return nm.substring(0, nm.length() - suf.length());
        return nm;
    }
    private static String nationAtName(ServerLevel l, BlockPos p) {
        try { return nationName(Hooks.nationAt.at(l, p)); } catch (Exception e) { return null; }
    }
    private static String who(ServerPlayer p) { return p == null ? "Unknown raiders" : p.getGameProfile().getName(); }

    // ------------------------------------------------------------------ event helpers (called from the other modules, one line each)

    /** Which kind of building a vault/crate sits in: "casino", "bank" (+ its display name). */
    private static String[] vaultPlace(ServerLevel l, BlockPos pos) {
        String nat = null;
        try { nat = Hooks.nationAt.at(l, pos); } catch (Exception ignored) { }
        try {
            for (String s : Hooks.findStructures.nearby(l, pos, 70)) {
                String low = s.toLowerCase(Locale.ROOT);
                if (low.contains("casino") || low.contains("spindle")) return new String[]{"casino", cleanName(s), nat == null ? "" : nat};
            }
        } catch (Exception ignored) { }
        String nn = nationName(nat);
        return new String[]{"bank", nn != null ? nn + " National Bank" : "First Industrial Bank", nat == null ? "" : nat};
    }
    private static String cleanName(String s) {
        int i = s.indexOf(" (");
        if (i > 0) s = s.substring(0, i);
        i = s.indexOf(':');
        return i > 0 ? s.substring(0, i) : s;
    }

    /** Thermal drill clamped on a vault door. */
    public static void vaultDrilled(ServerLevel l, BlockPos pos, ServerPlayer p) {
        String[] pl = vaultPlace(l, pos);
        String what = pl[0].equals("casino") ? pl[1] + " vault" : pl[1];
        post(l, "heist", "ALARM at " + what + ": " + who(p) + " is drilling the vault",
                "Sirens are sounding and guards are rushing the building. The vault door is being cut with a thermal drill.\nEvery guard in the district has been alerted.",
                pos, pl[2], who(p), true, "drill:" + pos.asLong(), 0);
    }

    /** Loot taken from a vault shelf / crate / ship hold / truck. loot may be null (amount 0). type: bank, casino, crate, cashcrate, ship, truck. */
    public static void robbed(ServerLevel l, ServerPlayer p, String type, List<ItemStack> loot, BlockPos pos) {
        long add = 0;
        if (loot != null) for (ItemStack s : loot) add += lootValue(s);
        String name = who(p);
        String[] vp = type.equals("bank") || type.equals("casino") ? vaultPlace(l, pos) : null;
        String nat = vp != null ? vp[2] : null;
        if (nat == null || nat.isEmpty()) { try { nat = Hooks.nationAt.at(l, pos); } catch (Exception ignored) { } }
        String nn = nationName(nat);
        String key = "rob:" + type + ":" + name + ":" + (pos.getX() >> 6) + ":" + (pos.getZ() >> 6);
        long total = add;
        NewsData d = NewsData.get(l.getServer());
        long now = l.getServer().overworld().getGameTime();
        for (int i = d.stories.size() - 1; i >= 0 && i >= d.stories.size() - 40; i--) {
            NewsData.Story s = d.stories.get(i);
            if (key.equals(s.key) && now - s.time < KEY_WINDOW) { total += s.amount; break; }
        }
        String money = total > 0 ? ": " + Money.fmt(total) + " taken" : "";
        String head;
        String detail;
        switch (type) {
            case "bank" -> {
                head = vp[1] + " robbed by " + name + money;
                detail = "Raiders emptied vault shelves while the alarm rang. Police and guards are hunting the thief; the cash is marked and only a fence will take it.";
            }
            case "casino" -> {
                head = vp[1] + " vault hit by " + name + (total > 0 ? money : "");
                detail = "The house vault was cracked and the high-roller plaques are gone. Security is reviewing the footage.";
            }
            case "cashcrate" -> {
                head = "Cash crate stolen at " + (nn != null ? nn + " port" : "the docks") + " by " + name + money;
                detail = "A bolt-cut crate of cash was found empty after a silent alarm tripped.";
            }
            case "crate" -> {
                head = (nn != null ? nn + " port warehouse" : "Port warehouse") + " raided by " + name;
                detail = "A secured cargo crate was cut open on the docks. Metals and parts are missing.";
            }
            case "ship" -> {
                head = "Cargo ship hold cracked" + (nn != null ? " off the " + nn + " coast" : " at sea") + " by " + name;
                detail = "The crew sounded the alarm after raiders forced the hold. Coast guard patrols are searching the sea lanes.";
            }
            default -> {
                head = "Armored cash truck hit by " + name + money;
                detail = "A cash-in-transit truck was breached on the road. Guards fired back; the raiders escaped with the vault boxes.";
            }
        }
        post(l, "heist", head, detail, pos, nat, name, add > 0 || !type.equals("bank"), key, total);
    }
    private static long lootValue(ItemStack s) {
        try {
            long v = net.indcomplex.security.SecItems.value(s);
            if (v > 0) return v;
            return Prices.base(Prices.idOf(s.getItem())) * s.getCount();
        } catch (Exception e) { return 0; }
    }

    public static void truckBreached(ServerLevel l, ServerPlayer p, BlockPos pos) {
        robbed(l, p, "truck", null, pos);
    }

    public static void warStarted(MinecraftServer s, String a, String b, boolean naval, long endDay) {
        ServerLevel ow = s.overworld();
        String na = nationName(a), nb = nationName(b);
        if (na == null || nb == null) return;
        BlockPos pos = capital(ow, a);
        post(ow, naval ? "naval" : "war", (naval ? "Naval war: " : "") + na + " declares war on " + nb,
                (naval ? "Fleets are putting to sea. " : "Fighting is expected along the border. ") + "War contracts pay double at the quartermasters of both nations.\nA ceasefire is expected around day " + endDay + ".",
                pos, a, "", true, null, 0);
    }
    public static void warEnded(MinecraftServer s, String a, String b) {
        ServerLevel ow = s.overworld();
        String na = nationName(a), nb = nationName(b);
        if (na == null || nb == null) return;
        post(ow, "war", na + " and " + nb + " agree to a ceasefire", "The fighting has stopped for now. War contract prices return to normal.", capital(ow, b), b, "", true, null, 0);
    }
    private static BlockPos capital(ServerLevel ow, String nation) {
        try {
            var site = net.indcomplex.factions.FactionData.get(ow).capital(nation);
            return site == null ? null : new BlockPos(site.x(), site.y(), site.z());
        } catch (Exception e) { return null; }
    }

    private static void shipSunk(ServerLevel l, String faction, String shipClass, ServerPlayer killer) {
        String nn = nationName(faction);
        String what = (nn != null ? nn + " " : "") + (shipClass == null ? "warship" : shipClass);
        BlockPos pos = killer != null ? killer.blockPosition() : null;
        post(l, "naval", killer != null ? what + " sunk by " + who(killer) : what + " lost at sea",
                killer != null ? "The vessel went down after a naval engagement. " + who(killer) + " was credited with the kill." : "The vessel went down in the battle for the sea lanes.",
                pos, faction, killer != null ? who(killer) : "", false, null, 0);
    }
    private static void stolen(ServerLevel l, Entity vehicle, String faction, String type, ServerPlayer thief) {
        if (net.indcomplex.underworld.Gang.crew(faction)) return;   // no nation lost anything
        String nn = nationName(faction);
        String t = type == null ? "vehicle" : type.replace('_', ' ');
        post(l, "military", (nn != null ? nn + " " : "") + t + " stolen by " + who(thief),
                "A military " + t + " was hotwired and driven off its base. The nation has put out an alert.",
                vehicle.blockPosition(), faction, who(thief), false, null, 0);
    }

    /** Contract round closed: awarded to a player or lost to a rival. */
    public static void contractClosed(MinecraftServer s, ContractBoard.Contract c, long rivalBid, String rivalId) {
        ServerLevel ow = s.overworld();
        String item = Prices.nice(c.item);
        var iss = net.indcomplex.core.Companies.get(c.issuer);
        String issuer = iss == null ? "a buyer" : iss.name();
        List<String> others = new ArrayList<>();
        for (var e : c.bidderNames.entrySet()) if (!e.getKey().equals(c.winner)) others.add(e.getValue());
        if (c.state == ContractBoard.S_AWARDED) {
            String over = others.isEmpty() && rivalId != null && net.indcomplex.core.Companies.get(rivalId) != null ? net.indcomplex.core.Companies.get(rivalId).name()
                    : others.isEmpty() ? "" : others.get(0);
            post(ow, "contract", c.winnerName + " wins " + Money.fmt(c.winBid) + " " + shortItem(c) + " contract" + (over.isEmpty() ? "" : " over " + over),
                    c.qty + "x " + item + " for " + issuer + ", budget " + Money.fmt(c.budget) + ".\nWinning bid: " + Money.fmt(c.winBid) + ". Delivery is due within " + (c.kind == ContractBoard.EXPORT ? 5 : 3) + " days.",
                    null, null, c.winnerName, c.winBid >= 50000, null, c.winBid);
        } else if (c.state == ContractBoard.S_LOST) {
            String over = others.isEmpty() ? "" : " over " + String.join(" and ", others.subList(0, Math.min(2, others.size())));
            post(ow, "contract", c.winnerName + " wins " + Money.fmt(c.winBid) + " " + shortItem(c) + " contract" + over,
                    c.qty + "x " + item + " for " + issuer + ", budget " + Money.fmt(c.budget) + ".\nWinning bid: " + Money.fmt(c.winBid) + ".",
                    null, null, String.join(", ", others), !others.isEmpty() && c.winBid >= 50000, null, c.winBid);
        }
    }
    private static String shortItem(ContractBoard.Contract c) {
        String n = Prices.nice(c.item);
        return c.qty > 1 ? c.qty + "x " + n : n;
    }
    public static void contractDelivered(ServerPlayer p, ContractBoard.Contract c, long pay) {
        var iss = net.indcomplex.core.Companies.get(c.issuer);
        post(p.serverLevel(), "contract", p.getGameProfile().getName() + " delivers " + c.qty + "x " + Prices.nice(c.item) + " to " + (iss == null ? "a buyer" : iss.name()) + ", collects " + Money.fmt(pay),
                "Contract #" + c.id + " completed on time.", null, null, p.getGameProfile().getName(), false, null, pay);
    }

    public static void orbited(ServerPlayer p, ItemStack payload) {
        post(p.serverLevel(), "space", p.getGameProfile().getName() + " puts a " + payload.getHoverName().getString() + " into orbit",
                "A rocket launched by " + p.getGameProfile().getName() + " reached orbit and released its payload. Satellite owners get new perks.",
                p.blockPosition(), null, p.getGameProfile().getName(), true, null, 0);
    }

    public static void propertySold(ServerPlayer p, String buyer, String what, String region, long price) {   // buyer: the player, or the company that paid
        post(p.serverLevel(), "town", buyer + " buys " + what + (region == null || region.isEmpty() ? "" : " in " + region) + " for " + Money.fmt(price),
                "A new owner has moved in. The lot is being built.", p.blockPosition(), null, p.getGameProfile().getName(), false, null, price);
    }

    public static void jackpot(ServerLevel l, ServerPlayer p, long pay, BlockPos pos) {
        post(l, "town", p.getGameProfile().getName() + " hits the " + Money.fmt(pay) + " jackpot at the Golden Spindle",
                "Bells rang across the casino floor as the progressive jackpot paid out. It resets and starts growing again.",
                pos, null, p.getGameProfile().getName(), true, null, pay);
    }

    // ------------------------------------------------------------------ daily market report

    public static void marketDay(MinecraftServer s, StockData sd, long day, MarketEvents.Event ev) {
        ServerLevel ow = s.overworld();
        record Mv(String id, double price, double pct, double wk) {}
        List<Mv> mv = new ArrayList<>();
        for (String id : StockData.LISTED) {
            List<Double> h = sd.hist.get(id);
            if (h == null || h.size() < 2) continue;
            double now = h.get(h.size() - 1), prev = h.get(h.size() - 2);
            double wk = h.get(Math.max(0, h.size() - 6));
            mv.add(new Mv(id, now, (now / prev - 1) * 100, (now / wk - 1) * 100));
        }
        if (mv.isEmpty()) return;
        Mv best = Collections.max(mv, Comparator.comparingDouble(Mv::pct)), worst = Collections.min(mv, Comparator.comparingDouble(Mv::pct));
        StringBuilder sb = new StringBuilder();
        for (Mv m : mv) sb.append(String.format(Locale.ROOT, "%-5s $%.2f  %+.1f%%\n", StockData.ticker(m.id), m.price, m.pct));
        if (ev != null) sb.append("\nMarket event: ").append(ev.title());
        post(ow, "market", "Market report, day " + (day + 1) + ": " + coName(best.id) + " " + fmtPct(best.pct) + ", " + coName(worst.id) + " " + fmtPct(worst.pct),
                sb.toString().trim(), null, null, "", false, "report:" + day, 0);
        if (ev != null) post(ow, "market", ev.title(), "Lasts " + MarketEvents.LENGTH + " days. Check the Market app for the new prices.", null, null, "", false, "event:" + day, 0);
        for (Mv m : mv) {
            if (m.wk <= -10 || m.wk >= 14) {
                String k = "mv:" + m.id + ":" + (day / 4);
                if (has(NewsData.get(s), k)) continue;
                boolean down = m.wk < 0;
                post(ow, "market", coName(m.id) + " shares " + (down ? "crash " : "surge ") + Math.round(Math.abs(m.wk)) + "% in five days",
                        StockData.ticker(m.id) + " now trades at " + String.format(Locale.ROOT, "$%.2f", m.price) + ". " + (down ? "Investors are dumping the stock." : "Buyers are piling in."),
                        null, null, "", Math.abs(m.wk) >= 15, k, 0);
            }
        }
    }
    private static boolean has(NewsData d, String key) {
        for (int i = d.stories.size() - 1; i >= 0 && i >= d.stories.size() - 60; i--) if (key.equals(d.stories.get(i).key)) return true;
        return false;
    }
    private static String coName(String id) { var c = net.indcomplex.core.Companies.get(id); return c == null ? id : c.name().replace(" Distribution", "").replace(" Aluminum", ""); }
    private static String fmtPct(double p) { return String.format(Locale.ROOT, "%+.1f%%", p); }

    // ------------------------------------------------------------------ tablet entry

    public static void openTablet(ServerPlayer p) { NewsNet.open(p); }

    // ------------------------------------------------------------------ dev commands

    private static void commands(RegisterCommandsEvent e) {
        var post = Commands.literal("post").then(Commands.argument("kind", StringArgumentType.word())
                .then(Commands.argument("text", StringArgumentType.greedyString()).executes(c -> {
                    String k = StringArgumentType.getString(c, "kind");
                    ServerLevel l = c.getSource().getLevel();
                    var s = post(l, k, StringArgumentType.getString(c, "text"), "Posted from the console.", BlockPos.containing(c.getSource().getPosition()), null,
                            c.getSource().getTextName(), BIG_KINDS.contains(k), null, 0);
                    c.getSource().sendSuccess(() -> Component.literal("Posted story #" + (s == null ? "?" : s.id)), false);
                    return 1;
                })));
        var breaking = Commands.literal("breaking").then(Commands.argument("kind", StringArgumentType.word())
                .then(Commands.argument("text", StringArgumentType.greedyString()).executes(c -> {
                    post(c.getSource().getLevel(), StringArgumentType.getString(c, "kind"), StringArgumentType.getString(c, "text"), "", BlockPos.containing(c.getSource().getPosition()),
                            null, "", true, null, 0);
                    return 1;
                })));
        var list = Commands.literal("list").executes(c -> {
            NewsData d = NewsData.get(c.getSource().getServer());
            long now = c.getSource().getServer().overworld().getGameTime();
            int n = 0;
            for (int i = d.stories.size() - 1; i >= 0 && n < 25; i--, n++) {
                NewsData.Story s = d.stories.get(i);
                String line = "#" + s.id + " [" + s.kind + "] " + s.headline + "  (" + (now - s.time) / 1200 + " min ago" + (s.hasPos ? ", @" + s.x + " " + s.y + " " + s.z : "") + ")";
                c.getSource().sendSuccess(() -> Component.literal(line).withStyle(ChatFormatting.GRAY), false);
            }
            c.getSource().sendSuccess(() -> Component.literal(d.stories.size() + " stories kept."), false);
            return d.stories.size();
        });
        var demo = Commands.literal("demo").executes(c -> { demo(c.getSource().getLevel(), BlockPos.containing(c.getSource().getPosition())); return 1; });
        var tablet = Commands.literal("tablet").executes(c -> { openTablet(c.getSource().getPlayerOrException()); return 1; });
        var market = Commands.literal("market").executes(c -> {
            var sv = c.getSource().getServer(); var sd = StockData.get(sv);
            marketDay(sv, sd, Bank.day(sv), MarketEvents.startingOn(Bank.day(sv)));
            return 1;
        });
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2))
                .then(Commands.literal("news").then(post).then(breaking).then(list).then(demo).then(market)));
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(tablet));
    }

    private static void demo(ServerLevel l, BlockPos at) {
        String a = "ostrand", b = "ironhaven", c = "brinehold";
        String na = nationName(a), nb = nationName(b), nc = nationName(c);
        post(l, "heist", na + " National Bank robbed by Rook: $48,200 taken", "Raiders emptied vault shelves while the alarm rang. Police and guards are hunting the thief.", at.offset(40, 0, 25), a, "Rook", true, null, 48200);
        post(l, "war", nb + " declares war on " + nc, "Fighting is expected along the border. War contracts pay double.", at.offset(-120, 0, 60), b, "", true, null, 0);
        post(l, "contract", "Hartmann Machine Tools wins $120,000 turbine contract over Rook", "50x Turbine Blade for FDPA, winning bid $120,000.", null, null, "Rook", false, null, 120000);
        post(l, "market", "Steel shares crash 18% in five days", "KEYS now trades at $31.20. Investors are dumping the stock.", null, null, "", true, null, 0);
        post(l, "naval", nc + " frigate sunk by Rook", "The vessel went down after a naval engagement.", at.offset(200, 0, -150), c, "Rook", false, null, 0);
        post(l, "oil", "Fuel prices climb 12% as refinery runs dry", "Pump prices follow crude upward.", at.offset(-60, 0, -90), null, "", false, null, 0);
        post(l, "police", "Helicopter chase ends in arrest downtown", "Officers cornered the suspect near the plaza after a ten minute pursuit.", at.offset(10, 0, 70), null, "", false, null, 0);
        post(l, "rail", "Freight train derailed near " + na + " junction", "No injuries reported. Cargo is scattered along the track.", at.offset(-200, 0, 130), a, "", false, null, 0);
        post(l, "space", "Rook puts a Recon Satellite into orbit", "A rocket reached orbit and released its payload.", at.offset(0, 0, -30), null, "Rook", true, null, 0);
        post(l, "town", "Rook hits the $18,400 jackpot at the Golden Spindle", "Bells rang across the casino floor.", at.offset(-205, 0, 0), null, "Rook", false, null, 18400);
        post(l, "military", nb + " APC stolen by Rook", "A military APC was hotwired and driven off its base.", at.offset(90, 0, 140), b, "Rook", false, null, 0);
        post(l, "crime", "Cash truck hit on the coast road", "Guards fired back; the raiders escaped.", at.offset(-30, 0, 160), null, "", false, null, 0);
        post(l, "traffic", "Supply convoy ambushed on the " + na + " highway", "The war effort is short of fuel.", at.offset(130, 0, -70), a, "", false, null, 0);
    }
}
