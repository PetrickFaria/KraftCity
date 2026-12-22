package br.com.residenciasaldeoes.block;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;

public final class EmeraldChestBodyBlock extends Block {
    public static final net.minecraft.world.level.block.state.properties.BooleanProperty LID = net.minecraft.world.level.block.state.properties.BooleanProperty.create("lid");
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    public EmeraldChestBodyBlock(net.minecraft.resources.ResourceKey<Block> id) {
        super(BlockBehaviour.Properties.of().setId(id).mapColor(MapColor.STONE).strength(-1.0F, 3600000.0F)
                .sound(BlockSoundSets.STONE).noOcclusion().noCollision());
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LID,false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, net.minecraft.world.level.block.state.BlockState> builder) {
        builder.add(FACING,LID);
    }
}
