/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.estate;

import net.indcomplex.client.news.FitScreen;
import net.indcomplex.landsale.Area;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

final class SiteScreen extends FitScreen {
    private static final int W = 440, H = 256, MX = 6, MY = 18, VIEW = 230, VH = 204, PX = 244, PW = 190;
    private static final String[] SIDE = {"South", "West", "North", "East"};   // Direction 2D order
    private static final int[] DEPTH = {48, 96, 192, -96, -192};

    private CompoundTag st = new CompoundTag();
    private EditBox name;
    private int picked, side = 2, depth = 1;
    private boolean adding, confirm;
    private boolean works, water;
    private final java.util.Set<String> ticked = new java.util.LinkedHashSet<>();
    private String say = "";
    private boolean good;
    private int retry;
    private double cx, cz, scale = 1;

    SiteScreen() { super(Component.literal("Your site")); }

    void apply(CompoundTag t) {
        say = t.getString("say"); good = t.getBoolean("ok"); confirm = false;
        if (t.contains("claim") || st.isEmpty()) st = t;
        if (!st.contains("offer")) adding &= !good;
        retry = st.getCompound("offer").getBoolean("wait") ? 10 : 0;
        if (minecraft != null) rebuildWidgets();
    }

    @Override public void tick() {
        super.tick();
        if (retry > 0 && --retry == 0 && st.getCompound("offer").getBoolean("wait")) {
            if (st.getCompound("offer").getBoolean("up")) send("up"); else preview();
        }
    }

    private CompoundTag args() {
        CompoundTag t = new CompoundTag();
        t.putInt("claim", st.getInt("claim"));
        return t;
    }

    private void send(String action) { SiteClient.send(action, args()); }

    private void preview() {
        CompoundTag t = args();
        t.putInt("side", side); t.putInt("depth", DEPTH[depth]);
        SiteClient.send("add", t);
    }

    private Button button(String label, int x, int y, int w, Runnable run) {
        return addRenderableWidget(Button.builder(Component.literal(label), b -> run.run()).bounds(x, y, w, 16).build());
    }
    private int left() { return (width - W) / 2; }
    private int top() { return (height - H) / 2; }

    private CompoundTag building() {
        for (Tag x : st.getList("buildings", Tag.TAG_COMPOUND)) if (((CompoundTag) x).getInt("id") == picked) return (CompoundTag) x;
        return null;
    }

    private String companyName(String id) {
        for (Tag x : st.getList("companies", Tag.TAG_COMPOUND)) if (((CompoundTag) x).getString("id").equals(id)) return ((CompoundTag) x).getString("name");
        return id.isEmpty() ? "no company" : "another company";
    }

    private static String depthWord(int d) { return d > 0 ? "Strip " + d + " deep" : "Plot " + -d + " x " + -d; }

