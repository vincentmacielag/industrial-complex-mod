/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.machine;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;

import java.util.List;

/** Places a whole multi-block machine; refuses if the footprint isn't clear. */
public class MultiblockItem extends BlockItem {
    public MultiblockItem(Block block, Properties props) { super(block, props.stacksTo(1)); }

    @Override
    public InteractionResult place(BlockPlaceContext ctx) {
        if (getBlock() instanceof MultiblockControllerBlock mb) {
            Direction f = ctx.getHorizontalDirection().getOpposite();
            if (!ctx.canPlace() || !mb.canFit(ctx.getLevel(), ctx.getClickedPos(), f, ctx)) {
                if (ctx.getPlayer() != null && !ctx.getLevel().isClientSide)
                    ctx.getPlayer().displayClientMessage(mb.sizeMessage().copy().withStyle(ChatFormatting.RED), true);
                return InteractionResult.FAIL;
            }
            // 043: every column it stands on, not only the block that was clicked
            if (ctx.getPlayer() instanceof net.minecraft.server.level.ServerPlayer sp)
                for (net.minecraft.core.BlockPos p : Multiblock.cells(ctx.getClickedPos(), f, mb.type))
                    if (p.getY() == ctx.getClickedPos().getY() && !net.indcomplex.core.Hooks.canBuild.can(sp, p)) {
                        sp.displayClientMessage(net.minecraft.network.chat.Component.literal("Part of it would stand on land where you may not build.").withStyle(ChatFormatting.RED), true);
                        sp.containerMenu.sendAllDataToRemote();
                        return InteractionResult.FAIL;
                    }
        }
        return super.place(ctx);
    }

    @Override public Component getName(ItemStack stack) {
        net.indcomplex.machine.brand.Brand b = net.indcomplex.machine.brand.Brands.of(stack);
        return b.plain() ? super.getName(stack) : Component.literal(b.display + " ").append(super.getName(stack));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        if (getBlock() instanceof MultiblockControllerBlock mb) {
            MachineType t = mb.type;
            net.indcomplex.machine.brand.Brand br = net.indcomplex.machine.brand.Brands.of(stack);
            if (!br.plain()) { tip.add(Component.literal(br.line).withStyle(ChatFormatting.AQUA)); tip.add(Component.literal(br.best + ". " + br.weak).withStyle(ChatFormatting.GRAY)); }
            if (t == MachineType.GEN_WIND || t == MachineType.GEN_STEAM || t == MachineType.GEN_GAS)
                tip.add(Component.literal("Its turbine set is made on the Robotic Assembly Line").withStyle(ChatFormatting.GRAY));
            if (t.kind.production() && t.kind != MachineType.Kind.ASSEMBLY)
                tip.add(Component.literal("Takes parts up to size " + net.indcomplex.machine.brand.Sizing.max(t).tag).withStyle(ChatFormatting.GRAY));
            if (t == MachineType.GEN_STEAM && net.indcomplex.power.TurbinePump.in(stack)) tip.add(Component.literal("Water pump fitted: needs no water buckets").withStyle(ChatFormatting.AQUA));   // 043
            tip.add(Component.literal("Size: " + t.w + " wide x " + t.d + " deep x " + t.h + " tall").withStyle(ChatFormatting.GRAY));
            { String lot = net.indcomplex.aero.AeroGate.needText(t); if (lot != null) tip.add(Component.literal(lot).withStyle(ChatFormatting.GOLD)); }
            if (t.kind.production()) {
                tip.add(Component.literal("Tier " + t.tier + " " + t.kind.name().toLowerCase() + " machine, speed x" + t.speed).withStyle(ChatFormatting.GRAY));
                tip.add(Component.literal("Parts per cycle: " + t.batch).withStyle(ChatFormatting.GRAY));
                tip.add(Component.literal(Jobs.forMachine(t).size() + " parts it can make").withStyle(ChatFormatting.DARK_GRAY));
            }
            String mk = MakesIndex.makes(t, Holder.shift() ? 0 : 6);
            if (!mk.isEmpty()) {
                tip.add(Component.literal("Makes: " + mk).withStyle(ChatFormatting.GREEN));
                if (!Holder.shift() && MakesIndex.itemsFor(t).size() > 6) tip.add(Component.literal("Hold SHIFT for the full list").withStyle(ChatFormatting.DARK_GRAY));
            }
            tip.add(Component.literal("Places to your right and away from you").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    /** Client-only shift check kept in its own class so servers never load the GUI class. */
    private static final class Holder {
        static boolean shift() {
            if (net.neoforged.fml.loading.FMLEnvironment.dist != net.neoforged.api.distmarker.Dist.CLIENT) return false;
            return net.minecraft.client.gui.screens.Screen.hasShiftDown();
        }
    }
}
