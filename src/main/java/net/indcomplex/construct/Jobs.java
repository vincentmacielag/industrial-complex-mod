/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.construct;

import net.indcomplex.compound.Compounds;
import net.indcomplex.construct.ConstructData.Site;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.security.SecurityGuard;
import net.indcomplex.world.IndustrialNpc;
import net.indcomplex.world.World;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.*;

public final class Jobs {
    private Jobs() {}
    private static final int FLAGS = 2 | 16, MAX_PER_TICK = 1200, MAX_WALL = 512;
    static final String[] SPECIALS = {"ammo_dump", "command_post", "barracks"};

    /** Result of an order: error is null when it went through. */
    public record Result(String error, long price, Site site, String ask, String note) {
        Result(String error, long price, Site site) { this(error, price, site, null, ""); }
        static Result ask(String text) { return new Result(text, 0, null, text, ""); }
        static Result no(String why) { return new Result(why, 0, null); }
    }

    static Runnable later;
    static boolean sure;
    static net.minecraft.nbt.CompoundTag request;

    public static String money(long v) { return "$" + String.format("%,d", v); }

    // ------------------------------------------------------------------ orders
    public static Result order(ServerPlayer p, String firmId, String what, int tier, int style, int rot, int cx, int cz, boolean free, boolean instant) {
        if (p.level().dimension() != net.minecraft.world.level.Level.OVERWORLD) return Result.no("Construction firms only work in the overworld.");
        Catalogue.Firm f = Catalogue.firm(firmId);
        Catalogue.Piece piece = Catalogue.piece(what);
        if (f == null || piece == null) return Result.no("No such building.");
        if (what.equals("barracks") && !net.indcomplex.core.Lanes.on("sitesec")) return Result.no("The barracks is switched off on this server.");
        if (piece.fort() ? !f.fort() : !f.facilities()) return Result.no(f.name() + " doesn't build that.");
        tier = Math.max(0, Math.min(tier, piece.tiers() - 1));
        ServerLevel lv = p.server.overworld();
        if (!(free && instant) && !owns(lv, piece, cx, cz, p.getUUID())) return Result.no(piece.fort() ? "Pick a spot on your own land." : "Pick a spot on your own deeded land.");
        style = Plans.styleNow(piece, style);
        Site room = reserve(lv, p, what, cx, cz);
        if (room != null) { cx = room.cx; cz = room.cz; rot = room.rot; }
        Plans.Plan plan = Plans.piece(lv, piece, tier, style, rot, cx, cz, room == null ? null : room.floorY);
        if (plan == null || plan.isEmpty()) return Result.no("That building has no plans yet.");
        Site s = new Site();
        s.what = what; s.style = style; s.rot = rot & 3; s.cx = cx; s.cz = cz;
        long price = Catalogue.price(f, piece, tier);
        if (room == null) return start(p, f, s, plan, tier, price, null, free, instant, piece.label());
        Result r = start(p, f, s, plan, tier, Math.max(0, price - RESERVE), room, free, instant, piece.label());
        return r.error() != null ? r : new Result(null, r.price(), r.site(), null, r.note() + " It goes on your reserved ground, " + money(RESERVE) + " is taken off.");
    }

    /** What the reserved ground of a launch site cost: it comes off the pad that goes there. */
    public static final long RESERVE = 5_000;

    /** True when u owns this site or belongs to the active company that paid for it / holds its land. */
    private static boolean mayManage(ServerLevel lv, Site s, UUID u) {
        if (s == null || u == null) return false;
        if (u.equals(s.owner)) return true;
        if (s.payer != null && !s.payer.isEmpty() && net.indcomplex.business.Business.isMember(s.payer, u)) return true;
        var c = net.indcomplex.property.PropertyData.get(lv).claimAt(s.cx, s.cz);
        return c != null && c.isMember(u);
    }

    public static Site reserve(ServerLevel lv, ServerPlayer p, String what, int x, int z) {
        if (!what.equals("launch_heron") && !what.equals("launch_anvil") || !net.indcomplex.turnkey.Turnkey.on()) return null;
        for (Site g : ConstructData.get(lv).sites.values())
            if (g.done && g.what.equals("launch_ground") && x >= g.x0b && x <= g.x1b && z >= g.z0b && z <= g.z1b && mayManage(lv, g, p.getUUID())) return g;
        return null;
    }

    /** Is this still the reserve's own paving (or what a stopped order left on it)? */
    static boolean paving(Site s, BlockPos q, BlockState now) {
        Site g = s.carry;
        if (g == null || !g.what.equals("launch_ground") || now.hasBlockEntity()) return false;
        if (q.getY() == g.floorY && (now.is(Blocks.YELLOW_CONCRETE) || now.is(Blocks.WHITE_CONCRETE) || now.is(Blocks.LIGHT_GRAY_CONCRETE) || now.is(Blocks.BLACK_CONCRETE))) return true;
        return laid(g, q, now);
    }
    /** Is this a block the crew itself laid for this site, still as recorded? */
    public static boolean laid(Site g, BlockPos q, BlockState now) {
        Map<BlockPos, Block> m = PAVED.computeIfAbsent(g, k -> { Map<BlockPos, Block> n = new HashMap<>(); for (int i = 0; i < k.pos.size(); i++) n.put(k.pos.get(i), k.state.get(i).getBlock()); return n; });
        return m.get(q) == now.getBlock();
    }
    private static final Map<Site, Map<BlockPos, Block>> PAVED = new WeakHashMap<>();

    public static int wallLength(int x1, int z1, int x2, int z2) { return Math.abs(x2 - x1) + Math.abs(z2 - z1) + 1; }
    public static long wallPrice(Catalogue.Firm f, Catalogue.Wall w, int tier, int len) { return Catalogue.wallPerCell(f, w, tier) * len + Catalogue.gatePrice(f, tier); }

