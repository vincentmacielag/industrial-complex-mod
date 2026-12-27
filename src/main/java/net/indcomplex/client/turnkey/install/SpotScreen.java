/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.turnkey.install;

import net.indcomplex.client.guide.GuideClient;
import net.indcomplex.client.news.BuyUi;
import net.indcomplex.client.news.FitScreen;
import net.indcomplex.economy.Money;
import net.indcomplex.turnkey.install.InstallNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.network.PacketDistributor;

import static net.indcomplex.client.news.BuyUi.*;

/** 043: the small window of one equipment spot: what goes here, what it is for, the price and one button. */
final class SpotScreen extends FitScreen {
    private static final int W = 250, H = 132;
    private final BuyUi ui = new BuyUi();
    private final CompoundTag m;
    private final ItemStack icon;
    private String about = "", say = "", state;

    SpotScreen(CompoundTag mark) {
        super(Component.literal(InstallClient.item(mark)));
        m = mark;
        state = m.getInt("k") == 2 ? "ordered" : "empty";
        ResourceLocation id = ResourceLocation.parse(m.getString("item"));
        icon = new ItemStack(BuiltInRegistries.ITEM.get(id));
        String tip = GuideClient.tips().get(id.getPath());
        about = tip == null ? "" : tip;
    }
    @Override protected void init() {
        fit(W, H);
        if (!about.isEmpty()) return;
        // no sentence of its own: what its tooltip says
        StringBuilder b = new StringBuilder();
        for (Component c : icon.getTooltipLines(Item.TooltipContext.of(minecraft.level), minecraft.player, TooltipFlag.NORMAL)) {
            String s = c.getString();
            if (!s.isBlank() && !s.equals(icon.getHoverName().getString()) && !s.startsWith("Places to") && !s.startsWith("Hold SHIFT")) b.append(b.isEmpty() ? "" : ". ").append(s);
        }
        about = b.isEmpty() ? "Part of this building's equipment." : b.toString();
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) { g.fill(0, 0, width, height, 0x66000000); }

    void got(CompoundTag t) {
        if (!t.getString("say").isEmpty()) { say = t.getString("say"); ui.answered(); }
        for (Tag x : t.getList("spots", Tag.TAG_COMPOUND)) if (((CompoundTag) x).getString("id").equals(m.getString("spot"))) state = ((CompoundTag) x).getString("state");
    }

    private String need() {
        String piece = m.getString("piece");
        boolean needed = m.getBoolean("needed");
        if (piece.equals("launch_heron") || piece.equals("launch_anvil")) return needed ? "You need it to launch." : "Optional. You can launch without it.";
        if (piece.startsWith("launch_")) return (needed ? "This building needs it. " : "Optional. ") + "You can launch without it.";
        return needed ? "This building needs it to do its work." : "Optional. The building works without it.";
    }

    @Override protected void draw(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int x = (width - W) / 2, y = (height - H) / 2;
        ui.frame();
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, EDGE);
        g.fill(x, y, x + W, y + H, BG);
        g.renderItem(icon, x + 7, y + 6);
        g.drawString(font, cut(font, title.getString(), W - 54), x + 28, y + 10, 0xFFFFD27F, false);
        ui.button(g, font, x + W - 19, y + 5, 14, 14, "x", true, TXT, mx, my, this::onClose);
        text(g, font, about, x + 8, y + 27, W - 16, 4, TXT);
        text(g, font, need(), x + 8, y + 68, W - 16, 2, m.getBoolean("needed") ? WARN : DIM);
        boolean free = state.equals("empty"), bought = say.startsWith("Bought");
        String line = !say.isEmpty() && !bought ? say : state.equals("ordered") ? "Paid. The crew installs it now." : state.equals("filled") ? "It is installed." : free ? "Ready to use in this spot, price with installation." : "Something stands in this spot. Take it away first.";
        text(g, font, line, x + 8, y + 84, W - 16, 2, state.equals("ordered") || state.equals("filled") ? GOOD : !say.isEmpty() || !free ? WARN : DIM);
        long price = m.getLong("price");
        if (free) ui.buy(g, font, x + 8, y + H - 23, 142, 17, "Buy and install " + Money.fmt(price), "spot", price, true, mx, my, () -> {
            say = "";
            CompoundTag d = new CompoundTag();
            d.putString("key", m.getString("key")); d.putString("spot", m.getString("spot")); d.putLong("shown", price);
            PacketDistributor.sendToServer(new InstallNet.Req("buy", d));
        });
        ui.button(g, font, x + W - 94, y + H - 23, 86, 17, "All equipment", true, TXT, mx, my, () -> EquipScreen.open(m.getString("key"), m.getString("spot")));
    }
    @Override protected boolean click(double mx, double my, int b) { return b == 0 && ui.click(mx, my) || super.click(mx, my, b); }
}
