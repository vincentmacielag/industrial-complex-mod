/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.machine;

import net.indcomplex.core.ModSounds;
import net.indcomplex.material.Metal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.List;

/** Lathes, mills, laser cutter, assembly bay: pick a job, load stock, run. */
public class ProductionMachineBlockEntity extends MultiblockBlockEntity implements MenuProvider, KeepsMaterial {
    public static final int INSERT = 6, UP0 = 7, UP_N = 3, OUT0 = 10, OUT_N = 6, MORE0 = 16, SLOTS = 22;
    public static boolean isStock(int s) { return s >= 0 && s < INSERT || s >= MORE0 && s < SLOTS; }
    public static boolean isOutput(int s) { return s >= OUT0 && s < OUT0 + OUT_N; }
    public static final int[] STOCK = java.util.stream.IntStream.range(0, SLOTS).filter(ProductionMachineBlockEntity::isStock).toArray();
    public enum Status { IDLE, WORKING, NO_INPUT, NO_INSERT, INSERT_TOO_WEAK, OUTPUT_FULL, NO_JOB, TOO_BIG, NEED_LICENSE, LOT_TOO_SMALL, MOVED, NO_POWER, SWITCHED_OFF, NOT_CLEAN, DAMAGED;   // saved by number: only add at the end
        public String text() { return switch (this) {
            case IDLE -> "Idle"; case WORKING -> "Running"; case NO_INPUT -> "Waiting for stock";
            case NO_INSERT -> "Needs a cutting insert"; case INSERT_TOO_WEAK -> "Insert too weak for this metal";
            case OUTPUT_FULL -> "Output full"; case NO_JOB -> "Pick a part"; case TOO_BIG -> "Part too big for this machine"; case NEED_LICENSE -> "Needs a manufacturing license for this nation"; case LOT_TOO_SMALL -> "Lot too small: needs a bigger industrial lot"; case MOVED -> "This part moved to another machine"; case NO_POWER -> "No power"; case SWITCHED_OFF -> "Switched off on this server"; case NOT_CLEAN -> "Not a clean zone: needs a roof and a GMP Air Unit within 12 blocks"; case DAMAGED -> "Damaged: repair it in the War Room"; }; } }

    public final ItemStackHandler inv = new ItemStackHandler(SLOTS) {
        @Override protected void onContentsChanged(int slot) { setChanged(); if (isStock(slot) || slot >= UP0 && slot < OUT0) dirtySync = true; }
        @Override public boolean isItemValid(int slot, ItemStack stack) {
            if (slot == INSERT) return stack.getItem() instanceof MachineItems.InsertItem;
            if (slot >= UP0 && slot < UP0 + UP_N) return stack.getItem() instanceof MachineItems.UpgradeItem;
            return isStock(slot); // outputs are machine-filled only
        }
    };

    private String jobId = "";
    private boolean running, repeat = true, inProcess;
    private float progress; // ticks done
    private int total = 1;
    private Status status = Status.IDLE;
    private boolean dirtySync;

    private String brandId = "";
    public net.indcomplex.machine.brand.Brand brand() { return net.indcomplex.machine.brand.Brand.of(brandId); }
    public void setBrand(String id) { brandId = id == null ? "" : id; sync(); }
    private String buildSpec = "";
    public String build() { return buildSpec; }
    public void setBuild(String s) { buildSpec = s == null ? "" : s; sync(); }
    @Override protected void applyImplicitComponents(DataComponentInput in) {
        super.applyImplicitComponents(in);
        brandId = in.getOrDefault(net.indcomplex.machine.brand.Brands.BRAND.get(), "");
        buildSpec = in.getOrDefault(net.indcomplex.plants.Plants.BUILD.get(), "");
    }
    @Override protected void collectImplicitComponents(net.minecraft.core.component.DataComponentMap.Builder b) {
        super.collectImplicitComponents(b);
        if (!brandId.isEmpty()) b.set(net.indcomplex.machine.brand.Brands.BRAND.get(), brandId);
        if (!buildSpec.isEmpty()) b.set(net.indcomplex.plants.Plants.BUILD.get(), buildSpec);
    }
    public float brandPower() { return brand().power; }

    public ProductionMachineBlockEntity(BlockPos pos, BlockState state) { super(Machines.PRODUCTION_BE.get(), pos, state); }

    public Job job() { if (jobId.isEmpty()) return null; Job j = Jobs.get(jobId); return j != null ? j : Jobs.retired(jobId); }
    public boolean moved() { return !isLab() && SpecialJobs.moved(machineType(), job()); }
    public List<Job> jobs() { return Jobs.forMachine(machineType()); }
    public boolean running() { return running; }
    public Status status() { return status; }

    // ---------- upgrades ----------
    public boolean has(MachineItems.Upgrade u) {
        for (int i = UP0; i < UP0 + UP_N; i++)
            if (inv.getStackInSlot(i).getItem() instanceof MachineItems.UpgradeItem up && up.upgrade == u) return true;
        return false;
    }
    public float speedMult() {
        float s = 1f;
        if (has(MachineItems.Upgrade.SPINDLE_1)) s = 1.5f;
        if (has(MachineItems.Upgrade.SPINDLE_2)) s = 2f;
        if (has(MachineItems.Upgrade.SPINDLE_3)) s = 3f;
        Job jb = job();
        float bs = jb == null ? brand().speed : brand().speedFor(jb.metal(), net.indcomplex.machine.brand.Sizing.of(jb));
        bs *= net.indcomplex.plants.Build.speed(buildSpec) * net.indcomplex.plants.Services.boost(this);
        return (float) (s * machineType().speed * bs * net.indcomplex.machine.brand.Sizing.speedMult(machineType(), jb) * net.indcomplex.core.Config.machineSpeed()) * powerBonus() * net.indcomplex.aero.AeroBoost.crew(this)
                * net.indcomplex.goods.Goods.speed(this)
                * Math.min(1.5f, net.indcomplex.progress.Research.speed(this) * net.indcomplex.prog3.Skills.boost(this));
    }
    public boolean powered;
    private long powerAt = -1000;
    public float powerBonus() {
        Level lv = level;
        if (lv != null && !lv.isClientSide && lv.getGameTime() - powerAt > 100) {
            powerAt = lv.getGameTime();
            boolean p = net.indcomplex.power.PowerGrid.machineBonus(lv, worldPosition) > 1f;
            if (p != powered) { powered = p; dirtySync = true; }
        }
        return powered ? 1.10f : 1f;
    }

