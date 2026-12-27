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
import net.indcomplex.factions.Soldier;
import net.indcomplex.naval.NavyRules;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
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
        if (server.getTickCount() % 40 == 7) {
            sweepOrphans(lv, data);
        }
        if (data.vehicles.isEmpty()) return;

        long day = Bank.day(server);
        boolean payrollSweep = server.getTickCount() % 200 == 25;

        for (PatrolData.StationedVehicle sv : List.copyOf(data.vehicles.values())) {
            if (payrollSweep && day > sv.lastPaidDay) {
                runDailyWage(server, data, sv, day);
            }
            if (!ChunkGate.hasBlock(lv, sv.homePos.getX(), sv.homePos.getZ())) continue;
            if (!lv.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(sv.homePos))) continue;

            Entity ent = ensureEntity(lv, data, sv);
            if (ent == null || ent.isRemoved()) continue;
            BlockPos nowPos = ent.blockPosition();
            if (sv.lastPos == null || sv.lastPos.distSqr(nowPos) > 16) {
                sv.lastPos = nowPos;
            }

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

            // Periodic roof/stuck rescue (catches vehicles previously spawned on building roofs or wedged in walls)
            if (server.getTickCount() % 60 == 15) {
                rescueIfOnRoofOrWedged(lv, data, sv, ent);
            }

            // 2. Movement by Posture (every tick so LandVehicle ground drag does not stall patrol driving)
            moveByPosture(lv, sv, ent, target, spec);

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

    /** Finds a clean open ground spot right at or within maxR blocks of target (used for pinned "Post Here" spots). */
    public static BlockPos findNearSpot(ServerLevel lv, BlockPos target, int maxR) {
        int ty = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, target.getX(), target.getZ());
        BlockPos exact = new BlockPos(target.getX(), Math.min(target.getY(), ty), target.getZ());
        if (isClearGroundPad(lv, exact)) return exact;
        BlockPos surface = new BlockPos(target.getX(), ty, target.getZ());
        if (isClearGroundPad(lv, surface)) return surface;
        for (int r = 1; r <= maxR; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) continue;
                    int x = target.getX() + dx, z = target.getZ() + dz;
                    if (!ChunkGate.hasBlock(lv, x, z)) continue;
                    int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    BlockPos p = new BlockPos(x, y, z);
                    if (Math.abs(y - target.getY()) <= 3 && isClearGroundPad(lv, p)) return p;
                }
            }
        }
        return findGroundPad(lv, target, Math.max(8, maxR));
    }

    /**
     * Finds a clean ground-level perimeter pad outside any building roof around center.
     * Samples rings around the perimeter and prefers the lowest open solid terrain (never a roof!).
     */
    public static BlockPos findGroundPad(ServerLevel lv, BlockPos center, int radius) {
        int rMin = Math.max(8, radius - 2);
        int rMax = Math.max(rMin + 6, radius + 8);
        BlockPos best = null;
        int bestY = Integer.MAX_VALUE;
        for (int r = rMin; r <= rMax; r += 3) {
            for (int i = 0; i < 16; i++) {
                double ang = (Math.PI * 2.0 * i) / 16.0;
                int x = center.getX() + (int) Math.round(Math.cos(ang) * r);
                int z = center.getZ() + (int) Math.round(Math.sin(ang) * r);
                if (!ChunkGate.hasBlock(lv, x, z)) continue;
                int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                if (y <= lv.getMinBuildHeight() + 4) continue;
                BlockPos p = new BlockPos(x, y, z);
                if (!isClearGroundPad(lv, p)) continue;
                if (y < bestY) {
                    bestY = y;
                    best = p;
                }
            }
        }
        if (best != null) return best;
        int cy = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, center.getX(), center.getZ());
        return new BlockPos(center.getX(), cy, center.getZ());
    }

    private static BlockPos anchorPad(ServerLevel lv, PatrolData.StationedVehicle sv) {
        return sv.pinnedPost ? findNearSpot(lv, sv.homePos, 5) : findGroundPad(lv, sv.homePos, sv.radius);
    }

    private static boolean isClearGroundPad(ServerLevel lv, BlockPos p) {
        if (!lv.getFluidState(p).isEmpty() || !lv.getFluidState(p.below()).isEmpty()) return false;
        BlockState below = lv.getBlockState(p.below());
        if (!Block.isFaceFull(below.getCollisionShape(lv, p.below()), Direction.UP)) return false;
        // Require a 3x3 clear air footprint 2 blocks high so the armored vehicle does not clip walls/pillars
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 0; dy <= 2; dy++) {
                    BlockPos q = p.offset(dx, dy, dz);
                    if (!lv.getBlockState(q).getCollisionShape(lv, q).isEmpty()) return false;
                }
            }
        }
        return true;
    }

    private static void applyModel(Entity e, PatrolData.VehicleSpec spec) {
        if (e instanceof VehicleBase vb) {
            vb.setFaction("player", 0);
            if (!spec.id().equals(spec.fallbackEntity()) && !spec.id().equals(vb.modelId())) {
                vb.setModelId(spec.id());
                vb.addTag("indc_ground:" + spec.id());
            }
        }
    }

    private static void rescueIfOnRoofOrWedged(ServerLevel lv, PatrolData data, PatrolData.StationedVehicle sv, Entity ent) {
        BlockPos pad = anchorPad(lv, sv);
        boolean onRoof = ent.getY() > pad.getY() + 3.5;
        boolean wedged = !lv.noCollision(ent, ent.getBoundingBox().deflate(0.15));
        if (onRoof || wedged) {
            ent.teleportTo(pad.getX() + 0.5, pad.getY() + 0.1, pad.getZ() + 0.5);
            ent.setDeltaMovement(Vec3.ZERO);
            if (sv.homePos.getY() > pad.getY() + 3) {
                sv.homePos = new BlockPos(sv.homePos.getX(), pad.getY(), sv.homePos.getZ());
                data.setDirty();
            }
        }
    }

    /** Automatically removes recalled or orphaned duplicate patrol vehicles so clones can never accumulate. */
    private static void sweepOrphans(ServerLevel lv, PatrolData data) {
        List<Entity> toDiscard = new java.util.ArrayList<>();
        for (Entity e : lv.getAllEntities()) {
            if (e.isRemoved() || !e.getPersistentData().contains(TAG_PATROL_ID)) continue;
            String pid = e.getPersistentData().getString(TAG_PATROL_ID);
            if (pid.isEmpty()) continue;
            PatrolData.StationedVehicle sv = data.vehicles.get(pid);
            if (sv == null) {
                toDiscard.add(e);
            } else if (sv.entityUuid != null && !e.getUUID().equals(sv.entityUuid)) {
                toDiscard.add(e);
            }
        }
        for (Entity e : toDiscard) e.discard();
    }

    /** Immediately relocates a stationed vehicle's live entity (or spawns it) to its updated post/building pad. */
    public static void relocateNow(ServerLevel lv, PatrolData data, PatrolData.StationedVehicle sv) {
        if (!ChunkGate.hasBlock(lv, sv.homePos.getX(), sv.homePos.getZ())) return;
        // If the previous entity lives in another chunk, try to locate & discard/teleport it instead of leaving a ghost clone!
        if (sv.entityUuid != null && lv.getEntity(sv.entityUuid) == null && sv.lastPos != null) {
            lv.getChunk(sv.lastPos.getX() >> 4, sv.lastPos.getZ() >> 4);
        }
        BlockPos pad = anchorPad(lv, sv);
        Entity ent = ensureEntity(lv, data, sv, true);
        if (ent != null && !ent.isRemoved()) {
            ent.teleportTo(pad.getX() + 0.5, pad.getY() + 0.1, pad.getZ() + 0.5);
            ent.setDeltaMovement(Vec3.ZERO);
            sv.lastPos = pad;
            data.setDirty();
        }
    }

    /** Spawns or locates the physical ground vehicle entity for this stationed record. */
    public static Entity ensureEntity(ServerLevel lv, PatrolData data, PatrolData.StationedVehicle sv) {
        return ensureEntity(lv, data, sv, false);
    }

    public static Entity ensureEntity(ServerLevel lv, PatrolData data, PatrolData.StationedVehicle sv, boolean allowRespawnIfMoved) {
        PatrolData.VehicleSpec spec = PatrolData.spec(sv.vehicleType);
        if (sv.entityUuid != null) {
            Entity existing = lv.getEntity(sv.entityUuid);
            if (existing != null && !existing.isRemoved()) {
                applyModel(existing, spec);
                return existing;
            }
        }
        // Before ever spawning a new entity, check if a loaded entity already carries this patrol ID
        Entity tagged = null;
        List<Entity> extras = new java.util.ArrayList<>();
        for (Entity e : lv.getAllEntities()) {
            if (e.isRemoved()) continue;
            if (sv.id.equals(e.getPersistentData().getString(TAG_PATROL_ID))) {
                if (tagged == null) tagged = e;
                else extras.add(e);
            }
        }
        for (Entity dup : extras) dup.discard();
        if (tagged != null) {
            sv.entityUuid = tagged.getUUID();
            sv.lastPos = tagged.blockPosition();
            applyModel(tagged, spec);
            data.setDirty();
            return tagged;
        }
        // If this vehicle already existed and its last known chunk is simply unloaded (e.g. patrolled across chunk edge), do NOT clone it!
        if (!allowRespawnIfMoved && sv.entityUuid != null && sv.lastPos != null
                && !lv.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(sv.lastPos))) {
            return null;
        }
        // Also wait until entities in the home chunk are loaded before spawning
        if (!allowRespawnIfMoved && !lv.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(sv.homePos))) {
            return null;
        }
        Optional<EntityType<?>> opt = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("indcomplex", spec.id()));
        if (opt.isEmpty()) {
            opt = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("indcomplex", spec.fallbackEntity()));
        }
        if (opt.isEmpty()) return null;
        Entity e = opt.get().create(lv);
        if (e == null) return null;

        BlockPos pad = anchorPad(lv, sv);
        e.setPos(pad.getX() + 0.5, pad.getY() + 0.1, pad.getZ() + 0.5);
        e.getPersistentData().putString(TAG_PATROL_ID, sv.id);
        applyModel(e, spec);
        lv.addFreshEntity(e);
        sv.entityUuid = e.getUUID();
        sv.lastPos = pad;
        if (sv.homePos.getY() > pad.getY() + 3) {
            sv.homePos = new BlockPos(sv.homePos.getX(), pad.getY(), sv.homePos.getZ());
        }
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
        // Hostile raiders (crime families + enemy nation raids) or hostile mobs
        if (candidate.getTags().contains("indc_raider")) return true;
        if (candidate instanceof Soldier sol && sol.raider()) return true;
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
            // Stay parked right at the pinned spot or ground-level guard pad; face target if present
            BlockPos pad = anchorPad(lv, sv);
            destX = pad.getX() + 0.5;
            destZ = pad.getZ() + 0.5;
            if (target != null) {
                float yaw = (float) (Mth.atan2(target.getZ() - ent.getZ(), target.getX() - ent.getX()) * Mth.RAD_TO_DEG) - 90f;
                ent.setYRot(yaw);
                ent.setYHeadRot(yaw);
            }
            if (Math.hypot(destX - ent.getX(), destZ - ent.getZ()) <= (sv.pinnedPost ? 2.5 : 4.0)) {
                ent.setDeltaMovement(ent.getDeltaMovement().multiply(0.3, 1.0, 0.3));
                return;
            }
        } else if (sv.posture == PatrolData.Posture.PERIMETER_PATROL) {
            // 8-point tight perimeter circuit around pinned spot or specific building/facility
            int r = sv.pinnedPost ? Math.max(8, Math.min(18, sv.radius)) : Math.max(12, sv.radius + 3);
            int d = (int) Math.round(r * 0.707);
            int[][] pts = {{r, 0}, {d, d}, {0, r}, {-d, d}, {-r, 0}, {-d, -d}, {0, -r}, {d, -d}};
            int idx = Math.floorMod(sv.waypointIdx, pts.length);
            destX = sv.homePos.getX() + pts[idx][0] + 0.5;
            destZ = sv.homePos.getZ() + pts[idx][1] + 0.5;
            double dWp = Math.hypot(destX - ent.getX(), destZ - ent.getZ());
            if (dWp < 5.0 || (ent.horizontalCollision && lv.getServer().getTickCount() % 30 == 0)) {
                sv.waypointIdx = (idx + 1) % pts.length;
                idx = sv.waypointIdx;
                destX = sv.homePos.getX() + pts[idx][0] + 0.5;
                destZ = sv.homePos.getZ() + pts[idx][1] + 0.5;
            }
        } else if (sv.posture == PatrolData.Posture.QRF_ESCORT) {
            if (target != null) {
                // Rapidly close to intercept hostile while staying within 2.5x facility radius
                double dHome = Math.hypot(target.getX() - sv.homePos.getX(), target.getZ() - sv.homePos.getZ());
                if (dHome <= Math.max(40, sv.radius * 2.5)) {
                    destX = target.getX();
                    destZ = target.getZ();
                } else {
                    BlockPos pad = anchorPad(lv, sv);
                    destX = pad.getX() + 0.5;
                    destZ = pad.getZ() + 0.5;
                }
            } else {
                BlockPos pad = anchorPad(lv, sv);
                destX = pad.getX() + 0.5;
                destZ = pad.getZ() + 0.5;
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
        return stationVehicle(lv, owner, company, vehicleType, facilityId, facilityName, homePos, radius, posture, roe, false);
    }

    public static PatrolData.StationedVehicle stationVehicle(
            ServerLevel lv, UUID owner, String company, String vehicleType,
            String facilityId, String facilityName, BlockPos homePos, int radius,
            PatrolData.Posture posture, PatrolData.Roe roe, boolean pinnedPost) {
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
        sv.radius = Math.max(8, radius);
        sv.pinnedPost = pinnedPost;
        sv.posture = posture;
        sv.roe = roe;
        sv.dailyWage = spec.dailyWage();
        sv.lastPaidDay = Bank.day(lv.getServer());
        data.put(sv);
        if (ChunkGate.hasBlock(lv, homePos.getX(), homePos.getZ())) {
            ensureEntity(lv, data, sv, true);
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
