package br.com.kraftcity.military;

import br.com.kraftcity.employment.EmploymentData;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ItemAbilities;

final class MilitaryMelee {
    private static final double REACH_SQUARED=4;
    private static final int COOLDOWN=28;
    private static final int WITHDRAW_TICKS=12;
    private static final Map<Villager,Movement> MOVEMENT=new WeakHashMap<>();

    private static final class Movement {
        final LivingEntity target;
        Vec3 retreat;
        long retreatUntil;
        long nextApproach;

        Movement(LivingEntity target){this.target=target;}
    }

    private MilitaryMelee(){}

    static void clear(Villager soldier){MOVEMENT.remove(soldier);}

    static void tick(ServerLevel level,EmploymentData.Station station,Villager soldier,LivingEntity target,
                     MilitaryArea area,ItemStack weapon){
        long now=level.getGameTime();
        var movement=MOVEMENT.get(soldier);
        if(movement==null||movement.target!=target){
            movement=new Movement(target);
            MOVEMENT.put(soldier,movement);
        }
        boolean inRange=inReach(soldier,target)&&soldier.hasLineOfSight(target);
        long attackAt=station.military.getLongOr("attackAt", 0L);
        if(now<attackAt-7){
            if(movement.retreat!=null&&now<movement.retreatUntil&&stepBack(level,soldier,target,area,movement.retreat))return;
            hold(soldier,target);
            return;
        }
        movement.retreat=null;
        if(!inRange){
            MilitaryCombatMovement.clear(soldier);
            if(now>=movement.nextApproach){
                movement.nextApproach=now+6;
                if(Military.mode(station)!=Military.Mode.GUARD||!area.leaveGuardPost(station.pos,soldier,target.position()))
                    area.approach(soldier,target.position(),MilitaryArea.CHASE);
            }
            Military.shield(soldier,true);
            return;
        }
        hold(soldier,target);
        if(now<attackAt)return;
        soldier.stopUsingItem();
        MilitaryStrike.swing((net.minecraft.server.level.ServerLevel) soldier.level(), soldier);
        boolean lance=MilitaryRole.of(station)==MilitaryRole.KNIGHT && weapon.is(net.minecraft.tags.ItemTags.SPEARS);
        var server=(net.minecraft.server.level.ServerLevel)soldier.level();
        if(lance ? MilitaryLance.hit(server,soldier,target,weapon) : soldier.doHurtTarget(server,target)){
            station.military.putLong("lastMeleeHitAt",now);
            if(weapon.is(net.minecraft.tags.ItemTags.SWORDS)||weapon.canPerformAction(ItemAbilities.SWORD_SWEEP))
                weapon.hurtAndBreak(1,soldier, EquipmentSlot.MAINHAND);
        }
        station.military.putLong("attackAt",now+COOLDOWN);
        station.setChanged();
        if(!target.isAlive())return;
        movement.retreat=retreatPosition(level,soldier,target,area);
        movement.retreatUntil=now+WITHDRAW_TICKS;
        if(movement.retreat!=null)stepBack(level,soldier,target,area,movement.retreat);
    }

    static boolean inReach(Villager soldier,LivingEntity target){
        var body=soldier.getBoundingBox();
        var other=target.getBoundingBox();
        // Preserve the existing two-block cap. Overlapping vertical hitboxes avoid hitting through different floors.
        return body.minY<other.maxY&&body.maxY>other.minY&&soldier.distanceToSqr(target)<=REACH_SQUARED;
    }

    private static void hold(Villager soldier,LivingEntity target){
        soldier.getNavigation().stop();
        soldier.getMoveControl().setWantedPosition(soldier.getX(),soldier.getY(),soldier.getZ(),0);
        MilitaryCombatMovement.aim(soldier,target);
        Military.shield(soldier,true);
    }

    private static Vec3 retreatPosition(ServerLevel level,Villager soldier,LivingEntity target,MilitaryArea area){
        var from=soldier.position();
        var offset=from.subtract(target.position()).multiply(1,0,1);
        if(offset.lengthSqr()<.01){
            var facing=soldier.getDirection();
            offset=new Vec3(-facing.getStepX(),0,-facing.getStepZ());
        }
        var away=offset.normalize();
        for(double angle:new double[]{0,Math.PI/3,-Math.PI/3}){
            var destination=from.add(away.yRot((float)angle).scale(1.25));
            var tested=Vec3.atBottomCenterOf(BlockPos.containing(destination));
            if(!area.contains(tested)||destination.distanceToSqr(target.position())<=from.distanceToSqr(target.position())+.3)continue;
            if(safeStep(level,soldier,area,destination))return destination;
        }
        return null;
    }

    private static boolean stepBack(ServerLevel level,Villager soldier,LivingEntity target,MilitaryArea area,Vec3 destination){
        if(soldier.position().distanceToSqr(destination)<.04||!safeStep(level,soldier,area,destination))return false;
        soldier.getMoveControl().setWantedPosition(destination.x,destination.y,destination.z,MilitaryArea.CHASE);
        MilitaryCombatMovement.aim(soldier,target);
        Military.shield(soldier,true);
        return true;
    }

    private static boolean safeStep(ServerLevel level,Villager soldier,MilitaryArea area,Vec3 destination){
        var from=soldier.position();
        if(Math.abs(from.y-destination.y)>.25||soldier.isInWater())return false;
        for(int step=1;step<=4;step++){
            var point=from.lerp(destination,step/4.0);
            var feet=BlockPos.containing(point);
            if(!area.contains(point)||!level.hasChunkAt(feet))return false;
            var floor=level.getBlockState(feet.below());
            var at=level.getBlockState(feet);
            if(!floor.isFaceSturdy(level,feet.below(),Direction.UP)||floor.is(Blocks.MAGMA_BLOCK)
                    ||floor.isBurning(level,feet.below())||at.isBurning(level,feet)||at.is(Blocks.POWDER_SNOW)
                    ||at.is(Blocks.CACTUS)||!level.getFluidState(feet).isEmpty()
                    ||!level.noCollision(soldier,soldier.getBoundingBox().move(point.subtract(from))))return false;
        }
        return true;
    }
}
