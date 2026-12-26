/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.command.CommandData;
import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.compound.Compounds;
import net.indcomplex.compound.Mannable;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.garrison.GarrisonData;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.garrison.HiredGuard;
import net.indcomplex.garrison.Respawns;
import net.indcomplex.garrison.Tier;
import net.indcomplex.hq.Outcome;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

public final class Posts {
    private Posts() {}
    static final String TODO = "This part of the base service is not finished yet.";
    /** people looked after per second */
    private static final int PER_TICK = 8;

    /** post.assign, post.clear, post.quote, post.fill. */
    static Outcome act(ServerPlayer p, GuardSites.Site site, String action, CompoundTag data) {
        switch (action) {
            case "post.assign" -> { return assign(p, site, data.getString("spot"), id(data, "staff")); }
            case "post.clear" -> { return clear(p, site, data.getString("spot")); }
            case "post.quote" -> {
                int tier = tier(data);
                Quote q = quote(p.server, p.getUUID(), site, tier);
                ASKED.put(p, new Asked(site.key(), tier, q));
                return q.posts == 0 ? Outcome.yes("No empty post to fill here.") : Outcome.yes(say(q, tier));
            }
            case "post.fill" -> { return fill(p, site, tier(data), data.getLong("price")); }
            default -> { return Outcome.no("Unknown order."); }
        }
    }
    static UUID id(CompoundTag t, String key) {
        if (t.hasUUID(key)) return t.getUUID(key);
        try { return UUID.fromString(t.getString(key)); } catch (IllegalArgumentException e) { return null; }
    }
    private static int tier(CompoundTag t) { return Math.max(0, Math.min(Tier.values().length - 1, t.getInt("tier"))); }
    static String money(long n) { return "$" + String.format(java.util.Locale.ROOT, "%,d", n); }

    // ------------------------------------------------------------------ one post
    private static Outcome assign(ServerPlayer p, GuardSites.Site site, String key, UUID staff) {
        MinecraftServer s = p.server;
        ServerLevel ow = s.overworld();
        BaseData d = BaseData.get(s);
        GarrisonData g = GarrisonData.get(ow);
        UUID me = p.getUUID();
        BaseSpot spot = BaseSpots.find(s, site, key);
        if (spot == null) return Outcome.no("That spot is gone.");
        if (spot.kind() != SpotKind.GUARD && spot.kind() != SpotKind.MOUNT) return Outcome.no("Nobody stands there: this spot is for a sentry turret.");
        CompoundTag r = staff == null ? null : g.roster.get(staff);
        GarrisonData.Ticket k = r == null ? ticket(g, staff) : null;
        if (r == null && k == null || !me.equals(r != null ? r.getUUID("o") : k.owner)) return Outcome.no("Pick one of your own guards.");
        if (!(r != null ? r.getString("k") : k.kind).equals("guard")) return Outcome.no("Only guards stand posts.");
        String name = r != null ? r.getString("n") : k.name;
        BaseData.Post held = d.posts.get(key);
        if (held != null && held.staff.equals(staff)) return Outcome.yes(name + " already has this post.");
        if (held != null && !held.owner.equals(me)) return Outcome.no(spot.label() + " is held by a partner's guard, " + name(g, held.staff) + ".");
        String why = BaseSpots.why(ow, spot);
        BlockPos gun = null;
        if (spot.kind() == SpotKind.MOUNT) {
            CompoundDevice w = weapon(s, spot);
            if (w == null) return Outcome.no(why.equals(BaseSpots.FAR) ? why + "." : "No weapon stands there yet. Install one first.");
            if (!me.equals(w.owner())) return Outcome.no("That weapon belongs to a partner. Only his own guards can man it.");
            gun = w.devicePos();
        } else if (!why.isEmpty()) return Outcome.no(why + ".");
        if (locked(ow).contains(staff)) return Outcome.no("The lockdown holds " + name + ". Lift it first.");
        BlockPos from = r != null ? r.contains("s") ? BlockPos.of(r.getLong("s")) : null : k.anchor();
        if (!site.contains(from) && GuardSites.count(s, site) >= GuardSites.cap(s, site)) return Outcome.no(site.name() + " is full: no room for another guard there.");
        if (r != null) {
            if (ow.getEntity(staff) instanceof HiredGuard h && h.isAlive()) {
                boolean ok = gun == null ? h.orderPost(spot.at(), spot.facing(), spot.raised()) : h.orderCrewPost(gun, spot.at(), spot.facing(), spot.raised());
                if (!ok) return Outcome.no(h.orderRefused.isEmpty() ? "He can't go there: that is not your land." : h.orderRefused);
                g.note(staff, h);
            } else if (!site.contains(from)) return Outcome.no(name + " is far away on another site. Go there and send him from there.");
        } else { write(k.profile, spot, gun); g.setDirty(); }
        release(s, staff);
        hold(d, spot, staff, me);
        return Outcome.yes(name + (k != null ? " takes this post when he reports: " : " goes to his post: ") + spot.label() + ".");
    }
    private static void hold(BaseData d, BaseSpot spot, UUID staff, UUID owner) {
        d.posts.values().removeIf(x -> x.staff.equals(staff));   // one post each
        BaseData.Post x = new BaseData.Post();
        x.staff = staff; x.owner = owner; x.kind = spot.kind(); x.at = spot.at(); x.facing = spot.facing(); x.raised = spot.raised();
        d.posts.put(spot.key(), x);
        d.setDirty();
    }
    /** The post in the profile of somebody who has not reported yet. */
    private static void write(CompoundTag profile, BaseSpot spot, BlockPos gun) {
        profile.putLong("post", spot.at().asLong()); profile.putLong("site", spot.at().asLong());
        profile.putInt("pface", spot.facing().get3DDataValue()); profile.putBoolean("praised", spot.raised()); profile.remove("phand");
        profile.putInt("order", gun == null ? HiredGuard.O_GUARD : HiredGuard.O_CREW);
        profile.putLongArray("route", new long[0]);
        if (gun == null) profile.remove("gun"); else profile.putLong("gun", gun.asLong());
    }

