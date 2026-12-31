package br.com.kraftcity.industry;

import br.com.kraftcity.commerce.BakerWork;
import br.com.kraftcity.commerce.CommercialWork;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.ResidentRouteProgress;
import br.com.kraftcity.employment.ResidentialLadderRoute;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A completed trip releases its outward route and records the return to that same job. */
public final class ProfessionalReturn {
    private static final String TRIP = "KCProfessionalReturn";
    private static final String RESIDENTIAL_DELIVERY = "residential_delivery";
    private record Route(AABB area, BlockPos feet, long retryAt, int nextCandidate,
                         int failedSearches, ResidentRouteProgress progress) {}
    private static final Map<Villager, Route> ROUTES = new WeakHashMap<>();

    private ProfessionalReturn() {}

    public static void request(ServerLevel level, EmploymentData.Station station, Villager worker, String action) {
        if (!station.hasWorker(worker.getUUID())) return;
        var trip = new CompoundTag();
        trip.store("station", net.minecraft.core.UUIDUtil.CODEC, station.id);
        trip.putString("action", action);
        trip.putLong("since", level.getGameTime());
        worker.getPersistentData().put(TRIP, trip);
    }

    public static void completedResidentialTrip(ServerLevel level, Villager worker) {
        if (!worker.isAlive()) return;
        var station=EmploymentData.get(level).assigned(worker.getUUID());
        if (station==null||!station.active||station.profession==null) return;
        if (station.profession==Profession.SOLDIER) {
            br.com.kraftcity.military.Military.returnFromMeal(level,worker);
        } else if (!IndustrialWork.area(level,station).contains(worker.position().add(0,.125,0))) {
            request(level,station,worker,RESIDENTIAL_DELIVERY);
        }
    }

    /** A ladder crossing needs a movement step every tick, independently of workstation scans. */
    public static boolean tickResidentialLadder(ServerLevel level,Villager worker){
        if(br.com.residenciasaldeoes.VillagerResidenceEvents.ownsWorkerRest(worker))return false;
        var state=worker.getPersistentData();
        boolean delivery=RESIDENTIAL_DELIVERY.equals(state.getCompoundOrEmpty(TRIP).getStringOr("action", ""));
        boolean returnToPost=state.getBooleanOr("KCIndustrialReturnToPost", false);
        boolean usingLadder=ResidentialLadderRoute.active(worker);
        if(!delivery&&!returnToPost&&!usingLadder)return false;
        var station=EmploymentData.get(level).assigned(worker.getUUID());
        if(station==null)return false;
        boolean validTrip=delivery&&pending(station,worker);
        boolean fisherReturning=returnToPost&&station.profession==Profession.FISHERMAN;
        if((!validTrip&&!fisherReturning&&!usingLadder)
                ||(!IndustrialWork.ownsNavigation(worker)&&!CommercialWork.ownsNavigation(worker)))return false;
        if(usingLadder){
            ResidentialLadderRoute.tick(level,worker,Employment.WALK_SPEED);
            return true;
        }
        var destination = station.pos.above();
        if (worker.getBlockY() == destination.getY()) {
            var walk = ROUTES.get(worker);
            // Let the work route try its entry cells first on the correct floor.
            // Otherwise the basement shaft can take over the return on every exit.
            if (walk == null || walk.feet() != null || walk.nextCandidate() != 0) return false;
        }
        if (!ResidentialLadderRoute.descendToWork(level, worker, destination, Employment.WALK_SPEED)) return false;
        ROUTES.remove(worker);
        return true;
    }

    public static boolean pending(ServerLevel level, Villager worker) {
        var station=EmploymentData.get(level).assigned(worker.getUUID());
        return station!=null&&pending(station,worker);
    }

