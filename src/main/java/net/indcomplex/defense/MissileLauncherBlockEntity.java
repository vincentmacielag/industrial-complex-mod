/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.defense;

import net.indcomplex.core.ModSounds;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.UUID;

/** Truck-mounted launcher: turns and elevates toward the target, then fires the loaded missile. */
public class MissileLauncherBlockEntity extends MultiblockBlockEntity implements MenuProvider {
    public static final int MIN_RANGE = 40, MAX_RANGE = 600;
    public static final float ELEV_FIRE = 90f;
    // phases
    public static final int IDLE = 0, AIMING = 1, LOCKED = 2, COOLDOWN = 3;

    public final ItemStackHandler inv = new ItemStackHandler(1) {
        @Override protected void onContentsChanged(int slot) { sync(); }
        @Override public boolean isItemValid(int slot, ItemStack s) { return s.is(DefItems.TACTICAL_MISSILE.get()) || antiShip(s); }
    };
    public int tx, tz;
    public boolean hasTarget;
    public int phase, flash;
    /** authoritative (server) / last synced (client) pose; yaw = Minecraft world yaw the tube points at, elev degrees above horizontal */
    public float yaw, elev;
    private float wantYaw, wantElev;
    private int hold, cool;
    private UUID shooter;
    // client smoothing
    public float rYaw, rElev, pYaw, pElev;

    public MissileLauncherBlockEntity(BlockPos pos, BlockState state) { super(Defense.LAUNCHER_BE.get(), pos, state); yaw = rYaw = pYaw = state.getValue(net.indcomplex.machine.MultiblockControllerBlock.FACING).toYRot(); }

    public static boolean antiShip(ItemStack s) { return s.is(net.indcomplex.naval.Naval.ANTI_SHIP_MISSILE.get()); }
    public boolean loaded() { return !inv.getStackInSlot(0).isEmpty(); }
    @Override public boolean animActive() { return phase != IDLE || elev > 1f; }
    @Override public float animProgress(float pt) { return Math.min(1f, elev / ELEV_FIRE); }

    public void setTarget(int x, int z) { tx = x; tz = z; hasTarget = true; sync(); }

    public double distToTarget() {
        Vec3 c = DefMath.toWorld(worldPosition, facing(), MachineType.MISSILE_LAUNCHER, 24, 56, 12);
        return Math.hypot(tx + 0.5 - c.x, tz + 0.5 - c.z);
    }

    public void requestFire(ServerPlayer p) {
        if (phase != IDLE) { p.displayClientMessage(Component.literal("Launcher busy"), true); return; }
        if (!loaded()) { p.displayClientMessage(Component.literal("Load a missile first"), true); return; }
        if (!hasTarget) { p.displayClientMessage(Component.literal("Set a target X / Z first"), true); return; }
        double d = distToTarget();
        if (d < MIN_RANGE || d > MAX_RANGE) {
            p.displayClientMessage(Component.literal(String.format("Target out of range (%.0f m): needs %d - %d", d, MIN_RANGE, MAX_RANGE)), true);
            return;
        }
        if (antiShip(inv.getStackInSlot(0))) {
            if (!net.indcomplex.naval.ShipMissiles.on()) { net.indcomplex.naval.ShipMissiles.say(p, "off"); return; }
            if (d > net.indcomplex.naval.ShipMissiles.SHORE_RANGE) { net.indcomplex.naval.ShipMissiles.say(p, "far"); return; }
            String no = net.indcomplex.naval.ShipMissiles.why(p.serverLevel(), Vec3.atCenterOf(worldPosition), net.indcomplex.naval.ShipMissiles.near(p.serverLevel(), tx, tz));
            if (no != null) { net.indcomplex.naval.ShipMissiles.say(p, no); return; }
        }
        Vec3 c = DefMath.toWorld(worldPosition, facing(), MachineType.MISSILE_LAUNCHER, 24, 56, 12);
        wantYaw = (float) (Math.atan2(-(tx + 0.5 - c.x), tz + 0.5 - c.z) * 180 / Math.PI);
        wantElev = ELEV_FIRE;
        shooter = p.getUUID();
        phase = AIMING; hold = 0;
        p.displayClientMessage(Component.literal(String.format("Aiming... target %d, %d (%.0f m)", tx, tz, d)), true);
        sync();
    }

    /** Dev/automation: aim and fire without a player. */
    public void requestFireAnon(UUID who) {
        if (phase != IDLE || !loaded() || !hasTarget) return;
        Vec3 c = DefMath.toWorld(worldPosition, facing(), MachineType.MISSILE_LAUNCHER, 24, 56, 12);
        wantYaw = (float) (Math.atan2(-(tx + 0.5 - c.x), tz + 0.5 - c.z) * 180 / Math.PI);
        wantElev = ELEV_FIRE; phase = AIMING; hold = 0; shooter = who; sync();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, MissileLauncherBlockEntity be) {
        boolean moved = false;
        if (be.flash > 0) be.flash--;
        switch (be.phase) {
            case AIMING -> {
                float y0 = be.yaw, e0 = be.elev;
                if (be.elev >= 60f) be.yaw = DefMath.approachAngle(be.yaw, be.wantYaw, 3.2f);
                be.elev = DefMath.approach(be.elev, be.wantElev, be.elev < 6f ? 0.2f : 1.2f);
                moved = y0 != be.yaw || e0 != be.elev;
                if (!moved && ++be.hold > 12) be.phase = LOCKED;
                if (!moved) be.sync();
            }
            case LOCKED -> be.fire((ServerLevel) level);
            case COOLDOWN -> {
                if (--be.cool <= 0) { be.phase = IDLE; be.wantElev = 0; be.sync(); }
            }
            default -> {
                if (be.elev > 0) {   // stow: swing back to the truck axis while upright, then lower
                    float home = be.facing().toYRot();
                    if (be.elev >= 60f && Math.abs(DefMath.wrap(be.yaw - home)) > 0.5f) be.yaw = DefMath.approachAngle(be.yaw, home, 3.2f);
                    else be.elev = DefMath.approach(be.elev, 0, be.elev < 6f ? 0.4f : 1.4f);
                    moved = true;
                }
            }
        }
        if (moved || be.flash > 0) be.sync();
    }

