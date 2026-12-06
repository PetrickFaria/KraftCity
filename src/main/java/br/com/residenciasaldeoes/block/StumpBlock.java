package br.com.residenciasaldeoes.block;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.Material;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.ForgeEventFactory;

public final class StumpBlock extends Block {
    public static final BooleanProperty TABLE=BooleanProperty.create("table");
    private static final VoxelShape STUMP=Block.box(6,0,6,10,8,10);
    private static final VoxelShape TABLE_SHAPE=Shapes.or(STUMP,Block.box(0,8,0,16,16,16));
    private final Block slab;

    private StumpBlock(Block slab,boolean flammable) {
        super(BlockBehaviour.Properties.of(flammable?Material.WOOD:Material.NETHER_WOOD)
                .strength(2).sound(SoundType.WOOD));
        this.slab=slab;
        registerDefaultState(stateDefinition.any().setValue(TABLE,false));
    }

    public static void registerVariants() {
        register("oak",Blocks.OAK_SLAB,true);
        register("spruce",Blocks.SPRUCE_SLAB,true);
        register("birch",Blocks.BIRCH_SLAB,true);
        register("jungle",Blocks.JUNGLE_SLAB,true);
        register("acacia",Blocks.ACACIA_SLAB,true);
        register("dark_oak",Blocks.DARK_OAK_SLAB,true);
        register("mangrove",Blocks.MANGROVE_SLAB,true);
        register("crimson",Blocks.CRIMSON_SLAB,false);
        register("warped",Blocks.WARPED_SLAB,false);
    }

    private static void register(String wood,Block slab,boolean flammable) {
        var name=wood+"_stump";
        var block=ResidenciasDosAldeoes.BLOCKS.register(name,()->new StumpBlock(slab,flammable));
        ResidenciasDosAldeoes.ITEMS.register(name,()->new BlockItem(block.get(),
                new Item.Properties().tab(CreativeModeTab.TAB_DECORATIONS)));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(TABLE);
    }

    @Override
    public VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) {
        return isTable(state)?TABLE_SHAPE:STUMP;
    }

    public static boolean isTable(BlockState state) {
        return state.getBlock() instanceof StumpBlock&&state.getValue(TABLE);
    }

    @Override
    public InteractionResult use(BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit) {
        var stack=player.getItemInHand(hand);
        if(isTable(state)||hit.getDirection()!=Direction.UP||!stack.is(slab.asItem())||!player.mayBuild()
                ||!level.mayInteract(player,pos)||!player.mayUseItemAt(pos,Direction.UP,stack))return InteractionResult.PASS;
        var next=state.setValue(TABLE,true);
        if(!level.isUnobstructed(next,pos,CollisionContext.of(player)))return InteractionResult.FAIL;
        if(!level.isClientSide){
            var snapshot=BlockSnapshot.create(level.dimension(),level,pos);
            if(!level.setBlock(pos,next,Block.UPDATE_ALL))return InteractionResult.FAIL;
            if(ForgeEventFactory.onBlockPlace(player,snapshot,Direction.UP)){
                snapshot.restore(true,false);
                return InteractionResult.FAIL;
            }
            if(!player.getAbilities().instabuild)stack.shrink(1);
            var sound=slab.defaultBlockState().getSoundType(level,pos,player);
            level.playSound(null,pos,sound.getPlaceSound(),SoundSource.BLOCKS,(sound.getVolume()+1)/2,sound.getPitch()*.8F);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