    @Override protected void init() {
        fit(W, H);
        int x = left(), y = top();
        if (!st.contains("claim")) { button("Close", x + PX + 128, y + 236, 62, this::onClose); return; }
        boolean owner = st.getBoolean("owner");
        if (net.indcomplex.core.Lanes.on("turnkey")) button("Auto-Equip", x + PX - 44, y + 2, 66, () -> net.indcomplex.client.turnkey.install.EquipScreen.open(""));
        button("Helipad", x + PX + 96, y + 2, 52, () -> net.indcomplex.client.ship.FlightClient.openParcel(st.getInt("claim")));
        net.indcomplex.client.MenuUi.why(button("Air defense", x + PX + 26, y + 2, 68, () -> net.indcomplex.client.airdef.AirDefClient.openSpots(st.getInt("claim"))),   // 042 airdef
                net.indcomplex.core.Lanes.on(net.indcomplex.airdef.AirDef.LANE), net.indcomplex.airdef.AirDef.OFF_TEXT);
        ListTag sites = st.getList("sites", Tag.TAG_INT);
        if (sites.size() > 1) {
            button("<", x + PX + 154, y + 2, 16, () -> other(-1));
            button(">", x + PX + 172, y + 2, 16, () -> other(1));
        }
        String typed = name == null ? st.getString("name") : name.getValue();
        if (say.startsWith("The site is now") || name == null) typed = st.getString("name");
        name = addRenderableWidget(new EditBox(font, x + PX, y + 19, PW - 56, 15, Component.literal("Site name")));
        name.setMaxLength(32);
        name.setValue(typed);
        name.setHint(Component.literal("Name this site"));
        if (works) { worksPage(x, y, owner); return; }
        button("Rename", x + PX + PW - 54, y + 18, 54, () -> { CompoundTag t = args(); t.putString("name", name.getValue()); SiteClient.send("name", t); }).active = owner;

        CompoundTag b = building();
        if (b != null) {
            ListTag cos = st.getList("companies", Tag.TAG_COMPOUND);
            String now = b.getString("biz");
            button("Who may use it: " + (now.isEmpty() ? "as the land" : companyName(now)), x + PX, y + 140, PW, () -> {
                int i = -1;
                for (int k = 0; k < cos.size(); k++) if (cos.getCompound(k).getString("id").equals(now)) i = k;
                CompoundTag t = args(); t.putInt("building", b.getInt("id"));
                t.putString("biz", i + 1 < cos.size() ? cos.getCompound(i + 1).getString("id") : "");
                SiteClient.send("company", t);
            }).active = owner && (!cos.isEmpty() || !now.isEmpty());
            boolean equip = b.getBoolean("done") && net.indcomplex.core.Lanes.on("turnkey");   // 042 airdef: from a building to its furniture
            if (equip) button("Equipment", x + PX + PW - 62, y + 158, 62, () -> net.indcomplex.client.turnkey.install.EquipScreen.open("s" + b.getInt("id")));
            button((equip ? "Shares stock: " : "Shares the warehouse: ") + (b.getBoolean("shares") ? "yes" : "no"), x + PX, y + 158, equip ? PW - 64 : PW, () -> {
                CompoundTag t = args(); t.putInt("building", b.getInt("id"));
                SiteClient.send("share", t);
            }).active = owner;
        }

        CompoundTag offer = st.contains("offer") ? st.getCompound("offer") : null;
        if (offer != null && offer.getBoolean("ok")) {
            boolean up = offer.getBoolean("up");
            long price = offer.getLong("price");
            button(confirm ? "Press again: pay " + money(price) : "Buy for " + money(price), x + PX, y + 179, PW, () -> {
                if (!confirm) { confirm = true; rebuildWidgets(); return; }
                CompoundTag t = args(); t.putLong("price", price);
                t.putInt("side", side); t.putInt("depth", DEPTH[depth]);
                t.put("pieces", offer.getList("pieces", Tag.TAG_COMPOUND).copy());
                st.remove("offer"); confirm = false;   // one press, one purchase
                SiteClient.send(up ? "buyup" : "buyadd", t);
                rebuildWidgets();
            });
        }
        if (adding) {
            button("Side: " + SIDE[side], x + PX, y + 198, 72, () -> { side = (side + 1) % 4; preview(); });
            button(depthWord(DEPTH[depth]), x + PX + 74, y + 198, 116, () -> { depth = (depth + 1) % DEPTH.length; preview(); });
        }
        button(adding ? "Done adding" : "Add land", x + PX, y + 217, 94, () -> {
            adding = !adding; st.remove("offer"); confirm = false; say = "";
            if (adding) preview(); else rebuildWidgets();
        }).active = owner;
        String next = st.getString("next");
        button(next.isEmpty() ? "Biggest size" : "Upgrade to " + next, x + PX + 96, y + 217, 94, () -> { adding = false; send("up"); }).active = owner && !next.isEmpty();
        if (!owner) for (var c : children()) if (c instanceof Button bt && !bt.active) net.indcomplex.client.MenuUi.why(bt, false, "Only the plot's owner can do this.");
        net.indcomplex.client.MenuUi.why(button("Join plot", x + MX, y + 236, 76, () -> send("join")), owner, "Only the plot's owner can do this.");
        net.indcomplex.client.MenuUi.why(addRenderableWidget(net.indcomplex.client.MenuUi.sure("Hire sorter", "Pay $" + st.getInt("sorterFee") + "?", x + MX + 79, y + 236, 76, 16, () -> send("hire"))), owner, "Only the plot's owner can hire.");
        button("To hangar", x + MX + 158, y + 236, 72, () -> send("send"));
        button("Build here", x + PX, y + 236, 66, () -> BuildClient.open(st.getInt("claim")));
        net.indcomplex.client.MenuUi.why(button("Site works", x + PX + 68, y + 236, 68, () -> { works = true; adding = false; st.remove("offer"); say = ""; rebuildWidgets(); }),
                st.getBoolean("works_on"), "Site works are switched off on this server.");
        button("Close", x + PX + 138, y + 236, 52, this::onClose);
    }