    private static Outcome clear(ServerPlayer p, GuardSites.Site site, String key) {
        BaseData d = BaseData.get(p.server);
        BaseData.Post x = d.posts.get(key);
        if (x == null || !site.contains(x.at)) return Outcome.no("Nobody has that post.");
        Claim land = PropertyData.get(p.server.overworld()).claimAt(x.at.getX(), x.at.getZ());
        if (!x.owner.equals(p.getUUID()) && (land == null || !p.getUUID().equals(land.owner))) return Outcome.no("That is a partner's guard. Only he or the owner of the land can take him off.");
        String name = name(GarrisonData.get(p.server.overworld()), x.staff);
        drop(p.server, key, x);
        return Outcome.yes(name + " is off his post and guards the yard.");
    }
    /** Frees the post; the one who held it becomes a normal guard on the ground of that site. */
    private static void drop(MinecraftServer s, String key, BaseData.Post x) {
        ServerLevel ow = s.overworld();
        BaseData d = BaseData.get(s);
        d.posts.remove(key);
        d.setDirty();
        GarrisonData g = GarrisonData.get(ow);
        GarrisonData.Ticket k = ticket(g, x.staff);
        if (k != null) { for (String f : new String[]{"post", "pface", "praised", "phand", "gun"}) k.profile.remove(f); k.profile.putInt("order", HiredGuard.O_GUARD); g.setDirty(); }
        if (!(ow.getEntity(x.staff) instanceof HiredGuard h) || !h.isAlive() || !h.posted()) return;
        GuardSites.Site site = GuardSites.at(s, x.owner, x.at);
        BlockPos yard = site == null ? null : GuardSites.spot(ow, site);
        if (!h.orderGuard(yard != null ? yard : h.blockPosition())) h.orderFollow();
        else if (x.raised && yard != null) h.teleportTo(yard.getX() + .5, yard.getY(), yard.getZ() + .5);   // nobody climbs down a ladder
        g.note(x.staff, h);
    }

    // ------------------------------------------------------------------ all posts
    /** What "Fill all empty posts" would do now: free guards used first, the rest hired. hire = one time, wage = more per day. noRoom = posts left empty by the site limit. */
    public record Quote(int posts, int own, int hired, long hire, int wage, int noRoom) {}
    private record Asked(String site, int tier, Quote quote) {}
    private static final Map<ServerPlayer, Asked> ASKED = new WeakHashMap<>();

    private record Plan(List<BaseSpot> spots, List<UUID> own, Quote quote) {}

    public static Quote quote(MinecraftServer s, UUID who, GuardSites.Site site, int tier) { return plan(s, who, site, tier).quote; }

