/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.site;

import net.indcomplex.client.space.SpaceClient;
import net.indcomplex.client.space.crew.GantryTower;
import net.indcomplex.space.Big;
import net.indcomplex.space.SiteRec;
import net.indcomplex.space.SpaceNet;
import net.indcomplex.space.Vehicle;
import net.indcomplex.space.site.PieceBlock;
import net.indcomplex.space.site.PieceHull;
import net.indcomplex.space.site.SiteNumbers;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** A right click on any drawn part of a space piece works like one on its block; the line under the cross says what it is. */
@EventBusSubscriber(modid = "indcomplex", value = Dist.CLIENT)
public final class HullClient {
    private HullClient() {}
    private static final String GANTRY = "crew_gantry";
    private record Hit(BlockPos pos, String piece, boolean drawn) {}
    private static Hit looked;

    private static List<PieceHull.Part> parts(Level lv, SiteRec r) {
        double[] rocket = null;
        if (r.piece().equals("launch_mount")) for (Vehicle v : SpaceClient.VEHICLES.values()) {
            if (!v.mountPos.equals(r.pos()) || v.restPos != null || v.state == Vehicle.State.FLYING || SpaceClient.flying(v.id)
                    || v.state == Vehicle.State.BUILDING && v.readyAt <= 0 && v.flights == 0) continue;
            double[] a = PieceHull.rocket(v.type, v.save().getBoolean("upperOn"));
            if (rocket == null || a[0] > rocket[0]) rocket = a;
        }
        int sections = 0;
        BlockPos mount = null;
        if (r.piece().equals(Big.TOWER) && !tower(r.pos().below())) {
            while (sections < 8 && tower(r.pos().above(sections))) sections++;
            double best = 80 * 80;
            for (SiteRec m : SpaceClient.PIECES.values())
                if (m.piece().equals("launch_mount") && m.owner().equals(r.owner()) && m.pos().distSqr(r.pos()) < best) { best = m.pos().distSqr(r.pos()); mount = m.pos(); }
        }
        return PieceHull.parts(r, r.piece().equals("landing_pad") ? SiteNumbers.padTop(lv, r.pos()) : 0, rocket, sections, mount);
    }
    private static boolean tower(BlockPos p) { SiteRec r = SpaceClient.PIECES.get(p); return r != null && r.piece().equals(Big.TOWER); }
    /** Is the block really there still? */
    private static boolean there(Level lv, SiteRec r) {
        return lv.hasChunkAt(r.pos()) && lv.getBlockState(r.pos()).getBlock() instanceof PieceBlock b && b.piece.equals(r.piece());
    }

