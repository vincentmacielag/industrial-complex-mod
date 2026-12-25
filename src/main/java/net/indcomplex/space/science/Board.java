/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.science;

import net.indcomplex.business.BizData;
import net.indcomplex.business.Business;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.factions.Nation;
import net.indcomplex.moonbase.Base;
import net.indcomplex.space.ConsoleTabs;
import net.indcomplex.space.OwnerKey;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.contracts.Payouts;
import net.indcomplex.space.moon.MoonTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Contracts from the countries. An owner (a player or a company) has offers for the day and up to three open contracts; every
 * member can work on them. A contract leaves the open list before its pay is booked, in the same saved file, so it pays once.
 * Contract tag: {id, tpl, nation, day, state data..: pts, place, pay, left, by}.
 */
final class Board {
    private Board() {}

    static final int OPEN_MOST = 3, PER_DAY = 6, OFFERS = 6, DAY = 24_000;
    static final int MIN_STANDING = -20, FRIEND = 25;

    // ------------------------------------------------------------------ who

    static List<String> owners(ServerPlayer p) {
        List<String> out = new ArrayList<>(List.of("p:" + p.getUUID()));
        for (BizData.Biz b : BizData.get(p.server).of(p.getUUID())) out.add("b:" + b.id);
        return out;
    }
    static List<String> working(ServerPlayer p) {
        List<String> out = new ArrayList<>();
        CompoundTag all = Book.map(Book.root(p.server), "owners");
        for (String k : all.getAllKeys())
            if (!all.getCompound(k).getList("active", Tag.TAG_COMPOUND).isEmpty() && OwnerKey.isMember(k, p.getUUID())) out.add(k);
        return out;
    }
    static ListTag active(MinecraftServer s, String owner) { return Book.list(Book.owner(s, owner), "active"); }
    static CompoundTag find(ListTag l, int id) {
        for (Tag t : l) if (((CompoundTag) t).getInt("id") == id) return (CompoundTag) t;
        return null;
    }
    static Contract.T tpl(CompoundTag c) {
        List<Contract.T> parts = Contract.STAGES.get(c.getString("tpl"));
        return parts == null ? Contract.ALL.get(c.getString("tpl")) : parts.get(Math.max(0, Math.min(parts.size() - 1, c.getInt("stage"))));
    }
    static final int LONG_MOST = 2;
    /** parts of a long mission this person has been paid for */
    static int parts(MinecraftServer s, String owner, String id) { return Book.map(Book.person(s, owner), "parts").getInt(id); }

    /** one open contract and whose it is */
    record Open(String owner, CompoundTag c, Contract.T t) {}
    static List<Open> open(ServerPlayer p, Contract.Type type) {
        List<Open> out = new ArrayList<>();
        for (String o : working(p)) for (Tag x : active(p.server, o)) {
            Contract.T t = tpl((CompoundTag) x);
            if (t != null && (type == null || t.type() == type)) out.add(new Open(o, (CompoundTag) x, t));
        }
        return out;
    }

    // ------------------------------------------------------------------ steps

    static int total(MinecraftServer s, String owner) { return Book.person(s, owner).getInt("total"); }
    static int step(int done) {
        int k = 1;
        while (k < Contract.STEP.length && done >= Contract.STEP[k]) k++;
        return k;
    }
    static boolean did(MinecraftServer s, String owner, String tpl) { return Book.map(Book.person(s, owner), "done").getInt(tpl) > 0; }

    static String refusal(ServerPlayer p, String owner, String nation) {
        int mine = Hooks.standing.get(p, nation);
        String name = Nation.shortName(nation);
        if (mine < MIN_STANDING) return name + " won't deal with you: your standing there is under " + MIN_STANDING + ".";
        for (Nation n : Nation.list()) {
            if (n.id().equals(nation) || !Hooks.atWar.at(nation, n.id())) continue;
            for (Tag x : active(p.server, owner)) if (((CompoundTag) x).getString("nation").equals(n.id()))
                return name + " is at war with " + Nation.shortName(n.id()) + ", and you hold a contract there.";
            if (mine < FRIEND && Hooks.standing.get(p, n.id()) >= FRIEND) return name + " is at war with " + Nation.shortName(n.id()) + ", your friend.";
        }
        return "";
    }

    // ------------------------------------------------------------------ offers

