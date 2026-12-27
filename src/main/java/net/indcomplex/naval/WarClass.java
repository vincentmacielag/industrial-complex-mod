/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

/** Warship classes. Dimensions in blocks, model space: x = left, y = up from keel, z = forward (bow). */
public enum WarClass {
    //            id         len  half  draft deck  hp   speed accel turn  pref seats
    PATROL  ("patrol",     9f, 1.3f, 0.7f, 1.3f,  70f, 0.55, 0.020, 3.0, 34, 0),
    CORVETTE("corvette",  20f, 2.1f, 1.2f, 2.0f, 160f, 0.34, 0.008, 1.6, 42, 0),
    FRIGATE ("frigate",   32f, 2.9f, 1.5f, 2.4f, 280f, 0.28, 0.006, 1.2, 50, 0),
    DESTROYER("destroyer",44f, 3.6f, 1.8f, 2.8f, 420f, 0.26, 0.005, 0.9, 58, 0),
    GUNBOAT ("gunboat",   14f, 1.9f, 1.0f, 1.8f, 180f, 0.42, 0.012, 2.2, 40, 4),
    FFG_W("ffg_w", "navy_ffg_w", 600f, 0.46, 0.0025, 0.22, 110, Doctrine.US,     "valemont",  1.00f,  32),
    DDG_W("ddg_w", "navy_ddg_w", 880f, 0.43, 0.0022, 0.20, 120, Doctrine.US,     "valemont",  1.00f,  96),
    CG_W ("cg_w",  "navy_cg_w", 1100f, 0.44, 0.0022, 0.18, 130, Doctrine.US,     "valemont",  0.38f,  80),
    LCS_W("lcs_w", "navy_lcs_w", 440f, 0.62, 0.0038, 0.36, 100, Doctrine.US,     "valemont",  0.80f,   0),
    FFG_N("ffg_n", "navy_ffg_n", 540f, 0.44, 0.0023, 0.21, 105, Doctrine.EUROPE, "verdant",   1.00f,  64),
    COR_W("cor_w", "navy_cor_w", 320f, 0.58, 0.0036, 0.38,  90, Doctrine.EUROPE, "sunreach",  0.52f,   0),
    COR_G("cor_g", "navy_cor_g", 350f, 0.50, 0.0032, 0.32,  90, Doctrine.EUROPE, "verdant",   1.00f,   4),
    FMB_W("fmb_w", "navy_fmb_w", 220f, 0.72, 0.0052, 0.52,  85, Doctrine.EUROPE, "sunreach",  0.58f,   4),
    CG_E ("cg_e",  "navy_cg_e",  960f, 0.42, 0.0020, 0.17, 120, Doctrine.EAST,   "ironhaven", 1.00f, 112),
    DDG_C("ddg_c", "navy_ddg_c", 760f, 0.41, 0.0020, 0.19, 110, Doctrine.EAST,   "ironhaven", 1.00f,  64),
    FFG_C("ffg_c", "navy_ffg_c", 480f, 0.41, 0.0021, 0.20,  95, Doctrine.EAST,   "ironhaven", 1.00f,  40),
    COR_C("cor_c", "navy_cor_c", 290f, 0.49, 0.0030, 0.31,  80, Doctrine.EAST,   "ironhaven", 1.00f,   4),
    FMB_C("fmb_c", "navy_fmb_c", 190f, 0.66, 0.0046, 0.46,  75, Doctrine.EAST,   "ironhaven", 1.00f,   2),
    COR_R("cor_r", "navy_cor_r", 300f, 0.52, 0.0033, 0.34,  85, Doctrine.EAST,   "ostrand",   1.00f,   8),
    FMB_US("fmb_us", "navy_fmb_us", 310f, 0.64, 0.0048, 0.54, 95, Doctrine.US,   "valemont",  0.45f,   0),
    // ---- 6 nuclear submarines (appended at the end to preserve existing save ordinals)
    SUB_VIRGINIA("sub_virginia", "navy_sub_virginia", 560f, 0.44, 0.0024, 0.28, 120, Doctrine.US,   "valemont",  0.14f,  6),
    SUB_SEAWOLF ("sub_seawolf",  "navy_sub_seawolf",  640f, 0.50, 0.0028, 0.30, 120, Doctrine.US,   "valemont",  0.10f,  2),
    SUB_COLUMBIA("sub_columbia", "navy_sub_columbia", 720f, 0.38, 0.0018, 0.20, 140, Doctrine.US,   "valemont",  0.12f, 16),
    SUB_YASEN   ("sub_yasen",    "navy_sub_yasen",    480f, 0.39, 0.0020, 0.22, 110, Doctrine.EAST, "ostrand",   0.32f,  8),
    SUB_093B    ("sub_093b",     "navy_sub_093b",     440f, 0.37, 0.0019, 0.23, 105, Doctrine.EAST, "ironhaven", 0.38f, 12),
    SUB_BOREI   ("sub_borei",    "navy_sub_borei",    620f, 0.34, 0.0016, 0.18, 130, Doctrine.EAST, "ostrand",   0.30f, 16);

