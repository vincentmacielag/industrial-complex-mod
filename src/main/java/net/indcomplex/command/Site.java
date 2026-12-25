/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.command;

import net.indcomplex.business.Business;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * What one console looks after: the owned land it stands on and the same owner's other land within 192 blocks. A company's land only
 * with that company's land, private land only with private land. Off owned land a console looks after nothing. A lot partner sees only
 * the lot shared with them. Only loaded chunks are ever read; nothing is loaded for a screen.
 */
public final class Site {
    public static final int REACH = 192;

    public final ServerLevel level;
    public final BlockPos console;
    public final UUID owner;            // claim owner, else whoever placed the console; may be null on a console set by a command
    public final Claim claim;           // the claim under the console, or null
    public final boolean narrowed;      // only the console's own claim: what a partner of that lot gets
    public final List<int[]> boxes = new ArrayList<>();   // {x0, z0, x1, z1}

    private Site(ServerLevel level, BlockPos console, UUID owner, Claim claim, boolean narrowed) {
        this.level = level; this.console = console; this.owner = owner; this.claim = claim; this.narrowed = narrowed;
    }

    public static Claim claimAt(ServerLevel lv, int x, int z) {
        if (lv != lv.getServer().overworld()) return null;
        Claim c = PropertyData.get(lv.getServer().overworld()).claimAt(x, z);
        return c == null || c.owner == null ? null : c;
    }

    /** Who holds a claim: the company, or the one person. "" for land nobody owns. */
    public static String holding(Claim c) { return c == null ? "" : c.company() ? "c:" + c.biz : "p:" + c.owner; }
    public String holding() { return holding(claim); }

    public static Site of(ServerLevel lv, BlockPos console, UUID placer) {
        Claim c = claimAt(lv, console.getX(), console.getZ());
        Site s = new Site(lv, console, c != null ? c.owner : placer, c, false);
        if (c == null) return s;
        s.boxes.add(new int[]{c.x0, c.z0, c.x1, c.z1});
        PropertyData d = PropertyData.get(lv.getServer().overworld());
        List<Claim> all = new ArrayList<>(d.lots.values());
        all.addAll(d.deeds);
        all.addAll(d.exts);
        String held = holding(c);
        for (Claim o : all) {
            if (o == c || o.owner == null || !held.equals(holding(o))) continue;
            long dx = Math.max(0, Math.max(o.x0 - console.getX(), console.getX() - o.x1)), dz = Math.max(0, Math.max(o.z0 - console.getZ(), console.getZ() - o.z1));
            if (dx * dx + dz * dz <= (long) REACH * REACH) s.boxes.add(new int[]{o.x0, o.z0, o.x1, o.z1});
        }
        return s;
    }

    /** What this person gets to see and work: everything for the owner (and company members), a partner only the shared lot. */
    public Site forViewer(UUID who, boolean admin) {
        if (claim == null || admin || isOwner(who)) return this;
        Site s = new Site(level, console, owner, claim, true);
        s.boxes.add(new int[]{claim.x0, claim.z0, claim.x1, claim.z1});
        return s;
    }

    public boolean contains(BlockPos p) {
        if (claim == null) return false;
        for (int[] b : boxes) if (p.getX() >= b[0] && p.getX() <= b[2] && p.getZ() >= b[1] && p.getZ() <= b[3])
            return holding().equals(holding(claimAt(level, p.getX(), p.getZ())));
        return false;
    }

    /** May use the console: the owner, or a partner of the lot it stands on. */
    public boolean member(UUID who) { return who != null && (isOwner(who) || claim != null && claim.partners.containsKey(who)); }
    /** Has the buyer's rights: the owner of private land, every member on company land. */
    public boolean isOwner(UUID who) {
        if (who == null) return false;
        if (claim != null && claim.company()) return Business.isMember(claim.biz, who);
        return who.equals(owner);
    }

    public String name() {
        if (claim == null) return "Open ground at " + console.getX() + ", " + console.getZ();
        String who = claim.ownerLabel();
        return (who.isEmpty() ? "Your property" : who) + " at " + console.getX() + ", " + console.getZ();
    }

    /** Block entities of one kind on the site, nearest first, from loaded chunks only. */
    public <T extends BlockEntity> List<T> blockEntities(Class<T> type) {
        List<T> out = new ArrayList<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (int[] b : boxes) {
            if (b[2] - b[0] > 512 || b[3] - b[1] > 512) continue;
            for (int cx = b[0] >> 4; cx <= b[2] >> 4; cx++)
                for (int cz = b[1] >> 4; cz <= b[3] >> 4; cz++) {
                    if (!seen.add(net.minecraft.world.level.ChunkPos.asLong(cx, cz)) || !ChunkGate.has(level, new BlockPos(cx << 4, console.getY(), cz << 4))) continue;
                    for (BlockEntity be : level.getChunk(cx, cz).getBlockEntities().values())
                        if (type.isInstance(be) && !be.isRemoved() && contains(be.getBlockPos())) out.add(type.cast(be));
                }
        }
        out.sort(Comparator.comparingDouble((T be) -> be.getBlockPos().distSqr(console)));
        return out;
    }
}
