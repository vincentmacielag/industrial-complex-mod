/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aegis;

import net.indcomplex.aircombat.AirRules;
import net.indcomplex.aircombat.JetSpec;
import net.indcomplex.aviation.CivilPlane;
import net.indcomplex.drones.DroneEntity;
import net.indcomplex.law.PoliceHeli;
import net.indcomplex.naval.CargoFreighter;
import net.indcomplex.naval.FleetMissile;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.NavalHeli;
import net.indcomplex.naval.NpcShip;
import net.indcomplex.naval.PatrolBoat;
import net.indcomplex.naval.ShipBase;
import net.indcomplex.naval.ShipHangar;
import net.indcomplex.naval.ShipMissileEntity;
import net.indcomplex.naval.WarClass;
import net.indcomplex.naval.WarShip;
import net.indcomplex.vehicles.AttackHeli;
import net.indcomplex.vehicles.Fighter;
import net.indcomplex.vehicles.HeavyLift;
import net.indcomplex.vehicles.Helicopter;
import net.indcomplex.vehicles.JetMissile;
import net.indcomplex.vehicles.TransportHeli;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;

/**
 * Beyond-Visual-Range (BVR) radar range tables, stealth RCS math, and exact military contact classification.
 * Range balance: US Aegis SPY-6 (CG_W / DDG_W / Aegis Ashore) leads at 1,000-1,200 blocks (62-75 chunks);
 * FFG / Euro / East top warships reach 650-850 blocks; smaller corvettes 400-550 blocks.
 */
public final class BvrRadar {
    private BvrRadar() {}

    public static final int AEGIS_ASHORE_RANGE = 1150;
    public static final int STANDALONE_CONSOLE_RANGE = 350;
    public static final double LRASM_STEALTH_REDUCTION = 0.55; // 55% reduced enemy radar detection range

    public enum Category {
        SEA("SEA"),
        AIR("AIR"),
        MISSILE("MISSILE");
        public final String label;
        Category(String label) { this.label = label; }
        public static Category byOrdinal(int o) { Category[] v = values(); return o >= 0 && o < v.length ? v[o] : SEA; }
    }

    public enum Iff {
        FRIENDLY("FRIENDLY"),
        NEUTRAL("NEUTRAL"),
        HOSTILE("HOSTILE");
        public final String label;
        Iff(String label) { this.label = label; }
        public static Iff byOrdinal(int o) { Iff[] v = values(); return o >= 0 && o < v.length ? v[o] : NEUTRAL; }
    }

    public enum SensorKind {
        AEGIS_SHIP,
        AEGIS_ASHORE,
        NAVAL_HELI,
        STEALTH_FIGHTER,
        AIRCRAFT,
        CONSOLE,
        OTHER_SHIP
    }

    public record Classification(Category category, String classLabel, double stealth, float shipRcs, int hullPct) {}

    /** True if this warship class carries US/Western Aegis CEC datalink hardware (every US warship including CG_W, DDG_W, FFG_W, LCS_W, and any future US patrol missile boat). */
    public static boolean isAegisShip(WarClass c) {
        return c != null && c.isUS();
    }

    /** True if this aircraft entity id feeds tracks into the US Aegis CEC datalink. */
    public static boolean isCecAircraft(String entityPath) {
        return switch (entityPath) {
            case "stealth_jet", "jet_strike_w", "fighter_jet", "jet_light_w",
                    "bomber_stealth_w", "bomber_fast_w", "bomber_supersonic_w", "bomber_heavy_w" -> true;
            default -> false;
        };
    }

