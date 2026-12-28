/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.world;
import net.minecraft.util.Mth;
import net.minecraft.ChatFormatting;

import net.indcomplex.core.Companies;
import net.indcomplex.core.Hooks;
import net.indcomplex.machine.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.EnumSet;
import java.util.UUID;

/** A company rep / worker / guard / hired machinist. Humanoid with a company skin; right-click opens that company's market. */
public class IndustrialNpc extends PathfinderMob {
    public static final EntityDataAccessor<String> COMPANY = SynchedEntityData.defineId(IndustrialNpc.class, EntityDataSerializers.STRING);
    public static final EntityDataAccessor<String> ROLE = SynchedEntityData.defineId(IndustrialNpc.class, EntityDataSerializers.STRING);
    public static final EntityDataAccessor<String> NPC_NAME = SynchedEntityData.defineId(IndustrialNpc.class, EntityDataSerializers.STRING);
    public static final EntityDataAccessor<String> WAITS = SynchedEntityData.defineId(IndustrialNpc.class, EntityDataSerializers.STRING);
    public static final EntityDataAccessor<String> SKIN = SynchedEntityData.defineId(IndustrialNpc.class, EntityDataSerializers.STRING);

    private BlockPos home = BlockPos.ZERO;
    private BlockPos machine;      // hired machinist: controller of the machine
    private UUID owner;
    private long lastPayDay = -1;
    private int owedDays;
    BlockPos src, dst;          // loader/hauler/salesperson work positions
    boolean paused;
    private boolean routeByHand;
    private boolean oldRoute;
    private BlockPos from;         // where the stack in the hand was taken from
    private Object toldOn;         // the owner's connection that was told about oldRoute (once per login)
    private BlockPos lastAt; private int stillSecs;
    public int stillSecs() { return stillSecs; }
    public final net.indcomplex.orders.WorkerJob order = new net.indcomplex.orders.WorkerJob(this);   // open orders
    public UUID owner() { return owner; }
    public final java.util.Map<BlockPos, net.indcomplex.orders.WorkerJob> fab = new java.util.LinkedHashMap<>();
    public boolean fabSeen, fabFar;
    /** The machines this worker runs. */
    public java.util.List<BlockPos> stations() { return machine != null ? java.util.List.of(machine) : java.util.List.copyOf(fab.keySet()); }
    /** The ids their order tasks are held under. */
    public java.util.List<UUID> stationIds() {
        return machine != null ? java.util.List.of(getUUID()) : fab.keySet().stream().map(b -> net.indcomplex.chips.FabCrew.stationId(getUUID(), b)).toList();
    }
    public BlockPos homePos() { return home; }
    public boolean isHired() { return owner != null; }
    public boolean isGuardWorker() { return owner != null && role().equals("guard"); }

