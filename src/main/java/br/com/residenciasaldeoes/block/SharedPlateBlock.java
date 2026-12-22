package br.com.residenciasaldeoes.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;

public final class SharedPlateBlock extends Block {
    public static final int PORTIONS = 7;
    public static final IntegerProperty BITES = IntegerProperty.create("bites", 0, PORTIONS - 1);
    private static final VoxelShape SHAPE = box(1, 0, 1, 15, 6, 15);

    public SharedPlateBlock(net.minecraft.resources.ResourceKey<Block> id) {
        super(BlockBehaviour.Properties.of().setId(id).mapColor(MapColor.NONE).strength(0.5F).sound(BlockSoundSets.METAL).noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(BITES, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BITES);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    @Override
    public BlockState updateShape(BlockState state, LevelReader level, net.minecraft.world.level.ScheduledTickAccess ticks,
                                  BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighbor,
                                  net.minecraft.util.RandomSource random) {
        return direction == Direction.DOWN && !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState() : state;
    }

    @Override
    public InteractionResult useItemOn(net.minecraft.world.item.ItemStack used, BlockState state, Level level, BlockPos pos,
                                       Player player, InteractionHand hand, BlockHitResult hit) {
        if (!player.canEat(false)) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!takePortion(level, pos)) return InteractionResult.PASS;
        player.getFoodData().eat(4, 0.3F);
        level.playSound(null, pos, SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 0.8F, 1.0F);
        level.gameEvent(player, GameEvent.EAT, pos);
        return InteractionResult.CONSUME;
    }

    /** Re-reads the current block so concurrent consumers share one serving count. */
    public static boolean takePortion(Level level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof SharedPlateBlock)) return false;
        int next = state.getValue(BITES) + 1;
        return next == PORTIONS ? level.removeBlock(pos, false) : level.setBlock(pos, state.setValue(BITES, next), UPDATE_ALL);
    }
}