    public enum Doctrine {
        US("US Navy"),
        EUROPE("European"),
        EAST("Eastern");
        public final String label;
        Doctrine(String label) { this.label = label; }
    }

    public static final int GUN = 0, ROCKET = 1, MG = 2;
    /** A weapon mount: type, position (blocks, model space), rest yaw (deg, 0 = forward). */
    public record Mount(int type, float x, float y, float z) {
        public float restYaw() { return z >= 0 ? 0f : 180f; }
    }

    public final String id;
    /** Real-size factor: model/design units -> blocks (1 block = 1 m). */
    public final float k;
    public final float len, half, draft, deck, hp;
    public final double speed, accel, turn;
    public final int prefRange, seats;
    public final Mount[] mounts;
    /** Data of a big ship, null for the older classes. */
    public final FleetGeo fleet;
    /** Naval doctrine (US > Europe > East in radar, Aegis air defense, and munitions), default nation, stealth RCS (1 = normal, <1 = stealth), and VLS cell count. */
    public final Doctrine doctrine;
    public final String nation;
    public final float rcs;
    public final int vlsCells;

    WarClass(String id, String mesh, float hp, double speed, double accel, double turn, int pref,
             Doctrine doctrine, String nation, float rcs, int vlsCells) {
        this.id = id; fleet = FleetGeo.load(mesh); k = 1; len = fleet.length; half = fleet.beam / 2; draft = fleet.water; deck = fleet.deck; this.hp = hp;
        this.speed = speed; this.accel = accel; this.turn = turn; prefRange = pref; seats = 2; mounts = fleet.mounts();
        this.doctrine = doctrine; this.nation = nation; this.rcs = rcs; this.vlsCells = vlsCells;
    }

