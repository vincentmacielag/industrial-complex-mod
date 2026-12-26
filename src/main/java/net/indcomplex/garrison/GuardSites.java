/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.garrison;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Lanes;
import net.indcomplex.property.Claim;
import net.indcomplex.property.ParkLayout;
import net.indcomplex.property.PropertyData;
import net.indcomplex.property.PropertyExt;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.*;

/**
 * sitesec: a "site" is a place the player owns or shares (deed, shop lot, town land, mine plot; touching deeds of one
 * owner and company are one). Guards are hired for a site, counted on it, and replaced on it. Saved data only, except
 * {@link #spot}, which reads columns that are loaded.
 */
public final class GuardSites {
    private GuardSites() {}

    /** Hired staff of one player over all sites. */
    public static final int PLAYER_MAX = 48;
    public static final int BARRACKS_BONUS = 4;

    public static boolean on() { return Lanes.on("sitesec"); }

    public record Site(String key, String name, List<Claim> land) {
        public boolean contains(int x, int z) { for (Claim c : land) if (c.contains(x, z)) return true; return false; }
        public boolean contains(BlockPos p) { return p != null && contains(p.getX(), p.getZ()); }
        public long area() { long a = 0; for (Claim c : land) a += (long) (c.x1 - c.x0 + 1) * (c.z1 - c.z0 + 1); return a; }
    }

    private static List<Claim> claims(MinecraftServer s) {
        PropertyData d = PropertyData.get(s.overworld());
        List<Claim> out = new ArrayList<>(d.deeds);
        out.addAll(d.lots.values());
        out.addAll(d.exts);
        return out;
    }

    /** Every site this player owns or shares. */
    public static List<Site> of(MinecraftServer s, UUID player) {
        List<Claim> mine = claims(s);
        mine.removeIf(c -> c.owner == null || !c.isMember(player));
        mine.sort(Comparator.<Claim>comparingInt(c -> c.kind.ordinal()).thenComparingInt(c -> c.id));
        List<Site> out = new ArrayList<>();
        Set<String> names = new HashSet<>();
        while (!mine.isEmpty()) {
            List<Claim> land = new ArrayList<>();
            land.add(mine.remove(0));
            for (int n = 0; n < land.size(); n++) {
                Claim a = land.get(n);
                if (a.kind != Claim.Kind.DEED) continue;
                for (Iterator<Claim> it = mine.iterator(); it.hasNext(); ) {
                    Claim b = it.next();
                    if (b.kind != Claim.Kind.DEED || !a.owner.equals(b.owner) || !a.biz.equals(b.biz)) continue;
                    if (a.x0 > b.x1 + 1 || b.x0 > a.x1 + 1 || a.z0 > b.z1 + 1 || b.z0 > a.z1 + 1) continue;
                    land.add(b);
                    it.remove();
                }
            }
            Claim c = land.get(0);
            String name = name(s, land);
            if (!names.add(name)) { name += " (" + c.x0 + ", " + c.z0 + ")"; names.add(name); }
            out.add(new Site(c.kind.name() + ":" + c.id + ":" + c.key, name, land));
        }
        return out;
    }

    private static String name(MinecraftServer s, List<Claim> land) {
        Claim c = land.get(0);
        if (c.kind == Claim.Kind.LOT) return ParkLayout.lot(c.id).name();
        if (c.kind == Claim.Kind.EXT) {
            var nation = net.indcomplex.factions.Nation.get(c.region);
            return PropertyExt.title(c) + (nation == null ? "" : ", " + net.indcomplex.factions.Nation.shortName(c.region));
        }
        for (Claim q : land) {
            var named = net.indcomplex.estate.EstateData.get(s).holding(q.id);
            if (named != null && !named.name.isEmpty()) return named.name;
        }
        for (var p : net.indcomplex.oil.site.OilPlots.all()) {
            var b = p.box();
            if (c.x0 == b.x0() && c.z0 == b.z0() && c.x1 == b.x1() && c.z1 == b.z1()) return "Oil field " + p.id().replace('_', ' ');
        }
        return "Land claim " + (c.x0 >> 4) + ", " + (c.z0 >> 4);
    }

