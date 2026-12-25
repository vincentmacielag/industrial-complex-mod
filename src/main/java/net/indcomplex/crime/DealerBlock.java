/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.crime;

import com.mojang.serialization.MapCodec;
import net.indcomplex.core.Hooks;
import net.indcomplex.economy.Prices;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.*;

public class DealerBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<DealerBlock> CODEC = simpleCodec(DealerBlock::new);
    public static final double RATE = 0.70;
    static final String[] POOL = {"service_pistol", "heavy_revolver", "smg", "carbine", "assault_rifle", "battle_rifle", "marksman_rifle", "shotgun", "light_machine_gun",
            "pistol_ammo", "rifle_ammo", "shotgun_shells", "magnum_ammo", "bullpup_rifle", "combat_shotgun", "grenade_launcher", "bmg_ammo"};
    private static final Map<UUID, Integer> CURSOR = new HashMap<>();

    public DealerBlock(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH)); }
    @Override protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite()); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Block.box(0, 0, 1, 16, 15, 15); }

    /** This window's stock: 4 guns and 2 ammo types, picked from the day-and-a-bit clock so every dealer in the world agrees. */
    public static List<String> stock(Level l) {
        long window = l.getGameTime() / 24000L;
        Random r = new Random(window * 7919L + 13);
        List<String> g = new ArrayList<>(Arrays.asList(POOL).subList(0, 9)), a = new ArrayList<>(Arrays.asList(POOL).subList(9, 13));
        Collections.shuffle(g, r); Collections.shuffle(a, r);
        List<String> out = new ArrayList<>(g.subList(0, 4)); out.addAll(a.subList(0, 2));
        return out;
    }
    public static long price(String id) {
        long base = 0;
        try { base = Prices.base("indcomplex:" + id); } catch (Exception ignored) { }
        if (base <= 0) base = id.endsWith("ammo") || id.endsWith("shells") ? 60 : 1200;
        return Math.max(10, Math.round(base * 1.15 * RATE / 10.0) * 10);
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos p, Player pl, BlockHitResult hit) {
        if (l.isClientSide || !(pl instanceof ServerPlayer sp)) return InteractionResult.sidedSuccess(l.isClientSide);
        if (Hooks.isWanted.is(sp)) { sp.displayClientMessage(Component.literal("\"Cops are on you. Come back clean.\"").withStyle(ChatFormatting.RED), true); return InteractionResult.CONSUME; }
        if (sp.isShiftKeyDown() && sp.getMainHandItem().is(net.minecraft.world.item.Items.PAPER)) { Hooks.openService(sp, "arms_underground", true); return InteractionResult.CONSUME; }   // r6 link: gun running
        List<String> st = stock(l);
        int cur = CURSOR.getOrDefault(sp.getUUID(), 0) % st.size();
        if (!sp.isShiftKeyDown()) {
            cur = (cur + 1) % st.size(); CURSOR.put(sp.getUUID(), cur);
            sp.displayClientMessage(Component.literal("Dealer: " + name(st.get(cur)) + " $" + String.format("%,d", price(st.get(cur))) + "  (" + (cur + 1) + "/" + st.size() + ")  Sneak + click to buy, click to see the next. Holding paper: sneak + click for gun-running jobs.").withStyle(ChatFormatting.GOLD), true);
            return InteractionResult.CONSUME;
        }
        String id = st.get(cur); long pr = price(id);
        var item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("indcomplex:" + id));
        if (item.isEmpty()) return InteractionResult.CONSUME;
        if (!Hooks.charge.charge(sp, pr, "Back-room deal")) { sp.displayClientMessage(Component.literal("\"Cash only. $" + String.format("%,d", pr) + ".\"").withStyle(ChatFormatting.RED), true); return InteractionResult.CONSUME; }
        ItemStack out = new ItemStack(item.get(), id.endsWith("ammo") || id.endsWith("shells") ? 32 : 1);
        if (!id.endsWith("ammo") && !id.endsWith("shells")) Frisk.mark(out);
        if (!sp.getInventory().add(out)) sp.drop(out, false);
        sp.displayClientMessage(Component.literal("Deal done: " + name(id) + ". \"Never saw you.\"").withStyle(ChatFormatting.GREEN), true);
        return InteractionResult.CONSUME;
    }
    static String name(String id) { StringBuilder b = new StringBuilder(); for (String w : id.split("_")) b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)).append(' '); return b.toString().trim(); }
}
