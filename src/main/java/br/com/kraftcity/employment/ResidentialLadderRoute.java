package br.com.kraftcity.employment;

import br.com.kraftcity.commerce.BakerWork;
import br.com.kraftcity.industry.FarmerLogistics;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** Connects two ordinary walking routes through a physically accessible residential ladder. */
public final class ResidentialLadderRoute {
    private static final int SEARCH_INTERVAL = 60;
    private static final int MAX_SHAFT = 64;
    private static final Map<Villager, Route> ROUTES = new WeakHashMap<>();
    private static final Map<Villager, Long> NEXT_SEARCH = new WeakHashMap<>();
    private static final Map<Villager, Commute> COMMUTES = new WeakHashMap<>();

    private enum Stage { APPROACH, MOUNT, CLIMB, EXIT }

    private record Access(BlockPos entrance, BlockPos start, BlockPos end, BlockPos exit) {}
    private record Commute(BlockPos destination, Path path, long retryAt) {}

    private static final class Route {
        final Access access;
        Stage stage;
        Vec3 lastPosition;
        long lastMove;
        long lastTick = Long.MIN_VALUE;

        Route(Access access, Stage stage, Villager worker, long now){
            this.access=access;
            this.stage=stage;
            lastPosition=worker.position();
            lastMove=now;
        }
    }

    private ResidentialLadderRoute(){}

    public static boolean active(Villager worker){return ROUTES.containsKey(worker);}

    public static void confirmFooting(Villager resident){
        if(!resident.isOnGround()&&Math.abs(resident.getDeltaMovement().y)<.08
                &&!resident.level.noCollision(resident,resident.getBoundingBox().move(0,-.02,0)))resident.setOnGround(true);
    }

    public static boolean walkingOut(Villager worker, BlockPos destination){
        var commute=COMMUTES.get(worker);
        return commute!=null&&destination.equals(commute.destination)&&commute.path!=null
                &&worker.getNavigation().getPath()==commute.path&&!commute.path.isDone();
    }

    /** A commute can go around the building before it heads toward the post. */
    public static boolean leaveForWork(ServerLevel level,Villager worker,BlockPos destination,double speed){
        if(walkingOut(worker,destination)||tick(level,worker,speed))return true;
        confirmFooting(worker);
        var home=ResidenceData.get(level).owner(worker.getUUID());
        if(home==null||!home.dimension.equals(level.dimension())||!level.hasChunkAt(home.pos)
                ||home.contains(destination)||!level.hasChunkAt(destination)||!worker.isOnGround())return false;
        long now=level.getGameTime();
        var commute=COMMUTES.get(worker);
        if(commute!=null&&destination.equals(commute.destination)&&now<commute.retryAt)
            return start(level,worker,destination,speed);
        var distance=worker.position().distanceTo(Vec3.atBottomCenterOf(destination));
        if(distance>128)return false;
        // PathFinder bounds the travelled route length, including the trip out of
        // the building and around its walls.
        var path=walkingPath(worker,Set.of(destination),(int)Math.ceil(distance)+48);
        if(path!=null&&path.canReach()&&FarmerLogistics.walkableRoute(level,worker,path)
                &&worker.getNavigation().moveTo(path,speed)){
            worker.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
            COMMUTES.put(worker,new Commute(destination.immutable(),path,now+20));
            return true;
        }
        COMMUTES.put(worker,new Commute(destination.immutable(),null,now+SEARCH_INTERVAL));
        if(start(level,worker,destination,speed))return true;
        com.mojang.logging.LogUtils.getLogger().debug("Resident {} at {} found no walking or residential ladder route to {}",
                worker.getUUID(),worker.blockPosition(),destination);
        return false;
    }

    public static Path walkingPath(Villager worker,Set<BlockPos> destinations,float range){
        var navigation=worker.getNavigation();
        navigation.setMaxVisitedNodesMultiplier(5);
        try{
            return ((br.com.residenciasaldeoes.mixin.ResidentialNavigationInvoker)navigation)
                    .kraftcity$residentialPath(destinations,8,false,0,range);
        }finally{
            navigation.resetMaxVisitedNodesMultiplier();
        }
    }

