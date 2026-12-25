package net.indcomplex.law;

import net.indcomplex.core.Reg;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class LawSounds {
    private LawSounds() {}
    public static final DeferredHolder<SoundEvent, SoundEvent>
            SIREN = Reg.sound("law_siren"), YELP = Reg.sound("law_yelp"), HELI = Reg.sound("law_heli_loop"), ENGINE = Reg.sound("law_engine_loop"),
            TASER = Reg.sound("law_taser"), CELL_DOOR = Reg.sound("law_cell_door"), BUSTED = Reg.sound("law_busted"),
            PICK = Reg.sound("law_pick"), PICK_OPEN = Reg.sound("law_pick_open"), RADIO = Reg.sound("law_radio");
    public static void init() {}
}