    private void fire(ServerLevel sl) {
        ItemStack m = inv.getStackInSlot(0);
        if (m.isEmpty()) { phase = IDLE; sync(); return; }
        // missile centre in world space: 5.5 m up the erector from the tail hinge
        Vec3 c = DefMath.toWorld(worldPosition, facing(), MachineType.MISSILE_LAUNCHER, 24, 56, 12);
        double er = Math.toRadians(elev), yr = Math.toRadians(yaw), L = 5.6;
        Vec3 muzzle = new Vec3(c.x - Math.sin(yr) * Math.cos(er) * L, c.y + Math.sin(er) * L, c.z + Math.cos(yr) * Math.cos(er) * L);
        if (antiShip(m)) {   // no ship there any more, or too many in the air: the missile stays loaded
            boolean far = distToTarget() > net.indcomplex.naval.ShipMissiles.SHORE_RANGE;   // X / Z can be changed while it aims
            var t = far ? null : net.indcomplex.naval.ShipMissiles.near(sl, tx, tz);
            String no = far ? "far" : net.indcomplex.naval.ShipMissiles.why(sl, muzzle, t);
            if (no != null || net.indcomplex.naval.ShipMissiles.fire(sl, muzzle, new Vec3(0, 1, 0), "player", shooter, null, t, true) == null) {
                if (shooter != null && sl.getPlayerByUUID(shooter) instanceof ServerPlayer sp) net.indcomplex.naval.ShipMissiles.say(sp, no == null ? "busy" : no);
                phase = COOLDOWN; cool = 20; sync();
                return;
            }
            inv.extractItem(0, 1, false);
            flash = 24; phase = COOLDOWN; cool = 70;
            sync();
            return;
        }
        int gy = net.indcomplex.core.ChunkGate.has(sl, BlockPos.containing(tx, 64, tz)) ? sl.getHeight(Heightmap.Types.MOTION_BLOCKING, tx, tz) : 64;
        Vec3 target = new Vec3(tx + 0.5, gy, tz + 0.5);
        TacticalMissileEntity e = Defense.MISSILE.get().create(sl);
        if (e != null) {
            e.launch(muzzle, target, shooter);
            sl.addFreshEntity(e);
            inv.extractItem(0, 1, false);
            sl.playSound(null, muzzle.x, muzzle.y, muzzle.z, ModSounds.MISSILE_LAUNCH.get(), SoundSource.AMBIENT, 14f, 0.8f);
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION, muzzle.x, muzzle.y, muzzle.z, 1, 0, 0, 0, 0);
        }
        flash = 24;
        phase = COOLDOWN; cool = 70;
        sync();
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, MissileLauncherBlockEntity be) {
        be.clientTicks++;
        be.pYaw = be.rYaw; be.pElev = be.rElev;
        be.rYaw += DefMath.wrap(be.yaw - be.rYaw) * 0.55f;
        be.rElev += (be.elev - be.rElev) * 0.55f;
        if (be.flash > 0) {
            be.flash--;
            net.indcomplex.client.defense.DefenseClient.launcherBlast(be);
        }
    }

    // ---------------------------------------------------------------- persistence + menu
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.put("inv", inv.serializeNBT(reg));
        tag.putInt("tx", tx); tag.putInt("tz", tz); tag.putBoolean("has", hasTarget);
        tag.putFloat("yaw", yaw); tag.putFloat("elev", elev); tag.putInt("phase", phase); tag.putInt("flash", flash);
        tag.putFloat("wy", wantYaw); tag.putFloat("we", wantElev); tag.putInt("cool", cool);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        inv.deserializeNBT(reg, tag.getCompound("inv"));
        tx = tag.getInt("tx"); tz = tag.getInt("tz"); hasTarget = tag.getBoolean("has");
        if (tag.contains("yaw")) { yaw = tag.getFloat("yaw"); elev = tag.getFloat("elev"); }
        phase = tag.getInt("phase"); flash = tag.getInt("flash");
        wantYaw = tag.getFloat("wy"); wantElev = tag.getFloat("we"); cool = tag.getInt("cool");
        if (level == null || !level.isClientSide) return;
    }

    public final ContainerData data = new ContainerData() {
        @Override public int get(int i) {
            return switch (i) { case 0 -> tx & 0xFFFF; case 1 -> (tx >>> 16) & 0xFFFF; case 2 -> tz & 0xFFFF; case 3 -> (tz >>> 16) & 0xFFFF;
                case 4 -> phase; case 5 -> hasTarget ? 1 : 0; case 6 -> (int) Math.min(30000, distToTarget()); default -> 0; };
        }
        @Override public void set(int i, int v) {}
        @Override public int getCount() { return 7; }
    };

    @Override public Component getDisplayName() { return Component.literal("Missile Launcher"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) { return new LauncherMenu(id, inv, this); }
}
