package br.com.kraftcity.employment;

import br.com.kraftcity.commerce.BakerWork;
import br.com.kraftcity.industry.FarmerLogistics;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** Connects ordinary walking routes through physically accessible ladders. */
public final class ResidentialLadderRoute {
    private static final int SEARCH_INTERVAL = 60;
    private static final int MAX_SHAFT = 64;
    private static final int VERTICAL_COMMUTE_RANGE = 90;
    private static final Map<Villager, Route> ROUTES = new WeakHashMap<>();
    private static final Map<Villager, Long> NEXT_SEARCH = new WeakHashMap<>();
    private static final Map<Villager, Long> NEXT_MILITARY_DESCENT = new WeakHashMap<>();
    private static final Map<Villager, Commute> COMMUTES = new WeakHashMap<>();
    private static final Map<Villager, WorkplaceSearch> WORKPLACE_SEARCHES = new WeakHashMap<>();
    private static final Map<Villager, Map<Shaft, Long>> BLOCKED_SHAFTS = new WeakHashMap<>();

    private enum Stage { APPROACH, MOUNT, CLIMB, EXIT }

    private record Access(BlockPos entrance, BlockPos start, BlockPos end, BlockPos exit) {}
    private record Approach(Access access,Stage stage,Path path) {}
    private record Commute(BlockPos destination, Path path, long retryAt, boolean military) {}
    private record WorkplaceSearch(BlockPos post, boolean ascending, long retryAt) {}
    private record Shaft(int x, int z, BlockPos destination) {}

    private static final class Route {
        final Access access;
        final Predicate<BlockPos> permitted;
        final boolean workplace;
        final BlockPos destination;
        Stage stage;
        Vec3 lastPosition;
        Stage observedStage;
        double bestDistance;
        long lastMove;
        long lastTick = Long.MIN_VALUE;

        Route(Approach approach,Villager worker,long now,Predicate<BlockPos> permitted,boolean workplace,BlockPos destination){
            access=approach.access();
            stage=approach.stage();
            this.permitted=permitted;
            this.workplace=workplace;
            this.destination=destination.immutable();
            lastPosition=worker.position();
            lastMove=now;
        }
    }

    private ResidentialLadderRoute(){}

    public static boolean active(Villager worker){return ROUTES.containsKey(worker);}

    public static void confirmFooting(Villager resident){
        if(!resident.onGround()&&Math.abs(resident.getDeltaMovement().y)<.08
                &&!resident.level().noCollision(resident,resident.getBoundingBox().move(0,-.02,0)))resident.setOnGround(true);
    }

