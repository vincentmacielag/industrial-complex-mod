/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.landsale;

import java.util.List;

public record LandQuote(Area area, LandSize size, String nation, boolean coast, long price, long sellBack, long powerFee, List<Refusal> refusals) {
    public boolean ok() { return refusals.isEmpty(); }
}
