/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.construct;

import net.indcomplex.client.news.TabletApps;
import net.indcomplex.construct.BuildMenu;
import net.indcomplex.construct.Looks;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Tablet app "Builders": catalogue of buildings and walls by firm and tier, and the player's jobs with progress and upgrades. 440 x 250. */
class BuildersScreen extends net.indcomplex.client.news.FitScreen {
    private static final int W = 440, H = 250, TEXT = 0xFFE6EAF0, DIM = 0xFF8794A8, GREEN = 0xFF4ADE80, AMBER = 0xFFFBBF24, PANEL = 0xFF1B2230, BG = 0xFF111722;
    private static final int ROWS = 14, JOBS = 9, CARDS = 4, CARD = 46, RW = 274;
    private String tab;
    private int px, py, scroll, tier, firmIx, style, sinceAsk;
    private String piece = "", wall = "";
    private int lookIx;
    private int nations = 1;

    private int look(List<Integer> looks) {
        int i = Math.floorMod(lookIx, nations + looks.size());
        return i < nations ? 0 : looks.get(i - nations);
    }

    BuildersScreen(String tab) { super(Component.literal("Builders")); this.tab = tab; }

    void refresh() { rebuildWidgets(); }
    private static ListTag list(String k) { return ConstructClient.last.getList(k, Tag.TAG_COMPOUND); }
    private static CompoundTag find(String list, String id) { for (Tag t : list(list)) if (((CompoundTag) t).getString("id").equals(id)) return (CompoundTag) t; return null; }

    private String group = "", kindId = "", typed = "";
    private int pick = -1, body, bodyMax, equip;   // pick = the choice whose page is open, -1 = the cards; equip = step in packs()
    private boolean gens;
    private net.minecraft.client.gui.components.EditBox search;

    private record Row(String group, BuildMenu.Kind kind) {}
    /** One card: a building with one of its packages (set -1 = without). one = the only card of its building, so its page still offers the packages. */
    private record Card(int choice, int step, String name, long price, String line, boolean from) {}

    private static final String SHIPYARD_APP = "app:coastal_yard";
    private static final String MILBASE_APP = "app:milbase_build";

    private List<BuildMenu.Kind> kinds() {
        List<String> ids = new ArrayList<>();
        boolean hasChipFab = false;
        for (Tag t : list("pieces")) {
            String id = ((CompoundTag) t).getString("id");
            if ("chip_fab_shell".equals(id)) hasChipFab = true;
            ids.add(id);
        }
        // Filter out obsolete legacy duplicate chip factory when modern Chip Fab is present
        if (hasChipFab) ids.remove("estate_chip_factory");
        List<BuildMenu.Kind> raw = BuildMenu.kinds(ids);
        List<BuildMenu.Kind> out = new ArrayList<>();
        for (BuildMenu.Kind k : raw) {
            // Replace obsolete decorative-only dock shells with direct launcher to the real Coastal Shipyard & Naval Port
            if ("dock".equals(k.id())) {
                out.add(new BuildMenu.Kind("coastal_shipyard", "Coastal Shipyard & Naval Port", "Storage and yards",
                        "Real working modular Coastal Shipyard, Drydock, Manufacturing Wing, Naval Port & Control Facility on any owned coastline.",
                        "Replaces legacy decorative dock shells. Includes auto-installed equipment, coastal defenses & hired crew.",
                        "shipyard coastal drydock naval port harbor pier warship",
                        List.of(new BuildMenu.Choice(SHIPYARD_APP, "Modular Complex", false,
                                "Drydock basin, gantry crane, modular wings, auto-install pads, coastal defenses & hired crew.",
                                "", "Opens the Coastal Shipyard app."))));
                continue;
            }
            // Route modern Defense Industry plants cleanly into Military instead of generic workshops
            if ("estate_armor_plant".equals(k.id())) {
                out.add(new BuildMenu.Kind(k.id(), "Armor Plant", "Military",
                        "Dedicated armored vehicle manufacturing hall for Heavy Vehicle Line, tank hulls & composite armor.",
                        "Equipment can be auto-installed into designated pads via the Auto-Equip app.",
                        "armor tank ifv apc defense plant military vehicle", k.choices()));
                continue;
            }
            if ("estate_weapons_plant".equals(k.id())) {
                out.add(new BuildMenu.Kind(k.id(), "Weapons & Optics Plant", "Military",
                        "Precision defense manufacturing hall for Gun Barrel Line, Optics Clean Room & munitions.",
                        "Equipment can be auto-installed into designated pads via the Auto-Equip app.",
                        "weapons gun barrel optics missile defense plant military", k.choices()));
                continue;
            }
            out.add(k);
        }
        // Also surface Turnkey Military Base Complex right inside Military
        out.add(new BuildMenu.Kind("milbase_complex", "Military Base Complex", "Military",
                "Complete selectable-layout military base with air defense, shore batteries, barracks & command center.",
                "Customize buildings & defense add-ons before building.",
                "military base fort airdef compound coastal defense",
                List.of(new BuildMenu.Choice(MILBASE_APP, "Selectable Base", false,
                        "Complete base presets (Outpost, Air Defense, Coastal, Large) with defense add-ons.",
                        "", "Opens the Military Base Builder app."))));
        out.sort(java.util.Comparator.comparingInt(k -> BuildMenu.GROUPS.indexOf(k.group())));
        return out;
    }
    private List<Row> rows() {
        List<Row> out = new ArrayList<>();
        List<BuildMenu.Kind> all = kinds();
        if (!typed.isBlank()) { for (BuildMenu.Kind k : BuildMenu.search(all, typed)) out.add(new Row("", k)); return out; }
        for (String g : BuildMenu.GROUPS) {
            out.add(new Row(g, null));
            if (g.equals(group)) for (BuildMenu.Kind k : all) if (k.group().equals(g)) out.add(new Row(g, k));
        }
        return out;
    }
    private BuildMenu.Kind kind() { for (BuildMenu.Kind k : kinds()) if (k.id().equals(kindId)) return k; return null; }

