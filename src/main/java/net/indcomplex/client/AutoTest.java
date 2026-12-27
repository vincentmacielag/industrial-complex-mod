/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client;

import net.indcomplex.IndComplex;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;

public final class AutoTest {
    private AutoTest() {}
    private static final Deque<String> STEPS = new ArrayDeque<>();
    private static boolean started, inWorld;
    private static int wait, worldWait, burstLeft, burstEvery, burstIdx, burstTimer;
    private static String burstName = "burst";
    private static final java.util.List<Object[]> HOLDS = new java.util.ArrayList<>();
    private static int turnLeft;
    private static float turnDy, turnDp;
    private static int traceLeft, traceN;
    private static int vtLeft, vtN, vtBack, vtJerk, vtBig; private static double vtMaxDiff, vtMaxStep, vtMaxJerk, vtMinY = 1e9, vtPrevStep, vtMaxDy; private static Object vtVeh;

    private static double trX, trY, trZ;
    private static int framesLeft; private static String framesLabel; private static long frameLast; private static boolean framesHooked;
    private static final java.util.ArrayList<Long> FRAMES = new java.util.ArrayList<>();
    private static void frame(net.neoforged.neoforge.client.event.RenderFrameEvent.Post e) {
        if (framesLeft <= 0) return;
        long now = System.nanoTime(); if (frameLast != 0) FRAMES.add(now - frameLast); frameLast = now;
    }
    private static void framesReport(Minecraft mc) {
        long[] f = FRAMES.stream().mapToLong(Long::longValue).sorted().toArray();
        var srv = mc.getSingleplayerServer();
        long[] t = srv == null ? new long[1] : srv.getTickTimesNanos().clone(); java.util.Arrays.sort(t);
        double mean = java.util.Arrays.stream(f).average().orElse(0) / 1e6;
        IndComplex.LOG.info("autotest: PERF {} fps={} frame_ms mean={} p95={} p99={} | tick_ms mean={} p95={} | frames={}", framesLabel, f2(mean > 0 ? 1000 / mean : 0), f2(mean),
                f2(f.length == 0 ? 0 : f[(int) (f.length * .95)] / 1e6), f2(f.length == 0 ? 0 : f[(int) (f.length * .99)] / 1e6),
                f2(java.util.Arrays.stream(t).average().orElse(0) / 1e6), f2(t[(int) (t.length * .95)] / 1e6), f.length);
    }
    private static String joinAddr;
    private static Path follow; private static int followRead, followPoll;
    private static int joinRetry, joinTries, condMin, condLeft, syncLeft; private static String syncName;

    public static void init() {
        String file = System.getProperty("indcomplex.autotest");
        if (file == null || file.isBlank()) return;
        try {
            for (String l : Files.readAllLines(Path.of(file))) { l = l.strip(); if (!l.isEmpty() && !l.startsWith("#")) STEPS.add(l); }
        } catch (Exception e) { IndComplex.LOG.error("autotest: cannot read {}", file, e); return; }
        IndComplex.LOG.info("autotest: {} steps", STEPS.size());
        NeoForge.EVENT_BUS.addListener(AutoTest::tick);
    }

