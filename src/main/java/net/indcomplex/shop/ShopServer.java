/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shop;

import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Money;
import net.indcomplex.machine.*;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.world.IndustrialNpc;
import net.indcomplex.world.WorldConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.AABB;

import java.util.*;

/** All server-side logic of the Shop floor app: snapshot, remote machine control, hiring, crew, the Automate checklist. Every action checks ownership. */
public final class ShopServer {
    private ShopServer() {}

    public static final long CHEST_PRICE = 30;
    public static final String[] ROLES = {"machinist", "loader", "hauler", "salesperson", "guard", "welder", "aircraft_tech", "sorter"};

    public static int wage(String role) {
        return switch (role) { case "loader" -> WorldConfig.LOADER_WAGE.get(); case "hauler" -> WorldConfig.HAULER_WAGE.get();
            case "salesperson" -> WorldConfig.SALES_WAGE.get(); case "guard" -> WorldConfig.GUARD_WAGE.get();
            case "welder" -> WorldConfig.MACHINIST_WAGE.get() * 3 / 2; case "aircraft_tech" -> WorldConfig.MACHINIST_WAGE.get() * 2;
            case "sorter" -> WorldConfig.LOADER_WAGE.get();
            default -> WorldConfig.MACHINIST_WAGE.get(); };
    }

    static MachineType typeById(String id) {
        for (MachineType t : MachineType.values()) if (t.id.equals(id)) return t;
        return null;
    }

    static long automationPrice() {
        var item = Machines.UPGRADES.get(MachineItems.Upgrade.AUTOMATION);
        if (item == null) return 2500;
        String id = net.indcomplex.economy.Prices.idOf(item.get());
        return net.indcomplex.economy.Prices.priced(id) ? net.indcomplex.economy.Prices.base(id) : 2500;
    }

