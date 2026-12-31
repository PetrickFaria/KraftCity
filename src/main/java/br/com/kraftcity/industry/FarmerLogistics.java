package br.com.kraftcity.industry;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.ResidentialLadderRoute;
import br.com.kraftcity.logistics.DiscardChests;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

public final class FarmerLogistics {
    public static final String HARVEST_STATION="KraftCityHarvestStation";

    static UUID harvestStation(ItemEntity item){
        var data=item.getPersistentData();
        return data.read(HARVEST_STATION, net.minecraft.core.UUIDUtil.CODEC).isPresent()?data.read(HARVEST_STATION, net.minecraft.core.UUIDUtil.CODEC).orElseThrow():null;
    }

    public static boolean sameHarvestOrigin(ItemEntity first,ItemEntity second){
        return Objects.equals(harvestStation(first),harvestStation(second))
            && br.com.kraftcity.military.MilitaryDropOrigin.same(first,second);
    }

    public static boolean blocksVanillaPickup(Villager worker,ItemEntity item){
        if(!(worker.level() instanceof ServerLevel level))return false;
        var jobs=EmploymentData.get(level);
        var station=jobs.assigned(worker.getUUID());
        if(station!=null&&IndustrialWork.industrial(station))return true;
        var source=jobs.station(harvestStation(item));
        if(source!=null&&source.active&&source.worker!=null)return true;
        return station==null&&br.com.residenciasaldeoes.data.ResidenceData.get(level).owner(worker.getUUID())!=null
            &&(br.com.kraftcity.military.MilitaryDropOrigin.reserved(level,item)
                ||ProfessionalLoot.reservedForOther(level,null,item,
                    ProfessionalLoot.reservations(level,item.getBoundingBox()),true));
    }

    private static final Map<Villager,Route> ROUTES=new WeakHashMap<>();
    private static final Map<Villager,Long> INVENTORY_TRIPS=new WeakHashMap<>();
    private static final Map<Villager,Pickup> PICKUPS=new WeakHashMap<>();
    private static final Map<Villager,Long> NEXT_DISCARD=new WeakHashMap<>();
    private static final Map<Villager,Long> AIRBORNE_SINCE=new WeakHashMap<>();
    private record Route(BlockPos target,BlockPos endpoint,Path path,double remaining,long progress,int retries){}
    private record LivestockRoute(UUID animal,Path path){}
    private static final Map<Villager,LivestockRoute> LIVESTOCK_ROUTES=new WeakHashMap<>();
    private record Pickup(UUID item,long nextScan){}
    private record Pursuit(UUID item,double closest,long lastProgress){}
    private static final Map<Villager,Pursuit> PURSUITS=new WeakHashMap<>();
    private static final Map<Villager,Long> LAST_FOREST_PICKUP=new WeakHashMap<>();
    private static final ThreadLocal<Villager> MINING_PATH=new ThreadLocal<>();
    private static final ThreadLocal<Villager> DOCK_PATH=new ThreadLocal<>();
    private static final ThreadLocal<Villager> PROFESSIONAL_PACE=new ThreadLocal<>();

    public static <T> T withProfessionalPace(Villager worker,java.util.function.Supplier<T> action){
        var previous=PROFESSIONAL_PACE.get();
        PROFESSIONAL_PACE.set(worker);
        try{return action.get();}
        finally{
            if(previous==null)PROFESSIONAL_PACE.remove();
            else PROFESSIONAL_PACE.set(previous);
        }
    }

    public static boolean startProfessionalWalkableRoute(ServerLevel level,Villager worker,Path path){
        return walkableRoute(level,worker,path)&&withProfessionalPace(worker,
            ()->startRoute(level,worker,path.getTarget(),path,0));
    }

    private FarmerLogistics(){}

    static boolean visible(ServerLevel l,Villager v,Vec3 target,BlockPos allowedHit){
        var eye=v.getEyePosition();
        int minX=(int)Math.floor(Math.min(eye.x,target.x))>>4,maxX=(int)Math.floor(Math.max(eye.x,target.x))>>4;
        int minZ=(int)Math.floor(Math.min(eye.z,target.z))>>4,maxZ=(int)Math.floor(Math.max(eye.z,target.z))>>4;
        for(int x=minX;x<=maxX;x++)for(int z=minZ;z<=maxZ;z++)if(l.getChunkSource().getChunkNow(x,z)==null)return false;
        var hit=l.clip(new ClipContext(v.getEyePosition(),target,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,v));
        return hit.getType()==HitResult.Type.MISS||allowedHit!=null&&hit.getBlockPos().equals(allowedHit);
    }

    private static final Map<Villager,Map<BlockPos,Long>> BLOCKED=new WeakHashMap<>();
    private static final Map<Villager,Jump> JUMPS=new WeakHashMap<>();
    private static final Map<Villager,Map<UUID,Long>> UNREACHABLE_ITEMS=new WeakHashMap<>();
    private record Jump(BlockPos soil,BlockPos stem,long until){}

    static boolean deferred(Villager worker,BlockPos target,long now){
        return BLOCKED.getOrDefault(worker,Map.of()).getOrDefault(target,0L)>now;
    }

    static void defer(Villager worker,BlockPos target,long now){
        BLOCKED.computeIfAbsent(worker,key->new HashMap<>()).put(target.immutable(),now+40);
    }

    /** 1 arrived, 0 navigating, -1 inaccessible. */
    public static int approachCell(ServerLevel l,Villager v,BlockPos pos,boolean adjacent){
        return approach(l,v,pos,adjacent?1.38:.68,adjacent?1:0);
    }

    public static int approachWalkableCell(ServerLevel level,Villager worker,BlockPos pos) {
        return approach(level,worker,pos,.68,0,path->walkableRoute(level,worker,path));
    }

    static int approachReturningCell(ServerLevel level, Villager worker, BlockPos pos, boolean recheckRoute) {
        return approach(level, worker, pos, .68, 0, path -> walkableRoute(level, worker, path), recheckRoute);
    }

    static boolean followingWorkRoute(Villager worker, BlockPos destination) {
        var route = ROUTES.get(worker);
        var navigation = worker.getNavigation();
        return route != null && route.target.equals(destination) && route.endpoint.equals(navigation.getTargetPos())
                && !navigation.isDone();
    }

    static int approachGateSide(ServerLevel level, Villager worker, BlockPos pos) {
        return approach(level, worker, pos, .42, 0, path -> walkableRoute(level, worker, path)
                && clearOfNearbyLivestock(level, worker, path));
    }

    static int approachDockCell(ServerLevel level,Villager worker,BlockPos pos) {
        return withDryDockSearch(worker,()->approach(level,worker,pos,.68,0,
                path->dockPathWalkable(level,worker,path)));
    }

    public static Path planDryDockRoute(ServerLevel level,Villager worker,java.util.function.Supplier<Path> search) {
        var path=withDryDockSearch(worker,search);
        return path!=null&&path.canReach()&&dockPathWalkable(level,worker,path)
                &&startOnSupportedDockPath(level,worker,path)?path:null;
    }

