/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.aviation;

import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.vehicles.VehicleItem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

/** Registry of the civil aircraft (entity types + items) and their online dealer, Skyway Aircraft Sales. */
public final class AirCraft {
    private AirCraft() {}
    public static final String DEALER = "skyway_aircraft";

    private static <T extends VehicleBase> DeferredHolder<EntityType<?>, EntityType<T>> entity(String id, EntityType.EntityFactory<T> f, float w, float h, int range) {
        return Reg.ENTITIES.register(id, () -> EntityType.Builder.<T>of(f, MobCategory.MISC).sized(w, h).clientTrackingRange(range).updateInterval(2).fireImmune().build(id));
    }
    public static final DeferredHolder<EntityType<?>, EntityType<CivilPlane.Small>> SMALL = entity("civil_plane", (t, l) -> new CivilPlane.Small(t, l), 2.6f, 1.9f, 32);
    public static final DeferredHolder<EntityType<?>, EntityType<CivilPlane.Biz>> BIZ = entity("private_jet", (t, l) -> new CivilPlane.Biz(t, l), 3.0f, 2.4f, 40);
    public static final DeferredHolder<EntityType<?>, EntityType<CivilPlane.Liner>> LINER = entity("passenger_airliner", (t, l) -> new CivilPlane.Liner(t, l), 4.4f, 4.8f, 64);

    public static final DeferredItem<VehicleItem> SMALL_ITEM = Reg.item("civil_plane", p -> new VehicleItem(SMALL, p), Reg.Tab.MACHINES);
    public static final DeferredItem<VehicleItem> BIZ_ITEM = Reg.item("private_jet", p -> new VehicleItem(BIZ, p), Reg.Tab.MACHINES);
    public static final DeferredItem<VehicleItem> LINER_ITEM = Reg.item("passenger_airliner", p -> new VehicleItem(LINER, p), Reg.Tab.MACHINES);

    public static final String[] IDS = {"civil_plane", "private_jet", "passenger_airliner"};

    public static Item itemOf(CivilPlane p) {
        return p instanceof CivilPlane.Liner ? LINER_ITEM.get() : p instanceof CivilPlane.Biz ? BIZ_ITEM.get() : SMALL_ITEM.get();
    }
    public static EntityType<? extends VehicleBase> typeOf(String id) {
        return switch (id) { case "civil_plane" -> SMALL.get(); case "private_jet" -> BIZ.get(); case "passenger_airliner" -> LINER.get(); default -> null; };
    }
    /** put a new plane on the ground (nose along yaw); null when the id is unknown */
    public static VehicleBase spawn(String id, ServerLevel lv, BlockPos p, float yaw) {
        EntityType<? extends VehicleBase> t = typeOf(id);
        if (t == null) return null;
        VehicleBase v = t.create(lv);
        if (v == null) return null;
        v.moveTo(p.getX() + 0.5, p.getY() + 0.05, p.getZ() + 0.5, yaw, 0);
        lv.addFreshEntity(v);
        return v;
    }

    static void init() {
        for (String id : IDS) Hooks.vehicleTypes.put(id, (level, pos, type, faction, patrol) -> spawn(id, level, pos, level.random.nextInt(360)));
        Companies.register(DEALER, "Skyway Aircraft Sales", Companies.Kind.SUPPLIER, "salesperson", "small planes, business jets and airliners delivered to you");
        Shops.SELLERS.put(DEALER, (id, day) -> id.equals("indcomplex:civil_plane") || id.equals("indcomplex:private_jet") || id.equals("indcomplex:passenger_airliner") ? 1.0 : 0);
        Shops.price("indcomplex:civil_plane", 85_000, "BOUGHT");
        Shops.price("indcomplex:private_jet", 900_000, "BOUGHT");
        Shops.price("indcomplex:passenger_airliner", 5_500_000, "BOUGHT");
    }
}
