/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.pharma;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.indcomplex.economy.Prices;
import net.indcomplex.townlife.Builder;
import net.indcomplex.underworld.Fac;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.List;

/** /indc pharma ... (op): give, pharmacy, hq, lab, tp, restock, prices. */
final class PharmaCommands {
    private PharmaCommands() {}
    private static void say(CommandSourceStack s, String t) { s.sendSuccess(() -> Component.literal(t), false); }

    /** Ground y under a point: natural ground there, else the player's own feet level. */
    private static int groundAt(ServerPlayer p, BlockPos at) {
        int g = Builder.ground(p.serverLevel(), at.getX(), at.getZ());
        return g == Integer.MIN_VALUE ? p.getBlockY() - 1 : g;
    }

    static void register(RegisterCommandsEvent e) {
        var coArg = Commands.argument("company", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(PharmaJobs.ISSUERS, b));
        var give = Commands.literal("give").then(Commands.argument("item", StringArgumentType.word()).suggests((c, b) -> {
                    List<String> l = new ArrayList<>(Meds.ITEMS.keySet()); l.addAll(List.of("hot_rx_stock", "hot_pharma", "hot_pharma_data", "hot_prototype")); l.addAll(PharmaJobs.ITEMS.keySet());
                    return SharedSuggestionProvider.suggest(l, b); })
                .executes(c -> giveN(c.getSource(), StringArgumentType.getString(c, "item"), 1))
                .then(Commands.argument("n", IntegerArgumentType.integer(1, 64)).executes(c -> giveN(c.getSource(), StringArgumentType.getString(c, "item"), IntegerArgumentType.getInteger(c, "n")))));
        var root = Commands.literal("pharma").requires(s -> s.hasPermission(2))
            .then(give)
            .then(Commands.literal("pharmacy").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                BlockPos at = p.blockPosition().relative(p.getDirection(), 14);
                String nat = net.indcomplex.core.Hooks.nationAt.at(p.serverLevel(), at); boolean tp = PharmaBuild.pharmChoice(nat, 0) != null;
                PharmaBuild.pharmacy(p.serverLevel(), at.getX() - (tp ? PharmaBuild.TPL_W : PharmaBuild.PH_W) / 2, groundAt(p, at), at.getZ() - (tp ? PharmaBuild.TPL_D : PharmaBuild.PH_D) / 2, nat);
                say(c.getSource(), "pharmacy queued 14 blocks ahead"); return 1; }))
            .then(Commands.literal("hq").then(coArg.executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException(); String co = StringArgumentType.getString(c, "company");
                PharmaBuild.HqSite h = PharmaBuild.hqSite(co);
                if (h == null) { c.getSource().sendFailure(Component.literal("unknown company")); return 0; }
                BlockPos at = p.blockPosition().relative(p.getDirection(), 36);
                PharmaBuild.hq(p.serverLevel(), co, h.name(), at.getX() - PharmaBuild.HQ_W / 2, groundAt(p, at), at.getZ() - PharmaBuild.HQ_D / 2);   // BLEND: ahead-of-player test build
                say(c.getSource(), h.name() + " HQ queued 36 blocks ahead"); return 1; })))
            .then(Commands.literal("lab").executes(c -> lab(c.getSource(), null))
                .then(Commands.argument("faction", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(Fac.ids(), b)).executes(c -> lab(c.getSource(), StringArgumentType.getString(c, "faction")))))
            .then(Commands.literal("tp").then(Commands.literal("hq").then(coArg.executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException(); PharmaBuild.HqSite h = PharmaBuild.hqSite(StringArgumentType.getString(c, "company"));
                if (h == null) { c.getSource().sendFailure(Component.literal("unknown company")); return 0; }
                ServerLevel lv = p.serverLevel(); int x = h.cx(), z = h.cz() + PharmaBuild.HQ_D / 2 + 10;
                for (PharmaData.Placed q : PharmaData.get(lv.getServer()).placed)   // an HQ that stands keeps the place it was built at
                    if (q.hasBox && "hq".equals(q.kind) && h.company().equals(q.company)) { BlockPos built = BlockPos.of(q.centre); x = built.getX(); z = built.getZ() + PharmaBuild.HQ_D / 2 + 10; }
                lv.getChunk(x >> 4, z >> 4);
                int y = lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                p.teleportTo(lv, x + 0.5, y + 1, z + 0.5, p.getYRot(), p.getXRot());
                say(c.getSource(), "at " + h.name() + " HQ (it builds once you are near and the chunks are ready)"); return 1; }))))
            .then(Commands.literal("test").then(Commands.argument("what", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("counter", "cabinet", "till", "desk", "fridge", "safe", "dealer"), b)).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException(); String w = StringArgumentType.getString(c, "what");
                net.minecraft.world.level.block.Block blk = switch (w) { case "counter" -> PharmaBlocks.COUNTER.get(); case "cabinet" -> PharmaBlocks.CABINET.get(); case "till" -> PharmaBlocks.TILL.get(); case "desk" -> PharmaBlocks.DESK.get();
                    case "fridge" -> PharmaBlocks.FRIDGE.get(); case "safe" -> PharmaBlocks.SAFE.get(); default -> PharmaBlocks.DEALER.get(); };
                ServerLevel lv = p.serverLevel(); BlockPos o = p.blockPosition(), best = null;
                for (int dx = -40; dx <= 40; dx++) for (int dz = -40; dz <= 40; dz++) for (int dy = -8; dy <= 12; dy++) { BlockPos q = o.offset(dx, dy, dz); if (lv.getBlockState(q).is(blk) && (best == null || q.distSqr(o) < best.distSqr(o))) best = q; }
                if (best == null) { c.getSource().sendFailure(Component.literal("no " + w + " within 40 blocks")); return 0; }
                net.minecraft.core.Direction f = lv.getBlockState(best).getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
                BlockPos st = best.relative(f, 1);
                float yaw = f.getOpposite().toYRot();
                p.teleportTo(lv, st.getX() + 0.5, st.getY(), st.getZ() + 0.5, yaw, 25f);
                say(c.getSource(), w + " at " + best.toShortString() + " facing " + f); return 1; })))
            .then(Commands.literal("restock").executes(c -> { int n = PharmaTick.restockAll(c.getSource().getLevel()); say(c.getSource(), n + " cabinets refilled"); return n; }))
            .then(Commands.literal("prices").executes(c -> {
                for (PharmaJobs.Row r : PharmaJobs.ROWS) { long b = Prices.base("indcomplex:" + r.id()); say(c.getSource(), r.id() + ": base $" + String.format("%,d", b) + " x" + r.k() + " = $" + String.format("%,d", Math.round(b * r.k())) + "  [" + r.contract() + "]"); }
                for (String m : Meds.ITEMS.keySet()) say(c.getSource(), m + ": $" + Meds.PRICE.get(m));
                return 1; }));
        e.getDispatcher().register(Commands.literal("indc").requires(s -> s.hasPermission(2)).then(root));
    }

    private static int giveN(CommandSourceStack src, String id, int n) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        Item it = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("indcomplex", id));
        if (it == null || it == net.minecraft.world.item.Items.AIR) { src.sendFailure(Component.literal("no item " + id)); return 0; }
        ItemStack st = new ItemStack(it, n);
        if (!p.getInventory().add(st)) p.drop(st, false);
        say(src, "gave " + n + " " + id); return 1;
    }
    private static int lab(CommandSourceStack src, String faction) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = src.getPlayerOrException();
        Fac f = faction == null ? Fac.get(PharmaLabs.LAB_FACTIONS[0]) : Fac.get(faction);
        if (f == null) { src.sendFailure(Component.literal("unknown faction")); return 0; }
        BlockPos at = p.blockPosition().relative(p.getDirection(), 14);
        String nat = net.indcomplex.core.Hooks.nationAt.at(p.serverLevel(), at); int[] sz = PharmaLabs.labSize(nat);
        PharmaLabs.build(p.serverLevel(), f, at.getX() - sz[0] / 2, groundAt(p, at), at.getZ() - sz[1] / 2, nat);
        say(src, f.name() + " drug lab queued 14 blocks ahead"); return 1;
    }
}
