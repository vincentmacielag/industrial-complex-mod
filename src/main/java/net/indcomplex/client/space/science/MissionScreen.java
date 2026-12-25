/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.science;

import com.mojang.blaze3d.platform.NativeImage;
import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.core.Reg;
import net.indcomplex.space.moon.MoonTravel;
import net.indcomplex.space.moon.terrain.MoonChunkGenerator;
import net.indcomplex.space.science.MoonRegions;
import net.indcomplex.space.science.ScienceNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Moon contracts: offers, open contracts, discoveries and the chart. Everything shown comes from the server. */
public final class MissionScreen extends FitScreen {
    private static final int W = 400, H = 236, ROW_TEXT = 262;
    private static final int BACK = 0xF20E131A, CARD = 0xFF1A222D, LINE = 0xFF2E3A48, WHITE = 0xFFF1F4F7, GREY = 0xFF9FB0C0, GOLD = 0xFFFFD166, BLUE = 0xFF5BC0EB, RED = 0xFFFF8A80, GREEN = 0xFF7BD88F;
    private static final String[] TABS = {"Offers", "My contracts", "Discoveries", "Chart", "Explorers"}, STEP = {"Mission", "Easy", "Skilled", "Hard", "Expert", "Long mission"};
    private static final int[] STEP_COLOR = {0xFF5BC0EB, 0xFF4F9D69, 0xFFB08D2E, 0xFFC0682F, 0xFFB23A48, 0xFF7E57C2};
    private static final ResourceLocation CHART = Reg.id("dynamic/moon_chart");
    private static final int PIX = 150, METRE = 20;
    private static boolean charted;

    private static String owner = "";
    private CompoundTag data = new CompoundTag();
    private int tab, scroll, most, sure = -1;
    private long sureAt;

    private record Hit(int x, int y, int w, int h, Runnable act) {}
    private final List<Hit> hits = new ArrayList<>();
    private int clipTop, clipBottom;

    public MissionScreen() { super(Component.literal("Moon contracts")); }

    static void ask(String act, int id) { PacketDistributor.sendToServer(new ScienceNet.Act(act, owner, id)); }
    public void got(CompoundTag t) {
        data = t;
        if (t.contains("owner")) owner = t.getString("owner");
    }
    @Override protected void init() {
        fit(W + 8, H + 8);
        if (data.isEmpty()) ask("view", 0);
    }
    @Override public void tick() {
        // the clocks and the counts, every five seconds while it is open
        if (minecraft.level != null && minecraft.level.getGameTime() % 100 == 0) ask("view", 0);
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { g.fill(0, 0, width, height, 0x90000000); }

    private int left() { return (width - W) / 2; }
    private int top() { return (height - H) / 2; }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        hits.clear();
        clipTop = Integer.MIN_VALUE;
        clipBottom = Integer.MAX_VALUE;
        int x = left(), y = top();
        g.fill(x, y, x + W, y + H, BACK);
        g.renderOutline(x, y, W, H, LINE);
        g.drawString(font, "Moon", x + 8, y + 7, WHITE);
        int tx = x + 40;
        for (int i = 0; i < TABS.length; i++) {
            int k = i, w = font.width(TABS[i]) + 8;
            button(g, tx, y + 3, w, TABS[i], tab == i ? 0xFF2F6F9F : 0xFF25303D, mx, my, () -> { tab = k; scroll = 0; sure = -1; });
            tx += w + 3;
        }
        button(g, x + W - 46, y + 3, 40, "Back", 0xFF25303D, mx, my, TabletApps::home);
        if (data.isEmpty()) { g.drawString(font, "Asking the mission office...", x + 8, y + 30, GREY); return; }
        if (!data.getBoolean("on")) { wrap(g, "Moon contracts are switched off on this server right now.", x + 8, y + 30, W - 16, GREY); return; }
        String note = data.getString("note");
        int head = y + 22;
        if (tab < 2 || tab == 4) {
            ListTag who = data.getList("owners", Tag.TAG_COMPOUND);
            String name = "";
            int at = 0;
            for (int i = 0; i < who.size(); i++) if (who.getCompound(i).getString("k").equals(data.getString("owner"))) { at = i; name = who.getCompound(i).getString("n"); }
            String label = "For: " + font.plainSubstrByWidth(name, 110) + (who.size() > 1 ? " >" : "");
            String next = who.isEmpty() ? "" : who.getCompound((at + 1) % who.size()).getString("k");
            int w = font.width(label) + 10;
            button(g, x + W - 8 - w, head, w, label, 0xFF25303D, mx, my, () -> { owner = next; scroll = 0; ask("view", 0); });
            wrapTwo(g, note.isEmpty() ? data.getString("rank") : note, x + 8, head + (note.isEmpty() ? 0 : 2), W - 26 - w, note.isEmpty() ? GREY : GOLD);
            list(g, x, y + 45, H - 50, mx, my);
        } else if (tab == 2) {
            ListTag log = data.getList("log", Tag.TAG_COMPOUND);
            g.drawString(font, "Found " + log.size() + " of " + data.getInt("places") + " places. Find more with a Moon Scanner.", x + 8, head + 3, GREY);
            list(g, x, y + 38, H - 43, mx, my);
        } else chart(g, x, y + 22, mx, my);
    }

