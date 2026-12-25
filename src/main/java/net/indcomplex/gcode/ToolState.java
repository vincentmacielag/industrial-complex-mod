package net.indcomplex.gcode;

/**
 * Snapshot of the tool. Coordinates are stock coordinates:
 * lathe: x = radius from the spindle axis (mm), y = 0, z = program Z (0 = stock face, negative into stock);
 * mill: x,y = mm from the stock's minimum corner (x right, y back), z = program Z (0 = top face).
 */
public final class ToolState {
    public final double x, y, z;
    public final int tool;
    public final boolean spindleOn, rapid, cutting;

    public ToolState(double x, double y, double z, int tool, boolean spindleOn, boolean rapid, boolean cutting) {
        this.x = x; this.y = y; this.z = z; this.tool = tool;
        this.spindleOn = spindleOn; this.rapid = rapid; this.cutting = cutting;
    }

    @Override public String toString() {
        return String.format("T%d (%.2f, %.2f, %.2f)%s%s%s", tool, x, y, z,
                spindleOn ? " S-ON" : "", rapid ? " RAPID" : "", cutting ? " CUT" : "");
    }
}
