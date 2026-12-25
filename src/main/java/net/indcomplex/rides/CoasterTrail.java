/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rides;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** The path a front car has just taken. The cars behind it sit on this line, so they cannot leave it or each other. */
public final class CoasterTrail {
    public record Node(Vec3 at, float yaw, float pitch, double s) {}
    static final double KEEP = 60;
    private final List<Node> nodes = new ArrayList<>();

    void clear() { nodes.clear(); }
    public boolean empty() { return nodes.isEmpty(); }
    public double head() { return nodes.isEmpty() ? 0 : nodes.get(nodes.size() - 1).s; }

    /** how far back the line reaches */
    public double length() { return nodes.isEmpty() ? 0 : head() - nodes.get(0).s; }

    public void add(Vec3 at, float yaw, float pitch) {
        if (nodes.isEmpty()) { nodes.add(new Node(at, yaw, pitch, 0)); return; }
        Node last = nodes.get(nodes.size() - 1);
        if (at.distanceToSqr(last.at) < 0.0004) return;
        // going back the way it came: take the line in instead of laying it twice
        while (nodes.size() >= 2) {
            last = nodes.get(nodes.size() - 1);
            Vec3 before = nodes.get(nodes.size() - 2).at, seg = last.at.subtract(before);
            if (at.subtract(before).dot(seg) >= seg.lengthSqr()) break;
            nodes.remove(nodes.size() - 1);
        }
        last = nodes.get(nodes.size() - 1);
        nodes.add(new Node(at, yaw, pitch, last.s + at.distanceTo(last.at)));
        while (nodes.size() > 2 && head() - nodes.get(1).s > KEEP) nodes.remove(0);
    }

    /** the spot `back` blocks behind the head, or null when the line is not that long yet */
    public Node at(double back) {
        double s = head() - back;
        if (nodes.isEmpty() || s < nodes.get(0).s - 1e-6) return null;
        for (int i = nodes.size() - 1; i > 0; i--) {
            Node a = nodes.get(i - 1), b = nodes.get(i);
            if (a.s <= s) {
                double f = b.s - a.s < 1e-6 ? 0 : (s - a.s) / (b.s - a.s);
                return new Node(a.at.lerp(b.at, f), b.yaw, a.pitch + (float) f * net.minecraft.util.Mth.wrapDegrees(b.pitch - a.pitch), s);
            }
        }
        return nodes.get(0);
    }
}
