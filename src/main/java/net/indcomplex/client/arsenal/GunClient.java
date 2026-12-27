/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.arsenal;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.indcomplex.IndComplex;
import net.indcomplex.arsenal.ArsItems;
import net.indcomplex.arsenal.ArsNet;
import net.indcomplex.arsenal.Attach;
import net.indcomplex.arsenal.GunRackBlock;
import net.indcomplex.arsenal.GunsmithBenchBlock;
import net.indcomplex.defense.GunItem;
import net.indcomplex.defense.GunType;
import net.indcomplex.defense.RpgLauncherItem;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/** Client state + input + the custom two-handed first person gun rendering (aim down sights, recoil, reload animations, muzzle flash). */
@EventBusSubscriber(modid = IndComplex.MODID, value = Dist.CLIENT)
public final class GunClient {
    private GunClient() {}

    // ------------------------------------------------------------------ tunables (first person)
    static float FP_MUL = 0.40f;
    static final float[] HIP = {0.19f, -0.25f, -0.50f};
    static final float HIP_YAW = 4f;
    static final float ADS_DIST = 0.62f;
    static final float EYE_RELIEF = 0.30f;
    static final float[] SHOULDER_R = {0.34f, -0.98f, -0.02f}, SHOULDER_L = {-0.30f, -0.98f, -0.10f};
    static float ROLL_R = 0f, ROLL_L = 0f;

    // ------------------------------------------------------------------ state
    public static boolean forceAds;
    static float ads, adsO;
    static float kick, kickO;
    static int flashTicks; static float flashRoll;
    static int boltAge = 99, boltTotal = 6;
    static int reloadAge, reloadTotal;
    static int hitTicks; static boolean hitHead, hitKill;
    static boolean ejectPending, smokePending, lastSupp;
    static float spreadFx;
    static int fireRoll;

    // ------------------------------------------------------------------ queries
    static GunGeo.Geo geoOf(ItemStack s) {
        if (s.getItem() instanceof GunItem gi) return GunGeo.GEO.get(gi.gun.id);
        if (s.getItem() instanceof net.indcomplex.heavy.SamLauncherItem) return GunGeo.GEO.get("manpads");
        if (s.getItem() instanceof RpgLauncherItem) return GunGeo.GEO.get("rpg_launcher");
        return null;
    }
    public static boolean holdingGun(ItemStack s) { return geoOf(s) != null; }
    static GunType typeOf(ItemStack s) { return s.getItem() instanceof GunItem gi ? gi.gun : null; }

    /** Optical zoom of the held gun (>=1). */
    public static float zoomOf(ItemStack s) {
        GunGeo.Geo g = geoOf(s);
        if (g == null) return 1f;
        if (g.builtinZoom() > 1.01f && !g.rocket()) return g.builtinZoom();
        Attach a = Attach.of(s);
        if (g.opticOk() && !a.optic().isEmpty()) { GunGeo.Att o = GunGeo.ATT.get(a.optic()); if (o != null) return o.zoom(); }
        return 1f / g.adsFov() > 1f ? 1f / g.adsFov() : 1f;
    }
    static float ironEyeDy(String id) { return switch (id) { case "assault_rifle" -> 2.0f; default -> 0f; }; }
    public static boolean isScoped(ItemStack s) { GunGeo.Geo g = geoOf(s); if (g == null) return false; return zoomOf(s) >= 3.9f; }
    public static float adsAmount(float pt) { return smooth(Mth.lerp(pt, adsO, ads)); }
    public static boolean holding() { Minecraft mc = Minecraft.getInstance(); return mc.player != null && geoOf(mc.player.getMainHandItem()) != null; }
    static float smooth(float t) { t = Mth.clamp(t, 0, 1); return t * t * (3 - 2 * t); }
    static float ease(float r, float a, float b) { return smooth((r - a) / (b - a)); }

    public static boolean forceFire;
    static boolean physicalDown(KeyMapping km) {
        Minecraft mc = Minecraft.getInstance();
        long win = mc.getWindow().getWindow();
        InputConstants.Key k = km.getKey();
        if (k.getType() == InputConstants.Type.MOUSE) return GLFW.glfwGetMouseButton(win, k.getValue()) == GLFW.GLFW_PRESS;
        return InputConstants.isKeyDown(win, k.getValue());
    }

