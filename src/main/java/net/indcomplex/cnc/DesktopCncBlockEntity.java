/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cnc;

import net.indcomplex.core.ModSounds;
import net.indcomplex.gcode.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * A desktop CNC machine. The server owns the simulation and the result; the client runs its own copy of the
 * same Simulator (program text + start tick + rate are synced) so the cut is drawn live and smoothly.
 * GAME SIMULATION - not a real cut.
 */
public class DesktopCncBlockEntity extends BlockEntity implements MenuProvider, net.indcomplex.machine.KeepsMaterial {
    public static final int STOCK = 0, CARD = 1, BOOK = 2, OUT = 3;
    public enum State { IDLE, RUNNING, DONE }

    public final ItemStackHandler inv = new ItemStackHandler(4) {
        @Override protected void onContentsChanged(int slot) { setChanged(); }
        @Override public boolean isItemValid(int slot, ItemStack st) {
            return switch (slot) {
                case STOCK -> Cnc.materialOf(st) != null;
                case CARD -> st.getItem() instanceof ProgramCardItem;
                case BOOK -> Cnc.bookText(st) != null;
                default -> false;
            };
        }
    };

    public State state = State.IDLE;
    public String program = "", progName = "", material = "steel", message = "";
    public long startTick;
    public double rate, total, served;
    public byte[] resultBytes;
    public int progressPm, line;
    private ItemStack pending = ItemStack.EMPTY;
    /** The stock the running program is cutting. */
    private ItemStack working = ItemStack.EMPTY;
    private Simulator sim;
    private boolean loadedRunning;

    // client side
    public Simulator csim;
    public double cdist;
    public int clientTicks;
    private SimResult shown;
    private byte[] shownFrom;

    public final ContainerData data = new ContainerData() {
        @Override public int get(int i) { return i == 0 ? progressPm : i == 1 ? state.ordinal() : line; }
        @Override public void set(int i, int v) {}
        @Override public int getCount() { return 3; }
    };

    public DesktopCncBlockEntity(BlockPos pos, BlockState state) { super(Cnc.DESKTOP_BE.get(), pos, state); }

    public MachineKind kind() { return ((DesktopCncBlock) getBlockState().getBlock()).kind; }

    // ------------------------------------------------------------------ server logic
    /** Starts a program. Returns null on success or the reason it could not start. */
    public String start(String text, String name) {
        if (level == null || level.isClientSide) return "client";
        if (state == State.RUNNING) return "Already running. Press Stop first.";
        if (text == null || text.isBlank()) return "No program loaded. Put a program card or book in, or use the editor.";
        if (text.length() > ProgramData.MAX_TEXT) return "Program is too long (64 KB max).";
        MachineKind k = kind(), declared = Cnc.guessKind(text);
        if (declared != null && declared != k)
            return "This program is for a " + declared.name().toLowerCase() + " (see its STOCK line), but this is a " + k.name().toLowerCase() + ".";
        String mat = Cnc.materialOf(inv.getStackInSlot(STOCK));
        if (mat == null) return "Put stock in the Stock slot (a metal ingot or block).";
        Simulator s;
        try { s = new Simulator(k, text); } catch (RuntimeException e) { return "Cannot read this program: " + e.getMessage(); }
        if (!s.errors().isEmpty()) return s.errors().get(0);
        double tot = s.totalPathMm();
        if (tot < 0.5) return "The program has no moves.";
        working = inv.extractItem(STOCK, 1, false);
        material = mat; program = text; progName = name == null || name.isBlank() ? "Machined part" : name;
        total = tot; served = 0;
        double dur = Math.max(240, Math.min(2000, tot / 2.2));
        rate = tot / dur;
        sim = s; resultBytes = null; progressPm = 0; line = 0;
        message = s.warnings().isEmpty() ? "" : s.warnings().size() + " warning(s) - see the editor.";
        startTick = level.getGameTime();
        state = State.RUNNING;
        setChanged(); sync();
        return null;
    }

