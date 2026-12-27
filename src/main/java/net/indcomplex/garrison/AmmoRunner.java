/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.garrison;

import net.indcomplex.airdef.AirSupply;
import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.compound.Compounds;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.milbase.CrewRole;
import net.indcomplex.milbase.MilBase;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Hired ammo runner: takes ammo from the owner's dump and walks it to the emptiest device within 96 blocks of that dump.
 * 043: the missile loader of the control center (kind crew_loader) is the same person with a site to stay on; both push missiles on a cart,
 * also from racks and chests of the site, and put them into the launcher one by one.
 */
public class AmmoRunner extends PathfinderMob implements Staff {
    /** Loaded ones, server only. */
    private static final Set<AmmoRunner> LOADED = Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());
    private static final EntityDataAccessor<ItemStack> CARGO = SynchedEntityData.defineId(AmmoRunner.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Integer> WORK = SynchedEntityData.defineId(AmmoRunner.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<BlockPos> AT = SynchedEntityData.defineId(AmmoRunner.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Integer> LIFT = SynchedEntityData.defineId(AmmoRunner.class, EntityDataSerializers.INT);
    private static final int STUCK = 600;

    private UUID owner;
    private String rosterName = "", kind = "runner";
    private final Payroll payroll = new Payroll();
    private BlockPos home, dumpPos, devPos;
    private ItemStack load = ItemStack.EMPTY;
    public long delivered;
    private boolean leaving;
    private int plan;
    private int hold, waited;
    private int packing, packAll;

    public AmmoRunner(EntityType<? extends AmmoRunner> t, Level l) {
        super(t, l); setPersistenceRequired(); xpReward = 0;
        if (getNavigation() instanceof GroundPathNavigation n) { n.setCanOpenDoors(true); n.setCanPassDoors(true); }
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 30).add(Attributes.ARMOR, 4).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.FOLLOW_RANGE, 128);
    }

    public static AmmoRunner create(ServerLevel l, BlockPos p, UUID owner, CompoundTag profile) { return create(l, p, owner, profile, "runner"); }
    /** kind = "runner" or crew_loader. */
    public static AmmoRunner create(ServerLevel l, BlockPos p, UUID owner, CompoundTag profile, String kind) {
        AmmoRunner r = Garrison.RUNNER.get().create(l);
        if (r == null) return null;
        r.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, l.random.nextFloat() * 360f, 0);
        r.owner = owner; r.home = p; r.kind = kind;
        if (profile != null && profile.hasUUID("uid")) r.setUUID(profile.getUUID("uid"));   // sitesec
        if (profile != null) r.loadProfile(profile);
        if (r.rosterName.isEmpty()) r.rosterName = HiredGuard.Names.pick(l, owner, p);
        r.setCustomName(Component.literal(r.job() + " " + r.rosterName));
        r.setItemSlot(EquipmentSlot.HEAD, HiredGuard.stack("ballistic_helmet"));
        for (EquipmentSlot s : EquipmentSlot.values()) r.setDropChance(s, 0f);
        l.addFreshEntity(r);
        return r;
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { super.defineSynchedData(b); b.define(CARGO, ItemStack.EMPTY); b.define(WORK, 0); b.define(LIFT, 0); b.define(AT, BlockPos.ZERO); }
    @Override public void onAddedToLevel() { super.onAddedToLevel(); if (!level().isClientSide) LOADED.add(this); }
    @Override public void onRemovedFromLevel() { super.onRemovedFromLevel(); LOADED.remove(this); }
    static void clear() { LOADED.clear(); }
    public static List<AmmoRunner> all(ServerLevel sl) { List<AmmoRunner> out = new ArrayList<>(); for (AmmoRunner r : LOADED) if (r.level() == sl && r.isAlive() && r.owner != null) out.add(r); return out; }
    public boolean ready() { return fit(); }

    // ------------------------------------------------------------------ what others ask
    /** Every loaded runner and loader of this site. */
    public static List<AmmoRunner> on(ServerLevel sl, GuardSites.Site site) {
        List<AmmoRunner> out = new ArrayList<>();
        for (AmmoRunner r : LOADED) if (r.level() == sl && r.isAlive() && r.anchor() != null && site.contains(r.anchor()) && GuardSites.shares(site, r.owner)) out.add(r);
        out.sort(Comparator.comparing(AmmoRunner::rosterName));
        return out;
    }
    /** How many of them can work now. */
    public static int working(ServerLevel sl, GuardSites.Site site) { int n = 0; for (AmmoRunner r : on(sl, site)) if (r.fit()) n++; return n; }
    public boolean loader() { return kind.equals(CrewRole.LOADER.id); }
    private boolean fit() { return !loader() || MilBase.on() && !payroll.unpaid(); }
    public BlockPos target() { return devPos; }
    public ItemStack cargo() { return level().isClientSide ? entityData.get(CARGO) : load; }
    public int work() { return entityData.get(WORK) & 7; }
    public boolean cart() { return (entityData.get(WORK) & 8) != 0; }
    public boolean longCart() { return (entityData.get(WORK) & 16) != 0; }
    public int tube() { return entityData.get(WORK) >> 5; }
    public BlockPos worksAt() { return entityData.get(AT); }
    public float lift() { return entityData.get(LIFT) / 100f; }
    /** client: the hoist moves evenly between two messages of the server */
    private float hoist, hoistO;
    public float hoist(float pt) { return net.minecraft.util.Mth.lerp(pt, hoistO, hoist); }
    @Override public void tick() {
        super.tick();
        if (!level().isClientSide) return;
        float to = lift();
        if (to <= 0 || to < hoist - 0.1f) hoist = hoistO = to; else { hoistO = hoist; hoist += net.minecraft.util.Mth.clamp(to - hoist, 0, to > hoist + 0.15f ? 0.1f : 0.02f); }
    }
    @Override public AABB getBoundingBoxForCulling() { return cart() ? getBoundingBox().inflate(6) : super.getBoundingBoxForCulling(); }
    public String blocked() { return stuck < 200 ? "" : blocker; }
    public String state() {
        if (!fit()) return payroll.unpaid() ? "Not paid, does not work" : "Hired crews are switched off";
        String what = load.isEmpty() ? "" : load.getCount() + "x " + load.getHoverName().getString();
        String at = blocked().isEmpty() ? "" : ". In his way: " + blocked();
        return switch (work()) {
            case 1 -> "Going to the store" + at;
            case 2 -> "Taking missiles from the store";
            case 3 -> "Bringing " + what + at;
            case 4 -> "Loading tube " + (tube() + 1) + ", " + load.getCount() + " on the cart";
            case 5 -> "Bringing back " + what + at;
            default -> what.isEmpty() ? "Waiting, nothing to load" : "Holding " + what + ": no store to put it in";
        };
    }
    private String job() { return loader() ? "Missile loader" : "Ammo runner"; }

    @Override public UUID ownerId() { return owner; }
    @Override public String rosterName() { return rosterName; }
    @Override public String kind() { return kind; }
    @Override public int wage() { return loader() ? CrewRole.LOADER.wage : Tier.RUNNER_WAGE; }
    @Override public String line() {
        return job() + " " + rosterName + " | $" + wage() + "/day | " + (load.isEmpty() ? "waiting" : "carrying " + load.getCount() + "x " + load.getHoverName().getString()) + " | moved " + delivered;
    }
    @Override public CompoundTag profile() {
        CompoundTag t = new CompoundTag();
        t.putString("name", rosterName); t.putLong("pay", payroll.lastDay); t.putInt("owed", payroll.owed); t.putLong("moved", delivered);
        if (loader()) t.putInt("warned", payroll.warned);
        if (home != null) t.putLong("home", home.asLong());
        if (site != null) t.putLong("site", site.asLong());   // sitesec
        return t;
    }
    private void loadProfile(CompoundTag t) {
        rosterName = t.getString("name"); payroll.lastDay = t.contains("pay") ? t.getLong("pay") : -1; payroll.owed = t.getInt("owed"); payroll.warned = t.getInt("warned"); delivered = t.getLong("moved");
        if (t.contains("home")) home = BlockPos.of(t.getLong("home"));
        site = t.contains("site") ? BlockPos.of(t.getLong("site")) : null;   // sitesec
    }
    // sitesec: below
    private BlockPos site;
    @Override public BlockPos anchor() {
        if (site == null && level() instanceof ServerLevel sl && owner != null && GuardSites.owns(sl, blockPosition(), owner)) site = blockPosition();
        return site;
    }
    @Override public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        if (owner != null) t.putUUID("Owner", owner);
        t.put("Garrison", profile());
        if (loader()) t.putString("Job", kind);
        if (!load.isEmpty()) t.put("Load", load.save(registryAccess()));
        if (devPos != null) t.putLong("Dev", devPos.asLong());
        if (dumpPos != null) t.putLong("Store", dumpPos.asLong());
    }
    @Override public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        owner = t.hasUUID("Owner") ? t.getUUID("Owner") : null;
        if (t.contains("Job")) kind = t.getString("Job");
        loadProfile(t.getCompound("Garrison"));
        load = t.contains("Load") ? ItemStack.parseOptional(registryAccess(), t.getCompound("Load")) : ItemStack.EMPTY;
        devPos = t.contains("Dev") ? BlockPos.of(t.getLong("Dev")) : null;
        dumpPos = t.contains("Store") ? BlockPos.of(t.getLong("Store")) : null;
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 8f) { @Override public boolean canUse() { return work() == 0 && super.canUse(); } });
        goalSelector.addGoal(6, new RandomLookAroundGoal(this) { @Override public boolean canUse() { return work() == 0 && super.canUse(); } });
    }
    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override public boolean canPickUpLoot() { return false; }

    // ------------------------------------------------------------------ what to do next
    private GuardSites.Site land;
    private long landAt = Long.MIN_VALUE;
    private GuardSites.Site land(ServerLevel sl) {
        long now = sl.getGameTime();
        if (landAt == Long.MIN_VALUE || now < landAt || now - landAt >= 100) { landAt = now; land = GuardSites.at(sl.getServer(), owner, anchor()); }
        return land;
    }
    private List<AmmoStores.Store> stores(ServerLevel sl) {
        List<AmmoStores.Store> out = new ArrayList<>();
        GuardSites.Site s = land(sl);
        if (s != null) out.addAll(AmmoStores.of(sl, s));
        if (!loader()) for (CompoundDevice x : Compounds.owned(sl, owner)) if (x instanceof AmmoDumpBE b && (s == null || !s.contains(b.getBlockPos()))) out.add(new AmmoStores.Store(sl, b.getBlockPos()));
        return out;
    }
    private List<CompoundDevice> weapons(ServerLevel sl) {
        List<CompoundDevice> out = new ArrayList<>();
        GuardSites.Site s = land(sl);
        for (CompoundDevice d : Compounds.all(sl)) {
            boolean here = s != null && s.contains(d.devicePos());
            if (!d.ammoTypes().isEmpty() && (loader() ? here && (d instanceof AirSupply.Launcher || GuardSites.shares(s, d.owner())) : owner.equals(d.owner()) || here && d instanceof AirSupply.Launcher)) out.add(d);
        }
        return out;
    }
    /** What others already bring to this weapon. */
    private int coming(CompoundDevice d) {
        int n = 0;
        for (AmmoRunner r : LOADED) if (r != this && r.level() == level() && d.devicePos().equals(r.devPos) && r.isAlive() && r.fit()) n += r.load.isEmpty() ? r.plan : r.load.getCount();
        return n;
    }
    private static int bag(CompoundDevice d, Item it) { return d instanceof AirSupply.Launcher l ? l.perTrip() : Math.min(128, it.getDefaultMaxStackSize() == 16 ? 4 : it.getDefaultMaxStackSize()); }

    private void findJob(ServerLevel sl, Item only) {
        CompoundDevice best = null; AmmoStores.Store from = null; float fill = 2f;
        List<AmmoStores.Store> all = only == null ? stores(sl) : List.of();
        for (CompoundDevice d : weapons(sl)) {
            boolean launcher = d instanceof AirSupply.Launcher;
            float f = d.ammoFill();
            if (f >= fill || !launcher && f >= 0.9f) continue;
            for (Item it : d.ammoTypes()) {
                int room = d.ammoSpace(it) - coming(d);
                if (room <= 0 || only != null && only != it) continue;
                if (only != null) { best = d; fill = f; break; }
                AmmoStores.Store use = null;
                double near = AmmoStores.REACH;
                for (AmmoStores.Store s : all) { double q = s.far(d.devicePos()); if (q <= near && s.have(it) > 0) { use = s; near = q; } }
                if (use == null) continue;
                best = d; from = use; fill = f; plan = Math.min(Math.min(room, bag(d, it)), use.have(it));
                break;
            }
        }
        if (best == null) return;
        devPos = best.devicePos().immutable();
        if (from != null) dumpPos = from.at();
        fresh();
    }

    // ------------------------------------------------------------------ walking
    private int walk, stuck, tries;
    public int lost;
    private String blocker = "";
    private BlockPos stand, standFor;
    private Vec3 last = Vec3.ZERO;
    private void fresh() { walk = stuck = tries = settle = 0; blocker = ""; stand = standFor = null; }
    private int settle;
    private long again;
    private static final String NO_PLACE = "no free place beside it on this land";

    private static List<BlockPos> room(ServerLevel sl, BlockPos p) { int r = net.indcomplex.sentry.GunRoom.side(sl, p); return r == 0 ? List.of(p) : List.of(p.offset(-r, 0, -r), p.offset(r, 0, r)); }
    private static AABB box(List<BlockPos> cells) {
        AABB b = null;
        for (BlockPos p : cells) b = b == null ? new AABB(p) : b.minmax(new AABB(p));
        return b;
    }
    private static boolean open(ServerLevel sl, BlockPos p) {
        return sl.getBlockState(p).getCollisionShape(sl, p).isEmpty() && sl.getBlockState(p.above()).getCollisionShape(sl, p.above()).isEmpty()
                && sl.getFluidState(p).isEmpty() && !sl.getBlockState(p.below()).getCollisionShape(sl, p.below()).isEmpty();
    }
    private static double cartLength(boolean big) { return big ? 3.9 : 3.2; }
    private BlockPos side(ServerLevel sl, BlockPos p, AABB b, AirSupply.Launcher l, boolean cart) {
        int far = !cart ? 1 : l != null && !l.battery() ? 4 : 5;   // the cart stays clear of the truck and of the crates
        BlockPos other = null;
        for (AmmoRunner r : LOADED) if (r != this && r.level() == sl && r.isAlive() && r.stand != null && p.equals(r.standFor)) other = r.stand;
        List<BlockPos> free = List.of();
        for (int pass = 0; pass < 4 && free.isEmpty(); pass++) for (int gap = far; gap > 0 && free.isEmpty(); gap--) {
            free = new ArrayList<>();
            for (BlockPos q : ring(sl, b, gap)) if ((pass % 2 == 0 ? here(sl, q) : !here(sl, q) && open(sl, q.getX(), q.getZ())) && (pass > 1 || clear(sl, q, b)) && (other == null || other.distSqr(q) >= 6)) free.add(q);
        }
        if (free.isEmpty()) { BlockPos q = Garrison.freeSpot(sl, p); return here(sl, q) || open(sl, q.getX(), q.getZ()) ? q : null; }
        final BlockPos mate = other;
        List<Vec3> best = l == null ? List.of() : l.spots();
        free.sort(Comparator.comparingDouble(q -> mate != null && l != null ? q.distSqr(mate) : best.isEmpty() ? q.distSqr(blockPosition())
                : best.stream().mapToDouble(v -> v.distanceToSqr(q.getX() + .5, q.getY(), q.getZ() + .5)).min().orElse(0) + q.distSqr(blockPosition()) * 0.0001));
        return free.get(tries == 0 ? 0 : (tries * 3) % free.size());
    }
    private boolean here(ServerLevel sl, BlockPos q) { GuardSites.Site s = land(sl); return s != null && s.contains(q); }
    private boolean open(ServerLevel sl, int x, int z) { net.indcomplex.property.Claim c = net.indcomplex.command.Site.claimAt(sl, x, z); return c == null || c.isMember(owner); }
    /** No wall between this place and the thing. */
    private static boolean clear(ServerLevel sl, BlockPos q, AABB b) {
        double x = q.getX() + .5, z = q.getZ() + .5, dx = Math.clamp(x, b.minX, b.maxX) - x, dz = Math.clamp(z, b.minZ, b.maxZ) - z, len = Math.sqrt(dx * dx + dz * dz);
        for (double t = 0.5; t < len - 0.3; t += 0.5) { BlockPos c = BlockPos.containing(x + dx / len * t, q.getY() + 1, z + dz / len * t); if (!sl.getBlockState(c).getCollisionShape(sl, c).isEmpty()) return false; }
        return true;
    }
    public BlockPos placeAt(ServerLevel sl, BlockPos p, AABB b) { return side(sl, p, b, null, true); }
    private static List<BlockPos> ring(ServerLevel sl, AABB b, int gap) {
        List<BlockPos> free = new ArrayList<>();
        int x0 = (int) b.minX, x1 = (int) b.maxX, z0 = (int) b.minZ, z1 = (int) b.maxZ, y = (int) Math.floor(b.minY);
        for (int x = x0 - gap; x < x1 + gap; x++) for (int z = z0 - gap; z < z1 + gap; z++) {
            boolean ox = x < x0 || x >= x1, oz = z < z0 || z >= z1;
            if (ox == oz || ox && x != x0 - gap && x != x1 + gap - 1 || oz && z != z0 - gap && z != z1 + gap - 1) continue;   // the ring only, no corners
            for (int dy : new int[]{0, -1, 1}) { BlockPos q = new BlockPos(x, y + dy, z); if (open(sl, q)) { free.add(q); break; } }
        }
        return free;
    }
    private boolean reach(ServerLevel sl, BlockPos p, List<BlockPos> cells, AirSupply.Launcher l, boolean cart, boolean big) {
        AABB b = box(cells);
        double dx = Math.max(0, Math.max(b.minX - getX(), getX() - b.maxX)), dz = Math.max(0, Math.max(b.minZ - getZ(), getZ() - b.maxZ)), dy = Math.max(0, Math.max(b.minY - 1.6 - getY(), getY() - b.maxY));
        if (stand == null || !p.equals(standFor)) {
            if (sl.getGameTime() < again && blocker.equals(NO_PLACE)) return false;
            stand = side(sl, p, b, l, cart); standFor = p; settle = 0;
            if (stand == null) { again = sl.getGameTime() + 100; blocker = NO_PLACE; stuck = 200; getNavigation().stop(); return false; }
            if (blocker.equals(NO_PLACE)) { blocker = ""; stuck = 0; }
        }
        double off = position().distanceToSqr(stand.getX() + .5, stand.getY(), stand.getZ() + .5);
        boolean there = off < 4 || l == null && !cart && dx * dx + dz * dz < 1.6 * 1.6;
        if (there && dy < 1) {
            getNavigation().stop();
            if (cart && off > 0.09 && settle < 40) { settle += 5; getMoveControl().setWantedPosition(stand.getX() + .5, stand.getY(), stand.getZ() + .5, 0.7); return false; }   // the last step
            face(sl, b, cart, big);
            if (walk > 0) { BlockPos at = stand, of = standFor; fresh(); stand = at; standFor = of; settle = 40; }
            return true;
        }
        if (walk % 20 == 0 || getNavigation().isDone()) getNavigation().moveTo(stand.getX() + .5, stand.getY(), stand.getZ() + .5, 1.0);
        walk += 5;
        boolean moves = position().distanceToSqr(last) > 0.02;
        last = position();
        if (!moves) { stuck += 5; if (stuck % 100 == 0) blocker = inWay(sl, b.getCenter()); }
        if (stuck >= STUCK || walk >= STUCK * 5) {
            stuck = walk = 0; stand = null; lost++;
            if (tries++ > 0) {
                BlockPos at = side(sl, p, b, l, cart);
                if (at == null) return false;
                getNavigation().stop();
                teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
                fresh();
                stand = at; standFor = p;
            }
        }
        return false;
    }
    private void face(ServerLevel sl, AABB b, boolean cart, boolean big) {
        Vec3 to = alongside(b);
        double x = to.x - getX(), z = to.z - getZ();
        if (cart && x * x + z * z < cartLength(big) * cartLength(big)) {
            double len = Math.max(0.01, Math.sqrt(x * x + z * z)), sx = -z / len, sz = x / len;
            int[] room = new int[2];
            for (int s = 0; s < 2; s++) for (int d = 1; d < 5; d++) { if (!open(sl, BlockPos.containing(getX() + (s == 0 ? sx : -sx) * d, getY() + 0.2, getZ() + (s == 0 ? sz : -sz) * d))) break; room[s]++; }
            x = room[1] > room[0] ? -sx : sx; z = room[1] > room[0] ? -sz : sz;
        }
        float yaw = (float) (net.minecraft.util.Mth.atan2(-x, z) * net.minecraft.util.Mth.RAD_TO_DEG);
        setYRot(yaw); setYHeadRot(yaw); setYBodyRot(yaw);
        if (!cart) getLookControl().setLookAt(to);
    }
    private Vec3 alongside(AABB b) { return new Vec3(Math.clamp(getX(), b.minX, b.maxX), b.getCenter().y, Math.clamp(getZ(), b.minZ, b.maxZ)); }
    private String inWay(ServerLevel sl, Vec3 to) {
        Vec3 v = new Vec3(to.x - getX(), 0, to.z - getZ());
        double len = v.length();
        for (double q = 0.6; q < Math.min(len - 1.5, 40); q += 0.4) for (int up = 1; up >= 0; up--) {
            BlockPos c = BlockPos.containing(getX() + v.x / len * q, getY() + up + 0.1, getZ() + v.z / len * q);
            if (!ChunkGate.has(sl, c)) return "land that is not loaded";
            BlockState s = sl.getBlockState(c);
            if (!s.getCollisionShape(sl, c).isEmpty() && (up == 1 || !sl.getBlockState(c.above()).getCollisionShape(sl, c.above()).isEmpty())) return s.getBlock().getName().getString();
        }
        Path path = getNavigation().getPath();
        return path == null || !path.canReach() ? "the ground" : "somebody";
    }

    // ------------------------------------------------------------------ the work
    private void work(ServerLevel sl) {
        int now = 0;
        CompoundDevice dev = devPos == null ? null : Compounds.at(sl, devPos);
        AmmoStores.Store store = dumpPos == null ? null : new AmmoStores.Store(sl, dumpPos);
        if (store != null && !store.there()) store = null;
        boolean missile = !load.isEmpty() && AirSupply.isMissile(load.getItem()) || load.isEmpty() && dev instanceof AirSupply.Launcher;
        boolean big = !load.isEmpty() ? load.is(AirSupply.missile(true)) : dev instanceof AirSupply.Launcher q && q.battery();
        int tube = 0;
        BlockPos at = BlockPos.ZERO;
        if (load.isEmpty() || store == null || !missile) packing = 0;
        if (!fit()) { getNavigation().stop(); hold = 0; }
        else if (packing > 0) { packing -= 5; now = 2; at = dumpPos; getNavigation().stop(); if (packing % 40 < 5) playSound(SoundEvents.CHAIN_PLACE, 0.8f, 0.8f); if (packing <= 0) fresh(); }   // the hoist lays them on the cart
        else if (!load.isEmpty()) {
            if (devPos != null && dev == null && waited < 200) { waited += 5; now = 3; getNavigation().stop(); }   // its land may still be loading
            else if (dev != null && dev.ammoSpace(load.getItem()) > 0) {
                waited = 0;
                boolean launcher = dev instanceof AirSupply.Launcher;
                if (reach(sl, devPos, dev instanceof AirSupply.Launcher l ? l.cells() : room(sl, devPos), dev instanceof AirSupply.Launcher l ? l : null, missile, big)) {
                    if (dev instanceof AirSupply.Launcher l) { now = 4; at = devPos; if (hold == 0) mine = l.tube(busy()); tube = mine; hoist(sl, l); }
                    else {
                        int took = dev.addAmmo(load.getItem(), load.getCount());
                        delivered += took; load.shrink(took); devPos = null;
                        swing(InteractionHand.MAIN_HAND);
                    }
                } else { now = 3; hold = 0; }
                if (launcher && load.isEmpty()) devPos = null;
            } else {
                waited = 0; hold = 0; devPos = null;
                findJob(sl, load.getItem());   // full or gone: another one that needs them, else back to a store
                if (devPos == null) now = bring(sl, store);
            }
        } else if (dev != null && store != null) {
            Item it = null;
            for (Item x : dev.ammoTypes()) if (dev.ammoSpace(x) - coming(dev) > 0 && store.have(x) > 0) { it = x; break; }
            if (it == null) { devPos = null; hold = 0; }
            else if (reach(sl, dumpPos, List.of(dumpPos), null, missile, big)) {
                now = 2;
                hold += 5;
                if (!missile || hold >= 10) {
                    hold = 0;
                    load = store.take(it, Math.min(Math.min(dev.ammoSpace(it) - coming(dev), store.have(it)), bag(dev, it)));
                    if (load.isEmpty()) devPos = null; else if (missile) { packing = packAll = load.getCount() * (big ? 60 : 40); at = dumpPos; playSound(SoundEvents.IRON_TRAPDOOR_OPEN, 1f, 0.7f); }
                    else swing(InteractionHand.MAIN_HAND);
                    if (packing == 0) fresh();
                } else if (hold % 15 == 0) swing(InteractionHand.MAIN_HAND);
            } else { now = 1; hold = 0; }
        } else {
            devPos = null; hold = 0;
            if (tickCount % 40 < 5) findJob(sl, null);
            if (devPos == null && home != null && distanceToSqr(home.getX(), home.getY(), home.getZ()) > 64 && getNavigation().isDone())
                getNavigation().moveTo(home.getX() + .5, home.getY(), home.getZ() + .5, 0.8);
        }
        if (devPos == null) plan = 0;
        missile = !load.isEmpty() ? AirSupply.isMissile(load.getItem()) : missile && devPos != null;
        entityData.set(WORK, now | (missile ? 8 : 0) | (missile && big ? 16 : 0) | tube << 5);
        entityData.set(AT, at);
        if (packing > 0) entityData.set(LIFT, 100 - 100 * packing / packAll); else if (now != 4) entityData.set(LIFT, now == 2 && !load.isEmpty() ? 100 : 0);
        if (!ItemStack.matches(entityData.get(CARGO), load)) entityData.set(CARGO, load.copy());
        setItemSlot(EquipmentSlot.MAINHAND, load.isEmpty() || missile ? ItemStack.EMPTY : load.copyWithCount(1));
    }
    private int mine;
    /** Tubes that other loaders are filling now. */
    private Set<Integer> busy() { Set<Integer> out = new java.util.HashSet<>(); for (AmmoRunner r : LOADED) if (r != this && r.level() == level() && r.isAlive() && r.work() == 4 && devPos.equals(r.devPos)) out.add(r.mine); return out; }
    /** One missile from the cart into its tube; big ones take longer. */
    private void hoist(ServerLevel sl, AirSupply.Launcher l) {
        l.loading(position());
        int all = l.ticksPerRound();
        if (hold == 0) playSound(SoundEvents.IRON_TRAPDOOR_OPEN, 1.2f, 0.6f);
        else if (hold % 40 == 0) playSound(SoundEvents.PISTON_EXTEND, 0.6f, 0.5f + 0.3f * hold / all);
        hold += 5;
        entityData.set(LIFT, Math.min(100, hold * 100 / all));
        if (hold < all) return;
        hold = 0;
        if (l.insert()) { load.shrink(1); delivered++; }
    }
    private int bring(ServerLevel sl, AmmoStores.Store store) {
        if (store == null) {
            AmmoStores.Store best = null;
            for (AmmoStores.Store s : stores(sl)) if ((s.isDump() || AirSupply.isMissile(load.getItem())) && (best == null || s.far(blockPosition()) < best.far(blockPosition()))) best = s;
            if (best == null) { getNavigation().stop(); return 0; }
            dumpPos = best.at(); store = best;
        }
        boolean missile = AirSupply.isMissile(load.getItem());
        if (reach(sl, dumpPos, List.of(dumpPos), null, missile, load.is(AirSupply.missile(true)))) {
            store.put(load);
            if (!load.isEmpty()) lay();   // no room left in there
            fresh();
        }
        return 5;
    }
    private void lay() {
        ItemStack s = load;
        load = ItemStack.EMPTY;
        if (s.isEmpty()) return;
        ItemEntity e = spawnAtLocation(s);
        if (e != null && AirSupply.isMissile(s.getItem())) e.setUnlimitedLifetime();
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel sl) || owner == null) return;
        if (tickCount % 5 == 0) work(sl);
        if (tickCount % 20 == 7) {
            GarrisonData d = GarrisonData.get(sl);
            if (d.dismissed.remove(getUUID())) { d.setDirty(); dismiss(); return; }
            if (payroll.tick(sl, this)) {
                ServerPlayer p = sl.getServer().getPlayerList().getPlayer(owner);
                if (p != null) p.sendSystemMessage(Component.literal("[Garrison] " + job() + " " + rosterName + " quit: two days without pay.").withStyle(ChatFormatting.GOLD));
                dismiss(); return;
            }
            d.note(getUUID(), this);
        }
    }

    @Override public void dismiss() {
        leaving = true;
        if (level() instanceof ServerLevel sl) {
            GarrisonData.get(sl).forget(getUUID());
            if (!load.isEmpty()) { AmmoStores.Store b = dumpPos == null ? null : new AmmoStores.Store(sl, dumpPos); if (b != null) b.put(load); lay(); }
        }
        discard();
    }
    @Override public void die(DamageSource src) {
        if (level() instanceof ServerLevel sl && owner != null && !leaving) { GarrisonData.get(sl).forget(getUUID()); lay(); Respawns.queue(sl, this); }
        super.die(src);
    }
    @Override protected InteractionResult mobInteract(Player p, InteractionHand hand) {
        if (owner == null || !owner.equals(p.getUUID())) return InteractionResult.PASS;
        if (!level().isClientSide) p.displayClientMessage(Component.literal(line()), false);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }
}
