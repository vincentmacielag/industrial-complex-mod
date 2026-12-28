/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.automation;

import net.indcomplex.machine.Job;
import net.indcomplex.machine.MachineItems;
import net.indcomplex.machine.MachinePartBlockEntity;
import net.indcomplex.machine.ProductionMachineBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Shared brain of the AGV and the shop robot: task modes, steps between containers/machines, battery and dock. */
public abstract class AutomatonEntity extends PathfinderMob {
    public enum Mode { IDLE, HAUL, TEND, FOLLOW, DOCK }
    /** 0 idle, 1 driving, 2 working, 3 charging, 4 stuck / no power */
    public static final int S_IDLE = 0, S_MOVE = 1, S_WORK = 2, S_CHARGE = 3, S_STUCK = 4;
    static final int TAKE_ANY = 0, PUT_ALL = 1, TAKE_OUT = 2, PUT_OUT = 3, TAKE_FOR = 4, PUT_MACH = 5, TAKE_WRONG = 6, PUT_BACK = 7, ORDER = 8;
    record Step(int kind, BlockPos pos, int mi) {}

    static final EntityDataAccessor<Integer> D_BAT = SynchedEntityData.defineId(AutomatonEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Integer> D_STATE = SynchedEntityData.defineId(AutomatonEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Integer> D_MODE = SynchedEntityData.defineId(AutomatonEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<ItemStack> D_CARRY = SynchedEntityData.defineId(AutomatonEntity.class, EntityDataSerializers.ITEM_STACK);

    public UUID owner;
    static final EntityDataAccessor<Integer> D_NUM = SynchedEntityData.defineId(AutomatonEntity.class, EntityDataSerializers.INT);
    private boolean numberChecked;
    public int number() {
        if (!numberChecked && !level().isClientSide() && getServer() != null && isAddedToLevel()) {
            numberChecked = true;
            entityData.set(D_NUM, net.indcomplex.orders.RobotList.get(getServer()).number(getServer(), getUUID(), entityData.get(D_NUM)));
        }
        return entityData.get(D_NUM);
    }
    private final RobotPathing pathing = new RobotPathing(this, () -> owner);   // the owner's wooden doors, gates and garage doors

    @Override protected net.minecraft.world.entity.ai.navigation.PathNavigation createNavigation(Level level) {
        return RobotPathing.navigation(this, level, () -> owner);
    }
    @Override public void tick() { super.tick(); number(); pathing.tick(); }
    public String ownerName = "";
    public BlockPos posA, posB, dock;
    public final List<BlockPos> machines = new ArrayList<>();
    /** Where it was switched to Auto (its reach is measured from here); null = Manual. Saved. */
    public BlockPos autoAt;
    private int chargeSince;

    public boolean isAuto() { return autoAt != null && maxMachines() > 0 && net.indcomplex.shop.Crew.on(); }
    /** A machine a robot on Auto can work. */
    public boolean covers(BlockPos m) { return isAuto() && m.closerThan(autoAt, net.indcomplex.orders.OrderManager.RANGE); }
    public boolean charging() { return charging; }
    public boolean longCharging() { return charging && chargeSince > 0 && tickCount - chargeSince > 2400; }
    public void dropOrder(int order) { job.dropOrder(order); }
    public boolean holdsAside(UUID key) { return job.holdsAside(key); }
    /** It found no way to this machine a short while ago. */
    public boolean skips(BlockPos m) { return job.skipped(m); }

    public void startAuto() {
        if (level().isClientSide) return;
        job.drop();
        machines.clear();
        autoAt = blockPosition().immutable();
        net.indcomplex.orders.OrderManager.get(getServer()).setWorksOnOrders(getUUID(), true);
        setMode(Mode.TEND);
    }

    /** Back to Manual and stopped: its order goes back to the queue. */
    public void stopAuto() {
        if (autoAt == null || level().isClientSide) return;
        autoAt = null;
        job.drop();
        net.indcomplex.orders.OrderManager.get(getServer()).unassign(getUUID());
        setMode(Mode.IDLE);
    }

    /** Machines, chests and order let go; what it carries goes to the crate or a chest, else on the floor. */
    public void clear() {
        if (level().isClientSide) return;
        job.drop();
        var om = net.indcomplex.orders.OrderManager.get(getServer());
        om.unassign(getUUID());
        BlockPos crate = owner == null ? null : om.crateOf(owner);
        BlockPos[] to = carryStock ? new BlockPos[]{posA, posB, crate} : new BlockPos[]{crate, posB, posA};
        for (int i = 0; i < carry.size(); i++) {
            ItemStack s = carry.get(i);
            for (BlockPos p : to) {
                if (s.isEmpty() || p == null || !net.indcomplex.core.ChunkGate.has(level(), p)) continue;
                IItemHandler h = Links.handler(level(), p);
                if (h != null) s = ItemHandlerHelper.insertItemStacked(h, s, false);
            }
            if (!s.isEmpty()) dropKept(s);
            carry.set(i, ItemStack.EMPTY);
        }
        clearLinks();
        setMode(Mode.IDLE);
    }

    protected final NonNullList<ItemStack> carry;
    protected int battery;
    protected boolean charging;
    private List<Step> steps;
    private int stepIdx, workCd, repathCd, msgCd;
    private final Walker walker = new Walker();
    private int stuckSince;
    public BlockPos home;   // where it was placed: it goes back there when it cannot get to anything
    // tending: what is carried came from a chest or a machine's stock (saved), and the rest at the dock
    boolean carryStock;
    private boolean resting, dockLooked;
    private int restCd, nextMachine, dockTries;

    protected AutomatonEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        carry = NonNullList.withSize(carrySlots(), ItemStack.EMPTY);
        battery = batteryMax();
        setPersistenceRequired();
    }

    public abstract int carrySlots();
    public abstract int maxMachines();
    public abstract int batteryMax();
    public abstract Item dropItem();
    protected int workDelay() { return 20; }

    public static AttributeSupplier.Builder attrs(double speed, double health) {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, health).add(Attributes.MOVEMENT_SPEED, speed)
                .add(Attributes.STEP_HEIGHT, 1.0).add(Attributes.KNOCKBACK_RESISTANCE, 0.6).add(Attributes.FOLLOW_RANGE, 64.0);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(D_BAT, 1000).define(D_STATE, 0).define(D_MODE, 0).define(D_CARRY, ItemStack.EMPTY).define(D_NUM, 0);
    }

    String waitReason = "";
    private final RobotJob job = new RobotJob(this);
    static { net.indcomplex.orders.OrderManager.carried = r -> r.carry; }   // what is in the grippers counts as stock for the planner

    /** Works on the owner's orders (the default), else keeps the chosen parts running. */
    boolean onOrders() { return getServer() != null && net.indcomplex.orders.OrderManager.get(getServer()).worksOnOrders(getUUID()); }
    private String shownStatus = "";
    public String label() { int n = number(); return getType().getDescription().getString() + (n > 0 ? " #" + n : ""); }
    private String describe(BlockPos p) {
        if (p == null) return "?";
        if (Links.isMachine(level(), p)) return "the machine";
        return level().getBlockState(p).getBlock().getName().getString();
    }
    /** robotsany: the status for the saved list; null = not worked out yet. statusText() may plan steps, this never does. */
    public String savedStatus() { return steps == null && (mode() == Mode.TEND || mode() == Mode.HAUL) && !charging ? null : statusText(); }

    /** What the robot is doing or waiting for, in plain words. */
    public String statusText() {
        int pct = Math.round(batteryFrac() * 100);
        Mode m = mode();
        if (charging) return state() == S_STUCK ? "Needs a Charging Dock (battery " + pct + "%)" : state() == S_CHARGE ? "Charging " + pct + "%"
                : (dockSince > 0 && tickCount - dockSince > 400 ? "Can't reach its dock (" : "Going to its dock (") + pct + "%)";
        if (m == Mode.IDLE) return net.indcomplex.shop.Crew.on() && maxMachines() > 0 ? "Idle, stopped: press Auto (Shop floor > Crew)" : "Idle: open the Tablet > Shop floor > Auto-assign";
        if (m == Mode.FOLLOW) return "Following " + ownerName;
        if (m == Mode.DOCK) return "Docked";
        if (steps == null) buildSteps();
        boolean orders = m == Mode.TEND && onOrders();
        if (m == Mode.TEND ? !orders && noTask() : steps.isEmpty()) return m == Mode.TEND ? (net.indcomplex.shop.Crew.on() ? "No task: give it a machine and a chest, or switch Auto on" : "No task: Auto-assign (needs a machine and a chest)") : "No task: set a pickup and a drop-off chest";
        if (!waitReason.isEmpty()) return waitReason;
        if (m == Mode.TEND && resting) {
            if (orders) {
                for (BlockPos mp : machines) {
                    ProductionMachineBlockEntity pm = machine(mp);
                    if (pm != null && pm.offForOrders()) return ProductionMachineBlockEntity.STOPPED_TEXT;
                }
                if (owner != null) {
                    var om = net.indcomplex.orders.OrderManager.get(getServer());
                    String old = om.oldText(owner);
                    if (!old.isEmpty() && om.orders(owner).stream().anyMatch(o -> o.state == net.indcomplex.orders.Order.State.BLOCKED)) return old;
                }
                if (owner != null && !net.indcomplex.shop.Crew.on()) for (var o : net.indcomplex.orders.OrderManager.get(getServer()).orders(owner))
                    if (o.state == net.indcomplex.orders.Order.State.BLOCKED && !o.paused && !o.note.isEmpty()) return "Order #" + o.id + ": " + o.note;
                if (owner != null && net.indcomplex.shop.Crew.on()) return isAuto() ? net.indcomplex.orders.OrderManager.get(getServer()).restingText(this)
                        : "Idle, nothing to do: " + net.indcomplex.orders.OrderManager.get(getServer()).idleWhy(owner);
                return "Waiting for an order";
            }
            for (BlockPos mp : machines) {
                ProductionMachineBlockEntity pm = machine(mp);
                if (pm == null || !pm.running()) continue;
                String pr = net.indcomplex.shop.ShopRegistry.problem(pm);
                if (!pr.isEmpty()) return "Waiting for an order (" + pr + ")";
            }
            return "Waiting for an order";
        }
        if (orders && !job.status.isEmpty()) return job.status;
        if (steps.isEmpty()) return "Working";
        Step s = steps.get(Math.min(stepIdx, steps.size() - 1));
        return state() == S_MOVE ? "Going to " + describe(s.pos) : "Working";
    }
    private void refreshName() {
        String st = statusText();
        if (st.equals(shownStatus)) return;
        shownStatus = st;
        setCustomName(Component.literal(label() + ": " + st));
        setCustomNameVisible(true);
    }

    public Mode mode() { return Mode.values()[Math.min(entityData.get(D_MODE), Mode.values().length - 1)]; }
    public int state() { return entityData.get(D_STATE); }
    public float batteryFrac() { return Math.max(0f, Math.min(1f, entityData.get(D_BAT) / (float) batteryMax())); }
    public ItemStack carried() { return entityData.get(D_CARRY); }
    public java.util.List<ItemStack> carriedAll() { return carry; }
    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override public boolean canBeLeashed() { return false; }
    @Override protected boolean shouldDespawnInPeaceful() { return false; }

    public void setMode(Mode m) {
        entityData.set(D_MODE, m.ordinal());
        steps = null; stepIdx = 0; walker.reset(); workCd = 0; restCd = 0; resting = false; waitReason = "";
        if (m != Mode.TEND && !level().isClientSide) job.drop();
        if (m == Mode.IDLE || m == Mode.FOLLOW) getNavigation().stop();
        if (m != Mode.DOCK && battery > batteryMax() * 0.15) charging = false;
    }

    public void clearLinks() { if (!level().isClientSide) job.drop(); posA = posB = null; machines.clear(); autoAt = null; steps = null; stepIdx = 0; }

    private static boolean holds(IItemHandler h, net.minecraft.world.item.Item item) {
        for (int i = 0; i < h.getSlots(); i++) if (h.getStackInSlot(i).is(item)) return true;
        return false;
    }
    public void moveRelease() { job.drop(); steps = null; stepIdx = 0; }

    // ------------------------------------------------------------------ config from tablet
    public Component configure(Player p, BlockPos pos, boolean sneak) {
        pos = net.indcomplex.storage.StorageBlock.floorCell(level(), pos);
        BlockState bs = level().getBlockState(pos);
        steps = null; stepIdx = 0; walker.reset();
        if (bs.is(Automation.CHARGING_DOCK.get())) { dock = pos; berth = null; return Component.translatable("message.indcomplex.robot_dock_set", Links.fmt(pos)); }
        if (Links.isMachine(level(), pos)) {
            if (machines.contains(pos)) return Component.translatable("message.indcomplex.robot_machine_dup");
            if (machines.size() >= maxMachines()) {
                if (maxMachines() == 1) machines.clear();
                else return Component.translatable("message.indcomplex.robot_machine_full", maxMachines());
            }
            if (!level().isClientSide) job.drop();   // the task goes back: the robot's machines changed
            machines.add(pos.immutable());
            autoAt = null;
            return Component.translatable("message.indcomplex.robot_machine_set", Links.fmt(pos), machines.size(), maxMachines());
        }
        if (Links.handler(level(), pos) != null) {
            if (sneak) { posA = pos.immutable(); return Component.translatable("message.indcomplex.robot_a_set", Links.fmt(pos)); }
            posB = pos.immutable();
            return Component.translatable("message.indcomplex.robot_b_set", Links.fmt(pos));
        }
        return Component.translatable("message.indcomplex.robot_not_container");
    }

    public boolean mayControl(Player p) { return owner == null || owner.equals(p.getUUID()) || p.hasPermissions(2) || net.indcomplex.business.Business.sameBiz(owner, p.getUUID()); }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack st = player.getItemInHand(hand);
        if (level().isClientSide) return InteractionResult.sidedSuccess(true);
        if (!mayControl(player)) {
            player.displayClientMessage(Component.translatable("message.indcomplex.robot_not_yours", ownerName), true);
            return InteractionResult.CONSUME;
        }
        if (st.getItem() instanceof TaskTabletItem) {
            TaskTabletItem.selectEntity(st, this);
            if (player instanceof ServerPlayer sp) AutomationNet.openScreen(sp, this);
            return InteractionResult.CONSUME;
        }
        if (st.isEmpty() && player.isShiftKeyDown() && !ownsIt(player)) {
            player.displayClientMessage(Component.literal("Only " + ownerName + " can pick this robot up."), true);
            return InteractionResult.CONSUME;
        }
        if (st.isEmpty() && player.isShiftKeyDown()) {
            ItemStack packed = asItem();
            var inv = new net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper(player.getInventory());
            boolean carried = false, floor = false;
            for (int i = 0; i < carry.size(); i++) {
                if (carry.get(i).isEmpty()) continue;
                carried = true;
                ItemStack rest = net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(inv, carry.get(i), false);
                carry.set(i, ItemStack.EMPTY);
                if (!rest.isEmpty()) { dropKept(rest); floor = true; }
            }
            ItemStack bot = net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(inv, packed, false);
            if (!bot.isEmpty()) { dropKept(bot); floor = true; }
            player.displayClientMessage(Component.literal(label() + " picked up."
                    + (floor ? " Your inventory is full: the rest is on the floor." : carried ? " What it carried is in your inventory." : "")
                    + " Its settings and battery stay on the item."), false);
            job.drop();
            if (getServer() != null) net.indcomplex.orders.OrderManager.get(getServer()).unassign(getUUID());
            discard();
            return InteractionResult.CONSUME;
        }
        player.displayClientMessage(Component.translatable("message.indcomplex.robot_status", label(), mode().name().toLowerCase(),
                (int) (batteryFrac() * 100)), true);
        return InteractionResult.CONSUME;
    }

