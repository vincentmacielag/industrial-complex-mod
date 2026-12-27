/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.client.arsenal;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.indcomplex.IndComplex;
import net.indcomplex.arsenal.Attach;
import net.indcomplex.core.Reg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Gun item models: every gun is authored as separate part models (body, bolt, mag, extended mag, camo variants, attachments) registered as
 * additional models. The item's own model is wrapped so that (a) the inventory shows a clean 2D icon, (b) hand / ground / frame views show a
 * composite 3D model with the fitted attachments and camo, (c) first person renders the parts individually for animation.
 */
@EventBusSubscriber(modid = IndComplex.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class GunModels {
    private GunModels() {}

    public static final String[] CAMOS = {"black", "tan", "woodland", "desert", "arctic", "carbon"};
    private static final Map<String, ModelResourceLocation> MRL = new HashMap<>();
    static ModelResourceLocation mrl(String path) { return MRL.computeIfAbsent(path, p -> ModelResourceLocation.standalone(Reg.id(p))); }

    static boolean exists(String path) { return net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(Reg.id("models/" + path + ".json")).isPresent(); }

    @SubscribeEvent
    public static void register(ModelEvent.RegisterAdditional e) {
        for (String id : GunGeo.GEO.keySet()) {
            e.register(mrl("item/gun/" + id + "_icon"));
            for (String k : new String[]{"body", "bolt", "mag", "magx"}) if (exists("item/gun/" + id + "_" + k)) e.register(mrl("item/gun/" + id + "_" + k));
            for (String c : CAMOS) for (String k : new String[]{"body", "bolt"}) e.register(mrl("item/gun/" + id + "_" + k + "__" + c));
        }
        for (String a : GunGeo.ATT.keySet()) e.register(mrl("item/att/" + a));
        e.register(mrl("item/gun/muzzle_flash"));
        e.register(mrl("item/gun/heavy_mg_body"));
    }

    @SubscribeEvent
    public static void bake(ModelEvent.ModifyBakingResult e) {
        for (String id : GunGeo.GEO.keySet()) {
            ModelResourceLocation inv = new ModelResourceLocation(Reg.id(id), "inventory");
            BakedModel m = e.getModels().get(inv);
            if (m != null) e.getModels().put(inv, new GunBaked(m, id, null));
        }
    }

    static BakedModel part(String path) { return Minecraft.getInstance().getModelManager().getModel(mrl(path)); }

    static String camoSuffix(Attach a) { return a.camo().equals("none") ? "" : "__" + a.camo(); }

    static BakedModel body(String id, Attach a) { return part("item/gun/" + id + "_body" + camoSuffix(a)); }
    static BakedModel bolt(String id, Attach a) { return part("item/gun/" + id + "_bolt" + camoSuffix(a)); }
    static BakedModel mag(String id, Attach a) { return part("item/gun/" + id + (a.extMag() ? "_magx" : "_mag")); }
    static BakedModel att(String id) { return part("item/att/" + id); }

    // ------------------------------------------------------------------ composite
    private static final Map<String, GunBaked> CACHE = new HashMap<>();

    private static void collect(BakedModel m, List<BakedQuad> out, float dx, float dy, float dz) {
        RandomSource r = RandomSource.create(42);
        List<List<BakedQuad>> all = new ArrayList<>();
        for (Direction d : Direction.values()) all.add(m.getQuads(null, d, r));
        all.add(m.getQuads(null, null, r));
        for (List<BakedQuad> l : all) for (BakedQuad q : l) out.add(dx == 0 && dy == 0 && dz == 0 ? q : translate(q, dx, dy, dz));
    }

    static BakedQuad translate(BakedQuad q, float dx, float dy, float dz) {
        int[] v = q.getVertices().clone();
        for (int i = 0; i < 4; i++) {
            int b = i * 8;
            v[b] = Float.floatToRawIntBits(Float.intBitsToFloat(v[b]) + dx);
            v[b + 1] = Float.floatToRawIntBits(Float.intBitsToFloat(v[b + 1]) + dy);
            v[b + 2] = Float.floatToRawIntBits(Float.intBitsToFloat(v[b + 2]) + dz);
        }
        return new BakedQuad(v, q.getTintIndex(), q.getDirection(), q.getSprite(), q.isShade(), q.hasAmbientOcclusion());
    }

    /** Mount point (model px) -> block translation for an attachment model that is authored around (8,8,8). */
    static float[] off(float[] mount) { return new float[]{(mount[0] - 8) / 16f, (mount[1] - 8) / 16f, (mount[2] - 8) / 16f}; }

    static GunBaked composite(GunBaked base, Attach a) {
        String key = base.id + "|" + a.key();
        GunBaked c = CACHE.get(key);
        if (c != null) return c;
        GunGeo.Geo g = GunGeo.GEO.get(base.id);
        List<BakedQuad> q = new ArrayList<>();
        collect(body(base.id, a), q, 0, 0, 0);
        collect(bolt(base.id, a), q, 0, 0, 0);
        if (g.hasMag()) collect(mag(base.id, a), q, 0, 0, 0);
        if (!a.optic().isEmpty() && g.opticOk()) { float[] o = off(g.optic()); collect(att(a.optic()), q, o[0], o[1], o[2]); }
        if (!a.muzzle().isEmpty()) { float[] o = off(g.muzzleMount()); collect(att(a.muzzle()), q, o[0], o[1], o[2]); }
        if (!a.under().isEmpty() && g.underOk()) { float[] o = off(g.under()); collect(att(a.under()), q, o[0], o[1], o[2]); }
        c = new GunBaked(base.orig(), base.id, q);
        CACHE.put(key, c);
        return c;
    }

    /** Called after resource reload so stale composites are dropped. */
    public static void clear() { CACHE.clear(); }

    // ------------------------------------------------------------------ the wrapper
    public static final class GunBaked extends BakedModelWrapper<BakedModel> {
        final String id;
        final List<BakedQuad> quads;   // null = plain base model
        GunBaked(BakedModel base, String id, @Nullable List<BakedQuad> quads) { super(base); this.id = id; this.quads = quads; }
        BakedModel orig() { return originalModel; }

        @Override public List<BakedQuad> getQuads(@Nullable BlockState s, @Nullable Direction side, RandomSource r) {
            if (quads == null) return originalModel.getQuads(s, side, r);
            return side == null ? quads : List.of();
        }
        @Override public boolean usesBlockLight() { return false; }
        @Override public boolean isGui3d() { return true; }

        private final ItemOverrides overrides = new ItemOverrides() {
            @Override public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity entity, int seed) {
                if (quads != null) return model;
                Attach a = Attach.of(stack);
                if (a.equals(Attach.NONE)) return model;
                return composite(GunBaked.this, a);
            }
        };
        @Override public ItemOverrides getOverrides() { return quads == null ? overrides : ItemOverrides.EMPTY; }

        @Override
        public BakedModel applyTransform(ItemDisplayContext ctx, PoseStack ps, boolean left) {
            GunGeo.Geo g = GunGeo.GEO.get(id);
            switch (ctx) {
                case GUI -> { return part("item/gun/" + id + "_icon").applyTransform(ctx, ps, left); }
                case THIRD_PERSON_RIGHT_HAND, THIRD_PERSON_LEFT_HAND -> {
                    float s = g.scale() * 16f * TP_SCALE;
                    GunSize.Size sz = GunSize.of(id);
                    ps.translate(TP_OFF[0], TP_OFF[1], TP_OFF[2]);
                    if (sz.low()) {   // the arm hangs lower than the shoulder hold: turn the gun back up and straight
                        ps.mulPose(Axis.XP.rotation(Mth.HALF_PI + GunSize.LOW[0]));
                        ps.mulPose(Axis.YP.rotation(left ? -GunSize.LOW[1] : GunSize.LOW[1]));
                    }
                    ps.scale(s * sz.tpWide(), s * sz.tpWide(), s * sz.tpLen());
                    ps.mulPose(Axis.XP.rotationDegrees(TP_ROT[0])); ps.mulPose(Axis.YP.rotationDegrees(TP_ROT[1])); ps.mulPose(Axis.ZP.rotationDegrees(TP_ROT[2]));
                    ps.translate(-(g.gripR()[0] / 16f - 0.5f), -(g.gripR()[1] / 16f - 0.5f), -(g.gripR()[2] / 16f - 0.5f));
                }
                case FIRST_PERSON_RIGHT_HAND, FIRST_PERSON_LEFT_HAND -> {
                    float s = g.scale() * 16f * 0.5f;
                    ps.scale(s, s, s);
                    ps.translate(-(g.gripR()[0] / 16f - 0.5f), -(g.gripR()[1] / 16f - 0.5f), -(g.gripR()[2] / 16f - 0.5f));
                }
                case FIXED -> {
                    float s = 0.92f / 2.9f;      // longest gun ~46 px = 2.9 blocks of model space
                    ps.scale(s, s, s);
                    ps.mulPose(Axis.YP.rotationDegrees(-90));
                }
                case GROUND -> {
                    float s = g.scale() * 16f * 0.42f;
                    GunSize.Size sz = GunSize.of(id);
                    ps.translate(0, 0.12f, 0);
                    ps.scale(s * sz.tpWide(), s * sz.tpWide(), s * sz.tpLen());
                }
                default -> {
                    float s = g.scale() * 16f * 0.5f;
                    ps.scale(s, s, s);
                }
            }
            return this;
        }
    }

    /** third person tuning (hand frame: item -z = forward, +y = up when the crossbow-hold pose raises the arms). */
    public static float TP_SCALE = 0.75f;
    public static final float[] TP_ROT = {0, 0, 0};
    public static final float[] TP_OFF = {0, 0.0f, 0};

    // for ItemTransforms use by vanilla in a few paths
    @SuppressWarnings("unused") private static final ItemTransforms NONE = ItemTransforms.NO_TRANSFORMS;
}
