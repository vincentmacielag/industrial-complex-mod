/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.sentry;

import net.indcomplex.core.DamageTypes;
import net.indcomplex.core.ModSounds;
import net.indcomplex.law.PoliceCar;
import net.indcomplex.law.PoliceHeli;
import net.indcomplex.law.PoliceOfficer;
import net.indcomplex.printing.Printing;
import net.indcomplex.property.Claim;
import net.indcomplex.property.PropertyData;
import net.indcomplex.security.SecurityGuard;
import net.indcomplex.security.Wanted;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.joml.Vector3f;

import java.util.*;

public final class SentryBE extends BlockEntity implements MenuProvider, net.indcomplex.compound.CompoundDevice {
    public UUID owner; public String ownerName = "nobody";
    public int mode = Sentry.HOSTILE;
    public boolean police;
    public int range;                                         // 0 = the kind's full range
    public final Map<UUID, String> friends = new LinkedHashMap<>();
    public final ItemStackHandler inv = new ItemStackHandler(4) {
        @Override protected void onContentsChanged(int s) { setChanged(); }
        @Override public boolean isItemValid(int s, ItemStack st) { return type().ammoMul(st) > 0; }
    };
    public boolean noDrop;
    public boolean ground;
    public int store;
    String link = ""; private int feedT;

    // synced to the client
    public float yaw, pitch, prevYaw, prevPitch, aimYaw, aimPitch; public int recoil, lastFire; public boolean noAmmo, engaged; public int effMode = Sentry.HOSTILE;

    // server only
    private float curYaw, curPitch; private int cooldown, scan, claimT; private UUID target; private boolean dirty;
    Claim claim; private boolean ownProp;

