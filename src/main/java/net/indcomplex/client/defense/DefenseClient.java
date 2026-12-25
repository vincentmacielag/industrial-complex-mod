/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.defense;

import com.mojang.blaze3d.platform.InputConstants;
import net.indcomplex.IndComplex;
import net.indcomplex.client.machine.MachineModels;
import net.indcomplex.client.machine.MultiblockRenderer;
import net.indcomplex.core.Reg;
import net.indcomplex.defense.*;
import net.indcomplex.machine.MachineType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Client-side wiring for the defense module (mod-bus events + static state used by the packet handlers). */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class DefenseClient {
    private DefenseClient() {}

    public static final KeyMapping RELOAD = new KeyMapping("key.indcomplex.reload", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.indcomplex");
    static final Set<String> PERKS = new HashSet<>();
    static String gpsLabel = ""; static int gpsX, gpsZ; static boolean gpsValid;
    static float recover;   // pending recoil recovery in degrees

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            MachineModels.register(MachineType.MISSILE_LAUNCHER, new LauncherModel());
            MachineModels.register(MachineType.LAUNCH_PAD, new PadModel());
        });
    }

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent e) { e.register(RELOAD); }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(Defense.LAUNCHER_BE.get(), MultiblockRenderer::new);
        e.registerBlockEntityRenderer(Defense.PAD_BE.get(), DefenseRenderers.PadRenderer::new);
        e.registerBlockEntityRenderer(Defense.TARGET_BE.get(), PropModels::target);
        e.registerBlockEntityRenderer(Defense.CONSOLE_BE.get(), PropModels::console);
        e.registerBlockEntityRenderer(Defense.STAND_BE.get(), PropModels::stand);
        e.registerEntityRenderer(Defense.RPG_ROCKET.get(), DefenseRenderers.RpgRenderer::new);
        e.registerEntityRenderer(Defense.GRENADE.get(), net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
        e.registerEntityRenderer(Defense.MISSILE.get(), DefenseRenderers.MissileRenderer::new);
        e.registerEntityRenderer(Defense.ROCKET.get(), DefenseRenderers.RocketRenderer::new);
    }

    @SubscribeEvent
    public static void screens(RegisterMenuScreensEvent e) {
        e.register(Defense.LAUNCHER_MENU.get(), LauncherScreen::new);
        e.register(Defense.PAD_MENU.get(), PadScreen::new);
        e.register(Defense.STAND_MENU.get(), StandScreen::new);
    }

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent e) {
        e.registerAboveAll(Reg.id("gps_hud"), GpsHud::render);
    }

    // ------------------------------------------------------------------ packet handlers
    public static void onKick(DefNet.Kick k) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        mc.player.setXRot(mc.player.getXRot() - k.pitch());
        mc.player.setYRot(mc.player.getYRot() + k.yaw());
        recover += k.pitch() * 0.6f;
    }
    public static void onPerks(DefNet.PerkSync p) { PERKS.clear(); PERKS.addAll(p.perks()); }
    public static void onGps(DefNet.Gps g) { gpsLabel = g.label(); gpsX = g.x(); gpsZ = g.z(); gpsValid = g.valid(); }
    public static void onRecon(DefNet.ReconList l) { Minecraft.getInstance().setScreen(new ReconScreen(l.lines())); }
    public static boolean hasPerk(String p) { return PERKS.contains(p); }

    // ------------------------------------------------------------------ effects
    public static void launcherBlast(MissileLauncherBlockEntity be) {
        var level = be.getLevel();
        if (level == null) return;
        Vec3 c = DefMath.toWorld(be.getBlockPos(), be.facing(), MachineType.MISSILE_LAUNCHER, 24, 56, 12);
        double er = Math.toRadians(be.elev), yr = Math.toRadians(be.yaw);
        double dx = -Math.sin(yr) * Math.cos(er), dz = Math.cos(yr) * Math.cos(er), dy = Math.sin(er);
        var rnd = level.random;
        double gy = be.getBlockPos().getY() + 1.1;
        for (int i = 0; i < 10; i++) {   // booster blast along the ground: smoke ring rolling out
            double a = rnd.nextDouble() * Math.PI * 2, v = 0.25 + rnd.nextDouble() * 0.5;
            level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, c.x + Math.cos(a) * 1.5, gy, c.z + Math.sin(a) * 1.5, Math.cos(a) * v, 0.02 + rnd.nextDouble() * 0.05, Math.sin(a) * v);
            if (i % 2 == 0) level.addParticle(ParticleTypes.CLOUD, true, c.x + Math.cos(a), gy + 0.3, c.z + Math.sin(a), Math.cos(a) * v * 1.5, 0.04, Math.sin(a) * v * 1.5);
        }
        for (int i = 0; i < 6; i++) {    // plume below the tail
            double k = 0.5 + rnd.nextDouble() * 6;
            level.addParticle(ParticleTypes.FLAME, true, c.x - dx * k + rnd.nextGaussian() * 0.4, c.y - dy * k, c.z - dz * k + rnd.nextGaussian() * 0.4, -dx * 0.2, -0.05, -dz * 0.2);
            level.addParticle(ParticleTypes.LARGE_SMOKE, true, c.x - dx * k, Math.max(gy, c.y - dy * k), c.z - dz * k, rnd.nextGaussian() * 0.1, 0.05, rnd.nextGaussian() * 0.1);
        }
    }

    public static void padEffects(LaunchPadBlockEntity be) {
        var level = be.getLevel();
        if (level == null) return;
        Vec3 b = be.base();
        var rnd = level.random;
        float fl = be.flame(0);
        double gy = be.getBlockPos().getY() + 0.3;
        if (be.phase == LaunchPadBlockEntity.COUNTDOWN && fl > 0) {
            for (int i = 0; i < 8 + (int) (fl * 26); i++) {
                double a = rnd.nextDouble() * Math.PI * 2, v = 0.2 + rnd.nextDouble() * 0.7 * fl;
                level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, b.x + Math.cos(a) * 3.0, gy, b.z + Math.sin(a) * 3.0, Math.cos(a) * v, 0.02 + rnd.nextDouble() * 0.06, Math.sin(a) * v);
                if (i % 3 == 0) level.addParticle(ParticleTypes.CLOUD, true, b.x + Math.cos(a) * 2, gy + 0.3, b.z + Math.sin(a) * 2, Math.cos(a) * v * 1.6, 0.03, Math.sin(a) * v * 1.6);
            }
            for (int i = 0; i < 4; i++) level.addParticle(ParticleTypes.FLAME, true, b.x + rnd.nextGaussian() * 0.8, b.y - 1.0 - rnd.nextDouble() * 2, b.z + rnd.nextGaussian() * 0.8, 0, -0.2, 0);
        } else if (be.phase == LaunchPadBlockEntity.LAUNCHED && be.sinceLaunch < 160 && be.sinceLaunch % 2 == 0) {
            for (int i = 0; i < 3; i++) {
                double a = rnd.nextDouble() * Math.PI * 2;
                level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, b.x + Math.cos(a) * 4, gy, b.z + Math.sin(a) * 4, Math.cos(a) * 0.05, 0.08, Math.sin(a) * 0.05);
            }
        }
    }

    public static void standEffects(EngineStandBlockEntity be) {
        var level = be.getLevel();
        if (level == null || be.strength() < 0.03f) return;
        var rnd = level.random;
        float s = be.strength();
        Vec3 ex = DefMath.propToWorld(be.getBlockPos(), be.facing(), 8, 27, 34);
        Vec3 fw = DefMath.propToWorld(be.getBlockPos(), be.facing(), 8, 27, 35).subtract(ex);
        Vec3 f = fw.normalize();
        for (int i = 0; i < 3 + (int) (s * 8); i++) {
            double k = 0.3 + rnd.nextDouble() * 3.5;
            level.addParticle(ParticleTypes.FLAME, true, ex.x + f.x * k, ex.y + rnd.nextGaussian() * 0.15, ex.z + f.z * k, f.x * (0.5 + s), 0, f.z * (0.5 + s));
        }
        Vec3 trench = DefMath.propToWorld(be.getBlockPos(), be.facing(), 8, 6, 74);
        for (int i = 0; i < 2 + (int) (s * 7); i++) {
            double a = rnd.nextDouble() * Math.PI * 2, v = 0.15 + rnd.nextDouble() * 0.3 * s;
            level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, trench.x + rnd.nextGaussian() * 0.5, trench.y, trench.z + rnd.nextGaussian() * 0.5, Math.cos(a) * v, 0.05 + rnd.nextDouble() * 0.1, Math.sin(a) * v);
            if (i % 2 == 0) level.addParticle(ParticleTypes.CLOUD, true, trench.x, trench.y + 0.2, trench.z, Math.cos(a) * v * 1.5, 0.03, Math.sin(a) * v * 1.5);
        }
        // rumble: shake nearby players' view a touch
        var mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.distanceToSqr(ex.x, ex.y, ex.z) < 30 * 30 && be.clientTicks % 2 == 0) {
            float k = s * 0.35f * (float) (1 - Math.sqrt(mc.player.distanceToSqr(ex.x, ex.y, ex.z)) / 30.0);
            mc.player.setXRot(mc.player.getXRot() + (rnd.nextFloat() - .5f) * k);
            mc.player.setYRot(mc.player.getYRot() + (rnd.nextFloat() - .5f) * k);
        }
    }

    // ------------------------------------------------------------------ small gui helper used by both screens
    static void send(net.minecraft.network.protocol.common.custom.CustomPacketPayload p) { PacketDistributor.sendToServer(p); }
    static Component txt(String s) { return Component.literal(s); }
    static List<String> none() { return List.of(); }
}
