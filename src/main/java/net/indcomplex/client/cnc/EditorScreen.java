/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.cnc;

import net.indcomplex.cnc.Cnc;
import net.indcomplex.cnc.CncNet;
import net.indcomplex.cnc.ProgramData;
import net.indcomplex.gcode.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** G-code editor: line numbers, syntax colours, live error list, toolpath + result preview, wizard / book / file loaders. */
public class EditorScreen extends Screen {
    public enum Mode { FREE, HAND, MACHINE }

    private static final int LH = 10, GUTTER = 28;
    private MachineKind kind;
    private final Mode mode;
    private final BlockPos pos;
    private String name;
    private StringBuilder sb = new StringBuilder();
    private int cur, anc;                 // cursor / selection anchor (char offsets)
    private int[] starts = {0};           // line start offsets
    private int scrollLine, hscroll;
    private int wantCol = -1;
    private boolean dirty = true;
    private int sinceEdit = 99;
    private boolean dragging;
    private String status = "";

    // code box geometry
    private int cx, cy, cw, ch;
    // preview
    private int px0, pw, tpY, tpH, rsY, rsH, erY, erH;
    private PreviewTex pathTex, resTex;
    private List<String> errors = List.of(), warnings = List.of();
    private MachineKind effKind;
    private String resInfo = "";
    private int errScroll;
    private Button runBtn;

    public static void openFor(MachineKind kind, String name, String text, Mode mode, BlockPos pos) {
        Minecraft.getInstance().setScreen(new EditorScreen(kind, name, text, mode, pos));
    }

    public EditorScreen(MachineKind kind, String name, String text, Mode mode, BlockPos pos) {
        super(Component.literal("CNC program editor"));
        this.kind = kind; this.mode = mode; this.pos = pos; this.name = name == null || name.isEmpty() ? "program" : name;
        this.effKind = kind;
        setText(text == null ? "" : text.replace("\r\n", "\n").replace('\r', '\n'));
    }

    // ------------------------------------------------------------------ text model
    private void setText(String t) {
        sb = new StringBuilder(t); cur = anc = 0; scrollLine = 0; hscroll = 0; changed();
    }
    private void changed() { dirty = true; sinceEdit = 0; reindex(); }
    private void reindex() {
        List<Integer> l = new ArrayList<>(); l.add(0);
        for (int i = 0; i < sb.length(); i++) if (sb.charAt(i) == '\n') l.add(i + 1);
        starts = l.stream().mapToInt(Integer::intValue).toArray();
    }
    private int lineCount() { return starts.length; }
    private int lineOf(int p) {
        int lo = 0, hi = starts.length - 1;
        while (lo < hi) { int m = (lo + hi + 1) >>> 1; if (starts[m] <= p) lo = m; else hi = m - 1; }
        return lo;
    }
    private int lineEnd(int l) { return l + 1 < starts.length ? starts[l + 1] - 1 : sb.length(); }
    private String lineText(int l) { return sb.substring(starts[l], lineEnd(l)); }
    private boolean hasSel() { return cur != anc; }
    private void deleteSel() {
        if (!hasSel()) return;
        int a = Math.min(cur, anc), b = Math.max(cur, anc);
        sb.delete(a, b); cur = anc = a; changed();
    }
    private void insert(String s) {
        deleteSel();
        if (sb.length() + s.length() > ProgramData.MAX_TEXT) { status = "Program too long (64 KB max)"; return; }
        sb.insert(cur, s); cur += s.length(); anc = cur; changed();
    }
    private void move(int np, boolean keepSel) { cur = Math.max(0, Math.min(sb.length(), np)); if (!keepSel) anc = cur; }

