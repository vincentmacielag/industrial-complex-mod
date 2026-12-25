/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.freight;

import net.indcomplex.traffic.Kinds;
import net.indcomplex.traffic.Traffic;
import net.indcomplex.traffic.TrafficPart;
import net.indcomplex.traffic.TrafficVehicle;
import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * One visit of the show truck: find a way, drive in, the driver carries boxes, drive out. A picture only: it holds no items, reads
 * no shipment and nothing waits for it. Run from the server tick with a deadline, never from the truck's own tick.
 */
final class Show {
    static final int FIND = 0, IN = 1, UNLOAD = 2, OUT = 3, DONE = 4;
    static final int DEADLINE = 20 * 100, START_DELAY = 100, MIN_STOP = 320;
    private static final double TOP_SPEED = 0.42, WALK = 0.18;

    final ServerLevel lv;
    final UUID owner;
    final BlockPos at;              // the crate, or where the goods stood
    final boolean delivery, test;   // delivery = the driver brings boxes; test = the self-check, no player needed
    int boxes;
    int phase = FIND;
    String why = "";                // why it ended early
    private final long born;

    // finding the way
    private final Path path;
    private int findStep;
    private List<int[]> offsets;
    private int offset;
    private Path.Flood flood;
    private List<Vec3> in, out, walk;
    private List<Path.Node> tries;
    private int tried, fitted, parkings;
    private Path.Node unseenStart, seenStart;
    private final List<int[]> failed = new ArrayList<>();
    private boolean reverseOut;
    private Vec3 spot;

    TrafficVehicle truck;
    IndustrialNpc driver;
    Entity box;
    private double[] len;
    private List<Vec3> line;
    private double s, speed;
    private int waited, age;
    private boolean honked;
    // unloading
    private int stopTicks, trip, trips, step, pause;
    private double walked;

    Show(ServerLevel lv, UUID owner, BlockPos at, int boxes, boolean delivery, boolean test) {
        this.lv = lv; this.owner = owner; this.at = at.immutable(); this.boxes = boxes; this.delivery = delivery; this.test = test;
        this.born = lv.getGameTime();
        this.path = new Path(lv, (x, z) -> Freight.foreign(lv, owner, x, z));
    }

    Vec3 spot() { return spot; }
    boolean reversing() { return reverseOut; }

    // ------------------------------------------------------------------ tick
    void tick(long deadline) {
        if (phase == DONE) return;
        age++;
        if (lv.getGameTime() - born > DEADLINE) { end("took too long"); return; }
        if (phase == FIND) { find(deadline); return; }
        if (truck == null || truck.isRemoved() || !lv.isPositionEntityTicking(truck.blockPosition())) { end("the truck was removed or left the loaded area"); return; }
        if (driver != null && (driver.isRemoved() || !lv.isPositionEntityTicking(driver.blockPosition()))) { end("the driver was removed"); return; }
        if (!test && age % 40 == 0 && lv.getNearestPlayer(truck.getX(), truck.getY(), truck.getZ(), 128, false) == null) { end("nobody near"); return; }
        if (phase == IN || phase == OUT) drive();
        else unload();
    }

