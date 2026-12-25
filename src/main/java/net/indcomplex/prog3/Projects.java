/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.prog3;

import net.indcomplex.core.Planned;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Bank;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.indcomplex.economy.Prices;
import net.indcomplex.factions.PlayerThings;
import net.indcomplex.progress.Levels;
import net.indcomplex.progress.ProgressData;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.*;

/** Big projects: the company builds a Power Grid, a Station ground segment and a Moon Base in stages, which then earn. */
public final class Projects {
    private Projects() {}

    static final String[] NAMES = {"Power Grid", "Station", "Moon Base"};
    static final long[] PERMIT = {5_000, 25_000, 50_000};
    static final int[] LEVEL = {2, 4, 5};
    static final int STAGES = 4;
    static final long PERIOD = 24_000;
    static final String[][] STAGE_NAMES = {
            {"Control house", "Transmission towers", "Transformer yard", "Commissioning"},
            {"Control building", "Tracking dishes", "Propellant farm", "Crew launches"},
            {"Program center", "Cargo yard", "Habitat hall", "Moon cargo"}};
    /** "id count" per stage; a stage with none is done by events (see EVENTS). */
    static final String[][] NEEDS = {
            {"steel_plate 128,structural_gusset 48,minecraft:gray_concrete 256", "tower_section_m 8,welded_frame 16,aluminum_plate 96",
             "transformer_m 4,switchgear_m 4,control_cabinet 4,wiring_harness 48", "circuit_board 64,battery_bank 6,cooling_pump_m 4"},
            {"steel_plate 128,control_cabinet 6,circuit_board 96", "pressure_vessel 8,titanium_plate 64,solar_panel_frame 24,solar_cell 96",
             "fuel_tank 6,avionics_bay 6,heat_shield_panel 24", ""},
            {"steel_plate 128,circuit_board 96,control_cabinet 6", "lunar_builder_robot 3,titanium_plate 64,solar_panel_frame 24",
             "hab_kit 2,power_kit 2,greenhouse_kit 1", ""}};
    /** Stage 4 of the Station: satellite launches. Stage 4 of the Moon Base: cargo landings at your moon base. */
    static final int[] EVENTS = {0, 3, 3};

    public static DeferredBlock<Board> BOARD;

