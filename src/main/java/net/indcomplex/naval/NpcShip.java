/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.core.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;

import java.util.*;

/**
 * Bluewater Shipping container ship: sails in to a port berth on a schedule, docks for ~3 minutes (cranes load it),
 * reverses out and sails away. Crew and guards ride along and are never hostile on their own. The hold can be forced open
 * (Rust-style: alarm goes off, you stay close for 5 s) for one loot roll per ship. Nothing can damage or steal the ship itself.
 */
public class NpcShip extends ShipBase {
    public static final int ARRIVE = 0, MOOR = 1, DOCKED = 2, UNMOOR = 3, DEPART = 4;
    public static final int DOCK_TICKS = 3600;

    /** True 1:1 metre DCS container ship (100m x 16m, draft 3.0m, deck 6.3m). */
    public static final double KW = 1.0, KL = 1.0, DRAFT = 3.0;
    private static final EntityDataAccessor<Integer> GANG = SynchedEntityData.defineId(NpcShip.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> LOOTED = SynchedEntityData.defineId(NpcShip.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Long> IN_DOORS = SynchedEntityData.defineId(NpcShip.class, EntityDataSerializers.LONG);
    public final net.indcomplex.naval.inside.Inside inside = new net.indcomplex.naval.inside.Inside(this);
    @Override public net.indcomplex.naval.inside.Inside inside() { return inside; }
    @Override public long inDoors() { return entityData.get(IN_DOORS); }
    @Override public void inDoors(long bits) { entityData.set(IN_DOORS, bits); }
    public static final String[] PHASE_NAME = {"ARRIVE", "MOOR", "DOCKED", "UNMOOR", "DEPART"};
    /** admin: ticks a ship stays docked (default {@link #DOCK_TICKS}); set with /naval ship docktime */
    public static volatile int dockTicksOverride = -1;
    public int phase = ARRIVE;
    private int timer;
    private int life;
    private double dockX, dockZ;
    private int seaDir = 1;        // Direction 2D data value (direction from the port out to sea)
    private boolean looted;
    private ShipGeo geoCache; private int geoKey = Integer.MIN_VALUE;
    private boolean crewSpawned;
    private final Map<UUID, Integer> forcing = new HashMap<>();

    public NpcShip(EntityType<? extends NpcShip> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.blocksBuilding = false;
    }

    /** Set up a visit to a port: ship starts out at sea, sails in along the coast and lays alongside the quay (heading +lateral). */
    public void setVisit(Vec3 berth, Direction sea) {
        dockX = berth.x; dockZ = berth.z; seaDir = sea.get2DDataValue();
        Vec3 start = berth.add(sea.getStepX() * 70.0, 0, sea.getStepZ() * 70.0).add(-lat().getStepX() * 120.0, 0, -lat().getStepZ() * 120.0);
        setPos(start.x, berth.y, start.z);
        setYRot(dockYaw());
        yRotO = getYRot();
        phase = ARRIVE; pathT = 0;
        LOG.info("NPCSHIP #{} dispatched: sailing in to berth ({}, {}) from {}", getId(), Mth.floor(dockX), Mth.floor(dockZ), sea());
    }
    public Direction lat() { return sea().getClockWise(); }
    private float dockYaw() { Direction l = lat(); return (float) (Mth.atan2(-l.getStepX(), l.getStepZ()) * Mth.RAD_TO_DEG); }
    public Direction sea() { return Direction.from2DDataValue(seaDir); }
    public Vec3 dockVec() { return new Vec3(dockX, getY(), dockZ); }
    /** Test/dev: start already moored. */
    public void setDocked(Vec3 berth, Direction sea, int ticks) {
        dockX = berth.x; dockZ = berth.z; seaDir = sea.get2DDataValue();
        setPos(berth.x, berth.y, berth.z); setYRot(dockYaw()); yRotO = getYRot();
        phase = DOCKED; timer = dockTicksOverride > 0 ? dockTicksOverride : ticks; crewSpawned = false;
        entityData.set(GANG, gangSideFor());
        LOG.info("NPCSHIP #{} spawned already DOCKED for {} ticks at ({}, {})", getId(), timer, Mth.floor(dockX), Mth.floor(dockZ));
    }
    /** admin: change the remaining dock time of this visit */
    public void setDockTimer(int ticks) { timer = ticks; LOG.info("NPCSHIP #{} dock timer set to {} ticks (phase {})", getId(), ticks, PHASE_NAME[phase]); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { super.defineSynchedData(b); b.define(GANG, 0).define(LOOTED, false).define(IN_DOORS, 0L); }
    @Override protected int partPool() { return 48; }
    @Override public ShipGeo geo() {
        int key = getId() * 2 + (looted() ? 1 : 0);
        if (geoCache == null || geoKey != key) { geoCache = ShipGeo.npc(getId(), looted()); geoKey = key; }
        return geoCache;
    }
    @Override public int gangSide() { return entityData.get(GANG); }
    @Override public float gangTop() { return ShipGeo.NPC_DECK; }
    @Override public float quayTop() { return (float) (DRAFT + 1.0); }
    private void setPhase(int p) {
        if (p == phase) return;
        LOG.info("NPCSHIP #{} phase {} -> {} at ({}, {}) t={}", getId(), PHASE_NAME[phase], PHASE_NAME[p], Mth.floor(getX()), Mth.floor(getZ()), life);
        phase = p;
        if (!level().isClientSide) entityData.set(GANG, p == DOCKED ? gangSideFor() : 0);
    }
    private int gangSideFor() {
        double r = dockYaw() * Mth.DEG_TO_RAD;
        double lx = Math.cos(r), lz = Math.sin(r);
        Direction s = sea();
        return (lx * -s.getStepX() + lz * -s.getStepZ()) >= 0 ? 1 : -1;
    }
    @Override protected net.minecraft.network.chat.Component getTypeName() { return Component.translatableWithFallback("entity.indcomplex.container_ship", "Bluewater Container Ship"); }
    public boolean isDocked() { return phase == DOCKED; }
    public int dockProgressTicks() { return phase == DOCKED ? DOCK_TICKS - timer : 0; }

    // ---------------------------------------------------------------- tuning
    @Override public float maxHealth() { return 1000; }
    @Override public double maxSpeed() { return 0.34; }
    @Override public double accel() { return 0.004; }
    @Override public double turnRate() { return 0.9; }
    @Override protected double draft() { return DRAFT; }
    @Override public int maxSeats() { return 6; }
    @Override protected double halfLength() { return 50.0; }
    @Override public float hornPitch() { return 0.5f; }
    @Override public Item shipItem() { return Naval.MARINE_ENGINE.get(); }
    @Override protected int wreckPlates() { return 0; }
    @Override protected Vec3 seatOffset(int i) {
        // deck 6.3 up (model 2.25 x 2.8); forecastle pair, deck walkway pair, bridge-front pair
        switch (i) {
            case 0: return new Vec3(4.0, 6.9, 41.0);
            case 1: return new Vec3(-4.0, 6.9, 41.0);
            case 2: return new Vec3(6.9, 6.9, 5.0);
            case 3: return new Vec3(-6.9, 6.9, 5.0);
            case 4: return new Vec3(2.0, 6.9, -29.5);
            default: return new Vec3(-2.0, 6.9, -29.5);
        }
    }
    @Override public LivingEntity getControllingPassenger() { return null; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canBeCollidedWith() { return false; }
    @Override public boolean isInvulnerableTo(DamageSource s) { return true; }
    @Override protected boolean canAddPassenger(Entity p) { return !(p instanceof Player) && getPassengers().size() < maxSeats(); }
    @Override public net.minecraft.world.phys.AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(62, 24, 62); }

    // ---------------------------------------------------------------- save
    @Override protected void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putInt("Phase", phase); t.putDouble("PathT", pathT); t.putInt("Timer", timer); t.putInt("Life", life); t.putDouble("DockX", dockX); t.putDouble("DockZ", dockZ);
        t.putInt("Sea", seaDir); t.putBoolean("Looted", looted); t.putBoolean("Crew", crewSpawned);
        inside.save(t);
    }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        phase = t.getInt("Phase"); pathT = t.getDouble("PathT"); timer = t.getInt("Timer"); life = t.getInt("Life"); dockX = t.getDouble("DockX"); dockZ = t.getDouble("DockZ");
        seaDir = t.getInt("Sea"); looted = t.getBoolean("Looted"); crewSpawned = t.getBoolean("Crew");
        entityData.set(LOOTED, looted); entityData.set(GANG, phase == DOCKED ? gangSideFor() : 0);
        inside.load(t);
    }
    @Override public void tick() {
        super.tick();
        inside.tick();
    }

    // ---------------------------------------------------------------- the visit
    private double steerTo(double tx, double tz) {
        double dx = tx - getX(), dz = tz - getZ();
        float want = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
        float diff = Mth.wrapDegrees(want - getYRot());
        return -Mth.clamp(diff / 6.0, -1, 1);
    }

    private double holdY = Double.NaN;
    private double pathT = 0;
    @Override protected double targetY() {
        double d = super.targetY();
        if (!Double.isNaN(d)) { holdY = d; return d; }
        if (!level().isClientSide && tickCount % 20 == 1) {
            StringBuilder sb = new StringBuilder();
            for (int dy = -6; dy <= 4; dy++) { BlockPos q = BlockPos.containing(getX(), getY() + dy, getZ()); sb.append(dy).append(':').append(level().getBlockState(q).getBlock().getDescriptionId().replace("block.minecraft.", "")).append(' '); }
            LOG.debug("NPCSHIP no water under hull at {} {}: {}", getX(), getZ(), sb);
        }
        if (Double.isNaN(holdY)) holdY = getY();
        return holdY;
    }
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("NpcShip");
    @Override public void remove(Entity.RemovalReason r) {
        if (!level().isClientSide) { LOG.debug("NPCSHIP remove reason={} phase={} life={} pos={} y={}", r, phase, life, position(), getY(), new Throwable()); }
        super.remove(r);
    }
    @Override protected void drive(float fwd, float steer) {
        if (level().isClientSide) return;
        life++;
        if (life % 40 == 1) LOG.debug("NPCSHIP t={} phase={} pos={} yaw={} dv={}", life, phase, position(), getYRot(), getDeltaMovement());
        Direction sea = sea();
        double sx = sea.getStepX(), sz = sea.getStepZ();
        if (!crewSpawned && level() instanceof ServerLevel sl) { crewSpawned = true; spawnCrew(sl); }
        Direction lat = lat();
        double lx = lat.getStepX(), lz = lat.getStepZ();
        switch (phase) {
            case ARRIVE: {
                // scripted S-curve kept well seaward of coastal peninsulas
                double[] S = {92, -130}, P1 = {88, -58}, P2 = {18, -82}, E = {2, -45};
                double tt = pathT;
                double sp = 0.34 * (tt > 0.75 ? Mth.clamp((1 - tt) * 4, 0.35, 1) : 1);
                pathT = Math.min(1.0, pathT + sp / 160.0);
                double u = 1 - pathT;
                double ps = u*u*u*S[0] + 3*u*u*pathT*P1[0] + 3*u*pathT*pathT*P2[0] + pathT*pathT*pathT*E[0];
                double pl = u*u*u*S[1] + 3*u*u*pathT*P1[1] + 3*u*pathT*pathT*P2[1] + pathT*pathT*pathT*E[1];
                double ds = 3*u*u*(P1[0]-S[0]) + 6*u*pathT*(P2[0]-P1[0]) + 3*pathT*pathT*(E[0]-P2[0]);
                double dl = 3*u*u*(P1[1]-S[1]) + 6*u*pathT*(P2[1]-P1[1]) + 3*pathT*pathT*(E[1]-P2[1]);
                double wx = dockX + sx * ps + lx * pl, wz = dockZ + sz * ps + lz * pl;
                double vx = sx * ds + lx * dl, vz = sz * ds + lz * dl;
                setYRot((float) (Mth.atan2(-vx, vz) * Mth.RAD_TO_DEG));
                setDeltaMovement(wx - getX(), waterDy(), wz - getZ());
                turnVis = 0;
                if (pathT >= 1.0) setPhase(MOOR);
                break;
            }
            case MOOR: {
                Vec3 d = new Vec3(dockX - getX(), 0, dockZ - getZ());
                double len = d.length();
                float dockYaw = dockYaw();
                setYRot(getYRot() + Mth.clamp(Mth.wrapDegrees(dockYaw - getYRot()), -0.5f, 0.5f));
                double sp = Mth.clamp(len * 0.03, 0.03, 0.22);
                Vec3 step = len < 0.05 ? Vec3.ZERO : d.scale(sp / len);
                setDeltaMovement(step.x, waterDy(), step.z);
                if (len < 0.15) { setYRot(dockYaw); setPhase(DOCKED); timer = dockTicksOverride > 0 ? dockTicksOverride : DOCK_TICKS; setDeltaMovement(0, 0, 0); LOG.info("NPCSHIP #{} moored; cranes unload, dock timer {} ticks", getId(), timer); }
                break;
            }
            case DOCKED: {
                setDeltaMovement(0, waterDy(), 0);
                if (tickCount % 100 == 1) ensureRig();
                if (getTags().contains("fastdock") && timer > 200) timer = 200;
                if (--timer <= 0) { setPhase(UNMOOR); depart(); }
                tickForcing();
                break;
            }
            case UNMOOR: {
                double dist = Math.hypot(getX() - dockX, getZ() - dockZ);
                setDeltaMovement(lx * 0.24 + sx * 0.18, waterDy(), lz * 0.24 + sz * 0.18);
                if (dist > 70) setPhase(DEPART);
                tickForcing();
                break;
            }
            default: {
                double wx = dockX + lx * 160 + sx * 500, wz = dockZ + lz * 160 + sz * 500;
                super.drive(1f, (float) steerTo(wx, wz));
                tickForcing();
                if (Math.hypot(getX() - dockX, getZ() - dockZ) > 260 || life > 40000) goneForGood();
            }
        }
        if (life > 60000) goneForGood();
    }
    private double waterDy() {
        double t = targetY();
        return Double.isNaN(t) ? 0 : Mth.clamp((t - getY()) * 0.4, -0.2, 0.2);
    }

    private void ensureRig() {
        if (!(level() instanceof ServerLevel sl)) return;
        NavalData.Port p = NavalData.get(sl).nearest(BlockPos.containing(dockX, getY(), dockZ), 90);
        if (p == null || !p.hasLayout()) return;
        for (int cv : new int[]{PortBuilder.CRANE_A, PortBuilder.CRANE_B}) {
            Vec3 base = PortBuilder.craneBase(p.origin, p.dir, cv, p.deckY);
            if (!sl.getEntitiesOfClass(CraneRig.class, new net.minecraft.world.phys.AABB(base, base).inflate(5)).isEmpty()) continue;
            CraneRig r = Naval.CRANE_RIG.get().create(sl);
            if (r == null) continue;
            r.moveTo(base.x, base.y, base.z, p.dir.toYRot(), 0);
            sl.addFreshEntity(r);
        }
    }

    private void goneForGood() {
        LOG.info("NPCSHIP #{} left the area ({} blocks from berth) and despawned, life={}", getId(), Mth.floor(Math.hypot(getX() - dockX, getZ() - dockZ)), life);
        clearCrew();
        for (Entity e : new ArrayList<>(getPassengers())) { e.stopRiding(); if (!(e instanceof Player)) e.discard(); }
        discard();
    }

    /** The ship is leaving: tell the economy so export contracts at this dock pay out. */
    private void depart() {
        if (!(level() instanceof ServerLevel sl)) return;
        BlockPos dock = BlockPos.containing(dockX, getY(), dockZ);
        NavalData.Port p = NavalData.get(sl).nearest(dock, 60);
        BlockPos at = p != null && p.hasLayout() ? p.dockBlock() : dock;
        sl.playSound(null, getX(), getY(), getZ(), net.indcomplex.core.ModSounds.SHIP_HORN.get(), net.minecraft.sounds.SoundSource.NEUTRAL, 4f, 0.55f);
        for (Hooks.ShipDeparted l : Hooks.shipDeparted) { try { l.departed(sl, at); } catch (Exception ex) { /* a listener must not break the ship */ } }
    }

    private static final String CREW_TAG = "npcship_crew";
    private static final float[] CREW_Z = {-30f, -12f, 8f, 24f, -4f, 16f};
    /** crew and guards stand on the walkways at deck level; DeckPhysics carries them with the ship */
    private void spawnCrew(ServerLevel sl) {
        int guards = 2 + random.nextInt(3), crew = 1 + random.nextInt(2), made = 0, madeG = 0;
        for (int i = 0; i < guards + crew; i++) {
            Vec3 w = DeckPhysics.world(this, (i % 2 == 0 ? 1 : -1) * 6.9, ShipGeo.NPC_DECK + 0.02, CREW_Z[i % CREW_Z.length]);
            BlockPos bp = BlockPos.containing(w);
            boolean worker = i < crew;
            Entity e = worker ? Hooks.spawnNpc.spawn(sl, bp, "bluewater_shipping", "worker") : net.indcomplex.security.LooseGuards.spawn(sl, bp, "ship");
            if (e == null) continue;
            e.moveTo(w.x, w.y, w.z, getYRot() + (i % 2 == 0 ? 90f : -90f), 0f);
            e.addTag(CREW_TAG);
            if (worker) made++; else madeG++;
        }
        LOG.info("NPCSHIP #{} crew on deck: {} workers, {} guards (standing, carried with the deck)", getId(), made, madeG);
    }
    private void clearCrew() {
        if (!(level() instanceof ServerLevel sl)) return;
        int n = 0;
        for (Entity e : sl.getEntitiesOfClass(Entity.class, new net.minecraft.world.phys.AABB(getX() - 70, getY() - 10, getZ() - 70, getX() + 70, getY() + 40, getZ() + 70), x -> x.getTags().contains(CREW_TAG))) { e.discard(); n++; }
        if (n > 0) LOG.info("NPCSHIP #{} removed {} crew with the ship", getId(), n);
    }

    // ---------------------------------------------------------------- damage = alarm, never harm
    @Override public boolean hurt(DamageSource s, float amount) {
        if (level().isClientSide || isRemoved()) return true;
        if (DeckPhysics.DBG) LOG.info("NPCSHIP #{} hurt() by {} direct={} attacker={}", getId(), s.getMsgId(), s.getDirectEntity() == null ? "-" : s.getDirectEntity().getType().builtInRegistryHolder().key().location().getPath(), s.getEntity() == null ? "-" : s.getEntity().getName().getString());
        if (s.getEntity() instanceof Player pl && !pl.getAbilities().instabuild && level() instanceof ServerLevel sl) {
            if (pl instanceof ServerPlayer gp) guardReportsStart(gp);
            if (pl instanceof ServerPlayer gp) net.indcomplex.security.Wanted.because(gp, "you attacked a cargo ship");
            Hooks.alarm.raise(sl, pl.blockPosition(), pl, 48);
            LOG.info("NPCSHIP #{} hit by {} ({} via {}) -> alarm raised (the ship takes no damage)", getId(), pl.getName().getString(), s.getMsgId(), s.getDirectEntity() == null ? "-" : s.getDirectEntity().getType().builtInRegistryHolder().key().location().getPath());
        }
        return false;
    }

    // ---------------------------------------------------------------- forcing the hold & walkable interior doors
    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand == InteractionHand.MAIN_HAND && !player.isSecondaryUseActive()) {
            int at = inside.looks(player);
            if (at <= net.indcomplex.naval.inside.Inside.NOTHING) return inside.use(player, hand, at);
        }
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        return forceHold(sp);
    }
    public InteractionResult forceHold(ServerPlayer sp) {
        if (!(level() instanceof ServerLevel sl)) return InteractionResult.PASS;
        if (looted) { sp.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.hold_empty", "The hold has already been cleaned out."), true); return InteractionResult.CONSUME; }
        if (forcing.containsKey(sp.getUUID())) return InteractionResult.CONSUME;
        forcing.put(sp.getUUID(), 100);
        guardReportsStart(sp);
        net.indcomplex.security.Wanted.because(sp, "you broke into a cargo ship");
        Hooks.alarm.raise(sl, sp.blockPosition(), sp, 64);
        LOG.info("NPCSHIP #{} hold being forced by {}: alarm raised, wanted={}", getId(), sp.getName().getString(), Hooks.isWanted.is(sp));
        sp.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.forcing_hold", "Forcing the hold... stay close. Guards are coming!"), true);
        playSound(net.minecraft.sounds.SoundEvents.IRON_DOOR_OPEN, 1.2f, 0.6f);
        return InteractionResult.CONSUME;
    }

    private int guardReportIn = -1; private UUID guardReportFor; private boolean guardReported;

    /** one log line: how many of the crew guards are hostile to / targeting / aiming at this player */
    private void guardReport(String when, ServerPlayer p) {
        int tot = 0, host = 0, tgt = 0, aim = 0;
        for (var g : level().getEntitiesOfClass(net.indcomplex.security.SecurityGuard.class, getBoundingBox().inflate(90, 40, 90), x -> x.getTags().contains("npcship_crew"))) {
            tot++;
            if (g.isHostileTo(p)) host++;
            if (g.getTarget() == p) tgt++;
            if (g.isAiming()) aim++;
        }
        LOG.info("NPCSHIP #{} crew guards {}: total={} hostile_to_{}={} targeting={} aiming={}", getId(), when, tot, p.getName().getString(), host, tgt, aim);
    }
    private void guardReportsStart(ServerPlayer p) {
        if (guardReported || guardReportIn >= 0) return;
        guardReport("BEFORE provoke", p);
        guardReportIn = 50; guardReportFor = p.getUUID();
    }
    private void guardReportsTick() {
        if (guardReportIn < 0) return;
        if (--guardReportIn == 0) {
            guardReportIn = -1; guardReported = true;
            if (level() instanceof ServerLevel sl && sl.getPlayerByUUID(guardReportFor) instanceof ServerPlayer sp) guardReport("AFTER provoke (2.5 s later)", sp);
        }
    }

    private void tickForcing() {
        guardReportsTick();
        if (forcing.isEmpty() || !(level() instanceof ServerLevel sl)) return;
        for (Iterator<Map.Entry<UUID, Integer>> it = forcing.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(e.getKey());
            if (p == null || !p.isAlive() || p.level() != level() || DeckPhysics.distToHull(this, p.position()) > 7.0) {
                if (p != null) p.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.forcing_failed", "You lost the hold."), true);
                it.remove(); continue;
            }
            int left = e.getValue() - 1;
            if (left % 20 == 0 && left > 0) sl.playSound(null, p.blockPosition(), net.minecraft.sounds.SoundEvents.CHAIN_BREAK, net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 0.7f + left * 0.003f);
            if (left <= 0) {
                it.remove();
                if (!looted) { looted = true; entityData.set(LOOTED, true); loot(sl, p); }
                continue;
            }
            e.setValue(left);
        }
    }

    private static Item item(String id) { return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).filter(i -> i != net.minecraft.world.item.Items.AIR).orElse(null); }

    private void loot(ServerLevel sl, ServerPlayer p) {
        List<Item> metals = new ArrayList<>();
        for (var e : BuiltInRegistries.ITEM.entrySet()) {
            ResourceLocation k = e.getKey().location();
            if (k.getNamespace().equals("indcomplex") && k.getPath().endsWith("_ingot")) metals.add(e.getValue());
        }
        List<ItemStack> out = new ArrayList<>();
        if (!metals.isEmpty()) { for (int i = 0; i < 2; i++) out.add(new ItemStack(metals.get(random.nextInt(metals.size())), 12 + random.nextInt(21))); }
        String[] parts = {"indcomplex:hull_plate", "indcomplex:propeller", "indcomplex:circuit_board", "indcomplex:wiring_harness", "indcomplex:marine_engine"};
        for (int i = 0; i < 3; i++) { Item it = item(parts[random.nextInt(parts.length)]); if (it != null) out.add(new ItemStack(it, 1 + random.nextInt(4))); }
        Item cash = item("indcomplex:cash_bundle");
        if (cash != null) out.add(new ItemStack(cash, 2 + random.nextInt(4)));
        StringBuilder sb = new StringBuilder();
        for (ItemStack s : out) { sb.append(s.getCount()).append("x ").append(BuiltInRegistries.ITEM.getKey(s.getItem()).getPath()).append(' '); if (!p.getInventory().add(s.copy())) p.drop(s.copy(), false); }
        LOG.info("NPCSHIP #{} hold opened by {}: loot {}", getId(), p.getName().getString(), sb.toString().trim());
        sl.playSound(null, blockPosition(), net.minecraft.sounds.SoundEvents.CHEST_OPEN, net.minecraft.sounds.SoundSource.NEUTRAL, 1f, 0.8f);
        p.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.hold_forced", "You cracked the hold and grabbed what you could!"), false);
        net.indcomplex.news.News.robbed(sl, p, "ship", out, blockPosition());
        net.indcomplex.security.Wanted.because(p, "you robbed a cargo ship");
        Hooks.alarm.raise(sl, p.blockPosition(), p, 64);
        LOG.info("NPCSHIP #{} robbery done: alarm raised again, wanted={}", getId(), Hooks.isWanted.is(p));
    }

    /** Client: crane animation looks at this. */
    public boolean looted() { return entityData.get(LOOTED); }
}