    // ------------------------------------------------------------------ finding the way, spread over ticks
    private void find(long deadline) {
        if (findStep == 0) {
            for (Entity e : lv.getEntities((Entity) null, new AABB(at).inflate(Path.RANGE, 8, Path.RANGE), e -> e instanceof VehicleBase || e instanceof TrafficVehicle)) {
                AABB b = e.getBoundingBox();
                if (e instanceof TrafficVehicle) b = b.inflate(1.5, 0, 1.5);
                for (int x = Mth.floor(b.minX) - 1; x <= Mth.floor(b.maxX) + 1; x++)
                    for (int z = Mth.floor(b.minZ) - 1; z <= Mth.floor(b.maxZ) + 1; z++) path.parked.add(Path.column(x, z));
            }
            offsets = new ArrayList<>();
            for (int dx = -20; dx <= 20; dx++) for (int dz = -20; dz <= 20; dz++) if (dx * dx + dz * dz >= 16 && dx * dx + dz * dz <= 400) offsets.add(new int[]{dx, dz});
            offsets.sort(java.util.Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
            findStep = 1;
            return;
        }
        if (findStep == 1) {
            while (offset < offsets.size()) {
                if (System.nanoTime() > deadline) return;
                int[] o = offsets.get(offset++);
                int x = at.getX() + o[0], z = at.getZ() + o[1];
                if (failed.stream().anyMatch(q -> Math.abs(q[0] - x) < 4 && Math.abs(q[1] - z) < 4)) continue;
                for (int dy : new int[]{0, 1, -1, 2, -2, -3}) {
                    if (!path.parking(x, at.getY() + dy, z)) continue;
                    flood = path.new Flood(x, at.getY() + dy, z);
                    spot = path.floor(x, at.getY() + dy, z);
                    findStep = 2;
                    return;
                }
            }
            noWay("no place to park");
            return;
        }
        if (findStep == 2) {
            if (!flood.step(deadline)) return;
            findStep = 3;
            return;
        }
        if (findStep == 3) {   // where to come from
            tries = new ArrayList<>();
            for (Path.Node n : flood.nodes) if (dist(n) >= 22) tries.add(n);
            tries.sort(java.util.Comparator.comparingDouble((Path.Node n) -> -score(n)));
            tried = 0; fitted = 0; unseenStart = seenStart = null;
            findStep = 4;
            return;
        }
        if (findStep == 4) {
            int here = 0;
            while (tried < tries.size() && tried < 60 && fitted < 12 && unseenStart == null) {
                if (here++ > 0 && System.nanoTime() > deadline) return;
                Path.Node n = tries.get(tried++);
                if (!fits(flood.way(n))) continue;
                fitted++;
                if (seenStart == null) seenStart = n;
                if (unseen(n)) unseenStart = n;
                if (System.nanoTime() > deadline) return;
            }
            Path.Node start = unseenStart != null ? unseenStart : seenStart;
            if (start == null) {   // the truck does not fit this parking place from anywhere: try another one a little further off
                if (++parkings >= 4) { noWay("no way in"); return; }
                failed.add(new int[]{flood.root.x, flood.root.z});
                findStep = 1;
                return;
            }
            in = flood.way(start);
            tries = exits();
            tried = 0;
            findStep = 5;
            return;
        }
        if (findStep == 5) {   // where to drive off to; backing out goes over cells already checked
            while (out == null && tried < tries.size() && tried < 40) {
                List<Vec3> w = flood.way(tries.get(tried++));
                Collections.reverse(w);
                if (fits(w)) out = w;
                if (out == null && System.nanoTime() > deadline) return;
            }
            reverseOut = out == null;
            if (reverseOut) { out = new ArrayList<>(in); Collections.reverse(out); }
            findStep = 6;
            return;
        }
        if (findStep == 6) {
            findWalk(heading(in));
            findStep = 7;
            return;
        }
        if (age >= (test ? 2 : START_DELAY)) pullIn();
    }

    /** the driver's way from beside the truck (tail first, else a side) to the crate */
    private void findWalk(Vec3 h) {
        Path feet = new Path(lv, (x, z) -> Freight.foreign(lv, owner, x, z) || underTruck(x + 0.5, z + 0.5, h));
        Vec3 side = new Vec3(-h.z, 0, h.x), tail = spot.subtract(h.scale(3.4));
        walk = null;
        for (Vec3 v : new Vec3[]{tail, spot.subtract(h.scale(4.4)), spot.add(side.scale(2.4)), spot.subtract(side.scale(2.4))}) {
            BlockPos from = BlockPos.containing(v.x, spot.y + 0.5, v.z);
            for (int dy : new int[]{0, 1, -1}) if (walk == null && feet.walkable(from.getX(), from.getY() + dy, from.getZ())) walk = feet.walk(from.above(dy), at);
            if (walk != null) break;
        }
        if (walk == null) walk = new ArrayList<>(List.of(tail));
        if (walk.size() == 1) walk.add(0, spot.subtract(h.scale(2.8)));   // the crate is right behind the truck
    }

    private boolean underTruck(double x, double z, Vec3 h) {
        double dx = x - spot.x, dz = z - spot.z;
        return Math.abs(dx * h.x + dz * h.z) <= Kinds.LEN[Kinds.PICKUP] / 2 && Math.abs(dx * -h.z + dz * h.x) <= 1.2;
    }

    /** which way the truck points when it arrives */
    private static Vec3 heading(List<Vec3> way) {
        Vec3 a = way.get(Math.max(0, way.size() - 5)), b = way.get(way.size() - 1);
        return new Vec3(b.x - a.x, 0, b.z - a.z).normalize();
    }

    /** nose and tail stay clear over the whole of this way (the flood only looked 1.5 blocks around the middle) */
    private boolean fits(List<Vec3> way) {
        double[] l = lengths(way);
        double total = l[l.length - 1];
        for (double d = 0; ; d += 0.5) {
            if (!fitsAt(path, way, l, Math.min(d, total))) return false;
            if (d >= total) return true;
        }
    }

    private static boolean fitsAt(Path on, List<Vec3> way, double[] l, double d) {
        double total = l[l.length - 1];
        double mid = Mth.clamp(d, Math.min(1.5, total), Math.max(0, total - 1.5));
        Vec3 h = along(way, l, mid + 1.5).subtract(along(way, l, mid - 1.5));
        double n = Math.hypot(h.x, h.z);
        return n < 1e-6 || on.ends(rounded(way, l, d), h.x / n, h.z / n);
    }

    private double dist(Path.Node n) { return Math.hypot(n.x - flood.root.x, n.z - flood.root.z); }
    private double score(Path.Node n) { return (path.road(n.x, n.y, n.z) ? 30 : 0) + Math.min(dist(n), 40); }
    private boolean unseen(Path.Node n) {
        Vec3 p = new Vec3(n.x + 0.5, n.y + 1.2, n.z + 0.5);
        for (ServerPlayer pl : lv.players()) {
            Vec3 eye = pl.getEyePosition(), to = p.subtract(eye);
            if (to.length() >= 50 || pl.getViewVector(1f).dot(to.normalize()) < 0.2) continue;
            if (lv.clip(new ClipContext(eye, p, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, pl)).getType() == HitResult.Type.MISS) return false;
        }
        return true;
    }

    private List<Path.Node> exits() {
        Vec3 h = heading(in);
        List<Path.Node> l = new ArrayList<>();
        for (Path.Node n : flood.nodes) {
            if (dist(n) < 20) continue;
            int deep = 0;
            for (Path.Node q = n; q.from != null; q = q.from) deep++;
            Path.Node early = n;                       // the fourth cell out from the parking place on this branch
            for (int i = deep; i > 4; i--) early = early.from;
            if (new Vec3(early.x - flood.root.x, 0, early.z - flood.root.z).normalize().dot(h) >= 0.7) l.add(n);
        }
        l.sort(java.util.Comparator.comparingDouble((Path.Node n) -> -score(n)));
        return l;
    }

    private void noWay(String reason) {
        ServerPlayer p = Freight.near(lv, owner, at, 96);
        if (p != null && Freight.mayComplain(p)) p.sendSystemMessage(Component.literal("[Shipping] No truck could get to you, so there is no truck to see this time. Your shipment is not affected.").withStyle(ChatFormatting.GRAY));
        end(reason);
    }

    // ------------------------------------------------------------------ driving
    private void pullIn() {
        TrafficVehicle v = new TrafficVehicle(Traffic.TYPES[Kinds.PICKUP].get(), lv, Kinds.PICKUP);
        v.show = true;
        v.addTag(Freight.TAG);
        start(in);
        Vec3 p = point(0);
        v.moveTo(p.x, p.y, p.z, yawAt(0), 0);
        truck = v;
        if (!Freight.add(lv, v)) { end("the truck could not be added"); return; }
        v.setFlag(TrafficVehicle.F_LIGHTS, lv.isNight());
        phase = IN;
        ServerPlayer o = Freight.near(lv, owner, at, 96);
        if (o != null) o.sendSystemMessage(Component.literal("[Shipping] Your truck is pulling in.").withStyle(ChatFormatting.GREEN));
        horn(spot);
    }

    private void horn(Vec3 where) { lv.playSound(null, where.x, where.y + 1, where.z, Traffic.HORN.get(), SoundSource.NEUTRAL, 1.3f, 1f); }

    private void start(List<Vec3> way) {
        line = way;
        len = lengths(way);
        s = 0; speed = 0; waited = 0; wayShut = false;
    }

    private static double[] lengths(List<Vec3> way) {
        double[] l = new double[way.size()];
        for (int i = 1; i < way.size(); i++) l[i] = l[i - 1] + way.get(i).distanceTo(way.get(i - 1));
        return l;
    }

    private double total() { return len[len.length - 1]; }

    private static Vec3 along(List<Vec3> way, double[] l, double d) {
        if (l.length == 1) return way.get(0);
        d = Mth.clamp(d, 0, l[l.length - 1]);
        int i = 1;
        while (i < l.length - 1 && l[i] < d) i++;
        double span = l[i] - l[i - 1];
        return way.get(i - 1).lerp(way.get(i), span < 1e-6 ? 1 : (d - l[i - 1]) / span);
    }

    private Vec3 at(double d) { return along(line, len, d); }

    /** the path with its corners rounded by less than a block */
    private static Vec3 rounded(List<Vec3> way, double[] l, double d) { return along(way, l, d - 0.9).add(along(way, l, d)).add(along(way, l, d + 0.9)).scale(1 / 3.0); }

    private Vec3 point(double d) { return rounded(line, len, d); }

    private float yawAt(double d) {
        double mid = Mth.clamp(d, Math.min(1.5, total()), Math.max(0, total() - 1.5));
        Vec3 a = at(mid - 1.5), b = at(mid + 1.5);
        double sign = phase == OUT && reverseOut ? -1 : 1;
        return (float) (Mth.atan2(-(b.x - a.x) * sign, (b.z - a.z) * sign) * Mth.RAD_TO_DEG);
    }

    private void drive() {
        boolean was = waited > 0;
        if (age % 2 == 0 && blocked()) {
            if (!was && !honked) { honked = true; horn(truck.position()); }
            speed = 0;
        }
        if (speed == 0 && waited > 0 && blockedNow) {
            truck.setFlag(TrafficVehicle.F_BRAKE, true);
            if (++waited > 160) {
                if (phase == IN && truck.position().distanceTo(spot) < 16) arrive();   // unload where it stands
                else end("something stayed in the way");
            }
            return;
        }
        double left = total() - s;
        double top = phase == OUT && reverseOut ? TOP_SPEED * 0.6 : TOP_SPEED;
        double want = Math.min(top, phase == IN ? Math.sqrt(2 * 0.018 * Math.max(0, left)) + 0.03 : top);
        speed = Math.min(want, speed + 0.02);
        s += speed;
        truck.setFlag(TrafficVehicle.F_BRAKE, phase == IN && left < 6);
        Vec3 p = point(s);
        float cur = truck.getYRot(), next = cur + Mth.clamp(Mth.wrapDegrees(yawAt(s) - cur), -9f, 9f);
        truck.setPos(p.x, p.y, p.z);
        truck.setYRot(next);
        if (s >= total() - 0.02) {
            if (phase == IN) arrive();
            else end("");
        }
    }

    private boolean blockedNow, wayShut;

    /** somebody or something just ahead, or the way was built up since it was checked */
    private boolean blocked() {
        if (age % 10 == 0) wayShut = builtUp();   // kept between looks, or the truck would drive on two ticks later
        boolean hit = wayShut;
        for (double d = 3.0; d <= 5.0 && !hit; d += 1.0) {
            if (s + d - 2.0 > total()) break;
            Vec3 p = at(s + d);
            hit = !lv.getEntities(truck, new AABB(p.x - 1, p.y - 0.5, p.z - 1, p.x + 1, p.y + 2, p.z + 1), e -> !e.isSpectator() && e != driver
                    && (e instanceof LivingEntity || e instanceof VehicleBase || e instanceof TrafficVehicle || e instanceof TrafficPart)
                    && !(e instanceof TrafficPart tp && tp.getParent() == truck)).isEmpty();
        }
        if (hit && waited == 0) waited = 1;
        if (!hit) waited = 0;
        blockedNow = hit;
        return hit;
    }

    /** the same tests as at planning time, a few blocks ahead */
    private boolean builtUp() {
        Path now = new Path(lv, (x, z) -> Freight.foreign(lv, owner, x, z));
        Vec3 p = at(s + 2);
        BlockPos b = BlockPos.containing(p.x, p.y + 0.3, p.z);
        if (now.stand(b.getX(), b.getY(), b.getZ()) == Integer.MIN_VALUE && now.stand(b.getX(), b.getY() + 1, b.getZ()) == Integer.MIN_VALUE) return true;
        for (double d = Math.ceil(s * 2) / 2; d <= s + 4; d += 0.5) {   // the same half block marks as fits()
            if (!fitsAt(now, line, len, Math.min(d, total()))) return true;
            if (d >= total()) break;
        }
        return false;
    }

    private void arrive() {
        if (truck.position().distanceTo(spot) > 1.5) {   // stopped short: the driver gets out here
            spot = truck.position();
            findWalk(new Vec3(-Mth.sin(truck.getYRot() * Mth.DEG_TO_RAD), 0, Mth.cos(truck.getYRot() * Mth.DEG_TO_RAD)));
        }
        phase = UNLOAD;
        truck.setFlag(TrafficVehicle.F_BRAKE, true);
        stopTicks = 0; step = 0; trip = 0; pause = 20; walked = 0;
    }

    // ------------------------------------------------------------------ the driver and the boxes
    private void unload() {
        stopTicks++;
        if (stopTicks == 10) {
            IndustrialNpc n = Freight.driver(lv, walk.get(0));
            if (n != null) { driver = n; truck.setFlag(TrafficVehicle.F_NODRIVER, true); }
            double way = 0;
            for (int i = 1; i < walk.size(); i++) way += walk.get(i).distanceTo(walk.get(i - 1));
            trips = walk.size() < 2 ? 0 : Mth.clamp(boxes, 1, Math.max(1, (int) (420 / (2 * way / WALK + 30))));
        }
        if (stopTicks <= 20) return;
        if (driver != null && trip < trips) {
            if (pause > 0) { pause--; return; }
            boolean going = step == 0;                       // 0 = truck to crate, 1 = back to the truck
            boolean carrying = delivery == going;
            walked += WALK;
            List<Vec3> w = going ? walk : reversed(walk);
            Vec3 p = w.get(w.size() - 1);
            double d = walked;
            boolean there = true;
            for (int i = 1; i < w.size(); i++) {
                double span = w.get(i).distanceTo(w.get(i - 1));
                if (d <= span) { p = w.get(i - 1).lerp(w.get(i), span < 1e-6 ? 1 : d / span); there = false; break; }
                d -= span;
            }
            Vec3 face = p.subtract(driver.position());
            float yaw = face.horizontalDistanceSqr() < 1e-6 ? driver.getYRot() : (float) (Mth.atan2(-face.x, face.z) * Mth.RAD_TO_DEG);
            driver.setPos(p.x, p.y, p.z);
            driver.setYRot(yaw); driver.setYBodyRot(yaw); driver.setYHeadRot(yaw);
            if (carrying) {
                Vec3 hold = p.add(-Mth.sin(yaw * Mth.DEG_TO_RAD) * 0.5, 0.85, Mth.cos(yaw * Mth.DEG_TO_RAD) * 0.5);
                if (box == null) box = Freight.box(lv, hold);
                else box.moveTo(hold.x, hold.y, hold.z, yaw, 0);
            }
            if (there) {
                if (carrying) { drop(); lv.playSound(null, p.x, p.y, p.z, SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS, 1f, 1f); }
                else lv.playSound(null, p.x, p.y, p.z, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 1f, 1f);
                walked = 0; pause = 10;
                if (step == 1) trip++;
                step = 1 - step;
            }
            return;
        }
        if (stopTicks < MIN_STOP) return;
        drop();
        if (driver != null) { driver.discard(); driver = null; }
        truck.setFlag(TrafficVehicle.F_NODRIVER, false);
        truck.setFlag(TrafficVehicle.F_BRAKE, false);
        phase = OUT;
        // if it stopped short of the parking place it goes back the way it came
        if (truck.position().distanceTo(point(total())) > 2) {
            List<Vec3> back = new ArrayList<>();
            back.add(truck.position());
            for (int i = line.size() - 1; i >= 0; i--) if (len[i] < s - 0.5) back.add(line.get(i));
            reverseOut = true;
            start(back);
        } else start(out);
    }

    private static List<Vec3> reversed(List<Vec3> l) {
        List<Vec3> r = new ArrayList<>(l);
        Collections.reverse(r);
        return r;
    }

    private void drop() { if (box != null) { box.discard(); box = null; } }

    void end(String reason) {
        if (phase == DONE) return;
        phase = DONE;
        why = reason;
        drop();
        if (driver != null) driver.discard();
        if (truck != null) truck.discard();
        driver = null; truck = null;
    }
}