    public static boolean pending(EmploymentData.Station station, Villager worker) {
        var data = worker.getPersistentData();
        var trip = data.getCompoundOrEmpty(TRIP);
        if (trip.isEmpty()) return false;
        if (trip.read("station", net.minecraft.core.UUIDUtil.CODEC).isPresent() && trip.read("station", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(station.id)) return true;
        data.remove(TRIP);
        ROUTES.remove(worker);
        return false;
    }

    static boolean afterTrip(ServerLevel level, EmploymentData.Station station, Villager worker) {
        if (!pending(station, worker)) return false;
        if(station.profession==Profession.BEEKEEPER&&!worker.isNoAi()
                &&ApiaryWork.commuteFromHome(level,station,worker))return true;
        var trip = worker.getPersistentData().getCompoundOrEmpty(TRIP);
        String action = trip.getStringOr("action", "");
        // A distant active mine resumes at the face after a delivery or lighting supply.
        if (station.profession == Profession.MINER && station.industry.contains("mining_task")
                && !action.startsWith("miner_craft_pickaxe")) {
            complete(worker);
            return false;
        }
        if (action.equals(RESIDENTIAL_DELIVERY)&&ResidentialLadderRoute.active(worker)) return true;
        return towardArea(level, station, worker, IndustrialWork.area(level, station), action, trip.getLongOr("since", 0L));
    }

    public static void idleOnPost(ServerLevel level, EmploymentData.Station station, Villager worker) {
        if (!level.hasChunkAt(station.pos)) return;
        var state = level.getBlockState(station.pos);
        if (state.hasProperty(br.com.kraftcity.employment.WorkBlock.FACING))
            idleAt(level,worker,station.pos.above(),state.getValue(br.com.kraftcity.employment.WorkBlock.FACING),false);
    }

    public static boolean safeIdleSpot(ServerLevel level,Villager worker,BlockPos feet){
        return level.hasChunkAt(feet)&&level.getBlockState(feet.below()).isFaceSturdy(level,feet.below(),net.minecraft.core.Direction.UP)
            &&workFooting(level,worker,feet);
    }

    public static boolean reachableIdleSpot(ServerLevel level,Villager worker,BlockPos feet){
        return safeIdleSpot(level,worker,feet)&&!FarmerLogistics.deferred(worker,feet,level.getGameTime());
    }

    public static boolean idleAt(ServerLevel level,Villager worker,BlockPos feet,net.minecraft.core.Direction front) {
        return idleAt(level,worker,feet,front,true);
    }

    private static boolean idleAt(ServerLevel level,Villager worker,BlockPos feet,net.minecraft.core.Direction front,boolean exact){
        if (worker.isNoAi() || worker.isSleeping() || worker.isTrading() || worker.isPassenger()
                || worker.isInWater() || worker.isInLava() || Employment.fleeing(worker)) return false;
        if (!safeIdleSpot(level,worker,feet)) return false;
        var center = Vec3.atBottomCenterOf(feet);
        if (worker.blockPosition().equals(feet) && worker.onGround() && worker.position().distanceToSqr(center) < .25) {
            if(!exact||!worker.getNavigation().isDone()||worker.getMoveControl().hasWanted()
                    ||worker.getBrain().hasMemoryValue(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET))
                FarmerLogistics.stopRoute(worker);
            if(exact){
                var correction=new Vec3(center.x-worker.getX(),0,center.z-worker.getZ());
                if(correction.lengthSqr()>1.0E-12){
                    if(correction.lengthSqr()>.0144)correction=correction.normalize().scale(.12);
                    worker.move(net.minecraft.world.entity.MoverType.SELF,correction);
                }
                worker.setDeltaMovement(0,worker.getDeltaMovement().y,0);
            }
            complete(worker);
            worker.setYRot(front.toYRot());
            worker.setYBodyRot(front.toYRot());
            worker.setYHeadRot(front.toYRot());
            worker.getLookControl().setLookAt(worker.getX()+front.getStepX(),worker.getEyeY(),
                worker.getZ()+front.getStepZ(),30F,30F);
            return true;
        }
        if (FarmerLogistics.deferred(worker, feet, level.getGameTime())) return false;
        int result = BakerWork.withLongPathSearch(worker, () -> FarmerLogistics.approachWalkableCell(level, worker, feet));
        if (result == 1)
            worker.getMoveControl().setWantedPosition(center.x,center.y,center.z,Employment.WALK_SPEED);
        else if (result < 0) FarmerLogistics.defer(worker,feet,level.getGameTime());
        return false;
    }

    public static boolean toPost(ServerLevel level, EmploymentData.Station station, Villager worker) {
        var post = Vec3.atCenterOf(station.pos);
        if (worker.distanceToSqr(post) <= 9) {
            complete(worker);
            return false;
        }
        return route(level, station, worker, AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(station.pos)).inflate(2, 2, 2), true, "posto", 0);
    }

    static boolean recover(ServerLevel level, EmploymentData.Station station, Villager worker, AABB area) {
        if (!worker.getNavigation().isDone() && !ROUTES.containsKey(worker)) return false;
        return towardArea(level, station, worker, area, "atividade externa encerrada", 0);
    }

    private static boolean towardArea(ServerLevel level, EmploymentData.Station station, Villager worker,
            AABB area, String action, long since) {
        if (area.contains(worker.position().add(0, .125, 0))) {
            complete(worker);
            return false;
        }
        return route(level, station, worker, area, false, action, since);
    }

    public static void complete(Villager worker) {
        var old = ROUTES.remove(worker);
        if (old != null && old.feet != null && old.feet.equals(worker.getNavigation().getTargetPos()))
            FarmerLogistics.stopRoute(worker);
        worker.getPersistentData().remove(TRIP);
    }

    public static void completeSupply(Villager worker, EmploymentData.Station station, String action) {
        if (pending(station, worker) && worker.getPersistentData().getCompoundOrEmpty(TRIP).getStringOr("action", "").startsWith(action+"_"))
            complete(worker);
    }