    private static List<AABB> solids(AABB around) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.dimension() != Level.OVERWORLD || !mc.isSameThread()) return List.of();
        List<AABB> out = new ArrayList<>();
        Vec3 c = around.getCenter();
        for (SiteRec r : SpaceClient.PIECES.values())
            if (flat(r.pos(), c) < 144 && !r.piece().equals("landing_pad") && there(mc.level, r)) out.addAll(PieceHull.solids(parts(mc.level, r), around));
        GantryTower.TALL.forEach((p, h) -> { if (flat(p, c) < 16 && mc.level.getBlockState(p).is(net.indcomplex.space.crew.CrewInit.GANTRY.get())) out.addAll(PieceHull.solids(PieceHull.gantry(p, h), around)); });
        return out;
    }
    private static double flat(BlockPos p, Vec3 c) { double x = p.getX() + 0.5 - c.x, z = p.getZ() + 0.5 - c.z; return x * x + z * z; }

    /** The piece under the cross within the player's reach, or null. */
    private static Hit look() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.player.isSpectator() || mc.level.dimension() != Level.OVERWORLD) return null;
        HitResult h = mc.hitResult;
        Vec3 eye = mc.player.getEyePosition(), end = eye.add(mc.player.getViewVector(1).scale(mc.player.blockInteractionRange()));
        double block = h == null || h.getType() == HitResult.Type.MISS ? 1e6 : h.getLocation().distanceTo(eye);
        BlockPos at = h instanceof BlockHitResult b && h.getType() == HitResult.Type.BLOCK ? b.getBlockPos() : null;
        if (at != null) {
            SiteRec r = SpaceClient.PIECES.get(at);
            if (r != null && there(mc.level, r)) return new Hit(at, r.piece(), false);
            if (mc.level.getBlockState(at).is(net.indcomplex.space.crew.CrewInit.GANTRY.get())) return new Hit(at, GANTRY, false);
        }
        // ground seen through a gap opens the piece only for empty hands, and only if the ground itself does nothing
        var ground = at == null ? null : mc.level.getBlockState(at);
        boolean plain = at != null && mc.player.getMainHandItem().isEmpty() && mc.player.getOffhandItem().isEmpty()
                && ground.isCollisionShapeFullBlock(mc.level, at) && !ground.hasBlockEntity() && ground.getMenuProvider(mc.level, at) == null;
        Hit best = null;
        double near = 1e6;
        for (SiteRec r : SpaceClient.PIECES.values()) {
            if (flat(r.pos(), eye) > 196 || !there(mc.level, r)) continue;
            double d = PieceHull.hit(parts(mc.level, r), eye, end, block, plain && at.getY() < r.pos().getY() || r.piece().equals("landing_pad"));
            if (d >= 0 && d < near) { near = d; best = new Hit(r.pos(), r.piece(), true); }
        }
        for (var g : GantryTower.TALL.entrySet()) {
            if (flat(g.getKey(), eye) > 64 || !mc.level.getBlockState(g.getKey()).is(net.indcomplex.space.crew.CrewInit.GANTRY.get())) continue;
            double d = PieceHull.hit(PieceHull.gantry(g.getKey(), g.getValue()), eye, end, block, false);
            if (d >= 0 && d < near) { near = d; best = new Hit(g.getKey(), GANTRY, true); }
        }
        return best;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        PieceHull.near = HullClient::solids;
        looked = Minecraft.getInstance().screen == null ? look() : null;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void use(InputEvent.InteractionKeyMappingTriggered e) {
        if (!net.indcomplex.core.Lanes.on("rocket")) return;
        var p = Minecraft.getInstance().player;
        if (!e.isUseItem() || e.getHand() != InteractionHand.MAIN_HAND || p == null || p.isPassenger()) return;
        boolean held = !p.getMainHandItem().isEmpty() || !p.getOffhandItem().isEmpty();
        if (p.isSecondaryUseActive() && held) return;                       // as with any block: sneak to use the thing in the hand
        Hit h = look();
        if (h == null || !h.drawn) return;                                  // the block itself answers on its own
        boolean opens = h.piece.equals("launch_mount") || h.piece.equals("flame_deflector") || h.piece.equals("flight_console") || h.piece.equals(GANTRY);
        if (!opens && held) return;                                         // only tells what it is: never in the way of building
        if (h.piece.equals(GANTRY)) PacketDistributor.sendToServer(new net.indcomplex.space.crew.TripNet.Act(h.pos, "open"));
        else PacketDistributor.sendToServer(new SpaceNet.MountAct(h.pos, "use", new CompoundTag()));
        e.setSwingHand(true);
        e.setCanceled(true);
    }

    private static String line(Hit h) {
        return switch (h.piece) {
            case "launch_mount" -> {
                for (Vehicle v : SpaceClient.VEHICLES.values()) if (v.mountPos.equals(h.pos)) yield "Launch Mount: right-click for the rocket, its crew and the launch";
                yield "Launch Mount: right-click to build a rocket";
            }
            case "flight_console" -> "Flight Console: right-click for rockets, jobs and launches";
            case "flame_deflector" -> "Flame Deflector: right-click to test an engine";
            case GANTRY -> "Crew Gantry: right-click to board";
            case "landing_pad" -> "Landing Pad";
            case "tracking_dish" -> "Tracking Dish";
            case "propellant_tank" -> "Propellant Tank";
            case Big.TOWER, Big.ARM -> "Launch Tower";
            default -> "";
        };
    }

    private static void draw(GuiGraphics g, DeltaTracker t) {
        Minecraft mc = Minecraft.getInstance();
        if (looked == null || mc.options.hideGui || mc.screen != null) return;
        String s = line(looked);
        if (s.isEmpty()) return;
        int w = mc.font.width(s), x = (g.guiWidth() - w) / 2, y = g.guiHeight() / 2 + 14;
        g.fill(x - 4, y - 3, x + w + 4, y + 11, 0x90101418);
        g.drawString(mc.font, s, x, y, 0xFFFFFFFF, false);
    }

    @EventBusSubscriber(modid = "indcomplex", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Layer {
        private Layer() {}
        @SubscribeEvent public static void layers(RegisterGuiLayersEvent e) { e.registerAboveAll(net.indcomplex.core.Reg.id("space_look"), HullClient::draw); }
    }
}
