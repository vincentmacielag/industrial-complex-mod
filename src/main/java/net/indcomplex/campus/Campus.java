/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.campus;

import net.indcomplex.business.Business;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.Hooks;
import net.indcomplex.hq.HqConfig;
import net.indcomplex.hq.Outcome;
import net.indcomplex.landsale.LandSize;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

public final class Campus {
    private Campus() {}
    public static final String LOADING_BAY = "indcomplex:loading_bay";

    static boolean on() { return HqConfig.builders() && net.indcomplex.core.Lanes.on("hq"); }
    private static Outcome closed() { return Outcome.no(HqConfig.OFF); }

    public static Claim claim(MinecraftServer s, Claim.Kind kind, int id) {
        PropertyData d = PropertyData.get(s.overworld());
        if (kind == Claim.Kind.LOT) return null;
        for (Claim c : kind == Claim.Kind.DEED ? d.deeds : d.exts) if (c.kind == kind && c.id == id) return c;
        return null;
    }

    /** The firms that build facilities. */
    public static List<Catalogue.Firm> firms() { return Catalogue.firms().stream().filter(Catalogue.Firm::facilities).toList(); }
    private static Catalogue.Firm firm(String id) {
        Catalogue.Firm f = Catalogue.firm(id);
        return f != null && f.facilities() ? f : null;
    }

    static String mayBuild(ServerPlayer p, Claim c) {
        if (c == null || !c.isMember(p.getUUID())) return "That is not your land.";
        if (net.indcomplex.oil.site.OilLand.isOilPlot(c)) return "This is an oil plot. Order its refinery in the Refinery app on your tablet.";
        Order o = orderOn(p.server, c.kind, c.id);
        if (o != null && o.flat()) return "This land is still being made flat (" + Flat.status(o) + "). Order again when the builders say it is done.";
        return o == null ? null : "There is already a build order on this land. Cancel it first, or let it finish.";
    }

    private static int style(ServerLevel lv, Catalogue.Piece piece, int x, int z) {
        if (piece.styles().isEmpty()) return 0;
        String nation = null;
        try { nation = Hooks.nationAt.at(lv, new BlockPos(x, 64, z)); } catch (Exception ignored) {}
        return Math.max(0, piece.styles().indexOf(nation));
    }

    static boolean isBlock(String piece) { return piece.startsWith("indcomplex:"); }
    /** null while the block or its shop price is not on this server: the piece is then left out with a sentence. */
    static net.indcomplex.core.Shops.Base blockPrice(String piece) {
        var id = net.minecraft.resources.ResourceLocation.tryParse(piece);
        return id != null && net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(id) ? net.indcomplex.core.Shops.EXTRA.get(piece) : null;
    }
    static String blockName(String piece) {
        StringBuilder b = new StringBuilder();
        for (String w : piece.substring(piece.indexOf(':') + 1).split("_"))
            if (!w.isEmpty()) b.append(b.length() > 0 ? " " : "").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return b.toString();
    }
    /** What a piece of land is called on a screen. */
    public static String landName(Claim c) { return CampusView.landName(c); }
    /** What one slot of an order is called on a screen. */
    public static String slotName(Slot s) { return CampusView.slotName(s); }

    private static boolean overlapsSite(ServerLevel lv, int x0, int z0, int x1, int z1) {
        for (ConstructData.Site s : ConstructData.get(lv).sites.values())
            if (s.x1b >= x0 && s.x0b <= x1 && s.z1b >= z0 && s.z0b <= z1) return true;
        return false;
    }

    /** A running fort order has paid blocks still to place here; a crew would build where they belong. */
    private static final String FORT_BUSY = "The defense builders have not finished on this ground. Wait for them, or cancel that order first.";
    static boolean fortPending(ServerLevel lv, int x0, int z0, int x1, int z1) {
        return !net.indcomplex.fort.FortOrders.pending(lv, x0, z0, x1, z1).isEmpty();
    }

    static Slot ground(String kind, int x0, int z0, int x1, int z1) {
        Slot s = new Slot();
        s.kind = s.piece = kind;
        s.x0 = x0; s.z0 = z0; s.x1 = x1; s.z1 = z1; s.cx = (x0 + x1) / 2; s.cz = (z0 + z1) / 2;
        return s;
    }

    /** Foundation and building slots of one piece; null when there is nothing to build. */
    static List<Slot> building(ServerLevel lv, Catalogue.Firm f, String id, int cx, int cz, int rot) { return building(lv, f, id, cx, cz, rot, 0); }
    /** look: a number from construct/Looks, or 0 for the standard building; a piece without that look gets the standard one */
    static List<Slot> building(ServerLevel lv, Catalogue.Firm f, String id, int cx, int cz, int rot, int look) { return building(lv, f, id, cx, cz, rot, look, 0); }
    static List<Slot> building(ServerLevel lv, Catalogue.Firm f, String id, int cx, int cz, int rot, int look, int tier) {
        if (id.startsWith("launch_") && !net.indcomplex.turnkey.Turnkey.on()) return null;
        Catalogue.Piece piece = Catalogue.piece(id);
        int style = net.indcomplex.construct.Looks.has(id, look) ? look : net.indcomplex.construct.Plans.styleNow(piece, style(lv, piece, cx, cz));
        var plan = Builds.piece(lv, id, tier, style, rot, cx, cz, 64);
        if (plan == null || plan.isEmpty()) return null;
        long price = Catalogue.price(f, piece, tier), low = Math.round(price * CrewRates.FOUNDATION);
        List<Slot> out = new ArrayList<>();
        for (String kind : new String[]{"foundation", "building"}) {
            Slot s = ground(kind, plan.x0, plan.z0, plan.x1, plan.z1);
            s.piece = id; s.cx = cx; s.cz = cz; s.rot = rot; s.style = style; s.tier = tier;
            s.price = kind.equals("foundation") ? low : price - low;
            out.add(s);
        }
        return out;
    }

