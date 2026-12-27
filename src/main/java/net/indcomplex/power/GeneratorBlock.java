/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.power;

import com.mojang.serialization.MapCodec;
import net.indcomplex.core.Hooks;
import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockControllerBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class GeneratorBlock extends MultiblockControllerBlock {
    public GeneratorBlock(MachineType t, Properties p) { super(t, p); }
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(p -> new GeneratorBlock(type, p)); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new GeneratorBE(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> t) {
        return level.isClientSide ? createTickerHelper(t, Power.GEN_BE.get(), GeneratorBE::clientTick) : createTickerHelper(t, Power.GEN_BE.get(), GeneratorBE::serverTick);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty() || !(level.getBlockEntity(pos) instanceof GeneratorBE be)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level.isClientSide) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!Hooks.canBuild.can(player, pos)) { player.displayClientMessage(Component.literal("This generator is on someone else's property."), true); return ItemInteractionResult.CONSUME; }
        Gen g = be.gen;
        if (Wear.on() && Wear.wears(g) && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().startsWith("service_kit_")) {
            String need = Wear.kit(g);
            if (!net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().equals(need)) {
                player.displayClientMessage(Component.literal("The " + g.type.display + " takes a " + new ItemStack(Wear.item(need)).getHoverName().getString() + "."), true);
            } else if (be.serviceTicks < 1200) {
                player.displayClientMessage(Component.literal("This generator was just serviced."), true);
            } else {
                if (!player.isCreative()) stack.shrink(1);
                be.serviceTicks = 0; be.setChanged(); be.sync();
                level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.5f, 1.4f);
                player.displayClientMessage(Component.literal("Serviced the " + g.type.display + ": next service in " + PowerNet.timeText(Wear.due()) + " of running."), true);
            }
            return ItemInteractionResult.CONSUME;
        }
        if (g.free) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;      // no fuel to add: open the screen
        String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        if (id.equals("indcomplex:jerrycan")) {
            int lit = net.indcomplex.vehicles2.JerrycanItem.litres(stack);
            if (g.litreTicks() <= 0 || g == Gen.PORTABLE && false) { player.displayClientMessage(Component.literal("This generator does not burn fuel from a jerrycan."), true); return ItemInteractionResult.CONSUME; }
            if (lit <= 0) { player.displayClientMessage(Component.literal("The jerrycan is empty."), true); return ItemInteractionResult.CONSUME; }
            int used = be.addLitres(lit);
            if (used <= 0) { player.displayClientMessage(Component.literal("The tank is full."), true); return ItemInteractionResult.CONSUME; }
            net.indcomplex.vehicles2.JerrycanItem.set(stack, lit - used);
            done(level, pos, be, player, "Poured " + used + " L in");
            return ItemInteractionResult.CONSUME;
        }
        if (stack.is(Items.WATER_BUCKET)) {
            if (g != Gen.STEAM) { player.displayClientMessage(Component.literal("Only the steam turbine takes water."), true); return ItemInteractionResult.CONSUME; }
            if (be.addFuel(stack, true) == 0) { player.displayClientMessage(Component.literal(be.pump ? "The water pump keeps the boiler full. It needs no buckets." : "The boiler is full of water."), true); return ItemInteractionResult.CONSUME; }
            if (!player.isCreative()) player.setItemInHand(hand, new ItemStack(Items.BUCKET));
            done(level, pos, be, player, "Filled the boiler");
            return ItemInteractionResult.CONSUME;
        }
        int n = be.addFuel(stack, false);
        if (n <= 0 && g.burnTicks(stack) <= 0) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;   // not a fuel: open the screen
        if (n <= 0) {
            player.displayClientMessage(Component.literal(be.fuel >= g.cap ? "The tank is full." : g.type.display + " takes: " + g.fuelText + "."), true);
            return ItemInteractionResult.CONSUME;
        }
        if (!player.isCreative()) stack.shrink(n);
        done(level, pos, be, player, "Added " + n + " to");
        return ItemInteractionResult.CONSUME;
    }

    private static void done(Level level, BlockPos pos, GeneratorBE be, Player player, String what) {
        level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.7f, 0.8f);
        be.sync();
        player.displayClientMessage(Component.literal(what + " the " + be.gen.type.display + ": " + PowerNet.timeText(be.fuel) + " of fuel."), true);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof GeneratorBE be) {
            PowerNet.openGen(sp, be);
            if (Wear.on() && Wear.wears(be.gen)) sp.sendSystemMessage(Component.literal(be.overdue()
                    ? "Service overdue: fuel use is doubled. Use a " + new ItemStack(Wear.item(Wear.kit(be.gen))).getHoverName().getString() + " on it."
                    : "Service due after " + PowerNet.timeText(Wear.due() - be.serviceTicks) + " of running."));
        }
        return InteractionResult.CONSUME;
    }

    // 043: the water pump stays with the turbine
    @Override protected java.util.List<ItemStack> getDrops(BlockState s, net.minecraft.world.level.storage.loot.LootParams.Builder p) {
        var out = super.getDrops(s, p);
        if (p.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY) instanceof GeneratorBE be && be.pump)
            for (ItemStack i : out) if (i.is(asItem())) TurbinePump.put(i);
        return out;
    }
    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && type == MachineType.GEN_STEAM && TurbinePump.in(stack) && level.getBlockEntity(pos) instanceof GeneratorBE be) { be.pump = true; be.water = be.gen.cap; be.sync(); }
    }

    @Override
    protected void dropContents(Level level, BlockPos pos, BlockEntity be) {
        if (be instanceof GeneratorBE g && level instanceof ServerLevel sl) {
            for (var s : g.takeContents()) net.minecraft.world.Containers.dropItemStack(level, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, s);
            PowerGrid.removeGen(sl, pos, g.gen.range * 3 / 2);
        }
    }
}