    // ------------------------------------------------------------------ crew lookup
    static List<IndustrialNpc> workers(ServerPlayer p) {
        List<IndustrialNpc> out = new ArrayList<>();
        for (ServerLevel lv : p.server.getAllLevels())
            out.addAll(lv.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(IndustrialNpc.class),
                    n -> net.indcomplex.business.Business.canUse(p, n.owner()) && !n.isRemoved()));
        return out;
    }
    static List<AutomatonEntity> robots(ServerPlayer p) {
        List<AutomatonEntity> out = new ArrayList<>();
        for (ServerLevel lv : p.server.getAllLevels())
            out.addAll(lv.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(AutomatonEntity.class),
                    n -> net.indcomplex.business.Business.canUse(p, n.owner) && !n.isRemoved()));
        return out;
    }

    // ------------------------------------------------------------------ snapshot
    public static CompoundTag snapshot(ServerPlayer p, String sel, String msg) {
        CompoundTag t = new CompoundTag();
        ShopRegistry reg = ShopRegistry.get(p.server);
        long gt = p.server.overworld().getGameTime();
        t.putString("msg", msg == null ? "" : msg);
        t.putLong("cash", Hooks.balance.balance(p));
        t.putBoolean("prop", !PropertyData.get(p.server.overworld()).accessibleBy(p.getUUID()).isEmpty());
        CompoundTag w = new CompoundTag();
        for (String r : ROLES) w.putInt(r, wage(r));
        if (!net.indcomplex.estate.Estate.on()) w.remove("sorter");
        t.put("wages", w);
        t.putLong("chest", CHEST_PRICE);

        List<IndustrialNpc> ws = workers(p);
        List<AutomatonEntity> bots = robots(p);
        Set<Long> tended = new HashSet<>();
        for (IndustrialNpc n : ws) for (BlockPos b : n.stations()) tended.add(b.asLong());
        for (AutomatonEntity b : bots) for (BlockPos m : b.machines) tended.add(m.asLong());
        for (ShopRegistry.Rec r : reg.recs.values()) if (bots.stream().anyMatch(b -> b.covers(r.pos))) tended.add(r.pos.asLong());
        List<net.indcomplex.orders.RobotList.Rec> far = net.indcomplex.orders.RobotList.far(p.server, r -> net.indcomplex.business.Business.canUse(p, r.owner));   // robotsany
        for (var f : far) for (ShopRegistry.Rec r : reg.recs.values()) if (f.covers(r.pos)) tended.add(r.pos.asLong());

        ListTag ml = new ListTag();
        for (ShopRegistry.Rec r : reg.mine(p.server, p)) {
            var be = reg.loaded(p.server, r);
            if (be == null && !reg.recs.containsKey(r.key())) continue;   // loaded() just found the machine gone
            CompoundTag m = new CompoundTag();
            CompoundTag s = be != null ? ShopRegistry.snapshot(be) : r.snap.copy();
            if (be != null) { r.snap = s; }
            m.merge(s);
            m.putString("key", r.key());
            m.putInt("x", r.pos.getX()); m.putInt("y", r.pos.getY()); m.putInt("z", r.pos.getZ());
            m.putBoolean("loaded", be != null);
            m.putInt("ago", (int) Math.max(0, (gt - r.seen) / 20));
            boolean auto = s.getBoolean("upg") || tended.contains(r.pos.asLong());
            m.putBoolean("auto", auto);
            m.putBoolean("paused", r.paused);
            boolean someoneTends = tended.contains(r.pos.asLong());
            m.putBoolean("tended", someoneTends);
            ListTag q = new ListTag();
            for (String e : r.queue) {
                String[] a = e.split(":");
                Job j = Jobs.get(a[0]) != null ? Jobs.get(a[0]) : Jobs.retired(a[0]);
                q.add(StringTag.valueOf((j == null ? a[0] : ShopRegistry.jobName(j)) + (a.length > 1 && !a[1].equals("-1") ? " x" + a[1] : "")));
            }
            m.put("queue", q);
            if (r.key().equals(sel)) {
                MachineType mt = typeById(s.getString("typeId"));
                ListTag jl = new ListTag();
                if (mt != null) for (Job j : Jobs.forMachine(mt)) {
                    if (j.minTier() > mt.tier) continue;
                    CompoundTag jt = new CompoundTag();
                    jt.putString("id", j.id()); jt.putString("name", ShopRegistry.jobName(j));
                    jl.add(jt);
                }
                m.put("jobs", jl);
            }
            ml.add(m);
        }
        t.put("machines", ml);
        t.putString("sel", sel == null ? "" : sel);

        List<CompoundTag> crewEntries = new ArrayList<>();
        for (IndustrialNpc n : ws) {
            CompoundTag c = new CompoundTag();
            c.putString("kind", "npc"); c.putString("id", n.getUUID().toString());
            c.putString("name", n.npcName()); c.putString("role", n.role()); c.putInt("wage", n.wage());
            c.putBoolean("paused", n.isPaused());
            c.putString("status", workerStatus(p, n, reg));
            if (n.machinePos() != null) c.putString("mkey", n.level().dimension().location() + "|" + n.machinePos().asLong());
            String dim = n.level().dimension().location().toString();
            int px = n.blockPosition().getX(), pz = n.blockPosition().getZ();
            c.putString("dim", dim); c.putInt("px", px); c.putInt("pz", pz);
            c.putString("site", crewSiteLabel(p.server, n.role(), dim, px, pz));
            crewEntries.add(c);
            reg.last.computeIfAbsent(p.getUUID(), k -> new HashMap<>()).put(c.getString("id"), c.copy()); reg.setDirty();
        }
        // workers whose chunk is not loaded: keep the last known entry, greyed ("far away")
        var cache = reg.last.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        Set<String> live = new HashSet<>();
        for (CompoundTag c : crewEntries) live.add(c.getString("id"));
        for (var it = cache.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            if (live.contains(en.getKey())) continue;
            CompoundTag c = en.getValue();
            net.minecraft.server.level.ServerLevel lv = null;
            for (net.minecraft.server.level.ServerLevel l : p.server.getAllLevels()) if (l.dimension().location().toString().equals(c.getString("dim"))) lv = l;
            if (lv == null || net.indcomplex.core.ChunkGate.hasChunk(lv, c.getInt("px") >> 4, c.getInt("pz") >> 4)) { it.remove(); reg.setDirty(); continue; }   // chunk loaded but worker gone = fired/dead
            CompoundTag f = c.copy(); f.putBoolean("far", true);
            if (f.getString("site").isEmpty()) f.putString("site", crewSiteLabel(p.server, f.getString("role"), f.getString("dim"), f.getInt("px"), f.getInt("pz")));
            f.putString("status", "Far away: not loaded (last seen near " + c.getInt("px") + " " + c.getInt("pz") + "). Come closer to change it.");
            crewEntries.add(f);
        }
        for (ServerLevel lv : p.server.getAllLevels())
            for (var sg : lv.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(net.indcomplex.security.SecurityGuard.class), g -> net.indcomplex.business.Business.canUse(p, g.getOwnerId()) && !g.isRemoved())) {
                CompoundTag c = new CompoundTag();
                c.putString("kind", "npc"); c.putBoolean("guard", true); c.putString("id", sg.getUUID().toString());
                c.putString("name", "Guard"); c.putString("role", "guard"); c.putInt("wage", wage("guard"));
                c.putString("site", crewSiteLabel(p.server, "guard", lv.dimension().location().toString(), sg.blockPosition().getX(), sg.blockPosition().getZ()));
                c.putString("status", "Guarding near " + sg.blockPosition().toShortString() + (sg.getHealth() < sg.getMaxHealth() * 0.5f ? " (hurt)" : ""));
                crewEntries.add(c);
            }
        for (AutomatonEntity b : bots) {
            CompoundTag c = new CompoundTag();
            c.putString("kind", "bot"); c.putString("id", Integer.toString(b.getId()));
            c.putString("name", b.label()); c.putString("role", b.maxMachines() > 1 ? "shop robot" : "AGV");
            c.putString("status", b.statusText());
            c.putInt("bat", Math.round(b.batteryFrac() * 100));
            c.putInt("mode", b.mode().ordinal());
            c.putString("site", crewSiteLabel(p.server, "", b.level().dimension().location().toString(), b.blockPosition().getX(), b.blockPosition().getZ()));
            if (Crew.on()) {
                c.putBoolean("crewfix", true);
                c.putBoolean("auto", b.isAuto());
                c.putBoolean("canAuto", b.maxMachines() > 0);
                c.putString("order", net.indcomplex.orders.OrderManager.get(p.server).robotOrder(b));
            }
            crewEntries.add(c);
        }
        for (var f : far) {
            CompoundTag c = new CompoundTag();
            c.putString("kind", "bot"); c.putString("id", "u:" + f.id);
            c.putString("name", f.name); c.putString("role", f.max > 1 ? "shop robot" : "AGV");
            c.putString("status", f.farText(gt));
            c.putString("last", f.pending.isEmpty() ? f.status : "Waiting");
            c.putInt("bat", f.battery);
            c.putInt("mode", f.mode);
            c.putBoolean("farbot", true);
            c.putString("site", crewSiteLabel(p.server, "", f.dim, f.pos.getX(), f.pos.getZ()));
            if (Crew.on()) {
                c.putBoolean("crewfix", true);
                c.putBoolean("auto", f.pending.equals("auto") || f.auto && !f.pending.equals("off"));
                c.putBoolean("canAuto", f.max > 0);
                c.putString("order", f.order);
            }
            crewEntries.add(c);
        }
        crewEntries.sort(java.util.Comparator.comparing((CompoundTag c) -> c.getString("site"))
                .thenComparing(c -> c.getString("kind").equals("bot"))
                .thenComparing(c -> c.getString("name")));
        ListTag cl = new ListTag();
        cl.addAll(crewEntries);
        t.put("crew", cl);
        return t;
    }

    /** Human-readable facility label for a worker or robot so Shop Floor -> Crew can group & filter by facility. */
    private static String crewSiteLabel(net.minecraft.server.MinecraftServer s, String role, String dim, int x, int z) {
        var fr = role == null || role.isEmpty() ? null : net.indcomplex.chips.FabRole.of(role);
        if (fr != null) return fr.plant.title;
        if ("minecraft:overworld".equals(dim)) {
            // Check nearest FabRole plant machine within 24 blocks first (distinguishes Chip Fab vs Jet Factory on shared plots)
            net.indcomplex.chips.FabRole.Plant bestPlant = null;
            double bestDist = 24.0 * 24.0;
            for (var r : ShopRegistry.get(s).recs.values()) {
                if (!"minecraft:overworld".equals(r.dim)) continue;
                double dx = r.pos.getX() - x, dz = r.pos.getZ() - z;
                double d2 = dx * dx + dz * dz;
                if (d2 > bestDist) continue;
                String tid = r.snap.getString("typeId");
                for (var mt : MachineType.values()) {
                    if (!mt.id.equals(tid)) continue;
                    for (var pl : net.indcomplex.chips.FabRole.Plant.values()) {
                        if (pl.has(mt)) { bestPlant = pl; bestDist = d2; break; }
                    }
                    break;
                }
            }
            if (bestPlant != null) return bestPlant.title;
            var claim = PropertyData.get(s.overworld()).claimAt(x, z);
            if (claim != null) {
                if (claim.business != null && !claim.business.isEmpty()) return claim.business;
                if (claim.company()) {
                    var biz = net.indcomplex.business.BizData.get(s).biz.get(claim.biz);
                    if (biz != null && biz.name != null && !biz.name.isEmpty()) return biz.name;
                }
                return "Workshop (" + claim.center(64).getX() + ", " + claim.center(64).getZ() + ")";
            }
        }
        return "Unassigned (" + x + ", " + z + ")";
    }

    static String workerStatus(ServerPlayer p, IndustrialNpc n, ShopRegistry reg) {
        if (n.role().equals("sorter")) return net.indcomplex.estate.Sorters.status(n);
        if (!n.stuck().isEmpty()) return n.stuck();
        if (net.indcomplex.chips.FabRole.of(n.role()) != null) return net.indcomplex.chips.FabCrew.status(n);
        if (n.machinePos() != null && !n.isPaused() && !n.order.status().isEmpty()) return n.order.status();
        if (n.machinePos() == null && (n.role().equals("loader") || n.role().equals("hauler") || n.role().equals("salesperson"))) return n.jobText();
        if (n.isPaused()) return "Paused";
        if (n.machinePos() != null) {
            for (ShopRegistry.Rec r : reg.recs.values()) if (r.pos.equals(n.machinePos())) {
                var be = reg.loaded(p.server, r);
                String pr = be == null ? "" : ShopRegistry.problem(be);
                String jn = r.snap.getString("job");
                return pr.isEmpty() ? "Tending " + r.snap.getString("type") + (jn.isEmpty() ? "" : " (" + jn + ")") : "Waiting: " + pr;
            }
            return "Tending the machine at " + n.machinePos().toShortString();
        }
        return switch (n.role()) {
            case "guard" -> "Guarding";
            default -> "No task yet";
        };
    }

    // ------------------------------------------------------------------ actions
    /** Returns a short message for the player (or ""). */
    public static String act(ServerPlayer p, String action, CompoundTag d) {
        ShopRegistry reg = ShopRegistry.get(p.server);
        ShopRegistry.Rec rec = d.contains("key") ? reg.recs.get(d.getString("key")) : null;
        switch (action) {
            case "refresh" -> { return ""; }
            case "run", "queue", "stop", "qclear", "resume" -> {
                if (rec == null || !ShopRegistry.mayUse(p.server, p, rec)) return "That machine is not yours.";
                if (!remoteAllowed(p, rec)) return "This machine needs an operator on site. Use Automate in its screen.";
                var be = reg.loaded(p.server, rec);
                switch (action) {
                    case "stop" -> {
                        rec.paused = true;
                        if (be != null) {
                            if (be.getLevel() instanceof ServerLevel sl) be.stoppedByPlayer(net.indcomplex.orders.Triggers.attended(sl, be.getBlockPos()));
                            be.remoteStop();
                        }
                        reg.setDirty();
                        return "Stopped.";
                    }
                    case "qclear" -> { rec.queue.clear(); reg.setDirty(); return "Queue cleared."; }
                    case "resume" -> { rec.paused = false; if (be != null) be.allowOrders(); reg.setDirty(); return "Queue running."; }
                    default -> {
                        String id = d.getString("job"); int cycles = d.contains("cycles") ? d.getInt("cycles") : -1;
                        Job j = Jobs.get(id);
                        MachineType mt = typeById(rec.snap.getString("typeId"));
                        Job old = j != null ? j : Jobs.retired(id);
                        if (mt != null && net.indcomplex.machine.SpecialJobs.moved(mt, old)) return net.indcomplex.machine.SpecialJobs.movedText(old);
                        if (j == null || mt == null || !mt.canRun(j)) return "That machine can't make this part.";
                        if (net.indcomplex.economy.JobGate.repFor(j.output().get()) > net.indcomplex.economy.EconData.get(p.server).rep(p.getUUID()))
                            return "Locked: you need more reputation for this part.";
                        rec.paused = false;
                        if (action.equals("run")) {
                            if (be != null && be.remoteRun(id, cycles)) { be.startedByPlayer(); reg.setDirty(); return "Started " + ShopRegistry.jobName(j) + "."; }
                            if (be != null) { // busy with another part: run next
                                if (rec.queue.size() < ShopRegistry.QUEUE_MAX) rec.queue.add(0, id + ":" + cycles);
                                reg.setDirty();
                                return "Finishing the current part first, then " + ShopRegistry.jobName(j) + ".";
                            }
                            rec.queue.add(0, id + ":" + cycles); reg.setDirty();
                            return "Machine is out of range: it starts " + ShopRegistry.jobName(j) + " as soon as its area loads.";
                        }
                        if (rec.queue.size() >= ShopRegistry.QUEUE_MAX) return "Queue is full (" + ShopRegistry.QUEUE_MAX + ").";
                        rec.queue.add(id + ":" + cycles); reg.setDirty();
                        return "Queued " + ShopRegistry.jobName(j) + ".";
                    }
                }
            }
            case "hire" -> { return hire(p, d.getString("role"), rec); }
            case "fire", "pause", "assign" -> {
                Entity e = null;
                try { UUID id = UUID.fromString(d.getString("id")); for (ServerLevel lv : p.server.getAllLevels()) if (e == null) e = lv.getEntity(id); }
                catch (IllegalArgumentException ex) { return ""; }
                if (e instanceof net.indcomplex.security.SecurityGuard sg && net.indcomplex.business.Business.canUse(p, sg.getOwnerId())) {
                    if (!action.equals("fire")) return "Guards can only be let go here.";
                    sg.discard(); return "Guard let go.";
                }
                if (!(e instanceof IndustrialNpc n) || !net.indcomplex.business.Business.canUse(p, n.owner())) return "That worker isn't yours.";
                if (action.equals("fire")) {
                    n.fire(p);
                    var lastMap = ShopRegistry.get(p.server).last;
                    var lc = lastMap.get(p.getUUID()); if (lc != null) lc.remove(n.getUUID().toString());
                    if (n.owner() != null) { var oc = lastMap.get(n.owner()); if (oc != null) oc.remove(n.getUUID().toString()); }
                    return n.npcName() + " let go.";
                }
                if (action.equals("pause")) { n.setPaused(!n.isPaused()); return n.npcName() + (n.isPaused() ? " paused." : " back to work."); }
                if (rec == null || !ShopRegistry.mayUse(p.server, p, rec)) return "Pick one of your machines.";
                if (!n.role().equals("machinist")) return "Only machinists can be moved to a machine here. Others work from chests.";
                return n.assign(rec.pos, (ServerLevel) n.level());
            }
            case "robot" -> {
                if (d.getString("id").startsWith("u:")) return farRobot(p, d.getString("id").substring(2), d.getString("act"));   // robotsany
                Entity e = p.level().getEntity(d.getInt("id"));
                if (e == null) for (ServerLevel lv : p.server.getAllLevels()) if (e == null) e = lv.getEntity(d.getInt("id"));
                if (!(e instanceof AutomatonEntity a) || !a.mayControl(p)) return "That robot isn't yours.";
                String what = d.getString("act");
                net.indcomplex.orders.RobotList.get(p.server).drop(a.getUUID());   // robotsany: the newest command counts
                if (what.equals("auto")) return Crew.on() ? AutoAssign.toggle(p, a) : AutoAssign.run(p, a);
                if (what.equals("clear")) { if (Crew.on()) a.clear(); return a.label() + ": cleared."; }
                if (what.equals("link")) {
                    String[] k = d.getString("key").split("\\|");
                    if (k.length != 2 || !k[0].equals(a.level().dimension().location().toString())) return "Pick a machine near that robot first (MACHINES tab).";
                    try { return net.indcomplex.computer.ComputerServer.toggle(p, a, BlockPos.of(Long.parseLong(k[1]))); }
                    catch (NumberFormatException x) { return "Pick a machine first."; }
                }
                switch (what) { case "stop" -> a.applyAction(4); case "dock" -> a.applyAction(3); case "follow" -> a.applyAction(2);
                    case "haul" -> a.applyAction(0); case "tend" -> a.applyAction(1); default -> { } }
                return a.label() + ": " + a.mode().name().toLowerCase() + ".";
            }
            case "robots" -> { return AutoAssign.all(p, d.getString("act")); }
            case "abuy" -> { return automateBuy(p, rec, d.getString("what")); }
            default -> { return ""; }
        }
    }

    /** robotsany: a button for a robot that is not loaded: applied as soon as its place is loaded (the keeper loads it now). */
    public static String farRobot(ServerPlayer p, String id, String what) {
        if (!net.indcomplex.orders.RobotList.on()) return "This is switched off on this server right now.";
        var list = net.indcomplex.orders.RobotList.get(p.server);
        net.indcomplex.orders.RobotList.Rec r;
        try { r = list.rec(java.util.UUID.fromString(id)); } catch (IllegalArgumentException x) { r = null; }
        if (r == null || !net.indcomplex.business.Business.canUse(p.getUUID(), r.owner)) return "That robot isn't yours.";
        if (what.equals("link")) return "Pick machines when you are near that robot, or switch it to Auto.";
        if (what.equals("auto")) what = r.auto || r.pending.equals("auto") ? "off" : "auto";
        if (!java.util.Set.of("auto", "off", "clear", "stop", "dock", "follow", "haul", "tend").contains(what)) return "";
        list.ask(r, what, p.getUUID());
        return r.name + " at " + r.at() + ": sent, it applies as soon as its place loads.";
    }

    public static boolean remoteAllowed(ServerPlayer p, ShopRegistry.Rec rec) {
        CompoundTag s = rec.snap;
        if (s.getBoolean("upg")) return true;
        for (IndustrialNpc n : workers(p)) if (n.stations().contains(rec.pos)) return true;
        for (AutomatonEntity b : robots(p)) if (b.machines.contains(rec.pos) || b.covers(rec.pos)) return true;
        return false;
    }

    private static final net.minecraft.server.level.TicketType<net.minecraft.world.level.ChunkPos> HIRE_REACH =
            net.minecraft.server.level.TicketType.create("indcomplex_hire_reach", Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong), 600);

    /** Temporarily loads the chunk around a remote machine or facility so remote tablet hiring always works. */
    public static void loadAt(ServerLevel sl, BlockPos pos) {
        if (sl == null || pos == null) return;
        var cp = new net.minecraft.world.level.ChunkPos(pos);
        sl.getChunkSource().addRegionTicket(HIRE_REACH, cp, 2, cp);
        sl.getChunk(cp.x, cp.z);
    }

    private static ServerLevel levelOf(net.minecraft.server.MinecraftServer s, ShopRegistry.Rec rec) {
        if (rec != null && rec.dim != null && !rec.dim.isEmpty()) {
            var rl = net.minecraft.resources.ResourceLocation.tryParse(rec.dim);
            if (rl != null) {
                ServerLevel lv = s.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, rl));
                if (lv != null) return lv;
            }
        }
        return s.overworld();
    }

    // ------------------------------------------------------------------ hiring
    public static String hire(ServerPlayer p, String role, ShopRegistry.Rec rec) {
        if (!Arrays.asList(ROLES).contains(role)) return "";
        ServerLevel sl = p.serverLevel();
        long day = net.indcomplex.core.Days.of(sl);
        int fee = wage(role);
        if (role.equals("welder") || role.equals("aircraft_tech")) {
            if (rec == null || !ShopRegistry.mayUse(p.server, p, rec)) return "Pick one of your machines on the left first. (You need property and a machine.)";
            loadAt(levelOf(p.server, rec), rec.pos);
            var cbe = ShopRegistry.get(p.server).loaded(p.server, rec);
            if (cbe == null) return "Go to that machine first: it isn't loaded.";
            return hireCrew(p, cbe, fee, role);
        }
        if (role.equals("machinist")) {
            if (rec == null || !ShopRegistry.mayUse(p.server, p, rec)) return "Pick one of your machines on the left first. (You need property and a machine.)";
            loadAt(levelOf(p.server, rec), rec.pos);
            var be = ShopRegistry.get(p.server).loaded(p.server, rec);
            if (be == null) return "Go to that machine first: it isn't loaded.";
            return hireMachinist(p, be, fee);
        }
        if (role.equals("sorter")) return net.indcomplex.estate.Sorters.hireHere(p).say();
        return hireAt(p, role, p.blockPosition(), sl);
    }

    /** Hires a site worker (guard, hauler, loader, salesperson) directly at a chosen facility location (works remotely from the tablet). */
    public static String hireAt(ServerPlayer p, String role, BlockPos spawn, ServerLevel sl) {
        if (!Arrays.asList(ROLES).contains(role)) return "";
        loadAt(sl, spawn);
        // Pick a safe standing Y at the facility spot
        int sy = sl.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn.getX(), spawn.getZ());
        if (spawn.getY() > sl.getMinBuildHeight() + 2 && sl.getBlockState(spawn).getCollisionShape(sl, spawn).isEmpty()
                && sl.getBlockState(spawn.above()).getCollisionShape(sl, spawn.above()).isEmpty()
                && !sl.getBlockState(spawn.below()).getCollisionShape(sl, spawn.below()).isEmpty()) sy = spawn.getY();
        BlockPos at = new BlockPos(spawn.getX(), sy, spawn.getZ());
        long day = net.indcomplex.core.Days.of(sl);
        int fee = wage(role);
        IndustrialNpc n = net.indcomplex.world.World.NPC.get().create(sl);
        if (n == null) return "";
        if (role.equals("guard")) {
            if (!Hooks.charge.charge(p, fee, "Hire guard")) return "You need $" + fee + " for the signing fee.";
            var g = Hooks.spawnGuard.spawn(sl, at, p.getUUID(), "property");
            if (g == null) {
                n.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
                n.setup("ironclad_security", "guard", "soldier", null, at);
                n.hireWorker(p.getUUID(), day, at);
                sl.addFreshEntity(n);
            }
            return "Guard hired ($" + fee + "/day) at " + at.getX() + ", " + at.getZ() + ". They defend this site and hold fire until provoked.";
        }
        if (!Hooks.charge.charge(p, fee, "Hire " + role)) return "You need $" + fee + " for the signing fee.";
        n.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        n.setup("machinist_union", role, role.equals("salesperson") ? "salesperson" : "machinist", null, at);
        n.hireWorker(p.getUUID(), day, at);
        sl.addFreshEntity(n);
        p.sendSystemMessage(net.minecraft.network.chat.Component.literal(n.npcName() + " hired as " + role + " ($" + fee + "/day) at " + at.getX() + ", " + at.getZ() + ".")
                .withStyle(net.minecraft.ChatFormatting.GOLD));
        return n.npcName() + " hired as " + role + " ($" + fee + "/day) at " + at.getX() + ", " + at.getZ() + ".";
    }

    static String hireCrew(ServerPlayer p, ProductionMachineBlockEntity m, int fee, String role) {
        ServerLevel sl = (ServerLevel) m.getLevel();
        BlockPos controller = m.getBlockPos();
        for (IndustrialNpc n : sl.getEntitiesOfClass(IndustrialNpc.class, new AABB(controller).inflate(24)))
            if (controller.equals(n.machinePos()) && role.equals(n.role())) return "This machine already has a " + role.replace('_', ' ') + ".";
        if (!Hooks.charge.charge(p, fee, "Hire " + role.replace('_', ' '))) return "You need $" + fee + " for the signing fee.";
        IndustrialNpc npc = net.indcomplex.world.World.NPC.get().create(sl);
        if (npc == null) return "";
        BlockPos spot = Multiblock.cell(controller, m.facing(), Math.min(m.machineType().w - 1, m.machineType().w / 2 + 1), 0, -1);
        npc.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, m.facing().toYRot(), 0);
        npc.setup("machinist_union", role, "machinist", null, controller);
        npc.hire(controller, p.getUUID(), net.indcomplex.core.Days.of(sl));
        sl.addFreshEntity(npc);
        return npc.npcName() + " hired as " + role.replace('_', ' ') + " ($" + fee + "/day) and works the " + m.machineType().display + ": that machine runs 35% faster.";
    }

    static String hireMachinist(ServerPlayer p, ProductionMachineBlockEntity m, int fee) {
        ServerLevel sl = (ServerLevel) m.getLevel();
        BlockPos controller = m.getBlockPos();
        for (IndustrialNpc n : sl.getEntitiesOfClass(IndustrialNpc.class, new AABB(controller).inflate(24)))
            if (controller.equals(n.machinePos())) return "This machine already has a machinist.";
        if (!Hooks.charge.charge(p, fee, "Hire machinist")) return "You need $" + fee + " for the signing fee.";
        IndustrialNpc npc = net.indcomplex.world.World.NPC.get().create(sl);
        if (npc == null) return "";
        BlockPos spot = Multiblock.cell(controller, m.facing(), m.machineType().w / 2, 0, -1);
        npc.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, m.facing().toYRot(), 0);
        npc.setup("machinist_union", "machinist", "machinist", null, controller);
        npc.hire(controller, p.getUUID(), net.indcomplex.core.Days.of(sl));
        sl.addFreshEntity(npc);
        return npc.npcName() + " hired ($" + fee + "/day) and is tending the " + m.machineType().display + ". Put stock in a chest touching the machine.";
    }

    // ------------------------------------------------------------------ Automate checklist
    public static CompoundTag automate(ServerPlayer p, ShopRegistry.Rec rec, String msg) {
        CompoundTag t = new CompoundTag();
        t.putString("msg", msg == null ? "" : msg);
        t.putLong("cash", Hooks.balance.balance(p));
        if (rec == null) { t.putString("error", "Machine not found. Put it on your property and open it once."); return t; }
        ShopRegistry reg = ShopRegistry.get(p.server);
        var be = reg.loaded(p.server, rec);
        t.putString("key", rec.key());
        t.putString("name", rec.snap.getString("type"));
        ListTag items = new ListTag();
        boolean mine = ShopRegistry.mayUse(p.server, p, rec);
        items.add(item("It is yours (on your property)", mine, "", 0, ""));
        if (!mine) { t.put("items", items); return t; }
        boolean chest = be != null && !containersAround(be).isEmpty();
        items.add(item("A chest touching the machine (stock + cutting inserts in, parts out)", chest, chest ? "" : "chest", CHEST_PRICE, "Add chest"));
        boolean upg = rec.snap.getBoolean("upg");
        boolean worker = false;
        for (IndustrialNpc n : workers(p)) if (n.stations().contains(rec.pos)) worker = true;
        for (AutomatonEntity b : robots(p)) if (b.machines.contains(rec.pos) || b.covers(rec.pos)) worker = true;
        items.add(item("Automation module installed (feeds itself from the chest)", upg, upg ? "" : "upgrade", automationPrice(), "Buy + install"));
        items.add(item("A machinist or robot tending it (alternative)", worker, worker ? "" : "machinist", wage("machinist"), "Hire machinist"));
        boolean job = !rec.snap.getString("job").isEmpty();
        items.add(item("A part chosen (Shop floor app > Machines > pick a part)", job, "", 0, ""));
        t.put("items", items);
        t.putBoolean("ready", mine && chest && (upg || worker) && job);
        return t;
    }

    static CompoundTag item(String label, boolean ok, String act, long price, String btn) {
        CompoundTag c = new CompoundTag();
        c.putString("label", label); c.putBoolean("ok", ok); c.putString("act", act); c.putLong("price", price); c.putString("btn", btn);
        return c;
    }

    static List<BlockPos> containersAround(ProductionMachineBlockEntity be) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos n : Multiblock.neighbors(be.getBlockPos(), be.facing(), be.machineType())) {
            BlockEntity e = be.getLevel().getBlockEntity(n);
            if (e instanceof Container && !(e instanceof HopperBlockEntity) || be.getLevel().getBlockState(n).getBlock() instanceof net.indcomplex.storage.StorageBlock) out.add(n);
            else if (e != null && !(e instanceof MachinePartBlockEntity) && e != be
                    && be.getLevel().getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, n, null) != null && !(e instanceof MultiblockBlockEntity)) out.add(n);
        }
        return out;
    }

    static String automateBuy(ServerPlayer p, ShopRegistry.Rec rec, String what) {
        if (rec == null || !ShopRegistry.mayUse(p.server, p, rec)) return "That machine is not yours.";
        var be = ShopRegistry.get(p.server).loaded(p.server, rec);
        if (be == null) return "Stand near the machine first.";
        ServerLevel sl = (ServerLevel) be.getLevel();
        switch (what) {
            case "chest" -> {
                BlockPos at = null;
                for (BlockPos n : Multiblock.neighbors(be.getBlockPos(), be.facing(), be.machineType())) {
                    if (n.getY() != be.getBlockPos().getY()) continue;
                    if (!sl.getBlockState(n).isAir() || !sl.getBlockState(n.above()).isAir() || sl.getBlockState(n.below()).isAir()) continue;
                    if (at == null || n.distSqr(p.blockPosition()) < at.distSqr(p.blockPosition())) at = n.immutable();
                }
                if (at == null) return "No free floor next to the machine. Clear a spot beside it.";
                if (!Hooks.charge.charge(p, CHEST_PRICE, "Chest for machine")) return "You need " + Money.fmt(CHEST_PRICE) + ".";
                sl.setBlock(at, Blocks.CHEST.defaultBlockState(), 3);
                return "Chest placed at " + at.toShortString() + ". Put stock in it; parts come back into it.";
            }
            case "upgrade" -> {
                var item = Machines.UPGRADES.get(MachineItems.Upgrade.AUTOMATION);
                if (item == null) return "";
                if (be.has(MachineItems.Upgrade.AUTOMATION)) return "Already installed.";
                long price = automationPrice();
                for (int i = ProductionMachineBlockEntity.UP0; i < ProductionMachineBlockEntity.UP0 + ProductionMachineBlockEntity.UP_N; i++) {
                    if (!be.inv.getStackInSlot(i).isEmpty()) continue;
                    if (!Hooks.charge.charge(p, price, "Automation module")) return "You need " + Money.fmt(price) + ".";
                    be.inv.setStackInSlot(i, new ItemStack(item.get()));
                    return "Automation module installed (" + Money.fmt(price) + ").";
                }
                return "All upgrade slots are full. Remove one in the machine screen.";
            }
            case "machinist" -> { return hireMachinist(p, be, wage("machinist")); }
            default -> { return ""; }
        }
    }
}