    // ---------- menu actions ----------
    public void selectJob(int index) {
        List<Job> list = jobs();
        if (index < 0 || index >= list.size() || inProcess) return;
        jobId = list.get(index).id();
        status = running ? Status.WORKING : Status.IDLE;
        indicated();
        sync();
    }
    public boolean isLab() { return machineType() == MachineType.QUALITY_LAB; }

    public void toggleRunning() {
        running = !running;
        if (running && job() == null && !isLab()) { running = false; status = Status.NO_JOB; }
        else if (running && !inProcess && moved()) { running = false; status = Status.MOVED; }
        else status = running ? Status.WORKING : Status.IDLE;
        if (!running) hand = 0;
        sync();
    }
    public void toggleRepeat() { repeat = !repeat; setChanged(); }

    public int partsMade, lastGrade = -1, cyclesLeft = -1;
    private long savedAt;
    private int trueLevel, cycleTrue;
    private long truePos, setupUntil;
    private String trueJob = "";
    /** It holds until the job changes or the machine is moved. */
    public int indicated() {
        if (trueLevel == 0 || truePos != worldPosition.asLong()) return 0;
        if (trueJob.isEmpty()) trueJob = jobId;
        else if (!trueJob.equals(jobId)) trueLevel = 0;
        return trueLevel;
    }
    public void setIndicated(int level) {
        if (level <= indicated()) return;
        trueLevel = level; truePos = worldPosition.asLong(); trueJob = jobId; sync();
    }
    public void holdForSetup() { if (level != null) setupUntil = level.getGameTime() + 30; }
    public boolean inProcess() { return inProcess; }
    /** A robot working an order holds the machine: the automation module keeps its hands off. Renewed while it works, never saved. */
    private long heldUntil;
    public void hold() { if (level != null) heldUntil = level.getGameTime() + 100; }
    public void unhold() { heldUntil = 0; }
    /** 043 crew: why the worker at this machine waits, for the machine screen. */
    private String crewNote = "";
    public String crewNote() { return crewNote; }
    private long noteAt;
    public void crewNote(String s) { if (level != null) noteAt = level.getGameTime(); if (!s.equals(crewNote)) { crewNote = s; sync(); } }
    public boolean held() { return level != null && level.getGameTime() < heldUntil; }
    public String jobId() { return jobId; }
    private int hand;
    public void startedByPlayer() { hand = 1; offOrders = false; setChanged(); }
    /** A player stopped a run a worker or a robot had started: no more orders here until they start something or resume. */
    public static final String STOPPED_TEXT = "You stopped this machine. Resume me to work on orders again.";
    private boolean offOrders;
    public boolean offForOrders() { return offOrders; }
    /** Call before the stop. operated = a hired operator stands here; a robot working it holds it. */
    public void stoppedByPlayer(boolean operated) { if ((operated || held()) && running && hand != 1) { offOrders = true; setChanged(); } }
    public void allowOrders() { if (offOrders) { offOrders = false; setChanged(); } }
    public boolean playersRun(boolean attended) { return (running || inProcess) && (hand == 1 || hand == 2 && !attended); }
    /** The part in work is finished, nothing new starts. */
    public void endAfterCycle() {
        if (inProcess) cyclesLeft = 1; else { running = false; cyclesLeft = -1; status = Status.IDLE; }
        hand = 0;
        sync();
    }
    /** Puts back the part that was picked before an order used the machine. False while a part is in work. */
    public boolean restorePick(String job) {
        if (inProcess) return false;
        jobId = job; running = false; cyclesLeft = -1; status = Status.IDLE; hand = 0;
        sync();
        return true;
    }
    /** Sets of ingredients one cycle takes at most, and how many are in the machine's work right now. */
    public int setsPerCycle() { return Math.max(1, brand().batchFor(machineType().batch)); }
    public int batchNow() { return !inProcess ? 0 : isLab() ? inspecting.getCount() : batch; }
    /** The stack a Quality Lab is measuring right now: not in the slots, and it must come out if the lab is broken. */
    public ItemStack inspecting() { return inspecting; }
    public int totalTicks() { return total; }
    public float progressTicks() { return progress; }
    public boolean isRepeat() { return repeat; }
    /** Start `cycles` cycles (-1 = until stopped) of this job. Refused mid-cycle unless it is the same job (that just resumes). */
    public boolean remoteRun(String id, int cycles) {
        Job j = Jobs.get(id);
        if (j == null || !(jobs().contains(j) || isLab() && id.startsWith(Jobs.INSPECT))) return false;
        if (inProcess && !id.equals(jobId)) return false;
        jobId = id; cyclesLeft = cycles; repeat = true; running = true; status = Status.WORKING; hand = 0; indicated(); sync();
        return true;
    }
    public void devFinish() { if (inProcess) progress = Math.max(progress, total - 1); }
    public void remoteStop() { running = false; cyclesLeft = -1; status = Status.IDLE; hand = 0; sync(); }

    // ---------- ticking ----------
    public static void serverTick(Level level, BlockPos pos, BlockState state, ProductionMachineBlockEntity be) { be.tickServer(); }
    public static void clientTick(Level level, BlockPos pos, BlockState state, ProductionMachineBlockEntity be) {
        be.clientTicks++;
        if (be.status == Status.DAMAGED) return;
        if (be.inProcess && be.running) {
            be.progress = Math.min(be.total, be.progress + be.clientSpeed);
            net.indcomplex.client.machine.MachineEffects.clientTick(be);
        }
    }
    private float clientSpeed = 1f;