    public static Result orderWall(ServerPlayer p, String firmId, String wallId, int tier, int x1, int z1, int x2, int z2, BlockPos gateAt, boolean free, boolean instant) {
        if (p.level().dimension() != net.minecraft.world.level.Level.OVERWORLD) return Result.no("Construction firms only work in the overworld.");
        Catalogue.Firm f = Catalogue.firm(firmId);
        Catalogue.Wall w = Catalogue.wall(wallId);
        if (f == null || w == null || !f.fort()) return Result.no("That firm doesn't build walls.");
        tier = Math.max(0, Math.min(tier, 2));
        int len = wallLength(x1, z1, x2, z2);
        if (len < 4) return Result.no("Too short: make the wall at least 4 blocks.");
        if (len > MAX_WALL) return Result.no("Too long: " + MAX_WALL + " blocks per order.");
        ServerLevel lv = p.server.overworld();
        if (!(free && instant)) if (!ownsColumn(lv, x1, z1, p.getUUID()) || !ownsColumn(lv, x2, z2, p.getUUID())) return Result.no("Both ends must be on your own deeded land.");
        Plans.Plan plan = Plans.wall(lv, w, tier, x1, z1, x2, z2, gateAt, wallGrounds(lv, p.getUUID()));
        if (plan.isEmpty()) return Result.no("Nothing to build there.");
        Site s = new Site();
        s.what = wallId; s.wall = true; s.x1 = x1; s.z1 = z1; s.x2 = x2; s.z2 = z2; s.gateAt = gateAt; s.cx = x1; s.cz = z1;
        return start(p, f, s, plan, tier, wallPrice(f, w, tier, len), null, free, instant, w.label() + ", " + len + " blocks");
    }

    /** Ground heights under the owner's standing walls, so that a joining run does not sit on top of them. */
    private static Map<Long, Integer> wallGrounds(ServerLevel lv, UUID owner) {
        Map<Long, Integer> known = new HashMap<>();
        for (Site o : ConstructData.get(lv).sites.values()) {
            if (!o.wall || !o.owner.equals(owner)) continue;
            Map<Long, Integer> low = new HashMap<>();
            for (int i = 0; i < o.pos.size(); i++) if (!o.state.get(i).isAir()) low.merge(o.pos.get(i).atY(0).asLong(), o.pos.get(i).getY() - 1, Math::min);
            known.putAll(low);
            known.putAll(o.grounds);
        }
        return known;
    }

    /** Price of the next tier of a finished fort piece or wall; -1 when there is none. */
    public static long upgradeCost(Site s) {
        Catalogue.Firm f = Catalogue.firm(s.firm);
        if (f == null || !s.done) return -1;
        int to = s.tier + 1;
        if (s.wall) {
            Catalogue.Wall w = Catalogue.wall(s.what);
            if (w == null || to > 2) return -1;
            return Catalogue.upgradeWallPerCell(f, w, s.tier, to) * wallLength(s.x1, s.z1, s.x2, s.z2)
                    + (Plans.NO_GATE.equals(s.gateAt) ? 0 : 1) * Math.round((Catalogue.gatePrice(f, to) - Catalogue.gatePrice(f, s.tier)) * Catalogue.upgradeFactor);
        }
        Catalogue.Piece p = Catalogue.piece(s.what);
        return p == null || !p.fort() || to >= p.tiers() ? -1 : Catalogue.upgradePrice(f, p, s.tier, to);
    }

    /** Next tier of a finished fort piece or wall, rebuilt in place. */
    public static Result upgrade(ServerPlayer p, int siteId, boolean free) {
        ServerLevel lv = p.server.overworld();
        Site old = ConstructData.get(lv).sites.get(siteId);
        if (old == null || !mayManage(lv, old, p.getUUID())) return Result.no("That isn't your building.");
        if (!old.done) return Result.no("It is still being built.");
        long price = upgradeCost(old);
        if (price < 0) return Result.no("Already at the top tier.");
        Catalogue.Firm f = Catalogue.firm(old.firm);
        int to = old.tier + 1;
        Plans.Plan plan; String label;
        if (old.wall) {
            Catalogue.Wall w = Catalogue.wall(old.what);
            plan = Plans.wall(lv, w, to, old.x1, old.z1, old.x2, old.z2, old.gateAt, old.grounds);
            label = w.label() + " upgrade";
        } else {
            Catalogue.Piece piece = Catalogue.piece(old.what);
            plan = Plans.piece(lv, piece, to, Plans.styleNow(piece, old.style), old.rot, old.cx, old.cz, old.floorY);
            label = piece.label() + " upgrade";
        }
        if (plan == null || plan.isEmpty()) return Result.no("No plans for that tier.");
        Site s = new Site();
        s.what = old.what; s.wall = old.wall; s.style = old.wall ? old.style : Plans.styleNow(Catalogue.piece(old.what), old.style); s.rot = old.rot; s.cx = old.cx; s.cz = old.cz;
        s.x1 = old.x1; s.z1 = old.z1; s.x2 = old.x2; s.z2 = old.z2; s.gateAt = old.gateAt;
        return start(p, f, s, plan, to, price, old, free, false, label);
    }

    static boolean ownsColumn(ServerLevel lv, int x, int z, UUID u) { return Compounds.ownTerritory(lv, new BlockPos(x, 64, z), u); }

