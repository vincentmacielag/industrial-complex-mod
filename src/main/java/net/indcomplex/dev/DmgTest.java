/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.dev;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.IndComplex;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME)
public final class DmgTest {
    private DmgTest() {}

    private record T(Entity e, String target, float max) {}
    private static final List<T> LIVE = new ArrayList<>();
    private static final String[] TARGETS = {"tank", "apc", "attack_heli", "pickup", "stealth_jet", "husk", "soldier"};
    private static String lastWeapon = "?";
    /** projectiles fired this volley -> target index, with their last seen position (logged when they end) */
    private static final java.util.Map<Entity, Integer> SHOTS = new java.util.LinkedHashMap<>();
    private static final java.util.Map<Entity, Vec3> LASTPOS = new java.util.HashMap<>();
    private static float[] lastHp = new float[0];
    private static int tick;
    private static int sinceSpawn = 1000;
    private static double[] lastY = new double[0];
    /** pin targets at their spawn spot (x,z and ground y) so sinking or knockback can't move them: set by /indcdmg spawn pinned */
    private static boolean pin;
    private static Vec3[] home = new Vec3[0];
    private static net.indcomplex.tank.TankEntity shooterTank;

    @SubscribeEvent public static void cmds(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indcdmg").requires(s -> s.hasPermission(2))
                .then(Commands.literal("spawn").executes(c -> { pin = false; return spawn(c.getSource()); })
                        .then(Commands.literal("pinned").executes(c -> { pin = true; return spawn(c.getSource()); })))
                .then(Commands.literal("fire").then(Commands.argument("weapon", StringArgumentType.word())
                        .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                                List.of("rpg", "tank_shell", "jet_missile", "tactical_missile", "grenade"), b))
                        .executes(c -> fire(c.getSource(), StringArgumentType.getString(c, "weapon")))))
                .then(Commands.literal("report").executes(c -> report(c.getSource()))));
    }

    @SubscribeEvent public static void pinPre(net.neoforged.neoforge.event.tick.ServerTickEvent.Pre e) {
        if (!pin) return;
        for (int i = 0; i < LIVE.size() && i < home.length; i++) {
            Entity t = LIVE.get(i).e();
            if (!t.isRemoved()) { t.setPos(home[i].x, home[i].y, home[i].z); t.setDeltaMovement(Vec3.ZERO); }
        }
    }

    @SubscribeEvent public static void watch(net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) {
        if (LIVE.isEmpty() && SHOTS.isEmpty()) return;
        if (sinceSpawn < 60) {
            sinceSpawn++;
            for (int i = 0; i < LIVE.size() && i < lastY.length; i++) {
                double y = LIVE.get(i).e().getY();
                if (Math.abs(y - lastY[i]) > 0.001) {
                    IndComplex.LOG.info(String.format(java.util.Locale.ROOT, "DMGTRACE y %s %.3f -> %.3f at spawn+%d", LIVE.get(i).target(), lastY[i], y, sinceSpawn));
                    lastY[i] = y;
                }
            }
        }
        tick++;
        for (var it = SHOTS.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next(); Entity p = en.getKey();
            if (p.isRemoved()) {
                Vec3 at = LASTPOS.getOrDefault(p, p.position());
                T t = en.getValue() < LIVE.size() ? LIVE.get(en.getValue()) : null;
                IndComplex.LOG.info(String.format(java.util.Locale.ROOT, "DMGTRACE %s for %s ended t=%d at %.1f %.1f %.1f (target base %.1f %.1f %.1f, bbox %s)", lastWeapon,
                        t == null ? "?" : t.target(), tick, at.x, at.y, at.z, t == null ? 0 : t.e().getX(), t == null ? 0 : t.e().getY(), t == null ? 0 : t.e().getZ(),
                        t == null ? "" : t.e().getBoundingBox().toString()));
                it.remove();
            } else LASTPOS.put(p, p.position());
        }
        for (int i = 0; i < LIVE.size() && i < lastHp.length; i++) {
            float h = Math.max(0f, hp(LIVE.get(i).e()));
            if (Math.abs(h - lastHp[i]) > 0.01f) {
                IndComplex.LOG.info(String.format(java.util.Locale.ROOT, "DMGTRACE %s -> %s hp %.1f -> %.1f at t=%d", lastWeapon, LIVE.get(i).target(), lastHp[i], h, tick));
                lastHp[i] = h;
            }
        }
    }

    private static Entity make(ServerLevel sl, String t) {
        return switch (t) {
            case "tank" -> net.indcomplex.tank.Tank.TANK.get().create(sl);
            case "apc" -> net.indcomplex.vehicles.Vehicles.APC.get().create(sl);
            case "attack_heli" -> net.indcomplex.vehicles.Vehicles.ATTACK_HELI.get().create(sl);
            case "pickup" -> net.indcomplex.vehicles.Vehicles.PICKUP.get().create(sl);
            case "stealth_jet" -> net.indcomplex.vehicles.Vehicles.STEALTH.get().create(sl);
            case "husk" -> EntityType.HUSK.create(sl);
            case "soldier" -> net.indcomplex.factions.Factions.SOLDIER.get().create(sl);
            default -> null;
        };
    }

    private static float hp(Entity e) {
        if (e.isRemoved()) return 0f;
        if (e instanceof net.indcomplex.vehicles.VehicleBase v) return v.health();
        if (e instanceof LivingEntity l) return l.isAlive() ? l.getHealth() : 0f;
        return -1f;
    }

    private static int spawn(CommandSourceStack src) {
        ServerLevel sl = src.getLevel();
        Vec3 o = src.getPosition();
        clear();
        for (int i = 0; i < TARGETS.length; i++) {
            Entity e = make(sl, TARGETS[i]);
            if (e == null) continue;
            double x = o.x + (i - (TARGETS.length - 1) / 2.0) * 26, z = o.z + 20;
            e.moveTo(x, o.y, z, 0, 0);
            if (e instanceof net.indcomplex.factions.Soldier s) s.setup("valemont", "rifleman", BlockPos.containing(x, o.y, z), List.of(), 20 * 600);
            if (e instanceof Mob m) { m.setNoAi(true); m.setPersistenceRequired(); }
            sl.addFreshEntity(e);
            LIVE.add(new T(e, TARGETS[i], hp(e)));
        }
        lastY = new double[LIVE.size()]; home = new Vec3[LIVE.size()];
        for (int i = 0; i < LIVE.size(); i++) { lastY[i] = LIVE.get(i).e().getY(); home[i] = LIVE.get(i).e().position(); }
        IndComplex.LOG.info("DMGTRACE spawn y=" + o.y + (pin ? " (pinned)" : ""));
        sinceSpawn = 0;
        shooterTank = net.indcomplex.tank.Tank.TANK.get().create(sl);   // tank shells need a parent tank: park one far behind you
        if (shooterTank != null) { shooterTank.moveTo(o.x, o.y, o.z - 70, 0, 0); sl.addFreshEntity(shooterTank); }
        src.sendSuccess(() -> Component.literal("DMGTEST spawned " + LIVE.size() + " targets"), false);
        return LIVE.size();
    }

    private static int fire(CommandSourceStack src, String w) {
        ServerLevel sl = src.getLevel();
        ServerPlayer p = src.getPlayer();
        if (p == null) { src.sendFailure(Component.literal("run as a player")); return 0; }
        lastWeapon = w;
        SHOTS.clear(); LASTPOS.clear();
        int n = 0, ti = -1;
        for (T t : LIVE) {
            ti++;
            Entity e = t.e();
            Vec3 c = e.position().add(0, Math.min(1.2, e.getBbHeight() * 0.5), 0);
            Vec3 from = c.add(-9, 1.5, -9);
            Vec3 dir = c.subtract(from).normalize();
            switch (w) {
                case "rpg" -> { var r = net.indcomplex.defense.Defense.RPG_ROCKET.get().create(sl); if (r == null) continue;
                    r.launch(from, dir, p.getUUID()); sl.addFreshEntity(r); SHOTS.put(r, ti); }
                case "tank_shell" -> { var s = net.indcomplex.tank.Tank.SHELL.get().create(sl); if (s == null || shooterTank == null) continue;
                    s.setPos(from); s.setup(shooterTank, p, dir, 3.0); sl.addFreshEntity(s); SHOTS.put(s, ti); }
                case "jet_missile" -> { var m = net.indcomplex.vehicles.Vehicles.JET_MISSILE.get().create(sl); if (m == null) continue;
                    m.setPos(from); m.setOwner(p); m.shoot(dir, 1.6); sl.addFreshEntity(m); SHOTS.put(m, ti); }
                case "tactical_missile" -> { var m = net.indcomplex.defense.Defense.MISSILE.get().create(sl); if (m == null) continue;
                    m.launch(c.add(-30, 0, -30), c, p.getUUID()); sl.addFreshEntity(m); SHOTS.put(m, ti); }
                case "grenade" -> { var g = new net.indcomplex.defense.FragGrenadeEntity(sl, p);
                    g.setPos(c.x + 1.5, e.getY() + 0.3, c.z); g.setDeltaMovement(Vec3.ZERO); sl.addFreshEntity(g); SHOTS.put(g, ti); }
                default -> { src.sendFailure(Component.literal("weapons: rpg tank_shell jet_missile tactical_missile grenade")); return 0; }
            }
            n++;
        }
        lastHp = new float[LIVE.size()];
        for (int i = 0; i < LIVE.size(); i++) lastHp[i] = hp(LIVE.get(i).e());
        tick = 0;
        final int fired = n;
        src.sendSuccess(() -> Component.literal("DMGTEST fired " + fired + " x " + w), false);
        return n;
    }

    private static int report(CommandSourceStack src) {
        for (T t : LIVE) {
            float now = Math.max(0f, hp(t.e()));
            float took = t.max() - now;
            String htk = took <= 0.01f ? "no hit" : String.valueOf((int) Math.ceil(t.max() / took - 1e-4));
            String line = String.format(java.util.Locale.ROOT, "DMGTEST %s -> %s: max %.0f, left %.1f, took %.1f, hits to kill %s%s",
                    lastWeapon, t.target(), t.max(), now, took, htk, now <= 0 ? " (destroyed in 1)" : "");
            IndComplex.LOG.info(line);
            src.sendSuccess(() -> Component.literal(line), false);
        }
        clear();
        return 1;
    }

    private static void clear() {
        SHOTS.clear(); LASTPOS.clear(); lastHp = new float[0];
        for (T t : LIVE) if (!t.e().isRemoved()) t.e().discard();
        LIVE.clear();
        if (shooterTank != null && !shooterTank.isRemoved()) shooterTank.discard();
        shooterTank = null;
    }
}
