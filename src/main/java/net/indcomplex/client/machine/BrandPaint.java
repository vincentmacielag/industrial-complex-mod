/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.machine;

import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.indcomplex.machine.brand.Brand;

public final class BrandPaint {
    private BrandPaint() {}

    static Brand brandOf(MultiblockBlockEntity be) { return be instanceof ProductionMachineBlockEntity p ? p.brand() : Brand.PLAIN; }

    static void apply(MultiblockBlockEntity be, RenderCtx r, MachineType t) {
        Brand b = brandOf(be);
        if (b.plain()) return;
        r.brandBody = b.body; r.brandAccent = b.accent;
    }

    /** A small plate on the front kick strip: accent colour, a dark field and the brand's first letters as pixel blocks. */
    static void plate(MultiblockBlockEntity be, RenderCtx r, MachineType t) {
        Brand b = brandOf(be);
        r.brandBody = 0; r.brandAccent = 0;
        if (b.plain()) return;
        float z = 16f * t.d + 0.15f, x = 1.5f, y = 0.6f;
        r.noTint().glow(false);
        r.sprite("paint_dark").box(x, y, z - 0.2f, x + 9, y + 3.6f, z);
        r.sprite("paint_white").tint(b.accent).box(x + 0.4f, y + 0.4f, z, x + 8.6f, y + 0.9f, z + 0.1f);
        r.sprite("paint_white").tint(b.accent).box(x + 0.4f, y + 2.7f, z, x + 8.6f, y + 3.2f, z + 0.1f);
        // letter blocks: one per character of the brand name (up to 5), a simple bar code look
        String s = b.display.toUpperCase();
        for (int i = 0; i < Math.min(5, s.length()); i++) {
            int h = 1 + (s.charAt(i) % 3);
            r.sprite("paint_white").tint(0xFFF2F2F2).box(x + 0.9f + i * 1.6f, y + 1.0f, z, x + 1.9f + i * 1.6f, y + 1.0f + 0.5f * h, z + 0.12f);
        }
        r.noTint();
    }
}
