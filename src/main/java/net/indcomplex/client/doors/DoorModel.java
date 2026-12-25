/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.doors;

import net.indcomplex.doors.Door;
import net.indcomplex.doors.DoorPanelBlock;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import net.neoforged.neoforge.common.util.TriState;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws one cell's slice of the whole door: the curtain (two sections per block) shifted up by how far the door is open,
 * the bottom seal and handle riding on it, the fixed jamb tracks at both sides and the roll at the top.
 * Geometry is built facing north (front at z = 0, pixels) and turned.
 */
public final class DoorModel extends BakedModelWrapper<BakedModel> {
    record Sprites(TextureAtlasSprite front, TextureAtlasSprite back, TextureAtlasSprite roll, TextureAtlasSprite track, TextureAtlasSprite seal, TextureAtlasSprite bottom) {}
    /** column from the viewer's left, width, row, height, how far open 0..1 */
    record Cell(int col, int w, int row, int h, float open) {}
    private static final ModelProperty<Cell> CELL = new ModelProperty<>();
    private final Sprites sp;

    DoorModel(BakedModel original, Sprites sp) { super(original); this.sp = sp; }

    @Override public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        int[] at = Door.place(level, pos, state);
        DoorClient.Run run = DoorClient.RUNS.get(pos);
        float open = run != null ? run.value() : state.getValue(DoorPanelBlock.LIFT) / 4f;
        return data.derive().with(CELL, new Cell(at[0], at[1], at[2], at[3], open)).build();
    }

    @Override public TriState useAmbientOcclusion(BlockState state, ModelData data, RenderType type) { return TriState.FALSE; }

    @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rand, ModelData data, RenderType type) {
        Cell c = data.get(CELL);
        if (state == null || c == null) return super.getQuads(state, side, rand, data, type);
        if (side != null) return List.of();
        List<BakedQuad> out = new ArrayList<>();
        Direction f = state.getValue(DoorPanelBlock.FACING);
        boolean first = c.col == 0, last = c.col == c.w - 1;   // viewer's left = high x
        double b = c.open * (c.h - DoorPanelBlock.LIP);       // bottom of the curtain above the door's bottom, blocks

        // curtain
        double lo = Math.max(c.row, b), hi = c.row + 1;
        for (double y = lo; y < hi - 1e-4; ) {
            double u = y - b;                                  // where on the curtain
            int k = (int) Math.floor(u + 1e-6);
            double top = Math.min(hi, b + k + 1);
            float y0 = (float) ((y - c.row) * 16), y1 = (float) ((top - c.row) * 16);
            float v0 = (float) ((k + 1 - (top - b)) * 16), v1 = (float) ((k + 1 - u) * 16);
            TextureAtlasSprite front = k == 0 ? sp.bottom : sp.front;
            face(out, f, Direction.NORTH, front, 0, y0, 1, 16, y1, 3, 0, v0, 16, v1);
            face(out, f, Direction.SOUTH, sp.back, 0, y0, 1, 16, y1, 3, 0, v0, 16, v1);
            if (first) face(out, f, Direction.EAST, sp.back, 0, y0, 1, 16, y1, 3, 7, v0, 9, v1);
            if (last) face(out, f, Direction.WEST, sp.back, 0, y0, 1, 16, y1, 3, 7, v0, 9, v1);
            if (y <= b + 1e-4) face(out, f, Direction.DOWN, sp.seal, 0, y0, 1, 16, y1, 3, 0, 7, 16, 9);
            if (top >= hi - 1e-4 && c.row == c.h - 1) face(out, f, Direction.UP, sp.back, 0, y0, 1, 16, y1, 3, 0, 7, 16, 9);
            y = top;
        }
        // bottom seal
        riding(out, f, sp.seal, c, b, 0, 1.6 / 16, 0, 0.4f, 16, 3.6f);
        // handle, on the bottom section, in the middle of the door
        if (c.w % 2 == 1) { if (c.col == c.w / 2) handle(out, f, c, b, 5, 11); }
        else if (c.col == c.w / 2 - 1) handle(out, f, c, b, 0, 5);
        else if (c.col == c.w / 2) handle(out, f, c, b, 11, 16);
        // jamb tracks
        if (first) box(out, f, sp.track, 14.4f, 0, 0, 16, 16, 4, c.row == 0, c.row == c.h - 1);
        if (last) box(out, f, sp.track, 0, 0, 0, 1.6f, 16, 4, c.row == 0, c.row == c.h - 1);
        // the roll, growing as the curtain winds up
        if (c.row == c.h - 1 && c.open > 0.001f) {
            float d = 8 * Math.min(1f, c.open * 3f), y0 = 16 - d;
            face(out, f, Direction.NORTH, sp.roll, 0, y0, 0.1f, 16, 16, 7, 0, 0, 16, d);
            face(out, f, Direction.SOUTH, sp.roll, 0, y0, 0.1f, 16, 16, 7, 0, 0, 16, d);
            face(out, f, Direction.DOWN, sp.roll, 0, y0, 0.1f, 16, 16, 7, 0, 0, 16, 7);
            face(out, f, Direction.UP, sp.roll, 0, y0, 0.1f, 16, 16, 7, 0, 0, 16, 7);
            if (first) face(out, f, Direction.EAST, sp.track, 0, y0, 0.1f, 16, 16, 7, 0, 0, 7, d);
            if (last) face(out, f, Direction.WEST, sp.track, 0, y0, 0.1f, 16, 16, 7, 0, 0, 7, d);
        }
        return out;
    }

    private void handle(List<BakedQuad> out, Direction f, Cell c, double b, float x0, float x1) {
        riding(out, f, sp.seal, c, b, 5.0 / 16, 6.6 / 16, x0, 0, x1, 1);
    }

    /** A bar fixed to the curtain between curtain heights u0..u1; only the part inside this cell. */
    private void riding(List<BakedQuad> out, Direction f, TextureAtlasSprite s, Cell c, double b, double u0, double u1, float x0, float z0, float x1, float z1) {
        double a = Math.max(c.row, b + u0), e = Math.min(c.row + 1, b + u1);
        if (e - a < 1e-4) return;
        box(out, f, s, x0, (float) ((a - c.row) * 16), z0, x1, (float) ((e - c.row) * 16), z1, true, true);
    }

    private void box(List<BakedQuad> out, Direction f, TextureAtlasSprite s, float x0, float y0, float z0, float x1, float y1, float z1, boolean down, boolean up) {
        face(out, f, Direction.NORTH, s, x0, y0, z0, x1, y1, z1, 16 - x1, 16 - y1, 16 - x0, 16 - y0);
        face(out, f, Direction.SOUTH, s, x0, y0, z0, x1, y1, z1, x0, 16 - y1, x1, 16 - y0);
        face(out, f, Direction.EAST, s, x0, y0, z0, x1, y1, z1, 16 - z1, 16 - y1, 16 - z0, 16 - y0);
        face(out, f, Direction.WEST, s, x0, y0, z0, x1, y1, z1, z0, 16 - y1, z1, 16 - y0);
        if (up) face(out, f, Direction.UP, s, x0, y0, z0, x1, y1, z1, x0, z0, x1, z1);
        if (down) face(out, f, Direction.DOWN, s, x0, y0, z0, x1, y1, z1, x0, 16 - z1, x1, 16 - z0);
    }

    /** One face of a box, given facing north; (u0,v0)-(u1,v1) in texture pixels. */
    private static void face(List<BakedQuad> out, Direction facing, Direction face, TextureAtlasSprite s,
                             float x0, float y0, float z0, float x1, float y1, float z1, float u0, float v0, float u1, float v1) {
        float[][] p = switch (face) {   // top left, bottom left, bottom right, top right, seen from outside
            case NORTH -> new float[][]{{x1, y1, z0}, {x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}};
            case SOUTH -> new float[][]{{x0, y1, z1}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}};
            case EAST -> new float[][]{{x1, y1, z1}, {x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}};
            case WEST -> new float[][]{{x0, y1, z0}, {x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}};
            case UP -> new float[][]{{x0, y1, z0}, {x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}};
            case DOWN -> new float[][]{{x0, y0, z1}, {x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}};
        };
        float[][] uv = {{u0, v0}, {u0, v1}, {u1, v1}, {u1, v0}};
        Direction turned = face.getAxis().isVertical() ? face : switch (facing) {
            case SOUTH -> face.getOpposite();
            case EAST -> face.getClockWise();
            case WEST -> face.getCounterClockWise();
            default -> face;
        };
        QuadBakingVertexConsumer q = new QuadBakingVertexConsumer();
        q.setSprite(s);
        q.setDirection(turned);
        q.setShade(true);
        for (int i = 0; i < 4; i++) {
            float x = p[i][0], z = p[i][2], rx = x, rz = z;
            switch (facing) {
                case SOUTH -> { rx = 16 - x; rz = 16 - z; }
                case EAST -> { rx = 16 - z; rz = x; }
                case WEST -> { rx = z; rz = 16 - x; }
                default -> {}
            }
            q.addVertex(rx / 16f, p[i][1] / 16f, rz / 16f);
            q.setColor(-1);
            q.setUv(s.getU(uv[i][0] / 16f), s.getV(uv[i][1] / 16f));
            q.setUv2(0, 0);
            q.setNormal(turned.getStepX(), turned.getStepY(), turned.getStepZ());
        }
        out.add(q.bakeQuad());
    }
}