    private long total() {
        long sum = 0;
        for (Tag x : st.getList("items", Tag.TAG_COMPOUND)) if (ticked.contains(((CompoundTag) x).getString("key"))) sum += ((CompoundTag) x).getLong("price");
        return sum;
    }

    private void worksPage(int x, int y, boolean owner) {
        ListTag items = st.getList("items", Tag.TAG_COMPOUND);
        int row = y + 50;
        for (Tag tag : items) {
            CompoundTag i = (CompoundTag) tag;
            String key = i.getString("key"), why = i.getString("why");
            boolean done = i.getBoolean("done"), tick = ticked.contains(key);
            if (done || !why.isEmpty()) ticked.remove(key);
            String end = done ? "Done" : why.isEmpty() ? money(i.getLong("price")) : "-";
            Button b = button((tick && !done ? "[x] " : "[ ] ") + i.getString("label") + "  " + end, x + PX, row, PW, () -> {
                if (!ticked.remove(key)) {
                    ticked.add(key);
                    // the whole plot and round the buildings are the same work
                    if (key.equals("level")) ticked.remove("around");
                    if (key.equals("around")) ticked.remove("level");
                }
                rebuildWidgets();
            });
            net.indcomplex.client.MenuUi.why(b, owner && !done && why.isEmpty(), !owner ? "Only the plot's owner can do this." : done ? "This is done already." : why);
            row += 17;
        }
        String noFlat = st.getString("noflat");
        Button even = button("Make flat: free", x + PX + 96, row, 94, () -> { CompoundTag t = args(); t.putInt("on", st.getInt("on")); SiteClient.send("flat", t); });
        even.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Once for each plot: the builders level it, take the trees away and fill holes, lava and water. Everything that stands stays. About " + st.getInt("flatmin") + " minutes.")));
        net.indcomplex.client.MenuUi.why(even, owner && noFlat.isEmpty(), !owner ? "Only the plot's owner can do this." : noFlat);
        button("Fill water: " + (water ? "yes" : "no"), x + PX, row, 94, () -> { water = !water; rebuildWidgets(); }).active = owner;
        boolean busy = st.getBoolean("busy");
        net.indcomplex.client.MenuUi.why(button(ticked.isEmpty() ? "Survey (tick above)" : "Survey: about " + money(total()), x + PX, row + 19, PW, () -> {
            CompoundTag t = args(); t.putInt("on", st.getInt("on")); t.putBoolean("water", water);
            ListTag l = new ListTag();
            for (String k : ticked) l.add(net.minecraft.nbt.StringTag.valueOf(k));
            t.put("items", l);
            ticked.clear();
            SiteClient.send("works", t);
        }), owner && !busy && !ticked.isEmpty(), !owner ? "Only the plot's owner can do this." : busy ? "A build order is open on this piece: finish or cancel it in Sites." : "Tick something first.");
        int waiting = st.getInt("waiting");
        net.indcomplex.client.MenuUi.why(button(waiting > 0 ? "Lay drives (free): " + waiting : "Lay drives (free)", x + MX, y + 236, 112, () -> send("drive")),
                owner && waiting > 0, !owner ? "Only the plot's owner can do this." : "New buildings get their drive on their own.");
        net.indcomplex.client.MenuUi.why(button("Try the road again", x + MX + 116, y + 236, 114, () -> send("retryroad")),
                owner && st.getBoolean("noway"), !owner ? "Only the plot's owner can do this." : "No road or drive has failed here.");
        button("Back", x + PX, y + 236, 94, () -> { works = false; say = ""; rebuildWidgets(); });
        button("Close", x + PX + 128, y + 236, 62, this::onClose);
    }

