/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.fort;

import net.indcomplex.automation.AutomatonEntity;
import net.indcomplex.garrison.HiredGuard;
import net.indcomplex.garrison.Staff;
import net.indcomplex.property.Claim;
import net.indcomplex.security.SecurityGuard;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import java.util.Set;
import java.util.UUID;

public final class FortGate {
    private FortGate() {}

    /** Blocks out and in from the gate at which it opens (a driving vehicle is not stopped), and the raider distance. */
    public static final int REACH = 8, RAIDER = 16;

    /** gate = the box of the gate's own blocks; claim = the deed claim under it (may be null). */
    public static boolean mayOpen(ServerLevel lv, UUID owner, AABB gate, Claim claim) {
        if (raiderNear(lv, gate)) return false;
        if (claim != null && claim.owner != null && !claim.isMember(owner)) owner = claim.owner;   // sold: it opens for the new owner
        Set<String> guests = FortData.get(lv).guests.get(claim != null && claim.owner != null ? claim.owner : owner);
        UUID whose = owner;
        return !lv.getEntitiesOfClass(LivingEntity.class, gate.inflate(REACH, 2, REACH), e -> e.isAlive() && passes(e, whose, claim, guests)).isEmpty();
    }

    /** No gate opens with a raider this near. */
    public static boolean raiderNear(ServerLevel lv, AABB gate) {
        return !lv.getEntitiesOfClass(Entity.class, gate.inflate(RAIDER, 6, RAIDER), FortGate::raider).isEmpty();
    }

    static boolean raider(Entity e) {
        if (!e.isAlive()) return false;
        for (String t : e.getTags()) if (t.startsWith("indc_raid")) return true;
        return false;
    }

    private static boolean passes(LivingEntity e, UUID owner, Claim claim, Set<String> guests) {
        if (e instanceof Player p)
            return !p.isSpectator() && (friend(p.getUUID(), owner, claim) || guest(guests, p.getGameProfile().getName()));
        UUID id = null;
        if (e instanceof Staff st) id = st.ownerId();
        else if (e instanceof SecurityGuard g) id = g.getOwnerId();
        else if (e instanceof IndustrialNpc n) id = n.owner();
        else if (e instanceof AutomatonEntity a) id = a.owner;
        else if (e instanceof OwnableEntity o) id = o.getOwnerUUID();
        if (!friend(id, owner, claim)) return false;
        if (e.isPassenger()) return true;                                  // riding along in somebody's vehicle
        if (e instanceof HiredGuard g && g.holdsPosition()) return false;
        return e instanceof Mob m && !m.getNavigation().isDone();          // really on the way somewhere
    }

    private static boolean friend(UUID id, UUID owner, Claim claim) {
        return id != null && (id.equals(owner) || claim != null && claim.isMember(id));
    }

    public static boolean guest(Set<String> guests, String name) {
        if (guests != null) for (String g : guests) if (g.equalsIgnoreCase(name)) return true;
        return false;
    }
}
