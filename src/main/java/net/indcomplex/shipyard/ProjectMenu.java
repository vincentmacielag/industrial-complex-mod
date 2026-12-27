/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 9x6 chest GUI for the ship project. Display-only items, clicks are handled on the server. */
public class ProjectMenu extends ChestMenu {
    private final ServerLevel level; private final DockDef dock; private final SimpleContainer board;
    private final List<String> partSlots = new ArrayList<>();
    private final Map<Integer, String> fitSlots = new java.util.HashMap<>();
    /** eight places for ships or stage parts (the first four are the old ones), and the fit-out row */
    static final int[] SLOTS = {19, 21, 23, 25, 28, 30, 32, 34, 40}, FIT_SLOTS = {28, 30, 32, 34, 37};
    private ServerPlayer viewer;
    /** 043 yard: warships, one slot each (paginated across all modern warships) */
    static final int[] WAR_SLOTS = {37, 38, 39, 41, 42, 43};
    private int warPage = 0;
    private String note = "";
    private int chainCid;
    private String contractShip = "";

    public ProjectMenu(int id, Inventory inv, ServerLevel level, DockDef dock) {
        super(MenuType.GENERIC_9x6, id, inv, new SimpleContainer(54), 6);
        this.level = level; this.dock = dock; this.board = (SimpleContainer) getContainer();
        if (inv.player instanceof ServerPlayer s) viewer = s;
        refresh();
    }

    private static Component line(String s, ChatFormatting c) { return Component.literal(s).withStyle(c).withStyle(st -> st.withItalic(false)); }
    private static ItemStack named(ItemStack s, String name, ChatFormatting color, List<Component> lore) {
        s.set(DataComponents.CUSTOM_NAME, line(name, color)); s.set(DataComponents.LORE, new ItemLore(lore)); return s;
    }
    private static String money(long v) { return "$" + String.format("%,d", v); }

