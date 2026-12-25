/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.hq;

import net.indcomplex.business.Business;
import net.indcomplex.campus.CampusData;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.campus.Order;
import net.indcomplex.core.ChunkGate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Map;

/**
 * The company's name on the dark board over the door of a finished headquarters. The board is part of the building template
 * (tools/hq/gen_hq_buildings.py); this only hangs the lettering on it, and takes it down when the board is gone.
 * Looks only at loaded chunks.
 */
final class HqNames {
    private HqNames() {}
    private static final String TAG = "indc_hqname_";

    /** A board in template blocks: how far behind the front edge, how high its middle is above the floor, its size. */
    private record Board(int inset, double y, int wide, int high) {}
    private static final Map<String, Board> BOARDS = Map.of(
            "hq_small", new Board(2, 6.0, 7, 2),
            "hq_medium", new Board(3, 8.5, 9, 3),
            "hq_large", new Board(2, 8.5, 15, 3),
            "gatehouse", new Board(1, 4.5, 9, 1));

    static void tick(MinecraftServer server) {
        ServerLevel lv = server.overworld();
        ConstructData data = ConstructData.get(lv);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.level() != lv) continue;
            for (ConstructData.Site s : data.sites.values()) {
                Board b = BOARDS.get(s.what);
                if (b != null && s.done && Math.abs(s.cx - p.getX()) < 128 && Math.abs(s.cz - p.getZ()) < 128) hang(lv, s, b);
            }
            // the lettering of a building that was taken down
            for (Display.TextDisplay e : lv.getEntitiesOfClass(Display.TextDisplay.class, p.getBoundingBox().inflate(64), x -> true))
                for (String tag : e.getTags())
                    if (tag.startsWith(TAG)) {
                        try { if (!data.sites.containsKey(Integer.parseInt(tag.substring(TAG.length())))) e.discard(); }
                        catch (NumberFormatException x) { e.discard(); }
                        break;
                    }
        }
    }

    private static void hang(ServerLevel lv, ConstructData.Site s, Board b) {
        Direction out = switch (s.rot & 3) { case 1 -> Direction.WEST; case 2 -> Direction.NORTH; case 3 -> Direction.EAST; default -> Direction.SOUTH; };
        double midX = (s.x0b + s.x1b + 1) / 2.0, midZ = (s.z0b + s.z1b + 1) / 2.0;
        // the block of the board in the middle of the front
        int bx = out == Direction.WEST ? s.x0b + b.inset() : out == Direction.EAST ? s.x1b - b.inset() : (int) Math.floor(midX);
        int bz = out == Direction.NORTH ? s.z0b + b.inset() : out == Direction.SOUTH ? s.z1b - b.inset() : (int) Math.floor(midZ);
        BlockPos at = new BlockPos(bx, s.floorY + (int) b.y(), bz);
        if (!ChunkGate.has(lv, at) || !lv.areEntitiesLoaded(ChunkPos.asLong(at))) return;
        String tag = TAG + s.id;
        List<Display.TextDisplay> old = lv.getEntitiesOfClass(Display.TextDisplay.class, new AABB(at).inflate(3, 4, 3), e -> e.getTags().contains(tag));
        if (!lv.getBlockState(at).is(Blocks.BLACK_CONCRETE)) { old.forEach(Display.TextDisplay::discard); return; }
        String name = name(lv.getServer(), s);
        // 1 font pixel is 0.025 block at scale 1; a bold letter is about 7 px wide, a line 10 px high
        float scale = (float) Math.min((b.wide() - 0.5) / (Math.max(1, name.length()) * 7 * 0.025), b.high() * 0.6 / (7 * 0.025));
        String json = Component.Serializer.toJson(Component.literal(name).withStyle(st -> st.withBold(true).withColor(0xF4F6F8)), lv.registryAccess());
        double y = s.floorY + b.y() - 13 * 0.025 * scale / 2;       // the text is drawn above the entity
        if (old.size() == 1 && Math.abs(old.get(0).getY() - y) < 1.0e-3 && old.get(0).saveWithoutId(new CompoundTag()).getString("text").equals(json)) return;
        old.forEach(Display.TextDisplay::discard);
        try {
            Display.TextDisplay e = EntityType.TEXT_DISPLAY.create(lv);
            if (e == null) return;
            CompoundTag t = TagParser.parseTag("{background:0,billboard:\"fixed\",alignment:\"center\",shadow:1b,line_width:4000,view_range:4f,brightness:{sky:15,block:15},"
                    + "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[" + scale + "f," + scale + "f," + scale + "f]}}");
            t.putString("text", json);
            e.load(t);
            double x = out.getAxis() == Direction.Axis.X ? bx + 0.5 + out.getStepX() * 0.52 : midX;
            double z = out.getAxis() == Direction.Axis.Z ? bz + 0.5 + out.getStepZ() * 0.52 : midZ;
            e.moveTo(x, y, z, out.toYRot(), 0f);
            e.addTag(tag);
            lv.addFreshEntity(e);
        } catch (Exception ex) {
            net.indcomplex.IndComplex.LOG.warn("headquarters name board failed: {}", tag, ex);
        }
    }

    /** The company that paid the builder order behind this record, else the owner's name. */
    private static String name(MinecraftServer server, ConstructData.Site s) {
        for (Order o : CampusData.get(server).orders.values()) {
            if (o.account.bizId().isEmpty() || o.slots.stream().noneMatch(x -> x.siteId == s.id)) continue;
            String n = Business.nameOf(o.account.bizId());
            if (n != null && !n.isEmpty()) return n;
        }
        var profile = server.getProfileCache() == null ? null : server.getProfileCache().get(s.owner).orElse(null);
        return profile == null ? "Headquarters" : profile.getName() + " Headquarters";
    }
}