    // ------------------------------------------------------------------ layout
    @Override
    protected void init() {
        cx = 6; cy = 30; cw = Math.max(200, (int) (width * 0.56f)); ch = height - cy - 16;
        px0 = cx + cw + 8; pw = width - px0 - 6;
        tpY = cy; tpH = Math.max(40, (int) (ch * 0.36f));
        rsY = tpY + tpH + 12; rsH = Math.max(40, (int) (ch * 0.26f));
        erY = rsY + rsH + 12; erH = cy + ch - erY;
        int bx = 6, by = 5;
        bx = addBtn("Wizard", bx, by, 46, b -> minecraft.setScreen(new WizardScreen(this, effKind, t -> { setText(t); status = "Wizard program generated"; })));
        bx = addBtn("Load book", bx, by, 58, b -> loadBook());
        bx = addBtn("Load file", bx, by, 52, b -> minecraft.setScreen(new FileScreen(this, a -> { name = a[0]; setText(a[1]); status = "Loaded " + a[0]; })));
        bx = addBtn("Save file", bx, by, 52, b -> saveFile());
        bx = addBtn("Save to card", bx, by, 68, b -> saveCard());
        runBtn = addRenderableWidget(Button.builder(Component.literal("Run"), b -> run()).bounds(bx, by, 36, 18).build()); bx += 40;
        runBtn.active = mode == Mode.MACHINE;
        bx = addBtn("Close", width - 46, by, 40, b -> onClose());
        addBtn(kind == MachineKind.LATHE ? "Kind: Lathe" : "Kind: Mill", width - 46 - 64, by, 60, b -> { kind = kind == MachineKind.LATHE ? MachineKind.MILL : MachineKind.LATHE; b.setMessage(Component.literal(kind == MachineKind.LATHE ? "Kind: Lathe" : "Kind: Mill")); dirty = true; sinceEdit = 99; });
        if (pathTex != null) pathTex.close();
        if (resTex != null) resTex.close();
        pathTex = new PreviewTex(pw * 2, tpH * 2);
        resTex = new PreviewTex(pw * 2, rsH * 2);
        dirty = true; sinceEdit = 99;
    }

    private int addBtn(String label, int x, int y, int w, Button.OnPress p) {
        addRenderableWidget(Button.builder(Component.literal(label), p).bounds(x, y, w, 18).build());
        return x + w + 4;
    }

    @Override public void removed() { if (pathTex != null) pathTex.close(); if (resTex != null) resTex.close(); pathTex = resTex = null; }

    // ------------------------------------------------------------------ actions
    private void loadBook() {
        var pl = Minecraft.getInstance().player;
        if (pl == null) return;
        String t = Cnc.bookText(pl.getMainHandItem());
        if (t == null) t = Cnc.bookText(pl.getOffhandItem());
        if (t == null) for (ItemStack s : pl.getInventory().items) { t = Cnc.bookText(s); if (t != null) break; }
        if (t == null) { status = "No Book & Quill in your inventory"; return; }
        setText(t); status = "Loaded from book";
    }
    private void saveFile() {
        try { FileScreen.save(name, sb.toString()); status = "Saved cnc_programs/" + name + ".nc"; }
        catch (Exception e) { status = "Save failed: " + e.getMessage(); }
    }
    private void saveCard() {
        if (mode == Mode.FREE) { status = "Hold a program card or open from a machine to save"; return; }
        PacketDistributor.sendToServer(new CncNet.ProgramPacket(mode == Mode.HAND ? CncNet.SAVE_HAND : CncNet.SAVE_MACHINE,
                pos == null ? BlockPos.ZERO : pos, effKind.name(), name, sb.toString()));
        status = "Saved to card";
    }
    private void run() {
        if (mode != Mode.MACHINE) return;
        PacketDistributor.sendToServer(new CncNet.ProgramPacket(CncNet.RUN, pos, effKind.name(), name, sb.toString()));
        onClose();
    }

    // ------------------------------------------------------------------ live analysis
    @Override
    public void tick() {
        sinceEdit++;
        if (dirty && sinceEdit >= 6) { dirty = false; analyse(); }
    }

    private void analyse() {
        String text = sb.toString();
        MachineKind g = Cnc.guessKind(text);
        effKind = g != null ? g : kind;
        pathTex.clear(0xFF101318); resTex.clear(0xFF101318);
        try {
            Simulator s = new Simulator(effKind, text);
            errors = new ArrayList<>(s.errors()); warnings = new ArrayList<>(s.warnings());
            drawPath(s);
            if (errors.isEmpty()) {
                s.step(1e9);
                drawResult(s);
            } else resInfo = "";
        } catch (Throwable t) {
            errors = List.of("Parser failed: " + t);
            warnings = List.of();
        }
        pathTex.upload(); resTex.upload();
    }

