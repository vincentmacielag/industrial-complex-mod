/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.townlife;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.*;

/** What each resident says and sells. */
public final class Dialogue {
    private Dialogue() {}

    public static String roleTitle(String r) {
        return switch (r) {
            case "gossip" -> "Gossip"; case "informant" -> "Informant"; case "trader" -> "Trader"; case "buyer" -> "Buyer";
            case "bartender" -> "Bartender"; case "clerk" -> "Shop clerk"; case "car_salesman" -> "Car salesman"; case "fixer" -> "Fixer"; case "fence" -> "Fence"; case "launderer" -> "Launderer";
            case "dealer" -> "Dealer"; case "smuggler" -> "Smuggler"; case "enforcer" -> "Enforcer"; case "lookout" -> "Lookout"; case "thug" -> "Armed guard";
            default -> "Resident";
        };
    }

    static final Map<String, String[]> NATION = Map.of(
            "ostrand", new String[]{"Ostrand never sleeps; the furnaces see to that.", "They say Ostrand steel built half the continent. The other half is jealous."},
            "valemont", new String[]{"Valemont keeps its harbour clean and its books cleaner.", "White walls, blue roofs, long memories. That's Valemont."},
            "red_mesa", new String[]{"Red Mesa is dry country. Keep your canteen and your opinions to yourself.", "The mesa glows at dusk. Pretty, until you're lost in it."},
            "verdant", new String[]{"Verdant folk can hear the canopy think.", "Everything in Verdant grows back. Including grudges."},
            "ironhaven", new String[]{"Ironhaven's foundries pay in iron and ask nothing in return. Mostly.", "Ironhaven stands. That's the whole motto."},
            "brinehold", new String[]{"Brinehold lives off the tide, the salt and the toll.", "Don't cross Brinehold's harbour master. He remembers faces and tonnage."},
            "saltmarsh", new String[]{"Saltmarsh is mud with ambition.", "In Saltmarsh the road is wherever the planks are."});

    public static String flavor(ServerPlayer p, TownNpc n) {
        ServerLevel lv = p.serverLevel();
        Random r = new Random(n.getId() * 31L + lv.getDayTime() / 6000);
        List<String> pool = new ArrayList<>(Lines.GENERIC);
        String style = District.biomeStyle(lv, n.blockPosition());
        pool.addAll(switch (style) { case "desert" -> Lines.DESERT; case "snow" -> Lines.SNOW; case "jungle" -> Lines.JUNGLE; case "swamp" -> Lines.SWAMP; case "coast" -> Lines.COAST; case "mesa" -> Lines.MESA; default -> Lines.TEMPERATE; });
        String nat = n.nationId();
        if (!NATION.containsKey(nat) && net.indcomplex.factions.NewNations.lines(nat) != null) { String[] nl = net.indcomplex.factions.NewNations.lines(nat); for (String s : nl) pool.add(s); pool.add(nl[0]); }
        if (NATION.containsKey(nat)) { for (String s : NATION.get(nat)) pool.add(s); pool.add(NATION.get(nat)[0]); }
        if (nat.equals("brinehold")) pool.addAll(Lines.BRINE);
        if (nat.equals("ostrand") || nat.equals("ironhaven")) pool.addAll(Lines.INDUSTRIAL);
        long t = lv.getDayTime() % 24000;
        if (lv.isThundering()) pool.addAll(Lines.STORM); else if (lv.isRaining()) pool.addAll(Lines.RAIN);
        if (t >= 13000 && t < 23000) pool.addAll(Lines.NIGHT); else if (t < 1500 || t >= 23000) pool.addAll(Lines.DAWN);
        if (n.role().equals("bartender") || n.group.equals("bar")) pool.addAll(Lines.BAR);
        if (Hooks.isWanted.is(p)) { pool.addAll(Lines.WANTED); pool.addAll(Lines.WANTED); }
        if (!nat.isEmpty()) { int st = Hooks.standing.get(p, nat); if (st > 30) pool.addAll(Lines.LIKED); else if (st < -30) pool.addAll(Lines.DISLIKED); }
        return pool.get(r.nextInt(pool.size()));
    }

    // ------------------------------------------------------------------ entry
    public static void start(ServerPlayer p, TownNpc n) {
        String role = n.role();
        if (role.equals("car_salesman")) { net.indcomplex.cars.CarDealer.talk(p, n); return; }   // car dealers: buy menu, not the fence
        if (Ledger.isLedgerRole(role)) { Ledger.talk(p, n); return; }
        if (TownNpc.ARMED.contains(role)) return;
        if ((role.equals("trader") || role.equals("buyer")) && !net.indcomplex.routines.Hours.isOpen(p.serverLevel(), "shop")) { net.indcomplex.routines.Hours.sayClosed(p, n.npcName()); return; }
        Talk.open(p, n.getId(), n.npcName(), roleTitle(role), main(p, n));
    }

