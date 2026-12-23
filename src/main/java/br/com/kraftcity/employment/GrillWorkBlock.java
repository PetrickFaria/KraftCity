package br.com.kraftcity.employment;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class GrillWorkBlock extends WorkBlock {
    private static final com.mojang.serialization.MapCodec<GrillWorkBlock> CODEC =
            simpleCodec(GrillWorkBlock::new);

    GrillWorkBlock(net.minecraft.resources.ResourceKey<Block> id) {
        this(workProperties(id));
    }

    private GrillWorkBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties properties) {
        super(properties, Profession.Sector.COMMERCIAL, Profession.GRILL_COOK);
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
    }

    @Override protected com.mojang.serialization.MapCodec<? extends GrillWorkBlock> codec() {
        return CODEC;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BlockStateProperties.LIT);
    }

    public static void showProduction(ServerLevel level, BlockPos position) {
        var state=level.getBlockState(position);
        if (!(state.getBlock() instanceof GrillWorkBlock)) return;
        if (!state.getValue(BlockStateProperties.LIT)) {
            level.setBlock(position,state.setValue(BlockStateProperties.LIT,true),Block.UPDATE_CLIENTS);
        }
        if(level.getBlockEntity(position) instanceof WorkBlockEntity post&&post.station()!=null) {
            post.station().commerce.putLong("smoker_last_active",level.getGameTime());
        }
        level.scheduleTick(position,state.getBlock(),20);
    }

    @Override public void tick(BlockState state, ServerLevel level, BlockPos position, RandomSource random) {
        if(!state.getValue(BlockStateProperties.LIT))return;
        if(level.getBlockEntity(position) instanceof WorkBlockEntity post&&post.station()!=null){
            var station=post.station();
            long age=level.getGameTime()-station.commerce.getLongOr("smoker_last_active", 0L);
            if(station.worker!=null&&station.commerce.contains("smoker_last_active")&&age>=0&&age<20){
                level.scheduleTick(position,this,20);
                return;
            }
        }
        level.setBlock(position,state.setValue(BlockStateProperties.LIT,false),Block.UPDATE_CLIENTS);
    }
}
