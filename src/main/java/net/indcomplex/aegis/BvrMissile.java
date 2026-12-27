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
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.naval.FleetData;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.ShipBase;
import net.indcomplex.naval.ShipMissileEntity;
import net.indcomplex.naval.ShipMissiles;
import net.indcomplex.naval.WarShip;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

/**
 * Server-side Beyond-Visual-Range (BVR) missile transit across unloaded chunks (600-1,200+ blocks / 40-75+ chunks)
 * without force-loading chunks!
 * Tracks real-time kinematics, stealth RCS (US LRASM/JASSM 55% enemy radar reduction), sea-skimming terminal dive,
 * live radar track trails, BVR SM-6 interception, and physical terminal delivery when entering loaded target chunks.
 */
public final class BvrMissile {
    private BvrMissile() {}

    public static final int MAX_LIVE = 64;

    public enum Type {
        LRASM("LRASM Stealth", 1200, 3.6, BvrRadar.LRASM_STEALTH_REDUCTION, 230f, true, BvrRadar.Category.SEA, "lrasm_missile", false),
        JASSM_ER("JASSM-ER", 1200, 3.5, BvrRadar.LRASM_STEALTH_REDUCTION, 250f, false, BvrRadar.Category.SEA, "jassm_missile", false),
        SM_6("SM-6 Interceptor", 950, 5.4, 0.10, 190f, false, BvrRadar.Category.AIR, "interceptor_missile", false),
        HARPOON("Harpoon ASM", 850, 3.0, 0.05, 160f, true, BvrRadar.Category.SEA, "anti_ship_missile", false),
        TOMAHAWK("Tomahawk", 1200, 2.8, 0.15, 220f, false, BvrRadar.Category.SEA, "cruise_missile", false),
        ASM_E("Eastern ASM", 720, 4.1, 0.0, 210f, true, BvrRadar.Category.SEA, "anti_ship_missile_e", true);

        public final String label;
        public final int maxRange;
        public final double speed;       // blocks per tick
        public final double stealth;     // 0..1 radar detection reduction (0.55 = 55% reduction)
        public final float damage;
        public final boolean seaSkim;
        public final BvrRadar.Category preferredTarget;
        public final String itemPath;
        public final boolean eastern;

        Type(String label, int maxRange, double speed, double stealth, float damage, boolean seaSkim,
             BvrRadar.Category preferredTarget, String itemPath, boolean eastern) {
            this.label = label;
            this.maxRange = maxRange;
            this.speed = speed;
            this.stealth = stealth;
            this.damage = damage;
            this.seaSkim = seaSkim;
            this.preferredTarget = preferredTarget;
            this.itemPath = itemPath;
            this.eastern = eastern;
        }

        public boolean canTarget(BvrRadar.Category c) {
            if (this == SM_6) return c == BvrRadar.Category.AIR || c == BvrRadar.Category.MISSILE;
            if (this == JASSM_ER || this == TOMAHAWK) return c == BvrRadar.Category.SEA;
            return c == BvrRadar.Category.SEA;
        }

        public static Type byName(String s) {
            if (s == null) return LRASM;
            return switch (s.toLowerCase()) {
                case "lrasm", "lrasm_missile" -> LRASM;
                case "jassm", "jassm_er", "jassm_missile" -> JASSM_ER;
                case "sm6", "sm_6", "interceptor" -> SM_6;
                case "harpoon", "asm" -> HARPOON;
                case "tomahawk", "cruise" -> TOMAHAWK;
                case "asm_e", "anti_ship_missile_e", "east" -> ASM_E;
                default -> LRASM;
            };
        }
    }

    public static final class Flight {
        public final int id;
        public final Type type;
        public final UUID owner;
        public final String networkKey;
        public final String shooterFaction;
        public final String shooterLabel;
        public final long launchTick;

        public double x, y, z;
        public double vx, vy, vz;
        public double distFlown;
        public final int targetTrackId;
        public final UUID targetEntityUuid;
        public final int targetBvrMissileId;
        public final BvrRadar.Category targetCategory;
        public double targetX, targetY, targetZ;