    private static boolean owns(ServerLevel lv, Catalogue.Piece piece, int x, int z, UUID u) {
        if (piece == null || !piece.fort()) return ownsColumn(lv, x, z, u);
        var c = net.indcomplex.property.PropertyData.get(lv).claimAt(x, z);
        return c != null && c.isMember(u);
    }
    /** Land with buildings on it that no record of ours knows: town lots, docks, refinery plots. */
    private static boolean builtLand(ServerLevel lv, int x, int z) {
        var c = net.indcomplex.property.PropertyData.get(lv).claimAt(x, z);
        return c != null && (c.kind != net.indcomplex.property.Claim.Kind.DEED || net.indcomplex.oil.site.OilLand.isOilPlot(c));
    }
    /** Paving or earth with firm ground under it, not a roof. */
    private static boolean firm(ServerLevel lv, BlockPos q) {
        for (int k = 1; k <= 4 && q.getY() - k >= lv.getMinBuildHeight(); k++) if (lv.getBlockState(q.below(k)).canBeReplaced()) return false;
        return true;
    }
    /** A bed, desk or empty barrel the crew put into the building that is upgraded: it may go. Anything with something in it stays. */
    private static boolean fitting(ServerLevel lv, Site old, BlockPos q, BlockState now) {
        int i = old == null ? -1 : old.pos.indexOf(q);
        return i >= 0 && old.state.get(i).getBlock() == now.getBlock() && !old.marks.containsValue(q)
                && !(lv.getBlockEntity(q) instanceof net.minecraft.world.Container c && !c.isEmpty());
    }

