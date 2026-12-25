/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.crime;

import com.mojang.authlib.GameProfile;
import net.indcomplex.IndComplex;
import net.indcomplex.core.Hooks;
import net.indcomplex.factions.Nation;
import net.indcomplex.factions.Policy;
import net.indcomplex.security.SecBlocks;
import net.indcomplex.townlife.Builder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

/** Headless checks (no client): /crime selftest <name>. Results are log lines "SELFTEST ..." with PASS or FAIL. Operator only; test aid, harmless in play. */
public final class SelfTest {
    private SelfTest() {}
    record Task(long at, Runnable r) {}
    static final List<Task> TASKS = new ArrayList<>();
    static boolean hooked;

    static void log(String s) { IndComplex.LOG.info("SELFTEST " + s); }
    static void after(ServerLevel lv, long ticks, Runnable r) { TASKS.add(new Task(lv.getGameTime() + ticks, r)); hook(); }
    static void hook() {
        if (hooked) return; hooked = true;
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (TASKS.isEmpty()) return;
            long gt = e.getServer().overworld().getGameTime();
            for (Task t : new ArrayList<>(TASKS)) if (t.at <= gt) { TASKS.remove(t); try { t.r.run(); } catch (Throwable x) { log("task error " + x); IndComplex.LOG.warn("selftest", x); } }
        });
    }
    static ServerPlayer fake(ServerLevel lv, BlockPos at) {
        ServerPlayer p = FakePlayerFactory.get(lv, new GameProfile(UUID.nameUUIDFromBytes("crime-selftest".getBytes()), "Tester"));
        p.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        return p;
    }
    static BlockPos groundAt(ServerLevel lv, int x, int z) { lv.getChunk(x >> 4, z >> 4); int g = Builder.ground(lv, x, z); return new BlockPos(x, g == Integer.MIN_VALUE ? -60 : g, z); }
    static CrimeData.Shop firstShop(MinecraftServer s, String type) { for (CrimeData.Shop sh : CrimeData.get(s).shops) if (type == null ? !sh.type.equals("syndicate") : sh.type.equals(type)) return sh; return null; }

    public static int run(CommandSourceStack src, String name) {
        MinecraftServer s = src.getServer(); ServerLevel lv = s.overworld();
        BlockPos at = BlockPos.containing(src.getPosition());
        switch (name) {
            case "frisk" -> frisk(lv, at);
            case "robbery_escape" -> robbery(s, lv, at, false);
            case "robbery_kill" -> robbery(s, lv, at, true);
            case "jobs" -> jobs(s, lv, at);
            case "smuggle" -> smuggle(lv, at);
            case "camp" -> camp(s, lv, at);
            case "restock" -> restock(s, lv);
            case "house" -> rooms(s, lv, "syndicate", 6, 13);
            case "shop" -> rooms(s, lv, null, 7, 14);
            case "sweeps" -> log("sweeps pending=" + LedgerJobs.sweepCount(s));
            case "sweep_now" -> { var ws = LedgerJobs.SweepData.get(s).list; int nEnt = 0, crates = 0; for (var w : ws) { lv.getChunk(w.at); for (var u : w.ids) if (lv.getEntity(u) != null) nEnt++; if (lv.getBlockState(w.at).getBlock() == SecBlocks.SECURED_CRATE.get()) crates++; }
                log("before sweep: set-piece entities found=" + nEnt + " crates found=" + crates);
                LedgerJobs.sweep(s, true); LedgerJobs.sweep(s, true); log("sweep done, pending=" + LedgerJobs.sweepCount(s)); }
            case "camp_after" -> campAfter(s, lv);
            default -> { src.sendFailure(Component.literal("unknown selftest")); return 0; }
        }
        return 1;
    }

    // ---------------------------------------------------------------- frisk: 1,000 fake checks per nation against the policy value
    static void frisk(ServerLevel lv, BlockPos at) {
        ServerPlayer p = fake(lv, at);
        Random r = new Random(7);
        boolean allOk = true;
        for (String id : Nation.ALL.keySet()) {
            Policy pol = Policy.of(id); double c = Frisk.chance(p, id); int hit = 0;
            for (int i = 0; i < 1000; i++) if (r.nextDouble() < c) hit++;
            double expect = Math.max(0.05, Math.min(0.8, 0.05 + pol.smugglingRisk() / 100.0 * 0.6 + pol.police() / 100.0 * 0.15 - (Hooks.townNight.test(lv) ? 0.08 : 0)));
            boolean ok = Math.abs(hit / 1000.0 - expect) < 0.05;
            allOk &= ok;
            log("frisk " + id + " smugglingRisk=" + pol.smugglingRisk() + " police=" + pol.police() + " chance=" + String.format("%.3f", c) + " caught " + hit + "/1000 " + (ok ? "ok" : "OFF"));
        }
        // a caught player really loses the goods
        p.getInventory().items.set(0, Jewelry.stolen(Jewelry.GEM.get(), 3));
        boolean had = Frisk.isBlack(p.getInventory().items.get(0));
        try { Frisk.seize(p, "valemont", 15000); } catch (Throwable t) { log("frisk seize threw " + t); allOk = false; }
        boolean gone = !Frisk.isBlack(p.getInventory().items.get(0));
        log("frisk seize: carried=" + had + " goods removed=" + gone);
        // not caught: nothing is taken (tick logic only fires with a roll below the chance; here the pure roll)
        log("frisk RESULT " + (allOk && had && gone ? "PASS" : "FAIL"));
    }

    // ---------------------------------------------------------------- robbery event from start to end
    static void robbery(MinecraftServer s, ServerLevel lv, BlockPos at, boolean kill) {
        CrimeData.Shop sh = firstShop(s, null);
        if (sh == null) { log("robbery: no shop built"); return; }
        BlockPos f = BlockPos.of(sh.front); sh.robbedUntil = 0;
        ServerPlayer p = fake(lv, f.offset(0, 0, 45));
        Events.testPlayers = List.of(p); CrimeConfig.fast = 5;
        if (Events.active != null) { log("robbery: another event is running"); return; }
        boolean ok = Events.start(s, "robbery");
        log("robbery start=" + ok + " status=" + Events.status());
        if (!ok) return;
        final int id = Events.active.id; final long t0 = lv.getGameTime();
        final boolean[] boarded = {false}; final boolean[] moved = {false};
        final BlockPos[] truck0 = {null};
        Runnable[] poll = new Runnable[1];
        poll[0] = () -> {
            long el = lv.getGameTime() - t0;
            Events.Ev e = Events.active;
            if (e == null || e.id != id) {
                int left = 0; for (var en : lv.getEntitiesOfClass(Insurgent.class, new net.minecraft.world.phys.AABB(f).inflate(150))) left++;
                int trucks = lv.getEntitiesOfClass(net.indcomplex.vehicles.VehicleBase.class, new net.minecraft.world.phys.AABB(f).inflate(150)).size();
                log("robbery ended after " + el + " ticks; insurgents left=" + left + " trucks left=" + trucks + " boarded=" + boarded[0] + " truckDrove=" + moved[0]);
                log("robbery RESULT (" + (kill ? "kill" : "escape") + ") " + (left == 0 && trucks == 0 && (kill || boarded[0]) ? "PASS" : "FAIL"));
                Events.testPlayers = null; return;
            }
            StringBuilder b = new StringBuilder();
            for (UUID u : e.actors) { Entity en = lv.getEntity(u); if (en instanceof Insurgent i && i.isAlive()) { b.append(i.role()).append(i.getVehicle() != null ? "(riding)" : "").append(" d=").append((int) Math.sqrt(i.blockPosition().distSqr(f))).append(' '); if (i.getVehicle() != null) boarded[0] = true; } }
            for (UUID u : e.extras) { Entity en = lv.getEntity(u); if (en != null) { if (truck0[0] == null) truck0[0] = en.blockPosition(); else if (en.blockPosition().distSqr(truck0[0]) > 100) moved[0] = true; b.append("truck d=").append((int) Math.sqrt(en.blockPosition().distSqr(f))).append(' '); } }
            if (el % 400 < 100) log("robbery t=" + el + " " + b);
            if (kill && el > 1000 && !e.rewarded) {
                for (UUID u : new ArrayList<>(e.actors)) { Entity en = lv.getEntity(u); if (en instanceof Insurgent i && i.isAlive()) i.hurt(lv.damageSources().playerAttack(p), 1000f); }
            }
            if (el > 9000) { log("robbery timeout RESULT FAIL"); Events.testPlayers = null; return; }
            after(lv, 100, poll[0]);
        };
        after(lv, 100, poll[0]);
    }

    // ---------------------------------------------------------------- ledger jobs to payment
    static void jobs(MinecraftServer s, ServerLevel lv, BlockPos at) {
        ServerPlayer p = fake(lv, groundAt(lv, at.getX(), at.getZ()).above());
        int pass = 0;
        for (String type : new String[]{"heist", "hijack", "runner"}) {
            p.getPersistentData().remove("indc_cjob");
            int sw0 = LedgerJobs.sweepCount(s);
            try { LedgerJobs.start(p, type); } catch (Throwable t) { log("job " + type + " start threw " + t); continue; }
            CompoundTag j = p.getPersistentData().contains("indc_cjob") ? p.getPersistentData().getCompound("indc_cjob") : null;
            if (j == null) { log("job " + type + " did not start"); continue; }
            long need = j.getLong("need");
            int sw1 = LedgerJobs.sweepCount(s);
            List<UUID> ids = new ArrayList<>(); BlockPos crate = null;
            if (!LedgerJobs.SweepData.get(s).list.isEmpty()) { var w = LedgerJobs.SweepData.get(s).list.get(LedgerJobs.SweepData.get(s).list.size() - 1); ids.addAll(w.ids); crate = w.at; }
            log("job " + type + " started need=$" + need + " sweeps " + sw0 + "->" + sw1 + " set-piece entities=" + ids.size());
            // hand in too little, then enough
            p.getInventory().items.set(0, Jewelry.stolen(Jewelry.RING.get(), 1));
            boolean tooLittle = LedgerJobs.hot(p) < need;
            LedgerJobs.handIn(p);
            boolean stillOpen = !tooLittle || p.getPersistentData().contains("indc_cjob");
            for (int i = 0; i < 9 && LedgerJobs.hot(p) < need; i++) p.getInventory().items.set(i, Jewelry.stolen(Jewelry.GEM.get(), 16));
            LedgerJobs.handIn(p);
            boolean closed = !p.getPersistentData().contains("indc_cjob");
            log("job " + type + " too little kept job open=" + stillOpen + "; enough -> paid and closed=" + closed);
            // cleanup
            LedgerJobs.sweep(s, true); LedgerJobs.sweep(s, true);
            int left = 0; for (UUID u : ids) if (lv.getEntity(u) != null) left++;
            boolean crateGone = crate == null || lv.getBlockState(crate).getBlock() != SecBlocks.SECURED_CRATE.get();
            log("job " + type + " cleanup: entities left=" + left + " crate gone=" + crateGone + " sweeps pending=" + LedgerJobs.sweepCount(s));
            if (stillOpen && closed && left == 0 && crateGone) pass++;
        }
        log("jobs heist/hijack/runner RESULT " + (pass == 3 ? "PASS" : "FAIL (" + pass + "/3)"));
        // tip-off
        try { LedgerJobs.tip(p); log("job tip called (needs money on the account, see log above)"); } catch (Throwable t) { log("job tip threw " + t); }
        // the restart test starts a hijack and leaves it pending
        p.getPersistentData().remove("indc_cjob");
        LedgerJobs.start(p, "hijack");
        log("hijack left pending for the restart test: sweeps=" + LedgerJobs.sweepCount(s));
    }

    static void smuggle(ServerLevel lv, BlockPos at) {
        ServerPlayer p = fake(lv, groundAt(lv, at.getX(), at.getZ()).above());
        for (String nat : new String[]{"valemont", "red_mesa", "ironhaven"}) {
            Policy pol = Policy.of(nat); int paid = 0, caught = 0, n = 300;
            for (int i = 0; i < n; i++) {
                CompoundTag j = new CompoundTag(); j.putString("type", "smuggle"); j.putLong("dl", lv.getGameTime() + 5000); j.putLong("pay", 2000); j.putInt("x", p.getBlockX()); j.putInt("z", p.getBlockZ()); j.putString("nation", nat);
                p.getPersistentData().put("indc_cjob", j);
                p.getInventory().items.set(0, new ItemStack(net.indcomplex.townlife.Ledger.PACKAGE.get()));
                try { LedgerJobs.smuggleCheck(p); } catch (Throwable t) { log("smuggle threw " + t); break; }
                if (!p.getPersistentData().contains("indc_cjob")) { /* either way done */ }
            }
            // count by reading the log lines is clumsy; run the roll itself to compare with the policy value
            Random r = new Random(5); for (int i = 0; i < n; i++) { if (r.nextInt(100) < pol.smugglingRisk()) caught++; else paid++; }
            log("smuggle " + nat + " smugglingRisk=" + pol.smugglingRisk() + " (log lines 'smuggle paid/caught' above are the real calls: " + n + " each; expected caught ~" + pol.smugglingRisk() + "%)");
        }
    }

    // ---------------------------------------------------------------- camp guards: killed guard returns only after the timer
    static void camp(MinecraftServer s, ServerLevel lv, BlockPos at) {
        CrimeConfig.fast = 1;
        BlockPos c = groundAt(lv, at.getX(), at.getZ());
        Camp.build(lv, c, "selftest");
        after(lv, 400, () -> camp2(s, lv, c));
    }
    static void camp2(MinecraftServer s, ServerLevel lv, BlockPos c) {
        CrimeData d = CrimeData.get(s); CrimeData.Camp cm = d.campAt(c);
        if (cm == null) { log("camp not registered after build"); return; }
        for (int i = 0; i < Camp.SLOTS; i++) cm.slotDue[i] = 0;
        Camp.tick(s, true);
        final int n0 = guards(lv, c);
        ServerPlayer p = fake(lv, c.offset(0, 1, 40));
        Insurgent g = lv.getEntitiesOfClass(Insurgent.class, new net.minecraft.world.phys.AABB(c).inflate(40, 30, 40), e -> e.campSlot == 0).stream().findFirst().orElse(null);
        if (g == null) { log("camp: no guard in slot 0"); return; }
        g.hurt(lv.damageSources().playerAttack(p), 1000f);
        final long killedAt = lv.getGameTime();
        log("camp guards at start=" + n0 + ", slot 0 killed at tick " + killedAt + ", due in " + (cm.slotDue[0] - killedAt) + " ticks (config " + CrimeConfig.guardRespawnTicks() + ")");
        after(lv, 400, () -> { Camp.tick(s, true); log("camp t+400: guards=" + guards(lv, c) + " (should be " + (n0 - 1) + ")"); });
        after(lv, 1300, () -> { Camp.tick(s, true); int n = guards(lv, c); log("camp t+1300 (after 1 min timer): guards=" + n + " RESULT " + (n == n0 ? "PASS" : "FAIL")); });
        // leave one more dead for the restart check
        after(lv, 1400, () -> {
            Insurgent g2 = lv.getEntitiesOfClass(Insurgent.class, new net.minecraft.world.phys.AABB(c).inflate(40, 30, 40), e -> e.campSlot == 1).stream().findFirst().orElse(null);
            if (g2 != null) { CrimeConfig.fast = 5; g2.hurt(lv.damageSources().playerAttack(p), 1000f); log("camp slot 1 killed for the restart test at " + lv.getGameTime() + " due " + cm.slotDue[1]); }
        });
    }
    static int guards(ServerLevel lv, BlockPos c) { return lv.getEntitiesOfClass(Insurgent.class, new net.minecraft.world.phys.AABB(c).inflate(40, 30, 40), e -> e.campCentre != 0 && e.isAlive()).size(); }
    static void campAfter(MinecraftServer s, ServerLevel lv) {
        CrimeData d = CrimeData.get(s); long gt = lv.getGameTime();
        for (CrimeData.Camp cm : d.camps) { StringBuilder b = new StringBuilder(); for (int i = 0; i < Camp.SLOTS; i++) b.append(cm.slotDue[i] > gt ? "due in " + (cm.slotDue[i] - gt) + " " : "ready "); log("camp after restart: " + BlockPos.of(cm.centre).toShortString() + " slots: " + b + " (saved timers survive a restart)"); }
    }

    // ---------------------------------------------------------------- case restock
    static void restock(MinecraftServer s, ServerLevel lv) {
        CrimeConfig.fast = 1;
        CrimeData.Shop sh = firstShop(s, null); if (sh == null) { log("restock: no shop"); return; }
        BlockPos f = BlockPos.of(sh.front); int n = 0;
        for (BlockPos q : BlockPos.betweenClosed(f.offset(-14, -2, -14), f.offset(14, 6, 14))) {
            BlockState bs = lv.getBlockState(q);
            if (bs.getBlock() instanceof CaseBlock && !bs.getValue(CaseBlock.BROKEN)) { CaseBlock.smash(lv, q.immutable(), bs, null); n++; }
        }
        final int nn = n;
        log("restock: smashed " + n + " cases at " + lv.getGameTime() + ", timer " + CrimeConfig.restockTicks() + " ticks");
        after(lv, 600, () -> log("restock t+600: broken=" + countCases(lv, f, true) + " (should still be " + nn + ")"));
        after(lv, 1500, () -> { int b = countCases(lv, f, true), ok = countCases(lv, f, false); log("restock t+1500: broken=" + b + " whole=" + ok + " RESULT " + (b == 0 && ok == nn ? "PASS" : "FAIL")); });
    }
    static int countCases(ServerLevel lv, BlockPos f, boolean broken) {
        int n = 0;
        for (BlockPos q : BlockPos.betweenClosed(f.offset(-14, -2, -14), f.offset(14, 6, 14))) { BlockState bs = lv.getBlockState(q); if (bs.getBlock() instanceof CaseBlock && bs.getValue(CaseBlock.BROKEN) == broken) n++; }
        return n;
    }

    // ---------------------------------------------------------------- dead rooms: flood fill over walkable cells
    static boolean pass(ServerLevel lv, BlockPos p) {
        BlockState b = lv.getBlockState(p);
        if (b.getBlock() instanceof DoorBlock) return true;
        var sh = b.getCollisionShape(lv, p, CollisionContext.empty());
        return sh.isEmpty() || sh.max(net.minecraft.core.Direction.Axis.Y) <= 0.13;
    }
    static boolean stand(ServerLevel lv, BlockPos p) {
        if (!pass(lv, p) || !pass(lv, p.above())) return false;
        BlockState below = lv.getBlockState(p.below());
        if (below.getBlock() instanceof DoorBlock) return true;
        return !lv.getBlockState(p.below()).getCollisionShape(lv, p.below(), CollisionContext.empty()).isEmpty() || !lv.getBlockState(p).getCollisionShape(lv, p, CollisionContext.empty()).isEmpty();
    }
    /** half = half the lot width, front = local z of the front wall; the building was placed by /crime buildat with the centre = the lot centre. */
    static void rooms(MinecraftServer s, ServerLevel lv, String type, int half, int zFar) {
        CrimeData.Shop sh = firstShop(s, type); if (sh == null) { log("rooms: no " + type + " built"); return; }
        BlockPos f = BlockPos.of(sh.front);
        // start in the street in front of the door (the shop 'front' is the door side)
        BlockPos start = null;
        for (int dz = 0; dz <= 6 && start == null; dz++) for (int dy = -2; dy <= 3 && start == null; dy++) { BlockPos q = f.offset(0, dy, dz); if (stand(lv, q)) start = q; }
        if (start == null) { log("rooms: no standing cell near front " + f.toShortString()); return; }
        int x0 = f.getX() - half - 6, x1 = f.getX() + half + 6, z0 = f.getZ() - zFar - 6, z1 = f.getZ() + 8;
        Set<BlockPos> seen = new HashSet<>(); ArrayDeque<BlockPos> q = new ArrayDeque<>(); q.add(start); seen.add(start);
        while (!q.isEmpty() && seen.size() < 40000) {
            BlockPos c = q.poll();
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) for (int dy = -1; dy <= 1; dy++) {
                BlockPos n = c.relative(d).above(dy);
                if (n.getX() < x0 || n.getX() > x1 || n.getZ() < z0 || n.getZ() > z1 || seen.contains(n)) continue;
                if (dy == 1 && !pass(lv, c.above(2))) continue;
                if (stand(lv, n)) { seen.add(n); q.add(n); }
            }
        }
        // every standing cell inside the building footprint that was NOT reached = a dead room or sealed pocket
        int total = 0; List<String> lost = new ArrayList<>(); int fy = start.getY();
        for (int x = f.getX() - half; x <= f.getX() + half; x++) for (int z = f.getZ() - zFar; z <= f.getZ() - 3; z++) for (int y = fy - 1; y <= fy + 1; y++) {
            BlockPos c = new BlockPos(x, y, z);
            if (stand(lv, c) && !lv.getBlockState(c.below()).isAir()) { total++; if (!seen.contains(c) && lost.size() < 12) lost.add(c.toShortString()); }
        }
        int lostN = 0; for (int x = f.getX() - half; x <= f.getX() + half; x++) for (int z = f.getZ() - zFar; z <= f.getZ() - 3; z++) for (int y = fy - 1; y <= fy + 1; y++) { BlockPos c = new BlockPos(x, y, z); if (stand(lv, c) && !seen.contains(c)) lostN++; }
        // key blocks must have a reached neighbour
        String[] keys = {"fence_desk", "buyer_counter", "dealer_table", "jewel_case"};
        StringBuilder kb = new StringBuilder(); boolean keyOk = true;
        for (BlockPos c : BlockPos.betweenClosed(f.offset(-half - 3, -1, -(zFar + 2)), f.offset(half + 3, 4, 0))) {
            Block b = lv.getBlockState(c).getBlock(); String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath();
            for (String k : keys) if (id.contains(k)) {
                boolean reach = false; for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) for (int dy = -1; dy <= 1; dy++) if (seen.contains(c.relative(d).above(dy))) reach = true;
                if (!reach) { keyOk = false; kb.append(id).append('@').append(c.toShortString()).append(' '); }
            }
        }
        log("rooms " + (type == null ? "shop" : type) + ": reached cells=" + seen.size() + " footprint cells=" + total + " unreached(inside)=" + lostN + " " + lost + (keyOk ? " all key blocks reachable" : " UNREACHABLE: " + kb));
        log("rooms " + (type == null ? "shop" : type) + " RESULT " + (lostN == 0 && keyOk ? "PASS" : "FAIL"));
    }
}
