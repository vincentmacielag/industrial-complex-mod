/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.armor;

import net.indcomplex.armor.ArmorTier;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.world.entity.EquipmentSlot;

import java.util.ArrayList;
import java.util.List;

/**
 * Geometry of all 16 armor pieces: real 3D cube models on the humanoid parts (plates, pouches, straps, pistons, glowing cores...).
 * Textures: one 256x256 atlas per set made of 16 semantic 64x64 tiles (see tools/art/armor_art.py); every cube maps onto the tile of its material.
 */
public final class ArmorModels {
    private ArmorModels() {}

    /** Semantic material = tile in the atlas. */
    public enum M {
        PLATE, PLATE_DARK, FABRIC, WEBBING, TRIM, METAL, GLOW_A, GLOW_B, VISOR, RUBBER, ACCENT, PIPE, CHROME, VENT, PAD, LIGHT;
        public boolean glow() { return this == GLOW_A || this == GLOW_B; }
    }

    /** Which child parts exist: kind s = solid, g = always-glowing, n = glows only when night vision is on. */
    public record Spec(List<String[]> parts) {}

    public record Built(LayerDefinition layer, Spec spec) {}

    private static final class B {
        final MeshDefinition mesh = new MeshDefinition();
        final PartDefinition root = mesh.getRoot();
        final List<String[]> spec = new ArrayList<>();
        int n;

