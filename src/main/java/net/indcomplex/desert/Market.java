/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.desert;

import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Shops;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/** The open black market: six trader companies, in person only, cheap, small daily stock, and a fence that pays well for stolen goods. */
final class Market {
    private Market() {}
    static final long PAPERS_PRICE = 3000, GIFT_PRICE = 500;
    static volatile MinecraftServer server;
    static final Map<String, String> NAMES = new LinkedHashMap<>();   // company id -> display name
    /** company -> item id -> daily stock */
    static final Map<String, Map<String, Integer>> STOCK = new LinkedHashMap<>();
    static final Set<String> STOLEN = new HashSet<>(Arrays.asList(
        "indcomplex:contraband_crate", "indcomplex:gold_bar", "indcomplex:bearer_bond", "indcomplex:cash_bundle",
        "minecraft:gold_ingot", "minecraft:gold_block", "minecraft:diamond", "minecraft:emerald", "minecraft:netherite_ingot", "minecraft:diamond_block", "minecraft:emerald_block",
        "indcomplex:ring", "indcomplex:necklace", "indcomplex:watch", "indcomplex:gem", "indcomplex:phone", "indcomplex:laptop", "indcomplex:tablet", "indcomplex:gps_unit", "indcomplex:datalink_radio"));

    private static void co(String id, String name, String skin, String sells) {
        Companies.register(id, name, Companies.Kind.TRADER, skin, sells);
        NAMES.put(id, name); Shops.IN_PERSON_ONLY.add(id);
    }
    private static void stock(String comp, String item, int n, long price, String cat) {
        STOCK.computeIfAbsent(comp, k -> new LinkedHashMap<>()).put("indcomplex:" + item, n);
        Shops.price("indcomplex:" + item, price, cat);
    }
    private static void vstock(String comp, String item, int n, long price, String cat) {
        STOCK.computeIfAbsent(comp, k -> new LinkedHashMap<>()).put("minecraft:" + item, n);
        Shops.price("minecraft:" + item, price, cat);
    }

    static int h(String item, long day, int salt) { return (item.hashCode() * 31 + (int) day * 7919 + salt * 104729) & 0x7fffffff; }