    /** every loaded sentry (for /indc sentry list) */
    static final Set<SentryBE> LIVE = Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());
    @Override public void onLoad() { super.onLoad(); LIVE.add(this); if (level instanceof ServerLevel) net.indcomplex.compound.Compounds.register(this); }
    @Override public void setRemoved() { super.setRemoved(); LIVE.remove(this); if (level instanceof ServerLevel) net.indcomplex.compound.Compounds.unregister(this); }
    @Override public void onChunkUnloaded() { super.onChunkUnloaded(); LIVE.remove(this); if (level instanceof ServerLevel) net.indcomplex.compound.Compounds.unregister(this); }

    @Override public UUID owner() { return owner; }
    @Override public ServerLevel deviceLevel() { return (ServerLevel) level; }
    @Override public BlockPos devicePos() { return worldPosition; }
    @Override public String kind() { return type().id.equals("sentry_post") ? "sentry_light" : type().id; }
    @Override public String linkId() { return link; }
    @Override public void setLinkId(String id) { link = id == null ? "" : id; setChanged(); }
    @Override public List<net.minecraft.world.item.Item> ammoTypes() {
        if (type().stores()) return List.of(type().can());
        return type() == Sentry.Kind.HEAVY ? List.of(net.indcomplex.defense.GunType.ASSAULT.ammo(), net.indcomplex.defense.GunType.SNIPER.ammo())
                : List.of(net.indcomplex.defense.GunType.PISTOL.ammo(), net.indcomplex.defense.GunType.ASSAULT.ammo());
    }
    @Override public int ammoSpace(net.minecraft.world.item.Item it) {
        if (type().stores()) return it == type().can() ? Math.max(0, (type().store - rounds()) / type().per) : 0;
        int sp = 0; ItemStack probe = new ItemStack(it);
        if (type().ammoMul(probe) <= 0) return 0;
        for (int i = 0; i < inv.getSlots(); i++) { ItemStack c = inv.getStackInSlot(i); if (c.isEmpty()) sp += 64; else if (c.is(it)) sp += 64 - c.getCount(); }
        return sp;
    }
    @Override public int addAmmo(net.minecraft.world.item.Item it, int count) {
        int n = Math.min(count, ammoSpace(it)); if (n <= 0) return 0;
        if (type().stores()) { store += n * type().per; setChanged(); return n; }
        ItemStack st = new ItemStack(it, n);
        for (int i = 0; i < inv.getSlots() && !st.isEmpty(); i++) st = inv.insertItem(i, st, false);
        return n - st.getCount();
    }
    @Override public float ammoFill() { return type().stores() ? Mth.clamp(rounds() / (float) type().store, 0f, 1f) : Mth.clamp(rounds() / 256f, 0f, 1f); }
    @Override public int defenseValue() { return type().defense; }
    @Override public boolean working() { return mode != Sentry.OFF && rounds() > 0 && !knockedOut(); }
    /** Shot out in a raid: dead until the raid is over. */
    private boolean knockedOut() { return level instanceof ServerLevel sl && net.indcomplex.war.War.isOffline(sl, worldPosition); }

    public SentryBE(BlockPos p, BlockState s) { super(Sentry.BE.get(), p, s); }
    public Sentry.Kind type() { return ((SentryBlock) getBlockState().getBlock()).kind; }

    // ------------------------------------------------------------------ owner / friends
    public void setOwner(ServerPlayer p) { owner = p.getUUID(); ownerName = p.getGameProfile().getName(); mode = Sentry.HOSTILE; setChanged(); }
    // 042 milbase: below
    /** Set up by the installers for an owner who may be offline: normal mode (hostile mobs only), turned outward. */
    public void install(UUID who, net.minecraft.core.Direction facing, String linkId) {
        owner = who;
        ownerName = level.getServer().getProfileCache() == null ? "its owner" : level.getServer().getProfileCache().get(who).map(com.mojang.authlib.GameProfile::getName).orElse("its owner");
        mode = Sentry.HOSTILE;
        yaw = prevYaw = aimYaw = curYaw = facing.toYRot();
        setLinkId(linkId);
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }
    public boolean isOwner(Player p) { return p.getUUID().equals(owner) || (p.isCreative() && p.hasPermissions(2)) || net.indcomplex.property.CompanyLand.shared(level, worldPosition, owner, p.getUUID()); }
    public boolean canOpen(Player p) { return isOwner(p) || friends.containsKey(p.getUUID()) || (claim != null && claim.isMember(p.getUUID())); }
    boolean isFriend(Entity p) { return p.getUUID().equals(owner) || (p instanceof Player && net.indcomplex.property.CompanyLand.member(level, worldPosition, p.getUUID())) || friends.containsKey(p.getUUID()) || (claim != null && claim.isMember(p.getUUID())); }

    /** The claim the turret stands on when the owner (or a partner) owns it, else null. */
    Claim claimIfOwn(ServerLevel lv) {
        if (owner == null || lv.dimension() != Level.OVERWORLD) return null;
        Claim c = PropertyData.get(lv.getServer().overworld()).claimAt(worldPosition.getX(), worldPosition.getZ());
        return c != null && c.isMember(owner) ? c : null;
    }
    public boolean onOwnProperty(ServerLevel lv) { return claimIfOwn(lv) != null; }

    public ItemStack itemFor() {
        return switch (type()) { case LIGHT -> new ItemStack(Sentry.LIGHT_ITEM.get()); case HEAVY -> new ItemStack(Sentry.HEAVY_ITEM.get()); case ROBOT -> new ItemStack(Printing.SENTRY_ROBOT.get());
            case RIFLE -> new ItemStack(Sentry.RIFLE_ITEM.get()); case S50 -> new ItemStack(Sentry.S50_ITEM.get()); case CRAM -> new ItemStack(Sentry.CRAM_ITEM.get()); case BOFORS -> new ItemStack(Sentry.BOFORS_ITEM.get()); };
    }

    /** Sneak + right-click by the owner: the turret item and every round in it go to the owner's inventory. */
    public void pickUp(ServerPlayer p) {
        noDrop = true;
        giveBack(p, itemFor());
        for (ItemStack a : ammoStacks()) giveBack(p, a);
        for (int i = 0; i < inv.getSlots(); i++) inv.setStackInSlot(i, ItemStack.EMPTY); store = 0;
        p.displayClientMessage(Component.literal(type().title + " picked up with its ammo."), true);
        level.removeBlock(worldPosition, false);
    }
    private static void giveBack(ServerPlayer p, ItemStack s) { if (!s.isEmpty() && !p.getInventory().add(s)) p.drop(s, false); }

    /** Everything loaded, as items: the slot contents plus the internal store turned back into cans (leftover rounds below one can are lost). */
    public List<ItemStack> ammoStacks() {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < inv.getSlots(); i++) if (!inv.getStackInSlot(i).isEmpty()) out.add(inv.getStackInSlot(i).copy());
        if (type().stores()) { int n = store / type().per; while (n > 0) { int k = Math.min(n, 16); out.add(new ItemStack(type().can(), k)); n -= k; } }
        return out;
    }
    int firstAmmoSlot() { for (int i = 0; i < inv.getSlots(); i++) if (!inv.getStackInSlot(i).isEmpty()) return i; return -1; }
    public int rounds() {
        int n = 0;
        for (int i = 0; i < inv.getSlots(); i++) n += inv.getStackInSlot(i).getCount() * (type().stores() ? type().per : 1);
        return n + store;
    }
    public int maxRange() { return range <= 0 ? type().range : Math.min(range, type().range); }

    /** Off stays off; HOSTILE works anywhere; the other modes need the turret to stand on the owner's own property. */
    public int effectiveMode() { return mode == Sentry.OFF || mode == Sentry.HOSTILE ? mode : (ownProp ? mode : Sentry.HOSTILE); }

    // ------------------------------------------------------------------ menu
    public final ContainerData data = new ContainerData() {
        @Override public int get(int i) {
            return switch (i) { case 0 -> mode; case 1 -> police ? 1 : 0; case 2 -> maxRange(); case 3 -> rounds(); case 4 -> type().ordinal(); case 5 -> ownProp ? 1 : 0;
                case 6 -> mode == Sentry.OFF ? 0 : rounds() == 0 ? 1 : engaged ? 3 : 2; case 8 -> ground ? 1 : 0; default -> type().range; };
        }
        @Override public void set(int i, int v) {}
        @Override public int getCount() { return 9; }
    };
    @Override public Component getDisplayName() { return Component.literal(type().title); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player p) { return new SentryMenu(id, inv, this); }

    public IItemHandler hopperView() {
        return new IItemHandler() {
            @Override public int getSlots() { return inv.getSlots(); }
            @Override public ItemStack getStackInSlot(int s) { return inv.getStackInSlot(s); }
            @Override public ItemStack insertItem(int s, ItemStack st, boolean sim) { return inv.insertItem(s, st, sim); }
            @Override public ItemStack extractItem(int s, int n, boolean sim) { return ItemStack.EMPTY; }       // hoppers feed it, they never drain it
            @Override public int getSlotLimit(int s) { return inv.getSlotLimit(s); }
            @Override public boolean isItemValid(int s, ItemStack st) { return inv.isItemValid(s, st); }
        };
    }

    // ------------------------------------------------------------------ save / sync
    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r);
        if (owner != null) t.putUUID("owner", owner);
        t.putString("ownerName", ownerName); t.putString("link", link); t.putBoolean("ground", ground); t.putInt("store", store); t.putInt("mode", mode); t.putBoolean("police", police); t.putInt("range", range);
        ListTag fl = new ListTag();
        for (var e : friends.entrySet()) { CompoundTag f = new CompoundTag(); f.putUUID("u", e.getKey()); f.putString("n", e.getValue()); fl.add(f); }
        t.put("friends", fl);
        t.put("inv", inv.serializeNBT(r));
    }
    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        owner = t.hasUUID("owner") ? t.getUUID("owner") : null;
        ownerName = t.getString("ownerName"); link = t.getString("link"); ground = t.getBoolean("ground"); store = t.getInt("store"); mode = t.getInt("mode"); police = t.getBoolean("police"); range = t.getInt("range");
        friends.clear();
        for (var f : t.getList("friends", 10)) { CompoundTag c = (CompoundTag) f; friends.put(c.getUUID("u"), c.getString("n")); }
        if (t.contains("inv")) inv.deserializeNBT(r, t.getCompound("inv"));
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider r) {
        CompoundTag t = new CompoundTag();
        t.putFloat("ay", aimYaw); t.putFloat("ap", aimPitch); t.putInt("lf", lastFire); t.putBoolean("na", noAmmo); t.putBoolean("eg", engaged); t.putInt("em", effMode);
        return t;
    }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    /** 0362 sentryaim: a live update must reach the aim. The default sends it to loadAdditional, which knows nothing of it, so the gun never turned. */
    @Override public void onDataPacket(net.minecraft.network.Connection c, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider r) { handleUpdateTag(pkt.getTag(), r); }
    @Override public void handleUpdateTag(CompoundTag t, HolderLookup.Provider r) {
        aimYaw = t.getFloat("ay"); aimPitch = t.getFloat("ap"); noAmmo = t.getBoolean("na"); engaged = t.getBoolean("eg"); effMode = t.getInt("em");
        if (t.getInt("lf") != lastFire) { lastFire = t.getInt("lf"); recoil = 5; }
    }

    public void clientTick() {
        if (recoil > 0) recoil--;
        prevYaw = yaw; prevPitch = pitch;
        float d = ((aimYaw - yaw + 540f) % 360f) - 180f;
        yaw += Mth.clamp(d * 0.3f, -22f, 22f);
        pitch += Mth.clamp((aimPitch - pitch) * 0.3f, -14f, 14f);
    }

    // ------------------------------------------------------------------ server brain
    Vec3 muzzle() { return new Vec3(worldPosition.getX() + 0.5, worldPosition.getY() + type().eye, worldPosition.getZ() + 0.5); }

    void serverTick(ServerLevel lv) {
        if (cooldown > 0) cooldown--;
        if (claimT-- <= 0) { claimT = 40; claim = claimIfOwn(lv); ownProp = claim != null; }
        int eff = knockedOut() ? Sentry.OFF : effectiveMode();
        if (type().stores() && ++feedT >= 10) { feedT = 0; feed(); }
        boolean na = rounds() <= 0;
        if (na != noAmmo || eff != effMode) { noAmmo = na; effMode = eff; dirty = true; }
        Entity tg = null;
        if (eff != Sentry.OFF) {
            tg = target == null ? null : lv.getEntity(target);
            boolean keep = tg != null && tg.isAlive() && valid(tg, eff) && inRange(tg) && los(lv, tg);
            if (!keep && (++scan % 4 == 0 || tg != null)) { tg = find(lv, eff); target = tg == null ? null : tg.getUUID();
                if (tg != null) net.indcomplex.IndComplex.LOG.info("sentry: {} at {} locks {} (mode {})", type().title, worldPosition.toShortString(), tg.getName().getString(), eff); }
            else if (!keep) tg = null;
        } else target = null;
        boolean eng = tg != null;
        if (eng != engaged) { engaged = eng; dirty = true; }
        if (tg == null) {
            if (type() == Sentry.Kind.ROBOT && eff != Sentry.OFF && lv.getGameTime() % 8 == 0) {      // the robot patrols its post: a slow sweep
                aimYaw = (float) (70 * Math.sin(lv.getGameTime() / 45.0)); aimPitch = 0; dirty = true;
            }
            if (dirty) { dirty = false; lv.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2); }
            return;
        }
        Vec3 me = muzzle(), tp = aimPoint(tg), dv = tp.subtract(me);
        float wy = (float) (Math.atan2(-dv.x, dv.z) * 57.2958), wp = (float) -(Math.atan2(dv.y, Math.sqrt(dv.x * dv.x + dv.z * dv.z)) * 57.2958);
        if (Math.abs(((wy - aimYaw + 540f) % 360f) - 180f) > 2.5f || Math.abs(wp - aimPitch) > 2.5f) { aimYaw = wy; aimPitch = wp; dirty = true; }
        float turn = switch (type()) { case HEAVY -> 14f; case S50 -> 12f; case CRAM -> 40f; case BOFORS -> 18f; default -> 24f; };
        curYaw += Mth.clamp(((wy - curYaw + 540f) % 360f) - 180f, -turn, turn); curPitch += Mth.clamp(wp - curPitch, -turn, turn);
        boolean aligned = Math.abs(((wy - curYaw + 540f) % 360f) - 180f) < 5f && Math.abs(wp - curPitch) < 5f;
        if (cooldown <= 0 && aligned && !noAmmo) fire(lv, me, tg, tp, eff);
        if (dirty) { dirty = false; lv.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2); }
    }

    /** Empty cans from the slots into the internal store while there is room. */
    private void feed() {
        for (int i = 0; i < inv.getSlots(); i++) {
            ItemStack st = inv.getStackInSlot(i);
            while (!st.isEmpty() && st.is(type().can()) && store + type().per <= type().store) { inv.extractItem(i, 1, false); store += type().per; st = inv.getStackInSlot(i); setChanged(); }
        }
    }

    private static Vec3 aimPoint(Entity e) { AABB b = e.getBoundingBox(); return new Vec3((b.minX + b.maxX) / 2, b.minY + (b.maxY - b.minY) * 0.62, (b.minZ + b.maxZ) / 2); }
    private boolean inRange(Entity e) { return aimPoint(e).distanceTo(muzzle()) <= maxRange() + 1; }
    private boolean los(ServerLevel lv, Entity e) { return lv.clip(new ClipContext(muzzle(), aimPoint(e), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e)).getType() == HitResult.Type.MISS; }

    static boolean isPolice(Entity e) { return e instanceof PoliceOfficer || e instanceof SecurityGuard && !net.indcomplex.underworld.Gang.is(e) || e instanceof PoliceCar || e instanceof PoliceHeli; }

    /** 0 = not an air target, 1 = hostile air threat (missile, rocket, drone, unmanned gunship), 2 = other aircraft (mode rules apply). */
    private int airKind(Entity e) {
        if (e instanceof net.indcomplex.drones.DroneEntity d) return d.owner != null && (d.owner.equals(owner) || friends.containsKey(d.owner) || net.indcomplex.property.CompanyLand.member(level, worldPosition, d.owner)) ? 0 : 1;
        if (e instanceof net.indcomplex.vehicles.JetMissile || e instanceof net.indcomplex.defense.TacticalMissileEntity || e instanceof net.indcomplex.defense.RpgRocketEntity
                || e instanceof net.indcomplex.defense.OrbitalRocketEntity) return 1;
        if (e instanceof net.indcomplex.law.PoliceHeli) return 2;
        if (e instanceof net.indcomplex.vehicles.VehicleBase v && net.indcomplex.military.Gear.isAircraft(v)) {
            if (v.onGround()) return 0;                                                       // parked aircraft are not contacts
            if (v.getControllingPassenger() instanceof Player p) return isFriend(p) ? 0 : 2;
            return v instanceof net.indcomplex.vehicles.AttackHeli || v instanceof net.indcomplex.vehicles.Fighter ? 1 : 2;     // unmanned gunships are raiders, other empty aircraft are traffic
        }
        return 0;
    }
    private static boolean isMissile(Entity e) { return !(e instanceof net.minecraft.world.entity.LivingEntity) && !(e instanceof net.indcomplex.vehicles.VehicleBase) && !(e instanceof net.indcomplex.drones.DroneEntity); }

    private boolean airValid(Entity e, int eff, int ak) {
        if (!type().aa()) return false;
        if (ak == 1) return true;
        if (e instanceof net.indcomplex.law.PoliceHeli) return police && eff != Sentry.HOSTILE;
        if (eff == Sentry.EVERYONE) return true;
        return eff == Sentry.TRESPASS && claim != null && claim.contains(e.getBlockX(), e.getBlockZ());
    }

    /** The targeting rules in one place. */
    boolean valid(Entity e, int eff) {
        if (!e.isAlive() || e.isSpectator()) return false;
        if (e instanceof ServerPlayer gp && level instanceof ServerLevel gl && net.indcomplex.fort.FortGate.guest(net.indcomplex.fort.FortData.get(gl).guests
                .get(claim != null && claim.owner != null ? claim.owner : owner), gp.getGameProfile().getName())) return false;
        int ak = airKind(e);
        if (e.getTags().contains("indc_raider")) return ak != 0 ? type().aa() : type() != Sentry.Kind.CRAM || ground;
        if (ak != 0) return airValid(e, eff, ak);
        if (type() == Sentry.Kind.CRAM && !ground) return false;                              // CRAM: ground targets only if set
        if (e instanceof ServerPlayer p) {
            if (eff == Sentry.HOSTILE || p.isCreative() || isFriend(p)) return false;
            return eff == Sentry.EVERYONE || (claim != null && claim.contains(p.getBlockX(), p.getBlockZ()));
        }
        // gang guards and insurgents on the owner's land are attackers, like hostile mobs
        if ((e instanceof net.indcomplex.crime.Insurgent || e instanceof SecurityGuard && net.indcomplex.underworld.Gang.is(e))
                && claim != null && claim.contains(e.getBlockX(), e.getBlockZ())) return true;
        if (isPolice(e)) {
            if (!police || eff == Sentry.HOSTILE) return false;
            if (e instanceof SecurityGuard g && g.getOwnerId() != null && (g.getOwnerId().equals(owner) || friends.containsKey(g.getOwnerId()))) return false;
            return eff == Sentry.EVERYONE || (claim != null && claim.contains(e.getBlockX(), e.getBlockZ()));
        }
        if (e instanceof Enemy && e instanceof net.minecraft.world.entity.LivingEntity) return true;     // hostile mobs: every active mode
        if (eff == Sentry.EVERYONE && e instanceof Mob m) {
            if (m instanceof OwnableEntity oe && oe.getOwnerUUID() != null) return false;                 // pets are never targets
            return !(m instanceof AbstractHorse h && h.isTamed());
        }
        return false;
    }

    private Entity find(ServerLevel lv, int eff) {
        Vec3 me = muzzle(); double r = maxRange();
        List<Entity> list = lv.getEntities((Entity) null, new AABB(me, me).inflate(r), e -> valid(e, eff));
        Entity best = null; double bd = 1e18;
        for (Entity e : list) {
            double d = aimPoint(e).distanceTo(me);
            double score = d - (type().aa() && airKind(e) != 0 ? 1000 : 0);                    // air threats come first for the AA kinds
            if (d <= r && score < bd && los(lv, e)) { bd = score; best = e; }
        }
        return best;
    }

    /** One round out of the magazine; returns the damage multiplier, 0 = empty. */
    private float takeRound() {
        if (type().stores()) { if (store <= 0) feed(); if (store <= 0) return 0; store--; return 1f; }
        int slot = firstAmmoSlot(); if (slot < 0) return 0;
        float mul = type().ammoMul(inv.getStackInSlot(slot));
        inv.extractItem(slot, 1, false);                                                       // one real ammo item per shot
        return mul;
    }

    private void fire(ServerLevel lv, Vec3 me, Entity tg, Vec3 tp, int eff) {
        cooldown = type().delay; lastFire++; dirty = true;
        for (int i = 0; i < type().shots; i++) {
            float mul = takeRound();
            if (mul <= 0) break;
            shoot(lv, me, tg, tp, eff, mul, i == 0);
        }
        if (type().stores() && lastFire % 20 == 0) setChanged();
    }

    private void shoot(ServerLevel lv, Vec3 me, Entity tg, Vec3 tp, int eff, float mul, boolean first) {
        Sentry.Kind k = type();
        Random rnd = new Random(lv.random.nextLong());
        double sp = switch (k) { case HEAVY -> 0.008; case S50 -> 0.002; case RIFLE -> 0.012; case CRAM -> 0.03; case BOFORS -> 0.004; default -> 0.014; };
        Vec3 dir = tp.subtract(me).normalize().add(rnd.nextGaussian() * sp, rnd.nextGaussian() * sp, rnd.nextGaussian() * sp).normalize();
        double rng = maxRange() + 2;
        Vec3 end = me.add(dir.scale(rng));
        var bh = lv.clip(new ClipContext(me, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, tg));
        Vec3 stop = bh.getType() == HitResult.Type.MISS ? end : bh.getLocation();
        // first thing along the ray that is a legal target (friends, pets and civilians the mode doesn't cover let the round pass)
        Entity hit = null; Vec3 hp = null; double hd = 1e18;
        for (Entity e : lv.getEntities((Entity) null, new AABB(me, stop).inflate(1.0), x -> x.isAlive() && !x.isSpectator() && (x == tg || valid(x, eff)))) {
            var c = e.getBoundingBox().inflate(0.1).clip(me, stop);
            if (c.isPresent()) { double d = me.distanceToSqr(c.get()); if (d < hd) { hd = d; hit = e; hp = c.get(); } }
            else if (e == tg && k.aa() && e.getBoundingBox().inflate(1.2).clip(me, stop).isPresent()) { hd = me.distanceToSqr(e.position()); hit = e; hp = e.position().add(0, e.getBbHeight() / 2, 0); }   // fast aircraft: near miss counts for flak/CRAM
        }
        Vec3 tracerEnd = stop;
        ServerPlayer shooter = owner == null ? null : lv.getServer().getPlayerList().getPlayer(owner);   // kills and crimes count for the owner when they are online
        if (hit != null) {
            tracerEnd = hp;
            double dist = Math.sqrt(hd);
            float dmg = k.damage * mul * (float) (1 - 0.35 * Mth.clamp(dist / rng, 0, 1));
            damage(lv, hit, dmg, shooter, eff);
            if (k == Sentry.Kind.BOFORS) flak(lv, hp, shooter, eff, hit);
        } else if (k == Sentry.Kind.BOFORS && tg != null && me.distanceTo(tp) <= maxRange()) {
            tracerEnd = tp; flak(lv, tp, shooter, eff, null);                                  // proximity burst at the contact
        } else if (bh.getType() == HitResult.Type.BLOCK) {
            Vec3 l = bh.getLocation();
            lv.sendParticles(ParticleTypes.SMOKE, l.x, l.y, l.z, 2, 0.05, 0.05, 0.05, 0.0);
            lv.sendParticles(ParticleTypes.CRIT, l.x, l.y, l.z, 2, 0.05, 0.05, 0.05, 0.1);
        }
        if (!first) return;
        Vec3 mz = me.add(dir.scale(1.0));
        lv.sendParticles(ParticleTypes.FLAME, mz.x, mz.y, mz.z, k == Sentry.Kind.CRAM ? 4 : 2, 0.04, 0.04, 0.04, 0.01);
        lv.sendParticles(ParticleTypes.SMOKE, mz.x, mz.y, mz.z, 1, 0.04, 0.04, 0.04, 0.0);
        boolean cram = k == Sentry.Kind.CRAM;
        DustParticleOptions dust = new DustParticleOptions(cram ? new Vector3f(1f, 0.45f, 0.1f) : k == Sentry.Kind.BOFORS ? new Vector3f(1f, 0.8f, 0.3f) : new Vector3f(1f, 0.92f, 0.55f), cram ? 0.7f : k == Sentry.Kind.S50 ? 0.55f : 0.4f);
        double len = mz.distanceTo(tracerEnd);
        for (double d = 0; d < len; d += cram ? 2.5 : 1.8) { Vec3 q = mz.add(dir.scale(d)); lv.sendParticles(dust, q.x, q.y, q.z, 1, 0, 0, 0, 0); }
        if (cram && lastFire % 2 != 0) return;
        float vol = switch (k) { case HEAVY -> 1.6f; case S50 -> 2.2f; case BOFORS -> 2.4f; case CRAM -> 1.4f; case RIFLE -> 1.3f; default -> 1.1f; };
        float pit = switch (k) { case HEAVY -> 0.7f; case S50 -> 0.5f; case BOFORS -> 0.45f; case CRAM -> 1.7f; case RIFLE -> 0.95f; default -> 1.0f; };
        lv.playSound(null, worldPosition, k == Sentry.Kind.LIGHT || k == Sentry.Kind.ROBOT ? ModSounds.GUN_PISTOL.get() : ModSounds.GUN_RIFLE.get(), SoundSource.BLOCKS, vol, pit);
    }

    /** Damage one thing: missiles and rockets are shot out of the sky (no block damage), everything else takes a bullet. */
    private void damage(ServerLevel lv, Entity hit, float dmg, ServerPlayer shooter, int eff) {
        if (isMissile(hit)) {
            lv.sendParticles(ParticleTypes.EXPLOSION, hit.getX(), hit.getY(), hit.getZ(), 1, 0.2, 0.2, 0.2, 0);
            lv.sendParticles(ParticleTypes.FLAME, hit.getX(), hit.getY(), hit.getZ(), 10, 0.3, 0.3, 0.3, 0.05);
            lv.playSound(null, hit.blockPosition(), net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 0.9f, 1.5f);
            net.indcomplex.IndComplex.LOG.info("sentry: {} shot down {}", type().title, hit.getName().getString());
            hit.discard();
            return;
        }
        DamageSource src = DamageTypes.bullet(lv, shooter, null);
        if (type().aa() && lastFire % 10 == 0 && hit instanceof net.indcomplex.vehicles.VehicleBase vb)
            net.indcomplex.IndComplex.LOG.info("sentry: {} hits {} for {} (hp {})", type().title, vb.getName().getString(), dmg, (int) vb.health());
        boolean guard = hit instanceof ServerPlayer && claim != null && claim.contains(hit.getBlockX(), hit.getBlockZ());
        hit.invulnerableTime = 0;
        if (guard) Sentry.guardShot(true);
        try { hit.hurt(src, dmg); } finally { if (guard) Sentry.guardShot(false); }
        Vec3 c = hit.position().add(0, hit.getBbHeight() * 0.5, 0);
        lv.sendParticles(ParticleTypes.DAMAGE_INDICATOR, c.x, c.y, c.z, 2, 0.12, 0.12, 0.12, 0.15);
        if (shooter != null) {                                                               // shooting police or civilians = the owner's crime
            if (isPolice(hit)) Wanted.raise(shooter, 3, 0);
            else if (hit instanceof net.minecraft.world.entity.npc.AbstractVillager) Wanted.raise(shooter, 2, 0);
        }
    }

    private void flak(ServerLevel lv, Vec3 at, ServerPlayer shooter, int eff, Entity already) {
        lv.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0);
        lv.sendParticles(ParticleTypes.FLASH, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        lv.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 8, 0.6, 0.6, 0.6, 0.02);
        lv.playSound(null, BlockPos.containing(at), net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.0f, 1.2f);
        for (Entity e : lv.getEntities((Entity) null, new AABB(at, at).inflate(4.0), x -> x != already && x.isAlive() && !x.isSpectator() && valid(x, eff))) {
            double d = e.getBoundingBox().getCenter().distanceTo(at);
            if (d > 4.0) continue;
            damage(lv, e, (float) (type().damage * 0.7 * (1 - d / 4.5)), shooter, eff);
        }
    }

    // ------------------------------------------------------------------ owner commands (from the GUI)
    void command(ServerPlayer p, int action, int arg, String text) {
        if (!isOwner(p)) { p.displayClientMessage(Component.literal("Only the owner can change the settings."), true); return; }
        switch (action) {
            case 0 -> mode = Mth.clamp(arg, 0, 3);
            case 1 -> police = !police;
            case 2 -> range = Mth.clamp(maxRange() + arg, 8, type().range);
            case 3 -> {
                if (friends.size() >= 6) { p.displayClientMessage(Component.literal("Friends list is full (6)."), true); break; }
                ServerPlayer f = p.getServer().getPlayerList().getPlayerByName(text.trim());
                if (f == null) p.displayClientMessage(Component.literal("No player named '" + text.trim() + "' is online."), true);
                else if (f.getUUID().equals(owner)) p.displayClientMessage(Component.literal("You are the owner already."), true);
                else friends.put(f.getUUID(), f.getGameProfile().getName());
            }
            case 5 -> ground = !ground;
            case 4 -> { List<UUID> ids = new ArrayList<>(friends.keySet()); if (arg >= 0 && arg < ids.size()) friends.remove(ids.get(arg)); }
            default -> {}
        }
        setChanged(); target = null;
    }
}
