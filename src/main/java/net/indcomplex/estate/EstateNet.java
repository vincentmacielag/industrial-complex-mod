/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.estate;

import java.util.List;
import java.util.function.Consumer;
import net.indcomplex.business.BizData;
import net.indcomplex.business.Business;
import net.indcomplex.campus.Works;
import net.indcomplex.land.PlotRoads;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.core.Reg;
import net.indcomplex.hq.Outcome;
import net.indcomplex.landsale.Area;
import net.indcomplex.landsale.Land;
import net.indcomplex.landsale.LandSize;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class EstateNet {
    private EstateNet() {}

    /** Set by the client (client/estate); a no-op on a dedicated server. */
    public static Consumer<CompoundTag> handler = t -> {};

    public record Req(String action, CompoundTag data) implements CustomPacketPayload {
        public static final Type<Req> TYPE = new Type<>(Reg.id("estate_req"));
        public static final StreamCodec<FriendlyByteBuf, Req> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUtf(v.action, 16); b.writeNbt(v.data); }, b -> new Req(b.readUtf(16), b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record State(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Reg.id("estate_state"));
        public static final StreamCodec<FriendlyByteBuf, State> CODEC = StreamCodec.of(
                (b, v) -> b.writeNbt(v.tag), b -> new State(b.readNbt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        PayloadRegistrar r = e.registrar("1").optional();
        r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> handler.accept(p.tag()));
        r.playToServer(Req.TYPE, Req.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) handle(sp, p.action(), p.data() == null ? new CompoundTag() : p.data());
        });
    }

    /** True when p owns c personally, or is an owner/partner of the active company holding c. */
    private static boolean mayManage(ServerPlayer p, Claim c) {
        if (c == null || c.owner == null) return false;
        if (p.getUUID().equals(c.owner)) return true;
        if (!c.company()) return false;
        BizData.Biz b = BizData.get(p.server).biz.get(c.biz);
        return b != null && b.role(p.getUUID()) >= BizData.PARTNER;
    }

    static void handle(ServerPlayer p, String action, CompoundTag d) {
        if (!Estate.on()) {
            CompoundTag t = new CompoundTag();
            t.putString("say", "Shared sites are switched off on this server.");
            PacketDistributor.sendToPlayer(p, new State(t));
            return;
        }
        ServerLevel ow = p.server.overworld();
        Claim c = pick(p, d.getInt("claim"));
        EstateData.Site site = Estate.siteOf(ow, c);
        if (site == null) {
            CompoundTag t = new CompoundTag();
            t.putString("say", "You have no parcel yet. Buy one under Buy land.");
            PacketDistributor.sendToPlayer(p, new State(t));
            return;
        }
        Claim first = Estate.claims(ow, site).get(0);
        boolean owner = mayManage(p, first);
        Outcome o = null;
        LandGrow.Offer offer = null;
        switch (action) {
            case "name" -> {
                String n = d.getString("name").replaceAll("[\\p{Cntrl}§]", "").trim();
                if (!owner) o = Outcome.no("Only the land owner may name the site.");
                else {
                    site.name = n.substring(0, Math.min(32, n.length()));
                    EstateData.get(p.server).setDirty();
                    o = Outcome.yes(site.name.isEmpty() ? "Name removed." : "The site is now called " + site.name + ".");
                }
            }
            case "company" -> o = company(p, site, d.getInt("building"), d.getString("biz"));
            case "share" -> {
                int id = d.getInt("building");
                if (!owner || Estate.buildings(ow, site).stream().noneMatch(x -> x.id == id)) o = Outcome.no("Only the land owner may change that.");
                else {
                    boolean off = !site.apart.remove(id) && site.apart.add(id);
                    EstateData.get(p.server).setDirty();
                    o = Outcome.yes(off ? "Sorters only take its goods to and from its own company's warehouse now." : "It shares the warehouse again.");
                }
            }
            case "join" -> o = LandGrow.join(p, site.id);
            case "hire" -> o = Sorters.hire(p, site.id);
            case "send" -> o = Hangars.sendFromSite(p, site.id, null);
            case "add", "buyadd" -> offer = LandGrow.addLand(p, site.id, Direction.from2DDataValue(d.getInt("side")), d.getInt("depth"));
            case "up", "buyup" -> offer = LandGrow.upgrade(p, site.id, LandGrow.next(Estate.areas(ow, site)));
            case "drive", "retryroad" -> o = roads(p, site, owner, action);
            case "works" -> o = works(p, site, d);
            case "flat" -> o = flat(p, site, d.getInt("on"));
            default -> { }
        }
        if (offer != null && action.startsWith("buy")) {
            ListTag seen = d.getList("pieces", net.minecraft.nbt.Tag.TAG_COMPOUND);
            o = LandGrow.buy(p, site.id, offer, d.getLong("price"), seen);
            if (o.ok() || offer.ok() && d.getLong("price") == offer.price() && offer.pieces().equals(seen)) offer = null;
        }
        CompoundTag t = state(p, site);
        if (action.equals("works") && o != null && o.ok()) net.indcomplex.campus.Campus.showLast(p, o);
        if (o != null) { t.putString("say", o.say()); t.putBoolean("ok", o.ok()); }
        if (offer != null) {
            CompoundTag q = new CompoundTag();
            q.putBoolean("up", action.endsWith("up"));
            q.put("pieces", offer.pieces());
            q.putBoolean("wait", offer.pending());
            q.putLong("price", offer.price());
            q.putString("after", offer.ok() ? "After: " + offer.after().say() : offer.refusal());
            q.putBoolean("ok", offer.ok());
            t.put("offer", q);
        }
        PacketDistributor.sendToPlayer(p, new State(t));
    }

    private static Claim pick(ServerPlayer p, int claim) {
        ServerLevel ow = p.server.overworld();
        PropertyData d = PropertyData.get(ow);
        for (Claim c : d.deeds) if (c.id == claim && c.isMember(p.getUUID())) return c;
        Claim here = p.serverLevel() == ow ? d.claimAt(p.getBlockX(), p.getBlockZ()) : null;
        if (here != null && here.isMember(p.getUUID()) && (Land.isParcel(ow, here) || EstateData.get(p.server).holding(here.id) != null)) return here;
        List<Claim> mine = Land.parcelsOf(p);
        return mine.isEmpty() ? null : mine.get(0);
    }

    private static Outcome company(ServerPlayer p, EstateData.Site site, int building, String biz) {
        ServerLevel ow = p.server.overworld();
        ConstructData.Site b = Estate.buildings(ow, site).stream().filter(x -> x.id == building).findFirst().orElse(null);
        if (b == null) return Outcome.no("That building is not on this site.");
        Claim land = PropertyData.get(ow).claimAt((b.x0b + b.x1b) / 2, (b.z0b + b.z1b) / 2);
        if (land == null || !mayManage(p, land)) return Outcome.no("Only the land owner or a company partner may choose who uses a building.");
        if (biz.isEmpty()) {
            site.company.remove(building);
            EstateData.get(p.server).setDirty();
            return Outcome.yes("The building follows the land's own rules again.");
        }
        if (!Estate.companyAllowed(p.server, land, biz)) return Outcome.no("Only a company you own, or one under the same parent company, may use a building here.");
        site.company.put(building, biz);
        EstateData.get(p.server).setDirty();
        return Outcome.yes("Members of " + Business.nameOf(biz) + " and you may use that building now.");
    }

    private static Outcome roads(ServerPlayer p, EstateData.Site site, boolean owner, String action) {
        if (!Works.on()) return Outcome.no(Works.OFF);
        if (!owner) return Outcome.no("Only the land owner may do that.");
        ServerLevel ow = p.server.overworld();
        if (action.equals("drive")) {
            PlotRoads.lay(p.server, Estate.buildings(ow, site));
            return Outcome.yes("The drives are laid as soon as the land is loaded. They are free.");
        }
        PlotRoads.retry(p.server, Estate.claims(ow, site), Estate.buildings(ow, site));
        return Outcome.yes("Looking again, further out. Stay on the land for a moment.");
    }

    private static Outcome flat(ServerPlayer p, EstateData.Site site, int on) {
        ServerLevel ow = p.server.overworld();
        for (Claim c : Estate.claims(ow, site)) if (c.id == on) {
            if (!mayManage(p, c)) return Outcome.no("Only the plot's owner or a company partner can do this.");
            String no = net.indcomplex.campus.Flat.order(ow, c, p.getUUID());
            return no.isEmpty() ? Outcome.yes("The builders make this plot flat now, free. It takes about " + net.indcomplex.campus.Flat.minutes(c) + " minutes; Sites shows how far they are.") : Outcome.no(no);
        }
        return Outcome.no("That ground is not part of this site.");
    }

    private static Outcome works(ServerPlayer p, EstateData.Site site, CompoundTag d) {
        ServerLevel ow = p.server.overworld();
        int on = d.getInt("on");
        if (Estate.claims(ow, site).stream().noneMatch(c -> c.id == on)) return Outcome.no("That ground is not part of this site.");
        java.util.List<String> keys = new java.util.ArrayList<>();
        ListTag l = d.getList("items", net.minecraft.nbt.Tag.TAG_STRING);
        for (int i = 0; i < Math.min(16, l.size()); i++) keys.add(l.getString(i));
        return Works.survey(p, on, keys, d.getBoolean("water"));
    }

    private static void siteworks(ServerPlayer p, EstateData.Site site, CompoundTag t) {
        t.putBoolean("works_on", Works.on());
        if (!Works.on()) return;
        ServerLevel ow = p.server.overworld();
        List<Claim> claims = Estate.claims(ow, site);
        Claim on = claims.get(0);
        if (p.serverLevel() == ow) for (Claim c : claims) if (c.contains(p.getBlockX(), p.getBlockZ())) on = c;
        t.putInt("on", on.id);
        t.putString("on_name", (on.x1 - on.x0 + 1) + " x " + (on.z1 - on.z0 + 1) + " at " + (on.x0 + on.x1) / 2 + ", " + (on.z0 + on.z1) / 2);
        t.putBoolean("busy", net.indcomplex.campus.Campus.busy(on.id));
        t.putString("noflat", net.indcomplex.campus.Flat.why(ow, on));
        t.putInt("flatmin", net.indcomplex.campus.Flat.minutes(on));
        ListTag items = new ListTag();
        for (Works.Item i : Works.quote(ow, site, on)) {
            CompoundTag o = new CompoundTag();
            o.putString("key", i.key()); o.putString("label", i.label()); o.putLong("price", i.price());
            o.putBoolean("done", i.done()); o.putString("why", i.why());
            ListTag r = new ListTag();
            for (Area a : i.rects()) r.add(a.toTag());
            o.put("rects", r);
            items.add(o);
        }
        t.put("items", items);
        List<ConstructData.Site> built = Estate.buildings(ow, site);
        List<String> keys = new java.util.ArrayList<>();
        for (Claim c : claims) keys.add("claim:" + c.id);
        for (ConstructData.Site b : built) keys.add("drive:" + b.id);
        ListTag routes = new ListTag();
        for (String key : keys) {
            List<int[]> pts = PlotRoads.route(p.server, key);
            if (pts.size() < 2) continue;
            int[] a = new int[pts.size() * 2];
            for (int i = 0; i < pts.size(); i++) { a[i * 2] = pts.get(i)[0]; a[i * 2 + 1] = pts.get(i)[1]; }
            routes.add(new net.minecraft.nbt.IntArrayTag(a));
        }
        t.put("routes", routes);
        t.putInt("waiting", PlotRoads.waiting(p.server, built));
        t.putString("road_note", PlotRoads.status(p.server, on, built));
        t.putBoolean("noway", PlotRoads.failed(p.server, claims, built));
    }

    private static String room(Fit.Count c) {
        String[] word = {"big", "medium", "small"};
        int[] n = {c.big(), c.medium(), c.small()};
        java.util.List<String> parts = new java.util.ArrayList<>();
        for (int i = 0; i < 3; i++) if (n[i] > 0) parts.add(n[i] + " " + word[i]);
        if (parts.isEmpty()) return "no room for more";
        String last = parts.remove(parts.size() - 1);
        return "room for " + (parts.isEmpty() ? last : String.join(", ", parts) + " and " + last);
    }

    private static CompoundTag state(ServerPlayer p, EstateData.Site site) {
        ServerLevel ow = p.server.overworld();
        CompoundTag t = new CompoundTag();
        List<Claim> claims = Estate.claims(ow, site);
        List<Area> land = Estate.areas(ow, site), taken = Estate.taken(ow, site);
        Claim first = claims.get(0);
        t.putInt("claim", first.id);
        t.putString("name", site.name);
        t.putBoolean("owner", mayManage(p, first));
        t.putInt("px", p.getBlockX()); t.putInt("pz", p.getBlockZ());
        ListTag l = new ListTag();
        long blocks = 0;
        for (Area a : land) { l.add(a.toTag()); blocks += LandGrow.blocks(a); }
        t.put("land", l);
        List<ConstructData.Site> built = Estate.buildings(ow, site);
        Fit.Count more = Fit.count(land, taken);
        String left = more.total() == 0 && !LandGrow.kinds(land, taken).equals("No kind of facility fits.") ? "room only for compact kinds" : null;
        t.putString("used", left != null ? "Builder buildings: " + built.size() + ", " + left + "."
                : "Builder buildings: " + built.size() + " of about " + (built.size() + more.total()) + ", " + room(more) + ".");
        t.putString("size", land.size() + (land.size() == 1 ? " piece, " : " pieces, ") + String.format("%,d", blocks) + " square blocks");
        t.putString("kinds", LandGrow.kinds(land, taken));
        t.putString("launch", LandGrow.padLine(ow, land));
        ListTag bl = new ListTag();
        for (ConstructData.Site b : built) {
            CompoundTag o = Estate.footprint(b).toTag();
            o.putInt("id", b.id);
            o.putString("label", Estate.buildingName(b));
            String biz = site.company.getOrDefault(b.id, "");
            o.putString("biz", Business.nameOf(biz) == null ? "" : biz);
            o.putBoolean("done", b.done);
            o.putBoolean("shares", !site.apart.contains(b.id));
            bl.add(o);
        }
        t.put("buildings", bl);
        ListTag cl = new ListTag();
        BizData bd = BizData.get(p.server);
        for (BizData.Biz b : bd.biz.values()) {
            if (!Estate.companyAllowed(p.server, first, b.id)) continue;
            CompoundTag o = new CompoundTag();
            o.putString("id", b.id); o.putString("name", b.name);
            cl.add(o);
        }
        t.put("companies", cl);
        ListTag other = new ListTag();
        java.util.Set<Integer> seen = new java.util.LinkedHashSet<>();
        for (Claim c : Land.parcelsOf(p)) {
            EstateData.Site s = EstateData.get(p.server).holding(c.id);
            seen.add(s == null ? c.id : s.claims.iterator().next());
        }
        for (int id : seen) other.add(net.minecraft.nbt.IntTag.valueOf(id));
        t.put("sites", other);
        LandSize next = LandGrow.next(land);
        t.putString("next", next == null ? "" : next.name());
        t.putInt("sorterFee", net.indcomplex.shop.ShopServer.wage("sorter"));
        t.putInt("sorters", site.sorters.size());
        t.putInt("keep", site.keep.size()); t.putInt("ship", site.ship.size());
        siteworks(p, site, t);
        return t;
    }
}