    private void tickServer() {
        Level lvl = level;
        if (lvl == null) return;
        if (dirtySync && lvl.getGameTime() % 5 == 0) { dirtySync = false; sync(); }
        if (!crewNote.isEmpty() && Math.abs(lvl.getGameTime() - noteAt) > 200) crewNote("");
        if (lvl instanceof net.minecraft.server.level.ServerLevel sl && net.indcomplex.war.ThreatHooks.damaged.at(sl, worldPosition)) {
            savedAt = 0;
            if (status != Status.DAMAGED) { status = Status.DAMAGED; sync(); }
            net.indcomplex.shop.ShopRegistry.touch(this);
            return;
        }
        if (status == Status.DAMAGED) { status = running ? Status.WORKING : Status.IDLE; sync(); }
        if (savedAt > 0) {
            long el = lvl.getGameTime() - savedAt; savedAt = 0;
            if (running && inProcess && el > 0 && machineType().tier >= 3) progress = Math.min(total, progress + Math.min(el, 24000));
        }
        net.indcomplex.shop.ShopRegistry.touch(this);
        if (machineType().kind == MachineType.Kind.PHARMALAB && !net.indcomplex.pharmalab.PharmaLab.on()) { if (status != Status.SWITCHED_OFF) { status = Status.SWITCHED_OFF; sync(); } return; }
        if (status == Status.SWITCHED_OFF && machineType().kind == MachineType.Kind.PHARMALAB) { status = running ? Status.WORKING : Status.IDLE; sync(); }
        if (!held() && (has(MachineItems.Upgrade.AUTOMATION) || machineType().builtInFeed()) && lvl.getGameTime() % 20 == (worldPosition.hashCode() & 15)) automation();
        if (!waiting.isEmpty()) {
            for (int i = 0; i < waiting.size(); i++) {
                ItemStack rest = putOutput(waiting.get(i), false);
                if (rest.getCount() != waiting.get(i).getCount()) { waiting.set(i, rest); setChanged(); }
            }
            waiting.removeIf(ItemStack::isEmpty);
            if (!waiting.isEmpty()) { if (status != Status.OUTPUT_FULL) { status = Status.OUTPUT_FULL; sync(); } return; }
            status = running ? Status.WORKING : Status.IDLE; sync();
        }
        if (!inProcess && moved()) {
            // 043 defense_industry: old-world machine with an open pre-update order switches once to its _old job
            String legacy = net.indcomplex.defense.industry.DefenseJobs.legacyIdFor(jobId);
            if (legacy != null && lvl.getServer() != null && net.indcomplex.defense.industry.DefenseJobs.hasOpenLegacyOrder(lvl.getServer(), jobId)) {
                jobId = legacy; setChanged();
            } else {
                if (running || status != Status.MOVED) { running = false; cyclesLeft = -1; status = Status.MOVED; sync(); } return;
            }
        }
        if (!running) return;
        if (lvl.getGameTime() < setupUntil) return;
        if (isLab()) { tickInspect(); return; }
        Job job = job();
        if (job == null) { running = false; status = Status.NO_JOB; sync(); return; }
        if (!inProcess) {
            Status why = canStart(job);
            if (why != Status.WORKING) { if (status != why) { status = why; sync(); } return; }
            batch = batchSize(job);
            consumeInputs(job, batch);
            cycleTrue = net.indcomplex.core.Lanes.on("tools") ? indicated() : 0;
            inProcess = true; progress = 0;
            total = Math.max(10, Math.round(job.ticks() / speedMult()));
            status = Status.WORKING;
            sync();
            return;
        }
        if (machineType().kind == MachineType.Kind.SATELLITE) {   // 043: without power it waits where it is
            if (status != Status.WORKING && lvl.getGameTime() % 20 != 0 && status != Status.OUTPUT_FULL) return;
            if (lvl.getGameTime() % 20 == 0) {
                Status sat = net.indcomplex.satellite.Satellites.held(level, worldPosition, machineType());
                if (sat != null) { if (status != sat) { status = sat; sync(); } return; }
                if (status == Status.NO_POWER || status == Status.SWITCHED_OFF) { status = Status.WORKING; sync(); }
            }
        }
        progress += 1;
        if (progress >= total) {
            progress = total;
            // empty outputs: always finish (an old save's batch or a brand change may never fit)
            if (!outputsEmpty() && !fitsCycle(job, batch)) { if (status != Status.OUTPUT_FULL) { status = Status.OUTPUT_FULL; sync(); } return; }
            status = Status.WORKING;
            finish(job);
        }
        else if (lvl.getGameTime() % 10 == 0) setChanged();
    }

    private ItemStack inspecting = ItemStack.EMPTY;

    /** CMM Quality Lab: measures a stack of graded parts and stamps them inspected (reveals A/B/C). */
    private void tickInspect() {
        if (!inProcess) {
            Job asked = hand == 0 && jobId.startsWith(Jobs.INSPECT) ? Jobs.get(jobId) : null;
            for (int i : STOCK) {
                ItemStack s = inv.getStackInSlot(i);
                if (s.isEmpty() || asked != null && !s.is(asked.output().get()) || !toInspect(s) || net.indcomplex.economy.FabMade.made(s)) continue;
                ItemStack out = s.copy(); out.set(Machines.INSPECTED.get(), true);
                if (!fitsOutput(out)) { if (status != Status.OUTPUT_FULL) { status = Status.OUTPUT_FULL; sync(); } return; }
                inspecting = inv.extractItem(i, s.getCount(), false);
                inProcess = true; progress = 0;
                total = Math.max(10, Math.round((30 + 8 * inspecting.getCount()) / speedMult()));
                status = Status.WORKING; sync();
                return;
            }
            if (status != Status.NO_INPUT) { status = Status.NO_INPUT; sync(); }
            return;
        }
        if (++progress >= total) {
            ItemStack out = inspecting.copy(); out.set(Machines.INSPECTED.get(), true);
            if (out.get(Machines.GRADE.get()) != null) net.indcomplex.progress.Feed.inspected(this, out);   // 0421: a wafer without a grade counts for no certificate
            keep(putOutput(out, false));
            inspecting = ItemStack.EMPTY; inProcess = false; progress = 0;
            partsMade += out.getCount();
            if (hand == 0 && cyclesLeft > 0 && --cyclesLeft == 0) { cyclesLeft = -1; running = false; status = Status.IDLE; }
            level.playSound(null, worldPosition, ModSounds.MACHINE_DONE.get(), SoundSource.BLOCKS, 0.6f, 1.3f);
            if (!repeat) { running = false; status = Status.IDLE; }
            sync();
        }
    }

