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
import org.joml.Vector3f;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The surroundings the video camera sees, by id. "earth" is built in. A later moon or orbit scene registers here and a
 * flight asks for it with reveal "scene". backdrop() is drawn first without depth (sky, planet), terrain() with depth;
 * both get camera-relative coordinates with the view already set.
 */
public final class Scenes {
    private Scenes() {}
    /**
     * eye: camera in world coordinates. height: how high the camera looks to be above the ground, in drawn units.
     * altM: altitude for the sky colour. baseY: ground level at the pad. day: 0 night to 1 noon.
     */
    public record Frame(Flight flight, double eyeX, double eyeY, double eyeZ, double height, double altM, double baseY, float day, Vector3f look) {}
    public interface Scene {
        void backdrop(Frame f);
        default void terrain(Frame f) {}
    }
    private static final Map<String, Scene> ALL = new LinkedHashMap<>();
    public static synchronized void register(String id, Scene s) { ALL.put(id, s); }
    public static Scene get(String id) {
        Scene s = ALL.get(id);
        return s != null ? s : ALL.get("earth");
    }
    static { register("earth", new EarthScene()); }
}