    private static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (!started) {
            if (!(mc.screen instanceof TitleScreen)) return;
            String first = STEPS.peekFirst();
            if (first != null && first.startsWith("join ")) { STEPS.pollFirst(); joinAddr = first.substring(5).strip(); started = true; return; }
            if (first == null || !first.startsWith("world ")) { started = true; return; }
            STEPS.pollFirst();
            String[] a = first.split("\\s+");
            String name = a[1];
            boolean flat = a.length > 2 && a[2].equals("flat");
            boolean nationsMap = a.length > 2 && a[2].equals("nations");
            long seed = a.length > 3 ? Long.parseLong(a[3]) : 12345L;
            started = true;
            if (mc.getLevelSource().levelExists(name)) {
                IndComplex.LOG.info("autotest: opening world {}", name);
                mc.createWorldOpenFlows().openWorld(name, () -> IndComplex.LOG.error("autotest: open failed"));
            } else {
                IndComplex.LOG.info("autotest: creating world {} flat={}", name, flat);
                GameRules rules = new GameRules();
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                LevelSettings ls = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(name, ls, new WorldOptions(seed, true, false),
                        reg -> nationsMap ? reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(net.minecraft.resources.ResourceKey.create(Registries.WORLD_PRESET, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("indcomplex", "nations"))).value().createWorldDimensions()
                                : flat ? reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions()
                                : WorldPresets.createNormalWorldDimensions(reg), new TitleScreen());
            }
            return;
        }
        if (!inWorld) {
            if (joinAddr != null && mc.level == null) {   // (re)try every 15 s until the host has opened its world to LAN
                if (!(mc.screen instanceof net.minecraft.client.gui.screens.ConnectScreen) && joinRetry-- <= 0 && joinTries < 40) {
                    joinTries++; joinRetry = 300;
                    IndComplex.LOG.info("autotest: joining {} (try {})", joinAddr, joinTries);
                    net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new TitleScreen(), mc,
                            net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(joinAddr),
                            new net.minecraft.client.multiplayer.ServerData("autotest", joinAddr, net.minecraft.client.multiplayer.ServerData.Type.OTHER), false, null);
                }
                return;
            }
            // opening a saved world with the moon dimensions asks "experimental settings?" first: answer it, or the run sits there
            if (mc.level == null && mc.screen != null && worldWait % 100 == 0) {
                var w = widget(mc.screen, "know what");
                if (w == null) w = widget(mc.screen, "proceed");
                IndComplex.LOG.info("autotest: before the world: screen {} {}", mc.screen.getClass().getSimpleName(), widgets(mc.screen));
                if (w instanceof net.minecraft.client.gui.components.Button b) b.onPress();
            }
            if (mc.level == null) worldWait = (worldWait + 1) % 100;
            if (mc.level == null || mc.player == null || mc.screen != null) return;
            if (++worldWait < 60) return; // let chunks load
            inWorld = true;
        }
        for (var it = HOLDS.iterator(); it.hasNext(); ) {   // key holds run alongside wait/burst
            Object[] h = it.next(); net.minecraft.client.KeyMapping km = (net.minecraft.client.KeyMapping) h[0]; int left = (Integer) h[1];
            if (left <= 0) { km.setDown(false); it.remove(); } else { km.setDown(true); h[1] = left - 1; }
        }
        if (turnLeft > 0 && mc.player != null) { turnLeft--; mc.player.turn(turnDy / 0.15, turnDp / 0.15); }
        if (vtLeft > 0 && mc.player != null && mc.player.getVehicle() != null) {
            vtLeft--; var v = mc.player.getVehicle(); vtN++;
            double st = Math.hypot(v.getX() - v.xo, v.getZ() - v.zo), dy = v.getY() - v.yo; double hx = -Math.sin(Math.toRadians(v.getYRot())), hz = Math.cos(Math.toRadians(v.getYRot()));
            double fwd = (v.getX() - v.xo) * hx + (v.getZ() - v.zo) * hz;
            var srv = mc.getSingleplayerServer(); net.minecraft.world.entity.Entity sv = null;
            if (srv != null) for (var lv : srv.getAllLevels()) { sv = lv.getEntity(v.getId()); if (sv != null) break; }
            double diff = sv == null ? 0 : v.position().distanceTo(sv.position());
            vtMaxDiff = Math.max(vtMaxDiff, diff); vtMaxStep = Math.max(vtMaxStep, st); vtMinY = Math.min(vtMinY, v.getY()); vtMaxDy = Math.max(vtMaxDy, Math.abs(dy));
            double jerk = Math.abs(fwd - vtPrevStep); vtPrevStep = fwd; vtMaxJerk = Math.max(vtMaxJerk, jerk); if (jerk > 0.15) vtJerk++;
            if (fwd < -0.02) vtBack++;
            if (vtN % 20 == 0 || jerk > 0.15 || diff > 1.5) IndComplex.LOG.info("autotest: vtrace t={} pos=({}, {}, {}) fwdStep={} dy={} jerk={} clientVsServer={} grounded={}", vtN, f2(v.getX()), f2(v.getY()), f2(v.getZ()), f2(fwd), f2(dy), f2(jerk), f2(diff), v.onGround());
            if (vtLeft == 0) IndComplex.LOG.info("autotest: vtrace SUMMARY ticks={} maxStep={} maxDy={} minY={} maxJerk={} jerkTicks(>0.15)={} backwardTicks={} maxClientServerDiff={}", vtN, f2(vtMaxStep), f2(vtMaxDy), f2(vtMinY), f2(vtMaxJerk), vtJerk, vtBack, f2(vtMaxDiff));
        }
        if (traceLeft > 0 && mc.player != null) {
            traceLeft--; var p = mc.player; traceN++;
            double dy = p.getY() - trY, dxz = Math.hypot(p.getX() - trX, p.getZ() - trZ);
            if (traceN % 10 == 0 || Math.abs(dy) > 0.2 || dxz > 0.6) {
                var srv = mc.getSingleplayerServer(); var sp = srv == null ? null : srv.getPlayerList().getPlayer(p.getUUID());
                IndComplex.LOG.info("autotest: trace t={} pos=({}, {}, {}) dy={} dxz={} vel=({}, {}, {}) ground={} water={} noGrav={} pose={} hcol={} vcol={} server=({}, {}, {})", traceN,
                        f2(p.getX()), f2(p.getY()), f2(p.getZ()), f2(dy), f2(dxz), f2(p.getDeltaMovement().x), f2(p.getDeltaMovement().y), f2(p.getDeltaMovement().z),
                        p.onGround(), p.isInWater(), p.isNoGravity(), p.getPose(), p.horizontalCollision, p.verticalCollision,
                        sp == null ? "-" : f2(sp.getX()), sp == null ? "-" : f2(sp.getY()), sp == null ? "-" : f2(sp.getZ()));
            }
            trX = p.getX(); trY = p.getY(); trZ = p.getZ();
        }
        if (burstLeft > 0) {
            if (burstTimer-- <= 0) {
                burstTimer = burstEvery - 1;
                String n = String.format("%s_%03d.png", burstName, burstIdx++);
                Screenshot.grab(mc.gameDirectory, n, mc.getMainRenderTarget(), msg -> {});
                burstLeft--;
            }
            return;
        }
        if (wait > 0) { wait--; return; }
        if (framesLeft > 0) { if (--framesLeft == 0) framesReport(mc); return; }
        if (syncName != null) {
            java.io.File[] f = new java.io.File(System.getenv("INDC_SYNC")).listFiles((d, n) -> n.startsWith(syncName + "."));
            if (f != null && f.length >= 2) { IndComplex.LOG.info("autotest: sync {} met", syncName); syncName = null; }
            else if (--syncLeft <= 0) { IndComplex.LOG.warn("autotest: sync {} TIMED OUT", syncName); syncName = null; }
            else return;
        }
        if (condLeft > 0) {
            condLeft--;
            var srv = mc.getSingleplayerServer();
            int n = srv != null ? srv.getPlayerCount() : (mc.getConnection() != null ? mc.getConnection().getOnlinePlayers().size() : 0);
            if (condMin > 0 ? n >= condMin : n <= 1) { IndComplex.LOG.info("autotest: wait condition met, players={}", n); condLeft = 0; }
            else if (condLeft == 0) { IndComplex.LOG.warn("autotest: wait condition TIMED OUT, players={}", n); }
            else return;
        }
        String step = STEPS.pollFirst();
        if (step == null) {
            if (follow != null && followPoll++ % 5 == 0) {
                try {
                    if (Files.exists(follow)) {
                        var all = Files.readAllLines(follow);
                        for (; followRead < all.size(); followRead++) { String l = all.get(followRead).strip(); if (!l.isEmpty() && !l.startsWith("#")) STEPS.add(l); }
                    }
                } catch (java.io.IOException ignored) { }
            }
            return;
        }
        IndComplex.LOG.info("autotest: {}", step);
        String[] a = step.split("\\s+", 2);
        String arg = a.length > 1 ? a[1] : "";
        try {
            switch (a[0]) {
                case "wait" -> wait = Integer.parseInt(arg);
                case "pack" -> IndComplex.LOG.info("autotest: pack {} -> {}", arg, net.indcomplex.client.graphics.Packs.test(arg.trim()));   // pack photon|complementary|makeup|none : shader pack
                case "graphics" -> net.indcomplex.client.graphics.GraphicsClient.test(arg.trim());   // graphics page|notice
                case "follow" -> follow = Path.of(arg.trim());
                case "mine" -> IndComplex.LOG.info("autotest: mine {}", mc.screen instanceof net.indcomplex.client.minemgmt.MineScreen ms ? ms.test(arg.trim()) : "no mine page");
                case "frames" -> {
                    String[] p = arg.trim().split("\\s+");
                    if (!framesHooked) { framesHooked = true; NeoForge.EVENT_BUS.addListener(AutoTest::frame); }
                    mc.options.enableVsync().set(false); mc.options.framerateLimit().set(260);
                    FRAMES.clear(); frameLast = 0; framesLabel = p.length > 1 ? p[1] : ""; framesLeft = Integer.parseInt(p[0]);
                }
                case "cmd" -> { if (mc.player != null) mc.player.connection.sendCommand(arg.startsWith("/") ? arg.substring(1) : arg); }
                case "tp" -> { if (mc.player != null) mc.player.connection.sendCommand("tp @s " + arg); }
                case "camon" -> {
                    String[] c = arg.split("\\s+");
                    net.minecraft.world.entity.Entity t = find(mc, c[0]);
                    if (t == null || mc.player == null) IndComplex.LOG.warn("autotest: camon: no entity matching {}", c[0]);
                    else {
                        double dist = Double.parseDouble(c[1]); float yaw = Float.parseFloat(c[2]), pitch = Float.parseFloat(c[3]);
                        double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
                        double lx = -Math.sin(yr) * Math.cos(pr), ly = -Math.sin(pr), lz = Math.cos(yr) * Math.cos(pr);
                        double ex = t.getX() - lx * dist, ey = t.getY() + t.getBbHeight() / 2 - ly * dist, ez = t.getZ() - lz * dist;
                        IndComplex.LOG.info("autotest: camon {} -> {} at {}", c[0], t.getName().getString(), t.blockPosition().toShortString());
                        if (mc.player.isSpectator()) mc.player.moveTo(ex, ey - mc.player.getEyeHeight(), ez, yaw, pitch);
                        else mc.player.connection.sendCommand(String.format(java.util.Locale.ROOT, "tp @s %.3f %.3f %.3f %.1f %.1f", ex, ey - mc.player.getEyeHeight(), ez, yaw, pitch));
                    }
                }
                case "cam" -> { // cam TX TY TZ DIST YAW PITCH : eye placed DIST blocks from the target, looking at it (yaw/pitch = view direction)
                    String[] c = arg.split("\\s+");
                    double tx = Double.parseDouble(c[0]), ty = Double.parseDouble(c[1]), tz = Double.parseDouble(c[2]), dist = Double.parseDouble(c[3]);
                    float yaw = Float.parseFloat(c[4]), pitch = Float.parseFloat(c[5]);
                    double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
                    double lx = -Math.sin(yr) * Math.cos(pr), ly = -Math.sin(pr), lz = Math.cos(yr) * Math.cos(pr);
                    double ex = tx - lx * dist, ey = ty - ly * dist, ez = tz - lz * dist;
                    double eye = mc.player != null ? mc.player.getEyeHeight() : 1.62;
                    if (mc.player != null && mc.player.isSpectator()) mc.player.moveTo(ex, ey - eye, ez, yaw, pitch);
                    else if (mc.player != null) mc.player.connection.sendCommand(String.format(java.util.Locale.ROOT, "tp @s %.3f %.3f %.3f %.1f %.1f", ex, ey - eye, ez, yaw, pitch));
                }
                case "flyto" -> { // flyto TICK|EVENT [OFFSET] : sprint the game to that moment of the first running flight
                    String[] c = arg.trim().split("\\s+");
                    for (net.indcomplex.space.Flight fl : net.indcomplex.client.space.SpaceClient.FLIGHTS.values()) {
                        int to = c[0].matches("-?\\d+") ? Integer.parseInt(c[0]) : Integer.MIN_VALUE;
                        for (var ev : net.indcomplex.space.Profiles.get(fl.profile).events(fl)) if (ev.name().equals(c[0])) { to = ev.tick(); break; }
                        if (c.length > 1) to += Integer.parseInt(c[1]);
                        double now = net.indcomplex.client.space.SpaceClient.time(fl, 0);
                        if (mc.player != null && to > now) mc.player.connection.sendCommand("tick sprint " + (int) (to - now));
                        IndComplex.LOG.info("autotest: flyto {} = {} from {}", arg, to, (int) now);
                        break;
                    }
                }
                case "camfly" -> { // camfly BODY UP DIST YAW PITCH : like cam, aimed UP blocks above that body of the first running flight
                    String[] c = arg.split("\\s+");
                    for (net.indcomplex.space.Flight fl : net.indcomplex.client.space.SpaceClient.FLIGHTS.values()) {
                        double now = net.indcomplex.client.space.SpaceClient.time(fl, 0);
                        net.indcomplex.space.Pose at = net.indcomplex.space.Profiles.get(fl.profile).poseAt(fl, Integer.parseInt(c[0]), now);
                        double dist = Double.parseDouble(c[2]), up = c[1].equals("sat") ? 12.2 : Double.parseDouble(c[1]);
                        if (c[1].equals("sat")) for (var ev : net.indcomplex.space.Profiles.get(fl.profile).events(fl)) if (ev.name().equals("deploy")) up += Math.max(0, now - ev.tick()) / 20 * 9 / 16;   // UP = sat: the satellite, also once it is loose
                        double yb = Math.toRadians(-at.yaw()), pb = c.length > 5 ? Math.toRadians(at.pitch()) : 0, side = Math.sin(pb) * up;   // 043: a sixth word = UP goes along the body, however it lies
                        float yaw = Float.parseFloat(c[3]), pitch = Float.parseFloat(c[4]);
                        double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch), eye = mc.player.getEyeHeight();
                        mc.player.moveTo(at.x() + Math.sin(yb) * side + Math.sin(yr) * Math.cos(pr) * dist, at.y() + Math.cos(pb) * up + Math.sin(pr) * dist - eye,
                                at.z() + Math.cos(yb) * side - Math.cos(yr) * Math.cos(pr) * dist, yaw, pitch);
                        IndComplex.LOG.info("autotest: camfly {} t={} at {},{},{} visible={} lit={} legs={} fins={} flaps={}", c[0], (int) now,
                                (int) at.x(), (int) at.y(), (int) at.z(), at.visible(), at.lit(), at.legs(), at.gridFins(), at.flaps());
                        break;
                    }
                }
                case "guide" -> mc.setScreen(net.indcomplex.client.guide.GuideScreen.make(arg.trim()));   // 043: guide PAGE KEY (topic:...)
                case "guiscale" -> { mc.options.guiScale().set(Integer.parseInt(arg.trim())); mc.resizeDisplay(); }
                case "fov" -> mc.options.fov().set(Integer.parseInt(arg.trim()));
                case "tipdump" -> {
                    for (String id : arg.trim().split("\\s+")) {
                        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id));
                        var lines = new net.minecraft.world.item.ItemStack(item).getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(mc.level), mc.player, net.minecraft.world.item.TooltipFlag.NORMAL);
                        StringBuilder sb = new StringBuilder();
                        for (var c : lines) sb.append(c.getString()).append(" | ");
                        IndComplex.LOG.info("autotest: tip {} => {}", id, sb);
                    }
                }
                case "inv" -> { if (mc.player != null) mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)); }
                case "camtype" -> mc.options.setCameraType(switch (arg.trim()) { case "back" -> net.minecraft.client.CameraType.THIRD_PERSON_BACK; case "front" -> net.minecraft.client.CameraType.THIRD_PERSON_FRONT; default -> net.minecraft.client.CameraType.FIRST_PERSON; });
                case "vcam" -> {
                    var v = mc.player == null ? null : mc.player.getVehicle();
                    if (v == null) {
                        IndComplex.LOG.info("autotest: vcam: not riding; player at {} {} {}", String.format("%.2f", mc.player.getX()), String.format("%.2f", mc.player.getY()), String.format("%.2f", mc.player.getZ()));
                        for (var ve : mc.level.getEntitiesOfClass(net.indcomplex.vehicles.VehicleBase.class, mc.player.getBoundingBox().inflate(30)))
                            IndComplex.LOG.info("autotest: vcam near {} id {} at {} {} {} passengers {}", ve.getType().getDescriptionId(), ve.getId(), String.format("%.2f", ve.getX()), String.format("%.2f", ve.getY()), String.format("%.2f", ve.getZ()), ve.getPassengers().size());
                    }
                    else IndComplex.LOG.info("autotest: vcam {} veh=({}, {}, {}) yaw {} eyeRel=({}, {}, {}) cam={} firstRider={} seats={}", v.getType().getDescriptionId(), String.format("%.2f", v.getX()), String.format("%.2f", v.getY()), String.format("%.2f", v.getZ()), String.format("%.0f", v.getYRot()),
                        String.format("%.2f", mc.player.getEyePosition().x - v.getX()), String.format("%.2f", mc.player.getEyePosition().y - v.getY()), String.format("%.2f", mc.player.getEyePosition().z - v.getZ()), mc.options.getCameraType(), net.indcomplex.client.vehicles.RideCamera.firstPersonRider(v), v.getPassengers().size());
                }
                case "fire" -> net.indcomplex.client.arsenal.GunClient.forceFire = arg.trim().equals("on");
                case "hud" -> mc.options.hideGui = arg.equals("off");
                case "aimforce" -> net.indcomplex.client.arsenal.NpcGunPose.forceAim = arg.trim().equals("on");
                case "win" -> { String[] wh = arg.trim().split("\\s+"); mc.getWindow().setWindowed(Integer.parseInt(wh[0]), Integer.parseInt(wh[1])); }   // win W H : window size in pixels
                case "audit" -> { if (mc.screen instanceof net.indcomplex.client.news.TabletScreen ts) IndComplex.LOG.info("autotest: tablet {}x{}: {} apps, unreachable {}", ts.width, ts.height, ts.appCount(), ts.auditHome()); }
                case "gui" -> { mc.options.guiScale().set(Integer.parseInt(arg.trim())); mc.resizeDisplay(); }
                case "close" -> mc.setScreen(null);
                case "shot" -> Screenshot.grab(mc.gameDirectory, arg + ".png", mc.getMainRenderTarget(),
                        msg -> IndComplex.LOG.info("autotest: shot {} -> {}", arg, msg.getString()));
                case "burst" -> { // burst NAME COUNT EVERY  (frames NAME_000.png...)
                    String[] b = arg.split("\\s+");
                    burstName = b[0]; burstLeft = Integer.parseInt(b[1]); burstEvery = Integer.parseInt(b[2]); burstIdx = 0; burstTimer = 0;
                }
                case "use" -> {
                    if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult bh && bh.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && mc.gameMode != null && mc.level != null)
                        IndComplex.LOG.info("autotest: use {} at {} -> {}", net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(bh.getBlockPos()).getBlock()), bh.getBlockPos().toShortString(), mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, bh));
                    else IndComplex.LOG.warn("autotest: use: not aimed at a block ({})", mc.hitResult == null ? "null" : mc.hitResult.getType());
                }
                case "look" -> {
                    String on = mc.hitResult == null ? "null" : mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult bh && bh.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && mc.level != null
                            ? net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(bh.getBlockPos()).getBlock()) + " at " + bh.getBlockPos().toShortString()
                            : mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult eh ? "entity " + eh.getEntity().getName().getString() : mc.hitResult.getType().toString();
                    if (mc.player != null) IndComplex.LOG.info("autotest: look pos {} yaw {} pitch {} -> {}", mc.player.position(), (int) mc.player.getYRot(), (int) mc.player.getXRot(), on);
                }
                case "press" -> { // press KEY TICKS : hold forward/back/left/right/jump/sneak/sprint/attack/use (or a key mapping name) for TICKS; non-blocking
                    String[] p = arg.split("\\s+");
                    net.minecraft.client.KeyMapping km = key(mc, p[0]);
                    if (km == null) IndComplex.LOG.warn("autotest: unknown key {}", p[0]);
                    else { net.minecraft.client.KeyMapping.click(km.getKey()); km.setDown(true); HOLDS.add(new Object[]{km, p.length > 1 ? Integer.parseInt(p[1]) : 1}); }
                }
                case "turn" -> { // turn DYAW DPITCH TICKS : mouse-like view turn spread over TICKS; non-blocking
                    String[] p = arg.split("\\s+");
                    turnLeft = Math.max(1, Integer.parseInt(p[2])); turnDy = Float.parseFloat(p[0]) / turnLeft; turnDp = Float.parseFloat(p[1]) / turnLeft;
                }
                case "near" -> { // near TEXT [DIST] : tp DIST (2.5) blocks from the nearest entity whose type id or name contains TEXT ('_' = space), facing it
                    String[] p = arg.split("\\s+");
                    net.minecraft.world.entity.Entity t = find(mc, p[0]);
                    if (t == null || mc.player == null) IndComplex.LOG.warn("autotest: near: no entity matching {}", p[0]);
                    else {
                        double d = p.length > 1 ? Double.parseDouble(p[1]) : 2.5;
                        net.minecraft.world.phys.Vec3 dir = mc.player.position().subtract(t.position()).multiply(1, 0, 1);
                        dir = dir.lengthSqr() < 1e-4 ? new net.minecraft.world.phys.Vec3(0, 0, 1) : dir.normalize();
                        double x = t.getX() + dir.x * d, z = t.getZ() + dir.z * d, y = t.getY();
                        double dx = t.getX() - x, dz = t.getZ() - z, dy = t.getEyeY() - (y + mc.player.getEyeHeight());
                        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz)), pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
                        IndComplex.LOG.info("autotest: near {} -> {} at {}", p[0], t.getName().getString(), t.blockPosition());
                        mc.player.connection.sendCommand(String.format(java.util.Locale.ROOT, "tp @s %.2f %.2f %.2f %.1f %.1f", x, y, z, yaw, pitch));
                    }
                }
                case "useent", "hitent" -> { // right-click / attack the nearest entity matching TEXT (no TEXT = the one under the crosshair)
                    net.minecraft.world.entity.Entity t = arg.isBlank() ? (mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult eh ? eh.getEntity() : null) : find(mc, arg.trim());
                    if (t == null || mc.gameMode == null || mc.player == null) IndComplex.LOG.warn("autotest: {}: no entity matching '{}'", a[0], arg);
                    else if (a[0].equals("useent")) {
                        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
                        var r = mc.gameMode.interactAt(mc.player, t, new net.minecraft.world.phys.EntityHitResult(t, t.position().add(0, t.getBbHeight() / 2, 0)), hand);
                        if (!r.consumesAction()) r = mc.gameMode.interact(mc.player, t, hand);
                        IndComplex.LOG.info("autotest: useent {} -> {}", t.getName().getString(), r);
                    }
                    else { mc.gameMode.attack(mc.player, t); mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND); }
                }
                case "scrollat" -> { String[] sa = arg.trim().split("\\s+"); for (int k = 0; mc.screen != null && k < Integer.parseInt(sa[2]); k++) mc.screen.mouseScrolled(Double.parseDouble(sa[0]), Double.parseDouble(sa[1]), 0, -1); }   // scrollat X Y N : wheel down N ticks at a GUI-scaled spot
                case "scroll" -> { if (mc.screen != null) { double w = mc.getWindow().getGuiScaledWidth() / 2.0, h = mc.getWindow().getGuiScaledHeight() / 2.0; for (int k = 0; k < Integer.parseInt(arg.trim()); k++) mc.screen.mouseScrolled(w - 60, h - 40, 0, -1); } }   // scroll N : wheel down N ticks over the job list
                case "useitem" -> { if (mc.gameMode != null && mc.player != null) IndComplex.LOG.info("autotest: useitem -> {}", mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND)); }
                case "tablet" -> { if (arg.equals("show")) net.indcomplex.client.news.TabletApps.home(); else if (arg.startsWith("open:")) { var ap = net.indcomplex.client.news.TabletApps.get(arg.substring(5).trim()); if (ap != null) ap.open().run(); else IndComplex.LOG.warn("autotest: no app {}", arg); } else if (mc.screen instanceof net.indcomplex.client.news.TabletScreen ts) ts.goTo(arg.trim()); }
                case "shop" -> {
                    String[] shp = arg.trim().split("\\s+", 2);
                    if (shp[0].equals("open")) net.indcomplex.client.shop.ShopScreen.open(net.indcomplex.client.shop.ShopScreen.Tab.valueOf((shp.length > 1 ? shp[1] : "machines").toUpperCase()), true);
                    else if (mc.screen instanceof net.indcomplex.client.shop.ShopScreen ss) IndComplex.LOG.info("autotest: shop {}", shp[0].equals("debug") ? ss.debug() : ss.press(shp.length > 1 ? shp[1] : shp[0]));
                    else IndComplex.LOG.info("autotest: shop screen not open");
                }
                case "econ" -> { if (mc.screen instanceof net.indcomplex.client.economy.EconScreen es) IndComplex.LOG.info("autotest: econ {} {}", arg, (arg.startsWith("from ") ? es.pickFrom(arg.substring(5).trim()) + " " : arg.startsWith("pick") ? es.pick(arg.equals("pickquick")) + " " : arg.equals("clickbid") ? es.clickBid() + " " : "") + es.debug()); else IndComplex.LOG.warn("autotest: econ {}: no market screen", arg); }
                case "mscreen" -> IndComplex.LOG.info("autotest: mscreen {} -> {}", arg, mc.screen instanceof net.indcomplex.client.machine.MachineScreen ms ? ms.test(arg) : "no machine screen");
                case "screen" -> IndComplex.LOG.info("autotest: screen {} widgets {}", mc.screen == null ? "none" : mc.screen.getClass().getName(), widgets(mc.screen));
                case "click" -> { // click TEXT : press the widget whose label contains TEXT ('_' = space) in the open screen
                    if (mc.screen instanceof net.indcomplex.client.economy.EconScreen es && es.press(arg.trim())) { IndComplex.LOG.info("autotest: pressed {}", arg.trim()); break; }
                    if (mc.screen instanceof net.indcomplex.client.plants.MenuScreen ms && ms.press(arg.trim().replace('_', ' '))) { IndComplex.LOG.info("autotest: pressed {}", arg.trim()); break; }
                    if (mc.screen instanceof net.indcomplex.client.space.screen.ConsoleScreen co && co.press(arg.trim().replace('_', ' '))) { IndComplex.LOG.info("autotest: tab {}", arg.trim()); break; }
                    if (mc.screen instanceof net.indcomplex.client.space.screen.MountScreen mo && mo.press(arg.trim().replace('_', ' '))) { IndComplex.LOG.info("autotest: pressed {}", arg.trim()); break; }
                    if (mc.screen instanceof net.indcomplex.client.milbase.BaseScreen bs && bs.press(arg.trim().replace('_', ' '))) { IndComplex.LOG.info("autotest: pressed {}", arg.trim()); break; }
                    if (mc.screen instanceof net.indcomplex.client.command.CommandScreen ks && ks.press(arg.trim())) { IndComplex.LOG.info("autotest: pressed {}", arg.trim()); break; }
                    if (mc.screen instanceof net.indcomplex.client.computer.ComputerScreen cs && cs.press(arg.trim())) { IndComplex.LOG.info("autotest: pressed {}", arg.trim()); break; }
                    if (mc.screen instanceof net.indcomplex.client.mill.MillScreen ml && ml.press(arg.trim().replace('_', ' '))) { IndComplex.LOG.info("autotest: pressed {}", arg.trim()); break; }
                    net.minecraft.client.gui.components.AbstractWidget w = widget(mc.screen, arg.trim());
                    if (w == null) IndComplex.LOG.warn("autotest: click: no widget '{}' in {}; widgets {}", arg, mc.screen == null ? "none" : mc.screen.getClass().getSimpleName(), widgets(mc.screen));
                    else { double k = mc.screen instanceof net.indcomplex.client.news.FitScreen fs ? fs.sc : 1, cx = (w.getX() + w.getWidth() / 2.0) * k, cy = (w.getY() + w.getHeight() / 2.0) * k; mc.screen.mouseClicked(cx, cy, 0); mc.screen.mouseReleased(cx, cy, 0); IndComplex.LOG.info("autotest: clicked '{}'", w.getMessage().getString()); }
                }
                case "slot" -> { if (mc.player != null && mc.gameMode != null) mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId, Integer.parseInt(arg.trim()), 0, net.minecraft.world.inventory.ClickType.PICKUP, mc.player); }   // 043: click a slot of the open chest screen
                case "shopfleet" -> { if (mc.screen instanceof net.indcomplex.client.naval.FleetScreen fs) fs.press(Integer.parseInt(arg.trim())); }   // 043
                case "station" -> IndComplex.LOG.info("autotest: station {} {}", arg, mc.screen instanceof net.indcomplex.client.naval.StationScreen ss && ss.press(arg.trim()));   // 043: station WORDS : presses that button
                case "gunview" -> { String[] p = arg.trim().split("\\s+"); net.indcomplex.client.naval.GunView.zoom(Integer.parseInt(p[0])); net.indcomplex.client.naval.GunView.auto = p[1].equals("on"); net.indcomplex.client.naval.GunView.trigger = p[2].equals("on"); }   // 043: gunview ZOOM(0-2) AIM(on|off) FIRE(on|off)
                case "clickxy" -> { // clickxy X Y : left-click at GUI-scaled coordinates in the open screen
                    String[] p = arg.split("\\s+"); double x = Double.parseDouble(p[0]), y = Double.parseDouble(p[1]);
                    if (mc.screen != null) { mc.screen.mouseClicked(x, y, 0); mc.screen.mouseReleased(x, y, 0); }
                }
                case "drag" -> { // drag X1 Y1 X2 Y2 : left button down, move there in 8 steps, let go (GUI-scaled coordinates)
                    String[] p = arg.trim().split("\\s+"); double x1 = Double.parseDouble(p[0]), y1 = Double.parseDouble(p[1]), dx = (Double.parseDouble(p[2]) - x1) / 8, dy = (Double.parseDouble(p[3]) - y1) / 8;
                    if (mc.screen != null) { mc.screen.mouseClicked(x1, y1, 0); for (int k = 1; k <= 8 && mc.screen != null; k++) mc.screen.mouseDragged(x1 + k * dx, y1 + k * dy, 0, dx, dy); if (mc.screen != null) mc.screen.mouseReleased(x1 + 8 * dx, y1 + 8 * dy, 0); }
                    IndComplex.LOG.info("autotest: drag {} -> screen {}", arg, mc.screen == null ? "none" : mc.screen.getClass().getSimpleName());
                }
                case "type" -> { if (mc.screen != null) for (char ch : arg.toCharArray()) mc.screen.charTyped(ch, 0); }
                case "key" -> { // key escape|enter|tab|backspace|up|down|left|right : key press in the open screen
                    int code = switch (arg.trim()) { case "escape" -> 256; case "enter" -> 257; case "tab" -> 258; case "backspace" -> 259; case "right" -> 262; case "left" -> 263; case "down" -> 264; case "up" -> 265; default -> -1; };
                    if (mc.screen != null && code > 0) mc.screen.keyPressed(code, 0, 0);
                }
                case "bind" -> net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(Integer.parseInt(arg.trim())));   // bind 77 = press M
                case "vtrace" -> { vtLeft = Integer.parseInt(arg.trim()); vtN = vtBack = vtJerk = 0; vtMaxDiff = vtMaxStep = vtMaxJerk = vtMaxDy = vtPrevStep = 0; vtMinY = 1e9; }
                case "trace" -> { traceLeft = Integer.parseInt(arg.trim()); traceN = 0; if (mc.player != null) { trX = mc.player.getX(); trY = mc.player.getY(); trZ = mc.player.getZ(); } }
                case "fps" -> IndComplex.LOG.info("autotest: fps {} {}", arg, mc.getFps());
                case "lan" -> {   // host side of the multiplayer test: open this world to LAN (dev clients have no Mojang session, so offline mode)
                    var srv = mc.getSingleplayerServer();
                    if (srv == null) IndComplex.LOG.warn("autotest: lan needs a singleplayer world");
                    else {
                        srv.setUsesAuthentication(false);
                        int port = arg.isBlank() ? 25565 : Integer.parseInt(arg.strip());
                        IndComplex.LOG.info("autotest: lan published={} port={}", srv.publishServer(GameType.CREATIVE, true, port), port);
                    }
                }
                case "waitplayers" -> { String[] p = arg.trim().split("\\s+"); condMin = Integer.parseInt(p[0]); condLeft = p.length > 1 ? Integer.parseInt(p[1]) : 6000; }
                case "sync" -> {
                    java.io.File d = new java.io.File(System.getenv("INDC_SYNC")); d.mkdirs(); syncName = arg.trim(); syncLeft = 4000;
                    try { new java.io.File(d, syncName + "." + mc.getUser().getName()).createNewFile(); } catch (java.io.IOException ex) { IndComplex.LOG.warn("autotest: sync {}", ex.toString()); }
                }
                case "waitalone" -> { condMin = 0; condLeft = arg.isBlank() ? 6000 : Integer.parseInt(arg.trim()); }
                case "players" -> {
                    var srv = mc.getSingleplayerServer();
                    if (srv != null) IndComplex.LOG.info("autotest: players {}", srv.getPlayerList().getPlayers().stream().map(p -> p.getGameProfile().getName() + "@" + p.blockPosition().toShortString()).toList());
                    else if (mc.getConnection() != null) IndComplex.LOG.info("autotest: players (client view) {}", mc.getConnection().getOnlinePlayers().stream().map(p -> p.getProfile().getName()).toList());
                }
                case "vstat" -> {
                    net.indcomplex.vehicles.VehicleBase vb = mc.player != null && mc.player.getVehicle() instanceof net.indcomplex.vehicles.VehicleBase rv ? rv
                            : find(mc, arg.isBlank() ? "pickup" : arg.trim()) instanceof net.indcomplex.vehicles.VehicleBase fv ? fv : null;
                    if (vb == null) IndComplex.LOG.warn("autotest: vstat: no vehicle");
                    else IndComplex.LOG.info("autotest: vstat {} fuel {}/{} hp {}/{} ammo {} ammo2 {} dmg {} burning {} engineOut {} speed {} y {}", vb.getType().toShortString(), String.format("%.1f", vb.fuel()), (int) vb.fuelCap(),
                            (int) vb.health(), (int) vb.maxHealth(), vb.ammo(), vb.ammo2(), vb.dmg(), vb.burning(), vb.engineOut(), String.format("%.2f", vb.getDeltaMovement().horizontalDistance()), String.format("%.1f", vb.getY()));
                }
                case "spaceshow" -> net.indcomplex.client.mesh.SpaceShow.step(arg);   // spaceshow MODEL [X Y Z] | clear
                case "mesh" -> net.indcomplex.client.mesh.MeshDebug.step(arg);   // mesh old|new|demo|shade on|shade off|reset|report LABEL
                case "quit" -> mc.stop();
                default -> IndComplex.LOG.warn("autotest: unknown step {}", step);
            }
        } catch (Exception ex) { IndComplex.LOG.error("autotest step failed: {}", step, ex); }
    }

    private static net.minecraft.client.KeyMapping key(Minecraft mc, String n) {
        var o = mc.options;
        switch (n) {
            case "forward": return o.keyUp; case "back": return o.keyDown; case "left": return o.keyLeft; case "right": return o.keyRight;
            case "jump": return o.keyJump; case "sneak": return o.keyShift; case "sprint": return o.keySprint;
            case "attack": return o.keyAttack; case "use": return o.keyUse; default: break;
        }
        for (var km : o.keyMappings) if (km.getName().equals(n) || km.getName().endsWith("." + n)) return km;
        return null;
    }

    /** Nearest entity (128 blocks) whose type id or name contains text; '_' in text matches a space in names. */
    private static net.minecraft.world.entity.Entity find(Minecraft mc, String text) {
        if (mc.level == null || mc.player == null) return null;
        String t = text.toLowerCase(java.util.Locale.ROOT), sp = t.replace('_', ' ');
        net.minecraft.world.entity.Entity best = null; double bd = 128 * 128;
        for (var e : mc.level.entitiesForRendering()) {
            if (e == mc.player) continue;
            String id = net.minecraft.world.entity.EntityType.getKey(e.getType()).toString();
            String nm = e.getName().getString().toLowerCase(java.util.Locale.ROOT);
            if (!id.contains(t) && !nm.contains(sp)) continue;
            double d = e.distanceToSqr(mc.player);
            if (d < bd) { bd = d; best = e; }
        }
        return best;
    }

    private static java.util.List<net.minecraft.client.gui.components.AbstractWidget> widgetList(net.minecraft.client.gui.screens.Screen s) {
        java.util.List<net.minecraft.client.gui.components.AbstractWidget> out = new java.util.ArrayList<>();
        if (s != null) for (var c : s.children()) if (c instanceof net.minecraft.client.gui.components.AbstractWidget w && w.visible) out.add(w);
        return out;
    }

    private static String widgets(net.minecraft.client.gui.screens.Screen s) {
        StringBuilder b = new StringBuilder("[");
        for (var w : widgetList(s)) b.append('\'').append(w.getMessage().getString()).append("' ");
        return b.append(']').toString();
    }

    private static net.minecraft.client.gui.components.AbstractWidget widget(net.minecraft.client.gui.screens.Screen s, String text) {
        String t = text.replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
        for (var w : widgetList(s)) if (w.active && w.getMessage().getString().toLowerCase(java.util.Locale.ROOT).contains(t)) return w;
        return null;
    }
    private static String f2(double v) { return String.format(java.util.Locale.ROOT, "%.2f", v); }
}
