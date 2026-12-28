/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.business;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizOps;
import net.indcomplex.company.CompanyNet;
import net.indcomplex.company.CompanyOps;
import net.indcomplex.company.CompanyTypes;
import net.indcomplex.core.Reg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/** The Tablet "Companies" app: every company you are in, and what you can do with each. */
public class CompaniesScreen extends PanelScreen {
    private static final int[] COLORS = {0x2563EB, 0x16A34A, 0xDC2626, 0xD97706, 0x7C3AED, 0x0F766E, 0xDB2777, 0x111827, 0xFFFFFF};

    private CompoundTag st;
    private String view = "list", viewId = "";
    // what is being picked on the "register" and "look" pages
    private String type = "", icon = "gear";
    private int color = COLORS[0], color2 = 0xFFFFFF;
    private EditBox name, amount;
    private String sure = "";   // the button pressed once that needs a second press
    private String to = "";   // the company money or land is going to
    private String tip = "";
    private final net.indcomplex.client.news.Scroll scroll = new net.indcomplex.client.news.Scroll();

    private void tipIf(int mx, int my, int x, int y, int w, int h, boolean disabled, String reason) {
        if (disabled && mx >= x && mx < x + w && my >= y && my < y + h) tip = reason;
    }

    private CompaniesScreen(CompoundTag first) { super("Companies"); st = first; }

    private static java.util.function.Consumer<String> opened;

    public static void openRegister(java.util.function.Consumer<String> done) {
        openApp();
        ((CompaniesScreen) Minecraft.getInstance().screen).show("register", "");
        opened = done;
    }

    // 042 milbase: below
    /** "Found your security company" of the Base app: the register page with the kind already picked. */
    public static void openSecurity(java.util.function.Consumer<String> done) {
        openRegister(done);
        ((CompaniesScreen) Minecraft.getInstance().screen).type = "security";
    }

    public static void openApp() {
        opened = null;
        Minecraft.getInstance().setScreen(new CompaniesScreen(new CompoundTag()));
        send("refresh", new CompoundTag());
    }

