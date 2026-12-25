/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.staff;

import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.space.SpaceData;
import net.indcomplex.space.OwnerKey;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.*;

final class CrewShow {
    private CrewShow() {}
    private static final String ROLE = "mine_show_space";
    private static final int NEAR = 96;

    private record Key(String account, StaffRole role, int n) {}
    private static final Map<Key, IndustrialNpc> SHOWN = new HashMap<>();

    static void clear() { SHOWN.clear(); }

    static void tick(MinecraftServer s, SpaceData d, Set<String> accounts) {
        ServerLevel lv = s.overworld();
        Set<Key> seen = new HashSet<>();
        for (String account : accounts) {
            if (!SpaceCrew.anyStaff(s, account)) continue;
            List<BlockPos> mounts = SpaceCrew.mounts(d, account);
            if (mounts.isEmpty()) continue;
            BlockPos mount = mounts.get(0);
            for (BlockPos m : mounts) if (d.activeFlightAt(m) == null && near(lv, m)) { mount = m; break; }
            if (!near(lv, mount)) continue;
            boolean working = d.activeFlightAt(mount) == null && SpaceCrew.note(d, account).isEmpty()
                    && net.indcomplex.space.contracts.Payouts.acceptedJob(d, account) != null;
            int i = 0;
            for (StaffRole r : new StaffRole[] {StaffRole.LAUNCH_DIRECTOR, StaffRole.PAD_CREW, StaffRole.FLIGHT_CONTROLLER}) {
                int n = Math.min(SpaceCrew.count(s, account, r), SpaceLine.wanted(r));
                for (int k = 0; k < n; k++, i++) {
                    Key key = new Key(account, r, k);
                    seen.add(key);
                    // pad crew walk between the mount and their stand while there is work; the others stay at their posts
                    boolean atMount = working && r == StaffRole.PAD_CREW && (s.getTickCount() / 200 + k) % 2 == 0;
                    BlockPos want = atMount ? mount.offset(k * 4 - 2, 0, 6) : mount.offset(i * 2 - 3, 0, 12);
                    if (!lv.isPositionEntityTicking(want)) continue;
                    BlockPos to = new BlockPos(want.getX(), lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, want.getX(), want.getZ()), want.getZ());
                    IndustrialNpc npc = SHOWN.get(key);
                    if (npc == null || !npc.isAlive()) {
                        npc = spawn(lv, r, to);
                        if (npc != null) SHOWN.put(key, npc);
                        continue;
                    }
                    double far = npc.distanceToSqr(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
                    if (far > 40 * 40) npc.moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, npc.getYRot(), 0);   // never left stuck
                    else if (far > 3) { if (npc.getNavigation().isDone()) npc.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.6); }
                    else if (atMount) npc.swing(InteractionHand.MAIN_HAND);
                }
            }
        }
        for (var it = SHOWN.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (seen.contains(e.getKey())) continue;
            e.getValue().discard();
            it.remove();
        }
    }

    private static boolean near(ServerLevel lv, BlockPos at) {
        if (!lv.isPositionEntityTicking(at)) return false;
        for (ServerPlayer p : lv.players()) if (p.distanceToSqr(at.getX(), at.getY(), at.getZ()) < NEAR * NEAR) return true;
        return false;
    }

    private static IndustrialNpc spawn(ServerLevel lv, StaffRole r, BlockPos at) {
        IndustrialNpc npc = net.indcomplex.world.World.NPC.get().create(lv);
        if (npc == null) return null;
        npc.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        npc.setup("", ROLE, r.skin, null, at);
        npc.setup("", ROLE, r.skin, r.title + " " + npc.npcName(), at);
        lv.addFreshEntity(npc);
        return npc;
    }
}