    /** Splits the site works price of the box over the ground slots. */
    static void priceGround(Order o, Catalogue.Firm f) {
        double works = (double) (o.x1 - o.x0 + 1) * (o.z1 - o.z0 + 1) * CrewRates.GROUND_PER_BLOCK * f.mult();
        double paved = 0;
        for (Slot s : o.slots) if (isPaving(s)) paved += area(s);
        for (Slot s : o.slots) {
            double share = switch (s.kind) {
                case "clear" -> CrewRates.CLEAR;
                case "level" -> CrewRates.LEVEL;
                case "fence" -> CrewRates.FENCE;
                default -> isPaving(s) ? CrewRates.ROADS * area(s) / paved : 0;
            };
            if (share > 0) s.price = Math.max(10, Math.round(works * share / 10) * 10);
        }
        o.total = o.slots.stream().mapToLong(s -> s.price).sum();
    }
    private static boolean isPaving(Slot s) { return s.kind.equals("road") || s.kind.equals("parking") || s.kind.equals("power"); }
    private static double area(Slot s) { return (double) (s.x1 - s.x0 + 1) * (s.z1 - s.z0 + 1); }

    static Order open(ServerPlayer p, Claim c, Catalogue.Firm f, int front) {
        Order o = new Order();
        o.claimKind = c.kind; o.claimId = c.id; o.firm = f.id(); o.front = front; o.state = Order.State.SURVEY;
        o.account = new Account(p.getUUID(), "");
        return o;
    }
    static Outcome store(ServerPlayer p, Order o) {
        if (!o.works() && o.slots.stream().anyMatch(s -> !s.kind.equals("clear") && !s.kind.equals("level") && !s.kind.equals("fence")
                && net.indcomplex.ship.heli.PadBuy.overlaps(p.server, s.x0, s.z0, s.x1, s.z1))) return Outcome.no("A helipad or flight terminal is in the way of this. Choose another spot, or remove the pad first (your land's Helipad screen).");
        CampusData d = CampusData.get(p.server);
        o.id = d.nextId++;
        d.orders.put(o.id, o);
        d.setDirty();
        return Outcome.yes("The builders are surveying the ground. No block changes and no money is taken until you confirm." + (o.note.isEmpty() ? "" : " " + o.note));
    }

    /** A point of the layout, turned so that the front faces the chosen side (0 south, 1 west, 2 north, 3 east). */
    public static int[] turn(int x, int z, int side, int front) {
        for (int k = 0; k < (front & 3); k++) { int nx = side - 1 - z; z = x; x = nx; }
        return new int[]{x, z};
    }

    // 042 milsite: below
    /** The same for a layout that is not square: w x d is its size with the front south. */
    public static int[] turn(int x, int z, int w, int d, int front) {
        for (int k = 0; k < (front & 3); k++) { int nx = d - 1 - z; z = x; x = nx; int s = w; w = d; d = s; }
        return new int[]{x, z};
    }
    static List<Claim> land(MinecraftServer s, Order o) {
        List<Claim> out = new ArrayList<>();
        Claim c = claim(s, o.claimKind, o.claimId);
        if (c != null) out.add(c);
        for (int id : o.land) { Claim more = claim(s, o.claimKind, id); if (more != null) out.add(more); }
        return out;
    }
    private static boolean stillHis(ServerPlayer p, Order o) {
        List<Claim> land = land(p.server, o);
        return land.size() == 1 + o.land.length && land.stream().allMatch(c -> c.isMember(p.getUUID()));
    }
    private static String mayBuildAll(ServerPlayer p, Order o) {
        for (Claim c : land(p.server, o)) { String no = mayBuild(p, c); if (no != null) return "On your plot at " + (c.x0 + c.x1) / 2 + ", " + (c.z0 + c.z1) / 2 + ": " + no; }
        return null;
    }

    /** New order in SURVEY state for a preset on a parcel. No money, no block changes. */
    public static Outcome survey(ServerPlayer p, int claimId, String preset, String firm, int front) { return survey(p, claimId, preset, firm, front, -1); }
    /** look: a number from construct/Looks, 0 = standard, -1 = the layout's own */
    public static Outcome survey(ServerPlayer p, int claimId, String preset, String firm, int front, int look) {
        return surveyCustom(p, claimId, preset, firm, front, look, null, true, true, null);
    }

    /** 043: survey a preset at a player-chosen (x0, z0) inside their owned claim(s). */
    public static Outcome surveyAt(ServerPlayer p, int claimId, String preset, String firm, int front, int look, int x0, int z0) {
        return surveyCustom(p, claimId, preset, firm, front, look, null, true, true, new int[]{x0, z0});
    }

    public static Outcome surveyCustom(ServerPlayer p, int claimId, String preset, String firm, int front, int look,
                                       java.util.Map<Integer, String> overrides, boolean keepWalls, boolean keepPads) {
        return surveyCustom(p, claimId, preset, firm, front, look, overrides, keepWalls, keepPads, null);
    }

