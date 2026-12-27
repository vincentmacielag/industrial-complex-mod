/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.campus;

import net.indcomplex.construct.Looks;
import net.indcomplex.campus.CampusNet;
import net.indcomplex.client.news.FitScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

final class SitesScreen extends FitScreen {
    private static final int W = 400, H = 232, PLAN = 150;
    private static final String[] FRONTS = {"south", "west", "north", "east"};

    private CompoundTag list = new CompoundTag(), order = null;
    private boolean making;
    private int claim, layout, firm, front, scroll, ticks;
    private int lookIx;
    private boolean tall, sure, gone;
    private String say = "";
    private final List<Button> buttons = new ArrayList<>();
    private record Button(int x, int y, int w, String label, boolean on, Runnable run) {}

    private final boolean answered;

    /** answered: opened by the server's answer, which follows at once. Asking again would replace an opened order with the list. */
    SitesScreen(boolean answered) { super(Component.literal("Sites")); this.answered = answered; }

    /** "quiet": an answer that comes after the page was closed must not open it again. */
    static void ask(String action, CompoundTag d) { d.putBoolean("quiet", true); PacketDistributor.sendToServer(new CampusNet.Req(action, d)); }

    @Override protected void init() { fit(W, H); if (!answered) ask("open", new CompoundTag()); }

    void got(String kind, CompoundTag d) {
        if (d.contains("say")) say = d.getString("say");
        if (kind.equals("order")) {
            boolean fresh = order == null || order.getInt("id") != d.getInt("id");
            boolean wasReview = !fresh && order.getString("state").equals("REVIEW");
            if (fresh) { scroll = 0; tall = sure = gone = false; }
            if (d.getString("state").equals("REVIEW") && !wasReview) { gone = true; scroll = 0; }
            if (!fresh && !order.getString("state").equals(d.getString("state")) && d.getString("say").isEmpty()) say = "";
            order = d; making = false;
        } else {
            list = d; order = null;
            ListTag claims = rows(d, "claims");
            if (d.getBoolean("new")) making = d.getBoolean("on");
            String pickKind = d.contains("pickKind") ? d.getString("pickKind") : "DEED";
            for (int i = 0; d.contains("pick") && i < claims.size(); i++)
                if (claims.getCompound(i).getInt("id") == d.getInt("pick") && claims.getCompound(i).getString("kind").equals(pickKind)) { claim = i; making = d.getBoolean("on"); }
        }
    }

    @Override public void tick() {
        if (++ticks % 40 != 0 || making) return;
        CompoundTag d = new CompoundTag();
        if (order != null) { d.putInt("id", order.getInt("id")); ask("detail", d); }
        else ask("open", d);
    }
    @Override public boolean isPauseScreen() { return false; }

    private static ListTag rows(CompoundTag t, String key) { return t.getList(key, Tag.TAG_COMPOUND); }
    private static String money(long v) { return "$" + String.format("%,d", v); }

    private void button(int x, int y, int w, String label, boolean on, Runnable run) { buttons.add(new Button(x, y, w, label, on, run)); }

    private int text(GuiGraphics g, String s, int x, int y, int w, int color) {
        for (var line : font.split(Component.literal(s), w)) { g.drawString(font, line, x, y, color, false); y += 10; }
        return y;
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int x = (width - W) / 2, y = (height - H) / 2;
        g.fill(x, y, x + W, y + H, 0xF0161B22);
        g.fill(x, y, x + W, y + 16, 0xFF26313F);
        g.drawString(font, "Sites", x + 6, y + 4, 0xFFFFFF, false);
        buttons.clear();
        if (order != null) drawOrder(g, x, y);
        else if (making) drawNew(g, x, y);
        else drawList(g, x, y);
        for (Button b : buttons) {
            boolean over = mx >= b.x && mx < b.x + b.w && my >= b.y && my < b.y + 13;
            g.fill(b.x, b.y, b.x + b.w, b.y + 13, !b.on ? 0xFF2A2F36 : over ? 0xFF4C6E94 : 0xFF33475E);
            g.drawCenteredString(font, font.width(b.label) <= b.w - 4 ? b.label : font.plainSubstrByWidth(b.label, b.w - 4 - font.width("..")) + "..", b.x + b.w / 2, b.y + 3, b.on ? 0xFFFFFF : 0x808080);
        }
        if (!say.isEmpty()) {
            // at most three lines, ending inside the panel; the whole note also stands on the order's page
            var lines = font.split(Component.literal(say), W - 12);
            int n = Math.min(3, lines.size()), ly = y + H - 2 - Math.max(2, n) * 9;
            g.fill(x + 4, ly - 1, x + W - 4, y + H - 1, 0xF0101418);
            for (int i = 0; i < n; i++) g.drawString(font, lines.get(i), x + 6, ly + i * 9, 0xFFD27F, false);
        }
    }