    private void refresh() {
        DockData data = DockData.get(level); DockData.State st = data.st(dock.id);
        board.clearContent(); partSlots.clear(); fitSlots.clear();
        chainCid = 0; contractShip = "";
        for (int i = 0; i < 54; i++) board.setItem(i, named(new ItemStack(Items.GRAY_STAINED_GLASS_PANE), " ", ChatFormatting.GRAY, List.of()));
        List<Component> anvilLore = new ArrayList<>();
        anvilLore.add(line(dock.sizeLabel() + " shipyard, basin " + dock.L + " long", ChatFormatting.GRAY));
        anvilLore.add(line("Welders: " + st.welders + " / " + dock.maxWelders + " (" + money(DockOps.WAGE) + " each per day)", ChatFormatting.YELLOW));
        int yardBloc = st.subBloc;
        if (yardBloc == 0) {
            var ce = net.indcomplex.turnkey.yard.CoastalYardData.get(level).yards.get(dock.id);
            if (ce != null) yardBloc = ce.subBloc;
        }
        if (yardBloc != 0) {
            anvilLore.add(line("SUBMARINE PROGRAM LOCKED: " + (yardBloc > 0 ? "WESTERN (US/NATO) ONLY" : "EASTERN (RUSSIA/PLAN) ONLY"),
                    yardBloc > 0 ? ChatFormatting.AQUA : ChatFormatting.RED));
        }
        board.setItem(0, named(new ItemStack(Items.ANVIL), dock.name, ChatFormatting.GOLD, anvilLore));
        if (!note.isEmpty()) board.setItem(8, named(new ItemStack(Items.PAPER), note, ChatFormatting.WHITE, List.of()));
        ShipTypes.Type t = ShipTypes.get(st.ship);
        if (t == null) { pickShip(st); }
        else if (st.stage < ShipTypes.STAGES) building(st, t);
        else finished(st, t);
        // 043 ux: 1-click Supply Chain & signed contract hull start right on the shipyard board
        if (viewer != null) {
            var deal = t != null ? YardDeals.deal(level.getServer(), st) : null;
            if (deal == null && t == null) {
                String acc = YardDeals.account(level, dock, viewer);
                for (var c : YardDeals.open(level.getServer(), acc)) {
                    ShipTypes.Type ct = ShipTypes.get(YardDeals.type(c));
                    if (ct != null && ShipTypes.fits(ct, dock) && !YardDeals.taken(level, c.id)) {
                        int reqBloc = Warships.subBloc(ct.id());
                        if (reqBloc != 0 && yardBloc != 0 && yardBloc != reqBloc) continue;
                        deal = c; contractShip = ct.id(); break;
                    }
                }
            }
            if (deal != null && !contractShip.isEmpty() && t == null && st.phase == DockData.DRY) {
                board.setItem(5, named(new ItemStack(Items.EMERALD_BLOCK), "Start Contract: " + YardDeals.name(deal), ChatFormatting.GREEN, List.of(
                        line("Click to lay the keel for your signed contract #" + deal.id + ".", ChatFormatting.GRAY),
                        line("Pays " + money(deal.winBid) + " total.", ChatFormatting.YELLOW))));
            }
            if (deal != null && net.indcomplex.chain.ChainNet.canOpen(viewer, deal)) {
                chainCid = deal.id;
                board.setItem(7, named(new ItemStack(Items.COMPASS), "Open Supply Chain", ChatFormatting.AQUA, List.of(
                        line("Run ground-up manufacturing, shipping & buying", ChatFormatting.GRAY),
                        line("across all your companies for " + YardDeals.name(deal) + ".", ChatFormatting.GRAY),
                        line("Click to open the Supply Chain screen.", ChatFormatting.GREEN))));
            }
        }
        // welders
        board.setItem(46, named(new ItemStack(Items.IRON_HELMET), "Hire a welder", ChatFormatting.GREEN, List.of(
                line("Fee " + money(DockOps.HIRE) + ", wage " + money(DockOps.WAGE) + "/day", ChatFormatting.GRAY),
                line("Each welder adds +3 work/s to the hull (base is 1/s).", ChatFormatting.GRAY),
                line("Wages come out of your balance while you are online.", ChatFormatting.DARK_GRAY))));
        board.setItem(47, named(new ItemStack(Items.RED_DYE), "Let a welder go", ChatFormatting.RED, List.of()));
        ShipTypes.Type tt = t;
        if (tt != null && st.stage < ShipTypes.STAGES)
            board.setItem(49, named(new ItemStack(Items.RED_DYE), "Scrap the project", ChatFormatting.DARK_RED, scrapLore(st)));
        int wait = viewer == null ? 0 : DockOps.waiting(DockOps.claim(level, dock), st, viewer);
        if (wait > 0) board.setItem(48, named(new ItemStack(Items.CHEST), wait + " parts to collect", ChatFormatting.GOLD, List.of(
                line("Collect: click to take what fits your inventory.", ChatFormatting.GRAY),
                line("The next ship here uses these parts first.", ChatFormatting.GRAY))));
        if (st.phase == DockData.AFLOAT && !DockOps.active(st))
            board.setItem(53, named(new ItemStack(Items.WATER_BUCKET), "Close gate & pump out", ChatFormatting.AQUA, List.of(line("Drains the basin for the next ship.", ChatFormatting.GRAY))));
        else if (st.phase != DockData.DRY)
            board.setItem(53, named(new ItemStack(Items.CLOCK), phaseName(st.phase), ChatFormatting.AQUA, List.of()));
    }

    /** what scrapping the project gives back */
    private static List<Component> scrapLore(DockData.State st) {
        Map<String, Integer> sum = new java.util.LinkedHashMap<>();
        st.paid.values().forEach(m -> m.forEach((k, n) -> sum.merge(k, n, Integer::sum)));
        List<Component> lore = new ArrayList<>();
        lore.add(line("Removes the hull.", ChatFormatting.GRAY));
        if (sum.isEmpty()) lore.add(line("No parts handed in yet.", ChatFormatting.GRAY));
        else {
            lore.add(line("Every part handed in comes back, built-in ones too:", ChatFormatting.GREEN));
            parts(lore, sum);
            lore.add(line("What does not fit your inventory waits here.", ChatFormatting.GRAY));
        }
        lore.add(line("Welder fees and wages are not refunded.", ChatFormatting.DARK_GRAY));
        return lore;
    }

    private static String phaseName(int p) {
        return switch (p) { case DockData.FLOODING -> "Flooding the dock"; case DockData.GATE_OPEN -> "Opening the caisson"; case DockData.AFLOAT -> "Afloat";
            case DockData.DRAINING -> "Pumping out"; case DockData.CLOSING -> "Closing the gate"; default -> "Dry"; };
    }

