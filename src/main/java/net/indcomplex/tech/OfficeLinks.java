package net.indcomplex.tech;

import net.minecraft.server.level.ServerPlayer;

import java.util.function.BiConsumer;

public final class OfficeLinks {
    private OfficeLinks() {}
    public static volatile BiConsumer<ServerPlayer, String> open;

    public static boolean atComputer(ServerPlayer p) { return net.indcomplex.tech.office.OfficeNet.atSignedInComputer(p); }
}
