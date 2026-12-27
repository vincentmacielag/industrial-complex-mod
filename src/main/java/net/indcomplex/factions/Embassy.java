/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.factions;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Prices;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

public final class Embassy {
    private Embassy() {}

    public static final int NEED = 60, KEEP = 0;
    /** Standing points the envoy can give per nation and game day (deals, parts, agreement, favour bonus). */
    static final int ENV_CAP = 10, PART_CAP = 4, GIFT_MAX = 2, AGR_DAYS = 5;

    // ------------------------------------------------------------------ data
    static final class Emb extends SavedData {
        CompoundTag r = new CompoundTag();
        static Emb get(MinecraftServer s) { return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Emb::new, Emb::load, null), "indcomplex_embassy"); }
        static Emb load(CompoundTag t, HolderLookup.Provider p) { Emb e = new Emb(); e.r = t.copy(); return e; }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider p) { for (String k : r.getAllKeys()) t.put(k, r.get(k).copy()); return t; }
        CompoundTag sec(String k) { if (!r.contains(k, Tag.TAG_COMPOUND)) r.put(k, new CompoundTag()); return r.getCompound(k); }
    }
    private static Emb emb(ServerPlayer p) { return Emb.get(p.server); }
    private static long day(ServerPlayer p) { return net.indcomplex.core.Days.of(p.serverLevel()); }
    private static String key(ServerPlayer p, String nation) { return p.getUUID() + "|" + nation; }

    // ------------------------------------------------------------------ citizenship
    private static final Map<String, Integer> PRICE = Map.of("red_mesa", 40000, "saltmarsh", 45000, "brinehold", 50000, "verdant", 60000, "kaldera", 70000,
            "tarnfell", 80000, "ostrand", 90000, "ironhaven", 100000, "sunreach", 120000, "valemont", 140000);
    public static int price(String nation) { return PRICE.getOrDefault(nation, 75000); }

    public static String citizenOf(ServerPlayer p) { return emb(p).sec("cit").getString(p.getUUID().toString()); }
    public static boolean isCitizen(ServerPlayer p, String nation) { return nation != null && nation.equals(citizenOf(p)); }
    /** Quartermaster contract pay for citizens: +10 %. */
    static double payMul(ServerPlayer p, String nation) { return isCitizen(p, nation) ? 1.10 : 1.0; }
    /** Nation shops (company id = nation or nation_shop) sell 8 % cheaper to their citizens. */
    public static double shopMul(ServerPlayer p, String company) {
        String c = citizenOf(p);
        return !c.isEmpty() && company != null && (company.equals(c) || company.startsWith(c + "_")) ? 0.92 : 1.0;
    }
    /** Gun licence price for this player: 40 % off at home. */
    public static long licencePrice(ServerPlayer p, String nation, long base) { return isCitizen(p, nation) ? Math.round(base * 0.6) : base; }
    /** Police stay angry a third as long at home. */
    static long provokeTicks(ServerPlayer p, String nation, long ticks) { return isCitizen(p, nation) ? ticks / 3 : ticks; }

    static List<String> perks(String nation) {
        return List.of("Their shops: 8% cheaper (in person).", "Gun licences from them: 40% off, apply anywhere.", "Guards forgive you three times faster.",
                "Quartermaster contracts pay +10%, plus citizen-only jobs.", "Cost: you lose 10 standing with each of their rivals.");
    }

    private static String buyCitizen(ServerPlayer p, String nation) {
        Nation n = Nation.get(nation); FactionData d = Factions.data(p.server);
        if (isCitizen(p, nation)) return "You are already a citizen of " + n.name() + ".";
        int st = d.getStanding(p.getUUID(), nation);
        if (st < NEED) return "They want standing " + NEED + "+ before they grant papers (you have " + st + ").";
        if (Hooks.isWanted.is(p)) return "They will not issue papers to a wanted person.";
        if (Factions.provokedPublic(p, nation)) return "Their guards are angry at you. Wait.";
        int price = price(nation);
        if (!Hooks.charge.charge(p, price, "Citizenship - " + n.name())) return "Citizenship costs $" + price + ".";
        String old = citizenOf(p);
        emb(p).sec("cit").putString(p.getUUID().toString(), nation); emb(p).sec("since").putLong(p.getUUID().toString(), day(p)); emb(p).setDirty();
        for (String rv : n.rivals()) Factions.addStanding(p, rv, -10, "Became a citizen of " + n.name());
        return "You are now a citizen of " + n.name() + "." + (old.isEmpty() ? "" : " Your " + Nation.get(old).name() + " papers are void.");
    }
    private static String renounce(ServerPlayer p, String nation) {
        if (!isCitizen(p, nation)) return "You are not a citizen here.";
        emb(p).sec("cit").remove(p.getUUID().toString()); emb(p).setDirty();
        return "You gave up your " + Nation.get(nation).name() + " papers. No refund.";
    }

    // ------------------------------------------------------------------ daily limits
    private static int used(ServerPlayer p, String nation, String bucket) {
        long[] a = emb(p).sec("lim").getLongArray(key(p, nation) + "|" + bucket);
        return a.length == 2 && a[0] == day(p) ? (int) a[1] : 0;
    }
    private static void use(ServerPlayer p, String nation, String bucket, int n) {
        emb(p).sec("lim").putLongArray(key(p, nation) + "|" + bucket, new long[]{day(p), used(p, nation, bucket) + n}); emb(p).setDirty();
    }
    /** Envoy standing, clamped to what is left of today's cap. Returns what was really given. */
    static int gain(ServerPlayer p, String nation, int pts, String why) {
        int g = Math.min(pts, ENV_CAP - used(p, nation, "env"));
        if (g <= 0) return 0;
        use(p, nation, "env", g);
        Factions.addStanding(p, nation, g, why);
        return g;
    }
    static int giftsLeft(ServerPlayer p, String nation) { return GIFT_MAX - used(p, nation, "gift"); }
    static void giftUsed(ServerPlayer p, String nation) { use(p, nation, "gift", 1); }

    // ------------------------------------------------------------------ envoy: supply agreement
    private static CompoundTag agr(ServerPlayer p, String nation) { CompoundTag s = emb(p).sec("agr"); String k = key(p, nation); return s.contains(k) ? s.getCompound(k) : null; }

    /** Close the days that are over: a day with less than the quota is a miss (-4 standing, two misses end it). */
    /** Persons with a running supply agreement. manage.AwayClock moves its days on while they are away. */
    public static java.util.Set<java.util.UUID> signed(net.minecraft.server.MinecraftServer s) {
        java.util.Set<java.util.UUID> out = new java.util.HashSet<>();
        for (String k : Emb.get(s).sec("agr").getAllKeys()) out.add(java.util.UUID.fromString(k.substring(0, k.indexOf('|'))));
        return out;
    }

    public static int count(net.minecraft.server.MinecraftServer s, java.util.UUID who) {
        return (int) Emb.get(s).sec("agr").getAllKeys().stream().filter(k -> k.startsWith(who + "|")).count();
    }

    public static void later(net.minecraft.server.MinecraftServer s, java.util.UUID who, long days) {
        CompoundTag sec = Emb.get(s).sec("agr");
        for (String k : sec.getAllKeys()) if (k.startsWith(who + "|")) { CompoundTag a = sec.getCompound(k); a.putLong("start", a.getLong("start") + days); }
        Emb.get(s).setDirty();
    }

    /** First start with this version: the running day of each agreement is today, nothing is already missed. */
    public static void fresh(net.minecraft.server.MinecraftServer s, java.util.UUID who, long today) {
        CompoundTag sec = Emb.get(s).sec("agr");
        for (String k : sec.getAllKeys()) if (k.startsWith(who + "|")) { CompoundTag a = sec.getCompound(k); a.putLong("start", Math.max(a.getLong("start"), today - a.getInt("done"))); }
        Emb.get(s).setDirty();
    }

    public static void closeDays(ServerPlayer p) { sync(p); }

    static void sync(ServerPlayer p) {
        CompoundTag s = emb(p).sec("agr"); long today = day(p);
        for (String k : new ArrayList<>(s.getAllKeys())) {
            if (!k.startsWith(p.getUUID() + "|")) continue;
            CompoundTag a = s.getCompound(k); String nation = k.substring(k.indexOf('|') + 1);
            Nation n = Nation.get(nation); if (n == null) { s.remove(k); continue; }
            int days = a.getInt("days"), per = a.getInt("per");
            while (a.getInt("done") < days && a.getLong("start") + a.getInt("done") < today) {
                boolean ok = a.getInt("cur") >= per;
                if (!ok) {
                    a.putInt("miss", a.getInt("miss") + 1);
                    Factions.addStanding(p, nation, -4, "Missed a supply delivery");
                    p.sendSystemMessage(Component.literal("[" + n.name() + "] Missed delivery on the supply agreement (" + a.getInt("miss") + "/2).").withStyle(ChatFormatting.RED));
                    if (a.getInt("miss") >= 2) { Factions.addStanding(p, nation, -4, "Supply agreement broken"); s.remove(k); p.sendSystemMessage(Component.literal("[" + n.name() + "] The supply agreement is cancelled.").withStyle(ChatFormatting.RED)); break; }
                }
                a.putInt("done", a.getInt("done") + 1); a.putInt("cur", 0); a.putBoolean("cred", false);
                if (a.getInt("done") >= days) {
                    if (a.getInt("miss") == 0) {
                        long bonus = Math.round(days * per * bonusEach(a.getString("item"), a.getBoolean("capped"), p));
                        Hooks.deposit.deposit(p, bonus, "Supply agreement finished: " + n.name());
                        Factions.addStanding(p, nation, 8, "Supply agreement finished");
                        p.sendSystemMessage(Component.literal("[" + n.name() + "] Supply agreement finished: bonus $" + bonus + ", standing +8.").withStyle(ChatFormatting.GREEN));
                    } else p.sendSystemMessage(Component.literal("[" + n.name() + "] Supply agreement ended with a miss: no bonus.").withStyle(ChatFormatting.YELLOW));
                    s.remove(k); break;
                }
            }
        }
        emb(p).setDirty();
    }

    private static List<Diplomacy.Contract> supplyOf(ServerPlayer p, String nation) {
        List<Diplomacy.Contract> out = new ArrayList<>();
        for (var c : Diplomacy.contracts(p, nation)) if (c.kind().equals("supply")) out.add(c);
        return out;
    }
    private static String itemName(String id) { return new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id))).getHoverName().getString(); }

    /** What one delivered piece pays: 90 % of its flat value. A new agreement (capped) never reaches what a shop asks, delivery pay and end bonus together. */
    public static double payEach(int flat, long shop, boolean capped) {
        return capped && shop > 0 ? Math.min(0.9 * flat, shop * SHOP_SHARE * 0.9 / 1.15) : 0.9 * flat;
    }
    public static double bonusEach(int flat, long shop, boolean capped) {
        return capped && shop > 0 ? Math.min(0.25 * flat, shop * SHOP_SHARE * 0.25 / 1.15) : 0.25 * flat;
    }
    private static final double SHOP_SHARE = net.indcomplex.economy.PriceRules.COUNTER_PERCENT / 100.0;
    private static long shop(String item, ServerPlayer p) { return net.indcomplex.economy.PriceRules.cheapest(item, net.indcomplex.economy.Bank.day(p.server)); }
    private static double payEach(String item, boolean capped, ServerPlayer p) { return payEach(Diplomacy.unit(item), shop(item, p), capped); }
    private static double bonusEach(String item, boolean capped, ServerPlayer p) { return bonusEach(Diplomacy.unit(item), shop(item, p), capped); }

    // ------------------------------------------------------------------ actions (return a message, or null = not mine)
    static String act(ServerPlayer p, String nation, String action, int arg) {
        Nation n = Nation.get(nation); if (n == null) return null;
        FactionData d = Factions.data(p.server);
        int st = d.getStanding(p.getUUID(), nation);
        if ((action.equals("env_deal") || action.equals("env_part") || action.equals("agr_start")) && Sides.stage(p, nation) >= Sides.SANCTIONS) return "Sanctions: they sign nothing new with you.";   // 043 sides
        switch (action) {
            case "cit_buy": return buyCitizen(p, nation);
            case "cit_renounce": return renounce(p, nation);
            case "env_deal": {
                if (Factions.provokedPublic(p, nation)) return "They won't talk while their guards are angry.";
                if (used(p, nation, "deal") > 0) return "You made a deal today. Come back tomorrow.";
                var sl = supplyOf(p, nation); if (sl.isEmpty()) return "They need nothing today.";
                var c = sl.get(0);
                if (Diplomacy.count(p, c.item()) < c.count()) return "You need " + c.count() + " x " + itemName(c.item()) + ".";
                Diplomacy.take(p, c.item(), c.count());
                int pay = (int) (0.6 * c.count() * Diplomacy.unit(c.item()));
                Hooks.deposit.deposit(p, pay, "Special deal: " + n.name());
                use(p, nation, "deal", 1);
                int g = gain(p, nation, 3, "Special deal");
                return "Deal done: $" + pay + " (below market), standing +" + g + ".";
            }
            case "env_part": {
                if (Factions.provokedPublic(p, nation)) return "They won't talk while their guards are angry.";
                ItemStack h = p.getMainHandItem();
                if (h.isEmpty()) return "Hold the part you want to sell in your main hand.";
                String id = Prices.idOf(h.getItem());
                if (!id.startsWith("indcomplex:") || !Prices.priced(id)) return "They only take machined parts they can price.";
                int left = PART_CAP - used(p, nation, "part");
                if (left <= 0) return "They have enough parts from you for today.";
                int cnt = Math.min(h.getCount(), 16);
                long value = (long) (Math.min(net.indcomplex.economy.PriceRules.value(h) * 0.85, net.indcomplex.economy.PriceRules.cap(h, net.indcomplex.economy.Bank.day(p.server))) * cnt);
                int pts = (int) Math.max(1, Math.min(left, value / 600));
                h.shrink(cnt);
                Hooks.deposit.deposit(p, value, "Parts sold to " + n.name());
                if (Sides.isArms(id)) Sides.arms(p, nation, value, "Arms sold to " + Nation.shortName(nation)); else Sides.civil(p, nation, value);   // 043 sides
                use(p, nation, "part", pts);
                int g = gain(p, nation, pts, "Sold parts");
                return "Sold " + cnt + " x " + itemName(id) + " for $" + value + ", standing +" + g + ".";
            }
            case "env_favour": {
                if (Factions.provokedPublic(p, nation)) return "They won't talk while their guards are angry.";
                if (used(p, nation, "fav") > 0) return "No more favours today.";
                if (CrateItem.carrying(p) != null) return "You already carry a crate.";
                String dest = favourDest(p, n);
                FactionData.Site cap = d.capital(dest);
                if (cap == null) return "No courier route today.";
                long dl = p.serverLevel().getGameTime() + 20L * 60 * 25;
                ItemStack cr = CrateItem.make(dest, cap.x(), cap.z(), dl, 500 + new Random(day(p) + dest.hashCode()).nextInt(500), nation);
                CompoundTag tg = CrateItem.tag(cr); tg.putBoolean("favour", true); net.indcomplex.manage.AwayClock.stamp(p, tg); cr.set(DataComponents.CUSTOM_DATA, CustomData.of(tg));
                if (!p.getInventory().add(cr)) p.drop(cr, false);
                use(p, nation, "fav", 1);
                return "Carry their sealed papers to " + Nation.get(dest).name() + " (" + cap.x() + ", " + cap.z() + ") within 25 minutes.";
            }
            case "agr_start": {
                if (agr(p, nation) != null) return "You already have a supply agreement with them.";
                if (st < -80) return "They will not sign anything yet. Try a gift or a favour first.";
                if (Factions.provokedPublic(p, nation)) return "They won't talk while their guards are angry.";
                var sl = supplyOf(p, nation); if (sl.isEmpty()) return "They need nothing today.";
                var c = sl.get(Math.min(1, sl.size() - 1));
                CompoundTag a = new CompoundTag();
                a.putString("item", c.item()); a.putInt("per", Math.max(8, c.count() / 2 / 8 * 8)); a.putInt("days", AGR_DAYS);
                long dayTime = p.serverLevel().getDayTime() % 24000L;
                a.putLong("start", day(p) + (dayTime > 12000 ? 1 : 0)); a.putInt("done", 0); a.putInt("cur", 0); a.putInt("miss", 0); a.putBoolean("cred", false);
                a.putBoolean("capped", true);
                emb(p).sec("agr").put(key(p, nation), a); emb(p).setDirty();
                return "Agreement signed: " + a.getInt("per") + " x " + itemName(c.item()) + " per day for " + AGR_DAYS + " days." + (dayTime > 12000 ? " First delivery tomorrow." : "");
            }
            case "agr_deliver": {
                sync(p);
                CompoundTag a = agr(p, nation); if (a == null) return "No agreement with them.";
                if (a.getLong("start") + a.getInt("done") > day(p)) return "First delivery is due tomorrow.";
                int per = a.getInt("per"), room = per - a.getInt("cur");
                if (room <= 0) return "Today's delivery is already complete.";
                int have = Diplomacy.count(p, a.getString("item"));
                if (have <= 0) return "You have none of the " + itemName(a.getString("item")) + ".";
                int give = Math.min(room, have);
                Diplomacy.take(p, a.getString("item"), give);
                int pay = a.getBoolean("capped") ? (int) (give * payEach(a.getString("item"), true, p)) : (int) (0.9 * give * Diplomacy.unit(a.getString("item")));
                Hooks.deposit.deposit(p, pay, "Supply agreement: " + n.name());
                Sides.civil(p, nation, pay);   // 043 sides
                a.putInt("cur", a.getInt("cur") + give);
                String m = "Delivered " + give + ", paid $" + pay + ". Today " + a.getInt("cur") + "/" + per + ".";
                if (a.getInt("cur") >= per && !a.getBoolean("cred")) { a.putBoolean("cred", true); int g = gain(p, nation, 2, "Supply agreement"); m += " Day complete, standing +" + g + "."; }
                emb(p).setDirty();
                return m;
            }
            case "agr_cancel": {
                if (agr(p, nation) == null) return "No agreement with them.";
                emb(p).sec("agr").remove(key(p, nation)); emb(p).setDirty();
                Factions.addStanding(p, nation, -3, "Cancelled a supply agreement");
                return "Agreement cancelled. They are not pleased.";
            }
            default: return null;
        }
    }

    private static String favourDest(ServerPlayer p, Nation from) {
        List<String> c = new ArrayList<>(); Set<String> rv = new HashSet<>(Arrays.asList(from.rivals()));
        for (Nation x : Nation.list()) if (!x.id().equals(from.id()) && !rv.contains(x.id())) c.add(x.id());
        Collections.sort(c);
        return c.get(new Random(day(p) * 17L + from.id().hashCode()).nextInt(c.size()));
    }
    /** Called by Diplomacy when a crate is handed over: favour crates earn the sender extra standing. */
    static void favourDelivered(ServerPlayer p, CompoundTag t) {
        if (!t.getBoolean("favour")) return;
        gain(p, t.getString("from"), 6, "Ran a favour");
    }

    // ------------------------------------------------------------------ state for the quartermaster screen and the tablet
    static void state(ServerPlayer p, String nation, CompoundTag t) {
        sync(p);
        FactionData d = Factions.data(p.server);
        Nation n = Nation.get(nation);
        String cit = citizenOf(p);
        t.putString("cit", cit); t.putString("citName", cit.isEmpty() ? "" : Nation.get(cit).name());
        t.putBoolean("citHere", cit.equals(nation)); t.putInt("citNeed", NEED); t.putInt("citPrice", price(nation)); t.putInt("citSt", d.getStanding(p.getUUID(), nation));
        ListTag pk = new ListTag(); for (String s : perks(nation)) pk.add(StringTag.valueOf(s)); t.put("citPerks", pk);
        t.putInt("envLeft", ENV_CAP - used(p, nation, "env")); t.putInt("giftsLeft", giftsLeft(p, nation));
        var sl = supplyOf(p, nation);
        if (!sl.isEmpty()) {
            var c = sl.get(0);
            t.putString("dealName", itemName(c.item())); t.putInt("dealCount", c.count()); t.putInt("dealPay", (int) (0.6 * c.count() * Diplomacy.unit(c.item()))); t.putInt("dealHave", Diplomacy.count(p, c.item()));
            var o = sl.get(Math.min(1, sl.size() - 1));
            t.putString("offName", itemName(o.item())); t.putInt("offPer", Math.max(8, o.count() / 2 / 8 * 8)); t.putInt("offDays", AGR_DAYS); t.putInt("offHave", Diplomacy.count(p, o.item()));
            t.putString("offPay", String.format(java.util.Locale.ROOT, "%.2f", payEach(o.item(), true, p)));
        }
        t.putBoolean("dealDone", used(p, nation, "deal") > 0); t.putBoolean("favDone", used(p, nation, "fav") > 0);
        ItemStack h = p.getMainHandItem();
        if (!h.isEmpty()) { String id = Prices.idOf(h.getItem()); if (id.startsWith("indcomplex:") && Prices.priced(id)) { t.putString("partName", itemName(id)); int cnt = Math.min(h.getCount(), 16); t.putInt("partCount", cnt); if (Sides.isArms(id)) t.putString("partWarn", Sides.warning(p, nation, (long) (Math.min(net.indcomplex.economy.PriceRules.value(h) * 0.85, net.indcomplex.economy.PriceRules.cap(h, net.indcomplex.economy.Bank.day(p.server))) * cnt))); t.putLong("partPay", (long) (Math.min(net.indcomplex.economy.PriceRules.value(h) * 0.85, net.indcomplex.economy.PriceRules.cap(h, net.indcomplex.economy.Bank.day(p.server))) * cnt)); } }
        t.putInt("partLeft", PART_CAP - used(p, nation, "part"));
        CompoundTag a = agr(p, nation);
        if (a != null) {
            CompoundTag x = new CompoundTag();
            x.putString("name", itemName(a.getString("item"))); x.putInt("per", a.getInt("per")); x.putInt("days", a.getInt("days")); x.putInt("done", a.getInt("done"));
            x.putInt("cur", a.getInt("cur")); x.putInt("miss", a.getInt("miss")); x.putInt("have", Diplomacy.count(p, a.getString("item")));
            x.putBoolean("wait", a.getLong("start") + a.getInt("done") > day(p));
            t.put("agr", x);
        }
    }

    /** Tablet "Nations" page: one summary per nation. */
    static void tablet(ServerPlayer p, String nation, CompoundTag c) {
        c.putBoolean("cit", isCitizen(p, nation)); c.putInt("citPrice", price(nation)); c.putString("citOf", citizenOf(p));
        CompoundTag a = agr(p, nation);
        if (a != null) c.putString("agr", itemName(a.getString("item")) + " " + a.getInt("per") + "/day, day " + Math.min(a.getInt("days"), a.getInt("done") + 1) + " of " + a.getInt("days") + ", today " + a.getInt("cur") + "/" + a.getInt("per") + (a.getInt("miss") > 0 ? ", missed " + a.getInt("miss") : ""));
    }

    // ------------------------------------------------------------------ revoke + commands
    public static void init(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(Embassy::tick);
        NeoForge.EVENT_BUS.addListener(Embassy::commands);
    }
    private static void tick(ServerTickEvent.Post e) {
        MinecraftServer s = e.getServer();
        if (s.getTickCount() % 100 != 13 || Factions.lastData == null) return;
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            String cit = citizenOf(p);
            if (!cit.isEmpty() && Factions.data(s).getStanding(p.getUUID(), cit) < KEEP) {
                emb(p).sec("cit").remove(p.getUUID().toString()); emb(p).setDirty();
                p.sendSystemMessage(Component.literal("[" + Nation.get(cit).name() + "] Your citizenship is revoked: you lost their trust.").withStyle(ChatFormatting.RED));
            }
            sync(p);
        }
    }
    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("embassy").requires(s -> s.hasPermission(2))
                .then(Commands.literal("open").then(Commands.argument("nation", StringArgumentType.word()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException(); String n = StringArgumentType.getString(c, "nation");
                    if (Nation.get(n) == null) { c.getSource().sendFailure(Component.literal("unknown nation")); return 0; }
                    Diplomacy.open(p, n); return 1; })))
                .then(Commands.literal("cash").then(Commands.argument("amount", IntegerArgumentType.integer(0, 100000000)).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException(); Hooks.deposit.deposit(p, IntegerArgumentType.getInteger(c, "amount"), "dev cash"); return 1; })))
                .then(Commands.literal("board").executes(c -> { net.indcomplex.economy.EconNet.open(c.getSource().getPlayerOrException(), "contracts", "", false); return 1; }))
                .then(Commands.literal("status").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    c.getSource().sendSuccess(() -> Component.literal("citizen of: " + (citizenOf(p).isEmpty() ? "none" : citizenOf(p))), false); return 1; })));
    }
}
