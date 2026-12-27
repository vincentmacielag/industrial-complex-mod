/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.business.Business;
import net.indcomplex.campus.Account;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class SonarOps {
    public static final float THERMAL_DEPTH = 16.0f;
    public static final float THERMAL_PENALTY = 0.62f;
    public static final long SONOBUOY_SUPPLY_FEE = 1400L;

    public static final class SonarContact {
        public final ShipBase ship;
        public final int id;
        public int bearing;       // 0..359 compass deg
        public int range;         // blocks
        public int depth;         // blocks below surface
        public String clsType;    // "SSN", "SSBN", "SURFACE"
        public int signal;        // 0..100
        public int side;
        public String name;
        public boolean viaBuoy;
        public boolean submerged;
        public double x, y, z;

        SonarContact(ShipBase ship) {
            this.ship = ship;
            this.id = ship.getId();
        }
    }

    /** Server-simulated underwater homing torpedo with 3D acoustic guidance and bubble wake. */
    private static final class Torpedo {
        Vec3 pos, dir;
        final double maxSpeed, turnRad;
        final float damage;
        final int targetId;
        final UUID shooter;
        final String faction;
        int life;
        final int maxLife;

        Torpedo(Vec3 pos, Vec3 dir, double maxSpeed, double turnDeg, float damage, int targetId, UUID shooter, String faction, int maxLife) {
            this.pos = pos;
            this.dir = dir.normalize();
            this.maxSpeed = maxSpeed;
            this.turnRad = turnDeg * Mth.DEG_TO_RAD;
            this.damage = damage;
            this.targetId = targetId;
            this.shooter = shooter;
            this.faction = faction;
            this.maxLife = maxLife;
        }
    }

    private final FleetShip s;
    private final Map<Integer, SonarContact> contacts = new HashMap<>();
    private final List<Torpedo> torpedoes = new ArrayList<>();
    public int target = -1;
    private int torpedoCd, buoyCd, activeBuoys;

    SonarOps(FleetShip s) { this.s = s; }

    private ServerLevel lv() { return (ServerLevel) s.level(); }

    /** Acoustic emission of any vessel: baseNoise * (0.65 + 1.15 * speedFrac) * (activeSonar ? 2.8 : 1.0). */
    public static float emission(ShipBase sb) {
        float base = sb instanceof WarShip w ? w.cls().acousticNoise() : 0.78f;
        double maxSpd = Math.max(0.05, sb.maxSpeed());
        double curSpd = sb instanceof FleetShip f ? Math.abs(f.way()) : sb.getDeltaMovement().horizontalDistance();
        float speedFrac = Mth.clamp((float) (curSpd / maxSpd), 0f, 1.2f);
        boolean active = sb instanceof FleetShip f && f.activeSonar();
        return (float) (base * (0.65 + 1.15 * speedFrac) * (active ? 2.8 : 1.0));
    }

    /** Human-readable own noise rating for the Sonar HUD. */
    public static String noiseRating(float e) {
        if (e < 0.20f) return "SILENT";
        if (e < 0.45f) return "QUIET";
        if (e < 0.85f) return "MODERATE";
        return "CAVITATING";
    }

    public int torpedoRange() {
        return s.cls().isUS() ? 540 : s.cls().isEurope() ? 460 : 420;
    }

    public boolean hasActiveTorpedoes() { return !torpedoes.isEmpty(); }
    public boolean isDetected(int entityId) { return contacts.containsKey(entityId); }
    public SonarContact contact(int entityId) { return contacts.get(entityId); }
    public List<SonarContact> allContacts() { return new ArrayList<>(contacts.values()); }
    public int activeBuoys() { return activeBuoys; }

    /** Called every 5 ticks from ShipOps.scan() when ship has ASW gear. */
    void scan() {
        if (!s.cls().hasAsw()) { contacts.clear(); target = -1; activeBuoys = 0; return; }
        ServerLevel l = lv();
        Map<Integer, SonarContact> next = new HashMap<>();
        double ownRange = s.cls().sonarRange() * s.ops.dc.radarFactor();
        boolean active = s.activeSonar();
        if (active) ownRange *= 1.35;
        float myDepth = s.cls().isSub() ? s.subDepth() : 0f;

        // 1. Ship hull / towed-array sonar scan
        double scanBox = Math.max(ownRange * 1.5, 650.0);
        AABB box = new AABB(s.position(), s.position()).inflate(scanBox, 100, scanBox);
        for (ShipBase o : l.getEntitiesOfClass(ShipBase.class, box, x -> x != s && !x.isRemoved() && ShipMissiles.afloat(x))) {
            double dist = Math.hypot(o.getX() - s.getX(), o.getZ() - s.getZ());
            float tDepth = (o instanceof FleetShip f && f.cls().isSub()) ? f.subDepth() : 0f;
            float noise = emission(o);
            double detRange = ownRange * Mth.clamp(0.42f + noise * 0.92f, 0.30f, 1.85f);
            boolean crossLayer = (myDepth < THERMAL_DEPTH) != (tDepth < THERMAL_DEPTH);
            if (active) {
                // Active sonar punches straight through the thermal layer!
                detRange = Math.max(detRange, ownRange * 1.18);
            } else if (crossLayer) {
                detRange *= THERMAL_PENALTY;
            }
            if (dist > detRange) continue;
            int sig = Mth.clamp((int) Math.round((1.0 - dist / (detRange * 1.05)) * 100.0 + (active ? 14 : 0)), 10, 100);
            SonarContact sc = buildContact(o, dist, tDepth, sig, false);
            next.put(sc.id, sc);
        }

        // 2. Friendly deployed Sonobuoys relay (ignores thermal layer!)
        int buoys = 0;
        AABB buoyBox = new AABB(s.position(), s.position()).inflate(1100, 120, 1100);
        for (SonobuoyEntity b : l.getEntitiesOfClass(SonobuoyEntity.class, buoyBox, x -> !x.isRemoved() && x.deployed())) {
            if (!b.isFriendlyTo(l, s)) continue;
            buoys++;
            for (ShipBase o : b.listen(l)) {
                if (o == s) continue;
                double distFromShip = Math.hypot(o.getX() - s.getX(), o.getZ() - s.getZ());
                double distFromBuoy = Math.hypot(o.getX() - b.getX(), o.getZ() - b.getZ());
                float tDepth = (o instanceof FleetShip f && f.cls().isSub()) ? f.subDepth() : 0f;
                int bRange = (o instanceof WarShip w && w.cls().isSub()) ? SonobuoyEntity.LISTEN_RANGE : SonobuoyEntity.SURFACE_LISTEN_RANGE;
                int sig = Mth.clamp((int) Math.round((1.0 - distFromBuoy / (bRange * 1.05)) * 95.0) + 12, 18, 100);
                SonarContact prev = next.get(o.getId());
                if (prev == null || sig > prev.signal) {
                    SonarContact sc = buildContact(o, distFromShip, tDepth, sig, true);
                    next.put(sc.id, sc);
                }
            }
        }
        activeBuoys = buoys;

        contacts.clear();
        contacts.putAll(next);
        if (target >= 0 && !contacts.containsKey(target)) target = -1;
    }

    private SonarContact buildContact(ShipBase o, double dist, float tDepth, int sig, boolean viaBuoy) {
        SonarContact sc = new SonarContact(o);
        double dx = o.getX() - s.getX(), dz = o.getZ() - s.getZ();
        float yaw = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
        sc.bearing = Math.floorMod(Math.round(yaw + 180f), 360);
        sc.range = (int) Math.round(dist);
        sc.depth = Math.max(0, Math.round(tDepth));
        if (o instanceof WarShip w && w.cls().isSub()) {
            sc.clsType = w.cls().isSsbn() ? "SSBN" : "SSN";
        } else {
            sc.clsType = "SURFACE";
        }
        sc.signal = sig;
        sc.side = s.ops.side(o);
        sc.name = contactName(o);
        sc.viaBuoy = viaBuoy;
        sc.submerged = o instanceof FleetShip f && f.submerged();
        sc.x = o.getX();
        sc.y = o.getY();
        sc.z = o.getZ();
        return sc;
    }

    private String contactName(ShipBase o) {
        if (o instanceof FleetShip f) {
            FleetSale.Offer of = FleetSale.offer(f.cls().id);
            String base = of == null ? f.cls().id : of.name();
            return base + (f.owned() ? ", " + NavyRules.name(lv().getServer(), f.owner()) : "");
        }
        if (o instanceof WarShip w && !w.playerShip()) {
            var n = net.indcomplex.factions.Nation.get(w.faction());
            return (n == null ? w.faction() : n.name()) + " " + w.cls().id;
        }
        return o.getType().getDescription().getString();
    }

    /** Server tick: active sonar ping audio + active underwater homing torpedoes. */
    void tick() {
        if (torpedoCd > 0) torpedoCd--;
        if (buoyCd > 0) buoyCd--;
        ServerLevel l = lv();
        if (s.activeSonar() && s.tickCount % 50 == 0 && !s.sinking()) {
            playPing(l);
        }
        if (!torpedoes.isEmpty()) tickTorpedoes(l);
    }

    private void playPing(ServerLevel l) {
        // Crisp two-tone active sonar ping audible aboard & in nearby water
        l.playSound(null, s.getX(), s.getY() + s.cls().draft, s.getZ(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 1.4f, 1.85f);
        for (Entity e : s.getPassengers()) {
            if (e instanceof ServerPlayer sp) {
                sp.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.7f, 1.85f);
            }
        }
    }

    // ---------------------------------------------------------------- player actions
    String setSubDepth(ServerPlayer p, int depthBlocks, boolean blow) {
        if (!s.cls().isSub()) return "Only submarines can dive.";
        int maxD = s.cls().maxDiveDepth();
        float want = blow ? 0f : Mth.clamp(depthBlocks, 0, maxD);
        s.setTargetDepth(want, blow);
        if (blow) {
            lv().playSound(null, s.getX(), s.getY() + s.cls().draft, s.getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, 2.4f, 0.55f);
            lv().playSound(null, s.getX(), s.getY() + s.cls().draft, s.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.NEUTRAL, 1.8f, 0.5f);
            return "EMERGENCY BLOW! Main ballast tanks blowing — surfacing rapidly!";
        }
        lv().playSound(null, s.getX(), s.getY() + s.cls().draft, s.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.NEUTRAL, 1.1f, want > s.subDepth() ? 0.6f : 0.9f);
        if (want <= 0.1f) return "Ordering Surface (0m).";
        if (want <= 7.0f) return "Ordering Periscope Depth (" + Math.round(want) + "m).";
        if (want >= maxD - 1) return "Ordering Deep Quiet (" + Math.round(want) + "m max depth).";
        return "Ordering depth " + Math.round(want) + "m.";
    }

    String toggleActiveSonar(ServerPlayer p) {
        if (!s.cls().hasAsw()) return "No ASW sonar suite installed on this vessel.";
        boolean next = !s.activeSonar();
        s.setActiveSonar(next);
        if (next) {
            playPing(lv());
            return "Active Sonar PING ON — cuts thermal layer (+35% range), but 2.8x noise signature!";
        }
        return "Active Sonar OFF — passive silent listening.";
    }

    String selectTarget(int id) {
        target = contacts.containsKey(id) ? id : -1;
        return "";
    }

    String dropSonobuoy(ServerPlayer p) {
        if (!s.cls().hasAsw()) return "This ship has no ASW sonobuoy launcher.";
        if (buoyCd > 0) return "Sonobuoy tube cycling — wait a moment.";
        if (s.submerged()) return "Surface or come to periscope depth to deploy a surface sonobuoy.";
        ServerLevel l = lv();
        boolean usedItem = false;
        if (!p.getAbilities().instabuild) {
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                ItemStack st = p.getInventory().getItem(i);
                if (st.is(Naval.SONOBUOY_ITEM.get())) {
                    st.shrink(1);
                    usedItem = true;
                    break;
                }
            }
            if (!usedItem) {
                Account a = Account.charge(p, SONOBUOY_SUPPLY_FEE, "ASW Sonobuoy deployment");
                if (a == null) return "Carry a Sonobuoy or have " + FreightJobs.money(SONOBUOY_SUPPLY_FEE) + " (" + Business.payerName(p) + ").";
            }
        }
        buoyCd = 30;
        Vec3 at = DeckPhysics.world(s, s.cls().half + 2.5, s.cls().draft, -s.cls().len * 0.35);
        SonobuoyEntity buoy = Naval.SONOBUOY.get().create(l);
        if (buoy == null) return "Could not deploy sonobuoy.";
        buoy.moveTo(at.x, at.y + 0.5, at.z, s.getYRot(), 0f);
        buoy.configure(s.owner() != null ? s.owner() : p.getUUID(), s.company(), s.faction());
        if (!l.addFreshEntity(buoy)) return "Water astern is blocked.";
        l.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, 1.5f, 1.0f);
        NavalWar.fx(l, ParticleTypes.SPLASH, at.x, at.y + 0.4, at.z, 12, 0.5, 0.2, 0.5, 0.1);
        return usedItem ? "Sonobuoy deployed from inventory (440m ASW array)." : "Sonobuoy deployed (" + FreightJobs.money(SONOBUOY_SUPPLY_FEE) + ", 440m ASW array).";
    }

    String fireTorpedo(ServerPlayer p, boolean sure) {
        if (!s.cls().hasAsw()) return "No torpedo tubes installed on this vessel.";
        if (!ShipOps.on()) return ShipOps.CLOSED;
        if (!s.ops.warned.contains(p.getUUID())) return "Read the battle warning on the Combat tab first.";
        if (torpedoCd > 0) return "Torpedo tubes reloading (" + (torpedoCd / 20 + 1) + "s).";
        SonarContact c = contacts.get(target);
        if (c == null && s.ops.target >= 0) c = contacts.get(s.ops.target);
        if (c == null || c.ship.isRemoved() || !ShipMissiles.afloat(c.ship)) return "Lock a contact on the Sonar scope first.";
        if (c.ship instanceof NpcShip) return "Merchant vessel — protected.";
        if (c.ship instanceof FleetShip fs && fs.offlineProtected()) return "Owner offline — protected.";
        int maxR = torpedoRange();
        if (c.range > maxR) return "Out of torpedo range (max " + maxR + " blocks).";
        if (c.range < 18) return "Target too close for torpedo arming.";
        if ((c.side == ShipOps.FRIEND || c.side == ShipOps.NEUTRAL) && !sure) return "";

        // Consume 1 cannon_shell (BOW magazine) or fallback to 1 ASM missile so players can always reload!
        int ammoType = -1;
        if (s.ops.rounds(ShipOps.BOW) > 0) {
            s.ops.mag[ShipOps.BOW]--;
            ammoType = ShipOps.BOW;
        } else if (s.ops.rounds(ShipOps.ASM) > 0) {
            if (s.cls().isSub()) s.ops.mag[ShipOps.ASM]--;
            else s.setMissiles(s.missiles() - 1);
            ammoType = ShipOps.ASM;
        }
        if (ammoType < 0) return "Out of torpedoes! Load Cannon Shells or Anti-Ship Missiles on the Supply tab.";

        torpedoCd = s.cls().isSub() ? 35 : 45;
        ServerLevel l = lv();
        double surf = s.surfaceAt(s.getX(), s.getZ());
        Vec3 launchPos = DeckPhysics.world(s, (s.getRandom().nextBoolean() ? 1.6 : -1.6), Math.max(1.2, s.cls().draft * 0.55), s.cls().len * 0.48 + 1.5);
        if (!Double.isNaN(surf)) launchPos = new Vec3(launchPos.x, Math.min(launchPos.y, surf - 1.2), launchPos.z);

        Vec3 tgtCenter = torpedoAimPoint(c.ship);
        Vec3 initDir = tgtCenter.subtract(launchPos);
        if (initDir.lengthSqr() < 1e-4) initDir = new Vec3(-Math.sin(s.getYRot() * Mth.DEG_TO_RAD), 0, Math.cos(s.getYRot() * Mth.DEG_TO_RAD));

        double spd = s.cls().isUS() ? 1.05 : s.cls().isEurope() ? 0.95 : 0.85;
        float dmg = s.cls().isUS() ? 145f : s.cls().isEurope() ? 125f : 115f;
        torpedoes.add(new Torpedo(launchPos, initDir, spd, s.cls().isUS() ? 7.5 : 6.0, dmg, c.id, p.getUUID(), s.faction(), 650));

        l.playSound(null, launchPos.x, launchPos.y, launchPos.z, SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.NEUTRAL, 2.2f, 0.7f);
        l.playSound(null, launchPos.x, launchPos.y, launchPos.z, SoundEvents.PISTON_EXTEND, SoundSource.NEUTRAL, 1.4f, 0.5f);
        NavalWar.fx(l, ParticleTypes.BUBBLE_COLUMN_UP, launchPos.x, launchPos.y, launchPos.z, 18, 0.6, 0.4, 0.6, 0.08);
        String name = s.cls().isUS() ? (s.cls().isSub() ? "Mk 48 ADCAP" : "Mk 54") : s.cls().isEurope() ? "MU90" : "UGST";
        return name + " torpedo in the water — homing on " + c.name + "!";
    }

    private static Vec3 torpedoAimPoint(ShipBase target) {
        double up = target instanceof WarShip w ? Math.max(1.5, w.cls().draft * 0.5) : 1.0;
        return target.position().add(0, up, 0);
    }

    private void tickTorpedoes(ServerLevel l) {
        for (Iterator<Torpedo> it = torpedoes.iterator(); it.hasNext(); ) {
            Torpedo torp = it.next();
            if (++torp.life > torp.maxLife) { it.remove(); continue; }
            Entity te = l.getEntity(torp.targetId);
            ShipBase tgt = te instanceof ShipBase sb && !sb.isRemoved() && ShipMissiles.afloat(sb) ? sb : null;
            if (tgt != null) {
                Vec3 aim = torpedoAimPoint(tgt);
                Vec3 want = aim.subtract(torp.pos);
                if (want.lengthSqr() > 1e-4) {
                    want = want.normalize();
                    double ang = Math.acos(Mth.clamp(torp.dir.dot(want), -1.0, 1.0));
                    if (ang <= torp.turnRad) torp.dir = want;
                    else if (ang > 1e-4) torp.dir = torp.dir.scale(Math.sin(ang - torp.turnRad)).add(want.scale(Math.sin(torp.turnRad))).normalize();
                }
            }
            double speed = Math.min(torp.maxSpeed, 0.35 + torp.life * 0.06);
            Vec3 next = torp.pos.add(torp.dir.scale(speed));
            int bx = Mth.floor(next.x), bz = Mth.floor(next.z);
            if (!ChunkGate.hasBlock(l, bx, bz)) { it.remove(); continue; }

            // Keep torpedo underwater (below ocean surface)
            BlockPos bp = BlockPos.containing(next);
            if (!l.getFluidState(bp).is(FluidTags.WATER)) {
                if (l.getBlockState(bp).blocksMotion()) {
                    torpedoBlast(l, torp.pos, false);
                    it.remove();
                    continue;
                }
                // Breached above water: push back down under the surface
                if (l.getFluidState(bp.below()).is(FluidTags.WATER)) {
                    next = new Vec3(next.x, bp.getY() - 0.35, next.z);
                } else if (torp.life > 20) {
                    torpedoBlast(l, torp.pos, false);
                    it.remove();
                    continue;
                }
            }

            // Acoustic bubble wake trail
            if (torp.life % 2 == 0) {
                NavalWar.fx(l, ParticleTypes.BUBBLE_COLUMN_UP, torp.pos.x, torp.pos.y, torp.pos.z, 3, 0.2, 0.15, 0.2, 0.03);
                NavalWar.fx(l, ParticleTypes.BUBBLE_POP, torp.pos.x, torp.pos.y + 0.2, torp.pos.z, 2, 0.25, 0.15, 0.25, 0.02);
                if (l.getFluidState(bp.above(2)).isEmpty()) {
                    NavalWar.fx(l, ParticleTypes.SPLASH, torp.pos.x, bp.getY() + 1.0, torp.pos.z, 3, 0.3, 0.1, 0.3, 0.05);
                }
            }

            // Hit check against target ship (or any hostile ship along the path)
            if (torp.life > 8 && tgt != null) {
                Vec3 local = DeckPhysics.local(tgt, next);
                double halfLen = tgt instanceof WarShip w ? w.cls().len * 0.52 : tgt.halfLength() + 1.5;
                double halfBeam = tgt instanceof WarShip w ? w.cls().half + 2.0 : 3.0;
                double maxY = tgt instanceof WarShip w ? w.cls().deck + 2.5 : 4.0;
                if (Math.abs(local.z) <= halfLen && Math.abs(local.x) <= halfBeam && local.y >= -2.5 && local.y <= maxY) {
                    float dmg = Math.min(torp.damage, tgt.maxHealth() * 0.55f);
                    if (tgt instanceof FleetShip fs) fs.takeHitAt(dmg, next, torp.faction, torp.shooter);
                    else tgt.takeShellHit(dmg, torp.faction, torp.shooter);
                    torpedoBlast(l, next, true);
                    it.remove();
                    continue;
                }
            }
            torp.pos = next;
        }
    }

    private void torpedoBlast(ServerLevel l, Vec3 p, boolean hit) {
        NavalWar.fx(l, ParticleTypes.EXPLOSION_EMITTER, p.x, p.y, p.z, hit ? 2 : 1, 0.8, 0.6, 0.8, 0);
        NavalWar.fx(l, ParticleTypes.BUBBLE_COLUMN_UP, p.x, p.y, p.z, 36, 2.2, 1.5, 2.2, 0.18);
        // Water geyser plume shooting up to the ocean surface
        double surf = s.surfaceAt(p.x, p.z);
        double gy = Double.isNaN(surf) ? p.y + 2.0 : surf;
        for (int h = 0; h < (hit ? 10 : 5); h++) {
            NavalWar.fx(l, ParticleTypes.SPLASH, p.x, gy + h * 1.1, p.z, 14, 1.1, 0.3, 1.1, 0.22);
        }
        NavalWar.fx(l, ParticleTypes.CLOUD, p.x, gy + 2.5, p.z, 18, 1.4, 1.0, 1.4, 0.06);
        l.playSound(null, p.x, gy, p.z, ModSounds.EXPLOSION_BIG.get(), SoundSource.HOSTILE, hit ? 5.0f : 2.5f, 0.65f);
    }

    // ---------------------------------------------------------------- UI state packet
    void writeState(ServerPlayer p, CompoundTag out) {
        CompoundTag t = new CompoundTag();
        boolean isSub = s.cls().isSub();
        t.putBoolean("asw", s.cls().hasAsw());
        t.putBoolean("sub", isSub);
        t.putBoolean("ssbn", s.cls().isSsbn());
        t.putFloat("dep", isSub ? s.subDepth() : 0f);
        t.putFloat("tdep", isSub ? s.targetDepth() : 0f);
        t.putInt("maxDep", s.cls().maxDiveDepth());
        t.putFloat("clear", isSub ? s.seabedClearance() : s.ops.depth());
        t.putBoolean("act", s.activeSonar());
        float noise = emission(s);
        t.putFloat("noise", noise);
        t.putString("noiseLbl", noiseRating(noise));
        t.putInt("range", s.cls().sonarRange());
        t.putInt("torpRng", torpedoRange());
        t.putInt("torpAmmo", s.ops.rounds(ShipOps.BOW));
        t.putInt("torpAlt", s.ops.rounds(ShipOps.ASM));
        t.putInt("torpCd", torpedoCd);
        t.putInt("buoys", activeBuoys);
        int invBuoys = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (st.is(Naval.SONOBUOY_ITEM.get())) invBuoys += st.getCount();
        }
        t.putInt("invBuoys", invBuoys);
        t.putInt("tgt", target);
        t.putInt("liveTorp", torpedoes.size());
        t.putBoolean("warn", !s.ops.warned.contains(p.getUUID()));

        ListTag list = new ListTag();
        List<SonarContact> sorted = new ArrayList<>(contacts.values());
        sorted.sort(Comparator.comparingInt(c -> c.range));
        for (SonarContact c : sorted) {
            if (list.size() >= 32) break;
            CompoundTag q = new CompoundTag();
            q.putInt("id", c.id);
            q.putInt("b", c.bearing);
            q.putInt("r", c.range);
            q.putInt("d", c.depth);
            q.putString("cls", c.clsType);
            q.putInt("sig", c.signal);
            q.putByte("s", (byte) c.side);
            q.putString("n", c.name);
            q.putBoolean("buoy", c.viaBuoy);
            q.putBoolean("sub", c.submerged);
            list.add(q);
        }
        t.put("con", list);
        out.put("sonar", t);
    }
}