    private static int nextId(MinecraftServer s) {
        CompoundTag r = Book.root(s);
        int id = r.getInt("nextId") + 1;
        r.putInt("nextId", id);
        return id;
    }
    /** goods at list price */
    static long goods(Contract.T t) {
        if (t.type() == Contract.Type.ROCKET) return Prices.base("indcomplex:sample_rocket");
        if (t.type() != Contract.Type.DELIVER && t.type() != Contract.Type.RESCUE) return 0;
        long sum = 0;
        for (int i = 0; i < t.kinds(); i++) sum += Prices.base(full(t.good(i))) * t.count(i);
        return sum;
    }
    static String full(String id) { return id.indexOf(':') < 0 ? "indcomplex:" + id : id; }
    static long pay(Contract.T t) { return t.pay() + Math.round(1.3 * goods(t)); }

    static CompoundTag offer(MinecraftServer s, Contract.T t, String nation, Random r) {
        CompoundTag c = new CompoundTag();
        if (!fill(s, c, t, r)) return null;
        c.putInt("id", nextId(s));
        c.putString("tpl", t.id());
        c.putString("nation", nation);
        if (t.id().equals(Contract.JOINT)) {
            List<String> others = Nation.list().stream().map(Nation::id).filter(n -> !n.equals(nation) && !Hooks.atWar.at(n, nation)).toList();
            if (!others.isEmpty()) c.putString("nation2", others.get(r.nextInt(others.size())));
        }
        return c;
    }
    /** place, points and pay of a contract, or of the next part of a long one: that stays at its place where it can */
    static boolean fill(MinecraftServer s, CompoundTag c, Contract.T t, Random r) {
        for (String k : List.of("pts", "been", "pod")) c.remove(k);
        if (t.at().isEmpty()) c.remove("place");
        else {
            CompoundTag old = c.contains("place") ? Places.get(s, c.getInt("place")) : null;
            if (old == null || !t.at().contains(Places.kind(old))) {
                List<CompoundTag> spots = Places.of(s, x -> t.at().contains(Places.kind(x)));
                if (spots.isEmpty()) return false;
                c.putInt("place", spots.get(r.nextInt(spots.size())).getInt("id"));
            }
        }
        int pts = switch (t.type()) { case SURVEY -> t.n(); case STATION, RESCUE -> 1; case INSTALL -> t.at().isEmpty() ? 1 : 0; default -> 0; };
        if (pts > 0) {
            ListTag l = new ListTag();
            for (int i = 0; i < pts; i++) l.add(point(r, t.area(), l));
            c.put("pts", l);
        }
        c.putLong("pay", pay(t));
        return true;
    }
    /** a point in this kind of country, away from the base sites and from the other points */
    static CompoundTag point(Random r, Contract.Area a, ListTag others) {
        CompoundTag c = new CompoundTag();
        for (int i = 0; ; i++) {
            double w = r.nextDouble() * Math.PI * 2, d = 220 + r.nextDouble() * (a == Contract.Area.HIGHLANDS || a == Contract.Area.ANY ? 500 : 1150);
            int x = MoonTravel.SITE.getX() + (int) (Math.cos(w) * d), z = MoonTravel.SITE.getZ() + (int) (Math.sin(w) * d);
            boolean ok = !Places.baseGround(x, z) && switch (a) {
                case ANY -> true;
                case HIGHLANDS -> MoonRegions.of(x, z) == MoonRegions.Region.HIGHLANDS;
                case MARIA -> MoonRegions.maria(x, z);
                case POLAR -> MoonRegions.polar(x, z);
                case FAR -> MoonRegions.far(x, z);
            };
            for (Tag t : others) ok &= i > 3000 || Math.hypot(((CompoundTag) t).getInt("x") - x, ((CompoundTag) t).getInt("z") - z) > 90;
            if (!ok && i < 20_000) continue;
            c.putInt("x", x);
            c.putInt("z", z);
            return c;
        }
    }

    /** countries out of these that can share a mission with this one */
    static List<String> partners(String nation, List<String> of) { return of.stream().filter(n -> !n.equals(nation) && !Hooks.atWar.at(n, nation)).toList(); }

