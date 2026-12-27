/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.landsale;

import net.indcomplex.landsale.LandLayout;
import net.indcomplex.client.news.FitScreen;
import net.indcomplex.landsale.Area;
import net.indcomplex.landsale.LandSize;
import net.indcomplex.map.NationMap;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

final class LandScreen extends FitScreen {
    private static final ResourceLocation MAP = ResourceLocation.fromNamespaceAndPath("indcomplex", "textures/gui/nations_map.png");
    private static final int PICTURE = 1536, HALF = -NationMap.ORG;
    private static final int W = LandLayout.W, H = LandLayout.H, MX = LandLayout.MX, MY = LandLayout.MY, VIEW = LandLayout.VIEW, PX = LandLayout.PX, PW = LandLayout.PW;

    private LandSize size = LandSize.S;
    private double vx, vz, span = 1400;          // middle of the view and blocks across it
    private int sx, sz;                          // middle of the square
    private static boolean flat = true;
    private boolean started, moving, panned, confirm, ask, more;
    private int wait;
    private int again, tries;                       // a search whose ground is still being read is sent once more
    private String search = "";
    private CompoundTag searchArgs = new CompoundTag();
    private CompoundTag quote, state = new CompoundTag();
    private String say = "";
    private boolean good;
    private final List<Area> spots = new ArrayList<>();
    private NationMap map;

    LandScreen() { super(Component.literal("Buy land")); }

    void apply(String kind, CompoundTag t) {
        switch (kind) {
            case "open" -> {
                state = t;
                if (!started) { started = true; sx = t.getInt("px"); sz = t.getInt("pz"); vx = sx; vz = sz; ask = true; }
                say = t.getString("say"); good = false;
            }
            case "said" -> { state = t; say = t.getString("say"); good = t.getBoolean("ok"); }
            case "quote" -> { state = t; quote = t; wait = t.getBoolean("wait") ? 15 : 0; }
            case "spots" -> {
                spots.clear();
                for (Tag x : t.getList("spots", Tag.TAG_COMPOUND)) spots.add(Area.fromTag((CompoundTag) x));
                say = t.getString("say"); good = !spots.isEmpty();
                again = t.getBoolean("wait") && tries++ < 20 ? 10 : 0;
            }
            default -> { }
        }
        if (minecraft != null) rebuildWidgets();
    }

    private CompoundTag args() {
        CompoundTag t = new CompoundTag();
        t.putString("size", size.name()); t.putInt("x", sx); t.putInt("z", sz);
        return t;
    }
    private void find(String action, CompoundTag t) { search = action; searchArgs = t; again = 0; tries = 0; LandClient.send(action, t); }
    private void requote() { quote = null; confirm = false; LandClient.send("quote", args()); rebuildWidgets(); }
    private void place(int x, int z) { again = 0; sx = x; sz = z; say = ""; requote(); }

    @Override public void tick() {
        if (ask) { ask = false; requote(); }
        if (wait > 0 && --wait == 0) LandClient.send("quote", args());
        if (again > 0 && --again == 0) LandClient.send(search, searchArgs);
    }

    private Button button(String label, int x, int y, int w, Runnable run) {
        return addRenderableWidget(Button.builder(Component.literal(label), b -> run.run()).bounds(x, y, w, 16).build());
    }
    private Button button(String label, int[] r, Runnable run) { return button(label, left() + r[0], top() + r[1], r[2], run); }
    private int left() { return (width - W) / 2; }
    private int top() { return (height - H) / 2; }