    /**
     * 043 milbases: survey a preset with optional per-spot piece overrides ("" omits a spot, another piece id swaps it) and toggles for walls/helipads.
     * Validates bounds, existing sites, and inter-piece overlaps so swapped components never collide.
     */
    public static Outcome surveyCustom(ServerPlayer p, int claimId, String preset, String firm, int front, int look,
                                       java.util.Map<Integer, String> overrides, boolean keepWalls, boolean keepPads, int[] customAt) {
        if (!on()) return closed();
        Claim c = claim(p.server, Claim.Kind.DEED, claimId);
        String no = mayBuild(p, c);
        if (no != null) return Outcome.no(no);
        Preset pre = Presets.get(preset);
        if (preset.startsWith("launch_site") && !net.indcomplex.turnkey.Turnkey.on()) return Outcome.no(net.indcomplex.turnkey.Turnkey.OFF);
        Catalogue.Firm f = firm(firm);
        if (pre == null || f == null) return Outcome.no("Pick a layout and a builder firm first.");
        ServerLevel lv = p.server.overworld();
        // 042 milsite: a layout may stand on touching plots together
        if (pre.military() && !SiteLand.on()) return Outcome.no(HqConfig.OFF);
        boolean needFort = keepWalls && !pre.walls().isEmpty();
        for (int i = 0; i < pre.pieces().size(); i++) {
            String pid = overrides != null && overrides.containsKey(i) ? overrides.get(i) : pre.pieces().get(i).piece();
            if (pid == null || pid.isEmpty()) continue;
            Catalogue.Piece cp = Catalogue.piece(pid);
            if (cp != null && cp.fort()) needFort = true;
        }
        if (needFort && !f.fort()) return Outcome.no(f.name() + " does not build walls and towers. Pick another builder firm.");
        if (look < 0) look = pre.look();
        boolean across = (front & 1) == 1;
        int w = across ? pre.d() : pre.w(), d = across ? pre.w() : pre.d();
        List<Claim> group = SiteLand.group(lv, c);
        int[] at0 = customAt != null ? customAt : SiteLand.place(new int[]{c.x0, c.z0, c.x1, c.z1}, SiteLand.boxes(group), w, d);
        if (customAt == null && at0 == null && SiteLand.place(new int[]{c.x0, c.z0, c.x1, c.z1}, SiteLand.boxes(group), d, w) != null)
            return Outcome.no("The " + pre.label() + " does not fit this way round. Turn the front to " + (across ? "south or north" : "east or west") + ": it fits your land that way.");
        if (at0 == null)
            return Outcome.no("The " + pre.label() + " needs " + w + " by " + d + " blocks and this land is " + (c.x1 - c.x0 + 1) + " by " + (c.z1 - c.z0 + 1)
                    + (group.size() > 1 ? " and does not fit with the plots touching it either" : "") + ". Buy a bigger parcel, or one that touches it (Buy land, At my land), or pick a smaller layout.");
        Order o = open(p, c, f, front & 3);
        o.preset = preset;
        o.x0 = at0[0]; o.z0 = at0[1]; o.x1 = o.x0 + w - 1; o.z1 = o.z0 + d - 1;
        o.land = SiteLand.others(group, c, o.x0, o.z0, o.x1, o.z1);
        if (customAt == null) {
            no = mayBuildAll(p, o);
            if (no != null) return Outcome.no(no);
        } else {
            String taken = spotTaken(lv, o.x0, o.z0, o.x1, o.z1);
            if (taken != null) return Outcome.no(taken);
        }
        if (fortPending(lv, o.x0, o.z0, o.x1, o.z1)) return Outcome.no(FORT_BUSY);
        o.slots.add(ground("clear", o.x0, o.z0, o.x1, o.z1));
        o.slots.add(ground("level", o.x0, o.z0, o.x1, o.z1));
        String[] kinds = {"road", "parking", "power"};
        List<List<int[]>> rects = List.of(pre.roads(), pre.parking(), pre.power());
        for (int k = 0; k < 3; k++) for (int[] r : rects.get(k)) {
            int[] a = turn(r[0], r[1], pre.w(), pre.d(), front), b = turn(r[2], r[3], pre.w(), pre.d(), front);
            o.slots.add(ground(kinds[k], o.x0 + Math.min(a[0], b[0]), o.z0 + Math.min(a[1], b[1]), o.x0 + Math.max(a[0], b[0]), o.z0 + Math.max(a[1], b[1])));
        }
        StringBuilder note = new StringBuilder();
        List<int[]> placedBoxes = new ArrayList<>();
        for (int i = 0; i < pre.pieces().size(); i++) {
            Preset.Part part = pre.pieces().get(i);
            String chosenId = overrides != null && overrides.containsKey(i) ? overrides.get(i) : part.piece();
            if (chosenId == null || chosenId.isEmpty()) continue;
            int[] at = turn(part.x(), part.z(), pre.w(), pre.d(), front);
            int cx = o.x0 + at[0], cz = o.z0 + at[1], rot = (part.rot() + front) & 3;
            if (isBlock(chosenId)) {
                var price = blockPrice(chosenId);
                if (price == null) { note.append("The ").append(blockName(chosenId)).append(" is left out: it is not on this server. "); continue; }
                Slot s = ground("block", cx, cz, cx, cz);
                s.piece = chosenId; s.price = price.price();
                o.slots.add(s);
                continue;
            }
            Catalogue.Piece cp = Catalogue.piece(chosenId);
            int tier = cp == null ? 0 : Math.max(0, Math.min(chosenId.equals(part.piece()) ? part.tier() : (cp.fort() && cp.tiers() > 1 ? 1 : part.tier()), cp.tiers() - 1));
            List<Slot> built = Builds.exists(chosenId) ? building(lv, f, chosenId, cx, cz, rot, look, tier) : null;
            if (built == null) { note.append("The ").append(chosenId.replace('_', ' ')).append(" is left out: it is not on this server. "); continue; }
            Slot b0 = built.get(0);
            if (b0.x0 < o.x0 || b0.z0 < o.z0 || b0.x1 > o.x1 || b0.z1 > o.z1) {
                note.append("The ").append(chosenId.replace('_', ' ')).append(" is left out: it does not fit inside this spot. "); continue;
            }
            boolean clash = overlapsSite(lv, b0.x0, b0.z0, b0.x1, b0.z1);
            if (!clash) for (int[] pb : placedBoxes) if (pb[2] >= b0.x0 && pb[0] <= b0.x1 && pb[3] >= b0.z0 && pb[1] <= b0.z1) { clash = true; break; }
            if (clash) {
                note.append("The ").append(chosenId.replace('_', ' ')).append(" is left out: something is already built on its spot. "); continue;
            }
            placedBoxes.add(new int[]{b0.x0, b0.z0, b0.x1, b0.z1});
            o.slots.addAll(built);
        }
        if (o.slots.stream().noneMatch(s -> s.kind.equals("building"))) return Outcome.no("Nothing of this layout can be built here. " + note);
        // 042 milsite: below
        if (keepWalls) for (Preset.Wall r : pre.walls()) {
            int[] a = turn(r.x1(), r.z1(), pre.w(), pre.d(), front), b = turn(r.x2(), r.z2(), pre.w(), pre.d(), front), g = r.gate() == null ? new int[2] : turn(r.gate()[0], r.gate()[1], pre.w(), pre.d(), front);
            List<Slot> run = SiteWalls.slots(lv, f, r.wall(), r.tier(), new int[]{o.x0 + Math.min(a[0], b[0]), o.z0 + Math.min(a[1], b[1]), o.x0 + Math.max(a[0], b[0]), o.z0 + Math.max(a[1], b[1]),
                    o.x0 + g[0], o.z0 + g[1], r.gate() == null ? 0 : 1});
            if (run == null) { note.append("A wall is left out: it is not on this server. "); continue; }
            Slot s = run.get(0);
            if (overlapsSite(lv, s.x0, s.z0, s.x1, s.z1)) { note.append("A piece of wall at ").append(s.cx).append(", ").append(s.cz).append(" is left out: something is already built there. "); continue; }
            o.slots.addAll(run);
        }
        if (keepPads) for (int[] pad : pre.pads()) {
            int[] at = turn(pad[0], pad[1], pre.w(), pre.d(), front);
            int h = net.indcomplex.ship.heli.SitePad.HALF;
            Slot s = ground("pad", o.x0 + at[0] - h, o.z0 + at[1] - h, o.x0 + at[0] + h, o.z0 + at[1] + h);
            if (!net.indcomplex.ship.heli.SitePad.on()) { note.append("The helipad is left out: helicopters are switched off. "); continue; }
            if (overlapsSite(lv, s.x0, s.z0, s.x1, s.z1)) { note.append("The helipad is left out: something is already built on its spot. "); continue; }
            s.price = net.indcomplex.ship.heli.Heli.PAD;
            o.slots.add(s);
        }
        if (pre.fence()) {
            Slot s = ground("fence", o.x0 + CrewRates.SLOPE, o.z0 + CrewRates.SLOPE, o.x1 - CrewRates.SLOPE, o.z1 - CrewRates.SLOPE);
            int gate = switch (pre.gate()) { case "west" -> 1; case "north" -> 2; case "east" -> 3; default -> 0; };
            s.rot = (gate + front) & 3;
            o.slots.add(s);
        }
        o.note = note.toString().trim();
        priceGround(o, f);
        return store(p, o);
    }