    public void stop() {
        if (state != State.RUNNING) return;
        if (sim != null) resultBytes = sim.result().encode();
        sim = null; state = State.IDLE; message = "Stopped.";
        giveBack();
        setChanged(); sync();
    }

    /** Run the program in the card slot, the book slot, or the current stored program. source: 0 auto, 1 card, 2 book, 3 current. */
    public String startFromSource(int source) {
        if (source == 0 || source == 1) {
            ProgramData pd = inv.getStackInSlot(CARD).get(Cnc.PROGRAM.get());
            if (pd != null && !pd.text().isBlank()) return start(pd.text(), pd.name());
            if (source == 1) return "The program card is empty. Write a program in the editor and save it to the card.";
        }
        if (source == 0 || source == 2) {
            String t = Cnc.bookText(inv.getStackInSlot(BOOK));
            if (t != null && !t.isBlank()) return start(t, "Book program");
            if (source == 2) return "Put a Book & Quill with a program in the Book slot.";
        }
        return start(program, progName);
    }

    public void report(String msg) { message = msg; setChanged(); sync(); }

    public static void serverTick(Level l, BlockPos p, BlockState s, DesktopCncBlockEntity be) { be.tickServer(); }

    private void tickServer() {
        if (!pending.isEmpty() && inv.getStackInSlot(OUT).isEmpty()) { inv.setStackInSlot(OUT, pending); pending = ItemStack.EMPTY; setChanged(); }
        if (state != State.RUNNING) return;
        if (loadedRunning) {
            loadedRunning = false;
            startTick = level.getGameTime() - (long) (served / Math.max(1e-6, rate));
            sync();
        }
        if (sim == null) {
            try { sim = new Simulator(kind(), program); sim.step(served); }
            catch (RuntimeException e) { state = State.IDLE; message = "Program error after reload."; giveBack(); sync(); return; }
        }
        sim.step(rate); served += rate;
        progressPm = (int) Math.round(Math.min(1.0, sim.progress()) * 1000);
        line = sim.currentLine();
        if (sim.done()) finish();
        else if (level.getGameTime() % 20 == 0) setChanged();
    }

    private void finish() {
        working = ItemStack.EMPTY;   // the stock is used up, before any part exists
        SimResult r = sim.result();
        resultBytes = r.encode();
        progressPm = 1000;
        int w = sim.warnings().size();
        if (r.isEmpty()) message = "Nothing left: the program cut away all the stock.";
        else {
            PartData pd = new PartData(kind().name(), material, progName, resultBytes);
            ItemStack st = new ItemStack(Cnc.MACHINED_PART.get());
            st.set(Cnc.PART.get(), pd);
            if (inv.getStackInSlot(OUT).isEmpty()) inv.setStackInSlot(OUT, st); else pending = st;
            message = "Done." + (w > 0 ? " " + w + " warning(s)." : "");
            net.indcomplex.progress.Feed.printed(this);
        }
        sim = null; state = State.DONE;
        level.playSound(null, worldPosition, ModSounds.MACHINE_DONE.get(), SoundSource.BLOCKS, 1f, 1f);
        setChanged(); sync();
    }

    /** A program that stops short gives its stock back: into the stock slot, what does not fit beside the machine. */
    private void giveBack() {
        ItemStack rest = inv.insertItem(STOCK, working, false);
        working = ItemStack.EMPTY;
        if (!rest.isEmpty()) Containers.dropItemStack(level, worldPosition.getX() + .5, worldPosition.getY() + 1.2, worldPosition.getZ() + .5, rest);
    }

    /** Slots, a finished part that is waiting, and the stock being cut. */
    @Override public java.util.List<ItemStack> takeContents() {
        java.util.List<ItemStack> all = new java.util.ArrayList<>();
        for (int i = 0; i < inv.getSlots(); i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (!s.isEmpty()) { all.add(s); inv.setStackInSlot(i, ItemStack.EMPTY); }
        }
        if (!pending.isEmpty()) all.add(pending);
        if (!working.isEmpty()) { all.add(working); state = State.IDLE; sim = null; }
        pending = ItemStack.EMPTY; working = ItemStack.EMPTY;
        return all;
    }