    /** today's offers for this account, made once a day; the first missions stand on top until they are done */
    static ListTag offers(ServerPlayer p, String owner) {
        MinecraftServer s = p.server;
        CompoundTag o = Book.owner(s, owner);
        ListTag list = Book.list(o, "offers");
        long day = Book.day(s);
        int step = step(total(s, owner));
        List<String> nations = Nation.list().stream().map(Nation::id).filter(n -> refusal(p, owner, n).isEmpty()).toList();
        boolean fresh = !o.contains("day") || o.getLong("day") != day || o.getBoolean("none") && !nations.isEmpty() || o.getInt("step") != step;
        if (fresh) {
            list.removeIf(x -> tpl((CompoundTag) x) == null || !tpl((CompoundTag) x).once());
            o.putLong("day", day);
            o.putInt("step", step);
            o.putBoolean("none", nations.isEmpty());
            Random r = new Random(owner.hashCode() * 31L + day * 1_000_003L + step);
            List<Contract.T> pool = new ArrayList<>(Contract.ALL.values().stream().filter(t -> !t.once() && t.tier() <= step && t.there()).toList());
            for (int i = 0; i < OFFERS && !pool.isEmpty() && !nations.isEmpty(); i++) {
                // half of them from the newest step
                List<Contract.T> top = pool.stream().filter(t -> t.tier() == step).toList();
                Contract.T t = i % 2 == 0 && !top.isEmpty() ? top.get(r.nextInt(top.size())) : pool.get(r.nextInt(pool.size()));
                pool.remove(t);
                CompoundTag c = offer(s, t, nations.get(r.nextInt(nations.size())), r);
                if (c != null) list.add(c);
            }
            Book.dirty(s);
        }
        int at = 0;
        for (Contract.T t : Contract.ALL.values()) {
            if (!t.once()) continue;
            boolean chain = Contract.isLong(t), want = !did(s, owner, t.id()) && (t.after().isEmpty() || did(s, owner, t.after())) && t.tier() <= step;
            int paid = chain ? parts(s, owner, t.id()) : 0;
            if (chain) want &= Contract.STAGES.get(t.id()).stream().allMatch(Contract.T::there);
            for (Tag x : active(s, owner)) want &= !((CompoundTag) x).getString("tpl").equals(t.id());
            CompoundTag have = null;
            for (Tag x : list) if (((CompoundTag) x).getString("tpl").equals(t.id())) have = (CompoundTag) x;
            if (have != null && (!want || !nations.contains(have.getString("nation")) || chain && have.getInt("stage") != paid
                    || have.contains("nation2") && !partners(have.getString("nation"), nations).contains(have.getString("nation2")))) { list.remove(have); have = null; Book.dirty(s); }
            boolean joint = t.id().equals(Contract.JOINT);
            List<String> givers = joint ? nations.stream().filter(n -> !partners(n, nations).isEmpty()).toList() : nations;
            if (want && have == null && !givers.isEmpty()) {
                Random r = new Random(OwnerKey.person(s, owner).hashCode() * 17L + t.id().hashCode());
                have = offer(s, t, givers.get(r.nextInt(givers.size())), r);
                if (have != null && joint) { List<String> with = partners(have.getString("nation"), nations); have.putString("nation2", with.get(r.nextInt(with.size()))); }
                if (have != null && paid > 0) { have.putInt("stage", paid); fill(s, have, tpl(have), r); }
                if (have != null) list.add(Math.min(at, list.size()), have);
                Book.dirty(s);
            }
            if (have != null) at++;
        }
        return list;
    }

    // ------------------------------------------------------------------ taking and giving up

    static int takenToday(MinecraftServer s, String owner) {
        CompoundTag me = Book.person(s, owner);
        return me.getLong("day") == Book.day(s) ? me.getInt("taken") : 0;
    }

    static String accept(ServerPlayer p, String owner, int id) {
        MinecraftServer s = p.server;
        if (!Science.on()) return Science.OFF;
        if (!Book.usable(s)) return "The space records could not be read, so no contract can be taken; the server log says why.";
        if (!OwnerKey.isMember(owner, p.getUUID())) return "Only members can take contracts for " + OwnerKey.name(s, owner) + ".";
        ListTag offers = offers(p, owner);
        CompoundTag c = find(offers, id);
        if (c == null) return "That offer is gone; pick one from the list as it is now.";
        String no = refusal(p, owner, c.getString("nation"));
        if (!no.isEmpty()) return no;
        ListTag open = active(s, owner);
        Contract.T t = tpl(c);
        boolean chain = Contract.isLong(t);
        int same = 0;
        for (Tag x : open) if (Contract.STAGES.containsKey(((CompoundTag) x).getString("tpl")) == chain) same++;
        if (same >= (chain ? LONG_MOST : OPEN_MOST)) return "You already have " + same + (chain ? " long missions" : " open contracts") + ": finish one first.";
        if (c.contains("nation2") && !refusal(p, owner, c.getString("nation2")).isEmpty()) return refusal(p, owner, c.getString("nation2"));
        if (t.type() == Contract.Type.RELAY && !net.indcomplex.space.SpaceConfig.enabled()) return "Rockets are switched off on this server, so nobody can launch a satellite.";
        // one person cannot hold the same first mission twice through two companies
        if (t.once()) for (String k : Book.map(Book.root(s), "owners").getAllKeys())
            if (!k.equals(owner) && OwnerKey.person(s, k).equals(OwnerKey.person(s, owner)))
                for (Tag x : active(s, k)) if (((CompoundTag) x).getString("tpl").equals(t.id())) return "You already have this mission with " + OwnerKey.name(s, k) + ".";
        if (!t.once()) {
            int n = takenToday(s, owner);
            if (n >= PER_DAY) return "You have taken " + PER_DAY + " contracts today (your companies count together). More tomorrow.";
            CompoundTag me = Book.person(s, owner);
            me.putLong("day", Book.day(s));
            me.putInt("taken", n + 1);
        }
        offers.remove(c);
        c.putUUID("by", p.getUUID());
        c.putInt("left", t.days() == 0 ? -1 : t.days() * DAY);
        if (t.type() == Contract.Type.RELAY) c.putString("lastSat", lastSat(s, owner));
        open.add(c);
        Book.dirty(s);
        Book.tell(s, owner, "Contract taken: " + t.title() + " for " + Nation.shortName(c.getString("nation")) + ", " + Money.fmt(c.getLong("pay")) + ".");
        return "";
    }

