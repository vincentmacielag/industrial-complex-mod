/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.staff;

import net.indcomplex.core.Checks;
import net.indcomplex.hq.my.Lines;
import net.indcomplex.space.*;
import net.indcomplex.space.site.Hands;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.LinkedHashSet;
import java.util.Set;

public final class SpaceStaffModule {
    private SpaceStaffModule() {}

    public static void init() {
        Lines.register(new SpaceLine());
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> CrewShow.clear());
        // anyone else stopping a countdown, or taking parts back, keeps the crew off that mount until told again
        Space.LISTENERS.add((s, f, event) -> {
            if (event.equals("abort") && SpaceCrew.on() && !f.extra.getBoolean(SpaceCrew.CREW_STOP) && SpaceCrew.anyStaff(s, f.owner))
                SpaceCrew.hold(SpaceData.get(s), f.mountPos, true);
        });
        Hands.stopped = (s, pos) -> {
            if (!SpaceCrew.on()) return;
            SpaceData d = SpaceData.get(s);
            SiteRec m = d.piece(pos);
            if (m != null && SpaceCrew.anyStaff(s, m.owner())) SpaceCrew.hold(d, pos, true);
        };
        Checks.add("manage_space", SpaceStaffCheck::run);
    }

    /** Which slot of the 200 tick round (in steps of 10) an account acts in, so accounts don't all act at once. */
    static int slot(String account) { return Math.floorMod(account.hashCode(), SpaceCrew.ROUND / 10) * 10; }

    private static void tick(MinecraftServer s) {
        int t = s.getTickCount();
        if (t % 10 != 0) return;
        SpaceData d = SpaceData.get(s);
        if (d.broken()) return;
        SpaceCrew.watch(s, d);
        Set<String> accounts = new LinkedHashSet<>();
        for (SiteRec r : d.pieces()) if (r.piece().equals("launch_mount") && !r.owner().isEmpty()) accounts.add(r.owner());
        if (SpaceCrew.on()) for (String account : accounts) if (t % SpaceCrew.ROUND == slot(account)) SpaceCrew.round(s, d, account);
        CrewShow.tick(s, d, SpaceCrew.on() ? accounts : Set.of());
    }
}
