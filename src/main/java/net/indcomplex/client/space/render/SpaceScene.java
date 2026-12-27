/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.client.model.RenderCtx;
import net.indcomplex.client.space.SceneLayers;
import net.indcomplex.client.space.SpaceClient;
import net.indcomplex.client.space.render.big.BigModel;
import net.indcomplex.client.space.render.big.PayloadSlot;
import net.indcomplex.client.space.render.big.BigRig;
import net.indcomplex.space.*;
import net.indcomplex.client.graphics.PackDraw;
import net.indcomplex.client.graphics.Packs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.List;

/**
 * The rockets and sites in the world. Registers the scene layers "pieces", "vehicles" and "plume" (FEED calls the same
 * layers for its cameras) and runs them from the level render event. Everything is drawn from records: no entities,
 * no chunk loads.
 */
@EventBusSubscriber(modid = "indcomplex", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class SpaceScene {
    private SpaceScene() {}
    private static MultiBufferSource.BufferSource buffers;

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        SceneLayers.register("pieces", SpaceScene::pieces);
        SceneLayers.register("vehicles", SpaceScene::vehicles);
        SceneLayers.register("plume", Effects::draw);
        NeoForge.EVENT_BUS.addListener(SpaceScene::level);
    }

    private static void level(RenderLevelStageEvent e) {
        boolean packed = Packs.active();
        if (!PackDraw.solidStage(e.getStage())) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.dimension() != Level.OVERWORLD || !Draw.on()) return;
        if (SpaceClient.PIECES.isEmpty() && SpaceClient.VEHICLES.isEmpty() && SpaceClient.FLIGHTS.isEmpty()) return;
        if (buffers == null) buffers = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 18));
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        // a rocket is meant to be seen: no fog on these
        float fogStart = RenderSystem.getShaderFogStart(), fogEnd = RenderSystem.getShaderFogEnd();
        RenderSystem.setShaderFogStart(1.0e7f);
        RenderSystem.setShaderFogEnd(2.0e7f);
        PoseStack pose = e.getPoseStack();
        pose.pushPose();
        SceneLayers.render(new SceneLayers.View(pose, packed ? PackDraw.SCENE : buffers, e.getCamera().getPosition(), false, null, 0, partial, 0xF000F0));
        pose.popPose();
        if (packed) PackDraw.SCENE.drawSolid(); else buffers.endBatch();
        RenderSystem.setShaderFogStart(fogStart);
        RenderSystem.setShaderFogEnd(fogEnd);
    }

    // ------------------------------------------------------------------ pieces
    private static void pieces(SceneLayers.View v) {
        for (SiteRec r : SpaceClient.PIECES.values()) {
            BlockPos p = r.pos();
            if (!v.feed() && Draw.blockDraws(p)) continue;                      // the block draws it
            Vec3 mid = new Vec3(p.getX() + 0.5, p.getY() + 3, p.getZ() + 0.5);
            if (mid.distanceTo(v.camera()) > Draw.GIVE_UP) continue;
            float s = (float) Draw.pull(v, mid);
            PoseStack ps = v.pose();
            ps.pushPose();
            ps.scale(s, s, s);
            ps.translate(p.getX() - v.camera().x, p.getY() - v.camera().y, p.getZ() - v.camera().z);
            PieceDraw.draw(ps, v.buffers(), Draw.light(mid.add(0, 3, 0), 0), p, r.piece(), r.facing(), r.owner(), v.flight(), v.t(), v.partial());
            ps.popPose();
        }
    }

    // ------------------------------------------------------------------ vehicles
    /** Is this record something you can see standing somewhere? */
    static boolean standing(Vehicle v) {
        if (v.state == Vehicle.State.FLYING || SpaceClient.flying(v.id)) return false;
        return v.state != Vehicle.State.BUILDING || v.readyAt > 0 || v.flights > 0;     // a serviced booster waits for its next upper stage
    }

    /** The flights this view shows. */
    static List<Flight> flights(SceneLayers.View v) {
        if (v.flight() != null) return List.of(v.flight());
        return new ArrayList<>(SpaceClient.FLIGHTS.values());
    }

    static double time(SceneLayers.View v, Flight f) { return v.flight() == f ? v.t() : SpaceClient.time(f, v.partial()); }

    static Vehicle vehicle(Flight f) {
        return f.vehicleIds.isEmpty() ? null : SpaceClient.VEHICLES.get(f.vehicleIds.get(0));
    }

    private static void vehicles(SceneLayers.View v) {
        for (Vehicle veh : SpaceClient.VEHICLES.values()) {
            if (!standing(veh) || v.flight() != null && v.flight().vehicleIds.contains(veh.id)) continue;
            boolean heron = Kits.HERON.equals(veh.type), rest = veh.restPos != null;
            BlockPos at = rest ? veh.restPos : veh.mountPos;
            var lv = net.minecraft.client.Minecraft.getInstance().level;
            double up = !rest ? 5 : lv == null ? net.indcomplex.space.site.SiteNumbers.PAD_TOP : net.indcomplex.space.site.SiteNumbers.padTop(lv, at);
            Vec3 base = new Vec3(at.getX() + 0.5, at.getY() + up, at.getZ() + 0.5);
            if (Big.isBig(veh.type)) { bigStanding(v, veh, base); continue; }
            String model = !heron ? "cricket" : veh.save().getBoolean("upperOn") ? "heron_stack" : "heron_booster";
            float legs = !heron || rest ? 1 : 0;
            VehicleModel.Art art = new VehicleModel.Art(legs, heron && rest ? 1 : 0, 0, soot(veh.flights), heron ? veh.flights : 0, true, 0);
            if (model.equals("heron_stack") && veh.save().getBoolean("capsule")) model = "heron_stack_capsule";
            body(v, base, Pose.standing(base.x, base.y, base.z, legs), model, art, Draw.light(base.add(0, 3, 0), rest ? 0 : 9));
        }
        for (Flight f : flights(v)) {
            MissionProfile p = Profiles.get(f.profile);
            if (p == null) continue;
            double t = time(v, f);
            Vehicle veh = vehicle(f);
            List<MissionProfile.Event> events = p.events(f);
            for (int i = 0; i < p.bodies(f); i++) {
                Pose at = p.poseAt(f, i, t);
                if (!at.visible()) continue;
                Vec3 base = new Vec3(at.x(), at.y(), at.z());
                String model = p.model(f, i);
                if (BigModel.is(model)) { bigFlying(v, f, events, t, at, model); continue; }
                int flights = veh == null ? 0 : veh.flights;
                float soot = soot(flights);
                boolean sat = true;
                String own = f.reveal.getString("sat");
                VehicleModel.satId = own.isEmpty() ? "comms_satellite" : own;
                VehicleModel.satLoose = -1;
                for (MissionProfile.Event e : events) {
                    if (t < e.tick()) continue;
                    if (e.name().equals("entry_burn")) soot = Math.min(1, soot + 0.25f * (float) Math.min(1, (t - e.tick()) / 80));
                    if (e.name().equals("deploy")) { VehicleModel.satLoose = (float) (t - e.tick()) / 20; sat = VehicleModel.satLoose < 40; }   // 043: it drifts off and unfolds
                }
                boolean booster = model.startsWith("heron_booster") || model.equals("heron_stack");
                VehicleModel.Art art = new VehicleModel.Art(at.legs(), at.gridFins(), at.lit(), booster || model.equals("cricket") ? soot : 0,
                        booster ? flights : 0, sat, (float) (t / 20));
                if (f.reveal.getBoolean("capsule")) {
                    if (model.startsWith("fairing")) continue;
                    if (model.equals("heron_stack") || model.equals("heron_upper")) model = model + "_capsule";
                }
                body(v, base, at, model, art, Draw.light(base.add(0, 3, 0), at.lit() != 0 ? 11 : 0));
            }
        }
    }

    /** The static fire this ship's booster is in right now, or null. */
    private static Flight testOf(SceneLayers.View v, Vehicle ship) {
        for (Flight f : flights(v)) {
            Vehicle b = vehicle(f);
            if (Profiles.STATIC_FIRE.equals(f.profile) && b != null && Big.ANVIL.equals(b.type)
                    && b.owner.equals(ship.owner) && b.mountPos.equals(ship.mountPos)) return f;
        }
        return null;
    }

    private static void bigStanding(SceneLayers.View v, Vehicle veh, Vec3 base) {
        boolean ship = Big.isShip(veh);
        if (ship) {
            Flight test = testOf(v, veh);
            // tested as a stack: the flight draws it. Booster away at a test site: the ship is off the stack for those seconds.
            if (test != null && (test.reveal.getBoolean("upper") || !test.reveal.getBoolean("onMount"))) return;
            base = base.add(0, test != null ? net.indcomplex.space.flight.big.BigPath.BOOSTER_LEN : BigRig.shipLift(veh), 0);
        }
        Pose at = new Pose(base.x, base.y, base.z, BigRig.standYaw(veh.mountPos, veh.owner), 0, 0, 0, 0, 0, 1, true, 0, 0);
        BigModel.Art art = new BigModel.Art(0, 1, 0, soot(veh.flights) * (ship ? 0.4f : 1), veh.flights, -1);
        bigBody(v, base, at, ship ? Big.MODEL_SHIP : Big.MODEL_BOOSTER, art, Draw.light(base.add(0, 3, 0), 9));
    }

    private static void bigFlying(SceneLayers.View v, Flight f, List<MissionProfile.Event> events, double t, Pose at, String model) {
        boolean ship = model.equals(Big.MODEL_SHIP);
        int flights = 0;
        for (var id : f.vehicleIds) {
            Vehicle x = SpaceClient.VEHICLES.get(id);
            if (x != null && Big.isShip(x) == ship) flights = x.flights;
        }
        float soot = soot(flights) * (ship ? 0.4f : 1), deploy = -1;
        for (MissionProfile.Event e : events) {
            // the side slot starts opening a little before the event; a crew flight carries no satellites
            if (ship && e.name().equals("deploy") && !f.reveal.getBoolean("capsule") && t >= e.tick() - PayloadSlot.LEAD)
                deploy = (float) (t - e.tick()) + PayloadSlot.LEAD;
            if (t < e.tick()) continue;
            if (e.name().equals(Big.ENTRY)) soot = Math.min(1, soot + 0.35f * (float) Math.min(1, (t - e.tick()) / 600));
        }
        Vec3 base = new Vec3(at.x(), at.y(), at.z());
        bigBody(v, base, at, model, new BigModel.Art(at.gridFins(), at.flaps(), at.lit(), soot, flights, deploy),
                Draw.light(base.add(0, 3, 0), at.lit() != 0 ? 11 : 0));
    }

    private static void bigBody(SceneLayers.View v, Vec3 base, Pose at, String model, BigModel.Art art, int light) {
        if (base.distanceTo(v.camera()) > Draw.GIVE_UP) return;
        toBody(v, at);
        BigModel.draw(new RenderCtx(v.pose(), v.buffers(), light), model, art);
        v.pose().popPose();
    }

    static float soot(int flights) { return Math.min(5, flights) / 5f * 0.85f; }

    /** Moves the pose stack to a body's base and turns it; blocks, not pixels. The caller pops. */
    static void toBody(SceneLayers.View v, Pose at) {
        Vec3 base = new Vec3(at.x(), at.y(), at.z());
        float s = (float) Draw.pull(v, base);
        PoseStack ps = v.pose();
        ps.pushPose();
        ps.scale(s, s, s);
        ps.translate(base.x - v.camera().x, base.y - v.camera().y, base.z - v.camera().z);
        ps.mulPose(Axis.YP.rotationDegrees(-at.yaw()));
        ps.mulPose(Axis.XP.rotationDegrees(at.pitch()));
        ps.mulPose(Axis.YP.rotationDegrees(at.roll()));
    }

    private static void body(SceneLayers.View v, Vec3 base, Pose at, String model, VehicleModel.Art art, int light) {
        if (base.distanceTo(v.camera()) > Draw.GIVE_UP) return;
        toBody(v, at);
        VehicleModel.draw(new RenderCtx(v.pose(), v.buffers(), light), model, art);
        v.pose().popPose();
    }

    /** Free air under a lit engine: down to the flame deflector, the landing pad or the ground. */
    static float room(Flight f, Pose at) {
        BlockPos m = f.mountPos, pd = f.padPos;
        if (Math.hypot(at.x() - m.getX() - 0.5, at.z() - m.getZ() - 0.5) < 5 && at.y() >= m.getY()) return (float) (at.y() - (m.getY() + 1.6));
        if (Math.hypot(at.x() - pd.getX() - 0.5, at.z() - pd.getZ() - 0.5) < 6 && at.y() >= pd.getY()) return (float) (at.y() - net.indcomplex.space.flight.HopperProfile.padY(f));
        var lv = Minecraft.getInstance().level;
        BlockPos p = BlockPos.containing(at.x(), at.y(), at.z());
        if (lv != null && lv.hasChunk(p.getX() >> 4, p.getZ() >> 4))
            return (float) Math.max(0, at.y() - lv.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()));
        return 999;
    }
}
