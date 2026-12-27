/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.Prices;
import net.indcomplex.fortify.Gun;
import net.indcomplex.turnkey.Spots;

/** Everything that can be installed on a spot. Saved by name: add at the end only. The first load is an option of its own. */
public enum Weapon {
    NONE(null, null, "", "", 0, "Nothing"),
    MG50(SpotKind.MOUNT, Gun.MG50, "heavy_mg_50cal", "ammo_50bmg_can", 4, "Heavy machine gun"),
    MG30(SpotKind.MOUNT, Gun.MG30, "mg_30cal", "ammo_30cal_can", 4, "Machine gun"),
    RECOILLESS(SpotKind.MOUNT, Gun.RECOILLESS, "recoilless_rifle", "recoilless_shell", 10, "Rocket launcher"),
    TOW(SpotKind.MOUNT, Gun.TOW, "tow_launcher", "tow_missile", 4, "Guided rockets, vehicles"),
    SPIKE(SpotKind.MOUNT, Gun.SPIKE, "spike_launcher", "spike_missile", 4, "Homing rockets, vehicles"),
    SENTRY_LIGHT(SpotKind.SENTRY, null, "sentry_light", "rifle_ammo", 128, "Light sentry"),
    SENTRY_HEAVY(SpotKind.SENTRY, null, "sentry_heavy", "rifle_ammo", 256, "Heavy sentry"),
    SENTRY_RIFLE(SpotKind.SENTRY, null, "sentry_rifle", "ammo_762_box", 4, "Rifle sentry"),
    SENTRY_50(SpotKind.SENTRY, null, "sentry_50", "ammo_50bmg_can", 4, "Long range sentry"),
    SENTRY_CRAM(SpotKind.SENTRY, null, "sentry_cram", "ammo_20mm_belt", 3, "Rapid fire sentry"),
    SENTRY_BOFORS(SpotKind.SENTRY, null, "sentry_bofors", "ammo_50mm_flak_can", 3, "50 mm Gun Turret"),
    /** needs 5 x 5 free blocks: never sold with a building that does not stand yet */
    SENTRY_5IN(SpotKind.SENTRY, null, "sentry_5in", "ammo_5in_shell", 4, "5-inch Gun Turret");

    /** the kind of spot it fits on; null for NONE */
    public final SpotKind spot;
    /** set for mounted weapons only */
    public final Gun gun;
    /** item path, ammo item path, ammo items in the first load */
    public final String item, ammo;
    public final int load;
    public final String label;
    Weapon(SpotKind spot, Gun gun, String item, String ammo, int load, String label) {
        this.spot = spot; this.gun = gun; this.item = item; this.ammo = ammo; this.load = load; this.label = label;
    }
    public String itemId() { return "indcomplex:" + item; }
    public String ammoId() { return "indcomplex:" + ammo; }
    /** What the weapon costs today, installed: the cheapest shop price plus 10%. day = Days.of. Slow (asks every shop): ask once per screen, not per tick. */
    public long price(long day) { if (this == NONE) return 0; long p = shop(itemId(), day); return p + Spots.fee(p); }
    /** The first load at today's shop price, no fee. */
    public long loadPrice(long day) { return this == NONE ? 0 : shop(ammoId(), day) * load; }

    /** Cheapest shop today, the salvage yard left out; an item no shop sells: 1.5 times its worth, above the bids of the best day. Never below what a buyer pays, so removing and selling cannot earn. */
    private static long shop(String id, long day) {
        long best = 0;
        for (String s : Catalog.suppliers()) { if (s.equals("rustys_salvage")) continue; long u = Catalog.unit(s, id, day, 1); if (u > 0 && (best == 0 || u < best)) best = u; }
        long bid = (long) Math.ceil(Prices.topBid(id, day) * 1.06);
        return best > 0 ? Math.max(best, bid) : Math.max(Math.round(Prices.base(id) * 1.5), bid);
    }
    /** The biggest sentries have their own smaller limit. */
    public boolean big() { return this == SENTRY_CRAM || this == SENTRY_BOFORS || this == SENTRY_5IN; }

    public static Weapon of(String name) { for (Weapon w : values()) if (w.name().equals(name)) return w; return null; }
}
