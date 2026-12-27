/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.naval;

import net.indcomplex.IndComplex;
import net.indcomplex.client.vehicles.VehicleClient;
import net.indcomplex.core.Reg;
import net.indcomplex.naval.FleetShip;
import net.indcomplex.naval.Naval;
import net.indcomplex.naval.ShipOps;
import net.indcomplex.naval.ShipOpsNet;
import net.indcomplex.naval.TargetDrone;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

public final class GunView {
    private GunView() {}
    private static final int[] ZOOM = {1, 4, 10};
    private static TargetDrone cam;       // only a place to look from, never in the world
    private static int zoom, wait; private static CameraType before = CameraType.FIRST_PERSON;
    private static Vec3 eye = Vec3.ZERO, eyeO = Vec3.ZERO; private static double fov = 70;
    public static boolean auto, trigger;

    public static boolean on() { return cam != null; }
    public static void start() {
        Minecraft mc = Minecraft.getInstance(); FleetShip s = StationScreen.ship();
        if (s == null || on()) return;
        FleetShip.sight = true;
        cam = Naval.TARGET_DRONE.get().create(mc.level);
        zoom = 0; wait = 6; eye = eyeO = s.gunEye(); before = mc.options.getCameraType(); mc.options.setCameraType(CameraType.FIRST_PERSON);
        CompoundTag t = target(); Vec3 at = t == null ? null : middle(t);
        if (at != null) look(mc, at); else { mc.player.setYRot(s.getYRot()); mc.player.setXRot(0); }
        place(1); mc.setCameraEntity(cam);
    }
    static void stop() {
        if (cam == null) return;
        FleetShip.sight = false;
        Minecraft mc = Minecraft.getInstance(); cam = null;
        if (mc.player != null) mc.setCameraEntity(mc.player);
        mc.options.setCameraType(before);
    }
    public static void zoom(int z) { zoom = Mth.clamp(z, 0, 2); }
    private static void look(Minecraft mc, Vec3 p) {
        Vec3 d = p.subtract(eye);
        mc.player.setYRot((float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG)); mc.player.setXRot((float) (-Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG));
    }
    private static void place(float pt) {
        Minecraft mc = Minecraft.getInstance(); Vec3 p = eyeO.lerp(eye, pt); double y = p.y - cam.getEyeHeight();
        cam.setPos(p.x, y, p.z); cam.xo = cam.xOld = p.x; cam.yo = cam.yOld = y; cam.zo = cam.zOld = p.z;
        cam.setYRot(mc.player.getYRot()); cam.yRotO = cam.getYRot(); cam.setXRot(mc.player.getXRot()); cam.xRotO = cam.getXRot();
    }
    private static CompoundTag target() { int t = StationScreen.st.getInt("target"); for (Tag c : StationScreen.st.getList("con", Tag.TAG_COMPOUND)) if (((CompoundTag) c).getInt("id") == t) return (CompoundTag) c; return null; }
    private static Vec3 middle(CompoundTag c) {
        Entity e = Minecraft.getInstance().level.getEntity(c.getInt("id"));
        double up = e instanceof net.indcomplex.naval.WarShip w ? w.cls().deck * 0.8 + 1 : e == null ? 2 : e instanceof net.indcomplex.naval.ShipBase ? 2 : e.getBbHeight() / 2;
        return (e == null ? new Vec3(c.getFloat("x"), c.getFloat("y"), c.getFloat("z")) : e.getPosition(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false))).add(0, up, 0);
    }
    private static Vec3 lead(CompoundTag c) { Vec3 m = middle(c); return m.add(new Vec3(c.getFloat("vx"), c.getFloat("vy"), c.getFloat("vz")).scale(m.distanceTo(eye) / ShipOps.SHELL)); }

    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent public static void layers(RegisterGuiLayersEvent e) { e.registerAboveAll(Reg.id("ship_station_hud"), GunView::hud); }
    }
    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameEvents {
        @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
            if (cam == null) return;
            Minecraft mc = Minecraft.getInstance(); FleetShip s = StationScreen.ship();
            if (s == null || mc.level == null || s.isRemoved()) { stop(); return; }
            eyeO = eye; eye = s.gunEye();
            if (mc.getCameraEntity() != cam) mc.setCameraEntity(cam);
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            if (auto && target() != null) look(mc, lead(target()));
            if (mc.player.tickCount % 2 == 0) StationScreen.send(ShipOpsNet.AIM, 0, 0, 0, 0, Mth.wrapDegrees(mc.player.getYRot()), mc.player.getXRot());
            if (wait > 0) wait--;
            else if (mc.screen == null && (mc.options.keyAttack.isDown() || trigger)) { wait = 3; StationScreen.send(ShipOpsNet.FIRE, 0); }
        }
        @SubscribeEvent public static void frame(RenderFrameEvent.Pre e) { if (cam != null && Minecraft.getInstance().player != null) place(e.getPartialTick().getGameTimeDeltaPartialTick(false)); }
        @SubscribeEvent(priority = EventPriority.LOWEST) public static void fov(ViewportEvent.ComputeFov e) {
            if (cam != null && e.usedConfiguredFov()) e.setFOV(2 * Math.atan(Math.tan(35 * Mth.DEG_TO_RAD) / ZOOM[zoom]) * Mth.RAD_TO_DEG);
            if (cam != null && e.usedConfiguredFov()) fov = e.getFOV();
        }
        @SubscribeEvent public static void turn(CalculatePlayerTurnEvent e) { if (cam != null) e.setMouseSensitivity(((e.getMouseSensitivity() * 0.6 + 0.2) / Math.cbrt(ZOOM[zoom]) - 0.2) / 0.6); }
        @SubscribeEvent public static void hand(RenderHandEvent e) { if (cam != null) e.setCanceled(true); }
        @SubscribeEvent public static void cross(RenderGuiLayerEvent.Pre e) { if (cam != null && (e.getName().equals(VanillaGuiLayers.CROSSHAIR) || e.getName().equals(VanillaGuiLayers.HOTBAR))) e.setCanceled(true); }
        @SubscribeEvent public static void wheel(InputEvent.MouseScrollingEvent e) { if (cam != null) { zoom(zoom + (int) Math.signum(e.getScrollDeltaY())); e.setCanceled(true); } }
        @SubscribeEvent(priority = EventPriority.HIGH) public static void click(InputEvent.InteractionKeyMappingTriggered e) {
            Minecraft mc = Minecraft.getInstance();
            if (cam != null) { if (e.isUseItem() && e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) zoom = (zoom + 1) % 3; e.setCanceled(true); e.setSwingHand(false); }
            else if (e.isUseItem() && StationScreen.ship() != null && mc.screen == null) { if (e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND) StationScreen.openSeat(); e.setCanceled(true); e.setSwingHand(false); }
        }
        @SubscribeEvent public static void keys(MovementInputUpdateEvent e) { if (cam != null) { if (e.getInput().shiftKeyDown) back(); e.getInput().shiftKeyDown = false; e.getInput().forwardImpulse = e.getInput().leftImpulse = 0; } }
        @SubscribeEvent public static void esc(ScreenEvent.Opening e) { if (cam != null && e.getNewScreen() instanceof PauseScreen) { e.setCanceled(true); back(); } }
        private static void back() { stop(); StationScreen.send(ShipOpsNet.OPEN, ShipOps.GUN, 1, 0, 0, 0, 0); }
    }

    private static void box(GuiGraphics g, String s, int cx, int y, int c) { var f = Minecraft.getInstance().font; int w = f.width(s); g.fill(cx - w / 2 - 4, y - 2, cx + w / 2 + 4, y + 10, 0x90000000); g.drawString(f, s, cx - w / 2, y, c, false); }
    private static void desk(GuiGraphics g, Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.player.isPassenger() || mc.player.isSpectator() || mc.options.hideGui || mc.screen != null) return;
        for (FleetShip s : mc.level.getEntitiesOfClass(FleetShip.class, mc.player.getBoundingBox().inflate(70))) {
            int at = s.sinking() ? -1 : -10 - s.looksAt(mc.player);
            if (at < 0 || at >= ShipOps.TABS) continue;
            box(g, ShipOps.TAB[at] + "   " + mc.options.keyUse.getTranslatedKeyMessage().getString() + ": sit down", g.guiWidth() / 2, g.guiHeight() / 2 + 16, 0xFFFFFFFF);
            return;
        }
    }
    private static void hud(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance(); FleetShip s = StationScreen.ship(); CompoundTag st = StationScreen.st;
        if (s == null) desk(g, mc);
        if (s == null || mc.options.hideGui || mc.screen != null || !StationScreen.fresh() || st.getInt("ship") != s.getId()) return;
        int cx = g.guiWidth() / 2, hd = StationScreen.heading(s.getYRot());
        String l = String.format(java.util.Locale.ROOT, "%s   %.1f blocks/s   %d %s   depth %s   hull %d%%", st.getBoolean("course") ? "Course" : ShipOps.ORDER[Mth.clamp(st.getInt("order") + 1, 0, 4)], st.getFloat("spd"), hd, StationScreen.compass(hd), StationScreen.depth(), (int) Math.ceil(100 * st.getFloat("hull") / Math.max(1, st.getFloat("max"))));
        box(g, l, cx, 6, 0xFFE0E6EA);
        int y = 20;
        if (st.getInt("fire") > 0) { box(g, "FIRE ABOARD", cx, y, 0xFFFF8040); y += 14; }
        if (st.getInt("inc") > 0) { box(g, "MISSILE INCOMING, " + st.getInt("eta") + " s" + (st.getInt("def") == ShipOps.OFF ? ", air defence is OFF" : ""), cx, y, 0xFFFF5A48); y += 14; }
        if (st.contains("ask")) box(g, "Shoot down " + st.getString("ask") + "? Press " + VehicleClient.MISSILE.getTranslatedKeyMessage().getString(), cx, y, 0xFFFFD060);
        int mine = st.getInt("mine");
        if (cam == null && mine > ShipOps.HELM && mine <= ShipOps.DEFENCE) box(g, "You are at " + ShipOps.TAB[mine] + ".   " + (st.getString("st0").isEmpty() ? mc.options.keyUp.getTranslatedKeyMessage().getString() + ": take the wheel" : st.getString("st0") + " has the wheel"), cx, g.guiHeight() - 112, 0xFFFFD060);
        if (cam == null) { box(g, mc.options.keyUse.getTranslatedKeyMessage().getString() + ": stations   " + mc.options.keyShift.getTranslatedKeyMessage().getString() + ": get up", cx, g.guiHeight() - 98, 0xFFB8C4D4); return; }
        // ---- the sight
        int cy = g.guiHeight() / 2, c = 0xE060FF90;
        g.fill(cx - 60, cy, cx - 6, cy + 1, c); g.fill(cx + 7, cy, cx + 61, cy + 1, c); g.fill(cx, cy + 7, cx + 1, cy + 50, c); g.fill(cx, cy - 26, cx + 1, cy - 6, c); g.fill(cx, cy, cx + 1, cy + 1, c);
        for (int i = 1; i <= 5; i++) { g.fill(cx - 10 * i - 5, cy - 2, cx - 10 * i - 4, cy + 3, c); g.fill(cx + 10 * i + 5, cy - 2, cx + 10 * i + 6, cy + 3, c); g.fill(cx - 2, cy + i * 9, cx + 3, cy + i * 9 + 1, c); }
        CompoundTag t = target();
        if (t != null) {
            int col = new int[]{0xFF5AA8FF, 0xFFE8D060, 0xFFFF5A48}[t.getByte("s")]; int[] p = screen(g, middle(t)), q = screen(g, lead(t));
            if (p != null) { int r = Mth.clamp((int) (900.0 * ZOOM[zoom] / Math.max(20, t.getInt("d"))), 8, 70); corner(g, p[0], p[1], r, col); String n = t.getString("n") + "  " + t.getInt("d"); g.drawString(mc.font, n, p[0] - mc.font.width(n) / 2, p[1] - r - 11, col); }
            if (q != null) for (int a = 0; a < 40; a++) { int x = q[0] + (int) Math.round(Math.cos(a * Math.PI / 20) * 6), yy = q[1] + (int) Math.round(Math.sin(a * Math.PI / 20) * 6); g.fill(x, yy, x + 1, yy + 1, 0xFFFFFFFF); }
        }
        int cd = st.getInt("guncd");
        String say = st.getInt("shells") <= 0 ? "NO SHELLS" : st.getBoolean("warn") ? "Read the warning on the Combat page first" : cd > 2 ? "LOADING" : st.getBoolean("gunok") ? "READY" : Math.abs(Mth.wrapDegrees(mc.player.getYRot() - s.getYRot())) > 148 ? "CANNOT TURN THERE" : "GUN TURNS";
        box(g, ZOOM[zoom] + "x   range " + (int) st.getDouble("range") + "   shells " + st.getInt("shells") + "   " + say, cx, g.guiHeight() - 40, say.equals("READY") ? 0xFF60FF90 : 0xFFFFD060);
        box(g, "Left click: fire   Right click: zoom   Sneak: back", cx, g.guiHeight() - 24, 0xFFB8C4D4);
    }
    private static void corner(GuiGraphics g, int x, int y, int r, int c) {
        int k = Math.max(3, r / 3);
        for (int a = -1; a <= 1; a += 2) for (int b = -1; b <= 1; b += 2) { int px = x + a * r, py = y + b * r; g.fill(Math.min(px, px - a * k), py, Math.max(px, px - a * k) + 1, py + 1, c); g.fill(px, Math.min(py, py - b * k), px + 1, Math.max(py, py - b * k) + 1, c); }
    }
    private static int[] screen(GuiGraphics g, Vec3 p) {
        Vec3 d = p.subtract(new Vec3(cam.getX(), cam.getEyeY(), cam.getZ())), f = Vec3.directionFromRotation(cam.getXRot(), cam.getYRot()), up = Vec3.directionFromRotation(cam.getXRot() - 90, cam.getYRot()), right = f.cross(up);
        double z = d.dot(f); if (z < 1) return null;
        double k = g.guiHeight() / 2.0 / Math.tan(fov / 2 * Mth.DEG_TO_RAD);
        double x = d.dot(right) / z * k, y = d.dot(up) / z * k;
        return Math.abs(x) > 2000 || Math.abs(y) > 2000 ? null : new int[]{g.guiWidth() / 2 + (int) Math.round(x), g.guiHeight() / 2 - (int) Math.round(y)};
    }
}