    static String drop(ServerPlayer p, String owner, int id) {
        MinecraftServer s = p.server;
        if (!Book.usable(s) || !OwnerKey.isMember(owner, p.getUUID())) return "You can't change the contracts of this account.";
        CompoundTag c = find(active(s, owner), id);
        if (c == null) return "That contract is not open any more.";
        boolean boss = c.hasUUID("by") && c.getUUID("by").equals(p.getUUID()) || OwnerKey.person(s, owner).equals("p:" + p.getUUID());
        if (!boss) return "Only who took it, or the owner, can give it up.";
        for (Tag x : Book.list(Book.root(s), "rockets")) if (((CompoundTag) x).getInt("mid") == id) return "The rocket is on its way with this contract: it pays when it lands.";
        Contract.T t = tpl(c);
        close(s, owner, c);
        if (t != null && !t.once()) Book.standing(s, c.getUUID("by"), c.getString("nation"), -2, "Moon contract given up");
        Book.tell(s, owner, "Contract given up: " + (t == null ? "" : t.title()) + (t != null && !t.once() ? ". No pay, and 2 standing lost with " + Nation.shortName(c.getString("nation")) + "." : Contract.isLong(t) ? ". Take it again any time: it goes on where you stopped." : ". You can take it again any time."));
        return "";
    }
    /** off the open list, and nothing of it stays on the Moon */
    private static void close(MinecraftServer s, String owner, CompoundTag c) {
        active(s, owner).remove(c);
        junk(s, c);
        Book.dirty(s);
    }
    private static void junk(MinecraftServer s, CompoundTag c) {
        if (!c.contains("pod")) return;
        CompoundTag j = new CompoundTag();
        j.putLong("p", c.getLong("pod"));
        Book.list(Book.root(s), "junk").add(j);
    }
    private static boolean part(MinecraftServer s, String owner, CompoundTag c, Contract.T t, ServerPlayer by) {
        List<Contract.T> all = Contract.STAGES.get(t.id());
        int at = all.indexOf(t);
        CompoundTag me = Book.person(s, owner), done = Book.map(me, "done"), parts = Book.map(me, "parts");
        boolean pays = done.getInt(t.id()) == 0 && at >= parts.getInt(t.id()), last = at == all.size() - 1;
        if (pays) parts.putInt(t.id(), at + 1);
        long pay = c.getLong("pay");
        if (last) {
            close(s, owner, c);
            if (pays) { me.putInt("total", me.getInt("total") + 1); done.putInt(t.id(), 1); }
        } else {
            junk(s, c);
            c.putInt("stage", at + 1);
            fill(s, c, tpl(c), new Random(c.getInt("id") * 31L + at));
        }
        Book.dirty(s);
        String name = Contract.LONG.get(t.id());
        if (pays) {
            Payouts.award(s, owner, pay);
            UUID who = by != null ? by.getUUID() : c.getUUID("by");
            for (String k : new String[] {"nation", "nation2"}) if (c.contains(k)) Book.standing(s, who, c.getString(k), t.rep(), "Moon mission");
        }
        Book.tell(s, owner, name + ", part " + (at + 1) + " of " + all.size() + " done: " + t.title() + "." + (pays ? " " + Money.fmt(pay) + " and " + t.rep() + " standing. Pay comes under the hourly space pay limit." : ""));
        Book.tell(s, owner, last ? "That was the last part. The whole mission is in the books under your name." : "Next: " + tpl(c).title() + ". " + tpl(c).text());
        return true;
    }