    private static boolean route(ServerLevel level, EmploymentData.Station station, Villager worker, AABB area,
            boolean nearPost, String action, long since) {
        if (worker.isNoAi() || worker.isSleeping() || worker.isTrading() || worker.isPassenger()
                || worker.isInWater() || worker.isInLava() || Employment.fleeing(worker)) return true;
        long now = level.getGameTime();
        var pending = ROUTES.get(worker);
        var old = pending != null && pending.area.equals(area) ? pending : null;
        if (old != null && old.feet == null && old.retryAt > now) return true;
        boolean monitoring = ResidentRouteProgress.monitoringTick(worker.getId(), now);
        return BakerWork.withLongPathSearch(worker, () -> {
            if (old != null && old.feet != null) {
                boolean recheckRoute = monitoring
                        || IndustrialWork.eveningOnly(station.profession) && FarmerLogistics.ending(worker);
                int result = FarmerLogistics.approachReturningCell(level, worker, old.feet, recheckRoute);
                if (result == 1) return true;
                if (result == 0) {
                    if (!monitoring || !FarmerLogistics.followingWorkRoute(worker, old.feet)
                            || !level.isPositionEntityTicking(worker.blockPosition())
                            || !old.progress.stalled(worker.position(), now)) return true;
                    FarmerLogistics.stopRoute(worker);
                    FarmerLogistics.defer(worker, old.feet, now);
                }
            }
            var progress = old == null ? new ResidentRouteProgress() : old.progress;
            var candidates = new LinkedHashSet<BlockPos>();
            var post = station.pos.above();
            addCandidates(candidates, post, 2, 2);
            if (!nearPost) {
                var feet = worker.blockPosition();
                var entry = new BlockPos(Math.clamp(feet.getX(), Mth.floor(area.minX), Mth.ceil(area.maxX) - 1),
                        Math.clamp(feet.getY(), Mth.floor(area.minY), Mth.ceil(area.maxY) - 1),
                        Math.clamp(feet.getZ(), Mth.floor(area.minZ), Mth.ceil(area.maxZ) - 1));
                addCandidates(candidates, entry, 2, 2);
            }
            var position = worker.position();
            var choices = candidates.stream().filter(feet -> area.contains(Vec3.atBottomCenterOf(feet))
                    && (!nearPost || Vec3.atBottomCenterOf(feet).distanceToSqr(Vec3.atCenterOf(station.pos)) < 8)
                    && (old == null || !feet.equals(old.feet)) && !FarmerLogistics.deferred(worker, feet, now)
                    && workFooting(level, worker, feet))
                    .sorted(Comparator.comparingDouble(feet -> feet.distToCenterSqr(position))).limit(24).toList();
            int first=old==null?0:Math.min(old.nextCandidate,choices.size());
            if(first==0&&choices.size()>1){
                var detour=FarmerLogistics.approachDistantReturn(level,worker,choices);
                if(detour!=null){
                    ROUTES.put(worker,new Route(area,detour,now,0,0,progress));
                    return true;
                }
            }
            // A combined search can reject the selected route after validation.
            // Try the individual entries in bounded batches instead of blocking one tick.
            int end=Math.min(first+4,choices.size());
            for(int index=first;index<end;index++){
                var feet=choices.get(index);
                if(FarmerLogistics.approachWalkableCell(level,worker,feet)!=0)continue;
                ROUTES.put(worker,new Route(area,feet,now,0,0,progress));
                return true;
            }
            boolean more=end<choices.size();
            int failures = old == null ? 0 : old.failedSearches;
            int delay = more ? 8 : ResidentRouteProgress.retryDelay(failures);
            ROUTES.put(worker,new Route(area,null,now+delay,more?end:0,
                    more ? failures : Math.min(failures+1,2),progress));
            if (old == null || old.feet != null)
                com.mojang.logging.LogUtils.getLogger().debug(
                        "KraftCity return: profession={} worker={} post={} state=waiting position={} goal={} "
                                + "navigation={} lastTrip={} elapsed={} result=no safe path",
                        station.profession, worker.getUUID(), station.pos, position, worker.getNavigation().getTargetPos(),
                        worker.getNavigation().isDone() ? "finished" : "active", action, since == 0 ? 0 : now - since);
            return true;
        });
    }

    private static void addCandidates(LinkedHashSet<BlockPos> candidates, BlockPos origin, int radius, int height) {
        for (var position : BlockPos.betweenClosed(origin.offset(-radius, -height, -radius),
                origin.offset(radius, height, radius))) candidates.add(position.immutable());
    }

    private static boolean workFooting(ServerLevel level, Villager worker, BlockPos feet) {
        if (!level.hasChunkAt(feet) || !level.getWorldBorder().isWithinBounds(feet)) return false;
        var floor = feet.below();
        return level.getFluidState(feet).isEmpty() && level.getFluidState(feet.above()).isEmpty()
                && level.getFluidState(floor).isEmpty() && !level.getBlockState(floor).isBurning(level, floor)
                && !level.getBlockState(feet).isBurning(level, feet)
                && !level.getBlockState(floor).getCollisionShape(level, floor).isEmpty()
                && !level.getBlockCollisions(worker,
                    worker.getBoundingBox().move(Vec3.atBottomCenterOf(feet).subtract(worker.position())).deflate(.02))
                    .iterator().hasNext();
    }
}