        public final Deque<double[]> trail = new ArrayDeque<>();
        public boolean done;
        public boolean intercepted;
        public boolean impacted;
        public boolean physicalSpawned;
        public String outcome = "";
        public int ageTicks;

        Flight(int id, Type type, UUID owner, String networkKey, String shooterFaction, String shooterLabel, long launchTick,
               double sx, double sy, double sz, int targetTrackId, UUID targetEntityUuid, int targetBvrMissileId,
               BvrRadar.Category targetCategory, double tx, double ty, double tz) {
            this.id = id;
            this.type = type;
            this.owner = owner;
            this.networkKey = networkKey == null ? "" : networkKey;
            this.shooterFaction = shooterFaction == null ? "player" : shooterFaction;
            this.shooterLabel = shooterLabel == null ? "AEGIS" : shooterLabel;
            this.launchTick = launchTick;
            this.x = sx; this.y = sy; this.z = sz;
            this.targetTrackId = targetTrackId;
            this.targetEntityUuid = targetEntityUuid;
            this.targetBvrMissileId = targetBvrMissileId;
            this.targetCategory = targetCategory;
            this.targetX = tx; this.targetY = ty; this.targetZ = tz;
            double dx = tx - sx, dy = ty - sy, dz = tz - sz;
            double len = Math.max(1e-4, Math.sqrt(dx * dx + dy * dy + dz * dz));
            this.vx = dx / len * type.speed;
            this.vy = dy / len * type.speed;
            this.vz = dz / len * type.speed;
            trail.addLast(new double[]{sx, sz});
        }

        public double remainingDist() {
            return Math.sqrt((targetX - x) * (targetX - x) + (targetY - y) * (targetY - y) + (targetZ - z) * (targetZ - z));
        }

        public float etaSeconds() {
            return (float) (remainingDist() / Math.max(0.5, type.speed) / 20.0);
        }

        public float headingDeg() {
            return (float) (Mth.atan2(-vx, vz) * Mth.RAD_TO_DEG);
        }

        public double speedBpt() {
            return Math.sqrt(vx * vx + vy * vy + vz * vz);
        }
    }

    private static final List<Flight> FLIGHTS = new ArrayList<>();
    private static int nextId = 1;

    public static void clear() {
        FLIGHTS.clear();
        nextId = 1;
    }

    public static List<Flight> active() {
        List<Flight> out = new ArrayList<>();
        for (Flight f : FLIGHTS) if (!f.done) out.add(f);
        return out;
    }

    public static Flight byId(int id) {
        for (Flight f : FLIGHTS) if (f.id == id) return f;
        return null;
    }

