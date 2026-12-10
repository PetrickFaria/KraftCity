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
        var feet=new BlockPos(worker.getX(),worker.getY()+.45,worker.getZ());
        if(standingAt(level,worker,feet)==null){
            feet=feet.above();
            var stand=standingAt(level,worker,feet);
            if(stand==null||Math.abs(stand.y-worker.getY())>.65)return false;
        }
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
    static int approach(ServerLevel level,BuilderData.Job job,BuilderData.Task task,Villager worker,List<BlockPos> targets){
        if(canWork(level,worker,targets)){
            var feet=workCell(level,worker);
            if(!claimed(job,task,feet)){
                task.workplace=feet;
                FarmerLogistics.stopRoute(worker);
                return 1;
            }
        }
        var navigation=worker.getNavigation();
        long now=level.getGameTime();
        if(task.workplace!=null&&!navigation.isDone()&&navigation.getPath()!=null
                &&task.workplace.equals(navigation.getPath().getTarget())){
            double remaining=task.workplace.distToCenterSqr(worker.position());
            if(remaining<task.remainingDistance-.04){
                task.remainingDistance=remaining;
                task.routeProgress=now;
            }
            if(now-task.routeProgress<60){
                if(now-task.routeChecked<MAX_ROUTE_CHECK_AGE)return 0;
                if(safe(level,worker,navigation.getPath())){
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
            if(safe(level,worker,path))break;
            candidates.remove(path.getTarget());
            path=null;
        }
        if(path==null)return -1;
        task.workplace=path.getTarget();
        task.routeChecked=now;
        task.routeProgress=now;
        task.remainingDistance=task.workplace.distToCenterSqr(worker.position());
        if(navigation.moveTo(path,1.07))return 0;
        var stand=standingAt(level,worker,task.workplace);
        if(stand!=null&&stand.distanceToSqr(worker.position())<1){
            worker.getMoveControl().setWantedPosition(stand.x,stand.y,stand.z,.28);
            return 0;
        }
        return -1;
    }

    private static boolean claimed(BuilderData.Job job,BuilderData.Task task,BlockPos feet){
        for(var other:job.tasks.values())if(other!=task&&feet.equals(other.workplace))return true;
        return false;
    }

    private static BlockPos workCell(ServerLevel level,Villager worker){
        var feet=new BlockPos(worker.getX(),worker.getY()+.45,worker.getZ());
        return standingAt(level,worker,feet)!=null?feet:feet.above();
    }

    private static boolean safe(ServerLevel level,Villager worker,Path path){
        var previous=worker.blockPosition();
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++){
            var next=path.getNode(i).asBlockPos();
            if(!level.hasChunkAt(next)||Math.abs(previous.getY()-next.getY())>1)return false;
            if(standingAt(level,worker,next)==null&&!WorkerGates.passable(level,worker,next))return false;
            previous=next;
        }
        return true;
    }

    static boolean leavesExit(ServerLevel level,Villager worker,List<BlockPos> filled){
        var start=workCell(level,worker);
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
                if(!visited.add(to))continue;
                var stand=standingAt(level,worker,to);
                boolean gate=stand==null&&level.hasChunkAt(to)&&WorkerGates.passable(level,worker,to);
                if(stand==null&&!gate)continue;
                if(gate)stand=Vec3.atBottomCenterOf(to);
                if(Math.abs(stand.y-from.y)>1.05)continue;
                var body=worker.getBoundingBox().move(stand.subtract(worker.position())).deflate(.02);
                if(filled.stream().anyMatch(pos->body.intersects(new AABB(pos))))continue;
                if(gate)return true;
                queue.add(to);
            }
        }
        return false;
    }

    private BuilderAccess(){}
}
