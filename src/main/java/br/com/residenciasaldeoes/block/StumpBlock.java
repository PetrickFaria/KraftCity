package br.com.residenciasaldeoes.block;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

public final class StumpBlock extends Block {
    public static final BooleanProperty TABLE=BooleanProperty.create("table");
    private static final EnumProperty<Top> TOP=EnumProperty.create("top",Top.class);
    private static final VoxelShape STUMP=Block.box(6,0,6,10,8,10);
    private static final VoxelShape TABLE_SHAPE=Shapes.or(STUMP,Block.box(0,8,0,16,16,16));
    private final Block slab;

    private StumpBlock(net.minecraft.resources.ResourceKey<Block> id, Block slab, boolean flammable) {
        super(BlockBehaviour.Properties.of().setId(id).mapColor(flammable ? MapColor.WOOD : slab.defaultMapColor())
                .strength(2).sound(SoundType.WOOD));
        this.slab=slab;
        registerDefaultState(stateDefinition.any().setValue(TABLE,false).setValue(TOP,Top.MATCHING));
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
        var block=ResidenciasDosAldeoes.BLOCKS.register(name,()->new StumpBlock(br.com.kraftcity.core.RegistryKeys.key(ResidenciasDosAldeoes.BLOCKS, name), slab, flammable));
        ResidenciasDosAldeoes.ITEMS.register(name,()->new BlockItem(block.get(),
                new Item.Properties().setId(br.com.kraftcity.core.RegistryKeys.key(ResidenciasDosAldeoes.ITEMS, name)).useBlockDescriptionPrefix()));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(TABLE,TOP);
    }

    @Override
    public VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) {
        return isTable(state)?TABLE_SHAPE:STUMP;
    }

    public static boolean isTable(BlockState state) {
        return state.getBlock() instanceof StumpBlock&&state.getValue(TABLE);
    }

    @Override
    public InteractionResult useItemOn(net.minecraft.world.item.ItemStack used, BlockState state, Level level, BlockPos pos,
                                       Player player, InteractionHand hand, BlockHitResult hit) {
        var stack=player.getItemInHand(hand);
        if(hit.getDirection()!=Direction.UP||!player.mayBuild()
                ||!level.mayInteract(player,pos)||!player.mayUseItemAt(pos,Direction.UP,stack))return InteractionResult.PASS;
        if(isTable(state)){
            if(hand!=InteractionHand.MAIN_HAND||!player.isShiftKeyDown()||!stack.isEmpty()||!level.isEmptyBlock(pos.above()))
                return InteractionResult.PASS;
            if(!level.isClientSide()){
                var top=state.getValue(TOP);
                if(!update(level,pos,player,state.setValue(TABLE,false).setValue(TOP,Top.MATCHING)))return InteractionResult.FAIL;
                if(!player.getAbilities().instabuild)net.neoforged.neoforge.items.ItemHandlerHelper.giveItemToPlayer(
                        player,new ItemStack(top==Top.MATCHING?slab:top.block));
            }
            return (level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.SUCCESS_SERVER);
        }
        var top=Top.of(stack);
        if(top==null)return InteractionResult.PASS;
        var next=state.setValue(TABLE,true).setValue(TOP,top.block==slab?Top.MATCHING:top);
        if(!level.isUnobstructed(next,pos,CollisionContext.of(player)))return InteractionResult.FAIL;
        if(!level.isClientSide()){
            if(!update(level,pos,player,next))return InteractionResult.FAIL;
            if(!player.getAbilities().instabuild)stack.shrink(1);
            var sound=top.block.defaultBlockState().getSoundType(level,pos,player);
            level.playSound(null,pos,sound.getPlaceSound(),SoundSource.BLOCKS,
                    (sound.getVolume()+1)/2,sound.getPitch()*.8F);
        }
        return (level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.SUCCESS_SERVER);
    }

    private static boolean update(Level level,BlockPos pos,Player player,BlockState next){
        var snapshot=BlockSnapshot.create(level.dimension(),level,pos);
        if(!level.setBlock(pos,next,Block.UPDATE_ALL))return false;
        if(!EventHooks.onBlockPlace(player,snapshot,Direction.UP))return true;
        snapshot.restore(net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        return false;
    }

    private enum Top implements StringRepresentable {
        MATCHING(null), OAK(Blocks.OAK_SLAB), SPRUCE(Blocks.SPRUCE_SLAB), BIRCH(Blocks.BIRCH_SLAB),
        JUNGLE(Blocks.JUNGLE_SLAB), ACACIA(Blocks.ACACIA_SLAB), DARK_OAK(Blocks.DARK_OAK_SLAB),
        MANGROVE(Blocks.MANGROVE_SLAB), CRIMSON(Blocks.CRIMSON_SLAB), WARPED(Blocks.WARPED_SLAB);

        private final Block block;
        Top(Block block){this.block=block;}
        @Override public String getSerializedName(){return name().toLowerCase(java.util.Locale.ROOT);}

        static Top of(ItemStack stack){
            for(var top:values())if(top.block!=null&&stack.is(top.block.asItem()))return top;
            return null;
        }
    }
}
