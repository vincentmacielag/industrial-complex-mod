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

    private static final int W = 424, H = 238, ROW = 13, VISIBLE = 10;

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
        if (d.getBoolean("has")) type = d.getString("type");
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
        Ui.button(g, font, x, y, w, label, false, mx, my);
        buttons.add(new Btn(x, y, w, label, run));
    }
    /** A button that needs a second click. */
    private void sure(GuiGraphics g, int x, int y, int w, String key, String label, String again, int mx, int my, Runnable run) {
        boolean on = armed.equals(key);
        Ui.button(g, font, x, y, w, on ? again : label, on, mx, my);
        buttons.add(new Btn(x, y, w, key, () -> { if (on) { armed = ""; run.run(); } else armed = key; }));
    }

    @Override public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        buttons.clear();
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
            int ly = y + H - 2 - Math.min(2, lines.size()) * 10;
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

    private void mount(GuiGraphics g, int x, int y, int mx, int my) {
        boolean has = d.getBoolean("has"), running = d.getBoolean("running");
        boolean big = d.getBoolean("big"), orbit = big && d.getBoolean("shipOrbit");
        String state = d.getString("state");
        // (the name is cut short rather than run into the type buttons or the status)
        if (!has) {
            Ui.line(g, font, "Launch Mount of " + d.getString("owner"), x + 8, y + 7, 140, 0xFFFFFFFF);
            Ui.button(g, font, x + 152, y + 4, 78, "Cricket (hop)", type.equals(Kits.CRICKET), mx, my);
            Ui.button(g, font, x + 232, y + 4, 82, "Heron (orbit)", type.equals(Kits.HERON), mx, my);
            Ui.button(g, font, x + 316, y + 4, 100, "Anvil + Argosy", type.equals(Big.ANVIL), mx, my);
            buttons.add(new Btn(x + 152, y + 4, 78, "cricket", () -> pick(Kits.CRICKET)));
            buttons.add(new Btn(x + 232, y + 4, 82, "heron", () -> pick(Kits.HERON)));
            buttons.add(new Btn(x + 316, y + 4, 100, "anvil", () -> pick(Big.ANVIL)));
        } else {
            int in = d.getInt("readyIn");
            String what = switch (state) {
                case "BUILDING" -> in > 0 ? "being built, " + clock(in) : "parts";
                case "READY" -> "ready";
                case "FLYING" -> "flying";
                default -> in > 0 ? "in service, " + clock(in) : "needs service";
            };
            String s = (type.equals(Kits.HERON) ? "Heron" : "Cricket") + ": " + what + "  |  flights " + d.getInt("flights")
                    + "  |  engines grade " + "ABC".charAt(d.getInt("grade"));
            if (big) {
                s = "Anvil: " + what + "  |  Argosy: " + shipWord(orbit);
            }
            Ui.line(g, font, "Launch Mount of " + d.getString("owner"), x + 8, y + 7, W - 24 - font.width(s), 0xFFFFFFFF);
            g.drawString(font, s, x + W - 8 - font.width(s), y + 7, 0xFF90C8FF, false);
        }

        // site pieces
        int ly = y + 21;
        ListTag pieces = d.getList("pieces", Tag.TAG_COMPOUND);
        for (int i = 0; i < pieces.size(); i++) {
            CompoundTag c = pieces.getCompound(i);
            boolean ok = c.getBoolean("ok");
            for (var l : font.split(Component.literal((ok ? "OK  " : "MISSING  ") + c.getString("text")), 232)) {
                g.drawString(font, l, x + 8, ly, ok ? 0xFF70E090 : 0xFFFF9060, false);
                ly += 10;
            }
        }

        // parts, propellant, service
        ly += 2;
        g.drawString(font, "Parts", x + 8, ly, 0xFF707890, false);
        g.drawString(font, "Order (Atlas)", x + 176, ly, 0xFF707890, false);
        ly += 12;
        int top = ly;
        ListTag kit = d.getList("kit", Tag.TAG_COMPOUND);
        int visible = Math.max(3, Math.min(VISIBLE, (y + 175 - top) / ROW));
        rows = Math.max(0, kit.size() - visible);
        scroll = Math.max(0, Math.min(scroll, rows));
        for (int i = scroll; i < kit.size() && i < scroll + visible; i++, ly += ROW) {
            CompoundTag r = kit.getCompound(i);
            String id = r.getString("id"), stage = r.getString("s");
            int have = r.getInt("have"), need = r.getInt("need");
            g.pose().pushPose();
            g.pose().translate(x + 8, ly - 2, 0);
            g.pose().scale(0.75f, 0.75f, 1);
            g.renderItem(stack(id), 0, 0);
            g.pose().popPose();
            String tag = stage.equals("ship") ? " (ship)" : stage.equals("repair") ? " (repair)" : stage.equals("upper") ? " (upper)" : stage.equals("service") ? " (service)" : stage.equals("prop") ? " (load)" : "";
            long price = r.getLong("price");
            Ui.line(g, font, Math.min(have, need) + "/" + need + " " + stack(id).getHoverName().getString() + tag, x + 23, ly + 1, price > 0 && have < need && !running ? 150 : 218,
                    have >= need ? 0xFF70E090 : 0xFFE0E4F0);
            if (price > 0 && have < need && !running) {
                long total = price * (need - have);
                String key = "order " + stage + " " + id;
                sure(g, x + 176, ly - 1, 66, key, money(total), "Buy?", mx, my, () -> {
                    CompoundTag t = new CompoundTag();
                    t.putString("id", id); t.putString("s", stage); t.putLong("total", total);
                    send("order", t);
                });
            }
        }
        if (rows > 0) g.drawString(font, "scroll for more (" + (scroll + 1) + "-" + (scroll + visible) + " of " + kit.size() + ")", x + 8, ly, 0xFF707890, false);

        // right side: countdown, poll board, landing chances
        int rx = x + 250, ry = y + 21;
        g.fill(rx - 4, ry - 2, x + W - 6, y + 184, 0xFF0E1622);
        List<String> text = new ArrayList<>();
        String poll = d.getString("poll");
        if (has && !running) text.add(poll.isEmpty() ? "Poll: all go." : "Hold: " + poll);
        // (the flight side's lines say the rest about a ship in orbit)
        if (orbit && !running && !d.getString("returnPoll").isEmpty() && !d.getString("returnPoll").equals(poll)) text.add("Hold: " + d.getString("returnPoll"));
        if (!has && type.equals(Big.ANVIL)) text.add("A stack: the Anvil booster and the Argosy ship. Carry the parts and press Deliver. Engines, turbopumps and regen nozzles can also be ordered from Atlas Aerospace (no item, no refund).");
        long aDue = d.getLong("boosterDue"), sDue = d.getLong("shipDue");
        if (big && aDue + sDue > 0) text.add("Assembly, paid at Build: " + (aDue > 0 ? "Anvil " + money(aDue) : "") + (aDue > 0 && sDue > 0 ? ", " : "")
                + (sDue > 0 ? "Argosy " + money(sDue) : "") + ".");
        if (big && !d.getString("siteHelp").isEmpty()) text.add(d.getString("siteHelp"));
        else if (!has && !type.equals(Big.ANVIL)) text.add(type.equals(Kits.HERON)
                ? "Carry the parts and press Deliver. Engines, fuel tanks and the fairing can also be ordered here from Atlas Aerospace (no item, no refund). Make the rest on your machines."
                : "Carry the parts and press Deliver. Atlas Aerospace sells no Cricket parts: make them on your machines (the Guide shows how for each one).");
        ListTag lines = d.getList("lines", Tag.TAG_STRING);
        for (int i = 0; i < lines.size(); i++)
            if (!lines.getString(i).equals(poll)) text.add(lines.getString(i));      // the hold reason is already on top
        List<net.minecraft.util.FormattedCharSequence> out = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        for (String s : text)
            for (var l : font.split(Component.literal(s), W - 262)) {
                out.add(l);
                colours.add(s.startsWith("Hold:") || s.startsWith("Warning") ? 0xFFFFB040 : 0xFFC8D0E0);
            }
        int fit = out.size() > 16 ? 15 : 16;
        textRows = Math.max(0, out.size() - fit);
        textScroll = Math.max(0, Math.min(textScroll, textRows));
        for (int i = textScroll; i < out.size() && i < textScroll + fit; i++, ry += 10)
            g.drawString(font, out.get(i), rx, ry, colours.get(i), false);
        if (textRows > 0) g.drawString(font, textScroll < textRows ? "vvv scroll here for more" : "^^^ scroll up", rx, ry, 0xFFFFD870, false);

        // buttons
        int by = y + 188;
        if (running) {
            if (d.getBoolean("counting")) button(g, x + 8, by, 90, "ABORT", mx, my, () -> act("abort"));
            return;
        }
        if (d.getBoolean("damaged") && !armed.equals("apart") && !armed.equals("build")) button(g, x + 82, by + 15, 90, "Repair tower", mx, my, () -> act("repair"));
        if (orbit && !(big && armed.equals("apart"))) sure(g, x + W - 128, by + 15, 120, "return", "BRING SHIP HOME", "Sure? Come home", mx, my, () -> act("return"));
        if (big) {
            bigButtons(g, x, by, mx, my, has, state, orbit);
            return;
        }
        int bx = x + 8;
        if (!state.equals("NEEDS_SERVICE")) {
            bx = next(g, bx, by, 52, "Deliver", mx, my, "deliver");
            if (state.equals("BUILDING") && d.getInt("readyIn") == 0) bx = next(g, bx, by, 40, "Build", mx, my, "build");
        } else if (d.getInt("readyIn") == 0) bx = next(g, bx, by, 52, "Service", mx, my, "service");
        if (!has) return;
        bx = next(g, bx, by, 90, "Load propellant", mx, my, "load");
        bx = next(g, bx, by, 50, "Unload", mx, my, "unload");
        bx = next(g, bx, by, 62, "Static fire", mx, my, "test");
        int by2 = by + 15;
        if (state.equals("READY")) {
            sure(g, x + W - 82, by, 74, "go", type.equals(Kits.HERON) ? "LAUNCH" : "HOP", "Sure? GO", mx, my, () -> act("go"));
        }
        if (!state.equals("NEEDS_SERVICE")) {
            String lost = d.getLong("boughtValue") > 0 ? "Atlas parts (" + money(d.getLong("boughtValue")) + ") are lost: sure?" : "Take it apart: sure?";
            sure(g, x + 8, by2, armed.equals("apart") ? 220 : 70, "apart", "Take apart", lost, mx, my, () -> act("dismantle"));
        }
        ListTag k = d.getList("kit", Tag.TAG_COMPOUND);
        for (int i = 0; i < k.size(); i++)
            if (k.getCompound(i).getString("s").equals("sat") && k.getCompound(i).getInt("have") > 0 && !armed.equals("apart")) {
                button(g, x + 82, by2, 108, "Take satellite back", mx, my, () -> act("satback"));
                break;
            }
    }

    private void bigButtons(GuiGraphics g, int x, int by, int mx, int my, boolean has, String state, boolean orbit) {
        boolean shipHas = d.getBoolean("shipHas");
        String ship = d.getString("shipState");
        boolean service = state.equals("NEEDS_SERVICE") && d.getInt("readyIn") == 0
                || shipHas && ship.equals("NEEDS_SERVICE") && d.getInt("shipReadyIn") == 0;
        boolean build = state.equals("BUILDING") && d.getInt("readyIn") == 0 && has
                || shipHas && ship.equals("BUILDING") && d.getInt("shipReadyIn") == 0;
        int bx = x + 8;
        bx = next(g, bx, by, 52, "Deliver", mx, my, "deliver");
        long cost = d.getLong("buildCost");
        if (build) {
            Runnable go = () -> { CompoundTag t = new CompoundTag(); t.putLong("total", cost); send("build", t); };
            if (cost > 0) sure(g, bx, by, 40, "build", "Build", "Pay?", mx, my, go);
            else button(g, bx, by, 40, "Build", mx, my, go);
            bx += 43;
            if (cost > 0 && armed.equals("build")) g.drawString(font, "Assembly costs " + money(cost) + ": click Pay", x + 82, by + 18, 0xFFFFD870, false);
        }
        if (service) bx = next(g, bx, by, 52, "Service", mx, my, "service");
        if (!has) return;
        bx = next(g, bx, by, 84, "Load propellant", mx, my, "load");
        bx = next(g, bx, by, 44, "Unload", mx, my, "unload");
        next(g, bx, by, 58, "Static fire", mx, my, "test");
        if (state.equals("READY") && ship.equals("READY") && shipHas && d.getBoolean("fired"))
            sure(g, x + W - 70, by, 62, "go", "LAUNCH", "Sure? GO", mx, my, () -> act("go"));
        sure(g, x + 8, by + 15, armed.equals("apart") ? W - 16 : 70, "apart", "Take apart", d.getString("apartText"), mx, my, () -> {
            CompoundTag t = new CompoundTag(); t.putInt("take", d.getInt("take")); send("dismantle", t);
        });
    }

    private String shipWord(boolean orbit) {
        if (!d.getBoolean("shipHas")) return "no parts yet";
        if (orbit) return "in orbit";
        int in = d.getInt("shipReadyIn");
        return switch (d.getString("shipState")) {
            case "BUILDING" -> in > 0 ? "being built, " + clock(in) : "parts";
            case "READY" -> "ready";
            case "FLYING" -> "flying";
            default -> in > 0 ? "in service, " + clock(in) : "needs service";
        };
    }

    private int next(GuiGraphics g, int bx, int by, int w, String label, int mx, int my, String act) {
        button(g, bx, by, w, label, mx, my, () -> act(act));
        return bx + w + 3;
    }
    private void pick(String t) { type = t; scroll = 0; textScroll = 0; act("open"); }
    private static String clock(int ticks) { int s = (ticks + 19) / 20; return s / 60 + ":" + String.format("%02d", s % 60); }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0)
            for (Btn b : new ArrayList<>(buttons))
                if (Ui.over(mx / shrink(), my / shrink(), b.x, b.y, b.w)) {
                    if (minecraft != null) minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
                    b.run.run();
                    return true;
                }
        armed = "";
        return super.mouseClicked(mx, my, button);
    }
    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (mx / shrink() >= (int) (width / shrink() - W) / 2 + 246) textScroll = Math.max(0, Math.min(textRows, textScroll - (int) Math.signum(dy)));
        else scroll = Math.max(0, Math.min(rows, scroll - (int) Math.signum(dy)));
        return true;
    }
}
