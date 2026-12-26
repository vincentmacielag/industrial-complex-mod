/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.construct;

import net.indcomplex.client.news.TabletApps;
import net.indcomplex.construct.Looks;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Tablet app "Builders": catalogue of buildings and walls by firm and tier, and the player's jobs with progress and upgrades. 400 x 230. */
class BuildersScreen extends net.indcomplex.client.news.FitScreen {
    private static final int W = 400, H = 230, TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, AMBER = 0xFFFBBF24, PANEL = 0xFF1B2230, BG = 0xFF111722;
    private static final int ROWS = 14, JOBS = 8;
    private String tab;
    private int px, py, scroll, tier, firmIx, style, sinceAsk;
    private String piece = "", wall = "";
    private int lookIx;
    private int nations = 1;

    private int look(List<Integer> looks) {
        int i = Math.floorMod(lookIx, nations + looks.size());
        return i < nations ? 0 : looks.get(i - nations);
    }

    BuildersScreen(String tab) { super(Component.literal("Builders")); this.tab = tab; }

    void refresh() { rebuildWidgets(); }
    private static ListTag list(String k) { return ConstructClient.last.getList(k, Tag.TAG_COMPOUND); }
    private static CompoundTag find(String list, String id) { for (Tag t : list(list)) if (((CompoundTag) t).getString("id").equals(id)) return (CompoundTag) t; return null; }

