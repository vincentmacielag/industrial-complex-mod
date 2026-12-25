/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cargo;

/** A fixed place: a sea port, a pickup yard or an airport. Ids are "port:nation", "yard:siteId", "air:airportId".
 *  A Loading Bay is "bay:x,y,z" (not in the fixed table, see {@link Places#bay}). */
public record Place(String id, Type type, String name, String nation, int x, int z, int landmass, String issuer) {
    public enum Type { PORT, YARD, AIRPORT, BAY, MINE }
}
