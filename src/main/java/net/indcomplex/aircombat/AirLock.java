/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.aircombat;

import net.indcomplex.vehicles.Fighter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The seeker of one jet. Point the nose at an aircraft and keep it there until the lock is full. Works on the server. */
public final class AirLock {
    static final int STEP = 2;
    private static final double TAKE = Math.cos(Math.toRadians(14)), KEEP = Math.cos(Math.toRadians(26));
    private final Fighter jet;
    private int target = -1, ticks, listAge;
    private List<Entity> around = List.of();
    private final Set<Integer> skipped = new HashSet<>();

    public AirLock(Fighter jet) { this.jet = jet; }

    public Entity target() { Entity e = target < 0 ? null : jet.level().getEntity(target); return e != null && e.isAlive() ? e : null; }
    public int ticks() { return ticks; }
    public int need() { Entity t = target(); return t == null ? AirRules.LOCK_TICKS : AirRules.lockTicks(AirRules.LOCK_TICKS, t); }
    public boolean locked() { return target() != null && ticks >= need(); }
    public void drop() { target = -1; ticks = 0; }

    /** The next aircraft in front; after the last one it starts over. */
    void next() {
        if (target >= 0) skipped.add(target);
        drop();
        listAge = 0;
    }

    private double angle(Entity e) { return e.getBoundingBox().getCenter().subtract(jet.position()).normalize().dot(jet.nose()); }
    private boolean sees(ServerLevel lv, Entity e, double cone) {
        if (!AirRules.flying(e) || e.level() != lv) return false;
        double d = e.distanceTo(jet);
        if (d < 8 || d > AirRules.lockRange(jet.spec().lockRange(), e) || angle(e) < cone) return false;
        Vec3 eye = jet.position().add(0, 1, 0);
        return AirRules.clear(lv, eye, e.getBoundingBox().getCenter(), jet);
    }

    /** Every STEP ticks for a player's jet. */
    void tick(ServerLevel lv, ServerPlayer p) {
        Entity cur = target();
        if (cur != null && !(sees(lv, cur, KEEP) && AirRules.mayLock(lv, p, cur))) { drop(); cur = null; }
        if (cur == null) {
            if (--listAge <= 0) {
                listAge = 5;
                around = new ArrayList<>(lv.getEntities(jet, jet.getBoundingBox().inflate(jet.spec().lockRange()), AirRules::aircraft));
            }
            cur = pick(lv, p);
            if (cur == null && !skipped.isEmpty()) { skipped.clear(); cur = pick(lv, p); }
            if (cur == null) return;
            target = cur.getId();
        }
        build(cur);
    }
    private Entity pick(ServerLevel lv, ServerPlayer p) {
        Entity best = null; double bd = TAKE;
        for (Entity e : around) {
            if (e.isRemoved() || skipped.contains(e.getId())) continue;
            double a = angle(e);
            if (a > bd && sees(lv, e, TAKE) && AirRules.mayLock(lv, p, e)) { bd = a; best = e; }
        }
        return best;
    }
    private void build(Entity e) {
        ticks = Math.min(need(), ticks + STEP);
        Threats.seen(e, locked());
    }

    /** An AI pilot's seeker follows the enemy it already chases. True = locked. Called every tick. */
    public boolean follow(Entity e) {
        if (!(jet.level() instanceof ServerLevel lv) || jet.tickCount % STEP != 0) return locked();
        if (target != e.getId()) { drop(); target = e.getId(); }
        if (!sees(lv, e, KEEP)) { ticks = 0; return false; }
        build(e);
        return locked();
    }
}
