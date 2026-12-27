/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.naval;

import net.minecraft.core.BlockPos;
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
import net.minecraft.ChatFormatting;

import java.util.ArrayList;
import java.util.List;

/** Chest-style job board: display-only slots, clicks are handled on the server. */
public class HarborMenu extends ChestMenu {
    private final ServerLevel level;
    private final BlockPos kiosk;
    private final BlockPos portPos;
    private final SimpleContainer board;
    private List<FreightJobs.Offer> offers = List.of();
    private static final int[] OFFER_SLOTS = {2, 3, 4, 5, 6};

    public HarborMenu(int id, Inventory inv, ServerLevel level, BlockPos kiosk, BlockPos portPos) {
        super(MenuType.GENERIC_9x3, id, inv, new SimpleContainer(27), 3);
        this.level = level; this.kiosk = kiosk; this.portPos = portPos;
        this.board = (SimpleContainer) getContainer();
        if (inv.player instanceof ServerPlayer s) viewer = s;
        refresh();
    }

    private static ItemStack named(ItemStack s, String name, ChatFormatting color, List<Component> lore) {
        s.set(DataComponents.CUSTOM_NAME, Component.literal(name).withStyle(color).withStyle(st -> st.withItalic(false)));
        s.set(DataComponents.LORE, new ItemLore(lore));
        return s;
    }
    private static Component line(String s, ChatFormatting c) { return Component.literal(s).withStyle(c).withStyle(st -> st.withItalic(false)); }

    private void refresh() {
        NavalData data = NavalData.get(level);
        NavalData.Port home = data.nearest(portPos, 120);
        board.clearContent();
        for (int i = 0; i < 27; i++) board.setItem(i, named(new ItemStack(Items.GRAY_STAINED_GLASS_PANE), " ", ChatFormatting.GRAY, List.of()));
        offers = home == null ? List.of() : FreightJobs.offers(level, data, home);
        int total = 0;
        board.setItem(0, named(new ItemStack(Items.COMPASS), home == null ? "Port" : home.name, ChatFormatting.AQUA, List.of(
                line("Freight board. Park your cargo freighter at the pier,", ChatFormatting.GRAY),
                line("take a job, sail it to the destination port.", ChatFormatting.GRAY),
                line("Pay: $2-$10 per block, more for a fuller hold.", ChatFormatting.GRAY))));
        for (int i = 0; i < OFFER_SLOTS.length; i++) {
            if (i >= offers.size()) continue;
            FreightJobs.Offer o = offers.get(i);
            List<Component> lore = new ArrayList<>();
            lore.add(line("To: " + o.destName() + "  (" + o.dest().getX() + ", " + o.dest().getZ() + ")", ChatFormatting.YELLOW));
            lore.add(line("Distance: " + o.distance() + " blocks", ChatFormatting.GRAY));
            lore.add(line("Pays: " + FreightJobs.money(o.reward()), ChatFormatting.GREEN));
            lore.add(line("Click to load the cargo onto your freighter", ChatFormatting.DARK_GRAY));
            ItemStack s = new ItemStack(o.item());
            board.setItem(OFFER_SLOTS[i], named(s, "Deliver " + o.count() + " x " + new ItemStack(o.item()).getHoverName().getString(), ChatFormatting.WHITE, lore));
        }
        if (offers.isEmpty())
            board.setItem(4, named(new ItemStack(Items.BARRIER), "No other ports known yet", ChatFormatting.RED,
                    List.of(line("Explore the coast to find another port,", ChatFormatting.GRAY), line("then come back for jobs.", ChatFormatting.GRAY))));
        if (net.indcomplex.core.Lanes.on(FleetSale.LANE)) board.setItem(22, named(new ItemStack(Naval.GUNBOAT_ITEM.get()), "Ships for sale", ChatFormatting.AQUA, List.of(
                line("Frigates and destroyers, delivered to this harbor.", ChatFormatting.GRAY), line("Also shows where your own big ships are.", ChatFormatting.GRAY))));
        if (home != null && home.playerPort && viewer != null && (home.isOwnerOrMember(viewer.getUUID()) || viewer.hasPermissions(2))) {
            board.setItem(20, named(new ItemStack(Items.ANVIL), "Service Docked Fleet", ChatFormatting.GREEN, List.of(
                    line("Owner Naval Port Berth Service:", ChatFormatting.AQUA),
                    line("- Repairs hull & damage control at 50% owner cost", ChatFormatting.GRAY),
                    line("- Refuels helicopters & RHIBs", ChatFormatting.GRAY),
                    line("- Rearms missiles & shells from pier munitions storage", ChatFormatting.GRAY))));
        }
        // active job
        ServerPlayer sp = viewer();
        NavalData.ActiveJob j = sp == null ? null : data.jobs.get(sp.getUUID());
        if (j != null) {
            board.setItem(13, named(new ItemStack(Items.FILLED_MAP), "Active job", ChatFormatting.GOLD, List.of(
                    line(j.count + " x " + j.item.replace("minecraft:", ""), ChatFormatting.WHITE),
                    line("To " + j.destName + " (" + j.dest.getX() + ", " + j.dest.getZ() + ")", ChatFormatting.YELLOW),
                    line("Pays " + FreightJobs.money(j.reward), ChatFormatting.GREEN))));
            double dx = j.dest.getX() - kiosk.getX(), dz = j.dest.getZ() - kiosk.getZ();
            if (Math.sqrt(dx * dx + dz * dz) <= 110)
                board.setItem(11, named(new ItemStack(Items.EMERALD), "Deliver cargo", ChatFormatting.GREEN,
                        List.of(line("Unload the freighter here and get paid", ChatFormatting.GRAY))));
            FreightJobs.Cancel q = FreightJobs.cancelQuote(sp, level, kiosk, j);
            List<Component> why = new ArrayList<>();
            for (String part : wrap(FreightJobs.cancelText(q), 44)) why.add(line(part, q.cost() > 0 ? ChatFormatting.YELLOW : ChatFormatting.GRAY));
            why.add(line(q.equals(asked) ? "Click again to confirm" : "Click, then click again to confirm", ChatFormatting.DARK_GRAY));
            board.setItem(15, named(new ItemStack(Items.RED_DYE), q.equals(asked) ? "Confirm cancel" + (q.cost() > 0 ? ": pay " + FreightJobs.money(q.cost()) : "") : "Cancel job",
                    ChatFormatting.RED, why));
        }
    }

