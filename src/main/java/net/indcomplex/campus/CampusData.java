package net.indcomplex.campus;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;

public final class CampusData extends SavedData {
    public final Map<Integer, Order> orders = new LinkedHashMap<>();
    public int nextId = 1;

    public static CampusData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(CampusData::new, CampusData::load), "indc_campus");
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        t.putInt("nextId", nextId);
        ListTag l = new ListTag();
        for (Order o : orders.values()) l.add(o.save());
        t.put("orders", l);
        return t;
    }
    static CampusData load(CompoundTag t, HolderLookup.Provider reg) {
        CampusData d = new CampusData();
        d.nextId = Math.max(1, t.getInt("nextId"));
        for (Tag x : t.getList("orders", Tag.TAG_COMPOUND)) { Order o = Order.load((CompoundTag) x); d.orders.put(o.id, o); }
        return d;
    }
}