    WarClass(String id, float len, float half, float draft, float deck, float hp, double speed, double accel, double turn, int pref, int seats) {
        float kk = switch (id) { case "patrol" -> 2.0f; case "corvette" -> 3.5f; case "frigate" -> 2.6f; case "destroyer" -> 2.5f; default -> 2.1f; };
        this.k = kk; this.fleet = null;
        this.id = id; this.len = len * kk; this.half = half * kk; this.draft = draft * kk; this.deck = deck * kk; this.hp = hp;
        this.speed = speed; this.accel = accel; this.turn = turn; this.prefRange = switch (id) { case "patrol" -> 45; case "corvette" -> 75; case "frigate" -> 90; case "destroyer" -> 100; default -> 60; }; this.seats = seats;
        this.doctrine = Doctrine.EUROPE; this.nation = ""; this.rcs = 1.0f; this.vlsCells = 0;
        Mount[] raw = switch (id) {
            case "patrol" -> new Mount[]{ new Mount(MG, 0, 1.5f, 2.9f) };
            case "corvette" -> new Mount[]{ new Mount(GUN, 0, 2.0f, 6.2f), new Mount(MG, 1.45f, 3.7f, -0.4f), new Mount(MG, -1.45f, 3.7f, -0.4f) };
            case "frigate" -> new Mount[]{ new Mount(GUN, 0, 2.4f, 10.6f), new Mount(GUN, 0, 2.4f, -9.2f), new Mount(ROCKET, 0, 4.9f, -1.0f),
                    new Mount(MG, 2.0f, 4.0f, 4.0f) };
            case "destroyer" -> new Mount[]{ new Mount(GUN, 0, 2.8f, 15.4f), new Mount(GUN, 0, 4.5f, 11.4f), new Mount(GUN, 0, 2.8f, -13.0f),
                    new Mount(ROCKET, 0, 3.4f, -4.6f), new Mount(MG, 2.4f, 5.6f, 2.0f), new Mount(MG, -2.4f, 5.6f, 2.0f) };
            default -> new Mount[]{ new Mount(GUN, 0, 1.8f, 3.4f), new Mount(MG, 0, 2.4f, -4.2f) };
        };
        this.mounts = new Mount[raw.length];
        for (int i = 0; i < raw.length; i++) this.mounts[i] = new Mount(raw[i].type(), raw[i].x() * kk, raw[i].y() * kk, raw[i].z() * kk);
    }

    public boolean isUS() { return doctrine == Doctrine.US; }
    public boolean isEurope() { return doctrine == Doctrine.EUROPE; }
    public boolean isEast() { return doctrine == Doctrine.EAST; }
    public boolean isSub() {
        return this == SUB_VIRGINIA || this == SUB_SEAWOLF || this == SUB_COLUMBIA
                || this == SUB_YASEN || this == SUB_093B || this == SUB_BOREI;
    }
    public boolean isSsbn() { return this == SUB_COLUMBIA || this == SUB_BOREI; }
    /** Maximum safe dive depth in blocks below water surface (0 for surface ships). */
    public int maxDiveDepth() {
        return switch (this) {
            case SUB_SEAWOLF -> 48;
            case SUB_VIRGINIA -> 40;
            case SUB_COLUMBIA -> 38;
            case SUB_YASEN -> 30;
            case SUB_BOREI -> 28;
            case SUB_093B -> 24;
            default -> 0;
        };
    }
    public float acousticNoise() {
        return switch (this) {
            case SUB_SEAWOLF -> 0.12f;
            case SUB_COLUMBIA -> 0.14f;
            case SUB_VIRGINIA -> 0.16f;
            case SUB_BOREI -> 0.44f;
            case SUB_YASEN -> 0.48f;
            case SUB_093B -> 0.56f;
            case CG_W -> 0.65f;
            case FFG_W, FFG_N -> 0.68f;
            case DDG_W -> 0.72f;
            case COR_W, COR_G -> 0.74f;
            case LCS_W, FMB_US -> 0.75f;
            case FMB_W -> 0.78f;
            case COR_C, COR_R -> 0.82f;
            case FFG_C -> 0.84f;
            case FMB_C -> 0.85f;
            case CG_E, DDG_C -> 0.86f;
            default -> 0.88f;
        };
    }
    /** Passive/active ASW sonar detection rating (blocks). */
    public int sonarRange() {
        return switch (this) {
            case SUB_SEAWOLF -> 950;
            case SUB_VIRGINIA -> 900;
            case DDG_W -> 860;
            case FFG_W -> 840;
            case SUB_COLUMBIA, FFG_N -> 820;
            case CG_W -> 720;
            case LCS_W -> 680;
            case COR_W, COR_G -> 580;
            case SUB_YASEN -> 560;
            case SUB_BOREI -> 520;
            case DDG_C, CG_E -> 500;
            case FFG_C -> 480;
            case SUB_093B -> 460;
            case COR_C, COR_R -> 400;
            default -> 280;
        };
    }
    /** True for vessels equipped with full ASW sonar, torpedoes, and sonobuoy datalink. */
    public boolean hasAsw() {
        return isSub() || this == DDG_W || this == FFG_W || this == CG_W || this == LCS_W
                || this == FFG_N || this == COR_W || this == COR_G
                || this == CG_E || this == DDG_C || this == FFG_C || this == COR_C || this == COR_R;
    }