    /** Done. True if it paid: a contract that is no longer open never pays again. */
    static boolean complete(MinecraftServer s, String owner, CompoundTag c, ServerPlayer by) {
        Contract.T t = tpl(c);
        if (t == null || !Book.usable(s) || !active(s, owner).contains(c)) return false;
        if (Contract.isLong(t)) return part(s, owner, c, t, by);
        close(s, owner, c);
        CompoundTag me = Book.person(s, owner), done = Book.map(me, "done");
        int step = step(me.getInt("total"));
        boolean again = t.once() && done.getInt(t.id()) > 0;
        me.putInt("total", me.getInt("total") + 1);
        done.putInt(t.id(), done.getInt(t.id()) + 1);
        Book.dirty(s);
        if (again) return false;
        long pay = c.getLong("pay");
        Payouts.award(s, owner, pay);
        UUID who = by != null ? by.getUUID() : c.getUUID("by");
        Book.standing(s, who, c.getString("nation"), t.rep(), "Moon contract done");
        Book.tell(s, owner, "Contract done: " + t.title() + ". " + Money.fmt(pay) + " from " + Nation.shortName(c.getString("nation"))
                + " and " + t.rep() + " standing. Pay comes under the hourly space pay limit.");
        int now = step(me.getInt("total"));
        if (now > step) Book.tell(s, owner, "New contracts are open: " + Contract.STEP_NAME[now - 1] + ".");
        for (Contract.T n : Contract.ALL.values()) if (n.once() && n.after().equals(t.id())) Book.tell(s, owner, "Next mission: " + n.title() + ". See Tablet, Moon.");
        return true;
    }

    // ------------------------------------------------------------------ progress

    static int has(ServerPlayer p, String id) { return p.getInventory().countItem(Science.item(id)); }
    /** takes the goods only if all of them are there */
    static String take(ServerPlayer p, Contract.T t) {
        for (int i = 0; i < t.kinds(); i++) if (has(p, t.good(i)) < t.count(i))
            return "You carry " + has(p, t.good(i)) + " of " + t.count(i) + " " + Science.words(t.good(i)) + ".";
        for (int i = 0; i < t.kinds(); i++) {
            int left = t.count(i);
            for (int k = 0; k < p.getInventory().getContainerSize() && left > 0; k++) {
                ItemStack st = p.getInventory().getItem(k);
                if (!st.is(Science.item(t.good(i)))) continue;
                int n = Math.min(left, st.getCount());
                st.shrink(n);
                left -= n;
            }
        }
        p.getInventory().setChanged();
        return "";
    }

    static String handIn(ServerPlayer p, String owner, int id) {
        if (!Science.on()) return Science.OFF;
        if (!Book.usable(p.server) || !OwnerKey.isMember(owner, p.getUUID())) return "You can't hand in for this account.";
        CompoundTag c = find(active(p.server, owner), id);
        Contract.T t = c == null ? null : tpl(c);
        if (t == null) return "That contract is not open any more.";
        if (t.type() != Contract.Type.BRING) return "This one is finished on the Moon, not here.";
        if (MoonTravel.where(p) != MoonTravel.Where.EARTH) return "Bring the samples to Earth first, then hand them in.";
        // a store of old samples does not pay again and again: each contract needs a flight
        if (!c.getBoolean("been")) return "Fresh samples only: somebody has to go to the Moon while this contract is open.";
        String no = take(p, t);
        if (!no.isEmpty()) return no;
        return complete(p.server, owner, c, p) ? "" : "That contract is not open any more.";
    }

    /** once a second for a player on the Moon */
    static void visit(ServerPlayer p) {
        for (Open o : open(p, null)) {
            if (o.t.type() == Contract.Type.LAND) complete(p.server, o.owner, o.c, p);
            if (o.t.type() == Contract.Type.BRING && !o.c.getBoolean("been")) { o.c.putBoolean("been", true); Book.dirty(p.server); }
            if (o.t.type() != Contract.Type.SURVEY) continue;
            int seen = 0, n = 0;
            for (Tag x : o.c.getList("pts", Tag.TAG_COMPOUND)) {
                CompoundTag q = (CompoundTag) x;
                n++;
                if (!q.getBoolean("ok") && Math.hypot(q.getInt("x") + 0.5 - p.getX(), q.getInt("z") + 0.5 - p.getZ()) <= 12) {
                    q.putBoolean("ok", true);
                    Book.dirty(p.server);
                    Book.say(p, o.t.title() + ": point surveyed.");
                    p.playNotifySound(net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP, net.minecraft.sounds.SoundSource.PLAYERS, 0.7f, 1f);
                }
                if (q.getBoolean("ok")) seen++;
            }
            if (seen == n) complete(p.server, o.owner, o.c, p);
        }
    }

