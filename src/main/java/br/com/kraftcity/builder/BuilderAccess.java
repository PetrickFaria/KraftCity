package br.com.kraftcity.builder;

import br.com.kraftcity.commerce.BakerWork;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.ResidentialLadderRoute;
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
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class BuilderAccess {
    private static final int EXIT_BUDGET=160;
    private static final double ARRIVAL_SQUARED=.16;
    private static final int LOST_ROUTE_GRACE=100;
    private static final int[] GRADE={0,1,-1,2,-2,-3};

    static boolean atStand(ServerLevel level, BuilderData.Job job, Villager worker) {
        var feet=job.stands.get(worker.getUUID());
        if (feet==null || !worker.onGround() || worker.isInWater() || worker.isInLava()) return false;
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
            faceWork(worker,role);
            return true;
        }
        if (ResidentialLadderRoute.tick(level,worker,Employment.WORK_SPEED)) return false;
        if (!worker.onGround() || (worker.isNoAi() && feet!=null)) return false;
        long now=level.getGameTime();
        if (feet!=null && standingAt(level,worker,feet)!=null) {
            if (worker.blockPosition().equals(feet)) {
                centerWorker(worker,feet);
                job.standBlockedSince.remove(id);
                return false;
            }
            var destination=feet;
            int travel=BakerWork.withLongPathSearch(worker,()->FarmerLogistics.withProfessionalPace(worker,()->FarmerLogistics.approachWalkableCell(level,worker,destination)));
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
            var path=findStandPath(level,worker,choices);
            if(path==null){
                if(!ResidentialLadderRoute.start(level,worker,preferred,Employment.WORK_SPEED))
                    return unavailableStand(job,id,now);
            }else{
                if(!FarmerLogistics.startProfessionalWalkableRoute(level,worker,path))return unavailableStand(job,id,now);
                selected=path.getTarget();
            }
        }
        job.stands.put(id,selected);
        job.standBlockedSince.remove(id);
        data.setDirty();
        if(!atStand(level,job,worker))return false;
        faceWork(worker,role);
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

    private static Path findStandPath(ServerLevel level,Villager worker,LinkedHashSet<BlockPos> choices){
        var navigation=worker.getNavigation();
        var remaining=new LinkedHashSet<>(choices);
        var preferred=remaining.iterator().next();
        var path=BakerWork.withLongPathSearch(worker,()->navigation.createPath(preferred,0));
        if(usableStandPath(level,worker,path)&&preferred.equals(path.getTarget()))return path;
        remaining.remove(preferred);
        for(int attempts=0;attempts<4&&!remaining.isEmpty();attempts++){
            path=BakerWork.withLongPathSearch(worker,()->navigation.createPath(remaining,0));
            if(path==null||!path.canReach()||!remaining.remove(path.getTarget()))break;
            if(usableStandPath(level,worker,path))return path;
        }
        return null;
    }

    private static boolean usableStandPath(ServerLevel level,Villager worker,Path path){
        return path!=null&&path.canReach()&&FarmerLogistics.walkableRoute(level,worker,path);
    }

    private static void faceWork(Villager worker,int role){
        var facing=workSide(role).getOpposite();
        float yaw=facing.toYRot();
        worker.setYRot(yaw);
        worker.setYBodyRot(yaw);
        worker.setYHeadRot(yaw);
        worker.getLookControl().setLookAt(worker.getX()+facing.getStepX(),worker.getEyeY(),worker.getZ()+facing.getStepZ(),30F,30F);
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

    static Direction workSide(int role){
        return switch(role){case 1->Direction.EAST;case 2->Direction.WEST;case 3->Direction.NORTH;default->Direction.SOUTH;};
    }

    private static LinkedHashSet<BlockPos> candidates(ServerLevel level,Blueprint blueprint,BuilderData.Job job,
                                                       int role,Villager worker){
        var result=new LinkedHashSet<BlockPos>();
        var size=blueprint.transformedSize(job.rotation);
        var side=workSide(role);
        boolean eastWest=side.getAxis()==Direction.Axis.X;
        int length=eastWest?size.getZ():size.getX();
        int across=outside(size,side);
        int center=(length-1)/2;
        for(int offset=0;offset<2*(length+2);offset++){
            int along=center+(offset%2==0?-offset/2:(offset+1)/2);
            if(along<-1||along>length)continue;
            var column=job.origin.offset(eastWest?across:along,0,eastWest?along:across);
            for(int y:GRADE){
                var feet=column.offset(0,y,0);
                if(standingAt(level,worker,feet)!=null)result.add(feet);
            }
        }
        return result;
    }

    static boolean inShell(BuilderData.Job job,Blueprint blueprint,BlockPos feet,int role){
        if(feet==null||role<0||role>=4)return false;
        var size=blueprint.transformedSize(job.rotation);
        var side=workSide(role);
        boolean eastWest=side.getAxis()==Direction.Axis.X;
        var relative=feet.subtract(job.origin);
        int along=eastWest?relative.getZ():relative.getX();
        int across=eastWest?relative.getX():relative.getZ();
        int length=eastWest?size.getZ():size.getX();
        return relative.getY()>=-3&&relative.getY()<=2&&along>=-1&&along<=length
            &&across==outside(size,side);
    }

    private static int outside(BlockPos size,Direction side){
        return switch(side){case EAST->size.getX()+1;case SOUTH->size.getZ()+1;default->-2;};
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
                if(filled.stream().anyMatch(pos->body.intersects(AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(pos)))))continue;
                if(gate)return true;
                // A landing can have room to stand while a ceiling blocks the actual step.
                var crossing=new Vec3((from.x+stand.x)*.5,Math.max(from.y,stand.y),(from.z+stand.z)*.5);
                var swept=worker.getBoundingBox().move(crossing.subtract(worker.position())).deflate(.02);
                if(level.getBlockCollisions(worker,swept).iterator().hasNext()
                        ||filled.stream().anyMatch(pos->swept.intersects(AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(pos)))))continue;
                visited.add(to);
                queue.add(to);
            }
        }
        return false;
    }

    private BuilderAccess() {}
}
