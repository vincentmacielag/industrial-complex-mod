/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.airdef.AirMake;
import net.indcomplex.business.Business;
import net.indcomplex.campus.Account;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Hooks;
import net.indcomplex.core.ModSounds;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.Prices;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ShipOps {
    public static final int HELM = 0, COMBAT = 1, GUN = 2, DEFENCE = 3, CREW = 4, SUPPLY = 5, PATROL = 6, DAMAGE = 7, HANGAR = 8, FLEET = 9, SONAR = 10, TABS = 11;
    public static final String[] TAB = {"Helm", "Combat", "Gun", "Air def", "Crew", "Supply", "Patrol", "Damage", "Hangar", "Fleet", "Sonar"};
    public static final String[] ORDER = {"Astern", "Stop", "Slow ahead", "Half ahead", "Full ahead"};   // order + 1
    private static final double[] SPEED = {-0.3, 0, 0.3, 0.6, 1};
    public static final int CAPTAIN = 0, GUNNERS = 1, OPERATOR = 2, ENGINEER = 3, PILOT = 4, MEDIC = 5, FLIGHTOPS = 6;
    public static final String[] ROLE = {"Captain", "Gunners", "Air defence operator", "Engineer", "Air crew (pilot)", "Ship's Corpsman (medic)", "Flight Deck Officer"};
    static final int[] FEE = {12000, 10000, 12000, 8000, 14000, 9000, 10000};
    /** Weapons. */
    public static final int ASM = 0, CELLS = 1, LAUNCHER = 2, BOW = 3, CLOSE = 4, WEAPONS = 5;
    public static final String[] WEAPON = {"Anti-ship missiles", "Front cells, air defence", "21-round launcher", "Front gun", "Deck guns"};
    static final String[] ROUND = {"anti_ship_missile", "interceptor_missile", "manpads_missile", "cannon_shell", "ammo_can_50"};
    static final int[] PER = {1, 1, 1, 1, 100};   // rounds in one item
    static final int[] RANGE = {ShipMissiles.RANGE, 220, 90, 230, 70}, NEAR = {ShipMissiles.MIN, 25, 8, 12, 0};
    static final int RADAR = 1200, DOCK = 150;
    public static final double SHELL = 3.6;
    public static final int OFF = 0, ASK = 1, AUTO = 2;
    public static final String SINKS = "If she sinks she is gone for good, with her crew. There is no insurance and no money back. You land in the water and keep your things. What was still loaded floats up as items.";
    /** Ships nobody owns: one that hunts the ship on patrol (raider), or only float there to be shot at (target). */
    public static final String RAIDER = "raider", TARGET = "target";
    /** Off switch of everything that shoots or costs money here; steering always works. */
    static boolean on() { return net.indcomplex.core.Lanes.on("shipcombat"); }
    static final String CLOSED = "Ship weapons and services are switched off on this server.";
    static boolean ours(String f) { return RAIDER.equals(f) || TARGET.equals(f); }

    private final FleetShip s;
    public final DamageControl dc;
    public final ShipHangar hangar;
    public final FleetOrders fleet;
    public final SonarOps sonar;
    ShipOps(FleetShip s) { this.s = s; this.dc = new DamageControl(s); this.hangar = new ShipHangar(s); this.fleet = new FleetOrders(s); this.sonar = new SonarOps(s); }

    // ---- saved
    int crew, defence = ASK, fire, order;
    final int[] mag = new int[WEAPONS];      // ASM is kept by WarShip.missiles
    boolean course;
    final List<int[]> way = new ArrayList<>();
    final Set<UUID> warned = new HashSet<>();
    final Map<UUID, Long> owed = new HashMap<>();
    long nextPatrol;
    // ---- running
    final Map<UUID, Integer> at = new HashMap<>();
    private final Map<UUID, Vec3> from = new HashMap<>();
    private final Map<UUID, int[]> open = new HashMap<>();   // {tab, tick of the last sign of life}
    private final Map<UUID, Long> openCd = new HashMap<>();   // rate limit for OPEN packets
    float hand; int handUntil; private boolean drove; private int stuck, telegraph;
    String note = "";
    private int noteUntil, noteTab = -1;
    private UUID noteFor;
    int target = -1;
    float gunYaw, gunPitch, wantYaw, wantPitch; int gunCd, gunUntil, salvo; UUID salvoBy; private UUID closeBy;   // who pressed Engage
    private boolean gunReady; double aimRange;
    private Vec3 aimAt;
    private int airCd, shortCd, closeCd, closeUntil, closeAt = -1, okUntil, lidUntil, burst;
    private long lidBit;
    private int fightCd, alarmAt = -1000;
    Contact ask;
    UUID prey; UUID preyFor; long preyPay; int preyUntil;
    final Map<Integer, Contact> seen = new HashMap<>();

    public boolean has(int role) { return (crew >> role & 1) == 1; }
    int max(int w) {
        return switch (w) {
            case ASM -> s.cls().isSub() ? Math.max(4, s.cls().vlsCells) : ShipMissiles.tubes(s.cls());
            case CELLS -> s.cls().vlsCells > 0 ? s.cls().vlsCells : s.fleet().lids;
            case LAUNCHER -> hasLauncher() ? (s.cls() == WarClass.COR_C ? 8 : s.cls() == WarClass.COR_R ? 12 : s.cls() == WarClass.FMB_US ? 22 : 21) : 0;
            case BOW -> s.cls().isSub() ? 48 : (s.cls().hp >= 800 ? 320 : s.cls().hp >= 400 ? 240 : 160);
            default -> closeGuns() == 0 ? 0 : (s.cls() == WarClass.CG_W ? 1600 : 1200);
        };
    }
    public int rounds(int w) { return w == ASM && !s.cls().isSub() ? s.missiles() : mag[w]; }
    /** Consumes 1 missile from the VLS/SLBM cell bank (used by SlbmNet when firing from loaded SSBN tubes). */
    public boolean consumeCell() { if (mag[CELLS] <= 0) return false; mag[CELLS]--; return true; }
    int range(int w) {
        return switch (w) {
            case ASM -> s.cls().asmRange();
            case CELLS -> s.cls().isSsbn() ? (s.cls() == WarClass.SUB_COLUMBIA ? net.indcomplex.strategic.SlbmNet.RANGE_TRIDENT : net.indcomplex.strategic.SlbmNet.RANGE_BULAVA) : s.cls().vlsRange();
            case LAUNCHER -> s.cls().ramRange();
            case BOW -> s.cls().gunRange();
            default -> s.cls().closeRange();
        };
    }
    private boolean has(String part) { for (FleetGeo.Elem e : s.fleet().rig) if (e.id.equals(part)) return true; return false; }
    private boolean hasLauncher() { return has("launcher") || has("launcher2") || has("pantsir"); }
    private int closeGuns() {
        int n = 0;
        if (has("ciws")) n += 3;
        if (has("ciws_left")) n += 2;
        if (has("ciws_right")) n += 2;
        if (has("laser")) n += 4;
        if (has("pantsir")) n += 2;
        for (WarClass.Mount m : s.cls().mounts) if (m.type() == WarClass.MG) n++;
        return n;
    }

    void save(CompoundTag t) {
        CompoundTag o = new CompoundTag();
        o.putInt("crew", crew); o.putInt("def", defence); o.putInt("fire", fire); o.putInt("order", order); o.putIntArray("mag", mag); o.putBoolean("course", course); o.putLong("next", nextPatrol);
        o.putIntArray("way", way.stream().flatMapToInt(java.util.Arrays::stream).toArray());
        ListTag l = new ListTag(); for (UUID u : warned) l.add(NbtUtils.createUUID(u)); o.put("warned", l);
        ListTag d = new ListTag(); owed.forEach((u, v) -> { CompoundTag c = new CompoundTag(); c.putUUID("u", u); c.putLong("v", v); d.add(c); }); o.put("owed", d);
        dc.save(o); hangar.save(o); fleet.save(o);
        t.put("Ops", o);
    }
    void load(CompoundTag t) {
        if (!t.contains("Ops")) return;
        CompoundTag o = t.getCompound("Ops");
        crew = o.getInt("crew"); defence = o.getInt("def"); fire = o.getInt("fire"); order = o.getInt("order"); course = o.getBoolean("course"); nextPatrol = o.getLong("next");
        int[] m = o.getIntArray("mag"); for (int i = 0; i < Math.min(m.length, WEAPONS); i++) mag[i] = Mth.clamp(m[i], 0, 5000);
        way.clear(); int[] w = o.getIntArray("way"); for (int i = 0; i + 1 < w.length; i += 2) way.add(new int[]{w[i], w[i + 1]});
        warned.clear(); for (Tag x : o.getList("warned", Tag.TAG_INT_ARRAY)) warned.add(NbtUtils.loadUUID(x));
        owed.clear(); for (Tag x : o.getList("owed", Tag.TAG_COMPOUND)) owed.put(((CompoundTag) x).getUUID("u"), ((CompoundTag) x).getLong("v"));
        dc.load(o); hangar.load(o); fleet.load(o);
    }
    /** What a new ship from the harbor has aboard. */
    void firstLoad() { if (s.cls().isSub()) mag[ASM] = Math.min(4, max(ASM)); mag[CELLS] = Math.min(8, max(CELLS)); mag[LAUNCHER] = max(LAUNCHER); mag[BOW] = s.cls().isSub() ? 16 : 120; mag[CLOSE] = max(CLOSE) / 2; dc.ensureInit(); hangar.ensureInit(); hangar.syncVis(); }
    void supply() { for (int i = 1; i < WEAPONS; i++) mag[i] = max(i); if (s.cls().isSub()) mag[ASM] = max(ASM); else s.setMissiles(max(ASM)); crew = (1 << ROLE.length) - 1; defence = AUTO; fire = 0; s.setHealth(s.maxHealth()); dc.dockRestore(); hangar.dockRestore(); }

    // ================================================================ who is where
    private ServerLevel lv() { return (ServerLevel) s.level(); }
    private List<ServerPlayer> aboard() { List<ServerPlayer> l = new ArrayList<>(); for (Entity e : s.getPassengers()) if (e instanceof ServerPlayer p) l.add(p); return l; }
    public ServerPlayer holder(int station) { for (ServerPlayer p : aboard()) if (at.getOrDefault(p.getUUID(), -1) == station) return p; return null; }
    void joined(ServerPlayer p) {
        if (at.containsKey(p.getUUID())) return;
        at.put(p.getUUID(), seat(p));
        Long v = owed.remove(p.getUUID());
        if (v != null) { Hooks.deposit.deposit(p, v, "Patrol: raider sunk"); tell(p, "Patrol pay for the raider you sank: " + FreightJobs.money(v)); }
    }
    private int seat(ServerPlayer p) { return !NavyRules.mayUse(s, p) ? -1 : holder(HELM) == null ? HELM : COMBAT; }
    /** Now and then: friends can stop being friends while they sit here. */
    private void rights() {
        for (ServerPlayer p : aboard()) {
            boolean may = NavyRules.mayUse(s, p); int now = at.getOrDefault(p.getUUID(), -1);
            if (may && now < 0) at.put(p.getUUID(), seat(p));
            else if (!may && now >= 0) { if (now == HELM) hand = 0; if (now == GUN) gunUntil = 0; at.put(p.getUUID(), -1); open.remove(p.getUUID()); }
        }
    }
    void left(Entity e) {
        Integer st = at.remove(e.getUUID()); open.remove(e.getUUID()); openCd.remove(e.getUUID());
        if (st != null && st == HELM) hand = 0;
        if (st != null && st == GUN) gunUntil = 0;
        if (!course && aboard().isEmpty()) order = 0;
    }
    void remember(Entity e, Vec3 local) { from.put(e.getUUID(), local); }
    Vec3 back(Entity e) { return from.remove(e.getUUID()); }
    int openTab(UUID u) { int[] v = open.get(u); return v == null ? -1 : v[0]; }
    static void tell(Player p, String m) { p.displayClientMessage(Component.literal(m), true); }
    private void say(String m) { note = m == null ? "" : m; noteUntil = note.isEmpty() ? 0 : s.tickCount + 120; noteTab = -1; noteFor = null; }
    private void say(ServerPlayer p, String m) { say(m); tagNote(p); }
    private void tagNote(ServerPlayer p) { if (!note.isEmpty()) { noteFor = p.getUUID(); int[] v = open.get(p.getUUID()); noteTab = v == null ? -1 : v[0]; } }

    boolean open(ServerPlayer p, int tab) {
        if (s.sinking() || !NavyRules.allowed(s, p)) return false;
        if (p.getVehicle() != s) {
            if (!deck(p)) return false;
            Vec3 l = DeckPhysics.local(s, p.position());
            if (!p.startRiding(s)) { tell(p, "All seats at the stations are taken."); return false; }
            from.put(p.getUUID(), l);
        }
        joined(p);
        take(p, tab);
        open.put(p.getUUID(), new int[]{tab, s.tickCount});
        send(p, tab, true);
        return true;
    }
    private boolean deck(ServerPlayer p) { ShipGeo g = s.geo(); if (g == null) return false; Vec3 l = DeckPhysics.local(s, p.position()); return DeckPhysics.inGravZone(g, new double[]{l.x, l.y, l.z}); }
    private boolean take(ServerPlayer p, int tab) {
        if (tab > DEFENCE) return false;
        ServerPlayer h = holder(tab);
        if (h == p) return true;
        if (h != null) return false;
        if (at.getOrDefault(p.getUUID(), -1) == HELM) hand = 0;
        at.put(p.getUUID(), tab);
        return true;
    }

    /** The missile key: true = used up here (always on a big ship: air defence yes, warning, or ASM via engage). */
    boolean missileKey(ServerPlayer p) {
        if (!NavyRules.allowed(s, p)) return true;
        if (!on()) { tell(p, CLOSED); return true; }
        if (ask != null) { okUntil = s.tickCount + 100; return true; }
        if (s.tickCount < okUntil) return true;   // pressed twice: still the yes to the air defence, no missile of our own
        if (!warned.contains(p.getUUID())) { open(p, COMBAT); return true; }
        String w = engage(p, ASM, false);
        tell(p, w.isEmpty() ? "Neutral target. Confirm on the Combat page." : w);
        return true;
    }

    // ================================================================ orders from the screen
    void op(ServerPlayer p, ShipOpsNet.Op o) {
        if (p.getVehicle() == s && !s.sinking() && NavyRules.allowed(s, p)) run(p, o);
    }
    void run(ServerPlayer p, ShipOpsNet.Op o) {
        int a = o.a();
        switch (o.op()) {
            case ShipOpsNet.OPEN -> {
                if (a < 0 || a >= TABS) return;
                long now = lv().getGameTime(), until = openCd.getOrDefault(p.getUUID(), 0L);
                if (now < until - 10) return;   // at most 3 quick OPENs, then 1 every 5 ticks
                openCd.put(p.getUUID(), Math.max(now, until) + 5);
                int[] prev = open.get(p.getUUID());
                if (prev != null && prev[0] != a && (noteFor == null || noteFor.equals(p.getUUID()))) say("");
                take(p, a);
                open.put(p.getUUID(), new int[]{a, s.tickCount});
                send(p, a, o.b() == 1);
                return;
            }
            case ShipOpsNet.CLOSE -> { open.remove(p.getUUID()); if (at.values().stream().filter(v -> v >= 0).count() <= 1) take(p, HELM); send(p, Math.max(0, at.getOrDefault(p.getUUID(), HELM)), false); return; }   // alone aboard: back to the wheel
            case ShipOpsNet.ORDER -> { if (helm(p)) { order = Mth.clamp(a, -1, 3); if (course && order <= 0) { course = false; say(p, "Course paused."); } } }
            case ShipOpsNet.STEER -> { if (helm(p)) { hand = Mth.clamp(o.yaw(), -1, 1); handUntil = s.tickCount + 12; if (hand != 0) byHand(); } return; }
            case ShipOpsNet.WAY -> { if (helm(p)) { if (way.size() >= 12) say(p, "12 points are the most."); else if (Math.hypot(o.x() - s.getX(), o.z() - s.getZ()) > 20000) say(p, "That is too far."); else way.add(new int[]{Mth.floor(o.x()), Mth.floor(o.z())}); } }
            case ShipOpsNet.WAY_DEL -> { if (helm(p) && !way.isEmpty()) { if (a == 1) way.clear(); else way.remove(way.size() - 1); if (way.isEmpty()) { course = false; order = Math.min(order, 0); } } }
            case ShipOpsNet.COURSE -> { if (helm(p)) { course(a == 1); tagNote(p); } }
            case ShipOpsNet.TARGET -> { target = seen.containsKey(a) ? a : -1; salvo = 0; closeUntil = 0; }
            case ShipOpsNet.WARN -> warned.add(p.getUUID());
            case ShipOpsNet.ENGAGE -> { String w = engage(p, a, o.b() == 1); if (!w.isEmpty()) say(p, w); }
            case ShipOpsNet.MODE -> { mode(a); tagNote(p); }
            case ShipOpsNet.SHOOT -> okUntil = s.tickCount + 100;
            case ShipOpsNet.AIM -> { if (take(p, GUN)) { wantYaw = o.yaw(); wantPitch = Mth.clamp(o.pitch(), -75, 20); gunUntil = s.tickCount + 10; salvo = 0; view(p); } return; }
            case ShipOpsNet.FIRE -> { if (holder(GUN) == p && warned.contains(p.getUUID())) shoot(p.getUUID(), true); return; }
            case ShipOpsNet.HIRE -> hire(p, a, o.x());
            case ShipOpsNet.LOAD -> load(p, a);
            case ShipOpsNet.BUY -> buy(p, a, o.b(), o.x());
            case ShipOpsNet.PUTOUT -> { if (fire > 0 && fightCd <= 0) { fightCd = 40; dc.fightOneFire(); fire = Math.max(dc.totalFire(), fire - 1); s.fires(fire); say(p, fire == 0 ? "The fire is out." : "You fight the fire. Press again in a moment."); } }
            case ShipOpsNet.REPAIR -> repair(p, o.x());
            case ShipOpsNet.TAKE -> say(p, patrol(p, a));
            case ShipOpsNet.DC_SEAL -> say(p, dc.toggleSeal(a));
            case ShipOpsNet.DC_SUPPRESS -> { String m = dc.suppress(a); fire = dc.totalFire(); s.fires(fire); say(p, m); }
            case ShipOpsNet.DC_PUMP -> say(p, dc.togglePump());
            case ShipOpsNet.DC_REPAIR -> say(p, dc.assignRepair(a));
            case ShipOpsNet.DC_AUTO -> say(p, dc.toggleAuto());
            case ShipOpsNet.HELI_DOOR -> say(p, hangar.toggleHangarDoor());
            case ShipOpsNet.HELI_ROLL -> say(p, hangar.rollOut(a));
            case ShipOpsNet.HELI_LAUNCH -> say(p, hangar.launch(a, o.b(), Mth.floor(o.x()), Mth.floor(o.z()), p, false));
            case ShipOpsNet.HELI_ORDER -> say(p, hangar.orderHeli(a, o.b(), Mth.floor(o.x()), Mth.floor(o.z())));
            case ShipOpsNet.HELI_STOW -> say(p, hangar.recallAndStow(a));
            case ShipOpsNet.HELI_FLY -> { String m = hangar.launch(a, ShipHangar.ORD_PATROL, 0, 0, p, true); say(p, m); return; }
            case ShipOpsNet.HELI_KIND -> say(p, hangar.setKind(a, o.b()));
            case ShipOpsNet.HELI_CHARTER -> { String m = hangar.charterByIndex(a, o.b(), Mth.floor(o.x()), Mth.floor(o.z()), p); say(p, m); return; }
            case ShipOpsNet.RHIB_DEPLOY -> say(p, hangar.deployRhib(p));
            case ShipOpsNet.RHIB_RECOVER -> say(p, hangar.recoverRhib(p));
            case ShipOpsNet.RHIB_LOAD -> say(p, loadRhibSupplies(p));
            case ShipOpsNet.ABANDON -> { String m = hangar.abandonShip(p, false); say(p, m); return; }
            case ShipOpsNet.FLEET_ORDER -> say(p, fleetOrderOp(p, a, o.b(), Mth.floor(o.x()), Mth.floor(o.z())));
            case ShipOpsNet.FLEET_ROE -> say(p, fleetRoeOp(p, a, o.b()));
            case ShipOpsNet.FLEET_GROUP -> say(p, fleetGroupOp(p, a, o.b()));
            case ShipOpsNet.OP_SUB_DEPTH -> say(p, sonar.setSubDepth(p, a, o.b() == 1));
            case ShipOpsNet.OP_ACTIVE_SONAR -> say(p, sonar.toggleActiveSonar(p));
            case ShipOpsNet.OP_SONAR_TARGET -> sonar.selectTarget(a);
            case ShipOpsNet.OP_TORPEDO -> { String m = sonar.fireTorpedo(p, o.b() == 1); if (!m.isEmpty()) say(p, m); }
            case ShipOpsNet.OP_SONOBUOY -> say(p, sonar.dropSonobuoy(p));
            default -> { return; }
        }
        int[] v = open.get(p.getUUID());
        if (v != null) send(p, v[0], false);
    }
    private boolean helm(ServerPlayer p) {
        if (take(p, HELM)) return true;
        ServerPlayer h = holder(HELM);
        say(p, (h == null ? "Somebody" : h.getGameProfile().getName()) + " has the wheel.");
        return false;
    }
    private void byHand() { if (course) { course = false; say("You took the wheel. The course is paused."); } }
    void mode(int m) {
        defence = Mth.clamp(m, OFF, AUTO); okUntil = 0; ask = null;
        say(defence == AUTO && !has(OPERATOR) ? "Automatic needs an air defence operator. Hire one on the Crew page." : "");
        if (defence == AUTO && !has(OPERATOR)) defence = ASK;
    }

    // ================================================================ helm
    void course(boolean on) {
        if (!on) { course = false; order = 0; say("Course stopped."); return; }
        if (!has(CAPTAIN)) { say("Only a captain sails a course alone. Hire one on the Crew page, or steer by hand."); return; }
        if (way.isEmpty()) { say("Click on the map first to set points."); return; }
        course = true; stuck = 0; if (order <= 0) order = 3; say("The captain sails to the first point.");
    }
    /** Sets aiFwd / aiSteer; leaves them alone when nobody gives orders (tests, /naval drive). */
    void helmTick() {
        ServerPlayer h = holder(HELM);
        if (h == null) for (ServerPlayer p : aboard()) {   // nobody steers: whoever presses a steering key has the wheel
            int st = at.getOrDefault(p.getUUID(), -1);
            if (st < 0 || open.containsKey(p.getUUID()) || st == GUN && s.tickCount < gunUntil || Math.abs(p.zza) <= 0.3f && Math.abs(p.xxa) <= 0.3f) continue;
            take(p, HELM); tell(p, "You have the wheel."); h = p; break;
        }
        boolean screen = h != null && open.containsKey(h.getUUID());
        float steer = s.tickCount < handUntil ? hand : 0;
        if (h != null && !screen) {
            float f = h.zza, x = h.xxa;
            if (Math.abs(x) > 0.3f) { steer = Math.signum(x); byHand(); }
            if (Math.abs(f) > 0.3f) { if (telegraph-- <= 0) { telegraph = 9; int n = Mth.clamp(order + (f > 0 ? 1 : -1), -1, 3); if (n != order) { order = n; if (order <= 0) byHand(); lv().playSound(null, h.blockPosition(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.5f, 0.8f + 0.1f * n); } } } else telegraph = 0;
        }
        if (h == null && !course && order == 0) { if (drove) { drove = false; s.aiFwd = s.aiSteer = 0; } return; }
        drove = true;
        double v = s.way(), want = SPEED[order + 1] * s.maxSpeed();
        if (course) {
            int[] w = way.isEmpty() ? null : way.get(0);
            if (w == null) { course = false; order = 0; say("Arrived."); }
            else {
                double dx = w[0] - s.getX(), dz = w[1] - s.getZ(), d = Math.hypot(dx, dz);
                if (d < 30) { way.remove(0); say(way.isEmpty() ? "Arrived. She lies still." : "Point reached. On to the next one."); if (way.isEmpty()) { course = false; order = 0; } return; }
                float to = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG), free = clear(to, Math.min(d, 150)), diff;
                if (free < Math.min(d, 60)) for (float off : new float[]{20, -20, 40, -40, 65, -65, 90, -90}) if (clear(to + off, 100) >= 90) { to += off; break; }
                diff = Mth.wrapDegrees(to - s.getYRot());
                steer = -Mth.clamp(diff / 12, -1, 1);
                if (Math.abs(diff) > 50) want = Math.min(want, 0.35 * s.maxSpeed());
                if (way.size() == 1 && d < 90) want = Math.min(want, Math.max(0.2, d / 120) * s.maxSpeed());
                if (Math.abs(v) < 0.02 && s.free < 20) { if (++stuck > 200) { course = false; order = 0; say("The captain stopped: land, shallow water or a ship ahead. Set another point."); for (ServerPlayer p : aboard()) tell(p, note); } } else stuck = 0;
            }
        } else if (order > 0 && s.free < 14 && Math.abs(v) < 0.05 && s.tickCount % 40 == 0 && h != null) tell(h, "Something is ahead: land, shallow water or a ship. She does not go on. Turn, or go astern.");
        s.aiFwd = want > 0 ? v < want ? 1 : v > want + 0.06 ? -1 : 0 : want < 0 ? v > want ? -1 : 0 : v > 0.02 ? -1 : v < -0.02 ? 1 : 0;
        s.aiSteer = steer;
    }
    /** Free deep water from the middle of the ship in this direction. Places that are not loaded count as free. */
    private float clear(float yaw, double most) {
        double a = yaw * Mth.DEG_TO_RAD, h = s.cls().half;
        for (double d = s.cls().len / 2 + 6; d < most; d += 6) for (int k = -1; k <= 1; k++) if (s.solidAt(s.getX() - Math.sin(a) * d + Math.cos(a) * k * h, s.getZ() + Math.cos(a) * d + Math.sin(a) * k * h)) return (float) d;
        return 1000;
    }
    int depth() {
        BlockPos.MutableBlockPos p = s.blockPosition().mutable();
        int n = 0;
        while (n < 60 && p.getY() > lv().getMinBuildHeight() && lv().getFluidState(p.move(0, -1, 0)).is(FluidTags.WATER)) n++;
        return n;
    }

    // ================================================================ radar picture
    public static final int SEA = 0, AIR = 1, MISSILE = 2, GROUND = 3, FRIEND = 0, NEUTRAL = 1, HOSTILE = 2;
    static final class Contact {
        Entity e; int id, kind, side; String name; Vec3 at, v = Vec3.ZERO; double dist; boolean coming, viaHeli; int first, asked = -1000; int shots; int shotAt = -1000; long sideAt = -1000;
        int eta() { return (int) (dist / Math.max(0.3, v.length())); }
    }
    private Contact chosen() { Contact c = seen.get(target); return c != null && !c.e.isRemoved() ? c : null; }

    void scan() {
        ServerLevel l = lv();
        Set<Integer> now = new HashSet<>();
        int t = s.tickCount;
        // Submarines below periscope depth (> 7m) cannot use surface radar; at periscope depth (2.5..7m) radar works at 45% range
        double rMax = s.cls().radarRange() * dc.radarFactor();
        if (s.cls().isSub()) {
            if (s.subDepth() > 7.0f) rMax = 0.0;
            else if (s.subDepth() > 2.5f) rMax *= 0.45;
        }
        double stealthDet = s.cls().stealthDetect();
        if (rMax > 0.0) {
            for (Entity e : l.getEntities(s, new AABB(s.position(), s.position()).inflate(rMax, 300, rMax), ShipOps::shows)) {
                if (e instanceof FleetShip fs && fs.submerged()) continue;   // underwater submarines are invisible to surface radar
                double d = Math.hypot(e.getX() - s.getX(), e.getZ() - s.getZ());
                double sig = e.getTags().contains("indcomplex_stealth") ? stealthDet : 1.0;
                if (e instanceof WarShip w && w.cls().rcs < 1.0f) sig = Math.min(sig, Math.min(1.0, w.cls().rcs + (s.cls().isUS() ? 0.12 : 0.0)));
                if (d > rMax * sig) continue;
                addContact(e, d, t, false, now);
            }
            for (NavalHeli h : hangar.airborneHelis()) {
                for (Entity e : h.scanContacts(l, s)) {
                    if (e instanceof FleetShip fs && fs.submerged()) continue;
                    if (now.contains(e.getId())) continue;
                    double d = Math.hypot(e.getX() - s.getX(), e.getZ() - s.getZ());
                    addContact(e, d, t, true, now);
                }
            }
            for (Entity e : HeavyNavalRadarBE.datalinkContacts(l, s)) {
                if (e instanceof FleetShip fs && fs.submerged()) continue;
                if (now.contains(e.getId())) continue;
                double d = Math.hypot(e.getX() - s.getX(), e.getZ() - s.getZ());
                addContact(e, d, t, true, now);
            }
        }
        if (s.cls().hasAsw()) {
            sonar.scan();
            for (SonarOps.SonarContact sc : sonar.allContacts()) {
                if (now.contains(sc.id)) continue;
                addContact(sc.ship, sc.range, t, sc.viaBuoy, now);
            }
        }
        seen.keySet().retainAll(now);
        if (target >= 0 && chosen() == null) { target = -1; salvo = 0; }
        for (Contact c : seen.values()) if (c.coming && t - alarmAt > 60) { alarmAt = t; for (ServerPlayer p : aboard()) p.playNotifySound(SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 1f, 0.6f); }
    }
    private void addContact(Entity e, double d, int t, boolean viaHeli, Set<Integer> now) {
        Contact c = seen.get(e.getId());
        if (c == null || c.e != e) { c = new Contact(); c.e = e; c.id = e.getId(); c.first = t; c.at = e.position(); c.kind = missile(e) ? MISSILE : e instanceof ShipBase ? SEA : flies(e) ? AIR : GROUND; seen.put(c.id, c); }
        else { Vec3 v = e.position().subtract(c.at).scale(1.0 / Math.max(1, SCAN)); c.v = t - c.first <= SCAN ? v : c.v.scale(0.4).add(v.scale(0.6)); c.at = e.position(); }
        if (c.kind == MISSILE && c.v.lengthSqr() < 1e-4) c.v = e.getDeltaMovement();
        c.dist = d;
        c.viaHeli = viaHeli;
        if (t - c.sideAt >= 60) { c.sideAt = t; c.side = side(e); c.name = name(e); }
        if (c.kind == MISSILE) { c.coming = c.side != FRIEND && coming(c); c.side = c.side == FRIEND ? FRIEND : c.coming ? HOSTILE : NEUTRAL; }
        now.add(c.id);
    }
    static final int SCAN = 5;
    static boolean missile(Entity e) { return e instanceof ShipMissileEntity || e instanceof net.indcomplex.vehicles.JetMissile || e instanceof net.indcomplex.defense.TacticalMissileEntity; }
    /** The player who fired this missile, null = nobody known. */
    static UUID shotBy(Entity e) { return e instanceof ShipMissileEntity m ? m.shooter : e instanceof net.indcomplex.vehicles.JetMissile j ? j.owner() : e instanceof net.indcomplex.defense.TacticalMissileEntity x ? x.owner() : null; }
    static boolean flies(Entity e) { return e instanceof TargetDrone || e instanceof NavalHeli || e instanceof net.indcomplex.vehicles.Fighter || e instanceof net.indcomplex.vehicles.Helicopter; }
    private static boolean shows(Entity e) {
        if (e.isRemoved() || !e.isAlive()) return false;
        if (missile(e)) return true;
        if (e instanceof ShipBase b) return ShipMissiles.afloat(b);
        if (flies(e)) return !(e.onGround() && e.getDeltaMovement().lengthSqr() < 0.0004);
        if (e instanceof VehicleBase && !(e instanceof net.indcomplex.aviation.CivilPlane)) return true;
        if (e instanceof net.indcomplex.factions.Soldier sol) return sol.armed() || sol.raider();
        return e instanceof net.minecraft.world.entity.LivingEntity && e.getTags().contains("indc_raider");
    }
    private String name(Entity e) {
        if (e instanceof LifeRaftEntity) return "Life raft";
        if (e instanceof RhibEntity) return "RHIB";
        if (e instanceof NavalHeli h) return "Heli (" + h.kind().name + ")";
        if (e instanceof FleetShip f) { FleetSale.Offer o = FleetSale.offer(f.cls().id); return (o == null ? "Ship" : o.name()) + (f.owned() ? ", " + NavyRules.name(lv().getServer(), f.owner()) : ""); }
        if (e instanceof WarShip w && !w.playerShip()) { String c = w.cls() == WarClass.PATROL ? "patrol boat" : w.cls().id; if (ours(w.faction())) return (w.faction().equals(RAIDER) ? "Raider " : "Target ") + c;
            var n = net.indcomplex.factions.Nation.get(w.faction()); return (n == null ? w.faction() : n.name()) + " " + c; }
        if (missile(e)) return e instanceof ShipMissileEntity ? "Anti-ship missile" : "Missile";
        return e.getType().getDescription().getString();
    }
    private boolean friend(UUID who) { return who != null && NavyRules.friend(lv().getServer(), s.owner(), who); }
    private List<ServerPlayer> us() { List<ServerPlayer> l = aboard(); if (l.isEmpty() && s.owner() != null) { ServerPlayer o = lv().getServer().getPlayerList().getPlayer(s.owner()); if (o != null) l.add(o); } return l; }
    /** When in doubt neutral, and neutral is never shot at by itself. */
    int side(Entity e) {
        long t = lv().getGameTime();
        if (e instanceof TargetDrone) return HOSTILE;
        if (e instanceof NpcShip || e instanceof net.indcomplex.aviation.CivilPlane || e instanceof net.indcomplex.law.PoliceHeli || e.getTags().contains("indc_charter") || e.getTags().contains("indc_ship")) return NEUTRAL;
        if (e instanceof WarShip w && !w.playerShip()) {
            if (ours(w.faction())) return HOSTILE;
            for (ServerPlayer p : us()) if (NavalWar.hostileTo(p, w.faction(), t)) return HOSTILE;
            return NEUTRAL;
        }
        UUID shot = shotBy(e);
        if (shot != null) return friend(shot) ? FRIEND : NEUTRAL;
        if (e instanceof NavalHeli h && h.owner() != null) return friend(h.owner()) ? FRIEND : NEUTRAL;
        if (e instanceof ShipBase b && b.owned()) return friend(b.owner()) ? FRIEND : NEUTRAL;
        boolean manned = false;
        for (Entity q : e.getIndirectPassengers()) if (q instanceof Player p) { manned = true; if (friend(p.getUUID())) return FRIEND; }
        if (manned || e instanceof ShipBase) return NEUTRAL;
        if (e.getTags().contains("indc_raider")) return HOSTILE;
        if (e instanceof net.indcomplex.factions.Soldier sol) {
            if (sol.raider()) return HOSTILE;
            for (ServerPlayer p : us()) if (net.indcomplex.military.Mil.hostile(p, sol.nation())) return HOSTILE;
            return NEUTRAL;
        }
        if (e instanceof VehicleBase v && v.faction() != null && !v.faction().isEmpty()) {
            for (ServerPlayer p : us()) if (net.indcomplex.military.Mil.hostile(p, v.faction())) return HOSTILE;
        }
        return NEUTRAL;
    }
    private boolean coming(Contact c) {
        if (c.e instanceof ShipMissileEntity m) {
            if (s.getUUID().equals(m.targetId())) return true;
            return m.targetId() != null && lv().getEntity(m.targetId()) instanceof ShipBase b && b.owned() && b.distanceToSqr(s) < 150 * 150 && friend(b.owner());
        }
        Vec3 v = c.e.getDeltaMovement(); double q = v.lengthSqr();
        if (q < 0.01) return false;
        Vec3 d = s.position().add(0, 8, 0).subtract(c.e.position());
        double k = d.dot(v) / q;
        return k > 0 && k < 200 && c.e.position().add(v.scale(k)).distanceTo(s.position().add(0, 8, 0)) < s.cls().len / 2 + 6;
    }

    // ================================================================ weapons
    /** Why this weapon cannot be used on the target now; "" = it can. */
    String why(int w, Contact c) {
        if (max(w) == 0) return "Not on this ship";
        if (w == BOW && !dc.systemOperational(DamageControl.Sys.GUN)) return "Bow gun section is damaged or sealed";
        if ((w == ASM || w == CELLS) && !dc.systemOperational(DamageControl.Sys.CELLS)) return "Missile cells section is damaged or sealed";
        if (w == BOW && s.cls().isSub()) return "Torpedoes — fire on Sonar tab";
        if (c == null) return "Pick a target";
        if (c.e instanceof FleetShip fs && fs.submerged()) return "Submerged — use Torpedo on Sonar tab";
        if (rounds(w) <= 0) return w == ASM ? "No missiles loaded" : "Empty";
        if (w == ASM && c.kind != SEA && c.kind != GROUND) return "Only at ships and ground targets";
        if (w == CELLS && s.cls().isSsbn() && c.kind != SEA && c.kind != GROUND) return "Ballistic missiles only hit ships and ground targets";
        if (w == CELLS && !s.cls().isSsbn() && c.kind == GROUND) return "Only at air or sea targets";
        if (w == LAUNCHER && (c.kind == SEA || c.kind == GROUND)) return "Only at aircraft and missiles";
        if (c.e instanceof NpcShip) return "Merchant ship, protected";
        if (c.e instanceof FleetShip fs && fs.offlineProtected()) return "Owner offline, protected";
        if (c.kind == AIR && c.side != FRIEND) for (Entity q : c.e.getIndirectPassengers()) if (q instanceof Player p) { String f = NavyRules.fair(lv().getServer(), s.owner(), p.getUUID()); if (!f.isEmpty()) return f; }
        int rg = range(w);
        if (c.dist > rg) return "Too far, reaches " + rg;
        if (c.dist < NEAR[w]) return "Too close";
        if (w == ASM) {
            if (!ShipMissiles.on()) return "Switched off on this server";
            String x = c.e instanceof ShipBase sb ? ShipMissiles.why(lv(), s.position(), sb) : ShipMissiles.whyEntity(lv(), s.position(), c.e);
            if (x != null) return x.equals("busy") ? "Too many missiles in the air" : "Too far away, sail closer";
            if (s.missileCd > 0) return "Ready in " + (s.missileCd / 20 + 1) + " s";
        }
        if (w == CELLS && airCd > 0 || w == LAUNCHER && shortCd > 0) return "Ready in a moment";
        if (w == BOW) {
            if (!has(GUNNERS)) return "No gunners. Use the Gun page";
            if (!turns(yawTo(c.at))) return "She must turn: gun cannot point aft";
        }
        return "";
    }
    private double flight(int w, double d) { return switch (w) { case ASM -> (d / (2.45 * s.cls().asmSpeedMul()) + 16) / 20; case CELLS -> (d / s.cls().vlsSpeed() + 18) / 20; case LAUNCHER -> (d / s.cls().ramSpeed() + 6) / 20; case BOW -> d / s.cls().gunSpeed() / 20; default -> 0.1; }; }

    /** Autonomous deck-gun / CIWS burst used by FleetOrders when a crewed ship defends itself unmanned. */
    void fireCloseAuto(int id) { closeUntil = s.tickCount + 40; closeAt = id; closeBy = s.owner(); }

    String engage(ServerPlayer p, int w, boolean sure) {
        if (w < 0 || w >= WEAPONS) return "";
        if (!on()) return CLOSED;
        if (!warned.contains(p.getUUID())) return "Read the warning first.";
        Contact c = chosen();
        String no = why(w, c);
        if (!no.isEmpty()) return no + ".";
        if ((c.side == NEUTRAL || c.side == FRIEND) && !sure) return "";
        switch (w) {
            case ASM -> {
                if (s.cls().isSub()) {
                    if (!fireSubVerticalAsm(c.e, p.getUUID())) return "It could not be fired.";
                    s.missileCd = 30; s.setLock(c.id);
                    return s.submerged() ? "Submerged VLS missile away — breaching surface!" : "VLS missile away.";
                }
                ShipMissileEntity launched = c.e instanceof ShipBase sb
                        ? ShipMissiles.fire(s, sb, p.getUUID())
                        : ShipMissiles.fireAtEntity(s, c.e, p.getUUID());
                if (launched == null) return "It could not be fired.";
                s.missileCd = 30; s.setLock(c.id);
                return "Missile away.";
            }
            case CELLS, LAUNCHER -> {
                if (w == CELLS && s.cls().isSsbn()) {
                    if (!fireSsbnSlbm(c, p)) return "SLBM launch failed.";
                    return "Ballistic missile away! Heavy MIRV inbound to target.";
                }
                launch(w == CELLS, c, p.getUUID());
                return "Missile away.";
            }
            case BOW -> { salvo = 6; salvoBy = p.getUUID(); gunUntil = 0; return "The gunners fire six shells."; }
            default -> { closeUntil = s.tickCount + 80; closeAt = c.id; closeBy = p.getUUID(); return "Deck guns fire."; }
        }
    }

    /** Launches a real strategic SLBM (Trident II D5LE / Bulava) at a locked surface/ground target from an SSBN. */
    private boolean fireSsbnSlbm(Contact c, ServerPlayer p) {
        if (mag[CELLS] <= 0) return false;
        ServerLevel sl = lv();
        var slbm = net.indcomplex.strategic.StrategicModule.SLBM.get().create(sl);
        if (slbm == null) return false;
        int n = Math.max(0, mag[CELLS] - 1);
        Vec3 hatch = vlsHatchWorld(n);
        if (s.fleet().lids > 0) {
            lidBit |= 1L << (n % s.fleet().lids);
            lidUntil = s.tickCount + 80;
            s.setLids(s.lids() | lidBit);
        }
        int variant = s.cls() == WarClass.SUB_COLUMBIA
                ? net.indcomplex.strategic.SlbmEntity.VARIANT_TRIDENT
                : net.indcomplex.strategic.SlbmEntity.VARIANT_BULAVA;
        int tx = Mth.floor(c.at.x + c.v.x * 60.0);
        int tz = Mth.floor(c.at.z + c.v.z * 60.0);
        slbm.configure(variant, false, p.getUUID(), p.getGameProfile().getName(), hatch, List.of(new int[]{tx, tz}));
        if (!sl.addFreshEntity(slbm)) return false;
        mag[CELLS]--;
        airCd = 80;
        return true;
    }

    private boolean fireSubVerticalAsm(Entity targetEntity, UUID by) {
        if (mag[ASM] <= 0) return false;
        int n = Math.max(0, mag[ASM] - 1);
        Vec3 hatch = vlsHatchWorld(n);
        if (s.fleet().lids > 0) {
            lidBit |= 1L << (n % s.fleet().lids);
            lidUntil = s.tickCount + 60;
            s.setLids(s.lids() | lidBit);
        }
        Vec3 spawnPos = subBreachLaunchFx(hatch);
        ShipMissileEntity m = targetEntity instanceof ShipBase sb
                ? ShipMissiles.fire(lv(), spawnPos, new Vec3(0, 1, 0), s.faction(), by, s, sb)
                : ShipMissiles.fireAtEntity(lv(), spawnPos, new Vec3(0, 1, 0), s.faction(), by, s, targetEntity);
        if (m == null) return false;
        m.setDoctrine(s.cls().asmDmgMul(), s.cls().asmSpeedMul(), s.cls().asmEvadeMul());
        mag[ASM]--;
        return true;
    }

    private Vec3 vlsHatchWorld(int n) {
        float[] b = s.fleet().lidBox.length == 0 ? new float[0] : s.fleet().lidBox[0];
        double fx = (n % 4 + 0.5) / 4.0, fz = (n / 4 % 8 + 0.5) / 8.0;
        return b.length == 6
                ? DeckPhysics.world(s, Mth.lerp(fx, b[0] + 0.3, b[3] - 0.3), s.fleet().deck + 1.2, Mth.lerp(fz, b[2] + 0.3, b[5] - 0.3))
                : DeckPhysics.world(s, (fx - 0.5) * 4, s.cls().deck + 3, 29 + (fz - 0.5) * 3);
    }

    private Vec3 subBreachLaunchFx(Vec3 hatch) {
        if (!s.submerged()) return hatch;
        ServerLevel sl = lv();
        double surf = s.surfaceAt(hatch.x, hatch.z);
        double topY = Double.isNaN(surf) ? hatch.y + s.subDepth() : surf;
        for (double y = hatch.y; y <= topY; y += 2.2) {
            NavalWar.fx(sl, ParticleTypes.BUBBLE_COLUMN_UP, hatch.x, y, hatch.z, 8, 0.55, 0.4, 0.55, 0.14);
        }
        NavalWar.fx(sl, ParticleTypes.SPLASH, hatch.x, topY + 0.4, hatch.z, 26, 1.1, 0.5, 1.1, 0.25);
        NavalWar.fx(sl, ParticleTypes.CLOUD, hatch.x, topY + 1.2, hatch.z, 12, 0.7, 0.4, 0.7, 0.06);
        sl.playSound(null, hatch.x, topY, hatch.z, SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, 2.8f, 0.65f);
        return new Vec3(hatch.x, Math.max(hatch.y, topY + 1.2), hatch.z);
    }

    /** One air defence missile. */
    FleetMissile launch(boolean cells, Contact c, UUID by) {
        FleetMissile m = Naval.FLEET_MISSILE.get().create(lv());
        if (m == null) return null;
        Vec3 pos, dir;
        if (cells) {
            int n = Math.max(0, mag[CELLS] - 1);
            pos = subBreachLaunchFx(vlsHatchWorld(n));
            dir = new Vec3(0, 1, 0);
            if (s.fleet().lids > 0) { lidBit |= 1L << n % s.fleet().lids; lidUntil = s.tickCount + 50; s.setLids(s.lids() | lidBit); }
            mag[CELLS]--; airCd = s.cls().vlsCd();
        } else {
            FleetGeo.Elem e = has("launcher") ? part("launcher") : has("launcher2") ? part("launcher2") : part("pantsir");
            Vec3 o = DeckPhysics.world(s, e.at[0], e.at[1] + 2.4, e.at[2]);
            dir = c.e.getBoundingBox().getCenter().subtract(o).normalize(); dir = new Vec3(dir.x, Math.max(0.2, dir.y), dir.z).normalize();
            pos = o.add(dir.scale(2.2));
            mag[LAUNCHER]--; shortCd = s.cls().isUS() ? 9 : s.cls().isEurope() ? 12 : 15;
        }
        m.launch(pos, dir, c.id, cells, by, s.getUUID(), s.cls());
        if (!lv().addFreshEntity(m)) return null;
        s.airAim(c.id);
        c.shots++; c.shotAt = s.tickCount;
        Vec3 back = pos.subtract(dir.scale(1));
        NavalWar.fx(lv(), ParticleTypes.CAMPFIRE_COSY_SMOKE, back.x, back.y, back.z, 16, 0.6, 0.3, 0.6, 0.05);
        NavalWar.fx(lv(), ParticleTypes.FLAME, back.x, back.y, back.z, 14, 0.3, 0.2, 0.3, 0.1);
        lv().playSound(null, pos.x, pos.y, pos.z, ModSounds.MISSILE_LAUNCH.get(), SoundSource.NEUTRAL, 4f, cells ? 1.15f : 1.5f);
        return m;
    }
    private FleetGeo.Elem part(String id) { for (FleetGeo.Elem e : s.fleet().rig) if (e.id.equals(id)) return e; return s.fleet().rig.get(0); }

    private static boolean manned(Entity e) { for (Entity q : e.getIndirectPassengers()) if (q instanceof Player) return true; return false; }
    /** Four times a second: missiles that come in first, then hostile aircraft. */
    private void defend() {
        ask = null;
        if (defence == OFF || !on()) return;
        boolean unmannedCrew = s.getPassengers().isEmpty() && (has(OPERATOR) || has(GUNNERS) || has(CAPTAIN));
        boolean auto = (defence == AUTO && has(OPERATOR)) || unmannedCrew, free = auto || s.tickCount < okUntil;
        Contact best = null; double bs = 1e9;
        for (Contact c : seen.values()) {
            if (c.side != HOSTILE || c.kind == SEA || c.kind == GROUND || c.kind == MISSILE && !c.coming || c.e.isRemoved()) continue;
            if (manned(c.e)) continue;   // never a player by itself
            if (c.dist > Math.max(range(CELLS), Math.max(range(LAUNCHER), range(CLOSE)))) continue;
            int coolsAfter = c.kind == MISSILE && c.eta() < 60 ? (s.cls().isUS() ? 16 : s.cls().isEurope() ? 22 : 28) : (s.cls().isUS() ? 40 : s.cls().isEurope() ? 55 : 65);
            double k = (c.kind == MISSILE ? c.eta() : 400 + c.dist) + (s.tickCount - c.shotAt < coolsAfter ? 5000 : 0);
            if (k < bs) { bs = k; best = c; }
        }
        if (best == null) return;
        if (!free) { ask = best; if (s.tickCount - best.asked > 100) { best.asked = s.tickCount; for (ServerPlayer p : aboard()) p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.8f, 1.4f); } return; }
        if (best.dist < range(CLOSE) && mag[CLOSE] > 0 && closeGuns() > 0) { if (closeAt != best.id || s.tickCount >= closeUntil) closeBy = null; closeAt = best.id; closeUntil = Math.max(closeUntil, s.tickCount + 10); }
        if (bs >= 5000) return;
        UUID by = null;
        if (why(LAUNCHER, best).isEmpty() && best.dist < range(LAUNCHER) - 10) launch(false, best, by);
        else if (!s.cls().isSsbn() && why(CELLS, best).isEmpty()) launch(true, best, by);
        else if (why(LAUNCHER, best).isEmpty()) launch(false, best, by);
    }
    /** The deck guns or the close-in gun: a burst every 4 ticks. */
    private void closeTick() {
        if (s.tickCount >= closeUntil || s.tickCount % 4 != 0 || mag[CLOSE] <= 0) return;
        Contact c = seen.get(closeAt);
        if (c == null || c.e.isRemoved() || c.side == FRIEND || c.dist > range(CLOSE)) { closeUntil = 0; return; }
        mag[CLOSE] = Math.max(0, mag[CLOSE] - 4);
        s.airAim(c.id);
        int one = -1; Vec3 o;
        WarClass.Mount[] ms = s.cls().mounts;
        double lx = DeckPhysics.local(s, c.e.position()).x, bd = -1e9;
        for (int i = 0; i < ms.length; i++) if (ms[i].type() == WarClass.MG && ms[i].x() * lx > bd) { bd = ms[i].x() * lx; one = i; }
        if (one >= 0) o = DeckPhysics.world(s, ms[one].x(), ms[one].y() + 0.6, ms[one].z());
        else { FleetGeo.Elem e = has("laser") ? part("laser") : has("ciws") ? part("ciws") : has("ciws_left") ? part("ciws_left") : part("pantsir"); o = DeckPhysics.world(s, e.at[0], e.at[1] + 1.5, e.at[2]); }
        Vec3 d = c.e.getBoundingBox().getCenter().subtract(o);
        DustParticleOptions dust = s.cls() == WarClass.CG_W && has("laser")
                ? new DustParticleOptions(new Vector3f(0.35f, 0.9f, 1.0f), 0.9f)
                : new DustParticleOptions(new Vector3f(1f, 0.85f, 0.25f), 0.8f);
        for (int k = 1; k <= 6; k++) { Vec3 q = o.add(d.scale((k - 0.5 * (burst % 2)) / 6.5)); NavalWar.fx(lv(), dust, q.x, q.y, q.z, 1, 0.08, 0.08, 0.08, 0); }
        if (one >= 0) lv().broadcastEntityEvent(s, (byte) (100 + one));
        if (burst++ % 2 == 0) lv().playSound(null, o.x, o.y, o.z, ModSounds.GUN_RIFLE.get(), SoundSource.NEUTRAL, 1.2f, 1.3f);
        float r = s.getRandom().nextFloat();
        if (c.kind == MISSILE) {
            float evade = c.e instanceof ShipMissileEntity sm ? sm.evadeMul() : 1.0f;
            if (r < (0.02f + 0.022f * closeGuns() + s.cls().closeHitBonus()) * evade) FleetMissile.kill(lv(), c.e, 0, closeBy);
        } else if (r < (s.cls().isUS() ? 0.52f : s.cls().isEurope() ? 0.40f : 0.34f)) FleetMissile.kill(lv(), c.e, s.cls().isUS() ? 7 : 5, closeBy);
    }

    // ================================================================ front gun
    /** Where the sight is: over the barrel. */
    public Vec3 eye() { return s.gunEye(); }
    private float yawTo(Vec3 p) { return (float) (Mth.atan2(-(p.x - s.getX()), p.z - s.getZ()) * Mth.RAD_TO_DEG); }
    private boolean turns(float yaw) { return Math.abs(Mth.wrapDegrees(yaw - s.getYRot())) <= 148; }

    /** The sight line of the gunner: what it meets, or the distance of the chosen target when it is near the line. */
    private void view(ServerPlayer p) {
        Vec3 e = eye(), d = Vec3.directionFromRotation(wantPitch, wantYaw);
        Contact c = chosen();
        double shSpd = s.cls().gunSpeed();
        if (c != null) {
            Vec3 m = mid(c), lead = m.add(c.v.scale(m.distanceTo(e) / shSpd));
            double close = Math.max(d.dot(m.subtract(e).normalize()), d.dot(lead.subtract(e).normalize()));
            if (close > Math.cos(3.5 * Mth.DEG_TO_RAD)) { aimRange = m.distanceTo(e); aimAt = e.add(d.scale(aimRange)); return; }
        }
        aimRange = ray(e, d); aimAt = e.add(d.scale(aimRange));
    }
    private static Vec3 mid(Contact c) { return c.e instanceof WarShip w ? c.at.add(0, w.cls().deck * 0.8 + 1, 0) : c.e instanceof ShipBase ? c.at.add(0, 2, 0) : c.at.add(0, c.e.getBbHeight() / 2, 0); }
    private double ray(Vec3 e, Vec3 d) {
        double end = 400;
        for (double k = 0; k < end; k += 16) {
            Vec3 a = e.add(d.scale(k)), b = e.add(d.scale(k + 16));
            if (!ChunkGate.hasBlock(lv(), Mth.floor(b.x), Mth.floor(b.z))) { end = Math.max(60, k); break; }
            HitResult h = lv().clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, s));
            if (h.getType() != HitResult.Type.MISS) { end = h.getLocation().distanceTo(e); break; }
        }
        for (Contact c : seen.values()) if (c.e instanceof WarShip w && w.distanceTo(s) < end + 60) for (double k = 10; k < end; k += 1.5) if (w.shellHit(e.add(d.scale(k)))) { end = k; break; }
        return end;
    }
    private void gunTick() {
        if (gunCd > 0) gunCd--;
        boolean hand = s.tickCount < gunUntil;
        Contact c = chosen();
        double shSpd = s.cls().gunSpeed();
        if (!hand && salvo > 0) {
            if (c == null || !why(BOW, c).isEmpty() && c.dist > NEAR[BOW]) { salvo = 0; say(c == null ? "Target gone. Gun stopped." : "Gun stopped: " + why(BOW, c) + "."); }
            else { Vec3 m = mid(c); aimAt = m.add(c.v.scale(m.distanceTo(eye()) / shSpd)); }
        }
        if (!hand && salvo <= 0) { if (s.engaged() && gunCd <= 0 && s.tickCount % 60 == 0) s.aim(false, gunYaw, gunPitch); gunReady = false; return; }
        if (aimAt == null) return;
        Vec3 e = eye().add(0, -1.5, 0), d = aimAt.subtract(e);
        double el = WarShip.solve(d.horizontalDistance(), d.y, shSpd, WarShip.SHELL_G);
        float y = (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG), pt = Double.isNaN(el) ? -40 : (float) (-el * Mth.RAD_TO_DEG);
        if (!s.engaged()) { gunYaw = s.getYRot(); gunPitch = 0; }
        float rel = Mth.clamp(Mth.wrapDegrees(y - s.getYRot()), -148, 148), now = Mth.wrapDegrees(gunYaw - s.getYRot());
        now += Mth.clamp(rel - now, -2.4f, 2.4f);          // turns past the bow, never through the house
        gunYaw = s.getYRot() + now;
        gunPitch += Mth.clamp(Mth.clamp(pt, -75, 7) - gunPitch, -2f, 2f);
        s.aim(true, gunYaw, gunPitch);
        gunReady = Math.abs(Mth.wrapDegrees(y - gunYaw)) < 0.4 && Math.abs(pt - gunPitch) < 0.4;
        if (!hand && salvo > 0 && gunReady && gunCd <= 0) { if (shoot(salvoBy, false)) salvo--; else salvo = 0; }
    }
    /** One shell along the barrel. */
    boolean shoot(UUID by, boolean hand) {
        if (gunCd > 0 || mag[BOW] <= 0 || !gunReady || !on() || !dc.systemOperational(DamageControl.Sys.GUN)) return false;
        mag[BOW]--; gunCd = s.cls().gunCd();
        double sc = hand ? (s.cls().isUS() ? 0.015 : 0.025) : (s.cls().isUS() ? 0.35 : s.cls().isEurope() ? 0.45 : 0.55);
        double shSpd = s.cls().gunSpeed();
        Vec3 dir = Vec3.directionFromRotation(gunPitch + (float) (s.getRandom().nextGaussian() * sc), gunYaw + (float) (s.getRandom().nextGaussian() * sc)), m = eye().add(0, -1.5, 0).add(dir.scale(s.fleet().barrel(WarClass.GUN)));
        ShellProjectile sp = s.spawnShell(m, dir.scale(shSpd), ShellProjectile.SHELL, by);
        if (sp != null) { sp.gravity = WarShip.SHELL_G; sp.damage *= s.cls().gunDmgMul(); sp.flak = true; }
        lv().broadcastEntityEvent(s, (byte) 100);
        lv().playSound(null, m.x, m.y, m.z, ModSounds.GUN_RAIL.get(), SoundSource.NEUTRAL, 3f, 0.6f);
        return true;
    }

    // ================================================================ every tick
    void tick() {
        int t = s.tickCount;
        open.values().removeIf(v -> t - v[1] > 60);
        if (!note.isEmpty() && t >= noteUntil) say("");
        for (ServerPlayer p : aboard()) if (!at.containsKey(p.getUUID())) joined(p);
        if (t % 100 == 0) rights();
        helmTick();
        fleet.tick();
        hangar.tick();
        sonar.tick();
        if (airCd > 0) airCd--; if (shortCd > 0) shortCd--; if (fightCd > 0) fightCd--;
        boolean busy = !s.getPassengers().isEmpty() || crew != 0 || defence == AUTO || course || fleet.order != FleetOrders.HOLD || fleet.roe != FleetOrders.ROE_HOLD || !hangar.airborneHelis().isEmpty() || s.activeSonar() || sonar.hasActiveTorpedoes();
        if (busy && t % SCAN == 0) { scan(); defend(); } else if (!busy && !seen.isEmpty()) seen.clear();
        gunTick(); closeTick();
        if (t % 40 == 0 && t >= closeUntil && airCd <= 0) s.airAim(-1);
        if (lidUntil > 0 && t > lidUntil) { s.setLids(s.lids() & ~lidBit); lidBit = 0; lidUntil = 0; }
        if (t % 20 == 0) damageTick(t);
        if (prey != null && t % 10 == 0) patrolTick();
        if (t % 5 == 0) for (ServerPlayer p : aboard()) { int[] v = open.get(p.getUUID()); int st = at.getOrDefault(p.getUUID(), -1); if (st < 0) continue; if (v != null || st == GUN || t % 10 == 0) send(p, v != null ? v[0] : st, false); }
    }
    private void damageTick(int t) {
        dc.tick(t, has(ENGINEER));
        int dcFire = dc.totalFire();
        if (dcFire > 0) fire = dcFire;
        s.fires(fire);
        float h = s.health();
        if (fire > 0) {
            if (h > s.maxHealth() * 0.05f) s.setHealth(Math.max(s.maxHealth() * 0.05f, h - fire));
            if (dcFire == 0 && t % (has(ENGINEER) ? 120 : 600) == 0) fire--;
        } else if (has(ENGINEER) && h < s.maxHealth() * 0.8f) s.setHealth(Math.min(s.maxHealth() * 0.8f, h + s.maxHealth() / 300));
    }
    void hitAt(float dmg, Vec3 localPos) {
        int sec = dc.hitAt(dmg, localPos);
        int df = dc.totalFire();
        if (df > fire) { fire = df; s.fires(fire); for (ServerPlayer p : aboard()) tell(p, "Fire & breach in " + dc.sections()[sec].name + "!"); }
        else if (dc.sections()[sec].breach > 10f) for (ServerPlayer p : aboard()) tell(p, "Hull breach in " + dc.sections()[sec].name + "!");
    }
    void hit(float dmg) {
        dc.hitAt(dmg, null);
        int df = dc.totalFire();
        if (df > fire) { fire = df; s.fires(fire); for (ServerPlayer p : aboard()) tell(p, "Fire aboard!"); }
    }

    // ---------------------------------------------------------------- fleet / RHIB op helpers
    private static final String[] PRESET_GROUPS = {"Main", "Alpha", "Bravo", "Escort", "Home Guard"};
    private String fleetOrderOp(ServerPlayer p, int shipIdx, int ord, int ox, int oz) {
        var list = FleetOrders.myShips(lv().getServer(), p.getUUID(), s.company());
        int tx = ox == 0 && oz == 0 ? s.getBlockX() : ox, tz = ox == 0 && oz == 0 ? s.getBlockZ() : oz;
        if (shipIdx < 0) {
            // Order entire group (group = -shipIdx - 1, or ALL when shipIdx == -1)
            String grp = shipIdx == -1 ? "ALL" : fleet.group;
            return FleetOrders.issue(lv(), s, p, null, grp, ord, tx, tz);
        }
        if (shipIdx >= list.size()) return "Pick a ship from the fleet list.";
        return FleetOrders.issue(lv(), s, p, list.get(shipIdx).id(), null, ord, tx, tz);
    }
    private String fleetRoeOp(ServerPlayer p, int shipIdx, int roe) {
        var list = FleetOrders.myShips(lv().getServer(), p.getUUID(), s.company());
        if (shipIdx < 0) { fleet.setRoe(roe); return "This ship ROE set to " + FleetOrders.ROE_NAME[Mth.clamp(roe, 0, 2)] + "."; }
        if (shipIdx >= list.size()) return "Pick a ship from the fleet list.";
        return FleetOrders.setFleetRoe(lv(), p, list.get(shipIdx).id(), roe);
    }
    private String fleetGroupOp(ServerPlayer p, int shipIdx, int grpIdx) {
        String g = PRESET_GROUPS[Math.floorMod(grpIdx, PRESET_GROUPS.length)];
        var list = FleetOrders.myShips(lv().getServer(), p.getUUID(), s.company());
        if (shipIdx < 0) { fleet.setGroup(g); return "This ship assigned to group " + g + "."; }
        if (shipIdx >= list.size()) return "Pick a ship from the fleet list.";
        return FleetOrders.setFleetGroup(lv(), p, list.get(shipIdx).id(), g);
    }
    private String loadRhibSupplies(ServerPlayer p) {
        if (dc.repairSupplies < 4) return "Need at least 4 repair kits aboard to transfer to a RHIB.";
        for (RhibEntity r : lv().getEntitiesOfClass(RhibEntity.class, s.getBoundingBox().inflate(s.cls().len * 0.6 + 24, 14, s.cls().len * 0.6 + 24))) {
            if (r.isRemoved()) continue;
            if (!s.getUUID().equals(r.parentShip()) && (s.owner() == null || !s.owner().equals(r.owner()))) continue;
            int moved = r.addSupplies(4);
            if (moved > 0) { dc.repairSupplies -= moved; return "Loaded " + moved + " repair kits onto the RHIB."; }
            return "RHIB repair locker is already full.";
        }
        return "Deploy a RHIB alongside the ship first.";
    }

    // ================================================================ crew, rounds, repair
    long fee(int role) {
        long mul = s.cls().hp >= 950f ? 4L : s.cls().hp >= 750f ? 3L : 2L;
        return FEE[role] * mul / 2;
    }
    private void hire(ServerPlayer p, int role, double shown) {
        if (!on()) { say(p, CLOSED); return; }
        if (role < 0 || role >= ROLE.length || has(role) || Math.round(shown) != fee(role)) return;
        Account a = Account.charge(p, fee(role), "Ship crew: " + ROLE[role]);
        if (a == null) { say(p, "You need " + FreightJobs.money(fee(role)) + " (" + Business.payerName(p) + ")."); return; }
        crew |= 1 << role;
        String m = ROLE[role] + (role == GUNNERS ? " are" : " is") + " aboard now.";
        if (role == OPERATOR) { defence = AUTO; m += " Air defence is on Automatic."; }
        if (role == PILOT) m += " Helicopters can now launch on autonomous missions & charter flights.";
        if (role == MEDIC) m += " Stationed in Medbay — automatically heals injured crew aboard.";
        if (role == FLIGHTOPS) m += " Stationed in Hangar — speeds up flight deck rollout & servicing.";
        say(p, m);
    }
    static Item item(int w) { return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", ROUND[w])); }
    void add(int w, int items) { if (w == ASM && !s.cls().isSub()) s.setMissiles(s.missiles() + items); else mag[w] = Math.min(max(w), mag[w] + items * PER[w]); }
    /** Whole items that still fit. */
    int room(int w) { return Math.max(0, (max(w) - rounds(w)) / PER[w]); }
    private void load(ServerPlayer p, int w) {
        if (w < 0 || w >= WEAPONS) return;
        int want = room(w), got = 0;
        Item it = item(w);
        if (p.getAbilities().instabuild) got = want;
        else for (int i = 0; i < p.getInventory().getContainerSize() && got < want; i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (!st.is(it)) continue;
            int n = Math.min(want - got, st.getCount()); st.shrink(n); got += n;
        }
        if (got > 0) { add(w, got); s.playSound(SoundEvents.IRON_DOOR_CLOSE, 0.9f, 1.2f); }
        say(p, got > 0 ? "Loaded." : want == 0 ? "Full already." : "You carry none: " + new ItemStack(it).getHoverName().getString() + ".");
    }
    public NavalData.Port homePort() { return NavalData.get(lv()).nearest(s.blockPosition(), DOCK); }
    public boolean atOwnPort() {
        NavalData.Port port = homePort();
        return port != null && port.playerPort && port.isOwnerOrMember(s.owner());
    }
    boolean docked() { return homePort() != null; }
    /** Never under what anybody pays for it, so nothing can be bought here and sold there. 0 = cannot be bought. */
    static long price(ServerLevel l, int w) { String id = "indcomplex:" + ROUND[w]; return Math.max(AirMake.readyMade(id), Prices.spotPrice(id, Bank.day(l.getServer()))); }
    private void buy(ServerPlayer p, int w, int n, double shown) {
        if (w < 0 || w >= WEAPONS || n < 1) return;
        if (!on()) { say(p, CLOSED); return; }
        long each = price(lv(), w); n = Math.min(n, room(w));
        if (!docked()) { say(p, "Come within " + DOCK + " blocks of a harbor master to buy."); return; }
        if (n == 0 || each <= 0 || Math.round(shown) != each) { say(p, n == 0 ? "Full already." : "The price has changed. Look again."); return; }
        Account a = Account.charge(p, each * n, "Ship: " + n + " x " + new ItemStack(item(w)).getHoverName().getString());
        if (a == null) { say(p, "You need " + FreightJobs.money(each * n) + " (" + Business.payerName(p) + ")."); return; }
        add(w, n); say(p, "Loaded " + n + " for " + FreightJobs.money(each * n) + ".");
    }
    public long repairCost() {
        long rate = atOwnPort() ? 40L : 80L;
        return (long) Math.ceil(Math.max(0f, s.maxHealth() - s.health())) * rate;
    }
    private void repair(ServerPlayer p, double shown) {
        long c = repairCost();
        if (!docked()) { say(p, "Come within " + DOCK + " blocks of a harbor master for the dock workers."); return; }
        if (fire > 0) { say(p, "Put the fire out first."); return; }
        if (c <= 0) return;
        if (c > Math.round(shown)) { say(p, "The price has changed. Look again."); return; }
        Account a = Account.charge(p, c, "Ship repair");
        if (a == null) { say(p, "You need " + FreightJobs.money(c) + " (" + Business.payerName(p) + ")."); return; }
        s.setHealth(s.maxHealth()); dc.dockRestore(); hangar.dockRestore(); say(p, "Repaired & refitted for " + FreightJobs.money(c) + ".");
    }

    /**
     * Player Naval Port full berth service: owner-cost hull & DC repair, fire suppression, hangar/RHIB refuel,
     * and automatic rearming directly from munitions storage containers near the port pier.
     */
    public String serviceAtPlayerPort(ServerPlayer p, boolean pullMunitions) {
        NavalData.Port port = homePort();
        if (port == null || !port.playerPort) return "Dock within " + DOCK + " blocks of a Player Naval Port first.";
        if (!port.isOwnerOrMember(p.getUUID()) && !p.hasPermissions(2)) return "Only the port owner or company members can service ships here.";
        long cost = repairCost();
        boolean damaged = s.health() < s.maxHealth() - 0.1f || fire > 0;
        if (cost > 0) {
            Account a = Account.charge(p, cost, "Naval Port owner-cost repair");
            if (a == null) return "You need " + FreightJobs.money(cost) + " for owner-cost hull repairs.";
        }
        if (damaged || cost > 0) {
            fire = 0;
            s.fires(0);
            s.setHealth(s.maxHealth());
        }
        dc.dockRestore();
        hangar.dockRestore();
        int loadedItems = 0;
        if (pullMunitions) {
            BlockPos center = port.origin != null ? port.origin : port.pos;
            ServerLevel sl = lv();
            for (BlockPos q : BlockPos.betweenClosed(center.offset(-56, -6, -56), center.offset(56, 8, 56))) {
                if (!ChunkGate.has(sl, q)) continue;
                if (!(sl.getBlockEntity(q) instanceof net.minecraft.world.Container cont)) continue;
                for (int w = 0; w < WEAPONS; w++) {
                    int want = room(w);
                    if (want <= 0) continue;
                    Item it = item(w);
                    int got = 0;
                    for (int slot = 0; slot < cont.getContainerSize() && got < want; slot++) {
                        ItemStack st = cont.getItem(slot);
                        if (!st.is(it)) continue;
                        int take = Math.min(want - got, st.getCount());
                        st.shrink(take);
                        got += take;
                    }
                    if (got > 0) {
                        add(w, got);
                        loadedItems += got;
                        cont.setChanged();
                    }
                }
            }
        }
        String res = "Naval Port service complete: hull 100%, refueled & DC restored"
                + (cost > 0 ? " (owner cost " + FreightJobs.money(cost) + ")" : "")
                + (loadedItems > 0 ? ", rearmed +" + loadedItems + " ordnance item(s) from pier storage." : ".");
        say(p, res);
        return res;
    }
    /** What floats up from a sunk ship. */
    Map<Item, Integer> lost() { Map<Item, Integer> m = new HashMap<>(); for (int i = s.cls().isSub() ? 0 : 1; i < WEAPONS; i++) if (mag[i] >= PER[i]) m.put(item(i), mag[i] / PER[i]); java.util.Arrays.fill(mag, 0); return m; }

    // ================================================================ patrols & fleet missions
    static final WarClass[] PREY = {WarClass.FMB_C, WarClass.COR_C, WarClass.FFG_C, WarClass.COR_R, WarClass.FFG_N};
    static final long[] PAY = {45000, 120000, 260000, 150000, 220000};
    static final int PATROL_TICKS = 24000, PATROL_WAIT = 12000;
    String patrol(ServerPlayer p, int k) {
        if (k < 0 || k >= PREY.length) return "";
        if (!on()) return CLOSED;
        if (!warned.contains(p.getUUID())) return "Read the warning first.";
        if (prey != null) return "You are on a patrol already.";
        long wait = nextPatrol - lv().getGameTime();
        if (wait > 0) return "The next patrol is free in " + (wait / 1200 + 1) + " min.";
        WarShip w = place(PREY[k], RAIDER, 185, 140);
        if (w == null) return "No open water for a raider near here. Sail further out to sea.";
        prey = w.getUUID(); preyFor = p.getUUID(); preyPay = PAY[k]; preyUntil = s.tickCount + PATROL_TICKS; nextPatrol = lv().getGameTime() + PATROL_WAIT;
        target = -1; scan(); target = seen.containsKey(w.getId()) ? w.getId() : -1;
        if (k == 3) return "Embargo runner spotted! Intercept with RHIB or sink if hostile. (Angers raiders only.)";
        if (k == 4) return "Convoy guard active: hostile raider approaching the sea lane. Sink her within 20 min.";
        return "A raider is on the radar. Sink her within 20 minutes.";
    }
    private void patrolTick() {
        Entity e = lv().getEntity(prey);
        if (e instanceof WarShip w && !w.sinking()) {
            if (s.tickCount > preyUntil) { w.discard(); prey = null; say("Time is up. The raider got away."); }
            return;
        }
        boolean won = e instanceof WarShip w && w.sinking() && w.lastAttacker != null && friendOrMe(w.lastAttacker);
        if (won) {
            ServerPlayer p = lv().getServer().getPlayerList().getPlayer(preyFor);
            if (p != null) { Hooks.deposit.deposit(p, preyPay, "Patrol: raider sunk"); p.displayClientMessage(Component.literal("Raider sunk. Patrol pay: " + FreightJobs.money(preyPay)), false); }
            else owed.merge(preyFor, preyPay, Long::sum);
            say("Raider sunk. " + FreightJobs.money(preyPay) + " paid.");
        } else { say("The raider is gone. No pay."); }
        prey = null;
    }
    private boolean friendOrMe(UUID u) { return u.equals(preyFor) || friend(u); }

    /** A ship of the raiders or a target on open water about dist blocks away, ahead first. Only where the world runs. */
    WarShip place(WarClass c, String faction, double dist, double least) {
        for (double d = dist; d >= least; d -= 15) for (int i = 0; i < 24; i++) {
            float yaw = s.getYRot() + (i % 2 == 0 ? 1 : -1) * (i / 2 + 0.5f) * 15;
            double a = yaw * Mth.DEG_TO_RAD, x = s.getX() - Math.sin(a) * d, z = s.getZ() + Math.cos(a) * d, y = s.getY() + s.cls().draft;
            if (!ShipMissiles.path(lv(), s.position(), new Vec3(x, y, z)) || !wet(x, y, z, c.len / 2 + 6, c.draft)) continue;
            if (claimed(x, z, c.len / 2 + 12)) continue;
            WarShip w = NavalWar.spawn(lv(), x, y, z, faction, c, yaw + 90);
            if (w != null) { if (faction.equals(RAIDER)) w.hunts = s.getUUID(); return w; }
        }
        return null;
    }
    private boolean claimed(double x, double z, double r) {
        if (net.indcomplex.command.Site.claimAt(lv(), Mth.floor(x), Mth.floor(z)) != null) return true;
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            if (net.indcomplex.command.Site.claimAt(lv(), Mth.floor(x + Math.cos(a) * r), Mth.floor(z + Math.sin(a) * r)) != null) return true;
        }
        return false;
    }
    private boolean wet(double x, double y, double z, double r, double deep) {
        for (int i = 0; i < 9; i++) {
            double a = i * Math.PI / 4, q = i == 8 ? 0 : r;
            int bx = Mth.floor(x + Math.cos(a) * q), bz = Mth.floor(z + Math.sin(a) * q);
            if (!ChunkGate.hasBlock(lv(), bx, bz)) return false;
            for (int k = 1; k <= Math.ceil(deep) + 1; k++) if (!lv().getFluidState(new BlockPos(bx, Mth.floor(y - k + 0.3), bz)).is(FluidTags.WATER)) return false;
            if (!lv().getBlockState(new BlockPos(bx, Mth.floor(y + 1.3), bz)).isAir()) return false;
        }
        return true;
    }

    // ================================================================ what the screens show
    private void send(ServerPlayer p, int tab, boolean show) { net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(p, new ShipOpsNet.State(state(p, tab, show))); }
    CompoundTag state(ServerPlayer p, int tab, boolean show) {
        CompoundTag t = new CompoundTag();
        t.putInt("ship", s.getId()); t.putInt("tab", tab); t.putBoolean("show", show);
        FleetSale.Offer of = FleetSale.offer(s.cls().id); t.putString("name", of == null ? "Ship" : of.name());
        t.putFloat("hull", s.health()); t.putFloat("max", s.maxHealth()); t.putInt("fire", fire);
        String shown = !note.isEmpty() && (noteFor == null || noteFor.equals(p.getUUID())) && (noteTab < 0 || noteTab == tab) ? note : "";
        t.putInt("order", order); t.putFloat("spd", (float) (s.way() * 20)); t.putInt("dep", depth()); t.putBoolean("course", course); t.putString("note", shown);
        t.putIntArray("way", way.stream().flatMapToInt(java.util.Arrays::stream).toArray());
        t.putInt("mine", at.getOrDefault(p.getUUID(), -1));
        for (int i = 0; i <= DEFENCE; i++) { ServerPlayer h = holder(i); t.putString("st" + i, h == null ? "" : h.getGameProfile().getName()); }
        t.putInt("def", defence); t.putInt("crew", crew); t.putBoolean("warn", !warned.contains(p.getUUID()));
        t.putInt("target", target); t.putInt("shells", mag[BOW]); t.putInt("guncd", gunCd); t.putDouble("range", aimRange); t.putFloat("gy", gunYaw); t.putFloat("gp", gunPitch); t.putBoolean("gunok", gunReady);
        if (ask != null) { t.putString("ask", ask.name); t.putInt("askd", (int) ask.dist); }
        int inc = 0, eta = 9999; for (Contact c : seen.values()) if (c.coming) { inc++; eta = Math.min(eta, c.eta()); }
        t.putInt("inc", inc); t.putInt("eta", eta / 20);
        ListTag l = new ListTag();
        List<Contact> cs = new ArrayList<>(seen.values()); cs.sort(java.util.Comparator.comparingDouble(c -> c.dist));
        for (Contact c : cs) {
            if (l.size() >= 40) break;
            if (tab >= CREW && c.id != target) continue;
            CompoundTag q = new CompoundTag();
            q.putInt("id", c.id); q.putString("n", c.name); q.putByte("k", (byte) c.kind); q.putByte("s", (byte) c.side); q.putInt("d", (int) c.dist);
            q.putFloat("x", (float) c.at.x); q.putFloat("y", (float) c.at.y); q.putFloat("z", (float) c.at.z); q.putFloat("vx", (float) c.v.x); q.putFloat("vy", (float) c.v.y); q.putFloat("vz", (float) c.v.z);
            q.putBoolean("in", c.coming);
            q.putBoolean("vh", c.viaHeli);
            if (c.e instanceof ShipBase b) q.putInt("h", (int) Math.ceil(100 * b.health() / b.maxHealth()));
            l.add(q);
        }
        t.put("con", l);
        ListTag w = new ListTag(); Contact c = chosen();
        for (int i = 0; i < WEAPONS; i++) { CompoundTag q = new CompoundTag(); q.putString("wn", s.cls().weaponName(i)); q.putInt("r", rounds(i)); q.putInt("m", max(i)); q.putInt("rg", range(i)); if (c != null) q.putFloat("t", (float) flight(i, c.dist)); q.putString("why", why(i, c)); if (tab == SUPPLY) { q.putLong("p", price(lv(), i)); q.putInt("per", PER[i]); q.putInt("room", room(i)); } w.add(q); }
        t.put("wep", w);
        if (tab == CREW) for (int i = 0; i < ROLE.length; i++) t.putLong("fee" + i, fee(i));
        if (tab >= CREW) { t.putString("payer", Business.payerName(p)); t.putLong("bal", Hooks.balance.balance(p)); }
        if (tab == SUPPLY || tab == HANGAR) { t.putBoolean("dock", docked()); t.putLong("fix", repairCost()); }
        if (tab == PATROL) { t.putBoolean("onjob", prey != null); if (prey != null) t.putInt("left", (preyUntil - s.tickCount) / 1200); t.putInt("wait", (int) Math.max(0, (nextPatrol - lv().getGameTime() + 1199) / 1200)); }
        if (tab == DAMAGE || tab == HANGAR) { dc.writeState(t); hangar.writeState(p, t); }
        if (tab == FLEET) fleet.writeState(p, t);
        if (tab == SONAR) sonar.writeState(p, t);
        t.putBoolean("sub", s.cls().isSub());
        t.putBoolean("ssbn", s.cls().isSsbn());
        t.putFloat("subDep", s.subDepth());
        return t;
    }
}
