/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.security;

import net.indcomplex.core.Reg;
import net.indcomplex.core.Reg.Tab;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class SecBlocks {
    private SecBlocks() {}

    private static Properties locked() { return Properties.of().strength(-1f, 3600000f).sound(SoundType.NETHERITE_BLOCK).noOcclusion().pushReaction(PushReaction.BLOCK).noLootTable(); }

    public static final DeferredBlock<VaultDoorBlock> VAULT_DOOR = Reg.BLOCKS.register("vault_door", () -> new VaultDoorBlock(locked()));
    public static final DeferredBlock<VaultFrameBlock> VAULT_FRAME = Reg.BLOCKS.register("vault_frame", () -> new VaultFrameBlock(locked()));
    public static final DeferredBlock<VaultShelfBlock> VAULT_SHELF = Reg.BLOCKS.register("vault_shelf", () -> new VaultShelfBlock(locked()));
    public static final DeferredBlock<SecuredCrateBlock> SECURED_CRATE = Reg.BLOCKS.register("secured_crate", () -> new SecuredCrateBlock(locked()));
    public static final DeferredBlock<SecurityCameraBlock> SECURITY_CAMERA = Reg.BLOCKS.register("security_camera",
            () -> new SecurityCameraBlock(Properties.of().strength(2f, 6f).sound(SoundType.METAL).noOcclusion()));
    public static final DeferredBlock<AlarmSirenBlock> ALARM_SIREN = Reg.BLOCKS.register("alarm_siren",
            () -> new AlarmSirenBlock(Properties.of().strength(2f, 6f).sound(SoundType.METAL).noOcclusion().lightLevel(s -> s.getValue(AlarmSirenBlock.ACTIVE) ? 12 : 0)));
    public static final DeferredBlock<FenceDeskBlock> FENCE_DESK = Reg.BLOCKS.register("fence_desk",
            () -> new FenceDeskBlock(Properties.of().strength(-1f, 3600000f).sound(SoundType.WOOD).noOcclusion().noLootTable()));

    public static final DeferredBlock<BankTillBlock> BANK_TILL = Reg.BLOCKS.register("bank_till",
            () -> new BankTillBlock(Properties.of().strength(-1f, 3600000f).sound(SoundType.METAL).noOcclusion().noLootTable()));
    public static final DeferredBlock<CrackedVaultWallBlock> CRACKED_VAULT_WALL = Reg.BLOCKS.register("cracked_vault_wall",
            () -> new CrackedVaultWallBlock(Properties.of().strength(-1f, 3600000f).sound(SoundType.NETHERITE_BLOCK).pushReaction(PushReaction.BLOCK).noLootTable()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<VaultDoorBlockEntity>> VAULT_DOOR_BE = Reg.BLOCK_ENTITIES.register("vault_door",
            () -> BlockEntityType.Builder.of(VaultDoorBlockEntity::new, VAULT_DOOR.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AlarmSirenBlockEntity>> SIREN_BE = Reg.BLOCK_ENTITIES.register("alarm_siren",
            () -> BlockEntityType.Builder.of(AlarmSirenBlockEntity::new, ALARM_SIREN.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SecurityCameraBlockEntity>> CAMERA_BE = Reg.BLOCK_ENTITIES.register("security_camera",
            () -> BlockEntityType.Builder.of(SecurityCameraBlockEntity::new, SECURITY_CAMERA.get()).build(null));

    /** Vault door item: placement needs the whole 3x3 free. */
    static class VaultDoorItem extends BlockItem {
        VaultDoorItem(Block b, Item.Properties p) { super(b, p); }
        @Override protected boolean canPlace(BlockPlaceContext c, BlockState s) {
            return super.canPlace(c, s) && VaultDoorBlock.cellsFree(c.getLevel(), c.getClickedPos().relative(c.getClickedFace()), s.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING));
        }
    }

    /** Block item that places a particular variant (cash crate, gold/bond shelf). */
    static class VariantItem extends BlockItem {
        final java.util.function.UnaryOperator<BlockState> mod;
        VariantItem(Block b, Item.Properties p, java.util.function.UnaryOperator<BlockState> mod) { super(b, p); this.mod = mod; }
        @Override protected BlockState getPlacementState(BlockPlaceContext c) { BlockState s = super.getPlacementState(c); return s == null ? null : mod.apply(s); }
    }

    static void items() {
        Reg.item("vault_door", p -> new VaultDoorItem(VAULT_DOOR.get(), p), Tab.ECONOMY);
        Reg.item("vault_shelf", p -> new BlockItem(VAULT_SHELF.get(), p), Tab.ECONOMY);
        Reg.item("secured_crate", p -> new BlockItem(SECURED_CRATE.get(), p), Tab.ECONOMY);
        Reg.item("secured_cash_crate", p -> new VariantItem(SECURED_CRATE.get(), p, s -> s.setValue(SecuredCrateBlock.KIND, Loot.CrateKind.CASH)), Tab.ECONOMY);
        Reg.item("vault_shelf_gold", p -> new VariantItem(VAULT_SHELF.get(), p, s -> s.setValue(VaultShelfBlock.KIND, Loot.ShelfKind.GOLD)), Tab.ECONOMY);
        Reg.item("vault_shelf_bonds", p -> new VariantItem(VAULT_SHELF.get(), p, s -> s.setValue(VaultShelfBlock.KIND, Loot.ShelfKind.BONDS)), Tab.ECONOMY);
        Reg.item("vault_shelf_jewels", p -> new VariantItem(VAULT_SHELF.get(), p, s -> s.setValue(VaultShelfBlock.KIND, Loot.ShelfKind.JEWELS)), Tab.ECONOMY);
        Reg.item("bank_till", p -> new BlockItem(BANK_TILL.get(), p), Tab.ECONOMY);
        Reg.item("cracked_vault_wall", p -> new BlockItem(CRACKED_VAULT_WALL.get(), p), Tab.ECONOMY);
        Reg.item("security_camera", p -> new BlockItem(SECURITY_CAMERA.get(), p), Tab.DEFENSE);
        Reg.item("alarm_siren", p -> new BlockItem(ALARM_SIREN.get(), p), Tab.DEFENSE);
        Reg.item("fence_desk", p -> new BlockItem(FENCE_DESK.get(), p), Tab.ECONOMY);
    }
}
