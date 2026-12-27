/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.machine;

import net.indcomplex.machine.*;
import net.indcomplex.pharma.Meds;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Vector2i;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static net.indcomplex.machine.MachineMenu.*;

/** Machine GUI: pick a part from the list, load stock, press Start. */
public class MachineScreen extends AbstractContainerScreen<MachineMenu> {
    private static final int LIST_X = 6, LIST_Y = 18, LIST_W = 126, ROW_H = 20, ROWS = 5;
    private static final int SEARCH_Y = 121, BTN_X = 140, BTN_W = 110, BTN_Y = 107, AUTO_Y = 122, BTN_H = 13;
    /** Status strip: the full width of the panel, two lines, between the list and the inventory. */
    private static final int STATUS_X = 6, STATUS_Y = 138, STATUS_W = GUI_W - 12;

    /** One line of the list. job != null: a part made here; away != null: made on other equipment; both null: the "Made elsewhere" heading. */
    private record Entry(Job job, int index, Item away, String where) {}

    private int scroll;
    private Button startBtn, repeatBtn;
    private EditBox search;
    private String query = "";
    private List<Entry> entries;

    final ContractsPanel contracts;   // "Contracts (N)"

    public MachineScreen(MachineMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        contracts = new ContractsPanel(menu.pos, this::pickPart);
        imageWidth = GUI_W; imageHeight = GUI_H;
    }

    private boolean lab() { return menu.type == MachineType.QUALITY_LAB; }

    @Override
    protected void init() {
        super.init();
        entries = null;
        if (!lab()) contracts.place(leftPos + GUI_W - 3, topPos + 1, 12, leftPos + 4, topPos + 15, GUI_W - 8, GUI_H - 19);
        // the Repeat button is as wide as its longest text; Start takes the rest of the row
        int repeatW = Math.max(font.width("Repeat: on"), font.width("Repeat: off")) + 8, startW = BTN_W - repeatW - 2;
        startBtn = addRenderableWidget(Button.builder(Component.literal("Start"), b -> click(0)).bounds(leftPos + BTN_X, topPos + BTN_Y, startW, BTN_H).build());
        repeatBtn = addRenderableWidget(Button.builder(Component.literal("Repeat: off"), b -> click(1)).bounds(leftPos + BTN_X + startW + 2, topPos + BTN_Y, repeatW, BTN_H).build());
        if (!lab()) {
            addRenderableWidget(Button.builder(Component.literal("Automate"), b -> net.indcomplex.client.shop.ShopScreen.openAutomate(menu.pos.getX(), menu.pos.getY(), menu.pos.getZ())).bounds(leftPos + BTN_X, topPos + AUTO_Y, BTN_W, BTN_H).build());
            search = addRenderableWidget(new EditBox(font, leftPos + LIST_X, topPos + SEARCH_Y, LIST_W, 13, Component.literal("Search parts")));
            search.setMaxLength(40);
            search.setHint(Component.literal("Search parts...").withStyle(ChatFormatting.DARK_GRAY));
            search.setValue(query);
            search.setResponder(s -> { query = s; entries = null; scroll = 0; });
        }
    }

    // ---------- the list ----------
    private boolean matches(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        for (String w : query.toLowerCase(Locale.ROOT).trim().split("\\s+")) if (!n.contains(w)) return false;
        return true;
    }

