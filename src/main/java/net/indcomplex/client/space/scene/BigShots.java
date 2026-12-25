/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.scene;

import net.indcomplex.space.Big;
import net.indcomplex.space.MissionProfile;
import net.indcomplex.space.console.Director;

import java.util.List;
import net.indcomplex.client.space.render.big.PayloadSlot;
import net.indcomplex.space.flight.big.BigPath;

/** The automatic cameras of an Anvil or Argosy webcast, and the extra camera on the tower. Pure, like Director. */
public final class BigShots {
    private BigShots() {}
    /** A camera only big flights have: beside the tower arms. Numbered after Director's. */
    public static final int TOWER = 5;
    public static final String TOWER_NAME = "TOWER";
    /** Automatic only (no buttons): the satellite deployment. Close on the side slot, following the first ones, wide. */
    public static final int SLOT = 6, ROW = 7, WIDE = 8;
    public static final String PAYLOAD_NAME = "PAYLOAD";

    public static Director.Shot pick(String profile, List<MissionProfile.Event> events, double t, boolean satellites) {
        if (t < 0) return shot(Director.PAD, true);
        // a failed flight never reaches "deploy": no payload cameras on it (it still ends with "done")
        satellites = satellites && events.stream().anyMatch(e -> e.name().equals("deploy"));
        String name = "ignition";
        double since = t;
        boolean separated = false;
        for (MissionProfile.Event e : events) {
            if (e.tick() > t) break;
            if (e.name().equals("engine_out")) continue;
            name = e.name();
            since = t - e.tick();
            if (name.equals("separation")) separated = true;
        }
        if (Big.RETURN.equals(profile)) return switch (name) {
            case "ignition" -> shot(Director.CHASE, false);
            // onboard over the flaps, then from alongside, turn and turn about
            case Big.ENTRY -> shot((int) (since / 170) % 2 == 0 ? Director.BOOSTER : Director.CHASE, false);
            case "entry_end" -> shot(since < 90 ? Director.BOOSTER : Director.TRACK, false);
            case Big.ARMS_OPEN -> shot(since < 100 ? TOWER : Director.CHASE, false);
            case Big.FLIP -> shot(since < 60 ? Director.CHASE : Director.PAD, false);
            case "landing_burn" -> shot(since < 130 ? Director.PAD : TOWER, false);
            case Big.ARMS_CLOSE, Big.CATCH, "done" -> shot(TOWER, false);
            case Big.SHIP_LOST -> shot(since < 90 ? Director.TRACK : Director.CHASE, false);
            default -> shot(Director.CHASE, false);
        };
        if (satellites && (name.equals(Big.IN_ORBIT) && since >= BigPath.DEPLOY - BigPath.IN_ORBIT - PayloadSlot.LEAD
                || name.equals("deploy") && since < 60)) return shot(SLOT, false);
        if (satellites && (name.equals("deploy") || name.equals("done")))
            return shot(name.equals("done") ? WIDE : since < 120 ? ROW : since < 190 ? WIDE : since < 250 ? SLOT : WIDE, false);
        boolean held = events.stream().noneMatch(e -> e.name().equals("liftoff"));
        if (held) return shot(Director.PAD, false);
        return switch (name) {
            case "ignition" -> shot(Director.PAD, false);
            case "liftoff" -> shot(since < 170 ? Director.PAD : since < 300 ? Director.TRACK : Director.CHASE, false);
            case "max_q" -> shot(since < 160 ? Director.CHASE : Director.TRACK, false);
            case "meco", Big.HOT_STAGING -> shot(Director.CHASE, false);
            case "separation", Big.BOOSTBACK -> new Director.Shot(Director.CHASE, false, separated && since > 40);
            case Big.ARMS_OPEN -> shot(since < 60 ? Director.BOOSTER : Director.TRACK, true);
            case "landing_burn" -> shot(since < 160 ? Director.BOOSTER : since < 280 ? Director.PAD : TOWER, true);
            case Big.ARMS_CLOSE -> shot(TOWER, true);
            case Big.CATCH -> shot(since < 260 ? TOWER : Director.PAD, true);
            case "booster_lost" -> shot(since < 90 ? Director.PAD : Director.CHASE, since < 90);
            case "ascent_fail" -> shot(Director.TRACK, false);
            default -> shot(Director.CHASE, false);
        };
    }
    private static Director.Shot shot(int camera, boolean booster) { return new Director.Shot(camera, booster, false); }
}
