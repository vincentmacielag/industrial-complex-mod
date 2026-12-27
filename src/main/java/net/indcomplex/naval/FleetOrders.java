/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.indcomplex.business.Business;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public final class FleetOrders {
    public static final int HOLD = 0, FOLLOW = 1, MOVE = 2, PATROL = 3, GUARD = 4, PORT_REPAIR = 5;
    public static final String[] ORDER_NAME = {"Hold", "Follow formation", "Move", "Patrol area", "Guard", "Return to port"};

    public static final int ROE_HOLD = 0, ROE_DEFEND = 1, ROE_FREE = 2;
    public static final String[] ROE_NAME = {"Hold fire", "Defend only", "Free fire"};

    /** Maximum ships per player (configurable starting cap = 12 per PLAN_FLEET #9). */
    public static final int MAX_SHIPS_PER_PLAYER = 12;
    /** Active fighting ships tick cap per server tick. */
    private static final int MAX_ACTIVE_COMBAT_PER_TICK = 8;
    private static int combatTickCount;
    private static long combatTickAt = -1;

    private final FleetShip s;
    public String group = "Main";
    public int order = HOLD;
    public int roe = ROE_DEFEND;
    public int orderX, orderZ;
    public UUID leaderId;
    public int formSlot = 0; // 0 = port astern, 1 = starboard astern, 2 = port beam, ...
    private int patrolAngle;
    private int combatCd;
    private boolean drove;

    public FleetOrders(FleetShip s) { this.s = s; }

    public void setOrder(int ord, int x, int z, UUID leader, int slot) {
        this.order = Mth.clamp(ord, HOLD, PORT_REPAIR);
        this.orderX = x;
        this.orderZ = z;
        this.leaderId = leader;
        this.formSlot = Math.max(0, slot);
        if (s.level() instanceof ServerLevel lv) FleetData.get(lv.getServer()).seen(s);
    }

    public void setRoe(int r) {
        this.roe = Mth.clamp(r, ROE_HOLD, ROE_FREE);
        if (s.level() instanceof ServerLevel lv) FleetData.get(lv.getServer()).seen(s);
    }

    public void setGroup(String g) {
        if (g == null || g.isBlank()) g = "Main";
        this.group = g.length() > 16 ? g.substring(0, 16) : g;
        if (s.level() instanceof ServerLevel lv) FleetData.get(lv.getServer()).seen(s);
    }

    /** True if the owner or any company member is currently online. Offline ships are safe (PLAN_FLEET #6). */
    public static boolean ownerOnline(ServerLevel lv, FleetShip ship) {
        UUID o = ship.owner();
        if (o == null) return true;
        MinecraftServer srv = lv.getServer();
        if (srv.getPlayerList().getPlayer(o) != null) return true;
        String co = ship.company();
        if (!co.isEmpty()) {
            for (ServerPlayer p : srv.getPlayerList().getPlayers()) if (Business.isMember(co, p.getUUID())) return true;
        }
        return false;
    }

    /** Called every tick from ShipOps when ship is alive and owned. */
    public void tick() {
        if (!(s.level() instanceof ServerLevel lv)) return;
        // Never fight the human helmsman or manual waypoint course
        boolean playerAtHelm = s.ops.holder(ShipOps.HELM) != null || s.ops.course;
        if (!playerAtHelm && order != HOLD) {
            drove = true;
            driveOrder(lv);
        } else if (drove && !playerAtHelm && order == HOLD && s.ops.order == 0) {
            drove = false;
            s.aiFwd = 0; s.aiSteer = 0;
        } else if (playerAtHelm) {
            drove = false;
        }

        // Autonomous self-defense / engagement per ROE when not controlled directly
        if (roe != ROE_HOLD && ShipOps.on() && s.tickCount % 15 == 0) {
            long gt = lv.getGameTime();
            if (gt != combatTickAt) { combatTickAt = gt; combatTickCount = 0; }
            if (combatTickCount < MAX_ACTIVE_COMBAT_PER_TICK) {
                combatTickCount++;
                combatTick(lv);
            }
        }
    }

    private void driveOrder(ServerLevel lv) {
        double tx = orderX, tz = orderZ;
        double arriveDist = 28.0;
        float matchYaw = Float.NaN;

        switch (order) {
            case FOLLOW -> {
                FleetShip lead = leaderId != null && lv.getEntity(leaderId) instanceof FleetShip f && !f.sinking() ? f : null;
                if (lead == null || lead == s) { s.aiFwd = 0; s.aiSteer = 0; return; }
                // Clean naval echelon / quarter formation offset behind leader
                int rank = formSlot / 2 + 1;
                double side = (formSlot % 2 == 0 ? 1.0 : -1.0);
                double lx = side * (32.0 + rank * 16.0);
                double lz = -(36.0 + rank * 26.0);
                Vec3 goal = DeckPhysics.world(lead, lx, 0, lz);
                tx = goal.x; tz = goal.z;
                matchYaw = lead.getYRot();
                arriveDist = 14.0;
            }
            case PATROL -> {
                if (s.tickCount % 60 == 0) patrolAngle = (patrolAngle + 25) % 360;
                double a = patrolAngle * Mth.DEG_TO_RAD;
                tx = orderX + Math.cos(a) * 85.0;
                tz = orderZ + Math.sin(a) * 85.0;
                arriveDist = 24.0;
            }
            case GUARD -> {
                // Stay within ~45 blocks of guard point, slowly circling
                double a = ((s.tickCount / 4) % 360) * Mth.DEG_TO_RAD;
                tx = orderX + Math.cos(a) * 42.0;
                tz = orderZ + Math.sin(a) * 42.0;
                arriveDist = 20.0;
            }
            case PORT_REPAIR -> {
                NavalData.Port port = NavalData.get(lv).nearest(s.blockPosition(), 4000);
                if (port == null || port.pos == null) { order = HOLD; s.aiFwd = 0; s.aiSteer = 0; return; }
                tx = port.pos.getX(); tz = port.pos.getZ();
                arriveDist = ShipOps.DOCK - 20;
                if (Math.hypot(tx - s.getX(), tz - s.getZ()) <= ShipOps.DOCK) {
                    // Arrived at friendly port: extinguish fires, repair hull & compartments, refill DC & hangar!
                    s.setHealth(s.maxHealth());
                    s.ops.dc.dockRestore();
                    s.ops.hangar.dockRestore();
                    s.ops.fire = 0;
                    s.fires(0);
                    order = HOLD;
                    s.aiFwd = 0; s.aiSteer = 0;
                    FleetData.get(lv.getServer()).seen(s);
                    return;
                }
            }
            default -> { /* MOVE */ }
        }

        double dx = tx - s.getX(), dz = tz - s.getZ(), dist = Math.hypot(dx, dz);
        if (dist < arriveDist) {
            if (order == MOVE) {
                order = HOLD;
                s.aiFwd = 0; s.aiSteer = 0;
                FleetData.get(lv.getServer()).seen(s);
                return;
            }
            if (!Float.isNaN(matchYaw)) {
                float diff = Mth.wrapDegrees(matchYaw - s.getYRot());
                s.aiSteer = -Mth.clamp(diff / 15f, -1f, 1f);
                s.aiFwd = 0f;
            } else {
                s.aiFwd = 0f; s.aiSteer = 0f;
            }
            return;
        }

        float wantYaw = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
        float diff = Mth.wrapDegrees(wantYaw - s.getYRot());
        s.aiSteer = -Mth.clamp(diff / 14f, -1f, 1f);
        double frac = dist < 50 ? 0.35 : dist < 110 ? 0.7 : 1.0;
        if (Math.abs(diff) > 95 && dist < 80) frac = -0.25;
        else if (Math.abs(diff) > 60) frac = Math.min(frac, 0.25);
        double wantSpd = frac * s.maxSpeed();
        double cur = s.way();
        s.aiFwd = cur < wantSpd ? 1f : cur > wantSpd + 0.05 ? -1f : 0f;
    }

    private void combatTick(ServerLevel lv) {
        if (combatCd > 0) { combatCd--; return; }
        // Make sure radar runs even if unmanned while on active fleet duty
        if (s.ops.seen.isEmpty()) s.ops.scan();
        ShipOps.Contact best = null;
        double bestDist = 1e9;
        for (ShipOps.Contact c : s.ops.seen.values()) {
            if (c.side != ShipOps.HOSTILE || c.e.isRemoved()) continue;
            if (c.kind != ShipOps.SEA && c.kind != ShipOps.GROUND) continue;
            // Never shoot friends, neutrals, merchant ships, or player ships automatically
            if (c.e instanceof NpcShip) continue;
            if (c.e instanceof ShipBase && !(c.e instanceof WarShip w && !w.playerShip())) continue;
            if (roe == ROE_DEFEND) {
                // Defend only: shoot raiders hunting our fleet, recent attackers, or hostiles within defend range
                double defRange = Math.max(320, s.cls().gunRange() + 120);
                boolean threat = (c.e instanceof WarShip w && w.hunts != null) || c.dist < defRange;
                if (!threat) continue;
            }
            if (c.dist < bestDist) { bestDist = c.dist; best = c; }
        }
        if (best == null) return;
        s.ops.target = best.id;
        boolean hasCrew = s.ops.has(ShipOps.GUNNERS) || s.ops.has(ShipOps.OPERATOR) || s.ops.has(ShipOps.CAPTAIN);
        if (!hasCrew) return;
        // Fire bow gun if gunners aboard & in range, close-in deck guns if close, or ASM/cruise missile if loaded
        if (s.ops.has(ShipOps.GUNNERS) && s.ops.why(ShipOps.BOW, best).isEmpty()) {
            s.ops.salvo = 3;
            s.ops.salvoBy = s.owner();
            combatCd = 6;
        } else if (best.dist >= ShipMissiles.MIN && best.dist <= s.cls().asmRange() && s.ops.rounds(ShipOps.ASM) > 0 && s.missileCd <= 0 && s.ops.why(ShipOps.ASM, best).isEmpty()) {
            ShipMissileEntity fired = best.e instanceof ShipBase sb
                    ? ShipMissiles.fire(s, sb, s.owner())
                    : ShipMissiles.fireAtEntity(s, best.e, s.owner());
            if (fired != null) {
                s.missileCd = 80;
                combatCd = 8;
            }
        } else if (best.dist <= s.cls().closeRange() && s.ops.why(ShipOps.CLOSE, best).isEmpty()) {
            s.ops.fireCloseAuto(best.id);
            combatCd = 4;
        }
    }

    // ---------------------------------------------------------------- static fleet commands (all owned ships)
    public static List<FleetData.Row> myShips(MinecraftServer srv, UUID player, String company) {
        List<FleetData.Row> list = new ArrayList<>();
        for (FleetData.Row r : FleetData.get(srv).ships.values()) {
            if (r.owner().equals(player) || (!r.company().isEmpty() && Business.isMember(r.company(), player))
                    || NavyRules.friend(srv, r.owner(), player)) {
                list.add(r);
            }
        }
        list.sort(Comparator.comparing(FleetData.Row::group).thenComparing(FleetData.Row::cls));
        return list;
    }

    public static int ownedCount(MinecraftServer srv, UUID owner) {
        int n = 0;
        for (FleetData.Row r : FleetData.get(srv).ships.values()) if (owner.equals(r.owner())) n++;
        return n;
    }

    /** Issue a fleet order to one ship (by UUID) or all ships in a group (when targetId == null). */
    public static String issue(ServerLevel lv, FleetShip flagship, ServerPlayer by, UUID targetId, String groupFilter, int ord, int x, int z) {
        MinecraftServer srv = lv.getServer();
        FleetData fd = FleetData.get(srv);
        ord = Mth.clamp(ord, HOLD, PORT_REPAIR);
        int count = 0;
        int slot = 0;
        for (var entry : new ArrayList<>(fd.ships.entrySet())) {
            UUID id = entry.getKey();
            FleetData.Row row = entry.getValue();
            if (id.equals(flagship.getUUID())) continue;
            if (!row.owner().equals(by.getUUID()) && !Business.isMember(row.company(), by.getUUID()) && !NavyRules.friend(srv, row.owner(), by.getUUID())) continue;
            if (targetId != null && !id.equals(targetId)) continue;
            if (targetId == null && groupFilter != null && !groupFilter.isEmpty() && !groupFilter.equalsIgnoreCase("ALL") && !groupFilter.equalsIgnoreCase(row.group())) continue;

            Entity e = lv.getEntity(id);
            if (e instanceof FleetShip fs && !fs.sinking()) {
                fs.ops.fleet.setOrder(ord, x, z, ord == FOLLOW ? flagship.getUUID() : null, slot++);
            } else {
                // Unloaded ship: persist order in FleetData for arithmetic travel!
                fd.updateOrder(id, ord, x, z, ord == FOLLOW ? flagship.getUUID() : null, slot++);
            }
            count++;
        }
        if (count == 0) return "No other friendly ships matched that order.";
        return "Ordered " + count + (count == 1 ? " ship: " : " ships: ") + ORDER_NAME[ord] + ".";
    }

    public static String setFleetRoe(ServerLevel lv, ServerPlayer by, UUID targetId, int roe) {
        MinecraftServer srv = lv.getServer();
        FleetData fd = FleetData.get(srv);
        roe = Mth.clamp(roe, ROE_HOLD, ROE_FREE);
        FleetData.Row row = fd.ships.get(targetId);
        if (row == null) return "Ship not found.";
        if (!row.owner().equals(by.getUUID()) && !Business.isMember(row.company(), by.getUUID()) && !NavyRules.friend(srv, row.owner(), by.getUUID()))
            return "You do not have command over that ship.";
        Entity e = lv.getEntity(targetId);
        if (e instanceof FleetShip fs) fs.ops.fleet.setRoe(roe);
        else fd.updateRoe(targetId, roe);
        return "Rules of engagement set to " + ROE_NAME[roe] + ".";
    }

    public static String setFleetGroup(ServerLevel lv, ServerPlayer by, UUID targetId, String group) {
        MinecraftServer srv = lv.getServer();
        FleetData fd = FleetData.get(srv);
        FleetData.Row row = fd.ships.get(targetId);
        if (row == null) return "Ship not found.";
        if (!row.owner().equals(by.getUUID()) && !Business.isMember(row.company(), by.getUUID()) && !NavyRules.friend(srv, row.owner(), by.getUUID()))
            return "You do not have command over that ship.";
        Entity e = lv.getEntity(targetId);
        if (e instanceof FleetShip fs) fs.ops.fleet.setGroup(group);
        else fd.updateGroup(targetId, group);
        return "Assigned ship to group " + group + ".";
    }

    /** Unloaded-sea arithmetic simulation (PLAN_FLEET #6): advances unloaded ships on MOVE/PORT_REPAIR without loading any chunks. */
    public static void serverTick(ServerTickEvent.Post e) {
        MinecraftServer srv = e.getServer();
        if (srv.getTickCount() % 40 != 0) return;
        ServerLevel ow = srv.overworld();
        FleetData fd = FleetData.get(srv);
        for (var entry : new ArrayList<>(fd.ships.entrySet())) {
            UUID id = entry.getKey();
            FleetData.Row r = entry.getValue();
            if (r.order() != MOVE && r.order() != PORT_REPAIR) continue;
            if (!r.dim().equals(ow.dimension().location().toString())) continue;
            // Only simulate unloaded ships (loaded ones steer themselves via FleetShip.tick)
            if (ow.getEntity(id) != null) continue;
            int tx = r.orderX(), tz = r.orderZ();
            if (r.order() == PORT_REPAIR) {
                NavalData.Port port = NavalData.get(ow).nearest(new BlockPos(r.x(), 64, r.z()), 4000);
                if (port == null || port.pos == null) continue;
                tx = port.pos.getX(); tz = port.pos.getZ();
            }
            double dx = tx - r.x(), dz = tz - r.z(), d = Math.hypot(dx, dz);
            double step = 12.0; // ~6 blocks/sec over 2 seconds
            if (d <= step + 20) {
                int hull = r.order() == PORT_REPAIR ? 100 : r.hull();
                fd.updateSimPos(id, tx, tz, hull, HOLD);
            } else {
                int nx = r.x() + (int) Math.round(dx / d * step);
                int nz = r.z() + (int) Math.round(dz / d * step);
                fd.updateSimPos(id, nx, nz, r.hull(), r.order());
            }
        }
    }

    // ---------------------------------------------------------------- save / load / UI state
    public void save(CompoundTag parent) {
        CompoundTag t = new CompoundTag();
        t.putString("grp", group);
        t.putByte("ord", (byte) order);
        t.putByte("roe", (byte) roe);
        t.putInt("ox", orderX);
        t.putInt("oz", orderZ);
        if (leaderId != null) t.putUUID("lead", leaderId);
        t.putInt("slot", formSlot);
        parent.put("Fleet", t);
    }

    public void load(CompoundTag parent) {
        if (!parent.contains("Fleet")) return;
        CompoundTag t = parent.getCompound("Fleet");
        if (t.contains("grp")) group = t.getString("grp");
        order = Mth.clamp(t.getByte("ord"), HOLD, PORT_REPAIR);
        roe = Mth.clamp(t.getByte("roe"), ROE_HOLD, ROE_FREE);
        orderX = t.getInt("ox");
        orderZ = t.getInt("oz");
        leaderId = t.hasUUID("lead") ? t.getUUID("lead") : null;
        formSlot = Math.max(0, t.getInt("slot"));
    }

    public void writeState(ServerPlayer p, CompoundTag out) {
        if (!(s.level() instanceof ServerLevel lv)) return;
        CompoundTag t = new CompoundTag();
        t.putString("grp", group);
        t.putByte("ord", (byte) order);
        t.putByte("roe", (byte) roe);
        t.putInt("cap", MAX_SHIPS_PER_PLAYER);
        ListTag list = new ListTag();
        for (FleetData.Row r : myShips(lv.getServer(), p.getUUID(), s.company())) {
            CompoundTag c = new CompoundTag();
            c.putUUID("id", r.id());
            FleetSale.Offer of = FleetSale.offer(r.cls());
            c.putString("n", of == null ? r.cls() : of.name());
            c.putString("g", r.group());
            c.putInt("x", r.x());
            c.putInt("z", r.z());
            c.putInt("h", r.hull());
            c.putByte("o", (byte) r.order());
            c.putByte("r", (byte) r.roe());
            c.putInt("cr", r.crewCount());
            c.putInt("am", r.ammoPct());
            c.putBoolean("me", r.id().equals(s.getUUID()));
            c.putInt("d", (int) Math.hypot(r.x() - s.getX(), r.z() - s.getZ()));
            list.add(c);
        }
        t.put("ships", list);
        out.put("fleet", t);
    }
}