    @Override protected void init() {
        fit(W, H);
        if (map == null) try { map = NationMap.get(); } catch (Exception ignored) { }
        int x = left(), y = top();
        int i = 0;
        boolean big = net.indcomplex.core.Lanes.on("estate");
        if (big) {
            button(more ? "Price" : "What fits", LandLayout.FITS, () -> { more = !more; rebuildWidgets(); });
            net.indcomplex.client.MenuUi.why(button("Your site", LandLayout.SITE, () -> net.indcomplex.client.estate.SiteClient.open()), !state.getList("mine", Tag.TAG_COMPOUND).isEmpty(), "You own no parcel yet.");
        }
        for (LandSize s : LandSize.values()) {
            if (!big && s.ordinal() > LandSize.L.ordinal()) continue;
            int bw = big ? 38 : 64;
            Button b = button(big ? s.name() : s.side + " x " + s.side, x + PX + i++ * bw, y + 20, bw - 2, () -> { size = s; again = 0; spots.clear(); requote(); });
            b.active = s != size;
        }
        button("Industrial parks", x + PX, y + 1, net.indcomplex.area.BigLand.on() ? LandLayout.PARKS[2] : PW, () -> LandClient.send("parks", new CompoundTag()));
        if (net.indcomplex.area.BigLand.on()) button("Huge land for sale", LandLayout.HUGE, () -> { again = 0; LandClient.send("bigland", args()); });
        button("<", x + MX + 2, y + MY + VIEW - 18, 16, () -> place(sx - 16, sz));
        button("^", x + MX + 20, y + MY + VIEW - 18, 16, () -> place(sx, sz - 16));
        button("v", x + MX + 38, y + MY + VIEW - 18, 16, () -> place(sx, sz + 16));
        button(">", x + MX + 56, y + MY + VIEW - 18, 16, () -> place(sx + 16, sz));
        for (int n = 0; n < spots.size(); n++) {
            Area a = spots.get(n);
            button(String.valueOf(n + 1), x + MX + 2 + n * 18, y + MY + 2, 16, () -> { vx = a.cx(); vz = a.cz(); place(a.cx(), a.cz()); });
        }
        boolean can = quote != null && quote.getList("no", Tag.TAG_STRING).isEmpty();
        Button buy = button(!can ? "Buy" : confirm ? "Sure? " + money(quote.getLong("price")) : "Buy for " + money(quote.getLong("price")), LandLayout.BUY, () -> {
            if (!confirm) { confirm = true; rebuildWidgets(); return; }
            CompoundTag t = args(); t.putLong("price", quote.getLong("price")); t.putBoolean("flat", flat);
            confirm = false;
            LandClient.send("buy", t);
        });
        buy.active = can;
        Button even = button("Make flat: " + (flat ? "yes" : "no"), LandLayout.FLAT, () -> { flat = !flat; rebuildWidgets(); });
        even.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("The builders level the plot, take the trees away and fill holes, lava and water. It is in the price.")));
        even.visible = !more;
        buy.visible = !more;
        button("Find free land", LandLayout.FIND, () -> { CompoundTag t = args(); t.putInt("x", (int) vx); t.putInt("z", (int) vz); find("find", t); }).visible = !more;
        button("At my dock", LandLayout.DOCK, () -> find("dock", args())).visible = !more;
        button("At my land", LandLayout.LAND, () -> find("mine", args())).visible = !more && net.indcomplex.core.Lanes.on("milsite");
        button("Show edges", LandLayout.EDGES, () -> LandClient.send("edges", args())).visible = !more;
        button("Where I am", LandLayout.WHERE, () -> { vx = state.getInt("px"); vz = state.getInt("pz"); place((int) vx, (int) vz); }).visible = !more;
        button("Close", LandLayout.CLOSE, this::onClose);
        button("Home", LandLayout.HOME, net.indcomplex.client.news.TabletApps::home);
    }

    private int gx(double wx) { return left() + MX + (int) Math.round((wx - vx) / span * VIEW) + VIEW / 2; }
    private int gz(double wz) { return top() + MY + (int) Math.round((wz - vz) / span * VIEW) + VIEW / 2; }
    private void box(GuiGraphics g, Area a, int fill, int edge) {
        int x0 = gx(a.x0()), z0 = gz(a.z0()), x1 = Math.max(x0 + 2, gx(a.x1() + 1)), z1 = Math.max(z0 + 2, gz(a.z1() + 1));
        g.fill(x0, z0, x1, z1, fill);
        g.renderOutline(x0, z0, x1 - x0, z1 - z0, edge);
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderTransparentBackground(g);
        int x = left(), y = top();
        g.fill(x, y, x + W, y + H, 0xF0111827);
        g.drawString(font, LandLayout.TITLE, x + MX, y + 6, 0xFFFFFFFF, false);
        int ox = x + MX, oy = y + MY;
        g.fill(ox, oy, ox + VIEW, oy + VIEW, 0xFF1E3A5F);
        clip(g, ox, oy, ox + VIEW, oy + VIEW);
        // the picture of the world, placed by the block it shows
        float px = (float) (VIEW / span * (2.0 * HALF / PICTURE));   // screen pixels per picture pixel
        g.pose().pushPose();
        g.pose().translate(ox + VIEW / 2f - (float) ((vx + HALF) / span * VIEW), oy + VIEW / 2f - (float) ((vz + HALF) / span * VIEW), 0);
        g.pose().scale(px, px, 1f);
        if (!state.getBoolean("nomap")) g.blit(MAP, 0, 0, 0, 0, PICTURE, PICTURE, PICTURE, PICTURE);
        g.pose().popPose();
        if (state.getBoolean("nomap")) g.drawCenteredString(font, "No world map here: plain grid", ox + VIEW / 2, oy + (spots.isEmpty() ? 6 : 24), 0xFF94A3B8);
        else {
            net.indcomplex.client.map.MapData.poll();   // maptrue: the roads that stand, from the server
            net.indcomplex.client.map.MapPen.roads(g, VIEW / span, ox + VIEW / 2.0 - vx / span * VIEW, oy + VIEW / 2.0 - vz / span * VIEW, ox, oy, ox + VIEW, oy + VIEW);
        }
        if (map != null && !state.getBoolean("nomap")) {
            java.util.List<net.indcomplex.map.MapPaint.Name> names = new java.util.ArrayList<>();   // maptrue: names do not cover each other
            for (var s : map.sites) {
                if (s.kind().startsWith("insurgent") || s.kind().equals("area_pad")) continue;   // maptrue: hidden places stay hidden
                if (Math.abs(s.x() - vx) > span || Math.abs(s.z() - vz) > span) continue;
                int a = gx(s.x()), b = gz(s.z());
                g.fill(a - 2, b - 2, a + 3, b + 3, 0xFFFBBF24);
                if (span <= 3000 && s.name() != null && !s.name().isEmpty()) names.add(new net.indcomplex.map.MapPaint.Name(a, b, s.name(), 2));
            }
            g.fill(gx(0) - 2, gz(0) - 2, gx(0) + 3, gz(0) + 3, 0xFFFDE047);
            if (Math.abs(vx) <= span && Math.abs(vz) <= span) names.add(new net.indcomplex.map.MapPaint.Name(gx(0), gz(0), "Spawn", 1));
            for (var n : net.indcomplex.map.MapPaint.names(names, font::width, ox, oy, ox + VIEW, oy + VIEW))
                g.drawString(font, n.line(), n.x(), n.y(), 0xFFFFFFFF, true);
            drawCountryBanners(g, ox, oy);
        }
        for (Tag t : state.getList("mine", Tag.TAG_COMPOUND)) box(g, Area.fromTag((CompoundTag) t), 0x6622C55E, 0xFF22C55E);
        if (quote != null) for (Tag t : quote.getList("near", Tag.TAG_COMPOUND)) box(g, Area.fromTag((CompoundTag) t), 0x66EF4444, 0xFFEF4444);
        for (int i = 0; i < spots.size(); i++) {
            Area a = spots.get(i);
            box(g, a, 0x3338BDF8, 0xFF38BDF8);
            g.drawString(font, String.valueOf(i + 1), gx(a.cx()) - 2, gz(a.cz()) - 4, 0xFFFFFFFF, true);
        }
        Area sq = size.at(sx, sz);
        boolean ok = quote != null && quote.getList("no", Tag.TAG_STRING).isEmpty();
        boolean blocked = quote != null && !ok && !quote.getBoolean("wait");
        box(g, sq, ok ? 0x5522C55E : blocked ? 0x88EF4444 : 0x55F59E0B, blocked ? 0xFFEF4444 : 0xFFFFFFFF);
        int me = gx(state.getInt("px")), mz = gz(state.getInt("pz"));
        g.fill(me - 2, mz - 2, me + 3, mz + 3, 0xFF000000); g.fill(me - 1, mz - 1, me + 2, mz + 2, 0xFF60A5FA);
        g.disableScissor();

        int tx = x + PX, ty = y + LandLayout.TEXT;
        // the message box sits at the bottom; the text above it stops short of it, whole entries only
        var said = say.isEmpty() ? java.util.List.<net.minecraft.util.FormattedCharSequence>of() : font.split(Component.literal(say), PW);
        int end = y + (more ? LandLayout.BOTTOM : LandLayout.SAID), limit = said.isEmpty() ? end : end - said.size() * 9 - 3;
        ty = text(g, size.side + " x " + size.side + " at " + sq.x0() + ", " + sq.z0(), tx, ty, 0xFFCBD5E1, limit);
        String natId = map != null && !state.getBoolean("nomap") ? map.nationAt(sx, sz) : "";
        String natLine = countryBanner(natId, quote != null ? quote.getString("country") : "");
        ty = text(g, "Country: " + natLine, tx, ty, countryColor(natId), limit);
        if (quote != null && more) {
            ty = text(g, quote.getString("fits"), tx, ty, 0xFF86EFAC, limit);
            ty = text(g, quote.getString("kinds"), tx, ty, 0xFFCBD5E1, limit);
            text(g, "Never on it: oil and refineries, mines and quarries (your shipping company brings those), shipyards and ports (they need water), airports (use a hangar).", tx, ty, 0xFF94A3B8, limit);
        } else if (quote != null) {
            ListTag no = quote.getList("no", Tag.TAG_STRING);
            for (int i = 0; i < no.size(); i++) ty = text(g, no.getString(i), tx, ty, 0xFFFCA5A5, limit);
            ty = text(g, quote.getString("country") + (quote.getBoolean("coast") ? ", coast" : ", inland") + ", " + quote.getInt("far") + " blocks from town", tx, ty, 0xFFCBD5E1, limit);
            if (!quote.getBoolean("own")) {
                ty = text(g, "Price " + money(quote.getLong("price")) + ", sells back for " + money(quote.getLong("sell")), tx, ty, 0xFFFFFFFF, limit);
                if (!quote.getString("joins").isEmpty()) ty = text(g, quote.getString("joins"), tx, ty, 0xFF86EFAC, limit);   // 042 milsite
                ty = text(g, "Town power " + money(quote.getLong("fee")) + " a day while empty, more as you build", tx, ty, 0xFFCBD5E1, limit);
            }
            ty = text(g, "Paying with " + quote.getString("paying") + "; parcels held: " + quote.getInt("held") + " of " + quote.getInt("most"), tx, ty, 0xFFCBD5E1, limit);
            if (!quote.getString("fits").isEmpty()) ty = text(g, quote.getString("fits") + " Not here: oil, mine, port, shipyard.", tx, ty, 0xFF86EFAC, limit);
            if (no.isEmpty()) ty = text(g, quote.getString("launch"), tx, ty, 0xFF94A3B8, limit);
        } else text(g, "Waiting for the price of this square.", tx, ty, 0xFF94A3B8, limit);
        if (!said.isEmpty()) {
            int ly = end - said.size() * 9;
            g.fill(tx - 2, ly - 2, tx + PW, end, 0xF0000000);
            for (var l : said) { g.drawString(font, l, tx, ly, good ? 0xFF86EFAC : 0xFFFCA5A5, false); ly += 9; }
        }
        for (var w : renderables) w.render(g, mx, my, pt);
    }

    private int text(GuiGraphics g, String s, int x, int y, int color, int limit) {
        var lines = font.split(Component.literal(s), PW);
        if (y + lines.size() * 9 > limit) return y;
        for (var l : lines) { g.drawString(font, l, x, y, color, false); y += 9; }
        return y + 3;
    }

    private void drawCountryBanners(GuiGraphics g, int ox, int oy) {
        if (map == null || map.sites == null) return;
        java.util.Map<String, double[]> centers = new java.util.HashMap<>();
        for (var s : map.sites) {
            if (s.nation() == null || s.nation().isEmpty() || s.nation().equals("dust_reckoning")) continue;
            if (!s.kind().equals("capital")) continue;
            centers.put(s.nation(), new double[]{s.x(), s.z(), 1.0});
        }
        for (var e : centers.entrySet()) {
            String id = e.getKey(); double[] acc = e.getValue();
            int px = gx(acc[0] / acc[2]), pz = gz(acc[1] / acc[2]) - 10;
            if (px < ox - 50 || px > ox + VIEW + 50 || pz < oy - 12 || pz > oy + VIEW + 12) continue;
            String label = shortCountry(id) + " [" + blocShort(id) + "]";
            int tw = font.width(label);
            int col = countryColor(id);
            g.fill(px - tw / 2 - 3, pz - 1, px + tw / 2 + 3, pz + 9, 0xCC0A1018);
            g.renderOutline(px - tw / 2 - 3, pz - 1, tw + 6, 10, (col & 0x00FFFFFF) | 0xAA000000);
            g.drawString(font, label, px - tw / 2, pz, col, true);
        }
    }
    private static String shortCountry(String id) {
        var n = net.indcomplex.factions.Nation.get(id);
        if (n != null && n.name() != null && !n.name().isEmpty()) return n.name().toUpperCase(java.util.Locale.ROOT);
        return id.replace('_', ' ').toUpperCase(java.util.Locale.ROOT);
    }
    private static String blocShort(String id) {
        if ("valemont".equals(id)) return "WEST · US";
        return switch (net.indcomplex.factions.FactionDoctrine.of(id)) {
            case WESTERN -> "WEST"; case EASTERN -> "EAST"; case MIDDLE -> "MID";
        };
    }
    private static String countryBanner(String id, String fallback) {
        if (id != null && !id.isEmpty()) {
            var n = net.indcomplex.factions.Nation.get(id);
            String name = n != null && n.name() != null && !n.name().isEmpty() ? n.name() : id.replace('_', ' ');
            return name + " [" + blocShort(id) + "]";
        }
        return fallback != null && !fallback.isEmpty() ? fallback : "International / Open Territory";
    }
    private static int countryColor(String id) {
        if (id == null || id.isEmpty()) return 0xFF94A3B8;
        return switch (net.indcomplex.factions.FactionDoctrine.of(id)) {
            case WESTERN -> 0xFF38BDF8; case EASTERN -> 0xFFF87171; case MIDDLE -> 0xFFFBBF24;
        };
    }

    private boolean onMap(double mx, double my) { return mx >= left() + MX && my >= top() + MY && mx < left() + MX + VIEW && my < top() + MY + VIEW; }
    private int wx(double mx) { return (int) Math.floor(vx + (mx - left() - MX - VIEW / 2.0) / VIEW * span); }
    private int wz(double my) { return (int) Math.floor(vz + (my - top() - MY - VIEW / 2.0) / VIEW * span); }

    @Override protected boolean click(double mx, double my, int b) {
        if (super.click(mx, my, b)) return true;
        if (!onMap(mx, my)) return false;
        Area sq = size.at(sx, sz);
        int x = wx(mx), z = wz(my);
        moving = x >= sq.x0() && x <= sq.x1() && z >= sq.z0() && z <= sq.z1();
        panned = false;
        pressed = true;
        return true;
    }
    private boolean pressed;

    @Override protected boolean drag(double mx, double my, int b, double dx, double dy) {
        if (!pressed) return super.drag(mx, my, b, dx, dy);
        if (moving) { sx = wx(mx); sz = wz(my); quote = null; }
        else { vx -= dx / VIEW * span; vz -= dy / VIEW * span; if (Math.abs(dx) + Math.abs(dy) > 0.5) panned = true; }
        return true;
    }

    @Override public boolean mouseReleased(double mx, double my, int b) {
        if (pressed) {
            pressed = false;
            double x = mx / sc, y = my / sc;
            if (moving) place(sx, sz);
            else if (!panned && onMap(x, y)) place(wx(x), wz(y));
            return true;
        }
        return super.mouseReleased(mx, my, b);
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        if (!onMap(mx, my)) return super.wheel(mx, my, dx, dy);
        span = Math.max(300, Math.min(2.0 * HALF, span * (dy > 0 ? 1 / 1.4 : 1.4)));
        return true;
    }

    private static String money(long v) { return String.format("$%,d", v); }
    @Override public boolean isPauseScreen() { return false; }
}
