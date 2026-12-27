/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.property;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/** Only the owner and partners can break, place or use things inside a claimed lot or deed. Unsold lots and park infrastructure are locked too. */
public final class Protection {
    private Protection() {}

    private static PropertyData data(LevelAccessor la) {
        if (!(la instanceof ServerLevel lv) || lv.dimension() != Level.OVERWORLD) return null;
        return PropertyData.get(lv.getServer().overworld());
    }

    /** true = this column is covered by a claim or the park (the caller then checks membership). */
    public static boolean allowed(PropertyData d, Player p, BlockPos pos) {
        Boolean site = net.indcomplex.estate.Estate.access(p, pos);
        if (site != null) return site || Property.admin(p);
        if (net.indcomplex.prog3.Projects.protects(p.level(), pos)) return Property.admin(p);
        Claim c = d.claimAt(pos.getX(), pos.getZ());
        if (c != null) {
            if (c.owner != null && c.isMember(p.getUUID())) return true;
            return Property.admin(p);
        }
        if (d.inPark(pos.getX(), pos.getZ())) return Property.admin(p);
        return true;
    }

    public static boolean canBuild(Player p, BlockPos pos) {
        PropertyData d = data(p.level());
        return d == null || allowed(d, p, pos);
    }

    public static boolean protectedPos(PropertyData d, BlockPos pos) {
        return d.claimAt(pos.getX(), pos.getZ()) != null || d.inPark(pos.getX(), pos.getZ());
    }

    private static void deny(Player p, BlockPos pos, PropertyData d) {
        if (!(p instanceof ServerPlayer sp)) return;
        Claim c = d.claimAt(pos.getX(), pos.getZ());
        String msg = c == null ? "The Industrial Park is private property." : c.owner == null ? "This lot is for sale. Visit the Cornerstone Realty office." : "This is " + c.ownerLabel() + "'s property.";
        sp.displayClientMessage(Component.literal(msg), true);
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent e) {
        PropertyData d = data(e.getLevel());
        if (d == null) return;
        BlockPos at = net.indcomplex.sentry.GunPart.home(e.getLevel(), e.getPos());   // 043: a cell of a gun turret is protected like the turret
        if (!allowed(d, e.getPlayer(), at)) { e.setCanceled(true); deny(e.getPlayer(), at, d); }
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent e) {
        PropertyData d = data(e.getLevel());
        if (d == null) return;
        Entity ent = e.getEntity();
        if (ent instanceof Player p && !allowed(d, p, e.getPos())) { e.setCanceled(true); deny(p, e.getPos(), d); }
    }

    @SubscribeEvent
    public static void onUse(PlayerInteractEvent.RightClickBlock e) {
        if (e.getLevel().isClientSide) return;
        PropertyData d = data(e.getLevel());
        if (d == null) return;
        BlockPos p = e.getPos();
        // the realty desk and FOR SALE boards stay usable by everybody
        var b = e.getLevel().getBlockState(p).getBlock();
        if (b == Property.REALTY_DESK.get() || b == Property.FOR_SALE_SIGN.get() || b instanceof net.indcomplex.business.ShopCounterBlock) return;
        BlockPos target = p.relative(e.getFace() == null ? net.minecraft.core.Direction.UP : e.getFace());
        if (!allowed(d, e.getEntity(), p) || (e.getItemStack().getItem() instanceof net.minecraft.world.item.BlockItem && !allowed(d, e.getEntity(), target))) {
            e.setCanceled(true);
            deny(e.getEntity(), p, d);
        }
    }

    @SubscribeEvent
    public static void onLeftClick(PlayerInteractEvent.LeftClickBlock e) {
        if (e.getLevel().isClientSide) return;
        PropertyData d = data(e.getLevel());
        if (d == null) return;
        if (!allowed(d, e.getEntity(), net.indcomplex.sentry.GunPart.home(e.getLevel(), e.getPos()))) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate e) {
        PropertyData d = data(e.getLevel());
        if (d == null) return;
        e.getAffectedBlocks().removeIf(pos -> protectedPos(d, net.indcomplex.sentry.GunPart.home(e.getLevel(), pos)));
    }
}
