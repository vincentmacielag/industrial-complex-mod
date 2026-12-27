/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.space.screen;

import net.indcomplex.space.Big;
import net.indcomplex.space.Kits;
import net.indcomplex.space.SpaceNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

public class MountScreen extends Screen {
    final BlockPos pos;
    private CompoundTag d;
    private String type;
    private int age;
    private String armed = "";      // the button that waits for a second click
    private int scroll, rows, textScroll, textRows;

    private record Btn(int x, int y, int w, String label, Runnable run) {}
    private final List<Btn> buttons = new ArrayList<>();
    private record Tall(int x, int y, int w, int h, String label, Runnable run) {}
    private final List<Tall> tall = new ArrayList<>();

    private static final int W = 424, H = 252;

    MountScreen(BlockPos pos, CompoundTag data) {
        super(Component.literal("Launch site"));
        this.pos = pos;
        this.d = data;
        this.type = data.getString("type");
    }

    void update(CompoundTag data) {
        // a refresh carries no message: keep the last one on screen
        if (data.getBoolean("refresh") && data.getString("msg").isEmpty()) data.putString("msg", d.getString("msg"));
        d = data;
        if (d.getBoolean("has") || d.getBoolean("picked")) type = d.getString("type");
    }

    private void send(String act, CompoundTag t) {
        t.putString("type", type);
        PacketDistributor.sendToServer(new SpaceNet.MountAct(pos, act, t));
    }
    private void act(String act) { armed = ""; send(act, new CompoundTag()); }

    @Override public void tick() { if (++age % 20 == 0) send("refresh", new CompoundTag()); }
    @Override public boolean isPauseScreen() { return false; }

