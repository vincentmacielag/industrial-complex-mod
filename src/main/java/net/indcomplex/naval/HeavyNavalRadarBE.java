/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.airdef.AirDefData;
import net.indcomplex.business.Business;
import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.compound.Compounds;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Heavy Phased-Array Naval Radar block entity.
 * - 520-block maritime & sea-skimming detection range.
 * - 250-block automatic target datalink to friendly Coastal ASM Launchers, Shore Batteries, and friendly FleetShips.
 */
public final class HeavyNavalRadarBE extends BlockEntity implements CompoundDevice {
    public static final int RADAR_RANGE = 520;
    public static final int DATALINK_RANGE = 250;

    private static final Map<ServerLevel, Map<Long, HeavyNavalRadarBE>> ACTIVE = new WeakHashMap<>();

    @Nullable public UUID owner;
    public String biz = "";
    public String nation = "";
    public String linkId = "";
    public boolean active = true;
    public int contacts = 0;
    public boolean noDrop;

    private int tickCount;

    public HeavyNavalRadarBE(BlockPos pos, BlockState state) {
        super(CoastalDefense.HEAVY_RADAR_BE.get(), pos, state);
    }

    public static void clearAll() { ACTIVE.clear(); }

    void registerActive(ServerLevel sl) {
        ACTIVE.computeIfAbsent(sl, k -> new LinkedHashMap<>()).put(worldPosition.asLong(), this);
    }

    private void unregisterActive(ServerLevel sl) {
        Map<Long, HeavyNavalRadarBE> map = ACTIVE.get(sl);
        if (map != null) map.remove(worldPosition.asLong(), this);
    }

    public String holderKey() {
        if (!biz.isEmpty()) return "c:" + biz;
        if (owner != null) return "p:" + owner;
        return "";
    }

    public boolean canControl(ServerPlayer p) {
        if (p.isCreative()) return true;
        if (owner == null) return false;
        if (owner.equals(p.getUUID())) return true;
        if (!biz.isEmpty() && Business.isMember(biz, p.getUUID())) return true;
        Claim c = PropertyData.get(p.server.overworld()).claimAt(worldPosition.getX(), worldPosition.getZ());
        return c != null && c.isMember(p.getUUID());
    }

    /** True if this radar shares target data with the given owner/company/nation. */
    public boolean isFriendlyTo(ServerLevel sl, @Nullable UUID otherOwner, String otherBiz, String otherNation) {
        if (!working()) return false;
        if (owner != null) {
            if (otherOwner == null) return false;
            if (owner.equals(otherOwner)) return true;
            if (!biz.isEmpty() && (biz.equals(otherBiz) || Business.isMember(biz, otherOwner))) return true;
            if (NavyRules.friend(sl.getServer(), owner, otherOwner)) return true;
            var friends = AirDefData.get(sl.getServer()).friends.get(holderKey());
            return friends != null && friends.contains(otherOwner);
        }
        return !nation.isEmpty() && nation.equals(otherNation);
    }

    /** Finds a working friendly Heavy Naval Radar within DATALINK_RANGE (250 blocks) of {@code from}. */
    @Nullable
    public static HeavyNavalRadarBE findLinked(ServerLevel sl, BlockPos from, @Nullable UUID owner, String biz, String nation) {
        Map<Long, HeavyNavalRadarBE> map = ACTIVE.get(sl);
        if (map == null || map.isEmpty()) return null;
        double bestD2 = (double) DATALINK_RANGE * DATALINK_RANGE;
        HeavyNavalRadarBE best = null;
        for (var it = map.values().iterator(); it.hasNext(); ) {
            HeavyNavalRadarBE r = it.next();
            if (r.isRemoved()) { it.remove(); continue; }
            if (!r.isFriendlyTo(sl, owner, biz, nation)) continue;
            double d2 = r.worldPosition.distSqr(from);
            if (d2 <= bestD2) { bestD2 = d2; best = r; }
        }
        return best;
    }