    static void init() {
        BOARD = Reg.BLOCKS.register("project_board", () -> new Board(BlockBehaviour.Properties.of().strength(-1f, 3600000f).sound(SoundType.METAL).noLootTable()));
        Planned.keep("company projects", () -> List.copyOf(BOXES));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> {
            if (net.indcomplex.core.Hooks.payloadOrbited == wrapped) return;   // a second world in the same game
            var now = net.indcomplex.core.Hooks.payloadOrbited;   // Economy has set it by now: ours goes on top
            net.indcomplex.core.Hooks.payloadOrbited = (p, stack) -> { now.onOrbit(p, stack); if (Careers.on()) event(p.server, p.getUUID(), 1); };
            wrapped = net.indcomplex.core.Hooks.payloadOrbited;
        });
    }

    private static Object wrapped;

    public static class Board extends Block {
        Board(Properties p) { super(p); }
        @Override protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player pl, BlockHitResult hit) {
            if (!level.isClientSide && pl instanceof ServerPlayer p && Careers.on()) Net.open(p, "projects", null);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    // ---------------------------------------------------------------- records

    private static final List<int[]> BOXES = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** blocks still to place, per project id */
    private static final Map<Integer, ArrayDeque<Map.Entry<BlockPos, BlockState>>> QUEUE = new LinkedHashMap<>();

    static void clear() { QUEUE.clear(); BOXES.clear(); }

    static ListTag all(MinecraftServer s) {
        CompoundTag root = Careers.Store.get(s).root;
        if (!root.contains("projects", 9)) root.put("projects", new ListTag());
        return root.getList("projects", 10);
    }

    static int[] box(CompoundTag t) {
        int type = t.getInt("type"), x = t.getInt("x"), z = t.getInt("z");
        return new int[] {x, z, x + Designs.SIZE[type][0] - 1, z + Designs.SIZE[type][1] - 1};
    }

    private static void boxes(MinecraftServer s) {
        BOXES.clear();
        for (Tag x : all(s)) BOXES.add(box((CompoundTag) x));
    }

    /** The land of a project is closed to everyone's pick and bucket; the board itself can be clicked. */
    public static boolean protects(Level level, BlockPos pos) {
        if (BOXES.isEmpty() || level.dimension() != Level.OVERWORLD || level.getBlockState(pos).getBlock() instanceof Board) return false;
        for (int[] r : BOXES) if (pos.getX() >= r[0] && pos.getX() <= r[2] && pos.getZ() >= r[1] && pos.getZ() <= r[3]) return true;
        return false;
    }

    /** Land deeds and grants may not reach into a project site. */
    public static boolean onSite(int x0, int z0, int x1, int z1) {
        for (int[] r : BOXES) if (r[0] <= x1 && r[2] >= x0 && r[1] <= z1 && r[3] >= z0) return true;
        return false;
    }

    static CompoundTag find(MinecraftServer s, int id) {
        for (Tag x : all(s)) if (((CompoundTag) x).getInt("id") == id) return (CompoundTag) x;
        return null;
    }

    static boolean member(MinecraftServer s, CompoundTag pr, UUID u) {
        return pr.getUUID("owner").equals(u) || Careers.partners(s, pr.getUUID("owner"), u) || pr.getCompound("helpers").contains(u.toString());
    }

    static boolean done(CompoundTag pr) { return pr.getInt("stage") >= STAGES; }

    /** The one project of that type this player's shop has, or null. */
    static CompoundTag of(MinecraftServer s, UUID u, int type) {
        for (Tag x : all(s)) { CompoundTag t = (CompoundTag) x; if (t.getInt("type") == type && member(s, t, u)) return t; }
        return null;
    }

    private static Item item(String id) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id.indexOf(':') < 0 ? "indcomplex:" + id : id)); }

    record Need(Item item, String key, int count) {}

    static List<Need> needs(int type, int stage) {
        List<Need> out = new ArrayList<>();
        if (stage >= STAGES || NEEDS[type][stage].isEmpty()) return out;
        for (String part : NEEDS[type][stage].split(",")) {
            String[] a = part.split(" ");
            out.add(new Need(item(a[0]), a[0], Integer.parseInt(a[1])));
        }
        return out;
    }

    static long value(int type) {
        long v = PERMIT[type];
        for (int st = 0; st < STAGES; st++) for (Need n : needs(type, st)) v += Prices.base("indcomplex:" + n.key().replace("minecraft:", "")) * n.count();
        return v;
    }

    /** Null = this shop may start it, else why not. */
    static String gate(MinecraftServer s, UUID u, int type) {
        if (of(s, u, type) != null) return "Your shop already has one.";
        for (int t = 0; t < 3; t++) { CompoundTag o = of(s, u, t); if (o != null && !done(o)) return "Finish your " + NAMES[t] + " first."; }
        if (Levels.level(s, u) < LEVEL[type]) return "Needs company level " + LEVEL[type] + " (" + Levels.NAMES[LEVEL[type]] + ").";
        if (type == 2) { CompoundTag st = of(s, u, 1); if (st == null || !done(st)) return "Finish your Station first."; }
        return null;
    }

    // ---------------------------------------------------------------- the site

    /** The footprint begins two blocks from where you stand, in the direction you face. {x, z} of its low corner. */
    static int[] corner(BlockPos at, Direction face, int type) {
        int w = Designs.SIZE[type][0], d = Designs.SIZE[type][1];
        return switch (face) {
            case NORTH -> new int[] {at.getX() - w / 2, at.getZ() - 2 - d + 1};
            case EAST -> new int[] {at.getX() + 2, at.getZ() - d / 2};
            case WEST -> new int[] {at.getX() - 2 - w + 1, at.getZ() - d / 2};
            default -> new int[] {at.getX() - w / 2, at.getZ() + 2};
        };
    }

    /** The ground under a column, looking down past trees and plants. */
    private static int groundAt(ServerLevel lv, int x, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
        while (m.getY() > lv.getMinBuildHeight()) {
            BlockState st = lv.getBlockState(m);
            if (!(st.isAir() || st.is(net.minecraft.tags.BlockTags.LOGS) || st.is(net.minecraft.tags.BlockTags.LEAVES) || st.canBeReplaced() && st.getFluidState().isEmpty())) break;
            m.move(Direction.DOWN);
        }
        return m.getY();
    }

    /** Null = the site is good and out[0] is its floor height; else the first thing wrong. */
    static String check(ServerLevel lv, int x0, int z0, int type, int[] out) {
        int w = Designs.SIZE[type][0], d = Designs.SIZE[type][1], x1 = x0 + w - 1, z1 = z0 + d - 1;
        if (lv.dimension() != Level.OVERWORLD) return "Projects are built on Earth.";
        BlockPos mid = new BlockPos((x0 + x1) / 2, 64, (z0 + z1) / 2);
        BlockPos town = net.indcomplex.core.Hooks.townCenter.get(lv);
        double dx = Math.max(0, Math.max(x0 - town.getX(), town.getX() - x1)), dz = Math.max(0, Math.max(z0 - town.getZ(), town.getZ() - z1));
        if (dx * dx + dz * dz < 140 * 140) return "Too close to town. Go at least 140 blocks from the town centre.";
        PropertyData pd = PropertyData.get(lv);
        List<Claim> claims = new ArrayList<>(pd.lots.values());
        claims.addAll(pd.deeds); claims.addAll(pd.exts);
        for (Claim c : claims) if (c.x1 >= x0 - 16 && c.x0 <= x1 + 16 && c.z1 >= z0 - 16 && c.z0 <= z1 + 16) return "A lot or land claim is within 16 blocks. Projects go on open land.";
        for (int x = x0 - 16; x <= x1 + 16; x += 8) for (int z = z0 - 16; z <= z1 + 16; z += 8) if (pd.inPark(x, z)) return "The Industrial Park is too close.";
        if (onSite(x0 - 16, z0 - 16, x1 + 16, z1 + 16)) return "Another project is too close.";
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++)
            if (lv.getChunkSource().getChunkNow(cx, cz) == null) return "Part of the site is not loaded. Stand closer or raise your view distance.";
        if (Planned.hits(lv, new BoundingBox(x0, lv.getMinBuildHeight(), z0, x1, lv.getMaxBuildHeight() - 1, z1), mid)) return "A road, airport or planned site runs through here.";
        List<Integer> heights = new ArrayList<>();
        int water = 0;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            int y = groundAt(lv, x, z);
            heights.add(y);
            if (!lv.getBlockState(new BlockPos(x, y, z)).getFluidState().isEmpty()) water++;
        }
        Collections.sort(heights);
        int low = heights.get(heights.size() / 50), high = heights.get(heights.size() - 1 - heights.size() / 50), floor = heights.get(heights.size() / 2);
        if (high - low > 6) return "The ground is too uneven (" + (high - low) + " blocks; at most 6).";
        if (water * 10 > w * d) return "Too much water (at most a tenth of the site).";
        if (anyPlayers(lv, x0, z0, x1, z1, floor))
            return "Someone has built or placed something here. Pick untouched ground.";
        out[0] = floor;
        return null;
    }

    /** A block that nature does not make, anywhere the build would go. */
    private static boolean anyPlayers(ServerLevel lv, int x0, int z0, int x1, int z1, int floor) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = floor - 4; y <= floor + 24; y++) {
            BlockState st = lv.getBlockState(m.set(x, y, z));
            if (!free(st) && !st.is(Blocks.BEDROCK)) return true;
        }
        return false;
    }

    /** May the builders replace this? Air, plants, water and natural ground only. */
    static boolean free(BlockState st) {
        return st.isAir() || st.canBeReplaced()   // PlayerThings knows a grown tree from placed logs and leaves
                || st.is(net.minecraft.tags.BlockTags.FLOWERS) || PlayerThings.natural(st);
    }

    static String start(ServerPlayer p, int type) {
        var s = p.server;
        UUID u = p.getUUID();
        if (type < 0 || type > 2) return "No such project.";
        String no = gate(s, u, type);
        if (no != null) return no;
        ServerLevel lv = p.serverLevel();
        BlockPos at = p.blockPosition();
        int[] c = corner(at, p.getDirection(), type), y = new int[1];
        no = check(lv, c[0], c[1], type, y);
        if (no != null) return no;
        if (!lv.getBlockState(at).canBeReplaced()) return "Stand in the open: the project board goes where you are.";
        if (!Careers.payOwn(p, PERMIT[type], "Permit: " + NAMES[type])) return "The permit costs " + Money.fmt(PERMIT[type]) + " of your own money.";
        CompoundTag pr = record(s, u, type, c[0], y[0], c[1], at);
        lv.setBlock(at, BOARD.get().defaultBlockState(), 3);
        queue(lv, pr);
        return NAMES[type] + " started. The board is where you stood; the site is marked out in front of you.";
    }

    static CompoundTag record(MinecraftServer s, UUID u, int type, int x, int y, int z, BlockPos board) {
        Careers.Store d = Careers.Store.get(s);
        CompoundTag pr = new CompoundTag();
        int id = d.root.getInt("projectId") + 1;
        d.root.putInt("projectId", id);
        pr.putInt("id", id); pr.putInt("type", type); pr.putUUID("owner", u);
        pr.putInt("x", x); pr.putInt("y", y); pr.putInt("z", z);
        pr.putLong("board", board.asLong());
        pr.putLong("value", value(type));
        pr.put("have", new CompoundTag()); pr.put("contrib", new CompoundTag()); pr.put("helpers", new CompoundTag());
        all(s).add(pr);
        boxes(s);
        d.setDirty();
        return pr;
    }

    /** Only while nothing has been delivered: the permit comes back to the owner. */
    static String cancel(ServerPlayer p, int id) {
        var s = p.server;
        CompoundTag pr = find(s, id);
        if (pr == null || !pr.getUUID("owner").equals(p.getUUID())) return "Only the one who started it can cancel it.";
        if (pr.getInt("stage") > 0 || !pr.getCompound("contrib").isEmpty()) return "Work has been delivered: it stays.";
        int type = pr.getInt("type");
        remove(s, id);
        BlockPos board = BlockPos.of(pr.getLong("board"));
        if (s.overworld().getBlockState(board).getBlock() instanceof Board) s.overworld().removeBlock(board, false);
        Bank.pay(s, p.getUUID(), PERMIT[type], "Permit refund: " + NAMES[type]);
        return "Cancelled. " + Money.fmt(PERMIT[type]) + " permit paid back. The marked ground stays.";
    }

    static void remove(MinecraftServer s, int id) {
        all(s).removeIf(x -> ((CompoundTag) x).getInt("id") == id);
        QUEUE.remove(id);
        boxes(s);
        Careers.Store.get(s).setDirty();
    }

    // ---------------------------------------------------------------- deliveries and stages

    /** Takes what the current stage still needs out of the player's inventory. */
    static String deliver(ServerPlayer p, int id) {
        var s = p.server;
        CompoundTag pr = find(s, id);
        if (pr == null || !member(s, pr, p.getUUID())) return "That is not your shop's project.";
        if (done(pr)) return "It is finished.";
        CompoundTag have = pr.getCompound("have");
        int took = 0;
        long worth = 0;
        var inv = p.getInventory();
        for (Need n : needs(pr.getInt("type"), pr.getInt("stage"))) {
            int left = n.count() - have.getInt(n.key());
            for (int i = 0; i < inv.items.size() && left > 0; i++) {
                ItemStack st = inv.items.get(i);
                if (!st.is(n.item())) continue;
                int k = Math.min(left, st.getCount());
                st.shrink(k);
                left -= k; took += k;
                worth += Math.max(1, Prices.base(BuiltInRegistries.ITEM.getKey(n.item()).toString())) * k;
                have.putInt(n.key(), have.getInt(n.key()) + k);
            }
        }
        if (took == 0) return "You carry nothing this stage still needs.";
        pr.put("have", have);
        contribute(pr, p.getUUID(), worth);
        Careers.Store.get(s).setDirty();
        advance(s, pr);
        return "Delivered " + took + " items.";
    }

    private static void contribute(CompoundTag pr, UUID u, long worth) {
        CompoundTag c = pr.getCompound("contrib");
        c.putLong(u.toString(), c.getLong(u.toString()) + worth);
        pr.put("contrib", c);
    }

    /** A satellite launched (kind 1) or a moon cargo landed (kind 2) for this player's shop. */
    static void event(MinecraftServer s, UUID u, int type) {
        CompoundTag pr = of(s, u, type);
        if (pr == null || pr.getInt("stage") != STAGES - 1) return;
        pr.putInt("events", pr.getInt("events") + 1);
        contribute(pr, u, 1);
        Careers.Store.get(s).setDirty();
        advance(s, pr);
    }

    /** From the moon base: a cargo flight of this owner key ("p:uuid" or "b:business") came down. */
    public static void moonCargo(MinecraftServer s, String ownerKey) {
        if (!Careers.on()) return;
        for (Tag x : all(s)) {
            CompoundTag pr = (CompoundTag) x;
            if (pr.getInt("type") == 2 && net.indcomplex.space.OwnerKey.isMember(ownerKey, pr.getUUID("owner"))) { event(s, pr.getUUID("owner"), 2); return; }
        }
    }

    static boolean stageFull(CompoundTag pr) {
        int type = pr.getInt("type"), stage = pr.getInt("stage");
        if (NEEDS[type][stage].isEmpty()) return pr.getInt("events") >= EVENTS[type];
        for (Need n : needs(type, stage)) if (pr.getCompound("have").getInt(n.key()) < n.count()) return false;
        return true;
    }

    static void advance(MinecraftServer s, CompoundTag pr) {
        if (done(pr) || !stageFull(pr)) return;
        int type = pr.getInt("type"), stage = pr.getInt("stage") + 1;
        pr.putInt("stage", stage);
        pr.put("have", new CompoundTag());
        EconData econ = EconData.get(s);
        for (var share : shares(pr).entrySet()) {
            int rep = (int) Math.round(5 * share.getValue());
            if (rep > 0) econ.rep.merge(share.getKey(), rep, Integer::sum);
            Bank.tell(s, share.getKey(), NAMES[type] + ": " + STAGE_NAMES[type][stage - 1] + " done (" + stage + " of " + STAGES + "), +" + rep + " reputation."
                    + (stage == STAGES ? " The project is finished and now earns " + Money.fmt(income(pr)) + " per 20 minutes of play, shared." : ""), true);
        }
        econ.setDirty();
        Careers.Store.get(s).setDirty();
        queue(s.overworld(), pr);
    }

    static Map<UUID, Double> shares(CompoundTag pr) {
        CompoundTag c = pr.getCompound("contrib");
        double total = 0;
        for (String k : c.getAllKeys()) total += c.getLong(k);
        Map<UUID, Double> out = new LinkedHashMap<>();
        if (total <= 0) out.put(pr.getUUID("owner"), 1.0);
        else for (String k : c.getAllKeys()) out.put(UUID.fromString(k), c.getLong(k) / total);
        return out;
    }

    static long income(CompoundTag pr) { return Math.round(pr.getLong("value") * 0.01); }

    /** Every 40 ticks: a finished project's clock runs while somebody who built it is online. */
    static void pay(MinecraftServer s) {
        for (Tag x : all(s)) {
            CompoundTag pr = (CompoundTag) x;
            if (!done(pr)) continue;
            var shares = shares(pr);
            if (shares.keySet().stream().noneMatch(u -> s.getPlayerList().getPlayer(u) != null)) continue;
            long clock = pr.getLong("clock") + 40;
            if (clock >= PERIOD) {
                clock = 0;
                for (var e : shares.entrySet()) {
                    long pay = Careers.capped(s, e.getKey(), (long) Math.floor(income(pr) * e.getValue()));
                    if (pay > 0) Bank.pay(s, e.getKey(), pay, "Project income: " + NAMES[pr.getInt("type")]);
                }
            }
            pr.putLong("clock", clock);
            Careers.Store.get(s).setDirty();
        }
    }

    static String addHelper(ServerPlayer p, int id, String name) {
        CompoundTag pr = find(p.server, id);
        if (pr == null || !pr.getUUID("owner").equals(p.getUUID())) return "Only the one who started it can add helpers.";
        ServerPlayer other = p.server.getPlayerList().getPlayerByName(name);
        if (other == null) return name + " is not online.";
        CompoundTag h = pr.getCompound("helpers");
        h.putString(other.getUUID().toString(), other.getGameProfile().getName());
        pr.put("helpers", h);
        Careers.Store.get(p.server).setDirty();
        other.sendSystemMessage(Component.literal(p.getGameProfile().getName() + " added you to their " + NAMES[pr.getInt("type")] + " project."));
        return other.getGameProfile().getName() + " can now deliver to it.";
    }

    // ---------------------------------------------------------------- building

    /** Everything that should stand now is queued again, so anything skipped before is tried again. */
    static void queue(ServerLevel lv, CompoundTag pr) {
        int type = pr.getInt("type"), x0 = pr.getInt("x"), y0 = pr.getInt("y"), z0 = pr.getInt("z");
        var plan = Designs.plan(type, pr.getInt("stage"));
        List<Map.Entry<BlockPos, BlockState>> ops = new ArrayList<>();
        BlockState fill = Blocks.COBBLESTONE.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        for (int x = 0; x < Designs.SIZE[type][0]; x++) for (int z = 0; z < Designs.SIZE[type][1]; z++) {
            for (int y = -4; y < 0; y++) ops.add(Map.entry(new BlockPos(x0 + x, y0 + y, z0 + z), fill));
            for (int y = 1; y <= 14; y++) if (!plan.blocks.containsKey(new BlockPos(x, y, z))) ops.add(Map.entry(new BlockPos(x0 + x, y0 + y, z0 + z), air));
        }
        List<Map.Entry<BlockPos, BlockState>> build = new ArrayList<>();
        for (var e : plan.blocks.entrySet()) build.add(Map.entry(e.getKey().offset(x0, y0, z0), e.getValue()));
        build.sort(Comparator.comparingInt(e -> e.getKey().getY()));
        ops.addAll(build);
        QUEUE.put(pr.getInt("id"), new ArrayDeque<>(ops));
    }

    /** One block of the plan: only air, plants and natural ground give way. */
    static boolean place(ServerLevel lv, BlockPos at, BlockState want) {
        BlockState now = lv.getBlockState(at);
        if (now == want || now.getBlock() == want.getBlock()) return false;
        if (!free(now) || now.getBlock() instanceof Board) return false;
        if (at.getY() < lv.getMinBuildHeight() || want.is(Blocks.COBBLESTONE) && !(now.isAir() || now.canBeReplaced())) return false;   // foundation only fills holes
        if (want.isAir() && now.isAir()) return false;
        lv.setBlock(at, want, 3);
        return true;
    }

    static void tick(MinecraftServer s) {
        int t = s.getTickCount();
        if (t == 5 || t % 1200 == 5) {   // after a restart: pick up what was not finished
            boxes(s);
            if (Careers.on()) for (Tag x : all(s)) {
                CompoundTag pr = (CompoundTag) x;
                if (pr.getInt("built") <= pr.getInt("stage") && !QUEUE.containsKey(pr.getInt("id"))) queue(s.overworld(), pr);
            }
        }
        if (QUEUE.isEmpty() || !Careers.on()) return;
        var job = QUEUE.entrySet().iterator().next();
        ServerLevel lv = s.overworld();
        int placed = 0, looked = 0;
        var q = job.getValue();
        while (!q.isEmpty() && placed < 150 && looked < 3000) {
            var op = q.peek();
            if (!net.indcomplex.core.ChunkGate.hasBlock(lv, op.getKey().getX(), op.getKey().getZ())) {   // waits for the site to be loaded; other sites go first
                int id = job.getKey();
                QUEUE.remove(id);
                QUEUE.put(id, q);
                return;
            }
            q.poll();
            looked++;
            if (place(lv, op.getKey(), op.getValue())) placed++;
        }
        if (q.isEmpty()) {
            CompoundTag pr = find(s, job.getKey());
            if (pr != null) { pr.putInt("built", pr.getInt("stage") + 1); Careers.Store.get(s).setDirty(); }
            QUEUE.remove(job.getKey());
        }
    }
}
