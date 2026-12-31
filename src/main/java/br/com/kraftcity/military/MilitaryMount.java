package br.com.kraftcity.military;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.ResidentialLadderRoute;
import br.com.kraftcity.employment.ResidentRouteProgress;
import br.com.kraftcity.industry.FarmerLogistics;
import br.com.residenciasaldeoes.ResidentialMeals;
import br.com.residenciasaldeoes.ResidentHunger;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import br.com.kraftcity.employment.WorkBlock;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.mixin.MobGoalsAccessor;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A linked horse and rider share the rider's health. Ordinary horse navigation moves both. */
public final class MilitaryMount {
    private static final double LANCE_REACH = 5;
    private static final double KICK_REACH = 2.7;
    private static final int ATTACK_COOLDOWN = 26;
    private static final int LANCE_RECOVERY = 4;
    private static final Map<Villager, Long> SHIELD_READY = new WeakHashMap<>();
    private static final String STATION = "KraftCityMountStation";
    private static final String HORSE = "horse";
    private static final String PARKED = "mount_parked_for";
    private static final String PARK_POSITION = "mount_parking_position";
    private static final String PENDING_HEALTH = "mount_pending_health";
    private static final Map<Horse, Long> NEXT_ROUTE = new WeakHashMap<>();
    private static final Map<Horse, Kick> KICKS = new WeakHashMap<>();
    private static final Map<Horse, Boolean> PREPARED = new WeakHashMap<>();
    private static final Map<Villager, DamageInTick> DAMAGE = new WeakHashMap<>();
    private static final Map<Villager, Boolean> REDIRECTING = new WeakHashMap<>();

    private enum OnFoot { SLEEP, MEAL, DEFENSE, GUARD, SUPPLY }
    private static final Map<Horse, Parking> PARK_DESTINATIONS = new WeakHashMap<>();
    private record Parking(OnFoot reason, BlockPos position, long retryAt, int failures) {}
    private static final Map<Horse, Trip> TRIPS = new WeakHashMap<>();
    private static final Map<Horse, Pursuit> PURSUITS = new WeakHashMap<>();
    private static final Map<Horse, MealSearch> MEAL_SEARCHES = new WeakHashMap<>();
    private record MealSearch(long until, List<BlockPos> plates) {}
    private static final Map<Horse, Military.Mode> MODES = new WeakHashMap<>();

    private enum Arrival { MOVING, ARRIVED, BLOCKED }

    private static final class Trip {
        final BlockPos goal;
        long nextPlan;
        final ResidentRouteProgress progress = new ResidentRouteProgress();
        BlockPos recoveryStep;
        boolean possible = true;
        long blockedSince = -1;
        int failedPlans;

        Trip(BlockPos goal) {
            this.goal = goal.immutable();
        }
    }

    private static final class Pursuit {
        final LivingEntity target;
        long nextCheck;
        long lastProgress;
        Vec3 lastPosition;
        BlockPos targetCell;
        long stableSince;
        BlockPos approach;
        int failures;

        Pursuit(LivingEntity target, Horse horse, long now) {
            this.target = target;
            this.lastProgress = now;
            this.lastPosition = horse.position();
            this.targetCell = target.blockPosition();
            this.stableSince = now;
        }
    }

    private record Detour(BlockPos position, BlockPos firstStep) {}

    private record Kick(LivingEntity target, long impactAt) {}

    private record Hit(Entity source, Entity direct, Object type, Vec3 origin) {}
    private record DamageInTick(long tick, Map<Hit, Boolean> origins) {}

    private MilitaryMount() {}

    public static boolean knight(EmploymentData.Station station) {
        return Military.military(station) && MilitaryRole.stored(station) == MilitaryRole.KNIGHT;
    }

    static Horse ridden(Villager rider) {
        return rider.getVehicle() instanceof Horse horse && bound(horse) ? horse : null;
    }

    public static boolean bound(Entity entity) {
        return entity instanceof Horse && entity.getPersistentData().read(STATION, UUIDUtil.CODEC).isPresent();
    }

    static EmploymentData.Station station(ServerLevel level, Horse horse) {
        return horse.getPersistentData().read(STATION, UUIDUtil.CODEC)
                .map(EmploymentData.get(level)::station)
                .filter(s -> knight(s) && s.active && s.worker != null && s.dimension.equals(level.dimension())
                        && s.military.read(HORSE, UUIDUtil.CODEC).filter(horse.getUUID()::equals).isPresent())
                .orElse(null);
    }

    /** Offers the same station authorization to the rider's linked interaction proxy. */
    public static boolean validMountMenu(ServerPlayer player, EmploymentData.Station post, java.util.UUID source) {
        return player.level().getEntity(source) instanceof Horse horse && player.distanceToSqr(horse) < 64
                && horse.isAlive() && station(player.level(), horse) == post;
    }

    public static boolean controlsResident(Villager rider) {
        return ridden(rider) != null;
    }

    static LivingEntity redirectParkedTarget(ServerLevel level, Mob attacker, Horse horse) {
        if (level.getEntity(station(level, horse).worker) instanceof Villager rider && rider.isAlive()
                && attacker.distanceToSqr(rider) <= 32 * 32 && attacker.hasLineOfSight(rider)) return rider;
        return null;
    }

    private static Horse linked(ServerLevel level, EmploymentData.Station station) {
        return station.military.read(HORSE, UUIDUtil.CODEC).map(level::getEntity)
                .filter(entity -> entity instanceof Horse horse && MilitaryMount.station(level, horse) == station)
                .map(Horse.class::cast).orElse(null);
    }

    static void prepare(Horse horse) {
        if (PREPARED.putIfAbsent(horse, true) != null) return;
        var goals = ((MobGoalsAccessor) horse).kraftcity$goals();
        for (var goal : List.copyOf(goals.getAvailableGoals())) goals.removeGoal(goal.getGoal());
        horse.getNavigation().setRequiredPathLength(24);
        horse.setPersistenceRequired();
    }

    static void joined(ServerLevel level, Horse horse) {
        if (!bound(horse)) return;
        if (station(level, horse) == null) {
            horse.discard();
            return;
        }
        prepare(horse);
    }

    public static boolean canHire(ServerLevel level, BlockPos post) {
        return landing(level, post, 4) != null;
    }

    private static BlockPos landing(ServerLevel level, BlockPos post, int radius) {
        var surface = post.above();
        for (int delta = 0; delta <= 9; delta++) {
            for (int distance = 1; distance <= radius; distance++) {
                for (var direction : Direction.Plane.HORIZONTAL) {
                    var feet = surface.below(delta).relative(direction, distance);
                    if (supported(level, feet)) return feet;
                }
            }
        }
        return null;
    }