    private static final String COMMS = "Comms Satellite";
    private static String lastSat(MinecraftServer s, String owner) {
        ListTag l = SpaceData.get(s).bag(SpaceData.BAG_SATELLITES).getList(owner, Tag.TAG_COMPOUND);
        return l.isEmpty() ? "" : l.getCompound(l.size() - 1).getUUID("flight").toString();
    }
    static boolean relayUp(ListTag sats, String after) {
        boolean seen = true;
        int from = 0;
        for (int i = 0; i < sats.size(); i++) if (sats.getCompound(i).hasUUID("flight") && sats.getCompound(i).getUUID("flight").toString().equals(after)) from = i + 1;
        if (!after.isEmpty() && from == 0) seen = sats.size() >= 100;      // the old one fell off the end of a full list
        for (int i = from; seen && i < sats.size(); i++)
            if (sats.getCompound(i).getString("type").equals(COMMS) && sats.getCompound(i).getString("name").equals("yours")) return true;
        return false;
    }

    /** every 100 ticks: the clocks run while a member is online, and what needs no visit is looked up */
    static void slow(MinecraftServer s) {
        CompoundTag all = Book.map(Book.root(s), "owners");
        for (String owner : new ArrayList<>(all.getAllKeys())) {
            ListTag open = all.getCompound(owner).getList("active", Tag.TAG_COMPOUND);
            if (open.isEmpty()) continue;
            if (OwnerKey.isBiz(owner) && Business.nameOf(OwnerKey.bizId(owner)) == null) { inherit(s, all, owner); continue; }
            List<ServerPlayer> here = OwnerKey.online(s, owner);
            if (here.isEmpty()) continue;
            for (Tag x : new ArrayList<>(open)) {
                CompoundTag c = (CompoundTag) x;
                Contract.T t = tpl(c);
                if (t == null) continue;       // written by a newer version: left alone
                if (t.type() == Contract.Type.BASE && Base.owners(s).contains(owner) && Base.powered(Base.record(s, owner))) { complete(s, owner, c, here.get(0)); continue; }
                if (t.type() == Contract.Type.RELAY && relayUp(SpaceData.get(s).bag(SpaceData.BAG_SATELLITES).getList(owner, Tag.TAG_COMPOUND), c.getString("lastSat"))) {
                    complete(s, owner, c, here.get(0));
                    continue;
                }
                if (t.type() == Contract.Type.INSTALL) {
                    net.minecraft.server.level.ServerLevel moon = s.getLevel(MoonTravel.MOON);
                    int[] at = target(s, c, 0, 0);
                    if (moon != null && at != null && net.indcomplex.space.lab.Lab.working(moon, t.good(0), at[0], at[1], Explore.STATION_REACH, owner)) { complete(s, owner, c, here.get(0)); continue; }
                }
                tick(s, owner, c, 100);
            }
        }
    }
    /** runs the clock of one contract; true = it ran out */
    static boolean tick(MinecraftServer s, String owner, CompoundTag c, int ticks) {
        int left = c.getInt("left");
        if (left < 0) return false;
        for (Tag x : Book.list(Book.root(s), "rockets")) if (((CompoundTag) x).getInt("mid") == c.getInt("id")) return false;     // in flight: it will be paid
        c.putInt("left", Math.max(0, left - ticks));
        Book.dirty(s);
        Contract.T t = tpl(c);
        if (left > DAY / 4 && left - ticks <= DAY / 4) Book.tell(s, owner, t.title() + ": 5 minutes left.");
        if (left - ticks > 0) return false;
        close(s, owner, c);
        Book.standing(s, c.getUUID("by"), c.getString("nation"), -1, "Moon contract ran out");
        Book.tell(s, owner, "Too late: " + t.title() + " ran out. No pay, and 1 standing lost with " + Nation.shortName(c.getString("nation")) + ".");
        return true;
    }
    /** a closed company's open contracts go to whoever took them */
    private static void inherit(MinecraftServer s, CompoundTag all, String owner) {
        for (Tag x : new ArrayList<>(all.getCompound(owner).getList("active", Tag.TAG_COMPOUND))) {
            CompoundTag c = (CompoundTag) x;
            if (!c.hasUUID("by")) continue;
            String heir = "p:" + c.getUUID("by");
            CompoundTag n = c.copy();
            if (n.contains("lastSat")) n.putString("lastSat", lastSat(s, heir));
            active(s, heir).add(n);
        }
        all.remove(owner);
        Book.dirty(s);
    }

