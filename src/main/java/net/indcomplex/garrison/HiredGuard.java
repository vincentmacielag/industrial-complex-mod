/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.garrison;

import net.indcomplex.armor.Armor;
import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.compound.Compounds;
import net.indcomplex.compound.Mannable;
import net.indcomplex.core.Hooks;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.security.GuardRadioItem;
import net.indcomplex.security.SecurityGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * A hired garrison guard: the Ironclad {@link SecurityGuard} with a tier (rookie, trained, elite), paid gear (armor level, SMG / rifle / LMG, night-vision
 * goggles, medkits), daily wages, orders (guard a spot, patrol a route, crew the nearest {@link Mannable}) and a respawn at a barracks.
 * Fights monsters, tagged raiders (tag {@code indc_raider}), anything hunting the owner or a guard, and trespassing players; ignores the owner and partners.
 */
public class HiredGuard extends SecurityGuard implements Staff {
    public static final int O_GUARD = 0, O_PATROL = 1, O_CREW = 2, O_FOLLOW = 3;
    public static final String RAIDER_TAG = "indc_raider";

    public int tier = 0, armor = 0, weapon = 0, medkits = 0, order = O_GUARD;
    public boolean nvg;
    public final List<BlockPos> route = new ArrayList<>();
    private int routeIdx, routeWait;
    private final Payroll payroll = new Payroll();
    /** Demo guards: never leave for standing off the owner's deed. */
    public boolean free;
    /** Barracks this guard belongs to. */
    public BlockPos home;
    private BlockPos site;
    /** Why the last post or patrol order was refused, "" for the usual reason. */
    public String orderRefused = "";
    public BlockPos anchor() { return site; }
    private long lastMed;
    private int strayTicks;
    private String rosterName = "";
    private CompoundDevice crewDev;
    /** The one gun this guard was told to man (null = the nearest free one). */
    private BlockPos gun;
    // milbase: below
    private Direction postFace;
    private boolean byHand;
    private boolean postRaised;
    private final Map<UUID, Long> intruders = new HashMap<>();

    public HiredGuard(EntityType<? extends HiredGuard> type, Level level) { super(type, level); }

    public Tier tierInfo() { return Tier.of(tier); }
    public UUID ownerId() { return owner; }
    public String rosterName() { return rosterName; }
    public int wage() { return tierInfo().wage; }
    @Override public String kind() { return "guard"; }
    @Override public String line() {
        return rosterName + " " + tierInfo().title + " " + (int) getHealth() + "/" + (int) getMaxHealth() + " | " + (weapon == 0 ? "SMG" : weapon == 1 ? "Rifle" : "LMG")
                + (armor > 0 ? ", " + Tier.ARMOR_NAME[armor] : "") + (nvg ? ", NVG" : "") + (medkits > 0 ? ", med " + medkits : "") + " | " + orderText();
    }
    @Override public void dismiss() { quitting = true; releaseCrew(); if (level() instanceof ServerLevel sl) { GarrisonData.get(sl).forget(getUUID()); net.indcomplex.milbase.Posts.release(sl.getServer(), getUUID()); } discard(); }
    @Override public boolean idle() { return postFace == null && !free && (order == O_GUARD || order == O_CREW && gun == null); }

