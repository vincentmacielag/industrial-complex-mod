/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.arsenal;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.arsenal.ArsItems;
import net.indcomplex.arsenal.ArsNet;
import net.indcomplex.arsenal.Attach;
import net.indcomplex.defense.GunItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Gunsmith bench: rotating 3D preview of the held gun and one row of choices per slot. Choices are sent to the server. */
public class BenchScreen extends Screen {
    private static final int PW = 360, PH = 214;
    private int left, top;
    private final List<Button> buttons = new ArrayList<>();
    private final long start = System.currentTimeMillis();

    public BenchScreen() { super(Component.translatable("gui.indcomplex.bench.title")); }

    private static String nice(String id) {
        if (id.isEmpty()) return "None";
        StringBuilder b = new StringBuilder();
        for (String w : id.split("_")) b.append(b.length() > 0 ? " " : "").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return b.toString().replace("Sight", "").replace("Module", "").trim();
    }

    @Override
    protected void init() {
        left = (width - PW) / 2; top = (height - PH) / 2;
        buttons.clear();
        int x0 = left + 186;
        int y = top + 34;
        row(x0, y, 0, "Optic", List.of("", "red_dot_sight", "holo_sight", "scope_4x", "scope_8x")); y += 32;
        row(x0, y, 1, "Muzzle", List.of("", "suppressor", "compensator")); y += 32;
        row(x0, y, 2, "Underbarrel", List.of("", "vertical_grip", "laser_module")); y += 32;
        row(x0, y, 3, "Magazine", List.of("0", "1")); y += 32;
        row(x0, y, 4, "Camo", Attach.CAMOS);
    }

    private void row(int x, int y, int cat, String label, List<String> values) {
        int bw = cat == 4 ? 24 : cat == 3 ? 78 : 62;
        if (cat == 0) bw = 30;
        int gx = x;
        for (String v : values) {
            String text = cat == 3 ? (v.equals("1") ? "Extended" : "Standard") : cat == 4 ? v.substring(0, Math.min(2, v.length())).toUpperCase() : (v.isEmpty() ? "None" : shortName(v));
            if (cat == 4 && v.equals("none")) text = "--";
            final String val = cat == 4 && v.equals("none") ? "none" : v;
            Button b = Button.builder(Component.literal(text), btn -> PacketDistributor.sendToServer(new ArsNet.BenchAction(cat, val))).bounds(gx, y + 10, bw, 16).build();
            addRenderableWidget(b); buttons.add(b);
            gx += bw + 2;
        }
    }
    private static String shortName(String id) {
        return switch (id) {
            case "red_dot_sight" -> "Red";
            case "holo_sight" -> "Holo";
            case "scope_4x" -> "4x";
            case "scope_8x" -> "8x";
            case "suppressor" -> "Suppr.";
            case "compensator" -> "Comp.";
            case "vertical_grip" -> "Grip";
            case "laser_module" -> "Laser";
            default -> nice(id);
        };
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {}

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderTransparentBackground(g);
        Minecraft mc = Minecraft.getInstance();
        g.fill(left - 2, top - 2, left + PW + 2, top + PH + 2, 0xFF101418);
        g.fill(left, top, left + PW, top + PH, 0xF0262B32);
        g.fill(left + 4, top + 22, left + 176, top + PH - 4, 0xFF171A1F);
        g.fill(left + 180, top + 22, left + PW - 4, top + PH - 4, 0xFF1E2228);
        g.drawString(font, "GUNSMITH BENCH", left + 8, top + 7, 0xFFE8C040, true);

        ItemStack st = mc.player == null ? ItemStack.EMPTY : mc.player.getMainHandItem();
        if (!(st.getItem() instanceof GunItem gi)) {
            g.drawCenteredString(font, "Hold a gun in your main hand to fit attachments.", left + PW / 2, top + PH / 2, 0xFFFFFFFF);
            super.render(g, mx, my, pt);
            return;
        }
        Attach a = Attach.of(st);
        g.drawString(font, st.getHoverName(), left + 10, top + 28, 0xFFFFFFFF, true);
        // 3D preview
        long ms = System.currentTimeMillis() - start;
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(left + 90, top + 112, 200);
        float S = 135f;
        ps.scale(S, -S, S);
        ps.mulPose(Axis.XP.rotationDegrees(-12));
        ps.mulPose(Axis.YP.rotationDegrees(ms / 28f % 360));
        Lighting.setupFor3DItems();
        var model = mc.getItemRenderer().getModel(st, mc.level, mc.player, 0);
        mc.getItemRenderer().render(st, ItemDisplayContext.FIXED, false, ps, g.bufferSource(), 0xF000F0, OverlayTexture.NO_OVERLAY, model);
        g.flush();
        ps.popPose();
        Lighting.setupFor3DItems();
        // labels + selection marks
        int y = top + 34;
        String[] labels = {"OPTIC", "MUZZLE", "UNDERBARREL", "MAGAZINE", "CAMO"};
        String[] cur = {nice(a.optic()), nice(a.muzzle()), nice(a.under()), a.extMag() ? "Extended" : "Standard", nice(a.camo().equals("none") ? "" : a.camo()).replace("None", "Factory")};
        for (int i = 0; i < 5; i++) {
            g.drawString(font, labels[i], left + 186, y, 0xFF8090A0, false);
            g.drawString(font, cur[i], left + 186 + 90, y, 0xFFE8C040, false);
            y += 32;
        }
        mark(g, a);
        boolean creative = mc.player != null && mc.player.getAbilities().instabuild;
        g.drawString(font, creative ? "Creative: attachments are free." : "Attachments come from your items.", left + 186, top + PH - 16, 0xFF707A86, false);
        super.render(g, mx, my, pt);
    }

    private void mark(GuiGraphics g, Attach a) {
        String[] sel = {a.optic(), a.muzzle(), a.under(), a.extMag() ? "1" : "0", a.camo()};
        int[] counts = {5, 3, 3, 2, 7};
        int idx = 0;
        for (int c = 0; c < 5; c++) {
            for (int i = 0; i < counts[c]; i++, idx++) {
                if (idx >= buttons.size()) return;
                String val = switch (c) {
                    case 0 -> List.of("", "red_dot_sight", "holo_sight", "scope_4x", "scope_8x").get(i);
                    case 1 -> List.of("", "suppressor", "compensator").get(i);
                    case 2 -> List.of("", "vertical_grip", "laser_module").get(i);
                    case 3 -> List.of("0", "1").get(i);
                    default -> Attach.CAMOS.get(i);
                };
                if (val.equals(sel[c])) {
                    Button b = buttons.get(idx);
                    g.fill(b.getX() - 1, b.getY() - 1, b.getX() + b.getWidth() + 1, b.getY(), 0xFFE8C040);
                    g.fill(b.getX() - 1, b.getY() + b.getHeight(), b.getX() + b.getWidth() + 1, b.getY() + b.getHeight() + 1, 0xFFE8C040);
                    g.fill(b.getX() - 1, b.getY(), b.getX(), b.getY() + b.getHeight(), 0xFFE8C040);
                    g.fill(b.getX() + b.getWidth(), b.getY(), b.getX() + b.getWidth() + 1, b.getY() + b.getHeight(), 0xFFE8C040);
                }
            }
        }
    }
}
