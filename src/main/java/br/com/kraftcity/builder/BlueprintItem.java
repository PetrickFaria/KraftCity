package br.com.kraftcity.builder;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

public final class BlueprintItem extends Item {
    public final boolean engineer;
    public BlueprintItem(boolean engineer){super(new Item.Properties().stacksTo(1));this.engineer=engineer;}
    @Override public boolean isFoil(ItemStack stack){return !engineer&&stack.hasTag()&&stack.getTag().getBoolean("Confirmed");}
    @Override public void appendHoverText(ItemStack stack,Level level,java.util.List<net.minecraft.network.chat.Component> lines,TooltipFlag flag){
        if(engineer||!stack.hasTag()||!stack.getTag().hasUUID("KraftCityPaper"))return;
        var tag=stack.getTag();
        if(tag.contains("BlueprintName"))lines.add(net.minecraft.network.chat.Component.literal("Esquema: "+tag.getString("BlueprintName")));
        lines.add(net.minecraft.network.chat.Component.literal("Construções: "+Math.max(1,tag.getInt("Uses"))));
    }
    @Override public InteractionResult onItemUseFirst(ItemStack stack,UseOnContext context){return useOn(context);}
    @Override public InteractionResult useOn(UseOnContext context){
        if(context.getHand()!=InteractionHand.MAIN_HAND)return InteractionResult.PASS;
        if(!engineer&&(isBuilderPost(context.getLevel(),context.getClickedPos())||!canDeploy(context.getPlayer(),context.getItemInHand())))
            return InteractionResult.PASS;
        if(context.getPlayer() instanceof ServerPlayer player&&context.getHand()==InteractionHand.MAIN_HAND){
            if(engineer)EngineerPaper.use(player,context.getClickedPos());
            else if(!BuilderDrafts.usePaper(player,context.getClickedPos().relative(context.getClickedFace())))
                return InteractionResult.FAIL;
        }
        return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
    }
    @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand){
        var stack=player.getItemInHand(hand);
        if(hand!=InteractionHand.MAIN_HAND||!engineer&&!canDeploy(player,stack))return InteractionResultHolder.pass(stack);
        if(player instanceof ServerPlayer server&&hand==InteractionHand.MAIN_HAND){
            if(engineer)EngineerPaper.use(server,null);
            else if(!BuilderDrafts.usePaper(server,null))return InteractionResultHolder.fail(stack);
        }
        return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
    }
    private static boolean canDeploy(Player player,ItemStack stack){
        if(player instanceof ServerPlayer server)return BuilderDrafts.directUseAllowed(server);
        return !stack.hasTag()||!stack.getTag().getBoolean("Confirmed");
    }

    public static boolean isBuilderPost(Level level,net.minecraft.core.BlockPos pos){
        return level.getBlockState(pos).getBlock() instanceof br.com.kraftcity.employment.WorkBlock work
            &&work.sector==br.com.kraftcity.employment.Profession.Sector.BUILDER;
    }

}