    protected void dumpCarry() {
        for (int i = 0; i < carry.size(); i++) if (!carry.get(i).isEmpty()) { dropKept(carry.get(i)); carry.set(i, ItemStack.EMPTY); }
    }

    /** On the floor, never timing out and not burnable: no item is ever lost. */
    private void dropKept(ItemStack s) {
        net.minecraft.world.entity.item.ItemEntity e = spawnAtLocation(s);
        if (e != null) { e.setUnlimitedLifetime(); e.setInvulnerable(true); }
    }

    @Override public void die(DamageSource src) {
        if (!level().isClientSide) { dropKept(asItem()); job.drop(); dumpCarry(); if (getServer() != null) net.indcomplex.orders.OrderManager.get(getServer()).unassign(getUUID()); }
        super.die(src);
    }

    public boolean ownsIt(Player p) { return owner == null || owner.equals(p.getUUID()) || p.hasPermissions(2); }

    /** Only the owner (or an op) can damage it. Nothing drowns, burns or blows it up either; /kill still works. */
    @Override public boolean hurt(DamageSource src, float amount) {
        if (!src.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY) && !(src.getEntity() instanceof Player p && ownsIt(p))) return false;
        return super.hurt(src, amount);
    }

    private static final String[] KEPT = {"mode", "battery", "owner", "a", "b", "dock", "machines", "autoAt"};

    ItemStack asItem() {
        ItemStack it = new ItemStack(dropItem());
        CompoundTag full = new CompoundTag(), keep = new CompoundTag(), root = new CompoundTag();
        addAdditionalSaveData(full);
        for (String k : KEPT) if (full.contains(k)) keep.put(k, full.get(k).copy());
        keep.putString("dim", level().dimension().location().toString());
        keep.putInt("number", number());
        if (getServer() != null) keep.putBoolean("orders", onOrders());
        root.put("indc_robot", keep);
        net.minecraft.world.item.component.CustomData.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, it, root);
        return it;
    }

    /** Battery always comes back; the settings only for the same owner, in the same dimension, and only places within 64 blocks. */
    void restoreFrom(ItemStack it, Player p) {
        var data = it.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        if (data == null) return;
        CompoundTag k = data.copyTag().getCompound("indc_robot");
        if (k.getInt("number") > 0) { entityData.set(D_NUM, k.getInt("number")); numberChecked = false; number(); }
        if (k.contains("battery")) { battery = Math.max(0, Math.min(batteryMax(), k.getInt("battery"))); entityData.set(D_BAT, battery); }
        if (!k.hasUUID("owner") || !k.getUUID("owner").equals(p.getUUID()) || !k.getString("dim").equals(level().dimension().location().toString())) return;
        posA = near(k, "a"); posB = near(k, "b"); dock = near(k, "dock");
        machines.clear();
        for (var t : k.getList("machines", 4)) {
            BlockPos m = BlockPos.of(((LongTag) t).getAsLong());
            if (m.distSqr(blockPosition()) <= 64 * 64 && machines.size() < maxMachines()) machines.add(m);
        }
        setMode(Mode.values()[Math.max(0, Math.min(k.getInt("mode"), Mode.values().length - 1))]);
        if (k.contains("orders") && !k.getBoolean("orders") && getServer() != null) net.indcomplex.orders.OrderManager.get(getServer()).setWorksOnOrders(getUUID(), false);
    }

    private BlockPos near(CompoundTag k, String key) {
        if (!k.contains(key)) return null;
        BlockPos p = BlockPos.of(k.getLong(key));
        return p.distSqr(blockPosition()) <= 64 * 64 ? p : null;
    }

    // ------------------------------------------------------------------ passing each other
    /** Vanilla mob pushing cancels two walks: head-on, both would stand for good. Robots and hired workers pass through each other. */
    @Override public void push(net.minecraft.world.entity.Entity other) {
        if (other instanceof AutomatonEntity || other instanceof net.indcomplex.world.IndustrialNpc n && n.isHired()) return;
        super.push(other);
    }

    // ------------------------------------------------------------------ one robot per dock while there are enough
    private int dockSince;   // tick the current drive to the dock began, for the status line
    private BlockPos berth;   // the dock in use while charging or resting (not saved; the robot's own dock setting never changes)

    private static boolean isDock(ServerLevel sl, BlockPos p) { return net.indcomplex.core.ChunkGate.has(sl, p) && sl.getBlockState(p).is(Automation.CHARGING_DOCK.get()); }

    private boolean taken(ServerLevel sl, BlockPos p) {
        return !sl.getEntitiesOfClass(AutomatonEntity.class, new net.minecraft.world.phys.AABB(p).inflate(32),
                r -> r != this && r.isAlive() && p.equals(r.berth) && (r.charging || r.resting)).isEmpty();
    }

    /** Never to another property: the same claim, or on unclaimed ground within 8 blocks of the robot's own dock. */
    private static boolean sameLot(ServerLevel sl, BlockPos a, BlockPos b) {
        if (sl == sl.getServer().overworld()) {
            var data = net.indcomplex.property.PropertyData.get(sl);
            var x = data.claimAt(a.getX(), a.getZ());
            var y = data.claimAt(b.getX(), b.getZ());
            if (x != null || y != null) return x == y;
        }
        return Math.abs(a.getX() - b.getX()) <= 8 && Math.abs(a.getZ() - b.getZ()) <= 8;
    }

    /** The robot's own dock, or the nearest free one of the same property when another robot is on it. Kept until it leaves. */
    private BlockPos berth(ServerLevel sl, BlockPos home) {
        if (berth != null && isDock(sl, berth) && (berth.equals(home) || sameLot(sl, home, berth))) return berth;
        BlockPos best = home;
        if (taken(sl, home)) {
            double bd = 1e9;
            for (BlockPos p : BlockPos.betweenClosed(home.offset(-20, -3, -20), home.offset(20, 3, 20))) {
                double d = p.distSqr(home);
                if (d > 0 && d < bd && isDock(sl, p) && sameLot(sl, home, p) && !taken(sl, p)) { bd = d; best = p.immutable(); }
            }
        }
        return berth = best;
    }

    // ------------------------------------------------------------------ brain
    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel sl)) return;
        if (workCd > 0) workCd--;
        if (restCd > 0) restCd--;
        if (msgCd > 0) msgCd--;
        int newState = S_IDLE;
        if (getNavigation().isInProgress() && tickCount % 20 == 0 && battery > 0) battery--;
        Mode m = mode();
        if (battery <= 0 || (m != Mode.IDLE && !charging && battery < batteryMax() * 0.15)) {
            if (!charging) tell("message.indcomplex.robot_low_battery");
            charging = true;
        }
        if (m == Mode.DOCK) charging = true;
        if (!charging) chargeSince = 0; else if (chargeSince == 0) chargeSince = tickCount;
        if (m == Mode.TEND) job.keep();
        if (charging) newState = doCharge(sl, m);
        else switch (m) {
            case HAUL, TEND -> newState = runSteps(sl);
            case FOLLOW -> newState = follow(sl);
            default -> { }
        }
        if (!charging) dockSince = 0;
        if (!charging && !resting) berth = null;
        if (entityData.get(D_STATE) != newState) entityData.set(D_STATE, newState);
        if (entityData.get(D_BAT) != battery) entityData.set(D_BAT, battery);
        ItemStack show = ItemStack.EMPTY;
        for (ItemStack s : carry) if (!s.isEmpty()) { show = s.copyWithCount(1); break; }
        if (!ItemStack.matches(show, entityData.get(D_CARRY))) entityData.set(D_CARRY, show);
        if (tickCount % 20 == 7) refreshName();
    }

    protected void tell(String key) {
        if (msgCd > 0 || owner == null || !(level() instanceof ServerLevel sl)) return;
        msgCd = 400;
        Player o = sl.getPlayerByUUID(owner);
        if (o != null) o.displayClientMessage(Component.translatable(key, label()), true);
    }

    private double speedMod() { return battery <= 0 ? 0.4 : 1.0; }

    private BlockPos findDock(ServerLevel sl) {
        if (dock != null && net.indcomplex.core.ChunkGate.has(sl, dock) && sl.getBlockState(dock).is(Automation.CHARGING_DOCK.get())) return dock;
        BlockPos best = null; double bd = 1e9;
        BlockPos o = blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(o.offset(-20, -5, -20), o.offset(20, 5, 20))) {
            if (!sl.getBlockState(p).is(Automation.CHARGING_DOCK.get())) continue;
            double d = p.distSqr(o);
            if (d < bd) { bd = d; best = p.immutable(); }
        }
        if (best != null) dock = best;
        return best;
    }

    /** The one way onto a dock, for charging and resting: true when the robot is on it. The path asks for the dock's own block
     *  (accuracy 0; 1 stops a block short), and close by with the path used up it drives straight onto the middle. The dock
     *  collides only as its 2 px plate. */
    private boolean toDock(BlockPos d, boolean repath) {
        double x = d.getX() + .5, z = d.getZ() + .5;
        if (Math.hypot(getX() - x, getZ() - z) < 0.75 && Math.abs(getY() - d.getY()) < 1.5) { getNavigation().stop(); return true; }
        if (getNavigation().isDone() && nearDock(d)) getMoveControl().setWantedPosition(x, d.getY(), z, speedMod());
        else if (repath) getNavigation().moveTo(x, d.getY(), z, 0, speedMod());
        return false;
    }

    private boolean nearDock(BlockPos d) { return Math.hypot(getX() - (d.getX() + .5), getZ() - (d.getZ() + .5)) < 2.2 && Math.abs(getY() - d.getY()) < 1.5; }

    private int doCharge(ServerLevel sl, Mode m) {
        BlockPos d = findDock(sl);
        if (d == null) return chargeAtHome(sl, m);
        d = berth(sl, d);
        boolean repath = getNavigation().isDone() || --repathCd <= 0;
        if (toDock(d, repath)) {
            dockSince = 0;
            if (tickCount % 4 == 0 && battery < batteryMax()) {
                battery = Math.min(batteryMax(), battery + 8);
                if (level().getBlockEntity(d) instanceof DockBE be) be.pulse();
                if (tickCount % 12 == 0) sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, d.getX() + .5, d.getY() + .3, d.getZ() + .5, 2, .25, .1, .25, .02);
            }
            if (m != Mode.DOCK && battery >= batteryMax() * 0.95f) { charging = false; return S_IDLE; }
            return S_CHARGE;
        }
        if (repath) repathCd = 30;
        if (dockSince == 0) dockSince = tickCount;
        return S_MOVE;
    }

    /** No dock: back to where it was placed and a slow charge (a sixteenth of a dock's), enough to go on working. */
    private int chargeAtHome(ServerLevel sl, Mode m) {
        tell("message.indcomplex.robot_no_dock");
        if (home != null && !blockPosition().closerThan(home, 2.5)) {
            if (getNavigation().isDone() || --repathCd <= 0) {
                repathCd = 40;
                if (getNavigation().moveTo(home.getX() + .5, home.getY(), home.getZ() + .5, speedMod())) return S_MOVE;
            } else return S_MOVE;
        }
        if (tickCount % 16 == 0 && battery < batteryMax()) battery = Math.min(batteryMax(), battery + 2);
        if (m != Mode.DOCK && battery >= batteryMax() * 0.3f) { charging = false; return S_IDLE; }
        return S_CHARGE;
    }

    private int follow(ServerLevel sl) {
        Player o = owner == null ? null : sl.getPlayerByUUID(owner);
        if (o == null) return S_IDLE;
        double d = distanceTo(o);
        if (d > 30 && o.onGround() && o.level() == level()) { teleportTo(o.getX() + 1.5, o.getY(), o.getZ() + 1.5); return S_IDLE; }
        if (d > 3.4) {
            if (getNavigation().isDone() || --repathCd <= 0) { repathCd = 15; getNavigation().moveTo(o, speedMod()); }
            return S_MOVE;
        }
        getNavigation().stop();
        getLookControl().setLookAt(o, 30, 30);
        return S_IDLE;
    }

    // ---- haul / tend
    private void buildSteps() {
        steps = new ArrayList<>();
        if (mode() == Mode.HAUL) {
            if (posA != null && posB != null) { steps.add(new Step(TAKE_ANY, posA, 0)); steps.add(new Step(PUT_ALL, posB, 0)); }
        }   // tending plans one errand at a time: plan()
        stepIdx = 0;
    }

    private boolean noTask() { return machines.isEmpty() || posA == null && posB == null; }

    ProductionMachineBlockEntity machine(BlockPos p) {
        if (!net.indcomplex.core.ChunkGate.has(level(), p)) return null;
        var be = level().getBlockEntity(p);
        if (be instanceof MachinePartBlockEntity part && part.controller() != null && net.indcomplex.core.ChunkGate.has(level(), part.controller()))
            be = level().getBlockEntity(part.controller());
        return be instanceof ProductionMachineBlockEntity pm ? pm : null;
    }

    public static int fits(IItemHandler h, ItemStack s) { return s.getCount() - ItemHandlerHelper.insertItemStacked(h, s.copy(), true).getCount(); }

    void errand(BlockPos at) {
        steps.clear(); stepIdx = 0;
        steps.add(new Step(ORDER, at, 0));
    }

    void dropErrand() { if (steps != null) steps.clear(); stepIdx = 0; }

    private void errand(int take, BlockPos from, int put, BlockPos to, int mi) {
        steps.add(new Step(take, from, mi));
        steps.add(new Step(put, to, mi));
    }

    /** The next errand: deliver what is carried, else finished parts, wrong stock, or stock for a switched-on machine. None = rest. */
    private void plan() {
        steps.clear(); stepIdx = 0; waitReason = "";
        boolean orders = onOrders();
        if (posA != null && net.indcomplex.core.Lanes.on("tools") && Links.handler(level(), posA) instanceof IItemHandler kit
                && holds(kit, net.indcomplex.metrology.Metrology.INDICATOR.get()) && holds(kit, net.indcomplex.metrology.Metrology.BASE.get()))
            for (BlockPos p : machines) {
                ProductionMachineBlockEntity pm = machine(p);
                if (pm != null && pm.indicated() == 0 && net.indcomplex.metrology.Metrology.fits(pm)) pm.setIndicated(1);
            }
        if (orders && job.plan()) return;
        if (carryCount() > 0) {
            if (carryStock) for (int i = 0; i < machines.size(); i++) {
                ProductionMachineBlockEntity pm = machine(machines.get(i));
                IItemHandler mh = pm != null && pm.running() && pm.status() != ProductionMachineBlockEntity.Status.DAMAGED ? Links.handler(level(), machines.get(i)) : null;
                if (mh == null) continue;
                for (ItemStack c : carry) if (!c.isEmpty() && (pm.isLab() || c.getItem() instanceof MachineItems.InsertItem || pm.shortOf(c, pm.cyclesWanted(), List.of()) > 0)
                        && ItemHandlerHelper.insertItem(mh, c.copy(), true).getCount() < c.getCount()) {
                    steps.add(new Step(PUT_MACH, machines.get(i), i));
                    return;
                }
            }
            BlockPos to = carryStock || posB == null ? posA : posB;
            IItemHandler h = to == null ? null : Links.handler(level(), to);
            if (h == null) { waitReason = "Waiting: no chest to put the items in"; return; }
            for (ItemStack c : carry) if (!c.isEmpty() && fits(h, c) > 0) { steps.add(new Step(carryStock ? PUT_BACK : PUT_OUT, to, 0)); return; }
            waitReason = "Waiting: " + describe(to) + " is full";
            return;
        }
        IItemHandler supply = posA == null ? null : Links.handler(level(), posA), out = posB == null ? null : Links.handler(level(), posB);
        for (int k = 0; k < machines.size(); k++) {
            int i = (nextMachine + k) % machines.size();
            BlockPos mp = machines.get(i);
            ProductionMachineBlockEntity pm = machine(mp);
            IItemHandler mh = pm == null ? null : Links.handler(level(), mp);
            if (mh == null || pm.held() || pm.status() == ProductionMachineBlockEntity.Status.DAMAGED) continue;
            if (out != null && takeOut(mh, out, true)) errand(TAKE_OUT, mp, PUT_OUT, posB, i);
            else if (supply != null && takeWrong(pm, supply, true)) errand(TAKE_WRONG, mp, PUT_BACK, posA, i);
            else if (!(orders && job.hasOrders()) && supply != null && takeFor(pm, mh, supply, true)) errand(TAKE_FOR, posA, PUT_MACH, mp, i);
            else continue;
            if (net.indcomplex.shop.Crew.on() && getServer() != null && !net.indcomplex.orders.OrderManager.get(getServer()).robotReserve("tend:" + mp.asLong(), this)) { steps.clear(); continue; }
            nextMachine = i + 1;
            return;
        }
    }

    private boolean takeOut(IItemHandler mh, IItemHandler out, boolean sim) {
        boolean any = false;
        for (int sl = 0; sl < mh.getSlots(); sl++) {
            ItemStack s = mh.extractItem(sl, 64, true);
            if (s.isEmpty()) continue;
            int n = Math.min(fits(out, s), room(s));
            if (n <= 0) continue;
            if (sim) return true;
            addCarry(mh.extractItem(sl, n, false));
            any = true;
        }
        return any;
    }

    /** Stock that is no ingredient of the chosen part, between cycles, as much as the supply chest has room for. */
    boolean takeWrong(ProductionMachineBlockEntity pm, IItemHandler supply, boolean sim) {
        if (!pm.stockKnown() || pm.inProcess()) return false;
        boolean any = false;
        for (int sl : ProductionMachineBlockEntity.STOCK) {
            ItemStack s = pm.inv.getStackInSlot(sl);
            if (s.isEmpty() || pm.wantsStock(s)) continue;
            int n = Math.min(fits(supply, s), room(s));
            if (n <= 0) continue;
            if (sim) return true;
            addCarry(pm.inv.extractItem(sl, n, false));
            any = true;
        }
        return any;
    }

    /** Only what a switched-on machine is short of for a few cycles, and an insert if it has none. */
    private boolean takeFor(ProductionMachineBlockEntity pm, IItemHandler mh, IItemHandler supply, boolean sim) {
        if (!pm.running() || !pm.stockKnown()) return false;
        Job job = pm.isLab() ? null : pm.job();
        int need = job == null ? 0 : job.insertLevel();
        if (!pm.inv.getStackInSlot(ProductionMachineBlockEntity.INSERT).isEmpty()) need = 0;
        int labStacks = 0;   // the lab inspects a whole stack per cycle: keep up to 4 waiting
        for (int sl : ProductionMachineBlockEntity.STOCK) if (!pm.inv.getStackInSlot(sl).isEmpty()) labStacks++;
        boolean any = false;
        for (int sl = 0; sl < supply.getSlots(); sl++) {
            ItemStack have = supply.getStackInSlot(sl);
            if (have.isEmpty()) continue;
            int n;
            if (have.getItem() instanceof MachineItems.InsertItem it) n = need > 0 && it.level >= need ? 1 : 0;
            else if (!pm.wantsStock(have)) continue;
            else if (job == null) n = labStacks < 4 ? have.getCount() : 0;
            else n = Math.min(have.getCount(), pm.shortOf(have, pm.cyclesWanted(), carry));
            n = Math.min(Math.min(n, room(have)), have.getMaxStackSize());
            if (n <= 0) continue;
            ItemStack test = have.copyWithCount(n);
            n -= ItemHandlerHelper.insertItem(mh, test, true).getCount();
            if (n <= 0) continue;
            if (sim) { if (!supply.extractItem(sl, n, true).isEmpty()) return true; continue; }
            ItemStack got = supply.extractItem(sl, n, false);
            if (got.isEmpty()) continue;
            if (got.getItem() instanceof MachineItems.InsertItem) need = 0;
            if (job == null) labStacks++;
            addCarry(got);
            any = true;
        }
        return any;
    }

    /** Nothing to do: go to the dock (stay put without one) and wait there. */
    private int rest(ServerLevel sl) {
        if (!resting) { resting = true; dockLooked = false; dockTries = 0; repathCd = 0; getNavigation().stop(); }
        BlockPos d = dock != null && net.indcomplex.core.ChunkGate.has(sl, dock) && sl.getBlockState(dock).is(Automation.CHARGING_DOCK.get()) ? dock : null;
        if (d == null && !dockLooked) { dockLooked = true; d = findDock(sl); }
        if (d == null) return S_IDLE;
        d = berth(sl, d);
        boolean repath = getNavigation().isDone() && repathCd-- <= 0 && dockTries < 5;
        if (toDock(d, repath)) {
            if (battery >= batteryMax()) return S_IDLE;
            if (tickCount % 4 == 0) battery = Math.min(batteryMax(), battery + 8);
            return S_CHARGE;
        }
        if (repath) { dockTries++; repathCd = 100; }
        return getNavigation().isDone() && !nearDock(d) ? S_IDLE : S_MOVE;
    }

    private int runSteps(ServerLevel sl) {
        if (steps == null) buildSteps();
        boolean tend = mode() == Mode.TEND;
        if (tend ? noTask() && !onOrders() : steps.isEmpty()) { tell("message.indcomplex.robot_no_task"); getNavigation().stop(); return S_IDLE; }
        if (tend && stepIdx >= steps.size()) {
            if (restCd == 0) {
                plan();
                if (steps.isEmpty()) restCd = 40;   // look again in 2 seconds
                else if (resting) { resting = false; getNavigation().stop(); }
            }
            if (steps.isEmpty()) {
                if (carryCount() == 0) return rest(sl);
                resting = false; getNavigation().stop(); return S_IDLE;   // holding items: stay until they fit somewhere
            }
        }
        if (stepIdx >= steps.size()) stepIdx = 0;
        Step s = steps.get(stepIdx);
        if (!net.indcomplex.core.ChunkGate.has(sl, s.pos)) { if (tend) steps.clear(); return S_IDLE; }
        switch (walker.walk(this, s.pos, speedMod())) {
            case WALKING -> { return S_MOVE; }
            case GAVE_UP -> { giveUp(sl, s.pos, tend); return S_STUCK; }
            case ARRIVED -> {
                if (owner != null) net.indcomplex.orders.OrderManager.get(sl.getServer()).clearWalkTrouble(owner, s.pos);
            }
        }
        if (workCd > 0) return S_WORK;
        getLookControl().setLookAt(s.pos.getX() + .5, s.pos.getY() + .5, s.pos.getZ() + .5);
        boolean advance = execute(s);
        workCd = advance ? workDelay() : 50;
        if (s.kind == TAKE_WRONG || s.kind == ORDER) workCd = 30;   // sorting out a machine at a calm pace
        if (advance) { stepIdx++; stuckSince = 0; }
        else if (tend) { steps.clear(); restCd = 40; }
        else if (s.kind == PUT_ALL && posA != null) {   // the other end has taken nothing for 30 s: the load goes back
            if (stuckSince == 0) stuckSince = tickCount;
            else if (tickCount - stuckSince > 600) { steps.set(stepIdx, new Step(PUT_BACK, posA, 0)); stuckSince = 0; }
        }
        return S_WORK;
    }

    /** Three tries, another side each time, and no way there: back to the dock (or where it was placed) with the load, the job is
     *  given free, and the owner hears which block it is. */
    private void giveUp(ServerLevel sl, BlockPos target, boolean tend) {
        BlockPos d = findDock(sl), back = d != null ? d : home;
        boolean bookingPc = tend && job.isBookingComputer();
        waitReason = "Can't walk to the " + describe(target) + " at " + target.toShortString() + ": clear a path to it.";
        BlockPos door = pathing.tooNarrowDoor(Walker.stands(sl, target));
        if (door != null) waitReason = "The cart is too wide for the door at " + door.getX() + " " + door.getY() + " " + door.getZ()
                + ". Use a gate, a garage door or an open doorway 1 block wide, or a shop robot.";
        Player o = owner == null ? null : sl.getPlayerByUUID(owner);
        boolean quiet = bookingPc || net.indcomplex.shop.Crew.on() && getServer() != null && owner != null
                && net.indcomplex.orders.OrderManager.get(getServer()).walkTrouble(owner, target, label() + ": " + waitReason);
        if (!quiet && o != null && msgCd == 0) { msgCd = 1200; o.displayClientMessage(Component.literal("[Robots] " + waitReason), false); }
        if (!bookingPc && back != null && net.indcomplex.core.ChunkGate.has(sl, back)) {
            double y = back.getY() + (d != null ? 0.125 : 0);
            if (sl.noCollision(this, getBoundingBox().move(back.getX() + .5 - getX(), y - getY(), back.getZ() + .5 - getZ()))) teleportTo(back.getX() + .5, y, back.getZ() + .5);
        }
        boolean fell = getY() < target.getY() - 16;   // still far under its work: "clear a path" would send the owner looking in the wrong place
        if (fell) waitReason = "The robot fell down to " + blockPosition().toShortString() + ": pick it up.";
        workCd = 0; restCd = bookingPc ? 20 : 200;
        if (bookingPc) waitReason = "";
        if (tend) { steps.clear(); job.cannotReach(target, door == null && !fell ? null : waitReason); }
    }

    int carryCount() { int n = 0; for (ItemStack s : carry) if (!s.isEmpty()) n++; return n; }

    ItemStack addCarry(ItemStack in) {
        ItemStack st = in.copy();
        for (int i = 0; i < carry.size() && !st.isEmpty(); i++) {
            ItemStack c = carry.get(i);
            if (!c.isEmpty() && ItemStack.isSameItemSameComponents(c, st)) {
                int add = Math.min(st.getCount(), c.getMaxStackSize() - c.getCount());
                c.grow(add); st.shrink(add);
            }
        }
        for (int i = 0; i < carry.size() && !st.isEmpty(); i++) {
            if (carry.get(i).isEmpty()) { int add = Math.min(st.getCount(), st.getMaxStackSize()); carry.set(i, st.copyWithCount(add)); st.shrink(add); }
        }
        return st;
    }

    /** How many of this stack fit in the carry slots. */
    int room(ItemStack s) {
        int room = 0;
        for (ItemStack c : carry) {
            if (c.isEmpty()) room += s.getMaxStackSize();
            else if (ItemStack.isSameItemSameComponents(c, s)) room += c.getMaxStackSize() - c.getCount();
        }
        return room;
    }

    private boolean execute(Step s) {
        waitReason = "";
        boolean ok = execute0(s);
        if (!ok && waitReason.isEmpty()) waitReason = switch (s.kind) {
            case TAKE_ANY -> "Waiting: " + describe(s.pos) + " is empty";
            case PUT_ALL, PUT_OUT, PUT_BACK -> "Waiting: " + describe(s.pos) + " is full";
            default -> "";
        };
        return ok;
    }

    private boolean execute0(Step s) {
        if (s.kind == ORDER) return job.run();
        IItemHandler h = Links.handler(level(), s.pos);
        if (h == null) { tell("message.indcomplex.robot_target_gone"); return false; }
        IItemHandler mh = s.mi < machines.size() ? Links.handler(level(), machines.get(s.mi)) : null;
        switch (s.kind) {
            case TAKE_ANY -> {
                for (int sl = 0; sl < h.getSlots(); sl++) {
                    ItemStack sim = h.extractItem(sl, 64, true);
                    if (sim.isEmpty()) continue;
                    int n = Math.min(sim.getCount(), room(sim));
                    IItemHandler to = posB == null ? null : Links.handler(level(), posB);
                    if (to != null) n = Math.min(n, fits(to, sim.copyWithCount(n)));
                    if (n <= 0) continue;
                    addCarry(h.extractItem(sl, n, false));
                    carryStock = false;
                }
                return carryCount() > 0;
            }
            case TAKE_OUT -> {
                IItemHandler out = posB == null ? null : Links.handler(level(), posB);
                if (out != null) { carryStock = false; takeOut(h, out, false); }
                return true;
            }
            case TAKE_WRONG -> {
                ProductionMachineBlockEntity pm = machine(s.pos);
                IItemHandler supply = posA == null ? null : Links.handler(level(), posA);
                if (pm != null && supply != null) { carryStock = true; takeWrong(pm, supply, false); }
                return true;
            }
            case TAKE_FOR -> {
                ProductionMachineBlockEntity pm = s.mi < machines.size() ? machine(machines.get(s.mi)) : null;
                if (pm != null && mh != null) { carryStock = true; takeFor(pm, mh, h, false); }
                return true;
            }
            case PUT_MACH -> {
                if (mh == null) return true;
                for (int i = 0; i < carry.size(); i++) {
                    if (carry.get(i).isEmpty()) continue;
                    carry.set(i, ItemHandlerHelper.insertItem(mh, carry.get(i), false));
                }
                return true;
            }
            case PUT_OUT, PUT_BACK, PUT_ALL -> {
                for (int i = 0; i < carry.size(); i++) {
                    ItemStack c = carry.get(i);
                    if (c.isEmpty()) continue;
                    carry.set(i, ItemHandlerHelper.insertItemStacked(h, c, false));
                }
                return carryCount() == 0;
            }
            default -> { return true; }
        }
    }

    // ------------------------------------------------------------------ save
    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("mode", mode().ordinal());
        tag.putInt("battery", battery);
        tag.putInt("RobotNum", number());
        tag.putBoolean("charging", charging);
        if (owner != null) { tag.putUUID("owner", owner); tag.putString("ownerName", ownerName); }
        if (posA != null) tag.putLong("a", posA.asLong());
        if (posB != null) tag.putLong("b", posB.asLong());
        if (dock != null) tag.putLong("dock", dock.asLong());
        if (home != null) tag.putLong("home", home.asLong());
        ListTag ml = new ListTag();
        for (BlockPos p : machines) ml.add(LongTag.valueOf(p.asLong()));
        tag.put("machines", ml);
        if (autoAt != null) tag.putLong("autoAt", autoAt.asLong());
        ListTag cl = new ListTag();
        for (ItemStack s : carry) if (!s.isEmpty()) cl.add(s.save(registryAccess()));
        tag.put("carry", cl);
        tag.putBoolean("carryStock", carryStock);
        if (job.save() != null) tag.put("orderJob", job.save());
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(D_MODE, tag.getInt("mode"));
        entityData.set(D_NUM, tag.getInt("RobotNum")); numberChecked = false;
        battery = tag.contains("battery") ? tag.getInt("battery") : batteryMax();
        charging = tag.getBoolean("charging");
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        ownerName = tag.getString("ownerName");
        posA = tag.contains("a") ? BlockPos.of(tag.getLong("a")) : null;
        posB = tag.contains("b") ? BlockPos.of(tag.getLong("b")) : null;
        dock = tag.contains("dock") ? BlockPos.of(tag.getLong("dock")) : null;
        home = tag.contains("home") ? BlockPos.of(tag.getLong("home")) : blockPosition();
        var range = getAttribute(Attributes.FOLLOW_RANGE);   // robots already in a world keep the old 16 in their save
        if (range != null) range.setBaseValue(64);
        machines.clear();
        for (var t : tag.getList("machines", 4)) machines.add(BlockPos.of(((LongTag) t).getAsLong()));
        autoAt = tag.contains("autoAt") ? BlockPos.of(tag.getLong("autoAt")) : null;
        ListTag cl = tag.getList("carry", 10);
        for (int i = 0; i < carry.size(); i++) carry.set(i, ItemStack.EMPTY);
        for (int i = 0; i < cl.size() && i < carry.size(); i++) carry.set(i, ItemStack.parse(registryAccess(), cl.getCompound(i)).orElse(ItemStack.EMPTY));
        entityData.set(D_BAT, battery);
        carryStock = tag.getBoolean("carryStock");
        job.load(tag.getCompound("orderJob"));
        steps = null;
    }

    /** Data for the tablet screen. */
    public CompoundTag screenData() {
        CompoundTag t = new CompoundTag();
        t.putInt("id", getId());
        t.putString("name", label());
        t.putString("status", statusText());
        t.putInt("mode", mode().ordinal());
        t.putInt("bat", battery);
        t.putInt("batMax", batteryMax());
        t.putInt("maxM", maxMachines());
        t.putBoolean("robot", maxMachines() > 1);
        if (posA != null) t.putLong("a", posA.asLong());
        if (posB != null) t.putLong("b", posB.asLong());
        if (dock != null) t.putLong("dock", dock.asLong());
        ListTag ml = new ListTag();
        for (BlockPos p : machines) ml.add(LongTag.valueOf(p.asLong()));
        t.put("machines", ml);
        t.putString("owner", ownerName);
        t.putBoolean("auto", isAuto());
        t.putBoolean("crewfix", net.indcomplex.shop.Crew.on());
        if (getServer() != null) t.putString("order", net.indcomplex.orders.OrderManager.get(getServer()).robotOrder(this));
        return t;
    }

    /** Called by the tablet screen. action: 0 haul, 1 tend, 2 follow, 3 dock, 4 stop, 5 clear links. */
    public void applyAction(int action) {
        if (net.indcomplex.shop.Crew.on()) {
            if (action == 5) { clear(); return; }
            if (action == 0 || action >= 2 && action <= 4) stopAuto();
        }
        switch (action) {
            case 0 -> setMode(Mode.HAUL);
            case 1 -> setMode(Mode.TEND);
            case 2 -> setMode(Mode.FOLLOW);
            case 3 -> setMode(Mode.DOCK);
            case 4 -> setMode(Mode.IDLE);
            case 5 -> { clearLinks(); setMode(Mode.IDLE); }
            case 7, 8 -> {
                if (action == 8 && autoAt != null && !level().isClientSide) { autoAt = null; job.drop(); net.indcomplex.orders.OrderManager.get(getServer()).unassign(getUUID()); }
                if (getServer() != null) net.indcomplex.orders.OrderManager.get(getServer()).setWorksOnOrders(getUUID(), action == 7);
                if (action == 7 && !level().isClientSide) for (BlockPos mp : machines) {   // "work on orders" again: resumes a stopped machine
                    ProductionMachineBlockEntity pm = machine(mp);
                    if (pm != null) pm.allowOrders();
                }
            }
            default -> { }
        }
    }

    public Vec3 dockCenter() { return dock == null ? null : Vec3.atCenterOf(dock); }
}
