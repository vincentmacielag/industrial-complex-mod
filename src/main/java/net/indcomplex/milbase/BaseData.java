/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.milbase;

import net.indcomplex.campus.Account;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Saved: who holds which post, what was installed on which spot, and the security contracts. Both spot maps are keyed by {@link BaseSpot#key}. */
public final class BaseData extends SavedData {
    public static final class Post {
        public UUID staff, owner;
        public SpotKind kind = SpotKind.GUARD;
        public BlockPos at = BlockPos.ZERO;
        public Direction facing = Direction.SOUTH;
        public boolean raised;
        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("staff", staff); t.putUUID("owner", owner); t.putString("kind", kind.name()); t.putLong("at", at.asLong()); t.putInt("face", facing.get3DDataValue()); t.putBoolean("raised", raised);
            return t;
        }
        static Post load(CompoundTag t) {
            Post p = new Post();
            p.staff = t.getUUID("staff"); p.owner = t.getUUID("owner"); p.at = BlockPos.of(t.getLong("at")); p.facing = Direction.from3DDataValue(t.getInt("face")); p.raised = t.getBoolean("raised");
            for (SpotKind k : SpotKind.values()) if (k.name().equals(t.getString("kind"))) p.kind = k;
            return p;
        }
    }
    /** A bought weapon. WAITING = paid, not placed yet (its price can go back to account); STANDING = placed once, the thing in the world is the truth from then on. */
    public static final class Mount {
        public enum State { WAITING, STANDING }
        public UUID owner;
        public Account account;
        public Weapon weapon = Weapon.NONE;
        public BlockPos at = BlockPos.ZERO;
        public Direction facing = Direction.SOUTH;
        /** paid for weapon with fee, and for the first load (0 = without) */
        public long paid, paidLoad;
        public State state = State.WAITING;
        /** why it still waits, in plain words */
        public String why = "";
        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("owner", owner); t.put("account", account.save()); t.putString("weapon", weapon.name()); t.putLong("at", at.asLong()); t.putInt("face", facing.get3DDataValue());
            t.putLong("paid", paid); t.putLong("load", paidLoad); t.putString("state", state.name()); t.putString("why", why);
            return t;
        }
        static Mount load(CompoundTag t) {
            Mount m = new Mount();
            m.owner = t.getUUID("owner"); m.account = Account.load(t.getCompound("account")); m.at = BlockPos.of(t.getLong("at")); m.facing = Direction.from3DDataValue(t.getInt("face"));
            Weapon w = Weapon.of(t.getString("weapon")); m.weapon = w == null ? Weapon.NONE : w;
            m.paid = t.getLong("paid"); m.paidLoad = t.getLong("load"); m.why = t.getString("why");
            m.state = t.getString("state").equals("STANDING") ? State.STANDING : State.WAITING;
            return m;
        }
    }

    public final Map<String, Post> posts = new LinkedHashMap<>();
    public final Map<String, Mount> mounts = new LinkedHashMap<>();
    /** company id -> its security contracts; the layout belongs to {@link MilCompany} */
    public final Map<String, CompoundTag> contracts = new LinkedHashMap<>();

    public static BaseData get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(BaseData::new, BaseData::load), "indcomplex_milbase");
    }
    /** The spot this person holds, or null. */
    public String postOf(UUID staff) { for (var e : posts.entrySet()) if (e.getValue().staff.equals(staff)) return e.getKey(); return null; }

    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider reg) {
        ListTag p = new ListTag(), m = new ListTag();
        posts.forEach((k, v) -> { CompoundTag c = v.save(); c.putString("key", k); p.add(c); });
        mounts.forEach((k, v) -> { CompoundTag c = v.save(); c.putString("key", k); m.add(c); });
        CompoundTag k = new CompoundTag();
        contracts.forEach(k::put);
        t.put("posts", p); t.put("mounts", m); t.put("contracts", k);
        return t;
    }
    static BaseData load(CompoundTag t, HolderLookup.Provider reg) {
        BaseData d = new BaseData();
        for (Tag x : t.getList("posts", Tag.TAG_COMPOUND)) d.posts.put(((CompoundTag) x).getString("key"), Post.load((CompoundTag) x));
        for (Tag x : t.getList("mounts", Tag.TAG_COMPOUND)) d.mounts.put(((CompoundTag) x).getString("key"), Mount.load((CompoundTag) x));
        CompoundTag k = t.getCompound("contracts");
        for (String id : k.getAllKeys()) d.contracts.put(id, k.getCompound(id));
        return d;
    }
}