    private void list(GuiGraphics g, int x, int y, int h, int mx, int my) {
        ListTag l = data.getList(tab == 0 ? "offers" : tab == 1 ? "active" : tab == 4 ? "trips" : "log", Tag.TAG_COMPOUND);
        if (l.isEmpty()) {
            wrap(g, tab == 0 ? "No offers: no country will deal with you today. Raise your standing (Tablet, Standing) or end a contract with its enemy."
                    : tab == 1 ? "No open contracts. Take one under Offers: up to 3 at a time, and 2 long missions." : "Nothing found yet. Fly to the Moon with a Moon Scanner in your hand.", x + 8, y + 6, W - 16, GREY);
            return;
        }
        clip(g, x + 1, y, x + W - 1, y + h);
        clipTop = y;
        clipBottom = y + h;
        int at = y - scroll;
        for (int i = 0; i < l.size(); i++) at += card(g, l.getCompound(i), x + 6, at, mx, my) + 4;
        g.disableScissor();
        most = Math.max(0, at + scroll - y - h);
        scroll = Math.min(scroll, most);
        if (most > 0) {
            int bar = Math.max(12, h * h / (h + most)), by = y + (h - bar) * scroll / most;
            g.fill(x + W - 4, by, x + W - 2, by + bar, 0xFF4A5A6B);
        }
    }
    private int card(GuiGraphics g, CompoundTag c, int x, int y, int mx, int my) {
        int w = W - 14;
        if (tab == 2) {
            List<FormattedCharSequence> t = font.split(Component.literal(c.getString("text")), w - 14);
            int h = 30 + t.size() * 10;
            box(g, x, y, w, h, 0xFF8FA3B5);
            g.drawString(font, c.getString("name"), x + 8, y + 5, WHITE);
            g.drawString(font, c.getString("kind"), x + 14 + font.width(c.getString("name")), y + 5, BLUE);
            g.drawString(font, font.plainSubstrByWidth(c.getString("where") + (c.getString("by").isEmpty() ? "" : ". First found by " + c.getString("by")), w - 14), x + 8, y + 16, GREY);
            for (int i = 0; i < t.size(); i++) g.drawString(font, t.get(i), x + 8, y + 27 + i * 10, WHITE);
            return h;
        }
        if (tab == 4) return trip(g, c, x, y, w, mx, my);
        boolean open = tab == 1;
        String more = open ? c.getString("progress") : c.getString("no");
        List<FormattedCharSequence> t = font.split(Component.literal(c.getString("text")), ROW_TEXT), m = more.isEmpty() ? List.of() : font.split(Component.literal(more), ROW_TEXT);
        int h = Math.max(48, 32 + (t.size() + m.size()) * 10), tier = Math.max(0, Math.min(5, c.getInt("tier")));
        box(g, x, y, w, h, 0xFF000000 | c.getInt("color"));
        g.drawString(font, c.getString("title"), x + 8, y + 5, WHITE);
        int sw = font.width(STEP[tier]) + 8, nx = 14 + font.width(c.getString("title"));
        g.drawString(font, font.plainSubstrByWidth("for " + c.getString("nation"), w - 12 - sw - nx), x + nx, y + 5, GREY);
        g.fill(x + w - 6 - sw, y + 4, x + w - 6, y + 15, STEP_COLOR[tier]);
        g.drawString(font, STEP[tier], x + w - 2 - sw, y + 6, 0xFFFFFFFF, false);
        g.drawString(font, c.getString("pay"), x + 8, y + 16, GOLD);
        g.drawString(font, c.getString("time"), x + 16 + font.width(c.getString("pay")), y + 16, GREY);
        for (int i = 0; i < t.size(); i++) g.drawString(font, t.get(i), x + 8, y + 28 + i * 10, 0xFFD5DEE6);
        for (int i = 0; i < m.size(); i++) g.drawString(font, m.get(i), x + 8, y + 28 + (t.size() + i) * 10, open ? GREEN : RED);
        int id = c.getInt("id"), bx = x + w - 66;
        if (!open) {
            if (more.isEmpty()) button(g, bx, y + h - 19, 60, "Accept", 0xFF2E7D4F, mx, my, () -> ask("accept", id));
            return h;
        }
        boolean asked = sure == id && System.currentTimeMillis() - sureAt < 4000;
        button(g, bx, y + h - 17, 60, asked ? "Sure?" : "Give up", asked ? 0xFFA83232 : 0xFF3A2A30, mx, my, () -> {
            if (sure == id && System.currentTimeMillis() - sureAt < 4000) { sure = -1; ask("drop", id); }
            else { sure = id; sureAt = System.currentTimeMillis(); }
        });
        if (c.getBoolean("handin")) button(g, bx, y + h - 33, 60, "Hand in", 0xFF2E7D4F, mx, my, () -> ask("handin", id));
        return h;
    }

