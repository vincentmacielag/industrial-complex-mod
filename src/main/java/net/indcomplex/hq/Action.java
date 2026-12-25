package net.indcomplex.hq;

import net.minecraft.nbt.CompoundTag;

public record Action(String id, String label, CompoundTag args, boolean confirm) {
    public static Action of(String id, String label) { return new Action(id, label, new CompoundTag(), false); }
    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putString("id", id); t.putString("label", label); t.put("args", args); t.putBoolean("confirm", confirm);
        return t;
    }
    public static Action fromTag(CompoundTag t) { return new Action(t.getString("id"), t.getString("label"), t.getCompound("args"), t.getBoolean("confirm")); }
}