    private void pickShip(DockData.State st) {
        board.setItem(4, named(new ItemStack(Items.WRITABLE_BOOK), "Pick a ship to build", ChatFormatting.WHITE, List.of(
                line("Parts are delivered stage by stage; the hull grows in the basin.", ChatFormatting.GRAY))));
        int i0 = 0;
        List<Warships.Ship> allWar = Warships.on() ? new ArrayList<>(Warships.ALL.values()) : List.of();
        int maxPage = allWar.isEmpty() ? 0 : (allWar.size() - 1) / WAR_SLOTS.length;
        if (warPage > maxPage) warPage = maxPage;
        int startWar = warPage * WAR_SLOTS.length;
        int yardBloc = st.subBloc;
        if (yardBloc == 0) {
            var ce = net.indcomplex.turnkey.yard.CoastalYardData.get(level).yards.get(dock.id);
            if (ce != null) yardBloc = ce.subBloc;
        }
        for (int w0 = 0; w0 < WAR_SLOTS.length && startWar + w0 < allWar.size(); w0++) {
            Warships.Ship w = allWar.get(startWar + w0);
            ShipTypes.Type t = ShipTypes.get(w.id());
            boolean fits = ShipTypes.fits(t, dock);
            boolean isSub = Warships.isSub(w.id());
            int reqBloc = Warships.subBloc(w.id());
            boolean lockedOut = isSub && yardBloc != 0 && yardBloc != reqBloc;
            List<Component> lore = new ArrayList<>();
            lore.add(line(t.len() + " x " + t.beam() + " x " + t.hgt() + " blocks, needs a " + t.minSize() + "+ dock", fits ? ChatFormatting.GRAY : ChatFormatting.RED));
            if (isSub) {
                if (lockedOut) {
                    lore.add(line("LOCKED OUT: Yard is permanently locked to " + (yardBloc > 0 ? "Western (US/NATO)" : "Eastern (Russia/PLAN)") + " submarines only.", ChatFormatting.RED));
                } else if (yardBloc == reqBloc) {
                    lore.add(line("AUTHORIZED: Matches this shipyard's " + Warships.blocName(yardBloc) + " Submarine Program.", ChatFormatting.AQUA));
                } else {
                    lore.add(line("FACTION LOCK: Starting locks this shipyard permanently to " + Warships.blocName(reqBloc) + " submarines ONLY.", ChatFormatting.GOLD));
                }
            }
            lore.add(line("Built for a country's order: sign one on the Tablet: My Company, this shipyard.", ChatFormatting.GREEN));
            var reqGear = isSub ? Warships.SUB_GEAR : Warships.GEAR;
            lore.add(line("Needs at the dock: " + String.join(", ", reqGear.stream().map(m -> m.display).toList()) + ".", ChatFormatting.YELLOW));
            for (int i = 0; i < ShipTypes.STAGES; i++) {
                lore.add(line(t.stages().get(i).name() + " (" + Warships.tradeFor(w.id(), i).title + "):", ChatFormatting.GRAY));
                parts(lore, t.stages().get(i).need());
            }
            String prefix = !fits ? "(too big) " : lockedOut ? "(LOCKED) " : isSub ? (reqBloc > 0 ? "[WEST SUB] " : "[EAST SUB] ") : "";
            ChatFormatting nameColor = (!fits || lockedOut) ? ChatFormatting.RED : isSub ? (reqBloc > 0 ? ChatFormatting.AQUA : ChatFormatting.GOLD) : ChatFormatting.GOLD;
            board.setItem(WAR_SLOTS[w0], named(new ItemStack(isSub ? Items.TRIDENT : Items.NETHERITE_SWORD), prefix + t.label(), nameColor, lore));
        }
        if (warPage > 0) board.setItem(36, named(new ItemStack(Items.ARROW), "Prev Warships (" + warPage + "/" + (maxPage + 1) + ")", ChatFormatting.AQUA, List.of()));
        if (warPage < maxPage) board.setItem(44, named(new ItemStack(Items.ARROW), "More Warships (" + (warPage + 2) + "/" + (maxPage + 1) + ")", ChatFormatting.AQUA, List.of()));
        if (!YardDeals.sold(dock.nation).isEmpty()) board.setItem(45, named(new ItemStack(Items.EMERALD), "Buy a finished warship", ChatFormatting.GREEN, List.of(
                line("From the " + net.indcomplex.factions.Nation.get(dock.nation).adjective() + " yard.", ChatFormatting.GRAY))));
        for (ShipTypes.Type t : ShipTypes.ALL.values()) {
            if (Warships.is(t.id()) || ShipTypes.isLegacy(t.id())) continue;
            if (i0 >= SLOTS.length) break;
            boolean fits = ShipTypes.fits(t, dock);
            List<Component> lore = new ArrayList<>();
            lore.add(line(t.len() + " x " + t.beam() + " x " + t.hgt() + " blocks, needs a " + t.minSize() + "+ dock", fits ? ChatFormatting.GRAY : ChatFormatting.RED));
            lore.add(line("Worth " + money(t.payout()) + (t.keep() ? " (or sail it yourself)" : t.id().equals("coaster") ? " (sell it, or take it into your shipping fleet at a Dispatch Desk)" : " (for " + ShipTypes.buyer(t.id()) + ", sale only)"), ChatFormatting.GREEN));
            for (int i = 0; i < ShipTypes.STAGES; i++) {
                lore.add(line(ShipTypes.STAGE_NAMES[i] + ":", ChatFormatting.GRAY));
                parts(lore, t.stages().get(i).need());
            }
            if (!ShipTypes.fitouts(t.id()).isEmpty()) { lore.add(line("Optional fit-outs before the sale:", ChatFormatting.AQUA)); parts(lore, ShipTypes.fitouts(t.id())); }
            board.setItem(SLOTS[i0++], named(new ItemStack(switch (t.id()) { case "patrol_boat" -> Items.OAK_BOAT; case "gunboat" -> Items.CROSSBOW; case "cargo_freighter" -> Items.CHEST_MINECART;
                    case "harbor_tug" -> Items.LEAD; case "car_ferry" -> Items.MINECART; case "supply_vessel" -> Items.FISHING_ROD; case "coastal_tanker" -> Items.BUCKET; default -> Items.NETHERITE_SWORD; }),
                    (fits ? "" : "(too big) ") + t.label(), fits ? ChatFormatting.WHITE : ChatFormatting.RED, lore));
        }
    }

