/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.guide;

import net.indcomplex.client.news.TabletApps;
import net.indcomplex.guide.GuideIndex;
import net.indcomplex.client.property.RealtyClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.item.ItemStack;
import net.minecraft.util.FormattedCharSequence;

import java.util.*;

public class GuideScreen extends net.indcomplex.client.news.FitScreen {
    private static final int TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, AMBER = 0xFFFBBF24, BTN = 0xFF2C3A4E, BTN_HI = 0xFF3D5270,
            GO = 0xFF1E7B4C, GO_HI = 0xFF27A064, ROW_SEL = 0xFF22344F, ROW_HI = 0xFF1A2A42, LINK = 0xFF7CB7FF;

    private record Zone(int x, int y, int w, int h, Runnable r) {}
    private record Line(String text, int color, int indent, float scale, int gapAfter, Runnable click, net.minecraft.world.item.Item icon) {
        Line(String text, int color, int indent, float scale, int gapAfter) { this(text, color, indent, scale, gapAfter, null, null); }
        Line(String text, int color, int indent, float scale, int gapAfter, Runnable click) { this(text, color, indent, scale, gapAfter, click, null); }
    }

    private static boolean howTab;               // false = Next steps
    private static String selStep = "";
    private static String selPage = "";          // "" = the manual's start page
    private static String lastSearch = "";
    private static final Set<String> openSections = new HashSet<>();
    private static final Deque<String> history = new ArrayDeque<>();

    private static GuideIndex.Book book;
    private static Object bookFor;
    private String resultsFor;
    private List<GuideIndex.Page> results = List.of();
    private int barY, barH, maxList;
    private boolean dragBar, reveal = true;

    private final List<Zone> zones = new ArrayList<>();
    private int px, py, pw, ph, listScroll, detailScroll, live;
    private int listX, listY, listW, listH, detX, detY, detW, detH;
    private EditBox search;

    private GuideScreen() { super(Component.literal("Guide")); }

    public static GuideScreen make(String page) { prepare(page); return new GuideScreen(); }
    public static void open(String page) { Minecraft.getInstance().setScreen(make(page)); }

    /** Opens the manual with this text in the search box (for a search box elsewhere, e.g. the Tablet home screen). */
    public static void openSearch(String query) {
        howTab = true; selPage = ""; lastSearch = query == null ? "" : query; history.clear();
        Minecraft.getInstance().setScreen(new GuideScreen());
    }

