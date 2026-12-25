/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.science;

import net.indcomplex.space.OwnerKey;
import net.indcomplex.space.SpaceData;
import net.indcomplex.economy.Bank;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * The saved records, in the space file's own "science" tag. The pay that waits to be sent is in the same file, so a crash can
 * never bring a paid contract back without its pay.
 * {places:[..], log:{uuid:{place:day}}, cored:{chunk:true}, coreDay:{uuid:{day,n}}, owners:{owner:{day,offers,active}},
 *  persons:{person:{total,day,taken,done:{template:n}}}, stations:{at:{..}}, rockets:[..], due:[..], junk:[..], fresh:{..}}
 */
final class Book {
    private Book() {}

    static boolean usable(MinecraftServer s) { return !SpaceData.get(s).broken(); }
    static CompoundTag root(MinecraftServer s) { return SpaceData.get(s).bag("science"); }
    static void dirty(MinecraftServer s) { SpaceData.get(s).setDirty(); }

    /** a live sub tag, made on first use */
    static CompoundTag map(CompoundTag in, String key) {
        if (!in.contains(key, Tag.TAG_COMPOUND)) in.put(key, new CompoundTag());
        return in.getCompound(key);
    }
    /** a live list of tags, made on first use */
    static ListTag list(CompoundTag in, String key) {
        ListTag l = in.getList(key, Tag.TAG_COMPOUND);
        in.put(key, l);
        return l;
    }
    static CompoundTag owner(MinecraftServer s, String owner) { return map(map(root(s), "owners"), owner); }
    static CompoundTag person(MinecraftServer s, String owner) { return map(map(root(s), "persons"), OwnerKey.person(s, owner)); }
    static String at(Level lv, BlockPos p) { return lv.dimension().location().getPath() + "|" + p.asLong(); }
    static long day(MinecraftServer s) { return Bank.day(s); }

    static void say(ServerPlayer p, String words) { p.sendSystemMessage(Component.literal("[Moon] " + words)); }
    static void tell(MinecraftServer s, String owner, String words) { for (ServerPlayer p : OwnerKey.online(s, owner)) say(p, words); }

    static void standing(MinecraftServer s, java.util.UUID who, String nation, int delta, String why) {
        CompoundTag e = new CompoundTag();
        e.putUUID("who", who);
        e.putString("nation", nation);
        e.putInt("n", delta);
        e.putString("why", why);
        list(root(s), "due").add(e);
        dirty(s);
    }
    static void flush(MinecraftServer s) {
        if (root(s).getList("due", Tag.TAG_COMPOUND).isEmpty()) return;
        for (var it = list(root(s), "due").iterator(); it.hasNext(); ) {
            CompoundTag e = (CompoundTag) it.next();
            ServerPlayer p = s.getPlayerList().getPlayer(e.getUUID("who"));
            if (p == null) continue;
            it.remove();
            dirty(s);
            net.indcomplex.core.Hooks.standing.add(p, e.getString("nation"), e.getInt("n"), e.getString("why"));
        }
    }
}
