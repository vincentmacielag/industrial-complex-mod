/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.core.Hooks;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Naval war glue: faction lookups, provocation memory, test war pairs, particle helper, dev commands, Hooks wiring. */
public final class NavalWar {
    private NavalWar() {}

    /** Dev/test override: "a|b" pairs fight even if the factions module is not loaded. */
    public static final Set<String> testPairs = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Map<String, Long>> PROVOKED = new ConcurrentHashMap<>();
    public static final long PROVOKE_TICKS = 12000;
    public static final List<String> NATIONS = List.copyOf(net.indcomplex.factions.Nation.ALL.keySet());

    public static WarClass modernClass(String faction, String cls, net.minecraft.util.RandomSource rng) {
        String f = faction == null ? "" : faction;
        String c = cls == null ? "corvette" : cls.toLowerCase(Locale.ROOT);
        WarClass direct = WarClass.byId(c);
        if (direct.fleet != null) return direct;
        boolean us = f.equals("valemont");
        boolean east = net.indcomplex.factions.Sides.defaultBloc(f) < 0;
        return switch (c) {
            case "patrol", "gunboat" -> us ? WarClass.FMB_US : east ? WarClass.FMB_C : WarClass.FMB_W;
            case "corvette" -> us ? WarClass.LCS_W : east ? (f.equals("ostrand") ? WarClass.COR_R : WarClass.COR_C) : (f.equals("sunreach") ? WarClass.COR_W : WarClass.COR_G);
            case "frigate" -> us ? WarClass.FFG_W : east ? WarClass.FFG_C : WarClass.FFG_N;
            case "destroyer" -> us ? (rng.nextInt(4) == 0 ? WarClass.CG_W : WarClass.DDG_W)
                    : east ? (rng.nextInt(4) == 0 ? WarClass.CG_E : WarClass.DDG_C) : WarClass.FFG_N;
            default -> us ? WarClass.FFG_W : east ? WarClass.FFG_C : WarClass.FFG_N;
        };
    }

    public static void init() {
        Hooks.spawnWarship = (level, pos, faction, cls) -> {
            WarClass c = modernClass(faction, cls, level.random);
            return spawn(level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, faction, c, level.random.nextFloat() * 360f);
        };
        Hooks.shipFaction = NavalWar::factionOf;
    }

    // ---------------------------------------------------------------- factions
    /** Faction a ship sails for; "player" for player-owned; null if not a ship / not part of the war (Bluewater freighters). */
    public static String factionOf(Entity e) {
        if (e instanceof WarShip w) return w.faction();
        if (e instanceof NpcShip) return null;
        if (e instanceof ShipBase) return "player";
        return null;
    }

    public static boolean atWar(String a, String b) {
        if (a == null || b == null || a.equals(b) || a.equals("player") || b.equals("player")) return false;
        if (testPairs.contains(a + "|" + b) || testPairs.contains(b + "|" + a)) return true;
        try { return Hooks.atWar.at(a, b); } catch (Exception ex) { return false; }
    }

    public static int color(String faction) {
        int c = 0xFFFFFFFF;
        try { c = Hooks.factionColor.argb(faction); } catch (Exception ex) { /* default */ }
        if (c != 0xFFFFFFFF) return c;
        return switch (faction == null ? "" : faction) {
            case "ostrand" -> 0xFF4F8FD8;
            case "valemont" -> 0xFF2F5FBF;
            case "red_mesa" -> 0xFFC8452E;
            case "verdant" -> 0xFF3FA24A;
            case "ironhaven" -> 0xFFB02A2A;
            case "brinehold" -> 0xFF1E1E22;
            case "saltmarsh" -> 0xFFD8B43A;
            case "tarnfell", "kaldera", "sunreach" -> net.indcomplex.factions.NewNations.argb(faction);
            case "player" -> 0xFFE8E8E8;
            default -> 0xFFFFFFFF;
        };
    }

    // ---------------------------------------------------------------- provocation
    /** A player is a legal target of a faction's ships only if they hurt that faction's ships or their standing is -40 or worse. */
    public static boolean hostileTo(ServerPlayer p, String faction, long now) {
        if (p.isSpectator() || net.indcomplex.rules.Rules.isSpared(p)) return false;
        if (ShipOps.TARGET.equals(faction)) return false;   // 043
        Map<String, Long> m = PROVOKED.get(p.getUUID());
        if (m != null) { Long t = m.get(faction); if (t != null && t > now) return true; }
        if (ShipOps.ours(faction)) return false;
        try { return Hooks.standing.get(p, faction) <= -40; } catch (Exception ex) { return false; }
    }
    public static void provoke(net.minecraft.world.entity.player.Player p, String faction, long now) {
        PROVOKED.computeIfAbsent(p.getUUID(), k -> new ConcurrentHashMap<>()).put(faction, now + PROVOKE_TICKS);
    }

