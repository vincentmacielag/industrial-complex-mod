/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.core.DamageTypes;
import net.indcomplex.core.ModSounds;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.UUID;

/**
 * Warship: NPC patrol / corvette / frigate / destroyer of a nation (AI, shells, MGs, damage states, sinking) and the player's gunboat
 * (same entity, faction "player", crewable deck gun). Crew is visual only (drawn in the model).
 */
public class WarShip extends ShipBase {
    private static final EntityDataAccessor<Integer> CLS = SynchedEntityData.defineId(WarShip.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> FACTION = SynchedEntityData.defineId(WarShip.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Float> AIM_YAW = SynchedEntityData.defineId(WarShip.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> AIM_PITCH = SynchedEntityData.defineId(WarShip.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> ENGAGED = SynchedEntityData.defineId(WarShip.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> SINK = SynchedEntityData.defineId(WarShip.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MISSILES = SynchedEntityData.defineId(WarShip.class, EntityDataSerializers.INT);   // ShipMissiles: loaded tubes
    private static final EntityDataAccessor<Integer> LOCK = SynchedEntityData.defineId(WarShip.class, EntityDataSerializers.INT);       // entity id of the locked ship, -1 = none

    public static final double SHELL_SPEED = 2.5, ROCKET_SPEED = 1.5, SHELL_G = 0.03, ROCKET_G = 0.008;
    public static final int SINK_TICKS = 420;

    // ---- server state
    private Vec3 home = Vec3.ZERO; private float laneYaw; private boolean laneFwd = true;
    private int targetId = -1, scanCd, aiAge;
    private boolean nearPlayer = true;
    private final int[] cd = new int[8];
    private float srvAim;
    private int mgBurst;
    UUID lastAttacker; private long lastAttackTick;
    UUID hunts;
    private double sinkStartY;
    private int gunReload;
    int missileCd;
    private int landSaid;

    // ---- client state (per mount)
    public final float[] mYaw = new float[8], mYawO = new float[8], mPitch = new float[8], mPitchO = new float[8], recoil = new float[8], recoilO = new float[8];
    public final int[] flash = new int[8];
    public float sinkVis, sinkVisO;

    public WarShip(EntityType<? extends WarShip> type, Level level) {
        super(type, level);
        if (type == Naval.GUNBOAT.get()) {
            entityData.set(CLS, WarClass.GUNBOAT.ordinal());
            entityData.set(FACTION, "player");
            entityData.set(HEALTH, WarClass.GUNBOAT.hp);
        } else {
            this.noPhysics = true;
            this.blocksBuilding = false;
        }
    }

    public void init(WarClass c, String faction) {
        entityData.set(CLS, c.ordinal());
        entityData.set(FACTION, faction);
        entityData.set(HEALTH, c.hp);
        if (!c.player()) { setMissiles(ShipMissiles.stock(c)); missileCd = 260 + random.nextInt(300); }
        refreshDimensions();
        for (int i = 0; i < c.mounts.length; i++) { mYaw[i] = mYawO[i] = c.mounts[i].restYaw(); cd[i] = 40 + i * 17 + random.nextInt(40); }
    }
    public void setHome(Vec3 h, float yaw) { home = h; laneYaw = yaw; }

    public static WarShip forPlayer(ServerLevel l, WarClass c, UUID owner, String company) {
        WarShip s = (c.player() ? Naval.GUNBOAT : c.fleet != null ? Naval.FLEET_SHIP : Naval.WARSHIP).get().create(l);
        if (s == null) return null;
        if (!c.player()) s.init(c, "player");
        s.setOwner(owner, company);
        s.setMissiles(0); s.missileCd = 0;
        return s;
    }
    @Override public void setOwner(UUID who, String company) {
        if (!owned() && !cls().player()) { entityData.set(FACTION, "player"); entityData.set(ENGAGED, false); targetId = -1; aiFwd = aiSteer = 0; }   // a nation's ship changes hands
        super.setOwner(who, company);
    }
    /** Sailed by players (a gunboat, or any class with an owner): never sails or shoots by itself. */
    public boolean playerShip() { return cls().player() || owned(); }
    /** A frigate, destroyer ... that belongs to a player. */
    public boolean bigOwned() { return !cls().player() && owned(); }

    public WarClass cls() { if (entityData == null) return WarClass.CORVETTE; return WarClass.byIndex(entityData.get(CLS)); }
    public String faction() { return entityData.get(FACTION); }
    public boolean sinking() { return entityData.get(SINK) > 0; }
    public int sinkTicks() { return entityData.get(SINK); }
    public boolean engaged() { return entityData.get(ENGAGED); }
    public float aimYaw() { return entityData.get(AIM_YAW); }
    public float aimPitch() { return entityData.get(AIM_PITCH); }
    public float healthFrac() { return health() / maxHealth(); }
    public int missiles() { return entityData.get(MISSILES); }
    public void setMissiles(int n) { entityData.set(MISSILES, Mth.clamp(n, 0, ShipMissiles.tubes(cls()))); }
    void aim(boolean on, float yaw, float pitch) { entityData.set(ENGAGED, on); entityData.set(AIM_YAW, yaw); entityData.set(AIM_PITCH, pitch); }
    public int lockId() { return entityData.get(LOCK); }
    void setLock(int id) { entityData.set(LOCK, id); }
    public int hullNumber() { return Math.abs(getUUID().hashCode() % 90) + 10; }

    // ---------------------------------------------------------------- data / dims
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(CLS, 1).define(FACTION, "valemont").define(AIM_YAW, 0f).define(AIM_PITCH, 0f).define(ENGAGED, false).define(SINK, 0).define(MISSILES, 0).define(LOCK, -1);
    }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (CLS.equals(key)) refreshDimensions();
        if (isOwnerKey(key) && battleType() && owned()) { noPhysics = false; blocksBuilding = true; }
    }
    @Override public EntityDimensions getDimensions(Pose pose) {
        WarClass c = cls();
        // the hull is covered by hit segments (PartEntity); this box is only the ship's pivot / helm
        return EntityDimensions.scalable(3.0f, c.deck + 2.0f);
    }
    /** Battle ships live only while a player is near their battle. Saved ones were forgotten by the fleet list and piled up by the dozen. */
    private boolean leftover;
    private boolean battleType() { return getType() != Naval.GUNBOAT.get(); }
    private boolean battleShip() { return battleType() && !owned(); }
    @Override public boolean hasExactlyOnePlayerPassenger() { return !bigOwned() && super.hasExactlyOnePlayerPassenger(); }
    @Override public boolean shouldBeSaved() { return !battleShip() && !ShipOps.ours(faction()) && super.shouldBeSaved(); }
    @Override protected void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putInt("Cls", entityData.get(CLS)); t.putString("Faction", faction()); t.putInt("Sink", entityData.get(SINK));
        t.putDouble("Hx", home.x); t.putDouble("Hy", home.y); t.putDouble("Hz", home.z); t.putFloat("Lane", laneYaw);
        t.putDouble("SinkY", sinkStartY);
        t.putInt("ShipMissiles", missiles());
    }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        leftover = battleShip();
        if (t.contains("Cls")) entityData.set(CLS, t.getInt("Cls"));
        if (t.contains("Faction")) entityData.set(FACTION, t.getString("Faction"));
        entityData.set(SINK, t.getInt("Sink"));
        setMissiles(t.getInt("ShipMissiles"));   // 0 in ships saved before there were any
        home = new Vec3(t.getDouble("Hx"), t.getDouble("Hy"), t.getDouble("Hz")); laneYaw = t.getFloat("Lane"); sinkStartY = t.getDouble("SinkY");
        refreshDimensions();
    }
    @Override protected Component getTypeName() {
        WarClass c = cls();
        String f = faction();
        return Component.translatableWithFallback("entity.indcomplex.warship." + c.id, cap(f) + " " + cap(c.id));
    }
    private static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1).replace('_', ' '); }

