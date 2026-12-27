/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class InsideHook {
    private InsideHook() {}
    public static boolean allowed(FleetShip s, Player p) { return NavyRules.allowed(s, p); }
    public static boolean open(FleetShip s, ServerPlayer p, int tab) { return s.ops.open(p, tab); }
    public static double turnRate(FleetShip s) { return s.turnRate(); }
    public static int crew(FleetShip s) { return s.ops.crew & 0x7F; }
    public static boolean hasMedic(FleetShip s) { return s.ops.has(ShipOps.MEDIC); }
    public static boolean hasFlightOps(FleetShip s) { return s.ops.has(ShipOps.FLIGHTOPS); }
    public static void hireForTest(FleetShip s, int roles) { s.ops.crew = roles; }
    public static int fires(FleetShip s) { return s.ops.fire; }
    public static void lessFire(FleetShip s) { if (s.ops.fire > 0) s.fires(--s.ops.fire); }
    /** Opens or shuts a roller door, boat bay or crane by one step, as a click on it does. */
    public static void stepDoor(FleetShip s, int i) { s.setDoor(i, (s.door(i) + 1) % (s.fleet().doors.get(i).stages() + 1)); }
    public static void setDoor(FleetShip s, int i, int steps) { s.setDoor(i, steps); }
    public static void seen(FleetShip s) { if (s.level() instanceof ServerLevel l && s.owned() && !s.sinking()) FleetData.get(l.getServer()).seen(s); }
    public static boolean aboard(ShipGeo g, double[] lp) { return DeckPhysics.inGravZone(g, lp); }
    /** Rounds for the weapons first..last out of a chest into the magazines. Returns what was loaded, "" = nothing. */
    public static String load(FleetShip s, Container c, int first, int last) {
        StringBuilder t = new StringBuilder();
        for (int w = first; w <= last; w++) {
            int want = s.ops.room(w), got = 0;
            for (int i = 0; i < c.getContainerSize() && got < want; i++) {
                ItemStack st = c.getItem(i);
                if (!st.is(ShipOps.item(w))) continue;
                got += c.removeItem(i, Math.min(want - got, st.getCount())).getCount();
            }
            if (got > 0) { s.ops.add(w, got); t.append(t.isEmpty() ? "" : ", ").append(got).append(" ").append(new ItemStack(ShipOps.item(w)).getHoverName().getString()); }
        }
        return t.toString();
    }
}
