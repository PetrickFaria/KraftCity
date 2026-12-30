package br.com.kraftcity.military;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.ResidentialRoutes;
import br.com.kraftcity.employment.WorkerGates;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.ArrayList;
import java.util.Comparator;
import net.minecraft.server.level.ServerLevel;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class MilitaryArea {
    private static final java.util.function.Predicate<Vec3> UNRESTRICTED=point->true;
    private static final java.util.function.Predicate<Path> ANY_WALKING_PATH=path->true;
    private static final Map<Villager,Map<BlockPos,Long>> FAILED_ROUTES=new WeakHashMap<>();
    private static final Map<Villager,Long> RESIDENCE_RETRY=new WeakHashMap<>();
    private static final Map<Villager,Long> GUARD_RETRY=new WeakHashMap<>();

    static void clearRoutes(Villager soldier){
        FAILED_ROUTES.remove(soldier);
        RESIDENCE_RETRY.remove(soldier);
        GUARD_RETRY.remove(soldier);
    }
    static final double WALK=.5;
    static final double CHASE=.75;
    private final AABB bounds;

    MilitaryArea(EmploymentData.Station station){
        this(boundsAt(station.pos));
    }

    MilitaryArea(AABB bounds){
        this.bounds=bounds;
    }

    static AABB boundsAt(BlockPos post){
        return AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(post)).inflate(50,15,50);
    }

    AABB bounds(){return bounds;}

    boolean contains(Vec3 point){return bounds.contains(point);}
    boolean intersects(AABB area){return bounds.intersects(area);}

    Vec3 nearest(Vec3 point){
        return new Vec3(Math.max(bounds.minX+.5,Math.min(bounds.maxX-.5,point.x)),
            Math.max(bounds.minY,Math.min(bounds.maxY-1,point.y)),
            Math.max(bounds.minZ+.5,Math.min(bounds.maxZ-.5,point.z)));
    }

    Vec3 limit(Villager soldier,Vec3 movement){
        var origin=soldier.position();
        if(!contains(origin)||contains(origin.add(movement)))return movement;
        var next=origin.add(movement);
        var bounded=new Vec3(Math.max(bounds.minX,Math.min(bounds.maxX-.001,next.x))-origin.x,
            Math.max(bounds.minY,Math.min(bounds.maxY-.001,next.y))-origin.y,
            Math.max(bounds.minZ,Math.min(bounds.maxZ-.001,next.z))-origin.z);
        if(movement.y>=bounded.y)return bounded;
        // Let the collision solver record contact with a floor at the lower military boundary.
        // Clamping downward movement exactly to zero leaves ground navigation airborne.
        var floorProbe=soldier.getBoundingBox().move(bounded.x,bounded.y-.02,bounded.z);
        if(soldier.level().getBlockCollisions(soldier,floorProbe).iterator().hasNext())
            return new Vec3(bounded.x,Math.max(movement.y,bounded.y-.02),bounded.z);
        return bounded;
    }

    boolean leaveGuardPost(BlockPos post,Villager soldier,Vec3 target){
        var position=soldier.position();
        if(Math.abs(position.y-post.getY())<.15)return bypassGuardPost(post,soldier,target);
        var center=Vec3.atBottomCenterOf(post.above());
        var offset=target.subtract(center);
        if(Math.abs(position.y-center.y)>.1||Math.abs(position.x-center.x)>.8
            ||Math.abs(position.z-center.z)>.8||offset.horizontalDistanceSqr()<1)return false;

        // A long path can skip the descent node and point back through the post.
        // Step toward an open landing before asking the navigator for that path.
        var facing=Direction.getApproximateNearest(offset.x,0,offset.z);
        var landing=post.relative(facing);
        var floor=landing.below();
        var landingPoint=Vec3.atBottomCenterOf(landing);
        var step=landingPoint.add(0,1,0);
        var level=soldier.level();
        if(!contains(step)||!contains(landingPoint)||!level.hasChunkAt(landing)
            ||!level.getBlockState(floor).isFaceSturdy(level,floor,Direction.UP)
            ||!level.noCollision(soldier,soldier.getBoundingBox().move(step.subtract(position)))
            ||!level.noCollision(soldier,soldier.getBoundingBox().move(landingPoint.subtract(position))))return false;
        soldier.getNavigation().stop();
        soldier.getMoveControl().setWantedPosition(step.x,step.y,step.z,CHASE);
        return true;
    }

    private boolean bypassGuardPost(BlockPos post,Villager soldier,Vec3 target){
        var center=Vec3.atBottomCenterOf(post);
        var origin=soldier.position();
        var offset=origin.subtract(center);
        if(offset.horizontalDistanceSqr()>4)return false;
        var side=Direction.getApproximateNearest(offset.x,0,offset.z);
        var targetOffset=target.subtract(center);
        if(targetOffset.x*side.getStepX()+targetOffset.z*side.getStepZ()>=0)return false;
        var clearance=AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(post)).inflate(soldier.getBbWidth()/2,0,soldier.getBbWidth()/2);
        var from=origin.add(0,.1,0);
        if(!clearance.contains(from)&&clearance.clip(from,target.add(0,.1,0)).isEmpty())return false;
        var corner=post.relative(side);
        var turn=side.getClockWise();
        if(targetOffset.x*turn.getStepX()+targetOffset.z*turn.getStepZ()<0)turn=turn.getOpposite();
        return move(soldier,Vec3.atBottomCenterOf(corner.relative(turn)),CHASE)
            ||move(soldier,Vec3.atBottomCenterOf(corner.relative(turn.getOpposite())),CHASE);
    }

    boolean leaveResidence(ServerLevel level,EmploymentData.Station station,Villager soldier){
        var home=ResidenceData.get(level).owner(soldier.getUUID());
        if(home==null||!home.dimension.equals(level.dimension())||home.contains(station.pos.above())){
            finishResidenceExit(station);
            return false;
        }
        if(level.getGameTime()<RESIDENCE_RETRY.getOrDefault(soldier,0L))return true;
        if(station.military.contains("guard_residence_exit")&&station.military.contains("guard_residence_gate")){
            var exit=BlockPos.of(station.military.getLongOr("guard_residence_exit", 0L));
            var gate=BlockPos.of(station.military.getLongOr("guard_residence_gate", 0L));
            if(soldier.distanceToSqr(Vec3.atBottomCenterOf(exit))<=.5){
                finishResidenceExit(station);
                return false;
            }
            if(crossResidencePassage(level,soldier,new ResidenceExit(gate,exit)))return true;
            station.military.remove("guard_residence_exit");
            station.military.remove("guard_residence_gate");
        }
        if(!home.contains(soldier.blockPosition())){
            finishResidenceExit(station);
            return false;
        }
        int radius=home.size/2+1;
        var exits=new ArrayList<ResidenceExit>();
        // A perimeter can stand one block outside the residential preview.
        for(var cell:BlockPos.betweenClosed(home.pos.offset(-radius,-1,-radius),home.pos.offset(radius,home.height(),radius))){
            if(!level.hasChunkAt(cell))continue;
            var block=level.getBlockState(cell);
            if(!(block.getBlock() instanceof FenceGateBlock)
                    &&(!(block.getBlock() instanceof DoorBlock)||block.getValue(DoorBlock.HALF)!=DoubleBlockHalf.LOWER
                        ||!block.is(net.minecraft.tags.BlockTags.WOODEN_DOORS)))continue;
            var face=block.getValue(BlockStateProperties.HORIZONTAL_FACING);
            int projection=(cell.getX()-home.pos.getX())*face.getStepX()
                    +(cell.getZ()-home.pos.getZ())*face.getStepZ();
            if(projection==0)continue;
            var exit=cell.relative(projection>0?face:face.getOpposite(),2);
            if(!level.hasChunkAt(exit)||!level.noCollision(soldier,
                    soldier.getBoundingBox().move(Vec3.atBottomCenterOf(exit).subtract(soldier.position()))))continue;
            if(!level.getBlockState(exit.below()).isFaceSturdy(level,exit.below(),Direction.UP))continue;
            exits.add(new ResidenceExit(cell.immutable(),exit));
        }
        exits.sort(Comparator.comparingDouble(exit->soldier.distanceToSqr(Vec3.atBottomCenterOf(exit.gate()))));
        for(var exit:exits){
            if(!crossResidencePassage(level,soldier,exit))continue;
            station.military.putLong("guard_residence_exit",exit.outside().asLong());
            station.military.putLong("guard_residence_gate",exit.gate().asLong());
            station.setChanged();
            return true;
        }
        // A passage in the preview can belong to a different floor or enclosure.
        // Try a physical route to the same post before retrying inaccessible gates.
        var post = station.pos.above();
        if (returnFromMeal(soldier, post, CHASE)
                || br.com.kraftcity.employment.ResidentialLadderRoute.leaveForMilitaryDuty(level, soldier, post, CHASE)
                || exits.isEmpty()) {
            finishResidenceExit(station);
            return false;
        }
        // Waking can temporarily leave the ground navigator unable to start. Keep the
        // exit pending and retry once it has a stable starting node.
        RESIDENCE_RETRY.put(soldier,level.getGameTime()+10);
        return true;
    }

    private record ResidenceExit(BlockPos gate,BlockPos outside){}

    private boolean crossResidencePassage(ServerLevel level,Villager soldier,ResidenceExit exit){
        var gate=exit.gate();
        var outside=Vec3.atBottomCenterOf(exit.outside());
        var outward=Direction.getApproximateNearest(outside.x-gate.getX()-.5,0,outside.z-gate.getZ()-.5);
        var navigation=soldier.getNavigation();
        if(!navigation.isDone()&&exit.outside().equals(navigation.getTargetPos()))
            return moveInResidence(soldier,exit.outside());
        if(soldier.distanceToSqr(Vec3.atCenterOf(gate))<=6.25&&WorkerGates.openGuardPassage(level,soldier,gate)
                &&moveInResidence(soldier,exit.outside()))return true;
        return moveInResidence(soldier,gate.relative(outward.getOpposite()));
    }

    private boolean moveInResidence(Villager soldier,BlockPos target){
        var navigation=soldier.getNavigation();
        var current=navigation.getPath();
        if(navigation.isInProgress()&&current!=null&&target.equals(current.getTarget())
                &&permits(current)&&loaded(soldier,current)){
            navigation.setSpeedModifier(CHASE);
            return true;
        }
        ensureGroundContact(soldier);
        navigation.setMaxVisitedNodesMultiplier(4);
        try{
            var path=navigation.createPath(target,0,36);
            return path!=null&&path.canReach()&&permits(path)&&loaded(soldier,path)&&navigation.moveTo(path,CHASE);
        }finally{
            navigation.resetMaxVisitedNodesMultiplier();
        }
    }

    private static void finishResidenceExit(EmploymentData.Station station){
        station.military.putBoolean("guard_exit_checked",true);
        station.military.remove("guard_residence_exit");
        station.military.remove("guard_residence_gate");
        station.setChanged();
    }

    boolean approach(Villager soldier,Vec3 destination,double speed){
        var target=nearest(destination);
        if(move(soldier,target,speed))return true;
        var toSoldier=soldier.position().subtract(target);
        if(toSoldier.lengthSqr()<.01)return false;
        var direction=toSoldier.normalize();
        for(int step=2;step<=6;step+=2){
            var next=nearest(target.add(direction.scale(step)));
            if(move(soldier,next,speed)||move(soldier,nearest(next.add(0,1,0)),speed))return true;
        }
        var side=new Vec3(-direction.z,0,direction.x).scale(3);
        if(move(soldier,nearest(target.add(side)),speed)||move(soldier,nearest(target.subtract(side)),speed))return true;
        return false;
    }

    boolean returnFromMeal(Villager soldier,BlockPos post,double speed){
        var navigation=soldier.getNavigation();
        var current = navigation.getPath();
        if (!navigation.isDone() && post.equals(navigation.getTargetPos()) && current.canReach() && loaded(soldier, current)) return true;
        if(!soldier.level().hasChunkAt(post))return false;
        ensureGroundContact(soldier);
        var path=route(soldier,post);
        if(path==null||!path.canReach()||!loaded(soldier,path))return false;
        br.com.kraftcity.employment.ResidentWorkplaceRoutes.authorizeResidentialTransit(path);
        return navigation.moveTo(path,speed);
    }

    boolean returnToGuard(Villager soldier,BlockPos post,double speed){
        var navigation=soldier.getNavigation();
        long now=soldier.level().getGameTime();
        var current = navigation.getPath();
        if (!navigation.isDone() && post.equals(navigation.getTargetPos()) && current.canReach() && loaded(soldier, current)) return true;
        if(now<GUARD_RETRY.getOrDefault(soldier,Long.MIN_VALUE))return false;
        // Vanilla can retain the intended target on a partial route whose end is a wall.
        if (!navigation.isDone() && post.equals(navigation.getTargetPos())) navigation.stop();
        if(move(soldier,Vec3.atBottomCenterOf(post),speed)){
            GUARD_RETRY.remove(soldier);
            return true;
        }
        GUARD_RETRY.put(soldier,now+10+Math.floorMod(soldier.getId(),7));
        return false;
    }

    boolean permits(Path path){
        if(path==null||!contains(Vec3.atBottomCenterOf(path.getTarget())))return false;
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++)
            if(!contains(Vec3.atBottomCenterOf(path.getNode(i).asBlockPos())))return false;
        return true;
    }

    boolean permitsApproach(Path path, Vec3 origin) {
        if (contains(origin)) return permits(path);
        if (path==null || !contains(Vec3.atBottomCenterOf(path.getTarget()))) return false;
        boolean entered = false;
        for (int index=path.getNextNodeIndex();index<path.getNodeCount();index++) {
            if (contains(Vec3.atBottomCenterOf(path.getNode(index).asBlockPos()))) entered=true;
            else if (entered) return false;
        }
        return entered;
    }

    boolean canReach(Villager soldier,Vec3 destination){
        var position=BlockPos.containing(destination);
        if(!contains(destination)||!soldier.level().hasChunkAt(position))return false;
        ensureGroundContact(soldier);
        var path=route(soldier,position);
        return path!=null&&path.canReach()&&permits(path)&&loaded(soldier,path);
    }

    boolean startPatrol(ServerLevel level, Villager soldier, BlockPos post) {
        // Check the nearest connected street level first when leaving a raised platform.
        if (soldier.getBlockY() < post.getY()) {
            for (var direction : Direction.Plane.HORIZONTAL) {
                var street = soldier.blockPosition().relative(direction, 4);
                if (patrol(level, soldier, Vec3.atBottomCenterOf(street))) return true;
            }
        }
        for (int drop = 1; drop <= 8; drop++) {
            for (var direction : Direction.Plane.HORIZONTAL) {
                var street = post.below(drop).relative(direction, 5);
                if (patrol(level, soldier, Vec3.atBottomCenterOf(street))) return true;
            }
        }
        return false;
    }

    boolean patrol(ServerLevel level,Villager soldier,Vec3 destination){
        var pos=BlockPos.containing(destination);
        if(!contains(destination)||!level.hasChunkAt(pos)||ResidentialRoutes.inside(level,pos))return false;
        ensureGroundContact(soldier);
        var path=route(soldier,pos);
        return path!=null&&path.canReach()&&permits(path)&&loaded(soldier,path)
            &&!ResidentialRoutes.inside(level,path.getTarget())
            &&!ResidentialRoutes.entersResidence(level,soldier.blockPosition(),path)
            &&soldier.getNavigation().moveTo(path,WALK);
    }

    boolean move(Villager soldier,Vec3 destination,double speed){
        return move(soldier,destination,speed,UNRESTRICTED);
    }

    boolean walkToGuardDiscard(Villager guard,Vec3 destination){
        return move(guard,destination,WALK,UNRESTRICTED,path->{
            if(!path.canReach())return false;
            int previousY=guard.getBlockY();
            // An abrupt drop can be accepted by the ground navigator even though a guard
            // standing on the top of a narrow post cannot take its first step onto that route.
            for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++){
                int y=path.getNode(i).y;
                if(previousY-y>1)return false;
                previousY=y;
            }
            return true;
        });
    }

    boolean move(Villager soldier,Vec3 destination,double speed,java.util.function.Predicate<Vec3> allowed){
        return move(soldier,destination,speed,allowed,ANY_WALKING_PATH);
    }

    private boolean move(Villager soldier,Vec3 destination,double speed,java.util.function.Predicate<Vec3> allowed,
                         java.util.function.Predicate<Path> permittedPath){
        if(!contains(destination)||!allowed.test(destination))return false;
        var pos=BlockPos.containing(destination);
        if(!soldier.level().hasChunkAt(pos))return false;
        var navigation=soldier.getNavigation();
        var current=navigation.getPath();
        if(!navigation.isDone()&&current!=null&&pos.equals(current.getTarget())&&permittedPath.test(current)&&loaded(soldier,current)
            &&safeNodes(current,soldier.position(),allowed)&&(permits(current)||!contains(soldier.position())&&enters(current))){
            navigation.setSpeedModifier(speed);
            return true;
        }
        ensureGroundContact(soldier);
        Path path=route(soldier,pos);
        return path!=null&&path.canReach()&&permittedPath.test(path)&&loaded(soldier,path)&&safeNodes(path,soldier.position(),allowed)&&(permits(path)||!contains(soldier.position())&&enters(path))
            &&navigation.moveTo(path,speed);
    }
    private static Path route(Villager soldier,BlockPos destination){
        var navigation=soldier.getNavigation();
        int distance=(int)Math.ceil(soldier.position().distanceTo(Vec3.atBottomCenterOf(destination)));
        if(distance<=12)return navigation.createPath(destination,0);
        var failed=FAILED_ROUTES.computeIfAbsent(soldier,worker->new HashMap<>());
        long now=soldier.level().getGameTime();
        failed.values().removeIf(time->time<=now);
        if(failed.containsKey(destination))return null;
        var requested=destination;
        // The standard walking navigator normalizes the destination's height before searching.
        var level=soldier.level();
        if(level.getBlockState(destination).isAir()){
            while(destination.getY()>level.getMinY()&&level.getBlockState(destination.below()).isAir())
                destination=destination.below();
        }else{
            while(destination.getY()<(level.getMaxY() + 1)-1&&level.getBlockState(destination).isSolid())
                destination=destination.above();
        }
        // Vanilla's default range can discard a valid distant destination before examining its path.
        navigation.setMaxVisitedNodesMultiplier(4F);
        try{
            var path=navigation.createPath(destination,0,Math.min(160,distance+24));
            if(path==null||!path.canReach()||!loaded(soldier,path))failed.put(requested,now+10);
            return path;
        }finally{
            navigation.resetMaxVisitedNodesMultiplier();
        }
    }

    private static boolean loaded(Villager soldier,Path path){
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++)
            if(!soldier.level().hasChunkAt(path.getNode(i).asBlockPos()))return false;
        return true;
    }

    private static boolean safeNodes(Path path,Vec3 start,java.util.function.Predicate<Vec3> allowed){
        if(path==null)return false;
        if(allowed==UNRESTRICTED)return true;
        var previous=start;
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++){
            var next=Vec3.atBottomCenterOf(path.getNode(i).asBlockPos());
            int samples=Math.max(1,(int)Math.ceil(previous.distanceTo(next)*2));
            for(int step=1;step<=samples;step++)
                if(!allowed.test(previous.lerp(next,(double)step/samples)))return false;
            previous=next;
        }
        return true;
    }

    static void ensureGroundContact(Villager soldier){
        br.com.kraftcity.employment.ResidentialLadderRoute.confirmFooting(soldier);
    }

    private boolean enters(Path path){
        if(!contains(Vec3.atBottomCenterOf(path.getTarget())))return false;
        boolean entered=false;
        double previousDistance=Double.POSITIVE_INFINITY;
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++){
            var point=Vec3.atBottomCenterOf(path.getNode(i).asBlockPos());
            if(contains(point))entered=true;
            else{
                double distance=point.distanceToSqr(nearest(point));
                if(entered||distance>previousDistance+1e-5)return false;
                previousDistance=distance;
            }
        }
        return entered;
    }
}
