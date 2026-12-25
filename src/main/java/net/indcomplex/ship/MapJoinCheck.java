/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.ship;

import java.util.UUID;
import net.indcomplex.cargo.Places;
import net.indcomplex.core.Checks;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.Contracts;
import net.indcomplex.map.NationMap;
import net.minecraft.core.BlockPos;

/** Shipping points of the mapjoin check: a contract whose goods have arrived does not expire, and Valemont's outport. */
public final class MapJoinCheck {
    private MapJoinCheck() {}

    public static void run(Checks.Report r) {
        var sv = r.server;
        ContractBoard b = ContractBoard.get(sv);
        ShipData d = ShipData.get(sv);
        var c = new ContractBoard.Contract();
        c.id = -7001; c.kind = ContractBoard.BID; c.state = ContractBoard.S_AWARDED; c.item = "minecraft:iron_ingot"; c.qty = 1;
        c.issuer = ""; c.deliverBy = Bank.now(sv) - 10;
        var s = new ShipData.Shipment();
        s.id = -7001; s.kind = 1; s.contractId = c.id; s.owner = new UUID(70, 1); s.stage = ShipData.ARRIVED;
        b.contracts.add(c);
        d.list.add(s);
        try {
            Contracts.tick(sv);
            r.check("goods arrived, owner offline: the contract stays awarded after its deadline", c.state == ContractBoard.S_AWARDED, c.state);
            d.list.remove(s);
            Contracts.tick(sv);
            r.check("no goods there: the contract fails at its deadline", c.state == ContractBoard.S_FAILED, c.state);
        } finally {
            d.list.remove(s);
            b.contracts.remove(c);
            d.setDirty(); b.setDirty();
        }
        Reach.Place h = Reach.mapHarbour(NationMap.get(), 63, new BlockPos(1440, 70, -1010), Reach.HARBOUR_NEAR_CONTRACT, null);
        r.check("at 1440 -1010 a cargo ship has a harbour (Valemont outport)", h != null && h.pos().getX() == Places.VALEMONT_PORT_X && h.pos().getZ() == Places.VALEMONT_PORT_Z, h);
    }
}
