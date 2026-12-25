/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.routines;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Where the window pass may convert glass: settlements (from the settlementBuilt hook), the spawn town, and every mod structure the structure finders report near a player. */
public final class Zones {
    private Zones() {}
    static final Pattern COORD = Pattern.compile("(?:at|@)\\s*(-?\\d+)(?:,)?\\s+(-?\\d+)");
    public record Spot(String name, int x, int z) {}

    public static void onSettlement(ServerLevel lv, BlockPos center, String nation, String kind, int radius) {
        RoutData.get(lv).addZone(center.getX(), center.getZ(), (int) (radius * 1.7) + 40);
    }
    /** Parses "Name at x, z (d m)" and "Name @ x z (d m)" finder lines. */
    public static List<Spot> parse(List<String> lines) {
        List<Spot> out = new ArrayList<>();
        for (String s : lines) {
            Matcher m = COORD.matcher(s);
            if (!m.find()) continue;
            int i = Math.max(s.indexOf(" at "), s.indexOf(" @ "));
            String name = i > 0 ? s.substring(0, i) : s;
            try { out.add(new Spot(name, Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)))); } catch (NumberFormatException ignored) {}
        }
        return out;
    }
    static int radiusFor(String name) {
        String n = name.toLowerCase();
        if (n.contains("capital")) return 120;
        if (n.contains("exchange") || n.contains("town")) return 120;
        if (n.contains("outpost") || n.contains("base") || n.contains("airfield")) return 60;
        return 70;
    }
    public static boolean industrial(String name) {
        String n = name.toLowerCase();
        for (String k : new String[]{"mill", "works", "foundry", "smelter", "plant", "factory", "refinery", "industry", "industrial", "yard", "fab", "forge", "steel", "shipyard"}) if (n.contains(k)) return true;
        return false;
    }
    /** Called every few seconds per player: learn zones from the finders near them. */
    public static void learn(ServerLevel lv, ServerPlayer p) {
        RoutData rd = RoutData.get(lv);
        try {
            for (Spot s : parse(Hooks.findStructures.nearby(lv, p.blockPosition(), 240))) rd.addZone(s.x, s.z, radiusFor(s.name));
        } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("routines: zone learn failed", ex); }
    }
}
