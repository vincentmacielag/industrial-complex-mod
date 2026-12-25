/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.cargo;

import net.indcomplex.cargo.CargoNet;
import net.indcomplex.cargo.CargoPrices;
import net.indcomplex.cargo.Carrier;
import net.indcomplex.cargo.DeskSnapshot;
import net.indcomplex.cargo.VehicleType;
import net.indcomplex.client.news.FitScreen;
import net.indcomplex.client.news.Scroll;
import net.indcomplex.client.news.TabletApps;
import net.indcomplex.economy.Money;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Dispatch Desk (also the Tablet app "Shipping"). Every page is one column that wraps its text and scrolls; above it
 * always stand the next step on the ladder and the hourly income limit.
 */
public class DeskScreen extends FitScreen {
    private static final int BG = 0xF2141922, HEAD = 0xFF0C1016, LINE = 0xFF2A3342, SEL = 0xFF263B52, BTN = 0xFF2C3A4E, PANEL = 0xFF1B222D,
            TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, RED = 0xFFF87171, AMBER = 0xFFFBBF24, BLUE = 0xFF60A5FA;
    private static final int W = 424, H = 264;
    private static final String[] TABS = {"Trips", "Board", "Fleet", "Buy", "People", "Routes", "Goods", "Ports", "Map"};
    /** The ladder, cheapest first. */
    private static final VehicleType[] LADDER = {VehicleType.BOX_TRUCK, VehicleType.SEMI, VehicleType.COASTER, VehicleType.TURBOPROP,
            VehicleType.FREIGHTER, VehicleType.JET};

    private record Zone(int x, int y, int w, int h, Runnable run) {}

    private final BlockPos desk;
    private DeskSnapshot s;
    private int tab;
    private final List<Zone> zones = new ArrayList<>();
    private final Map<Integer, Integer> scroll = new HashMap<>();
    private final Scroll bar = new Scroll();
    private final DeskMap map = new DeskMap();
    private final List<String> draft = new ArrayList<>();
    private boolean draftEmpty = true;
    private String armed = "", sending = "";
    private int redirect;
    private int px, py, clipT, clipB, mx, my, y;
    private ItemStack tip = ItemStack.EMPTY;

    DeskScreen(BlockPos desk) {
        super(Component.literal("Shipping co."));
        this.desk = desk;
    }
    boolean at(BlockPos p) { return desk.equals(p); }
    void apply(DeskSnapshot snap) {
        if (s != null && !s.account().equals(snap.account())) { draft.clear(); armed = ""; sending = ""; redirect = 0; }
        s = snap;
    }
    private boolean tablet() { return desk.equals(CargoNet.TABLET); }