    private void drawPath(Simulator s) {
        List<double[]> pts = s.previewPolyline(900);
        if (pts.size() < 2) return;
        boolean lathe = effKind == MachineKind.LATHE;
        double minH = 1e9, maxH = -1e9, minV = 1e9, maxV = -1e9;
        for (double[] p : pts) {
            double hx = lathe ? p[2] : p[0], vy = lathe ? p[0] : p[1];
            minH = Math.min(minH, hx); maxH = Math.max(maxH, hx); minV = Math.min(minV, vy); maxV = Math.max(maxV, vy);
        }
        if (lathe) minV = Math.min(minV, 0);
        double sw = Math.max(1e-3, maxH - minH), sh = Math.max(1e-3, maxV - minV);
        int m = 8;
        double sc = Math.min((pathTex.w - 2 * m) / sw, (pathTex.h - 2 * m) / sh);
        double ox = m + ((pathTex.w - 2 * m) - sw * sc) / 2, oy = m + ((pathTex.h - 2 * m) - sh * sc) / 2;
        // stock outline
        StockSpec st = s.stock();
        double[] prev = null; boolean prevRapid = false;
        for (double[] p : pts) {
            double hx = lathe ? p[2] : p[0], vy = lathe ? p[0] : p[1];
            double X = ox + (hx - minH) * sc, Y = pathTex.h - (oy + (vy - minV) * sc);
            if (prev != null) {
                boolean rapid = p[3] > 0.5;
                pathTex.line(prev[0], prev[1], X, Y, rapid ? 0xFF3C5F8A : 0xFFFFA726, rapid ? 1 : 2);
            }
            prev = new double[]{X, Y};
        }
    }

