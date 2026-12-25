/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.machine;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

public final class MachineItems {
    private MachineItems() {}

    /** Cutting insert. level 1 carbide (steel, aluminum, nickel, copper), 2 ceramic (+titanium), 3 CBN (+inconel). */
    public static class InsertItem extends Item {
        public final int level;
        public InsertItem(int level, Properties p) { super(p); this.level = level; }
        @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> t, TooltipFlag f) {
            t.add(Component.literal(switch (level) {
                case 1 -> "Cuts steel, aluminum, nickel, copper";
                case 2 -> "Cuts everything carbide does + titanium";
                default -> "Cuts everything, including inconel";
            }).withStyle(ChatFormatting.GRAY));
            t.add(Component.literal("Goes in a machine's insert slot. Wears out.").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    public enum Upgrade {
        SPINDLE_1("High-speed spindle I: 1.5x faster"), SPINDLE_2("High-speed spindle II: 2x faster"),
        SPINDLE_3("High-speed spindle III: 3x faster"), COOLANT("Coolant system: inserts last twice as long"),
        AUTOMATION("Automation module: pulls stock from and pushes parts to touching chests/pipes"),
        PRECISION("Precision kit: parts come out one quality grade better"),
        VISE("Precision vise: milling machines run 15% faster"), CHUCK("Lathe chuck: turning machines run 20% faster"),
        COLLET("Collet set: lathes and mills, 1 part in 3 comes out a grade better"), END_MILL("End mill set: milling machines run 20% faster. Wears out");
        public final String text;
        Upgrade(String text) { this.text = text; }
    }

    public static class UpgradeItem extends Item {
        public final Upgrade upgrade;
        public UpgradeItem(Upgrade u, Properties p) { super(p.stacksTo(1)); this.upgrade = u; }
        @Override public void appendHoverText(ItemStack s, TooltipContext c, List<Component> t, TooltipFlag f) {
            t.add(Component.literal(upgrade.text).withStyle(ChatFormatting.GRAY));
            t.add(Component.literal("Goes in a machine's upgrade slot.").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    public static String gradeLetter(int g) { return g <= 0 ? "A" : g == 1 ? "B" : "C"; }
}
