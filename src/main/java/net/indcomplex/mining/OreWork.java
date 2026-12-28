/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.mining;

import net.indcomplex.business.BizData;
import net.indcomplex.business.Business;
import net.indcomplex.cargo.CargoData;
import net.indcomplex.cargo.Env;
import net.indcomplex.economy.Prices;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.PropertyExt;
import net.indcomplex.shop.ShopServer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.*;

public final class OreWork {
    private OreWork() {}

    public static final int STEP = 100, DAY = 24_000, MAX_MINERS = 6, MAX_ROBOTS = 8, OFFLINE_DAYS = 72;
    // the live version's output. A load is at most about 40 stacks a day; /indc check minebal holds what a full crew earns.
    static final int MINE_MINER = 36, MINE_ROBOT = 54, QUARRY_MINER = 48, QUARRY_ROBOT = 72;
    static final String FULL = "warehouse full", LIMIT = "hourly limit reached", UNPAID = "wages unpaid", BATTERY = "robots need battery packs";

    // ------------------------------------------------------------------ small lookups
    static MineSites.Site siteOfPad(String pad) {
        for (MineSites.Site s : MineSites.all()) if (pad.startsWith(s.id + "_p")) for (MineSites.Pad p : s.pads()) if (p.id().equals(pad)) return s;
        return null;
    }

    static boolean mineClaim(Claim c) { return c != null && ("mine_claim".equals(c.lotKind) || "quarry_claim".equals(c.lotKind)); }

    public static MineSites.Site mineSite(Claim c) { return mineClaim(c) ? siteOfPad(c.key) : null; }

    public static void follow(MinecraftServer s, Claim c) { if (mineClaim(c)) record(s, c); }

    static Claim claim(MinecraftServer s, String pad) {
        for (Claim c : PropertyData.get(s.overworld()).exts) if (c.key.equals(pad) && mineClaim(c)) return c;
        return null;
    }

    static String companyAccount(MinecraftServer s, UUID u) {
        if (s == null || u == null) return null;
        ServerPlayer sp = s.getPlayerList().getPlayer(u);
        if (sp != null) return companyAccount(sp);
        BizData bd = BizData.get(s);
        String id = bd.payAs.get(u);
        if (id != null && !id.isEmpty()) {
            BizData.Biz b = bd.biz.get(id);
            if (b != null && b.role(u) >= 0) return "biz:" + id;
        }
        id = bd.memberOf.get(u);
        if (id != null && !id.isEmpty()) {
            BizData.Biz b = bd.biz.get(id);
            if (b != null && b.role(u) >= 0) return "biz:" + id;
        }
        return null;
    }

    static String companyAccount(ServerPlayer pl) {
        if (pl == null) return null;
        String id = Business.payerOf(pl);
        if (id.isEmpty()) {
            BizData bd = BizData.get(pl.server);
            String m = bd.memberOf.get(pl.getUUID());
            if (m != null && !m.isEmpty()) {
                BizData.Biz b = bd.biz.get(m);
                if (b != null && b.role(pl.getUUID()) >= 0) id = m;
            }
        }
        return id.isEmpty() ? null : "biz:" + id;
    }

    static boolean runs(MinecraftServer s, Claim c, UUID u) {
        if (c == null || c.owner == null) return false;
        if (!c.company()) return c.isMember(u);
        return new Env(s, CargoData.get(s)).role("biz:" + c.biz, u) >= BizData.PARTNER;
    }

    /** Ore may be taken out: your own section, or a company's if you are one of its owners or partners. */
    static boolean mayTake(MinecraftServer s, String account, UUID u) {
        return new Env(s, CargoData.get(s)).role(account, u) >= BizData.PARTNER;
    }

    static String store(ServerPlayer p, String siteId, boolean company) {
        return storeOf(p, siteId, company ? companyAccount(p) : p.getUUID().toString());
    }