    private static Plan plan(MinecraftServer s, UUID who, GuardSites.Site site, int tier) {
        ServerLevel ow = s.overworld();
        BaseData d = BaseData.get(s);
        GarrisonData g = GarrisonData.get(ow);
        List<BaseSpot> open = new ArrayList<>();
        for (BaseSpot x : BaseSpots.of(s, site)) {
            if (d.posts.containsKey(x.key())) continue;
            if (x.kind() == SpotKind.GUARD && BaseSpots.why(ow, x).isEmpty()) open.add(x);
            else if (x.kind() == SpotKind.MOUNT) {
                CompoundDevice w = weapon(s, x);
                if (w instanceof Mannable m && who.equals(w.owner()) && m.crew() == null) open.add(x);
            }
        }
        open.sort(Comparator.comparingInt(Posts::rank));
        Set<UUID> busy = locked(ow);
        for (BaseData.Post x : d.posts.values()) busy.add(x.staff);
        List<UUID> own = new ArrayList<>();
        g.roster.forEach((id, r) -> {
            if (who.equals(r.getUUID("o")) && r.getString("k").equals("guard") && r.getBoolean("idle") && r.contains("s") && site.contains(BlockPos.of(r.getLong("s"))) && !busy.contains(id)) own.add(id);
        });
        for (GarrisonData.Ticket k : g.tickets) if (who.equals(k.owner) && k.kind.equals("guard") && (!k.profile.contains("pface") || k.profile.getBoolean("phand")) && !busy.contains(k.id) && site.contains(k.anchor())) own.add(k.id);
        int mine = Math.min(own.size(), open.size());
        int room = Math.max(0, Math.min(GuardSites.cap(s, site) - GuardSites.count(s, site), GuardSites.PLAYER_MAX - g.staffCount(who)));
        int hired = Math.min(room, open.size() - mine);
        Tier t = Tier.of(tier);
        return new Plan(open, own, new Quote(open.size(), mine, hired, (long) hired * t.hire, hired * t.wage, open.size() - mine - hired));
    }
    /** Gates first, then towers, weapons, doors, walls, roofs. */
    private static int rank(BaseSpot x) {
        String l = x.label().toLowerCase(java.util.Locale.ROOT);
        return l.startsWith("gate,") || l.startsWith("above the gate") ? 0 : l.startsWith("tower") ? 1 : x.kind() == SpotKind.MOUNT ? 2 : l.startsWith("wall") ? 4 : l.startsWith("roof") ? 5 : 3;
    }
    private static String say(Quote q, int tier) {
        Tier t = Tier.of(tier);
        return q.posts + (q.posts == 1 ? " empty post: " : " empty posts: ") + q.own + " of your guards without a post, " + q.hired + " new " + t.title.toLowerCase(java.util.Locale.ROOT)
                + (q.hired == 1 ? " guard" : " guards") + " for " + money(q.hire) + " now and " + money(q.wage) + " a day." + (q.noRoom > 0 ? " " + q.noRoom + " stay empty: the staff limit is reached." : "");
    }

    /** price = what the screen showed. Another price now: nothing happens and the new one is sent. */
    private static Outcome fill(ServerPlayer p, GuardSites.Site site, int tier, long price) {
        MinecraftServer s = p.server;
        ServerLevel ow = s.overworld();
        UUID me = p.getUUID();
        if (!GuardSites.on()) return Outcome.no("Guards can't be hired for a site on this server now.");
        Plan plan = plan(s, me, site, tier);
        Quote q = plan.quote;
        if (q.posts == 0) { ASKED.remove(p); return Outcome.no("No empty post to fill here."); }
        if (q.hire != price) { ASKED.put(p, new Asked(site.key(), tier, q)); return Outcome.no("That changed, nothing was charged. " + say(q, tier)); }
        if (q.own + q.hired == 0) return Outcome.no("The staff limit is reached: nobody more fits here.");
        Tier t = Tier.of(tier);
        if (q.hire > 0 && !Hooks.charge.charge(p, q.hire, "Hire " + q.hired + " guards for " + site.name())) return Outcome.no("Not enough money: " + money(q.hire) + " for " + q.hired + " guards.");
        BaseData d = BaseData.get(s);
        GarrisonData g = GarrisonData.get(ow);
        List<UUID> own = new ArrayList<>(plan.own);
        int hired = 0, sent = 0;
        for (BaseSpot x : plan.spots) {
            CompoundDevice w = x.kind() == SpotKind.MOUNT ? weapon(s, x) : null;
            BlockPos gun = w == null ? null : w.devicePos();
            if (sent < q.own) {
                own.sort(Comparator.comparingDouble(id -> { var e = ow.getEntity(id); return e == null ? 1e12 : e.blockPosition().distSqr(x.at()); }));
                UUID id = own.remove(0);
                sent++;
                GarrisonData.Ticket k = ticket(g, id);
                if (k != null) { write(k.profile, x, gun); g.setDirty(); }
                else if (ow.getEntity(id) instanceof HiredGuard h && h.isAlive()) {
                    if (gun == null) h.orderPost(x.at(), x.facing(), x.raised()); else h.orderCrewPost(gun, x.at(), x.facing(), x.raised());
                    g.note(id, h);
                }
                hold(d, x, id, me);
            } else if (hired < q.hired) {
                hired++;
                GarrisonData.Ticket k = GuardSites.guard(p, x.at(), tier);
                write(k.profile, x, gun);
                g.tickets.add(k);
                g.setDirty();
                hold(d, x, k.id, me);
            } else break;
        }
        ASKED.remove(p);
        Respawns.deliver(s);
        return Outcome.yes("Filled " + (sent + hired) + " posts" + (hired > 0 ? ": " + hired + " " + t.title.toLowerCase(java.util.Locale.ROOT) + (hired == 1 ? " guard" : " guards") + " hired for " + money(q.hire) + ", wages " + money(q.wage) + " a day more" : " with your own guards") + ".");
    }

