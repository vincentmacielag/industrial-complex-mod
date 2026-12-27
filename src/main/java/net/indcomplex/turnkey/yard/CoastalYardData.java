/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey.yard;

import net.indcomplex.shipyard.DockDef;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Persistent record of player-built modular Coastal Shipyards & Naval Ports (overworld SavedData). */
public final class CoastalYardData extends SavedData {
    public static final class Entry {
        public String id = "";
        public String name = "";
        public String size = "small";      // small | medium | large
        public String nation = "";
        public UUID owner;
        public String ownerName = "";
        public String biz = "";
        public int gateX, gateZ, deckY;
        public Direction seaDir = Direction.SOUTH;
        public boolean mirror;
        public long price;
        public BlockPos boardPos = BlockPos.ZERO;
        public BlockPos harborPos = BlockPos.ZERO;
        public BlockPos hullHallPos = BlockPos.ZERO;
        public BlockPos weaponsHallPos = BlockPos.ZERO;
        public BlockPos pierPos = BlockPos.ZERO;
        public BlockPos controlFacilityPos = BlockPos.ZERO;
        public BlockPos nuclearSubHallPos = BlockPos.ZERO;

        // Modular facility wing flags
        public boolean wingManufacturing;
        public boolean wingNavalPort;
        public boolean wingNavalControl;
        public boolean wingNuclearSub;

        /** Permanent nuclear submarine faction side-lock: 0 = NONE, 1 = WEST (US/NATO), -1 = EAST (Russia/PLAN). */
        public int subBloc;

        // Pre-designed installed equipment & coastal defense pads
        public final Set<String> installedEquip = new LinkedHashSet<>();
        public final Set<String> installedDefenses = new LinkedHashSet<>();

        // Hired facility staff & security guards (dock welders & warship trade crew live in DockData.State)
        public int harborCrew;
        public int controlOperators;
        public int securityGuards;

        public DockDef toDockDef() {
            DockDef d = new DockDef(id, id, nation == null ? "" : nation, name, size, gateX, gateZ, seaDir, mirror, price);
            d.dynamic = true;
            d.deckYOverride = deckY;
            return d;
        }
    }

    public int nextId = 1;
    public final Map<String, Entry> yards = new LinkedHashMap<>();

    public static CoastalYardData get(ServerLevel any) {
        return any.getServer().overworld().getDataStorage().computeIfAbsent(
                new Factory<>(CoastalYardData::new, CoastalYardData::load), "indcomplex_coastal_yards");
    }

    public String allocateId() {
        String id;
        do { id = "coastal_yard_" + (nextId++); } while (yards.containsKey(id));
        setDirty();
        return id;
    }

    /** Re-registers every saved player coastal shipyard into DockDef on server startup. */
    public static void restoreAll(ServerLevel ow) {
        CoastalYardData data = get(ow);
        for (Entry e : data.yards.values()) {
            DockDef.registerDynamic(e.toDockDef());
        }
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        t.putInt("nextId", nextId);
        ListTag list = new ListTag();
        for (Entry e : yards.values()) {
            CompoundTag c = new CompoundTag();
            c.putString("id", e.id);
            c.putString("name", e.name);
            c.putString("size", e.size);
            c.putString("nation", e.nation);
            if (e.owner != null) c.putUUID("owner", e.owner);
            c.putString("ownerName", e.ownerName);
            c.putString("biz", e.biz);
            c.putInt("gx", e.gateX);
            c.putInt("gz", e.gateZ);
            c.putInt("dy", e.deckY);
            c.putInt("dir", e.seaDir.get2DDataValue());
            c.putBoolean("mirror", e.mirror);
            c.putLong("price", e.price);
            c.putLong("board", e.boardPos.asLong());
            c.putLong("harbor", e.harborPos.asLong());
            c.putLong("hullHall", e.hullHallPos.asLong());
            c.putLong("weaponsHall", e.weaponsHallPos.asLong());
            c.putLong("pier", e.pierPos.asLong());
            c.putLong("controlPos", e.controlFacilityPos.asLong());
            c.putLong("nucSubPos", e.nuclearSubHallPos.asLong());

            c.putBoolean("modular", true);
            c.putBoolean("wingMfg", e.wingManufacturing);
            c.putBoolean("wingPort", e.wingNavalPort);
            c.putBoolean("wingCtrl", e.wingNavalControl);
            c.putBoolean("wingNucSub", e.wingNuclearSub);
            if (e.subBloc != 0) c.putInt("subBloc", e.subBloc);

            ListTag eq = new ListTag();
            for (String s : e.installedEquip) eq.add(StringTag.valueOf(s));
            c.put("equip", eq);

            ListTag df = new ListTag();
            for (String s : e.installedDefenses) df.add(StringTag.valueOf(s));
            c.put("defenses", df);

            c.putInt("harborCrew", e.harborCrew);
            c.putInt("controlOps", e.controlOperators);
            c.putInt("secGuards", e.securityGuards);
            list.add(c);
        }
        t.put("yards", list);
        return t;
    }

    public static CoastalYardData load(CompoundTag t, HolderLookup.Provider reg) {
        CoastalYardData d = new CoastalYardData();
        d.nextId = Math.max(1, t.getInt("nextId"));
        for (Tag x : t.getList("yards", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            Entry e = new Entry();
            e.id = c.getString("id");
            e.name = c.getString("name");
            e.size = c.getString("size");
            if (!DockDef.SIZES.containsKey(e.size)) e.size = "small";
            e.nation = c.getString("nation");
            if (c.hasUUID("owner")) e.owner = c.getUUID("owner");
            e.ownerName = c.getString("ownerName");
            e.biz = c.getString("biz");
            e.gateX = c.getInt("gx");
            e.gateZ = c.getInt("gz");
            e.deckY = c.getInt("dy");
            e.seaDir = Direction.from2DDataValue(c.getInt("dir"));
            e.mirror = c.getBoolean("mirror");
            e.price = c.getLong("price");
            e.boardPos = BlockPos.of(c.getLong("board"));
            e.harborPos = BlockPos.of(c.getLong("harbor"));
            e.hullHallPos = BlockPos.of(c.getLong("hullHall"));
            e.weaponsHallPos = BlockPos.of(c.getLong("weaponsHall"));
            e.pierPos = BlockPos.of(c.getLong("pier"));
            e.controlFacilityPos = c.contains("controlPos") ? BlockPos.of(c.getLong("controlPos")) : BlockPos.ZERO;
            e.nuclearSubHallPos = c.contains("nucSubPos") ? BlockPos.of(c.getLong("nucSubPos")) : BlockPos.ZERO;

            if (c.getBoolean("modular")) {
                e.wingManufacturing = c.getBoolean("wingMfg");
                e.wingNavalPort = c.getBoolean("wingPort");
                e.wingNavalControl = c.getBoolean("wingCtrl");
                e.wingNuclearSub = c.getBoolean("wingNucSub");
            } else {
                // Save-safe migration for yards built before modular wings were added
                e.wingManufacturing = true;
                e.wingNavalPort = true;
                e.wingNavalControl = false;
                e.wingNuclearSub = false;
            }
            e.subBloc = c.getInt("subBloc");
            for (Tag s : c.getList("equip", Tag.TAG_STRING)) e.installedEquip.add(s.getAsString());
            for (Tag s : c.getList("defenses", Tag.TAG_STRING)) e.installedDefenses.add(s.getAsString());
            e.harborCrew = c.getInt("harborCrew");
            e.controlOperators = c.getInt("controlOps");
            e.securityGuards = c.getInt("secGuards");

            d.yards.put(e.id, e);
        }
        return d;
    }
}