    private void line(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        int n = Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
        for (int i = 0; i <= n; i++) {
            int px = x0 + (x1 - x0) * i / n, py = y0 + (y1 - y0) * i / n;
            g.fill(px - 1, py - 1, px + 1, py + 1, color);
        }
    }

    private void other(int step) {
        ListTag sites = st.getList("sites", Tag.TAG_INT);
        int at = 0;
        for (int i = 0; i < sites.size(); i++) if (sites.getInt(i) == st.getInt("claim")) at = i;
        CompoundTag t = new CompoundTag();
        t.putInt("claim", sites.getInt(Math.floorMod(at + step, sites.size())));
        name = null; picked = 0; adding = false;
        SiteClient.send("open", t);
    }

    private int gx(double wx) { return left() + MX + VIEW / 2 + (int) Math.round((wx - cx) * scale); }
    private int gz(double wz) { return top() + MY + VH / 2 + (int) Math.round((wz - cz) * scale); }

    private void box(GuiGraphics g, Area a, int fill, int edge) {
        int x0 = gx(a.x0()), z0 = gz(a.z0()), x1 = Math.max(x0 + 2, gx(a.x1() + 1)), z1 = Math.max(z0 + 2, gz(a.z1() + 1));
        g.fill(x0, z0, x1, z1, fill);
        g.renderOutline(x0, z0, x1 - x0, z1 - z0, edge);
    }

    /** Fits the land and the pieces on offer into the view. */
    private void frame() {
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (ListTag l : new ListTag[]{st.getList("land", Tag.TAG_COMPOUND), st.getCompound("offer").getList("pieces", Tag.TAG_COMPOUND)})
            for (Tag t : l) {
                Area a = Area.fromTag((CompoundTag) t);
                x0 = Math.min(x0, a.x0()); z0 = Math.min(z0, a.z0()); x1 = Math.max(x1, a.x1()); z1 = Math.max(z1, a.z1());
            }
        cx = (x0 + x1 + 1) / 2.0; cz = (z0 + z1 + 1) / 2.0;
        scale = (VH - 10.0) / Math.max(1, Math.max(x1 - x0 + 1, z1 - z0 + 1));
    }

