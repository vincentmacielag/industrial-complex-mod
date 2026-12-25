/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.vehicles;

import net.indcomplex.vehicles2.V2;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Transport helicopter, 4 seats. Mouse turns the nose, W/S forward, A/D strafe, Space climb, Ctrl descend, hovers when released. */
public class Helicopter extends VehicleBase {
    @Override public void onPlaced(net.minecraft.world.entity.player.Player p) { getPersistentData().putUUID(net.indcomplex.ship.heli.Heli.PLACER, p.getUUID()); }
    public static final double MAX = 0.78;
    /** 0 civilian, 1 attack, 2 transport, 3 heavy lift */
    public int variant() { return 0; }
    protected double speedMul() { return 1; }
    /** how far in front of the middle people step out (behind stub wings and pods they would stand in them) */
    protected double exitZ() { return 0; }
    /** Getting out: on free ground beside it, farther out when that is taken; in the air just beside it. On top of it (inside the rotor) only when nothing else is left. */
    @Override public Vec3 getDismountLocationForPassenger(LivingEntity l) {
        Vec3 to = beside(l, position(), true);
        if (to == null && !onGround()) to = beside(l, position(), false);
        return to != null ? to : new Vec3(getX(), getBoundingBox().maxY + 0.1, getZ());
    }
    public Vec3 beside(LivingEntity l, Vec3 at, boolean ground) {
        int first = getPassengers().size();   // riders leaving one after another do not all land on one spot
        for (double out = 0; out <= 4.8; out += 1.2) for (int k = 0; k < 6; k++) {
            int n = (first + k) % 6;
            Vec3 pos = at.add(new Vec3((n % 2 == 0 ? 1 : -1) * (getBbWidth() * 0.5 + 0.9 + out), 0, exitZ() + (n / 2) * 1.2).yRot(-getYRot() * Mth.DEG_TO_RAD));
            for (double dy : new double[]{0, 1, -1, -2}) {
                var box = l.getBoundingBox().move(pos.x - l.getX(), pos.y + dy - l.getY(), pos.z - l.getZ());
                if (level().noCollision(l, box) && (!ground || !level().noCollision(l, box.move(0, -0.6, 0).inflate(-0.2, 0, -0.2))) && open(l, at, pos, dy)) return new Vec3(pos.x, pos.y + dy, pos.z);
            }
        }
        return null;
    }
    /** nobody is put through a wall: open from the middle out over the spot, then down to it */
    private boolean open(LivingEntity l, Vec3 at, Vec3 pos, double dy) {
        Vec3 over = new Vec3(pos.x, at.y + 1.6, pos.z);
        return clear(l, new Vec3(at.x, at.y + 1.6, at.z), over) && clear(l, over, new Vec3(pos.x, pos.y + dy + 0.5, pos.z));
    }
    private boolean clear(LivingEntity l, Vec3 a, Vec3 b) {
        return level().clip(new net.minecraft.world.level.ClipContext(a, b, net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, l)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }
    private double vyTarget;
    public Helicopter(EntityType<?> type, Level level) { super(type, level); }

    @Override public float maxHealth() { return 90; }
    @Override public float armor() { return 0.7f; }
    @Override public double maxSpeed() { return MAX; }
    @Override public int maxSeats() { return 4; }
    @Override public Item vehicleItem() { return Vehicles.HELI_ITEM.get(); }
    @Override public float engineSoundPitch() { return 0.8f; }
    @Override public float hornPitch() { return 1.3f; }
    @Override public float modelScale() { return 1.5f; }
    @Override public double cullRadius() { return 8.0; }
    private static final int F_PILOT = 1 << 20;
    public boolean scripted() { return flag(F_PILOT); }
    public void setScripted(boolean on) { setFlag(F_PILOT, on); }
    @Override public boolean controlsByPlayer() { return !scripted(); }
    @Override protected int seatOf(net.minecraft.world.entity.Entity e) {
        if (!scripted()) return super.seatOf(e);
        var order = new java.util.ArrayList<>(getPassengers());
        order.sort(java.util.Comparator.comparingInt(x -> x instanceof net.minecraft.world.entity.player.Player ? 1 : 0));
        return order.indexOf(e);
    }
    @Override protected boolean aiDriven() { return scripted() || aiFwd != 0 || aiPitch != 0 || aiSteer != 0; }
    @Override protected Vec3 seatOffset(int i) {
        return switch (i) { case 0 -> new Vec3(0.42, -0.12, 1.1); case 1 -> new Vec3(-0.42, -0.12, 1.1); case 2 -> new Vec3(0.42, -0.12, -0.35); default -> new Vec3(-0.42, -0.12, -0.35); };
    }
    @Override protected int patrolKind() { return 1; }
    @Override protected boolean chasesTarget() { return true; }
    @Override protected double npcRange() { return 80; }
    @Override protected void aiUpdate() { curFwd = aiFwd; curSteer = aiSteer; }
    private float tailSpin; private int flareLeft = 45;
    public float tailSpin() { return tailSpin; }

    @Override protected void physics() {
        if (scripted()) { setDeltaMovement(Vec3.ZERO); return; }
        LivingEntity d = getControllingPassenger();
        boolean powered = d != null || aiDriven();
        boolean engine = powered && enginePower() > 0f;
        boolean autorot = powered && engineOut() && !burning();
        Vec3 v = getDeltaMovement();
        float yaw = getYRot();
        double up = 0;
        float fwd = curFwd, strafe = curSteer;
        if (d != null && level().isClientSide) {
            if ((inFlags & IN_UP) != 0) up += 1;
            if ((inFlags & IN_DOWN) != 0) up -= 1;
            float dy = Mth.wrapDegrees(d.getYRot() - yaw);
            yaw += Mth.clamp(dy, -3.8f, 3.8f);
            if (hasDmg(V2.TAIL) && !onGround()) { tailSpin = Math.min(4.6f, tailSpin + 0.08f); yaw += tailSpin; } else tailSpin = Math.max(0, tailSpin - 0.2f);
        } else if (d == null) {
            up = aiPitch;
            yaw -= aiSteer * 2.2f; strafe = 0;
        }
        setYRot(yaw);
        double hx = -Math.sin(yaw * Mth.DEG_TO_RAD), hz = Math.cos(yaw * Mth.DEG_TO_RAD);
        double lx = hz, lz = hx * -1; // left
        double vf = v.x * hx + v.z * hz, vl = v.x * lx + v.z * lz;
        if (engine) {
            double mx = MAX * speedMul();
            vf += (fwd * mx - vf) * 0.045;
            vl += (strafe * mx * 0.6 - vl) * 0.045;
            vyTarget = up * 0.38;
            double vy = v.y + (vyTarget - v.y) * 0.08;
            setDeltaMovement(hx * vf + lx * vl, vy, hz * vf + lz * vl);
        } else if (autorot && d != null && !onGround()) {
            double mx = MAX * 0.5;
            vf += (fwd * mx - vf) * 0.02; vl += (strafe * mx * 0.5 - vl) * 0.02;
            boolean flaring = level().isClientSide && (inFlags & IN_UP) != 0 && flareLeft > 0;
            if (flaring) flareLeft--;
            double vyT = flaring ? -0.07 : -0.27;
            double vy = v.y + (vyT - v.y) * (flaring ? 0.12 : 0.05);
            setDeltaMovement(hx * vf + lx * vl, vy, hz * vf + lz * vl);
        } else {
            // engine off: drag + fall (autorotation keeps the descent survivable)
            if (onGround()) flareLeft = 45;
            vf *= 0.9; vl *= 0.9;
            double vy = Math.max(v.y - 0.03, -0.32);
            setDeltaMovement(hx * vf + lx * vl, onGround() ? Math.min(vy, -0.01) : vy, hz * vf + lz * vl);
        }
        double fall = v.y;
        move(MoverType.SELF, getDeltaMovement());
        if (!level().isClientSide && verticalCollision && fall < -0.42) crashDamage((float) (-fall * 55));
        if (!level().isClientSide && horizontalCollision && Math.sqrt(v.x * v.x + v.z * v.z) > 0.55) crashDamage(14f);
    }

    /** rotor wash: dust kicked off the ground (spray over water) in a ring below the helicopter */
    protected void wash() {
        Level l = level();
        net.minecraft.core.BlockPos p = blockPosition();
        for (int i = 0; i < 16; i++) {
            net.minecraft.core.BlockPos b = p.below(i);
            net.minecraft.world.level.block.state.BlockState st = l.getBlockState(b);
            boolean water = !l.getFluidState(b).isEmpty();
            if (st.isAir() && !water) continue;
            double inten = 1.0 - i / 16.0;
            int n = (int) Math.ceil(inten * 3);
            for (int k = 0; k < n; k++) {
                double a = random.nextDouble() * Math.PI * 2, r = (1.0 + random.nextDouble() * 3.5) * modelScale() / 1.5 * 1.6;
                double px = getX() + Math.cos(a) * r, pz = getZ() + Math.sin(a) * r, py = b.getY() + 1.02;
                double sp = 0.18 + random.nextDouble() * 0.18;
                if (water) {
                    l.addParticle(net.minecraft.core.particles.ParticleTypes.SPLASH, px, b.getY() + 0.95, pz, Math.cos(a) * sp, 0.12, Math.sin(a) * sp);
                    if (k == 0) l.addParticle(net.minecraft.core.particles.ParticleTypes.CLOUD, px, b.getY() + 1.0, pz, Math.cos(a) * sp * 0.5, 0.02, Math.sin(a) * sp * 0.5);
                } else if (st.getRenderShape() != net.minecraft.world.level.block.RenderShape.INVISIBLE) {
                    l.addParticle(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, st), px, py, pz, Math.cos(a) * sp, 0.05, Math.sin(a) * sp);
                    if (k == 0) l.addParticle(net.minecraft.core.particles.ParticleTypes.POOF, px, py, pz, Math.cos(a) * sp * 0.6, 0.02, Math.sin(a) * sp * 0.6);
                }
            }
            return;
        }
    }