    /** hired explorers and the rover: who is out, and what can be sent */
    private int trip(GuiGraphics g, CompoundTag c, int x, int y, int w, int mx, int my) {
        int id = c.getInt("id");
        String no = c.getString("no");
        List<FormattedCharSequence> t = font.split(Component.literal(c.getString("text")), ROW_TEXT), m = no.isEmpty() ? List.of() : font.split(Component.literal(no), ROW_TEXT);
        int h = Math.max(id < 0 ? 30 : 38, 30 + (t.size() + m.size() - (id < 0 ? 1 : 0)) * 10);
        box(g, x, y, w, h, id < 0 ? GOLD : id < 10 ? BLUE : GREEN);
        g.drawString(font, c.getString("title"), x + 8, y + 5, WHITE);
        int at = y + 16;
        if (id >= 0) { g.drawString(font, c.getString("pay") + ", " + c.getString("time"), x + 8, at, GOLD); at += 11; }
        for (FormattedCharSequence l : t) { g.drawString(font, l, x + 8, at, id < 0 ? GREEN : 0xFFD5DEE6); at += 10; }
        for (FormattedCharSequence l : m) { g.drawString(font, l, x + 8, at, RED); at += 10; }
        if (id < 0 || !no.isEmpty()) return h;
        boolean asked = sure == id && System.currentTimeMillis() - sureAt < 4000;
        button(g, x + w - 66, y + h - 19, 60, asked ? "Sure?" : "Send", asked ? 0xFFA83232 : 0xFF2E7D4F, mx, my, () -> {
            if (sure == id && System.currentTimeMillis() - sureAt < 4000) { sure = -1; ask("send", id); }
            else { sure = id; sureAt = System.currentTimeMillis(); }
        });
        return h;
    }

    // ------------------------------------------------------------------ chart

    private static void makeChart() {
        if (charted) return;
        charted = true;
        NativeImage im = new NativeImage(PIX, PIX, false);
        for (int i = 0; i < PIX; i++) for (int j = 0; j < PIX; j++) {
            int x = MoonTravel.SITE.getX() + (i - PIX / 2) * METRE, z = MoonTravel.SITE.getZ() + (j - PIX / 2) * METRE;
            int lit = Math.max(-34, Math.min(34, (MoonChunkGenerator.height(x, z) - MoonChunkGenerator.height(x - 8, z - 8)) * 7));
            MoonRegions.Region r = MoonRegions.of(x, z);
            int base = r == MoonRegions.Region.POLAR ? 0x8FA9C2 : r == MoonRegions.Region.MARIA ? 0x4C525C : 0x8E8E8A;
            int cr = shade(base >> 16 & 255, lit), cg = shade(base >> 8 & 255, lit), cb = shade(base & 255, lit);
            im.setPixelRGBA(i, j, 0xFF000000 | cb << 16 | cg << 8 | cr);
        }
        Minecraft.getInstance().getTextureManager().register(CHART, new DynamicTexture(im));
    }
    private static int shade(int c, int by) { return Math.max(0, Math.min(255, c + by)); }

    private static final int MAP = 206;
    private int cx(int wx, int x) { return x + MAP / 2 + (wx - MoonTravel.SITE.getX()) * MAP / (PIX * METRE); }
    private int cz(int wz, int y) { return y + MAP / 2 + (wz - MoonTravel.SITE.getZ()) * MAP / (PIX * METRE); }

