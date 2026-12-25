/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.minegear;

import net.indcomplex.armor.Armor;
import net.indcomplex.core.Checks;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** "/indc check jackvein": a fake player in survival hits real blocks above spawn with a charged jackhammer. */
final class JackveinCheck {
    private JackveinCheck() {}

    static void init() { Checks.add("jackvein", JackveinCheck::run); }

    private static final int R = 5, FULL = JackhammerItem.BUFFER, C = JackhammerItem.COST;

    private static void run(Checks.Report r) {
        List<String> untagged = new ArrayList<>();
        int ores = 0;
        for (Block b : BuiltInRegistries.BLOCK) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
            if (!id.getNamespace().equals("indcomplex") || !(id.getPath().endsWith("_ore") || id.getPath().equals("red_bauxite"))) continue;
            ores++;
            if (!b.defaultBlockState().is(Tags.Blocks.ORES)) untagged.add(id.getPath());
        }
        r.check("all " + ores + " mod ores are in the ores tag", ores >= 19 && untagged.isEmpty(), untagged);

        Rig g = new Rig(r.server.overworld());
        if (!r.check("the spot above spawn is empty", g.empty())) { r.done(); return; }
        try { scenes(r, g); }
        finally { g.clear(); g.p.getInventory().clearContent(); }
        r.done();
    }

    private static void scenes(Checks.Report r, Rig g) {
        Block iron = Blocks.IRON_ORE, deep = Blocks.DEEPSLATE_IRON_ORE, stone = Blocks.STONE;

        g.clear();
        for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) g.set(x, 0, z, iron);
        g.hit(FULL, false, 0, 0, 0);
        r.check("9-block vein loses exactly 5", g.count(iron) == 4, g.count(iron) + " left");
        r.check("drops are 5 blocks' worth, nothing doubled", g.items(Items.RAW_IRON) == 5 && g.items(null) == 5, g.items(Items.RAW_IRON) + " raw iron, " + g.items(null) + " items");
        r.check("charge falls by 5 x cost", g.charge() == FULL - 5 * C, g.charge());
        r.check("tool wears once per block", g.wear() == 5, g.wear());

        g.clear();
        g.set(0, 0, 0, iron); g.set(1, 0, 0, iron); g.set(0, 0, 1, stone); g.set(0, 1, 0, Blocks.COAL_ORE); g.set(3, 0, 0, iron);
        g.hit(FULL, false, 0, 0, 0);
        r.check("stone, another ore and an unconnected ore stay", g.is(1, 0, 0, Blocks.AIR) && g.is(0, 0, 1, stone) && g.is(0, 1, 0, Blocks.COAL_ORE) && g.is(3, 0, 0, iron)
                && g.charge() == FULL - 2 * C && g.wear() == 2, g.charge() + " / " + g.wear());

        g.clear();
        for (int x = 0; x < 6; x++) g.set(x, 0, 0, x % 2 == 0 ? iron : deep);
        g.hit(FULL, false, 0, 0, 0);
        r.check("stone and deepslate ore of one metal are one vein", g.count(iron) + g.count(deep) == 1 && g.items(Items.RAW_IRON) == 5, g.count(iron) + g.count(deep));

        Block bx = block("bauxite_ore"), dbx = block("deepslate_bauxite_ore");
        g.clear();
        for (int x = 0; x < 6; x++) g.set(x, 0, 0, x < 3 ? bx : dbx);
        g.hit(FULL, false, 0, 0, 0);
        r.check("a mod ore vein loses 5 and drops 5", g.count(bx) + g.count(dbx) == 1 && g.items(null) == 5, g.items(null));

        g.clear();
        for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) for (int z = -2; z <= 2; z++) g.set(x, y, z, iron);
        g.hit(FULL, true, 0, 0, 0);
        r.check("a big ore body still loses only 5, wide mode on (no recursion)", g.count(iron) == 120 && g.charge() == FULL - 5 * C, g.count(iron) + " left");

        g.clear();
        for (int x = 0; x < 6; x++) g.set(x, 0, 0, iron);
        g.hit(2 * C + 6, false, 0, 0, 0);
        r.check("stops when the charge is empty", g.count(iron) == 3 && g.charge() == 0, g.count(iron) + " left, charge " + g.charge());
        g.clear();
        for (int x = 0; x < 6; x++) g.set(x, 0, 0, iron);
        g.hit(0, false, 0, 0, 0);
        r.check("no charge: one block only", g.count(iron) == 5, g.count(iron) + " left");

        g.clear();
        for (int x = 0; x < 6; x++) g.set(x, 0, 0, iron);
        PropertyData pd = PropertyData.get(g.lv);
        Claim c = new Claim(Claim.Kind.DEED, -78);
        c.x0 = g.at.getX() + 2; c.x1 = g.at.getX() + R; c.z0 = c.z1 = g.at.getZ(); c.y0 = g.at.getY(); c.y1 = g.at.getY() + 1;
        c.owner = UUID.nameUUIDFromBytes("jackvein-other".getBytes()); c.ownerName = "check";
        pd.deeds.add(0, c);
        try {
            g.hit(FULL, false, 0, 0, 0);
            r.check("ore on someone else's claim stays", g.count(iron) == 4 && g.is(2, 0, 0, iron) && g.charge() == FULL - 2 * C && g.items(null) == 2, g.count(iron) + " left");
        } finally { pd.deeds.remove(c); }

        // like the town rebuild: the handler takes the block itself and cancels the break
        g.clear();
        for (int x = -R; x <= R; x++) g.set(x, 0, 0, iron);
        Consumer<BlockEvent.BreakEvent> taker = e -> {
            if (e.getPlayer() != g.p || e.isCanceled()) return;
            e.setCanceled(true);
            g.lv.setBlock(e.getPos(), Blocks.AIR.defaultBlockState(), 3);
            g.p.getMainHandItem().mineBlock(g.lv, e.getState(), e.getPos(), g.p);
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, BlockEvent.BreakEvent.class, taker);
        try {
            g.hit(FULL, false, 0, 0, 0);
            r.check("still 5 when a handler takes the blocks itself", g.count(iron) == 2 * R + 1 - 5, g.count(iron) + " left");
        } finally { NeoForge.EVENT_BUS.unregister(taker); }

        // plain stone, a row across the player's view
        g.clear();
        for (int z = -2; z <= 2; z++) g.set(0, 0, z, stone);
        g.hit(FULL, false, 0, 0, 0);
        r.check("stone, single mode: one block", g.count(stone) == 4 && g.charge() == FULL - C && g.items(Items.COBBLESTONE) == 1, g.count(stone) + " left");
        g.clear();
        for (int z = -2; z <= 2; z++) g.set(0, 0, z, stone);
        g.hit(FULL, true, 0, 0, 0);
        r.check("stone, wide mode: three in a row", g.count(stone) == 2 && g.is(0, 0, -2, stone) && g.is(0, 0, 2, stone) && g.charge() == FULL - 3 * C && g.wear() == 3, g.count(stone) + " left");
        g.clear();
        for (int z = -2; z <= 2; z++) g.set(0, 0, z, z == 0 ? stone : iron);
        g.hit(FULL, true, 0, 0, 0);
        r.check("stone in wide mode: ore beside it starts no vein", g.count(iron) == 2 && g.is(0, 0, 0, Blocks.AIR) && g.charge() == FULL - 3 * C, g.count(iron) + " ore left");
    }

    private static Block block(String id) { return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id)); }

    private static final class Rig {
        final ServerLevel lv;
        final BlockPos at;
        final FakePlayer p;

        Rig(ServerLevel lv) {
            this.lv = lv;
            BlockPos s = lv.getSharedSpawnPos();
            at = s.atY(Math.min(s.getY() + 60, lv.getMaxBuildHeight() - R - 2));
            lv.getChunk(at);
            p = FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes("jackvein".getBytes()), "JackveinCheck"));
            p.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        }

        private Iterable<BlockPos> cells() { return BlockPos.betweenClosed(at.offset(-R, -R, -R), at.offset(R, R, R)); }
        boolean empty() { for (BlockPos q : cells()) if (!lv.getBlockState(q).isAir()) return false; return true; }
        private List<ItemEntity> drops() { return lv.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(R + 3)); }
        void clear() {
            for (BlockPos q : cells()) if (!lv.getBlockState(q).isAir()) lv.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
            drops().forEach(ItemEntity::discard);
        }
        void set(int x, int y, int z, Block b) { lv.setBlock(at.offset(x, y, z), b.defaultBlockState(), 2); }
        boolean is(int x, int y, int z, Block b) { return lv.getBlockState(at.offset(x, y, z)).is(b); }
        int count(Block b) { int n = 0; for (BlockPos q : cells()) if (lv.getBlockState(q).is(b)) n++; return n; }
        int items(Item i) { int n = 0; for (ItemEntity e : drops()) if (i == null || e.getItem().is(i)) n += e.getItem().getCount(); return n; }
        int charge() { return JackhammerItem.charge(p.getMainHandItem()); }
        int wear() { return p.getMainHandItem().getDamageValue(); }

        /** A fresh jackhammer, the player west of the block looking east at it, then one break as by hand. */
        void hit(int charge, boolean wide, int x, int y, int z) {
            ItemStack s = new ItemStack(MineGear.JACKHAMMER.get());
            s.set(Armor.ENERGY.get(), charge);
            if (wide) CustomData.update(DataComponents.CUSTOM_DATA, s, t -> t.putBoolean("wide", true));
            p.getInventory().clearContent();
            p.setItemInHand(InteractionHand.MAIN_HAND, s);
            BlockPos q = at.offset(x, y, z);
            p.moveTo(q.getX() - 2.5, q.getY() + 0.5 - p.getEyeHeight(), q.getZ() + 0.5, -90f, 0f);
            p.setYHeadRot(-90f);
            p.gameMode.destroyBlock(q);
        }
    }
}
