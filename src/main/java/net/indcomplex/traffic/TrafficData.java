/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.traffic;

import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.indcomplex.factions.FactionData;
import net.indcomplex.factions.Nation;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import java.util.*;

public final class TrafficData extends SavedData {
    static final Random RNG = new Random();
    public static final double UNIT_GAP = 13.0, CONVOY_SPEED = 9.0;

    public static final class Convoy {
        public long id;
        public String nation = "", enemy = "", origin = "", dest = "";
        public Route route = new Route();
        public double s, speed;
        public int[] kind = new int[0];
        public float[] hp = new float[0];
        public UUID contract; public int reward; public boolean test;
        public double ambushS = -1; public boolean ambushDone;
        public long holdUntil; public double gap = 999; public long gapT;
        public UUID hostileTo; public long hostileUntil;
        public boolean arrived;
        // transient
        public UUID[] ent = new UUID[0];
        public final List<UUID> raiders = new ArrayList<>();
        public long contractNear; public boolean present;
        public int stuckTicks, pushThroughTicks;

        public boolean alive(int i) { return i >= 0 && i < hp.length && hp[i] > 0; }
        public int trucks() { int n = 0; for (int i = 0; i < hp.length; i++) if (hp[i] > 0 && kind[i] == Kinds.MIL_TRUCK) n++; return n; }
        public int units() { int n = 0; for (float h : hp) if (h > 0) n++; return n; }
        public double offset(int unit) { return unit * UNIT_GAP; }
        public Vec3 leadPos() { double[] p = new double[3]; route.pos(s, p); return new Vec3(p[0], p[1], p[2]); }
    }

    public final Map<String, Double> supply = new HashMap<>();
    public final List<Convoy> convoys = new ArrayList<>();
    long nextId = 1, nextConvoy, lastDrainTick;
    String warKey = "";