    /** The packages of a building: {place in "eq", generators}. A package that is only generators has them always. */
    private static List<int[]> packs(CompoundTag sel) {
        List<int[]> out = new ArrayList<>();
        ListTag eq = sel.getList("eq", Tag.TAG_COMPOUND);
        for (int i = 0; i < eq.size(); i++) out.add(new int[]{i, eq.getCompound(i).getLong("list") > 0 ? 0 : 1});
        return out;
    }
    private static long packPrice(CompoundTag pk, boolean gens) {
        return pk.getLong("list") + pk.getLong("fee") + (gens ? pk.getLong("genList") + pk.getLong("genFee") : 0);
    }
    private static String counted(String lines) {
        java.util.Map<String, Integer> n = new java.util.LinkedHashMap<>();
        for (String l : lines.split("\n")) if (l.contains(" $")) n.merge(l.substring(0, l.lastIndexOf(" $")), 1, Integer::sum);
        StringBuilder b = new StringBuilder();
        n.forEach((k, v) -> b.append(b.isEmpty() ? "" : ", ").append(v > 1 ? v + " x " : "").append(k));
        return b.toString();
    }
    private static String packWords(CompoundTag pk, boolean gens) { return counted(pk.getString("items") + (gens ? pk.getString("genItems") : "")); }

    private List<Card> cards(BuildMenu.Kind k) {
        double mult = firstFirm(k);
        int all = 0;
        for (BuildMenu.Choice c : k.choices()) { CompoundTag p = find("pieces", c.piece()); all += p == null ? 1 : 1 + packs(p).size(); }
        List<Card> out = new ArrayList<>();
        for (int i = 0; i < k.choices().size(); i++) {
            BuildMenu.Choice c = k.choices().get(i);
            CompoundTag p = find("pieces", c.piece());
            if (p == null) { out.add(new Card(i, 0, c.name(), 0, c.included(), false)); continue; }
            List<int[]> packs = packs(p);
            long price = ConstructClient.price(p.getLongArray("base")[0], mult);
            String name = c.name(), also = c.buy().isEmpty() ? "" : "Still to buy: " + c.buy() + " ";
            if (packs.isEmpty() || all > 6) {
                out.add(new Card(i, 0, name + (c.equipped() ? (name.isEmpty() ? "Equipped" : ", equipped") : ""), price, c.equipped() ? also + "Comes with: " + c.included()
                        : !packs.isEmpty() ? "Machines can be ordered with it on the next page." : c.buy().isEmpty() ? c.included() : "Still to buy: " + c.buy(), tiers(p) > 1));
                continue;
            }
            CompoundTag one = p.getList("eq", Tag.TAG_COMPOUND).getCompound(packs.get(0)[0]);
            out.add(new Card(i, 0, name.isEmpty() ? "Empty building" : name + ", empty", price, also + (also.isEmpty() ? "Still to buy: " : "And: ") + packWords(one, packs.get(0)[1] == 1), tiers(p) > 1));
            for (int j = 0; j < packs.size(); j++) {
                CompoundTag pk = p.getList("eq", Tag.TAG_COMPOUND).getCompound(packs.get(j)[0]);
                boolean g = packs.get(j)[1] == 1;
                String with = pk.getString("label").equals("Equipment") ? "equipped" : pk.getString("label");
                out.add(new Card(i, j + 1, name.isEmpty() ? Character.toUpperCase(with.charAt(0)) + with.substring(1) : name + ", " + with, price + packPrice(pk, g), also + "Comes with: " + packWords(pk, g), tiers(p) > 1));
            }
        }
        return out;
    }
    private double firstFirm(BuildMenu.Kind k) {
        for (BuildMenu.Choice c : k.choices()) { CompoundTag p = find("pieces", c.piece()); if (p != null) { List<CompoundTag> f = firmsFor(p); return f.isEmpty() ? 1 : f.get(Math.floorMod(firmIx, f.size())).getDouble("mult"); } }
        return 1;
    }