    private void drawList(GuiGraphics g, int x, int y) {
        button(x + W - 96, y + 2, 90, "New build", list.getBoolean("on"), () -> { making = true; say = ""; scroll = 0; fitting(); });
        if (net.indcomplex.core.Lanes.on("turnkey")) button(x + W - 172, y + 2, 72, "Equipment", true, () -> net.indcomplex.client.turnkey.install.EquipScreen.open(""));
        if (net.indcomplex.core.Lanes.on("turnkey")) button(x + W - 248, y + 2, 72, "Launch Site", true, () -> net.indcomplex.client.turnkey.launch.LaunchClient.open());
        // 043 milbases: selectable-layout military base & site defense add-on builder
        if (net.indcomplex.campus.SiteLand.on()) button(x + W - 322, y + 2, 70, "Mil Base", true, () -> net.indcomplex.client.turnkey.milbase.MilBaseBuildClient.open());
        if (net.indcomplex.core.Lanes.on("menus")) button(x + 36, y + 2, 36, "Home", true, net.indcomplex.client.news.TabletApps::home);
        ListTag orders = rows(list, "orders");
        if (orders.isEmpty()) {
            text(g, list.contains("on") && !list.getBoolean("on") ? "This is switched off on this server right now."
                    : "No build orders yet. Press New build to have builders put up a headquarters or a whole site on your land.", x + 8, y + 24, W - 16, 0xC0C8D0);
            return;
        }
        int row = y + 20, drawn = 0;
        for (int i = scroll; i < orders.size(); i++) {
            CompoundTag o = orders.getCompound(i);
            var lines = font.split(Component.literal(o.getString("status")), o.getBoolean("over") ? W - 130 : W - 76);
            int high = Math.max(40, 16 + lines.size() * 9);
            if (i > scroll && row + high > y + H - 34) break;
            g.fill(x + 4, row, x + W - 4, row + high, 0xFF1F2732);
            g.drawString(font, o.getString("title") + "  (order " + o.getInt("id") + ", " + o.getInt("pct") + "%)", x + 8, row + 3, 0xFFFFFF, false);
            for (int k = 0; k < Math.min(18, lines.size()); k++) g.drawString(font, lines.get(k), x + 8, row + 13 + k * 9, 0x9FB3C8, false);
            int id = o.getInt("id");
            button(x + W - 58, row + 9, 50, "Open", true, () -> { CompoundTag d = new CompoundTag(); d.putInt("id", id); say = ""; ask("detail", d); });
            if (o.getBoolean("over")) button(x + W - 112, row + 9, 50, "Clear", true, () -> { CompoundTag d = new CompoundTag(); d.putInt("id", id); say = ""; scroll = 0; ask("clear", d); });
            row += high + 3;
            drawn++;
        }
        int below = orders.size() - scroll - drawn;
        if (below > 0 || scroll > 0) g.drawString(font, (below > 0 ? below + " more below" : "End of the list") + ": use the mouse wheel.", x + 8, y + H - 33, 0x9FB3C8, false);
    }