    /** New order for one piece (a headquarters) at x, z on own deeded land or on an owned dock lot. */
    public static Outcome surveySingle(ServerPlayer p, Claim.Kind kind, int claimId, String piece, String firm, int x, int z, int rot) {
        return surveySingle(p, kind, claimId, piece, firm, x, z, rot, 0);
    }
    public static Outcome surveySingle(ServerPlayer p, Claim.Kind kind, int claimId, String piece, String firm, int x, int z, int rot, int look) {
        if (!on()) return closed();
        if (p.level() != p.server.overworld()) return Outcome.no("Builders only work in the overworld. Go to your land first.");
        Claim c = claim(p.server, kind, claimId);
        String no = mayBuild(p, c);
        if (no != null) return Outcome.no(no);
        if (kind == Claim.Kind.EXT && !"drydock".equals(c.lotKind)) return Outcome.no("Builders work on your deeded land or on your dock lot.");
        if (kind == Claim.Kind.EXT && !piece.startsWith("hq_")) return Outcome.no("Only a headquarters can go on a dock lot. Other buildings need deeded land.");
        Catalogue.Firm f = firm(firm);
        if (f == null || !Builds.exists(piece)) return Outcome.no("Pick a building and a builder firm first.");
        if (kind == Claim.Kind.DEED && net.indcomplex.estate.Estate.on() && net.indcomplex.estate.Estate.siteOf(p.server.overworld(), c) != null
                && (piece.startsWith("mine_") || piece.startsWith("quarry_") || piece.startsWith("dock_")))
            return Outcome.no(net.indcomplex.estate.NotHere.ALL.get(piece.startsWith("dock_") ? 2 : 1).why());
        if (kind == Claim.Kind.DEED && net.indcomplex.estate.Estate.on() && net.indcomplex.estate.Estate.siteOf(p.server.overworld(), c) != null
                && (piece.startsWith("oil_") || piece.startsWith("refinery")))
            return Outcome.no(net.indcomplex.estate.NotHere.ALL.get(0).why());
        if (net.indcomplex.estate.Buildings.off(piece)) return Outcome.no(HqConfig.OFF);
        ServerLevel lv = p.server.overworld();
        if (!c.contains(x, z)) return Outcome.no("Stand on your " + landName(c).toLowerCase(java.util.Locale.ROOT) + " where you want the building, then press again.");
        List<Slot> built = building(lv, f, piece, x, z, rot & 3, look);
        if (built == null) return Outcome.no("There are no plans for that building.");
        Slot b = built.get(0);
        // 042 milsite: it may stand across the border to a touching plot of the same owner
        boolean within = b.x0 >= c.x0 && b.z0 >= c.z0 && b.x1 <= c.x1 && b.z1 <= c.z1;
        List<Claim> group = within || !SiteLand.on() ? List.of(c) : SiteLand.group(lv, c);
        int[][] land = SiteLand.boxes(group);
        if (!within && !SiteLand.covers(land, b.x0, b.z0, b.x1, b.z1))
            return Outcome.no("The building needs " + (b.x1 - b.x0 + 1) + " by " + (b.z1 - b.z0 + 1) + " blocks around you and does not fit on your land there. Stand further from the edge.");
        ConstructData.Site room = net.indcomplex.construct.Jobs.reserve(lv, p, piece, x, z);
        if (room != null && kind == Claim.Kind.DEED) return addon(p, claimId, room.id, piece, firm, look);
        if (overlapsSite(lv, b.x0, b.z0, b.x1, b.z1)) return Outcome.no("Something is already built on that spot. Stand on free ground and press again.");
        Order o = open(p, c, f, rot & 3);
        o.x0 = Math.max(c.x0, b.x0 - 3); o.z0 = Math.max(c.z0, b.z0 - 3); o.x1 = Math.min(c.x1, b.x1 + 3); o.z1 = Math.min(c.z1, b.z1 + 3);
        if (!within) {
            o.x0 = b.x0; o.z0 = b.z0; o.x1 = b.x1; o.z1 = b.z1;
            for (int i = 0; i < 3; i++) {
                if (SiteLand.covers(land, o.x0 - 1, o.z0, o.x1, o.z1)) o.x0--;
                if (SiteLand.covers(land, o.x0, o.z0 - 1, o.x1, o.z1)) o.z0--;
                if (SiteLand.covers(land, o.x0, o.z0, o.x1 + 1, o.z1)) o.x1++;
                if (SiteLand.covers(land, o.x0, o.z0, o.x1, o.z1 + 1)) o.z1++;
            }
            o.land = SiteLand.others(group, c, o.x0, o.z0, o.x1, o.z1);
            no = mayBuildAll(p, o);
            if (no != null) return Outcome.no(no);
        }
        if (fortPending(lv, o.x0, o.z0, o.x1, o.z1)) return Outcome.no(FORT_BUSY);
        if (kind == Claim.Kind.DEED) {
            o.slots.add(ground("clear", o.x0, o.z0, o.x1, o.z1));
            o.slots.add(ground("level", o.x0, o.z0, o.x1, o.z1));
        }
        o.slots.addAll(built);
        priceGround(o, f);
        return store(p, o);
    }