    /** The section of exactly this account (a man with several companies gets the one the plot belongs to). */
    static String storeOf(ServerPlayer p, String siteId, String acc) {
        MineSites.Site s = MineSites.byId(siteId);
        if (s == null) return "There is no such mine or quarry.";
        int[] w = OreApi.warehouse(s);
        double dx = p.getX() - w[0], dz = p.getZ() - w[1];
        if (p.level() != p.server.overworld() || dx * dx + dz * dz > 250.0 * 250.0) return "Go to " + s.name + " to open its warehouse.";
        if (acc == null || !OreApi.hasAccess(p.server, acc, siteId)) return "No warehouse section at " + s.name + ". Buy site access first: /indmine access " + siteId;
        if (!mayTake(p.server, acc, p.getUUID())) return "Only the company's owners and partners can take from its warehouse.";
        SectionView.open(p, acc, s, 0);
        return null;
    }

    static void say(ServerPlayer p, String text) { p.sendSystemMessage(Component.literal(text)); }

    static MutableComponent link(String label, String command) {
        return Component.literal(label).setStyle(Style.EMPTY.withColor(ChatFormatting.GOLD).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)));
    }

    static String money(long n) { return String.format("$%,d", n); }

    // ------------------------------------------------------------------ the record of a plot
    /** The record of an owned claim, made (or brought up to date) on the spot. null while nobody owns it. */
    static OreData.Plot record(MinecraftServer s, Claim c) {
        String acc = OreApi.account(c);
        MineSites.Site site = c == null ? null : siteOfPad(c.key);
        if (acc == null || site == null) return null;
        OreData d = OreData.get(s);
        OreData.Plot p = d.plots.get(c.key);
        if (p == null) {
            p = new OreData.Plot();
            p.pad = c.key; p.site = site.id; p.account = acc; p.payer = c.owner;
            d.plots.put(p.pad, p);
            d.grant(acc, site.id);       // who already owned land here keeps it and gets the access that goes with it
            d.setDirty();
        } else if (!p.account.equals(acc)) {
            p.account = acc; p.payer = c.owner;
            d.grant(acc, site.id);
            d.setDirty();
        }
        return p;
    }

    /** Claims and records agree: a record for every owned plot, none for a plot that is for sale again. */
    static void sync(MinecraftServer s) {
        OreData d = OreData.get(s);
        for (Claim c : PropertyData.get(s.overworld()).exts) if (mineClaim(c) && c.owner != null) record(s, c);
        for (String pad : new ArrayList<>(d.plots.keySet())) {
            Claim c = claim(s, pad);
            if (c != null && c.owner == null) release(s, pad, null);
        }
    }

    static void release(MinecraftServer s, String pad, ServerPlayer to) {
        OreData d = OreData.get(s);
        OreData.Plot p = d.plots.get(pad);
        if (p == null) return;
        MineSites.Site site = MineSites.byId(p.site);
        if (site != null) for (MineDeskBE desk : desks(s.overworld(), site, pad)) desk.migrate(p);
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < OreData.RACK; i++) { ItemStack st = p.rack.get(i); if (!st.isEmpty()) out.add(st.copy()); p.rack.set(i, ItemStack.EMPTY); }
        for (int left = p.robots; left > 0; left -= 8) out.add(new ItemStack(Mining.ROBOT.get(), Math.min(8, left)));
        p.robots = 0;
        for (ItemStack st : out) {
            if (to != null) { to.getInventory().placeItemBackInInventory(st); continue; }
            CargoData.get(s).insert(p.account, OreApi.key(p.site), st, Integer.MAX_VALUE);
        }
        d.plots.remove(pad);
        d.setDirty();
        net.indcomplex.minemgmt.MineHooks.released(s, pad);
    }

    /** The claim desks standing on a pad, on built ground only. */
    static List<MineDeskBE> desks(ServerLevel ow, MineSites.Site site, String pad) {
        List<MineDeskBE> l = new ArrayList<>();
        for (MineSites.Pad a : site.pads()) {
            if (!a.id().equals(pad)) continue;
            for (int cx = a.x0() >> 4; cx <= a.x1() >> 4; cx++) for (int cz = a.z0() >> 4; cz <= a.z1() >> 4; cz++) {
                if (!MineBuilder.built(ow, site.id, cx, cz)) continue;
                for (var be : ow.getChunk(cx, cz).getBlockEntities().values()) {
                    BlockPos q = be.getBlockPos();
                    if (be instanceof MineDeskBE desk && q.getX() >= a.x0() && q.getX() <= a.x1() && q.getZ() >= a.z0() && q.getZ() <= a.z1()) l.add(desk);
                }
            }
        }
        return l;
    }

    // ------------------------------------------------------------------ work
    public static void tick(MinecraftServer s) {
        if (!OreApi.on() || s.getTickCount() % STEP != 17) return;
        try {
            sync(s);
            run(new Env(s, CargoData.get(s)), OreData.get(s));
        } catch (Exception e) { net.indcomplex.IndComplex.LOG.warn("mining: work tick failed", e); }
    }

    /** One step of every plot. Nothing is made up for time nobody of the account was online. */
    static void run(Env env, OreData d) {
        for (OreData.Plot p : new ArrayList<>(d.plots.values())) {
            MineSites.Site site = MineSites.byId(p.site);
            if (site == null) continue;
            boolean away = !env.anyOnline(p.account) && env.onShift(p.account), here = away || env.anyOnline(p.account);
            if (p.rented && !rent(env, d, p, site, here)) continue;
            // 040 parity2: below - paused: nobody digs and nobody is paid; the rent runs on
            if (p.pause == 2 && MineStaff.contract(env.server, p) == null) { p.pause = 1; d.setDirty(); }
            if (p.still()) continue;
            if (!here || p.miners.isEmpty() && p.robots == 0 || away && p.rented && env.now() / DAY >= p.rentUntil) continue;
            step(p);
            if (away) p.awayTime += STEP;
            if (p.progress >= DAY) { p.progress -= DAY; period(env, d, p, site); }
            d.setDirty();
        }
        deliver(env.server, d);
    }

    /** One step of work: who is there now, with what tool. Workers moved in late or a better tool count only from now on. */
    static void step(OreData.Plot p) {
        p.progress += STEP;
        p.minerTime += p.miners.size();
        p.robotTime += p.robots;
        p.toolTime += toolMult(p);
    }

    /** Pads already warned today that the next rent is not covered. */
    private static final Set<String> WARNED = new HashSet<>();

    static void clear() { WARNED.clear(); }

    /** To the owners and partners of an account who are online; false when none is. */
    private static boolean tell(MinecraftServer s, String account, String text) {
        boolean told = false;
        for (ServerPlayer p : s.getPlayerList().getPlayers())
            if (mayTake(s, account, p.getUUID())) { say(p, text); told = true; }
        return told;
    }

    private static void deliver(MinecraftServer s, OreData d) {
        for (var it = d.notes.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            boolean told = false;
            for (String text : e.getValue()) told |= tell(s, e.getKey(), text);
            if (told) { it.remove(); d.setDirty(); }
        }
    }

    /** Charges the next game day when it starts. false: the rent has ended, the plot is gone. */
    private static boolean rent(Env env, OreData d, OreData.Plot p, MineSites.Site site, boolean here) {
        long day = env.now() / DAY;
        long rent = OreApi.rentPerDay(site);
        if (day < p.rentUntil) {
            if (here && env.balance(p.account) < rent && WARNED.add(p.pad + "|" + day))
                tell(env.server, p.account, "Plot rent at " + site.name + " (" + money(rent) + ") is due at the next game day and the account is short. Without it the rent ends.");
            return true;
        }
        if (here) {
            UUID actor = env.person(p.account, p.payer);
            if (env.debit(p.account, actor, rent, "Plot rent: " + site.name) == null) { p.rentUntil = day + 1; d.setDirty(); return true; }
            if (!env.anyOnline(p.account)) return true;   // away: the staff wait, the rent is not ended for it
        } else if (day - p.rentUntil < OFFLINE_DAYS) return true;
        int robots = p.robots, tools = 0;
        for (int i = 0; i < OreData.RACK; i++) if (!p.rack.get(i).isEmpty()) tools += p.rack.get(i).getCount();
        endRent(env.server, p.pad);
        String text = "Your plot rent at " + site.name + " ended (" + (here ? "not paid" : "away too long") + "). The miners left. " + robots + " mining robots and "
                + tools + " tools or battery packs are in your warehouse section there, with your ore.";
        if (!tell(env.server, p.account, text)) { d.notes.computeIfAbsent(p.account, a -> new ArrayList<>()).add(text); d.setDirty(); }
        return false;
    }

    static void endRent(MinecraftServer s, String pad) {
        Claim c = claim(s, pad);
        release(s, pad, null);
        if (c == null) return;
        c.owner = null; c.ownerName = ""; c.business = ""; c.biz = ""; c.paid = 0; c.partners.clear();
        PropertyData.get(s.overworld()).setDirty();
        PropertyExt.refresh(s.overworld(), c);
    }

    /** What one worker brings up in one game day, by the nation's ore list. Items this build does not have are left out. */
    static List<ItemStack> haul(MineSites.Site site, int units, long seed) {
        List<Object[]> pr = new ArrayList<>();
        for (Object[] e : MineSites.PROFILES.getOrDefault(site.profile, List.of()))
            pr.add(new Object[]{e[0], (Integer) e[1] * (site.quarry() ? 5 : 1)});
        if (site.quarry()) { pr.add(new Object[]{"gold", 10}); pr.add(new Object[]{"titanium", 10}); pr.add(new Object[]{"diamond", 1}); }
        pr.removeIf(e -> item(MineSites.RAW.get((String) e[0])) == null);
        int tot = 0;
        for (Object[] e : pr) tot += (Integer) e[1];
        if (tot == 0) return List.of();
        Map<String, Integer> out = new LinkedHashMap<>();
        Random r = new Random(seed);
        double rockShare = site.quarry() ? 0.25 : 0.30;
        for (int i = 0; i < units; i++) {
            String id;
            if (r.nextDouble() < rockShare) id = site.quarry() ? Mining.rockItem(site.rock) : "minecraft:cobblestone";
            else {
                int k = r.nextInt(tot); String key = (String) pr.get(0)[0];
                for (Object[] e : pr) { k -= (Integer) e[1]; if (k < 0) { key = (String) e[0]; break; } }
                if (!site.quarry() && site.rare != null && r.nextInt(40) == 0 && item(MineSites.RAW.get(site.rare)) != null) key = site.rare;
                id = MineSites.RAW.get(key);
            }
            out.merge(id, 1, Integer::sum);
        }
        List<ItemStack> l = new ArrayList<>();
        for (var e : out.entrySet()) {
            Item it = item(e.getKey());
            if (it != null) for (int left = e.getValue(); left > 0; left -= it.getDefaultMaxStackSize()) l.add(new ItemStack(it, Math.min(left, it.getDefaultMaxStackSize())));
        }
        return l;
    }

    private static Item item(String id) { return id == null ? null : BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElse(null); }

    /** Do all these stacks go into the section as it is? Changes nothing. */
    static boolean fits(List<ItemStack> section, List<ItemStack> in, int cap) {
        int free = cap - section.size();
        List<ItemStack> part = new ArrayList<>();
        for (ItemStack s : section) if (s.isEmpty()) free++; else if (s.getCount() < s.getMaxStackSize()) part.add(s.copy());
        for (ItemStack s : in) {
            int left = s.getCount();
            for (ItemStack t : part) {
                if (left == 0) break;
                if (!ItemStack.isSameItemSameComponents(s, t)) continue;
                int n = Math.min(left, t.getMaxStackSize() - t.getCount());
                t.grow(n); left -= n;
            }
            if (left > 0) { if (free-- <= 0) return false; part.add(s.copyWithCount(left)); }
        }
        return true;
    }

    static double toolMult(OreData.Plot p) {
        double best = 1.0;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.rack.get(i);
            if (!s.isEmpty()) best = Math.max(best, Mining.toolMult(BuiltInRegistries.ITEM.getKey(s.getItem()).toString()));
        }
        return best;
    }

    /** Each worker's share of the output wears the best tool by one; a worn out tool is gone. */
    private static void wear(OreData.Plot p) {
        int at = -1;
        double best = 1.0;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.rack.get(i);
            if (s.isEmpty() || !s.isDamageableItem()) continue;
            double m = Mining.toolMult(BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
            if (m > best) { best = m; at = i; }
        }
        if (at < 0) return;
        ItemStack s = p.rack.get(at);
        if (s.getDamageValue() + 1 >= s.getMaxDamage()) p.rack.set(at, ItemStack.EMPTY); else s.setDamageValue(s.getDamageValue() + 1);
    }

    private static boolean battery(OreData.Plot p) {
        Item bat = item("indcomplex:battery_pack");
        if (bat == null) return true;
        for (int i = 9; i < OreData.RACK; i++) if (p.rack.get(i).is(bat)) { p.rack.get(i).shrink(1); return true; }
        return false;
    }

    /**
     * One game day of work, as much of it as was really there: half a day of a worker brings half a load for half the wage.
     * A worker whose load does not fit (or is over the hourly limit) costs nothing: no wage, no battery, no wear.
     */
    static void period(Env env, OreData d, OreData.Plot p, MineSites.Site site) {
        net.indcomplex.minemgmt.MineHooks.before(env, d, p, site);
        List<ItemStack> mineOut = new ArrayList<>();
        String key = OreApi.key(site.id);
        int cap = OreApi.capacity(key);
        UUID actor = env.person(p.account, p.payer);
        double steps = DAY / STEP, miners = p.minerTime / steps, robots = p.robotTime / steps, mult = Math.max(1.0, p.toolTime / steps);
        // work done away is paid twice (Away)
        double pay = 1 + Math.min(1.0, p.awayTime / (double) DAY);
        p.awayTime = 0;
        p.minerTime = p.robotTime = 0;
        p.toolTime = 0;
        int whole = (int) Math.ceil(miners), made = 0;
        String status = "";
        for (int w = 0; w < whole + (int) Math.ceil(robots); w++) {
            boolean robot = w >= whole;
            double share = Math.min(1.0, robot ? robots - (w - whole) : miners - w);
            int units = (int) Math.round((site.quarry() ? robot ? QUARRY_ROBOT : QUARRY_MINER : robot ? MINE_ROBOT : MINE_MINER) * mult * share);
            List<ItemStack> load = haul(site, units, p.pad.hashCode() * 31L + env.now() * 7 + w);
            long value = 0;
            for (ItemStack s : load) value += Prices.base(Prices.idOf(s.getItem())) * s.getCount();
            if (value > d.capLeft(actor, env.now())) { status = LIMIT; break; }
            if (!fits(env.data.store(p.account, key), load, cap)) { status = FULL; break; }
            if (robot) {
                if (p.robotDays >= 6) {
                    if (!battery(p)) { status = BATTERY; continue; }
                    p.robotDays -= 6;
                }
            } else {
                long wage = Math.round(ShopServer.wage("miner") * share * pay);
                if (env.debit(p.account, actor, wage, "Miner wages: " + site.name) != null) { status = UNPAID; continue; }
                env.wagesPaid(p.account, wage);
            }
            for (ItemStack s : load) mineOut.add(s.copy());
            for (ItemStack s : load) { made += s.getCount(); env.data.insert(p.account, key, s, cap); }
            d.count(actor, env.now(), value);
            if (robot) p.robotDays++;
            wear(p);
        }
        p.lastOut = made;
        p.status = status;
        d.setDirty();
        net.indcomplex.minemgmt.MineHooks.after(env, d, p, site, mineOut);
    }

    // ------------------------------------------------------------------ orders of the players
    static String hire(ServerPlayer pl, Claim c) {
        if (!OreApi.on()) return "Mines and quarries are switched off on this server.";
        if (!runs(pl.server, c, pl.getUUID())) return "Only the owner (or a partner of the company) can hire here.";
        OreData.Plot p = record(pl.server, c);
        if (p.miners.size() >= MAX_MINERS) return "This claim already has " + MAX_MINERS + " miners.";
        p.miners.add(UUID.randomUUID());
        OreData.get(pl.server).setDirty();
        return "Miner hired (" + p.miners.size() + "/" + MAX_MINERS + "), " + money(ShopServer.wage("miner")) + " per game day of work. They carry the ore to the site warehouse.";
    }

    static String dismiss(ServerPlayer pl, Claim c) {
        if (!runs(pl.server, c, pl.getUUID())) return "Only the owner (or a partner of the company) can do that.";
        OreData.Plot p = record(pl.server, c);
        if (p.miners.isEmpty()) return "No miner works this claim.";
        p.miners.remove(p.miners.size() - 1);
        OreData.get(pl.server).setDirty();
        return "A miner was let go (" + p.miners.size() + "/" + MAX_MINERS + ").";
    }

    static String takeRobot(ServerPlayer pl, Claim c) {
        if (!runs(pl.server, c, pl.getUUID())) return "Only the owner (or a partner of the company) can do that.";
        OreData.Plot p = record(pl.server, c);
        if (p.robots <= 0) return "No robot works this claim.";
        p.robots--;
        OreData.get(pl.server).setDirty();
        pl.getInventory().placeItemBackInInventory(new ItemStack(Mining.ROBOT.get()));
        return "You took a mining robot back (" + p.robots + "/" + MAX_ROBOTS + " still working).";
    }

    static String rentPlot(ServerPlayer pl, String pad, boolean company) {
        MinecraftServer s = pl.server;
        ServerLevel ow = s.overworld();
        if (!OreApi.on()) return "Mines and quarries are switched off on this server.";
        Claim c = claim(s, pad);
        MineSites.Site site = siteOfPad(pad);
        if (c == null || site == null) return "There is no such plot.";
        if (c.owner != null) return "That plot is taken.";
        String acc = company ? companyAccount(pl) : pl.getUUID().toString();
        if (acc == null) return "You are not in a company.";
        if (!OreApi.hasAccess(s, acc, site.id)) return "Buy access to " + site.name + " first: /indmine access " + site.id;
        String no = MineBuilder.refuseSale(pl, ow, c);
        if (MineSale.LOADING.equals(no)) MineSale.whenReady(pl, now -> say(now, rentPlot(now, pad, company)));   // one press is enough
        if (no != null) return no;
        String why = PropertyExt.blocked(ow, pl, c);
        if (why != null) return why;
        why = new Env(s, CargoData.get(s)).debit(acc, pl.getUUID(), OreApi.rentPerDay(site), "Plot rent: " + site.name);
        if (why != null) return why;
        c.owner = pl.getUUID(); c.ownerName = pl.getGameProfile().getName(); c.business = ""; c.paid = 0; c.partners.clear();
        c.biz = Env.bizId(acc);
        PropertyData.get(ow).setDirty();
        PropertyExt.refresh(ow, c);
        OreData.Plot p = record(s, c);
        p.rented = true; p.rentUntil = ow.getGameTime() / DAY + 1;
        OreData.get(s).setDirty();
        return "Plot rented at " + site.name + " for " + money(OreApi.rentPerDay(site)) + " per game day (charged while you or your company are online).";
    }

    static String stopRent(ServerPlayer pl, String pad) {
        Claim c = claim(pl.server, pad);
        OreData.Plot p = OreData.get(pl.server).plots.get(pad);
        if (c == null || p == null || !p.rented) return "That plot is not rented.";
        if (!runs(pl.server, c, pl.getUUID())) return "Only who rents it can end that.";
        release(pl.server, pad, pl);
        endRent(pl.server, pad);
        return "Rent ended. Your robots and tools are with you; the warehouse goods stay yours.";
    }

    // ------------------------------------------------------------------ the property tab's side
    /** Before a plot is bought: null = go on, else why not (access comes first). */
    public static String gate(ServerPlayer pl, Claim c) {
        if (!mineClaim(c) || !OreApi.on()) return null;
        MineSites.Site site = siteOfPad(c.key);
        if (site == null) return null;
        String paying = Business.payerOf(pl);
        String acc = paying.isEmpty() ? pl.getUUID().toString() : "biz:" + paying;
        if (OreApi.hasAccess(pl.server, acc, site.id)) return null;
        offer(pl, site);
        return (paying.isEmpty() ? "You need" : Business.payerName(pl) + " needs") + " site access to " + site.name + " first (" + money(OreApi.accessPrice(site)) + ", once). See the chat.";
    }

    /** Before a plot moves between you and your company: the side that gets it needs its own access. null = go on. */
    public static String mayMove(ServerPlayer pl, Claim c, boolean toCompany) {
        if (c == null || c.owner == null || !mineClaim(c) || !OreApi.on()) return null;
        MineSites.Site site = siteOfPad(c.key);
        String acc = toCompany ? companyAccount(pl) : pl.getUUID().toString();
        if (site == null || acc == null || OreApi.hasAccess(pl.server, acc, site.id)) return null;
        offer(pl, site);
        return (toCompany ? "The company needs" : "You need") + " site access to " + site.name + " first. See the chat.";
    }

    /** null = the player may hold a plot here. Mines and quarries ask no standing (a new player starts below 0 with some nations); war does block. */
    public static String warBlock(ServerPlayer pl, String nation) {
        String cit = net.indcomplex.factions.Embassy.citizenOf(pl);
        boolean war = net.indcomplex.war.Director.warWith(pl, nation)
                || !cit.isEmpty() && !cit.equals(nation) && net.indcomplex.factions.Factions.atWar(cit, nation);
        return war ? "You are at war with " + net.indcomplex.factions.Nation.shortName(nation) + ". Make peace first: Tablet > Nations." : null;
    }

    static String tooLow(ServerPlayer pl, MineSites.Site site) {
        String why = warBlock(pl, site.nation);
        return why == null ? null : site.name + ": " + why + " Nothing was charged.";
    }

    static String noShed(MineSites.Site s) {
        return "No warehouse building can stand at " + s.name + " (something is on that land, or people have lived there). Your ore section works without it: "
                + "open it near the site with /indmine store " + s.id + ", or have it trucked from the Dispatch Desk.";
    }

    /** The clickable offer: access, and with it the pick of the warehouse look if a building can go up and nobody picked one yet. */
    static void offer(ServerPlayer pl, MineSites.Site site) {
        String low = tooLow(pl, site);
        if (low != null) { say(pl, low); return; }
        boolean company = companyAccount(pl) != null;
        OreData d = OreData.get(pl.server);
        Boolean shed = MineShed.verdict(pl.server.overworld(), d, site);
        if (shed == null) {   // no price link until it is known whether a building can stand here
            say(pl, site.name + ": the land for the warehouse is being looked at, the offer follows in a few seconds.");
            MineSale.later(pl, () -> MineShed.verdict(pl.server.overworld(), OreData.get(pl.server), site) != null, now -> offer(now, site));
            return;
        }
        boolean none = !shed;
        say(pl, site.name + ": site access " + money(OreApi.accessPrice(site)) + " (once). It gives you a warehouse section here and lets you buy or rent plots.");
        if (none) say(pl, noShed(site));
        Integer look = d.looks.get(site.id);
        boolean choose = !none && look == null;
        MutableComponent line = Component.literal(choose ? "Buy and choose the warehouse building: " : none ? "Buy without a building: " : "Buy (warehouse building: " + MineShed.LOOK_NAMES[look] + "): ");
        int first = look == null ? 0 : look;
        for (int i = 0; i < (choose ? MineShed.LOOKS.length : 1); i++)
            line.append(link("[" + (choose ? MineShed.LOOK_NAMES[i] : "Buy") + "]", "/indmine access " + site.id + " " + (choose ? i : first))).append(" ");
        pl.sendSystemMessage(line);
        if (company) pl.sendSystemMessage(link("[Buy it for your company instead]", "/indmine access " + site.id + " " + first + " company"));
    }

    static String buyAccess(ServerPlayer pl, String siteId, int look, boolean company) {
        MineSites.Site site = MineSites.byId(siteId);
        if (site == null) return "There is no such mine or quarry.";
        String acc = company ? companyAccount(pl) : pl.getUUID().toString();
        if (acc == null) return "You are not in a company.";
        if (OreApi.hasAccess(pl.server, acc, siteId)) return "Already has access to " + site.name + ".";
        String low = tooLow(pl, site);
        if (low != null) return low;
        OreData before = OreData.get(pl.server);
        boolean known = before.shedRefused.contains(siteId) || before.shedLots.contains(siteId);
        Boolean shed = MineShed.verdict(pl.server.overworld(), before, site);
        if (shed == null) {   // one press is enough: bought as soon as the lot has been looked at
            MineSale.later(pl, () -> MineShed.verdict(pl.server.overworld(), OreData.get(pl.server), site) != null, now -> {
                if (OreData.get(now.server).shedRefused.contains(siteId)) offer(now, site);   // no building can stand: the offer says so before any money
                else say(now, buyAccess(now, siteId, look, company));
            });
            return "Looking at the land for the warehouse: the purchase goes through by itself in a few seconds. Nothing is charged before that.";
        }
        if (!shed && !known) return noShed(site) + " Nothing was charged: click again to buy without a building.";
        String why = OreApi.buyAccess(pl.server, acc, pl.getUUID(), siteId);
        if (why != null) return why;
        OreData d = OreData.get(pl.server);
        if (shed) d.looks.putIfAbsent(siteId, Math.floorMod(look, MineShed.LOOKS.length));
        d.setDirty();
        return "Access to " + site.name + " bought. Now buy a plot (Tablet > Property) or rent one at its claim desk." + (shed ? "" : " There is no warehouse building here.");
    }

    public static void sold(ServerPlayer pl, Claim c) {
        if (!mineClaim(c)) return;
        record(pl.server, c);
        release(pl.server, c.key, pl);
    }

    public static void companyClosed(MinecraftServer s, String bizId, UUID owner) {
        if (owner == null) return;
        OreData d = OreData.get(s);
        d.handOver("biz:" + bizId, owner);
        CargoData cargo = CargoData.get(s);
        var stores = cargo.stores.get("biz:" + bizId);
        if (stores != null) for (String key : new ArrayList<>(stores.keySet())) if (OreApi.isKey(key)) {
            for (ItemStack st : stores.remove(key)) cargo.insert(owner.toString(), key, st.copy(), Integer.MAX_VALUE);
            cargo.setDirty();
        }
        var note = d.notes.remove("biz:" + bizId);
        if (note != null) d.notes.computeIfAbsent(owner.toString(), a -> new ArrayList<>()).addAll(note);
    }

    static String statusLine(OreData.Plot p, MineSites.Site site) {
        double mult = toolMult(p);
        long perDay = Math.round((p.miners.size() * (site.quarry() ? QUARRY_MINER : MINE_MINER) + p.robots * (site.quarry() ? QUARRY_ROBOT : MINE_ROBOT)) * mult);
        return "Claim desk: " + p.miners.size() + "/" + MAX_MINERS + " miners, " + p.robots + "/" + MAX_ROBOTS + " robots, tool x" + String.format("%.1f", mult)
                + ", about " + perDay + " items per game day into the site warehouse (top row = tool rack, battery packs below). Wages "
                + money(ShopServer.wage("miner")) + " per miner and day." + (p.rented ? " Rented." : "")
                + (p.status.isEmpty() ? "" : " Stopped: " + p.status + ".") + (OreApi.on() ? "" : " Mines are switched off: nothing is being produced.");
    }
}