    // ------------------------------------------------------------------ creation
    public static HiredGuard create(ServerLevel l, BlockPos p, UUID owner, int tier, CompoundTag profile) {
        HiredGuard g = Garrison.GUARD.get().create(l);
        if (g == null) return null;
        g.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, l.random.nextFloat() * 360f, 0);
        g.owner = owner; g.postPos = p;
        if (profile != null && profile.hasUUID("uid")) g.setUUID(profile.getUUID("uid"));
        g.tier = tier; g.weapon = Tier.of(tier).startWeapon();
        if (profile != null) g.loadProfile(profile);
        g.rosterName = g.rosterName.isEmpty() ? Names.pick(l, owner, p) : g.rosterName;
        g.refresh();
        g.home = g.home == null ? p : g.home;
        g.finalizeSpawn(l, l.getCurrentDifficultyAt(p), MobSpawnType.MOB_SUMMONED, null);
        g.applyOrderState();
        l.addFreshEntity(g);
        return g;
    }

    @Override public net.minecraft.world.entity.SpawnGroupData finalizeSpawn(ServerLevelAccessor l, DifficultyInstance d, MobSpawnType t, net.minecraft.world.entity.SpawnGroupData g) {
        var r = super.finalizeSpawn(l, d, t, g);
        applyGear();
        return r;
    }

    /** Apply tier stats + name + gear (call after any change). */
    public void refresh() {
        Tier t = tierInfo();
        var hp = getAttribute(Attributes.MAX_HEALTH);
        if (hp != null && hp.getBaseValue() != t.hp) { hp.setBaseValue(t.hp); setHealth(getMaxHealth()); }
        setCustomName(Component.literal(t.title + " guard " + rosterName));
        setCustomNameVisible(false);
        applyGear();
    }

    static ItemStack stack(String id) {
        Item it = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id));
        return it == Items0.AIR ? ItemStack.EMPTY : new ItemStack(it);
    }
    /** Items0: tiny alias so the file needs no extra import. */
    private static final class Items0 { static final Item AIR = net.minecraft.world.item.Items.AIR; }

    private static final String[][] ARMOR = {
            {"ballistic_helmet", "ballistic_vest", "ballistic_pants", "ballistic_boots"},
            {"tactical_helmet", "tactical_carrier", "tactical_pants", "tactical_boots"},
            {"eod_helmet", "eod_chestplate", "eod_leggings", "eod_boots"}};
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /** Put the paid gear on the model: armor pieces, the weapon in hand, goggles on the helmet. */
    public void applyGear() {
        for (int i = 0; i < 4; i++) {
            ItemStack s = ItemStack.EMPTY;
            if (armor > 0) s = stack(ARMOR[Math.min(armor, 3) - 1][i]);
            else if (i == 0 && nvg) s = stack(ARMOR[0][0]);       // goggles need a helmet to sit on
            if (i == 0 && nvg && !s.isEmpty() && Armor.NVG != null) s.set(Armor.NVG.get(), true);
            setItemSlot(SLOTS[i], s);
        }
        ItemStack w = stack(Tier.WEAPON_ITEM[Math.min(weapon, 2)]);
        setItemSlot(EquipmentSlot.MAINHAND, w.isEmpty() ? stack("guard_rifle") : w);
        for (EquipmentSlot s : EquipmentSlot.values()) setDropChance(s, 0f);
    }

    @Override protected float damageScale() { return tierInfo().dmg * Tier.WEAPON_DMG[Math.min(weapon, 2)]; }
    @Override protected double spreadScale() { return tierInfo().spread * (nvg && isNight() ? 0.85 : 1.0); }
    @Override protected float rateScale() { return tierInfo().rate * Tier.WEAPON_RATE[Math.min(weapon, 2)]; }
    private boolean isNight() { long t = level().getDayTime() % 24000L; return t > 13000 && t < 23000; }

    // ------------------------------------------------------------------ profile (respawn tickets, save)
    public CompoundTag profile() {
        CompoundTag t = new CompoundTag();
        t.putInt("tier", tier); t.putInt("armor", armor); t.putInt("weapon", weapon); t.putBoolean("nvg", nvg); t.putInt("med", medkits);
        t.putInt("order", order); t.putString("name", rosterName); t.putLong("pay", payroll.lastDay); t.putInt("owed", payroll.owed); t.putBoolean("free", free);
        if (home != null) t.putLong("home", home.asLong());
        if (site != null) t.putLong("site", site.asLong());
        long[] r = new long[route.size()]; for (int i = 0; i < r.length; i++) r[i] = route.get(i).asLong(); t.putLongArray("route", r);
        if (postPos != null) t.putLong("post", postPos.asLong());
        if (gun != null) t.putLong("gun", gun.asLong());
        // milbase: below
        if (postFace != null) { t.putInt("pface", postFace.get3DDataValue()); t.putBoolean("praised", postRaised); if (byHand) t.putBoolean("phand", true); }
        return t;
    }
    public void loadProfile(CompoundTag t) {
        tier = t.getInt("tier"); armor = t.getInt("armor"); weapon = t.getInt("weapon"); nvg = t.getBoolean("nvg"); medkits = t.getInt("med");
        order = t.getInt("order"); rosterName = t.getString("name"); payroll.lastDay = t.contains("pay") ? t.getLong("pay") : -1; payroll.owed = t.getInt("owed"); free = t.getBoolean("free");
        if (t.contains("home")) home = BlockPos.of(t.getLong("home"));
        site = t.contains("site") ? BlockPos.of(t.getLong("site")) : null;
        route.clear(); for (long l : t.getLongArray("route")) route.add(BlockPos.of(l));
        if (t.contains("post")) postPos = BlockPos.of(t.getLong("post"));
        gun = t.contains("gun") ? BlockPos.of(t.getLong("gun")) : null;
        // milbase: below
        postFace = t.contains("pface") ? Direction.from3DDataValue(t.getInt("pface")) : null;
        postRaised = t.getBoolean("praised"); byHand = t.getBoolean("phand");
    }
    @Override public void addAdditionalSaveData(CompoundTag t) { super.addAdditionalSaveData(t); t.put("Garrison", profile()); }
    @Override public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        if (t.contains("Garrison")) { loadProfile(t.getCompound("Garrison")); refresh(); applyOrderState(); }
    }

    // ------------------------------------------------------------------ orders
    private boolean landOk(BlockPos p) { return level() instanceof ServerLevel sl && owner != null && (free || GuardSites.owns(sl, p, owner)); }
    private boolean moveTo(BlockPos spot) {
        if (!GuardSites.on() || free || !(level() instanceof ServerLevel sl)) return true;
        GuardSites.Site to = GuardSites.at(sl.getServer(), owner, spot);
        if (to == null) return true;
        if (site != null && !to.contains(site) && GuardSites.count(sl.getServer(), to) >= GuardSites.cap(sl.getServer(), to)) {
            orderRefused = to.name() + " is full: no room for another guard there.";
            return false;
        }
        site = spot;
        GarrisonData.get(sl).note(getUUID(), this);
        return true;
    }

    /** Apply the stored order to the parent's mode / restriction. */
    public void applyOrderState() {
        setMode(order == O_FOLLOW ? FOLLOW : HOLD);
        switch (order) {
            case O_GUARD -> { if (postPos == null) postPos = blockPosition(); restrictTo(postPos, 10); }
            default -> { clearRestriction(); postPos = order == O_PATROL && !route.isEmpty() ? route.get(0) : postPos; }
        }
        if (order == O_GUARD && level() instanceof ServerLevel sl && GuardSites.on()) restrictTo(postPos, postFace != null && postRaised ? 1 : GuardSites.roam(sl, postPos));
    }
    public String orderText() {
        if (postFace != null && order == O_GUARD) return atPost() ? "at his post" : "on the way to his post";   // milbase
        return switch (order) { case O_PATROL -> "patrol (" + route.size() + " points)"; case O_FOLLOW -> "following you"; case O_CREW -> crewDev != null && crewDev.devicePos() != null ? "crewing " + crewDev.kind() : "crew (looking for a post)"; default -> "guarding a spot"; };
    }
    public boolean orderGuard(BlockPos spot) {
        orderRefused = "";
        if (!landOk(spot)) return false;
        if (!moveTo(spot)) return false;
        leavePost(); releaseCrew(); order = O_GUARD; postPos = spot; route.clear(); applyOrderState(); getNavigation().stop(); return true;
    }
    public boolean orderPatrol(List<BlockPos> pts) {
        if (pts.size() < 2) return false;
        orderRefused = "";
        for (BlockPos p : pts) if (!landOk(p)) return false;
        if (!moveTo(pts.get(0))) return false;
        leavePost(); releaseCrew(); order = O_PATROL; route.clear(); route.addAll(pts); routeIdx = 0; applyOrderState(); return true;
    }
    public void orderFollow() { leavePost(); releaseCrew(); order = O_FOLLOW; applyOrderState(); }
    public boolean orderCrew() { leavePost(); releaseCrew(); gun = null; order = O_CREW; applyOrderState(); return true; }
    public boolean orderCrew(BlockPos at) { leavePost(); releaseCrew(); gun = at.immutable(); order = O_CREW; applyOrderState(); getNavigation().stop(); return true; }
    // milbase: below
    private void leavePost() { postFace = null; postRaised = false; byHand = false; }
    /** 042: "Post here". Like orderPost, on a spot the owner picked by standing on it. */
    public boolean orderStand(BlockPos at, Direction facing) { if (!orderPost(at, facing, false)) return false; byHand = true; return true; }
    public boolean orderPost(BlockPos at, Direction facing, boolean raised) {
        orderRefused = "";
        if (!landOk(at) || !moveTo(at)) return false;
        releaseCrew(); gun = null; order = O_GUARD; route.clear();
        take(at, facing, raised);
        return true;
    }
    public boolean orderCrewPost(BlockPos gunAt, BlockPos at, Direction facing, boolean raised) {
        orderRefused = "";
        if (!landOk(at) || !moveTo(at)) return false;
        releaseCrew(); gun = gunAt.immutable(); order = O_CREW; route.clear();
        take(at, facing, raised);
        return true;
    }
    private void take(BlockPos at, Direction facing, boolean raised) {
        postPos = at.immutable(); postFace = facing; postRaised = raised; byHand = false;
        stall.reset();
        applyOrderState(); getNavigation().stop();
    }
    public boolean posted() { return postFace != null; }
    public boolean postedAt(BlockPos at, BlockPos gunAt) {
        return postFace != null && at.equals(postPos) && (gunAt == null ? order == O_GUARD : order == O_CREW && gunAt.equals(gun));
    }
    public boolean atPost() {
        if (postFace == null || !isAlive() || postPos == null) return false;
        if (order == O_CREW) return crewDev instanceof Mannable m && m.crew() == this && distanceToSqr(m.crewSpot()) < 4;
        double dx = getX() - postPos.getX() - .5, dz = getZ() - postPos.getZ() - .5;
        return order == O_GUARD && dx * dx + dz * dz < 1.0 && Math.abs(getY() - postPos.getY()) < 1.2;
    }
    private final Stall stall = new Stall();
    private final class Stall {
        double best = Double.MAX_VALUE; int since;
        void reset() { best = Double.MAX_VALUE; since = tickCount; }
        /** Call while walking; true when it is time to be put there. */
        boolean stuck(double distSqr) {
            double d = Math.sqrt(distSqr);
            if (d < best - 1 || tickCount < since) { best = d; since = tickCount; }
            return tickCount - since > 300;
        }
    }
    private void placeAt(ServerLevel sl, double x, double y, double z) {
        BlockPos q = BlockPos.containing(x, y, z);
        if (!sl.isPositionEntityTicking(q) || !level().noCollision(this, getDimensions(getPose()).makeBoundingBox(x, y, z)) || !level().getFluidState(q).isEmpty()) { stall.reset(); return; }
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(16), this::threat)) if (e.isAlive()) return;   // not in the middle of a fight
        getNavigation().stop();
        teleportTo(x, y, z);
        stall.reset();
    }
    @Override protected boolean spares(Entity e) { return bystander(e); }
    /** Players, villagers, townspeople and hired staff: no guard and no hired gunner shoots into or past them closely. */
    public static boolean bystander(Entity e) { return e instanceof Player || e instanceof net.minecraft.world.entity.npc.AbstractVillager || e instanceof Staff || e.getTags().contains("indc_npc"); }
    /** Too close to the line of fire: wide on the way there, narrow over the last two blocks, so an attacker who is at somebody's throat is still shot. */
    public static boolean inLine(Entity e, Vec3 from, Vec3 to, double wide) {
        net.minecraft.world.phys.AABB b = e.getBoundingBox();
        double len = from.distanceTo(to);
        return b.inflate(0.1).clip(from, to).isPresent() || len > 2 && b.inflate(wide).clip(from, to.add(from.subtract(to).scale(2 / len))).isPresent();
    }
    @Override public void shoot(LivingEntity t) {
        Vec3 lean = straight(t) ? null : lean(t);
        Vec3 from = lean != null ? lean : getEyePosition(), to = t.position().add(0, t.getBbHeight() * 0.62, 0);
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(from, to).inflate(1.5), e -> e != this && e != t && e.isAlive() && !e.isSpectator() && spares(e)))
            if (inLine(e, from, to, postRaised && e instanceof SecurityGuard && distanceToSqr(e) < 6.25 ? 0.1 : 0.7)) return;
        if (lean == null) { super.shoot(t); return; }
        Vec3 stand = position();
        setPosRaw(lean.x, lean.y - getEyeHeight(), lean.z);
        try { super.shoot(t); } finally { setPosRaw(stand.x, stand.y, stand.z); }
    }
    private Vec3 lean(Entity e) {
        if (postFace == null || !postRaised || order != O_GUARD || !atPost()) return null;
        Vec3 top = getEyePosition().add(0, 0.35, 0), to = e.position().add(0, e.getBbHeight() * 0.62, 0), way = new Vec3(to.x - top.x, 0, to.z - top.z);
        if (way.lengthSqr() < 1 || way.lengthSqr() > 64 * 64) return null;
        way = way.normalize();
        for (double s = 0.5; s <= 3; s += 0.5) {
            Vec3 q = top.add(way.scale(s));
            if (!open(top, q)) return null;
            if (open(q, to) && rounds(q, to)) return q;
        }
        return null;
    }
    private boolean open(Vec3 a, Vec3 b) {
        return level().clip(new net.minecraft.world.level.ClipContext(a, b, net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, this)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }
    private boolean straight(Entity e) {
        if (!super.hasLineOfSight(e)) return false;
        if (postFace == null || !postRaised || order != O_GUARD || !atPost()) return true;
        return rounds(getEyePosition(), e.position().add(0, e.getBbHeight() * 0.62, 0));
    }
    /** Rounds fired with the eye here arrive there: the muzzle is where the parent's shoot() puts it, with a hand's width to spare above and below (parapet, chain, rail). */
    private boolean rounds(Vec3 eye, Vec3 to) {
        Vec3 muzzle = eye.add(to.subtract(eye).normalize().scale(0.5)).add(0, -0.15, 0);
        return open(eye, muzzle) && open(muzzle, to) && open(muzzle.add(0, -0.15, 0), to) && open(muzzle.add(0, 0.1, 0), to);
    }
    @Override public boolean hasLineOfSight(Entity e) { return straight(e) || e.level() == level() && lean(e) != null; }
    /** Shooting without the parent's fight (the parent's own flag is private). */
    @Override public boolean isAiming() { return super.isAiming() || isAggressive(); }
    public BlockPos gunPost() { return order == O_CREW ? gun : null; }
    public BlockPos crewingAt() { return order == O_CREW && crewDev != null ? crewDev.devicePos() : null; }
    public boolean holdsPosition() {
        if (order == O_GUARD) return postPos == null || blockPosition().distSqr(postPos) <= 12 * 12;
        return order == O_CREW && crewDev instanceof Mannable m && m.crew() == this && distanceToSqr(m.crewSpot()) < 9;
    }
    public void releaseCrew() { if (crewDev instanceof Mannable m && m.crew() == this) m.setCrew(null); crewDev = null; }

    @Override protected net.minecraft.world.InteractionResult mobInteract(Player p, InteractionHand hand) {
        if (owner == null || (!owner.equals(p.getUUID()) && !net.indcomplex.property.CompanyLand.shared(level(), blockPosition(), owner, p.getUUID()))) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        ItemStack s = p.getItemInHand(hand);
        if (s.getItem() instanceof GuardRadioItem) {
            List<BlockPos> pts = GuardRadioItem.route(s);
            String msg;
            if (p.isShiftKeyDown()) { orderCrew(); msg = "crewing the nearest post"; }
            else if (pts.size() >= 2) { if (orderPatrol(pts)) { msg = "patrolling " + pts.size() + " points"; GuardRadioItem.clear(s); } else msg = "!route must be on your own deed land"; }
            else if (order == O_GUARD) { orderFollow(); msg = "following you"; }
            else { if (orderGuard(blockPosition())) msg = "guarding this spot"; else msg = "!garrison only works on your own deed land"; }
            if (!msg.startsWith("!") && level() instanceof ServerLevel sl) net.indcomplex.milbase.Posts.release(sl.getServer(), getUUID());   // milbase
            p.displayClientMessage(Component.literal(rosterName + ": " + (msg.startsWith("!") ? msg.substring(1) : msg) + "."), true);
            return InteractionResult.CONSUME;
        }
        p.displayClientMessage(Component.literal(status()), false);
        return InteractionResult.CONSUME;
    }
    public String status() {
        return tierInfo().title + " guard " + rosterName + " " + (int) getHealth() + "/" + (int) getMaxHealth() + " hp | " + Tier.WEAPON_NAME[Math.min(weapon, 2)] + ", "
                + Tier.ARMOR_NAME[armor] + (nvg ? ", NVG" : "") + ", medkits " + medkits + " | $" + wage() + "/day | " + orderText();
    }

    // ------------------------------------------------------------------ goals
    @Override protected void registerGoals() {
        super.registerGoals();
        goalSelector.addGoal(0, new CrewGoal());
        goalSelector.addGoal(3, new RouteGoal());
        // milbase: below
        goalSelector.addGoal(0, new PostFightGoal());
        goalSelector.addGoal(2, new PostGoal());
    }

    // milbase: below
    private class PostGoal extends Goal {
        float turn; int look;
        PostGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { return postFace != null && order == O_GUARD && postPos != null && getTarget() == null && level() instanceof ServerLevel; }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public void start() { stall.reset(); }
        @Override public void tick() {
            double x = postPos.getX() + .5, y = postPos.getY(), z = postPos.getZ() + .5, dx = getX() - x, dz = getZ() - z, flat = dx * dx + dz * dz;
            if (flat > 0.3 || Math.abs(getY() - y) > 1.1) {
                if (flat < 2.3 && Math.abs(getY() - y) < 1.1) getMoveControl().setWantedPosition(x, y, z, 0.7);
                else if (tickCount % 40 < 2 || getNavigation().isDone() && tickCount % 20 < 2) getNavigation().moveTo(x, y, z, 1.0);
                if (stall.stuck(distanceToSqr(x, y, z))) placeAt((ServerLevel) level(), x, y, z);
                return;
            }
            stall.reset();
            getNavigation().stop();
            if (--look <= 0) { look = 30 + random.nextInt(50); turn = random.nextFloat() * 120f - 60f; }
            float yaw = postFace.toYRot() + turn;
            double r = Math.toRadians(yaw);
            getLookControl().setLookAt(getX() - Math.sin(r) * 8, getEyeY() - (postRaised ? 1.5 : 0), getZ() + Math.cos(r) * 8, 10, 30);
            setYBodyRot(Mth.approachDegrees(yBodyRot, postFace.toYRot(), 12));
        }
    }

    /** Raised: shoots from the spot and never leaves it. On the ground, too far from the spot: goes back while shooting. */
    private class PostFightGoal extends Goal {
        int cd, burst, blind;
        PostFightGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        private double away() { double dx = getX() - postPos.getX() - .5, dz = getZ() - postPos.getZ() - .5; return dx * dx + dz * dz; }
        private boolean posted() { return postFace != null && order == O_GUARD && postPos != null && getTarget() != null && getTarget().isAlive() && level() instanceof ServerLevel; }
        @Override public boolean canUse() {
            if (!posted()) return false;
            if (postRaised) return away() < 4 && Math.abs(getY() - postPos.getY()) < 2.5;
            double r = GuardSites.roam((ServerLevel) level(), postPos);
            return away() > r * r;
        }
        @Override public boolean canContinueToUse() { return posted() && (postRaised ? canUse() : away() > 9); }
        @Override public void start() { setAggressive(true); cd = 12; burst = 0; blind = 0; getNavigation().stop(); }
        @Override public void stop() { setAggressive(false); getNavigation().stop(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void tick() {
            LivingEntity t = getTarget();
            if (t == null) return;
            getLookControl().setLookAt(t, 40, 60);
            double x = postPos.getX() + .5, y = postPos.getY(), z = postPos.getZ() + .5;
            if (!postRaised) { if (tickCount % 20 == 0 || getNavigation().isDone()) getNavigation().moveTo(x, y, z, 1.15); }
            else if (away() > 0.3) getMoveControl().setWantedPosition(x, y, z, 0.7);
            boolean sees = hasLineOfSight(t);
            blind = sees ? 0 : blind + 1;
            if (blind > 100 && !(t instanceof Player)) { setTarget(null); return; }   // out of sight: look for another
            if (sees && distanceTo(t) < 46 && --cd <= 0) {
                shoot(t);
                cd = Math.max(2, Math.round((++burst % 3 == 0 ? 22 + random.nextInt(14) : 9) * rateScale()));
            }
        }
    }

    private class RouteGoal extends Goal {
        RouteGoal() { setFlags(EnumSet.of(Flag.MOVE)); }
        @Override public boolean canUse() { return order == O_PATROL && route.size() >= 2 && getTarget() == null; }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public void tick() {
            if (routeIdx >= route.size()) routeIdx = 0;
            BlockPos g = route.get(routeIdx);
            if (blockPosition().distSqr(g) < 5 || (distanceToSqr(g.getX() + .5, g.getY(), g.getZ() + .5) < 6.5)) {
                if (++routeWait > 30) { routeWait = 0; routeIdx = (routeIdx + 1) % route.size(); }
            } else if (getNavigation().isDone() || tickCount % 40 == 0) getNavigation().moveTo(g.getX() + .5, g.getY(), g.getZ() + .5, 0.75);
        }
    }

    private class CrewGoal extends Goal {
        CrewGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { return order == O_CREW && owner != null && level() instanceof ServerLevel; }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public void stop() { releaseCrew(); }
        @Override public boolean requiresUpdateEveryTick() { return false; }   // runs on every second tick, odd or even by entity id: so "% 10 < 2", never "== 0"
        @Override public void tick() {
            if (!(level() instanceof ServerLevel sl)) return;
            if (crewDev != null && Compounds.at(sl, crewDev.devicePos()) != crewDev) releaseCrew();
            if (crewDev != null && !(crewDev instanceof Mannable m0 && (m0.crew() == HiredGuard.this || m0.wantsCrew()))) crewDev = null;
            if (gun != null && crewDev == null && tickCount % 10 < 2 && sl.isLoaded(gun)) {
                CompoundDevice mine = Compounds.at(sl, gun);
                if (mine instanceof Mannable m1 && owner.equals(mine.owner()) && (m1.crew() == HiredGuard.this || m1.wantsCrew())) crewDev = mine;
                else if (mine == null && postFace == null) gun = null;   // milbase: a posted gunner waits for Posts
            }
            if (crewDev == null && gun == null && tickCount % 10 < 2) {
                CompoundDevice best = null; double bd = 48 * 48;
                for (CompoundDevice d : Compounds.near(sl, blockPosition(), 48)) {
                    if (!(d instanceof Mannable m) || !owner.equals(d.owner()) || !(m.crew() == HiredGuard.this || m.wantsCrew())) continue;
                    double dd = d.devicePos().distSqr(blockPosition());
                    if (dd < bd) { bd = dd; best = d; }
                }
                crewDev = best;
            }
            if (!(crewDev instanceof Mannable m)) return;
            Vec3 spot = m.crewSpot();
            if (postFace != null && distanceToSqr(spot) > 1.2 && stall.stuck(distanceToSqr(spot))) placeAt(sl, spot.x, spot.y, spot.z);   // milbase
            if (distanceToSqr(spot) > 1.2) {
                if (getNavigation().isDone() || tickCount % 20 < 2) getNavigation().moveTo(spot.x, spot.y, spot.z, 1.0);
                if (distanceToSqr(spot) < 6 && m.crew() != HiredGuard.this) { m.setCrew(HiredGuard.this); }
            } else {
                if (m.crew() != HiredGuard.this) m.setCrew(HiredGuard.this);
                getNavigation().stop();
                teleportTo(spot.x, spot.y, spot.z);
                getLookControl().setLookAt(crewDev.devicePos().getX() + .5, crewDev.devicePos().getY() + 1, crewDev.devicePos().getZ() + .5);
            }
        }
    }

    // ------------------------------------------------------------------ brains
    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel sl) || owner == null) return;
        if (order != O_CREW && getTarget() == null && tickCount % 10 == 3) scan(sl);
        if (tickCount % 20 == 7) {
            GarrisonData d = GarrisonData.get(sl);
            if (d.dismissed.remove(getUUID())) { d.setDirty(); dismiss(); return; }
            medkit(sl); rest(); land(sl);
            if (postFace != null && !byHand && tickCount % 100 == 7 && net.indcomplex.milbase.MilBase.on() && net.indcomplex.milbase.BaseData.get(sl.getServer()).postOf(getUUID()) == null) { leavePost(); if (order == O_CREW) { releaseCrew(); gun = null; order = O_GUARD; } applyOrderState(); }
            if (site == null && !free && GuardSites.owns(sl, blockPosition(), owner)) site = blockPosition();
            if (payroll.tick(sl, this)) { quit("two days without pay"); return; }
            if (!isRemoved() && isAlive()) d.note(getUUID(), this);
        }
        if (order != O_CREW && getTarget() == null && tickCount % 25 == 13) shootVehicle(sl);
        if (tickCount % 20 == 11 && order != O_CREW) watchIntruders(sl);
    }

    /** Raid vehicles and tanks are not living things: fire on them directly when nothing on foot is in sight. */
    private void shootVehicle(ServerLevel sl) {
        for (net.indcomplex.vehicles.VehicleBase v : sl.getEntitiesOfClass(net.indcomplex.vehicles.VehicleBase.class, getBoundingBox().inflate(40, 12, 40), v -> v.getTags().contains(RAIDER_TAG) && v.isAlive())) {
            Vec3 from = getEyePosition(), to = v.position().add(0, v.getBbHeight() * 0.5, 0);
            if (sl.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, this)).getType() != net.minecraft.world.phys.HitResult.Type.MISS) continue;
            getLookControl().setLookAt(to.x, to.y, to.z, 60, 60);
            v.hurt(net.indcomplex.core.DamageTypes.bullet(sl, this, this), 6f * damageScale() * (weapon == 2 ? 2f : 1f));
            Vec3 d = to.subtract(from); double len = d.length(); d = d.normalize();
            for (double x = 1.5; x < len; x += 1.5) { Vec3 pt = from.add(d.scale(x)); sl.sendParticles(ParticleTypes.CRIT, pt.x, pt.y, pt.z, 1, 0, 0, 0, 0); }
            sl.playSound(null, getX(), getY(), getZ(), net.indcomplex.core.ModSounds.GUN_RIFLE.get(), SoundSource.HOSTILE, 2f, 1f);
            return;
        }
    }
    /** Wounded guards recover while they are near their barracks and not fighting. */
    private void rest() {
        if (home != null && getTarget() == null && getHealth() < getMaxHealth() && blockPosition().distSqr(home) < 100) heal(1f);
    }
    @Override protected boolean friendly(Player p) {
        if (p.getUUID().equals(owner) || net.indcomplex.property.CompanyLand.member(level(), blockPosition(), p.getUUID())) return true;
        if (owner == null || !(level() instanceof ServerLevel sl)) return false;
        Claim c = PropertyData.get(sl.getServer().overworld()).claimAt(p.getBlockX(), p.getBlockZ());
        return c != null && c.isMember(p.getUUID()) && c.isMember(owner);
    }
    @Override public boolean hurt(DamageSource src, float amt) {
        if (src.getEntity() instanceof Player p && friendly(p)) return false;
        boolean r = super.hurt(src, amt);
        if (r && src.getEntity() instanceof LivingEntity le && !(le instanceof Player) && (!(le instanceof SecurityGuard) || net.indcomplex.underworld.Gang.is(le))) defend(le);   // crimeguards
        return r;
    }

    private boolean threat(LivingEntity e) {
        if (e == this || !e.isAlive() || e instanceof SecurityGuard && !net.indcomplex.underworld.Gang.is(e) || e instanceof Player) return false;   // crimeguards: gang guards are threats
        if (e instanceof Enemy) return true;
        if (e instanceof Mob m) {
            if (m.getTags().contains(RAIDER_TAG)) return true;
            LivingEntity t = m.getTarget();
            return t instanceof SecurityGuard sg && owner.equals(sg.getOwnerId()) || t != null && t.getUUID().equals(owner);
        }
        return false;
    }
    private void scan(ServerLevel sl) {
        double r = isNight() && !nvg ? 16 : 32;
        LivingEntity best = null; double bd = r * r;
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(r, postFace != null && postRaised ? 28 : 10, r), this::threat)) {
            double d = postFace != null && postRaised ? e.position().subtract(position()).horizontalDistanceSqr() : distanceToSqr(e);   // milbase: height costs a tower guard no sight
            if (d < bd && (d < 100 || hasLineOfSight(e))) { bd = d; best = e; }
        }
        if (best != null) setTarget(best);
    }
    /** Trespassers on the owner's deed: warned first, hunted after 8 seconds. Owner and partners are never touched. */
    private void watchIntruders(ServerLevel sl) {
        Claim c = PropertyData.get(sl.getServer().overworld()).claimAt(getBlockX(), getBlockZ());
        if (c == null || c.kind != Claim.Kind.DEED || !c.isMember(owner)) return;
        long now = sl.getGameTime();
        for (ServerPlayer p : sl.players()) {
            if (p.isSpectator() || !p.isAlive() || distanceToSqr(p) > 48 * 48) continue;
            boolean in = c.contains(p.getBlockX(), p.getBlockZ()) && !c.isMember(p.getUUID())
                    && !net.indcomplex.fort.FortGate.guest(net.indcomplex.fort.FortData.get(sl).guests.get(c.owner), p.getGameProfile().getName());
            if (!in) { intruders.remove(p.getUUID()); continue; }
            Long since = intruders.putIfAbsent(p.getUUID(), now);
            if (since == null) p.displayClientMessage(Component.literal("Private property. Garrison guards on duty: leave now.").withStyle(net.minecraft.ChatFormatting.RED), true);
            else if (now - since >= 160 && getTarget() == null) provoke(p);
        }
    }

    private void medkit(ServerLevel sl) {
        if (medkits > 0 && getHealth() < getMaxHealth() * 0.4f && tickCount - lastMed > 60) {
            lastMed = tickCount; medkits--;
            heal(getMaxHealth() * 0.5f);
            sl.sendParticles(ParticleTypes.HEART, getX(), getY() + 2, getZ(), 6, .3, .3, .3, .02);
            sl.playSound(null, blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1f, 1.4f);
        }
    }

    /** Off the deed for 5 minutes (sold or pushed away): the guard walks back, then quits. */
    private void land(ServerLevel sl) {
        if (free || order == O_FOLLOW) { strayTicks = 0; return; }
        if (GuardSites.owns(sl, blockPosition(), owner)) { strayTicks = 0; return; }
        if (Compounds.ownTerritory(sl, blockPosition(), owner)) { strayTicks = 0; return; }
        strayTicks += 20;
        if (strayTicks == 200 && postPos != null && getTarget() == null) getNavigation().moveTo(postPos.getX() + .5, postPos.getY(), postPos.getZ() + .5, 1.0);
        if (strayTicks > 6000 && postPos != null && GuardSites.owns(sl, postPos, owner)) return;
        if (strayTicks > 6000) quit("this land is no longer yours");
    }

    /** Test/dev: pretend n days passed. */
    public void addOwedDays(int n) { payroll.owed += n; }
    public int owedDays() { return payroll.owed; }

    public void quit(String why) {
        if (level() instanceof ServerLevel sl && owner != null) {
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(owner);
            if (p != null) p.sendSystemMessage(Component.literal("[Garrison] " + tierInfo().title + " guard " + rosterName + " quit: " + why + ".").withStyle(net.minecraft.ChatFormatting.GOLD));
        }
        dismiss();
    }
    private boolean quitting;

    @Override public void die(DamageSource src) {
        if (level() instanceof ServerLevel sl && owner != null && !quitting) { GarrisonData.get(sl).forget(getUUID()); Respawns.queue(sl, this); }
        releaseCrew();
        super.die(src);
    }
    @Override public void remove(Entity.RemovalReason r) { if (r != Entity.RemovalReason.UNLOADED_TO_CHUNK && r != Entity.RemovalReason.CHANGED_DIMENSION) releaseCrew(); super.remove(r); }

    /** Never shoot the owner, partners or other hired staff (the parent guard already skips SecurityGuards). */
    @Override public boolean isHostileTo(Player p) { return !friendly(p) && super.isHostileTo(p); }

    /** Short surnames for the roster. */
    static final class Names {
        static final String[] N = {"Kovac", "Reyes", "Hale", "Brandt", "Okafor", "Vance", "Moretti", "Sato", "Lindqvist", "Duarte", "Pryce", "Novak", "Hollis", "Tran", "Mercer", "Ibarra", "Stahl", "Cole", "Navarro", "Whitlock",
                "Abbott", "Alvarez", "Barlow", "Becker", "Bellamy", "Boone", "Bristow", "Calloway", "Castell", "Corbin", "Dalton", "Decker", "Delgado", "Dorsey", "Eklund", "Farrow", "Fischer", "Fonseca", "Garrick", "Gibbs",
                "Granger", "Haddad", "Harlan", "Hayashi", "Hendricks", "Holt", "Jansen", "Keller", "Kimura", "Kowalski", "Larkin", "Leblanc", "Lowell", "Maddox", "Marsh", "Mbeki", "Munro", "Nash", "Nilsson", "Osei",
                "Padilla", "Petrov", "Quinn", "Rahman", "Ramsey", "Rourke", "Salazar", "Schaefer", "Silva", "Stroud", "Takeda", "Thorne", "Ueda", "Varga", "Voss", "Walsh", "Weaver", "Winslow", "Yates", "Zeller"};
        /** 042: nobody else who works for this owner or on this site is called that, those still on their way included. */
        static String pick(ServerLevel l, UUID owner, BlockPos at) {
            java.util.Set<String> used = new java.util.HashSet<>();
            GuardSites.Site site = owner == null || at == null ? null : GuardSites.at(l.getServer(), owner, at);
            GarrisonData d = GarrisonData.get(l);
            for (CompoundTag r : d.roster.values()) if (r.hasUUID("o") && r.getUUID("o").equals(owner) || site != null && r.contains("s") && site.contains(BlockPos.of(r.getLong("s")))) used.add(r.getString("n"));
            for (GarrisonData.Ticket t : d.tickets) if (t.owner.equals(owner) || site != null && site.contains(t.anchor())) used.add(t.name);
            List<String> free = new java.util.ArrayList<>(List.of(N));
            free.removeAll(used);
            return free.isEmpty() ? N[l.random.nextInt(N.length)] : free.get(l.random.nextInt(free.size()));
        }
    }
}