    private void drawResult(Simulator s) {
        int W = resTex.w, H = resTex.h;
        if (effKind == MachineKind.LATHE) {
            LatheProfile pr = s.latheProfile();
            int n = LatheProfile.N;
            double len = pr.stockLengthMm, maxR = pr.stockDiameterMm / 2;
            double sc = Math.min((W - 20) / len, (H / 2.0 - 8) / maxR);
            int right = (int) (W / 2 + len * sc / 2), cyp = H / 2;
            for (int i = 0; i < n; i++) {
                if (!pr.hasMaterial(i)) continue;
                int x0 = (int) (right - (i + 1) * len / n * sc), x1 = (int) Math.ceil(right - i * len / n * sc);
                int ro = (int) Math.round(pr.outerRadius[i] * sc), ri = (int) Math.round(pr.innerRadius[i] * sc);
                float sh = 0.75f;
                resTex.rect(x0, cyp - ro, x1, cyp - ri, shade(0xB8C4D4, 1.0f));
                resTex.rect(x0, cyp + ri, x1, cyp + ro, shade(0xB8C4D4, 0.7f));
            }
            resTex.line(10, cyp, W - 10, cyp, 0xFF445066, 1);
            resInfo = String.format(Locale.ROOT, "piece %.1f mm long", pr.pieceLengthMm());
        } else {
            MillHeightfield h = s.millHeightfield();
            int N = MillHeightfield.N;
            double sc = Math.min((W - 16) / h.sizeXMm, (H - 16) / h.sizeYMm);
            int x0 = (int) ((W - h.sizeXMm * sc) / 2), y1 = (int) ((H + h.sizeYMm * sc) / 2);
            double cell = sc * h.sizeXMm / N, cellY = sc * h.sizeYMm / N;
            double minTop = h.sizeZMm;
            for (int j = 0; j < N; j++) {
                for (int i = 0; i < N; i++) {
                    float t = h.at(i, j);
                    minTop = Math.min(minTop, t);
                    float depth = (float) ((h.sizeZMm - t) / Math.max(0.5, h.sizeZMm));
                    float f = (float) Math.max(0.15, 1.0 - Math.min(1.0, depth * 1.6 + (t < 0.01 ? 0.3 : 0)));
                    int rx0 = (int) (x0 + i * cell), rx1 = (int) Math.ceil(x0 + (i + 1) * cell);
                    int ry0 = (int) (y1 - (j + 1) * cellY), ry1 = (int) Math.ceil(y1 - j * cellY);
                    resTex.rect(rx0, ry0, rx1, ry1, shade(t < 0.01 ? 0x303640 : 0xB8C4D4, t < 0.01 ? 1f : f));
                }
            }
            resInfo = String.format(Locale.ROOT, "deepest cut %.1f mm", h.sizeZMm - minTop);
        }
    }
    private static int shade(int rgb, float f) {
        int r = Math.min(255, (int) ((rgb >> 16 & 255) * f)), g = Math.min(255, (int) ((rgb >> 8 & 255) * f)), b = Math.min(255, (int) ((rgb & 255) * f));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    // ------------------------------------------------------------------ input
    private int visibleLines() { return ch / LH; }
    private void ensureVisible() {
        int l = lineOf(cur);
        if (l < scrollLine) scrollLine = l;
        if (l >= scrollLine + visibleLines()) scrollLine = l - visibleLines() + 1;
        int col = cur - starts[l];
        int x = font.width(sb.substring(starts[l], starts[l] + col));
        int avail = cw - GUTTER - 8;
        if (x - hscroll > avail) hscroll = x - avail + 20;
        if (x - hscroll < 0) hscroll = Math.max(0, x - 20);
    }
    private int posAt(double mx, double my) {
        int l = Math.max(0, Math.min(lineCount() - 1, scrollLine + (int) ((my - cy - 2) / LH)));
        String t = lineText(l);
        double x = mx - cx - GUTTER + hscroll;
        int c = 0, w = 0;
        while (c < t.length()) {
            int cwid = font.width(String.valueOf(t.charAt(c)));
            if (w + cwid / 2.0 > x) break;
            w += cwid; c++;
        }
        return starts[l] + c;
    }
    private boolean inCode(double mx, double my) { return mx >= cx && mx < cx + cw && my >= cy && my < cy + ch; }

    @Override
    public boolean mouseClicked(double mx, double my, int b) {
        if (super.mouseClicked(mx, my, b)) return true;
        if (inCode(mx, my) && b == 0) {
            move(posAt(mx, my), hasShiftDown()); dragging = true; wantCol = -1; return true;
        }
        // error list click -> jump to line
        if (mx >= px0 && mx < px0 + pw && my >= erY && my < erY + erH) {
            int row = (int) ((my - erY - 2) / LH) + errScroll;
            List<String> all = new ArrayList<>(errors); all.addAll(warnings);
            if (row >= 0 && row < all.size()) {
                String m = all.get(row);
                if (m.startsWith("L")) {
                    try {
                        int l = Integer.parseInt(m.substring(1, m.indexOf(':'))) - 1;
                        l = Math.max(0, Math.min(lineCount() - 1, l));
                        move(starts[l], false); scrollLine = Math.max(0, l - visibleLines() / 2);
                    } catch (RuntimeException ignored) { }
                }
            }
            return true;
        }
        return false;
    }
    @Override public boolean mouseDragged(double mx, double my, int b, double dx, double dy) {
        if (dragging) { move(posAt(mx, my), true); ensureVisible(); return true; }
        return super.mouseDragged(mx, my, b, dx, dy);
    }
    @Override public boolean mouseReleased(double mx, double my, int b) { dragging = false; return super.mouseReleased(mx, my, b); }
    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (inCode(mx, my)) { scrollLine = Math.max(0, Math.min(Math.max(0, lineCount() - 1), scrollLine - (int) Math.signum(dy) * 3)); return true; }
        if (mx >= px0 && my >= erY) { errScroll = Math.max(0, errScroll - (int) Math.signum(dy)); return true; }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        boolean shift = (mods & GLFW.GLFW_MOD_SHIFT) != 0, ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
        if (key == GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; }
        if (ctrl) {
            switch (key) {
                case GLFW.GLFW_KEY_A -> { anc = 0; cur = sb.length(); return true; }
                case GLFW.GLFW_KEY_C -> { if (hasSel()) minecraft.keyboardHandler.setClipboard(sb.substring(Math.min(cur, anc), Math.max(cur, anc))); return true; }
                case GLFW.GLFW_KEY_X -> { if (hasSel()) { minecraft.keyboardHandler.setClipboard(sb.substring(Math.min(cur, anc), Math.max(cur, anc))); deleteSel(); } return true; }
                case GLFW.GLFW_KEY_V -> { insert(minecraft.keyboardHandler.getClipboard().replace("\r\n", "\n").replace('\r', '\n')); ensureVisible(); return true; }
                default -> { }
            }
        }
        int l = lineOf(cur), col = cur - starts[l];
        switch (key) {
            case GLFW.GLFW_KEY_LEFT -> { if (hasSel() && !shift) move(Math.min(cur, anc), false); else move(cur - 1, shift); wantCol = -1; }
            case GLFW.GLFW_KEY_RIGHT -> { if (hasSel() && !shift) move(Math.max(cur, anc), false); else move(cur + 1, shift); wantCol = -1; }
            case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_PAGE_UP, GLFW.GLFW_KEY_PAGE_DOWN -> {
                int d = key == GLFW.GLFW_KEY_UP ? -1 : key == GLFW.GLFW_KEY_DOWN ? 1 : key == GLFW.GLFW_KEY_PAGE_UP ? -visibleLines() : visibleLines();
                if (wantCol < 0) wantCol = col;
                int nl = Math.max(0, Math.min(lineCount() - 1, l + d));
                move(starts[nl] + Math.min(wantCol, lineEnd(nl) - starts[nl]), shift);
            }
            case GLFW.GLFW_KEY_HOME -> { move(ctrl ? 0 : starts[l], shift); wantCol = -1; }
            case GLFW.GLFW_KEY_END -> { move(ctrl ? sb.length() : lineEnd(l), shift); wantCol = -1; }
            case GLFW.GLFW_KEY_BACKSPACE -> { if (hasSel()) deleteSel(); else if (cur > 0) { sb.deleteCharAt(cur - 1); cur--; anc = cur; changed(); } wantCol = -1; }
            case GLFW.GLFW_KEY_DELETE -> { if (hasSel()) deleteSel(); else if (cur < sb.length()) { sb.deleteCharAt(cur); changed(); } }
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> { insert("\n"); wantCol = -1; }
            case GLFW.GLFW_KEY_TAB -> insert("  ");
            default -> { return super.keyPressed(key, scan, mods); }
        }
        ensureVisible();
        return true;
    }