    private void chart(GuiGraphics g, int x, int y, int mx, int my) {
        makeChart();
        x += 6;
        g.blit(CHART, x, y, MAP, MAP, 0, 0, PIX, PIX, PIX, PIX);
        g.renderOutline(x - 1, y - 1, MAP + 2, MAP + 2, LINE);
        String over = "";
        for (Tag t : data.getList("bases", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            over = mark(g, cx(c.getInt("x"), x), cz(c.getInt("z"), y), c.getBoolean("mine") ? GREEN : 0xFFC9D1D9, 2, mx, my, c.getBoolean("mine") ? "Your base" : "A base", over);
        }
        over = mark(g, cx(MoonTravel.SITE.getX(), x), cz(MoonTravel.SITE.getZ(), y), WHITE, 1, mx, my, "Landing site", over);
        for (Tag t : data.getList("log", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            over = mark(g, cx(c.getInt("x"), x), cz(c.getInt("z"), y), BLUE, 2, mx, my, c.getString("name") + " (" + c.getString("kind") + ")", over);
        }
        for (Tag t : data.getList("active", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (c.contains("tx")) over = mark(g, cx(c.getInt("tx"), x), cz(c.getInt("tz"), y), GOLD, 2, mx, my, c.getString("title"), over);
        }
        if (data.contains("px")) over = mark(g, cx(data.getInt("px"), x), cz(data.getInt("pz"), y), RED, 2, mx, my, "You", over);
        int lx = x + MAP + 8, ly = y + 2, lw = W - MAP - 20;
        g.drawString(font, "Chart of the Moon", lx, ly, WHITE);
        g.drawString(font, "North is up, 3 km across", lx, ly + 11, GREY);
        String[] n = {"You", "Contract, next spot", "Place you found", "Your base", "Other base", "Highlands: soil samples", "Dark plains: basalt cores", "Polar shade: ice cores"};
        int[] c = {RED, GOLD, BLUE, GREEN, 0xFFC9D1D9, 0xFF8E8E8A, 0xFF4C525C, 0xFF8FA9C2};
        for (int i = 0; i < n.length; i++) {
            g.fill(lx, ly + 28 + i * 12, lx + 8, ly + 36 + i * 12, 0xFF000000);
            g.fill(lx + 1, ly + 29 + i * 12, lx + 7, ly + 35 + i * 12, c[i]);
            g.drawString(font, n[i], lx + 13, ly + 28 + i * 12, 0xFFD5DEE6);
        }
        int e = wrap(g, "The far side begins 850 m east of the landing site. Past 1,500 m your radio is lost and you are brought back.", lx, ly + 132, lw, GREY);
        if (!over.isEmpty()) wrap(g, over, lx, e + 6, lw, GOLD);
    }
    private String mark(GuiGraphics g, int x, int y, int color, int r, int mx, int my, String name, String over) {
        g.fill(x - r - 1, y - r - 1, x + r + 2, y + r + 2, 0xFF000000);
        g.fill(x - r, y - r, x + r + 1, y + r + 1, color);
        return Math.abs(mx - x) <= r + 2 && Math.abs(my - y) <= r + 2 ? name : over;
    }

    // ------------------------------------------------------------------ small parts

    private void box(GuiGraphics g, int x, int y, int w, int h, int stripe) {
        g.fill(x, y, x + w, y + h, CARD);
        g.fill(x, y, x + 3, y + h, stripe);
    }
    private void button(GuiGraphics g, int x, int y, int w, String s, int color, int mx, int my, Runnable act) {
        boolean on = mx >= x && mx < x + w && my >= y && my < y + 15 && my >= clipTop && my < clipBottom;
        g.fill(x, y, x + w, y + 15, on ? 0xFF000000 | (color & 0xFEFEFE) / 2 + 0x505050 : color);
        g.drawString(font, s, x + (w - font.width(s)) / 2, y + 4, 0xFFFFFFFF, false);
        hits.add(new Hit(x, Math.max(y, clipTop), w, Math.min(y + 15, clipBottom) - Math.max(y, clipTop), act));
    }
    private int wrap(GuiGraphics g, String s, int x, int y, int w, int color) {
        for (FormattedCharSequence l : font.split(Component.literal(s), w)) { g.drawString(font, l, x, y, color); y += 10; }
        return y;
    }
    private void wrapTwo(GuiGraphics g, String s, int x, int y, int w, int color) {
        List<FormattedCharSequence> l = font.split(Component.literal(s), w);
        for (int i = 0; i < Math.min(2, l.size()); i++) g.drawString(font, l.get(i), x, y + i * 10, color);
    }
    @Override protected boolean click(double mx, double my, int b) {
        for (Hit h : new ArrayList<>(hits)) if (mx >= h.x && mx < h.x + h.w && my >= h.y && my < h.y + h.h) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f));
            h.act.run();
            return true;
        }
        return super.click(mx, my, b);
    }
    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        scroll = Math.max(0, Math.min(most, scroll - (int) (dy * 24)));
        return true;
    }
}
