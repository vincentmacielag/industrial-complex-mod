/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.people.People;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The shipyard welding crew: wages out of the owner's balance, visible NPCs beside the hull with sparks and sound. */
public final class Welders {
    private Welders() {}

    /** Only "/indc check yard" and "/indc check coastal_yard" set this: a test player is in no player list. */
    static ServerPlayer checkOwner;
    public static void setCheckOwner(ServerPlayer p) { checkOwner = p; }
    static ServerPlayer owner(ServerLevel lv, DockData.State st) {
        if (st.owner == null || st.owner.isEmpty()) return null;
        if (checkOwner != null && st.owner.equals(checkOwner.getUUID().toString())) return checkOwner;
        try { return lv.getServer().getPlayerList().getPlayer(UUID.fromString(st.owner)); } catch (Exception e) { return null; }
    }
    static boolean ownerOnline(ServerLevel lv, DockData.State st) { return owner(lv, st) != null; }

    static String hire(ServerLevel lv, DockDef d, DockData.State st, ServerPlayer p) {
        if (st.welders >= d.maxWelders) return "This yard holds at most " + d.maxWelders + " welders.";
        if (!Hooks.charge.charge(p, DockOps.HIRE, "Welder hiring fee")) return "You need $" + String.format("%,d", DockOps.HIRE) + " for the hiring fee.";
        st.welders++; st.owner = p.getUUID().toString(); DockData.get(lv).setDirty(); return null;
    }
    static void fire(ServerLevel lv, DockData.State st) { if (st.welders > 0) { st.welders--; DockData.get(lv).setDirty(); } }

    /** daily wages, charged when the owner is online at the day change */
    static void wages(ServerLevel lv, DockDef d, DockData data, DockData.State st) {
        int trades = !Warships.on() ? 0 : st.crew.values().stream().mapToInt(Integer::intValue).sum();   // 043 yard
        if (st.welders <= 0 && trades == 0) { st.wageDay = -1; return; }
        long day = net.indcomplex.core.Days.of(lv);
        if (st.wageDay < 0) { st.wageDay = day; return; }
        if (day <= st.wageDay) return;
        ServerPlayer o = owner(lv, st); if (o == null) return;
        long due = (DockOps.WAGE * st.welders + Warships.TRADE_WAGE * trades) * (day - st.wageDay);
        st.wageDay = day; data.setDirty();
        String biz = DockStaff.bizOf(lv, d.id);
        boolean paid = biz.isEmpty() || !net.indcomplex.manage.Crew.on() ? Hooks.charge.charge(o, due, "Shipyard welders' wages")
                : net.indcomplex.manage.Crew.as(o, "b:" + biz, () -> Hooks.charge.charge(o, due, "Shipyard welders' wages"));
        if (paid) o.sendSystemMessage(Component.literal(d.name + ": yard crew paid, $" + String.format("%,d", due) + "."));
        else { st.welders = 0; st.crew.clear(); o.sendSystemMessage(Component.literal(d.name + ": you could not pay the yard crew. They walked off the job.")); }
    }

    /** keeps the visible crew in line with the hired count, and makes them work */
    static void crew(ServerLevel lv, DockDef d, DockData.State st, long tick) {
        int sea = d.seaY(lv), floorY = sea + 2 - DockDef.DEPTH;
        BlockPos c = d.basinCentre(floorY + 1);
        AABB box = new AABB(c).inflate(d.L / 2.0 + 10, 12, d.hw + 10);
        List<Mob> mine = new ArrayList<>();
        String tag = "indc_welder_" + d.id;
        for (Mob m : lv.getEntitiesOfClass(Mob.class, box, e -> e.getTags().contains(tag))) mine.add(m);
        ShipTypes.Type t = ShipTypes.get(st.ship);
        boolean working = t != null && st.phase == DockData.DRY && st.stage < ShipTypes.STAGES && st.welders > 0 && !st.still();
        int want = working ? Math.min(st.welders, 8) : 0;
        while (mine.size() > want) mine.remove(mine.size() - 1).discard();
        if (!working) return;
        int u0 = -8 - (t.len() - 1), side = t.beam() / 2 + 2;
        double frac = ShipModel.total(t, st.stage, st.shape) == 0 ? 0 : st.placed / (double) ShipModel.total(t, st.stage, st.shape);
        int uc = (int) Math.round(u0 + frac * (t.len() - 1));
        for (int i = 0; i < want; i++) {
            int u = Math.max(u0 + 1, Math.min(-9, uc + (i / 2) * 4 - want)), v = (i % 2 == 0 ? 1 : -1) * Math.min(d.hw - 1, side);
            BlockPos p = d.at(u, v, floorY + 1);
            Mob m;
            if (i < mine.size()) m = mine.get(i);
            else {
                if (!ChunkGate.has(lv, p)) continue;
                Entity e = Hooks.spawnNpc.spawn(lv, p, "bayside_shipyard", "worker");
                if (!(e instanceof Mob mm)) continue;
                m = mm; m.addTag(tag); m.setNoAi(true); m.setPersistenceRequired(); m.setInvulnerable(true);
                People.look(m, d.nation, "worker");
            }
            m.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, i % 2 == 0 ? d.vdir.getOpposite().toYRot() : d.vdir.toYRot(), 0);
            if (tick % 4 == i % 4) {
                double yy = p.getY() + 1.3;
                lv.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX() + 0.5 + (i % 2 == 0 ? -0.5 : 0.5) * d.vdir.getStepX(), yy, p.getZ() + 0.5 + (i % 2 == 0 ? -0.5 : 0.5) * d.vdir.getStepZ(), 6, 0.2, 0.2, 0.2, 0.15);
                lv.sendParticles(ParticleTypes.FLAME, p.getX() + 0.5, yy + 0.1, p.getZ() + 0.5, 1, 0.1, 0.1, 0.1, 0.01);
            }
            if (tick % 30 == i * 5 % 30) lv.playSound(null, p, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5f, 1.8f);
        }
    }
}