    /** Surface/air radar detection range (blocks). US SPY-6/SPY-3 Aegis leads; East lags. */
    public int radarRange() {
        return switch (this) {
            case CG_W, DDG_W -> 2800;
            case FFG_W, LCS_W -> 2400;
            case FMB_US -> 2000;
            case FFG_N, CG_E -> 2000;
            case COR_W, COR_G -> 1800;
            case DDG_C -> 1800;
            case FFG_C -> 1600;
            case FMB_W -> 1500;
            case COR_C, COR_R -> 1500;
            case FMB_C -> 1400;
            case SUB_VIRGINIA, SUB_SEAWOLF, SUB_COLUMBIA -> 1400;
            case SUB_YASEN, SUB_093B, SUB_BOREI -> 1100;
            default -> 1600;
        };
    }
    /** How well this ship's radar pierces stealth targets (higher = detects stealth farther away). */
    public double stealthDetect() { return isUS() ? 0.50 : isEurope() ? 0.35 : 0.25; }
    /** Anti-ship / land-attack cruise missile engagement range (blocks). US LRASM/Tomahawk outranges Exocet and YJ-18/Kalibr. */
    public int asmRange() { return isUS() ? 1800 : isEurope() ? 1400 : 1200; }
    /** Anti-ship missile warhead damage multiplier. */
    public float asmDmgMul() { return isUS() ? 1.30f : isEurope() ? 1.05f : 0.95f; }
    /** Anti-ship missile cruise speed multiplier. */
    public double asmSpeedMul() { return isUS() ? 1.15 : isEurope() ? 1.04 : 0.96; }
    /** Close-in defense evasion factor against enemy CIWS (<1 = harder to intercept; US LRASM stealth advantage). */
    public float asmEvadeMul() { return isUS() ? 0.72f : isEurope() ? 0.92f : 1.05f; }

    /** VLS air-defense / dual-purpose SM-6 interceptor range (blocks). US SM-6/ESSM > European Aster > Eastern HHQ-9/HQ-16. */
    public int vlsRange() { return isUS() ? 650 : isEurope() ? 500 : 420; }
    /** VLS interceptor hit probability (0..1). */
    public float vlsHit() { return isUS() ? 0.88f : isEurope() ? 0.74f : 0.60f; }
    /** VLS interceptor cruise speed (blocks/tick). */
    public double vlsSpeed() { return isUS() ? 3.9 : isEurope() ? 3.3 : 3.0; }
    /** VLS interceptor turn rate (deg/tick). */
    public double vlsTurn() { return isUS() ? 14.0 : isEurope() ? 11.0 : 9.0; }
    /** VLS interceptor warhead damage vs aircraft/drones. */
    public float vlsDmg() { return isUS() ? 200f : isEurope() ? 160f : 135f; }
    /** VLS salvo cooldown (ticks). */
    public int vlsCd() { return isUS() ? 10 : isEurope() ? 14 : 18; }

    /** Short-range point-defense missile range (RAM Block 2 vs Mistral/HHQ-10/Pantsir). */
    public int ramRange() { return isUS() ? 220 : isEurope() ? 180 : 150; }
    public float ramHit() { return isUS() ? 0.78f : isEurope() ? 0.64f : 0.52f; }
    public double ramSpeed() { return isUS() ? 3.4 : isEurope() ? 3.0 : 2.7; }
    public float ramDmg() { return isUS() ? 115f : isEurope() ? 90f : 75f; }

