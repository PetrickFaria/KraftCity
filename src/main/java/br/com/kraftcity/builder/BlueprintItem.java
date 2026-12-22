package br.com.kraftcity.builder;

import br.com.kraftcity.persistence.ItemMetadata;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

public final class BlueprintItem extends Item {
    public final boolean engineer;
    public BlueprintItem(net.minecraft.resources.ResourceKey<Item> key, boolean engineer) {
        super(new Item.Properties().setId(key).stacksTo(1));
        this.engineer = engineer;
    }
    @Override
    public boolean isFoil(ItemStack stack) {
        return !engineer && ItemMetadata.copyOrEmpty(stack).getBooleanOr("Confirmed", false);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context,
                                net.minecraft.world.item.component.TooltipDisplay display,
                                java.util.function.Consumer<net.minecraft.network.chat.Component> lines, TooltipFlag flag) {
        if (engineer) return;
        var tag = ItemMetadata.copyOrEmpty(stack);
        if (tag.read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).isEmpty()) return;
        if (tag.contains("BlueprintName")) {
            lines.accept(net.minecraft.network.chat.Component.literal("Esquema: " + tag.getStringOr("BlueprintName", "")));
        }
        lines.accept(net.minecraft.network.chat.Component.literal("Construções: " + Math.max(1, tag.getIntOr("Uses", 0))));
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
        return context.getLevel().isClientSide() ? InteractionResult.SUCCESS : InteractionResult.SUCCESS_SERVER;
    }
    @Override public InteractionResult use(Level level,Player player,InteractionHand hand){
        var stack=player.getItemInHand(hand);
        if(hand!=InteractionHand.MAIN_HAND||!engineer&&!canDeploy(player,stack))return InteractionResult.PASS;
        if(player instanceof ServerPlayer server&&hand==InteractionHand.MAIN_HAND){
            if(engineer)EngineerPaper.use(server,null);
            else if(!BuilderDrafts.usePaper(server,null))return InteractionResult.FAIL;
        }
        return level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.SUCCESS_SERVER;
    }
    private static boolean canDeploy(Player player,ItemStack stack){
        if(player instanceof ServerPlayer server)return BuilderDrafts.directUseAllowed(server);
        return !ItemMetadata.copyOrEmpty(stack).getBooleanOr("Confirmed", false);
    }

    public static boolean isBuilderPost(Level level,net.minecraft.core.BlockPos pos){
        return level.getBlockState(pos).getBlock() instanceof br.com.kraftcity.employment.WorkBlock work
            &&work.sector==br.com.kraftcity.employment.Profession.Sector.BUILDER;
    }

}
