/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.cnc;

import net.indcomplex.gcode.MachineKind;
import net.indcomplex.gcode.ProgramWizard;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.*;
import java.util.function.Consumer;

/** Pick a template, fill in its parameters, generate the program into the editor. */
public class WizardScreen extends Screen {
    private record P(String key, String label, String def) {}
    private static final Map<String, List<P>> PARAMS = new HashMap<>();
    static {
        PARAMS.put("Chess pawn", List.of());
        PARAMS.put("Chess rook", List.of());
        PARAMS.put("Knob", List.of(new P("dia", "Diameter mm", "24")));
        PARAMS.put("Stepped shaft", List.of(new P("sections", "Dia,len pairs", "8,12,12,14,16,14,20,10")));
        PARAMS.put("Ring", List.of(new P("od", "Outer dia mm", "22"), new P("id", "Bore dia mm", "14"), new P("width", "Width mm", "8")));
        PARAMS.put("Bullet", List.of());
        PARAMS.put("Rocket", List.of());
        PARAMS.put("Engrave text", List.of(new P("text", "Text", "HELLO")));
        PARAMS.put("Rect pocket", List.of(new P("w", "Width mm", "30"), new P("h", "Height mm", "20"), new P("depth", "Depth mm", "4")));
        PARAMS.put("Star pocket", List.of(new P("points", "Points", "5"), new P("outerr", "Outer radius", "18"), new P("innerr", "Inner radius", "8"), new P("depth", "Depth mm", "3")));
        PARAMS.put("Gear", List.of(new P("teeth", "Teeth", "16"), new P("module", "Module", "2"), new P("thickness", "Thickness mm", "5")));
        PARAMS.put("Nameplate", List.of(new P("text", "Text", "INDC")));
    }

    private final Screen parent;
    private final MachineKind kind;
    private final Consumer<String> onGenerate;
    private final List<String> names;
    private int sel;
    private final List<EditBox> boxes = new ArrayList<>();
    private final List<P> shown = new ArrayList<>();
    private final Map<String, String> kept = new HashMap<>();
    private String error = "";

    public WizardScreen(Screen parent, MachineKind kind, Consumer<String> onGenerate) {
        super(Component.literal("Program wizard"));
        this.parent = parent; this.kind = kind; this.onGenerate = onGenerate;
        this.names = ProgramWizard.templateNames(kind);
    }

    @Override
    protected void init() {
        boxes.clear(); shown.clear();
        String name = names.get(sel);
        int px = width / 2 + 10, y = 56;
        for (P p : PARAMS.getOrDefault(name, List.of())) {
            EditBox b = new EditBox(font, px + 90, y, 120, 16, Component.literal(p.label));
            b.setMaxLength(60);
            b.setValue(kept.getOrDefault(name + "." + p.key, p.def));
            addRenderableWidget(b);
            boxes.add(b); shown.add(p);
            y += 22;
        }
        addRenderableWidget(Button.builder(Component.literal("Generate"), b -> generate()).bounds(width / 2 + 10, height - 40, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> minecraft.setScreen(parent)).bounds(width / 2 + 116, height - 40, 94, 20).build());
    }

    private void remember() {
        for (int i = 0; i < boxes.size(); i++) kept.put(names.get(sel) + "." + shown.get(i).key, boxes.get(i).getValue());
    }

    private void generate() {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i < boxes.size(); i++) m.put(shown.get(i).key, boxes.get(i).getValue());
        try {
            onGenerate.accept(ProgramWizard.generate(names.get(sel), m));
            minecraft.setScreen(parent);
        } catch (RuntimeException e) { error = String.valueOf(e.getMessage()); }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int b) {
        int x0 = width / 2 - 160, y0 = 40;
        if (mx >= x0 && mx <= x0 + 150 && my >= y0) {
            int r = (int) ((my - y0) / 18);
            if (r >= 0 && r < names.size() && r != sel) { remember(); sel = r; rebuildWidgets(); return true; }
        }
        return super.mouseClicked(mx, my, b);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0xFF171A1F);
        g.drawCenteredString(font, "Program wizard - " + (kind == MachineKind.LATHE ? "Lathe" : "Mill"), width / 2, 14, 0xFFFFFFFF);
        int x0 = width / 2 - 160, y0 = 40;
        g.fill(x0 - 2, y0 - 2, x0 + 152, y0 + names.size() * 18 + 2, 0xFF14171B);
        for (int i = 0; i < names.size(); i++) {
            if (i == sel) g.fill(x0, y0 + i * 18, x0 + 150, y0 + i * 18 + 18, 0xFF35618F);
            g.drawString(font, names.get(i), x0 + 6, y0 + i * 18 + 5, 0xFFE6EAF0, false);
        }
        int y = 60;
        for (P p : shown) { g.drawString(font, p.label, width / 2 + 10, y, 0xFFB8C0CC, false); y += 22; }
        if (shown.isEmpty()) g.drawString(font, "No settings - just generate.", width / 2 + 10, 60, 0xFF9AA4B0, false);
        if (!error.isEmpty()) g.drawString(font, error, width / 2 + 10, height - 56, 0xFFFF8A80, false);
        for (var wd : renderables) wd.render(g, mx, my, pt); /* not super.render: it blurs what is already drawn */
    }
}
