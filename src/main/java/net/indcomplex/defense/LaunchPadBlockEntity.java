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
import net.indcomplex.machine.Multiblock;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.UUID;

/** Launch pad controller: holds the rocket + payload, runs the T-10 countdown, spawns the rocket entity. */
public class LaunchPadBlockEntity extends MultiblockBlockEntity implements MenuProvider {
    public static final int IDLE = 0, COUNTDOWN = 1, LAUNCHED = 2;
    public static final int PAD_BASE = 56, COUNT_TICKS = 200, IGNITE_AT = 40, RESET_TICKS = 260;

    public final ItemStackHandler inv = new ItemStackHandler(2) {
        @Override protected void onContentsChanged(int slot) { sync(); }
        @Override public boolean isItemValid(int slot, ItemStack s) {
            return slot == 0 ? s.is(DefItems.ORBITAL_ROCKET.get()) : Perks.perkFor(s.getItem()) != null;
        }
        @Override public int getSlotLimit(int slot) { return 1; }
    };
    public int phase, countdown = -1, sinceLaunch;
    private UUID starter;
    /** Who last started a launch here, or null. */
    public UUID starter() { return starter; }

    public LaunchPadBlockEntity(BlockPos pos, BlockState state) { super(Defense.PAD_BE.get(), pos, state); }

    public boolean rocketOnPad() { return !inv.getStackInSlot(0).isEmpty() && phase != LAUNCHED; }
    @Override public boolean animActive() { return phase == COUNTDOWN; }
    @Override public float animProgress(float pt) { return phase == COUNTDOWN ? 1f - (countdown - pt) / COUNT_TICKS : 0f; }

    /** Engine flame strength 0..1 while the rocket is still held on the pad. */
    public float flame(float pt) {
        if (phase != COUNTDOWN) return 0f;
        float left = countdown - pt;
        return left > IGNITE_AT ? 0f : Math.min(1f, (IGNITE_AT - left) / 30f);
    }
    /** Service tower arms swung away, 0 (attached) .. 1 (clear). Index staggers the three arms. */
    public float armOpen(int arm, float pt) {
        if (phase == LAUNCHED) return 1f;
        if (phase == IDLE) return rocketOnPad() ? 0f : 1f;
        float left = countdown - pt;
        float start = 150 - arm * 14;   // T-7.5s, T-6.8s, T-6.1s
        return Math.max(0f, Math.min(1f, (start - left) / 40f));
    }

    public Vec3 base() { return DefMath.toWorld(worldPosition, facing(), MachineType.LAUNCH_PAD, 120, PAD_BASE, 120); }

    public void startCountdown(ServerPlayer p) {
        if (phase != IDLE) return;
        if (inv.getStackInSlot(0).isEmpty()) { p.displayClientMessage(Component.literal("Load an orbital rocket first"), true); return; }
        starter = p.getUUID();
        phase = COUNTDOWN; countdown = COUNT_TICKS;
        p.displayClientMessage(Component.literal(inv.getStackInSlot(1).isEmpty() ? "Warning: no payload loaded. Counting down anyway." : "Countdown started"), true);
        sync();
    }
    public void abort(ServerPlayer p) {
        if (phase != COUNTDOWN || countdown < IGNITE_AT + 10) { if (phase == COUNTDOWN) p.displayClientMessage(Component.literal("Too late to abort"), true); return; }
        phase = IDLE; countdown = -1;
        broadcast(Component.literal("Launch aborted"), Component.empty());
        sync();
    }

    private void broadcast(Component title, Component sub) {
        if (!(level instanceof ServerLevel sl)) return;
        Vec3 c = base();
        for (ServerPlayer p : sl.players()) if (p.distanceToSqr(c) < 320 * 320) {
            p.connection.send(new ClientboundSetTitlesAnimationPacket(0, 18, 6));
            p.connection.send(new ClientboundSetSubtitleTextPacket(sub));
            p.connection.send(new ClientboundSetTitleTextPacket(title));
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, LaunchPadBlockEntity be) {
        ServerLevel sl = (ServerLevel) level;
        if (be.phase == COUNTDOWN) {
            if (be.countdown % 20 == 0 && be.countdown > 0 && be.countdown <= COUNT_TICKS)
                be.broadcast(Component.literal("T-" + (be.countdown / 20)), Component.literal(be.countdown == COUNT_TICKS ? "Launch sequence started" : be.countdown <= 60 ? "Clear the pad!" : "Terminal count"));
            if (be.countdown == IGNITE_AT) {
                Vec3 b = be.base();
                sl.playSound(null, b.x, b.y, b.z, ModSounds.ROCKET_LAUNCH.get(), SoundSource.AMBIENT, 40f, 0.8f);
            }
            if (be.countdown-- <= 0) be.liftoff(sl);
        } else if (be.phase == IDLE && level.getGameTime() % 100 == 0) {
            net.indcomplex.satellite.Retired.pad(sl, be);   // 043: bought back
        } else if (be.phase == LAUNCHED) {
            if (++be.sinceLaunch > RESET_TICKS) { be.phase = IDLE; be.countdown = -1; be.sync(); }
        }
    }

    private void liftoff(ServerLevel sl) {
        ItemStack rocket = inv.getStackInSlot(0);
        Vec3 b = base();
        OrbitalRocketEntity e = Defense.ROCKET.get().create(sl);
        if (e != null && !rocket.isEmpty()) {
            e.setPos(b.x, b.y, b.z);
            e.setup(inv.getStackInSlot(1).copy(), starter);
            sl.addFreshEntity(e);
        }
        broadcast(Component.literal("LIFTOFF"), Component.literal("All engines running"));
        inv.setStackInSlot(0, ItemStack.EMPTY);
        inv.setStackInSlot(1, ItemStack.EMPTY);
        phase = LAUNCHED; sinceLaunch = 0; countdown = 0;
        sync();
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, LaunchPadBlockEntity be) {
        be.clientTicks++;
        if (be.phase == COUNTDOWN && be.countdown > 0) be.countdown--;
        else if (be.phase == LAUNCHED) be.sinceLaunch++;
        net.indcomplex.client.defense.DefenseClient.padEffects(be);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.put("inv", inv.serializeNBT(reg));
        tag.putInt("phase", phase); tag.putInt("cd", countdown); tag.putInt("since", sinceLaunch);
        if (starter != null) tag.putUUID("starter", starter);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        inv.deserializeNBT(reg, tag.getCompound("inv"));
        phase = tag.getInt("phase"); countdown = tag.contains("cd") ? tag.getInt("cd") : -1; sinceLaunch = tag.getInt("since");
        if (tag.hasUUID("starter")) starter = tag.getUUID("starter");
    }

    public final ContainerData data = new ContainerData() {
        @Override public int get(int i) { return i == 0 ? phase : i == 1 ? countdown : 0; }
        @Override public void set(int i, int v) {}
        @Override public int getCount() { return 2; }
    };
    @Override public Component getDisplayName() { return Component.literal("Launch Pad"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) { return new PadMenu(id, inv, this); }
}
