/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.minegear;

import net.indcomplex.armor.Armor;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.List;

/** Powered jackhammer: a very fast pickaxe that runs on a small internal buffer, topped up from a Power Cell in your inventory. Sneak + right-click toggles 3-wide mode. */
public class JackhammerItem extends PickaxeItem {
    public static final int BUFFER = 3000, COST = 12;
    private static boolean busy;   // guards the neighbour breaks against re-entry

    public JackhammerItem(Tier t, Properties p) { super(t, p); }

    static int charge(ItemStack s) { return s.getOrDefault(Armor.ENERGY.get(), 0); }
    static void setCharge(ItemStack s, int v) { s.set(Armor.ENERGY.get(), Mth.clamp(v, 0, BUFFER)); }
    static boolean wide(ItemStack s) { CustomData d = s.get(DataComponents.CUSTOM_DATA); return d != null && d.copyTag().getBoolean("wide"); }

    @Override public boolean isBarVisible(ItemStack s) { return true; }
    @Override public int getBarWidth(ItemStack s) { return Math.round(13f * charge(s) / BUFFER); }
    @Override public int getBarColor(ItemStack s) { return Mth.hsvToRgb(0.1f + 0.35f * charge(s) / BUFFER, 0.9f, 1f); }

    @Override
    public float getDestroySpeed(ItemStack s, BlockState state) {
        float v = super.getDestroySpeed(s, state);
        return charge(s) > 0 ? v : Math.min(v, 1.5f);   // no charge: a heavy, weak pick
    }

    @Override
    public void inventoryTick(ItemStack s, Level level, Entity e, int slot, boolean sel) {
        if (level.isClientSide || !(e instanceof Player p) || e.tickCount % 10 != 0 || charge(s) >= BUFFER / 2) return;
        for (ItemStack c : p.getInventory().items) {
            if (!c.is(Armor.POWER_CELL.get())) continue;
            int have = Armor.energy(c);
            if (have <= 0) continue;
            int take = Math.min(have, BUFFER - charge(s));
            Armor.setEnergy(c, have - take);
            setCharge(s, charge(s) + take);
            return;
        }
    }

    @Override
    public boolean mineBlock(ItemStack s, Level level, BlockState state, BlockPos pos, LivingEntity miner) {
        boolean r = super.mineBlock(s, level, state, pos, miner);
        if (level.isClientSide || charge(s) <= 0) return r;
        setCharge(s, charge(s) - COST);
        ServerLevel sl = (ServerLevel) level;
        sl.playSound(null, pos, SoundEvents.PISTON_CONTRACT, SoundSource.PLAYERS, 0.6f, 1.9f);
        sl.playSound(null, pos, SoundEvents.NETHERITE_BLOCK_HIT, SoundSource.PLAYERS, 0.7f, 0.6f);
        sl.sendParticles(ParticleTypes.CRIT, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.2);
        sl.sendParticles(ParticleTypes.POOF, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 3, 0.25, 0.25, 0.25, 0.02);
        if (!busy && miner instanceof ServerPlayer sp && state.is(net.neoforged.neoforge.common.Tags.Blocks.ORES) && net.indcomplex.core.Lanes.on("jackvein")) vein(s, sl, state, pos, sp);
        else if (wide(s) && !busy && miner instanceof ServerPlayer sp) {
            HitResult hr = sp.pick(6.0, 1f, false);
            Direction face = hr instanceof BlockHitResult b ? b.getDirection() : Direction.UP;
            Direction side = face.getAxis().isVertical() ? sp.getDirection().getClockWise() : face.getClockWise();
            busy = true;
            try {
                for (int i = -1; i <= 1; i += 2) {
                    BlockPos q = pos.relative(side, i);
                    BlockState qs = level.getBlockState(q);
                    if (charge(s) <= 0 || qs.isAir() || qs.getDestroySpeed(level, q) < 0 || !s.isCorrectToolForDrops(qs) || !qs.is(BlockTags.MINEABLE_WITH_PICKAXE) || !level.mayInteract(sp, q)) continue;
                    sp.gameMode.destroyBlock(q);   // its mineBlock call below charges the buffer
                }
            } finally { busy = false; }
        }
        return r;
    }

    /** jackvein: an ore takes connected ore of its kind along, VEIN blocks with the first. Each one is broken like by hand: drops, claims, charge, wear. */
    static final int VEIN = 5;
    private static void vein(ItemStack s, ServerLevel level, BlockState first, BlockPos start, ServerPlayer sp) {
        String kind = kind(first);
        java.util.ArrayDeque<BlockPos> open = new java.util.ArrayDeque<>(java.util.List.of(start.immutable()));
        java.util.Set<BlockPos> seen = new java.util.HashSet<>(open);
        int broken = 1;
        busy = true;
        try {
            while (!open.isEmpty()) {
                BlockPos at = open.poll();
                for (BlockPos n : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) {
                    if (broken >= VEIN || charge(s) <= 0 || !sp.getMainHandItem().is(s.getItem())) return;
                    BlockPos q = n.immutable();
                    if (!seen.add(q) || !level.isLoaded(q)) continue;
                    BlockState qs = level.getBlockState(q);
                    if (!qs.is(net.neoforged.neoforge.common.Tags.Blocks.ORES) || !kind(qs).equals(kind) || !s.isCorrectToolForDrops(qs) || !level.mayInteract(sp, q)) continue;   // spawn protection and world border are not in destroyBlock
                    sp.gameMode.destroyBlock(q);
                    // counted by what is gone: a handler may take the block itself and cancel the break (town rebuild), destroyBlock then says false
                    if (level.getBlockState(q) != qs) { broken++; open.add(q); }
                }
            }
        } finally { busy = false; }
    }
    /** Stone and deepslate ore of one metal are one vein. */
    private static String kind(BlockState b) { return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b.getBlock()).toString().replace("deepslate_", ""); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
        ItemStack s = p.getItemInHand(hand);
        if (!p.isShiftKeyDown()) return InteractionResultHolder.pass(s);
        if (!level.isClientSide) {
            boolean w = !wide(s);
            CustomData.update(DataComponents.CUSTOM_DATA, s, t -> t.putBoolean("wide", w));
            p.displayClientMessage(Component.literal(w ? "Jackhammer: 3-wide mode" : "Jackhammer: single mode"), true);
            level.playSound(null, p.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.8f, w ? 1.5f : 1.0f);
        }
        return InteractionResultHolder.sidedSuccess(s, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext c, List<Component> tip, TooltipFlag f) {
        tip.add(Component.literal("Charge: " + Math.round(100f * charge(s) / BUFFER) + "%   Mode: " + (wide(s) ? "3-wide" : "single")).withStyle(charge(s) > 0 ? ChatFormatting.GREEN : ChatFormatting.RED));
        tip.add(Component.literal("Fast on stone and ore. Recharges itself from a Power Cell in your inventory.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("One hit on ore takes up to " + VEIN + " connected blocks of the vein.").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("Sneak + right-click: toggle 3-wide mode.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
