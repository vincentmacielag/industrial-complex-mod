/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.space.site;

import net.indcomplex.space.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class TowerDamage {
    private TowerDamage() {}
    static final String BAG = "towerDamage";
    static final int REACH = 32;

    /** About a quarter of one arm. */
    public static final Map<String, Integer> REPAIR = repair();
    private static Map<String, Integer> repair() {
        Map<String, Integer> m = new LinkedHashMap<>();
        m.put("indcomplex:welded_frame", 8);
        m.put("indcomplex:hydraulic_ram_rod", 8);
        m.put("indcomplex:servo_pack", 2);
        m.put("indcomplex:wiring_harness", 4);
        return java.util.Collections.unmodifiableMap(m);
    }

    private static ListTag list(SpaceData d) {
        CompoundTag bag = d.bag(BAG);
        ListTag l = bag.getList("list", Tag.TAG_COMPOUND);
        bag.put("list", l);
        return l;
    }
    private static boolean near(Tag t, BlockPos base, String owner) {
        String o = ((CompoundTag) t).getString("o");
        if (!o.isEmpty() && !o.equals(owner)) return false;
        BlockPos p = BlockPos.of(((CompoundTag) t).getLong("p"));
        return Math.hypot(p.getX() - base.getX(), p.getZ() - base.getZ()) <= REACH;
    }

    public static boolean damaged(SpaceData d, BlockPos base, String owner) { return marked(list(d), base, owner); }
    /** The same test on a list of marks: the server's own, or the copy a client draws the bent arm from. */
    public static boolean marked(ListTag marks, BlockPos base, String owner) {
        for (Tag t : marks) if (near(t, base, owner)) return true;
        return false;
    }
    /** The marks as they are sent to players. */
    public static ListTag marks(SpaceData d) { return list(d).copy(); }
    /**
     * Marks the tower the flight used (its base), whether or not all of it still stands: taking a piece down during the
     * flight does not save the repair. False when it is marked already.
     */
    static boolean damage(SpaceData d, BlockPos base, String owner) {
        if (damaged(d, base, owner)) return false;
        CompoundTag e = new CompoundTag();
        e.putLong("p", base.asLong());
        e.putString("o", owner);
        list(d).add(e);
        d.changed();
        return true;
    }
    static void clear(SpaceData d, BlockPos base, String owner) {
        if (list(d).removeIf(t -> near(t, base, owner))) d.changed();
    }
    /** A closed company's records passed to its last owner: the marks go with the towers. */
    static void rename(SpaceData d, String from, String to) {
        for (Tag t : list(d))
            if (((CompoundTag) t).getString("o").equals(from)) { ((CompoundTag) t).putString("o", to); d.changed(); }
    }
    /** True when this tower section or catch arm belongs to the tower a running big flight flies from and back to. */
    public static boolean inUse(Flight f, BlockPos pos, boolean arm) {
        if (!f.active() || !Big.isProfile(f.profile)) return false;
        BlockPos base = f.padPos;
        int dx = Math.abs(pos.getX() - base.getX()), dz = Math.abs(pos.getZ() - base.getZ()), up = pos.getY() - base.getY();
        return arm ? up == Tower.SECTIONS - 1 && dx + dz == 1 : dx == 0 && dz == 0 && up >= 0 && up < Tower.SECTIONS;
    }

    /** A vehicle that struck the arms ("hard") bends them; one that came down short or broke up in the air does not. */
    static boolean hits(String profile, String event, String fail) {
        return Big.isProfile(profile) && (event.equals(Big.SHIP_LOST) || event.equals("booster_lost")) && fail.equals("hard");
    }

    static void event(MinecraftServer s, Flight f, String event) {
        if (!hits(f.profile, event, f.reveal.getString("fail"))) return;
        SpaceData d = SpaceData.get(s);
        if (d.broken() || !damage(d, f.padPos, f.owner)) return;
        for (var p : OwnerKey.online(s, f.owner))
            p.sendSystemMessage(net.minecraft.network.chat.Component.literal("[Space] The catch arms of your tower are bent: open the launch mount and press Repair tower."));
    }

    static List<String> repairList() {
        return REPAIR.entrySet().stream().map(e -> e.getValue() + " " + Assembly.itemName(e.getKey())).toList();
    }
}
