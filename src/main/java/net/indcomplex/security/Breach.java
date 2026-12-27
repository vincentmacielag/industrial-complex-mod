/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.security;

import net.indcomplex.IndComplex;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Breaching charges. Plant on a block (right-click with the charge, any block: the event fires before the block's own use),
 * 4 s fuse with beeps, then a blast that hurts mobs but breaks no terrain. It removes doors, trapdoors, gates, bars, panes and glass
 * within 1 block, opens jail cells and VIP gates, and adds half the drill time to a vault door (2 charges open it).
 * Removed blocks come back after 10 minutes (saved), so towns heal.
 */
public final class Breach {
    private Breach() {}
    static final int FUSE = 80, RESTORE = 12000;
    private record Armed(ServerLevel l, BlockPos pos, Direction face, long due, UUID by) {}
    private static final List<Armed> ARMED = new ArrayList<>();

    public static void init() {
        NeoForge.EVENT_BUS.addListener(Breach::use);
        NeoForge.EVENT_BUS.addListener(Breach::tick);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> ARMED.clear());
    }

    private static void use(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getItemStack().getItem() instanceof BreachingChargeItem)) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        if (!(e.getEntity() instanceof ServerPlayer p) || !(e.getLevel() instanceof ServerLevel l)) return;
        if (plant(p, e.getPos(), e.getFace() == null ? Direction.UP : e.getFace()) && !p.getAbilities().instabuild) e.getItemStack().shrink(1);
    }

    /** Arms a charge on pos (also /indc heist breach). False if one is already there. */
    public static boolean plant(ServerPlayer p, BlockPos pos, Direction face) {
        ServerLevel l = p.serverLevel();
        for (Armed a : ARMED) if (a.pos.equals(pos)) { p.displayClientMessage(Component.literal("A charge is already on that."), true); return false; }
        ARMED.add(new Armed(l, pos.immutable(), face, l.getGameTime() + FUSE, p.getUUID()));
        l.playSound(null, pos, SoundEvents.TRIPWIRE_ATTACH, SoundSource.BLOCKS, 1f, 1f);
        p.displayClientMessage(Component.literal("Charge planted: 4 seconds. Get back!").withStyle(ChatFormatting.RED, ChatFormatting.BOLD), true);
        return true;
    }

    private static void tick(ServerTickEvent.Post e) {
        if (!ARMED.isEmpty()) for (int i = ARMED.size() - 1; i >= 0; i--) {
            Armed a = ARMED.get(i);
            long left = a.due - a.l.getGameTime();
            Vec3 c = spot(a);
            if (left > 0) {
                int every = left > 40 ? 20 : left > 20 ? 10 : 4;
                if (left % every == 0) {
                    a.l.playSound(null, a.pos, SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.BLOCKS, 1.2f, 2f);
                    a.l.sendParticles(net.minecraft.core.particles.DustParticleOptions.REDSTONE, c.x, c.y, c.z, 3, 0.05, 0.05, 0.05, 0);
                }
                continue;
            }
            ARMED.remove(i);
            try { blow(a); } catch (Exception ex) { IndComplex.LOG.warn("breach: blast failed", ex); }
        }
        ServerLevel ow = e.getServer().overworld();
        if (ow.getGameTime() % 200 == 0) Data.get(ow).restore(e.getServer());
    }

    private static Vec3 spot(Armed a) { return Vec3.atCenterOf(a.pos).add(a.face.getStepX() * 0.55, a.face.getStepY() * 0.55, a.face.getStepZ() * 0.55); }

    static boolean breakable(BlockState s) {
        Block b = s.getBlock();
        if (s.hasBlockEntity()) return false;
        return b instanceof DoorBlock || b instanceof TrapDoorBlock || b instanceof FenceGateBlock || b instanceof IronBarsBlock
                || b instanceof TransparentBlock || s.is(BlockTags.IMPERMEABLE) || b instanceof net.indcomplex.law.LawBlocks.BarrierBlock;
    }

    private static void blow(Armed a) {
        ServerLevel l = a.l;
        ServerPlayer by = l.getServer().getPlayerList().getPlayer(a.by);
        Vec3 c = spot(a);
        l.explode(null, c.x, c.y, c.z, 2.5f, Level.ExplosionInteraction.NONE);   // hurts, knocks back, no terrain damage
        l.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 1, 0, 0, 0, 0);
        l.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y, c.z, 25, 0.6, 0.6, 0.6, 0.02);
        int broke = 0; boolean special = false;
        Data d = Data.get(l);
        for (BlockPos q : BlockPos.betweenClosed(a.pos.offset(-1, -1, -1), a.pos.offset(1, 1, 1))) {
            BlockState s = l.getBlockState(q);
            Block b = s.getBlock();
            if (b instanceof CrackedVaultWallBlock) { broke += blowPatch(l, q, d); continue; }
            if (!special && (b instanceof VaultDoorBlock || b instanceof VaultFrameBlock)) {
                BlockPos ctl = b instanceof VaultFrameBlock ? VaultFrameBlock.controller(s, q) : q.immutable();
                if (l.getBlockEntity(ctl) instanceof VaultDoorBlockEntity v) { v.breach(by); special = true; }
                continue;
            }
            if (!special && b instanceof net.indcomplex.law.LawBlocks.CellDoorBlock && !s.getValue(net.indcomplex.law.LawBlocks.CellDoorBlock.OPEN)) {
                net.indcomplex.law.Arrest.openCell(l, net.indcomplex.law.LawBlocks.CellDoorBlock.lower(s, q), by, "breach");
                special = true; continue;
            }
            if (b instanceof net.indcomplex.casino.VipGateBlock && !s.getValue(net.indcomplex.casino.VipGateBlock.OPEN)) {
                d.add(q.immutable(), s, l.getGameTime() + RESTORE);
                l.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16); broke++; continue;
            }
            if (breakable(s)) {
                d.add(q.immutable(), s, l.getGameTime() + RESTORE);
                l.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16);
                l.levelEvent(2001, q, Block.getId(s));   // break particles + sound
                broke++;
            }
        }
        if (by != null) {
            try { Wanted.because(by, "you set off a breaching charge"); Alarms.raise(l, a.pos, by, 50, true, 3); } catch (Exception ex) { Wanted.raise(by, 3, 0); }
        }
        IndComplex.LOG.info("breach: blast at {} broke {} blocks{}", a.pos.toShortString(), broke, special ? " + opened a vault/cell" : "");
    }

    private static int blowPatch(ServerLevel l, BlockPos start, Data d) {
        java.util.ArrayDeque<BlockPos> q = new java.util.ArrayDeque<>();
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        q.add(start.immutable()); seen.add(start.immutable());
        int n = 0;
        while (!q.isEmpty() && seen.size() <= 30) {
            BlockPos p = q.poll();
            BlockState s = l.getBlockState(p);
            if (!(s.getBlock() instanceof CrackedVaultWallBlock)) continue;
            d.add(p, s, l.getGameTime() + RESTORE);
            l.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            l.levelEvent(2001, p, Block.getId(s));
            n++;
            for (Direction dir : Direction.values()) { BlockPos o = p.relative(dir); if (l.getBlockState(o).getBlock() instanceof CrackedVaultWallBlock && seen.add(o)) q.add(o); }
        }
        return n;
    }

    /** Blocks taken out by charges, put back after RESTORE ticks if the spot is still empty. */
    public static final class Data extends SavedData {
        final ListTag list = new ListTag();
        static Data get(ServerLevel l) {
            return l.getServer().overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load), "indc_breach");
        }
        static Data load(CompoundTag t, HolderLookup.Provider r) { Data d = new Data(); d.list.addAll(t.getList("l", 10)); return d; }
        void add(BlockPos p, BlockState s, long due) {
            CompoundTag t = new CompoundTag(); t.putLong("pos", p.asLong()); t.put("st", NbtUtils.writeBlockState(s)); t.putLong("due", due);
            t.putString("dim", "minecraft:overworld"); list.add(t); setDirty();
        }
        void restore(net.minecraft.server.MinecraftServer srv) {
            if (list.isEmpty()) return;
            ServerLevel l = srv.overworld();
            long gt = l.getGameTime();
            for (int i = list.size() - 1; i >= 0; i--) {
                CompoundTag t = list.getCompound(i);
                if (gt < t.getLong("due")) continue;
                BlockPos p = BlockPos.of(t.getLong("pos"));
                if (!net.indcomplex.core.ChunkGate.has(l, p)) continue;
                BlockState s = NbtUtils.readBlockState(l.holderLookup(Registries.BLOCK), t.getCompound("st"));
                if (l.getBlockState(p).isAir()) l.setBlock(p, s, 2 | 16);
                list.remove(i); setDirty();
            }
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) { t.put("l", list.copy()); return t; }
    }
}
