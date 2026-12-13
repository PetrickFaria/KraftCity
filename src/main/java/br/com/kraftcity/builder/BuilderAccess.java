package br.com.kraftcity.builder;

import br.com.kraftcity.commerce.BakerWork;
import br.com.kraftcity.employment.WorkerGates;
import br.com.kraftcity.employment.WorkplaceVisits;
import br.com.kraftcity.industry.FarmerLogistics;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class BuilderAccess {
    private static final Direction FRONT=Direction.SOUTH;
    private static final int EXIT_BUDGET=160;
    private static final double ARRIVAL_SQUARED=.16;
    private static final int LOST_ROUTE_GRACE=100;
    private static final int[] GRADE={0,1,-1,2,-2,-3};

    static boolean atStand(ServerLevel level, BuilderData.Job job, Villager worker) {
        var feet=job.stands.get(worker.getUUID());
        if (feet==null || !worker.isOnGround() || worker.isInWaterOrBubble() || worker.isInLava()) return false;
        var center=Vec3.atBottomCenterOf(feet);
        return worker.blockPosition().equals(feet) && worker.distanceToSqr(center)<=ARRIVAL_SQUARED
                && standingAt(level,worker,feet)!=null;
    }

    static BlockPos spot(ServerLevel level, Blueprint blueprint, BuilderData.Job job, int role, Villager worker) {
        var reserved=new HashSet<BlockPos>();
        for(int previous=0;previous<role;previous++)
            candidates(level,blueprint,job,previous,worker).stream().filter(reserved::add).findFirst();
        return candidates(level,blueprint,job,role,worker).stream().filter(pos->!reserved.contains(pos)).findFirst().orElse(null);
    }

    /** Only approaches the role's stand. An obstruction can replace it, never the next build target. */
    static boolean takeStand(ServerLevel level, BuilderData data, BuilderData.Job job, Blueprint blueprint,
                             int role, Villager worker) {
        var id=worker.getUUID();
        var feet=job.standingPosition(id);
        if (feet!=null&&!inShell(job,blueprint,feet,role)) {
            job.stands.remove(id);
            job.standRetry.remove(id);
            job.standBlockedSince.remove(id);
            FarmerLogistics.stopRoute(worker);
            data.setDirty();
            feet=null;
        }
        if (atStand(level,job,worker)) {
            job.standRetry.remove(id);
            job.standBlockedSince.remove(id);
            if (!worker.getNavigation().isDone() || worker.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET))
                FarmerLogistics.stopRoute(worker);
            faceNorth(role,worker);
            return true;
        }
        if (!worker.isOnGround() || (worker.isNoAi() && feet!=null)) return false;
        long now=level.getGameTime();
        if (feet!=null && standingAt(level,worker,feet)!=null) {
            if (worker.blockPosition().equals(feet)) {
                centerWorker(worker,feet);
                job.standBlockedSince.remove(id);
                return false;
            }
            var destination=feet;
            int travel=BakerWork.withLongPathSearch(worker,()->FarmerLogistics.approachWalkableCell(level,worker,destination));
            if (travel==1) {
                centerWorker(worker,feet);
                job.standBlockedSince.remove(id);
            }
            if (travel>=0) {
                if(!worker.getNavigation().isDone())job.standBlockedSince.remove(id);
                return false;
            }
            // Navigation may briefly reject a path when another villager crosses it.
            // Keep the same stand across those misses and the route's retry delay.
            long blocked=job.standBlockedSince.computeIfAbsent(id,ignored->now);
            if (now-blocked<LOST_ROUTE_GRACE) return false;
        }
        if (job.standRetry.getOrDefault(id,0L)>now) return false;
        job.standRetry.put(id,now+20);
        var choices=candidates(level,blueprint,job,role,worker);
        choices.removeIf(pos->claimed(data,job,id,pos)||occupied(level,worker,pos));
        if (choices.isEmpty()) return unavailableStand(job,id,now);
        // For an existing but obstructed approach, retain the saved cell until an alternative is reachable.
        if (feet!=null) choices.remove(feet);
        if (choices.isEmpty()) return unavailableStand(job,id,now);
        var preferred=choices.iterator().next();
        var selected=preferred;
        if (!worker.blockPosition().equals(preferred)) {
            WorkplaceVisits.allowSupplyVisit(worker);
            var navigation=worker.getNavigation();
            int south=job.origin.getZ()+outside(blueprint.transformedSize(job.rotation),FRONT);
            var frontChoices=new LinkedHashSet<>(choices);
            frontChoices.removeIf(pos->pos.getZ()!=south);
            var path=findStandPath(worker,frontChoices);
            if(path==null){
                choices.removeAll(frontChoices);
                path=findStandPath(worker,choices);
            }
            if(path==null)return unavailableStand(job,id,now);
            selected=path.getTarget();
            navigation.moveTo(path,1.12);
        }
        job.stands.put(id,selected);
        job.standBlockedSince.remove(id);
        data.setDirty();
        if(!atStand(level,job,worker))return false;
        faceNorth(role,worker);
        return true;
    }

    private static boolean unavailableStand(BuilderData.Job job,UUID worker,long now){
        job.standBlockedSince.putIfAbsent(worker,now-LOST_ROUTE_GRACE);
        return false;
    }

    static String standStatus(BuilderData.Job job,Villager worker,long now,String approaching){
        var blocked=job.standBlockedSince.get(worker.getUUID());
        return blocked!=null&&now-blocked>=LOST_ROUTE_GRACE?"Acesso bloqueado.":approaching;
    }

    private static Path findStandPath(Villager worker,LinkedHashSet<BlockPos> choices){
        if(choices.isEmpty())return null;
        var navigation=worker.getNavigation();
        var preferred=choices.iterator().next();
        var path=BakerWork.withLongPathSearch(worker,()->navigation.createPath(preferred,0));
        if(path!=null&&path.canReach()&&preferred.equals(path.getTarget()))return path;
        if(choices.size()==1)return null;
        path=BakerWork.withLongPathSearch(worker,()->navigation.createPath(choices,0));
        return path!=null&&path.canReach()&&choices.contains(path.getTarget())?path:null;
    }

    private static void faceNorth(int role,Villager worker){
        if(role!=0)return;
        float yaw=Direction.NORTH.toYRot();
        worker.setYRot(yaw);
        worker.setYBodyRot(yaw);
        worker.setYHeadRot(yaw);
        worker.getLookControl().setLookAt(worker.getX(),worker.getEyeY(),worker.getZ()-1,30F,30F);
    }

    private static void centerWorker(Villager worker, BlockPos feet) {
        var center=Vec3.atBottomCenterOf(feet);
        worker.getNavigation().stop();
        worker.getMoveControl().setWantedPosition(center.x,center.y,center.z,.35);
    }

    private static boolean occupied(ServerLevel level,Villager worker,BlockPos pos) {
        var stand=Vec3.atBottomCenterOf(pos);
        var box=worker.getBoundingBox().move(stand.subtract(worker.position())).deflate(.02);
        return !level.getEntities(worker,box,entity->entity.isAlive()&&entity.isPickable()).isEmpty();
    }

    private static boolean claimed(BuilderData data, BuilderData.Job job, UUID worker, BlockPos candidate) {
        return data.jobs.values().stream().filter(other->!other.cancelled&&!other.verified&&job.dimension.equals(other.dimension))
                .anyMatch(other->other.stands.entrySet().stream()
                    .anyMatch(entry->!(job==other&&worker.equals(entry.getKey()))&&candidate.equals(entry.getValue())));
    }

    private static LinkedHashSet<BlockPos> candidates(ServerLevel level, Blueprint blueprint, BuilderData.Job job,
                                                       int role, Villager worker) {
        var result=new LinkedHashSet<BlockPos>();
        var size=blueprint.transformedSize(job.rotation);
        int lane=switch(role){case 1->-1;case 2->1;case 3->2;default->0;};
        addSide(result,level,worker,job,size,FRONT,lane,true);
        if(role!=0){
            addSide(result,level,worker,job,size,FRONT.getCounterClockWise(),0,false);
            addSide(result,level,worker,job,size,FRONT.getClockWise(),0,false);
        }
        return result;
    }

    static boolean inShell(BuilderData.Job job, Blueprint blueprint, BlockPos feet, int role) {
        if(feet==null)return false;
        var size=blueprint.transformedSize(job.rotation);
        int x=feet.getX()-job.origin.getX(), y=feet.getY()-job.origin.getY(), z=feet.getZ()-job.origin.getZ();
        if (y<-3 || y>2) return false;
        for (var oriented:List.of(FRONT,FRONT.getCounterClockWise(),FRONT.getClockWise())) {
            if(role==0&&oriented!=FRONT)continue;
            boolean eastWest=oriented.getAxis()==Direction.Axis.X;
            int along=eastWest?z:x;
            int across=eastWest?x:z;
            int length=eastWest?size.getZ():size.getX();
            int extra=oriented==FRONT?1:0;
            if (across==outside(size,oriented) && along>=-extra && along<length+extra) return true;
        }
        return false;
    }

    private static void addSide(LinkedHashSet<BlockPos> result, ServerLevel level, Villager worker, BuilderData.Job job,
                                BlockPos size, Direction side, int lane, boolean front) {
        boolean eastWest=side.getAxis()==Direction.Axis.X;
        int length=eastWest?size.getZ():size.getX();
        int outside=outside(size,side);
        int extra=front?1:0;
        int center=Math.max(-extra,Math.min(length+extra-1,(length-1)/2+lane));
        for (int offset=0;offset<2*(length+2*extra);offset++) {
            int along=center+(offset%2==0?-(offset/2):(offset+1)/2);
            if (along<-extra || along>=length+extra) continue;
            var base=job.origin.offset(eastWest?outside:along,0,eastWest?along:outside);
            for (int y:GRADE) {
                var feet=base.offset(0,y,0);
                if (standingAt(level,worker,feet)!=null) {
                    result.add(feet);
                    break;
                }
            }
        }
    }

    private static int outside(BlockPos size, Direction side) {
        if (side==Direction.NORTH || side==Direction.WEST) return -2;
        return (side.getAxis()==Direction.Axis.X?size.getX():size.getZ())+1;
    }

    static Vec3 standingAt(ServerLevel level,Villager worker,BlockPos feet){
        if(!level.hasChunkAt(feet)||level.isOutsideBuildHeight(feet.below())||level.isOutsideBuildHeight(feet.above())
                ||!level.getWorldBorder().isWithinBounds(feet))return null;
        for(var at:List.of(feet.below(),feet,feet.above())){
            var state=level.getBlockState(at);
            if(!state.getFluidState().isEmpty()||state.isBurning(level,at)||state.is(Blocks.MAGMA_BLOCK)
                    ||state.is(Blocks.POWDER_SNOW)||state.is(Blocks.CACTUS))return null;
        }
        var below=feet.below();
        var floor=level.getBlockState(below);
        if(floor.getBlock() instanceof FenceBlock||floor.getBlock() instanceof WallBlock
                ||!floor.isFaceSturdy(level,below,Direction.UP))return null;
        var stand=Vec3.atBottomCenterOf(feet);
        var body=worker.getBoundingBox().move(stand.subtract(worker.position())).deflate(.01);
        return level.getBlockCollisions(worker,body).iterator().hasNext()?null:stand;
    }

    static boolean leavesExit(ServerLevel level,Villager worker,List<BlockPos> filled){
        var start=worker.blockPosition();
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

    private BuilderAccess() {}
}