    static Result start(ServerPlayer p, Catalogue.Firm f, Site s, Plans.Plan plan, int tier, long price, Site old, boolean free, boolean instant, String label) {
        ServerLevel lv = p.server.overworld();
        ConstructData d = ConstructData.get(lv);
        if (Halls.is(s.what) && !net.indcomplex.core.Lanes.on("buildings")) return Result.no(Halls.OFF);
        String radarNo = RadarBuild.refuse(lv, s.what, s.cx, s.cz); if (radarNo != null) return Result.no(radarNo);
        if (net.indcomplex.estate.Buildings.off(s.what)) return Result.no(Halls.OFF);
        Catalogue.Piece kind = s.wall ? null : Catalogue.piece(s.what);
        boolean fort = kind != null && kind.fort();
        for (int x = plan.x0; x <= plan.x1; x++) for (int z = plan.z0; z <= plan.z1; z++)
            if (!(free && instant) && !owns(lv, s.wall ? null : Catalogue.piece(s.what), x, z, p.getUUID())) return Result.no("The whole footprint (" + (plan.x1 - plan.x0 + 1) + " x " + (plan.z1 - plan.z0 + 1) + ") must be on your own " + (fort ? "" : "deeded ") + "land.");
        if (plan.y1 >= lv.getMaxBuildHeight() - 2 || plan.floorY <= lv.getMinBuildHeight() + 1) return Result.no("No room up or down here.");
        var flat = net.indcomplex.campus.Flat.on(lv, plan.x0, plan.z0, plan.x1, plan.z1);
        if (flat != null && request != null && old == null) {
            net.indcomplex.campus.Flat.wait(p, flat, request);
            return new Result("This land is still being made flat (" + net.indcomplex.campus.Flat.status(flat) + "). The building goes in by itself when that is done; it is paid then.", 0, null, "wait", "");
        }
        String campusNo = net.indcomplex.campus.Campus.spotTaken(lv, plan.x0, plan.z0, plan.x1, plan.z1); if (campusNo != null) return Result.no(campusNo);
        Set<BlockPos> others = new HashSet<>();
        List<Site> yards = new ArrayList<>();
        for (Site o : d.sites.values()) {
            if (o == old || o.x1b < plan.x0 || o.x0b > plan.x1 || o.z1b < plan.z0 || o.z0b > plan.z1) continue;
            if (!o.done) return Result.no("The crew is still working there.");
            if (fort && !o.wall && mayManage(lv, o, p.getUUID()) && o.floorY == plan.floorY && flat(o, plan)) { yards.add(o); continue; }
            if (!(s.wall && o.wall)) others.addAll(o.pos);
        }
        others.addAll(net.indcomplex.fort.FortOrders.standing(lv, plan.x0, plan.z0, plan.x1, plan.z1));
        Set<BlockPos> fortNext = net.indcomplex.fort.FortOrders.pending(lv, plan.x0, plan.z0, plan.x1, plan.z1);
        List<net.indcomplex.landsale.Area> box = s.wall || old != null ? List.of() : List.of(new net.indcomplex.landsale.Area(plan.x0, plan.z0, plan.x1, plan.z1));
        net.indcomplex.land.DriveMove.Move move = net.indcomplex.land.DriveMove.find(lv, p.getUUID(), box);
        var things = net.indcomplex.campus.Works.things(lv, p.getUUID(), box);
        LinkedHashMap<BlockPos, BlockState> want = new LinkedHashMap<>(plan.blocks);
        // clear the footprint
        if (!s.wall) {
            int top = Math.max(plan.y1, plan.floorY + 8);
            for (int x = plan.x0; x <= plan.x1; x++) for (int z = plan.z0; z <= plan.z1; z++)
                for (int y = plan.floorY + 1; y <= top; y++) want.putIfAbsent(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
        }
        // put a footing under it
        Map<BlockPos, Integer> lowest = new HashMap<>();
        for (var e : plan.blocks.entrySet()) if (!e.getValue().isAir()) lowest.merge(e.getKey().atY(0), e.getKey().getY(), Math::min);
        if (!s.wall) for (int x = plan.x0; x <= plan.x1; x++) for (int z = plan.z0; z <= plan.z1; z++) lowest.merge(new BlockPos(x, 0, z), plan.floorY + 1, Math::min);
        lowest.forEach((col, y) -> {
            if (y > plan.floorY + 8 && !s.wall) return;
            int deep = 5;
            for (int k = 6; k <= GroundWork.UNDER; k++) if (!lv.getBlockState(col.atY(y - k)).canBeReplaced()) { deep = k; break; }
            for (int k = y - 1; k >= y - deep; k--) {
                BlockPos q = col.atY(k);
                if (want.containsKey(q)) continue;
                if (!lv.getBlockState(q).canBeReplaced()) break;
                want.put(q, (k == plan.floorY ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState());
            }
        });
        // tearing out the old work
        if (old != null) for (int i = 0; i < old.pos.size(); i++) {
            BlockPos q = old.pos.get(i);
            if (old.state.get(i).getBlock() == lv.getBlockState(q).getBlock()) want.putIfAbsent(q, Blocks.AIR.defaultBlockState());
        }
        if (old != null && old.what.equals("launch_ground")) s.carry = old;
        Set<BlockPos> keep = new HashSet<>();
        Map<BlockPos, Block> mine = new HashMap<>();   // what the crew itself built there before
        if (old != null) for (int i = 0; i < old.pos.size(); i++) mine.put(old.pos.get(i), old.state.get(i).getBlock());
        Map<Long, Boolean> land = new HashMap<>();
        boolean onlyOpen = false, grows = fort && old != null;
        Map<String, Integer> paved = new LinkedHashMap<>(), inside = new LinkedHashMap<>();
        BlockPos insideAt = null;
        Set<BlockPos> yardFloor = new HashSet<>();
        for (Site o : yards) yardFloor.addAll(o.pos);
        if (old != null) keep.addAll(old.marks.values());
        List<Map.Entry<BlockPos, BlockState>> ops = new ArrayList<>();
        Map<String, Integer> stop = new LinkedHashMap<>();
        BlockPos stopAt = null;
        boolean guard = Halls.is(s.what) || !s.wall && old == null && !(free && instant);
        s.care = guard;
        Map<String, Integer> may = new LinkedHashMap<>();
        BlockPos mayAt = null;
        for (var e : want.entrySet()) {
            BlockPos q = e.getKey();
            BlockState now = lv.getBlockState(q), then = e.getValue();
            boolean laid = move != null && move.paving(q, now) || !things.isEmpty() && things.stream().anyMatch(t -> t.is(lv, q, now));
            if (now == then && !laid) continue;   // what is laid there goes first, so its place is filled again
            if (now.hasBlockEntity() && !Halls.wild(lv, q, now)) {
                if (fitting(lv, old, q, now)) { ops.add(e); continue; }
                if (keep.contains(q)) continue;   // the compound's own ammo dump etc. stays with its contents
                stop.merge(now.getBlock().getName().getString(), 1, Integer::sum);
                if (stopAt == null) stopAt = q;
                continue;
            }
            if (guard && !laid && others.contains(q) && !now.isAir()) return Result.no("That overlaps another of your buildings at " + q.toShortString() + ". Pick another spot.");
            boolean lot = fort && mine.get(q) != now.getBlock() && land.computeIfAbsent(BlockPos.asLong(q.getX(), 0, q.getZ()), k -> builtLand(lv, q.getX(), q.getZ()));
            boolean floor = yardFloor.contains(q) || lot && q.getY() <= plan.floorY && firm(lv, q), town = lot && !floor && !within(old, q);
            onlyOpen |= town;
            if (guard && floor && !Halls.natural(lv, q, now)) s.yes.add(q.asLong());
            if (!laid && !floor && !paving(s, q, now) && (guard || town) && !now.hasBlockEntity() && !Halls.natural(lv, q, now)) {
                if (!town && Halls.askable(lv, q, now)) {
                    s.yes.add(q.asLong());
                    may.merge(now.getBlock().getName().getString(), 1, Integer::sum);
                    if (mayAt == null) mayAt = q;
                    ops.add(e);
                    continue;
                }
                stop.merge(now.getBlock().getName().getString(), 1, Integer::sum);
                if (stopAt == null) stopAt = q;
                continue;
            }
            if (grows && !floor && !keep.contains(q) && mine.get(q) != now.getBlock() && !others.contains(q) && !Halls.natural(lv, q, now)) {
                if (within(old, q)) { inside.merge(now.getBlock().getName().getString(), 1, Integer::sum); if (insideAt == null) insideAt = q; }
                else if (q.getY() > plan.floorY) {
                    onlyOpen = true;
                    stop.merge(now.getBlock().getName().getString(), 1, Integer::sum);
                    if (stopAt == null) stopAt = q;
                    continue;
                }
                else paved.merge(now.getBlock().getName().getString(), 1, Integer::sum);
            }
            if (now.getDestroySpeed(lv, q) < 0 && !fitting(lv, old, q, now)) return Result.no("Something unbreakable is in the way at " + q.toShortString() + ".");
            if (others.contains(q) && !now.isAir()) return Result.no("That overlaps another of your buildings at " + q.toShortString() + ".");
            if (fortNext.contains(q)) return Result.no("The defense builders still have to build at " + q.toShortString() + ". Wait for them, or cancel that order first.");
            if (!GroundWork.off && q.getY() > plan.floorY && !then.isAir() && !now.isAir() && (Halls.ground(lv, q, now) || !now.getFluidState().isEmpty() && now.canBeReplaced()) && !(old != null && old.pos.contains(q))) ops.add(Map.entry(q, Blocks.AIR.defaultBlockState()));
            ops.add(e);
        }
        if (stopAt != null) return Result.no(Halls.why(stop, stopAt, guard || onlyOpen));
        if (move != null && !move.ready) {
            if (later != null) {
                move.then = later;
                return new Result("Working out how the drive goes round it. The order goes in by itself in a moment. Moving the drive is free.", 0, null, "wait", "");
            }
            move.step(Long.MAX_VALUE);
        }
        if (move != null && !move.no.isEmpty()) return Result.no(move.no);
        String ask = mayAt == null ? "" : Halls.list(may) + " may be yours. The first is at " + mayAt.toShortString() + ". Press Clear it and build and the crew takes it away.";
        if (move != null && !move.lost().isEmpty() && !(free && instant)) ask = (ask + " " + move.lost()).trim();
        if (fort && !free) {
            if (!inside.isEmpty()) ask = (ask + " You put something into this building: " + Halls.list(inside) + ". The first is at " + insideAt.toShortString() + ". The crew takes it away and you don't get it back.").trim();
            if (!paved.isEmpty()) ask = (ask + " The bigger building (" + (plan.x1 - plan.x0 + 1) + " x " + (plan.z1 - plan.z0 + 1) + ") also takes ground you paved: " + Halls.list(paved) + ".").trim();
            if (yards.stream().anyMatch(o -> o.what.equals("launch_ground"))) ask = (ask + " This ground is reserved for a launch pad. The pad can't be built there any more.").trim();
        }
        if (!ask.isEmpty() && !sure) return Result.ask(ask + " Nothing is paid yet.");
        ops.sort(Comparator.<Map.Entry<BlockPos, BlockState>>comparingInt(e -> e.getValue().isAir() ? 0 : delicate(e.getValue()) ? 2 : 1)
                .thenComparingInt(e -> e.getValue().isAir() ? -e.getKey().getY() : RadarBuild.core(e.getValue()) ? Integer.MIN_VALUE : e.getKey().getY()));
        net.indcomplex.prog3.Loans.building();
        String payer = net.indcomplex.business.Business.payerOf(p);   // a refund goes back there
        if (!free && price > 0 && !Hooks.charge.charge(p, price, f.name() + ": " + label)) return Result.no("That costs " + money(price) + ". You can't afford it.");
        String note = "";
        if (move != null) { move.apply(); note = " The drive is moved out of the way, free."; }
        long back = net.indcomplex.campus.Works.giveWay(lv, things, box);
        if (back > 0) note += " " + money(back) + " came back for the lamps, fence or yard that stood there.";
        if (!s.wall) net.indcomplex.war.ThreatHooks.covered.box(lv, new net.minecraft.world.level.levelgen.structure.BoundingBox(plan.x0, lv.getMinBuildHeight(), plan.z0, plan.x1, lv.getMaxBuildHeight(), plan.z1));
        s.id = d.nextId++; s.owner = p.getUUID(); s.firm = f.id(); s.tier = tier; s.paid = free ? 0 : price; s.payer = payer; s.floorY = plan.floorY;
        for (var e : ops) { s.pos.add(e.getKey()); s.state.add(e.getValue()); }
        Halls.remember(lv, s);
        for (BlockPos q : plan.gate) { BlockState g = plan.blocks.get(q); if (g != null && !g.isAir()) { s.gate.add(q); s.gateState.add(g); } }
        s.marks.putAll(plan.marks); s.grounds.putAll(plan.grounds);
        s.x0b = plan.x0; s.z0b = plan.z0; s.x1b = plan.x1; s.z1b = plan.z1;
        s.duration = Math.max(1200, Math.min(4800, (int) ((1200 + ops.size() / 10) / Math.max(0.1, f.speed()))));
        // the finished record lists what stands, also the blocks that were already right
        List<Map.Entry<BlockPos, BlockState>> solid = new ArrayList<>();
        for (var e : plan.blocks.entrySet()) if (!e.getValue().isAir()) solid.add(Map.entry(e.getKey(), e.getValue()));
        s.record = solid;
        if (old != null) { d.sites.remove(old.id); s.carry = old; }
        d.sites.put(s.id, s);
        if (old != null) { s.tidied = old.tidied; s.evened.putAll(old.evened); }
        if (instant) {
            if (!s.wall) GroundWork.now(lv, s, true);
            apply(lv, s, s.pos.size()); finish(lv, s);
            if (!s.wall) GroundWork.now(lv, s, false);
        } else { if (s.wall) scaffold(lv, s); crew(lv, s); }
        d.setDirty();
        return new Result(null, s.paid, s, null, note);
    }

    private static boolean within(Site o, BlockPos q) { return o != null && q.getX() >= o.x0b && q.getX() <= o.x1b && q.getZ() >= o.z0b && q.getZ() <= o.z1b; }

    /** Has this site nothing above the ground where the plan goes? */
    private static boolean flat(Site o, Plans.Plan plan) { return flat(o, plan.floorY, plan.x0, plan.z0, plan.x1, plan.z1); }
    private static boolean flat(Site o, int floorY, int x0, int z0, int x1, int z1) {
        for (int i = 0; i < o.pos.size(); i++) {
            BlockPos q = o.pos.get(i);
            if (q.getY() > floorY && q.getX() >= x0 && q.getX() <= x1 && q.getZ() >= z0 && q.getZ() <= z1) return false;
        }
        return true;
    }
    private static List<Site> yards(ServerLevel lv, Site s) {
        Catalogue.Piece k = s.wall ? null : Catalogue.piece(s.what);
        if (k == null || !k.fort()) return List.of();
        List<Site> out = new ArrayList<>();
        for (Site o : ConstructData.get(lv).sites.values())
            if (o != s && o != s.carry && o.done && !o.wall && o.owner.equals(s.owner) && o.floorY == s.floorY && o.x1b >= s.x0b && o.x0b <= s.x1b && o.z1b >= s.z0b && o.z0b <= s.z1b
                    && flat(o, s.floorY, s.x0b, s.z0b, s.x1b, s.z1b)) out.add(o);
        return out;
    }
    private static void repave(ServerLevel lv, Site s) {
        if (s.carry != null) return;
        List<Site> yards = yards(lv, s);
        if (yards.isEmpty()) return;
        Map<BlockPos, BlockState> put = new HashMap<>();
        for (int i = 0; i < Math.min(s.next, s.pos.size()); i++) put.put(s.pos.get(i), s.state.get(i));
        for (Site o : yards) for (int i = 0; i < o.pos.size(); i++) {
            BlockPos q = o.pos.get(i);
            BlockState mine = put.get(q);
            if (mine != null && lv.getBlockState(q).getBlock() == mine.getBlock()) lv.setBlock(q, o.state.get(i), FLAGS);
        }
    }
    /** The paving under the finished building belongs to that from now on. */
    private static void hand(Site o, Site s) {
        List<BlockPos> pos = new ArrayList<>(); List<BlockState> state = new ArrayList<>();
        for (int i = 0; i < o.pos.size(); i++) {
            BlockPos q = o.pos.get(i);
            if (q.getX() >= s.x0b && q.getX() <= s.x1b && q.getZ() >= s.z0b && q.getZ() <= s.z1b) continue;
            pos.add(q); state.add(o.state.get(i));
        }
        o.pos.clear(); o.state.clear(); o.pos.addAll(pos); o.state.addAll(state); o.next = pos.size();
        PAVED.remove(o);
    }

    public static void reset() { Plans.reset(); }

    private static boolean delicate(BlockState s) {
        Block b = s.getBlock();
        return b instanceof LadderBlock || b instanceof LanternBlock || b instanceof TorchBlock || b instanceof WallSignBlock
                || b instanceof CarpetBlock || b instanceof DoorBlock || b instanceof ButtonBlock || b instanceof LeverBlock;
    }

    // ------------------------------------------------------------------ building
    static void apply(ServerLevel lv, Site s, int n) {
        int end = Math.min(s.pos.size(), s.next + n);
        for (; s.next < end; s.next++) {
            BlockPos q = s.pos.get(s.next);
            if (lv.getBlockState(q).hasBlockEntity() && !Halls.goes(s, q, lv.getBlockState(q)) && !fitting(lv, s.carry, q, lv.getBlockState(q))) continue;   // somebody put a chest there meanwhile
            if ((Halls.is(s.what) || s.care) && !Halls.stillClear(lv, s, q)) continue;
            BlockState st = s.state.get(s.next);
            lv.setBlock(q, st, FLAGS);
            if (s.owner != null && lv.getBlockEntity(q) instanceof net.minecraft.world.level.block.entity.BaseContainerBlockEntity)
                net.indcomplex.orders.Sites.put(lv, q, s.owner);
            if (s.owner != null && lv == lv.getServer().overworld() && st.is(net.indcomplex.cargo.CargoBlocks.BAY.get())) {
                net.indcomplex.cargo.CargoBlocks.registerBay(lv, q, s.owner, s.payer);
            }
        }
    }

    /** Scaffolding round the footprint. */
    private static void scaffold(ServerLevel lv, Site s) {
        for (int x = s.x0b - 1; x <= s.x1b + 1; x++) for (int z = s.z0b - 1; z <= s.z1b + 1; z++) {
            boolean edgeX = x == s.x0b - 1 || x == s.x1b + 1, edgeZ = z == s.z0b - 1 || z == s.z1b + 1;
            if (!(edgeX || edgeZ) || Math.floorMod(x - s.x0b + z - s.z0b, 6) != 0 || !owns(lv, s.wall ? null : Catalogue.piece(s.what), x, z, s.owner)) continue;
            int y = Plans.ground(lv, x, z) + 1;
            BlockPos under = new BlockPos(x, y - 1, z);
            if (!lv.getBlockState(under).isFaceSturdy(lv, under, Direction.UP)) continue;
            for (int k = 0; k < 4; k++) {
                BlockPos q = new BlockPos(x, y + k, z);
                if (!lv.getBlockState(q).isAir()) break;
                lv.setBlock(q, Blocks.SCAFFOLDING.defaultBlockState().setValue(ScaffoldingBlock.DISTANCE, 0), FLAGS);
                s.scaffold.add(q);
            }
        }
    }

    /** A small crew. */
    private static void crew(ServerLevel lv, Site s) {
        int crew = 2 + Math.min(2, s.pos.size() / 3000);
        for (int i = 0; i < crew; i++) {
            IndustrialNpc n = World.NPC.get().create(lv);
            if (n == null) continue;
            BlockPos at = beside(lv, s, i * 7);
            n.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, lv.random.nextFloat() * 360, 0);
            n.setup("", "builder", "steelworker", null, at);
            n.getPersistentData().putInt("icBuilder", s.id);
            lv.addFreshEntity(n);
            s.crew.add(n.getUUID());
        }
    }

    /** A spot just outside the footprint. */
    private static BlockPos beside(ServerLevel lv, Site s, int k) {
        int w = s.x1b - s.x0b + 5, h = s.z1b - s.z0b + 5, i = Math.floorMod(k * 5 + lv.random.nextInt(7), 2 * (w + h));
        int x = s.x0b - 2, z = s.z0b - 2;
        if (i < w) x += i; else if (i < w + h) { x += w - 1; z += i - w; } else if (i < 2 * w + h) { x += i - w - h; z += h - 1; } else z += i - 2 * w - h;
        return new BlockPos(x, Plans.ground(lv, x, z) + 1, z);
    }

    static void cleanup(ServerLevel lv, Site s) {
        for (int i = s.scaffold.size() - 1; i >= 0; i--) if (lv.getBlockState(s.scaffold.get(i)).is(Blocks.SCAFFOLDING)) lv.setBlock(s.scaffold.get(i), Blocks.AIR.defaultBlockState(), FLAGS);
        s.scaffold.clear();
        for (UUID u : s.crew) { Entity e = lv.getEntity(u); if (e != null) e.discard(); }
        s.crew.clear();
    }

    private static boolean connects(BlockState s) {
        Block b = s.getBlock();
        return b instanceof IronBarsBlock || b instanceof FenceBlock || b instanceof WallBlock;
    }

    static void finish(ServerLevel lv, Site s) {
        cleanup(lv, s);
        for (Site o : yards(lv, s)) hand(o, s);
        var record = s.record;
        s.record = null; s.carry = null;
        List<BlockPos> pos = new ArrayList<>(); List<BlockState> st = new ArrayList<>();
        if (record != null) for (var e : record) { pos.add(e.getKey()); st.add(e.getValue()); }
        else for (int i = 0; i < s.pos.size(); i++) if (!s.state.get(i).isAir()) { pos.add(s.pos.get(i)); st.add(s.state.get(i)); }
        s.pos.clear(); s.state.clear(); s.pos.addAll(pos); s.state.addAll(st); s.next = s.pos.size(); s.done = true;
        if (!s.wall && !GroundWork.off) s.cleaning = 1;
        for (BlockPos q : s.pos) {
            BlockState b = lv.getBlockState(q);
            if (!connects(b)) continue;
            BlockState joined = Block.updateFromNeighbourShapes(b, lv, q);
            if (!joined.isAir() && joined != b) lv.setBlock(q, joined, FLAGS);
        }
        specials(lv, s);
        RadarBuild.furnish(lv, s);   // 043 radarstation
        Catalogue.Piece p = Catalogue.piece(s.what); Catalogue.Wall w = Catalogue.wall(s.what);
        String name = s.wall && w != null ? w.label() : p != null ? p.label() : s.what;
        ServerPlayer o = lv.getServer().getPlayerList().getPlayer(s.owner);
        if (o != null) o.sendSystemMessage(Component.literal("[Construction] " + name + " is done at " + s.cx + ", " + s.cz + ".").withStyle(ChatFormatting.GREEN));
        net.indcomplex.IndComplex.LOG.info("[construct] done #{} {} tier {} blocks {} at {} {} {}", s.id, s.what, s.tier + 1, s.pos.size(), s.cx, s.floorY, s.cz);
    }

    /** The ammo dump / command post / barracks blocks on the template marks. An offline owner claims them later by right-clicking. */
    public static void siteSpecials(ServerLevel lv, Site s) { specials(lv, s); }   // 042 milsite: the site builders finish a piece the same way
    private static void specials(ServerLevel lv, Site s) {
        ServerPlayer o = lv.getServer().getPlayerList().getPlayer(s.owner);
        for (String kind : SPECIALS) {
            BlockPos q = s.marks.get(kind);
            if (q == null) continue;
            Block b = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("indcomplex", kind)).orElse(null);
            if (b == null) continue;
            BlockState here = lv.getBlockState(q);
            if (here.is(b) || !here.canBeReplaced()) continue;
            BlockState st = b.defaultBlockState();
            lv.setBlock(q, st, 3);
            if (o != null) b.setPlacedBy(lv, q, st, o, new ItemStack(b));
            else if (kind.equals("barracks")) net.indcomplex.garrison.GarrisonData.get(lv).addBarracks(s.owner, q);
        }
    }

