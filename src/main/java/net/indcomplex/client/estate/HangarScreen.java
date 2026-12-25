/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.estate;

import net.indcomplex.IndComplex;
import net.indcomplex.client.cargo.DeskClient;
import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.Scroll;
import net.indcomplex.economy.Money;
import net.indcomplex.estate.HangarNet;
import net.indcomplex.estate.Hangars;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class HangarScreen extends FitScreen {
    private static final int BG = 0xF2141922, HEAD = 0xFF0C1016, LINE = 0xFF2A3342, SEL = 0xFF263B52, BTN = 0xFF2C3A4E,
            TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, RED = 0xFFF87171, AMBER = 0xFFFBBF24, BLUE = 0xFF60A5FA;
    private static final int W = 424, H = 264, MAP = 164;
    private static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath("indcomplex", "textures/gui/nations_map.png");
    private static final int ORG = net.indcomplex.map.NationMap.ORG, SPAN = net.indcomplex.map.NationMap.N * net.indcomplex.map.NationMap.CELL;   // what the map picture covers, as on the Dispatch Desk

    private record Zone(int x, int y, int w, int h, Runnable run) {}

    private final boolean tablet;
    private final List<Zone> zones = new ArrayList<>();
    private final Scroll bar = new Scroll(), list = new Scroll();
    private static final int ROWS = 7;
    private int listOff;
    private CompoundTag st = new CompoundTag();
    private String chosen = "", armed = "", msg = "";
    private boolean msgOk = true;
    private int off, live, px, py, mx, my, y, clipT, clipB;

    public HangarScreen(boolean tablet) {
        super(Component.literal("Hangars"));
        this.tablet = tablet;
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        HangarNet.handler = t -> { if (Minecraft.getInstance().screen instanceof HangarScreen h) h.apply(t); };
    }

    /** The desk's button: show this account's hangars. */
    public static void open(String account, boolean tablet) {
        Minecraft.getInstance().setScreen(new HangarScreen(tablet));
        CompoundTag d = new CompoundTag();
        d.putString("account", account);
        send("open", d);
    }

    private static void send(String action, CompoundTag d) {
        var c = Minecraft.getInstance().getConnection();
        if (c != null && c.hasChannel(HangarNet.Req.TYPE)) PacketDistributor.sendToServer(new HangarNet.Req(action, d));
    }

    private void act(String action, String airport, String kind, int id) {
        CompoundTag d = new CompoundTag();
        d.putString("account", st.getString("account"));
        d.putString("airport", airport);
        d.putString("kind", kind);
        d.putInt("id", id);
        send(action, d);
    }

    void apply(CompoundTag t) {
        st = t;
        if (!t.getString("msg").isEmpty()) { msg = t.getString("msg"); msgOk = t.getBoolean("ok"); }
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int x, int yy, float pt) { }
    @Override public void tick() { if (++live >= 40) { live = 0; act("open", "", "", 0); } }
    @Override public void onClose() {
        if (tablet) DeskClient.openApp();
        else super.onClose();
    }
    @Override protected boolean click(double x, double yy, int button) {
        for (int i = zones.size() - 1; i >= 0; i--) {
            Zone z = zones.get(i);
            if (x >= z.x && x < z.x + z.w && yy >= z.y && yy < z.y + z.h) { z.run.run(); return true; }
        }
        return super.click(x, yy, button);
    }
    @Override protected boolean wheel(double x, double yy, double dx, double dy) {
        if (yy < py + 22 + ROWS * 14) listOff = Math.max(0, listOff - (int) (dy * 28));
        else off = Math.max(0, off - (int) (dy * 20));
        return true;
    }

    private boolean button(GuiGraphics g, int x, int yy, int w, String label, boolean on, Runnable run) {
        boolean in = mx >= x && mx < x + w && my >= yy && my < yy + 13 && my >= clipT && my < clipB;
        g.fill(x, yy, x + w, yy + 13, on ? SEL : BTN);
        if (in) g.fill(x, yy, x + w, yy + 13, 0x30FFFFFF);
        g.drawString(font, label, x + 4, yy + 3, TEXT, false);
        if (run != null && yy + 13 > clipT && yy < clipB)
            zones.add(new Zone(x, Math.max(yy, clipT), w, Math.min(yy + 13, clipB) - Math.max(yy, clipT), run));
        return in;
    }

    /** A button that spends or gives away something: the first press only asks. */
    private void sure(GuiGraphics g, int x, int w, String key, String label, Runnable run) {
        boolean ask = armed.equals(key);
        button(g, x, y, w, ask ? "Confirm?" : label, ask, () -> {
            if (ask) { armed = ""; run.run(); } else armed = key;
        });
    }

    private void text(GuiGraphics g, String s, int x, int w, int col) {
        for (var line : font.split(Component.literal(s), w)) { g.drawString(font, line, x, y, col, false); y += 10; }
    }

    /** A long airport name is shortened and, if it is still too wide, drawn smaller: never cut off. */
    private void fitted(GuiGraphics g, String s, int x, int yy, int w) {
        if (font.width(s) > w) s = s.replace("International", "Intl");
        float k = Math.min(1f, w / (float) Math.max(1, font.width(s)));
        g.pose().pushPose();
        g.pose().translate(x, yy + 4 * (1 - k), 0);
        g.pose().scale(k, k, 1f);
        g.drawString(font, s, 0, 0, TEXT, false);
        g.pose().popPose();
    }

    private static int sx(int left, int wx) { return left + (int) Math.round((wx - ORG) * (double) MAP / SPAN); }

    @Override protected void draw(GuiGraphics g, int mouseX, int mouseY, float pt) {
        fit(W, H);
        mx = mouseX; my = mouseY;
        px = (width - W) / 2; py = (height - H) / 2;
        zones.clear();
        clipT = 0; clipB = height;
        g.fill(0, 0, width, height, 0x90000000);
        g.fill(px, py, px + W, py + H, BG);
        g.fill(px, py, px + W, py + 17, HEAD);
        g.drawString(font, "Hangars", px + 6, py + 5, TEXT, false);
        button(g, px + W - 44, py + 2, 38, tablet ? "Back" : "Close", false, this::onClose);
        ListTag airports = st.getList("airports", Tag.TAG_COMPOUND);
        if (airports.isEmpty()) {
            g.drawString(font, "Loading...", px + 8, py + 24, DIM, false);
            return;
        }
        g.drawString(font, font.plainSubstrByWidth(st.getString("name"), 130), px + 62, py + 5, DIM, false);
        String bal = Money.fmt(st.getLong("balance"));
        g.drawString(font, bal, px + W - 50 - font.width(bal), py + 5, GREEN, false);
        if (chosen.isEmpty()) chosen = airports.getCompound(0).getString("id");

        // the map
        int ml = px + 6, mt = py + 21;
        g.blit(TEX, ml, mt, MAP, MAP, 0, 0, 256, 256, 256, 256);
        net.indcomplex.client.map.MapData.poll();   // maptrue: the roads that stand (the picture has none)
        net.indcomplex.client.map.MapPen.roads(g, MAP / (double) SPAN, ml - ORG * (MAP / (double) SPAN), mt - ORG * (MAP / (double) SPAN), ml, mt, ml + MAP, mt + MAP);
        g.renderOutline(ml - 1, mt - 1, MAP + 2, MAP + 2, LINE);
        g.fill(sx(ml, 0) - 2, sx(mt, 0) - 2, sx(ml, 0) + 3, sx(mt, 0) + 3, 0xFFFDE047);
        CompoundTag sel = airports.getCompound(0);
        for (int i = 0; i < airports.size(); i++) if (airports.getCompound(i).getString("id").equals(chosen)) sel = airports.getCompound(i);
        for (int i = airports.size() - 1; i >= -1; i--) {   // the chosen one last, on top
            CompoundTag a = i < 0 ? sel : airports.getCompound(i);
            int ax = sx(ml, a.getInt("x")), ay = sx(mt, a.getInt("z"));
            boolean own = !a.getList("mine", Tag.TAG_COMPOUND).isEmpty(), here = i < 0;
            int rad = here ? 5 : 3;
            g.fill(ax - rad, ay - rad, ax + rad, ay + rad, here ? 0xFFFFFFFF : 0xFF000000);
            g.fill(ax - rad + 1, ay - rad + 1, ax + rad - 1, ay + rad - 1, own ? 0xFF16A34A : 0xFF334155);
            String id = a.getString("id");
            zones.add(new Zone(ax - rad, ay - rad, 2 * rad, 2 * rad, () -> { chosen = id; off = 0; armed = ""; }));
        }
        int meX = sx(ml, st.getInt("px")), meY = sx(mt, st.getInt("pz"));
        if (meX > ml && meX < ml + MAP && meY > mt && meY < mt + MAP) g.fill(meX - 1, meY - 1, meX + 2, meY + 2, 0xFFFF4444);
        y = mt + MAP + 5;
        text(g, "A cargo plane needs a space here before you can get it. Turboprop 1, jet 2. Green = yours.", ml, MAP, DIM);

        // the list, nearest first, scrolls on its own
        int rl = px + MAP + 14, rw = W - MAP - 22;
        int listTop = py + 21, listBot = listTop + ROWS * 14;
        listOff = Math.min(listOff, Math.max(0, airports.size() * 14 - ROWS * 14));
        clipT = listTop; clipB = listBot;
        clip(g, rl, listTop, rl + rw, listBot);
        y = listTop - listOff;
        for (int i = 0; i < airports.size(); i++) {
            CompoundTag a = airports.getCompound(i);
            int spaces = 0, used = 0;
            for (Tag m : a.getList("mine", Tag.TAG_COMPOUND)) { spaces += ((CompoundTag) m).getInt("spaces"); used += ((CompoundTag) m).getInt("used"); }
            String id = a.getString("id");
            String right = (int) Math.hypot(a.getInt("x") - st.getInt("px"), a.getInt("z") - st.getInt("pz")) + " m, "
                    + (spaces > 0 ? "yours " + used + "/" + spaces : a.getInt("free") + " free");
            button(g, rl, y, rw - 5, "", id.equals(chosen), () -> { chosen = id; off = 0; armed = ""; });
            fitted(g, a.getString("name"), rl + 4, y + 3, rw - 18 - font.width(right));
            g.drawString(font, right, rl + rw - 9 - font.width(right), y + 3, spaces > 0 ? GREEN : DIM, false);
            y += 14;
        }
        g.disableScissor();
        list.off = listOff;
        listOff = list.set(y + listOff - listTop, listBot - listTop);
        list.bar(g, px + W - 5, listTop, listBot - listTop);
        y = listBot;
        int top = y + 3, bot = py + H - 24;
        g.fill(rl, top - 2, rl + rw, top - 1, LINE);
        clipT = top; clipB = bot;
        clip(g, rl, top, rl + rw, bot);
        y = top + 1 - off;
        if (!st.getString("note").isEmpty()) text(g, st.getString("note"), rl, rw - 6, AMBER);
        if (!sel.getBoolean("open")) text(g, "Not open on this server yet: the hangar works, flights need the airport open.", rl, rw - 6, AMBER);
        boolean may = st.getBoolean("may");
        String airport = sel.getString("id");
        for (Tag tag : sel.getList("mine", Tag.TAG_COMPOUND)) {
            CompoundTag m = (CompoundTag) tag;
            int id = m.getInt("id");
            text(g, m.getString("label") + (m.getBoolean("rented") ? ", rented" : id > 0 ? ", owned" : "") + ": " + m.getInt("used") + " of " + m.getInt("spaces") + " used", rl, rw - 6, BLUE);
            if (!m.getString("planes").isEmpty()) text(g, m.getString("planes"), rl, rw - 6, DIM);
            long owed = m.getLong("owed");
            if (owed > 0) text(g, "Rent unpaid: its aircraft cannot fly.", rl, rw - 6, RED);
            if (id > 0 && may) {
                if (owed > 0) sure(g, rl, 110, "pay" + id, "Pay " + Money.fmt(owed), () -> act("pay", airport, "", id));
                else sure(g, rl, 110, "give" + id, m.getBoolean("rented") ? "End rent" : "Sell " + Money.fmt(m.getLong("back")), () -> act("give", airport, "", id));
                y += 15;
            }
            y += 3;
        }
        for (Hangars.Kind k : Hangars.Kind.values()) {
            text(g, k.label + ", " + k.spaces + " spaces", rl, rw - 6, TEXT);
            if (may) {
                sure(g, rl, 108, "rent" + k.name(), "Rent " + Money.fmt(k.rentPerDay) + "/day", () -> act("rent", airport, k.name(), 0));
                sure(g, rl + 112, 108, "buy" + k.name(), "Buy " + Money.fmt(k.price), () -> act("buy", airport, k.name(), 0));
                y += 16;
            } else text(g, Money.fmt(k.rentPerDay) + " a day, or " + Money.fmt(k.price) + " to buy.", rl, rw - 6, DIM);
        }
        g.disableScissor();
        bar.off = off;
        off = bar.set(y + off - top, bot - top);
        bar.bar(g, px + W - 5, top, bot - top);
        clipT = 0; clipB = height;
        g.fill(px, bot + 1, px + W, bot + 2, LINE);
        var lines = font.split(Component.literal(msg), W - 12);
        for (int i = 0; i < Math.min(2, lines.size()); i++) g.drawString(font, lines.get(i), px + 6, py + H - 20 + i * 10, msgOk ? GREEN : AMBER, false);
    }
}
