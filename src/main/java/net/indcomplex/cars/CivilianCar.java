/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.cars;

import net.indcomplex.core.Hooks;
import net.indcomplex.factions.Policy;
import net.indcomplex.vehicles.LandVehicle;
import net.indcomplex.vehicles.ParkedCars;
import net.indcomplex.vehicles.VehicleContainer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** A drivable civilian car (sedan, hatchback, pickup, van, box truck, sports car, police car). One entity class, one entity type per kind (real sizes). */
public class CivilianCar extends LandVehicle {
    protected static final EntityDataAccessor<Integer> COLOR = SynchedEntityData.defineId(CivilianCar.class, EntityDataSerializers.INT);
    protected static final EntityDataAccessor<Boolean> LOCKED = SynchedEntityData.defineId(CivilianCar.class, EntityDataSerializers.BOOLEAN);
    protected static final EntityDataAccessor<Boolean> DISPLAY = SynchedEntityData.defineId(CivilianCar.class, EntityDataSerializers.BOOLEAN);
    protected static final EntityDataAccessor<Integer> LOAD = SynchedEntityData.defineId(CivilianCar.class, EntityDataSerializers.INT);
    public static final int BREAKIN_TICKS = 80;
    /** set by the entity factory while the constructor chain runs (partSpec is called from the VehicleBase constructor, before our fields exist) */
    static CarKind building = CarKind.SEDAN;
    public static java.util.function.BiPredicate<UUID, Player> partnerCheck = (owner, p) -> false;

    public final CarKind kind;
    public final VehicleContainer trunk;
    public UUID ownerId;
    public final Set<UUID> trusted = new HashSet<>();
    /** key of the parking spot this car stands in while nobody ever touched it (not saved to disk then); Long.MIN_VALUE = a normal vehicle */
    public long spotKey = Long.MIN_VALUE;
    /** stolen and not sold yet */
    public boolean hot;
    private UUID breaker; private int breakTicks; private Vec3 breakFrom; private float breakHp; private long alarmUntil;
    private int idleTicks;

