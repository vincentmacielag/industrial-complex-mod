/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Where the big ships of the players were last seen, plus their fleet group, order, ROE and unloaded-sea state. */
public final class FleetData extends SavedData {
    public record Row(UUID id, String cls, UUID owner, String company, String dim, int x, int z, int hull,
                      String group, int order, int roe, int orderX, int orderZ, UUID leaderId, int formSlot,
                      int crewCount, int ammoPct) {}

    public final Map<UUID, Row> ships = new HashMap<>();

    public static FleetData get(MinecraftServer s) { return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(FleetData::new, FleetData::load, null), "indcomplex_fleet"); }

    void seen(FleetShip s) {
        int totalR = 0, totalM = 0;
        for (int i = 0; i < ShipOps.WEAPONS; i++) { totalR += s.ops.rounds(i); totalM += s.ops.max(i); }
        int ammoPct = totalM <= 0 ? 100 : Math.round(100f * totalR / totalM);
        Row r = new Row(s.getUUID(), s.cls().id, s.owner(), s.company(),
                s.level().dimension().location().toString(), s.getBlockX(), s.getBlockZ(),
                Math.round(s.healthFrac() * 100),
                s.ops.fleet.group, s.ops.fleet.order, s.ops.fleet.roe,
                s.ops.fleet.orderX, s.ops.fleet.orderZ, s.ops.fleet.leaderId, s.ops.fleet.formSlot,
                Integer.bitCount(s.ops.crew), ammoPct);
        if (!r.equals(ships.put(s.getUUID(), r))) setDirty();
    }

    void gone(UUID id) { if (ships.remove(id) != null) setDirty(); }

    void updateOrder(UUID id, int ord, int ox, int oz, UUID leader, int slot) {
        Row r = ships.get(id);
        if (r == null) return;
        ships.put(id, new Row(r.id, r.cls, r.owner, r.company, r.dim, r.x, r.z, r.hull, r.group, ord, r.roe, ox, oz, leader, slot, r.crewCount, r.ammoPct));
        setDirty();
    }

    void updateRoe(UUID id, int roe) {
        Row r = ships.get(id);
        if (r == null) return;
        ships.put(id, new Row(r.id, r.cls, r.owner, r.company, r.dim, r.x, r.z, r.hull, r.group, r.order, roe, r.orderX, r.orderZ, r.leaderId, r.formSlot, r.crewCount, r.ammoPct));
        setDirty();
    }

    void updateGroup(UUID id, String grp) {
        Row r = ships.get(id);
        if (r == null) return;
        ships.put(id, new Row(r.id, r.cls, r.owner, r.company, r.dim, r.x, r.z, r.hull, grp, r.order, r.roe, r.orderX, r.orderZ, r.leaderId, r.formSlot, r.crewCount, r.ammoPct));
        setDirty();
    }

    void updateSimPos(UUID id, int nx, int nz, int hull, int ord) {
        Row r = ships.get(id);
        if (r == null) return;
        ships.put(id, new Row(r.id, r.cls, r.owner, r.company, r.dim, nx, nz, hull, r.group, ord, r.roe, r.orderX, r.orderZ, r.leaderId, r.formSlot, r.crewCount, r.ammoPct));
        setDirty();
    }

    private static FleetData load(CompoundTag t, HolderLookup.Provider p) {
        FleetData d = new FleetData();
        for (Tag x : t.getList("ships", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            UUID id = c.getUUID("id");
            String grp = c.contains("grp") ? c.getString("grp") : "Main";
            int ord = c.getInt("ord");
            int roe = c.contains("roe") ? c.getInt("roe") : FleetOrders.ROE_DEFEND;
            UUID lead = c.hasUUID("lead") ? c.getUUID("lead") : null;
            d.ships.put(id, new Row(id, c.getString("cls"), c.getUUID("owner"), c.getString("co"), c.getString("dim"),
                    c.getInt("x"), c.getInt("z"), c.getInt("hull"), grp, ord, roe,
                    c.getInt("ox"), c.getInt("oz"), lead, c.getInt("slot"), c.getInt("cr"), c.getInt("am")));
        }
        return d;
    }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
        ListTag l = new ListTag();
        ships.forEach((id, r) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("id", id); c.putString("cls", r.cls); c.putUUID("owner", r.owner); c.putString("co", r.company);
            c.putString("dim", r.dim); c.putInt("x", r.x); c.putInt("z", r.z); c.putInt("hull", r.hull);
            c.putString("grp", r.group); c.putInt("ord", r.order); c.putInt("roe", r.roe);
            c.putInt("ox", r.orderX); c.putInt("oz", r.orderZ); c.putInt("slot", r.formSlot);
            c.putInt("cr", r.crewCount); c.putInt("am", r.ammoPct);
            if (r.leaderId != null) c.putUUID("lead", r.leaderId);
            l.add(c);
        });
        t.put("ships", l);
        return t;
    }
}