    // ---------------------------------------------------------------- effects
    /** Send a particle to every player within 160 blocks (vanilla sendParticles only reaches 32). */
    public static void fx(ServerLevel level, ParticleOptions o, double x, double y, double z, int count, double dx, double dy, double dz, double speed) {
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(x, y, z) < 160 * 160) level.sendParticles(p, o, true, x, y, z, count, dx, dy, dz, speed);
        }
    }

    /** Client: smoke trail behind a shell / rocket. */
    public static void trail(ShellProjectile s) {
        var l = s.level();
        Vec3 p = s.position();
        if (s.kind() == ShellProjectile.ROCKET) {
            l.addParticle(ParticleTypes.FLAME, p.x, p.y, p.z, 0, 0, 0);
            l.addParticle(ParticleTypes.LARGE_SMOKE, p.x, p.y, p.z, 0, 0.01, 0);
            l.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, p.x, p.y, p.z, 0, 0.015, 0);
        } else {
            l.addParticle(ParticleTypes.SMOKE, p.x, p.y, p.z, 0, 0.005, 0);
            l.addParticle(ParticleTypes.LARGE_SMOKE, p.x, p.y, p.z, 0, 0.01, 0);
        }
    }

    public static void sunk(ServerLevel level, String faction, WarClass cls, ServerPlayer killer) {
        for (Hooks.ShipSunk l : Hooks.shipSunk) { try { l.on(level, faction, cls.id, killer); } catch (Exception ex) { /* listener bug must not stop the sinking */ } }
    }

    // ---------------------------------------------------------------- spawning
    static double waterSurface(ServerLevel level, double x, double yHint, double z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, yHint + 12, z);
        for (int i = 0; i < 40; i++) {
            if (level.getFluidState(m).is(FluidTags.WATER) && !level.getFluidState(m.above()).is(FluidTags.WATER))
                return m.getY() + level.getFluidState(m).getHeight(level, m);
            m.move(0, -1, 0);
        }
        return Double.NaN;
    }

    public static WarShip spawn(ServerLevel level, double x, double yHint, double z, String faction, WarClass c, float yaw) {
        double sy = waterSurface(level, x, yHint, z);
        if (Double.isNaN(sy)) return null;
        WarShip s = c.fleet != null ? Naval.FLEET_SHIP.get().create(level) : Naval.WARSHIP.get().create(level);
        if (s == null) return null;
        s.init(c, faction);
        s.moveTo(x, sy - c.draft, z, yaw, 0);
        s.setHome(new Vec3(x, sy, z), yaw);
        level.addFreshEntity(s);
        return s;
    }

    // ---------------------------------------------------------------- commands
    public static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("indcnaval").requires(s -> s.hasPermission(2))
                .then(Commands.literal("battle")
                        .then(Commands.argument("a", StringArgumentType.word())
                                .then(Commands.argument("b", StringArgumentType.word())
                                        .executes(c -> battle(c.getSource(), StringArgumentType.getString(c, "a"), StringArgumentType.getString(c, "b"), 3))
                                        .then(Commands.argument("ships", IntegerArgumentType.integer(1, 8))
                                                .executes(c -> battle(c.getSource(), StringArgumentType.getString(c, "a"), StringArgumentType.getString(c, "b"),
                                                        IntegerArgumentType.getInteger(c, "ships")))))))
                .then(Commands.literal("spawn").then(Commands.argument("class", StringArgumentType.word())
                        .then(Commands.argument("faction", StringArgumentType.word()).executes(c -> {
                            var src = c.getSource(); Vec3 p = src.getPosition();
                            WarShip s = spawn(src.getLevel(), p.x, p.y, p.z, StringArgumentType.getString(c, "faction"),
                                    WarClass.byId(StringArgumentType.getString(c, "class")), src.getEntity() != null ? src.getEntity().getYRot() : 0);
                            return s == null ? 0 : 1;
                        }))))
                .then(Commands.literal("hp").then(Commands.argument("faction", StringArgumentType.word())
                        .then(Commands.argument("percent", IntegerArgumentType.integer(1, 100)).executes(c -> {
                            var src = c.getSource(); int n = 0;
                            for (WarShip w : warships(src.getLevel(), src.getPosition(), 300)) {
                                if (w.faction().equals(StringArgumentType.getString(c, "faction"))) { w.setHealth(w.maxHealth() * IntegerArgumentType.getInteger(c, "percent") / 100f); n++; }
                            }
                            return n;
                        }))))
                .then(Commands.literal("clear").executes(c -> {
                    int n = 0;
                    for (WarShip w : warships(c.getSource().getLevel(), c.getSource().getPosition(), 400)) { w.discard(); n++; }
                    for (ShellProjectile sp : c.getSource().getLevel().getEntitiesOfClass(ShellProjectile.class, new AABB(c.getSource().getPosition(), c.getSource().getPosition()).inflate(400))) sp.discard();
                    return n;
                })));
    }

    static List<WarShip> warships(ServerLevel l, Vec3 p, double r) { return l.getEntitiesOfClass(WarShip.class, new AABB(p, p).inflate(r)); }

    private static final WarClass[] FLEET = { WarClass.FRIGATE, WarClass.CORVETTE, WarClass.DESTROYER, WarClass.PATROL, WarClass.CORVETTE, WarClass.FRIGATE, WarClass.PATROL, WarClass.CORVETTE };

    private static int battle(CommandSourceStack src, String a, String b, int ships) {
        ServerLevel level = src.getLevel();
        testPairs.add(a + "|" + b);
        Vec3 p = src.getPosition();
        float yaw = src.getEntity() != null ? src.getEntity().getYRot() : 0f;
        double hx = -Math.sin(Math.toRadians(yaw)), hz = Math.cos(Math.toRadians(yaw));   // forward
        double lx = hz, lz = -hx;                                                           // left
        int n = 0;
        for (int side = -1; side <= 1; side += 2) {
            String f = side < 0 ? a : b;
            for (int i = 0; i < ships; i++) {
                double along = 40 + (i - (ships - 1) / 2.0) * 60;
                double cx = p.x + hx * along + lx * 75 * -side, cz = p.z + hz * along + lz * 75 * -side;
                // face the other fleet
                float y = (float) Math.toDegrees(Math.atan2(-(lx * side), (lz * side)));
                WarShip s = spawn(level, cx, p.y, cz, f, modernClass(f, FLEET[i % FLEET.length].id, level.random), y);
                if (s != null) n++;
            }
        }
        final int total = n;
        src.sendSuccess(() -> Component.literal("Battle: " + a + " vs " + b + ", " + total + " ships"), true);
        return n;
    }
}
