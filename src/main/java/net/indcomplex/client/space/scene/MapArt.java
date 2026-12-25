/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.scene;

import net.indcomplex.space.Flight;
import net.indcomplex.space.MissionProfile;
import net.indcomplex.space.Profiles;
import net.indcomplex.space.console.Orbits;

import java.util.Collection;

/** The flat planet map with pads and ground tracks, drawn the same on a screen and on a wall panel. */
public final class MapArt {
    private MapArt() {}
    public interface Painter { void fill(float x0, float y0, float x1, float y1, int argb); }

    private static final int[] TRACK = {0xFFFFC44D, 0xFF6EE7FF, 0xFFFF7AB6, 0xFF9CFF7A, 0xFFFFFFFF, 0xFFC4A0FF};

    public static void draw(Painter p, float x, float y, float w, float h, Collection<Flight> flights, long now) {
        p.fill(x, y, x + w, y + h, 0xFF0D2A45);
        float cell = Math.max(3, w / 90);
        for (float px = 0; px < w; px += cell) for (float py = 0; py < h; py += cell) {
            double lon = (px + cell / 2) / w * 360 - 180, lat = 75 - (py + cell / 2) / h * 150;
            if (Orbits.land(lat, lon)) p.fill(x + px, y + py, x + Math.min(w, px + cell), y + Math.min(h, py + cell), 0xFF2F5A36);
        }
        for (int i = -2; i <= 2; i++) line(p, x, y + h / 2 + i * h / 5, w, 0x40FFFFFF);
        int n = 0;
        for (Flight f : flights) {
            int colour = TRACK[n++ % TRACK.length];
            double[] pad = Orbits.mapSpot(f.mountPos.getX(), f.mountPos.getZ());
            if ((f.profile.equals(Profiles.ORBIT) || f.profile.equals(net.indcomplex.space.Big.ASCENT)) && f.state != Flight.State.ABORTED && f.state != Flight.State.FAILED) {
                MissionProfile mp = Profiles.get(f.profile);
                int deploy = 0;
                if (mp != null) for (MissionProfile.Event e : mp.events(f)) if (e.name().equals("deploy")) deploy = e.tick();
                double since = now - f.startTick - deploy;
                Orbits.Orbit o = Orbits.of(f.payload);
                double span = Orbits.TURN_TICKS * 1.5;
                for (double k = 0; k <= span; k += 30) {
                    double[] a = Orbits.track(o, pad[1], Math.max(0, since) + k - (since > 0 ? span / 2 : 0));
                    dot(p, x, y, w, h, a, 0.6f, (colour & 0xFFFFFF) | 0x90000000);
                }
                if (since > 0) dot(p, x, y, w, h, Orbits.track(o, pad[1], since), 2.2f, colour);
            }
            dot(p, x, y, w, h, pad, 1.8f, f.active() && now / 10 % 2 == 0 ? 0xFFFF4040 : colour);
        }
    }

    private static void line(Painter p, float x, float y, float w, int argb) { p.fill(x, y, x + w, y + 0.6f, argb); }

    private static void dot(Painter p, float x, float y, float w, float h, double[] latLon, float r, int argb) {
        float px = x + (float) ((latLon[1] + 180) / 360 * w), py = y + (float) ((75 - latLon[0]) / 150 * h);
        px = Math.max(x + r, Math.min(x + w - r, px));
        py = Math.max(y + r, Math.min(y + h - r, py));
        p.fill(px - r, py - r, px + r, py + r, argb);
    }
}
