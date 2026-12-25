package net.indcomplex.cnc;

import net.indcomplex.gcode.*;
import net.minecraft.world.item.ItemStack;

import java.util.Map;

/** Ready-made programs and a helper that cuts a program instantly (used by dev commands and tests). */
public final class CncSamples {
    private CncSamples() {}

    public static String wizard(String template, Map<String, String> params) { return ProgramWizard.generate(template, params); }

    /** Runs the program to completion and wraps the result in a machined_part stack. Null if the program has errors. */
    public static ItemStack cut(MachineKind kind, String material, String name, String program) {
        Simulator s = new Simulator(kind, program);
        if (!s.errors().isEmpty()) return null;
        s.step(1e9);
        ItemStack st = new ItemStack(Cnc.MACHINED_PART.get());
        st.set(Cnc.PART.get(), new PartData(kind.name(), material, name, s.result().encode()));
        return st;
    }

    public static String defaultProgram(MachineKind kind) {
        return kind == MachineKind.LATHE ? ProgramWizard.chessPawn() : ProgramWizard.nameplate("INDC");
    }
}
