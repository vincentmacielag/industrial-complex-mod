/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.graphics;

import net.indcomplex.IndComplex;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * The only class that talks to the shader loader (Iris), and only through its public API (net.irisshaders.iris.api.v0), looked up by name:
 * without Iris nothing here is ever loaded, and a changed API turns this off instead of breaking the game.
 */
final class IrisLink {
    private static MethodHandle inUse, config, apply, shadow;
    static final boolean OK = find();

    private IrisLink() {}

    private static boolean find() {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi"), cfg = Class.forName("net.irisshaders.iris.api.v0.IrisApiConfig");
            var l = MethodHandles.publicLookup();
            Object it = l.findStatic(api, "getInstance", MethodType.methodType(api)).invoke();
            inUse = l.findVirtual(api, "isShaderPackInUse", MethodType.methodType(boolean.class)).bindTo(it).asType(MethodType.methodType(boolean.class));
            shadow = l.findVirtual(api, "isRenderingShadowPass", MethodType.methodType(boolean.class)).bindTo(it).asType(MethodType.methodType(boolean.class));
            config = l.findVirtual(api, "getConfig", MethodType.methodType(cfg)).bindTo(it).asType(MethodType.methodType(Object.class));
            apply = l.findVirtual(cfg, "setShadersEnabledAndApply", MethodType.methodType(void.class, boolean.class)).asType(MethodType.methodType(void.class, Object.class, boolean.class));
            return true;
        } catch (Throwable t) {
            IndComplex.LOG.warn("Graphics: Iris is installed but its API was not found, shader packs are treated as off: {}", t.toString());
            return false;
        }
    }

    static boolean inUse() {
        if (!OK) return false;
        try { return (boolean) inUse.invokeExact(); } catch (Throwable t) { return false; }
    }

    static boolean shadowPass() {
        if (!OK) return false;
        try { return (boolean) shadow.invokeExact(); } catch (Throwable t) { return false; }
    }

    /** Shaders on or off with the pack that is already chosen, applied at once. */
    static boolean enable(boolean on) {
        if (!OK) return false;
        try { apply.invokeExact((Object) config.invokeExact(), on); return true; } catch (Throwable t) { return false; }
    }
}
