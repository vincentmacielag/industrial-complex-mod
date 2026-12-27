/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.war;

import net.indcomplex.compound.CompoundDevice;
import net.indcomplex.compound.Compounds;
import net.indcomplex.core.Reg;
import net.indcomplex.economy.Prices;
import net.indcomplex.security.SecurityGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.Iterator;

public final class War {
    private War() {}
    public static DeferredItem<Item> SALVAGE;
    public static net.neoforged.neoforge.registries.DeferredBlock<CommandPostBlock> COMMAND_POST;

    public record State(CompoundTag tag) implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(Reg.id("war_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, State::tag, State::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Act(String action, String arg) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(Reg.id("war_act"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Act::action, ByteBufCodecs.STRING_UTF8, Act::arg, Act::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    private static void register(RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> ctx.enqueueWork(() -> net.indcomplex.client.war.WarClient.state(p.tag())));
        r.playToServer(Act.TYPE, Act.CODEC, (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) ctx.enqueueWork(() -> Director.act(sp, p.action(), p.arg())); });
    }

    public static void init(IEventBus modBus) {
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.COMMON, WarConfig.SPEC, "indcomplex-war.toml");
        SALVAGE = Reg.item("military_salvage", Reg.Tab.ECONOMY);
        COMMAND_POST = Reg.BLOCKS.register("command_post", () -> new CommandPostBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                .strength(4f, 6f).requiresCorrectToolForDrops().noOcclusion().sound(net.minecraft.world.level.block.SoundType.METAL)));
        Reg.item("command_post", p -> new net.minecraft.world.item.BlockItem(COMMAND_POST.get(), p), Reg.Tab.ECONOMY);
        modBus.addListener(War::register);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> Director.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener(War::onExplosion);
        NeoForge.EVENT_BUS.addListener(War::onDrops);
        NeoForge.EVENT_BUS.addListener(War::onJoin);
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> WarCommands.register(e));
        Threat.init();
        BaseDamage.init();   // 043 milbases: tracked base combat damage & buried chest protection
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> Threat.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> Threat.register(e));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> Threat.stopping());
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent e) -> { if (!e.getLevel().isClientSide() && e.getEntity().getTags().contains("indc_raider")) Director.left(e.getEntity()); });
        // 043 war: below
        CampaignCheck.register();
        net.indcomplex.core.Hooks.shipSunk.add((lv, faction, cls, killer) -> Campaign.sunk(faction, cls, killer));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.EntityMountEvent e) -> { if (e.isMounting() && !e.getLevel().isClientSide() && e.getEntityMounting() instanceof ServerPlayer p) Assets.note(e.getEntityBeingMounted(), p); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent e) -> {
            if (e.getLevel().isClientSide() || !(e.getEntity() instanceof net.indcomplex.vehicles.VehicleBase || e.getEntity() instanceof net.indcomplex.naval.ShipBase)) return;
            if (e.getEntity() instanceof net.indcomplex.naval.WarShip) Battles.left(e.getEntity());
            Assets.left(e.getEntity());
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) -> {
            if (!(e.getEntity() instanceof net.indcomplex.factions.Soldier so) || so.level().isClientSide()) return;
            var by = e.getSource().getEntity();
            if (by != null && !(by instanceof ServerPlayer)) by = by.getControllingPassenger();
            if (by instanceof ServerPlayer p) Campaign.fell(so, p);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) Director.ownerDied(p); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) Director.loggedOut(p); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e) -> Director.stopping(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> Director.clear());
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) Director.sync(p, false); });
    }

    // ---------------------------------------------------------------- hooks other code calls
    /** Soldier.shouldAttack for raiders: only the compound's defenders. */
    public static boolean raiderTarget(net.indcomplex.factions.Soldier s, LivingEntity e) {
        java.util.UUID o = Director.ownerOf(s);
        return o != null && Director.defender(o, e);
    }
    /** VehicleBase.wreckStack for raid vehicles. */
    public static ItemStack salvageFor(net.indcomplex.vehicles.VehicleBase v) {
        if (Battles.knows(v)) return ItemStack.EMPTY;
        int n = switch (v.getType().builtInRegistryHolder().key().location().getPath()) {
            case "apc" -> 4; case "pickup_truck" -> 2; case "attack_helicopter" -> 5; case "transport_helicopter" -> 5; case "fighter_jet" -> 7; default -> 3; };
        return new ItemStack(SALVAGE.get(), n + v.level().random.nextInt(3));
    }
    /** J1/J2/J3 devices ask this: true while a raid has knocked the device out (until it ends and it is repaired). */
    public static boolean isOffline(net.minecraft.server.level.ServerLevel lv, BlockPos p) { return Director.isOffline(lv, p); }

    // ---------------------------------------------------------------- events
    private static void onExplosion(ExplosionEvent.Detonate e) {
        if (!(e.getLevel() instanceof net.minecraft.server.level.ServerLevel lv)) return;
        net.minecraft.world.phys.Vec3 cpos = e.getExplosion().center();
        Raid r = Director.raidNear(lv, cpos);
        boolean playerSource = e.getExplosion().getIndirectSourceEntity() instanceof ServerPlayer;
        if (r == null) {
            if (Battles.near(lv, cpos) && !playerSource) { e.getAffectedBlocks().clear(); return; }
            // 043 milbases: non-raid hostile combat explosions on owned claims route through capped BaseDamage (zero drops, cheap 1-button repair)
            if (!WarConfig.baseDamage() || !Repair.on() || lv != lv.getServer().overworld() || e.getAffectedBlocks().isEmpty()) return;
            var src = e.getExplosion().getIndirectSourceEntity();
            var direct = e.getExplosion().getDirectSourceEntity();
            java.util.UUID attacker = src instanceof ServerPlayer sp ? sp.getUUID() : null;
            if (direct instanceof net.indcomplex.naval.ShellProjectile sh && sh.shooter != null) attacker = sh.shooter;
            var center = BlockPos.containing(cpos);
            var claim = net.indcomplex.property.PropertyData.get(lv).claimAt(center.getX(), center.getZ());
            if (claim == null || claim.owner == null) return;
            if (attacker != null && (claim.isMember(attacker) || net.indcomplex.business.Business.sameBiz(claim.owner, attacker))) return;
            e.getAffectedBlocks().clear();
            String who = direct != null ? direct.getName().getString() : src != null ? src.getName().getString() : "Combat strike";
            BaseDamage.strike(lv, center, who, attacker, e.getExplosion().radius());
            return;
        }
        filterExplosion(lv, cpos, playerSource, e.getAffectedBlocks());
    }
    /** 043 war: battle shells break ZERO blocks; country strikes break ONLY fortification blocks (or zero when countryDamage is off), never buildings, machines, or chests. */
    static void filterExplosion(net.minecraft.server.level.ServerLevel lv, net.minecraft.world.phys.Vec3 center, boolean playerSource, java.util.List<BlockPos> blocks) {
        Raid r = Director.raidNear(lv, center);
        if (r == null && Battles.near(lv, center) && !playerSource) { blocks.clear(); return; }   // 043 war: their shells break no block, whoever's land is below
        if (r == null || playerSource) return;
        if (Campaign.on() && Campaign.country(r.source) && !WarConfig.countryDamage()) { blocks.clear(); return; }
        // fortification-only: everything else survives (the player's own buildings, chests, and the terrain too)
        Iterator<BlockPos> it = blocks.iterator();
        while (it.hasNext()) {
            BlockPos p = it.next();
            var st = lv.getBlockState(p);
            if (st.is(Compounds.FORTIFICATION) && !st.hasBlockEntity()) Director.breakBlock(lv, r.owner, p);
            it.remove();   // we break fortifications ourselves (no drops, so nothing is duplicated); nothing else is touched
        }
        for (CompoundDevice d : Compounds.owned(lv, r.owner)) if (d.devicePos().distSqr(BlockPos.containing(center)) <= 36) Director.deviceOffline(lv, r.owner, d.devicePos());
    }

    private static void onDrops(LivingDropsEvent e) {
        if (!(e.getEntity() instanceof net.indcomplex.factions.Soldier s) || !s.raider()) return;
        for (ItemStack st : Director.loot(s)) e.getDrops().add(new ItemEntity(s.level(), s.getX(), s.getY() + 0.3, s.getZ(), st));
    }

    private static void onJoin(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide() || !e.getEntity().getTags().contains("indc_raider")) return;
        if (!Director.knowsRaider(e.getEntity()) && !(e.getEntity() instanceof net.indcomplex.vehicles.VehicleBase v && v.isStolen())) e.setCanceled(true);   // leftover from a raid that was cut off by a restart
    }

    // ---------------------------------------------------------------- loot helper
    public static Item item(String id) { Item it = Prices.item(id); return it; }
    public static boolean has(String id) { return BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(id)); }
}