    /** The player's site covering this spot, or null. */
    public static Site at(MinecraftServer s, UUID player, BlockPos p) {
        if (p == null) return null;
        for (Site x : of(s, player)) if (x.contains(p)) return x;
        return null;
    }

    /** True when the spot is on any land the player owns or shares (deed, lot or town land). */
    public static boolean owns(ServerLevel lv, BlockPos p, UUID player) {
        if (lv.dimension() != net.minecraft.world.level.Level.OVERWORLD) return false;
        Claim c = PropertyData.get(lv.getServer().overworld()).claimAt(p.getX(), p.getZ());
        return c != null && c.owner != null && c.isMember(player);
    }

    /** How far a posted guard may stray: half the narrow side of the land, 3 to 10 blocks. */
    public static int roam(ServerLevel lv, BlockPos post) {
        Claim c = PropertyData.get(lv.getServer().overworld()).claimAt(post.getX(), post.getZ());
        if (c == null || c.owner == null) return 10;
        return Math.max(3, Math.min(10, Math.min(c.x1 - c.x0 + 1, c.z1 - c.z0 + 1) / 2));
    }

    /** Where every guard and runner of anybody is posted on this site, waiting ones included. */
    static List<BlockPos> posts(MinecraftServer s, Site site) {
        GarrisonData d = GarrisonData.get(s.overworld());
        List<BlockPos> out = new ArrayList<>();
        for (CompoundTag t : d.roster.values()) if (t.contains("s") && site.contains(BlockPos.of(t.getLong("s"))) && shares(site, t.getUUID("o"))) out.add(BlockPos.of(t.getLong("s")));
        for (GarrisonData.Ticket t : d.tickets) {
            BlockPos q = t.anchor();
            if (site.contains(q) && shares(site, t.owner)) out.add(q);
        }
        return out;
    }
    /** People of somebody who sold or left this land do not fill the new owner's limit. */
    public static boolean shares(Site site, UUID who) { for (Claim c : site.land()) if (c.isMember(who)) return true; return false; }
    public static int count(MinecraftServer s, Site site) { return posts(s, site).size(); }

    public static boolean barracks(MinecraftServer s, Site site) { return barracksPos(s.overworld(), site) != null; }
    /** A Barracks on the site (anybody's). A loaded one that is no longer there is forgotten; an unloaded one is trusted. */
    public static BlockPos barracksPos(ServerLevel ow, Site site) {
        GarrisonData d = GarrisonData.get(ow);
        for (Set<Long> set : new ArrayList<>(d.barracks.values())) for (long l : new ArrayList<>(set)) {
            BlockPos p = BlockPos.of(l);
            if (!site.contains(p)) continue;
            if (ow.isLoaded(p) && !(ow.getBlockState(p).getBlock() instanceof BarracksBlock)) { d.removeBarracks(p); continue; }
            return p;
        }
        return null;
    }

    public static int cap(MinecraftServer s, Site site) {
        int base = (int) Math.min(GarrisonConfig.MAX_CAP.get(), GarrisonConfig.MIN_CAP.get() + site.area() / GarrisonConfig.BLOCKS_PER_GUARD.get());
        return Math.min(GarrisonConfig.MAX_CAP.get(), base + (barracks(s, site) ? BARRACKS_BONUS : 0));
    }

    /** Why nobody more can be hired here, or null. */
    public static String refuse(MinecraftServer s, Site site, UUID who) {
        int have = count(s, site), cap = cap(s, site), mine = GarrisonData.get(s.overworld()).staffCount(who);
        if (have >= cap) return site.name() + " is full: " + have + " of " + cap + " guards."
                + (cap >= GarrisonConfig.MAX_CAP.get() ? " That is the most one site takes." : " More land" + (barracks(s, site) ? "" : " or a Barracks there") + " raises it.");
        if (mine >= PLAYER_MAX) return "You already have " + mine + " hired staff, the most one player can have (" + PLAYER_MAX + "). Dismiss somebody first.";
        return null;
    }