    private void send(String action, CompoundTag d) {
        var c = minecraft.getConnection();
        if (c != null && c.hasChannel(CargoNet.Req.TYPE)) PacketDistributor.sendToServer(new CargoNet.Req(desk, action, d));
    }
    /** Keys and values in turn: String, Integer or Boolean. */
    private void act(String action, Object... kv) {
        CompoundTag d = new CompoundTag();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            String k = (String) kv[i];
            if (kv[i + 1] instanceof Integer n) d.putInt(k, n);
            else if (kv[i + 1] instanceof Boolean b) d.putBoolean(k, b);
            else d.putString(k, String.valueOf(kv[i + 1]));
        }
        send(action, d);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int x, int yy, float pt) { }
    @Override public void removed() {
        send("close", new CompoundTag());
        super.removed();
    }
    @Override public void onClose() {
        if (tablet()) TabletApps.home();
        else super.onClose();
    }

    // ------------------------------------------------------------------ names
    private String place(String id) {
        if (s != null) for (DeskSnapshot.PlaceRow p : s.places()) if (p.id().equals(id)) return p.name();
        return id.equals("bay") || id.startsWith("bay:") || id.startsWith("bay@") ? "Loading Bay" : id.substring(id.indexOf(':') + 1).replace('_', ' ');
    }
    static String vehicleName(DeskSnapshot s, DeskSnapshot.JobRow j) {
        for (DeskSnapshot.VehicleRow v : s.vehicles()) if (v.id() == j.vehicle()) return v.name();
        Carrier c = Carrier.of(j.vehicleType());
        return c == null ? "Trip " + j.id() : "Goods with the " + c.label;
    }
    private static String money(long v) { return Money.fmt(v); }
    private static String lower(VehicleType t) { return t.label.toLowerCase(java.util.Locale.ROOT); }
    private static long perHour(VehicleType t) {
        return switch (t) {
            case BOX_TRUCK -> CargoPrices.HOUR_BOX_TRUCK;
            case SEMI -> CargoPrices.HOUR_SEMI;
            case COASTER -> CargoPrices.HOUR_COASTER;
            case TURBOPROP -> CargoPrices.HOUR_TURBOPROP;
            case FREIGHTER -> CargoPrices.HOUR_FREIGHTER;
            case JET -> CargoPrices.HOUR_JET;
        };
    }
    private static String price(VehicleType t) {
        return switch (t) {
            case BOX_TRUCK -> "about " + money(CargoPrices.BOX_TRUCK_ITEM_ABOUT + t.fitOut) + " (truck plus " + money(t.fitOut) + " fit-out)";
            case SEMI -> money(t.buy);
            case COASTER -> money(t.buy) + ", or " + money(t.fitOut) + " if your dry dock builds it";
            case TURBOPROP -> money(t.buy) + ", or " + money(t.fitOut) + " fit-out on your own transport aircraft";
            case FREIGHTER -> money(t.buy) + ", or " + money(t.fitOut) + " to register your own freighter";
            case JET -> money(t.buy) + ", or " + money(t.fitOut) + " to convert your own Narrowbody Airliner (not the flyable Passenger Airliner)";
        };
    }

    // ------------------------------------------------------------------ the ladder
    private String rung() {
        int highest = -1, owned = 0;
        for (int i = 0; i < LADDER.length; i++) {
            for (DeskSnapshot.VehicleRow v : s.vehicles()) if (v.type().equals(LADDER[i].id)) { highest = i; owned++; break; }
        }
        if (highest == LADDER.length - 1) return "Ladder: you have reached the top, the jet freighter. " + owned + " of 6 kinds are in your fleet.";
        VehicleType n = LADDER[highest + 1];
        return "Ladder " + (highest + 1) + " of 6. Next: " + lower(n) + ", " + price(n) + ". Earns about " + money(perHour(n))
                + " a busy hour, limit +" + money(n.capAdd) + ".";
    }

    private String todo() {
        DeskSnapshot.Account a = account();
        if (a != null && !a.canDispatch()) return "Now: you are an employee here, so only an owner or partner can buy and send.";
        if (s.vehicles().isEmpty()) return "Now: buy a Box Truck at a car dealer (or build one), carry it and hand it in on the Buy tab.";
        for (DeskSnapshot.VehicleRow v : s.vehicles()) {
            VehicleType t = VehicleType.of(v.type());
            if (t == null || v.job() != 0) continue;
            String role = t.mode.crewRole();
            if (s.crew().stream().noneMatch(c -> c.role().equals(role))) return "Now: hire a " + role + " on the People tab, or your " + lower(t) + " stands still.";
            if (v.condition() <= 0) return "Now: repair your " + v.name() + " on the Fleet tab.";
        }
        for (DeskSnapshot.VehicleRow v : s.vehicles())
            if (v.job() == 0 && !v.hauling() && v.route().isEmpty())
                return "Now: " + v.name() + " is free. " + (v.type().equals("box_truck") || v.type().equals("semi")
                        ? "Book a load on the Board or switch on keep hauling." : "Book a load on the Board or set a route.");
        return "Now: your vehicles are busy. Earn toward the next one.";
    }

    private DeskSnapshot.Account account() {
        for (DeskSnapshot.Account a : s.accounts()) if (a.id().equals(s.account())) return a;
        return null;
    }

    // ------------------------------------------------------------------ drawing
    @Override protected void draw(GuiGraphics g, int mouseX, int mouseY, float pt) {
        fit(W, H);
        mx = mouseX; my = mouseY;
        px = (width - W) / 2; py = (height - H) / 2;
        zones.clear();
        tip = ItemStack.EMPTY;
        clipT = 0; clipB = height;
        g.fill(0, 0, width, height, 0x90000000);
        g.fill(px, py, px + W, py + H, BG);
        g.fill(px, py, px + W, py + 17, HEAD);
        g.drawString(font, "Shipping co.", px + 6, py + 5, TEXT, false);
        button(g, px + W - 44, py + 2, tablet() ? "Home" : "Close", false, this::onClose);
        if (s == null) {
            g.drawString(font, "Loading...", px + 8, py + 24, DIM, false);
            return;
        }
        DeskSnapshot.Account a = account();
        if (a != null) {
            String label = font.plainSubstrByWidth(a.name(), 130) + (s.accounts().size() > 1 ? "  >" : "");
            button(g, px + 14 + font.width("Shipping co."), py + 2, label, false, () -> {
                if (s.accounts().size() < 2) return;
                int i = s.accounts().indexOf(a);
                act("account", "account", s.accounts().get((i + 1) % s.accounts().size()).id());
            });
            String bal = money(a.balance());
            g.drawString(font, bal, px + W - 50 - font.width(bal), py + 5, GREEN, false);
        }
        int x = px + 6;
        for (int i = 0; i < TABS.length; i++) {
            final int n = i;
            x += button(g, x, py + 19, TABS[i], tab == i, () -> { tab = n; armed = ""; sending = ""; redirect = 0; }) + 3;
        }
        y = py + 35;
        text(g, rung(), px + 6, W - 12, BLUE);
        text(g, todo(), px + 6, W - 12, TEXT);
        DeskSnapshot.Cap cap = s.cap();
        text(g, "Hired crews this hour: " + money(cap.used()) + " of " + money(cap.perHour()) + " used, " + money(cap.free()) + " free"
                + (cap.later() > 0 ? ", " + money(cap.later()) + " waits for later hours." : "."), px + 6, W - 12, cap.free() <= 0 ? AMBER : DIM);
        g.fill(px + 6, y, px + W - 6, y + 1, LINE);
        int top = y + 3, bot = py + H - 24;

        if (tab == 8) mapPage(g, top, bot);
        else {
            int off = scroll.getOrDefault(tab, 0);
            clipT = top; clipB = bot;
            clip(g, px, top, px + W, bot);
            y = top - off;
            if (!s.note().isEmpty()) line(g, s.note(), AMBER);
            switch (tab) {
                case 0 -> trips(g);
                case 1 -> board(g);
                case 2 -> fleet(g);
                case 3 -> shop(g);
                case 4 -> people(g);
                case 5 -> routes(g);
                case 6 -> goods(g);
                default -> ports(g);
            }
            g.disableScissor();
            bar.off = off;
            scroll.put(tab, bar.set(y + off - top, bot - top));
            bar.bar(g, px + W - 5, top, bot - top);
        }
        clipT = 0; clipB = height;
        g.fill(px, bot + 1, px + W, bot + 2, LINE);
        int yy = py + H - 20;
        var lines = font.split(Component.literal(s.message()), W - 12);
        for (int i = 0; i < Math.min(2, lines.size()); i++) g.drawString(font, lines.get(i), px + 6, yy + i * 10, s.ok() ? GREEN : AMBER, false);
        if (!tip.isEmpty()) g.renderTooltip(font, tip, mx, my);
    }

    private void text(GuiGraphics g, String str, int left, int w, int col) {
        for (var line : font.split(Component.literal(str), w)) {
            g.drawString(font, line, left, y, col, false);
            y += 10;
        }
    }
    private void line(GuiGraphics g, String str, int col) { text(g, str, px + 8, W - 20, col); }
    private void rule(GuiGraphics g) { y += 2; g.fill(px + 6, y, px + W - 8, y + 1, LINE); y += 5; }

    private int button(GuiGraphics g, int x, int yy, String label, boolean on, Runnable run) {
        int w = font.width(label) + 8;
        boolean in = mx >= x && mx < x + w && my >= yy && my < yy + 13 && my >= clipT && my < clipB;
        g.fill(x, yy, x + w, yy + 13, on ? SEL : BTN);
        if (in) g.fill(x, yy, x + w, yy + 13, 0x30FFFFFF);
        g.drawString(font, label, x + 4, yy + 3, TEXT, false);
        if (run != null && yy + 13 > clipT && yy < clipB)
            zones.add(new Zone(x, Math.max(yy, clipT), w, Math.min(yy + 13, clipB) - Math.max(yy, clipT), run));
        return w;
    }

    /** Buttons side by side, onto the next row when the page is full. */
    private final class Row {
        private final GuiGraphics g;
        private int x = px + 8;
        private boolean any;
        Row(GuiGraphics g) { this.g = g; }
        void add(String label, boolean on, Runnable run) {
            if (x + font.width(label) + 8 > px + W - 10 && x > px + 8) { x = px + 8; y += 15; }
            x += button(g, x, y, label, on, run) + 4;
            any = true;
        }
        /** A button that spends or gives away something: the first press only asks. */
        void sure(String key, String label, Runnable run) {
            boolean ask = armed.equals(key);
            add(ask ? "Confirm: " + label : label, ask, () -> {
                if (armed.equals(key)) { armed = ""; run.run(); }
                else armed = key;
            });
        }
        void end() { if (any) y += 16; }
    }

    private void vehiclePicker(GuiGraphics g, java.util.function.Predicate<DeskSnapshot.VehicleRow> which) {
        Row r = new Row(g);
        for (DeskSnapshot.VehicleRow v : s.vehicles())
            if (which.test(v)) r.add(v.name(), v.id() == s.vehicle(), () -> { draft.clear(); act("select", "vehicle", v.id()); });
        r.end();
    }
    private DeskSnapshot.VehicleRow selected() {
        for (DeskSnapshot.VehicleRow v : s.vehicles()) if (v.id() == s.vehicle()) return v;
        return null;
    }
    private static boolean truck(DeskSnapshot.VehicleRow v) { VehicleType t = VehicleType.of(v.type()); return t != null && t.mode == net.indcomplex.cargo.Mode.TRUCK; }

    // ------------------------------------------------------------------ pages
    private void trips(GuiGraphics g) {
        if (s.jobs().isEmpty()) line(g, "No trips are running. Book one on the Board, or send your goods from the Goods tab.", DIM);
        long now = minecraft.level == null ? s.time() : minecraft.level.getGameTime();
        for (DeskSnapshot.JobRow j : s.jobs()) {
            line(g, vehicleName(s, j) + ": " + place(j.from()) + " to " + place(j.to()) + (j.crew().isEmpty() ? "" : " (" + j.crew() + ")"), TEXT);
            line(g, j.status(), j.step().equals("WAIT") ? AMBER : BLUE);
            String cargo = j.loads() > 0 ? j.loads() + " loads of " + j.cargo() : j.stacks() > 0 ? j.stacks() + " stacks of your goods" : "Running empty";
            line(g, cargo + (j.pay() > 0 ? ", pays " + money(j.pay()) : "") + ", costs " + money(j.cost())
                    + (j.arrives() > now ? ", arrives in " + minutes((j.arrives() - now) / 1200.0) : "") + ".", DIM);
            Row r = new Row(g);
            if (j.canTurnBack()) r.sure("turn" + j.id(), "Turn back", () -> act("turnback", "job", j.id()));
            if (j.step().equals("WAIT")) r.add("Send elsewhere", redirect == j.id(), () -> redirect = redirect == j.id() ? 0 : j.id());
            r.end();
            if (redirect == j.id() && j.step().equals("WAIT")) {
                Row to = new Row(g);
                VehicleType t = VehicleType.of(j.vehicleType());
                net.indcomplex.cargo.Mode mode = t != null ? t.mode : Carrier.of(j.vehicleType()) != null ? Carrier.of(j.vehicleType()).mode : net.indcomplex.cargo.Mode.TRUCK;
                for (DeskSnapshot.PlaceRow p : s.places()) {
                    boolean fits = mode == net.indcomplex.cargo.Mode.TRUCK ? !p.type().equals("YARD")
                            : p.type().equals(mode == net.indcomplex.cargo.Mode.SEA ? "PORT" : "AIRPORT");
                    if (fits && p.open() && !p.id().equals(j.to())) to.add(p.name(), false, () -> { redirect = 0; act("redirect", "job", j.id(), "place", p.id()); });
                }
                to.end();
            }
            rule(g);
        }
        for (DeskSnapshot.VehicleRow v : s.vehicles()) if (v.job() == 0) line(g, v.name() + ": " + v.status(), v.status().startsWith("Needs") || v.status().contains("worn") ? AMBER : DIM);
    }

    private void board(GuiGraphics g) {
        if (s.vehicles().isEmpty()) { line(g, "The board shows loads for your own vehicle. Get one on the Buy tab first.", DIM); return; }
        vehiclePicker(g, v -> true);
        DeskSnapshot.VehicleRow v = selected();
        if (v == null) return;
        line(g, v.name() + " is at " + place(v.place()) + ". " + v.status(), DIM);
        rule(g);
        if (s.offers().isEmpty()) line(g, truck(v) ? "No loads on this land mass today. New ones appear each game day." : "No loads left today. New ones appear each game day.", DIM);
        for (DeskSnapshot.Offer o : s.offers()) {
            line(g, place(o.from()) + " to " + place(o.to()) + ": " + o.loads() + " loads of " + o.cargo() + (o.issuer().isEmpty() ? "" : " for " + o.issuer()), TEXT);
            long profit = o.pay() - o.cost();
            line(g, "Pays " + money(o.pay()) + ", costs " + money(o.cost()) + ", you keep " + money(profit) + ". " + km(o.km())
                    + (o.emptyKm() > 0 ? " plus " + km(o.emptyKm()) + " empty to get there" : "") + ", about " + minutes(o.minutes()) + ".", profit > 0 ? GREEN : RED);
            if (!o.problem().isEmpty()) line(g, o.problem(), AMBER);
            else {
                Row r = new Row(g);
                r.add("Book", false, () -> act("book", "offer", o.id(), "vehicle", v.id(), "once", false));
                r.add("Book, then come back empty", false, () -> act("book", "offer", o.id(), "vehicle", v.id(), "once", true));
                r.end();
            }
            rule(g);
        }
    }

    private void fleet(GuiGraphics g) {
        if (s.vehicles().isEmpty()) line(g, "No vehicles yet. The Buy tab sells them and takes yours in.", DIM);
        for (DeskSnapshot.VehicleRow v : s.vehicles()) {
            VehicleType t = VehicleType.of(v.type());
            if (t == null) continue;
            line(g, v.name() + " at " + place(v.place()) + ", condition " + v.condition() + "%", v.condition() < 50 ? AMBER : TEXT);
            line(g, t.loads + " company loads or " + t.stacks + " stacks of your goods. " + v.status(), DIM);
            Row r = new Row(g);
            if (v.condition() < 100 && v.job() == 0) r.add("Repair " + money((100 - v.condition()) * (long) t.repair), false, () -> act("repair", "vehicle", v.id()));
            r.add("Auto repair: " + (v.autoRepair() ? "on" : "off"), v.autoRepair(), () -> act("autorepair", "vehicle", v.id(), "on", !v.autoRepair()));
            if (truck(v)) r.add("Keep hauling: " + (v.hauling() ? "on" : "off"), v.hauling(), () -> act("hauling", "vehicle", v.id(), "on", !v.hauling()));
            if (v.job() == 0) r.sure("sell" + v.id(), v.sellFor() > 0 ? "Sell for " + money(v.sellFor()) : "Take it back", () -> act("withdraw", "vehicle", v.id()));
            r.end();
            rule(g);
        }
        moves(g);
    }

    /** The selected truck to another place: price and time first, then the button. */
    private void moves(GuiGraphics g) {
        boolean head = false;
        for (DeskSnapshot.CarrierRow c : s.carriers()) {
            if (!c.by().equals("move")) continue;
            if (!head) { rule(g); line(g, "Send the selected truck to another place:", TEXT); head = true; }
            line(g, place(c.to()) + ": " + money(c.fee()) + ", about " + minutes(c.minutes()) + ". " + c.way(), c.problem().isEmpty() ? TEXT : DIM);
            if (!c.problem().isEmpty()) { line(g, c.problem(), AMBER); continue; }
            Row r = new Row(g);
            r.sure("move" + c.to(), "Send there", () -> act("move", "vehicle", s.vehicle(), "place", c.to()));
            r.end();
        }
    }

    private void shop(GuiGraphics g) {
        line(g, "Trucks stay on their own land mass. Own planes and ships take paid jobs abroad. Before that, the Goods tab sends your goods abroad with a shipping line or an air cargo firm.", DIM);
        rule(g);
        line(g, "A cargo plane needs a free hangar space at a major airport before you can buy or hand it in.", AMBER);
        Row hangars = new Row(g);
        hangars.add("Hangars", false, () -> net.indcomplex.client.estate.HangarScreen.open(s.account(), tablet()));
        hangars.end();
        rule(g);
        if (s.shop().isEmpty()) line(g, "Nothing to buy or hand in here.", DIM);
        for (DeskSnapshot.ShopRow row : s.shop()) {
            VehicleType t = VehicleType.of(row.key());
            line(g, row.label() + ": " + money(row.price()), row.enabled() ? TEXT : DIM);
            if (!row.note().isEmpty()) line(g, row.note(), DIM);
            if (t != null) line(g, "About " + money(perHour(t)) + " a busy hour with hired crew, limit +" + money(t.capAdd) + ".", BLUE);
            Row r = new Row(g);
            if (row.enabled()) {
                String verb = row.action().equals("buy") ? "Buy" : row.action().equals("fromdock") ? "Take her" : "Hand in";
                r.sure(row.action() + row.key(), verb, () -> act(row.action(), row.action().equals("fromdock") ? "dock" : "type", row.key()));
            } else {
                DeskSnapshot.Account a = account();
                if (a != null && a.canDispatch() && a.balance() < row.price()) line(g, "Waiting for money: " + money(row.price() - a.balance()) + " short.", AMBER);
            }
            r.end();
            rule(g);
        }
    }

    private void people(GuiGraphics g) {
        line(g, "Nothing moves without people. They are paid per trip out of the trip costs and cost nothing while they wait.", DIM);
        line(g, "Driver: one for each truck on the road, $" + CargoPrices.BOX_TRUCK.wageBase() + " a trip plus $" + CargoPrices.BOX_TRUCK.wageMin()
                + " a minute on a box truck. Loader: " + money(CargoPrices.LOADER_WAGE) + " each time your Loading Bay loads or unloads. Captain: ships. Pilot: planes.", DIM);
        Row hire = new Row(g);
        for (String role : new String[]{"driver", "loader", "captain", "pilot"}) hire.add("Hire a " + role, false, () -> act("hire", "role", role));
        hire.end();
        rule(g);
        if (s.crew().isEmpty()) line(g, "Nobody works for you yet. Start with a driver.", DIM);
        for (DeskSnapshot.CrewRow c : s.crew()) {
            line(g, c.name() + ", " + c.role() + (c.job() == 0 ? ": free" : ": on a trip"), c.job() == 0 ? TEXT : BLUE);
            Row r = new Row(g);
            if (c.job() == 0) r.sure("fire" + c.id(), "Let " + c.name() + " go", () -> act("fire", "crew", c.id()));
            r.end();
        }
    }

    private void routes(GuiGraphics g) {
        line(g, "A route sends a ship or plane round 2 to 4 stops by itself. Trucks use keep hauling instead (Fleet tab).", DIM);
        if (s.vehicles().stream().allMatch(DeskScreen::truck)) { line(g, "You have no ship or plane yet. The Buy tab shows what they cost.", AMBER); return; }
        for (DeskSnapshot.VehicleRow v : s.vehicles()) {
            if (truck(v)) continue;
            line(g, v.name() + ": " + (v.route().isEmpty() ? "no route" : String.join(" > ", v.route().stream().map(this::place).toList())
                    + (v.sailEmpty() ? ", goes on empty if there is no cargo" : ", waits for cargo")), TEXT);
            if (!v.route().isEmpty()) {
                line(g, v.status(), DIM);
                Row r = new Row(g);
                r.add("End route of " + v.name(), false, () -> act("routeoff", "vehicle", v.id()));
                r.end();
            }
        }
        rule(g);
        line(g, "Make a route: pick the vehicle, then its stops in order.", DIM);
        vehiclePicker(g, v -> !truck(v));
        DeskSnapshot.VehicleRow v = selected();
        if (v == null || truck(v)) return;
        VehicleType t = VehicleType.of(v.type());
        if (t == null) return;
        String kind = t.mode == net.indcomplex.cargo.Mode.SEA ? "PORT" : "AIRPORT";
        Row stops = new Row(g);
        int open = 0;
        for (DeskSnapshot.PlaceRow p : s.places()) {
            if (!p.type().equals(kind) || !p.open()) continue;
            open++;
            stops.add(p.name(), draft.contains(p.id()), () -> { if (draft.size() < 4 && (draft.isEmpty() || !draft.get(draft.size() - 1).equals(p.id()))) draft.add(p.id()); });
        }
        stops.end();
        if (kind.equals("AIRPORT") && open < 2) line(g, "Waiting: a plane needs two open airports and this server has " + open + ".", AMBER);
        line(g, "Stops: " + (draft.isEmpty() ? "none yet" : String.join(" > ", draft.stream().map(this::place).toList())), BLUE);
        Row r = new Row(g);
        r.add("If no cargo: " + (draftEmpty ? "go on empty" : "wait"), false, () -> draftEmpty = !draftEmpty);
        r.add("Clear", false, draft::clear);
        if (draft.size() >= 2) r.add("Set route", true, () -> act("route", "vehicle", v.id(), "places", String.join(",", draft), "empty", draftEmpty));
        r.end();
    }

    private void goods(GuiGraphics g) {
        line(g, "Your goods: Loading Bay, warehouses abroad and at your mines. Stand within 48 blocks to put in or take out. Click an item to take it.", DIM);
        if (s.vehicles().stream().anyMatch(DeskScreen::truck)) {
            line(g, "Truck used for bay trips:", DIM);
            vehiclePicker(g, DeskScreen::truck);
        }
        if (s.stores().isEmpty()) line(g, "Nothing stored. Place a Loading Bay (sold by Harbor Supply Co.) and fill it, or go to a port.", AMBER);
        for (DeskSnapshot.Store st : s.stores()) {
            rule(g);
            int used = 0;
            for (ItemStack i : st.items()) if (!i.isEmpty()) used++;
            line(g, st.name() + ": " + used + " of " + st.capStacks() + " stacks", TEXT);
            int x = px + 8;
            for (int slot = 0; slot < st.items().size(); slot++) {
                ItemStack item = st.items().get(slot);
                if (item.isEmpty()) continue;
                if (x + 18 > px + W - 10) { x = px + 8; y += 18; }
                g.fill(x, y, x + 17, y + 17, PANEL);
                if (y + 17 > clipT && y < clipB) {
                    g.renderItem(item, x, y);
                    g.renderItemDecorations(font, item, x, y);
                    if (mx >= x && mx < x + 17 && my >= y && my < y + 17 && my >= clipT && my < clipB) tip = item;
                    final int n = slot;
                    zones.add(new Zone(x, Math.max(y, clipT), 17, Math.min(y + 17, clipB) - Math.max(y, clipT), () -> act("take", "place", st.place(), "slot", n)));
                }
                x += 18;
            }
            if (used > 0) y += 19;
            Row r = new Row(g);
            r.add("Put held stack", false, () -> act("put", "place", st.place()));
            r.add("Put all but hotbar", false, () -> act("putall", "place", st.place()));
            if (used > 0) r.add("Send these goods", sending.equals(st.place()), () -> sending = sending.equals(st.place()) ? "" : st.place());
            r.end();
            if (used > 0 && sending.equals(st.place())) destinations(g, st);
        }
    }

    private void destinations(GuiGraphics g, DeskSnapshot.Store st) {
        boolean bay = st.place().startsWith("bay");
        DeskSnapshot.VehicleRow sel = selected();
        DeskSnapshot.PlaceRow here = null;
        for (DeskSnapshot.PlaceRow p : s.places()) if (p.id().equals(st.place())) here = p;
        // own truck: between the bay and a warehouse
        if (sel != null && truck(sel)) {
            Row r = new Row(g);
            if (bay) {
                line(g, "With your own " + sel.name() + " to a warehouse:", DIM);
                for (DeskSnapshot.PlaceRow p : s.places())
                    if ((p.type().equals("PORT") || p.type().equals("AIRPORT")) && p.open() && (here == null || p.landmass() == here.landmass()))
                        r.add(p.name(), false, () -> act("bring", "vehicle", sel.id(), "place", p.id(), "back", false));
            } else if (s.places().stream().anyMatch(p -> p.type().equals("BAY"))) {
                r.add("Truck to your Loading Bay", false, () -> act("bring", "vehicle", sel.id(), "place", st.place(), "back", true));
            }
            if (here != null && here.type().equals("MINE"))
                for (DeskSnapshot.PlaceRow p : s.places())
                    if ((p.type().equals("PORT") || p.type().equals("AIRPORT")) && p.open() && p.landmass() == here.landmass())
                        r.add("Truck to " + p.name(), false, () -> act("minerun", "vehicle", sel.id(), "from", st.place(), "to", p.id()));
            r.end();
        }
        // own ship or plane: between two warehouses of the same kind
        if (here != null) for (DeskSnapshot.VehicleRow v : s.vehicles()) {
            VehicleType t = VehicleType.of(v.type());
            if (t == null || v.job() != 0 || t.mode == net.indcomplex.cargo.Mode.TRUCK) continue;
            if (!here.type().equals(t.mode == net.indcomplex.cargo.Mode.SEA ? "PORT" : "AIRPORT")) continue;
            line(g, "With your own " + v.name() + " to:", DIM);
            Row r = new Row(g);
            for (DeskSnapshot.PlaceRow p : s.places())
                if (p.type().equals(here.type()) && p.open() && !p.id().equals(here.id()))
                    r.add(p.name(), false, () -> act("transfer", "vehicle", v.id(), "from", st.place(), "to", p.id()));
            r.end();
        }
        // the NPC firms
        int shown = 0;
        for (DeskSnapshot.CarrierRow c : s.carriers()) {
            if (!c.from().equals(st.place())) continue;
            Carrier by = Carrier.of(c.by());
            if (by == null) continue;
            shown++;
            line(g, "With the " + by.label + " to " + place(c.to()) + ": " + c.stacks() + " stacks, " + money(c.fee()) + ", about " + minutes(c.minutes()) + ".", TEXT);
            if (!c.way().isEmpty()) line(g, c.way(), DIM);
            if (!c.problem().isEmpty()) line(g, c.problem(), AMBER);
            else {
                Row r = new Row(g);
                r.sure("send" + c.by() + c.from() + c.to(), "Send", () -> {
                    sending = "";
                    act("send", "from", c.from(), "to", c.to(), "by", c.by(), "vehicle", s.vehicle());
                });
                r.end();
            }
        }
        if (shown == 0) line(g, "No shipping line, air cargo firm or haulage firm can take these from here.", DIM);
    }

    private void ports(GuiGraphics g) {
        line(g, "A rented warehouse costs a fee each call. A bought berth or stand holds more and has no fee.", DIM);
        boolean bay = false;
        for (DeskSnapshot.PlaceRow p : s.places()) {
            if (p.type().equals("YARD")) continue;
            bay |= p.type().equals("BAY");
            rule(g);
            String kind = p.type().equals("PORT") ? "port" : p.type().equals("AIRPORT") ? "airport" : p.type().equals("MINE") ? "mine" : "yours";
            line(g, p.name() + " (" + kind + (p.nation().isEmpty() ? "" : ", " + p.nation().replace('_', ' ')) + ")" + (p.own() ? " - yours" : ""), p.open() ? TEXT : DIM);
            if (!p.open()) { line(g, p.why() + (p.stacks() > 0 ? " " + p.stacks() + " stacks of yours lie there." : ""), AMBER); continue; }
            line(g, p.stacks() + " of " + p.capStacks() + " stacks in use" + (p.near() ? ", you are here." : "."), DIM);
            Row r = new Row(g);
            if (!p.own() && p.ownPrice() > 0)
                r.sure("own" + p.id(), (p.type().equals("PORT") ? "Buy a berth " : "Buy a stand ") + money(p.ownPrice()), () -> act("own", "place", p.id()));
            r.end();
        }
        if (!bay) { rule(g); line(g, "You have no Loading Bay. Buy one from Harbor Supply Co. and place it where your trucks should start.", AMBER); }
    }

    private void mapPage(GuiGraphics g, int top, int bot) {
        int side = bot - top - 1;
        DeskMap.Hover h = map.draw(g, font, s, px + 6, top, side, mx, my);
        int left = px + 12 + side, w = px + W - 8 - left;
        y = top;
        button(g, left, y, "Whole map", false, map::all);
        button(g, left + font.width("Whole map") + 12, y, "Me", false, map::me);
        y += 17;
        if (h != null) {
            text(g, h.title(), left, w, TEXT);
            text(g, h.detail(), left, w, AMBER);
        } else {
            text(g, "Wheel zooms, drag moves. Point at a dot.", left, w, DIM);
            y += 4;
            text(g, "Yellow: trip under way", left, w, AMBER);
            text(g, "Pink: waiting vehicle", left, w, 0xFFF472B6);
            text(g, "Blue: port", left, w, 0xFF38BDF8);
            text(g, "White: airport", left, w, 0xFFE5E7EB);
            text(g, "Brown: pickup yard", left, w, 0xFFD6A15C);
            text(g, "Green: Loading Bay", left, w, GREEN);
            text(g, "Red: you", left, w, RED);
        }
    }

    private static String km(double k) { return String.format(java.util.Locale.ROOT, "%.1f km", k); }
    private static String minutes(double m) { return m < 1 ? "under a minute" : Math.round(m) + " min"; }

    // ------------------------------------------------------------------ input
    @Override protected boolean click(double x, double yy, int b) {
        if (b == 0) for (Zone z : zones)
            if (x >= z.x && x < z.x + z.w && yy >= z.y && yy < z.y + z.h) {
                minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
                z.run.run();
                return true;
            }
        return super.click(x, yy, b);
    }
    @Override protected boolean wheel(double x, double yy, double dx, double dy) {
        if (tab == 8) { if (map.inside(x, yy)) map.wheel(dy); }
        else scroll.put(tab, Math.max(0, scroll.getOrDefault(tab, 0) - (int) (dy * 20)));
        return true;
    }
    @Override protected boolean drag(double x, double yy, int b, double dx, double dy) {
        if (tab == 8 && map.inside(x - dx, yy - dy)) { map.drag(dx, dy); return true; }
        return super.drag(x, yy, b, dx, dy);
    }
}