    /** An add-on built on ground that was reserved for it (a finished building with nothing above the ground), same centre and turn. */
    public static Outcome addon(ServerPlayer p, int claimId, int groundSiteId, String piece, String firm, int look) {
        if (!on()) return closed();
        if (!net.indcomplex.turnkey.Turnkey.on()) return Outcome.no(net.indcomplex.turnkey.Turnkey.OFF);
        Claim c = claim(p.server, Claim.Kind.DEED, claimId);
        String no = mayBuild(p, c);
        if (no != null) return Outcome.no(no);
        ServerLevel lv = p.server.overworld();
        ConstructData.Site g = ConstructData.get(lv).sites.get(groundSiteId);
        if (g == null || !g.done || !g.what.equals("launch_ground") || !c.contains(g.cx, g.cz)) return Outcome.no("There is no reserved ground for that on this land.");
        Catalogue.Firm f = firm(firm);
        if (f == null || !Builds.exists(piece)) return Outcome.no("Pick a building and a builder firm first.");
        List<Slot> built = building(lv, f, piece, g.cx, g.cz, g.rot, look);
        if (built == null) return Outcome.no("There are no plans for that building.");
        Slot b = built.get(0);
        if (b.x0 < c.x0 || b.z0 < c.z0 || b.x1 > c.x1 || b.z1 > c.z1) return Outcome.no("The add-on does not fit on your land there.");
        for (ConstructData.Site s : ConstructData.get(lv).sites.values())
            if (s != g && s.x1b >= b.x0 && s.x0b <= b.x1 && s.z1b >= b.z0 && s.z0b <= b.z1 && !s.wall) return Outcome.no("Something else is built on the reserved ground.");
        Order o = open(p, c, f, g.rot);
        o.over = g.id;
        o.x0 = Math.max(c.x0, b.x0 - 3); o.z0 = Math.max(c.z0, b.z0 - 3); o.x1 = Math.min(c.x1, b.x1 + 3); o.z1 = Math.min(c.z1, b.z1 + 3);
        o.slots.add(ground("clear", o.x0, o.z0, o.x1, o.z1));
        o.slots.add(ground("level", o.x0, o.z0, o.x1, o.z1));
        o.slots.addAll(built);
        priceGround(o, f);
        Slot dear = built.stream().max(java.util.Comparator.comparingLong(s -> s.price)).orElse(b);
        long off = Math.min(dear.price, net.indcomplex.construct.Jobs.RESERVE);
        dear.price -= off; o.total -= off;
        return store(p, o);
    }

    private static Order mine(ServerPlayer p, int orderId) {
        Order o = CampusData.get(p.server).orders.get(orderId);
        return o != null && o.open() && canManage(p, o) ? o : null;
    }

    public static long deposit(Order o) {
        long first = o.slots.isEmpty() ? 0 : o.slots.get(0).price;
        return Math.min(o.total, Math.max(first, Math.round(o.total * CrewRates.DEPOSIT)));
    }
    /** What the site account still lacks to finish the whole order. */
    public static long stillNeeded(Order o) {
        long need = 0;
        for (Slot s : o.slots) if (s.state != Slot.State.DONE && s.state != Slot.State.SKIPPED) need += s.price - s.paid;
        return Math.max(0, need - o.siteAccount);
    }
    /** What the next step that has not been paid for still lacks. */
    public static long nextNeeded(Order o) {
        for (Stage st : Stage.values()) for (Slot s : o.slots)
            if (s.state != Slot.State.DONE && s.state != Slot.State.SKIPPED && s.paid < s.price && Stepper.stageOf(s.kind) == st && s.price > o.siteAccount)
                return s.price - o.siteAccount;
        return 0;
    }
    /** What comes back for a piece the crew has started: nine tenths of the part not done. */
    static long undone(Slot s) {
        if (s.state == Slot.State.DONE || s.state == Slot.State.SKIPPED || s.paid <= 0) return 0;
        double done = s.size > 0 ? Math.min(1.0, (s.cursor - s.left.length) / (double) s.size) : 0;
        return Math.round(s.paid * (1 - done) * CrewRates.UNDONE_BACK);
    }
    /** What Cancel gives back right now. */
    public static long refundable(Order o) { return o.siteAccount + o.slots.stream().mapToLong(Campus::undone).sum(); }

