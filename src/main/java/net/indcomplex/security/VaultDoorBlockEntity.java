/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.security;

import net.indcomplex.core.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class VaultDoorBlockEntity extends BlockEntity {
    public int progress;            // drill ticks done
    public boolean drilling;
    private java.util.UUID driller;
    public long openedAt;
    // client animation
    public float anim, prevAnim;    // 0 closed .. 1 open
    public float spin, prevSpin;
    public float drillSpin, prevDrillSpin;
    private long syncedAt;

    public VaultDoorBlockEntity(BlockPos p, BlockState s) { super(SecBlocks.VAULT_DOOR_BE.get(), p, s); }

    public boolean isOpen() { return getBlockState().getValue(VaultDoorBlock.OPEN); }
    public Direction facing() { return getBlockState().getValue(HorizontalDirectionalBlock.FACING); }
    public float progress01() {
        float p = progress + (drilling && level != null ? Math.min(10, level.getGameTime() - syncedAt) : 0);
        return Math.min(1f, p / SecConfig.drillTicks());
    }

    /** Local model pixel -> world position. */
    public Vec3 toWorld(float x, float y, float z) {
        double lx = x / 16.0 - 0.5, lz = z / 16.0 - 0.5;
        double th = Math.toRadians(-facing().toYRot());
        double wx = lx * Math.cos(th) + lz * Math.sin(th), wz = -lx * Math.sin(th) + lz * Math.cos(th);
        return new Vec3(worldPosition.getX() + 0.5 + wx, worldPosition.getY() + y / 16.0, worldPosition.getZ() + 0.5 + wz);
    }

    private boolean insideSide(Player p) {
        Vec3 d = p.position().subtract(worldPosition.getX() + .5, 0, worldPosition.getZ() + .5);
        Direction f = facing();
        return d.x * f.getStepX() + d.z * f.getStepZ() < -0.2;
    }

    public void attachDrill(ServerPlayer p, ItemStack stack) {
        ServerLevel l = (ServerLevel) level;
        if (!SecConfig.heists()) { p.displayClientMessage(Component.literal("Heists are disabled on this server."), true); return; }
        if (isOpen()) { p.displayClientMessage(Component.literal("It's already open."), true); return; }
        if (drilling) { p.displayClientMessage(Component.literal("A drill is already burning."), true); return; }
        if (insideSide(p)) { p.displayClientMessage(Component.literal("Use the inner release instead."), true); return; }
        drilling = true; driller = p.getUUID();
        if (!p.isCreative()) stack.shrink(1);
        syncedAt = l.getGameTime();
        l.playSound(null, worldPosition, SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 1f, 0.6f);
        Wanted.because(p, "you drilled a vault");
        Alarms.raise(l, worldPosition, p, 60, true, 3);
        net.indcomplex.news.News.vaultDrilled(l, worldPosition, p);
        Wanted.raise(p, 3, 0);
        p.displayClientMessage(Component.literal("Drill clamped. ALARM! Hold the door for " + SecConfig.drillTicks() / 20 + " s.").withStyle(ChatFormatting.RED, ChatFormatting.BOLD), true);
        changed();
    }

    public void interact(ServerPlayer p) {
        ServerLevel l = (ServerLevel) level;
        if (!SecConfig.heists()) { toggle(); return; }
        if (isOpen()) { p.displayClientMessage(Component.literal("The vault stands open. It re-locks after " + SecConfig.VAULT_RESTOCK_DAYS.get() + " in-game days."), true); return; }
        if (drilling) {
            if (p.isShiftKeyDown()) {
                drilling = false; driller = null;
                ItemStack back = new ItemStack(SecItems.THERMAL_DRILL.get());
                if (!p.getInventory().add(back)) p.drop(back, false);
                p.displayClientMessage(Component.literal("Drill pulled off. Progress is kept."), true);
                changed();
            } else p.displayClientMessage(Component.literal("Drilling: " + (int) (progress01() * 100) + "%  (sneak + click pulls the drill)"), true);
            return;
        }
        if (insideSide(p)) {
            openDoor(null, true);
            p.displayClientMessage(Component.literal("Inner release pulled."), true);
            return;
        }
        p.displayClientMessage(Component.literal(progress > 0 ? "Half-cut vault door (" + (int) (progress01() * 100) + "%). Clamp a thermal drill on it."
                : "A time-locked bank vault door. Only a thermal drill will get through (and every guard in town will hear it)."), true);
    }

    private void toggle() { if (isOpen()) close(); else openDoor(null, true); }

    void openDoor(ServerPlayer by, boolean quiet) {
        ServerLevel l = (ServerLevel) level;
        drilling = false;
        openedAt = l.getGameTime();
        l.setBlock(worldPosition, getBlockState().setValue(VaultDoorBlock.OPEN, true), 3);
        l.playSound(null, worldPosition, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 2f, 0.5f);
        l.playSound(null, worldPosition, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 2f, 0.5f);
        if (!quiet) for (Player q : l.players()) if (q.distanceToSqr(worldPosition.getCenter()) < 40 * 40)
            q.displayClientMessage(Component.literal("The vault door swings open!").withStyle(ChatFormatting.GOLD), true);
        changed();
    }

    /** A breaching charge went off on the door: half the drill time in one blast (2 charges open it). */
    public void breach(ServerPlayer by) {
        if (isOpen()) return;
        progress += SecConfig.drillTicks() / 2 + 1;
        if (by != null) by.displayClientMessage(Component.literal(progress >= SecConfig.drillTicks() ? "The vault door blows open!" : "Vault door half cut. One more charge (or the drill) finishes it.").withStyle(ChatFormatting.GOLD), true);
        if (progress >= SecConfig.drillTicks()) openDoor(by, false); else changed();
    }

    void close() {
        ServerLevel l = (ServerLevel) level;
        progress = 0; drilling = false;
        l.setBlock(worldPosition, getBlockState().setValue(VaultDoorBlock.OPEN, false), 3);
        l.playSound(null, worldPosition, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 2f, 0.5f);
        l.playSound(null, worldPosition, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 2f, 0.5f);
        changed();
    }

    private void changed() { setChanged(); if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3); syncedAt = level.getGameTime(); }

    private static boolean canReach(Level l, SecurityGuard g, Vec3 rig) {
        var hit = l.clip(new net.minecraft.world.level.ClipContext(g.getEyePosition(), rig, net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, g));
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS || hit.getLocation().distanceToSqr(rig) < 1.5 * 1.5;
    }

    public static void tick(Level l, BlockPos pos, BlockState st, VaultDoorBlockEntity be) {
        if (l.isClientSide) { be.clientTick(); return; }
        ServerLevel sl = (ServerLevel) l;
        long gt = l.getGameTime();
        if (be.drilling && !st.getValue(VaultDoorBlock.OPEN)) {
            Vec3 rig = be.toWorld(22, 29, 24);
            int tamper = l.getEntitiesOfClass(SecurityGuard.class, new AABB(rig, rig).inflate(5, 3, 5), g -> g.getTarget() != null && g.getOwnerId() == null && canReach(l, g, rig)).size();
            be.progress = Math.max(0, be.progress + 1 - tamper);
            if (tamper > 0 && gt % 100 == 0) for (Player q : sl.players()) if (q.distanceToSqr(rig) < 24 * 24)
                q.displayClientMessage(Component.literal("Guards are tampering with the drill! Clear them out.").withStyle(ChatFormatting.RED), true);
            if (gt % 600 == 0 && be.progress > 0) {
                Player near = be.driller == null ? null : l.getPlayerByUUID(be.driller);
                if (near instanceof ServerPlayer np && !np.isSpectator() && np.distanceToSqr(rig) < 30 * 30) Wanted.because(np, "you are drilling a vault");
                else near = l.getNearestPlayer(rig.x, rig.y, rig.z, 30, false);
                if (near != null) Alarms.raise(sl, pos, near, 60, true, 3);
            }
            if (gt % 10 == 0) be.changed();
            if (be.progress >= SecConfig.drillTicks()) be.openDoor(null, false);
        }
        if (st.getValue(VaultDoorBlock.OPEN) && SecConfig.heists() && gt >= be.openedAt + SecConfig.vaultMinutes() * 1200L
                && l.getEntitiesOfClass(Player.class, new AABB(pos).inflate(6, 3, 6)).isEmpty())
            be.close();
    }

    private void clientTick() {
        prevAnim = anim; prevSpin = spin; prevDrillSpin = drillSpin;
        float target = isOpen() ? 1f : 0f;
        if (anim < target) anim = Math.min(target, anim + 1f / 70f); else if (anim > target) anim = Math.max(target, anim - 1f / 70f);
        if (anim > 0 && anim < 1) spin += isOpen() ? -9f : 9f;
        if (drilling && !isOpen()) {
            drillSpin += 60f;
            if (level.random.nextInt(2) == 0) {
                Vec3 tip = toWorld(22, 29, 14.6f);
                for (int i = 0; i < 3; i++) {
                    Vec3 d = toWorld(22 + (float) (level.random.nextGaussian() * 3), 29 + (float) (level.random.nextGaussian() * 3), 26 + level.random.nextFloat() * 10).subtract(tip);
                    level.addParticle(ParticleTypes.LAVA, tip.x, tip.y, tip.z, d.x * 0.03, 0.04 + level.random.nextDouble() * 0.05, d.z * 0.03);
                }
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, tip.x, tip.y, tip.z, (level.random.nextDouble() - .5) * .3, (level.random.nextDouble() - .2) * .3, (level.random.nextDouble() - .5) * .3);
                level.addParticle(ParticleTypes.FLAME, tip.x, tip.y, tip.z, 0, 0.01, 0);
            }
            if (level.getGameTime() % 4 == 0) level.addParticle(ParticleTypes.SMOKE, toWorld(22, 33, 15).x, toWorld(22, 33, 15).y, toWorld(22, 33, 15).z, 0, 0.04, 0);
            if (level.getGameTime() % 6 == 0)
                level.playLocalSound(worldPosition, ModSounds.CUT_CHATTER.get(), SoundSource.BLOCKS, 1.4f, 0.9f, false);
        }
    }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r);
        t.putInt("Progress", progress); t.putBoolean("Drilling", drilling); t.putLong("OpenedAt", openedAt);
        if (driller != null) t.putUUID("Driller", driller);
    }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        progress = t.getInt("Progress"); drilling = t.getBoolean("Drilling"); openedAt = t.getLong("OpenedAt");
        driller = t.hasUUID("Driller") ? t.getUUID("Driller") : null;
        if (level != null) syncedAt = level.getGameTime();
        if (level == null || level.isClientSide) { /* keep anim */ }
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { CompoundTag t = new CompoundTag(); saveAdditional(t, r); return t; }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public void onDataPacket(net.minecraft.network.Connection c, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) {
        super.onDataPacket(c, pkt, r);
        if (level != null) syncedAt = level.getGameTime();
    }
    @Override public void onLoad() {
        super.onLoad();
        if (level != null && level.isClientSide && isOpen()) { anim = prevAnim = 1f; }
    }
}
