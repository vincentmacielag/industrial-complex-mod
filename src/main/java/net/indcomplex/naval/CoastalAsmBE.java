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
import net.indcomplex.core.Hooks;
import net.indcomplex.factions.Factions;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Coastal Anti-Ship Missile Launcher block entity.
 * - Western LRASM/JASSM (coastal_asm_launcher): 380m standalone -> 520m OTH when linked to Heavy Naval Radar (250m datalink);
 *   fast stealth missiles (dmg 1.35x, speed 1.22x, evade 0.45x, stealth tag), 8-round magazine, 50t cooldown.
 * - Eastern Coastal ASM (coastal_asm_launcher_e): 290m standalone -> 400m when linked to Heavy Naval Radar (250m datalink);
 *   heavier single-shot warhead (dmg 1.50x), slower & easier to intercept (speed 0.88x, evade 1.25x, non-stealth), 6-round magazine, 75t cooldown.
 * - Strictly ignores friendly & neutral ships.
 */
public final class CoastalAsmBE extends BlockEntity implements CompoundDevice {
    public static final int WEST_BASE_RANGE = 380, WEST_RADAR_RANGE = 520;
    public static final int EAST_BASE_RANGE = 290, EAST_RADAR_RANGE = 400;
    public static final int WEST_MAX_AMMO = 8, EAST_MAX_AMMO = 6;
    public static final int WEST_RELOAD_TICKS = 50, EAST_RELOAD_TICKS = 75;
    public static final int RADAR_LINK_DIST = HeavyNavalRadarBE.DATALINK_RANGE;

    public static final float WEST_DMG_MUL = 1.35f, EAST_DMG_MUL = 1.50f;
    public static final double WEST_SPEED_MUL = 1.22, EAST_SPEED_MUL = 0.88;
    public static final float WEST_EVADE_MUL = 0.45f, EAST_EVADE_MUL = 1.25f;

    @Nullable public UUID owner;
    public String biz = "";
    public String nation = "";
    public String linkId = "";
    public boolean active = true;
    public int ammo = 0;
    public boolean hasRadar = false;
    public int radarX, radarY, radarZ;
    public int cooldown = 0;
    public int shotSeq = 0;
    public boolean noDrop;

    private int tickCount;

    public CoastalAsmBE(BlockPos pos, BlockState state) {
        super(CoastalDefense.COASTAL_ASM_BE.get(), pos, state);
    }

    public boolean isEastern() {
        return getBlockState().getBlock() instanceof CoastalAsmBlock b && b.eastern;
    }

    public int baseRange() { return isEastern() ? EAST_BASE_RANGE : WEST_BASE_RANGE; }
    public int radarRange() { return isEastern() ? EAST_RADAR_RANGE : WEST_RADAR_RANGE; }
    public int effectiveRange() { return hasRadar ? radarRange() : baseRange(); }
    public int maxAmmo() { return isEastern() ? EAST_MAX_AMMO : WEST_MAX_AMMO; }
    public int reloadTicks() { return isEastern() ? EAST_RELOAD_TICKS : WEST_RELOAD_TICKS; }

    public static boolean isMissileItem(Item it) { return it == Naval.ANTI_SHIP_MISSILE.get(); }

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

    public boolean isFriendlyPlayer(ServerLevel sl, UUID who) {
        if (who == null) return false;
        if (owner != null) {
            if (owner.equals(who)) return true;
            if (!biz.isEmpty() && Business.isMember(biz, who)) return true;
            Claim c = PropertyData.get(sl.getServer().overworld()).claimAt(worldPosition.getX(), worldPosition.getZ());
            if (c != null && c.isMember(who)) return true;
            if (NavyRules.friend(sl.getServer(), owner, who)) return true;
            var friends = AirDefData.get(sl.getServer()).friends.get(holderKey());
            return friends != null && friends.contains(who);
        }
        return false;
    }

    /** Links to any working friendly Heavy Naval Radar within 250 blocks. */
    public void refreshLinks(ServerLevel sl) {
        HeavyNavalRadarBE r = HeavyNavalRadarBE.findLinked(sl, worldPosition, owner, biz, nation);
        boolean found = r != null;
        boolean changed = found != hasRadar;
        hasRadar = found;
        if (r != null) {
            BlockPos rp = r.getBlockPos();
            radarX = rp.getX(); radarY = rp.getY(); radarZ = rp.getZ();
        }
        if (changed) { setChanged(); sync(); }
    }

    /** Strict hostile-warship filter: NEVER shoots friendly player ships, company ships, neutral nations, or merchant freighters. */
    public boolean isHostileShip(ServerLevel sl, ShipBase ship) {
        if (!ShipMissiles.afloat(ship) || ship instanceof NpcShip) return false;
        if (owner != null) {
            if (ship.owned() && isFriendlyPlayer(sl, ship.owner())) return false;
            for (Entity pass : ship.getPassengers()) {
                if (pass instanceof ServerPlayer sp && (isFriendlyPlayer(sl, sp.getUUID()) || sp.isCreative() || sp.isSpectator() || net.indcomplex.rules.Rules.isSpared(sp))) {
                    return false;
                }
            }
            if (ship instanceof WarShip w && w.playerShip()) {
                // Player-owned warships are never auto-targeted by coastal ASM unless explicitly hostile
                return false;
            }
            String sf = Hooks.shipFaction.of(ship);
            if (sf == null || sf.isEmpty()) return false;
            if ("player".equals(sf)) return false;
            if (!nation.isEmpty() && sf.equals(nation)) return false;
            if (ShipOps.RAIDER.equals(sf) || ShipOps.TARGET.equals(sf) || "pirate".equals(sf) || "hostile".equals(sf)) return true;
            ServerPlayer op = sl.getServer().getPlayerList().getPlayer(owner);
            if (op != null && (net.indcomplex.war.Director.warWith(op, sf) || NavalWar.hostileTo(op, sf, sl.getGameTime()))) return true;
            if (!nation.isEmpty() && Factions.atWar(nation, sf)) return true;
            return false;
        }
        String sf = Hooks.shipFaction.of(ship);
        return !nation.isEmpty() && sf != null && !sf.equals(nation) && Factions.atWar(nation, sf);
    }

