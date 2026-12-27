/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.power;

import net.indcomplex.machine.MachineType;
import net.indcomplex.machine.MultiblockBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** One generator: burns fuel (or sun / wind), and while running powers every light and machine within its range. */
public class GeneratorBE extends MultiblockBlockEntity implements net.indcomplex.machine.KeepsMaterial {
    public final Gen gen;
    public int fuel, water, charge;          // ticks of running time left (water: steam only, charge: solar battery)
    public boolean enabled = true, running;
    public int batteries;                    // Battery Banks touching a solar array
    private int reach;
    public int powered;                      // lights in range (server, refreshed now and then)
    /** client animation */
    public float phase, lastPhase, speed;
    private int timer;
    public int serviceTicks;
    /** 043: a water pump keeps the boiler full (steam only, see TurbinePump). Not in older saves: no pump. */
    public boolean pump;
    public boolean overdue() { return Wear.on() && Wear.wears(gen) && serviceTicks >= Wear.due(); }
    /** what the fuel in the tank was poured from, oldest first (it burns in that order); id "" = jerrycan litres */
    private record Load(String id, int per, int n) {}
    private final java.util.List<Load> loads = new java.util.ArrayList<>();

    public GeneratorBE(BlockPos pos, BlockState state) {
        super(Power.GEN_BE.get(), pos, state);
        this.gen = Gen.of(((net.indcomplex.machine.MultiblockControllerBlock) state.getBlock()).type);
    }

    @Override public boolean animActive() { return running; }
    @Override public float animProgress(float pt) { return lastPhase + (phase - lastPhase) * pt; }
    public int cap() { return gen == Gen.SOLAR ? Math.max(0, batteries) * 12000 : gen.cap; }

    // ------------------------------------------------------------------ client
    public static void clientTick(Level level, BlockPos pos, BlockState state, GeneratorBE be) {
        be.clientTicks++;
        be.lastPhase = be.phase;
        be.speed += ((be.running ? 1f : 0f) - be.speed) * 0.03f;
        float rate = be.gen == Gen.WIND ? 0.012f : 0.05f;
        if (be.speed > 0.005f) be.phase += be.speed * rate;
        if (be.running && be.gen != Gen.SOLAR && be.gen != Gen.WIND) net.indcomplex.client.machine.MachineEffects.clientTick(be);
        if (be.running && be.gen == Gen.WIND && be.clientTicks % 40 == 0) net.indcomplex.client.machine.MachineEffects.clientTick(be);
        if (be.running && be.gen != Gen.SOLAR && be.gen != Gen.WIND && be.clientTicks % 14 == 0) smoke(level, be);
    }
    private static void smoke(Level level, GeneratorBE be) {
        var f = be.facing();
        float[] p = switch (be.gen) {
            case PORTABLE -> new float[]{6.2f, 10.8f, 6};
            case DIESEL -> new float[]{38, 43, 10};
            case STEAM -> new float[]{6, 52, 16};
            case GAS -> new float[]{62, 48, 16};
            default -> null;
        };
        if (p == null) return;
        var w = net.indcomplex.client.machine.MachineModels.toWorld(be.getBlockPos(), f, be.machineType(), p[0], p[1], p[2]);
        level.addParticle(be.gen == Gen.STEAM ? net.minecraft.core.particles.ParticleTypes.CLOUD : net.minecraft.core.particles.ParticleTypes.SMOKE,
                w.x, w.y, w.z, 0, 0.02, 0);
    }

