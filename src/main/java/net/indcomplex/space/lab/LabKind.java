/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.lab;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The moon lab machines. Order is not saved anywhere; the block id is. */
public enum LabKind {
    ANALYSER("sample_analyser", "Sample Analyser", 20, "Lunar samples and blank Data Cartridges in, Moon Data out. Loose rock and dust give less and less in one day; cores and meteorite always count."),
    EXTRACTOR("oxygen_extractor", "Regolith Oxygen Extractor", 32, "Bakes Moon dust into Liquid Oxygen. Standing on Moon ground it digs its own; elsewhere give it Moon Soil Samples."),
    DRILL("core_drill_rig", "Core Drill Rig", 32, "Core Tubes in, cores out: basalt on the dark plains, ice in the polar shade, plain rock in the highlands. Each patch gives a few, then move it."),
    SEISMO("seismometer_station", "Seismometer Station", 14, "Listens for moonquakes: a Data Cartridge in, Moon Data out. Keep stations 48 blocks apart."),
    SCOPE("survey_telescope", "Survey Telescope", 32, "Watches the sky: a Data Cartridge in, Moon Data out. Needs open sky; keep telescopes 24 blocks apart."),
    PRINTER("regolith_printer", "Regolith Printer", 28, "Prints building blocks from Moon dust and a little water."),
    ELECTRO("ice_electrolyser", "Ice Electrolyser", 22, "Melts Lunar Ice into water and oxygen. With coal it makes rocket methane instead of water."),
    FREEZER("cryo_freezer", "Cryo Sample Freezer", 18, "Holds 27 stacks of samples. A Sample Analyser within 8 blocks feeds itself from it, and frozen ice cores give 1 Moon Data more."),
    MAST("solar_mast", "Solar Mast", 32, "Powers every lab machine within 16 blocks while it sees the sun.");

    public final String id, title, about;
    final VoxelShape shape;
    LabKind(String id, String title, int high, String about) {
        this.id = id;
        this.title = title;
        this.about = about;
        shape = Block.box(1, 0, 1, 15, high, 15);
    }
    public boolean tall() { return shape.max(net.minecraft.core.Direction.Axis.Y) > 1.3; }
    /** works through runs (the other two only stand there) */
    public boolean runs() { return this != FREEZER && this != MAST; }
}
