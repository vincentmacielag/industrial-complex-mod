/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.crime;

import com.mojang.serialization.MapCodec;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

public class CaseBlock extends Block {
    public static final MapCodec<CaseBlock> CODEC = simpleCodec(CaseBlock::new);
    public static final BooleanProperty BROKEN = BooleanProperty.create("broken");
    public static final EnumProperty<Kind> KIND = EnumProperty.create("kind", Kind.class);
    private static final VoxelShape SHAPE = Shapes.block();
    private static final Map<UUID, long[]> CONFIRM = new HashMap<>();   // player -> {pos, until}

    public enum Kind implements StringRepresentable {
        RING("ring", () -> Jewelry.RING.get(), "Diamond ring"), NECKLACE("necklace", () -> Jewelry.NECKLACE.get(), "Ruby necklace"),
        WATCH("watch", () -> Jewelry.WATCH.get(), "Gold watch"), GEM("gem", () -> Jewelry.GEM.get(), "Cut diamond"),
        PHONE("phone", () -> Jewelry.PHONE.get(), "Smartphone"), LAPTOP("laptop", () -> Jewelry.LAPTOP.get(), "Laptop");
        final String id; final Supplier<Item> item; public final String label;
        Kind(String id, Supplier<Item> item, String label) { this.id = id; this.item = item; this.label = label; }
        @Override public String getSerializedName() { return id; }
        public Item item() { return item.get(); }
        public static Kind byName(String n) { for (Kind k : values()) if (k.id.equals(n)) return k; return RING; }
    }

    public CaseBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(BROKEN, false).setValue(KIND, Kind.RING));
    }
    @Override protected MapCodec<? extends Block> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(BROKEN, KIND); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return SHAPE; }
    @Override public int getLightEmission(BlockState s, BlockGetter l, BlockPos p) { return s.getValue(BROKEN) ? 0 : 10; }

    static long price(Kind k) { return ((Jewelry.Goods) k.item()).value; }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult hit) {
        if (l.isClientSide) return InteractionResult.SUCCESS;
        if (!(pl instanceof ServerPlayer sp)) return InteractionResult.CONSUME;
        Kind k = s.getValue(KIND);
        if (s.getValue(BROKEN)) { sp.displayClientMessage(Component.literal("Smashed. It will be restocked soon.").withStyle(ChatFormatting.GRAY), true); return InteractionResult.CONSUME; }
        long now = l.getGameTime();
        long[] c = CONFIRM.get(sp.getUUID());
        if (Hooks.isWanted.is(sp)) { sp.displayClientMessage(Component.literal("The clerk won't sell to someone the police are looking for.").withStyle(ChatFormatting.RED), true); return InteractionResult.CONSUME; }
        if (c != null && c[0] == p.asLong() && c[1] > now) {
            CONFIRM.remove(sp.getUUID());
            long price = price(k);
            if (!Hooks.charge.charge(sp, price, k.label)) {
                sp.displayClientMessage(Component.literal("Not enough money: " + k.label + " costs $" + String.format("%,d", price) + ".").withStyle(ChatFormatting.RED), true);
                return InteractionResult.CONSUME;
            }
            ItemStack it = new ItemStack(k.item());
            if (!sp.getInventory().add(it)) sp.drop(it, false);
            l.playSound(null, p, ModSounds.CASH_REGISTER.get(), SoundSource.BLOCKS, 1f, 1f);
            sp.displayClientMessage(Component.literal("Bought: " + k.label + " for $" + String.format("%,d", price)).withStyle(ChatFormatting.GREEN), true);
        } else {
            CONFIRM.put(sp.getUUID(), new long[]{p.asLong(), now + 120});
            sp.displayClientMessage(Component.literal(k.label + ": $" + String.format("%,d", price(k)) + "  (right-click again to buy)").withStyle(ChatFormatting.GOLD), true);
        }
        return InteractionResult.CONSUME;
    }

    /** Players smash the case instead of removing it. */
    @Override public boolean onDestroyedByPlayer(BlockState s, Level l, BlockPos p, Player pl, boolean willHarvest, FluidState fluid) {
        if (l.isClientSide || !(l instanceof ServerLevel sl)) return false;
        if (s.getValue(BROKEN)) return super.onDestroyedByPlayer(s, l, p, pl, willHarvest, fluid);
        if (pl.isCreative() && pl.isShiftKeyDown()) return super.onDestroyedByPlayer(s, l, p, pl, willHarvest, fluid);   // builders can remove it
        smash(sl, p, s, pl instanceof ServerPlayer sp ? sp : null);
        return false;
    }

    /** Break the glass: drops the stolen item, registers the restock, raises the alarm for a player. */
    public static ItemStack smash(ServerLevel l, BlockPos p, BlockState s, ServerPlayer culprit) {
        Kind k = s.getValue(KIND);
        l.setBlock(p, s.setValue(BROKEN, true), 3);
        l.playSound(null, p, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 1.4f, 1f);
        ItemStack loot = Jewelry.stolen(k.item(), 1);
        ItemEntity ie = new ItemEntity(l, p.getX() + 0.5, p.getY() + 0.6, p.getZ() + 0.5, loot);
        ie.setDeltaMovement(0, 0.15, 0);
        l.addFreshEntity(ie);
        CrimeData d = CrimeData.get(l.getServer());
        CrimeData.Regen r = new CrimeData.Regen(); r.pos = p.asLong(); r.kind = k.id; r.due = l.getGameTime() + CrimeConfig.restockTicks();
        d.regens.add(r); d.setDirty();
        if (culprit != null) {
            net.indcomplex.security.Wanted.because(culprit, "you smashed a jewelry case");
            Hooks.alarm.raise(l, p, culprit, 40);
            culprit.displayClientMessage(Component.literal("Case smashed! Get out before the police come.").withStyle(ChatFormatting.RED), true);
            Hooks.postNews.post(l, "heist", Component.literal("Jewelry store smash-and-grab: " + culprit.getName().getString() + " is wanted"), p);
        }
        return loot;
    }

    /** Called every few seconds: put smashed cases back. */
    static void restock(ServerLevel ow) {
        CrimeData d = CrimeData.get(ow.getServer());
        if (d.regens.isEmpty()) return;
        long gt = ow.getGameTime();
        boolean dirty = false;
        for (var it = d.regens.iterator(); it.hasNext(); ) {
            CrimeData.Regen r = it.next();
            if (r.due > gt) continue;
            BlockPos p = BlockPos.of(r.pos);
            if (!net.indcomplex.core.ChunkGate.has(ow, p)) continue;
            BlockState cur = ow.getBlockState(p);
            if (cur.isAir() || (cur.getBlock() instanceof CaseBlock && cur.getValue(BROKEN)))
                ow.setBlock(p, Crime.CASE.get().defaultBlockState().setValue(KIND, Kind.byName(r.kind)), 3);
            it.remove(); dirty = true;
        }
        if (dirty) d.setDirty();
    }
}
