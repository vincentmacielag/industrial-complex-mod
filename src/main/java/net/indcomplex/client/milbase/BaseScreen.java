/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.milbase;

import net.indcomplex.client.business.CompaniesScreen;
import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.Scroll;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.client.property.RealtyClient;
import net.indcomplex.economy.Money;
import net.indcomplex.garrison.GarrisonNet;
import net.indcomplex.garrison.Tier;
import net.indcomplex.milbase.Weapon;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Tablet app "Base": the map of one site with its numbered spots on the left; overview, posts, weapons, crew and contracts on the right.
 * Shows only what the server sent and sends back what was shown; anything that costs money needs a second press with the price on the button.
 */
public final class BaseScreen extends FitScreen {
    private static final int W = 430, H = 262, HEAD = 20, MAP = 150, RX = MAP + 14, RW = W - RX - 8, FOOT = 26;
    private static final int BG = 0xF0151A20, PANEL = 0xFF1E252D, EDGE = 0xFF3A4652, BAR = 0xFF0E1216;
    static final int GOLD = 0xFFE8A428, TXT = 0xFFF2F6FA, DIM = 0xFFB8C4D0;
    static final int GREEN = 0xFF5CD07A, AMBER = 0xFFFBBF24, RED = 0xFFF0705F;
    private static final String[] TABS = {"Overview", "Posts", "Weapons", "Crew", "Contracts"};

    private CompoundTag st;
    private String tab = TABS[0];
    String say = "";
    /** 043: the page Automation covers the map and the tabs */
    boolean auto, sayOk = true;
    private final AutoPage page = new AutoPage(this);
    long money() { return st.getLong("money"); }
    int claim() { return st.getInt("claim"); }
    int width(String s) { return font.width(s); }
    private boolean fill, load = true;
    /** the spot whose page is open; "" = the list */
    private String spot = "";
    /** the button pressed once; it acts on the second press */
    String armed = "";
    private int ticks;
    private final Scroll list = new Scroll();
    private String hireFor = "";
    private int hireWait;
    private final Set<String> knew = new HashSet<>();

