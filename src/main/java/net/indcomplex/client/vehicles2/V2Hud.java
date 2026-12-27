/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.vehicles2;

import net.indcomplex.vehicles.AttackHeli;
import net.indcomplex.vehicles.VehicleBase;
import net.indcomplex.vehicles2.V2;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;

/** Fuel gauge, hull bar, ammo counters and component warnings for the vehicle the player is riding. */
final class V2Hud {
    private V2Hud() {}

    private static void bar(GuiGraphics g, int x, int y, int w, int h, float f, int col, int back) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF0A0A0C);
        g.fill(x, y, x + w, y + h, back);
        int fw = Math.round(w * Math.max(0, Math.min(1, f)));
        if (fw > 0) { g.fill(x, y, x + fw, y + h, col); g.fill(x, y, x + fw, y + 1, 0x55FFFFFF); }
        for (int i = 1; i < 4; i++) g.fill(x + w * i / 4, y, x + w * i / 4 + 1, y + h, 0x66000000);
    }

    private static String key(net.minecraft.client.KeyMapping k) {
        String s = k.getTranslatedKeyMessage().getString();
        return switch (s) { case "Left Button" -> "left"; case "Right Button" -> "right click"; default -> s.replace("Left Control", "L Ctrl"); };
    }
    private static String name(String item) { return net.minecraft.network.chat.Component.translatable("item.indcomplex." + item).getString(); }

    static void render(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || !(mc.player.getVehicle() instanceof VehicleBase v) || v.getControllingPassenger() == null && v.getPassengers().indexOf(mc.player) > 0 && false) return;
        var font = mc.font;
        int w = g.guiWidth(), h = g.guiHeight();
        long t = System.currentTimeMillis();
        List<String[]> ammo = new ArrayList<>();   // label, value, color
        if (V2.maxAmmo(v) > 0) ammo.add(new String[]{V2.ammoLabel(v), String.valueOf(v.ammo()), v.ammo() <= V2.maxAmmo(v) / 10 ? "r" : "w"});
        if (V2.maxAmmo2(v) > 0) ammo.add(new String[]{V2.ammo2Label(v), v.ammo2() + "/" + V2.maxAmmo2(v), v.ammo2() <= 2 ? "r" : "w"});
        if (v instanceof net.indcomplex.vehicles.Fighter f && f.shipMissiles() > 0) ammo.add(new String[]{"ANTI-SHIP", String.valueOf(f.shipMissiles()), "w"});
        if (V2.missiles(v) >= 0 && V2.maxMissiles(v) > 0) ammo.add(new String[]{"MISSILES", String.valueOf(V2.missiles(v)), V2.missiles(v) == 0 ? "r" : "w"});
        // 043 jets: flares, what to load when something is empty, and every key
        net.indcomplex.vehicles.Fighter jet = v instanceof net.indcomplex.vehicles.Fighter fj && fj.maxMissiles() > 0 ? fj : null;
        List<String> tips = new ArrayList<>();
        if (jet != null) {
            boolean free = mc.player.getAbilities().instabuild;
            ammo.add(new String[]{"FLARES", jet.flares() + "/" + jet.maxFlares(), jet.flares() == 0 ? "r" : "w"});
            if (free) for (String[] a : ammo) { a[1] = "no limit"; a[2] = "w"; }
            else {
                if (v.ammo() <= 0) tips.add("!Empty: load " + name("rifle_ammo"));
                if (jet.missiles() <= 0) tips.add("!Empty: load " + name("tactical_missile"));
                if (jet.flares() <= 0) tips.add("!No flares: use an ammo crate");
            }
            var o = mc.options;
            tips.add("Lock: hold an aircraft in the circle");
            tips.add("Cannon: " + key(o.keyAttack) + " / " + key(o.keyUse));
            tips.add("Missile: " + key(net.indcomplex.client.vehicles.VehicleClient.MISSILE) + "   Next target: " + key(net.indcomplex.client.aircombat.JetClient.NEXT));
            tips.add("Flares: " + key(net.indcomplex.client.aircombat.JetClient.FLARES) + "   Brake: " + key(o.keyJump));
            tips.add("Afterburner: hold " + key(o.keySprint));
        }
        List<String> warn = new ArrayList<>();
        if (v.burning()) warn.add("ON FIRE - BAIL OUT");
        if (v.hasDmg(V2.ENG_DEAD)) warn.add("ENGINE OUT"); else if (v.hasDmg(V2.ENG)) warn.add("ENGINE DAMAGED");
        if (v.hasDmg(V2.TRK_L)) warn.add("LEFT TRACK THROWN");
        if (v.hasDmg(V2.TRK_R)) warn.add("RIGHT TRACK THROWN");
        if (v.hasDmg(V2.TAIL)) warn.add("TAIL ROTOR LOST");
        if (v.hasDmg(V2.ROTOR)) warn.add("MAIN ROTOR DAMAGED");
        float frac = v.fuel() / Math.max(1f, v.fuelCap());
        if (v.fuel() <= 0.01f) warn.add(v.takesFuel() ? "OUT OF FUEL" : "BATTERY EMPTY");

        String keys = v instanceof net.indcomplex.vehicles.Helicopter && v.getPassengers().indexOf(mc.player) == 0
                ? "Up: " + mc.options.keyJump.getTranslatedKeyMessage().getString() + "  Down: " + net.indcomplex.client.vehicles.VehicleClient.DOWN.getTranslatedKeyMessage().getString() : "";
        int pw = 132;
        for (String s : tips) pw = Math.max(pw, font.width(s));
        int rows = 2 + ammo.size() + warn.size();
        int ph = 8 + 11 * (2 + ammo.size()) + 11 * warn.size() + 4 + (keys.isEmpty() ? 0 : 11) + 10 * tips.size() + (jet != null ? 5 : 0);
        int x = w - pw - 8, y = h - ph - 30;
        g.fill(x - 4, y - 4, x + pw + 4, y + ph - 2, 0xA0000000);
        g.fill(x - 4, y - 4, x + pw + 4, y - 3, 0xFFB08A20);
        // fuel
        boolean low = frac < 0.15f, blink = (t / 400) % 2 == 0;
        g.drawString(font, v.fuelName(), x, y, low && blink ? 0xFFFF5040 : 0xFFE8B030, false);
        String fs = v.takesFuel() ? (int) v.fuel() + " L  " + Math.round(frac * 100) + "%" : Math.round(frac * 100) + "%";
        g.drawString(font, fs, x + pw - font.width(fs), y, low && blink ? 0xFFFF5040 : 0xFFFFFFFF, false);
        bar(g, x, y + 10, pw, 5, frac, low ? (blink ? 0xFFE03020 : 0xFF802018) : frac < 0.35f ? 0xFFE0A020 : 0xFF40B848, 0xFF22242A);
        // hull
        float hp = v.health() / v.maxHealth();
        g.drawString(font, "HULL", x, y + 18, 0xFFB8C0C8, false);
        String hs = Math.round(hp * 100) + "%";
        g.drawString(font, hs, x + pw - font.width(hs), y + 18, 0xFFFFFFFF, false);
        bar(g, x, y + 28, pw, 4, hp, hp < 0.2f ? 0xFFE03020 : hp < 0.5f ? 0xFFE0A020 : 0xFF7898B0, 0xFF22242A);
        int yy = y + 36;
        for (String[] a : ammo) {
            g.drawString(font, a[0], x, yy, 0xFFB8C0C8, false);
            g.drawString(font, a[1], x + pw - font.width(a[1]), yy, a[2].equals("r") ? ((t / 300) % 2 == 0 ? 0xFFFF5040 : 0xFFA03028) : 0xFFFFFFFF, false);
            yy += 11;
        }
        for (String s : warn) {
            g.drawString(font, s, x, yy, (t / 350) % 2 == 0 ? 0xFFFF4030 : 0xFFFFB030, false);
            yy += 11;
        }
        if (!keys.isEmpty()) g.drawString(font, keys, x, yy, 0xFFB8C0C8, false);
        for (String s : tips) {
            boolean red = s.startsWith("!");
            g.drawString(font, red ? s.substring(1) : s, x, yy + 1, red ? 0xFFFFB030 : 0xFFA8B4C0, false);
            yy += 10;
        }
    }
}
