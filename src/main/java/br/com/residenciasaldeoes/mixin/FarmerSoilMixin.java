package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.FarmerLogistics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.CommonHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(FarmBlock.class)
abstract class FarmerSoilMixin {
    @Redirect(method="fallOn",at=@At(value="INVOKE",remap=false,
        target="Lnet/neoforged/neoforge/common/CommonHooks;onFarmlandTrample(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;DLnet/minecraft/world/entity/Entity;)Z"))
    private boolean kraftcity$trample(ServerLevel level,BlockPos pos,BlockState dirt,double distance,Entity entity){
        if(entity instanceof Villager villager){
            if(FarmerLogistics.allowsTrample(villager,pos)){
                return distance>0&&FarmerLogistics.landOnFruitSoil(level,villager,pos,(float)distance);
            }
            if(FarmerLogistics.protectedSoil(level,villager,pos))return false;
        }
        return CommonHooks.onFarmlandTrample(level,pos,dirt,distance,entity);
    }
}
