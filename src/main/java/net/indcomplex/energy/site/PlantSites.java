/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.energy.site;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.energy.PlantLink;
import net.indcomplex.energy.PlantType;
import net.indcomplex.townlife.Builder;
import net.indcomplex.townlife.Plot;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class PlantSites {
    private PlantSites() {}
    /** Time a shut-down plant needs to repair itself: the same config value as every other rebuilt building. */
    public static long repairTicks(ServerLevel lv) { return net.indcomplex.rules.RulesConfig.rebuildTicks(); }
    static MinecraftServerHolder holder = new MinecraftServerHolder();
    static final class MinecraftServerHolder { net.minecraft.server.MinecraftServer server; }

    public static void init(IEventBus modBus) {
        Companies.register("plant_desk", "Plant Trade Desk", Companies.Kind.TRADER, "exec", "buys turbine, generator and cooling parts for the plant");
        Companies.register("plant_staff", "Plant Staff", Companies.Kind.TRADER, "steelworker", "plant operators and fitters");
        Hooks.services.put("plant_desk", p -> PlantLink.openDesk.accept(p));
        Hooks.services.put("plant_staff", p -> PlantLink.openDesk.accept(p));
        for (PlantType t : PlantType.values()) {
            Hooks.siteSizes.put(t.site(), t.size);
            Hooks.siteBuilders.put(t.site(), (lv, c, rot, nation, name) -> build(lv, c, rot, nation, name, t));
        }
        PlantLink.allImpl = PlantSites::allPlants;
        PlantLink.runningImpl = (lv, p) -> { var r = PlantData.get(lv.getServer()).byKey(p.key()); return r == null || r.running; };
        PlantLink.brokenImpl = (lv, p) -> { var r = PlantData.get(lv.getServer()).byKey(p.key()); return r == null ? List.of() : List.copyOf(r.broken); };
        PlantLink.deliveredImpl = PlantSites::onDelivered;
        PlantLink.runningNoLevel = p -> { var s = holder.server; if (s == null) return true; var r = PlantData.get(s).byKey(p.key()); return r == null || r.running; };
        PlantLink.brokenNoLevel = p -> { var s = holder.server; if (s == null) return List.of(); var r = PlantData.get(s).byKey(p.key()); return r == null ? List.of() : List.copyOf(r.broken); };
        NeoForge.EVENT_BUS.addListener(PlantSites::onTick);
        NeoForge.EVENT_BUS.addListener(PlantSites::onCommands);
        NeoForge.EVENT_BUS.addListener(PlantSites::onExplosion);
    }

    // ------------------------------------------------------------------ build
    public static String defaultName(String nation, PlantType t) {
        String place = switch (nation == null ? "" : nation) {
            case "tarnfell" -> "Hohenfirn"; case "valemont" -> "Serenza"; case "ostrand" -> "Ostburg"; case "ironhaven" -> "Kroll";
            case "red_mesa" -> "Oudara"; case "verdant" -> "Esmeral"; case "sunreach" -> "Harlan"; case "kaldera" -> "Kurogane";
            case "brinehold" -> "Marrow"; case "saltmarsh" -> "Tonlai"; default -> "Harbor";
        };
        return place + " " + t.title.replace(" Power Plant", " Power Station").replace("Plant", "Station");
    }

    static void build(ServerLevel lv, BlockPos centre, Rotation rot, String nation, String name, PlantType t) {
        int S = t.size, minX = centre.getX() - S / 2, minZ = centre.getZ() - S / 2, ri = switch (rot) { case CLOCKWISE_90 -> 1; case CLOCKWISE_180 -> 2; case COUNTERCLOCKWISE_90 -> 3; default -> 0; };
        int ox = (ri == 1 || ri == 2) ? minX + S - 1 : minX, oz = (ri == 2 || ri == 3) ? minZ + S - 1 : minZ;
        Plot p = new Plot(lv, ox, centre.getY(), oz, ri, centre.asLong() ^ 0x5bd1e995L);
        Gx g = new Gx(p, nation == null ? "" : nation, t, S);
        String nm = name == null || name.isBlank() ? defaultName(nation, t) : name;
        switch (t) {
            case NUCLEAR -> Plants1.nuclear(g, nm);
            case COAL -> Plants1.coal(g, nm);
            case GAS -> Plants1.gas(g, nm);
            case HYDRO -> Plants2.hydro(g, nm);
            case WIND -> Plants2.wind(g, nm);
            case SOLAR -> Plants2.solar(g, nm);
            case GEOTHERMAL -> Plants3.geothermal(g, nm);
            case OIL -> Plants3.oil(g, nm);
            case BIOMASS -> Plants3.biomass(g, nm);
        }
        p.then(() -> finish(lv, p, g, centre, nation == null ? "" : nation, nm, t));
        IndComplex.LOG.info("plants: building {} for '{}' at {} rot {} ({} ops)", t.id, nation, centre.toShortString(), ri, p.ops.size());
        Builder.submit(lv, p, new BoundingBox(minX, centre.getY(), minZ, minX + S - 1, centre.getY() + 1, minZ + S - 1));
    }

    static void finish(ServerLevel lv, Plot p, Gx g, BlockPos centre, String nation, String name, PlantType t) {
        PlantData d = PlantData.get(lv.getServer());
        String key = t.id + "@" + (nation.isEmpty() ? "free" : nation);
        PlantData.Rec r = d.byKey(key);
        if (r == null) { r = new PlantData.Rec(); d.plants.add(r); }
        r.key = key; r.nation = nation; r.name = name; r.type = t; r.center = centre.asLong(); r.half = g.S / 2;
        r.desk = p.wp(g.desk[0], g.desk[1], g.desk[2]).asLong();
        r.steam.clear(); for (int[] s : g.steam) r.steam.add(new long[]{p.wp(s[0], s[1], s[2]).asLong(), s[3]});
        r.rotors.clear(); for (int[] s : g.rotors) r.rotors.add(new long[]{p.wp(s[0], s[1], s[2]).asLong(), p.wd(s[3] == 0 ? Direction.EAST : Direction.SOUTH).getAxis() == Direction.Axis.X ? 0 : 1, s[4]});
        List<PlantData.Slot> old = r.slots; r.slots = new ArrayList<>();
        for (int[] s : g.slots) {
            PlantData.Slot sl = new PlantData.Slot(); sl.pos = p.wp(s[0], s[1], s[2]).asLong(); sl.kind = Gx.SLOT_KINDS[s[3]];
            Direction w = p.wd(s[4] == 1 ? Direction.EAST : Direction.SOUTH); sl.dir = switch (w) { case EAST -> 0; case SOUTH -> 1; case WEST -> 2; default -> 3; };
            for (PlantData.Slot o : old) if (o.pos == sl.pos) { sl.part = o.part; sl.size = o.size; }
            r.slots.add(sl);
        }
        r.running = true; r.broken.clear();
        for (String u : r.rotorUuids) { Entity e = lv.getEntity(UUID.fromString(u)); if (e != null) e.discard(); }
        r.rotorUuids.clear();
        for (long[] ro : r.rotors) spawnRotor(lv, r, BlockPos.of(ro[0]), (int) ro[1], (int) ro[2]);
        d.setDirty();
        for (int[] s : g.spots) { try { net.indcomplex.vehicles.ParkedCars.spot(lv, p.wp(s[0], s[1], s[2]).getX() + 0.5, p.wp(s[0], s[1], s[2]).getY(), p.wp(s[0], s[1], s[2]).getZ() + 0.5, p.wd(Direction.NORTH).toYRot(), "any"); } catch (Throwable ignored) { } }
        try { staff(lv, p, g, r); } catch (Exception e) { IndComplex.LOG.warn("plants: staff failed", e); }
        IndComplex.LOG.info("plants: {} '{}' done: {} emitters, {} rotors, {} slots, desk {}", key, name, r.steam.size(), r.rotors.size(), r.slots.size(), BlockPos.of(r.desk).toShortString());
    }

    // ------------------------------------------------------------------ people
    static void pin(net.indcomplex.world.IndustrialNpc n, BlockPos cell, float yaw) {
        n.getPersistentData().putLong("indc_pin", cell.asLong());
        n.getPersistentData().putFloat("indc_yaw", yaw);
        n.setNoAi(true);
        n.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        n.moveTo(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5, yaw, 0f);
        n.setYHeadRot(yaw); n.setYBodyRot(yaw);
    }
    static void spawnPinned(ServerLevel lv, BlockPos at, float yaw, String company, String role) {
        Entity e = null;
        for (var old : lv.getEntitiesOfClass(net.indcomplex.world.IndustrialNpc.class, new AABB(at).inflate(1.5, 2, 1.5))) if (company.equals(old.company())) { e = old; break; }
        if (e == null) e = Hooks.spawnNpc.spawn(lv, at, company, role);
        if (e instanceof net.indcomplex.world.IndustrialNpc n) pin(n, at, yaw);
    }
    static void staff(ServerLevel lv, Plot p, Gx g, PlantData.Rec r) {
        BlockPos desk = BlockPos.of(r.desk);
        spawnPinned(lv, desk, p.wd(Direction.WEST).toYRot(), "plant_desk", "clerk");
        BlockPos gu = p.wp(g.c() + 9, 1, g.G() - 1);
        boolean have = !lv.getEntitiesOfClass(net.indcomplex.security.SecurityGuard.class, new AABB(gu).inflate(5, 3, 5)).isEmpty();
        if (!have) Hooks.spawnGuard.spawn(lv, gu, null, "property");
        for (int[] s : g.people) spawnPinned(lv, p.wp(s[0], s[1], s[2]), p.wd(Direction.NORTH).toYRot(), "plant_staff", "worker");
    }

    // ------------------------------------------------------------------ rotors (block displays, turned by interpolation: one packet per rotor per 5 s)
    static final float W_ROOT = 1.7f, W_BLADE = 1.15f;
    static void spawnRotor(ServerLevel lv, PlantData.Rec r, BlockPos hub, int axis, int len) {
        for (int b = 0; b < 3; b++) for (int part = 0; part < 2; part++) {
            try {
                var e = EntityType.BLOCK_DISPLAY.create(lv);
                if (e == null) return;
                CompoundTag t = TagParser.parseTag("{block_state:{Name:\"minecraft:white_concrete\"},view_range:4f,brightness:{sky:15,block:15},interpolation_duration:100,start_interpolation:0,"
                        + "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[1f,1f,1f]}}");
                e.load(t);
                e.moveTo(hub.getX() + 0.5, hub.getY() + 0.5, hub.getZ() + 0.5, 0, 0);
                e.addTag("indc_rotor");
                lv.addFreshEntity(e);
                r.rotorUuids.add(e.getUUID().toString());
                setBlade(e, axis, len, b, part, 0f, 0, false);
            } catch (Exception ex) { IndComplex.LOG.warn("plants: rotor display failed", ex); }
        }
    }
    /** Sets the transformation of one blade part. angle in radians. */
    static void setBlade(Entity e, int axis, int len, int blade, int part, float angle, int startDelta, boolean update) {
        float rootLen = Math.max(4f, len * 0.3f), w = part == 0 ? W_ROOT : W_BLADE, th = part == 0 ? 0.9f : 0.4f;
        float y0 = part == 0 ? 1.0f : 1.0f + rootLen, l = part == 0 ? rootLen : len - rootLen;
        float a = angle + blade * (float) (2 * Math.PI / 3);
        Vector3f nrm = axis == 1 ? new Vector3f(0, 0, 1) : new Vector3f(1, 0, 0);
        Quaternionf q = new Quaternionf().rotateAxis(a, nrm.x, nrm.y, nrm.z);
        Vector3f scale = axis == 1 ? new Vector3f(w, l, th) : new Vector3f(th, l, w);
        Vector3f off = axis == 1 ? new Vector3f(-w / 2, y0, -th / 2) : new Vector3f(-th / 2, y0, -w / 2);
        q.transform(off);
        String json = "{transformation:{left_rotation:[" + q.x + "f," + q.y + "f," + q.z + "f," + q.w + "f],right_rotation:[0f,0f,0f,1f],translation:[" + off.x + "f," + off.y + "f," + off.z + "f],scale:[" + scale.x + "f," + scale.y + "f," + scale.z + "f]},"
                + "start_interpolation:" + startDelta + ",interpolation_duration:100}";
        try {
            CompoundTag full = new CompoundTag(); e.saveWithoutId(full);
            full.merge(TagParser.parseTag(json));
            e.load(full);
        } catch (Exception ex) { IndComplex.LOG.warn("plants: blade update failed", ex); }
    }

    // ------------------------------------------------------------------ tick
    static int tickN;
    static void onTick(ServerTickEvent.Post e) {
        var server = e.getServer(); holder.server = server;
        tickN++;
        if (tickN % 10 != 0) return;
        ServerLevel lv = server.overworld();
        PlantData d = PlantData.get(server);
        if (d.plants.isEmpty()) return;
        long now = lv.getGameTime();
        List<ServerPlayer> players = lv.players();
        boolean spin = tickN % 100 == 0;
        for (PlantData.Rec r : d.plants) {
            BlockPos c = BlockPos.of(r.center);
            ServerPlayer near = null; double nd = 220.0 * 220.0;
            for (ServerPlayer pl : players) { double dx = pl.getX() - c.getX(), dz = pl.getZ() - c.getZ(), dd = dx * dx + dz * dz; if (dd < nd) { nd = dd; near = pl; } }
            if (!r.running && now >= r.repairAt && tickN % 20 == 0) { repair(lv, r, true); d.setDirty(); }
            if (near == null) continue;
            if (r.running) {
                for (long[] s : r.steam) emit(lv, players, BlockPos.of(s[0]), (int) s[1]);
                if (spin && !r.rotors.isEmpty()) spinRotors(lv, r, now);
            } else if (r.damagedPos != 0) {
                BlockPos h = BlockPos.of(r.damagedPos);
                for (ServerPlayer pl : players) if (pl.distanceToSqr(h.getX(), h.getY(), h.getZ()) < 150 * 150) {
                    lv.sendParticles(pl, ParticleTypes.LARGE_SMOKE, true, h.getX() + 0.5, h.getY() + 1, h.getZ() + 0.5, 6, 1.5, 1.0, 1.5, 0.02);
                    lv.sendParticles(pl, ParticleTypes.FLAME, true, h.getX() + 0.5, h.getY() + 0.6, h.getZ() + 0.5, 3, 1.0, 0.3, 1.0, 0.01);
                }
            }
        }
    }
    static void emit(ServerLevel lv, List<ServerPlayer> players, BlockPos at, int kind) {
        for (ServerPlayer pl : players) {
            double dx = pl.getX() - at.getX(), dz = pl.getZ() - at.getZ(); if (dx * dx + dz * dz > 200 * 200) continue;
            double x = at.getX() + 0.5, y = at.getY(), z = at.getZ() + 0.5;
            switch (kind) {
                case 2 -> lv.sendParticles(pl, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, x, y, z, 3, 4.5, 0.3, 4.5, 0.012);
                case 1 -> { lv.sendParticles(pl, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, x, y, z, 1, 0.6, 0.1, 0.6, 0.02); lv.sendParticles(pl, ParticleTypes.LARGE_SMOKE, true, x, y, z, 2, 0.5, 0.3, 0.5, 0.02); }
                case 3 -> lv.sendParticles(pl, ParticleTypes.CAMPFIRE_COSY_SMOKE, true, x, y, z, 1, 0.4, 0.1, 0.4, 0.01);
                default -> lv.sendParticles(pl, ParticleTypes.CAMPFIRE_COSY_SMOKE, true, x, y, z, 2, 0.8, 0.2, 0.8, 0.02);
            }
        }
    }
    static void spinRotors(ServerLevel lv, PlantData.Rec r, long now) {
        int idx = 0; long step = now / 100; float angle = (float) (step % 3) * (float) (2 * Math.PI / 3) + (float) (step / 3 % 1000) * 0.0f; int sd = (int) (step & 1);
        // keep the angle growing by 120 degrees per step so each interpolation turns the short way
        angle = step * (float) (2 * Math.PI / 3);
        for (long[] ro : r.rotors) {
            for (int b = 0; b < 3; b++) for (int part = 0; part < 2; part++) {
                if (idx >= r.rotorUuids.size()) return;
                Entity e = lv.getEntity(UUID.fromString(r.rotorUuids.get(idx++)));
                if (e != null) setBlade(e, (int) ro[1], (int) ro[2], b, part, angle % (float) (2 * Math.PI), sd, true);
            }
        }
    }

    // ------------------------------------------------------------------ damage and repair
    static final java.util.Map<PlantType, String[]> VITAL = java.util.Map.of(
            PlantType.NUCLEAR, new String[]{"cooling_pump", "transformer", "turbine_rotor"},
            PlantType.COAL, new String[]{"boiler_tube_panel", "turbine_rotor", "transformer"},
            PlantType.GAS, new String[]{"gas_blade_set", "transformer", "generator_rotor"},
            PlantType.HYDRO, new String[]{"hydro_runner", "generator_rotor", "transformer"},
            PlantType.WIND, new String[]{"wind_blade", "wind_hub_gearbox", "transformer"},
            PlantType.SOLAR, new String[]{"solar_tracker_panel", "transformer", "switchgear"},
            PlantType.GEOTHERMAL, new String[]{"steam_blade_set", "heat_exchanger", "transformer"},
            PlantType.OIL, new String[]{"boiler_tube_panel", "generator_rotor", "transformer"},
            PlantType.BIOMASS, new String[]{"boiler_tube_panel", "turbine_rotor", "transformer"});

    private static final java.util.Map<PlantType, String[]> VITAL_OLD = java.util.Map.of(
            PlantType.NUCLEAR, new String[]{"cooling_pump", "transformer", "steam_turbine_rotor"},
            PlantType.COAL, new String[]{"boiler_tube_panel", "steam_turbine_rotor", "transformer"},
            PlantType.GAS, new String[]{"gas_turbine_blades", "transformer", "generator_rotor"},
            PlantType.HYDRO, new String[]{"hydro_runner", "generator_rotor", "transformer"},
            PlantType.WIND, new String[]{"wind_turbine_blade", "wind_gearbox", "transformer"},
            PlantType.SOLAR, new String[]{"solar_panel", "transformer", "switchgear"},
            PlantType.GEOTHERMAL, new String[]{"steam_turbine_blades", "heat_exchanger", "transformer"},
            PlantType.OIL, new String[]{"boiler_tube_panel", "steam_turbine_rotor", "transformer"},
            PlantType.BIOMASS, new String[]{"boiler_tube_panel", "steam_turbine_rotor", "transformer"});

    /** Self-check: everything a hit plant can ask for is something that plant type buys. */
    public static List<String> vitalNotBought() {
        List<String> bad = new ArrayList<>();
        for (PlantType t : PlantType.values()) for (String need : VITAL.get(t)) if (!net.indcomplex.energy.parts.PlantMarket.families(t.id).contains(need)) bad.add(t.id + " " + need);
        return bad;
    }

    static void onExplosion(ExplosionEvent.Detonate e) {
        if (!(e.getLevel() instanceof ServerLevel lv) || lv.dimension() != net.minecraft.world.level.Level.OVERWORLD) return;
        net.minecraft.world.phys.Vec3 c = e.getExplosion().center();
        PlantData d = PlantData.get(lv.getServer());
        for (PlantData.Rec r : d.plants) {
            BlockPos ce = BlockPos.of(r.center);
            if (Math.abs(c.x - ce.getX()) > r.half || Math.abs(c.z - ce.getZ()) > r.half) continue;
            if (!r.running) continue;
            damage(lv, r, BlockPos.containing(c));
            d.setDirty();
        }
    }
    public static void damage(ServerLevel lv, PlantData.Rec r, BlockPos hit) {
        String[] v = (net.indcomplex.core.Lanes.on("power") ? VITAL : VITAL_OLD).get(r.type);
        String need = v[(int) Math.floorMod(lv.getGameTime() / 7, (long) v.length)];
        r.running = false; r.broken.clear(); r.broken.add(need);
        r.repairAt = lv.getGameTime() + repairTicks(lv); r.damagedPos = hit.asLong();
        tell(lv, r, r.name + " is hit and shut down safely. It needs: " + need.replace('_', ' ') + ".");
    }
    static void repair(ServerLevel lv, PlantData.Rec r, boolean byTime) {
        r.running = true; r.broken.clear(); r.damagedPos = 0;
        tell(lv, r, r.name + " is running again" + (byTime ? " after repairs." : " (part delivered)."));
    }
    static void tell(ServerLevel lv, PlantData.Rec r, String msg) {
        BlockPos c = BlockPos.of(r.center);
        for (ServerPlayer p : lv.players()) if (p.distanceToSqr(c.getX(), c.getY(), c.getZ()) < 400 * 400) p.sendSystemMessage(Component.literal("[Power] " + msg).withStyle(net.minecraft.ChatFormatting.AQUA));
    }

    // ------------------------------------------------------------------ PlantLink implementation
    static PlantLink.Plant link(PlantData.Rec r) { return new PlantLink.Plant(r.key, r.nation, r.type, BlockPos.of(r.center), BlockPos.of(r.desk)); }
    static List<PlantLink.Plant> allPlants(ServerLevel lv) { List<PlantLink.Plant> o = new ArrayList<>(); for (var r : PlantData.get(lv.getServer()).plants) o.add(link(r)); return o; }

    static void onDelivered(ServerLevel lv, PlantLink.Plant pl, String partId, int size) {
        PlantData d = PlantData.get(lv.getServer());
        PlantData.Rec r = d.byKey(pl.key());
        if (r == null) return;
        String fam = Models.family(partId);
        PlantData.Slot use = null;
        for (PlantData.Slot s : r.slots) if (s.kind.equals(fam) && s.part.isEmpty()) { use = s; break; }
        if (use == null) for (PlantData.Slot s : r.slots) if (s.kind.equals(fam)) { use = s; break; }          // old part leaves
        if (use == null) for (PlantData.Slot s : r.slots) if (s.part.isEmpty()) { use = s; break; }
        if (use == null && !r.slots.isEmpty()) use = r.slots.get(0);
        if (use != null) {
            use.part = partId; use.size = size;
            BlockPos at = BlockPos.of(use.pos);
            if (net.indcomplex.core.ChunkGate.has(lv, at)) Models.place(lv, at, use.dir, fam.equals(use.kind) ? use.kind : fam, size);
            slotLabel(lv, at, use.dir, partId, size);
        }
        if (!r.running && !r.broken.isEmpty()) {
            r.broken.removeIf(b -> fixes(partId, b));
            if (r.broken.isEmpty()) repair(lv, r, false);
        }
        d.setDirty();
    }
    public static boolean fixes(String partId, String need) {
        var part = net.indcomplex.energy.parts.PartData.SIZE.get(partId);
        var want = net.indcomplex.energy.parts.PartData.FAMILY.get(need);
        if (net.indcomplex.core.Lanes.on("power") && want != null && part != null && !net.indcomplex.energy.parts.PartData.FAMILY.get(part.family()).set()) return part.family().equals(need);
        return Models.family(need).equals(Models.family(partId));
    }
    static void slotLabel(ServerLevel lv, BlockPos at, int dir, String part, int size) {
        for (var old : lv.getEntitiesOfClass(net.minecraft.world.entity.Display.TextDisplay.class, new AABB(at).inflate(12, 6, 6))) if (old.getTags().contains("indc_slot_" + at.asLong())) old.discard();
        try {
            var e = EntityType.TEXT_DISPLAY.create(lv); if (e == null) return;
            String text = new String[]{"S", "M", "L"}[Math.max(0, Math.min(2, size))] + "  " + part.replace('_', ' ');
            CompoundTag t = TagParser.parseTag("{background:1073741824,billboard:\"center\",alignment:\"center\",shadow:1b,view_range:0.4f,brightness:{sky:15,block:15},transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[0.8f,0.8f,0.8f]}}");
            t.putString("text", "{\"text\":\"" + text.replace("\"", "'") + "\",\"color\":\"#E8F4FF\"}");
            e.load(t); e.addTag("indc_slot_" + at.asLong());
            int[] f = Models.DIRS[dir];
            e.moveTo(at.getX() + 0.5 + f[0] * 5, at.getY() + 5.2, at.getZ() + 0.5 + f[1] * 5, 0, 0);
            lv.addFreshEntity(e);
        } catch (Exception ex) { IndComplex.LOG.warn("plants: slot label failed", ex); }
    }

    // ------------------------------------------------------------------ dev command: indcplant build <type> [nation] [rot] / hit / state
    static void onCommands(RegisterCommandsEvent e) {
        var d = e.getDispatcher();
        var build = Commands.literal("build").then(Commands.argument("type", StringArgumentType.word())
                .executes(c -> dev(c.getSource(), StringArgumentType.getString(c, "type"), "", 0))
                .then(Commands.argument("nation", StringArgumentType.word())
                        .executes(c -> dev(c.getSource(), StringArgumentType.getString(c, "type"), StringArgumentType.getString(c, "nation"), 0))
                        .then(Commands.argument("rot", IntegerArgumentType.integer(0, 3))
                                .executes(c -> dev(c.getSource(), StringArgumentType.getString(c, "type"), StringArgumentType.getString(c, "nation"), IntegerArgumentType.getInteger(c, "rot"))))));
        var hit = Commands.literal("hit").executes(c -> { var lv = c.getSource().getLevel(); var r = PlantData.get(lv.getServer()).nearest(BlockPos.containing(c.getSource().getPosition()), 400);
            if (r == null) return 0; damage(lv, r, BlockPos.containing(c.getSource().getPosition())); PlantData.get(lv.getServer()).setDirty(); return 1; });
        var deliver = Commands.literal("deliver").then(Commands.argument("part", StringArgumentType.word()).then(Commands.argument("size", IntegerArgumentType.integer(0, 2)).executes(c -> {
            var lv = c.getSource().getLevel(); var r = PlantData.get(lv.getServer()).nearest(BlockPos.containing(c.getSource().getPosition()), 400);
            if (r == null) return 0; PlantLink.delivered(lv, link(r), StringArgumentType.getString(c, "part"), IntegerArgumentType.getInteger(c, "size")); return 1; })));
        var state = Commands.literal("state").executes(c -> { var lv = c.getSource().getLevel(); var sb = new StringBuilder("PLANTS");
            for (var r : PlantData.get(lv.getServer()).plants) { sb.append(' ').append(r.key).append(r.running ? "=running" : "=DOWN"); if (!r.broken.isEmpty()) sb.append(r.broken); sb.append(" desk ").append(BlockPos.of(r.desk).toShortString()); int n = 0; for (var s : r.slots) if (!s.part.isEmpty()) n++; sb.append(" slots ").append(n).append('/').append(r.slots.size()); }
            String m = sb.toString(); IndComplex.LOG.info("plants: {}", m); c.getSource().sendSuccess(() -> Component.literal(m), false); return 1; });
        d.register(Commands.literal("indcplant").requires(s -> s.hasPermission(2)).then(build).then(hit).then(deliver).then(state));
    }
    static int dev(net.minecraft.commands.CommandSourceStack s, String type, String nation, int rot) {
        PlantType t = PlantType.of(type);
        if (t == null) { s.sendFailure(Component.literal("unknown plant type " + type)); return 0; }
        Rotation R = switch (rot) { case 1 -> Rotation.CLOCKWISE_90; case 2 -> Rotation.CLOCKWISE_180; case 3 -> Rotation.COUNTERCLOCKWISE_90; default -> Rotation.NONE; };
        build(s.getLevel(), BlockPos.containing(s.getPosition()), R, nation.equals("-") ? "" : nation, "", t);
        return 1;
    }
}