    private static boolean supported(ServerLevel level, BlockPos feet) {
        if (!drySupport(level, feet)) return false;
        var center = Vec3.atBottomCenterOf(feet);
        var space = new net.minecraft.world.phys.AABB(center.add(-.71,0,-.71), center.add(.71,2.6,.71));
        return level.noBlockCollision(null,space);
    }

    private static boolean drySupport(ServerLevel level, BlockPos feet) {
        var floor = feet.below();
        return level.hasChunkAt(feet) && level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)
                && level.getFluidState(feet).isEmpty();
    }

    private static Horse create(ServerLevel level, EmploymentData.Station station, Villager rider) {
        var feet = landing(level, station.pos, 4);
        if (feet == null) return null;
        var horse = EntityType.HORSE.create(level, EntitySpawnReason.MOB_SUMMONED);
        if (horse == null) return null;
        horse.setPos(Vec3.atBottomCenterOf(feet));
        horse.setOwner(rider);
        horse.setTamed(true);
        horse.setAge(0);
        horse.getPersistentData().store(STATION, UUIDUtil.CODEC, station.id);
        synchronize(horse, rider);
        station.military.store(HORSE, UUIDUtil.CODEC, horse.getUUID());
        if (!level.addFreshEntity(horse)) {
            station.military.remove(HORSE);
            return null;
        }
        prepare(horse);
        station.setChanged();
        return horse;
    }

    static void remove(ServerLevel level, EmploymentData.Station station) {
        var horse = linked(level, station);
        station.military.remove(HORSE);
        station.military.remove(PENDING_HEALTH);
        station.military.remove(PARKED);
        station.military.remove(PARK_POSITION);
        if (horse != null) horse.discard();
        station.setChanged();
    }

    static void stop(Villager rider) {
        var horse = ridden(rider);
        if (horse == null) return;
        brake(horse);
        NEXT_ROUTE.remove(horse);
        TRIPS.remove(horse);
        PURSUITS.remove(horse);
        if (KICKS.remove(horse) != null) horse.clearStanding();
    }

    static void dismount(Villager rider) {
        if (ridden(rider) == null) return;
        stop(rider);
        rider.stopRiding();
    }

    static void died(ServerLevel level, Horse horse) {
        var station = station(level, horse);
        if (station == null) return;
        if (level.getEntity(station.worker) instanceof Villager rider && rider.isAlive()) {
            rider.kill(level);
        } else {
            station.military.putFloat(PENDING_HEALTH, 0);
            station.setChanged();
        }
    }

    static boolean beforeDuty(ServerLevel level, EmploymentData.Station station, Villager rider,
                              boolean defendBeforeRecovery) {
        if (!knight(station)) return false;
        var horse = linked(level, station);
        if (station.military.contains(PENDING_HEALTH)) {
            float health = station.military.getFloatOr(PENDING_HEALTH, rider.getHealth());
            station.military.remove(PENDING_HEALTH);
            station.setChanged();
            if (health <= 0) {
                rider.kill(level);
                return true;
            }
            rider.setHealth(Math.min(rider.getMaxHealth(), health));
        }
        if (horse != null) {
            synchronize(horse,rider);
            holdParked(level,station,horse);
        }
        boolean recovering = Military.recovering(station,rider);
        boolean rest = !Military.onDuty(level,station) || recovering && !defendBeforeRecovery || rider.isSleeping();
        boolean hungry = ResidenceData.get(level).residentHunger(rider.getUUID()) < ResidentHunger.MEAL_THRESHOLD;
        var foot = parkedFor(station);
        if (rest) {
            lowerShield(rider);
            MilitaryAmmo.cancel(rider);
            if (horse != null && ridden(rider) == horse) {
                if (!park(level,station,rider,OnFoot.SLEEP) && recovering && Military.mealIsSafe(level,station,rider)) {
                    var parking = PARK_DESTINATIONS.get(horse);
                    if (parking != null && parking.position() == null) Military.healOnDuty(level,rider);
                }
                return ridden(rider) != null;
            }
            if (horse != null && foot == null && arrangeParking(level,station,horse,OnFoot.SLEEP)) {
                recordParking(station,horse,OnFoot.SLEEP);
            }
            return false;
        }
        if (station.military.getBooleanOr("offDuty",false) || station.military.getBooleanOr("resting",false)) {
            station.military.remove("offDuty");
            station.military.remove("resting");
            ResidentialLadderRoute.cancelCommute(rider);
            VillagerResidenceEvents.finishMilitaryRest(rider);
            station.setChanged();
        }
        if (horse == null && !station.military.contains(HORSE) && rider.tickCount % 20 == 0) horse = create(level, station, rider);
        if (horse == null) return true;
        if (ridden(rider) == horse) {
            rider.getNavigation().stop();
            rider.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
            return false;
        }
        if (foot == OnFoot.SUPPLY && MilitaryAmmo.travelling(rider)) return false;
        if (foot == OnFoot.MEAL && (ResidentialMeals.ownsNavigation(rider)
                || hungry && ResidentialMeals.hasMealToApproach(level, rider))) return false;
        if (foot == OnFoot.GUARD && Military.mode(station) == Military.Mode.GUARD) {
            if (rider.tickCount % 40 != 0 || !canStandAtPost(level, station, horse)) return false;
        }
        if (foot == OnFoot.DEFENSE && station.military.read("target",UUIDUtil.CODEC).map(level::getEntity)
                .filter(target -> target instanceof LivingEntity enemy && enemy.isAlive()
                    && Military.authorized(level,station,rider,enemy)).isPresent()) return false;
        if (MilitaryCombatContinuation.waiting(level, rider)) return false;
        if (rider.distanceToSqr(horse) <= 4 && rider.hasLineOfSight(horse)) {
            rider.getNavigation().stop();
            ResidentialLadderRoute.cancelCommute(rider);
            if (rider.startRiding(horse, true, false)) {
                station.military.remove(PARKED);
                station.military.remove(PARK_POSITION);
                PARK_DESTINATIONS.remove(horse);
                if(Military.mode(station)==Military.Mode.FREE) station.military.putBoolean("start_patrol",true);
                else if(Military.mode(station)==Military.Mode.GUARD) station.military.putBoolean("guard_order",true);
                station.setChanged();
            }
        } else approachMount(level,rider,horse);
        return true;
    }

    private static void approachMount(ServerLevel level,Villager rider,Horse horse) {
        double speed=MilitaryArea.WALK;
        if(ResidentialLadderRoute.tick(level,rider,speed))return;
        var navigation=rider.getNavigation();
        var destination=horse.blockPosition();
        if(ResidentialLadderRoute.walkingOut(rider,destination))return;
        var current=navigation.getPath();
        if(current!=null&&!current.isDone()&&current.canReach()&&current.getTarget().distSqr(destination)<=2)return;
        if(rider.tickCount%20!=0)return;
        var path=navigation.createPath(horse,1);
        if(path!=null&&path.canReach()&&FarmerLogistics.walkableRoute(level,rider,path)&&navigation.moveTo(path,speed))return;
        if(ResidentialLadderRoute.descendForMilitaryTravel(level,rider,destination,speed))return;
        ResidentialLadderRoute.leaveForMilitaryDuty(level,rider,destination,speed);
    }

    private static OnFoot parkedFor(EmploymentData.Station post) {
        var reason = post.military.getStringOr(PARKED, "");
        for (var value : OnFoot.values()) if (value.name().equals(reason)) return value;
        return null;
    }

    private static boolean canStandAtPost(ServerLevel level, EmploymentData.Station station, Horse horse) {
        var feet = station.pos.above();
        if (!supported(level, feet)) return false;
        if (arrived(horse, feet)) return true;
        var path = horse.getNavigation().createPath(feet, 0);
        return path != null && path.canReach() && safeNodes(level,horse,path, point -> true);
    }

    static boolean parkForDefense(ServerLevel level, EmploymentData.Station station, Villager rider) {
        return park(level, station, rider, OnFoot.DEFENSE);
    }

    static boolean fight(ServerLevel level, EmploymentData.Station station, Villager rider, LivingEntity target, MilitaryArea area) {
        var horse = ridden(rider);
        if (horse == null) return false;
        if (attack(level,station,rider,target,area)) {
            if (parkingFor(horse,OnFoot.DEFENSE)) PARK_DESTINATIONS.remove(horse);
            return true;
        }
        return !parkForDefense(level,station,rider);
    }

    static boolean parkForSupply(ServerLevel level, EmploymentData.Station station, Villager rider) {
        return park(level, station, rider, OnFoot.SUPPLY);
    }

    private static boolean park(ServerLevel level, EmploymentData.Station station, Villager rider, OnFoot reason) {
        var horse = ridden(rider);
        if (horse == null) return true;
        if (!arrangeParking(level,station,horse,reason)) return false;
        if (reason==OnFoot.GUARD && resumeMountedGuard(level,station,horse)) return false;
        dismount(rider);
        recordParking(station,horse,reason);
        facePost(level, station, horse);
        var claim = horse.getBoundingBox().inflate(12);
        for (var attacker : level.getEntitiesOfClass(Mob.class,claim,mob -> mob.getTarget() == horse
                && MilitaryHostility.automaticallyHostile(mob))) attacker.setTarget(redirectParkedTarget(level,attacker,horse));
        return true;
    }

    private static boolean resumeMountedGuard(ServerLevel level, EmploymentData.Station station, Horse horse) {
        var post=station.pos.above();
        var parking=PARK_DESTINATIONS.get(horse);
        if (parking==null) return false;
        if (post.equals(parking.position())) {
            PARK_DESTINATIONS.remove(horse);
            facePost(level,station,horse);
            return true;
        }
        // A fallback can become a straight approach while the horse is walking to it. Recheck
        // the short corridor before dismounting, just as when the original approach reached center.
        if (!clearShortApproach(level,horse,post)) return false;
        var arrival=anchor(level,horse,new MilitaryArea(station),post,.8);
        if (arrival==Arrival.BLOCKED) return false;
        if (arrival==Arrival.ARRIVED) {
            PARK_DESTINATIONS.remove(horse);
            facePost(level,station,horse);
        } else PARK_DESTINATIONS.put(horse,new Parking(OnFoot.GUARD,post,0,0));
        return true;
    }

    private static void recordParking(EmploymentData.Station station, Horse horse, OnFoot reason) {
        var parking=PARK_DESTINATIONS.remove(horse);
        var point=parking==null ? station.pos.above() : parking.position();
        station.military.putLong(PARK_POSITION,point.asLong());
        station.military.putString(PARKED,reason.name());
        station.setChanged();
    }

    static void holdParked(ServerLevel level,EmploymentData.Station station,Horse horse) {
        if (horse.isVehicle() || !station.military.contains(PARK_POSITION)) return;
        var post=station.pos.above();
        var point=BlockPos.of(station.military.getLongOr(PARK_POSITION,post.asLong()));
        var area=new MilitaryArea(station);
        if (!point.equals(post) && horse.tickCount%10==0 && clearShortApproach(level,horse,post)
                && anchor(level,horse,area,post,.55)!=Arrival.BLOCKED) {
            station.military.putLong(PARK_POSITION,post.asLong());
            station.setChanged();
            return;
        }
        var arrival=anchor(level,horse,area,point,.55);
        if (arrival==Arrival.BLOCKED) {
            var reason=parkedFor(station);
            if (reason!=null && arrangeParking(level,station,horse,reason)) recordParking(station,horse,reason);
        } else if (arrival==Arrival.ARRIVED) facePost(level,station,horse);
    }

    private static boolean parkingFor(Horse horse, OnFoot reason) {
        var pending=PARK_DESTINATIONS.get(horse);
        return pending!=null && pending.reason()==reason;
    }

    private static boolean arrangeParking(ServerLevel level, EmploymentData.Station station, Horse horse, OnFoot reason) {
        var area=new MilitaryArea(station);
        var pending=PARK_DESTINATIONS.get(horse);
        if (pending!=null && pending.reason()==reason) {
            if (pending.position()==null) {
                if (level.getGameTime()<pending.retryAt()) return false;
            } else {
                var result=anchor(level,horse,area,pending.position(),.8);
                if (result!=Arrival.BLOCKED) return result==Arrival.ARRIVED;
            }
            PARK_DESTINATIONS.remove(horse);
        }
        var center=anchor(level,horse,area,station.pos.above(),.8);
        if (center!=Arrival.BLOCKED) {
            PARK_DESTINATIONS.put(horse,new Parking(reason,station.pos.above(),0,0));
            return center==Arrival.ARRIVED;
        }
        for (int distance=1; distance<=3; distance++) {
            for (int depth=0; depth<=5; depth++) {
                for (var facing : Direction.Plane.HORIZONTAL) {
                    var pos=station.pos.above().below(depth).relative(facing,distance);
                    var arrival=travelTo(level,horse,area,pos,.8);
                    if (arrival!=Arrival.BLOCKED) {
                        PARK_DESTINATIONS.put(horse,new Parking(reason,pos,0,0));
                        return arrival==Arrival.ARRIVED;
                    }
                }
            }
        }
        int failures = pending != null && pending.reason() == reason ? pending.failures() : 0;
        long retryAt = level.getGameTime() + ResidentRouteProgress.retryDelay(failures);
        PARK_DESTINATIONS.put(horse,new Parking(reason,null,retryAt,Math.min(failures+1,2)));
        return false;
    }

    private static boolean clearShortApproach(ServerLevel level, Horse horse, BlockPos feet) {
        return clearShortApproach(level,horse,horse.position(),feet,point->true);
    }

    private static boolean clearShortApproach(ServerLevel level,Horse horse,Vec3 from,BlockPos feet,
                                               Predicate<Vec3> allowed) {
        var center=Vec3.atBottomCenterOf(feet);
        var offset=center.subtract(from);
        if (Math.abs(offset.y)>.18 || offset.horizontalDistanceSqr()>9.61
                || !allowed.test(center) || !supported(level,feet)) return false;
        for (int step=1;step<4;step++) {
            var point=from.add(offset.scale(step*.25));
            // A position beside a corner can fit even when the center of its cell is obstructed.
            if (!allowed.test(point) || !drySupport(level,BlockPos.containing(point))
                    || !level.noBlockCollision(horse,horse.getBoundingBox().move(point.subtract(horse.position())))) return false;
        }
        return true;
    }

    private static Arrival anchor(ServerLevel level, Horse horse, MilitaryArea area, BlockPos feet, double speed) {
        var center=Vec3.atBottomCenterOf(feet);
        var offset=center.subtract(horse.position());
        double remaining=offset.horizontalDistance();
        if (horse.onGround() && remaining<.36 && Math.abs(offset.y)<.18 && area.contains(center)
                && supported(level,feet)) {
            brake(horse);
            if (remaining<.001) return Arrival.ARRIVED;
            // The pathfinder cannot represent a sub-block endpoint. Finish with a short, collision-checked step.
            var step=offset.multiply(1,0,1).scale(Math.min(1,.09/remaining));
            var before=horse.position();
            horse.move(net.minecraft.world.entity.MoverType.SELF,step);
            return horse.distanceToSqr(before)>1.0E-5 ? Arrival.MOVING : Arrival.BLOCKED;
        }
        return travelTo(level,horse,area,feet,speed);
    }

    private static boolean arrived(Horse horse, BlockPos feet) {
        var offset=Vec3.atBottomCenterOf(feet).subtract(horse.position());
        return Math.abs(offset.y)<.20 && offset.horizontalDistanceSqr()<.0225;
    }

    private static Arrival travelTo(ServerLevel level, Horse horse, MilitaryArea area, BlockPos feet, double speed) {
        return travelTo(level,horse,area,feet,speed,point -> true);
    }

    private static Arrival travelTo(ServerLevel level,Horse horse,MilitaryArea area,BlockPos feet,
                                    double speed,Predicate<Vec3> allowed) {
        var goal=Vec3.atBottomCenterOf(feet);
        if (!area.contains(goal) || !allowed.test(goal) || !supported(level,feet)) return Arrival.BLOCKED;
        var navigation=horse.getNavigation();
        if (arrived(horse,feet)) {
            brake(horse);
            return Arrival.ARRIVED;
        }
        long now=level.getGameTime();
        var trip=TRIPS.get(horse);
        if (trip==null || !feet.equals(trip.goal)) {
            trip=new Trip(feet);
            TRIPS.put(horse,trip);
        }
        double remaining=horse.distanceToSqr(goal);
        boolean stalled=ResidentRouteProgress.monitoringTick(horse.getId(),now)
                && (trip.possible || trip.recoveryStep != null)
                && level.isPositionEntityTicking(horse.blockPosition()) && trip.progress.stalled(horse.position(),now);
        if (trip.recoveryStep!=null) {
            var step=Vec3.atBottomCenterOf(trip.recoveryStep);
            if (!stalled && horse.distanceToSqr(step)>.04 && now<trip.nextPlan
                    && clearShortApproach(level,horse,horse.position(),trip.recoveryStep,allowed)) {
                horse.getMoveControl().setWantedPosition(step.x,step.y,step.z,speed);
                return Arrival.MOVING;
            }
            trip.recoveryStep=null;
            brake(horse);
            trip.nextPlan=now;
        }
        // An unfinished path can keep choosing the same blocked corner. Move to a
        // reachable neighboring cell before asking the pathfinder for a new route.
        if (trip.blockedSince<0 && stalled) {
            brake(horse);
            if (stepAwayFromBlockedRoute(level,horse,area,trip,speed,allowed,now,false)) return Arrival.MOVING;
            trip.nextPlan=now;
        }
        // The vanilla path ends on a corner for entities over one block wide.
        // Finish at the actual center using normal locomotion and collision.
        if (remaining<3.4 && Math.abs(horse.getY()-goal.y)<1.1
                && level.noCollision(horse,horse.getBoundingBox().move(goal.subtract(horse.position())))
                && !stalled && allowed.test(horse.position().lerp(goal,.25))
                && allowed.test(horse.position().lerp(goal,.5)) && allowed.test(horse.position().lerp(goal,.75))) {
            navigation.stop();
            setRunning(horse, speed);
            horse.getMoveControl().setWantedPosition(goal.x,goal.y,goal.z,speed);
            return Arrival.MOVING;
        }
        if (now<trip.nextPlan) return trip.possible ? Arrival.MOVING : Arrival.BLOCKED;
        if (!navigation.isDone() && !stalled) {
            var path=navigation.getPath();
            if (path!=null && path.getTarget().equals(feet)
                    && allowed.test(path.getEntityPosAtNode(horse,path.getNextNodeIndex()))) {
                setRunning(horse, speed);
                navigation.setSpeedModifier(speed);
                return Arrival.MOVING;
            }
        }
        trip.nextPlan=now+16;
        trip.possible=move(level,horse,area,goal,speed,allowed);
        if (trip.possible) {
            trip.blockedSince = -1;
            trip.failedPlans = 0;
        } else {
            brake(horse);
            if (remaining>9 && stepAwayFromBlockedRoute(level,horse,area,trip,speed,allowed,now,true))
                return Arrival.MOVING;
            if (trip.blockedSince < 0) trip.blockedSince = now;
            trip.nextPlan = now + (16 << Math.min(trip.failedPlans,2));
            trip.failedPlans = Math.min(trip.failedPlans+1,2);
        }
        return trip.possible ? Arrival.MOVING : Arrival.BLOCKED;
    }

    private static boolean stepAwayFromBlockedRoute(ServerLevel level,Horse horse,MilitaryArea area,Trip trip,
                                                     double speed,Predicate<Vec3> allowed,long now,boolean towardGoal) {
        var origin=horse.blockPosition();
        var goal=Vec3.atBottomCenterOf(trip.goal);
        double remaining=horse.distanceToSqr(goal);
        Predicate<Vec3> permitted=point->area.contains(point)&&allowed.test(point);
        trip.recoveryStep=BlockPos.betweenClosedStream(origin.offset(-1,0,-1),origin.offset(1,0,1))
                .map(BlockPos::immutable)
                .filter(point -> {
                    var center=Vec3.atBottomCenterOf(point);
                    return horse.distanceToSqr(center)>.25 && (!towardGoal || center.distanceToSqr(goal)+.25<remaining)
                            && clearShortApproach(level,horse,horse.position(),point,permitted);
                })
                .min(Comparator.comparingDouble(point->point.distSqr(trip.goal))).orElse(null);
        if(trip.recoveryStep==null&&towardGoal)trip.recoveryStep=findLocalDetour(level,horse,origin,goal,permitted);
        if(trip.recoveryStep==null)return false;
        trip.nextPlan=now+20;
        trip.blockedSince=-1;
        var step=Vec3.atBottomCenterOf(trip.recoveryStep);
        horse.getMoveControl().setWantedPosition(step.x,step.y,step.z,speed);
        return true;
    }

    private static BlockPos findLocalDetour(ServerLevel level,Horse horse,BlockPos origin,Vec3 goal,
                                             Predicate<Vec3> permitted) {
        // A corner beside a fence or a chest can require stepping away from the post first.
        // This search is local and only runs when ordinary navigation cannot start.
        double targetDistance=horse.position().distanceTo(goal)-1;
        var queue=new ArrayDeque<Detour>();
        var seen=new HashSet<BlockPos>();
        queue.add(new Detour(origin,null));
        seen.add(origin);
        while(!queue.isEmpty()){
            var current=queue.removeFirst();
            var from=current.firstStep()==null?horse.position():Vec3.atBottomCenterOf(current.position());
            if(current.firstStep()!=null&&from.distanceTo(goal)<=targetDistance)return current.firstStep();
            for(var direction:Direction.Plane.HORIZONTAL){
                var next=current.position().relative(direction);
                if(Math.abs(next.getX()-origin.getX())>4||Math.abs(next.getZ()-origin.getZ())>4
                        ||seen.contains(next)||!clearShortApproach(level,horse,from,next,permitted))continue;
                seen.add(next);
                queue.addLast(new Detour(next,current.firstStep()==null?next:current.firstStep()));
            }
        }
        return null;
    }

    private static void facePost(ServerLevel level, EmploymentData.Station station, Horse horse) {
        var state=level.getBlockState(station.pos);
        if (!state.hasProperty(WorkBlock.FACING)) return;
        float yaw=state.getValue(WorkBlock.FACING).toYRot();
        horse.setYRot(yaw);
        horse.setYBodyRot(yaw);
        horse.setYHeadRot(yaw);
        if (horse.getFirstPassenger() instanceof Villager rider) {
            rider.setYRot(yaw);
            rider.setYHeadRot(yaw);
            rider.setYBodyRot(yaw);
            rider.setXRot(0);
        }
    }

    static boolean meal(ServerLevel level, EmploymentData.Station station, Villager rider, Horse horse, MilitaryArea area) {
        if (!ResidentialMeals.eating(rider)
                && ResidenceData.get(level).residentHunger(rider.getUUID()) >= ResidentHunger.MEAL_THRESHOLD) return false;
        if (parkingFor(horse,OnFoot.MEAL)) {
            park(level,station,rider,OnFoot.MEAL);
            return true;
        }
        if (!Military.mealIsSafe(level,station,rider)) return false;
        long now=level.getGameTime();
        var cached=MEAL_SEARCHES.get(horse);
        if (cached==null || now>=cached.until()) {
            cached=new MealSearch(now+20,ResidentialMeals.platesForMountedMeal(level,rider));
            MEAL_SEARCHES.put(horse,cached);
        }
        var plates=cached.plates();
        if (plates.isEmpty()) return false;
        for (var plate:plates) {
            if (ResidentialMeals.eatFromMount(level,rider,plate)) {
                horse.getNavigation().stop();
                return true;
            }
        }
        var trip=TRIPS.get(horse);
        if (trip!=null && plates.stream().anyMatch(pos -> pos.distSqr(trip.goal)<=6)
                && travelTo(level,horse,area,trip.goal,.65)==Arrival.MOVING) return true;
        for (var plate:plates) {
            for (var side:Direction.Plane.HORIZONTAL) {
                if (travelTo(level,horse,area,plate.relative(side),.65)==Arrival.MOVING) return true;
            }
        }
        park(level,station,rider,OnFoot.MEAL);
        return true;
    }

    static void synchronize(Horse horse, Villager rider) {
        var maximum = horse.getAttribute(Attributes.MAX_HEALTH);
        if (maximum != null && maximum.getBaseValue() != rider.getMaxHealth()) maximum.setBaseValue(rider.getMaxHealth());
        if (horse.getHealth() != rider.getHealth()) horse.setHealth(rider.getHealth());
    }

    static boolean move(ServerLevel level, Horse horse, MilitaryArea area, Vec3 goal, double speed, Predicate<Vec3> allowed) {
        if (!area.contains(goal) || !allowed.test(goal)) return false;
        var feet = BlockPos.containing(goal);
        var nav = horse.getNavigation();
        var current = nav.getPath();
        if (current!=null && !current.isDone() && current.getTarget().equals(feet)
                && safeNodes(level,horse,current,allowed)) {
            setRunning(horse, speed);
            nav.setSpeedModifier(speed);
            return true;
        }
        if (!level.hasChunkAt(feet)) return false;
        var path = nav.createPath(feet, 0);
        if (path!=null && area.permitsApproach(path,horse.position()) && safeNodes(level,horse,path,allowed)) {
            var last = path.getEndNode();
            if (path.canReach() || last!=null && horse.distanceToSqr(goal)>144
                    && goal.distanceToSqr(Vec3.atBottomCenterOf(last.asBlockPos()))+4<horse.distanceToSqr(goal)) {
                if (!nav.moveTo(path,speed)) return false;
                setRunning(horse, speed);
                return true;
            }
        }
        return false;
    }

    private static boolean safeNodes(ServerLevel level, Horse horse, Path path, Predicate<Vec3> allowed) {
        for (int index = path.getNextNodeIndex(); index < path.getNodeCount(); index++) {
            var feet = path.getNode(index).asBlockPos();
            var point = path.getEntityPosAtNode(horse,index);
            if (!allowed.test(point) || !level.hasChunkAt(feet) || !level.getFluidState(feet).isEmpty()
                    || level.getBlockCollisions(horse,horse.getBoundingBox().move(point.subtract(horse.position())))
                        .iterator().hasNext()) return false;
        }
        return true;
    }

    static double weaponReach(boolean armed) { return armed ? LANCE_REACH : KICK_REACH - .15; }

    static double runningSpeed(Horse horse) {
        double base = horse.getAttributeBaseValue(Attributes.MOVEMENT_SPEED);
        // Keep a slow horse ahead of an infantry charge and let vanilla apply the sprint modifier.
        return Math.max(1.18, .36 / Math.max(.01, base));
    }

    private static void setRunning(Horse horse, double speed) {
        boolean running = speed > 1;
        if (horse.isSprinting() != running) horse.setSprinting(running);
    }

    static void brake(Horse horse) {
        horse.setSprinting(false);
        horse.getNavigation().stop();
        horse.getMoveControl().setWait();
        horse.setSpeed(0);
        horse.setZza(0);
        var motion=horse.getDeltaMovement();
        horse.setDeltaMovement(0,motion.y,0);
    }

    static boolean canApproach(Horse horse, MilitaryArea area, LivingEntity target) {
        var level = (ServerLevel) horse.level();
        if (!area.contains(target.position()) || !level.hasChunkAt(target.blockPosition())) return false;
        if (horse.getFirstPassenger() instanceof Villager rider
                && strikeFrom(level,horse,horse.position(),target,rider.getMainHandItem().is(ItemTags.SPEARS))) return true;
        var path = horse.getNavigation().createPath(target.blockPosition(),1);
        return path != null && path.canReach() && area.permits(path);
    }

    static void patrol(ServerLevel level, EmploymentData.Station station, Villager rider, Horse horse, MilitaryArea area) {
        if (KICKS.remove(horse) != null) horse.clearStanding();
        var mode=Military.mode(station);
        if (MODES.put(horse,mode)!=mode) {
            PARK_DESTINATIONS.remove(horse);
            stop(rider);
        }
        if (horse.isStanding()) return;
        if (mode==Military.Mode.GUARD) {
            if (parkingFor(horse,OnFoot.GUARD)) {
                park(level,station,rider,OnFoot.GUARD);
                return;
            }
            var post = station.pos.above();
            var arrival = anchor(level,horse,area,post,runningSpeed(horse));
            var trip = TRIPS.get(horse);
            if (arrival==Arrival.BLOCKED && (!supported(level,post) || trip!=null && trip.blockedSince>=0
                    && level.getGameTime()-trip.blockedSince>=60)) park(level,station,rider,OnFoot.GUARD);
            else if (arrival==Arrival.ARRIVED) {
                facePost(level,station,horse);
                if(station.military.contains("guard_order")||station.military.contains("meal_return")){
                    station.military.remove("guard_order");
                    station.military.remove("meal_return");
                    station.setChanged();
                }
            }
            return;
        }
        if(mode==Military.Mode.FREE&&!readyToPatrol(level,station,horse,area))return;
        if (!horse.getNavigation().isDone()) return;
        long now=level.getGameTime();
        if (now<NEXT_ROUTE.getOrDefault(horse,Long.MIN_VALUE)) return;
        if (mode==Military.Mode.FOLLOW) {
            var player=Military.linkedPlayer(level,station);
            if (player!=null && horse.distanceToSqr(player)>49)
                follow(level,horse,area,area.nearest(player.position()));
        } else {
            for (int attempt=0;attempt<8;attempt++) {
                var point=horse.blockPosition().offset(horse.getRandom().nextInt(19)-9,0,horse.getRandom().nextInt(19)-9);
                if (point.distSqr(horse.blockPosition())>=4
                        &&move(level,horse,area,area.nearest(Vec3.atBottomCenterOf(point)),.8,pointOnRoute -> true)) break;
            }
        }
        NEXT_ROUTE.put(horse,now+25);
    }

    private static boolean readyToPatrol(ServerLevel level,EmploymentData.Station station,Horse horse,MilitaryArea area) {
        boolean requested=station.military.getBooleanOr("start_patrol",false);
        if(!requested&&area.contains(horse.position()))return true;
        var post=station.pos.above();
        var arrival=anchor(level,horse,area,post,.8);
        if(arrival==Arrival.MOVING)return false;
        if(arrival==Arrival.BLOCKED&&!area.contains(horse.position()))return false;
        station.military.remove("start_patrol");
        station.setChanged();
        return true;
    }

    private static void follow(ServerLevel level,Horse horse,MilitaryArea area,Vec3 destination) {
        if (move(level,horse,area,destination,.85,point -> true)) return;
        var target=BlockPos.containing(destination);
        for (var side:Direction.Plane.HORIZONTAL) {
            var nearby=target.relative(side,3);
            if (supported(level,nearby)
                    && move(level,horse,area,Vec3.atBottomCenterOf(nearby),.85,point -> true)) return;
        }
        // A villager-sized opening can make the direct path to the player unusable by the horse.
        // Try a short approach on either side before asking navigation for the endpoint again.
        var forward=destination.subtract(horse.position()).multiply(1,0,1).normalize();
        var across=new Vec3(forward.z,0,-forward.x);
        for (int side : new int[]{1,-1}) {
            var turn=BlockPos.containing(horse.position().add(forward.scale(2)).add(across.scale(5*side)));
            if (supported(level,turn)
                    && move(level,horse,area,Vec3.atBottomCenterOf(turn),.85,point -> true)) return;
        }
    }

    /** Complete the committed blow before routine or target selection can replace it. */
    static boolean advanceKick(ServerLevel level, EmploymentData.Station station, Villager rider) {
        var horse = ridden(rider);
        var kick = horse == null ? null : KICKS.get(horse);
        if (kick == null) return false;
        var target = kick.target();
        if (rider.getMainHandItem().is(ItemTags.SPEARS) || !Military.authorized(level,station,rider,target)) {
            KICKS.remove(horse);
            horse.clearStanding();
            return false;
        }
        brake(horse);
        aim(horse,rider,target);
        defend(level,rider);
        if (level.getGameTime() >= kick.impactAt()) {
            KICKS.remove(horse);
            if (horse.distanceToSqr(target) <= KICK_REACH*KICK_REACH && horse.hasLineOfSight(target)
                    && rider.hasLineOfSight(target))
                target.hurtServer(level,level.damageSources().mobAttack(rider),3.0F);
        }
        return true;
    }

    static boolean attack(ServerLevel level, EmploymentData.Station station, Villager rider, LivingEntity target,
                       MilitaryArea area) {
        var horse = ridden(rider);
        if (horse == null) return false;
        if (advanceKick(level,station,rider)) return true;
        var lance = rider.getMainHandItem();
        boolean armed = lance.is(ItemTags.SPEARS);
        long now = level.getGameTime();
        faceShield(rider,target);
        defend(level,rider);
        if (horse.isStanding()) return true;
        horse.getLookControl().setLookAt(target);
        if (!strikeFrom(level,horse,horse.position(),target,armed) || !rider.hasLineOfSight(target)
                || !armed && !horse.hasLineOfSight(target))
            return pursue(level,horse,area,target,armed);
        PURSUITS.remove(horse);
        brake(horse);
        aim(horse,rider,target);
        if (now < station.military.getLongOr("attackAt", 0L)) return true;
        if (armed) {
            lowerShield(rider);
            SHIELD_READY.put(rider,now+LANCE_RECOVERY);
            MilitaryStrike.lance(rider,target);
            MilitaryLance.hit(level,rider,target,lance);
        } else {
            horse.setStanding(HorseStrike.DURATION);
            KICKS.put(horse, new Kick(target, now + HorseStrike.IMPACT));
            level.broadcastEntityEvent(horse, HorseStrike.START);
        }
        station.military.putLong("attackAt", now+ATTACK_COOLDOWN);
        station.setChanged();
        return true;
    }

    static void endPursuit(Horse horse) {
        if (PURSUITS.remove(horse) != null) {
            TRIPS.remove(horse);
            brake(horse);
        }
    }

    private static void aim(Horse horse, Villager rider, LivingEntity target) {
        var step = target.position().subtract(horse.position());
        if (step.horizontalDistanceSqr() < 1.0E-4) return;
        float facing = (float)Math.toDegrees(Math.atan2(step.z,step.x))-90;
        horse.setYRot(facing);
        horse.setYBodyRot(facing);
        horse.setYHeadRot(facing);
        faceShield(rider,target);
    }

    private static void faceShield(Villager rider, LivingEntity target) {
        var offset = target.position().subtract(rider.position());
        if (offset.horizontalDistanceSqr() < 1.0E-4) return;
        float facing = (float)Math.toDegrees(Math.atan2(offset.z,offset.x))-90;
        rider.setYRot(facing);
        rider.setYHeadRot(facing);
        rider.setYBodyRot(facing);
        rider.getLookControl().setLookAt(target,30,25);
    }

    private static void defend(ServerLevel level, Villager knight) {
        if (level.getGameTime() >= SHIELD_READY.getOrDefault(knight,Long.MIN_VALUE)) Military.shield(knight,true);
    }

    static void lowerShield(Villager knight) {
        if (knight.isUsingItem() && knight.getUsedItemHand() == net.minecraft.world.InteractionHand.OFF_HAND)
            knight.stopUsingItem();
    }

    private static boolean pursue(ServerLevel level, Horse horse, MilitaryArea area, LivingEntity target,boolean armed) {
        long now=level.getGameTime();
        var route=PURSUITS.get(horse);
        if (route==null || route.target!=target) {
            route=new Pursuit(target,horse,now);
            PURSUITS.put(horse,route);
            NEXT_ROUTE.remove(horse);
            TRIPS.remove(horse);
        }
        if (route.targetCell.distSqr(target.blockPosition())>=4) {
            route.targetCell=target.blockPosition();
            route.stableSince=now;
            route.approach=null;
            route.failures=0;
        }
        if (horse.distanceToSqr(route.lastPosition)>.25) {
            route.lastPosition=horse.position();
            route.lastProgress=now;
            route.failures=0;
        }
        double speed = runningSpeed(horse);
        if (route.approach!=null && strikeFrom(level,horse,Vec3.atBottomCenterOf(route.approach),target,armed)
                && now-route.lastProgress<50
                && travelTo(level,horse,area,route.approach,speed)==Arrival.MOVING) return true;
        if (now<route.nextCheck) return route.failures<4 || now-route.stableSince<60;
        route.nextCheck=now+12;
        var blockedApproach=route.approach;
        route.approach=null;
        horse.getNavigation().stop();
        var approaches=new ArrayList<BlockPos>();
        double reach = weaponReach(armed) + (armed ? (horse.getBbWidth()+target.getBbWidth())*.5 : 0);
        int radius=(int)Math.ceil(reach);
        var feet=target.blockPosition();
        for (int y=-1;y<=1;y++) {
            for (int x=-radius;x<=radius;x++) {
                for (int z=-radius;z<=radius;z++) {
                    if (x*x+z*z>reach*reach) continue;
                    var point=feet.offset(x,y,z);
                    var center=Vec3.atBottomCenterOf(point);
                    if (!point.equals(blockedApproach) && horse.distanceToSqr(center)>.09
                            && area.contains(center) && supported(level,point)) approaches.add(point);
                }
            }
        }
        approaches.sort(Comparator.comparingDouble(point -> point.distToCenterSqr(horse.position())));
        int attempts=0;
        for (var cell:approaches) {
            if (attempts>=12) break;
            if (!strikeFrom(level,horse,Vec3.atBottomCenterOf(cell),target,armed)) continue;
            attempts++;
            if (travelTo(level,horse,area,cell,speed)!=Arrival.BLOCKED) {
                route.approach=cell;
                route.lastProgress=now;
                route.failures=0;
                return true;
            }
        }
        // An entity crossing an already accessible route may stall navigation; it does not prove a physical barrier.
        if (blockedApproach!=null && strikeFrom(level,horse,Vec3.atBottomCenterOf(blockedApproach),target,armed)
                && travelTo(level,horse,area,blockedApproach,speed)!=Arrival.BLOCKED) {
            route.approach=blockedApproach;
            route.lastProgress=now;
            route.failures=0;
            return true;
        }
        return ++route.failures<4 || now-route.stableSince<60;
    }

    private static boolean strikeFrom(ServerLevel level,Horse horse,Vec3 feet,LivingEntity target,boolean armed) {
        var offset = feet.subtract(horse.position());
        double distance = armed ? gapSquared(horse.getBoundingBox().move(offset),target.getBoundingBox())
                : feet.distanceToSqr(target.position());
        double reach = weaponReach(armed);
        if (distance > reach*reach) return false;
        var rider = horse.getFirstPassenger();
        return rider instanceof Villager villager
                && seesPoint(level,villager,offset,target.getBoundingBox().getCenter())
                && (!armed || seesPoint(level,horse,offset,target.getBoundingBox().getCenter()));
    }

    private static double gapSquared(AABB from, AABB to) {
        double x = Math.max(0,Math.max(from.minX-to.maxX,to.minX-from.maxX));
        double y = Math.max(0,Math.max(from.minY-to.maxY,to.minY-from.maxY));
        double z = Math.max(0,Math.max(from.minZ-to.maxZ,to.minZ-from.maxZ));
        return x*x+y*y+z*z;
    }

    static boolean reachesLoot(Horse horse,Villager rider,net.minecraft.world.entity.item.ItemEntity item) {
        return horse.getBoundingBox().inflate(.7,.75,.7).intersects(item.getBoundingBox())
                && (rider.hasLineOfSight(item) || horse.hasLineOfSight(item));
    }

    static boolean approachDiscard(ServerLevel level, Horse horse, MilitaryArea area, BlockPos feet) {
        var center = Vec3.atBottomCenterOf(feet);
        return level.noBlockCollision(horse, horse.getBoundingBox().move(center.subtract(horse.position())))
                && travelTo(level, horse, area, feet, runningSpeed(horse)) == Arrival.MOVING;
    }

    private static boolean lootLanding(ServerLevel level,Horse horse,net.minecraft.world.entity.item.ItemEntity drop,
                                       BlockPos feet){
        var offset=Vec3.atBottomCenterOf(feet).subtract(horse.position());
        if(!horse.getBoundingBox().move(offset).inflate(.7,.75,.7).intersects(drop.getBoundingBox()))return false;
        var point=drop.getEyePosition();
        var rider=horse.getFirstPassenger();
        return seesPoint(level,horse,offset,point)||rider!=null&&seesPoint(level,rider,offset,point);
    }

    private static boolean seesPoint(ServerLevel level,Entity viewer,Vec3 offset,Vec3 point){
        return level.clip(new net.minecraft.world.level.ClipContext(viewer.getEyePosition().add(offset),point,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,viewer))
                .getType()==net.minecraft.world.phys.HitResult.Type.MISS;
    }

    static boolean approachLoot(ServerLevel level,Horse horse,MilitaryArea area,
                                net.minecraft.world.entity.item.ItemEntity drop,Predicate<Vec3> allowed) {
        var item=drop.blockPosition();
        var cells=new ArrayList<BlockPos>();
        double speed=runningSpeed(horse);
        var trip=TRIPS.get(horse);
        if (trip!=null && trip.goal.distSqr(item)<=4 && allowed.test(Vec3.atBottomCenterOf(trip.goal))
                && lootLanding(level,horse,drop,trip.goal)
                && travelTo(level,horse,area,trip.goal,speed,allowed)==Arrival.MOVING) return true;
        for (var floor:List.of(item,item.below(),item.above())) {
            cells.add(floor);
            for (var side:Direction.Plane.HORIZONTAL) cells.add(floor.relative(side));
        }
        cells.sort(Comparator.comparingDouble(cell -> cell.distToCenterSqr(horse.position())));
        for (var cell:cells) {
            if (allowed.test(Vec3.atBottomCenterOf(cell))&&level.hasChunkAt(cell)&&lootLanding(level,horse,drop,cell)
                    && travelTo(level,horse,area,cell,speed,allowed)==Arrival.MOVING) return true;
        }
        return false;
    }

    static boolean incoming(ServerLevel level, LivingEntity target, DamageSource source, float amount) {
        if (amount <= 0) return false;
        if (target instanceof Horse horse && bound(horse)) {
            var station = station(level, horse);
            if (station == null) return false;
            if (level.getEntity(station.worker) instanceof Villager rider && rider.isAlive()) {
                if (!duplicate(level,rider,source,true)) {
                    REDIRECTING.put(rider,true);
                    try {
                        rider.hurtServer(level,source,amount);
                    } finally {
                        REDIRECTING.remove(rider);
                    }
                    if (horse.isAlive()) synchronize(horse,rider);
                }
            } else {
                float health = Math.max(0, horse.getHealth()-amount);
                station.military.putFloat(PENDING_HEALTH,health);
                horse.setHealth(Math.max(.001F,health));
                station.setChanged();
            }
            return true;
        }
        return target instanceof Villager rider && knight(Military.station(rider)) && !REDIRECTING.containsKey(rider)
                && duplicate(level,rider,source,false);
    }

    private static boolean duplicate(ServerLevel level, Villager rider, DamageSource source, boolean horse) {
        var damage = DAMAGE.get(rider);
        if (damage == null || damage.tick() != level.getGameTime()) {
            damage = new DamageInTick(level.getGameTime(), new HashMap<>());
            DAMAGE.put(rider,damage);
        }
        // A mob or projectile keeps its identity even if it moves between the two contacts.
        var contact = source.getDirectEntity()==null ? source.getSourcePosition() : null;
        var key = new Hit(source.getEntity(),source.getDirectEntity(),source.typeHolder(),contact);
        var previous = damage.origins().putIfAbsent(key,horse);
        return previous != null && previous != horse;
    }

    static boolean heal(ServerLevel level, Horse horse, float amount) {
        var station = station(level, horse);
        if (station == null) return false;
        if (level.getEntity(station.worker) instanceof Villager rider && rider.isAlive()) {
            rider.heal(amount);
            synchronize(horse,rider);
        } else if (station.military.getFloatOr(PENDING_HEALTH, horse.getHealth()) > 0) {
            float health = Math.min(horse.getMaxHealth(), horse.getHealth()+amount);
            station.military.putFloat(PENDING_HEALTH,health);
            horse.setHealth(health);
            station.setChanged();
        }
        return true;
    }
}