    // ------------------------------------------------------------------ keeping them
    public static void release(MinecraftServer s, UUID staff) {
        BaseData d = BaseData.get(s);
        String k = d.postOf(staff);
        if (k != null) { d.posts.remove(k); d.setDirty(); }
    }
    public static boolean atPost(MinecraftServer s, UUID staff) { return s.overworld().getEntity(staff) instanceof HiredGuard h && h.atPost(); }

    private static int turn;
    /** Once a second: sends loaded people back to their spot; drops posts whose building, land or person is gone. */
    static void tick(MinecraftServer s) {
        BaseData d = BaseData.get(s);
        if (d.posts.isEmpty()) return;
        ServerLevel ow = s.overworld();
        Set<UUID> locked = locked(ow);
        List<String> keys = new ArrayList<>(d.posts.keySet());
        for (int i = 0; i < Math.min(PER_TICK, keys.size()); i++) {
            String key = keys.get(Math.floorMod(turn++, keys.size()));
            BaseData.Post x = d.posts.get(key);
            if (x != null) keep(s, ow, key, x, locked);
        }
    }
    private static void keep(MinecraftServer s, ServerLevel ow, String key, BaseData.Post x, Set<UUID> locked) {
        GarrisonData g = GarrisonData.get(ow);
        HiredGuard h = ow.getEntity(x.staff) instanceof HiredGuard e && e.isAlive() ? e : null;
        if (h == null && !g.roster.containsKey(x.staff) && ticket(g, x.staff) == null) { BaseData.get(s).posts.remove(key); BaseData.get(s).setDirty(); return; }
        if (!GuardSites.owns(ow, x.at, x.owner)) { lost(s, key, x, "that land is no longer yours"); return; }
        BaseSpots.Now now = BaseSpots.now(s, key, x.owner);
        if (now.state() == BaseSpots.State.BUSY) return;
        if (now.state() == BaseSpots.State.GONE) { lost(s, key, x, "the building is gone"); return; }
        if (h == null || locked.contains(x.staff)) return;
        if (ChunkGate.has(ow, now.spot().at()) && !now.spot().at().equals(x.at)) { x.at = now.spot().at(); x.raised = now.spot().raised(); BaseData.get(s).setDirty(); }   // moved by an upgrade
        BlockPos gun = null;
        if (x.kind == SpotKind.MOUNT) {
            if (!ChunkGate.has(ow, x.at)) return;
            CompoundDevice w = weapon(s, new BaseSpot(key, BaseSpot.buildingOf(key), "", x.kind, x.at, x.facing, x.raised));
            if (w != null && x.owner.equals(w.owner())) gun = w.devicePos();
        }
        if (h.postedAt(x.at, gun)) return;
        if (gun == null) h.orderPost(x.at, x.facing, x.raised); else h.orderCrewPost(gun, x.at, x.facing, x.raised);
        g.note(x.staff, h);
    }
    private static void lost(MinecraftServer s, String key, BaseData.Post x, String why) {
        String name = name(GarrisonData.get(s.overworld()), x.staff);
        drop(s, key, x);
        ServerPlayer p = s.getPlayerList().getPlayer(x.owner);
        if (p != null) p.sendSystemMessage(Component.literal("[Base] " + name + " has no post any more: " + why + ".").withStyle(ChatFormatting.GOLD));
    }