    /** Maritime & sea-skimming contacts within 520 blocks of this radar. */
    public List<Entity> scanMaritime(ServerLevel sl) {
        if (!working()) return List.of();
        double r2 = (double) RADAR_RANGE * RADAR_RANGE;
        AABB box = new AABB(worldPosition).inflate(RADAR_RANGE, 128, RADAR_RANGE);
        List<Entity> out = new ArrayList<>();
        for (Entity e : sl.getEntities((Entity) null, box, ent -> !ent.isRemoved() && ent.isAlive())) {
            double dx = e.getX() - (worldPosition.getX() + 0.5);
            double dz = e.getZ() - (worldPosition.getZ() + 0.5);
            if (dx * dx + dz * dz > r2) continue;
            if (e instanceof ShipBase sb && ShipMissiles.afloat(sb)) out.add(sb);
            else if (ShipOps.missile(e)) out.add(e);
            else if (ShipOps.flies(e) && e.getY() <= worldPosition.getY() + 80) out.add(e);
        }
        return out;
    }

    /** Datalinked contacts from all working friendly Heavy Naval Radars within 250 blocks of a player warship. */
    public static List<Entity> datalinkContacts(ServerLevel sl, FleetShip ship) {
        Map<Long, HeavyNavalRadarBE> map = ACTIVE.get(sl);
        if (map == null || map.isEmpty() || !ship.owned()) return List.of();
        double link2 = (double) DATALINK_RANGE * DATALINK_RANGE;
        List<Entity> out = null;
        for (var it = map.values().iterator(); it.hasNext(); ) {
            HeavyNavalRadarBE r = it.next();
            if (r.isRemoved()) { it.remove(); continue; }
            if (!r.working()) continue;
            double dx = ship.getX() - (r.worldPosition.getX() + 0.5);
            double dz = ship.getZ() - (r.worldPosition.getZ() + 0.5);
            if (dx * dx + dz * dz > link2) continue;
            if (!r.isFriendlyTo(sl, ship.owner(), ship.company(), "")) continue;
            List<Entity> seen = r.scanMaritime(sl);
            if (!seen.isEmpty()) {
                if (out == null) out = new ArrayList<>();
                for (Entity e : seen) if (e != ship) out.add(e);
            }
        }
        return out == null ? List.of() : out;
    }

    public static void serverTick(Level lv, BlockPos pos, BlockState st, HeavyNavalRadarBE be) {
        if (!(lv instanceof ServerLevel sl)) return;
        be.tickCount++;
        if (be.tickCount == 1) be.registerActive(sl);
        if (be.tickCount % 20 == 0) {
            int n = be.active ? be.scanMaritime(sl).size() : 0;
            if (n != be.contacts) {
                be.contacts = n;
                be.setChanged();
                be.sync();
            }
        }
    }

    // ------------------------------------------------------------------ CompoundDevice
    @Override @Nullable public UUID owner() { return owner; }
    @Override public ServerLevel deviceLevel() { return level instanceof ServerLevel sl ? sl : null; }
    @Override public BlockPos devicePos() { return worldPosition; }
    @Override public String kind() { return "heavy_naval_radar"; }
    @Override public String linkId() { return linkId; }
    @Override public void setLinkId(String id) { linkId = id == null ? "" : id; setChanged(); }
    @Override public int defenseValue() { return 16; }
    @Override public boolean working() { return active; }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel sl) {
            registerActive(sl);
            if (owner != null) Compounds.register(this);
        }
    }

    @Override public void setRemoved() {
        if (level instanceof ServerLevel sl) {
            unregisterActive(sl);
            if (owner != null) Compounds.unregister(this);
        }
        super.setRemoved();
    }

    public void sync() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r);
        if (owner != null) t.putUUID("owner", owner);
        if (!biz.isEmpty()) t.putString("biz", biz);
        if (!nation.isEmpty()) t.putString("nation", nation);
        if (!linkId.isEmpty()) t.putString("link", linkId);
        t.putBoolean("active", active);
        t.putInt("contacts", contacts);
    }

    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        owner = t.hasUUID("owner") ? t.getUUID("owner") : null;
        biz = t.getString("biz");
        nation = t.getString("nation");
        linkId = t.getString("link");
        active = !t.contains("active") || t.getBoolean("active");
        contacts = t.getInt("contacts");
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { return saveWithoutMetadata(r); }
    @Override @Nullable public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