    private int batch = 1;
    /** Exactly what the cycle in work took out of the stock slots, so a broken machine gives it back. */
    private final java.util.List<ItemStack> used = new java.util.ArrayList<>();
    private int cycleNo;

    /** How many parts this cycle: up to the machine's batch size, limited by cyclesLeft, stock and output room. */
    private int batchSize(Job job) {
        int n = brand().batchFor(machineType().batch);
        if (machineType().batch < 2 && brand().batch > 1f && cycleNo % 3 == 2) n = 2;
        if (cyclesLeft > 0) n = Math.min(n, cyclesLeft);
        for (Job.Input in : job.inputs()) n = Math.min(n, count(in) / in.count());
        while (n > 1 && !fitsCycle(job, n)) n--;
        return Math.max(1, n);
    }

    private Status canStart(Job job) {
        if (!net.indcomplex.machine.brand.Sizing.fits(machineType(), job)) return Status.TOO_BIG;
        if (!net.indcomplex.licensing.Gate.allowed(this, job)) return Status.NEED_LICENSE;   // licensing: guns, gun parts, ammo
        if (net.indcomplex.aero.AeroGate.blocked(this)) return Status.LOT_TOO_SMALL;
        for (Job.Input in : job.inputs()) if (count(in) < in.count()) return Status.NO_INPUT;
        int need = job.insertLevel();
        if (need > 0) {
            ItemStack ins = inv.getStackInSlot(INSERT);
            if (!(ins.getItem() instanceof MachineItems.InsertItem it)) return Status.NO_INSERT;
            if (it.level < need) return Status.INSERT_TOO_WEAK;
        }
        if (net.indcomplex.pharmalab.CleanZone.blocked(this)) return Status.NOT_CLEAN;
        Status fab = net.indcomplex.chips.Chips.held(level, worldPosition, machineType()); if (fab != null) return fab;
        if (PlateMill.off(machineType())) return Status.SWITCHED_OFF;
        Status sat = net.indcomplex.satellite.Satellites.held(level, worldPosition, machineType()); if (sat != null) return sat;
        if (net.indcomplex.chips.FabLane.held(job.id())) return Status.SWITCHED_OFF;
        if (net.indcomplex.clients.avionics.Avionics.held(job.id())) return Status.SWITCHED_OFF;
        Status tech = net.indcomplex.tech.factory.TechFactory.held(machineType(), job.id()); if (tech != null) return tech;
        if (net.indcomplex.datacenter.DataCenter.held(job.id())) return Status.SWITCHED_OFF;
        if (net.indcomplex.goods.Goods.held(job.id())) return Status.SWITCHED_OFF;
        // 043 defense_industry: legacy _old compatibility jobs only run while a pre-update order is open
        if (!net.indcomplex.defense.industry.DefenseJobs.legacyAllowed(this, job)) return Status.SWITCHED_OFF;
        if (!fitsCycle(job, 1)) return Status.OUTPUT_FULL;
        return Status.WORKING;
    }

    public int count(Job.Input in) {
        int n = 0;
        for (int i : STOCK) { ItemStack s = inv.getStackInSlot(i); if (in.ingredient().test(s) && (!isLab() || wantsStock(s))) n += s.getCount(); }
        return n;
    }
    private void consumeInputs(Job job, int times) {
        used.clear();
        ItemStack[] was = new ItemStack[STOCK.length];
        for (int k = 0; k < STOCK.length; k++) was[k] = inv.getStackInSlot(STOCK[k]).copy();
        for (Job.Input in : job.inputs()) {
            int left = in.count() * times;
            for (int i : STOCK) {
                if (left <= 0) break;
                ItemStack s = inv.getStackInSlot(i);
                if (in.ingredient().test(s)) { int take = Math.min(left, s.getCount()); inv.extractItem(i, take, false); left -= take; }
            }
        }
        for (int k = 0; k < STOCK.length; k++) {
            int n = was[k].getCount() - inv.getStackInSlot(STOCK[k]).getCount();
            if (n > 0) used.add(was[k].copyWithCount(n));
        }
    }
    private boolean fitsOutput(ItemStack stack) { return putOutput(stack, true).isEmpty(); }
    private boolean outputsEmpty() {
        for (int i = OUT0; i < OUT0 + OUT_N; i++) if (!inv.getStackInSlot(i).isEmpty()) return false;
        return true;
    }
    private boolean fitsCycle(Job job, int n) {
        if (n <= 1 && outputsEmpty()) return true;
        ItemStack out = job.result().copyWithCount(job.outCount() * n);
        cleanRoomMark(job, out);
        ownChips(job, out);
        net.indcomplex.defense.industry.DefenseOrigin.stampMade(this, job, out);
        if (!job.graded()) return fitsOutput(out);
        for (int g = 0; g < 3; g++) { ItemStack o = out.copy(); o.set(Machines.GRADE.get(), g); if (!fitsOutput(o)) return false; }
        return true;
    }
    private static void cleanRoomMark(Job job, ItemStack out) {
        net.indcomplex.pharmalab.PharmaLab.mark(job, out);
        if (net.indcomplex.economy.PharmaOrders.medicine(job.id())) out.set(Machines.GRADE.get(), net.indcomplex.economy.PharmaOrders.MADE);
        net.indcomplex.economy.FabMade.mark(job, out);
        ListPaid.stamp(out);   // a spindle made now is worth today's list price
    }
    private boolean fromOwnChips(Job job) {
        return net.indcomplex.clients.Clients.on() && !net.indcomplex.economy.FabMade.job(job) && net.indcomplex.clients.ClientMath.ownFrom(used);
    }
    private void ownChips(Job job, ItemStack out) { if (fromOwnChips(job)) out.set(net.indcomplex.clients.Clients.OWN_CHIPS.get(), true); }
    // insertItem refuses output slots via isItemValid, so outputs go through this:
    private ItemStack putOutput(ItemStack stack, boolean simulate) {
        ItemStack rem = stack.copy();
        for (int i = OUT0; i < OUT0 + OUT_N && !rem.isEmpty(); i++) {
            ItemStack cur = inv.getStackInSlot(i);
            if (cur.isEmpty()) {
                int mv = Math.min(rem.getCount(), Math.min(rem.getMaxStackSize(), 64));
                if (!simulate) inv.setStackInSlot(i, rem.copyWithCount(mv));
                rem.shrink(mv);
            } else if (ItemStack.isSameItemSameComponents(cur, rem)) {
                int space = Math.min(cur.getMaxStackSize(), 64) - cur.getCount();
                int mv = Math.min(space, rem.getCount());
                if (mv > 0) { if (!simulate) { ItemStack n = cur.copy(); n.grow(mv); inv.setStackInSlot(i, n); } rem.shrink(mv); }
            }
        }
        return rem;
    }