    // ------------------------------------------------------------------ lookups
    static GarrisonData.Ticket ticket(GarrisonData g, UUID id) { for (GarrisonData.Ticket k : g.tickets) if (k.id.equals(id)) return k; return null; }
    private static String name(GarrisonData g, UUID id) {
        CompoundTag r = g.roster.get(id);
        if (r != null) return r.getString("n");
        GarrisonData.Ticket k = ticket(g, id);
        return k == null ? "a guard" : k.name;
    }
    /** What stands on a mount and can be manned; also a gun the player put there himself. Null while there is none or its chunk is not loaded. */
    private static CompoundDevice weapon(MinecraftServer s, BaseSpot spot) {
        ServerLevel ow = s.overworld();
        BlockPos at = Mounts.gunAt(s, spot);
        CompoundDevice d = Compounds.at(ow, at == null ? spot.at() : at);
        return d instanceof Mannable ? d : null;
    }
    /** Everybody a lockdown holds somewhere else. */
    private static Set<UUID> locked(ServerLevel ow) {
        Set<UUID> out = new HashSet<>();
        for (CommandData.Post c : CommandData.get(ow.getServer()).posts.values()) out.addAll(c.guards.keySet());
        return out;
    }

    // ------------------------------------------------------------------ the screen
    /**
     * Adds "spots" [{key,building,title,label,kind,x,y,z,face (0..5),holder,holderName,there,man,why}], "staff" [{id,name,line,wage,post,here}]
     * (own guards; here = belongs to this site) and, after post.quote, "quote" {tier,posts,own,hired,hire,wage,noRoom}. Runs before the other views.
     */
    static void view(ServerPlayer p, GuardSites.Site site, List<BaseSpot> spots, CompoundTag t) {
        MinecraftServer s = p.server;
        ServerLevel ow = s.overworld();
        BaseData d = BaseData.get(s);
        GarrisonData g = GarrisonData.get(ow);
        UUID me = p.getUUID();
        ListTag list = new ListTag();
        Map<String, String> titles = new HashMap<>();
        for (BaseSpot x : spots) {
            CompoundTag c = new CompoundTag();
            c.putString("key", x.key()); c.putString("building", x.building()); c.putString("title", titles.computeIfAbsent(x.building(), k -> BaseSpots.title(ow, k))); c.putString("label", x.label()); c.putString("kind", x.kind().name());
            c.putInt("x", x.at().getX()); c.putInt("y", x.at().getY()); c.putInt("z", x.at().getZ()); c.putInt("face", x.facing().get3DDataValue());
            c.putString("why", x.kind() == SpotKind.GUARD ? BaseSpots.why(ow, x) : "");   // Mounts.view fills it for weapon spots
            BaseData.Post h = d.posts.get(x.key());
            if (h != null) {
                boolean there = atPost(s, h.staff);
                c.putUUID("holder", h.staff); c.putString("holderName", name(g, h.staff)); c.putBoolean("there", there);
                GarrisonData.Ticket k = ticket(g, h.staff);
                c.putString("man", there ? "At his post" : k != null ? k.paid > 0 ? "Hired, on his way" : "Killed: a replacement is coming" : ow.getEntity(h.staff) == null ? "Away: not loaded" : "On his way");
            }
            list.add(c);
        }
        t.put("spots", list);
        Map<UUID, String> has = new HashMap<>();
        d.posts.forEach((k, x) -> has.put(x.staff, k));
        ListTag staff = new ListTag();
        g.roster.forEach((id, r) -> {
            if (!me.equals(r.getUUID("o")) || !r.getString("k").equals("guard")) return;
            staff.add(person(id, r.getString("n"), ow.getEntity(id) instanceof HiredGuard h ? h.line() : r.getString("l"), r.getInt("w"), has.getOrDefault(id, ""), r.contains("s") && site.contains(BlockPos.of(r.getLong("s")))));
        });
        for (GarrisonData.Ticket k : g.tickets) if (me.equals(k.owner) && k.kind.equals("guard"))
            staff.add(person(k.id, k.name, k.name + (k.paid > 0 ? ": hired, reports when the site is loaded" : ": a replacement is coming"), Tier.of(k.profile.getInt("tier")).wage, has.getOrDefault(k.id, ""), site.contains(k.anchor())));
        t.put("staff", staff);
        Asked q = ASKED.get(p);
        if (q == null || !q.site.equals(site.key())) return;
        CompoundTag c = new CompoundTag();
        c.putInt("tier", q.tier); c.putInt("posts", q.quote.posts); c.putInt("own", q.quote.own); c.putInt("hired", q.quote.hired);
        c.putLong("hire", q.quote.hire); c.putInt("wage", q.quote.wage); c.putInt("noRoom", q.quote.noRoom);
        t.put("quote", c);
        ASKED.remove(p);
    }
    private static Tag person(UUID id, String name, String line, int wage, String post, boolean here) {
        CompoundTag c = new CompoundTag();
        c.putUUID("id", id); c.putString("name", name); c.putString("line", line); c.putInt("wage", wage); c.putString("post", post); c.putBoolean("here", here);
        return c;
    }
}
