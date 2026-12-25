/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.cargo.show;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.IndComplex;
import net.indcomplex.cargo.CargoNet;
import net.indcomplex.cargo.ShowSnapshot;
import net.indcomplex.cargo.show.PlaneWay;
import net.indcomplex.cargo.show.Spots;
import net.indcomplex.cargo.show.Walk;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.naval.CargoFreighter;
import net.indcomplex.naval.Naval;
import net.indcomplex.naval.NpcShip;
import net.indcomplex.naval.ShipBase;
import net.indcomplex.traffic.Kinds;
import net.indcomplex.traffic.Traffic;
import net.indcomplex.traffic.TrafficVehicle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws what the server says is going on nearby: truck, ship, plane and the people loading them. All of it is picture only.
 * The vehicles that reuse a model are built here and never added to the world, so nothing can be saved, boarded, looted
 * or left behind.
 */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CargoScenes {
    private CargoScenes() {}
    /** Ticks an arrival or departure takes (the server sends the scene for the same time). */
    private static final float MOVE = 200;

    private static List<ShowSnapshot.Scene> scenes = List.of();
    private static int quiet;
    private static ClientLevel world;
    /** Found spots by place and kind. */
    private static final Map<String, Found> SPOTS = new HashMap<>();
    static final Map<String, Entity> MODELS = new HashMap<>();
    private record Found(long until, Object spot) {}

    @SubscribeEvent
    static void setup(FMLClientSetupEvent e) {
        CargoNet.showHandler = s -> { scenes = s.scenes(); quiet = 0; };
        NeoForge.EVENT_BUS.addListener(CargoScenes::draw);
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post t) -> {
            if (Minecraft.getInstance().isPaused()) return;
            if (++quiet > 60) scenes = List.of();
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut o) -> clear());
    }

    private static void clear() {
        scenes = List.of();
        SPOTS.clear();
        MODELS.clear();
        PlaneSound.clear();
        world = null;
    }

    private static void draw(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (mc.level != world) { SPOTS.clear(); MODELS.clear(); world = mc.level; }
        if (scenes.isEmpty()) PlaneSound.clear();
        if (scenes.isEmpty() || mc.level.dimension() != net.minecraft.world.level.Level.OVERWORLD) return;   // cargo scenes are overworld places
        PoseStack ps = e.getPoseStack();
        Vec3 cam = e.getCamera().getPosition();
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        ps.pushPose();
        ps.translate(-cam.x, -cam.y, -cam.z);
        for (ShowSnapshot.Scene s : scenes) scene(mc.level, ps, buf, s, pt);
        ps.popPose();
        buf.endBatch();
    }

    private static void scene(ClientLevel lv, PoseStack ps, MultiBufferSource buf, ShowSnapshot.Scene s, float pt) {
        float now = lv.getGameTime() + pt;
        switch (s.vehicle()) {
            case "box_truck", "semi", "haulier" -> {
                truck(lv, ps, buf, s, now, pt);
                // the line's ship the truck is unloading into (the air firm's plane comes from the server)
                boolean port = s.place().startsWith("port:");
                if (port && !s.doing().equals("arrive") && !s.doing().equals("leave")
                        && scenes.stream().noneMatch(o -> o != s && o.place().equals(s.place()) && !o.vehicle().equals("box_truck") && !o.vehicle().equals("semi") && !o.vehicle().equals("haulier"))) {
                    ShowSnapshot.Scene other = new ShowSnapshot.Scene(0, "line", "WAIT", "wait", s.place(), s.pos(), "", 0, 0, "", "", 0xFF707880, 0);
                    ship(lv, ps, buf, other, now, pt);
                }
            }
            case "coaster", "freighter", "line" -> ship(lv, ps, buf, s, now, pt);
            default -> plane(lv, ps, buf, s, now);
        }
    }

    // ------------------------------------------------------------------ spots

    @SuppressWarnings("unchecked")
    static <T> T spot(ClientLevel lv, String key, java.util.function.Supplier<T> find) {
        long now = lv.getGameTime();
        Found f = SPOTS.get(key);
        if (f == null || f.until < now) {
            T t = find.get();
            f = new Found(now + (t == null ? 200 : 1200), t);   // a spot that was found stays for a minute
            SPOTS.put(key, f);
        }
        return (T) f.spot;
    }

    private static Spots.Height height(ClientLevel lv) {
        return (x, z) -> lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    static int light(ClientLevel lv, double x, double y, double z) {
        return LevelRenderer.getLightColor(lv, BlockPos.containing(x, y + 1, z));
    }

    /** 0..1 through the arrival (ends with the step) or the departure (starts with it). */
    static float moving(ShowSnapshot.Scene s, float now) {
        float u = s.doing().equals("arrive") ? (now - (s.end() - MOVE)) / MOVE : (now - s.start()) / MOVE;
        return Mth.clamp(u, 0, 1);
    }

    static boolean loading(ShowSnapshot.Scene s) { return s.doing().equals("load") || s.doing().equals("unload"); }

    // ------------------------------------------------------------------ the loaders

    /** People carrying crates between the warehouse spot and the vehicle. */
    static void crew(ClientLevel lv, PoseStack ps, MultiBufferSource buf, ShowSnapshot.Scene s, float now, Vec3 vehicle, Vec3 store) {
        ShowPeople.stack(ps, buf, light(lv, store.x, store.y, store.z), store.x, store.y, store.z);
        if (!loading(s)) return;
        boolean load = s.doing().equals("load");
        Vec3 a = load ? store : vehicle, b = load ? vehicle : store;
        Vec3 way = b.subtract(a);
        double dist = Math.sqrt(way.x * way.x + way.z * way.z);
        if (dist < 0.5) return;
        Vec3 side = new Vec3(-way.z / dist, 0, way.x / dist);
        int n = Mth.clamp(1 + s.loads() / 4, 2, 3);
        for (int i = 0; i < n; i++) {
            double t = now - s.start() + i * Walk.period(dist) / n;
            Walk.Pose p = Walk.at(t, dist);
            // they keep to their own side going and coming
            Vec3 at = a.add(way.scale(p.f())).add(side.scale(p.out() ? 0.5 : -0.5));
            double y = ground(lv, at.x, at.z, Mth.lerp(p.f(), a.y, b.y));
            Vec3 to = p.out() ? way : way.scale(-1);
            float yaw = (float) (Mth.atan2(-to.x, to.z) * Mth.RAD_TO_DEG);
            ShowPeople.person(ps, buf, light(lv, at.x, y, at.z), at.x, y, at.z, yaw, s.job() * 4 + i, p.f() * dist, p.moving(), p.carry());
        }
    }

    /** The ground under a walker, staying near the expected height (a roof or a tree above is not the floor). */
    private static double ground(ClientLevel lv, double x, double z, double expect) {
        int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
        return Math.abs(y - expect) <= 2 ? y : expect;
    }

    static void sign(PoseStack ps, MultiBufferSource buf, ShowSnapshot.Scene s, double x, double y, double z) {
        if (s.owner().isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.distanceToSqr(x, y, z) > 40 * 40) return;
        Component text = Component.literal(s.crew().isEmpty() ? s.owner() : s.owner() + " - " + s.crew());
        ps.pushPose();
        ps.translate(x, y, z);
        ps.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        ps.scale(0.025f, -0.025f, 0.025f);
        mc.font.drawInBatch(text, -mc.font.width(text) / 2f, 0, s.colour(), false, ps.last().pose(), buf,
                net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0x60000000, 0xF000F0);
        ps.popPose();
    }

    // ------------------------------------------------------------------ truck

    private static void truck(ClientLevel lv, PoseStack ps, MultiBufferSource buf, ShowSnapshot.Scene s, float now, float pt) {
        boolean bay = s.place().startsWith("bay:");
        if (!s.in().isEmpty() && RoadTruck.draw(lv, ps, buf, s, now, pt)) return;
        Spots.Drive d = spot(lv, "road|" + s.place(), () -> bay ? Spots.driveway(Spots.of(lv), s.pos())
                : Spots.strip(Spots.of(lv), height(lv), s.pos().getX(), s.pos().getZ()));
        if (d == null) return;
        int kind = s.vehicle().equals("box_truck") ? Kinds.BOX : Kinds.SEMI;
        double half = Kinds.LEN[kind] / 2;
        double fx = d.dir().getStepX(), fz = d.dir().getStepZ();
        // parked with its back to the goods; in it reverses, out it drives forwards
        double run = Math.max(0, d.clear() - Kinds.LEN[kind]);
        double off = 0;
        boolean move = s.doing().equals("arrive") || s.doing().equals("leave");
        if (move) {
            float u = moving(s, now);
            float k = s.doing().equals("arrive") ? (1 - u) * (1 - u) : u * u;
            if (s.doing().equals("leave") && u >= 1) return;
            off = run * k;
        }
        double x = d.x() + 0.5 + fx * (half + off), z = d.z() + 0.5 + fz * (half + off), y = d.y();
        float yaw = d.dir().toYRot();
        TrafficVehicle v = (TrafficVehicle) MODELS.computeIfAbsent(s.job() + "|" + kind, k -> new TrafficVehicle(Traffic.TYPES[kind].get(), lv, kind));
        v.setPos(x, y, z);
        v.setYRot(yaw);
        v.visYaw = v.visYawO = yaw;
        v.spinO = v.spin = move ? (float) (off / Kinds.WHEEL[kind]) * Mth.RAD_TO_DEG : v.spin;
        v.showColor(s.colour());
        v.setOldPosAndRot();
        render(ps, buf, v, x, y, z, yaw, pt, light(lv, x, y + 2, z));
        sign(ps, buf, s, x, y + Kinds.HGT[kind] + 0.7, z);
        if (move || s.doing().equals("wait")) return;
        Vec3 back = new Vec3(d.x() + 0.5 - fx * 0.3, y, d.z() + 0.5 - fz * 0.3);
        Direction side = d.dir().getClockWise();
        Vec3 store = bay ? Vec3.atBottomCenterOf(s.pos()).add(side.getStepX() * 2.0, d.y() - s.pos().getY(), side.getStepZ() * 2.0)
                : back.add(side.getStepX() * 5 - fx, 0, side.getStepZ() * 5 - fz);
        crew(lv, ps, buf, s, now, back, store);
    }

    static void render(PoseStack ps, MultiBufferSource buf, Entity v, double x, double y, double z, float yaw, float pt, int light) {
        Minecraft.getInstance().getEntityRenderDispatcher().render(v, x, y, z, yaw, pt, ps, buf, light);
    }

    // ------------------------------------------------------------------ ship

    private static void ship(ClientLevel lv, PoseStack ps, MultiBufferSource buf, ShowSnapshot.Scene s, float now, float pt) {
        boolean coaster = s.vehicle().equals("coaster");
        boolean big = false;
        Spots.Berth b = null;
        if (s.vehicle().equals("line")) {   // the line's big container ship where there is room for it
            b = spot(lv, "big|" + s.place(), () -> Spots.berth(Spots.of(lv), height(lv), s.pos().getX(), s.pos().getZ(), lv.getSeaLevel(), 102, 18));
            big = b != null;
        }
        if (!big) {
            int len = coaster ? 28 : 50, wid = coaster ? 8 : 13;
            b = spot(lv, "sea" + len + "|" + s.place(), () -> Spots.berth(Spots.of(lv), height(lv), s.pos().getX(), s.pos().getZ(), lv.getSeaLevel(), len, wid));
        }
        if (b != null) {
            double fx = b.dir().getStepX(), fz = b.dir().getStepZ(), off = 0;
            float u = moving(s, now);
            boolean gone = false;
            if (s.doing().equals("arrive")) off = -b.astern() * (1 - u) * (1 - u);
            if (s.doing().equals("leave")) { off = b.ahead() * u * u; gone = u >= 1; }
            double x = b.x() + fx * off, z = b.z() + fz * off;
            float yaw = b.dir().toYRot();
            boolean isBig = big;
            ShipBase v = (ShipBase) MODELS.computeIfAbsent(s.place() + "|" + s.vehicle() + isBig, k -> isBig
                    ? new NpcShip(Naval.NPC_SHIP.get(), lv) : new CargoFreighter(Naval.CARGO_FREIGHTER.get(), lv));
            float scale = coaster ? 0.56f : 1;
            double draft = (big ? NpcShip.DRAFT : 0.8 * CargoFreighter.K) * scale;
            double y = b.y() - draft;
            // a real ship lying there wins
            if (!gone && lv.getEntitiesOfClass(ShipBase.class, new AABB(x - 4, b.y() - 4, z - 4, x + 4, b.y() + 8, z + 4)).isEmpty()) {
                v.setPos(x, y, z);
                v.setYRot(yaw);
                v.yRotO = yaw;
                v.setOldPosAndRot();
                v.waveTime = lv.getGameTime();
                ps.pushPose();
                ps.translate(x, y, z);
                ps.scale(scale, scale, scale);
                render(ps, buf, v, 0, 0, 0, yaw, pt, light(lv, x, b.y() + 6, z));
                ps.popPose();
                sign(ps, buf, s, x, b.y() + (coaster ? 10 : 18), z);
            }
        }
        if (s.doing().equals("wait") || s.doing().equals("berth") || s.doing().equals("arrive") || s.doing().equals("leave")) return;
        // crates go between the quay and the shed; without a quay the crew still works on shore
        Vec3 quay = b != null && b.quay() != null ? Vec3.atBottomCenterOf(b.quay()) : null;
        Vec3 shed = b != null && b.shed() != null ? Vec3.atBottomCenterOf(b.shed()) : null;
        if (quay == null || shed == null) {
            Spots.Drive d = spot(lv, "shore|" + s.place(), () -> Spots.strip(Spots.of(lv), height(lv), s.pos().getX(), s.pos().getZ()));
            if (d == null) return;
            quay = new Vec3(d.x() + 0.5, d.y(), d.z() + 0.5);
            shed = quay.add(d.dir().getStepX() * 8, 0, d.dir().getStepZ() * 8);
        }
        crew(lv, ps, buf, s, now, quay, shed);
    }

    // ------------------------------------------------------------------ plane

    /** On the way and stand the server gave it (PlaneShow); y = the air above the pavement there. */
    private static void plane(ClientLevel lv, PoseStack ps, MultiBufferSource buf, ShowSnapshot.Scene s, float now) {
        if (s.in().size() != 3) return;
        boolean jet = !s.vehicle().equals("turboprop"), arrive = s.doing().equals("arrive"), leave = s.doing().equals("leave");
        String at = s.place() + "|" + s.pos().asLong();
        PlaneWay way = spot(lv, "air|" + at, () -> new PlaneWay(s.in()));
        PlaneWay.Pose p;
        if (arrive || leave) {
            float u = Mth.clamp((now - s.start()) / Math.max(1, s.end() - s.start()), 0, 1);
            if (leave && u >= 1) return;
            double slope = slope(lv, way, at, arrive, jet, s.pos().getY());
            p = arrive ? way.arrive(u, slope) : way.leave(u, slope);
        } else p = way.parked();
        if (p.power() > 0.02f) PlaneSound.at(at + s.job() + s.doing(), jet, p.x(), p.y(), p.z(), p.power());
        float scale = jet ? ShowPlanes.JET : ShowPlanes.PROP;
        // the door opens first and is shut again before the step ends
        float open = loading(s) ? Mth.clamp(Math.min(now - s.start(), s.end() - now) / 70, 0, 1) : 0, cargo = -1;
        boolean load = s.doing().equals("load");
        double t = now - s.start();
        if (open >= 1) { cargo = (float) (t % ROUND / ROUND); if (!load) cargo = 1 - cargo; }
        else if (open > 0.9f) cargo = load ? 0 : 1;
        ps.pushPose();
        ps.translate(p.x(), p.y(), p.z());
        ps.mulPose(Axis.YP.rotationDegrees(-p.yaw()));
        ps.mulPose(Axis.XP.rotationDegrees(-p.pitch()));
        ps.scale(scale, scale, scale);
        ShowPlanes.draw(new RenderCtx(ps, buf, light(lv, p.x(), p.y() + 3, p.z())), new ShowPlanes.Look(jet, s.colour(), now % 72000, p.gear(), p.flap(), p.power(),
                (float) p.rolled(), open, cargo, p.tug()));
        ps.popPose();
        sign(ps, buf, s, p.x(), p.y() + (jet ? 11 : 8), p.z());
        if (cargo < 0) return;
        // two people: one with the piece on its way, one beside the door who waves it in
        float[] c = jet ? ShowPlanes.container(cargo) : ShowPlanes.pallet(cargo);
        boolean moving = open >= 1 && (jet ? cargo > 0.44f && cargo < 0.84f : cargo < 0.86f);
        if (!jet || cargo > 0.44f) person(lv, ps, buf, p, scale, 0, c[0], c[1] + (jet ? 9 : -9), jet == load, s.job() * 4, t * 0.05, moving);
        person(lv, ps, buf, p, scale, jet ? 15 : 13, 0, jet ? 76 : -44, false, s.job() * 4 + 1, 0, false);
        if (!jet) crew(lv, ps, buf, s, now, spotAt(p, scale, -9, -52), spotAt(p, scale, -56, -52));
    }

    /** Ticks one piece of freight takes. */
    private static final float ROUND = 420;

    /** A point of the plane (pixels, x to its left) in the world. */
    private static Vec3 spotAt(PlaneWay.Pose p, float scale, double x, double z) {
        double a = p.yaw() * Mth.DEG_TO_RAD, c = Math.cos(a), n = Math.sin(a), k = scale / 16;
        return new Vec3(p.x() + (x * c - z * n) * k, p.y(), p.z() + (x * n + z * c) * k);
    }
    private static void person(ClientLevel lv, PoseStack ps, MultiBufferSource buf, PlaneWay.Pose p, float scale, double x, double y, double z, boolean back, int who, double swing, boolean moving) {
        Vec3 at = spotAt(p, scale, x, z);
        double up = at.y + y * scale / 16;
        ShowPeople.person(ps, buf, light(lv, at.x, up, at.z), at.x, up, at.z, p.yaw() + (back ? 180 : 0), who, swing, moving, false);
    }

    /** How steep it comes and goes: as flat as the hills beyond the runway allow. */
    private static double slope(ClientLevel lv, PlaneWay way, String at, boolean arrive, boolean jet, int floor) {
        return spot(lv, (arrive ? "in|" : "out|") + jet + at, () -> way.slope(arrive, arrive ? 0.14 : 0.2, jet ? 9 : 6,
                (x, z) -> lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z)) - floor));
    }
}