    static void init() {
        co("dust_arms", "Rasco Guns & Rounds", "trader_arms", "rifles, pistols, ammo - cheap, no questions");
        co("dust_heavy", "Hollis Heavy Goods", "trader_blaster", "launchers, rockets, grenades, explosives");
        co("dust_fence", "Kessa Pawn - No Questions", "trader_smuggler", "buys stolen goods at a better rate than any pawn shop");
        co("dust_papers", "Wick Papers", "trader_dealer", "forged papers: a clean slate with the law");
        co("dust_garage", "Brother Dov Garage", "trader_trucker", "fuel, tools, vehicle parts");
        co("dust_tea", "Mama Dree Tea & Bread", "trader_desert", "bread, tea, hot food");
        co("dust_elder", "Village elder", "trader_desert", "the one who speaks for the place");
        Shops.IN_PERSON_ONLY.add("dust_elder");
        co("dust_folk", "Local resident", "trader_desert", "ordinary people of the place");
        String[] guns = {"service_pistol:450", "heavy_revolver:700", "smg:900", "carbine:1100", "assault_rifle:1600", "battle_rifle:1800", "marksman_rifle:2200", "bolt_sniper:2600", "shotgun:800", "light_machine_gun:3200"};
        for (String g : guns) { String[] p = g.split(":"); stock("dust_arms", p[0], 2, Long.parseLong(p[1]), "weapons"); }
        stock("dust_arms", "rail_rifle", 1, 5200, "weapons");
        stock("dust_arms", "bullpup_rifle", 1, 2100, "weapons"); stock("dust_arms", "combat_shotgun", 1, 1700, "weapons"); stock("dust_arms", "bmg_ammo", 30, 14, "ammo");
        stock("dust_arms", "pistol_ammo", 60, 3, "ammo"); stock("dust_arms", "rifle_ammo", 60, 4, "ammo"); stock("dust_arms", "magnum_ammo", 40, 6, "ammo"); stock("dust_arms", "sniper_ammo", 24, 8, "ammo"); stock("dust_arms", "shotgun_shells", 40, 5, "ammo");
        for (String a : new String[]{"suppressor:600", "extended_mag:300", "scope_4x:450", "scope_8x:700", "holo_sight:350", "red_dot_sight:250", "vertical_grip:150", "compensator:300"}) { String[] p = a.split(":"); stock("dust_arms", p[0], 2, Long.parseLong(p[1]), "weapons"); }
        stock("dust_heavy", "rpg_launcher", 1, 3000, "weapons"); stock("dust_heavy", "missile_launcher", 1, 6500, "weapons");
        stock("dust_heavy", "rpg_rocket", 6, 350, "ammo"); stock("dust_heavy", "frag_grenade", 12, 120, "ammo"); stock("dust_heavy", "explosive_charge", 6, 400, "ammo"); stock("dust_heavy", "breaching_charge", 4, 650, "ammo");
        stock("dust_heavy", "cannon_shell", 4, 500, "ammo"); stock("dust_heavy", "rail_slug", 6, 600, "ammo"); vstock("dust_heavy", "tnt", 8, 90, "explosives");
        stock("dust_garage", "jerrycan", 6, 18, "fuel"); stock("dust_garage", "wrench", 3, 60, "tools"); stock("dust_garage", "lockpick", 4, 80, "tools"); stock("dust_garage", "bolt_cutters", 2, 220, "tools");
        stock("dust_garage", "vehicle_engine", 1, 2400, "vehicle"); stock("dust_garage", "track_drive_kit", 1, 3500, "vehicle"); stock("dust_garage", "fuel_pump", 1, 900, "vehicle");
        vstock("dust_tea", "bread", 30, 6, "food"); vstock("dust_tea", "baked_potato", 20, 5, "food"); vstock("dust_tea", "cooked_mutton", 20, 12, "food"); vstock("dust_tea", "cooked_chicken", 20, 10, "food");
        vstock("dust_tea", "pumpkin_pie", 10, 14, "food"); vstock("dust_tea", "honey_bottle", 8, 20, "food"); vstock("dust_tea", "golden_apple", 2, 140, "food");

        for (var ent : STOCK.entrySet()) {
            String comp = ent.getKey(); Map<String, Integer> items = ent.getValue();
            Shops.SELLERS.put(comp, (item, day) -> {
                Integer cap = items.get(item);
                if (cap == null) return 0;
                if (!open(day)) return 0;
                // today's range: about 60% of the shelf, each at 55-80% of the legal price
                if (!comp.equals("dust_tea") && h(item, day, 1) % 100 >= 62) return 0;
                if (!Shops.FULL_SHELF.get() && left(comp, item, cap, day) <= 0) return 0;
                double f = 0.55 + (h(item, day, 2) % 26) / 100.0;
                if (comp.equals("dust_tea")) f = 0.8 + (h(item, day, 2) % 15) / 100.0;
                return f;
            });
        }
        // The fence pays more than a pawn shop for stolen things; takes guns at ordinary rate.
        Shops.BUYERS.put("dust_fence", (item, day) -> {
            if (!open(day)) return 0;
            if (STOLEN.contains(item)) return 1.40 + (h(item, day, 3) % 11) / 100.0;
            String p = item.substring(item.indexOf(':') + 1);
            if (item.startsWith("indcomplex:") && (p.endsWith("_rifle") || p.endsWith("pistol") || p.equals("smg") || p.equals("carbine") || p.equals("shotgun") || p.equals("heavy_revolver"))) return 0.85;
            return 0;
        });
        Shops.BUYERS.put("dust_arms", (item, day) -> {   // buys back its own kind of goods, low
            if (!item.startsWith("indcomplex:")) return 0;
            String p = item.substring(item.indexOf(':') + 1);
            return (p.endsWith("_ammo") || p.endsWith("_shells")) ? 0.5 : 0;
        });
        // services: refuse when hostile or during a raid, else open the shop; the papers dealer and the elder have their own talk
        for (String c : NAMES.keySet()) {
            Hooks.services.put(c, pl -> {
                if (c.equals("dust_folk")) { folk(pl); return; }
                if (!allowed(pl, c)) return;
                switch (c) {
                    case "dust_papers" -> papers(pl);
                    case "dust_elder" -> elder(pl);
                    default -> Hooks.openMarket.open(pl, c, true);
                }
            });
        }
        // count what the stalls hand over, to run the daily stock down
        Hooks.Deliver prev = Hooks.deliver;
        Hooks.deliver = (p, stacks, from) -> {
            try {
                if (from != null) for (var e : NAMES.entrySet()) if (from.equals(e.getValue()) || from.equals(e.getKey())) record(e.getKey(), stacks);
            } catch (Exception ignored) {}
            prev.deliver(p, stacks, from);
        };
    }