    private static boolean dockPathWalkable(ServerLevel level,Villager worker,Path path) {
        var previous=worker.blockPosition();
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++){
            var feet=path.getNode(i).asBlockPos();
            if(previous.getY()-feet.getY()>1||!level.hasChunkAt(feet)||!level.getFluidState(feet).isEmpty())return false;
            previous=feet;
        }
        return walkableRoute(level,worker,path);
    }

    private static <T> T withDryDockSearch(Villager worker,java.util.function.Supplier<T> search) {
        var water=net.minecraft.world.level.pathfinder.PathType.WATER;
        float old=worker.getPathfindingMalus(water);
        var previous=DOCK_PATH.get();
        worker.setPathfindingMalus(water,-1);
        DOCK_PATH.set(worker);
        try {
            return search.get();
        } finally {
            if(previous==null)DOCK_PATH.remove();
            else DOCK_PATH.set(previous);
            worker.setPathfindingMalus(water,old);
        }
    }

    public static boolean planningDockPath(net.minecraft.world.entity.Mob worker) {
        return DOCK_PATH.get()==worker;
    }

    static BlockPos approachDistantReturn(ServerLevel level, Villager worker, List<BlockPos> choices) {
        if (choices.isEmpty() || !worker.onGround()) return null;
        var navigation = worker.getNavigation();
        Path path;
        // A detour that exhausts the normal node budget can share one search for all eligible positions.
        navigation.setMaxVisitedNodesMultiplier(5);
        try {
            path = navigation.createPath(Set.copyOf(choices),0);
        } finally {
            navigation.resetMaxVisitedNodesMultiplier();
        }
        if (path == null || !path.canReach() || !walkableRoute(level,worker,path)) return null;
        var target = path.getTarget();
        if (!startRoute(level,worker,target,path,0)) return null;
        BLOCKED.computeIfAbsent(worker,key->new HashMap<>()).remove(target);
        return target;
    }

    public static boolean walkableRoute(ServerLevel level, Villager worker, Path path) {
        return collisionClear(level,worker,path,true)
            && (!eveningHusbandry(level,worker) || clearOfNearbyLivestock(level,worker,path));
    }

    static int approachMiningCell(ServerLevel level, Villager worker, BlockPos pos) {
        MINING_PATH.set(worker);
        try {
            return approach(level, worker, pos, .68, 0, path -> {
                var previous = worker.blockPosition();
                for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
                    var feet = path.getNode(i).asBlockPos();
                    if (previous.getY() - feet.getY() > 1 || !MinerWork.dryFooting(level, feet))
                        return false;
                    previous = feet;
                }
                return true;
            });
        } finally {
            MINING_PATH.remove();
        }
    }

    public static boolean planningMiningPath(net.minecraft.world.entity.Mob worker) {
        return MINING_PATH.get()==worker;
    }

    static int approachLivestock(ServerLevel level,Villager worker,net.minecraft.world.entity.animal.Animal animal){
        var target=animal.blockPosition();
        int result=approach(level,worker,target,1.38,1,path->!path.getTarget().equals(target)
            &&collisionClear(level,worker,path,true)&&clearOfNearbyLivestock(level,worker,path));
        if(result==0)LIVESTOCK_ROUTES.put(worker,new LivestockRoute(animal.getUUID(),worker.getNavigation().getPath()));
        return result;
    }

    public static boolean walkingLivestockRoute(Villager worker, Path path) {
        var route = LIVESTOCK_ROUTES.get(worker);
        return route != null && route.path() == path;
    }

    static void stopLivestockRoute(Villager worker,net.minecraft.world.entity.animal.Animal animal){
        var route=LIVESTOCK_ROUTES.get(worker);
        if(route!=null&&route.animal().equals(animal.getUUID())&&route.path()==worker.getNavigation().getPath())
            stopRoute(worker);
    }

    private static boolean collisionClear(ServerLevel level,Villager worker,Path path){
        return collisionClear(level,worker,path,false);
    }

    private static boolean collisionClear(ServerLevel level,Villager worker,Path path,boolean allowGates){
        int first=path.getNextNodeIndex();
        int end=Math.min(path.getNodeCount(),first+12);
        for(int index=first;index<end;index++){
            if(allowGates&&br.com.kraftcity.employment.WorkerGates.passable(level,worker,path.getNode(index).asBlockPos()))continue;
            var feet=path.getEntityPosAtNode(worker,index);
            var box=worker.getBoundingBox().move(feet.subtract(worker.position())).deflate(.02);
            if(level.getBlockCollisions(worker,box).iterator().hasNext())return false;
        }
        return true;
    }

    private static boolean eveningHusbandry(ServerLevel level,Villager worker){
        var station=EmploymentData.get(level).assigned(worker.getUUID());
        return station!=null&&IndustrialWork.eveningOnly(station.profession)&&ending(worker);
    }

    static boolean clearOfNearbyLivestock(ServerLevel level,net.minecraft.world.entity.Mob traveler,Path path){
        int first=path.getNextNodeIndex();
        int end=Math.min(path.getNodeCount(),first+3);
        var from=traveler.position();
        for(int i=first;i<end;i++){
            var feet=path.getEntityPosAtNode(traveler,i);
            int steps=Math.clamp((int)Math.ceil(from.distanceTo(feet)*2),1,6);
            for(int step=1;step<=steps;step++){
                var point=from.lerp(feet,step/(double)steps);
                if(traveler.position().distanceToSqr(point)<.36)continue;
                var box=traveler.getBoundingBox().move(point.subtract(traveler.position())).inflate(.08,0,.08);
                if(!level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class,box,
                        animal->animal!=traveler&&animal.isAlive()&&animal.isPushable()).isEmpty())return false;
            }
            from=feet;
        }
        return true;
    }

    private static int approach(ServerLevel l,Villager v,BlockPos pos,double radius,int accuracy){
        return approach(l,v,pos,radius,accuracy,path->true);
    }

    private static int approach(ServerLevel l,Villager v,BlockPos pos,double radius,int accuracy,java.util.function.Predicate<Path> permitted){
        return approach(l,v,pos,radius,accuracy,permitted,true);
    }

    private static int approach(ServerLevel l,Villager v,BlockPos pos,double radius,int accuracy,
                                java.util.function.Predicate<Path> permitted,boolean recheckRoute){
        if(!l.hasChunkAt(pos))return -1;
        double pace=PROFESSIONAL_PACE.get()==v?Employment.WORK_SPEED:Employment.WALK_SPEED;
        if(ResidentialLadderRoute.tick(l,v,pace))return 0;
        var feet=Vec3.atBottomCenterOf(pos);
        var center=Vec3.atCenterOf(pos);
        double dx=v.getX()-feet.x,dz=v.getZ()-feet.z;
        boolean sameColumn=BlockPos.containing(v.getX(),pos.getY(),v.getZ()).equals(pos);
        if((accuracy!=0||sameColumn)&&dx*dx+dz*dz<=radius*radius&&Math.abs(v.getY()-feet.y)<=.85&&visible(l,v,center,pos)){
            ROUTES.remove(v);
            AIRBORNE_SINCE.remove(v);
            v.getNavigation().stop();
            v.getLookControl().setLookAt(center.x,center.y,center.z);
            return 1;
        }
        if(v.isNoAi())return -1;
        // Ground navigation rejects paths before the first physics tick or mid-jump.
        // A temporary lack of footing does not make a destination inaccessible.
        long now=l.getGameTime();
        if(!v.onGround()&&!v.isInWater()&&!v.isInLava()){
            return now-AIRBORNE_SINCE.computeIfAbsent(v,key->now)<20?0:-1;
        }
        AIRBORNE_SINCE.remove(v);
        if(v.getBlockY()-pos.getY()>=3&&ResidentialLadderRoute.start(l,v,pos,pace))return 0;
        var blocked=BLOCKED.computeIfAbsent(v,k->new HashMap<>());
        blocked.values().removeIf(until->until<=now);
        if(blocked.containsKey(pos))return ResidentialLadderRoute.start(l,v,pos,pace)?0:-1;
        var route=ROUTES.get(v);
        boolean same=route!=null&&route.target.equals(pos);
        if (same) {
            var navigation = v.getNavigation();
            var activePath = navigation.getPath();
            double remaining = remaining(v);
            if (remaining <= route.remaining - .25) {
                route = new Route(route.target,route.endpoint,route.path,remaining,now,route.retries);
                ROUTES.put(v,route);
            }
            if (activePath != null && !activePath.isDone() && route.endpoint.equals(navigation.getTargetPos())
                    && now - route.progress < (v.horizontalCollision ? 12 : 45)
                    && ((!recheckRoute && !v.horizontalCollision && route.path == activePath)
                        || permitted.test(activePath))) return 0;
        }
        int retries=same?route.retries+1:0;
        BlockPos avoid=same&&accuracy>0?route.endpoint:null;
        v.getNavigation().stop();
        var path=retries<=2?workPath(l,v,pos,accuracy,avoid,permitted):null;
        if(path==null&&avoid!=null&&retries<=2)path=workPath(l,v,pos,accuracy,null,permitted);
        var station=EmploymentData.get(l).assigned(v.getUUID());
        boolean baker=station!=null&&station.profession==Profession.BAKER;
        if(path!=null&&(path.canReach()||baker&&accuracy==0&&advancesTowards(v,path,pos))
                &&(accuracy!=0||permitted.test(path))&&startRoute(l,v,pos,path,retries))return 0;
        ROUTES.remove(v);
        blocked.put(pos.immutable(),now+(retries==0?40:100));
        if(ResidentialLadderRoute.start(l,v,pos,pace))return 0;
        com.mojang.logging.LogUtils.getLogger().debug("Farmer {} at {} released inaccessible route to {} after {} retries",
            v.getUUID(),v.position(),pos,retries);
        return -1;
    }

    private static boolean startRoute(ServerLevel level, Villager worker, BlockPos target, Path path, int retries) {
        var station=EmploymentData.get(level).assigned(worker.getUUID());
        // Crop recovery and end-of-shift delivery have bounded movement sequences.
        boolean workRoute=!IndustrialWork.day(level)||station!=null
            &&(station.sector==Profession.Sector.INDUSTRIAL||station.sector==Profession.Sector.COMMERCIAL);
        double speed=PROFESSIONAL_PACE.get()==worker?Employment.WORK_SPEED
            :workRoute&&(station==null||station.sector!=Profession.Sector.COMMERCIAL)
                ?IndustrialWork.professionalSpeed(level,worker):Employment.WALK_SPEED;
        if (planningDockPath(worker) && !startOnSupportedDockPath(level,worker,path)) return false;
        if (!worker.getNavigation().moveTo(path,speed)) return false;
        ROUTES.put(worker,new Route(target.immutable(),path.getTarget(),path,remaining(worker),level.getGameTime(),retries));
        return true;
    }

    private static boolean startOnSupportedDockPath(ServerLevel level,Villager worker,Path path){
        if(path.getNextNodeIndex()!=0||!worker.blockPosition().equals(path.getNode(0).asBlockPos()))return true;
        // A villager on the edge of a step can stand on the adjacent block
        // while the center of its own cell hangs over air.
        var position=worker.position();
        var center=path.getEntityPosAtNode(worker,0);
        double radius=worker.getBbWidth()/2.0-.02;
        if(hasStepSupport(level,worker,center,radius,position.y-.14,position.y+.01))return true;
        if(path.getNodeCount()<2)return false;
        var next=path.getEntityPosAtNode(worker,1);
        double bottom=Math.min(position.y,next.y)-.14;
        for(int sample=1;sample<=6;sample++){
            var point=position.lerp(next,sample/6.0);
            if(!hasStepSupport(level,worker,point,radius,bottom,position.y+.01))return false;
        }
        path.advance();
        return true;
    }

    private static boolean hasStepSupport(ServerLevel level,Villager worker,Vec3 point,double radius,double bottom,double top){
        var footprint=new AABB(point.x-radius,bottom,point.z-radius,point.x+radius,top,point.z+radius);
        return level.getBlockCollisions(worker,footprint).iterator().hasNext();
    }

    private static boolean advancesTowards(Villager worker,Path path,BlockPos destination){
        // A partial path may finish at the foot of a stairway before the search
        // reaches the adjacent doorway. Walk that segment and compute the remainder there.
        if(path.getNodeCount()<2||path.getEndNode()==null)return false;
        var target=Vec3.atBottomCenterOf(destination);
        var end=Vec3.atBottomCenterOf(path.getEndNode().asBlockPos());
        return end.distanceTo(target)+.75<worker.position().distanceTo(target);
    }

    private static double remaining(Villager worker){
        var path=worker.getNavigation().getPath();
        if(path==null||path.isDone())return 0;
        int next=path.getNextNodeIndex();
        double distance=worker.position().distanceTo(path.getEntityPosAtNode(worker,next));
        for(int i=next+1;i<path.getNodeCount();i++)
            distance+=path.getEntityPosAtNode(worker,i).distanceTo(path.getEntityPosAtNode(worker,i-1));
        return distance;
    }

    private static Path workPath(ServerLevel l,Villager v,BlockPos target,int accuracy,BlockPos avoid,java.util.function.Predicate<Path> permitted){
        if(accuracy==0){
            var exact=v.getNavigation().createPath(target,0);
            return exact!=null&&target.equals(exact.getTarget())?exact:null;
        }
        var options=new ArrayList<BlockPos>();
        if(l.getBlockState(target).getCollisionShape(l,target).isEmpty())options.add(target);
        for(var direction:Direction.Plane.HORIZONTAL){
            var at=target.relative(direction);
            if(l.hasChunkAt(at)&&l.getBlockState(at).getCollisionShape(l,at).isEmpty()
                &&l.getBlockState(at.above()).getCollisionShape(l,at.above()).isEmpty()
                &&!l.getBlockState(at.below()).getCollisionShape(l,at.below()).isEmpty())options.add(at);
        }
        options.sort(Comparator.comparingDouble(at->v.distanceToSqr(Vec3.atBottomCenterOf(at))));
        for(var at:options){
            if(at.equals(avoid))continue;
            var path=v.getNavigation().createPath(at,0);
            if(path!=null&&path.canReach()&&at.equals(path.getTarget())&&permitted.test(path))return path;
        }
        return null;
    }

    static void stayInField(ServerLevel l,EmploymentData.Station s,Villager v){
        stayInField(l,s,v,fieldBounds(l,s));
    }

    static boolean reachedField(ServerLevel level,EmploymentData.Station station,Villager worker){
        return fieldWorker(station)&&fieldBounds(level,station).contains(worker.position().add(0,.125,0));
    }

    private static AABB fieldBounds(ServerLevel level,EmploymentData.Station station){
        var bounds=IndustrialWork.area(level,station);
        return station.profession==Profession.BEEKEEPER?bounds.expandTowards(0,-1,0):bounds;
    }

    static void stayInField(ServerLevel l,EmploymentData.Station s,Villager v,AABB area){
        if(area.contains(v.position().add(0,.125,0))){
            if(ROUTES.remove(v)!=null)v.getNavigation().stop();
            return;
        }
        if(v.isNoAi())return;
        var route=ROUTES.get(v);
        if(route!=null&&!area.contains(Vec3.atCenterOf(route.target))&&v.distanceToSqr(area.getCenter())>400
            &&approachCell(l,v,route.target,false)==0)return;
        int size=IndustrialRules.size(l,s);
        var cells=FarmerWork.zigzag(s.pos,size);
        var candidates=new ArrayList<BlockPos>();
        for(var base:cells)for(int y=0;y<(int)area.getYsize();y++){
            var pos=new BlockPos(base.getX(),(int)area.minY+y,base.getZ());
            if(l.hasChunkAt(pos)&&l.getBlockState(pos).getCollisionShape(l,pos).isEmpty()
                &&l.getBlockState(pos.above()).getCollisionShape(l,pos.above()).isEmpty()
                &&!l.getBlockState(pos.below()).getCollisionShape(l,pos.below()).isEmpty())candidates.add(pos);
        }
        candidates.sort(Comparator.comparingDouble(pos->v.distanceToSqr(Vec3.atBottomCenterOf(pos))));
        for(var pos:candidates.stream().limit(8).toList())if(approachCell(l,v,pos,false)>=0)return;
        var center=area.getCenter();
        if(v.distanceToSqr(center)>400){
            var waypoint=DefaultRandomPos.getPosTowards(v,16,5,center,Math.PI/4);
            if(waypoint!=null&&l.hasChunkAt(BlockPos.containing(waypoint))
                &&waypoint.distanceToSqr(center)<v.distanceToSqr(center))approachCell(l,v,BlockPos.containing(waypoint),false);
        }
    }

    static boolean jumpOn(Villager v,BlockPos soil,BlockPos stem){
        if(!v.onGround()||BLOCKED.getOrDefault(v,Map.of()).getOrDefault(soil.above(),0L)>v.level().getGameTime())return false;
        v.getNavigation().stop();
        var landing = Vec3.atBottomCenterOf(soil.above());
        double clearance = (1.0 - v.getBbWidth()) / 2.0 - .02;
        if (clearance <= 0) return false;
        if (Math.abs(v.getX() - landing.x) > clearance || Math.abs(v.getZ() - landing.z) > clearance) {
            // A full-height block beside the lower farmland can catch the edge of the villager's feet.
            v.getMoveControl().setWantedPosition(landing.x, v.getY(), landing.z, Employment.WALK_SPEED);
            return true;
        }
        v.setDeltaMovement(0,v.getDeltaMovement().y,0);
        JUMPS.put(v,new Jump(soil.immutable(),stem.immutable(),v.level().getGameTime()+30));
        v.getJumpControl().jump();
        return true;
    }

    static boolean isJumping(Villager v){
        var jump=JUMPS.get(v);
        if(jump==null)return false;
        if(v.level().getGameTime()<=jump.until&&v.level().getBlockState(jump.soil).is(Blocks.FARMLAND))return true;
        JUMPS.remove(v);
        return false;
    }

    public static boolean landOnFruitSoil(ServerLevel level,Villager v,BlockPos soil,float distance){
        var jump=JUMPS.get(v);
        if(jump==null||level.getGameTime()>jump.until||!jump.soil.equals(soil))return false;
        var station=EmploymentData.get(level).assigned(v.getUUID());
        if(station==null||station.profession!=Profession.FARMER||!IndustrialWork.day(level)||!IndustrialWork.ownsNavigation(v)
            ||!FarmerWork.inside(station,IndustrialRules.size(level,station),soil.above())
            ||!level.getBlockState(soil.above()).isAir())return false;
        if(!level.hasChunkAt(jump.stem))return false;
        var stem=level.getBlockState(jump.stem);
        if(!(stem.getBlock() instanceof StemBlock)||stem.getValue(StemBlock.AGE)!=7)return false;
        boolean allowed=EventHooks.canEntityGrief(level,v)
            &&!net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.FarmlandTrampleEvent(
                level,soil,Blocks.DIRT.defaultBlockState(),distance,v)).isCanceled();
        JUMPS.remove(v);
        BLOCKED.computeIfAbsent(v,k->new HashMap<>()).put(soil.above().immutable(),level.getGameTime()+100);
        com.mojang.logging.LogUtils.getLogger().debug("Farmer {} landed at {} on soil {} with fall distance {}, allowed={}",
            v.getUUID(),v.position(),soil,distance,allowed);
        return allowed&&EmploymentData.get(level).assigned(v.getUUID())==station
            &&level.getBlockState(jump.stem)==stem&&level.getBlockState(soil).is(Blocks.FARMLAND)
            &&level.getBlockState(soil.above()).isAir();
    }

    public static boolean protectedSoil(ServerLevel level,Villager worker,BlockPos soil){
        var jobs=EmploymentData.get(level);
        if(jobs.assigned(worker.getUUID())!=null)return true;
        for(var station:jobs.stations()){
            if(station.active&&station.worker!=null&&station.profession==Profession.FARMER
                &&station.dimension.equals(level.dimension())&&Math.abs(station.pos.getX()-soil.getX())<=6
                &&Math.abs(station.pos.getZ()-soil.getZ())<=6
                &&FarmerWork.inside(station,IndustrialRules.size(level,station),soil.above()))return true;
        }
        return false;
    }

    public static boolean allowsTrample(Villager v,BlockPos soil){
        var jump=JUMPS.get(v);
        return jump!=null&&v.level().getGameTime()<=jump.until&&jump.soil.equals(soil)
            &&v.level().getBlockState(soil.above()).isAir();
    }

    public static void release(Villager worker){
        STOCK_BLOCKED.remove(worker);
        PURSUITS.remove(worker);
        if(ROUTES.containsKey(worker))stopRoute(worker);
        PICKUPS.remove(worker);
        NEXT_DISCARD.remove(worker);
        BLOCKED.remove(worker);
        JUMPS.remove(worker);
        UNREACHABLE_ITEMS.remove(worker);
        AIRBORNE_SINCE.remove(worker);
    }

    static void rescan(Villager v){PICKUPS.remove(v);}

    static void areaChanged(Villager worker){
        if(ending(worker))return;
        stopRoute(worker);
        BLOCKED.remove(worker);
        UNREACHABLE_ITEMS.remove(worker);
        rescan(worker);
    }
    public static boolean collect(ServerLevel l,EmploymentData.Station s,Villager v){
        return collect(l,s,v,false);
    }
    static long lastForestPickup(Villager worker){
        return LAST_FOREST_PICKUP.getOrDefault(worker,0L);
    }

    static boolean lumberjackPickupBlocked(Villager worker){
        return STOCK_BLOCKED.contains(worker);
    }

    private static final Set<Villager> STOCK_BLOCKED=Collections.newSetFromMap(new WeakHashMap<>());

    static boolean hasOwnForestDrops(ServerLevel level,EmploymentData.Station station,AABB area){
        return !level.getEntitiesOfClass(ItemEntity.class,area,
            item->item.isAlive()&&item.getOwner()==null&&station.id.equals(harvestStation(item))
                &&hasRoom(station,item.getItem())).isEmpty();
    }

    private static boolean collect(ServerLevel l,EmploymentData.Station s,Villager v,boolean closing){
        var state=PICKUPS.get(v);
        long now=l.getGameTime();
        var work=ProfessionalLoot.collectionFootprint(l,s);
        boolean apiary=s.profession==Profession.BEEKEEPER;
        boolean field=fieldWorker(s)&&!apiary;
        var area=apiary?work.expandTowards(0,-1,0):s.profession==Profession.LUMBERJACK
                ?LumberjackWork.pickupBounds(s,work):work;
        var search=field?pickupArea(area):area;
        ItemEntity item=state!=null&&state.item!=null&&l.getEntity(state.item) instanceof ItemEntity e?e:null;
        if (item == null && state != null && state.nextScan > now) return closing;
        boolean checkReservations=s.profession==Profession.COLLECTOR||s.profession==Profession.LUMBERJACK;
        var reservations=checkReservations?ProfessionalLoot.reservations(l,search):List.<ProfessionalLoot.Reservation>of();
        int farmReach = (IndustrialRules.maximumSize(Profession.BEEKEEPER, 5) + 1) / 2 + 1;
        var farms=EmploymentData.get(l).nearbyStations(l,search,farmReach).stream()
            .filter(other->other!=s&&fieldWorker(other)&&ProfessionalLoot.active(l,other))
            .map(other->new NeighborFarm(other,IndustrialWork.area(l,other)))
            .filter(other->pickupArea(other.area).intersects(search)).toList();
        var rejected=UNREACHABLE_ITEMS.computeIfAbsent(v,k->new HashMap<>());
        rejected.values().removeIf(until->until<=now);
        if(!eligible(l,s,area,search,farms,reservations,item,false)){
            if(item!=null)stopRoute(v);
            if(state!=null&&state.nextScan>now)return closing;
            var candidates=l.getEntitiesOfClass(ItemEntity.class,search,
                e->!rejected.containsKey(e.getUUID())&&eligible(l,s,area,search,farms,reservations,e,false,false));
            if(s.profession==Profession.LUMBERJACK){
                if(!closing&&candidates.stream().anyMatch(e->!hasRoom(s,e.getItem())))STOCK_BLOCKED.add(v);
                else STOCK_BLOCKED.remove(v);
            }
            if(!closing&&s.profession!=Profession.LUMBERJACK&&!candidates.isEmpty()
                    &&candidates.stream().noneMatch(e->hasRoom(s,e.getItem())))
            {
                var one=candidates.get(0).getItem().copy();
                one.setCount(1);
                blockedOutput(s,-1,0,List.of(one));
            }
            candidates.removeIf(e->!hasRoom(s,e.getItem()));
            var order=Comparator.<ItemEntity>comparingInt(e->area.expandTowards(0,-1,0).contains(e.position())?0:1);
            if(s.profession==Profession.LUMBERJACK){
                // Collect this tree's timber near the current footing before descending for its outer drops.
                order=order.thenComparingInt(e->s.id.equals(harvestStation(e))
                    &&e.getItem().is(net.minecraft.tags.ItemTags.LOGS)?0:1)
                    .thenComparingInt(e->e.getItem().is(net.minecraft.tags.ItemTags.SAPLINGS)?0:1)
                    .thenComparingInt(e->s.id.equals(harvestStation(e))?0:1)
                    .thenComparingInt(e->e.getY()>=v.getY()-1.01?0:1);
            }
            item=candidates.stream().min(order.thenComparingDouble(v::distanceToSqr)).orElse(null);
            if(item!=null||!closing)PICKUPS.put(v,new Pickup(item==null?null:item.getUUID(),now+(closing?10:20)));
            else PICKUPS.remove(v);
        }
        if(item==null){
            if(!closing)return false;
            // Tile drops may still have their vanilla pickup delay at a time jump.
            boolean pending=!l.getEntitiesOfClass(ItemEntity.class,search,e->e.hasPickUpDelay()
                &&eligible(l,s,area,search,farms,reservations,e,true)&&!rejected.containsKey(e.getUUID())).isEmpty();
            if(pending)PICKUPS.put(v,new Pickup(null,now+5));
            return pending;
        }
        boolean raised=s.profession==Profession.LUMBERJACK&&s.id.equals(harvestStation(item))
            &&item.getItem().is(net.minecraft.tags.ItemTags.LOGS);
        boolean fromBank=field&&!v.isInWater()&&(item.isInWater()
            ||l.getFluidState(item.blockPosition()).is(net.minecraft.tags.FluidTags.WATER));
        boolean avoidContainers=s.profession==Profession.COLLECTOR;
        boolean avoidLivestock=s.profession==Profession.BUTCHER&&s.industry.contains("husbandry_pending_width");
        if(!pickupReach(l,v,item,raised,fromBank)||!field&&!area.contains(v.position())){
            var selected=item;
            int travel=avoidContainers
                ?br.com.kraftcity.commerce.BakerWork.withLongPathSearch(v,()->approachPickup(l,v,selected,area,farms,field,raised,true,false))
                :approachPickup(l,v,item,area,farms,field,raised,false,avoidLivestock);
            if(travel==0){
                if((s.profession!=Profession.LUMBERJACK&&!avoidContainers&&!avoidLivestock)||pickupProgress(v,item,now))return true;
                stopRoute(v);
            }
            if(!pickupReach(l,v,item,raised,fromBank)||!field&&!area.contains(v.position())){
                rejected.put(item.getUUID(),now+30);
                rescan(v);
                return closing;
            }
        }
        if(IndustrialWork.allowed(l,s,v,item.blockPosition(),item,switch(s.profession){case BEEKEEPER->"apiary_collect";case FARMER->"farmer_collect";case LUMBERJACK->"lumberjack_collect";default->"worker_collect";})
            &&eligible(l,s,area,search,farms,checkReservations?ProfessionalLoot.reservations(l,search):reservations,item,false)
            &&(field||area.contains(v.position()))&&pickupReach(l,v,item,raised,fromBank)
            &&Employment.valid(l, v)&&v.getUUID().equals(s.worker)){
            var take=item.getItem().copy();
            while(!take.isEmpty()&&!IndustrialWork.insert(s,take,false))take.shrink(1);
            if(!take.isEmpty()&&IndustrialWork.insert(s,take,true)){
                var remaining=item.getItem().copy();
                remaining.shrink(take.getCount());
                v.take(item,take.getCount());
                if(s.profession==Profession.COLLECTOR)IndustrialRules.progress(l,s);
                if(s.profession==Profession.LUMBERJACK&&s.id.equals(harvestStation(item)))LAST_FOREST_PICKUP.put(v,now);
                if(remaining.isEmpty())item.discard();else item.setItem(remaining);
                PURSUITS.remove(v);
                stopRoute(v);
                rescan(v);
                return true;
            }
        }
        rejected.put(item.getUUID(),now+100);
        rescan(v);
        return closing;
    }
    private static boolean pickupProgress(Villager worker,ItemEntity item,long now){
        // Edge adjustments and paths around containers can repeat without moving closer.
        // Release a stalled drop temporarily so another task or a fresh approach can proceed.
        var id=item.getUUID();
        var prior=PURSUITS.get(worker);
        double distance=worker.position().distanceTo(item.position());
        if(prior==null||!prior.item().equals(id)||distance+.25<prior.closest()){
            PURSUITS.put(worker,new Pursuit(id,distance,now));
            return true;
        }
        if(now-prior.lastProgress()<100)return true;
        PURSUITS.remove(worker);
        return false;
    }

    private static boolean pickupReach(ServerLevel level,Villager worker,ItemEntity item,boolean raised,boolean fromBank){
        var box=item.getBoundingBox();
        var position=worker.position();
        double x=Math.clamp(position.x,box.minX,box.maxX);
        // Lean down from a solid bank to reach a floating item below foot level.
        // The same distance and collision ray still apply.
        double handY=raised?Math.clamp(box.getCenter().y,position.y+.45,position.y+1.45)
            :position.y+(fromBank?.1:.45);
        double y=Math.clamp(handY,box.minY,box.maxY);
        double z=Math.clamp(position.z,box.minZ,box.maxZ);
        return new Vec3(position.x,handY,position.z).distanceToSqr(x,y,z)<=1.21
            &&(visible(level,worker,new Vec3(x,y,z),null)||visible(level,worker,box.getCenter(),null));
    }

    private static int approachPickup(ServerLevel level,Villager worker,ItemEntity item,AABB area,List<NeighborFarm> farms,
                                      boolean field,boolean raised,boolean avoidContainers,boolean avoidLivestock){
        var origin=BlockPos.containing(item.position().add(0,.2,0));
        var current=ROUTES.get(worker);
        var cells=new ArrayList<BlockPos>();
        for(var mutable:BlockPos.betweenClosed(origin.offset(-1,raised?-2:-1,-1),origin.offset(1,1,1))){
            var at=mutable.immutable();
            if(!level.hasChunkAt(at)||!level.getFluidState(at).isEmpty())continue;
            var foot=Vec3.atBottomCenterOf(at);
            if((!field&&!area.contains(foot))||exclusiveNeighbor(area,farms,foot)||item.getY()-foot.y>(raised?2.05:.95)||foot.y-item.getY()>.95||item.position().distanceToSqr(foot.x,item.getY(),foot.z)>1.56
                ||!level.noCollision(worker,worker.getBoundingBox().move(foot.subtract(worker.position())))
                ||level.getBlockState(at.below()).getCollisionShape(level,at.below()).isEmpty())continue;
            cells.add(at);
        }
        cells.sort(Comparator.<BlockPos>comparingInt(at->current!=null&&current.target.equals(at)?0:1)
            .thenComparingDouble(at->worker.distanceToSqr(Vec3.atBottomCenterOf(at))));
        for(var at:cells){
            int travel=approach(level,worker,at,.68,0,path->{
                if(avoidContainers&&!collisionClear(level,worker,path,true))return false;
                if(avoidLivestock&&!clearOfNearbyLivestock(level,worker,path))return false;
                var start=worker.position();
                boolean startsOutside=!field&&!area.contains(start)||exclusiveNeighbor(area,farms,start);
                boolean enteredOwnRoute=!startsOutside;
                int previousY=worker.blockPosition().getY();
                for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++){
                    var node=path.getNode(i).asBlockPos();
                    // A descent that cannot be walked back can trap the worker below the job.
                    if(!field&&node.getY()<previousY-1)return false;
                    previousY=node.getY();
                    var foot=Vec3.atBottomCenterOf(node);
                    boolean exclusive=(!field&&!area.contains(foot))||exclusiveNeighbor(area,farms,foot);
                    if(!exclusive)enteredOwnRoute=true;
                    else if(enteredOwnRoute)return false;
                }
                return true;
            });
            if(travel==0||travel==1&&moveToPickupEdge(level,worker,item,at))return 0;
            if(travel==1&&raised&&item.getY()>worker.getY()+.95){
                var eye=worker.getEyePosition();
                var jumpEye=eye.add(0,.85,0);
                if(visible(level,worker,jumpEye,null)
                        &&level.clip(new ClipContext(jumpEye,item.getBoundingBox().getCenter(),ClipContext.Block.COLLIDER,
                            ClipContext.Fluid.NONE,worker)).getType()==HitResult.Type.MISS){
                    if(worker.onGround())worker.getJumpControl().jump();
                    return 0;
                }
            }
        }
        return -1;
    }

    private static boolean moveToPickupEdge(ServerLevel level,Villager worker,ItemEntity item,BlockPos cell){
        if(!worker.onGround())return false;
        var foot=Vec3.atBottomCenterOf(cell);
        var horizontal=new Vec3(item.getX()-foot.x,0,item.getZ()-foot.z);
        if(horizontal.lengthSqr()<.2)return false;
        var edge=foot.add(horizontal.normalize().scale(.36));
        var offset=new Vec3(edge.x-worker.getX(),0,edge.z-worker.getZ());
        if(offset.lengthSqr()<.013||!level.noCollision(worker,worker.getBoundingBox().move(offset))
            ||!visible(level,worker,worker.getEyePosition().add(offset),null))return false;
        worker.getMoveControl().setWantedPosition(edge.x,worker.getY(),edge.z,.55);
        return true;
    }

    private record NeighborFarm(EmploymentData.Station station,net.minecraft.world.phys.AABB area){}
    private static net.minecraft.world.phys.AABB pickupArea(net.minecraft.world.phys.AABB area){
        return area.inflate(1,0,1).expandTowards(0,-1,0);
    }

    private static boolean exclusiveNeighbor(net.minecraft.world.phys.AABB area,List<NeighborFarm> farms,Vec3 point){
        return !area.expandTowards(0,-1,0).contains(point)
            &&farms.stream().anyMatch(farm->farm.area.expandTowards(0,-1,0).contains(point));
    }

    private static boolean eligible(ServerLevel l,EmploymentData.Station s,net.minecraft.world.phys.AABB area,
                                    net.minecraft.world.phys.AABB search,List<NeighborFarm> farms,List<ProfessionalLoot.Reservation> reservations,ItemEntity e,boolean allowDelay){
        return eligible(l,s,area,search,farms,reservations,e,allowDelay,true);
    }

    private static boolean eligible(ServerLevel l,EmploymentData.Station s,net.minecraft.world.phys.AABB area,
                                    net.minecraft.world.phys.AABB search,List<NeighborFarm> farms,List<ProfessionalLoot.Reservation> reservations,
                                    ItemEntity e,boolean allowDelay,boolean requireRoom){
        if(e==null||e.getOwner()!=null||!e.isAlive()||!allowDelay&&e.hasPickUpDelay()||!search.contains(e.position())||!l.hasChunkAt(e.blockPosition()))return false;
        if(!ProfessionalLoot.eligible(l,s,e,reservations))return false;
        var point=e.position();
        if(exclusiveNeighbor(area,farms,point))return false;
        UUID source=harvestStation(e);
        if(s.profession==Profession.LUMBERJACK){
            var workplace=IndustrialWork.area(l,s);
            if(!workplace.contains(point)){
                if(s.id.equals(source)){
                    // Keep the certified drops from the active tree available, including split trunks.
                    if(!LumberjackWork.forestPickupArea(workplace).contains(point)
                            &&!LumberjackWork.certifiedPickupBounds(s,workplace).contains(point))return false;
                }else if(!LumberjackWork.forestPickupArea(workplace).contains(point)
                        ||!ProfessionalLoot.forestResource(e.getItem())
                        ||ProfessionalLoot.reservedForOther(l,s,e,reservations,false))return false;
            }
        }
        if(source!=null&&!source.equals(s.id)){
            var owner=EmploymentData.get(l).station(source);
            if(s.profession!=Profession.COLLECTOR&&ProfessionalLoot.active(l,owner))return false;
        }
        if(s.profession!=Profession.COLLECTOR&&!s.id.equals(source)){
            boolean inside=area.expandTowards(0,-1,0).contains(point);
            double distance=point.distanceToSqr(Vec3.atCenterOf(s.pos));
            for(var other:farms){
                if(!pickupArea(other.area).contains(point)||!ProfessionalLoot.matches(l,other.station,e.getItem()))continue;
                boolean otherInside=other.area.expandTowards(0,-1,0).contains(point);
                double otherDistance=point.distanceToSqr(Vec3.atCenterOf(other.station.pos));
                if(otherInside&&!inside||otherInside==inside&&(otherDistance<distance
                    ||otherDistance==distance&&other.station.id.compareTo(s.id)<0))return false;
            }
        }
        return !requireRoom||hasRoom(s,e.getItem());
    }

    private static boolean hasRoom(EmploymentData.Station s,ItemStack stack){
        for(int i=0;i<EmploymentData.COMMON;i++){
            var stored=s.getItem(i);
            if(stored.isEmpty()||ItemStack.isSameItemSameComponents(stored,stack)&&stored.getCount()<stored.getMaxStackSize())return true;
        }
        return false;
    }

    public static boolean supports(ServerLevel level,BlockPos pos){
        return DiscardChests.at(level,pos)!=null||DiscardChests.capability(level,pos)!=null;
    }
    private static ItemStack excess(EmploymentData.Station s,int slot,Map<Item,Integer> remaining){
        var stack=s.getItem(slot);
        if(!fieldWorker(s)){
            if(IndustrialRules.husbandry(s.profession)&&(stack.is(net.minecraft.tags.ItemTags.LOGS)
                    ||stack.getItem() instanceof net.minecraft.world.item.BlockItem part
                        &&(part.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock
                            ||part.getBlock().defaultBlockState().is(net.minecraft.tags.BlockTags.FENCES))))return ItemStack.EMPTY;
            boolean reserved=switch(s.profession){
                case LUMBERJACK->LumberjackWork.sapling(stack)||LumberjackWork.cutTicks(stack)>0;
                case BUTCHER->stack.is(net.minecraft.tags.ItemTags.AXES)||IndustrialWork.butcherFood(stack)
                    ||stack.is(net.minecraft.world.item.Items.BUCKET)
                    ||stack.is(net.minecraft.tags.ItemTags.LOGS);
                case SHEPHERD->stack.is(net.minecraft.world.item.Items.SHEARS)||stack.is(net.minecraft.world.item.Items.WHEAT);
                case BREEDER -> IndustrialWork.breederFood(stack) || stack.is(net.minecraft.world.item.Items.BUCKET)
                        || stack.is(net.minecraft.world.item.Items.BOWL) || stack.is(net.minecraft.world.item.Items.SHEARS);
                case WOLF_TRAINER->stack.is(net.minecraft.world.item.Items.BONE)
                    ||stack.is(net.minecraft.tags.ItemTags.MEAT);
                case FISHERMAN->stack.getItem() instanceof net.minecraft.world.item.FishingRodItem
                    ||stack.is(net.minecraft.world.item.Items.STRING)||stack.is(net.minecraft.world.item.Items.STICK)
                    ||stack.is(net.minecraft.tags.ItemTags.LOGS)||stack.is(net.minecraft.tags.ItemTags.PLANKS);
                case MINER->stack.is(net.minecraft.tags.ItemTags.PICKAXES)
                    ||stack.is(net.minecraft.tags.ItemTags.LOGS)||stack.is(net.minecraft.tags.ItemTags.PLANKS)
                    ||stack.is(net.minecraft.world.item.Items.COAL)||stack.is(net.minecraft.world.item.Items.CHARCOAL)
                    ||stack.is(net.minecraft.world.item.Items.STICK)||stack.is(net.minecraft.world.item.Items.TORCH)
                    ||stack.getItem() instanceof net.minecraft.world.item.BlockItem part
                      &&part.getBlock() instanceof net.minecraft.world.level.block.StairBlock;
                case COLLECTOR->false;
                default->true;
            };
            return reserved?ItemStack.EMPTY:stack;
        }
        if(s.profession==Profession.BEEKEEPER){
            if(ApiaryHiveStock.isHive(stack)||stack.is(net.minecraft.tags.ItemTags.PLANKS)||stack.is(net.minecraft.tags.ItemTags.LOGS))return ItemStack.EMPTY;
            for(int input=0;input<3;input++)if(ApiaryWork.validInput(input,stack))return ItemStack.EMPTY;
            if(!stack.is(net.minecraft.world.item.Items.HONEYCOMB))return stack;
            int left=remaining.getOrDefault(stack.getItem(),ApiaryHiveStock.COMB_RESERVE);
            int keep=Math.min(left,stack.getCount());
            remaining.put(stack.getItem(),left-keep);
            var surplus=stack.copy();
            surplus.shrink(keep);
            return surplus;
        }
        if(stack.isEmpty()||stack.is(net.minecraft.tags.ItemTags.HOES)
            ||stack.is(net.minecraft.world.item.Items.BONE_MEAL)||stack.is(net.minecraft.world.item.Items.WATER_BUCKET))return ItemStack.EMPTY;
        int keep=0;
        if(FarmerWork.plant(stack)!=null){
            int left=remaining.getOrDefault(stack.getItem(),10);
            keep=Math.min(left,stack.getCount());
            remaining.put(stack.getItem(),left-keep);
        }
        var result=stack.copy();
        result.shrink(keep);
        return result;
    }
    private record StockRequirement(java.util.UUID worker,ItemStack ingredient,int amount,List<ItemStack> outputs){}
    private static final Map<EmploymentData.Station,StockRequirement> BLOCKED_OUTPUT=new WeakHashMap<>();
    private static final Map<Villager,Long> NEXT_PRESSURE_DISCARD=new WeakHashMap<>();

    static void blockedOutput(EmploymentData.Station station,int consumed,int amount,List<ItemStack> outputs){
        var ingredient=consumed>=0&&consumed<EmploymentData.COMMON?station.getItem(consumed).copy():ItemStack.EMPTY;
        BLOCKED_OUTPUT.put(station,new StockRequirement(station.worker,ingredient,amount,outputs.stream()
            .filter(stack->!stack.isEmpty()).map(ItemStack::copy).toList()));
    }

    static boolean roomForUnpredictableLoot(EmploymentData.Station station){
        for(int slot=0;slot<EmploymentData.COMMON;slot++)if(station.getItem(slot).isEmpty())return true;
        BLOCKED_OUTPUT.put(station,new StockRequirement(station.worker,ItemStack.EMPTY,0,List.of()));
        return false;
    }

    static boolean relieveStockPressure(ServerLevel level,EmploymentData.Station station,Villager worker){
        if(worker.isNoAi())return false;
        var need=BLOCKED_OUTPUT.get(station);
        if(need!=null&&!worker.getUUID().equals(need.worker)){
            BLOCKED_OUTPUT.remove(station);
            need=null;
        }
        var items=offers(station);
        if(need!=null){
            var ingredient=need.ingredient;
            int input=ingredient.isEmpty()?-1:IndustrialWork.find(station,
                stack->ItemStack.isSameItemSameComponents(ingredient,stack),0,EmploymentData.COMMON);
            boolean fits=need.outputs.isEmpty()?roomForUnpredictableLoot(station):
                IndustrialWork.exchange(station,input,need.amount,need.outputs,false);
            if(fits){
                BLOCKED_OUTPUT.remove(station);
                stopRoute(worker);
                rescan(worker);
                return false;
            }
        }else if(!station.recoverIndustrialStorage()){
            if(!DiscardChests.hasOffers(items))return false;
            for(int slot=0;slot<EmploymentData.COMMON;slot++){
                var stack=station.getItem(slot);
                if(stack.isEmpty()||ProfessionalLoot.matches(station.profession,stack)&&hasRoom(station,stack))return false;
            }
        }

        long now=level.getGameTime();
        // A rejected discard cannot own the work tick. Tasks that consume stock
        // may create room while the next delivery attempt is waiting.
        if(now<NEXT_PRESSURE_DISCARD.getOrDefault(worker,0L))return false;
        var destination=br.com.kraftcity.logistics.DiscardBinding.boundPosition(level,station);
        if(destination!=null&&DiscardChests.accepts(level,station,worker,destination,items)){
            br.com.kraftcity.employment.WorkplaceVisits.allowSupplyVisit(worker);
            int travel=br.com.kraftcity.commerce.BakerWork.approachTarget(level,worker,destination,
                ()->approachBakeryDiscard(level,worker,station,destination,items));
            if(travel==0)return true;
            stopRoute(worker);
            if(travel>0){
                int offered=Arrays.stream(items).sum();
                DiscardChests.deposit(level,station,worker,destination,items,"deposit");
                rescan(worker);
                int deposited=offered-Arrays.stream(items).sum();
                if(deposited>0){
                    FishermanWork.discarded(station,items);
                    ProfessionalReturn.request(level,station,worker,"discard_pressure");
                    com.mojang.logging.LogUtils.getLogger().debug(
                        "Worker {} deposited {} items under stock pressure at {}",worker.getUUID(),deposited,destination);
                    return true;
                }
                IndustrialWork.alert(level,station,"discard_pressure","O baú vinculado não aceitou o descarte.");
            }else{
                IndustrialWork.alert(level,station,"discard_pressure","O estoque está cheio. O baú vinculado está inacessível.");
            }
        }else{
            IndustrialWork.alert(level,station,"discard_pressure","O estoque está cheio. Aguarde espaço e acesso ao baú vinculado.");
        }
        NEXT_PRESSURE_DISCARD.put(worker,now+40);
        return false;
    }

    static boolean deliverCollected(ServerLevel level,EmploymentData.Station station,Villager worker){
        boolean butcher=station.profession==Profession.BUTCHER;
        if(IndustrialWork.eveningOnly(station.profession)&&!butcher)return false;
        long now=level.getGameTime();
        if(now<NEXT_DISCARD.getOrDefault(worker,0L))return false;
        var items=offers(station);
        if(!DiscardChests.hasOffers(items)){
            if(butcher)NEXT_DISCARD.put(worker,now+20);
            return false;
        }
        var binding=br.com.kraftcity.logistics.DiscardBinding.boundPosition(level,station);
        var destinations=station.profession==Profession.LUMBERJACK||station.profession==Profession.FISHERMAN
            ?binding==null?List.<BlockPos>of():List.of(binding)
            :br.com.kraftcity.logistics.DiscardBinding.destinations(level,station,IndustrialWork.area(level,station));
        for(var destination:destinations){
            if(!DiscardChests.accepts(level,station,worker,destination,items))continue;
            int travel=approachDiscard(level,worker,destination,station,items);
            if(travel==0)return true;
            if(travel>0){
                stopRoute(worker);
                int offered=Arrays.stream(items).sum();
                DiscardChests.deposit(level,station,worker,destination,items,"deposit");
                if(Arrays.stream(items).sum()<offered){
                    FishermanWork.discarded(station,items);
                    ProfessionalReturn.request(level,station,worker,"deposit");
                }
                NEXT_DISCARD.put(worker,now+40);
                return true;
            }
        }
        if(ROUTES.containsKey(worker))stopRoute(worker);
        NEXT_DISCARD.put(worker,now+40);
        if(butcher)
            IndustrialWork.alert(level,station,"butcher_discard","O descarte do Açougueiro aguarda espaço e acesso ao baú.");
        return false;
    }

    static int[] offers(EmploymentData.Station station){
        Map<Item,Integer> remaining=new HashMap<>();
        boolean butcher=station.profession==Profession.BUTCHER;
        int[] amounts=new int[butcher?EmploymentData.PAYMENT:EmploymentData.TOOL];
        for(int slot=0;slot<EmploymentData.COMMON;slot++)amounts[slot]=excess(station,slot,remaining).getCount();
        if(station.sector==Profession.Sector.INDUSTRIAL)
            for(int slot=EmploymentData.COMMON;slot<EmploymentData.TOOL;slot++)
                amounts[slot]=station.profession==Profession.FISHERMAN
                    ?excess(station,slot,remaining).getCount():station.getItem(slot).getCount();
        if(butcher){
            int[] reserve=new int[EmploymentData.PAYMENT];
            Arrays.fill(reserve,ButcherFoodSupply.RESERVE);
            for(int slot=EmploymentData.INPUT_A;slot<EmploymentData.PAYMENT;slot++)
                amounts[slot]=butcherSurplus(station.getItem(slot),reserve,0);
            for(int slot=0;slot<EmploymentData.COMMON;slot++)
                amounts[slot]=butcherSurplus(station.getItem(slot),reserve,amounts[slot]);
        }
        return amounts;
    }

    private static int butcherSurplus(ItemStack stack,int[] reserve,int fallback){
        int input=ButcherFoodSupply.reserveSlot(stack);
        if(input<0)return fallback;
        int kept=Math.min(reserve[input],stack.getCount());
        reserve[input]-=kept;
        return stack.getCount()-kept;
    }

    public static int approachDiscard(ServerLevel level,Villager worker,BlockPos pos){
        return approachDiscard(level,worker,pos,null,null);
    }

    public static int approachSupply(ServerLevel level, Villager worker, BlockPos pos,
                                     java.util.function.Predicate<net.neoforged.neoforge.items.IItemHandler> hasSupply,
                                     java.util.function.Function<Direction,net.neoforged.neoforge.items.IItemHandler> supply) {
        return approachInventory(level, worker, pos, hasSupply, supply,
                path->safeDiscardPath(level,worker,path)&&collisionClear(level,worker,path,true),true);
    }

    public static int approachBakeryDiscard(ServerLevel level,Villager worker,EmploymentData.Station station,
                                             BlockPos pos,int[] offers){
        return approachBakeryDiscard(level,worker,station,pos,station,offers);
    }

    public static int approachBakeryDiscard(ServerLevel level,Villager worker,EmploymentData.Station station,
                                             BlockPos pos,net.minecraft.world.Container stock,int[] offers){
        var container=DiscardChests.at(level,pos);
        var tile=container==null?DiscardChests.capability(level,pos):null;
        var local=container==null?null:new net.neoforged.neoforge.items.wrapper.InvWrapper(container);
        return approachInventory(level,worker,pos,handler->DiscardChests.accepts(handler,stock,offers),
                side->local!=null?local:DiscardChests.handler(tile,worker,side),
                path->safeDiscardPath(level,worker,path)&&collisionClear(level,worker,path,true)
                    &&(!IndustrialWork.eveningOnly(station.profession)||clearOfNearbyLivestock(level,worker,path)),true);
    }

    private static int approachDiscard(ServerLevel level,Villager worker,BlockPos pos,EmploymentData.Station station,int[] offers){
        var tile=DiscardChests.capability(level,pos);
        if(station!=null&&IndustrialWork.eveningOnly(station.profession)){
            var pen=IndustrialWork.area(level,station);
            if(pen.contains(Vec3.atBottomCenterOf(pos))&&!pen.contains(worker.position())
                    &&ButcherFence.enterSupplyPen(level,station,worker))return 0;
            return br.com.kraftcity.commerce.BakerWork.approachTarget(level,worker,pos,
                ()->approachBakeryDiscard(level,worker,station,pos,offers));
        }
        return approachInventory(level,worker,pos,handler->station==null||DiscardChests.accepts(handler,station,offers),
            side->DiscardChests.handler(tile,worker,side),path->safeDiscardPath(level,worker,path),false);
    }

    private static int approachInventory(ServerLevel level,Villager worker,BlockPos pos,
                                         java.util.function.Predicate<net.neoforged.neoforge.items.IItemHandler> accepts,
                                         java.util.function.Function<Direction,net.neoforged.neoforge.items.IItemHandler> inventory,
                                         java.util.function.Predicate<Path> permitted,boolean useAccessCells){
        boolean customInventory=DiscardChests.capability(level,pos)!=null;
        if(!useAccessCells&&!customInventory){
            int result=approach(level,worker,pos,1.65,1,permitted);
            if(result==0)INVENTORY_TRIPS.put(worker,level.getGameTime()+20);
            return result==1&&!visible(level,worker,Vec3.atCenterOf(pos),pos)?-1:result;
        }
        var center=Vec3.atCenterOf(pos);
        if(worker.distanceToSqr(center)<=2.72&&canUseInventory(level,worker,pos,inventory,accepts))return 1;
        var access=new ArrayList<BlockPos>();
        for(var side:Direction.Plane.HORIZONTAL){
            var at=pos.relative(side);
            var handler=inventory.apply(side);
            if(!level.hasChunkAt(at)||handler==null||!accepts.test(handler))continue;
            for(int y=0;y>=-1;y--){
                var feet=at.above(y);
                if(inventoryLanding(level,worker,pos,feet,customInventory))access.add(feet);
            }
        }
        for(var face:List.of(Direction.UP,Direction.DOWN)){
            var handler=inventory.apply(face);
            if(handler==null||!accepts.test(handler))continue;
            var feet=face==Direction.UP?pos.above():pos.below(2);
            if(inventoryLanding(level,worker,pos,feet,customInventory)
                &&(customInventory||level.getBlockState(feet.above()).getCollisionShape(level,feet.above()).isEmpty()))access.add(feet);
        }
        var established=customInventory?ROUTES.get(worker):null;
        access.sort(Comparator.<BlockPos>comparingInt(at->established!=null&&at.equals(established.target)?0:1)
            .thenComparingDouble(at->worker.distanceToSqr(Vec3.atBottomCenterOf(at))));
        for(var feet:access){
            int travel=approach(level,worker,feet,.68,0,
                customInventory?path->permitted.test(path)&&collisionClear(level,worker,path,true):permitted);
            if(travel==0){
                INVENTORY_TRIPS.put(worker,level.getGameTime()+20);
                return 0;
            }
            // Vanilla containers can be reached from an adjacent step below the container center.
            if(travel==1&&(!customInventory||worker.distanceToSqr(center)<=2.72)
                &&canUseInventory(level,worker,pos,inventory,accepts))return 1;
        }
        return -1;
    }

    private static boolean inventoryLanding(ServerLevel level,Villager worker,BlockPos inventory,BlockPos feet,boolean customInventory){
        if(!level.hasChunkAt(feet)||level.getBlockState(feet.below()).getCollisionShape(level,feet.below()).isEmpty())return false;
        if(!customInventory)return level.getBlockState(feet).getCollisionShape(level,feet).isEmpty();
        var position=Vec3.atBottomCenterOf(feet);
        var center=Vec3.atCenterOf(inventory);
        var standing=worker.getBoundingBox().move(position.subtract(worker.position())).deflate(.02);
        if(level.getBlockCollisions(worker,standing).iterator().hasNext())return false;
        var eye=position.add(0,worker.getEyeHeight(),0);
        var hit=level.clip(new ClipContext(eye,center,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,worker));
        return hit.getType()==HitResult.Type.MISS||hit.getBlockPos().equals(inventory);
    }

    private static boolean canUseInventory(ServerLevel level,Villager worker,BlockPos pos,
                                         java.util.function.Function<Direction,net.neoforged.neoforge.items.IItemHandler> inventory,
                                         java.util.function.Predicate<net.neoforged.neoforge.items.IItemHandler> accepts){
        if(!visible(level,worker,Vec3.atCenterOf(pos),pos))return false;
        var handler=inventory.apply(DiscardChests.interactionSide(pos,worker));
        return handler!=null&&accepts.test(handler);
    }

    private static boolean safeDiscardPath(ServerLevel level,Villager worker,Path path){
        // Farmland's walking surface is one sixteenth below the normal path node height.
        BlockPos previous=BlockPos.containing(worker.position().add(0,.125,0));
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++){
            var next=path.getNode(i).asBlockPos();
            if(!level.hasChunkAt(next))return false;
            if(next.getY()!=previous.getY()&&(farmlandAt(level,previous)||farmlandAt(level,next)))return false;
            previous=next;
        }
        return true;
    }

    private static boolean farmlandAt(ServerLevel level,BlockPos feet){
        return level.getBlockState(feet.below()).is(net.minecraft.world.level.block.Blocks.FARMLAND);
    }

    static void depositDirect(ServerLevel level,EmploymentData.Station station,Villager worker){
        var items=offers(station);
        for(var pos:br.com.kraftcity.logistics.DiscardBinding.destinations(level,station,IndustrialWork.area(level,station))){
            if(!DiscardChests.hasOffers(items))break;
            DiscardChests.deposit(level,station,worker,pos,items,"deposit");
        }
    }

    public static boolean fieldWorker(EmploymentData.Station station){
        return station!=null&&(station.profession==Profession.FARMER||station.profession==Profession.BEEKEEPER);
    }

    public static boolean ending(Villager v){
        if(!(v.level() instanceof ServerLevel l))return false;
        var s=EmploymentData.get(l).assigned(v.getUUID());
        return s!=null&&IndustrialWork.industrial(s)&&s.industry.contains("farmer_discard_until")
            &&s.industry.getLongOr("farmer_discard_until", 0L)>l.getGameTime();
    }

    public static boolean inventoryTrip(Villager worker){
        var until=INVENTORY_TRIPS.get(worker);
        return until!=null&&worker.level().getGameTime()<until;
    }

    public static void stopRoute(Villager v){
        LIVESTOCK_ROUTES.remove(v);
        INVENTORY_TRIPS.remove(v);
        ROUTES.remove(v);
        AIRBORNE_SINCE.remove(v);
        v.getNavigation().stop();
        v.getMoveControl().setWantedPosition(v.getX(),v.getY(),v.getZ(),0);
        v.setSpeed(0);
        v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        v.getBrain().eraseMemory(MemoryModuleType.PATH);
    }

    public static void cancelClosingForDanger(ServerLevel level,Villager worker){
        var station=EmploymentData.get(level).assigned(worker.getUUID());
        if(!fieldWorker(station))return;
        if(station.industry.contains("farmer_discard_until"))finishClosing(station,worker);
        station.industry.putLong("farmer_discard_day",Math.floorDiv(level.getDayTime(),24000)+1);
        station.setChanged();
    }

    /** Called before the resident sleep routine, after emergency navigation. */
    public static boolean beforeHome(ServerLevel l,Villager v){
        if(v.isNoAi())return false;
        var s=EmploymentData.get(l).assigned(v.getUUID());
        if(s==null||!IndustrialWork.industrial(s)||!l.hasChunkAt(s.pos)||!Employment.valid(l, v))return false;
        if(IndustrialWork.day(l)){
            if(s.industry.contains("farmer_discard_day")){
                if(s.industry.contains("farmer_discard_until"))finishClosing(s,v);
                s.industry.remove("farmer_discard_day");
                s.setChanged();
            }
            return false;
        }
        if(!br.com.residenciasaldeoes.VillagerResidenceEvents.sunsetHours(l.getDayTime())){
            if(s.industry.contains("farmer_discard_until"))finishDiscard(l,s,v);
            return false;
        }
        if(Employment.fleeing(v)||v.isSleeping()||l.isThundering()
            ||v.getPersistentData().getBooleanOr("residenciasaldeoes_home_return_forced", false)
            ||v.getLastHurtByMob()!=null&&v.getLastHurtByMob().isAlive())return false;
        long cycle=Math.floorDiv(l.getDayTime(),24000)+1;
        long now=l.getGameTime();
        if(s.industry.getLongOr("farmer_discard_day", 0L)!=cycle){
            s.industry.putLong("farmer_discard_day",cycle);
            s.industry.putLong("farmer_discard_until",now+220);
            s.industry.putLong("farmer_pickup_until",now+120);
            s.industry.remove("farmer_discard_pos");
            s.industry.remove("farmer_discard_tried");
            stopRoute(v);
            rescan(v);
            com.mojang.logging.LogUtils.getLogger().debug("Farmer {} at {} starts closing at time {}",
                v.getUUID(),v.position(),l.getDayTime());
            s.setChanged();
        }
        if(!s.industry.contains("farmer_discard_until"))return false;
        if(now>=s.industry.getLongOr("farmer_discard_until", 0L)){
            finishDiscard(l,s,v);
            return false;
        }
        if(s.industry.contains("farmer_pickup_until")){
            if(now<s.industry.getLongOr("farmer_pickup_until", 0L)&&EventHooks.canEntityGrief(l,v)){
                if(collect(l,s,v,true))return true;
            }
            s.industry.remove("farmer_pickup_until");
            stopRoute(v);
            s.setChanged();
        }
        var tried=new HashSet<Long>();
        for(long at:s.industry.getLongArray("farmer_discard_tried").orElseGet(() -> new long[0]))tried.add(at);
        if(seekDiscard(l,s,v,tried))return true;
        finishDiscard(l,s,v);
        return false;
    }

    private static void finishDiscard(ServerLevel level,EmploymentData.Station station,Villager worker){
        if(DiscardChests.hasOffers(offers(station)))
            IndustrialWork.alert(level,station,"discard_pending","Descarte pendente: os recursos serão mantidos até o próximo expediente encerrar.");
        finishClosing(station,worker);
    }

    /** A successful transfer releases the walking command before another task can take control. */
    private static boolean seekDiscard(ServerLevel level,EmploymentData.Station station,Villager worker,Set<Long> tried){
        long now=level.getGameTime();
        boolean husbandry=IndustrialWork.eveningOnly(station.profession);
        if(now<NEXT_DISCARD.getOrDefault(worker,0L))return husbandry;
        var items=offers(station);
        if(!DiscardChests.hasOffers(items))return false;
        var destinations=new ArrayList<>(br.com.kraftcity.logistics.DiscardBinding.destinations(level,station,IndustrialWork.area(level,station)));
        if(husbandry||station.profession==Profession.FISHERMAN){
            var bound=br.com.kraftcity.logistics.DiscardBinding.boundPosition(level,station);
            destinations.removeIf(pos->!pos.equals(bound));
        }
        if(station.industry.contains("farmer_discard_pos")){
            var previous=BlockPos.of(station.industry.getLongOr("farmer_discard_pos", 0L));
            if(destinations.remove(previous))destinations.add(0,previous);
        }
        for(var pos:destinations){
            if(!DiscardChests.hasOffers(items))break;
            if(tried.contains(pos.asLong())||!DiscardChests.accepts(level,station,worker,pos,items))continue;
            station.industry.putLong("farmer_discard_pos",pos.asLong());
            int result=approachDiscard(level,worker,pos,station,items);
            if(result==0){
                station.setChanged();
                return true;
            }
            int offered=Arrays.stream(items).sum();
            if(result>0){
                stopRoute(worker);
                DiscardChests.deposit(level,station,worker,pos,items,"deposit");
            }
            int left=Arrays.stream(items).sum();
            if(left<offered)FishermanWork.discarded(station,items);
            com.mojang.logging.LogUtils.getLogger().debug("Farmer {} at {} finished discard at {}, arrival={}, inserted={}",
                worker.getUUID(),worker.position(),pos,result,offered-left);
            if(result<0&&husbandry){
                // Livestock can cross the access route after the worker starts walking.
                stopRoute(worker);
                BLOCKED.remove(worker);
                NEXT_DISCARD.put(worker,now+20);
                return true;
            }
            tried.add(pos.asLong());
            station.industry.putLongArray("farmer_discard_tried",tried.stream().mapToLong(Long::longValue).toArray());
        }
        return false;
    }

    private static void finishClosing(EmploymentData.Station s,Villager v){
        stopRoute(v);
        BLOCKED.remove(v);
        PICKUPS.remove(v);
        s.industry.remove("farmer_pickup_until");
        s.industry.remove("farmer_discard_until");
        s.industry.remove("farmer_discard_pos");
        s.industry.remove("farmer_discard_tried");
        s.setChanged();
    }
}