    private static String itemName(String id) { return new ItemStack(ShipParts.item(id)).getHoverName().getString(); }
    /** a parts list for a tooltip, three per line */
    private static void parts(List<Component> lore, Map<String, Integer> need) {
        StringBuilder sb = new StringBuilder(); int n = 0;
        for (var e : need.entrySet()) {
            sb.append(sb.length() == 0 ? "  " : ", ").append(e.getValue()).append("x ").append(itemName(e.getKey()));
            if (++n % 3 == 0) { lore.add(line(sb.toString(), ChatFormatting.DARK_GRAY)); sb.setLength(0); }
        }
        if (sb.length() > 0) lore.add(line(sb.toString(), ChatFormatting.DARK_GRAY));
    }

    private void building(DockData.State st, ShipTypes.Type t) {
        ShipTypes.Stage stg = t.stages().get(st.stage);
        double f = DockOps.frac(stg, st), done = stg.work() == 0 ? 1 : st.work / stg.work();
        board.setItem(4, named(new ItemStack(Items.IRON_BLOCK), t.label() + " - stage " + (st.stage + 1) + "/" + ShipTypes.STAGES, ChatFormatting.GOLD, List.of(
                line(stg.name(), ChatFormatting.WHITE),
                line("Work " + (int) (done * 100) + "%  (parts delivered " + (int) (f * 100) + "%)", ChatFormatting.YELLOW),
                line(YardDeals.stall(level, dock, st) == null ? "Nothing is missing at the yard" : YardDeals.stall(level, dock, st), YardDeals.stall(level, dock, st) == null ? ChatFormatting.GRAY : ChatFormatting.RED),
                line("Rate " + String.format("%.0f", DockOps.rate(dock, st)) + "/s" + (st.welders > 0 && !Welders.ownerOnline(level, st) ? " (welders idle while you're away)" : ""), ChatFormatting.GRAY))));
        for (var e : stg.need().entrySet()) {
            if (partSlots.size() >= SLOTS.length) break;
            int have = st.delivered.getOrDefault(e.getKey(), 0);
            ItemStack s = new ItemStack(ShipParts.item(e.getKey()));
            partSlots.add(e.getKey());
            board.setItem(SLOTS[partSlots.size() - 1], named(s, itemName(e.getKey()) + "  " + have + " / " + e.getValue(),
                    have >= e.getValue() ? ChatFormatting.GREEN : ChatFormatting.WHITE,
                    List.of(line("Click to hand in: waiting parts first, then what you carry", ChatFormatting.GRAY),
                            line("Made in: " + net.indcomplex.machine.SpecialJobs.madeWhere(ShipParts.item(e.getKey())), ChatFormatting.DARK_GRAY))));
        }
    }

