/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rides;

import net.indcomplex.IndComplex;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Who laid each piece of coaster track. Only that player (or an operator) can break it, and explosions leave it.
 * Track laid before this was kept has no owner and stays free for anyone, as it was.
 */
@EventBusSubscriber(modid = IndComplex.MODID)
public final class CoasterOwners extends SavedData {
    private final Map<Long, UUID> at = new HashMap<>();

    public static CoasterOwners get(ServerLevel lv) {
        return lv.getDataStorage().computeIfAbsent(new Factory<>(CoasterOwners::new, CoasterOwners::load, null), "indc_coaster_owners");
    }
    public static boolean coaster(Block b) { return b instanceof CoasterTrackBlock || b instanceof CoasterPartBlock || b instanceof CoasterSupportBlock; }

    public UUID owner(BlockPos pos) { return at.get(pos.asLong()); }
    void claim(BlockPos pos, UUID id) { at.put(pos.asLong(), id); setDirty(); }
    void forget(BlockPos pos) { if (at.remove(pos.asLong()) != null) setDirty(); }

    public boolean mayBreak(Player p, BlockPos pos) {
        UUID o = owner(pos);
        return o == null || o.equals(p.getUUID()) || p.hasPermissions(2);
    }

    @SubscribeEvent static void placed(BlockEvent.EntityPlaceEvent e) {
        if (e.getLevel() instanceof ServerLevel sl && coaster(e.getPlacedBlock().getBlock())) {
            if (e.getEntity() instanceof Player p) get(sl).claim(e.getPos(), p.getUUID());
            else get(sl).forget(e.getPos());
        }
    }

    @SubscribeEvent static void broken(BlockEvent.BreakEvent e) {
        if (!(e.getLevel() instanceof ServerLevel sl) || !coaster(e.getState().getBlock())) return;
        CoasterOwners d = get(sl);
        if (Rides.on() && !d.mayBreak(e.getPlayer(), e.getPos())) {
            e.setCanceled(true);
            e.getPlayer().displayClientMessage(Component.literal("This coaster belongs to someone else."), true);
        } else d.forget(e.getPos());
    }

    @SubscribeEvent static void blast(ExplosionEvent.Detonate e) {
        if (!(e.getLevel() instanceof ServerLevel sl) || !Rides.on()) return;
        e.getAffectedBlocks().removeIf(q -> coaster(sl.getBlockState(q).getBlock()) && get(sl).owner(q) != null);
    }

    static CoasterOwners load(CompoundTag t, HolderLookup.Provider r) {
        CoasterOwners d = new CoasterOwners();
        for (Tag x : t.getList("at", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            if (c.hasUUID("o")) d.at.put(c.getLong("p"), c.getUUID("o"));
        }
        return d;
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        ListTag l = new ListTag();
        at.forEach((p, o) -> { CompoundTag c = new CompoundTag(); c.putLong("p", p); c.putUUID("o", o); l.add(c); });
        t.put("at", l);
        return t;
    }
}