    @Override
    public boolean charTyped(char c, int mods) {
        if (c >= 32 && c != 127) { insert(String.valueOf(c)); wantCol = -1; ensureVisible(); return true; }
        return super.charTyped(c, mods);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }
    @Override protected void renderBlurredBackground(float pt) { }

    // ------------------------------------------------------------------ drawing
    private static int wordColour(char letter) {
        return switch (Character.toUpperCase(letter)) {
            case 'G' -> 0xFFFFB74D;
            case 'M' -> 0xFFE57AD9;
            case 'X', 'Y', 'Z' -> 0xFF6FD2FF;
            case 'I', 'J', 'K', 'R' -> 0xFF4DB6AC;
            case 'F', 'S' -> 0xFFFFEE58;
            case 'T' -> 0xFFFF8A65;
            case 'N' -> 0xFF6E7681;
            default -> 0xFFE6EAF0;
        };
    }

    private void drawLine(GuiGraphics g, String t, int x, int y, boolean err) {
        int i = 0, n = t.length();
        while (i < n) {
            char c = t.charAt(i);
            int j = i + 1, col;
            if (c == ';') { j = n; col = 0xFF7DA76B; }
            else if (c == '(') { j = t.indexOf(')', i); j = j < 0 ? n : j + 1; col = 0xFF7DA76B; }
            else if (Character.isLetter(c)) {
                while (j < n && (Character.isDigit(t.charAt(j)) || t.charAt(j) == '.' || t.charAt(j) == '-' || t.charAt(j) == '+')) j++;
                col = wordColour(c);
            } else if (Character.isWhitespace(c)) col = 0xFFFFFFFF;
            else { col = 0xFFB0B8C4; }
            String seg = t.substring(i, j);
            g.drawString(font, seg, x, y, col, false);
            x += font.width(seg);
            i = j;
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0xFF171A1F);
        g.fill(0, 0, width, 26, 0xFF22262C);
        // code panel
        g.fill(cx - 1, cy - 1, cx + cw + 1, cy + ch + 1, 0xFF3A4049);
        g.fill(cx, cy, cx + cw, cy + ch, 0xFF1C2026);
        g.fill(cx, cy, cx + GUTTER - 4, cy + ch, 0xFF22262C);
        g.enableScissor(cx, cy, cx + cw, cy + ch);
        java.util.Set<Integer> errLines = new java.util.HashSet<>(), warnLines = new java.util.HashSet<>();
        for (String e : errors) { int l = lineNo(e); if (l > 0) errLines.add(l - 1); }
        for (String e : warnings) { int l = lineNo(e); if (l > 0) warnLines.add(l - 1); }
        int selA = Math.min(cur, anc), selB = Math.max(cur, anc);
        int cl = lineOf(cur);
        for (int r = 0; r < visibleLines() + 1; r++) {
            int l = scrollLine + r;
            if (l >= lineCount()) break;
            int y = cy + 2 + r * LH;
            if (l == cl) g.fill(cx + GUTTER - 4, y - 1, cx + cw, y + LH - 1, 0xFF242A33);
            if (errLines.contains(l)) g.fill(cx + GUTTER - 4, y - 1, cx + cw, y + LH - 1, 0x44FF3B30);
            else if (warnLines.contains(l)) g.fill(cx + GUTTER - 4, y - 1, cx + cw, y + LH - 1, 0x33FFC107);
            String t = lineText(l);
            int x = cx + GUTTER - hscroll;
            int ls = starts[l], le = lineEnd(l);
            if (selB > ls && selA <= le && selA != selB) {
                int a = Math.max(selA, ls) - ls, b = Math.min(selB, le + 1) - ls;
                int xa = x + font.width(t.substring(0, Math.min(a, t.length())));
                int xb = x + font.width(t.substring(0, Math.min(b, t.length()))) + (selB > le ? 4 : 0);
                g.fill(xa, y - 1, xb, y + LH - 1, 0xFF2F5C8F);
            }
            drawLine(g, t, x, y, errLines.contains(l));
            String num = String.valueOf(l + 1);
            g.drawString(font, num, cx + GUTTER - 8 - font.width(num), y, errLines.contains(l) ? 0xFFFF6B60 : warnLines.contains(l) ? 0xFFFFCA28 : 0xFF6E7681, false);
            if (l == cl && (System.currentTimeMillis() / 500) % 2 == 0) {
                int cxp = x + font.width(t.substring(0, Math.min(cur - ls, t.length())));
                g.fill(cxp, y - 1, cxp + 1, y + LH - 1, 0xFFFFFFFF);
            }
        }
        g.disableScissor();
        // right column
        sectionLabel(g, "Toolpath: orange cut, blue rapid", px0, tpY - 10);
        pathTex.draw(g, px0, tpY, pw, tpH);
        sectionLabel(g, "Result: " + (effKind == MachineKind.LATHE ? "side view" : "top view, darker = deeper") + (resInfo.isEmpty() ? "" : "  -  " + resInfo), px0, rsY - 10);
        resTex.draw(g, px0, rsY, pw, rsH);
        sectionLabel(g, errors.isEmpty() ? "No errors" + (warnings.isEmpty() ? "" : ", " + warnings.size() + " warning(s)") : errors.size() + " error(s)", px0, erY - 10);
        g.fill(px0, erY, px0 + pw, erY + erH, 0xFF1C2026);
        int row = 0;
        List<String> all = new ArrayList<>();
        for (String e : errors) all.add("E " + e);
        for (String e : warnings) all.add("W " + e);
        errScroll = Math.max(0, Math.min(errScroll, Math.max(0, all.size() - erH / LH)));
        for (int i = errScroll; i < all.size() && row * LH + LH <= erH; i++, row++) {
            String s = all.get(i);
            boolean e = s.startsWith("E ");
            g.drawString(font, font.plainSubstrByWidth(s.substring(2), pw - 14), px0 + 12, erY + 2 + row * LH, e ? 0xFFFF8A80 : 0xFFFFD54F, false);
            g.fill(px0 + 3, erY + 3 + row * LH, px0 + 8, erY + 8 + row * LH, e ? 0xFFFF5252 : 0xFFFFC107);
        }
        // status line
        String info = (effKind == MachineKind.LATHE ? "LATHE" : "MILL") + "  |  " + name + "  |  " + lineCount() + " lines  |  Game simulation - not a real cut"
                + (status.isEmpty() ? "" : "  |  " + status);
        g.drawString(font, font.plainSubstrByWidth(info, width - 12), 6, height - 11, 0xFF8A94A0, false);
        super.render(g, mx, my, pt);
    }

    private void sectionLabel(GuiGraphics g, String s, int x, int y) { g.drawString(font, font.plainSubstrByWidth(s, pw), x, y, 0xFF9AA4B0, false); }

    private static int lineNo(String msg) {
        if (msg.length() > 2 && msg.charAt(0) == 'L') {
            int c = msg.indexOf(':');
            if (c > 1) try { return Integer.parseInt(msg.substring(1, c).trim()); } catch (NumberFormatException ignored) { }
        }
        return -1;
    }
}