    @SubscribeEvent
    public static void clientCmds(net.neoforged.neoforge.client.event.RegisterClientCommandsEvent e) {
        e.getDispatcher().register(net.minecraft.commands.Commands.literal("arsc").then(net.minecraft.commands.Commands.literal("view")
            .then(net.minecraft.commands.Commands.argument("n", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 2)).executes(c -> {
                int n = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "n");
                Minecraft.getInstance().options.setCameraType(n == 0 ? net.minecraft.client.CameraType.FIRST_PERSON : n == 1 ? net.minecraft.client.CameraType.THIRD_PERSON_BACK : net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
                return 1;
            }))));
    }

    // ------------------------------------------------------------------ packets
    public static void onShot(ArsNet.Shot s) {
        if (s.kick() <= 0.0001f && s.gun() >= 0) { return; }   // dry fire: sound only
        kick = Mth.clamp(s.kick() / 3.2f, 0.35f, 2.4f);
        kickO = kick;
        lastSupp = s.flag();
        spreadFx = Math.min(1f, spreadFx + 0.6f);
        if (s.gun() < 0) { smokePending = true; return; }
        GunType t = GunType.values()[s.gun()];
        GunGeo.Geo g = GunGeo.GEO.get(t.id);
        if (!s.flag()) { flashTicks = 3; flashRoll = (fireRoll++ * 67 % 360); }
        int cyc = t.boltAction() ? 16 : t.pump() ? 12 : Math.max(3, Math.min(7, t.delay));
        boltAge = 0; boltTotal = cyc;
        if (!g.rocket() && !g.reload().equals("revolver")) ejectPending = true;
        smokePending = true;
    }
    public static void onReload(ArsNet.ReloadFx r) { reloadTotal = r.ticks(); reloadAge = 0; }
    public static void onHit(ArsNet.HitMark h) { hitTicks = 7; hitHead = h.head(); hitKill = h.kill(); }
    public static void openBench() { Minecraft.getInstance().setScreen(new BenchScreen()); }

    // ------------------------------------------------------------------ input
    @SubscribeEvent
    public static void onClick(InputEvent.InteractionKeyMappingTriggered e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        ItemStack st = mc.player.getMainHandItem();
        GunGeo.Geo g = geoOf(st);
        if (g == null || mc.player.getVehicle() instanceof net.indcomplex.vehicles.Fighter) return;   // 043 jets: a pilot fires the jet
        if (e.isAttack()) {
            e.setCanceled(true); e.setSwingHand(false);
            GunType t = typeOf(st);
            if (t == null || !t.auto) if (mc.screen == null) PacketDistributor.sendToServer(new ArsNet.Fire(adsAmount(1f) > 0.5f));
        } else if (e.isUseItem()) {
            boolean mine = false;
            if (mc.hitResult instanceof BlockHitResult bh && bh.getType() == HitResult.Type.BLOCK) {
                var b = mc.level.getBlockState(bh.getBlockPos()).getBlock();
                mine = b instanceof GunRackBlock || b instanceof GunsmithBenchBlock;
            }
            if (!mine) { e.setCanceled(true); e.setSwingHand(false); }
        }
    }

    private static boolean freedIrisR;

    /** Iris defaults "Reload Shaders" to bare R, colliding with gun reload; move it to F10 once so R reloads guns cleanly. */
    private static void freeIrisReloadKey(Minecraft mc) {
        if (freedIrisR || mc.options == null) return;
        freedIrisR = true;
        for (KeyMapping km : mc.options.keyMappings) {
            if (!km.getName().equals("iris.keybind.reload")) continue;
            InputConstants.Key k = km.getKey();
            if (k.getType() == InputConstants.Type.KEYSYM && k.getValue() == GLFW.GLFW_KEY_R
                    && km.getKeyModifier() == net.neoforged.neoforge.client.settings.KeyModifier.NONE) {
                km.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_F10));
                KeyMapping.resetMapping();
                mc.options.save();
            }
            break;
        }
    }

    @SubscribeEvent
    public static void tickPre(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        freeIrisReloadKey(mc);
        if (mc.player == null || !holding()) return;
        // stop vanilla from digging blocks while a gun is held; firing uses the click event / our own polling
        if (mc.options.keyAttack.isDown()) mc.options.keyAttack.setDown(false);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        adsO = ads; kickO = kick;
        if (p == null) { ads = 0; return; }
        ItemStack st = p.getMainHandItem();
        GunGeo.Geo g = geoOf(st);
        if (g == null || p.getVehicle() instanceof net.indcomplex.vehicles.Fighter) { ads = Math.max(0, ads - 0.25f); forceAdsReset(); kick = 0; flashTicks = 0; return; }
        boolean reloading = reloadTotal > 0 && reloadAge < reloadTotal;
        boolean want = mc.screen == null && !reloading && (forceAds || physicalDown(mc.options.keyUse));
        ads = Mth.clamp(ads + (want ? 0.2f : -0.2f), 0, 1);
        kick *= 0.74f; if (kick < 0.01f) kick = 0;
        spreadFx *= 0.9f;
        if (flashTicks > 0) flashTicks--;
        if (boltAge < boltTotal + 1) boltAge++;
        if (reloadTotal > 0) { reloadAge++; if (reloadAge > reloadTotal) { reloadTotal = 0; } }
        if (hitTicks > 0) hitTicks--;
        // full auto: poll the physical button
        GunType t = typeOf(st);
        if (t != null && t.auto && mc.screen == null && (physicalDown(mc.options.keyAttack) || forceFire) && !p.getCooldowns().isOnCooldown(st.getItem()))
            PacketDistributor.sendToServer(new ArsNet.Fire(ads > 0.5f));
    }
    private static void forceAdsReset() { if (!holding()) forceAds = false; }

    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov e) {
        if (!e.usedConfiguredFov()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        ItemStack st = mc.player.getMainHandItem();
        if (geoOf(st) == null) return;
        float t = adsAmount((float) e.getPartialTick());
        if (t <= 0.001f) return;
        float zoom = 1f + (zoomOf(st) - 1f) * t;
        double rad = Math.toRadians(e.getFOV());
        e.setFOV(Math.toDegrees(2 * Math.atan(Math.tan(rad / 2) / zoom)));
    }

    @SubscribeEvent
    public static void turn(CalculatePlayerTurnEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || geoOf(mc.player.getMainHandItem()) == null) return;
        float t = adsAmount(1f);
        if (t <= 0.01f) return;
        double zoom = 1 + (zoomOf(mc.player.getMainHandItem()) - 1) * t;
        double raw = e.getMouseSensitivity();
        double d0 = raw * 0.6 + 0.2;
        double d1 = d0 / Math.pow(zoom, 1.0 / 3.0);
        e.setMouseSensitivity((d1 - 0.2) / 0.6);
    }

    // ------------------------------------------------------------------ first person rendering
    private static Vector3f tf(PoseStack ps, float[] px) {
        Vector3f v = ps.last().pose().transformPosition(new Vector3f(px[0] / 16f, px[1] / 16f, px[2] / 16f));
        return baseInv.transformPosition(v);   // back into the frame the hand pose stack started in
    }
    private static final org.joml.Matrix4f baseInv = new org.joml.Matrix4f();
    private static float[] lerp3(float[] a, float[] b, float t) { return new float[]{Mth.lerp(t, a[0], b[0]), Mth.lerp(t, a[1], b[1]), Mth.lerp(t, a[2], b[2])}; }
    private static float[] add(float[] a, float x, float y, float z) { return new float[]{a[0] + x, a[1] + y, a[2] + z}; }

    /** reload animation state in gun space (px) */
    private static final class RL {
        float pitch, roll, yaw;
        float[] magOff = {0, 0, 0};
        boolean magVisible = true;
        float[] leftHand;           // gun px, null = default
        float boltPull;             // 0..1
        float lower;                // extra lowering of the gun (rocket)
    }

    static RL reloadPose(GunGeo.Geo g, Attach at, float r, float[] gripL) {
        RL o = new RL();
        float[] mp = g.magPt();
        switch (g.reload()) {
            case "revolver" -> {
                float a = ease(r, 0f, 0.15f) * (1 - ease(r, 0.88f, 1f));
                o.roll = -38 * a; o.pitch = 10 * a; o.yaw = 8 * a;
                float[] cyl = add(gripL, 1.4f, 2.4f, 0);
                float[] pocket = add(gripL, -12f, -22f, 6f);
                float[] h;
                if (r < 0.15f) h = lerp3(gripL, cyl, ease(r, 0.0f, 0.15f));
                else if (r < 0.40f) { h = lerp3(cyl, add(cyl, 0, -4, 0), ease(r, 0.25f, 0.4f)); h[1] += (float) Math.sin(r * 90) * 0.5f; }
                else if (r < 0.58f) h = lerp3(add(cyl, 0, -4, 0), pocket, ease(r, 0.40f, 0.58f));
                else if (r < 0.76f) h = lerp3(pocket, cyl, ease(r, 0.58f, 0.76f));
                else h = lerp3(cyl, gripL, ease(r, 0.76f, 0.95f));
                o.leftHand = h;
            }
            case "tube" -> {
                float a = ease(r, 0f, 0.12f) * (1 - ease(r, 0.92f, 1f));
                o.pitch = 24 * a; o.roll = -28 * a;
                float[] port = add(g.gripR(), 0.8f, -1.6f, -4.5f);
                float[] pocket = add(port, -10f, -16f, 8f);
                float[] h = gripL;
                float shell = 0;
                if (r < 0.10f) h = lerp3(gripL, pocket, ease(r, 0f, 0.10f));
                else if (r < 0.78f) {
                    float u = (r - 0.10f) / 0.68f * 3f;     // three shells
                    float f = u - (float) Math.floor(u);
                    h = f < 0.5f ? lerp3(pocket, port, ease(f, 0.05f, 0.5f)) : lerp3(port, pocket, ease(f, 0.5f, 0.95f));
                } else if (r < 0.90f) { h = lerp3(pocket, gripL, ease(r, 0.78f, 0.9f)); o.boltPull = (float) Math.sin(Math.PI * ease(r, 0.80f, 0.92f)); }
                else h = gripL;
                o.leftHand = h;
                if (r > 0.80f && r < 0.92f) o.boltPull = (float) Math.sin(Math.PI * ease(r, 0.80f, 0.92f));
            }
            case "rocket" -> {
                float a = ease(r, 0f, 0.2f) * (1 - ease(r, 0.85f, 1f));
                o.pitch = -10 * a; o.lower = 0.1f * a; o.roll = 10 * a;
                float[] front = add(g.muzzle(), 0, -1.0f, 7.0f);
                float[] pocket = add(gripL, -8, -22, 14);
                float[] h;
                if (r < 0.25f) h = lerp3(gripL, front, ease(r, 0f, 0.25f));
                else if (r < 0.50f) h = lerp3(front, pocket, ease(r, 0.25f, 0.5f));
                else if (r < 0.80f) h = lerp3(pocket, front, ease(r, 0.5f, 0.8f));
                else h = lerp3(front, gripL, ease(r, 0.8f, 0.95f));
                o.leftHand = h;
            }
            default -> {   // magazine guns
                float tilt = ease(r, 0f, 0.14f) * (1 - ease(r, 0.90f, 1f));
                o.pitch = 12 * tilt; o.roll = -20 * tilt; o.yaw = -5 * tilt;
                float[] hold = add(mp, 0, 1.0f, 0);
                float[] pocket = add(mp, -13f, -26f, 5f);
                if (r < 0.14f) { o.leftHand = lerp3(gripL, hold, ease(r, 0f, 0.14f)); }
                else if (r < 0.32f) {
                    float u = ease(r, 0.14f, 0.32f);
                    o.leftHand = hold;
                    if (u > 0.45f) {   // mag released: drops and swings away
                        float d = (u - 0.45f) / 0.55f;
                        o.magOff = new float[]{-d * 3, -d * d * 26, d * 2};
                        o.leftHand = lerp3(hold, add(hold, -3, -1, 0), d);
                        if (d > 0.95f) o.magVisible = false;
                    }
                } else if (r < 0.50f) { o.magVisible = false; o.leftHand = lerp3(add(hold, -3, -1, 0), pocket, ease(r, 0.32f, 0.5f)); }
                else if (r < 0.68f) {
                    float u = ease(r, 0.50f, 0.68f);
                    float[] rel = {pocket[0] - mp[0], pocket[1] - mp[1], pocket[2] - mp[2]};
                    o.magOff = new float[]{rel[0] * (1 - u), rel[1] * (1 - u), rel[2] * (1 - u)};
                    o.leftHand = add(hold, o.magOff[0], o.magOff[1], o.magOff[2]);
                } else if (r < 0.78f) {
                    float u = ease(r, 0.68f, 0.78f);
                    o.magOff = new float[]{0, -1.2f * (1 - u), 0};
                    o.leftHand = add(hold, o.magOff[0], o.magOff[1], o.magOff[2]);
                } else if (r < 0.92f) {
                    float u = (r - 0.78f) / 0.14f;
                    float[] bp = add(g.boltPt(), 0, 1.2f, 0);
                    float[] h = lerp3(hold, bp, ease(u, 0f, 0.35f));
                    if (u > 0.35f) { o.boltPull = (float) Math.sin(Math.PI * ((u - 0.35f) / 0.65f)); h = add(bp, 0, 0, g.boltTravel() * o.boltPull); }
                    if (u > 0.9f) h = lerp3(bp, gripL, ease(u, 0.9f, 1f));
                    o.leftHand = h;
                } else o.leftHand = lerp3(add(g.boltPt(), 0, 1.2f, 0), gripL, ease(r, 0.92f, 1f));
            }
        }
        return o;
    }

    static int dbg;
    private static void drawArm(PoseStack ps, MultiBufferSource buf, int light, AbstractClientPlayer pl, boolean right, Vector3f hand, float[] shoulder, float roll) {
        Vector3f s = new Vector3f(shoulder[0], shoulder[1], shoulder[2]);
        Vector3f dir = new Vector3f(hand).sub(s);
        if (dir.lengthSquared() < 1e-6f) return;
        dir.normalize();
        Vector3f o = new Vector3f(hand).fma(-0.625f, dir);
        ps.pushPose();
        ps.translate(o.x, o.y, o.z);
        ps.mulPose(new Quaternionf().rotationTo(0, 1, 0, dir.x, dir.y, dir.z));
        ps.mulPose(Axis.YP.rotationDegrees(roll));
        ps.scale(0.75f, 1f, 0.75f);
        ps.translate((right ? 6f : -6f) / 16f, -2f / 16f, 0);
        PlayerRenderer pr = (PlayerRenderer) Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(pl);
        if (right) pr.renderRightHand(ps, buf, light, pl); else pr.renderLeftHand(ps, buf, light, pl);
        ps.popPose();
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void renderHand(RenderHandEvent e) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer pl = mc.player;
        if (pl == null) return;
        ItemStack main = pl.getMainHandItem();
        GunGeo.Geo g = geoOf(main);
        if (g == null) return;
        e.setCanceled(true);
        if (e.getHand() != InteractionHand.MAIN_HAND) return;
        if (pl.isSpectator()) return;

        float pt = e.getPartialTick();
        PoseStack ps = e.getPoseStack();
        MultiBufferSource buf = e.getMultiBufferSource();
        int light = e.getPackedLight();
        Attach at = Attach.of(main);
        boolean rocket = g.rocket();
        GunGeo.Att optic = (!at.optic().isEmpty() && g.opticOk()) ? GunGeo.ATT.get(at.optic()) : null;
        float adsT = adsAmount(pt);
        float equip = e.getEquipProgress();
        float zoom = zoomOf(main);
        boolean scopedView = zoom >= 3.9f;
        if (scopedView && adsT > 0.9f) return;       // scope overlay covers the screen

        baseInv.set(ps.last().pose()).invert();
        // eye point (gun px): behind the sight, so the sight rear sits EYE_RELIEF in front of the camera
        float[] sight = {8, g.sightY() - 0.6f + ironEyeDy(g.id()), g.gripR()[2] - 1f};
        if (optic != null) sight = new float[]{8, g.optic()[1] + optic.center(), g.optic()[2] + optic.length() * 0.5f};
        if (rocket) sight = g.gripR();
        float[] gripL = g.gripL();
        if (at.under().equals("vertical_grip")) { GunGeo.Att u = GunGeo.ATT.get("vertical_grip"); gripL = add(g.under(), 0, u.handDy() + 1.2f, 0); }
        else if (at.under().equals("laser_module")) gripL = add(gripL, 0, 0, 0);

        // reload
        float rr = reloadTotal > 0 ? Mth.clamp((reloadAge + pt) / reloadTotal, 0, 1) : -1;
        RL rl = rr >= 0 ? reloadPose(g, at, rr, gripL) : null;

        float k = g.scale() * 16f * FP_MUL;
        GunSize.Size sz = GunSize.of(g.id());
        float kw = k * sz.fpWide(), kl = k * sz.fpLen();
        float kk = Mth.lerp(pt, kickO, kick);
        float t = (pl.tickCount + pt);
        float swayAmp = 1f - adsT * 0.85f;
        float swx = (float) Math.sin(t * 0.07) * 0.0025f * swayAmp, swy = (float) Math.cos(t * 0.09) * 0.002f * swayAmp;
        float rocketLower = rl != null ? rl.lower : 0;
        float adsX = rocket ? 0.30f : 0f, adsY = rocket ? -0.24f : 0f, adsDist = rocket ? 0.55f : EYE_RELIEF * sz.fpLen();   // a longer gun moves away from the eye by as much, so the stock stays out of the camera
        if (sz.low()) sight = g.gripR();
        float[] pv = lerp3(g.gripR(), sight, adsT);
        float kickBack = kk * 0.045f * g.flash() * (1 - 0.45f * adsT);
        float kickPitch = kk * (g.scale() > 0.045f ? 9f : 5.5f) * (1 - 0.4f * adsT);

        ps.pushPose();
        boolean shortGun = g.scale() >= 0.049f;
        float hx = shortGun ? 0.15f : g.rocket() ? 0.20f : 0.12f, hy = shortGun ? -0.27f : -0.25f, hz = shortGun ? -0.55f : -0.52f, hyaw = shortGun ? 15f : g.rocket() ? 6f : 11f;
        float ayaw = rocket ? 7f : 0f;
        if (sz.hip() != null) { hx = sz.hip()[0]; hy = sz.hip()[1]; hz = sz.hip()[2]; hyaw = sz.hip()[3]; }
        if (sz.low()) { adsX = sz.aim()[0]; adsY = sz.aim()[1]; adsDist = -sz.aim()[2]; ayaw = sz.aim()[3]; }
        ps.translate(Mth.lerp(adsT, hx, adsX) + swx, Mth.lerp(adsT, hy, adsY) + swy - equip * 0.75f - rocketLower, Mth.lerp(adsT, hz, -adsDist) + kickBack + equip * 0.15f);
        ps.mulPose(Axis.YP.rotationDegrees(Mth.lerp(adsT, hyaw, ayaw) + (rl != null ? rl.yaw : 0)));
        ps.mulPose(Axis.XP.rotationDegrees(kickPitch - equip * 35f + (rl != null ? rl.pitch : 0)));
        ps.mulPose(Axis.ZP.rotationDegrees((rl != null ? rl.roll : 0) + equip * 10f));
        ps.scale(kw, kw, kl);
        ps.translate(-pv[0] / 16f, -pv[1] / 16f, -pv[2] / 16f);

        // hand targets (camera space) – computed under the gun transform
        float[] lh = (rl != null && rl.leftHand != null) ? rl.leftHand : gripL;
        Vector3f handR = tf(ps, g.gripR());
        Vector3f handL = tf(ps, lh);

        // events needing world positions
        if (ejectPending || smokePending) spawnFx(mc, ps, g, at);

        // ---- the gun itself
        ItemRenderer ir = mc.getItemRenderer();
        VertexConsumer vc = buf.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));
        String id = g.id();
        ir.renderModelLists(GunModels.body(id, at), main, light, OverlayTexture.NO_OVERLAY, ps, vc);
        // moving bolt / pump
        float bp = 0;
        if (boltAge <= boltTotal) bp = (float) Math.sin(Math.PI * Mth.clamp((boltAge + pt) / boltTotal, 0, 1));
        if (g.boltAction()) bp = Math.min(1f, bp * 1.6f);
        if (rl != null) bp = Math.max(bp, rl.boltPull);
        if (g.boltTravel() > 0.01f) {
            ps.pushPose();
            ps.translate(0, 0, g.boltTravel() * bp / 16f);
            if (g.boltAction()) ps.mulPose(Axis.ZP.rotationDegrees(0));
            ir.renderModelLists(GunModels.bolt(id, at), main, light, OverlayTexture.NO_OVERLAY, ps, vc);
            ps.popPose();
        } else ir.renderModelLists(GunModels.bolt(id, at), main, light, OverlayTexture.NO_OVERLAY, ps, vc);
        // magazine
        if (g.hasMag() && (rl == null || rl.magVisible)) {
            ps.pushPose();
            if (rl != null) ps.translate(rl.magOff[0] / 16f, rl.magOff[1] / 16f, rl.magOff[2] / 16f);
            ir.renderModelLists(GunModels.mag(id, at), main, light, OverlayTexture.NO_OVERLAY, ps, vc);
            ps.popPose();
        }
        // attachments
        if (optic != null) renderAtt(ir, ps, vc, main, light, at.optic(), g.optic());
        if (!at.muzzle().isEmpty()) renderAtt(ir, ps, vc, main, light, at.muzzle(), g.muzzleMount());
        if (!at.under().isEmpty() && g.underOk()) renderAtt(ir, ps, vc, main, light, at.under(), g.under());
        // muzzle flash
        if (flashTicks > 0 && !lastSupp) {
            float[] mz = g.muzzle();
            float add = at.muzzle().equals("compensator") ? -3.5f : 0f;
            float fs = g.flash() * 0.34f * (flashTicks / 3f * 0.5f + 0.5f) / sz.fpWide();   // the flash itself does not grow: it would hide the crosshair
            ps.pushPose();
            ps.translate(mz[0] / 16f, mz[1] / 16f, (mz[2] - 1.2f + add) / 16f);
            ps.mulPose(Axis.ZP.rotationDegrees(flashRoll));
            ps.scale(fs, fs, fs);
            ps.translate(-0.5f, -0.5f, 0);
            VertexConsumer fv = buf.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));
            ir.renderModelLists(GunModels.part("item/gun/muzzle_flash"), main, 0xF000F0, OverlayTexture.NO_OVERLAY, ps, fv);
            ps.popPose();
        }
        ps.popPose();

        // ---- arms (camera space)
        drawArm(ps, buf, light, pl, true, handR, SHOULDER_R, ROLL_R);
        drawArm(ps, buf, light, pl, false, handL, SHOULDER_L, ROLL_L);
    }

    private static void renderAtt(ItemRenderer ir, PoseStack ps, VertexConsumer vc, ItemStack st, int light, String att, float[] mount) {
        ps.pushPose();
        ps.translate((mount[0] - 8) / 16f, (mount[1] - 8) / 16f, (mount[2] - 8) / 16f);
        ir.renderModelLists(GunModels.att(att), st, light, OverlayTexture.NO_OVERLAY, ps, vc);
        ps.popPose();
    }

    private static void spawnFx(Minecraft mc, PoseStack ps, GunGeo.Geo g, Attach at) {
        if (mc.level == null) return;
        var cam = mc.gameRenderer.getMainCamera();
        Vec3 cp = cam.getPosition();
        Quaternionf rot = cam.rotation();
        if (ejectPending) {
            Vector3f p = tf(ps, g.eject());
            rot.transform(p);
            boolean heavy = GunSize.of(g.id()).low();   // fast fire held low: casings drop away instead of flying up across the ammo counter
            Vector3f v = new Vector3f(0.09f + mc.level.random.nextFloat() * 0.04f, heavy ? -0.12f : 0.10f + mc.level.random.nextFloat() * 0.05f, 0.04f);
            rot.transform(v);
            mc.level.addParticle(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.GOLD_NUGGET)), cp.x + p.x, cp.y + p.y, cp.z + p.z, v.x, v.y, v.z);
            ejectPending = false;
        }
        if (smokePending) {
            float[] m = g.muzzle();
            Vector3f p = tf(ps, new float[]{m[0], m[1], m[2] - 2f});
            rot.transform(p);
            boolean low = GunSize.of(g.id()).low();   // held low, the muzzle is right under the crosshair and fires fast: thinner smoke that drifts off to the right
            Vector3f v = low ? rot.transform(new Vector3f(0.10f, -0.02f, -0.03f)) : new Vector3f(0, 0.004f, 0);
            if (!lastSupp) for (int i = 0; i < (low ? 1 : 2); i++) mc.level.addParticle(ParticleTypes.SMOKE, cp.x + p.x, cp.y + p.y, cp.z + p.z, v.x, v.y, v.z);
            smokePending = false;
        }
    }
}