    /** Launch a cross-chunk BVR missile. Works at any distance up to type.maxRange without force-loading chunks! */
    public static Flight launch(ServerLevel lv, Type type, UUID owner, String networkKey, String shooterFaction, String shooterLabel,
                                Vec3 from, int targetTrackId, UUID targetEntityUuid, int targetBvrMissileId,
                                BvrRadar.Category targetCategory, Vec3 targetPos) {
        if (active().size() >= MAX_LIVE) return null;
        double horiz = Math.hypot(targetPos.x - from.x, targetPos.z - from.z);
        if (horiz > type.maxRange + 40.0) return null;

        Flight f = new Flight(nextId++, type, owner, networkKey, shooterFaction, shooterLabel, lv.getGameTime(),
                from.x, from.y, from.z, targetTrackId, targetEntityUuid, targetBvrMissileId,
                targetCategory, targetPos.x, targetPos.y, targetPos.z);
        FLIGHTS.add(f);

        // Launch FX only if launcher chunk is loaded
        if (ChunkGate.hasBlock(lv, Mth.floor(from.x), Mth.floor(from.z))) {
            lv.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, from.x, from.y + 1.0, from.z, 12, 0.6, 0.5, 0.6, 0.04);
            lv.sendParticles(ParticleTypes.FLAME, from.x, from.y + 0.5, from.z, 14, 0.3, 0.3, 0.3, 0.08);
            lv.playSound(null, from.x, from.y, from.z, ModSounds.MISSILE_LAUNCH.get(), SoundSource.HOSTILE, 4.5f, type == Type.SM_6 ? 1.25f : 0.95f);
        }
        return f;
    }

    /** Advance all in-flight BVR missiles one server tick. Never force-loads chunks. */
    public static void tick(MinecraftServer server) {
        if (FLIGHTS.isEmpty()) return;
        ServerLevel lv = server.overworld();
        if (lv == null) return;
        for (Flight f : List.copyOf(FLIGHTS)) {
            if (f.done) continue;
            step(lv, f);
        }
        // Keep recently finished flights briefly (for check inspection) then prune old completed records
        if (FLIGHTS.size() > 128) {
            FLIGHTS.removeIf(fl -> fl.done && lv.getGameTime() - fl.launchTick > 400);
        }
    }

    private static void step(ServerLevel lv, Flight f) {
        f.ageTicks++;
        // 1. Update live target position (loaded entity, other BvrMissile, FleetData, or synthetic contact)
        Entity liveTarget = null;
        Flight targetMissile = null;
        if (f.targetBvrMissileId > 0) {
            targetMissile = byId(f.targetBvrMissileId);
            if (targetMissile == null || targetMissile.done) {
                f.done = true;
                f.outcome = "Target missile already neutralized";
                return;
            }
            f.targetX = targetMissile.x;
            f.targetY = targetMissile.y;
            f.targetZ = targetMissile.z;
        } else if (f.targetEntityUuid != null) {
            Entity e = lv.getEntity(f.targetEntityUuid);
            if (e != null && !e.isRemoved()) {
                liveTarget = e;
                f.targetX = e.getX();
                f.targetY = e.getY() + Math.max(1.0, e.getBbHeight() * 0.5);
                f.targetZ = e.getZ();
            } else {
                // Check unloaded FleetData row
                FleetData.Row row = FleetData.get(lv.getServer()).ships.get(f.targetEntityUuid);
                if (row != null) {
                    f.targetX = row.x();
                    f.targetY = lv.getSeaLevel() + 3.0;
                    f.targetZ = row.z();
                }
            }
        } else if (f.targetTrackId != 0) {
            AegisNetwork.SyntheticContact sc = AegisNetwork.syntheticByTrackId(f.targetTrackId);
            if (sc != null && sc.alive) {
                f.targetX = sc.x;
                f.targetY = sc.y;
                f.targetZ = sc.z;
            }
        }

        // 2. Flight profile steering (boost -> sea-skim or high cruise -> terminal dive)
        double dx = f.targetX - f.x;
        double dz = f.targetZ - f.z;
        double horiz = Math.hypot(dx, dz);
        double wantY;
        if (f.type == Type.SM_6) {
            wantY = horiz > 90 ? Math.max(f.targetY, lv.getSeaLevel() + 45.0) : f.targetY;
        } else if (f.type.seaSkim) {
            if (f.ageTicks < 12) wantY = f.y + 2.0; // boost climb
            else if (horiz > 75) wantY = lv.getSeaLevel() + 4.5; // sea-skimming stealth cruise
            else if (horiz > 30) wantY = Math.max(f.targetY + 14.0, lv.getSeaLevel() + 18.0); // terminal pop-up
            else wantY = f.targetY; // terminal dive!
        } else {
            // JASSM-ER / Tomahawk: high-altitude stealth cruise then steep terminal dive
            wantY = horiz > 85 ? Math.max(f.targetY + 36.0, lv.getSeaLevel() + 55.0) : f.targetY;
        }

        double dy = wantY - f.y;
        double dist3 = Math.max(1e-4, Math.sqrt(dx * dx + dy * dy + dz * dz));
        double stepDist = Math.min(f.type.speed, dist3);
        f.vx = dx / dist3 * f.type.speed;
        f.vy = dy / dist3 * f.type.speed;
        f.vz = dz / dist3 * f.type.speed;

        f.x += dx / dist3 * stepDist;
        f.y += dy / dist3 * stepDist;
        f.z += dz / dist3 * stepDist;
        f.distFlown += stepDist;

        // Breadcrumb trail every 10 ticks
        if (f.ageTicks % 10 == 0) {
            f.trail.addLast(new double[]{f.x, f.z});
            while (f.trail.size() > 14) f.trail.removeFirst();
        }

        // Visible trail particles if flying over a loaded chunk
        if (f.ageTicks % 3 == 0 && ChunkGate.hasBlock(lv, Mth.floor(f.x), Mth.floor(f.z))) {
            lv.sendParticles(f.type.stealth > 0.3 ? ParticleTypes.SMOKE : ParticleTypes.CAMPFIRE_COSY_SMOKE,
                    f.x, f.y, f.z, 2, 0.15, 0.15, 0.15, 0.01);
            lv.sendParticles(ParticleTypes.FLAME, f.x, f.y, f.z, 1, 0.05, 0.05, 0.05, 0.01);
        }

        // 3. Check range limit
        if (f.distFlown > f.type.maxRange + 60.0) {
            f.done = true;
            f.outcome = "Fuel exhausted at max BVR range";
            return;
        }

        // 4. BVR SM-6 Missile-on-Missile intercept
        if (targetMissile != null) {
            double md = Math.sqrt((f.x - targetMissile.x) * (f.x - targetMissile.x)
                    + (f.y - targetMissile.y) * (f.y - targetMissile.y)
                    + (f.z - targetMissile.z) * (f.z - targetMissile.z));
            if (md <= 16.0) {
                targetMissile.done = true;
                targetMissile.intercepted = true;
                targetMissile.outcome = "Intercepted BVR by " + f.type.label;
                f.done = true;
                f.impacted = true;
                f.outcome = "Intercepted " + targetMissile.type.label;
                if (ChunkGate.hasBlock(lv, Mth.floor(f.x), Mth.floor(f.z))) {
                    lv.sendParticles(ParticleTypes.EXPLOSION_EMITTER, f.x, f.y, f.z, 1, 0, 0, 0, 0);
                    lv.playSound(null, f.x, f.y, f.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 3.0f, 1.3f);
                }
                return;
            }
            return;
        }

        // 5. Physical handoff when entering loaded target chunk (within 65 blocks of a live ship)
        if (!f.physicalSpawned && f.type != Type.SM_6 && liveTarget instanceof ShipBase ship
                && horiz < 65.0 && horiz > 18.0
                && ChunkGate.hasBlock(lv, Mth.floor(f.x), Mth.floor(f.z))
                && lv.isPositionEntityTicking(BlockPos.containing(f.x, f.y, f.z))
                && lv.isPositionEntityTicking(ship.blockPosition())) {
            Vec3 pos = new Vec3(f.x, f.y, f.z);
            Vec3 dir = new Vec3(f.vx, f.vy, f.vz).normalize();
            ShipMissileEntity phys = ShipMissiles.fire(lv, pos, dir, f.shooterFaction, f.owner, null, ship);
            if (phys != null) {
                f.physicalSpawned = true;
                f.done = true;
                f.impacted = true;
                f.outcome = "Terminal handoff to physical missile on " + BvrRadar.classify(ship).classLabel();
                return;
            }
        }

        // 6. Terminal Impact Resolution (within 14 blocks of target)
        double rem = f.remainingDist();
        if (rem <= 14.0) {
            resolveImpact(lv, f, liveTarget);
        }
    }

    private static void resolveImpact(ServerLevel lv, Flight f, Entity liveTarget) {
        f.done = true;
        f.impacted = true;

        boolean loaded = ChunkGate.hasBlock(lv, Mth.floor(f.targetX), Mth.floor(f.targetZ));
        BlockPos impactPos = BlockPos.containing(f.targetX, f.targetY, f.targetZ);
        boolean protectedZone = loaded && Hooks.protectedArea.is(lv, impactPos);

        if (liveTarget != null && !liveTarget.isRemoved()) {
            if (!protectedZone) {
                if (liveTarget instanceof FleetShip fs) {
                    fs.takeHitAt(f.type.damage, new Vec3(f.targetX, f.targetY, f.targetZ), f.shooterFaction, f.owner);
                } else if (liveTarget instanceof WarShip ws) {
                    ws.takeShellHit(f.type.damage, f.shooterFaction, f.owner);
                } else if (liveTarget instanceof ShipBase sb) {
                    sb.takeShellHit(f.type.damage, f.shooterFaction, f.owner);
                } else if (liveTarget instanceof VehicleBase vb) {
                    vb.hurt(lv.damageSources().explosion(null, null), f.type.damage);
                } else {
                    liveTarget.hurt(lv.damageSources().explosion(null, null), f.type.damage);
                }
            }
            f.outcome = f.type.label + " impacted " + liveTarget.getName().getString();
        } else if (f.targetEntityUuid != null) {
            // Unloaded FleetData ship hit (respects offline protection!)
            FleetData fd = FleetData.get(lv.getServer());
            FleetData.Row row = fd.ships.get(f.targetEntityUuid);
            if (row != null) {
                boolean ownerOnline = row.owner() == null || lv.getServer().getPlayerList().getPlayer(row.owner()) != null;
                if (ownerOnline) {
                    int lossPct = Math.max(12, Math.round(f.type.damage / 6.0f));
                    int newHull = Math.max(10, row.hull() - lossPct);
                    FleetData.Row updated = new FleetData.Row(row.id(), row.cls(), row.owner(), row.company(), row.dim(),
                            row.x(), row.z(), newHull, row.group(), row.order(), row.roe(),
                            row.orderX(), row.orderZ(), row.leaderId(), row.formSlot(), row.crewCount(), row.ammoPct());
                    fd.ships.put(row.id(), updated);
                    fd.setDirty();
                    f.outcome = f.type.label + " BVR hit on unloaded " + row.cls().toUpperCase() + " (hull -> " + newHull + "%)";
                } else {
                    f.outcome = "Target ship is offline-protected";
                }
            } else {
                f.outcome = f.type.label + " impacted target coordinates";
            }
        } else if (f.targetTrackId != 0) {
            AegisNetwork.SyntheticContact sc = AegisNetwork.syntheticByTrackId(f.targetTrackId);
            if (sc != null && sc.alive) {
                sc.hullPct = Math.max(0, sc.hullPct - Math.max(25, Math.round(f.type.damage / 3.0f)));
                if (sc.hullPct <= 0) sc.alive = false;
                f.outcome = f.type.label + " BVR impact on " + sc.classLabel + " (hull " + sc.hullPct + "%)";
            } else {
                f.outcome = f.type.label + " detonated at BVR coordinates";
            }
        } else {
            f.outcome = f.type.label + " impacted target coordinates";
        }

        if (loaded) {
            lv.sendParticles(ParticleTypes.EXPLOSION_EMITTER, f.targetX, f.targetY + 1.0, f.targetZ, 2, 1.5, 1.0, 1.5, 0.0);
            lv.sendParticles(ParticleTypes.FLAME, f.targetX, f.targetY + 1.0, f.targetZ, 28, 2.0, 1.5, 2.0, 0.12);
            lv.playSound(null, f.targetX, f.targetY, f.targetZ, ModSounds.EXPLOSION_BIG.get(), SoundSource.HOSTILE, 5.0f, 0.9f);
            if (!protectedZone && f.type == Type.JASSM_ER) {
                lv.explode(null, null, AirRules.safe(lv, null, liveTarget), f.targetX, f.targetY, f.targetZ, 4.5f, false, Level.ExplosionInteraction.NONE);
            }
        }
    }
}