    /** Finished parts the output slots had no room for: they stay in the machine (saved with it), never on the floor. */
    private final java.util.List<ItemStack> waiting = new java.util.ArrayList<>();
    private void keep(ItemStack over) {
        while (!over.isEmpty()) waiting.add(over.split(over.getMaxStackSize()));
        setChanged();
    }
    public java.util.List<ItemStack> waitingParts() { return waiting; }
    /** Everything the machine holds, the material of the cycle in work included. It is empty afterwards: a second call gives nothing. */
    public java.util.List<ItemStack> takeContents() {
        boolean taken = !used.isEmpty() || !inspecting.isEmpty();   // a save from before the list keeps its cycle
        java.util.List<ItemStack> all = new java.util.ArrayList<>(used);
        for (int i = 0; i < inv.getSlots(); i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (!s.isEmpty()) { all.add(s); inv.setStackInSlot(i, ItemStack.EMPTY); }
        }
        if (!inspecting.isEmpty()) all.add(inspecting);
        all.addAll(waiting); waiting.clear();   // parts the output slots had no room for
        used.clear(); inspecting = ItemStack.EMPTY;
        if (taken) { inProcess = false; progress = 0; }
        return all;
    }

    private void finish(Job job) {
        boolean own = fromOwnChips(job);
        used.clear();   // the material is in the part now, before any output exists
        // one setup per cycle, so the whole batch shares a grade (and stacks)
        ItemStack out = job.result().copyWithCount(job.outCount() * batch);
        if (job.graded()) out.set(Machines.GRADE.get(), rollGrade());
        cleanRoomMark(job, out);
        if (own) out.set(net.indcomplex.clients.Clients.OWN_CHIPS.get(), true);
        net.indcomplex.defense.industry.DefenseOrigin.stampMade(this, job, out);
        net.indcomplex.pharmalab.PharmaLab.finished(this, job, out);
        net.indcomplex.progress.Feed.partMade(this, out);
        net.indcomplex.prog3.Skills.better(this, job, out);
        net.indcomplex.prog3.Skills.made(this, job);
        ItemStack over = putOutput(out, false);
        keep(over);
        partsMade += out.getCount(); lastGrade = job.graded() ? out.get(Machines.GRADE.get()) : -1;
        if (cyclesLeft > 0 && (cyclesLeft = Math.max(0, cyclesLeft - batch)) == 0) { cyclesLeft = -1; running = false; status = Status.IDLE; }
        batch = 1;
        cycleNo++;
        net.indcomplex.goods.Goods.wear(this);
        // insert wear
        if (job.insertLevel() > 0) {
            ItemStack ins = inv.getStackInSlot(INSERT);
            boolean coolant = has(MachineItems.Upgrade.COOLANT);
            if (!ins.isEmpty() && level.random.nextDouble() < net.indcomplex.core.Config.insertWear() * brand().wearFor(job.metal()) * (cycleTrue >= 1 ? 0.7 : 1)
                    * net.indcomplex.prog3.Skills.wear(this, job) && (!coolant || level.random.nextBoolean())) {
                ItemStack n = ins.copy();
                n.setDamageValue(n.getDamageValue() + 1);
                if (n.getDamageValue() >= n.getMaxDamage()) n = ItemStack.EMPTY;
                inv.setStackInSlot(INSERT, n);
            }
        }
        level.playSound(null, worldPosition, ModSounds.MACHINE_DONE.get(), SoundSource.BLOCKS, 0.6f, 1f);
        inProcess = false; progress = 0;
        if (!repeat) { running = false; status = Status.IDLE; }
        if (moved()) { running = false; cyclesLeft = -1; status = Status.MOVED; }
        if (!running) hand = 0;
        sync();
    }