    static Talk.Page main(ServerPlayer p, TownNpc n) {
        String role = n.role();
        Random r = new Random(n.getId() * 7L + net.indcomplex.core.Days.of(p.serverLevel()));
        switch (role) {
            case "gossip", "bartender": {
                Talk.Page pg = new Talk.Page(pick(r, Lines.GOSSIP, role.equals("bartender") ? Lines.BAR : Lines.GENERIC) );
                pg.add("Any more rumors?", pl -> Talk.next(pl, gossipPage(pl, n)));
                pg.add("Goodbye", Talk::close);
                return pg;
            }
            case "informant": return informant(p, n, r);
            case "trader": return trader(p, n, r);
            case "buyer": return buyer(p, n, r);
            default: {
                Talk.Page pg = new Talk.Page(flavor(p, n));
                pg.add("Anything else going on?", pl -> Talk.next(pl, new Talk.Page(flavor(pl, n)).add("Goodbye", Talk::close)));
                pg.add("Goodbye", Talk::close);
                return pg;
            }
        }
    }
    static String pick(Random r, List<String> a, List<String> b) { return r.nextBoolean() ? a.get(r.nextInt(a.size())) : b.get(r.nextInt(b.size())); }

    static Talk.Page gossipPage(ServerPlayer p, TownNpc n) {
        List<Hooks.Rumor> free = new ArrayList<>();
        for (Hooks.RumorSource s : Hooks.rumorSources) { try { for (Hooks.Rumor ru : s.rumors(p.serverLevel(), n.blockPosition(), p)) if (ru.price() == 0) free.add(ru); } catch (Exception ignored) { } }
        String txt = free.isEmpty() ? Lines.GOSSIP.get(p.getRandom().nextInt(Lines.GOSSIP.size())) : free.get(p.getRandom().nextInt(free.size())).text();
        return new Talk.Page(txt).add("Thanks", Talk::close);
    }

    // ------------------------------------------------------------------ informant
    static Talk.Page informant(ServerPlayer p, TownNpc n, Random r) {
        Talk.Page pg = new Talk.Page(Lines.INFORMANT_INTRO.get(r.nextInt(Lines.INFORMANT_INTRO.size())) + " I can sell you a lead, with a note that points the way.");
        List<Hooks.Rumor> offers = new ArrayList<>();
        for (Hooks.RumorSource s : Hooks.rumorSources) { try { for (Hooks.Rumor ru : s.rumors(p.serverLevel(), n.blockPosition(), p)) if (ru.target() != null && ru.price() > 0) offers.add(ru); } catch (Exception ignored) { } }
        Collections.shuffle(offers, new Random(n.getId() * 13L + net.indcomplex.core.Days.of(p.serverLevel())));
        for (int i = 0; i < Math.min(3, offers.size()); i++) {
            Hooks.Rumor ru = offers.get(i);
            int price = Math.max(100, Math.min(2000, ru.price()));
            String lbl = shorten(ru.text(), 52) + " ($" + price + ")";
            pg.add(lbl, pl -> {
                if (!Hooks.charge.charge(pl, price, "rumor")) { Talk.next(pl, new Talk.Page("Come back when you can cover it. I don't do credit.").add("Fine", Talk::close)); return; }
                ItemStack note = Residents.TipNote.make(shorten(ru.text(), 120), ru.target().getX(), ru.target().getZ());
                if (!pl.getInventory().add(note)) pl.drop(note, false);
                if (ru.text().contains("Ledger")) Ledger.learnNearest(pl, ru.target());
                Talk.next(pl, new Talk.Page(ru.text() + "  (Hold the tip note: it points the way.)").add("Thanks", Talk::close));
            });
        }
        if (offers.isEmpty()) pg.add("Nothing to sell today?", pl -> Talk.next(pl, new Talk.Page("Nothing worth money. Check back tomorrow.").add("OK", Talk::close)));
        pg.add("Free gossip, then", pl -> Talk.next(pl, gossipPage(pl, n)));
        pg.add("Goodbye", Talk::close);
        return pg;
    }
    static String shorten(String s, int n) { return s.length() <= n ? s : s.substring(0, n - 1) + "\u2026"; }

