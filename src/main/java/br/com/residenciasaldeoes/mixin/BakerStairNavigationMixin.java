package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.commerce.CommercialWork;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PathNavigation.class)
abstract class BakerStairNavigationMixin {
    @Shadow @Final protected Mob mob;
    @Shadow protected Path path;
    @Shadow protected float maxDistanceToWaypoint;
    @Unique private boolean kraftcity$centeredStairWaypoint;

    @Inject(method="followThePath",at=@At(value="FIELD",
            target="Lnet/minecraft/world/entity/ai/navigation/PathNavigation;maxDistanceToWaypoint:F",
            opcode=org.objectweb.asm.Opcodes.PUTFIELD,shift=At.Shift.AFTER))
    private void kraftcity$centerStairs(CallbackInfo callback) {
        kraftcity$centeredStairWaypoint=kraftcity$onBakeryStairs();
        if(kraftcity$centeredStairWaypoint)maxDistanceToWaypoint=.22F;
    }

    // Vanilla compares against (width + 1) / 2 although the small mob is sent to 0.5.
    @ModifyConstant(method="followThePath",constant=@Constant(floatValue=1.0F))
    private float kraftcity$stairWaypointCenter(float offset) {
        return kraftcity$centeredStairWaypoint?offset-mob.getBbWidth():offset;
    }

    @Inject(method="shouldTargetNextNodeInDirection",at=@At("HEAD"),cancellable=true)
    private void kraftcity$keepStairWaypoint(Vec3 position,CallbackInfoReturnable<Boolean> callback) {
        if(kraftcity$centeredStairWaypoint)callback.setReturnValue(false);
    }

    @Unique
    private boolean kraftcity$onBakeryStairs() {
        if(!(mob instanceof Villager worker)||!(mob.level instanceof ServerLevel level)||path==null||path.isDone())return false;
        int next=path.getNextNodeIndex();
        boolean nearStairs=false;
        for(int i=Math.max(0,next-1);i<Math.min(path.getNodeCount(),next+2);i++){
            BlockPos node=path.getNode(i).asBlockPos();
            if(kraftcity$isStair(level,node)||kraftcity$isStair(level,node.below())){
                nearStairs=true;
                break;
            }
        }
        if(!nearStairs)return false;
        var station=EmploymentData.get(level).assigned(worker.getUUID());
        return station!=null&&station.profession==Profession.BAKER&&CommercialWork.ownsNavigation(worker);
    }
    @Unique
    private static boolean kraftcity$isStair(ServerLevel level,BlockPos pos) {
        var state=level.getBlockState(pos);
        return state.is(BlockTags.STAIRS)||state.getBlock() instanceof net.minecraft.world.level.block.StairBlock;
    }

}
