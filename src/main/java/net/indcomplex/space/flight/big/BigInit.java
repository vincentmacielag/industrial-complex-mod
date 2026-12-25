/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.flight.big;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Hooks;
import net.indcomplex.space.*;
import net.indcomplex.space.flight.BigLaunch;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** FLIGHT's start: the two big flight plans, the big rockets' firsts and /indc check big. */
public final class BigInit {
    private BigInit() {}
    public static void init() {
        Profiles.register(Big.ASCENT, new AnvilProfile());
        Profiles.register(Big.RETURN, new ArgosyProfile());
        Space.LISTENERS.add(BigInit::event);
        net.indcomplex.space.site.ShipReturn.call = new net.indcomplex.space.site.ShipReturn.Call() {
            @Override public String poll(ServerPlayer p, BlockPos mount) { return BigLaunch.returnPoll(p, mount); }
            @Override public String go(ServerPlayer p, BlockPos mount) { return BigLaunch.returnShip(p, mount); }
        };
        Checks.add("big", r -> {
            try { BigCheck.run(r); }
            catch (Throwable t) { r.check("the big rocket check ran without an error", false, t); }
            r.done();
        });
    }

    private static void event(MinecraftServer s, Flight f, String event) {
        if (!Big.isProfile(f.profile) || f.vehicleIds.isEmpty()) return;
        String key, words;
        if (Big.CATCH.equals(event) && Big.ASCENT.equals(f.profile)) { key = "catch"; words = "caught a rocket booster in the tower arms"; }
        else if (Big.CATCH.equals(event)) { key = "shipcatch"; words = "brought a ship home into the tower arms"; }
        else if (Big.IN_ORBIT.equals(event)) { key = "argosy"; words = "put an Argosy ship in orbit"; }
        else return;
        SpaceData d = SpaceData.get(s);
        if (d.broken() || !BigFlight.first(d, f.owner, key)) return;
        Component news = Component.literal(OwnerKey.name(s, f.owner) + " " + words + " for the first time.");
        for (ServerPlayer p : OwnerKey.online(s, f.owner)) p.sendSystemMessage(Component.literal("[Space] ").append(news));
        try { Hooks.postNews.post(s.overworld(), "space", news, f.mountPos); }
        catch (Exception ex) { IndComplex.LOG.warn("space: news not posted", ex); }
    }
}