    // ------------------------------------------------------------------ trader
    record Offer(Item item, int count, int price) {}
    static List<Offer> offers(long day, int id) {
        Item[] pool = {Items.BREAD, Items.COAL, Items.IRON_INGOT, Items.GLASS, Items.BRICKS, Items.COPPER_INGOT, Items.OAK_PLANKS, Items.LANTERN, Items.BARREL, Items.CHAIN, Items.IRON_BARS, Items.SMOOTH_STONE, Items.WHITE_CONCRETE, Items.REDSTONE, Items.BUCKET, Items.SHEARS};
        int[] count = {12, 16, 8, 16, 24, 8, 32, 4, 2, 8, 12, 24, 24, 12, 1, 1}, price = {18, 24, 55, 20, 36, 40, 22, 30, 24, 28, 36, 30, 30, 26, 40, 30};
        Random r = new Random(day * 977 + id);
        List<Offer> out = new ArrayList<>(); Set<Integer> used = new HashSet<>();
        while (out.size() < 4) { int i = r.nextInt(pool.length); if (!used.add(i)) continue; out.add(new Offer(pool[i], count[i], (int) (price[i] * (0.85 + r.nextDouble() * 0.4)))); }
        return out;
    }
    static Talk.Page trader(ServerPlayer p, TownNpc n, Random r) {
        Talk.Page pg = new Talk.Page(Lines.TRADER_INTRO.get(r.nextInt(Lines.TRADER_INTRO.size())));
        for (Offer o : offers(net.indcomplex.core.Days.of(p.serverLevel()), n.getId())) {
            pg.add(o.count + " x " + new ItemStack(o.item).getHoverName().getString() + "  $" + o.price, pl -> {
                if (!Hooks.charge.charge(pl, o.price, "trader")) { pl.displayClientMessage(Component.literal("Not enough money."), true); Talk.next(pl, main(pl, n)); return; }
                ItemStack st = new ItemStack(o.item, o.count);
                if (!pl.getInventory().add(st)) pl.drop(st, false);
                Talk.next(pl, new Talk.Page("Pleasure doing business.").add("More", x -> Talk.next(x, main(x, n))).add("Goodbye", Talk::close));
            });
        }
        pg.add("Goodbye", Talk::close);
        return pg;
    }

    // ------------------------------------------------------------------ buyer
    static Talk.Page buyer(ServerPlayer p, TownNpc n, Random r) {
        int kind = Math.floorMod(n.getId(), 3);
        String what = kind == 0 ? "builder: bricks, concrete, planks, glass" : kind == 1 ? "farmer: crops, hoes, shovels, axes" : "collector: machined parts and gears";
        Talk.Page pg = new Talk.Page(Lines.BUYER_INTRO.get(r.nextInt(Lines.BUYER_INTRO.size())) + " (I'm a " + what + ".)");
        pg.add("Sell everything you buy", pl -> {
            long total = 0; int count = 0;
            for (int i = 0; i < pl.getInventory().getContainerSize(); i++) {
                ItemStack st = pl.getInventory().getItem(i);
                int v = net.indcomplex.economy.PriceRules.capped(st, value(kind, st));
                if (v > 0) { total += (long) v * st.getCount(); count += st.getCount(); pl.getInventory().setItem(i, ItemStack.EMPTY); }
            }
            if (total <= 0) Talk.next(pl, new Talk.Page("You've got nothing I want.").add("OK", Talk::close));
            else { Hooks.deposit.deposit(pl, total, "buyer"); Talk.next(pl, new Talk.Page("Took " + count + " items for $" + total + ". Deposited to your account.").add("Thanks", Talk::close)); }
        });
        pg.add("What do you pay?", pl -> Talk.next(pl, new Talk.Page(priceList(kind)).add("Back", x -> Talk.next(x, buyer(x, n, r))).add("Goodbye", Talk::close)));
        pg.add("Goodbye", Talk::close);
        return pg;
    }
    static String priceList(int kind) {
        return kind == 0 ? "Bricks $3, stone bricks $2, concrete $4, planks $1, glass $3 each." : kind == 1 ? "Wheat $2, carrots/potatoes $2, hoes $18, axes $25, shovels $15." : "Anything called a part, gear, shaft, bracket or plate from the shops: $20 to $60 each.";
    }
    static int value(int kind, ItemStack st) {
        if (st.isEmpty()) return 0;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(st.getItem());
        String path = id.getPath();
        if (kind == 0) {
            if (path.equals("bricks") || path.equals("brick")) return 3;
            if (path.contains("stone_bricks")) return 2;
            if (path.endsWith("_concrete")) return 4;
            if (path.endsWith("_planks")) return 1;
            if (path.equals("glass")) return 3;
        } else if (kind == 1) {
            if (path.equals("wheat") || path.equals("carrot") || path.equals("potato")) return 2;
            if (path.endsWith("_hoe")) return 18; if (path.endsWith("_axe")) return 25; if (path.endsWith("_shovel")) return 15;
        } else if (id.getNamespace().equals("indcomplex")) {
            if (path.contains("part") || path.contains("gear") || path.contains("shaft") || path.contains("bracket") || path.contains("plate")) return 20 + Math.floorMod(path.hashCode(), 41);
        }
        return 0;
    }
}