    private void finished(DockData.State st, ShipTypes.Type t) {
        board.setItem(4, named(new ItemStack(Items.NETHER_STAR), t.label() + " is finished", ChatFormatting.GREEN, List.of(line("Ready to launch.", ChatFormatting.GRAY))));
        if (st.phase == DockData.DRY) {
            if (Warships.is(t.id())) {
                var deal = YardDeals.deal(level.getServer(), st);
                if (deal != null) board.setItem(23, named(new ItemStack(Items.EMERALD), "Launch and hand over: " + money(YardDeals.due(deal, 1)) + " more", ChatFormatting.GREEN, List.of(
                        line("For " + net.indcomplex.factions.Nation.shortName(Warships.nation(deal.issuer)) + ", " + money(deal.winBid) + " in total.", ChatFormatting.GRAY))));
                else board.setItem(23, named(new ItemStack(Items.PAPER), "No order stands behind her", ChatFormatting.YELLOW, List.of(
                        line("Sign an order for this ship on the Tablet: it takes her as she is.", ChatFormatting.GRAY))));
                if (deal == null && YardHook.can(t.id())) board.setItem(21, named(new ItemStack(Items.OAK_BOAT), "Launch and keep her", ChatFormatting.AQUA, List.of()));
                return;
            }
            long extra = DockOps.bonus(st);
            fitouts(st, t);
            if (t.keep()) board.setItem(21, named(new ItemStack(Items.OAK_BOAT), "Launch and keep her", ChatFormatting.AQUA, List.of(
                    line("Floods the dock, opens the gate, and the real ship", ChatFormatting.GRAY), line("floats out for you to sail.", ChatFormatting.GRAY))));
            java.util.UUID who = null;
            try { who = java.util.UUID.fromString(st.owner); } catch (Exception ignored) {}
            var order = net.indcomplex.economy.OrderPay.shipOrder(level.getServer(), who, t.id());
            var buyer = order == null ? null : net.indcomplex.core.Companies.get(order.issuer);
            board.setItem(23, named(new ItemStack(Items.EMERALD), order == null ? "Launch and sell: " + money(t.payout() + extra)
                    : "Launch and deliver order #" + order.id + ": " + money(Math.max(order.winBid, t.payout()) + extra), ChatFormatting.GREEN, List.of(
                    line(order != null ? (buyer == null ? order.issuer : buyer.name()) + " takes her on that order." : t.keep() ? "Harbour master buys her at the dock." : t.id().equals("coaster") ? "Harbour master buys her. To keep her for shipping, use a Dispatch Desk." : "Sold to " + ShipTypes.buyer(t.id()) + ".", ChatFormatting.GRAY),
                    line(extra > 0 ? "Includes the fit-out bonus of " + money(extra) : "Fit-outs are optional", ChatFormatting.DARK_GRAY))));
        }
    }

    private void fitouts(DockData.State st, ShipTypes.Type t) {
        Map<String, Integer> need = ShipTypes.fitouts(t.id());
        if (need.isEmpty()) return;
        board.setItem(27, named(new ItemStack(Items.PAPER), "Fit-outs (optional)", ChatFormatting.AQUA, List.of(
                line("Each part fitted adds " + ShipTypes.FITOUT_BONUS + " times its price to the sale.", ChatFormatting.GRAY),
                line("If you keep the ship, they come back to you.", ChatFormatting.GRAY))));
        int i = 0;
        for (var e : need.entrySet()) {
            if (i >= FIT_SLOTS.length) break;
            int slot = FIT_SLOTS[i++], have = st.extras.getOrDefault(e.getKey(), 0);
            fitSlots.put(slot, e.getKey());
            board.setItem(slot, named(new ItemStack(ShipParts.item(e.getKey())), itemName(e.getKey()) + "  " + have + " / " + e.getValue(),
                    have >= e.getValue() ? ChatFormatting.GREEN : ChatFormatting.WHITE, List.of(
                    line("Click to fit what you carry", ChatFormatting.GRAY),
                    line("Adds " + money(net.indcomplex.economy.Prices.base(e.getKey()) * ShipTypes.FITOUT_BONUS) + " each", ChatFormatting.YELLOW),
                    line("Made in: " + net.indcomplex.machine.SpecialJobs.madeWhere(ShipParts.item(e.getKey())), ChatFormatting.DARK_GRAY))));
        }
    }

    private static int index(int slot) { for (int i = 0; i < SLOTS.length; i++) if (SLOTS[i] == slot) return i; return -1; }

