package net.minecraft.util;

public final class Mth {
    public static final float DEG_TO_RAD = (float) Math.PI / 180;
    public static float sin(float v) { return (float) Math.sin(v); }
    public static float cos(float v) { return (float) Math.cos(v); }
    public static float sqrt(float v) { return (float) Math.sqrt(v); }
    public static float clamp(float v, float a, float b) { return Math.max(a, Math.min(b, v)); }
    public static float lerp(float t, float a, float b) { return a + (b - a) * t; }
}