    private int text(GuiGraphics g, String s, int x, int y, int color, int most) {
        int n = 0;
        for (var l : font.split(Component.literal(s), PW)) { if (n++ >= most) break; g.drawString(font, l, x, y, color, false); y += 9; }
        return y + 3;
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderTransparentBackground(g);
        int x = left(), y = top();
        g.fill(x, y, x + W, y + H, 0xF0111827);
        String title = st.getString("name").isEmpty() ? "Your site" : st.getString("name");
        g.drawString(font, title, x + MX, y + 6, 0xFFFFFFFF, false);
        if (!st.contains("claim")) {
            text(g, say, x + MX, y + 30, 0xFFFCA5A5, 6);
            for (var w : renderables) w.render(g, mx, my, pt);
            return;
        }
        int ox = x + MX, oy = y + MY;
        g.fill(ox, oy, ox + VIEW, oy + VH, 0xFF1F2937);
        frame();
        clip(g, ox, oy, ox + VIEW, oy + VH);
        for (Tag t : st.getList("land", Tag.TAG_COMPOUND)) box(g, Area.fromTag((CompoundTag) t), 0xFF2F5D3A, 0xFF4ADE80);
        CompoundTag offer = st.getCompound("offer");
        for (Tag t : offer.getList("pieces", Tag.TAG_COMPOUND)) box(g, Area.fromTag((CompoundTag) t), 0x66FBBF24, 0xFFFBBF24);
        for (Tag t : st.getList("buildings", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            Area a = Area.fromTag(b);
            boolean sel = b.getInt("id") == picked;
            box(g, a, !b.getBoolean("done") ? 0xFF6B7280 : b.getString("biz").isEmpty() ? 0xFF94A3B8 : 0xFF60A5FA, sel ? 0xFFFFFFFF : 0xFF0F172A);
            int w = gx(a.x1() + 1) - gx(a.x0()), h = gz(a.z1() + 1) - gz(a.z0());
            if (w >= 24 && h >= 8) g.drawString(font, font.plainSubstrByWidth(b.getString("label"), w - 3), gx(a.x0()) + 2, gz(a.z0()) + (h - 7) / 2, 0xFF0F172A, false);
        }
        if (works) for (Tag t : st.getList("items", Tag.TAG_COMPOUND)) {
            CompoundTag i = (CompoundTag) t;
            if (!ticked.contains(i.getString("key"))) continue;
            for (Tag r : i.getList("rects", Tag.TAG_COMPOUND)) box(g, Area.fromTag((CompoundTag) r), 0x40FBBF24, 0xFFFBBF24);
        }
        for (Tag t : st.getList("routes", Tag.TAG_INT_ARRAY)) {
            int[] a = ((net.minecraft.nbt.IntArrayTag) t).getAsIntArray();
            for (int i = 0; i + 3 < a.length; i += 2) line(g, gx(a[i]), gz(a[i + 1]), gx(a[i + 2]), gz(a[i + 3]), 0xFFE5E7EB);
        }
        int me = gx(st.getInt("px")), mz = gz(st.getInt("pz"));
        g.fill(me - 2, mz - 2, me + 3, mz + 3, 0xFF000000); g.fill(me - 1, mz - 1, me + 2, mz + 2, 0xFFFDE047);
        g.disableScissor();
        g.drawString(font, works ? "North is up. White lines: roads and drives." : "North is up. Click a building.", ox, oy + VH + 3, 0xFF64748B, false);

        int tx = x + PX, ty = y + 39;
        if (works) {
            g.drawString(font, font.plainSubstrByWidth(st.getString("on_name"), PW), tx, ty, 0xFFFFFFFF, false);
            if (!say.isEmpty()) text(g, say, tx, y + 215, good ? 0xFF86EFAC : 0xFFFCA5A5, 2);
            else if (!st.getString("road_note").isEmpty()) text(g, st.getString("road_note"), tx, y + 207, 0xFFFDE047, 3);
            else text(g, "Nothing is charged until you press Confirm in Sites.", tx, y + 215, 0xFF94A3B8, 2);
            for (var w : renderables) w.render(g, mx, my, pt);
            return;
        }
        ty = text(g, st.getString("used"), tx, ty, 0xFFFFFFFF, 3);
        ty = text(g, st.getString("size") + ". Sorters: " + st.getInt("sorters") + ".", tx, ty, 0xFFCBD5E1, 2);
        CompoundTag b = building();
        if (offer.contains("after")) {
            text(g, offer.getString("after"), tx, ty, offer.getBoolean("ok") ? 0xFF86EFAC : 0xFFFCA5A5, 9);
        } else if (b != null) {
            ty = text(g, b.getString("label") + (b.getBoolean("done") ? "" : " (being built)"), tx, ty, 0xFFFDE047, 1);
            text(g, "Pick the company that runs it below: its members and you may use it.", tx, ty, 0xFF94A3B8, 3);
        } else {
            ty = text(g, st.getString("kinds"), tx, ty, 0xFFCBD5E1, 13);
            if (ty < y + 150) text(g, st.getString("launch"), tx, ty, 0xFF94A3B8, 3);
        }
        if (!say.isEmpty()) {
            var lines = font.split(Component.literal(say), PW);
            int bottom = y + (offer.getBoolean("ok") ? 177 : 196), ly = bottom - Math.min(6, lines.size()) * 9;
            g.fill(tx - 2, ly - 2, tx + PW, bottom, 0xF0000000);
            for (int i = 0; i < Math.min(6, lines.size()); i++) { g.drawString(font, lines.get(i), tx, ly, good ? 0xFF86EFAC : 0xFFFCA5A5, false); ly += 9; }
        }
        for (var w : renderables) w.render(g, mx, my, pt);
    }

    @Override protected boolean click(double mx, double my, int button) {
        if (super.click(mx, my, button)) return true;
        if (works) return false;
        for (Tag t : st.getList("buildings", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            Area a = Area.fromTag(b);
            if (mx >= gx(a.x0()) && mx < gx(a.x1() + 1) && my >= gz(a.z0()) && my < gz(a.z1() + 1)) {
                picked = b.getInt("id"); say = ""; st.remove("offer"); adding = false;
                rebuildWidgets();
                return true;
            }
        }
        return false;
    }

    private static String money(long v) { return String.format("$%,d", v); }
    @Override public boolean isPauseScreen() { return false; }
}
