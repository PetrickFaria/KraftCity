package br.com.kraftcity.builder;

import net.minecraft.core.BlockPos;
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
    @Override public InteractionResult onItemUseFirst(ItemStack stack,UseOnContext context){return useOn(context);}
    @Override public InteractionResult useOn(UseOnContext c){if(c.getPlayer() instanceof ServerPlayer p&&c.getHand()==InteractionHand.MAIN_HAND){var data=p.getPersistentData();if(engineer){
            if(p.isShiftKeyDown()){data.remove("KCEngineerA");data.remove("KCEngineerB");BlueprintLibrary.cancel(p.getUUID());BuilderNetwork.editor(p,"engineer",null);return InteractionResult.SUCCESS;}
            if(!data.contains("KCEngineerA")||!data.getString("KCEngineerDim").equals(p.level.dimension().location().toString())){data.putLong("KCEngineerA",c.getClickedPos().asLong());data.remove("KCEngineerB");data.putString("KCEngineerDim",p.level.dimension().location().toString());BuilderNetwork.notice(p,"Primeiro canto selecionado.");BuilderNetwork.selection(p,c.getClickedPos(),c.getClickedPos());}
            else{data.putLong("KCEngineerB",c.getClickedPos().asLong());BuilderNetwork.selection(p,BlockPos.of(data.getLong("KCEngineerA")),c.getClickedPos());BuilderNetwork.editor(p,"engineer",null);}
        }else if(!openPlacement(p,c.getItemInHand(),c.getClickedPos().relative(c.getClickedFace()))){
            return InteractionResult.FAIL;
        }
        }return InteractionResult.sidedSuccess(c.getLevel().isClientSide);}
    private boolean openPlacement(ServerPlayer player,ItemStack stack,BlockPos origin){
        var data=BuilderData.get(player.getLevel());
        var paper=stack.hasTag()&&stack.getTag().hasUUID("KraftCityPaper")?data.papers.get(stack.getTag().getUUID("KraftCityPaper")):null;
        var blueprint=paper==null?null:data.library.get(paper.schema);
        if(blueprint==null||!paper.issued||!paper.owner.equals(player.getUUID())||paper.job!=null){
            BuilderNetwork.notice(player,"Papel sem referência válida ou já utilizado.");
            return false;
        }
        if(origin==null){
            if(!paper.confirmed||!paper.dimension.equals(player.level.dimension())||paper.origin.distSqr(player.blockPosition())>16384){
                BuilderNetwork.notice(player,"Clique num bloco para escolher a origem do esquema.");
                return false;
            }
            origin=paper.origin;
        }
        BuilderDrafts.open(player,blueprint,paper,paper.sourceStation,origin);
        return true;
    }
    @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand){
        var stack=player.getItemInHand(hand);
        if(player instanceof ServerPlayer server&&hand==InteractionHand.MAIN_HAND){
            if(engineer)BuilderNetwork.editor(server,"engineer",null);
            else if(!openPlacement(server,stack,null))return InteractionResultHolder.fail(stack);
        }
        return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
    }
}
