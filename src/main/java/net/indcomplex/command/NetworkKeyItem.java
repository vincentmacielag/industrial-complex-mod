/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.command;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.List;

/**
 * Right-click your console with it, then a door, gate or siren on that site: linked. Once more: unlinked.
 * A key renamed on an anvil gives that name to the next thing it links.
 */
public class NetworkKeyItem extends Item {
    public NetworkKeyItem(Properties p) { super(p); }

    @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> out, TooltipFlag flag) {
        CompoundTag t = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        out.add(Component.literal(t.contains("console") ? "Set to the console at " + BlockPos.of(t.getLong("console")).toShortString()
                : "Right-click your Command Console first").withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    /** Before the door itself gets the click (and before anything else swallows it). */
    static void click(PlayerInteractEvent.RightClickBlock e) {
        ItemStack key = e.getItemStack();
        if (!(key.getItem() instanceof NetworkKeyItem)) return;
        BlockPos pos = e.getPos();
        BlockState s = e.getLevel().getBlockState(pos);
        boolean console = s.getBlock() instanceof CommandConsoleBlock;
        boolean siren = s.getBlock() instanceof net.indcomplex.security.AlarmSirenBlock;
        boolean door = s.getBlock() instanceof net.indcomplex.doors.DoorPanelBlock || s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN);
        boolean wall = s.getBlock() instanceof VideoWallBlock || s.getBlock() instanceof LockdownSwitchBlock;
        if (!console && !siren && !door && !wall) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.sidedSuccess(e.getLevel().isClientSide));
        if (!(e.getEntity() instanceof ServerPlayer p) || !(e.getLevel() instanceof ServerLevel lv)) return;
        if (!Command.on()) { say(p, Command.OFF_TEXT); return; }
        if (console) { bind(p, lv, key, CommandConsoleBlock.mainPos(s, pos)); return; }
        if (wall) { screen(p, lv, key, pos); return; }
        if (s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) pos = pos.below();
        net.indcomplex.doors.Door garage = net.indcomplex.doors.Door.find(lv, pos);
        if (garage != null) pos = garage.origin();
        toggle(p, lv, key, pos.immutable(), siren ? CommandData.SIREN : CommandData.DOOR);
    }

    private static void say(ServerPlayer p, String s) { p.displayClientMessage(Component.literal(s), true); }

    private static void bind(ServerPlayer p, ServerLevel lv, ItemStack key, BlockPos console) {
        Site site = CommandServer.use(p, console);
        if (site == null || !(site.isOwner(p.getUUID()) || p.hasPermissions(2))) { say(p, "Only the owner of this console can set a key to it."); return; }
        CustomData.update(DataComponents.CUSTOM_DATA, key, t -> { t.putLong("console", console.asLong()); t.putString("dim", lv.dimension().location().toString()); });
        say(p, "Key set. Now right-click doors, gates and sirens on this site.");
    }

    /** A wall panel or lockdown switch: set it to the key's console, or (same console again) clear it. */
    private static void screen(ServerPlayer p, ServerLevel lv, ItemStack key, BlockPos pos) {
        CompoundTag t = key.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!t.contains("console") || !t.getString("dim").equals(lv.dimension().location().toString())) { say(p, "Right-click your Command Console with the key first."); return; }
        BlockPos console = BlockPos.of(t.getLong("console"));
        if (!(lv.getBlockEntity(console) instanceof CommandConsoleBE be)) { say(p, "That console is gone or too far away."); return; }
        Site site = Site.of(lv, console, be.owner);
        if (!(site.isOwner(p.getUUID()) || p.hasPermissions(2))) { say(p, "Only the owner of that console can set this up."); return; }
        if (lv.getBlockEntity(pos) instanceof LockdownSwitchBE sw) {
            boolean off = console.equals(sw.console);
            if (!off && !site.contains(pos)) { say(p, "That switch is not on the console's site."); return; }
            sw.console = off ? null : console;
            sw.setChanged();
            say(p, off ? "Switch cleared." : "Switch set to the console.");
            return;
        }
        if (!(lv.getBlockEntity(pos) instanceof VideoWallBE wall)) return;
        boolean clear = console.equals(wall.console);
        if (!clear && !site.contains(pos)) { say(p, "That screen is not on the console's site."); return; }
        wall.console = clear ? null : console;
        wall.view = new CompoundTag();
        wall.setChanged();
        BlockState s = lv.getBlockState(pos);
        lv.sendBlockUpdated(pos, s, s, 2);
        say(p, clear ? "Screen cleared." : "Screen set to the console. Set every panel of a picture.");
    }

    private static void toggle(ServerPlayer p, ServerLevel lv, ItemStack key, BlockPos pos, int type) {
        CompoundTag t = key.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!t.contains("console") || !t.getString("dim").equals(lv.dimension().location().toString())) { say(p, "Right-click your Command Console with the key first."); return; }
        BlockPos console = BlockPos.of(t.getLong("console"));
        if (!(lv.getBlockEntity(console) instanceof CommandConsoleBE be)) { say(p, "That console is gone or too far away."); return; }
        Site site = Site.of(lv, console, be.owner);
        if (!(site.isOwner(p.getUUID()) || p.hasPermissions(2))) { say(p, "Only the owner of that console can link things to it."); return; }
        CommandData data = CommandData.get(p.server);
        CommandData.Post post = data.post(lv, console);
        CommandData.Link old = post.link(pos);
        String kind = type == CommandData.SIREN ? "Siren" : "Door";
        if (old != null) {
            if (post.locked) { say(p, "Lift the lockdown before changing links."); return; }
            post.links.remove(old);
            data.setDirty();
            say(p, old.name + " unlinked.");
            return;
        }
        if (!site.contains(pos)) { say(p, "That is not on the console's site."); return; }
        if (!Lockdown.usable(site, pos)) { say(p, "Only doors, gates and sirens on your own land can be linked."); return; }
        if (post.links.size() >= CommandData.MAX_LINKS) { say(p, "This console has no room for more links."); return; }
        String name = key.has(DataComponents.CUSTOM_NAME) ? key.getHoverName().getString() : kind + " " + (1 + post.links.stream().filter(l -> l.type == type).count());
        if (name.length() > 32) name = name.substring(0, 32);
        post.links.add(new CommandData.Link(pos, type, name));
        post.holding = site.holding();
        data.setDirty();
        say(p, name + " linked to the console.");
    }
}
