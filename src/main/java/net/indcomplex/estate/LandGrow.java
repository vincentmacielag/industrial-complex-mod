/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.estate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.indcomplex.business.Business;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.hq.Outcome;
import net.indcomplex.landsale.Area;
import net.indcomplex.landsale.Land;
import net.indcomplex.landsale.LandData;
import net.indcomplex.landsale.LandNumbers;
import net.indcomplex.landsale.LandQuote;
import net.indcomplex.landsale.LandSize;
import net.indcomplex.landsale.Parcel;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.world.NoStructures;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public final class LandGrow {
    private LandGrow() {}

    /** One new rectangle: becomes its own deed claim. */
    public record Part(Area area, LandSize size, long price, String nation, boolean coast) {}

    /** freeSides = where it could go when this one is blocked. */
    public record Offer(List<Part> parts, long price, Fit.Count after, List<Direction> freeSides, String refusal, boolean pending) {
        public boolean ok() { return refusal == null; }
        static Offer no(String why) { return new Offer(List.of(), 0, new Fit.Count(0, 0, 0), List.of(), why, false); }
        /** saved chunks are still being read: ask again shortly */
        static Offer waiting() { return new Offer(List.of(), 0, new Fit.Count(0, 0, 0), List.of(), "Looking at the ground, one moment.", true); }
        /** the rectangles on offer, as sent to the screen and sent back with Buy */
        public net.minecraft.nbt.ListTag pieces() {
            net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
            for (Part p : parts) l.add(p.area().toTag());
            return l;
        }
    }

    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    // ------------------------------------------------------------------ pure rectangle work

    static Area bounds(List<Area> land) {
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (Area a : land) { x0 = Math.min(x0, a.x0()); z0 = Math.min(z0, a.z0()); x1 = Math.max(x1, a.x1()); z1 = Math.max(z1, a.z1()); }
        return new Area(x0, z0, x1, z1);
    }

    static long blocks(Area a) { return (long) a.width() * a.depth(); }

    /** What is left of a once every piece of minus is cut out, as rectangles that do not overlap. */
    static List<Area> cut(Area a, List<Area> minus) {
        List<Area> left = new ArrayList<>();
        left.add(a);
        for (Area m : minus) {
            List<Area> next = new ArrayList<>();
            for (Area r : left) {
                if (!r.intersects(m)) { next.add(r); continue; }
                if (r.z0() < m.z0()) next.add(new Area(r.x0(), r.z0(), r.x1(), m.z0() - 1));
                if (r.z1() > m.z1()) next.add(new Area(r.x0(), m.z1() + 1, r.x1(), r.z1()));
                int z0 = Math.max(r.z0(), m.z0()), z1 = Math.min(r.z1(), m.z1());
                if (r.x0() < m.x0()) next.add(new Area(r.x0(), z0, m.x0() - 1, z1));
                if (r.x1() > m.x1()) next.add(new Area(m.x1() + 1, z0, r.x1(), z1));
            }
            left = next;
        }
        return left;
    }

    private static int chunk(int v) { return Math.floorDiv(v + 8, 16) * 16; }

    /** The new rectangle on one side: depth > 0 a strip along that whole edge, depth < 0 a square plot of that side length. */
    static Area beside(Area b, Direction side, int depth) {
        int d = Math.abs(depth);
        boolean across = side.getAxis() == Direction.Axis.Z;
        int from = across ? b.x0() : b.z0(), len = across ? b.width() : b.depth();
        if (depth < 0) { from = chunk(from + len / 2 - d / 2); len = d; }
        return switch (side) {
            case NORTH -> new Area(from, b.z0() - d, from + len - 1, b.z0() - 1);
            case SOUTH -> new Area(from, b.z1() + 1, from + len - 1, b.z1() + d);
            case WEST -> new Area(b.x0() - d, from, b.x0() - 1, from + len - 1);
            default -> new Area(b.x1() + 1, from, b.x1() + d, from + len - 1);
        };
    }

    /** The price factor of a bought piece: the largest size not bigger in area. Smaller than M = 1.0. */
    static LandSize sizeFor(Area a) {
        LandSize s = LandSize.S;
        for (LandSize v : LandSize.values()) if ((long) v.side * v.side <= blocks(a)) s = v;
        return s;
    }

    /** The next size that holds the whole site and is bigger than it, or null. */
    public static LandSize next(List<Area> land) {
        Area b = bounds(land);
        long have = 0;
        for (Area a : land) have += blocks(a);
        for (LandSize s : LandSize.values()) if (s.side >= Math.max(b.width(), b.depth()) && (long) s.side * s.side > have) return s;
        return null;
    }

    // ------------------------------------------------------------------ offers

    /** True when p owns c personally, or is an owner/partner of the active company holding c. */
    private static boolean mayManage(ServerPlayer p, Claim c) {
        if (c == null || c.owner == null) return false;
        if (p.getUUID().equals(c.owner)) return true;
        if (!c.company()) return false;
        var b = net.indcomplex.business.BizData.get(p.server).biz.get(c.biz);
        return b != null && b.role(p.getUUID()) >= net.indcomplex.business.BizData.PARTNER;
    }

    /** null = this player may buy land for this site, else why not. One site = one owner or company and one payer. */
    private static String mayGrow(ServerPlayer p, EstateData.Site site) {
        if (!Estate.on() || !Land.on()) return "Growing land is switched off on this server.";
        if (site == null) return "That site is gone.";
        List<Claim> c = Estate.claims(p.server.overworld(), site);
        if (c.isEmpty()) return "That site has no land.";
        Claim first = c.get(0);
        if (!mayManage(p, first)) return "Only " + (first.company() ? "an owner or partner of " + first.ownerLabel() : first.ownerName + ", who owns this land,") + " may add to it.";
        String biz = first.company() ? first.biz : "";
        if (!biz.equals(Business.payerOf(p))) return biz.isEmpty() ? "This is your own land. Switch paying to your own money in the Tablet, then try again."
                : "This land belongs to " + Business.nameOf(biz) + ". Switch paying to it in the Tablet, then try again.";
        return null;
    }

    /** Prices and checks the pieces; the first piece that is refused ends it. */
    private static Offer price(ServerPlayer p, EstateData.Site site, List<Area> pieces, LandSize factor) {
        ServerLevel ow = p.server.overworld();
        List<Part> parts = new ArrayList<>();
        long total = 0;
        for (Area a : pieces) {
            LandSize size = factor != null ? factor : sizeFor(a);
            LandQuote q = Land.piece(p, size, a);
            if (!q.ok()) return q.refusals().stream().filter(r -> !r.code().equals("wait")).findFirst().map(r -> Offer.no(r.say())).orElseGet(Offer::waiting);
            parts.add(new Part(a, size, q.price(), q.nation(), q.coast()));
            total += q.price();
        }
        List<Area> land = new ArrayList<>(Estate.areas(ow, site));
        for (Area a : pieces) land.addAll(cut(a, land));
        return new Offer(parts, total, Fit.count(land, Estate.taken(ow, site)), List.of(), null, false);
    }

    public static Offer addLand(ServerPlayer p, int siteId, Direction side, int depth) {
        EstateData.Site site = EstateData.get(p.server).sites.get(siteId);
        String no = mayGrow(p, site);
        if (no != null) return Offer.no(no);
        int d = Math.abs(depth);
        if (d != 48 && d != 96 && d != 192 || depth < 0 && d < 96) return Offer.no("Land is added 48, 96 or 192 blocks deep.");
        ServerLevel ow = p.server.overworld();
        List<Area> land = Estate.areas(ow, site);
        Area a = beside(bounds(land), side, depth);
        if (land.stream().noneMatch(l -> Estate.attached(l, a))) return Offer.no("Nothing of your site reaches that edge. Pick another side or a longer strip.");
        Offer o = price(p, site, List.of(a), null);
        return o.ok() || o.pending() ? o : blocked(p, site, side, o.refusal(), depth);
    }

    public static Offer upgrade(ServerPlayer p, int siteId, LandSize to) {
        EstateData.Site site = EstateData.get(p.server).sites.get(siteId);
        String no = mayGrow(p, site);
        if (no != null) return Offer.no(no);
        List<Area> land = Estate.areas(p.server.overworld(), site);
        Area b = bounds(land);
        if (to == null || to != next(land)) return Offer.no("There is no bigger size. Use Add land.");
        int mx = chunk(b.x0() + b.width() / 2 - to.side / 2), mz = chunk(b.z0() + b.depth() / 2 - to.side / 2);
        int[] xs = {mx, b.x0(), b.x1() + 1 - to.side}, zs = {mz, b.z0(), b.z1() + 1 - to.side};
        String why = null;
        boolean waiting = false;
        long end = System.nanoTime() + 40_000_000L;
        for (int[] at : new int[][]{{0, 0}, {1, 0}, {2, 0}, {0, 1}, {0, 2}, {1, 1}, {2, 1}, {1, 2}, {2, 2}}) {
            Area square = new Area(xs[at[0]], zs[at[1]], xs[at[0]] + to.side - 1, zs[at[1]] + to.side - 1);
            if (!square.contains(b)) continue;
            Offer o = price(p, site, cut(square, land), to);
            if (o.ok()) return o;
            if (o.pending()) waiting = true;
            else if (why == null) why = o.refusal();
            if (System.nanoTime() > end) break;
        }
        if (waiting) return Offer.waiting();
        return blocked(p, site, null, why == null ? "No place for it around your land." : why, 48);
    }

    /** Says which sides are still free for a strip. */
    private static Offer blocked(ServerPlayer p, EstateData.Site site, Direction tried, String why, int depth) {
        List<Area> land = Estate.areas(p.server.overworld(), site);
        List<Direction> free = new ArrayList<>();
        for (Direction d : SIDES) {
            if (d == tried) continue;
            Area a = beside(bounds(land), d, depth);
            if (land.stream().noneMatch(l -> Estate.attached(l, a))) continue;
            LandQuote q = Land.piece(p, sizeFor(a), a);
            if (q.ok()) free.add(d);
            else if (q.refusals().stream().allMatch(r -> r.code().equals("wait"))) return Offer.waiting();
        }
        String head = tried == null ? why : word(tried) + " is blocked. " + why;
        if (!head.endsWith(".")) head += ".";
        String tail;
        if (free.isEmpty()) tail = tried == null ? "No side is free for a strip either." : "No other side is free.";
        else {
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < free.size(); i++) s.append(i == 0 ? "" : i == free.size() - 1 ? " and " : ", ").append(i == 0 ? word(free.get(i)) : free.get(i).getName());
            tail = s + (free.size() == 1 ? " is free" : " are free") + (tried == null ? ": use Add land there." : ".");
        }
        return new Offer(List.of(), 0, new Fit.Count(0, 0, 0), free, head + " " + tail, false);
    }

    private static String word(Direction d) { String n = d.getName(); return Character.toUpperCase(n.charAt(0)) + n.substring(1); }

    /** offer = quoted in this same click; shown = the price on the screen. Charged once, then every claim is added in this tick. */
    public static Outcome buy(ServerPlayer p, int siteId, Offer offer, long shown, net.minecraft.nbt.ListTag seen) {
        EstateData data = EstateData.get(p.server);
        EstateData.Site site = data.sites.get(siteId);
        String no = mayGrow(p, site);
        if (no != null) return Outcome.no(no);
        if (!offer.ok() || offer.parts().isEmpty()) return Outcome.no(offer.ok() ? "Nothing to buy." : offer.refusal());
        if (!offer.pieces().equals(seen)) return Outcome.no("The land on offer has changed. Check it on the plan and press Buy again.");
        if (shown != offer.price()) return Outcome.no("The price is now " + money(offer.price()) + ". Press Buy again.");
        long have = Business.balance(p) >= 0 ? Business.balance(p) : Hooks.balance.balance(p);
        if (have < offer.price()) return Outcome.no("This land costs " + money(offer.price()) + " and " + Business.payerName(p) + " has " + money(have) + ".");
        if (!Hooks.charge.charge(p, offer.price(), "Land parcel")) return Outcome.no("This land costs " + money(offer.price()) + " and it could not be paid.");
        ServerLevel ow = p.server.overworld();
        PropertyData d = PropertyData.get(ow);
        String biz = Business.takePaid(p);
        for (Part part : offer.parts()) {
            Claim c = new Claim(Claim.Kind.DEED, d.nextDeed++);
            Area a = part.area();
            c.x0 = a.x0(); c.z0 = a.z0(); c.x1 = a.x1(); c.z1 = a.z1();
            c.owner = p.getUUID(); c.ownerName = p.getGameProfile().getName(); c.paid = part.price(); c.business = ""; c.biz = biz;
            d.deeds.add(c);
            LandData.get(p.server).put(new Parcel(c.id, part.nation(), part.size(), part.coast(), ow.getGameTime()));
            site.claims.add(c.id);
            Land.edges(p, a);
        }
        d.setDirty(); data.setDirty();
        NoStructures.changed();
        return Outcome.yes("You added land to your site for " + money(offer.price()) + ". " + offer.after().say());
    }

    /** Takes every deed of the same owner and payer that touches the site into it (a plot bought next door). Costs nothing. */
    public static Outcome join(ServerPlayer p, int siteId) {
        EstateData data = EstateData.get(p.server);
        EstateData.Site site = data.sites.get(siteId);
        ServerLevel ow = p.server.overworld();
        List<Claim> mine = site == null ? List.of() : Estate.claims(ow, site);
        if (mine.isEmpty() || !mayManage(p, mine.get(0))) return Outcome.no("Only the land owner or a company partner may join plots.");
        Claim first = mine.get(0);
        List<Area> land = new ArrayList<>(Estate.areas(ow, site));
        int joined = 0;
        boolean again = true;
        while (again) {
            again = false;
            for (Claim c : PropertyData.get(ow).deeds) {
                Area a = Area.of(c);
                if (site.claims.contains(c.id) || !Estate.sameHolder(c, first)) continue;
                if (land.stream().anyMatch(a::intersects) || land.stream().noneMatch(l -> Estate.attached(l, a))) continue;
                EstateData.Site other = data.holding(c.id);
                if (other == null) { site.claims.add(c.id); land.add(a); }
                else {
                    List<Area> theirs = Estate.areas(ow, other);
                    if (theirs.stream().anyMatch(t -> land.stream().anyMatch(t::intersects))) continue;
                    site.claims.addAll(other.claims); site.company.putAll(other.company);
                    site.keep.addAll(other.keep); site.ship.addAll(other.ship); site.sent.putAll(other.sent); site.apart.addAll(other.apart); site.inbox.addAll(other.inbox);
                    site.sorters.addAll(other.sorters); site.bought.addAll(other.bought);
                    if (site.name.isEmpty()) site.name = other.name;
                    data.sites.remove(other.id);
                    land.addAll(theirs);
                }
                joined++; again = true;
                break;
            }
        }
        if (joined == 0) return Outcome.no("No plot of yours touches this site along " + Estate.JOIN + " blocks or more.");
        data.setDirty();
        return Outcome.yes("Joined " + joined + (joined == 1 ? " plot" : " plots") + " to this site. It counts as one parcel now.");
    }

    // ------------------------------------------------------------------ what the buy screen says before buying

    private static final Map<LandSize, String[]> SAY = new HashMap<>();

    public static void describe(ServerLevel ow, LandSize size, Area a, CompoundTag t) {
        String[] s = SAY.computeIfAbsent(size, v -> {
            List<Area> empty = List.of(new Area(0, 0, v.side - 1, v.side - 1));
            Fit.Count c = Fit.count(empty, List.of());
            String say = c.say();
            if (c.big() == 0 && java.util.Arrays.stream(Facility.values()).anyMatch(x -> net.indcomplex.construct.Catalogue.offered(x.piece) && x.size() == Facility.Size.BIG && Fit.fits(empty, List.of(), x)))
                say += " Or one big one instead.";
            return new String[]{say, kinds(empty, List.of())};
        });
        t.putString("fits", s[0]);
        t.putString("kinds", s[1]);
        t.putString("launch", padLine(ow, List.of(a)));
    }

    public static String kinds(List<Area> land, List<Area> taken) {
        List<String> yes = new ArrayList<>(), no = new ArrayList<>(), big = new ArrayList<>(), small = new ArrayList<>();
        for (Facility f : Facility.values()) {
            if (!net.indcomplex.construct.Catalogue.offered(f.piece)) continue;
            String name = f.label.toLowerCase(java.util.Locale.ROOT);
            if (!Fit.fits(land, taken, f)) { no.add(name); continue; }
            yes.add(name);
            if (f.size() == Facility.Size.BIG) big.add(name);
            if (f.size() == Facility.Size.SMALL) small.add(name);
        }
        if (yes.isEmpty()) return "No kind of facility fits.";
        String s = no.isEmpty() ? "Any kind of facility fits." : no.size() < yes.size() ? "Every kind fits except: " + String.join(", ", no) + "."
                : "Kinds that fit: " + String.join(", ", yes) + ".";
        if (!big.isEmpty()) s += " Big, order these first: " + String.join(", ", big) + ".";
        if (!small.isEmpty()) s += " Small: " + String.join(", ", small) + ".";
        return s;
    }

    /** The pad alone has to keep its distance from towns, not the whole site: tried in the corners of every piece. */
    static String padLine(ServerLevel ow, List<Area> land) {
        int[] f = Facility.LAUNCH_PAD.footprint();
        String why = "No room for a launch pad.";
        for (Area a : land) {
            int w = f[0] + 2 * Fit.SIDE, d = f[1] + Fit.FRONT + Fit.BACK, e = Fit.EDGE;
            if (a.width() < w + 2 * e || a.depth() < d + 2 * e) continue;
            for (int x : new int[]{a.x0() + e, a.x1() - e - w + 1})
                for (int z : new int[]{a.z0() + e, a.z1() - e - d + 1}) {
                    String no = Land.launchRefusal(ow, new Area(x, z, x + w - 1, z + d - 1));
                    if (no == null) return "A launch pad can go here.";
                    why = no;
                }
        }
        return why;
    }

    private static String money(long v) { return String.format("$%,d", v); }

    // ------------------------------------------------------------------ self-check

    static void check(Checks.Report r) {
        for (LandSize small : LandSize.values()) for (LandSize big : LandSize.values()) {
            if (big.side <= small.side) continue;
            for (long rate : new long[]{300, 2400}) {
                int a = small.side / 16 * (small.side / 16), b = big.side / 16 * (big.side / 16);
                long step = LandNumbers.price(a, rate, small.factor, 1, false, 0) + LandNumbers.price(b - a, rate, big.factor, 1, false, 0);
                long direct = LandNumbers.price(b, rate, big.factor, 1, false, 0);
                r.check("grow: stepping " + small + " to " + big + " at " + rate + " is never cheaper than buying " + big, step >= direct, step + " < " + direct);
            }
        }
        Area home = new Area(0, 0, 303, 303), square = new Area(-64, -64, 383, 383);
        List<Area> ring = cut(square, List.of(home));
        long sum = 0;
        boolean clean = true;
        for (int i = 0; i < ring.size(); i++) {
            sum += blocks(ring.get(i));
            clean &= !ring.get(i).intersects(home);
            for (int j = i + 1; j < ring.size(); j++) clean &= !ring.get(i).intersects(ring.get(j));
        }
        r.check("grow: an upgrade charges the ring only", clean && sum == blocks(square) - blocks(home), sum);
        List<Area> all = new ArrayList<>(ring);
        all.add(home);
        r.check("grow: the grown site is one piece", Estate.connected(all));
        for (Direction d : SIDES) {
            Area strip = beside(home, d, 96);
            r.check("grow: a strip to the " + d.getName() + " is attached and free of the plot", Estate.attached(home, strip) && !strip.intersects(home));
        }
        r.check("grow: land far apart is not one site", !Estate.connected(List.of(home, new Area(400, 0, 495, 95))));
        r.check("grow: after XXL there is no bigger size", next(List.of(new Area(0, 0, 607, 607))) == null);

        // two made-up parcels far out, taken away again in the same tick
        ServerLevel ow = r.server.overworld();
        PropertyData pd = PropertyData.get(ow);
        LandData land = LandData.get(r.server);
        EstateData data = EstateData.get(r.server);
        List<Claim> made = new ArrayList<>();
        EstateData.Site site = null;
        try {
            for (int i = 0; i < 3; i++) {
                Claim c = new Claim(Claim.Kind.DEED, -9100 - i);
                c.x0 = 20_000_000 + i * 96; c.x1 = c.x0 + 95; c.z0 = 20_000_000; c.z1 = c.z0 + 95;
                c.owner = new java.util.UUID(9, 9); c.ownerName = "estate check"; c.biz = "";
                pd.deeds.add(c); made.add(c);
                land.put(new Parcel(c.id, "", LandSize.S, false, 0));
            }
            if (!Estate.on()) return;
            site = Estate.siteOf(ow, made.get(0));
            site.claims.add(made.get(1).id); site.claims.add(made.get(2).id);
            r.check("grow: the first plot of a site counts as a parcel", !Estate.extraPiece(made.get(0).id));
            r.check("grow: attached land does not count again", Estate.extraPiece(made.get(1).id) && Estate.extraPiece(made.get(2).id));
            r.check("grow: the middle piece cannot be sold out of the site", Estate.sellRefusal(ow, made.get(1)) != null);
            r.check("grow: an outer piece can be sold", Estate.sellRefusal(ow, made.get(2)) == null);
            Estate.sold(ow, made.get(2));
            r.check("grow: a sold piece leaves the site", site.claims.size() == 2);
        } finally {
            for (Claim c : made) { pd.deeds.remove(c); land.remove(c.id); }
            if (site != null) data.sites.remove(site.id);
            pd.setDirty(); data.setDirty();
            NoStructures.changed();
        }
    }
}