    /** Hires one guard or runner for a site, loaded or not. Returns the line to tell the player. */
    static String hire(ServerPlayer p, Site site, boolean runner, int tier) { return hire(p, site, runner ? "runner" : "guard", tier); }
    /** milbase: what a kind of staff is called; tier counts for guards. */
    public static String title(String kind, int tier) {
        net.indcomplex.milbase.CrewRole role = net.indcomplex.milbase.CrewRole.of(kind);
        return role != null ? role.label.toLowerCase(java.util.Locale.ROOT) : kind.equals("runner") ? "ammo runner" : Tier.of(tier).title + " guard";
    }
    /** kind = "guard", "runner" or a control center role. */
    public static String hire(ServerPlayer p, Site site, String kind, int tier) {
        net.indcomplex.milbase.CrewRole role = net.indcomplex.milbase.CrewRole.of(kind);
        boolean runner = kind.equals("runner"), guard = kind.equals("guard");
        String no = refuse(p.server, site, p.getUUID());
        if (no != null) return no;
        Tier t = Tier.of(tier);
        int price = role != null ? role.hire : runner ? Tier.RUNNER_HIRE : t.hire, wage = role != null ? role.wage : runner ? Tier.RUNNER_WAGE : t.wage;
        String what = title(kind, tier);
        if (!Hooks.charge.charge(p, price, "Hire " + what + " for " + site.name())) return "Not enough money: hiring this " + what + " costs $" + String.format("%,d", price) + ".";
        ServerLevel ow = p.server.overworld();
        GarrisonData d = GarrisonData.get(ow);
        GarrisonData.Ticket k = new GarrisonData.Ticket();
        k.owner = p.getUUID();
        k.kind = kind;
        k.name = HiredGuard.Names.pick(ow, p.getUUID(), entrance(site));
        k.readyAt = ow.getGameTime();
        k.paid = price;
        k.profile.putString("payer", net.indcomplex.business.Business.payerOf(p));   // a refund goes back where the money came from
        k.profile.putString("name", k.name);
        if (guard) { k.profile.putInt("tier", t.ordinal()); k.profile.putInt("weapon", t.startWeapon()); }
        k.profile.putLong("site", entrance(site).asLong());
        d.tickets.add(k);
        d.setDirty();
        Respawns.deliver(p.server);
        return (d.tickets.contains(k) ? k.name + " (" + what + ") is hired and paid, and reports at " + site.name() + " when it is loaded."
                : k.name + " (" + what + ") reported at " + site.name() + ".") + " Wages $" + wage + " a day.";
    }

    public static GarrisonData.Ticket guard(ServerPlayer p, BlockPos at, int tier) {
        ServerLevel ow = p.server.overworld();
        Tier t = Tier.of(tier);
        GarrisonData.Ticket k = new GarrisonData.Ticket();
        k.owner = p.getUUID();
        k.kind = "guard";
        k.name = HiredGuard.Names.pick(ow, p.getUUID(), at);
        k.readyAt = ow.getGameTime();
        k.paid = t.hire;
        k.profile.putString("payer", net.indcomplex.business.Business.payerOf(p));
        k.profile.putString("name", k.name);
        k.profile.putInt("tier", t.ordinal());
        k.profile.putInt("weapon", t.startWeapon());
        return k;
    }

    // ------------------------------------------------------------------ where they stand
    /** The way in, from saved records only: the sale board or first wall sign, else the middle of the south edge. */
    public static BlockPos entrance(Site site) {
        for (Claim c : site.land()) {
            long sign = c.signPos != 0 ? c.signPos : c.signs.isEmpty() ? 0 : c.signs.get(0);
            if (sign == 0) continue;
            BlockPos q = BlockPos.of(sign);
            return new BlockPos(Math.max(c.x0, Math.min(c.x1, q.getX())), q.getY(), Math.max(c.z0, Math.min(c.z1, q.getZ())));
        }
        Claim c = site.land().get(0);
        return new BlockPos((c.x0 + c.x1) / 2, c.y0, c.z1 - Math.min(2, (c.z1 - c.z0) / 2));
    }

