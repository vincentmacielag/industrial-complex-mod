package net.indcomplex.bigrides;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** The wreck you see on the sea bed. Scenery only: never saved, nothing to hit. */
public class WreckEntity extends Entity {
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(WreckEntity.class, EntityDataSerializers.INT);
    int spot;

    public WreckEntity(EntityType<?> t, Level l) { super(t, l); noPhysics = true; }

    public int kind() { return entityData.get(KIND); }
    void setKind(int k) { entityData.set(KIND, k); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(KIND, 0); }
    @Override protected void readAdditionalSaveData(CompoundTag t) {}
    @Override protected void addAdditionalSaveData(CompoundTag t) {}
    @Override public boolean shouldBeSaved() { return false; }
}
