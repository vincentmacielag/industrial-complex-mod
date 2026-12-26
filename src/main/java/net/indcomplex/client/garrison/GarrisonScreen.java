/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.garrison;

import net.indcomplex.garrison.AmmoDumpBE;
import net.indcomplex.garrison.GarrisonNet;
import net.indcomplex.garrison.Tier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;

/** Security: roster with gear and orders, hiring, device ammo. The same screen shows an ammo dump's stock. */
public class GarrisonScreen extends net.indcomplex.client.news.FitScreen {
    private static final int W = 380, H = 230, ROW = 18;
    private CompoundTag st;
    private String tab = "force";
    private UUID sel;
    private boolean all;
    private int scroll, x0, y0;

    // sitesec: below
    private static final int SITE_ROWS = 9;
    private String site = "";
    private int siteScroll;

    GarrisonScreen(CompoundTag st) { super(Component.literal("Security")); this.st = st; focus(); }

    private void focus() { if (!st.getString("focus").isEmpty()) { site = st.getString("focus"); tab = "hire"; } }
    private ListTag sites() { return st.getList("sites", 10); }
    private CompoundTag picked() {
        ListTag l = sites();
        for (int i = 0; i < l.size(); i++) if (l.getCompound(i).getString("key").equals(site)) return l.getCompound(i);
        if (l.isEmpty()) return null;
        site = l.getCompound(0).getString("key");
        return l.getCompound(0);
    }
    private String cut(String s, int w) { return font.width(s) > w ? font.plainSubstrByWidth(s, w - font.width("..")) + ".." : s; }
    private static String cash(long v) { return "$" + String.format("%,d", v); }