    private static boolean loaded(ServerLevel lv, int x, int z) { return lv.hasChunk(x >> 4, z >> 4); }

    /** The first free air block of an outdoor column a person can stand in, else null. */
    private static BlockPos stand(ServerLevel lv, int x, int z) {
        BlockPos q = new BlockPos(x, lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        BlockState under = lv.getBlockState(q.below());
        if (!under.getFluidState().isEmpty() || under.is(Blocks.MAGMA_BLOCK) || under.is(Blocks.CACTUS) || under.is(Blocks.CAMPFIRE)) return null;
        if (!under.isCollisionShapeFullBlock(lv, q.below()) && !under.is(Blocks.DIRT_PATH) && !under.is(Blocks.FARMLAND)) return null;
        for (BlockPos a : new BlockPos[]{q, q.above()})
            if (!lv.getBlockState(a).getCollisionShape(lv, a).isEmpty() || !lv.getBlockState(a).getFluidState().isEmpty()) return null;
        return q;
    }

    /** A safe outdoor spot on the site near the way in, apart from the others; null while nothing fits or is loaded. */
    public static BlockPos spot(ServerLevel lv, Site site) {
        BlockPos in = entrance(site);
        List<BlockPos> open = new ArrayList<>();
        for (Claim c : site.land()) {
            int step = Math.max(1, (int) Math.sqrt((long) (c.x1 - c.x0 + 1) * (c.z1 - c.z0 + 1) / 1500.0) + 1);
            for (int x = c.x0 + Math.min(1, c.x1 - c.x0); x <= c.x1 - 1; x += step)
                for (int z = c.z0 + Math.min(1, c.z1 - c.z0); z <= c.z1 - 1; z += step) {
                    if (!loaded(lv, x, z)) continue;
                    BlockPos q = stand(lv, x, z);
                    if (q != null) open.add(q);
                }
        }
        // the ground level is the street's: just outside the land where that is loaded, else the usual low one inside (roofs are higher)
        List<Integer> around = new ArrayList<>();
        for (Claim c : site.land())
            for (int x = c.x0 - 2; x <= c.x1 + 2; x += 3) for (int z = c.z0 - 2; z <= c.z1 + 2; z += 3)
                if (!site.contains(x, z) && (x < c.x0 || x > c.x1 || z < c.z0 || z > c.z1) && loaded(lv, x, z))
                    around.add(lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z));
        if (around.isEmpty()) for (BlockPos q : open) around.add(q.getY());
        if (around.isEmpty()) return null;
        Collections.sort(around);
        int ground = around.get(around.size() / 4);
        List<BlockPos> level = new ArrayList<>(open);
        level.removeIf(q -> Math.abs(q.getY() - ground) > 3);
        // a lot built over from edge to edge has no yard: then just inside the way in
        if (level.isEmpty()) for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) for (int dy = -1; dy <= 2; dy++) {
            BlockPos q = new BlockPos(in.getX() + dx, ground + dy, in.getZ() + dz);
            if (!site.contains(q) || !loaded(lv, q.getX(), q.getZ())) continue;
            if (lv.getBlockState(q.below()).isCollisionShapeFullBlock(lv, q.below()) && lv.getBlockState(q).getCollisionShape(lv, q).isEmpty()
                    && lv.getBlockState(q.above()).getCollisionShape(lv, q.above()).isEmpty() && lv.getBlockState(q).getFluidState().isEmpty()) level.add(q);
        }
        level.sort(Comparator.comparingDouble(q -> {
            double dx = q.getX() - in.getX(), dz = q.getZ() - in.getZ();
            return dx * dx + dz * dz;
        }));
        List<BlockPos> taken = posts(lv.getServer(), site);
        for (int gap : new int[]{5, 3, 2, 1, 0})
            for (BlockPos q : level) {
                boolean free = true;
                for (BlockPos o : taken) if (Math.max(Math.abs(o.getX() - q.getX()), Math.abs(o.getZ() - q.getZ())) < gap) { free = false; break; }
                if (free) return q;
            }
        return null;
    }
}
