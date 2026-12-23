package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.LumberjackPlantings;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(TreeGrower.class)
abstract class LumberjackTreeGrowthMixin {
    @Redirect(method = "growTree", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/level/levelgen/feature/ConfiguredFeature;place(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/util/RandomSource;Lnet/minecraft/core/BlockPos;)Z"))
    private boolean kraftcity$recordLargeTree(ConfiguredFeature<?, ?> feature, WorldGenLevel world, ChunkGenerator generator,
                                              RandomSource random, BlockPos corner, ServerLevel level,
                                              ChunkGenerator originalGenerator, BlockPos originalPos, BlockState state, RandomSource originalRandom) {
        if (!feature.place(world, generator, random, corner)) return false;
        LumberjackPlantings.grew(level, state, List.of(corner, corner.east(), corner.south(), corner.south().east()));
        return true;
    }

    @Redirect(method = "growTree", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/world/level/levelgen/feature/ConfiguredFeature;place(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/util/RandomSource;Lnet/minecraft/core/BlockPos;)Z"))
    private boolean kraftcity$recordSingleTree(ConfiguredFeature<?, ?> feature, WorldGenLevel world, ChunkGenerator generator,
                                               RandomSource random, BlockPos pos, ServerLevel level,
                                               ChunkGenerator originalGenerator, BlockPos originalPos, BlockState state, RandomSource originalRandom) {
        if (!feature.place(world, generator, random, pos)) return false;
        LumberjackPlantings.grew(level, state, List.of(pos));
        return true;
    }
}
