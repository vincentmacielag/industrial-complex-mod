/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.armor;

import net.indcomplex.armor.Armor;
import net.indcomplex.armor.ArmorTier;
import net.indcomplex.armor.BallisticArmorItem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Power-armor helmet overlay: visor tint, power bar, armor integrity, compass heading, status. Also a green tint with night vision on. */
public class ExoHud implements LayeredDraw.Layer {
    private static final String[] DIRS = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};

    @Override
    public void render(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        Player p = mc.player;
        if (p == null || mc.options.hideGui && !AutoShow.force) return;
        ItemStack head = p.getItemBySlot(EquipmentSlot.HEAD);
        if (!(head.getItem() instanceof BallisticArmorItem h)) return;
        int w = g.guiWidth(), ht = g.guiHeight();
        if (h.tier == ArmorTier.TACTICAL && Armor.nvgOn(head)) {
            g.fill(0, 0, w, ht, 0x2200FF40);
            return;
        }
        if (h.tier != ArmorTier.EXO) return;
        ItemStack chest = p.getItemBySlot(EquipmentSlot.CHEST);
        int energy = chest.getItem() instanceof BallisticArmorItem c && c.tier == ArmorTier.EXO ? Armor.energy(chest) : 0;
        boolean on = energy > 0;
        float pct = energy / (float) Armor.MAX_ENERGY;
        int accent = on ? 0xFF3CE6FF : 0xFF884444;
        var font = mc.font;
        // power bar (left)
        int bx = 26, by = Math.max(ht < 400 ? 74 : ht / 2 - 40, net.indcomplex.client.map.MiniMap.bottom() + 16), bh = Math.max(24, Math.min(80, ht - 140 - by - 14)); // chat sits bottom-left (top about ht-138): keep clear of it
        g.fill(bx - 1, by - 1, bx + 7, by + bh + 1, 0xC0000000);
        int fh = Math.round(bh * pct);
        int col = pct > 0.5f ? 0xFF3CE6FF : pct > 0.2f ? 0xFFFFC832 : 0xFFFF3C3C;
        g.fill(bx, by + bh - fh, bx + 6, by + bh, col);
        for (int i = 1; i < 5; i++) g.fill(bx - 1, by + i * bh / 5, bx + 2, by + i * bh / 5 + 1, 0xFF000000);
        g.drawString(font, "PWR", bx - 2, by - 12, accent, false);
        g.drawString(font, Math.round(pct * 100) + "%", bx + 10, by + bh / 2 - 4, col, false);
        // armor integrity (right)
        int cur = 0, max = 0;
        for (EquipmentSlot s : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack st = p.getItemBySlot(s);
            if (st.getItem() instanceof BallisticArmorItem b && b.tier == ArmorTier.EXO) { cur += st.getMaxDamage() - st.getDamageValue(); max += st.getMaxDamage(); }
            else max += 1;
        }
        float integ = max == 0 ? 0 : cur / (float) max;
        int rx = w - 33;
        g.fill(rx - 1, by - 1, rx + 7, by + bh + 1, 0xC0000000);
        int ih = Math.round(bh * integ);
        g.fill(rx, by + bh - ih, rx + 6, by + bh, 0xFF7CFF6A);
        g.drawString(font, "ARM", rx - 6, by - 12, 0xFF7CFF6A, false);
        String it = Math.round(integ * 100) + "%";
        g.drawString(font, it, rx - 4 - font.width(it), by + bh / 2 - 4, 0xFF7CFF6A, false);
        // compass strip (top centre)
        float yaw = Mth.wrapDegrees(p.getYRot());
        int cx = w / 2, cy = 24;
        g.fill(cx - 60, cy - 2, cx + 60, cy + 10, 0x80000000);
        for (int d = -60; d <= 60; d++) {
            float a = Mth.wrapDegrees(yaw + d);
            int x = cx + d;
            int r = Math.round(a);
            if (Math.floorMod(r, 45) == 0 && d == Math.round(Mth.wrapDegrees(r - yaw))) {
                String s = DIRS[Math.floorMod(r / 45, 8)];
                g.drawString(font, s, x - font.width(s) / 2, cy, accent, false);
            } else if (Math.floorMod(r, 15) == 0 && d % 5 == 0) g.fill(x, cy + 4, x + 1, cy + 8, 0x90FFFFFF);
        }
        g.fill(cx, cy - 4, cx + 1, cy - 1, 0xFFFFFFFF);
        // status next to the power bar (right of it, never over chat, crosshair, hotbar, health or the top-right clock)
        boolean full = true;
        for (EquipmentSlot s : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET})
            if (!(p.getItemBySlot(s).getItem() instanceof BallisticArmorItem b && b.tier == ArmorTier.EXO)) full = false;
        g.drawString(font, on ? "ONLINE" : "NO POWER", bx + 10, by + bh / 2 + 6, accent, false);
        int linkState = full ? 1 : 0;
        if (linkState != lastLink) { lastLink = linkState; linkShownAt = System.currentTimeMillis(); }
        if (System.currentTimeMillis() - linkShownAt < 5000)
            g.drawCenteredString(font, full ? "Frame: full set" : "Frame: partial", cx, cy + 28, full ? 0xFF7CFF6A : 0xFFFFC832);
        suitPanel(g, mc, p, full, on);
        if (pct < 0.2f) {   // one line under the compass (the lower screen has chat, item name, action bar, health)
            String msg = on ? "Suit power low: keep a Power Cell in your inventory or use a Charging Station"
                    : "No power (armor still protects): carry a Power Cell or use a Charging Station";
            int maxW = w - 20;
            var lines = font.split(Component.literal(msg), maxW);
            int ly = cy + 14;
            for (var l : lines) { g.drawCenteredString(font, l, cx, ly, on ? 0xFFFFC832 : 0xFFFF8080); ly += 10; }
        }
    }
    private static int lastLink = -1; private static long linkShownAt;

    private static void suitPanel(GuiGraphics g, Minecraft mc, Player p, boolean full, boolean powered) {
        var font = mc.font;
        long now = p.level().getGameTime();
        int x = g.guiWidth() - 224, y = 84, lh = 9;
        g.fill(x - 3, y - 2, x + 146, y + 9 * lh + 10, 0x90000000);
        if (!full) { g.drawString(font, "ABILITIES: need full exo set", x, y, 0xFF999999, false); return; }
        if (!powered) { g.drawString(font, "ABILITIES: no power", x, y, 0xFFFF8080, false); return; }
        boolean on = net.indcomplex.armor.SuitClientState.on;
        g.drawString(font, "POWER ARMOR  [" + SuitClient.TOGGLE.getTranslatedKeyMessage().getString() + "] " + (on ? "ON" : "OFF"), x, y, on ? 0xFF3CE6FF : 0xFFFF8080, false);
        y += lh + 1;
        String jumpKey = mc.options.keyJump.getTranslatedKeyMessage().getString();
        int ch = net.indcomplex.armor.SuitClientState.charge;
        String jumpState = ch > 0 ? "CHARGING " + Math.round(100f * ch / net.indcomplex.armor.SuitAbilities.JUMP_FULL_TICKS) + "%" : cd(net.indcomplex.armor.SuitClientState.jump - now);
        line(g, font, x, y, "Jump (hold " + jumpKey + ")", jumpState, ch > 0 ? 0xFFFFC832 : -1, on); y += lh;
        line(g, font, x, y, "Thrust (" + jumpKey + " in air)", net.indcomplex.armor.SuitClientState.dblUsed ? "HOVER (hold)" : cd(net.indcomplex.armor.SuitClientState.dbl - now), -1, on); y += lh;
        line(g, font, x, y, "Pound (sneak in air)", cd(net.indcomplex.armor.SuitClientState.slam - now), -1, on); y += lh;
        y += 0;
        String[] names = {"Blaster", "Missiles", "Minigun", "Grenades"};
        int mods = net.indcomplex.armor.SuitAbilities.mods(p.getItemBySlot(EquipmentSlot.CHEST));
        int sel = net.indcomplex.armor.SuitClientState.sel;
        g.drawString(font, "Weapon [" + SuitClient.CYCLE.getTranslatedKeyMessage().getString() + "] switch  [" + SuitClient.FIRE.getTranslatedKeyMessage().getString() + "] fire", x, y, 0xFF3CE6FF, false); y += lh;
        int gren = 0;
        for (ItemStack it : ((Player) p).getInventory().items) if (it.is(net.indcomplex.armor.SuitAbilities.GRENADE_40MM.get())) gren += it.getCount();
        for (int i = 0; i < 4; i++) {
            boolean have = i < 2 || (mods & (i == 2 ? 1 : 2)) != 0;
            String st = !have ? "not installed" : i == 0 ? cd(net.indcomplex.armor.SuitClientState.blaster - now) : i == 1 ? cd(net.indcomplex.armor.SuitClientState.missile - now) + " [" + SuitClient.MISSILES.getTranslatedKeyMessage().getString() + "]"
                    : i == 2 ? "READY (hold)" : gren <= 0 ? "no ammo" : cd(net.indcomplex.armor.SuitClientState.grenade - now) + " x" + gren;
            line(g, font, x, y, (sel == i ? "> " : "  ") + names[i], st, !have ? 0xFF666666 : sel == i ? -1 : 0xFFAAAAAA, on);
            y += lh;
        }
    }
    private static String cd(long ticks) { return ticks <= 0 ? "READY" : String.format("%.1fs", ticks / 20.0); }
    private static void line(GuiGraphics g, net.minecraft.client.gui.Font font, int x, int y, String label, String state, int forced, boolean on) {
        boolean ready = state.startsWith("READY") || state.startsWith("HOVER");
        int col = !on ? 0xFF777777 : forced != -1 ? forced : ready ? 0xFF7CFF6A : 0xFFFFC832;
        g.drawString(font, label, x, y, on ? 0xFFDDDDDD : 0xFF777777, false);
        g.drawString(font, state, x + 108, y, col, false);
    }

    public static final class AutoShow { public static boolean force = false; }
}
