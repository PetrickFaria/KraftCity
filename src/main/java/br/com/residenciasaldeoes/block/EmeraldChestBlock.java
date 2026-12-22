package br.com.residenciasaldeoes.block;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.properties.ChestType;

/** Single-tile animated chest with the vanilla player-facing chest menu. */
public final class EmeraldChestBlock extends ChestBlock {
    public EmeraldChestBlock(net.minecraft.resources.ResourceKey<net.minecraft.world.level.block.Block> id) {
        super(() -> (BlockEntityType<? extends net.minecraft.world.level.block.entity.ChestBlockEntity>)
                        (BlockEntityType<?>) ResidenciasDosAldeoes.EMERALD_CHEST_BE.get(),
                net.minecraft.sounds.SoundEvents.CHEST_OPEN, net.minecraft.sounds.SoundEvents.CHEST_CLOSE,
                BlockBehaviour.Properties.ofFullCopy(Blocks.CHEST).setId(id).strength(2.5F));
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new EmeraldChestBlockEntity(pos, state);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        return state == null ? null : state.setValue(TYPE, ChestType.SINGLE);
    }

    @Override public BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                            Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        BlockState updated = super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random);
        return updated.hasProperty(TYPE) ? updated.setValue(TYPE, ChestType.SINGLE) : updated;
    }
}
