/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.groundpatrol;

import net.indcomplex.business.Business;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.economy.Bank;
import net.indcomplex.naval.NavyRules;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Server tick for stationed & patrolling ground vehicles at player facilities, military bases,
 * shipyards, and Aegis Ashore stations.
 * Handles:
 *  - Spawning/linking the physical vehicle entity when the facility chunk is loaded
 *  - Daily crew wage payroll (pauses safely if unpaid — NEVER deletes vehicles!)
 *  - Posture behavior: GUARD_POST, PERIMETER_PATROL, QRF_ESCORT
 *  - ROE targeting: HOLD_FIRE, DEFEND_ONLY, FREE_FIRE (strictly never shoots friends/neutrals/company members!)
 */
public final class PatrolTick {
    private PatrolTick() {}

    public static final String TAG_PATROL_ID = "indc_patrol_id";

    public static void tick(MinecraftServer server) {
        ServerLevel lv = server.overworld();
        if (lv == null) return;
        PatrolData data = PatrolData.get(server);
        if (data.vehicles.isEmpty()) return;

        long day = Bank.day(server);
        boolean payrollSweep = server.getTickCount() % 200 == 25;

        for (PatrolData.StationedVehicle sv : List.copyOf(data.vehicles.values())) {
            if (payrollSweep && day > sv.lastPaidDay) {
                runDailyWage(server, data, sv, day);
            }
            if (!ChunkGate.hasBlock(lv, sv.homePos.getX(), sv.homePos.getZ())) continue;

            Entity ent = ensureEntity(lv, data, sv);
            if (ent == null || ent.isRemoved()) continue;

            // If a player is actively driving this vehicle, let the player drive undisturbed
            if (ent.getControllingPassenger() instanceof Player) continue;

            if (sv.paused) {
                // Safely parked when crew wages are unpaid (never deleted!)
                ent.setDeltaMovement(ent.getDeltaMovement().multiply(0.4, 1.0, 0.4));
                continue;
            }

            if (sv.fireCd > 0) sv.fireCd--;
            PatrolData.VehicleSpec spec = PatrolData.spec(sv.vehicleType);

            Entity target = sv.roe == PatrolData.Roe.HOLD_FIRE ? null : findTarget(lv, sv, ent, spec.range());

            // 2. Movement by Posture (every 4 ticks)
            if (server.getTickCount() % 4 == 0) {
                moveByPosture(lv, sv, ent, target, spec);
            }

            // 3. Engagement obeying ROE
            if (target != null && sv.fireCd <= 0) {
                engage(lv, sv, ent, target, spec);
            }
        }
    }

    /** Charge daily crew wage from company or personal bank; pause safely if unpaid — NEVER delete! */
    public static boolean runDailyWage(MinecraftServer server, PatrolData data, PatrolData.StationedVehicle sv, long day) {
        if (sv.owner == null) return true;
        boolean paid = false;
        ServerPlayer online = server.getPlayerList().getPlayer(sv.owner);
        if (online != null) {
            paid = Bank.charge(online, sv.dailyWage, "Ground vehicle crew wage (" + sv.vehicleType + ")");
        } else {
            net.indcomplex.economy.EconData ed = net.indcomplex.economy.EconData.get(server);
            if (ed.balance(sv.owner) >= sv.dailyWage) {
                ed.add(sv.owner, -sv.dailyWage, "Ground vehicle crew wage (" + sv.vehicleType + ")", day);
                paid = true;
            }
        }
        if (paid) {
            sv.paused = false;
            sv.pauseReason = "";
            sv.lastPaidDay = day;
        } else {
            sv.paused = true;
            sv.pauseReason = "Crew wages unpaid ($" + sv.dailyWage + "/day)";
        }
        data.setDirty();
        return paid;
    }