    @Override public void clicked(int slot, int button, ClickType type, Player player) {
        if (!(player instanceof ServerPlayer sp)) return;
        viewer = sp;
        if (type == ClickType.QUICK_CRAFT || type == ClickType.PICKUP_ALL || type == ClickType.QUICK_MOVE) { reload(); return; }
        if (slot >= 0 && slot < 54) {
            DockData data = DockData.get(level); DockData.State st = data.st(dock.id);
            String err = null;
            ShipTypes.Type t = ShipTypes.get(st.ship);
            int idx = index(slot);
            int war = -1;
            for (int i = 0; i < WAR_SLOTS.length; i++) if (WAR_SLOTS[i] == slot) war = i;
            if (slot == 7 && chainCid > 0) {
                int cid = chainCid;
                sp.closeContainer();
                net.indcomplex.chain.ChainNet.open(sp, cid);
                return;
            }
            if (slot == 5 && t == null && !contractShip.isEmpty()) err = DockOps.start(level, dock, st, contractShip, sp);
            else if (t == null && slot == 36 && warPage > 0) { warPage--; reload(); return; }
            else if (t == null && slot == 44 && Warships.on() && (warPage + 1) * WAR_SLOTS.length < Warships.ALL.size()) { warPage++; reload(); return; }
            else if (t == null && war >= 0 && warPage * WAR_SLOTS.length + war < Warships.ALL.size() && Warships.on()) err = DockOps.start(level, dock, st, new ArrayList<>(Warships.ALL.keySet()).get(warPage * WAR_SLOTS.length + war), sp);
            else if (t == null && slot == 45 && !YardDeals.sold(dock.nation).isEmpty()) { NavyShopMenu.open(sp, level, dock); return; }
            else if (t == null && idx >= 0) {
                var types = new ArrayList<>(ShipTypes.ALL.values()); types.removeIf(x -> Warships.is(x.id()) || ShipTypes.isLegacy(x.id()));
                if (idx < types.size()) err = DockOps.start(level, dock, st, types.get(idx).id(), sp);
            } else if (t != null && st.stage < ShipTypes.STAGES && idx >= 0 && idx < partSlots.size()) {
                String pid = partSlots.get(idx);
                int need = t.stages().get(st.stage).need().getOrDefault(pid, 0);
                if (st.delivered.getOrDefault(pid, 0) >= need) err = "This part is already complete for this stage.";
                else { int n = DockOps.deliver(level, dock, st, sp, pid); err = n > 0 ? null : "You carry none of that."; }
            } else if (t != null && st.stage >= ShipTypes.STAGES && fitSlots.containsKey(slot)) {
                err = !net.indcomplex.core.Lanes.on("ships") ? ShipTypes.OFF
                        : DockOps.fit(level, dock, st, sp, fitSlots.get(slot)) > 0 ? null : "You carry none of that.";
            } else if (slot == 21 && t != null && st.stage >= ShipTypes.STAGES && st.phase == DockData.DRY
                    && (!Warships.is(t.id()) && t.keep() || Warships.is(t.id()) && YardDeals.deal(level.getServer(), st) == null && YardHook.can(t.id()))) err = DockOps.launch(level, dock, st, "keep");
            else if (slot == 23 && t != null && st.stage >= ShipTypes.STAGES) err = DockOps.launch(level, dock, st, "sell");
            else if (slot == 46) err = Welders.hire(level, dock, st, sp);
            else if (slot == 47) { if (st.welders > 0) Welders.fire(level, st); else err = "There are no welders hired here."; }
            else if (slot == 49 && t != null && st.stage < ShipTypes.STAGES) err = DockOps.cancel(level, dock, st, sp);
            else if (slot == 48 && DockOps.waiting(DockOps.claim(level, dock), st, sp) > 0) {
                int n = DockOps.collect(level, dock, st, sp);
                err = n > 0 ? "Collected " + n + " parts." : "Your inventory is full.";
            }
            else if (slot == 53 && st.phase == DockData.AFLOAT && !DockOps.active(st)) err = DockOps.pumpOut(level, st);
            note = err == null ? "" : err;
            data.setDirty();
            reload();
            return;
        }
        super.clicked(slot, button, type, player);
    }
    private void reload() { refresh(); broadcastFullState(); }
    @Override public ItemStack quickMoveStack(Player p, int i) { return ItemStack.EMPTY; }
    @Override public void removed(Player p) { board.clearContent(); super.removed(p); }
}