    @Nullable
    public ShipBase pickTarget(ServerLevel sl) {
        int range = effectiveRange();
        double maxR2 = (double) range * range;
        double minR2 = (double) ShipMissiles.MIN * ShipMissiles.MIN;
        Vec3 c = Vec3.atBottomCenterOf(worldPosition).add(0, 2.8, 0);
        AABB box = new AABB(worldPosition).inflate(range, 80, range);
        List<ShipBase> candidates = sl.getEntitiesOfClass(ShipBase.class, box, sb -> {
            double d2 = sb.distanceToSqr(c);
            return d2 >= minR2 && d2 <= maxR2 && isHostileShip(sl, sb);
        });
        return candidates.stream()
                .min(Comparator.comparingInt((ShipBase sb) -> sb instanceof WarShip ? 0 : 1)
                        .thenComparingDouble(sb -> sb.distanceToSqr(c)))
                .orElse(null);
    }

    @Nullable
    public ShipMissileEntity fireAt(ServerLevel sl, ShipBase target) {
        if (!active || cooldown > 0) return null;
        if (owner != null && ammo <= 0) return null;
        if (!isHostileShip(sl, target)) return null;
        double dist = Math.hypot(target.getX() - (worldPosition.getX() + 0.5), target.getZ() - (worldPosition.getZ() + 0.5));
        if (dist > effectiveRange() || dist < ShipMissiles.MIN) return null;

        Vec3 from = Vec3.atBottomCenterOf(worldPosition).add(0, 3.6, 0);
        Vec3 to = target.position().add(0, 3.0, 0).subtract(from);
        Vec3 horiz = new Vec3(to.x, 0, to.z);
        Vec3 dir = horiz.lengthSqr() > 1e-4 ? horiz.normalize().add(0, 0.45, 0).normalize() : new Vec3(0, 0.45, 1).normalize();
        String fac = nation.isEmpty() ? (owner != null ? "p:" + owner : "player") : nation;

        boolean east = isEastern();
        ShipMissileEntity m = ShipMissiles.fireCoastal(sl, from, dir, fac, owner, target,
                east ? EAST_DMG_MUL : WEST_DMG_MUL,
                east ? EAST_SPEED_MUL : WEST_SPEED_MUL,
                east ? EAST_EVADE_MUL : WEST_EVADE_MUL,
                !east, 520);
        if (m == null) return null;

        if (owner != null) ammo = Math.max(0, ammo - 1);
        cooldown = reloadTicks();
        shotSeq++;
        setChanged();
        sync();
        return m;
    }

    public static void serverTick(Level lv, BlockPos pos, BlockState st, CoastalAsmBE be) {
        if (!(lv instanceof ServerLevel sl)) return;
        be.tickCount++;
        if (be.cooldown > 0) be.cooldown--;
        if (be.tickCount % 20 == 0) be.refreshLinks(sl);
        if (!be.active || be.cooldown > 0) return;
        if (be.owner != null && be.ammo <= 0) return;
        if (be.tickCount % 10 != 0) return;

        ShipBase target = be.pickTarget(sl);
        if (target != null) be.fireAt(sl, target);
    }

    // ------------------------------------------------------------------ CompoundDevice
    @Override @Nullable public UUID owner() { return owner; }
    @Override public ServerLevel deviceLevel() { return level instanceof ServerLevel sl ? sl : null; }
    @Override public BlockPos devicePos() { return worldPosition; }
    @Override public String kind() { return isEastern() ? "coastal_asm_launcher_e" : "coastal_asm_launcher"; }
    @Override public String linkId() { return linkId; }
    @Override public void setLinkId(String id) { linkId = id == null ? "" : id; setChanged(); }
    @Override public List<Item> ammoTypes() { return owner != null ? List.of(Naval.ANTI_SHIP_MISSILE.get()) : List.of(); }
    @Override public int ammoSpace(Item it) { return owner != null && isMissileItem(it) ? Math.max(0, maxAmmo() - ammo) : 0; }
    @Override public int addAmmo(Item it, int count) {
        int take = Math.min(count, ammoSpace(it));
        if (take > 0) { ammo += take; setChanged(); sync(); }
        return take;
    }
    @Override public float ammoFill() { return owner != null ? Math.min(1f, ammo / (float) maxAmmo()) : 1f; }
    @Override public int defenseValue() { return isEastern() ? 18 : 24; }
    @Override public boolean working() { return active && (owner == null || ammo > 0); }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel && owner != null) Compounds.register(this);
    }

    @Override public void setRemoved() {
        if (level instanceof ServerLevel && owner != null) Compounds.unregister(this);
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
        t.putInt("ammo", ammo);
        t.putBoolean("radar", hasRadar);
        t.putInt("seq", shotSeq);
    }

    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        owner = t.hasUUID("owner") ? t.getUUID("owner") : null;
        biz = t.getString("biz");
        nation = t.getString("nation");
        linkId = t.getString("link");
        active = !t.contains("active") || t.getBoolean("active");
        ammo = t.getInt("ammo");
        hasRadar = t.getBoolean("radar");
        shotSeq = t.getInt("seq");
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { return saveWithoutMetadata(r); }
    @Override @Nullable public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