    /** A snapshot from the server. */
    public static void state(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof CompaniesScreen)) {
            if (!t.getBoolean("open")) return;
            mc.setScreen(new CompaniesScreen(t));
        }
        CompaniesScreen s = (CompaniesScreen) mc.screen;
        s.st = t;
        if (!t.getString("msg").isEmpty()) s.say(t.getString("msg"));
        if (!s.view.equals("list") && !s.view.equals("register") && !s.view.equals("offers") && s.company() == null) s.show("list", "");   // that company is gone
        if (s.view.equals("register") && t.getString("msg").contains(" is open.")) {
            if (opened != null) for (Tag x : s.list()) {
                CompoundTag c = (CompoundTag) x;
                if (!t.getString("msg").startsWith(c.getString("name") + " is open.")) continue;
                var done = opened;
                opened = null;
                done.accept(c.getString("id"));
                return;
            }
            s.show("list", "");
        }
    }

    private static void send(String action, CompoundTag args) { PacketDistributor.sendToServer(new CompanyNet.Act(action, args)); }
    private void act(String a, java.util.function.Consumer<CompoundTag> f) {
        CompoundTag c = new CompoundTag(); c.putString("id", viewId); f.accept(c);
        send(a, c);
    }

    private ListTag list() { return st.getList("list", Tag.TAG_COMPOUND); }
    private CompoundTag company() {
        ListTag l = list();
        for (int i = 0; i < l.size(); i++) if (l.getCompound(i).getString("id").equals(viewId)) return l.getCompound(i);
        return null;
    }
    private static String role(int r) { return r == BizData.OWNER ? "Owner" : r == BizData.PARTNER ? "Partner" : "Employee"; }

    private void show(String v, String id) {
        view = v; viewId = id; sure = "";
        CompoundTag c = company();
        if (v.equals("look") && c != null) { type = c.getString("type"); icon = c.getString("icon"); color = c.getInt("color"); color2 = c.getInt("color2"); }
        if (v.equals("money") || v.equals("land") || v.equals("orders")) { to = ""; scroll.off = 0; if (amount != null) amount.setValue(""); }
        if (v.equals("sell") && name != null) { name.setValue(""); if (amount != null) amount.setValue(""); }
        if (v.equals("register")) { type = ""; color = COLORS[0]; if (name != null) name.setValue(""); }
    }

    @Override
    protected void init() {
        String old = name == null ? "" : name.getValue();
        name = new EditBox(font, 0, 0, 180, 16, Component.literal("Company name"));
        name.setMaxLength(24); name.setValue(old); name.visible = false;
        addRenderableWidget(name);
        String oldAmount = amount == null ? "" : amount.getValue();
        amount = new EditBox(font, 0, 0, 90, 16, Component.literal("Amount"));
        amount.setMaxLength(12); amount.setValue(oldAmount); amount.visible = false;
        addRenderableWidget(amount);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (view.equals("land") || view.equals("orders")) { scroll.wheel(dy, 1); return true; }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override void back() {
        if (view.equals("register") && opened != null) { var done = opened; opened = null; done.accept(""); }
        else if (view.equals("list")) onClose();
        else show("list", "");
    }

    @Override
    void draw(GuiGraphics g, int mx, int my) {
        tip = "";
        name.visible = false; amount.visible = false;
        CompoundTag c = company();
        text(g, view.equals("list") ? "Companies" : view.equals("register") ? "Register a company" : view.equals("offers") ? "Companies offered to you" : c == null ? "" : c.getString("name"), px + 10, py + 8, TEXT);
        textR(g, "Your own money " + money(st.getLong("own")), px + W - 40, py + 4, DIM);
        textR(g, font.plainSubstrByWidth("Paying with: " + st.getString("paying"), 200), px + W - 40, py + 14, DIM);
        if (view.equals("list")) button(g, mx, my, px + W - 36, py + 3, 32, 18, "Home", true, net.indcomplex.client.news.TabletApps::home);
        else button(g, mx, my, px + W - 32, py + 3, 26, 18, "<", true, this::back);
        switch (view) {
            case "register" -> drawRegister(g, mx, my);
            case "look" -> drawLook(g, mx, my);
            case "books" -> drawBooks(g);
            case "orders" -> drawOrders(g, mx, my);
            case "sell" -> drawSell(g, mx, my);
            case "offers" -> drawOffers(g, mx, my);
            case "money" -> drawMoney(g, mx, my);
            case "land" -> drawLand(g, mx, my);
            default -> drawList(g, mx, my);
        }
        if (!tip.isEmpty()) g.renderTooltip(font, font.split(Component.literal(tip), 190), mx, my);
    }

    private void item(GuiGraphics g, String id, int x, int y) { g.renderItem(new ItemStack(BuiltInRegistries.ITEM.get(Reg.id(id))), x, y); }

    private void drawList(GuiGraphics g, int mx, int my) {
        ListTag l = list();
        if (!st.contains("list")) { text(g, "Loading...", px + 10, py + 34, DIM); return; }
        boolean off = st.getBoolean("off"), room = !off && l.size() < st.getInt("max");
        go(g, mx, my, px + 8, py + 29, 100, 16, "Register new", room, () -> show("register", ""));
        tipIf(mx, my, px + 8, py + 29, 100, 16, !room, off ? "Companies are switched off on this server." : "You already hold the maximum number of companies.");
        button(g, mx, my, px + 112, py + 29, 100, 16, "With partners", room, () -> {
            BizClient.openApp();
            CompoundTag a = new CompoundTag(); a.putBoolean("newco", true); BizClient.send("refresh", a);
        });
        tipIf(mx, my, px + 112, py + 29, 100, 16, !room, off ? "Companies are switched off on this server." : "You already hold the maximum number of companies.");
        text(g, off ? "Switched off on this server" : l.size() + " of " + st.getInt("max") + " companies", px + 220, py + 33, off ? AMBER : DIM);
        int offered = st.getList("offers", Tag.TAG_COMPOUND).size();
        if (offered > 0) go(g, mx, my, px + W - 98, py + 29, 90, 16, "Offers (" + offered + ")", true, () -> show("offers", ""));
        if (net.indcomplex.core.Lanes.on("group")) button(g, mx, my, px + W - 128, py + 242, 120, 16, "Parent company", true, () ->
                PacketDistributor.sendToServer(new net.indcomplex.group.GroupNet.Req("screen", new CompoundTag())));
        if (l.isEmpty()) text(g, "You have no company yet. Registering costs " + money(BizOps.FEE) + ".", px + 10, py + 56, DIM);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag c = l.getCompound(i);
            int y = py + 49 + i * 38;
            g.fill(px + 8, y, px + W - 8, y + 35, c.getBoolean("sel") ? 0xFF22304A : ROW);
            g.fill(px + 12, y + 7, px + 34, y + 29, 0xFF000000 | c.getInt("color2"));
            g.fill(px + 14, y + 9, px + 32, y + 27, 0xFF000000 | c.getInt("color"));
            item(g, c.getString("icon"), px + 15, y + 10);
            text(g, font.plainSubstrByWidth(c.getString("name"), 130), px + 40, y + 3, TEXT);
            text(g, font.plainSubstrByWidth(CompanyTypes.byId(c.getString("type")).label() + ", " + role(c.getInt("role")), 130), px + 40, y + 14, DIM);
            text(g, money(c.getLong("bal")), px + 40, y + 25, GREEN);
            rowButtons(g, mx, my, c, px + 196, y);
        }
    }

    private void rowButtons(GuiGraphics g, int mx, int my, CompoundTag c, int x, int y) {
        String id = c.getString("id");
        boolean on = !st.getBoolean("off"), boss = on && c.getInt("role") == BizData.OWNER, two = list().size() > 1;
        go(g, mx, my, x, y + 1, 70, 16, "Open", true, () -> {
            CompoundTag a = new CompoundTag(); a.putString("id", id); send("select", a);
            BizClient.openApp();
        });
        boolean hasOrders = on && !CompanyTypes.byId(c.getString("type")).items().isEmpty();
        button(g, mx, my, x + 73, y + 1, 70, 16, "Orders", hasOrders, () -> show("orders", id));
        tipIf(mx, my, x + 73, y + 1, 70, 16, !hasOrders, !on ? "Companies are switched off." : "No orders for this company kind yet. Pick a kind under Kind, logo.");
        button(g, mx, my, x + 146, y + 1, 70, 16, "Books", true, () -> show("books", id));
        button(g, mx, my, x, y + 18, 70, 16, "Kind, logo", boss, () -> show("look", id));
        tipIf(mx, my, x, y + 18, 70, 16, !boss, "Only a company Owner can change kind and logo.");
        button(g, mx, my, x + 73, y + 18, 70, 16, "Move money", on, () -> show("money", id));
        button(g, mx, my, x + 146, y + 18, 70, 16, "Move land", boss && two, () -> show("land", id));
        tipIf(mx, my, x + 146, y + 18, 70, 16, !(boss && two), !boss ? "Only a company Owner can move land." : "Requires at least 2 companies to move land between them.");
    }

    private void drawOrders(GuiGraphics g, int mx, int my) {
        CompoundTag c = company();
        if (c == null) return;
        ListTag l = c.getList("orders", Tag.TAG_COMPOUND);
        text(g, CompanyTypes.byId(c.getString("type")).label() + " orders. The money goes to " + c.getString("name") + ".", px + 10, py + 32, TEXT);
        text(g, "You can fill " + st.getInt("fills") + " more today. Goods are taken from your inventory.", px + 10, py + 44, DIM);
        if (l.isEmpty()) { text(g, "No open orders right now. New ones come each day.", px + 10, py + 68, DIM); return; }
        int from = scroll.set(l.size(), 8);
        for (int i = 0; i < 8 && from + i < l.size(); i++) {
            CompoundTag x = l.getCompound(from + i);
            int y = py + 58 + i * 22;
            boolean ready = x.getInt("have") >= x.getInt("qty");
            g.fill(px + 8, y, px + W - 14, y + 20, ROW);
            text(g, font.plainSubstrByWidth(x.getString("text"), 320), px + 14, y + 2, TEXT);
            text(g, "You have " + x.getInt("have") + " of " + x.getInt("qty") + ". Open " + x.getLong("left") + " more day(s).", px + 14, y + 11, ready ? GREEN : DIM);
            go(g, mx, my, px + W - 80, y + 2, 62, 16, "Hand in", ready && st.getInt("fills") > 0, () -> act("fill", a -> { a.putLong("day", x.getLong("day")); a.putInt("n", x.getInt("n")); }));
            tipIf(mx, my, px + W - 80, y + 2, 62, 16, !(ready && st.getInt("fills") > 0), !ready ? "Carry all required items in your inventory first." : "Daily hand-in limit reached.");
        }
        scroll.bar(g, px + W - 11, py + 58, 174);
    }

    private void drawSell(GuiGraphics g, int mx, int my) {
        CompoundTag c = company();
        if (c == null) return;
        text(g, "Sell " + c.getString("name") + " to another player", px + 10, py + 32, TEXT);
        text(g, "The buyer gets the company and the " + money(c.getLong("bal")) + " in its account.", px + 10, py + 44, DIM);
        text(g, "You are paid into your own account and you leave the company.", px + 10, py + 56, DIM);
        text(g, "No property, no other owner or partner. Employees stay, spending $0.", px + 10, py + 68, DIM);
        if (c.contains("sale")) {
            text(g, c.getString("sale"), px + 10, py + 96, AMBER);
            button(g, mx, my, px + 10, py + 110, 120, 18, "Withdraw offer", true, () -> act("unoffer", a -> { }));
            return;
        }
        text(g, "Buyer's name (online)", px + 10, py + 90, DIM);
        name.visible = true; name.setX(px + 10); name.setY(py + 101);
        text(g, "Price", px + 210, py + 90, DIM);
        amount.visible = true; amount.setX(px + 210); amount.setY(py + 101);
        long n = parse(amount.getValue());
        boolean ok = !name.getValue().trim().isEmpty() && n > 0;
        String key = "offer " + name.getValue() + " " + n;
        go(g, mx, my, px + 10, py + 126, 220, 20, sure.equals(key) ? "Press again to offer for " + money(n) : "Offer for sale", ok, () -> {
            if (!sure.equals(key)) { sure = key; return; }
            sure = "";
            act("offer", a -> { a.putString("name", name.getValue()); a.putLong("n", n); });
        });
        tipIf(mx, my, px + 10, py + 126, 220, 20, !ok, "Enter an online buyer's name and a price above $0.");
    }

    private void drawOffers(GuiGraphics g, int mx, int my) {
        ListTag l = st.getList("offers", Tag.TAG_COMPOUND);
        if (l.isEmpty()) { text(g, "Nobody is offering you a company right now.", px + 10, py + 34, DIM); return; }
        for (int i = 0; i < l.size() && i < 6; i++) {
            CompoundTag x = l.getCompound(i);
            int y = py + 30 + i * 32;
            String id = x.getString("id");
            long price = x.getLong("price"), bal = x.getLong("bal");
            g.fill(px + 8, y, px + W - 8, y + 29, ROW);
            text(g, font.plainSubstrByWidth(x.getString("name") + ", from " + x.getString("seller"), 220), px + 14, y + 5, TEXT);
            text(g, "Price " + money(price) + ". Its account holds " + money(bal) + ".", px + 14, y + 17, DIM);
            go(g, mx, my, px + W - 186, y + 6, 110, 17, sure.equals(id) ? "Press again" : "Buy", !st.getBoolean("off") && st.getLong("own") >= price, () -> {
                if (!sure.equals(id)) { sure = id; return; }
                sure = "";
                CompoundTag a = new CompoundTag(); a.putString("id", id); a.putLong("n", price); a.putLong("bal", bal); send("buy", a);
            });
            tipIf(mx, my, px + W - 186, y + 6, 110, 17, st.getBoolean("off") || st.getLong("own") < price, "Not enough personal funds (" + money(price) + " needed).");
            button(g, mx, my, px + W - 72, y + 6, 58, 17, "No", true, () -> { CompoundTag a = new CompoundTag(); a.putString("id", id); send("unoffer", a); });
        }
    }

    private void drawBooks(GuiGraphics g) {
        CompoundTag c = company();
        if (c == null) return;
        CompoundTag week = c.getCompound("week"), all = c.getCompound("all");
        text(g, "Money in and out of " + c.getString("name") + ". Balance now " + money(c.getLong("bal")) + ".", px + 10, py + 32, TEXT);
        textR(g, "This week", px + 300, py + 50, DIM);
        textR(g, "All time", px + 400, py + 50, DIM);
        int y = py + 62;
        for (String line : BizData.BOOK_LINES) {
            g.fill(px + 8, y - 3, px + W - 8, y + 11, ROW);
            text(g, Character.toUpperCase(line.charAt(0)) + line.substring(1), px + 14, y, TEXT);
            textR(g, money(week.getLong(line)), px + 300, y, week.getLong(line) == 0 ? DIM : TEXT);
            textR(g, money(all.getLong(line)), px + 400, y, all.getLong(line) == 0 ? DIM : TEXT);
            y += 17;
        }
        text(g, "Totals start at zero for companies older than this update.", px + 10, y + 6, DIM);
    }

    /** Buttons for the player's other companies; returns nothing picked until one is pressed. */
    private void destinations(GuiGraphics g, int mx, int my, int y) {
        ListTag l = list();
        int i = 0;
        for (int k = 0; k < l.size(); k++) {
            CompoundTag c = l.getCompound(k);
            String id = c.getString("id");
            if (id.equals(viewId)) continue;
            boolean on = id.equals(to);
            button(g, mx, my, px + 10 + (i % 4) * 103, y + (i / 4) * 19, 100, 17, c.getString("name"), true, on ? BTN_GO : BTN, on ? BTN_GO_HI : BTN_HI, () -> to = id);
            i++;
        }
    }

    private void drawMoney(GuiGraphics g, int mx, int my) {
        CompoundTag c = company();
        if (c == null) return;
        text(g, "Balance " + money(c.getLong("bal")), px + 10, py + 32, GREEN);
        // 042: first the player's own money in and out, then the way to another company
        int role = c.getInt("role");
        long n = parse(amount.getValue()), own = st.getLong("own"), bal = c.getLong("bal");
        boolean on = !st.getBoolean("off");
        text(g, "Amount", px + 10, py + 54, DIM);
        amount.visible = true; amount.setX(px + 60); amount.setY(py + 50);
        go(g, mx, my, px + 160, py + 49, 110, 18, "Put my money in", on && n > 0 && n <= own, () -> {
            act("putin", a -> a.putLong("n", n));
            amount.setValue("");
        });
        tipIf(mx, my, px + 160, py + 49, 110, 18, !(on && n > 0 && n <= own), n <= 0 ? "Enter an amount first." : "Not enough personal money.");
        button(g, mx, my, px + 276, py + 49, 110, 18, "Take it out", on && role >= BizData.PARTNER && n > 0 && n <= bal, () -> {
            act("takeout", a -> a.putLong("n", n));
            amount.setValue("");
        });
        tipIf(mx, my, px + 276, py + 49, 110, 18, !(on && role >= BizData.PARTNER && n > 0 && n <= bal), role < BizData.PARTNER ? "Only Partners and Owners can take money out." : n <= 0 ? "Enter an amount first." : "Company balance is lower than that amount.");
        String note = n <= 0 ? "Type an amount first." : n > own && n > bal ? "Neither you nor this company has that much."
                : n > bal ? "This company has only " + money(bal) + ", so you can only put money in." : n > own ? "You have only " + money(own) + " of your own." : "";
        text(g, note, px + 10, py + 74, AMBER);
        if (role != BizData.OWNER || list().size() < 2) return;
        text(g, "Or send it from " + font.plainSubstrByWidth(c.getString("name"), 130) + " to another company of yours:", px + 10, py + 96, DIM);
        destinations(g, mx, my, py + 108);
        go(g, mx, my, px + 10, py + 150, 160, 18, "Send to that company", on && !to.isEmpty() && n > 0 && n <= bal, () -> {
            act("move", a -> { a.putString("to", to); a.putLong("n", n); });
            amount.setValue("");
        });
        tipIf(mx, my, px + 10, py + 150, 160, 18, !(on && !to.isEmpty() && n > 0 && n <= bal), to.isEmpty() ? "Pick a destination company above first." : n <= 0 ? "Enter an amount first." : "Company balance is lower than that amount.");
        text(g, bal <= 0 ? "Nothing to send: this company has no money yet." : to.isEmpty() ? "Pick the company first." : "Partners of the receiving company then share this money.", px + 10, py + 174, AMBER);
        text(g, "Nothing is charged and nothing is lost.", px + 10, py + 188, DIM);
    }

    private void drawLand(GuiGraphics g, int mx, int my) {
        text(g, "Move this company's property to", px + 10, py + 32, DIM);
        destinations(g, mx, my, py + 44);
        ListTag land = st.getList("land", Tag.TAG_COMPOUND);
        java.util.List<CompoundTag> here = new java.util.ArrayList<>();
        for (int i = 0; i < land.size(); i++) if (land.getCompound(i).getString("biz").equals(viewId)) here.add(land.getCompound(i));
        if (here.isEmpty()) { text(g, "This company holds no property.", px + 10, py + 72, DIM); return; }
        int from = scroll.set(here.size(), 7);
        for (int i = 0; i < 7 && from + i < here.size(); i++) {
            CompoundTag x = here.get(from + i);
            int y = py + 68 + i * 21;
            g.fill(px + 8, y, px + W - 14, y + 19, ROW);
            text(g, font.plainSubstrByWidth(x.getString("title"), 260), px + 14, y + 6, TEXT);
            if (x.getBoolean("stuck")) textR(g, "From a closed company", px + W - 20, y + 6, DIM);
            else {
                go(g, mx, my, px + W - 90, y + 1, 70, 17, "Move", !to.isEmpty(), () -> act("land", a -> { a.putInt("kind", x.getInt("kind")); a.putInt("cid", x.getInt("cid")); a.putString("to", to); }));
                tipIf(mx, my, px + W - 90, y + 1, 70, 17, to.isEmpty(), "Pick a destination company above first.");
            }
        }
        scroll.bar(g, px + W - 11, py + 68, 147);
        text(g, "Free. All members of the receiving company can use it then.", px + 10, py + 220, DIM);
    }

    private void swatches(GuiGraphics g, int mx, int my, int x, int y, int chosen, java.util.function.IntConsumer pick) {
        for (int i = 0; i < COLORS.length; i++) {
            int cx = x + i * 20, col = COLORS[i];
            g.fill(cx - 1, y - 1, cx + 17, y + 17, col == chosen ? 0xFFFBBF24 : 0xFF05080D);
            g.fill(cx, y, cx + 16, y + 16, 0xFF000000 | col);
            zones.add(new Zone(cx, y, 16, 16, () -> pick.accept(col)));
        }
    }

    private void kinds(GuiGraphics g, int mx, int my, int y) {
        java.util.List<CompanyTypes.Type> kinds = CompanyTypes.offered();   // 042 milbase
        for (int i = 0; i < kinds.size(); i++) {
            CompanyTypes.Type t = kinds.get(i);
            boolean on = t.id().equals(type);
            button(g, mx, my, px + 10 + (i % 4) * 103, y + (i / 4) * 19, 100, 17, t.label(), true, on ? BTN_GO : BTN, on ? BTN_GO_HI : BTN_HI, () -> type = t.id());
        }
    }

    private void drawRegister(GuiGraphics g, int mx, int my) {
        text(g, "Name (3 to 24 letters or numbers)", px + 10, py + 32, DIM);
        name.visible = true; name.setX(px + 10); name.setY(py + 43);
        text(g, "Kind of company", px + 10, py + 68, DIM);
        kinds(g, mx, my, py + 79);
        text(g, "Color", px + 10, py + 146, DIM);
        swatches(g, mx, my, px + 10, py + 157, color, v -> color = v);
        text(g, type.equals("security") ? "You own it alone. It takes security contracts for the guards at your bases." : "You own it alone. A kind never locks anything.", px + 10, py + 184, DIM);   // 042 milbase
        boolean canReg = name.getValue().trim().length() >= 3 && st.getLong("own") >= BizOps.FEE;
        go(g, mx, my, px + 10, py + 198, 200, 20, "Register for " + money(BizOps.FEE), canReg,
                () -> act("register", a -> { a.putString("name", name.getValue()); a.putInt("color", color); a.putString("type", type); }));
        tipIf(mx, my, px + 10, py + 198, 200, 20, !canReg, name.getValue().trim().length() < 3 ? "Enter a company name (3-24 characters)." : "Need " + money(BizOps.FEE) + " in personal funds.");
    }

    private void drawLook(GuiGraphics g, int mx, int my) {
        CompoundTag c = company();
        if (c == null) return;
        text(g, "Kind of company" + (c.getBoolean("typeSet") ? " (a change costs " + money(CompanyOps.TYPE_CHANGE_FEE) + " of your own money)" : " (first choice is free)"), px + 10, py + 30, DIM);
        kinds(g, mx, my, py + 41);
        go(g, mx, my, px + 322, py + 79, 100, 17, "Save kind", !type.equals(c.getString("type")), () -> act("type", a -> a.putString("type", type)));
        tipIf(mx, my, px + 322, py + 79, 100, 17, type.equals(c.getString("type")), "Pick a different company kind first.");
        text(g, "Main color", px + 10, py + 102, DIM);
        swatches(g, mx, my, px + 90, py + 99, color, v -> color = v);
        text(g, "Border color", px + 10, py + 124, DIM);
        swatches(g, mx, my, px + 90, py + 121, color2, v -> color2 = v);
        text(g, "Picture", px + 10, py + 148, DIM);
        for (int i = 0; i < CompanyOps.ICONS.size(); i++) {
            String id = CompanyOps.ICONS.get(i);
            int x = px + 90 + i * 22, y = py + 143;
            g.fill(x, y, x + 20, y + 20, id.equals(icon) ? 0xFFFBBF24 : ROW);
            item(g, id, x + 2, y + 2);
            zones.add(new Zone(x, y, 20, 20, () -> icon = id));
        }
        go(g, mx, my, px + 10, py + 172, 130, 18, "Save logo", true, () -> act("logo", a -> { a.putInt("color", color); a.putInt("color2", color2); a.putString("icon", icon); }));
        button(g, mx, my, px + 146, py + 172, 170, 18, "New certificate " + money(CompanyOps.CERTIFICATE_FEE), st.getLong("own") >= CompanyOps.CERTIFICATE_FEE, () -> act("cert", a -> { }));
        tipIf(mx, my, px + 146, py + 172, 170, 18, st.getLong("own") < CompanyOps.CERTIFICATE_FEE, "Need " + money(CompanyOps.CERTIFICATE_FEE) + " in personal funds.");
        text(g, "The logo shows here and on certificates you hang from now on.", px + 10, py + 196, DIM);
        button(g, mx, my, px + 10, py + 214, 130, 18, "Sell this company", true, () -> show("sell", viewId));
    }
}