    public static boolean approachingLanding(Villager worker,BlockPos target){
        var route=ROUTES.get(worker);
        return route!=null&&route.stage==Stage.APPROACH&&route.access.entrance.equals(target);
    }

    public static boolean start(ServerLevel level,Villager worker,BlockPos destination,double speed){
        var current=worker.blockPosition();
        var home=ResidenceData.get(level).owner(worker.getUUID());
        if(home==null||!home.dimension.equals(level.dimension())||!level.hasChunkAt(home.pos)
                ||worker.isNoAi()||worker.isSleeping()||worker.isPassenger()||!level.hasChunkAt(destination))return false;
        boolean toHome=home.contains(destination);
        boolean onLadder=ladder(level,current);
        int radius=home.size/2+6;
        if(toHome){
            if(destination.getY()-current.getY()<3&&!onLadder)return false;
        }else if(Math.abs(current.getX()-home.pos.getX())>radius||Math.abs(current.getZ()-home.pos.getZ())>radius
                ||(!onLadder&&(Math.abs(current.getY()-home.pos.getY()-1)>1||current.getY()-destination.getY()<3)))return false;
        long now=level.getGameTime();
        if(now<NEXT_SEARCH.getOrDefault(worker,0L))return false;
        NEXT_SEARCH.put(worker,now+SEARCH_INTERVAL);
        if(!onLadder)confirmFooting(worker);

        int upperY=toHome?destination.getY():home.pos.getY()+1;
        var routes=new ArrayList<Access>();
        for(var cell:BlockPos.betweenClosed(home.pos.offset(-radius,upperY-home.pos.getY(),-radius),
                home.pos.offset(radius,upperY-home.pos.getY(),radius))){
            var top=cell.immutable();
            if(!ladder(level,top)||!clear(level,worker,top))continue;
            var bottom=top;
            while(top.getY()-bottom.getY()<MAX_SHAFT&&ladder(level,bottom.below())&&clear(level,worker,bottom.below()))
                bottom=bottom.below();
            if(top.getY()-bottom.getY()<3)continue;
            var upper=landings(level,worker,top);
            var lower=landings(level,worker,bottom);
            if(upper.isEmpty()||lower.isEmpty())continue;
            var end=toHome?top:bottom;
            var exits=toHome?upper:lower;
            var exit=exits.stream().min(Comparator.comparingDouble(pos->pos.distSqr(destination))).orElseThrow();
            if(onLadder&&current.getX()==top.getX()&&current.getZ()==top.getZ()
                    &&current.getY()>=bottom.getY()&&current.getY()<=top.getY()){
                ROUTES.put(worker,new Route(new Access(null,current,end,exit),Stage.CLIMB,worker,now));
                return true;
            }
            for(var entrance:toHome?lower:upper)
                routes.add(new Access(entrance,toHome?bottom:top,end,exit));
        }
        if(onLadder||!worker.isOnGround())return false;
        routes.sort(Comparator.<Access>comparingDouble(route->route.entrance.distToCenterSqr(worker.position()))
                .thenComparingDouble(route->route.exit.distSqr(destination)));
        return BakerWork.withLongPathSearch(worker,()->{
            for(var route:routes){
                if(worker.distanceToSqr(Vec3.atBottomCenterOf(route.entrance))<=.3){
                    ROUTES.put(worker,new Route(route,Stage.MOUNT,worker,now));
                    return true;
                }
                var path=ResidentWorkplaceRoutes.planResidentialApproach(worker,route.entrance);
                if(path!=null&&path.canReach()&&FarmerLogistics.walkableRoute(level,worker,path)
                        &&worker.getNavigation().moveTo(path,speed)){
                    worker.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
                    ROUTES.put(worker,new Route(route,Stage.APPROACH,worker,now));
                    return true;
                }
            }
            return false;
        });
    }

