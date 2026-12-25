/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.movers;

import net.indcomplex.IndComplex;
import net.indcomplex.movers.MoversNet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

/** Hire movers: what goes, what stays and why, the price; the second tab is what is on the truck. */
public class MoversScreen extends net.indcomplex.client.news.FitScreen {
    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Setup {
        @SubscribeEvent static void setup(FMLClientSetupEvent e) {
            MoversNet.client = v -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc.screen instanceof MoversScreen m) m.take(v);
            };
        }
    }

    private static final int W = 360, H = 224, ROW = 11, LIST = 13;
    private final String at;
    private CompoundTag view = new CompoundTag();
    private final Set<String> off = new HashSet<>();
    private String to = "", msg = "Checking...";
    private boolean truck;
    private int left, top, scroll, age;

    private MoversScreen(String at) {
        super(Component.literal("Movers"));
        this.at = at;
    }

    /** kind = the claim's kind name, id = its number. */
    public static void open(String kind, int id) {
        MoversScreen m = new MoversScreen(kind + ":" + id);
        Minecraft.getInstance().setScreen(m);
        m.send("open", new CompoundTag());
    }

    private void send(String op, CompoundTag t) {
        t.putString("op", op);
        t.putString("at", at);
        t.putString("to", to);
        PacketDistributor.sendToServer(new MoversNet.Act(t));
    }

    private void take(CompoundTag v) {
        view = v;
        to = v.getString("to");
        if (!v.getString("msg").isEmpty()) msg = v.getString("msg");
        else if (msg.equals("Checking...") && !v.getBoolean("wait")) msg = "";
        rebuildWidgets();
    }

    private ListTag list() { return view.getList(truck ? "truck" : "rows", 10); }

    private Set<String> ticked() {
        Set<String> s = new LinkedHashSet<>();
        for (var t : view.getList("rows", 10)) {
            CompoundTag r = (CompoundTag) t;
            if (r.getString("stay").isEmpty() && !off.contains(r.getString("key"))) s.add(r.getString("key"));
        }
        return s;
    }

    @Override protected void init() {
        fit(W, H);
        left = (width - W) / 2;
        top = (height - H) / 2;
        int y = top + H - 22;
        addRenderableWidget(Button.builder(Component.literal(truck ? "< Move out" : "Truck (" + view.getList("truck", 10).size() + ")"), b -> { truck = !truck; scroll = 0; rebuildWidgets(); })
                .bounds(left + 6, y, 80, 16).build());
        if (truck) {
            net.indcomplex.client.MenuUi.why(addRenderableWidget(Button.builder(Component.literal("Deliver here"), b -> send("deliver", new CompoundTag())).bounds(left + W - 96, y, 90, 16).build()),
                    !view.getList("truck", 10).isEmpty(), "The truck is empty.");
            for (int i = 0; i < LIST && scroll + i < list().size(); i++) {
                int uid = ((CompoundTag) list().get(scroll + i)).getInt("uid");
                addRenderableWidget(Button.builder(Component.literal("Set down"), b -> { CompoundTag t = new CompoundTag(); t.putInt("uid", uid); send("setdown", t); })
                        .bounds(left + W - 58, top + 40 + i * ROW, 52, ROW).build());
            }
            return;
        }
        ListTag targets = view.getList("targets", 10);
        if (targets.size() > 1) for (int d = -1; d <= 1; d += 2) {
            int dir = d;
            addRenderableWidget(Button.builder(Component.literal(d < 0 ? "<" : ">"), x -> {
                int i = place();
                if (i < 0) return;
                to = ((CompoundTag) targets.get(Math.floorMod(i + dir, targets.size()))).getString("ref");
                send("open", new CompoundTag());
            }).bounds(left + W - (d < 0 ? 62 : 20), top + 22, 14, 12).build());
        }
        if (view.contains("job")) {
            addRenderableWidget(Button.builder(Component.literal("Cancel movers"), b -> { CompoundTag t = new CompoundTag(); t.putInt("id", view.getInt("job")); send("cancel", t); })
                    .bounds(left + W - 96, y, 90, 16).build());
            return;
        }
        Set<String> t = ticked();
        long fee = t.isEmpty() ? 0 : MoversNet.quote(view, t)[0];
        Button go = addRenderableWidget(Button.builder(Component.literal("Confirm"), b -> {
            CompoundTag n = new CompoundTag();
            ListTag keys = new ListTag();
            for (String k : ticked()) keys.add(StringTag.valueOf(k));
            n.put("ticked", keys);
            send("confirm", n);
        }).bounds(left + W - 76, y, 70, 16).build());
        net.indcomplex.client.MenuUi.why(go, !to.isEmpty() && !t.isEmpty() && view.getLong("bal") >= fee,
                to.isEmpty() ? "Choose where it goes." : t.isEmpty() ? "Tick what to move." : "You do not have enough money for the fee.");
    }

    /** which of the offered destinations is chosen, -1 = none */
    private int place() {
        ListTag targets = view.getList("targets", 10);
        for (int i = 0; i < targets.size(); i++) if (((CompoundTag) targets.get(i)).getString("ref").equals(to)) return i;
        return -1;
    }

    @Override public void tick() {
        if (++age % 40 == 0 && (view.getBoolean("wait") || view.contains("job"))) send("open", new CompoundTag());
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        scroll = Math.max(0, Math.min(Math.max(0, list().size() - LIST), scroll - (int) Math.signum(dy) * 3));
        rebuildWidgets();
        return true;
    }

    @Override protected boolean click(double mx, double my, int b) {
        int i = (int) Math.floor((my - top - 40) / ROW);
        if (!truck && !view.contains("job") && mx >= left + 6 && mx < left + W - 6 && i >= 0 && i < LIST && scroll + i < list().size()) {
            CompoundTag r = (CompoundTag) list().get(scroll + i);
            if (r.getString("stay").isEmpty()) {
                // linked things are ticked together
                boolean wasOff = off.contains(r.getString("key"));
                for (var t : list()) {
                    CompoundTag o = (CompoundTag) t;
                    if (o.getInt("group") != r.getInt("group")) continue;
                    if (wasOff) off.remove(o.getString("key")); else off.add(o.getString("key"));
                }
                rebuildWidgets();
                return true;
            }
        }
        return super.click(mx, my, b);
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0x88000000);
        g.fill(left - 1, top - 1, left + W + 1, top + H + 1, 0xFF3A4654);
        g.fill(left, top, left + W, top + H, 0xF0161B22);
        g.drawString(font, truck ? "MOVERS - ON THE TRUCK" : "HIRE MOVERS", left + 6, top + 6, 0xFFE8B84A, false);
        g.drawString(font, font.plainSubstrByWidth(view.getString("atName"), W / 2), left + W / 2, top + 6, 0xFF9AA6B2, false);
        if (!truck) {
            String target = "";
            for (var t : view.getList("targets", 10)) if (((CompoundTag) t).getString("ref").equals(to)) target = ((CompoundTag) t).getString("name");
            g.drawString(font, font.plainSubstrByWidth(to.isEmpty() ? "Movers only deliver into a lot or building, not open land." : "To: " + target, W - 76), left + 6, top + 24, 0xFFFFFFFF, false);
            int n = view.getList("targets", 10).size();
            if (n > 1 && place() >= 0) g.drawCenteredString(font, (place() + 1) + "/" + n, left + W - 34, top + 24, 0xFF9AA6B2);
        } else g.drawString(font, "Deliver here, or Set down one in front of you.", left + 6, top + 24, 0xFF9AA6B2, false);
        for (int i = 0; i < LIST && scroll + i < list().size(); i++) {
            CompoundTag r = (CompoundTag) list().get(scroll + i);
            int y = top + 42 + i * ROW;
            if (truck) g.drawString(font, font.plainSubstrByWidth(r.getString("label"), W - 70), left + 6, y, 0xFFFFFFFF, false);
            else if (r.getString("stay").isEmpty()) g.drawString(font, font.plainSubstrByWidth((off.contains(r.getString("key")) ? "[  ] " : "[x] ") + r.getString("label"), W - 12), left + 6, y, 0xFFFFFFFF, false);
            else g.drawString(font, font.plainSubstrByWidth("stays: " + r.getString("label") + " - " + r.getString("stay"), W - 12), left + 6, y, 0xFF7C8794, false);
        }
        if (!truck) {
            Set<String> t = ticked();
            String line = view.contains("job") ? "Movers arrive in " + view.getLong("due") + " s."
                    : t.isEmpty() ? "Nothing ticked." : "Price $" + String.format("%,d", MoversNet.quote(view, t)[0]) + ", truck in " + MoversNet.quote(view, t)[1] + " s";
            g.drawString(font, line, left + 92, top + H - 18, 0xFF7BD88F, false);
        }
        g.drawString(font, font.plainSubstrByWidth(msg, W - 12), left + 6, top + H - 36, 0xFFE8B84A, false);
        super.draw(g, mx, my, pt);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { }

    @Override public boolean isPauseScreen() { return false; }
}
