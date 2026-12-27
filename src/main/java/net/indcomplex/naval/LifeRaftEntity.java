/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class LifeRaftEntity extends ShipBase {
    public static final int EMPTY_DESPAWN_TICKS = 1200; // 60 s empty before vanishing
    private int emptyTicks;

    public LifeRaftEntity(EntityType<? extends LifeRaftEntity> type, Level level) { super(type, level); }

    @Override protected void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putInt("Empty", emptyTicks);
    }
    @Override protected void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        emptyTicks = t.getInt("Empty");
    }

    @Override public float maxHealth() { return 40f; }
    @Override public double maxSpeed() { return 0.22; }
    @Override public double accel() { return 0.012; }
    @Override public double turnRate() { return 2.4; }
    @Override protected double draft() { return 0.15; }
    @Override public int maxSeats() { return 6; }
    @Override protected double halfLength() { return 1.8; }
    @Override public float hornPitch() { return 1.8f; }
    @Override public Item shipItem() { return Naval.PATROL_BOAT_ITEM.get(); }
    @Override protected int wreckPlates() { return 0; }
    @Override protected Component getTypeName() { return Component.translatableWithFallback("entity.indcomplex.life_raft", "Life Raft"); }

    @Override protected Vec3 seatOffset(int i) {
        double a = (i * 60.0 + 30.0) * Math.PI / 180.0;
        return new Vec3(Math.cos(a) * 0.72, 0.45, Math.sin(a) * 0.72);
    }

    /** Anyone can board a life raft in an emergency! */
    @Override protected boolean canAddPassenger(net.minecraft.world.entity.Entity e) {
        return getPassengers().size() < maxSeats();
    }

    public int emptyTicks() { return emptyTicks; }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (getPassengers().isEmpty()) {
            if (++emptyTicks >= EMPTY_DESPAWN_TICKS) {
                discard();
                return;
            }
        } else {
            emptyTicks = 0;
            // Subtle orange distress smoke beacon every 2 seconds while occupied
            if (tickCount % 40 == 0 && level() instanceof ServerLevel lv) {
                NavalWar.fx(lv, ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 1.5, getZ(), 2, 0.15, 0.15, 0.15, 0.03);
            }
            // Auto-transfer to a friendly FleetShip if raft pulls right up to its hull
            if (tickCount % 20 == 0 && level() instanceof ServerLevel lv) {
                for (FleetShip fs : lv.getEntitiesOfClass(FleetShip.class, getBoundingBox().inflate(10.0))) {
                    if (fs.sinking()) continue;
                    for (var e : java.util.List.copyOf(getPassengers())) {
                        if (e instanceof Player pl && NavyRules.mayUse(fs, pl)) {
                            pl.stopRiding();
                            Vec3 exit = DeckPhysics.world(fs, fs.fleet().exit[0], fs.fleet().exit[1] + 0.1, fs.fleet().exit[2]);
                            pl.teleportTo(exit.x, exit.y, exit.z);
                            pl.displayClientMessage(Component.literal("Rescued aboard " + fs.getName().getString() + "!"), true);
                        }
                    }
                }
            }
        }
    }
}