        B() {
            root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0, 0, 0));
            root.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.offset(0, 0, 0));
            root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.offset(0, 0, 0));
            root.addOrReplaceChild("right_arm", CubeListBuilder.create(), PartPose.offset(-5, 2, 0));
            root.addOrReplaceChild("left_arm", CubeListBuilder.create(), PartPose.offset(5, 2, 0));
            root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9f, 12, 0));
            root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9f, 12, 0));
        }

        Built done() { return new Built(LayerDefinition.create(mesh, 256, 256), new Spec(spec)); }

        private void add(String part, M m, char kind, float x, float y, float z, float w, float h, float d, PartPose pose) {
            String name = "c" + (n++);
            int u = (m.ordinal() % 4) * 64, v = (m.ordinal() / 4) * 64;
            root.getChild(part).addOrReplaceChild(name, CubeListBuilder.create().texOffs(u, v).addBox(x, y, z, w, h, d, CubeDeformation.NONE), pose);
            spec.add(new String[]{part, name, m.glow() ? (kind == 'n' ? "n" : "g") : "s"});
        }

        /** Attachment box (kind tag "mg" = minigun, "gl" = grenade launcher): only drawn while that module is installed. */
        void cm(String tag, String part, M m, float x, float y, float z, float w, float h, float d) {
            String name = "c" + (n++);
            int u = (m.ordinal() % 4) * 64, v = (m.ordinal() / 4) * 64;
            root.getChild(part).addOrReplaceChild(name, CubeListBuilder.create().texOffs(u, v).addBox(x, y, z, w, h, d, CubeDeformation.NONE), PartPose.ZERO);
            spec.add(new String[]{part, name, tag});
        }
        /** Box with min corner (x,y,z) in the part's local space. */
        void c(String part, M m, float x, float y, float z, float w, float h, float d) { add(part, m, 'c', x, y, z, w, h, d, PartPose.ZERO); }
        /** Glow box that only lights while night vision is on. */
        void cn(String part, M m, float x, float y, float z, float w, float h, float d) { add(part, m, 'n', x, y, z, w, h, d, PartPose.ZERO); }
        /** Box rotated (degrees) about pivot (px,py,pz) in part space. */
        void r(String part, M m, float x, float y, float z, float w, float h, float d, float rx, float ry, float rz, float px, float py, float pz) {
            add(part, m, 'c', x - px, y - py, z - pz, w, h, d,
                    PartPose.offsetAndRotation(px, py, pz, (float) Math.toRadians(rx), (float) Math.toRadians(ry), (float) Math.toRadians(rz)));
        }
        /** Symmetric pair on a central part (head/body) at +-ox (box centre). */
        void bi(String part, M m, float ox, float y, float z, float w, float h, float d) {
            c(part, m, ox - w / 2, y, z, w, h, d);
            c(part, m, -ox - w / 2, y, z, w, h, d);
        }
        /** Arm box: ox = outward offset of the box centre from the arm axis. */
        void arm(M m, float ox, float y, float z, float w, float h, float d) {
            c("right_arm", m, (-1 - ox) - w / 2, y, z, w, h, d);
            c("left_arm", m, (1 + ox) - w / 2, y, z, w, h, d);
        }
        /** Leg box: ox = outward offset of the box centre from the leg axis. */
        void leg(M m, float ox, float y, float z, float w, float h, float d) {
            c("right_leg", m, -ox - w / 2, y, z, w, h, d);
            c("left_leg", m, ox - w / 2, y, z, w, h, d);
        }
    }

    public static Built build(ArmorTier t, EquipmentSlot s) {
        B b = new B();
        switch (t) {
            case BALLISTIC -> ballistic(b, s);
            case TACTICAL -> tactical(b, s);
            case EOD -> eod(b, s);
            case EXO -> exo(b, s);
        }
        return b.done();
    }

    // =====================================================================================================  T1 BALLISTIC
    private static void ballistic(B b, EquipmentSlot s) {
        switch (s) {
            case HEAD -> {
                b.c("head", M.PLATE, -4.6f, -9.0f, -4.6f, 9.2f, 5.0f, 9.2f);
                b.c("head", M.PLATE, -3.8f, -9.7f, -3.8f, 7.6f, 0.7f, 7.6f);
                b.c("head", M.PLATE_DARK, -4.8f, -4.3f, -4.9f, 9.6f, 0.7f, 9.8f);          // rim
                b.c("head", M.PLATE, -5.1f, -5.6f, -2.6f, 0.7f, 3.8f, 5.2f);               // ear guards
                b.c("head", M.PLATE, 4.4f, -5.6f, -2.6f, 0.7f, 3.8f, 5.2f);
                b.c("head", M.PLATE_DARK, -4.0f, -3.9f, 4.2f, 8.0f, 3.0f, 0.8f);           // neck guard
                b.c("head", M.METAL, -1.5f, -8.2f, -5.4f, 3.0f, 2.4f, 0.9f);               // NVG mount
                b.c("head", M.TRIM, -1.0f, -7.6f, -5.7f, 2.0f, 0.8f, 0.4f);
                b.c("head", M.METAL, -0.7f, -10.4f, -3.6f, 1.4f, 0.7f, 7.2f);              // ridge
                b.bi("head", M.WEBBING, 4.25f, -4.0f, -1.2f, 0.45f, 4.2f, 1.4f);            // chin strap
                b.c("head", M.WEBBING, -4.25f, -0.2f, -3.2f, 8.5f, 0.6f, 2.2f);
                b.bi("head", M.METAL, 2.2f, -8.6f, -4.8f, 0.8f, 0.8f, 0.4f);                // rivets
            }
            case CHEST -> {
                b.c("body", M.FABRIC, -4.4f, -0.2f, -2.4f, 8.8f, 10.4f, 4.8f);
                b.bi("body", M.WEBBING, 2.8f, -0.8f, -2.6f, 1.8f, 0.7f, 5.2f);              // shoulder straps
                b.c("body", M.PLATE, -3.4f, 0.6f, -3.2f, 6.8f, 7.0f, 0.9f);                 // front plate
                b.c("body", M.PLATE, -2.8f, 7.4f, -3.2f, 5.6f, 1.6f, 0.9f);
                b.c("body", M.PLATE, -2.4f, 0.2f, -3.2f, 4.8f, 0.5f, 0.9f);
                b.c("body", M.PLATE_DARK, -0.4f, 1.0f, -3.5f, 0.8f, 7.0f, 0.4f);            // centre rib
                b.c("body", M.ACCENT, -1.3f, 2.0f, -3.45f, 2.6f, 0.9f, 0.25f);              // ID patch
                b.c("body", M.PLATE, -3.4f, 0.6f, 2.3f, 6.8f, 7.0f, 0.9f);                  // back plate
                b.c("body", M.PLATE, -2.8f, 7.4f, 2.3f, 5.6f, 1.6f, 0.9f);
                b.c("body", M.PLATE_DARK, -0.4f, 1.0f, 3.1f, 0.8f, 7.0f, 0.4f);
                b.bi("body", M.WEBBING, 4.55f, 2.8f, -2.3f, 0.6f, 6.4f, 4.6f);              // cummerbund
                b.bi("body", M.LIGHT, 4.55f, 3.6f, -1.0f, 0.7f, 1.6f, 2.0f);                // velcro tab
                b.c("body", M.WEBBING, -4.5f, 8.4f, -2.5f, 9.0f, 1.0f, 5.0f);               // lower hem
                b.arm(M.FABRIC, 0.05f, -0.5f, -2.3f, 4.6f, 3.4f, 4.6f);                     // sleeve
                b.arm(M.PLATE, 0.35f, -2.9f, -2.8f, 5.0f, 2.4f, 5.6f);                      // pauldron
                b.arm(M.PLATE_DARK, 0.4f, -3.5f, -2.3f, 4.2f, 0.7f, 4.6f);
                b.arm(M.PLATE, 0.4f, -0.8f, -2.6f, 4.8f, 1.1f, 5.2f);                       // lower lame
            }
            case LEGS -> {
                b.c("body", M.WEBBING, -4.4f, 9.0f, -2.5f, 8.8f, 2.6f, 5.0f);              // belt
                b.c("body", M.METAL, -1.1f, 9.5f, -2.9f, 2.2f, 1.5f, 0.5f);                // buckle
                b.c("body", M.TRIM, -0.7f, 9.8f, -3.0f, 1.4f, 0.9f, 0.2f);
                b.bi("body", M.PAD, 4.6f, 9.4f, -1.2f, 1.3f, 2.2f, 2.6f);                  // hip pouch
                b.leg(M.FABRIC, 0, -0.3f, -2.35f, 4.7f, 10.3f, 4.7f);
                b.leg(M.PAD, 0, 2.0f, -2.6f, 4.0f, 2.6f, 5.2f);                              // padding band
                b.leg(M.PLATE, 0, 6.0f, -3.15f, 3.8f, 3.2f, 0.9f);                          // knee pad
                b.leg(M.PLATE_DARK, 0, 6.4f, -3.45f, 2.8f, 2.4f, 0.4f);
                b.leg(M.WEBBING, 0, 5.2f, -2.55f, 4.9f, 0.6f, 5.1f);
            }
            case FEET -> {
                b.leg(M.WEBBING, 0, 9.0f, -2.5f, 5.0f, 2.2f, 5.0f);
                b.leg(M.RUBBER, 0, 10.6f, -3.9f, 4.7f, 1.4f, 1.6f);
                b.leg(M.PLATE, 0, 10.4f, -4.0f, 4.0f, 1.0f, 1.7f);
                b.leg(M.RUBBER, 0, 11.4f, -4.1f, 5.0f, 0.6f, 6.6f);
                b.leg(M.LIGHT, 0, 9.4f, -2.8f, 1.2f, 1.6f, 0.35f);
                b.leg(M.PLATE_DARK, 0, 9.2f, 2.45f, 4.0f, 2.0f, 0.5f);
            }
            default -> {}
        }
    }

    // =====================================================================================================  T2 TACTICAL
    private static void tactical(B b, EquipmentSlot s) {
        switch (s) {
            case HEAD -> {
                b.c("head", M.FABRIC, -4.55f, -9.1f, -4.55f, 9.1f, 4.9f, 9.1f);            // camo cover
                b.c("head", M.FABRIC, -3.9f, -9.7f, -3.9f, 7.8f, 0.6f, 7.8f);
                b.bi("head", M.METAL, 4.85f, -7.4f, -2.6f, 0.5f, 1.0f, 5.2f);              // ARC rails
                b.c("head", M.PLATE_DARK, -3.6f, -8.6f, -5.35f, 7.2f, 3.3f, 0.85f);        // shroud plate
                b.c("head", M.METAL, -1.3f, -8.0f, -6.5f, 2.6f, 0.9f, 1.3f);               // bracket
                b.c("head", M.METAL, -2.6f, -8.9f, -8.2f, 2.0f, 2.0f, 2.6f);               // NVG tubes
                b.c("head", M.METAL, 0.6f, -8.9f, -8.2f, 2.0f, 2.0f, 2.6f);
                b.cn("head", M.GLOW_A, -2.2f, -8.5f, -8.45f, 1.2f, 1.2f, 0.3f);            // lenses (lit with NVG on)
                b.cn("head", M.GLOW_A, 1.0f, -8.5f, -8.45f, 1.2f, 1.2f, 0.3f);
                b.c("head", M.VISOR, -3.9f, -4.9f, -5.2f, 7.8f, 2.1f, 0.5f);               // goggle lens
                b.c("head", M.METAL, -4.3f, -5.3f, -5.4f, 8.6f, 0.5f, 1.0f);               // goggle frame
                b.c("head", M.METAL, -4.3f, -2.9f, -5.4f, 8.6f, 0.5f, 1.0f);
                b.bi("head", M.METAL, 4.05f, -5.0f, -5.4f, 0.5f, 2.1f, 1.0f);
                b.c("head", M.WEBBING, -4.3f, -4.0f, -4.3f, 8.6f, 1.1f, 8.6f);             // goggle strap
                b.bi("head", M.PLATE_DARK, 4.85f, -4.2f, -1.6f, 1.2f, 2.8f, 3.2f);        // headset cups
                b.bi("head", M.PLATE, 5.3f, -3.6f, -1.0f, 0.4f, 1.6f, 2.0f);
                b.c("head", M.METAL, -4.9f, -1.5f, -3.9f, 0.5f, 0.5f, 3.2f);               // mic boom
                b.c("head", M.PLATE_DARK, -2.6f, -7.6f, 4.55f, 5.2f, 3.0f, 1.3f);          // battery pouch
                b.bi("head", M.WEBBING, 4.2f, -3.0f, -1.2f, 0.4f, 3.2f, 1.2f);
                b.c("head", M.WEBBING, -4.2f, -0.1f, -3.0f, 8.4f, 0.6f, 2.0f);
            }
            case CHEST -> {
                b.c("body", M.FABRIC, -4.4f, -0.2f, -2.4f, 8.8f, 10.6f, 4.8f);
                b.bi("body", M.FABRIC, 2.9f, -0.8f, -2.6f, 1.9f, 0.7f, 5.2f);
                b.c("body", M.PLATE, -3.3f, 0.6f, -3.2f, 6.6f, 5.8f, 0.9f);                // front plate
                b.c("body", M.PLATE_DARK, -3.3f, 5.8f, -3.2f, 6.6f, 0.5f, 0.9f);
                for (int i = 0; i < 3; i++) {                                                 // 3 mag pouches
                    float x = -3.1f + i * 2.1f;
                    b.c("body", M.WEBBING, x, 6.6f, -3.7f, 1.9f, 2.8f, 1.4f);
                    b.c("body", M.PLATE_DARK, x - 0.05f, 6.5f, -3.95f, 2.0f, 0.9f, 0.4f);
                    b.c("body", M.LIGHT, x + 0.7f, 6.8f, -4.0f, 0.5f, 0.5f, 0.1f);
                }
                b.c("body", M.WEBBING, -3.4f, 5.9f, -3.5f, 6.8f, 0.4f, 1.2f);
                b.c("body", M.LIGHT, -1.2f, 1.2f, -3.35f, 2.4f, 1.0f, 0.2f);              // patch
                b.bi("body", M.WEBBING, 4.7f, 4.7f, -1.9f, 1.2f, 3.4f, 3.8f);             // side utility pouches
                b.bi("body", M.PLATE_DARK, 4.7f, 4.4f, -2.1f, 1.3f, 0.5f, 4.2f);
                b.c("body", M.PLATE, -3.3f, 0.6f, 2.3f, 6.6f, 7.0f, 0.9f);                 // back plate
                b.c("body", M.METAL, -2.4f, 1.4f, 3.2f, 4.8f, 6.2f, 1.6f);                 // radio
                b.c("body", M.PLATE_DARK, -2.0f, 1.8f, 4.8f, 4.0f, 2.8f, 0.3f);
                b.c("body", M.GLOW_A, -1.5f, 5.0f, 4.8f, 1.8f, 0.9f, 0.3f);                // radio screen
                b.c("body", M.CHROME, 0.9f, 2.3f, 5.0f, 0.9f, 0.9f, 0.5f);
                b.c("body", M.CHROME, 0.9f, 3.6f, 5.0f, 0.9f, 0.9f, 0.5f);
                b.r("body", M.METAL, 1.2f, -8.6f, 3.4f, 0.55f, 9.8f, 0.55f, 0, 0, -9, 1.5f, 1.2f, 3.7f);   // antenna
                b.r("body", M.PLATE_DARK, 0.9f, -9.0f, 3.1f, 1.1f, 0.8f, 1.1f, 0, 0, -9, 1.5f, 1.2f, 3.7f);
                b.arm(M.FABRIC, 0.05f, -0.6f, -2.3f, 4.6f, 4.2f, 4.6f);
                b.arm(M.PLATE, 0.25f, -2.8f, -2.7f, 4.5f, 2.0f, 5.4f);                      // shoulder pad
                b.arm(M.PLATE_DARK, 0.25f, -3.2f, -2.2f, 3.6f, 0.5f, 4.4f);
                b.arm(M.PLATE_DARK, 0.0f, 3.2f, 1.9f, 4.4f, 1.8f, 0.8f);                    // elbow pad (back)
                b.arm(M.PLATE_DARK, 0.0f, 6.3f, -2.5f, 4.5f, 3.0f, 5.0f);                   // bracer
                b.arm(M.WEBBING, 0.0f, 5.6f, -2.4f, 4.7f, 0.5f, 4.8f);
            }
            case LEGS -> {
                b.c("body", M.WEBBING, -4.4f, 9.0f, -2.5f, 8.8f, 2.4f, 5.0f);
                b.c("body", M.METAL, -1.1f, 9.4f, -2.9f, 2.2f, 1.4f, 0.5f);
                b.bi("body", M.FABRIC, 4.8f, 9.2f, -1.4f, 1.4f, 2.6f, 2.8f);                // hip pouches
                b.bi("body", M.WEBBING, 4.8f, 9.0f, -1.5f, 1.5f, 0.5f, 3.0f);
                b.leg(M.FABRIC, 0, -0.3f, -2.35f, 4.7f, 10.3f, 4.7f);
                b.leg(M.FABRIC, 2.6f, 2.0f, -1.9f, 1.1f, 3.4f, 3.8f);                       // cargo pocket
                b.leg(M.WEBBING, 2.75f, 1.8f, -2.0f, 0.5f, 0.6f, 4.0f);
                b.leg(M.PLATE, 0, 5.9f, -3.2f, 3.8f, 3.4f, 0.9f);                           // knee pads
                b.leg(M.PLATE_DARK, 0, 6.3f, -3.5f, 2.8f, 2.6f, 0.4f);
                b.leg(M.WEBBING, 0, 5.0f, -2.6f, 5.0f, 0.5f, 5.2f);
                b.leg(M.WEBBING, 0, 9.2f, -2.6f, 5.0f, 0.5f, 5.2f);
            }
            case FEET -> {
                b.leg(M.WEBBING, 0, 7.8f, -2.55f, 5.1f, 3.6f, 5.1f);                        // tall shaft
                b.leg(M.LIGHT, 0, 8.3f, -2.9f, 3.2f, 0.4f, 0.4f);                           // laces
                b.leg(M.LIGHT, 0, 9.0f, -2.9f, 3.2f, 0.4f, 0.4f);
                b.leg(M.LIGHT, 0, 9.7f, -2.9f, 3.2f, 0.4f, 0.4f);
                b.leg(M.PLATE_DARK, 0, 10.4f, -4.1f, 4.6f, 1.1f, 1.9f);                     // toe cap
                b.leg(M.RUBBER, 0, 11.4f, -4.2f, 5.0f, 0.6f, 6.8f);
                b.leg(M.RUBBER, 0, 10.8f, 2.0f, 4.8f, 1.2f, 0.6f);                          // heel
                b.leg(M.PLATE_DARK, 0, 7.6f, -2.8f, 5.0f, 0.6f, 5.6f);                      // cuff
            }
            default -> {}
        }
    }

    // =====================================================================================================  T3 EOD / ASSAULT
    private static void eod(B b, EquipmentSlot s) {
        switch (s) {
            case HEAD -> {
                b.c("head", M.PLATE, -5.4f, -10.4f, -5.4f, 10.8f, 6.2f, 10.8f);             // dome
                b.c("head", M.PLATE_DARK, -0.9f, -11.5f, -5.0f, 1.8f, 1.1f, 10.0f);         // crest
                b.bi("head", M.PLATE, 4.6f, -4.2f, -5.4f, 1.6f, 4.8f, 10.8f);               // cheeks
                b.c("head", M.PLATE, -5.4f, -4.2f, 3.8f, 10.8f, 4.8f, 1.6f);                // back drop plate
                b.c("head", M.PLATE_DARK, -4.0f, -1.9f, -5.6f, 8.0f, 2.2f, 1.7f);           // chin guard
                b.c("head", M.PLATE_DARK, -4.5f, -6.0f, -5.9f, 9.0f, 1.4f, 1.5f);           // brow
                b.c("head", M.VISOR, -3.8f, -4.7f, -5.2f, 7.6f, 2.9f, 0.6f);                // face shield glass
                b.bi("head", M.PLATE_DARK, 4.1f, -4.7f, -5.7f, 0.7f, 2.9f, 1.2f);          // shield frame
                b.c("head", M.METAL, -1.4f, -9.6f, -6.2f, 2.8f, 1.8f, 0.9f);                // lamp housing
                b.c("head", M.GLOW_B, -0.9f, -9.2f, -6.5f, 1.8f, 1.0f, 0.3f);
                b.bi("head", M.VENT, 5.6f, -9.0f, -3.0f, 0.4f, 3.2f, 6.0f);                 // side vents
                b.bi("head", M.ACCENT, 3.6f, -10.7f, -3.5f, 1.6f, 0.4f, 7.0f);              // hazard stripes on dome
                b.bi("head", M.METAL, 5.7f, -5.6f, -0.8f, 0.5f, 1.6f, 1.6f);               // comms boss
            }
            case CHEST -> {
                b.c("body", M.PLATE, -4.8f, -0.4f, -3.8f, 9.6f, 3.6f, 1.6f);                // lames
                b.c("body", M.PLATE_DARK, -4.5f, 2.9f, -4.1f, 9.0f, 0.5f, 1.9f);
                b.c("body", M.PLATE, -4.6f, 3.2f, -4.0f, 9.2f, 3.0f, 1.8f);
                b.c("body", M.PLATE_DARK, -4.3f, 6.1f, -3.9f, 8.6f, 0.5f, 1.7f);
                b.c("body", M.PLATE, -4.4f, 6.4f, -3.8f, 8.8f, 3.0f, 1.6f);
                b.c("body", M.PLATE, -4.0f, 9.3f, -3.6f, 8.0f, 2.6f, 1.4f);
                b.c("body", M.ACCENT, -1.4f, 0.9f, -4.15f, 2.8f, 1.2f, 0.3f);
                b.c("body", M.PLATE, -4.8f, -0.4f, 2.2f, 9.6f, 3.6f, 1.6f);                 // back
                b.c("body", M.PLATE, -4.6f, 3.2f, 2.2f, 9.2f, 3.0f, 1.8f);
                b.c("body", M.PLATE, -4.4f, 6.4f, 2.2f, 8.8f, 3.0f, 1.6f);
                b.c("body", M.PLATE_DARK, -4.0f, 9.3f, 2.2f, 8.0f, 2.6f, 1.4f);
                b.c("body", M.PLATE_DARK, -0.6f, 0.0f, 3.9f, 1.2f, 10.5f, 0.4f);            // spine ridge
                b.bi("body", M.PLATE_DARK, 4.65f, 0.0f, -2.5f, 1.2f, 11.0f, 5.0f);          // flanks
                b.c("body", M.PLATE, -3.9f, -2.3f, -3.4f, 7.8f, 2.1f, 1.1f);                // collar
                b.c("body", M.PLATE, -3.9f, -2.3f, 2.3f, 7.8f, 2.1f, 1.1f);
                b.bi("body", M.PLATE, 3.4f, -2.3f, -2.4f, 1.1f, 2.1f, 4.8f);
                b.bi("body", M.ACCENT, 2.2f, -2.35f, -3.5f, 0.8f, 0.3f, 7.0f);
                b.arm(M.PLATE, 0.4f, -4.2f, -3.7f, 5.8f, 2.8f, 7.4f);                       // pauldron dome
                b.arm(M.PLATE_DARK, 0.4f, -1.5f, -3.5f, 5.6f, 0.6f, 7.0f);
                b.arm(M.PLATE, 0.6f, -1.0f, -3.3f, 5.4f, 2.2f, 6.6f);
                b.arm(M.PLATE_DARK, 0.6f, 1.4f, -3.1f, 5.0f, 0.5f, 6.2f);
                b.arm(M.PLATE, 0.5f, 1.8f, -3.0f, 5.0f, 2.0f, 6.0f);
                b.arm(M.FABRIC, 0.0f, 3.5f, -2.3f, 4.6f, 2.2f, 4.6f);
                b.arm(M.PLATE, 0.2f, 5.5f, -3.2f, 5.2f, 2.6f, 6.4f);                        // elbow cup
                b.arm(M.PLATE_DARK, 0.2f, 8.0f, -2.9f, 4.8f, 3.6f, 5.8f);                   // forearm guard
                b.arm(M.ACCENT, 0.2f, 8.0f, -3.05f, 4.9f, 0.7f, 6.1f);
            }
            case LEGS -> {
                b.c("body", M.WEBBING, -4.6f, 8.8f, -2.7f, 9.2f, 1.6f, 5.4f);
                b.c("body", M.PLATE, -4.0f, 9.8f, -3.7f, 8.0f, 4.6f, 1.5f);                 // tasset / groin apron
                b.c("body", M.PLATE_DARK, -4.0f, 11.8f, -3.9f, 8.0f, 0.5f, 1.7f);
                b.c("body", M.PLATE, -4.0f, 9.8f, 2.2f, 8.0f, 3.4f, 1.5f);
                b.c("body", M.ACCENT, -1.0f, 9.0f, -3.95f, 2.0f, 0.8f, 0.3f);
                b.leg(M.FABRIC, 0, -0.3f, -2.35f, 4.7f, 10.3f, 4.7f);
                b.leg(M.PLATE, 0.1f, 1.5f, -2.9f, 5.4f, 3.8f, 5.8f);                         // thigh plate
                b.leg(M.PLATE_DARK, 0.1f, 5.1f, -2.8f, 5.6f, 0.5f, 5.6f);
                b.leg(M.PLATE, 0, 5.4f, -3.9f, 4.8f, 3.4f, 1.9f);                           // knee dome
                b.leg(M.PLATE_DARK, 0, 5.8f, -2.7f, 5.2f, 2.8f, 5.4f);
                b.leg(M.PLATE, 0, 8.8f, -3.0f, 4.8f, 3.0f, 5.2f);                           // shin guard
            }
            case FEET -> {
                b.leg(M.PLATE, 0, 8.4f, -3.0f, 5.4f, 2.4f, 6.0f);
                b.leg(M.ACCENT, 0, 9.3f, -3.15f, 5.6f, 0.6f, 6.3f);
                b.leg(M.PLATE_DARK, 0, 10.2f, -5.0f, 5.0f, 1.8f, 2.8f);                     // steel toe
                b.leg(M.RUBBER, 0, 11.3f, -5.2f, 5.6f, 0.7f, 8.4f);
                b.leg(M.PLATE_DARK, 0, 10.4f, 2.4f, 4.8f, 1.6f, 0.8f);
            }
            default -> {}
        }
    }

    // =====================================================================================================  T4 EXO (power armor)
    private static void exo(B b, EquipmentSlot s) {
        switch (s) {
            case HEAD -> {
                b.c("head", M.PLATE, -5.0f, -9.8f, -5.0f, 10.0f, 5.6f, 10.2f);              // shell
                b.c("head", M.PLATE_DARK, -4.6f, -5.9f, -6.0f, 9.2f, 1.4f, 1.5f);           // brow
                b.bi("head", M.PLATE, 4.2f, -4.3f, -5.0f, 1.6f, 4.6f, 9.0f);                // cheeks
                b.c("head", M.PLATE, -5.0f, -4.3f, 4.0f, 10.0f, 4.8f, 1.8f);                // rear
                b.c("head", M.PLATE_DARK, -3.4f, -1.6f, -5.7f, 6.8f, 2.0f, 1.9f);           // chin
                b.c("head", M.VISOR, -3.5f, -4.4f, -5.45f, 7.0f, 2.4f, 0.5f);               // glass
                b.c("head", M.GLOW_A, -3.1f, -4.0f, -5.95f, 6.2f, 0.9f, 0.5f);              // glowing visor slit
                b.c("head", M.GLOW_A, -0.45f, -3.2f, -5.95f, 0.9f, 1.4f, 0.5f);
                b.c("head", M.METAL, -3.9f, -4.8f, -5.7f, 7.8f, 0.5f, 0.9f);                // visor frame
                b.c("head", M.METAL, -3.9f, -2.0f, -5.7f, 7.8f, 0.5f, 0.9f);
                b.bi("head", M.METAL, 5.6f, -6.8f, -2.5f, 1.5f, 4.4f, 5.2f);               // side pods
                b.bi("head", M.VENT, 6.4f, -6.3f, -2.0f, 0.3f, 3.4f, 4.2f);
                b.bi("head", M.GLOW_B, 5.75f, -5.6f, -3.0f, 1.2f, 0.6f, 0.4f);              // pod LEDs
                b.c("head", M.METAL, -1.2f, -11.2f, -3.6f, 2.4f, 1.4f, 7.2f);               // sensor crest
                b.c("head", M.METAL, 3.0f, -14.4f, 3.4f, 0.6f, 3.6f, 0.6f);                 // antenna
                b.c("head", M.GLOW_B, 2.9f, -14.9f, 3.3f, 0.8f, 0.6f, 0.8f);
                b.bi("head", M.PIPE, 2.4f, -1.2f, -4.9f, 0.9f, 4.4f, 0.9f);                 // breather hoses
                b.bi("head", M.CHROME, 2.4f, -0.2f, -5.3f, 1.3f, 0.5f, 1.3f);
                b.bi("head", M.ACCENT, 3.0f, -9.0f, -5.3f, 2.2f, 0.5f, 0.5f);               // hazard dashes
                b.c("head", M.PLATE_DARK, -4.4f, -10.5f, -4.4f, 8.8f, 0.8f, 8.8f);
            }
            case CHEST -> {
                b.c("body", M.PLATE, -5.2f, -1.0f, -4.5f, 10.4f, 5.2f, 2.3f);               // thorax
                b.c("body", M.PLATE_DARK, -4.7f, -1.7f, -4.1f, 9.4f, 1.0f, 1.9f);           // collar
                b.c("body", M.METAL, -2.7f, 0.5f, -5.1f, 5.4f, 5.4f, 0.7f);                 // reactor housing
                b.c("body", M.PLATE_DARK, -2.7f, 0.5f, -5.5f, 5.4f, 0.8f, 0.5f);
                b.c("body", M.PLATE_DARK, -2.7f, 5.1f, -5.5f, 5.4f, 0.8f, 0.5f);
                b.c("body", M.PLATE_DARK, -2.7f, 0.5f, -5.5f, 0.8f, 5.4f, 0.5f);
                b.c("body", M.PLATE_DARK, 1.9f, 0.5f, -5.5f, 0.8f, 5.4f, 0.5f);
                b.c("body", M.GLOW_A, -1.6f, 1.6f, -5.55f, 3.2f, 3.2f, 0.5f);               // reactor core
                b.c("body", M.LIGHT, -0.6f, 2.6f, -5.7f, 1.2f, 1.2f, 0.3f);
                b.bi("body", M.GLOW_A, 4.2f, 0.4f, -5.0f, 0.8f, 0.8f, 0.4f);
                b.c("body", M.PLATE, -4.5f, 4.1f, -3.9f, 9.0f, 2.2f, 1.5f);                 // abdominal plates
                b.c("body", M.PLATE_DARK, -4.1f, 6.2f, -3.7f, 8.2f, 2.0f, 1.3f);
                b.c("body", M.PLATE, -3.9f, 8.0f, -3.7f, 7.8f, 2.4f, 1.3f);
                b.c("body", M.PIPE, -0.4f, 6.0f, -4.0f, 0.8f, 2.4f, 0.4f);
                b.bi("body", M.PLATE_DARK, 4.7f, -0.2f, -2.8f, 1.3f, 10.6f, 5.6f);           // flanks
                b.c("body", M.PLATE_DARK, -5.4f, -1.6f, 2.4f, 10.8f, 10.0f, 5.4f);          // power pack
                b.c("body", M.METAL, -4.6f, 0.2f, 7.8f, 9.2f, 8.4f, 0.4f);
                for (int i = 0; i < 3; i++) b.c("body", M.GLOW_A, -3.5f + i * 2.6f, 0.9f, 8.2f, 1.5f, 7.0f, 0.4f);   // cell windows
                b.c("body", M.VENT, -3.6f, -2.4f, 3.4f, 7.2f, 0.9f, 3.6f);                  // top vent
                b.bi("body", M.METAL, 4.1f, -5.4f, 3.4f, 1.9f, 3.8f, 1.9f);                 // exhaust stacks
                b.bi("body", M.GLOW_B, 4.1f, -5.7f, 3.4f, 1.5f, 0.4f, 1.5f);
                b.bi("body", M.PLATE, 6.5f, 2.0f, 3.2f, 1.9f, 7.0f, 3.8f);                  // coolant tanks
                b.bi("body", M.PIPE, 6.5f, 3.3f, 3.0f, 2.1f, 0.7f, 4.2f);
                b.bi("body", M.PIPE, 6.5f, 6.0f, 3.0f, 2.1f, 0.7f, 4.2f);
                b.c("body", M.ACCENT, -5.5f, 8.4f, 2.3f, 11.0f, 1.8f, 5.6f);                // hazard skirt
                b.arm(M.PLATE, 0.9f, -4.6f, -4.5f, 6.4f, 3.0f, 9.0f);                      // pauldron
                b.arm(M.PLATE_DARK, 1.3f, -1.8f, -4.1f, 6.0f, 2.0f, 8.2f);
                b.arm(M.ACCENT, 4.3f, -4.2f, -3.0f, 0.55f, 2.8f, 6.0f);
                b.arm(M.GLOW_B, 1.0f, -3.8f, -4.85f, 2.8f, 0.8f, 0.4f);
                b.arm(M.PLATE_DARK, 0.1f, 0.2f, -2.9f, 5.0f, 3.2f, 5.8f);                   // upper arm
                b.arm(M.METAL, 3.0f, 0.4f, -0.7f, 1.3f, 2.4f, 1.4f);                        // hydraulics
                b.arm(M.CHROME, 3.0f, 2.8f, -0.4f, 0.8f, 2.4f, 0.8f);
                b.arm(M.METAL, 0.2f, 3.4f, -3.1f, 5.2f, 2.2f, 6.2f);                        // elbow joint
                b.arm(M.GLOW_A, 2.95f, 3.9f, -1.0f, 0.4f, 1.2f, 2.0f);
                b.arm(M.PLATE, 0.0f, 5.6f, -3.3f, 5.4f, 4.4f, 6.6f);                        // forearm gauntlet
                b.arm(M.ACCENT, 0.0f, 5.3f, -3.5f, 5.6f, 0.8f, 7.0f);
                b.arm(M.PLATE_DARK, 0.0f, 9.8f, -3.0f, 4.9f, 2.6f, 6.0f);                   // fist
                b.arm(M.GLOW_A, 0.0f, 10.4f, -3.35f, 4.2f, 0.6f, 0.4f);
                b.cm("mg", "right_arm", M.PLATE_DARK, -6.6f, 5.0f, -4.5f, 2.9f, 6.0f, 8.0f);          // housing
                b.cm("mg", "right_arm", M.METAL, -6.9f, 4.7f, -2.0f, 0.4f, 6.6f, 3.0f);              // side plate
                b.cm("mg", "right_arm", M.GLOW_A, -6.1f, 4.75f, -3.0f, 1.8f, 0.3f, 5.5f);            // single cyan stripe
                b.cm("mg", "right_arm", M.CHROME, -6.9f, 6.2f, -5.4f, 3.5f, 3.5f, 0.9f);             // rear barrel clamp
                b.cm("mg", "right_arm", M.PIPE, -5.5f, 7.4f, -11.8f, 1.0f, 1.0f, 7.4f);              // centre spindle
                b.cm("mg", "right_arm", M.METAL, -4.25f, 7.55f, -12.0f, 0.9f, 0.9f, 7.6f);          // barrel 1
                b.cm("mg", "right_arm", M.METAL, -4.85f, 8.59f, -12.0f, 0.9f, 0.9f, 7.6f);          // barrel 2
                b.cm("mg", "right_arm", M.METAL, -6.05f, 8.59f, -12.0f, 0.9f, 0.9f, 7.6f);          // barrel 3
                b.cm("mg", "right_arm", M.METAL, -6.65f, 7.55f, -12.0f, 0.9f, 0.9f, 7.6f);          // barrel 4
                b.cm("mg", "right_arm", M.METAL, -6.05f, 6.51f, -12.0f, 0.9f, 0.9f, 7.6f);          // barrel 5
                b.cm("mg", "right_arm", M.METAL, -4.85f, 6.51f, -12.0f, 0.9f, 0.9f, 7.6f);          // barrel 6
                b.cm("mg", "right_arm", M.CHROME, -7.0f, 6.0f, -12.6f, 4.0f, 0.5f, 0.9f);             // muzzle ring
                b.cm("mg", "right_arm", M.CHROME, -7.0f, 9.5f, -12.6f, 4.0f, 0.5f, 0.9f);
                b.cm("mg", "right_arm", M.CHROME, -7.0f, 6.0f, -12.6f, 0.5f, 4.0f, 0.9f);
                b.cm("mg", "right_arm", M.CHROME, -3.5f, 6.0f, -12.6f, 0.5f, 4.0f, 0.9f);
                b.cm("mg", "right_arm", M.PLATE_DARK, -8.8f, 6.0f, -1.5f, 2.2f, 4.2f, 3.8f);         // ammo feed box
                b.cm("mg", "right_arm", M.ACCENT, -8.9f, 6.0f, -1.5f, 0.3f, 4.2f, 0.8f);
                b.cm("mg", "right_arm", M.PIPE, -7.0f, 7.4f, -0.6f, 0.9f, 1.4f, 1.6f);              // feed chute
                // GRENADE LAUNCHER on the left shoulder: bracket, fat 4x4 tube about 8 long, lighter muzzle ring.
                b.cm("gl", "left_arm", M.PLATE_DARK, 0.2f, -6.0f, -4.6f, 3.6f, 1.5f, 4.6f);          // shoulder bracket
                b.cm("gl", "left_arm", M.METAL, 0.6f, -5.9f, -3.2f, 0.8f, 1.6f, 1.2f);
                b.cm("gl", "left_arm", M.METAL, 2.6f, -5.9f, -3.2f, 0.8f, 1.6f, 1.2f);
                b.cm("gl", "left_arm", M.PLATE_DARK, 0.0f, -10.2f, -6.0f, 4.0f, 4.0f, 8.0f);         // tube
                b.cm("gl", "left_arm", M.ACCENT, -0.1f, -10.3f, -3.0f, 4.2f, 4.2f, 0.7f);            // hazard band
                b.cm("gl", "left_arm", M.METAL, 0.3f, -9.9f, 2.0f, 3.4f, 3.4f, 0.8f);               // rear cap
                b.cm("gl", "left_arm", M.PLATE, -0.4f, -10.6f, -6.9f, 4.8f, 0.6f, 1.0f);          // muzzle ring
                b.cm("gl", "left_arm", M.PLATE, -0.4f, -6.6f, -6.9f, 4.8f, 0.6f, 1.0f);          // muzzle ring
                b.cm("gl", "left_arm", M.PLATE, -0.4f, -10.6f, -6.9f, 0.6f, 4.6f, 1.0f);          // muzzle ring
                b.cm("gl", "left_arm", M.PLATE, 3.8f, -10.6f, -6.9f, 0.6f, 4.6f, 1.0f);          // muzzle ring
                b.cm("gl", "left_arm", M.RUBBER, 0.5f, -9.7f, -6.3f, 3.0f, 3.0f, 0.4f);              // dark bore
                b.cm("gl", "left_arm", M.METAL, 1.4f, -11.0f, -2.0f, 1.2f, 0.8f, 3.0f);              // carry sight
            }
            case LEGS -> {
                b.c("body", M.PLATE_DARK, -5.0f, 8.8f, -3.0f, 10.0f, 3.4f, 6.0f);           // hip girdle
                b.c("body", M.PLATE, -3.1f, 10.6f, -3.9f, 6.2f, 3.6f, 1.5f);                // front tasset
                b.c("body", M.ACCENT, -3.0f, 9.0f, -3.4f, 6.0f, 0.7f, 0.5f);
                b.c("body", M.PLATE, -3.1f, 10.6f, 2.4f, 6.2f, 2.8f, 1.5f);
                b.c("body", M.GLOW_A, -0.9f, 11.0f, -4.3f, 1.8f, 1.0f, 0.4f);
                b.leg(M.FABRIC, 0, -0.3f, -2.45f, 4.9f, 10.3f, 4.9f);
                b.leg(M.METAL, 2.2f, -0.6f, -2.8f, 2.6f, 3.6f, 5.6f);                       // hip joint
                b.leg(M.GLOW_A, 3.55f, 0.4f, -1.0f, 0.3f, 1.4f, 2.0f);
                b.leg(M.PLATE, 0.1f, 3.0f, -3.4f, 5.6f, 4.4f, 6.8f);                        // thigh shell
                b.leg(M.PLATE_DARK, 0.1f, 3.5f, -4.0f, 3.0f, 3.6f, 0.7f);
                b.leg(M.ACCENT, 0.1f, 2.6f, -3.5f, 5.8f, 0.5f, 7.0f);
                b.leg(M.METAL, 3.3f, 2.0f, -1.0f, 1.2f, 3.0f, 2.0f);                        // hydraulic housing
                b.leg(M.CHROME, 3.3f, 4.9f, -0.5f, 0.7f, 3.4f, 1.0f);
                b.leg(M.METAL, 0, 7.2f, -3.3f, 5.5f, 2.2f, 6.6f);                           // knee joint
                b.leg(M.GLOW_A, 0, 7.6f, -3.6f, 2.4f, 1.2f, 0.3f);
                b.leg(M.GLOW_A, 2.85f, 7.6f, -1.2f, 0.3f, 1.2f, 2.4f);
                b.leg(M.PLATE, 0, 9.3f, -3.2f, 5.0f, 2.6f, 6.0f);                           // shin
                b.leg(M.CHROME, 0, 8.8f, 3.5f, 1.0f, 3.4f, 1.0f);                           // calf piston
            }
            case FEET -> {
                b.leg(M.PLATE, 0, 8.9f, -3.5f, 5.8f, 3.1f, 7.0f);
                b.leg(M.PLATE_DARK, 0, 10.0f, -6.6f, 5.4f, 2.0f, 3.4f);                     // toe
                b.leg(M.ACCENT, 0, 10.2f, -6.75f, 5.2f, 0.9f, 0.3f);
                b.leg(M.RUBBER, 0, 11.3f, -6.8f, 6.2f, 0.7f, 10.6f);                        // sole
                b.leg(M.GLOW_A, 0, 9.5f, -3.75f, 2.4f, 0.5f, 0.3f);
                b.leg(M.PLATE_DARK, 0, 10.2f, 2.2f, 5.2f, 1.8f, 2.0f);                      // heel
                b.leg(M.CHROME, 0, 8.6f, 3.3f, 1.2f, 2.6f, 1.2f);                           // stomp piston
                b.leg(M.METAL, 0, 8.3f, 3.0f, 2.2f, 0.8f, 1.8f);
                b.leg(M.METAL, 0, 8.4f, -3.4f, 5.6f, 0.7f, 6.8f);                           // ankle ring
            }
            default -> {}
        }
    }
}