    private int rollGrade() {
        int g = machineType().tier >= 2 ? 1 : 2;           // CNC = B, manual = C
        if (has(MachineItems.Upgrade.PRECISION)) g--;
        if (machineType().tier == 1 && level.random.nextFloat() < 0.15f) g = Math.min(2, g + 1);
        if (machineType().tier == 3 && level.random.nextFloat() < 0.25f) g = Math.max(0, g - 1);
        if (machineType().tier >= 4 && level.random.nextFloat() < 0.5f) g = Math.max(0, g - 1);
        var br = brand();
        if (br.worse > 0 && level.random.nextFloat() < br.worse) g++;
        else if (br.better > 0 && level.random.nextFloat() < br.better) g--;
        if (net.indcomplex.goods.Goods.betterGrade(this, level.random.nextFloat())) g--;
        if (level.random.nextFloat() < net.indcomplex.plants.Build.worse(buildSpec)) g++;
        else if (level.random.nextFloat() < net.indcomplex.plants.Build.better(buildSpec)) g--;
        g = Math.max(0, Math.min(2, g));
        if (cycleTrue == 2 && machineType().tier == 1) g = Math.max(0, g - 1);
        return g;
    }

    private void automation() {
        Job job = moved() ? null : job();   // a moved job keeps its slots: nothing more is pulled in
        for (BlockPos n : Multiblock.neighbors(worldPosition, facing(), machineType())) {
            IItemHandler h = level.getCapability(Capabilities.ItemHandler.BLOCK, n, null);
            if (h == null || level.getBlockEntity(n) instanceof MachinePartBlockEntity || level.getBlockEntity(n) == this) continue;
            // push outputs
            for (int i = OUT0; i < OUT0 + OUT_N; i++) {
                ItemStack s = inv.getStackInSlot(i);
                if (s.isEmpty()) continue;
                ItemStack rem = ItemHandlerHelper.insertItemStacked(h, s.copy(), false);
                inv.setStackInSlot(i, rem);
            }
            if (inv.getStackInSlot(INSERT).isEmpty()) for (int s = 0; s < h.getSlots(); s++) {
                ItemStack st = h.getStackInSlot(s);
                if (!(st.getItem() instanceof MachineItems.InsertItem)) continue;
                ItemStack got = h.extractItem(s, 1, true);
                if (!got.isEmpty() && inv.insertItem(INSERT, got, true).isEmpty()) { inv.insertItem(INSERT, got, false); h.extractItem(s, 1, false); break; }
            }
            if (job != null && !inv.getStackInSlot(INSERT).isEmpty()) freshInsert(job, h);
            if (job != null) stockFrom(job, h, Math.max(4, machineType().batch * 2));
        }
    }

    public boolean cuts(Job job) {
        return isLab() || job.insertLevel() == 0 || inv.getStackInSlot(INSERT).getItem() instanceof MachineItems.InsertItem i && i.level >= job.insertLevel();
    }

    public void freshInsert(Job job, IItemHandler h) {
        ItemStack old = inv.getStackInSlot(INSERT);
        if (cuts(job) || inProcess && !old.isEmpty()) return;
        for (int s = 0; s < h.getSlots(); s++) {
            if (!(h.getStackInSlot(s).getItem() instanceof MachineItems.InsertItem it) || it.level < job.insertLevel()) continue;
            ItemStack got = h.extractItem(s, 1, false);
            if (got.isEmpty()) continue;
            if (!old.isEmpty() && !ItemHandlerHelper.insertItemStacked(h, old.copy(), true).isEmpty()) { ItemHandlerHelper.insertItemStacked(h, got, false); return; }   // no room for the old one: nothing changes
            inv.setStackInSlot(INSERT, got);
            if (!old.isEmpty()) ItemHandlerHelper.insertItemStacked(h, old.copy(), false);
            return;
        }
    }

    /** Stocks the job from a container: one full set of every ingredient first, only then up to `sets` sets. */
    public void stockFrom(Job job, IItemHandler src, int sets) {
        for (int round : new int[]{1, sets}) for (Job.Input in : job.inputs()) {
            int want = in.count() * round - count(in);
            for (int s = 0; s < src.getSlots() && want > 0; s++) {
                ItemStack st = src.getStackInSlot(s);
                if (in.ingredient().test(st) && (!isLab() || wantsStock(st))) want -= pull(src, s, Math.min(want, st.getCount()), job);
            }
        }
    }

    /** Moves up to `want` out of src slot s into stock: onto existing stacks first, then into empty slots the job can spare. */
    private int pull(IItemHandler src, int s, int want, Job job) {
        ItemStack got = src.extractItem(s, want, true);
        if (got.isEmpty()) return 0;
        ItemStack rem = got.copy();
        for (int i : STOCK) if (!rem.isEmpty() && !inv.getStackInSlot(i).isEmpty()) rem = inv.insertItem(i, rem, false);
        for (int i : STOCK) if (!rem.isEmpty() && inv.getStackInSlot(i).isEmpty() && mayOpenSlot(isLab() ? null : job, rem)) rem = inv.insertItem(i, rem, false);
        if (!rem.isEmpty()) rem = mix(rem, false);   // 043 share
        int moved = got.getCount() - rem.getCount();
        if (moved > 0) src.extractItem(s, moved, false);
        return moved;
    }

    /**
     * 043 share: every slot is taken by (or kept for) other stacks and the job still lacks a full set, so it would wait for ever: the piece
     * joins a stack of the same item, and that stack counts as the worse grade of the two. Returns what did not go in.
     */
    private ItemStack mix(ItemStack st, boolean sim) {
        Job job = isLab() ? null : job();
        if (job == null || st.isEmpty()) return st;
        if (mayOpenSlot(job, st)) for (int i : STOCK) if (inv.getStackInSlot(i).isEmpty()) return st;
        for (Job.Input in : job.inputs()) {
            int need = in.count() - count(in);
            if (need <= 0 || !in.ingredient().test(st)) continue;
            for (int i : STOCK) {
                ItemStack x = inv.getStackInSlot(i);
                int n = Math.min(Math.min(need, st.getCount()), x.getMaxStackSize() - x.getCount());
                if (n <= 0 || !x.is(st.getItem()) || !ItemStack.isSameItemSameComponents(plain(x), plain(st))) continue;
                ItemStack worse = (rank(x) >= rank(st) ? x : st).copyWithCount(x.getCount() + n);
                if (net.indcomplex.managerbuy.Supplies.isImport(x) || net.indcomplex.managerbuy.Supplies.isImport(st)) net.indcomplex.managerbuy.Supplies.mark(worse, true);   // one imported piece in it: no order takes the stack as its own work
                if (!Boolean.TRUE.equals(x.get(Machines.INSPECTED.get())) || !Boolean.TRUE.equals(st.get(Machines.INSPECTED.get()))) worse.remove(Machines.INSPECTED.get());
                if (!in.ingredient().test(worse)) continue;
                if (!sim) inv.setStackInSlot(i, worse);
                return st.copyWithCount(st.getCount() - n);
            }
        }
        return st;
    }
    private static int rank(ItemStack s) { Integer g = s.get(Machines.GRADE.get()); return g == null ? 3 : g; }
    private static ItemStack plain(ItemStack s) { ItemStack c = s.copyWithCount(1); c.remove(Machines.GRADE.get()); c.remove(Machines.INSPECTED.get()); net.indcomplex.managerbuy.Supplies.mark(c, false); return c; }

