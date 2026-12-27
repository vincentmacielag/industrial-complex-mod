/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.shipyard;

import net.indcomplex.economy.Money;
import net.indcomplex.factions.Nation;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;

/** 043 yard: whole warships from the yard of the country that builds them. Opened at the project board of any dock of that country; click twice to buy. */
final class NavyShopMenu extends ChestMenu {
    private final ServerLevel lv; private final DockDef d; private final List<Warships.Ship> ships;
    private int sure = -1; private String note = "";

    static void open(ServerPlayer p, ServerLevel lv, DockDef d) {
        p.openMenu(new SimpleMenuProvider((id, inv, x) -> new NavyShopMenu(id, inv, p, lv, d), Component.literal(Nation.get(d.nation).adjective() + " yard - ships for sale")));
    }
    private NavyShopMenu(int id, Inventory inv, ServerPlayer p, ServerLevel lv, DockDef d) {
        super(MenuType.GENERIC_9x3, id, inv, new SimpleContainer(27), 3);
        this.lv = lv; this.d = d; ships = YardDeals.sold(d.nation);
        draw(p);
    }
    private static Component line(String s, ChatFormatting c) { return Component.literal(s).withStyle(x -> x.withColor(c).withItalic(false)); }
    private void draw(ServerPlayer p) {
        String no = YardDeals.refusal(p, d.nation);
        for (int i = 0; i < 27; i++) {
            ItemStack s = new ItemStack(Items.GRAY_STAINED_GLASS_PANE); s.set(DataComponents.CUSTOM_NAME, Component.literal(" ")); getContainer().setItem(i, s);
        }
        for (int i = 0; i < ships.size() && i < 7; i++) {
            Warships.Ship w = ships.get(i); ShipTypes.Type t = ShipTypes.get(w.id());
            ItemStack s = new ItemStack(Items.NETHERITE_SWORD);
            s.set(DataComponents.CUSTOM_NAME, line(t.label() + ": " + Money.fmt(w.price()), ChatFormatting.WHITE));
            s.set(DataComponents.LORE, new ItemLore(List.of(line(t.len() + " x " + t.beam() + " blocks. Waits in the water in front of this dock.", ChatFormatting.GRAY),
                    no != null ? line(no, ChatFormatting.RED) : line(sure == i ? "Click again to pay " + Money.fmt(w.price()) : "Click to buy", ChatFormatting.GREEN))));
            getContainer().setItem(10 + i, s);
        }
        if (!note.isEmpty()) { ItemStack s = new ItemStack(Items.PAPER); s.set(DataComponents.CUSTOM_NAME, line(note, ChatFormatting.YELLOW)); getContainer().setItem(4, s); }
    }
    @Override public ItemStack quickMoveStack(Player p, int i) { return ItemStack.EMPTY; }
    @Override public void clicked(int slot, int button, ClickType type, Player player) {
        if (!(player instanceof ServerPlayer p)) return;
        int i = slot - 10;
        if (type == ClickType.PICKUP && i >= 0 && i < ships.size() && i < 7) {
            String no = YardDeals.refusal(p, d.nation);
            if (no != null) { sure = -1; note = no; }
            else if (sure != i) {
                sure = i;
                Warships.Ship w = ships.get(i);
                note = "Click again to buy " + ShipTypes.get(w.id()).label() + " for " + Money.fmt(w.price()) + ".";
            } else { sure = -1; String why = YardDeals.buy(lv, d, p, ships.get(i).id()); note = why == null ? "She is yours. She waits in front of the dock." : why; }
        } else sure = -1;
        draw(p); broadcastFullState();
    }
}