    private void openKind(BuildMenu.Kind k) {
        kindId = k.id(); pick = -1; body = 0; tier = style = lookIx = equip = 0; gens = false;
        List<Card> l = cards(k);
        if (l.size() == 1) openCard(k, l.get(0)); else rebuildWidgets();
    }
    private void openCard(BuildMenu.Kind k, Card c) {
        String id = k.choices().get(c.choice()).piece();
        if (id.equals(BuildMenu.LAUNCH_APP)) { net.indcomplex.client.turnkey.launch.LaunchClient.open(); return; }
        if (id.equals(SHIPYARD_APP)) { net.indcomplex.client.turnkey.yard.CoastalYardClient.open(); return; }
        if (id.equals(MILBASE_APP)) { net.indcomplex.client.turnkey.milbase.MilBaseBuildClient.open(); return; }
        pick = c.choice(); equip = c.step(); piece = id; body = 0; tier = style = lookIx = 0; gens = false;
        rebuildWidgets();
    }

    private CompoundTag selected() {
        if (tab.equals("walls")) {
            CompoundTag c = find("walls", wall);
            if (c == null && !list("walls").isEmpty()) { c = list("walls").getCompound(0); wall = c.getString("id"); }
            return c;
        }
        return pick < 0 ? null : find("pieces", piece);
    }

    private List<CompoundTag> firmsFor(CompoundTag sel) {
        boolean fort = tab.equals("walls") || sel.getBoolean("fort");
        List<CompoundTag> out = new ArrayList<>();
        for (Tag t : list("firms")) if (((CompoundTag) t).getBoolean(fort ? "fort" : "fac")) out.add((CompoundTag) t);
        return out;
    }

    private int tiers(CompoundTag sel) { return sel.getList("tiers", Tag.TAG_STRING).size(); }

    private Button button(String label, int x, int y, int w, boolean active, Runnable run) {
        Button b = Button.builder(Component.literal(label), t -> run.run()).bounds(x, y, w, 16).build();
        b.active = active;
        return addRenderableWidget(b);
    }