    public static TrafficData get(ServerLevel any) {
        return any.getServer().overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(TrafficData::new, TrafficData::load, null), "indcomplex_traffic");
    }

    // ------------------------------------------------------------------ supply
    public double supplyOf(String nation) { return supply.getOrDefault(nation, 1.0); }
    public void addSupply(String nation, double d) { supply.put(nation, Mth.clamp(supplyOf(nation) + d, 0, 1)); setDirty(); }
    public void setSupply(String nation, double v) { supply.put(nation, Mth.clamp(v, 0, 1)); setDirty(); }

    /** every 200 ticks: war drains supply, peace refills it, and a convoy leaves every 10-15 minutes of war */
    public void tick(ServerLevel ow) {
        long now = ow.getGameTime();
        FactionData fd = FactionData.get(ow);
        if (lastDrainTick == 0) lastDrainTick = now;
        double days = (now - lastDrainTick) / 24000.0;
        lastDrainTick = now;
        if (fd.atWar()) {
            String key = fd.warA + "/" + fd.warB + "/" + fd.warEnd;
            if (!key.equals(warKey)) { warKey = key; nextConvoy = now + 1800 + RNG.nextInt(1800); setDirty(); }
            for (String n : new String[]{fd.warA, fd.warB}) supply.put(n, Math.max(0, supplyOf(n) - 0.10 * days));
            if (now >= nextConvoy) {
                nextConvoy = now + 12000 + RNG.nextInt(6000);
                launch(ow, RNG.nextBoolean() ? fd.warA : fd.warB, false, null);
            }
        } else {
            warKey = "";
            for (Nation n : Nation.list()) if (supplyOf(n.id()) < 1) supply.put(n.id(), Math.min(1, supplyOf(n.id()) + 0.25 * days));
        }
        setDirty();
    }

    // ------------------------------------------------------------------ convoys
    /** start a convoy of a nation. Returns a status line (also logged). test = a convoy on the road nearest to `near` for dev testing. */
    public String launch(ServerLevel ow, String nation, boolean test, ServerPlayer near) {
        RoadNet net = RoadNet.get(ow);
        FactionData fd = FactionData.get(ow);
        Route rt = null; String origin = nation, dest = "front";
        if (test) {
            if (near == null) return "test convoy needs a player";
            RoadNet.Hit h = net.nearest(near.getX(), near.getZ(), 400);
            if (h == null) return "no road within 400 blocks";
            RoadNet.Road r = net.roads.get(h.road());
            double toEnd = r.len - h.d(), toStart = h.d();
            rt = new Route();
            if (toEnd >= toStart) RoadNet.append(rt, r, h.d(), r.len); else RoadNet.append(rt, r, h.d(), 0);
            origin = "test start"; dest = r.label;
        } else {
            FactionData.Site cap = fd.capital(nation);
            String enemy = fd.enemyOf(nation);
            FactionData.Site best = null; double bd = 1e18;
            FactionData.Site ecap = enemy == null || enemy.isEmpty() ? null : fd.capital(enemy);
            for (FactionData.Site st : fd.sites) {
                if (!st.nation().equals(nation) || st.capital()) continue;
                double d = ecap == null ? 0 : Math.hypot(st.x() - ecap.x(), st.z() - ecap.z());
                if (best == null || d < bd) { best = st; bd = d; }
            }
            if (cap == null || best == null) { String m = "convoy skipped: " + nation + " has no capital/outpost yet"; IndComplex.LOG.info("traffic: {}", m); return m; }
            rt = net.route(cap.x(), cap.z(), best.x(), best.z(), 120);
            origin = cap.name(); dest = best.name();
            if (rt == null || rt.len < 60) { String m = "convoy skipped: no road route " + origin + " -> " + dest; IndComplex.LOG.info("traffic: {}", m); return m; }
        }
        Convoy c = new Convoy();
        c.id = nextId++; c.nation = nation; c.test = test;
        String en = fd.enemyOf(nation); c.enemy = en == null ? "" : en;
        c.origin = origin; c.dest = dest; c.route = rt; c.s = 4; c.speed = 0;
        int trucks = 2 + RNG.nextInt(2);
        c.kind = new int[trucks + 1]; c.hp = new float[trucks + 1];
        c.kind[0] = Kinds.ESCORT; c.hp[0] = Kinds.HP[Kinds.ESCORT];
        for (int i = 1; i <= trucks; i++) { c.kind[i] = Kinds.MIL_TRUCK; c.hp[i] = Kinds.HP[Kinds.MIL_TRUCK]; }
        c.ent = new UUID[c.kind.length];
        c.ambushS = rt.len * (0.35 + RNG.nextDouble() * 0.3);
        c.s = Math.min(rt.len * 0.5, 30 + c.kind.length * UNIT_GAP);
        if (!test) c.s = Math.min(rt.len * 0.3, 4 + (c.kind.length - 1) * UNIT_GAP);
        convoys.add(c);
        setDirty();
        String m = "convoy " + c.id + " of " + nation + " " + origin + " -> " + dest + " (" + (int) rt.len + " m, " + trucks + " trucks + escort)";
        IndComplex.LOG.info("traffic: {}", m);
        Hooks.postNews.post(ow, "war", Component.literal("Supply convoy leaves " + origin + " for " + dest + " (" + Nation.get(nation).name() + ")"), BlockPos.containing(c.leadPos()));
        return m;
    }

    public static String nationName(String id) { Nation n = Nation.get(id); return n == null ? id : n.name(); }
    public Convoy byId(long id) { for (Convoy c : convoys) if (c.id == id) return c; return null; }

    /** driven every game tick (dt = 1) while a convoy has entities, every 20 ticks otherwise (dt = 20) */
    public void tickConvoy(ServerLevel lv, Convoy c, int dt) {
        long now = lv.getGameTime();
        double target = CONVOY_SPEED;
        if (c.route.n > 1) {
            double bend = c.route.bend(c.s);
            target *= Mth.clamp(1.0 - bend / 100.0, 0.3, 1.0);
            if ((c.route.flagAt(c.s) & Route.BRIDGE) != 0) target *= 0.8;
        }
        double g = now - c.gapT > 30 ? 999 : c.gap;
        boolean held = now < c.holdUntil;
        if (c.pushThroughTicks > 0) {
            c.pushThroughTicks = Math.max(0, c.pushThroughTicks - dt);
            g = 999;
        } else if (!held && g < 12 && c.speed < 0.35) {
            c.stuckTicks += dt;
            if (c.stuckTicks >= 80) { // stuck 4s behind deadlocked civilian traffic -> push cleanly past it
                c.stuckTicks = 0;
                c.pushThroughTicks = 80;
                g = 999;
            }
        } else {
            c.stuckTicks = Math.max(0, c.stuckTicks - dt * 2);
        }
        if (g < 60) target = Math.min(target, Math.sqrt(2 * 5.0 * Math.max(0, g - 2.5)));
        if (held) target = 0;
        double a = (target > c.speed ? 2.0 : 6.0) * dt / 20.0;
        c.speed = target > c.speed ? Math.min(target, c.speed + a) : Math.max(target, c.speed - a);
        c.s += c.speed * dt / 20.0;
        // contract bookkeeping: the player has to stay with the convoy
        if (c.contract != null) {
            ServerPlayer p = lv.getServer().getPlayerList().getPlayer(c.contract);
            if (p != null && p.serverLevel() == lv && p.distanceToSqr(c.leadPos()) < 250 * 250) c.contractNear = now;
        }
        if (!c.ambushDone && c.ambushS > 0 && c.s >= c.ambushS) ambush(lv, c);
        if (c.s >= c.route.len - 3) arrive(lv, c);
    }

    private void ambush(ServerLevel lv, Convoy c) {
        c.ambushDone = true;
        if (c.enemy.isEmpty() && !c.test) return;
        String raiderNation = c.enemy.isEmpty() ? "red_mesa" : c.enemy;
        boolean near = false;
        for (ServerPlayer p : lv.players()) if (p.distanceToSqr(c.leadPos()) < 150 * 150) { near = true; break; }
        if (!near) {
            if (RNG.nextInt(100) < 35) { for (int i = c.hp.length - 1; i >= 1; i--) if (c.hp[i] > 0) { c.hp[i] = 0; break; } }
            setDirty();
            return;
        }
        double[] p = new double[3]; c.route.pos(Math.min(c.route.len, c.s + 38), p);
        float yaw = c.route.yaw(c.s + 38);
        double rx = -Math.cos(yaw * Mth.DEG_TO_RAD), rz = -Math.sin(yaw * Mth.DEG_TO_RAD);
        int n = 3 + RNG.nextInt(2);
        for (int i = 0; i < n; i++) {
            double side = (i % 2 == 0 ? 1 : -1) * (6 + RNG.nextInt(5));
            double along = (i / 2) * 3.0;
            double fx = -Math.sin(yaw * Mth.DEG_TO_RAD), fz = Math.cos(yaw * Mth.DEG_TO_RAD);
            int x = Mth.floor(p[0] + rx * side + fx * along), z = Mth.floor(p[2] + rz * side + fz * along);
            if (!net.indcomplex.core.ChunkGate.hasChunk(lv, x >> 4, z >> 4)) continue;
            int y = lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            Entity e = Hooks.spawnSoldier.spawn(lv, new BlockPos(x, y, z), raiderNation, "trooper");
            if (e != null) { e.addTag("indc_raider"); c.raiders.add(e.getUUID()); }
        }
        c.holdUntil = lv.getGameTime() + 20 * 25;
        for (ServerPlayer pl : lv.players()) if (pl.distanceToSqr(c.leadPos()) < 200 * 200)
            pl.displayClientMessage(Component.literal("Convoy ambushed! " + nationName(raiderNation) + " raiders ahead.").withStyle(ChatFormatting.RED), false);
        Hooks.postNews.post(lv, "war", Component.literal(nationName(c.nation) + " convoy ambushed by " + nationName(raiderNation) + " raiders"), BlockPos.containing(c.leadPos()));
        setDirty();
    }

    private void arrive(ServerLevel lv, Convoy c) {
        c.arrived = true;
        int trucks = c.trucks();
        if (trucks > 0 && !c.test) addSupply(c.nation, 0.10 * trucks + 0.05);
        BlockPos pos = BlockPos.containing(c.route.last()[0], c.route.last()[1], c.route.last()[2]);
        String line = nationName(c.nation) + " convoy reached " + c.dest + ": " + trucks + " of " + (c.kind.length - 1) + " trucks delivered"
                + (c.test ? "" : ", supply now " + Math.round(supplyOf(c.nation) * 100) + "%");
        Hooks.postNews.post(lv, "war", Component.literal(line), pos);
        if (c.contract != null) {
            ServerPlayer p = lv.getServer().getPlayerList().getPlayer(c.contract);
            boolean escorted = lv.getGameTime() - c.contractNear < 20 * 60 * 3;
            if (p != null && trucks > 0 && escorted) {
                int pay = c.reward + 120 * (trucks - 1);
                Hooks.deposit.deposit(p, pay, "convoy escort");
                Hooks.standing.add(p, c.nation, 8, "convoy escort");
                p.sendSystemMessage(Component.literal("Escort complete: " + trucks + " trucks arrived. " + nationName(c.nation) + " pays $" + pay + ".").withStyle(ChatFormatting.GREEN));
                Hooks.postNews.post(lv, "traffic", Component.literal(p.getGameProfile().getName() + " escorted a " + nationName(c.nation) + " convoy to " + c.dest), pos);
            } else if (p != null) p.sendSystemMessage(Component.literal("Escort contract failed: " + (trucks == 0 ? "no trucks arrived." : "you left the convoy.")).withStyle(ChatFormatting.RED));
        }
        IndComplex.LOG.info("traffic: {}", line);
        setDirty();
    }

    /** a convoy vehicle was destroyed (killer may be null) */
    public void unitDestroyed(ServerLevel lv, Convoy c, int unit, ServerPlayer killer, Vec3 at) {
        if (unit < 0 || unit >= c.hp.length) return;
        c.hp[unit] = 0;
        BlockPos bp = BlockPos.containing(at);
        if (c.kind[unit] == Kinds.MIL_TRUCK && !c.test) addSupply(c.nation, -0.08);
        if (killer != null) {
            Hooks.standing.add(killer, c.nation, -6, "destroyed convoy");
            FactionData fd = FactionData.get(lv);
            if (!c.enemy.isEmpty() && fd.atWar() && fd.warBetween(c.nation, c.enemy)) {
                Hooks.standing.add(killer, c.enemy, 3, "destroyed enemy convoy");
                int reward = c.kind[unit] == Kinds.MIL_TRUCK ? 600 : 300;
                Hooks.deposit.deposit(killer, reward, "war contract: convoy");
                killer.sendSystemMessage(Component.literal(nationName(c.enemy) + " pays $" + reward + " for the " + nationName(c.nation) + " " + Kinds.NAME[c.kind[unit]].toLowerCase() + ".").withStyle(ChatFormatting.GOLD));
            }
            Hooks.postNews.post(lv, "war", Component.literal(killer.getGameProfile().getName() + " destroyed a " + nationName(c.nation) + " supply " + (c.kind[unit] == Kinds.MIL_TRUCK ? "truck" : "escort") + " near " + c.dest), bp);
        } else Hooks.postNews.post(lv, "war", Component.literal(nationName(c.nation) + " convoy lost a vehicle"), bp);
        if (c.units() == 0) {
            if (c.contract != null) {
                ServerPlayer p = lv.getServer().getPlayerList().getPlayer(c.contract);
                if (p != null) p.sendSystemMessage(Component.literal("The convoy was destroyed. Escort contract failed.").withStyle(ChatFormatting.RED));
            }
            c.arrived = true;
        }
        setDirty();
    }

    // ------------------------------------------------------------------ loot
    static Item item(Item fallback, String... ids) {
        for (String id : ids) {
            Optional<Item> it = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id.contains(":") ? id : "indcomplex:" + id));
            if (it.isPresent() && it.get() != Items.AIR) return it.get();
        }
        return fallback;
    }
    /** fuel + ammo crates; ids are looked up at runtime so missing modules degrade to vanilla items */
    public static void dropLoot(ServerLevel lv, Vec3 at, boolean big) {
        Item fuel = item(Items.COAL, "fuel_barrel", "crude_oil_barrel", "jerrycan");
        Item ammo = item(Items.GUNPOWDER, "ammo_crate", "rifle_ammo");
        int nf = big ? 2 + RNG.nextInt(2) : 1, na = big ? 1 + RNG.nextInt(2) : 1;
        boolean vanillaFuel = fuel == Items.COAL, vanillaAmmo = ammo == Items.GUNPOWDER;
        for (int i = 0; i < nf; i++) spawnStack(lv, at, new ItemStack(fuel, vanillaFuel ? 12 : 1));
        for (int i = 0; i < na; i++) spawnStack(lv, at, new ItemStack(ammo, vanillaAmmo ? 16 : 1));
        if (big && !vanillaAmmo && ammo != item(Items.AIR, "shotgun_shells")) spawnStack(lv, at, new ItemStack(item(Items.GUNPOWDER, "shotgun_shells"), 12));
    }
    private static void spawnStack(ServerLevel lv, Vec3 at, ItemStack st) {
        ItemEntity ie = new ItemEntity(lv, at.x + (RNG.nextDouble() - 0.5) * 2.5, at.y + 1.2, at.z + (RNG.nextDouble() - 0.5) * 2.5, st);
        ie.setDeltaMovement((RNG.nextDouble() - 0.5) * 0.2, 0.25, (RNG.nextDouble() - 0.5) * 0.2);
        ie.setUnlimitedLifetime();
        lv.addFreshEntity(ie);
    }

    // ------------------------------------------------------------------ save
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        CompoundTag sp = new CompoundTag();
        for (var e : supply.entrySet()) sp.putDouble(e.getKey(), e.getValue());
        t.put("supply", sp);
        t.putLong("nextId", nextId); t.putLong("nextConvoy", nextConvoy); t.putLong("lastDrain", lastDrainTick); t.putString("warKey", warKey);
        ListTag l = new ListTag();
        for (Convoy c : convoys) {
            if (c.arrived) continue;
            CompoundTag k = new CompoundTag();
            k.putLong("id", c.id); k.putString("nation", c.nation); k.putString("enemy", c.enemy); k.putString("origin", c.origin); k.putString("dest", c.dest);
            k.put("route", c.route.toTag()); k.putDouble("s", c.s); k.putIntArray("kind", c.kind);
            ListTag h = new ListTag(); for (float f : c.hp) h.add(net.minecraft.nbt.FloatTag.valueOf(f)); k.put("hp", h);
            if (c.contract != null) { k.putUUID("contract", c.contract); k.putInt("reward", c.reward); }
            k.putBoolean("test", c.test); k.putDouble("ambushS", c.ambushS); k.putBoolean("ambushDone", c.ambushDone);
            l.add(k);
        }
        t.put("convoys", l);
        return t;
    }
    public static TrafficData load(CompoundTag t, HolderLookup.Provider reg) {
        TrafficData d = new TrafficData();
        CompoundTag sp = t.getCompound("supply");
        for (String k : sp.getAllKeys()) d.supply.put(k, sp.getDouble(k));
        d.nextId = Math.max(1, t.getLong("nextId")); d.nextConvoy = t.getLong("nextConvoy"); d.lastDrainTick = t.getLong("lastDrain"); d.warKey = t.getString("warKey");
        ListTag l = t.getList("convoys", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag k = l.getCompound(i);
            Convoy c = new Convoy();
            c.id = k.getLong("id"); c.nation = k.getString("nation"); c.enemy = k.getString("enemy"); c.origin = k.getString("origin"); c.dest = k.getString("dest");
            c.route = Route.fromTag(k.getIntArray("route")); c.s = k.getDouble("s"); c.kind = k.getIntArray("kind");
            ListTag h = k.getList("hp", Tag.TAG_FLOAT); c.hp = new float[h.size()]; for (int j = 0; j < h.size(); j++) c.hp[j] = h.getFloat(j);
            if (c.hp.length != c.kind.length || c.route.n < 2) continue;
            if (k.hasUUID("contract")) { c.contract = k.getUUID("contract"); c.reward = k.getInt("reward"); }
            c.test = k.getBoolean("test"); c.ambushS = k.getDouble("ambushS"); c.ambushDone = k.getBoolean("ambushDone");
            c.ent = new UUID[c.kind.length];
            d.convoys.add(c);
        }
        return d;
    }
}