    /** Built once per world (and language); the recipes are the ones the server sent. */
    private static GuideIndex.Book book() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        Object key = List.of(System.identityHashCode(mc.level.getRecipeManager()), mc.getLanguageManager().getSelected(), net.indcomplex.core.Lanes.state());
        if (book == null || !key.equals(bookFor)) {
            long t0 = System.currentTimeMillis();
            book = GuideIndex.build(mc.level.getRecipeManager(), mc.level.registryAccess(), mc.level.getDayTime() / 24000L, null);
            bookFor = key;
            net.indcomplex.IndComplex.LOG.info("guide: manual built, {} pages in {} ms", book.byKey.size(), System.currentTimeMillis() - t0);
        }
        return book;
    }

    /** page: steps | steps:<id> | howto | topic:<id> | place:<id> | indcomplex:<item> | a topic id. */
    private static void prepare(String page) {
        if (page == null || page.isBlank() || page.equals("steps")) { howTab = false; selStep = ""; }
        else if (page.startsWith("steps:")) { howTab = false; selStep = page.substring(6); }
        else if (page.equals("howto")) { howTab = true; }
        else { howTab = true; selPage = page.indexOf(':') < 0 ? "topic:" + page : page; lastSearch = ""; history.clear(); }
        if (!howTab && selStep.isEmpty()) selStep = firstUndone();
    }
    private static String firstUndone() {
        for (GuideClient.Step s : GuideClient.steps()) if (!GuideClient.DONE.contains(s.id())) return s.id();
        List<GuideClient.Step> l = GuideClient.steps();
        return l.isEmpty() ? "" : l.get(0).id();
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    @Override protected void init() {
        fit(320, 236);   // smaller windows draw the whole screen smaller
        pw = Math.min(width - 14, 430); ph = Math.min(height - 14, 262);
        px = (width - pw) / 2; py = (height - ph) / 2;
        search = new EditBox(font, px + pw - 128, py + 17, 122, 13, Component.literal("Search"));
        search.setHint(Component.literal("Search everything...").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        search.setValue(lastSearch);
        search.setResponder(v -> { lastSearch = v; listScroll = 0; });
        search.setBordered(true);
        search.setVisible(howTab);
        addRenderableWidget(search);
        if (howTab) setInitialFocus(search);
        GuideClient.request("opened");   // before "state", or the answer still says first=true
        GuideClient.request("state");
        GuideClient.first = false;
        GuideClient.shown = true;
    }

    @Override public void tick() { if (++live > 100) { live = 0; GuideClient.request("state"); } }

    @Override public boolean keyPressed(int key, int sc, int mod) {
        if (key == 256) { TabletApps.home(); return true; }
        if (howTab && key == 257 && !results.isEmpty()) { show(results.get(0).key); return true; }
        return super.keyPressed(key, sc, mod);
    }

    private boolean in(int mx, int my, int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    private void zone(int x, int y, int w, int h, Runnable r) { zones.add(new Zone(x, y, w, h, r)); }

    private void button(GuiGraphics g, int mx, int my, int x, int y, int w, int h, String label, boolean go, Runnable r) {
        boolean hov = in(mx, my, x, y, w, h);
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF000000);
        g.fill(x, y, x + w, y + h, go ? (hov ? GO_HI : GO) : (hov ? BTN_HI : BTN));
        g.drawString(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2 + 1, 0xFFFFFFFF, false);
        zone(x, y, w, h, r);
    }

    private String clip(String s, int w) { return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - font.width("..")) + ".."; }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        zones.clear();
        g.fill(px - 2, py - 2, px + pw + 2, py + ph + 2, 0xFF05080D);
        g.fillGradient(px, py, px + pw, py + ph, 0xFF16263F, 0xFF0B1220);
        // status bar
        g.fill(px, py, px + pw, py + 13, 0xFF0C1016);
        g.drawString(font, "< Home", px + 6, py + 3, in(mx, my, px, py, 44, 13) ? TEXT : AMBER, false);
        zone(px, py, 44, 13, TabletApps::home);
        g.drawCenteredString(font, "Guide", px + pw / 2, py + 3, DIM);
        int nDone = 0, total = GuideClient.steps().size();
        for (GuideClient.Step s : GuideClient.steps()) if (GuideClient.DONE.contains(s.id())) nDone++;
        String prog = nDone + "/" + total + " steps done";
        g.drawString(font, prog, px + pw - 6 - font.width(prog), py + 3, nDone == total ? GREEN : TEXT, false);
        // tabs
        tab(g, mx, my, px + 6, "Next steps", !howTab, () -> { howTab = false; listScroll = detailScroll = 0; if (selStep.isEmpty()) selStep = firstUndone(); search.setVisible(false); });
        tab(g, mx, my, px + 90, "Manual", howTab, () -> { howTab = true; listScroll = detailScroll = 0; search.setVisible(true); setFocused(search); });
        listX = px + 6; listY = py + 36; listW = Math.max(150, Math.min(180, pw * 46 / 100)); listH = ph - 42;
        detX = listX + listW + 6; detY = py + 36; detW = px + pw - 6 - detX; detH = ph - 42;
        g.fill(listX - 1, listY - 1, listX + listW + 1, listY + listH + 1, 0xFF0A1220);
        g.fill(detX - 1, detY - 1, detX + detW + 1, detY + detH + 1, 0xFF0A1220);
        if (howTab) { drawManual(g, mx, my); } else { drawSteps(g, mx, my); }
        super.draw(g, mx, my, pt);
    }

    private void tab(GuiGraphics g, int mx, int my, int x, String label, boolean on, Runnable r) {
        int w = 78, y = py + 17;
        boolean hov = in(mx, my, x, y, w, 15);
        g.fill(x, y, x + w, y + 15, on ? 0xFF2563EB : hov ? BTN_HI : BTN);
        g.drawCenteredString(font, label, x + w / 2, y + 4, 0xFFFFFFFF);
        zone(x, y, w, 15, r);
    }

    // ------------------------------------------------------------------ Next steps

    private void drawSteps(GuiGraphics g, int mx, int my) {
        List<GuideClient.Step> list = GuideClient.steps();
        String next = firstUndone();
        int rowH = 16, visible = listH / rowH;
        listScroll = Math.max(0, Math.min(listScroll, Math.max(0, list.size() - visible)));
        stepBar.off = listScroll;
        stepBar.set(list.size(), visible);
        clip(g, listX, listY, listX + listW, listY + listH);
        for (int i = 0; i < list.size(); i++) {
            int y = listY + (i - listScroll) * rowH;
            if (y + rowH < listY || y > listY + listH) continue;
            GuideClient.Step s = list.get(i);
            boolean done = GuideClient.DONE.contains(s.id()), sel = s.id().equals(selStep), isNext = s.id().equals(next) && !done;
            boolean hov = in(mx, my, listX, y, listW, rowH);
            g.fill(listX, y, listX + listW, y + rowH - 1, sel ? ROW_SEL : hov ? ROW_HI : 0x00000000);
            if (isNext) g.fill(listX, y, listX + 2, y + rowH - 1, AMBER);
            int bx = listX + 5, by = y + 3;
            g.fill(bx, by, bx + 9, by + 9, done ? GREEN : 0xFF3A4B66);
            if (!done) g.fill(bx + 1, by + 1, bx + 8, by + 8, 0xFF0F1826);
            else g.drawString(font, "\u2713", bx + 1, by + 1, 0xFF06220F, false);
            g.drawString(font, clip((i + 1) + ". " + s.title(), listW - 22), listX + 18, y + 4, done ? DIM : isNext ? AMBER : TEXT, false);
            if (in(mx, my, listX, listY, listW, listH)) zone(listX, y, listW, rowH, () -> { selStep = s.id(); detailScroll = 0; });
        }
        g.disableScissor();
        stepBar.bar(g, listX + listW - 3, listY, listH);
        if (list.isEmpty()) g.drawString(font, "Guide texts missing.", listX + 6, listY + 6, DIM, false);
        // detail
        GuideClient.Step cur = null;
        for (GuideClient.Step s : list) if (s.id().equals(selStep)) cur = s;
        if (cur == null) return;
        final GuideClient.Step st = cur;
        boolean done = GuideClient.DONE.contains(st.id());
        List<Line> lines = new ArrayList<>();
        lines.add(new Line(st.title(), 0xFFFFFFFF, 0, 1.25f, 3));
        lines.add(new Line(done ? "Done. Reward paid: $" + st.reward() : "Reward when done: $" + st.reward(), done ? GREEN : AMBER, 0, 1f, 5));
        lines.add(new Line("Why", DIM, 0, 1f, 1));
        lines.add(new Line(st.why(), TEXT, 0, 1f, 5));
        lines.add(new Line("How", DIM, 0, 1f, 1));
        for (int i = 0; i < st.how().size(); i++) lines.add(new Line((i + 1) + ". " + st.how().get(i), TEXT, 8, 1f, 2));
        int btnH = 18;
        boolean canGo = !st.where().equals("none") && GuideClient.WP.containsKey(st.where());
        int bodyH = detH - (canGo ? btnH + 6 : 0);
        drawLines(g, lines, detX + 4, detY + 4, detW - 8, bodyH - 4, mx, my);
        if (canGo) button(g, mx, my, detX + 4, detY + detH - btnH - 3, 130, btnH, "Show me the way", true, () -> go(st.where(), st.title()));
        if (!done && st.id().equals(next) && detX + 140 + font.width("Your next step") <= px + pw - 6) g.drawString(font, "Your next step", detX + 140, detY + detH - btnH + 2, AMBER, false);
    }

    // ------------------------------------------------------------------ Manual

    /** Left list: a section header (page == null) or a page. */
    private record Entry(String section, GuideIndex.Page page, String app, String label) {
        Entry(String section, GuideIndex.Page page) { this(section, page, null, null); }
    }

    private static final String[][] BUILT_IN = {{"market", "Market"}, {"contracts", "Contracts"}, {"bank", "Bank"}, {"news", "News"}, {"wanted", "Wanted"}};
    /** Tablet apps whose name starts a word with the search text: listed above the pages. */
    private List<Entry> appHits() {
        String q = lastSearch.trim().toLowerCase(java.util.Locale.ROOT);
        List<Entry> out = new ArrayList<>();
        if (q.length() < 2) return out;
        java.util.function.BiConsumer<String, String> add = (id, label) -> {
            if ((" " + label.toLowerCase(java.util.Locale.ROOT)).contains(" " + q)) out.add(new Entry("", null, id, label));
        };
        for (String[] a : BUILT_IN) add.accept(a[0], a[1]);
        for (TabletApps.App a : TabletApps.all()) if (!a.id().equals("guide")) add.accept(a.id(), a.label());
        return out;
    }
    private void openApp(String id) {
        TabletApps.App a = TabletApps.get(id);
        if (a != null) { a.open().run(); return; }
        TabletApps.home();
        if (minecraft != null && minecraft.screen instanceof net.indcomplex.client.news.TabletScreen ts) ts.goTo(id);
    }

    private final net.indcomplex.client.news.Scroll stepBar = new net.indcomplex.client.news.Scroll();

    private void show(String key) {
        if (!key.equals(selPage)) { history.push(selPage); while (history.size() > 40) history.removeLast(); }
        selPage = key; detailScroll = 0; reveal = true;
    }
    private void back() { if (!history.isEmpty()) { selPage = history.pop(); detailScroll = 0; reveal = true; } }

    /** Each word that no page contains becomes the nearest word of a page title (1 wrong letter, 2 from six letters on). "" = no such word. */
    private static String corrected(GuideIndex.Book bk, String query) {
        StringBuilder out = new StringBuilder();
        for (String w : query.trim().toLowerCase(java.util.Locale.ROOT).split("\\s+")) {
            String best = w;
            if (w.length() >= 4 && bk.byKey.values().stream().noneMatch(p -> p.hay.contains(w))) {
                int limit = w.length() >= 6 ? 2 : 1, bd = limit + 1;
                for (GuideIndex.Page p : bk.byKey.values()) for (String t : p.titleLc.split("[^a-z0-9]+")) {
                    if (t.length() < 3 || Math.abs(t.length() - w.length()) > limit) continue;
                    int d = distance(w, t);
                    if (d < bd) { bd = d; best = t; }
                }
                if (bd > limit) return "";
            }
            out.append(best).append(' ');
        }
        return out.toString();
    }

    /** Edits between two words; two swapped neighbours count as one. */
    private static int distance(String a, String b) {
        int[][] d = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) d[i][0] = i;
        for (int j = 0; j <= b.length(); j++) d[0][j] = j;
        for (int i = 1; i <= a.length(); i++) for (int j = 1; j <= b.length(); j++) {
            d[i][j] = Math.min(Math.min(d[i - 1][j], d[i][j - 1]) + 1, d[i - 1][j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) d[i][j] = Math.min(d[i][j], d[i - 2][j - 2] + 1);
        }
        return d[a.length()][b.length()];
    }

    private List<Entry> entries(GuideIndex.Book bk) {
        List<Entry> out = new ArrayList<>();
        if (!lastSearch.isBlank()) {
            if (!lastSearch.equals(resultsFor)) {
                resultsFor = lastSearch; results = bk.search(lastSearch);
                if (results.isEmpty() && appHits().isEmpty()) results = bk.search(corrected(bk, lastSearch));   // a typo
            }
            out.addAll(appHits());
            for (GuideIndex.Page p : results) out.add(new Entry(p.section, p));
            return out;
        }
        resultsFor = null; results = List.of();
        for (String s : bk.sections) {
            out.add(new Entry(s, null));
            if (openSections.contains(s)) for (GuideIndex.Page p : bk.bySection.getOrDefault(s, List.of())) out.add(new Entry(s, p));
        }
        return out;
    }

    private void drawManual(GuiGraphics g, int mx, int my) {
        GuideIndex.Book bk = book();
        if (bk == null) return;
        GuideIndex.Page cur = bk.byKey.get(selPage);
        if (cur != null && reveal) openSections.add(cur.section);
        List<Entry> list = entries(bk);
        int rowH = 16, visible = listH / rowH;
        maxList = Math.max(0, list.size() - visible);
        if (reveal && lastSearch.isBlank() && cur != null) {
            for (int i = 0; i < list.size(); i++) if (list.get(i).page() == cur) {
                if (i < listScroll || i >= listScroll + visible) listScroll = i - 2;
                break;
            }
        }
        reveal = false;
        listScroll = Math.max(0, Math.min(listScroll, maxList));
        boolean overList = in(mx, my, listX, listY, listW, listH);
        int rw = listW - (maxList > 0 ? 7 : 0);
        clip(g, listX, listY, listX + listW, listY + listH);
        for (int i = listScroll; i < Math.min(list.size(), listScroll + visible + 1); i++) {
            int y = listY + (i - listScroll) * rowH;
            Entry e = list.get(i);
            boolean hov = overList && in(mx, my, listX, y, rw, rowH);
            if (e.app() != null) {
                g.fill(listX, y, listX + rw, y + rowH - 1, hov ? BTN_HI : BTN);
                g.drawString(font, clip("Open app: " + e.label(), rw - 8), listX + 4, y + 4, GREEN, false);
                zone(listX, y, rw, Math.min(rowH, listY + listH - y), () -> openApp(e.app()));
                continue;
            }
            if (e.page() == null) {
                boolean on = openSections.contains(e.section());
                g.fill(listX, y, listX + rw, y + rowH - 1, hov ? BTN_HI : BTN);
                g.drawString(font, clip((on ? "- " : "+ ") + e.section(), rw - 8), listX + 4, y + 4, AMBER, false);
                if (overList) zone(listX, y, rw, rowH, () -> { if (!openSections.remove(e.section())) openSections.add(e.section()); });
                continue;
            }
            GuideIndex.Page p = e.page();
            boolean sel = p.key.equals(selPage);
            g.fill(listX, y, listX + rw, y + rowH - 1, sel ? ROW_SEL : hov ? ROW_HI : 0x00000000);
            int tx = listX + 5;
            if (p.icon != null) { icon(g, p.icon, listX + 2, y + 1, 0.8f); tx = listX + 18; }
            g.drawString(font, clip(p.title, listX + rw - tx - 2), tx, y + 4, sel ? 0xFFFFFFFF : TEXT, false);
            if (overList) zone(listX, y, rw, rowH, () -> show(p.key));
        }
        g.disableScissor();
        if (list.isEmpty()) g.drawString(font, "Nothing found.", listX + 6, listY + 6, DIM, false);
        if (maxList > 0) {
            barH = Math.max(14, listH * visible / list.size());
            barY = listY + (listH - barH) * listScroll / maxList;
            g.fill(listX + listW - 5, listY, listX + listW, listY + listH, 0xFF0F1826);
            g.fill(listX + listW - 5, barY, listX + listW, barY + barH, 0xFF5A6F8F);
        }
        drawPage(g, mx, my, bk, cur);
    }

    private void icon(GuiGraphics g, net.minecraft.world.item.Item item, int x, int y, float scale) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1f);
        g.renderItem(new ItemStack(item), 0, 0);
        g.pose().popPose();
    }

    private void drawPage(GuiGraphics g, int mx, int my, GuideIndex.Book bk, GuideIndex.Page p) {
        List<Line> lines = new ArrayList<>();
        int btnH = 18;
        boolean canGo = p != null && !p.wp.isEmpty() && GuideClient.WP.containsKey(p.wp);
        if (p == null) {
            lines.add(new Line("The manual", 0xFFFFFFFF, 0, 1.25f, 4));
            lines.add(new Line("Type above to search: an item, a thing you want to do, or words like \"gun\", \"car\", \"sell ore\", \"power\".", TEXT, 0, 1f, 4));
            lines.add(new Line("In your inventory, point at an item and press " + GuideClient.itemKeyName() + " to open its page.", DIM, 0, 1f, 6));
            for (String s : bk.sections) lines.add(new Line("> " + s + " (" + bk.bySection.getOrDefault(s, List.of()).size() + ")", LINK, 0, 1f, 3,
                    () -> { openSections.add(s); lastSearch = ""; search.setValue(""); listScroll = sectionRow(bk, s); }));
        } else {
            if (!history.isEmpty()) lines.add(new Line("< Back", AMBER, 0, 1f, 3, this::back));
            lines.add(new Line(p.title, 0xFFFFFFFF, p.icon != null ? 22 : 0, 1.25f, p.icon != null ? 6 : 4, null, p.icon));
            for (GuideIndex.Row r : p.rows) {
                boolean linked = r.link() != null && bk.byKey.containsKey(r.link());
                int color = r.style() == GuideIndex.Row.HEAD ? AMBER : linked ? LINK : r.style() == GuideIndex.Row.DIM ? DIM : TEXT;
                boolean spot = r.wp() != null && GuideClient.WP.containsKey(r.wp()) && !r.wp().equals(p.wp);
                lines.add(new Line(r.text(), color, 0, 1f, spot ? 1 : r.style() == GuideIndex.Row.HEAD ? 2 : 4, linked ? () -> show(r.link()) : null, null));
                if (spot) lines.add(new Line("> Show me the way", GREEN, 8, 1f, 4, () -> go(r.wp(), p.title)));
            }
        }
        int bodyH = detH - (canGo ? btnH + 6 : 0);
        drawLines(g, lines, detX + 4, detY + 4, detW - 8, bodyH - 4, mx, my);
        if (canGo) button(g, mx, my, detX + 4, detY + detH - btnH - 3, 130, btnH, "Show me the way", true, () -> go(p.wp, p.title));
    }

    private int sectionRow(GuideIndex.Book bk, String section) {
        int i = 0;
        for (String s : bk.sections) {
            if (s.equals(section)) return i;
            i += 1 + (openSections.contains(s) ? bk.bySection.getOrDefault(s, List.of()).size() : 0);
        }
        return 0;
    }

    // ------------------------------------------------------------------ drawing helpers

    private void drawLines(GuiGraphics g, List<Line> lines, int x, int y, int w, int h, int mx, int my) {
        int total = 0;
        List<Object[]> flat = new ArrayList<>();
        for (Line l : lines) {
            int ww = (int) ((w - l.indent()) / l.scale());
            List<FormattedCharSequence> parts = font.split(FormattedText.of(l.text()), ww);
            for (FormattedCharSequence p : parts) { flat.add(new Object[]{p, l, total}); total += (int) (10 * l.scale()); }
            total += l.gapAfter();
        }
        int maxScroll = Math.max(0, total - h);
        detailScroll = Math.max(0, Math.min(detailScroll, maxScroll));
        clip(g, x - 2, y, x + w + 2, y + h);
        Line last = null;
        for (Object[] o : flat) {
            Line l = (Line) o[1];
            int yy = y + (int) o[2] - detailScroll;
            boolean first = l != last;
            last = l;
            if (yy + 10 * l.scale() < y || yy > y + h) continue;
            if (first && l.icon() != null) icon(g, l.icon(), x, yy - 3, 1f);
            boolean hov = false;
            if (l.click() != null) {
                int top = Math.max(y, yy - 1), bot = Math.min(y + h, yy + (int) (10 * l.scale()));
                if (bot > top) {
                    hov = in(mx, my, x, top, w, bot - top);
                    if (hov) g.fill(x - 2, top, x + w, bot, ROW_HI);
                    zone(x, top, w, bot - top, l.click());
                }
            }
            g.pose().pushPose();
            g.pose().translate(x + l.indent(), yy, 0);
            g.pose().scale(l.scale(), l.scale(), 1f);
            g.drawString(font, (FormattedCharSequence) o[0], 0, 0, hov ? 0xFFFFFFFF : l.color(), false);
            g.pose().popPose();
        }
        g.disableScissor();
        if (maxScroll > 0) {   // scroll bar
            int bh = Math.max(12, h * h / total), by = y + (h - bh) * detailScroll / maxScroll;
            g.fill(x + w + 1, y, x + w + 3, y + h, 0xFF0F1826);
            g.fill(x + w + 1, by, x + w + 3, by + bh, 0xFF5A6F8F);
        }
    }

    private void go(String where, String name) {
        int[] a = GuideClient.WP.get(where);
        if (a == null) return;
        RealtyClient.setWaypoint(new BlockPos(a[0], a[1], a[2]), name);
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(null);
        if (mc.player != null) mc.player.displayClientMessage(Component.literal("Waypoint set: " + name + " (" + a[0] + ", " + a[2] + ")"), true);
    }

    @Override protected boolean click(double mx, double my, int button) {
        if (button == 0 && onBar(mx, my)) { dragBar = true; dragTo(my); return true; }
        if (button == 0) for (int i = zones.size() - 1; i >= 0; i--) {
            Zone z = zones.get(i);
            if (mx >= z.x && mx < z.x + z.w && my >= z.y && my < z.y + z.h) { z.r.run(); return true; }
        }
        return super.click(mx, my, button);
    }

    private boolean onBar(double mx, double my) { return howTab && maxList > 0 && mx >= listX + listW - 6 && mx < listX + listW + 1 && my >= listY && my < listY + listH; }
    private void dragTo(double my) { listScroll = (int) Math.round((my - listY - barH / 2.0) / Math.max(1, listH - barH) * maxList); }

    @Override protected boolean drag(double mx, double my, int button, double dx, double dy) {
        if (dragBar) { dragTo(my); return true; }
        return super.drag(mx, my, button, dx, dy);
    }
    @Override public boolean mouseReleased(double mx, double my, int button) { dragBar = false; return super.mouseReleased(mx, my, button); }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        if (in((int) mx, (int) my, listX, listY, listW, listH)) { listScroll += dy > 0 ? -3 : 3; return true; }
        detailScroll += dy > 0 ? -20 : 20;
        return true;
    }
}