    private record Hit(int x, int y, int w, int h, Runnable run) { boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; } }
    /** One row of the list. right = the button on it, "" = none. */
    private record Line(String left, int colour, String right, Runnable run) {}
    private final List<Hit> hits = new ArrayList<>();
    private final List<Line> lines = new ArrayList<>();

    BaseScreen(CompoundTag t) { super(Component.translatable("screen.indcomplex.base")); st = t; }

    void update(CompoundTag t) {
        if (!t.getString("site").equals(st.getString("site"))) { spot = ""; list.off = 0; fill = false; hireFor = ""; }
        st = t;
        if (t.getString("page").equals("auto")) auto = true;
        if (!t.getString("say").isEmpty()) { say = t.getString("say"); sayOk = t.getBoolean("ok"); }
        if (!spot.isEmpty() && spotTag(spot) == null) { spot = ""; list.off = 0; }
        if (!hireFor.isEmpty()) for (Tag x : staff()) {
            CompoundTag p = (CompoundTag) x;
            if (!knew.contains(id(p)) && p.getString("post").isEmpty()) { assign(hireFor, p); hireFor = ""; break; }
        }
    }

    private ListTag spots() { return st.getList("spots", Tag.TAG_COMPOUND); }
    private ListTag staff() { return st.getList("staff", Tag.TAG_COMPOUND); }
    private static String id(CompoundTag person) { Tag t = person.get("id"); return t == null ? "" : t.getAsString(); }
    private CompoundTag spotTag(String key) { for (Tag t : spots()) if (((CompoundTag) t).getString("key").equals(key)) return (CompoundTag) t; return null; }
    private int number(String key) { ListTag l = spots(); for (int i = 0; i < l.size(); i++) if (l.getCompound(i).getString("key").equals(key)) return i + 1; return 0; }
    private static boolean kind(CompoundTag s, String k) { return s.getString("kind").equalsIgnoreCase(k); }
    private static boolean held(CompoundTag s) { return !s.getString("holderName").isEmpty(); }
    private static boolean standing(CompoundTag s) { return s.getString("state").equalsIgnoreCase("STANDING"); }
    /** Too far away for the server to see what stands there. */
    private static boolean far(CompoundTag s) { return s.getString("state").equalsIgnoreCase("FAR") || s.getString("state").isEmpty() && s.getString("why").startsWith("Far away"); }
    /** Somebody stands at this gun without a fixed post, sent there by radio. */
    private static String visitor(CompoundTag s) { return held(s) ? "" : s.getString("gunner"); }
    private static boolean waiting(CompoundTag s) { return s.getString("state").equalsIgnoreCase("WAITING"); }
    private static int ammo(CompoundTag s) { return s.contains("ammo") ? s.getInt("ammo") : -1; }
    /** Green filled and fine, amber free or waiting, red with a problem. */
    static int look(CompoundTag s) {
        boolean weapon = !kind(s, "GUARD") && !kind(s, "SEAT");
        if (far(s) && !held(s)) return DIM;
        if (weapon ? !standing(s) && !waiting(s) : !held(s)) return s.getString("why").isEmpty() ? AMBER : RED;
        if (!s.getString("why").isEmpty() && !s.getString("why").startsWith("Far away")) return RED;
        if (!weapon) return GREEN;
        if (waiting(s)) return AMBER;
        if (ammo(s) >= 0 && ammo(s) <= 10) return RED;
        return kind(s, "MOUNT") && !held(s) && visitor(s).isEmpty() ? AMBER : GREEN;
    }
    private static String low(String s) { return s.isEmpty() ? "on the way" : Character.toLowerCase(s.charAt(0)) + s.substring(1); }
    private static String weapon(CompoundTag s) { Weapon w = Weapon.of(s.getString("weapon")); return w == null || w == Weapon.NONE ? "" : w.label; }
    private String status(CompoundTag s) {
        String why = s.getString("why");
        if (kind(s, "GUARD") || kind(s, "SEAT")) return held(s) ? s.getString("holderName") + (s.getBoolean("there") ? "" : ": " + low(s.getString("man"))) + (why.isEmpty() ? "" : ". " + why) : why.isEmpty() ? "free" : why;
        if (waiting(s)) return weapon(s) + ": " + (why.isEmpty() ? "installed when you are near" : why);
        if (!standing(s)) return why.isEmpty() ? "free" : why;
        return weapon(s) + (ammo(s) >= 0 ? ", " + ammo(s) + "% ammo" : "") + (kind(s, "MOUNT") ? held(s) ? ", " + s.getString("holderName") + (s.getBoolean("there") ? "" : ": " + low(s.getString("man"))) : visitor(s).isEmpty() ? ", no gunner" : ", " + visitor(s) + " for now" : "") + (why.isEmpty() ? "" : ". " + why);
    }
    /** Takes a person now: a guard post, or a mount with a weapon standing. */
    private static boolean takesPerson(CompoundTag s) { return kind(s, "GUARD") || kind(s, "MOUNT") && standing(s); }

    // ------------------------------------------------------------------ what is sent
    CompoundTag data() { CompoundTag t = new CompoundTag(); t.putString("site", st.getString("site")); return t; }
    void send(String action, CompoundTag t) { BaseClient.send(action, t); }
    private void spotDo(String action, String key) { CompoundTag t = data(); t.putString("spot", key); send(action, t); }
    private void assign(String key, CompoundTag person) {
        CompoundTag t = data();
        t.putString("spot", key);
        if (person.get("id") != null) t.put("staff", person.get("id").copy());
        send("post.assign", t);
    }
    private void hire(int tier, String key) {
        knew.clear();
        for (Tag x : staff()) knew.add(id((CompoundTag) x));
        hireFor = key; hireWait = 300;
        CompoundTag t = data();
        t.putString("a", "hire"); t.putInt("tier", tier);
        PacketDistributor.sendToServer(new GarrisonNet.Act(t));
        say = "Hired guard: he is sent to this post as soon as he reports for duty."; sayOk = true;
        send("open", data());
    }

    @Override public void tick() {
        ticks++;
        if (!hireFor.isEmpty()) { if (--hireWait <= 0) { hireFor = ""; say = "Nobody has reported yet. If hiring worked he comes when the site is loaded; then pick him here."; sayOk = false; } else if (ticks % 40 == 0) send("open", data()); }
        else if (ticks % (auto ? 40 : 200) == 0) BaseClient.refresh(data());
    }

    // ------------------------------------------------------------------ drawing
    @Override protected void init() { fit(W, H); }
    @Override public boolean isPauseScreen() { return false; }
    private int left() { return (width - W) / 2; }
    private int top() { return (height - H) / 2; }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        hits.clear(); lines.clear(); names.clear();
        renderTransparentBackground(g);
        int x = left(), y = top();
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, EDGE);
        g.fill(x, y, x + W, y + H, BG);
        g.fill(x, y, x + W, y + HEAD, BAR);
        g.fill(x, y + HEAD - 1, x + W, y + HEAD, GOLD);
        g.drawString(font, "BASE", x + 7, y + 6, GOLD, false);
        g.drawString(font, cut(st.getString("name"), 108), x + 36, y + 6, TXT, false);
        ListTag sites = st.getList("sites", Tag.TAG_COMPOUND);
        boolean air = st.contains("claim");
        button(g, x + 148, y + 3, 66, "Air defense", air, mx, my, () -> { if (!air) return; if (st.getCompound("crew").getBoolean("dark")) net.indcomplex.client.airdef.AirDefClient.openSpots(st.getInt("claim")); else net.indcomplex.client.airdef.AirDefClient.openHere(st.getInt("claim")); });
        if (sites.size() > 1) button(g, x + 218, y + 3, 56, "Next site", true, mx, my, () -> nextSite(sites));
        button(g, x + 278, y + 3, 40, "Home", true, mx, my, TabletApps::home);
        button(g, x + 322, y + 3, 72, "Show in world", true, mx, my, () -> { SpotMarks.show(); onClose(); });
        button(g, x + W - 18, y + 3, 14, "x", true, mx, my, this::onClose);

        if (auto) { page.draw(g, font, st.getCompound("auto"), x + 6, y + HEAD + 4, W - 12, y + H - FOOT - 2, mx, my); foot(g, x, y); return; }
        map(g, x + 6, y + HEAD + 4, mx, my);

        int rx = x + RX, ry = y + HEAD + 4, bx = rx;
        for (String t : TABS) {
            int w = font.width(t) + 8;
            boolean on = t.equals(tab), over = mx >= bx && mx < bx + w && my >= ry && my < ry + 13;
            g.fill(bx, ry, bx + w, ry + 13, on ? 0xFF2C3742 : over ? 0xFF252E37 : PANEL);
            if (on) g.fill(bx, ry + 12, bx + w, ry + 13, GOLD);
            g.drawString(font, t, bx + 4, ry + 3, on ? TXT : DIM, false);
            hits.add(new Hit(bx, ry, w, 13, () -> page(t)));
            names.put(t, () -> page(t));
            bx += w + 2;
        }
        int cy = ry + 18, bottom = y + H - FOOT - 3;
        CompoundTag at = spot.isEmpty() ? null : spotTag(spot);
        if (fill) fillPage(g, rx, cy, mx, my);
        else if (at != null) cy = spotPage(g, rx, cy, at, mx, my);
        else switch (tab) {
            case "Posts" -> cy = posts(g, rx, cy, mx, my);
            case "Weapons" -> cy = weapons(g, rx, cy);
            case "Crew" -> cy = crew(g, rx, cy);
            case "Contracts" -> cy = contracts(g, rx, cy, mx, my);
            default -> cy = overview(g, rx, cy, mx, my);
        }
        if (!lines.isEmpty()) rows(g, rx, cy, bottom - cy, mx, my);

        foot(g, x, y);
    }
    private void foot(GuiGraphics g, int x, int y) {
        g.fill(x, y + H - FOOT, x + W, y + H, BAR);
        int i = 0;
        String foot = say.isEmpty() ? "You pay with " + (st.getString("payer").isEmpty() ? "your own money" : st.getString("payer")) + ": " + Money.fmt(st.getLong("money")) : say;
        for (String s : wrap(foot, W - 14)) { if (i == 2) break; g.drawString(font, s, x + 7, y + H - FOOT + 4 + i++ * 10, say.isEmpty() ? DIM : sayOk ? GREEN : RED, false); }
    }

    void page(String t) { tab = t; spot = ""; armed = ""; fill = false; list.off = 0; say = ""; }
    private void openSpot(String key) { spot = key; armed = ""; fill = false; list.off = 0; say = ""; }
    private void nextSite(ListTag sites) {
        int at = 0;
        for (int i = 0; i < sites.size(); i++) if (sites.getCompound(i).getString("key").equals(st.getString("site"))) at = i;
        CompoundTag t = new CompoundTag();
        t.putString("site", sites.getCompound((at + 1) % sites.size()).getString("key"));
        say = "";
        send("open", t);
    }

    private void map(GuiGraphics g, int x, int y, int mx, int my) {
        g.fill(x, y, x + MAP, y + MAP, PANEL);
        int[] box = st.getIntArray("box"), land = st.getIntArray("land");
        if (box.length < 4) return;
        double span = Math.max(16, Math.max(box[2] - box[0] + 1, box[3] - box[1] + 1) + 6), k = (MAP - 8) / span;
        double cx = (box[0] + box[2] + 1) / 2.0, cz = (box[1] + box[3] + 1) / 2.0;
        int mxc = x + MAP / 2, myc = y + MAP / 2;
        clip(g, x, y, x + MAP, y + MAP);
        for (int i = 0; i + 3 < land.length; i += 4)
            g.fill((int) (mxc + (land[i] - cx) * k), (int) (myc + (land[i + 1] - cz) * k), (int) Math.ceil(mxc + (land[i + 2] + 1 - cx) * k), (int) Math.ceil(myc + (land[i + 3] + 1 - cz) * k), 0xFF2A3A30);
        ListTag l = spots();
        int[][] at = apart(l, x, y, mxc, myc, cx, cz, k);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag s = l.getCompound(i);
            int px = at[i][0], py = at[i][1];
            String key = s.getString("key");
            boolean over = mx >= px - 3 && mx <= px + 3 && my >= py - 3 && my <= py + 3;
            mark(g, px, py, s, key.equals(spot) || over ? TXT : 0xFF000000);
            if (over) { String t = (i + 1) + "  " + s.getString("label"); int w = Math.min(MAP - 4, font.width(t)); int tx = Math.max(x + 2, Math.min(px + 6, x + MAP - w - 2)); g.fill(tx - 1, py - 14, tx + w + 1, py - 4, 0xE0000000); g.drawString(font, cut(t, w), tx, py - 13, TXT, false); }
            hits.add(new Hit(px - 3, py - 3, 7, 7, () -> openSpot(key)));
        }
        if (minecraft.player != null) {
            int px = (int) (mxc + (minecraft.player.getX() - cx) * k), py = (int) (myc + (minecraft.player.getZ() - cz) * k);
            g.fill(px - 2, py - 2, px + 2, py + 2, 0xFF000000); g.fill(px - 1, py - 1, px + 1, py + 1, 0xFF60A5FA);
        }
        String you = "North is up. Blue is you.";
        g.fill(x + 2, y + MAP - 12, x + 8 + font.width(you), y + MAP - 2, 0xB0151A20);
        g.drawString(font, you, x + 5, y + MAP - 11, DIM, false);
        g.disableScissor();
        int ly = y + MAP + 4;
        String[][] key = {{"GUARD", "guard post"}, {"MOUNT", "weapon mount"}, {"SENTRY", "sentry spot"}};
        for (String[] e : key) { CompoundTag s = new CompoundTag(); s.putString("kind", e[0]); shape(g, x + 5, ly + 4, e[0], DIM); g.drawString(font, e[1], x + 13, ly, DIM, false); ly += 11; }
        int cx2 = x + 84; ly = y + MAP + 4;
        Object[][] col = {{GREEN, "filled"}, {AMBER, "free"}, {RED, "problem"}};
        for (Object[] e : col) { g.fill(cx2, ly + 1, cx2 + 6, ly + 7, (int) e[0]); g.drawString(font, cut((String) e[1], 58), cx2 + 9, ly, DIM, false); ly += 11; }
        boolean runs = st.getCompound("auto").getBoolean("ok");
        g.fill(x, ly + 1, x + 4, ly + 13, runs ? GREEN : RED);
        button(g, x + 5, ly + 1, MAP - 5, runs ? "Automation: runs" : "Automation: not ready", true, mx, my, () -> { auto = true; armed = ""; say = ""; });
    }
    /** Where each mark is drawn: spots of one building lie closer than a mark is wide, so later ones move to the nearest free place. */
    private static int[][] apart(ListTag l, int x, int y, int mxc, int myc, double cx, double cz, double k) {
        int[][] at = new int[l.size()][];
        for (int i = 0; i < at.length; i++) {
            int px = (int) (mxc + (l.getCompound(i).getInt("x") + 0.5 - cx) * k), py = (int) (myc + (l.getCompound(i).getInt("z") + 0.5 - cz) * k), best = Integer.MAX_VALUE;
            at[i] = new int[]{px, py};
            for (int r = 0; r <= 4 && best == Integer.MAX_VALUE; r++) for (int dx = -r; dx <= r; dx++) for (int dy = -r; dy <= r; dy++) {
                int qx = px + dx * 7, qy = py + dy * 7, d = dx * dx + dy * dy;
                if (Math.max(Math.abs(dx), Math.abs(dy)) != r || d >= best || r > 0 && (qx < x + 4 || qx > x + MAP - 4 || qy < y + 4 || qy > y + MAP - 4)) continue;
                boolean free = true;
                for (int j = 0; j < i && free; j++) free = Math.abs(at[j][0] - qx) >= 7 || Math.abs(at[j][1] - qy) >= 7;
                if (free) { best = d; at[i] = new int[]{qx, qy}; }
            }
        }
        return at;
    }
    private static void mark(GuiGraphics g, int x, int y, CompoundTag s, int edge) {
        String k = s.getString("kind");
        for (int[] o : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) shape(g, x + o[0], y + o[1], k, edge);
        shape(g, x, y, k, look(s));
    }
    /** Circle = guard, triangle = mount, square = sentry. */
    private static void shape(GuiGraphics g, int x, int y, String kind, int c) {
        switch (kind) {
            case "MOUNT" -> { g.fill(x, y - 2, x + 1, y - 1, c); g.fill(x - 1, y - 1, x + 2, y + 1, c); g.fill(x - 2, y + 1, x + 3, y + 3, c); }
            case "SENTRY" -> g.fill(x - 2, y - 2, x + 3, y + 3, c);
            default -> { g.fill(x - 1, y - 2, x + 2, y + 3, c); g.fill(x - 2, y - 1, x + 3, y + 2, c); }
        }
    }

    private int overview(GuiGraphics g, int x, int y, int mx, int my) {
        ListTag l = spots();
        int posts = 0, held = 0, weapons = 0, places = 0, low = 0;
        for (Tag t : l) {
            CompoundTag s = (CompoundTag) t;
            if (takesPerson(s)) { posts++; if (held(s)) held++; }
            if (kind(s, "MOUNT") || kind(s, "SENTRY")) { places++; if (standing(s)) { weapons++; if (ammo(s) >= 0 && ammo(s) <= 25) low++; } }
        }
        fact(g, x, y, "Posts", held + " of " + posts + " filled");
        if (held < posts) button(g, x + RW - 76, y - 2, 76, "Fill all...", true, mx, my, () -> { fill = true; armed = ""; list.off = 0; });
        fact(g, x, y + 13, "Weapons", weapons + " on " + places + " spots" + (low > 0 ? ", " + low + " low on ammo" : ""));
        CompoundTag crew = st.getCompound("crew");
        int jobs = 0, men = 0;
        for (Tag t : crew.getList("roles", Tag.TAG_COMPOUND)) { CompoundTag r = (CompoundTag) t; jobs += r.getInt("max"); men += Math.min(r.getInt("max"), r.getInt("have")); }
        fact(g, x, y + 26, "Crew", !center() ? "no control center found here" : men + " of " + jobs + " jobs filled");
        button(g, x + RW - 50, y + 37, 50, "Security", true, mx, my, () -> { CompoundTag t = new CompoundTag(); t.putString("site", st.getString("site")); net.indcomplex.client.garrison.GarrisonClient.openFor(t); });
        fact(g, x, y + 39, "People", st.getInt("people") + " of " + st.getInt("cap") + " here, " + st.getInt("mine") + " of " + st.getInt("max") + " total");
        fact(g, x, y + 52, "Wages", Money.fmt(st.getInt("wages")) + " a day for your people here");
        CompoundTag firm = st.getCompound("firm");
        fact(g, x, y + 65, "Company", firm.getString("name").isEmpty() ? "none, see Contracts" : firm.getString("name"));
        y += 80;
        // 043 milbases: cheap one-button base damage repair right on the Base Overview tab
        int dmgB = st.getInt("dmgBlocks"), dmgM = st.getInt("dmgMachines"), dmgQ = st.getInt("dmgQueued");
        long dmgCost = st.getLong("dmgCost");
        if (dmgB > 0 || dmgM > 0) {
            String desc = "Base damage: " + (dmgB > 0 ? dmgB + " blocks" : "") + (dmgB > 0 && dmgM > 0 ? ", " : "") + (dmgM > 0 ? dmgM + " machines/chests" : "");
            pay(desc, "repairall", dmgCost, "", () -> {
                CompoundTag d = data();
                d.putLong("price", dmgCost);
                send("repair.all", d);
            });
        } else if (dmgQ > 0) {
            lines.add(new Line("Repairs in progress: " + dmgQ + " blocks rebuilding", GREEN, "", null));
        }
        // what is missing, each with its button
        for (int i = 0; i < l.size(); i++) {
            CompoundTag s = l.getCompound(i);
            String key = s.getString("key"), who = (i + 1) + " " + s.getString("label") + ": ";
            if (waiting(s) && !s.getString("why").isEmpty()) lines.add(new Line(who + s.getString("why"), RED, "Look", () -> openSpot(key)));
            else if (standing(s) && ammo(s) >= 0 && ammo(s) <= 10 && s.getLong("reload") > 0) reload(who + (ammo(s) == 0 ? "out of ammo" : "nearly out of ammo"), RED, s, key);
            else if (standing(s) && ammo(s) >= 0 && ammo(s) <= 10) lines.add(new Line(who + (ammo(s) == 0 ? "out of ammo" : "nearly out of ammo"), RED, "How", () -> { say = "Right-click it with ammo in your hand, or build an Ammo Dump, fill it and hire an Ammo Runner in the Security app."; sayOk = true; }));
            else if (standing(s) && kind(s, "MOUNT") && !held(s) && visitor(s).isEmpty()) lines.add(new Line(who + "no gunner", AMBER, "Post", () -> openSpot(key)));
            else if (look(s) == RED) lines.add(new Line(who + s.getString("why"), RED, "Look", () -> openSpot(key)));
        }
        if (crew.getBoolean("dark")) lines.add(new Line("Control center has no power", RED, "Power", () -> { TabletApps.App a = TabletApps.get("power"); if (a != null) a.open().run(); }));
        if (center()) for (Tag t : crew.getList("roles", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) t;
            if (r.getInt("have") == 0) lines.add(new Line("No " + r.getString("label").toLowerCase(java.util.Locale.ROOT) + " hired", AMBER, "Crew", () -> page("Crew")));
        }
        if (held < posts) lines.add(new Line((posts - held) + (posts - held == 1 ? " empty post" : " empty posts"), AMBER, "Fill all", () -> { fill = true; armed = ""; list.off = 0; }));
        if (firm.getString("name").isEmpty()) lines.add(new Line("No security company yet", DIM, "Found", () -> page("Contracts")));
        g.drawString(font, lines.isEmpty() ? l.isEmpty() ? "" : "Nothing is missing." : "Missing", x, y, GOLD, false);
        if (l.isEmpty()) for (String s : wrap("This site has no spots yet. Watchtowers, bunkers, gates, Security Offices and Command Centers have them: order one in the Builders or Defenses app.", RW - 12)) lines.add(new Line(s, DIM, "", null));
        return y + 12;
    }
    private void fact(GuiGraphics g, int x, int y, String k, String v) { g.drawString(font, k, x, y, DIM, false); g.drawString(font, cut(v, RW - 52 - (k.equals("Posts") ? 80 : k.equals("People") ? 53 : 0)), x + 52, y, TXT, false); }
    private boolean center() { return !st.getCompound("crew").getString("center").isEmpty(); }

    private void spotLines(boolean guards) {
        ListTag l = spots();
        String building = "";
        for (int i = 0; i < l.size(); i++) {
            CompoundTag s = l.getCompound(i);
            if (guards ? !takesPerson(s) : kind(s, "GUARD") || kind(s, "SEAT")) continue;
            if (!s.getString("building").equals(building)) { building = s.getString("building"); if (!s.getString("title").isEmpty()) lines.add(new Line(s.getString("title"), GOLD, "", null)); }
            String key = s.getString("key");
            lines.add(new Line((i + 1) + " " + s.getString("label") + ": " + (guards && kind(s, "MOUNT") ? s.getString("why").isEmpty() ? !held(s) ? visitor(s).isEmpty() ? "no gunner" : visitor(s) : s.getString("holderName") + (s.getBoolean("there") ? "" : ": " + low(s.getString("man"))) : s.getString("why") : status(s)), look(s), "Open", () -> openSpot(key)));
        }
    }
    private int posts(GuiGraphics g, int x, int y, int mx, int my) {
        spotLines(true);
        g.drawString(font, lines.isEmpty() ? "No guard posts yet." : "Click a post to send somebody.", x, y, DIM, false);
        if (lines.isEmpty()) none();
        else button(g, x + RW - 76, y - 2, 76, "Fill all...", true, mx, my, () -> { fill = true; armed = ""; list.off = 0; });
        return y + 14;
    }
    private int weapons(GuiGraphics g, int x, int y) {
        spotLines(false);
        g.drawString(font, lines.isEmpty() ? "No weapon or sentry spots yet." : "Click a spot to install or change a weapon.", x, y, DIM, false);
        // paid for buildings that are not finished yet: not on the map, but the money can be had back
        for (Tag t : st.getList("waiting", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            String key = c.getString("key");
            if (spotTag(key) != null) continue;
            if (c.getBoolean("mine")) sure(c.getString("label") + ": " + c.getString("why"), "cancel" + key, "Cancel, " + Money.fmt(c.getLong("paid")) + " back", "Press again", () -> spotDo("mount.cancel", key));
            else lines.add(new Line(c.getString("label") + ": " + c.getString("why"), DIM, "", null));
        }
        if (lines.isEmpty()) none();
        return y + 14;
    }
    private void none() { for (String s : wrap("Order a watchtower, bunker, gate or Security Office in the Builders or Defenses app. Its numbered spots show here once it stands.", RW - 12)) lines.add(new Line(s, DIM, "", null)); }

    /** One spot: who or what is there, then what can be done. */
    private int spotPage(GuiGraphics g, int x, int y, CompoundTag s, int mx, int my) {
        String key = s.getString("key");
        button(g, x, y - 2, 34, "Back", true, mx, my, () -> { spot = ""; armed = ""; list.off = 0; });
        g.drawString(font, cut("Spot " + number(key) + ": " + s.getString("label"), RW - 90), x + 40, y, TXT, false);
        button(g, x + RW - 44, y - 2, 44, "Way", true, mx, my, () -> { RealtyClient.setWaypoint(new BlockPos(s.getInt("x"), s.getInt("y"), s.getInt("z")), s.getString("label")); say = "The arrow at the top of your screen points there."; sayOk = true; });
        y += 14;
        for (String t : wrap(status(s), RW)) { g.drawString(font, t, x, y, look(s), false); y += 10; }
        y += 3;
        boolean blocked = !s.getString("why").isEmpty() && !s.getString("why").startsWith("Destroyed or taken");   // a lost weapon can be bought again
        if (kind(s, "MOUNT") || kind(s, "SENTRY")) weaponLines(s, key, blocked);
        if (takesPerson(s)) peopleLines(s, key);
        return y;
    }
    private void weaponLines(CompoundTag s, String key, boolean blocked) {
        if (waiting(s)) { sure("Not installed yet", "cancel" + key, "Cancel, money back", "Press again", () -> spotDo("mount.cancel", key)); return; }
        if (standing(s) && s.getLong("reload") > 0) reload("Load it with ammo", TXT, s, key);
        if (standing(s) && s.contains("service") && !s.getBoolean("service")) { lines.add(new Line("Placed by hand: break it yourself to take it back.", DIM, "", null)); return; }
        if (standing(s)) { sure("Get it and its ammo back as items", "remove" + key, "Remove", "Press again", () -> spotDo("mount.remove", key)); return; }
        if (far(s)) { lines.add(new Line("Go there to install or change a weapon.", DIM, "", null)); return; }
        if (blocked) { for (String t : wrap("Nothing can be installed until this is solved. You are not charged.", RW - 12)) lines.add(new Line(t, DIM, "", null)); return; }
        lines.add(new Line("Install here (price today, installed)", GOLD, "", null));
        lines.add(new Line("First ammo load included", TXT, load ? "Yes" : "No", () -> { load = !load; armed = ""; }));
        for (Tag t : st.getList("shop", Tag.TAG_COMPOUND)) {
            CompoundTag o = (CompoundTag) t;
            Weapon w = Weapon.of(o.getString("weapon"));
            if (w == null || w == Weapon.NONE || !kind(s, w.spot.name())) continue;
            long price = o.getLong("price") + (load ? o.getLong("load") : 0);
            pay(w.label, "buy" + key + w.name() + load, price, "", () -> {
                CompoundTag d = data();
                d.putString("spot", key); d.putString("weapon", w.name()); d.putBoolean("load", load); d.putLong("price", price);
                send("mount.buy", d);
            });
        }
    }
    /** Ammo for a standing weapon at today's price; the second press pays. */
    private void reload(String left, int colour, CompoundTag s, String key) {
        long price = s.getLong("reload");
        boolean again = armed.equals("load" + key + price);
        if (st.getLong("money") < price) { lines.add(new Line(left, colour, "Needs " + Money.fmt(price), null)); return; }
        lines.add(new Line(left, colour, again ? "Press again: " + Money.fmt(price) : "Load " + Money.fmt(price), () -> {
            if (!again) { armed = "load" + key + price; return; }
            armed = "";
            CompoundTag d = data();
            d.putString("spot", key); d.putLong("price", price);
            send("mount.load", d);
        }));
    }
    private void peopleLines(CompoundTag s, String key) {
        if (held(s)) { sure(s.getString("holderName") + " stands here", "clear" + key, "Free the post", "Press again", () -> spotDo("post.clear", key)); }
        if (!s.getString("why").isEmpty() && !held(s)) return;
        lines.add(new Line(kind(s, "MOUNT") ? "Send a gunner" : held(s) ? "Send somebody else" : "Send a guard", GOLD, "", null));
        for (int pass = 0; pass < 2; pass++) for (Tag t : staff()) {   // free ones first
            CompoundTag p = (CompoundTag) t;
            String post = p.getString("post");
            if (post.isEmpty() != (pass == 0) || post.equals(key)) continue;
            String at = post.isEmpty() ? ", free now" : ", at spot " + (number(post) > 0 ? number(post) : "elsewhere");
            lines.add(new Line(p.getString("name") + at + (p.getString("line").isEmpty() ? "" : " | " + p.getString("line")), TXT, post.isEmpty() ? "Post" : "Move", () -> assign(key, p)));
        }
        lines.add(new Line("Hire somebody for it", GOLD, "", null));
        String no = st.getInt("people") >= st.getInt("cap") ? "This site is full (" + st.getInt("cap") + " people)." + (st.getBoolean("barracks") ? " More land raises it." : " More land or a Barracks raises it.")
                : st.getInt("mine") >= st.getInt("max") ? "You already have " + st.getInt("max") + " people, the most one player can have." : "";
        if (!no.isEmpty()) { for (String t : wrap(no, RW - 12)) lines.add(new Line(t, RED, "", null)); return; }
        for (Tier t : Tier.values()) pay(t.title + ", " + Money.fmt(t.wage) + " a day", "hire" + key + t.name(), t.hire, "", () -> hire(t.ordinal(), key));
    }

    private void fillPage(GuiGraphics g, int x, int y, int mx, int my) {
        button(g, x, y - 2, 34, "Back", true, mx, my, () -> { fill = false; armed = ""; });
        g.drawString(font, "Fill all empty posts", x + 40, y, TXT, false);
        y += 16;
        for (String s : wrap("Your own free guards are used first, the rest are hired. Gates and towers come first. Nothing is charged before the second press.", RW)) { g.drawString(font, s, x, y, DIM, false); y += 10; }
        y += 4;
        boolean any = false;
        int noRoom = 0, posts = 0;
        for (Tag t : st.getList("quotes", Tag.TAG_COMPOUND)) {
            CompoundTag q = (CompoundTag) t;
            int own = q.getInt("own"), hired = q.getInt("hired"), tier = q.getInt("tier");
            long price = q.getLong("hire");
            noRoom = Math.max(noRoom, q.getInt("noRoom")); posts = Math.max(posts, q.getInt("posts"));
            if (own + hired == 0) continue;
            if (hired == 0 && any) continue;   // nobody to hire: the kind makes no difference
            any = true;
            String k = "fill" + tier + ":" + price + ":" + hired;
            boolean again = armed.equals(k), rich = st.getLong("money") >= price;
            g.drawString(font, hired == 0 ? own + " of your own guards" : q.getString("name") + ": " + (own > 0 ? own + " own + " : "") + "hire " + hired, x, y + 3, TXT, false);
            g.drawString(font, "+" + Money.fmt(q.getInt("wage")) + " wages a day", x, y + 13, DIM, false);
            button(g, x + RW - 112, y + 3, 112, !rich ? "Needs " + Money.fmt(price) : again ? "Press again: " + (price == 0 ? "post them" : Money.fmt(price)) : price == 0 ? "Post them, free" : "Pay " + Money.fmt(price), rich, mx, my, () -> {
                if (!armed.equals(k)) { armed = k; return; }
                armed = ""; fill = false;
                CompoundTag d = data();
                d.putInt("tier", tier); d.putLong("price", price);
                send("post.fill", d);
            });
            y += 27;
        }
        String end = !any && posts == 0 ? "There is no empty post that can be reached now." : noRoom > 0 ? noRoom + (noRoom == 1 ? " post stays" : " posts stay") + " empty: this site has room for " + st.getInt("cap") + " people."
                + (st.getBoolean("barracks") ? " More land raises it." : " A Barracks adds 4, more land too.") : "";
        for (String s : wrap(end, RW)) { g.drawString(font, s, x, y, AMBER, false); y += 10; }
    }

    private int crew(GuiGraphics g, int x, int y) {
        CompoundTag c = st.getCompound("crew");
        if (!center()) {
            for (String s : wrap("No control center was found on this site. If yours is far away, go there first. Otherwise order the Command Center Hall in the Builders app and take the Operations room with it; then you can hire people who watch the radar and work the launchers. A missile loader can start without one.", RW)) { g.drawString(font, s, x, y, DIM, false); y += 10; }
        }
        else for (String s : wrap("Automatic fire needs a radar operator and a battery operator in their seats. By hand you can always do it yourself.", RW)) { g.drawString(font, s, x, y, DIM, false); y += 10; }
        for (Tag t : c.getList("roles", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) t;
            if (!center() && !r.getString("id").equals("crew_loader")) continue;
            int have = r.getInt("have"), max = r.getInt("max");
            lines.add(new Line(r.getString("label") + ": " + have + " of " + max + " hired, " + r.getInt("onDuty") + " at work", have == 0 ? AMBER : GREEN, "", null));
            for (String s : wrap(r.getString("does"), RW - 24)) lines.add(new Line("  " + s, DIM, "", null));
            if (have < max) pay("  Hire one, " + Money.fmt(r.getInt("wage")) + " a day", "crew" + r.getString("id") + have, r.getInt("hire"), "", () -> { CompoundTag d = data(); d.putString("role", r.getString("id")); send("crew.hire", d); });
        }
        if (!c.getList("people", Tag.TAG_COMPOUND).isEmpty()) lines.add(new Line("Your crew", GOLD, "", null));
        for (Tag t : c.getList("people", Tag.TAG_COMPOUND)) {
            CompoundTag p = (CompoundTag) t;
            if (!p.getBoolean("own")) { lines.add(new Line(p.getString("name") + ", " + job(c, p.getString("role")) + ": " + p.getString("state") + " (a partner's)", DIM, "", null)); continue; }
            sure(p.getString("name") + ", " + job(c, p.getString("role")), "let" + id(p), "Dismiss", "Press again", () -> { CompoundTag d = data(); if (p.get("id") != null) d.put("staff", p.get("id").copy()); send("crew.dismiss", d); });
            for (String s : wrap(p.getString("state"), RW - 24)) lines.add(new Line("  " + s, DIM, "", null));
        }
        return y + 3;
    }

    private static String job(CompoundTag crew, String id) { for (Tag t : crew.getList("roles", Tag.TAG_COMPOUND)) if (((CompoundTag) t).getString("id").equals(id)) return ((CompoundTag) t).getString("label").toLowerCase(java.util.Locale.ROOT); return "crew"; }
    private int contracts(GuiGraphics g, int x, int y, int mx, int my) {
        CompoundTag f = st.getCompound("firm");
        String name = f.getString("name"), firm = f.getString("id");
        if (name.isEmpty()) {
            for (String s : wrap("Found your own security company: give it a name, and nations and companies offer it contracts for your guards. The money goes to the company's account.", RW)) { g.drawString(font, s, x, y, DIM, false); y += 10; }
            y += 4;
            button(g, x, y, 170, "Found your security company", true, mx, my, () -> { String site = st.getString("site"); CompaniesScreen.openSecurity(done -> BaseClient.open(site)); });
            y += 18;
            for (String s : wrap("Already have a company? Companies app > Kind, logo > Private security. Posts, weapons and crew work without a company too.", RW)) { g.drawString(font, s, x, y, DIM, false); y += 10; }
            return y;
        }
        g.drawString(font, cut(name, RW - 110), x, y, TXT, false);
        String e = "earned " + Money.fmt(f.getLong("earned"));
        g.drawString(font, e, x + RW - font.width(e), y, GREEN, false);
        if (f.getInt("more") > 0) { y += 10; g.drawString(font, "Another company? Pick it in the Companies app first.", x, y, DIM, false); }
        for (Tag t : f.getList("contracts", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            String state = c.getString("state"), id = c.getString("id");
            CompoundTag d = data();
            d.putString("contract", id); d.putString("firm", firm);
            if (state.equals("running")) sure(c.getString("title"), "drop" + id, "Give up", "Press again", () -> send("firm.drop", d));
            else if (state.equals("offer")) sure(c.getString("title"), "take" + id, "Accept", "Press again", () -> send("firm.accept", d));
            else lines.add(new Line(c.getString("title"), DIM, "", null));
            for (String s : wrap(c.getString("detail"), RW - 24)) lines.add(new Line("  " + s, DIM, "", null));
            if (!c.getString("alert").isEmpty()) for (String s : wrap(c.getString("alert"), RW - 24)) lines.add(new Line("  " + s, AMBER, "", null));
            if (c.contains("go")) lines.add(new Line("  Next place", TXT, "Way", () -> { RealtyClient.setWaypoint(BlockPos.of(c.getLong("go")), "Patrol"); say = "The arrow at the top of your screen points to the next place."; sayOk = true; }));
        }
        if (lines.isEmpty()) for (String s : wrap("Nobody asks for guards today. Nations with a standing of 0 or more do; new offers come each game day.", RW - 12)) lines.add(new Line(s, DIM, "", null));
        return y + 13;
    }

    // ------------------------------------------------------------------ rows and buttons
    /** A row whose button acts on the second press. */
    private void sure(String left, String key, String first, String second, Runnable run) {
        boolean again = armed.equals(key);
        lines.add(new Line(left, TXT, again ? second : first, () -> { if (!armed.equals(key)) { armed = key; return; } armed = ""; run.run(); }));
    }
    /** The same with a price; grey with what is missing when the money is short. */
    private void pay(String left, String key, long price, String note, Runnable run) {
        if (st.getLong("money") < price) { lines.add(new Line(left + note, DIM, "Needs " + Money.fmt(price), null)); return; }
        sure(left + note, key + price, Money.fmt(price), "Press again: " + Money.fmt(price), run);
    }

    private void rows(GuiGraphics g, int x, int y, int h, int mx, int my) {
        int rows = Math.max(1, h / 13), from = list.set(lines.size(), rows);
        for (int i = from; i < Math.min(lines.size(), from + rows); i++) {
            Line l = lines.get(i);
            int ry = y + (i - from) * 13, bw = l.right().isEmpty() ? 0 : font.width(l.right()) + 8;
            g.drawString(font, cut(l.left(), RW - 10 - bw), x + 2, ry + 2, l.colour(), false);
            if (bw > 0) button(g, x + RW - 6 - bw, ry, bw, l.right(), l.run() != null, mx, my, l.run() == null ? () -> {} : l.run());
            // the whole text of a cut row while the mouse is on it
            if (font.width(l.left()) > RW - 10 - bw && mx >= x && mx < x + RW - 10 - bw && my >= ry && my < ry + 12) full = l.left();
        }
        list.bar(g, x + RW - 3, y, rows * 13);
        if (!full.isEmpty()) { List<String> t = wrap(full, 220); int w = 0; for (String s : t) w = Math.max(w, font.width(s)); int tx = Math.min(mx + 8, left() + W - w - 6), ty = my + 10;
            g.pose().pushPose(); g.pose().translate(0, 0, 200); g.fill(tx - 3, ty - 3, tx + w + 3, ty + t.size() * 10 + 1, 0xFF05080D); for (String s : t) { g.drawString(font, s, tx, ty, TXT, false); ty += 10; } g.pose().popPose(); full = ""; }
    }
    private String full = "";

    void button(GuiGraphics g, int x, int y, int w, String label, boolean on, int mx, int my, Runnable run) {
        boolean over = on && mx >= x && mx < x + w && my >= y && my < y + 12;
        g.fill(x, y, x + w, y + 12, over ? 0xFF3B4856 : on ? 0xFF2C3742 : 0xFF20262D);
        g.renderOutline(x, y, w, 12, over ? GOLD : EDGE);
        String s = cut(label, w - 4);
        g.drawString(font, s, x + (w - font.width(s)) / 2, y + 2, on ? TXT : 0xFF8A94A0, false);
        if (on) { hits.add(new Hit(x, y, w, 12, run)); names.put(label, run); }
    }
    /** autotest: presses the first button whose label contains this */
    public boolean press(String label) { for (var e : new ArrayList<>(names.entrySet())) if (e.getKey().contains(label)) { e.getValue().run(); return true; } return false; }
    private final java.util.Map<String, Runnable> names = new java.util.LinkedHashMap<>();
    private String cut(String s, int w) { return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - font.width("..")) + ".."; }
    List<String> wrap(String s, int w) {
        List<String> out = new ArrayList<>();
        for (FormattedText t : font.getSplitter().splitLines(s, w, Style.EMPTY)) out.add(t.getString());
        return out;
    }

    @Override protected boolean click(double mx, double my, int b) {
        for (int i = hits.size() - 1; i >= 0; i--) if (b == 0 && hits.get(i).in(mx, my)) { hits.get(i).run().run(); return true; }
        return super.click(mx, my, b);
    }
    @Override protected boolean wheel(double mx, double my, double dx, double dy) { if (auto) page.wheel(dy); else list.wheel(dy, 2); return true; }
    @Override public boolean keyPressed(int key, int scan, int mod) {
        if (key == 256 && auto) { auto = false; armed = ""; return true; }
        if (key == 256 && (fill || !spot.isEmpty())) { fill = false; spot = ""; armed = ""; list.off = 0; return true; }   // Esc: one step back
        return super.keyPressed(key, scan, mod);
    }
}
