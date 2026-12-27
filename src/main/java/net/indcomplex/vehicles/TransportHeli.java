/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.vehicles;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Utility transport: 2 pilots, 2 door-gunner MG seats (seats 2/3, doors slide open with G) and 8 troop seats. */
public class TransportHeli extends Helicopter {
    private final int[] gunFlags = new int[2];
    private final int[] cd = new int[2];
    public TransportHeli(EntityType<?> type, Level level) { super(type, level); }

    @Override public int variant() { return 2; }
    @Override public float maxHealth() { return 120; }
    @Override public float armor() { return 0.6f; }
    @Override protected double speedMul() { return 1.0; }
    @Override public int maxSeats() { return 12; }
    @Override public Item vehicleItem() {
        String m = modelId();
        if (!m.isEmpty()) {
            var it = net.indcomplex.defense.industry.DefenseItems.UNITS.get(m);
            if (it != null) return it.get();
        }
        return Vehicles.TRANSPORT_HELI_ITEM.get();
    }
    @Override public float modelScale() { return 1.8f; }
    @Override protected double[][] partSpec() { return new double[][]{{5.5, 2.0, 2.6}, {-4.5, 1.6, 1.8}, {-7.5, 1.0, 2.6}}; }
    @Override public double cullRadius() { return 12.0; }
    @Override public boolean gunnerSeat(int seat) { return seat == 2 || seat == 3; }
    @Override protected boolean keepPassengerFree(Entity e) { int i = getPassengers().indexOf(e); return i == 2 || i == 3; }

    @Override protected Vec3 seatOffset(int i) {
        return switch (i) {
            case 0 -> new Vec3(0.5, 0.375, 1.9);
            case 1 -> new Vec3(-0.5, 0.375, 1.9);
            case 2 -> new Vec3(0.78, 0.0, 0.3);
            case 3 -> new Vec3(-0.78, 0.0, 0.3);
            default -> { int k = i - 4; yield new Vec3((k % 2 == 0 ? 0.55 : -0.55), -0.1, -0.75 - (k / 2) * 0.8); }
        };
    }
    /** door gun muzzle in model space */
    public Vec3 gunPos(int idx) { return toWorld(idx == 0 ? 0.8 : -0.8, 1.3, 0.5); }

    @Override protected void seatInput(ServerPlayer p, int seat, int flags) { if (seat == 2 || seat == 3) gunFlags[seat - 2] = flags; }
    @Override protected void onInputEdges(ServerPlayer p, int edges) { if ((edges & IN_ACTION) != 0) setFlag(F_DOORS, !flag(F_DOORS)); }

    @Override protected void serverTick() {
        super.serverTick();
        for (int g = 0; g < 2; g++) {
            if (cd[g] > 0) cd[g]--;
            Entity e = getPassengers().size() > 2 + g ? getPassengers().get(2 + g) : null;
            if (!(e instanceof ServerPlayer p)) { gunFlags[g] = 0; continue; }
            if ((gunFlags[g] & IN_FIRE) != 0 && cd[g] <= 0 && flag(F_DOORS)) {
                if (!consumeAmmo(p, 14)) { cd[g] = 10; continue; }
                cd[g] = 3;
                hitscan(gunPos(g), p.getLookAngle(), 90, net.indcomplex.core.Dmg.gun(5f, true), p, 1.1f);
            }
        }
    }
    @Override protected void visualTick(double signed, float accel, float yawRate, Vec3 mv) {
        super.visualTick(signed, accel, yawRate, mv);
    }
}
