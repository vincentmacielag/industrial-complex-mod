/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.world;

import com.mojang.blaze3d.vertex.PoseStack;
import net.indcomplex.IndComplex;
import net.indcomplex.world.IndustrialNpc;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.gui.Font;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Humanoid player model with the company skin; name above, company line smaller and gray. */
public class NpcRenderer extends MobRenderer<IndustrialNpc, PlayerModel<IndustrialNpc>> {
    public NpcRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        // 041 moon2: people in space suits on the Moon; nobody else shows armour
        addLayer(new net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer<IndustrialNpc, PlayerModel<IndustrialNpc>, net.minecraft.client.model.HumanoidArmorModel<IndustrialNpc>>(this,
                new net.minecraft.client.model.HumanoidArmorModel<>(ctx.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)), new net.minecraft.client.model.HumanoidArmorModel<>(ctx.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), ctx.getModelManager()) {
            @Override public void render(PoseStack ps, MultiBufferSource buf, int light, IndustrialNpc npc, float a, float b, float c, float d, float e, float f) {
                if (npc.role().equals("mine_show_suit")) super.render(ps, buf, light, npc, a, b, c, d, e, f);
            }
        });
        addLayer(new CustomHeadLayer<>(this, ctx.getModelSet(), ctx.getItemInHandRenderer()));
    }

    @Override public ResourceLocation getTextureLocation(IndustrialNpc npc) {
        if (npc.role().equals(net.indcomplex.mining.MineShow.ROBOT)) return net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("indcomplex", "textures/entity/npc/mining_robot.png");
       
        return net.indcomplex.client.people.PeopleClient.tex(npc);
    }

    @Override protected boolean shouldShowName(IndustrialNpc npc) {
        return !npc.isInvisible() && entityRenderDispatcher.distanceToSqr(npc) < 20 * 20;
    }

    /** True when a shop sign is in front of the name tag, or close behind it so the name would lie over its words (rays at the tag, its sides and the company line above). */
    private boolean behindSign(IndustrialNpc npc, Vec3 tag) {
        Vec3 eye = entityRenderDispatcher.camera.getPosition(), d = tag.subtract(eye);
        Vec3 side = new Vec3(-d.z, 0, d.x).normalize().scale(0.6);
        for (int k = -1; k <= 1; k++) for (double up : new double[]{0, 0.3}) {
            Vec3 to = tag.add(side.scale(k)).add(0, up, 0);
            var hit = npc.level().clip(new ClipContext(eye, to.add(to.subtract(eye).normalize().scale(3)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, npc));
            if (hit.getType() != HitResult.Type.BLOCK) continue;
            String id = BuiltInRegistries.BLOCK.getKey(npc.level().getBlockState(hit.getBlockPos()).getBlock()).getPath();
            if (id.equals("sign_board") || id.equals("goods_sign") || id.equals("hanging_shop_sign")) return true;
        }
        return false;
    }

    @Override
    protected void renderNameTag(IndustrialNpc npc, Component unused, PoseStack ps, MultiBufferSource buf, int light, float pt) {
        Vec3 at = npc.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, npc.getViewYRot(pt));
        if (at == null || npc.npcName().isEmpty()) return;
        var info = npc.companyInfo();
        String role = npc.role();
        String line2 = info == null ? "" : info.name();
        if (role.equals("machinist") || role.equals("loader") || role.equals("hauler") || role.equals("salesperson")) line2 = Character.toUpperCase(role.charAt(0)) + role.substring(1) + (info == null ? "" : " - " + info.name());
        else if (role.equals("soldier") || role.equals("guard")) line2 = (info == null ? "" : info.name()) + " - " + (role.equals("soldier") ? "Soldier" : "Guard");
        var fab = net.indcomplex.chips.FabRole.of(role);
        if (fab != null) line2 = fab.title;
        String shown = npc.npcName();
        boolean yours = false;
        if (npc.company().startsWith("mine:")) {
            int bar = npc.company().indexOf('|');
            var me = net.minecraft.client.Minecraft.getInstance().player;
            yours = me != null && npc.company().substring(0, bar < 0 ? npc.company().length() : bar).contains(me.getUUID().toString());
            line2 = bar < 0 ? "" : npc.company().substring(bar + 1);
            if (yours) shown = npc.role().equals(net.indcomplex.mining.MineShow.ROBOT) ? "Your mining robot" : "Your miner";
        } else if (role.equals("union") && info != null) line2 = info.name() + " staff";
        boolean see = !npc.isDiscrete();
        if (behindSign(npc, npc.getPosition(pt).add(at.x, at.y + 0.5, at.z))) return;   // a name must not shine through a shop's name board
        ps.pushPose();
        ps.translate(at.x, at.y + 0.5, at.z);
        ps.mulPose(entityRenderDispatcher.cameraOrientation());
        ps.scale(0.025f, -0.025f, 0.025f);
        Font font = getFont();
        int bg = (int) (net.minecraft.client.Minecraft.getInstance().options.getBackgroundOpacity(0.25f) * 255f) << 24;
        // company line (smaller, gray) sits above the name
        if (!line2.isEmpty()) {
            ps.pushPose();
            ps.translate(0, -10.5f, 0);
            ps.scale(0.7f, 0.7f, 0.7f);
            Matrix4f m = ps.last().pose();
            Component c = Component.literal(line2);
            float x = -font.width(c) / 2f;
            font.drawInBatch(c, x, 0, 0x22FFFFFF, false, m, buf, Font.DisplayMode.SEE_THROUGH, bg, light);
            font.drawInBatch(c, x, 0, 0xFFB0B0B0, false, m, buf, Font.DisplayMode.NORMAL, 0, light);
            ps.popPose();
        }
        String waits = npc.getEntityData().get(IndustrialNpc.WAITS);
        if (!waits.isEmpty() && see && entityRenderDispatcher.distanceToSqr(npc) < 24 * 24) {
            var rows = font.split(Component.literal(waits), 190);
            ps.pushPose();
            ps.translate(0, -20f - 7.5f * (rows.size() - 1), 0);
            ps.scale(0.7f, 0.7f, 0.7f);
            for (int i = 0; i < rows.size(); i++) font.drawInBatch(rows.get(i), -font.width(rows.get(i)) / 2f, i * 10.5f, 0xFFFFB040, false, ps.last().pose(), buf, Font.DisplayMode.NORMAL, bg, light);
            ps.popPose();
        }
        Matrix4f m = ps.last().pose();
        Component n = Component.literal(shown);
        float x = -font.width(n) / 2f;
        font.drawInBatch(n, x, 0, 553648127, false, m, buf, see ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.NORMAL, bg, light);
        if (see) font.drawInBatch(n, x, 0, yours ? 0xFFFFC23D : -1, false, m, buf, Font.DisplayMode.NORMAL, 0, light);
        ps.popPose();
    }
}
