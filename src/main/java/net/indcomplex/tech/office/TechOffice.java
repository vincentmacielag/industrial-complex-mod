/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.tech.office;

import net.indcomplex.business.BizData;
import net.indcomplex.core.Checks;
import net.indcomplex.core.Reg;
import net.indcomplex.power.PowerGrid;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.tech.Tech;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.UseItemOnBlockEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.UUID;

public final class TechOffice {
    private TechOffice() {}

    public static final String OFF = "Office computers are switched off on this server. Your computer is safe: break it to take it back.";

    public static final DeferredBlock<OfficeBlock> COMPUTER = Reg.BLOCKS.register("office_computer",
            () -> new OfficeBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.0f, 6.0f).sound(SoundType.METAL)
                    .noOcclusion().noLootTable().pushReaction(PushReaction.BLOCK)
                    .lightLevel(s -> s.getValue(OfficeBlock.LIT) ? 7 : 0)));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<OfficeBE>> BE = Reg.BLOCK_ENTITIES.register("office_computer",
            () -> BlockEntityType.Builder.of(OfficeBE::new, COMPUTER.get()).build(null));

    public static void init(IEventBus modBus) {
        modBus.addListener(OfficeNet::register);
        NeoForge.EVENT_BUS.addListener(TechOffice::useItem);
        NeoForge.EVENT_BUS.addListener(TechOffice::onBreak);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> OfficeNet.signOut(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> OfficeNet.clear());
    }

    /** Which kind of computer this item sets down, or null when it is not one. */
    public static OfficeBlock.Kind kindOf(ItemStack s) {
        if (s.isEmpty()) return null;
        String id = BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
        for (OfficeBlock.Kind k : OfficeBlock.Kind.values()) if (id.equals("indcomplex:" + k.item)) return k;
        return null;
    }

    /** A laptop runs on its battery; the others need a generator or town power like a machine. */
    public static boolean runs(OfficeBlock.Kind kind, boolean powered) { return kind == OfficeBlock.Kind.LAPTOP || powered; }

    public static boolean powered(ServerLevel lv, BlockPos pos) { return PowerGrid.powered(lv, pos); }

    /** True when some company holds both players. */
    static boolean shareCompany(BizData bd, UUID a, UUID b) {
        for (BizData.Biz x : bd.biz.values()) if (x.members.containsKey(a) && x.members.containsKey(b)) return true;
        return false;
    }

    static boolean mayUse(BizData bd, Claim c, UUID who, UUID owner) {
        if (owner == null || who.equals(owner) || shareCompany(bd, who, owner)) return true;
        return c != null && c.owner != null && c.isMember(who);
    }

    static boolean mayUse(ServerPlayer p, ServerLevel lv, BlockPos pos, OfficeBE be) {
        Claim c = lv == lv.getServer().overworld() ? PropertyData.get(lv).claimAt(pos.getX(), pos.getZ()) : null;
        return p.hasPermissions(2) || mayUse(BizData.get(p.server), c, p.getUUID(), be.owner);
    }

    /** Who may break it and so take the item: whoever set it down, and the owner of the property. Signing in is not enough. */
    static boolean mayTake(Claim c, UUID who, UUID owner) {
        return owner == null || who.equals(owner) || c != null && who.equals(c.owner);
    }

    static boolean mayTake(ServerPlayer p, ServerLevel lv, BlockPos pos, OfficeBE be) {
        Claim c = lv == lv.getServer().overworld() ? PropertyData.get(lv).claimAt(pos.getX(), pos.getZ()) : null;
        return p.hasPermissions(2) || mayTake(c, p.getUUID(), be.owner);
    }

    static String belongs(OfficeBE be) { return "This computer belongs to " + (be.ownerName.isEmpty() ? "someone else" : be.ownerName) + "."; }

    /** Sets the block down with the stack in it. The caller has checked the place; the stack passed in is copied, not used up. */
    static boolean put(ServerLevel lv, BlockPos pos, Direction facing, ItemStack stack, UUID owner, String ownerName) {
        OfficeBlock.Kind kind = kindOf(stack);
        if (kind == null) return false;
        lv.setBlock(pos, state(lv, pos, kind, facing), 3);
        if (!(lv.getBlockEntity(pos) instanceof OfficeBE be)) return false;
        be.set(stack.copyWithCount(1), owner, ownerName);
        return true;
    }

    private static BlockState state(ServerLevel lv, BlockPos pos, OfficeBlock.Kind kind, Direction facing) {
        return COMPUTER.get().defaultBlockState().setValue(OfficeBlock.KIND, kind).setValue(OfficeBlock.FACING, facing)
                .setValue(OfficeBlock.LIT, Tech.on() && runs(kind, powered(lv, pos)));
    }

    /** Sets a held computer down. Null = done; otherwise the sentence for the player, and the stack is untouched. */
    static String tryPlace(ServerPlayer p, BlockPos clicked, Direction face, ItemStack stack) {
        OfficeBlock.Kind kind = kindOf(stack);
        if (kind == null) return "";
        if (!Tech.on()) return "Office computers are switched off on this server. Your computer stays in your inventory.";
        if (face != Direction.UP) return "Click the top of a desk, table or floor to set the computer down.";
        ServerLevel lv = p.serverLevel();
        BlockPos pos = clicked.above();
        if (!lv.getBlockState(pos).canBeReplaced() || !lv.getFluidState(pos).isEmpty()) return "There is no room for the computer there.";
        if (!p.mayUseItemAt(pos, face, stack) || !lv.mayInteract(p, pos)) return "You cannot place things here.";
        BlockSnapshot before = BlockSnapshot.create(lv.dimension(), lv, pos);
        lv.setBlock(pos, state(lv, pos, kind, p.getDirection().getOpposite()), 3);
        if (EventHooks.onBlockPlace(p, before, face) || !(lv.getBlockEntity(pos) instanceof OfficeBE be)) {
            before.restore(3);
            return "You cannot place things here.";
        }
        be.set(stack.copyWithCount(1), p.getUUID(), p.getGameProfile().getName());
        stack.shrink(1);
        lv.playSound(null, pos, SoundType.METAL.getPlaceSound(), net.minecraft.sounds.SoundSource.BLOCKS, 1f, 1f);
        return null;
    }

    /** Only after the clicked block had its turn, so putting a computer into a machine or a rack still works as before. */
    private static void useItem(UseItemOnBlockEvent e) {
        if (e.getUsePhase() != UseItemOnBlockEvent.UsePhase.ITEM_AFTER_BLOCK || e.getPlayer() == null) return;
        if (kindOf(e.getItemStack()) == null) return;
        if (e.getPlayer() instanceof ServerPlayer p) {
            String why = tryPlace(p, e.getPos(), e.getFace(), e.getItemStack());
            if (why != null && !why.isEmpty()) p.displayClientMessage(Component.literal(why), true);
        }
        e.cancelWithResult(ItemInteractionResult.sidedSuccess(e.getLevel().isClientSide));
    }

    private static void onBreak(BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || !(e.getLevel() instanceof ServerLevel lv)) return;
        if (!(lv.getBlockEntity(e.getPos()) instanceof OfficeBE be) || mayTake(p, lv, e.getPos(), be)) return;
        e.setCanceled(true);
        p.displayClientMessage(Component.literal(belongs(be) + " Only they or the owner of the land can take it."), true);
    }

    public static void check(Checks.Report r, Runnable done) { OfficeCheck.run(r, done); }
}
