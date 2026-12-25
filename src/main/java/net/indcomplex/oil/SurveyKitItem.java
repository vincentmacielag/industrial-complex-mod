/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.oil;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Right-click: reads the ground under you (oil here: rich / fair / none) and points to the nearest deposit. */
public class SurveyKitItem extends Item {
    public SurveyKitItem(Properties p) { super(p); }

    static String compass(double dx, double dz) {
        double a = Math.toDegrees(Math.atan2(dz, dx));      // 0 = +x (east), 90 = +z (south)
        String[] n = {"east", "south-east", "south", "south-west", "west", "north-west", "north", "north-east"};
        return n[(int) Math.floorMod(Math.round(a / 45.0), 8L)];
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        if (level.isClientSide || !(level instanceof ServerLevel lv)) return InteractionResultHolder.success(st);
        if (player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.pass(st);
        player.getCooldowns().addCooldown(this, 20);
        BlockPos p = player.blockPosition();
        double here = OilField.richnessAt(lv, p.getX(), p.getZ());
        OilField.Deposit d = OilField.nearest(lv, p, 700);
        StringBuilder sb = new StringBuilder("Survey: oil here: " + OilField.label(here));
        if (d != null) {
            double dist = Math.hypot(d.x() - p.getX(), d.z() - p.getZ());
            if (here >= 0.2 && dist < d.r()) sb.append(". You are on the field (centre ").append((int) dist).append(" m ").append(compass(d.x() - p.getX(), d.z() - p.getZ())).append(")");
            else sb.append(". Nearest deposit: ").append((int) dist).append(" m ").append(compass(d.x() - p.getX(), d.z() - p.getZ()))
                    .append(" (").append(OilField.label(d.peak())).append(")");
        } else sb.append(". No deposit within 700 m");
        net.indcomplex.oil.site.OilPlots.Plot plot = net.indcomplex.core.Lanes.on("oil") && lv.dimension() == Level.OVERWORLD ? net.indcomplex.oil.site.OilPlots.at(p.getX(), p.getZ()) : null;
        if (plot != null) sb.append(net.indcomplex.oil.site.OilSites.get(lv.getServer()).sites.containsKey(plot.id())
                ? ". This is a sold oil plot: its whole pumpjack field is sure oil" : ". This is an oil plot for sale, see /oilplots");
        player.displayClientMessage(Component.literal(sb.toString()), false);
        return InteractionResultHolder.success(st);
    }
}
