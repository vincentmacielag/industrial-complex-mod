/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.construct;

import net.indcomplex.business.BizData;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.EconData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.UUID;

/** 040 paths2: "/indc check buildpayer": a stopped building order pays back the account that paid, and an upgrade survives a restart. */
final class PayerCheck {
    private PayerCheck() {}
    private static final UUID ID = new UUID(0x0402L, 2);
    private static final String FIRM = "buildpayer-check";
    private static final int AT = 26000;

    static void run(Checks.Report r) {
        ServerLevel ow = r.server.overworld();
        PropertyData pd = PropertyData.get(ow);
        BizData bd = BizData.get(r.server);
        EconData ed = EconData.get(r.server);
        var p = FakePlayerFactory.get(ow, new com.mojang.authlib.GameProfile(ID, "BuildPayer"));
        Claim deed = new Claim(Claim.Kind.DEED, -4020);
        deed.x0 = AT; deed.z0 = AT; deed.x1 = AT + 63; deed.z1 = AT + 63; deed.owner = ID; deed.ownerName = "BuildPayer";
        pd.deeds.add(deed);
        var firm = new BizData.Biz();
        firm.id = FIRM; firm.name = "Build Payer Check"; firm.balance = 5_000_000; firm.members.put(ID, BizData.OWNER);
        bd.biz.put(FIRM, firm);
        for (int x = AT - 16 >> 4; x <= AT + 80 >> 4; x++) for (int z = AT - 16 >> 4; z <= AT + 80 >> 4; z++) ow.setChunkForced(x, z, true);
        r.after(60, () -> {
            ConstructData live = ConstructData.get(ow);
            int first = live.nextId;
            try {
                ed.add(ID, 1_000_000 - ed.balance(ID), "check", 0);
                bd.payAs.put(ID, FIRM);
                var res = Jobs.order(p, "bastion_works", "barracks", 0, 0, 0, AT + 32, AT + 32, false, false);
                if (!r.check("the company pays for a building", res.error() == null && firm.balance == 5_000_000 - res.price() && res.price() > 0, "" + res.error())) return;
                bd.payAs.remove(ID);
                ConstructData.Site s = restart(ow, live, res.site().id);
                r.check("the order keeps its price, its payer and what will stand", s.paid == res.price() && FIRM.equals(s.payer) && s.record != null && s.record.equals(res.site().record));
                long back = Jobs.cancel(p, s.id).price();
                r.check("stopped: the money goes back to the company, none to him", back > 0 && firm.balance == 5_000_000 - res.price() + back && ed.balance(ID) == 1_000_000,
                        firm.balance + " / " + ed.balance(ID) + " back " + back);
                bd.payAs.put(ID, FIRM);
                var two = Jobs.order(p, "bastion_works", "barracks", 0, 0, 0, AT + 32, AT + 32, false, false);
                bd.payAs.remove(ID); bd.biz.remove(FIRM);
                long back2 = two.error() == null ? Jobs.cancel(p, two.site().id).price() : 0;
                r.check("the company closed since: the money goes to him", back2 > 0 && ed.balance(ID) == 1_000_000 + back2, two.error() + " " + ed.balance(ID));

                // an upgrade: the old building stays on the books when the job is stopped after a restart
                String what = Catalogue.pieces().stream().filter(x -> x.fort() && x.tiers() > 1).map(Catalogue.Piece::id).findFirst().orElse("");
                var small = Jobs.order(p, "bastion_works", what, 0, 0, 0, AT + 32, AT + 32, true, true);
                var up = small.error() != null ? small : Jobs.upgrade(p, small.site().id, true);
                if (!r.check("a " + what + " is upgraded", up.error() == null, "" + up.error())) return;
                ConstructData.Site u = restart(ow, live, up.site().id);
                r.check("the replaced building is saved with the upgrade", u.carry != null && u.carry.id == small.site().id && u.carry.done && u.carry.pos.equals(small.site().pos));
                Jobs.cancel(p, u.id);
                r.check("upgrade stopped after a restart: the old building is on the books again", live.sites.containsKey(small.site().id) && !live.sites.containsKey(u.id));
                up = Jobs.upgrade(p, small.site().id, true);
                if (!r.check("it can be upgraded again", up.error() == null, "" + up.error())) return;
                u = restart(ow, live, up.site().id);
                int stands = u.record.size();
                Jobs.apply(ow, u, u.pos.size());
                Jobs.finish(ow, u);
                r.check("finished after a restart, the record lists the whole building", u.done && u.pos.size() == stands && u.carry == null, u.pos.size() + " of " + stands);
            } finally {
                for (var s : new java.util.ArrayList<>(live.sites.values())) if (ID.equals(s.owner)) {
                    for (var q : s.pos) if (q.getY() > s.floorY) ow.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 18);
                    live.sites.remove(s.id);
                }
                live.setDirty();
                bd.payAs.remove(ID); bd.biz.remove(FIRM); bd.setDirty();
                pd.deeds.remove(deed); pd.setDirty();
                ed.bal.remove(ID); ed.setDirty();
                for (int x = AT - 16 >> 4; x <= AT + 80 >> 4; x++) for (int z = AT - 16 >> 4; z <= AT + 80 >> 4; z++) ow.setChunkForced(x, z, false);
                r.done();
            }
        });
    }

    /** the job as it comes back from the saved file, in place of the running one */
    private static ConstructData.Site restart(ServerLevel ow, ConstructData live, int id) {
        ConstructData.Site s = ConstructData.load(live.save(new CompoundTag(), ow.registryAccess()), ow.registryAccess()).sites.get(id);
        live.sites.put(id, s);
        return s;
    }
}
