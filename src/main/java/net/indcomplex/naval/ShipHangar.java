/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.aviation.Airports;
import net.indcomplex.aviation.Ap;
import net.indcomplex.business.Business;
import net.indcomplex.campus.CampusData;
import net.indcomplex.campus.Order;
import net.indcomplex.core.Hooks;
import net.indcomplex.milbase.BaseData;
import net.indcomplex.military.Mil;
import net.indcomplex.military.MilData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class ShipHangar {
    public enum HeliKind {
        WEST("navy_heli_w", "Petrel"),
        EUROPE("navy_heli_n", "Skua"),
        EAST("navy_heli_e", "Iron Tern");
        public final String mesh, name;
        HeliKind(String mesh, String name) { this.mesh = mesh; this.name = name; }
        public static HeliKind byIndex(int i) { HeliKind[] v = values(); return v[Math.floorMod(i, v.length)]; }
    }

    public static final int EMPTY = 0, STOWED = 1, ROLLING_OUT = 2, ON_DECK = 3, AIRBORNE = 4, ROLLING_IN = 5;
    public static final String[] STATE_NAME = {"Empty", "Stowed in hangar", "Rolling out", "On flight deck", "Airborne", "Stowing"};

    public static final int ORD_PATROL = 0, ORD_SCOUT = 1, ORD_ESCORT = 2, ORD_ATTACK = 3, ORD_RTB = 4, ORD_CHARTER = 5, ORD_CHARTER_WAIT = 6;
    public static final String[] ORD_NAME = {"Patrol", "Scout", "Escort", "Attack", "Return & stow", "Charter flight", "Waiting at pad"};

    /** One friendly landing destination for shipboard helicopter charter flights. */
    public record CharterDest(String name, String category, int x, int y, int z, int dist) {}

    public static final class Slot {
        public HeliKind kind = HeliKind.WEST;
        public int state = STOWED;
        public float progress = 0f; // 0 = stowed inside hangar (folded), 1 = out on flight deck (unfolded)
        public float fuel = 1000f;
        public float health = 100f;
        public int order = ORD_PATROL;
        public int orderX, orderZ;
        public UUID entityId;
        public boolean insured = true;
    }

    private final FleetShip s;
    private Slot[] slots;
    // RHIB bay
    public int rhibCap = 1;
    public int rhibStowed = 1;
    public final List<UUID> rhibIds = new ArrayList<>();
    // Life rafts
    public int raftsLeft = 4;
    private boolean abandoned;

    public ShipHangar(FleetShip s) {
        this.s = s;
        initLayout();
    }

    public static int heliCapacity(WarClass c) {
        return switch (c) {
            case CG_W, DDG_W, CG_E -> 2; // Twin hangar bays
            case FFG_W, LCS_W, FFG_N, DDG_C, FFG_C -> 1; // Single hangar bay
            default -> 0;
        };
    }

    public static int rhibCapacity(WarClass c) {
        return switch (c) {
            case CG_W, DDG_W, CG_E, FFG_N, FFG_C, COR_G -> 2;
            case FFG_W, LCS_W, DDG_C -> 1;
            default -> 0;
        };
    }

    public static HeliKind defaultKind(WarClass c) {
        if (c.isEast()) return HeliKind.EAST;
        if (c.isEurope()) return HeliKind.EUROPE;
        return HeliKind.WEST;
    }

    private void initLayout() {
        WarClass c = s.cls();
        int cap = heliCapacity(c);
        HeliKind def = defaultKind(c);
        slots = new Slot[cap];
        for (int i = 0; i < cap; i++) {
            slots[i] = new Slot();
            slots[i].kind = def;
            slots[i].state = STOWED;
            slots[i].progress = 0f;
        }
        rhibCap = rhibCapacity(c);
        rhibStowed = rhibCap;
        raftsLeft = c.hp >= 750f ? 4 : c.hp >= 400f ? 3 : 2;
    }

    public void ensureInit() {
        int want = heliCapacity(s.cls());
        if (slots == null || slots.length != want) initLayout();
    }

    public Slot[] slots() { ensureInit(); return slots; }
    public int capacity() { return slots().length; }

    /** Hangar door index in FleetGeo.doors for bay idx (or first hangar door), or -1 if none. */
    public int hangarDoorIdx(int bay) {
        var doors = s.fleet().doors;
        int first = -1;
        for (int i = 0; i < doors.size(); i++) {
            String n = doors.get(i).name();
            if (!n.contains("hangar")) continue;
            if (first < 0) first = i;
            if (bay == 0 && n.endsWith("_r")) return i;
            if (bay == 1 && n.endsWith("_l")) return i;
        }
        return first;
    }

    /** Hangar door index in FleetGeo.doors, or -1 if this ship has no animated hangar door. */
    public int hangarDoorIdx() { return hangarDoorIdx(-1); }

    /** Boat bay / davit door index in FleetGeo.doors, or -1 if none. */
    public int boatDoorIdx() {
        var doors = s.fleet().doors;
        for (int i = 0; i < doors.size(); i++) if (doors.get(i).name().contains("boat")) return i;
        return -1;
    }

    /** Ship-local stowed position {x, y, z} for helicopter slot i — strictly inside the actual hangar bay! */
    public float[] stowedPos(int i) {
        return switch (s.cls()) {
            case DDG_W -> new float[]{i == 0 ? -3.35f : 3.35f, 7.34f, -30.5f};   // inside hangar_r / hangar_l
            case FFG_W -> new float[]{0f, 8.84f, -29.2f};                         // inside hollow hangar bay
            case CG_W  -> new float[]{i == 0 ? -2.15f : 2.15f, 8.45f, -37.2f};   // inside Zumwalt twin hangars
            case CG_E  -> new float[]{i == 0 ? -2.20f : 2.20f, 8.45f, -40.2f};   // inside Type 055 twin hangars
            case DDG_C -> new float[]{0f, 7.65f, -36.0f};                         // inside Type 052D hangar
            case FFG_N -> new float[]{0f, 7.87f, -21.8f};                         // inside FREMM hangar
            case FFG_C -> new float[]{0f, 6.87f, -26.8f};                         // inside Type 054A hangar
            case LCS_W -> new float[]{-1.85f, 7.57f, -17.0f};                     // inside Freedom LCS hangar
            default -> {
                float hl = s.fleet().length * 0.5f;
                float sx = heliCapacity(s.cls()) > 1 ? (i == 0 ? -2.1f : 2.1f) : 0f;
                yield new float[]{sx, s.fleet().deck, -hl * 0.62f};
            }
        };
    }

    /** Ship-local takeoff / landing pad position {x, y, z} on the aft flight deck. */
    public float[] deckPos(int i) {
        return switch (s.cls()) {
            case DDG_W -> new float[]{0f, 7.34f, -45.5f};
            case FFG_W -> new float[]{0f, 8.84f, -44.2f};
            case CG_W  -> new float[]{0f, 8.25f, -55.0f};
            case CG_E  -> new float[]{0f, 8.40f, -54.0f};
            case DDG_C -> new float[]{0f, 7.65f, -47.0f};
            case FFG_N -> new float[]{0f, 7.87f, -40.5f};
            case FFG_C -> new float[]{0f, 6.87f, -39.5f};
            case LCS_W -> new float[]{0f, 7.57f, -34.0f};
            default -> {
                float hl = s.fleet().length * 0.5f;
                yield new float[]{0f, s.fleet().deck, -hl * 0.82f};
            }
        };
    }

    /** World coordinates of the aft flight deck landing pad. */
    public Vec3 deckWorld(int i) {
        float[] p = deckPos(i);
        return DeckPhysics.world(s, p[0], p[1], p[2]);
    }

    // ---------------------------------------------------------------- helicopter actions
    public String toggleHangarDoor() {
        var doors = s.fleet().doors;
        int first = hangarDoorIdx();
        if (first < 0) return "This ship has open deck bays (no hangar door).";
        int next = s.door(first) == 0 ? doors.get(first).stages() : 0;
        for (int i = 0; i < doors.size(); i++) if (doors.get(i).name().contains("hangar")) s.setDoor(i, next > 0 ? doors.get(i).stages() : 0);
        s.level().playSound(null, s.getX(), s.getY() + s.fleet().deck, s.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.NEUTRAL, 1.2f, 0.6f);
        return next > 0 ? "Hangar door opening." : "Hangar door closing.";
    }

    private void openBayDoor(int idx) {
        int hd = hangarDoorIdx(idx);
        if (hd >= 0 && s.door(hd) == 0) s.setDoor(hd, s.fleet().doors.get(hd).stages());
    }

    private void closeBayDoor(int idx) {
        int hd = hangarDoorIdx(idx);
        if (hd >= 0) s.setDoor(hd, 0);
    }

    public String rollOut(int idx) {
        ensureInit();
        if (idx < 0 || idx >= slots.length) return "Invalid helicopter bay.";
        if (!s.ops.dc.systemOperational(DamageControl.Sys.HANGAR)) return "Hangar compartment is damaged or sealed.";
        Slot sl = slots[idx];
        if (sl.state == EMPTY) return "Bay " + (idx + 1) + " is empty. Restore at a harbor.";
        if (sl.state == AIRBORNE) return sl.kind.name + " is already airborne.";
        if (sl.state == ON_DECK) return sl.kind.name + " is already on the flight deck.";
        // Check if another helicopter occupies the takeoff spot on DDG
        for (int k = 0; k < slots.length; k++) {
            if (k != idx && (slots[k].state == ROLLING_OUT || slots[k].state == ON_DECK || slots[k].state == ROLLING_IN)) {
                return "Flight deck is occupied by bay " + (k + 1) + ". Launch or stow it first.";
            }
        }
        openBayDoor(idx);
        sl.state = ROLLING_OUT;
        s.level().playSound(null, s.getX(), s.getY() + s.fleet().deck, s.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.NEUTRAL, 1.0f, 0.7f);
        syncVis();
        return "Opening hangar and rolling " + sl.kind.name + " out onto the flight deck.";
    }

    public String launch(int idx, int order, int ox, int oz, ServerPlayer by, boolean playerPilot) {
        ensureInit();
        if (idx < 0 || idx >= slots.length) return "Invalid helicopter bay.";
        if (!s.ops.dc.systemOperational(DamageControl.Sys.HANGAR)) return "Hangar compartment is damaged or sealed.";
        Slot sl = slots[idx];
        if (sl.state == EMPTY) return "Bay " + (idx + 1) + " is empty.";
        if (sl.state == AIRBORNE) return orderHeli(idx, order, ox, oz);
        if (!playerPilot && !s.ops.has(ShipOps.PILOT)) return "Hire an air crew pilot on the Crew page first, or click Fly yourself.";
        if (sl.state == STOWED || sl.state == ROLLING_IN) {
            // Auto-roll out cleanly first if player clicked Launch directly
            openBayDoor(idx);
            sl.progress = 1f;
            sl.state = ON_DECK;
        }
        if (!(s.level() instanceof ServerLevel lv)) return "Cannot launch here.";
        NavalHeli heli = Naval.NAVAL_HELI.get().create(lv);
        if (heli == null) return "Could not spawn helicopter.";
        Vec3 pad = deckWorld(idx);
        heli.moveTo(pad.x, pad.y + 0.05, pad.z, s.getYRot() + 180f, 0f);
        heli.configure(s, idx, sl.kind, sl.health, sl.fuel, playerPilot ? ORD_PATROL : order, ox, oz, !playerPilot);
        if (!lv.addFreshEntity(heli)) return "Flight deck blocked.";
        sl.entityId = heli.getUUID();
        sl.state = AIRBORNE;
        sl.order = order;
        sl.orderX = ox;
        sl.orderZ = oz;
        sl.progress = 1f;
        if (playerPilot && by != null) {
            by.stopRiding();
            by.startRiding(heli);
        }
        syncVis();
        return playerPilot ? "You are at the controls of " + sl.kind.name + "." : sl.kind.name + " launched on " + ORD_NAME[Mth.clamp(order, 0, ORD_NAME.length - 1)] + ".";
    }

    public String orderHeli(int idx, int order, int ox, int oz) {
        ensureInit();
        if (idx < 0 || idx >= slots.length) return "Invalid helicopter bay.";
        Slot sl = slots[idx];
        if (sl.state != AIRBORNE) return sl.kind.name + " is not airborne.";
        order = Mth.clamp(order, ORD_PATROL, ORD_RTB);
        sl.order = order;
        if (order == ORD_SCOUT) { sl.orderX = ox; sl.orderZ = oz; }
        NavalHeli h = liveHeli(sl);
        if (h != null) h.setMission(order, sl.orderX, sl.orderZ);
        return sl.kind.name + " ordered: " + ORD_NAME[order] + (order == ORD_SCOUT ? " (" + sl.orderX + ", " + sl.orderZ + ")" : "") + ".";
    }

    public String recallAndStow(int idx) {
        ensureInit();
        if (idx < 0 || idx >= slots.length) return "Invalid helicopter bay.";
        Slot sl = slots[idx];
        if (sl.state == EMPTY) return "Bay " + (idx + 1) + " is empty.";
        if (sl.state == STOWED) return sl.kind.name + " is already stowed in the hangar.";
        if (sl.state == AIRBORNE) {
            NavalHeli h = liveHeli(sl);
            if (h == null) {
                // Lost or unloaded: recall safely to stowed
                sl.entityId = null; sl.state = STOWED; sl.progress = 0f;
                syncVis();
                return sl.kind.name + " recovered to hangar.";
            }
            // If sitting right on our aft deck, stow immediately!
            if (h.position().distanceTo(deckWorld(idx)) < 11.0 && h.getDeltaMovement().horizontalDistance() < 0.25) {
                h.ejectPassengers();
                landed(h);
                return "Folding blades and stowing " + sl.kind.name + " in the hangar.";
            }
            sl.order = ORD_RTB;
            h.setMission(ORD_RTB, 0, 0);
            return sl.kind.name + " returning to the flight deck to stow.";
        }
        openBayDoor(idx);
        sl.state = ROLLING_IN;
        syncVis();
        return "Folding blades and rolling " + sl.kind.name + " into the hangar.";
    }

    /** Called by NavalHeli when it touches down on the flight deck to stow. */
    public void landed(NavalHeli h) {
        ensureInit();
        int idx = Mth.clamp(h.bayIndex(), 0, slots.length - 1);
        Slot sl = slots[idx];
        sl.fuel = h.fuel();
        sl.health = h.health();
        sl.entityId = null;
        sl.state = ROLLING_IN;
        sl.progress = 1f;
        openBayDoor(idx);
        h.discard();
        syncVis();
    }

    // ---------------------------------------------------------------- helicopter charter transport
    /** Lists friendly airports, military bases, naval bases/ports, and the player's own bases/helipads for charter flights. */
    public List<CharterDest> charterDestinations(ServerPlayer p) {
        List<CharterDest> out = new ArrayList<>();
        if (!(s.level() instanceof ServerLevel lv)) return out;
        var sv = lv.getServer();
        ServerLevel ow = sv.overworld();
        long now = lv.getGameTime();
        double sx = s.getX(), sz = s.getZ();

        // 1. Friendly Country Airports
        for (Ap a : Airports.all()) {
            if (a == null || a.isPark()) continue;
            if (p != null && a.nation != null && !a.nation.isEmpty()
                    && (Mil.hostile(p, a.nation) || NavalWar.hostileTo(p, a.nation, now))) continue;
            int ax = a.intl() ? a.wx(160, 65) : a.wx(64, 24);
            int az = a.intl() ? a.wz(160, 65) : a.wz(64, 24);
            String label = (a.name != null && !a.name.isEmpty()) ? a.name : (a.town != null && !a.town.isEmpty() ? a.town + " Airport" : a.id);
            addDest(out, label, "Airport", ax, Math.max(64, a.y), az, sx, sz);
        }

        // 2. Friendly Military Bases
        for (MilData.Site site : MilData.get(ow).sites) {
            if (site == null || site.center == null) continue;
            if (p != null && site.nation != null && !site.nation.isEmpty()
                    && (Mil.hostile(p, site.nation) || NavalWar.hostileTo(p, site.nation, now))) continue;
            BlockPos pad = site.airSpawn != null ? site.airSpawn : site.center.above(1);
            addDest(out, site.name(), "Mil Base", pad.getX(), Math.max(64, pad.getY()), pad.getZ(), sx, sz);
        }

        // 3. Friendly Naval Bases / Ports
        for (NavalData.Port port : NavalData.get(lv).ports.values()) {
            if (port == null || port.pos == null) continue;
            BlockPos pad = port.hasLayout() ? port.dockBlock().above(1) : port.pos.above(1);
            if (p != null) {
                String nat = Hooks.nationAt.at(lv, port.pos);
                if (nat != null && !nat.isEmpty() && (Mil.hostile(p, nat) || NavalWar.hostileTo(p, nat, now))) continue;
            }
            addDest(out, port.name, "Naval Base", pad.getX(), Math.max(64, pad.getY()), pad.getZ(), sx, sz);
        }

        // 4. Player's own built bases, helipads & shipyards (CampusData + BaseData)
        if (p != null) {
            for (Order o : CampusData.get(sv).orders.values()) {
                if (o == null || o.state != Order.State.DONE || o.cleared || o.account == null) continue;
                boolean mine = p.getUUID().equals(o.account.player())
                        || (o.account.bizId() != null && !o.account.bizId().isEmpty() && Business.isMember(o.account.bizId(), p.getUUID()));
                if (!mine) continue;
                String pre = (o.preset == null ? "" : o.preset).toLowerCase(Locale.ROOT);
                boolean padLike = pre.contains("heli") || pre.contains("mil") || pre.contains("base")
                        || pre.contains("dock") || pre.contains("ship") || pre.contains("air") || pre.contains("hq");
                if (!padLike && !o.slots.isEmpty()) {
                    for (var sl : o.slots) {
                        String nm = (sl.piece == null ? "" : sl.piece).toLowerCase(Locale.ROOT);
                        if (nm.contains("heli") || nm.contains("pad") || nm.contains("dock") || nm.contains("ship") || nm.contains("mil")) { padLike = true; break; }
                    }
                }
                if (!padLike) continue;
                int cx = (o.x0 + o.x1) / 2, cz = (o.z0 + o.z1) / 2;
                String label = (o.firm != null && !o.firm.isEmpty() ? o.firm + " " : "My ") + (pre.isEmpty() ? "Base" : pre.replace('_', ' '));
                addDest(out, label, "Own Base", cx, Math.max(64, o.floorY + 1), cz, sx, sz);
            }
            for (BaseData.Post post : BaseData.get(sv).posts.values()) {
                if (post == null || post.at == null || !p.getUUID().equals(post.owner)) continue;
                addDest(out, "My Helipad / Base", "Own Base", post.at.getX(), Math.max(64, post.at.getY() + 1), post.at.getZ(), sx, sz);
            }
        }

        out.sort(Comparator.comparingInt(CharterDest::dist));
        return out.size() > 24 ? new ArrayList<>(out.subList(0, 24)) : out;
    }

    private static void addDest(List<CharterDest> list, String name, String cat, int x, int y, int z, double sx, double sz) {
        if (name == null || name.isBlank()) name = cat;
        for (CharterDest d : list) {
            if (Math.hypot(d.x - x, d.z - z) < 40.0) return;
        }
        int dist = (int) Math.round(Math.hypot(x - sx, z - sz));
        list.add(new CharterDest(name, cat, x, y, z, dist));
    }

    /** Dispatch a charter flight by index into charterDestinations(p) (or explicit coords fallback). */
    public String charterByIndex(int slotIdx, int destIdx, int fx, int fz, ServerPlayer p) {
        List<CharterDest> list = charterDestinations(p);
        if (destIdx >= 0 && destIdx < list.size()) {
            CharterDest d = list.get(destIdx);
            return charter(slotIdx, d.x, d.y, d.z, d.name, p);
        }
        if (fx != 0 || fz != 0) return charter(slotIdx, fx, 66, fz, "Charter Pad (" + fx + ", " + fz + ")", p);
        return "No friendly destination selected.";
    }

    /** Launches a shipboard helicopter with hired Naval Aviator flying the player to a friendly destination. */
    public String charter(int slotIdx, int dx, int dy, int dz, String destName, ServerPlayer p) {
        ensureInit();
        if (slots.length == 0) return "This ship has no helicopter hangar.";
        if (!s.ops.dc.systemOperational(DamageControl.Sys.HANGAR)) return "Hangar compartment is damaged or sealed.";
        if (!s.ops.has(ShipOps.PILOT)) return "Hire an Air crew (pilot) on the Crew page for charter flights.";
        int idx = slotIdx;
        if (idx < 0 || idx >= slots.length) {
            idx = -1;
            for (int i = 0; i < slots.length; i++) if (slots[i].state == ON_DECK) { idx = i; break; }
            if (idx < 0) for (int i = 0; i < slots.length; i++) if (slots[i].state == STOWED || slots[i].state == ROLLING_OUT) { idx = i; break; }
            if (idx < 0) return "No shipboard helicopter is ready in the hangar.";
        }
        Slot sl = slots[idx];
        if (sl.state == EMPTY) return "Bay " + (idx + 1) + " is empty. Restore at a harbor.";
        if (sl.state == AIRBORNE) return sl.kind.name + " is already airborne. Recall & stow first.";
        if (!(s.level() instanceof ServerLevel lv)) return "Cannot launch here.";
        openBayDoor(idx);
        sl.progress = 1f;
        sl.state = ON_DECK;
        NavalHeli heli = Naval.NAVAL_HELI.get().create(lv);
        if (heli == null) return "Could not spawn helicopter.";
        Vec3 pad = deckWorld(idx);
        heli.moveTo(pad.x, pad.y + 0.08, pad.z, s.getYRot() + 180f, 0f);
        heli.configure(s, idx, sl.kind, sl.health, sl.fuel, ORD_CHARTER, dx, dz, true);
        heli.configureCharter(destName == null || destName.isBlank() ? "Friendly Pad" : destName, Math.max(64, dy));
        if (!lv.addFreshEntity(heli)) return "Flight deck blocked.";
        sl.entityId = heli.getUUID();
        sl.state = AIRBORNE;
        sl.order = ORD_CHARTER;
        sl.orderX = dx;
        sl.orderZ = dz;
        sl.progress = 1f;
        if (p != null) {
            p.stopRiding();
            p.startRiding(heli);
            p.displayClientMessage(Component.literal("Naval Aviator lifting off for " + heli.destName() + " — sit back and enjoy the flight!"), false);
        }
        syncVis();
        return "Charter flight lifting off for " + heli.destName() + ".";
    }

    /** Switch helicopter bloc type at harbor (West Petrel, Europe Skua, East Iron Tern). */
    public String setKind(int idx, int kindIdx) {
        ensureInit();
        if (idx < 0 || idx >= slots.length) return "Invalid bay.";
        if (!s.ops.docked()) return "Come within 150 blocks of a harbor master to swap helicopter models.";
        Slot sl = slots[idx];
        if (sl.state == AIRBORNE) return "Recall the helicopter before swapping.";
        sl.kind = HeliKind.byIndex(kindIdx);
        if (sl.state == EMPTY) { sl.state = STOWED; sl.progress = 0f; sl.health = 100f; sl.fuel = 1000f; }
        syncVis();
        return "Bay " + (idx + 1) + " equipped with " + sl.kind.name + ".";
    }

    public NavalHeli liveHeli(Slot sl) {
        if (sl.entityId == null || !(s.level() instanceof ServerLevel lv)) return null;
        Entity e = lv.getEntity(sl.entityId);
        return e instanceof NavalHeli h && !h.isRemoved() ? h : null;
    }

    /** Collect all airborne NavalHelis owned by this ship (for radar sharing). */
    public List<NavalHeli> airborneHelis() {
        ensureInit();
        List<NavalHeli> out = new ArrayList<>();
        for (Slot sl : slots) {
            if (sl.state == AIRBORNE) {
                NavalHeli h = liveHeli(sl);
                if (h != null) out.add(h);
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- RHIB bay / davit
    public String deployRhib(ServerPlayer by) {
        ensureInit();
        if (rhibCap <= 0) return "This ship carries no RHIBs.";
        if (rhibStowed <= 0) return "All RHIBs are already deployed.";
        if (!(s.level() instanceof ServerLevel lv)) return "Cannot deploy here.";
        int bd = boatDoorIdx();
        if (bd >= 0) s.setDoor(bd, s.fleet().doors.get(bd).stages());
        RhibEntity rhib = Naval.RHIB.get().create(lv);
        if (rhib == null) return "Could not deploy RHIB.";
        // Lower beside port/starboard davit in the water
        double side = (rhibCap - rhibStowed) % 2 == 0 ? -1.0 : 1.0;
        double lx = side * (s.cls().half + 4.0);
        double lz = -18.3;
        Vec3 at = DeckPhysics.world(s, lx, s.cls().draft - 0.1, lz);
        rhib.moveTo(at.x, at.y, at.z, s.getYRot(), 0f);
        rhib.setOwner(s.owner() != null ? s.owner() : (by != null ? by.getUUID() : UUID.randomUUID()), s.company());
        rhib.setParentShip(s.getUUID());
        if (!lv.addFreshEntity(rhib)) return "Water beside the davit is blocked.";
        rhibStowed--;
        rhibIds.add(rhib.getUUID());
        lv.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, 1.5f, 0.8f);
        NavalWar.fx(lv, ParticleTypes.SPLASH, at.x, at.y + 0.5, at.z, 18, 1.2, 0.3, 1.2, 0.15);
        syncVis();
        return "RHIB lowered into the water (" + rhibStowed + "/" + rhibCap + " left in davits).";
    }

    public String recoverRhib(ServerPlayer by) {
        ensureInit();
        if (rhibStowed >= rhibCap) return "All RHIBs are already stowed aboard.";
        if (!(s.level() instanceof ServerLevel lv)) return "Cannot recover here.";
        // Find nearest deployed RHIB belonging to this ship (or owned by same player) within 32 blocks
        RhibEntity found = null;
        double best = 32.0 * 32.0;
        for (RhibEntity r : lv.getEntitiesOfClass(RhibEntity.class, s.getBoundingBox().inflate(s.cls().len * 0.6 + 32, 16, s.cls().len * 0.6 + 32))) {
            if (r.isRemoved()) continue;
            boolean mine = s.getUUID().equals(r.parentShip()) || (s.owner() != null && s.owner().equals(r.owner()));
            if (!mine) continue;
            double d = r.distanceToSqr(s);
            if (d < best) { best = d; found = r; }
        }
        if (found == null) return "Bring the RHIB within 30 blocks of the ship to hoist it aboard.";
        int transferred = found.takeSupplies();
        if (transferred > 0) s.ops.dc.addSupplies(transferred);
        found.ejectPassengers();
        rhibIds.remove(found.getUUID());
        found.discard();
        rhibStowed = Math.min(rhibCap, rhibStowed + 1);
        int bd = boatDoorIdx();
        if (bd >= 0 && rhibStowed == rhibCap) s.setDoor(bd, 0);
        lv.playSound(null, s.getX(), s.getY() + s.fleet().deck, s.getZ(), SoundEvents.PISTON_CONTRACT, SoundSource.NEUTRAL, 1.2f, 0.7f);
        syncVis();
        return "RHIB hoisted aboard." + (transferred > 0 ? " Transferred " + transferred + " repair kits." : "");
    }

    // ---------------------------------------------------------------- Abandon ship / Life rafts
    public String abandonShip(ServerPlayer by, boolean autoOnSink) {
        if (!(s.level() instanceof ServerLevel lv)) return "";
        if (raftsLeft <= 0 && !autoOnSink) return "All life rafts have already been deployed.";
        int count = Math.max(2, Math.min(raftsLeft > 0 ? raftsLeft : 2, 4));
        raftsLeft = Math.max(0, raftsLeft - count);
        abandoned = true;
        LifeRaftEntity first = null;
        for (int i = 0; i < count; i++) {
            double side = (i % 2 == 0 ? 1.0 : -1.0);
            double lx = side * (s.cls().half + 5.0 + (i / 2) * 2.0);
            double lz = -8.0 - (i / 2) * 14.0;
            Vec3 at = DeckPhysics.world(s, lx, s.cls().draft, lz);
            LifeRaftEntity raft = Naval.LIFE_RAFT.get().create(lv);
            if (raft == null) continue;
            raft.moveTo(at.x, at.y, at.z, s.getYRot() + (float) (side * 45), 0f);
            if (s.owner() != null) raft.setOwner(s.owner(), s.company());
            if (lv.addFreshEntity(raft)) {
                if (first == null) first = raft;
                NavalWar.fx(lv, ParticleTypes.SPLASH, at.x, at.y + 0.4, at.z, 16, 1.0, 0.3, 1.0, 0.12);
                NavalWar.fx(lv, ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y + 0.8, at.z, 6, 0.3, 0.2, 0.3, 0.03);
            }
        }
        lv.playSound(null, s.getX(), s.getY() + s.cls().deck, s.getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, 2.2f, 0.75f);
        if (by != null && first != null && !autoOnSink) {
            by.stopRiding();
            by.startRiding(first);
        }
        return "Abandon ship! " + count + " life rafts deployed.";
    }

    /** Called once when the ship starts sinking: auto-drop life rafts and preserve insured stowed helicopters. */
    public void onShipSink() {
        if (!abandoned) abandonShip(null, true);
        ensureInit();
        for (Slot sl : slots) {
            if (sl.state == AIRBORNE) {
                NavalHeli h = liveHeli(sl);
                if (h != null) h.setMission(ORD_PATROL, s.getBlockX(), s.getBlockZ());
            }
        }
    }

    // ---------------------------------------------------------------- tick
    public void tick() {
        ensureInit();
        boolean dirty = false;
        float rollStep = s.ops.has(ShipOps.FLIGHTOPS) ? 0.045f : 0.025f;
        for (int i = 0; i < slots.length; i++) {
            Slot sl = slots[i];
            if (sl.state == ROLLING_OUT) {
                sl.progress = Math.min(1f, sl.progress + rollStep);
                dirty = true;
                if (sl.progress >= 1f) sl.state = ON_DECK;
            } else if (sl.state == ROLLING_IN) {
                sl.progress = Math.max(0f, sl.progress - rollStep);
                dirty = true;
                if (sl.progress <= 0f) {
                    sl.state = STOWED;
                    closeBayDoor(i);
                }
            } else if (sl.state == STOWED) {
                // Refuel & slowly service while stowed in hangar (faster with Flight Deck Officer & Engineer)
                if (s.tickCount % 20 == 0) {
                    if (sl.fuel < 1000f) sl.fuel = Math.min(1000f, sl.fuel + (s.ops.has(ShipOps.FLIGHTOPS) ? 45f : 25f));
                    if (sl.health < 100f) sl.health = Math.min(100f, sl.health + (s.ops.has(ShipOps.ENGINEER) ? 4f : 1.5f));
                }
            } else if (sl.state == AIRBORNE && s.tickCount % 20 == 0) {
                NavalHeli h = liveHeli(sl);
                if (h != null) {
                    sl.fuel = h.fuel();
                    sl.health = h.health();
                    sl.order = h.order();
                } else if (s.level() instanceof ServerLevel lv && lv.getServer().getTickCount() > 40) {
                    // Check if entity was destroyed (not just in unloaded chunk); if within loaded area and missing, mark empty/insured
                    if (sl.orderX == 0 && sl.orderZ == 0 || lv.isLoaded(new net.minecraft.core.BlockPos(sl.orderX, 64, sl.orderZ))) {
                        if (h == null && sl.entityId != null && s.tickCount % 100 == 0) {
                            // Keep safe if chunk unloaded; actual destruction notifies via heliDestroyed()
                        }
                    }
                }
            }
        }
        if (dirty || s.tickCount % 40 == 1) syncVis();
    }

    public void heliDestroyed(int idx) {
        ensureInit();
        if (idx < 0 || idx >= slots.length) return;
        Slot sl = slots[idx];
        sl.entityId = null;
        sl.state = EMPTY;
        sl.health = 0f;
        sl.progress = 0f;
        syncVis();
    }

    public void dockRestore() {
        ensureInit();
        for (Slot sl : slots) {
            if (sl.state == EMPTY) { sl.state = STOWED; sl.progress = 0f; }
            sl.fuel = 1000f;
            sl.health = 100f;
        }
        rhibStowed = rhibCap;
        raftsLeft = s.cls().hp >= 750f ? 4 : s.cls().hp >= 400f ? 3 : 2;
        abandoned = false;
        syncVis();
    }

    /** Push compact visual tag to FleetShip synced entityData so FleetModel draws parked/rolling helis & davit state. */
    public void syncVis() {
        ensureInit();
        CompoundTag t = new CompoundTag();
        t.putInt("rhib", rhibStowed);
        ListTag l = new ListTag();
        for (int i = 0; i < slots.length; i++) {
            Slot sl = slots[i];
            CompoundTag c = new CompoundTag();
            c.putByte("k", (byte) sl.kind.ordinal());
            c.putByte("s", (byte) sl.state);
            c.putFloat("p", sl.progress);
            l.add(c);
        }
        t.put("h", l);
        s.setHangarVis(t);
    }

    // ---------------------------------------------------------------- save / load / UI
    public void save(CompoundTag parent) {
        ensureInit();
        CompoundTag t = new CompoundTag();
        t.putInt("rhib", rhibStowed);
        t.putInt("rafts", raftsLeft);
        t.putBoolean("ab", abandoned);
        ListTag l = new ListTag();
        for (Slot sl : slots) {
            CompoundTag c = new CompoundTag();
            c.putByte("k", (byte) sl.kind.ordinal());
            c.putByte("s", (byte) sl.state);
            c.putFloat("p", sl.progress);
            c.putFloat("f", sl.fuel);
            c.putFloat("h", sl.health);
            c.putByte("o", (byte) sl.order);
            c.putInt("ox", sl.orderX);
            c.putInt("oz", sl.orderZ);
            if (sl.entityId != null) c.putUUID("e", sl.entityId);
            l.add(c);
        }
        t.put("slots", l);
        parent.put("Hangar", t);
    }

    public void load(CompoundTag parent) {
        ensureInit();
        if (!parent.contains("Hangar")) return;
        CompoundTag t = parent.getCompound("Hangar");
        rhibStowed = Mth.clamp(t.getInt("rhib"), 0, rhibCap);
        raftsLeft = Mth.clamp(t.getInt("rafts"), 0, 6);
        abandoned = t.getBoolean("ab");
        ListTag l = t.getList("slots", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(slots.length, l.size()); i++) {
            CompoundTag c = l.getCompound(i);
            Slot sl = slots[i];
            sl.kind = HeliKind.byIndex(c.getByte("k"));
            sl.state = Mth.clamp(c.getByte("s"), EMPTY, ROLLING_IN);
            sl.progress = Mth.clamp(c.getFloat("p"), 0f, 1f);
            sl.fuel = Mth.clamp(c.getFloat("f"), 0f, 1000f);
            sl.health = Mth.clamp(c.getFloat("h"), 0f, 100f);
            sl.order = Mth.clamp(c.getByte("o"), ORD_PATROL, ORD_CHARTER_WAIT);
            sl.orderX = c.getInt("ox");
            sl.orderZ = c.getInt("oz");
            sl.entityId = c.hasUUID("e") ? c.getUUID("e") : null;
        }
        syncVis();
    }

    public void writeState(ServerPlayer p, CompoundTag out) {
        ensureInit();
        CompoundTag t = new CompoundTag();
        int hd = hangarDoorIdx();
        t.putBoolean("hasDoor", hd >= 0);
        t.putBoolean("doorOpen", hd >= 0 && s.door(hd) > 0);
        t.putInt("rhib", rhibStowed);
        t.putInt("rhibCap", rhibCap);
        t.putInt("rafts", raftsLeft);
        t.putBoolean("hangarOk", s.ops.dc.systemOperational(DamageControl.Sys.HANGAR));
        ListTag l = new ListTag();
        for (int i = 0; i < slots.length; i++) {
            Slot sl = slots[i];
            CompoundTag c = new CompoundTag();
            c.putByte("k", (byte) sl.kind.ordinal());
            c.putString("kn", sl.kind.name);
            c.putByte("s", (byte) sl.state);
            c.putString("sn", STATE_NAME[sl.state]);
            c.putInt("fuel", Math.round(sl.fuel / 10f));
            c.putInt("hp", Math.round(sl.health));
            c.putByte("o", (byte) sl.order);
            c.putString("on", ORD_NAME[Mth.clamp(sl.order, 0, ORD_NAME.length - 1)]);
            c.putInt("ox", sl.orderX);
            c.putInt("oz", sl.orderZ);
            NavalHeli h = liveHeli(sl);
            if (h != null) {
                c.putInt("hx", h.getBlockX());
                c.putInt("hz", h.getBlockZ());
                c.putInt("hd", (int) h.distanceTo(s));
            }
            l.add(c);
        }
        t.put("slots", l);
        ListTag dl = new ListTag();
        if (slots.length > 0) {
            for (CharterDest d : charterDestinations(p)) {
                CompoundTag dc = new CompoundTag();
                dc.putString("n", d.name);
                dc.putString("c", d.category);
                dc.putInt("x", d.x);
                dc.putInt("y", d.y);
                dc.putInt("z", d.z);
                dc.putInt("d", d.dist);
                dl.add(dc);
            }
        }
        t.put("dests", dl);
        out.put("hangar", t);
    }
}