    /** What the order builds or paves. */
    static List<net.indcomplex.landsale.Area> boxes(Order o) {
        if (o.works() || o.claimKind != Claim.Kind.DEED) return List.of();
        return o.slots.stream().filter(s -> !s.kind.equals("clear") && !s.kind.equals("level") && !s.kind.equals("fence") && !s.kind.equals("foundation"))
                .map(s -> new net.indcomplex.landsale.Area(s.x0, s.z0, s.x1, s.z1)).toList();
    }

    public static Outcome confirm(ServerPlayer p, int orderId, boolean removeTall) {
        if (!on()) return closed();
        Order o = mine(p, orderId);
        if (o == null) return Outcome.no("That order is not open.");
        if (o.state == Order.State.SURVEY) return Outcome.no("Waiting: the survey is not finished yet.");
        if (o.state == Order.State.ACTIVE && removeTall && !o.removeTall) {
            if (!stillHis(p, o)) return Outcome.no("That is not your land any more. Press Cancel.");
            o.removeTall = true; o.waiting = "";
            Stepper.memory(o).sleep = 0; Stepper.memory(o).retry.clear();
            CampusData.get(p.server).setDirty();
            return Outcome.yes("The builders take the natural ground down too.");
        }
        if (o.state != Order.State.REVIEW) return Outcome.no("This order is already confirmed.");
        if (!o.seen) return Outcome.no("Waiting: open " + (net.indcomplex.turnkey.launch.LaunchOrder.launch(o) ? "Launch Site" : "Sites") + " on your tablet and look at what gets removed, then press Confirm there.");
        if (!stillHis(p, o)) return Outcome.no("That is not your land any more. Press Cancel.");
        if (fortPending(p.server.overworld(), o.x0, o.z0, o.x1, o.z1)) return Outcome.no(FORT_BUSY);
        ServerLevel ow = p.server.overworld();
        List<net.indcomplex.landsale.Area> boxes = boxes(o);
        var move = net.indcomplex.land.DriveMove.find(ow, p.getUUID(), boxes);
        if (move != null && !move.ready) {
            move.then = () -> { if (!p.hasDisconnected()) p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Builders] " + confirm(p, orderId, removeTall).say())); };
            return Outcome.yes("Working out how your drive goes round the new building. The order is confirmed by itself in a moment. Moving the drive is free.");
        }
        if (move != null && !move.no.isEmpty()) return Outcome.no(move.no);
        if (move != null && !move.lost().isEmpty() && !move.told) { move.told = true; return Outcome.no(move.lost() + " Press Confirm again to build anyway."); }
        if (!removeTall) {
            ServerLevel lv = p.server.overworld();
            var logs = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(o.logs);
            o.removeTall = false;
            for (Slot t : o.slots) {
                if (!t.kind.equals("building") && !t.kind.equals("foundation")) continue;
                var plan = Stepper.plan(lv, t);
                if (plan == null) continue;
                for (int cx = t.x0 >> 4; cx <= t.x1 >> 4; cx++) for (int cz = t.z0 >> 4; cz <= t.z1 >> 4; cz++) lv.getChunk(cx, cz);
                var cells = Work.cells(plan, t.kind.equals("foundation"), o.claimKind == Claim.Kind.EXT);
                if (Work.needsTick(lv, o, logs, cells, Work.left(lv, o, logs, cells, new net.minecraft.core.BlockPos[1])))
                    return Outcome.no("Natural ground stands above the land where the " + (Catalogue.piece(t.piece) == null ? "building" : Catalogue.piece(t.piece).label().toLowerCase(java.util.Locale.ROOT))
                            + " goes. Tick Also remove natural blocks, then press Confirm. Plain stone or dirt you laid yourself up there would go too.");
            }
        }
        long take = deposit(o);
        Account a = Account.charge(p, take, "Builders: deposit for order " + o.id);
        if (a == null) return Outcome.no("You need " + Stepper.money(take) + " for the deposit.");
        for (Slot t : o.slots) if (t.kind.equals("building") || t.kind.equals("foundation") || t.kind.equals("block"))
            net.indcomplex.war.ThreatHooks.covered.box(p.server.overworld(), new net.minecraft.world.level.levelgen.structure.BoundingBox(t.x0, p.server.overworld().getMinBuildHeight(), t.z0, t.x1, p.server.overworld().getMaxBuildHeight(), t.z1));
        ConstructData.Site g = o.over > 0 ? ConstructData.get(p.server.overworld()).sites.get(o.over) : null;
        if (g != null) for (int i = 0; i < g.pos.size(); i++) {
            var at = g.pos.get(i);
            var now = p.server.overworld().getBlockState(at);
            if (at.getY() > g.floorY && now.getBlock() == g.state.get(i).getBlock() && !now.hasBlockEntity())
                p.server.overworld().setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        }
        var things = Works.things(ow, p.getUUID(), boxes);
        if (move != null || !things.isEmpty()) {
            for (var b : boxes) for (int x = Math.max(b.x0(), o.x0); x <= Math.min(b.x1(), o.x1); x++) for (int z = Math.max(b.z0(), o.z0); z <= Math.min(b.z1(), o.z1); z++) {
                var q = new net.minecraft.core.BlockPos(x, Ground.top(ow, x, z), z);
                var now = ow.getBlockState(q);
                // the crew looks at each column again before it touches it
                if (move != null && move.paving(q, now) || things.stream().anyMatch(t -> t.is(ow, q, now))) o.hard.clear(Work.index(o, x, z));
            }
            if (move != null) move.apply();
            Works.giveWay(ow, things, boxes);
        }
        o.account = a; o.siteAccount = take; o.removeTall = removeTall;
        o.state = Order.State.ACTIVE; o.waiting = "";
        CampusData.get(p.server).setDirty();
        return Outcome.yes("Confirmed. " + Stepper.money(take) + " is in the site account. " + Stepper.money(o.total - take) + " more is needed for the whole order.");
    }

