/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.underworld;

import net.indcomplex.crime.Insurgent;
import net.indcomplex.people.People;
import net.indcomplex.rail.RailBandit;
import net.indcomplex.security.SecurityGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.Random;

public final class Gang {
    private Gang() {}
    public static final String KEY = "indc_gang";
    private static final String[] NAMES = {"Vic", "Tony", "Marco", "Sal", "Nico", "Dante", "Rocco", "Lou", "Gino", "Fritz", "Mara", "Ines", "Kade", "Rook"};

    /** Group id of this entity, "" when it belongs to none. A hideout guard from an older world joins its group here. */
    public static String of(Entity e) {
        if (e == null) return "";
        if (e instanceof Insurgent i) return i.faction();
        if (e instanceof RailBandit) return "bandits";
        String g = e.getPersistentData().getString(KEY);
        return g.isEmpty() && e instanceof SecurityGuard sg ? adopt(sg) : g;
    }
    /** Is this vehicle faction a crime group (insurgents and the syndicate too)? Taking its vehicles is no crime. */
    public static boolean crew(String faction) { return Fac.get(faction) != null || faction.equals(Insurgent.SYNDICATE); }
    public static boolean is(Entity e) { return !of(e).isEmpty(); }

    public static String name(String id) { Fac f = Fac.get(id); return f != null ? f.name() : id; }

    /** Store the group only (vehicles). */
    public static void mark(Entity e, String id) { e.getPersistentData().putString(KEY, id); }

    /** A person joins: stored group, a name that says it, and the group's own clothes. */
    public static void join(Entity e, String id) {
        mark(e, id);
        Fac f = Fac.get(id);
        e.setCustomName(Component.literal(NAMES[new Random(e.getUUID().getLeastSignificantBits()).nextInt(NAMES.length)] + " (" + name(id) + ")")
                .withStyle(Style.EMPTY.withColor(f == null ? 0xAAAAAA : f.color() & 0xFFFFFF)));
        People.look(e, null, "gang_" + id);
    }

    /** An ownerless guard with a hideout or lab tag (uw_site_N) is that site's group. The same entity changes over, nothing is spawned. */
    private static String adopt(SecurityGuard g) {
        if (g.getOwnerId() != null || !(g.level() instanceof ServerLevel l)) return "";
        for (String t : g.getTags()) {
            if (!t.startsWith("uw_site_")) continue;
            int id;
            try { id = Integer.parseInt(t.substring("uw_site_".length())); } catch (NumberFormatException ex) { continue; }
            UwData.Site s = UwData.get(l.getServer()).site(id);
            if (s != null && Fac.get(s.faction) != null) { join(g, s.faction); return s.faction; }
        }
        return "";
    }

    /** Is this spot inside a crime group's own site? Alarms there call no police. */
    public static boolean den(ServerLevel l, BlockPos p) {
        for (UwData.Site s : UwData.get(l.getServer()).sites) {
            BlockPos c = s.pos(); double dx = c.getX() - p.getX(), dz = c.getZ() - p.getZ(), r = s.radius + 8;
            if (dx * dx + dz * dz <= r * r && Math.abs(c.getY() - p.getY()) < 24 && Fac.get(s.faction) != null) return true;
        }
        return hideout(l, p);
    }
    /** Inside the walls of a syndicate hideout (Shops.syndicate), also one that is not a registered site yet. What lies there is the crooks' own. */
    public static boolean hideout(ServerLevel l, BlockPos p) {
        if (l.dimension() != net.minecraft.world.level.Level.OVERWORLD) return false;
        for (var s : net.indcomplex.crime.CrimeData.get(l.getServer()).shops) {
            if (!s.type.equals("syndicate")) continue;
            BlockPos f = BlockPos.of(s.front); int dx = p.getX() - f.getX(), dz = p.getZ() - f.getZ(), dy = p.getY() - f.getY();
            if (dx >= -7 && dx <= 7 && dz >= -14 && dz <= -2 && dy >= -1 && dy <= 10) return true;
        }
        return false;
    }
}
