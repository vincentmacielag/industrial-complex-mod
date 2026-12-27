/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.turnkey;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.indcomplex.IndComplex;
import net.indcomplex.construct.Catalogue;
import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.Looks;
import net.indcomplex.construct.Plans;
import net.indcomplex.economy.Prices;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class Spots {
    private Spots() {}

    private static final Map<String, List<Spot>> CACHE = new ConcurrentHashMap<>();

    /** The spots of a building in a look (style number of its order); empty when the piece has no file. */
    public static List<Spot> of(String piece, int style) {
        String look = Looks.has(piece, style) ? Looks.picture(piece, style).replaceAll(".*__|\\.png$", "") : "";
        return CACHE.computeIfAbsent(piece + "__" + look, k -> {
            List<Spot> own = look.isEmpty() ? null : read(k);
            // medfix036: __look = the places for every look, where the standard building (inner walls) needs others
            if (own == null && !look.isEmpty()) own = read(piece + "__look");
            if (own == null) own = read(piece);
            // 043: all 4 architectural looks (_a.._d) of estate plants/warehouses share one spot definition
            if (own == null && piece.matches("estate_(warehouse|jet|aircraft)_[b-d]"))
                own = read(piece.substring(0, piece.length() - 1) + "a");
            return own == null ? List.of() : own;
        });
    }

    private static List<Spot> read(String name) {
        var in = Spots.class.getClassLoader().getResourceAsStream("data/indcomplex/spots/" + name + ".json");
        if (in == null) return null;
        try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            List<Spot> out = new ArrayList<>();
            for (JsonElement e : JsonParser.parseReader(r).getAsJsonObject().getAsJsonArray("spots")) {
                JsonObject o = e.getAsJsonObject();
                List<String> any = new ArrayList<>();
                if (o.has("any")) for (JsonElement a : o.getAsJsonArray("any")) any.add(a.getAsString());
                out.add(new Spot(o.get("id").getAsString(), o.get("item").getAsString(), num(o, "u", -1), num(o, "y", 1), num(o, "v", -1),
                        num(o, "w", 1), num(o, "d", 1), num(o, "h", 1), o.has("facing") ? o.get("facing").getAsString() : "south",
                        !o.has("need") || !o.get("need").getAsString().equals("optional"), o.has("set") ? o.get("set").getAsString() : "", List.copyOf(any)));
            }
            return List.copyOf(out);
        } catch (Exception e) {
            IndComplex.LOG.error("turnkey: the spot file {} failed to load", name, e);
            return null;
        }
    }

    private static int num(JsonObject o, String key, int or) { return o.has(key) ? o.get(key).getAsInt() : or; }

    /** The spots with a fixed place of a standing building, in world coordinates. Spots with no fixed place are INSTALL's to resolve. */
    public static List<Placed> placed(ConstructData.Site s) {
        List<Placed> out = new ArrayList<>();
        Catalogue.Piece p = Catalogue.piece(s.what);
        if (p == null || s.wall) return out;
        for (Spot t : of(s.what, s.style)) if (!t.auto()) {
            Placed at = place(p, s.id, s.tier, s.style, s.rot, s.cx, s.cz, s.floorY, t);
            if (at != null) out.add(at);
        }
        return out;
    }

    public static Placed place(Catalogue.Piece p, int siteId, int tier, int style, int rot, int cx, int cz, int floorY, Spot t) {
        BlockPos a = Plans.world(p, tier, style, rot, cx, cz, floorY, t.u(), t.y(), t.v());
        BlockPos b = Plans.world(p, tier, style, rot, cx, cz, floorY, t.u() + t.w() - 1, t.y() + t.h() - 1, t.v() + t.d() - 1);
        if (a == null || b == null) return null;
        Direction f = Direction.byName(t.facing());
        return new Placed(siteId, t, BlockPos.min(a, b), BlockPos.max(a, b), Rotation.values()[rot & 3].rotate(f == null ? Direction.SOUTH : f));
    }

    /** True when an item that counts stands in the spot. Call only where the chunks are loaded. */
    public static boolean filled(ServerLevel lv, Placed at) {
        for (BlockPos q : BlockPos.betweenClosed(at.min(), at.max())) {
            Block b = lv.getBlockState(q).getBlock();
            if (at.spot().takes(BuiltInRegistries.BLOCK.getKey(b).toString())) return true;
        }
        return false;
    }

    /** The normal list price of the item; 0 = not sold, so never offered in a package. */
    public static long price(Spot t) { return Prices.base(t.item()); }
    /** Installation: 10 percent of the list price, rounded up, per item. */
    public static long fee(long listPrice) { return (listPrice + 9) / 10; }
}
