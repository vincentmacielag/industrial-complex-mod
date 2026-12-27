/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.airdef.AirDef;
import net.indcomplex.airdef.AirSupply;
import net.indcomplex.business.BizData;
import net.indcomplex.business.BizOps;
import net.indcomplex.campus.Account;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.indcomplex.garrison.AmmoRunner;
import net.indcomplex.garrison.AmmoStores;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.hq.Outcome;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.property.Claim;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class Supply extends SavedData {
    public static final int MAX_KEEP = 64;
    private static final String OTHER = "Somebody else pays for this. Choose your own account first.";
    static final int EVERY = 100, WAY = 800, GONE = 6000;
    public static final long[] LIMITS = {25_000, 50_000, 100_000, 250_000, 500_000, 1_000_000, 2_500_000, 5_000_000, 10_000_000};
    private static final boolean[] KINDS = {false, true};

    static final class Conf {
        String site = "", biz = "", note = "";
        UUID payer;
        /** who is told that the store runs low; it never says whose money is spent */
        UUID tell;
        boolean on;
        final int[] keep = {8, 8};
        long limit = 250_000, day = -1, spent;
        int told;
        /** not saved: after a buy that failed the owner's other places are searched again only from this tick on, and why it failed */
        final long[] next = {Long.MIN_VALUE, Long.MIN_VALUE};
        final String[] why = {"", ""};
        void again() { next[0] = next[1] = Long.MIN_VALUE; }
        UUID person() { return payer != null ? payer : tell; }
    }
    static final class Way { String site = ""; UUID who; String biz = ""; /** whose land and goods: a person's id or "biz:" and the company */ String src = ""; /** the store it is meant for */ BlockPos to = BlockPos.ZERO; ItemStack stack = ItemStack.EMPTY;   long each, due, day; }

    final Map<String, Conf> confs = new LinkedHashMap<>();
    final List<Way> ways = new ArrayList<>();
    /** racks and chests that have held missiles: they stay stores when they are empty */
    private final Set<Long> racks = new HashSet<>();
    public static Set<Long> racks(MinecraftServer s) { return get(s).racks; }
    public static void rack(MinecraftServer s, BlockPos p) { if (get(s).racks.add(p.asLong())) get(s).setDirty(); }
    /** self-check: stand-ins who are not on the player list */
    static final Set<UUID> TEST = new HashSet<>();
    private static final Map<UUID, ServerPlayer> STAND_IN = new HashMap<>();
    /** self-check: counts as online; and everything written down and read again, as after a restart. */
    public static void test(ServerPlayer p, boolean on) { if (on) { TEST.add(p.getUUID()); STAND_IN.put(p.getUUID(), p); } else { TEST.remove(p.getUUID()); STAND_IN.remove(p.getUUID()); } }

    public static void again(MinecraftServer s) { s.overworld().getDataStorage().set("indcomplex_missile_supply", load(get(s).save(new CompoundTag(), s.registryAccess()), s.registryAccess())); get(s).setDirty(); }
    public static int onTheWay(MinecraftServer s, String site, Item it) { return get(s).coming(site, it); }
    public static void forget(MinecraftServer s, String site) { get(s).confs.remove(site); get(s).ways.removeIf(w -> w.site.equals(site)); get(s).setDirty(); }
    static Supply get(MinecraftServer s) { return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Supply::new, Supply::load), "indcomplex_missile_supply"); }
    Conf conf(String site) { return confs.computeIfAbsent(site, k -> { Conf c = new Conf(); c.site = k; return c; }); }

    // ------------------------------------------------------------------ rights and accounts
    /** The owner of private land, a partner of the company on company land. */
    static boolean boss(MinecraftServer s, GuardSites.Site site, UUID who) {
        Claim c = site.land().get(0);
        BizData.Biz b = c.biz.isEmpty() ? null : BizData.get(s).biz.get(c.biz);
        return b != null ? b.role(who) >= BizData.PARTNER : who.equals(c.owner);
    }
    private static boolean mine(MinecraftServer s, Conf c, UUID who) {
        if (c.biz.isEmpty()) return who.equals(c.payer);
        BizData.Biz b = BizData.get(s).biz.get(c.biz);
        return b != null && b.role(who) >= BizData.PARTNER;
    }
    private static ServerPlayer online(MinecraftServer s, UUID who) {
        ServerPlayer p = who == null ? null : s.getPlayerList().getPlayer(who);
        return p != null ? p : TEST.contains(who) ? STAND_IN.get(who) : null;
    }
    private static long money(MinecraftServer s, UUID who, String biz) {
        if (biz.isEmpty()) return EconData.get(s).balance(who);
        BizData.Biz b = BizData.get(s).biz.get(biz);
        return b == null ? 0 : b.balance;
    }
    private static String account(MinecraftServer s, UUID who, String biz) {
        if (biz.isEmpty()) return "own money";
        BizData.Biz b = BizData.get(s).biz.get(biz);
        return b == null ? "a closed company" : b.name;
    }
    /** "" = paid, else why not. */
    private static String charge(MinecraftServer s, UUID who, String biz, long sum, String why) {
        if (biz.isEmpty()) {
            if (EconData.get(s).balance(who) < sum) return "Not enough money: you have " + Money.fmt(EconData.get(s).balance(who)) + ".";
            EconData.get(s).add(who, -sum, why, Bank.day(s));
            return "";
        }
        BizData bd = BizData.get(s);
        BizData.Biz b = bd.biz.get(biz);
        String[] no = {""};
        if (b == null) return "The company that paid does not exist any more. Choose another account.";
        if (b.role(who) < BizData.PARTNER) return "Only a partner of " + b.name + " may spend its money. Choose another account.";
        return BizOps.spend(bd, b, who, sum, why, Bank.day(s), no) ? "" : no[0];
    }

    /** auto.on {on} | auto.keep {kind, n} | auto.pay {biz} | auto.limit {n} */
    static Outcome act(ServerPlayer p, GuardSites.Site site, String action, CompoundTag t) {
        MinecraftServer s = p.server;
        if (!boss(s, site, p.getUUID())) return Outcome.no("Only the owner or a partner of the company can change the restock.");
        Supply d = get(s);
        Conf c = d.conf(site.key());
        boolean off = action.equals("auto.on") && !t.getBoolean("on");
        boolean mine = mine(s, c, p.getUUID());
        if (c.on && !mine && !off && !action.equals("auto.pay")) return Outcome.no(OTHER);
        if (!c.on && !mine) { c.payer = null; c.biz = ""; }   // switched off: whoever switches it on or changes it pays from now on
        c.again();
        String say;
        switch (action) {
            case "auto.on" -> { c.on = !off; if (c.on) c.payer = p.getUUID(); c.note = ""; say = c.on ? "Restock is on. It pays with " + account(s, c.payer, c.biz) + ", at most " + Money.fmt(c.limit) + " a day." : "Restock is off. What is on the way still arrives."; }
            case "auto.keep" -> { int k = t.getInt("kind") == 1 ? 1 : 0; c.keep[k] = Math.max(0, Math.min(MAX_KEEP, t.getInt("n"))); say = "Keep in store: " + c.keep[k] + "."; }
            case "auto.limit" -> { c.limit = Math.max(LIMITS[0], Math.min(LIMITS[LIMITS.length - 1], t.getLong("n"))); say = "At most " + Money.fmt(c.limit) + " a day."; }
            case "auto.pay" -> {
                String biz = t.getString("biz");
                BizData.Biz b = biz.isEmpty() ? null : BizData.get(s).biz.get(biz);
                if (!biz.isEmpty() && (b == null || b.role(p.getUUID()) < BizData.PARTNER)) return Outcome.no("Only a partner of that company may spend its money.");
                c.biz = biz; c.payer = p.getUUID(); say = "Restock pays with " + account(s, c.payer, biz) + ".";
            }
            default -> { return Outcome.no("Unknown order."); }
        }
        d.setDirty();
        return Outcome.yes(say);
    }

    // ------------------------------------------------------------------ the clock
    static void tick(MinecraftServer s) {
        ServerLevel lv = s.overworld();
        Supply d = get(s);
        long now = lv.getGameTime();
        for (Iterator<Way> it = d.ways.iterator(); it.hasNext(); ) if (d.arrive(lv, it.next(), now)) { it.remove(); d.setDirty(); }
        for (AmmoRunner r : AmmoRunner.all(lv)) if (r.loader()) {
            GuardSites.Site site = GuardSites.at(s, r.ownerId(), r.anchor());
            if (site != null && !r.ownerId().equals(d.conf(site.key()).tell) && (d.conf(site.key()).tell == null || site(s, site.key(), d.conf(site.key()).tell) == null)) { d.conf(site.key()).tell = r.ownerId(); d.setDirty(); }
        }
        for (Conf c : List.copyOf(d.confs.values())) d.run(lv, c, now);
    }
    static GuardSites.Site site(MinecraftServer s, String key, UUID who) {
        if (who != null) for (GuardSites.Site x : GuardSites.of(s, who)) if (x.key().equals(key)) return x;
        return null;
    }
    /** The same for land of a company that this person has left: any partner of it finds it. src as in Way. */
    private static GuardSites.Site site(MinecraftServer s, Way w) {
        GuardSites.Site x = site(s, w.site, w.who);
        if (x != null || !w.src.startsWith("biz:")) return x;
        BizData.Biz b = BizData.get(s).biz.get(w.src.substring(4));
        if (b != null) for (UUID u : b.members.keySet()) if ((x = site(s, w.site, u)) != null) return x;
        return null;
    }
    private static String account(Claim home) { return home.biz.isEmpty() ? home.owner.toString() : "biz:" + home.biz; }
    /** What is on the way to a store this launcher can be loaded from. */
    private int coming(String site, Item it, BlockPos gun) { int n = 0; for (Way w : ways) if (w.site.equals(site) && w.stack.is(it) && Math.sqrt(w.to.distSqr(gun)) <= AmmoStores.REACH) n += w.stack.getCount(); return n; }
    private static List<AmmoStores.Store> within(List<AmmoStores.Store> all, BlockPos gun) { return all.stream().filter(x -> x.far(gun) <= AmmoStores.REACH).sorted(java.util.Comparator.comparing((AmmoStores.Store x) -> !x.isDump()).thenComparingDouble(x -> x.far(gun))).toList(); }
    int coming(String site, Item it) { int n = 0; for (Way w : ways) if (w.site.equals(site) && w.stack.is(it)) n += w.stack.getCount(); return n; }

    private static final String NO_GUN = "Waits: it starts when a launcher stands here.";
    private void run(ServerLevel lv, Conf c, long now) {
        MinecraftServer s = lv.getServer();
        GuardSites.Site site = site(s, c.site, c.on ? c.payer : c.person());
        if (site == null && !c.on) site = site(s, c.site, c.tell);
        if (site == null) { if (c.on) { c.on = false; c.note = "Switched off: the land has a new owner."; setDirty(); } return; }
        if (c.on && !boss(s, site, c.payer)) { c.on = false; c.note = "Switched off: whoever pays has no say here any more."; setDirty(); }
        List<AirSupply.Row> guns = AirSupply.launchers(lv, site);
        if (guns.isEmpty()) { if (c.on && !c.note.equals(NO_GUN)) { c.note = NO_GUN; setDirty(); } return; }
        BlockPos first = BlockPos.of(guns.get(0).pos());
        if (!lv.shouldTickBlocksAt(net.minecraft.world.level.ChunkPos.asLong(first))) return;   // asleep, like the launchers
        List<AmmoStores.Store> stores = AmmoStores.of(lv, site);
        long day = Bank.day(s);
        if (c.day != day) { c.day = day; c.spent = 0; setDirty(); }
        String note = "";
        for (int k = 0; k < 2; k++) {
            boolean big = KINDS[k];
            if (guns.stream().noneMatch(g -> g.battery() == big)) continue;
            Item it = AirSupply.missile(big);
            low(lv, c, site, k, it, AmmoStores.have(stores, it), stores.isEmpty());
            if (!c.on || stores.isEmpty()) continue;
            if (c.keep[k] == 0) { note = none(it); continue; }
            // every launcher needs them in a store it can be loaded from: what lies too far away does not count
            for (AirSupply.Row g : guns) if (g.battery() == big) {
                BlockPos at = BlockPos.of(g.pos());
                List<AmmoStores.Store> near = within(stores, at);
                if (near.isEmpty()) { note = "No store within " + AmmoStores.REACH + " blocks of " + g.name() + "."; continue; }
                int need = c.keep[k] - AmmoStores.have(near, it) - coming(c.site, it, at);
                if (need <= 0) continue;
                if (now < c.next[k]) { note = c.why[k]; break; }   // nothing could be bought a moment ago: not every place is searched again each time
                BlockPos to = near.get(0).at();
                need -= own(lv, c, site, it, need, now, to);
                String no = need > 0 ? buy(lv, c, site, big, it, need, now, to) : "";
                if (!no.isEmpty()) { note = no; c.why[k] = no; c.next[k] = now + 600; break; }
            }
        }
        if (c.on && stores.isEmpty()) note = "No store on this site.";
        if (!note.equals(c.note) && c.on) { c.note = note; setDirty(); }
    }
    private static String none(Item it) { return "Keeps 0 " + it.getDescription().getString() + "s in store. Raise the number, or the launcher runs dry."; }
    /** One warning when few are left, the next one only after the store was filled again. */
    private void low(ServerLevel lv, Conf c, GuardSites.Site site, int k, Item it, int have, boolean none) {
        int bit = 1 << k;
        if (have >= 4 && (c.told & bit) != 0) { c.told &= ~bit; setDirty(); }
        if (have > 2 || none || (c.told & bit) != 0) return;
        ServerPlayer p = online(lv.getServer(), c.on ? c.payer : c.person());
        if (p == null) return;
        c.told |= bit;
        setDirty();
        p.sendSystemMessage(Component.literal("[Base] " + site.name() + ": " + (have == 0 ? "no " : "only " + have + " ") + it.getDescription().getString() + (have == 1 ? "" : "s") + " left in the store." + (c.on ? "" : " Restock is off.")).withStyle(net.minecraft.ChatFormatting.GOLD));
    }

    // ------------------------------------------------------------------ own goods
    /** Takes up to n plain missiles from the same owner's machines, racks and warehouses; returns how many are on the way. */
    private int own(ServerLevel lv, Conf c, GuardSites.Site site, Item it, int n, long now, BlockPos to) {
        int got = 0;
        Claim home = site.land().get(0);
        for (GuardSites.Site x : GuardSites.of(lv.getServer(), c.payer)) {
            Claim l = x.land().get(0);
            if (!l.biz.equals(home.biz) || home.biz.isEmpty() && !home.owner.equals(l.owner)) continue;
            boolean here = x.key().equals(site.key());
            for (Claim q : x.land()) for (int cx = q.x0 >> 4; cx <= q.x1 >> 4; cx++) for (int cz = q.z0 >> 4; cz <= q.z1 >> 4; cz++) {
                var chunk = lv.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null || got >= n) continue;
                for (var e : chunk.getBlockEntities().entrySet()) {
                    if (got >= n || !(e.getValue() instanceof ProductionMachineBlockEntity m) || !x.contains(e.getKey())) continue;
                    var h = m.automationHandler();
                    for (int i = 0; i < h.getSlots() && got < n; i++) if (plain(h.getStackInSlot(i), it)) got += send(c, home, h.extractItem(i, n - got, false), 0, now, to);
                }
            }
            if (!here) {
                // another base keeps what its own launchers are meant to have in store
                List<AmmoStores.Store> boxes = AmmoStores.boxes(lv, x);
                int k = it == AirSupply.missile(true) ? 1 : 0, spare = AmmoStores.have(boxes, it);
                if (spare > 0 && AirSupply.launchers(lv, x).stream().anyMatch(g -> g.battery() == KINDS[k])) spare = Math.min(spare, AmmoStores.have(AmmoStores.of(lv, x), it) - confs.getOrDefault(x.key(), new Conf()).keep[k]);
                for (AmmoStores.Store b : boxes) while (got < n && spare > 0) {
                    ItemStack t = b.take(it, Math.min(spare, n - got));
                    if (t.isEmpty()) break;
                    spare -= t.getCount();
                    got += send(c, home, t, 0, now, to);
                }
            }
            if (got >= n) return got;
        }
        String account = account(home);
        while (got < n) {
            ItemStack t = CargoData.get(lv.getServer()).pull(account, it, n - got);
            if (t.isEmpty()) break;
            got += send(c, home, t, 0, now, to);
        }
        return got;
    }
    private static boolean plain(ItemStack s, Item it) { return s.is(it) && s.getComponentsPatch().isEmpty(); }
    private int send(Conf c, Claim home, ItemStack s, long each, long now, BlockPos to) {
        if (s.isEmpty()) return 0;
        Way w = new Way();
        w.site = c.site; w.who = c.payer; w.biz = c.biz; w.stack = s; w.each = each; w.due = now + WAY; w.day = c.day; w.src = account(home); w.to = to;
        ways.add(w);
        setDirty();
        return s.getCount();
    }

    // ------------------------------------------------------------------ buying
    /** "" = ordered all that was missing, else what stops it. */
    private String buy(ServerLevel lv, Conf c, GuardSites.Site site, boolean big, Item it, int need, long now, BlockPos to) {
        MinecraftServer s = lv.getServer();
        String name = it.getDescription().getString();
        long each = AirSupply.price(big);
        if (each <= 0) return "Nobody sells the " + name + " now.";
        if (online(s, c.payer) == null) return "Buys nothing while whoever pays is offline.";   // like wages and replacements
        long left = c.limit - c.spent;
        int n = (int) Math.min(need, left / each);
        String no = n >= need ? "" : each > c.limit ? "One " + name + " costs " + Money.fmt(each) + ", more than the daily limit." : "Daily limit of " + Money.fmt(c.limit) + " reached, goes on tomorrow.";
        long have = money(s, c.payer, c.biz);
        if (n > 0 && have / each < n) { n = (int) (have / each); no = "Not enough money: " + account(s, c.payer, c.biz) + " has " + Money.fmt(have) + ", one " + name + " costs " + Money.fmt(each) + "."; }
        if (n <= 0) return no;
        String bad = charge(s, c.payer, c.biz, n * each, "Restock: " + n + "x " + name);
        if (!bad.isEmpty()) return bad;
        c.spent += n * each;
        for (int left2 = n; left2 > 0; ) { int k = Math.min(left2, it.getDefaultMaxStackSize()); send(c, site.land().get(0), AirDef.used(new ItemStack(it, k)), each, now, to); left2 -= k; }
        return no;
    }

    /** True when this delivery is done. */
    private boolean arrive(ServerLevel lv, Way w, long now) {
        if (now < w.due) return false;
        MinecraftServer s = lv.getServer();
        GuardSites.Site site = site(s, w);
        if (site != null) {
            // the store it was ordered for, then those near it, then any
            List<AmmoStores.Store> to = AmmoStores.of(lv, site).stream().sorted(java.util.Comparator.comparingDouble(x -> x.far(w.to))).toList();
            int before = w.stack.getCount();
            for (AmmoStores.Store x : to) {
                int had = w.stack.getCount();
                x.put(w.stack);
                if (w.stack.getCount() < had) lv.playSound(null, x.at(), SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS, 1f, 0.6f);
                if (w.stack.isEmpty()) return true;
            }
            if (w.stack.getCount() != before) setDirty();
            BlockPos in = GuardSites.entrance(site);
            if (!to.isEmpty() || !net.indcomplex.core.ChunkGate.has(lv, in) || now < w.due + GONE) return false;
        }
        // no store any more: what was bought is paid back, own missiles go to their owner
        if (w.each > 0) {
            long sum = w.each * w.stack.getCount();
            new Account(w.who, w.biz).refund(s, sum, "Restock could not be delivered, money back");
            Conf c = confs.get(w.site);
            if (c != null && c.day == w.day) c.spent = Math.max(0, c.spent - sum);
            return true;
        }
        // a company's missiles go to one of its partners, never to somebody who has left it
        ServerPlayer p = null;
        BizData.Biz b = w.src.startsWith("biz:") ? BizData.get(s).biz.get(w.src.substring(4)) : null;
        if (b == null || b.role(w.who) >= BizData.PARTNER) p = online(s, w.who);
        if (p == null && b != null) for (UUID u : b.members.keySet()) if (p == null && b.role(u) >= BizData.PARTNER) p = online(s, u);
        if (p == null) return false;
        Hooks.deliver.deliver(p, List.of(w.stack.copy()), "Missile store");
        return true;
    }

    // ------------------------------------------------------------------ screen
    static CompoundTag view(ServerPlayer p, GuardSites.Site site, List<AmmoStores.Store> stores) {
        MinecraftServer s = p.server;
        Supply d = get(s);
        Conf c = d.confs.getOrDefault(site.key(), new Conf());
        CompoundTag t = new CompoundTag();
        boolean may = boss(s, site, p.getUUID()), own = mine(s, c, p.getUUID()), other = c.on && !own;
        t.putBoolean("on", c.on);
        t.putString("no", !may ? "Only the owner or a partner of the company can change this." : other ? OTHER : "");
        // switched off it shows the account of the one who looks at it: that is what "Switch on" would use
        UUID who = p.getUUID();
        String biz = own ? c.biz : "";
        t.putBoolean("other", other);
        t.putString("biz", other ? "?" : biz);
        t.putString("account", other ? c.biz.isEmpty() ? "somebody else's own money" : "another company's money" : account(s, who, biz));
        if (!other) t.putLong("money", money(s, who, biz));
        t.putLong("limit", c.limit);
        t.putLong("spent", c.day == Bank.day(s) ? c.spent : 0);
        String note = c.note;
        List<AirSupply.Row> guns = AirSupply.launchers(s.overworld(), site);
        long first = 0;
        ListTag kinds = new ListTag();
        for (int k = 0; k < 2; k++) {
            Item it = AirSupply.missile(KINDS[k]);
            CompoundTag x = new CompoundTag();
            int have = AmmoStores.have(stores, it), way = d.coming(site.key(), it);
            long due = Long.MAX_VALUE;
            for (Way w : d.ways) if (w.site.equals(site.key()) && w.stack.is(it)) due = Math.min(due, w.due);
            x.putString("name", it.getDescription().getString()); x.putInt("keep", c.keep[k]); x.putInt("have", have); x.putInt("way", way); x.putLong("each", AirSupply.price(KINDS[k]));
            long now = s.overworld().getGameTime();
            if (way > 0) { x.putInt("in", (int) Math.max(0, (due - now) / 20)); x.putBoolean("full", due + 40 < now && !stores.isEmpty()); }
            boolean big = KINDS[k];
            List<String> feeds = guns.stream().filter(g -> g.battery() == big).map(AirSupply.Row::name).toList();
            x.putString("feeds", String.join(", ", feeds));
            if (!feeds.isEmpty()) {
                first += Math.max(0, c.keep[k] - have - way) * Math.max(0, AirSupply.price(big));
                if (c.on && c.keep[k] == 0) note = none(it);
            }
            kinds.add(x);
        }
        t.putString("note", note);
        t.putLong("first", Math.min(first, c.limit));
        t.put("kinds", kinds);
        ListTag acc = new ListTag();
        CompoundTag me = new CompoundTag(); me.putString("biz", ""); me.putString("name", "own money"); acc.add(me);
        for (var e : BizData.get(s).biz.entrySet()) if (e.getValue().role(p.getUUID()) >= BizData.PARTNER) { CompoundTag b = new CompoundTag(); b.putString("biz", e.getKey()); b.putString("name", e.getValue().name); acc.add(b); }
        t.put("accounts", acc);
        return t;
    }

    // ------------------------------------------------------------------ save
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (Conf c : confs.values()) {
            CompoundTag x = new CompoundTag();
            x.putString("site", c.site); x.putString("biz", c.biz); x.putString("note", c.note); if (c.payer != null) x.putUUID("payer", c.payer); if (c.tell != null) x.putUUID("tell", c.tell);
            x.putBoolean("on", c.on); x.putIntArray("keep", c.keep); x.putLong("limit", c.limit); x.putLong("day", c.day); x.putLong("spent", c.spent); x.putInt("told", c.told);
            l.add(x);
        }
        t.put("sites", l);
        ListTag w = new ListTag();
        for (Way q : ways) {
            CompoundTag x = new CompoundTag();
            x.putString("site", q.site); x.putUUID("who", q.who); x.putString("biz", q.biz); x.put("stack", q.stack.save(reg)); x.putLong("each", q.each); x.putLong("due", q.due); x.putLong("day", q.day); x.putString("src", q.src); x.putLong("to", q.to.asLong());
            w.add(x);
        }
        t.put("ways", w);
        t.putLongArray("racks", racks.stream().mapToLong(Long::longValue).toArray());
        return t;
    }
    static Supply load(CompoundTag t, HolderLookup.Provider reg) {
        Supply d = new Supply();
        for (Tag q : t.getList("sites", Tag.TAG_COMPOUND)) {
            CompoundTag x = (CompoundTag) q;
            Conf c = d.conf(x.getString("site"));
            c.biz = x.getString("biz"); c.note = x.getString("note"); c.payer = x.hasUUID("payer") ? x.getUUID("payer") : null; c.tell = x.hasUUID("tell") ? x.getUUID("tell") : null; c.on = x.getBoolean("on");
            int[] k = x.getIntArray("keep"); for (int i = 0; i < Math.min(2, k.length); i++) c.keep[i] = k[i];
            c.limit = x.getLong("limit"); c.day = x.getLong("day"); c.spent = x.getLong("spent"); c.told = x.getInt("told");
        }
        for (Tag q : t.getList("ways", Tag.TAG_COMPOUND)) {
            CompoundTag x = (CompoundTag) q;
            Way w = new Way();
            w.site = x.getString("site"); w.who = x.getUUID("who"); w.biz = x.getString("biz"); w.stack = ItemStack.parseOptional(reg, x.getCompound("stack")); w.each = x.getLong("each"); w.due = x.getLong("due"); w.day = x.getLong("day"); w.src = x.getString("src"); w.to = BlockPos.of(x.getLong("to"));
            if (!w.stack.isEmpty()) d.ways.add(w);
        }
        for (long l : t.getLongArray("racks")) d.racks.add(l);
        return d;
    }
}