    private List<CompoundTag> choices() {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag t : rows(list, "layouts")) out.add((CompoundTag) t);
        for (Tag t : rows(list, "singles")) out.add((CompoundTag) t);
        return out;
    }

    private void fitting() {
        ListTag claims = rows(list, "claims");
        List<CompoundTag> choices = choices();
        if (claims.isEmpty() || choices.isEmpty()) return;
        // the chosen layout if any land holds it, else the next layout or single building that one does
        for (int n = 0; n < choices.size(); n++) {
            CompoundTag what = choices.get((layout + n) % choices.size());
            if (!what.contains("side")) { if (n > 0) layout = (layout + n) % choices.size(); return; }
            for (int turn = 0; turn < 2; turn++) for (int k = 0; k < claims.size(); k++) {   // 042 milsite: turned a quarter when only that fits
                CompoundTag c = claims.getCompound((claim + k) % claims.size());
                if (holds(c, what, front + turn)) {
                    claim = (claim + k) % claims.size(); layout = (layout + n) % choices.size(); front += turn; return;
                }
            }
        }
    }

    // 042 milsite: below
    /** The layout fits on this land, or across it and the plots touching it (the same rule as on the server). */
    private boolean holds(CompoundTag land, CompoundTag what, int front) {
        if ("EXT".equals(land.getString("kind"))) return false;
        boolean across = (front & 1) == 1;
        ListTag near = land.getList("land", Tag.TAG_INT_ARRAY);
        int[][] boxes = new int[near.size()][];
        for (int i = 0; i < boxes.length; i++) boxes[i] = near.getIntArray(i);
        return net.indcomplex.campus.SiteLand.place(land.getIntArray("box"), boxes, what.getInt(across ? "d" : "w"), what.getInt(across ? "w" : "d")) != null;
    }
    /** Another layout or land was picked: turn the front when it only fits the other way. */
    private void turnToFit() {
        ListTag claims = rows(list, "claims");
        List<CompoundTag> choices = choices();
        if (claims.isEmpty() || choices.isEmpty()) return;
        CompoundTag land = claims.getCompound(claim % claims.size()), what = choices.get(layout % choices.size());
        if (what.contains("side") && !holds(land, what, front) && holds(land, what, front + 1)) front++;
    }
    /** "2 x Vehicle Hall": a long layout is listed by kind, the survey lists every piece with its price. */
    private static List<String> counted(ListTag parts) {
        java.util.Map<String, Integer> n = new java.util.LinkedHashMap<>();
        for (int i = 0; i < parts.size(); i++) n.merge(parts.getCompound(i).getString("name"), 1, Integer::sum);
        List<String> out = new java.util.ArrayList<>();
        n.forEach((name, k) -> out.add(k == 1 ? name : k + " x " + name));
        return out;
    }

    private void drawNew(GuiGraphics g, int x, int y) {
        ListTag claims = rows(list, "claims"), firms = rows(list, "firms");
        List<CompoundTag> choices = choices();
        button(x + W - 56, y + 2, 50, "Back", true, () -> { making = false; say = ""; scroll = 0; });
        if (claims.isEmpty()) { text(g, "Builders work on your own deeded land or your own dock lot, and you have neither yet. Buy land first.", x + 8, y + 24, W - 16, 0xC0C8D0); return; }
        if (firms.isEmpty() || choices.isEmpty()) { text(g, "There are no builder firms or plans on this server.", x + 8, y + 24, W - 16, 0xC0C8D0); return; }
        CompoundTag land = claims.getCompound(claim % claims.size()), what = choices.get(layout % choices.size()), who = firms.getCompound(firm % firms.size());
        boolean single = !what.contains("side");
        int lw = W - PLAN - 24, ly = y + 22;
        button(x + 6, ly, lw, land.getString("name") + " (" + land.getInt("w") + " x " + land.getInt("d") + ")", true, () -> { claim++; turnToFit(); });
        button(x + 6, ly + 16, lw, what.getString("name"), true, () -> { layout++; lookIx = 0; scroll = 0; turnToFit(); });
        button(x + 6, ly + 32, lw, who.getString("name"), true, () -> firm++);
        button(x + 6, ly + 48, lw, "Front faces " + FRONTS[front & 3], true, () -> front++);
        java.util.List<String> pieces = new java.util.ArrayList<>();
        if (single) pieces.add(what.getString("id"));
        else for (Tag t : what.getList("pieces", Tag.TAG_STRING)) pieces.add(t.getAsString());
        java.util.TreeSet<Integer> offered = new java.util.TreeSet<>();
        for (String id : pieces) offered.addAll(Looks.of(id));
        java.util.List<Integer> looks = new java.util.ArrayList<>(offered);
        looks.add(0, 0);
        int chosen = looks.get(Math.floorMod(Math.max(0, looks.indexOf(what.getInt("look"))) + lookIx, looks.size()));   // 042 milsite: starts at the layout's own look
        if (looks.size() == 1) looks.clear();
        int down = 0;
        if (!looks.isEmpty()) {
            button(x + 6, ly + 64, lw, "Look: " + Looks.name(chosen), true, () -> lookIx++);
            down = 16;
        }
        long price = Math.round(what.getLong("base") * who.getDouble("mult")) + what.getLong("flat");
        boolean across = (front & 1) == 1;
        int ty = text(g, (single ? "About " + money(price) + " plus site work. It is " + what.getInt("w") + " x " + what.getInt("d") + " blocks and is built around the spot you stand on."
                : "About " + money(price) + ". Needs " + what.getInt(across ? "d" : "w") + " x " + what.getInt(across ? "w" : "d") + " blocks. The exact price comes with the survey."), x + 8, ly + 66 + down, lw - 4, 0xC0C8D0);
        boolean walls = !single && what.getBoolean("fort") && !who.getBoolean("fort"), fits = (single || holds(land, what, front)) && !walls;
        if (!fits) ty = text(g, walls ? "This firm builds no walls and towers. Pick another firm." : holds(land, what, front + 1) ? "Turn the front to " + FRONTS[front + 1 & 3] + " or " + FRONTS[front + 3 & 3] + ": it fits your land that way."
                : what.getInt("w") != what.getInt("d") ? "This land is too small. Two plots side by side take it: Buy land, At my land." : "This land is too small for that layout.", x + 8, ty + 2, lw - 4, 0xFF8080);
        button(x + 6, y + H - 40, lw, "Survey the ground (free)", fits, () -> {
            CompoundTag d = new CompoundTag();
            d.putInt("claim", land.getInt("id")); d.putString("kind", land.getString("kind")); d.putString("layout", what.getString("id"));
            d.putString("firm", who.getString("id")); d.putInt("front", front & 3); d.putInt("look", chosen);
            say = "";
            ask(single ? "single" : "survey", d);
        });
        // the plan seen from above, north up
        int px = x + W - PLAN - 8, py = y + 22;
        g.fill(px, py, px + PLAN, py + PLAN, 0xFF2E4A2E);
        if (single) {
            int side = Math.max(what.getInt("w"), what.getInt("d")) + 8;
            box(g, px, py, side, new int[]{4, 4, 4 + what.getInt("w"), 4 + what.getInt("d")}, 0xFFB8C4D0, "");
        } else {
            int side = what.getInt("side");
            for (String key : new String[]{"roads", "parking", "power"}) {
                for (Tag t : what.getList(key, Tag.TAG_INT_ARRAY))
                    box(g, px, py, side, turned(((net.minecraft.nbt.IntArrayTag) t).getAsIntArray(), what), key.equals("roads") ? 0xFF555555 : key.equals("parking") ? 0xFF9A9A9A : 0xFFB08A40, "");
            }
            for (Tag t : what.getList("walls", Tag.TAG_INT_ARRAY)) box(g, px, py, side, turned(((net.minecraft.nbt.IntArrayTag) t).getAsIntArray(), what), 0xFFE0E0E0, "");
            for (Tag t : what.getList("pads", Tag.TAG_INT_ARRAY)) box(g, px, py, side, turned(((net.minecraft.nbt.IntArrayTag) t).getAsIntArray(), what), 0xFF6A7A8A, "H");
            if (what.getBoolean("fence")) outline(g, px, py, side, new int[]{8, 8, side - 9, side - 9}, 0xFFD0D0D0);
            ListTag parts = rows(what, "parts");
            boolean many = parts.size() > 16;
            for (int i = 0; i < parts.size(); i++) {   // 040 leadfix: a number on the plan, the name beside it in the list
                CompoundTag part = parts.getCompound(i);
                if (part.contains("r")) box(g, px, py, side, turned(part.getIntArray("r"), what), 0xFFB8C4D0, many ? "" : String.valueOf(i + 1));
            }
        }
        if (!looks.isEmpty()) {
            String shown = pieces.stream().filter(id -> chosen == 0 ? !Looks.of(id).isEmpty() : Looks.has(id, chosen)).findFirst().orElse(null);
            if (shown != null) {
                if (single) net.indcomplex.client.construct.LookPictures.draw(g, shown, chosen, px, py, PLAN, PLAN * 3 / 4);
                else net.indcomplex.client.construct.LookPictures.draw(g, shown, chosen, px + PLAN - 48, py + PLAN + 4, 48, 36);   // under the plan, not over its numbers
            }
        }
        int ny = ty + 2;
        ListTag names = rows(what, "parts");
        boolean under = false;
        if (!single && names.size() > 16) {
            List<String> kinds = counted(names);
            if (!what.getList("walls", Tag.TAG_INT_ARRAY).isEmpty()) kinds.add("Wall all around with gates");
            int pads = what.getList("pads", Tag.TAG_INT_ARRAY).size();
            if (pads > 0) kinds.add(pads == 1 ? "Helipad" : pads + " x Helipad");
            for (int i = Math.min(scroll, kinds.size() - 1); i < kinds.size(); i++) {
                if (!under && ny > y + H - 49) { under = true; ny = py + PLAN + 4; }
                if (ny > y + H - 19 && i < kinds.size() - 1) { g.drawString(font, (kinds.size() - i) + " more: mouse wheel", px, ny, 0x9FB3C8, false); break; }
                g.drawString(font, font.plainSubstrByWidth(kinds.get(i), under ? PLAN - 52 : lw - 4), under ? px : x + 8, ny, 0x9FB3C8, false);
                ny += 9;
            }
            return;
        }
        if (!single) for (int i = 0; i < names.size(); i++) {
            if (!under && ny > y + H - 49) { under = true; ny = py + PLAN + 4; }   // the rest goes under the plan
            if (ny > y + H - 10) break;
            g.drawString(font, font.plainSubstrByWidth((i + 1) + "  " + names.getCompound(i).getString("name"), under ? PLAN - 52 : lw - 4), under ? px : x + 8, ny, 0x9FB3C8, false);
            ny += 9;
        }
    }

    private int[] turned(int[] r, CompoundTag what) {
        int[] a = {r[0], r[1]}, b = {r[2], r[3]};
        a = net.indcomplex.campus.Campus.turn(a[0], a[1], what.getInt("w"), what.getInt("d"), front);
        b = net.indcomplex.campus.Campus.turn(b[0], b[1], what.getInt("w"), what.getInt("d"), front);
        return new int[]{Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[0], b[0]), Math.max(a[1], b[1])};
    }
    private void box(GuiGraphics g, int px, int py, int side, int[] r, int color, String name) {
        int ax = px + r[0] * PLAN / side, ay = py + r[1] * PLAN / side, bx = px + (r[2] + 1) * PLAN / side, by = py + (r[3] + 1) * PLAN / side;
        g.fill(ax, ay, Math.max(bx, ax + 1), Math.max(by, ay + 1), color);
        if (!name.isEmpty()) g.drawString(font, name, (ax + bx - font.width(name) + 1) / 2, (ay + by - 7) / 2, 0x101418, false);
    }
    /** 040 leadfix: the buildings of an order, numbered; the same number stands on the plan and in the list. */
    private static int[] numbers(ListTag slots) {
        int[] out = new int[slots.size()];
        int n = 0;
        for (int i = 0; i < out.length; i++) if (slots.getCompound(i).getString("kind").equals("building")) out[i] = ++n;
        return out;
    }
    private void outline(GuiGraphics g, int px, int py, int side, int[] r, int color) {
        box(g, px, py, side, new int[]{r[0], r[1], r[2], r[1]}, color, "");
        box(g, px, py, side, new int[]{r[0], r[3], r[2], r[3]}, color, "");
        box(g, px, py, side, new int[]{r[0], r[1], r[0], r[3]}, color, "");
        box(g, px, py, side, new int[]{r[2], r[1], r[2], r[3]}, color, "");
    }

    private void drawOrder(GuiGraphics g, int x, int y) {
        CompoundTag o = order;
        String state = o.getString("state");
        int lw = W - PLAN - 24;
        CompoundTag id = new CompoundTag();
        id.putInt("id", o.getInt("id"));
        button(x + W - 56, y + 2, 50, "Back", true, () -> { order = null; say = ""; ask("open", new CompoundTag()); });
        g.drawString(font, o.getString("title") + " (order " + o.getInt("id") + ", " + o.getInt("pct") + "%)", x + 40, y + 4, 0xFFFFFF, false);
        if (o.getBoolean("mine") && !o.getString("equip").isEmpty()) button(x + W - 154, y + 2, 94, "With equipment", true,
                () -> net.indcomplex.client.turnkey.install.EquipScreen.open(o.getString("equip")));
        int ty = text(g, o.getString("status"), x + 8, y + 20, lw - 4, 0xFFE9A0);
        if (!o.getString("note").isEmpty()) {
            if (!state.equals("REVIEW")) ty = text(g, o.getString("note"), x + 8, ty + 1, lw - 4, 0xFF9F80);
            else {   // 042 final: a long note goes on under the plan, so the list of what gets removed stays in sight
                String note = o.getString("note");
                var lines = font.getSplitter().splitLines(note, lw - 4, net.minecraft.network.chat.Style.EMPTY);
                int cut = 0;
                ty++;
                for (int i = 0; i < Math.min(4, lines.size()); i++) {
                    String s = lines.get(i).getString();
                    cut = note.indexOf(s, cut) + s.length();
                    g.drawString(font, s, x + 8, ty, 0xFF9F80, false);
                    ty += 10;
                }
                int uy = y + 22 + PLAN + 3, end = y + H - (say.isEmpty() ? 1 : 22);
                for (var s : font.split(Component.literal(note.substring(cut).trim()), PLAN)) {
                    if (uy + 9 > end) break;
                    g.drawString(font, s, x + W - PLAN - 8, uy, 0xFF9F80, false);
                    uy += 10;
                }
            }
        }
        ty += 2;
        if (state.equals("REVIEW")) ty = text(g, "Price " + money(o.getLong("total")) + ". " + money(o.getLong("deposit")) + " is taken when you confirm; the rest is needed stage by stage.", x + 8, ty, lw - 4, 0xC0C8D0);
        else if (state.equals("ACTIVE")) ty = text(g, "Price " + money(o.getLong("total")) + ". Site account " + money(o.getLong("account")) + ", spent " + money(o.getLong("spent"))
                + ", still to pay " + money(o.getLong("need")) + ".", x + 8, ty, lw - 4, 0xC0C8D0);
        ty += 2;
        if (o.getBoolean("mine") && state.equals("ACTIVE") && o.contains("stuck")) {
            int stuck = o.getInt("stuck");
            button(x + 6, ty, lw, "Skip: " + font.plainSubstrByWidth(o.getString("stuckName"), lw - 40), true, () -> { CompoundTag d = id.copy(); d.putInt("slot", stuck); ask("skip", d); });
            ty += 16;
        }
        ListTag lines = rows(o, gone ? "gone" : "slots");
        int[] numbers = numbers(rows(o, "slots"));
        boolean review = state.equals("REVIEW"), mine = o.getBoolean("mine");
        if (review) button(x + 6, ty, lw, gone ? "Show the plan of work" : "Show what gets removed", true, () -> { gone = !gone; scroll = 0; });
        if (review) ty += 16;
        int bottom = y + H - (state.equals("SURVEY") ? 40 : 58) - (lines.size() > 1 ? 10 : 0);
        if (gone && lines.isEmpty()) text(g, "Nothing gets removed: only empty ground is built on.", x + 8, ty, lw - 4, 0xC0C8D0);
        int shown = scroll;
        for (int i = scroll; i < lines.size() && ty + 10 <= bottom; i++, shown++) {
            CompoundTag s = lines.getCompound(i);
            if (gone) {
                var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(s.getString("block")));
                g.drawString(font, font.plainSubstrByWidth(s.getInt("n") + " x " + block.getName().getString() + (s.getBoolean("tall") ? " (only if ticked)" : ""), lw - 4), x + 8, ty, s.getBoolean("tall") ? 0xFF9F80 : 0xC0C8D0, false);
            } else {
                String st = s.getString("state");
                String right = st.equals("DONE") ? "done" : st.equals("SKIPPED") ? "left out" : st.equals("WAITING") ? "waiting" : st.equals("BUILDING") ? s.getInt("pct") + "%" : money(s.getLong("price"));
                g.drawString(font, font.plainSubstrByWidth((numbers[i] > 0 ? numbers[i] + "  " : "") + s.getString("name"), lw - 68 - font.width(right)), x + 8, ty, st.equals("DONE") ? 0x80D080 : 0xC0C8D0, false);
                g.drawString(font, right, x + lw - 60 - font.width(right), ty, 0x9FB3C8, false);
                String kind = s.getString("kind");
                if (mine && state.equals("ACTIVE") && !st.equals("DONE") && !st.equals("SKIPPED") && (kind.equals("building") || kind.equals("block") || kind.equals("foundation") || kind.equals("wall") || kind.equals("pad"))) {
                    int slot = s.getInt("i");
                    button(x + lw - 34, ty - 2, 34, "Skip", true, () -> { CompoundTag d = id.copy(); d.putInt("slot", slot); ask("skip", d); });
                    ty += 3;
                }
            }
            ty += 11;
        }
        if (shown < lines.size()) g.drawString(font, (lines.size() - shown) + " more: use the mouse wheel.", x + 8, ty, 0x9FB3C8, false);
        int by = y + H - 40, half = (lw - 4) / 2;
        if (!mine) text(g, "Somebody else ordered this on your land. You can cancel it; unused money goes back to them.", x + 8, by - 24, lw - 4, 0xC0C8D0);
        else if (review) {
            button(x + 6, by - 16, lw, (tall ? "[x]" : "[ ]") + " Also remove natural blocks", true, () -> tall = !tall);
            button(x + 6, by, half, "Confirm and pay", true, () -> { CompoundTag d = id.copy(); d.putBoolean("tall", tall); ask("confirm", d); });
        } else if (state.equals("ACTIVE")) {
            button(x + 6, by - 16, half, "Pay next " + money(o.getLong("next")), o.getLong("next") > 0, () -> { CompoundTag d = id.copy(); d.putLong("amount", 0); ask("topup", d); });
            button(x + 10 + half, by - 16, half, "Pay all " + money(o.getLong("need")), o.getLong("need") > 0, () -> { CompoundTag d = id.copy(); d.putLong("amount", -1); ask("topup", d); });
        }
        String cancel = !state.equals("ACTIVE") ? "Drop this order" : sure ? "Really cancel? " + money(o.getLong("refund")) + " back" : "Cancel order";
        boolean tick = mine && !sure && o.getBoolean("tick");
        if (tick) button(x + 6, by, half, "Clear the ground", true, () -> { CompoundTag d = id.copy(); d.putBoolean("tall", true); ask("confirm", d); });
        if (!state.equals("DONE") && !state.equals("CANCELLED")) button(review || tick ? x + 10 + half : x + 6, by, review || tick ? half : lw, cancel, true, () -> {
            if (state.equals("ACTIVE") && !sure) { sure = true; return; }
            say = "";
            ask("cancel", id.copy());
        });
        int px = x + W - PLAN - 8, py = y + 22;
        int[] b = o.getIntArray("box");
        if (b.length == 4) {
            int side = Math.max(b[2] - b[0], b[3] - b[1]) + 1;
            g.fill(px, py, px + (b[2] - b[0] + 1) * PLAN / side, py + (b[3] - b[1] + 1) * PLAN / side, 0xFF2E4A2E);
            ListTag slots = rows(o, "slots");
            for (int i = 0; i < slots.size(); i++) {
                CompoundTag s = slots.getCompound(i);
                String kind = s.getString("kind"), st = s.getString("state");
                if (kind.equals("clear") || kind.equals("level") || kind.equals("foundation") || st.equals("SKIPPED")) continue;
                int color = st.equals("DONE") ? 0xFF80D080 : st.equals("WAITING") ? 0xFFE0A040 : st.equals("BUILDING") ? 0xFFE0E060
                        : kind.equals("fill") ? 0xFFD97030 : kind.equals("smooth") ? 0xFF8A6A3A
                        : kind.equals("road") ? 0xFF555555 : kind.equals("parking") ? 0xFF9A9A9A : kind.equals("power") ? 0xFFB08A40 : 0xFFB8C4D0;
                if (kind.equals("fence")) outline(g, px, py, side, s.getIntArray("r"), color);
                else box(g, px, py, side, s.getIntArray("r"), color, numbers[i] > 0 ? String.valueOf(numbers[i]) : "");
            }
            if (rows(o, "slots").stream().anyMatch(t -> ((CompoundTag) t).getString("kind").equals("fill") || ((CompoundTag) t).getString("kind").equals("smooth"))) {
                g.drawString(font, "Green: your land", px, py + PLAN + 2, 0x80D080, false);
                g.drawString(font, "Orange: fill, brown: slopes", px, py + PLAN + 11, 0xD97030, false);
            }
        }
    }

    @Override protected boolean click(double mx, double my, int b) {
        for (Button btn : List.copyOf(buttons))
            if (btn.on && mx >= btn.x && mx < btn.x + btn.w && my >= btn.y && my < btn.y + 13) { btn.run.run(); return true; }
        return super.click(mx, my, b);
    }
    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        int size = making ? 18 : order != null ? rows(order, gone ? "gone" : "slots").size() : rows(list, "orders").size();
        scroll = Math.max(0, Math.min(scroll - (int) Math.signum(dy), Math.max(0, size - 1)));
        return true;
    }
}