    /** Spawns or locates the physical ground vehicle entity for this stationed record. */
    public static Entity ensureEntity(ServerLevel lv, PatrolData data, PatrolData.StationedVehicle sv) {
        if (sv.entityUuid != null) {
            Entity existing = lv.getEntity(sv.entityUuid);
            if (existing != null && !existing.isRemoved()) return existing;
        }
        PatrolData.VehicleSpec spec = PatrolData.spec(sv.vehicleType);
        Optional<EntityType<?>> opt = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("indcomplex", spec.id()));
        if (opt.isEmpty()) {
            opt = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("indcomplex", spec.fallbackEntity()));
        }
        if (opt.isEmpty()) return null;
        Entity e = opt.get().create(lv);
        if (e == null) return null;

        int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, sv.homePos.getX(), sv.homePos.getZ());
        e.setPos(sv.homePos.getX() + 0.5, Math.max(sv.homePos.getY(), y) + 0.1, sv.homePos.getZ() + 0.5);
        e.getPersistentData().putString(TAG_PATROL_ID, sv.id);
        if (e instanceof VehicleBase vb) vb.setFaction("player", 0);
        lv.addFreshEntity(e);
        sv.entityUuid = e.getUUID();
        data.setDirty();
        return e;
    }

    public static boolean isValidHostileTarget(ServerLevel lv, PatrolData.StationedVehicle sv, Entity candidate) {
        if (candidate == null || candidate.isRemoved() || !candidate.isAlive()) return false;
        if (candidate.getUUID().equals(sv.entityUuid)) return false;
        if (sv.roe == PatrolData.Roe.HOLD_FIRE) return false;

        // NEVER shoot owner, company members, or friends!
        if (candidate instanceof Player p) {
            if (sv.owner != null && p.getUUID().equals(sv.owner)) return false;
            if (sv.company != null && !sv.company.isEmpty() && Business.isMember(sv.company, p.getUUID())) return false;
            if (sv.owner != null && NavyRules.friend(lv.getServer(), sv.owner, p.getUUID())) return false;
            return false; // never auto-shoot neutral/friendly players
        }
        // NEVER shoot friendly/player vehicles or hired guards
        if (candidate.getPersistentData().contains(TAG_PATROL_ID)) return false;
        if (candidate instanceof VehicleBase vb) {
            String fac = vb.faction();
            if (fac.isEmpty() || "player".equalsIgnoreCase(fac)) return false;
            if ("raider".equalsIgnoreCase(fac) || candidate.getTags().contains("indc_raider")) return true;
            if (sv.roe == PatrolData.Roe.FREE_FIRE && ("ostrand".equalsIgnoreCase(fac) || "ironhaven".equalsIgnoreCase(fac))) {
                return true;
            }
            return false;
        }
        // Hostile raiders or hostile mobs
        if (candidate.getTags().contains("indc_raider")) return true;
        if (candidate instanceof Enemy) {
            if (sv.roe == PatrolData.Roe.FREE_FIRE) return true;
            // DEFEND_ONLY: engage enemies inside or closely approaching the facility perimeter
            double dHome = Math.hypot(candidate.getX() - sv.homePos.getX(), candidate.getZ() - sv.homePos.getZ());
            return dHome <= sv.radius + 14.0;
        }
        return false;
    }

    private static Entity findTarget(ServerLevel lv, PatrolData.StationedVehicle sv, Entity self, int range) {
        AABB box = self.getBoundingBox().inflate(range, 36.0, range);
        Entity best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity e : lv.getEntities(self, box, c -> isValidHostileTarget(lv, sv, c))) {
            double d = self.distanceToSqr(e);
            if (d < bestDist) { bestDist = d; best = e; }
        }
        return best;
    }

    private static void moveByPosture(ServerLevel lv, PatrolData.StationedVehicle sv, Entity ent, Entity target, PatrolData.VehicleSpec spec) {
        double destX = sv.homePos.getX() + 0.5;
        double destZ = sv.homePos.getZ() + 0.5;

        if (sv.posture == PatrolData.Posture.GUARD_POST) {
            // Stay at guard pad; face target if present
            if (target != null) {
                float yaw = (float) (Mth.atan2(target.getZ() - ent.getZ(), target.getX() - ent.getX()) * Mth.RAD_TO_DEG) - 90f;
                ent.setYRot(yaw);
                ent.setYHeadRot(yaw);
            }
            if (Math.hypot(destX - ent.getX(), destZ - ent.getZ()) <= 3.0) return;
        } else if (sv.posture == PatrolData.Posture.PERIMETER_PATROL) {
            // 4-corner perimeter patrol circuit around homePos
            int r = Math.max(8, sv.radius - 3);
            int[][] pts = {{r, 0}, {0, r}, {-r, 0}, {0, -r}};
            int idx = Math.floorMod(sv.waypointIdx, pts.length);
            destX = sv.homePos.getX() + pts[idx][0] + 0.5;
            destZ = sv.homePos.getZ() + pts[idx][1] + 0.5;
            if (Math.hypot(destX - ent.getX(), destZ - ent.getZ()) < 4.5) {
                sv.waypointIdx = (idx + 1) % pts.length;
            }
        } else if (sv.posture == PatrolData.Posture.QRF_ESCORT) {
            if (target != null) {
                // Rapidly close to intercept hostile while staying within 2x facility radius
                double dHome = Math.hypot(target.getX() - sv.homePos.getX(), target.getZ() - sv.homePos.getZ());
                if (dHome <= sv.radius * 2.5) {
                    destX = target.getX();
                    destZ = target.getZ();
                }
            }
        }

        double dx = destX - ent.getX();
        double dz = destZ - ent.getZ();
        double dist = Math.hypot(dx, dz);
        if (dist < 2.5) return;

        double spd = spec.patrolSpeed() * (sv.posture == PatrolData.Posture.QRF_ESCORT && target != null ? 1.35 : 1.0);
        double vx = dx / dist * spd;
        double vz = dz / dist * spd;
        float yaw = (float) (Mth.atan2(vz, vx) * Mth.RAD_TO_DEG) - 90f;
        ent.setYRot(yaw);
        ent.setYHeadRot(yaw);
        ent.setDeltaMovement(vx, ent.getDeltaMovement().y, vz);
    }

    private static void engage(ServerLevel lv, PatrolData.StationedVehicle sv, Entity self, Entity target, PatrolData.VehicleSpec spec) {
        sv.fireCd = spec.fireCdTicks();
        Vec3 from = self.position().add(0, 1.8, 0);
        Vec3 to = target.getBoundingBox().getCenter();
        float yaw = (float) (Mth.atan2(to.z - from.z, to.x - from.x) * Mth.RAD_TO_DEG) - 90f;
        self.setYRot(yaw);
        self.setYHeadRot(yaw);

        if (target instanceof LivingEntity le) {
            le.hurt(lv.damageSources().mobAttack(null), spec.damage());
        } else {
            target.hurt(lv.damageSources().explosion(null, null), spec.damage());
        }

        // Visual muzzle flash & impact
        lv.sendParticles(ParticleTypes.FLAME, from.x, from.y, from.z, 4, 0.2, 0.2, 0.2, 0.02);
        lv.sendParticles(ParticleTypes.CRIT, to.x, to.y, to.z, 6, 0.3, 0.3, 0.3, 0.05);
        lv.playSound(null, from.x, from.y, from.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 1.2f, 1.4f);
    }

    /** Station a vehicle programmatically (used by GUI buy/assign and checks). */
    public static PatrolData.StationedVehicle stationVehicle(
            ServerLevel lv, UUID owner, String company, String vehicleType,
            String facilityId, String facilityName, BlockPos homePos, int radius,
            PatrolData.Posture posture, PatrolData.Roe roe) {
        PatrolData data = PatrolData.get(lv.getServer());
        PatrolData.VehicleSpec spec = PatrolData.spec(vehicleType);
        PatrolData.StationedVehicle sv = new PatrolData.StationedVehicle();
        sv.id = "gp_" + Long.toHexString(System.nanoTime() & 0xFFFFFFFL) + "_" + data.vehicles.size();
        sv.owner = owner;
        sv.company = company == null ? "" : company;
        sv.vehicleType = spec.id();
        sv.facilityId = facilityId;
        sv.facilityName = facilityName;
        sv.homePos = homePos;
        sv.radius = Math.max(12, radius);
        sv.posture = posture;
        sv.roe = roe;
        sv.dailyWage = spec.dailyWage();
        sv.lastPaidDay = Bank.day(lv.getServer());
        data.put(sv);
        if (ChunkGate.hasBlock(lv, homePos.getX(), homePos.getZ())) {
            ensureEntity(lv, data, sv);
        }
        return sv;
    }

    /** Assign a player's already-built vehicle item from inventory to a facility! */
    public static String assignBuiltFromInventory(ServerLevel lv, ServerPlayer sp, String vehicleType,
                                                  String facilityId, String facilityName, BlockPos homePos, int radius) {
        PatrolData.VehicleSpec spec = PatrolData.spec(vehicleType);
        ResourceLocation itemId = ResourceLocation.fromNamespaceAndPath("indcomplex", spec.id());
        var optItem = BuiltInRegistries.ITEM.getOptional(itemId);
        if (optItem.isEmpty()) {
            optItem = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("indcomplex", spec.fallbackEntity()));
        }
        if (optItem.isEmpty()) return "No matching vehicle item found.";
        if (!sp.getAbilities().instabuild) {
            boolean found = false;
            for (int i = 0; i < sp.getInventory().getContainerSize(); i++) {
                var st = sp.getInventory().getItem(i);
                if (st.is(optItem.get()) && st.getCount() > 0) {
                    st.shrink(1);
                    found = true;
                    break;
                }
            }
            if (!found) return "Carry a built " + spec.label() + " item in your inventory (or use Buy & Station).";
        }
        String co = Business.payerOf(sp);
        PatrolData.StationedVehicle sv = stationVehicle(lv, sp.getUUID(), co, spec.id(), facilityId, facilityName,
                homePos, radius, PatrolData.Posture.PERIMETER_PATROL, PatrolData.Roe.DEFEND_ONLY);
        return "Stationed built " + spec.label() + " at " + facilityName + " (ID " + sv.id + ").";
    }
}