    /** BVR radar detection range (blocks) by warship class. US SPY-6 Aegis leads (1,000-1,200 blocks). */
    public static int shipRadarRange(WarClass c) {
        if (c == null) return 400;
        return switch (c) {
            case CG_W -> 1200;       // Zumwalt SPY-6/SPY-3: 75 chunks
            case DDG_W -> 1100;      // Arleigh Burke Flight III SPY-6: 68+ chunks
            case FFG_W -> 900;       // Constellation SPY-6(V)3: 56 chunks
            case CG_E -> 800;        // Type 055 Renhai
            case FFG_N -> 760;       // European Iver Huitfeldt
            case LCS_W -> 750;       // Freedom LCS + full CEC link
            case DDG_C -> 720;       // Type 052D
            case FFG_C -> 660;       // Type 054A
            case DESTROYER -> 650;
            case FMB_US -> 640;      // Viper US Stealth Patrol Boat + full Aegis CEC link
            case COR_W -> 550;       // Visby
            case FRIGATE -> 550;
            case COR_G -> 520;       // K130
            case COR_C, COR_R -> 480;
            case FMB_W -> 450;       // Skjold
            case CORVETTE -> 450;
            case FMB_C -> 400;       // Type 022
            case PATROL, GUNBOAT -> 380;
            case SUB_SEAWOLF, SUB_VIRGINIA, SUB_COLUMBIA -> 420;
            case SUB_YASEN, SUB_093B, SUB_BOREI -> 320;
        };
    }

    /** BVR airborne radar range (blocks) for aircraft / naval helicopters. */
    public static int airRadarRange(String entityPath, Entity e) {
        if (e instanceof NavalHeli h) {
            return switch (h.kind()) {
                case WEST -> 460;
                case EUROPE -> 410;
                case EAST -> 360;
            };
        }
        return switch (entityPath) {
            case "jet_strike_w" -> 760;          // F-35 AN/APG-81 AESA + MADL/CEC
            case "stealth_jet" -> 680;           // F-22 AN/APG-77 AESA
            case "fighter_jet" -> 540;           // F-15E AN/APG-82
            case "jet_light_w" -> 480;           // F-16C AN/APG-83
            case "bomber_stealth_w" -> 480;      // B-2
            case "bomber_fast_w", "bomber_supersonic_w" -> 450; // B-1B
            case "bomber_heavy_w" -> 420;        // B-52
            case "jet_stealth_e" -> 440;         // J-20
            case "jet_medium_e" -> 400;          // Su-27
            case "jet_light_e" -> 350;           // MiG-29
            case "bomber_fast_e", "bomber_heavy_e" -> 360;
            default -> 320;
        };
    }

    /**
     * Effective BVR radar detection range against a target, applying stealth & ship RCS.
     * US LRASM/JASSM stealth (0.55) reduces enemy radar detection range by 55% (factor 0.45).
     * Eastern anti-ship missiles are non-stealth and detected earlier (factor 1.10 by US SPY-6).
     */
    public static double effectiveDetectRange(double sensorRange, boolean usSensor,
                                              double targetStealth, float targetShipRcs,
                                              boolean isMissile, boolean isEastMissile) {
        if (isMissile) {
            if (targetStealth > 0.01) {
                // Stealth cruise/anti-ship missile (LRASM / JASSM-ER): 55% reduction against enemy radar!
                double red = usSensor ? targetStealth * 0.85 : targetStealth;
                return Math.max(80.0, sensorRange * (1.0 - Math.min(0.75, red)));
            }
            if (isEastMissile) {
                return sensorRange * (usSensor ? 1.10 : 0.95);
            }
            return sensorRange * (usSensor ? 0.95 : 0.82);
        }
        double mul = 1.0;
        if (targetStealth > 0.01) {
            // Stealth aircraft: US SPY-6 pierces stealth better than Eastern radars
            mul *= 1.0 - (usSensor ? 0.38 : 0.58) * Math.min(1.0, targetStealth);
        }
        if (targetShipRcs < 0.99f) {
            mul *= (usSensor ? 0.62 : 0.48) + (usSensor ? 0.38 : 0.52) * Math.max(0.25f, targetShipRcs);
        }
        return Math.max(100.0, sensorRange * mul);
    }

    /** Entity registry path helper (e.g., "stealth_jet", "fighter_jet", "fleet_ship"). */
    public static String entityPath(Entity e) {
        if (e == null) return "";
        return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
    }

