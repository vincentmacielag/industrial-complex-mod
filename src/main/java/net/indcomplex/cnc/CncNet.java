/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.cnc;

import net.indcomplex.core.Reg;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Editor <-> server packets. */
public final class CncNet {
    private CncNet() {}

    public static final int SAVE_HAND = 0, SAVE_MACHINE = 1, RUN = 2;

    /** Client -> server: save the program to the held card / the machine's card, or run it on the machine. */
    public record ProgramPacket(int mode, BlockPos pos, String kind, String name, String text) implements CustomPacketPayload {
        public static final Type<ProgramPacket> TYPE = new Type<>(Reg.id("cnc_program"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ProgramPacket> CODEC = StreamCodec.of(
                (b, p) -> { b.writeVarInt(p.mode); b.writeBlockPos(p.pos); b.writeUtf(p.kind, 16); b.writeUtf(p.name, 128); b.writeUtf(p.text, ProgramData.MAX_TEXT); },
                b -> new ProgramPacket(b.readVarInt(), b.readBlockPos(), b.readUtf(16), b.readUtf(128), b.readUtf(ProgramData.MAX_TEXT)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server -> client: open the program editor (dev command / tools). mode: 0 free, 1 card in hand, 2 machine at pos. */
    public record OpenEditorPacket(int mode, BlockPos pos, String kind, String name, String text) implements CustomPacketPayload {
        public static final Type<OpenEditorPacket> TYPE = new Type<>(Reg.id("cnc_open_editor"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenEditorPacket> CODEC = StreamCodec.of(
                (b, p) -> { b.writeVarInt(p.mode); b.writeBlockPos(p.pos); b.writeUtf(p.kind, 16); b.writeUtf(p.name, 128); b.writeUtf(p.text, ProgramData.MAX_TEXT); },
                b -> new OpenEditorPacket(b.readVarInt(), b.readBlockPos(), b.readUtf(16), b.readUtf(128), b.readUtf(ProgramData.MAX_TEXT)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToServer(ProgramPacket.TYPE, ProgramPacket.CODEC, (p, ctx) -> ctx.enqueueWork(() -> handle(ctx, p)));
        r.playToClient(OpenEditorPacket.TYPE, OpenEditorPacket.CODEC, (p, ctx) -> ctx.enqueueWork(() -> Cnc.OPEN_EDITOR.accept(p)));
    }

    private static void msg(ServerPlayer pl, String s) { pl.displayClientMessage(Component.literal(s), true); }

    private static void handle(IPayloadContext ctx, ProgramPacket p) {
        if (!(ctx.player() instanceof ServerPlayer pl)) return;
        if (p.text().length() > ProgramData.MAX_TEXT) { msg(pl, "Program too long (64 KB max)."); return; }
        switch (p.mode()) {
            case SAVE_HAND -> {
                ItemStack st = pl.getMainHandItem().getItem() instanceof ProgramCardItem ? pl.getMainHandItem()
                        : pl.getOffhandItem().getItem() instanceof ProgramCardItem ? pl.getOffhandItem() : ItemStack.EMPTY;
                if (st.isEmpty()) { msg(pl, "Hold a Program Card to save to it."); return; }
                st.set(Cnc.PROGRAM.get(), new ProgramData(p.kind(), p.name(), p.text()));
                msg(pl, "Saved to the program card.");
            }
            case SAVE_MACHINE, RUN -> {
                if (pl.distanceToSqr(p.pos().getX() + .5, p.pos().getY() + .5, p.pos().getZ() + .5) > 100) return;
                if (!(pl.level().getBlockEntity(p.pos()) instanceof DesktopCncBlockEntity be)) return;
                if (p.mode() == SAVE_MACHINE) {
                    ItemStack card = be.inv.getStackInSlot(DesktopCncBlockEntity.CARD);
                    if (card.isEmpty()) { card = new ItemStack(Cnc.PROGRAM_CARD.get()); be.inv.setStackInSlot(DesktopCncBlockEntity.CARD, card); }
                    card.set(Cnc.PROGRAM.get(), new ProgramData(p.kind(), p.name(), p.text()));
                    be.inv.setStackInSlot(DesktopCncBlockEntity.CARD, card);
                    msg(pl, "Saved to the machine's program card.");
                } else {
                    String err = be.start(p.text(), p.name());
                    if (err != null) be.report(err);
                }
            }
            default -> {}
        }
    }
}