    /** the cancel price the player has been shown; a second click confirms exactly that */
    private FreightJobs.Cancel asked;

    private static List<String> wrap(String s, int width) {
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        for (String w : s.split(" ")) {
            if (b.length() > 0 && b.length() + w.length() + 1 > width) { out.add(b.toString()); b.setLength(0); }
            if (b.length() > 0) b.append(' ');
            b.append(w);
        }
        if (b.length() > 0) out.add(b.toString());
        return out;
    }

    private ServerPlayer viewer;
    private ServerPlayer viewer() { return viewer; }

    @Override public void clicked(int slot, int button, ClickType type, Player player) {
        if (!(player instanceof ServerPlayer sp)) return;
        viewer = sp;
        if (type == ClickType.QUICK_CRAFT || type == ClickType.PICKUP_ALL || type == ClickType.QUICK_MOVE) { refreshAndSend(); return; }
        if (slot >= 0 && slot < 27) {
            NavalData data = NavalData.get(level);
            NavalData.Port home = data.nearest(portPos, 120);
            for (int i = 0; i < OFFER_SLOTS.length; i++)
                if (slot == OFFER_SLOTS[i] && i < offers.size() && home != null) FreightJobs.accept(sp, level, kiosk, data, home, offers.get(i));
            if (slot == 22 && net.indcomplex.core.Lanes.on(FleetSale.LANE)) { FleetSale.open(sp, kiosk, ""); return; }
            if (slot == 20 && home != null && home.playerPort && (home.isOwnerOrMember(sp.getUUID()) || sp.hasPermissions(2))) {
                var ships = level.getEntitiesOfClass(FleetShip.class, new net.minecraft.world.phys.AABB(kiosk).inflate(ShipOps.DOCK),
                        fs -> fs.isAlive() && !fs.sinking() && fs.owned() && (home.isOwnerOrMember(fs.owner()) || NavyRules.friend(level.getServer(), sp.getUUID(), fs.owner())));
                if (ships.isEmpty()) {
                    sp.sendSystemMessage(Component.literal("[Naval Port] No friendly warships moored within " + ShipOps.DOCK + " blocks of the pier.").withStyle(ChatFormatting.YELLOW));
                } else {
                    for (FleetShip fs : ships) {
                        String msg = fs.ops.serviceAtPlayerPort(sp, true);
                        sp.sendSystemMessage(Component.literal("[Naval Port] " + msg).withStyle(ChatFormatting.GREEN));
                    }
                }
            }
            if (slot == 11 && board.getItem(11).is(Items.EMERALD)) FreightJobs.deliver(sp, level, kiosk, data);
            NavalData.ActiveJob job = data.jobs.get(sp.getUUID());
            if (slot == 15 && board.getItem(15).is(Items.RED_DYE) && job != null) {
                FreightJobs.Cancel q = FreightJobs.cancelQuote(sp, level, kiosk, job);
                if (q.equals(asked)) { FreightJobs.cancel(sp, level, kiosk, data); asked = null; }
                else { asked = q; FreightJobs.msg(sp, FreightJobs.cancelText(q) + " Click Confirm cancel to do it."); }
            } else asked = null;
            refreshAndSend();
            return;
        }
        super.clicked(slot, button, type, player);
    }

    private void refreshAndSend() { refresh(); broadcastFullState(); }
    @Override public ItemStack quickMoveStack(Player p, int i) { return ItemStack.EMPTY; }
    @Override public void removed(Player p) { board.clearContent(); super.removed(p); }
}
