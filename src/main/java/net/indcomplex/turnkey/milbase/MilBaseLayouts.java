/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.milbase;

import net.indcomplex.campus.Preset;
import net.indcomplex.campus.Presets;
import net.indcomplex.construct.Catalogue;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 043 milbases: the five selectable military base layouts, compatible spot-swap options (by footprint),
 * and standalone military/defense buildings orderable as add-ons on any owned site (factories, fabs, launch sites, ports).
 */
public final class MilBaseLayouts {
    private MilBaseLayouts() {}

    public record Info(String id, String shortName, String role, String sizeLabel) {}

    public static final List<Info> ALL = List.of(
            new Info("military_base_outpost", "Forward Outpost", "Compact 96x96 security & watch compound", "96 x 96 (S)"),
            new Info("military_base", "Standard Base", "Balanced garrison, command hall & armor bay", "192 x 192 (M)"),
            new Info("military_base_airdef", "Air Defense Bastion", "4 radar/SAM emplacements + central command", "192 x 192 (M)"),
            new Info("military_base_coastal", "Coastal Defense Base", "Seaward gun/bunker battery line + depots", "192 x 192 (M)"),
            new Info("military_base_large", "Regional Command", "Full double-plot base with 2 helipads & twin halls", "384 x 192 (2xM)")
    );

    /** Buildings eligible to be swapped into compatible spots on a military base layout. */
    private static final String[] SWAP_POOL = {
            "command_center_hall", "vehicle_hall", "warehouse", "hq_small", "power_yard", "parking", "gatehouse",
            "command_post", "barracks", "ammo_dump", "bunker", "pit_concrete", "watchtower"
    };

    /** Military / defense add-on pieces that can be ordered onto ANY owned site (not only military bases). */
    public static final String[] ADDONS = {
            "watchtower", "bunker", "pit_concrete", "gatehouse", "command_post", "barracks", "ammo_dump",
            "power_yard", "vehicle_hall", "command_center_hall"
    };

    public static Info info(String id) {
        for (Info i : ALL) if (i.id().equals(id)) return i;
        return ALL.get(0);
    }

    public static boolean isMilPreset(String id) {
        if (id == null || id.isEmpty()) return false;
        for (Info i : ALL) if (i.id().equals(id)) return true;
        Preset p = Presets.get(id);
        return p != null && p.military();
    }

    /** Max footprint {w, d} of a catalogue piece at the given tier (rotated by rot). */
    public static int[] footprint(String pieceId, int tier, int rot) {
        Catalogue.Piece p = Catalogue.piece(pieceId);
        if (p == null || p.sizes().length == 0) return new int[]{0, 0};
        int t = Math.max(0, Math.min(tier, p.sizes().length - 1));
        int[] s = p.sizes()[t];
        return (rot & 1) == 1 ? new int[]{s[1], s[0]} : new int[]{s[0], s[1]};
    }

    /**
     * Pieces that fit cleanly inside a preset spot's original footprint (never larger in either axis so neighbors cannot overlap).
     * Always starts with the spot's default piece.
     */
    public static List<String> allowedFor(Preset.Part part) {
        Set<String> out = new LinkedHashSet<>();
        out.add(part.piece());
        int[] base = footprint(part.piece(), part.tier(), part.rot());
        if (base[0] <= 0 || base[1] <= 0) return List.copyOf(out);
        for (String cand : SWAP_POOL) {
            Catalogue.Piece cp = Catalogue.piece(cand);
            if (cp == null) continue;
            int tier = cp.fort() && cp.tiers() > 1 ? 1 : 0;
            int[] sz = footprint(cand, tier, part.rot());
            if (sz[0] > 0 && sz[1] > 0 && sz[0] <= base[0] && sz[1] <= base[1]) out.add(cand);
        }
        return List.copyOf(out);
    }

    public static String labelOf(String pieceId) {
        if (pieceId == null || pieceId.isEmpty()) return "Empty (left out)";
        Catalogue.Piece p = Catalogue.piece(pieceId);
        return p != null ? p.label() : pieceId.replace('_', ' ');
    }
}
