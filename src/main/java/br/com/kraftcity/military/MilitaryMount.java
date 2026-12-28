package br.com.kraftcity.military;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.ResidentialLadderRoute;
import br.com.residenciasaldeoes.ResidentialMeals;
import br.com.residenciasaldeoes.ResidentHunger;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import br.com.kraftcity.employment.WorkBlock;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.mixin.MobGoalsAccessor;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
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
import net.minecraft.world.phys.Vec3;

/** A linked horse and rider share the rider's health. Ordinary horse navigation moves both. */
public final class MilitaryMount {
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

    private enum OnFoot { SLEEP, MEAL, DEFENSE, GUARD }
    private static final Map<Horse, Parking> PARK_DESTINATIONS = new WeakHashMap<>();
    private record Parking(OnFoot reason, BlockPos position, long retryAt) {}
    private static final Map<Horse, LivingEntity> FOOT_THREATS = new WeakHashMap<>();
    private static final Map<Horse, Trip> TRIPS = new WeakHashMap<>();
    private static final Map<Horse, Pursuit> PURSUITS = new WeakHashMap<>();
    private static final Map<Horse, MealSearch> MEAL_SEARCHES = new WeakHashMap<>();
    private record MealSearch(long until, List<BlockPos> plates) {}
    private static final Map<Horse, Military.Mode> MODES = new WeakHashMap<>();

    private enum Arrival { MOVING, ARRIVED, BLOCKED }

    private static final class Trip {
        final BlockPos goal;
        long nextPlan;
        long lastProgress;
        double remaining = Double.POSITIVE_INFINITY;
        boolean possible = true;

        Trip(BlockPos goal, long now) {
            this.goal = goal.immutable();
            this.lastProgress = now;
        }
    }

    private static final class Pursuit {
        final LivingEntity target;
        long nextCheck;
        long lastProgress;
        Vec3 lastPosition;
        int failures;

        Pursuit(LivingEntity target, Horse horse, long now) {
            this.target = target;
            this.lastProgress = now;
            this.lastPosition = horse.position();
        }
    }

    private record Kick(LivingEntity target, long impactAt) {}

    private record Hit(Entity source, Entity direct, Object type, Vec3 origin) {}
    private record DamageInTick(long tick, Map<Hit, Boolean> origins) {}

    private MilitaryMount() {}

    static boolean knight(EmploymentData.Station station) {
        return Military.military(station) && MilitaryRole.stored(station) == MilitaryRole.KNIGHT;
    }

    static Horse ridden(Villager rider) {
        return rider.getVehicle() instanceof Horse horse && bound(horse) ? horse : null;
    }