    /** Bow gun range (blocks). US 155mm AGS LRLAP & 5-inch Mk 45 outrange all peers. */
    public int gunRange() {
        return switch (this) {
            case CG_W -> 480;
            case DDG_W -> 420;
            case FFG_W -> 390;
            case LCS_W -> 380;
            case FMB_US -> 370;
            case CG_E -> 360;
            case DDG_C, FFG_N -> 340;
            case COR_G -> 330;
            case COR_W -> 320;
            case FMB_W, FFG_C -> 310;
            case COR_R -> 290;
            case COR_C -> 285;
            case FMB_C -> 220;
            default -> 350;
        };
    }
    /** Bow gun shell damage multiplier. */
    public float gunDmgMul() {
        return switch (this) {
            case CG_W -> 1.85f;
            case DDG_W -> 1.40f;
            case CG_E -> 1.20f;
            case DDG_C -> 1.15f;
            case FFG_W -> 0.95f;
            case LCS_W, FMB_US -> 0.90f;
            case FFG_N -> 0.85f;
            case COR_G, FMB_W -> 0.80f;
            case COR_W, FFG_C -> 0.75f;
            case COR_C, COR_R -> 0.70f;
            case FMB_C -> 0.45f;
            default -> 0.75f;
        };
    }
    /** Bow gun reload ticks. */
    public int gunCd() {
        return switch (this) {
            case CG_W, DDG_W -> 24;
            case FFG_W, LCS_W -> 16;
            case FMB_US -> 15;
            case FMB_C -> 10;
            case FFG_N, COR_W -> 20;
            case COR_G, FMB_W, FFG_C -> 22;
            case COR_C, COR_R -> 24;
            case CG_E -> 28;
            case DDG_C -> 30;
            default -> 20;
        };
    }
    /** Bow gun muzzle velocity (blocks/tick). */
    public double gunSpeed() { return this == CG_W ? 4.2 : this == DDG_W ? 3.9 : isUS() ? 3.7 : 3.5; }
    /** Close-in guns / CIWS range (blocks). Obelisk laser CIWS leads at 100 blocks. */
    public int closeRange() { return this == CG_W ? 100 : isUS() ? 85 : isEurope() ? 70 : 65; }
    /** Extra missile intercept chance per burst for close-in defenses. */
    public float closeHitBonus() { return this == CG_W ? 0.035f : isUS() ? 0.018f : isEurope() ? 0.005f : 0f; }