    // ------------------------------------------------------------------ where to go

    /** the next spot of a contract, or null */
    static int[] target(MinecraftServer s, CompoundTag c, double x, double z) {
        Contract.T t = tpl(c);
        if (t == null) return null;
        if (c.contains("place")) {
            CompoundTag pl = Places.get(s, c.getInt("place"));
            return pl == null ? null : new int[] {pl.getInt("x"), pl.getInt("z")};
        }
        int[] best = null;
        double near = 0;
        for (Tag q : c.getList("pts", Tag.TAG_COMPOUND)) {
            CompoundTag k = (CompoundTag) q;
            if (k.getBoolean("ok")) continue;
            double d = Math.hypot(k.getInt("x") - x, k.getInt("z") - z);
            if (best == null || d < near) { best = new int[] {k.getInt("x"), k.getInt("z")}; near = d; }
        }
        return best;
    }

    // ------------------------------------------------------------------ what the screen shows

    private static String goodsLine(Contract.T t) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < t.kinds(); i++) b.append(i == 0 ? "" : ", ").append(t.count(i)).append(" ").append(Science.words(t.good(i)));
        return b.toString();
    }
    private static String carried(ServerPlayer p, Contract.T t) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < t.kinds(); i++) b.append(i == 0 ? "" : ", ").append(has(p, t.good(i))).append(" of ").append(t.count(i)).append(" ").append(Science.words(t.good(i)));
        return b.toString();
    }
    static CompoundTag row(ServerPlayer p, String owner, CompoundTag c, boolean open) {
        Contract.T t = tpl(c);
        MinecraftServer s = p.server;
        CompoundTag o = new CompoundTag();
        o.putInt("id", c.getInt("id"));
        boolean chain = Contract.isLong(t);
        o.putString("title", chain ? Contract.LONG.get(t.id()) : t.title());
        o.putString("nation", Nation.shortName(c.getString("nation")) + (c.contains("nation2") ? " and " + Nation.shortName(c.getString("nation2")) : ""));
        o.putInt("color", Hooks.factionColor.argb(c.getString("nation")));
        o.putInt("tier", chain ? 5 : t.once() ? 0 : t.tier());
        StringBuilder text = new StringBuilder(chain ? "Part " + (Contract.STAGES.get(t.id()).indexOf(t) + 1) + " of " + Contract.STAGES.get(t.id()).size() + ", " + t.title() + ". " : "").append(t.text());
        if (t.type() == Contract.Type.INSTALL) text.append(" Set it down within ").append(Explore.STATION_REACH).append(" m of the spot, load it and power it (a Solar Mast will do). It stays yours.");
        if (t.type() == Contract.Type.STATION) text.append(" It takes ").append(t.n()).append(" minutes.");
        if (t.type() == Contract.Type.DELIVER || t.type() == Contract.Type.RESCUE) text.append(" You supply: ").append(goodsLine(t)).append(" (paid with it).");
        if (t.type() == Contract.Type.ROCKET) text.append(" The rocket is paid with it.");
        CompoundTag pl = c.contains("place") ? Places.get(s, c.getInt("place")) : null;
        if (pl != null) text.append(" ").append(Places.name(pl)).append(", ").append(MoonRegions.where(pl.getInt("x"), pl.getInt("z"))).append(".");
        else if (t.type() == Contract.Type.STATION || t.type() == Contract.Type.RESCUE || t.type() == Contract.Type.INSTALL) {
            CompoundTag q = c.getList("pts", Tag.TAG_COMPOUND).getCompound(0);
            text.append(" Spot: ").append(MoonRegions.where(q.getInt("x"), q.getInt("z"))).append(".");
        }
        o.putString("text", text.toString());
        o.putString("pay", Money.fmt(c.getLong("pay")) + ", +" + t.rep() + " standing" + (chain ? ". All parts: " + Money.fmt(Contract.STAGES.get(t.id()).stream().mapToLong(Board::pay).sum()) : ""));
        if (!open) {
            o.putString("time", t.days() == 0 ? "no deadline" : t.days() + " days");
            String no = refusal(p, owner, c.getString("nation"));
            if (no.isEmpty() && c.contains("nation2")) no = refusal(p, owner, c.getString("nation2"));
            o.putString("no", no);
            return o;
        }
        int left = c.getInt("left");
        o.putString("time", left < 0 ? "no deadline" : left / 1200 + " min left (runs while one of you is online)");
        String prog = switch (t.type()) {
            case BRING -> (c.getBoolean("been") ? "" : "Go to the Moon for fresh samples. ") + "You carry " + carried(p, t) + ".";
            case SURVEY -> {
                int n = 0;
                for (Tag q : c.getList("pts", Tag.TAG_COMPOUND)) if (((CompoundTag) q).getBoolean("ok")) n++;
                yield n + " of " + t.n() + " points done.";
            }
            case STATION -> Explore.stationWords(s, owner, c.getInt("id"));
            case ROCKET -> {
                for (Tag q : Book.list(Book.root(s), "rockets")) if (((CompoundTag) q).getInt("mid") == c.getInt("id"))
                    yield "The rocket is back in " + (((CompoundTag) q).getInt("left") + 1199) / 1200 + " min.";
                yield "Not launched yet.";
            }
            case INSTALL -> "No " + Science.words(t.good(0)) + " of yours at work there yet.";
            default -> "Not done yet.";
        };
        o.putString("progress", prog);
        o.putBoolean("handin", t.type() == Contract.Type.BRING);
        int[] to = target(s, c, p.getX(), p.getZ());
        if (to != null) { o.putInt("tx", to[0]); o.putInt("tz", to[1]); }
        return o;
    }

    static CompoundTag view(ServerPlayer p, String owner, String note) {
        CompoundTag v = new CompoundTag();
        MinecraftServer s = p.server;
        v.putString("note", note);
        v.putBoolean("on", Science.on() && Book.usable(s));
        if (!v.getBoolean("on")) return v;
        List<String> mine = owners(p);
        if (!mine.contains(owner)) owner = mine.get(0);
        ListTag who = new ListTag();
        for (String k : mine) {
            CompoundTag e = new CompoundTag();
            e.putString("k", k);
            e.putString("n", OwnerKey.name(s, k));
            who.add(e);
        }
        v.put("owners", who);
        v.putString("owner", owner);
        ListTag offers = new ListTag(), open = new ListTag();
        for (Tag x : offers(p, owner)) if (tpl((CompoundTag) x) != null) offers.add(row(p, owner, (CompoundTag) x, false));
        for (Tag x : active(s, owner)) if (tpl((CompoundTag) x) != null) open.add(row(p, owner, (CompoundTag) x, true));
        v.put("offers", offers);
        v.put("active", open);
        v.put("trips", Trips.rows(p, owner));
        int done = total(s, owner), step = step(done);
        v.putString("rank", Contract.STEP_NAME[step - 1] + ". Contracts done: " + done
                + (step < Contract.STEP.length ? " (" + (Contract.STEP[step] - done) + " more for the next step)" : "") + ". Taken today: " + takenToday(s, owner) + " of " + PER_DAY + ".");
        ListTag log = new ListTag();
        CompoundTag mineLog = Places.log(s, p.getUUID());
        for (Tag x : Places.all(s)) {
            CompoundTag c = (CompoundTag) x;
            if (!mineLog.contains("" + c.getInt("id"))) continue;
            CompoundTag e = new CompoundTag();
            e.putString("name", Places.name(c));
            e.putString("kind", Places.kind(c).words);
            e.putString("text", Places.note(c) + Places.logWords(mineLog, c));
            e.putString("where", MoonRegions.where(c.getInt("x"), c.getInt("z")));
            e.putString("by", c.getString("by"));
            e.putInt("x", c.getInt("x"));
            e.putInt("z", c.getInt("z"));
            log.add(e);
        }
        v.put("log", log);
        v.putInt("places", Places.all(s).size());
        ListTag bases = new ListTag();
        for (String k : Base.owners(s)) {
            CompoundTag e = new CompoundTag();
            BlockPos at = Base.site(Base.record(s, k));
            e.putInt("x", at.getX());
            e.putInt("z", at.getZ());
            e.putBoolean("mine", OwnerKey.isMember(k, p.getUUID()));
            bases.add(e);
        }
        v.put("bases", bases);
        if (MoonTravel.where(p) == MoonTravel.Where.MOON) { v.putInt("px", p.getBlockX()); v.putInt("pz", p.getBlockZ()); }
        return v;
    }

    /** the "Moon" tab of the flight console: the open contracts of the console's owner; the button opens the whole board */
    static final class Tab implements ConsoleTabs.Source {
        @Override public CompoundTag state(ServerPlayer p, String owner, BlockPos console) { return view(p, owner, ""); }
        @Override public String act(ServerPlayer p, String owner, BlockPos console, String act, CompoundTag data) { if (act.equals("open")) ScienceNet.open(p); return ""; }
    }
}
