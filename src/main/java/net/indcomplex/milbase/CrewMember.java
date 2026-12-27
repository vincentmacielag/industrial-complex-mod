/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.compound.Compounds;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.garrison.AmmoDumpBE;
import net.indcomplex.garrison.GarrisonData;
import net.indcomplex.garrison.GuardSites;
import net.indcomplex.garrison.HiredGuard;
import net.indcomplex.garrison.Payroll;
import net.indcomplex.garrison.Respawns;
import net.indcomplex.garrison.Staff;
import net.indcomplex.property.Claim;
import net.indcomplex.property.CompanyLand;
import net.indcomplex.property.PropertyData;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class CrewMember extends PathfinderMob implements Staff {
    static final Set<CrewMember> LOADED = Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());

    private static final EntityDataAccessor<Boolean> SITTING = SynchedEntityData.defineId(CrewMember.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> ROLE = SynchedEntityData.defineId(CrewMember.class, EntityDataSerializers.INT);
    private static final int MAX_LINES = 10;

    private UUID owner;
    private String rosterName = "";
    public final Payroll payroll = new Payroll();
    private BlockPos home, site;
    private BlockPos center;
    private CrewLink.Seat seat;
    /** the seat is a chair of the control center, not a place beside the console */
    private boolean chair;
    private boolean hurt, leaving;
    private int stray;
    /** lines for an owner who is not there */
    private final List<String> held = new ArrayList<>();
    private final Map<String, Long> told = new HashMap<>();

    public CrewMember(EntityType<? extends CrewMember> t, Level l) {
        super(t, l);
        setPersistenceRequired();
        xpReward = 0;
        if (getNavigation() instanceof GroundPathNavigation n) { n.setCanOpenDoors(true); n.setCanFloat(true); }
    }
    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 30).add(Attributes.ARMOR, 2).add(Attributes.MOVEMENT_SPEED, 0.28).add(Attributes.FOLLOW_RANGE, 64);
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { super.defineSynchedData(b); b.define(SITTING, false); b.define(ROLE, 0); }

    public static CrewMember create(ServerLevel l, BlockPos p, UUID owner, CrewRole role, CompoundTag profile) {
        CrewMember m = Crew.MEMBER.get().create(l);
        if (m == null) return null;
        m.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, l.random.nextFloat() * 360f, 0);
        m.owner = owner; m.home = p; m.site = p;
        m.entityData.set(ROLE, role.ordinal());
        if (profile != null && profile.hasUUID("uid")) m.setUUID(profile.getUUID("uid"));
        if (profile != null) m.loadProfile(profile);
        if (m.rosterName.isEmpty()) m.rosterName = role.label;
        m.dress();
        l.addFreshEntity(m);
        return m;
    }
    private void dress() {
        addTag("indc_npc");
        setCustomName(Component.literal(role().label + " " + rosterName));
    }

    // ------------------------------------------------------------------ staff
    public CrewRole role() { return CrewRole.values()[Math.floorMod(entityData.get(ROLE), CrewRole.values().length)]; }
    public boolean sitting() { return entityData.get(SITTING); }
    public BlockPos center() { return center; }
    @Override public UUID ownerId() { return owner; }
    @Override public String rosterName() { return rosterName; }
    @Override public String kind() { return role().id; }
    @Override public int wage() { return role().wage; }
    @Override public BlockPos anchor() { return site; }
    @Override public String line() { return role().label + " " + rosterName + " " + (int) getHealth() + "/" + (int) getMaxHealth() + " | $" + wage() + "/day | " + state(); }
    @Override public CompoundTag profile() {
        CompoundTag t = new CompoundTag();
        t.putString("name", rosterName); t.putLong("pay", payroll.lastDay); t.putInt("owed", payroll.owed); t.putInt("warned", payroll.warned);
        if (home != null) t.putLong("home", home.asLong());
        if (site != null) t.putLong("site", site.asLong());
        if (!held.isEmpty()) { ListTag l = new ListTag(); held.forEach(x -> l.add(StringTag.valueOf(x))); t.put("held", l); }
        return t;
    }
    private void loadProfile(CompoundTag t) {
        rosterName = t.getString("name"); payroll.lastDay = t.contains("pay") ? t.getLong("pay") : -1; payroll.owed = t.getInt("owed"); payroll.warned = t.getInt("warned");
        if (t.contains("home")) home = BlockPos.of(t.getLong("home"));
        if (t.contains("site")) site = BlockPos.of(t.getLong("site"));
        held.clear();
        for (Tag x : t.getList("held", Tag.TAG_STRING)) held.add(x.getAsString());
    }
    @Override public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        if (owner != null) t.putUUID("Owner", owner);
        t.putString("Role", role().id); t.putBoolean("Hurt", hurt);
        t.put("Garrison", profile());
    }
    @Override public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        owner = t.hasUUID("Owner") ? t.getUUID("Owner") : null;
        CrewRole r = CrewRole.of(t.getString("Role"));
        if (r != null) entityData.set(ROLE, r.ordinal());
        hurt = t.getBoolean("Hurt");
        loadProfile(t.getCompound("Garrison"));
        setNoGravity(false);
        dress();
    }
    @Override public void dismiss() { leaving = true; if (level() instanceof ServerLevel sl) GarrisonData.get(sl).forget(getUUID()); discard(); }
    private void quit(String why) {
        if (level() instanceof ServerLevel sl && owner != null) {
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(owner);
            if (p != null) p.sendSystemMessage(Component.literal("[Garrison] " + role().label + " " + rosterName + " quit: " + why + ".").withStyle(ChatFormatting.GOLD));
        }
        dismiss();
    }
    @Override public void die(DamageSource src) {
        if (level() instanceof ServerLevel sl && owner != null && !leaving) { GarrisonData.get(sl).forget(getUUID()); Respawns.queue(sl, this); }
        super.die(src);
    }
    @Override public void onAddedToLevel() { super.onAddedToLevel(); if (!level().isClientSide) LOADED.add(this); }
    @Override public void onRemovedFromLevel() { super.onRemovedFromLevel(); LOADED.remove(this); }

    public boolean onDuty() { return isAlive() && !hurt && seat != null && center != null && !payroll.unpaid() && near(seat.at()); }
    private boolean near(BlockPos p) {
        double dx = getX() - p.getX() - .5, dz = getZ() - p.getZ() - .5;
        return dx * dx + dz * dz < 1.5 * 1.5 && Math.abs(getY() - p.getY()) < 1.5;
    }
    public String state() {
        if (hurt) return "Hurt: recovering";
        if (payroll.unpaid()) return "Not paid: not working";
        if (center == null) return "No control center found";
        if (seat == null) return "No free place at the console";
        return near(seat.at()) ? "At work" : "On the way to the station";
    }
    private boolean sits() { return chair && seat != null && seat.sit();
    }

    private boolean friendly(Player p) {
        if (p.getUUID().equals(owner) || CompanyLand.member(level(), blockPosition(), p.getUUID())) return true;
        if (owner == null || !(level() instanceof ServerLevel sl)) return false;
        Claim c = PropertyData.get(sl.getServer().overworld()).claimAt(p.getBlockX(), p.getBlockZ());
        return c != null && c.isMember(p.getUUID()) && c.isMember(owner);
    }
    @Override public boolean hurt(DamageSource src, float amt) {
        if (src.getEntity() instanceof Player p && friendly(p) || src.getEntity() instanceof HiredGuard g && owner != null && owner.equals(g.ownerId())) return false;
        return super.hurt(src, amt);
    }
    @Override protected SoundEvent getHurtSound(DamageSource s) { return SoundEvents.PLAYER_HURT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.PLAYER_DEATH; }
    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override public boolean canPickUpLoot() { return false; }
    @Override public boolean isPushable() { return !sitting() && super.isPushable(); }
    @Override protected InteractionResult mobInteract(Player p, InteractionHand hand) {
        if (owner == null || !friendly(p)) return InteractionResult.PASS;
        if (!level().isClientSide && hand == InteractionHand.MAIN_HAND) p.displayClientMessage(Component.literal(line()), false);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    // ------------------------------------------------------------------ work
    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(2, new WorkGoal());
    }

    boolean wages(ServerLevel sl) {
        if (MilBase.on()) return payroll.tick(sl, this);
        payroll.lastDay = net.indcomplex.core.Days.of(sl);
        return false;
    }
    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel sl) || owner == null) return;
        if (tickCount % 20 != Math.floorMod(getId(), 20)) return;
        GarrisonData d = GarrisonData.get(sl);
        if (d.dismissed.remove(getUUID())) { d.setDirty(); dismiss(); return; }
        if (wages(sl)) { quit("two days without pay"); return; }
        stray = site != null && GuardSites.owns(sl, site, owner) ? 0 : stray + 20;
        if (stray > 6000) { quit("this land is no longer yours"); return; }
        if (getHealth() <= getMaxHealth() * 0.4f) hurt = true;
        else if (hurt && getHealth() >= getMaxHealth() * 0.9f) hurt = false;
        if (MilBase.on()) place(sl); else { center = null; seat = null; }
        if (role() == CrewRole.OFFICER) officer(sl);
        d.note(getUUID(), this);
    }

    private void place(ServerLevel sl) {
        GuardSites.Site land = site == null ? null : GuardSites.at(sl.getServer(), owner, site);
        center = land == null ? null : CrewLink.center(sl, land);
        if (center == null) { seat = null; return; }
        List<CrewLink.Seat> all = CrewLink.seats.of(sl, center);
        Set<BlockPos> taken = new HashSet<>();
        for (CrewMember m : LOADED) if (m != this && m.level() == sl && m.isAlive() && m.seat != null) taken.add(m.seat.at());
        if (seat != null && !taken.contains(seat.at()) && (chair ? all.contains(seat) && !sat(sl, seat.at()) : all.stream().noneMatch(x -> fits(sl, x, taken)) && standing(sl, seat.at()) && seat.at().closerThan(center, 5))) return;
        seat = null;
        for (int pass = 0; pass < 2 && seat == null; pass++) for (CrewLink.Seat x : all) if ((pass == 0 ? x.role() == role() : x.role() == null) && fits(sl, x, taken)) { seat = x; chair = true; break; }
        if (seat != null) return;
        chair = false;
        BlockPos best = null;
        for (int r = 1; r <= 3 && best == null; r++) for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) for (int dy : new int[]{0, -1, 1}) {
            BlockPos q = center.offset(dx, dy, dz);
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r || taken.contains(q) || !standing(sl, q)) continue;
            if (best == null || q.distSqr(center) < best.distSqr(center)) best = q;
        }
        if (best != null) seat = new CrewLink.Seat(best, Direction.getNearest(center.getX() - best.getX(), 0, center.getZ() - best.getZ()), role());
    }
    private boolean fits(ServerLevel sl, CrewLink.Seat x, Set<BlockPos> taken) { return (x.role() == null || x.role() == role()) && !taken.contains(x.at()) && !sat(sl, x.at()); }
    /** a player has this chair */
    private static boolean sat(ServerLevel sl, BlockPos p) { for (ServerPlayer q : sl.players()) if (!q.isSpectator() && q.isPassenger() && q.distanceToSqr(p.getX() + .5, p.getY() + .4, p.getZ() + .5) < 0.8) return true; return false; }
    private static boolean standing(ServerLevel sl, BlockPos q) {
        return ChunkGate.has(sl, q) && BaseSpots.free(sl, q) && BaseSpots.free(sl, q.above()) && sl.getBlockState(q.below()).isFaceSturdy(sl, q.below(), Direction.UP);
    }

    private class WorkGoal extends Goal {
        double best; int since;
        BlockPos to;
        WorkGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { return level() instanceof ServerLevel; }
        @Override public boolean canContinueToUse() { return true; }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void tick() {
            ServerLevel sl = (ServerLevel) level();
            if (hurt) { rest(sl); return; }
            if (seat == null) { up(); return; }
            BlockPos p = seat.at();
            double x = p.getX() + .5, y = p.getY(), z = p.getZ() + .5, dx = getX() - x, dz = getZ() - z, flat = dx * dx + dz * dz;
            if (sits() ? sitting() && flat < 1 : flat < 0.4 && Math.abs(getY() - y) < 1.1) { work(sl, x, y, z); return; }
            up();
            if (sits() && flat < 2.6 && Math.abs(getY() - y) < 1.3) { getNavigation().stop(); work(sl, x, y, z); return; }
            if (!sits() && flat < 2.3 && Math.abs(getY() - y) < 1.1) getMoveControl().setWantedPosition(x, y, z, 0.7);
            walk(p, 0.9);
            if (stuck() && sl.isPositionEntityTicking(p) && calm(sl)) { getNavigation().stop(); teleportTo(x, y, z); since = tickCount; }
        }
        private void work(ServerLevel sl, double x, double y, double z) {
            getNavigation().stop();
            to = null;
            if (sits()) {
                if (!sitting()) { entityData.set(SITTING, true); setNoGravity(true); }
                setDeltaMovement(0, 0, 0);
                if (distanceToSqr(x, y, z) > 0.0004) setPos(x, y, z);
                float yaw = seat.facing().toYRot();
                setYRot(yaw); setYBodyRot(yaw);
            } else setYBodyRot(Mth.approachDegrees(yBodyRot, seat.facing().toYRot(), 12));
            double side = Math.sin(tickCount / 60.0) * 0.8;   // along the screen
            getLookControl().setLookAt(getX() + seat.facing().getStepX() * 2 + seat.facing().getStepZ() * side, getEyeY() - 0.4, getZ() + seat.facing().getStepZ() * 2 + seat.facing().getStepX() * side, 6, 20);
        }
        private void rest(ServerLevel sl) {
            up();
            GuardSites.Site land = tickCount % 40 == 0 || to == null ? GuardSites.at(sl.getServer(), owner, site) : null;
            BlockPos bed = land != null ? GuardSites.barracksPos(sl, land) : to;
            if (bed == null) bed = home != null ? home : blockPosition();
            if (blockPosition().distSqr(bed) > 36 && !stuck()) { walk(bed, 1.1); return; }
            getNavigation().stop();
            if (tickCount % 20 == 0) heal(1f);
        }
        private void walk(BlockPos p, double speed) {
            double d = Math.sqrt(distanceToSqr(p.getX() + .5, p.getY(), p.getZ() + .5));
            if (!p.equals(to)) { to = p; best = d; since = tickCount; }
            if (d < best - 1) { best = d; since = tickCount; }
            if (tickCount % 40 == 0 || getNavigation().isDone() && tickCount % 20 == 0) getNavigation().moveTo(p.getX() + .5, p.getY(), p.getZ() + .5, speed);
        }
        private boolean stuck() { return to != null && tickCount - since > 400; }
    }
    private void up() { if (sitting()) { entityData.set(SITTING, false); setNoGravity(false); } }
    private boolean calm(ServerLevel sl) { return enemies(sl, new AABB(blockPosition()).inflate(16)) == 0; }
    private static int enemies(ServerLevel sl, AABB box) { return sl.getEntitiesOfClass(Mob.class, box, m -> m.isAlive() && m.getTags().contains(HiredGuard.RAIDER_TAG)).size(); }

    // ------------------------------------------------------------------ watch officer
    boolean report(String key, String text, int wait) {
        if (!(level() instanceof ServerLevel sl) || owner == null) return false;
        long now = sl.getGameTime();
        Long last = told.get(key);
        if (last != null && now >= last && now - last < wait) return false;
        if (told.size() > 64) told.clear();
        told.put(key, now);
        String line = "[" + role().label + " " + rosterName + "] " + text;
        ServerPlayer p = sl.getServer().getPlayerList().getPlayer(owner);
        if (p != null) p.sendSystemMessage(Component.literal(line).withStyle(ChatFormatting.GOLD));
        else if (!held.contains(line)) { held.add(line); while (held.size() > MAX_LINES) held.remove(0); }
        return true;
    }
    int heldLines() { return held.size(); }

    private void officer(ServerLevel sl) {
        ServerPlayer p = held.isEmpty() ? null : sl.getServer().getPlayerList().getPlayer(owner);
        if (p != null) { for (String l : held) p.sendSystemMessage(Component.literal(l).withStyle(ChatFormatting.GOLD)); held.clear(); }
        if (!onDuty() || !MilBase.on()) return;
        long s = tickCount / 20;
        if (s % 5 == 0) {
            int n = enemies(sl, new AABB(center).inflate(64, 32, 64));
            if (n > 0) report("raid", n + (n == 1 ? " attacker" : " attackers") + " close to the control center.", 6000);
        }
        if (s % 60 == 7) reload(sl);
    }
    public void reload(ServerLevel sl) {
        GuardSites.Site land = GuardSites.at(sl.getServer(), owner, site);
        if (land == null) return;
        List<AmmoDumpBE> dumps = new ArrayList<>();
        CompoundDevice low = null;
        boolean carried = net.indcomplex.garrison.AmmoRunner.working(sl, land) > 0;
        for (CompoundDevice d : Compounds.owned(sl, owner)) {
            if (!land.contains(d.devicePos())) continue;
            if (d instanceof AmmoDumpBE b) dumps.add(b);
            else if (carried && d instanceof net.indcomplex.airdef.AirSupply.Launcher) continue;   // 043: the loaders bring those
            else if (!d.ammoTypes().isEmpty() && d.ammoFill() < 0.5f && (low == null || d.ammoFill() < low.ammoFill())) low = d;
        }
        if (low == null || dumps.isEmpty()) return;
        for (Item it : low.ammoTypes()) for (AmmoDumpBE b : dumps) {
            int n = Math.min(Math.min(low.ammoSpace(it), it.getDefaultMaxStackSize()), b.stock.getOrDefault(it, 0));
            if (n <= 0) continue;
            net.minecraft.world.item.ItemStack out = b.takeStack(it, n, true);
            int in = low.addAmmo(it, out.getCount());
            out.shrink(in);
            if (!out.isEmpty()) b.putStack(out);
            if (in > 0) return;
        }
        report("empty", "The ammo dump has nothing left for the weapon at " + low.devicePos().toShortString() + ".", 72000);
    }
}