    /** Exact military class label for any WarClass. */
    public static String classifyWarClass(WarClass c) {
        if (c == null) return "Surface Vessel";
        return switch (c) {
            case CG_W -> "CG Zumwalt";
            case DDG_W -> "DDG Burke";
            case FFG_W -> "FFG Constellation";
            case LCS_W -> "LCS Freedom";
            case FMB_US -> "FMB Viper (US)";
            case FFG_N -> "FFG Huitfeldt";
            case COR_W -> "COR Visby";
            case COR_G -> "COR K130";
            case FMB_W -> "FMB Skjold";
            case CG_E -> "CG Type 055";
            case DDG_C -> "DDG Type 052D";
            case FFG_C -> "FFG Type 054A";
            case COR_C -> "COR Type 056";
            case FMB_C -> "FMB Type 022";
            case COR_R -> "COR Steregushchiy";
            case DESTROYER -> "DDG Destroyer";
            case FRIGATE -> "FFG Frigate";
            case CORVETTE -> "COR Corvette";
            case PATROL -> "PB Patrol";
            case GUNBOAT -> "PB Gunboat";
            case SUB_VIRGINIA -> "SSN Virginia";
            case SUB_SEAWOLF -> "SSN Seawolf";
            case SUB_COLUMBIA -> "SSBN Columbia";
            case SUB_YASEN -> "SSN Yasen-M";
            case SUB_093B -> "SSN Type 093B";
            case SUB_BOREI -> "SSBN Borei-A";
        };
    }

    /** Exact military class label for an aircraft registry path. */
    public static String classifyJetId(String path) {
        if (path == null) return "Aircraft";
        return switch (path) {
            case "stealth_jet" -> "F-22 Raptor";
            case "jet_strike_w" -> "F-35";
            case "fighter_jet" -> "F-15E";
            case "jet_light_w" -> "F-16C";
            case "bomber_fast_w", "bomber_supersonic_w" -> "B-1B";
            case "bomber_stealth_w" -> "B-2";
            case "bomber_heavy_w" -> "B-52";
            case "jet_stealth_e" -> "J-20";
            case "jet_medium_e" -> "Su-27";
            case "jet_light_e" -> "MiG-29";
            case "bomber_fast_e" -> "Tu-160";
            case "bomber_heavy_e" -> "Tu-95";
            default -> "Fighter Jet";
        };
    }

