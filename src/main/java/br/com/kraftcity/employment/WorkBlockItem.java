package br.com.kraftcity.employment;

import br.com.kraftcity.persistence.ItemMetadata;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.server.level.ServerLevel;

/** Even creative-mode copies of a recovery token can activate its ledger only once. */
public final class WorkBlockItem extends BlockItem {
    public WorkBlockItem(WorkBlock block, Item.Properties properties){super(block,properties.stacksTo(block.profession==null?64:1));}
    @Override public int getMaxStackSize(ItemStack stack){
        return ItemMetadata.hasData(stack)&&!ItemMetadata.copy(stack).isEmpty()?1:super.getMaxStackSize(stack);
    }
    @Override public InteractionResult place(BlockPlaceContext context){
        ItemStack stack=context.getItemInHand();
        if(context.getLevel() instanceof ServerLevel level&&ItemMetadata.hasData(stack)&&ItemMetadata.copy(stack).read("KraftCityStation", net.minecraft.core.UUIDUtil.CODEC).isPresent()){
            var s=EmploymentData.get(level).station(ItemMetadata.copy(stack).read("KraftCityStation", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());var b=(WorkBlock)getBlock();
            if(s==null||s.active||s.sector!=b.sector)return InteractionResult.FAIL;
            boolean legacyTrainer=s.profession==Profession.WOLF_TRAINER&&b.profession==Profession.BREEDER
                &&s.industry.getBoolean("legacy_wolf_post");
            if(s.profession!=b.profession&&!legacyTrainer)return InteractionResult.FAIL;
        }
        return super.place(context);
    }
}
