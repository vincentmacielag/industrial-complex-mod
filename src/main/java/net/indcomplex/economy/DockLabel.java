/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.economy;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.AABB;

/** Floating text above an Export Dock (a text_display entity, refreshed by the economy tick). */
public final class DockLabel {
    private DockLabel() {}
    private static final String TAG = "indc_dock_label";

    public static void clear(ServerLevel level, BlockPos pos) {
        for (var e : level.getEntitiesOfClass(Display.TextDisplay.class, new AABB(pos).inflate(1, 3, 1), x -> x.getTags().contains(TAG))) e.discard();
    }

    public static void show(ServerLevel level, BlockPos pos, String text) {
        String json = Component.Serializer.toJson(Component.literal(text), level.registryAccess());
        var old = level.getEntitiesOfClass(Display.TextDisplay.class, new AABB(pos).inflate(1, 3, 1), x -> x.getTags().contains(TAG) && x.getBlockX() == pos.getX() && x.getBlockZ() == pos.getZ());
        if (old.size() == 1 && old.get(0).saveWithoutId(new CompoundTag()).getString("text").equals(json)) return;   // nothing new
        old.forEach(Entity::discard);
        CompoundTag t = new CompoundTag();
        t.putString("id", "minecraft:text_display");
        ListTag p = new ListTag();
        p.add(DoubleTag.valueOf(pos.getX() + 0.5)); p.add(DoubleTag.valueOf(pos.getY() + 1.5)); p.add(DoubleTag.valueOf(pos.getZ() + 0.5));
        t.put("Pos", p);
        t.putString("text", json);
        t.putString("billboard", "center"); t.putString("alignment", "center");   // without it the game logs an error every time
        t.putInt("background", 0x90000000);
        ListTag tags = new ListTag(); tags.add(StringTag.valueOf(TAG)); t.put("Tags", tags);
        Entity e = EntityType.loadEntityRecursive(t, level, x -> x);
        if (e != null) level.addFreshEntity(e);
    }

    /** Refresh labels for all export contracts that have a dock. */
    public static void refresh(net.minecraft.server.MinecraftServer s) {
        ServerLevel level = s.overworld();
        long now = Bank.now(s);
        java.util.Map<BlockPos, String> all = new java.util.LinkedHashMap<>();   // several exports on one dock share one label
        java.util.Set<BlockPos> done = new java.util.HashSet<>();
        for (var c : ContractBoard.get(s).contracts) {
            if (c.kind != ContractBoard.EXPORT || c.dock == 0) continue;
            BlockPos pos = BlockPos.of(c.dock);
            if (!net.indcomplex.core.ChunkGate.has(level, pos)) continue;
            String text = c.state == ContractBoard.S_AWARDED ? "EXPORT #" + c.id + "\n" + Prices.nice(c.item) + " " + c.delivered + "/" + c.qty + "\nDeadline " + Math.max(0, (c.deliverBy - now) / 1200) + " min"
                    : c.state == ContractBoard.S_LOADED ? "EXPORT #" + c.id + " LOADED\n" + c.qty + "x " + Prices.nice(c.item) + "\nShips within " + Math.max(0, (c.closeAt - now) / 1200) + " min" : null;
            if (text != null) all.merge(pos, text, (a, b) -> a + "\n" + b);
            else if (c.endedAt > 0 && now - c.endedAt < 80) done.add(pos);
        }
        done.removeAll(all.keySet()); done.forEach(pos -> clear(level, pos));
        all.forEach((pos, text) -> show(level, pos, text));
    }
}