    private static boolean isLook(String id) { return id.matches("estate_(warehouse|jet|aircraft)_[a-d]"); }
    private static String family(String id) { return isLook(id) ? id.substring(0, id.length() - 1) : id; }
    private static String rowName(CompoundTag c) {
        String n = c.getString("label");
        return isLook(c.getString("id")) && n.contains(": ") ? n.substring(0, n.indexOf(": ")) : n;
    }
    private List<CompoundTag> rows() {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag t : list(tab.equals("walls") ? "walls" : "pieces")) {
            String id = ((CompoundTag) t).getString("id");
            if (!isLook(id) || id.endsWith("_a")) out.add((CompoundTag) t);
        }
        return out;
    }

    private CompoundTag selected() {
        boolean w = tab.equals("walls");
        CompoundTag c = find(w ? "walls" : "pieces", w ? wall : piece);
        if (c == null && !rows().isEmpty()) {
            c = rows().get(0);
            if (w) wall = c.getString("id"); else piece = c.getString("id");
        }
        return c;
    }

    private List<CompoundTag> firmsFor(CompoundTag sel) {
        boolean fort = tab.equals("walls") || sel.getBoolean("fort");
        List<CompoundTag> out = new ArrayList<>();
        for (Tag t : list("firms")) if (((CompoundTag) t).getBoolean(fort ? "fort" : "fac")) out.add((CompoundTag) t);
        return out;
    }

    private int tiers(CompoundTag sel) { return sel.getList("tiers", Tag.TAG_STRING).size(); }

    private Button button(String label, int x, int y, int w, boolean active, Runnable run) {
        Button b = Button.builder(Component.literal(label), t -> run.run()).bounds(x, y, w, 16).build();
        b.active = active;
        return addRenderableWidget(b);
    }

    @Override protected void init() {
        fit(W, H);
        px = (width - W) / 2; py = (height - H) / 2;
        button("Home", px + W - 50, py + 4, 44, true, TabletApps::home);
        button("Buildings", px + 70, py + 4, 58, !tab.equals("build"), () -> { tab = "build"; scroll = tier = 0; rebuildWidgets(); });
        button("Walls", px + 132, py + 4, 46, !tab.equals("walls"), () -> { tab = "walls"; scroll = tier = 0; rebuildWidgets(); });
        button("My jobs", px + 182, py + 4, 52, !tab.equals("jobs"), () -> { tab = "jobs"; scroll = 0; rebuildWidgets(); });
        if (tab.equals("jobs")) { jobButtons(); return; }
        CompoundTag sel = selected();
        if (sel == null) return;
        tier = Math.min(tier, tiers(sel) - 1);
        int rx = px + 160;
        if (tiers(sel) > 1) for (int i = 0; i < tiers(sel); i++) {
            int t = i;
            button("Tier " + (i + 1), rx + i * 52, py + 56, 48, i != tier, () -> { tier = t; rebuildWidgets(); });
        }
        List<CompoundTag> firms = firmsFor(sel);
        if (firms.isEmpty()) return;
        CompoundTag firm = firms.get(Math.floorMod(firmIx, firms.size()));
        button(firm.getString("name"), rx, py + 90, 230, firms.size() > 1, () -> { firmIx++; rebuildWidgets(); });
        ListTag styles = sel.getList("styles", Tag.TAG_STRING);
        List<Integer> looks = tab.equals("walls") ? List.of() : Looks.of(sel.getString("id"));
        nations = Math.max(1, styles.size());
        String id = sel.getString("id");
        int wide = !looks.isEmpty() || LookPictures.has(id) ? 144 : 230;
        if (isLook(id)) {
            String full = sel.getString("label");
            button("Look: " + full.substring(full.indexOf(": ") + 2), rx, py + 110, 144, true,
                    () -> { piece = family(id) + (char) ('a' + (id.charAt(id.length() - 1) - 'a' + 1) % 4); rebuildWidgets(); });
        } else if (!looks.isEmpty())
            button(look(looks) == 0 && styles.size() > 1 ? "Style: " + nice(net.indcomplex.world.NationArt.shown(styles.getString(Math.floorMod(style, styles.size()))))
                    : "Look: " + LookPictures.shortName(look(looks)), rx, py + 110, 144, true,
                    () -> { lookIx++; int i = Math.floorMod(lookIx, nations + looks.size()); style = i < nations ? i : 0; rebuildWidgets(); });
        else if (!tab.equals("walls") && styles.size() > 1)
            button("Style: " + nice(net.indcomplex.world.NationArt.shown(styles.getString(Math.floorMod(style, styles.size())))), rx, py + 110, wide, true, () -> { style++; rebuildWidgets(); });
        ListTag eq = sel.getList("eq", Tag.TAG_COMPOUND);
        if (!tab.equals("walls") && !eq.isEmpty()) {
            CompoundTag pk = equipment(sel);
            String label = "Building only";
            net.minecraft.network.chat.MutableComponent tip = Component.literal("The building alone. Press to add its equipment, installed for you.");
            if (pk != null) {
                boolean gens = equipGens(sel);
                long list = pk.getLong("list") + (gens ? pk.getLong("genList") : 0), fee = pk.getLong("fee") + (gens ? pk.getLong("genFee") : 0);
                label = "+ " + pk.getString("label") + " " + ConstructClient.money(list + fee);
                tip = Component.literal(pk.getString("items") + (gens ? pk.getString("genItems") : "No generators.\n")
                        + "List " + ConstructClient.money(list) + " + install " + ConstructClient.money(fee) + "\nTotal " + ConstructClient.money(list + fee));
            }
            boolean arm = !sel.getList("mounts", Tag.TAG_COMPOUND).getCompound(tier).getList("spots", Tag.TAG_COMPOUND).isEmpty();   // 042 milbase
            button(label, arm ? rx + 146 : rx + 102, py + H - 30, arm ? 84 : 128, true, () -> { equip++; rebuildWidgets(); }).setTooltip(net.minecraft.client.gui.components.Tooltip.create(tip));
        }
        // 042 milbase: below (weapons and sentries for the spots of this piece, installed when it stands)
        var spots = tab.equals("walls") ? List.<net.indcomplex.client.milbase.Arms.Spot>of() : net.indcomplex.client.milbase.Arms.spots(sel.getList("mounts", Tag.TAG_COMPOUND).getCompound(tier).getList("spots", Tag.TAG_COMPOUND));
        boolean both = !spots.isEmpty() && !eq.isEmpty();   // equipment and weapons: three buttons share the row
        String armsFor = id + "/" + tier;
        if (!armsFor.equals(armsOf)) { arms.clear(); armsOf = armsFor; }
        boolean two = !tab.equals("walls") && !eq.isEmpty() || !spots.isEmpty();
        if (!spots.isEmpty()) {
            long cost = arms.total();
            button(arms.isEmpty() ? "Weapons: none" : "+ " + arms.count("") + (arms.count("") == 1 ? " weapon " : " weapons ") + (cost < 0 ? "..." : ConstructClient.money(cost)), both ? rx + 66 : rx + 102, py + H - 30, both ? 78 : 128, true,
                    () -> minecraft.setScreen(new net.indcomplex.client.milbase.ArmsPick(this, arms, "", rowName(sel), spots)))
                    .setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Choose mounted guns, rocket launchers and sentries. They are installed when the building stands. You can also add them later in the Base app.")));
        }
        button(tab.equals("walls") ? "Draw the wall" : both ? "Place" : "Place the outline", two ? rx : rx + 55, py + H - 30, both ? 64 : two ? 98 : 120, true, () -> place(sel, firm));
    }

    // 042 milbase: below
    private final net.indcomplex.client.milbase.Arms arms = new net.indcomplex.client.milbase.Arms();
    private String armsOf = "";

    private int equip;   // 0 = building only, then per package: with generators, without
    private int equipStep(CompoundTag sel) { return Math.floorMod(equip, sel.getList("eq", Tag.TAG_COMPOUND).size() * 2 + 1); }
    private CompoundTag equipment(CompoundTag sel) { int k = equipStep(sel); return k == 0 ? null : sel.getList("eq", Tag.TAG_COMPOUND).getCompound((k - 1) / 2); }
    private boolean equipGens(CompoundTag sel) { return equipStep(sel) % 2 == 1; }

    private void place(CompoundTag sel, CompoundTag firm) {
        CompoundTag t = new CompoundTag();
        t.putString("firm", firm.getString("id")); t.putString("what", sel.getString("id")); t.putInt("tier", tier);
        long base = sel.getLongArray("base")[tier];
        double mult = firm.getDouble("mult");
        if (tab.equals("walls")) {
            t.putString("a", "wall");
            Ghost.wall(t, sel.getString("label"), sel.getIntArray("h")[tier], ConstructClient.price(base, mult), ConstructClient.price(ConstructClient.last.getLongArray("gatePrice")[tier], mult));
        } else {
            int styles = Math.max(1, sel.getList("styles", Tag.TAG_STRING).size()), s = Math.floorMod(style, styles);
            List<Integer> looks = Looks.of(sel.getString("id"));
            t.putString("a", "build"); t.putInt("style", looks.isEmpty() || look(looks) == 0 ? s : look(looks));
            int[] size = sel.getList("sizes", Tag.TAG_INT_ARRAY).getIntArray(tier * styles + s);
            CompoundTag pk = equipment(sel);
            if (pk != null) { t.putBoolean("equip", true); t.putString("set", pk.getString("set")); t.putBoolean("gens", equipGens(sel)); }
            arms.write(t);   // 042 milbase
            Ghost.site(t, sel.getString("label"), size[0], size[1], size[2], ConstructClient.price(base, mult) + Math.max(0, arms.total()));
        }
        onClose();
    }

    private void jobButtons() {
        ListTag jobs = list("jobs");
        for (int i = 0; i < JOBS && i + scroll < jobs.size(); i++) {
            CompoundTag j = jobs.getCompound(i + scroll);
            int y = py + 30 + i * 22;
            if (!j.getBoolean("done")) button("Cancel", px + 326, y + 2, 66, true, () -> act("cancel", j.getInt("id")));
            if (net.indcomplex.core.Lanes.on("turnkey")) button("Fit out", px + 276, y + 2, 48, true, () -> net.indcomplex.client.turnkey.install.EquipScreen.open("s" + j.getInt("id")));
            if (j.getBoolean("done") && j.getLong("up") >= 0) button("Upgrade", px + 326, y + 2, 66, true, () -> act("upgrade", j.getInt("id")));
        }
    }
    private void act(String a, int id) { CompoundTag t = new CompoundTag(); t.putString("a", a); t.putInt("id", id); ConstructClient.send(t); }

    @Override public void tick() {
        if (!tab.equals("jobs") || ++sinceAsk < 40) return;
        sinceAsk = 0;
        for (Tag t : list("jobs")) if (!((CompoundTag) t).getBoolean("done")) { CompoundTag q = new CompoundTag(); q.putString("a", "open"); ConstructClient.send(q); return; }
    }

    @Override protected boolean click(double mx, double my, int button) {
        if (!tab.equals("jobs") && mx >= px + 6 && mx < px + 152 && my >= py + 28 && my < py + 28 + ROWS * 14) {
            int i = (int) ((my - py - 28) / 14) + scroll;
            List<CompoundTag> l = rows();
            if (i < l.size()) {
                if (tab.equals("walls")) wall = l.get(i).getString("id"); else piece = l.get(i).getString("id");
                tier = style = lookIx = 0; rebuildWidgets(); return true;
            }
        }
        return super.click(mx, my, button);
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        int max = tab.equals("jobs") ? list("jobs").size() - JOBS : rows().size() - ROWS;
        int before = scroll;
        scroll = Math.max(0, Math.min(scroll - (int) Math.signum(dy), Math.max(0, max)));
        if (before != scroll && tab.equals("jobs")) rebuildWidgets();
        return true;
    }

    private static String nice(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : s.split("_")) if (!w.isEmpty()) b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' ');
        return b.toString().trim();
    }
    private void bar(GuiGraphics g, int total, int visible, int x, int y, int h) {
        net.indcomplex.client.news.Scroll s = new net.indcomplex.client.news.Scroll();
        s.off = scroll; s.set(total, visible); s.bar(g, x, y, h);
    }
    private String cut(String s, int w) { return font.plainSubstrByWidth(s, w); }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderTransparentBackground(g);
        g.fill(px, py, px + W, py + H, BG); g.renderOutline(px, py, W, H, 0xFF2A3446);
        g.drawString(font, "Builders", px + 8, py + 8, TEXT, false);
        if (ConstructClient.last.isEmpty()) g.drawString(font, "Loading...", px + 12, py + 34, DIM, false);
        else if (tab.equals("jobs")) jobs(g);
        else catalogue(g);
        for (var wd : renderables) wd.render(g, mx, my, pt); /* not super.render: it blurs what is already drawn */
    }

    private void jobs(GuiGraphics g) {
        ListTag jobs = list("jobs");
        if (jobs.isEmpty()) { g.drawString(font, "Nothing ordered yet. Pick a building or a wall.", px + 12, py + 34, DIM, false); return; }
        for (int i = 0; i < JOBS && i + scroll < jobs.size(); i++) {
            CompoundTag j = jobs.getCompound(i + scroll);
            int y = py + 30 + i * 22;
            g.fill(px + 6, y, px + W - 6, y + 20, PANEL);
            g.drawString(font, cut(j.getString("label") + "  (tier " + (j.getInt("tier") + 1) + ")", 190), px + 10, y + 2, TEXT, false);
            g.drawString(font, "at " + j.getInt("x") + ", " + j.getInt("z"), px + 10, y + 11, DIM, false);
            if (!j.getBoolean("done")) {
                g.fill(px + 206, y + 7, px + 272, y + 13, 0xFF2A3446);
                g.fill(px + 206, y + 7, px + 206 + j.getInt("pct") * 66 / 100, y + 13, AMBER);
            } else {
                g.drawString(font, "Done", px + 206, y + 2, GREEN, false);
                if (j.getLong("up") >= 0) g.drawString(font, "Up " + ConstructClient.money(j.getLong("up")), px + 206, y + 11, DIM, false);
            }
        }
        bar(g, jobs.size(), JOBS, px + W - 5, py + 30, JOBS * 22 - 2);
        g.drawString(font, "Cancel: 90% back of the unbuilt part. Land claims held: " + ConstructClient.last.getInt("claims"), px + 8, py + H - 11, DIM, false);
    }

    private void catalogue(GuiGraphics g) {
        boolean walls = tab.equals("walls");
        List<CompoundTag> l = rows();
        CompoundTag sel = selected();
        g.fill(px + 6, py + 26, px + 152, py + H - 6, PANEL);
        for (int i = 0; i < ROWS && i + scroll < l.size(); i++) {
            CompoundTag c = l.get(i + scroll);
            int y = py + 28 + i * 14;
            boolean on = sel != null && family(c.getString("id")).equals(family(sel.getString("id")));
            if (on) g.fill(px + 7, y, px + 151, y + 13, 0xFF2B3A52);
            g.drawString(font, cut(rowName(c), 138), px + 10, y + 3, on ? TEXT : 0xFFCBD5E1, false);
        }
        bar(g, l.size(), ROWS, px + 153, py + 28, ROWS * 14);
        if (sel == null) return;
        int rx = px + 160;
        g.drawString(font, cut(rowName(sel), 232), rx, py + 28, TEXT, false);
        g.drawString(font, walls ? !net.indcomplex.core.Lanes.on("milbase") ? "Wall with one gate" : sel.getString("id").equals("hesco") && tier == 2 ? "One gate. Sentries and guards fit on top" : "One gate. Sentries fit on top" : cut(sel.getString("group"), 232), rx, py + 40, DIM, false);
        g.drawString(font, cut(sel.getList("tiers", Tag.TAG_STRING).getString(Math.min(tier, tiers(sel) - 1)), 232), rx, py + 77, DIM, false);
        List<CompoundTag> firms = firmsFor(sel);
        if (firms.isEmpty()) return;
        CompoundTag firm = firms.get(Math.floorMod(firmIx, firms.size()));
        int y = py + 134;
        List<Integer> looks = walls ? List.of() : Looks.of(sel.getString("id"));
        boolean pic = !looks.isEmpty() || LookPictures.has(sel.getString("id"));
        int low = pic ? 6 : 0;
        if (pic) LookPictures.draw(g, sel.getString("id"), looks.isEmpty() ? 0 : look(looks), rx + 150, py + 110, 80, 60);
        String note = sel.getString("note");
        for (var line : font.split(Component.literal(note.isEmpty() ? firm.getString("blurb") : note), pic ? 144 : 232)) { if (pic && y > py + 162) break;
            g.drawString(font, line, rx, y, note.isEmpty() ? DIM : TEXT, false); y += 10; }
        long price = ConstructClient.price(sel.getLongArray("base")[Math.min(tier, tiers(sel) - 1)], firm.getDouble("mult"));
        if (walls) {
            g.drawString(font, ConstructClient.money(price) + " per block", rx, py + 166, GREEN, false);
            g.drawString(font, "plus " + ConstructClient.money(ConstructClient.price(ConstructClient.last.getLongArray("gatePrice")[tier], firm.getDouble("mult"))) + " for the gate", rx, py + 178, DIM, false);
        } else {
            g.drawString(font, ConstructClient.money(price), rx, py + 166 + low, GREEN, false);
            int styles = Math.max(1, sel.getList("styles", Tag.TAG_STRING).size());
            int[] size = sel.getList("sizes", Tag.TAG_INT_ARRAY).getIntArray(Math.min(tier, tiers(sel) - 1) * styles + Math.floorMod(style, styles));
            if (size.length == 3) g.drawString(font, "Needs " + size[0] + " x " + size[1] + " of your own land", rx, py + 178 + low, DIM, false);
        }
    }

    @Override public boolean isPauseScreen() { return false; }
}