    // ---------------------------------------------------------------- ShipBase tuning
    @Override public float maxHealth() { return entityData == null ? 100f : cls().hp; }
    @Override public double maxSpeed() { return cls().speed * (healthFrac() < 0.25f && !playerShip() ? 0.6 : 1.0); }
    @Override public double accel() { return cls().accel; }
    @Override public double turnRate() { return cls().turn; }
    @Override protected double draft() { return cls().draft; }
    @Override public int maxSeats() { return bigOwned() ? 2 : cls().seats; }
    @Override protected double halfLength() { return cls().len * 0.5; }
    @Override public float hornPitch() { return cls() == WarClass.DESTROYER ? 0.55f : cls() == WarClass.FRIGATE ? 0.7f : 0.9f; }
    @Override protected int wreckPlates() { return 10; }
    @Override public Item shipItem() { return cls().player() ? Naval.GUNBOAT_ITEM.get() : Naval.MARINE_ENGINE.get(); }
    @Override protected Vec3 seatOffset(int i) {
        float d = cls().deck, k = cls().k;
        if (cls() == WarClass.DESTROYER) return new Vec3(i == 0 ? 0 : -1.6, d + 4.7, 16.6);   // bridge: wheel, gunner next to it
        if (cls() == WarClass.FRIGATE) return new Vec3(i == 0 ? 0 : -1.5, d + 4.5, 14.2);
        return switch (i) {
            case 0 -> new Vec3(0.55 * k, d + 0.15 * k, -1.4 * k);
            case 1 -> new Vec3(0, d + 0.1 * k, 1.5 * k);
            case 2 -> new Vec3(-0.55 * k, d + 0.15 * k, -1.4 * k);
            default -> new Vec3(0, d + 0.1 * k, -4.6 * k);
        };
    }
    /** From the bridge down to the side deck (the middle of these ships is a solid house). */
    @Override public Vec3 getDismountLocationForPassenger(LivingEntity l) {
        if (!bigOwned()) return super.getDismountLocationForPassenger(l);
        ShipGeo g = ShipGeo.war(cls());
        float z = Math.min(10, g.halfLen * 0.4f);
        return position().add(new Vec3(g.half.at(z) - 1.3, g.top.at(z) + 0.05, z).yRot(-getYRot() * Mth.DEG_TO_RAD));
    }
    public boolean isGunner(Entity e) { return playerShip() && getPassengers().indexOf(e) == 1; }
    @Override public LivingEntity getControllingPassenger() { return playerShip() ? super.getControllingPassenger() : null; }
    @Override public boolean canBeCollidedWith() { return false; }
    @Override public boolean canCollideWith(Entity e) { return !bigOwned() && super.canCollideWith(e); }
    @Override protected int partPool() { return 40; }
    @Override public ShipGeo geo() { return sinking() || entityData == null ? null : ShipGeo.war(cls()); }
    @Override public boolean isPushable() { return cls().player(); }
    @Override protected boolean canAddPassenger(Entity p) { return playerShip() && !sinking() && super.canAddPassenger(p); }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(cls().len * 0.5 + 6, cls().deck + 14, cls().len * 0.5 + 6); }
    @Override protected InteractionResult interactBoard(Player player, InteractionHand hand) { return playerShip() ? super.interactBoard(player, hand) : InteractionResult.PASS; }
    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (bigOwned() && !sinking()) {
            InteractionResult used = NavyApi.shipUse(this, player, hand);
            if (used != InteractionResult.PASS) return used;
        }
        if (playerShip() && !sinking() && player.getItemInHand(hand).is(Naval.ANTI_SHIP_MISSILE.get()) && ShipMissiles.on() && missiles() < ShipMissiles.tubes(cls())) {
            if (!level().isClientSide && NavyRules.allowed(this, player)) ShipMissiles.loadOne(this, player, player.getItemInHand(hand));
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        return playerShip() ? super.interact(player, hand) : InteractionResult.PASS;
    }
    @Override public boolean isInvulnerableTo(DamageSource s) {
        return sinking() || super.isInvulnerableTo(s) || (!playerShip() && s.getEntity() instanceof WarShip w && w.faction().equals(faction()));
    }

    // ---------------------------------------------------------------- damage
    /** Is a point inside the hull (shell collision)? Oriented test in ship space. */
    public boolean shellHit(Vec3 p) {
        WarClass c = cls();
        Vec3 d = p.subtract(position());
        double a = getYRot() * Mth.DEG_TO_RAD;
        double lz = d.x * -Math.sin(a) + d.z * Math.cos(a);   // along the ship (forward +)
        double lx = d.x * Math.cos(a) + d.z * Math.sin(a);    // lateral
        if (Math.abs(lz) > c.len * 0.5) return false;
        if (Math.abs(lx) > c.hitBeam((float) lz) + 0.4) return false;
        return d.y > -0.4 && d.y < c.deck + 4.5 * c.k;
    }

    @Override public void takeShellHit(float dmg, String shooterFaction, UUID shooter) {
        if (level().isClientSide || sinking() || isRemoved()) return;
        if (shooter != null) {
            lastAttacker = shooter; lastAttackTick = level().getGameTime();
            if (!playerShip() && level() instanceof ServerLevel sl && sl.getPlayerByUUID(shooter) instanceof ServerPlayer sp) NavalWar.provoke(sp, faction(), sl.getGameTime());
        }
        applyDamage(dmg);
    }
    private void applyDamage(float dmg) {
        if (DeckPhysics.DBG) net.indcomplex.IndComplex.LOG.info("WARSHIP #{} ({}, {}) takes {} damage, hp {} -> {}", getId(), cls().id, faction(), dmg, health(), health() - dmg);
        hurtFlash = 8;
        level().broadcastEntityEvent(this, (byte) 2);
        setHealth(health() - dmg);
        if (health() <= 0) startSinking();
    }

    @Override public boolean hurt(DamageSource s, float amount) {
        if (level().isClientSide || isRemoved()) return true;
        if (cls().player()) return super.hurt(s, amount);
        if (isInvulnerableTo(s)) return false;
        Entity att = s.getEntity();
        if (owned()) {
            if (att instanceof Player p) { lastAttacker = p.getUUID(); lastAttackTick = level().getGameTime(); }
            applyDamage(amount);
            return true;
        }
        if (att instanceof Player p) {
            lastAttacker = p.getUUID(); lastAttackTick = level().getGameTime();
            NavalWar.provoke(p, faction(), level().getGameTime());
        }
        if (DeckPhysics.DBG) net.indcomplex.IndComplex.LOG.info("WARSHIP #{} hurt() by {} direct={} attacker={}", getId(), s.getMsgId(), s.getDirectEntity() == null ? "-" : s.getDirectEntity().getType().builtInRegistryHolder().key().location().getPath(), att == null ? "-" : att.getName().getString());
        playSound(SoundEvents.ANVIL_LAND, 0.4f, 1.2f + random.nextFloat() * 0.3f);
        applyDamage(amount);
        return true;
    }
    @Override protected void wreck() { startSinking(); }

    private void startSinking() {
        if (sinking()) return;
        entityData.set(SINK, 1);
        entityData.set(ENGAGED, false);
        sinkStartY = getY();
        if (owned()) NavyApi.onSink(this);
        onStartSinking();
        ejectPassengers();
        if (level() instanceof ServerLevel sl) {
            NavalWar.fx(sl, ParticleTypes.EXPLOSION_EMITTER, getX(), getY() + 2, getZ(), 2, cls().len * 0.1, 0.5, cls().len * 0.1, 0);
            NavalWar.fx(sl, ParticleTypes.LARGE_SMOKE, getX(), getY() + 3, getZ(), 40, cls().len * 0.12, 1.0, cls().len * 0.12, 0.05);
            sl.playSound(null, getX(), getY(), getZ(), ModSounds.EXPLOSION_BIG.get(), SoundSource.HOSTILE, 4.0f, 0.7f);
        }
    }

    protected void onStartSinking() {}

    private void finishSinking() {
        if (!(level() instanceof ServerLevel sl)) return;
        double sy = sinkStartY + cls().draft;
        spawnLoot(sl, "steel_nugget", Items.IRON_NUGGET, 8 + random.nextInt(12) + (int) cls().len / 4, sy);
        spawnLoot(sl, "steel_plate", Items.IRON_INGOT, 1 + random.nextInt(2) + cls().ordinal() / 2, sy);
        spawnLoot(sl, "rifle_ammo", Items.GUNPOWDER, 6 + random.nextInt(10), sy);
        if (playerShip() && missiles() > 0) spawnLoot(sl, "anti_ship_missile", Items.AIR, missiles(), sy);
        if (this instanceof FleetShip f) f.ops.lost().forEach((it, n) -> spawnLoot(sl, BuiltInRegistries.ITEM.getKey(it).getPath(), it, n, sy));   // 043
        NavalWar.fx(sl, ParticleTypes.BUBBLE_COLUMN_UP, getX(), sy - 1, getZ(), 30, 1.5, 0.5, 1.5, 0.1);
        ServerPlayer killer = lastAttacker != null && level().getGameTime() - lastAttackTick < 1200 ? sl.getServer().getPlayerList().getPlayer(lastAttacker) : null;
        NavalWar.sunk(sl, faction(), cls(), killer);
        discard();
    }
    private void spawnLoot(ServerLevel sl, String id, Item fallback, int n, double y) {
        Item it = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("indcomplex", id)).orElse(fallback);
        while (n > 0) {
            int c = Math.min(n, it.getDefaultMaxStackSize()); n -= c;
            ItemEntity ie = new ItemEntity(sl, getX() + (random.nextDouble() - 0.5) * cls().len * 0.4, y + 0.4, getZ() + (random.nextDouble() - 0.5) * cls().len * 0.4, new ItemStack(it, c));
            ie.setDeltaMovement((random.nextDouble() - 0.5) * 0.1, 0.25, (random.nextDouble() - 0.5) * 0.1);
            sl.addFreshEntity(ie);
        }
    }

    // ---------------------------------------------------------------- tick
    @Override public void tick() {
        if (leftover && !level().isClientSide) { discard(); return; }
        if (!level().isClientSide && tickCount > 26000 && !playerShip() && ShipOps.ours(faction())) { discard(); return; }   // 043: a raider sails away in the end
        if (hunts != null && tickCount % 20 == 0 && !sinking() && level() instanceof ServerLevel hl && !(hl.getEntity(hunts) instanceof WarShip j && !j.sinking())) { discard(); return; }
        WarClass c = cls();
        if (!level().isClientSide) {
            if (sinking()) { serverSinkTick(); return; }
            if (gunReload > 0) gunReload--;
            for (int i = 0; i < cd.length; i++) if (cd[i] > 0) cd[i]--;
            if (missileCd > 0) missileCd--;
            if (playerShip()) { gunboatAim(); ShipMissiles.crewTick(this); } else aiTick();
        }
        super.tick();
    }

    private void serverSinkTick() {
        int t = entityData.get(SINK) + 1;
        entityData.set(SINK, t);
        Vec3 f = new Vec3(-Math.sin(getYRot() * Mth.DEG_TO_RAD), 0, Math.cos(getYRot() * Mth.DEG_TO_RAD));
        double slow = Math.max(0, 1 - t / 160.0);
        double dy = -(0.004 + t * 0.00012) * (t > 40 ? 1 : 0.2);
        setPos(getX() + f.x * 0.05 * slow, getY() + dy, getZ() + f.z * 0.05 * slow);
        setDeltaMovement(Vec3.ZERO);
        if (t % 6 == 0 && level() instanceof ServerLevel sl) {
            double sy = sinkStartY + cls().draft;
            NavalWar.fx(sl, ParticleTypes.BUBBLE_POP, getX(), sy + 0.1, getZ(), 6, cls().half, 0.1, cls().len * 0.25, 0.05);
        }
        if (t == 30 || t == 90) playSound(SoundEvents.GENERIC_EXPLODE.value(), 2.0f, 0.5f + random.nextFloat() * 0.3f);
        if (t >= SINK_TICKS) finishSinking();
    }

    int aground(double x, double z, float yaw) {
        ShipGeo g = ShipGeo.war(cls());
        double a = yaw * Mth.DEG_TO_RAD, ca = Math.cos(a), sa = Math.sin(a);
        int n = 0;
        for (float lz = -g.halfLen; ; lz = Math.min(lz + 2, g.halfLen)) {
            float h = g.half.at(lz);
            for (int s = -1; s <= 1; s += 2) if (solidAt(x + s * h * ca - lz * sa, z + s * h * sa + lz * ca)) n++;
            if (lz >= g.halfLen) break;
        }
        float stern = g.half.at(-g.halfLen);
        for (float lx = -stern + 2; lx < stern; lx += 2) if (solidAt(x + lx * ca + g.halfLen * sa, z + lx * sa - g.halfLen * ca)) n++;
        return n;
    }
    protected boolean solidAt(double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        if (level().isClientSide ? !level().hasChunk(bx >> 4, bz >> 4) : ((ServerLevel) level()).getChunkSource().getChunkNow(bx >> 4, bz >> 4) == null) return false;
        net.minecraft.core.BlockPos.MutableBlockPos p = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (int y = Mth.floor(getY() + 1), top = Mth.floor(getY() + cls().deck - 0.2); y <= top; y++) if (level().getBlockState(p.set(bx, y, bz)).blocksMotion()) return true;
        return landAt(x, z);
    }
    protected boolean blocked(double x, double z, float yaw, float yawNow) {
        int n = aground(x, z, yaw);
        if (n == 0 || n <= aground(getX(), getZ(), yawNow)) return false;
        if (level().isClientSide && getControllingPassenger() instanceof Player p && tickCount - landSaid > 40) {
            landSaid = tickCount;
            p.displayClientMessage(Component.translatable("msg.indcomplex.navy.land"), true);
        }
        return true;
    }
    @Override protected void drive(float fwd, float steer) {
        float was = getYRot();
        super.drive(fwd, steer);
        if (bigOwned() && getYRot() != was && blocked(getX(), getZ(), getYRot(), was)) { setYRot(was); turnVis = 0; }
    }
    @Override public void move(net.minecraft.world.entity.MoverType t, Vec3 d) {
        if (bigOwned() && !sinking() && d.horizontalDistanceSqr() > 1e-8 && blocked(getX() + d.x, getZ() + d.z, getYRot(), getYRot())) {
            d = new Vec3(0, d.y, 0);
            setDeltaMovement(0, getDeltaMovement().y, 0);
        }
        super.move(t, d);
    }

    // ---------------------------------------------------------------- gunboat (player)
    protected void gunboatAim() {
        Entity g = getPassengers().size() > 1 ? getPassengers().get(1) : null;
        if (g != null) {
            entityData.set(ENGAGED, true);
            entityData.set(AIM_YAW, g.getYRot());
            entityData.set(AIM_PITCH, Mth.clamp(g.getXRot(), -35f, 12f));
        } else if (engaged()) entityData.set(ENGAGED, false);
    }

    /** The gunner pulled the trigger: one shell along the look direction. */
    public void fireDeckGun(ServerPlayer gunner) {
        if (!playerShip() || !isGunner(gunner) || gunReload > 0 || sinking()) return;
        Item shell = Naval.CANNON_SHELL.get();
        if (!gunner.getAbilities().instabuild) {
            int slot = -1;
            for (int i = 0; i < gunner.getInventory().getContainerSize(); i++) if (gunner.getInventory().getItem(i).is(shell)) { slot = i; break; }
            if (slot < 0) { gunner.displayClientMessage(Component.translatableWithFallback("msg.indcomplex.no_shells", "Out of cannon shells"), true); gunReload = 10; return; }
            gunner.getInventory().getItem(slot).shrink(1);
        }
        gunReload = 28;
        Vec3 dir = gunner.getLookAngle();
        WarClass.Mount m = cls().mounts[0];
        Vec3 base = position().add(new Vec3(m.x(), m.y() + 0.9 * cls().k, m.z()).yRot(-getYRot() * Mth.DEG_TO_RAD));
        Vec3 muzzle = base.add(dir.scale(cls().fleet == null ? 2.2 : cls().fleet.barrel(WarClass.GUN)));
        ShellProjectile sp = spawnShell(muzzle, dir.scale(SHELL_SPEED + 0.4), ShellProjectile.SHELL, gunner.getUUID());
        if (sp != null) sp.gravity = SHELL_G;
        level().broadcastEntityEvent(this, (byte) 100);
        lastAttacker = gunner.getUUID(); lastAttackTick = level().getGameTime();
        level().playSound(null, muzzle.x, muzzle.y, muzzle.z, ModSounds.GUN_RAIL.get(), SoundSource.NEUTRAL, 2.5f, 0.55f);
    }

    ShellProjectile spawnShell(Vec3 pos, Vec3 vel, int kind, UUID shooter) {
        ShellProjectile sp = Naval.SHELL.get().create(level());
        if (sp == null) return null;
        sp.setKind(kind);
        sp.faction = faction(); sp.shooter = shooter; sp.fromShip = getUUID();
        sp.setPos(pos);
        sp.setDeltaMovement(vel);
        level().addFreshEntity(sp);
        return sp;
    }

    // ---------------------------------------------------------------- AI
    private boolean anyPlayerNear(double r) {
        for (Player p : level().players()) if (p.distanceToSqr(this) < r * r) return true;
        return false;
    }

    private static double bearing(double dx, double dz) { return Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG; }

    private void aiTick() {
        WarClass c = cls();
        aiAge++;
        if (aiAge % 20 == 1) nearPlayer = anyPlayerNear(200);
        if (home == Vec3.ZERO) { home = position().add(0, c.draft, 0); laneYaw = getYRot(); }
        long now = level().getGameTime();

        if (--scanCd <= 0) { scanCd = nearPlayer ? 10 : 40; scan(now); }
        Entity tgt = targetId >= 0 ? level().getEntity(targetId) : null;
        if (tgt != null && (!tgt.isAlive() || tgt.distanceToSqr(this) > 240 * 240 || (tgt instanceof WarShip w && w.sinking()))) { tgt = null; targetId = -1; }

        float wantYaw; float thr;
        double hx = -Math.sin(getYRot() * Mth.DEG_TO_RAD), hz = Math.cos(getYRot() * Mth.DEG_TO_RAD);
        if (tgt != null) {
            Vec3 tp = tgt.position().add(0, tgt.getBbHeight() * 0.4, 0);
            double dx = tp.x - getX(), dz = tp.z - getZ(), dist = Math.hypot(dx, dz);
            float brg = (float) bearing(dx, dz);
            float rel = Mth.wrapDegrees(brg - getYRot());
            int pref = c.prefRange;
            float side = rel >= 0 ? 1 : -1;
            if (dist > pref + 8) { wantYaw = brg - side * 40; thr = 1f; }
            else if (dist < pref - 10) { wantYaw = brg - side * 130; thr = 0.7f; }
            else { wantYaw = brg - side * 90; thr = 0.35f; }
            entityData.set(ENGAGED, true);
            fightTick(c, tgt, tp, dist);
            ShipMissiles.npc(this, tgt, dist);
        } else {
            entityData.set(ENGAGED, false);
            double s = laneFwd ? 1 : -1;
            Vec3 wp = home.add(-Math.sin(laneYaw * Mth.DEG_TO_RAD) * 160 * s, 0, Math.cos(laneYaw * Mth.DEG_TO_RAD) * 160 * s);
            if (Math.hypot(wp.x - getX(), wp.z - getZ()) < 14 + c.len * 0.4) laneFwd = !laneFwd;
            wantYaw = (float) bearing(wp.x - getX(), wp.z - getZ());
            thr = 0.45f;
        }
        // keep off the coast: look ahead, bend toward open water
        double look = c.len * 0.6 + 12;
        if (landAt(getX() + hx * look, getZ() + hz * look) || landAt(getX() + hx * look * 0.5, getZ() + hz * look * 0.5)) {
            float best = Float.NaN;
            for (float off : new float[]{45, -45, 90, -90, 135, -135, 180}) {
                double a = (getYRot() + off) * Mth.DEG_TO_RAD;
                if (!landAt(getX() - Math.sin(a) * look, getZ() + Math.cos(a) * look)) { best = getYRot() + off; break; }
            }
            wantYaw = Float.isNaN(best) ? getYRot() + 180 : best;
            thr = Math.min(thr, 0.5f);
        }
        float diff = Mth.wrapDegrees(wantYaw - getYRot());
        aiSteer = -Mth.clamp(diff / 12f, -1f, 1f);
        aiFwd = Math.abs(diff) > 100 ? 0.4f * thr : thr;
        if (thr < 0.5f && getDeltaMovement().horizontalDistance() > maxSpeed() * thr) aiFwd = 0;
    }

    /** 043: a raider's job ship, while somebody of hers is at the stations or on deck. */
    boolean hunted(ShipBase o) {
        if (hunts == null || !hunts.equals(o.getUUID()) || !(o instanceof WarShip w)) return false;
        for (Entity e : o.getPassengers()) if (e instanceof ServerPlayer p && !p.isSpectator() && !net.indcomplex.rules.Rules.isSpared(p)) return true;
        double r = w.cls().len / 2 + 8;
        for (Player p : level().players()) if (p instanceof ServerPlayer sp && !p.isSpectator() && p.distanceToSqr(o) < r * r && !net.indcomplex.rules.Rules.isSpared(sp) && NavyRules.mayUse(o, p)) return true;
        return false;
    }
    private void scan(long now) {
        String f = faction();
        double best = Double.MAX_VALUE; int bid = -1;
        AABB box = getBoundingBox().inflate(200, 40, 200);
        for (ShipBase o : level().getEntitiesOfClass(ShipBase.class, box)) {
            if (o == this || o instanceof NpcShip || o.isRemoved()) continue;
            if (o instanceof WarShip w && w.sinking()) continue;
            String of = NavalWar.factionOf(o);
            boolean legal;
            if ("player".equals(of)) {
                legal = false;
                for (Entity pe : o.getPassengers()) if (pe instanceof ServerPlayer sp && NavalWar.hostileTo(sp, f, now)) legal = true;
                if (!legal) legal = hunted(o);
            } else legal = NavalWar.atWar(f, of);
            if (!legal) continue;
            double d = o.distanceToSqr(this);
            if (d < best && d < 200 * 200) { best = d; bid = o.getId(); }
        }
        for (net.indcomplex.vehicles.VehicleBase v : level().getEntitiesOfClass(net.indcomplex.vehicles.VehicleBase.class, box)) {
            if (!v.isAlive() || v.isRemoved()) continue;
            boolean legal = false;
            String vf = v.faction();
            if (vf != null && !vf.isEmpty()) legal = NavalWar.atWar(f, vf);
            if (!legal) for (Entity pe : v.getIndirectPassengers()) if (pe instanceof ServerPlayer sp && NavalWar.hostileTo(sp, f, now)) { legal = true; break; }
            if (!legal) continue;
            double d = v.distanceToSqr(this);
            if (d < best && d < 200 * 200) { best = d; bid = v.getId(); }
        }
        for (net.indcomplex.factions.Soldier sol : level().getEntitiesOfClass(net.indcomplex.factions.Soldier.class, box)) {
            if (!sol.isAlive() || (!sol.armed() && !sol.raider())) continue;
            if (!NavalWar.atWar(f, sol.nation())) continue;
            double d = sol.distanceToSqr(this);
            if (d < best && d < 180 * 180) { best = d; bid = sol.getId(); }
        }
        for (Player p : level().players()) {
            if (!(p instanceof ServerPlayer sp) || p.getVehicle() instanceof ShipBase || !NavalWar.hostileTo(sp, f, now)) continue;
            double d = p.distanceToSqr(this);
            if (d < best && d < 200 * 200) { best = d; bid = p.getId(); }
        }
        targetId = bid;
    }

    /** Ballistic elevation (radians, + = up) to reach horizontal distance d / height dy with speed v, or NaN. */
    static double solve(double d, double dy, double v, double g) {
        double v2 = v * v, disc = v2 * v2 - g * (g * d * d + 2 * dy * v2);
        if (disc < 0 || d < 1) return Double.NaN;
        return Math.atan((v2 - Math.sqrt(disc)) / (g * d));
    }

    private void fightTick(WarClass c, Entity tgt, Vec3 tp, double dist) {
        Vec3 tv = tgt.getDeltaMovement();
        double flight = dist / (SHELL_SPEED * 0.96);
        Vec3 lead = tp.add(tv.x * flight, 0, tv.z * flight);
        float want = (float) bearing(lead.x - getX(), lead.z - getZ());
        float dd = Mth.wrapDegrees(want - srvAim);
        srvAim += Mth.clamp(dd, -4f, 4f);
        entityData.set(AIM_YAW, srvAim);
        float err = Math.abs(Mth.wrapDegrees(want - srvAim));
        double elev = solve(Math.hypot(lead.x - getX(), lead.z - getZ()), lead.y - (getY() + c.deck), SHELL_SPEED, SHELL_G);
        if (!Double.isNaN(elev)) entityData.set(AIM_PITCH, (float) (-elev * Mth.RAD_TO_DEG));
        boolean far = !nearPlayer;
        for (int i = 0; i < c.mounts.length; i++) {
            WarClass.Mount m = c.mounts[i];
            if (cd[i] > 0) continue;
            if (m.type() == WarClass.MG) {
                if (dist > 60 || (far && random.nextInt(4) != 0)) continue;
                mgShot(c, i, tgt, tp);
                cd[i] = (mgBurst++ % 14 == 13) ? 50 : 3;
            } else if (m.type() == WarClass.GUN) {
                if (err > 5f || dist > 180 || dist < 25 || Double.isNaN(elev)) continue;
                shoot(c, i, lead, SHELL_SPEED, SHELL_G, ShellProjectile.SHELL, dist);
                cd[i] = 62 + random.nextInt(24);
            } else {
                if (err > 7f || dist > 190 || dist < 40) continue;
                double fl = dist / (ROCKET_SPEED * 0.97);
                Vec3 l2 = tp.add(tv.x * fl, 0, tv.z * fl);
                shoot(c, i, l2, ROCKET_SPEED, ROCKET_G, ShellProjectile.ROCKET, dist);
                cd[i] = 130 + random.nextInt(30);
            }
        }
    }

    private Vec3 mountPos(WarClass c, int i, double up) {
        WarClass.Mount m = c.mounts[i];
        return position().add(new Vec3(m.x(), m.y() + up, m.z()).yRot(-getYRot() * Mth.DEG_TO_RAD));
    }

    private void shoot(WarClass c, int i, Vec3 aim, double v, double g, int kind, double dist) {
        // scatter: shells miss often at range (splash columns), hit about half the time up close
        double sl = 4.5 + dist * 0.03, sr = 3.0 + dist * 0.035;
        double dx = aim.x - getX(), dz = aim.z - getZ();
        double len = Math.max(1, Math.hypot(dx, dz));
        double ux = dx / len, uz = dz / len;
        double rn = random.nextGaussian() * sr, ln = random.nextGaussian() * sl;
        Vec3 tgt = new Vec3(aim.x + ux * rn - uz * ln, aim.y, aim.z + uz * rn + ux * ln);
        Vec3 from = mountPos(c, i, 0.9 * c.k);
        double hd = Math.hypot(tgt.x - from.x, tgt.z - from.z);
        double elev = solve(hd, tgt.y - from.y, v, g);
        if (Double.isNaN(elev)) return;
        float yaw = (float) bearing(tgt.x - from.x, tgt.z - from.z);
        double ce = Math.cos(elev);
        Vec3 dir = new Vec3(-Math.sin(yaw * Mth.DEG_TO_RAD) * ce, Math.sin(elev), Math.cos(yaw * Mth.DEG_TO_RAD) * ce);
        Vec3 muzzle = from.add(dir.scale(barrelLen(c, c.mounts[i].type())));
        ShellProjectile sp = spawnShell(muzzle, dir.scale(v), kind, null);
        if (sp != null) sp.gravity = g;
        level().broadcastEntityEvent(this, (byte) (100 + i));
        level().playSound(null, muzzle.x, muzzle.y, muzzle.z, kind == ShellProjectile.ROCKET ? ModSounds.ROCKET_LAUNCH.get() : ModSounds.GUN_RAIL.get(),
                SoundSource.HOSTILE, kind == ShellProjectile.ROCKET ? 2.0f : 3.0f, kind == ShellProjectile.ROCKET ? 1f : 0.55f + random.nextFloat() * 0.1f);
    }

    private void mgShot(WarClass c, int i, Entity tgt, Vec3 tp) {
        Vec3 from = mountPos(c, i, 0.55 * c.k);
        Vec3 to = tp.add((random.nextDouble() - 0.5) * 3, (random.nextDouble() - 0.3) * 1.5, (random.nextDouble() - 0.5) * 3);
        Vec3 d = to.subtract(from);
        double len = d.length();
        if (level() instanceof ServerLevel sl) {
            DustParticleOptions dust = new DustParticleOptions(new Vector3f(1f, 0.85f, 0.25f), 0.8f);
            Vec3 st = d.normalize();
            int n = (int) Math.min(7, len / 4);
            for (int k = 1; k <= n; k++) { Vec3 p = from.add(st.scale(len * k / (n + 1.0))); NavalWar.fx(sl, dust, p.x, p.y, p.z, 1, 0, 0, 0, 0); }
        }
        level().broadcastEntityEvent(this, (byte) (100 + i));
        if (mgBurst % 2 == 0) level().playSound(null, from.x, from.y, from.z, ModSounds.GUN_RIFLE.get(), SoundSource.HOSTILE, 0.8f, 1.25f);
        if (random.nextFloat() < 0.35f) {
            if (tgt instanceof WarShip w) w.takeShellHit(1.6f, faction(), null);
            else if (tgt instanceof ShipBase sb) sb.hurt(level().damageSources().generic(), 1.6f);
            else if (tgt instanceof net.indcomplex.vehicles.VehicleBase vb) vb.hurt(level().damageSources().generic(), 2.4f);
            else if (tgt instanceof LivingEntity le) { le.invulnerableTime = 0; le.hurt(DamageTypes.bullet(level(), null, null), 2.5f); }
        }
    }

    // ---------------------------------------------------------------- client
    @Override public void handleEntityEvent(byte id) {
        if (id >= 100 && id < 108) {
            int i = id - 100;
            WarClass c = cls();
            if (i >= c.mounts.length) return;
            int type = c.mounts[i].type();
            recoil[i] = type == WarClass.MG ? 0.4f : 1f;
            flash[i] = type == WarClass.MG ? 1 : 3;
            Vec3 mp = muzzleWorld(i);
            Vec3 d = muzzleDir(i);
            if (type != WarClass.MG && this instanceof FleetShip && FleetShip.sight) level().addParticle(ParticleTypes.FLAME, mp.x + d.x, mp.y + d.y, mp.z + d.z, d.x * 0.3, d.y * 0.3, d.z * 0.3);   // 043: no smoke before the sight
            else if (type != WarClass.MG) {
                for (int k = 0; k < 8; k++)
                    level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, mp.x + d.x * k * 0.3, mp.y + d.y * k * 0.3, mp.z + d.z * k * 0.3,
                            d.x * 0.06 + (random.nextDouble() - 0.5) * 0.04, 0.02, d.z * 0.06 + (random.nextDouble() - 0.5) * 0.04);
                level().addParticle(ParticleTypes.EXPLOSION, mp.x + d.x, mp.y + d.y, mp.z + d.z, 0, 0, 0);
                for (int k = 0; k < 4; k++)
                    level().addParticle(ParticleTypes.FLAME, mp.x + d.x * 0.5, mp.y + d.y * 0.5, mp.z + d.z * 0.5,
                            d.x * 0.25 + (random.nextDouble() - .5) * .1, d.y * 0.25, d.z * 0.25 + (random.nextDouble() - .5) * .1);
                if (type == WarClass.ROCKET) level().addParticle(ParticleTypes.LARGE_SMOKE, mp.x - d.x, mp.y - d.y, mp.z - d.z, -d.x * 0.1, 0.02, -d.z * 0.1);
            } else {
                level().addParticle(ParticleTypes.FLAME, mp.x, mp.y, mp.z, d.x * 0.1, 0, d.z * 0.1);
            }
        } else super.handleEntityEvent(id);
    }

    public Vec3 muzzleDir(int i) {
        float yaw = getYRot() + mYaw[i], pitch = mPitch[i];
        double cp = Math.cos(pitch * Mth.DEG_TO_RAD);
        return new Vec3(-Math.sin(yaw * Mth.DEG_TO_RAD) * cp, -Math.sin(pitch * Mth.DEG_TO_RAD), Math.cos(yaw * Mth.DEG_TO_RAD) * cp);
    }
    public static float barrelLen(WarClass c, int type) { return c.fleet != null ? c.fleet.barrel(type) : c.k * (type == WarClass.GUN ? 1.8f + c.ordinal() * 0.35f : type == WarClass.ROCKET ? 1.5f : 0.9f); }
    public Vec3 muzzleWorld(int i) {
        WarClass c = cls(); WarClass.Mount m = c.mounts[i];
        Vec3 base = position().add(new Vec3(m.x(), m.y() + c.k * (m.type() == WarClass.GUN ? 0.9 : 0.5), m.z()).yRot(-getYRot() * Mth.DEG_TO_RAD));
        return base.add(muzzleDir(i).scale(barrelLen(c, m.type())));
    }

    @Override public float extraRoll(float pt) {
        float s = Mth.lerp(pt, sinkVisO, sinkVis);
        return ((getUUID().hashCode() & 1) == 0 ? 1f : -1f) * Math.min(38f, s * 0.22f);
    }
    @Override public float extraPitch(float pt) {
        float s = Mth.lerp(pt, sinkVisO, sinkVis);
        return Math.min(12f, s * 0.05f) * (cls().ordinal() % 2 == 0 ? 1 : -1);
    }

    @Override protected void clientTick() {
        super.clientTick();
        WarClass c = cls();
        sinkVisO = sinkVis; sinkVis = sinkTicks();
        boolean eng = engaged();
        float aim = aimYaw(), ap = aimPitch();
        for (int i = 0; i < c.mounts.length; i++) {
            mYawO[i] = mYaw[i]; mPitchO[i] = mPitch[i]; recoilO[i] = recoil[i];
            recoil[i] = Math.max(0, recoil[i] - 0.12f);
            if (flash[i] > 0) flash[i]--;
            WarClass.Mount m = c.mounts[i];
            float wantY = eng ? Mth.wrapDegrees(aim - getYRot()) : m.restYaw();
            float wantP;
            if (m.type() == WarClass.MG) wantP = 0;
            else if (m.type() == WarClass.ROCKET) wantP = eng ? Math.min(ap - 10f, -18f) : -40f;
            else wantP = eng ? ap : 0f;
            float dy = Mth.wrapDegrees(wantY - mYaw[i]);
            mYaw[i] += Mth.clamp(dy, -5f, 5f);
            mPitch[i] += Mth.clamp(wantP - mPitch[i], -3f, 3f);
        }
        var cam = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera();
        if (cam.getPosition().distanceToSqr(position()) < 150 * 150) damageFx(c);
    }

    /** Smoke at 50% hull, fire at 25%, bubbles and debris while sinking. */
    private void damageFx(WarClass c) {
        float hf = healthFrac();
        int t = sinkTicks();
        double yr = -getYRot() * Mth.DEG_TO_RAD;
        if (t > 0) {
            if (tickCount % 2 == 0) {
                level().addParticle(ParticleTypes.BUBBLE_POP, getX() + (random.nextDouble() - .5) * c.half * 2, getY() + c.draft, getZ() + (random.nextDouble() - .5) * c.len * 0.6, 0, 0.1, 0);
                level().addParticle(ParticleTypes.LARGE_SMOKE, getX() + (random.nextDouble() - .5) * c.half, getY() + c.deck + 1.5, getZ() + (random.nextDouble() - .5) * c.len * 0.5, 0, 0.06, 0);
            }
            if (tickCount % 5 == 0) {
                level().addParticle(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.IRON_BLOCK.defaultBlockState()),
                        getX() + (random.nextDouble() - .5) * c.half * 2, getY() + c.deck + 2, getZ() + (random.nextDouble() - .5) * c.len * 0.6, (random.nextDouble() - .5) * 0.3, 0.2, (random.nextDouble() - .5) * 0.3);
                level().addParticle(ParticleTypes.SPLASH, getX() + (random.nextDouble() - .5) * c.half * 3, getY() + c.draft, getZ() + (random.nextDouble() - .5) * c.len * 0.7, 0, 0.1, 0);
            }
            if (tickCount % 3 == 0 && t < 200)
                level().addParticle(ParticleTypes.FLAME, getX() + (random.nextDouble() - .5) * c.half, getY() + c.deck + 1.0, getZ() + (random.nextDouble() - .5) * c.len * 0.4, 0, 0.03, 0);
            return;
        }
        float[] f = WarClass.funnel(c);
        Vec3 fp = position().add(new Vec3(f[0], f[1], f[2]).yRot((float) yr));
        if (hf < 0.5f && tickCount % 3 == 0)
            level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, fp.x, fp.y, fp.z, (random.nextDouble() - .5) * .02, 0.07, (random.nextDouble() - .5) * .02);
        if (hf < 0.25f) {
            for (int k = 0; k < 3; k++) {
                if (tickCount % 2 != k % 2) continue;
                double z = (k - 1) * c.len * 0.2, yy = c.deck + 0.7;
                Vec3 p = position().add(new Vec3((random.nextDouble() - .5) * c.half, yy, z + (random.nextDouble() - .5)).yRot((float) yr));
                level().addParticle(ParticleTypes.FLAME, p.x, p.y, p.z, 0, 0.04, 0);
                level().addParticle(ParticleTypes.LARGE_SMOKE, p.x, p.y + 0.5, p.z, 0, 0.06, 0);
            }
        }
    }
}
