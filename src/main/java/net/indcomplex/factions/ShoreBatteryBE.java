/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.factions;

import net.indcomplex.airdef.AirDefData;
import net.indcomplex.airdef.AirTypes;
import net.indcomplex.business.Business;
import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.compound.Compounds;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.naval.Naval;
import net.indcomplex.naval.NavalWar;
import net.indcomplex.naval.NpcShip;
import net.indcomplex.naval.ShellProjectile;
import net.indcomplex.naval.ShipBase;
import net.indcomplex.naval.WarShip;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public final class ShoreBatteryBE extends BlockEntity implements CompoundDevice {
    public static final int MODE_SHIPS = 0, MODE_ALL = 1, MODE_OFF = 2;
    public static final int BASE_RANGE = 200, RADAR_RANGE = 320, RADAR_LINK_DIST = 256;
    public static final int MAX_AMMO = 64, RELOAD_TICKS = 55;
    public static final double SHELL_SPEED = 3.6, SHELL_GRAVITY = 0.03;
    public static final float SHELL_DAMAGE = 55f;

    @Nullable public UUID owner;
    public String biz = "";
    public String nation = "";
    public String linkId = "";
    public int mode = MODE_SHIPS;
    public int ammo = 0;
    public boolean hasRadar = false;
    public int radarX, radarY, radarZ;
    public float aimYaw, aimPitch;
    public int shotSeq, cooldown;
    public boolean noDrop;

    // Client interpolation & recoil state (not saved)
    public float prevYaw, prevPitch, kick;
    public int lastClientShot = -1;

    private int tickCount;

    public ShoreBatteryBE(BlockPos pos, BlockState state) {
        super(Factions.BATTERY_BE.get(), pos, state);
        Direction d = state.hasProperty(ShoreBattery.FACING) ? state.getValue(ShoreBattery.FACING) : Direction.NORTH;
        this.aimYaw = this.prevYaw = d.toYRot();
    }

    public boolean isPlayerOwned() { return owner != null; }
    public boolean isBig() { return getBlockState().hasProperty(ShoreBattery.BIG) && getBlockState().getValue(ShoreBattery.BIG); }
    public int effectiveRange() { return isBig() ? (hasRadar ? RADAR_RANGE : BASE_RANGE) : FactionConfig.BATTERY_RANGE.get(); }

    public String modeLabel() {
        return switch (mode) { case MODE_SHIPS -> "Anti-Ship"; case MODE_ALL -> "Ships + Hostiles"; default -> "Standby (Off)"; };
    }

    public boolean canControl(ServerPlayer p) {
        if (p.isCreative()) return true;
        if (owner == null) return false;
        if (owner.equals(p.getUUID())) return true;
        if (!biz.isEmpty() && Business.isMember(biz, p.getUUID())) return true;
        Claim c = PropertyData.get(p.server.overworld()).claimAt(worldPosition.getX(), worldPosition.getZ());
        return c != null && c.isMember(p.getUUID());
    }

    public boolean isFriendlyPlayer(ServerLevel lv, ServerPlayer p) {
        if (p.isCreative() || p.isSpectator() || net.indcomplex.rules.Rules.isSpared(p)) return true;
        if (owner != null) {
            if (owner.equals(p.getUUID())) return true;
            if (!biz.isEmpty() && Business.isMember(biz, p.getUUID())) return true;
            Claim c = PropertyData.get(lv.getServer().overworld()).claimAt(worldPosition.getX(), worldPosition.getZ());
            if (c != null && c.isMember(p.getUUID())) return true;
            String holder = holderKey();
            var friends = AirDefData.get(lv.getServer()).friends.get(holder);
            if (friends != null && friends.contains(p.getUUID())) return true;
            return false;
        }
        return !nation.isEmpty() && !Factions.hostileToBattery(p, nation);
    }

    public String holderKey() {
        if (!biz.isEmpty()) return "c:" + biz;
        if (owner != null) return "p:" + owner;
        return "";
    }

    public static List<Item> acceptedShells() {
        List<Item> out = new ArrayList<>();
        Item five = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", "ammo_5in_shell"));
        if (five != net.minecraft.world.item.Items.AIR) out.add(five);
        out.add(Naval.CANNON_SHELL.get());
        return out;
    }

    public static boolean isShellItem(Item it) {
        if (it == Naval.CANNON_SHELL.get()) return true;
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(it);
        return key != null && key.getNamespace().equals("indcomplex") && key.getPath().equals("ammo_5in_shell");
    }

    // ------------------------------------------------------------------ CompoundDevice
    @Override @Nullable public UUID owner() { return owner; }
    @Override public ServerLevel deviceLevel() { return level instanceof ServerLevel sl ? sl : null; }
    @Override public BlockPos devicePos() { return worldPosition; }
    @Override public String kind() { return "shore_battery"; }
    @Override public String linkId() { return linkId; }
    @Override public void setLinkId(String id) { linkId = id == null ? "" : id; setChanged(); }
    @Override public List<Item> ammoTypes() { return isPlayerOwned() ? acceptedShells() : List.of(); }
    @Override public int ammoSpace(Item it) { return isPlayerOwned() && isShellItem(it) ? Math.max(0, MAX_AMMO - ammo) : 0; }
    @Override public int addAmmo(Item it, int count) {
        int take = Math.min(count, ammoSpace(it));
        if (take > 0) { ammo += take; setChanged(); sync(); }
        return take;
    }
    @Override public float ammoFill() { return isPlayerOwned() ? Math.min(1f, ammo / (float) MAX_AMMO) : 1f; }
    @Override public int defenseValue() { return isBig() ? 12 : 4; }
    @Override public boolean working() { return mode != MODE_OFF && (!isPlayerOwned() || ammo > 0); }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel sl && owner != null) Compounds.register(this);
    }

    @Override public void setRemoved() {
        if (level instanceof ServerLevel && owner != null) Compounds.unregister(this);
        super.setRemoved();
    }

    // ------------------------------------------------------------------ Tick
    public static void clientTick(Level lv, BlockPos pos, BlockState st, ShoreBatteryBE be) {
        be.prevYaw = be.aimYaw;
        be.prevPitch = be.aimPitch;
        if (be.kick > 0) be.kick = Math.max(0, be.kick - 1f);
    }

    public static void serverTick(Level lv, BlockPos pos, BlockState st, ShoreBatteryBE be) {
        if (!(lv instanceof ServerLevel sl)) return;
        be.tickCount++;
        if (be.cooldown > 0) be.cooldown--;
        if (be.tickCount % 20 == 0) be.refreshLinks(sl);
        if (be.mode == MODE_OFF) return;
        if (be.isPlayerOwned() && be.ammo <= 0) return;

        Entity target = be.pickTarget(sl);
        if (target == null) return;

        Vec3 pivot = be.pivotPos();
        Vec3 aimAt = leadPoint(pivot, target);
        Vec3 delta = aimAt.subtract(pivot);
        float wantYaw = (float) (Mth.atan2(-delta.x, delta.z) * Mth.RAD_TO_DEG);
        float wantPitch = Mth.clamp(ballisticPitch(delta, SHELL_SPEED, SHELL_GRAVITY), -45f, 12f);

        float dy = Mth.wrapDegrees(wantYaw - be.aimYaw);
        float dp = wantPitch - be.aimPitch;
        boolean moved = Math.abs(dy) > 0.25f || Math.abs(dp) > 0.25f;
        be.aimYaw = Mth.wrapDegrees(be.aimYaw + Mth.clamp(dy, -5f, 5f));
        be.aimPitch = Mth.clamp(be.aimPitch + Mth.clamp(dp, -3f, 3f), -45f, 12f);

        if (moved && be.tickCount % 3 == 0) be.sync();

        if (be.cooldown <= 0 && Math.abs(dy) < 4.5f && Math.abs(dp) < 4.5f) {
            be.fire(sl, delta);
        }
    }

    public Vec3 pivotPos() {
        double yOff = isBig() ? 42.0 / 16.0 : 1.3;
        return new Vec3(worldPosition.getX() + 0.5, worldPosition.getY() + yOff, worldPosition.getZ() + 0.5);
    }

    public Vec3 muzzlePos() {
        double barrel = isBig() ? 142.0 / 16.0 : 2.2;
        Vec3 dir = lookVec(aimYaw, aimPitch);
        return pivotPos().add(dir.scale(barrel));
    }

    public static Vec3 lookVec(float yawDeg, float pitchDeg) {
        float yr = yawDeg * Mth.DEG_TO_RAD, pr = pitchDeg * Mth.DEG_TO_RAD;
        float cp = Mth.cos(pr);
        return new Vec3(-Mth.sin(yr) * cp, -Mth.sin(pr), Mth.cos(yr) * cp);
    }

    private static Vec3 leadPoint(Vec3 from, Entity target) {
        Vec3 pos = target.position().add(0, Math.max(1.2, target.getBbHeight() * 0.55), 0);
        double dist = pos.distanceTo(from);
        double t = dist / SHELL_SPEED;
        return pos.add(target.getDeltaMovement().scale(Math.min(t, 40.0)));
    }

    /** Pitch angle (degrees, negative = up) solving the arcing projectile equation to reach delta. */
    private static float ballisticPitch(Vec3 delta, double speed, double g) {
        double horiz = Math.hypot(delta.x, delta.z);
        if (horiz < 1.0) return 0f;
        double t = horiz / speed;
        double vy = (delta.y + 0.5 * g * t * t) / t;
        return (float) (-Mth.atan2(vy, speed) * Mth.RAD_TO_DEG);
    }

    /** Links to any working friendly AirDef radar (dish/array/Stolb) or Compound radar within 256 blocks. */
    public void refreshLinks(ServerLevel sl) {
        boolean found = false;
        BlockPos best = null;
        double bestD2 = (double) RADAR_LINK_DIST * RADAR_LINK_DIST;

        if (owner == null && nation.isEmpty()) {
            FactionData fd = FactionData.get(sl.getServer().overworld());
            double bd = 1e18;
            for (FactionData.Site s : fd.sites) {
                double dd = worldPosition.distSqr(new BlockPos(s.x(), worldPosition.getY(), s.z()));
                if (dd < bd) { bd = dd; nation = s.nation(); }
            }
        }

        String holder = holderKey();
        if (!holder.isEmpty()) {
            AirDefData ad = AirDefData.get(sl.getServer());
            for (AirDefData.Rec r : ad.units.values()) {
                if (!r.unit.radar() || r.state != AirTypes.State.READY) continue;
                if (!holder.equals(r.holder)) continue;
                BlockPos rp = BlockPos.of(r.pos);
                double d2 = rp.distSqr(worldPosition);
                if (d2 <= bestD2) { bestD2 = d2; best = rp; found = true; }
            }
            for (CompoundDevice dev : Compounds.owned(sl, owner)) {
                if (dev == this || !dev.working() || !("radar".equals(dev.kind()) || "heavy_naval_radar".equals(dev.kind()))) continue;
                if (dev.deviceLevel() != sl) continue;
                double d2 = dev.devicePos().distSqr(worldPosition);
                if (d2 <= bestD2) { bestD2 = d2; best = dev.devicePos(); found = true; }
            }
            var hnr = net.indcomplex.naval.HeavyNavalRadarBE.findLinked(sl, worldPosition, owner, biz, nation);
            if (hnr != null) {
                double d2 = hnr.getBlockPos().distSqr(worldPosition);
                if (d2 <= bestD2) { bestD2 = d2; best = hnr.getBlockPos(); found = true; }
            }
        } else if (!nation.isEmpty() && isBig()) {
            // Nation coastal fortresses have integrated naval fire-control radar
            found = true;
            best = worldPosition;
        }

        boolean changed = found != hasRadar;
        hasRadar = found;
        if (best != null) { radarX = best.getX(); radarY = best.getY(); radarZ = best.getZ(); }
        if (changed) { setChanged(); sync(); }
    }

    @Nullable private Entity pickTarget(ServerLevel sl) {
        int range = effectiveRange();
        double r2 = (double) range * range;
        Vec3 c = pivotPos();
        AABB box = new AABB(worldPosition).inflate(range, 96, range);
        List<Entity> candidates = sl.getEntities((Entity) null, box, e -> isValidTarget(sl, e, c, r2));
        // Prioritize warships first, then closest target
        return candidates.stream()
                .min(Comparator.comparingInt((Entity e) -> e instanceof WarShip ? 0 : e instanceof ShipBase ? 1 : 2)
                        .thenComparingDouble(e -> e.distanceToSqr(c)))
                .orElse(null);
    }

    private boolean isValidTarget(ServerLevel sl, Entity e, Vec3 c, double r2) {
        if (!e.isAlive() || e.isRemoved() || e.distanceToSqr(c) > r2) return false;
        if (e instanceof NpcShip) return false;
        if (e instanceof WarShip w) {
            if (w.sinking()) return false;
            return isHostileShip(sl, w);
        }
        if (e instanceof ShipBase sb) return isHostileShip(sl, sb);
        if (mode == MODE_ALL && e instanceof ServerPlayer p) {
            if (isFriendlyPlayer(sl, p)) return false;
            if (owner != null) {
                // Only engage players who are actively raiding or hostile on our land
                Claim cl = PropertyData.get(sl.getServer().overworld()).claimAt(p.getBlockX(), p.getBlockZ());
                return cl != null && cl.contains(worldPosition.getX(), worldPosition.getZ()) && !cl.isMember(p.getUUID());
            }
            return !nation.isEmpty() && Factions.hostileToBattery(p, nation);
        }
        return false;
    }

    private boolean isHostileShip(ServerLevel sl, ShipBase ship) {
        String sf = Hooks.shipFaction.of(ship);
        if (owner != null) {
            // Never shoot our own or friendly players' ships
            for (Entity pass : ship.getPassengers()) {
                if (pass instanceof ServerPlayer sp && isFriendlyPlayer(sl, sp)) return false;
            }
            if (sf != null && !sf.isEmpty()) {
                if (!nation.isEmpty() && sf.equals(nation)) return false;
                if (sf.equals("pirate") || sf.equals("raider") || sf.equals("hostile")) return true;
                // Nation warships at war with the owner or hostile standing
                ServerPlayer op = sl.getServer().getPlayerList().getPlayer(owner);
                if (op != null && (net.indcomplex.war.Director.warWith(op, sf) || Factions.hostileToBattery(op, sf))) return true;
                if (!nation.isEmpty() && Factions.atWar(nation, sf)) return true;
            }
            return false;
        }
        return !nation.isEmpty() && sf != null && !sf.equals(nation) && Factions.atWar(nation, sf);
    }

    private void fire(ServerLevel sl, Vec3 delta) {
        Vec3 muzzle = muzzlePos();
        Vec3 dir = lookVec(aimYaw, aimPitch).normalize();
        ShellProjectile shell = Naval.SHELL.get().create(sl);
        if (shell == null) return;
        shell.setKind(ShellProjectile.SHELL);
        shell.damage = isBig() ? SHELL_DAMAGE : 28f;
        shell.gravity = SHELL_GRAVITY;
        shell.faction = nation.isEmpty() ? (owner != null ? "p:" + owner : "") : nation;
        shell.shooter = owner;
        shell.setPos(muzzle.x, muzzle.y, muzzle.z);
        shell.setDeltaMovement(dir.scale(SHELL_SPEED));
        sl.addFreshEntity(shell);

        sl.playSound(null, muzzle.x, muzzle.y, muzzle.z, ModSounds.EXPLOSION_BIG.get(), SoundSource.HOSTILE, isBig() ? 4.5f : 2.5f, 0.72f);
        if (isPlayerOwned()) ammo = Math.max(0, ammo - 1);
        cooldown = isBig() ? RELOAD_TICKS : 70;
        shotSeq++;
        setChanged();
        sync();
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
        t.putInt("mode", mode);
        t.putInt("ammo", ammo);
        t.putBoolean("radar", hasRadar);
        t.putFloat("yaw", aimYaw);
        t.putFloat("pitch", aimPitch);
        t.putInt("seq", shotSeq);
    }

    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        owner = t.hasUUID("owner") ? t.getUUID("owner") : null;
        biz = t.getString("biz");
        nation = t.getString("nation");
        linkId = t.getString("link");
        mode = t.getInt("mode");
        ammo = t.getInt("ammo");
        hasRadar = t.getBoolean("radar");
        aimYaw = t.getFloat("yaw");
        aimPitch = t.getFloat("pitch");
        int s = t.getInt("seq");
        if (level != null && level.isClientSide && lastClientShot >= 0 && s != lastClientShot) {
            kick = 14f;
        }
        shotSeq = s;
        if (lastClientShot < 0) { lastClientShot = s; prevYaw = aimYaw; prevPitch = aimPitch; }
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) { return saveWithoutMetadata(r); }
    @Override @Nullable public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
