/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizOps;
import net.indcomplex.company.CompanyTypes;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Days;
import net.indcomplex.economy.Money;
import net.indcomplex.factions.FactionData;
import net.indcomplex.factions.Nation;
import net.indcomplex.garrison.HiredGuard;
import net.indcomplex.garrison.Tier;
import net.indcomplex.hq.Outcome;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class Contracts {
    private Contracts() {}
    static final int SHARE = 70, STANDBY_DAYS = 3, MAX_GUARDS = 6;
    static final long PATROL_PAY = 4000;
    static final int PATROL_TICKS = 20 * 60 * 20, PATROL_GUARDS = 2, WITH_YOU = 24, PLACE = 14;

    /** kind "standby" or "patrol"; id goes to the client and back and is looked up again. */
    record Offer(String id, String kind, String client, String name, int guards, BlockPos town) {}

    static int wageShare(int wage) { return wage * SHARE / 100; }

    // ------------------------------------------------------------------ the companies
    /** The security companies this player may act for (owner or partner). */
    static List<BizData.Biz> firms(MinecraftServer s, UUID who) {
        List<BizData.Biz> out = new ArrayList<>();
        for (BizData.Biz b : BizData.get(s).of(who)) if (b.role(who) >= BizData.PARTNER && MilCompany.TYPE.equals(CompanyTypes.typeOf(s, b.id))) out.add(b);
        return out;
    }
    private static CompoundTag of(MinecraftServer s, String key) { return BaseData.get(s).contracts.getOrDefault(key, new CompoundTag()); }
    static CompoundTag standby(MinecraftServer s, String firm) { return of(s, firm).getCompound("standby"); }
    static CompoundTag patrol(MinecraftServer s, UUID who) { return of(s, "p:" + who).getCompound("run"); }
    static long earned(MinecraftServer s, String firm) { return of(s, firm).getLong("earned"); }
    static boolean patrolledToday(MinecraftServer s, UUID who) { CompoundTag t = of(s, "p:" + who); return t.contains("paidDay") && t.getLong("paidDay") >= Days.of(s.overworld()); }

    private static void save(MinecraftServer s, String key, CompoundTag t) { BaseData d = BaseData.get(s); d.contracts.put(key, t); d.setDirty(); }

    // ------------------------------------------------------------------ offers
    /** Today's offers: up to three nations that like the player, and one company of the mod. The same all day, whoever asks. */
    static List<Offer> offers(ServerPlayer p) {
        MinecraftServer s = p.server;
        FactionData f = FactionData.get(s.overworld());
        long day = Days.of(s.overworld());
        List<Offer> out = new ArrayList<>();
        List<Nation> like = new ArrayList<>(Nation.list());
        like.removeIf(n -> f.getStanding(p.getUUID(), n.id()) < 0);
        like.sort(Comparator.<Nation>comparingInt(n -> -f.getStanding(p.getUUID(), n.id())).thenComparing(Nation::id));
        List<Companies.Company> firms = Companies.ALL.values().stream().filter(c -> c.kind() == Companies.Kind.ISSUER).toList();
        if (!firms.isEmpty()) {
            Companies.Company c = firms.get((int) Math.floorMod(day * 7, (long) firms.size()));
            out.add(new Offer("s:" + c.id() + ":1", "standby", c.id(), c.name(), 1, null));
        }
        for (int i = 0; i < 3 && i < like.size(); i++) {
            Nation n = like.get(i);
            int guards = Math.min(MAX_GUARDS, 2 + 2 * i);
            out.add(new Offer("s:" + n.id() + ":" + guards, "standby", n.id(), n.name(), guards, null));
        }
        int patrols = 0;
        for (Nation n : like) {
            BlockPos town = town(f, n.id(), p.blockPosition());
            if (town == null || patrols++ >= 3) continue;
            out.add(new Offer("p:" + n.id(), "patrol", n.id(), n.name(), PATROL_GUARDS, town));
        }
        return out;
    }
    /** The nation's town nearest to the player, from the saved list. */
    private static BlockPos town(FactionData f, String nation, BlockPos from) {
        BlockPos best = null;
        for (FactionData.Site t : f.sites) {
            if (!t.nation().equals(nation)) continue;
            BlockPos q = new BlockPos(t.x(), t.y(), t.z());
            if (best == null || flat(q, from) < flat(best, from)) best = q;
        }
        return best;
    }
    private static double flat(BlockPos a, BlockPos b) { double x = a.getX() - b.getX(), z = a.getZ() - b.getZ(); return x * x + z * z; }

    static List<BlockPos> places(BlockPos town) { return List.of(town.offset(-22, 0, -18), town.offset(22, 0, -18), town.offset(0, 0, 26)); }

    // ------------------------------------------------------------------ buttons
    static Outcome accept(ServerPlayer p, String firmId, String id) {
        MinecraftServer s = p.server;
        BizData.Biz b = null;
        List<BizData.Biz> mine = firms(s, p.getUUID());
        for (BizData.Biz x : mine) if (firmId.isEmpty() || x.id.equals(firmId)) { b = x; break; }
        if (b == null) return Outcome.no(mine.isEmpty() ? "Only a security company takes contracts. Found one first: Contracts page, \"Found your security company\"."
                : "Only the owner or a partner of that company can take contracts.");
        Offer o = null;
        for (Offer x : offers(p)) if (x.id().equals(id)) o = x;
        if (o == null) return Outcome.no("That contract is no longer offered. New ones come each game day.");
        if (o.kind().equals("standby")) {
            if (!standby(s, b.id).isEmpty()) return Outcome.no(b.name + " already has a standby contract. It can take the next one when this one is over, or give it up first.");
            CompoundTag c = new CompoundTag();
            c.putString("client", o.client()); c.putString("name", o.name()); c.putInt("n", o.guards());
            c.putLong("day", Days.of(s.overworld())); c.putInt("left", STANDBY_DAYS); c.put("seen", new CompoundTag());
            CompoundTag all = of(s, b.id).copy();
            all.put("standby", c);
            save(s, b.id, all);
            return Outcome.yes("Accepted for " + b.name + ": keep " + guards(o.guards()) + ", Trained or Elite, at guard posts for " + STANDBY_DAYS + " days. Only guards of the owner and partners count.");
        }
        CompoundTag old = of(s, "p:" + p.getUUID()).copy();
        if (patrolledToday(s, p.getUUID())) return Outcome.no("You already did today's patrol. One a day is the most, over all your companies.");
        if (!old.getCompound("run").isEmpty()) return Outcome.no("You are already on a patrol for " + old.getCompound("run").getString("name") + ". Finish it or give it up first.");
        CompoundTag c = new CompoundTag();
        c.putString("firm", b.id); c.putString("client", o.client()); c.putString("name", o.name()); c.putInt("next", 0);
        c.putLongArray("pts", places(o.town()).stream().mapToLong(BlockPos::asLong).toArray());
        c.putLong("until", s.overworld().getGameTime() + PATROL_TICKS);
        old.put("run", c);
        save(s, "p:" + p.getUUID(), old);
        BlockPos q = BlockPos.of(c.getLongArray("pts")[0]);
        return Outcome.yes("Patrol accepted. Give " + PATROL_GUARDS + " guards the Follow order (Security app), then go to place 1 of 3 at " + q.getX() + ", " + q.getZ() + ". You have 20 minutes.");
    }

    static Outcome drop(ServerPlayer p, String firmId, String kind) {
        MinecraftServer s = p.server;
        if (kind.equals("patrol")) {
            CompoundTag t = of(s, "p:" + p.getUUID()).copy();
            if (t.getCompound("run").isEmpty()) return Outcome.no("You are not on a patrol.");
            t.remove("run");
            save(s, "p:" + p.getUUID(), t);
            return Outcome.yes("Patrol given up. It costs nothing and you can take another one today.");
        }
        for (BizData.Biz b : firms(s, p.getUUID())) {
            if (!firmId.isEmpty() && !b.id.equals(firmId) || standby(s, b.id).isEmpty()) continue;
            end(s, b.id);
            return Outcome.yes("Standby contract given up. Finished days stay paid, today is not paid.");
        }
        return Outcome.no("There is no standby contract to give up.");
    }
    private static void end(MinecraftServer s, String firm) {
        CompoundTag t = of(s, firm).copy();
        t.remove("standby");
        save(s, firm, t);
    }
    /** A closed company: its line goes, and so do patrols walked for it. */
    static void closed(BaseData d, String firm) {
        boolean any = d.contracts.remove(firm) != null;
        for (var e : d.contracts.entrySet()) if (e.getKey().startsWith("p:") && e.getValue().getCompound("run").getString("firm").equals(firm)) { e.getValue().remove("run"); any = true; }
        if (any) d.setDirty();
    }

    static String guards(int n) { return n == 1 ? "1 guard" : n + " guards"; }

    // ------------------------------------------------------------------ every 10 seconds
    static void tick(MinecraftServer s) {
        BaseData d = BaseData.get(s);
        if (d.contracts.isEmpty()) return;
        long day = Days.of(s.overworld());
        for (String key : new ArrayList<>(d.contracts.keySet())) {
            if (key.startsWith("p:")) { ServerPlayer p = player(s, key); if (!patrol(s, id(key)).isEmpty()) walk(s, p, id(key)); }
            else if (!standby(s, key).isEmpty()) stand(s, key, day);
        }
    }
    private static UUID id(String key) { return UUID.fromString(key.substring(2)); }
    private static ServerPlayer player(MinecraftServer s, String key) { return s.getPlayerList().getPlayer(id(key)); }

    static void stand(MinecraftServer s, String firm, long day) {
        BizData bd = BizData.get(s);
        BizData.Biz b = bd.biz.get(firm);
        if (b == null) { closed(BaseData.get(s), firm); return; }
        CompoundTag c = standby(s, firm);
        if (!MilCompany.TYPE.equals(CompanyTypes.typeOf(s, firm))) { end(s, firm); tell(s, b, "The standby contract ended: " + b.name + " is not a security company any more."); return; }
        if (day != c.getLong("day")) { if (settle(s, bd, b, c, day)) return; c = standby(s, firm); }
        CompoundTag seen = c.getCompound("seen");
        if (seen.size() >= c.getInt("n")) return;
        boolean more = false;
        for (Map.Entry<String, BaseData.Post> e : BaseData.get(s).posts.entrySet()) {
            BaseData.Post post = e.getValue();
            String who = post.staff.toString();
            if (seen.contains(who) || b.role(post.owner) < BizData.PARTNER || !(s.overworld().getEntity(post.staff) instanceof HiredGuard g)) continue;
            if (!ready(g, post.at) || taken(s, firm, who)) continue;
            seen.putInt(who, g.wage());
            more = true;
            if (seen.size() >= c.getInt("n")) break;
        }
        if (more) { c.put("seen", seen); BaseData.get(s).setDirty(); }
    }
    static boolean ready(HiredGuard g, BlockPos post) {
        return g.isAlive() && !g.free && g.tier >= Tier.TRAINED.ordinal() && g.owedDays() == 0 && g.blockPosition().distSqr(post) <= 16;
    }
    /** One guard, one contract a day. */
    private static boolean taken(MinecraftServer s, String firm, String guard) {
        for (var e : BaseData.get(s).contracts.entrySet())
            if (!e.getKey().equals(firm) && !e.getKey().startsWith("p:") && e.getValue().getCompound("standby").getCompound("seen").contains(guard)) return true;
        return false;
    }
    static long due(CompoundTag seen) { long n = 0; for (String k : seen.getAllKeys()) n += wageShare(seen.getInt(k)); return n; }

    /** A day is over. True when the contract ended with it. */
    private static boolean settle(MinecraftServer s, BizData bd, BizData.Biz b, CompoundTag c, long day) {
        CompoundTag seen = c.getCompound("seen");
        long pay = due(seen);
        int gone = (int) Math.max(1, Math.min(STANDBY_DAYS, day - c.getLong("day"))), left = c.getInt("left") - gone;
        CompoundTag all = of(s, b.id).copy();
        all.putLong("earned", all.getLong("earned") + pay);
        CompoundTag n = c.copy();
        n.putLong("day", day); n.putInt("left", left); n.putLong("earned", c.getLong("earned") + pay); n.put("seen", new CompoundTag());
        if (left > 0) all.put("standby", n); else all.remove("standby");
        save(s, b.id, all);   // before the money: a day can never be paid twice
        BizOps.income(bd, b, null, pay, "Contract #standby for " + c.getString("name"), day);
        tell(s, b, c.getString("name") + ": " + (pay > 0 ? guards(seen.size()) + " of " + c.getInt("n") + " stood ready, " + Money.fmt(pay) + " to " + b.name + "."
                : "nobody stood ready, so nothing was paid. Put Trained or Elite guards at posts and stay near.")
                + (left > 0 ? " " + left + (left == 1 ? " day" : " days") + " left." : " The contract is done."));
        return left <= 0;
    }
    private static void tell(MinecraftServer s, BizData.Biz b, String say) {
        for (UUID u : b.members.keySet()) { ServerPlayer p = b.role(u) >= BizData.PARTNER ? s.getPlayerList().getPlayer(u) : null; if (p != null) say(p, say); }
    }
    private static void say(ServerPlayer p, String s) { p.sendSystemMessage(Component.literal("[Security company] " + s)); }

    // ------------------------------------------------------------------ patrol
    private static void walk(MinecraftServer s, ServerPlayer p, UUID who) {
        CompoundTag run = patrol(s, who);
        if (s.overworld().getGameTime() > run.getLong("until")) {
            CompoundTag t = of(s, "p:" + who).copy();
            t.remove("run");
            save(s, "p:" + who, t);
            if (p != null) say(p, "The patrol for " + run.getString("name") + " took longer than 20 minutes, so it is not paid. You can take another one.");
            return;
        }
        if (p == null || !p.isAlive() || p.isSpectator() || p.level().dimension() != Level.OVERWORLD) return;
        BlockPos q = BlockPos.of(run.getLongArray("pts")[run.getInt("next")]);
        if (flat(p.blockPosition(), q) > PLACE * PLACE) return;
        reached(p, following((ServerLevel) p.level(), p));
    }
    static int following(ServerLevel lv, ServerPlayer p) {
        return lv.getEntitiesOfClass(HiredGuard.class, new AABB(p.blockPosition()).inflate(WITH_YOU),
                g -> g.isAlive() && !g.free && g.order == HiredGuard.O_FOLLOW && p.getUUID().equals(g.ownerId())).size();
    }
    static void reached(ServerPlayer p, int guards) {
        MinecraftServer s = p.server;
        String key = "p:" + p.getUUID();
        CompoundTag t = of(s, key).copy(), run = t.getCompound("run");
        if (run.isEmpty()) return;
        long[] pts = run.getLongArray("pts");
        int next = run.getInt("next");
        if (guards < PATROL_GUARDS) {
            p.displayClientMessage(Component.literal("Patrol: " + guards + " of " + PATROL_GUARDS + " guards are with you. Give them the Follow order and wait for them here."), true);
            return;
        }
        if (++next < pts.length) {
            run.putInt("next", next);
            t.put("run", run);
            save(s, key, t);
            BlockPos q = BlockPos.of(pts[next]);
            say(p, "Place " + next + " of " + pts.length + " checked. Go on to " + q.getX() + ", " + q.getZ() + ".");
            return;
        }
        t.remove("run");
        BizData bd = BizData.get(s);
        BizData.Biz b = bd.biz.get(run.getString("firm"));
        if (b == null || b.role(p.getUUID()) < BizData.PARTNER) { save(s, key, t); say(p, "The company this patrol was for is not yours any more, so it is not paid."); return; }
        long day = Days.of(s.overworld());
        if (patrolledToday(s, p.getUUID())) { save(s, key, t); return; }
        t.putLong("paidDay", day);
        save(s, key, t);
        CompoundTag f = of(s, b.id).copy();
        f.putLong("earned", f.getLong("earned") + PATROL_PAY);
        save(s, b.id, f);
        BizOps.income(bd, b, p.getUUID(), PATROL_PAY, "Contract #patrol for " + run.getString("name"), day);
        say(p, "Patrol done. " + run.getString("name") + " paid " + Money.fmt(PATROL_PAY) + " to " + b.name + ".");
    }

    // ------------------------------------------------------------------ what the pages show
    /** One contract as the screen and My Company show it. state: offer, running or closed (closed = shown grey with the reason in detail). */
    record Card(String id, String kind, String title, String detail, String state, String alert, BlockPos go) {
        CompoundTag tag() {
            CompoundTag t = new CompoundTag();
            t.putString("id", id); t.putString("kind", kind); t.putString("title", title); t.putString("detail", detail); t.putString("state", state); t.putString("alert", alert);
            if (go != null) t.putLong("go", go.asLong());
            return t;
        }
    }
    static List<Card> cards(ServerPlayer p, String firm) {
        MinecraftServer s = p.server;
        List<Card> out = new ArrayList<>();
        CompoundTag c = standby(s, firm), run = patrol(s, p.getUUID());
        if (!c.isEmpty()) {
            int have = c.getCompound("seen").size(), n = c.getInt("n"), left = c.getInt("left");
            out.add(new Card("standby", "standby", "Standby for " + c.getString("name"), have + " of " + n + " guards counted today, " + Money.fmt(due(c.getCompound("seen")))
                    + " so far. " + left + (left == 1 ? " day" : " days") + " left, " + Money.fmt(c.getLong("earned")) + " earned.", "running",
                    have >= n ? "" : "Standby contract: " + (n - have) + " more Trained or Elite " + (n - have == 1 ? "guard" : "guards") + " needed at posts today", null));
        }
        if (!run.isEmpty()) {
            int next = run.getInt("next");
            BlockPos q = BlockPos.of(run.getLongArray("pts")[next]);
            out.add(new Card("patrol", "patrol", "Patrol for " + run.getString("name"), "Next: place " + (next + 1) + " of 3 at " + q.getX() + ", " + q.getZ() + ", with "
                    + PATROL_GUARDS + " guards following you. " + Math.max(1, (run.getLong("until") - s.overworld().getGameTime()) / 1200) + " minutes left.", "running", "", q));
        }
        boolean walked = patrolledToday(s, p.getUUID());
        for (Offer o : offers(p)) {
            if (o.kind().equals("standby")) {
                if (c.isEmpty()) out.add(new Card(o.id(), "standby", "Standby: " + guards(o.guards()) + " for " + o.name(), STANDBY_DAYS + " days. Pays " + SHARE + "% of the wages of guards who stand at your posts: "
                        + Money.fmt((long) o.guards() * wageShare(Tier.TRAINED.wage)) + " a day with Trained, " + Money.fmt((long) o.guards() * wageShare(Tier.ELITE.wage)) + " with Elite. Rookies do not count.", "offer", "", null));
            } else if (run.isEmpty()) {
                long far = Math.round(Math.sqrt(flat(o.town(), p.blockPosition())));
                out.add(new Card(o.id(), "patrol", "Patrol in " + o.name() + ": " + Money.fmt(PATROL_PAY), walked ? "You already did today's patrol. Come back tomorrow."
                        : "Walk 3 places in their town with " + PATROL_GUARDS + " of your guards, in 20 minutes. " + String.format("%,d", far) + " blocks away.", walked ? "closed" : "offer", "", null));
            }
        }
        return out;
    }
}
