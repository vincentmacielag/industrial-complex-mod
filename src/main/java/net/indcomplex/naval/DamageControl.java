/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public final class DamageControl {
    public enum Sys {
        GUN("Bow gun"), CELLS("Missile cells"), RADAR("Bridge & radar"),
        ENGINE("Propulsion"), STEERING("Steering gear"), HANGAR("Hangar & deck");
        public final String label;
        Sys(String label) { this.label = label; }
    }

    public static final class Section {
        public final String name;
        public final Sys sys;
        public final float zMin, zMax; // local Z span (bow = +, stern = -)
        public float integrity = 100f; // 0..100
        public float breach = 0f;      // 0..100 (water flooding level)
        public int fire = 0;           // 0..3
        public boolean sealed = false; // watertight doors shut: stops spread, systems inside offline

        Section(String name, Sys sys, float zMin, float zMax) {
            this.name = name; this.sys = sys; this.zMin = zMin; this.zMax = zMax;
        }
        public boolean operational() { return !sealed && integrity >= 25f && breach < 85f; }
        public float efficiency() {
            if (sealed || integrity < 15f || breach >= 90f) return 0f;
            float e = integrity / 100f;
            if (breach > 40f) e *= Math.max(0.25f, 1f - (breach - 40f) / 70f);
            if (fire > 0) e *= Math.max(0.4f, 1f - fire * 0.18f);
            return Mth.clamp(e, 0.2f, 1f);
        }
    }

    private final FleetShip s;
    private Section[] secs;
    public int suppressCharges, maxSuppress;
    public int repairSupplies, maxSupplies;
    public boolean pumpsOn = true;
    public boolean autoDc = false;
    public int repairTarget = -1; // compartment assigned to repair team (-1 = none)
    private boolean eastBloc, usBloc; // US Navy: best damage control; East: fires & flooding last longer (PLAN_ARSENAL 13)
    private int autoCd;

    public DamageControl(FleetShip s) {
        this.s = s;
        initLayout();
    }

    private void initLayout() {
        WarClass c = s.cls();
        eastBloc = c.isEast();
        usBloc = c.isUS();
        float hl = Math.max(15f, c.len * 0.5f);
        if (c == WarClass.DDG_W || c.hp >= 750f) {
            // 8 watertight compartments (fore to aft): cruisers & destroyers
            secs = new Section[]{
                    new Section("Bow & Gun", Sys.GUN, hl * 0.58f, hl),
                    new Section("Fore Cells", Sys.CELLS, hl * 0.34f, hl * 0.58f),
                    new Section("Bridge & Radar", Sys.RADAR, hl * 0.12f, hl * 0.34f),
                    new Section("Fwd Engine", Sys.ENGINE, -hl * 0.12f, hl * 0.12f),
                    new Section("Aft Engine", Sys.ENGINE, -hl * 0.36f, -hl * 0.12f),
                    new Section("Aft Cells", Sys.CELLS, -hl * 0.58f, -hl * 0.36f),
                    new Section("Steering", Sys.STEERING, -hl * 0.78f, -hl * 0.58f),
                    new Section("Hangar & Deck", Sys.HANGAR, -hl, -hl * 0.78f)
            };
            maxSuppress = usBloc ? 14 : 12;
            maxSupplies = usBloc ? 34 : 30;
        } else if (c.hp >= 400f) {
            // 6 watertight compartments (fore to aft): frigates & LCS
            secs = new Section[]{
                    new Section("Bow & Gun", Sys.GUN, hl * 0.45f, hl),
                    new Section("Missile Cells", Sys.CELLS, hl * 0.22f, hl * 0.45f),
                    new Section("Bridge & Radar", Sys.RADAR, -hl * 0.02f, hl * 0.22f),
                    new Section("Engine Room", Sys.ENGINE, -hl * 0.32f, -hl * 0.02f),
                    new Section("Steering", Sys.STEERING, -hl * 0.62f, -hl * 0.32f),
                    new Section("Hangar & Stern", Sys.HANGAR, -hl, -hl * 0.62f)
            };
            maxSuppress = usBloc ? 10 : 8;
            maxSupplies = usBloc ? 24 : 20;
        } else {
            // 4 watertight compartments (fore to aft): corvettes & fast missile boats
            secs = new Section[]{
                    new Section("Bow & Gun", Sys.GUN, hl * 0.35f, hl),
                    new Section("Bridge & Cells", Sys.RADAR, -hl * 0.05f, hl * 0.35f),
                    new Section("Engine Room", Sys.ENGINE, -hl * 0.55f, -hl * 0.05f),
                    new Section("Stern & Rudder", Sys.STEERING, -hl, -hl * 0.55f)
            };
            maxSuppress = 6;
            maxSupplies = 14;
        }
        suppressCharges = maxSuppress;
        repairSupplies = maxSupplies;
    }

    public void ensureInit() {
        int want = (s.cls() == WarClass.DDG_W || s.cls().hp >= 750f) ? 8 : s.cls().hp >= 400f ? 6 : 4;
        if (secs == null || secs.length != want) initLayout();
    }

    public Section[] sections() { ensureInit(); return secs; }
    public int count() { return sections().length; }

    /** Map a ship-local Z position (bow +, stern -) to its watertight compartment index. */
    public int sectionAtZ(double localZ) {
        ensureInit();
        for (int i = 0; i < secs.length; i++) if (localZ >= secs[i].zMin && localZ <= secs[i].zMax) return i;
        return localZ > 0 ? 0 : secs.length - 1;
    }

    /** Record a physical impact at ship-local position. Returns the hit compartment index. */
    public int hitAt(float dmg, Vec3 localPos) {
        ensureInit();
        int idx = localPos != null ? sectionAtZ(localPos.z) : s.getRandom().nextInt(secs.length);
        return hitSection(idx, dmg);
    }

    public int hitSection(int idx, float dmg) {
        ensureInit();
        idx = Mth.clamp(idx, 0, secs.length - 1);
        Section sec = secs[idx];
        float sev = Mth.clamp(dmg / 40f, 0.25f, 3.0f);
        sec.integrity = Math.max(0f, sec.integrity - dmg * 0.45f);
        // Hull breach chance scales with damage
        if (dmg >= 14f && (s.getRandom().nextFloat() < Mth.clamp(dmg / 75f, 0.25f, 0.9f) || sec.integrity < 55f)) {
            sec.breach = Math.min(100f, sec.breach + 12f * sev);
        }
        // Fire chance scales with damage
        if (sec.fire < 3 && s.getRandom().nextFloat() < Mth.clamp(dmg / 85f, 0.15f, 0.85f)) {
            sec.fire = Math.min(3, sec.fire + 1);
        }
        syncShipVisuals();
        return idx;
    }

    // ---------------------------------------------------------------- tactical effects
    public boolean systemOperational(Sys sys) {
        ensureInit();
        boolean found = false;
        for (Section sec : secs) {
            if (sec.sys == sys) {
                found = true;
                if (sec.operational()) return true;
            }
        }
        return !found;
    }

    public float systemFactor(Sys sys) {
        ensureInit();
        float sum = 0f; int n = 0;
        for (Section sec : secs) if (sec.sys == sys) { sum += sec.efficiency(); n++; }
        return n == 0 ? 1f : sum / n;
    }

    public double engineFactor() {
        float f = systemFactor(Sys.ENGINE);
        return f <= 0f ? 0.08 : 0.25 + 0.75 * f; // limp-home minimum if engines crippled
    }

    public double steerFactor() {
        float f = systemFactor(Sys.STEERING);
        return 0.3 + 0.7 * f;
    }

    public double radarFactor() {
        float f = systemFactor(Sys.RADAR);
        return 0.35 + 0.65 * f;
    }

    /** Total fire level 0..4 (compatible with legacy ShipOps.fire & flames). */
    public int totalFire() {
        ensureInit();
        int sum = 0;
        for (Section sec : secs) sum += sec.fire;
        return Math.min(4, sum);
    }

    /** Average flooding 0..1 across all compartments. */
    public float floodFrac() {
        ensureInit();
        float sum = 0f;
        for (Section sec : secs) sum += sec.breach;
        return sum / (secs.length * 100f);
    }

    /** Extra draft (blocks) when taking on water: ship visibly rides lower. */
    public float extraDraft() { return floodFrac() * 2.2f; }

    /** Damage list angle (degrees): asymmetric flooding/fire tilts the hull. */
    public float listDeg() {
        ensureInit();
        float fore = 0f, aft = 0f;
        for (int i = 0; i < secs.length; i++) {
            float w = secs[i].breach * (i % 2 == 0 ? 1f : -1f);
            if (i < secs.length / 2) fore += w; else aft += w;
        }
        return Mth.clamp((fore - aft) * 0.06f, -12f, 12f);
    }

    /** True when > 60 % of compartments are critically flooded -> ship starts slow sink. */
    public boolean criticalFlood() {
        ensureInit();
        int flooded = 0;
        for (Section sec : secs) if (sec.breach >= 85f) flooded++;
        return flooded * 10 > secs.length * 6;
    }

    // ---------------------------------------------------------------- player / crew actions
    public String toggleSeal(int idx) {
        ensureInit();
        if (idx < 0 || idx >= secs.length) return "Pick a compartment first.";
        Section sec = secs[idx];
        sec.sealed = !sec.sealed;
        s.level().playSound(null, s.getX(), s.getY() + s.cls().deck, s.getZ(),
                sec.sealed ? SoundEvents.IRON_DOOR_CLOSE : SoundEvents.IRON_DOOR_OPEN, SoundSource.NEUTRAL, 1.2f, 0.7f);
        syncShipVisuals();
        return sec.sealed
                ? sec.name + " bulkhead doors closed. Flooding & fire contained; " + sec.sys.label.toLowerCase() + " offline."
                : sec.name + " bulkhead doors opened.";
    }

    /** Fire suppression system (Halon/foam): instantly puts out fire in one section (or first burning section if idx < 0). */
    public String suppress(int idx) {
        ensureInit();
        if (idx < 0 || idx >= secs.length || secs[idx].fire <= 0) {
            idx = -1;
            for (int i = 0; i < secs.length; i++) if (secs[i].fire > 0) { idx = i; break; }
        }
        if (idx < 0) return "No fires burning aboard.";
        if (suppressCharges <= 0) return "No fire suppression charges left. Refill at a harbor.";
        suppressCharges--;
        Section sec = secs[idx];
        sec.fire = 0;
        s.level().playSound(null, s.getX(), s.getY() + s.cls().deck, s.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 1.5f, 0.9f);
        syncShipVisuals();
        return "Fire suppression discharged in " + sec.name + " (" + suppressCharges + "/" + maxSuppress + " left).";
    }

    /** Legacy manual fire fighting hook (PUTOUT): removes 1 fire level from the hottest burning compartment. */
    public boolean fightOneFire() {
        ensureInit();
        int best = -1;
        for (int i = 0; i < secs.length; i++) if (secs[i].fire > 0 && (best < 0 || secs[i].fire > secs[best].fire)) best = i;
        if (best < 0) return false;
        secs[best].fire--;
        syncShipVisuals();
        return true;
    }

    public String togglePump() {
        pumpsOn = !pumpsOn;
        return pumpsOn ? "Bilge pumps running." : "Bilge pumps stopped.";
    }

    public String toggleAuto() {
        autoDc = !autoDc;
        return autoDc ? "Automatic damage control ON (fires -> critical flood -> repair)." : "Automatic damage control OFF.";
    }

    public String assignRepair(int idx) {
        ensureInit();
        if (idx < 0 || idx >= secs.length) { repairTarget = -1; return "Repair team standing by."; }
        if (repairSupplies <= 0) return "No repair supplies left aboard. Resupply at harbor or by RHIB.";
        Section sec = secs[idx];
        if (sec.fire > 0) return "Put out the fire in " + sec.name + " before repairing it.";
        if (sec.breach <= 0.1f && sec.integrity >= 60f) return sec.name + " is already patched to sea limit (60 %). Full repair needs a harbor.";
        repairTarget = idx;
        return "Repair team sent to " + sec.name + ".";
    }

    /** Add repair kits delivered by a RHIB or harbor. */
    public int addSupplies(int kits) {
        ensureInit();
        int add = Math.min(kits, maxSupplies - repairSupplies);
        repairSupplies += add;
        return add;
    }

    /** Full restoration at a friendly harbor (or /indc ship supply). */
    public void dockRestore() {
        ensureInit();
        for (Section sec : secs) { sec.integrity = 100f; sec.breach = 0f; sec.fire = 0; sec.sealed = false; }
        suppressCharges = maxSuppress;
        repairSupplies = maxSupplies;
        repairTarget = -1;
        syncShipVisuals();
    }

    // ---------------------------------------------------------------- server 1-second tick
    /** Called once per second (every 20 ticks) from ShipOps. */
    public void tick(int tickCount, boolean hasEngineer) {
        ensureInit();
        float eastMul = eastBloc ? 1.35f : usBloc ? 0.82f : 1.0f;
        float engMul = hasEngineer ? 1.6f : 1.0f;

        // 1. Water ingress, bilge pumps, fire burning & slow spread
        float[] addFlood = new float[secs.length];
        int[] addFire = new int[secs.length];

        for (int i = 0; i < secs.length; i++) {
            Section sec = secs[i];
            // Flooding physics
            if (sec.breach > 0f) {
                float ingress = (sec.sealed ? 0.35f : 1.35f) * eastMul;
                if (sec.integrity < 40f) ingress *= 1.3f;
                float drain = pumpsOn && !sec.sealed ? (1.1f * engMul) : 0f;
                sec.breach = Mth.clamp(sec.breach + ingress - drain, 0f, 100f);
                // Spread to adjacent unsealed compartments if breach > 45
                if (!sec.sealed && sec.breach > 45f) {
                    if (i > 0 && !secs[i - 1].sealed) addFlood[i - 1] += 0.65f * eastMul;
                    if (i + 1 < secs.length && !secs[i + 1].sealed) addFlood[i + 1] += 0.65f * eastMul;
                }
            }
            // Fire physics
            if (sec.fire > 0) {
                sec.integrity = Math.max(0f, sec.integrity - sec.fire * 0.45f * eastMul);
                if (sec.sealed) {
                    // Oxygen starvation smothers fire in a sealed compartment
                    if (tickCount % (eastBloc ? 160 : 100) == 0) sec.fire = Math.max(0, sec.fire - 1);
                } else {
                    // Spread to adjacent unsealed compartment slowly
                    if (sec.fire >= 2 && s.getRandom().nextFloat() < 0.04f * eastMul) {
                        int adj = s.getRandom().nextBoolean() ? i - 1 : i + 1;
                        if (adj >= 0 && adj < secs.length && !secs[adj].sealed && secs[adj].fire < 2) addFire[adj]++;
                    }
                    // Natural/engineer suppression
                    if (tickCount % (hasEngineer ? 140 : 500) == 0) sec.fire = Math.max(0, sec.fire - 1);
                }
            }
        }
        for (int i = 0; i < secs.length; i++) {
            secs[i].breach = Mth.clamp(secs[i].breach + addFlood[i], 0f, 100f);
            secs[i].fire = Math.min(3, secs[i].fire + addFire[i]);
        }

        // 2. Automatic Damage Control priority: 1) Suppress fires, 2) Seal critical floods (>75%), 3) Assign repair team
        if (autoDc && autoCd-- <= 0) {
            autoCd = hasEngineer ? 2 : 4;
            // Priority 1: Fire suppression (suppress hottest burning compartment first)
            int hot = -1;
            for (int i = 0; i < secs.length; i++) {
                if (secs[i].fire > 0 && (hot < 0 || secs[i].fire > secs[hot].fire)) hot = i;
            }
            if (hot >= 0 && suppressCharges > 0) suppress(hot);
            // Priority 2: Seal critically flooded compartments (> 75%) to prevent sinking
            for (Section sec : secs) {
                if (!sec.sealed && sec.breach >= 75f) { sec.sealed = true; break; }
            }
            // Priority 3: Auto-select repair target
            if (repairTarget < 0 && repairSupplies > 0) {
                int best = -1; float score = 0f;
                for (int i = 0; i < secs.length; i++) {
                    Section sec = secs[i];
                    if (sec.fire > 0) continue;
                    float need = sec.breach * 1.5f + Math.max(0f, 60f - sec.integrity);
                    if (need > score) { score = need; best = i; }
                }
                if (best >= 0 && score > 2f) repairTarget = best;
            }
        }

        // 3. Field repair team at sea (up to 60 % section integrity, patches breaches, heals ship hull up to 60 % or 80 % with engineer)
        if (repairTarget >= 0 && repairTarget < secs.length) {
            Section sec = secs[repairTarget];
            if (sec.fire > 0 || repairSupplies <= 0) {
                repairTarget = -1;
            } else {
                boolean work = false;
                if (sec.breach > 0f) {
                    sec.breach = Math.max(0f, sec.breach - 5.5f * engMul);
                    work = true;
                }
                if (sec.integrity < 60f) {
                    sec.integrity = Math.min(60f, sec.integrity + 3.5f * engMul);
                    work = true;
                }
                if (work) {
                    // Patch ship hull slightly up to 60 % at sea
                    float seaCap = s.maxHealth() * (hasEngineer ? 0.7f : 0.6f);
                    if (s.health() < seaCap) s.setHealth(Math.min(seaCap, s.health() + s.maxHealth() * 0.012f * engMul));
                    // Consume 1 repair supply every ~4 repair ticks
                    if (tickCount % 80 == 0) repairSupplies = Math.max(0, repairSupplies - 1);
                } else {
                    if (sec.sealed && sec.breach <= 1f && sec.fire == 0) sec.sealed = false;
                    repairTarget = -1;
                }
            }
        }

        syncShipVisuals();

        // 4. Sinking check from catastrophic flooding
        if (criticalFlood() && !s.sinking()) {
            s.setHealth(0);
            s.takeShellHit(1f, "", null); // triggers WarShip.startSinking() cleanly
        }
    }

    private void syncShipVisuals() {
        s.setDcState(extraDraft(), listDeg());
    }

    // ---------------------------------------------------------------- NBT save/load & UI state
    public void save(CompoundTag parent) {
        ensureInit();
        CompoundTag t = new CompoundTag();
        t.putInt("sup", suppressCharges);
        t.putInt("kits", repairSupplies);
        t.putBoolean("pump", pumpsOn);
        t.putBoolean("auto", autoDc);
        t.putInt("rt", repairTarget);
        ListTag l = new ListTag();
        for (Section sec : secs) {
            CompoundTag c = new CompoundTag();
            c.putFloat("i", sec.integrity);
            c.putFloat("b", sec.breach);
            c.putByte("f", (byte) sec.fire);
            c.putBoolean("s", sec.sealed);
            l.add(c);
        }
        t.put("secs", l);
        parent.put("DC", t);
    }

    public void load(CompoundTag parent) {
        ensureInit();
        if (!parent.contains("DC")) return;
        CompoundTag t = parent.getCompound("DC");
        suppressCharges = Mth.clamp(t.getInt("sup"), 0, maxSuppress);
        repairSupplies = Mth.clamp(t.getInt("kits"), 0, maxSupplies);
        pumpsOn = !t.contains("pump") || t.getBoolean("pump");
        autoDc = t.getBoolean("auto");
        repairTarget = t.contains("rt") ? t.getInt("rt") : -1;
        ListTag l = t.getList("secs", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(secs.length, l.size()); i++) {
            CompoundTag c = l.getCompound(i);
            secs[i].integrity = Mth.clamp(c.getFloat("i"), 0f, 100f);
            secs[i].breach = Mth.clamp(c.getFloat("b"), 0f, 100f);
            secs[i].fire = Mth.clamp(c.getByte("f"), 0, 3);
            secs[i].sealed = c.getBoolean("s");
        }
        syncShipVisuals();
    }

    public void writeState(CompoundTag out) {
        ensureInit();
        CompoundTag t = new CompoundTag();
        t.putInt("sup", suppressCharges);
        t.putInt("supMax", maxSuppress);
        t.putInt("kits", repairSupplies);
        t.putInt("kitsMax", maxSupplies);
        t.putBoolean("pump", pumpsOn);
        t.putBoolean("auto", autoDc);
        t.putInt("rt", repairTarget);
        t.putInt("flood", Math.round(floodFrac() * 100f));
        t.putFloat("eng", (float) engineFactor());
        t.putFloat("rad", (float) radarFactor());
        ListTag l = new ListTag();
        for (Section sec : secs) {
            CompoundTag c = new CompoundTag();
            c.putString("n", sec.name);
            c.putString("sys", sec.sys.label);
            c.putInt("i", Math.round(sec.integrity));
            c.putInt("b", Math.round(sec.breach));
            c.putByte("f", (byte) sec.fire);
            c.putBoolean("s", sec.sealed);
            c.putBoolean("ok", sec.operational());
            l.add(c);
        }
        t.put("secs", l);
        out.put("dc", t);
    }
}
