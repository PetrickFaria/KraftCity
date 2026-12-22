package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.industry.FarmerLogistics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ForgeHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(FarmlandBlock.class)
abstract class FarmerSoilMixin {
    @Redirect(method="fallOn",at=@At(value="INVOKE",remap=false,
        target="Lnet/minecraftforge/common/ForgeHooks;onFarmlandTrample(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;DLnet/minecraft/world/entity/Entity;)Z"))
    private boolean kraftcity$trample(ServerLevel level,BlockPos pos,BlockState dirt,double distance,Entity entity){
        if(entity instanceof Villager villager){
            if(FarmerLogistics.allowsTrample(villager,pos)){
                return distance>0&&FarmerLogistics.landOnFruitSoil(level,villager,pos,(float)distance);
            }
            if(FarmerLogistics.protectedSoil(level,villager,pos))return false;
        }
        return ForgeHooks.onFarmlandTrample(level,pos,dirt,distance,entity);
    }
}