    public static boolean tick(ServerLevel level,Villager worker,double speed){
        var route=ROUTES.get(worker);
        if(route==null)return false;
        var access=route.access;
        long now=level.getGameTime();
        if(route.lastTick==now)return true;
        route.lastTick=now;
        if(worker.isSleeping()||worker.isPassenger()||worker.isNoAi()||worker.isInWaterOrBubble()
                ||!ladder(level,access.end)||!clear(level,worker,access.exit)){
            ROUTES.remove(worker);
            return false;
        }
        if(worker.position().distanceToSqr(route.lastPosition)>=.04){
            route.lastPosition=worker.position();
            route.lastMove=now;
        }
        if(now-route.lastMove>=100){
            ROUTES.remove(worker);
            return false;
        }
        if(route.stage==Stage.APPROACH){
            var center=Vec3.atBottomCenterOf(access.entrance);
            if(worker.distanceToSqr(center)>.3){
                if(worker.getNavigation().isDone()&&now%10==0)
                    BakerWork.withLongPathSearch(worker,()->{
                        var path=ResidentWorkplaceRoutes.planResidentialApproach(worker,access.entrance);
                        return path!=null&&path.canReach()&&FarmerLogistics.walkableRoute(level,worker,path)
                                &&worker.getNavigation().moveTo(path,speed);
                    });
                return true;
            }
            if(!ladder(level,access.start)){
                ROUTES.remove(worker);
                return false;
            }
            route.stage=Stage.MOUNT;
        }
        worker.getNavigation().stop();
        worker.getMoveControl().setWantedPosition(worker.getX(),worker.getY(),worker.getZ(),0);
        worker.setDeltaMovement(Vec3.ZERO);
        if(ladder(level,worker.blockPosition()))worker.fallDistance=0;
        var target=switch(route.stage){
            case MOUNT->access.start;
            case CLIMB->access.end;
            case EXIT->access.exit;
            default->throw new IllegalStateException();
        };
        // Clear the ledge before moving sideways from the shaft. Gravity can settle
        // the worker slightly below the landing between its final climb and exit.
        if(route.stage==Stage.EXIT&&worker.getY()<target.getY()){
            worker.move(MoverType.SELF,new Vec3(0,Math.min(.13,target.getY()-worker.getY()+.001),0));
            if(worker.getY()<target.getY())return true;
        }
        var difference=Vec3.atBottomCenterOf(target).subtract(worker.position());
        if(difference.lengthSqr()<.007){
            if(route.stage==Stage.EXIT){
                ROUTES.remove(worker);
                return false;
            }
            route.stage=route.stage==Stage.MOUNT?Stage.CLIMB:Stage.EXIT;
            return true;
        }
        var step=difference.scale(Math.min(1,.13/difference.length()));
        if(route.stage==Stage.CLIMB&&!ladder(level,new BlockPos(worker.position().add(step)))){
            ROUTES.remove(worker);
            return false;
        }
        worker.move(MoverType.SELF,step);
        return true;
    }

    private static java.util.List<BlockPos> landings(ServerLevel level,Villager worker,BlockPos shaft){
        var positions=new ArrayList<BlockPos>();
        for(var direction:Direction.Plane.HORIZONTAL){
            var feet=shaft.relative(direction);
            if(level.hasChunkAt(feet.below())&&clear(level,worker,feet)
                    &&level.getBlockState(feet.below()).isFaceSturdy(level,feet.below(),Direction.UP))positions.add(feet);
        }
        return positions;
    }

    private static boolean ladder(ServerLevel level,BlockPos pos){
        if(!level.hasChunkAt(pos))return false;
        var state=level.getBlockState(pos);
        return state.getBlock() instanceof LadderBlock&&state.getFluidState().isEmpty();
    }

    private static boolean clear(ServerLevel level,Villager worker,BlockPos pos){
        return level.hasChunkAt(pos)&&!level.isOutsideBuildHeight(pos.above())
                &&level.getWorldBorder().isWithinBounds(pos)&&level.getFluidState(pos).isEmpty()
                &&level.getFluidState(pos.above()).isEmpty()
                &&!level.getBlockCollisions(worker,worker.getBoundingBox()
                    .move(Vec3.atBottomCenterOf(pos).subtract(worker.position())).deflate(.01)).iterator().hasNext();
    }
}
