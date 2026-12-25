/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.orders;

import net.indcomplex.core.Checks;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

import java.util.UUID;

public final class RuleCheck {
    private RuleCheck() {}

    private static void forget(ServerLevel lv, BlockPos... spots) {
        Sites.Placed d = Sites.Placed.get(lv);
        for (BlockPos p : spots) { d.by.remove(p.asLong()); d.bulk.remove(p.asLong()); }
        d.setDirty();
    }

    /** Test chests and claim, taken away again. */
    public static void oldChests(Checks.Report r, ServerLevel lv, BlockPos at) {
        PropertyData land = PropertyData.get(lv);
        UUID owner = UUID.randomUUID(), partner = UUID.randomUUID(), stranger = UUID.randomUUID();
        Claim c = new Claim(Claim.Kind.DEED, -77);
        c.x0 = at.getX() - 1; c.z0 = at.getZ() - 1; c.x1 = at.getX() + 1; c.z1 = at.getZ() + 1;
        c.owner = owner;
        land.deeds.add(0, c);
        forget(lv, at, at.east());   // setBlock keeps the record of a run before
        try {
            lv.setBlock(at, Blocks.CHEST.defaultBlockState(), 3);
            r.check("old chest, lot with one person: used without any command", Sites.mayUse(lv, owner, at) && !Sites.old(lv, owner, at));
            c.partners.put(partner, "check");
            r.check("old chest: a second person on the lot, refused at once", !Sites.mayUse(lv, owner, at) && !Sites.mayUse(lv, partner, at) && Sites.old(lv, owner, at));
            String text = OrderManager.ignoring(at);
            r.check("old chest: the text names the spot and the command", text.startsWith("Ignoring the chest at " + at.getX() + " " + at.getY() + " " + at.getZ()) && text.contains("/robots mine all"), text);
            BlockPos two = at.east();
            lv.setBlock(two, Blocks.BARREL.defaultBlockState(), 3);
            r.check("old chest: a stranger's /robots mine changes nothing", !Sites.mark(lv, stranger, at, true).ok() && !Sites.markLot(lv, stranger, at).ok()
                    && !Sites.mayUse(lv, stranger, at) && Sites.old(lv, owner, at) && Sites.old(lv, owner, two));
            Sites.Mark m = Sites.mark(lv, owner, at, true);
            r.check("old chest: plain /robots mine marks exactly the one looked at", m.ok() && Sites.mayUse(lv, owner, at) && !Sites.mayUse(lv, owner, two) && Sites.old(lv, owner, two), m.text());
            r.check("a chest marked for somebody else stays refused and cannot be taken over",
                    !Sites.mayUse(lv, partner, at) && !Sites.mark(lv, partner, at, true).ok() && !Sites.mark(lv, partner, at, false).ok());
            r.check("old chest: your own /robots notmine takes your mark away", Sites.mark(lv, owner, at, false).ok() && !Sites.mayUse(lv, owner, at));
            m = Sites.markLot(lv, owner, at);
            r.check("old chest: /robots mine all marks every old one and says where", m.ok() && Sites.mayUse(lv, owner, at) && Sites.mayUse(lv, owner, two) && m.text().contains("Marked 2 old chests"), m.text());
            r.check("old chest: after the partner's /robots notmine that chest is refused again, the other stays",
                    Sites.mark(lv, partner, two, false).ok() && !Sites.mayUse(lv, owner, two) && !Sites.mayUse(lv, partner, two) && Sites.mayUse(lv, owner, at));
            lv.setBlock(two, Blocks.AIR.defaultBlockState(), 3);
        } finally {
            lv.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
            land.deeds.remove(c);
            land.setDirty();   // or a world saved during the check keeps the test claim
            forget(lv, at, at.east());
        }
    }
}