    private boolean saves() {
        return level instanceof net.minecraft.server.level.ServerLevel sl && (gen == Gen.REACTOR && net.indcomplex.progress.Effects.at(sl, worldPosition, "e3")
                || gen == Gen.FUSION && net.indcomplex.progress.Effects.at(sl, worldPosition, "e3b"));
    }
    /** Server: how far this generator reaches now. */
    public int range() {
        boolean far = (gen == Gen.REACTOR || gen == Gen.FUSION) && level instanceof net.minecraft.server.level.ServerLevel sl
                && net.indcomplex.progress.Effects.at(sl, worldPosition, "e4");
        return far ? gen.range * 3 / 2 : gen.range;
    }
    /** Ticks of fuel that this many ticks of running cost. */
    public long burn(long ticks) { return saves() ? ticks - ticks / 5 : ticks; }
    public static void serverTick(Level level, BlockPos pos, BlockState state, GeneratorBE be) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel sl)) return;
        net.indcomplex.turnkey.power.SitePower.before(sl, be);
        if (be.timer == 0) { be.timer = 1; PowerGrid.addGen(sl, be); }
        if (be.pump) be.water = be.gen.cap;
        boolean was = be.running; int wasFuel = be.fuel / 20, wasCharge = be.charge / 40, wasWater = be.water / 20;
        long t = level.getGameTime();
        if (t % 40 == (pos.hashCode() & 31)) be.countBatteries();
        if (t % 200 == 0 && (be.gen == Gen.REACTOR || be.gen == Gen.FUSION)) {
            int reach = be.range();
            if (be.reach != 0 && be.reach != reach) { PowerGrid.genChanged(sl, be); be.sync(); }
            be.reach = reach;
        }
        boolean on = false;
        if (be.enabled) {
            switch (be.gen) {
                case SOLAR -> {
                    boolean sun = sl.isDay() && !sl.isRaining() && sl.canSeeSky(pos.above(be.machineType().h));
                    if (sun) { on = true; be.charge = Math.min(be.cap(), be.charge + 1); }
                    else if (be.charge > 0) { on = true; be.charge--; }
                }
                case WIND -> on = !sl.isThundering() && sl.canSeeSky(pos.above(be.machineType().h));
                case STEAM -> { if (be.fuel > 0 && be.water > 0) { on = true; be.fuel--; if (!be.pump) be.water--; } }
                default -> { if (be.fuel > 0) { on = true; if (t % 5 != 0 || !be.saves()) be.fuel--; } }
            }
        }
        if (on && Wear.on() && Wear.wears(be.gen)) {
            be.serviceTicks++;
            if (be.overdue() && be.fuel > 0) be.fuel--;   // overdue: twice the fuel, never a stop
            if (be.serviceTicks % 1200 == 0) be.setChanged();
        }
        be.running = on;
        if (was != on) {
            PowerGrid.genChanged(sl, be);
            be.sync();
        } else if (wasFuel != be.fuel / 20 || wasWater != be.water / 20 || wasCharge != be.charge / 40) {
            if (t % 20 == 0) be.setChanged();
        }
        net.indcomplex.turnkey.power.SitePower.after(sl, be);
        if (t % 100 == 0) be.sync();
    }

    private void countBatteries() {
        if (gen != Gen.SOLAR || level == null) return;
        int n = 0;
        for (BlockPos p : net.indcomplex.machine.Multiblock.neighbors(worldPosition, facing(), machineType()))
            if (level.getBlockState(p).is(Power.BATTERY_BANK.get())) n++;
        if (n != batteries) { batteries = n; if (charge > cap()) charge = cap(); sync(); }
    }

    /** Right-click with fuel: puts as much in as fits. Returns the amount of items used. */
    public int addFuel(net.minecraft.world.item.ItemStack s, boolean water) {
        if (water) {
            if (gen != Gen.STEAM || water() >= gen.cap) return 0;
            this.water = Math.min(gen.cap, this.water + 12000);
            return 1;
        }
        int per = gen.burnTicks(s);
        if (per <= 0) return 0;
        int room = gen.cap - fuel;
        int n = Math.min(s.getCount(), Math.max(0, (room + per - 1) / per));
        if (n <= 0) return 0;
        poured(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).toString(), per, n);
        fuel = Math.min(gen.cap, fuel + per * n);
        return n;
    }
    private int water() { return water; }
    /** call before the fuel is added */
    private void poured(String id, int per, int n) {
        int cover = fuel, keep = loads.size();
        while (keep > 0 && cover > 0) { Load l = loads.get(--keep); cover -= l.per() * l.n(); }
        loads.subList(0, keep).clear();   // burnt up long ago
        Load last = loads.isEmpty() || fuel <= 0 ? null : loads.get(loads.size() - 1);
        if (fuel <= 0) loads.clear();
        if (last != null && last.id().equals(id) && last.per() == per) loads.set(loads.size() - 1, new Load(id, per, last.n() + n));
        else loads.add(new Load(id, per, n));
    }
    /** the whole unburnt fuel items; part-burnt ones and jerrycan litres stay in the tank. Water and charge are not items. */
    @Override public java.util.List<net.minecraft.world.item.ItemStack> takeContents() {
        java.util.List<net.minecraft.world.item.ItemStack> out = new java.util.ArrayList<>();
        int left = fuel;
        for (int i = loads.size() - 1; i >= 0 && left > 0; i--) {
            Load l = loads.get(i);
            if (l.id().isEmpty()) { left -= Math.min(left, l.per() * l.n()); continue; }
            var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(l.id()));
            int u = Math.min(l.n(), left / l.per());
            var one = new net.minecraft.world.item.ItemStack(item);
            if (!one.isEmpty()) {
                for (int rest = u; rest > 0; rest -= one.getMaxStackSize()) out.add(one.copyWithCount(Math.min(rest, one.getMaxStackSize())));
                fuel -= u * l.per();
            }
            left -= u * l.per();
            if (u < l.n()) { if (u > 0) loads.set(i, new Load(l.id(), l.per(), l.n() - u)); break; }
            loads.remove(i);
        }
        if (!out.isEmpty()) setChanged();
        return out;
    }
    /** Pour litres from a jerrycan. */
    public int addLitres(int litres) {
        int per = gen.litreTicks();
        if (per <= 0) return 0;
        int n = Math.min(litres, (gen.cap - fuel) / per);
        if (n > 0) { poured("", per, n); fuel += n * per; }
        return Math.max(0, n);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.putInt("fuel", fuel); tag.putInt("water", water); tag.putInt("charge", charge); tag.putInt("bat", batteries);
        tag.putBoolean("enabled", enabled); tag.putBoolean("running", running);
        if (serviceTicks > 0) tag.putInt("svc", serviceTicks);
        if (pump) tag.putBoolean("pump", true);
        var list = new net.minecraft.nbt.ListTag();
        for (Load l : loads) { CompoundTag c = new CompoundTag(); c.putString("id", l.id()); c.putInt("per", l.per()); c.putInt("n", l.n()); list.add(c); }
        tag.put("loads", list);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        fuel = tag.getInt("fuel"); water = tag.getInt("water"); charge = tag.getInt("charge"); batteries = tag.getInt("bat");
        enabled = !tag.contains("enabled") || tag.getBoolean("enabled"); running = tag.getBoolean("running");
        serviceTicks = tag.getInt("svc"); pump = gen == Gen.STEAM && tag.getBoolean("pump");
        loads.clear();
        for (var x : tag.getList("loads", net.minecraft.nbt.Tag.TAG_COMPOUND)) { CompoundTag c = (CompoundTag) x; if (c.getInt("per") > 0) loads.add(new Load(c.getString("id"), c.getInt("per"), c.getInt("n"))); }
    }
}
