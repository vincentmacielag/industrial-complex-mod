/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.defense;

import net.indcomplex.arsenal.ArsItems;
import net.indcomplex.core.ModSounds;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.Item;

public enum GunType {
    //        id                  dmg  pellets delay mag  range spread reload kick auto pierce ammo
    PISTOL("service_pistol",      7.5f, 1, 6,  12, 48,  0.010f, 32, 1.8f, false, 1, "pistol_ammo"),
    REVOLVER("heavy_revolver",   19.5f, 1, 15, 6,  90,  0.006f, 64, 4.4f, false, 1, "magnum_ammo"),
    SMG("smg",                    4.75f, 1, 2,  32, 52,  0.028f, 42, 0.8f, true,  1, "pistol_ammo"),
    CARBINE("carbine",            6.0f, 1, 3,  25, 64,  0.020f, 44, 1.1f, true,  1, "pistol_ammo"),
    ASSAULT("assault_rifle",      8.25f, 1, 3,  30, 90,  0.014f, 50, 1.5f, true,  1, "rifle_ammo"),
    RIFLE("battle_rifle",        10.5f, 1, 5,  20, 96,  0.008f, 52, 2.2f, true,  1, "rifle_ammo"),
    DMR("marksman_rifle",        15.0f, 1, 9,  10, 140, 0.003f, 52, 2.8f, false, 1, "rifle_ammo"),
    SNIPER("bolt_sniper",        33.0f, 1, 36, 5,  240, 0.000f, 72, 5.5f, false, 2, "sniper_ammo"),
    SHOTGUN("shotgun",            4.5f, 8, 22, 6,  28,  0.070f, 70, 4.5f, false, 1, "shotgun_shells"),
    LMG("light_machine_gun",      7.5f, 1, 2,  60, 90,  0.020f, 110, 1.3f, true, 1, "rifle_ammo"),
    RAIL("rail_rifle",           33.0f, 1, 28, 5,  180, 0.000f, 64, 3.2f, false, 4, "rail_slug"),
    BULLPUP("bullpup_rifle",      8.5f, 1, 3,  30, 100, 0.011f, 48, 1.3f, true,  1, "rifle_ammo"),
    AMR("anti_materiel_rifle",   58.0f, 1, 40, 5,  320, 0.000f, 100, 9.0f, false, 4, "bmg_ammo"),
    GRENADE("grenade_launcher",   0.0f, 1, 30, 1,  90,  0.000f, 60, 5.0f, false, 1, "grenade_40mm"),
    COMBAT_SHOTGUN("combat_shotgun", 4.0f, 9, 9, 8, 30, 0.065f, 70, 3.5f, false, 1, "shotgun_shells"),
    MINIGUN("minigun",            5.0f, 1, 1,  200, 100, 0.045f, 160, 0.6f, true, 1, "ammo_belt");

    public final String id, ammoId;
    public final float damage, spread, kick;
    public final int pellets, delay, mag, range, reload, pierce;
    public final boolean auto;

    GunType(String id, float damage, int pellets, int delay, int mag, int range, float spread, int reload, float kick, boolean auto, int pierce, String ammoId) {
        this.id = id; this.damage = damage; this.pellets = pellets; this.delay = delay; this.mag = mag; this.range = range;
        this.spread = spread; this.reload = reload; this.kick = kick; this.auto = auto; this.pierce = pierce; this.ammoId = ammoId;
    }

    public SoundEvent sound() {
        return switch (this) {
            case PISTOL, CARBINE, SMG, REVOLVER -> ModSounds.GUN_PISTOL.get();
            case RIFLE, ASSAULT, DMR, LMG, SNIPER, BULLPUP, AMR, MINIGUN -> ModSounds.GUN_RIFLE.get();
            case SHOTGUN, COMBAT_SHOTGUN, GRENADE -> ModSounds.GUN_SHOTGUN.get();
            case RAIL -> ModSounds.GUN_RAIL.get();
        };
    }
    public float soundPitch() {
        return switch (this) { case REVOLVER -> 0.7f; case SNIPER -> 0.65f; case AMR -> 0.5f; case MINIGUN -> 0.8f; case GRENADE -> 0.55f; case LMG -> 0.85f; case DMR -> 0.8f; case SMG -> 1.15f; default -> 0.95f; };
    }
    public boolean boltAction() { return this == SNIPER || this == AMR; }
    public boolean pump() { return this == SHOTGUN; }

    public Item ammo() {
        var d = DefItems.ITEMS.get(ammoId);
        return d != null ? d.get() : ArsItems.AMMO.get(ammoId).get();
    }
}
