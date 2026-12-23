package br.com.kraftcity.industry;

import br.com.kraftcity.employment.Employment;
import java.util.EnumSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class ApiaryBeeFlight {
    private record Lure(Villager worker,Vec3 destination,long expires){}
    private static final Map<Bee,Lure> LURES=new WeakHashMap<>();
    private static final Map<Bee,Boolean> INSTALLED=new WeakHashMap<>();

    static void install(Bee bee){
        if(INSTALLED.put(bee,Boolean.TRUE)!=null)return;
        bee.getGoalSelector().addGoal(0,new Goal(){
            private Vec3 detour;
            {setFlags(EnumSet.of(Flag.MOVE));}
            @Override public boolean canUse(){
                var lure=LURES.get(bee);
                return lure!=null&&bee.level().getGameTime()<lure.expires&&lure.worker.isAlive()
                    &&lure.worker.level()==bee.level()&&bee.distanceToSqr(lure.worker)<=144
                    &&IndustrialWork.ownsNavigation(lure.worker)&&!Employment.fleeing(lure.worker)
                    &&ApiaryWork.validInput(2,lure.worker.getMainHandItem())
                    &&!bee.isAngry()&&!bee.isInLove()&&!bee.level().isRaining()&&!bee.level().isDarkOutside();
            }
            @Override public boolean canContinueToUse(){return canUse();}
            @Override public boolean requiresUpdateEveryTick(){return true;}
            @Override public void start(){detour=null;follow();}
            @Override public void tick(){if(bee.tickCount%5==0)follow();}
            private void follow(){
                var active=LURES.get(bee);
                if(active==null)return;
                var destination=active.destination;
                var navigation=bee.getNavigation();
                if(bee.position().distanceToSqr(destination)<=.16)return;
                var body=bee.getBoundingBox();
                var movement=destination.subtract(bee.position());
                if(detour!=null&&bee.position().distanceToSqr(detour)>.08
                        &&clearFlight(bee,body,detour.subtract(bee.position()))){
                    bee.getMoveControl().setWantedPosition(detour.x,detour.y,detour.z,1);
                    return;
                }
                detour=null;
                if(clearFlight(bee,body,movement)){
                    navigation.stop();
                    bee.getMoveControl().setWantedPosition(destination.x,destination.y,destination.z,1);
                }else if(navigation.isDone()){
                    detour=clearDetour(bee,body,movement);
                    if(detour!=null){
                        bee.getMoveControl().setWantedPosition(detour.x,detour.y,detour.z,1);
                    }else{
                        navigation.moveTo(destination.x,destination.y,destination.z,1.05);
                    }
                }
            }
            @Override public void stop(){bee.getNavigation().stop();}
        });
    }

    private static boolean clearFlight(Bee bee,AABB body,Vec3 movement){
        for(var shape:bee.level().getBlockCollisions(bee,body.expandTowards(movement))){
            if(body.collidedAlongVector(movement,shape.toAabbs()))return false;
        }
        return true;
    }

    private static Vec3 clearDetour(Bee bee,AABB body,Vec3 movement){
        // Block navigation may end at an obstacle's corner. Try a nearby
        // waypoint with enough clearance for the bee on both flight segments.
        for(int distance=1;distance<=2;distance++){
            for(var direction:Direction.values()){
                var turn=Vec3.atLowerCornerOf(direction.getUnitVec3i()).scale(distance);
                if(clearFlight(bee,body,turn)&&clearFlight(bee,body.move(turn),movement.subtract(turn)))
                    return bee.position().add(turn);
            }
        }
        return null;
    }

    static void lure(Bee bee,Villager worker,AABB area){
        var destination=nearest(feetBounds(bee,area).deflate(.3),worker.getEyePosition().add(0,-.25,0));
        if(!luredBy(bee,worker)&&Boolean.getBoolean("kraftcity.debugApiaryTaming"))
            com.mojang.logging.LogUtils.getLogger().info("Apiary lure worker={} bee={} destination={}",
                worker.getUUID(),bee.getUUID(),destination);
        LURES.put(bee,new Lure(worker,destination,bee.level().getGameTime()
            +Math.max(30,br.com.kraftcity.employment.EmploymentConfig.ACTION_TICKS.get()+20)));
    }

    static boolean available(Bee bee,Villager worker){
        var lure=LURES.get(bee);
        return lure==null||lure.worker==worker||!luredBy(bee,lure.worker);
    }

    static boolean luredBy(Bee bee,Villager worker){
        var lure=LURES.get(bee);
        return lure!=null&&lure.worker==worker&&lure.expires>bee.level().getGameTime()
            &&bee.distanceToSqr(worker)<=144;
    }

    static void finishLure(Bee bee){LURES.remove(bee);}

    private static AABB feetBounds(Bee bee,AABB area){
        double width=bee.getBbWidth()/2+.01;
        return new AABB(area.minX+width,area.minY,area.minZ+width,
            area.maxX-width,area.maxY-bee.getBbHeight()-.01,area.maxZ-width);
    }

    public static Vec3 limitMovement(Bee bee,Vec3 movement){
        if(!(bee.level() instanceof ServerLevel level)||movement.lengthSqr()==0)return movement;
        var territory=ApiaryWork.territory(level,bee);
        if(territory==null)return movement;
        var limits=feetBounds(bee,territory);
        var here=bee.position();
        // A displaced bee can take a real return path, including a detour around an obstacle.
        if(!limits.inflate(.001).contains(here))return movement;
        var next=here.add(movement);
        return nearest(limits,next).subtract(here);
    }

    static void guide(ServerLevel level,Bee bee,AABB territory){
        if(bee.tickCount%5!=0)return;
        var flower=bee.getSavedFlowerPos();
        if(flower!=null&&!territory.contains(Vec3.atCenterOf(flower)))bee.setSavedFlowerPos(null);
        var nav=bee.getNavigation();
        var target=nav.getTargetPos();
        var bounds=feetBounds(bee,territory);
        if(bounds.inflate(.001).contains(bee.position())
            &&(nav.isDone()||target==null||territory.contains(Vec3.atCenterOf(target))))return;
        var center=territory.getCenter();
        var projected=nearest(bounds,bee.position()).lerp(center,.35);
        for(var point:new Vec3[]{projected,center}){
            var pos=BlockPos.containing(point);
            if(!level.hasChunkAt(pos)||!level.getBlockState(pos).getCollisionShape(level,pos).isEmpty())continue;
            var path=nav.createPath(pos,0);
            if(path!=null&&path.canReach()&&nav.moveTo(path,1.05))return;
        }
        if(target!=null&&!territory.contains(Vec3.atCenterOf(target)))nav.stop();
    }

    private static Vec3 nearest(AABB area,Vec3 point){
        return new Vec3(Math.clamp(point.x,area.minX,area.maxX),
            Math.clamp(point.y,area.minY,area.maxY),Math.clamp(point.z,area.minZ,area.maxZ));
    }

    private ApiaryBeeFlight(){}
}
