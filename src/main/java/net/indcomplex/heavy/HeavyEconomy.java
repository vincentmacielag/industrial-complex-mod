/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.heavy;

final class HeavyEconomy {
    private HeavyEconomy() {}
    static void init() {
        net.indcomplex.economy.Contracts.addPool("bullpup_rifle", 1, 3, "fdpa", 3, -1);
        net.indcomplex.economy.Contracts.addPool("combat_shotgun", 1, 3, "northgate_arms", 2, -1);
        net.indcomplex.economy.Contracts.addPool("bmg_ammo", 12, 48, "fdpa", 3, -1);
        net.indcomplex.economy.Contracts.addPool("ammo_belt", 50, 150, "fdpa", 3, -1);
        net.indcomplex.economy.Contracts.addPool("anti_materiel_rifle", 1, 2, "fdpa", 4, -1);
        net.indcomplex.economy.Contracts.addPool("minigun", 1, 1, "fdpa", 4, -1);
        net.indcomplex.economy.Contracts.addPool("manpads", 1, 2, "fdpa", 4, -1);
        net.indcomplex.economy.Contracts.addPool("manpads_missile", 1, 3, "fdpa", 4, -1);
        net.indcomplex.economy.Contracts.addPool("heavy_mg_50cal", 1, 2, "fdpa", 4, -1);
    }
}
