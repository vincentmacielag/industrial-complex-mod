/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.airdef;

import net.indcomplex.client.news.BuyUi;
import net.indcomplex.client.news.FitScreen;
import net.indcomplex.economy.Money;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

final class AirSpotsScreen extends FitScreen {
    private static final int W = 380, H = 236, MX = 6, MY = 20, MW = 172, MH = 156, PX = 184, PW = 190;
    private static final Map<String, String> DOES = Map.of(
            "radar_dish", "Sees 240 blocks, all round. Needs power.",
            "array_radar", "Western. Sees 640 blocks, +-60 deg. Own power.",
            "sam_launcher", "4 small missiles, 160 blocks. 230 with radar.",
            "missile_battery", "Western. 8 interceptors, 420 blocks. Needs Array Radar.",
            "sam_radar_e", "Eastern Stolb. Sees 480 blocks, +-55 deg, weaker stealth/low-alt.",
            "sam_long_e", "Eastern Stolb. 4 fast vertical missiles, 440 blocks. Needs Stolb Radar.");
    private static final Map<String, Integer> COLOR = Map.of("free", 0xFF4ADE80, "taken", 0xFF38BDF8, "building", 0xFFFBBF24, "blocked", 0xFFF87171, "gone", 0xFF6B7280, "unknown", 0xFF9CA3AF);
    private final Screen back;
    private final BuyUi ui = new BuyUi();
    private CompoundTag st = new CompoundTag();
    private int picked, account, tick;
    private boolean easternTab;
    private String item = "";

    AirSpotsScreen(Screen back) { super(Component.literal("Air defense spots")); this.back = back; }

    void apply(CompoundTag t) {
        // an answer without words must not wipe the last sentence away
        if (t.getString("say").isEmpty() && t.getInt("claim") == st.getInt("claim")) { t.putString("say", st.getString("say")); t.putBoolean("ok", st.getBoolean("ok")); }
        if (t.getInt("claim") != st.getInt("claim")) ui.forget();
        st = t;
        ui.answered();
        if (spot() == null) for (Tag x : list()) if (((CompoundTag) x).getString("state").equals("free")) { picked = ((CompoundTag) x).getInt("n"); break; }
        if (spot() == null && !list().isEmpty()) picked = list().getCompound(0).getInt("n");
    }

    private ListTag list() { return st.getList("list", Tag.TAG_COMPOUND); }
    private CompoundTag spot() { for (Tag x : list()) if (((CompoundTag) x).getInt("n") == picked) return (CompoundTag) x; return null; }
    private boolean building() { for (Tag x : list()) if (((CompoundTag) x).getString("state").equals("building")) return true; return false; }
    private void send(String action, CompoundTag t) { t.putInt("claim", st.getInt("claim")); AirDefClient.ask(action, t); }

