/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.fort;

import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.Scroll;
import net.indcomplex.economy.Money;
import net.indcomplex.fort.FortNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

public class FortScreen extends FitScreen {
    private static final int W = 430, H = 264, MAP = 214, PX = 226, PW = W - PX - 6, HEAD = 20, FOOT = 34;
    private static final int BG = 0xF0151A20, PANEL = 0xFF1E252D, EDGE = 0xFF3A4652, BAR = 0xFF0E1216, GOLD = 0xFFE8A428,
            TXT = 0xFFF2F6FA, DIM = 0xFFB8C4D0, GREEN = 0xFF5CD07A, RED = 0xFFE5604F;
    private static final String[] LEVELS = {"Basic", "Strong", "Fortress"};

    private CompoundTag data = new CompoundTag();
    /** the open choice list of the clicked spot or cell, or null */
    private CompoundTag opts;
    private boolean people, confirm, cancelAsk;
    /** the arms row pressed once: it is bought on the second press */
    private String armed = "";
    private final Scroll list = new Scroll();
    private final List<Line> lines = new ArrayList<>();
    private String say = "";
    private boolean sayOk = true;
    private int selX = Integer.MIN_VALUE, selZ, ticks;
    private EditBox guest;
    private String guestText = "";

    private record Hit(int x, int y, int w, int h, Runnable run) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
    /** One row of the scrolling list: left text, right text, and what a click does (null = nothing). */
    private record Line(String left, String right, int colour, Runnable run) {}
    private final List<Hit> hits = new ArrayList<>();

    public FortScreen(CompoundTag data) {
        super(Component.literal("Defenses"));
        update(data);
    }

    void update(CompoundTag d) {
        if (d.getInt("claim") != data.getInt("claim") || d.getInt("depth") != data.getInt("depth")) { opts = null; selX = Integer.MIN_VALUE; list.off = 0; }
        data = d;
        net.indcomplex.client.milbase.BaseClient.learn(d.getList("weapons", Tag.TAG_COMPOUND));   // 042 milbase
        if (!d.getString("say").isEmpty()) { say = d.getString("say"); sayOk = d.getBoolean("ok"); }
    }

    void progress(CompoundTag d) {
        if (d.contains("run")) data.put("run", d.getCompound("run"));
        else if (data.contains("run")) { data.remove("run"); send("draft", draft()); }
    }

    void options(CompoundTag d) { opts = d; list.off = 0; }

    @Override protected void init() {
        fit(W, H);
        guest = new EditBox(font, left() + PX + 2, top() + H - FOOT - 17, PW - 60, 14, Component.literal("Player name"));
        guest.setMaxLength(16);
        guest.setValue(guestText);
        guest.setResponder(s -> guestText = s);
        guest.setHint(Component.literal("Player name"));
        addRenderableWidget(guest);
        guest.visible = people;
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        ticks++;
        if (data.contains("run")) { if (ticks % 40 == 0 && !cancelAsk) send("progress", new CompoundTag()); }
        else if (ticks % 100 == 0 && !confirm && data.getString("bad").contains("still loading")) send("draft", draft());
    }

    private int left() { return (width - W) / 2; }
    private int top() { return (height - H) / 2; }

    // ------------------------------------------------------------------ what is sent
    /** Which land, which ring, which wall and every pick. */
    private CompoundTag draft() {
        CompoundTag t = new CompoundTag();
        for (String k : new String[]{"claim", "depth", "tier"}) t.putInt(k, data.getInt(k));
        t.putString("wall", data.getString("wall"));
        t.put("picks", data.getList("picks", Tag.TAG_COMPOUND).copy());
        t.put("inside", data.getList("inside", Tag.TAG_COMPOUND).copy());
        return t;
    }

    private static void send(String action, CompoundTag t) { PacketDistributor.sendToServer(new FortNet.Req(action, t)); }

    private void ask(String action, String key, int value) {
        confirm = false; cancelAsk = false; say = "";
        CompoundTag t = draft();
        if (!key.isEmpty()) t.putInt(key, value);
        send(action, t);
    }

    private void wall(String id, int tier) {
        CompoundTag t = draft();
        t.putString("wall", id); t.putInt("tier", tier);
        confirm = false; opts = null;
        send("draft", t);
    }

    private void text(String action, String key, String value) {
        CompoundTag t = draft();
        t.putString(key, value);
        send(action, t);
    }

