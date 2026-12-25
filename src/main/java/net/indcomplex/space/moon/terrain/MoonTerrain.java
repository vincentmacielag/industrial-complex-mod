package net.indcomplex.space.moon.terrain;

import com.mojang.serialization.MapCodec;
import net.indcomplex.core.Reg;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The Moon's two kinds of ground (they give nothing when dug) and its generator. */
public final class MoonTerrain {
    private MoonTerrain() {}

    public static DeferredBlock<Block> REGOLITH, ROCK;

    public static void init(IEventBus modBus) {
        REGOLITH = Reg.BLOCKS.register("moon_regolith", () -> new Block(BlockBehaviour.Properties.of().strength(0.6f).sound(SoundType.GRAVEL).noLootTable()));
        ROCK = Reg.BLOCKS.register("moon_rock", () -> new Block(BlockBehaviour.Properties.of().strength(1.5f, 6.0f).sound(SoundType.STONE).noLootTable()));
        DeferredRegister<MapCodec<? extends ChunkGenerator>> gen = DeferredRegister.create(Registries.CHUNK_GENERATOR, Reg.MODID);
        gen.register("moon", () -> MoonChunkGenerator.CODEC);
        gen.register(modBus);
    }
}
