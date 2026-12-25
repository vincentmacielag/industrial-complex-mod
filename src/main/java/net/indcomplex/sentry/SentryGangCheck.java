/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.sentry;

import net.indcomplex.core.Checks;
import net.indcomplex.crime.CrimeEntities;
import net.indcomplex.property.Claim;
import net.indcomplex.security.SecurityGuard;
import net.indcomplex.underworld.Gang;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

import java.util.UUID;

/** "/indc check sentrygang": who the owner's sentry shoots at. A turret and attackers that are never put in the world. */
final class SentryGangCheck {
    private SentryGangCheck() {}

    static void run(Checks.Report r) {
        var lv = r.server.overworld();
        BlockPos at = new BlockPos(6000, 100, 6000);
        SentryBE be = new SentryBE(at, Sentry.RIFLE.get().defaultBlockState());
        be.setLevel(lv);
        be.owner = UUID.nameUUIDFromBytes("sentrygang-check".getBytes());
        Claim claim = new Claim(Claim.Kind.DEED, 999998);
        claim.x0 = 5990; claim.x1 = 6010; claim.z0 = 5990; claim.z1 = 6010; claim.owner = be.owner;
        be.claim = claim;
        SecurityGuard gang = SecurityGuard.create(lv, at.offset(3, 0, 0), UUID.randomUUID(), "stash");
        Gang.join(gang, "black_ledger");
        Entity insurgent = CrimeEntities.INSURGENT.get().create(lv);
        for (Entity e : new Entity[]{gang, insurgent}) {
            String who = e == gang ? "a gang guard" : "an insurgent";
            e.setPos(6003.5, 100, 6000.5);
            r.check(who + " on the owner's land is a target, also without the police switch", be.valid(e, Sentry.HOSTILE) && be.valid(e, Sentry.TRESPASS));
            e.setPos(6040.5, 100, 6000.5);
            r.check(who + " off his land is not in hostile mode", !be.valid(e, Sentry.HOSTILE));
        }
        r.done();
    }
}