    /** amount: more than 0 = that much, 0 = what the next stage lacks, below 0 = enough for the whole order. */
    public static Outcome topUp(ServerPlayer p, int orderId, long amount) {
        if (!on()) return closed();
        Order o = mine(p, orderId);
        if (o == null || o.state != Order.State.ACTIVE) return Outcome.no("That order is not running.");
        long need = stillNeeded(o), pay = amount > 0 ? Math.min(amount, need) : amount == 0 ? Math.min(nextNeeded(o), need) : need;
        if (pay <= 0) return Outcome.no(amount == 0 ? "The next stage is paid for already." : "The whole order is paid for already.");
        if (!o.account.payingWith(p)) return Outcome.no("This order was paid " + (o.account.bizId().isEmpty() ? "from your own account" : "by " + Business.nameOf(o.account.bizId())) + ". Switch to paying that way, then press again.");
        if (Account.charge(p, pay, "Builders: site account of order " + o.id) == null) return Outcome.no("You need " + Stepper.money(pay) + ".");
        o.siteAccount += pay;
        Stepper.memory(o).sleep = 0;
        o.waiting = "";
        CampusData.get(p.server).setDirty();
        return Outcome.yes("Paid " + Stepper.money(pay) + " into the site account. It now holds " + Stepper.money(o.siteAccount) + ".");
    }

    public static Outcome skip(ServerPlayer p, int orderId, int slot) {
        if (!on()) return closed();
        Order o = mine(p, orderId);
        if (o == null || o.state != Order.State.ACTIVE || slot < 0 || slot >= o.slots.size()) return Outcome.no("That order is not running.");
        Slot s = o.slots.get(slot);
        if (!s.kind.equals("building") && !s.kind.equals("foundation") && !s.kind.equals("block") && !s.kind.equals("pad")) return Outcome.no("Only a building can be skipped.");
        if (s.state == Slot.State.DONE || s.state == Slot.State.SKIPPED) return Outcome.no("That part is finished already.");
        long back = 0;
        // the foundation and the building of one spot go together
        for (Slot t : o.slots) {
            if (t != s && !(t.cx == s.cx && t.cz == s.cz && t.piece.equals(s.piece))) continue;
            if (t.state == Slot.State.DONE || t.state == Slot.State.SKIPPED) continue;
            back += undone(t);
            t.state = Slot.State.SKIPPED; t.waiting = "";
        }
        back(p.server, o, back, "Builders: skipped part of order " + o.id);
        Stepper.memory(o).sleep = 0;
        o.waiting = "";
        CampusData.get(p.server).setDirty();
        return Outcome.yes("Left out." + (back > 0 ? " " + Stepper.money(back) + " went back to the account that paid." : " Its money is not taken."));
    }

    /** 042 milsite: the pad crew gave up on a pad of an order and paid the payer back: the list must not say it stands. */
    public static void padFailed(MinecraftServer s, int x, int z, java.util.UUID payer, long back) {
        CampusData d = CampusData.get(s);
        d.orders.values().stream().filter(o -> payer.equals(o.account.player())).sorted(java.util.Comparator.comparingInt((Order o) -> -o.id))
                .flatMap(o -> o.slots.stream().filter(t -> t.kind.equals("pad") && t.state == Slot.State.DONE && t.cx == x && t.cz == z).map(t -> java.util.Map.entry(o, t))).findFirst().ifPresent(e -> {
                    e.getValue().state = Slot.State.SKIPPED;
                    e.getKey().refunded += back; e.getKey().spent -= back;
                    d.setDirty();
                });
    }

    static void back(MinecraftServer s, Order o, long amount, String reason) {
        if (amount <= 0) return;
        o.account.refund(s, amount, reason);
        o.refunded += amount;
        o.spent -= amount;
    }

    public static Outcome cancel(ServerPlayer p, int orderId) {
        Order o = CampusData.get(p.server).orders.get(orderId);
        if (o == null || !o.open() || !canSee(p, o)) return Outcome.no("That order is not open.");
        CampusData d = CampusData.get(p.server);
        if (o.state != Order.State.ACTIVE) {
            d.orders.remove(o.id);
            d.setDirty();
            return Outcome.yes("The order is dropped. No money was taken and no block was changed.");
        }
        long back = stop(p.server, o);
        d.setDirty();
        return Outcome.yes("Cancelled. " + Stepper.money(back) + " went back to the account that paid. What is built stays.");
    }

    /** Ends a running order and pays back; returns what came back. */
    private static long stop(MinecraftServer s, Order o) {
        long back = refundable(o), extra = back - o.siteAccount;
        if (o.siteAccount > 0) { o.account.refund(s, o.siteAccount, "Builders: order " + o.id + " cancelled"); o.refunded += o.siteAccount; o.siteAccount = 0; }
        back(s, o, extra, "Builders: order " + o.id + " cancelled");
        o.state = Order.State.CANCELLED; o.waiting = "";
        Crew.dismiss(s.overworld(), o);
        o.trim();
        return back;
    }

