/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.campus;

import net.indcomplex.construct.ConstructData;
import net.indcomplex.construct.GroundWork;
import net.indcomplex.core.ChunkGate;
import net.indcomplex.core.Checks;
import net.indcomplex.landsale.LandData;
import net.indcomplex.landsale.LandSize;
import net.indcomplex.landsale.Parcel;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class FlatCheck {
    private static final int AT = 63_008, W = 64, OUT = 16, HIGH = 56;
    private static final UUID ID = UUID.fromString("00000000-0000-4000-8000-000000000424");
    private final Checks.Report r;
    private final ServerLevel lv;
    private final Claim a = new Claim(Claim.Kind.DEED, -4041), b = new Claim(Claim.Kind.DEED, -4042);
    private final Map<BlockPos, BlockState> saved = new HashMap<>(), out = new HashMap<>(), his = new HashMap<>();
    private final ConstructData.Site hall = new ConstructData.Site();
    private int f0, ticks;

    private FlatCheck(Checks.Report r) { this.r = r; lv = r.server.overworld(); }

    static void run(Checks.Report r) {
        FlatCheck c = new FlatCheck(r);
        c.force(true);
        r.after(80, () -> c.guard(c::start));
    }
    private void force(boolean on) { for (int x = AT - OUT >> 4; x <= AT + W + OUT >> 4; x++) for (int z = AT - OUT >> 4; z <= AT + 2 * W + OUT >> 4; z++) lv.setChunkForced(x, z, on); }
    private void guard(Runnable s) { try { s.run(); } catch (Throwable t) { net.indcomplex.IndComplex.LOG.error("flat check", t); r.check("the flat check ran without an error", false, t.toString()); end(); } }
    private void set(BlockPos q, Block s) { lv.setBlock(q, s.defaultBlockState(), 2 | 16); }
    /** a slope to the east, and the second plot ten blocks higher over a steep bank */
    private int hill(int x, int z) { return f0 + 22 + Math.floorDiv(x - AT, 9) + Math.max(0, Math.min(10, (z - AT - W + 8) / 2)); }
    private static boolean own(int x, int z) { return x >= AT && x < AT + W && z >= AT && z < AT + 2 * W; }
    private int top(int x, int z) { return lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1; }

    private void start() {
        f0 = lv.getHeight(Heightmap.Types.OCEAN_FLOOR, AT + 32, AT + 64) - 1;
        for (int x = AT - OUT; x < AT + W + OUT; x++) for (int z = AT - OUT; z < AT + 2 * W + OUT; z++) for (int y = f0 - 2; y < f0 + HIGH; y++) {
            BlockPos q = new BlockPos(x, y, z);
            int h = hill(x, z);
            saved.put(q, lv.getBlockState(q));
            if (y > f0) set(q, y < h - 3 ? Blocks.STONE : y < h ? Blocks.DIRT : y == h ? Blocks.GRASS_BLOCK : Blocks.AIR);
        }
        GroundWork.trial = this::hill;
        // a ravine to the edge of the plot, a lava pool, a pond, bare rock, a cave with a mouth, a hidden cave, a tree
        for (int x = AT; x < AT + 40; x++) for (int z = AT + 12; z < AT + 15; z++) for (int k = 0; k < 16; k++) set(new BlockPos(x, hill(x, z) - k, z), Blocks.AIR);
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            for (int k = 0; k < 3; k++) { BlockPos l = new BlockPos(AT + 30 + x, hill(AT + 30 + x, AT + 30 + z) - k, AT + 30 + z), w = new BlockPos(AT + 10 + x, hill(AT + 10 + x, AT + 30 + z) - k, AT + 30 + z); set(l, Blocks.LAVA); set(w, Blocks.WATER); }
            for (int k = 0; k < 4; k++) set(new BlockPos(AT + 45 + x, hill(AT + 45 + x, AT + 40 + z) - k, AT + 40 + z), Blocks.STONE);
        }
        for (int i = 0; i < 14; i++) for (int k = 1; k < 4; k++) for (int j = 0; j < 3; j++) {
            set(new BlockPos(AT + 20 + j, hill(AT + 20, AT + W + 2) - 4 + k, AT + W - 2 + i), Blocks.AIR);
            set(new BlockPos(AT + 50 + j, hill(AT + 50, AT + 20 + i) - 3 - k, AT + 20 + i), Blocks.AIR);
        }
        int hx = AT + 40, hz = AT + W + 36, hy = hill(hx + 4, hz);
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) for (int y = 0; y < 4; y++) if (x == 0 || z == 0 || x == 4 || z == 4 || y == 0 || y == 3) keep(new BlockPos(hx + x, hy + y, hz + z), Blocks.COBBLESTONE);
        keep(new BlockPos(hx + 2, hy + 1, hz + 2), Blocks.CHEST);
        keep(new BlockPos(AT + 20, hill(AT + 20, AT + W + 45) - 5, AT + W + 45), Blocks.CHEST);
        // a shaft beside the hut, a big cellar with a chest in one corner, a gravel path, a field with a ditch, a building on its own height
        for (int x = 46; x < 48; x++) for (int z = 37; z < 39; z++) for (int k = 0; k < 10; k++) keep(new BlockPos(AT + x, hill(AT + x, AT + W + z) - k, AT + W + z), Blocks.AIR);
        int cy = hill(AT + 10, AT + W + 30);
        for (int x = 6; x < 17; x++) for (int z = 26; z < 37; z++) for (int k = 4; k < 7; k++) keep(new BlockPos(AT + x, cy - k, AT + W + z), x == 6 && z == 26 && k == 6 ? Blocks.CHEST : Blocks.AIR);
        for (int z = 26; z < 60; z++) keep(new BlockPos(AT + 26, hill(AT + 26, AT + W + z), AT + W + z), Blocks.GRAVEL);
        for (int x = 8; x < 15; x++) for (int z = 48; z < 55; z++) keep(new BlockPos(AT + x, hill(AT + 8, AT + W + z), AT + W + z), z == 51 ? Blocks.WATER : Blocks.FARMLAND);
        hall.id = -4040; hall.owner = ID; hall.what = "flatcheck"; hall.done = true; hall.tidied = true;
        hall.x0b = AT + 48; hall.x1b = AT + 56; hall.z0b = AT + W + 46; hall.z1b = AT + W + 54; hall.floorY = hill(AT + 52, AT + W + 50) + 1;
        for (int x = hall.x0b; x <= hall.x1b; x++) for (int z = hall.z0b; z <= hall.z1b; z++) keep(new BlockPos(x, hall.floorY, z), Blocks.COBBLESTONE);
        ConstructData.get(lv).sites.put(hall.id, hall);
        a.x0 = AT; a.z0 = AT; a.x1 = AT + W - 1; a.z1 = AT + W - 1;
        b.x0 = AT; b.z0 = AT + W; b.x1 = AT + W - 1; b.z1 = AT + 2 * W - 1;
        for (Claim c : List.of(a, b)) { c.owner = ID; c.ownerName = "FlatCheck"; PropertyData.get(lv).deeds.add(c); }
        for (int x = AT - OUT; x < AT + W + OUT; x++) for (int z = AT - OUT; z < AT + 2 * W + OUT; z++) if (!own(x, z)) for (int y = f0 - 2; y < f0 + HIGH; y++) { BlockPos q = new BlockPos(x, y, z); out.put(q, lv.getBlockState(q)); }
        r.check("land that was not bought as a plot has no button", !Flat.order(lv, a, ID).isEmpty());
        for (Claim c : List.of(a, b)) LandData.get(r.server).put(new Parcel(c.id, "", LandSize.S, false, 0));
        String one = Flat.order(lv, a, ID), two = Flat.order(lv, b, ID);
        if (!r.check("both plots are taken", one.isEmpty() && two.isEmpty(), one + two)) { end(); return; }
        r.check("a second press says why not", !Flat.order(lv, a, ID).isEmpty());
        r.check("the land can still be sold", !Campus.busy(a.id));
        r.after(120, () -> guard(this::restart));
    }
    private void keep(BlockPos q, Block s) { set(q, s); his.put(q, lv.getBlockState(q)); }

    /** In the middle of the work, with a building that waits for the ground. */
    private void restart() {
        CampusData d = CampusData.get(r.server);
        Order o = Campus.orderOn(r.server, a.kind, a.id);
        r.check("it runs by itself and is not finished yet", o != null && o.flat() && o.state == Order.State.ACTIVE, o == null ? "no order" : o.state + " " + o.waiting);
        if (o == null) { end(); return; }
        var p = net.neoforged.neoforge.common.util.FakePlayerFactory.get(lv, new com.mojang.authlib.GameProfile(ID, "FlatCheck"));
        CompoundTag t = new CompoundTag(); t.putString("a", "build"); t.putInt("x", AT + 30); t.putInt("z", AT + 30);
        Flat.wait(p, o, t);
        CampusData back = CampusData.load(d.save(new CompoundTag(), lv.registryAccess()), lv.registryAccess());
        r.check("the building that waits is saved", back.later.stream().anyMatch(e -> e.getCompound("build").getInt("x") == AT + 30));
        for (Claim c : List.of(a, b)) { Order w = Campus.orderOn(r.server, c.kind, c.id); if (w != null) d.orders.put(w.id, back.orders.get(w.id)); }
        poll();
    }
    private void poll() {
        if ((Campus.orderOn(r.server, a.kind, a.id) != null || Campus.orderOn(r.server, b.kind, b.id) != null) && ticks++ < 300) { r.after(20, () -> guard(this::poll)); return; }
        CampusData d = CampusData.get(r.server);
        if (!r.check("both are done after the restart", d.flat.containsKey(a.id) && d.flat.containsKey(b.id), ticks + " " + d.flat)) { end(); return; }
        int level = d.flat.get(a.id);
        r.check("joined plots have one height", d.flat.get(b.id) == level, level + " and " + d.flat.get(b.id));
        int off = 0, soft = 0, wet = 0, grey = 0, step = 0;
        String first = "", steep = "", buried = "";
        int ring = 0;
        Map<Long, Integer> cols = new HashMap<>();
        for (BlockPos q : his.keySet()) cols.put(BlockPos.asLong(q.getX(), 0, q.getZ()), q.getX() >= hall.x0b && q.getX() <= hall.x1b && q.getZ() >= hall.z0b && q.getZ() <= hall.z1b ? hall.floorY : hill(q.getX(), q.getZ()));
        for (int x = AT; x < AT + W; x++) for (int z = AT; z < AT + 2 * W; z++) {
            final int px = x, pz = z;
            if (his.keySet().stream().anyMatch(q -> Math.abs(q.getX() - px) <= 1 && Math.abs(q.getZ() - pz) <= 1)) continue;
            int y = top(x, z), edge = Math.min(Math.min(x - AT, AT + W - 1 - x), Math.min(z - AT, AT + 2 * W - 1 - z));
            boolean away = true;
            for (var e : cols.entrySet()) {
                int far = Math.max(Math.abs(BlockPos.getX(e.getKey()) - x), Math.abs(BlockPos.getZ(e.getKey()) - z));
                away &= far > Math.abs(e.getValue() - level) + 8;
                if (far == 3 && Math.abs(y - e.getValue()) > 1 && ring++ == 0) buried = x + " " + y + " " + z + " beside " + e.getValue();
            }
            boolean yard = x >= hall.x0b - 5 && x <= hall.x1b + 5 && z >= hall.z0b - 5 && z <= hall.z1b + 5;
            if (yard && Math.abs(y - hall.floorY) > 1 && ring++ == 0) buried = x + " " + y + " " + z + " at the building " + hall.floorY;
            if (edge >= 24 && away && y != level && off++ == 0) first = x + " " + y + " " + z;
            if (!lv.getBlockState(new BlockPos(x, y, z)).is(Blocks.GRASS_BLOCK)) grey++;
            for (int k = 0; k <= 8; k++) { BlockState s = lv.getBlockState(new BlockPos(x, y - k, z)); if (!s.getFluidState().isEmpty()) wet++; else if (!s.blocksMotion()) soft++; }
            if (x + 1 < AT + W && z + 1 < AT + 2 * W && edge > 0 && (Math.abs(top(x + 1, z) - y) > 2 || Math.abs(top(x, z + 1) - y) > 2) && his.keySet().stream().noneMatch(q -> Math.abs(q.getX() - px) <= 2 && Math.abs(q.getZ() - pz) <= 2) && step++ == 0) steep = x + " " + y + " " + z;
        }
        r.check("the inside of both plots is level", off == 0, off + " first " + first + " level " + level);
        r.check("the ground meets the hut, the path, the field, the cellar and the building at their own height", ring == 0, ring + " first " + buried);
        r.check("grass everywhere", grey == 0, grey);
        r.check("solid eight blocks deep, no lava, no water", soft == 0 && wet == 0, soft + " open, " + wet + " wet");
        r.check("soft steps towards the edges", step == 0, step + " first " + steep);
        int gone = 0, diff = 0;
        for (var e : his.entrySet()) if (lv.getBlockState(e.getKey()).getBlock() != e.getValue().getBlock()) gone++;
        for (var e : out.entrySet()) { BlockState n = lv.getBlockState(e.getKey()); if (n != e.getValue() && !(green(n) && green(e.getValue()))) diff++; }
        r.check("his hut, chests, shaft, cellar, path, field and its water stay (" + his.size() + " blocks)", gone == 0, gone);
        r.check("nothing past the border was touched", diff == 0, diff);
        r.check("free only once", !Flat.order(lv, a, ID).isEmpty());
        rules();
        // sold while it runs
        d.flat.remove(a.id);
        String again = Flat.order(lv, a, ID);
        PropertyData.get(lv).deeds.remove(a);
        Flat.tick(r.server, d);
        r.check("sold while it runs: the crew leaves", again.isEmpty() && d.orders.values().stream().noneMatch(o -> o.open() && o.claimId == a.id), again);
        end();
    }
    /** What needs no blocks: four plots, the sea, a park. */
    private void rules() {
        CampusData d = CampusData.get(r.server);
        PropertyData pd = PropertyData.get(lv);
        UUID who = UUID.fromString("00000000-0000-4000-8000-000000000425");
        Claim[] p = new Claim[4];   // south-west, south-east, north-west, north-east
        var was = GroundWork.trial;
        int sea = ChunkGate.sea(lv), high = sea + 30, x0 = AT + 4000, z0 = AT + 4000;
        try {
            for (int i = 0; i < 4; i++) {
                Claim c = p[i] = new Claim(Claim.Kind.DEED, -4050 - i);
                c.x0 = x0 + i % 2 * 64; c.x1 = c.x0 + 63; c.z0 = z0 - i / 2 * 64; c.z1 = c.z0 + 63;
                c.owner = who; c.ownerName = "FlatCheck";
                pd.deeds.add(c);
                LandData.get(r.server).put(new Parcel(c.id, "", LandSize.S, false, 0));
            }
            GroundWork.trial = (x, z) -> high - 12;
            d.flat.put(p[0].id, high);
            String no = Flat.order(lv, p[1], who);
            Order o = trial(p[2], who);
            r.check("a plot waits for every plot of the same land that is still made flat", no.isEmpty() && !Flat.prepare(lv, o), no);
            d.orders.values().removeIf(q -> q.claimId == p[1].id);
            d.flat.put(p[1].id, high);
            measure(o);
            int bad = 0;
            for (int x = p[0].x0 + 30; x <= p[0].x1; x++) for (int z = p[0].z0; z < p[0].z0 + 20; z++) if (Flat.target(o, x, z) != high) bad++;
            r.check("the third of four plots leaves no new step between the first two", bad == 0 && o.floorY == high, bad + " at " + o.floorY);
            d.flat.remove(p[0].id); d.flat.remove(p[1].id);
            GroundWork.trial = (x, z) -> x > p[3].x1 - 4 ? sea - 9 : high;
            o = trial(p[3], who); measure(o);
            r.check("a strip of sea at the border stays, without a coast mark", Flat.sea(o, p[3].x1, p[3].z0 + 9) && !Flat.sea(o, p[3].x0, p[3].z0 + 9), o.level[0]);
            GroundWork.trial = (x, z) -> x > p[3].x1 - 4 && x < p[3].x1 + 6 && z > p[3].z0 + 20 && z < p[3].z0 + 30 ? sea - 9 : high;
            o = trial(p[3], who); measure(o);
            r.check("a pond on the border is still filled", !Flat.sea(o, p[3].x1, p[3].z0 + 25), o.level[0]);
            var zones = net.indcomplex.area.AreaData.all().stream().filter(z -> !z.plots().isEmpty()).toList();
            if (!zones.isEmpty()) p[3].key = zones.get(0).plots().get(0).id();
            r.check("a plot in an industrial park has no button", Flat.why(lv, p[3]).contains("industrial park"), zones.size() + " parks " + Flat.why(lv, p[3]));
        } finally {
            GroundWork.trial = was;
            for (Claim c : p) if (c != null) { pd.deeds.remove(c); LandData.get(r.server).remove(c.id); d.flat.remove(c.id); d.orders.values().removeIf(o -> o.claimId == c.id); }
        }
    }
    private Order trial(Claim c, UUID who) {
        Order o = new Order();
        o.id = Integer.MAX_VALUE; o.claimKind = c.kind; o.claimId = c.id; o.preset = Flat.PRESET; o.account = new Account(who, "");
        o.x0 = c.x0; o.z0 = c.z0; o.x1 = c.x1; o.z1 = c.z1;
        return o;
    }
    private void measure(Order o) {
        Flat.prepare(lv, o);
        int w = o.x1 - o.x0 + 1;
        o.gen = new int[w * (o.z1 - o.z0 + 1)];
        for (int i = 0; i < o.gen.length; i++) o.gen[i] = GroundWork.gen(lv, o.x0 + i % w, o.z0 + i / w);
        o.floorY = Flat.floor(lv, o);
    }

    private static boolean green(BlockState s) { return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT); }

    private void end() {
        GroundWork.trial = null;
        try {
            CampusData d = CampusData.get(r.server);
            for (Claim c : List.of(a, b)) { d.orders.values().removeIf(o -> o.claimId == c.id); d.flat.remove(c.id); LandData.get(r.server).remove(c.id); PropertyData.get(lv).deeds.remove(c); }
            ConstructData.get(lv).sites.remove(hall.id);
            d.later.removeIf(t -> t.getUUID("who").equals(ID));
            d.setDirty();
            saved.forEach((q, s) -> { if (lv.getBlockState(q) != s) lv.setBlock(q, s, 2 | 16); });
            force(false);
        } finally { r.done(); }
    }
}