    private static ItemStack stack(String id) { return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))); }
    private static String money(long v) { return "$" + String.format("%,d", v); }

    private void button(GuiGraphics g, int x, int y, int w, String label, int mx, int my, Runnable run) {
        button(g, x, y, w, label, false, mx, my, run);
    }
    private void button(GuiGraphics g, int x, int y, int w, String label, boolean on, int mx, int my, Runnable run) {
        Ui.button(g, font, x, y, w, label, on, mx, my);
        buttons.add(new Btn(x, y, w, label, run));
    }
    /** A button that needs a second click. */
    private void sure(GuiGraphics g, int x, int y, int w, String key, String label, String again, int mx, int my, Runnable run) {
        boolean on = armed.equals(key);
        Ui.button(g, font, x, y, w, on ? again : label, on, mx, my);
        buttons.add(new Btn(x, y, w, on ? again : label, () -> { if (on) { armed = ""; run.run(); } else armed = key; }));
    }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        buttons.clear();
        tall.clear();
        float k = shrink();
        int x = (int) (width / k - W) / 2, y = (int) (height / k - H) / 2;
        mx = (int) (mx / k); my = (int) (my / k);
        g.pose().pushPose();
        g.pose().scale(k, k, 1);
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, 0xFF0B1018);
        g.fill(x, y, x + W, y + H, 0xF0172232);
        g.fill(x, y, x + W, y + 2, 0xFFE0802A);
        if (d.getString("mode").equals("test")) test(g, x, y, mx, my);
        else mount(g, x, y, mx, my);
        String msg = d.getString("msg");
        if (!msg.isEmpty()) {
            var lines = font.split(Component.literal(msg), W - 16);
            int ly = y + H - 3 - Math.min(2, lines.size()) * 10;
            for (int i = 0; i < Math.min(2, lines.size()); i++) g.drawString(font, lines.get(i), x + 8, ly + i * 10, 0xFFFFD870, false);
        }
        g.pose().popPose();
    }
    /** 1 when the window holds the panel, else how much to shrink it. */
    private float shrink() { return Math.min(1f, Math.min((width - 4f) / W, (height - 4f) / H)); }

    private void test(GuiGraphics g, int x, int y, int mx, int my) {
        g.drawString(font, "Engine test site of " + d.getString("owner"), x + 8, y + 7, 0xFFFFFFFF, false);
        String problem = d.getString("problem");
        int ly = y + 22;
        for (var l : font.split(Component.literal(problem.isEmpty()
                ? "The site is ready. A test fire burns a rocket's engines here and counts as its static fire." : problem), W - 16)) {
            g.drawString(font, l, x + 8, ly, problem.isEmpty() ? 0xFF70E090 : 0xFFFF9060, false);
            ly += 10;
        }
        ly += 6;
        ListTag list = d.getList("vehicles", Tag.TAG_COMPOUND);
        if (list.isEmpty()) g.drawString(font, "You have no built rocket yet: assemble one on a Launch Mount first.", x + 8, ly, 0xFFC8D0E0, false);
        for (int i = 0; i < Math.min(8, list.size()); i++, ly += 16) {
            CompoundTag v = list.getCompound(i);
            g.drawString(font, v.getString("name") + (v.getBoolean("fired") ? " (already fired)" : ""), x + 8, ly + 3, 0xFFC8D0E0, false);
            if (problem.isEmpty()) button(g, x + 250, ly, 142, "Test-fire vehicle engines", mx, my, () -> {
                CompoundTag t = new CompoundTag();
                t.putUUID("v", v.getUUID("v"));
                send("testfire", t);
            });
        }
    }

    // ------------------------------------------------------------------ the launch mount: six steps, one next thing
    private static final String[] STEPS = {"Rocket", "Mission", "Parts", "Build", "Propellant", "Launch"};
    private static final int WHITE = 0xFFFFFFFF, GREY = 0xFF9AA6B8, TEXT = 0xFFC8D0E0, GREEN = 0xFF70E090, ORANGE = 0xFFFFA050, GOLD = 0xFFFFD870;
    private static final int PX = 104, PW = 312, PY = 22, PH = 172;
    private int picked;
    private int lastStep;

    private boolean running() { return d.getBoolean("running"); }
    private boolean big() { return d.getBoolean("big"); }
    private static CompoundTag tag(String k, String v) { CompoundTag t = new CompoundTag(); t.putString(k, v); return t; }

    /** Words over as many lines as they need, at most max. Returns the y below. */
    private int words(GuiGraphics g, String s, int x, int y, int w, int max, int colour) {
        var l = font.split(Component.literal(s), w);
        for (int i = 0; i < Math.min(max, l.size()); i++, y += 10) g.drawString(font, l.get(i), x, y, colour, false);
        return y;
    }

    private void mount(GuiGraphics g, int x, int y, int mx, int my) {
        int now = Math.max(1, Math.min(6, d.getInt("step")));
        if (now != lastStep) { lastStep = now; picked = 0; scroll = 0; textScroll = 0; }
        int step = picked == 0 ? now : picked;
        String status = status();
        g.drawString(font, status, x + W - 8 - font.width(status), y + 7, 0xFF90C8FF, false);
        Ui.line(g, font, "Launch Mount of " + d.getString("owner"), x + 8, y + 7, W - 28 - font.width(status), WHITE);
        for (int i = 1; i <= 6; i++) {
            int sy = y + PY + (i - 1) * 25, k = i;
            boolean over = mx >= x + 6 && mx < x + 98 && my >= sy && my < sy + 23;
            g.fill(x + 6, sy, x + 98, sy + 23, i == step ? 0xFF2A5F8C : over ? 0xE0364C62 : 0xC01B2A3A);
            g.fill(x + 6, sy, x + 9, sy + 23, i < now ? GREEN : i == now ? 0xFFE0802A : 0xFF3A4656);
            g.drawString(font, i + "  " + STEPS[i - 1], x + 14, sy + 3, i <= now ? WHITE : GREY, false);
            g.drawString(font, i < now ? "done" : i == now ? "next" : "later", x + 26, sy + 13, i < now ? GREEN : i == now ? ORANGE : GREY, false);
            tall.add(new Tall(x + 6, sy, 92, 23, STEPS[i - 1], () -> { picked = k == lastStep ? 0 : k; armed = ""; scroll = 0; textScroll = 0; }));
        }
        int px = x + PX, py = y + PY;
        g.fill(px - 2, py - 2, px + PW + 2, py + PH, 0xFF0E1622);
        rows = textRows = 0;
        switch (step) {
            case 1 -> rocket(g, px + 4, py + 2, mx, my);
            case 2 -> mission(g, px + 4, py + 2, mx, my);
            case 3 -> parts(g, px + 4, py + 2, mx, my);
            case 4 -> assembly(g, px + 4, py + 2, mx, my);
            case 5 -> propellant(g, px + 4, py + 2, mx, my);
            default -> launch(g, px + 4, py + 2, mx, my);
        }
        // the one next thing
        int ny = y + 198;
        g.fill(x + 6, ny, x + W - 6, ny + 28, 0xFF1C2C3E);
        g.fill(x + 6, ny, x + 9, ny + 28, 0xFFE0802A);
        String label = d.getString("nextLabel"), act = d.getString("nextAct");
        long cost = d.getLong("nextMoney");
        if (!act.isEmpty() && cost > 0) label += ": " + money(cost);
        String again = act.equals("go") ? "Sure? Go" : "Pay " + money(cost) + "?";
        int bw = act.isEmpty() ? 0 : Math.max(font.width(label), font.width(again)) + 14;
        words(g, "Next: " + d.getString("next"), x + 14, ny + 5, W - 34 - bw, 2, WHITE);
        if (!act.isEmpty()) {
            Runnable run = () -> { CompoundTag t = new CompoundTag(); t.putLong("total", cost); send(act, t); };
            if (cost > 0 || act.equals("go")) sure(g, x + W - 12 - bw, ny + 8, bw, "next", label, again, mx, my, run);
            else button(g, x + W - 12 - bw, ny + 8, bw, label, mx, my, () -> { armed = ""; run.run(); });
        }
    }

    private String status() {
        if (!d.getBoolean("has")) return "empty mount";
        String s = (big() ? "Anvil" : type.equals(Kits.HERON) ? "Heron" : "Cricket") + ": " + word(d.getString("state"), d.getInt("readyIn"));
        return big() ? s + ", Argosy: " + shipWord(d.getBoolean("shipOrbit")) : s;
    }
    private static String word(String state, int in) {
        return switch (state) {
            case "BUILDING" -> in > 0 ? "being built, " + clock(in) : "collecting parts";
            case "READY" -> "ready";
            case "FLYING" -> "flying";
            default -> in > 0 ? "in service, " + clock(in) : "needs service";
        };
    }
    private String shipWord(boolean orbit) {
        return !d.getBoolean("shipHas") ? "no parts yet" : orbit ? "in orbit" : word(d.getString("shipState"), d.getInt("shipReadyIn"));
    }

    // 1
    private void rocket(GuiGraphics g, int x, int y, int mx, int my) {
        boolean has = d.getBoolean("has"), chosen = d.getBoolean("picked");
        int w = 226;
        String[][] all = {{Kits.CRICKET, "Cricket", "Hops up and lands again. Small and cheap: good to learn on."},
                {Kits.HERON, "Heron", "Goes to orbit. Carries satellites, or four people in a capsule."},
                {Big.ANVIL, "Anvil + Argosy", "The giant. Heavy cargo, twelve people, lands on the Moon."}};
        if (chosen && !has) for (int i = 0; i < 3; i++) {
            String id = all[i][0];
            button(g, x + i * 76, y, 74, i == 2 ? "Anvil" : all[i][1], type.equals(id), mx, my, () -> { type = id; picked = 0; send("pick", tag("pick", id)); });
        }
        if (chosen && !has) y += 17;
        for (String[] r : all) {
            if (chosen && !type.equals(r[0])) continue;
            if (chosen) { y = words(g, has ? r[1] + ". " + r[2] : r[2], x, y, w, 2, TEXT) + 4; continue; }
            button(g, x, y, 86, r[1], false, mx, my, () -> { type = r[0]; picked = 0; send("pick", tag("pick", r[0])); });
            y = Math.max(y + 24, words(g, r[2], x + 92, y, w - 92, 4, TEXT) + 6);
        }
        if (has) {
            g.drawString(font, "Flights " + d.getInt("flights") + ", good landings " + d.getInt("landings") + ", engines grade " + "ABC".charAt(d.getInt("grade")), x, y, GREY, false);
            y += 14;
        }
        if (!chosen) return;
        g.drawString(font, "On your land around the mount:", x, y, GREY, false);
        y += 11;
        boolean short_ = false;
        for (Tag t : d.getList("pieces", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            boolean ok = c.getBoolean("ok");
            String s = c.getString("text");
            y = words(g, (ok ? "OK: " : "Missing: ") + s, x, y, w, 2, ok ? GREEN : ORANGE);
            short_ |= !ok;
        }
        if (!d.getString("siteHelp").isEmpty()) words(g, d.getString("siteHelp"), x, y + 2, w, 5, GREY);
        else if (short_) words(g, "Hartmann Machine Tools sells them (Market tablet).", x, y + 2, w, 2, GREY);
        String model = type.equals(Big.ANVIL) ? "anvil_stack" : !type.equals(Kits.HERON) ? "cricket" : d.getInt("caps") > 0 && !d.getString("mission").equals("sat") ? "heron_stack_capsule" : "heron_stack";
        picture(g, model, x + 268, y0() + PY + PH - 14, type.equals(Big.ANVIL) ? 1.28f : type.equals(Kits.HERON) ? 3.7f : 9f);
    }
    private int y0() { return (int) (height / shrink() - H) / 2; }
    private void picture(GuiGraphics g, String model, int cx, int bottom, float k) {
        g.pose().pushPose();
        g.pose().translate(cx, bottom, 200);
        g.pose().scale(k, -k, k);
        g.pose().mulPose(com.mojang.math.Axis.XP.rotationDegrees(-8));
        g.pose().mulPose(com.mojang.math.Axis.YP.rotationDegrees(25));
        try {
            net.indcomplex.client.space.render.VehicleModel.draw(new net.indcomplex.client.model.RenderCtx(g.pose(), g.bufferSource(), 0xF000F0), model,
                    new net.indcomplex.client.space.render.VehicleModel.Art(model.equals("cricket") ? 1 : 0, 0, 0, 0, 0, true, 0));
        } catch (RuntimeException e) { net.indcomplex.IndComplex.LOG.warn("rocket picture {}: {}", model, e.toString()); }
        g.flush();
        g.pose().popPose();
    }

    // 2
    private void mission(GuiGraphics g, int x, int y, int mx, int my) {
        String m = d.getString("mission");
        int w = PW - 8;
        if (!d.getBoolean("picked")) { words(g, "Choose a rocket first.", x, y + 2, w, 2, TEXT); return; }
        if (type.equals(Kits.CRICKET)) { words(g, "A Cricket hops up and lands on your pad. It carries no jobs and no people, so there is nothing to choose.", x, y + 2, w, 4, TEXT); return; }
        if (!big()) {
            String[][] b = {{"sat", "Satellite job"}, {"crew", "Crew job"}, {"fly", "No job, just fly"}};
            for (int i = 0; i < 3; i++) {
                String id = b[i][0];
                button(g, x + i * 102, y, 100, b[i][1], m.equals(id), mx, my, () -> { picked = 2; send("mission", tag("m", id)); });
            }
            y = words(g, switch (m) {
                case "sat" -> "Carry a satellite to orbit for a government, for pay, or put up your own.";
                case "crew" -> "Fly people for a government, for pay. You may take a seat too. Needs a Crew Gantry and a Crew Capsule.";
                case "fly" -> "To orbit and back for fun: no contract, no pay. With a Crew Capsule you and up to three others can ride along.";
                default -> "What is this flight for? You can change it until the countdown.";
            }, x, y + 18, w, 3, TEXT) + 4;
        } else y = words(g, "The stack flies the job you accepted if it fits, or simply flies when there is none. With a crew cabin people can ride along.", x, y + 2, w, 3, TEXT) + 4;
        CompoundTag job = d.getCompound("job");
        if (!job.isEmpty()) {
            boolean flies = job.getBoolean("flies");
            g.drawString(font, "Your accepted job", x, y, GREY, false);
            Ui.line(g, font, job.getString("kind") + " for " + job.getString("who"), x, y + 12, w, WHITE);
            Ui.line(g, font, net.indcomplex.client.space.contracts.JobsView.sums(font, job, w), x, y + 23, w, GOLD);
            y = words(g, job.getString("supply"), x, y + 34, w, 2, TEXT);
            y = words(g, flies && !job.getString("how").isEmpty() ? job.getString("how") : flies ? "This mount flies it. It is paid once, when the flight has done it; a failed flight pays nothing."
                    : "It is not flown with this choice: it stays open, and this flight earns nothing.", x, y + 2, w, 2, flies ? GREEN : ORANGE);
            sure(g, x, y + 4, 120, "giveup", "Give this job up", "Standing drops: sure?", mx, my, () -> send("giveup", new CompoundTag()));
            return;
        }
        if (m.equals("fly") && !big()) return;
        List<CompoundTag> l = new ArrayList<>();
        for (Tag t : d.getList("offers", Tag.TAG_COMPOUND)) {
            String cat = ((CompoundTag) t).getString("cat");
            if (big() ? !cat.equals("sat") : cat.equals(m)) l.add((CompoundTag) t);
        }
        if (m.isEmpty() && !big()) return;
        if (l.isEmpty()) {
            words(g, m.equals("crew") ? "No crew job yet. Governments ask as soon as your Heron is built and a Crew Capsule is fitted; for the Moon also a Moon Lander. One new job of each kind a day."
                    : big() ? "No job for this rocket right now. New ones come tomorrow, if a nation deals with you." : "No satellite job is open: new ones come tomorrow.", x, y, w, 5, GREY);
            return;
        }
        int shown = Math.max(1, (y0() + PY + PH - 14 - y) / 46);
        rows = Math.max(0, l.size() - shown);
        scroll = Math.min(scroll, rows);
        for (int i = scroll; i < l.size() && i < scroll + shown; i++, y += 46) {
            CompoundTag o = l.get(i);
            boolean no = !o.getString("no").isEmpty();
            String name = o.getString("kind") + " for " + o.getString("who");
            if (font.width(name) > w - 58) name = name.replace(" Space Agency", "");
            Ui.line(g, font, name, x, y + 1, w - 58, no ? GREY : WHITE);
            Ui.line(g, font, net.indcomplex.client.space.contracts.JobsView.sums(font, o, w), x, y + 14, w, no ? GREY : GOLD);
            words(g, no ? o.getString("no") : o.getString("supply"), x, y + 24, w, 2, no ? ORANGE : GREY);
            if (!no) button(g, x + w - 52, y - 1, 52, "Accept", mx, my, () -> { CompoundTag t = new CompoundTag(); t.putInt("id", o.getInt("id")); send("accept", t); });
        }
        more(g, x, y0() + PY + PH - 12, l.size(), shown);
    }
    private void more(GuiGraphics g, int x, int y, int all, int shown) {
        if (rows > 0) g.drawString(font, (scroll + 1) + " to " + Math.min(all, scroll + shown) + " of " + all + ": turn the wheel for the rest", x, y, GOLD, false);
    }

    // 3
    private record Line(String icon, String name, int have, int need, String from, String button, String sure, Runnable run, boolean optional) {}
    private void parts(GuiGraphics g, int x, int y, int mx, int my) {
        int w = PW - 8;
        if (!d.getBoolean("picked")) { words(g, "Choose a rocket first.", x, y + 2, w, 2, TEXT); return; }
        boolean canAct = !running(), crew = d.getString("mission").equals("crew"), carries = false, sat = false;
        List<Line> l = new ArrayList<>();
        for (Tag t : d.getList("kit", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) t;
            String s = r.getString("s"), id = r.getString("id");
            if (s.equals("prop")) continue;
            int have = r.getInt("have"), need = r.getInt("need"), n = need - have;
            if (s.equals("sat") && have > 0) sat = true;
            if (n > 0 && r.getInt("carry") > 0 && !s.equals("service") && !s.equals("repair")) carries = true;
            long total = r.getLong("price") * n;
            String from = n <= 0 ? "" : r.getInt("carry") > 0 && !s.equals("service") && !s.equals("repair") ? "you carry " + r.getInt("carry") : r.getString("from");
            l.add(new Line(id, stack(id).getHoverName().getString() + (s.equals("ship") ? " (ship)" : s.equals("upper") ? " (top)" : s.equals("service") ? " (service)" : s.equals("repair") ? " (tower)" : ""),
                    have, need, from, n > 0 && total > 0 && canAct ? money(total) : "", "Buy?", () -> {
                CompoundTag o = new CompoundTag();
                o.putString("id", id); o.putString("s", s); o.putLong("total", total);
                send("order", o);
            }, false));
        }
        if (d.getBoolean("crewOn")) {
            List<Line> c = new ArrayList<>();
            boolean gantry = d.getBoolean("gantry"), moon = d.getCompound("job").getString("kind").endsWith("Moon");
            c.add(new Line("indcomplex:crew_gantry", "Crew Gantry", gantry ? 1 : 0, 1, gantry ? "" : "Hartmann, about " + money(d.getLong("gantryPrice")), "", "", null, !crew));
            int have = d.getInt("caps"), need = d.getInt("capsNeed");
            long price = d.getLong("capsPrice");
            boolean fit = have < need && gantry && d.getInt("capsCarry") > 0;
            c.add(new Line("indcomplex:crew_capsule", "Crew Capsule", have, need, have >= need ? "" : !gantry ? "needs the gantry" : fit ? "you carry " + d.getInt("capsCarry") : "or make one",
                    have >= need || !gantry || !canAct ? "" : fit ? "Fit" : price > 0 ? money(price) : "", fit ? "" : "Buy?", fit ? () -> act("crew_fit") : () -> {
                CompoundTag o = new CompoundTag();
                o.putString("s", "crew"); o.putLong("total", price);
                send("order", o);
            }, !crew));
            if (gantry && !big() && (moon || d.getBoolean("lander") || d.getInt("landerCarry") > 0)) c.add(new Line("indcomplex:moon_lander", "Moon Lander", d.getBoolean("lander") ? 1 : 0, 1, d.getBoolean("lander") ? "" : d.getInt("landerCarry") > 0 ? "you carry one" : "Make: Assembly Bay",
                    !d.getBoolean("lander") && d.getInt("landerCarry") > 0 && canAct ? "Fit" : "", "", () -> act("crew_lander"), !(crew && moon)));
            int[] m = d.getIntArray("moonLoad");
            if (gantry && m.length == 4 && (moon || d.getBoolean("lander"))) for (int i = 0; i < 2; i++) {
                String id = i == 0 ? Kits.OXYGEN : Big.METHANE;
                c.add(new Line(id, i == 0 ? "Oxygen, lander" : "Methane, lander", m[i * 2], m[i * 2 + 1], m[i * 2] >= m[i * 2 + 1] ? "" : "Bedrock Builders",
                        m[i * 2] < m[i * 2 + 1] && canAct ? "Load" : "", "", () -> act("crew_fuel"), !(crew && moon)));
            }
            l.addAll(crew ? 0 : l.size(), c);
        }
        if (canAct) {
            button(g, x, y, 104, "Put parts on", mx, my, () -> act("deliver"));
            long all = d.getLong("buyTotal");
            if (all > 0) sure(g, x + 108, y, w - 108, "buyall", "Buy all that is for sale: " + money(all), "Pay " + money(all) + "?", mx, my, () -> {
                CompoundTag t = new CompoundTag(); t.putLong("total", all); send("buyall", t);
            });
            else if (sat) button(g, x + 108, y, w - 108, "Take the satellite back", mx, my, () -> act("satback"));
        }
        y += 17;
        int shown = 10;
        rows = Math.max(0, l.size() - shown);
        scroll = Math.min(scroll, rows);
        for (int i = scroll; i < l.size() && i < scroll + shown; i++, y += 14) {
            Line r = l.get(i);
            boolean ok = r.have >= r.need;
            g.pose().pushPose();
            g.pose().translate(x, y - 2, 0);
            g.pose().scale(0.75f, 0.75f, 1);
            g.renderItem(stack(r.icon), 0, 0);
            g.pose().popPose();
            Ui.line(g, font, Math.min(r.have, r.need) + "/" + r.need + " " + r.name, x + 15, y + 1, 128, ok ? GREEN : r.optional ? GREY : WHITE);
            boolean b = !r.button.isEmpty();
            Ui.line(g, font, ok ? "done" : r.optional && !b ? "optional. " + r.from : r.from, x + 146, y + 1, b ? w - 146 - 62 : w - 146, ok ? GREEN : GREY);
            if (!b) continue;
            if (r.sure.isEmpty()) button(g, x + w - 58, y - 1, 58, r.button, mx, my, r.run);
            else sure(g, x + w - 58, y - 1, 58, "buy " + i + r.name, r.button, r.sure, mx, my, r.run);
        }
        more(g, x, y0() + PY + PH - 12, l.size(), shown);
    }

    // 4
    private void assembly(GuiGraphics g, int x, int y, int mx, int my) {
        int w = PW - 8;
        String state = d.getString("state"), ship = d.getString("shipState");
        int in = d.getInt("readyIn"), sin = d.getInt("shipReadyIn");
        boolean has = d.getBoolean("has");
        if (!has) { words(g, "Nothing to build yet: the parts come first. A Cricket takes 20 seconds, a Heron about 7 minutes; both are put together for free. The big stack costs money, and the price is shown before you pay.", x, y + 2, w, 6, TEXT); return; }
        g.drawString(font, (big() ? "Anvil" : type.equals(Kits.HERON) ? "Heron" : "Cricket") + ": " + word(state, in), x, y + 2, WHITE, false);
        y += 14;
        if (big()) { g.drawString(font, "Argosy: " + shipWord(d.getBoolean("shipOrbit")), x, y, WHITE, false); y += 12; }
        if (type.equals(Kits.HERON)) y = words(g, "The booster lands and flies again after a service. The upper stage is used up on every flight and is built anew (2 minutes, free).", x, y, w, 3, TEXT) + 2;
        if (d.getBoolean("crewOn") && !d.getString("look").isEmpty()) y = words(g, d.getString("look"), x, y, w, 2, d.getInt("caps") >= d.getInt("capsNeed") ? GREEN : GREY) + 2;
        long aDue = d.getLong("boosterDue"), sDue = d.getLong("shipDue");
        if (big() && aDue + sDue > 0) y = words(g, "Assembly: " + (aDue > 0 ? "Anvil " + money(aDue) : "") + (aDue > 0 && sDue > 0 ? ", " : "") + (sDue > 0 ? "Argosy " + money(sDue) : "") + ". Paid when you press Build.", x, y, w, 2, GOLD) + 2;
        if (running()) return;
        boolean service = state.equals("NEEDS_SERVICE") && in == 0 || d.getBoolean("shipHas") && ship.equals("NEEDS_SERVICE") && sin == 0;
        boolean build = d.getInt("step") == 4 && d.getString("nextAct").equals("build");
        long cost = d.getLong("buildCost");
        y += 4;
        if (build) {
            Runnable go = () -> { CompoundTag t = new CompoundTag(); t.putLong("total", cost); send("build", t); };
            if (big() && cost > 0) sure(g, x, y, 150, "build", "Build: " + money(cost), "Pay " + money(cost) + "?", mx, my, go);
            else button(g, x, y, 150, "Build (free)", mx, my, go);
            y += 17;
        }
        if (service) { button(g, x, y, 150, "Start service", mx, my, () -> act("service")); y += 17; }
        if (d.getBoolean("damaged")) { button(g, x, y, 150, "Repair tower", mx, my, () -> act("repair")); y += 17; }
        int by = y0() + PY + PH - 30;
        boolean ask = armed.equals("apart");
        if (big()) {
            if (ask) words(g, d.getString("apartText"), x, by - 22, w, 3, GOLD);
            sure(g, x, by + 12, 150, "apart", "Take apart", "Sure? Take apart", mx, my, () -> { CompoundTag t = new CompoundTag(); t.putInt("take", d.getInt("take")); send("dismantle", t); });
        } else if (!state.equals("NEEDS_SERVICE")) {
            if (ask) words(g, d.getLong("boughtValue") > 0 ? "Your own parts come back. Atlas parts worth " + money(d.getLong("boughtValue")) + " are lost." : "Your own parts come back to you.", x, by - 12, w, 2, GOLD);
            sure(g, x, by + 12, 150, "apart", "Take apart", "Sure? Take apart", mx, my, () -> act("dismantle"));
        }
    }

    // 5
    private void propellant(GuiGraphics g, int x, int y, int mx, int my) {
        int w = PW - 8;
        y = words(g, "Every flight burns this. Bedrock Builders sells it (Market tablet): carry it here and load it.", x, y + 2, w, 2, TEXT) + 4;
        for (Tag t : d.getList("kit", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) t;
            if (!r.getString("s").equals("prop")) continue;
            int have = r.getInt("have"), need = r.getInt("need");
            g.renderItem(stack(r.getString("id")), x, y - 4);
            Ui.line(g, font, Math.min(have, need) + " of " + need + " " + stack(r.getString("id")).getHoverName().getString(), x + 20, y, 150, have >= need ? GREEN : WHITE);
            g.drawString(font, have >= need ? "loaded" : "you carry " + r.getInt("carry"), x + 176, y, have >= need ? GREEN : GREY, false);
            y += 18;
        }
        if (!d.getBoolean("has") || running()) return;
        button(g, x, y + 4, 90, "Load", mx, my, () -> act("load"));
        button(g, x + 94, y + 4, 110, "Take it out again", mx, my, () -> act("unload"));
    }

    // 6
    private void launch(GuiGraphics g, int x, int y, int mx, int my) {
        int w = PW - 8, bottom = y0() + PY + PH;
        boolean has = d.getBoolean("has"), ready = has && d.getString("nextAct").equals("go");
        // who goes along
        if (d.getBoolean("crewOn")) {
            ListTag seats = d.getList("seats", Tag.TAG_STRING), near = d.getList("near", Tag.TAG_COMPOUND);
            boolean cabin = d.getInt("caps") >= d.getInt("capsNeed"), seated = d.getBoolean("seated");
            if (!cabin) y = words(g, "Nobody can ride along: " + d.getString("look"), x, y + 2, w - 84, 2, GREY) + 3;
            else {
                StringBuilder who = new StringBuilder("Seats " + seats.size() + " of " + d.getInt("seatMax"));
                for (int i = 0; i < seats.size(); i++) who.append(i == 0 ? ": " : ", ").append(seats.getString(i));
                Ui.line(g, font, who.toString(), x, y + 2, w - 84, WHITE);
                if (!running()) button(g, x + w - 78, y - 1, 78, seated ? "Leave seat" : "Board", mx, my, () -> act("crew_board"));
                y += 14;
                if (!running() && seats.size() < d.getInt("seatMax")) {
                    if (near.isEmpty()) { g.drawString(font, "Invite crew: nobody else is near the mount.", x, y + 1, GREY, false); y += 13; }
                    int bx = x;
                    for (int i = 0; i < Math.min(3, near.size()); i++) {
                        CompoundTag q = near.getCompound(i);
                        String s = (q.getBoolean("asked") ? "Asked: " : "Invite ") + font.plainSubstrByWidth(q.getString("name"), 60);
                        button(g, bx, y, 98, s, mx, my, () -> { CompoundTag t = new CompoundTag(); t.putUUID("who", q.getUUID("who")); send("crew_invite", t); });
                        bx += 102;
                    }
                    if (!near.isEmpty()) y += 16;
                }
            }
        }
        // the pad's own words
        List<String> text = new ArrayList<>();
        String poll = d.getString("poll");
        if (has && !running()) text.add(poll.isEmpty() ? "All stations are go." : "Hold: " + poll);
        for (Tag t : d.getList("lines", Tag.TAG_STRING)) if (!t.getAsString().equals(poll)) text.add(t.getAsString());
        if (!has) text.add("The rocket comes first: follow the steps on the left.");
        List<net.minecraft.util.FormattedCharSequence> out = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        for (String s : text) for (var l : font.split(Component.literal(s), w)) {
            out.add(l);
            colours.add(s.startsWith("Hold:") || s.startsWith("Warning") ? ORANGE : s.startsWith("All stations") ? GREEN : TEXT);
        }
        int fit = Math.max(1, (bottom - 18 - y - 10) / 10);
        textRows = Math.max(0, out.size() - fit);
        textScroll = Math.max(0, Math.min(textScroll, textRows));
        y += 2;
        for (int i = textScroll; i < out.size() && i < textScroll + fit; i++, y += 10) g.drawString(font, out.get(i), x, y, colours.get(i), false);
        if (textRows > 0) g.drawString(font, textScroll < textRows ? "Turn the wheel for the rest" : "That is all", x, y, GOLD, false);
        // buttons
        int by = bottom - 16;
        if (running()) {
            if (d.getBoolean("counting")) button(g, x, by, 90, "ABORT", mx, my, () -> act("abort"));
            return;
        }
        if (!has) return;
        if (big() && d.getBoolean("shipOrbit")) { sure(g, x + 100, by, 120, "return", "Bring ship home", "Sure? Come home", mx, my, () -> act("return")); return; }
        if (d.getBoolean("built")) button(g, x, by, 90, d.getBoolean("fired") ? "Static fire again" : "Static fire", mx, my, () -> act("test"));
        String go = type.equals(Kits.CRICKET) ? "HOP" : "LAUNCH";
        if (ready) sure(g, x + w - 92, by, 92, "go", go, "Sure? Go", mx, my, () -> act("go"));
        else {
            g.fill(x + w - 92, by, x + w, by + Ui.H, 0xFF20262E);
            g.drawString(font, go, x + w - 46 - font.width(go) / 2, by + 3, 0xFF6A7480, false);
        }
    }

    private static String clock(int ticks) { int s = (ticks + 19) / 20; return s / 60 + ":" + String.format("%02d", s % 60); }

    /** For the test client: presses the button or step whose words contain this text. */
    public boolean press(String text) {
        for (Btn b : new ArrayList<>(buttons)) if (b.label.contains(text)) { b.run.run(); return true; }
        for (Tall b : new ArrayList<>(tall)) if (b.label.contains(text)) { b.run.run(); return true; }
        return false;
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0)
            for (Btn b : new ArrayList<>(buttons))
                if (Ui.over(mx / shrink(), my / shrink(), b.x, b.y, b.w)) {
                    if (minecraft != null) minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
                    b.run.run();
                    return true;
                }
        if (button == 0) for (Tall b : new ArrayList<>(tall)) {
            double x = mx / shrink(), y = my / shrink();
            if (x >= b.x && x < b.x + b.w && y >= b.y && y < b.y + b.h) { b.run.run(); return true; }
        }
        armed = "";
        return super.mouseClicked(mx, my, button);
    }
    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (textRows > 0) textScroll = Math.max(0, Math.min(textRows, textScroll - (int) Math.signum(dy)));
        else scroll = Math.max(0, Math.min(rows, scroll - (int) Math.signum(dy)));
        return true;
    }
}
