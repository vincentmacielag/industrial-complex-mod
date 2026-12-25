/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.moonbase;

import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The hired crew seen at the base. Show only: a "mine_show" role is never saved and cannot be clicked. */
final class Crew {
    private Crew() {}
    private static final String ROLE = "mine_show_moon";
    private static final Map<String, List<IndustrialNpc>> SHOWN = new HashMap<>();

    static void show(ServerLevel moon, CompoundTag b, String key, boolean near) {
        List<IndustrialNpc> list = SHOWN.computeIfAbsent(key, k -> new ArrayList<>());
        list.removeIf(n -> n.isRemoved() || n.level() != moon);
        BlockPos at = Base.site(b).above();
        int want = near && b.getInt("crew") > 0 && Base.powered(b) && Base.count(b, "hab") > 0 && b.contains("y") && moon.hasChunkAt(at) ? b.getInt("crew") : 0;
        while (list.size() > want) list.remove(list.size() - 1).discard();
        while (list.size() < want) {
            IndustrialNpc npc = net.indcomplex.world.World.NPC.get().create(moon);
            if (npc == null) return;
            BlockPos spot = at.offset(list.size() * 2 - 1, 0, 1);
            npc.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0, 0);
            npc.setup("", ROLE, "engineer", "Base technician", spot);
            moon.addFreshEntity(npc);
            list.add(npc);
        }
        // 040 moonsci: scientists in the laboratory
        List<IndustrialNpc> sci = SHOWN.computeIfAbsent(key + "/lab", k -> new ArrayList<>());
        sci.removeIf(n -> n.isRemoved() || n.level() != moon);
        ModulePlans.Type lab = ModulePlans.type("lab");
        BlockPos in = Base.origin(b, lab, 0).above();
        int people = near && Base.powered(b) && b.contains("y") && Base.finished(b, "lab") && moon.hasChunkAt(in) ? b.getInt("sci") : 0;
        while (sci.size() > people) sci.remove(sci.size() - 1).discard();
        while (sci.size() < people) {
            IndustrialNpc npc = net.indcomplex.world.World.NPC.get().create(moon);
            if (npc == null) return;
            BlockPos spot = in.offset(sci.isEmpty() ? -2 : 1, 0, -1);
            npc.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, sci.isEmpty() ? 90 : -90, 0);
            npc.setup("", "mine_show_labtech", "engineer", "Lunar scientist", spot);
            moon.addFreshEntity(npc);
            sci.add(npc);
        }
    }
}
