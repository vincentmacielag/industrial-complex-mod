/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.business;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** The shop counter: customers see items, stock and price and press Buy; the shop's people stock shelves and set prices. */
public class ShopScreen extends PanelScreen {
    private CompoundTag st;
    private boolean showSales;
    private EditBox nameBox;
    private boolean nameSet;

    ShopScreen(CompoundTag t) { super("Shop"); st = t; }

    void update(CompoundTag t) {
        st = t;
        if (!t.getString("msg").isEmpty()) say(t.getString("msg"));
    }

    @Override protected void init() {
        nameBox = new EditBox(font, 0, 0, 120, 14, Component.literal("Sign")); nameBox.setMaxLength(24); addRenderableWidget(nameBox); nameBox.setVisible(false);
    }

    @Override void back() { onClose(); }

    private void act(String a, java.util.function.Consumer<CompoundTag> f) {
        CompoundTag c = new CompoundTag(); c.putInt("x", st.getInt("x")); c.putInt("y", st.getInt("y")); c.putInt("z", st.getInt("z")); f.accept(c); BizClient.send(a, c);
    }

    private ItemStack stack(CompoundTag c) {
        return mc().level == null ? ItemStack.EMPTY : ItemStack.parse(mc().level.registryAccess(), c).orElse(ItemStack.EMPTY);
    }