    private void sync() { if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3); }

    // ------------------------------------------------------------------ client logic
    public static void clientTick(Level l, BlockPos p, BlockState s, DesktopCncBlockEntity be) {
        be.clientTicks++;
        if (be.state == State.RUNNING) Cnc.CLIENT_TICK.accept(be);
    }

    /** Step the client copy of the simulation up to the current (partial) tick. Called from the renderer and the client tick. */
    public void clientAdvance(float pt) {
        if (state != State.RUNNING || level == null) return;
        if (csim == null) {
            try { csim = new Simulator(kind(), program); cdist = 0; }
            catch (RuntimeException e) { return; }
        }
        double target = Math.max(0, (level.getGameTime() + pt - startTick) * rate);
        if (target > cdist) { csim.step(target - cdist); cdist = target; }
    }

    /** What the machine shows: the live simulation while running, else the last result (or null). */
    public SimResult displayResult() {
        if (state == State.RUNNING) return csim == null ? null : csim.result();
        if (resultBytes == null) return null;
        if (shownFrom != resultBytes) {
            shownFrom = resultBytes;
            try { shown = kind() == MachineKind.LATHE ? LatheProfile.decode(resultBytes) : MillHeightfield.decode(resultBytes); }
            catch (RuntimeException e) { shown = null; }
        }
        return shown;
    }

    // ------------------------------------------------------------------ persistence + sync
    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider reg) {
        super.saveAdditional(t, reg);
        t.put("inv", inv.serializeNBT(reg));
        writeSync(t);
        t.putDouble("served", served);
        t.putDouble("total", total);
        if (!pending.isEmpty()) t.put("pending", pending.save(reg));
        if (!working.isEmpty()) t.put("working", working.save(reg));
    }

    private void writeSync(CompoundTag t) {
        t.putInt("state", state.ordinal());
        t.putString("progName", progName);
        t.putString("material", material);
        t.putString("message", message);
        t.putLong("startTick", startTick);
        t.putDouble("rate", rate);
        t.putString("program", program);
        if (resultBytes != null && state != State.RUNNING) t.putByteArray("result", resultBytes);
    }

    private void readSync(CompoundTag t) {
        state = State.values()[Math.max(0, Math.min(2, t.getInt("state")))];
        progName = t.getString("progName");
        material = t.getString("material");
        message = t.getString("message");
        startTick = t.getLong("startTick");
        rate = t.getDouble("rate");
        program = t.getString("program");
        resultBytes = t.contains("result") ? t.getByteArray("result") : null;
    }

    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider reg) {
        super.loadAdditional(t, reg);
        inv.deserializeNBT(reg, t.getCompound("inv"));
        readSync(t);
        served = t.getDouble("served");
        total = t.getDouble("total");
        pending = t.contains("pending") ? ItemStack.parseOptional(reg, t.getCompound("pending")) : ItemStack.EMPTY;
        working = t.contains("working") ? ItemStack.parseOptional(reg, t.getCompound("working")) : ItemStack.EMPTY;
        sim = null;
        loadedRunning = state == State.RUNNING;
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider reg) {
        CompoundTag t = new CompoundTag();
        writeSync(t);
        return t;
    }

    @Override public void handleUpdateTag(CompoundTag t, HolderLookup.Provider reg) {
        readSync(t);
        csim = null; cdist = 0; shownFrom = null; shown = null;
    }

    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    // ------------------------------------------------------------------ menu
    @Override public Component getDisplayName() {
        return Component.literal(kind() == MachineKind.LATHE ? "Desktop CNC Lathe" : "Desktop CNC Mill");
    }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) { return new CncMenu(id, inv, this); }
}