    /** List price of the sold pieces among the first "done" blocks of a job: they stay with the player, so a cancel does not pay for them again. */
    public static long keptList(List<net.minecraft.world.level.block.state.BlockState> state, int done) {
        long kept = 0;
        for (int i = 0; i < Math.min(done, state.size()); i++) if (state.get(i).getBlock() instanceof SoldPiece)
            kept += net.indcomplex.economy.Prices.base(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.get(i).getBlock()).toString());
        return kept;
    }

    /** Stops a running job: what is built stays where it is (it is paid for), and money comes back for what is not built yet. */
    public static Result cancel(ServerPlayer p, int siteId) {
        ServerLevel lv = p.server.overworld();
        ConstructData d = ConstructData.get(lv);
        Site s = d.sites.get(siteId);
        if (s == null || !mayManage(lv, s, p.getUUID())) return Result.no("That isn't your job.");
        if (s.done) return Result.no("It is already finished.");
        cleanup(lv, s);
        repave(lv, s);
        d.sites.remove(s.id);
        Site old = s.carry;
        if (old != null) d.sites.put(old.id, old);
        if (old != null && old.what.equals("launch_ground")) {
            Map<BlockPos, BlockState> m = new LinkedHashMap<>();
            for (int i = 0; i < old.pos.size(); i++) m.put(old.pos.get(i), old.state.get(i));
            for (int i = 0; i < s.next; i++) if (s.state.get(i).isAir()) m.remove(s.pos.get(i)); else m.put(s.pos.get(i), s.state.get(i));
            old.pos.clear(); old.state.clear(); PAVED.remove(old);
            m.forEach((q, b) -> { old.pos.add(q); old.state.add(b); });
        }
        long back = RadarBuild.is(s.what) ? RadarBuild.stopped(lv, s)   // 043 radarstation: nothing of it stays
                : Catalogue.refund(s.paid, s.next, s.pos.size(), keptList(s.state, s.next));   // from progress, not from what still stands
        if (back > 0 && s.payer != null) new net.indcomplex.campus.Account(s.owner, s.payer).refund(p.server, back, "Construction cancelled");
        else if (back > 0) Hooks.deposit.deposit(p, back, "Construction cancelled");
        // 042 milbase: below (weapons bought with it; a stopped upgrade keeps the old building and its weapons)
        if (old == null) net.indcomplex.milbase.Mounts.cancelled(p.server, net.indcomplex.milbase.Mounts.key(s));
        d.setDirty();
        return new Result(null, back, s);
    }

    public static Result clean(ServerPlayer p, int siteId) {
        ServerLevel lv = p.server.overworld();
        ConstructData d = ConstructData.get(lv);
        Site s = d.sites.get(siteId);
        if (s == null || !mayManage(lv, s, p.getUUID())) return Result.no("That isn't your building.");
        String no = GroundWork.cannot(lv, s);
        if (!no.isEmpty()) return Result.no(no);
        s.cleaning = 2;
        if (loaded(lv, s)) crew(lv, s);
        d.setDirty();
        return new Result(null, 0, s);
    }

    // ------------------------------------------------------------------ tick
    public static void tick(MinecraftServer server) {
        ServerLevel lv = server.overworld();
        if (lv == null) return;
        ConstructData d = ConstructData.get(lv);
        if (d.sites.isEmpty()) return;
        long t = lv.getGameTime();
        for (Site s : d.sites.values()) {
            if (s.done) {
                if (s.cleaning != 0 && loaded(lv, s)) GroundWork.tick(lv, d, s);
                if (!s.gate.isEmpty() && (t + s.id) % 10 == 0 && loaded(lv, s)) gate(lv, d, s);
                continue;
            }
            if (!loaded(lv, s)) continue;
            if (!s.wall && s.next == 0) { if (!GroundWork.prepared(lv, s)) continue; if (s.scaffold.isEmpty()) scaffold(lv, s); }
            int left = s.pos.size() - s.next;
            apply(lv, s, Math.min(MAX_PER_TICK, (int) Math.ceil(left / (double) Math.max(1, s.duration - s.elapsed))));
            s.elapsed++;
            if (s.elapsed % 100 == 0) for (int i = 0; i < s.crew.size(); i++)
                if (lv.getEntity(s.crew.get(i)) instanceof IndustrialNpc n) n.setup("", "builder", "steelworker", n.npcName(), beside(lv, s, i * 7 + s.elapsed / 100));
            if (s.elapsed >= s.duration && s.next >= s.pos.size() && RadarBuild.ready(lv, s)) finish(lv, s);   // 043: ready
            d.setDirty();
        }
        RadarBuild.giveUp(lv);   // 043 radarstation
    }

    private static boolean loaded(ServerLevel lv, Site s) {
        return ChunkGate.has(lv, new BlockPos(s.x0b, 64, s.z0b)) && ChunkGate.has(lv, new BlockPos(s.x1b, 64, s.z1b))
                && ChunkGate.has(lv, new BlockPos(s.x0b, 64, s.z1b)) && ChunkGate.has(lv, new BlockPos(s.x1b, 64, s.z0b));
    }

    /** Opens while the owner, a partner or one of their guards is near, shuts again behind them. */
    private static void gate(ServerLevel lv, ConstructData d, Site s) {
        int ax = Integer.MAX_VALUE, ay = ax, az = ax, bx = Integer.MIN_VALUE, by = bx, bz = bx;
        for (BlockPos q : s.gate) {
            ax = Math.min(ax, q.getX()); ay = Math.min(ay, q.getY()); az = Math.min(az, q.getZ());
            bx = Math.max(bx, q.getX()); by = Math.max(by, q.getY()); bz = Math.max(bz, q.getZ());
        }
        AABB near = new AABB(ax, ay - 1, az, bx + 1, by + 2, bz + 1).inflate(4, 1, 4);
        var claim = net.indcomplex.property.PropertyData.get(lv).claimAt((ax + bx) / 2, (az + bz) / 2);
        AABB gateBox = new AABB(ax, ay, az, bx + 1, by + 1, bz + 1);
        boolean open = s.what.equals("fort_gate") ? net.indcomplex.fort.FortGate.mayOpen(lv, s.owner, gateBox, claim)
                : !net.indcomplex.fort.FortGate.raiderNear(lv, gateBox) && !lv.getEntitiesOfClass(LivingEntity.class, near, e -> e.isAlive() && friend(e, s.owner, claim)).isEmpty();
        if (open) {
            if (!s.gateOpen.isEmpty()) return;
            for (int i = 0; i < s.gate.size(); i++) {
                BlockPos q = s.gate.get(i);
                if (lv.getBlockState(q).getBlock() != s.gateState.get(i).getBlock()) continue;   // broken or changed
                lv.setBlock(q, Blocks.AIR.defaultBlockState(), FLAGS);
                s.gateOpen.add(q);
            }
            if (!s.gateOpen.isEmpty()) { lv.playSound(null, s.gate.get(0), net.minecraft.sounds.SoundEvents.IRON_DOOR_OPEN, net.minecraft.sounds.SoundSource.BLOCKS, 1f, 0.7f); d.setDirty(); }
        } else if (!s.gateOpen.isEmpty()) {
            if (!lv.getEntitiesOfClass(LivingEntity.class, new AABB(ax, ay, az, bx + 1, by + 1, bz + 1)).isEmpty()) return;
            for (int i = 0; i < s.gate.size(); i++) {
                BlockPos q = s.gate.get(i);
                if (s.gateOpen.contains(q) && lv.getBlockState(q).isAir()) lv.setBlock(q, s.gateState.get(i), FLAGS);
            }
            s.gateOpen.clear();
            lv.playSound(null, s.gate.get(0), net.minecraft.sounds.SoundEvents.IRON_DOOR_CLOSE, net.minecraft.sounds.SoundSource.BLOCKS, 1f, 0.7f);
            d.setDirty();
        }
    }

    private static boolean friend(LivingEntity e, UUID owner, net.indcomplex.property.Claim claim) {
        if (e instanceof net.indcomplex.garrison.HiredGuard h && (h.order == net.indcomplex.garrison.HiredGuard.O_GUARD || h.order == net.indcomplex.garrison.HiredGuard.O_CREW)) return false;
        UUID id = null;
        if (e instanceof Player p) { if (p.isSpectator()) return false; id = p.getUUID(); }
        else if (e instanceof net.indcomplex.garrison.Staff st) id = st.ownerId();
        else if (e instanceof SecurityGuard g) id = g.getOwnerId();
        else if (e instanceof IndustrialNpc n) id = n.owner();
        else if (e instanceof net.minecraft.world.entity.OwnableEntity o) id = o.getOwnerUUID();
        return id != null && (id.equals(owner) || (claim != null && claim.isMember(id)));
    }

    /** Crew left over from a job that is gone (cancelled or finished while their chunk was away). */
    public static boolean staleCrew(ServerLevel lv, Entity e) {
        if (!(e instanceof IndustrialNpc) || !e.getPersistentData().contains("icBuilder")) return false;
        Site s = ConstructData.get(lv).sites.get(e.getPersistentData().getInt("icBuilder"));
        return s == null || s.done && s.cleaning != 2;
    }
}