    /** Authentic class-specific munition display label for ShipOps tabs (underlying craftable item IDs stay save-compatible). */
    public String weaponName(int slot) {
        return switch (slot) {
            case ShipOps.ASM -> switch (this) {
                case CG_W -> "LRASM / Tomahawk";
                case DDG_W -> "LRASM / Harpoon";
                case FFG_W -> "NSM / Harpoon";
                case LCS_W -> "NSM Anti-Ship";
                case FMB_US -> "LRASM Stealth Anti-Ship";
                case FFG_N -> "Exocet / NSM";
                case COR_W, COR_G -> "RBS-15 / NSM";
                case FMB_W -> "NSM Anti-Ship";
                case CG_E, DDG_C -> "YJ-18 Anti-Ship";
                case FFG_C, COR_C, FMB_C -> "YJ-83 Anti-Ship";
                case COR_R -> "Kalibr / Onyx";
                case SUB_VIRGINIA, SUB_SEAWOLF, SUB_COLUMBIA -> "Tomahawk / Harpoon";
                case SUB_YASEN, SUB_093B, SUB_BOREI -> "Kalibr / Oniks";
                default -> ShipOps.WEAPON[slot];
            };
            case ShipOps.CELLS -> switch (this) {
                case CG_W, DDG_W -> "SM-6 / ESSM VLS";
                case FFG_W -> "SM-2 / ESSM VLS";
                case LCS_W -> "ESSM VLS";
                case FMB_US -> "LRASM Stealth Bay";
                case FFG_N -> "Aster 30 / 15 VLS";
                case COR_W, COR_G, FMB_W -> "Mistral / Sea Ceptor";
                case CG_E, DDG_C -> "HHQ-9B VLS";
                case FFG_C -> "HQ-16 VLS";
                case COR_C, FMB_C -> "HHQ-10 Cells";
                case COR_R -> "UKSK VLS";
                case SUB_COLUMBIA -> "Trident II D5LE SLBM";
                case SUB_VIRGINIA -> "VPM Cruise Cells";
                case SUB_SEAWOLF -> "Sub-Launched VLS";
                case SUB_BOREI -> "Bulava SLBM";
                case SUB_YASEN, SUB_093B -> "UKSK VLS";
                default -> ShipOps.WEAPON[slot];
            };
            case ShipOps.LAUNCHER -> switch (this) {
                case CG_W, DDG_W, FFG_W, LCS_W -> "RAM Block 2";
                case FMB_US -> "SeaRAM Block 2";
                case COR_G -> "RAM Rolling Airframe";
                case FFG_N, COR_W, FMB_W -> "Mistral / Simbad";
                case CG_E, DDG_C, FFG_C, COR_C -> "HHQ-10 Launcher";
                case COR_R -> "Pantsir-M SAM";
                default -> ShipOps.WEAPON[slot];
            };
            case ShipOps.BOW -> switch (this) {
                case CG_W -> "155 mm AGS LRLAP";
                case DDG_W -> "5-inch Mk 45";
                case FFG_W, LCS_W -> "57 mm Mk 110";
                case FMB_US -> "57 mm Mk 110 Stealth";
                case FFG_N, COR_G, FMB_W -> "76 mm OTO Melara";
                case COR_W -> "57 mm Bofors Stealth";
                case CG_E, DDG_C -> "130 mm H/PJ-45";
                case FFG_C, COR_C -> "76 mm H/PJ-26";
                case COR_R -> "76 mm AK-176MA";
                case FMB_C -> "30 mm AK-630";
                case SUB_VIRGINIA, SUB_SEAWOLF, SUB_COLUMBIA -> "Mk 48 ADCAP Torpedoes";
                case SUB_YASEN, SUB_093B, SUB_BOREI -> "UGST / Type 65 Torpedoes";
                default -> ShipOps.WEAPON[slot];
            };
            default -> switch (this) {
                case CG_W -> "Laser CIWS / 30 mm";
                case DDG_W -> "Phalanx CIWS / 25 mm";
                case FFG_W -> "25 mm Mk 38";
                case LCS_W -> "30 mm Bushmaster";
                case FMB_US -> "Twin 25 mm Mk 38 RWS";
                case FFG_N -> "35 mm Millennium";
                case COR_G -> "27 mm MLG";
                case CG_E, FFG_C -> "Type 1130 CIWS";
                case DDG_C -> "Type 730 CIWS";
                case COR_C -> "30 mm H/PJ-17";
                case COR_R -> "Pantsir-M 30 mm";
                default -> ShipOps.WEAPON[slot];
            };
        };
    }

    /** Funnel top (blocks, model space) where smoke rises when damaged. */
    public static float[] funnel(WarClass c) {
        float[] f = funnel0(c); return new float[]{f[0] * c.k, f[1] * c.k, f[2] * c.k};
    }
    private static float[] funnel0(WarClass c) {
        if (c.fleet != null) return c.fleet.funnel;
        return switch (c) {
            case PATROL -> new float[]{0, 2.6f, -2.2f};
            case CORVETTE -> new float[]{0, 5.5f, -3.5f};
            case FRIGATE -> new float[]{0, 7.3f, -3.5f};
            case DESTROYER -> new float[]{0, 7.6f, -2.5f};
            default -> new float[]{0, 3.6f, -3.3f};
        };
    }
    public boolean player() { return this == GUNBOAT; }
    public static WarClass byId(String s) { for (WarClass c : values()) if (c.id.equals(s)) return c; return CORVETTE; }
    public static WarClass byIndex(int i) { WarClass[] v = values(); return v[Math.floorMod(i, v.length)]; }
    public float hitBeam(float z) { float t = Math.abs(z) / (len * 0.5f); return t < 0.55f ? half : half * Math.max(0.1f, 1f - (t - 0.55f) / 0.45f * 0.92f); }
}
