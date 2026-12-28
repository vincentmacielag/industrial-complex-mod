/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.cargo;

import com.mojang.serialization.MapCodec;
import net.indcomplex.core.Companies;
import net.indcomplex.core.Reg;
import net.indcomplex.core.Shops;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.*;

/** The Dispatch Desk and the Loading Bay, and the shop that sells them. */
public final class CargoBlocks {
    private CargoBlocks() {}
    public static final String SELLER = "harbor_supply";

    public static final DeferredBlock<DeskBlock> DESK = Reg.BLOCKS.register("dispatch_desk", () -> new DeskBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.0f, 4.0f).sound(SoundType.WOOD).noOcclusion()));
    public static final DeferredBlock<BayBlock> BAY = Reg.BLOCKS.register("loading_bay", () -> new BayBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0f, 6.0f).sound(SoundType.METAL)));
    static {
        Reg.item("dispatch_desk", p -> new BlockItem(DESK.get(), p), Reg.Tab.ECONOMY);
        Reg.item("loading_bay", p -> new BlockItem(BAY.get(), p), Reg.Tab.ECONOMY);
    }

    /** Touches the class (registration) and puts the two blocks up for sale. */
    static void init() {
        Companies.register(SELLER, "Harbor Supply Co.", Companies.Kind.SUPPLIER, "shipwright", "Dispatch Desks, Loading Bays and port gear for shipping companies");
        Shops.price("indcomplex:dispatch_desk", CargoPrices.DISPATCH_DESK, Shops.GEAR);
        Shops.price("indcomplex:loading_bay", CargoPrices.LOADING_BAY, Shops.GEAR);
        Shops.SELLERS.put(SELLER, (id, day) -> id.equals("indcomplex:dispatch_desk") || id.equals("indcomplex:loading_bay")
                || id.equals("indcomplex:port_office") || id.equals("indcomplex:cargo_pier") || id.equals("indcomplex:cargo_shed") || id.equals("indcomplex:cargo_crane") ? 1.0 : 0);
    }

    static boolean workersMayUse(ServerLevel lv, BlockPos pos, String account) {
        if (!net.indcomplex.mining.OreApi.on() || account.isEmpty() || lv != lv.getServer().overworld()) return false;
        var claim = net.indcomplex.property.PropertyData.get(lv).claimAt(pos.getX(), pos.getZ());
        if (claim == null || claim.owner == null) return false;
        if (account.equals(net.indcomplex.mining.OreApi.account(claim))) return true;
        CargoEngine g = Cargo.engine(lv.getServer());
        if (Env.bizId(account).isEmpty()) return claim.isMember(UUID.fromString(account));
        return g.env.role(account, claim.owner) >= net.indcomplex.business.BizData.PARTNER;
    }

    /**
     * The item handler of a Loading Bay. Only for callers that name no side (hired workers, robots, orders): hoppers and pipes
     * ask with a side and get nothing, so one dug under the bay cannot drain it.
     */
    static net.neoforged.neoforge.items.IItemHandler bayHandler(Level level, BlockPos pos, Direction side) {
        if (side != null || !(level instanceof ServerLevel lv)) return null;
        CargoData d = CargoData.get(lv.getServer());
        String account = BayBlock.accountOf(d, pos);
        return workersMayUse(lv, pos, account) ? new BayStore(d, account, Places.bayId(pos)) : null;
    }

    public static List<List<BlockPos>> orderBays(net.minecraft.server.MinecraftServer s, UUID owner) {
        List<List<BlockPos>> out = new ArrayList<>();   // one list per account and island: those bays all show the same goods
        if (!net.indcomplex.mining.OreApi.on()) return out;
        CargoEngine g = Cargo.engine(s);
        for (var e : g.data.bays.entrySet()) {
            if (g.env.role(e.getKey(), owner) < net.indcomplex.business.BizData.PARTNER) continue;
            java.util.Map<String, List<BlockPos>> isles = new java.util.LinkedHashMap<>();
            for (long p : e.getValue())
                isles.computeIfAbsent(g.data.key(e.getKey(), Places.bayId(BlockPos.of(p))), k -> new ArrayList<>()).add(BlockPos.of(p));
            out.addAll(isles.values());
        }
        return out;
    }

    /**
     * Registers a Loading Bay at pos in CargoData.bays under the active company account of the claim it stands on,
     * else fallbackBiz (if active), else owner's personal UUID. Returns the resolved account key (or "").
     */
    public static String registerBay(ServerLevel lv, BlockPos pos, UUID owner, String fallbackBiz) {
        if (lv == null || pos == null || lv != lv.getServer().overworld()) return "";
        var claim = net.indcomplex.property.PropertyData.get(lv).claimAt(pos.getX(), pos.getZ());
        String acc = "";
        if (claim != null && claim.company()) acc = "biz:" + claim.biz;
        else if (fallbackBiz != null && !fallbackBiz.isEmpty() && net.indcomplex.business.Business.nameOf(fallbackBiz) != null) acc = "biz:" + fallbackBiz;
        else if (owner != null) acc = owner.toString();
        else if (claim != null && claim.owner != null) acc = claim.owner.toString();
        if (acc.isEmpty()) return "";
        BayBlock.set(CargoData.get(lv.getServer()), pos, acc);
        return acc;
    }

    public abstract static class Facing extends HorizontalDirectionalBlock {
        Facing(Properties p) {
            super(p);
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    }

    public static class DeskBlock extends Facing {
        public static final MapCodec<DeskBlock> CODEC = simpleCodec(DeskBlock::new);
        public DeskBlock(Properties p) { super(p); }
        @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player pl, BlockHitResult hit) {
            if (!level.isClientSide && pl instanceof ServerPlayer sp) DeskServer.open(sp, pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    public static class BayBlock extends Facing {
        public static final MapCodec<BayBlock> CODEC = simpleCodec(BayBlock::new);
        public BayBlock(Properties p) { super(p); }
        @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

        private static String accountOf(CargoData d, BlockPos pos) {
            for (var e : d.bays.entrySet()) if (e.getValue().contains(pos.asLong())) return e.getKey();
            return "";
        }

        private static void set(CargoData d, BlockPos pos, String account) {
            d.bays.values().forEach(x -> x.remove(pos.asLong()));
            if (account != null) {
                d.bays.computeIfAbsent(account, a -> new HashSet<>()).add(pos.asLong());
                d.adopt(account);
            }
            d.setDirty();
        }

        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
            if (level instanceof ServerLevel sl && placer instanceof ServerPlayer p && sl == sl.getServer().overworld()) {
                String acc = registerBay(sl, pos, p.getUUID(), net.indcomplex.business.Business.payerOf(p));
                String who = acc.startsWith("biz:") ? Cargo.engine(sl.getServer()).env.name(acc) : "your own goods";
                p.sendSystemMessage(Component.literal("[Shipping] Loading Bay ready for " + who + ". Right-click it with a stack to store it here."));
            } else if (placer instanceof ServerPlayer p)
                p.sendSystemMessage(Component.literal("[Shipping] Trucks cannot come here: put the Loading Bay in the overworld."));
        }

        @Override protected void onRemove(BlockState s, Level level, BlockPos pos, BlockState now, boolean moved) {
            if (!now.is(this) && level instanceof ServerLevel sl && sl == sl.getServer().overworld()) set(CargoData.get(sl.getServer()), pos, null);
            super.onRemove(s, level, pos, now, moved);
        }

        @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player pl, BlockHitResult hit) {
            if (level.isClientSide || !(pl instanceof ServerPlayer p) || level != p.server.overworld()) return InteractionResult.sidedSuccess(level.isClientSide);
            CargoEngine g = Cargo.engine(p.server);
            String acc = accountOf(g.data, pos);
            if (!acc.isEmpty() && g.env.role(acc, p.getUUID()) < 0) {
                p.sendSystemMessage(Component.literal("[Shipping] This Loading Bay belongs to " + g.env.name(acc) + "."));
            } else if (p.isShiftKeyDown() || acc.isEmpty()) {
                List<String> mine = DeskServer.accounts(g, p.getUUID(), true);
                String next = mine.get((mine.indexOf(acc) + 1) % mine.size());
                set(g.data, pos, next);
                p.sendSystemMessage(Component.literal("[Shipping] This Loading Bay now serves " + g.env.name(next) + "."));
            } else {
                p.sendSystemMessage(Component.literal("[Shipping] " + g.data.used(acc, Places.bayId(pos)) + " of " + g.capacity(acc, CargoData.BAY)
                        + " stacks stored for " + g.env.name(acc) + " on this island. Send them with a truck from a Dispatch Desk."
                        + (!net.indcomplex.mining.OreApi.on() ? "" : workersMayUse((ServerLevel) level, pos, acc) ? " Hired workers and robots can use it like a chest."
                                : " Put it on your own land and hired workers and robots can use it.")));
            }
            return InteractionResult.CONSUME;
        }

        @Override protected net.minecraft.world.ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level level, BlockPos pos, Player pl,
                                                                                net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
            if (stack.isEmpty() || pl.isShiftKeyDown()) return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!level.isClientSide && pl instanceof ServerPlayer p && level == p.server.overworld()) {
                CargoEngine g = Cargo.engine(p.server);
                String acc = accountOf(g.data, pos);
                p.sendSystemMessage(Component.literal("[Shipping] " + (acc.isEmpty() ? "Right-click with an empty hand first to set up this Loading Bay."
                        : g.put(acc, p.getUUID(), Places.bayId(pos), stack).message())));
            }
            return net.minecraft.world.ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
