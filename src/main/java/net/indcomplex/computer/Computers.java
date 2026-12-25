/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.computer;

import net.indcomplex.business.Business;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Reg;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Shop computers: registration, where they are, who may use one, and what stands on the same property. */
public final class Computers {
    private Computers() {}

    public static final long PRICE = 1500;
    /** Off a property (and between a property and the ground just outside it) "nearby" means this many blocks. */
    private static final int NEAR = 48;

    public static final DeferredBlock<ShopComputerBlock> BLOCK = Reg.BLOCKS.register("shop_computer", () -> new ShopComputerBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2.0f, 6.0f).sound(SoundType.METAL).noOcclusion().lightLevel(s -> 6)));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ShopComputerBE>> BE = Reg.BLOCK_ENTITIES.register("shop_computer",
            () -> BlockEntityType.Builder.of(ShopComputerBE::new, BLOCK.get()).build(null));
    static { Reg.item("shop_computer", p -> new BlockItem(BLOCK.get(), p), Reg.Tab.MACHINES); }

    public static void init(IEventBus modBus) {
        modBus.addListener(ComputerNet::register);
    }

    private static String key(ServerLevel lv, BlockPos pos) { return lv.dimension().location() + "|" + pos.asLong(); }

    static void add(ServerLevel lv, BlockPos pos) { ComputerList d = ComputerList.get(lv.getServer()); if (d.at.add(key(lv, pos))) d.setDirty(); }
    static void remove(ServerLevel lv, BlockPos pos) { ComputerList d = ComputerList.get(lv.getServer()); if (d.at.remove(key(lv, pos))) d.setDirty(); }

    /** The nearest loaded computer on the same property as {@code from} that {@code owner} may use, or null. */
    public static BlockPos nearest(ServerLevel lv, BlockPos from, UUID owner) {
        if (owner == null) return null;
        String dim = lv.dimension().location() + "|";
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (String k : ComputerList.get(lv.getServer()).at) {
            if (!k.startsWith(dim)) continue;
            BlockPos p = BlockPos.of(Long.parseLong(k.substring(dim.length())));
            double d = p.distSqr(from);
            if (d >= bd || !ChunkGate.has(lv, p) || !(lv.getBlockEntity(p) instanceof ShopComputerBE be)) continue;
            if (!sameProperty(lv, from, p) || !mayUse(lv, p, owner, be.owner)) continue;
            best = p;
            bd = d;
        }
        return best;
    }

    static Claim claimAt(ServerLevel lv, BlockPos p) {
        MinecraftServer s = lv.getServer();
        return lv != s.overworld() ? null : PropertyData.get(s.overworld()).claimAt(p.getX(), p.getZ());
    }

    /** The same rule as for machines (ShopRegistry.mayUse): members of the property, else whoever placed it and their company. */
    static boolean mayUse(ServerLevel lv, BlockPos pos, UUID who, UUID placer) {
        Claim c = claimAt(lv, pos);
        if (c != null && c.owner != null && c.isMember(who)) return true;
        if (c != null && c.owner != null && !who.equals(c.owner) && !c.ownerShares(who)) return false;
        return placer != null && Business.canUse(who, placer);
    }

    /** Same claim, or two claims of one owner close by, or (not both on claimed land) close by. */
    static boolean sameProperty(ServerLevel lv, BlockPos a, BlockPos b) {
        Claim x = claimAt(lv, a), y = claimAt(lv, b);
        if (x != null && x == y) return true;
        double d = a.distSqr(b);
        if (x != null && y != null && x.owner != null && y.owner != null) return x.owner.equals(y.owner) && d <= 4 * NEAR * NEAR;
        return d <= NEAR * NEAR;
    }

    /** The chunk range a computer (or robot) at {@code from} looks at: its claim, else NEAR blocks around: {x0, z0, x1, z1} in blocks. */
    static int[] area(ServerLevel lv, BlockPos from) {
        Claim c = claimAt(lv, from);
        if (c != null && c.x1 - c.x0 <= 256 && c.z1 - c.z0 <= 256) return new int[]{c.x0, c.z0, c.x1, c.z1};
        return new int[]{from.getX() - NEAR, from.getZ() - NEAR, from.getX() + NEAR, from.getZ() + NEAR};
    }

    /** Block entities of one kind on the property of {@code from}, nearest first. Looks only at loaded chunks of the property. */
    public static <T extends BlockEntity> List<T> blockEntities(ServerLevel lv, BlockPos from, Class<T> type) {
        int[] a = area(lv, from);
        List<T> out = new ArrayList<>();
        for (int cx = a[0] >> 4; cx <= a[2] >> 4; cx++)
            for (int cz = a[1] >> 4; cz <= a[3] >> 4; cz++) {
                BlockPos probe = new BlockPos(cx << 4, from.getY(), cz << 4);
                if (!ChunkGate.has(lv, probe)) continue;
                for (BlockEntity be : lv.getChunk(cx, cz).getBlockEntities().values())
                    if (type.isInstance(be) && !be.isRemoved() && sameProperty(lv, from, be.getBlockPos())) out.add(type.cast(be));
            }
        out.sort(Comparator.comparingDouble((T be) -> be.getBlockPos().distSqr(from)));
        return out;
    }
}