    private void pick(String choice) {
        CompoundTag t = draft();
        boolean ring = opts.getInt("n") > 0;
        ListTag all = t.getList(ring ? "picks" : "inside", Tag.TAG_COMPOUND);
        for (int i = all.size() - 1; i >= 0; i--) {
            CompoundTag p = all.getCompound(i);
            if (ring ? p.getInt("n") == opts.getInt("n") : p.getInt("x") == opts.getInt("x") && p.getInt("z") == opts.getInt("z")) all.remove(i);
        }
        // an empty spot just loses its pick; a built one asks for the takedown
        if (!choice.equals("NONE") || opts.getBoolean("built")) {
            CompoundTag p = new CompoundTag();
            if (ring) p.putInt("n", opts.getInt("n"));
            else { p.putInt("x", opts.getInt("x")); p.putInt("z", opts.getInt("z")); }
            p.putString("c", choice);
            all.add(p);
        }
        t.put(ring ? "picks" : "inside", all);
        confirm = false; say = ""; opts = null;
        send("draft", t);
    }

    // ------------------------------------------------------------------ drawing
    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        hits.clear();
        renderTransparentBackground(g);
        int x = left(), y = top();
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, EDGE);
        g.fill(x, y, x + W, y + H, BG);
        g.fill(x, y, x + W, y + HEAD, BAR);
        g.fill(x, y + HEAD - 1, x + W, y + HEAD, GOLD);
        g.drawString(font, "DEFENSES", x + 7, y + 6, GOLD, false);
        String land = data.getString("land");
        g.drawString(font, font.plainSubstrByWidth(land, 108), x + 66, y + 6, TXT, false);
        button(g, x + 178, y + 3, 40, "Home", true, mx, my, net.indcomplex.client.news.TabletApps::home);
        if (data.getInt("lands") > 1) button(g, x + 222, y + 3, 52, "Next land", true, mx, my, () -> ask("open", "step", 1));
        button(g, x + 276, y + 3, 72, "Draw by hand", true, mx, my, () -> net.indcomplex.client.construct.ConstructClient.openByHand("walls"));
        String money = Money.fmt(data.getLong("bal"));
        g.drawString(font, money, x + W - 7 - font.width(money), y + 6, TXT, false);

        drawMap(g, x + 6, y + HEAD + 4, mx, my);

        int rx = x + PX, ry = y + HEAD + 4;
        tab(g, rx, ry, 64, "Walls", !people, mx, my, () -> page(false));
        int w = data.getList("warn", Tag.TAG_STRING).size();
        tab(g, rx + 66, ry, 110, w > 0 ? "People, arms (" + w + ")" : "People, arms", people, mx, my, () -> page(true));
        guest.visible = people;
        lines.clear();
        if (people) drawPeople(g, rx, ry + 17, mx, my);
        else drawWalls(g, rx, ry + 17, mx, my);

        g.fill(x, y + H - FOOT, x + W, y + H, BAR);
        drawFoot(g, x, y + H - FOOT, mx, my);
        if (guest.visible) guest.render(g, mx, my, pt);
    }

    private void page(boolean p) { armed = ""; people = p; list.off = 0; opts = null; confirm = false; cancelAsk = false; }

    private void drawMap(GuiGraphics g, int x, int y, int mx, int my) {
        g.fill(x, y, x + MAP, y + MAP - 20, PANEL);
        int w = data.getInt("w"), h = data.getInt("h");
        byte[] cells = data.getByteArray("cells");
        if (w <= 0 || h <= 0 || cells.length < w * h) return;
        int view = MAP - 20, c = Math.max(3, Math.min(20, Math.min(view / w, view / h)));
        int ox = x + (MAP - c * w) / 2, oy = y + (view - c * h) / 2, x0 = data.getInt("x0"), z0 = data.getInt("z0");
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
            int kind = cells[j * w + i];
            if (kind == 0) continue;
            int cx = x0 + i, cz = z0 + j, ax = ox + i * c, ay = oy + j * c;
            CompoundTag spot = spotAt(cx, cz);
            String choice = spot != null ? pickOf("picks", "n", spot.getInt("n")) : insideAt(cx, cz);
            if (choice.isEmpty()) choice = builtAt(cx, cz);
            if (choice.equals("NONE")) choice = "";
            int fill = spot == null ? 0xFF2C3540 : spot.getString("no").isEmpty() ? 0xFF2F6B42 : 0xFF565C64;
            if (spot != null && spot.getBoolean("built")) fill = 0xFF8796A8;
            if (!choice.isEmpty()) fill = colour(choice);
            g.fill(ax, ay, ax + c - 1, ay + c - 1, fill);
            if (!choice.isEmpty() && c >= 9) g.drawString(font, letter(choice), ax + (c - font.width(letter(choice))) / 2, ay + (c - 8) / 2, 0xFF10151A, false);
            if (cx == selX && cz == selZ) g.renderOutline(ax - 1, ay - 1, c + 1, c + 1, TXT);
            if (mx >= ax && mx < ax + c && my >= ay && my < ay + c) g.renderOutline(ax - 1, ay - 1, c + 1, c + 1, GOLD);
            hits.add(new Hit(ax, ay, c, c, () -> {
                people = false; selX = cx; selZ = cz; confirm = false; say = "";
                CompoundTag t = draft();
                t.putInt("x", cx); t.putInt("z", cz);
                send("opts", t);
            }));
        }
        int px = ox + (int) ((data.getDouble("px") / 8 - x0) * c), pz = oy + (int) ((data.getDouble("pz") / 8 - z0) * c);
        if (px >= x && px < x + MAP && pz >= y && pz < y + view) { g.fill(px - 2, pz - 2, px + 3, pz + 3, 0xFF000000); g.fill(px - 1, pz - 1, px + 2, pz + 2, 0xFF60A5FA); }
        g.drawString(font, "Green fits. Grey: click why. North up.", x, y + view + 2, DIM, false);
    }

    private CompoundTag spotAt(int x, int z) {
        for (Tag t : data.getList("spots", Tag.TAG_COMPOUND)) { CompoundTag s = (CompoundTag) t; if (s.getInt("x") == x && s.getInt("z") == z) return s; }
        return null;
    }
    private String pickOf(String list, String key, int value) {
        for (Tag t : data.getList(list, Tag.TAG_COMPOUND)) { CompoundTag s = (CompoundTag) t; if (s.getInt(key) == value) return s.getString("c"); }
        return "";
    }
    /** The inside piece covering this cell (pieces are 1x1, 2x1 or 2x2 cells, their pick is the north-west one). */
    private String insideAt(int x, int z) {
        for (Tag t : data.getList("inside", Tag.TAG_COMPOUND)) {
            CompoundTag s = (CompoundTag) t;
            String c = s.getString("c");
            int w = c.equals("BUNKER") || c.equals("COMMAND_POST") || c.equals("AMMO_DUMP") || c.equals("BARRACKS") ? 2 : 1, d = c.equals("COMMAND_POST") || c.equals("AMMO_DUMP") || c.equals("BARRACKS") ? 2 : 1;
            if (x >= s.getInt("x") && x < s.getInt("x") + w && z >= s.getInt("z") && z < s.getInt("z") + d) return c;
        }
        return "";
    }

    private String builtAt(int x, int z) {
        for (Tag t : data.getList("built", Tag.TAG_COMPOUND)) { CompoundTag s = (CompoundTag) t; if (s.getInt("x") == x && s.getInt("z") == z) return s.getString("c"); }
        return "";
    }

    private static int colour(String c) {
        return switch (c) {
            case "WALL" -> 0xFFC9B27C; case "VEHICLE_GATE" -> 0xFFE8A428; case "CHECKPOINT" -> 0xFFF07D35;
            case "CORNER_TOWER", "WATCHTOWER" -> 0xFF5FA8E8; case "GUN" -> 0xFFE5604F; case "FLOODLIGHT" -> 0xFFF6E96B;
            case "CAMERA" -> 0xFF8ED6D0; case "BUNKER" -> 0xFFA59BD0; case "COMMAND_POST" -> 0xFFD88BC0; case "AMMO_DUMP" -> 0xFFB98A5A; case "BARRACKS" -> 0xFF7FA65A;
            default -> 0xFFCCCCCC;
        };
    }
    // 042 milbase: below
    private final net.indcomplex.client.milbase.Arms arms = new net.indcomplex.client.milbase.Arms();
    /** The picked pieces that have spots for a weapon or sentry: "f:cellX,cellZ" -> those spots. */
    private java.util.Map<String, List<net.indcomplex.client.milbase.Arms.Spot>> armed(java.util.Map<String, String> names) {
        java.util.Map<String, List<net.indcomplex.client.milbase.Arms.Spot>> out = new java.util.LinkedHashMap<>();
        for (String list : new String[]{"picks", "inside"}) for (Tag t : data.getList(list, Tag.TAG_COMPOUND)) {
            CompoundTag p = (CompoundTag) t;
            int x = p.getInt("x"), z = p.getInt("z");
            if (list.equals("picks")) {
                boolean found = false;
                for (Tag q : data.getList("spots", Tag.TAG_COMPOUND)) { CompoundTag s = (CompoundTag) q; if (s.getInt("n") == p.getInt("n")) { x = s.getInt("x"); z = s.getInt("z"); found = true; break; } }
                if (!found) continue;
            }
            String what = switch (p.getString("c")) {
                case "CORNER_TOWER" -> "Corner tower"; case "WATCHTOWER" -> "Watchtower"; case "BUNKER" -> "Bunker"; case "COMMAND_POST" -> "Security Office";
                case "GUN" -> "Gun Pit"; case "VEHICLE_GATE" -> "Gate"; case "CHECKPOINT" -> "Checkpoint gate"; default -> "";
            };
            var spots = net.indcomplex.client.milbase.Arms.spots(data.getCompound("mounts").getList(p.getString("c"), Tag.TAG_COMPOUND));
            if (spots.isEmpty()) continue;
            out.put("f:" + x + "," + z, spots);
            names.put("f:" + x + "," + z, what + " at " + (x * 8 + 4) + ", " + (z * 8 + 4));
        }
        return out;
    }
    private void armsLines() {
        java.util.Map<String, String> names = new java.util.HashMap<>();
        var all = armed(names);
        arms.keep(all);
        if (all.isEmpty()) return;
        lines.add(new Line("Weapons and sentries to install", "", GOLD, null));
        all.forEach((key, spots) -> {
            int n = arms.count(key);
            lines.add(new Line(names.get(key), n == 0 ? "choose" : n + " of " + spots.size(), TXT, () -> minecraft.setScreen(new net.indcomplex.client.milbase.ArmsPick(this, arms, key, names.get(key), spots))));
        });
    }

    private static String letter(String c) {
        return switch (c) {
            case "VEHICLE_GATE" -> "G"; case "CHECKPOINT" -> "C"; case "CORNER_TOWER" -> "T"; case "WATCHTOWER" -> "W"; case "GUN" -> "U";
            case "FLOODLIGHT" -> "L"; case "CAMERA" -> "V"; case "BUNKER" -> "B"; case "COMMAND_POST" -> "H"; case "AMMO_DUMP" -> "A"; case "BARRACKS" -> "K";
            default -> "";
        };
    }

    private void drawWalls(GuiGraphics g, int x, int y, int mx, int my) {
        String wall = data.getString("wall");
        int tier = data.getInt("tier");
        String[][] walls = {{"fence", "Fence"}, {"twall", "Blast panel"}, {"hesco", "Heavy wall"}};
        int bx = x;
        for (String[] k : walls) {
            int bw = k[0].equals("fence") ? 44 : 70;
            button(g, bx, y, bw, k[1], !wall.equals(k[0]), mx, my, () -> wall(k[0], tier));
            bx += bw + 3;
        }
        y += 15;
        g.drawString(font, "Height", x, y + 3, DIM, false);
        String[] heights = {"Low", "Mid", "High"};
        for (int i = 0; i < 3; i++) { int t = i; button(g, x + 38 + i * 29, y, 27, heights[i], tier != i, mx, my, () -> wall(wall, t)); }
        boolean in = data.getInt("depth") > 0;
        button(g, x + 130, y, PW - 130, in ? "8 in" : "On edge", true, mx, my, () -> {
            CompoundTag t = draft();
            t.putInt("depth", in ? 0 : 1); t.put("picks", new ListTag()); t.put("inside", new ListTag());
            confirm = false;
            send("draft", t);
        });
        y += 15;
        for (int i = 0; i < 3; i++) { int lv = i; button(g, x + i * 66, y, 63, LEVELS[i], true, mx, my, () -> { opts = null; ask("level", "level", lv); }); }
        y += 17;

        if (opts == null) {
            for (FormattedCharSequence l : wrap("Click a spot on the map to choose what stands there, or press a level to fill them all. Nothing is charged before you press Order."
                    + (net.indcomplex.core.Lanes.on("milbase") ? " Every wall takes sentries on top, a High Heavy wall guards too: Base app, when it stands." : ""), PW)) {
                g.drawString(font, l, x, y, DIM, false); y += 10;
            }
            ListTag info = data.getList("info", Tag.TAG_STRING);
            y += 4;
            for (int i = 0; i < info.size(); i++) for (FormattedCharSequence l : wrap(info.getString(i), PW)) {
                if (y > top() + H - FOOT - 10 || y > top() + H - FOOT - 60 && !data.getList("picks", Tag.TAG_COMPOUND).isEmpty()) break;
                g.drawString(font, l, x, y, GOLD, false); y += 10;
            }
            armsLines();   // 042 milbase
            if (!lines.isEmpty()) drawList(g, x, y + 2, top() + H - FOOT - 4 - y, mx, my);
            return;
        }
        g.drawString(font, font.plainSubstrByWidth(opts.getString("title"), PW), x, y, TXT, false);
        y += 11;
        for (Tag t : opts.getList("list", Tag.TAG_COMPOUND)) {
            CompoundTag o = (CompoundTag) t;
            String no = o.getString("no"), id = o.getString("c");
            if (no.isEmpty()) lines.add(new Line(o.getString("label"), o.getLong("price") > 0 ? Money.fmt(o.getLong("price")) : "", TXT, () -> pick(id)));
            else {
                lines.add(new Line(o.getString("label"), "", 0xFF7A848E, null));
                for (String s : plain(no, PW - 14)) lines.add(new Line("  " + s, "", RED, null));
            }
        }
        drawList(g, x, y, top() + H - FOOT - 2 - y, mx, my);
    }

    private void drawPeople(GuiGraphics g, int x, int y, int mx, int my) {
        boolean base = net.indcomplex.core.Lanes.on("milbase");   // 042 milbase
        int bw = base ? 64 : 96;
        button(g, x, y, bw, base ? "Post guards" : "Post the guards", true, mx, my, () -> ask("post", "", 0));
        button(g, x + bw + 3, y, bw, base ? "Man guns" : "Man the guns", true, mx, my, () -> ask("man", "", 0));
        if (base) button(g, x + 2 * bw + 6, y, 64, "Base page", true, mx, my, () -> net.indcomplex.client.milbase.BaseClient.open(""));
        y += 16;
        for (Tag t : data.getList("warn", Tag.TAG_STRING))
            for (String s : plain(t.getAsString(), PW - 8)) lines.add(new Line(s, "", RED, null));
        lines.add(new Line("Arms and guards", "", GOLD, null));
        if (!data.getBoolean("command"))
            for (String s : plain("Sold here once your Security Office or Command Center Hall stands. Order one in the Builders app.", PW - 8)) lines.add(new Line(s, "", DIM, null));
        else for (Tag t : data.getList("shop", Tag.TAG_COMPOUND)) {
            CompoundTag o = (CompoundTag) t;
            String id = o.getString("id");
            String label = o.getString("label");
            if (label.isEmpty()) label = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))).getHoverName().getString();
            boolean again = id.equals(armed);
            lines.add(new Line("+ " + label, (again ? "Press again, " : "") + Money.fmt(o.getLong("price")), again ? GOLD : TXT, () -> {
                if (!id.equals(armed)) { armed = id; return; }
                armed = "";
                text("buy", "item", id);
            }));
        }
        lines.add(new Line("Guests (guards leave them alone)", "", GOLD, null));
        ListTag guests = data.getList("guests", Tag.TAG_STRING);
        if (guests.isEmpty()) lines.add(new Line("Nobody yet.", "", DIM, null));
        for (Tag t : guests) {
            String name = t.getAsString();
            lines.add(new Line(name, "remove", TXT, () -> text("guest_del", "name", name)));
        }
        drawList(g, x, y, top() + H - FOOT - 20 - y, mx, my);
        button(g, x + PW - 56, top() + H - FOOT - 17, 56, "Add guest", true, mx, my, () -> {
            if (!guestText.isBlank()) { text("guest_add", "name", guestText.trim()); guest.setValue(""); }
        });
    }

    private void drawList(GuiGraphics g, int x, int y, int h, int mx, int my) {
        int rows = Math.max(1, h / 11), from = list.set(lines.size(), rows);
        for (int i = from; i < Math.min(lines.size(), from + rows); i++) {
            Line l = lines.get(i);
            int ry = y + (i - from) * 11;
            boolean over = l.run() != null && mx >= x && mx < x + PW - 6 && my >= ry && my < ry + 11;
            if (l.run() != null) { g.fill(x, ry, x + PW - 6, ry + 10, over ? 0xFF2C3742 : PANEL); hits.add(new Hit(x, ry, PW - 6, 11, l.run())); }
            int rw = l.right().isEmpty() ? 0 : font.width(l.right()) + 6;
            g.drawString(font, font.plainSubstrByWidth(l.left(), PW - 10 - rw), x + 2, ry + 1, l.colour(), false);
            if (rw > 0) g.drawString(font, l.right(), x + PW - 2 - rw, ry + 1, over ? GOLD : DIM, false);
        }
        list.bar(g, x + PW - 4, y, rows * 11);
    }

    private void drawFoot(GuiGraphics g, int x, int y, int mx, int my) {
        CompoundTag run = data.getCompound("run");
        boolean running = run.contains("id");
        String text = say;
        int colour = sayOk ? GREEN : RED;
        if (text.isEmpty()) { text = data.getString("open"); colour = text.startsWith("Ring open") ? GOLD : DIM; }
        int i = 0;
        for (String s : plain(text, W - 172)) { if (i == 3) break; g.drawString(font, s, x + 7, y + 3 + i++ * 10, colour, false); }
        if (running) {
            g.drawString(font, "Builders: " + run.getInt("done") + " of " + run.getInt("all"), x + W - 158, y + 5, TXT, false);
            button(g, x + W - 158, y + 17, 152, cancelAsk ? "Press again: stop, get " + Money.fmt(run.getLong("back")) : "Cancel the order", true, mx, my, () -> {
                if (!cancelAsk) { cancelAsk = true; return; }
                ask("cancel", "id", run.getInt("id"));
            });
            return;
        }
        long total = data.getLong("total");
        boolean can = !(data.getList("picks", Tag.TAG_COMPOUND).isEmpty() && data.getList("inside", Tag.TAG_COMPOUND).isEmpty()) && data.getString("bad").isEmpty();
        long guns = arms.total();   // 042 milbase: weapons are charged with the order, on their own line
        g.drawString(font, !arms.isEmpty() ? font.plainSubstrByWidth("Total " + (guns < 0 ? "..." : Money.fmt(Math.max(0, total) + guns) + ", weapons " + Money.fmt(guns)), 152)
                : total < 0 ? "You get back " + Money.fmt(-total) : "Builders, total " + Money.fmt(total), x + W - 158, y + 5, TXT, false);
        button(g, x + W - 158, y + 17, 100, confirm ? "Press again: pay" : "Order", can, mx, my, () -> {
            if (!confirm) { confirm = true; say = ""; return; }
            CompoundTag t = draft();
            t.putLong("price", total);
            arms.write(t);   // 042 milbase
            confirm = false;
            send("order", t);
        });
        button(g, x + W - 55, y + 17, 49, "Clear", true, mx, my, () -> {
            CompoundTag t = draft();
            t.put("picks", new ListTag()); t.put("inside", new ListTag());
            confirm = false; opts = null; say = "";
            send("draft", t);
        });
    }

    private void button(GuiGraphics g, int x, int y, int w, String label, boolean on, int mx, int my, Runnable run) {
        boolean over = on && mx >= x && mx < x + w && my >= y && my < y + 13;
        g.fill(x, y, x + w, y + 13, over ? 0xFF3B4856 : on ? 0xFF2C3742 : 0xFF20262D);
        g.renderOutline(x, y, w, 13, over ? GOLD : EDGE);
        String s = font.plainSubstrByWidth(label, w - 4);
        g.drawString(font, s, x + (w - font.width(s)) / 2, y + 3, on ? TXT : 0xFF8A94A0, false);
        if (on) hits.add(new Hit(x, y, w, 13, run));
    }

    private void tab(GuiGraphics g, int x, int y, int w, String label, boolean sel, int mx, int my, Runnable run) {
        boolean over = mx >= x && mx < x + w && my >= y && my < y + 13;
        g.fill(x, y, x + w, y + 13, sel ? 0xFF2C3742 : over ? 0xFF252E37 : PANEL);
        if (sel) g.fill(x, y + 12, x + w, y + 13, GOLD);
        g.drawString(font, label, x + 5, y + 3, sel ? TXT : DIM, false);
        hits.add(new Hit(x, y, w, 13, run));
    }

    private List<FormattedCharSequence> wrap(String s, int w) { return font.split(FormattedText.of(s), w); }
    private List<String> plain(String s, int w) {
        List<String> out = new ArrayList<>();
        for (FormattedText t : font.getSplitter().splitLines(s, w, net.minecraft.network.chat.Style.EMPTY)) out.add(t.getString());
        return out;
    }

    @Override protected boolean click(double mx, double my, int b) {
        for (int i = hits.size() - 1; i >= 0; i--) if (b == 0 && hits.get(i).in(mx, my)) { hits.get(i).run().run(); return true; }
        return super.click(mx, my, b);
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) { list.wheel(dy, 3); return true; }
}
