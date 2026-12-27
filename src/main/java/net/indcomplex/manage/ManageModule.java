/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.manage;

import net.indcomplex.core.Checks;
import net.indcomplex.hq.my.Line;
import net.indcomplex.hq.my.Lines;
import net.indcomplex.hq.my.Roster;
import net.indcomplex.hq.my.StaffRole;
import net.indcomplex.manage.line.CargoLine;
import net.indcomplex.manage.line.OfficeLine;
import net.indcomplex.manage.line.OrderLine;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ManageModule {
    private ManageModule() {}
    private static final int ROUND = 200;
    /** The people you see. A picture only: never saved, made again beside the boss's workplace, so nothing is lost with them. */
    private static final Map<Integer, net.indcomplex.world.IndustrialNpc> SHOWN = new HashMap<>();

    public static void init() {
        Roster.api = new Crew();
        Lines.register(new OfficeLine());
        Lines.register(new net.indcomplex.manage.line.HowLine());
        Lines.register(new net.indcomplex.manage.line.CompanyLine());
        Lines.register(new OrderLine("shop", "Workshop orders", false));
        Lines.register(new OrderLine("pharma", "Medicine orders", true));
        Lines.register(new CargoLine());
        Lines.register(new net.indcomplex.haul.HaulStaff());
        Lines.register(new net.indcomplex.arms.ArmsStaff());
        Lines.register(new net.indcomplex.shipyard.DockStaff());
        Lines.register(new net.indcomplex.mining.MineStaff());
        Lines.register(new net.indcomplex.datacenter.DcStaff());
        Lines.register(new net.indcomplex.manage.line.PowerLine());
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> { SHOWN.clear(); AwayChunks.clear(); });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> AwayChunks.tick(e.getServer()));
        Away.init();
        Checks.add("offline", AwayCheck::run);
        RobotsAnyCheck.init();
        Checks.add("manage", ManageCheck::run);
        net.indcomplex.managerbuy.Supplies.init();
        Checks.add("manage_staff", r -> {
            MinecraftServer s = r.server;
            ManageData d = ManageData.get(s);
            String who = "p:00000000-0000-0000-0000-00000000035b";
            ManageData.Account a = d.of(who);
            a.limit = 100;
            r.check("manage_staff: the limit stops a buy", !Roster.api.spend(s, who, 101, "check"));
            Crew.credit(s, who, 1000, "check");
            r.check("manage_staff: a buy inside the limit is paid", Roster.api.spend(s, who, 60, "check") && Crew.balance(s, who) == 940);
            r.check("manage_staff: the limit counts the day", !Roster.api.spend(s, who, 60, "check"));
            ManageData.Hire h = new ManageData.Hire();
            h.id = d.nextId++; h.role = StaffRole.DRIVER.name(); h.name = "Check";
            a.staff.add(h);
            Crew.wages(s, who);
            r.check("manage_staff: a day's wage is taken once", Crew.balance(s, who) == 940 - StaffRole.DRIVER.wage);
            Crew.wages(s, who);
            r.check("manage_staff: not twice", Crew.balance(s, who) == 940 - StaffRole.DRIVER.wage);
            ManageData back = ManageData.load(d.save(new net.minecraft.nbt.CompoundTag(), s.registryAccess()), s.registryAccess());
            r.check("manage_staff: staff and limit survive a restart", back.peek(who).staff.size() == 1 && back.peek(who).limit == 100);
            net.indcomplex.economy.EconData.get(s).bal.remove(Crew.person(who));
            d.accounts.remove(who);
            d.setDirty();
            r.done();
        });
    }

    private static void tick(MinecraftServer s) {
        int t = s.getTickCount();
        if (t % 10 != 7 || !Crew.on()) return;
        ManageData d = ManageData.get(s);
        for (String account : new ArrayList<>(d.accounts.keySet()))
            if (Math.floorMod(account.hashCode() + t / 10, ROUND / 10) == 0) step(s, account);
    }

    /** One account's round. While neither the owner nor a partner is online only a hired manager keeps it going (Away). */
    static void step(MinecraftServer s, String account) {
        ManageData d = ManageData.get(s);
        ManageData.Account a = d.peek(account);
        if (a.staff.isEmpty() && a.runs.isEmpty()) return;
        if (closed(s, d, account)) return;
        ServerPlayer boss = Roster.api.boss(s, account);
        if (boss == null) { away(s, account, d.of(account)); return; }
        a.waiting = false;
        try {
            Away.back(s, account, a);
            Away.settle(s, account, a);
            Crew.wages(s, account);
            show(s, account, a, boss);
            crate(s, account, d);
            List<Line> lines = Lines.all();
            for (Line l : lines) if (l instanceof StaffLine x) x.timers(boss, account, ROUND);
            // Start pending contracts and staff work BEFORE Supplies.round so newly created orders get supplies on the very same tick
            if (a.auto) net.indcomplex.chain.ChainNet.autoStartPending(boss, account);
            if (a.auto) for (Line l : lines) if (l instanceof StaffLine x && x.work(boss, account)) break;
            if (a.auto) net.indcomplex.managerbuy.Supplies.round(boss, account);
        } catch (Exception e) { net.indcomplex.IndComplex.LOG.warn("manage: round failed for {}", account, e); }
    }

    /** A round without an owner: nothing without a manager; with one, the shifts of its away speed at the normal pace. */
    static void away(MinecraftServer s, String account, ManageData.Account a) {
        try {
            if (!Away.book(s, account, a, ROUND) || !Away.shift(s, account)) return;
            UUID who = Away.owner(s, account);
            if (who == null) return;
            ServerPlayer stand = Away.standIn(s, who);
            ManageData d = ManageData.get(s);
            Long crate = d.crates.get(account);
            if (crate != null) stand.setPos(Vec3.atCenterOf(BlockPos.of(crate)));
            Away.acting = true;
            List<Line> lines = Lines.all();
            Away.quietly(s, account, () -> {
                for (Line l : lines) if (l instanceof StaffLine x && x.away()) x.timers(stand, account, ROUND);
                if (a.auto) net.indcomplex.chain.ChainNet.autoStartPending(stand, account);
                if (a.auto) net.indcomplex.chain.ChainRun.tickAway(s, stand, account);
                if (a.auto) for (Line l : lines) if (l instanceof StaffLine x && x.away() && x.work(stand, account)) break;
                if (a.auto) net.indcomplex.managerbuy.Supplies.round(stand, account);
            });
        } catch (Exception e) { net.indcomplex.IndComplex.LOG.warn("manage: away round failed for {}", account, e); }
        finally { Away.acting = false; }
    }

    private static void crate(MinecraftServer s, String account, ManageData d) {
        UUID who = Away.owner(s, account);
        if (who == null) return;
        var orders = net.indcomplex.orders.OrderManager.get(s);
        BlockPos at = orders.crateOf(who);
        if (at == null) at = orders.settings(who).crate;
        if (at != null && !Long.valueOf(at.asLong()).equals(d.crates.get(account))) { d.crates.put(account, at.asLong()); d.setDirty(); }
    }

    /** A company that is gone: its staff go, and a haul deposit still out goes back to who was running it. */
    private static boolean closed(MinecraftServer s, ManageData d, String account) {
        String biz = Crew.bizId(account);
        if (biz.isEmpty()) return false;
        var company = net.indcomplex.business.BizData.get(s).biz.get(biz);
        if (company != null) {   // remember whose it is, for the day it closes
            for (var m : company.members.entrySet())
                if (m.getValue() == net.indcomplex.business.BizData.OWNER && !m.getKey().toString().equals(d.peek(account).owner)) {
                    d.of(account).owner = m.getKey().toString();
                    d.setDirty();
                }
            return false;
        }
        ManageData.Account a = d.accounts.remove(account);
        if (a != null) for (ManageData.Run r : a.runs)
            if (r.kind.equals("haul") && !r.key.isEmpty()) Crew.credit(s, "p:" + (a.owner.isEmpty() ? r.key : a.owner), r.deposit, "Haul deposit back");
        d.setDirty();
        return true;
    }

    private static void show(MinecraftServer s, String account, ManageData.Account a, ServerPlayer boss) {
        SHOWN.entrySet().removeIf(e -> {
            if (e.getValue().isRemoved()) return true;
            if (e.getValue().getTags().contains(account) && a.staff.stream().noneMatch(h -> h.id == e.getKey())) { e.getValue().discard(); return true; }
            return false;
        });
        BlockPos at = boss.getRespawnPosition();
        ServerLevel lv = s.overworld();
        if (at == null || boss.getRespawnDimension() != lv.dimension() || !lv.isPositionEntityTicking(at)) return;
        for (ManageData.Hire h : a.staff) {
            if (SHOWN.containsKey(h.id)) continue;
            StaffRole role;
            try { role = StaffRole.valueOf(h.role); } catch (IllegalArgumentException e) { continue; }
            // the launch crew is shown at its pad (space.staff.CrewShow), not here as well
            if (role == StaffRole.LAUNCH_DIRECTOR || role == StaffRole.PAD_CREW || role == StaffRole.FLIGHT_CONTROLLER) continue;
            var npc = net.indcomplex.world.World.NPC.get().create(lv);
            if (npc == null) return;
            int x = at.getX() + 2 + h.id % 3, z = at.getZ() + 2 + h.id / 3 % 3;
            BlockPos spot = new BlockPos(x, lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (Math.abs(spot.getY() - at.getY()) > 4) spot = at.above();
            npc.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0, 0);
            // "mine_show": the existing kind of worker that is never saved, hurt or clicked
            npc.setup("", "mine_show_staff", role.skin, h.name + ", " + role.title, spot);
            npc.addTag(account);
            lv.addFreshEntity(npc);
            SHOWN.put(h.id, npc);
        }
    }
}