    /** Full classification of any live entity for the Tactical Radar Scope. Returns null if not a radar target. */
    public static Classification classify(Entity e) {
        if (e == null || e.isRemoved()) return null;
        if (e instanceof WarShip w) {
            if (w.sinking()) return null;
            WarClass c = w.cls();
            return new Classification(Category.SEA, classifyWarClass(c), 0.0, c.rcs, Math.round(w.healthFrac() * 100f));
        }
        if (e instanceof CargoFreighter cf) {
            return new Classification(Category.SEA, "Freighter", 0.0, 1.0f, Math.round(cf.health() / Math.max(1f, cf.maxHealth()) * 100f));
        }
        if (e instanceof NpcShip) {
            return new Classification(Category.SEA, "Freighter", 0.0, 1.0f, 100);
        }
        if (e instanceof PatrolBoat pb) {
            return new Classification(Category.SEA, "Patrol Boat", 0.0, 1.0f, Math.round(pb.health() / Math.max(1f, pb.maxHealth()) * 100f));
        }
        if (e instanceof ShipBase sb) {
            return new Classification(Category.SEA, "Surface Vessel", 0.0, 1.0f, Math.round(sb.health() / Math.max(1f, sb.maxHealth()) * 100f));
        }
        if (e instanceof NavalHeli h) {
            String label = h.kind() == ShipHangar.HeliKind.WEST ? "Seahawk Heli"
                    : h.kind() == ShipHangar.HeliKind.EUROPE ? "Skua Heli" : "Iron Tern Heli";
            return new Classification(Category.AIR, label, 0.0, 1.0f, Math.round(h.health()));
        }
        if (e instanceof CivilPlane cp) {
            return new Classification(Category.AIR, "Civil Airliner", 0.0, 1.0f, Math.round(cp.health() / Math.max(1f, cp.maxHealth()) * 100f));
        }
        if (e instanceof Fighter f) {
            if (f.display()) return null;
            String path = entityPath(f);
            double st = Math.max(AirRules.stealth(f), JetSpec.FLEET.containsKey(path) ? JetSpec.byId(path).stealth() : 0.0);
            return new Classification(Category.AIR, classifyJetId(path), st, 1.0f, Math.round(f.health() / Math.max(1f, f.maxHealth()) * 100f));
        }
        if (e instanceof AttackHeli h) {
            return new Classification(Category.AIR, "Attack Heli", 0.0, 1.0f, Math.round(h.health() / Math.max(1f, h.maxHealth()) * 100f));
        }
        if (e instanceof HeavyLift h) {
            return new Classification(Category.AIR, "Heavy Heli", 0.0, 1.0f, Math.round(h.health() / Math.max(1f, h.maxHealth()) * 100f));
        }
        if (e instanceof TransportHeli h) {
            return new Classification(Category.AIR, "Transport Heli", 0.0, 1.0f, Math.round(h.health() / Math.max(1f, h.maxHealth()) * 100f));
        }
        if (e instanceof Helicopter h) {
            return new Classification(Category.AIR, "Helicopter", 0.0, 1.0f, Math.round(h.health() / Math.max(1f, h.maxHealth()) * 100f));
        }
        if (e instanceof PoliceHeli) {
            return new Classification(Category.AIR, "Police Heli", 0.0, 1.0f, 100);
        }
        if (e instanceof DroneEntity) {
            return new Classification(Category.AIR, "UAV Drone", 0.15, 1.0f, 100);
        }
        if (e instanceof ShipMissileEntity sm) {
            boolean stealth = sm.evadeMul() < 0.8f;
            return new Classification(Category.MISSILE, stealth ? "LRASM ASM" : "Anti-Ship Missile", stealth ? LRASM_STEALTH_REDUCTION : 0.0, 1.0f, 100);
        }
        if (e instanceof FleetMissile) {
            return new Classification(Category.MISSILE, "SM-6 / SAM", 0.0, 1.0f, 100);
        }
        if (e instanceof JetMissile) {
            return new Classification(Category.MISSILE, "AAM Missile", 0.0, 1.0f, 100);
        }
        if (e instanceof net.indcomplex.defense.TacticalMissileEntity) {
            return new Classification(Category.MISSILE, "Tactical Missile", 0.0, 1.0f, 100);
        }
        if (e instanceof net.indcomplex.airdef.InterceptorEntity) {
            return new Classification(Category.MISSILE, "SAM Interceptor", 0.0, 1.0f, 100);
        }
        return null;
    }

    /** Short callsign tag for a CEC sensor node (e.g. "[CEC LINK: DDG-91]", "[AEGIS ASHORE]", "[HELI LINK]", "[F-35 LINK]"). */
    public static String cecSourceTag(SensorKind kind, Entity e, String customName) {
        return switch (kind) {
            case AEGIS_ASHORE -> "[AEGIS ASHORE]";
            case NAVAL_HELI -> "[HELI LINK]";
            case STEALTH_FIGHTER, AIRCRAFT -> {
                String p = entityPath(e);
                if ("jet_strike_w".equals(p)) yield "[F-35 LINK]";
                if ("stealth_jet".equals(p)) yield "[F-22 LINK]";
                yield "[" + classifyJetId(p).toUpperCase() + " LINK]";
            }
            case AEGIS_SHIP -> {
                if (e instanceof WarShip w) {
                    String prefix = switch (w.cls()) {
                        case CG_W -> "CG";
                        case DDG_W -> "DDG";
                        case FFG_W -> "FFG";
                        case LCS_W -> "LCS";
                        default -> w.cls().id.toUpperCase();
                    };
                    yield "[CEC LINK: " + prefix + "-" + w.hullNumber() + "]";
                }
                yield customName != null && !customName.isEmpty() ? "[CEC LINK: " + customName + "]" : "[CEC LINK: AEGIS]";
            }
            case CONSOLE -> "[LOCAL RADAR]";
            case OTHER_SHIP -> customName != null && !customName.isEmpty() ? "[SHIP: " + customName + "]" : "[OWN RADAR]";
        };
    }

    /** True if a FleetShip is eligible to join a player's Aegis CEC network. */
    public static boolean isCecShip(FleetShip s) {
        return s != null && !s.sinking() && isAegisShip(s.cls());
    }
}
