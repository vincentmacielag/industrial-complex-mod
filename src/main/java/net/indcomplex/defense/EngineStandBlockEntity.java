/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.defense;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.machine.Machines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.UUID;

/** Static-fire test: 5 s countdown, 8 s burn with a thrust readout. A grade C engine may fail spectacularly. Passing grants cert_engine. */
public class EngineStandBlockEntity extends BlockEntity implements MenuProvider {
    public static final int IDLE = 0, COUNT = 1, BURN = 2, COOL = 3;
    public static final int COUNT_TICKS = 100, BURN_TICKS = 160;
    public final ItemStackHandler inv = new ItemStackHandler(1) {
        @Override protected void onContentsChanged(int s) { sync(); }
        @Override public boolean isItemValid(int s, ItemStack st) { return st.is(DefItems.ROCKET_ENGINE.get()); }
        @Override public int getSlotLimit(int s) { return 1; }
    };
    public int phase, timer, thrust, failAt = -1;
    public boolean exploded;
    public int clientTicks;
    private UUID owner;
    private int peak;

    public EngineStandBlockEntity(BlockPos pos, BlockState state) { super(Defense.STAND_BE.get(), pos, state); }

    public boolean hasEngine() { return !inv.getStackInSlot(0).isEmpty(); }
    public net.minecraft.core.Direction facing() { return getBlockState().getValue(PropBlock.FACING); }
    /** 0 = A, 1 = B, 2 = C, -1 = unknown. Ungraded engines test as B. */
    public static int grade(ItemStack s) { Integer g = s.get(Machines.GRADE.get()); return g == null ? 1 : g; }
    public static int peakFor(int g) { return g == 0 ? 185 : g == 1 ? 160 : 118; }
    /** Plume strength 0..1 for the renderer. */
    public float strength() { return phase == BURN || (phase == COOL && thrust > 0) ? Math.min(1f, thrust / 170f) : 0f; }

    public void startFire(ServerPlayer p) {
        if (phase != IDLE) return;
        if (!hasEngine()) { p.displayClientMessage(Component.literal("Bolt a rocket engine into the stand first."), true); return; }
        owner = p.getUUID(); exploded = false;
        int g = grade(inv.getStackInSlot(0));
        peak = peakFor(g);
        failAt = (g == 2 && level.random.nextFloat() < 0.75f) ? 45 + level.random.nextInt(95) : -1;
        phase = COUNT; timer = COUNT_TICKS; thrust = 0;
        sync();
    }

    public static void serverTick(Level l, BlockPos pos, BlockState st, EngineStandBlockEntity be) {
        ServerLevel sl = (ServerLevel) l;
        switch (be.phase) {
            case COUNT -> {
                if (be.timer % 20 == 0) {
                    ServerPlayer p = be.player(sl);
                    if (p != null && be.timer > 0) p.displayClientMessage(Component.literal("Static fire in T-" + be.timer / 20), true);
                }
                if (--be.timer <= 0) {
                    be.phase = BURN; be.timer = 0;
                    Vec3 b = DefMath.propToWorld(pos, be.facing(), 8, 20, 36);
                    sl.playSound(null, b.x, b.y, b.z, ModSounds.ROCKET_LAUNCH.get(), SoundSource.BLOCKS, 8f, 0.8f);
                    be.sync();
                }
            }
            case BURN -> {
                be.timer++;
                float ramp = Math.min(1f, be.timer / 30f), tail = Math.min(1f, (BURN_TICKS - be.timer) / 12f);
                be.thrust = (int) (be.peak * ramp * tail * (0.97f + 0.03f * sl.random.nextFloat()));
                if (be.failAt >= 0 && be.timer >= be.failAt) { be.explode(sl); return; }
                if (be.timer % 4 == 0) be.sync();
                if (be.timer >= BURN_TICKS) be.pass(sl);
            }
            case COOL -> {
                be.thrust = 0;
                if (--be.timer <= 0) { be.phase = IDLE; be.sync(); }
            }
            default -> {}
        }
    }

    private ServerPlayer player(ServerLevel sl) { return owner == null ? null : sl.getServer().getPlayerList().getPlayer(owner); }

    private void pass(ServerLevel sl) {
        ServerPlayer p = player(sl);
        int g = grade(inv.getStackInSlot(0));
        if (owner != null) {
            Perks pk = Perks.get(sl.getServer());
            boolean first = !pk.has(owner, "cert_engine");
            pk.add(owner, "cert_engine");
            if (p != null) { Perks.sync(p); p.sendSystemMessage(Component.literal("Static fire complete. Peak thrust " + peak + " kN, nominal."
                    + (first ? " Certification cert_engine granted: orbital contracts unlocked." : " (already certified)"))); }
            sl.playSound(null, worldPosition, ModSounds.CONTRACT_WIN.get(), SoundSource.BLOCKS, 1f, 1f);
        }
        phase = COOL; timer = 60; sync();
    }

    private void explode(ServerLevel sl) {
        Vec3 c = DefMath.propToWorld(worldPosition, facing(), 8, 22, 14);
        boolean blocks = DefConfig.MISSILE_BLOCK_DAMAGE.get() && !Hooks.protectedArea.is(sl, worldPosition);
        sl.explode(null, c.x, c.y, c.z, 4.5f, blocks ? Level.ExplosionInteraction.BLOCK : Level.ExplosionInteraction.NONE);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 2, 1, 0.5, 1, 0);
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y + 1, c.z, 60, 2, 1.5, 2, 0.06);
        sl.sendParticles(ParticleTypes.LAVA, c.x, c.y + 1, c.z, 30, 1.5, 1, 1.5, 0);
        sl.playSound(null, c.x, c.y, c.z, ModSounds.EXPLOSION_BIG.get(), SoundSource.BLOCKS, 10f, 0.9f);
        inv.setStackInSlot(0, ItemStack.EMPTY);
        exploded = true; thrust = 0;
        ServerPlayer p = player(sl);
        if (p != null) p.sendSystemMessage(Component.literal("ENGINE FAILURE at T+" + String.format("%.1f", timer / 20f) + " s: turbopump rupture. The engine was destroyed. No certification."));
        phase = COOL; timer = 100; sync();
    }

    public static void clientTick(Level l, BlockPos pos, BlockState st, EngineStandBlockEntity be) {
        be.clientTicks++;
        net.indcomplex.client.defense.DefenseClient.standEffects(be);
    }

    private void sync() { setChanged(); if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3); }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r);
        t.put("inv", inv.serializeNBT(r));
        t.putInt("phase", phase); t.putInt("timer", timer); t.putInt("thrust", thrust); t.putBoolean("boom", exploded); t.putInt("peak", peak);
        if (owner != null) t.putUUID("owner", owner);
    }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        inv.deserializeNBT(r, t.getCompound("inv"));
        phase = t.getInt("phase"); timer = t.getInt("timer"); thrust = t.getInt("thrust"); exploded = t.getBoolean("boom"); peak = t.getInt("peak");
        if (t.hasUUID("owner")) owner = t.getUUID("owner");
        if (level != null && !level.isClientSide && phase != IDLE) { phase = IDLE; thrust = 0; }
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { return saveWithoutMetadata(r); }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    public final ContainerData data = new ContainerData() {
        @Override public int get(int i) { return switch (i) { case 0 -> phase; case 1 -> timer; case 2 -> thrust; case 3 -> exploded ? 1 : 0; default -> 0; }; }
        @Override public void set(int i, int v) {}
        @Override public int getCount() { return 4; }
    };
    @Override public Component getDisplayName() { return Component.literal("Engine Test Stand"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) { return new StandMenu(id, inv, this); }
}