    static boolean bound(Entity entity) {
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
        if (!level.hasChunkAt(feet) || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                || !level.getFluidState(feet).isEmpty()) return false;
        var center = Vec3.atBottomCenterOf(feet);
        var space = new net.minecraft.world.phys.AABB(center.add(-.71,0,-.71), center.add(.71,2.6,.71));
        return level.noCollision(space);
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
        horse.getNavigation().stop();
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

    static boolean beforeDuty(ServerLevel level, EmploymentData.Station station, Villager rider) {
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
        boolean rest = !Military.onDuty(level, station) || Military.recovering(station, rider) || rider.isSleeping();
        boolean hungry = ResidenceData.get(level).residentHunger(rider.getUUID()) < ResidentHunger.MEAL_THRESHOLD;
        var foot = parkedFor(station);
        if (rest) {
            if (horse != null && ridden(rider) == horse) {
                park(level, station, rider, OnFoot.SLEEP);
                return ridden(rider) != null;
            }
            if (horse != null && foot == null && arrangeParking(level,station,horse,OnFoot.SLEEP)) {
                recordParking(station,horse,OnFoot.SLEEP);
            }
            return false;
        }
        if (horse == null && !station.military.contains(HORSE) && rider.tickCount % 20 == 0) horse = create(level, station, rider);
        if (horse == null) return true;
        if (ridden(rider) == horse) {
            rider.getNavigation().stop();
            rider.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
            return false;
        }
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
                FOOT_THREATS.remove(horse);
                station.setChanged();
            }
        } else if (!ResidentialLadderRoute.tick(level, rider, MilitaryArea.WALK)
                && (rider.getNavigation().isDone() || rider.tickCount % 20 == 0)
                && !rider.getNavigation().moveTo(horse, MilitaryArea.WALK)) {
            ResidentialLadderRoute.leaveForMilitaryDuty(level, rider, horse.blockPosition(), MilitaryArea.WALK);
        }
        return true;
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
        if (FOOT_THREATS.get(horse) != target) {
            FOOT_THREATS.remove(horse);
            if (attack(level,station,rider,target,area)) return true;
            FOOT_THREATS.put(horse,target);
        }
        return !parkForDefense(level,station,rider);
    }

    private static boolean park(ServerLevel level, EmploymentData.Station station, Villager rider, OnFoot reason) {
        var horse = ridden(rider);
        if (horse == null) return true;
        if (!arrangeParking(level,station,horse,reason)) return false;
        dismount(rider);
        recordParking(station,horse,reason);
        facePost(level, station, horse);
        var claim = horse.getBoundingBox().inflate(12);
        for (var attacker : level.getEntitiesOfClass(Mob.class,claim,mob -> mob.getTarget() == horse
                && MilitaryHostility.automaticallyHostile(mob))) attacker.setTarget(redirectParkedTarget(level,attacker,horse));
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
        var point=BlockPos.of(station.military.getLongOr(PARK_POSITION,station.pos.above().asLong()));
        if (arrived(horse,point)) return;
        if (travelTo(level,horse,new MilitaryArea(station),point,.55)==Arrival.BLOCKED) {
            var reason=parkedFor(station);
            if (reason!=null && arrangeParking(level,station,horse,reason)) recordParking(station,horse,reason);
        }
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
                var result=travelTo(level,horse,area,pending.position(),.8);
                if (result!=Arrival.BLOCKED) return result==Arrival.ARRIVED;
            }
            PARK_DESTINATIONS.remove(horse);
        }
        var center=travelTo(level,horse,area,station.pos.above(),.8);
        if (center!=Arrival.BLOCKED) {
            PARK_DESTINATIONS.put(horse,new Parking(reason,station.pos.above(),0));
            return center==Arrival.ARRIVED;
        }
        for (int distance=1; distance<=3; distance++) {
            for (int depth=0; depth<=5; depth++) {
                for (var facing : Direction.Plane.HORIZONTAL) {
                    var pos=station.pos.above().below(depth).relative(facing,distance);
                    var arrival=travelTo(level,horse,area,pos,.8);
                    if (arrival!=Arrival.BLOCKED) {
                        PARK_DESTINATIONS.put(horse,new Parking(reason,pos,0));
                        return arrival==Arrival.ARRIVED;
                    }
                }
            }
        }
        PARK_DESTINATIONS.put(horse,new Parking(reason,null,level.getGameTime()+16));
        return false;
    }

    private static boolean arrived(Horse horse, BlockPos feet) {
        var offset=Vec3.atBottomCenterOf(feet).subtract(horse.position());
        return Math.abs(offset.y)<.20 && offset.horizontalDistanceSqr()<.09;
    }

    private static Arrival travelTo(ServerLevel level, Horse horse, MilitaryArea area, BlockPos feet, double speed) {
        if (!area.contains(Vec3.atBottomCenterOf(feet)) || !supported(level,feet)) return Arrival.BLOCKED;
        var goal=Vec3.atBottomCenterOf(feet);
        var navigation=horse.getNavigation();
        if (arrived(horse,feet)) {
            navigation.stop();
            horse.getMoveControl().setWantedPosition(horse.getX(),horse.getY(),horse.getZ(),0);
            horse.setDeltaMovement(Vec3.ZERO);
            return Arrival.ARRIVED;
        }
        long now=level.getGameTime();
        var trip=TRIPS.get(horse);
        if (trip==null || !feet.equals(trip.goal)) {
            trip=new Trip(feet,now);
            TRIPS.put(horse,trip);
        }
        double remaining=horse.distanceToSqr(goal);
        if (remaining+.04<trip.remaining) {
            trip.remaining=remaining;
            trip.lastProgress=now;
        }
        // The vanilla path ends on a corner for entities over one block wide.
        // Finish at the actual center using normal locomotion and collision.
        if (remaining<3.4 && Math.abs(horse.getY()-goal.y)<1.1
                && level.noCollision(horse,horse.getBoundingBox().move(goal.subtract(horse.position())))
                && now-trip.lastProgress<30) {
            navigation.stop();
            horse.getMoveControl().setWantedPosition(goal.x,goal.y,goal.z,speed);
            return Arrival.MOVING;
        }
        if (now<trip.nextPlan) return trip.possible ? Arrival.MOVING : Arrival.BLOCKED;
        if (!navigation.isDone() && now-trip.lastProgress<40) {
            var path=navigation.getPath();
            if (path != null && path.getTarget().equals(feet)) return Arrival.MOVING;
        }
        trip.nextPlan=now+16;
        trip.possible=move(level,horse,area,goal,speed,point -> true);
        if (!trip.possible) navigation.stop();
        return trip.possible ? Arrival.MOVING : Arrival.BLOCKED;
    }

    private static void facePost(ServerLevel level, EmploymentData.Station station, Horse horse) {
        var state=level.getBlockState(station.pos);
        if (!state.hasProperty(WorkBlock.FACING)) return;
        float yaw=state.getValue(WorkBlock.FACING).toYRot();
        horse.setYRot(yaw);
        horse.setYBodyRot(yaw);
        horse.setYHeadRot(yaw);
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

    private static void synchronize(Horse horse, Villager rider) {
        var maximum = horse.getAttribute(Attributes.MAX_HEALTH);
        if (maximum != null && maximum.getBaseValue() != rider.getMaxHealth()) maximum.setBaseValue(rider.getMaxHealth());
        if (horse.getHealth() != rider.getHealth()) horse.setHealth(rider.getHealth());
    }

    static boolean move(ServerLevel level, Horse horse, MilitaryArea area, Vec3 goal, double speed, Predicate<Vec3> allowed) {
        if (!area.contains(goal) || !allowed.test(goal)) return false;
        var feet = BlockPos.containing(goal);
        var nav = horse.getNavigation();
        var current = nav.getPath();
        if (current != null && !current.isDone() && current.getTarget().equals(feet)) return true;
        if (!level.hasChunkAt(feet)) return false;
        var path = nav.createPath(feet, 0);
        if (path != null && path.canReach() && area.permits(path) && safeNodes(level, horse, path, allowed)
                && nav.moveTo(path,speed)) return true;
        return false;
    }

    private static boolean safeNodes(ServerLevel level, Horse horse, Path path, Predicate<Vec3> allowed) {
        for (int index = path.getNextNodeIndex(); index < path.getNodeCount(); index++) {
            var feet = path.getNode(index).asBlockPos();
            var point = path.getEntityPosAtNode(horse,index);
            if (!allowed.test(point) || !level.hasChunkAt(feet) || !level.getFluidState(feet).isEmpty()
                    || !level.noCollision(horse, horse.getBoundingBox().move(point.subtract(horse.position())))) return false;
        }
        return true;
    }

    static double weaponReach(boolean armed) { return armed ? 3.8 : 2.2; }

    static boolean canApproach(Horse horse, MilitaryArea area, LivingEntity target) {
        var level = (ServerLevel) horse.level();
        if (!area.contains(target.position()) || !level.hasChunkAt(target.blockPosition())) return false;
        var path = horse.getNavigation().createPath(target.blockPosition(),1);
        return path != null && path.canReach() && area.permits(path);
    }

    static void patrol(ServerLevel level, EmploymentData.Station station, Villager rider, Horse horse, MilitaryArea area) {
        if (KICKS.remove(horse) != null) horse.clearStanding();
        FOOT_THREATS.remove(horse);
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
            var arrival=travelTo(level,horse,area,station.pos.above(),.8);
            if (arrival==Arrival.BLOCKED) park(level,station,rider,OnFoot.GUARD);
            else if (arrival==Arrival.ARRIVED) facePost(level,station,horse);
            return;
        }
        if (!horse.getNavigation().isDone()) return;
        long now=level.getGameTime();
        if (now<NEXT_ROUTE.getOrDefault(horse,Long.MIN_VALUE)) return;
        if (mode==Military.Mode.FOLLOW) {
            var player=Military.linkedPlayer(level,station);
            if (player!=null&&horse.distanceToSqr(player)>49)
                move(level,horse,area,area.nearest(player.position()),.85, point -> true);
        } else {
            for (int attempt=0;attempt<8;attempt++) {
                var point=horse.blockPosition().offset(horse.getRandom().nextInt(19)-9,0,horse.getRandom().nextInt(19)-9);
                if (point.distSqr(horse.blockPosition())>=4
                        &&move(level,horse,area,area.nearest(Vec3.atBottomCenterOf(point)),.8,pointOnRoute -> true)) break;
            }
        }
        NEXT_ROUTE.put(horse,now+25);
    }

    static boolean attack(ServerLevel level, EmploymentData.Station station, Villager rider, LivingEntity target,
                       MilitaryArea area) {
        var horse = ridden(rider);
        if (horse == null) return false;
        var lance = rider.getMainHandItem();
        boolean armed = lance.is(ItemTags.SPEARS);
        long now = level.getGameTime();
        var kick = KICKS.get(horse);
        if (kick != null) {
            if (armed || kick.target() != target) {
                KICKS.remove(horse);
                horse.clearStanding();
            } else {
                if (now >= kick.impactAt()) {
                    KICKS.remove(horse);
                    if (horse.distanceToSqr(target) <= 7.29 && horse.hasLineOfSight(target)
                            && rider.hasLineOfSight(target) && Military.authorized(level, station, rider, target))
                        target.hurtServer(level, level.damageSources().mobAttack(rider), 3.0F);
                }
                return true;
            }
        }
        if (horse.isStanding()) return true;
        double reach = weaponReach(armed);
        double distance = horse.distanceToSqr(target);
        horse.getLookControl().setLookAt(target);
        if (distance > reach * reach || !rider.hasLineOfSight(target) || !horse.hasLineOfSight(target))
            return pursue(level,horse,area,target,reach);
        PURSUITS.remove(horse);
        horse.getNavigation().stop();
        if (now < station.military.getLongOr("attackAt", 0L)) return true;
        if (armed) {
            MilitaryStrike.swing(level, rider);
            if (rider.doHurtTarget(level, target)) lance.hurtAndBreak(1, rider, EquipmentSlot.MAINHAND);
        } else {
            var step = target.position().subtract(horse.position());
            float facing = (float) Math.toDegrees(Math.atan2(step.z,step.x)) - 90;
            horse.setYRot(facing);
            horse.setYBodyRot(facing);
            horse.getLookControl().setLookAt(target);
            horse.setStanding(HorseStrike.DURATION);
            KICKS.put(horse, new Kick(target, now + HorseStrike.IMPACT));
            level.broadcastEntityEvent(horse, HorseStrike.START);
        }
        station.military.putLong("attackAt", now+26);
        station.setChanged();
        return true;
    }

    private static boolean pursue(ServerLevel level, Horse horse, MilitaryArea area, LivingEntity target,double reach) {
        long now=level.getGameTime();
        var route=PURSUITS.get(horse);
        if (route==null || route.target!=target) {
            route=new Pursuit(target,horse,now);
            PURSUITS.put(horse,route);
            NEXT_ROUTE.remove(horse);
            TRIPS.remove(horse);
        }
        if (horse.distanceToSqr(route.lastPosition)>.25) {
            route.lastPosition=horse.position();
            route.lastProgress=now;
            route.failures=0;
        }
        if (now<route.nextCheck) return true;
        route.nextCheck=now+10;
        if (!horse.getNavigation().isDone() && now-route.lastProgress<35
                && horse.getNavigation().getTargetPos()!=null
                && horse.getNavigation().getTargetPos().distSqr(target.blockPosition())<25) return true;
        var approaches=new ArrayList<BlockPos>();
        int radius=(int)Math.ceil(reach);
        for (int x=-radius;x<=radius;x++) {
            for (int z=-radius;z<=radius;z++) {
                if (x*x+z*z<2 || x*x+z*z>reach*reach) continue;
                var point=target.blockPosition().offset(x,0,z);
                if (supported(level,point) && area.contains(Vec3.atBottomCenterOf(point))) approaches.add(point);
            }
        }
        approaches.sort(Comparator.comparingDouble(point -> point.distToCenterSqr(horse.position())));
        for (var cell:approaches) {
            if (horse.distanceToSqr(Vec3.atBottomCenterOf(cell))<.25) continue;
            if (move(level,horse,area,Vec3.atBottomCenterOf(cell),1,point -> true)) {
                if (now-route.lastProgress<55) return true;
                break;
            }
        }
        return ++route.failures<3;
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
        var key = new Hit(source.getEntity(),source.getDirectEntity(),source.typeHolder(),source.getSourcePosition());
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
