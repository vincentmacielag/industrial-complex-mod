/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine.brand;

import net.indcomplex.material.Metal;

public enum Brand {
    PLAIN("", "Standard", "The ordinary machine.", "", "", 0, 0, 1f, 1f, 1f, 1f, 1f, 0f, 0f, 1f, 1f, 1f),
    GRINDLOW("grindlow", "Grindlow", "Budget: 25% cheaper, but slower and rougher.", "Best at: a cheap first machine", "Weak at: grade A parts",
            0xFFC8B287, 0xFF6B5B3A, 0.75f, 0.85f, 0.85f, 1f, 1.20f, 0.20f, 0f, 1f, 1f, 1f),
    ZEPHRANE("zephrane", "Zephrane", "Speed: 25% faster, but uses more power and ruins more parts.", "Best at: fast runs of simple parts", "Weak at: fine grades, power bill",
            0xFFF2F2F2, 0xFFD33B2C, 1.20f, 1.25f, 1.25f, 1f, 1.10f, 0.15f, 0f, 1.30f, 1f, 1f),
    HALVANE("halvane", "Halvane", "Precision: more A-grade parts, but 35% dearer and 10% slower.", "Best at: A-grade parts for sale", "Weak at: speed, price",
            0xFFE9E4D2, 0xFFC9A227, 1.35f, 0.90f, 0.90f, 1f, 1.00f, 0f, 0.30f, 1f, 1f, 1f),
    DREVAK("drevak", "Drevak", "Hard metal: titanium and inconel 30% faster, inserts last longer on them.", "Best at: titanium and inconel", "Weak at: steel and aluminium (12% slower)",
            0xFF4A4F57, 0xFFE07A1F, 1.25f, 0.88f, 1.30f, 1f, 1.00f, 0f, 0f, 1f, 0.70f, 1f),
    OXBOW("oxbow", "Oxbow", "Volume: 35% bigger batches (every 3rd cycle makes 2 on one-part machines), but 10% slower and dearer.", "Best at: volume runs on production cells", "Weak at: single-part work",
            0xFF5E7F4E, 0xFFE3C21F, 1.25f, 0.90f, 0.90f, 1.35f, 1.00f, 0f, 0f, 1.20f, 1f, 1f),
    LINNET("linnet", "Linnet", "Low power: uses 30% less power, but 15% slower.", "Best at: weak generators, home power", "Weak at: speed",
            0xFFBFE3D0, 0xFF1C8C7A, 1.10f, 0.85f, 0.85f, 1f, 1.00f, 0f, 0f, 0.70f, 1f, 1f),
    QUILLON("quillon", "Quillon", "Compact: 15% faster on small parts, 20% slower on large ones.", "Best at: small parts (S and M)", "Weak at: large parts (L and XL)",
            0xFF8D80C4, 0xFFFFFFFF, 0.90f, 1.0f, 1.0f, 1f, 1.00f, 0f, 0f, 1f, 1f, 1f);

    public final String id, display, line, best, weak;
    public final int body, accent;
    public final float price, speed, hardSpeed, batch, wear, worse, better, power, hardWear, hardWearUnused;

    Brand(String id, String display, String line, String best, String weak, int body, int accent, float price, float speed, float hardSpeed,
          float batch, float wear, float worse, float better, float power, float hardWear, float unused) {
        this.id = id; this.display = display; this.line = line; this.best = best; this.weak = weak; this.body = body; this.accent = accent;
        this.price = price; this.speed = speed; this.hardSpeed = hardSpeed; this.batch = batch; this.wear = wear; this.worse = worse;
        this.better = better; this.power = power; this.hardWear = hardWear; this.hardWearUnused = unused;
    }

    public boolean plain() { return this == PLAIN; }

    public static Brand of(String id) {
        if (id != null && !id.isEmpty()) for (Brand b : values()) if (b.id.equals(id)) return b;
        return PLAIN;
    }

    public static boolean hard(Metal m) { return m == Metal.TITANIUM || m == Metal.INCONEL; }

    public float speedFor(Metal m, PartSize s) {
        float v = hard(m) ? hardSpeed : speed;
        if (this == QUILLON) v = s.ordinal() <= PartSize.M.ordinal() ? 1.15f : 0.80f;
        return v;
    }
    public float wearFor(Metal m) { return wear * (hard(m) ? hardWear : 1f); }
    public int batchFor(int base) { return base < 2 ? base : Math.max(base, Math.round(base * batch)); }
    public long priceOf(long base) { return Math.round(base * (double) price); }
}
