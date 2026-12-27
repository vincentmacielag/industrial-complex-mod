/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.military;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.UUID;

/** Radar dish, AA gun and SAM launcher blocks (rendered by block entity renderers) plus the SAM missile entity. */
public final class Gear {
    private Gear() {}
    public enum Kind { RADAR, AA, SAM }

    public static final class MilBlock extends Block implements EntityBlock {
        public final Kind kind;
        public MilBlock(Kind k, Properties p) { super(p); kind = k; }
        @Override public RenderShape getRenderShape(BlockState s) { return RenderShape.ENTITYBLOCK_ANIMATED; }
        @Override public VoxelShape getShape(BlockState s, BlockGetter g, BlockPos p, CollisionContext c) { return kind == Kind.RADAR ? Shapes.box(0.2, 0, 0.2, 0.8, 1, 0.8) : Shapes.box(0.1, 0, 0.1, 0.9, 1, 0.9); }
        @Override public BlockEntity newBlockEntity(BlockPos p, BlockState s) { return kind == Kind.RADAR ? new RadarBE(p, s) : new TurretBE(p, s); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l, BlockState s, BlockEntityType<T> t) {
            if (kind == Kind.RADAR) return l.isClientSide ? null : (lv, pos, st, be) -> { if (be instanceof RadarBE rb) rb.serverTick((ServerLevel) lv); };
            if (l.isClientSide) return (lv, pos, st, be) -> { if (be instanceof TurretBE tb && tb.recoil > 0) tb.recoil--; };
            return (lv, pos, st, be) -> { if (be instanceof TurretBE tb) tb.serverTick((ServerLevel) lv); };
        }
        // 042 airdef: below
        @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext c) {
            if (kind != Kind.AA && c.getLevel() instanceof ServerLevel lv && c.getPlayer() instanceof ServerPlayer sp) {
                String full = net.indcomplex.airdef.AirDefServer.full(lv, c.getClickedPos());
                if (!full.isEmpty()) { sp.displayClientMessage(net.minecraft.network.chat.Component.literal(full), true); return null; }
            }
            return super.getStateForPlacement(c);
        }
        @Override public void setPlacedBy(Level l, BlockPos p, BlockState s, net.minecraft.world.entity.LivingEntity by, net.minecraft.world.item.ItemStack st) {
            super.setPlacedBy(l, p, s, by, st);
            if (by instanceof net.minecraft.world.entity.player.Player && l.getBlockEntity(p) instanceof RadarBE r) { r.byPlayer = true; r.setChanged(); }
        }
        @Override protected net.minecraft.world.InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, net.minecraft.world.entity.player.Player by, net.minecraft.world.phys.BlockHitResult hit) {
            if (kind == Kind.AA) return super.useWithoutItem(s, l, p, by, hit);
            if (by instanceof ServerPlayer sp) net.indcomplex.airdef.AirDefServer.useUnit(sp, p);
            return net.minecraft.world.InteractionResult.sidedSuccess(l.isClientSide);
        }
        /** On owned land a dish or SAM comes back as an item. A nation's never does: a new one grows back there. */
        @Override public void playerDestroy(Level l, net.minecraft.world.entity.player.Player by, BlockPos p, BlockState s, BlockEntity be, net.minecraft.world.item.ItemStack tool) {
            super.playerDestroy(l, by, p, s, be, tool);
            if (kind != Kind.AA && l instanceof ServerLevel lv && net.indcomplex.command.Site.claimAt(lv, p.getX(), p.getZ()) != null) popResource(l, p, net.indcomplex.airdef.AirDef.used(new net.minecraft.world.item.ItemStack(this)));   // it has stood somewhere: orders do not take it
        }
        @Override protected void onRemove(BlockState s, Level l, BlockPos p, BlockState now, boolean moved) {
            if (!s.is(now.getBlock()) && kind != Kind.AA && l instanceof ServerLevel lv) {
                net.indcomplex.airdef.AirDefServer.removed(l, p);
                if (kind == Kind.RADAR && lv == lv.getServer().overworld()) for (MilData.Site m : MilData.get(lv).sites) if (m.dishes.contains(p)) { net.indcomplex.rules.Rules.noteLoss(lv, p, "dish"); break; }
            }
            super.onRemove(s, l, p, now, moved);
        }
    }

    /** Spins forever; the renderer derives the angle from game time. */
    public static final class RadarBE extends BlockEntity {
        public RadarBE(BlockPos p, BlockState s) { super(Mil.RADAR_BE.get(), p, s); }
        // 042 airdef: a dish on owned land joins the holder's network; one of a base is remembered with that base
        boolean byPlayer; private int age;
        @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) { super.saveAdditional(t, r); if (byPlayer) t.putBoolean("byPlayer", true); }
        @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) { super.loadAdditional(t, r); byPlayer = t.getBoolean("byPlayer"); }
        void serverTick(ServerLevel lv) {
            if (++age % 40 != 5 || lv != lv.getServer().overworld()) return;
            if (net.indcomplex.command.Site.claimAt(lv, worldPosition.getX(), worldPosition.getZ()) != null) { net.indcomplex.airdef.AirDefServer.added(lv, worldPosition, net.indcomplex.airdef.AirTypes.Unit.DISH); return; }
            if (byPlayer) return;
            MilData d = MilData.get(lv);
            for (MilData.Site s : d.sites)
                if (Math.abs(worldPosition.getX() - s.center.getX()) <= s.w / 2 + 1 && Math.abs(worldPosition.getZ() - s.center.getZ()) <= s.d / 2 + 1) { if (s.dishes.add(worldPosition.immutable())) d.setDirty(); return; }
        }
    }

    public static boolean isAircraft(Entity e) {
        if (!(e instanceof VehicleBase)) return false;
        if (!(e instanceof net.indcomplex.vehicles.Helicopter || e instanceof net.indcomplex.vehicles.Fighter)) return false;   // 042 airdef: a jet ski does not fly
        String p = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
        return p.contains("jet") || p.contains("heli");
    }

    /** AA gun or SAM launcher: tracks hostile aircraft; the client lerps toward the synced aim. */
    public static final class TurretBE extends BlockEntity {
        public float yaw, pitch, aimYaw, aimPitch; public int recoil, lastFire;
        public int rounds = -1;
        private boolean counted = true, mine;
        @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) { super.saveAdditional(t, r); t.putBoolean("air1", counted); }
        @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) { super.loadAdditional(t, r); counted = t.getBoolean("air1"); }
        /** What the clients see of a player's launcher; fired starts the launch look. */
        public void show(int rounds, float yaw, float pitch, boolean fired) {
            if (!fired && rounds == this.rounds && Math.abs(yaw - aimYaw) < 0.5f && Math.abs(pitch - aimPitch) < 0.5f) return;
            this.rounds = rounds; aimYaw = yaw; aimPitch = pitch; if (fired) lastFire++;
            if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
        }
        /** A SAM launcher on owned land belongs to that land's network and never fights for a nation. */
        private boolean owned(ServerLevel lv) {
            if (scan % 20 == 0) {
                mine = net.indcomplex.command.Site.claimAt(lv, worldPosition.getX(), worldPosition.getZ()) != null;
                if (mine) { if (net.indcomplex.airdef.AirDefServer.sam(lv, worldPosition, !counted) && !counted) { counted = true; setChanged(); } }
                else if (rounds != -1) show(-1, aimYaw, aimPitch, false);
            }
            return mine;
        }
        private int cooldown, scan; private UUID target; private int siteId = -1;
        public TurretBE(BlockPos p, BlockState s) { super(Mil.TURRET_BE.get(), p, s); }
        Kind kind() { return ((MilBlock) getBlockState().getBlock()).kind; }
        @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { CompoundTag t = new CompoundTag(); t.putFloat("ay", aimYaw); t.putFloat("ap", aimPitch); t.putInt("lf", lastFire); t.putInt("rn", rounds); return t; }
        @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
        @Override public void onDataPacket(net.minecraft.network.Connection c, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
            if (kind() == Kind.AA || kind() == Kind.SAM) handleUpdateTag(pkt.getTag(), r); else super.onDataPacket(c, pkt, r);
        }
        @Override public void handleUpdateTag(CompoundTag t, HolderLookup.Provider r) { rounds = t.contains("rn") ? t.getInt("rn") : -1; aimYaw = t.getFloat("ay"); aimPitch = t.getFloat("ap"); if (t.getInt("lf") != lastFire) { lastFire = t.getInt("lf"); recoil = 6; } }

        void serverTick(ServerLevel lv) {
            if (cooldown > 0) cooldown--;
            if (++scan % 4 != 0) return;
            if (kind() == Kind.SAM && owned(lv)) return;   // 042 airdef
            MilData.Site site = siteId < 0 ? null : null;
            MilData d = MilData.get(lv.getServer().overworld());
            MilData.Site s = d.nearest(worldPosition, 220);
            String nation = s == null ? "" : s.nation;
            boolean alert = s != null && s.alertUntil > lv.getGameTime();
            boolean sam = kind() == Kind.SAM;
            double range = sam ? net.indcomplex.airdef.AirDef.baseSees(lv, worldPosition) ? 160 : net.indcomplex.airdef.AirDef.BASE_BLIND_RANGE : 110, minR = sam ? 22 : 0;
            Vec3 me = Vec3.atCenterOf(worldPosition).add(0, 1.2, 0);
            VehicleBase best = null; double bd = 1e18;
            for (VehicleBase v : lv.getEntitiesOfClass(VehicleBase.class, new AABB(worldPosition).inflate(range + 4, 200, range + 4), Gear::isAircraft)) {
                if (!(v.getControllingPassenger() instanceof ServerPlayer p)) continue;
                boolean stolen = alert && s.alertVehicle != null && s.alertVehicle.equals(v.getUUID());
                if (!stolen && (!Mil.hostile(p, nation) || (v.onGround() && v.getDeltaMovement().lengthSqr() < 0.0004))) continue;
                double r = range * (v.getTags().contains("indcomplex_stealth") ? 0.3 : 1.0);
                double dist = v.position().distanceTo(me);
                if (dist > r || dist < minR) continue;
                if (dist < bd) { bd = dist; best = v; }
            }
            if (best == null) { target = null; if (scan % 40 == 0) aimPitch = Math.max(aimPitch - 5, 20); return; }
            target = best.getUUID();
            Vec3 lead = best.position().add(0, best.getBbHeight() * 0.5, 0).add(best.getDeltaMovement().scale(Math.min(30, bd / (sam ? 1.6 : 3.0))));
            Vec3 dv = lead.subtract(me);
            aimYaw = (float) (Math.atan2(-dv.x, dv.z) * 57.2958); aimPitch = (float) -(Math.atan2(dv.y, Math.sqrt(dv.x * dv.x + dv.z * dv.z)) * 57.2958);
            lv.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
            if (cooldown > 0) return;
            if (sam) {
                cooldown = 140; lastFire++;
                SamMissile m = Mil.SAM_MISSILE.get().create(lv);
                if (m != null) {
                    m.setPos(me.x, me.y + 0.8, me.z); m.setup(best.getUUID(), dv.normalize());
                    lv.addFreshEntity(m);
                }
                lv.playSound(null, worldPosition, ModSounds.MISSILE_LAUNCH.get(), net.minecraft.sounds.SoundSource.HOSTILE, 3f, 1f);
                lv.sendParticles(ParticleTypes.CLOUD, me.x, me.y - 0.4, me.z, 18, 0.3, 0.2, 0.3, 0.05);
            } else {
                cooldown = 3; lastFire++;
                double hit = Math.max(0.12, 0.55 - bd / 260.0);
                Vec3 bar = me.add(dv.normalize().scale(2.2));
                lv.sendParticles(ParticleTypes.FLAME, bar.x, bar.y, bar.z, 2, 0.05, 0.05, 0.05, 0.01);
                for (int i = 1; i <= 6; i++) { Vec3 q = bar.add(dv.normalize().scale(i * Math.min(bd, 60) / 6.0)); lv.sendParticles(ParticleTypes.CRIT, q.x, q.y, q.z, 1, 0, 0, 0, 0); }
                lv.playSound(null, worldPosition, ModSounds.GUN_RIFLE.get(), net.minecraft.sounds.SoundSource.HOSTILE, 2f, 0.7f);
                if (lv.random.nextDouble() < hit) {
                    lv.sendParticles(ParticleTypes.EXPLOSION, best.getX(), best.getY() + 1, best.getZ(), 1, 0.4, 0.4, 0.4, 0);
                    best.hurt(lv.damageSources().generic(), 3f);
                }
            }
        }
    }

    /** Homing surface-to-air missile; never breaks blocks. */
    public static final class SamMissile extends Entity {
        private UUID target; private net.indcomplex.aircombat.AirRules.Guide guide; private int lostFor, life; private Vec3 dir = new Vec3(0, 1, 0);
        public SamMissile(EntityType<?> t, Level l) { super(t, l); noPhysics = true; }
        void setup(UUID t, Vec3 d) { target = t; dir = d; setDeltaMovement(d.scale(1.0)); }
        @Override protected void defineSynchedData(SynchedEntityData.Builder b) {}
        @Override protected void readAdditionalSaveData(CompoundTag t) { discard(); }
        @Override protected void addAdditionalSaveData(CompoundTag t) {}
        @Override public boolean isPickable() { return false; }
        @Override public boolean fireImmune() { return true; }
        @Override public void tick() {
            super.tick(); life++;
            Vec3 v = getDeltaMovement();
            if (!level().isClientSide && level() instanceof ServerLevel sl) {
                Entity tg = target == null ? null : sl.getEntity(target);
                double sp = Math.min(4.6, 0.9 + life * 0.08);
                if (tg != null && !tg.isRemoved()) {
                    Vec3 want = tg.position().add(0, tg.getBbHeight() * 0.5, 0).subtract(position());
                    if (guide == null) guide = net.indcomplex.aircombat.AirRules.guide(this, tg, dir);   // 043 jets: the same rules as a jet's missile
                    if (guide != null ? guide.caught(position(), position().add(dir.scale(sp)), 3) != null : want.length() < 3.0) { boom(sl, tg); return; }
                    if (guide != null && guide.lost() && ++lostFor > 40) { boom(sl, null); return; }
                    dir = guide != null ? guide.steer(dir, sp, 7) : dir.scale(0.82).add(want.normalize().scale(0.18)).normalize();
                } else if (life > 40) { boom(sl, null); return; }
                v = dir.scale(sp); setDeltaMovement(v);
                setPos(getX() + v.x, getY() + v.y, getZ() + v.z);
                sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX() - v.x, getY() - v.y, getZ() - v.z, 1, 0, 0, 0, 0.0);
                if (life > 240 || !sl.getBlockState(blockPosition()).isAir() && life > 6) boom(sl, null);
            } else {
                level().addParticle(ParticleTypes.FLAME, getX() - v.x * 0.6, getY() - v.y * 0.6, getZ() - v.z * 0.6, 0, 0, 0);
                level().addParticle(ParticleTypes.SMOKE, getX() - v.x, getY() - v.y, getZ() - v.z, 0, 0, 0);
            }
            setYRot((float) (Math.atan2(-v.x, v.z) * 57.2958)); setXRot((float) -(Math.asin(v.length() < 1e-4 ? 0 : v.normalize().y) * 57.2958));
        }
        private void boom(ServerLevel sl, Entity tg) {
            sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, getX(), getY(), getZ(), 1, 0, 0, 0, 0);
            sl.playSound(null, blockPosition(), ModSounds.EXPLOSION_BIG.get(), net.minecraft.sounds.SoundSource.HOSTILE, 3f, 1f);
            if (tg != null) tg.hurt(sl.damageSources().explosion(null, null), net.indcomplex.airdef.AirHits.damage(false, tg));
            discard();
        }
    }
}
