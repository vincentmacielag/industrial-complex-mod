/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.cnc;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Lists <gamedir>/cnc_programs/*.nc and loads one into the editor. */
public class FileScreen extends Screen {
    private final Screen parent;
    private final Consumer<String[]> onLoad; // {name, text}
    private final List<Path> files = new ArrayList<>();
    private int scroll;
    private String error = "";

    public FileScreen(Screen parent, Consumer<String[]> onLoad) {
        super(Component.literal("Load program file"));
        this.parent = parent; this.onLoad = onLoad;
    }

    public static Path dir() {
        Path d = Minecraft.getInstance().gameDirectory.toPath().resolve("cnc_programs");
        if (!Files.isDirectory(d)) {
            try {
                Files.createDirectories(d);
                write(d.resolve("sample_pawn.nc"), net.indcomplex.gcode.ProgramWizard.chessPawn());
                write(d.resolve("sample_nameplate.nc"), net.indcomplex.gcode.ProgramWizard.nameplate("INDC"));
            } catch (IOException ignored) { }
        }
        return d;
    }

    private static void write(Path p, String s) throws IOException { Files.writeString(p, s, StandardCharsets.UTF_8); }

    public static void save(String name, String text) throws IOException {
        String fn = name.replaceAll("[^A-Za-z0-9_\\- ]", "").trim().replace(' ', '_');
        if (fn.isEmpty()) fn = "program";
        write(dir().resolve(fn + ".nc"), text);
    }

    @Override
    protected void init() {
        files.clear();
        try (var s = Files.list(dir())) {
            s.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".nc")).sorted().forEach(files::add);
        } catch (IOException e) { error = e.getMessage(); }
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> minecraft.setScreen(parent)).bounds(width / 2 - 40, height - 28, 80, 20).build());
    }

    private int rowAt(double mx, double my) {
        int x0 = width / 2 - 120, y0 = 40;
        if (mx < x0 || mx > x0 + 240 || my < y0) return -1;
        int r = (int) ((my - y0) / 14) + scroll;
        return r >= 0 && r < files.size() && (my - y0) / 14 < 14 ? r : -1;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int b) {
        int r = rowAt(mx, my);
        if (r >= 0) {
            try {
                String name = files.get(r).getFileName().toString().replaceAll("(?i)\\.nc$", "");
                onLoad.accept(new String[]{name, Files.readString(files.get(r), StandardCharsets.UTF_8)});
                minecraft.setScreen(parent);
            } catch (IOException e) { error = "Could not read: " + e.getMessage(); }
            return true;
        }
        return super.mouseClicked(mx, my, b);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll = Math.max(0, Math.min(Math.max(0, files.size() - 14), scroll - (int) Math.signum(dy)));
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0xFF171A1F);
        g.drawCenteredString(font, "Load program file", width / 2, 12, 0xFFFFFFFF);
        g.drawCenteredString(font, dir().toString(), width / 2, 25, 0xFF8A94A0);
        int x0 = width / 2 - 120, y0 = 40;
        g.fill(x0 - 2, y0 - 2, x0 + 242, y0 + 14 * 14 + 2, 0xFF14171B);
        int hov = rowAt(mx, my);
        for (int i = 0; i < 14 && i + scroll < files.size(); i++) {
            int idx = i + scroll;
            if (idx == hov) g.fill(x0, y0 + i * 14, x0 + 240, y0 + i * 14 + 14, 0xFF35618F);
            g.drawString(font, files.get(idx).getFileName().toString(), x0 + 4, y0 + i * 14 + 3, 0xFFE6EAF0, false);
        }
        if (files.isEmpty()) g.drawString(font, "No .nc files yet - drop some into the folder above.", x0 + 4, y0 + 4, 0xFF9AA4B0, false);
        if (!error.isEmpty()) g.drawCenteredString(font, error, width / 2, height - 42, 0xFFFF8A80);
        for (var wd : renderables) wd.render(g, mx, my, pt); /* not super.render: it blurs what is already drawn */
    }
}