    private void initSites() {
        CompoundTag at = picked();
        if (at == null) return;
        ListTag l = sites();
        siteScroll = Math.max(0, Math.min(siteScroll, l.size() - SITE_ROWS));
        for (int i = 0; i < SITE_ROWS && i + siteScroll < l.size(); i++) {
            CompoundTag s = l.getCompound(i + siteScroll);
            String key = s.getString("key");
            button((key.equals(site) ? "> " : "") + cut(s.getString("name"), 122), x0 + 8, y0 + 54 + i * 18, 140, () -> { site = key; rebuildWidgets(); });
        }
        for (int i = 0; i < 4; i++) {
            int tier = i; boolean runner = i == 3;
            Tier t = Tier.of(i);
            int price = runner ? Tier.RUNNER_HIRE : t.hire, wage = runner ? Tier.RUNNER_WAGE : t.wage;
            Button b = Button.builder(Component.literal((runner ? "Ammo runner" : t.title + " guard") + ": " + cash(price) + " + " + cash(wage) + "/day"), x -> {
                CompoundTag c = new CompoundTag(); c.putString("site", site); c.putBoolean("runner", runner); c.putInt("tier", tier); send("hire", c);
            }).bounds(x0 + 156, y0 + 76 + i * 18, W - 164, 16).build();
            b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                    "All your daily wages go from " + cash(st.getInt("wages")) + " to " + cash(st.getInt("wages") + wage) + ".")));
            b.active = at.getInt("n") < at.getInt("cap") && st.getInt("count") < st.getInt("max") && st.getLong("money") >= price;
            if (!b.active && net.indcomplex.core.Lanes.on("menus")) b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                    at.getInt("n") >= at.getInt("cap") ? "This site has no room for more guards." : st.getInt("count") >= st.getInt("max") ? "You are at your staff limit." : "You need " + cash(price) + ".")));
            addRenderableWidget(b);
        }
    }

    private void drawSites(GuiGraphics g) {
        CompoundTag at = picked();
        if (at == null) {
            text(g, "You don't own or share any land yet.", x0 + 8, y0 + 44, W - 16, 0xFFFFD070);
            text(g, "Buy a lot, a plot or a land claim first.", x0 + 8, y0 + 55, W - 16, 0xFFFFD070);
            return;
        }
        int x = x0 + 156, w = W - 164;
        text(g, "Your sites (scroll)", x0 + 8, y0 + 42, 140, 0xFFAAAAAA);
        text(g, at.getString("name"), x, y0 + 42, w, 0xFFFFD070);
        text(g, "Guards: " + at.getInt("n") + " of " + at.getInt("cap") + "   wages " + cash(at.getInt("wages")) + "/day", x, y0 + 53, w, 0xFFFFFFFF);
        // why the buttons are grey, else what a Barracks would add
        String why = at.getInt("n") >= at.getInt("cap") ? (at.getInt("cap") >= 24 || at.getBoolean("barracks") ? "Full. No more guards fit here." : "Full: add land or a Barracks.")
                : st.getInt("count") >= st.getInt("max") ? "You have the most staff allowed."
                : st.getLong("money") < Tier.ROOKIE.hire ? "Not enough money to hire." : "";
        text(g, !why.isEmpty() ? why : at.getBoolean("barracks") ? "Barracks here: +4, half the wait." : "Barracks optional: +4, half the wait.", x, y0 + 64, w, why.isEmpty() ? 0xFFAAAAAA : 0xFFFF6060);
        ListTag who = at.getList("who", 8);
        for (int i = 0; i < who.size() && i < 4; i++)
            text(g, i == 3 && who.size() > 4 ? "and " + (who.size() - 3) + " more" : who.getString(i), x, y0 + 152 + i * 11, w, 0xFFE0E0E0);
        if (who.isEmpty()) text(g, "Nobody posted here.", x, y0 + 152, w, 0xFFAAAAAA);
        text(g, "Killed guards are replaced on site for " + Math.round(Tier.RESPAWN_FEE * 100) + "% of the hire price.", x0 + 8, y0 + H - 12, W - 16, 0xFFAAAAAA);
    }

    boolean isDump() { return st.getString("view").equals("dump"); }
    void update(CompoundTag t) { st = t; focus(); rebuildWidgets(); }

    private void send(String a, CompoundTag t) { t.putString("a", a); PacketDistributor.sendToServer(new GarrisonNet.Act(t)); }
    private CompoundTag target() { CompoundTag t = new CompoundTag(); t.putBoolean("all", all); if (sel != null) t.putUUID("id", sel); return t; }
    private void button(String label, int x, int y, int w, Runnable r) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> r.run()).bounds(x, y, w, 16).build());
    }
    /** The row as shown now is a guard still waiting to report. */
    private boolean waiting(UUID id) {
        ListTag l = st.getList("staff", 10);
        for (int i = 0; i < l.size(); i++) if (l.getCompound(i).hasUUID("id") && l.getCompound(i).getUUID("id").equals(id)) return l.getCompound(i).getString("kind").equals("wait");
        return false;
    }
    private ListTag list() { return st.getList(isDump() ? "items" : tab.equals("ammo") ? "devices" : "staff", 10); }
    private int rows() { return isDump() ? 9 : tab.equals("ammo") ? 10 : 6; }

    @Override protected void init() {
        fit(W, H);
        x0 = (width - W) / 2; y0 = (height - H) / 2;
        ListTag l = list();
        scroll = Math.max(0, Math.min(scroll, l.size() - rows()));
        if (isDump()) {
            for (int i = 0; i < rows() && i + scroll < l.size(); i++) {
                String id = l.getCompound(i + scroll).getString("id");
                button("Take", x0 + W - 58, y0 + 24 + i * ROW, 50, () -> { CompoundTag t = new CompoundTag(); t.putLong("pos", st.getLong("pos")); t.putString("item", id); send("withdraw", t); });
            }
            button("Store all ammo from inventory", x0 + 8, y0 + H - 22, 190, () -> { CompoundTag t = new CompoundTag(); t.putLong("pos", st.getLong("pos")); send("deposit", t); });
            return;
        }
        String[][] tabs = {{"force", "Force"}, {"hire", "Hire"}, {"ammo", "Ammo"}};
        for (int i = 0; i < 3; i++) { String id = tabs[i][0]; button(tabs[i][1], x0 + 8 + i * 62, y0 + 20, 60, () -> { tab = id; scroll = 0; rebuildWidgets(); }); }
        button("Refresh", x0 + W - 68, y0 + 20, 60, () -> send("view", new CompoundTag()));
        if (net.indcomplex.core.Lanes.on("milbase")) button("Base", x0 + W - 184, y0 + 20, 48, () -> net.indcomplex.client.milbase.BaseClient.open(site));   // 042 milbase
        if (net.indcomplex.core.Lanes.on("menus")) button("Home", x0 + W - 132, y0 + 20, 60, () -> net.indcomplex.client.news.TabletApps.home());
        if (tab.equals("hire") && st.contains("sites")) {   // sitesec
            initSites();
        } else if (tab.equals("hire")) {
            for (int i = 0; i < 3; i++) {
                int tier = i; Tier t = Tier.of(i);
                addRenderableWidget(net.indcomplex.client.MenuUi.sure("Hire " + t.title + ": $" + t.hire + ", $" + t.wage + "/day", "Press again: $" + t.hire + " now, $" + t.wage + "/day", x0 + 8, y0 + 56 + i * 22, 230, 16, () -> { CompoundTag c = new CompoundTag(); c.putInt("tier", tier); send("hire", c); }));
            }
            addRenderableWidget(net.indcomplex.client.MenuUi.sure("Hire ammo runner: $" + Tier.RUNNER_HIRE + ", $" + Tier.RUNNER_WAGE + "/day", "Press again: $" + Tier.RUNNER_HIRE + " now, $" + Tier.RUNNER_WAGE + "/day", x0 + 8, y0 + 122, 230, 16, () -> { CompoundTag c = new CompoundTag(); c.putBoolean("runner", true); send("hire", c); }));
        } else if (tab.equals("force")) {
            for (int i = 0; i < rows() && i + scroll < l.size(); i++) {
                CompoundTag s = l.getCompound(i + scroll);
                if (!s.hasUUID("id")) continue;
                UUID id = s.getUUID("id");
                button(id.equals(sel) ? ">" : " ", x0 + 8, y0 + 40 + i * ROW, 16, () -> { sel = id; rebuildWidgets(); });
            }
            int y = y0 + H - 60;
            if (l.isEmpty()) return;
            String[][] gear = {{"armor", "Armor+"}, {"weapon", "Weapon+"}, {"nvg", "NVG $" + Tier.NVG_PRICE}, {"med", "Medkit $" + Tier.MEDKIT_PRICE}};
            for (int i = 0; i < 4; i++) { String g = gear[i][0]; button(gear[i][1], x0 + 8 + i * 92, y, 88, () -> { CompoundTag t = target(); t.putString("what", g); send("upgrade", t); }); }
            String[][] orders = {{"post", "Post here"}, {"follow", "Follow"}, {"patrol", "Patrol"}, {"crew", "Crew post"}};
            for (int i = 0; i < 4; i++) { String o = orders[i][0]; button(orders[i][1], x0 + 8 + i * 92, y + 19, 88, () -> { CompoundTag t = target(); t.putString("o", o); send("order", t); }); }
            button(all ? "Applies to: ALL guards" : sel == null ? "Nobody picked. Press for ALL" : "Applies to: selected", x0 + 8, y + 38, 180, () -> { all = !all; rebuildWidgets(); });
            button("Dismiss selected", x0 + W - 128, y + 38, 120, () -> { if (sel != null) { CompoundTag t = target(); t.putBoolean("all", false); if (waiting(sel)) t.putBoolean("waiting", true); send("dismiss", t); sel = null; } });
        }
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        if (tab.equals("hire") && st.contains("sites")) {   // sitesec
            int was = siteScroll;
            siteScroll = Math.max(0, Math.min(siteScroll - (int) Math.signum(dy), sites().size() - SITE_ROWS));
            if (siteScroll != was) rebuildWidgets();
            return true;
        }
        int before = scroll;
        scroll = Math.max(0, Math.min(scroll - (int) Math.signum(dy), list().size() - rows()));
        if (scroll != before) rebuildWidgets();
        return true;
    }

    private void text(GuiGraphics g, String s, int x, int y, int w, int color) {
        if (font.width(s) > w) s = font.plainSubstrByWidth(s, w - font.width("..")) + "..";
        g.drawString(font, s, x, y, color, false);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        super.renderBackground(g, mx, my, pt);
        g.fill(x0, y0, x0 + W, y0 + H, 0xF0101418);
        g.fill(x0, y0, x0 + W, y0 + 16, 0xFF3F5D2A);
        ListTag l = list();
        if (isDump()) {
            text(g, "Ammo dump: " + st.getInt("total") + " / " + AmmoDumpBE.CAPACITY, x0 + 8, y0 + 4, W - 16, 0xFFFFFFFF);
            for (int i = 0; i < rows() && i + scroll < l.size(); i++) {
                CompoundTag s = l.getCompound(i + scroll);
                ItemStack it = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(s.getString("id"))));
                g.renderItem(it, x0 + 8, y0 + 24 + i * ROW);
                text(g, s.getInt("n") + " x " + it.getHoverName().getString(), x0 + 30, y0 + 28 + i * ROW, W - 100, 0xFFE0E0E0);
            }
            if (l.isEmpty()) text(g, "Empty. Store ammo here; runners carry it to your guns.", x0 + 8, y0 + 30, W - 16, 0xFFAAAAAA);
            bar(g, l.size(), y0 + 24);
            return;
        }
        text(g, "Security force " + st.getInt("count") + "/" + st.getInt(st.contains("sites") ? "max" : "cap") + "  wages $" + st.getInt("wages") + "/day  bank $" + st.getLong("money"), x0 + 8, y0 + 4, W - 16, 0xFFFFFFFF);
        if (tab.equals("force") || tab.equals("ammo")) bar(g, l.size(), y0 + 40);
        if (tab.equals("force")) {
            for (int i = 0; i < rows() && i + scroll < l.size(); i++)
                text(g, l.getCompound(i + scroll).getString("line"), x0 + 28, y0 + 44 + i * ROW, W - 36, 0xFFE0E0E0);
            if (l.isEmpty()) text(g, "Nobody hired yet. Use the Hire tab.", x0 + 8, y0 + 44, W - 16, 0xFFAAAAAA);
        } else if (tab.equals("ammo")) {
            for (int i = 0; i < rows() && i + scroll < l.size(); i++) {
                CompoundTag s = l.getCompound(i + scroll);
                text(g, s.getString("line"), x0 + 8, y0 + 44 + i * ROW, W - 16, s.getFloat("fill") < 0.25f ? 0xFFFF6060 : 0xFFE0E0E0);
            }
            if (l.isEmpty()) text(g, "No defence devices nearby.", x0 + 8, y0 + 44, W - 16, 0xFFAAAAAA);
        } else if (st.contains("sites")) {   // sitesec
            drawSites(g);
        } else {
            text(g, st.getInt("barracks") == 0 ? "You need a Barracks on your deed land." : "Staff report to your nearest Barracks.", x0 + 8, y0 + 42, W - 16, 0xFFFFD070);
            text(g, "Killed staff return there for " + Math.round(Tier.RESPAWN_FEE * 100) + "% of the hire price.", x0 + 8, y0 + 148, W - 16, 0xFFAAAAAA);
            text(g, "Armor $" + Tier.ARMOR_PRICE[1] + "/" + Tier.ARMOR_PRICE[2] + "/" + Tier.ARMOR_PRICE[3] + ", rifle $" + Tier.WEAPON_PRICE[1] + ", LMG $" + Tier.WEAPON_PRICE[2] + ".", x0 + 8, y0 + 162, W - 16, 0xFFAAAAAA);
        }
    }

    private void bar(GuiGraphics g, int total, int top) {
        net.indcomplex.client.news.Scroll s = new net.indcomplex.client.news.Scroll();
        s.off = scroll; s.set(total, rows()); s.bar(g, x0 + W - 5, top, rows() * ROW - 2);
    }

    @Override public boolean isPauseScreen() { return false; }
}