    @Override
    void draw(GuiGraphics g, int mx, int my) {
        nameBox.setVisible(false);
        int lv = st.getInt("lv");
        boolean open = st.getBoolean("open");
        text(g, st.getString("name"), px + 10, py + 8, TEXT);
        String badge = open ? "OPEN" : "CLOSED";
        int bw = font.width(badge) + 10;
        g.fill(px + W - bw - 10, py + 5, px + W - 10, py + 19, open ? 0xFF14532D : 0xFF7F1D1D);
        text(g, badge, px + W - bw - 5, py + 8, open ? GREEN : RED);
        textR(g, "Pays with: " + st.getString("pay") + "  " + money(st.getLong("bal")), px + W - bw - 18, py + 8, DIM);
        ListTag list = st.getList("list", Tag.TAG_COMPOUND);
        int top = py + 30;
        if (showSales) {
            ListTag sales = st.getList("sales", Tag.TAG_STRING);
            text(g, "Sales so far " + money(st.getLong("total")) + "  (latest first)", px + 10, top, DIM);
            for (int i = 0; i < 12 && i < sales.size(); i++) text(g, font.plainSubstrByWidth(sales.getString(i), W - 24), px + 12, top + 14 + i * 12, i == 0 ? TEXT : DIM);
            if (sales.isEmpty()) text(g, "No sales yet.", px + 12, top + 14, DIM);
        } else {
            if (list.isEmpty()) {
                text(g, lv > 0 ? "The shelves are empty. Hold an item and press \"Stock hand\"." : "Nothing for sale right now.", px + 14, top + 8, DIM);
            }
            for (int i = 0; i < list.size(); i++) {
                CompoundTag c = list.getCompound(i);
                int y = top + i * 20, stock = c.getInt("stock"); long price = c.getLong("price"), ref = c.getLong("ref");
                g.fill(px + 8, y, px + W - 8, y + 19, ROW);
                ItemStack it = stack(c.getCompound("item"));
                g.renderItem(it, px + 10, y + 1);
                text(g, font.plainSubstrByWidth(it.getHoverName().getString(), 130), px + 30, y + 6, stock > 0 ? TEXT : DIM);
                textR(g, stock > 0 ? stock + " left" : "sold out", px + 232, y + 6, stock > 0 ? DIM : RED);
                textR(g, money(price), px + 292, y + 6, GREEN);
                final int idx = i;
                if (lv == 0) {
                    go(g, mx, my, px + 298, y + 2, 56, 15, "Buy 1", stock >= 1 && open, () -> act("shop_buy", a -> { a.putInt("i", idx); a.putInt("n", 1); }));
                    int n = Math.min(10, stock);
                    go(g, mx, my, px + 358, y + 2, 62, 15, "Buy " + Math.max(n, 1), n > 1 && open, () -> act("shop_buy", a -> { a.putInt("i", idx); a.putInt("n", n); }));
                } else if (lv >= 2) {
                    long step = Math.max(1, Math.round(price * 0.05));
                    button(g, mx, my, px + 298, y + 2, 20, 15, "-", true, () -> act("shop_price", a -> { a.putInt("i", idx); a.putLong("price", Math.max(1, price - (hasShiftDown() ? step * 5 : step))); }));
                    button(g, mx, my, px + 320, y + 2, 20, 15, "+", true, () -> act("shop_price", a -> { a.putInt("i", idx); a.putLong("price", price + (hasShiftDown() ? step * 5 : step)); }));
                    button(g, mx, my, px + 344, y + 2, 44, 15, "Take 64", stock > 0, () -> act("shop_take", a -> { a.putInt("i", idx); a.putInt("n", 64); }));
                    button(g, mx, my, px + 392, y + 2, 28, 15, "X", stock == 0, BTN_BAD, BTN_BAD_HI, () -> act("shop_del", a -> a.putInt("i", idx)));
                    if (ref > 0 && mx >= px + 232 && mx < px + 292 && my >= y && my < y + 19) g.drawString(font, "market " + money(ref), px + 300, y - 8, AMBER, false);
                }
            }
        }
        // bottom bar
        int by = py + H - 56;
        g.fill(px + 8, by - 4, px + W - 8, by - 3, 0xFF2B3A52);
        if (lv >= 1) {
            ItemStack hand = st.contains("hand") ? stack(st.getCompound("hand")) : ItemStack.EMPTY;
            boolean has = !hand.isEmpty();
            go(g, mx, my, px + 10, by, 112, 16, has ? "Stock hand (" + st.getInt("handN") + ")" : "Hold an item to stock", has, () -> act("shop_stock", a -> a.putBoolean("one", false)));
            button(g, mx, my, px + 126, by, 62, 16, "Stock 1", has, () -> act("shop_stock", a -> a.putBoolean("one", true)));
            button(g, mx, my, px + 228, by + 19, 108, 16, "Stock all of this", has, () -> act("shop_stock", a -> a.putBoolean("all", true)));
            if (lv >= 2) button(g, mx, my, px + 340, by + 19, 80, 16, "Restock all", !list.isEmpty(), () -> act("shop_restock", a -> {}));
            button(g, mx, my, px + 192, by, 70, 16, showSales ? "Back to shelves" : "Sales log", true, () -> showSales = !showSales);
            if (lv >= 2) {
                button(g, mx, my, px + 266, by, 70, 16, open ? "Close shop" : "Open shop", true, open ? BTN_BAD : BTN_GO, open ? BTN_BAD_HI : BTN_GO_HI, () -> act("shop_open", a -> a.putBoolean("open", !open)));
                boolean bo = st.getBoolean("bizOwned");
                button(g, mx, my, px + 340, by, 80, 16, font.plainSubstrByWidth("To: " + st.getString("salesTo"), 76), bo || st.getBoolean("canBiz"), () -> act("shop_owner", a -> a.putBoolean("biz", !bo)));
                if (mx >= px + 340 && mx < px + 420 && my >= by && my < by + 16)   // hover: who gets the money now, and who would after a press
                    g.drawString(font, "Sales go to " + st.getString("salesTo") + ". Press: " + (bo ? "you" : st.getString("showing")), px + 200, by - 14, AMBER, false);
                nameBox.setVisible(true); nameBox.setX(px + 10); nameBox.setY(by + 20); nameBox.setWidth(140);
                if (!nameSet) { nameBox.setValue(st.getString("name")); nameSet = true; }
                button(g, mx, my, px + 154, by + 19, 70, 16, "Set sign", true, () -> act("shop_name", a -> a.putString("name", nameBox.getValue())));
                text(g, st.getBoolean("used") ? "Today's passing customers are used up: 24 sales a day per owner." : "- / + price. Customers pay max 85% of today's cheapest shop price.", px + 10, by + 40, DIM);
            } else text(g, st.getBoolean("used") ? "Today's passing customers are used up: 24 sales a day per owner." : "You can stock shelves here. Partners and owners set prices.", px + 10, by + 40, DIM);
        } else {
            text(g, "Prices are what this shop charges. You pay from: " + st.getString("pay") + ".", px + 10, by + 4, DIM);
            text(g, "Sold so far: " + money(st.getLong("total")), px + 10, by + 18, DIM);
            button(g, mx, my, px + W - 70, by, 60, 16, "Close", true, this::onClose);
        }
    }
}