    @Override protected void init() {
        fit(W, H);
        px = (width - W) / 2; py = (height - H) / 2;
        button("Home", px + W - 50, py + 4, 44, true, TabletApps::home);
        button("Buildings", px + 58, py + 4, 56, !tab.equals("build"), () -> { tab = "build"; scroll = tier = 0; pick = -1; rebuildWidgets(); });
        button("Walls", px + 116, py + 4, 40, !tab.equals("walls"), () -> { tab = "walls"; scroll = tier = 0; rebuildWidgets(); });
        button("My jobs", px + 158, py + 4, 48, !tab.equals("jobs"), () -> { tab = "jobs"; sure = -1; scroll = 0; rebuildWidgets(); });
        button("Shipyard", px + 210, py + 4, 54, true, net.indcomplex.client.turnkey.yard.CoastalYardClient::open);
        button("Mil Base", px + 266, py + 4, 52, true, net.indcomplex.client.turnkey.milbase.MilBaseBuildClient::open);
        if (net.indcomplex.core.Lanes.on("turnkey")) button("Auto-Equip", px + 320, py + 4, 66, true, () -> net.indcomplex.client.turnkey.install.EquipScreen.open(""));
        if (tab.equals("jobs")) { jobButtons(); return; }
        if (tab.equals("walls")) { wallButtons(); return; }
        boolean typing = search != null && search.isFocused();
        search = new net.minecraft.client.gui.components.EditBox(font, px + 7, py + 27, 144, 14, Component.literal("Search"));
        search.setHint(Component.literal("Search").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        search.setMaxLength(40); search.setValue(typed);
        search.setResponder(t -> { if (!t.equals(typed)) { typed = t; scroll = 0; } });
        addRenderableWidget(search);
        if (typing) setFocused(search);
        CompoundTag sel = selected();
        BuildMenu.Kind k = kind();
        if (sel == null || k == null || pick >= k.choices().size()) { pick = -1; return; }
        if (cards(k).size() > 1) button("All sizes", px + W - 62, py + 24, 56, true, () -> { pick = -1; rebuildWidgets(); });
        tier = Math.min(tier, tiers(sel) - 1);
        int x = px + 160, y = py + 52;
        if (tiers(sel) > 1) {
            for (int i = 0; i < tiers(sel); i++) { int t = i; button("Tier " + (i + 1), x + i * 52, y, 48, i != tier, () -> { tier = t; body = 0; rebuildWidgets(); }); }
            y += 18;
        }
        String id = sel.getString("id");
        ListTag styles = sel.getList("styles", Tag.TAG_STRING);
        List<Integer> looks = Looks.of(id);
        nations = Math.max(1, styles.size());
        if (BuildMenu.isLook(id)) {
            String full = sel.getString("label");
            button("Look: " + full.substring(full.indexOf(": ") + 2), x, y, 152, true, () -> { piece = id.substring(0, id.length() - 1) + (char) ('a' + (id.charAt(id.length() - 1) - 'a' + 1) % 4); rebuildWidgets(); });
            y += 18;
        } else if (!looks.isEmpty()) {
            button(look(looks) == 0 && styles.size() > 1 ? "Look: " + styleName(styles) : "Look: " + LookPictures.shortName(look(looks)), x, y, 152, true,
                    () -> { lookIx++; int i = Math.floorMod(lookIx, nations + looks.size()); style = i < nations ? i : 0; rebuildWidgets(); });
            y += 18;
        } else if (styles.size() > 1) { button("Look: " + styleName(styles), x, y, 152, true, () -> { style++; rebuildWidgets(); }); y += 18; }
        List<CompoundTag> firms = firmsFor(sel);
        if (firms.isEmpty()) return;
        CompoundTag firm = firms.get(Math.floorMod(firmIx, firms.size()));
        button("By " + firm.getString("name"), x, y, 152, firms.size() > 1, () -> { firmIx++; rebuildWidgets(); }).setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(firm.getString("blurb"))));
        y += 18;
        List<int[]> packs = packs(sel);
        if (!packs.isEmpty()) {
            CompoundTag pk = equipment(sel);
            button(pk == null ? "Equipment: none" : "+ " + pk.getString("label") + " " + ConstructClient.money(packPrice(pk, packs.get(equipStep(sel) - 1)[1] == 1)), x, y, 152, true, () -> { equip++; body = 0; rebuildWidgets(); });
            y += 18;
            if (pk != null && pk.getLong("genList") > 0 && pk.getLong("list") > 0) {
                button(equipGens(sel) ? "+ Generators " + ConstructClient.money(pk.getLong("genList") + pk.getLong("genFee")) : "Generators: none", x, y, 152, true, () -> { gens = !gens; body = 0; rebuildWidgets(); });
                y += 18;
            }
        }
        // 042 milbase: below (weapons and sentries for the spots of this piece, installed when it stands)
        var spots = net.indcomplex.client.milbase.Arms.spots(sel.getList("mounts", Tag.TAG_COMPOUND).getCompound(tier).getList("spots", Tag.TAG_COMPOUND));
        String armsFor = id + "/" + tier;
        if (!armsFor.equals(armsOf)) { arms.clear(); armsOf = armsFor; }
        if (!spots.isEmpty()) {
            long cost = arms.total();
            button(arms.isEmpty() ? "Weapons: none" : "+ " + arms.count("") + (arms.count("") == 1 ? " weapon " : " weapons ") + (cost < 0 ? "..." : ConstructClient.money(cost)), x, y, 152, true,
                    () -> minecraft.setScreen(new net.indcomplex.client.milbase.ArmsPick(this, arms, "", BuildMenu.title(k, k.choices().get(pick)), spots)))
                    .setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Choose mounted guns, rocket launchers and sentries. They are installed when the building stands. You can also add them later in the Base app.")));
            y += 18;
        }
        textTop = Math.max(y + 2, py + 142);
        button("Place the outline", px + W - 118, py + H - 24, 112, true, () -> place(sel, firm));
    }
    private int textTop;
    private String styleName(ListTag styles) { return nice(net.indcomplex.world.NationArt.shown(styles.getString(Math.floorMod(style, styles.size())))); }

    private void wallButtons() {
        CompoundTag sel = selected();
        if (sel == null) return;
        tier = Math.min(tier, tiers(sel) - 1);
        int rx = px + 160;
        for (int i = 0; i < tiers(sel); i++) { int t = i; button("Tier " + (i + 1), rx + i * 52, py + 56, 48, i != tier, () -> { tier = t; rebuildWidgets(); }); }
        List<CompoundTag> firms = firmsFor(sel);
        if (firms.isEmpty()) return;
        CompoundTag firm = firms.get(Math.floorMod(firmIx, firms.size()));
        button(firm.getString("name"), rx, py + 90, 230, firms.size() > 1, () -> { firmIx++; rebuildWidgets(); });
        button("Draw the wall", rx + 55, py + H - 30, 120, true, () -> place(sel, firm));
    }

    // 042 milbase: below
    private final net.indcomplex.client.milbase.Arms arms = new net.indcomplex.client.milbase.Arms();
    private String armsOf = "";

    private int equipStep(CompoundTag sel) { return Math.floorMod(equip, packs(sel).size() + 1); }
    private CompoundTag equipment(CompoundTag sel) { int k = equipStep(sel); return k == 0 ? null : sel.getList("eq", Tag.TAG_COMPOUND).getCompound(packs(sel).get(k - 1)[0]); }
    private boolean equipGens(CompoundTag sel) { int k = equipStep(sel); return k > 0 && (packs(sel).get(k - 1)[1] == 1 || gens && equipment(sel).getLong("genList") > 0); }

    private void place(CompoundTag sel, CompoundTag firm) {
        CompoundTag t = new CompoundTag();
        t.putString("firm", firm.getString("id")); t.putString("what", sel.getString("id")); t.putInt("tier", tier);
        long base = sel.getLongArray("base")[tier];
        double mult = firm.getDouble("mult");
        if (tab.equals("walls")) {
            t.putString("a", "wall");
            Ghost.wall(t, sel.getString("label"), sel.getIntArray("h")[tier], ConstructClient.price(base, mult), ConstructClient.price(ConstructClient.last.getLongArray("gatePrice")[tier], mult));
        } else {
            int styles = Math.max(1, sel.getList("styles", Tag.TAG_STRING).size()), s = Math.floorMod(style, styles);
            List<Integer> looks = Looks.of(sel.getString("id"));
            t.putString("a", "build"); t.putInt("style", looks.isEmpty() || look(looks) == 0 ? s : look(looks));
            int[] size = sel.getList("sizes", Tag.TAG_INT_ARRAY).getIntArray(tier * styles + s);
            CompoundTag pk = equipment(sel);
            if (pk != null) { t.putBoolean("equip", true); t.putString("set", pk.getString("set")); t.putBoolean("gens", equipGens(sel)); }
            arms.write(t);   // 042 milbase
            String name = BuildMenu.title(sel.getString("id"));
            Ghost.site(t, name == null ? sel.getString("label") : name, size[0], size[1], size[2], ConstructClient.price(base, mult) + (pk == null ? 0 : packPrice(pk, equipGens(sel))) + Math.max(0, arms.total()));
        }
        onClose();
    }

    private void jobButtons() {
        ListTag jobs = list("jobs");
        for (int i = 0; i < JOBS && i + scroll < jobs.size(); i++) {
            CompoundTag j = jobs.getCompound(i + scroll);
            int y = py + 30 + i * 22;
            String no = j.getString("noclean");
            Button clean = net.indcomplex.client.MenuUi.why(button("Clean up", px + 262, y + 2, 52, true, () -> act("clean", j.getInt("id"))), no.isEmpty(), no);
            if (no.isEmpty()) clean.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Clean up the ground, free. The crew takes away untouched ground and wild trees in the building, levels a strip around it, makes a slope to the land beyond, and puts a ceiling under a green roof. Your own blocks, paths and cellars stay. So do water, land that is not yours and land you only share.")));
            // 043 radarstation: Cancel takes the whole building away, so it asks once more
            boolean ask = j.contains("clears") && sure != j.getInt("id");
            if (!j.getBoolean("done")) button(j.contains("clears") && !ask ? "Clear it all" : "Cancel", px + 366, y + 2, 66, true, () -> {
                if (ask) { sure = j.getInt("id"); rebuildWidgets(); } else { sure = -1; act("cancel", j.getInt("id")); }
            });
            if (net.indcomplex.core.Lanes.on("turnkey")) net.indcomplex.client.MenuUi.why(button("Fit out", px + 316, y + 2, 48, true, () -> net.indcomplex.client.turnkey.install.EquipScreen.open("s" + j.getInt("id"))),
                    j.getBoolean("fit"), "No equipment can be ordered for this one here. Machines you buy yourself can be placed by hand.");
            if (j.getBoolean("done") && j.getLong("up") >= 0) button("Upgrade", px + 366, y + 2, 66, true, () -> act("upgrade", j.getInt("id")));
        }
    }
    private int sure = -1;
    private void act(String a, int id) { CompoundTag t = new CompoundTag(); t.putString("a", a); t.putInt("id", id); ConstructClient.send(t); }

    @Override public void tick() {
        if (!tab.equals("jobs") || ++sinceAsk < 40) return;
        sinceAsk = 0;
        for (Tag t : list("jobs")) if (!((CompoundTag) t).getBoolean("done") || ((CompoundTag) t).getString("noclean").startsWith("The crew is already")) { CompoundTag q = new CompoundTag(); q.putString("a", "open"); ConstructClient.send(q); return; }
    }

    @Override protected boolean click(double mx, double my, int button) {
        if (tab.equals("walls") && mx >= px + 6 && mx < px + 152 && my >= py + 28 && my < py + 28 + ROWS * 14) {
            int i = (int) ((my - py - 28) / 14);
            if (i < list("walls").size()) { wall = list("walls").getCompound(i).getString("id"); tier = 0; rebuildWidgets(); return true; }
        }
        if (tab.equals("build") && mx >= px + 6 && mx < px + 152 && my >= py + 45 && my < py + 45 + ROWS * 14) {
            int i = (int) ((my - py - 45) / 14) + scroll;
            List<Row> l = rows();
            setFocused(null);
            if (i < l.size()) {
                Row r = l.get(i);
                if (r.kind() != null) openKind(r.kind());
                else { group = r.group().equals(group) ? "" : r.group(); scroll = Math.max(0, Math.min(group.isEmpty() ? 0 : BuildMenu.GROUPS.indexOf(group), rows().size() - ROWS));   // all of the opened group in view
                }
                return true;
            }
        }
        BuildMenu.Kind k = tab.equals("build") && pick < 0 ? kind() : null;
        if (k != null && mx >= px + 160 && mx < px + 160 + RW - 4) {
            int i = (int) Math.floor((my - py - 62) / CARD);
            List<Card> l = cards(k);
            if (my >= py + 62 && i < CARDS && i + body < l.size()) { openCard(k, l.get(i + body)); return true; }
        }
        return super.click(mx, my, button);
    }

    @Override protected boolean wheel(double mx, double my, double dx, double dy) {
        int step = (int) Math.signum(dy);
        if (tab.equals("build") && mx >= px + 156) { body = Math.max(0, Math.min(body - step, bodyMax)); return true; }
        int max = tab.equals("jobs") ? list("jobs").size() - JOBS : tab.equals("walls") ? 0 : rows().size() - ROWS;
        int before = scroll;
        scroll = Math.max(0, Math.min(scroll - step, Math.max(0, max)));
        if (before != scroll && tab.equals("jobs")) rebuildWidgets();
        return true;
    }

    private static String nice(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : s.split("_")) if (!w.isEmpty()) b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' ');
        return b.toString().trim();
    }
    private void bar(GuiGraphics g, int total, int visible, int x, int y, int h) { bar(g, total, visible, scroll, x, y, h); }
    private void bar(GuiGraphics g, int total, int visible, int off, int x, int y, int h) {
        net.indcomplex.client.news.Scroll s = new net.indcomplex.client.news.Scroll();
        s.off = off; s.set(total, visible); s.bar(g, x, y, h);
    }
    private String cut(String s, int w) { return font.plainSubstrByWidth(s, w); }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderTransparentBackground(g);
        g.fill(px, py, px + W, py + H, BG); g.renderOutline(px, py, W, H, 0xFF2A3446);
        g.drawString(font, "Builders", px + 8, py + 8, TEXT, false);
        if (ConstructClient.last.isEmpty()) g.drawString(font, "Loading...", px + 162, py + 48, DIM, false);
        else if (tab.equals("jobs")) jobs(g);
        else if (tab.equals("walls")) walls(g);
        else buildings(g, mx, my);
        for (var wd : renderables) wd.render(g, mx, my, pt); /* not super.render: it blurs what is already drawn */
    }

    private void jobs(GuiGraphics g) {
        ListTag jobs = list("jobs");
        if (jobs.isEmpty()) { g.drawString(font, "Nothing ordered yet. Pick a building or a wall.", px + 12, py + 34, DIM, false); return; }
        for (int i = 0; i < JOBS && i + scroll < jobs.size(); i++) {
            CompoundTag j = jobs.getCompound(i + scroll);
            int y = py + 30 + i * 22;
            g.fill(px + 6, y, px + W - 6, y + 20, PANEL);
            g.drawString(font, cut(j.getString("label") + (j.getInt("tier") > 0 ? "  (tier " + (j.getInt("tier") + 1) + ")" : ""), 248), px + 10, y + 2, TEXT, false);
            g.drawString(font, "at " + j.getInt("x") + ", " + j.getInt("z"), px + 10, y + 11, DIM, false);
            if (!j.getBoolean("done")) {
                g.fill(px + 120, y + 12, px + 212, y + 18, 0xFF2A3446);
                g.fill(px + 120, y + 12, px + 120 + j.getInt("pct") * 92 / 100, y + 18, AMBER);
            } else {
                g.drawString(font, "Done", px + 120, y + 11, GREEN, false);
                if (j.getLong("up") >= 0) g.drawString(font, "Up " + ConstructClient.money(j.getLong("up")), px + 150, y + 11, DIM, false);
            }
        }
        bar(g, jobs.size(), JOBS, px + W - 5, py + 30, JOBS * 22 - 2);
        // 043 radarstation
        for (Tag t : jobs) if (t instanceof CompoundTag j && j.contains("clears") && j.getInt("id") == sure) {
            g.drawString(font, "This takes the whole building away. You get " + ConstructClient.money(j.getLong("clears")) + " back.", px + 8, py + H - 11, AMBER, false);
            return;
        }
        g.drawString(font, "Cancel: 90% back of the unbuilt part. Land claims held: " + ConstructClient.last.getInt("claims"), px + 8, py + H - 11, DIM, false);
    }

    private String cutDots(String t, int w) { return font.width(t) <= w ? t : font.plainSubstrByWidth(t, w - 8) + "..."; }

    private void buildings(GuiGraphics g, int mx, int my) {
        List<Row> l = rows();
        g.fill(px + 6, py + 43, px + 152, py + H - 6, PANEL);
        scroll = Math.max(0, Math.min(scroll, l.size() - ROWS));
        for (int i = 0; i < ROWS && i + scroll < l.size(); i++) {
            Row r = l.get(i + scroll);
            int y = py + 45 + i * 14;
            boolean on = r.kind() != null && r.kind().id().equals(kindId), over = mx >= px + 7 && mx < px + 151 && my >= y && my < y + 14;
            if (on || over) g.fill(px + 7, y, px + 151, y + 13, on ? 0xFF2B3A52 : 0xFF232D3F);
            if (r.kind() == null) g.drawString(font, (r.group().equals(group) ? "- " : "+ ") + r.group(), px + 10, y + 3, AMBER, false);
            else g.drawString(font, cutDots(r.kind().name(), typed.isBlank() ? 128 : 138), px + (typed.isBlank() ? 20 : 10), y + 3, on ? TEXT : 0xFFCBD5E1, false);
        }
        if (l.isEmpty()) g.drawString(font, "Nothing found.", px + 10, py + 48, DIM, false);
        bar(g, l.size(), ROWS, px + 153, py + 45, ROWS * 14);
        BuildMenu.Kind k = kind();
        int x = px + 160;
        if (k == null) {
            int y = py + 48;
            for (String s : new String[]{"Open a group on the left, or type what you look for.", "Pick a building to see its sizes, what comes with it and the price.", "You need your own land to build on."})
                { for (var line : font.split(Component.literal(s), RW)) { g.drawString(font, line, x, y, DIM, false); y += 11; } y += 5; }
            return;
        }
        CompoundTag sel = selected();
        if (sel == null) cardPage(g, k, x, mx, my); else page(g, k, k.choices().get(pick), sel, x);
    }

    private void cardPage(GuiGraphics g, BuildMenu.Kind k, int x, int mx, int my) {
        g.drawString(font, k.name(), x, py + 27, TEXT, false);
        int y = py + 39;
        for (var line : font.split(Component.literal(k.use()), RW)) { if (y > py + 50) break; g.drawString(font, line, x, y, DIM, false); y += 10; }
        List<Card> l = cards(k);
        bodyMax = Math.max(0, l.size() - CARDS); body = Math.min(body, bodyMax);
        for (int i = 0; i < CARDS && i + body < l.size(); i++) {
            Card c = l.get(i + body);
            y = py + 62 + i * CARD;
            String rawPiece = k.choices().get(c.choice()).piece();
            boolean app = rawPiece.equals(BuildMenu.LAUNCH_APP) || rawPiece.equals(SHIPYARD_APP) || rawPiece.equals(MILBASE_APP);
            String id = rawPiece.equals(BuildMenu.LAUNCH_APP) ? "launch_control" : rawPiece;
            g.fill(x, y, x + RW - 4, y + CARD - 3, mx >= x && mx < x + RW - 4 && my >= y && my < y + CARD - 3 ? 0xFF2B3A52 : PANEL);
            if (!app && LookPictures.has(id)) LookPictures.draw(g, id, 0, x + 3, y + 3, 49, 37);
            String price = app ? "open app >" : (c.from() ? "from " : "") + ConstructClient.money(c.price());
            g.drawString(font, price, x + RW - 8 - font.width(price), y + 3, GREEN, false);
            g.drawString(font, cutDots(c.name(), RW - 70 - font.width(price)), x + 57, y + 3, TEXT, false);
            CompoundTag p = app ? null : find("pieces", id);
            int[] size = app || p == null ? null : p.getList("sizes", Tag.TAG_INT_ARRAY).getIntArray(0);
            String appSub = rawPiece.equals(SHIPYARD_APP) ? "Opens Coastal Shipyard & Naval Port"
                    : rawPiece.equals(MILBASE_APP) ? "Opens Military Base Builder" : "Opens the Launch Site app";
            g.drawString(font, app ? appSub : size[0] + " x " + size[1] + " blocks", x + 57, y + 13, 0xFFCBD5E1, false);
            var lines = font.split(Component.literal(c.line()), RW - 66);
            for (int j = 0; j < 2 && j < lines.size(); j++) g.drawString(font, j == 1 && lines.size() > 2 ? net.minecraft.locale.Language.getInstance().getVisualOrder(net.minecraft.network.chat.FormattedText.of(cutDots(rest(c.line(), RW - 66), RW - 66))) : lines.get(j), x + 57, y + 23 + j * 9, DIM, false);
        }
        bar(g, l.size(), CARDS, body, px + W - 5, py + 62, CARDS * CARD - 3);
        y = py + 66 + Math.min(CARDS, l.size()) * CARD;
        if (!k.tell().isEmpty() && l.size() < CARDS) for (var line : font.split(Component.literal(k.tell()), RW)) { g.drawString(font, line, x, y, DIM, false); y += 10; }
    }
    /** what is left of a text after its first line of this width */
    private String rest(String t, int w) {
        String first = font.getSplitter().splitLines(t, w, net.minecraft.network.chat.Style.EMPTY).get(0).getString();
        return t.substring(Math.min(t.length(), first.length())).trim();
    }

    private void page(GuiGraphics g, BuildMenu.Kind k, BuildMenu.Choice c, CompoundTag sel, int x) {
        String id = sel.getString("id");
        g.drawString(font, cutDots(BuildMenu.title(k, c), cards(k).size() > 1 ? 212 : RW), x, py + 27, TEXT, false);
        int styles = Math.max(1, sel.getList("styles", Tag.TAG_STRING).size());
        int[] size = sel.getList("sizes", Tag.TAG_INT_ARRAY).getIntArray(tier * styles + Math.floorMod(style, styles));
        String grade = tiers(sel) > 1 ? sel.getList("tiers", Tag.TAG_STRING).getString(tier) + ", " : "";
        g.drawString(font, cutDots(grade + size[0] + " x " + size[1] + " blocks of your land, " + size[2] + " high", cards(k).size() > 1 && grade.isEmpty() ? 212 : RW), x, py + 40, 0xFFCBD5E1, false);
        List<Integer> looks = Looks.of(id);
        if (LookPictures.has(id)) LookPictures.draw(g, id, looks.isEmpty() ? tier : look(looks), x + 160, py + 53, 112, 84);
        List<CompoundTag> firms = firmsFor(sel);
        if (firms.isEmpty()) return;
        double mult = firms.get(Math.floorMod(firmIx, firms.size())).getDouble("mult");
        CompoundTag pk = equipment(sel);
        boolean gen = equipGens(sel);
        ListTag eq = sel.getList("eq", Tag.TAG_COMPOUND);
        // the words, one block after the other; they scroll
        List<net.minecraft.util.FormattedCharSequence> text = new ArrayList<>();
        say(text, "For", k.use());
        say(text, "Included", BuildMenu.included(c, tier) + (pk == null ? "" : " Installed for you: " + packWords(pk, gen) + "."));
        String buy = c.buy();
        if (pk == null && eq.size() == 1) { boolean g1 = packs(sel).get(0)[1] == 1; buy = packWords(eq.getCompound(0), g1) + ". With equipment: " + ConstructClient.money(packPrice(eq.getCompound(0), g1)) + " more, installed." + (buy.isEmpty() ? "" : " " + buy); }
        else if (pk == null && eq.size() > 1) buy = "The machines. Press Equipment to have a set installed." + (buy.isEmpty() ? "" : " " + buy);
        say(text, "Still to buy", buy.isEmpty() ? "Nothing." : buy);
        String needs = pk != null && gen && c.needs().equals(BuildMenu.POWER) ? "Fuel for the generators." : c.needs();
        say(text, "To work it needs", needs);
        say(text, "Good to know", k.tell());
        int room = (py + H - 42 - textTop) / 10;
        bodyMax = Math.max(0, text.size() - room); body = Math.min(body, bodyMax);
        for (int i = 0; i < room && i + body < text.size(); i++) g.drawString(font, text.get(i + body), x, textTop + i * 10, 0xFFCBD5E1, false);
        bar(g, text.size(), room, body, px + W - 5, textTop, room * 10);
        // the money
        long build = ConstructClient.price(sel.getLongArray("base")[tier], mult), gear = pk == null ? 0 : packPrice(pk, gen), guns = Math.max(0, arms.total());
        g.fill(x, py + H - 39, px + W - 6, py + H - 38, 0xFF2A3446);
        g.drawString(font, gear + guns == 0 ? "Full price" : cutDots("Building " + ConstructClient.money(build) + (gear > 0 ? " + equipment " + ConstructClient.money(gear) : "") + (guns > 0 ? " + weapons " + ConstructClient.money(guns) : ""), RW), x, py + H - 35, DIM, false);
        g.drawString(font, ConstructClient.money(build + gear + guns), x, py + H - 20, GREEN, false);
    }
    private void say(List<net.minecraft.util.FormattedCharSequence> to, String head, String text) {
        if (!text.isEmpty()) to.addAll(font.split(Component.literal(head + ": ").withStyle(net.minecraft.ChatFormatting.GOLD).append(Component.literal(text).withStyle(net.minecraft.ChatFormatting.WHITE)), RW - 4));
    }

    private void walls(GuiGraphics g) {
        CompoundTag sel = selected();
        g.fill(px + 6, py + 26, px + 152, py + H - 6, PANEL);
        for (int i = 0; i < ROWS && i < list("walls").size(); i++) {
            CompoundTag c = list("walls").getCompound(i);
            boolean on = sel != null && c.getString("id").equals(sel.getString("id"));
            if (on) g.fill(px + 7, py + 28 + i * 14, px + 151, py + 41 + i * 14, 0xFF2B3A52);
            g.drawString(font, cut(c.getString("label"), 138), px + 10, py + 31 + i * 14, on ? TEXT : 0xFFCBD5E1, false);
        }
        if (sel == null) return;
        int rx = px + 160, y = py + 134;
        String id = sel.getString("id");
        g.drawString(font, cut(sel.getString("label"), RW), rx, py + 28, TEXT, false);
        g.drawString(font, !net.indcomplex.core.Lanes.on("milbase") ? "Wall with one gate" : id.equals("hesco") && tier == 2 ? "One gate. Sentries and guards fit on top" : "One gate. Sentries fit on top", rx, py + 40, DIM, false);
        g.drawString(font, cut(sel.getList("tiers", Tag.TAG_STRING).getString(Math.min(tier, tiers(sel) - 1)), RW), rx, py + 77, DIM, false);
        List<CompoundTag> firms = firmsFor(sel);
        if (firms.isEmpty()) return;
        CompoundTag firm = firms.get(Math.floorMod(firmIx, firms.size()));
        boolean pic = LookPictures.has(id);
        if (pic) LookPictures.draw(g, id, 0, rx + 160, py + 118, 112, 84);
        for (var line : font.split(Component.literal(firm.getString("blurb")), pic ? 152 : RW)) { g.drawString(font, line, rx, y, DIM, false); y += 10; }
        g.drawString(font, ConstructClient.money(ConstructClient.price(sel.getLongArray("base")[Math.min(tier, tiers(sel) - 1)], firm.getDouble("mult"))) + " per block", rx, py + 184, GREEN, false);
        g.drawString(font, "plus " + ConstructClient.money(ConstructClient.price(ConstructClient.last.getLongArray("gatePrice")[tier], firm.getDouble("mult"))) + " for the gate", rx, py + 196, DIM, false);
    }

    @Override public boolean isPauseScreen() { return false; }
}