    @Override protected void visualTick(double signed, float accel, float yawRate, Vec3 mv) {
        double hx = -Math.sin(getYRot() * Mth.DEG_TO_RAD), hz = Math.cos(getYRot() * Mth.DEG_TO_RAD);
        double vf = mv.x * hx + mv.z * hz, vl = mv.x * hz - mv.z * hx;
        float wantP = (float) Mth.clamp(vf * 18, -12, 14);
        float wantR = (float) Mth.clamp(-vl * 22 + yawRate * 1.2, -14, 14);
        pitchVel += (wantP - pitchVis) * 0.1f - pitchVel * 0.3f; pitchVis += pitchVel;
        rollVel += (wantR - rollVis) * 0.1f - rollVel * 0.3f; rollVis += rollVel;
        float target = flag(F_ENGINE) ? 50f : (engineOut() && !burning() && !onGround() && getControllingPassenger() != null ? 15f : 0f);
        rotorSpeed += (target - rotorSpeed) * (flag(F_ENGINE) ? 0.02f : 0.006f);
        rotorAngle += rotorSpeed;
        bobVis = 0;
        if (rotorSpeed > 20 && onGround()) bobVis += Mth.sin(tickCount * 2.3f) * 0.01f;
        if (rotorSpeed > 28) wash();
    }
}