    /** May this item start a new stack? Yes if the job is still short of it, or if enough empty slots stay free for what it is short of. */
    private boolean mayOpenSlot(Job job, ItemStack st) {
        if (job == null) return true;
        Job.Input mine = null;
        for (Job.Input in : job.inputs()) if (in.ingredient().test(st)) { if (count(in) == 0) return true; mine = in; }
        int empty = 0, reserved = 0;
        // 043 share: short of a full set: a second stack only while every part that is not here at all still finds a slot
        boolean lacks = mine != null && count(mine) < mine.count();
        for (int i : STOCK) if (inv.getStackInSlot(i).isEmpty()) empty++;
        for (Job.Input in : job.inputs()) {
            int need = in.count() - count(in);
            if (in == mine || need <= 0 || lacks && count(in) > 0) continue;
            ItemStack[] items = in.ingredient().getItems();
            int max = items.length > 0 ? items[0].getMaxStackSize() : 64;
            reserved += (need + max - 1) / max;
        }
        return empty > reserved;
    }

    // ---------- automation: what belongs in the stock ----------
    /** Hoppers, pipes and arms stop at this many cycles' worth of each ingredient. */
    private static final int FEED_CYCLES = 8;

    /** Is what belongs in the stock known? Not without a chosen part (the Quality Lab needs none). */
    public boolean stockKnown() { return isLab() || job() != null && !moved(); }

    /** A part the Quality Lab still has to look at. 0421: also a finished wafer without a grade (bought as an import before): else nothing could ever use it. */
    private static boolean toInspect(ItemStack s) {
        return !s.isEmpty() && !(s.getItem() instanceof net.indcomplex.pharma.MedItem) && !Boolean.TRUE.equals(s.get(Machines.INSPECTED.get()))
                && (s.get(Machines.GRADE.get()) != null || Jobs.needsLab(s.getItem()));
    }

    /** Is this something the chosen part is made of (Quality Lab: a part still to inspect)? */
    public boolean wantsStock(ItemStack st) {
        if (isLab()) return toInspect(st);
        if (!stockKnown()) return false;
        for (Job.Input in : job().inputs()) if (in.ingredient().test(st)) return true;
        return false;
    }

    /** How many more of this item `cycles` cycles need, counting the stock and what is on the way. */
    public int shortOf(ItemStack st, int cycles, Iterable<ItemStack> coming) {
        if (!stockKnown() || isLab()) return 0;
        Job.Input mine = null;
        int per = 0;
        for (Job.Input in : job().inputs()) if (in.ingredient().test(st)) { mine = in; per += in.count(); }
        if (mine == null) return 0;
        int need = per * cycles * Math.max(1, brand().batchFor(machineType().batch)) - count(mine);
        for (ItemStack c : coming) if (mine.ingredient().test(c)) need -= c.getCount();
        return Math.max(0, need);
    }

    /** Cycles still worth stocking for a robot: at most 4, fewer on a counted or single run. */
    public int cyclesWanted() {
        int busy = inProcess ? 1 : 0;
        if (!repeat) return 1 - busy;
        return cyclesLeft > 0 ? Math.max(0, Math.min(4, cyclesLeft - busy)) : 4;
    }

    /** The one slot the handler puts this item in right now (so a simulated insert never promises too much), or -1. */
    private int handlerSlot(ItemStack st) {
        for (int i : STOCK) { ItemStack s = inv.getStackInSlot(i); if (ItemStack.isSameItemSameComponents(s, st) && s.getCount() < s.getMaxStackSize()) return i; }
        if (!mayOpenSlot(isLab() ? null : job(), st)) return -1;
        for (int i : STOCK) if (inv.getStackInSlot(i).isEmpty()) return i;
        return -1;
    }

    /** Handler for pipes/hoppers: insert the chosen part's ingredients (and cutting inserts), extract from outputs. */
    public IItemHandler automationHandler() {
        if (net.indcomplex.npclaunch.Company.owned(getBlockState()))   // a company's machine takes and gives nothing
            return (IItemHandler) net.neoforged.neoforge.items.wrapper.EmptyItemHandler.INSTANCE;
        return new IItemHandler() {
            public int getSlots() { return SLOTS; }
            public ItemStack getStackInSlot(int s) { return inv.getStackInSlot(s); }
            public ItemStack insertItem(int s, ItemStack st, boolean sim) {
                if (st.isEmpty()) return st;
                if (st.getItem() instanceof MachineItems.InsertItem) return s == INSERT ? inv.insertItem(s, st, sim) : st;
                if (s == STOCK[0] && wantsStock(st) && handlerSlot(st) < 0) return mix(st, sim);   // 043 share
                if (!isStock(s) || !wantsStock(st) || s != handlerSlot(st)) return st;
                int n = isLab() ? st.getCount() : Math.min(st.getCount(), shortOf(st, FEED_CYCLES, List.of()));
                if (n <= 0) return st;
                int left = st.getCount() - n + inv.insertItem(s, st.copyWithCount(n), sim).getCount();
                return left == 0 ? ItemStack.EMPTY : st.copyWithCount(left);
            }
            public ItemStack extractItem(int s, int amt, boolean sim) { return isOutput(s) ? inv.extractItem(s, amt, sim) : ItemStack.EMPTY; }
            public int getSlotLimit(int s) { return inv.getSlotLimit(s); }
            public boolean isItemValid(int s, ItemStack st) { boolean ins = st.getItem() instanceof MachineItems.InsertItem; return (ins ? s == INSERT : isStock(s) && wantsStock(st)) && inv.isItemValid(s, st); }
        };
    }

