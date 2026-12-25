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
        world = null;
    }

    private static void draw(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (mc.level != world) { SPOTS.clear(); MODELS.clear(); world = mc.level; }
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
                // the line's ship or the air firm's plane the truck is unloading into
                boolean port = s.place().startsWith("port:"), air = s.place().startsWith("air:");
                if ((port || air) && !s.doing().equals("arrive") && !s.doing().equals("leave")
                        && scenes.stream().noneMatch(o -> o != s && o.place().equals(s.place()) && !o.vehicle().equals("box_truck") && !o.vehicle().equals("semi") && !o.vehicle().equals("haulier"))) {
                    ShowSnapshot.Scene other = new ShowSnapshot.Scene(0, port ? "line" : "airfirm", "WAIT", "wait", s.place(), s.pos(), "", 0, 0, "", "", 0xFF707880, 0);
                    if (port) ship(lv, ps, buf, other, now, pt); else plane(lv, ps, buf, other, now);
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

    private static void plane(ClientLevel lv, PoseStack ps, MultiBufferSource buf, ShowSnapshot.Scene s, float now) {
        BlockPos at = spot(lv, "apron|" + s.place(), () -> Spots.apron(Spots.of(lv), height(lv), s.pos().getX(), s.pos().getZ()));
        if (at == null) return;
        boolean prop = s.vehicle().equals("turboprop");
        float u = moving(s, now);
        double along = 0, up = 0;
        float pitch = 0;
        if (s.doing().equals("arrive")) {          // comes down the last way and rolls in
            float k = (1 - u) * (1 - u);
            along = -90 * k;
            up = 28 * Math.max(0, (k - 0.15) / 0.85);
            pitch = up > 0 ? -5 : 0;
        }
        if (s.doing().equals("leave")) {           // rolls, lifts off and climbs away
            if (u >= 1) return;
            float k = u * u;
            along = 130 * k;
            up = 40 * Math.max(0, k - 0.25) / 0.75;
            pitch = up > 0 ? -10 : 0;
        }
        // nose to the south; +x is the left side, where the jet's door is
        double x = at.getX() + 0.5, y = at.getY() + up, z = at.getZ() + 0.5 + along;
        boolean move = s.doing().equals("arrive") || s.doing().equals("leave");
        ps.pushPose();
        ps.translate(x, y, z);
        float scale = prop ? 1.4f : 1.5f;
        ps.scale(scale, scale, scale);
        ps.mulPose(Axis.XP.rotationDegrees(pitch));
        RenderCtx r = new RenderCtx(ps, buf, light(lv, x, y + 3, z));
        if (prop) ShowPlanes.turboprop(r, s.colour(), move ? now * 67 % 360 : 0);
        else ShowPlanes.jet(r, s.colour());
        ps.popPose();
        sign(ps, buf, s, x, y + 8, z);
        if (move || s.doing().equals("wait")) return;
        double floor = at.getY();
        Vec3 door = prop ? new Vec3(x, floor, at.getZ() + 0.5 - 9) : new Vec3(x + 2.2, floor, at.getZ() + 0.5 + 39 * scale / 16);
        Vec3 store = prop ? door.add(0, 0, -7) : door.add(8, 0, 0);
        crew(lv, ps, buf, s, now, door, store);
    }
}
