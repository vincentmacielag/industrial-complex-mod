/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.war;

import net.indcomplex.business.BizData;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Prices;
import net.indcomplex.naval.ShipBase;
import net.indcomplex.naval.WarShip;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.shop.ShopRegistry;
import net.indcomplex.ship.heli.Heli;
import net.indcomplex.vehicles.AttackHeli;
import net.indcomplex.vehicles.Fighter;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;
import java.util.function.Function;

public final class Assets {
    private Assets() {}

    public static final List<Function<Entity, UUID>> OWNER = new ArrayList<>();

    static final int OTHER = 0, WARSHIP = 1, AIRCRAFT = 2;
    record Rec(UUID owner, String id, int kind) {
        long value() { return Math.max(0, Prices.base("indcomplex:" + id)); }
    }
    static final class Data extends SavedData {
        final Map<UUID, Rec> all = new LinkedHashMap<>();
        static Data get(MinecraftServer s) { return s.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), "indcomplex_warassets"); }
        static Data load(CompoundTag t, HolderLookup.Provider r) {
            Data d = new Data();
            for (String k : t.getAllKeys()) try {
                CompoundTag c = t.getCompound(k);
                d.all.put(UUID.fromString(k), new Rec(c.getUUID("o"), c.getString("i"), c.getInt("k")));
            } catch (IllegalArgumentException ignored) {}
            return d;
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
            all.forEach((u, x) -> { CompoundTag c = new CompoundTag(); c.putUUID("o", x.owner()); c.putString("i", x.id()); c.putInt("k", x.kind()); t.put(u.toString(), c); });
            return t;
        }
    }

    static int kind(Entity e) { return e instanceof WarShip ? WARSHIP : e instanceof Fighter || e instanceof AttackHeli ? AIRCRAFT : OTHER; }
    /** A player's own vehicle or ship, not an army's, a stolen one still chased, a rented one or a prop. */
    static boolean mine(Entity e) {
        if (e.getTags().contains("indc_raider") || e.getTags().contains("indc_ship") || e.getTags().contains("indc_charter")) return false;
        if (e instanceof VehicleBase v) return !v.isLocked() && !v.isStolen();
        return e instanceof ShipBase && "player".equals(net.indcomplex.naval.NavalWar.factionOf(e));
    }
    /** Remembers whose it is: its own record, else who placed it, else the driver. The first owner stays. */
    static void note(Entity e, ServerPlayer driver) {
        if (!(e.level() instanceof ServerLevel lv) || !mine(e)) return;
        UUID who = null;
        for (var f : OWNER) if (who == null) who = f.apply(e);
        Data d = Data.get(lv.getServer());
        Rec old = d.all.get(e.getUUID());
        if (who == null && old != null) return;
        if (who == null && e.getPersistentData().hasUUID(Heli.PLACER)) who = e.getPersistentData().getUUID(Heli.PLACER);
        if (who == null && driver != null) who = driver.getUUID();
        if (who == null || old != null && old.owner().equals(who)) return;
        var item = e instanceof VehicleBase v ? v.vehicleItem() : ((ShipBase) e).shipItem();
        String id = item == null || item == net.minecraft.world.item.Items.AIR ? BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath() : BuiltInRegistries.ITEM.getKey(item).getPath();
        d.all.put(e.getUUID(), new Rec(who, id, kind(e)));
        d.setDirty();
    }
    static boolean dead(Entity e) { return e instanceof VehicleBase v ? v.health() <= 0 : e instanceof ShipBase b && b.health() <= 0; }
    /** Gone for good (packed, sold or destroyed). */
    static void left(Entity e) {
        if (e.getRemovalReason() == null || !e.getRemovalReason().shouldDestroy() || !(e.level() instanceof ServerLevel lv)) return;
        Data d = Data.get(lv.getServer());
        Rec r = d.all.remove(e.getUUID());
        if (r == null) return;
        d.setDirty();
        if (r.kind() != OTHER && dead(e)) Campaign.ownLost(lv.getServer(), r, e);
    }

    static int count(MinecraftServer s, UUID u, int kind) { int n = 0; for (Rec r : Data.get(s).all.values()) if (r.kind() == kind && r.owner().equals(u)) n++; return n; }

    // ------------------------------------------------------------------ dollars
    public record Worth(long cash, long companies, long land, long machines, long vehicles) {
        public long total() { return cash + companies + land + machines + vehicles; }
    }
    private static double part(BizData.Biz b, UUID u) {
        if (b == null || b.role(u) < 0) return 0;
        boolean shares = false;
        for (int v : b.share.values()) if (v > 0) shares = true;
        return shares ? b.share.getOrDefault(u, 0) / 100.0 : b.role(u) == BizData.OWNER ? 1 : 0;
    }
    /** Saved records only, no chunk is loaded. Goods in chests are not counted. */
    static Worth of(MinecraftServer s, UUID u) {
        BizData bd = BizData.get(s);
        ServerLevel ow = s.overworld();
        double firms = 0;
        for (BizData.Biz b : bd.biz.values()) firms += b.balance * part(b, u);
        PropertyData pd = PropertyData.get(ow);
        List<Claim> claims = new ArrayList<>(pd.deeds); claims.addAll(pd.lots.values()); claims.addAll(pd.exts);
        double land = 0, machines = 0;
        Map<Claim, Double> his = new HashMap<>();
        for (Claim c : claims) {
            if (c.owner == null) continue;
            double f = c.company() ? part(bd.biz.get(c.biz), u) : c.owner.equals(u) ? 1 : 0;
            if (f > 0) { his.put(c, f); land += pd.sellBack(c) * f; }
        }
        String dim = ow.dimension().location().toString();
        if (!his.isEmpty()) for (ShopRegistry.Rec r : ShopRegistry.get(s).recs.values()) {
            if (!r.dim.equals(dim)) continue;
            for (var e : his.entrySet()) if (e.getKey().contains(r.pos.getX(), r.pos.getZ())) {
                String id = r.snap.getString("typeId");
                machines += net.indcomplex.machine.ListPaid.worth(id, r.snap.getLong("listPaid"), Prices.base(Prices.ind(id))) * e.getValue();
                break;
            }
        }
        long cars = 0;
        for (Rec r : Data.get(s).all.values()) if (r.owner().equals(u)) cars += r.value();
        return new Worth(EconData.get(s).balance(u), Math.round(firms), Math.round(land), Math.round(machines), cars);
    }
}
