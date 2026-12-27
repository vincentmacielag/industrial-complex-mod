/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey;

import net.indcomplex.core.Lanes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

public final class Turnkey {
    private Turnkey() {}

    public static boolean on() { return Lanes.on("turnkey"); }

    public static final String OFF = "Ready-installed equipment is switched off on this server. Everything you own stays where it is.";

    /** INSTALL fills this; LAUNCH (and later oil and estate) call it. */
    public interface Installer {
        /** List prices plus fees of these spots of this building in this look. */
        long quote(String piece, int style, List<String> spotIds);
        /**
         * Buys these spots for a standing or ordered building (construction site id, or campus order id with campusOrder).
         * Takes the money once, on the server, from the company or player who pays; installs when the building stands.
         * "" = bought, else the sentence to show.
         */
        String buy(ServerPlayer p, int id, boolean campusOrder, List<String> spotIds);
    }
    public static volatile Installer installer = new Installer() {
        public long quote(String piece, int style, List<String> spotIds) { return 0; }
        public String buy(ServerPlayer p, int id, boolean campusOrder, List<String> spotIds) { return OFF; }
    };

    /** 043: LAUNCH fills this; INSTALL says it once after the last item of an order: a sentence, or "" = nothing to add. */
    public interface AfterInstall { String of(ServerPlayer p, net.indcomplex.construct.ConstructData.Site site); }
    public static volatile AfterInstall afterInstall = (p, c) -> "";

    /** POWER fills this; INSTALL prints the line on the site page. "" = nothing to say. */
    public interface PowerLine { String of(MinecraftServer s, net.indcomplex.property.Claim site); }
    public static volatile PowerLine powerLine = (s, c) -> "";
}