    static boolean open(long day) { return true; }   // closing is done by removing the traders; their companies stay listed

    static void roll(MinecraftServer s, long day) {
        DesertData d = DesertData.get(s);
        if (d.soldDay != day) { d.soldDay = day; d.sold.clear(); d.setDirty(); }
    }
    static int left(String comp, String item, int cap, long day) {
        MinecraftServer s = server; if (s == null) return cap;
        DesertData d = DesertData.get(s); roll(s, day);
        return Math.max(0, cap - d.sold.getOrDefault(comp + "|" + item, 0));
    }
    static void record(String comp, List<ItemStack> stacks) {
        MinecraftServer s = server; if (s == null) return;
        DesertData d = DesertData.get(s); roll(s, net.indcomplex.core.Days.of(s.overworld()));
        for (ItemStack is : stacks) {
            String id = BuiltInRegistries.ITEM.getKey(is.getItem()).toString();
            Map<String, Integer> m = STOCK.get(comp);
            if (m != null && m.containsKey(id)) d.sold.merge(comp + "|" + id, is.getCount(), Integer::sum);
        }
        d.setDirty();
    }

    /** May this player deal at the stall they stand at? */
    static boolean allowed(ServerPlayer pl, String company) {
        MinecraftServer s = pl.server; DesertData d = DesertData.get(s);
        DesertData.Site site = Desert.nearest(d, pl, 140);
        if (site != null && site.state == 2 && !company.equals("dust_tea")) { msg(pl, "\"Not now! Soldiers are here.\""); return false; }
        if (Temper.hostile(pl)) { msg(pl, "\"We don't deal with you. Walk away.\""); return false; }
        return true;
    }
    static void msg(ServerPlayer pl, String t) { pl.sendSystemMessage(Component.literal(t).withStyle(ChatFormatting.GOLD)); }

    static void papers(ServerPlayer pl) {
        pl.sendSystemMessage(Component.literal("Wick: \"A clean slate with the law costs $" + PAPERS_PRICE + ". New papers, new name.\" ").withStyle(ChatFormatting.GOLD)
            .append(Component.literal("[Buy papers]").setStyle(Style.EMPTY.withColor(ChatFormatting.GREEN).withBold(true).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/indcdesert papers")))));
    }
    static final String[] FOLK = {"Fewer buyers since the soldiers came. Mind the stalls on the left; they are honest.", "My well is the oldest here. Take water if you are thirsty.",
        "The fighters mean well, but they shoot first. Keep your hands where they can see them.", "If soldiers come, get inside and shut the door. It is over quickly.",
        "Tea is at the house with the green door. Mama Dree does not ask questions.", "Prices go up and down with the day. Come early.", "My goats got out again. Have you seen them?",
        "The harvest was thin, but we eat. Hello, stranger."};
    static void folk(ServerPlayer pl) { msg(pl, FOLK[pl.getRandom().nextInt(FOLK.length)]); }
    static void elder(ServerPlayer pl) {
        pl.sendSystemMessage(Component.literal("Elder: \"Trouble finds us. A gift of $" + GIFT_PRICE + " buys you some peace here, and helping us when soldiers come buys more.\" ").withStyle(ChatFormatting.GOLD)
            .append(Component.literal("[Give $" + GIFT_PRICE + "]").setStyle(Style.EMPTY.withColor(ChatFormatting.GREEN).withBold(true).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/indcdesert gift")))));
    }
    static void buyPapers(ServerPlayer pl) {
        DesertData.Site site = Desert.nearest(DesertData.get(pl.server), pl, 12);
        if (site == null) { msg(pl, "Find Wick's stall first."); return; }
        if (!allowed(pl, "dust_papers")) return;
        if (!Hooks.charge.charge(pl, PAPERS_PRICE, "Forged papers")) { msg(pl, "Wick: \"Come back with $" + PAPERS_PRICE + ".\""); return; }
        Hooks.clearWanted.accept(pl);
        msg(pl, "Wick slides you papers. The law has lost your file.");
    }
    static void gift(ServerPlayer pl) {
        DesertData.Site site = Desert.nearest(DesertData.get(pl.server), pl, 30);
        if (site == null) { msg(pl, "Find the elder first."); return; }
        if (!Hooks.charge.charge(pl, GIFT_PRICE, "Gift to the elder")) { msg(pl, "Elder: \"Come back with $" + GIFT_PRICE + ", friend.\""); return; }
        Temper.peace(pl, 36000L, "The elder takes your gift. You are a guest here for a while.");
    }
}
