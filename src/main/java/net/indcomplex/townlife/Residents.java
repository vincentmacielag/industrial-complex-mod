/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.townlife;

import net.indcomplex.core.Hooks;
import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.List;
import java.util.Random;

public final class Residents {
    private Residents() {}
    public static DeferredHolder<EntityType<?>, EntityType<TownNpc>> NPC;
    public static DeferredItem<Item> TIP_NOTE;
    static final String[] FIRST = {"Mara", "Joss", "Ilya", "Tamsin", "Orrin", "Bea", "Cato", "Delia", "Emmett", "Farah", "Gus", "Hana", "Ivo", "Juno", "Kasper", "Lena", "Milo", "Nell", "Otto", "Priya", "Quinn", "Rosa", "Silas", "Talia", "Uri", "Vera", "Wes", "Xena", "Yusuf", "Zelda"};
    static final String[] LAST = {"Voss", "Hallett", "Brandt", "Okafor", "Lindqvist", "Marsh", "Doyle", "Petrov", "Reyes", "Castell", "Ng", "Ashby", "Kovac", "Tamm", "Weller", "Quill", "Soto", "Ferro", "Gale", "Rook"};

    public static void init(IEventBus modBus) {
        NPC = Reg.ENTITIES.register("town_npc", () -> EntityType.Builder.of(TownNpc::new, MobCategory.MISC).sized(0.6f, 1.8f).eyeHeight(1.62f).clientTrackingRange(10).updateInterval(3).build("town_npc"));
        TIP_NOTE = Reg.item("tip_note", p -> new TipNote(p.stacksTo(1)), Reg.Tab.ECONOMY);
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(NPC.get(), TownNpc.attributes().build()));
        modBus.addListener(TownNet::register);
        Hooks.rumorSources.add((lv, near, pl) -> Ledger.rumors(lv, near, pl));
    }

    public static void onDistrictBuilt(ServerLevel lv, BlockPos c, String nation, String kind) { net.indcomplex.routines.Zones.onSettlement(lv, c, nation, kind, 60); }

    // ---------------------------------------------------------------- spawning
    public static String roleFor(Random r, String asked) {
        if (!asked.equals("resident")) return asked;
        int k = r.nextInt(100);
        return k < 50 ? "resident" : k < 66 ? "gossip" : k < 76 ? "informant" : k < 88 ? "trader" : "buyer";
    }
    public static TownNpc spawn(ServerLevel lv, BlockPos pos, String role, String skin, String name, String group, BlockPos home) {
        TownNpc n = NPC.get().create(lv);
        if (n == null) return null;
        Random r = new Random(pos.asLong() * 31 + role.hashCode());
        String nat = Hooks.nationAt.at(lv, pos);
        if (name == null) name = net.indcomplex.people.PeopleNames.full(nat, r);
        if (skin == null) skin = String.format("town_%02d", 1 + r.nextInt(16));
        n.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, r.nextFloat() * 360f, 0);
        n.setup(role, name, skin, home == null ? pos : home, group == null ? "" : group, nat);
        n.finalizeSpawn(lv, lv.getCurrentDifficultyAt(pos), net.minecraft.world.entity.MobSpawnType.STRUCTURE, null);
        lv.addFreshEntity(n);
        net.indcomplex.IndComplex.LOG.info("townlife: NPC {} '{}' group={} at {} {} {}", role, name, group, pos.getX(), pos.getY(), pos.getZ());
        return n;
    }
    public static void spawnFromPlot(ServerLevel lv, Plot.NpcSpec s) {
        Random r = new Random(s.pos().asLong() * 17 + 3);
        spawn(lv, s.pos(), roleFor(r, s.role()), s.skin(), s.name(), s.group(), s.pos());
    }

    // ---------------------------------------------------------------- schedule
    static void schedule(TownNpc n, ServerLevel lv) {
        if (n.isPassenger() || n.getTarget() != null) return;
        if (net.indcomplex.routines.Routine.townNpc(n, lv)) return;
        long t = lv.getDayTime() % 24000;
        boolean night = t >= 12800 && t < 23000, evening = t >= 10800 && t < 12800;
        BlockPos goal = null; double speed = 0.6;
        String role = n.role();
        if (TownNpc.ARMED.contains(role) || role.equals("bartender") || role.equals("clerk") || role.equals("car_salesman") || role.equals("fixer") || role.equals("fence") || role.equals("launderer") || role.equals("dealer") || role.equals("smuggler")) {
            if (n.distanceToSqr(n.home.getCenter()) > 9) goal = n.home;
        } else if (night) {
            if (n.distanceToSqr(n.home.getCenter()) > 6) { goal = n.home; speed = 0.8; }
        } else if (evening && (role.equals("gossip") || n.group.equals("bar"))) {
            BlockPos bar = nearestBar(lv, n.blockPosition());
            if (bar != null && bar.distSqr(n.blockPosition()) > 9) { goal = bar; speed = 0.8; }
        } else if (!n.group.equals("shop") && !role.equals("trader")) {
            if (n.getRandom().nextInt(3) == 0) {
                goal = n.home.offset(n.getRandom().nextInt(13) - 6, 0, n.getRandom().nextInt(13) - 6);
                if (n.group.equals("park")) goal = n.home.offset(n.getRandom().nextInt(9) - 4, 0, n.getRandom().nextInt(9) - 4);
            }
        } else if (n.distanceToSqr(n.home.getCenter()) > 9) goal = n.home;
        if (goal != null) n.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, speed);
    }
    static BlockPos nearestBar(ServerLevel lv, BlockPos from) {
        BlockPos best = null; double bd = 1e18;
        for (long l : TownData.get(lv).bars) { BlockPos b = BlockPos.of(l); double d = b.distSqr(from); if (d < bd && d < 200 * 200) { bd = d; best = b; } }
        return best;
    }

    // ---------------------------------------------------------------- death / respawn
    static void recordDeath(TownNpc n, ServerLevel lv) {
        CompoundTag t = new CompoundTag();
        t.putString("role", n.role()); t.putString("nm", n.npcName()); t.putString("skin", n.skin()); t.putString("group", n.group); t.putLong("home", n.home.asLong()); t.putLong("at", lv.getGameTime());
        TownData d = TownData.get(lv); d.dead.add(t); d.setDirty();
    }
    public static void tick(MinecraftServer s, long tick) {
        if (tick % 400 != 7) return;
        ServerLevel lv = s.overworld();
        TownData d = TownData.get(lv);
        for (int i = 0; i < d.dead.size(); i++) {
            CompoundTag t = d.dead.get(i);
            if (lv.getGameTime() - t.getLong("at") < 6000) continue;
            BlockPos home = BlockPos.of(t.getLong("home"));
            boolean near = false;
            for (ServerPlayer p : lv.players()) if (p.blockPosition().distSqr(home) < 80 * 80) near = true;
            if (!near || !net.indcomplex.core.ChunkGate.has(lv, home)) continue;
            d.dead.remove(i--); d.setDirty();
            spawn(lv, home, t.getString("role"), t.getString("skin"), t.getString("nm"), t.getString("group"), home);
        }
    }

    // ---------------------------------------------------------------- tip note
    public static final class TipNote extends Item {
        public TipNote(Properties p) { super(p); }
        public static ItemStack make(String text, int x, int z) {
            ItemStack st = new ItemStack(TIP_NOTE.get());
            CompoundTag t = new CompoundTag(); t.putInt("x", x); t.putInt("z", z); t.putString("text", text);
            st.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
            st.set(DataComponents.CUSTOM_NAME, Component.literal("Tip note").withStyle(net.minecraft.ChatFormatting.YELLOW));
            return st;
        }
        @Override public void inventoryTick(ItemStack st, Level lv, net.minecraft.world.entity.Entity e, int slot, boolean sel) {
            if (lv.isClientSide || !(e instanceof ServerPlayer p) || !(sel || p.getOffhandItem() == st) || p.tickCount % 10 != 0) return;
            CustomData cd = st.get(DataComponents.CUSTOM_DATA);
            if (cd == null) return;
            CompoundTag t = cd.copyTag();
            double dx = t.getInt("x") + 0.5 - p.getX(), dz = t.getInt("z") + 0.5 - p.getZ();
            double dist = Math.sqrt(dx * dx + dz * dz);
            double ang = Math.toDegrees(Math.atan2(-dx, dz));             // world yaw of the target direction
            double rel = ((ang - p.getYRot()) % 360 + 540) % 360 - 180;    // -180..180, + = to the right? (yaw: +right)
            String arrow = Math.abs(rel) < 22 ? "\u2191 ahead" : Math.abs(rel) > 157 ? "\u2193 behind" : rel > 0 ? (rel < 67 ? "\u2197 ahead right" : rel < 112 ? "\u2192 right" : "\u2198 behind right") : (rel > -67 ? "\u2196 ahead left" : rel > -112 ? "\u2190 left" : "\u2199 behind left");
            p.displayClientMessage(Component.literal("Tip: " + t.getString("text") + "  " + arrow + "  " + (int) dist + " m"), true);
        }
    }
}