    public IndustrialNpc(EntityType<? extends IndustrialNpc> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setCanPickUpLoot(false);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 40).add(Attributes.MOVEMENT_SPEED, 0.24).add(Attributes.FOLLOW_RANGE, 64);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(COMPANY, "").define(ROLE, "clerk").define(NPC_NAME, "").define(SKIN, "machinist").define(WAITS, "");
    }

    public String company() { return entityData.get(COMPANY); }
    public String role() { return entityData.get(ROLE); }
    private boolean mineShow() { return role().startsWith("mine_show"); }
    @Override public boolean shouldBeSaved() { return !mineShow() && super.shouldBeSaved(); }
    public String npcName() { return entityData.get(NPC_NAME); }
    public String skin() { return entityData.get(SKIN); }
    public boolean isMachinist() { return machine != null; }

    public void setup(String company, String role, String skin, String name, BlockPos home) {
        entityData.set(COMPANY, company == null ? "" : company);
        entityData.set(ROLE, role);
        var c = Companies.get(company);
        entityData.set(SKIN, skin != null ? skin : c != null ? c.skin() : "machinist");
        entityData.set(NPC_NAME, name != null ? name : Names.random(random));
        this.home = home; hiredAt = home;
        setCustomName(null);
    }

    public Companies.Company companyInfo() { return Companies.get(company()); }

    private final net.indcomplex.automation.RobotPathing pathing = new net.indcomplex.automation.RobotPathing(this, () -> owner);

    @Override protected net.minecraft.world.entity.ai.navigation.PathNavigation createNavigation(Level level) {
        return net.indcomplex.automation.RobotPathing.navigation(this, level, () -> owner);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new GoWork(this));
        goalSelector.addGoal(1, new net.minecraft.world.entity.ai.goal.OpenDoorGoal(this, true) {
            @Override public boolean canUse() { return !net.indcomplex.core.Lanes.on("robots") && carriesForOrders() && super.canUse(); }
        });
        goalSelector.addGoal(2, new StayHome(this));
        goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 8f));
        goalSelector.addGoal(4, new RandomLookAroundGoal(this));
    }

    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override public boolean requiresCustomPersistence() { return true; }
    @Override public boolean isPushable() { return super.isPushable(); }
    @Override public void push(net.minecraft.world.entity.Entity other) {   // hired workers and robots pass through each other; players can nudge them aside
        if (isHired() && (other instanceof net.indcomplex.automation.AutomatonEntity || other instanceof IndustrialNpc n && n.isHired())) return;
        super.push(other);
    }
    @Override protected void doPush(net.minecraft.world.entity.Entity other) {
        if (isHired() && (other instanceof net.indcomplex.automation.AutomatonEntity || other instanceof IndustrialNpc n && n.isHired())) return;
        super.doPush(other);
    }
    @Override public boolean isInvulnerableTo(DamageSource src) {
        if (mineShow() && !src.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
        if (net.indcomplex.casino.CasinoCrime.COMPANY.equals(company())) return super.isInvulnerableTo(src);
        if (WorldConfig.NPC_INVULNERABLE.get() && !src.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
        return super.isInvulnerableTo(src);
    }

    // ---------------------------------------------------------------- interaction
    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (mineShow()) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (isHired()) {
            if (!player.getUUID().equals(owner)) { sp.displayClientMessage(Component.literal(npcName() + " works for someone else."), true); return InteractionResult.CONSUME; }
            TaskClipboardItem.SELECTED.put(sp.getUUID(), getUUID());
            if (player.getItemInHand(hand).getItem() instanceof TaskClipboardItem && !needsRoute()) {   // waiting for a route: the click only selects
                paused = !paused;
                getNavigation().stop();
                sp.displayClientMessage(Component.literal(npcName() + (paused ? " paused." : " back to work.")), true);
            }
            sp.displayClientMessage(Component.literal(statusLine()), false);
            sp.sendSystemMessage(Component.literal("[Fire " + npcName() + "]").withStyle(st -> st.withColor(ChatFormatting.RED)
                    .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/indcwork fire " + getUUID()))));
            return InteractionResult.CONSUME;
        }
        if (getTags().contains("indc_venue_er") || getTags().contains("indc_venue_kart")) {
            net.indcomplex.plants.PlantsNet.show(sp, getTags().contains("indc_venue_er") ? "venue_er" : "venue_kart", blockPosition());
            return InteractionResult.CONSUME;
        }
        if (getTags().contains("indc_clerk") && company().equals("port_authority")) {   // the clerk sells the same tickets as the nearest counter
            net.minecraft.core.BlockPos counter = null;
            for (var at : net.minecraft.core.BlockPos.betweenClosed(blockPosition().offset(-4, -2, -4), blockPosition().offset(4, 2, 4)))
                if (level().getBlockState(at).is(net.indcomplex.ship.Travel.COUNTER.get()) && (counter == null || at.distSqr(blockPosition()) < counter.distSqr(blockPosition()))) counter = at.immutable();
            if (counter != null) { net.indcomplex.ship.TravelNet.open(sp, counter); return InteractionResult.CONSUME; }
        }
        if (Companies.get(company()) == null && !net.indcomplex.core.Hooks.services.containsKey(company())) {
            sp.displayClientMessage(Component.literal(npcName() + ": \"" + smallTalk() + "\""), true);
            return InteractionResult.CONSUME;
        }
        Hooks.openService(sp, company(), true);
        return InteractionResult.CONSUME;
    }

    private static final String[] TALK_SHOP = {"Welcome in. Take your time.", "Fresh stock came in this morning.", "Looking for anything special?", "Business has been steady lately."};
    private static final String[] TALK_CLERK = {"Good day. Nothing for you here, but have a nice one.", "Forms are all in order, thanks.", "Busy day. Mind the line."};
    private static final String[] TALK_MACH = {"Mind the sparks.", "Measure twice, cut once.", "These machines are older than they look."};
    private static final String[] TALK_ANY = {"Lovely weather for it.", "Have a good one.", "The new district is nice, isn't it?", "I hear the Machinists' Hall is hiring."};
    /** Friendly line for decorative residents and shopkeepers (the ones without a service). */
    private String smallTalk() {
        String r = role() == null ? "" : role();
        String[] t = switch (r) { case "merchant", "salesperson", "dealer" -> TALK_SHOP; case "clerk", "banker", "agent", "exec", "officer" -> TALK_CLERK; case "machinist" -> TALK_MACH; default -> TALK_ANY; };
        return t[(int) ((getUUID().getLeastSignificantBits() >>> 3) % t.length + t.length) % t.length];
    }

    public void fire(ServerPlayer by) {
        if (by != null) by.displayClientMessage(Component.literal(npcName() + " has been let go."), false);
        discard();
    }

    @Override public void die(DamageSource cause) { returnCarried(); super.die(cause); }
    /** Every way out that destroys the worker (fired, quit, unpaid, killed, discarded) ends here. Chunk unload and server stop keep the save. */
    @Override public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && getPersistentData().getBoolean("indc_moving")) { super.remove(reason); return; }
        if (reason.shouldDestroy()) { order.gone(); net.indcomplex.chips.FabCrew.gone(this); net.indcomplex.chips.FabCrew.forget(this); returnCarried(); }
        if (reason.shouldDestroy() && role().equals("sorter")) net.indcomplex.estate.Sorters.gone(this);
        super.remove(reason);
    }

    // ---------------------------------------------------------------- open orders
    /** A loader or hauler nobody gave a route: they work for the open orders. */
    public boolean carriesForOrders() {
        return net.indcomplex.core.Lanes.on("robots") && isHired() && machine == null && (role().equals("loader") || role().equals("hauler") || net.indcomplex.chips.FabRole.porter(role()) && net.indcomplex.chips.FabCrew.on()) && src == null && dst == null && !oldRoute;
    }
    public boolean takesOrders() { return net.indcomplex.core.Lanes.on("robots") && !isRemoved() && isHired() && !paused && (machine != null || carriesForOrders() || net.indcomplex.chips.FabCrew.station(this)); }
    /** The stack goes into the hand; {@code at} = where it goes back to if the worker is let go. */
    public void orderCarry(ItemStack stack, BlockPos at) {
        if (at != null) from = at;
        setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, stack);
    }
    public BlockPos carriedFrom() { return from; }

    private void returnCarried() {
        if (!isHired() || !(level() instanceof ServerLevel sl)) return;
        ItemStack hand = getMainHandItem();
        if (hand.isEmpty()) return;
        setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        ItemStack rest = hand.copy();
        IItemHandler back = handlerAt(sl, from != null ? from : src);
        if (back != null) rest = ItemHandlerHelper.insertItemStacked(back, rest, false);
        dropKept(sl, rest);
    }

    /** On the floor at the worker, never timing out and not burnable. */
    private void dropKept(ServerLevel sl, ItemStack rest) {
        double x = getX(), y = getY() + 0.5, z = getZ();
        if (y < sl.getMinBuildHeight() + 1) { x = home.getX() + 0.5; y = home.getY() + 0.5; z = home.getZ() + 0.5; }
        while (!rest.isEmpty()) {
            var e = new net.minecraft.world.entity.item.ItemEntity(sl, x, y, z, rest.split(rest.getMaxStackSize()), 0, 0, 0);
            e.setUnlimitedLifetime();
            e.setInvulnerable(true);
            e.setDefaultPickUpDelay();
            sl.addFreshEntity(e);
        }
    }

    public int wage() {
        var fabRole = net.indcomplex.chips.FabRole.of(role());
        if (fabRole != null) return fabRole.wage;
        return net.indcomplex.prog3.Workers.wageMult(this) * switch (role()) { case "loader" -> WorldConfig.LOADER_WAGE.get(); case "hauler" -> WorldConfig.HAULER_WAGE.get();
            case "salesperson" -> WorldConfig.SALES_WAGE.get(); case "guard" -> WorldConfig.GUARD_WAGE.get();
            case "welder", "aircraft_tech" -> net.indcomplex.shop.ShopServer.wage(role());
            case "sorter" -> WorldConfig.LOADER_WAGE.get();
            default -> WorldConfig.MACHINIST_WAGE.get(); };
    }
    public void sorterGoTo(BlockPos p) { src = p; }
    /** Why this worker stands still because it could not walk there, or "". */
    public String stuck() { return tickCount < gaveUpUntil ? "Waiting: " + cantReach : ""; }

    String statusLine() {
        var fabRole = net.indcomplex.chips.FabRole.of(role());
        String r = fabRole != null ? fabRole.title : role().substring(0, 1).toUpperCase() + role().substring(1);
        StringBuilder b = new StringBuilder(npcName() + " (" + r + ", $" + wage() + "/day" + (paused ? ", PAUSED" : "") + ")");
        if (role().equals("sorter")) b.append(". ").append(net.indcomplex.estate.Sorters.status(this));
        else if (net.indcomplex.chips.FabRole.of(role()) != null) b.append(". ").append(net.indcomplex.chips.FabCrew.status(this)).append(".");
        else if (usesRoute()) b.append(". ").append(jobText());
        else if (!stuck().isEmpty()) b.append(". ").append(stuck());
        else {
            if (machine != null) b.append(" tends the machine at ").append(machine.toShortString());
            if (!order.status().isEmpty()) b.append(". ").append(order.status());
            b.append(". Clipboard: click worker = pause, click blocks = set positions.");
        }
        b.append(net.indcomplex.prog3.Workers.note(this));
        b.append(" Click [Fire] in chat to let them go.");
        return b.toString();
    }

    private boolean usesRoute() { return machine == null && (role().equals("loader") || role().equals("hauler") || role().equals("salesperson")); }
    public boolean needsRoute() { return usesRoute() && (role().equals("salesperson") ? src == null : !routeByHand); }

    public String routeSteps() {
        String pick = "Hold the Task Clipboard, right-click " + npcName() + ", then sneak + right-click ";
        String get = " (Task Clipboard: $20 at the Machinists Hall.)";
        if (role().equals("salesperson")) return pick + "the chest they should sell from." + get;
        return pick + "the chest or machine to take from, then sneak + right-click the one to deliver to." + get;
    }

    private String where(ServerLevel sl, BlockPos p) {
        String at = " at " + p.getX() + " " + p.getY() + " " + p.getZ();
        if (!net.indcomplex.core.ChunkGate.has(sl, p)) return "the block" + at + " (not loaded)";
        var s = sl.getBlockState(p);
        return s.isAir() ? "the empty spot" + at : "the " + s.getBlock().getName().getString() + at;
    }

    /** null = fine, else why this end of the route can't be used. */
    private String endProblem(ServerLevel sl, BlockPos p, String which) {
        if (!net.indcomplex.core.ChunkGate.has(sl, p)) return "Waiting: the " + which + " area at " + p.toShortString() + " is not loaded.";
        if (handlerAt(sl, p) == null) return "Waiting: there is no chest or machine at the " + which + " (" + p.toShortString() + ") any more.";
        return null;
    }

    private static boolean anything(IItemHandler a) {
        for (int i = 0; i < a.getSlots(); i++) if (!a.extractItem(i, 64, true).isEmpty()) return true;
        return false;
    }
    private static boolean anyFits(IItemHandler a, IItemHandler b) {
        for (int i = 0; i < a.getSlots(); i++) {
            ItemStack st = a.extractItem(i, 64, true);
            if (!st.isEmpty() && ItemHandlerHelper.insertItemStacked(b, st.copy(), true).getCount() < st.getCount()) return true;
        }
        return false;
    }

    /** Crew row text of a loader, hauler or salesperson: route, load, and why it stands. */
    public String jobText() {
        if (!(level() instanceof ServerLevel sl)) return "";
        if (tickCount < gaveUpUntil) return "Waiting: " + cantReach;
        ItemStack hand = getMainHandItem();
        String load = hand.isEmpty() ? "" : " Carrying " + hand.getCount() + "x " + hand.getHoverName().getString() + ".";
        if (role().equals("salesperson")) {
            if (src == null) return "Waiting: " + npcName() + " is waiting for a chest. " + routeSteps();
            String sells = " Sells from " + where(sl, src) + ".";
            if (paused) return "Paused." + sells;
            String bad = endProblem(sl, src, "chest");
            if (bad != null) return bad + sells;
            return anything(handlerAt(sl, src)) ? "Selling." + sells : "Waiting: nothing to sell." + sells;
        }
        String route = (src == null ? "" : " From " + where(sl, src) + (dst == null ? " (no delivery set)." : " to " + where(sl, dst) + ".")) + load;
        if (oldRoute) return "Stopped: this route may have been picked automatically. " + routeSteps() + " Old route:" + route;
        if (carriesForOrders()) {
            String work = order.status().isEmpty() ? "No open order needs anything carried." : order.status();
            return (paused ? "Paused. " : "") + work + load + " For a fixed route instead: " + routeSteps();
        }
        if (needsRoute()) return "Waiting: " + npcName() + (src == null ? " has no route yet. " : " has no delivery spot yet. ") + routeSteps() + route;
        if (paused) return "Paused." + route;
        if (hand.isEmpty()) {
            String bad = endProblem(sl, src, "pickup");
            if (bad == null) bad = endProblem(sl, dst, "delivery");
            if (bad != null) return bad + route;
            IItemHandler a = handlerAt(sl, src);
            if (!anything(a)) return "Waiting: nothing to take at the pickup." + route;
            if (!anyFits(a, handlerAt(sl, dst))) return "Waiting: the delivery is full or does not take these items." + route;
        } else {
            String bad = endProblem(sl, dst, "delivery");
            if (bad != null) return bad + route;
            if (ItemHandlerHelper.insertItemStacked(handlerAt(sl, dst), hand.copy(), true).getCount() >= hand.getCount()
                    && distanceToSqr(dst.getX() + 0.5, dst.getY(), dst.getZ() + 0.5) <= 25) return "Waiting: the delivery is full." + route;
        }
        if (role().equals("hauler")) {
            BlockPos to = hand.isEmpty() ? src : dst;
            double far = Math.sqrt(distanceToSqr(to.getX() + 0.5, to.getY(), to.getZ() + 0.5));
            if (far > 5) return (stillSecs >= 10 ? "Can't find a way to the " : "Walking to the ") + (hand.isEmpty() ? "pickup" : "delivery") + " (" + Math.round(far) + " blocks away)." + route;
        }
        return "Moving stock." + route;
    }

    /** Clipboard assignment. Returns a message for the player. */
    public String assign(BlockPos pos, ServerLevel sl) {
        if (role().equals("sorter")) return npcName() + " sorts the whole plot and needs no route. Sneak + empty hand on a chest to have it left alone.";
        if (role().equals("machinist")) {
            BlockPos ctl = TaskClipboardItem.controllerAt(sl, pos);
            if (ctl == null) return "Click a production machine to move this machinist.";
            if (!ctl.equals(machine)) order.gone();
            machine = ctl; home = ctl; getNavigation().stop();
            return npcName() + " now tends the machine at " + ctl.toShortString() + ".";
        }
        if (net.indcomplex.chips.FabRole.of(role()) != null) return npcName() + " works the whole factory and needs no route.";
        if (role().equals("guard")) { home = pos.above(); return npcName() + " will guard " + pos.toShortString() + "."; }
        BlockPos target = TaskClipboardItem.controllerAt(sl, pos) != null ? TaskClipboardItem.controllerAt(sl, pos) : pos;
        target = net.indcomplex.storage.StorageBlock.floorCell(sl, target);
        if (handlerAt(sl, target) == null) return "That block holds no items. Sneak + right-click a chest or machine.";
        getNavigation().stop();
        if (carriesForOrders()) { order.gone(); returnCarried(); }   // what was carried for an order goes back first
        if (role().equals("salesperson")) { src = target; routeByHand = true; paused = false; return npcName() + " sells what is in " + where(sl, target) + "."; }
        if (oldRoute || src == null || dst != null) {
            src = target; dst = null; routeByHand = false; oldRoute = false;
            return npcName() + " takes from " + where(sl, target) + ". Now sneak + right-click where to deliver.";
        }
        if (target.equals(src)) return "That is the pickup. Sneak + right-click a different chest or machine to deliver to.";
        dst = target; routeByHand = true; paused = false;
        return npcName() + " moves stock from " + where(sl, src) + " to " + where(sl, dst) + ".";
    }

    // ---------------------------------------------------------------- save
    @Override public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putString("Company", company()); t.putString("Role", role()); t.putString("NpcName", npcName()); t.putString("Skin", skin());
        t.putLong("Home", home.asLong());
        if (hiredAt != null) t.putLong("HiredAt", hiredAt.asLong());
        if (machine != null) t.putLong("Machine", machine.asLong());
        if (src != null) t.putLong("Src", src.asLong());
        if (dst != null) t.putLong("Dst", dst.asLong());
        t.putBoolean("Paused", paused);
        t.putBoolean("RouteByHand", routeByHand); t.putBoolean("OldRoute", oldRoute);
        if (from != null) t.putLong("From", from.asLong());
        order.save(t);
        if (owner != null) t.putUUID("Owner", owner);
        t.putLong("LastPay", lastPayDay); t.putInt("Owed", owedDays);
    }
    @Override public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        entityData.set(COMPANY, t.getString("Company")); entityData.set(ROLE, t.getString("Role"));
        entityData.set(NPC_NAME, t.getString("NpcName")); entityData.set(SKIN, t.getString("Skin"));
        home = BlockPos.of(t.getLong("Home")); hiredAt = t.contains("HiredAt") ? BlockPos.of(t.getLong("HiredAt")) : null; var range = getAttribute(Attributes.FOLLOW_RANGE); if (range != null) range.setBaseValue(64);   // old saves hold 24
        machine = t.contains("Machine") ? BlockPos.of(t.getLong("Machine")) : null;
        src = t.contains("Src") ? BlockPos.of(t.getLong("Src")) : null;
        dst = t.contains("Dst") ? BlockPos.of(t.getLong("Dst")) : null;
        paused = t.getBoolean("Paused");
        owner = t.hasUUID("Owner") ? t.getUUID("Owner") : null;
        lastPayDay = t.getLong("LastPay"); owedDays = t.getInt("Owed");
        routeByHand = t.getBoolean("RouteByHand");
        oldRoute = t.contains("RouteByHand") ? t.getBoolean("OldRoute")
                : owner != null && src != null && (role().equals("loader") || role().equals("hauler"));
        from = t.contains("From") ? BlockPos.of(t.getLong("From")) : src;
        order.load(t);
    }

    // ---------------------------------------------------------------- machinist
    public void hire(BlockPos controller, UUID owner, long day) {
        this.machine = controller; this.owner = owner; this.lastPayDay = day; this.home = controller;
        if (this.hiredAt == null) this.hiredAt = blockPosition();
        net.indcomplex.hq.my.Payer.mark(this);
    }
    public void hireWorker(UUID owner, long day, BlockPos home) { this.owner = owner; this.lastPayDay = day; this.home = home; this.hiredAt = home; net.indcomplex.hq.my.Payer.mark(this); }

    private BlockPos hiredAt;   // where to go back to (home moves to the machine it tends)
    private int gaveUpUntil;
    private String cantReach = "";

    /** The block the worker is on its way to. */
    private BlockPos workBlock() {
        if (machine != null) return machine;
        if (carriesForOrders()) return null;   // 043 crew: the job itself picks a side a path leads to, and another way when none does
        return switch (role()) {
            case "hauler" -> getMainHandItem().isEmpty() ? src : dst;
            case "loader", "salesperson" -> src;
            default -> null;
        };
    }

    /** Three tries at three sides: back to where it was hired with what it carries, an order job is given free, and the owner hears
     *  which block it is. It tries again after five minutes. */
    private void giveUp(BlockPos block) {
        if (!(level() instanceof ServerLevel sl)) return;
        String what = net.indcomplex.core.ChunkGate.has(sl, block) ? sl.getBlockState(block).getBlock().getName().getString() : "place";
        cantReach = "Can't walk to the " + what + " at " + block.toShortString() + ": clear a path to it.";
        gaveUpUntil = tickCount + 6000;
        getNavigation().stop();
        if (carriesForOrders()) { order.gone(); returnCarried(); }
        BlockPos back = hiredAt != null ? hiredAt : home;
        if (back != null && net.indcomplex.core.ChunkGate.has(sl, back)) {
            BlockPos spot = validSpot(sl, back) ? back : standNear(back);
            if (validSpot(sl, spot)) teleportTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        }
        ServerPlayer p = owner == null ? null : sl.getServer().getPlayerList().getPlayer(owner);
        if (p != null) p.displayClientMessage(Component.literal(npcName() + ": " + cantReach), false);
    }

    private boolean validSpot(ServerLevel sl, BlockPos spot) {
        if (spot == null || !net.indcomplex.core.ChunkGate.has(sl, spot)) return false;
        var at = sl.getBlockState(spot);
        var above = sl.getBlockState(spot.above());
        var below = sl.getBlockState(spot.below());
        if (!at.getFluidState().isEmpty() || !above.getFluidState().isEmpty()) return false;
        var atShape = at.getCollisionShape(sl, spot);
        if (!atShape.isEmpty() && atShape.max(Direction.Axis.Y) > 0.5) return false;
        if (!above.getCollisionShape(sl, spot.above()).isEmpty()) return false;
        var floor = below.getCollisionShape(sl, spot.below());
        if (floor.isEmpty() || floor.max(Direction.Axis.Y) > 1.0) return false;
        var box = getBoundingBox().move(spot.getX() + 0.5 - getX(), spot.getY() - getY(), spot.getZ() + 0.5 - getZ()).deflate(0.05);
        return sl.noCollision(this, box);
    }
    public BlockPos machinePos() { return machine; }
    public boolean isPaused() { return paused; }
    public void setPaused(boolean v) {
        paused = v;
        if (v) { getNavigation().stop(); order.gone(); net.indcomplex.chips.FabCrew.gone(this); }
        else if (machine != null && level() instanceof ServerLevel sl && net.indcomplex.core.ChunkGate.has(sl, machine)
                && sl.getBlockEntity(machine) instanceof ProductionMachineBlockEntity pm) pm.allowOrders();
    }
    public BlockPos srcPos() { return src; }
    public BlockPos dstPos() { return dst; }

    private ProductionMachineBlockEntity machineBe() {
        if (machine == null || !(level() instanceof ServerLevel sl) || !net.indcomplex.core.ChunkGate.has(sl, machine)) return null;
        return sl.getBlockEntity(machine) instanceof ProductionMachineBlockEntity be ? be : null;
    }

    private BlockPos workSpot(ProductionMachineBlockEntity be) {
        MachineType t = be.machineType();
        Direction f = be.facing();
        return Multiblock.cell(be.getBlockPos(), f, t.w / 2, 0, -1);
    }

    @Override public void tick() {
        // just after a teleport a mob ticks before its chunk is there, and vanilla movement then waits for it: stand still until it is
        if (level() instanceof ServerLevel s && !(net.indcomplex.core.ChunkGate.hasBlock(s, Mth.floor(getX() - 1), Mth.floor(getZ() - 1))
                && net.indcomplex.core.ChunkGate.hasBlock(s, Mth.floor(getX() + 1), Mth.floor(getZ() - 1))
                && net.indcomplex.core.ChunkGate.hasBlock(s, Mth.floor(getX() - 1), Mth.floor(getZ() + 1))
                && net.indcomplex.core.ChunkGate.hasBlock(s, Mth.floor(getX() + 1), Mth.floor(getZ() + 1)))) return;
        super.tick();
        if (!level().isClientSide && isHired() && role().equals("miner")) { if (net.indcomplex.mining.OreApi.on()) discard(); return; }
        pathing.tick();
        if (level().isClientSide || !isHired() || !(level() instanceof ServerLevel sl)) return;
        if (tickCount % 20 == 10) {
            if (!paused && ((carriesForOrders() && !role().equals("loader"))
                    || (net.indcomplex.chips.FabRole.of(role()) != null && order.busy()))) order.carry(sl);
            return;
        }
        if (tickCount % 20 != 0) return;
        // Rescue hired workers wedged in glass panes/wall pillars/doorframes or stacked vertically on top of each other
        BlockPos bp = blockPosition();
        var atBlk = sl.getBlockState(bp).getBlock();
        var belowBlk = sl.getBlockState(bp.below()).getBlock();
        boolean inPillar = atBlk instanceof net.minecraft.world.level.block.WallBlock
                || atBlk instanceof net.minecraft.world.level.block.FenceBlock
                || atBlk instanceof net.minecraft.world.level.block.IronBarsBlock
                || belowBlk instanceof net.minecraft.world.level.block.WallBlock
                || belowBlk instanceof net.minecraft.world.level.block.FenceBlock
                || belowBlk instanceof net.minecraft.world.level.block.IronBarsBlock;
        boolean wedged = inPillar || !sl.noCollision(this, getBoundingBox().deflate(0.08));
        boolean floating = !onGround() && !isInWater() && Math.abs(getDeltaMovement().y) < 0.05;
        if (wedged || (floating && !sl.getEntitiesOfClass(IndustrialNpc.class, getBoundingBox().inflate(0.4, 1.2, 0.4), o -> o != this && o.isHired()).isEmpty())) {
            Unstuck.freeNear(this, 3);
        }
        if (tickCount % 40 == 0) entityData.set(WAITS, waits());
        net.indcomplex.prog3.Workers.tick(this, sl);
        if (net.indcomplex.chips.FabCrew.letGo(this)) return;
        if (machine != null) {
            if (!net.indcomplex.core.ChunkGate.has(sl, machine)) return;
            ProductionMachineBlockEntity be = machineBe();
            if (be == null) { quit("the machine is gone"); return; }
            pay(sl);
            if (isRemoved()) return;
            if (paused) { if (tickCount % 40 == 0) order.gone(); return; }
            if (tickCount % 40 == 0) { if (tickCount < gaveUpUntil) order.gone();   // it cannot get there, so it runs nothing from where it waits
                else { if (net.indcomplex.core.Lanes.on("robots")) order.operate(sl, be); else order.gone(); logistics(be); } }
            return;
        }
        pay(sl);
        if (isRemoved()) return;
        tellOwner(sl);
        BlockPos walk = workTarget();
        stillSecs = walk != null && blockPosition().equals(lastAt) && distanceToSqr(walk.getX() + 0.5, walk.getY(), walk.getZ() + 0.5) > 4 ? stillSecs + 1 : 0;
        lastAt = blockPosition();
        if (tickCount % 40 == 0 && net.indcomplex.chips.FabCrew.note(this)) return;
        if (paused) { order.gone(); net.indcomplex.chips.FabCrew.gone(this); return; }
        if (net.indcomplex.chips.FabRole.of(role()) != null && !net.indcomplex.chips.FabRole.porter(role())) {
            if (tickCount % 40 == 0) {
                net.indcomplex.chips.FabCrew.work(this, sl);
                if (!getMainHandItem().isEmpty() || order.fetches(sl)) order.carry(sl); else order.rest();   // 043 crew
            } else if (order.busy()) {
                order.carry(sl);
            }
            return;
        }
        if (carriesForOrders()) { if (tickCount % (role().equals("loader") ? 20 : 10) == 0) order.carry(sl); return; }
        switch (role()) {
            case "loader" -> { if (tickCount % 40 == 0 && routeByHand) loaderStep(sl); }
            case "hauler" -> { if (routeByHand) haulerStep(sl); }
            case "salesperson" -> { if (tickCount % 100 == 0) sellStep(sl); }
            default -> {}
        }
    }

    private String waits() {
        if (paused) return "Paused";
        if (!takesOrders()) return "";
        if (!stuck().isEmpty()) return cantReach;
        return machine != null || net.indcomplex.chips.FabRole.of(role()) == null ? order.brief() : net.indcomplex.chips.FabCrew.brief(this);
    }

    private void tellOwner(ServerLevel sl) {
        if (!oldRoute || owner == null) return;
        ServerPlayer p = sl.getServer().getPlayerList().getPlayer(owner);
        if (p == null || toldOn == p.connection) return;
        toldOn = p.connection;
        p.sendSystemMessage(Component.literal(npcName() + " stopped: this route may have been picked automatically. " + routeSteps()).withStyle(ChatFormatting.GOLD));
    }

    static IItemHandler handlerAt(ServerLevel sl, BlockPos p) {
        if (p == null || !net.indcomplex.core.ChunkGate.has(sl, p)) return null;
        IItemHandler h = sl.getCapability(Capabilities.ItemHandler.BLOCK, p, null);
        if (h == null) { BlockPos c = TaskClipboardItem.controllerAt(sl, p); if (c != null) h = sl.getCapability(Capabilities.ItemHandler.BLOCK, c, null); }
        return h;
    }

    private void loaderStep(ServerLevel sl) {
        IItemHandler a = handlerAt(sl, src), b = handlerAt(sl, dst);
        if (a == null || b == null) return;
        int budget = net.indcomplex.prog3.Workers.trip(this), full = budget;
        for (int i = 0; i < a.getSlots() && budget > 0; i++) {
            ItemStack st = a.extractItem(i, Math.min(budget, 64), true);
            if (st.isEmpty()) continue;
            ItemStack rem = ItemHandlerHelper.insertItemStacked(b, st.copy(), true);
            int can = st.getCount() - rem.getCount();
            if (can <= 0) continue;
            ItemStack got = a.extractItem(i, can, false);
            ItemStack left = ItemHandlerHelper.insertItemStacked(b, got, false);
            if (!left.isEmpty()) dropKept(sl, ItemHandlerHelper.insertItemStacked(a, left, false));
            budget -= can;
        }
        if (budget < full) net.indcomplex.prog3.Workers.moved(this);
    }

    private void haulerStep(ServerLevel sl) {
        ItemStack hand = getMainHandItem();
        if (hand.isEmpty()) {
            if (src == null || dst == null || !reaches(src)) return;
            IItemHandler a = handlerAt(sl, src), b = handlerAt(sl, dst);
            if (a == null || b == null) return;
            for (int i = 0; i < a.getSlots(); i++) {
                ItemStack st = a.extractItem(i, 64, true);
                if (st.isEmpty()) continue;
                int fit = st.getCount() - ItemHandlerHelper.insertItemStacked(b, st.copy(), true).getCount();
                if (fit <= 0) continue;
                from = src;
                setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, a.extractItem(i, fit, false));   // only what the other end takes
                break;
            }
        } else if (dst != null && reaches(dst)) {
            IItemHandler b = handlerAt(sl, dst);
            if (b == null) return;
            setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemHandlerHelper.insertItemStacked(b, hand.copy(), false));
        }
    }

    private boolean reaches(BlockPos p) { return distanceToSqr(p.getX() + 0.5, p.getY(), p.getZ() + 0.5) <= 25 || net.indcomplex.automation.Walker.arrived(this, p); }

    private void sellStep(ServerLevel sl) {
        IItemHandler a = handlerAt(sl, src);
        if (a == null || owner == null) return;
        ServerPlayer p = sl.getServer().getPlayerList().getPlayer(owner);
        if (p == null) return;
        long total = 0; int n = 0;
        int most = net.indcomplex.prog3.Workers.round(this);
        for (int i = 0; i < a.getSlots() && n < most; i++) {
            ItemStack st = a.extractItem(i, most - n, false);
            if (st.isEmpty()) continue;
            String sid = net.indcomplex.economy.Prices.idOf(st.getItem());
            long day = net.indcomplex.economy.Bank.day(sl.getServer()), baseP = net.indcomplex.economy.Prices.base(sid);
            double sat = baseP > 0 ? net.indcomplex.economy.Saturation.batchMult(sid, day, baseP, st.getCount()) : 1.0;
            if (baseP > 0) net.indcomplex.economy.Saturation.record(sid, day, st.getCount());
            total += Math.round(Math.min(Prices.sells(st), net.indcomplex.economy.PriceRules.cap(st, day)) * sat * st.getCount() * (100 - WorldConfig.SALES_CUT.get()) / 100.0);
            n += st.getCount();
        }
        net.indcomplex.prog3.Workers.sold(this, n);
        if (total > 0) {
            Hooks.deposit.deposit(p, total, "Sales by " + npcName());
            p.displayClientMessage(Component.literal(npcName() + " sold " + n + " items for $" + total + " (after the " + WorldConfig.SALES_CUT.get() + "% cut)."), true);
        }
    }

    BlockPos workTarget() {
        if (!isHired() || paused) return null;
        if (machine != null) { ProductionMachineBlockEntity be = machineBe(); return be == null ? null : workSpot(be); }
        if (carriesForOrders() || net.indcomplex.chips.FabCrew.station(this)) return order.walk();   // 043 crew: they fetch too, and are no longer pulled back to where they were hired
        BlockPos t = switch (role()) {
            case "hauler" -> !routeByHand ? null : getMainHandItem().isEmpty() ? src : dst;
            case "loader" -> !routeByHand ? null : src;
            case "salesperson" -> src;
            case "sorter" -> src != null ? src : home;
            default -> home;
        };
        return t == null ? null : standNear(t);
    }
    /** The nearest free cell beside the target (the whole machine, not its controller block). */
    public BlockPos standNear(BlockPos t) {
        int[] s = getPersistentData().getIntArray("FabSite");
        boolean hasSite = s.length == 4;
        BlockPos anchor = home != null && !home.equals(BlockPos.ZERO) ? home : blockPosition();
        var stands = net.indcomplex.automation.Walker.stands(level(), t);
        if (!stands.isEmpty()) {
            return stands.stream()
                    .min(java.util.Comparator.<BlockPos, Boolean>comparing(q -> hasSite && !(q.getX() >= s[0] && q.getX() <= s[2] && q.getZ() >= s[1] && q.getZ() <= s[3]))
                            .thenComparingDouble(q -> q.distSqr(anchor)))
                    .orElse(stands.get(0));
        }
        BlockPos up = t.above();
        if (level().getBlockState(up).getCollisionShape(level(), up).isEmpty()
                && level().getBlockState(up.above()).getCollisionShape(level(), up.above()).isEmpty()) {
            return up;
        }
        return blockPosition();
    }

    private void pay(ServerLevel sl) {
        long day = net.indcomplex.core.Days.of(sl);
        if (role().equals("sorter")) {
            if (!net.indcomplex.estate.Sorters.listed(this)) { quit("there is no plot left to sort"); return; }
            if (!net.indcomplex.estate.Estate.on()) { lastPayDay = day; owedDays = 0; return; }   // does no work, costs nothing
        }
        if (net.indcomplex.chips.FabRole.of(role()) != null && !net.indcomplex.chips.FabCrew.on()) { lastPayDay = day; owedDays = 0; return; }
        if (lastPayDay < 0) lastPayDay = day;
        // Days a worker's chunk was unloaded cost at most 1 day so returning after time away never drains wages and despawns your crew
        if (day > lastPayDay) { owedDays += 1; lastPayDay = day; }
        if (owedDays <= 0) return;
        ServerPlayer p = owner == null ? null : sl.getServer().getPlayerList().getPlayer(owner);
        if (p == null) return;
        if (net.indcomplex.chips.FabRole.of(role()) != null && !net.indcomplex.chips.FabCrew.hasMachine(this)) { owedDays = 0; return; }
        if (net.indcomplex.hq.my.Payer.lost(sl.getServer(), this)) { quit("you have no right to the land they were hired for any more"); return; }
        long amount = (long) owedDays * wage();
        String from = net.indcomplex.hq.my.Payer.wageAccount(sl.getServer(), this);
        java.util.function.Supplier<Boolean> pay = () -> Hooks.charge.charge(p, amount, "Wages: " + npcName());
        if (from == null ? pay.get() : net.indcomplex.manage.Crew.as(p, from, pay)) {
            owedDays = 0;
        } else {
            p.sendSystemMessage(Component.literal(npcName() + " quit: " + (from != null && from.startsWith("b:") ? "the company" : "you") + " couldn't pay $" + amount + " in wages."));
            discard();
        }
    }
    void quitPublic(String why) { quit(why); }
    private void quit(String why) {
        if (owner != null && level() instanceof ServerLevel sl) {
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(owner);
            if (p != null) p.sendSystemMessage(Component.literal(npcName() + " quit: " + why + "."));
        }
        discard();
    }

    private static boolean holds(IItemHandler h, net.minecraft.world.item.Item item) {
        for (int i = 0; i < h.getSlots(); i++) if (h.getStackInSlot(i).is(item)) return true;
        return false;
    }

    private void logistics(ProductionMachineBlockEntity be) {
        if (be.held()) return;   // a robot is working an order on it
        Level lvl = level();
        var job = be.moved() ? null : be.job();
        for (BlockPos n : Multiblock.neighbors(be.getBlockPos(), be.facing(), be.machineType())) {
            if (lvl.getBlockEntity(n) instanceof MachinePartBlockEntity || n.equals(be.getBlockPos())
                    || lvl instanceof ServerLevel s && owner != null && !net.indcomplex.orders.Sites.mayUse(s, owner, n)) continue;
            IItemHandler h = lvl.getCapability(Capabilities.ItemHandler.BLOCK, n, null);
            if (h == null) continue;
            if (role().equals("machinist") && be.indicated() == 0 && net.indcomplex.core.Lanes.on("tools") && net.indcomplex.metrology.Metrology.fits(be)
                    && holds(h, net.indcomplex.metrology.Metrology.INDICATOR.get()) && holds(h, net.indcomplex.metrology.Metrology.BASE.get())) be.setIndicated(1);
            // finished parts out
            for (int i = ProductionMachineBlockEntity.OUT0; i < ProductionMachineBlockEntity.OUT0 + ProductionMachineBlockEntity.OUT_N; i++) {
                ItemStack s = be.inv.getStackInSlot(i);
                if (s.isEmpty()) continue;
                ItemStack rem = ItemHandlerHelper.insertItemStacked(h, s.copy(), false);
                be.inv.setStackInSlot(i, rem);
            }
            if (job == null) continue;
            // stock in: one full set of everything first, then up to 8
            be.stockFrom(job, h, 8);
            // cutting insert
            int need = job.insertLevel();
            if (need > 0 && be.inv.getStackInSlot(ProductionMachineBlockEntity.INSERT).isEmpty()) {
                for (int s = 0; s < h.getSlots(); s++) {
                    ItemStack st = h.getStackInSlot(s);
                    if (st.getItem() instanceof MachineItems.InsertItem it && it.level >= need) {
                        ItemStack got = h.extractItem(s, 1, false);
                        if (!got.isEmpty()) { be.inv.setStackInSlot(ProductionMachineBlockEntity.INSERT, got); break; }
                    }
                }
            }
        }
        // keep it running on repeat
        if (job != null || be.isLab()) {
            if ((be.data.get(2) & 4) == 0) be.toggleRepeat();
            if (!be.running() && !be.offForOrders()) be.toggleRunning();
        }
    }

    // ---------------------------------------------------------------- goals
    static final class StayHome extends Goal {
        private final IndustrialNpc npc; private int cooldown;
        StayHome(IndustrialNpc n) { npc = n; setFlags(EnumSet.of(Flag.MOVE)); }
        @Override public boolean canUse() {
            if (npc.isHired() || npc.home == null || npc.mineShow()) return false;
            if (--cooldown > 0) return false;
            cooldown = 60 + npc.random.nextInt(140);
            if (net.indcomplex.routines.Routine.industrial(npc)) return false;
            return true;
        }
        @Override public boolean canContinueToUse() { return !npc.getNavigation().isDone(); }
        @Override public void start() {
            // a seller stays behind the counter: with a stroll of 4 they stood on counters and in the market aisle
            double r = npc.role().equals("merchant") ? 0 : npc.role().equals("guard") || npc.role().equals("soldier") ? 2.5 : 4;
            double far = Math.sqrt(npc.distanceToSqr(npc.home.getX() + 0.5, npc.home.getY(), npc.home.getZ() + 0.5));
            double tx = npc.home.getX() + 0.5 + (npc.random.nextDouble() * 2 - 1) * r, tz = npc.home.getZ() + 0.5 + (npc.random.nextDouble() * 2 - 1) * r;
            if (far > 8) { tx = npc.home.getX() + 0.5; tz = npc.home.getZ() + 0.5; }
            npc.getNavigation().moveTo(tx, npc.home.getY(), tz, 0.8);
        }
    }

    /** Hired worker: walk to the work spot; machinists swing an arm while the machine runs. */
    static final class GoWork extends Goal {
        private final IndustrialNpc npc; private int swingTimer;
        GoWork(IndustrialNpc n) { npc = n; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        private BlockPos goal; private double best; private int since, tries;
        @Override public boolean canUse() { return npc.tickCount >= npc.gaveUpUntil && npc.workTarget() != null; }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public void start() { best = 1e9; since = npc.tickCount; }
        @Override public void tick() {
            BlockPos spot = npc.workTarget();
            if (spot == null) return;
            BlockPos block = npc.workBlock();
            if (block != null && !block.equals(goal)) { goal = block; tries = 0; best = 1e9; since = npc.tickCount; }
            if (tries > 0 && block != null && net.indcomplex.core.Lanes.on("robots")) {   // another side
                var sides = net.indcomplex.automation.Walker.stands(npc.level(), block);
                if (!sides.isEmpty()) spot = sides.get(tries * sides.size() / 3 % sides.size());
            }
            double d = npc.distanceToSqr(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
            if (d > 2.0 && (block == null || !npc.reaches(block))) {
                if (Math.sqrt(d) < best - 0.5) { best = Math.sqrt(d); since = npc.tickCount; }
                else if (block != null && npc.tickCount - since > 200 && net.indcomplex.core.Lanes.on("robots")) {
                    since = npc.tickCount; best = 1e9; npc.getNavigation().stop();
                    if (++tries >= 3) { tries = 0; npc.giveUp(block); return; }
                }
            } else { best = 1e9; since = npc.tickCount; if (d <= 2.0) tries = 0; }
            if (d > 2.0) {
                if (npc.getNavigation().isDone() && !npc.carriesForOrders()) {
                    var p = npc.getNavigation().createPath(spot, 0);
                    if (p != null && p.canReach()) npc.getNavigation().moveTo(p, 1.0);
                }
            } else if (!(npc.carriesForOrders() || net.indcomplex.chips.FabCrew.station(npc))) {
                npc.getNavigation().stop();
                ProductionMachineBlockEntity be = npc.machineBe();
                if (be == null) return;
                MachineType t = be.machineType();
                BlockPos mid = Multiblock.cell(be.getBlockPos(), be.facing(), t.w / 2, 1, 0);
                npc.getLookControl().setLookAt(mid.getX() + 0.5, mid.getY() + 0.5, mid.getZ() + 0.5);
                if (be.animActive() && --swingTimer <= 0) { npc.swing(InteractionHand.MAIN_HAND); swingTimer = 12 + npc.random.nextInt(8); }
            }
        }
    }
}
