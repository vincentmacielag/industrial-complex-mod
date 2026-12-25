/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.armor;

import com.mojang.blaze3d.platform.InputConstants;
import net.indcomplex.IndComplex;
import net.indcomplex.armor.Armor;
import net.indcomplex.armor.ArmorTier;
import net.indcomplex.armor.BallisticArmorItem;
import net.indcomplex.core.Reg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.Camera;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.common.NeoForge;

import java.util.HashMap;
import java.util.Map;

/** Client side of the armor module: 3D armor layers, key, HUD, first-person sleeves, dev camera command. */
public final class ArmorClient {
    private ArmorClient() {}

    static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final Map<String, ArmorModels.Built> BUILT = new HashMap<>();
    private static final Map<String, ArmorModel> CACHE = new HashMap<>();
    public static KeyMapping NVG_KEY;

    static String key(ArmorTier t, EquipmentSlot s) { return t.id + "_" + s.getName(); }
    static ModelLayerLocation layer(ArmorTier t, EquipmentSlot s) { return new ModelLayerLocation(Reg.id("armor_" + key(t, s)), "main"); }

    static ArmorModel model(ArmorTier t, EquipmentSlot s) {
        return CACHE.computeIfAbsent(key(t, s), k -> {
            ArmorModels.Built b = BUILT.get(k);
            return new ArmorModel(Minecraft.getInstance().getEntityModels().bakeLayer(layer(t, s)), b.spec());
        });
    }

    // ---------------------------------------------------------------- mod bus
    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModEvents {
        @SubscribeEvent
        public static void layers(EntityRenderersEvent.RegisterLayerDefinitions e) {
            for (ArmorTier t : ArmorTier.values())
                for (EquipmentSlot s : SLOTS) {
                    ArmorModels.Built b = ArmorModels.build(t, s);
                    BUILT.put(key(t, s), b);
                    e.registerLayerDefinition(layer(t, s), () -> b.layer());
                }
        }

        @SubscribeEvent
        public static void reload(RegisterClientReloadListenersEvent e) {
            e.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) rm -> CACHE.clear());
        }

        @SubscribeEvent
        public static void extensions(RegisterClientExtensionsEvent e) {
            for (ArmorTier t : ArmorTier.values()) {
                for (var holder : Armor.SETS.get(t).values()) {
                    ArmorItem item = holder.get();
                    EquipmentSlot slot = item.getEquipmentSlot();
                    e.registerItem(new IClientItemExtensions() {
                        @Override
                        public HumanoidModel<?> getHumanoidArmorModel(LivingEntity entity, ItemStack stack, EquipmentSlot s, HumanoidModel<?> original) {
                            ArmorModel m = model(t, slot);
                            m.nvg = slot == EquipmentSlot.HEAD && Armor.nvgOn(stack);
                            int md = slot == EquipmentSlot.CHEST && t == ArmorTier.EXO ? net.indcomplex.armor.SuitAbilities.mods(stack) : 0;
                            m.minigun = (md & 1) != 0; m.launcher = (md & 2) != 0;
                            m.powered = t != ArmorTier.EXO || entity == null || Armor.energy(Armor.chest(entity)) > 0;
                            return m;
                        }
                    }, item);
                }
            }
        }

        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent e) {
            NVG_KEY = new KeyMapping("key.indcomplex.nvg", InputConstants.KEY_N, "key.categories.indcomplex");
            e.register(NVG_KEY);
        }

        @SubscribeEvent
        public static void colors(RegisterColorHandlersEvent.Item e) {
            // tactical pieces: tintindex 1 = camo overlay layer (grayscale texture tinted by camo colour)
            e.register((stack, idx) -> {
                if (idx != 1) return -1;
                return switch (Armor.camo(stack)) {
                    case "tan" -> 0xFFC8AE7A;
                    case "woodland" -> 0xFF5B7A3A;
                    case "desert" -> 0xFFD2B48C;
                    case "arctic" -> 0xFFE8EEF4;
                    default -> 0xFF2B2B2E;
                };
            }, Armor.SETS.get(ArmorTier.TACTICAL).values().stream().map(h -> (net.minecraft.world.item.Item) h.get()).toArray(net.minecraft.world.item.Item[]::new));
        }

        @SubscribeEvent
        public static void gui(RegisterGuiLayersEvent e) {
            e.registerAbove(VanillaGuiLayers.HOTBAR, Reg.id("exo_hud"), new ExoHud());
        }
    }

    // ---------------------------------------------------------------- game bus
    @EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class GameEvents {
        @SubscribeEvent
        public static void tick(ClientTickEvent.Post e) {
            if (NVG_KEY == null) return;
            while (NVG_KEY.consumeClick()) {
                if (Minecraft.getInstance().player != null) PacketDistributor.sendToServer(new Armor.ToggleNvg());
            }
        }

        @SubscribeEvent
        public static void arm(RenderArmEvent e) {
            if (net.indcomplex.client.arsenal.GunClient.holdingGun(e.getPlayer().getMainHandItem())) return;
            ItemStack chest = e.getPlayer().getItemBySlot(EquipmentSlot.CHEST);
            if (!(chest.getItem() instanceof BallisticArmorItem b)) return;
            if (net.indcomplex.client.arsenal.GunClient.holdingGun(e.getPlayer().getMainHandItem())) return;
            ArmorModel m = model(b.tier, EquipmentSlot.CHEST);
            m.powered = b.tier != ArmorTier.EXO || Armor.energy(chest) > 0;
            boolean right = e.getArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
            e.getPoseStack().pushPose();
            m.renderArm(b.tier, right, e.getPoseStack(), e.getMultiBufferSource(), BallisticArmorItem.atlas(b.tier, chest), e.getPackedLight());
            e.getPoseStack().popPose();
        }

        @SubscribeEvent
        public static void commands(RegisterClientCommandsEvent e) {
            var d = e.getDispatcher();
            d.register(net.minecraft.commands.Commands.literal("armordev").then(net.minecraft.commands.Commands.literal("cam")
                    .then(net.minecraft.commands.Commands.argument("mode", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(ctx -> {
                        String m = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "mode");
                        var opt = Minecraft.getInstance().options;
                        opt.setCameraType(switch (m) {
                            case "back" -> net.minecraft.client.CameraType.THIRD_PERSON_BACK;
                            case "front" -> net.minecraft.client.CameraType.THIRD_PERSON_FRONT;
                            default -> net.minecraft.client.CameraType.FIRST_PERSON;
                        });
                        return 1;
                    }))));
        }
    }
}
