/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aircombat;

import net.indcomplex.core.Checks;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Reg;
import net.indcomplex.vehicles.Fighter;
import net.indcomplex.vehicles.VehicleBase;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class AirCombat {
    private AirCombat() {}
    public static final DeferredHolder<EntityType<?>, EntityType<FlareEntity>> FLARE = Reg.ENTITIES.register("jet_flare",
            () -> EntityType.Builder.<FlareEntity>of(FlareEntity::new, MobCategory.MISC).sized(0.3f, 0.3f).clientTrackingRange(16).updateInterval(5).noSave().fireImmune().build("jet_flare"));

    public static void init(IEventBus modBus) {
        modBus.addListener(AirNet::register);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> Threats.clear());
        net.indcomplex.world.ParkedJets.init();
        Checks.add("jets", JetsCheck::run);
        // operators: a guided missile from behind at the aircraft you sit in, to try the warning and the flares
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> e.getDispatcher().register(net.minecraft.commands.Commands.literal("indcjets").requires(s -> s.hasPermission(2))
                .then(net.minecraft.commands.Commands.literal("incoming").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Entity v = p.getVehicle();
                    if (v == null || !AirRules.aircraft(v)) { c.getSource().sendFailure(net.minecraft.network.chat.Component.literal("Sit in a military aircraft first")); return 0; }
                    var m = net.indcomplex.vehicles.Vehicles.JET_MISSILE.get().create(p.serverLevel());
                    if (m == null) return 0;
                    Vec3 dir = Vec3.directionFromRotation(0, v.getYRot());
                    m.setPos(v.position().subtract(dir.scale(110)).add(0, 12, 0));
                    m.shoot(dir, 3.5); m.setHoming(v);
                    return p.serverLevel().addFreshEntity(m) ? 1 : 0;
                }))));
    }

    private static void tick(MinecraftServer s) {
        if (s.getTickCount() % AirLock.STEP != 0 || !Lanes.on("jets")) return;
        if (s.getTickCount() % 200 == 0) Threats.sweep(s.overworld().getGameTime());
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            Entity v = p.getVehicle();
            if (!(v instanceof VehicleBase) || !AirRules.aircraft(v)) continue;
            AirNet.State st = state(p, v);
            if (st.target() >= 0 || st.warn() > 0 || v instanceof Fighter) PacketDistributor.sendToPlayer(p, st);
        }
    }
    /** One step of the seeker, and the picture of it for the pilot. */
    static AirNet.State state(ServerPlayer p, Entity v) {
        int warn = Threats.level(v);
        float near = (float) Threats.nearest(v);
        if (v instanceof Fighter f && f.getControllingPassenger() == p && f.maxMissiles() > 0) {
            if (f.missiles() > 0 || p.getAbilities().instabuild) f.lock.tick(p.serverLevel(), p); else f.lock.drop();
            Entity t = f.lock.target();
            if (t != null) {
                String n = t.getName().getString();
                return new AirNet.State(t.getId(), f.lock.ticks(), f.lock.need(), AirRules.stealth(t) > 0.5, t.getBoundingBox().getCenter(), Math.max(t.getBbWidth(), 3), n.length() > 60 ? n.substring(0, 60) : n, warn, near);
            }
        }
        return new AirNet.State(-1, 0, 1, false, Vec3.ZERO, 0, "", warn, near);
    }

    // ------------------------------------------------------------------ flares
    /** Best between 8 and 50 ticks before the hit; each further try on the same missile is worth half. */
    public static final double FOOL = 0.60, FOOL_BAD = 0.22;
    static double chance(double eta, int tries) { return (eta >= 8 && eta <= 50 ? FOOL : FOOL_BAD) * Math.pow(0.5, tries); }

    /** Ticks until the first missile reaches e, or a big number. */
    public static double arrives(Entity e) { return Threats.arrives(e); }

    public static void drop(ServerLevel lv, Entity from, Vec3 velocity) {
        FlareEntity first = null;
        for (int i = 0; i < 4; i++) {
            FlareEntity f = FLARE.get().create(lv);
            if (f == null) return;
            Vec3 side = new Vec3((i % 2 == 0 ? 1 : -1) * (0.7 + 0.45 * (i / 2)), 0.8 - 0.14 * i, 0).yRot(-from.getYRot() * 0.017453292f);
            Vec3 back = Vec3.directionFromRotation(0, from.getYRot()).scale(-4 - i);
            f.setPos(from.getX() + back.x, from.getY() + 0.4, from.getZ() + back.z);
            f.setDeltaMovement(velocity.scale(0.88).add(side));
            lv.addFreshEntity(f);
            if (first == null) first = f;
        }
        lv.playSound(null, from.getX(), from.getY(), from.getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.NEUTRAL, 2.5f, 0.7f);
        for (AirRules.Guide g : java.util.List.copyOf(Threats.missiles(from))) {
            double p = chance(Threats.eta(g, from), g.decoys++);
            if (lv.random.nextDouble() < p) g.flare = first.getId();
        }
    }
}