    @Override public void tick() { if (++tick % 40 == 0 && building()) send("spots", new CompoundTag()); }
    @Override protected void init() { fit(W, H); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(back); }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderTransparentBackground(g);
        int x = (width - W) / 2, y = (height - H) / 2;
        ui.frame();
        AirDefClient.picked = picked;
        g.fill(x, y, x + W, y + H, BuyUi.BG); g.renderOutline(x, y, W, H, BuyUi.EDGE);
        g.drawString(font, BuyUi.cut(font, "AIR DEFENSE SPOTS  " + st.getString("name"), 190), x + 6, y + 6, BuyUi.ACC, false);
        ui.button(g, font, x + W - 98, y + 3, 72, 14, "Look again", !st.getBoolean("busy") && st.getString("why").isEmpty(), BuyUi.TXT, mx, my, () -> { CompoundTag t = new CompoundTag(); t.putBoolean("again", true); send("spots", t); });
        int hall = st.getInt("hall");
        if (hall != 0 && net.indcomplex.core.Lanes.on("turnkey")) ui.button(g, font, x + W - 180, y + 3, 78, 14, "Furnish room", true, BuyUi.TXT, mx, my, () -> net.indcomplex.client.turnkey.install.EquipScreen.open("s" + hall));
        ui.button(g, font, x + W - 22, y + 3, 16, 14, "x", true, BuyUi.TXT, mx, my, this::onClose);
        String no = st.getString("why");
        if (!no.isEmpty()) {
            BuyUi.text(g, font, no, x + 20, y + 60, W - 40, 5, BuyUi.WARN);
            return;
        }
        plan(g, x + MX, y + MY, mx, my);
        side(g, x + PX, y + MY, mx, my);
        String say = st.getString("say");
        if (!say.isEmpty()) BuyUi.text(g, font, say, x + 6, y + 206, W - 12, 3, st.getBoolean("ok") ? BuyUi.GOOD : BuyUi.BAD);
        else BuyUi.text(g, font, "Pick a number, pick what to put there, then buy. The crew levels the ground and sets it up. If it cannot be finished you get your money back" + (hall != 0 ? "." : ", except for ground already levelled. A Command Center Hall (Builders app) adds a control room you can furnish."), x + 6, y + 206, W - 12, 3, BuyUi.DIM);
    }

    private void plan(GuiGraphics g, int x, int y, int mx, int my) {
        g.fill(x, y, x + MW, y + MH, 0xFF0C1410); g.renderOutline(x, y, MW, MH, BuyUi.EDGE);
        int[] land = st.getIntArray("land"), built = st.getIntArray("built"), units = st.getIntArray("units");
        if (land.length < 4) return;
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (int i = 0; i + 3 < land.length; i += 4) { x0 = Math.min(x0, land[i]); z0 = Math.min(z0, land[i + 1]); x1 = Math.max(x1, land[i + 2]); z1 = Math.max(z1, land[i + 3]); }
        // big land: only the part with the numbers and the control room, or the numbers would be too small to tell apart
        int a0 = Integer.MAX_VALUE, b0 = Integer.MAX_VALUE, a1 = Integer.MIN_VALUE, b1 = Integer.MIN_VALUE;
        for (Tag t : list()) { int px = ((CompoundTag) t).getInt("x"), pz = ((CompoundTag) t).getInt("z"); a0 = Math.min(a0, px - 14); b0 = Math.min(b0, pz - 14); a1 = Math.max(a1, px + 14); b1 = Math.max(b1, pz + 14); }
        if (a1 > a0) {
            for (int i = 0; i + 4 < built.length; i += 5) if (built[i + 4] == 1) { a0 = Math.min(a0, built[i] - 5); b0 = Math.min(b0, built[i + 1] - 5); a1 = Math.max(a1, built[i + 2] + 5); b1 = Math.max(b1, built[i + 3] + 5); }
            x0 = Math.max(x0, a0); z0 = Math.max(z0, b0); x1 = Math.min(x1, a1); z1 = Math.min(z1, b1);
        }
        clip(g, x + 1, y + 1, x + MW - 1, y + MH - 1);
        double s = Math.min((MW - 8.0) / (x1 - x0 + 1), (MH - 8.0) / (z1 - z0 + 1));
        double ox = x + (MW - (x1 - x0 + 1) * s) / 2 - x0 * s, oz = y + (MH - (z1 - z0 + 1) * s) / 2 - z0 * s;
        for (int i = 0; i + 3 < land.length; i += 4) box(g, ox, oz, s, land[i], land[i + 1], land[i + 2], land[i + 3], 0xFF1B3324, 0xFF3F7A55);
        for (int i = 0; i + 4 < built.length; i += 5) box(g, ox, oz, s, built[i], built[i + 1], built[i + 2], built[i + 3], built[i + 4] == 1 ? 0xFF1E4E6B : 0xFF3A4452, built[i + 4] == 1 ? BuyUi.ACC : 0xFF6B7684);
        for (Tag t : list()) {
            CompoundTag c = (CompoundTag) t;
            int n = c.getInt("n"), px = (int) (ox + (c.getInt("x") + 0.5) * s), pz = (int) (oz + (c.getInt("z") + 0.5) * s), r = Math.max(6, (int) (8.5 * s));
            int col = COLOR.getOrDefault(c.getString("state"), 0xFF9CA3AF);
            g.fill(px - r, pz - r, px + r, pz + r, col & 0x00FFFFFF | (n == picked ? 0xB0000000 : 0x50000000));
            g.renderOutline(px - r, pz - r, 2 * r, 2 * r, n == picked ? 0xFFFFFFFF : col);
            String label = String.valueOf(n);
            g.drawString(font, label, px - font.width(label) / 2, pz - 4, 0xFFFFFFFF, true);
        }
        for (int i = 0; i + 1 < units.length; i += 2) { int px = (int) (ox + units[i] * s), pz = (int) (oz + units[i + 1] * s); g.fill(px - 1, pz - 1, px + 2, pz + 2, 0xFFFB923C); }
        g.disableScissor();
        String note = st.getBoolean("busy") ? "Looking at the ground..." : st.getString("none");
        if (!note.isEmpty()) BuyUi.text(g, font, note, x + 4, y + 4, MW - 8, 6, BuyUi.WARN);
        g.drawString(font, "green = free, blue = taken", x, y + MH + 4, BuyUi.DIM, false);
        g.drawString(font, "yellow = crew, red = blocked", x, y + MH + 14, BuyUi.DIM, false);
        plan = new double[]{x, y, ox, oz, s};
    }
    /** where the plan was drawn last: left, top, and how land turns into pixels */
    private double[] plan;
    private void box(GuiGraphics g, double ox, double oz, double s, int x0, int z0, int x1, int z1, int fill, int edge) {
        int a = (int) (ox + x0 * s), b = (int) (oz + z0 * s), c = Math.max(a + 2, (int) (ox + (x1 + 1) * s)), d = Math.max(b + 2, (int) (oz + (z1 + 1) * s));
        g.fill(a, b, c, d, fill); g.renderOutline(a, b, c - a, d - b, edge);
    }

    private void side(GuiGraphics g, int x, int y, int mx, int my) {
        CompoundTag s = spot();
        if (s == null) { g.drawString(font, st.getBoolean("busy") ? "One moment." : "No spot to pick here.", x, y + 4, BuyUi.DIM, false); return; }
        String state = s.getString("state");
        g.drawString(font, "Spot " + picked + " at " + s.getInt("x") + ", " + s.getInt("z"), x, y, COLOR.getOrDefault(state, BuyUi.TXT), false);
        if (!state.equals("free")) {
            int h = BuyUi.text(g, font, s.getString("why"), x, y + 14, PW, 8, BuyUi.TXT);
            if (state.equals("building")) {
                long base = s.getLong("base");
                ui.buy(g, font, x, y + 22 + h, PW, 16, "Call the crew off", "stop" + base, s.getLong("back"), true, mx, my, () -> { CompoundTag t = new CompoundTag(); t.putLong("base", base); send("spotstop", t); });
                g.drawString(font, "You get back " + Money.fmt(s.getLong("back")), x, y + 42 + h, BuyUi.DIM, false);
            }
            return;
        }
        // Clean West / East filter tabs so all 6 systems fit neatly without overflow
        ui.button(g, font, x, y + 11, 93, 12, "Western / Standard", true, !easternTab ? BuyUi.ACC : BuyUi.DIM, mx, my, () -> { easternTab = false; ui.forget(); });
        ui.button(g, font, x + 97, y + 11, 93, 12, "Eastern (Stolb)", true, easternTab ? BuyUi.ACC : BuyUi.DIM, mx, my, () -> { easternTab = true; ui.forget(); });
        long price = 0;
        int row = y + 25;
        for (Tag t : st.getList("prices", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            String id = c.getString("item");
            boolean isEast = id.equals("sam_radar_e") || id.equals("sam_long_e");
            boolean isWestOnly = id.equals("array_radar") || id.equals("missile_battery");
            if (easternTab ? isWestOnly : isEast) continue;
            long all = c.getLong("list") + c.getLong("fee") + s.getLong("work");
            boolean mine = id.equals(item), hov = mx >= x && mx < x + PW && my >= row && my < row + 27;
            if (mine) price = all;
            ui.button(g, font, x, row, PW, 27, "", true, BuyUi.TXT, mx, my, () -> { item = id; ui.forget(); });
            g.fill(x, row, x + PW, row + 27, mine ? 0xFF23415A : hov ? BuyUi.BTN_HI : BuyUi.PANEL);
            if (mine) g.renderOutline(x, row, PW, 27, BuyUi.ACC);
            String cost = Money.fmt(all);
            g.drawString(font, cost, x + PW - 4 - font.width(cost), row + 2, BuyUi.GOOD, false);
            g.drawString(font, BuyUi.cut(font, BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id)).getDescription().getString(), PW - 14 - font.width(cost)), x + 4, row + 2, BuyUi.TXT, false);
            BuyUi.text(g, font, DOES.getOrDefault(id, ""), x + 4, row + 11, PW - 8, 2, BuyUi.DIM);
            row += 29;
        }
        long work = s.getLong("work");
        g.drawString(font, BuyUi.cut(font, "Setting up included" + (work > 0 ? ", " + Money.fmt(work) + " for levelling" : ", ground is flat"), PW), x, row + 1, BuyUi.DIM, false);
        ListTag pay = st.getList("pay", Tag.TAG_COMPOUND);
        if (pay.isEmpty()) return;
        CompoundTag from = pay.getCompound(account % pay.size());
        ui.button(g, font, x, row + 12, PW, 14, "From: " + from.getString("name") + " (" + Money.fmt(from.getLong("has")) + ")", pay.size() > 1, BuyUi.TXT, mx, my, () -> { account++; ui.forget(); });
        boolean can = !item.isEmpty() && from.getLong("has") >= price;
        long cost = price;
        ui.buy(g, font, x, row + 29, PW, 16, item.isEmpty() ? "Pick a unit above first" : can ? "Buy for " + Money.fmt(cost) : "Not enough money on this account", "spot" + picked + item + from.getString("id"), cost, can, mx, my, () -> {
            CompoundTag t = new CompoundTag();
            t.putInt("n", picked); t.putString("item", item); t.putString("biz", from.getString("id")); t.putLong("price", cost);
            send("spotbuy", t);
        });
    }

    @Override protected boolean click(double mx, double my, int b) {
        if (plan != null && mx >= plan[0] && mx < plan[0] + MW && my >= plan[1] && my < plan[1] + MH) {
            double r = Math.max(6, 8.5 * plan[4]) + 1, best = r;   // numbers can overlap on a big plot: the nearest one is meant
            int n = 0;
            for (Tag t : list()) {
                CompoundTag c = (CompoundTag) t;
                double d = Math.max(Math.abs(plan[2] + (c.getInt("x") + 0.5) * plan[4] - mx), Math.abs(plan[3] + (c.getInt("z") + 0.5) * plan[4] - my));
                if (d <= best) { best = d; n = c.getInt("n"); }
            }
            if (n != 0) { picked = n; ui.forget(); return true; }
        }
        return ui.click(mx, my) || super.click(mx, my, b);
    }
}
