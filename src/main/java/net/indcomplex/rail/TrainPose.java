/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.rail;

/** Where every car of a train is (shared by the server hitboxes and the client renderer). Car 0 is at the +s end. */
public final class TrainPose {
    public static final class Car {
        public String type; public double len, x, y, z, yaw, pitch;
        public double[] bF = new double[5], bB = new double[5];   // bogie points (+s end first): x,y,z,yaw,pitch
        public double sCentre;
    }
    private TrainPose() {}

    public static double totalLength(String[] cars) { double t = 0; for (String c : cars) t += Cars.len(c); return t + Math.max(0, cars.length - 1) * Cars.GAP; }

    public static Car[] compute(Track tr, double sc, String[] cars) {
        double total = totalLength(cars);
        Car[] out = new Car[cars.length];
        double off = 0;
        double[] a = new double[5], b = new double[5], m = new double[5];
        for (int k = 0; k < cars.length; k++) {
            Car c = new Car(); c.type = cars[k]; c.len = Cars.len(cars[k]);
            double sCenter = sc + total / 2 - off - c.len / 2;
            c.sCentre = sCenter;
            double bg = Cars.bogie(cars[k]);
            tr.at(sCenter + bg, a); tr.at(sCenter - bg, b); tr.at(sCenter, m);
            System.arraycopy(a, 0, c.bF, 0, 5); System.arraycopy(b, 0, c.bB, 0, 5);
            c.x = (a[0] + b[0]) / 2; c.y = (a[1] + b[1]) / 2; c.z = (a[2] + b[2]) / 2;
            double dx = a[0] - b[0], dz = a[2] - b[2], dy = a[1] - b[1];
            c.yaw = Math.toDegrees(Math.atan2(-dx, dz));
            c.pitch = Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));   // + = nose up
            out[k] = c;
            off += c.len + Cars.GAP;
        }
        return out;
    }
}
