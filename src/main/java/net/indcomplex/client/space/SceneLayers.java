/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space;

import com.mojang.blaze3d.vertex.PoseStack;
import net.indcomplex.space.Flight;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Drawing shared by the world view and the video feed. RENDER registers layers (ids "vehicles", "pieces", "plume");
 * RENDER calls render() from the level render event (feed=false), FEED calls it for its own camera (feed=true).
 * The pose stack is camera-relative: a layer translates by (world position - view.camera()).
 */
public final class SceneLayers {
    private SceneLayers() {}
    /** flight: the flight a feed is showing (null in the world view: draw everything). t: its time (live or replay). light: packed. */
    public record View(PoseStack pose, MultiBufferSource buffers, Vec3 camera, boolean feed, Flight flight, double t, float partial, int light) {}
    public interface Layer { void draw(View v); }
    private static final Map<String, Layer> ALL = new LinkedHashMap<>();
    public static synchronized void register(String id, Layer l) { ALL.put(id, l); }
    public static void render(View v) { for (Layer l : ALL.values()) l.draw(v); }
}
