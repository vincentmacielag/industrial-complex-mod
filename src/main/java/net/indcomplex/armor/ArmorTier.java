/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.armor;

import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;

/** The four ballistic armor tiers. Ratings are the FULL-SET totals; each piece carries a share of it. */
public enum ArmorTier {
    //        id          bullet blast speedPenaltyPerPiece  defense {boots, legs, chest, helmet, body}  dur  toughness kb
    BALLISTIC("ballistic", 0.40f, 0.10f, 0.00f, new int[]{2, 5, 6, 2, 6}, 26, 1.0f, 0.0f),
    TACTICAL("tactical", 0.55f, 0.15f, 0.00f, new int[]{3, 6, 8, 3, 9}, 36, 2.0f, 0.0f),
    EOD("eod", 0.65f, 0.60f, 0.03f, new int[]{3, 7, 9, 3, 10}, 46, 3.0f, 0.1f),
    EXO("exo", 0.80f, 0.70f, 0.04f, new int[]{4, 8, 10, 4, 12}, 70, 4.0f, 0.2f);

    public final String id;
    public final float bullet, blast, slowPerPiece;
    public final int[] defense;
    public final int durability;
    public final float toughness, knockback;

    ArmorTier(String id, float bullet, float blast, float slow, int[] defense, int dur, float tough, float kb) {
        this.id = id; this.bullet = bullet; this.blast = blast; this.slowPerPiece = slow;
        this.defense = defense; this.durability = dur; this.toughness = tough; this.knockback = kb;
    }

    /** Share of the set's rating carried by a piece. */
    public static float share(EquipmentSlot slot) {
        return switch (slot) { case HEAD -> 0.20f; case CHEST -> 0.40f; case LEGS -> 0.25f; case FEET -> 0.15f; default -> 0f; };
    }

    public Holder<SoundEvent> equipSound() {
        return switch (this) {
            case BALLISTIC -> SoundEvents.ARMOR_EQUIP_IRON;
            case TACTICAL -> SoundEvents.ARMOR_EQUIP_CHAIN;
            case EOD -> SoundEvents.ARMOR_EQUIP_DIAMOND;
            case EXO -> SoundEvents.ARMOR_EQUIP_NETHERITE;
        };
    }
}