    /** Items that used to be made on this machine and now need other equipment. */
    private List<Item> movedAway() {
        List<String> ids = new ArrayList<>();
        if (menu.type.kind == MachineType.Kind.ASSEMBLY) ids.addAll(SpecialJobs.LEFT_BAY);
        else if (menu.type == MachineType.INJECTION_MOLDER) { ids.addAll(Meds.LEGAL); ids.add("sealed_med_batch"); }
        List<Item> made = MakesIndex.itemsFor(menu.type), out = new ArrayList<>();
        for (String id : ids) {
            Item it = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(net.indcomplex.IndComplex.MODID, id));
            if (it != Items.AIR && !made.contains(it)) out.add(it);
        }
        if (menu.type == MachineType.INJECTION_MOLDER) out.sort(Comparator.comparing(i -> new ItemStack(i).getHoverName().getString()));
        return out;
    }

    private List<Entry> entries() {
        if (entries != null) return entries;
        List<Entry> out = new ArrayList<>();
        List<Job> jobs = Jobs.forMachine(menu.type);   // the server selects by the index in THIS list, filtered or not
        for (int i = 0; i < jobs.size(); i++)
            if (matches(jobs.get(i).result().getHoverName().getString())) out.add(new Entry(jobs.get(i), i, null, null));
        boolean head = false;
        for (Item it : movedAway()) {
            String where = MakesIndex.whereMade(it, 1);
            if (where.isEmpty() || !matches(new ItemStack(it).getHoverName().getString())) continue;
            if (!head) { out.add(new Entry(null, -1, null, null)); head = true; }
            out.add(new Entry(null, -1, it, where));
        }
        return entries = out;
    }

    private void click(int id) {
        if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    /** A contract line was clicked: the same selection as a click in the list (starts nothing), and the list shows it. */
    private void pickPart(Item part) {
        List<Job> jobs = Jobs.forMachine(menu.type);
        for (int i = 0; i < jobs.size(); i++) {
            if (jobs.get(i).output().get() != part || !net.indcomplex.machine.brand.Sizing.fits(menu.type, jobs.get(i))) continue;
            if (search != null) search.setValue("");
            entries = null;
            for (int k = 0; k < entries().size(); k++)
                if (entries().get(k).index() == i) scroll = Math.max(0, Math.min(Math.max(0, entries().size() - ROWS), k - ROWS / 2));
            click(100 + i);
            return;
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (!lab()) contracts.tick();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        if (testPointer != null) { mx = testPointer[0]; my = testPointer[1]; }
        startBtn.setMessage(Component.literal(menu.running() ? "Stop" : "Start"));
        repeatBtn.setMessage(Component.literal(menu.repeat() ? "Repeat: on" : "Repeat: off"));
        super.render(g, mx, my, pt);
        contracts.render(g, font, mx, my);
        if (contracts.open()) return;
        renderTooltip(g, mx, my);
        Component need = needAt(mx, my);
        if (need != null) g.renderTooltip(font, need, mx, my);
        int i = hoveredRow(mx, my);
        if (i >= 0) {
            Entry e = entries().get(i);
            if (e.job() != null) listTooltip(g, jobTooltip(e.job()), mx, my);
            else if (e.away() != null) listTooltip(g, List.of(new ItemStack(e.away()).getHoverName().copy().withStyle(ChatFormatting.WHITE),
                    Component.literal("Made on: " + e.where()).withStyle(ChatFormatting.GOLD),
                    Component.literal("This machine cannot make it.").withStyle(ChatFormatting.GRAY)), mx, my);
        }
    }

    /** A list tooltip goes left of the panel, wrapped to the room there; only on a narrow window it goes over the right column. */
    private void listTooltip(GuiGraphics g, List<Component> text, int mx, int my) {
        int room = leftPos - 14, wrap = room >= 96 ? Math.min(room, 220) : GUI_W - LIST_X - LIST_W - 16;
        List<FormattedCharSequence> lines = wrapped(text, wrap);
        if (lines.size() * 10 + 12 > height) lines = wrapped(text, 220);
        ClientTooltipPositioner pos = (sw, sh, x, y, tw, th) -> {
            int tx = leftPos - tw - 8;
            if (tx < 4) tx = Math.max(4, Math.min(sw - tw - 4, leftPos + LIST_X + LIST_W + 8));
            return new Vector2i(tx, Math.max(4, Math.min(y - 12, sh - th - 6)));
        };
        g.renderTooltip(font, lines, pos, mx, my);
    }
    private List<FormattedCharSequence> wrapped(List<Component> text, int w) {
        List<FormattedCharSequence> out = new ArrayList<>();
        for (Component c : text) out.addAll(font.split(c, w));
        return out;
    }

    private List<Component> jobTooltip(Job j) {
        List<Component> t = new ArrayList<>();
        t.add(j.result().getHoverName().copy().append(j.outCount() > 1 ? " x" + j.outCount() : "").withStyle(ChatFormatting.WHITE));
        int repNeed = net.indcomplex.economy.JobGate.repFor(j.output().get());
        if (repNeed > 0) t.add(Component.literal("Reputation needed: " + repNeed + " (" + net.indcomplex.economy.JobGate.tierName(repNeed) + "+), you have " + menu.playerRep())
                .withStyle(repNeed > menu.playerRep() ? ChatFormatting.RED : ChatFormatting.GREEN));
        t.add(Component.literal("Part size: " + net.indcomplex.machine.brand.Sizing.of(j).tag + " (" + net.indcomplex.machine.brand.Sizing.of(j).word + ")").withStyle(ChatFormatting.GRAY));
        String big = net.indcomplex.machine.brand.Sizing.why(menu.type, j);
        if (big != null) t.add(Component.literal(big).withStyle(ChatFormatting.RED));
        t.add(Component.literal("Needs:").withStyle(ChatFormatting.GRAY));
        for (Job.Input in : j.inputs()) {
            ItemStack[] items = in.ingredient().getItems();
            String name = items.length > 0 ? items[0].getHoverName().getString() : "?";
            t.add(Component.literal("  " + in.count() + " x " + name).withStyle(ChatFormatting.GRAY));
        }
        t.add(Component.literal("Insert: " + switch (j.insertLevel()) { case 0 -> "none"; case 1 -> "carbide or better"; case 2 -> "ceramic or better"; default -> "CBN"; })
                .withStyle(ChatFormatting.DARK_GRAY));
        t.add(Component.literal(String.format("Cycle: %.0f s (before upgrades)", j.ticks() / 20f / menu.type.speed)).withStyle(ChatFormatting.DARK_GRAY));
        return t;
    }

    /** Index into entries() under the mouse, or -1. */
    private int hoveredRow(int mx, int my) {
        if (lab()) return -1;
        int x = mx - leftPos - LIST_X, y = my - topPos - LIST_Y;
        if (x < 0 || x >= LIST_W || y < 0 || y >= ROWS * ROW_H) return -1;
        int i = y / ROW_H + scroll;
        return i < entries().size() ? i : -1;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (contracts.click(font, mx, my)) return true;
        if (search != null) {
            if (search.isMouseOver(mx, my)) { if (button == 1) search.setValue(""); setFocused(search); if (button == 0) search.mouseClicked(mx, my, button); return true; }
            if (getFocused() == search) setFocused(null);
        }
        int i = hoveredRow((int) mx, (int) my);
        if (i >= 0) {
            Entry e = entries().get(i);
            if (e.job() != null) click(100 + e.index());   // greyed rows never start anything
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) { return contracts.release() || super.mouseReleased(mx, my, button); }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (contracts.open()) { if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) contracts.close(); return true; }
        if (search != null && search.isFocused() && key != org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {   // typing "e" must not close the screen
            search.keyPressed(key, scan, mods);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (lab()) return true;
        if (contracts.open()) { contracts.wheel(sy); return true; }
        int max = Math.max(0, entries().size() - ROWS);
        scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(sy)));
        return true;
    }

    // ---------- test scripts (the hidden test client has no mouse): autotest step "mscreen ..." ----------
    private int[] testPointer;

    /** "search TEXT", "row ITEM_ID" or "rown N" (rest the pointer on a list row), "slot N" (on a menu slot), "off". */
    public String test(String what) {
        String[] a = what.trim().split("\\s+", 2);
        String arg = a.length > 1 ? a[1] : "";
        List<Entry> l = entries();
        testPointer = null;
        switch (a[0]) {
            case "search" -> { if (search == null) return "no search field"; search.setValue(arg); return entries().size() + " lines"; }
            case "row", "rown" -> {
                int i = a[0].equals("rown") ? Integer.parseInt(arg) : 0;
                if (a[0].equals("row")) while (i < l.size()) {
                    Entry e = l.get(i);
                    Item it = e.job() != null ? e.job().output().get() : e.away();
                    if (it != null && BuiltInRegistries.ITEM.getKey(it).getPath().equals(arg)) break;
                    i++;
                }
                if (i >= l.size()) return "not listed: " + arg;
                scroll = Math.max(0, Math.min(Math.max(0, l.size() - ROWS), i - ROWS / 2));
                testPointer = new int[]{leftPos + LIST_X + LIST_W / 2, topPos + LIST_Y + (i - scroll) * ROW_H + ROW_H / 2};
                return "line " + i + " of " + l.size();
            }
            case "slot" -> { Slot sl = menu.slots.get(Integer.parseInt(arg)); testPointer = new int[]{leftPos + sl.x + 8, topPos + sl.y + 8}; return "slot " + arg; }
            case "qmove" -> { int n = Integer.parseInt(arg); Slot sl = menu.slots.get(n); slotClicked(sl, n, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE); return "qmove " + arg; }   // the click a shift-click sends
            case "contracts" -> { return contracts.test(font, "open"); }
            case "pick" -> { return contracts.test(font, what.trim()); }
            case "off" -> { return "off"; }
            default -> { return "unknown: " + what; }
        }
    }

    /** The text, cut with ".." if it is wider than w. */
    private String fit(String s, int w) { return font.width(s) <= w ? s : font.plainSubstrByWidth(s, w - font.width("..")) + ".."; }

    @Override
    protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF2B2F36);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, 0xFF3A4049);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + 13, 0xFF22262C);
        // job list panel
        g.fill(x + LIST_X - 1, y + LIST_Y - 1, x + LIST_X + LIST_W + 1, y + LIST_Y + ROWS * ROW_H + 1, 0xFF1B1E23);
        if (lab()) {
            int ty = y + LIST_Y + 4;
            for (String s : new String[]{"CMM Quality Lab", "", "Put machined parts in", "Stock and press Start.", "The probe measures them", "and stamps their grade:", "A = +30% at market", "B = normal price", "C = -25%", "Not inspected = -10%"}) {
                g.drawString(font, s, x + LIST_X + 4, ty, 0xFFD0D6DE, false); ty += 10;
            }
        } else drawList(g, mx, my);
        // slot backgrounds
        for (int i = 0; i < ProductionMachineBlockEntity.SLOTS + 36; i++) {
            Slot s = menu.slots.get(i);
            int color = i == ProductionMachineBlockEntity.INSERT ? 0xFF4A3F2A : (i >= ProductionMachineBlockEntity.UP0 && i < ProductionMachineBlockEntity.OUT0) ? 0xFF2A3F4A : 0xFF1F2328;
            g.fill(x + s.x - 1, y + s.y - 1, x + s.x + 17, y + s.y + 17, 0xFF15181C);
            g.fill(x + s.x, y + s.y, x + s.x + 16, y + s.y + 16, color);
        }
        // progress bar, on the label line between Stock and Parts (the stock grid fills the space below)
        int ax = x + 168, ay = y + 15;
        g.fill(ax, ay, ax + 18, ay + 6, 0xFF1B1E23);
        g.fill(ax, ay, ax + Math.round(18 * menu.progress()), ay + 6, menu.running() ? 0xFF4CC24C : 0xFF8A8A50);
        g.drawString(font, Math.round(menu.progress() * 100) + "%", ax + 21, ay - 1, 0xFFB0B8C0, false);
    }

    // ---------- 043 satellite station: the parts of the picked satellite, have / need, in the free rows under the list ----------
    private boolean sat() { return menu.type.kind == MachineType.Kind.SATELLITE; }
    private static final int NEED_W = 31, NEED_H = 15;
    private int needsY(int rows) { return topPos + LIST_Y + rows * ROW_H + 10; }
    private List<Job.Input> needs() {
        List<Job> jobs = Jobs.forMachine(menu.type);
        int sel = menu.selectedJob();
        return sat() && entries().size() <= 3 && sel >= 0 && sel < jobs.size() ? jobs.get(sel).inputs() : List.of();
    }
    private int have(Job.Input in) {
        int n = 0;
        for (int i = 0; i < ProductionMachineBlockEntity.SLOTS; i++) {
            Slot s = menu.slots.get(i);
            if (ProductionMachineBlockEntity.isStock(s.getSlotIndex()) && in.ingredient().test(s.getItem())) n += s.getItem().getCount();
        }
        return n;
    }
    private void drawNeeds(GuiGraphics g, int rows) {
        List<Job.Input> l = needs();
        if (l.isEmpty()) return;
        int x = leftPos + LIST_X + 1, y = needsY(rows);
        g.drawString(font, "Parts for the next one:", x + 2, y - 9, 0xFFB0B8C0, false);
        for (int i = 0; i < l.size(); i++) {
            Job.Input in = l.get(i);
            ItemStack[] it = in.ingredient().getItems();
            int cx = x + i % 4 * NEED_W, cy = y + i / 4 * NEED_H, have = have(in);
            if (it.length > 0) { g.pose().pushPose(); g.pose().translate(cx, cy, 0); g.pose().scale(0.8f, 0.8f, 0.8f); g.renderItem(it[0], 0, 0); g.pose().popPose(); }
            g.drawString(font, Math.min(have, in.count()) + "/" + in.count(), cx + 13, cy + 3, have >= in.count() ? 0xFF6CE06C : 0xFFFFB040, false);
        }
    }
    private Component needAt(int mx, int my) {
        List<Job.Input> l = needs();
        int cx = mx - leftPos - LIST_X - 1, cy = my - needsY(entries().size());
        int i = cx < 0 || cy < 0 || cx >= 4 * NEED_W ? -1 : cy / NEED_H * 4 + cx / NEED_W;
        if (i < 0 || i >= l.size() || l.get(i).ingredient().getItems().length == 0) return null;
        return Component.literal(l.get(i).count() + " x ").append(l.get(i).ingredient().getItems()[0].getHoverName()).append(", " + have(l.get(i)) + " loaded");
    }

    private void drawList(GuiGraphics g, int mx, int my) {
        int x = leftPos + LIST_X, y = topPos + LIST_Y;
        List<Entry> list = entries();
        int sel = menu.selectedJob(), hov = hoveredRow(mx, my);
        if (list.isEmpty()) g.drawString(font, "No part matches", x + 4, y + 6, 0xFF9AA4B0, false);
        for (int r = 0; r < ROWS && r + scroll < list.size(); r++) {
            int i = r + scroll, ry = y + r * ROW_H;
            Entry e = list.get(i);
            if (e.job() == null && e.away() == null) {   // heading
                g.fill(x, ry, x + LIST_W, ry + ROW_H - 1, 0xFF15181C);
                g.drawString(font, "Made elsewhere", x + (LIST_W - font.width("Made elsewhere")) / 2, ry + 6, 0xFFFFC060, false);
                continue;
            }
            Job j = e.job();
            int bg = j != null && e.index() == sel ? 0xFF35618F : i == hov ? 0xFF2E343C : (r % 2 == 0 ? 0xFF23272D : 0xFF262A31);
            g.fill(x, ry, x + LIST_W, ry + ROW_H - 1, bg);
            ItemStack stack = j != null ? j.result() : new ItemStack(e.away());
            g.renderItem(stack, x + 2, ry + 1);
            int nameCol, line2Col;
            String line2;
            if (j == null) {
                nameCol = 0xFF7A8490; line2Col = 0xFF6A727C;
                line2 = e.where();
            } else {
                int repNeed = net.indcomplex.economy.JobGate.repFor(j.output().get());
                boolean locked = repNeed > menu.playerRep();
                boolean tooBig = !net.indcomplex.machine.brand.Sizing.fits(menu.type, j);
                Job.Input in = j.inputs().get(0);
                ItemStack[] it = in.ingredient().getItems();
                line2 = locked ? "Needs " + repNeed + " rep" : tooBig ? "Too big: " + net.indcomplex.machine.brand.Sizing.of(j).tag + " part"
                        : in.count() + "x " + (it.length > 0 ? it[0].getHoverName().getString() : "?") + (j.inputs().size() > 1 ? " +" : "");
                nameCol = locked ? 0xFFFF6060 : 0xFFFFFFFF;
                line2Col = locked || tooBig ? 0xFFFF8080 : 0xFF9AA4B0;
            }
            if (j == null) { g.pose().pushPose(); g.pose().translate(0, 0, 200); g.fill(x + 2, ry + 1, x + 18, ry + 17, 0xA0262A31); g.pose().popPose(); }
            g.drawString(font, fit(stack.getHoverName().getString(), LIST_W - 25), x + 21, ry + 2, nameCol, false);
            g.drawString(font, fit(line2, LIST_W - 25), x + 21, ry + 11, line2Col, false);
        }
        if (sat()) drawNeeds(g, list.size());
        if (list.size() > ROWS) {
            int barH = ROWS * ROW_H, knob = Math.max(10, barH * ROWS / list.size());
            int ky = y + (barH - knob) * scroll / Math.max(1, list.size() - ROWS);
            g.fill(x + LIST_W - 2, ky, x + LIST_W, ky + knob, 0xFF8090A0);
        }
    }

    /** The two status lines: what the machine says (wrapped), then the power line if there is room. */
    private void drawStatus(GuiGraphics g) {
        ProductionMachineBlockEntity.Status st = menu.status();
        String text = st.text();
        int col = st == ProductionMachineBlockEntity.Status.WORKING ? 0xFF6CE06C : st == ProductionMachineBlockEntity.Status.IDLE ? 0xFFB0B8C0 : 0xFFFFB040;
        ItemStack moved = menu.movedItem();
        List<Job> jobs = Jobs.forMachine(menu.type);
        int sel = menu.selectedJob();
        if (!moved.isEmpty()) {   // the job this machine had now needs other equipment
            String at = net.indcomplex.satellite.Retired.is(moved) ? "Not made any more." : "Now made on: " + MakesIndex.whereMade(moved.getItem(), 1);
            text = st == ProductionMachineBlockEntity.Status.MOVED ? at : "Last one here. " + at;
            col = 0xFFFFB040;
        } else if (!lab() && sel >= 0 && sel < jobs.size()) {
            String why = net.indcomplex.machine.brand.Sizing.why(menu.type, jobs.get(sel));
            if (why != null) { text = why; col = 0xFFFF8080; }
        }
        // 043 crew: why the worker here waits
        if (menu.be != null && !menu.be.crewNote().isEmpty() && (st != ProductionMachineBlockEntity.Status.WORKING || menu.be.crewNote().startsWith("Your run")) && moved.isEmpty()) { text = (menu.be.crewNote().startsWith("Your run") ? "" : "Crew: ") + menu.be.crewNote(); col = 0xFFFFB040; }
        List<FormattedCharSequence> lines = font.split(Component.literal(text), STATUS_W);
        for (int i = 0; i < Math.min(2, lines.size()); i++) g.drawString(font, lines.get(i), STATUS_X, STATUS_Y + i * 9, col, false);
        if (lines.size() < 2 && menu.be != null)
            g.drawString(font, sat() ? menu.be.powered ? "Power on" : "It waits for a generator or town power" : menu.be.powered ? "Power on: +10% speed" : "No power: normal speed", STATUS_X, STATUS_Y + 9, menu.be.powered ? 0xFF7FD0FF : 0xFF7A8490, false);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font, fit(title.getString() + (menu.be != null && menu.be.indicated() > 0 ? menu.be.indicated() == 2 ? " - Indicated" : " - Indicated (crew)" : ""), GUI_W - 12 - contracts.width(font)), 6, 3, 0xFFFFFFFF, false);
        g.drawString(font, sat() ? "Parts" : "Stock", IN_X, IN_Y - 9, 0xFFB0B8C0, false);
        g.drawString(font, sat() ? "Done" : "Parts", OUT_X, OUT_Y - 9, 0xFFB0B8C0, false);
        g.drawString(font, "Insert", INSERT_X, INSERT_Y - 9, 0xFFB0B8C0, false);
        g.drawString(font, "Upgrades", UP_X, UP_Y - 9, 0xFFB0B8C0, false);
        drawStatus(g);
    }
}