    public static boolean canManage(ServerPlayer p, Order o) {
        return p.getUUID().equals(o.account.player()) || (!o.account.bizId().isEmpty() && Business.isMember(o.account.bizId(), p.getUUID()));
    }
    public static boolean canSee(ServerPlayer p, Order o) { return canManage(p, o) || (o.open() && ownsLand(p, o)); }
    private static boolean ownsLand(ServerPlayer p, Order o) {
        for (Claim c : land(p.server, o)) {
            if (p.getUUID().equals(c.owner)) return true;
            var b = c.biz.isEmpty() ? null : net.indcomplex.business.BizData.get(p.server).biz.get(c.biz);
            if (b != null && b.role(p.getUUID()) >= net.indcomplex.business.BizData.OWNER) return true;
        }
        return false;
    }
    static Outcome clearRow(ServerPlayer p, int orderId) {
        CampusData d = CampusData.get(p.server);
        Order o = d.orders.get(orderId);
        if (o == null || o.open() || !canManage(p, o)) return Outcome.no("Only a finished or cancelled order of yours can be cleared.");
        o.cleared = true;
        d.setDirty();
        return Outcome.yes("");
    }
    public static List<Order> ordersFor(ServerPlayer p) {
        List<Order> out = new ArrayList<>();
        for (Order o : CampusData.get(p.server).orders.values()) if (canSee(p, o)) out.add(o);
        return out;
    }

    /** True where a running order's crew works, so the ordinary builders keep off it. */
    public static boolean buildingAt(ServerLevel lv, int x0, int z0, int x1, int z1) { return spotTaken(lv, x0, z0, x1, z1) != null; }
    public static String spotTaken(ServerLevel lv, int x0, int z0, int x1, int z1) {
        String out = null;
        if (net.indcomplex.ship.heli.PadBuy.overlaps(lv.getServer(), x0, z0, x1, z1)) return "A helipad or flight terminal is there (your land's Helipad screen can remove the pad).";
        for (Order o : CampusData.get(lv.getServer()).orders.values()) {
            if (!o.open() || o.x1 < x0 || o.x0 > x1 || o.z1 < z0 || o.z0 > z1) continue;
            if (o.flat()) { if (out == null) out = "This land is still being made flat (" + Flat.status(o) + ")."; continue; }
            if (o.state == Order.State.ACTIVE) return "A builder crew is working there.";
            out = "A build order is waiting on this spot: confirm or drop it in Sites.";
        }
        return out;
    }

    /** 042 ground: does an open order's surveyed ground cover this column? */
    public static boolean covers(MinecraftServer s, int x, int z) {
        for (Order o : CampusData.get(s).orders.values()) if (o.open() && x >= o.x0 && x <= o.x1 && z >= o.z0 && z <= o.z1) return true;
        return false;
    }

    /** The open order on this claim, or null. */
    public static Order orderOn(MinecraftServer s, Claim.Kind kind, int claimId) {
        for (Order o : CampusData.get(s).orders.values()) if (o.open() && o.on(kind, claimId)) return o;
        return null;
    }
    public static boolean busy(int claimId) { return busy(Claim.Kind.DEED, claimId); }
    public static boolean busy(Claim.Kind kind, int claimId) {
        MinecraftServer s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        Order o = s == null ? null : orderOn(s, kind, claimId);
        return o != null && !o.flat();
    }
    /** True while any open order was paid by this company. For company close. */
    public static boolean busyCompany(String bizId) {
        MinecraftServer s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        return s != null && !bizId.isEmpty() && CampusData.get(s).orders.values().stream().anyMatch(o -> o.open() && o.account.bizId().equals(bizId));
    }

    public static Outcome surveyLot(ServerPlayer p, int claimId, String piece, String firm, int cx, int cz, int rot,
                                    net.indcomplex.landsale.Area box, List<net.indcomplex.landsale.Area> roads,
                                    List<net.indcomplex.landsale.Area> parking, String say, int look) {
        if (!on()) return closed();
        if (net.indcomplex.estate.Buildings.off(piece)) return Outcome.no(HqConfig.OFF);
        Claim c = claim(p.server, Claim.Kind.DEED, claimId);
        String no = mayBuild(p, c);
        if (no != null) return Outcome.no(no);
        Catalogue.Firm f = firm(firm);
        if (f == null || !Builds.exists(piece)) return Outcome.no("Pick a building and a builder firm first.");
        ServerLevel lv = p.server.overworld();
        List<Slot> built = building(lv, f, piece, cx, cz, rot & 3, look);
        if (built == null) return Outcome.no("There are no plans for that building.");
        if (overlapsSite(lv, built.get(0).x0, built.get(0).z0, built.get(0).x1, built.get(0).z1)) return Outcome.no("Something is already built on that spot.");
        Order o = open(p, c, f, rot & 3);
        o.x0 = box.x0(); o.z0 = box.z0(); o.x1 = box.x1(); o.z1 = box.z1();
        o.slots.add(ground("clear", o.x0, o.z0, o.x1, o.z1));
        o.slots.add(ground("level", o.x0, o.z0, o.x1, o.z1));
        for (var a : roads) o.slots.add(ground("road", a.x0(), a.z0(), a.x1(), a.z1()));
        for (var a : parking) o.slots.add(ground("parking", a.x0(), a.z0(), a.x1(), a.z1()));
        o.slots.addAll(built);
        o.note = say;
        priceGround(o, f);
        return store(p, o);
    }

    /** Opens the builders' own page on the order that was just made. */
    public static void showLast(ServerPlayer p, Outcome out) {
        CampusData d = CampusData.get(p.server);
        Order o = d.orders.get(d.nextId - 1);
        if (o == null) return;
        net.minecraft.nbt.CompoundTag t = CampusView.order(o);
        t.putBoolean("mine", true);
        t.putString("say", out.say());
        CampusNet.send(p, "order", t);
    }
}