    // ---------- anim ----------
    @Override public boolean animActive() { return net.indcomplex.npclaunch.Company.owned(getBlockState()) || running && inProcess && status != Status.NO_POWER; }
    @Override public float animProgress(float pt) { return net.indcomplex.npclaunch.Company.owned(getBlockState()) ? (clientTicks + pt) % 400 / 400f : total <= 0 ? 0 : Math.min(1f, (progress + (animActive() ? pt * clientSpeed : 0)) / total); }
    @Override public Metal animMetal() { Job j = job(); return j == null ? null : j.metal(); }
    /** First non-empty input, for showing stock in the machine when idle. */
    public ItemStack displayStock() {
        for (int i : STOCK) if (!inv.getStackInSlot(i).isEmpty()) return inv.getStackInSlot(i);
        return ItemStack.EMPTY;
    }

    // ---------- save / sync ----------
    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.put("inv", inv.serializeNBT(reg));
        tag.putString("job", jobId);
        tag.putBoolean("running", running); tag.putBoolean("repeat", repeat); tag.putBoolean("inProcess", inProcess);
        tag.putInt("batch", batch);
        tag.putFloat("progress", progress); tag.putInt("total", total); tag.putInt("status", status.ordinal());
        tag.putFloat("speed", speedMult());
        if (!brandId.isEmpty()) tag.putString("brand", brandId);
        if (!buildSpec.isEmpty()) tag.putString("build", buildSpec);
        tag.putInt("partsMade", partsMade); tag.putInt("lastGrade", lastGrade); tag.putInt("cyclesLeft", cyclesLeft);
        tag.putLong("savedAt", level == null ? 0 : level.getGameTime());
        tag.putBoolean("powered", powered);
        tag.putInt("hand", hand);
        if (!crewNote.isEmpty()) tag.putString("crewNote", crewNote);   // 043 crew
        tag.putBoolean("offOrders", offOrders);
        if (!inspecting.isEmpty()) tag.put("inspecting", inspecting.save(reg));
        if (!waiting.isEmpty()) {
            net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
            for (ItemStack s : waiting) l.add(s.save(reg));
            tag.put("waiting", l);
        }
        if (!used.isEmpty()) {
            net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
            for (ItemStack s : used) l.add(s.save(reg));
            tag.put("used", l);
        }
        if (trueLevel > 0) { tag.putInt("trueLevel", trueLevel); tag.putLong("truePos", truePos); tag.putString("trueJob", trueJob); }
        tag.putInt("cycleTrue", cycleTrue);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        CompoundTag saved = tag.getCompound("inv").copy();
        saved.putInt("Size", SLOTS);
        inv.deserializeNBT(reg, saved);
        jobId = tag.getString("job");
        crewNote = tag.getString("crewNote");   // 043 crew
        brandId = tag.getString("brand");
        buildSpec = tag.getString("build");
        running = tag.getBoolean("running"); repeat = tag.getBoolean("repeat"); inProcess = tag.getBoolean("inProcess");
        batch = Math.max(1, tag.getInt("batch"));
        progress = tag.getFloat("progress"); total = Math.max(1, tag.getInt("total"));
        status = Status.values()[Math.min(Status.values().length - 1, tag.getInt("status"))];
        clientSpeed = 1f;
        partsMade = tag.getInt("partsMade"); lastGrade = tag.contains("lastGrade") ? tag.getInt("lastGrade") : -1;
        cyclesLeft = tag.contains("cyclesLeft") ? tag.getInt("cyclesLeft") : -1; savedAt = tag.getLong("savedAt");
        powered = tag.getBoolean("powered");
        offOrders = tag.getBoolean("offOrders");
        hand = tag.contains("hand") ? tag.getInt("hand") : running || inProcess ? 2 : 0;
        waiting.clear();
        for (var t : tag.getList("waiting", 10)) ItemStack.parse(reg, t).ifPresent(waiting::add);
        trueLevel = tag.getInt("trueLevel"); truePos = tag.getLong("truePos"); trueJob = tag.getString("trueJob"); cycleTrue = tag.getInt("cycleTrue");
        used.clear();   // a save from before this list: nothing is guessed
        for (net.minecraft.nbt.Tag u : tag.getList("used", 10)) ItemStack.parse(reg, u).ifPresent(used::add);
        inspecting = tag.contains("inspecting") ? ItemStack.parseOptional(reg, tag.getCompound("inspecting")) : ItemStack.EMPTY; // progress counts in ticks, so 1 tick per tick on the client too
    }

    public final ContainerData data = new ContainerData() {
        public int get(int i) {
            return switch (i) {
                case 0 -> Math.round(animProgress(0) * 1000);
                case 1 -> total;
                case 2 -> (running ? 1 : 0) | (inProcess ? 2 : 0) | (repeat ? 4 : 0);
                case 3 -> status.ordinal();
                case 4 -> jobs().indexOf(job());
                case 5 -> moved() ? net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(job().output().get()) : 0;
                default -> 0;
            };
        }
        public void set(int i, int v) {}
        public int getCount() { return 6; }
    };

    @Override public Component getDisplayName() { return net.indcomplex.machine.brand.Brands.name(machineType(), brand()); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) { return new MachineMenu(id, inv, this); }
}
