package br.com.kraftcity.builder;

import br.com.kraftcity.commerce.BakerWork;
import br.com.kraftcity.employment.WorkerGates;
import br.com.kraftcity.employment.WorkplaceVisits;
import br.com.kraftcity.industry.FarmerLogistics;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class BuilderAccess {
    private static final double REACH_SQUARED=4.5*4.5;
    private static final int MAX_ROUTE_CHECK_AGE=24;
    private static final int EXIT_BUDGET=160;

    static boolean canWork(ServerLevel level,Villager worker,List<BlockPos> targets){
        if(worker.isInWaterOrBubble()||worker.isInLava()||!worker.isOnGround())return false;
        var feet=workCell(level,worker);
        if(feet==null||feet.getX()!=worker.blockPosition().getX()||feet.getZ()!=worker.blockPosition().getZ())return false;
        return exposed(level,worker,worker.getEyePosition(),worker.getBoundingBox(),targets);
    }

    private static boolean exposed(ServerLevel level,Villager worker,Vec3 eye,AABB body,List<BlockPos> targets){
        for(var target:targets){
            if(body.inflate(.06,0,.06).intersects(new AABB(target))||body.minY<=target.getY()+1.01
                    &&body.maxY>=target.getY()+1&&body.maxX>target.getX()&&body.minX<target.getX()+1
                    &&body.maxZ>target.getZ()&&body.minZ<target.getZ()+1)return false;
            if(!visible(level,worker,eye,target))return false;
        }
        return true;
    }

    private static boolean visible(ServerLevel level,Villager worker,Vec3 eye,BlockPos target){
        var center=Vec3.atCenterOf(target);
        if(eye.distanceToSqr(center)>REACH_SQUARED)return false;
        int minX=Math.min(new BlockPos(eye).getX(),target.getX())>>4;
        int maxX=Math.max(new BlockPos(eye).getX(),target.getX())>>4;
        int minZ=Math.min(new BlockPos(eye).getZ(),target.getZ())>>4;
        int maxZ=Math.max(new BlockPos(eye).getZ(),target.getZ())>>4;
        for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++){
            if(level.getChunkSource().getChunkNow(x,z)==null)return false;
        }
        for(var face:Direction.values()){
            var point=center.add(face.getStepX()*.49,face.getStepY()*.49,face.getStepZ()*.49);
            var hit=level.clip(new ClipContext(eye,point,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,worker));
            if(hit.getType()==HitResult.Type.MISS||hit.getBlockPos().equals(target))return true;
        }
        return false;
    }

    static Vec3 standingAt(ServerLevel level,Villager worker,BlockPos feet){
        if(!level.hasChunkAt(feet)||level.isOutsideBuildHeight(feet)||!level.getWorldBorder().isWithinBounds(feet))return null;
        for(var at:List.of(feet.below(),feet,feet.above())){
            var state=level.getBlockState(at);
            if(!state.getFluidState().isEmpty()||state.isBurning(level,at)||state.is(Blocks.MAGMA_BLOCK)
                    ||state.is(Blocks.POWDER_SNOW)||state.is(Blocks.CACTUS))return null;
        }
        var below=feet.below();
        var shape=level.getBlockState(below).getCollisionShape(level,below);
        if(shape.isEmpty())return null;
        var stand=Vec3.atBottomCenterOf(feet).add(0,shape.max(Direction.Axis.Y)-1,0);
        var body=worker.getBoundingBox().move(stand.subtract(worker.position())).deflate(.01);
        return level.getBlockCollisions(worker,body).iterator().hasNext()?null:stand;
    }

    /** 1 in range, 0 walking or yielding to another worker, -1 no usable position. */
    static int approach(ServerLevel level,BuilderData.Job job,BuilderData.Task task,Villager worker,
                        List<BlockPos> targets,int highestFooting){
        int highestNode=Math.max(worker.blockPosition().getY(),highestFooting);
        if(worker.getY()<=highestFooting+.55&&canWork(level,worker,targets)){
            var feet=workCell(level,worker);
            if(!claimed(job,task,feet)){
                task.workplace=feet;
                FarmerLogistics.stopRoute(worker);
                return 1;
            }
        }
        var navigation=worker.getNavigation();
        long now=level.getGameTime();
        if(navigation.isDone()){
            var support=workCell(level,worker);
            if(support!=null&&(support.getX()!=worker.blockPosition().getX()||support.getZ()!=worker.blockPosition().getZ())
                    &&settle(level,worker,support))return 0;
            if(task.workplace!=null&&now-task.routeProgress<60&&settle(level,worker,task.workplace))return 0;
        }
        if(task.workplace!=null&&!navigation.isDone()&&navigation.getPath()!=null
                &&task.workplace.equals(navigation.getPath().getTarget())){
            double remaining=task.workplace.distToCenterSqr(worker.position());
            if(remaining<task.remainingDistance-.04){
                task.remainingDistance=remaining;
                task.routeProgress=now;
            }
            if(now-task.routeProgress<60){
                if(now-task.routeChecked<MAX_ROUTE_CHECK_AGE)return 0;
                if(safe(level,worker,navigation.getPath(),highestNode)){
                    task.routeChecked=now;
                    return 0;
                }
            }
            task.avoided=task.workplace;
            navigation.stop();
        }
        if(now<task.nextRoute)return 0;
        task.nextRoute=now+10;
        var target=targets.get(0);
        Set<BlockPos> candidates=new LinkedHashSet<>();
        for(int y=-4;y<=2;y++)for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++){
            var feet=target.offset(x,y,z);
            if(feet.getY()>highestFooting)continue;
            if(claimed(job,task,feet)||feet.equals(task.avoided))continue;
            var stand=standingAt(level,worker,feet);
            if(stand==null)continue;
            var body=worker.getBoundingBox().move(stand.subtract(worker.position()));
            if(exposed(level,worker,stand.add(0,worker.getEyeHeight(),0),body,targets))candidates.add(feet);
        }
        if(candidates.isEmpty())return -1;
        WorkplaceVisits.allowSupplyVisit(worker);
        Path path=null;
        int attempts=0;
        while(!candidates.isEmpty()&&attempts++<3){
            path=BakerWork.withLongPathSearch(worker,()->navigation.createPath(candidates,0));
            if(path==null||!path.canReach())return -1;
            if(safe(level,worker,path,highestNode))break;
            candidates.remove(path.getTarget());
            path=null;
        }
        if(path==null)return -1;
        task.workplace=path.getTarget();
        task.routeChecked=now;
        task.routeProgress=now;
        task.remainingDistance=task.workplace.distToCenterSqr(worker.position());
        return settle(level,worker,task.workplace)||navigation.moveTo(path,1.07)?0:-1;
    }

    private static boolean settle(ServerLevel level,Villager worker,BlockPos feet){
        var stand=standingAt(level,worker,feet);
        if(stand==null||Math.abs(stand.y-worker.getY())>.1)return false;
        double distance=stand.distanceToSqr(worker.position());
        if(distance>=1||distance<=.04)return false;
        worker.getMoveControl().setWantedPosition(stand.x,stand.y,stand.z,.45);
        return true;
    }

    private static boolean claimed(BuilderData.Job job,BuilderData.Task task,BlockPos feet){
        for(var other:job.tasks.values())if(other!=task&&feet.equals(other.workplace))return true;
        return false;
    }

    private static BlockPos workCell(ServerLevel level,Villager worker){
        var feet=worker.blockPosition();
        var under=standingAt(level,worker,feet);
        if(under!=null&&Math.abs(under.y-worker.getY())<=.55)return feet;
        var raised=feet.above();
        var onStep=standingAt(level,worker,raised);
        if(onStep!=null&&Math.abs(onStep.y-worker.getY())<=.55)return raised;
        BlockPos nearest=null;
        double distance=Double.MAX_VALUE;
        for(var candidate:BlockPos.betweenClosed(feet.offset(-1,0,-1),feet.offset(1,1,1))){
            if(candidate.getX()==feet.getX()&&candidate.getZ()==feet.getZ())continue;
            // Vanilla can rest with the centre of a villager just outside a platform.
            // The supporting cell must still intersect its footprint at floor height.
            var floor=new AABB(candidate.below()).inflate(.01,0,.01);
            var box=worker.getBoundingBox();
            if(box.minX>=floor.maxX||box.maxX<=floor.minX||box.minZ>=floor.maxZ||box.maxZ<=floor.minZ)continue;
            var stand=standingAt(level,worker,candidate);
            if(stand==null||Math.abs(stand.y-worker.getY())>.55)continue;
            double separation=stand.distanceToSqr(worker.position());
            if(separation>=distance)continue;
            distance=separation;
            nearest=candidate.immutable();
        }
        return nearest;
    }

    private static boolean safe(ServerLevel level,Villager worker,Path path,int highestNode){
        var previous=worker.blockPosition();
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++){
            var next=path.getNode(i).asBlockPos();
            if(next.getY()>highestNode||!level.hasChunkAt(next)||Math.abs(previous.getY()-next.getY())>1)return false;
            if(standingAt(level,worker,next)==null&&!WorkerGates.passable(level,worker,next))return false;
            previous=next;
        }
        return true;
    }

    static boolean stepAside(ServerLevel level,Villager worker,List<BlockPos> targets){
        var start=worker.blockPosition();
        var candidates=new LinkedHashSet<BlockPos>();
        for(var feet:BlockPos.betweenClosed(start.offset(-2,-1,-2),start.offset(2,1,2))){
            var stand=standingAt(level,worker,feet);
            if(stand==null)continue;
            var body=worker.getBoundingBox().move(stand.subtract(worker.position())).deflate(.02);
            if(targets.stream().anyMatch(target->body.intersects(new AABB(target).inflate(.4,.05,.4)))
                    ||!level.getEntities(worker,body,entity->entity.isAlive()&&entity.isPickable()).isEmpty())continue;
            candidates.add(feet.immutable());
        }
        if(candidates.isEmpty())return false;
        WorkplaceVisits.allowSupplyVisit(worker);
        var navigation=worker.getNavigation();
        var path=navigation.createPath(candidates,0);
        return path!=null&&path.canReach()&&safe(level,worker,path,start.getY()+1)&&navigation.moveTo(path,.85);
    }

    static boolean leavesExit(ServerLevel level,Villager worker,List<BlockPos> filled){
        var start=workCell(level,worker);
        if(start==null)return filled.stream().noneMatch(pos->pos.distSqr(worker.blockPosition())<=16);
        // An isolated change cannot enclose a worker when it leaves the nearby corridors untouched.
        if(filled.stream().noneMatch(pos->pos.distSqr(start)<=16))return true;
        var queue=new ArrayDeque<BlockPos>();
        var visited=new HashSet<BlockPos>();
        queue.add(start);
        visited.add(start);
        int budget=EXIT_BUDGET;
        while(!queue.isEmpty()&&budget-->0){
            var here=queue.remove();
            if(here.distSqr(start)>25)return true;
            var from=standingAt(level,worker,here);
            if(from==null)continue;
            for(var direction:Direction.Plane.HORIZONTAL)for(int dy=-1;dy<=1;dy++){
                var to=here.relative(direction).offset(0,dy,0);
                if(visited.contains(to))continue;
                var stand=standingAt(level,worker,to);
                boolean gate=stand==null&&level.hasChunkAt(to)&&WorkerGates.passable(level,worker,to);
                if(stand==null&&!gate)continue;
                if(gate)stand=Vec3.atBottomCenterOf(to);
                if(Math.abs(stand.y-from.y)>1.05)continue;
                var body=worker.getBoundingBox().move(stand.subtract(worker.position())).deflate(.02);
                if(filled.stream().anyMatch(pos->body.intersects(new AABB(pos))))continue;
                if(gate)return true;
                // A landing can have room to stand while a ceiling blocks the actual step.
                var crossing=new Vec3((from.x+stand.x)*.5,Math.max(from.y,stand.y),(from.z+stand.z)*.5);
                var swept=worker.getBoundingBox().move(crossing.subtract(worker.position())).deflate(.02);
                if(level.getBlockCollisions(worker,swept).iterator().hasNext()
                        ||filled.stream().anyMatch(pos->swept.intersects(new AABB(pos))))continue;
                visited.add(to);
                queue.add(to);
            }
        }
        return false;
    }

    private BuilderAccess(){}
}
