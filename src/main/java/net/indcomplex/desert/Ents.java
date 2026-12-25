/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.desert;

import net.indcomplex.core.Hooks;
import net.indcomplex.factions.Factions;
import net.indcomplex.factions.Soldier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.function.Supplier;

final class Ents {
    private Ents() {}
    static final String T_ALL = "dsrt", T_FIGHT = "dsrt_f", T_TRADER = "dsrt_t", T_RAID = "dsrt_r", T_EXTRA = "dsrt_x", T_ANIMAL = "dsrt_a";
    static final String FACTION = "dust_reckoning";
    static boolean real;

    static AABB box(DesertData.Site s, int extra) { int r = s.radius() + extra; return new AABB(s.pos.getX() - r, s.pos.getY() - 20, s.pos.getZ() - r, s.pos.getX() + r + 1, s.pos.getY() + 60, s.pos.getZ() + r + 1); }

    static void tag(Entity e, DesertData.Site s, String kind) { e.addTag(T_ALL); e.addTag(kind); e.addTag(T_ALL + s.id); }

    static Entity spawn(ServerLevel lv, DesertData.Site site, Pen.Spot sp) {
        if (!net.indcomplex.core.ChunkGate.has(lv, sp.pos())) return null;
        try {
            switch (sp.kind()) {
                case "folk" -> {
                    Entity f = Hooks.spawnNpc.spawn(lv, sp.pos(), "dust_folk", "trader");
                    if (f instanceof net.indcomplex.world.IndustrialNpc n) {
                        n.getEntityData().set(net.indcomplex.world.IndustrialNpc.NPC_NAME, sp.name().isEmpty() ? "Local" : sp.name());
                        n.setYRot(sp.yaw()); n.setYHeadRot(sp.yaw());
                    }
                    if (f != null) tag(f, site, T_TRADER);
                    return f;
                }
                case "label" -> {
                    net.minecraft.core.Direction d = net.minecraft.core.Direction.fromYRot(sp.yaw());
                    net.indcomplex.world.Sites.label(lv, sp.pos().getX() + 0.5 + d.getStepX() * 0.56, sp.pos().getY() + 0.5, sp.pos().getZ() + 0.5 + d.getStepZ() * 0.56, d, Float.parseFloat(sp.name()), sp.what(), 0xFFE08A);
                    return null;
                }
                case "trader", "elder" -> {
                    String company = sp.kind().equals("elder") ? "dust_elder" : sp.what();
                    Entity e = Hooks.spawnNpc.spawn(lv, sp.pos(), company, "trader");
                    if (e instanceof net.indcomplex.world.IndustrialNpc n) {
                        if (!sp.name().isEmpty()) n.getEntityData().set(net.indcomplex.world.IndustrialNpc.NPC_NAME, sp.name().isEmpty() ? "Elder" : sp.name());
                        else if (sp.kind().equals("elder")) n.getEntityData().set(net.indcomplex.world.IndustrialNpc.NPC_NAME, "Village elder");
                        n.setYRot(sp.yaw()); n.setYHeadRot(sp.yaw());
                    }
                    if (e != null) tag(e, site, T_TRADER);
                    return e;
                }
                case "fighter" -> { return fighter(lv, sp.pos(), sp.what(), site, T_FIGHT); }
                case "vehicle" -> {
                    Entity e = Hooks.spawnVehicle.spawn(lv, sp.pos(), sp.what(), FACTION, false);
                    if (e != null) { e.setYRot(sp.yaw()); tag(e, site, T_ANIMAL); }
                    return e;
                }
                case "animal" -> {
                    EntityType<?> t = switch (sp.what()) { case "sheep" -> EntityType.SHEEP; case "goat" -> EntityType.GOAT; default -> EntityType.CHICKEN; };
                    Entity e = t.create(lv);
                    if (e == null) return null;
                    e.moveTo(sp.pos().getX() + 0.5, sp.pos().getY(), sp.pos().getZ() + 0.5, sp.yaw(), 0);
                    if (e instanceof Mob m) { m.setPersistenceRequired(); }
                    lv.addFreshEntity(e); tag(e, site, T_ANIMAL);
                    return e;
                }
                default -> { return null; }
            }
        } catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("desert: spawn {} failed: {}", sp.kind(), ex.toString()); return null; }
    }

    /** The insurgent fighter. */
    static Entity fighter(ServerLevel lv, BlockPos p, String name, DesertData.Site site, String tag) {
        Entity e = realFighter(lv, p, name);
        if (e == null) {
            Soldier s = Factions.spawn(lv, "verdant", "guard", p, p, null, -1);
            if (s == null) return null;
            net.indcomplex.underworld.Gang.join(s, FACTION);
            s.setCustomName(Component.literal("Dust Reckoning fighter").withStyle(ChatFormatting.DARK_RED));
            e = s;
        }
        tag(e, site, tag); e.addTag(T_FIGHT);
        return e;
    }

    private static Entity realFighter(ServerLevel lv, BlockPos p, String name) {
        try {
            Class<?> ce = Class.forName("net.indcomplex.crime.CrimeEntities");
            Object holder = ce.getField("INSURGENT").get(null);
            EntityType<?> type = (EntityType<?>) ((Supplier<?>) holder).get();
            Entity e = type.create(lv);
            if (e == null) return null;
            Class<?> ins = Class.forName("net.indcomplex.crime.Insurgent");
            ins.getMethod("setup", String.class, String.class, BlockPos.class).invoke(e, FACTION, "raider", p);
            try { ins.getField("aggroAll").setBoolean(e, false); } catch (Exception ignored) {}
            e.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, lv.random.nextInt(360), 0);
            if (e instanceof Mob m) { DifficultyInstance di = lv.getCurrentDifficultyAt(p); m.finalizeSpawn(lv, di, MobSpawnType.COMMAND, null); }
            lv.addFreshEntity(e);
            real = true;
            return e;
        } catch (ClassNotFoundException | NoSuchFieldException | NoSuchMethodException ex) { return null; }
        catch (Exception ex) { net.indcomplex.IndComplex.LOG.warn("desert: real fighter failed: {}", ex.toString()); return null; }
    }

    static List<Entity> tagged(ServerLevel lv, DesertData.Site s, String tag, int extra) {
        return lv.getEntities((Entity) null, box(s, extra), e -> e.getTags().contains(tag) && e.isAlive());
    }
    static int count(ServerLevel lv, DesertData.Site s, String tag) { return tagged(lv, s, tag, 40).size(); }

    static void spawnAll(ServerLevel lv, DesertData.Site site) {
        int fighters = 0, cap = site.kind.equals("insurgent_city") ? 24 : 6;
        int totalF = 0; for (Pen.Spot sp : site.spots) if (sp.kind().equals("fighter")) totalF++;
        int n = 0;
        for (Pen.Spot sp : site.spots) {
            if (sp.kind().equals("fighter")) {
                n++;
                if (totalF > cap && (n * cap / totalF) == ((n - 1) * cap / totalF)) continue;   // keep an even sample
                if (fighters >= cap) continue;
                fighters++;
            }
            if (sp.kind().equals("trader") && !site.market && !sp.what().equals("dust_tea")) continue;
            spawn(lv, site, sp);
        }
    }
}