    public CivilianCar(EntityType<?> type, Level level, CarKind kind) {
        super(type, level);
        this.kind = kind;
        this.trunk = new VehicleContainer(this, kind.slots);
        trunk.addListener(c -> { if (!level().isClientSide) { entityData.set(LOAD, trunk.usedSlots()); if (spotKey != Long.MIN_VALUE) ParkedCars.release(this); } });
    }
    public static CivilianCar create(EntityType<CivilianCar> type, Level level, CarKind kind) { building = kind; return new CivilianCar(type, level, kind); }
    private CarKind k() { return kind != null ? kind : building; }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b); b.define(COLOR, 0); b.define(LOCKED, false); b.define(DISPLAY, false); b.define(LOAD, 0);
    }
    @Override protected double[][] partSpec() {
        CarKind k = building;
        if (k.len <= 4.9f) return null;
        float half = k.len / 2f;
        int m = (int) Math.ceil((half - 1.1f) / 2.2f);
        if (m <= 0) return null;
        double[][] o = new double[m * 2][];
        for (int i = 0; i < m; i++) { o[i * 2] = new double[]{2.2 * (i + 1), k.bbW - 0.1, k.bbH}; o[i * 2 + 1] = new double[]{-2.2 * (i + 1), k.bbW - 0.1, k.bbH}; }
        return o;
    }

    // ------------------------------------------------------------ state
    public int colorIndex() { return entityData.get(COLOR); }
    public void setColorIndex(int c) { entityData.set(COLOR, Math.floorMod(c, CarKind.COLOR.length)); }
    public int paint() { return CarKind.paint(colorIndex()); }
    public boolean locked() { return entityData.get(LOCKED); }
    public void setLocked(boolean b) { entityData.set(LOCKED, b); }
    public boolean display() { return entityData.get(DISPLAY); }
    public void setDisplay(boolean b) { entityData.set(DISPLAY, b); if (b) setInvulnerable(true); }
    public boolean parked() { return spotKey != Long.MIN_VALUE; }
    public boolean headlights() { return flag(F_FIRE); }
    public boolean brakeLights() { return flag(F_GEAR); }

    @Override public float maxHealth() { return k().hp; }
    @Override public double maxSpeed() { return k().speed; }
    @Override public double accel() { return k().accel; }
    @Override public double turnRate() { return k().turn; }
    @Override public int maxSeats() { return k().seats; }
    @Override public float wheelRadiusPx() { return k().wheelPx; }
    @Override public Item vehicleItem() { return Cars.ITEMS.get(k()).get(); }
    @Override protected Vec3 seatOffset(int i) { return k().seat(i); }
    @Override public boolean boardable() { return !display() && super.boardable(); }
    @Override public boolean ownsStorage() { return true; }
    @Override public Container storage() { return trunk; }
    @Override public float engineSoundPitch() { return switch (kind) { case SPORTS -> 1.15f; case BOX -> 0.55f; case VAN -> 0.65f; case PICKUP -> 0.75f; default -> 0.9f; }; }
    @Override public float hornPitch() { return kind == CarKind.BOX ? 0.9f : kind == CarKind.SPORTS ? 2.0f : 1.5f; }
    @Override public double cullRadius() { return kind.len * 0.6 + 1; }
    @Override public float cameraDistance() { return 3.2f + kind.len * 0.75f; }
    @Override public float stepHeight() { return 1.05f; }
    public int load() { return entityData.get(LOAD); }
    @Override public net.minecraft.world.item.ItemStack getPickResult() {
        ItemStack st = new ItemStack(vehicleItem());
        return st;
    }
    @Override public boolean shouldBeSaved() { return !parked() && super.shouldBeSaved(); }

    /** can this player use the car (drive, open the trunk)? */
    public boolean hasKey(Player p) {
        if (display()) return false;
        if (p.getAbilities().instabuild) return true;
        if (ownerId == null) return !locked();
        if (ownerId.equals(p.getUUID()) || trusted.contains(p.getUUID())) return true;
        if (partnerCheck.test(ownerId, p)) return true;
        return !locked();
    }
    public boolean ownedBy(Player p) { return ownerId != null && ownerId.equals(p.getUUID()); }
    public void setOwner(Player p) { ownerId = p.getUUID(); owned = true; setLocked(false); }

    // ------------------------------------------------------------ saving
    @Override protected void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putInt("Color", colorIndex()); t.putBoolean("Locked", locked()); t.putBoolean("Display", display()); t.putBoolean("Hot", hot);
        if (ownerId != null) t.putUUID("OwnerId", ownerId);
        ListTag l = new ListTag(); for (UUID u : trusted) l.add(NbtUtils.createUUID(u)); t.put("Trusted", l);
        t.put("Trunk", trunk.createTag(registryAccess()));
    }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        if (t.contains("Color")) setColorIndex(t.getInt("Color"));
        setLocked(t.getBoolean("Locked")); if (t.getBoolean("Display")) setDisplay(true); hot = t.getBoolean("Hot");
        if (t.hasUUID("OwnerId")) ownerId = t.getUUID("OwnerId");
        trusted.clear(); for (Tag x : t.getList("Trusted", Tag.TAG_INT_ARRAY)) trusted.add(NbtUtils.loadUUID(x));
        if (t.contains("Trunk")) trunk.fromTag(t.getList("Trunk", 10), registryAccess());
    }
    /** the item keeps paint + hull */
    @Override public void stampHealth(ItemStack st, float hp) {
        CompoundTag t = new CompoundTag();
        t.putFloat("Health", hp); t.putInt("Color", colorIndex());
        st.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
    }
    @Override protected boolean packUp(Player player) { return false; }

    // ------------------------------------------------------------ interaction
    @Override protected InteractionResult useVehicle(Player player, InteractionHand hand, Vec3 local) {
        if (display()) return CarDealer.clickDisplay(this, player);
        if (player.isSecondaryUseActive()) {
            if (!level().isClientSide && hasKey(player) && ownerId != null) {
                setLocked(!locked());
                level().playSound(null, getX(), getY(), getZ(), SoundEvents.CHAIN_PLACE, SoundSource.NEUTRAL, 1f, locked() ? 1.4f : 1.8f);
                player.displayClientMessage(Component.literal(locked() ? "Locked" : "Unlocked"), true);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (inTrunkZone(player)) {
            if (locked() && !hasKey(player)) return board(player);
            if (!level().isClientSide) {
                ParkedCars.release(this);
                int rows = Math.max(1, kind.slots / 9);
                MenuType<ChestMenu> mt = switch (rows) { case 1 -> MenuType.GENERIC_9x1; case 2 -> MenuType.GENERIC_9x2; case 3 -> MenuType.GENERIC_9x3; case 4 -> MenuType.GENERIC_9x4; case 5 -> MenuType.GENERIC_9x5; default -> MenuType.GENERIC_9x6; };
                player.openMenu(new SimpleMenuProvider((id, inv, p) -> new ChestMenu(mt, id, inv, trunk, rows), Component.literal(kind.label + " trunk")));
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        return board(player);
    }
    /** standing behind the car (rear 1.6 m, in the car's own frame) */
    private boolean inTrunkZone(Player p) {
        double yr = getYRot() * Mth.DEG_TO_RAD;
        double dx = p.getX() - getX(), dz = p.getZ() - getZ();
        double lz = -dx * Math.sin(yr) + dz * Math.cos(yr), lx = dx * Math.cos(yr) + dz * Math.sin(yr);
        return lz < -(kind.len / 2 - 0.2) && Math.abs(lx) < kind.wid * 0.7;
    }

    @Override protected InteractionResult board(Player player) {
        if (!boardable() || burning()) return InteractionResult.PASS;
        if (locked() && !hasKey(player)) {
            if (!level().isClientSide && player instanceof ServerPlayer sp) startBreakIn(sp);
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (!level().isClientSide) {
            if (getPassengers().isEmpty() && ownerId == null && !hasKey(player)) return InteractionResult.PASS;
            ParkedCars.release(this);
            return player.startRiding(this) ? InteractionResult.CONSUME : InteractionResult.PASS;
        }
        return InteractionResult.SUCCESS;
    }

    // ------------------------------------------------------------ break-in
    /** chance 0..1 that the lock gives way, from the local police level (Policy.police) */
    public double breakInChance() {
        String nation = level() instanceof ServerLevel sl ? Hooks.nationAt.at(sl, blockPosition()) : null;
        int police = nation == null ? 50 : Policy.of(nation).police();
        return Mth.clamp(0.95 - police / 120.0, 0.12, 0.9);
    }
    private void startBreakIn(ServerPlayer p) {
        if (breaker != null) return;
        if (level().getGameTime() < alarmUntil) { p.displayClientMessage(Component.literal("The alarm is blaring. Wait for it to stop."), true); return; }
        breaker = p.getUUID(); breakTicks = 0; breakFrom = p.position(); breakHp = p.getHealth();
        p.displayClientMessage(Component.literal("Breaking into the " + kind.label + "... stay next to it (4 s)"), true);
    }
    private void cancelBreakIn(String why) {
        if (breaker == null) return;
        if (level() instanceof ServerLevel sl && sl.getServer().getPlayerList().getPlayer(breaker) instanceof ServerPlayer p) p.displayClientMessage(Component.literal("Break-in stopped (" + why + ")"), true);
        breaker = null; breakTicks = 0;
    }
    private void breakTick() {
        if (!(level() instanceof ServerLevel sl)) return;
        ServerPlayer p = sl.getServer().getPlayerList().getPlayer(breaker);
        if (p == null || !p.isAlive() || !locked()) { breaker = null; return; }
        if (p.position().distanceToSqr(breakFrom) > 4) { cancelBreakIn("moved away"); return; }
        if (p.getHealth() < breakHp - 0.01f) { cancelBreakIn("you were hit"); return; }
        breakTicks++;
        if (breakTicks == 1 || breakTicks % 10 == 0) {   // the car alarm
            float pitch = (breakTicks / 10) % 2 == 0 ? 1.6f : 2.0f;
            sl.playSound(null, getX(), getY(), getZ(), SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.NEUTRAL, 2.5f, pitch);
            sl.playSound(null, getX(), getY(), getZ(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.NEUTRAL, 2.0f, pitch * 0.9f);
        }
        if (breakTicks % 4 == 0) {
            int n = breakTicks * 12 / BREAKIN_TICKS;
            p.displayClientMessage(Component.literal("Breaking in  [" + "|".repeat(n) + "-".repeat(12 - n) + "]  " + breakTicks * 100 / BREAKIN_TICKS + "%"), true);
        }
        if (breakTicks < BREAKIN_TICKS) return;
        breaker = null;
        net.indcomplex.IndComplex.LOG.info("cars: break-in done for {} wanted before={}", kind.id, net.indcomplex.security.Wanted.level(p));
        boolean ok = random.nextDouble() < breakInChance() || p.getAbilities().instabuild;
        if (ok) {
            setLocked(false); hot = true; addTag(STOLEN_TAG);
            net.indcomplex.security.Wanted.raise(p, 1, 0, "you stole a car");
            String nation = Hooks.nationAt.at(sl, blockPosition());
            if (nation != null) Hooks.addStanding.add(p, nation, -4, "stole a car");
            ParkedCars.release(this);
            net.indcomplex.IndComplex.LOG.info("cars: break-in OK {} wanted={}", kind.id, net.indcomplex.security.Wanted.level(p));
            p.displayClientMessage(Component.literal("You're in. The car is stolen: police will notice it, a fence or chop shop will pay for it."), false);
            p.startRiding(this);
        } else {
            alarmUntil = sl.getGameTime() + 160;
            net.indcomplex.security.Wanted.raise(p, 2, 0, "you tried to steal a car");
            Hooks.alarm.raise(sl, blockPosition(), p, 48);
            for (int i = 0; i < 8; i++) sl.playSound(null, getX(), getY(), getZ(), SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.NEUTRAL, 2.5f, i % 2 == 0 ? 1.6f : 2.0f);
            net.indcomplex.IndComplex.LOG.info("cars: break-in FAILED {} wanted={}", kind.id, net.indcomplex.security.Wanted.level(p));
            p.displayClientMessage(Component.literal("The lock held and the alarm went off! The police are coming."), false);
        }
    }

    // ------------------------------------------------------------ ticking
    @Override public void tick() {
        if (!level().isClientSide) {
            boolean calm = getPassengers().isEmpty() && breaker == null && hurtFlash == 0 && !burning() && onGround()
                    && getDeltaMovement().lengthSqr() < 1.0E-6 && health() > 0 && !display();
            if (display()) { if (tickCount % 40 != 0) return; }
            else if (calm) { if (++idleTicks % 10 != 0) return; }
            else idleTicks = 0;
        }
        super.tick();
    }
    @Override protected void serverTick() {
        super.serverTick();
        if (breaker != null) breakTick();
        boolean driver = getControllingPassenger() instanceof Player;
        // lights: brake lights while braking or reversing, headlights at night or in the dark while someone drives
        if (tickCount % 4 == 0) {
            boolean brake = driver && ((inFlags & IN_BRAKE) != 0 || curFwd < 0 || (curFwd == 0 && getDeltaMovement().horizontalDistanceSqr() > 0.0004 && false));
            setFlag(F_GEAR, brake);
            long dt = level().getDayTime() % 24000;
            boolean dark = dt > 12600 && dt < 23400 || level().getMaxLocalRawBrightness(blockPosition()) < 7;
            setFlag(F_FIRE, driver && dark);
        }
        if (hot && driver && tickCount % 20 == 0 && getControllingPassenger() instanceof ServerPlayer sp) {
            boolean seen = !level().getEntitiesOfClass(net.indcomplex.law.PoliceOfficer.class, getBoundingBox().inflate(40), o -> o.hasLineOfSight(this)).isEmpty()
                    || !level().getEntitiesOfClass(net.indcomplex.law.PoliceCar.class, getBoundingBox().inflate(40)).isEmpty();
            if (seen) { if (net.indcomplex.security.Wanted.level(sp) < 3) sp.displayClientMessage(Component.literal("Police: that car was reported stolen!"), true); net.indcomplex.security.Wanted.raise(sp, 3, 0, "police saw you in a stolen car"); }
        }
        if (parked() && !getPassengers().isEmpty()) ParkedCars.release(this);
    }

    @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource s, float amount) {
        if (display()) return false;
        if (!level().isClientSide && parked()) ParkedCars.release(this);
        return super.hurt(s, amount);
    }
}
