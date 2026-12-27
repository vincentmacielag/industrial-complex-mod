/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.compound;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

public interface CompoundDevice {
    /** Owning player (deed owner who placed it); null = nobody. */
    @Nullable UUID owner();
    ServerLevel deviceLevel();
    BlockPos devicePos();
    /** Short id: radar, sam, camera, console_radar, console_sam, console_sentry, console_security, sentry_light,
     *  sentry_heavy, sentry_rifle, sentry_50, sentry_cram, sentry_bofors, sentry_5in, mg_30, mg_50, recoilless, tow, spike, ammo_dump. */
    String kind();
    /** Link group set by the Link Tool: devices with the same non-empty id work together. "" = unlinked. */
    String linkId();
    void setLinkId(String id);
    /** Ammo items this device takes; empty list = needs no ammo. */
    default List<Item> ammoTypes() { return List.of(); }
    /** How many more of this item it can take right now. */
    default int ammoSpace(Item it) { return 0; }
    /** Load up to count; returns how many it took. */
    default int addAmmo(Item it, int count) { return 0; }
    /** 0..1 share of ammo left (1 when it needs none). Runners refill the lowest first. */
    default float ammoFill() { return 1f; }
    /** Defence points for raid balancing: light sentry 2, heavy 3, rifle 3, .50 4, CRAM 6, 50 mm turret 6, 5-inch turret 10, SAM 6, TOW/Spike 5,
     *  manned guns 2 (+2 when crewed), radar 1 (+ makes others count x1.25 when linked), camera 0, console 0. */
    default int defenseValue() { return 1; }
    default boolean working() { return true; }
}
