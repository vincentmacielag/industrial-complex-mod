/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.casino;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.Map;

public final class CasinoCrime {
    private CasinoCrime() {}
    public static final String COMPANY = "golden_spindle";
    private static final Map<Long, Long> TILL_EMPTY_UNTIL = new HashMap<>();   // till pos -> game time it refills (resets on restart: full tills)

    public static void init() {
        NeoForge.EVENT_BUS.addListener(CasinoCrime::died);
        NeoForge.EVENT_BUS.addListener(CasinoCrime::tick);
    }

    public static boolean staff(IndustrialNpc n) { return COMPANY.equals(n.company()); }

    private static int restock() { return net.indcomplex.crime.CrimeConfig.restockTicks(); }

    /** True when the player is on the staff side of a cashier window (the window faces its customers). */
    public static boolean behind(ServerPlayer p, BlockPos pos, BlockState st) {
        Direction f = st.getValue(GameBlock.FACING);
        Vec3 d = p.position().subtract(Vec3.atCenterOf(pos));
        return d.x * f.getStepX() + d.z * f.getStepZ() < -0.3;
    }

    /** Called before the normal cashier screen. True = it was a robbery (handled). */
    public static boolean tryRobTill(ServerPlayer p, BlockPos pos, BlockState st) {
        if (!behind(p, pos, st)) return false;
        ServerLevel l = p.serverLevel();
        long gt = l.getGameTime();
        long until = TILL_EMPTY_UNTIL.getOrDefault(pos.asLong(), 0L);
        if (gt < until) {
            p.displayClientMessage(Component.literal("This till is empty. Back in " + Math.max(1, (until - gt) / 1200) + " min.").withStyle(ChatFormatting.GRAY), true);
            return true;
        }
        int amount = 150 + l.random.nextInt(301);   // $150-450 in chips
        dropChips(l, p.position().add(0, 0.5, 0), amount);
        TILL_EMPTY_UNTIL.put(pos.asLong(), gt + restock());
        l.playSound(null, pos, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 1f, 1.2f);
        p.displayClientMessage(Component.literal("Till robbed: $" + amount + " in chips").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
        try { net.indcomplex.security.Wanted.because(p, "you robbed the casino"); net.indcomplex.security.Alarms.raise(l, pos, p, 40, false, 2); } catch (Exception ex) { net.indcomplex.security.Wanted.raise(p, 2, 0); }
        IndComplex.LOG.info("casino: till robbed at {} for {}", pos.toShortString(), amount);
        return true;
    }

    /** Spills chips worth about `amount` as item stacks (largest denominations first). */
    public static void dropChips(ServerLevel l, Vec3 at, int amount) {
        int left = amount;
        for (int d : Chips.DENOMS) {
            if (d > 100) continue;   // no $1000 chips from tills or pockets
            int n = left / d; left -= n * d;
            if (n <= 0) continue;
            var it = Casino.CHIPS.get(d);
            if (it == null) continue;
            ItemEntity e = new ItemEntity(l, at.x, at.y, at.z, new ItemStack(it.get(), Math.min(64, n)));
            e.setDefaultPickUpDelay();
            l.addFreshEntity(e);
        }
    }

    private static void died(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof IndustrialNpc n) || !(n.level() instanceof ServerLevel l) || !staff(n)) return;
        int amount = n.role().equals("cashier") ? 80 + l.random.nextInt(121) : 30 + l.random.nextInt(71);   // cashier $80-200, dealer $30-100
        dropChips(l, n.position().add(0, 0.6, 0), amount);
        if (e.getSource().getEntity() instanceof ServerPlayer p) net.indcomplex.security.Wanted.raise(p, 2, 0, "you killed a casino worker");
        BlockPos home = n.homePos() == null || n.homePos().equals(BlockPos.ZERO) ? n.blockPosition() : n.homePos();
        Data.get(l).add(home, n.role(), l.getGameTime() + restock());
        IndComplex.LOG.info("casino: {} killed at {}, back in {} s", n.role(), home.toShortString(), restock() / 20);
    }

    private static void tick(ServerTickEvent.Post e) {
        ServerLevel ow = e.getServer().overworld();
        if (ow.getGameTime() % 100 != 0) return;
        Data d = Data.get(ow);
        if (d.list.isEmpty()) return;
        long gt = ow.getGameTime();
        for (int i = d.list.size() - 1; i >= 0; i--) {
            CompoundTag t = d.list.getCompound(i);
            if (gt < t.getLong("due")) continue;
            BlockPos p = BlockPos.of(t.getLong("pos"));
            if (!net.indcomplex.core.ChunkGate.hasBlock(ow, p.getX(), p.getZ())) continue;   // wait until someone is near
            try { Hooks.spawnNpc.spawn(ow, p, COMPANY, t.getString("role")); } catch (Exception ex) { IndComplex.LOG.warn("casino: respawn failed", ex); }
            d.list.remove(i); d.setDirty();
        }
    }

    public static final class Data extends SavedData {
        final ListTag list = new ListTag();
        static Data get(ServerLevel l) {
            return l.getServer().overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load), "indc_casino_staff");
        }
        static Data load(CompoundTag t, HolderLookup.Provider r) { Data d = new Data(); d.list.addAll(t.getList("l", 10)); return d; }
        void add(BlockPos p, String role, long due) {
            CompoundTag t = new CompoundTag(); t.putLong("pos", p.asLong()); t.putString("role", role); t.putLong("due", due); list.add(t); setDirty();
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) { t.put("l", list.copy()); return t; }
    }
}