    /** Leave the top of an open shaft when ground navigation cannot start there. */
    public static boolean leaveLadderTop(ServerLevel level, Villager worker, BlockPos destination, double speed) {
        var feet = worker.blockPosition();
        var rung = feet.below();
        if (!worker.onGround() || worker.isNoAi() || worker.isSleeping() || worker.isPassenger()
                || worker.isInWater() || Math.abs(worker.getY() - feet.getY()) > .05
                || !ladder(level, rung) || ladder(level, feet)) return false;

        var bottom = rung;
        while (rung.getY() - bottom.getY() < MAX_SHAFT && ladder(level, bottom.below())
                && clear(level, worker, bottom.below())) bottom = bottom.below();
        var exit = landings(level, worker, bottom).stream()
                .min(Comparator.comparingDouble(pos -> pos.distSqr(destination))).orElse(null);
        Approach approach;
        if (exit != null && clear(level, worker, rung)) {
            // A shaft in a different house may be the only way out of its upper floor.
            approach = new Approach(new Access(feet, rung, bottom, exit), Stage.MOUNT, null);
        } else {
            var body = worker.getBoundingBox().deflate(.001);
            var landing = landings(level, worker, feet).stream()
                    .filter(pos -> level.noCollision(worker, body.expandTowards(Vec3.atBottomCenterOf(pos).subtract(worker.position()))))
                    .min(Comparator.comparingDouble(pos -> pos.distSqr(destination))).orElse(null);
            if (landing == null) return false;
            approach = new Approach(new Access(null, rung, rung, landing), Stage.EXIT, null);
        }
        ROUTES.put(worker, new Route(approach, worker, level.getGameTime(), null, false, destination));
        var brain = worker.getBrain();
        brain.eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
        brain.eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.PATH);
        return tick(level, worker, speed);
    }

    public static boolean walkingOut(Villager worker, BlockPos destination){
        var commute=COMMUTES.get(worker);
        return commute!=null&&destination.equals(commute.destination)&&commute.path!=null
                &&worker.getNavigation().getPath()==commute.path&&!commute.path.isDone();
    }

    public static boolean marchingToDuty(Villager worker){
        var commute=COMMUTES.get(worker);
        return commute!=null&&commute.military&&walkingOut(worker,commute.destination);
    }

    /** A commute can go around the building before it heads toward the post. */
    public static boolean leaveForWork(ServerLevel level,Villager worker,BlockPos destination,double speed){
        return leaveForWork(level,worker,destination,speed,false,false);
    }

    /** The entrance to a raised workplace may be uphill after leaving a lower floor of the residence. */
    public static boolean leaveForWorkViaGround(ServerLevel level,Villager worker,BlockPos destination,double speed){
        return leaveForWork(level,worker,destination,speed,true,false);
    }

    /** A checked intermediate landing can take a soldier out of a tall residence
     * when a single search cannot connect the bed to a distant or raised post. */
    public static boolean leaveForMilitaryDuty(ServerLevel level,Villager worker,BlockPos destination,double speed){
        return leaveForWork(level,worker,destination,speed,true,true);
    }

    private static boolean leaveForWork(ServerLevel level,Villager worker,BlockPos destination,double speed,
                                        boolean tryGroundLanding,boolean military){
        if(walkingOut(worker,destination)||tick(level,worker,speed))return true;
        confirmFooting(worker);
        var home=ResidenceData.get(level).owner(worker.getUUID());
        if(home==null||!home.dimension.equals(level.dimension())||!level.hasChunkAt(home.pos)
                ||home.contains(destination)||!level.hasChunkAt(destination))return false;
        var feet = worker.blockPosition();
        int margin = home.size/2+6;
        boolean belowAnchor = military && feet.getY() < home.pos.getY()
                && Math.abs(feet.getX()-home.pos.getX())<=margin && Math.abs(feet.getZ()-home.pos.getZ())<=margin;
        // An anchor may be on the roof while the meal was several floors below.
        // Leave the shaft toward the street before walking to a distant raised post.
        if (belowAnchor && ladder(level, feet))
            return start(level, worker, destination, speed, null, tryGroundLanding, true);
        if (!worker.onGround()) return false;
        long now=level.getGameTime();
        var commute=COMMUTES.get(worker);
        if(commute!=null&&destination.equals(commute.destination)&&now<commute.retryAt)
            return start(level,worker,destination,speed,null,tryGroundLanding,belowAnchor);
        var distance=worker.position().distanceTo(Vec3.atBottomCenterOf(destination));
        if(distance>128)return false;
        // PathFinder bounds the travelled route length, including the trip out of
        // the building and around its walls.
        int range=(int)Math.ceil(distance)+48;
        // A nearby upper floor can still require reaching a staircase at the far end of the building.
        if(Math.abs(worker.getBlockY()-destination.getY())>=3)range=Math.max(range,VERTICAL_COMMUTE_RANGE);
        var path=walkingPath(worker,Set.of(destination),range);
        if(path!=null&&(path.canReach()||military&&!belowAnchor&&advancingMilitaryPath(level,worker,destination,path))
                &&FarmerLogistics.walkableRoute(level,worker,path)
                &&worker.getNavigation().moveTo(path,speed)){
            worker.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
            COMMUTES.put(worker,new Commute(destination.immutable(),path,now+20,military));
            return true;
        }
        COMMUTES.put(worker,new Commute(destination.immutable(),null,now+SEARCH_INTERVAL,military));
        if(start(level,worker,destination,speed,null,tryGroundLanding,belowAnchor))return true;
        com.mojang.logging.LogUtils.getLogger().debug("Resident {} at {} found no walking or residential ladder route to {}",
                worker.getUUID(),worker.blockPosition(),destination);
        return false;
    }

    private static boolean advancingMilitaryPath(ServerLevel level,Villager worker,BlockPos destination,Path path){
        if(path.getNodeCount()<3||path.getEndNode()==null)return false;
        var landing=path.getEndNode().asBlockPos();
        var end=Vec3.atBottomCenterOf(landing);
        var goal=Vec3.atBottomCenterOf(destination);
        if(worker.distanceToSqr(end)<4||end.distanceTo(goal)+2>worker.position().distanceTo(goal)
                ||!level.hasChunkAt(landing)||!level.getFluidState(landing).isEmpty()
                ||!clear(level,worker,landing)
                ||!level.getBlockState(landing.below()).isFaceSturdy(level,landing.below(),Direction.UP))return false;
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++)
            if(!level.hasChunkAt(path.getNode(i).asBlockPos()))return false;
        return true;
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

    public static boolean descendingToHome(Villager worker,ResidenceData.Home home){
        var route=ROUTES.get(worker);
        return route!=null&&route.access.start.getY()>route.access.end.getY()&&home.contains(route.destination);
    }

    public static boolean approachingLanding(Villager worker,BlockPos target){
        var route=ROUTES.get(worker);
        return route!=null&&route.stage==Stage.APPROACH&&route.access.entrance.equals(target);
    }

    public static boolean leavingWorkplace(Villager worker){
        var route=ROUTES.get(worker);
        return route!=null&&route.workplace&&route.access.start.getY()>route.access.end.getY();
    }

    public static boolean start(ServerLevel level,Villager worker,BlockPos destination,double speed){
        return start(level,worker,destination,speed,null);
    }

    /** A courier may need to leave a landing below the anchor after a delivery. */
    public static boolean descendToWork(ServerLevel level,Villager worker,BlockPos destination,double speed){
        return start(level,worker,destination,speed,null,true);
    }

    /** A read-only check for a supplier or a plate before assigning the food trip. */
    public static boolean canDeliver(ServerLevel level,Villager worker,BlockPos destination,Predicate<BlockPos> permitted){
        return findApproach(level,worker,destination,permitted)!=null;
    }

    public static boolean startDelivery(ServerLevel level,Villager worker,BlockPos destination,double speed,
                                        Predicate<BlockPos> permitted){
        return start(level,worker,destination,speed,permitted);
    }

    static boolean safeEscapeAccess(Villager worker,Predicate<BlockPos> permitted) {
        var route=ROUTES.get(worker);
        if(route==null || route.permitted==null) return false;
        var access=route.access;
        return permitted.test(access.entrance)&&permitted.test(access.exit)
                && permitted.test(access.start)&&permitted.test(access.end)
                && permittedPath(worker.getNavigation().getPath(), permitted);
    }

    public static boolean tickDelivery(ServerLevel level,Villager worker,double speed){
        var route=ROUTES.get(worker);
        if(route==null||route.permitted==null)return false;
        tick(level,worker,speed);
        // Let ground navigation observe the landing on the following physics tick.
        return true;
    }

    public static void cancelDelivery(Villager worker){
        var route=ROUTES.get(worker);
        if(route!=null&&route.permitted!=null)takeOverForDelivery(worker);
    }

    /** Replace a commute or a sleep route when the meal delivery starts or resumes. */
    public static void takeOverForDelivery(Villager worker){
        ROUTES.remove(worker);
        NEXT_SEARCH.remove(worker);
    }

    public static void cancelCommute(Villager worker){
        takeOverForDelivery(worker);
        COMMUTES.remove(worker);
    }

    public static void handOffToHome(Villager worker,ResidenceData.Home home){
        var commute=COMMUTES.remove(worker);
        if(commute!=null&&commute.path()!=null&&commute.path()==worker.getNavigation().getPath())worker.getNavigation().stop();
        var route=ROUTES.get(worker);
        if(route!=null&&!leavingWorkplace(worker)&&(route.workplace||!home.contains(route.destination))){
            takeOverForDelivery(worker);
            worker.getNavigation().stop();
        }
    }

    /** Connects the normal walking route to a shaft near a raised professional block. */
    public static boolean startWorkplace(ServerLevel level,Villager worker,BlockPos post,
                                         boolean ascending,double speed){
        int vertical=post.getY()-worker.getBlockY();
        if(worker.isNoAi()||worker.isSleeping()||worker.isPassenger()||!level.hasChunkAt(post)
                ||!ascending&&worker.blockPosition().distSqr(post)>144)
            return false;
        long now=level.getGameTime();
        var previous=WORKPLACE_SEARCHES.get(worker);
        if(previous!=null&&previous.post().equals(post)&&previous.ascending()==ascending&&now<previous.retryAt())
            return false;
        WORKPLACE_SEARCHES.put(worker,new WorkplaceSearch(post.immutable(),ascending,
                now+SEARCH_INTERVAL+Math.floorMod(worker.getId(),13)));
        var current=worker.blockPosition();
        boolean onLadder=ladder(level,current);
        if(!ascending&&vertical>0&&!onLadder)return false;
        confirmFooting(worker);
        if(!onLadder&&!worker.onGround())return false;

        var candidates=new ArrayList<Access>();
        for(var cell:BlockPos.betweenClosed(post.offset(-6,-2,-6),post.offset(6,1,6))){
            var top=cell.immutable();
            if (blocked(worker, top, post, now)) continue;
            if(!ladder(level,top)||ladder(level,top.above())||!clear(level,worker,top))continue;
            var bottom=top;
            while(top.getY()-bottom.getY()<MAX_SHAFT&&ladder(level,bottom.below())&&clear(level,worker,bottom.below()))
                bottom=bottom.below();
            if(bottom.equals(top))continue;

            var upper=new ArrayList<BlockPos>();
            for(int rise=0;rise<=2;rise++){
                var opening=top.above(rise);
                if(!clear(level,worker,opening))break;
                upper.addAll(landings(level,worker,opening));
            }
            upper.removeIf(exit->Math.abs(exit.getY()-post.getY())>1);
            var lower=landings(level,worker,bottom);
            if(upper.isEmpty()||lower.isEmpty())continue;
            var start=ascending?bottom:top;
            var end=ascending?top:bottom;
            var exits=ascending?upper:lower;
            var exit=exits.stream().min(Comparator.comparingDouble(pos->
                    pos.distSqr(ascending?post:worker.blockPosition()))).orElseThrow();
            if(onLadder&&current.getX()==top.getX()&&current.getZ()==top.getZ()
                    &&current.getY()>=bottom.getY()&&current.getY()<=top.getY()){
                ROUTES.put(worker,new Route(new Approach(new Access(null,current,end,exit),Stage.CLIMB,null),
                        worker,now,null,true,post));
                return true;
            }
            for(var entrance:ascending?lower:upper)
                candidates.add(new Access(entrance,start,end,exit));
        }

        candidates.sort(Comparator.<Access>comparingDouble(access->access.entrance.distToCenterSqr(worker.position()))
                .thenComparingDouble(access->access.exit.distSqr(post)));
        for(var access:candidates.stream().limit(12).toList()){
            boolean arrived=worker.distanceToSqr(Vec3.atBottomCenterOf(access.entrance))<=.16;
            var path=arrived?null:workplaceApproach(level,worker,access);
            if(!arrived&&(path==null||!worker.getNavigation().moveTo(path,speed)))continue;
            worker.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
            worker.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.PATH);
            ROUTES.put(worker,new Route(new Approach(access,arrived?Stage.MOUNT:Stage.APPROACH,path),
                    worker,now,null,true,post));
            return true;
        }
        return false;
    }

    private static Path workplaceApproach(ServerLevel level,Villager worker,Access access){
        double distance=worker.position().distanceTo(Vec3.atBottomCenterOf(access.entrance));
        if(distance>128)return null;
        var path=ResidentWorkplaceRoutes.planResidentialApproach(worker,access.entrance,(float)Math.ceil(distance)+32);
        return path!=null&&path.canReach()&&FarmerLogistics.walkableRoute(level,worker,path)?path:null;
    }

    private static boolean start(ServerLevel level,Villager worker,BlockPos destination,double speed,
                                 Predicate<BlockPos> permitted){
        return start(level,worker,destination,speed,permitted,false);
    }

    private static boolean start(ServerLevel level,Villager worker,BlockPos destination,double speed,
                                 Predicate<BlockPos> permitted,boolean tryGroundLanding){
        return start(level, worker, destination, speed, permitted, tryGroundLanding, false);
    }

    private static boolean start(ServerLevel level,Villager worker,BlockPos destination,double speed,
                                 Predicate<BlockPos> permitted,boolean tryGroundLanding,boolean groundFirst){
        long now=level.getGameTime();
        if(now<NEXT_SEARCH.getOrDefault(worker,0L))return false;
        boolean direct=verticalTrip(level,worker,destination,permitted!=null,false);
        boolean viaGround=tryGroundLanding&&verticalTrip(level,worker,destination,false,true);
        if(!direct&&!viaGround)return false;
        NEXT_SEARCH.put(worker,now+SEARCH_INTERVAL);
        if(!ladder(level,worker.blockPosition())){
            confirmFooting(worker);
            if(!worker.onGround())return false;
        }
        var approach = direct && !groundFirst ? findApproach(level, worker, destination, permitted) : null;
        if (approach == null && viaGround) {
            var home = ResidenceData.get(level).owner(worker.getUUID());
            int workerY = worker.getBlockY();
            boolean belowAnchor = workerY < home.pos.getY();
            if (!groundFirst && belowAnchor && workerY < destination.getY()) {
                approach = findApproach(level, worker, destination, null, true, true);
            }
            if (approach == null) {
                approach = findApproach(level, worker, destination, null, true, false);
            }
        }
        if(approach==null)return false;
        ROUTES.put(worker,new Route(approach,worker,now,permitted,false,destination));
        if(approach.path()!=null){
            if(permitted!=null)ResidentWorkplaceRoutes.authorizeResidentialTransit(approach.path());
            if(!worker.getNavigation().moveTo(approach.path(),speed)){
                ROUTES.remove(worker);
                return false;
            }
            worker.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
        }
        return true;
    }

    private static boolean verticalTrip(ServerLevel level,Villager worker,BlockPos destination,boolean delivery,
                                        boolean toGround){
        var current=worker.blockPosition();
        var home=ResidenceData.get(level).owner(worker.getUUID());
        if(home==null||!home.dimension.equals(level.dimension())||!level.hasChunkAt(home.pos)
                ||worker.isNoAi()||worker.isSleeping()||worker.isPassenger()||!level.hasChunkAt(destination))return false;
        boolean toHome=home.contains(destination);
        boolean onLadder=ladder(level,current);
        int radius=home.size/2+6;
        boolean nearHome=Math.abs(current.getX()-home.pos.getX())<=radius
                &&Math.abs(current.getZ()-home.pos.getZ())<=radius;
        boolean atHomeHeight=current.getY()>=home.pos.getY()&&current.getY()<=home.maxCorner().getY()+1;
        if(toGround)return !toHome&&nearHome&&current.getY()>=home.pos.getY()-MAX_SHAFT
                &&current.getY()<=home.maxCorner().getY()+1;
        if(delivery){
            if (!onLadder && destination.getY() == current.getY()) return false;
            return toHome||nearHome&&(onLadder||atHomeHeight);
        }
        if (toHome) return destination.getY() > current.getY() || onLadder;
        return nearHome && (onLadder || atHomeHeight && current.getY() > destination.getY());
    }

    private static Approach findApproach(ServerLevel level,Villager worker,BlockPos destination,
                                         Predicate<BlockPos> permitted){
        return findApproach(level,worker,destination,permitted,false,false);
    }

    /** Find a physically accessible descent from the floor the soldier actually occupies. */
    public static boolean descendForMilitaryTravel(ServerLevel level,Villager worker,BlockPos destination,double speed){
        var current=worker.blockPosition();
        if(current.getY()-destination.getY()<3||worker.isPassenger()||worker.isNoAi()||worker.isSleeping()
                ||worker.isInWater()||!level.hasChunkAt(destination))return false;
        long now=level.getGameTime();
        if(now<NEXT_MILITARY_DESCENT.getOrDefault(worker,0L))return false;
        NEXT_MILITARY_DESCENT.put(worker,now+SEARCH_INTERVAL+Math.floorMod(worker.getId(),13));
        confirmFooting(worker);
        if(!worker.onGround()&&!ladder(level,current))return false;
        var approach=findApproach(level,worker,destination,null,false,false,current);
        if(approach==null)return false;
        var path=approach.path();
        if(path!=null){
            ResidentWorkplaceRoutes.authorizeResidentialTransit(path);
            if(!worker.getNavigation().moveTo(path,speed))return false;
        }
        worker.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
        worker.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.PATH);
        ROUTES.put(worker,new Route(approach,worker,now,null,false,destination));
        return true;
    }

    private static Approach findApproach(ServerLevel level,Villager worker,BlockPos destination,
                                         Predicate<BlockPos> permitted,boolean toGround,boolean climbFromBasement){
        return findApproach(level,worker,destination,permitted,toGround,climbFromBasement,null);
    }

    private static Approach findApproach(ServerLevel level,Villager worker,BlockPos destination,
                                         Predicate<BlockPos> permitted,boolean toGround,boolean climbFromBasement,
                                         BlockPos localOrigin){
        boolean local=localOrigin!=null;
        if(!local&&!verticalTrip(level,worker,destination,permitted!=null,toGround))return null;
        var current=worker.blockPosition();
        var home=ResidenceData.get(level).owner(worker.getUUID());
        boolean toHome=!local&&home.contains(destination);
        boolean onLadder=ladder(level,current);
        var searchOrigin=local?localOrigin:home.pos;
        int radius=local?9:home.size/2+6;
        // An outbound resident can start on any floor within the home.
        // When already in a shaft below the anchor, retain access to its landing.
        int targetY=destination.getY();
        int startY=!local&&!toGround&&permitted==null&&!toHome&&onLadder
                ?Math.max(current.getY(),home.pos.getY()+1):current.getY();
        boolean ascending=climbFromBasement||(permitted==null?toHome:targetY>startY);
        var profession=profession(level,worker);
        boolean lookForGroundEntrance=ascending&&toHome&&(profession==Profession.AQUARIST||profession==Profession.FISHERMAN);
        int upperY=permitted==null?(toHome||climbFromBasement?targetY:startY):Math.max(startY,targetY);
        int lowerY=Math.min(startY,targetY);
        if(permitted!=null&&onLadder){
            var resumed=resumeDelivery(level,worker,current,targetY,destination,permitted);
            if(resumed!=null)return resumed;
        }
        var routes=new ArrayList<Access>();
        for(var cell:BlockPos.betweenClosed(searchOrigin.atY(upperY-1).offset(-radius,0,-radius),
                searchOrigin.atY(upperY).offset(radius,0,radius))){
            var top=cell.immutable();
            if (blocked(worker, top, destination, level.getGameTime())) continue;
            if(!ladder(level,top)||!clear(level,worker,top))continue;
            var bottom=top;
            while(top.getY()-bottom.getY()<MAX_SHAFT&&ladder(level,bottom.below())&&clear(level,worker,bottom.below()))
                bottom=bottom.below();
            var lowerEnd=toGround?bottom:lowerLanding(level,worker,top,bottom,lowerY,permitted);
            var upper = top.getY() == upperY ? landings(level, worker, top)
                    : clear(level, worker, top.above()) ? landings(level, worker, top.above()) : new ArrayList<BlockPos>();
            if(local&&top.getY()<upperY)upper.addAll(landings(level,worker,top));
            var lower=landings(level,worker,lowerEnd);
            if (top.equals(lowerEnd) && (local || top.getY() == upperY)) continue;
            if(permitted!=null){
                if(!permitted.test(top)||!permitted.test(lowerEnd))continue;
                upper.removeIf(permitted.negate());
                lower.removeIf(permitted.negate());
            }
            var end=ascending?top:lowerEnd;
            var exits=ascending?upper:lower;
            if(exits.isEmpty())continue;
            var exit=exits.stream().min(Comparator.comparingDouble(pos->pos.distSqr(destination))).orElseThrow();
            if(onLadder&&current.getX()==top.getX()&&current.getZ()==top.getZ()
                    &&current.getY()>=bottom.getY()&&current.getY()<=top.getY()){
                if(permitted==null||permitted.test(current))
                    return new Approach(new Access(null,current,end,exit),Stage.CLIMB,null);
            }
            for(var entrance:ascending?lower:upper)
                routes.add(new Access(entrance,ascending?lowerEnd:top,end,exit));
            if(lookForGroundEntrance&&!bottom.equals(lowerEnd)&&(permitted==null||permitted.test(bottom))){
                for(var entrance:landings(level,worker,bottom))
                    if(permitted==null||permitted.test(entrance))routes.add(new Access(entrance,bottom,end,exit));
            }
        }
        if(onLadder)return null;
        routes.sort(Comparator.<Access>comparingDouble(route->route.entrance.distToCenterSqr(worker.position()))
                .thenComparingDouble(route->route.exit.distSqr(destination)));
        return BakerWork.withLongPathSearch(worker,()->{
            for(var route:routes){
                if(worker.distanceToSqr(Vec3.atBottomCenterOf(route.entrance))<=.3){
                    return new Approach(route,Stage.MOUNT,null);
                }
                var path=approachPath(level,worker,route);
                if(path!=null&&path.canReach()&&FarmerLogistics.walkableRoute(level,worker,path)
                        &&permittedPath(path,permitted))return new Approach(route,Stage.APPROACH,path);
            }
            return null;
        });
    }

    private static Profession profession(ServerLevel level,Villager worker){
        var station=EmploymentData.get(level).assigned(worker.getUUID());
        return station==null?null:station.profession;
    }

    private static Path approachPath(ServerLevel level,Villager worker,Access access){
        // From a raised bank, the path can descend stairs and circle the building before reaching the shaft.
        var profession=profession(level,worker);
        if(access.end.getY()>access.start.getY()&&(profession==Profession.FISHERMAN||profession==Profession.AQUARIST)){
            double distance=profession==Profession.AQUARIST
                ?worker.blockPosition().distManhattan(access.entrance)
                :worker.position().distanceTo(Vec3.atBottomCenterOf(access.entrance));
            // Leave room for the detour around the rim and down the staircase.
            float range=(float)Math.min(176,Math.ceil(distance)+64);
            return FarmerLogistics.planDryDockRoute(level,worker,
                    ()->ResidentWorkplaceRoutes.planResidentialApproach(worker,access.entrance,range));
        }
        var path = ResidentWorkplaceRoutes.planResidentialApproach(worker, access.entrance);
        if (path != null && path.canReach()) return path;

        double distance = worker.position().distanceTo(Vec3.atBottomCenterOf(access.entrance));
        if (distance > 128) return path;
        // The direct search can exhaust its nodes against the wrong side of a building.
        // Retry within a bounded radius, with enough nodes to find the entrance around it.
        float range = (float) Math.min(128, Math.max(48, Math.ceil(distance) + 36));
        return ResidentWorkplaceRoutes.planResidentialApproach(worker, access.entrance, range);
    }

    private static Approach resumeDelivery(ServerLevel level,Villager worker,BlockPos current,int targetY,
                                           BlockPos destination,Predicate<BlockPos> permitted){
        if(Math.abs(targetY-current.getY())>MAX_SHAFT)return null;
        var end=current.atY(targetY);
        for(var cell:BlockPos.betweenClosed(current,end))
            if(!permitted.test(cell)||!ladder(level,cell)||!clear(level,worker,cell))return null;
        var exit=landings(level,worker,end).stream().filter(permitted)
                .min(Comparator.comparingDouble(pos->pos.distSqr(destination))).orElse(null);
        return exit==null?null:new Approach(new Access(null,current,end,exit),Stage.CLIMB,null);
    }

    private static BlockPos lowerLanding(ServerLevel level,Villager worker,BlockPos top,BlockPos bottom,
                                         int preferredY,Predicate<BlockPos> permitted){
        for(int offset:List.of(0,-1,1)){
            int y=preferredY+offset;
            if(y<bottom.getY()||y>top.getY()-3)continue;
            var shaft=top.atY(y);
            if(landings(level,worker,shaft).stream().anyMatch(feet->permitted==null||permitted.test(feet)))return shaft;
        }
        return bottom;
    }

    private static boolean permittedPath(Path path,Predicate<BlockPos> permitted){
        if(permitted==null||path==null)return true;
        for(int i=0;i<path.getNodeCount();i++)if(!permitted.test(path.getNode(i).asBlockPos()))return false;
        return true;
    }

    private static boolean blocked(Villager worker, BlockPos shaft, BlockPos destination, long now) {
        var failures = BLOCKED_SHAFTS.get(worker);
        return failures != null && failures.getOrDefault(new Shaft(shaft.getX(), shaft.getZ(), destination), 0L) > now;
    }

    public static boolean tick(ServerLevel level,Villager worker,double speed){
        var route=ROUTES.get(worker);
        if(route==null)return false;
        var access=route.access;
        long now=level.getGameTime();
        if(route.lastTick==now)return true;
        route.lastTick=now;
        if(worker.isSleeping()||worker.isPassenger()||worker.isNoAi()||worker.isInWater()
                ||!ladder(level,access.end)||!clear(level,worker,access.exit)){
            ROUTES.remove(worker);
            return false;
        }
        var checkpoint = switch (route.stage) {
            case APPROACH -> access.entrance;
            case MOUNT -> access.start;
            case CLIMB -> access.end;
            case EXIT -> access.exit;
        };
        double remaining = worker.distanceToSqr(Vec3.atBottomCenterOf(checkpoint));
        if (route.observedStage != route.stage || remaining + .04 < route.bestDistance
                || route.stage==Stage.APPROACH && worker.position().distanceToSqr(route.lastPosition)>=.04) {
            route.observedStage = route.stage;
            route.bestDistance = remaining;
            route.lastPosition = worker.position();
            route.lastMove = now;
        }
        if (now-route.lastMove>=100) {
            ROUTES.remove(worker);
            worker.getNavigation().stop();
            var failures = BLOCKED_SHAFTS.computeIfAbsent(worker, ignored -> new java.util.HashMap<>());
            failures.values().removeIf(until -> until <= now);
            failures.put(new Shaft(access.start.getX(), access.start.getZ(), route.destination), now+160);
            return false;
        }
        if(route.stage==Stage.APPROACH){
            var center=Vec3.atBottomCenterOf(access.entrance);
            if(worker.distanceToSqr(center)>.3){
                if(worker.getNavigation().isDone()&&now%10==0)
                    BakerWork.withLongPathSearch(worker,()->{
                        var path=route.workplace?workplaceApproach(level,worker,access):approachPath(level,worker,access);
                        if(path==null||!path.canReach()||!FarmerLogistics.walkableRoute(level,worker,path)
                                ||!permittedPath(path,route.permitted))return false;
                        if(route.permitted!=null)ResidentWorkplaceRoutes.authorizeResidentialTransit(path);
                        return worker.getNavigation().moveTo(path,speed);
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
        var feet=worker.blockPosition();
        if(ladder(level,feet))worker.fallDistance=0;
        if(route.stage==Stage.MOUNT||route.stage==Stage.CLIMB){
            var ladder=ladder(level,feet)?feet:route.stage==Stage.MOUNT?access.start:access.end;
            if(!ladder(level,ladder)){
                ROUTES.remove(worker);
                return false;
            }
            float yaw=level.getBlockState(ladder).getValue(LadderBlock.FACING).getOpposite().toYRot();
            worker.setYRot(yaw);
            worker.setYBodyRot(yaw);
            worker.setYHeadRot(yaw);
            worker.setXRot(0);
        }
        var target=switch(route.stage){
            case MOUNT->access.start;
            case CLIMB->access.end;
            case EXIT->access.exit;
            default->throw new IllegalStateException();
        };
        if(route.workplace){
            var passage=route.stage==Stage.MOUNT?access.entrance:route.stage==Stage.EXIT?access.exit:null;
            if(passage!=null&&!WorkerGates.useRoutePassage(level,worker,passage))return true;
        }
        if (route.stage == Stage.MOUNT && access.entrance.getY() > target.getY()) {
            var top=Vec3.atBottomCenterOf(target.atY(access.entrance.getY()));
            var step=new Vec3(top.x-worker.getX(),0,top.z-worker.getZ());
            if(step.lengthSqr()>.005){
                worker.move(MoverType.SELF,step.scale(Math.min(1,.13/step.length())));
                return true;
            }
        }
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
        if(route.stage==Stage.CLIMB&&!ladder(level,BlockPos.containing(worker.position().add(step)))){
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
